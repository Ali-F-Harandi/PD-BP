package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.ui.theme.pixelFontFamily
import kotlin.math.roundToInt

/**
 * Frames/spacing are sized in "GBA pixels" ([u], a whole number of physical
 * pixels so 1-2u lines stay crisp), following the real bag screen's 2px frame
 * lines. Text is a bit larger than 1:1 with the frame (the game's 16px em
 * would be ~20dp here, which read too small on the handheld): ~1.25x that,
 * rounded so each font pixel is still a whole number of screen pixels (the
 * pixel font's strokes go uneven otherwise); [fontPixel] is one of the font's own pixels (for the GBA drop
 * shadow and the drawn cursor) and [lineHeight] one line of text. Shared by
 * the Items tab (the bag screen) and the Settings tab (the OPTION screen).
 */
@Immutable
class GbaTextMetrics(
    val px: Int,
    val u: Dp,
    val fontSize: TextUnit,
    val fontPixel: Float,
    val lineHeight: Dp,
    val rowHeight: Dp,
)

/**
 * The companion's text a step smaller (-1): a one-screen device with a tall screen (SidePanel: the RP6's, the RP Nova's), where the
 * companion lays out like the Thor's bottom screen and its main text read large. Only text bigger than the 1x secondary
 * text shrinks - one font pixel, never below that size - so the pixel font stays crisp; GBA pixels (paddings) don't change.
 */
val LocalTextStep = androidx.compose.runtime.staticCompositionLocalOf { 0 }

/**
 * The top screen's activities (Library, Settings, setup) on a small window - a phone held upright (narrower than
 * [COMPACT_WINDOW_WIDTH_DP]) or sideways (shorter than [COMPACT_WINDOW_HEIGHT_DP]): their main text a step smaller
 * ([LocalTextStep]), so paragraphs wrap less and a pop-up's buttons stay on screen. The Thor's top screen is neither.
 */
@Composable
fun CompactTextOnSmallWindows(content: @Composable () -> Unit) {
    // The room the activity's content gets (its window, less the system bars), measured: ui-preview has no Configuration.
    androidx.compose.foundation.layout.BoxWithConstraints(androidx.compose.ui.Modifier.fillMaxSize()) {
        val small = maxWidth < COMPACT_WINDOW_WIDTH_DP.dp || maxHeight < COMPACT_WINDOW_HEIGHT_DP.dp
        androidx.compose.runtime.CompositionLocalProvider(
            LocalTextStep provides if (small) -1 else LocalTextStep.current,
            LocalShortScreen provides isShortCompanion(constraints.maxHeight, LocalDensity.current.density),
            content = content,
        )
    }
}

/**
 * The top screen's activities on a short screen, the companion's rule ([isShortCompanion]: the RG DS's 640x480, Gamma's and
 * Android's alike): their text is at its smallest crisp size there already, so the library's fixed sizes give way instead -
 * the GAMES / TOOLS / SETTINGS rail its icons alone, a lower header, tighter gaps, smaller covers, no path under a game
 * (r/PokeDaisy, 2026-11-21: on the RG DS the rail took a quarter of the width and two and a half games showed).
 */
