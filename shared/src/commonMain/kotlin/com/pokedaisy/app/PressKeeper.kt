package com.pokedaisy.app

import com.pokedaisy.app.companion.data.CoreKey
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * The player's buttons as the game reads them: once a frame, so a press let go before the next look never happened. A
 * Bluetooth controller on a phone does that all the time (its reports come in bursts, the down and the up together), and
 * so does a busy UI thread (fast-forward) handing over keys that waited. Here every press lasts at least [minTicks] reads,
 * and a button pressed again while its last press is still being shown is let go for [gapTicks] first, so two taps are two.
 * A longer press is passed on as it is, with no delay either way.
 *
 * [held] on every change, [tick] once a read; the caller holds its lock round both ([GbaInput]).
 */
class PressKeeper(var minTicks: Int = MIN_TICKS, var gapTicks: Int = GAP_TICKS, private val clock: TimeSource = TimeSource.Monotonic) {
    private var down = 0      // held now
    private var pending = 0   // pressed and not shown yet
    private var shown = 0     // what the last tick gave
    private val ticks = IntArray(BITS)   // of the press shown, or of the gap after one (negative)
    private var pressedAt = clock.markNow()

    fun held(bits: Int) {
        val fresh = bits and down.inv()
        if (fresh != 0) { pending = pending or fresh; pressedAt = clock.markNow() }
        down = bits
    }

    /** The buttons for this read. */
    fun tick(): Int {
        // Nothing read for a while (paused, a load): a press from before it isn't for now.
        if (pending != 0 && pressedAt.elapsedNow() > STALE) pending = pending and down
        var now = 0
        for (i in 0 until BITS) {
            val bit = 1 shl i
            val on = down and bit != 0
            if (shown and bit != 0) {
                val again = pending and bit != 0 && !(on && bit and DIRECTIONS != 0)
                val opposite = oppositeOf(bit) and down != 0
                when {
                    // Never both ways at once, which no console's D-pad can do.
                    !on && opposite -> { ticks[i] = 0; pending = pending and bit.inv() }
                    ticks[i] < minTicks -> { ticks[i]++; now = now or bit }
                    again -> ticks[i] = 1 - gapTicks
                    // A direction let go and back between two reads is still held (a stick at its edge, a finger sliding).
                    on -> { pending = pending and bit.inv(); now = now or bit }
                    else -> ticks[i] = 0
                }
            } else when {
                ticks[i] < 0 -> ticks[i]++
                on || pending and bit != 0 -> { pending = pending and bit.inv(); ticks[i] = 1; now = now or bit }
            }
        }
        shown = now
        return now
    }

    /** The buttons went elsewhere (the companion, a script): nothing kept for the game. */
    fun clear() {
        down = 0; pending = 0; shown = 0
        ticks.fill(0)
    }

    private fun oppositeOf(bit: Int) = when (bit) {
        CoreKey.UP -> CoreKey.DOWN
        CoreKey.DOWN -> CoreKey.UP
        CoreKey.LEFT -> CoreKey.RIGHT
        CoreKey.RIGHT -> CoreKey.LEFT
        else -> 0
    }

    companion object {
        /** Three frames: the Game Boy games miss less outside their menus, and the DS's 30 fps ones read every other. */
        const val MIN_TICKS = 3
        const val GAP_TICKS = 2
        private const val BITS = 12
        private val DIRECTIONS = CoreKey.UP or CoreKey.DOWN or CoreKey.LEFT or CoreKey.RIGHT
        private val STALE = 250.milliseconds
    }
}
