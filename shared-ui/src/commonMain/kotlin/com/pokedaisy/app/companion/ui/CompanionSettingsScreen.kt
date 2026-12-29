package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.ui.theme.gameFontDrawnIn
import com.pokedaisy.app.AutoZoomMode
import com.pokedaisy.app.companion.data.displayName
import com.pokedaisy.app.companion.data.isGameBoyGame
import com.pokedaisy.app.companion.data.isGen2
import com.pokedaisy.app.companion.data.isN3ds
import com.pokedaisy.app.companion.SharedSetting
import com.pokedaisy.app.companion.PerGameSettings
import com.pokedaisy.app.companion.GameSettingsControl

import com.pokedaisy.app.badge
import kotlin.time.Clock
import com.pokedaisy.app.companion.SkinSystem
import com.pokedaisy.app.companion.BattleZoom
import com.pokedaisy.app.companion.DsCore
import com.pokedaisy.app.companion.N3dsCore
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.Nuzlocke
import com.pokedaisy.app.companion.zoomLabel
import com.pokedaisy.app.companion.data.LookChar
import com.pokedaisy.app.companion.ui.theme.DarkMode
import com.pokedaisy.app.companion.i18n.L10n
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.pokedaisy.app.GbaControls
import com.pokedaisy.app.Hotkeys
import com.pokedaisy.app.companion.SCENE_SPEEDS
import com.pokedaisy.app.companion.data.WildEncounters
import com.pokedaisy.app.companion.COMPANION_TABS
import com.pokedaisy.app.companion.gameButtonRequest
import com.pokedaisy.app.companion.CompanionSettings
import com.pokedaisy.app.companion.KeyCapture
import com.pokedaisy.app.companion.BattleStyle
import com.pokedaisy.app.companion.FlyStyle
import com.pokedaisy.app.companion.FlightAreaMode
import com.pokedaisy.app.companion.FfMode
import com.pokedaisy.app.companion.GameAspect
import com.pokedaisy.app.companion.hasGrid
import com.pokedaisy.app.companion.next
import com.pokedaisy.app.companion.FfMusicMode
import com.pokedaisy.app.companion.MAX_BAR_TABS

private val FF_RATES = com.pokedaisy.app.companion.FF_SPEEDS.toFloatArray()

/** SETTINGS > STATUS BAR's choices: off, over the game, over the companion's tabs. */
val STATUS_BAR_PLACES = listOf(tk("OFF"), tk("GAME"), tk("COMPANION"))

fun statusBarLabel(on: Boolean, onCompanion: Boolean) = STATUS_BAR_PLACES[if (!on) 0 else if (onCompanion) 2 else 1]

/** Diamond / Pearl's DEX, MAP and GUIDE: the tag on their rows and on TAB BAR's while one of the two runs; EXP SHARE's too,
 * which came to them in the same version. */
private fun dpTabsBadge() = NewFeatures.badge(NewFeatures.DP_TABS).takeIf {
    com.pokedaisy.app.companion.data.diamondPearl && com.pokedaisy.app.companion.data.activeGame == com.pokedaisy.app.companion.data.GameKind.PLATINUM
}

internal enum class Page(val title: String) { HOME(tk("SETTINGS")), TABS(tk("TAB BAR")), HOME_TAB(tk("HOME TAB")), BUTTONS(tk("GAME BUTTONS")), HOTKEYS(tk("HOTKEYS")), SHADERS(tk("SHADERS")), FIELD_HUD(tk("HUD")), QUICK_MENU(tk("QUICK MENU")), TOUCH(tk("TOUCH CONTROLS")), SPEED(tk("SPEED OPTIONS")), DISPLAY(tk("DISPLAY OPTIONS")), ACCESS(tk("ACCESSIBILITY")), VOICE(tk("VOICE")), TEXT_COLORS(tk("TEXT COLORS")), AUTO_ZOOM(tk("AUTO ZOOM")), BATTLE(tk("BATTLE")), QOL(tk("QUALITY OF LIFE")), EXPAND_OPTIONS(tk("EXPAND OPTIONS")), FOLD(tk("ROTATION AND FOLD")), DS_PERFORMANCE(tk("DS PERFORMANCE")), TEXT_OPTIONS(tk("TEXT OPTIONS")), LOOK_OPTIONS(tk("LOOK OPTIONS")), MAP_GUIDE(tk("MAP AND GUIDE")), GAME_LIST(tk("GAME LIST")), APP_OPTIONS(tk("APP OPTIONS")), OVERLAYS(tk("OVERLAY")), CHEATS(tk("CHEATS")), CHEAT_ADD(tk("ADD CODE")), TWEAKS(tk("TWEAKS")), COOP_PARTNERS(tk("PARTNERS")), HELP(tk("HELP")), BUG_REPORT(tk("SEND A BUG REPORT")) }

/** The pages that are HOME's own rows ([SETTINGS_PAGES]), by their titles. */
private val GROUP_PAGES: Set<Page> = Page.entries.filter { it.title in SETTINGS_PAGES }.toSet()

/** The pages of rows that open others: BACK from one of those comes back here. */
private val ROW_PAGES: Set<Page> = GROUP_PAGES + Page.ACCESS

/** Where BACK from a page goes: SHADERS opens from DISPLAY OPTIONS, the rest from HOME. */
internal val Page.parent: Page get() = when (this) {
    Page.SHADERS, Page.OVERLAYS -> Page.DISPLAY
    Page.CHEAT_ADD -> Page.CHEATS
    else -> Page.HOME
}

/**
 * The bottom-screen SETTINGS tab, laid out like FireRed's OPTION screen over
 * the game's own party-menu backdrop: every setting is a `LABEL  VALUE` row.
 * Tapping an on/off row flips it; rows with more choices (FF SPEED, FF MODE,
 * SHOW) open a pick-one list ([OptionSelector]) instead of stepping
 * through every value. Key bindings are two sub-pages ending in CANCEL, like
 * the game's own list; a tap on a binding waits for the keys themselves
 * ([CompanionSettings.keyCapture]: Screen-2 gets no key events, so the game's
 * activity takes them and asks for them over the game).
 *
 * TAB BAR picks which tabs sit on the tab bar (the rest open from the MORE
 * tab) and reports each change through [onTabsChanged]. CLOSE GAME / RESTART GAME end the scrolling list. Only the tabs this
 * game has ([availableTabs], ids) count towards the bar's [MAX_BAR_TABS].
 * The options come in titled groups (fast-forward, controls, companion, screen).
 */
