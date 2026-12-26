package com.pokedaisy.app

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily as AndroidFontFamily
import android.os.Build
import androidx.compose.ui.text.font.Font as ComposeFont
import androidx.compose.ui.text.font.FontFamily
import com.pokedaisy.app.companion.i18n.AppLanguage
import com.pokedaisy.app.companion.i18n.L10n
import com.pokedaisy.app.companion.ui.theme.FontSource
import okio.Path

/**
 * The app's one font: Pixel Operator, with PixelMplusJP (scripts/gen_jp_font.py:
 * the same pixel grid) filling in the kana / kanji it lacks, GalmuriKO
 * (scripts/gen_ko_font.py, likewise) the Hangul and PixelCJK (Fusion Pixel 12px zh_hans
 * re-declared at Pixel Operator's 1600 units, the same 100-unit pixel, cut to GB2312's
 * characters) the hanzi, and GalmuriCYR (scripts/gen_cyrillic_font.py, likewise: Black's
 * Russian translation) the Cyrillic, glyph by glyph - so Japanese, Korean, Chinese and Russian
 * stay pixel art and Latin text keeps Pixel Operator. Android 10+ (Typeface.CustomFallbackBuilder);
 * older ones fall back to the system's CJK font.
 *
 * Japanese and Korean don't overlap, so their order doesn't matter. Chinese does: the same
 * hanzi has its own glyph in Japanese and in Simplified Chinese (直, 骨, 化 ...), and one font
 * first for both would bleed one language's shapes into the other. So the chain follows the
 * language on screen, and both orders are kept: Chinese first while Chinese is on, after
 * Japanese and Korean for everything else. Cyrillic overlaps none of them and goes last in both.
 *
 * Built once per process (per order) and shared by every text on both screens: building it
 * loads the 1 MB PixelMplusJP, 1.5 MB GalmuriKO and 1.3 MB PixelCJK, and a family per call site
 * (every GbaText) cost ~1 MB and several ms of main thread per text - tens of MB per tab switch,
 * which ran the app out of memory when tabs were switched quickly (v1.1.0).
 */
/** The screens' fonts on Android (companion.ui.theme.FontSource): the families below, from the app's assets. */
class AndroidFonts(context: Context) : FontSource {
    private val app = context.applicationContext
    override fun pixel(): FontFamily = pixelFontFamily(app)
    override fun pixelSmall(): FontFamily = pixelSmallFontFamily(app)
    override fun smooth(bold: Boolean): FontFamily = atkinsonFamily(app, bold)
    override fun dyslexic(bold: Boolean): FontFamily = dyslexicFamily(app, bold)
    override fun modern(): FontFamily = nunitoFamily(app)
    override fun reading(): FontFamily = readingFontFamily(app)
    override fun game(file: Path): FontFamily? = gameFontFamily(app, file.toFile())
}

fun pixelFontFamily(context: Context): FontFamily {
    // L10n.language is Compose state: read here during composition, a language change redraws with the other order.
    val chinese = L10n.language == AppLanguage.ZH
    (if (chinese) pixelFamilyZh else pixelFamily)?.let { return it }
    return synchronized(fontLock) {
        (if (chinese) pixelFamilyZh else pixelFamily) ?: buildPixelFamily(context.applicationContext, chinese).also {
            if (chinese) pixelFamilyZh = it else pixelFamily = it
        }
    }
}

/** SETTINGS > FONT's PIXEL SMALL: PixelSmall.ttf over Pixel Operator and its fallbacks, built once like [pixelFontFamily]. */
fun pixelSmallFontFamily(context: Context): FontFamily {
    val chinese = L10n.language == AppLanguage.ZH
    (if (chinese) pixelSmallFamilyZh else pixelSmallFamily)?.let { return it }
    return synchronized(fontLock) {
        (if (chinese) pixelSmallFamilyZh else pixelSmallFamily) ?: run {
            val app = context.applicationContext
            val plain = { FontFamily(ComposeFont("fonts/PixelSmall.ttf", app.assets)) }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) plain()
            else runCatching {
                val assets = assetFamilies(app)
                val small = AndroidFontFamily.Builder(Font.Builder(app.assets, "fonts/PixelSmall.ttf").build()).build()
                val builder = Typeface.CustomFallbackBuilder(small).addCustomFallback(assets.pixel)
                // Without the Chinese face in this chain too, every hanzi in PIXEL SMALL would draw as "?".
                chain(assets, chinese).forEach { builder.addCustomFallback(it) }
                FontFamily(androidx.compose.ui.text.font.Typeface(builder.setSystemFallback("sans-serif").build()))
            }.getOrElse { plain() }
        }.also { if (chinese) pixelSmallFamilyZh = it else pixelSmallFamily = it }
    }
}

