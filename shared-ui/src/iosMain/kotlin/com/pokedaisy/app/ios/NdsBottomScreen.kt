package com.pokedaisy.app.ios

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.pokedaisy.app.core.PkApiCore
import com.pokedaisy.app.game.IosNdsBottomBuffer
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import kotlin.math.roundToInt

private val NDS_BOTTOM_IMAGE_INFO = ImageInfo(
    width = IosNdsBottomBuffer.WIDTH,
    height = IosNdsBottomBuffer.HEIGHT,
    colorType = ColorType.RGBA_8888,
    alphaType = ColorAlphaType.OPAQUE,
)

/**
 * Computes the destination rectangle for the 256x192 DS bottom screen inside a [viewW] x [viewH] px box.
 * Preserves 4:3 aspect ratio unless [stretch] is true; top-aligned by default (matching Android's NdsTouchScreenView)
 * or centered vertically when [centerVertically] is true.
 */
internal fun dsBottomRect(
    viewW: Float,
    viewH: Float,
    stretch: Boolean = false,
    centerVertically: Boolean = false,
): Rect {
    if (viewW <= 0f || viewH <= 0f) return Rect.Zero
    if (stretch) return Rect(0f, 0f, viewW, viewH)
    val scale = minOf(viewW / IosNdsBottomBuffer.WIDTH, viewH / IosNdsBottomBuffer.HEIGHT)
    val dw = IosNdsBottomBuffer.WIDTH * scale
    val dh = IosNdsBottomBuffer.HEIGHT * scale
    val left = (viewW - dw) / 2f
    val top = if (centerVertically) (viewH - dh) / 2f else 0f
    return Rect(left, top, left + dw, top + dh)
}

/**
 * Maps a touch offset ([x], [y]) in view pixels to Nintendo DS stylus coordinates `(0..255, 0..191)`,
 * or null if outside the rendered bottom screen picture.
 */
internal fun mapStylusToDs(
    x: Float,
    y: Float,
    viewW: Float,
    viewH: Float,
    stretch: Boolean = false,
    centerVertically: Boolean = false,
): Pair<Int, Int>? {
    val dst = dsBottomRect(viewW, viewH, stretch, centerVertically)
    if (dst.width <= 0f || dst.height <= 0f) return null
    if (x < dst.left || x >= dst.right || y < dst.top || y >= dst.bottom) return null
    val dx = (((x - dst.left) * IosNdsBottomBuffer.WIDTH) / dst.width).toInt().coerceIn(0, IosNdsBottomBuffer.WIDTH - 1)
    val dy = (((y - dst.top) * IosNdsBottomBuffer.HEIGHT) / dst.height).toInt().coerceIn(0, IosNdsBottomBuffer.HEIGHT - 1)
    return dx to dy
}

/** Pointer snapshot passed into [NdsStylusTracker] from Compose pointer events or unit tests. */
internal data class StylusPointer(
    val id: Long,
    val x: Float,
    val y: Float,
    val pressed: Boolean,
    val previousPressed: Boolean,
    val consumed: Boolean,
)

/**
 * Pure stylus pointer tracker for the DS bottom screen:
 * - Only acquires a pointer on a fresh, unconsumed pointer-down inside the rendered 4:3 picture
 *   (`pressed && !previousPressed && !consumed`), so an already-held finger is never adopted after a modal closes
 *   or when dragged in from the black margin.
 * - Always lifts the stylus via [release] when disabled, cancelled, detached, or when the tracked finger lifts or
 *   is consumed by a higher layer.
 */
internal class NdsStylusTracker {
    var activePointerId: Long? = null
        private set
    var stylusDown: Boolean = false
        private set

    fun onEvent(
        pointers: List<StylusPointer>,
        viewW: Float,
        viewH: Float,
        stretch: Boolean,
        centerVertically: Boolean,
        enabled: Boolean,
        onTouch: (down: Boolean, x: Int, y: Int) -> Unit,
    ): Long? {
        if (!enabled) {
            release(onTouch)
            return null
        }
        val activeId = activePointerId
        if (activeId != null) {
            val tracked = pointers.firstOrNull { it.id == activeId }
            if (tracked != null && tracked.pressed && !tracked.consumed) {
                val pt = mapStylusToDs(tracked.x, tracked.y, viewW, viewH, stretch, centerVertically)
                if (pt != null) {
                    stylusDown = true
                    onTouch(true, pt.first, pt.second)
                } else if (stylusDown) {
                    stylusDown = false
                    onTouch(false, 0, 0)
                }
                return activeId
            }
            release(onTouch)
        }
        for (p in pointers) {
            if (p.pressed && !p.previousPressed && !p.consumed) {
                val pt = mapStylusToDs(p.x, p.y, viewW, viewH, stretch, centerVertically) ?: continue
                activePointerId = p.id
                stylusDown = true
                onTouch(true, pt.first, pt.second)
                return p.id
            }
        }
        return null
    }

    fun release(onTouch: (down: Boolean, x: Int, y: Int) -> Unit) {
        activePointerId = null
        if (stylusDown) {
            stylusDown = false
            onTouch(false, 0, 0)
        }
    }
}

