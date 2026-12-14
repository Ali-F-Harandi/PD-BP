package com.pokedaisy.app.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

/**
 * The website's covers ([CloudCovers], [CoverImage]): a cover goes up once per account as the bytes the library holds
 * (the same file from another device or game isn't sent again), a game names it only once the server holds it, a file the
 * server would drop (too big, too many pixels, not a PNG / JPEG / WebP) is never sent, and the header reads agree with the
 * server's coverRefusal (the private cloud repo's functions/art.js, whose tests use the same headers).
 */
class CloudCoversTest {
    @get:Rule
    val tmp = TemporaryFolder()

    /** A real PNG of [w] x [h] (8-bit RGB, black), [extra] bytes past its end so two files can share a header. */
    private fun png(w: Int, h: Int, extra: Int = 0): ByteArray {
        fun chunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
            val len = data.size
            out.write(byteArrayOf((len ushr 24).toByte(), (len ushr 16).toByte(), (len ushr 8).toByte(), len.toByte()))
            val body = type.toByteArray() + data
            out.write(body)
            val c = CRC32().apply { update(body) }.value
            out.write(byteArrayOf((c ushr 24).toByte(), (c ushr 16).toByte(), (c ushr 8).toByte(), c.toByte()))
        }
        fun be(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
        val raw = ByteArrayOutputStream().also { o -> DeflaterOutputStream(o).use { it.write(ByteArray(h * (1 + w * 3))) } }.toByteArray()
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        chunk(out, "IHDR", be(w) + be(h) + byteArrayOf(8, 2, 0, 0, 0))
        chunk(out, "IDAT", raw)
        chunk(out, "IEND", ByteArray(0))
        out.write(ByteArray(extra))
        return out.toByteArray()
    }

    private fun file(name: String, bytes: ByteArray) = File(tmp.root, name).apply { writeBytes(bytes) }
    private fun game(c: Char) = LocalGame(c.toString().repeat(40), "Game $c", "gba", File(tmp.root, "$c.sav"))

