package com.pokedaisy.app.companion.ui

import androidx.compose.ui.graphics.graphicsLayer
import com.pokedaisy.app.companion.ui.theme.themed
import com.pokedaisy.app.companion.ui.theme.DarkMode
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import com.pokedaisy.app.companion.data.isHgss
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.isN3ds
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.isGameBoyGame
import com.pokedaisy.app.companion.data.isRedBlue
import com.pokedaisy.app.companion.data.isPureRgb
import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import com.pokedaisy.app.companion.ui.theme.pixelFontFamily
import com.pokedaisy.app.companion.ui.theme.rememberGameBackground
import kotlin.math.max

/**
 * FireRed's OPTION screen, sampled 1:1 from the game (headless mGBA): a white
 * title window, a grey list window whose current row is white, grey labels
 * and red values. Fixed for every game and theme. The building blocks below
 * (title window, list window, `LABEL  VALUE` rows, buttons, overlays) are the
 * app's shared menu look - the companion's SETTINGS and STATES tabs and the
 * top-screen Library/Settings are all built from them.
 */
object OptionColors {
    // A Game Boy game gets its own windows instead (Gen 1: black text on white, no
    // shadows, the text box's double line - sampled headless from Yellow's menus).
    // Read through activeGame like the rest of the per-game look (CompanionScreen is
    // keyed on the game, so a switch redraws) - only while a game is open ([inGame]):
    // the top-screen Library / Settings keep the app's own look after Yellow closes.
    // Crystal's (Gen 2) menus are the same black-on-white text boxes.
    internal val gen1 get() = inGame && activeGame.isGameBoyGame

    /** A game's skin's own palette ([CompanionSkins.current]), or null: OptionColors' own. */
    private val sk: SkinColors? get() = if (contrast) com.pokedaisy.app.companion.ui.theme.HighContrast.colors(dark, modernView) else CompanionSkins.current.activeColors?.let { colors ->
        val modernSkin = CompanionSkins.current === CompanionSkins.MODERN
        val game = CompanionSkins.gameHue
        // IN GAME GAME COLORS in RETRO: the style palette in the game's hue (below), not the game skin's old windows.
        if (game != null && !modernSkin) return@let null
        // VIEW MODERN follows the game's colours there, else the THEME, like the menu style does; a 3DS game's own skin
        // keeps its colours.
        val t = AppColors.theme
        val hue = game ?: t.hue
        if (hue == null || !modernSkin) colors
        else colors.inTheme(hue, gameValue ?: if (dark) t.valueNight else t.value)
    }

    /** A game's screens are up (PokeDaisyActivity resumed); Compose state, so the look follows at once. */
    var inGame: Boolean
        get() = inGameState.value
        set(v) { inGameState.value = v }
    private val inGameState = androidx.compose.runtime.mutableStateOf(false)

    /** HIGH CONTRAST: its own windows, text and build, over the THEME, a game's skin and the Game Boy look. */
    val contrast get() = com.pokedaisy.app.companion.ui.theme.HighContrast.on

    /** DARK MODE ([DarkMode]): every colour below has its dark twin, Gen 1's included. */
    val dark get() = DarkMode.on

    // Gen 1: black on white; dark mode turns its windows round (white on black), same lines.
    // Red / Blue run as a Super Game Boy: their white and black are its palettes' (sampled headless).
    private val G1_INK get() = if (contrast) com.pokedaisy.app.companion.ui.theme.HighContrast.ink(dark) else if (dark) Color(0xFFE8E8E8) else gbInk(activeGame)
    private val G1_PAPER get() = if (contrast) com.pokedaisy.app.companion.ui.theme.HighContrast.paper(dark) else if (dark) Color(0xFF181818) else gbPaper(activeGame)

    /** A Game Boy game's own black and white in light mode: Yellow's and Gen 2's GBC ones, Red / Blue's (and Japanese Green's) SGB ones,
     * PureRed / PureBlue's and Brown's pure black (their Color / SGB palettes, sampled headless). */
    fun gbInk(game: GameKind?): Color = if (game.isRedBlue || game == GameKind.GREEN_JP) Color(0xFF181010) else if (game.isPureRgb || game == GameKind.BROWN) Color.Black else Color(0xFF181818)
    fun gbPaper(game: GameKind?): Color = if (game.isRedBlue || game == GameKind.GREEN_JP) Color(0xFFFFEFFF) else Color(0xFFFFFFFF)
    // Brown's text boxes are its own: black, cream, green, black (its party screen's colours, sampled headless; over the
    // field they take the map's two middle colours), here a pixel each.
    private val G1_FRAME get() = if (activeGame == GameKind.BROWN) listOf(G1_PAPER to 1, G1_INK to 1, BROWN_CREAM to 1,
        BROWN_GREEN to 1, G1_INK to 1, G1_PAPER to 1)
        // The double line from the window's edge, like the tab chips: a paper band outside it squared its corners
        // and set the windows in from the tab bar's ends.
        else listOf(G1_INK to 1, G1_PAPER to 1, G1_INK to 1, G1_PAPER to 1)
    private val BROWN_CREAM = Color(0xFFF7D67B)
    private val BROWN_GREEN = Color(0xFF4AA55A)

    // The top screen's light backdrop (DaisyBackdrop, every theme's but HALLOWEEN's and NEW YEAR's): text drawn
    // straight on it takes the windows' dark grey instead of white. Never inside a game (the game's own backdrops),
    // nor in dark mode (its backdrop is dark).
    private val daisy get() = !inGame && !dark && !AppColors.theme.darkPage

    /** [light] or, in dark mode, [dark] (both FireRed OPTION-style; Gen 1 has its own). */
    private fun c(light: Long, dark: Long) = Color(if (this.dark) dark else light)

    /** THEME (ThemeSpec): a window's colour in the theme's hue, the way [c] gives dark mode's twin. */
    fun tint(color: Color): Color = gameTint?.let { color.themed(it, GAME_WASH) }
        ?: AppColors.theme.let { t -> t.hue?.let { color.themed(it, t.wash) } ?: color }
    private fun w(light: Long, dark: Long) = tint(c(light, dark))
    /** How much of the game's hue the greys take under IN GAME GAME COLORS (a theme's own, about). */
    private const val GAME_WASH = 0.5f
    private val plainTheme get() = AppColors.theme.hue == null && gameTint == null

    /** The menus' build (MENU STYLE, [com.pokedaisy.app.companion.ui.theme.UiStyle]); null = CLASSIC, and always on the
     * Game Boy games, which keep their own windows. */
    val style: com.pokedaisy.app.companion.ui.theme.UiStylePalette?
        // A game's skin (GAME LOOK: the 3DS games' own look) and the Game Boy games' windows keep theirs.
        // VIEW MODERN's skin sets the windows and leaves the build (keys, sections, cells) to UiStyle.MODERN's palette.
        get() = if (gen1) null else if (contrast) com.pokedaisy.app.companion.ui.theme.HighContrast.style(dark, modernView) else if (sk != null && CompanionSkins.current !== CompanionSkins.MODERN) null else run {
            val current = com.pokedaisy.app.companion.ui.theme.UiStyles.current
            val gameHue = CompanionSkins.gameHue
            when {
                // Unbound wears SUMMARY MINT in its own purple and gold (the user's call), while it's the game that's up.
                unboundRetro -> com.pokedaisy.app.companion.ui.theme.unboundStylePalette(dark)
                // IN GAME GAME COLORS: the app's menus in the game's colours.
                gameHue != null -> com.pokedaisy.app.companion.ui.theme.themedStylePalette(current, dark, gameHue, calmed = false)
                else -> com.pokedaisy.app.companion.ui.theme.themedStylePalette(current, dark, AppColors.theme.hue, accent = AppColors.theme.accentHue,
                    deepBands = AppColors.theme.tabLook == com.pokedaisy.app.companion.ui.theme.TabLook.NAV)
            }
        }
    /** Unbound's own SUMMARY MINT palette is up (RETRO, its game on GAME COLORS, or a preview of it). */
    private val unboundRetro: Boolean get() =
        com.pokedaisy.app.companion.ui.theme.UiStyles.current == com.pokedaisy.app.companion.ui.theme.UiStyle.SUMMARY_MINT &&
            activeGame == com.pokedaisy.app.companion.data.GameKind.UNBOUND &&
            ((inGame && CompanionSkins.enabled) || com.pokedaisy.app.companion.ui.theme.UiStyles.override != null)
    /** The game's hue for the windows' tint and values; none under Unbound's own palette, which has its colours already. */
    private val gameTint: Float? get() = CompanionSkins.gameHue?.takeUnless { unboundRetro }
    /** [c] is one of the windows' own frames', not a colour that says something (the one on show, the foe's). */
    internal fun windowLine(c: Color): Boolean = c == listLayers.firstOrNull()?.first || c == titleLayers.firstOrNull()?.first ||
        c == headerLayers.firstOrNull()?.first || c == cutLine || c == frameDark || c == style?.button?.outline
    /** A MENU STYLE joins its windows edge to edge: a title strip straight on its list, tabs on the window's side. */
    val joined get() = style != null
    private fun List<Pair<Color, Int>>.tinted() = map { (color, width) -> tint(color) to width }
    /** The title window (OptionTitleWindow) alone: [style]'s header, else the white title window. Buttons and chips keep
     * [titleFill] / [titleLayers]. */
    val headerFill get() = style?.let { tint(it.titleFill) } ?: titleFill
    val headerText get() = style?.titleText ?: titleText
    val headerShadow get() = style?.titleShadow ?: titleShadow
    val headerLayers get() = style?.titleLayers?.tinted() ?: titleLayers

