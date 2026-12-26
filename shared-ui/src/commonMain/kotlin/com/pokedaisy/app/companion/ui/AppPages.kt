package com.pokedaisy.app.companion.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.material.icons.Icons
import com.pokedaisy.app.companion.Discord
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.GbaControls
import com.pokedaisy.app.companion.KeyCapture
import com.pokedaisy.app.companion.i18n.L10n
import com.pokedaisy.app.companion.i18n.LANGUAGE_AUTO
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.DarkMode
import com.pokedaisy.app.companion.ui.theme.DarkModeSetting

data class SetupRomsModel(
    val romsFolders: List<String>, val found: List<String>?, val scanning: Boolean = false,
    val checked: Int = 0, val toCheck: Int = 0, val hasAccess: Boolean = true, val linked: Boolean = true,
)
data class SetupSaveFolder(val path: String, val saves: Int)
data class SetupSavesModel(
    val savesDir: String?, val suggestions: List<SetupSaveFolder> = emptyList(), val hasAccess: Boolean = true,
)

/**
 * Setup's text, a size over the library's: the first screens a player reads, a handheld at arm's length (the user's call on the
 * Retroid Pocket 6, 2026-12-20). The headings and buttons, then the paragraphs. A short screen has room for the usual sizes only.
 */
@Composable
fun rememberSetupMetrics(): Pair<GbaTextMetrics, GbaTextMetrics> {
    val short = LocalShortScreen.current
    return rememberGbaTextMetrics(if (short) 1.25f else 1.5f) to rememberGbaTextMetrics(if (short) 1f else 1.25f)
}

/** Setup's page: the backdrop to the screen's edges ([LocalEdgeInsets]), [content] inside them and a margin - half as wide on a
 * handheld or a phone, where the room goes to the text (the user's call, 2026-12-20). */
@Composable
private fun SetupPageRoom(content: @Composable BoxScope.(margin: androidx.compose.ui.unit.Dp) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (!LocalSetupStage.current) AppBackdrop()
        val margin = if (minOf(maxWidth, maxHeight) < SMALL_SCREEN) 8.dp else 16.dp
        Box(Modifier.fillMaxSize().padding(LocalEdgeInsets.current).padding(margin)) { content(margin) }
    }
}

/** The short side under which a screen is a handheld's or a phone's, not a tablet's. */
private val SMALL_SCREEN = 600.dp

/**
 * Setup's screen: the backdrop stays still while its pages change over it, the [welcome] card ([SetupWelcome]) and the [steps]'
 * frame ([SetupFrame]). Both are drawn for a moment as one gives way to the other, so neither may act for the other's page.
 */
@Composable
fun SetupStage(onWelcome: Boolean, welcome: @Composable () -> Unit, steps: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        AppBackdrop()
        CompositionLocalProvider(LocalSetupStage provides true) {
            PageSlide(if (onWelcome) 0 else 1, Modifier.fillMaxSize()) { if (it == 0) welcome() else steps() }
        }
    }
}

/** A [SetupStage] already draws the backdrop. */
private val LocalSetupStage = compositionLocalOf { false }

/**
 * Pages that follow one another by number (the user's call, 2026-12-20): the next one comes in from the right as the last one leaves to the
 * left, the other way round going back - a short way and a fade, not a whole screen's slide. LIGHT COMPANION cuts.
 */
@Composable
fun PageSlide(page: Int, modifier: Modifier = Modifier, content: @Composable (Int) -> Unit) {
    val way = with(androidx.compose.ui.platform.LocalDensity.current) { 28.dp.roundToPx() }
    AnimatedContent(
        targetState = page, modifier = modifier, label = "pages",
        transitionSpec = {
            val from = if (targetState > initialState) way else -way
            val change = if (com.pokedaisy.app.companion.ReduceMotion.still) EnterTransition.None togetherWith ExitTransition.None
            // The old page is nearly gone before the new one is clear, so their words don't run together. It barely moves: further, the
            // window cut its first letters.
            else (fadeIn(tween(PAGE_IN_MS, PAGE_WAIT_MS)) + slideInHorizontally(tween(PAGE_WAIT_MS + PAGE_IN_MS)) { from }) togetherWith
                (fadeOut(tween(PAGE_OUT_MS)) + slideOutHorizontally(tween(PAGE_OUT_MS)) { -from / 4 })
            change.using(null)
        },
    ) { content(it) }
}

