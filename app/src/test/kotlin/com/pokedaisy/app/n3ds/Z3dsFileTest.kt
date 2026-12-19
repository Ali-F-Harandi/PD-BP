package com.pokedaisy.app.n3ds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * [Z3dsFile]'s container header and [N3dsCart] over it. The zstd decode itself is libpokedaisy's (pk_zstd_jni.c), which a
 * plain JVM test can't load: here a `.zcci` reads as no cart, never as a wrong one.
 */
class Z3dsFileTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun container(magic: String = "NCSD", version: Int = 1, headerSize: Int = 0x20, metadata: Int = 9): ByteArray =
        ByteBuffer.allocate(0x20 + metadata + 16).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("Z3DS".toByteArray()); put(magic.toByteArray()); put(version.toByte()); put(0)
            putShort(headerSize.toShort()); putInt(metadata); putLong(16); putLong(3_000_000_000L)
        }.array()

    @Test fun readsTheContainersHeader() {
        val h = Z3dsFile.header(container())!!
        assertEquals("NCSD", h.underlyingMagic)
        assertEquals(0x20L + 9, h.dataAt)
        assertEquals(3_000_000_000L, h.uncompressedSize)
    }

    @Test fun refusesWhatIsntOne() {
        assertNull(Z3dsFile.header(container(version = 2)))
        assertNull(Z3dsFile.header(container(headerSize = 0x10)))
        assertNull(Z3dsFile.header(ByteArray(0x20)))
        assertNull(Z3dsFile.header(ByteArray(8)))
    }

    @Test fun aZcciIsACartExtensionButNotOneToPatch() {
        assertTrue("zcci" in N3dsCart.EXTENSIONS)
        assertTrue(N3dsCart.compressed(tmp.newFile("x.zcci")))
        assertFalse(N3dsCart.compressed(tmp.newFile("x.3ds")))
    }

    @Test fun withoutTheDecoderAZcciIsNoCart() {
        val f = tmp.newFile("Pokemon X.zcci").apply { writeBytes(container()) }
        assertEquals("NCSD", Z3dsFile.header(f)?.underlyingMagic)
        assertNull(N3dsCart.header(f))
        assertFalse(N3dsCart.supported(f))
    }

    @Test fun anotherFormatInsideIsNoCart() {
        // Azahar's .zcxi / .z3dsx: an NCCH or a 3DSX inside, never a cart.
        val f = tmp.newFile("y.zcci").apply { writeBytes(container(magic = "NCCH")) }
        assertNull(N3dsCart.header(f))
    }

    /** A container of [game] in frames of [frame] bytes "compressed" by flipping every bit, with zstd's seek table. */
    private fun seekable(game: ByteArray, frame: Int, checksums: Boolean): ByteArray {
        val parts = game.indices.step(frame).map { game.copyOfRange(it, minOf(it + frame, game.size)) }
        val entry = if (checksums) 12 else 8
        val table = 8 + parts.size * entry + 9
        val b = ByteBuffer.allocate(0x20 + 5 + game.size + table).order(ByteOrder.LITTLE_ENDIAN)
        b.put("Z3DSNCSD".toByteArray()).put(1).put(0).putShort(0x20).putInt(5).putLong((game.size + table).toLong()).putLong(game.size.toLong())
        b.put(ByteArray(5))
        for (p in parts) b.put(ByteArray(p.size) { (p[it].toInt() xor 0xFF).toByte() })
        b.putInt(0x184D2A5E).putInt(table - 8)
        for (p in parts) { b.putInt(p.size).putInt(p.size); if (checksums) b.putInt(0) }
        return b.putInt(parts.size).put(if (checksums) 0x80.toByte() else 0).putInt(0x8F92EAB1.toInt()).array()
    }

    private fun <T> withDecoder(decode: (ByteArray, Int) -> ByteArray?, block: () -> T): T {
        val before = Z3dsFile.decode
        Z3dsFile.decode = decode
        try { return block() } finally { Z3dsFile.decode = before }
    }

    /** Any part of a compressed cart reads as the plain one's, across the frames' edges too. */
    @Test fun readsACompressedCartAnywhere() {
        val game = ByteArray(10_000) { (it * 31 + it / 256).toByte() }
        var decodes = 0
        withDecoder({ b, n -> decodes++; ByteArray(n) { (b[it].toInt() xor 0xFF).toByte() } }) {
            for (checksums in listOf(false, true)) {
                val f = tmp.newFile("g$checksums.zcci").apply { writeBytes(seekable(game, 256, checksums)) }
                CartBytes.open(f).use { c ->
                    for ((at, n) in listOf(0 to 512, 250 to 20, 255 to 1, 256 to 1, 5000 to 1000, 9990 to 10)) {
                        val out = ByteArray(n + 2)
                        c.read(at.toLong(), out, 1, n)
                        assertEquals(game.copyOfRange(at, at + n).toList(), out.copyOfRange(1, n + 1).toList())
                    }
                    decodes = 0
                    repeat(50) { c.read(9990, ByteArray(10)) }
                    assertEquals("a part just read is kept", 0, decodes)
                    org.junit.Assert.assertThrows(java.io.EOFException::class.java) { c.read(9990, ByteArray(11)) }
                }
            }
        }
    }

    @Test fun aCutOffCompressedCartIsRefused() {
        val whole = seekable(ByteArray(2000), 256, false)
        val f = tmp.newFile("cut.zcci").apply { writeBytes(whole.copyOf(whole.size - 40)) }
        org.junit.Assert.assertThrows(java.io.IOException::class.java) { CartBytes.open(f) }
    }

    /**
     * A real cart compressed here, read beside the plain one: opt-in, POKEDAISY_ZCCI=<a .3ds>, with the `zstd` command in
     * the decoder's place (each frame decoded by it). `POKEDAISY_ZCCI_FILE` is the same game as a `.zcci`.
     */
    @Test fun aRealCompressedCartReadsAsItsPlainOne() {
        val plain = System.getenv("POKEDAISY_ZCCI")?.let(::File)
        val packed = System.getenv("POKEDAISY_ZCCI_FILE")?.let(::File)
        org.junit.Assume.assumeTrue(plain?.isFile == true && packed?.isFile == true)
        withDecoder({ b, n ->
            val p = ProcessBuilder("zstd", "-dcq").redirectError(ProcessBuilder.Redirect.INHERIT).start()
            p.outputStream.use { it.write(b) }
            p.inputStream.readBytes().takeIf { p.waitFor() == 0 && it.size == n }
        }) {
            N3dsImage(plain!!).use { a -> N3dsImage(packed!!).use { b ->
                assertEquals(a.titleId, b.titleId)
                assertEquals(a.romFiles.map { it.path to it.size }, b.romFiles.map { it.path to it.size })
                assertEquals(N3dsImage.sha256(a.readExe(".code")!!).toList(), N3dsImage.sha256(b.readExe(".code")!!).toList())
                for (path in a.romFiles.filter { it.size in 1..2_000_000 }.shuffled(java.util.Random(1)).take(12).map { it.path })
                    assertTrue(path, a.readRom(a.romFile(path)!!).contentEquals(b.readRom(b.romFile(path)!!)))
            } }
        }
    }
}