@Composable
fun CompanionSettingsScreen(
    settings: CompanionSettings?,
    availableTabs: List<String> = COMPANION_TABS,
    onTabsChanged: (List<String>) -> Unit = {},
    /** A sub-page to open on (a [Page] name, "CHEATS") - for screenshot tests. */
    initialPage: String? = null,
    /** Where SETTINGS was (page, row, scroll), held by CompanionScreen so another tab and back keeps it. */
    ui: SettingsUiState = remember { SettingsUiState(initialPage) },
    /** The game's status bar is drawn over the companion's tabs (it shows the game and battery). */
    statusBarShown: Boolean = false,
    /** A ROM the app doesn't know: the game it's read as (BEST EFFORT), a GAME row at the top; [onPlaysAs] opens the picker. */
    playsAs: String? = null,
    /** The game kit the game is read with (docs/plans/game-kits.md): GAME > GAME KIT, its name and author. */
    kit: com.pokedaisy.app.companion.data.KitView? = null,
    onPlaysAs: () -> Unit = {},
    /** The application uses the same page catalog with its searchable home and library header. */
    application: Boolean = false,
    homeExtras: List<SettingRow> = emptyList(),
    applicationFooter: @Composable () -> Unit = {},
    /** BACK (the title's arrow, CANCEL) from HOME TAB when HOME's EDIT opened it: HOME again. */
    onHomeEdited: () -> Unit = {},
    /** Opens external links from the in-app manual (HELP); null leaves outside links as plain text. */
    onOpenUrl: ((String) -> Unit)? = null,
) {
    val m = rememberGbaTextMetrics()
    val groupStep = remember { GroupStep() }
    var page by ui::page
    // Settings aren't Compose state: bump this after each change to redraw the values.
    var tick by remember { mutableStateOf(0) }
    var appSearch by remember { mutableStateOf("") }
    // HOME starts with a group title, so its first row is index 1. HOME's cursor and
    // scroll outlive its sub-pages: coming back lands on the row that opened one.
    var homeCursor by ui::homeCursor
    // GAME BUTTONS opens on a group title (ALL GAMES): its cursor starts on the row under it, like HOME's.
    LaunchedEffect(page) { com.pokedaisy.app.diag.Trail.note { "companion SETTINGS: ${page.name}" } }
    var pageCursor by remember(page) { mutableStateOf(if (page == Page.BUTTONS || page == Page.ACCESS) 1 else 0) }
    val cursor = if (page == Page.HOME) homeCursor else pageCursor
    // A sub-page's way back: the options, or HOME when its EDIT opened HOME TAB.
    fun up() { if (page == Page.HOME_TAB && ui.homeEdit) onHomeEdited() else page = page.parent }
    fun moveCursor(i: Int) { if (page == Page.HOME) homeCursor = i else pageCursor = i }
    val homeScroll = ui.homeScroll
    // GAME BUTTONS / HOTKEYS: a row waiting for keys. Leaving the page (or SETTINGS) stops waiting.
    val capture = settings?.keyCapture
    val capturing = capture?.request
    val capturedKeys = capture?.keys
    DisposableEffect(page, capture) { onDispose { capture?.cancel() } }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var removingOverlays by remember(page) { mutableStateOf(false) }
    var overlayNotice by remember { mutableStateOf<Pair<String, String>?>(null) }
    var cheatNotice by remember { mutableStateOf<Pair<String, String>?>(null) }
    var clockNotice by remember { mutableStateOf<String?>(null) }
    var removingCheats by remember(page) { mutableStateOf(false) }
    var selector by remember { mutableStateOf<Selector?>(null) }
    // L2 / R2 step HOME's group tabs (the top-screen Settings' L / R, which the companion's window gives to the tab bar).
    CompanionKeyHandler { key, repeat ->
        if (repeat || key != MenuKey.L2 && key != MenuKey.R2) return@CompanionKeyHandler false
        // Not the tabs behind an open pop-up.
        if (selector != null || confirm != null) return@CompanionKeyHandler true
        groupStep.step?.invoke(if (key == MenuKey.R2) 1 else -1) ?: false
    }
    fun importOverlay() {
        settings?.importOverlay?.invoke { completed ->
            overlayNotice = completed.notice
            completed.needsImage?.let { need ->
                confirm = Confirm(tk("PICK THE IMAGE"), com.pokedaisy.app.companion.OverlayImport.imagePrompt(need), tk("PICK")) { importOverlay() }
                    .also { it.onCancel = { settings.cancelOverlayImport() }; it.onDismiss = { settings.cancelOverlayImport() } }
            }
            tick++
        }
    }
    // TOUCH CONTROLS > SKINS: the imported skins (read on the way in) and their pick-list.
    val touchSkinUi = remember { TouchSkinUi() }
    val touchSkins = remember(settings, page, settings?.touchRevision) { if (page == Page.TOUCH) settings?.touchSkins.orEmpty() else emptyList() }
    var levelUp by remember { mutableStateOf<LevelUpStep?>(null) }

    // The games' own spelling: "POKéMON", not "POKÉMON".
    val gameName = settings?.gameName?.uppercase()?.replace('É', 'é') ?: ""
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // With the status bar over the tabs (STATUS BAR > COMPANION) it already shows the game and
            // the battery: HOME drops its title window, a sub-page keeps just its name and back arrow.
            val trailing = when {
                page == Page.TABS && settings != null -> "${barCount(settings, availableTabs)}/$MAX_BAR_TABS"
                statusBarShown -> null
                else -> gameName.ifEmpty { null }
            }
            if (application) {
                AppPageTitle(page.title, m, home = page == Page.HOME,
                    onBack = if (page != Page.HOME) ({ if (page == Page.BUG_REPORT && ui.bugReport.preview != null) ui.bugReport.preview = null else if (page != Page.HELP || !ui.docs.back()) up() }) else null,
                    onHelp = { page = Page.HELP })
            } else if (!(statusBarShown && page == Page.HOME)) {
                // A sub-page's arrow (and BACK, through it) returns to the options.
                val titleM = rememberGbaTextMetrics()
                // In the window with no room beside it, its X at the title's end (SidePanelHost).
                WithTopBarClose { mod ->
                    OptionTitleWindow(page.title, titleM, mod, trailing = trailing, onBack = if (page != Page.HOME) ({ if (page == Page.BUG_REPORT && ui.bugReport.preview != null) ui.bugReport.preview = null else if (page != Page.HELP || !ui.docs.back()) up() }) else null) {
                        if (!statusBarShown && !application) {
                            Spacer(Modifier.width(titleM.u * 8))
                            BatteryIndicator(titleM, onHeader = true)
                        }
                    }
                }
                // Room under the title in every style (the user's call: the tabs and the list sat right on it), so the title
                // keeps its bottom edge (joined, it was left open over the gap).
                Spacer(Modifier.height(m.u * 4))
            }
            // While a row waits for keys: what to press (the game's screen asks for them too), CLEAR / CANCEL for a touch.
            if (capture != null && capturing != null && (page == Page.BUTTONS || page == Page.HOTKEYS)) {
                OptionListWindow(m, Modifier.fillMaxWidth()) {
                    KeyCaptureBar(capture, capturing, m, rememberGbaTextMetrics(1f), Modifier.padding(horizontal = m.u * 4, vertical = m.u * 2))
                }
                Spacer(Modifier.height(m.u * 4))
            }
            // CO-OP's LINK follows the link: re-read once a second while HOME shows (the retry countdown ticks too).
            if (settings != null && settings.coopEnabled && settings.coopLiveRefresh && page == Page.HOME) {
                LaunchedEffect(settings) { while (true) { kotlinx.coroutines.delay(1000); tick++ } }
            }
            // EDIT LAYOUT saves over the game, outside this page: its revision redraws TOUCH CONTROLS.
            val touchRevision = settings?.touchRevision ?: 0
            val overlayRevision = settings?.overlayRevision ?: 0
            // PLAYER LOOK's catalog arrives from an asset worker while Settings may already be open.
            val lookOptions = settings?.takeIf { page == Page.HOME && it.playerLookSupported }?.playerLooks
            val selectedLook = if (page == Page.HOME) settings?.playerLook else null
            val textOptions = if (page == Page.HOME) settings?.textLooks else null
            val shinyAlertSupported = if (page == Page.HOME) settings?.shinyAlertSupported else null
            val shinyHuntCount = if (page == Page.HOME && settings?.shinyAlert == true) settings.shinyHuntCount else null
            val quietOptions = if (page == Page.HOME) settings?.let { listOf(it.lowHpBeepSupported, it.fieldPoisonSupported, it.alwaysCatchSupported, it.easyFishingSupported, it.mirageIslandSupported, it.skipNicknamesSupported, it.textClickSupported) } else null
            val nuzlockeSupported = if (page == Page.HOME) settings?.nuzlockeSupported else null
            val refillSupported = if (page == Page.HOME) settings?.repelRefillSupported else null
            // The host's own rows with their values: one that flips in place (iOS's CRASH REPORTS) showed its old value.
            val extraValues = homeExtras.map { it.label to it.value }
            // WEB COMPANION turns on a moment after its tap (it finds the network first), with its address.
            val webAddress = com.pokedaisy.app.companion.WebCompanionControl.address
            val pageRows = remember(settings, page, tick, availableTabs, playsAs, kit, capturing, capturedKeys, touchRevision, extraValues, webAddress,
                overlayRevision, removingCheats, removingOverlays, lookOptions, selectedLook, textOptions, refillSupported, shinyAlertSupported, shinyHuntCount, quietOptions, nuzlockeSupported) {
                if (settings == null) return@remember listOf(SettingRow(tk("NO GAME RUNNING"), null) {})
                when (page) {
                    Page.HOME -> (playsAs?.let { game ->
                        listOf(groupTitle(tk("GAME")), SettingRow(tk("PLAYS AS"), game, subtitle = "Which game this ROM is read as",
                            opensPage = true, labelBadge = settings.gamePickBadge) { onPlaysAs() })
                    } ?: kit?.let { k ->
                        // Under its author's name: a player's kit is theirs, never the app's support.
                        listOf(groupTitle(tk("GAME")), SettingRow(tk("GAME KIT"), k.name.uppercase(),
                            subtitle = if (k.official) tr("An official kit") else tr("Made by {0}, not by PokeDaisy", k.author)) {})
                    }).orEmpty() + homeRows(settings, barCount(settings, availableTabs), { tick++ }, { page = it }, { selector = it },
                        { c -> confirm = Confirm(c.title, c.message, c.confirmLabel, c.onConfirm).also { it.cancelLabel = c.cancelLabel; it.onCancel = c.onCancel } },
                        { startLevelUp(settings) { levelUp = it } }, { confirm = it }, { clockNotice = it })
                        .let { if (settings.gameBlocked) withoutGameRows(it) else it }
                        .let { withoutRows(it, settings.notInThisGame) }
                        // The groups and pages where the whole list shows (iOS keeps the rows it has on HOME, filtered below).
                        .let { rows ->
                            when {
                                settings.shownRows != null -> rows
                                else -> regroupSettings(rows) { name -> page = Page.entries.first { it.title == name } }
                            }
                        }
                        .let { rows -> settings.shownRows?.let { onlyRows(rows, it) } ?: rows }
                        // A host's own NEW date for a shared row (iOS: rows it has only just shown).
                        .map { r -> r.setting?.let(settings::rowBadge)?.let(r::withLabelBadge) ?: r } + homeExtras
                    Page.TABS -> listOf(
                        // SHOW AS: the chips' names, or each tab's icon (RETRO's pixel tiles, MODERN's glyphs).
                        // SHOW AS: NAMES, ICONS (their own colours), PLAIN ICONS (the tab's one colour) or ICONS + NAMES - a pick-list.
                        com.pokedaisy.app.companion.ui.theme.CustomLook.let { look ->
                            val now = look.tabShowLabel()
                            SettingRow(tk("SHOW AS"), now,
                                labelBadge = NewFeatures.badge(NewFeatures.TAB_ICONS_NAMED) ?: NewFeatures.badge(NewFeatures.TAB_ICONS),
                                subtitle = "The tabs' names, their icons, or both") {
                                selector = Selector(tk("SHOW AS"), look.tabShowOptions, now) { pick ->
                                    look.changeTabShow(pick)
                                    tick++
                                }
                            }
                        },
                        // POSITION: a pick-list (four places); SIZE flips NORMAL / COMPACT.
                        com.pokedaisy.app.companion.ui.theme.CustomLook.let { look ->
                            SettingRow(tk("POSITION"), tk(look.tabBarPlace.label), labelBadge = NewFeatures.badge(NewFeatures.TAB_BAR_PLACE),
                                subtitle = "Along the bottom or the top, or down one side") {
                                val places = com.pokedaisy.app.companion.ui.theme.TabBarPlace.entries
                                selector = Selector(tk("POSITION"), places.map { it.label }, look.tabBarPlace.label) { l ->
                                    places.firstOrNull { it.label == l }?.let { look.changeTabBar(place = it) }
                                    tick++
                                }
                            }
                        },
                        SettingRow(tk("SIZE"), if (com.pokedaisy.app.companion.ui.theme.CustomLook.tabBarCompact) tk("COMPACT") else tk("NORMAL"),
                            labelBadge = NewFeatures.badge(NewFeatures.TAB_BAR_PLACE), subtitle = "COMPACT: lower tabs, smaller words") {
                            com.pokedaisy.app.companion.ui.theme.CustomLook.let { it.changeTabBar(compact = !it.tabBarCompact) }
                            tick++
                        },
                        groupTitle(tk("TABS")),
                    // DUNGEON / JOBS are Mystery Dungeon's alone: no N/A row for them in every other game.
                    ) + COMPANION_TABS.filter { (it != "DUNGEON" && it != "JOBS" && it != "LINKS") || it in availableTabs }.let { listed ->
                        // The bar's tabs first, in the bar's order (HOME always leads it), then the others: a shown tab drags.
                        val chosen = settings.companionTabs.filter { it in listed }
                        val home = com.pokedaisy.app.companion.HomeTab.ID
                        val movable = chosen.filter { it != home }
                        (listOfNotNull(home.takeIf { it in chosen }) + movable + listed.filter { it !in chosen }).map { id -> id to movable }
                    }.map { (id, movable) ->
                        val shown = id in settings.companionTabs
                        val drag = movable.indexOf(id).takeIf { it >= 0 }?.let { at ->
                            RowDrag("tab:$id", at, movable.size) { from, to ->
                                val home = settings.companionTabs.filter { it == com.pokedaisy.app.companion.HomeTab.ID }
                                setTabs(settings, home + moved(movable, from, to) + settings.companionTabs.filter { it !in movable && it !in home }, onTabsChanged)
                                tick++
                            }
                        }
                        // A tab this game doesn't have (DEX, GUIDE) keeps its setting for the games that do.
                        if (id !in availableTabs) return@map SettingRow(companionTabLabel(id), tk("N/A"), drag = drag) {}
                        SettingRow(
                            companionTabLabel(id), if (shown) tk("SHOWN") else tk("HIDDEN"), drag = drag,
                            labelBadge = when (id) {
                                "BOXES" -> NewFeatures.badge(NewFeatures.BOXES_TAB)
                                "HUNT" -> NewFeatures.badge(NewFeatures.SHINY_HUNT)
                                "MISSIONS" -> NewFeatures.badge(NewFeatures.MISSIONS_TAB)
                                "TYPES" -> NewFeatures.badge(NewFeatures.TYPES_TAB)
                                "STATES" -> settings.statesBadge
                                "DEX", "MAP", "GUIDE" -> dpTabsBadge()
                                "CARD" -> when (com.pokedaisy.app.companion.data.activeGame) {
                                    com.pokedaisy.app.companion.data.GameKind.CRYSTAL -> NewFeatures.badge(NewFeatures.CRYSTAL_CARD)
                                    com.pokedaisy.app.companion.data.GameKind.GOLD, com.pokedaisy.app.companion.data.GameKind.SILVER -> NewFeatures.badge(NewFeatures.GOLD_SILVER_CARD)
                                    com.pokedaisy.app.companion.data.GameKind.RED, com.pokedaisy.app.companion.data.GameKind.BLUE,
                                    com.pokedaisy.app.companion.data.GameKind.YELLOW -> NewFeatures.badge(NewFeatures.GEN1_CARD)
                                    else -> null
                                }
                                else -> null
                            } ?: NewFeatures.badge(NewFeatures.REORDER_TABS).takeIf { drag?.index == 0 },
                        ) {
                            val now = settings.companionTabs
                            when {
                                shown -> setTabs(settings, now - id, onTabsChanged)
                                barCount(settings, availableTabs) >= MAX_BAR_TABS -> confirm = Confirm(
                                    tk("TAB BAR IS FULL"),
                                    tr("Up to {0} tabs fit next to SETTINGS. Hide one first - hidden tabs open from MORE.", MAX_BAR_TABS),
                                    tk("OK"), {},
                                )
                                else -> setTabs(settings, now + id, onTabsChanged)
                            }
                            tick++
                        }
                    } + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    Page.HOME_TAB -> homeTabRows(settings, availableTabs, { tick++ }, { confirm = it }) { selector = it } + SettingRow(if (ui.homeEdit) tk("DONE") else tk("CANCEL"), null) { up() }
                    // Every game's buttons, then the game running's own group (TO COMPANION only with two screens).
                    Page.BUTTONS -> GbaControls.Group.entries.filter { it == GbaControls.Group.ALL || settings.buttonGroup.let { g -> g == null || g == it } }.flatMap { group ->
                        val btns = GbaControls.Btn.entries.filter {
                            it.group == group && (it != GbaControls.Btn.TO_COMPANION || settings.usesSecondScreen || settings.buttonGroup == null)
                        }
                        val bindings = settings.gbaControlBindings()
                        listOf(groupTitle(group.title)) + btns.map { btn ->
                            val title = btn.title
                            SettingRow(title, bindingValue(capture, title, bindings[btn]), subtitle = btn.subtitle, labelBadge = settings.gameButtonsBadge ?: btn.badge) {
                                capture?.toggle(title) {
                                    settings.gameButtonRequest(btn) { tick++ }
                                }
                            }
                        }
                    } + SettingRow(tk("RESET TO DEFAULTS"), null, labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.RESET_CONTROLS)) {
                        confirm = Confirm(
                            tk("RESET GAME BUTTONS?"), tr("Every game button goes back to the key it had at first."), tk("RESET"),
                        ) { settings.resetGbaControls(); tick++ }
                    } + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    // Off, the binds stay as they are, greyed out, and every key goes to the game.
                    Page.HOTKEYS -> {
                        val bindings = settings.hotkeyBindings()
                        listOf(
                            SettingRow(tk("HOTKEYS"), if (settings.hotkeysEnabled) tk("ON") else tk("OFF")) {
                                settings.setHotkeysEnabled(!settings.hotkeysEnabled); tick++
                            },
                        ) + settings.hotkeyActions.map { action ->
                            val title = action.title
                            SettingRow(title, bindingValue(capture, title, bindings[action]), enabled = settings.hotkeysEnabled, labelBadge = settings.hotkeyBadge(action) ?: settings.hotkeysBadge ?: action.badge) {
                                capture?.toggle(title) {
                                    KeyCapture.Request(
                                        title, chord = true,
                                        onDone = { keys ->
                                            // A chord another hotkey already has exactly moves only on MOVE.
                                            val names = keys.map(KeyCapture::keyName)
                                            val taken = Hotkeys.clashes(settings.hotkeyBindings(), action, names)
                                            if (taken.isEmpty()) { settings.setHotkeyBinding(action, names); tick++ }
                                            else confirm = Confirm(
                                                tk("KEY IN USE"),
                                                tr("{0} is already {1}. Move it to {2}?", KeyCapture.chordLabel(keys), taken.joinToString(", ") { tr(it.title) }, tr(title)),
                                                tk("MOVE"),
                                            ) { settings.setHotkeyBinding(action, names, taken); tick++ }
                                        },
                                        // CLEAR leaves it unbound.
                                        onClear = { settings.setHotkeyBinding(action, null); tick++ },
                                    )
                                }
                            }
                        } + SettingRow(tk("RESET TO DEFAULTS"), null, labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.RESET_CONTROLS)) {
                            confirm = Confirm(
                                tk("RESET HOTKEYS?"), tr("Every hotkey goes back to the keys it had at first."), tk("RESET"),
                            ) { settings.resetHotkeys(); tick++ }
                        } + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    }
                    Page.SHADERS -> shaderRows(settings) { tick++ }
                        .let { rows -> settings.shownRows?.let { onlyRows(rows, it) } ?: rows } + SettingRow(tk("CANCEL"), null) { page = Page.DISPLAY }
                    Page.FIELD_HUD -> fieldHudRows(
                        settings.fieldHud, settings.fieldHudStyle,
                        setOn = { settings.setFieldHud(it); tick++ },
                        setStyle = { settings.setFieldHudStyle(it); tick++ },
                        onEdit = settings.editHudLayout,
                        notHere = settings.fieldHudNotHere,
                    ) + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    Page.QUICK_MENU -> quickMenuRows(
                        settings.quickMenuActions, KeyCapture.labels(settings.hotkeyBindings()[Hotkeys.Action.QUICK_MENU]), settings.quickMenuStyle,
                        settings.quickMenuLabels,
                        setShown = { settings.setQuickMenuActions(it); tick++ },
                        setStyle = { settings.setQuickMenuStyle(it); tick++ },
                        setLabels = { settings.setQuickMenuLabels(it); tick++ },
                        onHotkey = { page = Page.HOTKEYS },
                        available = settings.quickMenuSupportedActions,
                        actionBadge = settings::quickActionBadge,
                        room = settings.quickMenuRoom,
                    ) + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    Page.TOUCH -> touchControlsRows(
                        settings.touchStyle, set = { settings.setTouchStyle(it); tick++ },
                        onEdit = settings::editTouchLayout,
                        underGame = settings.uprightUnderGame, setUnderGame = { settings.setPortraitUnderGame(it); tick++ },
                        expand = settings.gameAspect == GameAspect.WIDE && settings.wideSupported, touchShown = settings.touchControlsShown,
                        skins = touchSkins, skinUi = touchSkinUi.takeIf { settings.touchSkinsSupported },
                        onImportSkin = settings.importTouchSkin?.let { startImport -> { startImport { touchSkinUi.notice = it } } },
                        skinBadge = settings.touchSkinsBadge,
                        skinSystem = settings.touchStage?.let { if (it.ds) SkinSystem.DS else if (it.gameBoy) SkinSystem.GB else SkinSystem.GBA } ?: SkinSystem.GBA,
                        feel = settings::feelVibration,
                        buttons = settings.touchButtons, xyBadge = settings.touchXyBadge,
                        n3dsRow = settings.touchStage?.n3ds == true,
                    ) + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    // ACCESSIBILITY: rows of HOME's shown a second time (ACCESS_PARTS).
                    Page.ACCESS -> accessibilityRows(
                        homeRows(settings, barCount(settings, availableTabs), { tick++ }, { page = it }, { selector = it })
                            .let { if (settings.gameBlocked) withoutGameRows(it) else it }
                            .let { withoutRows(it, settings.notInThisGame) },
                    ) + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    // BATTLE, QUALITY OF LIFE, LOOK OPTIONS...: HOME's own rows, on a page of their own (SETTINGS_PAGES).
                    Page.BATTLE, Page.QOL, Page.EXPAND_OPTIONS, Page.FOLD, Page.DS_PERFORMANCE, Page.TEXT_OPTIONS, Page.LOOK_OPTIONS, Page.MAP_GUIDE,
                    Page.GAME_LIST, Page.APP_OPTIONS -> settingsPageRows(
                        homeRows(settings, barCount(settings, availableTabs), { tick++ }, { page = it }, { selector = it },
                            { c -> confirm = Confirm(c.title, c.message, c.confirmLabel, c.onConfirm).also { it.cancelLabel = c.cancelLabel; it.onCancel = c.onCancel } },
                            { startLevelUp(settings) { levelUp = it } }, { confirm = it }, { clockNotice = it }),
                        page.title,
                    ) + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    // EXPAND's AUTO ZOOM, a row per kind of screen.
                    Page.AUTO_ZOOM -> autoZoomRows(settings, { tick++ }, { selector = it }) + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    Page.SPEED -> speedRows(settings, { tick++ }, { selector = it })
                        .let { withoutRows(it, settings.notInThisGame) } + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    Page.VOICE -> settings.voice?.let { voiceRows(it, asks { s -> selector = s }) { tick++ } }.orEmpty() + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    Page.TEXT_COLORS -> settings.textColorPrefs?.let { textColorsRows(it, asks { s -> selector = s }) { settings.textColorsChanged(); tick++ } }.orEmpty() + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    Page.OVERLAYS -> overlayChoiceRows(settings.overlayChoices, settings.overlay, removingOverlays,
                        pick = { settings.setOverlay(it); tick++ }, remove = { id, label ->
                            confirm = Confirm(tk("REMOVE OVERLAY?"), label, tk("REMOVE")) { settings.deleteOverlay(id); tick++ }
                        }) + buildList {
                            settings.importOverlay?.let { add(SettingRow(tk("IMPORT FILE"), null) { removingOverlays = false; importOverlay() }) }
                            if (settings.overlayChoices.any { it.first.startsWith("user:") }) {
                                add(SettingRow(if (removingOverlays) tk("DONE") else tk("REMOVE"), null) { removingOverlays = !removingOverlays })
                                if (removingOverlays) add(SettingRow(tk("REMOVE ALL"), null) {
                                    confirm = Confirm(tk("REMOVE ALL OVERLAYS?"), tr("Every imported overlay ({0}) is deleted from this device. The built-in ones stay.", settings.overlayChoices.count { it.first.startsWith("user:") }), tk("REMOVE ALL")) { settings.deleteAllOverlays(); removingOverlays = false; tick++ }
                                })
                            }
                            add(SettingRow(tk("CANCEL"), null) { page = Page.DISPLAY })
                        }
                    Page.DISPLAY -> displayRows(settings, { tick++ }, { page = it }, { selector = it })
                        .let { withoutRows(it, settings.notInThisGame) }
                        .let { rows -> settings.shownRows?.let { onlyRows(rows, it) } ?: rows } + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    Page.CHEATS -> cheatRows(settings, changed = { tick++ }, removing = removingCheats,
                        onAdd = { page = Page.CHEAT_ADD },
                        onImport = { settings.importCheats { result -> cheatNotice = cheatImportNotice(result); tick++ } },
                        onRemoveMode = { removingCheats = !removingCheats },
                        onRemoveAll = {
                            confirm = Confirm(tk("REMOVE ALL CHEATS?"), removeAllCheatsText(settings.cheats.size), tk("REMOVE ALL")) {
                                settings.removeAllCheats(); removingCheats = false; tick++
                            }
                        },
                        onRemove = { index ->
                            settings.cheats.getOrNull(index)?.let { cheat ->
                                confirm = Confirm(tk("REMOVE CHEAT?"), cheat.name, tk("REMOVE")) {
                                    settings.removeCheat(index); tick++
                                }
                            }
                        }) + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    Page.CHEAT_ADD -> emptyList()
                    // Small preferences, each on by default (CompanionTweaks).
                    Page.TWEAKS -> CompanionTweaks.Tweak.entries.map { t ->
                        // LIGHT COMPANION and REDUCE MOTION keep the animations off whatever these say (CompanionTweaks.get).
                        val held = if (t.motion) motionHeldSubtitle() else null
                        SettingRow(t.label, if (CompanionTweaks.stored(t)) tk("ON") else tk("OFF"),
                                   subtitle = held ?: t.description) {
                            CompanionTweaks[t] = !CompanionTweaks.stored(t)
                            settings.setTweak(t.key, CompanionTweaks.stored(t))
                            tick++
                        }
                    } + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    Page.COOP_PARTNERS -> coopPartnerRows(settings.coopPairs) { p ->
                        confirm = Confirm(tk("UNPAIR"), tr("Unpair {0}? You'll need a new invite to play together again.", p.partner.name), tk("UNPAIR")) {
                            settings.coopUnpair(p.ownSave); tick++
                        }
                    } + SettingRow(tk("CANCEL"), null) { page = Page.HOME }
                    Page.HELP, Page.BUG_REPORT -> emptyList()
                }
            }
            // SETTINGS FOR (GameSettings.kt): the game's own settings, made only here.
            val rows = remember(pageRows, settings, page, tick) {
                com.pokedaisy.app.companion.ui.flaggedRows(gameScopedRows(settings?.gameSettings, page, withReasons(pageRows, settings),
                    flip = { settings?.gameSettings?.let { it.setThisGame(!it.thisGame) }; tick++ },
                    reset = {
                        confirm = Confirm(tk("RESET THIS GAME?"),
                            tr("Every setting this game has its own value of goes back to the one every game uses."), tk("RESET"),
                        ) { settings?.gameSettings?.reset(); tick++ }
                    }), page.name.takeIf { page != Page.HOME })
            }
            // A page of its own each time: the rows sit in slots by position, so the row the D-pad had focused on HOME
            // (HUD) kept the focus in the next page's row at the same place - near the bottom of SETTINGS > HUD - while the
            // white cursor showed its top row: DOWN went nowhere, UP walked up from the bottom.
            androidx.compose.runtime.key(page) {
                // HELP: the manual, read from the docs API (no search box: the bottom screen can't host a keyboard).
                if (page == Page.HELP) {
                    val source = remember { DocsSources.get() }
                    DocsReader(ui.docs, m, source, Modifier.fillMaxWidth().weight(1f), searchable = application, onOpenUrl = onOpenUrl)
                } else if (page == Page.BUG_REPORT && settings?.bugReports != null) {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().weight(1f)) {
                        BugReportPage(settings.bugReports!!, ui.bugReport, m, rememberGbaTextMetrics(textScale = 1f))
                    }
                } else if (page == Page.CHEAT_ADD && settings != null) {
                    CheatAddForm(m, rememberGbaTextMetrics(textScale = 1f), ds = settings.cheatsDs, nextNumber = settings.cheats.size + 1,
                        onCancel = { page = Page.CHEATS }, onAdd = { settings.addCheat(it); tick++; page = Page.CHEATS },
                        modifier = Modifier.fillMaxWidth().weight(1f))
                } else if (application && page == Page.HOME) {
                    AppSettingsHome(rows, m, appSearch, { appSearch = it },
                        Modifier.fillMaxWidth().weight(1f), scroll = homeScroll, lazy = ui.homeList, footer = applicationFooter)
                } else if (page == Page.TOUCH && settings != null) {
                    // The preview beside / above the rows; it follows each change (tick).
                    @Suppress("UNUSED_EXPRESSION") tick
                    @Suppress("UNUSED_EXPRESSION") touchRevision
                    val style = settings.touchStyle.forButtons(settings.touchButtons)
                    val density = androidx.compose.ui.platform.LocalDensity.current.density
                    val stage = settings.touchStage ?: remember(density) { simulateTouchStage(2400f, 1080f, density.coerceAtLeast(2f)) }
                    val shot = remember(settings) { settings.touchPreviewShot() }
                    TouchControlsPage(
                        stage, style, shot, m, Modifier.fillMaxWidth().weight(1f), underGame = settings.uprightUnderGame == true,
                        expand = settings.gameAspect == GameAspect.WIDE && settings.wideSupported, touchShown = settings.touchControlsShown,
                        skins = touchSkins, skinUi = touchSkinUi.takeIf { settings.touchSkinsSupported }, setStyle = { settings.setTouchStyle(it); tick++ },
                        otherStage = settings.touchStageInOtherOrientation,
                        onDeleteSkin = settings::deleteTouchSkin,
                    ) { mod ->
                        OptionListWindow(m, mod) {
                            GroupedRows(rows, m, cursor, onClick = { i -> moveCursor(i); rows[i].onClick() }, onFocused = ::moveCursor)
                        }
                    }
                } else DenseText {
                    // The lists a font pixel smaller where there's room (the Thor): more rows on screen. The title keeps its size.
                    val m = rememberGbaTextMetrics()
                    if (page == Page.VOICE) settings?.voice?.let { QuietOnLeave(it) }
                    if (page == Page.TEXT_COLORS) settings?.textColorPrefs?.let {
                        @Suppress("UNUSED_EXPRESSION") tick
                        TextColorsPreview(it, m, Modifier.fillMaxWidth())
                    }
                    RailedWindow(m, Modifier.fillMaxWidth().weight(1f), rail = page == Page.HOME) {
                    // Rows share out the window's height (big touch targets) down
                    // to a floor, past which the list scrolls instead.
                    // SHADERS too: OptionRows shares the window out, so its 4 rows came out taller than SETTINGS'.
                    // TWEAKS: OptionRows has no subtitle line for each tweak's description; CHEATS' master switch has one too;
                    // QUALITY OF LIFE: its helpers' lines (and why one is N/A on this DS core).
                    if (rows.any { it.header } || page == Page.SHADERS || page == Page.DISPLAY || page == Page.TWEAKS || page == Page.CHEATS || page in GROUP_PAGES || page == Page.AUTO_ZOOM || page == Page.VOICE || page == Page.TEXT_COLORS) {
                        // The row the page was opened for (SWAP SCREENS after the swap): the cursor onto it, scrolled to.
                        val reveal = if (page == Page.HOME) ui.revealRow?.let { r -> rows.indexOfFirst { !it.header && it.label == r } } ?: -1 else -1
                        if (reveal >= 0 && homeCursor != reveal) SideEffect { homeCursor = reveal }
                        CompositionLocalProvider(LocalGroupStep provides groupStep) {
                            GroupedRows(rows, m, cursor, onClick = { i -> moveCursor(i); rows[i].onClick() }, scroll = if (page == Page.HOME) homeScroll else rememberScrollState(),
                                // Cheat names are the player's own, often long: more room before ON / OFF.
                                labelWeight = when (page) { Page.TWEAKS -> 0.8f; Page.CHEATS -> 0.75f; else -> 0.58f }, reveal = reveal, onRevealed = { ui.revealRow = null },
                                onFocused = ::moveCursor, groupTabs = page == Page.HOME, lazy = ui.homeList.takeIf { page == Page.HOME }) {
                                // Actions, not settings: the list's last line, out of the way of the options.
                                if (page == Page.HOME && settings != null && settings.hasRunningGame) {
                                    // A summary-window line sets them apart from the last group.
                                    Separator(m, Modifier.fillMaxWidth().padding(start = m.u * 4, end = m.u * 4, top = m.u * 8))
                                    // Room around them, so they don't read as one more row of the list.
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(m.u * 5),
                                        modifier = Modifier.padding(start = m.u * 10, end = m.u * 10, top = m.u * 10, bottom = if (settings.canCloseCompanion) m.u * 4 else m.u * 10),
                                    ) {
                                        OptionButton(tk("CLOSE GAME"), m, modifier = Modifier.weight(1f), onClick = {
                                            confirm = Confirm(
                                                tk("CLOSE GAME?"),
                                                if (settings.autoResume) tr("Returns to the ROM list. Progress is saved automatically.")
                                                else tr("Returns to the ROM list. RESUME GAMES is off: progress since your last in-game save will be lost."),
                                                tk("CLOSE"), settings::closeGame,
                                            )
                                        })
                                        OptionButton(tk("RESTART GAME"), m, emphasis = !modernView, modifier = Modifier.weight(1f), onClick = {
                                            confirm = Confirm(
                                                tk("RESTART GAME?"),
                                                if (settings.autoResume) tr("Reboots the game and reloads its save from disk. Unsaved progress is lost.")
                                                else tr("Reboots the game and reloads its save from disk. Progress since your last in-game save will be lost."),
                                                tk("RESTART"), settings::restartGame,
                                            )
                                        })
                                    }
                                    // Its screen for other apps while the game keeps running; BACK on the game reopens it. Closed while
                                    // swapped, this companion is the one over the game: OPEN COMPANION puts it back on its own screen.
                                    if (settings.canCloseCompanion) {
                                        val closed = settings.companionClosed
                                        OptionButton(
                                            tk(if (closed) "OPEN COMPANION" else "CLOSE COMPANION"), m,
                                            modifier = Modifier.fillMaxWidth().padding(start = m.u * 10, end = m.u * 10, bottom = m.u * 10),
                                            onClick = if (closed) settings::openCompanion else settings::closeCompanion,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        OptionRows(
                            rows.mapIndexed { i, row -> Triple(row.label, row.value) { moveCursor(i); row.onClick() } },
                            m, Modifier.fillMaxSize(), selected = cursor, minRow = m.rowHeight * 1.2f,
                            // Cheat names are the player's own, often long: more room before ON / OFF.
                            labelWeight = if (page == Page.CHEATS) 0.75f else 0.58f,
                            valueBadge = { rows[it].badge },
                            enabled = { rows[it].enabled },
                            labelBadge = { rows[it].labelBadge },
                            onFocused = ::moveCursor,
                        )
                    }
                }
                }
            }
        }

        selector?.takeIf { it.tiles }?.let { sel ->
            PlayerLookPicker(
                sel.title, settings?.playerLookOwn, sel.options.drop(1), sel.current.takeIf { it != sel.options.first() }, m,
                onPick = { selector = null; sel.onPick(it ?: sel.options.first()); tick++ },
                onDismiss = { selector = null },
                label = { settings?.playerLookLabel(it) ?: it },
            )
        }
        selector?.takeIf { it.dsLayouts }?.let { sel ->
            DsLayoutPicker(
                com.pokedaisy.app.companion.DsLayout.entries.firstOrNull { it.label == sel.current } ?: com.pokedaisy.app.companion.DsLayout.ONE_SCREEN, m,
                onPick = { selector = null; sel.onPick(it.label); tick++ },
                onDismiss = { selector = null },
            )
        }
        selector?.slider?.let { read ->
            // Read after every change (tick), so the pop-up shows the value it just moved to.
            val (value, slider) = tick.let { read() }
            OptionSliderPopup(selector!!.title, value, slider, m, onDismiss = { selector = null })
        }
        selector?.takeIf { !it.tiles && !it.dsLayouts && it.slider == null }?.let { sel ->
            OptionSelector(
                sel.title, sel.options, sel.current, { it }, m,
                onPick = { selector = null; sel.onPick(it); tick++ },
                onDismiss = { selector = null },
                badge = sel.badge, note = sel.note, labelFont = sel.font, labelIcon = sel.icon,
            )
        }
        overlayNotice?.let { (title, message) ->
            OptionConfirm(title, message, tk("OK"), m, onConfirm = { overlayNotice = null }, onDismiss = { overlayNotice = null }, cancelLabel = null)
        }
        clockNotice?.let { message ->
            OptionConfirm(tk("SET CLOCK"), message, tk("OK"), m, onConfirm = { clockNotice = null }, onDismiss = { clockNotice = null }, cancelLabel = null)
        }
        cheatNotice?.let { (title, message) ->
            OptionConfirm(title, message, tk("OK"), m, onConfirm = { cheatNotice = null },
                onDismiss = { cheatNotice = null }, cancelLabel = null)
        }
        settings?.let { s -> levelUp?.let { step -> LevelUpAllFlow(s, step, m) { levelUp = it } } }
        confirm?.let { c ->
            OptionConfirm(
                c.title, c.message, c.confirmLabel, m,
                onConfirm = { confirm = null; c.action() }, onDismiss = { confirm = null; c.onDismiss() },
                onCancel = { confirm = null; c.onCancel() },
                cancelLabel = c.cancelLabel ?: tk("CANCEL"),
            )
        }
    }
}