    @Test
    fun theHeadersAreReadAsTheServerReadsThem() {
        assertEquals(CoverImage("image/png", 120, 80), CoverImage.of(png(120, 80)))
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x04, 0x4A, 0x46,
            0xFF.toByte(), 0xC0.toByte(), 0x00, 0x11, 0x08, 0x01, 0xE0.toByte(), 0x02, 0x80.toByte(), 0x03) + ByteArray(12) + byteArrayOf(0xFF.toByte(), 0xD9.toByte())
        assertEquals(CoverImage("image/jpeg", 640, 480), CoverImage.of(jpeg))
        fun riff(body: ByteArray) = "RIFF".toByteArray() + ByteArray(4) + "WEBP".toByteArray() + body
        val lossy = riff("VP8 ".toByteArray() + ByteArray(4) + byteArrayOf(0, 0, 0, 0x9D.toByte(), 0x01, 0x2A, 0x58, 0x02, 0x20, 0x03) + ByteArray(8))
        assertEquals(CoverImage("image/webp", 600, 800), CoverImage.of(lossy))
        val bits = (300 - 1) or ((200 - 1) shl 14)
        val lossless = riff("VP8L".toByteArray() + ByteArray(4) + byteArrayOf(0x2F, bits.toByte(), (bits ushr 8).toByte(), (bits ushr 16).toByte(), (bits ushr 24).toByte()) + ByteArray(8))
        assertEquals(CoverImage("image/webp", 300, 200), CoverImage.of(lossless))
        val extended = riff("VP8X".toByteArray() + ByteArray(8) + byteArrayOf(0xFF.toByte(), 0x07, 0, 0xFF.toByte(), 0x07, 0) + ByteArray(8))
        assertEquals(CoverImage("image/webp", 2048, 2048), CoverImage.of(extended))
        assertTrue(CoverImage.of(extended)!!.fits)
        assertFalse(CoverImage.of(png(CloudLimits.MAX_COVER_SIDE + 1, 2))!!.fits)
        // An icon file, a GIF, text.
        assertNull(CoverImage.of(byteArrayOf(0, 0, 1, 0, 1, 0, 16, 16)))
        assertNull(CoverImage.of("GIF89a".toByteArray() + ByteArray(30)))
        assertNull(CoverImage.of("hello".toByteArray()))
    }

    @Test
    fun anAccountSendsACoverOnceAndEveryGameNamesIt() {
        val cloud = FakeCloud()
        val a = cloud.device("Thor")
        val b = cloud.device("Phone")
        val stateA = SyncState(File(tmp.newFolder("a"), "state.json"))
        val stateB = SyncState(File(tmp.newFolder("b"), "state.json"))
        val box = png(320, 320)
        val coverA = file("a.png", box)
        val coverB = file("b.png", box)
        CloudCovers.send(a, stateA, game('1'), coverA, "screenscraper") {}
        assertEquals(1, cloud.coverUploads)
        val sha = SpriteSheet.sha256(box)
        assertTrue(cloud.covers[sha]!!.contentEquals(box))
        assertEquals(sha to "screenscraper", cloud.gameCovers[game('1').gameKey])
        // Another game with the same file, and the other device: the account holds it, nothing goes up again.
        CloudCovers.send(a, stateA, game('2'), coverB, "retroachievements") {}
        CloudCovers.send(b, stateB, game('1'), coverB, "screenscraper") {}
        assertEquals(1, cloud.coverUploads)
        assertEquals(sha to "retroachievements", cloud.gameCovers[game('2').gameKey])
        // An unchanged cover isn't read again; a changed one goes up and is named instead.
        cloud.gameCovers.clear()
        CloudCovers.send(a, stateA, game('1'), coverA, "screenscraper") {}
        assertTrue(cloud.gameCovers.isEmpty())
        val mine = png(200, 300, extra = 1)
        coverA.writeBytes(mine)
        coverA.setLastModified(coverA.lastModified() + 5_000)
        CloudCovers.send(a, stateA, game('1'), coverA, "own") {}
        assertEquals(2, cloud.coverUploads)
        assertEquals(SpriteSheet.sha256(mine) to "own", cloud.gameCovers[game('1').gameKey])
    }

    @Test
    fun aGameNamesItsCoverOnlyOnceTheServerHoldsIt() {
        val cloud = FakeCloud().apply { coversAtOnce = false }
        val a = cloud.device("Thor")
        val state = SyncState(File(tmp.newFolder("s"), "state.json"))
        val cover = file("c.png", png(64, 64))
        var waits = 0
        CloudCovers.send(a, state, game('3'), cover, "steamgriddb") { waits++ }
        // The server held it a check later: named in the same sync, sent once.
        assertEquals(2, waits)
        assertEquals(1, cloud.coverUploads)
        assertEquals("steamgriddb", cloud.gameCovers[game('3').gameKey]?.second)
        // A source the rules don't know is named as the player's own.
        val other = file("d.png", png(64, 64, extra = 2))
        CloudCovers.send(a, state, game('4'), other, "nintendo") {}
        assertEquals("own", cloud.gameCovers[game('4').gameKey]?.second)
    }

    @Test
    fun aFileTheServerWouldDropIsNeverSent() {
        val cloud = FakeCloud()
        val a = cloud.device("Thor")
        val state = SyncState(File(tmp.newFolder("s"), "state.json"))
        CloudCovers.send(a, state, game('5'), file("big.png", png(16, 16, extra = CloudLimits.MAX_COVER)), "own") {}
        CloudCovers.send(a, state, game('6'), file("wide.png", png(CloudLimits.MAX_COVER_SIDE + 1, 2)), "own") {}
        CloudCovers.send(a, state, game('7'), file("icon.png", byteArrayOf(0, 0, 1, 0, 1, 0, 16, 16) + ByteArray(64)), "steamgriddb") {}
        CloudCovers.send(a, state, game('8'), File(tmp.root, "missing.png"), "own") {}
        assertEquals(0, cloud.coverUploads)
        assertTrue(cloud.gameCovers.isEmpty())
        assertTrue(state[game('7').gameKey].cover!!.endsWith(":none"))
    }

    @Test
    fun aCoverTheServerRefusedIsntSentAgain() {
        val cloud = FakeCloud()
        val a = cloud.device("Thor")
        val state = SyncState(File(tmp.newFolder("s"), "state.json"))
        // Sent, then taken down meanwhile: the server never gives the account access.
        val cover = file("e.png", png(64, 64))
        cloud.coversAtOnce = false
        CloudCovers.send(a, state, game('9'), cover, "own") { cloud.covers.clear() }
        cloud.covers.clear()
        assertEquals(1, cloud.coverUploads)
        CloudCovers.send(a, state, game('9'), cover, "own") {}
        CloudCovers.send(a, state, game('9'), cover, "own") {}
        assertEquals(1, cloud.coverUploads)
        assertTrue(cloud.gameCovers.isEmpty())
    }
}
