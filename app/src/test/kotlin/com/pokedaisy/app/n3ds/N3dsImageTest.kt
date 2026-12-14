package com.pokedaisy.app.n3ds

import com.pokedaisy.app.n3ds.N3dsImage.Companion.put32
import com.pokedaisy.app.n3ds.N3dsImage.Companion.put64
import com.pokedaisy.app.n3ds.N3dsImage.Companion.sha256
import com.pokedaisy.app.n3ds.N3dsImage.Companion.u32
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [N3dsImage] and [N3dsImageWriter] on a cart image made up here (a few KB: one ExeFS file, a RomFS of a folder and
 * three files): read, written back with a file grown, read again, every hash worked out again.
 */
class N3dsImageTest {
    private val dir = Files.createTempDirectory("n3dsimage").toFile().apply { deleteOnExit() }

    private fun utf16(s: String) = s.toByteArray(Charsets.UTF_16LE)

    /** Level 3: the root holding `a.bin` and a folder `d` with `b.bin` and `c.bin`. */
    private fun level3(files: List<Pair<String, ByteArray>>): ByteArray {
        val dirs = ByteArrayOutputStream()
        fun dirEntry(parent: Int, sibling: Int, child: Int, file: Int, name: String) {
            val e = ByteArray(24 + (utf16(name).size + 3) / 4 * 4)
            put32(e, 0, parent.toLong()); put32(e, 4, sibling.toLong()); put32(e, 8, child.toLong()); put32(e, 12, file.toLong())
            put32(e, 16, -1); put32(e, 20, utf16(name).size.toLong()); utf16(name).copyInto(e, 24)
            dirs.write(e)
        }
        // Entry sizes: a 5-letter name is 10 bytes, padded to 12: 32 + 12 = 44.
        val fileMeta = ByteArrayOutputStream()
        var data = 0L
        val starts = ArrayList<Int>()
        files.forEachIndexed { i, (name, bytes) ->
            starts += fileMeta.size()
            val e = ByteArray(32 + (utf16(name).size + 3) / 4 * 4)
            put32(e, 0, if (i == 0) 0 else 24)
            put32(e, 4, if (i == 1) (fileMeta.size() + e.size).toLong() else -1)
            put64(e, 8, data); put64(e, 16, bytes.size.toLong()); put32(e, 24, -1)
            put32(e, 28, utf16(name).size.toLong()); utf16(name).copyInto(e, 32)
            fileMeta.write(e)
            data = (data + bytes.size + 15) / 16 * 16
        }
        dirEntry(0, -1, 24, starts[0], "")
        dirEntry(0, -1, -1, starts[1], "d")
        val out = ByteArrayOutputStream()
        val head = ByteArray(0x28)
        val dirHash = 0x28; val dirMeta = dirHash + 4
        val fileHash = dirMeta + dirs.size(); val fileMetaAt = fileHash + 4
        val dataAt = (fileMetaAt + fileMeta.size() + 15) / 16 * 16
        listOf(0x28, dirHash, 4, dirMeta, dirs.size(), fileHash, 4, fileMetaAt, fileMeta.size(), dataAt)
            .forEachIndexed { i, v -> put32(head, i * 4, v.toLong()) }
        out.write(head); out.write(ByteArray(4)); out.write(dirs.toByteArray()); out.write(ByteArray(4)); out.write(fileMeta.toByteArray())
        out.write(ByteArray(dataAt - out.size()))
        for ((_, bytes) in files) { out.write(bytes); out.write(ByteArray((16 - bytes.size % 16) % 16)) }
        return out.toByteArray()
    }

    private val files = listOf("a.bin" to ByteArray(100) { it.toByte() }, "b.bin" to ByteArray(5000) { (it * 7).toByte() }, "c.bin" to ByteArray(33) { 9 })

