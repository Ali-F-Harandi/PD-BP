@file:OptIn(ExperimentalForeignApi::class)

package com.pokedaisy.app.game

import com.pokedaisy.app.core.PkApiCore
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.cValue
import kotlinx.cinterop.get
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import platform.Metal.*
import platform.posix.getenv
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * [GameRenderer] in the iPad simulator: where the game goes, and the diagnostic GBA ROM's frame drawn with Metal at 2x
 * into a texture, every game pixel landing whole. Without a Metal device (some CI machines) the drawing is skipped.
 */
class GameRendererTest {
    @AfterTest
    fun close() = PkApiCore.stop()

    @Test
    fun fitsTheGameKeepingItsShape() {
        // A GBA on an iPad mini held sideways (2266 x 1488 pixels): as tall as the screen, centred across.
        assertContentEquals(doubleArrayOf(17.0, 0.0, 2249.0, 1488.0), GameRenderer.fitRect(240, 160, 2266.0, 1488.0))
        // A Game Boy upright (1488 x 2266): as wide as the screen, centred down.
        assertContentEquals(doubleArrayOf(0.0, 463.0, 1488.0, 1802.0), GameRenderer.fitRect(160, 144, 1488.0, 2266.0))
        assertContentEquals(doubleArrayOf(0.0, 0.0, 480.0, 320.0), GameRenderer.fitRect(240, 160, 480.0, 320.0))
    }

    @Test
    fun logicalDimensionsDriveFitRectGamePixelHeightAndHiResDetectionWithoutMetal() {
        // 256x192 logical DS screen backed by 4x (1024x768) texels: layout and gamePixelHeight use 256x192.
        assertTrue(GameRenderer.isHiResDimensions(256, 192, 1024, 768))
        assertFalse(GameRenderer.isHiResDimensions(240, 160, 240, 160))
        assertFalse(GameRenderer.isHiResDimensions(0, 192, 512, 384))
        assertContentEquals(
            doubleArrayOf(0.0, 0.0, 1024.0, 768.0),
            GameRenderer.pictureRect(256, 192, 1024.0, 768.0),
        )
        assertEquals(4.0f, GameRenderer.gamePixelHeightFor(256, 192, 1024.0, 768.0))
        val window = com.pokedaisy.app.WideCamera.Window(-10, -4, 320, 192, -3.5f, -1.5f, 3.0f)
        assertContentEquals(
            doubleArrayOf(-3.5, -1.5, 956.5, 574.5),
            GameRenderer.pictureRect(320, 192, 1000.0, 600.0, stretch = false, window = window),
        )
        assertEquals(3.0f, GameRenderer.gamePixelHeightFor(320, 192, 1000.0, 600.0, window = window))
    }

    @Test
    fun drawsEveryPixelOfTheFrame() {
        val renderer = GameRenderer.create() ?: run {
            println("GameRendererTest: no Metal device here, drawing not checked")
            return
        }
        val dir = assertNotNull(getenv("PK_DIAGNOSTIC_DIR")?.toKString(), "PK_DIAGNOSTIC_DIR not set").trimEnd('/')
        assertTrue(PkApiCore.start("$dir/diagnostic.gba", null))
        repeat(30) { PkApiCore.runFrame() }
        assertTrue(renderer.upload())
        assertEquals(240, renderer.frameWidth)
        val frame = PkApiCore.video()!!.reinterpret<ByteVar>()

        val w = 480
        val h = 320
        val px = renderPixels(renderer, w, h)
        var lit = 0
        for (y in 0 until h) for (x in 0 until w) {
            val src = ((y / 2) * 240 + x / 2) * 4
            val dst = (y * w + x) * 4
            // RGBX in, BGRA out.
            val want = listOf(frame[src + 2], frame[src + 1], frame[src], (-1).toByte())
            val got = listOf(px[dst], px[dst + 1], px[dst + 2], px[dst + 3])
            assertEquals(want, got, "pixel $x, $y")
            if (want[0] != 0.toByte() || want[1] != 0.toByte() || want[2] != 0.toByte()) lit++
        }
        assertTrue(lit > 0, "the diagnostic frame is all black")
    }
    @Test
    fun expandedWindowsSampleTheirLogicalPixelsInsideTheCapacityTexture() {
        val renderer = GameRenderer.create() ?: return
        for (w in listOf(2, 3, 2)) {
            val h = 2
            val bytes = ByteArray(w * h * 4) { i -> if (i % 4 == 3) 0 else ((i / 4 + 1) * (i % 4 + 1) * 17).toByte() }
            val window = com.pokedaisy.app.WideCamera.Window(0, 0, w, h, 0f, 0f, 2f)
            bytes.usePinned { assertTrue(renderer.uploadFrame(it.addressOf(0), w, h, window)) }
            val actual = renderPixels(renderer, w * 2, h * 2)
            for (y in 0 until h * 2) for (x in 0 until w * 2) {
                val src = ((y / 2) * w + x / 2) * 4
                val dst = (y * w * 2 + x) * 4
                assertEquals(listOf(bytes[src + 2], bytes[src + 1], bytes[src], (-1).toByte()),
                    (0..3).map { actual[dst + it] }, "logical $w x $h pixel $x,$y")
            }
        }
    }

