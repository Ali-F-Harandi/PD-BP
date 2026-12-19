package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A short message over a screen, where Android would show a toast (the ZOOM step, a DS LAYOUT's name, "Library refreshed:
 * ..."): the app's white title window ([OptionTitleWindow]'s frame and fill) with the text in FONT TYPE's font, so it follows
 * THEME, VIEW, DARK MODE and a game's colours like every other window; MODERN floats it on its soft shadow. Up to four
 * lines, at most [maxWidth] wide.
 *
 * Over a game ([overGame]) the window is see-through, the letters solid: the game runs on behind it, and FAST FORWARD's message
 * stays a while (the old plain one was see-through too, and players missed it).
 *
 * Hosted by the game's stage (PokeDaisyActivity's `showHud`) and by the other screens' `AppToast`: a system toast can't
 * take the app's font. [tone] gives the alerts their own window whatever the theme ([MessageTone]).
 */
@Composable
fun AppMessage(text: String, modifier: Modifier = Modifier, maxWidth: Dp = 420.dp, overGame: Boolean = false, tone: MessageTone = MessageTone.PLAIN) {
    val m = rememberGbaTextMetrics(1f)
    val u = m.u
    val layers = tone.layers ?: OptionColors.headerLayers
    val fill = tone.fill ?: OptionColors.headerFill
    val ink = tone.ink ?: OptionColors.headerText
    val shadow = tone.shadow ?: OptionColors.headerShadow
    // An alert stays solid over the game too: it's there to be noticed, its letters picked for its own fill.
    val seeThrough = overGame && tone == MessageTone.PLAIN
    Box(modifier.widthIn(max = maxWidth)) {
        Box(
            Modifier
                .matchParentSize()
                // The whole window faded as one: its frame's layers lie over each other.
                .then(if (seeThrough) Modifier.graphicsLayer { alpha = OVER_GAME_ALPHA } else Modifier)
                .drawBehind {
                    val r = 2 * u.toPx()
                    if (modernView && !seeThrough) CompanionSkins.MODERN.dropShadow?.let { drawSoftShadow(it, r) }
                    drawLayeredBox(layers.inPx(u.toPx()), fill, radius = r)
                },
        )
        // KeepCaps: the caller's sentence as written (MODERN's sentence case would lower "ZOOM" and the setting names).
        Box(Modifier.padding(horizontal = u * 10, vertical = u * 5)) {
            KeepCaps { GbaText(text, ink, shadow, m, maxLines = 4) }
        }
    }
}

/** How solid the window is over a game: the game shows through, the letters still read on a bright one. */
private const val OVER_GAME_ALPHA = 0.6f

/**
 * An [AppMessage]'s colours: PLAIN is the theme's title window; the alerts keep theirs in every theme, so a shiny never reads
 * as anything else (an uncaught Pokémon's line in the same window was taken for a shiny's). SHINY: gold.
 * UNCAUGHT: the NEW tags' green.
 */
enum class MessageTone(val layers: List<Pair<Color, Int>>?, val fill: Color?, val ink: Color?, val shadow: Color?) {
    PLAIN(null, null, null, null),
    SHINY(listOf(Color(0xFF5C3A00) to 1, Color(0xFFFFEBA6) to 1), Color(0xFFE8A818), Color(0xFF3A2400), Color(0xFFF7D46A)),
    UNCAUGHT(listOf(Color(0xFF103F1A) to 1, Color(0xFF9BE3A6) to 1), Color(0xFF2F9E44), Color(0xFFFFFFFF), Color(0xFF135C24)),
}
