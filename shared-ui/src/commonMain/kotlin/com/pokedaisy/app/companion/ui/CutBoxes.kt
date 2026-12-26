package com.pokedaisy.app.companion.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import kotlin.math.ceil

/*
 * VIEW RETRO's bordered boxes (the user's pick, 2026-12-17, of the corners tried): one dark line with small corners cut at 45
 * degrees, a face in two tones split past the middle with faint light rows over it, a soft shadow. For windows, cards, bands, tabs
 * and the plain buttons; the battle's buttons, the party slots and the HUD draw their own.
 */

/** The boxes wear the border: RETRO's own menus ([OptionColors.style]), so not the Game Boy games' windows, nor Battle
 * Revolution's glass. */
internal val cutBoxes: Boolean
    get() = !modernView && OptionColors.style != null && !com.pokedaisy.app.companion.data.battleRevolution

/** The next [OptionListWindow] has folder tabs down its whole left side ([TabRail]): its left corners stay square, so the first
 * and last tab meet it with no notch between. */
internal val LocalTabsBeside = androidx.compose.runtime.staticCompositionLocalOf { false }

/** GBA pixels a corner loses each way, at most. */
internal const val CUT_CORNER = 2.5f

/** What a corner that loses [cut] px loses [inset] px further in, all round (further out: negative). */
private fun cornerAt(cut: Float, inset: Float) = (cut - inset * 0.586f).coerceAtLeast(0f)

/** A box this [size] at [at] with its corners cut at 45 degrees, each by so many px. */
internal fun cutCornersPath(size: Size, topLeft: Float, topRight: Float = topLeft, bottomRight: Float = topLeft, bottomLeft: Float = topLeft, at: Offset = Offset.Zero): Path {
    val r = at.x + size.width
    val b = at.y + size.height
    return Path().apply {
        moveTo(at.x + topLeft, at.y); lineTo(r - topRight, at.y); lineTo(r, at.y + topRight); lineTo(r, b - bottomRight)
        lineTo(r - bottomRight, b); lineTo(at.x + bottomLeft, b); lineTo(at.x, b - bottomLeft); lineTo(at.x, at.y + topLeft); close()
    }
}

/** The button's box in this scope, [px] screen px a GBA pixel: [top] over [low] inside [line]. */
internal fun DrawScope.drawCutButton(top: Color, low: Color, px: Float, line: Color = cutLine, shadow: Boolean = true) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val cut = boxCut(px)
    if (shadow) translate(0.3f * px, 1.2f * px) { drawPath(cutCornersPath(size, cut), Color(0x55081018)) }
    val edge = cutLineWidth(px)
    val inner = Size(w - 2 * px, h - 2 * px)
    if (inner.width <= 0f || inner.height <= 0f) { drawPath(cutCornersPath(size, cut), line); return }
    val c = cornerAt(cut, px)
    val night = OptionColors.dark
    drawPath(
        cutCornersPath(inner, c, at = Offset(px, px)),
        Brush.verticalGradient(
            0f to lerp(top, Color.White, if (night) 0.14f else 0.45f), 0.1f to lerp(top, Color.White, if (night) 0.04f else 0.08f), 0.52f to lerp(top, low, 0.22f),
            0.58f to lerp(low, Color.White, 0.06f), 0.95f to low, 1f to lerp(low, Color.White, if (night) 0.05f else 0.16f),
            startY = px, endY = h - px,
        ),
    )
    // Its faint rows, every other pixel, as wide as the face is there.
    val rowTint = Color.White.copy(alpha = if (night) 0.025f else 0.17f)
    var y = 2 * px
    while (y < h - 2 * px) {
        val edge = minOf(y - px, h - 2 * px - y)
        val inset = px + (c - edge).coerceAtLeast(0f)
        drawRect(rowTint, Offset(inset, y), Size(w - 2 * inset, px))
        y += 2 * px
    }
    drawCutLine(cut, edge, line)
}

/** How thick the line is, [px] screen px a GBA pixel. */
internal fun cutLineWidth(px: Float) = 1.1f * px

/**
 * The dark line just inside a box's edge (this scope's, or [size] at [at]), its corners losing [cut] px, [width] px thick all
 * round; both its sides fade over a couple of screen px, as the game's own picture is scaled up smoothly. Over the face, so
 * nothing of that shows past it.
 */
