package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import com.pokedaisy.app.companion.data.RomCategory

/**
 * The library's cover for a game with no art: its kind ([RomCategory]) as its initials in a 3 x 5 pixel font over
 * diagonal stripes, in the category's colour - GB grey, GBC yellow, GBA purple, NDS turquoise, 3DS lime, Wii light blue, HACK red. All on one
 * grid, so every block is the same whole number of screen pixels at any size.
 */
@Composable
fun CategoryArt(category: RomCategory, modifier: Modifier = Modifier) {
    val look = CategoryLooks.of(category)
    if (modernView) { ModernCategoryArt(category, look, modifier); return }
    Canvas(modifier = modifier) { clipRect {
        val cell = kotlin.math.floor(minOf(size.width, size.height) / GRID).coerceAtLeast(1f)
        val left = kotlin.math.floor((size.width - cell * GRID) / 2f)
        val top = kotlin.math.floor((size.height - cell * GRID) / 2f)
        // The backdrop: diagonal stripes in two shades, over the whole box (not just the grid).
        drawRect(look.back)
        val cols = kotlin.math.ceil(size.width / cell).toInt()
        val rows = kotlin.math.ceil(size.height / cell).toInt()
        for (y in 0 until rows) for (x in 0 until cols) {
            if ((x + y) % 4 < 1) drawRect(look.stripe, Offset(x * cell, y * cell), Size(cell, cell))
        }
        fun plot(gx: Int, gy: Int, c: Color) = drawRect(c, Offset(left + gx * cell, top + gy * cell), Size(cell, cell))
        // The initials, centred, a shadow one cell below (a diagonal one tangled with the one-cell strokes).
        val glyphs = category.label.map { PixelFont.glyph(it) }
        val width = glyphs.sumOf { it.first().length } + glyphs.size - 1
        val y0 = (GRID - PixelFont.HEIGHT) / 2
        for (pass in 0..1) {
            var x = (GRID - width) / 2
            for (g in glyphs) {
                g.forEachIndexed { r, line ->
                    line.forEachIndexed { c, ch ->
                        if (ch == '1') {
                            if (pass == 0) plot(x + c, y0 + r + 1, look.shadow) else plot(x + c, y0 + r, look.text)
                        }
                    }
                }
                x += g.first().length + 1
            }
        }
    } }
}

/** VIEW MODERN's cover: the category's colour top to bottom, two soft rings, its name in bold rounded letters. */
@Composable
private fun ModernCategoryArt(category: RomCategory, look: CategoryLook, modifier: Modifier) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier, contentAlignment = androidx.compose.ui.Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Canvas(androidx.compose.ui.Modifier.matchParentSize()) { clipRect {
            drawRect(androidx.compose.ui.graphics.Brush.linearGradient(
                listOf(androidx.compose.ui.graphics.lerp(look.back, Color.White, 0.22f), look.back, androidx.compose.ui.graphics.lerp(look.back, Color.Black, 0.12f)),
                start = Offset.Zero, end = Offset(size.width, size.height),
            ))
            val r = size.minDimension
            drawCircle(Color.White.copy(alpha = 0.10f), r * 0.62f, Offset(size.width * 0.95f, size.height * 0.05f))
            drawCircle(Color.White.copy(alpha = 0.08f), r * 0.42f, Offset(size.width * 0.05f, size.height * 1.0f))
        } }
        val sp = with(androidx.compose.ui.platform.LocalDensity.current) { (side * if (category.label.length > 3) 0.27f else 0.33f).toSp() }
        androidx.compose.material3.Text(
            category.label, color = Color.White, fontSize = sp, maxLines = 1,
            fontFamily = com.pokedaisy.app.companion.ui.theme.FontSource.get().modern(),
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            style = androidx.compose.ui.text.TextStyle(shadow = if (com.pokedaisy.app.companion.TextShadows.off) null else androidx.compose.ui.graphics.Shadow(look.shadow.copy(alpha = look.shadowAlpha), Offset(0f, 2f), 6f)),
        )
    }
}

// Wide enough for the widest name (HACK: 15 cells) with a cell or more to spare each side.
private const val GRID = 18

/** A category's colours: the backdrop and its stripes, the letters and their shadow. */
class CategoryLook(
    val back: Color, val stripe: Color, val text: Color, val shadow: Color,
    /** MODERN's letters' shadow: stronger on a light colour (Wii, 3DS), so the white still reads. */
    val shadowAlpha: Float = 0.35f,
)

/** The RANDOM quick view's colours, and the die [drawRandomBadge] puts on a randomized game's cover. */
val RandomLook = CategoryLook(Color(0xFF3A9E4A), Color(0xFF2F8A3E), Color(0xFFFFFFFF), Color(0xFF0E3F17))