/**
 * SETTINGS' place - the page, HOME's highlighted row and its scroll - kept outside the tab
 * (CompanionScreen remembers it), so a visit to MAP and back lands where the player was.
 */
class SettingsUiState(initialPage: String? = null, initialRow: String? = null) {
    private var shown by mutableStateOf(Page.entries.firstOrNull { it.name == initialPage } ?: Page.HOME)
    /** The page of rows (ACCESSIBILITY, LOOK OPTIONS...) the one shown was opened from: its way back is there, not HOME. */
    private var from: Page? = null
    internal var page: Page
        get() = shown
        set(v) {
            val back = from
            val to = if (v == Page.HOME && back != null && shown != back) back else v
            if (shown in ROW_PAGES && to != Page.HOME) from = shown
            if (to == Page.HOME || to in ROW_PAGES) from = null
            shown = to
        }
    /** HOME (the tab)'s EDIT opened [Page.HOME_TAB]: BACK from it is HOME, not the options. */
    internal var homeEdit by mutableStateOf(false)
        private set

    internal fun startHomeEdit() { homeEdit = true; page = Page.HOME_TAB }

    /** Done, or the player went somewhere else: SETTINGS opens on its options again. */
    internal fun leaveHomeEdit() { if (homeEdit) { homeEdit = false; page = Page.HOME } }

    /** HOME's row (by its English label) to open on, its cursor there and scrolled to (null once done). */
    internal var revealRow by mutableStateOf(initialRow)
    // HOME starts with a group title, so its first row is index 1.
    internal var homeCursor by mutableStateOf(1)
    internal val homeScroll = androidx.compose.foundation.ScrollState(0)
    /** HOME's list position (it's lazy), kept across sub-pages and tabs like [homeScroll]. */
    internal val homeList = androidx.compose.foundation.lazy.LazyListState()
    /** HELP's page and place in the manual. */
    internal val docs = DocsUiState()
    /** SEND A BUG REPORT's choices and result, kept while another tab is open. */
    internal val bugReport = BugReportUi()
}

/** How many chips the player's pick puts in this game's tab bar. */
/**
 * SETTINGS > HOME TAB: CARDS (each SHOWN / HIDDEN on a tap; HOME places them by kind) and SHORTCUTS (a place each, a pick-list of the QUICK MENU's actions and the tabs, or EMPTY), RESET TO DEFAULTS.
 */
private fun homeTabRows(
    s: CompanionSettings, available: List<String>, changed: () -> Unit, ask: (Confirm) -> Unit, select: (Selector) -> Unit,
): List<SettingRow> {
    val home = com.pokedaisy.app.companion.HomeTab
    val on = home.cards(s.homeCards)
    val cards = com.pokedaisy.app.companion.HomeCard.entries.map { card ->
        val shown = card in on
        SettingRow(card.label, if (shown) tk("SHOWN") else tk("HIDDEN"), subtitle = when (card) {
            com.pokedaisy.app.companion.HomeCard.PARTY -> "Tap a POKéMON for its summary"
            com.pokedaisy.app.companion.HomeCard.MAP -> "The map round you and where you are"
            com.pokedaisy.app.companion.HomeCard.TRAINER -> "Play time, badges, the POKéDEX"
        }) {
            // A tap shows or hides it: HOME places its cards by their kind, so there's no order to pick.
            s.setHomeCards(home.toggle(on.map { it.id }, card.id))
            changed()
        }
    }
    val places = home.places(s.homeShortcuts)
    // The actions by their English names (the rows translate them), the tabs by the game's own words.
    val actions = s.quickMenuSupportedActions
    val label = { id: String -> home.actionOf(id)?.label ?: companionTabLabel(id) }
    val shortcuts = places.mapIndexed { i, id ->
        val action = home.actionOf(id)
        val here = if (action != null) action in actions else id in available
        SettingRow(
            tr("SHORTCUT {0}", i + 1), if (id.isEmpty()) tk("EMPTY") else if (here) label(id) else tk("N/A"),
            labelBadge = if (i == 0) NewFeatures.badge(NewFeatures.HOME_ACTIONS) else null,
            // A place with a shortcut drags to another (an empty one has nothing to move); the places swap round it.
            drag = if (id.isEmpty()) null else RowDrag("shortcut:$id", i, places.size) { from, to ->
                s.setHomeShortcuts(moved(places, from, to)); changed()
            },
        ) {
            // Mystery Dungeon's own tabs only where the game has them, as in TAB BAR; the actions this device's quick menu has.
            val labels = home.shortcutTargets.filter { t ->
                home.actionOf(t)?.let { it in actions } ?: ((t != "DUNGEON" && t != "JOBS" && t != "LINKS") || t in available)
            }.associateBy(label)
            // MOVE UP / DOWN for the D-pad (a finger drags the handle).
            val moves = listOfNotNull(
                tk("MOVE UP").takeIf { id.isNotEmpty() && i > 0 },
                tk("MOVE DOWN").takeIf { id.isNotEmpty() && i < places.size - 1 },
            )
            select(Selector(
                tr("SHORTCUT {0}", i + 1), moves + listOf(tk("EMPTY")) + labels.keys, if (id.isEmpty()) tk("EMPTY") else label(id),
                icon = { l -> labels[l]?.let { t -> { ShortcutIcon(t, Modifier.size(rememberGbaTextMetrics(1f).u * 16)) } } },
            ) { pick ->
                if (pick == tk("MOVE UP") || pick == tk("MOVE DOWN")) {
                    s.setHomeShortcuts(moved(places, i, if (pick == tk("MOVE UP")) i - 1 else i + 1)); changed()
                    return@Selector
                }
                val to = labels[pick].orEmpty()
                // One already in another place moves here (each once).
                s.setHomeShortcuts(places.mapIndexed { j, old -> if (j == i) to else if (to.isNotEmpty() && old == to) "" else old })
                changed()
            })
        }
    }
    return listOf(groupTitle(tk("CARDS"))) + cards + listOf(groupTitle(tk("SHORTCUTS"))) + shortcuts +
        SettingRow(tk("RESET TO DEFAULTS"), null) {
            // A tap too quick to take back: it asks first, like GAME BUTTONS' and HOTKEYS'.
            ask(Confirm(tk("RESET HOME TAB?"), tr("The cards and shortcuts go back to how they were at first."), tk("RESET")) {
                s.setHomeCards(home.DEFAULT_CARDS); s.setHomeShortcuts(home.DEFAULT_SHORTCUTS); changed()
            })
        }
}

private fun barCount(s: CompanionSettings, available: List<String>) = s.companionTabs.count { it in available }

/** [list] with its item at [from] moved to [to] (a [RowDrag]'s move). */
private fun <T> moved(list: List<T>, from: Int, to: Int): List<T> =
    if (from !in list.indices || to !in list.indices) list else list.toMutableList().apply { add(to, removeAt(from)) }

/** Saves [tabs] in the player's order (a tab shown goes at the end; TAB BAR's handles move them) and tells the tab bar. */
private fun setTabs(s: CompanionSettings, tabs: List<String>, changed: (List<String>) -> Unit) {
    val ordered = com.pokedaisy.app.companion.HomeTab.first(tabs.distinct().filter { it in COMPANION_TABS })
    s.setCompanionTabs(ordered)
    changed(ordered)
}

private fun autoZoomLabel(m: AutoZoomMode): String = when (m) {
    AutoZoomMode.PULL_IN -> tk("1x")
    AutoZoomMode.KEEP -> tk("KEEP ZOOM")
    AutoZoomMode.NO_EXPAND -> tk("NO EXPAND")
}

/** EXPAND's AUTO ZOOM IN per kind of screen. KEEP ZOOM is left out at 1x, where it and 1x are the same. A host without
 * them ([CompanionSettings.autoZoomScreens] false: a DS game on Android) keeps the one ON / OFF row for text boxes. */
private fun autoZoomRows(
    s: CompanionSettings,
    changed: () -> Unit,
    select: (Selector) -> Unit,
): List<SettingRow> {
    if (s.gameAspect != GameAspect.WIDE || !s.expandExtras) return emptyList()
    if (!s.autoZoomScreens) return listOf(
        SettingRow(tk("AUTO ZOOM IN"), if (s.expandZoomOnText) tk("ON") else tk("OFF"), setting = SharedSetting.AUTO_ZOOM_IN, labelBadge = s.pictureBadge) {
            s.setExpandZoomOnText(!s.expandZoomOnText); changed()
        },
    )
    val modes = AutoZoomMode.entries.filter { it != AutoZoomMode.KEEP || s.zoomLevel > 0 }
    fun row(label: String, mode: AutoZoomMode, set: (AutoZoomMode) -> Unit): SettingRow {
        val shown = if (mode == AutoZoomMode.KEEP && s.zoomLevel <= 0) AutoZoomMode.PULL_IN else mode
        return SettingRow(label, autoZoomLabel(shown), setting = SharedSetting.AUTO_ZOOM_IN) {
            select(Selector(label, modes.map(::autoZoomLabel), autoZoomLabel(shown)) { l ->
                modes.firstOrNull { autoZoomLabel(it) == l }?.let(set)
                changed()
            })
        }
    }
    return listOf(
        row(tk("TEXT / SIGNS"), s.autoZoomText, s::setAutoZoomText),
        row(tk("FULL MENUS"), s.autoZoomMenu, s::setAutoZoomMenu),
        row(tk("BATTLES"), s.autoZoomBattle, s::setAutoZoomBattle),
        row(tk("TITLE / OTHER"), s.autoZoomOther, s::setAutoZoomOther),
    )
}

/** WIDE on a game it doesn't know yet (it shows as ORIGINAL there). */
private fun wideBadge(s: CompanionSettings, aspect: GameAspect): String? = when {
    aspect != GameAspect.WIDE -> null
    !s.wideSupported -> tk("NOT YET")
    else -> tk("BETA")   // still not perfect (the user's call)
}

/** A pick-one list for a multi-choice setting; [options] are display labels. */
private class Selector(
    val title: String,
    val options: List<String>,
    val current: String,
    val badge: (String) -> String? = { null },
    /** PLAYER LOOK's tiles ([PlayerLookPicker]): [options] are OFF then the heroes' names. */
    val tiles: Boolean = false,
    /** A few words above the options ([OptionSelector]'s note), or null. */
    val note: String? = null,
    /** DS LAYOUT's pick-list with its miniatures ([DsLayoutPicker]): [options] are the layouts' labels. */
    val dsLayouts: Boolean = false,
    /** A slider setting's pop-up ([OptionSliderPopup]) instead of a list: its value and slider, read fresh on each change. */
    val slider: (() -> Pair<String, SettingSlider>)? = null,
    /** An option's label in its own font (FONT TYPE), and a picture before it (THEME's colours). */
    val font: (String) -> com.pokedaisy.app.companion.ui.theme.FontChoice? = { null },
    val icon: (String) -> (@androidx.compose.runtime.Composable () -> Unit)? = { null },
    val onPick: (String) -> Unit,
)

/** [readAloudRows]' and [voiceRows]' questions as this screen's own. */
private fun asks(select: (Selector) -> Unit) = RowAsks(
    choose = { title, options, current, icon, onPick -> select(Selector(title, options, current, icon = icon, onPick = onPick)) },
    slide = { title, slider -> select(Selector(title, emptyList(), "", slider = slider) {}) },
)

private class Confirm(val title: String, val message: String, val confirmLabel: String, val action: () -> Unit) {
    /** YES / NO style confirms name their buttons; [onCancel] runs on NO only (BACK just closes it). */
    var cancelLabel: String? = null
    var onCancel: () -> Unit = {}
    var onDismiss: () -> Unit = {}
}

private val blockedSettings = setOf(
    SharedSetting.ZOOM, SharedSetting.AUTO_ZOOM_IN, SharedSetting.LOOK_AROUND,
    SharedSetting.HUD, SharedSetting.BATTLE_BUTTONS, SharedSetting.QUICK_MENU,
)

/** HOME for a game its makers asked PokeDaisy not to read: the emulator's settings only (speed, sound, screen, controls,
 * the app), none of the game's own features. */
private fun withoutGameRows(rows: List<SettingRow>): List<SettingRow> {
    var skipping = false
    return rows.filter { r ->
        if (r.header) skipping = r.requiresGameSupport
        !skipping && r.setting !in blockedSettings
    }
}

/** The pages SETTINGS FOR applies to: the ones holding settings a game can have its own value of. */
private val GAME_SCOPED_PAGES = setOf(Page.HOME, Page.SPEED, Page.DISPLAY, Page.SHADERS, Page.AUTO_ZOOM, Page.ACCESS) + GROUP_PAGES

/**
 * SETTINGS FOR (GameSettings.kt): on HOME, its switch (ALL GAMES / THIS GAME) and RESET THIS GAME at the top of the GAME
 * group; under THIS GAME, only the settings a game can have its own value of (and the pages holding them); and a line
 * under each setting this game already has its own value of.
 */