    private fun cart(decrypted: Boolean = true): File {
        val f = File(dir, "base-$decrypted.3ds")
        RandomAccessFile(f, "rw").use { raf ->
            val ncsd = ByteArray(0x4000)
            "NCSD".toByteArray().copyInto(ncsd, 0x100)
            put64(ncsd, 0x108, 0x0004000000055D00L)
            put32(ncsd, 0x120, 0x20); put32(ncsd, 0x124, 0x100)
            // A second partition, which the writer leaves behind.
            put32(ncsd, 0x128, 0x200); put32(ncsd, 0x12C, 4)
            raf.write(ncsd)
            val ncch = ByteArray(0x200)
            "NCCH".toByteArray().copyInto(ncch, 0x100)
            put64(ncch, 0x118, 0x0004000000055D00L)
            if (decrypted) ncch[0x18F] = 4
            put32(ncch, 0x1A0, 5); put32(ncch, 0x1A4, 2)     // ExeFS right after the extended header
            put32(ncch, 0x1B0, 8); put32(ncch, 0x1B4, 0x40)  // RomFS at 0x1000
            raf.write(ncch)
            raf.write(ByteArray(0x800) { 0x11 })
            val exefs = ByteArray(0x400)
            ".code".toByteArray().copyInto(exefs)
            put32(exefs, 8, 0); put32(exefs, 12, 0x30)
            for (i in 0 until 0x30) exefs[0x200 + i] = (i + 1).toByte()
            raf.seek(0x4000 + 5 * 0x200L); raf.write(exefs)
            val ivfc = ByteArray(0x60)
            "IVFC".toByteArray().copyInto(ivfc)
            put32(ivfc, 8, 0x20); put32(ivfc, 0x4C, 12)
            raf.seek(0x4000 + 0x1000L); raf.write(ivfc)
            raf.seek(0x4000 + 0x1000L + 0x1000); raf.write(level3(files))
        }
        return f
    }

    @Test fun readsAMadeUpCart() {
        N3dsImage(cart()).use { image ->
            assertEquals(0x0004000000055D00L, image.titleId)
            assertTrue(image.decrypted)
            assertEquals(listOf(".code"), image.exeFiles.map { it.name })
            assertEquals(0x30, image.readExe(".code")!!.size)
            assertEquals(listOf("a.bin", "d/b.bin", "d/c.bin"), image.romFiles.map { it.path })
            assertArrayEquals(files[1].second, image.readRom(image.romFile("d/b.bin")!!))
        }
        N3dsImage(cart(decrypted = false)).use { assertFalse(it.decrypted); assertTrue(it.romFiles.isEmpty()) }
        assertThrows(N3dsImage.NotACart::class.java) { N3dsImage(File(dir, "not.3ds").apply { writeBytes(ByteArray(0x400)) }) }
    }

    /** A `.cxi`: the same cart's NCCH alone, from the file's start (no NCSD). Read alike: header, ExeFS, RomFS. */
    @Test fun readsTheGamePartitionAloneAsACxi() {
        val whole = cart().readBytes()
        val cxi = File(dir, "game.cxi").apply { writeBytes(whole.copyOfRange(0x4000, whole.size)) }
        val h = N3dsCart.header(cxi)!!
        assertEquals(0x0004000000055D00L, h.titleId)
        assertTrue(h.decrypted)
        assertTrue(N3dsCart.supported(cxi))
        N3dsImage(cxi).use { image ->
            assertEquals(0x0004000000055D00L, image.titleId)
            assertEquals(0L, image.ncchAt)
            assertEquals(0x30, image.readExe(".code")!!.size)
            assertEquals(listOf("a.bin", "d/b.bin", "d/c.bin"), image.romFiles.map { it.path })
            assertArrayEquals(files[2].second, image.readRom(image.romFile("d/c.bin")!!))
        }
        RomFs(cxi).use { assertArrayEquals(files[0].second, it.read("a.bin")) }
    }

    /** PATCH A ROM on a `.cxi` base: the result is the NCCH alone too, under the new title id. */
    @Test fun writesACxiBaseBackAsACxi() {
        val whole = cart().readBytes()
        val cxi = File(dir, "base.cxi").apply { writeBytes(whole.copyOfRange(0x4000, whole.size)) }
        val out = File(dir, "out-cxi.3ds")
        N3dsImage(cxi).use { base ->
            N3dsImageWriter(base).write(out, N3dsImageWriter.Parts(
                titleId = 0x000400000E4C3100L, exheader = ByteArray(0x800) { 0x22 }, logo = ByteArray(0), plain = ByteArray(0),
                exe = listOf(".code" to ByteArray(0x40) { 7 }),
                romSize = { it.size }, romData = { f, sink -> sink.write(base.readRom(f)) },
            ))
        }
        assertEquals(0x000400000E4C3100L, N3dsCart.header(out)!!.titleId)
        N3dsImage(out).use { made ->
            assertEquals(0L, made.ncchAt)
            assertEquals(0x000400000E4C3100L, made.titleId)
            assertArrayEquals(files[1].second, made.readRom(made.romFile("d/b.bin")!!))
            assertEquals(out.length(), u32(made.ncch, 0x104) * 0x200)
        }
    }

