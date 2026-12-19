package com.pokedaisy.app.companion.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * Dark mode for palettes sampled from the games (the bags' windows): each colour keeps its hue, so a
 * game's bag still reads as its own - FireRed's cream turns a dark warm brown, Emerald's blue a deep
 * navy - while its lightness is mapped into a dark range. A window's layers keep their order (the dark
 * outline outside, lighter bands in), the way the OPTION windows' dark versions are built.
 */

/** A window surface (fill, frame band, icon box): lightness into 0.09..0.24, saturation well down (a cream
 * at full strength turned olive). */
fun Color.nightSurface(): Color = remap { l -> 0.09f + 0.15f * l to 0.3f }

/** Text drawn on a [nightSurface]: dark ink turns light (0.93 for black), keeping a hint of its hue. */
fun Color.nightInk(): Color = remap { l -> 0.93f - 0.22f * l to 0.5f }

/** A text shadow: light mode's sits between the text and the window; here it does too, a step over the window. */
fun Color.nightShadow(): Color = remap { l -> 0.16f + 0.15f * l to 0.3f }

/**
 * A window colour in a theme's [hue] (ThemeSpec): greys and whites take the hue, [wash] of full colour at mid
 * lightness and less towards white and black (white itself a faint tint, a step under pure white), keeping their
 * lightness, so a window keeps its build (dark outline, lighter bands, text over its shadow) the way dark mode's
 * twins do. Colours of their own (saturation over 0.5: HP greens, field-move blue) are left alone.
 */
fun Color.themed(hue: Float, wash: Float): Color {
    if (alpha == 0f || wash <= 0f) return this
    val (h, s, l) = hsl(red, green, blue)
    if (s > 0.5f) return this
    // Already in the theme's hue (a menu style's palette moved to it, [rehued]): left as it is.
    if (s >= 0.08f && abs(((h - hue + 540f) % 360f) - 180f) < 4f) return this
    val l2 = if (l > 0.95f) 0.95f + (l - 0.95f) * 0.4f else l
    val edge = abs(2f * l2 - 1f)
    // Text-dark greys a little calmer than the window bands, or labels read as coloured ink.
    val reach = (1f - edge * edge * edge) * (if (l2 < 0.5f) 0.55f + 0.6f * l2 else 1f)
    val (r, g, b) = rgb(hue, max(s * 0.5f, wash * reach), l2)
    return Color(r, g, b, alpha)
}

/**
 * A palette colour moved to [to]'s hue, its saturation and lightness kept, when its own hue is in [from] (a menu style's
 * family: SUMMARY MINT's greens and teals, MODERN's blues); greys and colours outside it (the foe's reds, the cursor's
 * pink) stay. How a THEME, and RETRO's blue default, recolour a whole style rather than only its greys.
 */
fun Color.rehued(from: ClosedFloatingPointRange<Float>, to: Float, calmed: Boolean = true): Color {
    if (alpha == 0f) return this
    val (h, s, l) = hsl(red, green, blue)
    if (s < 0.04f || h !in from) return this
    // Greens and yellows read far brighter than a blue at the same saturation and lightness (MINT and FOREST glared in
    // MODERN): calmer there, the strong colours a little darker too. A game's own colour ([calmed] false) stays as it is.
    val calm = if (calmed && to in 45f..175f) 0.6f else 1f
    val s2 = if (s > 0.35f) s * calm else s
    val l2 = if (calm < 1f && s > 0.35f && l in 0.45f..0.9f) l - 0.06f else l
    val (r, g, b) = rgb(to, s2, l2)
    return Color(r, g, b, alpha)
}

/** [rehued] for callers that have their own `rehued` in scope. */
object ThemeHue {
    fun Color.rehue(from: ClosedFloatingPointRange<Float>, to: Float): Color = rehued(from, to)
}

/** [c]'s hue, 0-360. */
fun hueOf(c: Color): Float = hsl(c.red, c.green, c.blue).first

/** [c]'s hue (0-359), saturation and lightness (0-100), whole numbers: the theme editor's sliders. */
fun hslOf(c: Color): Triple<Int, Int, Int> = hsl(c.red, c.green, c.blue).let { (h, s, l) ->
    Triple(h.toInt().mod(360), (s * 100).toInt().coerceIn(0, 100), (l * 100).toInt().coerceIn(0, 100))
}

/** A colour from its hue (0-360), saturation and lightness (0-1). */
fun hslColor(h: Float, s: Float, l: Float): Color {
    val (r, g, b) = rgb(((h % 360f) + 360f) % 360f, s, l)
    return Color(r, g, b)
}

/** A theme's backdrop colour at night (DaisyBackdrop's blobs): its hue kept, as a dim glow on the dark page. */
fun Color.nightGlow(): Color {
    val (h, s, _) = hsl(red, green, blue)
    val (r, g, b) = rgb(h, s * 0.6f, 0.26f)
    return Color(r, g, b, alpha)
}

private inline fun Color.remap(f: (Float) -> Pair<Float, Float>): Color {
    if (alpha == 0f) return this
    val (h, s, l) = hsl(red, green, blue)
    val (l2, sk) = f(l)
    // Yellows darken to olive: lean them to amber (a dark cream reads as warm brown, like the bag's tabs).
    val yellow = h in 45f..75f
    val (r, g, b) = rgb(if (yellow) h - 18f else h, s * sk * (if (yellow) 0.7f else 1f), l2.coerceIn(0f, 1f))
    return Color(r, g, b, alpha)
}

internal fun hsl(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
    val mx = max(r, max(g, b))
    val mn = min(r, min(g, b))
    val l = (mx + mn) / 2f
    val d = mx - mn
    if (d == 0f) return Triple(0f, 0f, l)
    val s = d / (1f - abs(2f * l - 1f))
    val h = when (mx) {
        r -> ((g - b) / d).mod(6f)
        g -> (b - r) / d + 2f
        else -> (r - g) / d + 4f
    } * 60f
    return Triple(h, s, l)
}

private fun rgb(h: Float, s: Float, l: Float): Triple<Float, Float, Float> {
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f).mod(2f) - 1f))
    val m = l - c / 2f
    val (r, g, b) = when ((h / 60f).toInt().coerceIn(0, 5)) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Triple((r + m).coerceIn(0f, 1f), (g + m).coerceIn(0f, 1f), (b + m).coerceIn(0f, 1f))
}
