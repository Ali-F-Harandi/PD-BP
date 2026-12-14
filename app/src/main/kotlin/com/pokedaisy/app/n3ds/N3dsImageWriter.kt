package com.pokedaisy.app.n3ds

import com.pokedaisy.app.n3ds.N3dsImage.Companion.UNIT
import com.pokedaisy.app.n3ds.N3dsImage.Companion.put32
import com.pokedaisy.app.n3ds.N3dsImage.Companion.put64
import com.pokedaisy.app.n3ds.N3dsImage.Companion.roundUp
import com.pokedaisy.app.n3ds.N3dsImage.Companion.sha256
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Writes a decrypted cart image with one partition: [base]'s headers and RomFS file list, with the parts a patch
 * changed. Laid out the way the 3DS's own tools do it (every hash a console checks is worked out: the extended
 * header's, the ExeFS's, the RomFS's three levels), so the result is a plain `.3ds` any tool reads.
 */
class N3dsImageWriter(private val base: N3dsImage) {
    class Parts(
        /** The new title id: the NCSD's media id, the NCCH's partition and program ids. */
        val titleId: Long,
        /** The extended header and access descriptor, 0x800 bytes. */
        val exheader: ByteArray,
        val logo: ByteArray,
        val plain: ByteArray,
        /** The ExeFS's files in order, each under its 8-character name. */
        val exe: List<Pair<String, ByteArray>>,
        /** Each RomFS file's new size (the list and its order stay [N3dsImage.romFiles]'). */
        val romSize: (N3dsImage.RomFile) -> Long,
        /** Writes one RomFS file's bytes, exactly its new size. */
        val romData: (N3dsImage.RomFile, OutputStream) -> Unit,
    )

