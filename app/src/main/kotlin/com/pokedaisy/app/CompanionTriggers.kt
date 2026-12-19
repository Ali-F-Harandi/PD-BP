package com.pokedaisy.app

/**
 * Who L2 / R2 are for on a two-screen device. They're the game's (FF HOLD, SPEED CYCLE), but after a touch on the
 * companion they're that screen's, so its SETTINGS step their group tabs, until the player presses any other of the
 * game's buttons. Only where the open page takes them: elsewhere in the companion they stay the game's
 * ([PokeDaisyActivity]'s companionTriggerTakes).
 *
 * Also one press per pull: a pad may report a trigger both as a key and as an axis, which stepped two tabs.
 */
class CompanionTriggers {
    enum class Source(internal val bit: Int) { KEY(1), AXIS(2) }

    /** The last thing the player used was the companion's screen. */
    var onCompanion = false
        private set

    private val held = HashMap<Int, Int>()

    /** A finger went down on the companion's screen. */
    fun companionTouched() { onCompanion = true }

    /** A button of the game's (not a trigger), its stick, or a touch on its picture. */
    fun gameUsed() { onCompanion = false }

    /** [code] went down by [source]: true for a pull's first report only. */
    fun down(code: Int, source: Source): Boolean {
        val before = held[code] ?: 0
        held[code] = before or source.bit
        return before == 0
    }

    fun up(code: Int, source: Source) {
        val left = (held[code] ?: return) and source.bit.inv()
        if (left == 0) held.remove(code) else held[code] = left
    }

    /** Releases that will never come here (a rebind's, the game left). */
    fun clear() { held.clear() }
}
