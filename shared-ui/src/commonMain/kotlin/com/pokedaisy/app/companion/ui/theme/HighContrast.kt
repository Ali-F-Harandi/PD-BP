package com.pokedaisy.app.companion.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.pokedaisy.app.companion.FlaggedFeatures
import com.pokedaisy.app.companion.ui.SkinColors

/**
 * SETTINGS > HIGH CONTRAST, for both screens at once: every window black on white, or white on black in DARK MODE, with
 * thick lines, no text shadows and nothing behind the windows. It goes over the THEME, the game's colours (IN GAME), MY
 * LOOK's pictures and the HUD's LOOK, all of which keep their setting and are back once it's off.
 * [com.pokedaisy.app.companion.ui.OptionColors] takes its colours from here; HighContrastTest holds every pair of them to
 * WCAG's 7:1 for text and 3:1 for lines. The games' own art (types, HP bars, party slots, the map) keeps its colours.
 */
object HighContrast {
    var setting by mutableStateOf(false)

    /** Screenshot tests / ui-preview: forced on or off, whatever the setting. */
    var override: Boolean? = null

    val on: Boolean get() = override ?: (setting && FlaggedFeatures.accessibility)

    fun load() { setting = ThemeStore.current?.highContrast ?: false }

    fun set(on: Boolean) {
        ThemeStore.current?.highContrast = on
        setting = on
    }

    /** The two ends: what's written, what it's written on. */
    fun ink(dark: Boolean) = if (dark) Color.White else Color.Black
    fun paper(dark: Boolean) = if (dark) Color.Black else Color.White

    /** Black or white, whichever reads better on [fill]: the words on a coloured tag (never under 4.5:1). */
    fun inkOn(fill: Color): Color = if (fill.luminance() > 0.179f) Color.Black else Color.White

    /** The cursor's ring: a blue by day, a cyan by night, 3:1 on the paper and on the lines too. */
    fun ring(dark: Boolean) = if (dark) Color(0xFF00C8E8) else Color(0xFF0058FF)

    private fun value(dark: Boolean) = if (dark) Color(0xFFFFE600) else Color(0xFF8A0000)
    private fun foe(dark: Boolean) = if (dark) Color(0xFFFF9C9C) else Color(0xFF8A0000)
    /** Every other row, a touch off the paper. */
    private fun band(dark: Boolean) = if (dark) Color(0xFF1A1A1A) else Color(0xFFF0F0F0)
    private fun selected(dark: Boolean) = if (dark) Color(0xFF10307A) else Color(0xFFFFF0A0)
    private fun line(dark: Boolean) = if (dark) Color(0xFF9A9A9A) else Color(0xFF666666)

    private val windows = HashMap<Pair<Boolean, Boolean>, SkinColors>()
    private val styles = HashMap<Pair<Boolean, Boolean>, UiStylePalette>()

    /** The windows and text; [modern]: VIEW MODERN draws its frames at a share of their width, so they're given more. */
    fun colors(dark: Boolean, modern: Boolean): SkinColors = windows.getOrPut(dark to modern) {
        val ink = ink(dark)
        val paper = paper(dark)
        val frame = listOf(ink to if (modern) 5 else 2)
        val none = Color.Transparent
        SkinColors(
            titleLayers = frame, titleFill = paper, titleText = ink, titleShadow = none,
            listLayers = frame, listFill = paper, rowSelected = selected(dark),
            label = ink, labelShadow = none, value = value(dark), valueShadow = none,
            tabSelectedFill = selected(dark), tabIdleFill = paper,
            onBackdrop = ink, onBackdropShadow = none,
            muted = if (dark) Color(0xFFD0D0D0) else Color(0xFF3A3A3A), mutedShadow = none,
            divider = line(dark), frameDark = ink, frameLight = line(dark),
        )
    }

    /** The menus' build: header and section bands turned round (paper on ink), keys in a solid line, the open tab inked. */
    fun style(dark: Boolean, modern: Boolean): UiStylePalette = styles.getOrPut(dark to modern) {
        val ink = ink(dark)
        val paper = paper(dark)
        val c = colors(dark, modern)
        val none = Color.Transparent
        val key = KeyColors(outline = ink, face = paper, low = paper, depth = ink, text = ink, shadow = none)
        UiStylePalette(
            titleFill = ink, titleText = paper, titleShadow = none, titleLayers = c.titleLayers,
            listFill = paper, listLayers = c.listLayers, stripe = band(dark), rule = null, selected = selected(dark),
            label = ink, labelShadow = none,
            sectionFill = ink, sectionText = paper, sectionShadow = none, arrow = ink,
            separatorDark = line(dark), separatorLight = paper, well = band(dark),
            button = key, tab = key,
            tabOpen = KeyColors(outline = ink, face = ink, low = ink, depth = ink, text = paper, shadow = none, pressed = true),
            // The bands' text is [sectionText]: the foe's red is a dark one by day and a light one by night.
            foeFill = foe(dark), foeShadow = foe(dark),
            cells = CellColors(line = ink, a = paper, b = band(dark), head = ink, headText = paper, headShadow = none),
            foeCells = CellColors(line = foe(dark), a = paper, b = band(dark), head = foe(dark), headText = paper, headShadow = none),
        )
    }
}
