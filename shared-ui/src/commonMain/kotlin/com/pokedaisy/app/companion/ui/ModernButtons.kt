package com.pokedaisy.app.companion.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.UiStyle
import com.pokedaisy.app.companion.ui.theme.themedStylePalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * VIEW MODERN's buttons, tabs and tab bar (the user's design, 2026-12-17, after the 3DS games' capsules): a thin white rim,
 * a line in a darker shade of the button's own colour, the face, a slight shadow. A light button (the usual one) is a pale
 * wash of the accent, its line pale too. A 3DS game in its own look adds a barely visible pattern of its own ([Look]).
 * [DrawScope.modernButton] / [DrawScope.modernBar] draw them. Battle Revolution keeps its glass ([modernButtons] false).
 */
internal val modernButtons: Boolean get() = modernView && !com.pokedaisy.app.companion.data.battleRevolution

internal object ModernButtons {
    /** Whose touch the faces carry: our own shapes, after each game's menus. */
    enum class Look { PLAIN, XY, ORAS, SM, USUM }

    /** The running 3DS game's, while it wears its own look (IN GAME on GAME COLORS). */
    val look: Look
        get() = when (CompanionSkins.current) {
            CompanionSkins.POKEMON_XY -> Look.XY
            CompanionSkins.POKEMON_ORAS -> Look.ORAS
            CompanionSkins.POKEMON_SM -> if (activeGame == GameKind.POKEMON_ULTRA_SUN || activeGame == GameKind.POKEMON_ULTRA_MOON) Look.USUM else Look.SM
            else -> Look.PLAIN
        }

    /** Kept under a button's face for its shadow. */
    val lift: Dp = 2.dp

    /** The main button's and the open tab's colour: the menus' own (the THEME's, the game's on GAME COLORS). */
    val accent: Color
        get() = when (look) {
            Look.XY -> Color(0xFF3C9A36)
            Look.ORAS -> Color(0xFFDB7A1E)
            Look.SM, Look.USUM -> Color(0xFF4A5CDA)
            Look.PLAIN -> {
                // A Game Boy game's windows have no style palette: the theme's. NAVIGATOR's title band is near black: its tab's.
                val style = OptionColors.style ?: themedStylePalette(UiStyle.MODERN, OptionColors.dark, AppColors.theme.hue, accent = AppColors.theme.accentHue)
                val tab = style?.tabOpen.takeIf { OptionColors.navTabs }
                if (tab != null) lerp(tab.face, tab.low, 0.5f) else style?.titleFill ?: Color(0xFF3D6FE0)
            }
        }

    /** What a light button is washed with. */
    private val wash: Color get() = if (look == Look.ORAS) Color(0xFF6E7488) else accent

    /** A light button's words. */
    val text: Color
        get() = if (OptionColors.dark || AppColors.theme.text != null && look == Look.PLAIN) OptionColors.label else shade(wash, 0.42f)

    /** The tab bar's words: the closed tabs'. */
    val tabText: Color get() = OptionColors.style?.tab?.text ?: OptionColors.label

    /** The thin rim round everything: white, a soft light line on a dark page. */
    val rim: Color get() = if (OptionColors.dark) lerp(OptionColors.listFill, Color.White, 0.2f) else Color.White

    /** The tab bar's face. */
    val bar: Color get() = if (OptionColors.dark) lerp(OptionColors.listFill, Color.White, 0.04f) else Color.White

    /** A light button's line, and its face's top and bottom. */
    fun light(of: Color = wash): Triple<Color, Color, Color> {
        val paper = if (OptionColors.dark) OptionColors.listFill else Color.White
        return if (OptionColors.dark) Triple(lerp(paper, of, 0.6f), lerp(paper, of, 0.34f), lerp(paper, of, 0.24f))
        else Triple(lerp(paper, of, 0.4f), lerp(paper, of, 0.12f), lerp(paper, of, 0.21f))
    }