    /** [parts] written to [out] (made anew); [onProgress] gets 0..1 by bytes. */
    fun write(out: File, parts: Parts, onProgress: (Float) -> Unit = {}) {
        if (parts.exheader.size != 0x800) throw IOException("extended header size")
        RandomAccessFile(out, "rw").use { raf ->
            raf.setLength(0)
            val ncchAt = base.ncchAt
            // Regions packed in the header's order, each on a unit; the RomFS on a 0x1000 line, as makerom puts it.
            val logoAt = roundUp(0x200L + parts.exheader.size, UNIT)
            val plainAt = logoAt + roundUp(parts.logo.size.toLong(), UNIT)
            val exefsAt = plainAt + roundUp(parts.plain.size.toLong(), UNIT)
            val exefs = exefs(parts.exe)
            val romfsAt = roundUp(exefsAt + exefs.size, BLOCK)

            raf.seek(ncchAt + logoAt); raf.write(parts.logo)
            raf.seek(ncchAt + plainAt); raf.write(parts.plain)
            raf.seek(ncchAt + exefsAt); raf.write(exefs)

            // The RomFS: sizes first (the hash levels' sizes decide where level 3 starts), then the data.
            val tables = base.romTables.copyOf()
            var dataEnd = 0L
            val sizes = HashMap<N3dsImage.RomFile, Long>()
            for (f in base.romFiles) {
                val size = parts.romSize(f)
                sizes[f] = size
                val at = roundUp(dataEnd, 16)
                put64(tables, f.meta + 8, at)
                put64(tables, f.meta + 16, size)
                dataEnd = at + size
            }
            val level3Size = tables.size + dataEnd
            val level2Size = roundUp(level3Size, BLOCK) / BLOCK * HASH
            val level1Size = roundUp(level2Size, BLOCK) / BLOCK * HASH
            val masterSize = roundUp(level1Size, BLOCK) / BLOCK * HASH
            val level3At = roundUp(0x60 + masterSize, BLOCK)
            val level1At = level3At + roundUp(level3Size, BLOCK)
            val level2At = level1At + roundUp(level1Size, BLOCK)
            val romfsSize = level2At + roundUp(level2Size, BLOCK)

            val level2 = ByteArray(level2Size.toInt())
            val sink = HashedSink(raf, level2)
            raf.seek(ncchAt + romfsAt + level3At)
            sink.write(tables)
            var written = 0L
            for (f in base.romFiles) {
                val size = sizes.getValue(f)
                sink.pad(tables.size + roundUp(written, 16))
                written = roundUp(written, 16)
                val before = sink.count
                parts.romData(f, sink)
                if (sink.count - before != size) throw IOException("${f.path}: ${sink.count - before} bytes for $size")
                written += size
                onProgress(written.toFloat() / maxOf(1L, dataEnd))
            }
            sink.finish()
            val level1 = hashes(level2)
            val master = hashes(level1)
            raf.seek(ncchAt + romfsAt + level1At); raf.write(level1)
            raf.seek(ncchAt + romfsAt + level2At); raf.write(level2)

            val ivfc = ByteArray(roundUp(0x60 + masterSize, UNIT).toInt())
            "IVFC".toByteArray().copyInto(ivfc)
            put32(ivfc, 4, 0x10000)
            put32(ivfc, 8, masterSize)
            val level2Logical = roundUp(level1Size, BLOCK)
            val level3Logical = level2Logical + roundUp(level2Size, BLOCK)
            put64(ivfc, 0x0C, 0); put64(ivfc, 0x14, level1Size); put32(ivfc, 0x1C, BLOCK_BITS)
            put64(ivfc, 0x24, level2Logical); put64(ivfc, 0x2C, level2Size); put32(ivfc, 0x34, BLOCK_BITS)
            put64(ivfc, 0x3C, level3Logical); put64(ivfc, 0x44, level3Size); put32(ivfc, 0x4C, BLOCK_BITS)
            put32(ivfc, 0x54, 0x5C)
            master.copyInto(ivfc, 0x60)
            raf.seek(ncchAt + romfsAt); raf.write(ivfc)

            val contentSize = roundUp(romfsAt + romfsSize, UNIT)
            val ncch = base.ncch.copyOf()
            put32(ncch, 0x104, contentSize / UNIT)
            put64(ncch, 0x108, parts.titleId)
            put64(ncch, 0x118, parts.titleId)
            sha256(parts.logo).copyInto(ncch, 0x130)
            sha256(parts.exheader, 0, 0x400).copyInto(ncch, 0x160)
            put32(ncch, 0x180, 0x400)
            region(ncch, 0x190, plainAt, parts.plain.size.toLong())
            region(ncch, 0x198, logoAt, parts.logo.size.toLong())
            region(ncch, 0x1A0, exefsAt, exefs.size.toLong())
            put32(ncch, 0x1A8, 1)
            region(ncch, 0x1B0, romfsAt, romfsSize)
            put32(ncch, 0x1B8, ivfc.size / UNIT)
            sha256(exefs, 0, 0x200).copyInto(ncch, 0x1C0)
            sha256(ivfc).copyInto(ncch, 0x1E0)
            raf.seek(ncchAt); raf.write(ncch); raf.write(parts.exheader)

            // A `.cxi` base: the result is the NCCH alone too (Azahar boots either by its header).
            if (base.ncsd.isEmpty()) { raf.setLength(contentSize); return@use }
            // One partition: the game. A cart's manual, download-play child and update data aren't carried over.
            val ncsd = base.ncsd.copyOf()
            put32(ncsd, 0x104, (ncchAt + contentSize) / UNIT)
            put64(ncsd, 0x108, parts.titleId)
            for (i in 0 until 8) {
                put32(ncsd, 0x120 + i * 8, if (i == 0) ncchAt / UNIT else 0)
                put32(ncsd, 0x124 + i * 8, if (i == 0) contentSize / UNIT else 0)
                put64(ncsd, 0x190 + i * 8, if (i == 0) parts.titleId else 0)
                if (i != 0) { ncsd[0x110 + i] = 0; ncsd[0x118 + i] = 0 }
            }
            // The card info keeps a copy of the game's NCCH header (past its signature).
            if (ncsd.size >= 0x1200) ncch.copyInto(ncsd, 0x1100, 0x100, 0x200)
            raf.seek(0); raf.write(ncsd)
            raf.setLength(ncchAt + contentSize)
        }
        onProgress(1f)
    }