private const val PAGE_OUT_MS = 130
private const val PAGE_WAIT_MS = 70
private const val PAGE_IN_MS = 200

/** The setup frame: only the page in it moves from step to step ([content] is given the step to draw, [index] or the one leaving). Independent of file pickers, credentials and background services. */
@Composable
fun SetupFrame(
    index: Int, total: Int, canGoBack: Boolean, busy: Boolean, last: Boolean, skipping: Boolean,
    m: GbaTextMetrics, onBack: () -> Unit, onNext: () -> Unit, content: @Composable ColumnScope.(page: Int) -> Unit,
) = SetupPageRoom { margin ->
    Column(Modifier.fillMaxSize()) {
        // BACK is the button below: no arrow beside the flower.
        if (canGoBack) CompanionBackHandler(onBack = onBack)
        OptionTitleWindow(tr("WELCOME TO POKEDAISY"), m, trailing = "${index + 1} / $total", corner = SETUP_CORNER,
            leading = { AppLogo(Modifier.size(m.lineHeight * 1.2f)) })
        Spacer(Modifier.height(margin))
        // The text starts where the title window's contents do.
        val look = optionLook
        val inset = (TITLE_SIDE - if (modernView) CARD_SIDE else look.listLayers.sumOf { it.second } + 2 + look.windowPadSides).coerceAtLeast(4)
        SetupCard(m, Modifier.fillMaxWidth().weight(1f), CARD_SIDE) {
            PageSlide(index, Modifier.fillMaxSize().clipToBounds()) { page ->
                Column(Modifier.fillMaxSize().padding(horizontal = m.u * inset).fadingScroll(rememberScrollState()).padding(vertical = m.u * 2)) { content(page) }
            }
        }
        Spacer(Modifier.height(margin))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (canGoBack) OptionButton(tr("BACK"), m, enabled = !busy, modifier = Modifier.widthIn(min = 160.dp), padKey = "L", onClick = onBack)
            Spacer(Modifier.weight(1f))
            OptionButton(when { skipping -> tr("SKIP"); last -> tr("DONE"); else -> tr("NEXT|continue") }, m,
                emphasis = !skipping, enabled = !busy, modifier = Modifier.widthIn(min = 160.dp), padKey = "R".takeIf { !last }, onClick = onNext)
        }
    }
}

/**
 * Setup's first page: the flower, the app's name, what it does, and GET STARTED. [onImport] (null: not offered) is for someone
 * who had the app before: their settings file puts everything back at once.
 */
@Composable
fun SetupWelcome(
    m: GbaTextMetrics, small: GbaTextMetrics, onStart: () -> Unit, onImport: (() -> Unit)?,
    importing: Boolean = false, message: String? = null, onBack: (() -> Unit)? = null,
    /** Opens [SetupLanguages] (null: no language row). */
    onLanguage: (() -> Unit)? = null,
) = SetupPageRoom {
    val short = LocalShortScreen.current
    // The pixel font's lines are taller: less air round them, so the page fits a 1080p handheld.
    val gap = if (short || !modernView) 4 else 8
    val title = rememberGbaTextMetrics(if (short) 1.5f else 2f)
    SetupCard(m, Modifier.align(Alignment.Center).widthIn(max = 560.dp).fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = m.u * 8).fadingScroll(rememberScrollState()).padding(vertical = m.u * gap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (short) Row(verticalAlignment = Alignment.CenterVertically) {
                AppLogo(Modifier.size(36.dp))
                Spacer(Modifier.width(m.u * 4))
                CenteredText(tr("WELCOME TO POKEDAISY"), title)
            } else {
                AppLogo(Modifier.size(if (modernView) 76.dp else 56.dp))
                Spacer(Modifier.height(m.u * 4))
                CenteredText(tr("WELCOME TO POKEDAISY"), title)
            }
            Spacer(Modifier.height(m.u * 2))
            CenteredText(tr("Play your own games with a companion that shows your party, map and battles as you go."), small, Modifier.widthIn(max = 440.dp))
            Spacer(Modifier.height(m.u * gap))
            OptionButton(tr("GET STARTED"), m, emphasis = true, enabled = !importing, focusStart = true,
                modifier = Modifier.widthIn(min = WELCOME_BUTTON), onClick = onStart)
            if (onImport != null) {
                Spacer(Modifier.height(m.u * gap))
                CenteredText(tr("Had PokeDaisy before? Your settings file brings everything back."), small,
                    if (modernView) Modifier else Modifier.widthIn(max = 440.dp), muted = true)
                Spacer(Modifier.height(m.u * 2))
                OptionButton(if (importing) tr("IMPORTING…") else tr("IMPORT SETTINGS FILE"), small, enabled = !importing,
                    modifier = Modifier.widthIn(min = WELCOME_BUTTON), onClick = onImport)
            }
            Spacer(Modifier.height(m.u * gap))
            if (onLanguage != null) {
                // The globe and the language's own name say what it is in any language.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    GbaText(tr("LANGUAGE"), OptionColors.label, OptionColors.labelShadow, small)
                    OptionButton(L10n.language.nativeName, small, enabled = !importing, icon = LibraryIcons.Language, rainbow = false, onClick = onLanguage)
                }
                Spacer(Modifier.height(m.u * 4))
            }
            WelcomeDarkMode(small, enabled = !importing)
            message?.let {
                Spacer(Modifier.height(m.u * 4))
                GbaText(it, OptionColors.value, OptionColors.valueShadow, small, maxLines = Int.MAX_VALUE)
            }
        }
    }
    if (onBack != null) OptionButton(tr("BACK"), m, enabled = !importing, modifier = Modifier.align(Alignment.BottomStart), onClick = onBack)
}