    val hintBar get() = if (contrast) Color.Black else if (gen1) c(0xFF181818, 0xFF303030) else c(0xFF007BC6, 0xFF0B5C94)
    val hintText get() = Color(0xFFFFFFFF)
    val hintShadow get() = if (gen1 || contrast) Color.Transparent else c(0xFF636363, 0xFF06263D)
    // Dark windows keep the light ones' build - a dark outer line, a lighter inner one - in slate.
    val titleLayers get() = sk?.titleLayers ?: (if (gen1) G1_FRAME else if (dark) listOf(tint(Color(0xFF0B0D11)) to 2, tint(Color(0xFF465061)) to 1)
        else listOf(tint(Color(0xFF63737B)) to 2, tint(Color(0xFFCED6D6)) to 1))
    val titleFill get() = sk?.titleFill ?: (if (gen1) G1_PAPER else w(0xFFFFFFFF, 0xFF262B34))
    val titleText get() = sk?.titleText ?: (if (gen1) G1_INK else w(0xFF636363, 0xFFE3E6EC))
    // The game's shadow sits between the text and the window (lighter than grey text on white): mirrored in dark.
    val titleShadow get() = sk?.titleShadow ?: (if (gen1) Color.Transparent else w(0xFFD6D6CE, 0xFF3F4652))
    val listLayers get() = sk?.listLayers ?: (if (gen1) G1_FRAME else style?.listLayers?.tinted() ?: (if (dark) listOf(
        Color(0xFF050608) to 1, Color(0xFF6F6FB8) to 1, Color(0xFF3B3653) to 2,
        Color(0xFF242932) to 1, Color(0xFF2D333E) to 2,
    ) else listOf(
        Color(0xFF293131) to 1, Color(0xFF8C8CCE) to 1, Color(0xFF736B84) to 2,
        Color(0xFFDED6DE) to 1, Color(0xFFFFFFFF) to 2,
    )).map { (color, width) -> tint(color) to width })
    val listFill get() = sk?.listFill ?: (if (gen1) G1_PAPER else style?.let { tint(it.listFill) } ?: w(0xFFE0DFDF, 0xFF1D2128))
    /** A picture's well inside a window: [listFill] in CLASSIC (its windows are white), the style's own well otherwise. */
    val well get() = style?.let { tint(it.well) } ?: listFill
    /** Every other row of a long list (pick-lists, COLLECTION): the style's band, else a touch of the label's colour. */
    val rowStripe get() = style?.stripe?.let { tint(it) } ?: androidx.compose.ui.graphics.lerp(listFill, label, if (dark) 0.06f else 0.04f)
    /** The cursor row (Gen 1 marks it with its ▶; here a light grey band, a lighter slate in dark). */
    val rowSelected get() = sk?.rowSelected ?: (if (gen1) (if (activeGame.isRedBlue || activeGame == GameKind.GREEN_JP) c(0xFFE6D6E6, 0xFF3A3A3A) else c(0xFFDCDCDC, 0xFF3A3A3A))
        else style?.let { tint(it.selected) } ?: w(0xFFFFFFFF, 0xFF353C49))
    val label get() = sk?.label ?: (if (gen1) G1_INK else themeText ?: style?.let { tint(it.label) } ?: w(0xFF575656, 0xFFCDD1D9))
    val labelShadow get() = sk?.labelShadow ?: (if (gen1) Color.Transparent else themeText?.let { t ->
        // Under the text toward the window, as the look's own shadow is: lighter in light mode, darker at night.
        if (dark) lerp(t, Color.Black, 0.72f) else lerp(t, Color.White, 0.68f)
    } ?: style?.let { tint(it.labelShadow) } ?: w(0xFFBCBBB4, 0xFF3A404B))
    /** A theme's own text colour (EDIT THEME > TEXT COLOR) for this mode; none in a game on GAME COLORS ([AppColors.theme]). */
    private val themeText: Color? get() = AppColors.theme.let { if (dark) it.textNight else it.text }
    /** FireRed's red (at night a soft coral: the user's call, 2026-11-29, less contrast); a theme's own colour (THEME). */
    val value get() = sk?.value ?: (if (gen1) G1_INK else if (plainTheme) c(0xFFCB0707, 0xFFF2A49B)
        else gameValue ?: AppColors.theme.let { if (dark) it.valueNight else it.value })
    // A faint pink by day, not FireRed's orange (the user's call, 2026-12-20: much lighter under red text, everywhere).
    val valueShadow get() = sk?.valueShadow ?: (if (gen1) Color.Transparent else if (plainTheme) c(0xFFF7D9D3, 0xFF3E2430)
        else (gameValue ?: AppColors.theme.let { if (dark) it.valueNight else it.value }).let {
            if (dark) lerp(it, Color.Black, 0.62f) else lerp(it, Color.White, 0.82f)
        })
    /** IN GAME GAME COLORS' values ([CompanionSkins.gameHue]): a deep colour of the game's hue (light in dark mode). */
    private val gameValue: Color? get() = gameTint?.let {
        if (dark) com.pokedaisy.app.companion.ui.theme.hslColor(it, 0.9f, 0.68f) else com.pokedaisy.app.companion.ui.theme.hslColor(it, 0.85f, 0.38f)
    }
    /** Something done in the game went through: FireRed's stdpal_0 green (TEXT_COLOR_GREEN). */
    val success get() = if (contrast) c(0xFF005A00, 0xFF7CFF7C) else if (gen1) G1_INK else c(0xFF209C08, 0xFF6BD65A)
    /** The party menu's field moves (FLY, CUT...): TEXT_COLOR_BLUE on LIGHT_BLUE, FireRed's stdpal_0. */
    val fieldMove get() = if (contrast) c(0xFF0000A8, 0xFFA8C8FF) else if (gen1) G1_INK else c(0xFF3152CD, 0xFF86A6FF)
    val fieldMoveShadow get() = if (gen1 || contrast) Color.Transparent else c(0xFFA4C5F6, 0xFF26315E)
    /** A field-move button's frame: [titleLayers]' build in those blues. */
    val fieldMoveLayers get() = if (contrast) listOf(fieldMove to 2) else if (gen1) G1_FRAME else if (dark) listOf(Color(0xFF0B0D11) to 2, Color(0xFF4A62C8) to 1)
        else listOf(Color(0xFF3152CD) to 2, Color(0xFFA4C5F6) to 1)
    /** A featured settings group's band (MAKEOVER): the field-move blue's frame over a pale blue, so it stands out from
     * the red group titles. Gen 1: its black band, like the other titles there. */
    val featureFill get() = if (gen1) G1_INK else c(0xFFDCE8FC, 0xFF1C2546)
    val featureText get() = if (gen1) G1_PAPER else fieldMove
    val featureShadow get() = if (gen1) Color.Transparent else fieldMoveShadow
    /** Secondary text (paths, timestamps, hints) - lighter than [label] (dimmer in dark). */
    // Grey text: a theme's hue only lightly (at full wash a mid grey read as coloured ink: red descriptions in CHERRY).
    private fun soft(light: Long, dark: Long) = gameTint?.let { c(light, dark).themed(it, GAME_WASH * 0.3f) }
        ?: AppColors.theme.let { t -> t.hue?.let { c(light, dark).themed(it, t.wash * 0.3f) } ?: c(light, dark) }
    val muted get() = sk?.muted ?: (if (gen1) c(0xFF787878, 0xFF9A9A9A) else soft(0xFF8C8C94, 0xFF8F95A3))
    val mutedShadow get() = sk?.mutedShadow ?: (if (gen1) Color.Transparent else soft(0xFFD6D6D6, 0xFF2C313A))
    /** The dark outer line of [listLayers], for frames drawn around images. */
    val frameDark get() = sk?.frameDark ?: (if (gen1) c(0xFF181818, 0xFF000000) else w(0xFF293131, 0xFF050608))
    val frameLight get() = sk?.frameLight ?: (if (gen1) G1_PAPER else w(0xFF8C8CCE, 0xFF6F6FB8))
    /** Text straight on a game backdrop: white with the hint bar's grey shadow (black on Gen 1's white,
     * the windows' grey on PokeDaisy's light backdrop). Dark mode's backdrops are dimmed: white. */
    val onBackdrop get() = sk?.onBackdrop ?: (if (gen1) G1_INK else if (daisy) label else Color(0xFFFFFFFF))
    val onBackdropShadow get() = sk?.onBackdropShadow ?: (if (gen1) Color.Transparent else if (daisy) labelShadow
        else if (AppColors.theme.darkPage && !inGame) Color(0xFF000000) else c(0xFF404850, 0xFF000000))
    /** A tab chip's frame: the title window's, or for Gen 1 just its double line (black, white, black) - its
     * full text-box frame is six pixels a side, which left a narrow chip no room for CHEEVOS. */
    val chipLayers get() = if (gen1) listOf(G1_INK to 1, G1_PAPER to 1, G1_INK to 1) else titleLayers
    /** The tab bar's chips: the open one white over grey idle ones (Gen 1: the cursor row's grey over white;
     * dark: the cursor row's slate over the list's). */
    val tabSelectedFill get() = sk?.tabSelectedFill ?: (if (gen1) rowSelected else if (dark) rowSelected else titleFill)
    val tabIdleFill get() = sk?.tabIdleFill ?: (if (gen1) G1_PAPER else listFill)
    /** The style's keys (buttons, the tab bar's chips); null = the classic chips and buttons. */
    val buttonKey get() = style?.button
    fun tabKey(open: Boolean) = style?.let { if (open) it.tabOpen else it.tab }
    /** The other side's band (battle INFO's FOE), and its shadow: the section's colours where the style has none. */
    val foeBand get() = style?.let { tint(it.foeFill ?: it.sectionFill) }
    /** Connected cells: your side's (and every list's) and the foe's; null in CLASSIC. */
    val cells get() = style?.let { it.cells ?: com.pokedaisy.app.companion.ui.theme.CellColors(it.separatorDark, it.listFill, it.stripe ?: it.well, it.sectionFill, it.sectionText, it.sectionShadow) }
    val foeCells get() = style?.let { it.foeCells } ?: cells
    /** [cells] / [foeCells] for a block already drawn as one: never null. [style] is read from plain globals (the running
     * game, its skin), so a block that recomposes alone after the style went away (a game switched under it) found
     * null and crashed (Crashlytics, 1.6.2.2: battle INFO's StyledInfoBody); it then draws in the plain windows' colours
     * until its parent catches up. */
    val cellsOrPlain get() = cells ?: plainCells
    val foeCellsOrPlain get() = foeCells ?: plainCells
    private val plainCells get() = com.pokedaisy.app.companion.ui.theme.CellColors(divider, listFill, rowStripe, titleFill, titleText, titleShadow)
    val foeBandShadow get() = style?.let { it.foeShadow ?: it.sectionShadow }
    /** The foe's colour as text on its washed panel: the shadow on light paper, the band itself on dark. */
    val foeInk get() = if (dark) foeBand else foeBandShadow?.let { tint(it) }
    /** RAINBOW ([com.pokedaisy.app.companion.ui.theme.ThemeSpec.rainbow]): a tab chip's or button's own colour,
     * [slot] picking one of seven (a tab by its place in the bar: a full bar is seven chips, a button by
     * [nextRainbowSlot]); null = the usual look (any other theme, and the Game Boy games' black-on-white). */
    /** NAVIGATOR ([com.pokedaisy.app.companion.ui.theme.TabLook.NAV]): a tab key's colour by its [slot] in the bar; null = the
     * usual look (any other theme, and the Game Boy games' black-on-white). */
    fun navKey(slot: Int): Color? = if (!navTabs) null else NAV_KEYS[slot.mod(NAV_KEYS.size)]
    /** The tab bar sits on NAVIGATOR's dark dock. */
    val navTabs: Boolean get() = !gen1 && AppColors.theme.tabLook == com.pokedaisy.app.companion.ui.theme.TabLook.NAV
    private val NAV_KEYS = listOf(
        Color(0xFF1AA428), Color(0xFFD8222A), Color(0xFFE3A20D), Color(0xFF1C86F0), Color(0xFF9C6CD8), Color(0xFFEE6CB8),
    )