val LocalShortScreen = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * A list that should show more where the screen has room (the Thor's companion: SETTINGS, GUIDE, DEX): the main text a font
 * pixel smaller ([LocalTextStep] -1) where that still leaves three screen pixels a font pixel - so not on a side panel's two,
 * nor where the step is already taken (a short screen, the one-screen window). [LocalDenseText] keeps the subtitles from
 * going below the main text's new size ([subtitleMetrics]).
 */
@Composable
fun DenseText(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val k = with(density) { (20.dp.toPx() / 16f).roundToInt().coerceAtLeast(2) }
    val apply = LocalTextStep.current == 0 && k >= 3
    androidx.compose.runtime.CompositionLocalProvider(
        LocalTextStep provides if (apply) -1 else LocalTextStep.current,
        LocalDenseText provides apply,
        content = content,
    )
}

/** Inside a [DenseText] that took the step. */
val LocalDenseText = androidx.compose.runtime.staticCompositionLocalOf { false }

const val COMPACT_WINDOW_WIDTH_DP = 500
const val COMPACT_WINDOW_HEIGHT_DP = 380

/** [textScale]: text size relative to the frame's GBA pixel - 1.25 for the
 * main lists, 1 for denser secondary text (timestamps, paths, captions).
 * [wholePixels] false allows sizes between the whole-pixel steps (at the cost
 * of slightly uneven strokes) - the steps are 33% apart at typical densities. */
@Composable
fun rememberGbaTextMetrics(textScale: Float = 1.25f, wholePixels: Boolean = true, gameScaled: Boolean = true): GbaTextMetrics {
    val density = LocalDensity.current
    // A game font with smaller letters than Pixel Operator's (Gen 1's 7px caps vs 9) is set larger -
    // except where a layout is sized to the line ([gameScaled] false: the tab chips, battle INFO).
    val gameScale = if (gameScaled && com.pokedaisy.app.companion.ui.theme.AppFonts.current.pixel) com.pokedaisy.app.companion.ui.theme.LocalGameTextScale.current else 1f
    val step = LocalTextStep.current
    // FONT SIZE: the text a size down or up (paddings, in GBA pixels, stay).
    val sizeFactor = com.pokedaisy.app.companion.ui.theme.AppFonts.currentSize.factor
    return remember(density, textScale, wholePixels, gameScale, step, sizeFactor) {
        with(density) {
            val k = (20.dp.toPx() / 16f).roundToInt().coerceAtLeast(2)
            val scale = textScale * gameScale
            // ~textScale x, normally rounded to a whole number of screen pixels per font pixel.
            var base = k * scale
            // A big one-screen device or a short companion ([LocalTextStep]): the bigger-than-1x text a font pixel down,
            // not below 1x's. Before FONT SIZE, which then moves from there: taken after it, SMALL / MEDIUM / LARGE all
            // came out the same size on a phone's companion under a DS game (Discord, 2026-12-05).
            if (step < 0 && scale > 1f) base = maxOf((if (wholePixels) base.roundToInt().toFloat() else base) + step, k.toFloat())
            var perPixel = if (wholePixels) (base * sizeFactor).roundToInt().coerceAtLeast(1).toFloat() else base * sizeFactor
            // FONT SIZE SMALL never takes text below 1x (the 1x secondary text stayed legible; it'd drop to 2 screen px).
            if (sizeFactor < 1f && wholePixels) perPixel = maxOf(perPixel, minOf(base.roundToInt().toFloat(), k.toFloat()))
            // MODERN's smooth font needs no whole font pixels: sizes in dp, after Apple's and Google's (16 for a list, 13 for a
            // line under it, never below 11), where the pixel font's steps made every label a heading (the user's call, 2026-12-17).
            if (com.pokedaisy.app.companion.ui.theme.AppFonts.current == com.pokedaisy.app.companion.ui.theme.AppFont.MODERN) {
                val dp = when {
                    textScale < 0.9f -> 11f
                    textScale <= 1.05f -> 13f
                    textScale < 1.2f -> 13f
                    textScale < 1.4f -> if (step < 0) 15f else 16f
                    textScale < 1.8f -> 20f
                    else -> 24f
                } * sizeFactor
                val px = dp.dp.toPx() / com.pokedaisy.app.companion.ui.theme.AppFont.MODERN.sizeScale
                return@with GbaTextMetrics(k, k.toDp(), px.toSp(), px / 16f, px.toDp(), (px * 1.25f).toDp())
            }
            val fontPx = if (wholePixels) 16f * perPixel else (16f * perPixel).roundToInt().toFloat()
            GbaTextMetrics(k, k.toDp(), fontPx.toSp(), fontPx / 16f, fontPx.toDp(), (fontPx * 1.25f).toDp())
        }
    }
}

/** One line of a smooth font that's too wide for its place is drawn smaller, whole, instead of cut: they run wider than the pixel
 * fonts the places were made for, OpenDyslexic most. A pixel font is left as it is (it would blur). */
fun Modifier.shrinkToFit(): Modifier = if (com.pokedaisy.app.companion.ui.theme.AppFonts.current.pixel) this else layout { measurable, constraints ->
    val whole = measurable.measure(constraints.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity))
    val k = if (whole.width <= constraints.maxWidth) 1f else constraints.maxWidth / whole.width.toFloat()
    val w = (whole.width * k).toInt().coerceAtLeast(constraints.minWidth)
    layout(w, whole.height) {
        if (k == 1f) whole.place(0, 0)
        else whole.placeWithLayer(0, 0) {
            scaleX = k; scaleY = k
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
        }
    }
}