/** A die showing five, in [RandomLook]'s green: D its dark outline, G the face, W a pip. */
private val RANDOM_DIE = listOf(
    ".DDDDDDDDDD.",
    "DGGGGGGGGGGD",
    "DGWWGGGGWWGD",
    "DGWWGGGGWWGD",
    "DGGGGGGGGGGD",
    "DGGGGWWGGGGD",
    "DGGGGWWGGGGD",
    "DGGGGGGGGGGD",
    "DGWWGGGGWWGD",
    "DGWWGGGGWWGD",
    "DGGGGGGGGGGD",
    ".DDDDDDDDDD.",
)

/**
 * A randomized game's mark: [RANDOM_DIE] in the cover's bottom-right corner, about a quarter of its width (a third of a
 * small thumbnail's), in whole screen pixels per die pixel (so it stays crisp from the list's thumbnail to the grid's
 * cover), [inset] die pixels in.
 */
fun DrawScope.drawRandomBadge(inset: Int = 2) {
    val n = RANDOM_DIE.size
    // A list row's thumbnail is small: the die takes a bigger share of it, or it reads as a speck.
    val share = if (size.width < 240f) 0.36f else 0.25f
    val px = maxOf(2f, kotlin.math.floor(size.width * share / n))
    val left = size.width - (n + inset) * px
    val top = size.height - (n + inset) * px
    if (modernView) {
        with(ModernArt) { die(left, top, n * px, RandomLook.shadow, RandomLook.back, RandomLook.text) }
        return
    }
    for ((y, row) in RANDOM_DIE.withIndex()) for ((x, ch) in row.withIndex()) {
        val c = when (ch) { 'D' -> RandomLook.shadow; 'G' -> RandomLook.back; 'W' -> RandomLook.text; else -> continue }
        drawRect(c, Offset(left + x * px, top + y * px), Size(px, px))
    }
}

object CategoryLooks {
    private fun c(rgb: Long) = Color(0xFF000000 or rgb)

    private val GB = CategoryLook(c(0x8A8A94), c(0x7A7A84), c(0xFFFFFF), c(0x3A3A42))
    private val GBC = CategoryLook(c(0xF5C524), c(0xE6B312), c(0xFFFFFF), c(0x8A5A00))
    private val GBA = CategoryLook(c(0x6A35A8), c(0x5A2A94), c(0xFFFFFF), c(0x24093F))
    private val NDS = CategoryLook(c(0x1FB8AA), c(0x17A396), c(0xFFFFFF), c(0x0A4C46))
    // 3DS lime, Wii light blue (the user's call, 2026-11-29), each as light as white letters still read on.
    private val N3DS = CategoryLook(c(0x56A81E), c(0x4A9618), c(0xFFFFFF), c(0x1E4206), shadowAlpha = 0.6f)
    private val WII = CategoryLook(c(0x2E9BDF), c(0x268BCB), c(0xFFFFFF), c(0x0A3A5E), shadowAlpha = 0.6f)
    private val HACK = CategoryLook(c(0xD9302E), c(0xC22422), c(0xFFFFFF), c(0x5C0A0A))

    fun of(category: RomCategory): CategoryLook = when (category) {
        RomCategory.GB -> GB
        RomCategory.GBC -> GBC
        RomCategory.GBA -> GBA
        RomCategory.NDS -> NDS
        RomCategory.N3DS -> N3DS
        RomCategory.WII -> WII
        RomCategory.HACK -> HACK
    }
}

/** The 3 x 5 pixel letters the category names need (N is 4 wide, W 5). */
private object PixelFont {
    const val HEIGHT = 5

    private val GLYPHS = mapOf(
        '3' to listOf("110", "001", "010", "001", "110"),
        'A' to listOf("010", "101", "111", "101", "101"),
        'B' to listOf("110", "101", "110", "101", "110"),
        'C' to listOf("011", "100", "100", "100", "011"),
        'D' to listOf("110", "101", "101", "101", "110"),
        'G' to listOf("011", "100", "101", "101", "011"),
        'H' to listOf("101", "101", "111", "101", "101"),
        'I' to listOf("111", "010", "010", "010", "111"),
        'K' to listOf("101", "101", "110", "101", "101"),
        'N' to listOf("1001", "1101", "1011", "1001", "1001"),
        'S' to listOf("011", "100", "010", "001", "110"),
        'W' to listOf("10001", "10001", "10101", "10101", "01010"),
    )

    fun glyph(c: Char): List<String> = GLYPHS[c] ?: listOf("000", "000", "000", "000", "000")
}