    @Test
    fun externalHiResTexturePreservesSubpixelDetailWhileLayoutUsesLogicalSize() {
        val renderer = GameRenderer.create() ?: return
        // Backing texture (8x8) is larger than active hi-res subrect (4x4), which represents a 2x2 logical picture.
        val backingW = 8
        val backingH = 8
        val texelW = 4
        val texelH = 4
        val logicalW = 2
        val logicalH = 2
        val desc = MTLTextureDescriptor.texture2DDescriptorWithPixelFormat(
            MTLPixelFormatRGBA8Unorm, backingW.toULong(), backingH.toULong(), mipmapped = false,
        )
        desc.usage = MTLTextureUsageShaderRead
        desc.storageMode = MTLStorageModeShared
        val ext = assertNotNull(renderer.device.newTextureWithDescriptor(desc))

        // Fill backing padding with bright magenta sentinel, then write 16 distinct colors into the active 4x4 region.
        val backing = ByteArray(backingW * backingH * 4) { i ->
            when (i % 4) {
                0, 2 -> (-1).toByte()
                1 -> 0
                else -> (-1).toByte()
            }
        }
        for (y in 0 until texelH) for (x in 0 until texelW) {
            val at = (y * backingW + x) * 4
            backing[at] = (20 + x * 50).toByte()
            backing[at + 1] = (30 + y * 50).toByte()
            backing[at + 2] = (40 + (x + y) * 25).toByte()
            backing[at + 3] = (-1).toByte()
        }
        backing.usePinned { pinned ->
            ext.replaceRegion(
                cValue<MTLRegion> { size.width = backingW.toULong(); size.height = backingH.toULong(); size.depth = 1u },
                0u, pinned.addressOf(0), (backingW * 4).toULong(),
            )
        }

        assertTrue(renderer.setExternalTexture(ext, logicalW = logicalW, logicalH = logicalH, texelW = texelW, texelH = texelH))
        assertEquals(logicalW, renderer.logicalWidth)
        assertEquals(logicalH, renderer.logicalHeight)
        assertEquals(logicalW, renderer.frameWidth)
        assertEquals(logicalH, renderer.frameHeight)
        assertEquals(texelW, renderer.texelWidth)
        assertEquals(texelH, renderer.texelHeight)
        assertTrue(renderer.isHiRes)
        // Logical pixel height divides by logicalH (2), not texelH (4).
        assertEquals(4.0f, renderer.gamePixelHeight(8.0, 8.0))

        // Rendering at 4x4 must preserve all 16 distinct 2x texels and never sample the magenta backing padding.
        val actual = renderPixels(renderer, texelW, texelH)
        for (y in 0 until texelH) for (x in 0 until texelW) {
            val src = (y * backingW + x) * 4
            val dst = (y * texelW + x) * 4
            val want = listOf(backing[src + 2], backing[src + 1], backing[src], (-1).toByte())
            val got = (0..3).map { actual[dst + it] }
            assertEquals(want, got, "hi-res texel $x,$y")
        }

        // Reject invalid dimensions and verify clearFrame drops the external texture binding cleanly.
        assertFalse(renderer.setExternalTexture(ext, logicalW = 0, logicalH = 2, texelW = 4, texelH = 4))
        assertFalse(renderer.setExternalTexture(ext, logicalW = 2, logicalH = 2, texelW = 9, texelH = 4))
        renderer.clearFrame()
        assertEquals(0, renderer.logicalWidth)
        assertEquals(0, renderer.texelWidth)
        assertFalse(renderer.isHiRes)
    }

    @Test
    fun externalHiResTextureWithExpandedWindowComputesScaleFromLogicalDimensions() {
        val renderer = GameRenderer.create() ?: return
        val desc = MTLTextureDescriptor.texture2DDescriptorWithPixelFormat(
            MTLPixelFormatRGBA8Unorm, 4u, 4u, mipmapped = false,
        )
        desc.usage = MTLTextureUsageShaderRead
        desc.storageMode = MTLStorageModeShared
        val ext = assertNotNull(renderer.device.newTextureWithDescriptor(desc))
        val window = com.pokedaisy.app.WideCamera.Window(0, 0, 2, 2, 0f, 0f, 3f)
        assertTrue(renderer.setExternalTexture(ext, logicalW = 2, logicalH = 2, texelW = 4, texelH = 4, expanded = window))
        assertEquals(3.0f, renderer.gamePixelHeight(10.0, 10.0))
    }

