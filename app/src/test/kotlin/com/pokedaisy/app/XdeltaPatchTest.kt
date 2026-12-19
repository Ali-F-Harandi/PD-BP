package com.pokedaisy.app

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [XdeltaPatch] on patches xdelta3 itself wrote (`resources/xdelta/`, made from the made-up bytes below with
 * `xdelta3 -e -W 16384`: 13 windows each; `lzma` with `-S lzma`, `nosum` with `-n`), and the checks that turn a
 * wrong ROM or a broken patch away.
 */
class XdeltaPatchTest {
    private fun made(n: Int, seed: Int): ByteArray {
        var x = seed
        return ByteArray(n) {
            x = (x * 1103515245 + 12345) and 0x7fffffff
            (x shr 16).toByte()
        }
    }

    private val source = made(200000, 1)
    private val dir = Files.createTempDirectory("xdelta").toFile().apply { deleteOnExit() }
    private fun file(name: String, bytes: ByteArray) = File(dir, name).apply { writeBytes(bytes); deleteOnExit() }
    private fun fixture(name: String) =
        file(name, checkNotNull(javaClass.getResourceAsStream("/xdelta/$name")) { name }.use { it.readBytes() })

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun apply(patch: XdeltaPatch, rom: File): ByteArray {
        val out = ByteArrayOutputStream()
        patch.apply(rom.toOkioPath(), XdeltaLzma.forPatch(patch)) { out.write(it) }
        return out.toByteArray()
    }

    private val target = "24d3e81bb8124a64a22e5a6fea1752437e1355acf17637aea5c79c251c44c6fb"

    @Test fun appliesXdelta3sOwnPatch() {
        val patch = XdeltaPatch.open(fixture("plain.xdelta").toOkioPath())
        assertEquals(13, patch.windows.size)
        assertEquals(202400L, patch.targetSize)
        assertEquals("src.bin", patch.sourceName)
        assertTrue(patch.checked)
        assertEquals(0, patch.secondary)
        assertTrue(patch.sourceExtent <= source.size)
        val rom = file("src.bin", source)
        assertEquals(emptyList<Int>(), patch.verify(rom.toOkioPath()))
        assertEquals(target, sha256(apply(patch, rom)))
    }

    @Test fun unpacksLzmaSectionsAcrossWindows() {
        val patch = XdeltaPatch.open(fixture("lzma.xdelta").toOkioPath())
        assertEquals(XdeltaLzma.ID, patch.secondary)
        val rom = file("src.bin", source)
        assertEquals(target, sha256(apply(patch, rom)))
        // Without an unpacker it says so rather than writing rubbish.
        assertEquals(XdeltaPatch.Reason.UNSUPPORTED,
            assertThrows(XdeltaPatch.Error::class.java) { patch.verify(rom.toOkioPath()) }.reason)
    }

    @Test fun aWrongSourceIsNamedWindowByWindow() {
        val patch = XdeltaPatch.open(fixture("plain.xdelta").toOkioPath())
        // One byte off: only the windows that copy it fail.
        val near = file("near.bin", source.copyOf().also { it[100_000] = (it[100_000] + 1).toByte() })
        val bad = patch.verify(near.toOkioPath())
        assertTrue(bad.isNotEmpty() && bad.size < patch.windows.size)
        assertEquals(XdeltaPatch.Reason.WRONG_SOURCE,
            assertThrows(XdeltaPatch.Error::class.java) { apply(patch, near) }.reason)
        // Another file altogether, and one too short to hold what the patch copies.
        assertEquals(patch.windows.size, patch.verify(file("other.bin", made(200000, 2)).toOkioPath()).size)
        assertEquals(patch.windows.size, patch.verify(file("short.bin", source.copyOf(1000)).toOkioPath()).size)
    }

    @Test fun aPatchWithoutChecksumsSaysSo() {
        val patch = XdeltaPatch.open(fixture("nosum.xdelta").toOkioPath())
        assertFalse(patch.checked)
        assertNull(patch.windows.first().adler)
        assertEquals(target, sha256(apply(patch, file("src.bin", source))))
    }

    @Test fun brokenFilesAreRefused() {
        val bytes = fixture("plain.xdelta").readBytes()
        fun reason(b: ByteArray) =
            assertThrows(XdeltaPatch.Error::class.java) { XdeltaPatch.open(file("broken.xdelta", b).toOkioPath()) }.reason
        assertEquals(XdeltaPatch.Reason.NOT_XDELTA, reason("BPS1 and so on".toByteArray()))
        assertEquals(XdeltaPatch.Reason.DAMAGED, reason(bytes.copyOf(bytes.size - 7)))
        assertEquals(XdeltaPatch.Reason.DAMAGED, reason(bytes.copyOf(5)))
        assertTrue(XdeltaPatch.looksLikeXdelta(bytes))
        assertFalse(XdeltaPatch.looksLikeXdelta("BPS1".toByteArray()))
        assertEquals(0x11E60398L, XdeltaPatch.adler32("Wikipedia".toByteArray()))
    }

    /** The player's own files, when they're here: Boundless Black 2's patch against a Black 2 dump. */
    @Test fun aRealDsPatch() {
        val patch = File(System.getProperty("user.home"), "Downloads/roms 2026-11-28/boundless-black-2-v1.0.xdelta")
        val rom = File(System.getProperty("user.home"),
            "Downloads/Game ROMs & Emulation/nds/Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced).nds")
        org.junit.Assume.assumeTrue(patch.isFile && rom.isFile)
        val parsed = XdeltaPatch.open(patch.toOkioPath())
        assertEquals(64, parsed.windows.size)
        assertEquals(536870912L, parsed.targetSize)
        assertEquals(emptyList<Int>(), parsed.verify(rom.toOkioPath()))
        // And the game it makes is the build the app supports (BoundlessBlack2), byte for byte.
        val sha1 = MessageDigest.getInstance("SHA-1")
        parsed.apply(rom.toOkioPath(), XdeltaLzma.forPatch(parsed)) { sha1.update(it) }
        assertEquals(com.pokedaisy.app.companion.data.BoundlessBlack2.V1_0_SHA1, sha1.digest().joinToString("") { "%02x".format(it) })
    }

    /** Its v1.0.8 patch the same way: the build BoundlessBlack2.V1_0_8 is. */
    @Test fun aRealDsPatchV108() {
        val patch = File(System.getProperty("user.home"), "Downloads/boundless-black-2-v1.0.8.xdelta")
        val rom = File(System.getProperty("user.home"),
            "Downloads/Game ROMs & Emulation/nds/Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced).nds")
        org.junit.Assume.assumeTrue(patch.isFile && rom.isFile)
        val parsed = XdeltaPatch.open(patch.toOkioPath())
        assertEquals(536870912L, parsed.targetSize)
        assertEquals(emptyList<Int>(), parsed.verify(rom.toOkioPath()))
        val sha1 = MessageDigest.getInstance("SHA-1")
        parsed.apply(rom.toOkioPath(), XdeltaLzma.forPatch(parsed)) { sha1.update(it) }
        assertEquals(com.pokedaisy.app.companion.data.BoundlessBlack2.V1_0_8_SHA1, sha1.digest().joinToString("") { "%02x".format(it) })
    }
}