    fun rainbow(slot: Int): RainbowColors? =
        if (gen1 || !AppColors.theme.rainbow) null else RainbowColors.of(RAINBOW[slot.mod(RAINBOW.size)], dark)
    private val RAINBOW = listOf(0xFFE83838, 0xFFF88A20, 0xFFE0A800, 0xFF40B048, 0xFF3C88E0, 0xFF8E58D0, 0xFFE8509A).map { Color(it) }
    /** The next button's [rainbow] slot, taken once when it's first drawn: buttons drawn one after another (a header's,
     * a window's NO THANKS / TRY IT) get the next colours, so neighbours never match. (Composition runs on one thread.) */
    fun nextRainbowSlot(): Int = rainbowSlots++
    private var rainbowSlots = 0
    /** Settings group titles: Gen 1's value colour is the rows' black, so its titles get a black band (white text). */
    val groupTitleFill: Color? get() = if (gen1) G1_INK else null
    val groupTitleText get() = if (gen1) G1_PAPER else value
    val groupTitleShadow get() = if (gen1) Color.Transparent else valueShadow
    /** The dashed line between list rows (the bag list's 6/2 dash). */
    val divider get() = sk?.divider ?: (if (gen1) c(0xFFB0B0B0, 0xFF505050) else style?.let { tint(it.rule ?: it.separatorDark) } ?: w(0xFFC6C5C5, 0xFF353B46))
    /** Gen 1's pictures are ink on the Game Boy's paper (the paper left clear): in dark mode they get their
     * white back, a card behind the sprite, or their outline vanishes into the dark. Null = no card. */
    val spritePaper: Color? get() = if (gen1 && dark) Color(0xFFFFFFFF) else null
    /** Text on an [OptionBadge] (the value colour's pill): white, or Gen 1's paper (its value is the ink). */
    val badgeText get() = if (contrast) com.pokedaisy.app.companion.ui.theme.HighContrast.paper(dark) else if (gen1) G1_PAPER else Color(0xFFFFFFFF)
    /** A NEW tag's fill (the library's just-added games): a party-menu HP green, softer at night. */
    val newBadge get() = if (contrast) success else if (gen1) G1_INK else c(0xFF2F9E44, 0xFF3FAF57)
    /** A favorite game's star (the library): a Poké Ball gold. */
    val favorite get() = if (contrast) value else c(0xFFE0A010, 0xFFF2C24A)
    val newBadgeShadow get() = if (gen1 || contrast) Color.Transparent else c(0x99135C24, 0x99103A1A)
    /** The dark box behind a picture that isn't there yet (covers, badges, state thumbnails); darker
     * still in dark mode, so it stays a hole in the window rather than matching it. */
    val imageWell get() = c(0xFF20242C, 0xFF0C0E12)
    /** Over everything a dark mode backdrop draws (a game's party art): how much black. 0 in light mode. */
    val backdropScrim get() = if (dark) 0.55f else 0f

    // The docs reader (DocsScreen.kt): a page of reading text in Atkinson Hyperlegible, dark on white
    // (light on slate in dark mode; Gen 1's ink on its paper).
    val readingPaper get() = if (gen1 || contrast) G1_PAPER else w(0xFFFFFFFF, 0xFF262B34)
    val readingText get() = if (gen1 || contrast) G1_INK else w(0xFF26262E, 0xFFE3E6EC)
    val readingMuted get() = if (contrast) muted else if (gen1) c(0xFF505050, 0xFFB0B0B0) else w(0xFF5E5D6B, 0xFFA9AFBC)
    val readingLink get() = if (contrast) fieldMove else if (gen1) G1_INK else c(0xFF2F5FD0, 0xFF8AB4FF)
    /** Behind a `code` span: a button or setting name, set in the pixel font. */
    val readingCode get() = if (gen1) c(0xFFE4E4E4, 0xFF303030) else w(0xFFF0EFF5, 0xFF353C49)
    /** A search hit's matched words. */
    val readingMark get() = if (contrast) c(0xFFFFE58A, 0xFF4A3E10) else c(0xFFFFE58A, 0xFF6B5A1E)
    /** A callout's bar and tint: [kind] is tip / note / warning. */
    fun noteBar(kind: String) = when (kind) {
        "tip" -> c(0xFF2C9A44, 0xFF4CC266)
        "warning" -> c(0xFFE83028, 0xFFFF6A5C)
        else -> c(0xFFF8D030, 0xFFE0B830)
    }
    fun noteFill(kind: String) = if (gen1 || contrast) G1_PAPER else when (kind) {
        "tip" -> c(0xFFEFFAF1, 0xFF1F3326)
        "warning" -> c(0xFFFFF1EF, 0xFF3A2422)
        else -> c(0xFFFFFAF0, 0xFF37321F)
    }
}

/**
 * The OPTION look's colours for one part of the UI, read through [optionLook]: [Live] (OptionColors, the default,
 * dark mode included) unless a screen lays another over it with [LocalOptionLook] - the FIELD HUD's GLASS panels.
 * Only the summary screens (MonDetailScreen and its sections) and [OptionListWindow] read it so far.
 */
interface OptionLook {
    val label: Color
    val labelShadow: Color
    val value: Color
    val valueShadow: Color
    val muted: Color
    val mutedShadow: Color
    val titleFill: Color
    val listFill: Color
    val listLayers: List<Pair<Color, Int>>
    /** A bar's dark outline (the summary's HP / EXP / IV bars). */
    val frameDark: Color
    /** The summary's [Separator]: a dark line over a light one. */
    val separatorDark: Color
    val separatorLight: Color
    /** The summary's party strip: the squares, and the shown Pokémon's. */
    val stripIdle: Color
    val stripIdleFrame: Color
    val stripLit: Color
    val stripLitFrame: Color
    /** More room inside [OptionListWindow] at its left and right, in GBA pixels (the HUD's summary). */
    val windowPadSides: Int get() = 0

    /** [OptionColors] itself, read when used (so dark mode follows at once). */
    object Live : OptionLook {
        override val label get() = OptionColors.label
        override val labelShadow get() = OptionColors.labelShadow
        override val value get() = OptionColors.value
        override val valueShadow get() = OptionColors.valueShadow
        override val muted get() = OptionColors.muted
        override val mutedShadow get() = OptionColors.mutedShadow
        override val titleFill get() = OptionColors.titleFill
        override val listFill get() = OptionColors.listFill
        override val listLayers get() = OptionColors.listLayers
        override val frameDark get() = OptionColors.frameDark
        override val separatorDark get() = OptionColors.tint(OptionColors.style?.separatorDark ?: if (OptionColors.dark) Color(0xFF0E1116) else Color(0xFFB8B8C0))
        override val separatorLight get() = OptionColors.tint(OptionColors.style?.separatorLight ?: if (OptionColors.dark) Color(0xFF3A414D) else Color(0xFFE8E8EC))
        // A slate blue, the lit one white (dark mode: deeper, the lit one the cursor row's); a theme's hue (THEME).
        override val stripIdle get() = OptionColors.tint(if (OptionColors.dark) Color(0xFF2E3A52) else Color(0xFFA8B4C8))
        override val stripIdleFrame get() = OptionColors.tint(if (OptionColors.dark) Color(0xFF151B27) else Color(0xFF68748C))
        override val stripLit get() = OptionColors.tint(if (OptionColors.dark) Color(0xFF4A5468) else Color(0xFFF8F8F8))
        override val stripLitFrame get() = OptionColors.tint(if (OptionColors.dark) Color(0xFF6F7A90) else Color(0xFFC0C8D8))
    }
}

val LocalOptionLook = androidx.compose.runtime.staticCompositionLocalOf<OptionLook> { OptionLook.Live }

/** The [OptionLook] here. */
val optionLook: OptionLook
    @Composable get() = LocalOptionLook.current

/** A dashed row divider along the bottom edge, from [start] px in - the bag
 * list's 6-on/2-off dash, 2 GBA px thick. [u] is one GBA pixel in px. */
fun DrawScope.drawRowDivider(color: Color, u: Float, start: Float) {
    // A MENU STYLE other than CLASSIC: one solid line (its rule), not the bag's dashes.
    if (OptionColors.style != null) {
        drawRect(color, Offset(start, size.height - u), Size(size.width - 2 * start, u))
        return
    }
    val y = size.height - u
    drawLine(
        color, Offset(start, y), Offset(size.width - start, y), strokeWidth = 2 * u,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * u, 2 * u)),
    )
}

/** Every other row of a long list ([odd]) banded, as [OptionLine]'s stripe is, for rows that draw themselves. */
@Composable
fun Modifier.rowBand(odd: Boolean): Modifier = if (odd) background(OptionColors.rowStripe) else this

/**
 * Nested rounded-rect *strokes*, outermost first - [drawLayeredBox]'s frame
 * without the fill, for framing something that draws its own content (a map,
 * a screenshot).
 */
fun DrawScope.drawLayeredFrame(layers: List<Pair<Color, Float>>, radius: Float) {
    var inset = 0f
    var r = radius
    for ((color, width) in layers) {
        drawPixelRoundFrame(
            color, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset),
            r.coerceAtLeast(0f), width,
        )
        inset += width
        r -= width
    }
}

/**
 * The white title window. [onBack] adds a back arrow before the title;
 * [trailing] is right-aligned extra text (e.g. the game's name) and
 * [actions] right-aligned buttons after it.
 */