/** Runs a stylus pointer loop with guaranteed stylus lift on coroutine cancellation or input-owner change. */
internal suspend fun trackNdsStylus(
    onTouch: (down: Boolean, x: Int, y: Int) -> Unit,
    loop: suspend (NdsStylusTracker) -> Unit,
) {
    val tracker = NdsStylusTracker()
    try {
        loop(tracker)
    } finally {
        tracker.release(onTouch)
    }
}

/**
 * Renders the Nintendo DS 256x192 bottom screen directly in Compose via Skia from [buffer] (double-buffered off the
 * emulator thread) and maps pointer down/drag/up/cancel into DS stylus coordinates via [onTouch].
 * Always lifts the stylus when [inputEnabled] / [isInputEnabled] becomes false, while [buffer.held] is true,
 * on pointer handler cancellation, or on detach.
 */
@Composable
internal fun NdsBottomScreen(
    buffer: IosNdsBottomBuffer,
    modifier: Modifier = Modifier,
    stretch: Boolean = false,
    centerVertically: Boolean = false,
    active: Boolean = true,
    inputEnabled: Boolean = true,
    isInputEnabled: () -> Boolean = { inputEnabled },
    onTouch: (down: Boolean, x: Int, y: Int) -> Unit = PkApiCore::ndsTouch,
) {
    val scratch = remember(buffer) { ByteArray(IosNdsBottomBuffer.BYTE_COUNT) }
    val skiaBitmap = remember(buffer) { Bitmap().apply { allocPixels(NDS_BOTTOM_IMAGE_INFO) } }
    val imageBitmap = remember(skiaBitmap) { skiaBitmap.asComposeImageBitmap() }
    val drawnFrame = remember(buffer) { mutableLongStateOf(0L) }
    val currentEnabled by rememberUpdatedState(inputEnabled)
    val currentIsEnabled by rememberUpdatedState(isInputEnabled)
    val currentOnTouch by rememberUpdatedState(onTouch)

    DisposableEffect(skiaBitmap) {
        onDispose { skiaBitmap.close() }
    }

    LaunchedEffect(buffer, active) {
        if (!active) {
            // Hidden: nothing is copied meanwhile, so the bitmap goes stale. Draw nothing until a fresh copy.
            drawnFrame.longValue = 0L
            return@LaunchedEffect
        }
        val shownSeq = buffer.frameSequence.value
        if (shownSeq > 0L && buffer.copyLatestInto(scratch)) {
            skiaBitmap.installPixels(NDS_BOTTOM_IMAGE_INFO, scratch, IosNdsBottomBuffer.ROW_BYTES)
            skiaBitmap.notifyPixelsChanged()
            drawnFrame.longValue = shownSeq
        }
        buffer.frameSequence.collectLatest { seq ->
            if (seq > 0L) {
                withFrameNanos {
                    if (buffer.copyLatestInto(scratch)) {
                        skiaBitmap.installPixels(NDS_BOTTOM_IMAGE_INFO, scratch, IosNdsBottomBuffer.ROW_BYTES)
                        skiaBitmap.notifyPixelsChanged()
                        drawnFrame.longValue = seq
                    }
                }
            } else {
                drawnFrame.longValue = 0L
            }
        }
    }

    LaunchedEffect(inputEnabled) {
        if (!inputEnabled) currentOnTouch(false, 0, 0)
    }

    DisposableEffect(Unit) {
        onDispose { currentOnTouch(false, 0, 0) }
    }

    Canvas(
        modifier
            .background(Color.Black)
            .pointerInput(buffer, stretch, centerVertically, inputEnabled) {
                trackNdsStylus(currentOnTouch) { tracker ->
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val changes = event.changes
                            val pointers = changes.map {
                                StylusPointer(
                                    id = it.id.value,
                                    x = it.position.x,
                                    y = it.position.y,
                                    pressed = it.pressed,
                                    previousPressed = it.previousPressed,
                                    consumed = it.isConsumed,
                                )
                            }
                            val consumedId = tracker.onEvent(
                                pointers = pointers,
                                viewW = size.width.toFloat(),
                                viewH = size.height.toFloat(),
                                stretch = stretch,
                                centerVertically = centerVertically,
                                enabled = currentEnabled && currentIsEnabled() && !buffer.held,
                                onTouch = currentOnTouch,
                            )
                            if (consumedId != null) {
                                changes.firstOrNull { it.id.value == consumedId }?.consume()
                            }
                        }
                    }
                }
            },
    ) {
        if (drawnFrame.longValue <= 0L) return@Canvas
        val dst = dsBottomRect(size.width, size.height, stretch, centerVertically)
        if (dst.width <= 0f || dst.height <= 0f) return@Canvas
        drawImage(
            image = imageBitmap,
            dstOffset = IntOffset(dst.left.roundToInt(), dst.top.roundToInt()),
            dstSize = IntSize(dst.width.roundToInt(), dst.height.roundToInt()),
            filterQuality = FilterQuality.None,
        )
    }
}
