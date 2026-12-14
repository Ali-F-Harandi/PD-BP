package com.pokedaisy.app.ios

import com.pokedaisy.app.companion.ui.theme.LookImportError
import com.pokedaisy.app.companion.ui.theme.PictureKind
import okio.Buffer
import okio.FileSystem
import okio.SYSTEM
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.use
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IosLookPicturesTest {
    private fun makePng(w: Int, h: Int, argb: Int): ByteArray =
        Surface.makeRasterN32Premul(w, h).use { surface ->
            surface.canvas.clear(argb)
            surface.makeImageSnapshot().use { img ->
                img.encodeToData(EncodedImageFormat.PNG)?.use { it.bytes } ?: error("encode failed")
            }
        }

    private fun makeGif(frames: Int): ByteArray {
        val out = Buffer()
        out.writeUtf8("GIF89a")
        // 16 x 16 logical screen, no global color table
        out.write(byteArrayOf(16, 0, 16, 0, 0, 0, 0))
        repeat(frames) {
            out.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 0, 10, 0, 0, 0))
            out.write(byteArrayOf(0x2C, 0, 0, 0, 0, 16, 0, 16, 0, 0, 2, 2, 0x4C, 0x01, 0))
        }
        out.writeByte(0x3B)
        return out.readByteArray()
    }

    @Test fun stillOpaqueImageScalesAndEncodes() {
        val png = makePng(64, 32, 0xFF3D6FE0.toInt())
        val picked = IosLookPictures.fromBytes(png, allowAnimated = true, maxLongestSide = 1280)
        assertFalse(picked.animated)
        assertTrue(PictureKind.of(picked.bytes) in setOf(PictureKind.JPEG, PictureKind.PNG))
        Image.makeFromEncoded(picked.bytes).use { img ->
            assertEquals(64, img.width)
            assertEquals(32, img.height)
        }
    }

    @Test fun stillTransparentImagePreservesAlphaAsPng() {
        val png = makePng(40, 40, 0x803D6FE0.toInt())
        val picked = IosLookPictures.fromBytes(png, allowAnimated = true, maxLongestSide = 1280)
        assertFalse(picked.animated)
        assertEquals(PictureKind.PNG, PictureKind.of(picked.bytes))
    }

    @Test fun animatedGifKeptUnmodified() {
        val gif = makeGif(2)
        val picked = IosLookPictures.fromBytes(gif, allowAnimated = true)
        assertTrue(picked.animated)
        assertContentEquals(gif, picked.bytes)
    }

    @Test fun invalidAndTinyImagesRejected() {
        assertFailsWith<LookImportError> {
            IosLookPictures.fromBytes("not a picture".encodeToByteArray())
        }
        val tiny = makePng(8, 8, 0xFF000000.toInt())
        val err = assertFailsWith<LookImportError> {
            IosLookPictures.fromBytes(tiny)
        }
        assertTrue(err.en.startsWith("That picture is too small"))
    }

    @Test fun readFileCappedEnforcesLimit() {
        val tmp = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-cap-test-${Random.nextLong().toULong()}.bin"
        try {
            FileSystem.SYSTEM.write(tmp) { write(ByteArray(256) { it.toByte() }) }
            val ok = IosLookPictures.readFileCapped(tmp, 256, "picture")
            assertEquals(256, ok.size)
            assertFailsWith<LookImportError> {
                IosLookPictures.readFileCapped(tmp, 100, "picture")
            }
        } finally {
            FileSystem.SYSTEM.delete(tmp, mustExist = false)
        }
    }
}
