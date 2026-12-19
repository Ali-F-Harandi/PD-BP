package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.i18n.tk

/**
 * SETTINGS > DS TOUCH SCREEN on two screens (com.pokedaisy.app.Prefs.dsTouchPlace): where a DS / 3DS game's touch screen
 * sits on the second display. TOP / MIDDLE / BOTTOM keep its own 4:3 with the COMPANION bar in the room it leaves (under it,
 * or over it for BOTTOM; with COMPANION BUTTON off there's no bar and MIDDLE centres it between black); STRETCH fills the
 * display with a tab for the switch. [id] is what Prefs keeps; [label] stays English, the rows translate it.
 */
enum class DsTouchPlace(val id: Int, val label: String) {
    TOP(0, tk("TOP")),
    MIDDLE(1, tk("MIDDLE")),
    BOTTOM(2, tk("BOTTOM")),
    STRETCH(3, tk("STRETCH"));

    companion object {
        fun of(id: Int) = entries.firstOrNull { it.id == id } ?: TOP

        /** Where the touch screen and the bar go on a display [h] tall whose touch screen at its 4:3 is [screenH] tall; the bar
         * is at least [minBar] (0: the switch is hidden, no bar). Not for [STRETCH]. */
        fun arrange(place: DsTouchPlace, h: Int, screenH: Int, minBar: Int): Arranged {
            val free = (h - screenH).coerceAtLeast(0)
            if (minBar <= 0) {
                val top = when (place) { MIDDLE -> free / 2; BOTTOM -> free; else -> 0 }
                return Arranged(barOnTop = false, bar = 0, top = top, touchH = h - free)
            }
            return when (place) {
                MIDDLE -> {
                    // Centred, the bar in the room under it; a bar that needs more room takes it from the gap above first.
                    val bar = maxOf(free - free / 2, minBar).coerceAtMost(h)
                    val gap = minOf(free / 2, (free - bar).coerceAtLeast(0))
                    Arranged(barOnTop = false, bar = bar, top = gap, touchH = h - bar - gap)
                }
                BOTTOM -> maxOf(free, minBar).coerceAtMost(h).let { bar -> Arranged(barOnTop = true, bar = bar, top = bar, touchH = h - bar) }
                else -> maxOf(free, minBar).coerceAtMost(h).let { bar -> Arranged(barOnTop = false, bar = bar, top = 0, touchH = h - bar) }
            }
        }
    }

    /** [top]: where the touch screen's area starts, [touchH] its height; the bar ([bar] tall) above it or below it. */
    data class Arranged(val barOnTop: Boolean, val bar: Int, val top: Int, val touchH: Int)
}