private fun gameScopedRows(g: GameSettingsControl?, page: Page, rows: List<SettingRow>, flip: () -> Unit, reset: () -> Unit): List<SettingRow> {
    if (g == null || page !in GAME_SCOPED_PAGES || !com.pokedaisy.app.companion.FlaggedFeatures.gameSettings) return rows
    val own = g.overridden
    val thisGame = g.thisGame
    val marked = rows.map { r -> if (!r.header && r.setting in own) r.withSubtitle("Set for this game only") else r }
    val shown = if (!thisGame) marked else {
        val allowed = PerGameSettings.KEYS.keys + PerGameSettings.ALWAYS_PER_GAME + PerGameSettings.PAGES
        // The pages with something for this game on them.
        val labels = allowed.map { it.name.replace("N3DS", "3DS").replace('_', ' ') }.toSet()
        val openers = SETTINGS_PAGES.filterValues { page -> page.any { it in labels } }.keys + QOL_PAGE
        val kept = marked.filter { it.header || it.setting in allowed || it.label in openers || it.label == "CANCEL" }
        kept.filterIndexed { i, r -> !r.header || kept.getOrNull(i + 1)?.header == false }
    }
    if (page != Page.HOME) return shown
    val head = listOfNotNull(
        SettingRow(
            tk("SETTINGS FOR"), if (thisGame) tk("THIS GAME") else tk("ALL GAMES"), setting = SharedSetting.SETTINGS_FOR,
            subtitle = if (thisGame) "What you change here is for this game only" else "What you change here is for every game",
            labelBadge = NewFeatures.badge(NewFeatures.GAME_SETTINGS),
        ) { flip() },
        SettingRow(tk("RESET THIS GAME"), own.size.toString(), subtitle = "Back to the settings every game uses") { reset() }
            .takeIf { own.isNotEmpty() },
    )
    // Into the GAME group (PLAYS AS's), or a GAME group of their own before the first group (after DESCRIPTIONS and
    // GROUP TABS, which come before every group).
    val gameGroup = shown.indexOfFirst { it.header && it.label == "GAME" }
    if (gameGroup >= 0) return shown.take(gameGroup + 1) + head + shown.drop(gameGroup + 1)
    val firstGroup = shown.indexOfFirst { it.header }.let { if (it < 0) shown.size else it }
    return shown.take(firstGroup) + groupTitle(tk("GAME")) + head + shown.drop(firstGroup)
}

/** N/A rows whose own line already says why (a core, a look's cart, a clock nobody set). */
private val OWN_REASONS = setOf(
    "PLAYER LOOK", "RIVAL LOOK", "FOLLOWER", "DS RESOLUTION", "DS CPU BOOST", "DS 60 FPS", "BATTLE ZOOM", "GAME CLOCK", "SMOOTHING",
)

/** [rows] with the reason under each N/A one in place of what the setting does ([com.pokedaisy.app.companion.data.Support.whyNot]). */
internal fun withReasons(rows: List<SettingRow>, s: CompanionSettings?): List<SettingRow> = if (s == null) rows else rows.map { r ->
    if (r.value != tk("N/A") || r.alwaysSubtitle || r.label in OWN_REASONS) return@map r
    val game = com.pokedaisy.app.companion.data.activeGame
    val label = if (r.setting == SharedSetting.SCENE_SPEEDS) "SCENE SPEEDS" else r.label
    com.pokedaisy.app.companion.data.Support.whyNot(label, game, game?.displayName(), s.supportDevice, GameStart.waiting)?.let(r::withSubtitle) ?: r
}

/** [rows] without the settings in [hidden] ([CompanionSettings.notInThisGame]), and without a group title left with
 * nothing under it. */
internal fun withoutRows(rows: List<SettingRow>, hidden: Set<SharedSetting>): List<SettingRow> {
    if (hidden.isEmpty()) return rows
    val out = ArrayList<SettingRow>()
    var title: SettingRow? = null   // a group title waiting for its first kept row
    var lost = false                // ... that has had a row taken from under it
    rows.forEach { r ->
        when {
            r.header -> { title?.takeIf { !lost }?.let(out::add); title = r; lost = false }
            r.setting in hidden -> lost = true
            else -> { title?.let(out::add); title = null; out += r }
        }
    }
    // A title that was empty to begin with stays as it was; one emptied here goes.
    title?.takeIf { !lost }?.let(out::add)
    return out
}

/** [rows] cut to the settings in [shown], with the titles of the groups that still have one. */
internal fun onlyRows(rows: List<SettingRow>, shown: Set<SharedSetting>): List<SettingRow> {
    val kept = rows.filter { it.header || it.setting in shown }
    return kept.filterIndexed { i, r -> !r.header || kept.getOrNull(i + 1)?.header == false }
}

/** WILD PIN's value: OFF, ONE BATTLE or UNTIL UNPINNED. */
private fun wildPinValue(s: CompanionSettings): String = when {
    !s.wildPin -> tk("OFF")
    s.wildPinKeep -> tk("UNTIL UNPINNED")
    else -> tk("ONE BATTLE")
}

