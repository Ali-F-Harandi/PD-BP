package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color

/**
 * Small marks on what a physical button does (L and R beside the library's pills, on setup's BACK and NEXT), only where there are
 * buttons to press: [shown] while a controller is attached, a handheld's own counted (the user's ask, 2026-12-20).
 */
object PadHints {
    var shown by mutableStateOf(false)
}

/** A shoulder button's shape in the tab chips' colours: its top outer corner (L's left, R's right) is the big rounded one. */
internal fun Modifier.shoulderKey(left: Boolean, u: androidx.compose.ui.unit.Dp): Modifier = drawBehind {
    val px = u.toPx()
    // As round as the key allows (half its narrower side), like a shoulder button's top.
    val big = minOf(size.width, size.height) / 2f
    val small = 2 * px
    // The chip's own layers, then its idle fill, each a layer's width in.
    var inset = 0f
    for ((color, width) in OptionColors.chipLayers.inPx(px) + (OptionColors.tabIdleFill to 0f)) {
        val r = { r: Float -> (r - inset).coerceAtLeast(0f) }
        drawPath(
            pixelCornersPath(
                Size(size.width - 2 * inset, size.height - 2 * inset),
                topLeft = r(if (left) big else small), topRight = r(if (left) small else big),
                bottomRight = r(small), bottomLeft = r(small),
                step = px, offset = Offset(inset, inset),
            ),
            color,
        )
        inset += width
    }
}

/** A shoulder button standing beside what it steps ([letter]: L, R, L2, R2). A tap steps it too; never a D-pad stop. */
@Composable
fun PadKey(letter: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val m = rememberGbaTextMetrics(1f)
    val quiet = remember { MutableInteractionSource() }
    val height = m.lineHeight + m.u * 4
    Box(
        modifier.height(height).widthIn(min = height).shoulderKey(letter.startsWith("L"), m.u)
            .focusProperties { canFocus = false }
            .soundClickable(interactionSource = quiet, indication = null, onClick = onClick)
            .padding(horizontal = m.u * 4),
        contentAlignment = Alignment.Center,
    ) { GbaText(letter, OptionColors.label, OptionColors.labelShadow, m, bold = gameBoldLabels()) }
}

/** The button that presses an [OptionButton], on it: its letter in the label's own [ink], a size down, in a thin key. */
@Composable
internal fun PadMark(letter: String, ink: Color, m: GbaTextMetrics, modifier: Modifier = Modifier) {
    val small = rememberGbaTextMetrics(0.8f * m.fontPixel / m.px)
    val line = small.lineHeight
    Row(
        modifier.height(line).widthIn(min = line).drawBehind {
            val r = androidx.compose.ui.geometry.CornerRadius(size.height * if (letter.first() in "LR") 0.28f else 0.5f)
            if (modernView) {
                drawRoundRect(ink.copy(alpha = 0.16f), cornerRadius = r)
                drawRoundRect(ink.copy(alpha = 0.6f), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(size.height / 16f))
            } else {
                val px = m.u.toPx()
                drawPixelRoundRect(ink.copy(alpha = 0.16f), radius = 2 * px, step = px)
                drawPixelRoundFrame(ink.copy(alpha = 0.6f), Offset.Zero, size, radius = 2 * px, width = px, step = px)
            }
        }.padding(horizontal = small.u * 3),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) { GbaText(letter, ink, Color.Transparent, small) }
}

/** What scrolls in a row (or a column, [vertical]) fading out towards an end with more past it: [fadingScroll]'s, over any backdrop. */
internal fun Modifier.fadedEnds(scroll: androidx.compose.foundation.ScrollState, vertical: Boolean = false): Modifier =
    // A layer of its own only while there's something to scroll: it would cut the pieces' shadows off at its edges.
    graphicsLayer {
        compositingStrategy = if (scroll.maxValue in 1 until Int.MAX_VALUE) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }.drawWithContent {
        drawContent()
        if (scroll.maxValue !in 1 until Int.MAX_VALUE) return@drawWithContent
        val fade = 24.dp.toPx()
        fun edge(left: Int, from: Float, to: Float) {
            val k = (left / fade).coerceIn(0f, 1f)
            if (k <= 0f) return
            val colors = listOf(Color.Black.copy(alpha = 1f - k), Color.Black)
            if (vertical) drawRect(if (from < to) Brush.verticalGradient(colors, from, to) else Brush.verticalGradient(colors.reversed(), to, from),
                Offset(0f, minOf(from, to)), Size(size.width, fade), blendMode = BlendMode.DstIn)
            else drawRect(if (from < to) Brush.horizontalGradient(colors, from, to) else Brush.horizontalGradient(colors.reversed(), to, from),
                Offset(minOf(from, to), 0f), Size(fade, size.height), blendMode = BlendMode.DstIn)
        }
        val end = if (vertical) size.height else size.width
        edge(scroll.value, 0f, fade)
        edge(scroll.maxValue - scroll.value, end, end - fade)
    }