@Composable
fun OptionTitleWindow(
    title: String,
    m: GbaTextMetrics,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    onBack: (() -> Unit)? = null,
    /** Drawn before the title (after the back arrow): the Library's logo. */
    leading: (@Composable () -> Unit)? = null,
    /** Lines the title may wrap to before it's cut short (a prompt on a narrow screen). */
    titleMaxLines: Int = 1,
    /** A window sits right under it ([WindowGap]): under a MENU STYLE its bottom stays open, a strip on that window. */
    joined: Boolean = false,
    /** VIEW MODERN: rounder than usual, beside a [modernCard] (setup's). */
    corner: Dp? = null,
    actions: @Composable RowScope.() -> Unit = {},
) { KeepCaps {
    val open = joined && OptionColors.joined
    val u = m.u
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                drawLayeredBox(OptionColors.headerLayers.inPx(u.toPx()), OptionColors.headerFill,
                    radius = corner?.takeIf { modernView }?.let { it.toPx() / CompanionSkins.current.radiusScale } ?: (2 * u.toPx()), openBottom = open)
            }
            .padding(horizontal = u * TITLE_SIDE, vertical = u * 6),
    ) {
        leading?.let { it(); Spacer(Modifier.width(u * 6)) }
        if (onBack != null) {
            CompanionBackHandler(onBack = onBack)
            // Not a D-pad stop: B / BACK is the same thing, and the arrow has no focused look.
            Box(Modifier.focusProperties { canFocus = false }.soundClickable(onClick = onBack).padding(end = u * 6)) {
                // A pixel arrow, a font pixel per cell like the title beside it.
                val cell = with(androidx.compose.ui.platform.LocalDensity.current) { m.fontPixel.toDp() }
                Box(Modifier.size(m.lineHeight).semantics { contentDescription = tr("Back") }, contentAlignment = Alignment.Center) {
                    ShadowedPixelIcon(PixelIcons.arrowBack, OptionColors.headerText, OptionColors.headerShadow, m, cell = cell)
                }
            }
        }
        if (trailing == null) {
            Box(Modifier.weight(1f)) {
                GbaText(tr(title), OptionColors.headerText, OptionColors.headerShadow, m, maxLines = titleMaxLines, bold = modernView)
            }
        } else {
            // The title whole; the trailing (the game's name) right-aligned after a gap, and the one
            // that shortens when both don't fit (a wide game font: "OPTI…" read badly).
            GbaText(tr(title), OptionColors.headerText, OptionColors.headerShadow, m)
            Box(Modifier.weight(1f).padding(start = u * 8), contentAlignment = Alignment.CenterEnd) {
                GbaText(trailing, OptionColors.headerText, OptionColors.headerShadow, m)
            }
        }
        actions()
    }
}}

/** GBA pixels from a title window's side to its contents. */
internal const val TITLE_SIDE = 12

/** The room between a title window and the window under it: none under a MENU STYLE, whose windows join. */
@Composable
fun WindowGap(m: GbaTextMetrics) {
    if (!OptionColors.joined) Spacer(Modifier.height(m.u * 4))
}

/** The grey list window: its multi-line frame around [content]. */
@Composable
fun OptionListWindow(
    m: GbaTextMetrics,
    modifier: Modifier = Modifier,
    fill: Color = optionLook.listFill,
    /** GBA pixels more between the frame and the content (blocks of cells that have their own borders). */
    margin: Int = 0,
    content: @Composable () -> Unit,
) {
    val u = m.u
    val look = optionLook
    val layers = look.listLayers
    // HIGH CONTRAST's thicker MODERN line is drawn at a share of its width: the room of the usual frame holds it, and what's
    // inside keeps its size (HOME's cards are laid out to the pixel).
    val frame = if (OptionColors.contrast && modernView) 2 else layers.sumOf { it.second }
    val tabsBeside = LocalTabsBeside.current
    Box(
        modifier = modifier
            .drawBehind {
                val framed = layers.inPx(u.toPx())
                if (tabsBeside && cutBoxes && framed.isNotEmpty() && fill.alpha == 1f) drawCutPanel(
                    fill, gbaPixelPx(), cutFrameColor(framed), cutFrameWidth(framed, gbaPixelPx()), squareTopLeft = true, squareBottomLeft = true,
                ) else drawLayeredBox(framed, fill, radius = 2 * u.toPx())
            }
            .padding(
                horizontal = u * (frame + 2 + look.windowPadSides + margin),
                vertical = u * (frame + 2 + margin),
            ),
    ) {
        // How far the content sits in from the frame as drawn (VIEW MODERN's hairlines are thinner than the frame's GBA
        // pixels), and the fill's corner there: a [PanelHeader] reaches back over it, to the frame, and rounds with it.
        val density = androidx.compose.ui.platform.LocalDensity.current
        val edge = with(density) {
            val drawn = layers.inPx(u.toPx()).sumOf { it.second.toDouble() }.toFloat()
            WindowEdge(
                side = u.toPx() * (frame + 2 + look.windowPadSides + margin) - drawn,
                top = u.toPx() * (frame + 2 + margin) - drawn,
                radius = (2 * u.toPx() - drawn).coerceAtLeast(0f),
            )
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalWindowInset provides edge, LocalTabsBeside provides false, content = content)
    }
}

/** An [OptionListWindow]'s inside, in px: from its content to the frame's inner edge (each side, the top), and the fill's
 * corner radius there (before a smooth skin's scale, like the window's own). */
class WindowEdge(val side: Float, val top: Float, val radius: Float)

/** The [WindowEdge] of the [OptionListWindow] around this content; null outside one. */
val LocalWindowInset = androidx.compose.runtime.staticCompositionLocalOf<WindowEdge?> { null }

/**
 * One `LABEL      VALUE` row, the value column starting ~58% across like the
 * game's. Selected (or D-pad-focused) rows turn white, the game's cursor.
 * [value] null = a plain command row; [valueColor] overrides the red.
 */
