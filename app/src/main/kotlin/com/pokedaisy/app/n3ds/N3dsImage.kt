package com.pokedaisy.app.n3ds

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * A decrypted 3DS cart image (`.3ds` / `.cci`) opened part by part: the NCSD header, its first partition's NCCH
 * header and extended header, the logo and plain regions, the ExeFS's files and the RomFS's file list. What
 * [N3dsImageWriter] needs to put a changed game back together ([XyLegacyPatch]); playing a cart is Azahar's own
 * loader's work. File work only (no Android): `N3dsImageTest`.
 */
class N3dsImage(val file: File) : Closeable {
    class NotACart(message: String) : Exception(message)

    private val raf = RandomAccessFile(file, "r")

    /** Everything before the first partition: the NCSD header and the card info. */
    val ncsd: ByteArray
    val ncchAt: Long
    val ncch: ByteArray
    val titleId: Long get() = if (ncsd.isEmpty()) le64(ncch, 0x118) else le64(ncsd, 0x108)
    val programId: Long get() = le64(ncch, 0x118)
    val decrypted: Boolean get() = (ncch[0x18F].toInt() and 0x04) != 0

    /** The extended header and its access descriptor (0x400 each). */
    val exheader: ByteArray
    val logo: ByteArray
    val plain: ByteArray

    class ExeFile(val name: String, val at: Long, val size: Int)

    /** The ExeFS's files in its header's order (`.code`, `banner`, `icon`, sometimes `logo`). */
    val exeFiles: List<ExeFile>

    class RomFile(val path: String, internal val meta: Int, val dataOffset: Long, val size: Long)

    /** The RomFS's level 3 (the file system itself) starts here in the image. */
    val level3At: Long

    /** Level 3 up to its file data: its header and the directory / file tables, as they are in the image. */
    val romTables: ByteArray

    /** Every RomFS file by path (`a/0/0/7`), in the order of their data. */
    val romFiles: List<RomFile>
    private val romByPath: Map<String, RomFile>

    init {
        try {
            val head = ByteArray(0x200)
            raf.readFully(head)
            // A `.cxi`: the game's NCCH alone, from the file's start (no NCSD before it: [ncsd] empty).
            val bare = String(head, 0x100, 4, Charsets.US_ASCII) == "NCCH"
            if (!bare && String(head, 0x100, 4, Charsets.US_ASCII) != "NCSD") throw NotACart("no NCSD header")
            ncchAt = if (bare) 0L else u32(head, 0x120) * UNIT
            if (!bare && (ncchAt < 0x200 || ncchAt > MAX_HEADER)) throw NotACart("first partition out of place")
            ncsd = if (bare) ByteArray(0) else read(0, ncchAt.toInt())
            ncch = read(ncchAt, 0x200)
            if (String(ncch, 0x100, 4, Charsets.US_ASCII) != "NCCH") throw NotACart("no NCCH header")
            if (!decrypted) {
                // Nothing past the header can be read without the console's keys.
                exheader = ByteArray(0); logo = ByteArray(0); plain = ByteArray(0)
                exeFiles = emptyList(); level3At = 0; romTables = ByteArray(0); romFiles = emptyList()
                romByPath = emptyMap()
            } else {
                exheader = read(ncchAt + 0x200, 0x800)
                plain = region(0x190)
                logo = region(0x198)
                val exefsAt = ncchAt + u32(ncch, 0x1A0) * UNIT
                val exeHead = read(exefsAt, 0x200)
                exeFiles = (0 until 10).mapNotNull { i ->
                    val name = String(exeHead, i * 16, 8, Charsets.US_ASCII).trimEnd('\u0000')
                    val size = u32(exeHead, i * 16 + 12)
                    if (name.isEmpty() || size == 0L) null
                    else ExeFile(name, exefsAt + 0x200 + u32(exeHead, i * 16 + 8), checked(size))
                }
                val romfsAt = ncchAt + u32(ncch, 0x1B0) * UNIT
                val ivfc = read(romfsAt, 0x60)
                if (String(ivfc, 0, 4, Charsets.US_ASCII) != "IVFC") throw NotACart("no RomFS")
                val block = 1L shl le32(ivfc, 0x4C)
                level3At = romfsAt + roundUp(0x60 + u32(ivfc, 8), block)
                val l3 = read(level3At, 0x28)
                val dataAt = u32(l3, 0x24)
                romTables = read(level3At, checked(dataAt))
                romFiles = listFiles().sortedBy { it.dataOffset }
                romByPath = romFiles.associateBy { it.path }
            }
        } catch (e: Exception) {
            raf.close()
            throw if (e is NotACart) e else NotACart(e.toString())
        }
    }

    private fun region(at: Int): ByteArray {
        val size = u32(ncch, at + 4) * UNIT
        return if (size == 0L) ByteArray(0) else read(ncchAt + u32(ncch, at) * UNIT, checked(size))
    }

