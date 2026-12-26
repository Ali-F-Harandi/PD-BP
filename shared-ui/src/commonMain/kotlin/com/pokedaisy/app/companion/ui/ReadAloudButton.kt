package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.FieldHudLook
import com.pokedaisy.app.companion.i18n.ModernCase
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.AppFont
import kotlin.math.roundToInt

/**
 * READ ALOUD over the game while someone is talking: on the dialogue box's top edge, at its right end. [core] is the
 * GBA's picture in this box (px), [right] / [top] the dialogue box's corner in the game's pixels, null with no box up. Lit while [on]; its
 * waves move while the voice is [speaking]. Its words are in the box's own letters: GAME FONT's [font], or with none the pixel ones.
 */
@Composable
fun ReadAloudButton(core: Rect?, right: Int?, top: Int?, on: Boolean, speaking: Boolean, look: FieldHudLook, font: ReadAloudFont?, onClick: () -> Unit) {
    if (core == null || core.width <= 0f || right == null || top == null) return
    var waves by remember { mutableIntStateOf(2) }
    LaunchedEffect(speaking) {
        waves = 2
        while (speaking) { kotlinx.coroutines.delay(WAVE_MS); waves = (waves + 1) % 3 }
    }
    val base = LocalDensity.current
    val k = with(base) { (20.dp.toPx() / 16f).roundToInt().coerceAtLeast(2) }
    CompositionLocalProvider(LocalDensity provides Density(k * 16f / 20f, base.fontScale), LocalHudLook provides look.resolved()) {
        val m = rememberGbaTextMetrics()
        val u = m.u
        val game = core.width / 240f
        Box(Modifier.fillMaxSize()) {
            Row(
                Modifier.layout { measurable, c ->
                    val p = measurable.measure(c.copy(minWidth = 0, minHeight = 0))
                    layout(c.maxWidth, c.maxHeight) {
                        p.place((core.left + right * game).roundToInt() - p.width, (core.top + (top - FRAME) * game).roundToInt() - p.height)
                    }
                }
                    .semantics { contentDescription = tr("READ ALOUD") }
                    .hudButtonFace(u, selected = on, shadow = true).soundClickable(onClick = onClick)
                    .padding(horizontal = u * 7, vertical = u * 5),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 5),
            ) {
                PixelArt(
                    SPEAKER, mapOf('1' to ink.text, 'a' to if (waves >= 1) ink.text else ink.text.copy(alpha = 0.2f), 'b' to if (waves >= 2) ink.text else ink.text.copy(alpha = 0.2f)),
                    Modifier.size(u * 14, u * 11),
                )
                val label = ModernCase.of(tr("READ ALOUD"))
                if (font == null) GbaText(label, ink.text, ink.shadow, m, font = AppFont.PIXEL)
                else BasicText(label, maxLines = 1, style = with(LocalDensity.current) {
                    val shade = game.coerceAtLeast(1f) * 0.5f
                    TextStyle(
                        color = ink.text, fontFamily = font.family, fontSize = (CAPITALS * game * font.sizePerCapital).toSp(),
                        shadow = if (com.pokedaisy.app.companion.TextShadows.off) null else Shadow(ink.shadow, Offset(shade, shade)),
                    )
                })
            }
        }
    }
}

/** GAME FONT's letters for a label: [sizePerCapital] is the font's size over the height of its H. */
class ReadAloudFont(val family: FontFamily, val sizePerCapital: Float)

/** The label's capitals in the game's pixels; the box's own are 8 or 9. */
private const val CAPITALS = 7.5f

private const val WAVE_MS = 220L

/** From the text's window up past its frame, in the game's pixels. */
private const val FRAME = 9

/** A loudspeaker: '1' itself, 'a' and 'b' its two waves. */
internal val SPEAKER = listOf(
    ".....11....bb.",
    "....111.....bb",
    "...1111.aa..bb",
    "1111111..aa..b",
    "1111111..aa..b",
    "1111111..aa..b",
    "1111111..aa..b",
    "1111111..aa..b",
    "...1111.aa..bb",
    "....111.....bb",
    ".....11....bb.",
)
