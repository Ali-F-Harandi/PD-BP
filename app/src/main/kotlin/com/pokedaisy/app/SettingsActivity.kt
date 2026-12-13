package com.pokedaisy.app

import com.pokedaisy.app.companion.ui.theme.LookBackground
import com.pokedaisy.app.companion.ui.theme.LookSlot
import com.pokedaisy.app.companion.ui.theme.MenuBarPlace
import com.pokedaisy.app.companion.DsCore
import com.pokedaisy.app.companion.OverlayImport
import com.pokedaisy.app.companion.OverlayImportSession
import com.pokedaisy.app.companion.TouchSkinSession
import com.pokedaisy.app.companion.ui.theme.DarkMode
import com.pokedaisy.app.companion.i18n.L10n
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.coop.CoopInvite
import com.pokedaisy.app.companion.coop.CoopRelay
import com.pokedaisy.app.companion.coop.CoopSession
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import com.pokedaisy.app.overlay.OverlayChoice
import com.pokedaisy.app.overlay.OverlayStore
import com.pokedaisy.app.overlay.overlayChoices
import com.pokedaisy.app.overlay.overlayLabel
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.pokedaisy.app.companion.ui.LibraryIcons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.achievements.RetroAchievements
import com.pokedaisy.app.cheats.Cheat
import com.pokedaisy.app.cheats.CheatStore
import com.pokedaisy.app.companion.ui.AppBackdrop
import com.pokedaisy.app.companion.ui.AspectPicker
import com.pokedaisy.app.companion.ui.aspectLabel
import com.pokedaisy.app.companion.ui.portraitPlaceLabel
import com.pokedaisy.app.companion.ui.CoffeeCup
import com.pokedaisy.app.companion.ui.DiscordMark
import com.pokedaisy.app.companion.Discord
import com.pokedaisy.app.companion.ui.GbaText
import com.pokedaisy.app.companion.ui.GoldTrophy
import com.pokedaisy.app.companion.ui.GroupedRows
import com.pokedaisy.app.companion.ui.filterRows
import com.pokedaisy.app.companion.ui.STATUS_BAR_PLACES
import com.pokedaisy.app.companion.ui.statusBarLabel
import com.pokedaisy.app.companion.ui.SettingRow
import com.pokedaisy.app.companion.ui.groupTitle
import com.pokedaisy.app.companion.ui.GbaTextMetrics
import com.pokedaisy.app.companion.ui.OptionButton
import com.pokedaisy.app.companion.ui.OptionColors
import com.pokedaisy.app.companion.ui.OptionConfirm
import com.pokedaisy.app.companion.ui.KeyBindRow
import com.pokedaisy.app.companion.ui.OptionLine
import com.pokedaisy.app.companion.ui.OptionListWindow
import com.pokedaisy.app.companion.ui.RailedWindow
import com.pokedaisy.app.companion.ui.OptionRows
import com.pokedaisy.app.companion.ui.OptionSelector
import com.pokedaisy.app.companion.FfMode
import com.pokedaisy.app.companion.hasGrid
import com.pokedaisy.app.companion.next
import com.pokedaisy.app.companion.FfMusicMode
import com.pokedaisy.app.companion.ui.OptionTextField
import com.pokedaisy.app.companion.ui.PixelIcons
import com.pokedaisy.app.companion.ui.OptionTitleWindow
import com.pokedaisy.app.companion.ui.drawLayeredBox
import com.pokedaisy.app.companion.ui.inPx
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.AppTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.pokedaisy.app.companion.ui.PixelRoundedShape
import com.pokedaisy.app.companion.ui.drawPixelRoundRect
import okio.Path.Companion.toOkioPath
import okio.source

/**
 * Settings, in the companion SETTINGS tab's OPTION-screen look: a hub of
 * `LABEL  VALUE` rows (FF speed / touch controls / theme open a pick-one list,
 * on/off rows flip in place) plus one page each for Hotkeys, Game buttons,
 * Folders and Cover art. BACK pops back to the hub; BACK on the hub leaves.
 */
class SettingsActivity : ComponentActivity() {

    private enum class Screen { HOME, SPEED, DISPLAY, MY_LOOK, THEME_EDIT, HOTKEYS, CONTROLS, SHADERS, FIELD_HUD, QUICK_MENU, TOUCH, OVERLAYS, FOLDERS, ROMS_FOLDERS, SAVES_FOLDER, SAVE_SEARCH, STATES_FOLDER, STATES_GAME, BACKUPS, SETTINGS_FILE, COVER_ART, SCREENSCRAPER, HIDDEN, GAME_KITS, ACHIEVEMENTS, CHEATS, CHEAT_ADD, LICENSES, HELP, COOP_PAIR, COOP_JOIN, COOP_PARTNERS, COOP_RELAY, CLOUD, BUG_REPORT }

    private lateinit var prefs: Prefs
    private var screen by mutableStateOf(Screen.HOME)
    private var deletingFile by mutableStateOf<File?>(null)
    private var folderTick by mutableIntStateOf(0)

    /** HOTKEYS / GAME BUTTONS: a row waiting for the keys to bind (KeyCapture takes every key meanwhile). */
    private val capture = com.pokedaisy.app.companion.KeyCapture()
    /** A captured chord that other hotkeys already have exactly ([taken]): MOVE takes it off them. */
    private class HotkeyClash(val action: Hotkeys.Action, val keys: List<Int>, val taken: List<Hotkeys.Action>)
    private var hotkeyClash by mutableStateOf<HotkeyClash?>(null)
    private var revision by mutableIntStateOf(0)
    private var aspectPicker by mutableStateOf(false)
    /** SCREEN > DS LAYOUT's pick-list with its miniatures (DsLayoutPicker) is open. */
    private var dsLayoutPicker by mutableStateOf(false)

    /** TOUCH CONTROLS' EDIT LAYOUT, over a stand-in of the game's screen; BACK goes to it ([touchBack]) while open. */
    private var touchEditing by mutableStateOf(false)
    private val touchBack = com.pokedaisy.app.companion.ui.CompanionBack()
    /** HOME's scroll, kept while a sub-page is open so BACK returns to the same rows. */
    private val homeScroll = androidx.compose.foundation.ScrollState(0)
    /** HOME's list position (it's lazy), kept the same way. */
    private val homeList = androidx.compose.foundation.lazy.LazyListState()
    /** HOME has put the focus on its first setting (once: coming back from a sub-page keeps where it was). */
    private var homeFocused = false
    /** HOME's first setting, and whether anything on HOME has the focus: a D-pad press with nothing focused goes there
     * (opened by touch, the screen is in touch mode and focus can't be asked for until a key leaves it). */
    private var homeFirstRow: androidx.compose.ui.focus.FocusRequester? = null
    private var homeHasFocus = false