@Volatile private var pixelSmallFamily: FontFamily? = null
@Volatile private var pixelSmallFamilyZh: FontFamily? = null

/** A game's own font file ([file], e.g. Yellow's from Gen1Art) over Pixel Operator for anything it lacks. */
fun gameFontFamily(context: Context, file: java.io.File): FontFamily? {
    val chinese = L10n.language == AppLanguage.ZH
    val stamp = file.absolutePath + ":" + file.length() + ":" + file.lastModified() + ":" + chinese
    synchronized(fontLock) { gameFamilies[stamp]?.let { return it } }
    val family = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@runCatching FontFamily(ComposeFont(file))
        val assets = assetFamilies(context.applicationContext)
        val builder = Typeface.CustomFallbackBuilder(AndroidFontFamily.Builder(Font.Builder(file).build()).build())
            .addCustomFallback(assets.pixel)
        // A game's own font (Gen 1 / 2's) has no hanzi: the app's chain fills them in.
        chain(assets, chinese).forEach { builder.addCustomFallback(it) }
        FontFamily(androidx.compose.ui.text.font.Typeface(builder.setSystemFallback("sans-serif").build()))
    }.getOrNull() ?: return null
    synchronized(fontLock) { gameFamilies[stamp] = family }
    return family
}

private val fontLock = Any()
@Volatile private var pixelFamily: FontFamily? = null
@Volatile private var pixelFamilyZh: FontFamily? = null
private var assetFonts: AssetFonts? = null
// A game font per file version (a rescan rewrites it) and chain order; a handful at most.
private val gameFamilies = HashMap<String, FontFamily>()

private class AssetFonts(
    val pixel: AndroidFontFamily,
    val japanese: AndroidFontFamily,
    val korean: AndroidFontFamily,
    val chinese: AndroidFontFamily,
    val cyrillic: AndroidFontFamily,
)

/** The fallbacks after Pixel Operator, in the order the language on screen wants them (see the file's comment). */
private fun chain(assets: AssetFonts, chineseFirst: Boolean): List<AndroidFontFamily> =
    if (chineseFirst) listOf(assets.chinese, assets.japanese, assets.korean, assets.cyrillic)
    else listOf(assets.japanese, assets.korean, assets.chinese, assets.cyrillic)

/** Pixel Operator, PixelMplusJP, GalmuriKO, PixelCJK and GalmuriCYR as platform families, loaded once (Android 10+ only). */
private fun assetFamilies(context: Context): AssetFonts = synchronized(fontLock) {
    assetFonts ?: run {
        fun family(path: String) = AndroidFontFamily.Builder(Font.Builder(context.assets, path).build()).build()
        AssetFonts(
            family("fonts/PixelOperator.ttf"), family("fonts/PixelMplusJP.ttf"), family("fonts/GalmuriKO.ttf"),
            family("fonts/PixelCJK.ttf"), family("fonts/GalmuriCYR.ttf"),
        ).also { assetFonts = it }
    }
}

private fun buildPixelFamily(context: Context, chineseFirst: Boolean): FontFamily {
    val plain = { FontFamily(ComposeFont("fonts/PixelOperator.ttf", context.assets)) }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return plain()
    return runCatching {
        val assets = assetFamilies(context)
        val builder = Typeface.CustomFallbackBuilder(assets.pixel)
        chain(assets, chineseFirst).forEach { builder.addCustomFallback(it) }
        FontFamily(androidx.compose.ui.text.font.Typeface(builder.setSystemFallback("sans-serif").build()))
    }.getOrElse { plain() }
}

/**
 * The docs reader's text font: Atkinson Hyperlegible (regular, bold, italic). Long reading in Pixel Operator
 * is tiring, so the manual's paragraphs use this; its headings and the app's own labels stay pixel art.
 * Built once per process, like [pixelFontFamily].
 */
fun readingFontFamily(context: Context): FontFamily {
    readingFamily?.let { return it }
    return synchronized(fontLock) {
        readingFamily ?: run {
            val assets = context.applicationContext.assets
            FontFamily(
                ComposeFont("fonts/AtkinsonHyperlegible-Regular.ttf", assets),
                ComposeFont("fonts/AtkinsonHyperlegible-Bold.ttf", assets, androidx.compose.ui.text.font.FontWeight.Bold),
                ComposeFont("fonts/AtkinsonHyperlegible-Italic.ttf", assets, style = androidx.compose.ui.text.font.FontStyle.Italic),
            ).also { readingFamily = it }
        }
    }
}