    /** A button that can't be pressed now, whatever its colour when it can: its line, its face and its words (the user's call, 2026-12-20: the
     * main button's blue at half strength was as dark as its grey words). Flat and neutral, the words clear of the face. */
    val off: Triple<Color, Color, Color>
        get() = if (OptionColors.dark) Triple(lerp(OptionColors.listFill, Color.White, 0.13f), lerp(OptionColors.listFill, Color.White, 0.06f), lerp(OptionColors.listFill, Color.White, 0.52f))
        else Triple(Color(0xFFD3D8E2), Color(0xFFEBEEF3), Color(0xFF747C8E))

    /** The pattern's colour on a light face. */
    val grain: Color get() = wash

    val shadow: Color get() = if (OptionColors.dark) Color.Black else shade(wash, 0.3f)

    /** [c]'s own hue, darker by [k] and a little stronger. */
    fun shade(c: Color, k: Float): Color {
        val m = maxOf(c.red, c.green, c.blue)
        fun f(x: Float) = ((x - (m - x) * 0.12f) * k).coerceIn(0f, 1f)
        return Color(f(c.red), f(c.green), f(c.blue))
    }

    /** [c] dark enough for white letters (3.1:1, large or bold text); a yellow turns to orange rather than mud. */
    fun readable(c: Color): Color {
        var x = Color(c.red, c.green, c.blue)
        while (1.05f / (x.luminance() + 0.05f) < (if (OptionColors.contrast) WHITE_ON_CONTRAST else WHITE_ON))
            x = if (x.red > x.green && x.green > x.blue) Color(x.red * 0.99f, x.green * 0.96f, x.blue * 0.95f) else lerp(shade(x, 0.97f), Color.Black, 0.005f)
        return x
    }

    /** White text's least contrast on a solid face. */
    const val WHITE_ON = 3.1f
    /** ...and with HIGH CONTRAST. */
    private const val WHITE_ON_CONTRAST = 7f
}

/** A button's label: Nunito's medium weight ([GbaText]). */
internal val LocalButtonText = staticCompositionLocalOf { false }

/** A button's label is a little smaller than the text round it. */
internal fun GbaTextMetrics.forButton() = GbaTextMetrics(px, u, fontSize * BUTTON_TEXT, fontPixel * BUTTON_TEXT, lineHeight * BUTTON_TEXT, rowHeight)
private const val BUTTON_TEXT = 0.9f

/** The corner a button may have at most: smaller ones are capsules. */
internal val BUTTON_CORNER = 28.dp

/**
 * A button over the element, [ModernButtons.lift] short of its bottom for the shadow. [base] null = a light one ([wash]: in
 * this colour, RAINBOW's closed tabs). [battle]: one of the battle's big buttons, with a soft wave in its face. [chip]: the
 * open tab inside the tab bar, which is its rim: no rim or shadow of its own, so the gap round it is the same on every side.
 */
internal fun DrawScope.modernButton(
    base: Color?, enabled: Boolean = true, battle: Boolean = false, chip: Boolean = false, corner: Dp = BUTTON_CORNER, wash: Color? = null,
) {
    val a = 1f
    val d = 1.dp.toPx()
    val full = Size(size.width, size.height - if (chip) 0f else ModernButtons.lift.toPx())
    if (full.width <= 0f || full.height <= 0f) return
    if (!enabled) {
        // No rim, no shadow: it lies flat.
        val (edge, face, _) = ModernButtons.off
        val round = minOf(full.minDimension / 2f, corner.toPx())
        drawRoundRect(edge, size = full, cornerRadius = CornerRadius(round))
        drawRoundRect(face, Offset(d, d), Size(full.width - 2 * d, full.height - 2 * d), CornerRadius((round - d).coerceAtLeast(1f)))
        return
    }
    val big = full.height > 70 * d && corner == BUTTON_CORNER
    val r = minOf(full.minDimension / 2f, corner.toPx())
    // A hair of a rim, and the button's own line clearly wider than it, the light ones' most of all (the user's call, 2026-12-20).
    val outer = if (chip) 0f else (if (big) 1f else 0.65f) * d
    val line = (if (base == null) 1.7f else if (big) 2.6f else 1.9f) * d
    fun rect(b: Brush, i: Float) = drawRoundRect(b, Offset(i, i), Size(full.width - 2 * i, full.height - 2 * i), CornerRadius((r - i).coerceAtLeast(1f)), alpha = a)
    fun flat(c: Color, i: Float) = rect(SolidColor(c), i)
    fun down(vararg s: Pair<Float, Color>) = Brush.verticalGradient(*s, startY = 0f, endY = full.height)
    if (!chip) {
        modernShadow(full, r, a)
        flat(ModernButtons.rim, 0f)
    }
    val inner = outer + line
    val clip = Path().apply { addRoundRect(RoundRect(inner, inner, full.width - inner, full.height - inner, CornerRadius((r - inner).coerceAtLeast(1f)))) }
    val look = ModernButtons.look
    if (base != null) {
        val c = ModernButtons.readable(base)
        flat(ModernButtons.shade(c, 0.62f), outer)
        rect(down(0f to ModernButtons.shade(c, 0.9f), 0.45f to c, 1f to c), inner)
        // Light gathered at the bottom, only just.
        clipPath(clip) {
            drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.12f), Color.Transparent), Offset(full.width / 2, full.height), maxOf(full.width * 0.45f, full.height)), size = full, alpha = a)
            pattern(look, full, Color.White, GRAIN * a, battle)
        }
    } else {
        val (lineColor, top, low) = if (wash == null) ModernButtons.light() else ModernButtons.light(wash)
        flat(lineColor, outer)
        rect(down(0f to top, 0.4f to top, 1f to low), inner)
        if (look != ModernButtons.Look.PLAIN || battle) clipPath(clip) { pattern(look, full, ModernButtons.grain, GRAIN * a, battle) }
    }
}

