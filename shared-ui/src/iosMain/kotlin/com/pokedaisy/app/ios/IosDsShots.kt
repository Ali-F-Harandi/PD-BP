package com.pokedaisy.app.ios

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.pokedaisy.app.game.IosFrameBuffer
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/**
 * Decodes a packed RGBA8888 pixel buffer ([width] x [height]) into a Compose Skia [ImageBitmap]
 * (opaque alpha, matching `PkApiCore.video()` / `PkApiCore.ndsBottom()`). Returns null on invalid dimensions.
 */
internal fun decodeRgbaImageBitmap(pixels: ByteArray, width: Int, height: Int): ImageBitmap? {
    if (width <= 0 || height <= 0) return null
    val expected = width.toLong() * height.toLong() * 4L
    if (expected <= 0L || pixels.size.toLong() < expected) return null
    val info = ImageInfo(
        width = width,
        height = height,
        colorType = ColorType.RGBA_8888,
        alphaType = ColorAlphaType.OPAQUE,
    )
    return runCatching {
        Image.makeRaster(info, pixels, width * 4).toComposeImageBitmap()
    }.getOrNull()
}

/**
 * iOS equivalent of Android's `DsShots`: captures the latest staged top/EXPAND RGBA8888 frame from
 * [IosFrameBuffer] directly into a Skia [ImageBitmap] (without Android `PixelCopy`) for [DsShotBackdrop],
 * keeping [field] (overworld behind menus), [current] (blurred backdrop behind 4:3/title/side layouts),
 * and [latest] (whichever was captured most recently).
 */
internal class IosDsShots(
    private val readTopFrame: () -> IosFrameBuffer.CpuFrameSnapshot?,
) {
    /** The last overworld picture (null until captured this game). */
    val field = mutableStateOf<ImageBitmap?>(null)

    /** The game's picture a moment ago (title screen, menus, non-field scenes). */
    val current = mutableStateOf<ImageBitmap?>(null)

    /** Whichever of [field] / [current] was captured most recently. */
    val latest = mutableStateOf<ImageBitmap?>(null)

    /** Captures the latest staged top/EXPAND RGBA frame into [field] ([intoField]) or [current]. */
    fun capture(intoField: Boolean, done: ((ImageBitmap) -> Unit)? = null): Boolean {
        val snap = readTopFrame() ?: return false
        val shot = decodeRgbaImageBitmap(snap.pixels, snap.width, snap.height) ?: return false
        if (intoField) field.value = shot else current.value = shot
        latest.value = shot
        done?.invoke(shot)
        return true
    }

    /** Clears captured pictures (new game or teardown). */
    fun reset() {
        field.value = null
        current.value = null
        latest.value = null
    }
}