private fun homeRows(
    s: CompanionSettings,
    barTabs: Int,
    changed: () -> Unit,
    navigate: (Page) -> Unit,
    select: (Selector) -> Unit,
    askLock: (CoopLockAsk) -> Unit = {},
    levelUpAll: () -> Unit = {},
    clockAsk: (Confirm) -> Unit = {},
    clockSet: (String) -> Unit = {},
): List<SettingRow> {
    fun onOff(on: Boolean) = if (on) tk("ON") else tk("OFF")
    val rateLabels = FF_RATES.map(::rateLabel)
    // MAKEOVER: the game's look from other games (the user's call: its own group, first, only in a game it works in; a
    // plain group title like the others since 2026-11-23, no blue frame or tagline).
    val looks = s.playerLookSupported
    val makeover = if (!looks && !s.dayNightSupported && !s.followerSupported && !s.flyStyleSupported) emptyList() else listOfNotNull(
        groupTitle(tk("MAKEOVER"), requiresGameSupport = true),
        // Another game's hero for the player (PlayerLook.kt: their sprites from the player's own ROM of that game,
        // patched into this one in memory). The heroes' names are the games' own, so they aren't translated.
        if (!looks) null else SettingRow(
            tk("PLAYER LOOK"),
            if (s.playerLooks.isEmpty()) tk("N/A") else s.playerLook?.let { s.playerLookLabel(it) } ?: tk("OFF"), setting = SharedSetting.PLAYER_LOOK,
            enabled = s.playerLooks.isNotEmpty(),
            labelBadge = s.playerLookBadge ?: NewFeatures.badge(NewFeatures.PLAYER_LOOK),
            // No description line; only why it's greyed out.
            subtitle = if (s.playerLooks.isEmpty()) "Needs FireRed, LeafGreen, Ruby, Sapphire or Emerald too" else null,
        ) {
            // Tiles with each hero's sprite (PlayerLookPicker), not a list of names.
            if (s.playerLooks.isNotEmpty()) {
                val off = tk("OFF")
                select(Selector(tk("PLAYER LOOK"), listOf(off) + s.playerLooks, s.playerLook ?: off, tiles = true) { s.setPlayerLook(it.takeIf { l -> l != off }) })
            }
        },
        // The rival of the other gender (Emerald, Ruby, Sapphire) wears the same game's other hero.
        if (looks && s.rivalLookSupported) {
            SettingRow(
                tk("RIVAL LOOK"), if (s.playerLook == null) tk("N/A") else onOff(s.rivalLook), setting = SharedSetting.RIVAL_LOOK, enabled = s.playerLook != null,
                labelBadge = s.rivalLookBadge ?: NewFeatures.badge(NewFeatures.RIVAL_LOOK),
                subtitle = if (s.playerLook == null) "Pick a PLAYER LOOK first" else null,
            ) { if (s.playerLook != null) { s.setRivalLook(!s.rivalLook); changed() } }
        } else null,
        // Another game's dialogue box and letters (TextLook.kt). One style kept: a flip; more: a pick-list.
        if (looks && s.textLooks.isNotEmpty()) {
            val off = tk("OFF")
            SettingRow(
                tk("TEXT LOOK"), s.textLook ?: off, setting = SharedSetting.TEXT_LOOK, labelBadge = s.textLookBadge ?: NewFeatures.badge(NewFeatures.TEXT_LOOK),
            ) {
                if (s.textLooks.size == 1) s.setTextLook(if (s.textLook == null) s.textLooks[0] else null).also { changed() }
                else select(Selector(tk("TEXT LOOK"), listOf(off) + s.textLooks, s.textLook ?: off) { s.setTextLook(it.takeIf { l -> l != off }) })
            }
        } else null,
        // The party's lead walking behind the player (pk_wide.c's follower: a hack's following Pokémon, MonArt; on Crystal,
        // Gold and Silver pk_gb_follow.c with their own party icons).
        if (s.followerSupported) {
            SettingRow(
                tk("FOLLOWER"), if (s.followerReady) onOff(s.follower) else tk("N/A"), setting = SharedSetting.FOLLOWER, enabled = s.followerReady,
                labelBadge = s.followerBadge ?: NewFeatures.badge(
                    when (com.pokedaisy.app.companion.data.activeGame) {
                        com.pokedaisy.app.companion.data.GameKind.CRYSTAL -> NewFeatures.FOLLOWER_CRYSTAL
                        com.pokedaisy.app.companion.data.GameKind.GOLD, com.pokedaisy.app.companion.data.GameKind.SILVER ->
                            NewFeatures.FOLLOWER_GOLD_SILVER
                        com.pokedaisy.app.companion.data.GameKind.RED, com.pokedaisy.app.companion.data.GameKind.BLUE ->
                            NewFeatures.FOLLOWER_RED_BLUE
                        else -> NewFeatures.FOLLOWER
                    },
                ),
                subtitle = if (s.followerReady) null else "Needs a game with following Pokémon too",
            ) { if (s.followerReady) { s.setFollower(!s.follower); changed() } }
        } else null,
        // What FREE FLIGHT and the scenic FLY fly on (FlightVehicle: our own pixel art, the player in its seat).
        if (s.flyStyleSupported) {
            SettingRow(tk("FLY ON"), s.flightVehicle.label, setting = SharedSetting.FLY_ON, labelBadge = s.flightBadge ?: NewFeatures.badge(NewFeatures.FLY_ON)) {
                val all = com.pokedaisy.app.companion.data.FlightVehicle.entries
                select(Selector(tk("FLY ON"), all.map { it.label }, s.flightVehicle.label) { l ->
                    all.firstOrNull { it.label == l }?.let(s::setFlightVehicle)
                })
            }
        } else null,
        // What the player rides in place of the bike (RideOn.kt: our own pixel art in the hero's bike sheets).
        if (s.rideVehicleSupported) {
            SettingRow(tk("RIDE ON"), s.rideVehicle.label, setting = SharedSetting.RIDE_ON, labelBadge = s.rideVehicleBadge ?: NewFeatures.badge(NewFeatures.RIDE_ON)) {
                val all = com.pokedaisy.app.companion.data.RideVehicle.entries
                select(Selector(tk("RIDE ON"), all.map { it.label }, s.rideVehicle.label) { l ->
                    all.firstOrNull { it.label == l }?.let(s::setRideVehicle)
                })
            }
        } else null,
        // The overworld by the device's clock (DayNight.kt): every GBA game but those with their own.
        if (s.dayNightSupported) {
            SettingRow(tk("DAY AND NIGHT"), onOff(s.dayNight), setting = SharedSetting.DAY_AND_NIGHT, labelBadge = s.dayNightBadge) {
                s.setDayNight(!s.dayNight); changed()
            }
        } else null,
    )
    // How this list looks (DESCRIPTIONS, GROUP TABS): first, the user's call.
    return settingsLookRows(changed) + makeover + listOfNotNull(
        groupTitle(tk("FF / SPEED")),
        // On / off - the group's title already says fast-forward.
        SettingRow("FF", onOff(s.ffToggled), setting = SharedSetting.FF, labelBadge = s.playbackBadge) { s.setFfToggled(!s.ffToggled); changed() },
        // While a co-op shared speed rules, every speed row asks the partner (FAST FORWARD TOGETHER) instead.
        SettingRow(tk("FF SPEED"), rateLabel(s.ffMaxSpeed), setting = SharedSetting.FF_SPEED, labelBadge = s.playbackBadge) {
            if (s.coopSpeedRules) return@SettingRow s.openCoopSpeedPicker()
            select(Selector(tk("FF SPEED"), rateLabels, rateLabel(s.ffMaxSpeed)) { s.setFfMaxSpeed(FF_RATES[rateLabels.indexOf(it)]) })
        },
        // The game's own pace, kept per game: slow-motion that stays (0.5x, 0.25x) up to 4x. FF, when on, wins.
        SettingRow(tk("GAME SPEED"), speedLabel(s.gameSpeed), setting = SharedSetting.GAME_SPEED, labelBadge = s.playbackBadge, subtitle = "The pace with FF off, kept per game") {
            if (s.coopSpeedRules) return@SettingRow s.openCoopSpeedPicker()
            val speeds = s.gameSpeeds
            val labels = speeds.map(::speedLabel)
            select(Selector(tk("GAME SPEED"), labels, speedLabel(s.gameSpeed)) { l -> s.setGameSpeed(speeds[labels.indexOf(l)]) })
        },
        // Keeps the last ~20 s; the REWIND HOLD hotkey plays them backwards.
        if (s.rewindSupported) {
            SettingRow(tk("REWIND"), onOff(s.rewind), setting = SharedSetting.REWIND, labelBadge = s.rewindBadge) { s.setRewind(!s.rewind); changed() }
        } else null,
        // SCENE SPEEDS, FF MODE and FF MUSIC: set once and rarely touched, on their own page.
        SettingRow(tk("SPEED OPTIONS"), null, setting = SharedSetting.SPEED_OPTIONS, labelBadge = s.speedOptionsBadge, subtitle = "Scene speeds, FF mode and FF music", opensPage = true) { navigate(Page.SPEED) },
        groupTitle(tk("SOUND")),
        // The game's loudness under the device's own volume (100% = the device's); MUTE GAME keeps it for after.
        SettingRow(tk("GAME VOLUME"), gameVolumeLabel(s.gameVolume), setting = SharedSetting.GAME_VOLUME,
            labelBadge = NewFeatures.badge(NewFeatures.GAME_VOLUME),
            slider = gameVolumeSlider(s.gameVolume) { s.setGameVolume(it); changed() }) {
            // A tap opens it in a pop-up with a bigger bar (the user's call).
            select(Selector(tk("GAME VOLUME"), emptyList(), "", slider = {
                gameVolumeLabel(s.gameVolume) to gameVolumeSlider(s.gameVolume) { s.setGameVolume(it); changed() }
            }) {})
        },
        SettingRow(tk("MUTE GAME"), onOff(s.gameMuted), setting = SharedSetting.MUTE_GAME,
            labelBadge = NewFeatures.badge(NewFeatures.GAME_VOLUME)) { s.setGameMuted(!s.gameMuted); changed() },
        // The game's click as a button turns a dialogue's page: ON = the game's own, OFF = patched out (TextClick.kt).
        SettingRow(tk("TEXT CLICK"), if (s.textClickSupported) onOff(s.textClick) else tk("N/A"), setting = SharedSetting.TEXT_CLICK,
            enabled = s.textClickSupported, labelBadge = NewFeatures.badge(NewFeatures.TEXT_CLICK),
            subtitle = "The game's click on the next page of text") {
            if (s.textClickSupported) { s.setTextClick(!s.textClick); changed() }
        },
        // Equalizer apps and the like on the game's sound (AudioEffects): the game's tracks take it at their next start.
        SettingRow(tk("AUDIO EFFECTS"), onOff(s.audioEffects),
            labelBadge = NewFeatures.badge(NewFeatures.AUDIO_EFFECTS),
            subtitle = "For equalizer apps, on the next start") { s.setAudioEffects(!s.audioEffects); changed() },
        groupTitle(tk("GAMEPLAY"), requiresGameSupport = true),
        // The game's own switch for random encounters (WildEncounters.kt): ON (the game's rate) or OFF.
        SettingRow(tk("WILD ENCOUNTERS"), if (s.wildEncountersSupported) wildEncountersLabel(s.wildEncounters) else tk("N/A"), setting = SharedSetting.WILD_ENCOUNTERS,
            enabled = s.wildEncountersSupported,
            labelBadge = if (com.pokedaisy.app.companion.data.activeGame.isN3ds) NewFeatures.badge(NewFeatures.N3DS_WILD) else s.fieldOptionsBadge) {
            if (s.wildEncountersSupported) { s.setWildEncounters(if (s.wildEncounters == 0) 100 else 0); changed() }
        },
        // A text box's words appear at once, nothing else sped up (InstantText.kt: the game's text routine patched).
        SettingRow(
            tk("INSTANT TEXT"), if (s.instantTextSupported) onOff(s.instantText) else tk("N/A"), setting = SharedSetting.INSTANT_TEXT,
            enabled = s.instantTextSupported, labelBadge = s.gameOptionsBadge ?: NewFeatures.badge(NewFeatures.INSTANT_TEXT),
            subtitle = unlessCoreLacks(s, SharedSetting.INSTANT_TEXT), alwaysSubtitle = SharedSetting.INSTANT_TEXT in s.dsCoreLacks,
        ) {
            if (s.instantTextSupported) { s.setInstantText(!s.instantText); changed() }
        },
        // The companion's FLY: the game's own (CLASSIC) or flown over the field to the town (SCENIC, Flight.kt). Two values: a tap flips it.
        SettingRow(
            tk("FLY STYLE"), if (s.flyStyleSupported) s.flyStyle.label else tk("N/A"), setting = SharedSetting.FLY_STYLE,
            enabled = s.flyStyleSupported, labelBadge = s.flightBadge ?: NewFeatures.badge(NewFeatures.SCENIC_FLY),
            subtitle = if (com.pokedaisy.app.companion.ReduceMotion.on) "Off while REDUCE MOTION is on" else "SCENIC flies you there over the map",
        ) {
            if (s.flyStyleSupported) {
                s.setFlyStyle(if (s.flyStyle == FlyStyle.SCENIC) FlyStyle.CLASSIC else FlyStyle.SCENIC)
                changed()
            }
        },
        // Where FREE FLIGHT and the scenic FLY may go: the maps seen (FlightArea.kt) or anywhere. Two values: a tap flips it.
        SettingRow(
            tk("FLIGHT AREA"), if (s.flyStyleSupported) s.flightArea.label else tk("N/A"), setting = SharedSetting.FLIGHT_AREA,
            enabled = s.flyStyleSupported, labelBadge = s.flightBadge ?: NewFeatures.badge(NewFeatures.FLIGHT_AREA),
            subtitle = if (com.pokedaisy.app.companion.Spoilers.hiding && s.flightArea == FlightAreaMode.ANYWHERE) "Only where you've been while SPOILERS hides" else null,
        ) {
            if (s.flyStyleSupported) {
                s.setFlightArea(if (s.flightArea == FlightAreaMode.SEEN) FlightAreaMode.ANYWHERE else FlightAreaMode.SEEN)
                changed()
            }
        },
        // A TM stays in the bag after it teaches a move, as an HM does (ReusableTms.kt: the ROM's own check patched).
        // A game whose own TMs never run out (ReusableTms.BUILT_IN) shows ON, greyed, and says so.
        SettingRow(
            tk("REUSABLE TMS"),
            when { s.reusableTmsBuiltIn -> tk("ON"); s.reusableTmsSupported -> onOff(s.reusableTms); else -> tk("N/A") }, setting = SharedSetting.REUSABLE_TMS,
            enabled = s.reusableTmsSupported && !s.reusableTmsBuiltIn,
            labelBadge = s.gameOptionsBadge ?: NewFeatures.badge(NewFeatures.REUSABLE_TMS),
            subtitle = if (s.reusableTmsBuiltIn) "This game's TMs never run out" else unlessCoreLacks(s, SharedSetting.REUSABLE_TMS),
            alwaysSubtitle = SharedSetting.REUSABLE_TMS in s.dsCoreLacks,
        ) {
            if (s.reusableTmsSupported) { s.setReusableTms(!s.reusableTms); changed() }
        },
        // A REPEL running low gets another of its kind on top, from the bag (RepelRefill.kt). Two values: a tap flips it.
        SettingRow(
            tk("AUTO REFILL"), if (s.repelRefillSupported) onOff(s.repelRefill) else tk("N/A"), setting = SharedSetting.AUTO_REFILL,
            enabled = s.repelRefillSupported, labelBadge = s.repelRefillBadge ?: NewFeatures.badge(NewFeatures.REPEL_REFILL),
            subtitle = "Another REPEL goes on before one runs out",
        ) {
            if (s.repelRefillSupported) { s.setRepelRefill(!s.repelRefill); changed() }
        },
        // The field moves (a tree, a rock, the water...) with the badge alone: the game's own move check patched to take
        // the first Pokémon when nobody knows the move (HmFree.kt); the companion's FLY and FLASH follow it.
        SettingRow(
            tk("NO HMS NEEDED"), if (s.hmFreeSupported) onOff(s.hmFree) else tk("N/A"), setting = SharedSetting.NO_HMS_NEEDED,
            enabled = s.hmFreeSupported, labelBadge = s.gameplayModifiersBadge ?: NewFeatures.badge(NewFeatures.HM_FREE),
            subtitle = unlessCoreLacks(s, SharedSetting.NO_HMS_NEEDED, "Field moves with the badge alone"),
            alwaysSubtitle = SharedSetting.NO_HMS_NEEDED in s.dsCoreLacks,
        ) {
            if (s.hmFreeSupported) { s.setHmFree(!s.hmFree); changed() }
        },
        // The whole party gains EXP from a win (ExpShare.kt: getexp's sent-out bits set, FULL also its division skipped).
        // Three values: a pick-list.
        SettingRow(
            tk("EXP SHARE"),
            when {
                s.expShareBuiltIn -> tk("ON")
                !s.expShareSupported -> tk("N/A")
                s.expShareGameDivides -> if (s.expShare == com.pokedaisy.app.companion.data.ExpShare.Mode.OFF) tk("OFF") else tk("ON")
                else -> s.expShare.effective(s.expShareModernSupported).label
            },
            setting = SharedSetting.EXP_SHARE,
            enabled = s.expShareSupported && !s.expShareBuiltIn, labelBadge = s.gameplayModifiersBadge ?: NewFeatures.badge(NewFeatures.EXP_SHARE) ?: dpTabsBadge(),
            subtitle = if (s.expShareBuiltIn) "This game shares EXP by itself" else unlessCoreLacks(s, SharedSetting.EXP_SHARE, "The whole party gains EXP from a win"),
            alwaysSubtitle = SharedSetting.EXP_SHARE in s.dsCoreLacks,
        ) {
            if (s.expShareBuiltIn) {
                // Nothing to switch.
            } else if (s.expShareSupported && s.expShareGameDivides) {
                // The game divides the EXP its own way: on or off (ON is stored as SPLIT, the bits alone).
                val on = s.expShare != com.pokedaisy.app.companion.data.ExpShare.Mode.OFF
                select(
                    Selector(tk("EXP SHARE"), listOf(tk("OFF"), tk("ON")), if (on) tk("ON") else tk("OFF"), note = EXP_SHARE_NOTE_GAME) { l ->
                        s.setExpShare(if (l == tk("ON")) com.pokedaisy.app.companion.data.ExpShare.Mode.SPLIT else com.pokedaisy.app.companion.data.ExpShare.Mode.OFF)
                    },
                )
            } else if (s.expShareSupported) {
                val modern = s.expShareModernSupported
                val modes = com.pokedaisy.app.companion.data.ExpShare.Mode.entries.filter { modern || it != com.pokedaisy.app.companion.data.ExpShare.Mode.MODERN }
                select(
                    Selector(tk("EXP SHARE"), modes.map { it.label }, s.expShare.effective(modern).label, note = if (modern) EXP_SHARE_NOTE_MODERN else EXP_SHARE_NOTE) { l ->
                        modes.firstOrNull { it.label == l }?.let(s::setExpShare)
                    },
                )
            }
        },
        // No Pokémon past the next boss's top level (LevelCap.kt: getexp's two level-100 checks patched to the cap); the
        // value shows the cap now. Two values: a tap flips it.
        SettingRow(
            tk("LEVEL CAP"),
            when {
                !s.levelCapSupported -> tk("N/A")
                !s.levelCap -> tk("OFF")
                else -> s.levelCapLevel?.let { tr("LV {0}", it) } ?: tk("ON")
            }, setting = SharedSetting.LEVEL_CAP,
            enabled = s.levelCapSupported, labelBadge = s.gameplayModifiersBadge ?: NewFeatures.badge(NewFeatures.LEVEL_CAP),
            subtitle = unlessCoreLacks(s, SharedSetting.LEVEL_CAP, "Stops at the next boss's top level"),
            alwaysSubtitle = SharedSetting.LEVEL_CAP in s.dsCoreLacks,
        ) {
            if (s.levelCapSupported) { s.setLevelCap(!s.levelCap); changed() }
        },
        // A Pokémon that evolves by trading evolves from its summary, through the game's own evolution (TradeEvolution.kt).
        SettingRow(
            tk("TRADE EVOS"), if (s.tradeEvolutionsSupported) onOff(s.tradeEvolutions) else tk("N/A"), setting = SharedSetting.TRADE_EVOS,
            enabled = s.tradeEvolutionsSupported, labelBadge = s.tradeEvolutionsBadge,
            subtitle = unlessCoreLacks(s, SharedSetting.TRADE_EVOS, "Press EVOLVE on its page in your party, no trade needed"),
            alwaysSubtitle = SharedSetting.TRADE_EVOS in s.dsCoreLacks,
        ) {
            if (s.tradeEvolutionsSupported) { s.setTradeEvolutions(!s.tradeEvolutions); changed() }
        },
        // An Egg's summary gets HATCH: it hatches on the next step, the game's own hatch (QuickHatch.kt).
        SettingRow(
            tk("QUICK HATCH"), if (s.quickHatchSupported) onOff(s.quickHatch) else tk("N/A"), setting = SharedSetting.QUICK_HATCH,
            enabled = s.quickHatchSupported, labelBadge = NewFeatures.badge(
                when {
                    com.pokedaisy.app.companion.data.activeGame.isGen2 -> NewFeatures.QUICK_HATCH_GEN2
                    com.pokedaisy.app.companion.data.activeGame.isN3ds -> NewFeatures.N3DS_HATCH
                    else -> NewFeatures.QUICK_HATCH
                },
            ),
            subtitle = "Press HATCH on an Egg's page, then take a step",
        ) {
            if (s.quickHatchSupported) { s.setQuickHatch(!s.quickHatch); changed() }
        },
        // A PIN on GUIDE > HERE's and the HUD's wild rows (grass, surf, rock smash, rods): the next wild one that way is the pick (WildPin.kt). OFF hides them.
        SettingRow(
            tk("WILD PIN"), if (!s.wildPinSupported) tk("N/A") else wildPinValue(s), setting = SharedSetting.WILD_PIN, enabled = s.wildPinSupported,
            labelBadge = NewFeatures.badge(NewFeatures.WILD_PIN_KEEP) ?: NewFeatures.badge(NewFeatures.WILD_PIN), subtitle = "Pick the next wild POKéMON from HERE",
        ) {
            // OFF hides every PIN; ONE BATTLE is a pin's one encounter; UNTIL UNPINNED puts it back after each battle (WildPins.observe).
            if (s.wildPinSupported) select(
                Selector(tk("WILD PIN"), listOf(tk("OFF"), tk("ONE BATTLE"), tk("UNTIL UNPINNED")), wildPinValue(s)) { l ->
                    s.setWildPin(l != tk("OFF"))
                    if (l != tk("OFF")) s.setWildPinKeep(l == tk("UNTIL UNPINNED"))
                },
            )
        },
        // HeartGold / SoulSilver: the other version's wild Pokémon too, half the time (Gen4World.otherVersionSlots). Only there.
        if (s.otherVersionSupported) SettingRow(
            tk("OTHER VERSION"), onOff(s.otherVersion), labelBadge = NewFeatures.badge(NewFeatures.OTHER_VERSION),
            subtitle = "The other version's wild POKéMON too",
        ) { s.setOtherVersion(!s.otherVersion); changed() } else null,
        // The whole party and PC brought up to one level (LevelUpAll.kt), only in a game whose records it knows.
        if (s.levelUpAllSupported) SettingRow(
            tk("LEVEL UP ALL"), null, setting = SharedSetting.LEVEL_UP_ALL, labelBadge = NewFeatures.badge(NewFeatures.LEVEL_UP_ALL),
            subtitle = "Bring your party and PC up to one level",
        ) { levelUpAll() } else null,
        // A new wild foe made shiny at these odds before its battle draws it, and in the retail GBA games a starter or a
        // gift as it lands in the party (ShinyOdds.kt; the versions it knows by hash).
        SettingRow(
            tk("SHINY ODDS"), if (s.shinyOddsSupported) shinyOddsLabel(s.shinyOdds) else tk("N/A"), setting = SharedSetting.SHINY_ODDS,
            enabled = s.shinyOddsSupported, labelBadge = s.shinyOddsBadge ?: NewFeatures.badge(NewFeatures.MORE_SHINY_ODDS),
        ) {
            if (s.shinyOddsSupported) {
                val odds = s.shinyOddsChoices
                val labels = odds.map(::shinyOddsLabel)
                select(
                    Selector(tk("SHINY ODDS"), labels, shinyOddsLabel(s.shinyOdds),
                        note = if (s.shinyOddsPausesAchievements) SHINY_ODDS_NOTE else SHINY_ODDS_CHECKER_NOTE) { l ->
                        s.setShinyOdds(odds[labels.indexOf(l)])
                    },
                )
            }
        },
        // The game's beep with HP in the red, and poison's damage while walking: ON = the game's own, OFF = patched out
        // (QuietPatches.kt). Two values: a tap flips them.
        SettingRow(
            tk("LOW HP BEEP"), if (s.lowHpBeepSupported) onOff(s.lowHpBeep) else tk("N/A"), setting = SharedSetting.LOW_HP_BEEP,
            enabled = s.lowHpBeepSupported, labelBadge = s.lowHpBeepBadge ?: NewFeatures.badge(NewFeatures.LOW_HP_BEEP),
        ) {
            if (s.lowHpBeepSupported) { s.setLowHpBeep(!s.lowHpBeep); changed() }
        },
        // A Game Boy game: B held while walking moves at the bike's speed (GbGamePatches' RUNNING SHOES).
        SettingRow(
            tk("RUNNING SHOES"), if (s.runningShoesSupported) onOff(s.runningShoes) else tk("N/A"), setting = SharedSetting.RUNNING_SHOES,
            enabled = s.runningShoesSupported, labelBadge = NewFeatures.badge(NewFeatures.RUNNING_SHOES),
            subtitle = "Hold B to run while you walk",
        ) {
            if (s.runningShoesSupported) { s.setRunningShoes(!s.runningShoes); changed() }
        }.takeIf { com.pokedaisy.app.companion.data.activeGame.isGameBoyGame },
        SettingRow(
            tk("FIELD POISON"), if (s.fieldPoisonSupported) onOff(s.fieldPoison) else tk("N/A"), setting = SharedSetting.FIELD_POISON,
            enabled = s.fieldPoisonSupported, labelBadge = s.fieldPoisonBadge ?: NewFeatures.badge(NewFeatures.FIELD_POISON),
            subtitle = unlessCoreLacks(s, SharedSetting.FIELD_POISON, "Poison hurts while you walk"),
            alwaysSubtitle = SharedSetting.FIELD_POISON in s.dsCoreLacks,
        ) {
            if (s.fieldPoisonSupported) { s.setFieldPoison(!s.fieldPoison); changed() }
        },
        // ALWAYS CATCH: every ball thrown at a wild Pokémon catches it (AlwaysCatch.kt). Two values: a tap flips them. Off in a
        // Nuzlocke run, like UNDO TURN (GameOptions leaves the patch out meanwhile).
        SettingRow(
            tk("ALWAYS CATCH"), when {
                !s.alwaysCatchSupported -> tk("N/A")
                Nuzlocke.on -> tk("OFF IN A NUZLOCKE RUN")
                else -> onOff(s.alwaysCatch)
            }, setting = SharedSetting.ALWAYS_CATCH,
            enabled = s.alwaysCatchSupported && !Nuzlocke.on, labelBadge = NewFeatures.badge(NewFeatures.ALWAYS_CATCH),
            subtitle = "Every ball catches a wild POKéMON",
        ) {
            if (s.alwaysCatchSupported && !Nuzlocke.on) { s.setAlwaysCatch(!s.alwaysCatch); changed() }
        },
        // GAME CLOCK: the game's clock moved to a time of day (and Gen 5's season), kept per game (GameClock.kt).
        s.takeIf { it.hasGameClock }?.let {
            val off = s.gameClockOff
            val times = com.pokedaisy.app.companion.data.GameClock.Time.entries
            val current = tk(com.pokedaisy.app.companion.data.GameClock.Time.of(s.gameClock).label)
            SettingRow(
                tk("GAME CLOCK"), if (off == null) current else tk("N/A"), enabled = off == null,
                labelBadge = NewFeatures.badge(NewFeatures.GAME_CLOCK), subtitle = off ?: "The game's time of day, for this game",
                alwaysSubtitle = off != null,
            ) {
                if (off == null) select(Selector(tk("GAME CLOCK"), times.map { tk(it.label) }, current) { l ->
                    times.firstOrNull { tk(it.label) == l }?.let { s.setGameClock(it.id) }
                    changed()
                })
            }
        },
        // SET CLOCK: Gold / Silver / Crystal's own day and time put right (Gen2Clock).
        s.takeIf { it.clockSettable }?.let {
            SettingRow(tk("SET CLOCK"), null, labelBadge = NewFeatures.badge(NewFeatures.SET_CLOCK), subtitle = "The game's day and time from this device") {
                clockAsk(Confirm(tk("SET CLOCK?"), tr("The game's day and time become your device's. Your save is backed up first."), tk("SET CLOCK")) {
                    s.setClockFromDevice { result ->
                        clockSet(clockMessage(result))
                        changed()
                    }
                })
            }
        },
        s.takeIf { it.hasGameClock && it.gameSeasons && it.gameClockOff == null }?.let {
            val seasons = com.pokedaisy.app.companion.data.GameClock.Season.entries
            val current = tk(com.pokedaisy.app.companion.data.GameClock.Season.of(s.gameSeason).label)
            SettingRow(tk("SEASON"), current, labelBadge = NewFeatures.badge(NewFeatures.GAME_CLOCK), subtitle = "The game's season, for this game") {
                select(Selector(tk("SEASON"), seasons.map { tk(it.label) }, current) { l ->
                    seasons.firstOrNull { tk(it.label) == l }?.let { s.setGameSeason(it.id) }
                    changed()
                })
            }
        },
        // A rod always bites with one round of dots (EasyFishing.kt).
        SettingRow(
            tk("EASY FISHING"), if (s.easyFishingSupported) onOff(s.easyFishing) else tk("N/A"), setting = SharedSetting.EASY_FISHING,
            enabled = s.easyFishingSupported, labelBadge = NewFeatures.badge(NewFeatures.EASY_FISHING),
            subtitle = "A rod always bites, one press reels in",
        ) {
            if (s.easyFishingSupported) { s.setEasyFishing(!s.easyFishing); changed() }
        },
        // The island off Route 130 always there (MirageIsland.kt): its check always answers yes. Pauses achievements.
        SettingRow(
            tk("MIRAGE ISLAND"), if (s.mirageIslandSupported) onOff(s.mirageIsland) else tk("N/A"), setting = SharedSetting.MIRAGE_ISLAND,
            enabled = s.mirageIslandSupported, labelBadge = NewFeatures.badge(NewFeatures.MIRAGE_ISLAND),
            subtitle = "The island off Route 130 is always there",
        ) {
            if (s.mirageIslandSupported) { s.setMirageIsland(!s.mirageIsland); changed() }
        },
        // A catch, a gift and a hatched egg keep their own name, unasked (SkipNicknames.kt).
        SettingRow(
            tk("SKIP NICKNAMES"), if (s.skipNicknamesSupported) onOff(s.skipNicknames) else tk("N/A"), setting = SharedSetting.SKIP_NICKNAMES,
            enabled = s.skipNicknamesSupported, labelBadge = NewFeatures.badge(NewFeatures.SKIP_NICKNAMES),
            subtitle = "The game doesn't ask for a nickname",
        ) {
            if (s.skipNicknamesSupported) { s.setSkipNicknames(!s.skipNicknames); changed() }
        },
        // A state as each trainer battle starts; after a loss the card asks to go back to it (BattleRetryAsk).
        SettingRow(
            tk("BOSS RETRY"), onOff(s.battleRetry), setting = SharedSetting.BOSS_RETRY,
            labelBadge = s.battleRetryBadge ?: NewFeatures.badge(NewFeatures.BOSS_RETRY), subtitle = "Lost a trainer battle? Try it again",
        ) {
            s.setBattleRetry(!s.battleRetry); changed()
        },
        // A state as each turn of a single battle starts; the BATTLE tab's UNDO TURN goes back to one (GameBattleUndo).
        SettingRow(
            tk("UNDO TURN"), when {
                !s.battleUndoSupported -> tk("N/A")
                Nuzlocke.on -> tk("OFF IN A NUZLOCKE RUN")
                else -> onOff(s.battleUndo)
            }, setting = SharedSetting.UNDO_TURN,
            enabled = s.battleUndoSupported && !Nuzlocke.on, labelBadge = s.battleUndoBadge ?: NewFeatures.badge(NewFeatures.UNDO_TURN),
            subtitle = "Take back a turn of a battle",
        ) {
            if (s.battleUndoSupported && !Nuzlocke.on) { s.setBattleUndo(!s.battleUndo); changed() }
        },
        // A shiny wild foe said out loud, FF and turbo stopped (ShinyHunt.kt); the subtitle counts the hunt's wild battles.
        SettingRow(
            tk("SHINY ALERT"), if (s.shinyAlertSupported) onOff(s.shinyAlert) else tk("N/A"), setting = SharedSetting.SHINY_ALERT,
            enabled = s.shinyAlertSupported, labelBadge = s.shinyAlertBadge ?: NewFeatures.badge(NewFeatures.SHINY_ALERT),
            subtitle = if (s.shinyAlertSupported && s.shinyAlert) tr("{0} wild battles since the last shiny", s.shinyHuntCount)
                else "Stops FF when a shiny shows up",
        ) {
            if (s.shinyAlertSupported) { s.setShinyAlert(!s.shinyAlert); changed() }
        },
        // A wild foe the Pokédex hasn't caught named on the game screen (UncaughtAlert.kt); the game isn't stopped.
        SettingRow(
            tk("UNCAUGHT ALERT"), if (s.uncaughtAlertSupported) onOff(s.uncaughtAlert) else tk("N/A"), setting = SharedSetting.UNCAUGHT_ALERT,
            enabled = s.uncaughtAlertSupported, labelBadge = NewFeatures.badge(NewFeatures.UNCAUGHT_ALERT),
            subtitle = "Says so when one you haven't caught shows up",
        ) {
            if (s.uncaughtAlertSupported) { s.setUncaughtAlert(!s.uncaughtAlert); changed() }
        },
        // The NUZLOCKE tab and its tracker for this game (Nuzlocke.kt): first encounter per area, fainted = out of the run.
        SettingRow(
            tk("NUZLOCKE"), if (s.nuzlockeSupported) onOff(s.nuzlocke) else tk("N/A"), setting = SharedSetting.NUZLOCKE, enabled = s.nuzlockeSupported,
            labelBadge = s.nuzlockeBadge ?: NewFeatures.badge(NewFeatures.NUZLOCKE),
            subtitle = tk("Track a run: one catch per area, a faint is final"),
        ) {
            if (s.nuzlockeSupported) { s.setNuzlocke(!s.nuzlocke); changed() }
        },
        // B held for the player while walking on the field; holding it walks. Never on a bike or in a menu.
        // A game that runs by itself (gameRunsByItself) shows ON, greyed, and says so: flipping B there would walk.
        SettingRow(
            tk("AUTO-RUN"),
            when { s.autoRunBuiltIn -> tk("ON"); s.fieldReadable -> onOff(s.autoRun); else -> tk("N/A") }, setting = SharedSetting.AUTO_RUN,
            enabled = s.fieldReadable && !s.autoRunBuiltIn, labelBadge = s.fieldOptionsBadge,
            subtitle = if (s.autoRunBuiltIn) "This game has its own auto-run" else null,
        ) { if (s.fieldReadable) { s.setAutoRun(!s.autoRun); changed() } },
        // Every map lets the player run (buildings too); FireRed / Emerald engines.
        SettingRow(tk("RUN INDOORS"), if (s.runIndoorsSupported) onOff(s.runIndoors) else tk("N/A"), setting = SharedSetting.RUN_INDOORS, enabled = s.runIndoorsSupported, labelBadge = s.fieldOptionsBadge) { if (s.runIndoorsSupported) { s.setRunIndoors(!s.runIndoors); changed() } },
        // This game's cheats on / off (the codes are typed or imported in the top screen's Settings).
        SettingRow(tk("CHEATS"), cheatsValue(s), setting = SharedSetting.CHEATS, labelBadge = s.cheatsBadge, opensPage = true) { navigate(Page.CHEATS) },
        groupTitle(tk("SCREEN")),
        // The game at the GBA's 3:2, stretched to fill the top screen, or WIDE (the overworld drawn past
        // its edges); WIDE is tagged BETA, or NOT YET on a game it doesn't know (which shows it as ORIGINAL).
        // A blocked game has no EXPAND: ORIGINAL or STRETCH, a saved EXPAND reading as ORIGINAL (what it plays as).
        run {
            val aspect = if (s.gameBlocked && s.gameAspect == GameAspect.WIDE) GameAspect.ORIGINAL else s.gameAspect
            SettingRow(tk("ASPECT"), aspectLabel(aspect), if (s.gameBlocked) null else wideBadge(s, aspect), setting = SharedSetting.ASPECT, subtitle = "Original shape, stretched, or more of the map", labelBadge = s.pictureBadge) {
                val aspects = GameAspect.entries.filter { !s.gameBlocked || it != GameAspect.WIDE }
                select(
                    Selector(
                        tk("ASPECT"), aspects.map { it.label }, aspect.label,
                        badge = { l -> wideBadge(s, aspects.first { it.label == l }) },
                    ) { l -> s.setGameAspect(aspects.first { it.label == l }) },
                )
            }
        },
        // EXPAND only: the zoom step from a list, for a device with no right stick (R3 is the ZOOM hotkey).
        s.zoomSteps.takeIf { s.gameAspect == GameAspect.WIDE && s.expandExtras && it.size > 1 }?.let { steps ->
            val labels = steps.map(::zoomLabel)
            val now = labels.getOrElse(s.zoomLevel) { labels[0] }
            SettingRow(
                tk("ZOOM"), now, setting = SharedSetting.ZOOM, subtitle = "How much of the map you see",
                labelBadge = s.pictureBadge ?: NewFeatures.badge(NewFeatures.ZOOM_SETTING),
            ) { select(Selector(tk("ZOOM"), labels, now) { l -> s.setZoomLevel(labels.indexOf(l)); changed() }) }
        },
        // SIDE BARS: beside a game that doesn't fill the screen (the pictures are picked on the top screen, MY LOOK).
        com.pokedaisy.app.companion.ui.theme.CustomLook.let { look ->
            val now = look.sideBars
            SettingRow(tk("SIDE BARS"), tk(now.label), setting = SharedSetting.SIDE_BARS, subtitle = "The black bars beside the game when it doesn't fill the screen", alwaysSubtitle = true,
                labelBadge = NewFeatures.badge(NewFeatures.SIDE_BARS)) {
                val choices = com.pokedaisy.app.companion.ui.theme.SideBars.entries
                select(Selector(tk("SIDE BARS"), choices.map { it.label }, now.label) { l ->
                    choices.firstOrNull { it.label == l }?.let(look::changeSideBars)
                    changed()
                })
            }
        },
        // EXPAND only: what text boxes, menus, battles and other screens do with the player's ZOOM step.
        // A page of their own (the user's call, 2026-12-20), but for the one row of a host that can't tell the screens apart.
        *(if (s.autoZoomScreens) listOfNotNull(
            SettingRow(tk("AUTO ZOOM"), null, setting = SharedSetting.AUTO_ZOOM_IN, subtitle = AUTO_ZOOM_SAYS, opensPage = true,
                labelBadge = s.pictureBadge ?: NewFeatures.badge(NewFeatures.AUTO_ZOOM_SCREENS)) { navigate(Page.AUTO_ZOOM) }
                .takeIf { s.gameAspect == GameAspect.WIDE && s.expandExtras },
        ) else autoZoomRows(s, changed, select)).toTypedArray(),
        // EXPAND only: the game's menu screens wide too, or (off, the default) plain bars beside them.
        SettingRow(tk("EXPAND MENUS"), onOff(s.expandMenus), subtitle = "Off: plain bars beside the game's menus",
            labelBadge = NewFeatures.badge(NewFeatures.EXPAND_MENUS)) { s.setExpandMenus(!s.expandMenus); changed() }
            .takeIf { s.gameAspect == GameAspect.WIDE && s.expandExtras && s.expandMenusOffered },
        // EXPAND only: the right stick moves the view.
        SettingRow(
            tk("LOOK AROUND"), onOff(s.lookAround), setting = SharedSetting.LOOK_AROUND, subtitle = "The right stick moves the view",
            labelBadge = s.pictureBadge ?: NewFeatures.badge(NewFeatures.LOOK_AROUND),
        ) { s.setLookAround(!s.lookAround); changed() }
            .takeIf { s.gameAspect == GameAspect.WIDE && s.expandExtras },
        // A DS game: which emulator runs it (melonDS, or DSperate for weak devices); taken at the game's next start.
        s.dsCore?.let { core ->
            val now = core.valueLabel()
            val pending = core.runs() != s.dsCoreRunning
            SettingRow(
                tk("DS CORE"), now, setting = SharedSetting.DS_CORE, labelBadge = NewFeatures.badge(NewFeatures.DS_CORE_BANANADS),
                subtitle = if (pending) "Takes effect when the game restarts" else "DSPERATE runs on weaker devices",
            ) {
                select(Selector(tk("DS CORE"), DsCore.offered().map { it.label }, core.label) { l ->
                    s.setDsCore(DsCore.offered().first { it.label == l }); changed()
                })
            }
        },
        // A DS game: its 3D at 2x to 8x the DS's own on the GPU, or ORIGINAL (the CPU's, pixel for pixel). melonDS only.
        s.dsResolution?.let { scale ->
            val can = s.dsGpuAvailable && DsCore.hasResolution(s.dsCoreRunning)
            SettingRow(
                tk("DS RESOLUTION"), if (can) dsResolutionLabel(scale) else tk("N/A"), setting = SharedSetting.DS_RESOLUTION, enabled = can,
                labelBadge = NewFeatures.badge(NewFeatures.DS_RESOLUTION),
                subtitle = if (!DsCore.hasResolution(s.dsCoreRunning)) DsCore.unavailableOn(s.dsCoreRunning) else if (!can) NO_GPU else null,
            ) {
                if (!can) return@SettingRow
                val labels = dsResolutionLabels()
                select(Selector(tk("DS RESOLUTION"), labels, dsResolutionLabel(scale)) { l -> s.setDsResolution(labels.indexOf(l) + 1); changed() })
            }
        },
        // A 3DS game: drawn at 1x to 5x the console's own 400 x 240 (Azahar's resolution factor), taken at once.
        s.n3dsResolution?.let { scale ->
            SettingRow(
                tk("3DS RESOLUTION"), dsResolutionLabel(scale), setting = SharedSetting.N3DS_RESOLUTION,
                labelBadge = NewFeatures.badge(NewFeatures.N3DS_RESOLUTION),
                subtitle = "Lower it if a 3DS game runs slow",
            ) {
                val labels = n3dsResolutionLabels()
                select(Selector(tk("3DS RESOLUTION"), labels, dsResolutionLabel(scale)) { l -> s.setN3dsResolution(labels.indexOf(l) + 1); changed() })
            }
        },
        // A 3DS game: which build of Azahar runs it (AZAHAR RF, for Adreno GPUs, only where it can run); taken at the
        // game's next start.
        s.n3dsCore?.let { core ->
            val pending = core.runs() != s.n3dsCoreRunning
            SettingRow(
                tk("3DS CORE"), core.label, setting = SharedSetting.N3DS_CORE, labelBadge = NewFeatures.badge(NewFeatures.N3DS_CORE_RF),
                subtitle = if (pending) "Takes effect when the game restarts" else "AZAHAR RF is made for Adreno GPUs",
            ) {
                select(Selector(tk("3DS CORE"), N3dsCore.offered().map { it.label }, core.label) { l ->
                    s.setN3dsCore(N3dsCore.offered().first { it.label == l }); changed()
                })
            }
        },
        // A DS game: its CPU at twice the DS's clock, so the game's own slow frames go (HeartGold walking).
        s.dsCpuBoost?.let { on ->
            SettingRow(
                tk("DS CPU BOOST"), onOff(on), setting = SharedSetting.DS_CPU_BOOST,
                labelBadge = s.dsCpuBoostBadge ?: NewFeatures.badge(NewFeatures.DS_CPU_BOOST),
                subtitle = "Fewer slowdowns in DS games",
            ) { s.setDsCpuBoost(!on); changed() }
        },
        // A DS game: its 30 fps 3D with an in-between scene every other frame. melonDS and DSperate.
        s.dsSmooth?.let { on ->
            val can = DsCore.smooths(s.dsCoreRunning)
            SettingRow(
                tk("DS 60 FPS"), if (can) onOff(on) else tk("N/A"), setting = SharedSetting.DS_SMOOTH, enabled = can,
                labelBadge = NewFeatures.badge(NewFeatures.DS_SMOOTH),
                subtitle = if (!can) DsCore.unavailableOn(s.dsCoreRunning) else "Smoother 3D in DS games",
            ) { if (can) { s.setDsSmooth(!on); changed() } }
        },
        // A DS or 3DS game: a battle's 3D further back, the boxes and menus as they are (DS: Black, White and their sequels).
        s.battleZoom?.let { percent ->
            val why = s.battleZoomWhy
            SettingRow(
                tk("BATTLE ZOOM"), if (why == null) BattleZoom.label(percent) else tk("N/A"), setting = SharedSetting.BATTLE_ZOOM,
                enabled = why == null, labelBadge = s.battleZoomBadge ?: NewFeatures.badge(NewFeatures.BATTLE_ZOOM),
                subtitle = why ?: "Battles seen from further back",
            ) {
                if (why != null) return@SettingRow
                select(Selector(tk("BATTLE ZOOM"), BattleZoom.labels(), BattleZoom.label(percent)) { l -> s.setBattleZoom(BattleZoom.fromLabel(l)); changed() })
            }
        },
        // A DS game on two screens: its touch screen at its 4:3 with the COMPANION bar, or stretched over the second display.
        s.dsTouchPlace?.let { place ->
            SettingRow(
                tk("DS TOUCH SCREEN"), place.label, labelBadge = NewFeatures.badge(NewFeatures.DS_TOUCH_PLACE),
                subtitle = "The touch screen on your second screen",
            ) {
                select(Selector(tk("DS TOUCH SCREEN"), com.pokedaisy.app.companion.DsTouchPlace.entries.map { it.label }, place.label) { l ->
                    s.setDsTouchPlace(com.pokedaisy.app.companion.DsTouchPlace.entries.first { it.label == l }); changed()
                })
            }
        },
        // A DS game on one screen held sideways: where its two screens go (DsLayout), picked from miniatures.
        s.dsLayout?.let { layout ->
            SettingRow(
                tk("DS LAYOUT"), layout.label, setting = SharedSetting.DS_LAYOUT, labelBadge = s.dsLayoutBadge ?: NewFeatures.badge(NewFeatures.DS_LAYOUT),
                subtitle = "Where a DS game's two screens go",
            ) {
                select(Selector(tk("DS LAYOUT"), com.pokedaisy.app.companion.DsLayout.entries.map { it.label }, layout.label, dsLayouts = true) { l ->
                    s.setDsLayout(com.pokedaisy.app.companion.DsLayout.entries.first { it.label == l })
                })
            }
        },
        // The frame round that touch screen (and a menu page's two screens).
        s.dsBorder?.let { on ->
            SettingRow(
                tk("TOUCH SCREEN BORDER"), onOff(on), setting = SharedSetting.DS_BORDER,
                labelBadge = NewFeatures.badge(NewFeatures.DS_BORDER), subtitle = "The frame around the touch screen over the game",
            ) { s.setDsBorder(!on); changed() }
        },
        // The party, a minimap, the balls and BAG / WILD over the game on the field: its own page (layout, look, size, parts).
        SettingRow(tk("HUD"), onOff(s.fieldHud), setting = SharedSetting.HUD, labelBadge = s.fieldHudBadge ?: NewFeatures.badge(NewFeatures.HUD), opensPage = true, subtitle = if (s.fieldHudNotHere) "Unavailable in this game" else "Party, minimap and bag over the game") { navigate(Page.FIELD_HUD) },
        // Two screens: the game's own FIGHT / BAG and move menus off its screen, the companion's buttons pick.
        s.hideBattleMenu?.let { hide ->
            SettingRow(
                tk("HIDE BATTLE MENU"), onOff(hide), setting = SharedSetting.HIDE_BATTLE_MENU, subtitle = "Pick from the companion, not the game",
                labelBadge = NewFeatures.badge(NewFeatures.HIDE_BATTLE_MENU),
            ) { s.setHideBattleMenu(!hide); changed() }
        },
        // People's words in another font over the game's dialogue box (DialogueFont; behind its flag).
        s.dialogueFont?.let { now ->
            SettingRow(
                tk("GAME FONT"), if (s.dialogueFontSupported) now.label else tk("N/A"), enabled = s.dialogueFontSupported,
                subtitle = if (s.dialogueFontSupported) "The letters on the game's screens" else "Unavailable in this game",
                labelBadge = NewFeatures.badge(NewFeatures.DIALOGUE_FONT),
            ) {
                if (s.dialogueFontSupported) select(Selector(tk("GAME FONT"), com.pokedaisy.app.companion.GameFonts.menu().map { it.label }, now.label, font = ::gameFontDrawnIn) { l ->
                    s.setDialogueFont(com.pokedaisy.app.companion.GameFonts.labelled(l))
                    changed()
                })
            }
        },
        s.textColorPrefs?.let { p -> textColorsRow(p, s.dialogueFontSupported) { navigate(Page.TEXT_COLORS) } },
        *s.voice?.let { v -> readAloudRows(v, s.readAloudSupported, asks(select), { navigate(Page.VOICE) }, changed).toTypedArray() }.orEmpty(),
        // One screen: FIGHT, POKéMON and RUN in the room beside a battle (BattleButtons).
        SettingRow(
            tk("BATTLE BUTTONS"), onOff(s.battleButtons), setting = SharedSetting.BATTLE_BUTTONS, subtitle = "FIGHT, POKéMON and RUN beside a battle",
            labelBadge = s.battleButtonsBadge ?: NewFeatures.badge(NewFeatures.BATTLE_BUTTONS),
        ) { s.setBattleButtons(!s.battleButtons); changed() }.takeIf { !s.usesSecondScreen },
        // STATUS BAR, SHADERS, OVERLAY (and an upright phone's COMPANION): on their own page.
        SettingRow(tk("DISPLAY OPTIONS"), null, setting = SharedSetting.DISPLAY_OPTIONS, subtitle = "Status bar, shaders, overlay", opensPage = true) { navigate(Page.DISPLAY) },
        // One screen sideways: a window in the middle over the game, or the side panel (this companion switches at once).
        s.companionWindow?.let { window ->
            SettingRow(
                tk("COMPANION VIEW"), companionViewLabel(window), setting = SharedSetting.COMPANION_VIEW,
                labelBadge = s.companionViewBadge, subtitle = "A window over the game, or a side panel",
            ) { s.setCompanionWindow(!window); changed() }
        },
        // The companion in a browser on the same network (Android).
        *webCompanionRows().toTypedArray(),
        // A foldable: OFF, HALF-OPEN, or ALWAYS.
        s.foldMode?.let { mode ->
            foldLayoutRow(mode, { title, choices, current, onPick -> select(Selector(title, choices, current) { onPick(it); changed() }) }) {
                s.setFoldMode(it)
            }
        },
        s.tabletopControlsBottom?.let { bottom -> tabletopControlsRow(bottom) { s.setTabletopControlsBottom(it); changed() } },
        // The buttons that open it: the white edge tab, the HUD's COMPANION and a DS game's switch (BACK still does).
        s.companionButton?.let { button ->
            companionButtonRow(button, s.companionButtonChoices, { title, choices, current, onPick ->
                select(Selector(title, choices, current) { onPick(it); changed() })
            }) { s.setCompanionButton(it) }
        },
        // Two screens: the game and the companion trade screens (this companion moves with them).
        SettingRow(tk("SWAP SCREENS"), onOff(s.swapScreens)) { s.setSwapScreens(!s.swapScreens); changed() }
            .takeIf { s.usesSecondScreen },
        // Two screens played on one: the second is free for other apps, the companion opens over the game.
        SettingRow(
            tk("SINGLE SCREEN"), onOff(s.singleScreen), subtitle = "Second screen free; companion over the game",
            labelBadge = NewFeatures.badge(NewFeatures.SINGLE_SCREEN),
        ) { s.setSingleScreen(!s.singleScreen); changed() }.takeIf { s.hasSecondScreen },
        // One screen: which way the game turns (the device's rotation, or held one way).
        s.gameRotation?.let { rotation ->
            SettingRow(
                tk("ROTATION"), rotation.label, subtitle = "Turn with the device, or stay one way",
                labelBadge = NewFeatures.badge(NewFeatures.GAME_ROTATION),
            ) {
                select(Selector(tk("ROTATION"), com.pokedaisy.app.companion.GameRotation.entries.map { it.label }, rotation.label) { l ->
                    s.setGameRotation(com.pokedaisy.app.companion.GameRotation.entries.first { it.label == l }); changed()
                })
            }
        },
        // CUSTOMIZE: the look's settings below one step at a time, over the game (paused), the companion itself the preview.
        s.customize?.let { open ->
            SettingRow(
                tk("CUSTOMIZE"), null, subtitle = "Every look setting, step by step, with a preview", opensPage = true,
                setting = SharedSetting.CUSTOMIZE, labelBadge = NewFeatures.badge(NewFeatures.CUSTOMIZE),
            ) { open() }
        },
        // The whole app's look, RETRO or MODERN (its font with it), both screens at once.
        viewRow(changed),
        // The app's and the companion's colours (the limited-time themes only in their dates): both screens at once.
        com.pokedaisy.app.companion.ui.theme.availableThemes().let { themes ->
            val now = com.pokedaisy.app.companion.ui.theme.AppColors.chosen
            SettingRow(
                tk("THEME"), now.label, setting = SharedSetting.THEME, labelBadge = NewFeatures.badge(NewFeatures.THEMES), subtitle = themeSubtitle(),
                enabled = !themeInGameOff(),
            ) {
                select(Selector(
                    tk("THEME"), themes.map { it.label }, now.label,
                    badge = { l -> tk("LIMITED").takeIf { themes.firstOrNull { it.label == l }?.season != null } },
                    icon = ::themeSwatch,
                ) { l -> themes.firstOrNull { it.label == l }?.let { s.setAppTheme(it.id); com.pokedaisy.app.companion.ui.theme.AppColors.applyTheme(it) } })
            }
        },
        // The game's colours on the companion and its style on the HUD while it runs, or the theme (CompanionSkins).
        inGameRow(changed),
        // OFF / ON / AUTO (the device's), cycled on a tap so each look shows at once: both screens switch together.
        SettingRow(tk("DARK MODE"), DarkMode.setting.label, setting = SharedSetting.DARK_MODE) {
            val pick = DarkMode.setting.next()
            DarkMode.setting = pick
            s.setDarkMode(pick.ordinal)
            changed()
        },
        accessibilityRow { navigate(Page.ACCESS) },
        highContrastRow(changed),
        // The app's text: the pixel font or a smooth one, both screens at once.
        com.pokedaisy.app.companion.ui.theme.AppFonts.currentLabel.let { now ->
            SettingRow(tk("FONT TYPE"), now, setting = SharedSetting.FONT_TYPE, subtitle = fontSubtitle(), labelBadge = NewFeatures.badge(NewFeatures.PIXEL_SMALL)) {
                select(Selector(tk("FONT TYPE"), com.pokedaisy.app.companion.ui.theme.AppFonts.menu().map { it.label }, now, font = ::fontOption) { l ->
                    if (com.pokedaisy.app.companion.ui.theme.AppFonts.pick(l)) changed()
                })
            }
        },
        // The app's text a size down or up, both screens at once.
        com.pokedaisy.app.companion.ui.theme.AppFonts.size.let { now ->
            SettingRow(
                tk("FONT SIZE"), com.pokedaisy.app.companion.ui.theme.AppFonts.sizeLabel, setting = SharedSetting.FONT_SIZE, subtitle = "The app's text smaller or bigger",
                labelBadge = NewFeatures.badge(NewFeatures.FONT_SIZE) ?: NewFeatures.badge(NewFeatures.MORE_FONT_SIZES),
            ) {
                select(Selector(tk("FONT SIZE"), com.pokedaisy.app.companion.ui.theme.AppFontSize.entries.map { it.label }, now.label,
                    badge = { l -> NewFeatures.badge(NewFeatures.MORE_FONT_SIZES).takeIf { l == com.pokedaisy.app.companion.ui.theme.AppFontSize.CUSTOM.label } },
                ) { l ->
                    val size = com.pokedaisy.app.companion.ui.theme.AppFontSize.entries.firstOrNull { it.label == l } ?: return@Selector
                    com.pokedaisy.app.companion.ui.theme.AppFonts.changeSize(size)
                    // MORE SIZES: its slider at once, the text resizing as it moves.
                    if (size == com.pokedaisy.app.companion.ui.theme.AppFontSize.CUSTOM) select(Selector(tk("MORE SIZES"), emptyList(), "", slider = {
                        fontSizeLabel() to fontSizeSlider()
                    }) {})
                    changed()
                })
            }
        },
        // GAME FONT's letters over the running game follow at once.
        textShadowsRow { s.textColorsChanged(); changed() },
        reduceMotionRow(changed),
        // MY LOOK's picture behind the companion (pictures are chosen on the top screen): only once there's one.
        com.pokedaisy.app.companion.ui.theme.CustomLook.let { look ->
            val bg = look.companionBackground
            val choices = listOfNotNull(
                com.pokedaisy.app.companion.ui.theme.LookBackground.DEFAULT.takeIf { true },
                com.pokedaisy.app.companion.ui.theme.LookBackground.PICTURE.takeIf { look.hasPicture(true) },
                com.pokedaisy.app.companion.ui.theme.LookBackground.SAME_AS_APP.takeIf { look.hasPicture(false) },
            )
            SettingRow(
                tk("COMPANION BACKGROUND"), bg.label, subtitle = "Your picture behind the tabs (MY LOOK)",
                labelBadge = NewFeatures.badge(NewFeatures.MY_LOOK),
            ) {
                select(Selector(tk("COMPANION BACKGROUND"), choices.map { it.label }, bg.label) { l ->
                    choices.firstOrNull { it.label == l }?.let { look.setBackground(true, it) }
                    changed()
                })
            }.takeIf { choices.size > 1 }
        },
        // The game's frames per second and the app's CPU share, in the game's corner.
        SettingRow(tk("FPS / CPU"), onOff(s.showPerformance), setting = SharedSetting.FPS_CPU, labelBadge = s.performanceBadge,
            subtitle = "Speed and CPU use in the game's corner") { s.setShowPerformance(!s.showPerformance); changed() },
        // The game's speed in its corner while it isn't 1x (FF on, GAME SPEED, a scene's speed).
        SettingRow(tk("SPEED ON SCREEN"), onOff(s.showSpeed), labelBadge = NewFeatures.badge(NewFeatures.SPEED_ON_SCREEN),
            subtitle = "The game's speed in its corner when it isn't 1x") { s.setShowSpeed(!s.showSpeed); changed() }.takeIf { s.hasSpeedChip },
        groupTitle(tk("COMPANION"), requiresGameSupport = true),
        // Crystal: every Pokémon in the companion and the HUD shows its front picture instead of the shared party icons.
        SettingRow(
            tk("POKéMON PICTURES"), if (s.pokemonPictures) tk("DETAILED") else tk("GAME"), subtitle = "Each Pokémon's own picture in place of the game's icons",
            setting = SharedSetting.POKEMON_PICTURES, labelBadge = NewFeatures.badge(NewFeatures.POKEMON_PICTURES),
        ) { s.setPokemonPictures(!s.pokemonPictures); changed() }
            .takeIf { pokemonPicturesOffered(com.pokedaisy.app.companion.data.activeGame) },
        // Move effectiveness and the foe's weak-to/resists during battle.
        // Off: the battle buttons alone - no INFO, SUGGESTIONS or move ratings. The rows about them go with it.
        SettingRow(
            tk("BATTLE INFO"), onOff(s.battleInfo), setting = SharedSetting.BATTLE_INFO, subtitle = "INFO, SUGGESTIONS and move ratings",
            labelBadge = NewFeatures.badge(NewFeatures.BATTLE_INFO),
        ) { s.setBattleInfo(!s.battleInfo); changed() },
        SettingRow(tk("BATTLE HINTS"), onOff(s.showHints), setting = SharedSetting.BATTLE_HINTS, subtitle = "Move ratings and the best pick in battle",
            labelBadge = NewFeatures.badge(NewFeatures.BATTLE_NUMBERS)) { s.setShowHints(!s.showHints); changed() }
            .takeIf { s.battleInfo },
        // The battle controls' action menu shows the moves: one tap picks FIGHT and the move.
        // What the BATTLE tab shows first: the battle buttons, or INFO (its own buttons lead back).
        // BUTTONS / INFO / SUGGESTIONS: a pick-list (three values never cycle on a tap).
        run {
            val view = when { s.battleSuggestionsFirst -> tk("SUGGESTIONS"); s.battleInfoFirst -> tk("INFO"); else -> tk("BUTTONS") }
            SettingRow(
                tk("BATTLE VIEW"), view, setting = SharedSetting.BATTLE_VIEW, subtitle = "What the BATTLE tab opens on",
                labelBadge = NewFeatures.badge(NewFeatures.BATTLE_VIEW),
            ) {
                select(Selector(tk("BATTLE VIEW"), listOf(tk("BUTTONS"), tk("INFO"), tk("SUGGESTIONS")), view) { l ->
                    s.setBattleInfoFirst(l == tk("INFO"))
                    s.setBattleSuggestionsFirst(l == tk("SUGGESTIONS"))
                    changed()
                })
            }.takeIf { s.battleInfo }
        },
        SettingRow(tk("ONE-TAP MOVES"), onOff(s.oneTapMoves), setting = SharedSetting.ONE_TAP_MOVES, subtitle = "Your moves on the battle menu, one tap each") { s.setOneTapMoves(!s.oneTapMoves); changed() },
        // The battle numbers in one place (OneTapCoach.kt), with ONE-TAP MOVES or without.
        SettingRow(
            tk("BATTLE COACH"), onOff(s.battleCoach), setting = SharedSetting.BATTLE_COACH,
            subtitle = "A plan, who moves first and the foe's hardest hit", labelBadge = NewFeatures.badge(NewFeatures.BATTLE_COACH),
        ) { s.setBattleCoach(!s.battleCoach); changed() },
        // The moves' verdicts in the game's own move list, on the game's screen (GameMoveHints.kt); only where it knows the list.
        s.hintsOnGame?.let { on ->
            SettingRow(
                tk("HINTS ON GAME"), onOff(on), setting = SharedSetting.HINTS_ON_GAME,
                subtitle = "Each move's effect in the game's own move list", labelBadge = NewFeatures.badge(NewFeatures.HINTS_ON_GAME),
            ) { s.setHintsOnGame(!on); changed() }
        },
        // A ball button on the battle menu: the last ball thrown, in one tap, without the bag (BattleBall.kt).
        SettingRow(
            tk("LAST BALL"), onOff(s.lastBallButton), setting = SharedSetting.LAST_BALL, subtitle = "Throw your last ball in one tap",
            labelBadge = s.lastBallBadge ?: NewFeatures.badge(NewFeatures.LAST_BALL),
        ) { s.setLastBallButton(!s.lastBallButton); changed() },
        // The battle buttons' look: GEN 4 (coloured buttons) or GEN 5 (dark plates round a red and white ball).
        SettingRow(
            tk("BATTLE STYLE"), s.battleStyle.label, setting = SharedSetting.BATTLE_STYLE, subtitle = "The battle buttons' look",
            labelBadge = NewFeatures.badge(NewFeatures.BATTLE_STYLE),
        ) {
            val styles = BattleStyle.entries
            select(Selector(tk("BATTLE STYLE"), styles.map { it.label }, s.battleStyle.label) { l -> s.setBattleStyle(styles.first { it.label == l }) })
        },
        // A STATS page in battle INFO with the foe's IVs / EVs / nature; left out where the game's party records give none
        // (the row was on and no STATS button ever came, an in-app report on 1.7.0 for SoulGold, whose IVs weren't read yet).
        SettingRow(tk("FOE IVS"), onOff(s.showFoeIvs), setting = SharedSetting.FOE_IVS, subtitle = "The foe's hidden stats in battle") { s.setShowFoeIvs(!s.showFoeIvs); changed() }
            .takeIf { s.battleInfo && com.pokedaisy.app.companion.data.activeNativeConfig?.partyMonLayout?.hasStats != false },
        SettingRow(
            tk("BATTLE FOCUS"), onOff(s.battleFocus), setting = SharedSetting.BATTLE_FOCUS, subtitle = "Battle info on one page, no scrolling",
            labelBadge = NewFeatures.badge(NewFeatures.BATTLE_FOCUS),
        ) { s.setBattleFocus(!s.battleFocus); changed() },
        // SPOILERS (docs/plans/spoiler-free.md): this game's, HIDE = only what the game has shown so far.
        SettingRow(
            tk("SPOILERS"), if (com.pokedaisy.app.companion.Spoilers.hiding) tk("HIDE") else tk("SHOW"), setting = SharedSetting.SPOILERS,
            subtitle = "Hide what the game hasn't shown you yet", labelBadge = NewFeatures.badge(NewFeatures.SPOILER_FREE),
        ) { com.pokedaisy.app.companion.Spoilers.set(!com.pokedaisy.app.companion.Spoilers.hiding); changed() }
            .takeIf { com.pokedaisy.app.companion.FlaggedFeatures.spoilerFree },
        SettingRow(tk("TAB BAR"), tr("{0} TABS", barTabs), setting = SharedSetting.TAB_BAR, labelBadge = NewFeatures.badge(NewFeatures.TAB_ICONS) ?: NewFeatures.badge(NewFeatures.MORE_TAB) ?: NewFeatures.badge(NewFeatures.BOXES_TAB) ?: dpTabsBadge() ?: NewFeatures.badge(NewFeatures.MISSIONS_TAB)?.takeIf { com.pokedaisy.app.companion.FlaggedFeatures.missions && com.pokedaisy.app.companion.data.activeNativeConfig?.missions != null }, opensPage = true, subtitle = "Which tabs sit next to the gear") { navigate(Page.TABS) },
        // Which map MAP and the HUD's minimap start on (AreaMapChoice.mode, kept by the app).
        mapOpensOnRow {
            val modes = MapOpensOn.entries
            select(Selector(tk("MAP OPENS ON"), modes.map { it.label }, AreaMapChoice.mode.label) { l -> AreaMapChoice.pick(modes.first { it.label == l }) })
        },
        // Item balls and hidden items on the AREA map and the minimap (AreaMapChoice.items, kept by the app; OFF by default).
        mapItemsRow { changed() },
        guideHintsRow { changed() },
        // HOME's cards and shortcuts (docs/plans/companion-home.md).
        SettingRow(
            tk("HOME TAB"), tr("{0} CARDS", com.pokedaisy.app.companion.HomeTab.cards(s.homeCards).size), opensPage = true, setting = SharedSetting.HOME_TAB,
            labelBadge = NewFeatures.badge(NewFeatures.HOME_ACTIONS) ?: NewFeatures.badge(NewFeatures.HOME_TAB), subtitle = "Its cards and shortcuts",
        ) { navigate(Page.HOME_TAB) }.takeIf { com.pokedaisy.app.companion.FlaggedFeatures.homeTab },
        // The game's menu click on every companion button.
        SettingRow(tk("CLICK SOUND"), onOff(s.clickSound), setting = SharedSetting.CLICK_SOUND, labelBadge = s.clickSoundBadge) { s.setClickSound(!s.clickSound); changed() },
        // RetroAchievements' challenge badges and leaderboard values in the corner (GitHub discussion #620).
        SettingRow(
            tk("CHALLENGE ICONS"), onOff(s.raIcons), setting = SharedSetting.CHALLENGE_ICONS, subtitle = "RetroAchievements' icons in the corner",
            labelBadge = NewFeatures.badge(NewFeatures.RA_ICONS),
        ) { s.setRaIcons(!s.raIcons); changed() },
        // RetroAchievements' popups; tracking and submissions carry on with them off (the top screen's RetroAchievements
        // page has these too).
        SettingRow(
            tk("ACHIEVEMENT POPUPS"), onOff(s.raPopups), setting = SharedSetting.ACHIEVEMENT_POPUPS, subtitle = "Unlocks, game complete, leaderboards and connection notices",
            labelBadge = NewFeatures.badge(NewFeatures.RA_POPUPS),
        ) { s.setRaPopups(!s.raPopups); changed() },
        SettingRow(
            tk("PROGRESS POPUPS"), onOff(s.raProgressPopups), setting = SharedSetting.PROGRESS_POPUPS, enabled = s.raPopups,
            subtitle = "A notice when a counting achievement gets closer", labelBadge = NewFeatures.badge(NewFeatures.RA_POPUPS),
        ) { s.setRaProgressPopups(!s.raProgressPopups); changed() },
        // Achievements offline through RAOfflineProxy (docs/plans/raofflineproxy.md): only while its app is installed.
        s.raProxy?.let { proxy ->
            SettingRow(
                com.pokedaisy.app.companion.RaProxy.LABEL, proxy.value, subtitle = proxy.subtitle,
                labelBadge = NewFeatures.badge(NewFeatures.RA_PROXY),
            ) { s.setRaProxy(!proxy.chosen); changed() }
        },
        // The OBTAINED card over the game when the bag gains an item (ItemToast.kt).
        SettingRow(
            tk("ITEM POPUPS"), onOff(s.itemPopups), setting = SharedSetting.ITEM_POPUPS, subtitle = "A card over the game when you get an item",
            labelBadge = NewFeatures.badge(NewFeatures.ITEM_POPUPS),
        ) { s.setItemPopups(!s.itemPopups); changed() },
        // Small on / off preferences: the icons' bounce, the map cursor's blink, tab slides, the battle jump.
        SettingRow(tk("TWEAKS"), null, setting = SharedSetting.TWEAKS, opensPage = true, subtitle = "Small animations and the battle jump") { navigate(Page.TWEAKS) },
    ) + coopRows(s, changed, navigate, pick = { title, choices, current, onPick -> select(Selector(title, choices, current) { onPick(it); changed() }) }, askLock = askLock) + listOfNotNull(
        groupTitle(tk("CONTROLS")),
        SettingRow(tk("GAME BUTTONS"), null, setting = SharedSetting.GAME_BUTTONS, labelBadge = s.gameButtonsBadge, subtitle = "Key bindings: which button presses A, B, START...", opensPage = true) { navigate(Page.BUTTONS) },
        SettingRow(tk("HOTKEYS"), onOff(s.hotkeysEnabled), setting = SharedSetting.HOTKEYS, labelBadge = s.hotkeysBadge ?: s.hotkeyActions.firstNotNullOfOrNull { s.hotkeyBadge(it) }, opensPage = true, subtitle = "Button combos for states, FF and more") { navigate(Page.HOTKEYS) },
        // PC, FLY, a Repel, the bike, a rod, states, FF... on a held button (L3 by default): its own page.
        SettingRow(tk("QUICK MENU"), null, setting = SharedSetting.QUICK_MENU, subtitle = "Actions on a held button", labelBadge = s.quickMenuBadge ?: quickMenuBadge(), opensPage = true) { navigate(Page.QUICK_MENU) },
        // The on-screen buttons: when they show, layouts, size, extras, EDIT LAYOUT - its own page, with a preview.
        SettingRow(tk("TOUCH CONTROLS"), s.touchStyle.show.label, setting = SharedSetting.TOUCH_CONTROLS, labelBadge = s.touchBadge, opensPage = true, subtitle = "The on-screen buttons: layout, look, skins") { navigate(Page.TOUCH) },
        groupTitle(tk("APP")),
        SettingRow(tk("RESUME GAMES"), onOff(s.autoResume), setting = SharedSetting.RESUME_GAMES, labelBadge = s.resumeBadge) {
            s.setAutoResume(!s.autoResume); changed()
        }.takeIf { s.resumeGamesEditable },
        // A card now and then about a feature the player hasn't found (FeatureTips).
        tipsRow(s.tips, s.tipsBadge) { s.setTips(it); changed() },
        // AUTO: the ROM's own language. Applies at once, both screens.
        SettingRow("LANGUAGE", L10n.settingLabel(s.appLanguage), setting = SharedSetting.LANGUAGE) {
            val opts = L10n.options
            select(Selector("LANGUAGE", opts.map { it.second }, opts.first { it.first == s.appLanguage }.second) { l ->
                s.setAppLanguage(opts.first { it.second == l }.first)
            })
        },
        // PokeDaisy's Discord server, opened in the browser (or the Discord app) on the main screen.
        SettingRow(
            "DISCORD", null, setting = SharedSetting.DISCORD,
            labelBadge = NewFeatures.badge(NewFeatures.DISCORD), labelIcon = { DiscordMark() },
        ) { s.openDiscord() },
        // Something went wrong: what the app noted, to us, for a code to paste (docs/plans/bug-reports.md).
        SettingRow(
            tk("SEND A BUG REPORT"), null, opensPage = true, subtitle = "What the app noted, so we can fix what went wrong",
            labelBadge = NewFeatures.badge(NewFeatures.BUG_REPORTS), setting = SharedSetting.BUG_REPORT,
        ) { navigate(Page.BUG_REPORT) }.takeIf { s.bugReports != null },
        detailedLogRow().takeIf { s.bugReports != null },
        // The manual: every tab and setting explained (served by the website, kept for offline reading).
        SettingRow(tk("HELP"), null, setting = SharedSetting.HELP, opensPage = true) { navigate(Page.HELP) },
    )
}