fun gbaTextStyle(
    font: FontFamily, m: GbaTextMetrics, scaleX: Float = 1f,
    appFont: com.pokedaisy.app.companion.ui.theme.FontChoice = com.pokedaisy.app.companion.ui.theme.AppFonts.current,
) = TextStyle(
    fontFamily = font,
    // SETTINGS > FONT TYPE's smooth fonts, else a skin's font, set to Pixel Operator's capital height; the line keeps its height.
    fontSize = appFont.let { f -> if (!f.pixel) f.sizeScale else CompanionSkins.current.fontScale }
        .let { k -> if (k == 1f) m.fontSize else m.fontSize * k },
    textGeometricTransform = if (scaleX == 1f) null else TextGeometricTransform(scaleX = scaleX),
    lineHeight = m.fontSize,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/**
 * Text drawn in two colours (a shadow or an outline under it) gets a layout for each, made in that colour, instead of one drawn
 * in both. On for iOS: there a layout drawn in a colour it wasn't made with came out in another copy's colour when a word was on
 * screen more than once (TOOLS all shadow, OFF all text, others each launch). Android recolours fine and keeps the one layout,
 * which is cheaper.
 */
object GbaShadowLayout {
    var apart = false
}

/** This text laid out again in [color] (and [drawStyle]) where [GbaShadowLayout] asks for it, else this very layout. */
internal fun androidx.compose.ui.text.TextLayoutResult.ownColor(
    color: Color, drawStyle: androidx.compose.ui.graphics.drawscope.DrawStyle? = null,
): androidx.compose.ui.text.TextLayoutResult {
    if (!GbaShadowLayout.apart) return this
    val i = layoutInput
    // No cache: a measurer's own takes the same word in another colour for the same layout.
    return androidx.compose.ui.text.TextMeasurer(i.fontFamilyResolver, i.density, i.layoutDirection, cacheSize = 0).measure(
        i.text, i.style.copy(color = color, drawStyle = drawStyle), i.overflow, i.softWrap, i.maxLines, i.placeholders, i.constraints,
    )
}

/** [ownColor] for something drawn again and again: kept until the text's layout or the colour changes. Not Compose state: the draw's own. */
internal class OwnColorLayout(private val drawStyle: androidx.compose.ui.graphics.drawscope.DrawStyle? = null) {
    private var of: androidx.compose.ui.text.TextLayoutResult? = null
    private var color = Color.Unspecified
    private var own: androidx.compose.ui.text.TextLayoutResult? = null

    fun of(text: androidx.compose.ui.text.TextLayoutResult, color: Color): androidx.compose.ui.text.TextLayoutResult {
        own?.let { if (of === text && this.color == color) return it }
        return text.ownColor(color, drawStyle).also { of = text; this.color = color; own = it }
    }
}

/**
 * GBA-style text: the game draws its shadow one pixel right, down AND
 * diagonally (a thick bottom-right edge), which a single Compose Shadow can't
 * do - so three offset copies sit under the text. They're drawn from the text's own
 * layout ([drawBehind]): three more Text nodes laid the same string out three more times,
 * most of a weak tablet's time opening a tab (2026-11-08).
 */
@Composable
fun GbaText(
    text: String,
    color: Color,
    shadow: Color,
    m: GbaTextMetrics,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    /** Drawn twice, half a font pixel apart ([boldOffsetPx]): heavier strokes for a thin game font. */
    bold: Boolean = false,
    /** Letters this much narrower (null: the game font's own, [gameFontScaleX]). */
    scaleX: Float? = null,
    /** This font instead of the app's (FONT TYPE's pick-list: each name in its own letters). */
    font: com.pokedaisy.app.companion.ui.theme.FontChoice? = null,
    /** How its lines sit when it wraps (null: from the start). */
    align: androidx.compose.ui.text.style.TextAlign? = null,
) {
    // VIEW MODERN: a label in capitals reads as a sentence below the top level ([KeepCaps]).
    @Suppress("NAME_SHADOWING")
    val text = if (modernView && !LocalKeepCaps.current) com.pokedaisy.app.companion.i18n.ModernCase.of(text) else text
    val scaleX = scaleX ?: gameFontScaleX(m)
    val appFont: com.pokedaisy.app.companion.ui.theme.FontChoice = font ?: com.pokedaisy.app.companion.ui.theme.AppFonts.current
    val pixel = appFont.pixel
    val fontFamily = if (font != null) font.family() else pixelFontFamily()
    val fontScale = CompanionSkins.current.fontScale
    // Bold in a smooth font (VIEW MODERN's Nunito, SETTINGS > FONT TYPE's) is its bold weight, not a second copy.
    // VIEW MODERN's is its semibold (the user's call, 2026-12-17: extra bold headings shouted), its buttons' labels medium.
    val weight = when {
        pixel -> null
        LocalButtonText.current -> androidx.compose.ui.text.font.FontWeight.Medium
        !bold -> null
        appFont == com.pokedaisy.app.companion.ui.theme.AppFont.MODERN -> androidx.compose.ui.text.font.FontWeight.SemiBold
        else -> androidx.compose.ui.text.font.FontWeight.Bold
    }
    val style = remember(appFont, fontFamily, m, scaleX, weight, fontScale, align) {
        gbaTextStyle(fontFamily, m, scaleX, appFont).let {
            if (weight != null) it.copy(fontWeight = weight) else it
        }.let { if (align != null) it.copy(textAlign = align) else it }
    }
    // The GBA's shadow is a whole font pixel; under a smooth font (SETTINGS > FONT) half of one, so it stays a shadow.
    val k = if (pixel) m.fontPixel.roundToInt() else (m.fontPixel * 0.5f).roundToInt().coerceAtLeast(1)
    val b = if (bold && pixel) boldOffsetPx(m.fontPixel * scaleX) else 0
    // The layout the text was given, for its copies; set before each draw (layout comes first), read only there. Only the
    // current text's: a label that changed in place at the same width (a tab chip when BATTLE takes a place in the bar) isn't
    // laid out again, and its copies drew the old word under the new one (DEX over MAP).
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 0)
    // Plain storage, not Compose state: it's written in layout and read in the draw right after, nothing to observe.
    val laid = remember { arrayOfNulls<androidx.compose.ui.text.TextLayoutResult>(1) }
    // The shadow's own layout ([GbaShadowLayout]), measured again when the text's is.
    val shade = remember { OwnColorLayout() }
    Box(modifier) {
        Text(
            text, color = color, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
            onTextLayout = { laid[0] = it },
            modifier = Modifier.drawBehind {
                // A text that changed in place at the same size may not be laid out again (no onTextLayout): measure it here
                // then, once, and keep it (GbaText is on every screen; measuring in every draw added up).
                val layout = laid[0]?.takeIf { it.layoutInput.text.text == text } ?: measurer.measure(
                    text, style, overflow = TextOverflow.Ellipsis, maxLines = maxLines,
                    constraints = androidx.compose.ui.unit.Constraints(maxWidth = size.width.roundToInt().coerceAtLeast(0)),
                ).also { laid[0] = it }
                val skinShadow = if (com.pokedaisy.app.companion.TextShadows.off) SkinShadow.NONE else CompanionSkins.current.shadow
                val shadeColor = if (skinShadow == SkinShadow.SOFT) shadow.copy(alpha = shadow.alpha * 0.6f) else shadow
                val under = if (shadow.alpha > 0f && skinShadow != SkinShadow.NONE) shade.of(layout, shadeColor) else layout
                if (shadow.alpha > 0f) when (skinShadow) {
                    SkinShadow.PIXEL -> {
                        val x0 = b.toFloat()
                        val x1 = (k + b).toFloat()
                        val y1 = k.toFloat()
                        drawText(under, color = shadeColor, topLeft = Offset(x1, 0f))
                        drawText(under, color = shadeColor, topLeft = Offset(x0, y1))
                        drawText(under, color = shadeColor, topLeft = Offset(x1, y1))
                    }
                    // A skin's soft shadow: one copy, half a font pixel down-right.
                    SkinShadow.SOFT -> drawText(under, color = shadeColor, topLeft = Offset(k / 2f + b, k / 2f))
                    SkinShadow.NONE -> Unit
                }
                if (b > 0) drawText(layout, color = color, topLeft = Offset(b.toFloat(), 0f))
            },
        )
    }
}