private val WELCOME_BUTTON = 280.dp

/** The welcome's LANGUAGE pick-list: AUTO first (the device's language here, where the app has it), then each by its own name. [setting]
 * is [com.pokedaisy.app.Prefs.appLanguage]'s value. */
@Composable
fun SetupLanguages(setting: String, m: GbaTextMetrics, onPick: (String) -> Unit, onDismiss: () -> Unit) =
    OptionSelector(tr("LANGUAGE"), L10n.options.map { it.first }, setting,
        label = { if (it == LANGUAGE_AUTO) L10n.settingLabel(it) else L10n.options.first { o -> o.first == it }.second }, m, onPick, onDismiss,
        subtitle = { if (it == LANGUAGE_AUTO) tr("Your device's. In a game, the game's own") else null })

/** Setup's window: in MODERN a rounder card with the buttons' two borders, faint ([modernCard]), [pad] GBA pixels above and under. */
@Composable
private fun SetupCard(m: GbaTextMetrics, modifier: Modifier, pad: Int = 4, content: @Composable () -> Unit) {
    if (!modernView) OptionListWindow(m, modifier, content = content)
    else Box(modifier.drawBehind { modernCard(SETUP_CORNER) }.padding(horizontal = m.u * CARD_SIDE, vertical = m.u * pad)) { content() }
}

private val SETUP_CORNER = 16.dp
/** GBA pixels from a [SetupCard]'s side to what it holds. */
private const val CARD_SIDE = 2

/**
 * A page that scrolls, its last lines fading into the window where there's more that way (the user's call, 2026-12-20: a list cut at the
 * window's edge looked like all of it). What the D-pad reaches is brought clear of the fade. For a page straight on the window's
 * fill, in from its round corners (the sides' padding goes before this).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Modifier.fadingScroll(state: ScrollState): Modifier {
    val fade = with(androidx.compose.ui.platform.LocalDensity.current) { SCROLL_FADE.toPx() }
    val clear = remember(fade) {
        object : androidx.compose.foundation.relocation.BringIntoViewResponder {
            override fun calculateRectForParent(localRect: androidx.compose.ui.geometry.Rect) =
                localRect.copy(top = localRect.top - fade, bottom = localRect.bottom + fade)
            override suspend fun bringChildIntoView(localRect: () -> androidx.compose.ui.geometry.Rect?) {}
        }
    }
    return drawWithContent {
        drawContent()
        val fill = OptionColors.listFill
        fun edge(left: Int, top: Float, colors: List<Color>) {
            // It grows with what's left to scroll, so it never pops in.
            val k = (left / fade).coerceIn(0f, 1f)
            if (k > 0f) drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(colors, top, top + fade), Offset(0f, top), Size(size.width, fade), alpha = k)
        }
        edge(state.value, 0f, listOf(fill, fill.copy(alpha = 0f)))
        // Before the first layout there's no end yet.
        if (state.maxValue != Int.MAX_VALUE) edge(state.maxValue - state.value, size.height - fade, listOf(fill.copy(alpha = 0f), fill))
    }.verticalScroll(state).bringIntoViewResponder(clear)
}

private val SCROLL_FADE = 28.dp

/** DARK MODE on the first page: AUTO (the device's, the default), ON or OFF, worn at once. */
@Composable
private fun WelcomeDarkMode(m: GbaTextMetrics, enabled: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
        GbaText(tr("DARK MODE"), OptionColors.label, OptionColors.labelShadow, m)
        for (d in listOf(DarkModeSetting.AUTO, DarkModeSetting.ON, DarkModeSetting.OFF)) {
            OptionButton(tr(d.label), m, emphasis = DarkMode.setting == d, enabled = enabled, rainbow = false,
                onClick = { DarkMode.set(d) })
        }
    }
}