@Volatile private var readingFamily: FontFamily? = null

/** Atkinson Hyperlegible alone, regular or bold (SETTINGS > FONT's SMOOTH / SMOOTH BOLD), one per process like the others. */
fun atkinsonFamily(context: Context, bold: Boolean): FontFamily {
    (if (bold) atkinsonBold else atkinsonRegular)?.let { return it }
    return synchronized(fontLock) {
        val assets = context.applicationContext.assets
        if (bold) atkinsonBold ?: FontFamily(ComposeFont("fonts/AtkinsonHyperlegible-Bold.ttf", assets)).also { atkinsonBold = it }
        else atkinsonRegular ?: FontFamily(ComposeFont("fonts/AtkinsonHyperlegible-Regular.ttf", assets)).also { atkinsonRegular = it }
    }
}

/** OpenDyslexic alone, regular or bold (SETTINGS > FONT), one per process like the others. */
private fun dyslexicFamily(context: Context, bold: Boolean): FontFamily = synchronized(fontLock) {
    dyslexic.getOrPut(bold) { FontFamily(ComposeFont("fonts/OpenDyslexic-${if (bold) "Bold" else "Regular"}.otf", context.applicationContext.assets)) }
}

private val dyslexic = HashMap<Boolean, FontFamily>()

/** VIEW MODERN's font: Nunito SemiBold as the normal weight, ExtraBold as bold, Medium for its buttons' labels (Latin only; the rest falls to the device's
 * sans-serif glyph by glyph). */
fun nunitoFamily(context: Context): FontFamily {
    nunito?.let { return it }
    return synchronized(fontLock) {
        val assets = context.applicationContext.assets
        nunito ?: FontFamily(
            ComposeFont("fonts/Nunito-Medium.ttf", assets, androidx.compose.ui.text.font.FontWeight.Medium),
            ComposeFont("fonts/Nunito-SemiBold.ttf", assets, androidx.compose.ui.text.font.FontWeight.Normal),
            ComposeFont("fonts/Nunito-SemiBold.ttf", assets, androidx.compose.ui.text.font.FontWeight.SemiBold),
            ComposeFont("fonts/Nunito-ExtraBold.ttf", assets, androidx.compose.ui.text.font.FontWeight.Bold),
        ).also { nunito = it }
    }
}

/** GAME FONT's letters for the game screen's own renderer ([DialogueText]), one typeface each per process; null = the game's. */
fun dialogueTypeface(context: Context, font: com.pokedaisy.app.companion.GameFont): Typeface? = synchronized(fontLock) {
    val file = when (font) {
        // The same name can be another file by now (added again): by what it is too. One that can't be read is SMOOTH.
        is com.pokedaisy.app.companion.ui.theme.AddedGameFont -> font.font.file.toFile().let { f ->
            runCatching { dialogueFaces.getOrPut("$f:${f.length()}:${f.lastModified()}") { Typeface.Builder(f).build()!! } }.getOrNull()?.let { return it }
            "AtkinsonHyperlegible-Regular.ttf"
        }
        com.pokedaisy.app.companion.DialogueFont.SYSTEM -> return Typeface.SANS_SERIF
        com.pokedaisy.app.companion.DialogueFont.NARROW ->
            return dialogueFaces.getOrPut("narrow") { Typeface.create("sans-serif-condensed", Typeface.NORMAL) }
        com.pokedaisy.app.companion.DialogueFont.MODERN -> "Nunito-SemiBold.ttf"
        com.pokedaisy.app.companion.DialogueFont.SMOOTH -> "AtkinsonHyperlegible-Regular.ttf"
        com.pokedaisy.app.companion.DialogueFont.SMOOTH_BOLD -> "AtkinsonHyperlegible-Bold.ttf"
        com.pokedaisy.app.companion.DialogueFont.OPEN_DYSLEXIC -> "OpenDyslexic-Regular.otf"
        com.pokedaisy.app.companion.DialogueFont.OPEN_DYSLEXIC_BOLD -> "OpenDyslexic-Bold.otf"
        // GAME, and nothing else there is.
        else -> return null
    }
    dialogueFaces.getOrPut(file) { Typeface.createFromAsset(context.applicationContext.assets, "fonts/$file") }
}

private val dialogueFaces = HashMap<String, Typeface>()

@Volatile private var nunito: FontFamily? = null
@Volatile private var atkinsonRegular: FontFamily? = null
@Volatile private var atkinsonBold: FontFamily? = null
