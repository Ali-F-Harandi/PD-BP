package com.pokedaisy.app

import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * DS LAYOUT's pictures of the game, for what's behind its screens where they don't fill the screen (the user's call: the
 * game, not a plain colour - like a modal over the page it came from). [field] is the overworld as last seen widened
 * (EXPAND's whole view), kept while a menu screen is up; [current] the game's own picture now, drawn blurred behind a 4:3
 * game (the title, a layout with room around the screens). Copied off the game's SurfaceView ([PixelCopy]) at half size,
 * about once a second ([capture], from the activity's ticker), into two bitmaps a kind used in turn, so a picture being
 * drawn is never the one being written.
 *
 * Asked for on a thread of its own: up to Android 13 PixelCopy.request holds its caller until the GPU has read the picture
 * back, and on the UI thread a busy GPU (a Galaxy A11) was an app that didn't respond. [pace] spaces slow copies out.
 */
class DsShots(private val view: SurfaceView) {
    /** The last overworld picture (null until there's been one this game). */
    val field = mutableStateOf<ImageBitmap?>(null)

    /** The game's picture a moment ago. */
    val current = mutableStateOf<ImageBitmap?>(null)

    /** Whichever of the two was copied last: the game as it is now, overworld or not. */
    val latest = mutableStateOf<ImageBitmap?>(null)

    private val handler = Handler(Looper.getMainLooper())
    private val fieldBufs = arrayOfNulls<Bitmap>(2)
    private val currentBufs = arrayOfNulls<Bitmap>(2)
    private var fieldNext = 0
    private var currentNext = 0
    private var busy = false
    private val pace = ShotPace()

    /** Copies the game's picture now into [field] ([intoField]) or [current] ([full]: at the view's own size, not half);
     * [done] gets it once it's in. UI thread; one copy at a time - false when one is still on its way, or the last ones were
     * too slow for another yet (nothing taken). */
    fun capture(intoField: Boolean, full: Boolean = false, done: ((ImageBitmap) -> Unit)? = null): Boolean {
        if (busy || view.width <= 0 || view.height <= 0 || !view.holder.surface.isValid) return false
        if (!pace.allows(SystemClock.elapsedRealtime(), full)) return false
        val scale = if (full) 1 else SCALE
        val w = (view.width / scale).coerceAtLeast(1)
        val h = (view.height / scale).coerceAtLeast(1)
        val bufs = if (intoField) fieldBufs else currentBufs
        val i = if (intoField) fieldNext else currentNext
        val bmp = bufs[i]?.takeIf { it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bufs[i] = it }
        busy = true
        val asked = SystemClock.elapsedRealtime()
        fun finished(ok: Boolean) {
            val now = SystemClock.elapsedRealtime()
            handler.post {
                busy = false
                pace.took(now - asked, now)
                if (!ok) return@post
                val shot = bmp.asImageBitmap()
                if (intoField) { field.value = shot; fieldNext = 1 - i }
                else { current.value = shot; currentNext = 1 - i }
                latest.value = shot
                done?.invoke(shot)
            }
        }
        copier.post {
            // (The surface can go between the check above and here: refused then, by an exception.)
            runCatching { PixelCopy.request(view, bmp, { finished(it == PixelCopy.SUCCESS) }, copier) }.onFailure { finished(false) }
        }
        return true
    }

    /** A new game: nothing seen yet. */
    fun reset() {
        field.value = null
        current.value = null
        latest.value = null
    }

    private companion object {
        /** The copies' size against the view's: they're dimmed or blurred, a half is plenty. */
        const val SCALE = 2

        /** Every game's copies, one thread for the app's life. */
        val copier by lazy { Handler(HandlerThread("pokedaisy-shots").apply { start() }.looper) }
    }
}

/**
 * How soon [DsShots] may copy the game's picture again: a copy costs the GPU (and everything drawn meanwhile) as long as it
 * takes, so the next waits [REST] times that. 50 ms or less, any handheld's: once a second, as asked. A copy that took
 * seconds: minutes. A menu's own full-size one ([allows]'s full) only waits after a slow one.
 */
internal class ShotPace {
    private var nextAt = 0L
    private var slow = false

    fun took(ms: Long, now: Long) {
        slow = ms >= SLOW_MS
        nextAt = now + (ms * REST).coerceAtMost(MAX_REST_MS)
    }

    fun allows(now: Long, full: Boolean) = now >= nextAt || full && !slow

    companion object {
        const val REST = 19
        const val SLOW_MS = 250L
        const val MAX_REST_MS = 300_000L
    }
}