@Composable
private fun CenteredText(text: String, m: GbaTextMetrics, modifier: Modifier = Modifier, muted: Boolean = false) {
    GbaText(text, if (muted) OptionColors.muted else OptionColors.label, if (muted) OptionColors.mutedShadow else OptionColors.labelShadow,
        m, modifier, maxLines = Int.MAX_VALUE, align = androidx.compose.ui.text.style.TextAlign.Center)
}

@Composable
private fun Heading(text: String, m: GbaTextMetrics) {
    GbaText(text, OptionColors.label, OptionColors.labelShadow, m, Modifier.padding(top = m.u * 2, bottom = m.u * 2))
}

@Composable
private fun Para(text: String, small: GbaTextMetrics, muted: Boolean = false) {
    GbaText(
        text,
        if (muted) OptionColors.muted else OptionColors.label,
        if (muted) OptionColors.mutedShadow else OptionColors.labelShadow,
        small, maxLines = Int.MAX_VALUE, modifier = Modifier.padding(bottom = small.u * 4),
    )
}

@Composable
fun SetupRomsPage(s: SetupRomsModel, m: GbaTextMetrics, small: GbaTextMetrics, onChoose: () -> Unit, onRemove: ((String) -> Unit)? = null) {
    Heading(tr(if (s.linked) "YOUR ROMS FOLDERS" else "ADD GAMES"), m)
    Para(
        if (s.linked) tr("Pick the folders you keep your games in. PokeDaisy adds every game from them that the second screen supports, plays them right where they are (nothing is copied), and looks for new ones each time you open the app.")
        else tr("Add your own GBA, DS or Game Boy ROMs from Files. Copies are kept in PokeDaisy's folder."),
        small,
    )
    if (s.linked) Para(
        tr("You can add several. Picking just the folders with your games (gba, gbc, nds) is quicker to look through than one big folder of everything."),
        small, muted = true,
    )
    if (!s.hasAccess) {
        Para(
            tr("Android asks you to allow All files access first, so PokeDaisy can open games and saves outside its own folder. Turn it on and come back here."),
            small, muted = true,
        )
    }
    s.romsFolders.forEach { folder ->
        Row(Modifier.fillMaxWidth().padding(bottom = m.u * 3), verticalAlignment = Alignment.CenterVertically) {
            GbaText(setupPath(folder), OptionColors.label, OptionColors.labelShadow, small, Modifier.weight(1f), maxLines = 2)
            if (onRemove != null) {
                Spacer(Modifier.width(m.u * 4))
                OptionButton(tr("REMOVE"), small, enabled = !s.scanning, onClick = { onRemove(folder) })
            }
        }
    }
    OptionButton(if (!s.linked) tr("ADD GAMES") else if (s.romsFolders.isEmpty()) tr("CHOOSE FOLDER") else tr("ADD FOLDER"), m, emphasis = s.romsFolders.isEmpty(), enabled = !s.scanning, onClick = onChoose)
    Spacer(Modifier.height(m.u * 4))
    if (s.romsFolders.isNotEmpty()) {
        RomsFound(s, m, small)
        Spacer(Modifier.height(m.u * 4))
    }
    Para(
        if (s.linked) tr("This is optional: skip it and add games one at a time with + in the library. You can add folders later with + or in SETTINGS > FOLDERS.")
        else tr("You can add more games later with + in the library."),
        small, muted = true,
    )
}

/**
 * MAKE IT EASIER (Setup's first step): four switches, all off, each at work the moment it's tapped. [readToMe]: READ ALOUD, null on
 * a host without a voice. [wantsContrast]: the device has high contrast text on, so a line points at ours.
 */