/**
 * A card that stands alone on its page (setup's welcome), framed as the buttons are, only fainter: a thin light rim, a pale line of
 * the accent inside it, the window's own face (the user's call, 2026-12-20). [corner] is the rim's.
 */
internal fun DrawScope.modernCard(corner: Dp) {
    val d = 1.dp.toPx()
    val r = minOf(size.minDimension / 2f, corner.toPx())
    val face = OptionColors.listFill
    // [drawSoftShadow] widens its corners by the skin's scale: the card's own here.
    CompanionSkins.MODERN.dropShadow?.let { drawSoftShadow(it, r / CompanionSkins.current.radiusScale) }
    fun flat(c: Color, i: Float) = drawRoundRect(c, Offset(i, i), Size(size.width - 2 * i, size.height - 2 * i), CornerRadius(r - i))
    flat(if (OptionColors.dark) lerp(face, Color.White, 0.14f) else Color.White, 0f)
    flat(lerp(face, ModernButtons.accent, if (OptionColors.dark) 0.34f else 0.2f), d)
    flat(face, 2.5f * d)
}

/** The slight shadow under a button and the tab bar. */
private fun DrawScope.modernShadow(s: Size, r: Float, a: Float = 1f) {
    val color = ModernButtons.shadow
    // A dark page swallows a faint one.
    val k = if (OptionColors.dark) 2f else 1f
    val d = 1.dp.toPx()
    listOf(1.6f to 0.07f, 0.8f to 0.10f, 0f to 0.14f).forEach { (g, al) ->
        val e = g * d
        drawRoundRect(color, Offset(-e, -e + 1.6f * d), Size(s.width + 2 * e, s.height + 2 * e), CornerRadius(r + e), alpha = al * k * a)
    }
}

/** The tab bar (or rail): a capsule on the buttons' shadow, its ends running along the open tab's [MODERN_BAR_PAD] inside. */
internal fun DrawScope.modernBar() {
    val s = Size(size.width, size.height - ModernButtons.lift.toPx())
    val r = minOf(s.minDimension / 2f, (BUTTON_CORNER + MODERN_BAR_PAD).toPx())
    modernShadow(s, r)
    drawRoundRect(ModernButtons.bar, size = s, cornerRadius = CornerRadius(r))
    if (OptionColors.dark) {
        val hair = 1.dp.toPx()
        drawRoundRect(ModernButtons.rim, Offset(hair / 2, hair / 2), Size(s.width - hair, s.height - hair), CornerRadius(r - hair / 2), style = Stroke(hair))
    }
}

/** The room round the open tab in the bar. */
internal val MODERN_BAR_PAD = 3.dp