@Composable
fun OptionLine(
    label: String,
    value: String?,
    selected: Boolean,
    m: GbaTextMetrics,
    modifier: Modifier = Modifier,
    /** Null: a row high, and a line more with a [subtitle] (a one-line row cut it off: GAME KITS, Discord, 1.7.1-beta.5). */
    height: Dp? = null,
    labelWeight: Float = 0.58f,
    /** A dashed line under the row, between it and the next. */
    divider: Boolean = false,
    /** An [OptionBadge] after the label ("BETA"). */
    labelBadge: String? = null,
    /** Pixel art before the label (RetroAchievements' trophy), a line high. */
    labelIcon: (@Composable () -> Unit)? = null,
    /** [labelIcon]'s square, when not a line high (HUD's / QUICK MENU's SHOW rows: their parts' 16-pixel icons). */
    labelIconSize: Dp? = null,
    /** An [OptionBadge] after the value. */
    valueBadge: String? = null,
    /** False greys the row out and ignores taps (a setting another one has turned off). */
    enabled: Boolean = true,
    /** A smaller grey line under the label: what the row is for. */
    subtitle: String? = null,
    /** The row took the D-pad's focus: a list whose cursor follows it (SETTINGS, so only one row is white). */
    onFocus: (() -> Unit)? = null,
    /** A pixel chevron at the row's right end: it opens a page of its own. */
    chevron: Boolean = false,
    /** Room under the text, inside [height]: the label sits that much above the row's middle. */
    bottomPadding: Dp = 0.dp,
    /** A picture before the label, as tall as the row (DS LAYOUT's miniatures): the label and subtitle beside it. */
    leading: (@Composable () -> Unit)? = null,
    /** The value column as a [GbaSlider] with [value] after it; LEFT / RIGHT move it while the row has the D-pad. */
    slider: SettingSlider? = null,
    /** Every other row of a list: a menu style's band under it. */
    stripe: Boolean = false,
    /** A pick-list's current choice: the games' ◀ cursor drawn at the row's right end (Pixel Operator has no ◀). */
    marker: Boolean = false,
    /** The games' ▶ cursor beside the row while it's selected, in any look (SETTINGS' lists; else a menu style's own). */
    cursorArrow: Boolean = false,
    /** The label in this font (FONT TYPE's pick-list), else the app's. */
    labelFont: com.pokedaisy.app.companion.ui.theme.FontChoice? = null,
    /** A label longer than its line wraps, the row growing past [height] to fit it. */
    labelWraps: Boolean = false,
    /** Something at the row's right end, [trailingCells] font pixels wide (a [RowDrag]'s handle): the value moves left for it. */
    trailing: (@Composable () -> Unit)? = null,
    trailingCells: Int = 0,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    if (onFocus != null) {
        val current by androidx.compose.runtime.rememberUpdatedState(onFocus)
        androidx.compose.runtime.LaunchedEffect(focused) { if (focused) current() }
    }
    // A pop-up this row opens gives the focus back to it ([OverlayStack]); in a pop-up, the current choice starts focused.
    val stack = LocalOverlayStack.current
    val self = remember { FocusRequester() }
    if (enabled) LocalOverlayStart.current?.register(self, current = selected)
    val chevronCell = with(androidx.compose.ui.platform.LocalDensity.current) { m.fontPixel.toDp() }
    val chevronRoom = if (trailing != null) chevronCell * (trailingCells + 1) + m.u * 4
        else if (chevron || marker) chevronCell * (PixelIcons.chevronRight.maxOf { it.length } + 1) + m.u * 4 else 0.dp
    val style = OptionColors.style
    val lit = selected || focused
    val subtitleLine = if (subtitle != null) subtitleMetrics(m).lineHeight else 0.dp
    val rowHeight = height ?: if (subtitle != null) m.rowHeight + subtitleLine + m.u * 2 else m.rowHeight
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .focusRequester(self)
            .fillMaxWidth()
            .then(if (labelWraps) Modifier.heightIn(min = rowHeight) else Modifier.height(rowHeight))
            .then(
                Modifier.background(
                    when {
                        lit -> OptionColors.rowSelected
                        stripe -> OptionColors.rowStripe
                        else -> Color.Transparent
                    },
                ),
            )
            .then(
                when {
                    style?.rule != null -> Modifier.drawBehind {
                        // A ruled style: a solid line under every row.
                        val px = m.u.toPx()
                        drawRect(OptionColors.tint(style.rule), Offset(2 * px, size.height - px), Size(size.width - 4 * px, px))
                    }
                    style != null -> Modifier
                    divider -> Modifier.drawBehind { drawRowDivider(OptionColors.divider, m.u.toPx(), 4 * m.u.toPx()) }
                    else -> Modifier
                },
            )
            .then(
                if ((style?.arrow != null || cursorArrow) && lit && enabled) Modifier.drawBehind {
                    // The games' ▶ cursor, in the row's left margin: a style's colour, else the label's ink. Level with the
                    // label, not the middle of a row with a description under it.
                    val px = m.u.toPx()
                    val mid = ((size.height - bottomPadding.toPx() - subtitleLine.toPx()) / px / 2).toInt()
                    val ink = style?.arrow?.let { OptionColors.tint(it) } ?: OptionColors.label
                    if (modernView) {
                        // VIEW MODERN: a smooth pointer, not pixel steps.
                        val cy = (mid + 0.5f) * px
                        drawPath(androidx.compose.ui.graphics.Path().apply {
                            moveTo(2 * px, cy - 3.5f * px); lineTo(6 * px, cy); lineTo(2 * px, cy + 3.5f * px); close()
                        }, ink)
                    } else
                    for (i in 0..3) drawRect(ink, Offset((2 + i) * px, (mid - 3 + i) * px), Size(px, (7 - 2 * i) * px))
                } else Modifier,
            )
            .then(if (enabled) Modifier.soundClickable(interactionSource = interaction, indication = null, onClick = { stack?.lastClicked = self; onClick() }) else Modifier)
            .then(if (enabled && slider != null) Modifier.onPreviewKeyEvent { slider.onKey(it) } else Modifier)
            .padding(start = m.u * 8, end = m.u * 8, bottom = bottomPadding),
    ) {
        val text = @Composable { Column(Modifier.fillMaxWidth()) {
            // The label and value columns stay where they are with or without a chevron, so values line up down a list.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(labelWeight), verticalAlignment = Alignment.CenterVertically) {
                    labelIcon?.let { Box(Modifier.size(labelIconSize ?: m.lineHeight)) { it() }; Spacer(Modifier.width(m.u * 4)) }
                    val labelColor = if (enabled) OptionColors.label else OptionColors.muted
                    val labelShadow = if (enabled) OptionColors.labelShadow else OptionColors.mutedShadow
                    GbaText(tr(label), labelColor, labelShadow, m, font = labelFont, maxLines = if (labelWraps) Int.MAX_VALUE else 1)
                    labelBadge?.let {
                        // NEW (a just-shipped feature, companion.NewFeatures) in the Library's green; anything else red.
                        val new = it == com.pokedaisy.app.companion.NewFeatures.NEW_TAG
                        OptionBadge(
                            it, m, Modifier.padding(start = m.u * 6),
                            fill = if (new) OptionColors.newBadge else OptionColors.value,
                        )
                    }
                }
                if (slider != null) {
                    Row(Modifier.weight(1f - labelWeight).padding(end = chevronRoom), verticalAlignment = Alignment.CenterVertically) {
                        // Up to SLIDER_MAX GBA pixels long: across the top screen's wide value column it ran half the screen.
                        GbaSlider(slider, m, enabled, Modifier.weight(1f, fill = false).widthIn(max = m.u * SLIDER_MAX).fillMaxWidth())
                        Spacer(Modifier.width(m.u * 6))
                        // As wide as "100%" whatever it shows, so the bar doesn't move as the number shrinks.
                        Box(contentAlignment = Alignment.CenterEnd) {
                            GbaText("100%", Color.Transparent, Color.Transparent, m)
                            value?.let {
                                if (enabled) GbaText(tr(it), OptionColors.value, OptionColors.valueShadow, m)
                                else GbaText(tr(it), OptionColors.muted, OptionColors.mutedShadow, m)
                            }
                        }
                    }
                } else if (value != null) {
                    Row(
                        Modifier.weight(1f - labelWeight).padding(end = chevronRoom), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (enabled) GbaText(tr(value), OptionColors.value, OptionColors.valueShadow, m)
                        else GbaText(tr(value), OptionColors.muted, OptionColors.mutedShadow, m)
                        valueBadge?.let { OptionBadge(it, m, Modifier.padding(start = m.u * 6)) }
                    }
                }
            }
            // Under the label and the value both: the whole row's width, so it isn't cut off beside a value.
            subtitle?.let {
                val small = subtitleMetrics(m)
                GbaText(tr(it), OptionColors.muted, OptionColors.mutedShadow, small, modifier = Modifier.padding(end = chevronRoom))
            }
        } }
        if (leading == null) text()
        else Row(verticalAlignment = Alignment.CenterVertically) {
            leading()
            Spacer(Modifier.width(m.u * 6))
            text()
        }
        if (marker) {
            ShadowedPixelIcon(
                PixelIcons.cursorLeft, OptionColors.value, OptionColors.valueShadow,
                m, cell = chevronCell, modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
        if (trailing != null) Box(Modifier.align(Alignment.CenterEnd)) { trailing() }
        if (chevron) {
            ShadowedPixelIcon(
                PixelIcons.chevronRight,
                if (enabled) OptionColors.label else OptionColors.muted,
                if (enabled) OptionColors.labelShadow else OptionColors.mutedShadow,
                m, cell = chevronCell, modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

/** The longest an [OptionLine]'s slider gets, in GBA pixels. */
private const val SLIDER_MAX = 110

/** [OptionLine]'s subtitle text: 0.8 of the row's - [m] already holds a game font's larger size, so not scaled again (it
 * came out as large as the label in Yellow, and was cut off). */
@Composable
fun subtitleMetrics(m: GbaTextMetrics): GbaTextMetrics =
    // [DenseText] took the main text down to 1x: the subtitles stay there too (0.8 of it was two screen pixels a font pixel).
    // [m] already carries FONT SIZE's factor, which rememberGbaTextMetrics would add again: taken back out here.
    (com.pokedaisy.app.companion.ui.theme.AppFonts.currentSize.factor).let { f ->
        rememberGbaTextMetrics(if (LocalDenseText.current) maxOf(1f, 0.8f * m.fontPixel / m.px) / f else 0.8f * m.fontPixel / m.px / f, gameScaled = false)
    }

/**
 * A small tag on a row (NEW on a just-shipped feature, BETA, the library's NOT SUPPORTED): white on [fill] (the value red by
 * default), drawn like the games' own type tags ([GameTagBox]: notched corners, the #424242 shadow) at the row's GBA pixel.
 */
@Composable
fun OptionBadge(
    text: String, m: GbaTextMetrics, modifier: Modifier = Modifier, fill: Color = OptionColors.value,
    shadow: Color = if (OptionColors.gen1) Color.Transparent else TAG_SHADOW,
) { androidx.compose.runtime.CompositionLocalProvider(LocalKeepCaps provides true) {
    GameTagBox(tr(text), fill, m.px, modifier, OptionColors.badgeText, shadow = shadow)
}}

/**
 * [OptionLine] rows that share out the available height (big touch targets)
 * between [minRow] and [maxRow] - past the floor the rows scroll instead.
 * [rows]: label, value (null = command row), onClick. [selected]: the row
 * index drawn as the white cursor, if any.
 */
@Composable
fun OptionRows(
    rows: List<Triple<String, String?, () -> Unit>>,
    m: GbaTextMetrics,
    modifier: Modifier = Modifier,
    selected: Int = -1,
    minRow: Dp = m.rowHeight * 1.2f,
    maxRow: Dp = m.lineHeight * 2.4f,
    labelWeight: Float = 0.58f,
    /** Dashed lines between the rows, like the bag list. */
    dividers: Boolean = true,
    /** An [OptionBadge] after row i's value. */
    valueBadge: (Int) -> String? = { null },
    /** False greys row i out ([OptionLine]'s enabled). */
    enabled: (Int) -> Boolean = { true },
    /** An [OptionBadge] after row i's label (NEW). */
    labelBadge: (Int) -> String? = { null },
    /** Row i took the D-pad's focus (the cursor follows it). */
    onFocused: ((Int) -> Unit)? = null,
) {
    BoxWithConstraints(modifier) {
        val rowHeight = if (rows.isEmpty() || maxHeight == Dp.Infinity) minRow
        else (maxHeight / rows.size).coerceIn(minRow, maxRow.coerceAtLeast(minRow))
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            rows.forEachIndexed { i, (label, value, onClick) ->
                OptionLine(
                    label, value, selected = i == selected, m, modifier = Modifier.focusStart(i == selected),
                    height = rowHeight, labelWeight = labelWeight,
                    divider = dividers && i < rows.lastIndex, valueBadge = valueBadge(i), enabled = enabled(i), labelBadge = labelBadge(i),
                    stripe = i % 2 == 1,
                    onFocus = onFocused?.let { f -> { f(i) } }, onClick = onClick,
                )
            }
        }
    }
}

/**
 * A free-standing button in the title window's look (white, grey frame) -
 * for actions that aren't a row of a list (Save/Load, Undo, header icons).
 * [emphasis] draws the label in the value red; [enabled] false greys it out.
 */
@Composable
fun OptionButton(
    label: String?,
    m: GbaTextMetrics,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    emphasis: Boolean = false,
    enabled: Boolean = true,
    contentDescription: String? = label,
    /** A [PixelIcons] bitmap before the label, drawn in the text's own pixels and shadow. */
    pixelIcon: List<String>? = null,
    /** [pixelIcon]'s colour, when it isn't the label's (a gold favorite star). */
    pixelIconColor: Color? = null,
    /** The label's colour and shadow, when they're neither grey nor [emphasis]'s red (a field move's blue). */
    labelColors: Pair<Color, Color>? = null,
    /** The frame's layers, when it isn't the title window's ([OptionColors.fieldMoveLayers]). */
    frameLayers: List<Pair<Color, Int>>? = null,
    /** The room either side of the content, in GBA pixels: less for a row of icon buttons on a narrow screen. */
    sidePadding: Int = 8,
    /** The room over and under the content, in GBA pixels (a key's edge adds 2 under it): less in a short screen's header. */
    verticalPadding: Int = 4,
    /** In a pop-up, the D-pad starts here rather than on its first control. */
    focusStart: Boolean = false,
    /** RAINBOW may colour it; false keeps the usual look (STATES' buttons). */
    rainbow: Boolean = true,
    labelBadge: String? = null,
    /** GBA pixels the label sits higher than centred: "+1" / "-1", whose signs sit low, on a short button (SHINY HUNT's). */
    labelLift: Int = 0,
    /** Drawn as focused without the focus: a cursor the caller steers (a co-op prompt over the game, the game's buttons). */
    highlighted: Boolean = false,
    /** The physical button that presses it (L, R, X, Y), marked on it where there are buttons ([PadHints]). */
    padKey: String? = null,
) {
    val u = m.u
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.collectIsFocusedAsState().value || highlighted
    val stack = LocalOverlayStack.current
    val self = remember { FocusRequester() }
    if (enabled) LocalOverlayStart.current?.register(self, current = focusStart)
    // RAINBOW: each button in a colour of its own, the next one along from the button drawn before it; a button with
    // colours of its own (a field move's blue), greyed out or asked to stay plain keeps the usual look.
    val rainbowSlot = remember { OptionColors.nextRainbowSlot() }
    val colors = if (!rainbow || !enabled || labelColors != null || frameLayers != null) null else OptionColors.rainbow(rainbowSlot)
    // A game's skin's own buttons (HeartGold's orange, Black's charcoal plates), where it has them and nothing above asks
    // for another look.
    val skin = CompanionSkins.current.activeColors?.takeIf {
        colors == null && labelColors == null && frameLayers == null && it.buttonFill != null && CompanionSkins.gameHue == null
    }
    // Else a style's key (a face standing on an edge), unless the button has colours of its own.
    val key = if (colors != null || frameLayers != null || skin != null) null else OptionColors.buttonKey
    val fg = when {
        !enabled -> if (modernButtons) ModernButtons.off.third else skin?.buttonFill?.let { androidx.compose.ui.graphics.lerp(it, skin.buttonText ?: OptionColors.label, 0.55f) } ?: OptionColors.muted
        labelColors != null -> labelColors.first
        colors != null -> colors.text
        modernButtons -> if (emphasis) Color.White else ModernButtons.text
        emphasis -> OptionColors.value
        skin?.buttonText != null -> skin.buttonText
        key != null -> key.text
        else -> OptionColors.label
    }
    val shadow = when {
        modernButtons -> Color.Transparent
        !enabled -> OptionColors.mutedShadow
        labelColors != null -> labelColors.second
        colors != null -> colors.shadow
        emphasis -> OptionColors.valueShadow
        skin?.buttonShadow != null -> skin.buttonShadow
        key != null -> key.shadow
        else -> OptionColors.labelShadow
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .focusRequester(self)
            // The button's own corner: its box below is drawn at a 3u radius.
            .gbaFocusRing(focused, if (modernButtons) androidx.compose.foundation.shape.RoundedCornerShape(BUTTON_CORNER) else PixelRoundedShape(u * 3))
            .heightIn(min = if (verticalPadding < 4) m.lineHeight else m.rowHeight)
            .drawBehind {
                // RAINBOW's in its own colour, the main one solid, the rest (a field move's too, its blue in the words) light.
                if (modernButtons) {
                    modernButton(colors?.fill ?: ModernButtons.accent.takeIf { emphasis && labelColors == null }, enabled)
                    return@drawBehind
                }
                if (key != null) {
                    drawKey(key, u.toPx(), 3 * u.toPx(), face = if (focused) key.low else key.face)
                    return@drawBehind
                }
                drawLayeredBox(
                    (frameLayers ?: colors?.frame ?: skin?.buttonLayers ?: OptionColors.titleLayers).inPx(u.toPx()),
                    when {
                        colors != null -> if (focused) colors.focusFill else colors.fill
                        skin?.buttonFill != null -> if (focused) androidx.compose.ui.graphics.lerp(skin.buttonFill, Color.White, 0.25f) else skin.buttonFill
                        focused -> OptionColors.listFill
                        else -> OptionColors.titleFill
                    },
                    radius = 3 * u.toPx(),
                    twoTone = true,
                )
            }
            .soundClickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = { stack?.lastClicked = self; onClick() })
            // A pixel icon alone says what it is (TalkBack; the previews find it by it).
            .then(
                if (label == null && pixelIcon != null && contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else Modifier,
            )
            .padding(horizontal = u * sidePadding)
            .padding(top = u * verticalPadding, bottom = if (modernButtons) u * verticalPadding + ModernButtons.lift else u * (verticalPadding + if (key != null) 2 else 0)),
    ) {
        // Where the button is: R's on the right, the others' before the words.
        val mark = padKey?.takeIf { PadHints.shown }
        if (mark != null && !mark.startsWith("R")) PadMark(mark, fg, m, Modifier.padding(end = u * 4))
        if (icon != null) {
            Icon(icon, contentDescription, tint = fg, modifier = Modifier.size(m.lineHeight))
        }
        if (pixelIcon != null) {
            val cell = with(androidx.compose.ui.platform.LocalDensity.current) { m.fontPixel.toDp() }
            ShadowedPixelIcon(pixelIcon, pixelIconColor ?: fg, shadow, m, cell = cell)
        }
        if ((icon != null || pixelIcon != null) && label != null) Spacer(Modifier.width(u * 4))
        if (label != null) androidx.compose.runtime.CompositionLocalProvider(LocalButtonText provides modernButtons) {
            GbaText(tr(label), fg, shadow, if (modernButtons) m.forButton() else m, bold = gameBoldLabels(),
                modifier = if (labelLift != 0) Modifier.offset(y = -u * labelLift) else Modifier)
        }
        labelBadge?.let {
            OptionBadge(it, m, Modifier.padding(start = u * 4), fill = OptionColors.newBadge)
        }
        if (mark != null && mark.startsWith("R")) PadMark(mark, fg, m, Modifier.padding(start = u * 4))
    }
}

/**
 * One colour of RAINBOW's tab chips and buttons ([OptionColors.rainbow]): [fill] is the solid colour (a shade deeper,
 * [focusFill], under the D-pad's focus) with a white label ([text] / [shadow]) inside [frame], the title window's build in
 * that colour. The open tab keeps its colour and gets a white ring round the frame ([selectedFrame]).
 */
class RainbowColors(
    val frame: List<Pair<Color, Int>>,
    val selectedFrame: List<Pair<Color, Int>>,
    val fill: Color,
    val focusFill: Color,
    val text: Color,
    val shadow: Color,
) {
    companion object {
        fun of(c: Color, dark: Boolean): RainbowColors {
            val fill = if (dark) lerp(c, Color.Black, 0.2f) else c
            val frame = if (dark) listOf(Color(0xFF0B0D11) to 2, lerp(c, Color.White, 0.25f) to 1)
                else listOf(lerp(c, Color.Black, 0.45f) to 2, lerp(c, Color.White, 0.4f) to 1)
            return RainbowColors(
                frame = frame,
                selectedFrame = listOf(Color.White to 2) + frame,
                fill = fill,
                focusFill = lerp(fill, Color.Black, 0.18f),
                text = Color.White,
                shadow = lerp(c, Color.Black, 0.55f),
            )
        }
    }
}

/** Text drawn straight on a game backdrop (section headers): white, shadowed. */
@Composable
fun BackdropText(text: String, m: GbaTextMetrics, modifier: Modifier = Modifier) {
    GbaText(text, OptionColors.onBackdrop, OptionColors.onBackdropShadow, m, modifier = modifier)
}

/**
 * How far past its bounds a pop-up's black-out reaches: the iPhone library lays out inside the safe area, and the
 * dim stopped there, the status bar and home indicator strips left light round every window. Zero elsewhere.
 */
val LocalScrimBleed = androidx.compose.runtime.staticCompositionLocalOf { androidx.compose.foundation.layout.PaddingValues(0.dp) }

/** A full-size black-out of [color] drawn [LocalScrimBleed] past the element's bounds. */
@Composable
fun Modifier.bleedingScrim(color: Color, strength: () -> Float = { 1f }): Modifier {
    val bleed = LocalScrimBleed.current
    val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
    return drawBehind {
        val l = bleed.calculateLeftPadding(dir).toPx()
        val t = bleed.calculateTopPadding().toPx()
        val r = bleed.calculateRightPadding(dir).toPx()
        val b = bleed.calculateBottomPadding().toPx()
        drawRect(color, alpha = strength(), topLeft = androidx.compose.ui.geometry.Offset(-l, -t),
            size = androidx.compose.ui.geometry.Size(size.width + l + r, size.height + t + b))
    }
}

/** How far a menu that just opened has come in, 0 to 1 (the user's ask, 2026-12-20): quick, and slowing to a stop. All there at once
 * with LIGHT COMPANION. */
@Composable
fun rememberMenuIn(delayMs: Int = 0): androidx.compose.runtime.State<Float> {
    val still = com.pokedaisy.app.companion.ReduceMotion.still || androidx.compose.ui.platform.LocalInspectionMode.current
    val p = remember { androidx.compose.animation.core.Animatable(if (still) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        p.animateTo(1f, androidx.compose.animation.core.tween(200, delayMs, androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)))
    }
    return p.asState()
}

/** A menu coming in by [progress]: it fades in and rises a little; MODERN's grows the last few percent too (RETRO's pixels keep
 * their size). */
@Composable
fun Modifier.menuIn(progress: androidx.compose.runtime.State<Float>, shadows: Boolean = true): Modifier {
    val grow = modernView
    return graphicsLayer {
        val p = progress.value
        if (p >= 1f) return@graphicsLayer
        // Faded piece by piece, not as one picture: that would cut the windows' shadows off at their edges.
        if (shadows) compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
        alpha = (p * 1.6f).coerceAtMost(1f)
        translationY = ((1f - p) * 10.dp.toPx()).toInt().toFloat()
        if (grow) { scaleX = 0.965f + 0.035f * p; scaleY = scaleX }
    }
}

/** A menu's row coming in, [delayMs] after the menu opened. */
@Composable
fun Modifier.menuIn(delayMs: Int): Modifier = menuIn(rememberMenuIn(delayMs), shadows = false)

/**
 * Black-out overlay for pickers/confirmations. An in-composition overlay, not
 * a Compose `Dialog` - those open a new window, which throws inside the
 * Screen-2 Presentation.
 */
@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class) // exit / focusGroup, on older Compose
fun OptionOverlay(onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    CompanionBackHandler(onBack = onDismiss)
    val noRipple = remember { MutableInteractionSource() }
    val shown = rememberMenuIn()
    // With an [OverlayStack] (a top-screen activity's D-pad): the focus moves in, stays in, and goes back to what
    // opened it when this closes; B / BACK closes the newest.
    val stack = LocalOverlayStack.current
    // Where the focus starts: the current choice if there is one, else the first control (they register as they compose).
    val start = remember { OverlayStart() }
    // The companion's window: the D-pad starts here, not behind, when nothing has the focus (it was opened by a tap).
    val starts = LocalFocusStarts.current
    if (stack != null && starts != null) {
        androidx.compose.runtime.DisposableEffect(start) {
            val entry: () -> FocusRequester? = { start.preferred ?: start.first }
            starts.entries += entry
            onDispose { starts.entries -= entry }
        }
    }
    val dismiss by androidx.compose.runtime.rememberUpdatedState(onDismiss)
    val entry = if (stack != null) remember { OverlayStack.Entry({ dismiss() }, stack.lastClicked) } else null
    if (stack != null && entry != null) {
        val e = entry
        androidx.compose.runtime.DisposableEffect(e) {
            stack.entries += e
            onDispose {
                stack.entries -= e
                e.returnTo?.let { runCatching { it.requestFocus() } }
            }
        }
        val inputModes = androidx.compose.ui.platform.LocalInputModeManager.current
        androidx.compose.runtime.LaunchedEffect(e) {
            androidx.compose.runtime.withFrameNanos { }
            (start.preferred ?: start.first)?.let { first ->
                // Opened by a tap: a focus request in touch mode does nothing, so the next D-pad press lands here instead
                // (the host takes [FocusJump] out of touch mode) - it used to move nothing (the library's + and SORT BY).
                if (inputModes.inputMode == androidx.compose.ui.input.InputMode.Touch) FocusJump.target = first
                else { FocusJump.target = null; runCatching { first.requestFocus() } }
            }
        }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .bleedingScrim(Color(0xE6000000)) { shown.value }
            // The scrim and the window's tap-swallower aren't stops for the D-pad.
            .focusProperties { canFocus = false }
            .soundClickable(interactionSource = noRipple, indication = null, onClick = onDismiss)
            // Clear of Android's own bar along the bottom, which the page runs under.
            .padding(bottom = LocalEdgeInsets.current.calculateBottomPadding())
            .padding(16.dp),
    ) {
        Box(
            modifier
                .menuIn(shown)
                // The focus stays in while this is the newest pop-up; one opened from it (a pick-list over RANDOMIZE's
                // wizard) can take it.
                .focusProperties { exit = { if (stack == null || stack.entries.lastOrNull() === entry) FocusRequester.Cancel else FocusRequester.Default } }
                .focusGroup()
                .focusProperties { canFocus = false }
                .clickable(interactionSource = noRipple, indication = null, onClick = {}),
        ) {
            androidx.compose.runtime.CompositionLocalProvider(LocalOverlayStart provides start.takeIf { stack != null }) { content() }
        }
    }
}

/**
 * A pop-up's content whose D-pad focus starts afresh whenever [key] changes - a wizard's page or step in one [OptionOverlay]
 * (RANDOMIZE): the page's current choice if it has one, else its first control, a frame after it composes. The overlay
 * itself only places the focus once, when it opens, so a new page's rows had none and the D-pad did nothing.
 */
@Composable
fun OverlayPage(key: Any?, content: @Composable () -> Unit) {
    val stack = LocalOverlayStack.current
    val start = remember(key) { OverlayStart() }
    if (stack != null) {
        androidx.compose.runtime.LaunchedEffect(start) {
            androidx.compose.runtime.withFrameNanos { }
            (start.preferred ?: start.first)?.let { runCatching { it.requestFocus() } }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalOverlayStart provides start.takeIf { stack != null }) { content() }
}

/** A pop-up's first control and its current choice, as they compose: where its focus starts. */
class OverlayStart {
    internal var first: FocusRequester? = null
    internal var preferred: FocusRequester? = null

    internal fun register(requester: FocusRequester, current: Boolean) {
        if (first == null) first = requester
        if (current && preferred == null) preferred = requester
    }
}

internal val LocalOverlayStart = androidx.compose.runtime.staticCompositionLocalOf<OverlayStart?> { null }

/**
 * The pop-ups ([OptionOverlay]) open over one top-screen activity, newest last, for its D-pad: B / BACK closes the newest
 * ([dismissTop], from the activity's key handling) and the focus goes back to the row / button that opened it - the last
 * [OptionLine] / [OptionButton] pressed when it opened. Provided as [LocalOverlayStack]; the companion has CompanionBack.
 */
class OverlayStack {
    internal class Entry(val dismiss: () -> Unit, val returnTo: FocusRequester?)
    internal val entries = mutableListOf<Entry>()
    internal var lastClicked: FocusRequester? = null

    /** Whether any pop-up is open. */
    val isOpen: Boolean get() = entries.isNotEmpty()

    /** Closes the newest pop-up; false = none open. */
    fun dismissTop(): Boolean {
        val e = entries.lastOrNull() ?: return false
        e.dismiss()
        return true
    }
}

val LocalOverlayStack = androidx.compose.runtime.staticCompositionLocalOf<OverlayStack?> { null }

/**
 * A pick-one list over the screen: tapping a setting's row opens this instead
 * of stepping through every value. The current choice is the white row and
 * carries a red ◀ marker; tapping any row picks it and closes.
 */
@Composable
fun <T> OptionSelector(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    m: GbaTextMetrics,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
    /** An [OptionBadge] after an option's label. */
    badge: (T) -> String? = { null },
    /** A few words above the options in the subtitles' grey (SHINY ODDS' disclaimer), or null. */
    note: String? = null,
    /** False greys an option out (TRADE's games that can't trade with the first one); it can't be picked. */
    enabled: (T) -> Boolean = { true },
    /** A grey line under an option's label (why it's greyed out), or null. */
    subtitle: (T) -> String? = { null },
    /** An option's label in its own font (FONT TYPE), else the app's. */
    labelFont: (T) -> com.pokedaisy.app.companion.ui.theme.FontChoice? = { null },
    /** A small picture before an option's label (THEME's colours), a line high. */
    labelIcon: (T) -> (@Composable () -> Unit)? = { null },
    /** A cursor the caller steers (the game's buttons over the game, no Compose focus): the white row, [options]' size = CANCEL. */
    cursor: Int? = null,
) {
    androidx.compose.runtime.LaunchedEffect(title) { com.pokedaisy.app.diag.Trail.note { "list: $title" } }
    // The options a step smaller than the title, in rows at least a little taller than a line needs, the window at least
    // this wide (the user's call: the pick-lists read big and cramped).
    val smallOm = rememberGbaTextMetrics(1f)
    OptionOverlay(onDismiss, Modifier.widthIn(min = 360.dp, max = 480.dp)) {
        BoxWithConstraints {
            // Fit every option + CANCEL on screen when there's room (title
            // window, gap and list frame take ~40u, a note about two lines), else scroll.
            val u = m.u
            val noteRoom = if (note != null) subtitleMetrics(m).lineHeight * 2 + u * 8 else 0.dp
            val room = if (maxHeight == Dp.Infinity) m.rowHeight * 20 else maxHeight - u * 40 - m.lineHeight - noteRoom
            val rowHeight = (room / (options.size + 1)).coerceIn(m.rowHeight * 1.12f, m.rowHeight * 1.35f)
            // A full list (rows at their least, so it scrolls) reads in the title's size: a step down was too small there.
            val full = room / (options.size + 1) <= m.rowHeight * 1.12f
            val om = if (full) m else smallOm
            // The D-pad's row (index, options.size = CANCEL): while it's on another one, the current choice keeps
            // its marker but not the white, so one row is lit.
            var focusedRow by remember { mutableStateOf(-1) }
            Column {
                OptionTitleWindow(title, m, onBack = onDismiss)
                Spacer(Modifier.height(u * 4))
                OptionListWindow(m, Modifier.fillMaxWidth()) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        note?.let {
                            GbaText(
                                tr(it), OptionColors.muted, OptionColors.mutedShadow, subtitleMetrics(m), maxLines = Int.MAX_VALUE,
                                modifier = Modifier.padding(horizontal = u * 8, vertical = u * 4),
                            )
                        }
                        options.forEachIndexed { i, opt ->
                            val on = opt == selected
                            OptionLine(
                                label(opt), null,
                                selected = if (cursor != null) cursor == i else on && (focusedRow < 0 || focusedRow == i), om, marker = on,
                                height = if (subtitle(opt) != null) rowHeight + subtitleMetrics(om).lineHeight else rowHeight,
                                labelWeight = 0.85f, divider = true, labelBadge = badge(opt), stripe = i % 2 == 1,
                                enabled = enabled(opt), subtitle = subtitle(opt), labelFont = labelFont(opt),
                                labelIcon = labelIcon(opt),
                                onFocus = { focusedRow = i },
                            ) { onPick(opt) }
                        }
                        OptionLine(
                            tk("CANCEL"), null, selected = cursor == options.size, om, height = rowHeight,
                            onFocus = { focusedRow = options.size }, onClick = onDismiss,
                        )
                    }
                }
            }
        }
    }
}

/** OPTION-styled yes/no: title window + message + [confirmLabel] / CANCEL rows. */
@Composable
fun OptionConfirm(
    title: String,
    message: String,
    confirmLabel: String,
    m: GbaTextMetrics,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    /** Null: [confirmLabel] alone, for a notice there's nothing to cancel on. */
    cancelLabel: String? = tk("CANCEL"),
    /** What the cancel button does when it is not the same as dismissing (BACK or a tap outside). */
    onCancel: () -> Unit = onDismiss,
    /** A cursor the caller steers (the game's buttons over the game): true = on [confirmLabel], false = on the cancel button. */
    cursorConfirm: Boolean? = null,
    /** Drawn at the title's right end (a countdown). */
    trailing: String? = null,
) {
    androidx.compose.runtime.LaunchedEffect(title) { com.pokedaisy.app.diag.Trail.note { "question: $title" } }
    OptionOverlay(onDismiss, Modifier.widthIn(max = 480.dp)) {
        Column {
            OptionTitleWindow(title, m, trailing = trailing)
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column {
                    // A long message on a small screen scrolls; the buttons stay below it, on screen.
                    GbaText(
                        message, OptionColors.label, OptionColors.labelShadow, m, maxLines = Int.MAX_VALUE,
                        modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                            .padding(horizontal = m.u * 8, vertical = m.u * 4),
                    )
                    // Side by side, each a framed button.
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(m.u * 4),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = m.u * 4, vertical = m.u * 4),
                    ) {
                        cancelLabel?.let {
                            OptionButton(it, m, onClick = onCancel, modifier = Modifier.weight(1f).height(m.rowHeight * 1.4f), highlighted = cursorConfirm == false)
                        }
                        OptionButton(
                            confirmLabel, m, onClick = onConfirm, emphasis = true, modifier = Modifier.weight(1f).height(m.rowHeight * 1.4f),
                            highlighted = cursorConfirm == true,
                        )
                    }
                }
            }
        }
    }
}

