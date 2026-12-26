package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.ui.theme.gameFontDrawnIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.DialogueFont
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.TextColors
import com.pokedaisy.app.companion.TextPair
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.hslColor
import com.pokedaisy.app.companion.ui.theme.hslOf

/** MY COLORS' ready ones, for the letters and the box alike: the soft ones too, black on white tires some readers. */
private val READY: List<Pair<String, Int>> = listOf(
    "WHITE" to 0xFFFFFFFF, "CREAM" to 0xFFFFF4D6, "YELLOW" to 0xFFFFE640, "MINT" to 0xFFBFF5CF, "SKY" to 0xFFBFE3FF, "PINK" to 0xFFFFD0DC,
    "BLACK" to 0xFF000000, "DARK GREY" to 0xFF2E2E36, "NAVY" to 0xFF14264A, "FOREST" to 0xFF123A22, "WINE" to 0xFF4A1524, "COCOA" to 0xFF3B2718,
).map { (n, c) -> tk(n) to c.toInt() }

/** TEXT COLORS' row, for both screens. [supported]: the running game's letters can be drawn. */
fun textColorsRow(prefs: Prefs, supported: Boolean, openPage: () -> Unit) = SettingRow(
    tk("TEXT COLORS"), if (supported) prefs.textColors.label else tk("N/A"), enabled = supported, opensPage = supported,
    subtitle = if (supported) "High contrast, or your own colors, for the game's text" else "Unavailable in this game",
    labelBadge = NewFeatures.badge(NewFeatures.TEXT_COLORS),
) { if (supported) openPage() }

/** The page's rows; [changed] after each change. */
fun textColorsRows(prefs: Prefs, asks: RowAsks, changed: () -> Unit): List<SettingRow> {
    val now = prefs.textColors
    val mine = prefs.myTextColors
    fun set(pair: TextPair) { prefs.myTextColors = pair; changed() }

    /** One of the two: a ready colour, then any by its hue, saturation and lightness. */
    fun color(title: String, subtitle: String?, color: Int?, none: Boolean, put: (Int?) -> TextPair): List<SettingRow> {
        val name = if (color == null) tk("NONE") else READY.firstOrNull { it.second == color }?.first ?: ThemeHex.of(color)
        val ready = SettingRow(title, name, labelIcon = color?.let { colorSwatch(Color(it)) }, subtitle = subtitle) {
            asks.pick(title, (if (none) listOf(tk("NONE")) else emptyList()) + READY.map { it.first }, name, { l -> READY.firstOrNull { it.first == l }?.let { colorSwatch(Color(it.second)) } }) { l ->
                set(put(READY.firstOrNull { it.first == l }?.second))
            }
        }
        if (color == null) return listOf(ready)
        val (h, s, l) = hslOf(Color(color))
        fun slider(label: String, v: Int, range: IntRange, make: (Int) -> Color) =
            SettingRow(tk(label), "$v", slider = SettingSlider(v, range, 5) { set(put(make(it).toArgb())) }) {}
        return listOf(
            ready,
            slider("HUE", h, 0..355) { hslColor(it.toFloat(), s / 100f, l / 100f) },
            slider("SATURATION", s, 0..100) { hslColor(h.toFloat(), it / 100f, l / 100f) },
            slider("LIGHTNESS", l, 0..100) { hslColor(h.toFloat(), s / 100f, it / 100f) },
        )
    }
    return buildList {
        add(SettingRow(
            tk("COLORS"), now.label,
            subtitle = "The game's own letters can't change color: SMOOTH BOLD goes on with these".takeIf { prefs.dialogueFont == DialogueFont.GAME },
        ) {
            asks.pick(tk("COLORS"), TextColors.entries.map { it.label }, now.label, { label ->
                val c = TextColors.entries.first { it.label == label }
                (if (c == TextColors.MINE) mine else c.pair)?.let(::pairSwatch)
            }) { l -> prefs.textColors = TextColors.entries.first { it.label == l }; changed() }
        })
        if (now == TextColors.MINE) {
            add(groupTitle(tk("LETTERS")))
            addAll(color(tk("LETTERS COLOR"), null, mine.letters, none = false) { mine.copy(letters = it ?: mine.letters) })
            add(groupTitle(tk("TEXT BOX")))
            addAll(color(tk("BOX COLOR"), "NONE keeps the game's own background".takeIf { mine.box == null }, mine.box, none = true) { mine.copy(box = it) })
        }
    }
}

private object ThemeHex { fun of(argb: Int) = "#" + (argb and 0xFFFFFF).toString(16).uppercase().padStart(6, '0') }

/** A pair as a disc: its box with its letters in the middle. */
private fun pairSwatch(p: TextPair): @Composable () -> Unit = {
    Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
        colorSwatch(Color(p.box ?: p.shadow))()
        Box(Modifier.fillMaxWidth(0.5f).align(androidx.compose.ui.Alignment.Center)) { colorSwatch(Color(p.letters))() }
    }
}

/** An invented conversation in what's picked now, over the page's rows. */
@Composable
fun TextColorsPreview(prefs: Prefs, m: GbaTextMetrics, modifier: Modifier = Modifier) {
    val pair = prefs.textPair
    val font = gameFontDrawnIn(prefs.dialogueFont.label)
    val letters = pair?.letters?.let { Color(it) } ?: GAME_INK
    val shadow = if (pair == null) GAME_SHADOW else if (pair.box == null) Color(pair.shadow) else Color.Transparent
    OptionListWindow(m, modifier) {
        Column(Modifier.fillMaxWidth().padding(m.u * 5), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
            Box(Modifier.fillMaxWidth().clip(PixelRoundedShape(m.u * 4)).background(GAME_FRAME).padding(m.u * 3)) {
                Column(
                    Modifier.fillMaxWidth().background(pair?.box?.let { Color(it) } ?: GAME_PAPER).padding(horizontal = m.u * 6, vertical = m.u * 4),
                    verticalArrangement = Arrangement.spacedBy(m.u * 2),
                ) {
                    GbaText(tr("What a lovely day for a walk!"), letters, shadow, m, font = font)
                    GbaText(tr("Which way are you going?"), letters, shadow, m, font = font)
                }
            }
            val note = when {
                pair == null -> null
                pair.hardToRead -> "These two colors are hard to read together"
                pair.box == null -> "How well it reads depends on each screen of the game"
                else -> null
            }
            note?.let { GbaText(tr(it), OptionColors.label, OptionColors.labelShadow, m, maxLines = 2) }
        }
    }
}

// The preview's own conversation box: what a game's looks like, not the app's colours.
private val GAME_INK = Color(0xFF606060)
private val GAME_SHADOW = Color(0xFFD0D0C8)
private val GAME_PAPER = Color(0xFFFFFFFF)
private val GAME_FRAME = Color(0xFF7FB4D8)