/** The CO-OP group: LINK (companion only, the state and why), PAIR (top screen), PARTNERS, RELAY (top screen) and RELAY ONLY. */
internal fun coopRows(
    s: CompanionSettings, changed: () -> Unit, navigate: (Page) -> Unit,
    pick: (title: String, choices: List<String>, current: String, onPick: (String) -> Unit) -> Unit,
    /** Shows PLAY TOGETHER ONLY's confirm (the screen draws it); the row is hidden while the settings carry no lock state. */
    askLock: (CoopLockAsk) -> Unit = {},
): List<SettingRow> {
    if (!s.coopEnabled) return emptyList()
    val state = s.coopState
    val pairs = s.coopPairs
    val setup = if (s.coopSettingsInLibrary) "In the library: Settings > CO-OP" else "On the top screen: Settings > CO-OP"
    val partnerName = when (state) {
        is com.pokedaisy.app.companion.coop.CoopState.Off -> null
        is com.pokedaisy.app.companion.coop.CoopState.Connecting -> state.partner.name
        is com.pokedaisy.app.companion.coop.CoopState.Connected -> state.partner.name
        is com.pokedaisy.app.companion.coop.CoopState.Disconnected -> state.partner.name
    }
    val why = when (state) {
        is com.pokedaisy.app.companion.coop.CoopState.Off -> when (state.reason) {
            com.pokedaisy.app.companion.coop.CoopOffReason.NOT_PAIRED ->
                if (s.coopSettingsInLibrary) setup else "Pair it on the top screen: CO-OP"
            com.pokedaisy.app.companion.coop.CoopOffReason.CHEATS_ON -> "Turn cheats off to play together"
            com.pokedaisy.app.companion.coop.CoopOffReason.NOT_EMERALD -> "Co-op needs Pokémon Emerald in English or German."
            else -> null
        }
        is com.pokedaisy.app.companion.coop.CoopState.Disconnected -> when (state.reason) {
            com.pokedaisy.app.companion.coop.CoopDropReason.CLOSED, com.pokedaisy.app.companion.coop.CoopDropReason.NETWORK -> {
                val secs = ((state.retryAtMs - Clock.System.now().toEpochMilliseconds() + 999) / 1000).coerceAtLeast(0)
                tr("{0}: trying again in {1} s", state.partner.name, secs.toString())
            }
            // Another co-op protocol (an older or newer PokeDaisy): pairing's line says what to do.
            com.pokedaisy.app.companion.coop.CoopDropReason.VERSION -> "Your partner's PokeDaisy is a different version. Update both to the same one."
            else -> partnerName
        }
        else -> partnerName
    }
    return listOf(
        groupTitle(tk("CO-OP"), requiresGameSupport = true),
        SettingRow(tk("LINK"), coopLinkLabel(state), subtitle = why) {},
        SettingRow(tk("PAIR"), null, enabled = false,
            labelBadge = NewFeatures.badge(if (s.coopSettingsInLibrary) NewFeatures.IOS_COOP else NewFeatures.COOP),
            subtitle = setup) {},
        SettingRow(tk("PARTNERS"), if (pairs.isEmpty()) tk("NONE") else pairs.size.toString(), opensPage = true) { navigate(Page.COOP_PARTNERS) },
        nearbyRangeRow(s.coopNearbyRange, pick) { s.coopNearbyRange = it },
        SettingRow(tk("RELAY"), s.coopRelayValue, enabled = false,
            subtitle = if (s.coopSettingsInLibrary) setup else "Change it in Settings on the top screen") {},
        SettingRow(tk("RELAY ONLY"), if (s.coopRelayOnly) tk("ON") else tk("OFF")) { s.setCoopRelayOnly(!s.coopRelayOnly); changed() },
    ) + listOfNotNull(
        coopLockRow(s.coopLock, s.coopLockActions, partnerName ?: "", askLock),
    )
}

