package com.pokedaisy.app

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily

// Desktop stand-in for the app's PixelTypeface.kt. Skia doesn't fall back glyph
// by glyph inside a FontFamily, so Japanese / Korean render in the system's CJK font here
// (bigger, not pixel art) - Paparazzi shows the real PixelMplusJP / GalmuriKO fallback. GalmuriCYR (Cyrillic)
// is last in the list, as in the app.
// One per process, like the app's: the Font shim reads the file's bytes on every call.
fun pixelFontFamily(context: android.content.Context): FontFamily {
    val chinese = chinese()
    return (if (chinese) familyZh else family) ?: FontFamily(listOf(Font("fonts/PixelOperator.ttf", context.assets)) + cjk(context, chinese))
        .also { if (chinese) familyZh = it else family = it }
}

@Volatile private var family: FontFamily? = null
@Volatile private var familyZh: FontFamily? = null

/** The app's chain() after Pixel Operator: PixelCJK first while the app is in Chinese (its hanzi, not Japanese ones),
 * GalmuriCYR (Cyrillic) last either way. */
private fun cjk(context: android.content.Context, chinese: Boolean): List<androidx.compose.ui.text.font.Font> {
    val jp = Font("fonts/PixelMplusJP.ttf", context.assets)
    val ko = Font("fonts/GalmuriKO.ttf", context.assets)
    val zh = Font("fonts/PixelCJK.ttf", context.assets)
    val cyr = Font("fonts/GalmuriCYR.ttf", context.assets)
    return if (chinese) listOf(zh, jp, ko, cyr) else listOf(jp, ko, zh, cyr)
}

private fun chinese() = com.pokedaisy.app.companion.i18n.L10n.language == com.pokedaisy.app.companion.i18n.AppLanguage.ZH

/** Desktop stand-in for the app's pixelSmallFontFamily (FONT's PIXEL SMALL): Skia picks a family's first font that has
 * the glyph here too, so 1/2 and the kana fall to Pixel Operator and the rest like the app's. */
fun pixelSmallFontFamily(context: android.content.Context): FontFamily {
    val chinese = chinese()
    return (if (chinese) smallZh else small) ?: FontFamily(
        listOf(Font("fonts/PixelSmall.ttf", context.assets), Font("fonts/PixelOperator.ttf", context.assets)) + cjk(context, chinese),
    ).also { if (chinese) smallZh = it else small = it }
}

@Volatile private var small: FontFamily? = null
@Volatile private var smallZh: FontFamily? = null

/** Desktop stand-in for the app's gameFontFamily: the game's font, Pixel Operator after it. */
fun gameFontFamily(context: android.content.Context, file: java.io.File): FontFamily? = runCatching {
    FontFamily(
        androidx.compose.ui.text.platform.Font(file.absolutePath, file.readBytes()),
        Font("fonts/PixelOperator.ttf", context.assets),
    )
}.getOrNull()

/** Desktop stand-in for the app's readingFontFamily: Atkinson Hyperlegible, one per process. */
fun readingFontFamily(context: android.content.Context): FontFamily = reading ?: FontFamily(
    Font("fonts/AtkinsonHyperlegible-Regular.ttf", context.assets),
    Font("fonts/AtkinsonHyperlegible-Bold.ttf", context.assets, androidx.compose.ui.text.font.FontWeight.Bold),
    Font("fonts/AtkinsonHyperlegible-Italic.ttf", context.assets, style = androidx.compose.ui.text.font.FontStyle.Italic),
).also { reading = it }

@Volatile private var reading: FontFamily? = null

/** Desktop stand-in for the app's AndroidFonts: the shims' families above. */
class PreviewFonts(private val context: android.content.Context) : com.pokedaisy.app.companion.ui.theme.FontSource {
    override fun pixel(): FontFamily = pixelFontFamily(context)
    override fun pixelSmall(): FontFamily = pixelSmallFontFamily(context)
    override fun smooth(bold: Boolean): FontFamily = atkinsonFamily(context, bold)
    private val dyslexic = HashMap<Boolean, FontFamily>()
    override fun dyslexic(bold: Boolean): FontFamily =
        dyslexic.getOrPut(bold) { FontFamily(Font("fonts/OpenDyslexic-${if (bold) "Bold" else "Regular"}.otf", context.assets)) }
    override fun modern(): FontFamily = nunito ?: FontFamily(
        Font("fonts/Nunito-Medium.ttf", context.assets, androidx.compose.ui.text.font.FontWeight.Medium),
        Font("fonts/Nunito-SemiBold.ttf", context.assets, androidx.compose.ui.text.font.FontWeight.Normal),
        Font("fonts/Nunito-SemiBold.ttf", context.assets, androidx.compose.ui.text.font.FontWeight.SemiBold),
        Font("fonts/Nunito-ExtraBold.ttf", context.assets, androidx.compose.ui.text.font.FontWeight.Bold),
    ).also { nunito = it }
    override fun reading(): FontFamily = readingFontFamily(context)
    override fun game(file: okio.Path): FontFamily? = gameFontFamily(context, file.toFile())
}
/** Desktop stand-in for the app's atkinsonFamily (SETTINGS > FONT's SMOOTH / SMOOTH BOLD). */
fun atkinsonFamily(context: android.content.Context, bold: Boolean): FontFamily = (if (bold) atkBold else atkRegular) ?: FontFamily(
    Font(if (bold) "fonts/AtkinsonHyperlegible-Bold.ttf" else "fonts/AtkinsonHyperlegible-Regular.ttf", context.assets),
).also { if (bold) atkBold = it else atkRegular = it }

@Volatile private var atkRegular: FontFamily? = null
@Volatile private var nunito: FontFamily? = null
@Volatile private var atkBold: FontFamily? = null