    private fun listFiles(): List<RomFile> {
        val dirs = le32(romTables, 0x0C)
        val files = le32(romTables, 0x1C)
        val out = ArrayList<RomFile>()
        fun walk(dir: Int, prefix: String, depth: Int) {
            if (depth > 32) throw NotACart("RomFS folders too deep")
            val at = dirs + dir
            val nameLength = le32(romTables, at + 20)
            val name = String(romTables, at + 24, nameLength, Charsets.UTF_16LE)
            val path = if (name.isEmpty()) prefix else "$prefix$name/"
            var f = le32(romTables, at + 12)
            while (f != -1) {
                val m = files + f
                val length = le32(romTables, m + 28)
                out += RomFile(path + String(romTables, m + 32, length, Charsets.UTF_16LE), m, le64(romTables, m + 8), le64(romTables, m + 16))
                f = le32(romTables, m + 4)
                if (out.size > MAX_FILES) throw NotACart("RomFS file list too long")
            }
            var child = le32(romTables, at + 8)
            while (child != -1) {
                walk(child, path, depth + 1)
                child = le32(romTables, dirs + child + 4)
            }
        }
        walk(0, "", 0)
        return out
    }

    fun romFile(path: String): RomFile? = romByPath[path]

    private val fileDataAt: Long get() = level3At + u32(romTables, 0x24)

    /** [count] bytes of a RomFS [file] from [offset] into [into]. */
    @Synchronized
    fun readRom(file: RomFile, offset: Long, into: ByteArray, at: Int = 0, count: Int = into.size - at) {
        if (offset < 0 || offset + count > file.size) throw NotACart("read past ${file.path}")
        raf.seek(fileDataAt + file.dataOffset + offset)
        raf.readFully(into, at, count)
    }

    fun readRom(file: RomFile): ByteArray = ByteArray(checked(file.size)).also { readRom(file, 0, it) }

    fun readExe(name: String): ByteArray? = exeFiles.firstOrNull { it.name == name }?.let { read(it.at, it.size) }

    @Synchronized
    private fun read(at: Long, count: Int): ByteArray = ByteArray(count).also { raf.seek(at); raf.readFully(it) }

    override fun close() = raf.close()

    companion object {
        /** NCSD / NCCH sizes and offsets count these. */
        const val UNIT = 0x200L
        private const val MAX_HEADER = 1L shl 20
        private const val MAX_FILES = 100_000

        /** In memory at once: an ExeFS file, a RomFS table, a file a BPS patch rewrites. */
        const val MAX_IN_MEMORY = 256L shl 20

        private fun checked(size: Long): Int {
            if (size < 0 || size > MAX_IN_MEMORY) throw NotACart("part too big: $size")
            return size.toInt()
        }

        fun roundUp(value: Long, to: Long): Long = (value + to - 1) / to * to

        fun le32(b: ByteArray, o: Int) =
            (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or ((b[o + 2].toInt() and 0xFF) shl 16) or
                ((b[o + 3].toInt() and 0xFF) shl 24)

        fun u32(b: ByteArray, o: Int) = le32(b, o).toLong() and 0xFFFFFFFFL
        fun le64(b: ByteArray, o: Int) = u32(b, o) or (le32(b, o + 4).toLong() shl 32)

        fun put32(b: ByteArray, o: Int, v: Long) {
            b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte(); b[o + 2] = (v shr 16).toByte(); b[o + 3] = (v shr 24).toByte()
        }

        fun put64(b: ByteArray, o: Int, v: Long) { put32(b, o, v); put32(b, o + 4, v ushr 32) }

        fun sha256(b: ByteArray, from: Int = 0, count: Int = b.size - from): ByteArray =
            MessageDigest.getInstance("SHA-256").apply { update(b, from, count) }.digest()

        /**
         * An ExeFS `.code` unpacked: the 3DS's backwards LZ (the file's tail packed from its end, a footer saying how
         * much and how far it grows). A game whose extended header's flag (byte 0x0D bit 0) is clear stores it plain.
         */
        fun unpackCode(packed: ByteArray): ByteArray {
            if (packed.size < 8) throw NotACart("code too short")
            val topAndBottom = u32(packed, packed.size - 8)
            val grows = u32(packed, packed.size - 4)
            val out = packed.copyOf(checked(packed.size + grows))
            var src = packed.size - (topAndBottom ushr 24).toInt()
            val top = packed.size - (topAndBottom and 0xFFFFFF).toInt()
            var dst = out.size
            if (top < 0 || src > packed.size || src < top) throw NotACart("code footer")
            try {
                while (src > top) {
                    val flags = packed[--src].toInt() and 0xFF
                    for (bit in 0 until 8) {
                        if (flags shl bit and 0x80 == 0) out[--dst] = packed[--src]
                        else {
                            val high = packed[--src].toInt() and 0xFF
                            val low = packed[--src].toInt() and 0xFF
                            val offset = ((high and 0x0F) shl 8 or low) + 3
                            for (k in 0 until (high shr 4) + 3) { dst--; out[dst] = out[dst + offset] }
                        }
                        if (src <= top) break
                    }
                }
            } catch (e: IndexOutOfBoundsException) {
                throw NotACart("code doesn't unpack")
            }
            return out
        }
    }
}