    private fun region(ncch: ByteArray, at: Int, offset: Long, size: Long) {
        put32(ncch, at, if (size == 0L) 0 else offset / UNIT)
        put32(ncch, at + 4, roundUp(size, UNIT) / UNIT)
    }

    /** An ExeFS: ten file slots, then each file's SHA-256 from the header's end backwards, then the files on units. */
    private fun exefs(files: List<Pair<String, ByteArray>>): ByteArray {
        if (files.size > 10) throw IOException("too many ExeFS files")
        var size = 0L
        val offsets = files.map { (_, bytes) -> size.also { size = roundUp(size + bytes.size, UNIT) } }
        val out = ByteArray((0x200 + size).toInt())
        files.forEachIndexed { i, (name, bytes) ->
            val n = name.toByteArray(Charsets.US_ASCII)
            if (n.size > 8) throw IOException("ExeFS name $name")
            n.copyInto(out, i * 16)
            put32(out, i * 16 + 8, offsets[i])
            put32(out, i * 16 + 12, bytes.size.toLong())
            sha256(bytes).copyInto(out, 0x200 - HASH * (i + 1))
            bytes.copyInto(out, 0x200 + offsets[i].toInt())
        }
        return out
    }

    /** The SHA-256 of each 0x1000 block of [level] (its last one filled out with zeros): the level above it. */
    private fun hashes(level: ByteArray): ByteArray {
        val blocks = roundUp(level.size.toLong(), BLOCK) / BLOCK
        val out = ByteArray((blocks * HASH).toInt())
        val md = MessageDigest.getInstance("SHA-256")
        val pad = ByteArray(BLOCK.toInt())
        for (i in 0 until blocks.toInt()) {
            val from = i * BLOCK.toInt()
            val n = minOf(BLOCK.toInt(), level.size - from)
            md.update(level, from, n)
            if (n < BLOCK) md.update(pad, 0, BLOCK.toInt() - n)
            md.digest(out, i * HASH, HASH)
        }
        return out
    }

    /** Level 3 on its way to the file: buffered, and each 0x1000 block's SHA-256 put into [level2]. */
    private class HashedSink(private val raf: RandomAccessFile, private val level2: ByteArray) : OutputStream() {
        private val buffer = ByteArray(1 shl 18)
        private var filled = 0
        private val md = MessageDigest.getInstance("SHA-256")
        private var block = 0
        var count = 0L
            private set

        override fun write(b: Int) { one[0] = b.toByte(); write(one, 0, 1) }
        private val one = ByteArray(1)

        override fun write(b: ByteArray, off: Int, len: Int) {
            var at = off
            var left = len
            while (left > 0) {
                val n = minOf(left, buffer.size - filled)
                System.arraycopy(b, at, buffer, filled, n)
                filled += n; at += n; left -= n
                if (filled == buffer.size) drain()
            }
            count += len
        }

        /** Zeros up to [position] (the gap before a file's 16-byte line). */
        fun pad(position: Long) {
            val gap = (position - count).toInt()
            if (gap < 0 || gap > 16) throw IOException("RomFS gap $gap")
            if (gap > 0) write(ByteArray(gap), 0, gap)
        }

        private fun drain() {
            // Whole blocks only: the buffer is a multiple of a block, so only finish() meets a part of one.
            var at = 0
            while (at < filled) {
                val n = minOf(BLOCK.toInt(), filled - at)
                md.update(buffer, at, n)
                if (n < BLOCK) md.update(ByteArray(BLOCK.toInt() - n))
                md.digest(level2, block++ * HASH, HASH)
                at += n
            }
            raf.write(buffer, 0, filled)
            filled = 0
        }

        fun finish() {
            drain()
            if (block * HASH != level2.size) throw IOException("RomFS hash count")
        }
    }

    private companion object {
        const val BLOCK_BITS = 12L
        const val BLOCK = 1L shl 12
        const val HASH = 32
    }
}
