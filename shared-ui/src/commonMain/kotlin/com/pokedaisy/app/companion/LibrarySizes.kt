package com.pokedaisy.app.companion

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * The library's item sizes, a step per LIBRARY VIEW that R3 cycles (the user's call, 2026-11-29): LIST bigger, then
 * smaller, then back; GRID and SPOTLIGHT one, two more across, then one fewer (5, 6, 7, 4 on the Thor, by the screen's
 * width elsewhere: [across]). Compose state, kept by the host in Prefs.librarySizes ([save]).
 */
object LibrarySizes {
    private val steps = mutableStateMapOf<LibraryLayout, Int>()

    /** Where a change is kept (the host: Prefs.librarySizes). */
    var save: ((String) -> Unit)? = null

    /** The steps a view cycles through, from its default (0); none = R3 does nothing there. */
    fun cycleOf(layout: LibraryLayout): List<Int> = when (layout) {
        LibraryLayout.LIST -> listOf(0, 1, -1)
        LibraryLayout.GRID, LibraryLayout.SPOTLIGHT -> listOf(0, 1, 2, -1)
        else -> emptyList()
    }

    fun step(layout: LibraryLayout): Int = steps[layout] ?: 0

    /** The next size of [layout]; false when it has none. */
    fun cycle(layout: LibraryLayout): Boolean {
        val c = cycleOf(layout)
        if (c.isEmpty()) return false
        steps[layout] = c[(c.indexOf(step(layout)).coerceAtLeast(0) + 1) % c.size]
        save?.invoke(encode())
        return true
    }

    fun load(saved: String) {
        steps.clear()
        for (part in saved.split(',')) {
            val (v, s) = part.split(':').takeIf { it.size == 2 } ?: continue
            val layout = LibraryLayout.entries.getOrNull(v.trim().toIntOrNull() ?: -1) ?: continue
            val step = s.trim().toIntOrNull()?.takeIf { it in cycleOf(layout) } ?: continue
            if (step != 0) steps[layout] = step
        }
    }

    fun encode(): String = steps.entries.filter { it.value != 0 }.sortedBy { it.key.ordinal }.joinToString(",") { "${it.key.ordinal}:${it.value}" }

    /** How many across in [width] for [layout]: one per [ACROSS] (5 in the Thor's library), plus its step. */
    fun across(width: Dp, layout: LibraryLayout): Int =
        ((width / ACROSS).roundToInt().coerceAtLeast(2) + step(layout)).coerceAtLeast(1)

    private val ACROSS = 150.dp
}