/** NEARBY RANGE (both screens): how far away a partner's battle can be joined from, in steps. */
internal val COOP_NEARBY_RANGES = listOf(2, 4, 8, 16, 32)

fun nearbyRangeRow(
    current: Int,
    pick: (title: String, choices: List<String>, current: String, onPick: (String) -> Unit) -> Unit,
    set: (Int) -> Unit,
): SettingRow {
    val labels = COOP_NEARBY_RANGES.map { tr("{0} STEPS", it) }
    val now = tr("{0} STEPS", if (current in COOP_NEARBY_RANGES) current else 8)
    return SettingRow(tk("NEARBY RANGE"), now, labelBadge = NewFeatures.badge(NewFeatures.COOP), subtitle = "How close you must be to join") {
        pick(tk("NEARBY RANGE"), labels, now) { l -> set(COOP_NEARBY_RANGES[labels.indexOf(l)]) }
    }
}

/** CHEATS' value on the options: OFF, or how many of this game's cheats are on. */
private fun cheatsValue(s: CompanionSettings): String =
    if (!s.cheatsEnabled) tk("OFF") else tr("{0} ON", s.cheats.count { it.enabled })

/**
 * CHEATS: the master switch, then one row per cheat of this game, each flipping
 * live. Hosts with a keyboard can use the same entry form and import result UI as the top-screen settings.
 */