@Composable
fun SetupAccessPage(m: GbaTextMetrics, small: GbaTextMetrics, readToMe: Boolean?, onReadToMe: (Boolean) -> Unit, wantsContrast: Boolean = false) {
    Heading(tr("MAKE IT EASIER (OPTIONAL)"), m)
    Para(tr("Turn on what helps you. You can change it any time in SETTINGS > ACCESSIBILITY."), small)
    // A wide screen is a low one: a size down there, so all four are in sight without scrolling.
    val low = LocalShortScreen.current
    BoxWithConstraints {
        val rows = if (low || maxWidth >= 560.dp) small else m
        Column {
            @Composable fun Switch(label: String, on: Boolean, says: String, set: (Boolean) -> Unit) =
                OptionLine(tr(label), tr(if (on) "ON" else "OFF"), selected = false, rows, subtitle = tr(says), divider = true) { set(!on) }
            if (readToMe != null) Switch(tk("READ TO ME"), readToMe, "A voice reads what people in the game say", onReadToMe)
            val fonts = com.pokedaisy.app.companion.ui.theme.AppFonts
            Switch(tk("BIGGER TEXT"), fonts.currentSize.factor > 1f, "The app's text, not the game's") {
                fonts.changeSize(if (it) com.pokedaisy.app.companion.ui.theme.AppFontSize.LARGE else com.pokedaisy.app.companion.ui.theme.AppFontSize.DEFAULT)
            }
            val contrast = com.pokedaisy.app.companion.ui.theme.HighContrast
            Switch(tk("HIGH CONTRAST"), contrast.setting, if (wantsContrast) "Your device has it on for its own text" else "Black on white, or white on black in DARK MODE") { contrast.set(it) }
            val motion = com.pokedaisy.app.companion.ReduceMotion
            Switch(tk("LESS MOTION"), motion.on, "Nothing slides, bounces or drifts") {
                // Off again is the device's own say, unless that would keep it on.
                motion.set(if (it) com.pokedaisy.app.companion.ReduceMotionMode.ON
                    else if (motion.system) com.pokedaisy.app.companion.ReduceMotionMode.OFF else com.pokedaisy.app.companion.ReduceMotionMode.AUTO)
            }
        }
    }
}

/** MAKE IT YOURS (Setup's last step): the simplest choices right here ([QuickLook]), and CUSTOMIZE's walk through the whole look. */
@Composable
fun SetupLookPage(m: GbaTextMetrics, small: GbaTextMetrics, onCustomize: () -> Unit) {
    // CUSTOMIZE beside the title: in sight on every screen, however far the choices under it scroll.
    Row(Modifier.padding(top = m.u * 4, bottom = m.u * 2), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.u * 6)) {
        Box(Modifier.weight(1f)) { Heading(tr("MAKE IT YOURS (OPTIONAL)"), m) }
        OptionButton(tr("CUSTOMIZE"), m, onClick = onCustomize)
    }
    Para(tr("Tap what you like, and the app changes right away."), small)
    QuickLook(m, small)
    Spacer(Modifier.height(m.u * 8))
    Para(tr("CUSTOMIZE has everything else: the letters, the tab bar, backgrounds and more, each with a preview. It's in SETTINGS > LOOK any time too."), small, muted = true)
}