internal fun DrawScope.drawCutLine(
    cut: Float, width: Float, color: Color, at: Offset = Offset.Zero, size: Size = this.size,
    /** The left corners square ([LocalTabsBeside]). */
    squareTopLeft: Boolean = false, squareBottomLeft: Boolean = false,
) {
    /** From [out] px outside the edge to [w] px inside it: four strips and four little corners. One hollow path as large as a
     * window would be painted on the CPU by older renderers. */
    fun ring(out: Float, w: Float, alpha: Float) {
        if (size.width <= 2 * w || size.height <= 2 * w) return
        val l = at.x - out
        val t = at.y - out
        val r = at.x + size.width + out
        val b = at.y + size.height + out
        val thick = w + out
        val outer = cornerAt(cut, -out)
        val inner = thick + cornerAt(cut, w)
        // The strips start on whole screen pixels, so no seam shows.
        val x0 = kotlin.math.ceil(l + inner)
        val x1 = kotlin.math.floor(r - inner)
        val y0 = kotlin.math.ceil(t + inner)
        val y1 = kotlin.math.floor(b - inner)
        if (x1 > x0) for (y in floatArrayOf(t, b - thick)) drawRect(color, Offset(x0, y), Size(x1 - x0, thick), alpha)
        if (y1 > y0) for (x in floatArrayOf(l, r - thick)) drawRect(color, Offset(x, y0), Size(thick, y1 - y0), alpha)
        /** The corner at ([x], [y]), [sx] / [sy] pointing into the box, its strips starting at [ex] / [ey]. */
        fun corner(x: Float, y: Float, sx: Float, sy: Float, ex: Float, ey: Float, square: Boolean = false) = drawPath(Path().apply {
            val o = if (square) 0f else outer
            val i = if (square) thick else inner
            moveTo(x + sx * o, y); lineTo(ex, y); lineTo(ex, y + sy * thick); lineTo(x + sx * i, y + sy * thick)
            lineTo(x + sx * thick, y + sy * i); lineTo(x + sx * thick, ey); lineTo(x, ey); lineTo(x, y + sy * o); close()
        }, color, alpha)
        corner(l, t, 1f, 1f, x0, y0, squareTopLeft)
        corner(r, t, -1f, 1f, x1, y0)
        corner(r, b, -1f, -1f, x1, y1)
        corner(l, b, 1f, -1f, x0, y1, squareBottomLeft)
    }
    ring(0.5f, width + 0.5f, 0.3f)
    ring(0f, width, 1f)
}

/** The line round the boxes and buttons: the menus' darkest. */
internal val cutLine: Color get() = OptionColors.style?.button?.outline?.let { OptionColors.tint(it) } ?: if (OptionColors.dark) Color(0xFF060B18) else Color(0xFF181C29)

/** The line a window with these frame [layers] gets: the menus', or the frame's own colour where that says something. */
internal fun cutFrameColor(layers: List<Pair<Color, Float>>) = layers.first().first.let { if (OptionColors.windowLine(it)) cutLine else it }

/** ... and how thick: a frame of its own colour up to two GBA pixels. */
internal fun cutFrameWidth(layers: List<Pair<Color, Float>>, px: Float) =
    if (OptionColors.windowLine(layers.first().first)) cutLineWidth(px)
    else layers.sumOf { it.second.toDouble() }.toFloat().coerceIn(cutLineWidth(px), 2 * px)

/** How much this box's corners lose: [CUT_CORNER], less on a small one. */
internal fun DrawScope.boxCut(px: Float) = minOf(size.height * 0.2f, size.width * 0.2f, CUT_CORNER * px)

/**
 * A window or a card of the companion in the same look as the buttons: the dark line, the small corners, the soft shadow, and
 * [fill] in two tones with faint rows over it - split past the middle on a low box (a title, a card), as a button is; a tall
 * one only deepens towards its foot, so nothing cuts through what's written on it. The open sides run on past the edge (a
 * title joined to its list, a tab into its window). [line]: another colour round it ([lineWidth] px thick), a picked one's.
 * [flat]: [fill] as it is, the rows alone over it (a row among others). [squareTopLeft], [squareBottomLeft]: no cut where a tab
 * beside it ends level with it ([LocalTabsBeside]).
 */