/**
 * [GbaText] in more than one colour, wrapping as one text: each part is (text, colour, its shadow) - WHAT'S NEW's
 * red lead-in before the grey rest of the line.
 */
@Composable
fun GbaRichText(
    parts: List<Triple<String, Color, Color>>,
    m: GbaTextMetrics,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    val appFont = com.pokedaisy.app.companion.ui.theme.AppFonts.current
    val fontFamily = pixelFontFamily()
    val scaleX = gameFontScaleX(m)
    val fontScale = CompanionSkins.current.fontScale
    val style = remember(appFont, fontFamily, m, scaleX, fontScale) {
        gbaTextStyle(fontFamily, m, scaleX, appFont)
    }
    val k = m.fontPixel.roundToInt()
    fun build(shadow: Boolean) = androidx.compose.ui.text.buildAnnotatedString {
        for ((text, color, shade) in parts) {
            pushStyle(androidx.compose.ui.text.SpanStyle(color = if (shadow) shade else color))
            append(text)
            pop()
        }
    }
    val shadow = remember(parts) { build(true) }
    val main = remember(parts) { build(false) }
    Box(modifier) {
        if (CompanionSkins.current.shadow == SkinShadow.PIXEL && !com.pokedaisy.app.companion.TextShadows.off) {
            Text(shadow, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.offset { IntOffset(k, 0) })
            Text(shadow, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.offset { IntOffset(0, k) })
            Text(shadow, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.offset { IntOffset(k, k) })
        }
        Text(main, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** How far right [GbaText]'s bold copy goes: half a font pixel ([pixelWidthPx] screen pixels wide), at least one. */
fun boldOffsetPx(pixelWidthPx: Float): Int = (pixelWidthPx * 0.5f).roundToInt().coerceAtLeast(1)

/** Labels on tabs and buttons are bold in a thin game font (Gen 1's 1px strokes). */
@Composable
fun gameBoldLabels(): Boolean = com.pokedaisy.app.companion.ui.theme.LocalGameFont.current != null && com.pokedaisy.app.companion.ui.theme.AppFonts.current.pixel

/**
 * [LocalGameFontWidth] at [m]'s size: on whole-pixel text, rounded so a font pixel is a whole
 * number of screen pixels wide too (4 tall -> 3 wide, 5 -> 4, 3 -> 2).
 */
@Composable
fun gameFontScaleX(m: GbaTextMetrics): Float = gameFontScaleX(m.fontPixel)

/** [gameFontScaleX] for text whose font pixel is [p] screen pixels tall. */
@Composable
fun gameFontScaleX(p: Float): Float {
    val w = com.pokedaisy.app.companion.ui.theme.LocalGameFontWidth.current
    if (w >= 1f || !com.pokedaisy.app.companion.ui.theme.AppFonts.current.pixel) return 1f
    val whole = p.roundToInt()
    if (whole < 1 || kotlin.math.abs(p - whole) > 0.01f) return w
    return (whole * w).roundToInt().coerceAtLeast(1) / whole.toFloat()
}

fun List<Pair<Color, Int>>.inPx(px: Float): List<Pair<Color, Float>> {
    // VIEW MODERN's hairlines: a share of the GBA pixels, a whole screen pixel at least.
    val k = CompanionSkins.current.frameScale
    return if (k == 1f) map { (color, u) -> color to u * px } else map { (color, u) -> color to maxOf(1f, kotlin.math.round(u * px * k)) }
}

/** A soft shadow under a rounded box this size: [layers] copies, each a little wider and lower and fainter, [color]'s
 * alpha shared out between them (no blur: cheap enough for every window and button). */
fun DrawScope.drawSoftShadow(color: Color, radius: Float, layers: Int = 4) {
    val step = (size.minDimension * 0.02f).coerceIn(1f, 3f)
    for (i in layers downTo 1) {
        val spread = i * step
        drawPixelRoundRect(
            color.copy(alpha = color.alpha / layers), Offset(-spread * 0.5f, spread * 0.6f),
            Size(size.width + spread, size.height + spread * 0.6f), radius + spread,
        )
    }
}

/**
 * Nested pixel-cornered rects, outermost layer first, then [fill]. [openRight] runs
 * the shape past the right edge and clips it, dropping the right-hand frame
 * (a folder tab that continues into the window beside it); [openBottom],
 * [openTop] and [openLeft] do the same downwards / upwards / leftwards.
 */
fun DrawScope.drawLayeredBox(
    layers: List<Pair<Color, Float>>,
    fill: Color,
    radius: Float,
    openRight: Boolean = false,
    openBottom: Boolean = false,
    openTop: Boolean = false,
    openLeft: Boolean = false,
    /** A button's two-tone face ([drawTwoTone]) instead of plain [fill]. */
    twoTone: Boolean = false,
    /** The two-tone face's lower colour, if not [twoToneLow]'s. */
    low: Color? = null,
) {
    // RETRO's bordered boxes (CutBoxes.kt): a button...
    if (twoTone && cutBoxes && !openRight && !openBottom && !openTop && !openLeft) {
        drawCutButton(fill, low ?: androidx.compose.ui.graphics.lerp(fill, cutLine, if (OptionColors.dark) 0.3f else 0.12f), gbaPixelPx())
        return
    }
    // ... and a window or a card. A frame in a colour of its own (the one on show, the foe's) keeps it.
    if (!twoTone && cutBoxes && layers.isNotEmpty() && fill.alpha == 1f) {
        drawCutPanel(fill, gbaPixelPx(), cutFrameColor(layers), cutFrameWidth(layers, gbaPixelPx()), openRight, openBottom, openTop, openLeft)
        return
    }
    val run = radius + layers.sumOf { it.second.toDouble() }.toFloat() + 1f
    // VIEW MODERN: a soft shadow under the box (a few widening, fading copies a little below it), on a closed box only.
    CompanionSkins.current.dropShadow?.let { shade ->
        if (!openRight && !openBottom && !openTop && !openLeft && size.minDimension > 0f) drawSoftShadow(shade, radius)
    }
    val left = if (openLeft) run else 0f
    val extraW = (if (openRight) run else 0f) + left
    val top = if (openTop) run else 0f
    val extraH = (if (openBottom) run else 0f) + top
    clipRect {
        var inset = 0f
        var r = radius
        for ((color, width) in layers) {
            drawPixelRoundRect(
                color, Offset(inset - left, inset - top), Size(size.width + extraW - 2 * inset, size.height + extraH - 2 * inset),
                r.coerceAtLeast(0f),
            )
            inset += width
            r -= width
        }
        val at = Offset(inset - left, inset - top)
        val box = Size(size.width + extraW - 2 * inset, size.height + extraH - 2 * inset)
        val skin = CompanionSkins.current
        if (twoTone && skin.smooth && skin.gradientFaces) {
            drawSmoothGradientRect(fill, low ?: twoToneLow(fill), at, box, r.coerceAtLeast(0f), skin)
        } else if (twoTone) {
            drawTwoTone(fill, low ?: twoToneLow(fill), layers.lastOrNull()?.second ?: 1f) { color -> drawPixelRoundRect(color, at, box, r.coerceAtLeast(0f)) }
        } else drawPixelRoundRect(fill, at, box, r.coerceAtLeast(0f))
    }
}

/** Smooth two-tone gradient in a single GPU drawRoundRect call instead of 16 clipped path passes. */
private fun DrawScope.drawSmoothGradientRect(top: Color, low: Color, at: Offset, box: Size, radius: Float, skin: CompanionSkin) {
    if (box.width <= 0f || box.height <= 0f) return
    val lighter = lerp(top, Color.White, 0.35f)
    val cr = (radius * skin.radiusScale).coerceAtMost(minOf(box.width, box.height) / 2f).coerceAtLeast(0f)
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(lighter, low), startY = 0f, endY = size.height),
        topLeft = at,
        size = box,
        cornerRadius = CornerRadius(cr),
    )
}

/**
 * A [com.pokedaisy.app.companion.ui.theme.KeyColors] key filling the box: its outline, the [depth] edge along the bottom
 * ([unit] px a GBA pixel; a pressed key's is one unit, else [depthUnits]) and the two-tone face over it. [radius] in px.
 */
fun DrawScope.drawKey(k: com.pokedaisy.app.companion.ui.theme.KeyColors, unit: Float, radius: Float, depthUnits: Int = 2, face: Color = k.face) {
    if (cutBoxes) { drawCutButton(face, k.low, unit); return }
    val d = (if (k.pressed) 1 else depthUnits) * unit
    drawPixelRoundRect(k.outline, radius = radius, step = unit)
    val inner = Size(size.width - 2 * unit, size.height - 2 * unit)
    val r = (radius - unit).coerceAtLeast(0f)
    drawPixelRoundRect(k.depth, Offset(unit, unit), inner, r, step = unit)
    val faceSize = Size(inner.width, inner.height - d)
    val skin = CompanionSkins.current
    if (skin.smooth && skin.gradientFaces) {
        drawSmoothGradientRect(face, k.low, Offset(unit, unit), faceSize, r, skin)
    } else {
        drawTwoTone(face, k.low, unit) { c -> drawPixelRoundRect(c, Offset(unit, unit), faceSize, r, step = unit) }
    }
    k.shine?.let { drawRect(it, Offset(unit + r, unit * 2), Size((inner.width - 2 * r).coerceAtLeast(0f), unit)) }
}

/** A two-tone button's lower colour, for a window-coloured one: [fill] a step down, on a light or a dark look alike. */
fun twoToneLow(fill: Color): Color = androidx.compose.ui.graphics.lerp(fill, Color(0xFF40485A), 0.3f)

/**
 * HeartGold's button face, every companion button's: [top] down to just under half way, two lines stepping between the
 * colours ([line] tall each) so the edge looks soft, then [low]. [paint] fills the button's shape in a colour, so the rounded
 * corners stay the shape's.
 */
fun DrawScope.drawTwoTone(top: Color, low: Color, line: Float, paint: DrawScope.(Color) -> Unit) {
    // A skin with flat faces (CompanionSkin.flatFaces: the GBA games, Platinum): the top colour alone.
    if (CompanionSkins.current.flatFaces) { paint(top); return }
    // A skin's smooth faces (CompanionSkin.gradientFaces): the two colours blended top to bottom, in thin bands.
    if (CompanionSkins.current.gradientFaces) {
        val bands = 16
        val lighter = androidx.compose.ui.graphics.lerp(top, Color.White, 0.35f)
        for (i in 0 until bands) {
            val t = i / (bands - 1f)
            clipRect(top = size.height * i / bands, bottom = size.height * (i + 1) / bands + 1f) {
                paint(androidx.compose.ui.graphics.lerp(lighter, low, t))
            }
        }
        return
    }
    val split = size.height * 0.47f
    paint(low)
    clipRect(bottom = split) { paint(top) }
    clipRect(top = split, bottom = split + line) { paint(androidx.compose.ui.graphics.lerp(top, low, 0.35f)) }
    clipRect(top = split + line, bottom = split + line * 2) { paint(androidx.compose.ui.graphics.lerp(top, low, 0.7f)) }
}

/**
 * A one-line label wider than its room drawn narrower instead of cut short: its letters lose whole font pixels of width
 * (4 wide -> 3 -> 2 -> 1, the height kept, like [FittedGbaText]), centred. A plain layout, so a row measuring its
 * children's intrinsic sizes (the tab bar) can hold it. [start]: at the start of its room instead (a name beside an icon).
 */
internal fun Modifier.narrowToFit(m: GbaTextMetrics, start: Boolean = false): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    val room = constraints.maxWidth
    val scale = if (p.width <= room) 1f else {
        var found = room.toFloat() / p.width
        // Whole steps are the pixel font's; a smooth one takes just what it needs.
        if (com.pokedaisy.app.companion.ui.theme.AppFonts.current.pixel) for (step in m.fontPixel.toInt() - 1 downTo 1) {
            val s = step / m.fontPixel
            if (p.width * s <= room) { found = s; break }
        }
        found
    }
    // A smooth font gets smaller as a whole first (to SMOOTH_SHRINK), then narrower: squeezed alone its letters went thin.
    val tall = if (com.pokedaisy.app.companion.ui.theme.AppFonts.current.pixel) 1f else maxOf(scale, SMOOTH_SHRINK)
    val w = minOf(p.width, room).coerceAtLeast(constraints.minWidth)
    layout(w, p.height) {
        p.placeWithLayer(if (start) 0 else (w - p.width) / 2, 0) {
            if (start) transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
            scaleX = scale
            scaleY = tall
        }
    }
}

private const val SMOOTH_SHRINK = 0.75f

/** Labels inside keep their capitals: the top level (page titles, section bands, group tabs, the tab bar,
 * the library's nav and pills, tags) - in RETRO. VIEW MODERN reads everything as a sentence, those too (the user's call,
 * 2026-12-17) ([com.pokedaisy.app.companion.i18n.ModernCase]). */
val LocalKeepCaps = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
fun KeepCaps(content: @Composable () -> Unit) =
    androidx.compose.runtime.CompositionLocalProvider(LocalKeepCaps provides !modernView, content = content)