/** The ROMS step's scan: its progress, then the games it found. */
@Composable
private fun RomsFound(s: SetupRomsModel, m: GbaTextMetrics, small: GbaTextMetrics) {
    val found = s.found
    when {
        s.scanning -> {
            GbaText(tr("LOOKING FOR GAMES… {0} / {1}", s.checked, s.toCheck), OptionColors.label, OptionColors.labelShadow, m)
            Spacer(Modifier.height(m.u * 3))
            SetupProgressBar(if (s.toCheck > 0) s.checked.toFloat() / s.toCheck else 0f, m)
        }
        found == null -> {}
        found.isEmpty() && s.linked -> Para(
            tr("No supported games in there. Add another folder, or skip and add games with + later."), small,
        )
        else -> {
            GbaText(if (found.size == 1) tr("FOUND 1 GAME") else tr("FOUND {0} GAMES", found.size), OptionColors.value, OptionColors.valueShadow, m)
            Spacer(Modifier.height(m.u * 2))
            // Two columns: the landscape screen fits more games without scrolling.
            found.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(vertical = small.u), horizontalArrangement = Arrangement.spacedBy(m.u * 8)) {
                    pair.forEach { GbaText(it, OptionColors.label, OptionColors.labelShadow, small, Modifier.weight(1f)) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun SetupSavesPage(
    s: SetupSavesModel,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onChoose: (() -> Unit)?,
    onUse: (String?) -> Unit,
) {
    Heading(tr("GAME SAVES"), m)
    Para(
        if (onChoose != null) tr("Where should your saves go? If you already play these games in another emulator, pick its save folder (RetroArch's, for one) and carry on with the same saves: a game finds its save by the ROM's file name (.sav or .srm).")
        else tr("Your saves stay in PokeDaisy's folder. Use Files to copy them to or from another emulator."),
        small,
    )
    val listed = s.suggestions.map { it.path }
    // The rows in the page's smaller text (folders are long), as tall as ever for a finger (the user's call, 2026-12-20).
    val row = m.rowHeight
    OptionLine(tr("KEEP THEM IN POKEDAISY"), tr("DEFAULT"), selected = s.savesDir == null, small, height = row, labelWeight = 0.75f, divider = true) { onUse(null) }
    s.suggestions.forEachIndexed { i, sug ->
        OptionLine(
            setupPath(sug.path), if (sug.saves == 1) tr("1 SAVE") else tr("{0} SAVES", sug.saves),
            selected = s.savesDir == sug.path, small, height = row, labelWeight = 0.75f, divider = true, stripe = i % 2 == 0,
        ) { onUse(sug.path) }
    }
    s.savesDir?.takeIf { it !in listed }?.let { dir ->
        OptionLine(setupPath(dir), null, selected = true, small, height = row, labelWeight = 0.75f, divider = true) { }
    }
    if (onChoose != null) OptionLine(tr("CHOOSE ANOTHER FOLDER…"), null, selected = false, small, height = row, stripe = (s.suggestions.size + if (s.savesDir != null && s.savesDir !in listed) 1 else 0) % 2 == 0, onClick = onChoose)
    Spacer(Modifier.height(m.u * 4))
    if (!s.hasAccess) {
        Para(tr("Choosing a folder asks for All files access first, as games and saves are opened by path."), small, muted = true)
    }
    if (onChoose != null) Para(tr("You can change this later in SETTINGS > FOLDERS."), small, muted = true)
}

/** GAME BUTTONS (key bindings): what each GBA button is now; a tap on one waits for the device's button, right here. */
@Composable
fun SetupButtonsPage(buttons: Map<GbaControls.Btn, List<String>>, capture: KeyCapture, m: GbaTextMetrics, small: GbaTextMetrics, request: (GbaControls.Btn) -> KeyCapture.Request, group: GbaControls.Group? = null, usesSecondScreen: Boolean = true) {
    Heading(tr("GAME BUTTONS"), m)
    Para(
        tr("Which button on your device presses each GBA button - key bindings, or remapping, in other emulators. Check A and B first: some devices print them the other way round."),
        small,
    )
    Para(tr("To change one, tap it and press the button you want for it. The D-pad and analog stick are fixed."), small, muted = true)
    GbaControls.Group.entries.filter { group == null || it.overlaps(group) }.forEach { group ->
        com.pokedaisy.app.companion.ui.GroupTitleLine(group.title, m, first = group == GbaControls.Group.ALL)
        val btns = GbaControls.Btn.entries.filter { it.group == group && !it.dpad && (it != GbaControls.Btn.TO_COMPANION || usesSecondScreen) }   // (the D-pad rows: SETTINGS only)
        btns.forEachIndexed { i, btn ->
            KeyBindRow(
                btn.title, buttons[btn], capture, small, small, divider = i < btns.lastIndex, subtitle = btn.subtitle, stripe = i % 2 == 1, height = m.rowHeight * 1.2f,
            ) { request(btn) }
        }
    }
    Spacer(Modifier.height(m.u * 4))
    Para(tr("You can change this later in SETTINGS > GAME BUTTONS."), small, muted = true)
}

@Composable
fun SetupProgressBar(fraction: Float, m: GbaTextMetrics) {
    val u = m.u
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // The 3u frame on each side leaves a 4u-tall fill.
            .height(u * 10)
            .drawBehind {
                val px = u.toPx()
                drawLayeredBox(OptionColors.titleLayers.inPx(px), OptionColors.titleFill, radius = 3 * px)
                val inset = 3 * px
                val w = (size.width - 2 * inset) * fraction.coerceIn(0f, 1f)
                if (w > 0f) {
                    drawPixelRoundRect(
                        OptionColors.value, Offset(inset, inset), Size(w, size.height - 2 * inset),
                        radius = px,
                    )
                }
            },
    )
}

fun setupPath(path: String): String = when {
    path.startsWith("/storage/emulated/0/") -> path.removePrefix("/storage/emulated/0/")
    path.startsWith("/storage/") -> tr("SD CARD") + "/" + path.removePrefix("/storage/").substringAfter('/')
    else -> path
}

/** Shared application-settings home: the same searchable grouped rows on Android and iPad. */
@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun AppSettingsHome(
    rows: List<SettingRow>, m: GbaTextMetrics, query: String, onQuery: (String) -> Unit,
    modifier: Modifier = Modifier, scroll: ScrollState = rememberScrollState(),
    firstRowFocus: FocusRequester = remember { FocusRequester() },
    /** The home list's position, kept by the caller so BACK from a sub-page returns to the same rows. */
    lazy: androidx.compose.foundation.lazy.LazyListState? = null,
    /** What the search goes through: [rows], and the ones on pages of their own. */
    searchRows: List<SettingRow> = rows,
    footer: @Composable () -> Unit = {},
) {
    val shown = if (query.isBlank()) rows else filterRows(searchRows, query)
    val keyboard = LocalSoftwareKeyboardController.current
    Column(modifier.fillMaxSize()) {
        OptionTextField(
            query, onQuery, m,
            Modifier.fillMaxWidth().onPreviewKeyEvent { e ->
                val back = e.key == androidx.compose.ui.input.key.Key.Back || e.key == androidx.compose.ui.input.key.Key.ButtonB
                if (!back) return@onPreviewKeyEvent false
                if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) {
                    keyboard?.hide()
                    runCatching { firstRowFocus.requestFocus() }
                }
                true
            },
            placeholder = tr("SEARCH SETTINGS (e.g. KEY BINDINGS)"),
            leadingIcon = PixelIcons.search,
        )
        // The search sits close over its list (the user's call: a whole side margin read as two parts).
        Spacer(Modifier.height(m.u * 4))
        RailedWindow(m, Modifier.fillMaxWidth().weight(1f), rail = shown.isNotEmpty()) {
            if (shown.isEmpty()) {
                GbaText(
                    tr("NOTHING MATCHES \"{0}\"", query.trim()), OptionColors.muted, OptionColors.mutedShadow, m,
                    modifier = Modifier.padding(horizontal = m.u * 8, vertical = m.u * 4),
                )
            } else if (query.isBlank()) {
                GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() }, scroll = scroll, firstRowFocus = firstRowFocus, groupTabs = true, lazy = lazy)
            } else {
                GroupedRows(shown, m, cursor = -1, onClick = { shown[it].onClick() }, firstRowFocus = firstRowFocus)
            }
        }
        footer()
    }
}