/** HIGH CONTRAST's page: plain paper, in place of every backdrop. True = drawn. */
@Composable
internal fun PlainBackdrop(modifier: Modifier = Modifier.fillMaxSize()): Boolean {
    if (!OptionColors.contrast) return false
    val paper = OptionColors.titleFill
    Canvas(modifier) { drawRect(paper) }
    return true
}

/** A game's party-menu background, pixel-scaled to fill (see [rememberGameBackground]). */
@Composable
fun GameBackdrop(game: GameKind, modifier: Modifier = Modifier.fillMaxSize()) {
    if (PlainBackdrop(modifier)) return
    // MY LOOK > COMPANION BACKGROUND: the player's picture, whatever the game.
    if (com.pokedaisy.app.companion.ui.theme.LookBackdrop(companion = true, modifier, OptionColors.backdropScrim)) return
    // VIEW MODERN: its own page, but a 3DS game keeps its own (its smooth skin is the game's).
    val own3ds = game.isN3ds && CompanionSkins.n3dsOwnLook
    if (modernView && !own3ds && !com.pokedaisy.app.companion.data.battleRevolution) { ModernBackdrop(modifier); return }
    // Dark mode: the game's art at night, under a blue-black scrim (Gen 1's white nearly all the way).
    val scrim = OptionColors.backdropScrim.let { if (it > 0f && game.isGameBoyGame) 0.9f else it }
    // THEME: the art multiplied by the theme's wash first (its darks stay, its lights take the colour).
    val wash = AppColors.theme.gameWash
    @Suppress("NAME_SHADOWING")
    val modifier = if (scrim > 0f || wash != null) modifier.drawWithContent {
        drawContent()
        wash?.let { drawRect(it, blendMode = androidx.compose.ui.graphics.BlendMode.Multiply) }
        if (scrim > 0f) drawRect(NIGHT.copy(alpha = scrim))
    } else modifier
    // Battle Revolution: its menus' blue with the two rings, behind every tab.
    if (com.pokedaisy.app.companion.data.battleRevolution) {
        Box(modifier) { PbrBackdrop() }
        return
    }
    // Pokemon X: its party screen's striped green, drawn smooth (XyBackdrop).
    if (own3ds) {
        Box(modifier) { XyBackdrop(tint = XyTint.forGame(game)) }
        return
    }
    // HeartGold / SoulSilver: their party screen's flat teal, no stripes.
    if (game.isHgss) {
        Canvas(modifier) { drawRect(HGSS_BACKDROP) }
        return
    }
    // Black's and Platinum's party screens: their own patterns (the scrim already on [modifier]).
    dsPartyPattern(game)?.let { DsBackdrop(it, modifier, scrim = 0f); return }
    val bg = rememberGameBackground(game) ?: return
    if (bg.tiled) {
        // Whole-number scale of a 240px-wide GBA screen - on the
        // Thor the same scale the party slots land on, so the grid
        // matches their pixels like it does in the game.
        Canvas(modifier = modifier) {
            val k = max(1, (size.width / 240f).toInt())
            val step = bg.image.width * k
            for (y in 0 until size.height.toInt() step step) {
                for (x in 0 until size.width.toInt() step step) {
                    drawImage(
                        bg.image, dstOffset = IntOffset(x, y), dstSize = IntSize(step, bg.image.height * k),
                        filterQuality = FilterQuality.None,
                    )
                }
            }
        }
    } else {
        Image(
            bitmap = bg.image,
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.None,
        )
    }
}

