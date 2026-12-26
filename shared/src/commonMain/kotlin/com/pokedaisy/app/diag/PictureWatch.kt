package com.pokedaisy.app.diag

import com.pokedaisy.app.companion.data.GameField

/**
 * The bug reports' watchdog for the picture (docs/plans/bug-reports.md): the game keeps running but what's on screen
 * doesn't follow - the DS white screen's shape (hub feedback 7T1zQMWzngTzDvH6gG6B: the companion read the game, the
 * screen stayed white at 119.8 FPS). Fed a few times a second from the emu thread; says once when something's wrong,
 * then again only after it was right in between, so a log carries one `!!` line per time it happened.
 *
 * - [Problem.NOT_SHOWN]: frames ran for [STUCK_MILLIS] and none reached the screen (published but never uploaded, or
 *   never published).
 * - [Problem.FLAT]: the picture has been one colour for [FLAT_MILLIS] while frames ran (a fade lasts a second or two; a
 *   screen that stays white or black that long is stuck, or the game is waiting on something).
 */
class PictureWatch(
    private val stuckMillis: Long = STUCK_MILLIS,
    private val flatMillis: Long = FLAT_MILLIS,
    private val gapMillis: Long = GAP_MILLIS,
) {
    enum class Problem { NOT_SHOWN, FLAT }

    private var lastLook = 0L
    private var lastRan = -1L
    private var lastShown = -1L
    private var shownSince = 0L      // when frames last reached the screen (or the watch started)
    private var flatSince = -1L      // when the picture became one colour, -1 = it isn't
    private var flatColor = 0
    private var notShownFired = false
    private var flatFired = false

    /** The colour of the last [Problem.FLAT] (ARGB). */
    var lastFlatColor = 0
        private set

    /** Starts over (another game, a state load, the screen gone and back). */
    fun reset() {
        lastRan = -1L
        lastShown = -1L
        shownSince = 0L
        flatSince = -1L
        notShownFired = false
        flatFired = false
    }

    /**
     * One look: [framesRun] and [framesShown] are running totals (the core's frames, the screen's uploads), [flat] the
     * picture's colour when every sampled pixel is the same (ARGB), else null. Returns a problem the first time it's seen.
     */
    fun sample(nowMillis: Long, framesRun: Long, framesShown: Long, flat: Int?): Problem? {
        // Nobody looked for a while: the device slept, or the app was left. The time away isn't the picture's (asleep halfway
        // through a door's fade, it read as black for minutes the moment the game went on: PD-Y2KUPS).
        val away = nowMillis - lastLook > gapMillis || nowMillis < lastLook
        lastLook = nowMillis
        if (lastRan >= 0 && away) {
            lastRan = framesRun
            lastShown = framesShown
            shownSince = nowMillis
            flatSince = if (flat != null) nowMillis else -1L
            flatColor = flat ?: 0
            return null
        }
        if (lastRan < 0) {
            lastRan = framesRun
            lastShown = framesShown
            shownSince = nowMillis
            if (flat != null) { flatSince = nowMillis; flatColor = flat }
            return null
        }
        val running = framesRun > lastRan
        lastRan = framesRun
        if (framesShown != lastShown || !running) {
            // Frames reached the screen, or nothing ran (paused, asleep): nothing stuck.
            lastShown = framesShown
            shownSince = nowMillis
            notShownFired = false
        }
        if (flat == null || flat != flatColor || !running) {
            flatSince = if (flat != null && running) nowMillis else -1L
            flatColor = flat ?: 0
            if (flat == null) flatFired = false
        } else if (flatSince < 0L) {
            flatSince = nowMillis
        }
        if (!notShownFired && running && nowMillis - shownSince >= stuckMillis) {
            notShownFired = true
            return Problem.NOT_SHOWN
        }
        if (!flatFired && flatSince >= 0L && nowMillis - flatSince >= flatMillis) {
            flatFired = true
            lastFlatColor = flatColor
            return Problem.FLAT
        }
        return null
    }

    companion object {
        const val STUCK_MILLIS = 5_000L
        const val FLAT_MILLIS = 15_000L

        /** Longer than this between two looks (a few a second while the game runs), and the time isn't counted. */
        const val GAP_MILLIS = 2_000L

        /** A DS game's menu page, or a screen before the overworld (HeartGold's main menu), with its touch screen lit
         * ([state] = the field read): a top screen all one colour there is the page's own. */
        fun plainTopPage(state: Int): Boolean = state and GameField.DARK_BOTTOM == 0 && (state and GameField.MENU != 0 ||
            state and GameField.TOUCH != 0 && state and (GameField.SCREEN or GameField.BATTLE) == 0)

        /**
         * The picture's colour when it's all one: [pixels] (RGBA bytes, as the cores' frame buffers hold them) sampled on
         * a grid of [grid] x [grid] points. Null when two differ, or the frame is empty.
         */
        fun flatColor(pixels: ByteArray, width: Int, height: Int, grid: Int = 8): Int? {
            if (pixels.size < width * height * 4) return null
            return flatColor(width, height, grid) { pixels[it] }
        }

        /** The same over any buffer: [byteAt] gives the byte at an index of the RGBA frame. */
        fun flatColor(width: Int, height: Int, grid: Int = 8, byteAt: (Int) -> Byte): Int? {
            if (width <= 0 || height <= 0) return null
            var first = 0
            var any = false
            for (gy in 0 until grid) for (gx in 0 until grid) {
                val x = (gx * 2 + 1) * width / (grid * 2)
                val y = (gy * 2 + 1) * height / (grid * 2)
                val i = (y * width + x) * 4
                // RGB only: the alpha byte isn't the picture's.
                val c = (byteAt(i).toInt() and 0xFF shl 16) or (byteAt(i + 1).toInt() and 0xFF shl 8) or (byteAt(i + 2).toInt() and 0xFF)
                if (!any) { first = c; any = true } else if (c != first) return null
            }
            return if (any) (0xFF shl 24) or first else null
        }
    }
}
