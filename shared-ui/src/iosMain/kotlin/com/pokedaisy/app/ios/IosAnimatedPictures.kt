package com.pokedaisy.app.ios

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.pokedaisy.app.companion.data.isFile
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.ui.theme.AnimatedPicture
import com.pokedaisy.app.companion.ui.theme.AnimatedPictureHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okio.Path
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.use
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt

/**
 * MY LOOK's moving pictures (GIF and animated WebP) on iOS via Skia's [Codec]:
 * decodes frames off the UI thread, scales down to [maxSide] when larger, respects per-frame delays,
 * and notifies Compose on the main queue when each frame is ready.
 */
class IosAnimatedPictures : AnimatedPictureHost {
    override fun open(file: Path, maxSide: Int, onFrame: () -> Unit): AnimatedPicture? {
        if (!file.isFile) return null
        return runCatching { Player(file, maxSide, onFrame) }.getOrNull()
    }

    private class Player(
        private val file: Path,
        private val maxSide: Int,
        private val onFrame: () -> Unit,
    ) : AnimatedPicture {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        @Volatile private var shown: ImageBitmap? = null
        @Volatile private var closed = false

        init {
            scope.launch { playLoop() }
        }

        private suspend fun playLoop() {
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return
            val codec = runCatching { Codec.makeFromData(Data.makeFromBytes(bytes)) }.getOrNull() ?: return
            try {
                val count = codec.frameCount
                if (count <= 0) return
                val srcW = codec.width.coerceAtLeast(1)
                val srcH = codec.height.coerceAtLeast(1)
                val info = ImageInfo.makeN32(srcW, srcH, ColorAlphaType.PREMUL)
                val k = minOf(1f, maxSide.toFloat() / maxOf(srcW, srcH))
                val dstW = (srcW * k).roundToInt().coerceAtLeast(1)
                val dstH = (srcH * k).roundToInt().coerceAtLeast(1)
                val needsScale = k < 1f

                // Keep a single full-size canvas bitmap for incremental/delta frames (GIF/WebP requiredFrame).
                val canvas = Bitmap().apply { allocPixels(info) }
                val prev = Bitmap().apply { allocPixels(info) }
                var frameIndex = 0
                while (scope.isActive && !closed) {
                    val frameInfo = codec.getFrameInfo(frameIndex)
                    val required = frameInfo.requiredFrame
                    if (required >= 0 && required == frameIndex - 1) {
                        // Copy previous frame into canvas so Skia can composite the delta onto it.
                        prev.readPixels(info, canvas.rowBytes)?.let { canvas.installPixels(info, it, canvas.rowBytes) }
                    } else {
                        canvas.erase(0)
                    }
                    codec.readPixels(canvas, frameIndex, if (required >= 0 && required == frameIndex - 1) required else -1)
                    // Save current canvas for the next frame if it depends on this one.
                    canvas.readPixels(info, prev.rowBytes)?.let { prev.installPixels(info, it, prev.rowBytes) }

                    val bitmap = if (needsScale) {
                        scaleBitmap(canvas, srcW, srcH, dstW, dstH)
                    } else {
                        Image.makeFromBitmap(canvas).use { it.toComposeImageBitmap() }
                    }
                    if (closed) break
                    shown = bitmap
                    dispatch_async(dispatch_get_main_queue()) {
                        if (!closed) onFrame()
                    }
                    if (count == 1) break
                    val delayMs = frameInfo.duration.coerceAtLeast(20).toLong()
                    delay(delayMs)
                    frameIndex = (frameIndex + 1) % count
                }
                canvas.close()
                prev.close()
            } finally {
                codec.close()
            }
        }

        private fun scaleBitmap(src: Bitmap, srcW: Int, srcH: Int, dstW: Int, dstH: Int): ImageBitmap {
            return Surface.makeRasterN32Premul(dstW, dstH).use { surface ->
                Image.makeFromBitmap(src).use { img ->
                    surface.canvas.drawImageRect(
                        img,
                        Rect.makeWH(srcW.toFloat(), srcH.toFloat()),
                        Rect.makeWH(dstW.toFloat(), dstH.toFloat()),
                        SamplingMode.LINEAR, null, true,
                    )
                }
                surface.makeImageSnapshot().use { it.toComposeImageBitmap() }
            }
        }

        override fun frame(): ImageBitmap? = shown

        override fun close() {
            closed = true
            scope.cancel()
        }
    }
}
