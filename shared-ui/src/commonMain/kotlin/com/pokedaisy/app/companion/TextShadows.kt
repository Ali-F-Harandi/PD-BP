package com.pokedaisy.app.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * SETTINGS > TEXT SHADOWS: the drop shadow under the app's text, and under GAME FONT's letters over the game. An outline all
 * round the letters (the DS and 3DS battle looks) stays: it's what makes them readable over a picture. Text that draws a shadow
 * of its own instead of through GbaText asks [of] or [off]. (Nothing from ui here: ui-preview's data module compiles this file without it.)
 */
object TextShadows {
    var on by mutableStateOf(true)

    /** No drop shadows now. */
    val off: Boolean get() = FlaggedFeatures.accessibility && !on

    /** Where a change is kept (SharedStartup: Prefs.textShadows). */
    var onChange: ((Boolean) -> Unit)? = null

    fun set(v: Boolean) {
        on = v
        onChange?.invoke(v)
    }

    /** [shadow], or nothing at all while they're off. */
    fun of(shadow: Color): Color = if (off) Color.Transparent else shadow

    /** [ink] on a tag or button of [fill]: white on a pale one (ICE, STEEL) only reads by its shadow, so without it it's black. */
    fun ink(ink: Color, fill: Color): Color = when {
        !off || contrast(ink, fill) >= MIN_CONTRAST -> ink
        contrast(Color.Black, fill) > contrast(Color.White, fill) -> Color.Black
        else -> Color.White
    }

    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance() + 0.05f
        val y = b.luminance() + 0.05f
        return maxOf(x, y) / minOf(x, y)
    }

    private const val MIN_CONTRAST = 2.5f
}