/** How much of the pattern shows. */
private const val GRAIN = 0.13f

/** A game's own touch in the face, barely there. */
private fun DrawScope.pattern(look: ModernButtons.Look, s: Size, c: Color, al: Float, battle: Boolean) {
    val h = s.height
    val w = s.width
    val cy = h / 2
    val u = minOf(h, 70.dp.toPx(), w * 0.24f)
    when (look) {
        // X / Y: the round icon disc's rings, from the left end, a ring's edge at the right.
        ModernButtons.Look.XY -> {
            drawCircle(c, u * 0.62f, Offset(u * 0.12f, cy), alpha = al)
            drawCircle(c, u * 0.86f, Offset(u * 0.12f, cy), alpha = al * 0.8f, style = Stroke(u * 0.07f))
            drawCircle(c, u * 0.86f, Offset(w - u * 0.12f, cy), alpha = al * 0.8f, style = Stroke(u * 0.07f))
        }
        // Omega Ruby / Alpha Sapphire: cells thinning out from the right end, over a light / dark split. One path a column.
        ModernButtons.Look.ORAS -> {
            drawRect(Color.Black, Offset(0f, h * 0.52f), Size(w, h), alpha = al * 0.3f)
            val q = (u * 0.13f).coerceAtLeast(3.dp.toPx())
            val dx = q * sqrt(3f) * 1.08f
            val dy = q * 1.62f
            val cols = (minOf(w * 0.26f, 110.dp.toPx()) / dx).toInt() + 1
            for (col in 0..cols) {
                val cells = Path()
                for (row in 0..(h / dy).toInt() + 1) {
                    val x = w - col * dx - (if (row % 2 == 1) dx / 2 else 0f)
                    for (i in 0..5) {
                        val t = PI / 6 + i * PI / 3
                        val px = x + (q * cos(t)).toFloat()
                        val py = row * dy + (q * sin(t)).toFloat()
                        if (i == 0) cells.moveTo(px, py) else cells.lineTo(px, py)
                    }
                    cells.close()
                }
                drawPath(cells, c, alpha = (al * 1.5f * (1f - col / (cols + 1f))).coerceAtLeast(0f))
            }
        }
        // Sun / Moon: curved bands sweeping in from both ends.
        ModernButtons.Look.SM -> for (side in 0..1) {
            val x0 = if (side == 0) 0f else w
            val k = if (side == 0) 1f else -1f
            for (at in SM_BANDS) drawCircle(c, u * 1.3f, Offset(x0 + k * (u * at - u * 1.3f), cy), alpha = al * 0.42f)
        }
        // Ultra Sun / Ultra Moon: a flower at each end.
        ModernButtons.Look.USUM -> for (side in 0..1) {
            val o = Offset(if (side == 0) u * 0.06f else w - u * 0.06f, if (side == 0) h * 0.62f else h * 0.4f)
            // A round petal, its notch towards the middle.
            val petal = Path().apply {
                moveTo(o.x, o.y - u * 0.14f)
                cubicTo(o.x - u * 0.42f, o.y - u * 0.36f, o.x - u * 0.34f, o.y - u * 0.86f, o.x - u * 0.06f, o.y - u * 0.78f)
                cubicTo(o.x + u * 0.02f, o.y - u * 0.9f, o.x + u * 0.44f, o.y - u * 0.7f, o.x, o.y - u * 0.14f)
                close()
            }
            for (i in 0..4) withTransform({ rotate(i * 72f + if (side == 0) -18f else 18f, o) }) { drawPath(petal, c, alpha = al) }
            drawCircle(c, u * 0.1f, o, alpha = al * 1.2f)
        }
        // The app's own: nothing on a menu's buttons, a soft wave on the battle's big ones.
        ModernButtons.Look.PLAIN -> if (battle && h > 60.dp.toPx()) drawPath(Path().apply {
            moveTo(0f, h * 0.68f)
            cubicTo(w * 0.28f, h * 0.38f, w * 0.5f, h * 0.98f, w, h * 0.5f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }, Color.Black, alpha = al * 0.55f)
    }
}

private val SM_BANDS = floatArrayOf(0.95f, 0.68f, 0.42f)