    @Test fun writesItBackWithAFileGrown() {
        val out = File(dir, "out.3ds")
        val grown = ByteArray(9000) { (it * 3).toByte() }
        val exheader = ByteArray(0x800) { 0x22 }
        N3dsImage(cart()).use { base ->
            N3dsImageWriter(base).write(out, N3dsImageWriter.Parts(
                titleId = 0x000400000E4C3100L, exheader = exheader, logo = ByteArray(0), plain = ByteArray(0x200) { 5 },
                exe = listOf(".code" to ByteArray(0x333) { 7 }, "icon" to ByteArray(10) { 8 }),
                romSize = { if (it.path == "d/b.bin") grown.size.toLong() else it.size },
                romData = { f, sink -> sink.write(if (f.path == "d/b.bin") grown else base.readRom(f)) },
            ))
        }
        N3dsImage(out).use { made ->
            assertEquals(0x000400000E4C3100L, made.titleId)
            assertEquals(0x000400000E4C3100L, made.programId)
            assertArrayEquals(exheader, made.exheader)
            assertEquals(0x200, made.plain.size)
            assertEquals(listOf(".code", "icon"), made.exeFiles.map { it.name })
            assertEquals(0x333, made.readExe(".code")!!.size)
            assertArrayEquals(files[0].second, made.readRom(made.romFile("a.bin")!!))
            assertArrayEquals(grown, made.readRom(made.romFile("d/b.bin")!!))
            assertArrayEquals(files[2].second, made.readRom(made.romFile("d/c.bin")!!))
            // One partition, and every hash the header carries is the bytes'.
            assertEquals(0L, u32(made.ncsd, 0x128))
            assertArrayEquals(sha256(exheader, 0, 0x400), made.ncch.copyOfRange(0x160, 0x180))
            RandomAccessFile(out, "r").use { raf ->
                fun read(at: Long, n: Int) = ByteArray(n).also { raf.seek(at); raf.readFully(it) }
                assertArrayEquals(sha256(read(made.ncchAt + u32(made.ncch, 0x1A0) * 0x200, 0x200)), made.ncch.copyOfRange(0x1C0, 0x1E0))
                val romfsAt = made.ncchAt + u32(made.ncch, 0x1B0) * 0x200
                val region = read(romfsAt, (u32(made.ncch, 0x1B8) * 0x200).toInt())
                assertArrayEquals(sha256(region), made.ncch.copyOfRange(0x1E0, 0x200))
                val level3 = N3dsImage.le64(region, 0x44)
                val level3At = romfsAt + 0x1000
                val level1At = level3At + N3dsImage.roundUp(level3, 0x1000)
                val level2At = level1At + 0x1000
                assertArrayEquals(sha256(read(level1At, 0x1000)), region.copyOfRange(0x60, 0x80))
                assertArrayEquals(sha256(read(level2At, 0x1000)), read(level1At, 32))
                // Level 3's last block is hashed filled out with zeros.
                val blocks = N3dsImage.roundUp(level3, 0x1000) / 0x1000
                val last = read(level3At + (blocks - 1) * 0x1000, 0x1000)
                assertArrayEquals(sha256(last), read(level2At + (blocks - 1) * 32, 32))
                assertEquals(raf.length(), made.ncchAt + u32(made.ncch, 0x104) * 0x200)
            }
        }
    }

    @Test fun unpacksBackwardsLz() {
        // "abc" + a run of 'x' packed from the end: literals x, then one token copying 11 more from 1 back (offset
        // field 0 = 3 back... so three literal x first), under a footer saying 8 bytes of it are packed + footer.
        val plain = "abc".toByteArray() + ByteArray(20) { 'x'.code.toByte() }
        // Packed region, read backwards: flags 0b00010000 (4th item a token), x, x, x, token(len 17, offset 3).
        val packedTail = byteArrayOf(0x00, 0xE0.toByte(), 'x'.code.toByte(), 'x'.code.toByte(), 'x'.code.toByte(), 0x10)
        val body = "abc".toByteArray() + packedTail
        val footer = ByteArray(8)
        put32(footer, 0, ((8L) shl 24) or (packedTail.size + 8L))
        put32(footer, 4, (plain.size - (body.size + 8)).toLong())
        assertArrayEquals(plain, N3dsImage.unpackCode(body + footer))
    }
}