/** The room between a top-screen page's header, search box, list and footer: its side margin. */
val PAGE_GAP = 16.dp

/** Application title chrome, shared by global settings on both platforms. */
@Composable
fun AppPageTitle(title: String, m: GbaTextMetrics, onBack: (() -> Unit)? = null,
                 home: Boolean = false, onHelp: () -> Unit = {},
                 /** Along the screen's top edge (the top-screen Settings: [LibraryHeaderBar]), not a window in the page. */
                 docked: Boolean = false) { KeepCaps {
    if (docked) {
        if (home) LibraryHeaderBar("POKEDAISY", m) {
            LibraryHeaderIcon(LibraryIcons.HelpOutline, tr("Help"), m, onClick = onHelp)
        } else LibraryHeaderBar(title, m, onBack = onBack, logo = false)
        // The library's and TOOLS' gap under the header (LibraryFrame's headerGap), so the pages line up.
        Spacer(Modifier.height(m.u * 8))
        return@KeepCaps
    }
    if (home) {
        OptionTitleWindow("POKEDAISY", m,
            leading = { AppLogo(Modifier.size(m.lineHeight)) }) {
            Spacer(Modifier.width(m.u * 4))
            OptionButton(null, m, onClick = onHelp, icon = LibraryIcons.HelpOutline, contentDescription = tr("Help"))
        }
        Spacer(Modifier.height(m.u * 8))
    } else {
        OptionTitleWindow(title, m, onBack = onBack)
        Spacer(Modifier.height(m.u * 4))
    }
}}