internal fun DrawScope.drawCutPanel(
    fill: Color, px: Float, line: Color = cutLine, lineWidth: Float = cutLineWidth(px),
    openRight: Boolean = false, openBottom: Boolean = false, openTop: Boolean = false, openLeft: Boolean = false, shadow: Boolean = true,
    flat: Boolean = false, squareTopLeft: Boolean = false, squareBottomLeft: Boolean = false,
) {
    if (size.width <= 0f || size.height <= 0f) return
    val cut = boxCut(px)
    val run = cut + lineWidth + 2f
    val at = Offset(if (openLeft) -run else 0f, if (openTop) -run else 0f)
    val box = Size(size.width - at.x + if (openRight) run else 0f, size.height - at.y + if (openBottom) run else 0f)
    // (The line fades a little past the box, the shadow lies under it.)
    val room = 2 * px + 2f
    clipRect(
        if (openLeft) 0f else -room, if (openTop) 0f else -room,
        size.width + if (openRight) 0f else room, size.height + if (openBottom) 0f else room,
    ) {
        val topLeft = if (squareTopLeft) 0f else cut
        val bottomLeft = if (squareBottomLeft) 0f else cut
        if (shadow) drawPath(cutCornersPath(box, topLeft, cut, cut, bottomLeft, at + Offset(0.3f * px, 1.2f * px)), Color(0x40081018))
        val inset = lineWidth / 2
        val c = cornerAt(cut, inset)
        val face = cutCornersPath(
            Size(box.width - 2 * inset, box.height - 2 * inset), if (squareTopLeft) 0f else c, c, c, if (squareBottomLeft) 0f else c, at + Offset(inset, inset),
        )
        if (flat) drawPath(face, fill) else drawPath(face, cutTones(fill, size.height, px))
        drawCutRows(fill, px, lineWidth, openLeft, openRight, cut)
        drawCutLine(cut, lineWidth, line, at, box, squareTopLeft, squareBottomLeft)
    }
}

/** [fill] as the face of a box [height] px tall ([drawCutPanel]). */
internal fun cutTones(fill: Color, height: Float, px: Float): Brush {
    val paper = minOf(fill.red, fill.green, fill.blue) > 0.8f
    // Towards the line's own colour (the theme's), not grey: white paper stays cool, a band stays its hue.
    val low = lerp(fill, cutLine, if (OptionColors.dark) 0.3f else if (paper) 0.1f else 0.16f)
    if (height <= LOW_BOX * px) return Brush.verticalGradient(
        0f to lerp(fill, Color.White, if (OptionColors.dark) 0.1f else if (paper) 0.5f else 0.28f), 0.5f to lerp(fill, low, 0.12f), 0.57f to lerp(fill, low, 0.75f), 1f to low,
        startY = 0f, endY = height,
    )
    return Brush.verticalGradient(0f to lerp(fill, Color.White, if (paper) 0.4f else 0.06f), 0.35f to fill, 1f to lerp(fill, low, 0.45f), startY = 0f, endY = height)
}
/** GBA pixels: a box no taller than this has a button's two tones. */
private const val LOW_BOX = 44

/** The faint rows, every other GBA pixel, inside the line. */
private fun DrawScope.drawCutRows(fill: Color, px: Float, lineWidth: Float, openLeft: Boolean, openRight: Boolean, cut: Float) {
    val light = minOf(fill.red, fill.green, fill.blue) > 0.8f
    val tint = if (light) cutLine.copy(alpha = 0.03f) else Color.White.copy(alpha = if (OptionColors.dark) 0.018f else 0.06f)
    val left = if (openLeft) 0f else lineWidth
    val right = size.width - if (openRight) 0f else lineWidth
    // (Clear of the cut corners, where the line runs across.)
    val rows = cutRowCount(size.height, cut, px)
    if (rows <= 0) return
    // One fill that repeats, not a rectangle a row: a long list's window is thousands of rows tall, all recorded again each
    // time it's drawn (an ANR on the Duo, Crashlytics fe7bc073).
    drawRect(
        Brush.verticalGradient(
            0f to tint, 0.5f to tint, 0.5f to tint.copy(alpha = 0f), 1f to tint.copy(alpha = 0f),
            startY = cut, endY = cut + 2 * px, tileMode = TileMode.Repeated,
        ),
        Offset(left, cut), Size(right - left, (2 * rows - 1) * px),
    )
}

/** How many of [drawCutRows]' rows a box [height] px tall has: one every 2 GBA pixels between its cut corners. */
internal fun cutRowCount(height: Float, cut: Float, px: Float): Int =
    if (px <= 0f) 0 else ceil((height - 2 * cut) / (2 * px)).toInt().coerceAtLeast(0)

/** The same corners, dark line and shadow round something with a picture of its own (the PC's box and panel); every other
 * look leaves it as it is. */
internal fun Modifier.cutFrame(u: Dp): Modifier = if (!cutBoxes) this else drawWithContent {
    val px = u.toPx()
    val cut = boxCut(px)
    translate(0.3f * px, 1.2f * px) { drawPath(cutCornersPath(size, cut), Color(0x40081018)) }
    drawContent()
    drawCutLine(cut, cutLineWidth(px), cutLine)
    // Clipped round, not cut: cheap on every renderer, and the line covers the difference.
}.clip(RoundedCornerShape(u * CUT_CORNER * 1.7f))