    /** The pop-ups open over Settings (pick-lists, confirms): B / BACK closes the newest, the focus goes back to its row. */
    private val overlays = com.pokedaisy.app.companion.ui.OverlayStack()
    /** The group tabs' L / R ([com.pokedaisy.app.companion.ui.GroupStep]). */
    private val groupStep = com.pokedaisy.app.companion.ui.GroupStep()
    /** B / BACK closed a pop-up: its key up is the pop-up's too (or Android's BACK would follow and leave Settings). */
    private var backTaken = false

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (capture.onKey(event)) return true
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_B || event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (event.repeatCount == 0) backTaken = overlays.dismissTop()
                if (backTaken) return true
            } else if (event.action == KeyEvent.ACTION_UP && backTaken) {
                backTaken = false
                return true
            }
        }
        val dpad = event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
            event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        // L / R: the previous / next group tab (the user's call), its first row focused.
        if ((event.keyCode == KeyEvent.KEYCODE_BUTTON_L1 || event.keyCode == KeyEvent.KEYCODE_BUTTON_R1) && !overlays.isOpen) {
            val step = groupStep.step
            if (step != null) {
                if (event.action == KeyEvent.ACTION_DOWN && step(if (event.keyCode == KeyEvent.KEYCODE_BUTTON_L1) -1 else 1)) {
                    com.pokedaisy.app.companion.ui.FocusJump.take()?.let { row -> leaveTouchMode(this); runCatching { row.requestFocus() } }
                }
                return true
            }
        }
        // A group tab tapped, or a pick-list opened by a tap: this press lands on the row they meant, out of touch mode
        // (a focus asked for in touch mode doesn't take, and the press went to GAMES on the rail).
        if (dpad && event.action == KeyEvent.ACTION_DOWN) {
            com.pokedaisy.app.companion.ui.FocusJump.take()?.let { row ->
                leaveTouchMode(this)
                if (runCatching { row.requestFocus() }.isSuccess) return true
            }
            // The thing last tapped: focus it, and this press moves on from there.
            com.pokedaisy.app.companion.ui.FocusJump.takeFrom()?.let { tapped ->
                leaveTouchMode(this)
                if (runCatching { tapped.requestFocus() }.isSuccess && homeHasFocusAfterTap()) return super.dispatchKeyEvent(event)
            }
        }
        if (dpad && event.action == KeyEvent.ACTION_DOWN && screen == Screen.HOME && !homeHasFocus && !overlays.isOpen) {
            val first = homeFirstRow
            if (first != null) {
                leaveTouchMode(this)
                if (runCatching { first.requestFocus() }.isSuccess) return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    /** After focusing a tapped thing: true when something on the page took it (else HOME's first row should). */
    private fun homeHasFocusAfterTap(): Boolean = screen != Screen.HOME || homeHasFocus || window.currentFocus?.hasFocus() == true

    /** This screen's width / height - the top screen's, for the ASPECT preview. */
    private var screenAspect by mutableFloatStateOf(16f / 9f)

    /** The window's size (px), for TOUCH CONTROLS' stand-in of the game's screen. */
    private var rootSize by mutableStateOf(androidx.compose.ui.unit.IntSize(1920, 1080))

    private val filesRoot get() = AppStorage.root(this)

    /** The game's screen's width / height: this one, or the second screen with SWAP SCREENS on. */
    private fun gameScreenAspect(): Float =
        if (Screens.swapped(this, prefs)) Screens.secondAspect(this) ?: screenAspect else screenAspect

    /** SWAP SCREENS only means something with two. */
    private val hasSecondScreen by lazy { Screens.hasSecond(this) }

    /** The companion goes on the second screen: there is one, and SINGLE SCREEN is off. */
    private val usesSecondScreen get() = hasSecondScreen && !prefs.singleScreen
    /** DS RESOLUTION's GPU renderer can run here (OpenGL ES 3.2). */
    private val dsGpu by lazy { GlCaps.gles32(this) }
    /** DS games start on DSperate (DS CORE): DS RESOLUTION and DS CPU BOOST are melonDS's, greyed out then. */
    /** DS CPU BOOST runs on the DS CORE picked (not DSperate). */
    private val dsBoosts get() = com.pokedaisy.app.companion.DsCore.boosts(prefs.dsCore.runs())
    /** DS RESOLUTION runs on the DS CORE picked (melonDS, BananaDS). */
    private val dsResOk get() = com.pokedaisy.app.companion.DsCore.hasResolution(prefs.dsCore.runs())
    private val dsUnavailable get() = com.pokedaisy.app.companion.DsCore.unavailableOn(prefs.dsCore.runs())

    private val updates by lazy { AppUpdateFlow(this) }

    /** HELP: the manual (DocsScreen.kt), its place kept while Settings is open. */
    private val docsUi = com.pokedaisy.app.companion.ui.DocsUiState()
    private val docsSource by lazy { com.pokedaisy.app.companion.ui.DocsSources.get() }
    /** Opened straight on HELP (the library's ? button): BACK from its contents leaves. */
    private var helpOnly = false

    /** Opened straight on ROMS FOLDERS (the library's + > MANAGE ROMS FOLDERS): BACK from it leaves. */
    private var romsFoldersOnly = false
    /** Opened on MY LOOK alone (CUSTOMIZE's ADD A PICTURE): BACK goes back there. */
    private var myLookOnly = false
    /** Opened straight on GAME KITS (the library's + > ADD A GAME KIT): BACK from it leaves. */
    private var gameKitsOnly = false

    /** Opened from a game's library menu (CHEATS): BACK from its cheats leaves, not to the hub. */
    private var cheatsOnly = false
    /** Opened on a game's CLOUD SYNC page from the library's menu: BACK out of it leaves Settings. */
    private var cloudOnly = false
    /** HOME's search box; kept while a sub-page it led to is open. */
    private var searchQuery by mutableStateOf("")

    /** Opened as the library's SETTINGS tab ([EXTRA_TAB]): the library's rail / bar beside the pages and its POKéDAISY
     * header over HOME, the library's GAMES / TOOLS handed back to it ([EXTRA_SECTION]). */
    private var tab = false
    /** The library's TOOLS carry a NEW tool (its rail's dot). */
    private var toolsNew = false
    /** The library's own text step (CompactTextOnSmallWindows'), for the rail and header: the pages here are a step smaller. */
    private var navTextStep by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FeatureFlags.applyBatches(this)
        RomFolder.useBestEffortStore(this)
        prefs = Prefs(this)
        com.pokedaisy.app.companion.i18n.L10n.apply(prefs.appLanguage, null)
        RetroAchievements.init(this)
        tab = intent?.getBooleanExtra(EXTRA_TAB, false) == true
        toolsNew = intent?.getBooleanExtra(EXTRA_TOOLS_NEW, false) == true
        intent?.getStringExtra(EXTRA_CHEATS_ROM)?.let { path ->
            cheatsOnly = true
            cheatRom = File(path)
            screen = Screen.CHEATS
        }
        // A game's library menu: CLOUD SAVE (its history), on CLOUD SYNC's pages; BACK returns to it.
        intent?.getStringExtra(EXTRA_CLOUD_GAME)?.let { path -> cloudOnly = true; screen = Screen.CLOUD; cloud.openGame(File(path)) }
        when (intent?.getStringExtra(EXTRA_SCREEN)) {
            SCREEN_HELP -> { helpOnly = true; screen = Screen.HELP }
            SCREEN_ROMS_FOLDERS -> { romsFoldersOnly = true; screen = Screen.ROMS_FOLDERS }
            SCREEN_MY_LOOK -> { myLookOnly = true; screen = Screen.MY_LOOK }
            SCREEN_GAME_KITS -> if (FeatureFlags.gameKits(this)) {
                gameKitsOnly = true
                screen = Screen.GAME_KITS
                // A .pdkit opened with the app (LibraryActivity's copy, never a path from outside): read and offered.
                val opened = intent?.getStringExtra(EXTRA_KIT_FILE)?.let(::File)
                    ?.takeIf { it.parentFile?.canonicalPath == File(AppStorage.root(this), "import").canonicalPath }
                if (opened != null) gameKits.importFile(opened) else gameKits.add()
            }
        }
        // An invite link (CoopLinkActivity is exported: its extra is parsed again here, and ignored with CO-OP off).
        if (FeatureFlags.coop(this)) {
            intent?.getStringExtra(CoopLinkActivity.EXTRA_COOP_TICKET)?.let(CoopInvite::parse)?.let(::openCoopPair)
        }
        setContent {
            // Settings' text a step smaller everywhere (the user's call: the Thor's top screen read it large), not only on
            // small windows (CompactTextOnSmallWindows): a font pixel down, so it stays crisp.
            AppTheme { com.pokedaisy.app.companion.ui.SnowOver { com.pokedaisy.app.companion.ui.CompactTextOnSmallWindows {
                val libraryStep = com.pokedaisy.app.companion.ui.LocalTextStep.current
                SideEffect { navTextStep = libraryStep }
                androidx.compose.runtime.CompositionLocalProvider(
                    com.pokedaisy.app.companion.ui.LocalTextStep provides -1,
                    com.pokedaisy.app.companion.ui.LocalOverlayStack provides overlays,
                    com.pokedaisy.app.companion.ui.LocalGroupStep provides groupStep,
                ) { Root() }
            } } }
        }
    }

    override fun onResume() {
        super.onResume()
        com.pokedaisy.app.companion.ui.OptionColors.inGame = false
        updates.onResume()
    }

    override fun onPause() {
        super.onPause()
        capture.cancel()
    }

    override fun onDestroy() {
        coop.leave()
        super.onDestroy()
    }

    // Analog L2 / R2 (Retroid's triggers send no keys): captured as BUTTON_L2 / R2, the keys the game
    // screen turns them into.
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK) && capture.onTriggers(
                maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE)),
                maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS), event.getAxisValue(MotionEvent.AXIS_THROTTLE)),
            )
        ) return true
        return super.dispatchGenericMotionEvent(event)
    }

    // ---- shell --------------------------------------------------------------

    @Composable
    private fun Root() {
        BackHandler(enabled = screen != Screen.HOME) { capture.cancel(); goBack() }
        // The library's tab: BACK goes back to its games, with no slide (the rail stays where it is).
        BackHandler(enabled = tab && screen == Screen.HOME) { finishTab(com.pokedaisy.app.companion.ui.LibrarySection.GAMES) }
        BackHandler(enabled = aspectPicker) { aspectPicker = false }
        BackHandler(enabled = dsLayoutPicker) { dsLayoutPicker = false }
        BackHandler(enabled = touchEditing) { touchBack.back() }
        BackHandler(enabled = hotkeyClash != null) { hotkeyClash = null }
        val m = rememberGbaTextMetrics()
        val small = rememberGbaTextMetrics(textScale = 1f)

        androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize().onSizeChanged {
            if (it.width > 0 && it.height > 0) screenAspect = it.width.toFloat() / it.height
            rootSize = it
        }) {
            AppBackdrop(logos = tab)
            // The window's own shape from the first frame (rootSize starts as a guess: an upright phone showed the rail
            // for a frame before its bar).
            // MENU BAR: where the library has GAMES / TOOLS / SETTINGS, here too.
            val place = com.pokedaisy.app.companion.ui.theme.CustomLook.menuBarPlace.on(maxWidth >= maxHeight)
            @androidx.compose.runtime.Composable
            fun menuBar(vertical: Boolean, far: Boolean) = LibraryLook { nm, ns ->
                com.pokedaisy.app.companion.ui.LibraryNav(
                    com.pokedaisy.app.companion.ui.LibrarySection.SETTINGS, vertical = vertical, nm, ns, toolsBadge = toolsNew,
                    top = if (vertical) com.pokedaisy.app.companion.ui.libraryMargin else 0.dp, far = far, onPick = ::pickSection,
                )
            }
            Row(Modifier.fillMaxSize()) {
            if (tab && place == MenuBarPlace.LEFT) menuBar(vertical = true, far = false)
            Column(Modifier.weight(1f).fillMaxHeight()) {
            // The header along the screen's top edge and HOME's footer along its bottom, both full width (the library's
            // and TOOLS' look); the page between them keeps its margins.
                if (tab && screen == Screen.HOME) {
                    LibraryLook { nm, _ ->
                        com.pokedaisy.app.companion.ui.AppPageTitle(tk("SETTINGS"), nm, home = true, onHelp = { screen = Screen.HELP }, docked = true)
                    }
                    if (place == MenuBarPlace.TOP) menuBar(vertical = false, far = true)
                } else {
                com.pokedaisy.app.companion.ui.AppPageTitle(
                    title = when (screen) {
                        Screen.HOME -> tk("SETTINGS")
                        Screen.SPEED -> tk("SPEED OPTIONS")
                        Screen.DISPLAY -> tk("DISPLAY OPTIONS")
                        Screen.MY_LOOK -> tk("MY LOOK")
                        Screen.THEME_EDIT -> tk("EDIT THEME")
                        Screen.HOTKEYS -> tk("HOTKEYS")
                        Screen.CONTROLS -> tk("GAME BUTTONS")
                        Screen.SHADERS -> tk("SHADERS")
                        Screen.FIELD_HUD -> tk("HUD")
                        Screen.QUICK_MENU -> tk("QUICK MENU")
                        Screen.TOUCH -> tk("TOUCH CONTROLS")
                        Screen.OVERLAYS -> tk("OVERLAY")
                        Screen.FOLDERS -> tk("FOLDERS")
                        Screen.ROMS_FOLDERS -> tk("ROMS FOLDERS")
                        Screen.SAVES_FOLDER -> tk("GAME SAVES")
                        Screen.SAVE_SEARCH -> tk("ALSO LOOK IN")
                        Screen.STATES_FOLDER -> tk("SAVE STATES")
                        Screen.STATES_GAME -> statesGame?.name ?: tk("SAVE STATES")
                        Screen.SETTINGS_FILE -> tk("SETTINGS FILE")
                        Screen.BACKUPS -> tk("SAVE BACKUPS")
                        Screen.COVER_ART -> tk("COVER ART")
                        Screen.SCREENSCRAPER -> "ScreenScraper"
                        Screen.HIDDEN -> tk("HIDDEN GAMES")
                        Screen.GAME_KITS -> tk("GAME KITS")
                        Screen.ACHIEVEMENTS -> "RetroAchievements"
                        Screen.CHEATS -> tk("CHEATS")
                        Screen.CHEAT_ADD -> tk("ADD CODE")
                        Screen.LICENSES -> tk("LICENSES")
                        Screen.HELP -> tk("HELP")
                        Screen.COOP_PAIR, Screen.COOP_JOIN -> tk("PAIR")
                        Screen.COOP_PARTNERS -> tk("PARTNERS")
                        Screen.COOP_RELAY -> tk("RELAY")
                        Screen.CLOUD -> cloud.title()
                        Screen.BUG_REPORT -> tk("SEND A BUG REPORT")
                    },
                    m = m,
                    onBack = {
                        capture.cancel()
                        goBack()
                    },
                    docked = true,
                )
                }
            Column(modifier = Modifier.weight(1f).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                when (screen) {
                    Screen.HOME -> HomeScreen(m)
                    Screen.SPEED -> SubRowsScreen(m) { speedRows() }
                    Screen.DISPLAY -> SubRowsScreen(m) { displayRows() }
                    Screen.MY_LOOK -> SubRowsScreen(m) { myLookRows() }
                    Screen.THEME_EDIT -> SubRowsScreen(m) { themeEditRows() }
                    Screen.HOTKEYS -> HotkeysScreen(m, small)
                    Screen.CONTROLS -> ControlsScreen(m, small)
                    Screen.SHADERS -> ShadersScreen(m)
                    Screen.FIELD_HUD -> FieldHudScreen(m)
                    Screen.QUICK_MENU -> QuickMenuScreen(m)
                    Screen.TOUCH -> TouchScreen(m)
                    Screen.OVERLAYS -> OverlaysScreen(m, small)
                    Screen.FOLDERS -> SubRowsScreen(m) { folderRows() }
                    Screen.ROMS_FOLDERS -> RomsFoldersScreen(m, small)
                    Screen.SAVES_FOLDER -> SavesFolderScreen(m, small)
                    Screen.SAVE_SEARCH -> AlsoLookInScreen(m, small)
                    Screen.STATES_FOLDER -> StatesFolderScreen(m, small)
                    Screen.STATES_GAME -> StatesGameScreen(m, small)
                    Screen.SETTINGS_FILE -> SettingsFileScreen(m, small)
                    Screen.BACKUPS -> SaveBackupsScreen(m, small)
                    Screen.COVER_ART -> CoverArtScreen(m, small)
                    Screen.SCREENSCRAPER -> ScreenScraperScreen(m, small)
                    Screen.HIDDEN -> HiddenScreen(m, small)
                    Screen.GAME_KITS -> gameKits.Screen(m, small)
                    Screen.ACHIEVEMENTS -> AchievementsScreen(m, small)
                    Screen.CHEATS -> CheatsScreen(m, small)
                    Screen.CHEAT_ADD -> CheatAddScreen(m, small)
                    Screen.LICENSES -> LicensesScreen(m, small)
                    Screen.HELP -> com.pokedaisy.app.companion.ui.DocsReader(docsUi, m, docsSource, onOpenUrl = ::openUrl)
                    Screen.COOP_PAIR, Screen.COOP_JOIN -> coop.PairPage(m, small) { screen = Screen.HOME }
                    Screen.COOP_PARTNERS -> coop.PartnersPage(m, revision)
                    Screen.COOP_RELAY -> coop.RelayPage(m, small)
                    Screen.CLOUD -> cloud.Content(m, small)
                    Screen.BUG_REPORT -> com.pokedaisy.app.companion.ui.BugReportPage(bugReportHost, bugReportUi, m, small)
                }
            }
            if (screen == Screen.HOME) com.pokedaisy.app.companion.ui.AppAboutBar(BuildConfig.VERSION_NAME, m, ::openUrl)
            if (tab && place == MenuBarPlace.BOTTOM) menuBar(vertical = false, far = false)
            }
            if (tab && place == MenuBarPlace.RIGHT) menuBar(vertical = true, far = true)
            }

            if (screen == Screen.CLOUD) cloud.Overlays(m, small)
            selector?.slider?.let { read ->
                // Read after every change (revision), so the pop-up shows the value it just moved to.
                val (value, slider) = revision.let { read() }
                com.pokedaisy.app.companion.ui.OptionSliderPopup(selector!!.title, value, slider, m, onDismiss = { selector = null })
            }
            selector?.takeIf { it.slider == null }?.let { sel ->
                OptionSelector(
                    sel.title, sel.options, sel.current, { it }, m,
                    onPick = { selector = null; sel.onPick(it); revision++ },
                    onDismiss = { selector = null },
                    badge = sel.badge, labelFont = sel.font, labelIcon = sel.icon,
                )
            }

            if (touchEditing) {
                val stage = touchStage(androidx.compose.ui.platform.LocalDensity.current.density)
                val shot by produceState<ImageBitmap?>(null) {
                    value = withContext(Dispatchers.IO) {
                        runCatching { newestStateThumb()?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }.getOrNull()
                    }
                }
                androidx.compose.runtime.CompositionLocalProvider(com.pokedaisy.app.companion.ui.LocalCompanionBack provides touchBack) {
                    com.pokedaisy.app.companion.ui.TouchLayoutEditor(
                        stage, prefs.touchControlsStyle, m, shot = shot, drawBackdrop = true,
                        onDone = { layout ->
                            prefs.touchControlsStyle = prefs.touchControlsStyle.withLayout(stage.portrait, layout)
                            touchEditing = false
                            revision++
                        },
                    )
                }
            }

            if (aspectPicker) {
                val shot by produceState<ImageBitmap?>(null) {
                    value = withContext(Dispatchers.IO) {
                        runCatching { newestStateThumb()?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }.getOrNull()
                    }
                }
                AspectPicker(
                    prefs.gameAspect, gameScreenAspect(), prefs.statusBar && !prefs.statusBarOnCompanion, shot, m,
                    onPick = { prefs.gameAspect = it; aspectPicker = false; revision++ },
                    onDismiss = { aspectPicker = false },
                )
            }

            if (dsLayoutPicker) {
                com.pokedaisy.app.companion.ui.DsLayoutPicker(
                    prefs.dsLayout, m,
                    onPick = { prefs.dsLayout = it; dsLayoutPicker = false; revision++ },
                    onDismiss = { dsLayoutPicker = false },
                )
            }

            if (confirmReplaceAll) {
                OptionConfirm(
                    title = tk("REPLACE ALL COVERS?"),
                    message = tr("Fetches new art from SteamGridDB for every ROM, replacing current covers (manually set ones too). A ROM with no art found keeps its cover."),
                    confirmLabel = tk("REPLACE"),
                    m = m,
                    onDismiss = { confirmReplaceAll = false },
                    onConfirm = { confirmReplaceAll = false; startCoverSync(replace = true) },
                )
            }

            confirmReset?.let { r ->
                OptionConfirm(
                    title = if (r == Reset.HOTKEYS) tk("RESET HOTKEYS?") else tk("RESET GAME BUTTONS?"),
                    message = if (r == Reset.HOTKEYS) tr("Every hotkey goes back to the keys it had at first.")
                        else tr("Every game button goes back to the key it had at first."),
                    confirmLabel = tk("RESET"),
                    m = m,
                    onDismiss = { confirmReset = null },
                    onConfirm = {
                        if (r == Reset.HOTKEYS) Hotkeys.resetBindings(controlsDir) else GbaControls.resetBindings(controlsDir)
                        confirmReset = null
                        revision++
                    },
                )
            }

            hotkeyClash?.let { c ->
                OptionConfirm(
                    title = tk("KEY IN USE"),
                    message = tr(
                        "{0} is already {1}. Move it to {2}?",
                        com.pokedaisy.app.companion.KeyCapture.chordLabel(c.keys),
                        c.taken.joinToString(", ") { tr(it.title) }, tr(c.action.title),
                    ),
                    confirmLabel = tk("MOVE"),
                    m = m,
                    onDismiss = { hotkeyClash = null },
                    onConfirm = {
                        hotkeyClash = null
                        Hotkeys.setBinding(controlsDir, c.action, c.keys, takeFrom = c.taken)
                        revision++
                    },
                )
            }

            UpdateDialog(updates, m, small)

            removingCheat?.let { i ->
                val c = cheatList.getOrNull(i)
                if (c == null) removingCheat = null else OptionConfirm(
                    title = tk("REMOVE CHEAT?"),
                    message = c.name,
                    confirmLabel = tk("REMOVE"),
                    m = m,
                    onDismiss = { removingCheat = null },
                    onConfirm = {
                        removingCheat = null
                        saveCheats(cheatList.filterIndexed { j, _ -> j != i })
                        if (cheatList.isEmpty()) cheatRemoveMode = false
                    },
                )
            }

            coop.UnpairConfirm(m)

            gameKits.Dialogs(m)

            cheatNotice?.let { (title, message) ->
                OptionConfirm(title, message, tk("OK"), m, onConfirm = { cheatNotice = null }, onDismiss = { cheatNotice = null }, cancelLabel = null)
            }

            overlayNotice?.let { (title, message) ->
                OptionConfirm(title, message, tk("OK"), m, onConfirm = { overlayNotice = null }, onDismiss = { overlayNotice = null }, cancelLabel = null)
            }

            overlayNeeds?.let { need ->
                OptionConfirm(
                    title = tk("PICK THE IMAGE"),
                    message = OverlayImport.imagePrompt(need),
                    confirmLabel = tk("PICK"),
                    m = m,
                    onDismiss = { overlayNeeds = null; overlayImports.cancel() },
                    onConfirm = { overlayNeeds = null; pickOverlayImage.launch(arrayOf("image/*")) },
                )
            }

            if (removingAllOverlays) {
                OptionConfirm(
                    title = tk("REMOVE ALL OVERLAYS?"),
                    message = tr("Every imported overlay ({0}) is deleted from this device. The built-in ones stay.", overlayStore.list().size),
                    confirmLabel = tk("REMOVE ALL"),
                    m = m,
                    onDismiss = { removingAllOverlays = false },
                    onConfirm = {
                        removingAllOverlays = false
                        prefs.overlay = overlayImports.deleteAll().selectionAfter(prefs.overlay)
                        overlayRemoveMode = false
                        revision++
                    },
                )
            }

            themeNaming?.let { id ->
                val now = com.pokedaisy.app.companion.ui.theme.ThemeFiles.draft(id)?.name ?: ""
                com.pokedaisy.app.companion.ui.LookNameDialog(tk("THEME NAME"), now, m, small, onDismiss = { themeNaming = null }) { name ->
                    themeNaming = null
                    val d = com.pokedaisy.app.companion.ui.theme.ThemeFiles.draft(id)
                    val clean = com.pokedaisy.app.companion.ui.theme.ThemeDraft.cleanName(name)
                    if (d != null && clean != null) runCatching { com.pokedaisy.app.companion.ui.theme.ThemeFiles.update(id, d.copy(name = clean)) }
                    revision++
                }
            }
            lookNotice?.let { (title, message) ->
                OptionConfirm(title, message, tk("OK"), m, onConfirm = { lookNotice = null }, onDismiss = { lookNotice = null }, cancelLabel = null)
            }
            lookRemoving?.let { (title, label, action) ->
                OptionConfirm(
                    title = title, message = label, confirmLabel = tk("REMOVE"), m = m,
                    onDismiss = { lookRemoving = null },
                    onConfirm = { lookRemoving = null; action(); revision++ },
                )
            }
            removingOverlay?.let { (id, label) ->
                OptionConfirm(
                    title = tk("REMOVE OVERLAY?"),
                    message = label,
                    confirmLabel = tk("REMOVE"),
                    m = m,
                    onDismiss = { removingOverlay = null },
                    onConfirm = {
                        removingOverlay = null
                        val removal = overlayImports.delete(id)
                        prefs.overlay = removal.selectionAfter(prefs.overlay)
                        if (removal.choices.none { it.first is OverlayChoice.Imported }) overlayRemoveMode = false
                        revision++
                    },
                )
            }

            if (screen == Screen.STATES_GAME) StatesOverlays(m, small)

            deletingFile?.let { f ->
                OptionConfirm(
                    title = tk("DELETE FILE?"),
                    message = f.name,
                    confirmLabel = tk("DELETE"),
                    m = m,
                    onDismiss = { deletingFile = null },
                    onConfirm = { f.delete(); deletingFile = null; folderTick++ },
                )
            }
        }
    }

    /** The library's rail / bar and header, at the library's text size (the pages here are a step smaller). */
    @Composable
    private fun LibraryLook(content: @Composable (GbaTextMetrics, GbaTextMetrics) -> Unit) {
        androidx.compose.runtime.CompositionLocalProvider(com.pokedaisy.app.companion.ui.LocalTextStep provides navTextStep) {
            content(rememberGbaTextMetrics(), rememberGbaTextMetrics(textScale = 1f))
        }
    }

    /** The tab's rail / bar: GAMES and TOOLS are the library's; SETTINGS again goes back to HOME. */
    private fun pickSection(section: com.pokedaisy.app.companion.ui.LibrarySection) {
        capture.cancel()
        if (section == com.pokedaisy.app.companion.ui.LibrarySection.SETTINGS) {
            cheatRemoveMode = false
            overlayRemoveMode = false
            screen = Screen.HOME
        } else finishTab(section)
    }

    /** Back to the library on [section], with no slide: the rail / bar stays put, only the page beside it changes. */
    private fun finishTab(section: com.pokedaisy.app.companion.ui.LibrarySection) {
        setResult(RESULT_OK, Intent().putExtra(EXTRA_SECTION, section.name))
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    /** Back one page: ADD CODE to CHEATS, a page to the hub, the hub (or cheats opened from a game's menu) out. */
    private fun goBack() {
        when {
            screen == Screen.CHEAT_ADD -> screen = Screen.CHEATS
            screen == Screen.THEME_EDIT -> screen = Screen.MY_LOOK
            screen == Screen.HELP && docsUi.back() -> {}
            screen == Screen.HELP && helpOnly -> finish()
            // A save picked on the invite page: BACK to the save list (a link's page, from outside: the hub).
            screen == Screen.COOP_PAIR && coop.picking -> coop.leave()
            screen == Screen.COOP_PAIR || screen == Screen.COOP_JOIN -> { coop.leave(); screen = Screen.HOME }
            screen == Screen.CLOUD && cloud.back() -> {}
            screen == Screen.CLOUD && cloudOnly -> finish()
            // WHAT'S SENT's text goes back to the report's page.
            screen == Screen.BUG_REPORT && bugReportUi.preview != null -> bugReportUi.preview = null
            screen == Screen.HOME && tab -> finishTab(com.pokedaisy.app.companion.ui.LibrarySection.GAMES)
            screen == Screen.HOME || (screen == Screen.CHEATS && cheatsOnly) || (screen == Screen.ROMS_FOLDERS && romsFoldersOnly) ||
                (screen == Screen.MY_LOOK && myLookOnly) ||
                (screen == Screen.GAME_KITS && gameKitsOnly) -> finish()
            // A game's states go back to every game's.
            screen == Screen.STATES_GAME -> { statesGame = null; screen = Screen.STATES_FOLDER }
            // FOLDERS' pages go back to it.
            screen in FOLDER_PAGES -> screen = Screen.FOLDERS
            // SHADERS and OVERLAY open from DISPLAY OPTIONS.
            screen == Screen.SHADERS || screen == Screen.OVERLAYS -> { overlayRemoveMode = false; screen = Screen.DISPLAY }
            else -> { cheatRemoveMode = false; overlayRemoveMode = false; screen = Screen.HOME }
        }
    }

    /** HOME's groups as the companion's ([com.pokedaisy.app.companion.ui.regroupSettings]) with that batch on, else as built. */
    private fun regroupIfModern(rows: List<SettingRow>): List<SettingRow> =
        com.pokedaisy.app.companion.ui.regroupSettings(rows)

    /** The newest savestate thumbnail of any game (a real frame for the ASPECT preview), or null. */
    private fun newestStateThumb(): File? =
        statesDir.listFiles().orEmpty()
            .flatMap { it.listFiles().orEmpty().asList() }
            .filter { it.isFile && it.name.matches(Regex("ss\\d+\\.png")) }
            .maxByOrNull { it.lastModified() }

    /** A pick-one list for a multi-choice setting; [options] are display labels. */
    private class Selector(
        val title: String,
        val options: List<String>,
        val current: String,
        val badge: (String) -> String? = { null },
        /** A slider setting's pop-up ([com.pokedaisy.app.companion.ui.OptionSliderPopup]) instead of a list: its value and
         *  slider, read fresh on each change. */
        val slider: (() -> Pair<String, com.pokedaisy.app.companion.ui.SettingSlider>)? = null,
        /** An option's label in its own font (FONT TYPE), and a picture before it (THEME's colours). */
        val font: (String) -> com.pokedaisy.app.companion.ui.theme.FontChoice? = { null },
        val icon: (String) -> (@androidx.compose.runtime.Composable () -> Unit)? = { null },
        val onPick: (String) -> Unit,
    )

    private var selector by mutableStateOf<Selector?>(null)

    /** SOUND > GAME VOLUME's slider (the row's and its pop-up's): kept and heard at once. */
    private fun setGameVolume(percent: Int) {
        prefs.gameVolume = percent
        GameVolume.load(prefs)
        revision++
    }

    // ---- hub --------------------------------------------------------------

    /** A sub-page that's only rows (SPEED OPTIONS, DISPLAY OPTIONS), drawn like the hub's. */
    @Composable
    private fun SubRowsScreen(m: GbaTextMetrics, rows: () -> List<SettingRow>) {
        @Suppress("UNUSED_EXPRESSION") revision
        val list = com.pokedaisy.app.companion.ui.flaggedRows(rows(), "SUB")
        Column(Modifier.fillMaxWidth()) {
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f, fill = false)) {
                GroupedRows(list, m, cursor = -1, onClick = { list[it].onClick() })
            }
        }
    }

    /** SPEED OPTIONS: how fast-forward behaves and sounds (SCENE SPEEDS is the companion's: it needs the game). */
    private fun speedRows(): List<SettingRow> = listOf(
            // SMART: menus and the region map at 1x; NORMAL: fast everywhere.
            SettingRow(tk("FF MODE"), prefs.ffMode.label, subtitle = "SMART slows down for menus and the map") {
                val modes = FfMode.entries
                selector = Selector(tk("FF MODE"), modes.map { it.label }, prefs.ffMode.label) { l -> prefs.ffMode = modes.first { it.label == l } }
            },
            // STEADY / SPED-UP / OFF (FfMusicMode's order).
            SettingRow(tk("FF MUSIC"), prefs.ffMusicMode.label, subtitle = "What you hear while fast-forwarding") {
                val modes = FfMusicMode.entries
                selector = Selector(tk("FF MUSIC"), modes.map { it.label }, prefs.ffMusicMode.label) { l -> prefs.ffMusicMode = modes.first { it.label == l } }
            },
    )

    /** DISPLAY OPTIONS: what's around the game (the status bar, the shaders, an overlay) and an upright phone's companion. */
    // ---- MY LOOK ----------------------------------------------------------

    /** MY LOOK's notice (title, message): what was added, or why not. */
    private var lookNotice by mutableStateOf<Pair<String, String>?>(null)
    /** MY LOOK's REMOVE confirm: its title, the thing's name, what removing does. */
    private var lookRemoving by mutableStateOf<Triple<String, String, () -> Unit>?>(null)
    /** Which picture CHOOSE A PICTURE is picking: a slot of the player's own (theme null) or of an added theme's. */
    private var lookPictureFor: Pair<Int?, LookSlot> = null to LookSlot.APP
    /** The theme whose font ADD A FONT is for (from the theme's page), or null. */
    private var lookFontForTheme: Int? = null
    /** The theme being edited (Screen.THEME_EDIT), and the one whose name is being typed. */
    private var editingTheme by mutableStateOf<Int?>(null)
    private var themeNaming by mutableStateOf<Int?>(null)
    private var exportingTheme: Int? = null
    private val pickLookPicture = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { importLookPicture(it, lookPictureFor) } }
    private val exportLookTheme = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> uri?.let(::exportTheme) }
    private val pickLookTheme = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::importLookTheme) }
    private val pickLookFont = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::importLookFont) }

    /** A picked file's name (never trusted for what it is: the bytes say that). */
    private fun pickedName(uri: Uri): String = runCatching {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: ""

    /** Reads a picked file off the UI thread, hands it to [keep] there, and puts up [done]'s notice or why not ([failTitle]). */
    private fun <T> importLook(read: () -> T, keep: (T) -> Unit, failTitle: String) {
        Thread {
            val read = runCatching(read)
            runOnUiThread {
                read.mapCatching(keep).onFailure { lookNotice = failTitle to lookReason(it) }
                revision++
            }
        }.start()
    }

    /** CHOOSE A PICTURE: a still picture scaled to the screen's longer side (2560 px at most), or a moving GIF / WebP as it is. */
    private fun importLookPicture(uri: Uri, target: Pair<Int?, LookSlot>) = importLook({ LookPictures.pick(this, uri) }, { p ->
        val (theme, slot) = target
        if (theme != null) {
            com.pokedaisy.app.companion.ui.theme.ThemeFiles.setPicture(theme, slot, p.bytes, p.animated)
        } else {
            com.pokedaisy.app.companion.ui.theme.CustomLook.setPicture(slot, p.bytes, p.animated)
            lookNotice = tk("PICTURE SET") to when (slot) {
                LookSlot.COMPANION -> tr("It's behind the companion now.")
                LookSlot.APP -> tr("It's behind the app's pages now.")
                LookSlot.LEFT_BAR, LookSlot.RIGHT_BAR -> tr("It's beside the game now, when the game doesn't fill the screen.")
            }
        }
    }, tk("NOT A PICTURE"))

    /** EXPORT: the theme being exported as a pack (.zip) where the player saved it. */
    private fun exportTheme(uri: Uri) {
        val id = exportingTheme ?: return
        importLook({
            val files = com.pokedaisy.app.companion.ui.theme.ThemeFiles.export(id)
            contentResolver.openOutputStream(uri)?.use { ThemePackFiles.write(files, it) } ?: throw com.pokedaisy.app.companion.ui.theme.LookImportError("That file couldn't be written")
        }, { lookNotice = tk("THEME SAVED") to tr("Share the file with others: ADD A THEME takes it, with its font and pictures.") }, tk("NOT SAVED"))
    }

    /** ADD A THEME: a theme file (.json, docs/manual/screen.md's format) or a theme pack (.zip), worn at once. */
    private fun importLookTheme(uri: Uri) = importLook({ ThemePackFiles.prepare(this, ThemePackFiles.read(this, uri)) }, { files ->
        val theme = com.pokedaisy.app.companion.ui.theme.ThemeFiles.import(files)
        com.pokedaisy.app.companion.ui.theme.pickTheme(theme)
        lookNotice = tk("THEME ADDED") to tr("{0} is on. Pick it again any time under THEME.", theme.label)
    }, tk("NOT A THEME"))

    /** ADD A FONT: a TTF / OTF file, worn at once. */
    private fun importLookFont(uri: Uri) = importLook({ pickedName(uri) to LookPictures.read(this, uri, com.pokedaisy.app.companion.ui.theme.LookLimits.FONT_BYTES, "font") }, { (name, bytes) ->
        val font = com.pokedaisy.app.companion.ui.theme.CustomLook.addFont(name, bytes)
        val theme = lookFontForTheme
        lookFontForTheme = null
        if (theme != null) com.pokedaisy.app.companion.ui.theme.ThemeFiles.setFont(theme, font)
        com.pokedaisy.app.companion.ui.theme.AppFonts.wear(font)
        lookNotice = tk("FONT ADDED") to tr("{0} is on. Pick it again any time under FONT TYPE.", font.label)
    }, tk("NOT A FONT"))

    private fun lookReason(e: Throwable): String =
        if (e is com.pokedaisy.app.companion.ui.theme.LookImportError) tr(e.en, e.arg ?: "") else tr("That file couldn't be read.")

    /** MY LOOK's rows: the player's themes (made here or added), the backgrounds, the side bars and the fonts. */
    private fun myLookRows(): List<SettingRow> {
        val look = com.pokedaisy.app.companion.ui.theme.CustomLook
        fun pickPicture(slot: LookSlot, theme: Int? = null) {
            lookPictureFor = theme to slot
            pickLookPicture.launch(arrayOf("image/*"))
        }
        fun backgroundRow(companion: Boolean): SettingRow {
            val now = if (companion) look.companionBackground else look.appBackground
            val slot = if (companion) LookSlot.COMPANION else LookSlot.APP
            val label = tk(slot.label)
            return SettingRow(
                label, tk(now.label),
                subtitle = if (companion) "Behind the companion's tabs, in a game too" else "Behind the library and settings",
            ) {
                val has = look.hasPicture(slot)
                val options = listOfNotNull(
                    LookBackground.DEFAULT.label,
                    LookBackground.PICTURE.label.takeIf { has },
                    LookBackground.SAME_AS_APP.label.takeIf { companion && look.hasPicture(LookSlot.APP) },
                    tk("CHOOSE A PICTURE"),
                    tk("REMOVE PICTURE").takeIf { has },
                )
                selector = Selector(label, options, now.label) { l ->
                    when (l) {
                        tk("CHOOSE A PICTURE") -> pickPicture(slot)
                        tk("REMOVE PICTURE") -> lookRemoving = Triple(tk("REMOVE PICTURE?"), tr(label), { look.removePicture(slot) })
                        else -> LookBackground.entries.firstOrNull { it.label == l }?.let { look.setBackground(companion, it) }
                    }
                    revision++
                }
            }
        }
        fun barRow(slot: LookSlot): SettingRow {
            val has = look.hasPicture(slot)
            val label = tk(slot.label)
            return SettingRow(label, if (has) tk(if (look.own[slot]?.animated == true) "MOVING PICTURE" else "PICTURE") else tk("NONE")) {
                selector = Selector(label, listOfNotNull(tk("CHOOSE A PICTURE"), tk("REMOVE PICTURE").takeIf { has }), "") { l ->
                    when (l) {
                        tk("CHOOSE A PICTURE") -> pickPicture(slot)
                        tk("REMOVE PICTURE") -> lookRemoving = Triple(tk("REMOVE PICTURE?"), tr(label), { look.removePicture(slot) })
                    }
                    revision++
                }
            }
        }
        val worn = com.pokedaisy.app.companion.ui.theme.AppColors.chosen.id
        return listOfNotNull(
            groupTitle(tk("MY THEMES")),
            SettingRow(tk("CREATE A THEME"), null, subtitle = "Starts from the colors you wear now") {
                runCatching { com.pokedaisy.app.companion.ui.theme.ThemeFiles.create(com.pokedaisy.app.companion.ui.theme.AppColors.chosen) }
                    .onSuccess { com.pokedaisy.app.companion.ui.theme.pickTheme(it); editingTheme = it.id; screen = Screen.THEME_EDIT }
                    .onFailure { lookNotice = tk("NOT ADDED") to lookReason(it) }
                revision++
            },
        ) + look.themes.map { t ->
            SettingRow(
                t.label, if (t.id == worn) tk("WORN") else null, opensPage = true,
                labelIcon = com.pokedaisy.app.companion.ui.themeSwatch(t.label),
                subtitle = if (com.pokedaisy.app.companion.ui.theme.ThemeFiles.hasFiles(t.id)) "With its own font or pictures" else null,
            ) { editingTheme = t.id; screen = Screen.THEME_EDIT }
        } + listOfNotNull(
            SettingRow(tk("ADD A THEME"), null, subtitle = "A theme file (.zip or .json) someone shared") {
                pickLookTheme.launch(arrayOf("application/zip", "application/json", "text/*", "application/octet-stream"))
            },
            groupTitle(tk("BACKGROUNDS")),
            backgroundRow(false),
            backgroundRow(true),
            groupTitle(tk("SIDE BARS")),
            sideBarsRow(),
            barRow(LookSlot.LEFT_BAR),
            barRow(LookSlot.RIGHT_BAR),
            groupTitle(tk("FONTS")),
            SettingRow(tk("ADD A FONT"), null, subtitle = "A TTF or OTF font file") { pickFontFile(null) },
            SettingRow(tk("REMOVE A FONT"), null, subtitle = tr("{0} added", look.fonts.size)) {
                selector = Selector(tk("REMOVE A FONT"), look.fonts.map { it.label }, "", font = { com.pokedaisy.app.companion.ui.fontOption(it) }) { l ->
                    look.fonts.firstOrNull { it.label == l }?.let { f -> lookRemoving = Triple(tk("REMOVE FONT?"), f.label, { look.removeFont(f) }) }
                }
            }.takeIf { look.fonts.isNotEmpty() },
        )
    }

    /** SIDE BARS (MY LOOK and the GAME SCREEN group): DEFAULT, BLACK or the player's pictures. */
    private fun sideBarsRow(): SettingRow {
        val look = com.pokedaisy.app.companion.ui.theme.CustomLook
        val now = look.sideBars
        return SettingRow(
            tk("SIDE BARS"), tk(now.label), subtitle = "The black bars beside the game when it doesn't fill the screen", alwaysSubtitle = true,
            labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.SIDE_BARS),
        ) {
            selector = Selector(tk("SIDE BARS"), com.pokedaisy.app.companion.ui.theme.SideBars.entries.map { it.label }, now.label) { l ->
                com.pokedaisy.app.companion.ui.theme.SideBars.entries.firstOrNull { it.label == l }?.let(look::changeSideBars)
                revision++
            }
        }
    }

    private fun pickFontFile(theme: Int?) {
        lookFontForTheme = theme
        pickLookFont.launch(arrayOf("font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf", "application/x-font-otf", "application/vnd.ms-opentype", "application/octet-stream"))
    }

    /**
     * EDIT THEME: an added theme's name, its colour (HUE / SATURATION / LIGHTNESS, or a ready one), how much the windows
     * take it, a light or dark page, its font and pictures; WEAR IT, EXPORT (a pack with everything in), DELETE. Every
     * change is kept at once, and the theme is worn while it's edited, so the page shows it.
     */
    private fun themeEditRows(): List<SettingRow> {
        val files = com.pokedaisy.app.companion.ui.theme.ThemeFiles
        val look = com.pokedaisy.app.companion.ui.theme.CustomLook
        val id = editingTheme ?: return emptyList()
        val draft = files.draft(id) ?: return listOf(SettingRow(tk("BACK"), null) { screen = Screen.MY_LOOK })
        val spec = look.themes.firstOrNull { it.id == id } ?: return emptyList()
        fun save(d: com.pokedaisy.app.companion.ui.theme.ThemeDraft) {
            runCatching { files.update(id, d) }.onFailure { lookNotice = tk("NOT SAVED") to lookReason(it) }
            revision++
        }
        val (h, sat, light) = com.pokedaisy.app.companion.ui.theme.hslOf(draft.color)
        fun colorSlider(label: String, v: Int, range: IntRange, step: Int, set: (Int) -> com.pokedaisy.app.companion.ui.theme.ThemeDraft) =
            SettingRow(tk(label), "$v", slider = com.pokedaisy.app.companion.ui.SettingSlider(v, range, step) { save(set(it)) }) {}
        fun pictureRow(slot: LookSlot): SettingRow {
            val pic = look.themePictures[id]?.get(slot)
            val label = tk(slot.label)
            return SettingRow(label, if (pic == null) tk("NONE") else tk(if (pic.animated) "MOVING PICTURE" else "PICTURE")) {
                val options = listOfNotNull(
                    tk("CHOOSE A PICTURE"),
                    tk("USE MY PICTURE").takeIf { look.hasPicture(slot) },
                    tk("REMOVE PICTURE").takeIf { pic != null },
                )
                selector = Selector(label, options, "") { l ->
                    when (l) {
                        tk("CHOOSE A PICTURE") -> { lookPictureFor = id to slot; pickLookPicture.launch(arrayOf("image/*")) }
                        tk("USE MY PICTURE") -> runCatching { files.copyOwnPicture(id, slot) }.onFailure { lookNotice = tk("NOT A PICTURE") to lookReason(it) }
                        tk("REMOVE PICTURE") -> files.removePicture(id, slot)
                    }
                    revision++
                }
            }
        }
        val font = look.fontNamed(draft.fontFile)
        val worn = com.pokedaisy.app.companion.ui.theme.AppColors.chosen.id == id
        val presets = THEME_PRESETS
        return listOfNotNull(
            SettingRow(tk("NAME"), draft.name, opensPage = true) { themeNaming = id },
            groupTitle(tk("COLORS")),
            SettingRow(
                tk("COLOR"), com.pokedaisy.app.companion.ui.theme.ThemeDraft.hex(draft.color),
                labelIcon = com.pokedaisy.app.companion.ui.themeSwatch(spec.label),
                subtitle = "A ready color, or set it below",
            ) {
                selector = Selector(tk("COLOR"), presets.map { it.first }, "", icon = { name ->
                    presets.firstOrNull { it.first == name }?.second?.let { c -> com.pokedaisy.app.companion.ui.colorSwatch(c) }
                }) { l -> presets.firstOrNull { it.first == l }?.let { save(draft.recolored(it.second)) } }
            },
            colorSlider("HUE", h, 0..355, 5) { draft.recolored(com.pokedaisy.app.companion.ui.theme.hslColor(it.toFloat(), sat / 100f, light / 100f)) },
            colorSlider("SATURATION", sat, 0..100, 5) { draft.recolored(com.pokedaisy.app.companion.ui.theme.hslColor(h.toFloat(), it / 100f, light / 100f)) },
            colorSlider("LIGHTNESS", light, 15..85, 5) { draft.recolored(com.pokedaisy.app.companion.ui.theme.hslColor(h.toFloat(), sat / 100f, it / 100f)) },
            colorSlider("WINDOW TINT", (draft.tint * 100).toInt(), 0..100, 10) { draft.copy(tint = it / 100f) },
            // The windows' text: the look's own (AUTO), or a dark one of the ready ones (dark mode gets a light twin of it).
            SettingRow(
                tk("TEXT COLOR"), draft.textColor?.let { c -> TEXT_PRESETS.firstOrNull { it.second == c }?.first } ?: tk("AUTO"),
                labelIcon = draft.textColor?.let { com.pokedaisy.app.companion.ui.colorSwatch(it) },
                subtitle = "The words in the windows", labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.THEME_COLORS),
            ) {
                val options = listOf(tk("AUTO"), tk("THEME COLOR")) + TEXT_PRESETS.map { it.first }
                selector = Selector(tk("TEXT COLOR"), options, "", icon = { name ->
                    TEXT_PRESETS.firstOrNull { it.first == name }?.second?.let { com.pokedaisy.app.companion.ui.colorSwatch(it) }
                        ?: if (name == tk("THEME COLOR")) com.pokedaisy.app.companion.ui.colorSwatch(themeTextOf(draft.color)) else null
                }) { l ->
                    save(when (l) {
                        tk("AUTO") -> draft.copy(textColor = null, darkTextColor = null)
                        tk("THEME COLOR") -> draft.copy(textColor = themeTextOf(draft.color), darkTextColor = null)
                        else -> draft.copy(textColor = TEXT_PRESETS.first { it.first == l }.second, darkTextColor = null)
                    })
                }
            },
            // A second colour for the bands, buttons and tabs (and a glow of the backdrop); the windows keep COLOR's.
            SettingRow(
                tk("SECOND COLOR"), draft.secondColor?.let { c -> presets.firstOrNull { it.second == c }?.first ?: com.pokedaisy.app.companion.ui.theme.ThemeDraft.hex(c) } ?: tk("SAME AS COLOR"),
                labelIcon = draft.secondColor?.let { com.pokedaisy.app.companion.ui.colorSwatch(it) },
                subtitle = "The bands, buttons and tabs", labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.THEME_COLORS),
            ) {
                selector = Selector(tk("SECOND COLOR"), listOf(tk("SAME AS COLOR")) + presets.map { it.first }, "", icon = { name ->
                    presets.firstOrNull { it.first == name }?.second?.let { c -> com.pokedaisy.app.companion.ui.colorSwatch(c) }
                }) { l -> save(draft.copy(secondColor = presets.firstOrNull { it.first == l }?.second, glows = null)) }
            },
            SettingRow(tk("PAGE"), if (draft.darkPage) tk("DARK") else tk("LIGHT"), subtitle = "The backdrop behind the library and settings") {
                save(draft.copy(darkPage = !draft.darkPage, page = null, glows = null))
            },
            groupTitle(tk("FONT AND PICTURES")),
            SettingRow(tk("FONT"), font?.label ?: tk("NONE"), subtitle = "Worn with the theme") {
                selector = Selector(tk("FONT"), listOf(tk("NONE")) + look.fonts.map { it.label } + tk("ADD A FONT"), font?.label ?: tk("NONE"),
                    font = { com.pokedaisy.app.companion.ui.fontOption(it) }) { l ->
                    when (l) {
                        tk("NONE") -> files.setFont(id, null)
                        tk("ADD A FONT") -> pickFontFile(id)
                        else -> look.fonts.firstOrNull { it.label == l }?.let { f -> files.setFont(id, f); if (worn) com.pokedaisy.app.companion.ui.theme.AppFonts.wear(f) }
                    }
                    revision++
                }
            },
            pictureRow(LookSlot.APP),
            pictureRow(LookSlot.COMPANION),
            pictureRow(LookSlot.LEFT_BAR),
            pictureRow(LookSlot.RIGHT_BAR),
            groupTitle(tk("THIS THEME")),
            SettingRow(tk("WEAR IT"), null) { com.pokedaisy.app.companion.ui.theme.pickTheme(spec); revision++ }.takeIf { !worn },
            SettingRow(tk("EXPORT"), null, subtitle = "A file to share: its font and pictures go with it") {
                exportingTheme = id
                exportLookTheme.launch(files.exportName(spec))
            },
            SettingRow(tk("DELETE THEME"), null) {
                lookRemoving = Triple(tk("DELETE THEME?"), spec.label, { look.removeTheme(spec); screen = Screen.MY_LOOK })
            },
        )
    }

    private fun displayRows(): List<SettingRow> {
        fun onOff(on: Boolean) = if (on) tk("ON") else tk("OFF")
        return listOfNotNull(
            // Game, location, money, clock and battery: OFF, over the game, or over the companion's tabs.
            SettingRow(tk("STATUS BAR"), statusBarLabel(prefs.statusBar, prefs.statusBarOnCompanion), subtitle = "Place, money, clock and battery") {
                selector = Selector(tk("STATUS BAR"), STATUS_BAR_PLACES, statusBarLabel(prefs.statusBar, prefs.statusBarOnCompanion)) {
                    val i = STATUS_BAR_PLACES.indexOf(it)
                    if (i > 0) prefs.statusBarOnCompanion = i == 2
                    prefs.statusBar = i > 0
                }
            },
            // FILTER (LCD / LCD PAPER / SCANLINES / CRT) and GBA COLORS, on their own page.
            SettingRow(tk("SHADERS"), prefs.screenFilter.label, opensPage = true, subtitle = "LCD, CRT and scanline looks, smoothing") { screen = Screen.SHADERS },
            // A frame around the game: the built-in ones and imported RetroArch overlays, on their own page.
            SettingRow(tk("OVERLAY"), overlayLabel(overlayChoices(overlayStore), prefs.overlay), opensPage = true, subtitle = "A frame around the game") { screen = Screen.OVERLAYS },
            // A slow device: the companion redrawn less, without animations, so the game's buttons don't wait on it.
            com.pokedaisy.app.companion.ui.lightCompanionRow({ title, choices, current, onPick -> selector = Selector(title, choices, current) { onPick(it); revision++ } }) {
                com.pokedaisy.app.companion.LightCompanion.mode = it
                prefs.lightCompanion = it.id
            },
            // One screen held upright: the companion along the bottom, or right under the game (the touch controls below it).
            com.pokedaisy.app.companion.ui.uprightCompanionRow(
                prefs.portraitCompanionUnderGame, prefs.gameAspect == com.pokedaisy.app.companion.GameAspect.WIDE,
                touchWouldShow(prefs.touchControlsStyle),
            ) { prefs.portraitCompanionUnderGame = it; revision++ }.takeIf { !usesSecondScreen },
        )
    }

    /** Like the companion's SETTINGS tab: `LABEL  VALUE` rows; on/off rows
     * flip on tap, multi-choice rows open a pick-one list, the rest open
     * their own page. */
    @Composable
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class) // Key.ButtonB / the keyboard controller, on older Compose
    private fun HomeScreen(m: GbaTextMetrics) {
        @Suppress("UNUSED_EXPRESSION") revision
        LaunchedEffect(revision) { if (FeatureFlags.coop(this@SettingsActivity)) coop.loadPairs() }
        val rateLabels = RATES.map(::rateLabel)
        // The themes on offer today: the limited-time ones only in their dates.
        val themes = com.pokedaisy.app.companion.ui.theme.availableThemes()
        fun onOff(on: Boolean) = if (on) tk("ON") else tk("OFF")
        // The same groups and order as the bottom screen's SETTINGS where they overlap; first how this list looks.
        val rows = com.pokedaisy.app.companion.ui.flaggedRows(regroupIfModern(com.pokedaisy.app.companion.ui.settingsLookRows { revision++ } + listOfNotNull(
            groupTitle(tk("FF / SPEED")),
            SettingRow(tk("FF SPEED"), rateLabel(prefs.ffMaxSpeed)) {
                selector = Selector(tk("FF SPEED"), rateLabels, rateLabel(prefs.ffMaxSpeed)) {
                    prefs.ffMaxSpeed = RATES[rateLabels.indexOf(it)]
                }
            },
            // Keeps the last ~20 s; the REWIND HOLD hotkey plays them backwards.
            SettingRow(tk("REWIND"), if (prefs.rewind) tk("ON") else tk("OFF")) { prefs.rewind = !prefs.rewind; revision++ },
            // FF MODE and FF MUSIC: set once and rarely touched, on their own page (the companion's has SCENE SPEEDS too).
            SettingRow(tk("SPEED OPTIONS"), null, subtitle = "FF mode and FF music", opensPage = true) { screen = Screen.SPEED },
            groupTitle(tk("SOUND")),
            // The game's loudness under the device's own volume (100% = the device's); MUTE GAME keeps it for after.
            SettingRow(tk("GAME VOLUME"), com.pokedaisy.app.companion.ui.gameVolumeLabel(prefs.gameVolume),
                       labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GAME_VOLUME),
                       slider = com.pokedaisy.app.companion.ui.gameVolumeSlider(prefs.gameVolume, ::setGameVolume)) {
                // A tap opens it in a pop-up with a bigger bar (the user's call).
                selector = Selector(tk("GAME VOLUME"), emptyList(), "", slider = {
                    com.pokedaisy.app.companion.ui.gameVolumeLabel(prefs.gameVolume) to
                        com.pokedaisy.app.companion.ui.gameVolumeSlider(prefs.gameVolume, ::setGameVolume)
                }) {}
            },
            SettingRow(tk("MUTE GAME"), onOff(prefs.gameMuted),
                       labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GAME_VOLUME)) {
                prefs.gameMuted = !prefs.gameMuted
                GameVolume.load(prefs)
                revision++
            },
            // Equalizer apps and the like on the game's sound (AudioEffects): the game's tracks take it at their next start.
            SettingRow(tk("AUDIO EFFECTS"), onOff(prefs.audioEffects),
                       labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.AUDIO_EFFECTS),
                       subtitle = "For equalizer apps, on the next start") {
                prefs.audioEffects = !prefs.audioEffects
                revision++
            },
            groupTitle(tk("SCREEN")),
            // The game at 3:2, stretched to fill the screen, or WIDE (more of the map, BETA); picked by preview.
            SettingRow(tk("ASPECT"), aspectLabel(prefs.gameAspect),
                       badge = tk("BETA").takeIf { prefs.gameAspect == com.pokedaisy.app.companion.GameAspect.WIDE }, subtitle = "Original shape, stretched, or more of the map") { aspectPicker = true },
            sideBarsRow(),
            // EXPAND only: whether a conversation, sign, menu or picture over the field pulls the zoom in (battles always do).
            SettingRow(tk("AUTO ZOOM IN"), onOff(prefs.expandZoomOnText)) {
                prefs.expandZoomOnText = !prefs.expandZoomOnText
                revision++
            }.takeIf { prefs.gameAspect == com.pokedaisy.app.companion.GameAspect.WIDE },
            // EXPAND only: the game's menu screens wide too, or (off, the default) plain bars beside them.
            SettingRow(tk("EXPAND MENUS"), onOff(prefs.expandMenus), subtitle = "Off: plain bars beside the game's menus",
                       labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.EXPAND_MENUS)) {
                prefs.expandMenus = !prefs.expandMenus
                revision++
            }.takeIf { prefs.gameAspect == com.pokedaisy.app.companion.GameAspect.WIDE },
            // EXPAND only: the right stick moves the view.
            SettingRow(
                tk("LOOK AROUND"), onOff(prefs.lookAround), subtitle = "The right stick moves the view",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.LOOK_AROUND),
            ) {
                prefs.lookAround = !prefs.lookAround
                revision++
            }.takeIf { prefs.gameAspect == com.pokedaisy.app.companion.GameAspect.WIDE },
            // DS games: which emulator runs them (companion.DsCore): melonDS, or DSperate for weak devices (AUTO picks).
            SettingRow(
                tk("DS CORE"), prefs.dsCore.valueLabel(), subtitle = "DSPERATE runs on weaker devices",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.DS_CORE_BANANADS),
            ) {
                val cores = com.pokedaisy.app.companion.DsCore.offered()
                selector = Selector(tk("DS CORE"), cores.map { it.label }, prefs.dsCore.label) { l ->
                    prefs.dsCore = cores.first { it.label == l }
                    revision++
                }
            }.takeIf { com.pokedaisy.app.companion.data.TelemetrySampler.NDS_SUPPORT },
            // DS games: the 3D at 2x to 8x the DS's own, drawn on the GPU (nds/pk_nds_gl.h); ORIGINAL keeps the CPU's,
            // pixel for pixel. N/A without OpenGL ES 3.2, or on DSperate (melonDS's renderer).
            (dsGpu && dsResOk).let { gpu ->
                SettingRow(
                    tk("DS RESOLUTION"), if (gpu) com.pokedaisy.app.companion.ui.dsResolutionLabel(prefs.dsResolution) else tk("N/A"),
                    enabled = gpu, subtitle = if (!dsResOk) dsUnavailable else null,
                    labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.DS_RESOLUTION),
                ) {
                    if (!gpu) return@SettingRow
                    val labels = com.pokedaisy.app.companion.ui.dsResolutionLabels()
                    selector = Selector(tk("DS RESOLUTION"), labels, com.pokedaisy.app.companion.ui.dsResolutionLabel(prefs.dsResolution)) {
                        prefs.dsResolution = labels.indexOf(it) + 1
                    }
                }
            }.takeIf { com.pokedaisy.app.companion.data.TelemetrySampler.NDS_SUPPORT },
            // DS games: the emulated CPU at twice the DS's clock, so a game's own slow frames go.
            SettingRow(
                tk("DS CPU BOOST"), if (!dsBoosts) tk("N/A") else onOff(prefs.dsCpuBoost), enabled = dsBoosts,
                subtitle = if (!dsBoosts) dsUnavailable else "Fewer slowdowns in DS games",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.DS_CPU_BOOST),
            ) {
                if (!dsBoosts) return@SettingRow
                prefs.dsCpuBoost = !prefs.dsCpuBoost
                revision++
            }.takeIf { com.pokedaisy.app.companion.data.TelemetrySampler.NDS_SUPPORT },
            // A DS game on two screens: its touch screen at its 4:3 with the COMPANION bar, or stretched over the second display.
            SettingRow(
                tk("DS TOUCH SCREEN"), if (prefs.dsTouchFill) tk("STRETCH") else tk("ORIGINAL"), subtitle = "The touch screen on your second screen",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.DS_TOUCH_FILL),
            ) {
                prefs.dsTouchFill = !prefs.dsTouchFill
                revision++
            }.takeIf { com.pokedaisy.app.companion.data.TelemetrySampler.NDS_SUPPORT && usesSecondScreen },
            // A DS game on one screen held sideways: where its two screens go (DsLayout), picked from miniatures.
            SettingRow(
                tk("DS LAYOUT"), prefs.dsLayout.label, subtitle = "Where a DS game's two screens go",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.DS_LAYOUT),
            ) { dsLayoutPicker = true }.takeIf { com.pokedaisy.app.companion.data.TelemetrySampler.NDS_SUPPORT && !usesSecondScreen },
            // The party, a minimap, the balls and BAG / WILD over the game on the field: its own page (layout, look, size, parts).
            SettingRow(tk("HUD"), onOff(prefs.fieldHud), labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.HUD), opensPage = true, subtitle = "Party, minimap and bag over the game") { screen = Screen.FIELD_HUD },
            // Two screens: the game's own FIGHT / BAG and move menus off its screen, the companion's buttons pick.
            SettingRow(
                tk("HIDE BATTLE MENU"), onOff(prefs.hideBattleMenu), subtitle = "Pick from the companion, not the game",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.HIDE_BATTLE_MENU),
            ) {
                prefs.hideBattleMenu = !prefs.hideBattleMenu
                revision++
            }.takeIf { usesSecondScreen },
            // One screen: FIGHT, POKéMON and RUN in the room beside a battle (BattleButtons).
            SettingRow(
                tk("BATTLE BUTTONS"), onOff(prefs.battleButtons), subtitle = "FIGHT, POKéMON and RUN beside a battle",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.BATTLE_BUTTONS),
            ) {
                prefs.battleButtons = !prefs.battleButtons
                revision++
            }.takeIf { !usesSecondScreen },
            // STATUS BAR, SHADERS, OVERLAY (and an upright phone's COMPANION): on their own page.
            SettingRow(tk("DISPLAY OPTIONS"), null, subtitle = "Status bar, shaders, overlay", opensPage = true) { screen = Screen.DISPLAY },
            // One screen sideways: the companion as a window in the middle over the game, or the side panel.
            SettingRow(
                tk("COMPANION VIEW"), com.pokedaisy.app.companion.ui.companionViewLabel(prefs.companionWindow),
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.COMPANION_WINDOW), subtitle = "A window over the game, or a side panel",
            ) {
                prefs.companionWindow = !prefs.companionWindow
                revision++
            }.takeIf { !usesSecondScreen },
            // A foldable: OFF, HALF-OPEN, or ALWAYS.
            com.pokedaisy.app.companion.ui.foldLayoutRow(
                prefs.foldMode, { title, choices, current, onPick -> selector = Selector(title, choices, current) { onPick(it); revision++ } },
            ) { prefs.foldMode = it }.takeIf { prefs.foldSeen && !usesSecondScreen },
            com.pokedaisy.app.companion.ui.tabletopControlsRow(prefs.tabletopControlsBottom) {
                prefs.tabletopControlsBottom = it
                revision++
            }.takeIf { prefs.foldSeen && !usesSecondScreen && prefs.foldMode != com.pokedaisy.app.companion.FoldMode.OFF },
            // The buttons on the game screen that open it: the white edge tab and the HUD's COMPANION (BACK still does).
            SettingRow(
                tk("COMPANION BUTTON"), onOff(prefs.companionTab),
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.COMPANION_TAB),
                subtitle = "The game screen's buttons that open it",
            ) {
                prefs.companionTab = !prefs.companionTab
                revision++
            }.takeIf { !usesSecondScreen },
            // Game and companion trade screens; the game picks it up on resume.
            SettingRow(tk("SWAP SCREENS"), onOff(Screens.swapped(this, prefs))) {
                Screens.setSwapped(this, prefs, !Screens.swapped(this, prefs))
                revision++
            }.takeIf { usesSecondScreen },
            // Two screens played on one: the second is free for other apps, the companion opens over the game.
            SettingRow(
                tk("SINGLE SCREEN"), onOff(prefs.singleScreen), subtitle = "Second screen free; companion over the game",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.SINGLE_SCREEN),
            ) {
                prefs.singleScreen = !prefs.singleScreen
                revision++
            }.takeIf { hasSecondScreen },
            // CUSTOMIZE: the look's settings below one step at a time, a preview companion beside them (or on the second screen).
            SettingRow(
                tk("CUSTOMIZE"), null, subtitle = "Every look setting, step by step, with a preview", opensPage = true,
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.CUSTOMIZE),
            ) { startActivity(Intent(this, CustomizeActivity::class.java)) },
            // The whole app's look, RETRO or MODERN (its font with it), both screens at once.
            com.pokedaisy.app.companion.ui.viewRow { revision++ },
            // Changes the colors immediately, everywhere - the companion screen too.
            SettingRow(
                tk("THEME"), AppColors.chosen.label,
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.THEMES),
            ) {
                selector = Selector(
                    tk("THEME"), themes.map { it.label }, AppColors.chosen.label,
                    badge = { l -> tk("LIMITED").takeIf { themes.firstOrNull { it.label == l }?.season != null } },
                    icon = { com.pokedaisy.app.companion.ui.themeSwatch(it) },
                ) { l -> themes.firstOrNull { it.label == l }?.let { com.pokedaisy.app.companion.ui.theme.pickTheme(it) } }
            },
            // The game's colours on the companion and its style on the HUD while it runs, or the theme (CompanionSkins).
            com.pokedaisy.app.companion.ui.inGameRow { revision++ },
            // OFF / ON / AUTO (the device's), cycled on a tap so each look shows at once: both screens switch together.
            SettingRow(tk("DARK MODE"), DarkMode.setting.label) {
                DarkMode.set(DarkMode.setting.next())
                revision++
            },
            // The app's text: the pixel font or a smooth one (each drawn in itself), both screens at once.
            SettingRow(
                tk("FONT TYPE"), com.pokedaisy.app.companion.ui.theme.AppFonts.currentLabel, subtitle = com.pokedaisy.app.companion.ui.fontSubtitle(),
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.PIXEL_SMALL),
            ) {
                selector = Selector(
                    tk("FONT TYPE"), com.pokedaisy.app.companion.ui.theme.AppFonts.menu().map { it.label },
                    com.pokedaisy.app.companion.ui.theme.AppFonts.currentLabel,
                    font = { com.pokedaisy.app.companion.ui.fontOption(it) },
                ) { l -> if (com.pokedaisy.app.companion.ui.theme.AppFonts.pick(l)) revision++ }
            },
            // The app's text a size down or up, both screens at once.
            SettingRow(
                tk("FONT SIZE"), com.pokedaisy.app.companion.ui.theme.AppFonts.sizeLabel, subtitle = "The app's text smaller or bigger",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.FONT_SIZE)
                    ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.MORE_FONT_SIZES),
            ) {
                selector = Selector(
                    tk("FONT SIZE"), com.pokedaisy.app.companion.ui.theme.AppFontSize.entries.map { it.label },
                    com.pokedaisy.app.companion.ui.theme.AppFonts.size.label,
                    badge = { l ->
                        com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.MORE_FONT_SIZES)
                            .takeIf { l == com.pokedaisy.app.companion.ui.theme.AppFontSize.CUSTOM.label }
                    },
                ) { l ->
                    com.pokedaisy.app.companion.ui.theme.AppFontSize.entries.firstOrNull { it.label == l }?.let {
                        com.pokedaisy.app.companion.ui.theme.AppFonts.changeSize(it)
                        // MORE SIZES: its slider at once, the text resizing as it moves.
                        if (it == com.pokedaisy.app.companion.ui.theme.AppFontSize.CUSTOM) selector = Selector(tk("MORE SIZES"), emptyList(), "", slider = {
                            com.pokedaisy.app.companion.ui.fontSizeLabel() to com.pokedaisy.app.companion.ui.fontSizeSlider { revision++ }
                        }) {}
                        revision++
                    }
                }
            },
            // The player's own themes, fonts and background pictures.
            SettingRow(
                tk("MY LOOK"), null, subtitle = "Your own themes, fonts and backgrounds", opensPage = true,
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.MY_LOOK),
            ) { screen = Screen.MY_LOOK },
            // MENU BAR / MENU BAR SIZE: the library's GAMES / TOOLS / SETTINGS (here too) on any side, or icons alone.
            com.pokedaisy.app.companion.ui.theme.CustomLook.let { look ->
                SettingRow(tk("MENU BAR"), tk(look.menuBarPlace.label), subtitle = "Where GAMES, TOOLS and SETTINGS sit",
                    labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.TAB_BAR_PLACE)) {
                    selector = Selector(tk("MENU BAR"), MenuBarPlace.entries.map { it.label }, look.menuBarPlace.label) { l ->
                        MenuBarPlace.entries.firstOrNull { it.label == l }?.let { look.changeMenuBar(place = it) }
                        revision++
                    }
                }
            },
            SettingRow(tk("MENU BAR SIZE"), if (com.pokedaisy.app.companion.ui.theme.CustomLook.menuBarCompact) tk("COMPACT") else tk("NORMAL"),
                subtitle = "COMPACT: the icons alone",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.TAB_BAR_PLACE)) {
                com.pokedaisy.app.companion.ui.theme.CustomLook.let { it.changeMenuBar(compact = !it.menuBarCompact) }
                revision++
            },
            // The game's frames per second and the app's CPU share, in the game's corner.
            SettingRow(tk("FPS / CPU"), onOff(prefs.showPerformance), subtitle = "Speed and CPU use in the game's corner") {
                prefs.showPerformance = !prefs.showPerformance
                revision++
            },
            groupTitle(tk("LIBRARY")),
            // On: a game opens where it was left. Off: at its title screen, from the save.
            SettingRow(tk("RESUME GAMES"), onOff(prefs.autoResume), subtitle = "Open a game right where you left it") {
                prefs.autoResume = !prefs.autoResume
                revision++
            },
            // A resume snapshot every few minutes of play too, for a crash or a flat battery: off unless picked.
            SettingRow(
                tk("AUTO STATE"), if (prefs.autoStateMinutes <= 0) tk("OFF") else tr("EVERY {0} MIN", prefs.autoStateMinutes),
                enabled = prefs.autoResume, subtitle = "A resume snapshot while you play, in case the app closes",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.AUTO_STATE),
            ) {
                val choices = listOf(0, 1, 5, 10)
                val labels = choices.map { if (it <= 0) tk("OFF") else tr("EVERY {0} MIN", it) }
                val now = prefs.autoStateMinutes
                selector = Selector(tk("AUTO STATE"), labels, labels[choices.indexOf(now).coerceAtLeast(0)]) { picked ->
                    prefs.autoStateMinutes = choices[labels.indexOf(picked).coerceAtLeast(0)]
                    revision++
                }
            },
            // The library's names: the game's own, or the file's.
            SettingRow(
                tk("GAME NAMES"), if (prefs.libraryFileNames) tk("FILE NAME") else tk("GAME TITLE"), subtitle = "How the library names your games",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GAME_NAMES),
            ) {
                prefs.libraryFileNames = !prefs.libraryFileNames
                revision++
            },
            // Under a game's name in the list: its file's name where two games' names match (the default), the whole path, or none.
            SettingRow(
                tk("GAME PATHS"), com.pokedaisy.app.companion.LibraryPathMode.of(prefs.libraryPathMode).label,
                subtitle = "What shows under a game's name in the list",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GAME_PATHS),
            ) {
                val modes = com.pokedaisy.app.companion.LibraryPathMode.entries
                selector = Selector(tk("GAME PATHS"), modes.map { it.label }, com.pokedaisy.app.companion.LibraryPathMode.of(prefs.libraryPathMode).label) { l ->
                    prefs.libraryPathMode = modes.first { it.label == l }.id
                }
            },
            // Leaves out what the companion can't read; the games stay in their folders.
            SettingRow(
                tk("SUPPORTED ONLY"), onOff(prefs.librarySupportedOnly), subtitle = "Hide games the companion can't read",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.SUPPORTED_ONLY),
            ) {
                prefs.librarySupportedOnly = !prefs.librarySupportedOnly
                revision++
            },
            // Two screens: the game list on one, the game you're on (its media) on the other. X swaps them.
            SettingRow(tk("DUAL-SCREEN LAUNCHER"), onOff(prefs.dualScreenLauncher), subtitle = "Game list on one screen, its art on the other") {
                prefs.dualScreenLauncher = !prefs.dualScreenLauncher
                revision++
            }.takeIf { hasSecondScreen },
            SettingRow(tk("COVER ART"), onOff(prefs.steamGridDbApiKey != null || prefs.raWebApiKey != null), opensPage = true, subtitle = "Box art from RetroAchievements and SteamGridDB") { screen = Screen.COVER_ART },
            // Every game's media (box art, screenshots, logos, videos, facts): first for covers, and the launcher's other screen.
            SettingRow("ScreenScraper", prefs.screenScraperAccount?.user?.uppercase() ?: tk("OFF"), opensPage = true) {
                ssLogin.refresh(prefs) { r -> runOnUiThread { r() } }
                screen = Screen.SCREENSCRAPER
            }.takeIf { ScreenScraperClient.enabled },
            SettingRow(tk("FOLDERS"), null, opensPage = true, subtitle = "Where ROMs, saves and states live", labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.ROMS_FOLDERS)) { screen = Screen.FOLDERS },
            SettingRow(tk("HIDDEN GAMES"), prefs.hiddenRoms.count { File(it).isFile }.takeIf { it > 0 }?.toString() ?: tk("NONE"), opensPage = true) { screen = Screen.HIDDEN },
            // Files that teach the app a game it doesn't support yet (docs/plans/game-kits.md), behind their flag.
            SettingRow(
                tk("GAME KITS"), gameKits.value(), opensPage = true, subtitle = "Add support for a game from a file",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GAME_KITS),
            ) { screen = Screen.GAME_KITS }.takeIf { FeatureFlags.gameKits(this@SettingsActivity) },
            // A game's GameShark / Action Replay / CodeBreaker codes, on their own page.
            SettingRow(tk("CHEATS"), onOff(prefs.cheatsEnabled), opensPage = true) { screen = Screen.CHEATS },
            // The tools (PATCH A ROM, LINK PLAY, SAVE EDITOR, TRADE SAVES) are the library's TOOLS tab, not rows here (the user's
            // call, 2026-11-03: they have a tab of their own).
            groupTitle(tk("ONLINE")),
            // Signed in = on; the account's name, else OFF.
            SettingRow(
                "RetroAchievements", prefs.raUsername?.uppercase() ?: tk("OFF"), labelBadge = tk("BETA"),
                labelIcon = { GoldTrophy() }, opensPage = true,
            ) { screen = Screen.ACHIEVEMENTS },
            *coopRows().toTypedArray(),
            *cloud.homeRows { screen = Screen.CLOUD }.toTypedArray(),
            // Which map the companion's MAP and the HUD's minimap start on (AreaMapChoice.mode; regrouped under COMPANION).
            com.pokedaisy.app.companion.ui.mapOpensOnRow {
                val modes = com.pokedaisy.app.companion.ui.MapOpensOn.entries
                val choice = com.pokedaisy.app.companion.ui.AreaMapChoice
                selector = Selector(tk("MAP OPENS ON"), modes.map { it.label }, choice.mode.label) { l -> choice.pick(modes.first { it.label == l }) }
            },
            groupTitle(tk("CONTROLS")),
            SettingRow(tk("GAME BUTTONS"), null, subtitle = "Key bindings: which button presses A, B, START...", opensPage = true) { screen = Screen.CONTROLS },
            SettingRow(tk("HOTKEYS"), onOff(prefs.hotkeysEnabled), opensPage = true, subtitle = "Button combos for states, FF and more") { screen = Screen.HOTKEYS },
            SettingRow(tk("QUICK MENU"), null, subtitle = "Actions on a held button", labelBadge = com.pokedaisy.app.companion.ui.quickMenuBadge(), opensPage = true) { screen = Screen.QUICK_MENU },
            // The on-screen buttons: when they show, layouts, size, extras, EDIT LAYOUT; the game picks it up on resume.
            SettingRow(tk("TOUCH CONTROLS"), prefs.touchControlsStyle.show.label, labelBadge = com.pokedaisy.app.companion.ui.touchControlsBadge(), opensPage = true, subtitle = "The on-screen buttons: layout, look, skins") { screen = Screen.TOUCH },
            groupTitle(tk("APP")),
            // Tap: look for a newer release on the website now.
            SettingRow(tk("VERSION"), if (updates.checking) tk("CHECKING…") else BuildConfig.VERSION_NAME) { updates.check(manual = true) },
            // The updater offers betas and release candidates too (the website's pre-releases); turning it on looks at once.
            run {
                val beta = prefs.betaUpdates(runningBeta = '-' in BuildConfig.VERSION_NAME)
                SettingRow(
                    tk("BETA UPDATES"), onOff(beta), subtitle = "Try new versions before everyone else",
                    labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.BETA_UPDATES),
                ) {
                    prefs.setBetaUpdates(!beta)
                    if (!beta) updates.check()
                    revision++
                }
            },
            // Every setting into one file, and back from one (a reinstall, another device).
            SettingRow(
                tk("SETTINGS FILE"), null, opensPage = true, subtitle = "Export your settings to a file, or import them",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.SETTINGS_FILE),
            ) { screen = Screen.SETTINGS_FILE },
            // Back to the library, which opens the first-time setup again.
            SettingRow(tk("RUN SETUP"), null, subtitle = "First-time setup again: folders, buttons, art") { prefs.setupRequested = true; finish() },
            // Opt-in crash reports (CrashReports.kt); only in builds that can send them.
            SettingRow(tk("CRASH REPORTS"), onOff(prefs.crashReportsEnabled)) {
                CrashReports.setEnabled(prefs, !prefs.crashReportsEnabled)
                revision++
            }.takeIf { CrashReports.available },
            // A card now and then about a feature the player hasn't found (FeatureTips), in game.
            com.pokedaisy.app.companion.ui.tipsRow(prefs.tips) { on ->
                prefs.tips = on
                com.pokedaisy.app.companion.FeatureTips.scheduler?.enabled = on
                revision++
            },
            // The GPL's notices and every bundled component's license.
            SettingRow(tk("LICENSES"), null, opensPage = true) { screen = Screen.LICENSES },
            // AUTO: the ROM's language in game, the device's here. Applies at once, both screens.
            SettingRow("LANGUAGE", L10n.settingLabel(prefs.appLanguage)) {
                val opts = L10n.options
                selector = Selector("LANGUAGE", opts.map { it.second }, opts.first { it.first == prefs.appLanguage }.second) { l ->
                    prefs.appLanguage = opts.first { it.second == l }.first
                    L10n.apply(prefs.appLanguage, null)
                }
            },
            // PokeDaisy's Discord server in the browser (or the Discord app).
            SettingRow(
                "DISCORD", null,
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.DISCORD), labelIcon = { DiscordMark() },
            ) { openUrl(Discord.URL) },
            // Something went wrong: the app's log, the device and the settings to us, for a code to paste (BugReports).
            SettingRow(
                tk("SEND A BUG REPORT"), null, opensPage = true, subtitle = "What the app noted, so we can fix what went wrong",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.BUG_REPORTS),
            ) { screen = Screen.BUG_REPORT },
            // The manual (docs/manual, served by the website), readable offline once fetched.
            SettingRow(tk("HELP"), null, opensPage = true) { screen = Screen.HELP },
        )))
        // Search: every row whose name, value or keywords (SETTING_KEYWORDS: "rebind", "keybinds"...) match.
        // D-pad focus starts on the first setting (it used to land on the search box first), once per visit to Settings;
        // B / BACK in the search box comes back there too.
        val firstRow = remember { androidx.compose.ui.focus.FocusRequester() }
        androidx.compose.runtime.DisposableEffect(firstRow) {
            homeFirstRow = firstRow
            onDispose { if (homeFirstRow === firstRow) homeFirstRow = null; homeHasFocus = false }
        }
        // Once the window has the focus (asked before, it went nowhere). A new window starts in touch mode, where
        // nothing takes the focus and the first D-pad press only leaves touch mode: switch to keys first.
        val windowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
        val inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
        LaunchedEffect(windowFocused) {
            if (homeFocused || !windowFocused) return@LaunchedEffect
            androidx.compose.runtime.withFrameNanos { }
            inputMode.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard)
            if (runCatching { firstRow.requestFocus() }.isSuccess) homeFocused = true
        }
        com.pokedaisy.app.companion.ui.AppSettingsHome(rows, m, searchQuery, { searchQuery = it },
            modifier = Modifier.onFocusChanged { homeHasFocus = it.hasFocus }, scroll = homeScroll, lazy = homeList,
            firstRowFocus = firstRow)
    }

    /** SHADERS: what the game is drawn through, like the companion's page; the game picks it up on resume. */
    @Composable
    private fun ShadersScreen(m: GbaTextMetrics) {
        @Suppress("UNUSED_EXPRESSION") revision
        val smoothingAvailable = remember { GlCaps.gles3(this) }
        val rows = listOf(
            // NONE / LCD grid / LCD PAPER / SCANLINES / CRT.
            // Each tap steps to the next filter, like the companion's.
            SettingRow(tk("FILTER"), prefs.screenFilter.label) {
                prefs.screenFilter = prefs.screenFilter.next()
                revision++
            },
            // SOFT / MEDIUM / STRONG, cycling too; greyed out for a filter with no grid.
            SettingRow(tk("GRID"), prefs.gridStrength.label, enabled = prefs.screenFilter.hasGrid) {
                if (prefs.screenFilter.hasGrid) {
                    prefs.gridStrength = prefs.gridStrength.next()
                    revision++
                }
            },
            // OFF / xBRZ / xBR / SCALEFX, cycling too: smooths the game's edges before FILTER (the game only).
            SettingRow(tk("SMOOTHING"), if (smoothingAvailable) prefs.smoothing.label else tk("N/A"), enabled = smoothingAvailable) {
                if (smoothingAvailable) {
                    prefs.smoothing = prefs.smoothing.next()
                    revision++
                }
            },
            // The colours as the GBA's own LCD showed them; stacks with any filter.
            SettingRow(tk("GBA COLORS"), if (prefs.gbaColors) tk("ON") else tk("OFF")) {
                prefs.gbaColors = !prefs.gbaColors
                revision++
            },
            // The GBA's screen with no light of its own: white shows its backing, dark pixels cast a shadow; stacks too.
            SettingRow(
                tk("UNLIT SCREEN"), if (prefs.unlitScreen) tk("ON") else tk("OFF"),
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.UNLIT_SCREEN),
            ) {
                prefs.unlitScreen = !prefs.unlitScreen
                revision++
            },
            // FILTER and GBA COLORS over the companion too (and the status bar).
            SettingRow(tk("ON COMPANION"), if (prefs.companionShaders) tk("ON") else tk("OFF")) {
                prefs.companionShaders = !prefs.companionShaders
                revision++
            },
        )
        Column(Modifier.fillMaxWidth()) {
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f, fill = false)) {
                GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() })
            }
        }
    }

    /** FIELD HUD: the HUD over the overworld, like the companion's page; the game picks it up on resume. */
    @Composable
    private fun FieldHudScreen(m: GbaTextMetrics) {
        @Suppress("UNUSED_EXPRESSION") revision
        val rows = com.pokedaisy.app.companion.ui.flaggedRows(com.pokedaisy.app.companion.ui.fieldHudRows(
            prefs.fieldHud, prefs.fieldHudStyle,
            setOn = { prefs.fieldHud = it; revision++ },
            setStyle = { prefs.fieldHudStyle = it; revision++ },
        ), "FIELD_HUD")
        Column(Modifier.fillMaxWidth()) {
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f, fill = false)) {
                GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() })
            }
        }
    }

    /**
     * TOUCH CONTROLS: the companion's page (the preview, the rows); EDIT LAYOUT here moves the buttons over a stand-in of
     * the game's screen laid out for the way the phone is held now. The game picks it all up on resume.
     */
    @Composable
    private fun TouchScreen(m: GbaTextMetrics) {
        @Suppress("UNUSED_EXPRESSION") revision
        val style = prefs.touchControlsStyle
        val skins = remember(revision) { skinStore.list() }
        val rows = com.pokedaisy.app.companion.ui.flaggedRows(com.pokedaisy.app.companion.ui.touchControlsRows(
            style, set = { prefs.touchControlsStyle = it; revision++ },
            onEdit = { touchEditing = true },
            underGame = prefs.portraitCompanionUnderGame.takeIf { !usesSecondScreen },
            setUnderGame = { prefs.portraitCompanionUnderGame = it; revision++ },
            expand = prefs.gameAspect == com.pokedaisy.app.companion.GameAspect.WIDE, touchShown = touchWouldShow(style),
            skins = skins, skinUi = touchSkinUi, onImportSkin = { pickSkin.launch(arrayOf("*/*")) },
            feel = { TouchHaptics.buzz(this, it) },
        ), "TOUCH")
        val shot by produceState<ImageBitmap?>(null) {
            value = withContext(Dispatchers.IO) {
                runCatching { newestStateThumb()?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }.getOrNull()
            }
        }
        com.pokedaisy.app.companion.ui.TouchControlsPage(
            touchStage(androidx.compose.ui.platform.LocalDensity.current.density), style, shot, m, Modifier.fillMaxSize(),
            underGame = prefs.portraitCompanionUnderGame, portraitRatio = prefs.portraitCompanionRatio,
            expand = prefs.gameAspect == com.pokedaisy.app.companion.GameAspect.WIDE, touchShown = touchWouldShow(style),
            skins = skins, skinUi = touchSkinUi, setStyle = { prefs.touchControlsStyle = it; revision++ },
            onDeleteSkin = { skin ->
                if (skinImports.delete(skin.id)) revision++
            },
        ) { mod ->
            OptionListWindow(m, mod) {
                GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() })
            }
        }
    }

    /** Whether a game opened now would show the touch controls (SHOW, and AUTO's controller check). */
    private fun touchWouldShow(style: com.pokedaisy.app.companion.TouchControlsStyle) = when (style.show) {
        com.pokedaisy.app.companion.TouchShow.ALWAYS -> true
        com.pokedaisy.app.companion.TouchShow.NEVER -> false
        com.pokedaisy.app.companion.TouchShow.AUTO -> !Controllers.anyConnected()
    }

    /** This screen as the game's would be laid out (no game open here): its size, the companion's place upright,
     * EXPAND with UNDER GAME's strip for the controls. */
    private fun touchStage(density: Float): com.pokedaisy.app.companion.TouchStage {
        val style = prefs.touchControlsStyle
        val expand = prefs.gameAspect == com.pokedaisy.app.companion.GameAspect.WIDE
        val w = rootSize.width.toFloat()
        val h = rootSize.height.toFloat()
        val strip = if (h > w && prefs.portraitCompanionUnderGame && touchWouldShow(style))
            com.pokedaisy.app.companion.ui.TouchGeometry.naturalHeight(style, w, density) else 0
        return com.pokedaisy.app.companion.ui.simulateTouchStage(
            w, h, density,
            portraitRatio = prefs.portraitCompanionRatio, underGame = prefs.portraitCompanionUnderGame,
            expand = expand, padStrip = strip,
        )
    }

    /** QUICK MENU: which actions it shows, like the companion's page; its button is HOTKEYS' QUICK MENU. */
    @Composable
    private fun QuickMenuScreen(m: GbaTextMetrics) {
        @Suppress("UNUSED_EXPRESSION") revision
        val binding = remember(revision) { Hotkeys.load(controlsDir).rawBindings[Hotkeys.Action.QUICK_MENU].orEmpty() }
        val rows = com.pokedaisy.app.companion.ui.quickMenuRows(
            prefs.quickMenuActions, binding.joinToString(", ") { it.replace("BUTTON_", "").replace('_', ' ') }, prefs.quickMenuStyle, prefs.quickMenuLabels,
            setShown = { prefs.quickMenuActions = it; revision++ },
            setStyle = { prefs.quickMenuStyle = it; revision++ },
            setLabels = { prefs.quickMenuLabels = it; revision++ },
            onHotkey = { screen = Screen.HOTKEYS },
        )
        Column(Modifier.fillMaxWidth()) {
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f, fill = false)) {
                GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() })
            }
        }
    }

    // ---- overlays -----------------------------------------------------------

    /** SCREEN > OVERLAY's imports (overlay/Overlays.kt), beside the game's other files. */
    private val overlayStore by lazy { OverlayStore(filesRoot) }
    private val overlayImports by lazy { OverlayImportSession(overlayStore) }
    private var overlayRemoveMode by mutableStateOf(false)
    /** An import's result to show (title, message). */
    private var overlayNotice by mutableStateOf<Pair<String, String>?>(null)
    /** A .cfg picked without its image: asks for it ([pickOverlayImage]). */
    private var overlayNeeds by mutableStateOf<OverlayStore.Result.NeedsImage?>(null)
    /** The imported overlay (id, label) REMOVE asks about. */
    private var removingOverlay by mutableStateOf<Pair<String, String>?>(null)
    /** REMOVE ALL's confirm is up. */
    private var removingAllOverlays by mutableStateOf(false)

    /** TOUCH CONTROLS > SKINS: the imported Delta skins, their pick-lists, IMPORT SKIN's file picker. */
    private val skinStore by lazy { com.pokedaisy.app.companion.DeltaSkinStore(filesDir.toOkioPath() / "skins") }
    private val skinImports by lazy {
        TouchSkinSession(skinStore, { prefs.touchControlsStyle }, { prefs.touchControlsStyle = it })
    }
    private val touchSkinUi = com.pokedaisy.app.companion.ui.TouchSkinUi()
    private val pickSkin = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { importSkin(it) } }

    /** GAME KITS (docs/plans/game-kits.md): its page and windows; ADD A GAME KIT's file picker. */
    private val pickGameKit: androidx.activity.result.ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { gameKits.import(it) } }
    internal val gameKits: GameKitsPage by lazy { GameKitsPage(this, { runOnUiThread(it) }) { pickGameKit.launch(arrayOf("*/*")) } }

    /** IMPORT SKIN: the picked .deltaskin (or a zip of them) into files/skins/; one new skin is picked for its system. */
    private fun importSkin(uri: Uri) {
        Thread {
            // The store reads a zip from a file: the picked document is copied into the cache first.
            val temp = runCatching { java.io.File.createTempFile("skin-import-", ".deltaskin", cacheDir) }.getOrNull()
            val result = try {
                val copied = runCatching {
                    if (temp == null) null else contentResolver.openInputStream(uri)?.use { input ->
                        temp.outputStream().use { input.copyTo(it) }
                        temp.toOkioPath()
                    }
                }.getOrNull()
                skinImports.import(copied)
            } finally { temp?.delete() }
            runOnUiThread {
                touchSkinUi.notice = skinImports.complete(result)
                revision++
            }
        }.start()
    }

    private val importOverlayFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        overlayImports.cancel()
        if (uris.isNotEmpty()) importOverlays(uris, emptyList())
    }
    private val pickOverlayImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val pending = overlayImports.takePendingImage()
        if (uri != null && pending.isNotEmpty()) importOverlays(listOf(uri), pending)
    }

    /**
     * OVERLAY: NONE and the built-in frames, then the player's imports - tap one to use it (the game shows it at
     * once from the companion's SETTINGS, or when it next opens from here). IMPORT FILE takes RetroArch overlays
     * (.cfg + its PNG, a .zip of them) and PNGs; REMOVE turns the imports' taps into removes.
     */
    @Composable
    private fun OverlaysScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        @Suppress("UNUSED_EXPRESSION") revision
        val choices = overlayChoices(overlayStore)
        val current = choices.firstOrNull { it.first.key == prefs.overlay }?.first?.key ?: OverlayChoice.None.key
        val imported = choices.filter { it.first is OverlayChoice.Imported }
        val rows = com.pokedaisy.app.companion.ui.overlayChoiceRows(
            choices.map { (choice, label) -> choice.key to label }, current, overlayRemoveMode,
            pick = { prefs.overlay = it; revision++ }, remove = { id, label -> removingOverlay = id to label },
        )
        Column(Modifier.fillMaxSize()) {
            Hint(
                tr(
                    "A frame around the game. {0} and {1} are PokéDaisy's own. {2} adds yours: a RetroArch overlay (.cfg with its PNG), a .zip of them, or a PNG with a see-through screen.",
                    tr("DAISY"), tr("BEZEL"), tr("IMPORT FILE"),
                ),
                m, small,
            )
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
                GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() })
            }
            Spacer(Modifier.height(m.u * 4))
            Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                OptionButton(tk("IMPORT FILE"), m, emphasis = true, onClick = {
                    overlayRemoveMode = false
                    importOverlayFiles.launch(arrayOf("*/*"))
                })
                Spacer(Modifier.weight(1f))
                if (imported.isNotEmpty()) {
                    // REMOVE's mode: one tap per overlay, or all of them at once (asked first).
                    if (overlayRemoveMode) OptionButton(tk("REMOVE ALL"), m, onClick = { removingAllOverlays = true })
                    OptionButton(if (overlayRemoveMode) tk("DONE") else tk("REMOVE"), m, onClick = { overlayRemoveMode = !overlayRemoveMode })
                }
            }
        }
    }

    /** Reads the picked files (plus [earlier] ones, waiting for their image) and imports them, off the UI thread. */
    private fun importOverlays(uris: List<Uri>, earlier: List<OverlayStore.Picked>) {
        Thread {
            var tooBig = false
            val picked = earlier + uris.mapNotNull { uri ->
                val name = RomUris.displayName(this, uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: return@mapNotNull null
                // A real path lets a .cfg's images be read from beside it (with All files access).
                val path = RomUris.originalPath(this, uri)?.takeIf { it.startsWith("/") }
                val file = runCatching {
                    contentResolver.openInputStream(uri)?.source()?.use { OverlayStore.readPicked(name, it, path) }
                }.getOrNull()
                if (file == null) tooBig = true
                file
            }
            val reason = if (tooBig) OverlayStore.Reason.TOO_BIG else OverlayStore.Reason.NOTHING_USABLE
            val imported = overlayImports.import(picked, reason)
            runOnUiThread {
                val completed = overlayImports.complete(imported, prefs.overlay)
                prefs.overlay = completed.selection
                overlayNotice = completed.notice
                overlayNeeds = completed.needsImage
                revision++
            }
        }.start()
    }


    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(this, tr("No browser to open {0}", url), Toast.LENGTH_LONG).show() }
    }

    /** Explanatory text in its own small window, above a page's list. */
    @Composable
    private fun Hint(text: String, m: GbaTextMetrics, small: GbaTextMetrics) = com.pokedaisy.app.companion.ui.PageHint(text, m, small)

    // ---- RetroAchievements --------------------------------------------------

    @Composable
    private fun AchievementsScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        // RAOfflineProxy's row reads its state as it is now (it may have been started since).
        LaunchedEffect(Unit) { com.pokedaisy.app.achievements.RaOfflineProxy.refresh(this@SettingsActivity) }
        com.pokedaisy.app.companion.ui.RaAccountScreen(
            RetroAchievements.account, prefs, m, small,
            proxy = com.pokedaisy.app.achievements.RaOfflineProxy.choice.value,
            onProxy = { com.pokedaisy.app.achievements.RaOfflineProxy.set(this, it) },
        )
    }

    // ---- co-op --------------------------------------------------------------

    /** CO-OP's pages and their state (PAIR, PARTNERS, RELAY); internal for ui-preview's stand-in ([CoopSettingsPages.preview]). */
    internal val coop by lazy { androidCoopSettings(this, { prefs }) { revision++ } }

    /** CLOUD SYNC's pages (hidden while [com.pokedaisy.app.cloud.Cloud.available] says no); internal for ui-preview. */
    internal val cloud by lazy {
        CloudSettingsPages(this, { prefs }, { RomFolder.libraryRoms(this, prefs) }, leave = { if (cloudOnly) finish() else screen = Screen.HOME }) { revision++ }
    }

    /** The CO-OP group, only while the co-op flag is on; the companion's SETTINGS has the same rows in the same place. */
    private fun coopRows(): List<SettingRow> {
        if (!FeatureFlags.coop(this)) return emptyList()
        fun onOff(on: Boolean) = if (on) tk("ON") else tk("OFF")
        return listOf(
            groupTitle(tk("CO-OP")),
            SettingRow(
                tk("PAIR"), null, labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.COOP),
                opensPage = true, subtitle = "Link one of your Emerald saves with a friend's",
            ) { openCoopPair(null) },
            SettingRow(tk("PARTNERS"), coop.pairs.size.takeIf { it > 0 }?.toString() ?: tk("NONE"), opensPage = true) { screen = Screen.COOP_PARTNERS },
            com.pokedaisy.app.companion.ui.nearbyRangeRow(
                prefs.coopNearbyRange,
                { title, choices, current, onPick -> selector = Selector(title, choices, current) { onPick(it); revision++ } },
            ) { prefs.coopNearbyRange = it },
            SettingRow(tk("RELAY"), CoopRelay.rowValue(prefs.coopRelayUrl, BuildConfig.COOP_RELAY_URL), opensPage = true) { screen = Screen.COOP_RELAY },
            SettingRow(tk("RELAY ONLY"), onOff(prefs.coopRelayOnly), subtitle = "Hide your IP address from your partner") {
                if (CoopSession.bind(this, prefs).changeRelay { prefs.coopRelayOnly = !prefs.coopRelayOnly }) revision++
            },
            // PLAY TOGETHER ONLY: no game runs behind this screen, so it only says it needs one (the row is the game's SETTINGS').
            *listOfNotNull(
                com.pokedaisy.app.companion.ui.coopLockRow(
                    com.pokedaisy.app.companion.coop.lock.CoopLockUi(refusal = com.pokedaisy.app.companion.coop.lock.LockRefusal.NOT_CONNECTED),
                    object : com.pokedaisy.app.companion.coop.lock.CoopLockActions {
                        override fun propose() {}
                        override fun accept() {}
                        override fun decline() {}
                        override fun turnOff() {}
                    },
                    "",
                ) {},
            ).toTypedArray(),
        )
    }

    private fun openCoopPair(ticket: String?) {
        coop.open(ticket)
        screen = if (ticket == null) Screen.COOP_PAIR else Screen.COOP_JOIN
    }

    // ---- cheats -------------------------------------------------------------

    /** The game CHEATS shows (its library menu's, else the last one played), its CRC once
     * worked out, and its cheats (cheats/Cheats.kt). */
    private var cheatRom by mutableStateOf<File?>(null)
    private var cheatCrc by mutableStateOf<String?>(null)
    /** The CHEATS page's game is a DS cart: Action Replay DS codes, checked as such (cheats.DsCheats). */
    private var cheatDs by mutableStateOf(false)
    private var cheatSession by mutableStateOf<com.pokedaisy.app.companion.GameCheats?>(null)
    private val cheatList get() = cheatSession?.list.orEmpty()
    private var cheatRemoveMode by mutableStateOf(false)
    private var removingCheat by mutableStateOf<Int?>(null)
    /** A title + message to show over CHEATS (an import's result, a file that isn't one; internal for ui-preview). */
    internal var cheatNotice by mutableStateOf<Pair<String, String>?>(null)

    private fun saveCheats(list: List<Cheat>) {
        cheatSession?.save(list)
        revision++
    }

    /**
     * CHEATS: the master switch, which game, ADD CODE (typed) and IMPORT FILE (a
     * RetroArch .cht or mGBA .cheats), then the game's cheats - tap one to turn it on
     * or off; REMOVE turns the taps into removes. The game loads them when it starts
     * (and live from the companion's SETTINGS > CHEATS).
     */
    @Composable
    private fun CheatsScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        @Suppress("UNUSED_EXPRESSION") revision
        val games = remember { RomFolder.libraryRoms(this@SettingsActivity, prefs) }
        val rom = cheatRom ?: remember(games) { prefs.lastRomPath?.let(::File)?.takeIf { it.isFile } ?: games.firstOrNull() }
        LaunchedEffect(rom) {
            cheatCrc = null
            cheatSession = null
            val crc = rom?.let { withContext(Dispatchers.IO) { cheatCrcOf(it) } }
            cheatDs = rom != null && withContext(Dispatchers.IO) { runCatching { RomIdentity.isNds(rom) }.getOrDefault(false) }
            cheatCrc = crc
            cheatSession = crc?.let { c -> withContext(Dispatchers.IO) {
                com.pokedaisy.app.companion.GameCheats(true,
                    openStore = { CheatStore.forCrc(filesDir.toOkioPath(), c) }, enabled = { false }, submit = {}).also {
                    // A DS game: a cheat database (usrcheat.dat) imports this game's codes.
                    if (cheatDs) it.dsCode = runCatching { RomIdentity.ndsGameCode(rom!!) }.getOrNull()?.takeIf { c2 -> c2.length == 4 }
                    it.start()
                }
            } }
        }
        val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importCheats(uri)
        }
        fun onOff(on: Boolean) = if (on) tk("ON") else tk("OFF")
        val master = prefs.cheatsEnabled
        val ready = rom != null && cheatCrc != null
        val rows = buildList {
            add(SettingRow(tk("CHEATS"), onOff(master), subtitle = "GameShark, Action Replay and CodeBreaker codes") { prefs.cheatsEnabled = !master; revision++ })
            add(SettingRow(tk("GAME"), rom?.let { GameTitles.label(this@SettingsActivity, prefs, it) } ?: tk("NONE")) {
                if (games.isEmpty()) return@SettingRow
                val labels = games.map { GameTitles.label(this@SettingsActivity, prefs, it) }
                val current = rom?.let { games.indexOf(it) }?.takeIf { it >= 0 }?.let { labels[it] } ?: ""
                selector = Selector(tk("GAME"), labels, current) { l -> cheatRom = games[labels.indexOf(l)]; cheatRemoveMode = false }
            })
            add(groupTitle(tk("CODES")))
            when {
                rom == null -> add(SettingRow(tk("NO GAMES IN THE LIBRARY"), null, enabled = false) {})
                cheatCrc == null -> add(SettingRow(tk("LOADING…"), null, enabled = false) {})
                cheatList.isEmpty() -> add(SettingRow(tk("NO CHEATS FOR THIS GAME"), null, enabled = false) {})
                else -> cheatList.forEachIndexed { i, c ->
                    if (cheatRemoveMode) add(SettingRow(c.name, tk("REMOVE")) { removingCheat = i })
                    // Greyed out with the master switch off, like HOTKEYS' binds.
                    else add(SettingRow(c.name, onOff(c.enabled), enabled = master) {
                        saveCheats(cheatList.toMutableList().also { it[i] = c.copy(enabled = !c.enabled) })
                    })
                }
            }
        }
        Column(Modifier.fillMaxSize()) {
            Hint(
                tr("A cheat can break a save, so the save is backed up every time a game starts (RESTORE BACKUP in its library menu). Achievements pause while a cheat is on."),
                m, small,
            )
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
                GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() })
            }
            Spacer(Modifier.height(m.u * 4))
            // Under the list, like HIDDEN GAMES' SHOW ALL, so the cheats get its rows.
            Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                OptionButton(tk("ADD CODE"), m, emphasis = true, enabled = ready, onClick = { cheatRemoveMode = false; screen = Screen.CHEAT_ADD })
                OptionButton(tk("IMPORT FILE"), m, enabled = ready, onClick = { importFile.launch(arrayOf("*/*")) })
                Spacer(Modifier.weight(1f))
                if (cheatList.isNotEmpty()) {
                    OptionButton(if (cheatRemoveMode) tk("DONE") else tk("REMOVE"), m, onClick = { cheatRemoveMode = !cheatRemoveMode })
                }
            }
        }
    }

    /** IMPORT FILE: reads the picked file and adds its cheats (all OFF), saying what came in and what didn't. */
    private fun importCheats(uri: Uri) {
        val session = cheatSession ?: return
        val ds = cheatDs
        val name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')?.ifBlank { null } ?: tk("CHEAT")
        Thread {
            val result = runCatching {
                contentResolver.openInputStream(uri)?.source()?.use { session.import(it, name, ds) }
            }.getOrNull()
            runOnUiThread {
                if (cheatSession === session) {
                    revision++
                    cheatNotice = cheatImportNotice(result)
                }
            }
        }.start()
    }

    @Composable
    private fun CheatAddScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        com.pokedaisy.app.companion.ui.CheatAddForm(m, small, cheatDs, cheatList.size + 1,
            onCancel = { screen = Screen.CHEATS },
            onAdd = { saveCheats(cheatList + it); screen = Screen.CHEATS })
    }

    // ---- hidden games -------------------------------------------------------

    /** Games hidden from the library (its menu's HIDE): tap one to show it again. */
    @Composable
    private fun HiddenScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        @Suppress("UNUSED_EXPRESSION") revision
        val hidden = remember(revision) { RomFolder.hiddenRoms(this@SettingsActivity, prefs) }
        com.pokedaisy.app.companion.ui.HiddenGamesPage(
            hidden = hidden,
            label = { GameTitles.label(this@SettingsActivity, prefs, it) },
            m = m,
            small = small,
            onUnhide = { rom -> prefs.hiddenRoms = prefs.hiddenRoms - rom.absolutePath; revision++ },
            onShowAll = { prefs.hiddenRoms = emptySet(); revision++ },
        )
    }

    /** A hard-wrapped paragraph as running text; a "- " / "(a)" / "1." line starts a new one. */
    private fun reflow(p: String): List<String> {
        val out = mutableListOf<String>()
        for (line in p.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            if (out.isEmpty() || line.matches(Regex("^([-*•]|\\(?[a-z0-9]{1,3}[.)]).*"))) out += line
            else out[out.lastIndex] = out.last() + " " + line
        }
        return out
    }

    /** LICENSES: the build's licenses.txt (NOTICE, then each component's text; "=== " starts a part). */
    @Composable
    private fun LicensesScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        val parts = remember {
            val text = runCatching { assets.open("licenses.txt").use { it.readBytes().decodeToString() } }.getOrNull()
                ?: "=== PokeDaisy\n\nGNU GPL v3 - https://pokedaisy.com"
            text.split(Regex("(?m)^=== ")).filter { it.isNotBlank() }.map { part ->
                val title = part.substringBefore('\n').trim()
                // Paragraphs reflowed: the license files are hard-wrapped at ~70 columns.
                title to part.substringAfter('\n').trim().split(Regex("\n\\s*\n"))
                    .flatMap { p -> reflow(p) }.filter { it.isNotBlank() }
            }
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            Hint(tr("PokéDaisy and the software it carries, each under its own license."), m, small)
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f, fill = false)) {
                androidx.compose.foundation.lazy.LazyColumn(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = m.u * 8, vertical = m.u * 4),
                ) {
                    parts.forEach { (title, paragraphs) ->
                        item {
                            GbaText(
                                title, OptionColors.value, OptionColors.valueShadow, m,
                                modifier = Modifier.padding(top = m.u * 4, bottom = m.u * 2),
                            )
                        }
                        paragraphs.forEach { p ->
                            item {
                                GbaText(
                                    p, OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE,
                                    modifier = Modifier.padding(bottom = m.u * 2),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- cover art (SteamGridDB) --------------------------------------------

    @Composable
    private fun CoverArtScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        var text by remember { mutableStateOf(prefs.steamGridDbApiKey ?: "") }
        var raText by remember { mutableStateOf(prefs.raWebApiKey ?: "") }
        val saved = prefs.steamGridDbApiKey != null || prefs.raWebApiKey != null

        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Hint(
                tr("Library covers are fetched once per ROM and kept on-device — nothing is bundled in the app. RetroAchievements has box art for every game with a set, SteamGridDB icons for FireRed, Emerald and the supported hacks; box art wins where there are both. Each needs your own free key: tap GET KEY, copy it from that page, paste it below and tap SAVE. Long-press a game for REPLACE COVER to pick another."),
                m, small,
            )
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column {
                    KeyLabel(tr("{0} WEB API KEY", "RetroAchievements"), m, small) { openUrl(CoverArtSync.RA_KEY_PAGE) }
                    OptionTextField(raText, { raText = it }, small, placeholder = tr("paste key here"))
                    Spacer(Modifier.height(m.u * 4))
                    KeyLabel(tr("{0} API KEY", "SteamGridDB"), m, small) { openUrl(CoverArtSync.STEAMGRIDDB_KEY_PAGE) }
                    OptionTextField(text, { text = it }, small, placeholder = tr("paste key here"))
                    Spacer(Modifier.height(m.u * 4))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                        OptionButton(
                            if (coverSync.running) tk("FETCHING…") else tk("SAVE"), m, emphasis = true, enabled = !coverSync.running,
                            onClick = {
                                prefs.steamGridDbApiKey = text
                                prefs.raWebApiKey = raText
                                revision++
                                startCoverSync(replace = false)
                            },
                        )
                        if (saved) {
                            OptionButton(
                                tk("CLEAR"), m, enabled = !coverSync.running,
                                onClick = { text = ""; raText = ""; prefs.steamGridDbApiKey = null; prefs.raWebApiKey = null; revision++ },
                            )
                            Spacer(Modifier.weight(1f))
                            OptionButton(tk("REPLACE ALL"), m, enabled = !coverSync.running, onClick = { confirmReplaceAll = true })
                        }
                    }
                }
            }

            Spacer(Modifier.height(m.u * 4))
            CoverSyncPanel(coverSync, m, small)
        }
    }

    // ---- ScreenScraper ------------------------------------------------------------

    /** Sign in / out of ScreenScraper, videos on / off, and a media pass over the library now. */
    @Composable
    private fun ScreenScraperScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        @Suppress("UNUSED_EXPRESSION") revision
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Hint(
                tr("ScreenScraper.fr has box art, screenshots, title screens, logos, videos and each game's story. With your free account, PokéDaisy fetches them once per game and keeps them on the device. Its box art comes first for library covers, and with two screens the launcher shows the game you're on, in full, on the other one."),
                m, small,
            )
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = m.u * 4)) {
                    ScreenScraperAccountPanel(
                        ssLogin, m, small,
                        onSignIn = { ssLogin.signIn(prefs, { r -> runOnUiThread { r() } }) { revision++; startCoverSync(replace = false) } },
                        onSignOut = { ssLogin.signOut(prefs); revision++ },
                        onSignUp = { openUrl(ScreenScraperClient.SIGN_UP_PAGE) },
                    )
                }
            }
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column {
                    // Videos are a few MB a game: the launcher plays them, nothing else needs them.
                    OptionLine(tk("DOWNLOAD VIDEOS"), if (prefs.screenScraperVideos) tk("ON") else tk("OFF"), selected = false, m, divider = true) {
                        prefs.screenScraperVideos = !prefs.screenScraperVideos
                        revision++
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(m.u * 4),
                        horizontalArrangement = Arrangement.spacedBy(m.u * 4),
                    ) {
                        OptionButton(
                            if (coverSync.running) tk("FETCHING…") else tr("FETCH MEDIA NOW"), m, emphasis = true,
                            enabled = !coverSync.running && ssLogin.signedInAs != null,
                            onClick = { startCoverSync(replace = false) },
                        )
                        Spacer(Modifier.weight(1f))
                        OptionButton(
                            tk("REPLACE ALL"), m, enabled = !coverSync.running && ssLogin.signedInAs != null,
                            onClick = { confirmReplaceAll = true },
                        )
                    }
                }
            }
            Spacer(Modifier.height(m.u * 4))
            CoverSyncPanel(coverSync, m, small)
        }
    }

    /** Settings > ScreenScraper's sign-in (internal for ui-preview). */
    internal val ssLogin by lazy { ScreenScraperLogin.of(prefs) }

    /** A key field's title with GET KEY beside it, opening the site's page for that key. */
    @Composable
    private fun KeyLabel(label: String, m: GbaTextMetrics, small: GbaTextMetrics, onGetKey: () -> Unit) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = m.u * 4, vertical = m.u * 2),
        ) {
            GbaText(label, OptionColors.label, OptionColors.labelShadow, m)
            Spacer(Modifier.width(m.u * 6))
            OptionButton(tr("GET KEY"), small, onClick = onGetKey)
        }
    }

    // On the activity so the REPLACE ALL confirm (drawn over the whole screen from Root) can start it.
    private val coverSync = CoverSync()
    private var confirmReplaceAll by mutableStateOf(false)

    private fun startCoverSync(replace: Boolean) = coverSync.start(this, prefs, replace)

    // ---- hotkeys / game buttons -------------------------------------------

    /** A hotkey bound to [keys] - asked first when other hotkeys have exactly that chord (MOVE takes it off them). */
    private fun bindHotkey(action: Hotkeys.Action, keys: List<Int>) {
        val taken = Hotkeys.clashes(Hotkeys.load(controlsDir).rawBindings, action, keys.map { Hotkeys.keyName(it) })
        if (taken.isEmpty()) Hotkeys.setBinding(controlsDir, action, keys)
        else hotkeyClash = HotkeyClash(action, keys, taken)
        revision++
    }

    @Composable
    private fun HotkeysScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        val hotkeys = remember(revision) { Hotkeys.load(controlsDir) }
        Column(modifier = Modifier.fillMaxWidth()) {
            Hint(
                tr("Tap a hotkey, then press one or more keys/buttons together and release — e.g. hold Select and tap R1 for a chord. BACK cancels."),
                m, small,
            )
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f, fill = false)) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    // Off, the binds stay as they are, greyed out, and every key goes to the game.
                    val on = prefs.hotkeysEnabled
                    OptionLine(
                        tk("HOTKEYS"), if (on) tk("ON") else tk("OFF"), selected = false, m, height = m.rowHeight * 1.2f,
                        labelWeight = 0.5f, divider = true,
                    ) { capture.cancel(); prefs.hotkeysEnabled = !on; revision++ }
                    Hotkeys.Action.entries.forEachIndexed { i, action ->
                        KeyBindRow(
                            action.title, hotkeys.rawBindings[action], capture, m, small,
                            divider = i < Hotkeys.Action.entries.lastIndex, enabled = on, labelBadge = action.badge,
                        ) {
                            com.pokedaisy.app.companion.KeyCapture.Request(
                                action.title, chord = true,
                                onDone = { keys -> bindHotkey(action, keys) },
                                // CLEAR leaves it unbound ("-").
                                onClear = { Hotkeys.clearBinding(controlsDir, action); revision++ },
                            )
                        }
                    }
                }
            }
            ResetToDefaults(m) { confirmReset = Reset.HOTKEYS }
        }
    }

    /** What RESET TO DEFAULTS asks about ([confirmReset]): the hotkeys or the game buttons. */
    private enum class Reset { HOTKEYS, BUTTONS }

    private var confirmReset by mutableStateOf<Reset?>(null)

    /** A page's RESET TO DEFAULTS, under its list (GitHub discussion #923: a key rebound by mistake, nothing left to fix it with). */
    @Composable
    private fun ResetToDefaults(m: GbaTextMetrics, onClick: () -> Unit) {
        Row(Modifier.fillMaxWidth().padding(top = m.u * 4), horizontalArrangement = Arrangement.End) {
            OptionButton(tk("RESET TO DEFAULTS"), m, onClick = { capture.cancel(); onClick() })
        }
    }

    @Composable
    private fun ControlsScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        val ctrls = remember(revision) { GbaControls.rawBindings(controlsDir) }
        Column(modifier = Modifier.fillMaxWidth()) {
            Hint(tr("Which physical button is each GBA button. The D-pad and analog stick always work; the D-PAD rows add more keys to them."), m, small)
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f, fill = false)) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    // Every game's buttons, then the DS games' and the GBA / Game Boy games' own.
                    GbaControls.Group.entries.forEach { group ->
                        com.pokedaisy.app.companion.ui.GroupTitleLine(group.title, m, first = group == GbaControls.Group.ALL)
                        val btns = GbaControls.Btn.entries.filter { it.group == group }
                        btns.forEachIndexed { i, btn ->
                            KeyBindRow(
                                btn.title, ctrls[btn], capture, m, small,
                                divider = i < btns.lastIndex,
                                subtitle = btn.subtitle, labelBadge = btn.badge,
                            ) { controlRequest(btn) }
                        }
                    }
                }
            }
            ResetToDefaults(m) { confirmReset = Reset.BUTTONS }
        }
    }

    private fun controlRequest(btn: GbaControls.Btn) = com.pokedaisy.app.companion.KeyCapture.Request(
        btn.title, chord = false,
        onDone = { keys -> GbaControls.setBinding(controlsDir, btn, keys.first()); revision++ },
        onClear = if (btn.canClear) ({ GbaControls.clearBinding(controlsDir, btn); revision++ }) else null,
    )

    // ---- folders --------------------------------------------------------

    /** FOLDERS: a row for each kind of folder, each on its own page (it was one long page of all four). */
    private fun folderRows(): List<SettingRow> {
        @Suppress("UNUSED_EXPRESSION") folderTick
        val roms = prefs.romsFolders
        val extra = prefs.extraSaveDirs
        return listOf(
            SettingRow(
                tk("ROMS FOLDERS"), if (roms.isEmpty()) tk("NONE") else roms.size.toString(), opensPage = true,
                subtitle = "Where the library finds your games", labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.ROMS_FOLDERS),
            ) { screen = Screen.ROMS_FOLDERS },
            SettingRow(tk("GAME SAVES"), if (prefs.savesDirOverride == null) tk("DEFAULT") else tk("CUSTOM"), opensPage = true, subtitle = "Where new saves go") {
                screen = Screen.SAVES_FOLDER
            },
            SettingRow(tk("ALSO LOOK IN"), if (extra.isEmpty()) tk("NONE") else extra.size.toString(), opensPage = true, subtitle = "More folders to find a game's save in") {
                screen = Screen.SAVE_SEARCH
            },
            SettingRow(
                tk("SAVE BACKUPS"), if (prefs.saveBackups) tk("ON") else tk("OFF"), opensPage = true,
                subtitle = "A copy of the save each time a game starts",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.SAVE_BACKUPS),
            ) { screen = Screen.BACKUPS },
            if (com.pokedaisy.app.companion.FlaggedFeatures.settingsPlus) SettingRow(
                tk("SAVE STATES"), if (prefs.statesDirOverride.isNullOrBlank()) tk("DEFAULT") else tk("CUSTOM"), opensPage = true,
                subtitle = "Every game's states and their pictures",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.STATES_FOLDER),
            ) { screen = Screen.STATES_FOLDER }
            else SettingRow(tk("SAVE STATES"), statesSize()?.let(::humanSize).orEmpty(), opensPage = true) {
                screen = Screen.STATES_FOLDER
            },
        )
    }

    /** Every state's bytes, added up off the UI thread (one file stat each: FOLDERS froze on a big folder once), worked out
     * again when FOLDERS changes ([folderTick]); null until then (the row's value blank). */
    private var statesBytes by mutableStateOf<Pair<Int, Long>?>(null)
    private fun statesSize(): Long? {
        val tick = folderTick
        val known = statesBytes
        if (known == null || known.first != tick) {
            if (statesSizing != tick) {
                statesSizing = tick
                UiWork.run({ statesDir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }) { r ->
                    r.getOrNull()?.let { statesBytes = tick to it }
                }
            }
        }
        return known?.second
    }
    private var statesSizing = -1

    /** The states folder in use (Settings > FOLDERS > SAVE STATES). */
    private val statesDir get() = SaveStates.root(this, prefs).apply { mkdirs() }

    /** ROMS FOLDERS: the linked folders, each with its games' count. No file list or delete buttons here - those
     * are the player's own files, not ours. */
    @Composable
    private fun RomsFoldersScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        val tick = folderTick
        val pick = rememberLauncherForActivityResult(StorageAccess.PickFolder()) { uri ->
            val path = pickedFolder(uri) ?: return@rememberLauncherForActivityResult
            val folders = prefs.romsFolders
            val already = RomFolder.coveredBy(folders, path)
            if (already != null) {
                Toast.makeText(this, if (already == File(path).absolutePath) tr("That folder is already linked") else tr("Already linked through {0}", already), Toast.LENGTH_LONG).show()
                return@rememberLauncherForActivityResult
            }
            prefs.romsFolders = RomFolder.withFolder(folders, path)
            rescanRomsFolder()
        }
        val folders = remember(tick) { prefs.romsFolders }
        val counts = remember(tick, folders) { folders.associateWith { RomFolder.found(this@SettingsActivity, prefs, it).size } }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = m.u * 4)) {
                    GbaText(
                        tr("Link the folders you keep your games in: their supported ROMs join the library and play from there."),
                        OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE,
                    )
                    GbaText(
                        tr("You can add several. Picking just the folders with your games (gba, gbc, nds) is quicker to look through than one big folder of everything."),
                        OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE, modifier = Modifier.padding(top = m.u * 2),
                    )
                    if (folders.isNotEmpty()) {
                        GbaText(
                            if (romsScanning) tr("LOOKING FOR GAMES…")
                            else tr("{0} GAME(S) IN THE LIBRARY · CHECKED FOR NEW ONES EACH TIME THE APP OPENS", counts.values.sum()),
                            OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE, modifier = Modifier.padding(top = m.u * 2),
                        )
                    }
                    folders.forEach { d ->
                        Row(Modifier.fillMaxWidth().padding(top = m.u * 4), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                GbaText(shortPath(d), OptionColors.label, OptionColors.labelShadow, small, maxLines = 2)
                                GbaText(tr("{0} GAME(S)", counts[d] ?: 0), OptionColors.muted, OptionColors.mutedShadow, small)
                            }
                            Spacer(Modifier.width(m.u * 4))
                            OptionButton(tk("REMOVE"), small, enabled = !romsScanning, onClick = {
                                prefs.romsFolders = prefs.romsFolders - d
                                RomFolder.forgetLater(this@SettingsActivity, d)
                                folderTick++
                            })
                        }
                    }
                    Row(
                        modifier = Modifier.padding(vertical = m.u * 4),
                        horizontalArrangement = Arrangement.spacedBy(m.u * 4),
                    ) {
                        OptionButton(if (folders.isEmpty()) tk("CHOOSE FOLDER") else tk("ADD FOLDER"), small, enabled = !romsScanning, onClick = { pickFolder(pick) })
                        if (folders.isNotEmpty()) {
                            OptionButton(tk("RESCAN"), small, enabled = !romsScanning, onClick = { rescanRomsFolder() })
                        }
                    }
                }
            }
        }
    }

    /** GAME SAVES: where new saves go (the app's own folder unless the player picked one). */
    @Composable
    private fun SavesFolderScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        val tick = folderTick
        val savesDir = remember(tick) { SavesLocation.dir(this@SettingsActivity, prefs) }
        val pick = rememberLauncherForActivityResult(StorageAccess.PickFolder()) { uri ->
            val path = pickedFolder(uri) ?: return@rememberLauncherForActivityResult
            prefs.savesDirOverride = path
            folderTick++
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            FolderSection(null, savesDir, tick, m, small) {
                OptionButton(tk("CHANGE FOLDER"), small, onClick = { pickFolder(pick) })
                if (prefs.savesDirOverride != null) {
                    OptionButton(tk("USE DEFAULT"), small, onClick = { prefs.savesDirOverride = null; folderTick++ })
                }
            }
        }
    }

    /** ALSO LOOK IN's page. */
    @Composable
    private fun AlsoLookInScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        val pick = rememberLauncherForActivityResult(StorageAccess.PickFolder()) { uri ->
            val path = pickedFolder(uri) ?: return@rememberLauncherForActivityResult
            prefs.extraSaveDirs = prefs.extraSaveDirs + path
            folderTick++
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            AlsoLookInSection(folderTick, m, small, onAdd = { pickFolder(pick) })
        }
    }

    /** SAVE STATES: where they go, and every game's (StatesPages.kt). */
    private var statesGame by mutableStateOf<StatesBrowser.Game?>(null)
    private var statesPreview by mutableStateOf<StatesBrowser.State?>(null)
    private var statesDeleteAll by mutableStateOf<StatesBrowser.Game?>(null)
    /** "done / total" while states move to another folder, else null. */
    private var statesMoving by mutableStateOf<String?>(null)

    @Composable
    private fun StatesFolderScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        // That batch off: the app's own states, every file with its delete button, as before.
        if (!com.pokedaisy.app.companion.FlaggedFeatures.settingsPlus) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { FolderSection(null, statesDir, folderTick, m, small) }
            return
        }
        val tick = folderTick
        val root = remember(tick) { statesDir }
        val games by produceState<List<StatesBrowser.Game>?>(null, tick, root) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val library = StatesBrowser.libraryKeys(this@SettingsActivity, prefs)
                StatesBrowser.list(root, library) { GameTitles.label(this@SettingsActivity, prefs, it) }
            }
        }
        val pick = rememberLauncherForActivityResult(StorageAccess.PickFolder()) { uri ->
            val path = pickedFolder(uri) ?: return@rememberLauncherForActivityResult
            moveStates(path)
        }
        StatesFolderPage(
            StatesModel(root, !prefs.statesDirOverride.isNullOrBlank(), games, statesMoving), tick, m, small,
            onChangeFolder = { pickFolder(pick) },
            onUseDefault = { moveStates(null) },
            onCopyPath = { copyPath(this, root.absolutePath) },
            onOpenGame = { statesGame = it; screen = Screen.STATES_GAME },
        )
    }

    /** One game's states, their pictures large on a tap. */
    @Composable
    private fun StatesGameScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        val game = statesGame
        if (game == null) {
            androidx.compose.runtime.LaunchedEffect(Unit) { screen = Screen.STATES_FOLDER }
            return
        }
        StatesGamePage(game, folderTick, m, small, onOpen = { statesPreview = it }, onDeleteAll = { statesDeleteAll = game })
    }

    /** SAVE STATES' windows over the whole screen: a picture large, DELETE ALL's question. */
    @Composable
    private fun StatesOverlays(m: GbaTextMetrics, small: GbaTextMetrics) {
        val game = statesGame ?: return
        statesPreview?.let { s ->
            StatePreview(game, s, folderTick, m, small,
                onDelete = {
                    StatesBrowser.delete(game, s)
                    statesPreview = null
                    val left = StatesBrowser.statesIn(game.dir)
                    statesGame = game.copy(states = left)
                    if (left.isEmpty()) { statesGame = null; screen = Screen.STATES_FOLDER }
                    folderTick++
                },
                onDismiss = { statesPreview = null })
        }
        statesDeleteAll?.let { g ->
            OptionConfirm(
                title = tk("DELETE ALL STATES?"),
                message = tr("Every save state of {0} and its picture. The game's save file stays.", g.name ?: g.key.uppercase()),
                confirmLabel = tk("DELETE"), m = m,
                onDismiss = { statesDeleteAll = null },
                onConfirm = {
                    StatesBrowser.deleteGame(g)
                    statesDeleteAll = null; statesGame = null; screen = Screen.STATES_FOLDER; folderTick++
                },
            )
        }
    }

    /** SAVE STATES' CHANGE FOLDER / USE DEFAULT ([path] null): the states made so far move along, off the UI thread. */
    private fun moveStates(path: String?) {
        if (SaveStates.openGames.get() > 0) {
            Toast.makeText(this, tr("Close the game first: its states are in use"), Toast.LENGTH_LONG).show()
            return
        }
        val from = statesDir
        val to = path?.let(::File) ?: SaveStates.defaultRoot(this)
        if (!(to.isDirectory || to.mkdirs()) || !to.canWrite()) {
            Toast.makeText(this, tr("Can't write to that folder"), Toast.LENGTH_LONG).show()
            return
        }
        statesMoving = "0 / ?"
        Thread({
            val moved = StatesBrowser.move(from, to) { done, total -> runOnUiThread { statesMoving = "$done / $total" } }
            runOnUiThread {
                prefs.statesDirOverride = path
                statesMoving = null
                folderTick++
                Toast.makeText(this@SettingsActivity,
                    if (moved.failed > 0) tr("{0} file(s) couldn't be moved and stayed in the old folder", moved.failed)
                    else tr("Save states moved"), Toast.LENGTH_LONG).show()
            }
        }, "states-move").start()
    }

    /** SEND A BUG REPORT ([BugReports]): no game open here, so no pictures; the last sessions' logs go. */
    private val bugReportHost by lazy { AndroidBugReportHost(this, canType = true) }
    private val bugReportUi = com.pokedaisy.app.companion.ui.BugReportUi()

    /** SETTINGS FILE: EXPORT writes [SettingsFile] where the player picks; IMPORT reads one back (asking first) and restarts. */
    private var settingsFileBusy by mutableStateOf(false)
    private var settingsFileMessage by mutableStateOf<String?>(null)
    private var settingsFileImport by mutableStateOf<Uri?>(null)

    @Composable
    private fun SettingsFileScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SettingsFile.MIME)) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            settingsFileBusy = true
            Thread({
                val ok = SettingsFile.export(this@SettingsActivity, uri).isSuccess
                runOnUiThread {
                    settingsFileBusy = false
                    settingsFileMessage = if (ok) tr("Settings exported") else tr("Can't write the file")
                }
            }, "settings-export").start()
        }
        val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) settingsFileImport = uri
        }
        SettingsFilePage(m, small, settingsFileBusy, settingsFileMessage,
            onExport = { settingsFileMessage = null; export.launch(SettingsFile.suggestedName()) },
            onImport = { settingsFileMessage = null; import.launch(arrayOf(SettingsFile.MIME, "text/plain", "application/octet-stream")) })
        settingsFileImport?.let { uri ->
            OptionConfirm(
                title = tk("IMPORT SETTINGS?"),
                message = tr("Your settings here are replaced by the file's, then the app starts again."),
                confirmLabel = tk("IMPORT"), m = m,
                onDismiss = { settingsFileImport = null },
                onConfirm = {
                    settingsFileImport = null
                    settingsFileBusy = true
                    Thread({
                        val r = SettingsFile.import(this@SettingsActivity, uri)
                        runOnUiThread {
                            settingsFileBusy = false
                            when (r) {
                                is SettingsFile.Imported.Done -> SettingsFile.restart(this@SettingsActivity)
                                is SettingsFile.Imported.Refused -> settingsFileMessage = r.message
                            }
                        }
                    }, "settings-import").start()
                },
            )
        }
    }

    /** SAVE BACKUPS: the copy of the save each game's start takes ([SaveBackups]) - on or off, how many a game
     * keeps and where they go. The save editor backs up whatever this says. */
    @Composable
    private fun SaveBackupsScreen(m: GbaTextMetrics, small: GbaTextMetrics) {
        @Suppress("UNUSED_EXPRESSION") revision
        val tick = folderTick
        val pick = rememberLauncherForActivityResult(StorageAccess.PickFolder()) { uri ->
            val path = pickedFolder(uri) ?: return@rememberLauncherForActivityResult
            prefs.saveBackupsDir = path
            backupsChanged()
        }
        val on = prefs.saveBackups
        val keep = prefs.saveBackupsKeep
        val every = prefs.saveBackupsEvery
        val folder = remember(tick) { prefs.saveBackupsDir }
        val rows = listOf(
            SettingRow(tk("BACKUPS"), if (on) tk("ON") else tk("OFF"), subtitle = "A copy of the save each time a game starts") {
                prefs.saveBackups = !on
                backupsChanged()
            },
            SettingRow(
                tk("WHILE PLAYING"), if (every <= 0) tk("OFF") else tr("EVERY {0} MIN", every), enabled = on,
                subtitle = "Another copy every so many minutes of play",
                labelBadge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.BACKUPS_WHILE_PLAYING),
            ) {
                val choices = SaveBackups.EVERY_CHOICES
                val labels = choices.map { if (it <= 0) tk("OFF") else tr("EVERY {0} MIN", it) }
                selector = Selector(tk("WHILE PLAYING"), labels, labels[choices.indexOf(every).coerceAtLeast(0)]) { picked ->
                    prefs.saveBackupsEvery = choices[labels.indexOf(picked).coerceAtLeast(0)]
                    backupsChanged()
                }
            },
            SettingRow(tk("KEEP PER GAME"), keep.toString(), enabled = on, subtitle = "The oldest go when a new one is made") {
                selector = Selector(tk("KEEP PER GAME"), SaveBackups.KEEP_CHOICES.map { it.toString() }, keep.toString()) {
                    prefs.saveBackupsKeep = it.toInt()
                    backupsChanged()
                }
            },
        )
        val ctx = LocalContext.current
        Column(Modifier.fillMaxWidth()) {
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f, fill = false)) {
                GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() }, footer = {
                    // Level with the rows' labels.
                    Column(Modifier.padding(horizontal = m.u * 8).padding(top = m.u * 4)) {
                        GbaText(tr("BACKUP FOLDER"), OptionColors.label, OptionColors.labelShadow, m)
                        if (folder == null) {
                            GbaText(
                                tr("Beside each save, in a {0} folder.", SaveBackups.DIR_NAME),
                                OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
                            )
                        } else {
                            GbaText(folder, OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 3)
                        }
                        GbaText(
                            tr("Backups made before a change stay where they are, and RESTORE BACKUP still finds them."),
                            OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
                            modifier = Modifier.padding(top = m.u * 2),
                        )
                        Row(
                            modifier = Modifier.padding(vertical = m.u * 4),
                            horizontalArrangement = Arrangement.spacedBy(m.u * 4),
                        ) {
                            OptionButton(tk("CHANGE FOLDER"), small, enabled = on, onClick = { pickFolder(pick) })
                            if (folder != null) {
                                OptionButton(tk("USE DEFAULT"), small, enabled = on, onClick = { prefs.saveBackupsDir = null; backupsChanged() })
                                OptionButton(tk("COPY PATH"), small, onClick = { copyPath(ctx, folder) })
                            }
                        }
                    }
                })
            }
        }
    }

    /** A SAVE BACKUPS choice changed: the next game's start reads it from [SaveBackups.settings]. */
    private fun backupsChanged() {
        SaveBackups.settings = SaveBackups.Settings.from(prefs)
        revision++
        folderTick++
    }

    private var romsScanning by mutableStateOf(false)

    /** A folder added while a scan runs: scan again once it's done. */
    private var rescanAgain = false

    private fun rescanRomsFolder() {
        if (romsScanning) { rescanAgain = true; return }
        romsScanning = true
        folderTick++
        Thread({
            RomFolder.scan(this, prefs)
            runOnUiThread {
                romsScanning = false
                folderTick++
                if (rescanAgain) { rescanAgain = false; rescanRomsFolder() }
            }
        }, "pokedaisy-rom-scan").apply { isDaemon = true; start() }
    }

    /** The picker's folder as a real path (persisting its grant), or null with a toast. */
    private fun pickedFolder(uri: Uri?): String? {
        if (uri == null) return null
        val path = StorageAccess.treePath(uri)
        if (path == null) {
            Toast.makeText(this, tr("Only folders on this device's own storage are supported"), Toast.LENGTH_LONG).show()
            return null
        }
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        return path
    }

    /** Needs "All files access" first (games and saves are opened by raw path,
     * which scoped storage otherwise blocks outside this app's own sandbox). */
    private fun pickFolder(launcher: androidx.activity.result.ActivityResultLauncher<Uri?>) {
        if (!StorageAccess.hasAllFilesAccess(this)) {
            StorageAccess.requestAllFilesAccess(this)
            Toast.makeText(this, tr("Grant \"All files access\", then tap the button again"), Toast.LENGTH_LONG).show()
            return
        }
        launcher.launch(null)
    }

    /** More folders a game's save is looked for in ([SavesLocation.saveFor]), e.g. RetroArch's per-core ones. */
    @Composable
    private fun AlsoLookInSection(tick: Int, m: GbaTextMetrics, small: GbaTextMetrics, onAdd: () -> Unit) {
        val dirs = remember(tick) { prefs.extraSaveDirs }
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = m.u * 4)) {
                GbaText(
                    tr("A game's save found in one of these folders is played and saved right there, so another emulator keeps seeing it. New saves go to the GAME SAVES folder. A game can have its own folder too: SAVE FOLDER in its library menu."),
                    OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
                )
                dirs.forEach { d ->
                    Row(Modifier.fillMaxWidth().padding(top = m.u * 3), verticalAlignment = Alignment.CenterVertically) {
                        GbaText(d, OptionColors.label, OptionColors.labelShadow, small, Modifier.weight(1f), maxLines = 2)
                        Spacer(Modifier.width(m.u * 4))
                        OptionButton(tk("REMOVE"), small, onClick = { prefs.extraSaveDirs = prefs.extraSaveDirs - d; folderTick++ })
                    }
                }
                Row(modifier = Modifier.padding(vertical = m.u * 4)) {
                    OptionButton(tk("ADD FOLDER"), small, onClick = onAdd)
                }
            }
        }
    }

    @Composable
    private fun FolderSection(
        /** Null: the page's own title says what it is. */
        title: String?,
        dir: File,
        tick: Int,
        m: GbaTextMetrics,
        small: GbaTextMetrics,
        extraButtons: @Composable () -> Unit = {},
    ) {
        val ctx = LocalContext.current
        // Listed off the UI thread, sizes with it: a big synced saves folder walked during composition (and every file's
        // size read again on each recomposition) froze Settings until Android called it not responding (Crashlytics, 1.3.3).
        val listing by produceState<List<Pair<File, Long>>?>(null, tick, dir) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                // Hidden folders skipped: a synced saves folder's .stversions / .stfolder hold every old copy.
                dir.walkTopDown().onEnter { it == dir || !it.name.startsWith(".") }
                    .filter { it.isFile && !it.name.startsWith(".") }.sortedBy { it.relativeToOrSelf(dir).path }
                    .map { it to it.length() }.toList()
            }
        }
        val files = listing.orEmpty()
        val total = files.sumOf { it.second }
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = m.u * 4)) {
                title?.let { GbaText(it, OptionColors.label, OptionColors.labelShadow, m) }
                GbaText(dir.absolutePath, OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 3)
                if (listing != null) {
                    GbaText(tr("{0} FILE(S) · {1}", files.size, humanSize(total)), OptionColors.muted, OptionColors.mutedShadow, small)
                }
                Row(
                    modifier = Modifier.padding(vertical = m.u * 4),
                    horizontalArrangement = Arrangement.spacedBy(m.u * 4),
                ) {
                    OptionButton(tk("COPY PATH"), small, onClick = { copyPath(ctx, dir.absolutePath) })
                    extraButtons()
                }

                if (listing == null) {
                    // Still listing: nothing yet.
                } else if (files.isEmpty()) {
                    GbaText(tr("(EMPTY)"), OptionColors.muted, OptionColors.mutedShadow, small)
                } else {
                    files.forEach { (f, size) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = m.u * 2),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GbaText(f.relativeToOrSelf(dir).path, OptionColors.label, OptionColors.labelShadow, small, Modifier.weight(1f))
                            GbaText(humanSize(size), OptionColors.muted, OptionColors.mutedShadow, small)
                            Box(
                                modifier = Modifier.clip(PixelRoundedShape(4.dp))
                                    .clickable { deletingFile = f }.padding(6.dp),
                            ) {
                                Icon(Icons.Filled.Delete, tr("Delete {0}", f.name), tint = OptionColors.value, modifier = Modifier.size(small.lineHeight))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun copyPath(ctx: Context, path: String) {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("folder", path))
        Toast.makeText(ctx, tr("Path copied"), Toast.LENGTH_SHORT).show()
    }

    companion object {
        private val FOLDER_PAGES = setOf(Screen.ROMS_FOLDERS, Screen.SAVES_FOLDER, Screen.SAVE_SEARCH, Screen.STATES_FOLDER, Screen.BACKUPS)
        val RATES = floatArrayOf(0f, 1.5f, 2f, 3f, 4f, 5f, 6f, 8f, 10f)
        const val SITE_URL = com.pokedaisy.app.companion.ui.AppLinks.SITE_URL
        /** A ROM path: open straight on that game's CHEATS (its library menu). */
        const val EXTRA_CHEATS_ROM = "cheats_rom"
        /** A ROM path: open on that game's cloud saves (CLOUD SYNC, its library menu's CLOUD SAVE). */
        const val EXTRA_CLOUD_GAME = "cloud_game"
        /** Opens one page alone ([SCREEN_HELP]: the manual); BACK finishes. */
        const val EXTRA_SCREEN = "screen"
        const val SCREEN_HELP = "HELP"
        /** Opened as the library's SETTINGS tab (its rail / bar, its header over HOME). */
        const val EXTRA_TAB = "tab"
        /** With [EXTRA_TAB]: the library's TOOLS hold a NEW tool. */
        const val EXTRA_TOOLS_NEW = "tools_new"
        /** The result's library place to show (a [com.pokedaisy.app.companion.ui.LibrarySection]'s name). */
        const val EXTRA_SECTION = "section"
        /** [EXTRA_SCREEN]: FOLDERS > ROMS FOLDERS alone (the library's + > MANAGE ROMS FOLDERS). */
        const val SCREEN_ROMS_FOLDERS = "ROMS_FOLDERS"
        /** MY LOOK alone (CUSTOMIZE's ADD A PICTURE), BACK closing it. */
        const val SCREEN_MY_LOOK = "MY_LOOK"
        /** [EXTRA_SCREEN]: GAME KITS alone, adding one (the library's + > ADD A GAME KIT). */
        const val SCREEN_GAME_KITS = "GAME_KITS"
        /** With [SCREEN_GAME_KITS]: a .pdkit opened with the app, copied into the library's import folder. */
        const val EXTRA_KIT_FILE = "kit_file"
        /** Cheat files are text; anything bigger isn't one. */
        const val MAX_CHEAT_FILE = com.pokedaisy.app.companion.GameCheats.MAX_FILE_BYTES
        /** Retail Emerald is 16 MB: the only size worth hashing for co-op. */
        const val EMERALD_ROM_BYTES = 16L * 1024 * 1024
        private val cheatCrcs = java.util.concurrent.ConcurrentHashMap<String, String>()

        /** [rom]'s CRC32 ([SaveStates.crc32], the key of its cheats like its states), remembered
         * by path + size + mtime. Not on the UI thread. */
        fun cheatCrcOf(rom: File): String? {
            val key = "${rom.absolutePath}|${rom.length()}|${rom.lastModified()}"
            cheatCrcs[key]?.let { return it }
            return runCatching { SaveStates.crc32(rom) }.getOrNull()?.also { cheatCrcs[key] = it }
        }

        /** What IMPORT FILE says once it's done (null: the file couldn't be read). */
        fun cheatImportNotice(r: CheatStore.Import?): Pair<String, String> =
            com.pokedaisy.app.companion.ui.cheatImportNotice(r)
        const val COFFEE_URL = com.pokedaisy.app.companion.ui.AppLinks.COFFEE_URL

        fun rateLabel(v: Float) = if (v <= 0f) tk("INFINITE") else if (v % 1f == 0f) "${v.toInt()}×" else "$v×"

        fun humanSize(bytes: Long): String = when {
            bytes >= 1 shl 20 -> "%.1f MB".format(bytes / 1048576.0)
            bytes >= 1 shl 10 -> "%.1f KB".format(bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}

/** EDIT THEME > COLOR's ready colours, by name. */
private val THEME_PRESETS = listOf(
    "BLUE" to 0xFF3D6FE0, "SKY" to 0xFF2E9CDB, "TEAL" to 0xFF1E9E8E, "GREEN" to 0xFF3E9E48, "LIME" to 0xFF8AB82A,
    "YELLOW" to 0xFFE0B020, "ORANGE" to 0xFFE8743C, "RED" to 0xFFD23A3A, "PINK" to 0xFFE0508C, "PURPLE" to 0xFF8A4FD0,
    "INDIGO" to 0xFF4F4FB8, "BROWN" to 0xFF8E5E3A, "GREY" to 0xFF6E7681,
).map { (n, c) -> tk(n) to androidx.compose.ui.graphics.Color(c) }

/** EDIT THEME > TEXT COLOR's ready colours: dark enough to read on the light windows (dark mode takes a light twin). */
private val TEXT_PRESETS = listOf(
    "CHARCOAL" to 0xFF2E2E36, "SLATE" to 0xFF3C4A5C, "NAVY" to 0xFF1F2E5C, "FOREST" to 0xFF1F4A2E,
    "WINE" to 0xFF5C1F2E, "PLUM" to 0xFF4A2A5C, "COCOA" to 0xFF4A3426,
).map { (n, c) -> tk(n) to androidx.compose.ui.graphics.Color(c) }

/** TEXT COLOR's THEME COLOR: the theme's colour, deep enough to read as text. */
private fun themeTextOf(c: androidx.compose.ui.graphics.Color) = com.pokedaisy.app.companion.ui.theme.hslColor(
    com.pokedaisy.app.companion.ui.theme.hueOf(c), 0.55f, 0.28f,
)