/** HeartGold / SoulSilver's party screen background (headless capture). */
private val HGSS_BACKDROP = Color(0xFF8ADBDB)

/**
 * The top-screen (Library / Settings, setup) backdrop: the website's ([DaisyBackdrop]) in the theme's colours. In a
 * game before it's known (the companion's first moments) FireRed's party-menu stripes instead - the 1-GBA-pixel
 * teal lines the companion's tabs sit on, drawn natively so they fill any aspect ratio - under the theme's wash like
 * a game's own backdrop.
 */
@Composable
fun AppBackdrop(
    /** The theme's floating logos or pictures (the Library). */
    logos: Boolean = false,
) {
    AppBackdropPage(logos)
}

@Composable
private fun AppBackdropPage(logos: Boolean) {
    if (PlainBackdrop()) return
    // MY LOOK's pictures: the app's behind the top screen's pages, the companion's while a game's backdrop isn't known yet.
    if (com.pokedaisy.app.companion.ui.theme.LookBackdrop(companion = OptionColors.inGame, scrim = OptionColors.backdropScrim)) return
    // VIEW MODERN: its own page everywhere.
    if (modernView) { ModernBackdrop(); return }
    if (!OptionColors.inGame) {
        DaisyBackdrop(logos)
        return
    }
    val m = rememberGbaTextMetrics()
    val wash = AppColors.theme.gameWash
    fun washed(c: Color) = wash?.let { Color(c.red * it.red, c.green * it.green, c.blue * it.blue) } ?: c
    val light = washed(Color(0xFF4AADA5))
    val lightDark = washed(Color(0xFF398C8C))
    // Dark mode: the stripes at night (the game backdrops' scrim, worked out once).
    val scrim = OptionColors.backdropScrim
    val a = if (scrim > 0f) lerp(light, NIGHT, scrim) else light
    val b = if (scrim > 0f) lerp(lightDark, NIGHT, scrim) else lightDark
    Canvas(Modifier.fillMaxSize()) {
        val stripe = m.px.toFloat()
        drawRect(b)
        var y = 0f
        while (y < size.height) {
            drawRect(a, Offset(0f, y), Size(size.width, stripe))
            y += 2 * stripe
        }
    }
}