private fun cheatRows(s: CompanionSettings, changed: () -> Unit, removing: Boolean,
                      onAdd: () -> Unit, onImport: () -> Unit, onRemoveMode: () -> Unit,
                      onRemoveAll: () -> Unit, onRemove: (Int) -> Unit): List<SettingRow> {
    fun onOff(on: Boolean) = if (on) tk("ON") else tk("OFF")
    val master = s.cheatsEnabled
    val cheats = s.cheats
    // BUILT IN: cheats with no code to find (BuiltInCheats), then the player's own codes.
    val builtIn = s.builtInCheats
    return listOf(SettingRow(tk("CHEATS"), onOff(master), labelBadge = s.cheatsBadge,
        subtitle = "GameShark, Action Replay and CodeBreaker codes") { s.setCheatsEnabled(!master); changed() }) +
        (if (builtIn.isEmpty()) emptyList() else listOf(groupTitle(tk("BUILT IN"))) + builtIn.map { (kind, on) ->
            SettingRow(tk(kind.label), onOff(on), enabled = master, labelBadge = NewFeatures.badge(NewFeatures.BUILT_IN_CHEATS),
                subtitle = when (kind) {
                    com.pokedaisy.app.companion.data.BuiltInCheats.Kind.INFINITE_HP -> "Your POKéMON's HP stays full in battle"
                    com.pokedaisy.app.companion.data.BuiltInCheats.Kind.INFINITE_PP -> "Moves never run out of PP in battle"
                    com.pokedaisy.app.companion.data.BuiltInCheats.Kind.MAX_MONEY -> "Your money stays at the most the game allows"
                }) { s.setBuiltInCheat(kind, !on); changed() }
        } + listOf(groupTitle(tk("YOUR CODES")))) +
        (if (cheats.isEmpty()) {
            listOfNotNull(
                SettingRow(tk("NO CHEATS FOR THIS GAME"), null, enabled = false) {},
                if (!s.cheatsEditable) SettingRow(tk("ADD THEM IN SETTINGS ON THE TOP SCREEN"), null, enabled = false) {} else null,
            )
        } else cheats.mapIndexed { i, c ->
            if (removing) cheatRow(c.name, tk("REMOVE")) { onRemove(i) }
            else cheatRow(c.name, onOff(c.enabled), enabled = master) { s.setCheatEnabled(i, !c.enabled); changed() }
        }) + if (s.cheatsEditable) listOfNotNull(
            SettingRow(tk("ADD CODE"), null, labelBadge = s.cheatsBadge, opensPage = true, onClick = onAdd),
            SettingRow(tk("IMPORT FILE"), null, onClick = onImport),
            if (cheats.isNotEmpty() && removing) SettingRow(tk("REMOVE ALL"), null, onClick = onRemoveAll) else null,
            if (cheats.isNotEmpty()) SettingRow(tk(if (removing) "DONE" else "REMOVE"), null, onClick = onRemoveMode) else null,
        ) else emptyList()
}


/** SPEED OPTIONS: SCENE SPEEDS, then how fast-forward behaves and sounds. */
private fun speedRows(s: CompanionSettings, changed: () -> Unit, select: (Selector) -> Unit): List<SettingRow> =
    listOf(groupTitle(tk("SCENE SPEEDS"))) + sceneRows(s, changed, select) + listOf(
        groupTitle(tk("FAST-FORWARD")),
        // SMART: menus (party, bag, ... in battle too) and the region map at 1x; NORMAL: fast everywhere.
        SettingRow(tk("FF MODE"), s.ffMode.label, setting = SharedSetting.FF_MODE, labelBadge = s.speedOptionsBadge, subtitle = "SMART slows down for menus and the map") {
            val modes = FfMode.entries
            select(Selector(tk("FF MODE"), modes.map { it.label }, s.ffMode.label) { l -> s.setFfMode(modes.first { it.label == l }); changed() })
        },
        // STEADY / SPED-UP / OFF (FfMusicMode's order).
        SettingRow(tk("FF MUSIC"), s.ffMusicMode.label, setting = SharedSetting.FF_MUSIC, enabled = s.ffMusicModes.size > 1,
            labelBadge = s.ffMusicBadge, subtitle = "What you hear while fast-forwarding") {
            val modes = s.ffMusicModes
            select(Selector(tk("FF MUSIC"), modes.map { it.label }, s.ffMusicMode.label) { l -> s.setFfMusicMode(modes.first { it.label == l }); changed() })
        },
        // STEADY's song with the game's attacks, cries and jingles over it (Game Boy games: notInThisGame drops it elsewhere).
        SettingRow(tk("FF SOUNDS"), if (s.ffSounds) tk("ON") else tk("OFF"), setting = SharedSetting.FF_SOUNDS,
            labelBadge = NewFeatures.badge(NewFeatures.FF_SOUNDS), subtitle = "Game Boy sounds with the steady music") { s.setFfSounds(!s.ffSounds); changed() },
    )

/** DISPLAY OPTIONS: what's around the game (the status bar, the shaders, an overlay) and an upright phone's companion. */
private fun displayRows(s: CompanionSettings, changed: () -> Unit, navigate: (Page) -> Unit, select: (Selector) -> Unit): List<SettingRow> =
    listOfNotNull(
        // Game, location, money, clock and battery: OFF, over the game, or over these tabs.
        SettingRow(tk("STATUS BAR"), statusBarLabel(s.statusBar, s.statusBarOnCompanion), setting = SharedSetting.STATUS_BAR,
            labelBadge = s.statusBarBadge, subtitle = "Place, money, clock and battery") {
            select(Selector(tk("STATUS BAR"), STATUS_BAR_PLACES, statusBarLabel(s.statusBar, s.statusBarOnCompanion)) {
                val i = STATUS_BAR_PLACES.indexOf(it)
                if (i > 0) s.setStatusBarOnCompanion(i == 2)
                s.setStatusBar(i > 0)
            })
        },
        // FILTER (LCD / LCD PAPER / SCANLINES / CRT) and GBA COLORS, on their own page.
        SettingRow(tk("SHADERS"), s.screenFilter.label, setting = SharedSetting.SHADERS, opensPage = true, labelBadge = s.shadersBadge, subtitle = "LCD, CRT and scanline looks, smoothing") { navigate(Page.SHADERS) },
        // A frame around the game: NONE, the built-in ones, the player's imports (added on the top screen). Live.
        s.overlayChoices.takeIf { it.isNotEmpty() }?.let { choices ->
            val current = choices.firstOrNull { it.first == s.overlay }?.second ?: choices.first().second
            // Off where the game screen has no room for a frame: the row says why rather than doing nothing (players picked
            // one on a DS game and saw the blurred sides stay).
            val off = s.overlayOff
            SettingRow(tk("OVERLAY"), current, setting = SharedSetting.OVERLAY, subtitle = off ?: "A frame around the game", alwaysSubtitle = off != null,
                labelBadge = s.overlayBadge, opensPage = s.importOverlay != null, enabled = off == null) {
                if (s.importOverlay != null) navigate(Page.OVERLAYS) else select(Selector(tk("OVERLAY"), choices.map { it.second }, current) { l ->
                    choices.firstOrNull { it.second == l }?.let { s.setOverlay(it.first) }
                })
            }
        },
        // A phone's front camera in the screen: the game kept clear of it, or under it as before.
        cameraNotchRow(s.avoidNotch) { s.setAvoidNotch(it); changed() }
            .let { r -> s.rowBadge(SharedSetting.CAMERA_NOTCH)?.let(r::withLabelBadge) ?: r }.takeIf { s.hasNotch },
        // A slow device: the companion redrawn less, without animations, so the game's buttons don't wait on it.
        lightCompanionRow({ title, choices, current, onPick -> select(Selector(title, choices, current) { onPick(it); changed() }) }) { s.setLightCompanion(it) },
        // A phone upright: the companion along the screen's bottom, or right under the game (the touch controls below it).
        s.portraitUnderGame?.let { under ->
            uprightCompanionRow(under, s.gameAspect == GameAspect.WIDE && s.wideSupported, s.touchControlsShown) { s.setPortraitUnderGame(it); changed() }
        },
    )

/** SCENE SPEEDS (GitHub #43 / #85): each one SAME (GAME SPEED's) or 1x ... 4x, while FF is off; it applies at once. */
private fun sceneRows(s: CompanionSettings, changed: () -> Unit, select: (Selector) -> Unit): List<SettingRow> {
    val labels = SCENE_SPEEDS.map(::sceneSpeedLabel)
    fun row(label: String, value: Float, enabled: Boolean = true, set: (Float) -> Unit) =
        SettingRow(label, if (enabled) sceneSpeedLabel(value) else tk("N/A"), setting = SharedSetting.SCENE_SPEEDS, enabled = enabled, labelBadge = s.speedOptionsBadge) {
            if (!enabled) return@SettingRow
            if (s.coopSpeedRules) s.openCoopSpeedPicker()
            else select(Selector(label, labels, sceneSpeedLabel(value)) { l -> set(SCENE_SPEEDS[labels.indexOf(l)]); changed() })
        }
    return listOf(
        // The whole battle: its text, its animations, the turns (its bag and party screens are MENU's).
        row(tk("BATTLE SPEED"), s.battleSpeed, set = s::setBattleSpeed),
        // A text box (or the START menu) up on the field: the words come out that much faster.
        row(tk("TEXT SPEED"), s.textSpeed, s.fieldReadable, s::setTextSpeed),
        // Menu screens: the party, the bag, the summary, the PC, the region map...
        row(tk("MENU SPEED"), s.menuSpeed, set = s::setMenuSpeed),
        // Riding a bike / surfing on the field: the whole game at that speed meanwhile (the player's own state, read
        // where the game's player struct is found - N/A until then).
        row(tk("BIKE SPEED"), s.bikeSpeed, s.fieldMovesReadable, s::setBikeSpeed),
        row(tk("SURF SPEED"), s.surfSpeed, s.fieldMovesReadable, s::setSurfSpeed),
    )
}

private fun sceneSpeedLabel(v: Float) = if (v <= 0f) tk("SAME") else speedLabel(v)

/** SHADERS: what the game is drawn through - flips live, the game shows it at once. */
private fun shaderRows(s: CompanionSettings, changed: () -> Unit): List<SettingRow> {
    return listOf(
        // NONE / LCD grid / LCD PAPER / SCANLINES / CRT.
        // Each tap steps to the next filter, so the game shows each look in turn.
        SettingRow(tk("FILTER"), s.screenFilter.label, setting = SharedSetting.FILTER) { s.setScreenFilter(s.screenFilter.next()); changed() },
        // SOFT / MEDIUM / STRONG, cycling too; greyed out for a filter with no grid.
        SettingRow(tk("GRID"), s.gridStrength.label, setting = SharedSetting.GRID, enabled = s.screenFilter.hasGrid) {
            if (s.screenFilter.hasGrid) { s.setGridStrength(s.gridStrength.next()); changed() }
        },
        // OFF / xBRZ / xBR / SCALEFX, cycling too: smooths the game's edges before FILTER (the game only).
        SettingRow(tk("SMOOTHING"), if (s.smoothingAvailable) s.smoothing.label else tk("N/A"), subtitle = if (s.smoothingAvailable) null else NO_GPU, setting = SharedSetting.SMOOTHING, enabled = s.smoothingAvailable, labelBadge = s.smoothingBadge) {
            if (s.smoothingAvailable) {
                val modes = s.smoothingModes
                if (modes.isNotEmpty()) s.setSmoothing(modes[(modes.indexOf(s.smoothing) + 1) % modes.size])
                changed()
            }
        },
        // The colours as the GBA's own LCD showed them; stacks with any filter.
        SettingRow(tk("GBA COLORS"), if (s.gbaColors) tk("ON") else tk("OFF"), setting = SharedSetting.GBA_COLORS) { s.setGbaColors(!s.gbaColors); changed() },
        // The GBA's screen with no light of its own: white shows its backing, dark pixels cast a shadow; stacks too.
        SettingRow(tk("UNLIT SCREEN"), if (s.unlitScreen) tk("ON") else tk("OFF"), setting = SharedSetting.UNLIT_SCREEN, labelBadge = NewFeatures.badge(NewFeatures.UNLIT_SCREEN)) {
            s.setUnlitScreen(!s.unlitScreen); changed()
        },
        // FILTER and GBA COLORS over this screen too (and the status bar).
        SettingRow(tk("ON COMPANION"), if (s.companionShaders) tk("ON") else tk("OFF"), setting = SharedSetting.ON_COMPANION, labelBadge = s.companionShadersBadge) { s.setCompanionShaders(!s.companionShaders); changed() },
    )
}


private fun rateLabel(v: Float) = if (v <= 0f) tk("INFINITE") else speedLabel(v)

/** 2×, 1.5×, 0.25× (Pixel Operator has no ½ / ¼). */
internal fun speedLabel(v: Float) = (if (v % 1f == 0f) "${v.toInt()}" else "$v") + "×"

/** A binding row's value: its keys, or (while it waits) what to press and the keys held so far. */
private fun bindingValue(capture: KeyCapture?, title: String, keys: List<String>?): String {
    val r = capture?.request?.takeIf { capture.isFor(title) } ?: return KeyCapture.labels(keys)
    return keyCaptureValue(capture, r)
}

/** A tap on a binding row: waits for its keys, or stops waiting when it already was. */
private fun KeyCapture.toggle(title: String, request: () -> KeyCapture.Request) {
    if (isFor(title)) cancel() else start(request())
}

/** WILD ENCOUNTERS' value: ON (the game's own rate) or OFF. */
/** GAME VOLUME's value (both screens): "100%" .. "0%". */
fun gameVolumeLabel(percent: Int) = "$percent%"

/** GAME VOLUME's slider moves in steps of this many percent (a drag, LEFT / RIGHT). */
private const val GAME_VOLUME_STEP = 5

/** GAME VOLUME's slider (both screens): 0 - 100% in [GAME_VOLUME_STEP]s, [set] on every move. */
fun gameVolumeSlider(percent: Int, set: (Int) -> Unit) =
    SettingSlider(percent, 0..100, GAME_VOLUME_STEP, set)

fun wildEncountersLabel(percent: Int) = if (percent == 0) tk("OFF") else tk("ON")

/** SHINY ODDS' value: NORMAL (the game's own 1 in 8192), else "1 IN n". */
private fun shinyOddsLabel(odds: Int): String =
    if (odds >= com.pokedaisy.app.companion.data.ShinyOdds.NORMAL) tk("NORMAL") else tr("1 IN {0}", odds)

/** SHINY ODDS' pick-list disclaimer: what a save checker may say, and the achievements' pause. */
private const val SHINY_ODDS_NOTE = "Save checkers may flag these shinies. Achievements pause."
private const val SHINY_ODDS_CHECKER_NOTE = "Save checkers may flag these shinies."

/** EXP SHARE's pick-list: what the two ways do. */
private const val EXP_SHARE_NOTE = "SPLIT shares a win's EXP across the party. FULL EXP gives each one all of it. Achievements pause."
private const val EXP_SHARE_NOTE_GAME = "ON counts your whole party as having fought. This game then shares a win's EXP its own way. Achievements pause."
private const val EXP_SHARE_NOTE_MODERN = "SPLIT shares a win's EXP across the party. FULL EXP gives each one all of it. MODERN: all of it to those that fought, half to the rest. Achievements pause."

/** A QoL row's grey line: why it's N/A when the running DS game has it on other DS cores ([CompanionSettings.dsCoreLacks]),
 * else [normal]. */
private fun unlessCoreLacks(s: CompanionSettings, id: SharedSetting, normal: String? = null): String? =
    if (id in s.dsCoreLacks) DsCore.unavailableOn(s.dsCoreRunning) else normal
