package com.pokedaisy.app.companion.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate

/**
 * The PokeDaisy flower as a snowflake, worn with a snowy theme (CHRISTMAS; the user's request, 2026-12-01): the logo's
 * eight petals made crystal arms with two pairs of side branches, the top ones light blue (the user's pick over red:
 * it stands out on the red header) and the bottom ones white, split by the same dark band, round the same yellow ring
 * and white centre. Pixel art ([SNOW_LOGO_ROWS] in [SNOW_LOGO_PALETTE], RETRO) and its smooth twin
 * ([drawModernSnowLogo], MODERN). Ours.
 */
val SNOW_LOGO_ROWS = listOf(
    "...............KK...............",
    ".............KKHRKK.............",
    "............KHRRRRDK............",
    ".......K....KKRRRDKK....K.......",
    ".....KKHKK.KHRKRRKHDK.KKHKK.....",
    "....KHRRKHK.KRRRRRDK.KHKRRRK....",
    "....KRRRKRK..KKRRKK..KRKRRRK....",
    "...KHRRRRRK...KRRK...KRRRRRDK...",
    "....KKKRRRK...KRRK...KRRRKKK....",
    "....KHRRRRRK..KRDK..KHRRRRDK....",
    ".....KKKKRRRKKKKKKKKHRDKKKK.....",
    "....K....KRDKKYYYYKKRDK....K....",
    "..KKHK....KKYYyyyyYYKK....KHKK..",
    ".KHKRRK...KKYyyKKyyYKK...KHDKHK.",
    ".KRRKRKKKKKYyyKwwKyyYKKKKKRKHRK.",
    "KKKKKKKKKKKYYKwwwwKYYKKKKKKKKKKK",
    "KKKKKKKKKKKYYKwwwwKYYKKKKKKKKKKK",
    ".KWSKWKKKKKYYYKwwKYYYKKKKKWKWWK.",
    ".KSKWSK...KKYYYKKYYYKK...KWWKSK.",
    "..KKSK....KKYYYYYYYYKK....KSKK..",
    "....K....KWWKKYYYYKKWWK....K....",
    ".....KKKKWWSKKKKKKKKWWWKKKK.....",
    "....KWWWWWSK..KWWK..KWWWWWSK....",
    "....KKKWWWK...KWWK...KWWWKKK....",
    "...KWWWWWWK...KWWK...KWWWWWSK...",
    "....KWWWKWK..KKWWKK..KWKWWWK....",
    "....KWWWKSK.KWWWWWWK.KSKWWSK....",
    ".....KKSKK.KWSKWWKWSK.KKSKK.....",
    ".......K....KKWWWWKK....K.......",
    "............KWWWWWSK............",
    ".............KKWSKK.............",
    "...............KK...............",
)

/** The logo's palette with its reds made ice blues: 'R' the arm, 'D' its shade, 'H' its highlight. */
val SNOW_LOGO_PALETTE: Map<Char, Color> = LOGO_PALETTE + mapOf(
    'R' to Color(0xFF8ECDF4), 'D' to Color(0xFF4C8ED2), 'H' to Color(0xFFD8F1FF),
)

/** [SNOW_LOGO_ROWS] drawn smooth, as [drawModernLogo] draws the flower: the arms as rounded strokes over a dark outline. */
fun DrawScope.drawModernSnowLogo() {
    val s = size.minDimension
    val c = Offset(size.width / 2f, size.height / 2f)
    val ink = Color(0xFF26222A)
    val ice = Color(0xFFA6DAF8)
    val iceLow = Color(0xFF4C8ED2)
    val white = Color(0xFFFFFFFF)
    val whiteLow = Color(0xFFC9CDD8)
    val armW = s * 0.085f
    val branchW = s * 0.06f
    val out = s * 0.035f
    // One arm along +x from the centre: the spine and two pairs of branches, each line [extra] wider (the outline pass).
    fun arm(angle: Float, brush: Brush?, color: Color, extra: Float) = rotate(angle, c) {
        fun line(a: Offset, b: Offset, w: Float) =
            if (brush != null) drawLine(brush, a, b, w + extra, StrokeCap.Round) else drawLine(color, a, b, w + extra, StrokeCap.Round)
        line(Offset(c.x + s * 0.17f, c.y), Offset(c.x + s * 0.44f, c.y), armW)
        for ((r, len) in listOf(0.29f to 0.13f, 0.375f to 0.085f)) {
            val root = Offset(c.x + s * r, c.y)
            for (sign in listOf(-1f, 1f)) {
                val tip = Offset(root.x + s * len * 0.64f, root.y + sign * s * len * 0.77f)
                line(root, tip, branchW)
            }
        }
    }
    val angles = listOf(0f, 45f, 90f, 135f, 180f, 225f, 270f, 315f)
    // The outline under every arm, then the arms: canvas angles, 0 right and 90 down; the upper half ice blue, the lower
    // white, the two side arms split by the band.
    for (a in angles) arm(a, null, ink, 2 * out)
    fun fill(a: Float, top: Color, low: Color) = arm(a, Brush.linearGradient(listOf(top, low), Offset(c.x - s / 2, c.y - s / 2), Offset(c.x + s / 2, c.y + s / 2)), top, 0f)
    for (a in listOf(45f, 90f, 135f)) fill(a, white, whiteLow)
    for (a in listOf(225f, 270f, 315f)) fill(a, ice, iceLow)
    for (a in listOf(0f, 180f)) {
        clipRect(bottom = c.y) { fill(a, ice, iceLow) }
        clipRect(top = c.y) { fill(a, white, whiteLow) }
    }
    // The band across the middle, the centre: a yellow ring, a white button (drawModernLogo's).
    drawRect(ink, Offset(c.x - s * 0.47f, c.y - s * 0.022f), Size(s * 0.94f, s * 0.044f))
    drawCircle(ink, s * 0.2f, c)
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF0A0), Color(0xFFF2C21C)), c, s * 0.18f), s * 0.17f, c)
    drawCircle(ink, s * 0.095f, c)
    drawCircle(white, s * 0.065f, c)
}