/**
 * The theme's backdrop behind the companion's own screens (HOME, SETTINGS, DEX, GUIDE...): MY LOOK's companion picture,
 * else VIEW MODERN's page, else the website's ([DaisyBackdrop]) in the THEME's colours, as on the top screen.
 */
@Composable
fun ThemeBackdrop() {
    if (PlainBackdrop()) return
    if (com.pokedaisy.app.companion.ui.theme.LookBackdrop(companion = true, scrim = OptionColors.backdropScrim)) return
    if (modernView) { ModernBackdrop(); return }
    DaisyBackdrop(false)
}

/** A text input in the title window's look (white, grey frame), pixel font: one line, or
 * [minLines] and more. [password] hides what's typed and keeps the keyboard from learning
 * it, with an eye at the end to show / hide it; [code] asks for capitals with no suggestions
 * (cheat codes); [number] for digits.
 *
 * The D-pad stops on it like on a button and only rings it: A (or a tap) starts typing. A text field brings the
 * keyboard up as soon as it's focused, so a field the D-pad passed through opened the keyboard on the way down a page
 * (a Thor player's report, 2026-11-18: SETTINGS' search box). [typeAtOnce]: typing from the start (a window opened to
 * type in, LibrarySearchDialog). */
@Composable
fun OptionTextField(
    value: String,
    onValueChange: (String) -> Unit,
    m: GbaTextMetrics,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    password: Boolean = false,
    minLines: Int = 1,
    code: Boolean = false,
    number: Boolean = false,
    /** A [PixelIcons] bitmap before the text, in the placeholder's grey (a search box's magnifier). */
    leadingIcon: List<String>? = null,
    typeAtOnce: Boolean = false,
) {
    val u = m.u
    var shown by remember { androidx.compose.runtime.mutableStateOf(false) }
    // D-pad focus (the library's and Settings' search box) shows like every other control's: the focus ring.
    var focused by remember { androidx.compose.runtime.mutableStateOf(false) }
    // The D-pad's stop is the box around the field; the field itself takes the focus (and the keyboard) only while
    // [editing], from A on the box or a finger on it.
    var boxFocused by remember { androidx.compose.runtime.mutableStateOf(false) }
    val editing = remember { androidx.compose.runtime.mutableStateOf(typeAtOnce) }
    val fieldFocus = remember { FocusRequester() }
    var swallowUp by remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.input.key.Key?>(null) }
    if (typeAtOnce) androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { fieldFocus.requestFocus() } }
    val textFocus = LocalTextInputFocus.current
    val fieldOwner = remember { Any() }
    androidx.compose.runtime.DisposableEffect(textFocus, fieldOwner) {
        onDispose { textFocus?.set(fieldOwner, false) }
    }
    val hidden = password && !shown
    Box(
        modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { e ->
                val key = e.key
                if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyUp && key == swallowUp) {
                    swallowUp = null
                    return@onPreviewKeyEvent true
                }
                if (editing.value || e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (key != androidx.compose.ui.input.key.Key.Enter && key != androidx.compose.ui.input.key.Key.NumPadEnter &&
                    key != androidx.compose.ui.input.key.Key.DirectionCenter && key != androidx.compose.ui.input.key.Key.ButtonA
                ) return@onPreviewKeyEvent false
                editing.value = true
                swallowUp = key
                runCatching { fieldFocus.requestFocus() }
                true
            }
            .onFocusChanged {
                boxFocused = it.isFocused
                // Back on the box (the D-pad, or the field let go): A starts typing again.
                if (it.isFocused) editing.value = false
            }
            .focusable()
            .pointerInput(Unit) {
                // A finger on it types at once: the field's own tap then takes the focus (read when it asks).
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    editing.value = true
                }
            },
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = minLines == 1,
            minLines = minLines,
            visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = when {
                password -> KeyboardOptions(autoCorrect = false, keyboardType = KeyboardType.Password)
                number -> KeyboardOptions(autoCorrect = false, keyboardType = KeyboardType.Number)
                code -> KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrect = false, keyboardType = KeyboardType.Ascii)
                else -> KeyboardOptions.Default
            },
            textStyle = gbaTextStyle(pixelFontFamily(), m).copy(color = OptionColors.label),
            cursorBrush = SolidColor(OptionColors.value),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(fieldFocus)
                .focusProperties { canFocus = editing.value }
                .onFocusChanged {
                    // Let go (the D-pad on to the next row, BACK): the next stop on it rings it again.
                    if (focused && !it.isFocused) editing.value = false
                    focused = it.isFocused
                    textFocus?.set(fieldOwner, it.isFocused)
                }
                .gbaFocusRing(focused || boxFocused, PixelRoundedShape(u * 2))
                .drawBehind { drawLayeredBox(OptionColors.titleLayers.inPx(u.toPx()), OptionColors.titleFill, radius = 2 * u.toPx()) }
                .padding(horizontal = u * 6, vertical = u * 5),
            decorationBox = { inner ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    leadingIcon?.let {
                        PixelIcon(it, OptionColors.muted, Modifier.size(m.lineHeight))
                        Spacer(Modifier.width(u * 4))
                    }
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder != null) GbaText(placeholder, OptionColors.muted, OptionColors.mutedShadow, m)
                        inner()
                    }
                    if (password) {
                        // SHOW / HIDE what's typed: an eye, struck through while it shows.
                        val noRipple = remember { MutableInteractionSource() }
                        Box(
                            Modifier
                                .padding(start = u * 4)
                                .clickable(interactionSource = noRipple, indication = null, onClick = { shown = !shown })
                                .semantics { contentDescription = if (shown) tr("Hide password") else tr("Show password") },
                        ) {
                            PixelIcon(if (shown) PixelIcons.eyeClosed else PixelIcons.eyeOpen, OptionColors.label, Modifier.size(m.lineHeight))
                        }
                    }
                }
            },
        )
    }
}

/** Dark mode's night: what the backdrops are dimmed towards ([OptionColors.backdropScrim]). */
val NIGHT = Color(0xFF0A0D14)