    @Test
    fun externalTextureSyncMetadataFlowsThroughFrameBufferAndEncodesMetalWait() {
        val renderer = GameRenderer.create() ?: return
        val device = renderer.device
        val sharedEvent = assertNotNull(device.newSharedEvent(), "Metal device should create MTLSharedEvent")
        val desc = MTLTextureDescriptor.texture2DDescriptorWithPixelFormat(
            MTLPixelFormatRGBA8Unorm, 4u, 4u, mipmapped = false,
        )
        desc.usage = MTLTextureUsageShaderRead
        desc.storageMode = MTLStorageModeShared
        val ext = assertNotNull(device.newTextureWithDescriptor(desc))

        val staging = IosFrameBuffer()
        assertTrue(
            staging.publishExternalTexture(
                ext, logicalW = 2, logicalH = 2, texelW = 4, texelH = 4,
                waitEvent = sharedEvent, waitValue = 7uL,
            ),
        )
        assertTrue(staging.presentInto(renderer))
        assertSame(sharedEvent, renderer.externalSyncEvent)
        assertEquals(7uL, renderer.externalSyncValue)

        // Encode a real wait on a Metal command buffer and verify it completes once the shared event signals.
        val queue = assertNotNull(device.newCommandQueue())
        val cmd = assertNotNull(queue.commandBuffer())
        assertTrue(renderer.encodeExternalWait(cmd))
        cmd.commit()
        sharedEvent.signaledValue = 7uL
        cmd.waitUntilCompleted()
        assertEquals(MTLCommandBufferStatusCompleted, cmd.status)

        // Zero signal value or null event clears sync metadata; encodeExternalWait becomes a safe no-op.
        assertTrue(staging.publishExternalTexture(ext, logicalW = 2, logicalH = 2, texelW = 4, texelH = 4, waitEvent = sharedEvent, waitValue = 0uL))
        assertTrue(staging.presentInto(renderer))
        assertNull(renderer.externalSyncEvent)
        assertEquals(0uL, renderer.externalSyncValue)
        val noWaitCmd = assertNotNull(queue.commandBuffer())
        assertFalse(renderer.encodeExternalWait(noWaitCmd))

        // Publishing a CPU frame also clears external sync metadata.
        assertTrue(staging.publishExternalTexture(ext, logicalW = 2, logicalH = 2, texelW = 4, texelH = 4, waitEvent = sharedEvent, waitValue = 9uL))
        assertTrue(staging.presentInto(renderer))
        assertEquals(9uL, renderer.externalSyncValue)
        val cpuPixels = ByteArray(2 * 2 * 4) { 0x44 }
        assertTrue(staging.publishCpuBytes(cpuPixels, logicalW = 2, logicalH = 2))
        assertTrue(staging.presentInto(renderer))
        assertNull(renderer.externalSyncEvent)
        assertEquals(0uL, renderer.externalSyncValue)

        // clearFrame() clears external sync metadata as well.
        assertTrue(renderer.setExternalTexture(ext, logicalW = 2, logicalH = 2, texelW = 4, texelH = 4, waitEvent = sharedEvent, waitValue = 11uL))
        assertEquals(11uL, renderer.externalSyncValue)
        renderer.clearFrame()
        assertNull(renderer.externalSyncEvent)
        assertEquals(0uL, renderer.externalSyncValue)
    }

    private fun renderPixels(renderer: GameRenderer, w: Int, h: Int): ByteArray {
        val device = renderer.device
        val desc = MTLTextureDescriptor.texture2DDescriptorWithPixelFormat(
            MTLPixelFormatBGRA8Unorm, w.toULong(), h.toULong(), mipmapped = false,
        )
        desc.usage = MTLTextureUsageRenderTarget
        desc.storageMode = MTLStorageModePrivate
        val target = assertNotNull(device.newTextureWithDescriptor(desc))
        val out = assertNotNull(device.newBufferWithLength((w * h * 4).toULong(), MTLResourceStorageModeShared))
        val pass = MTLRenderPassDescriptor.renderPassDescriptor()
        val color = assertNotNull(pass.colorAttachments.objectAtIndexedSubscript(0u))
        color.texture = target
        color.loadAction = MTLLoadActionClear
        color.storeAction = MTLStoreActionStore
        color.clearColor = cValue<MTLClearColor> { alpha = 1.0 }

        val buffer = assertNotNull(assertNotNull(device.newCommandQueue()).commandBuffer())
        val encoder = assertNotNull(buffer.renderCommandEncoderWithDescriptor(pass))
        renderer.encode(encoder, w.toDouble(), h.toDouble())
        encoder.endEncoding()
        val blit = assertNotNull(buffer.blitCommandEncoder())
        blit.copyFromTexture(
            target, sourceSlice = 0u, sourceLevel = 0u,
            sourceOrigin = cValue<MTLOrigin> { },
            sourceSize = cValue<MTLSize> { width = w.toULong(); height = h.toULong(); depth = 1u },
            toBuffer = out, destinationOffset = 0u,
            destinationBytesPerRow = (w * 4).toULong(), destinationBytesPerImage = (w * h * 4).toULong(),
        )
        blit.endEncoding()
        buffer.commit()
        buffer.waitUntilCompleted()

        val px = assertNotNull(out.contents()).reinterpret<ByteVar>()
        return ByteArray(w * h * 4) { px[it] }
    }

}