object AppLinks {
    /** The project's home (the source and every release are there since GitHub's went, 2026-11-26). */
    const val SITE_URL = "https://pokedaisy.com"
    const val COFFEE_URL = "https://buymeacoffee.com/lidor30g"
}

/**
 * The footer's version, short (the user's call, 2026-12-01: the footer was crowded): "v1.7.0", a beta "v1.7.0b2", a release
 * candidate "v1.7.0rc1".
 */
internal fun footerVersion(version: String): String =
    "v" + version.replace("-beta.", "b").replace("-rc.", "rc")

/**
 * Settings HOME's footer docked to the screen's bottom edge, as wide as Settings: the version and the links on a band a
 * little tinted toward the header (more there than the page, less than the header), a line along its top.
 */
@Composable
fun AppAboutBar(
    version: String, m: GbaTextMetrics, onOpenUrl: (String) -> Unit,
    /** The screen's bottom edge the band runs under ([LocalEdgeInsets]): its links kept that far up. */
    edge: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val small = rememberGbaTextMetrics(textScale = 1f)
    val u = m.u
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clearsBackgroundTasks()
            .drawBehind {
                // The header's own shadow (LibraryHeaderBar's), cast up over the page: MODERN's soft one, RETRO its frame line.
                val px = u.toPx()
                if (modernView) for (i in 1..4) drawRect(Color(0x101B2A55), androidx.compose.ui.geometry.Offset(0f, -i * px * 0.8f), androidx.compose.ui.geometry.Size(size.width, i * px * 0.8f))
                drawRect(androidx.compose.ui.graphics.lerp(OptionColors.titleFill, OptionColors.headerFill, if (OptionColors.dark) 0.18f else 0.12f))
                val line = if (modernView) 1.dp.toPx() else u.toPx()
                drawRect(if (modernView) OptionColors.divider else OptionColors.headerLayers.first().first, size = androidx.compose.ui.geometry.Size(size.width, line))
            }
            .padding(bottom = edge)
            .padding(horizontal = 16.dp + u * 4, vertical = u * 8),
    ) {
        GbaText(
            "${footerVersion(version)}  ·  @lidor30",
            OptionColors.label, OptionColors.labelShadow, small, modifier = Modifier.weight(1f),
        )
        FooterLink(tr("Coffee"), m, small, Modifier.padding(start = u * 6), { CoffeeCup() }) { onOpenUrl(AppLinks.COFFEE_URL) }
        GbaText("  ·  ", OptionColors.label, OptionColors.labelShadow, small)
        FooterLink("Discord", m, small, icon = { DiscordMark() }) { onOpenUrl(Discord.URL) }
        GbaText("  ·  ", OptionColors.label, OptionColors.labelShadow, small)
        FooterLink("pokedaisy.com", m, small, icon = { SiteDaisy() }) { onOpenUrl(AppLinks.SITE_URL) }
    }
}

@Composable
fun AppAboutFooter(version: String, m: GbaTextMetrics, onOpenUrl: (String) -> Unit) {
    val small = rememberGbaTextMetrics(textScale = 1f)
    OptionListWindow(m, Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = m.u * 8, vertical = m.u * 3),
        ) {
            GbaText(
                "${footerVersion(version)}  ·  @lidor30",
                OptionColors.label, OptionColors.labelShadow, small, modifier = Modifier.weight(1f),
            )
            FooterLink(tr("Coffee"), m, small, Modifier.padding(start = m.u * 6), { CoffeeCup() }) {
                onOpenUrl(AppLinks.COFFEE_URL)
            }
            GbaText("  ·  ", OptionColors.label, OptionColors.labelShadow, small)
            FooterLink("Discord", m, small, icon = { DiscordMark() }) { onOpenUrl(Discord.URL) }
            GbaText("  ·  ", OptionColors.label, OptionColors.labelShadow, small)
            FooterLink("pokedaisy.com", m, small, icon = { SiteDaisy() }) { onOpenUrl(AppLinks.SITE_URL) }
        }
    }
}

/** A pixel [icon] then [text] in the value red, the whole of it one tap target. */
@Composable
private fun FooterLink(
    text: String, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier = Modifier,
    icon: @Composable () -> Unit, onClick: () -> Unit,
) {
    Row(modifier.clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(small.lineHeight)) { icon() }
        Spacer(Modifier.width(m.u * 3))
        GbaText(text, OptionColors.value, OptionColors.valueShadow, small)
    }
}
