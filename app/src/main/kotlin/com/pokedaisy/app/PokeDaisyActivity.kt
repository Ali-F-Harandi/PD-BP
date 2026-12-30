package com.pokedaisy.app

import com.pokedaisy.app.diag.Trail
import com.pokedaisy.app.companion.DsCore
import com.pokedaisy.app.companion.PlayerLookSession
import com.pokedaisy.app.companion.data.AppearanceAssets
import com.pokedaisy.app.companion.data.save.Gen3SaveFile
import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.ui.produceKeyedState
import android.app.ActivityManager
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.data.showsBattle
import com.pokedaisy.app.companion.data.isBw2
import com.pokedaisy.app.companion.data.isGen5
import com.pokedaisy.app.companion.data.isHgss
import com.pokedaisy.app.companion.data.wildSetOf
import com.pokedaisy.app.companion.data.isGen2
import com.pokedaisy.app.companion.data.isDsGame
import com.pokedaisy.app.companion.data.isGameBoyGame
import com.pokedaisy.app.companion.data.isConquest
import com.pokedaisy.app.companion.data.isPmd
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.compositionContext
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.window.layout.FoldingFeature
import com.pokedaisy.app.achievements.RetroAchievements
import com.pokedaisy.app.achievements.downloadBadge
import com.pokedaisy.app.companion.ui.AchievementBadges
import com.pokedaisy.app.companion.BatteryStatus
import com.pokedaisy.app.companion.DeviceBattery
import com.pokedaisy.app.companion.FfMode
import com.pokedaisy.app.companion.GameAspect
import com.pokedaisy.app.companion.ui.MenuKey
import com.pokedaisy.app.overlay.OverlayChoice
import com.pokedaisy.app.overlay.OverlayStore
import com.pokedaisy.app.companion.FfMusicMode
import com.pokedaisy.app.companion.FoldMode
import com.pokedaisy.app.companion.FoldPosture
import com.pokedaisy.app.companion.data.FfMenuWatch
import com.pokedaisy.app.companion.TelemetryStore
import com.pokedaisy.app.companion.GameOptions
import com.pokedaisy.app.companion.PrefsCompanionSettings
import com.pokedaisy.app.companion.TipId
import com.pokedaisy.app.companion.GameTipFrame
import com.pokedaisy.app.companion.GameTipSession
import com.pokedaisy.app.companion.controllerTipShortcut
import com.pokedaisy.app.companion.changeExpandedZoom
import com.pokedaisy.app.companion.zoomFactors
import com.pokedaisy.app.companion.data.hasData
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.data.RomRegionMap
import com.pokedaisy.app.companion.data.displayName
import com.pokedaisy.app.companion.ui.CompanionScreen
import com.pokedaisy.app.companion.ui.RunningGameStatusBar
import com.pokedaisy.app.companion.ui.PerformanceCounters
import java.io.File
import com.pokedaisy.app.companion.coop.CoopEndpointSession
import com.pokedaisy.app.companion.coop.CoopGameStartup
import com.pokedaisy.app.companion.coop.CoopGameShutdown
import com.pokedaisy.app.companion.coop.CoopGameSettings
import com.pokedaisy.app.companion.coop.CoopPair
import com.pokedaisy.app.companion.coop.CoopSession
import com.pokedaisy.app.companion.coop.coopRetailSha1
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.pokedaisy.app.companion.data.delete
import okio.Path.Companion.toOkioPath
import okio.source
import com.pokedaisy.app.companion.data.lastModified

/**
 * Phase 1 shell: full-screen GBA emulation with RetroArch-style savestate slots
 * on configurable hotkeys (see [Hotkeys]). Backgrounding suspends to a state and
 * resumes exactly where you left off.
 *
 * Drop one `.gba` into `Android/data/com.pokedaisy.app/files/roms/`.
 */

/** HeartGold, SoulSilver, Platinum (every language): their text printer task is DsInstantText's (INSTANT TEXT). */
private val DS_TEXT_CODES = setOf("IPK", "IPG", "CPU")

class PokeDaisyActivity : Activity(), GameSettingsScope {

    private val input = GbaInput()
    /** The companion's GAME BUTTONS / HOTKEYS rows waiting for keys: every key comes here (the Presentation forwards
     * them), so the capture runs here and [keyCaptureShown] shows it over the game. */
    private val keyCapture = com.pokedaisy.app.companion.KeyCapture().apply { onActiveChanged = ::onKeyCapture }
    private var keyCaptureShown by androidx.compose.runtime.mutableStateOf(false)
    private lateinit var hotkeys: Hotkeys
    /** [Prefs.hotkeysEnabled], read on resume; off, every key goes to the game. */
    private var hotkeysOn = true
    private lateinit var engine: EmulatorEngine
    private lateinit var view: EmulatorView
    /** SCREEN > OVERLAY's imports (Settings > OVERLAY on the top screen adds them). */
    private val overlayStore by lazy { OverlayStore(AppStorage.root(this)) }
    /** The stage's message (showHud): drawn by [com.pokedaisy.app.companion.ui.AppMessage] in the app's font and window, top right. */
    private val hudMessage = androidx.compose.runtime.mutableStateOf<String?>(null)
    private val hudTone = androidx.compose.runtime.mutableStateOf(com.pokedaisy.app.companion.ui.MessageTone.PLAIN)
    private val hudHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private lateinit var touchControls: TouchControlsView
    private lateinit var statusBar: ComposeView
    private lateinit var inputManager: android.hardware.input.InputManager
    private val ffMusicPlayer = FfMusicPlayer()
    private var ffMusicRenderer: SongRenderer? = null
    private var clickSound: GameClickSound? = null
    private var unlockSound: GameClickSound? = null
    /** The companion's button click (the game's own; see GameClickSound). */
    private val playClick: () -> Unit = { if (clickSoundOn) clickSound?.play() }
    @Volatile private var clickSoundOn = true

    private val inputDeviceListener = object : android.hardware.input.InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(id: Int) {
            InputDevice.getDevice(id)?.takeIf(::isGamepad)?.let {
                pads[id] = it.name
                showHud(tr("Controller connected: {0}", it.name))
            }
            syncTouchControls()
        }
        override fun onInputDeviceRemoved(id: Int) {
            pads.remove(id)?.let { showHud(tr("Controller disconnected: {0}", it)) }
            // A keyboard-mode controller (see physicalPadUsed) may have been the one that went.
            physicalPadUsed = false
            syncTouchControls()
        }
        override fun onInputDeviceChanged(id: Int) = syncTouchControls()
    }

    /** Connected controllers by device id, with their names (for the disconnect notice). */
    private val pads = HashMap<Int, String>()

    /**
     * A real button played the game: AUTO hides the touch controls from then on, even for a
     * controller that doesn't call itself a gamepad (some 8BitDo / GameSir modes show
     * up as a keyboard), until a device goes away.
     */
    private var physicalPadUsed = false

    private fun isGamepad(d: InputDevice) = Controllers.isGamepad(d)

    private var rom: File? = null
    /** What the emulator and the ROM readers load for [rom]: the file itself, or an
     * archive's ROM extracted into the cache ([RomArchive.playable]). Saves stay
     * keyed on [rom]'s name. */
    private var romData: File? = null
    /** Opened by a frontend through [LaunchActivity] (see [exitGame]). */
    private var fromFrontend = false
    private var romKey: String = ""      // ROM CRC32, for per-ROM prefs
    /** Per-game settings: every Prefs(this) reads this game's own values first (GameSettings.kt). */
    override val gameSettingsKey: String? get() = romKey.takeIf { it.isNotEmpty() }
    private val ownSettings by lazy { gameSettingsStore(this) { gameSettingsKey } }
    /** WIDE's native tables for this ROM ([WideScreen.gameFor]); OFF for a game it doesn't know. */
    private var wideGame = WideScreen.OFF
    /** The running game is one its makers asked PokeDaisy not to read ([com.pokedaisy.app.companion.data.BlockedGames], by
     * CRC): it plays as a plain game, with none of PokeDaisy's game features. Set in [loadRom], before anything else asks. */
    @Volatile private var romBlocked: com.pokedaisy.app.companion.data.BlockedGame? = null
    /** The running game's kit (GameKitRegistry.active) was noted for the crash check (GameKitFiles.gameStarting). */
    private var kitMarked = false
    /** The field reads' game (SCENE SPEEDS' TEXT, AUTO-RUN, RUN INDOORS, WILD ENCOUNTERS): [WideScreen.fieldGameFor]. */
    private var fieldGame = WideScreen.OFF
    /** WILD PIN: [species] by [method] on the map the player is on - that method's slots read off the UI thread, the pin handed to the
     * engine (which puts it into the ROM at the next frame boundary). Only on a free field: never in a battle, never with
     * the NUZLOCKE tracker on (the PIN is greyed then). */
    private fun pinWild(method: com.pokedaisy.app.companion.data.WildPin.Method, species: Int) {
        val snap = telemetry.snapshot.value
        if (snap.game.isGameBoyGame) return pinGameBoy(snap, method, species)
        if (romIsNds) { pinWildDs(method, species); return }
        val t = snap.guideTables ?: return
        if (!com.pokedaisy.app.companion.data.WildPin.offered(t) || !::engine.isInitialized) return
        if (com.pokedaisy.app.companion.data.WildPin.blocked(com.pokedaisy.app.companion.Nuzlocke.on, snap.inBattle, coop = currentCoopPair != null) != null) return
        val group = snap.mapGroup
        val num = snap.mapNum
        val set = t.wildSetOf(group, num, snap.progress)
        lookGender.launch {
            val pin = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.pokedaisy.app.companion.data.WildPin.pin(
                    species, group, num, set,
                    com.pokedaisy.app.companion.data.GuideRomSource.pinSlotSets(t, method, group, num, set),
                )
            }
            if (pin == null) {
                Log.w("pokedaisy", "wild pin: species $species isn't in $group.$num's $method slots")
                return@launch
            }
            // The player moved on while the slots were read: no pin for a map they've left.
            val now = telemetry.snapshot.value
            if (!pin.onMap(now.mapGroup, now.mapNum) || now.inBattle) return@launch
            com.pokedaisy.app.companion.WildPins.setPinned(pin)
            engine.setWildPin(pin)
        }
    }

    /** WILD PIN on a Game Boy game ([com.pokedaisy.app.companion.data.GbWildPin]): the map's slots read from the cart off the
     * UI thread, the pin handed to the engine. */
    private fun pinGameBoy(snap: com.pokedaisy.app.companion.data.SnapshotView, method: com.pokedaisy.app.companion.data.WildPin.Method, species: Int) {
        val game = snap.game ?: return
        val file = romData ?: return
        if (!::engine.isInitialized || !com.pokedaisy.app.companion.data.GbWildPin.offered(game)) return
        if (com.pokedaisy.app.companion.data.WildPin.blocked(com.pokedaisy.app.companion.Nuzlocke.on, snap.inBattle, coop = currentCoopPair != null) != null) return
        val group = snap.mapGroup
        val num = snap.mapNum
        lookGender.launch {
            val plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { com.pokedaisy.app.companion.data.GbWildPin.plan(game, file.readBytes(), group, num, method, species) }.getOrNull()
            }
            if (plan == null) {
                Log.w("pokedaisy", "wild pin: species $species isn't in $group.$num's $method slots")
                return@launch
            }
            val now = telemetry.snapshot.value
            if (now.mapGroup != group || now.mapNum != num || now.inBattle) return@launch
            val pin = com.pokedaisy.app.companion.data.WildPin.gbPin(species, group, num, method, plan)
            com.pokedaisy.app.companion.WildPins.setPinned(pin)
            engine.setWildPin(pin)
        }
    }

    /** WILD PIN on a DS game: the zone's slots that way from the cart's tables ([com.pokedaisy.app.companion.data.Gen5World.pinSlots];
     * Gen 4: the map's loaded table, [com.pokedaisy.app.companion.data.Gen4World.pinWrites]), handed to the engine, whose core
     * writes the pin over them in RAM while the field is free. */
    private fun pinWildDs(method: com.pokedaisy.app.companion.data.WildPin.Method, species: Int) {
        val snap = telemetry.snapshot.value
        if (!com.pokedaisy.app.companion.WildPins.dsOffered || !::engine.isInitialized) return
        if (com.pokedaisy.app.companion.data.WildPin.blocked(com.pokedaisy.app.companion.Nuzlocke.on, snap.inBattle, coop = currentCoopPair != null) != null) return
        com.pokedaisy.app.companion.data.gen4World(romCode)?.let { world4 ->
            val map = snap.mapNum
            val writes = world4.pinWrites(map, snap.progress, method, species)
            val pin = writes?.let { com.pokedaisy.app.companion.data.WildPin.gen4Pin(species, method, it) }
            if (pin == null) {
                Log.w("pokedaisy", "wild pin: species $species isn't in map $map's $method slots")
                return
            }
            com.pokedaisy.app.companion.WildPins.setPinned(pin)
            engine.setWildPin(pin)
            return
        }
        val world = com.pokedaisy.app.companion.data.gen5World(romCode) ?: return
        val (way, first) = com.pokedaisy.app.companion.data.WildPin.gen5Way(method) ?: return
        val zone = snap.mapNum
        val words = world.pinSlots(zone, snap.progress, way) ?: return
        val pin = com.pokedaisy.app.companion.data.WildPin.dsPin(species, zone, method, com.pokedaisy.app.companion.data.WildPin.DsSlots(zone, first, words))
        if (pin == null) {
            Log.w("pokedaisy", "wild pin: species $species isn't in zone $zone's $method slots")
            return
        }
        com.pokedaisy.app.companion.WildPins.setPinned(pin)
        engine.setWildPin(pin)
    }

    private fun unpinWild() {
        com.pokedaisy.app.companion.WildPins.setPinned(null)
        if (::engine.isInitialized) engine.setWildPin(null)
    }

    /** Reports SHINY ODDS raised on a game it works in ([PD-BP] achievements keep running while it is). */
    private fun syncShinyAchievements() {
        val raised = ::engine.isInitialized && engine.shiny.active
        runCatching { com.pokedaisy.app.achievements.RetroAchievements.setShinyOddsActive(raised) }
    }

    private fun currentGameOptions() = if (::engine.isInitialized) engine.gameOptions else null

    private fun applyGameOptions(options: GameOptions, host: EmulatorEngine? = if (::engine.isInitialized) engine else null) {
        // Android has always honored discovered patch sites, even on games the UI labels built-in.
        options.settingsChanged(companionSettings, runIndoorsSupported = companionSettings.runIndoorsSupported, reusableTmsBuiltIn = false)
        if (host != null) {
            host.dsInstantText = dsInstantTextWorks(host) && companionSettings.instantText
            // Origin HeartGold's TMs never run out by themselves: no patch where the row reads ON, greyed.
            host.dsReusableTms = dsReusableTmsWorks(host) && companionSettings.reusableTms && !com.pokedaisy.app.companion.data.ReusableTms.builtIn
        }
        syncDsHmFree(host)
        syncExpShareAchievements(options.expShareActive)
        runCatching { RetroAchievements.setAlwaysCatchActive(options.alwaysCatchActive) }
        runCatching { RetroAchievements.setMirageIslandActive(options.mirageIslandActive) }
    }

    /** NO HMS NEEDED on a DS cart ([com.pokedaisy.app.companion.data.DsHmFree]): hooks of ours rather than a ROM patch, so
     * beside GameOptions; FLY / FLASH ask [com.pokedaisy.app.companion.data.HmFree.active]. */
    private fun syncDsHmFree(host: EmulatorEngine? = if (::engine.isInitialized) engine else null) {
        val on = companionSettings.hmFree && dsHmKnown()
        com.pokedaisy.app.companion.data.HmFree.dsActive = on
        host?.dsHmFree = on
    }

    /** The HMs the bag holds, for Gen 5's NO HMS NEEDED ([com.pokedaisy.app.companion.data.DsHmFree.ownedMask]). */
    @Volatile private var dsHmOwned = com.pokedaisy.app.companion.data.DsHmFree.ALL

    private fun updateDsHmOwned(snap: com.pokedaisy.app.companion.data.SnapshotView) {
        val mask = com.pokedaisy.app.companion.data.DsHmFree.ownedMask(snap.game.isGen5, snap.items.map { it.itemId })
        if (mask == dsHmOwned) return
        dsHmOwned = mask
        MgbaCore.pkNdsHmOwned(mask)
    }

    private fun syncExpShareAchievements(active: Boolean) {
        runCatching { RetroAchievements.setExpShareActive(active) }
    }

    private fun answerBattleRetry(retry: Boolean) {
        if (!::engine.isInitialized) return
        val current = engine
        if (current.playback.battleRetry.answer(retry) && !coopRefuses()) n3ds?.let(::n3dsLoadRetry) ?: current.requestRetryLoad()
    }

    /** Whether this game can take a REPEL from the companion: what AUTO REFILL needs (the quick menu's REPEL rule). */
    private fun repelRefillSupported(): Boolean =
        n3ds?.repelKnown ?: (dsRepelKnown() || gbRepelUse() != null || fieldItemSupport()?.let { s -> s.fns.repelItems.any { s.canUse(it) } } == true)

    /** AUTO REFILL on a 3DS game ([N3dsSession.refillRepel]): the steps the snapshot reads, the kind working kept as the
     * other games' ([com.pokedaisy.app.companion.GameAutoRefill]) does. The UI thread. */
    private var n3dsRepelPrevious = 0
    private var n3dsRepelKind: Int? = null
    @Volatile private var n3dsRefilling = false

    private fun n3dsAutoRefill(
        snap: com.pokedaisy.app.companion.data.SnapshotView, session: com.pokedaisy.app.n3ds.N3dsSession,
        /** The steps left now: the snapshot's, or the session's own quicker read ([N3dsSession]'s onRepelLow). */
        steps: Int? = snap.repelSteps,
    ) {
        if (steps == null) return
        val kinds = com.pokedaisy.app.companion.data.GEN4_REPEL_KINDS
        if (steps == 0) n3dsRepelKind = null
        else if (n3dsRepelPrevious == 0) n3dsRepelKind = com.pokedaisy.app.companion.data.RepelRefill.kindOf(kinds, steps)
        n3dsRepelPrevious = steps
        if (n3dsRefilling || snap.inBattle || steps !in 1..com.pokedaisy.app.companion.data.RepelRefill.REFILL_AT) return
        if (!Prefs(this).repelRefill) return
        val next = com.pokedaisy.app.companion.data.RepelRefill.pick(kinds, { id -> snap.items.any { it.itemId == id && it.quantity > 0 } }, n3dsRepelKind)
            ?: return
        // The cart's own name for it (the shared item names are the older games' ids).
        val name = snap.items.first { it.itemId == next.first }.name
        n3dsRefilling = true
        Thread({
            val ok = runCatching { session.refillRepel(next.first, next.second) }.getOrDefault(false)
            runOnUiThread {
                n3dsRefilling = false
                if (ok && n3ds === session) {
                    n3dsRepelKind = next.first
                    showHud(com.pokedaisy.app.companion.i18n.tr("Another {0} went on", name))
                }
            }
        }, "pokedaisy-n3ds-refill").start()
    }

    /** A Game Boy game whose bag USE takes its Repels and whose steps are read ([gbItemField]). */
    private fun gbRepelUse() = if (romIsGameBoy) gbItemField()?.takeIf { f ->
        f.bagUse?.let { it.repelStepsAddr != null && it.repels.keys.any(it::usable) } == true
    } else null

    private fun updateRepelRefill(snap: com.pokedaisy.app.companion.data.SnapshotView) {
        if (!snap.connected || !::engine.isInitialized) return
        val current = engine
        val steps = snap.repelSteps ?: itemUse.repelVar?.let { snap.progress?.variable(it) }?.let(itemUse::repelSteps) ?: 0
        current.playback.autoRefill.observe(snap, steps, prepare = { (item, added) ->
            val ds = if (dsRepelKnown()) snap.game else null
            val gb = if (ds == null) gbRepelUse() else null
            val support = if (ds == null && gb == null) fieldItemSupport()?.takeIf { it.canUse(item) } else null
            when {
                gb != null -> { calls, busy ->
                    if (busy) com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW)
                    else gb.refillRepel(calls, item)
                }
                ds != null -> { calls, _ ->
                    com.pokedaisy.app.companion.data.DsWildRates.useRepel(ds, calls, item, added, current.fieldState, topUp = true)
                }
                support != null -> { calls, busy -> com.pokedaisy.app.companion.data.refillRepel(support.fns, item, busy, calls) }
                else -> null
            }
        }, read = com.pokedaisy.app.companion.liveRepelSteps(itemUse)) { item ->
            val name = com.pokedaisy.app.companion.data.itemName(item)
            runOnUiThread { if (engine === current) showHud(com.pokedaisy.app.companion.i18n.tr("Another {0} went on", name)) }
        }
    }

    /** SETTINGS > COMPANION BUTTON: the buttons on the game screen that open the companion - the HUD's COMPANION and the white
     * edge tab ([SidePanel.openTabShown]), and a DS game's COMPANION / GAME SCREEN switch ([NdsBottomHost.switchShown],
     * [DsTouchPane]) - shown at all (Compose state: the HUD reads it). */
    private val companionButtonShown = androidx.compose.runtime.mutableStateOf(true)
    /** COMPANION BUTTON's DS / 3DS switch ([com.pokedaisy.app.companion.CompanionButton.switchShown]), for [DsTouchPane]. */
    private val companionSwitchShown = androidx.compose.runtime.mutableStateOf(true)

    private fun applyCompanionButton(value: com.pokedaisy.app.companion.CompanionButton) {
        companionButtonShown.value = value.topShown
        companionSwitchShown.value = value.switchShown
        if (::sidePanel.isInitialized && sidePanel.openTabShown != value.topShown) sidePanel.openTabShown = value.topShown
        dsBottom?.switchShown = value.switchShown
    }

    /** EXPAND's one-time offer is up on the companion ([CompanionSettings.expandOffer]). */
    private val expandOfferUp = androidx.compose.runtime.mutableStateOf(false)
    private var states: SaveStates? = null

    private val telemetry = TelemetryStore()

    /** PLAYER LOOK for the running game: its patches built off the UI thread, the pick handed to the engine. */
    private val lookSession by lazy {
        PlayerLookSession(Prefs(applicationContext), filesDir.toOkioPath()) { patch ->
            if (::engine.isInitialized) engine.setPlayerLook(patch)
        }
    }
    private val lookGender = kotlinx.coroutines.CoroutineScope(androidx.compose.ui.platform.AndroidUiDispatcher.Main)
    private lateinit var displayManager: DisplayManager
    private var presentation: DualScreenPresentation? = null

    /**
     * SEND A BUG REPORT from the companion's SETTINGS (no keyboard there): its pictures are the game's GL surface and the
     * second screen's window, as they are when SEND is pressed.
     */
    private val bugReportHost: AndroidBugReportHost by lazy {
        AndroidBugReportHost(this, canType = false) {
            buildList {
                if (::view.isInitialized && view.isAttachedToWindow) add("game" to AndroidBugReportHost.ScreenSource.Surface(view))
                presentation?.takeIf { it.isShowing }?.window?.let { w ->
                    val d = w.decorView
                    if (d.width > 0 && d.height > 0) add("second-screen" to AndroidBugReportHost.ScreenSource.OfWindow(w, d.width, d.height))
                }
                if (!isFinishing) window?.decorView?.takeIf { it.width > 0 && it.height > 0 }?.let { d ->
                    add("main-screen" to AndroidBugReportHost.ScreenSource.OfWindow(window, d.width, d.height))
                }
            }
        }
    }
    // BACK for the companion: one per companion copy (bottom screen, debug mirror).
    private val companionBack = com.pokedaisy.app.companion.ui.CompanionBack()
    private val mirrorBack = com.pokedaisy.app.companion.ui.CompanionBack()
    private val panelBack = com.pokedaisy.app.companion.ui.CompanionBack()
    /** The game's buttons for the one-screen companion while it's the window over the game (SidePanel). */
    private val panelKeys = com.pokedaisy.app.companion.ui.CompanionKeys()
    private val portraitBack = com.pokedaisy.app.companion.ui.CompanionBack()
    /** BACK for the FIELD HUD's panels (map, bag, wild, summary): the first thing a BACK tap closes. */
    private val hudBack = com.pokedaisy.app.companion.ui.CompanionBack()
    /** The FIELD HUD over the game (see [buildFieldHud]) and what it follows: SETTINGS > HUD, the phone's
     * orientation (none upright, for now), the touch controls' rows it keeps clear of, the engine's [EmulatorEngine.onField]. */
    private var fieldHudBounds by androidx.compose.runtime.mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)
    /** DS LAYOUT's pieces on the stage ([syncDsStage]): the game's backdrop under the screens, the touch screen beside
     * or inset in the game, and the floating touch window over it ([com.pokedaisy.app.companion.ui.DsTouchWindow]). */
    private lateinit var dsBackdropView: ComposeView
    /** SIDE BARS' view, the game's picture it keeps clear of, and whether a DS game's backdrop draws them itself. */
    private lateinit var sideBarsView: ComposeView
    private val barsRect = androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    private val dsBarsOwn = androidx.compose.runtime.mutableStateOf(false)
    private lateinit var dsTouchView: FrameLayout

    /** Pictures of the game for behind DS LAYOUT's screens ([DsShots]). */
    private lateinit var dsShots: DsShots
    /** The DS layouts are on (a DS game, one screen, held sideways) and the current one floats the touch screen in. */
    private val dsFloats = androidx.compose.runtime.mutableStateOf(false)
    /** The floating touch screen opened by hand (the TOUCH SCREEN hotkey, the HUD's TOUCH): up until its X closes it. */
    private val dsWindowManual = androidx.compose.runtime.mutableStateOf(false)
    private val hudOn = androidx.compose.runtime.mutableStateOf(true)
    private val hudStyle = androidx.compose.runtime.mutableStateOf(com.pokedaisy.app.companion.FieldHudStyle())
    /** The QUICK MENU (companion.ui.QuickMenu, the QUICK MENU hotkey) and the actions it shows (SETTINGS > QUICK MENU). */
    private val quickMenu = com.pokedaisy.app.companion.ui.QuickMenuState().also { q ->
        q.onRun = { runQuickAction(it) }
        q.onRepel = { id -> quickActions.repel(id) }
        // The stick onto another tile: a light tick, like a game's weapon wheel (the D-pad's steps stay silent).
        // The stick still tilted when it closes (the ring is aimed with it): kept from the game until it's let go, or the
        // player rides off - and a bike at full speed ignores the SELECT that BIKE / ROD press.
        q.onClose = { if (quickStickOff) quickStickHold = true }
        q.onAimMove = { if (::view.isInitialized) view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) }
        q.onFly = { mapsec, targets -> quickActions.flyTo(mapsec, targets) }
    }
    private val quickShown = androidx.compose.runtime.mutableStateOf(com.pokedaisy.app.companion.QuickAction.entries.toSet())
    /** The QUICK MENU's HEAL done: its animation over the game until it fades ([com.pokedaisy.app.companion.ui.HealedAnimation]). */
    private val healShow = androidx.compose.runtime.mutableStateOf<com.pokedaisy.app.companion.ui.HealShow?>(null)
    /** The joystick's directions while the QUICK MENU is open, so a new one is a press. */
    private var quickHat = 0
    /** The stick / hat off centre at the QUICK MENU's last motion event; then, once it closed, held from the game until centred. */
    private var quickStickOff = false
    private var quickStickHold = false
    /** Bumped as the QUICK MENU opens: the HUD closes its open panel (FieldHud's closePanels). */
    private val hudCloseTick = androidx.compose.runtime.mutableIntStateOf(0)
    /** A tip's SHOW ME opening a HUD panel (FieldHud's openPanel / openTick), and whether one is open (no tip over it). */
    private val hudOpenPanel = androidx.compose.runtime.mutableStateOf<Pair<com.pokedaisy.app.companion.ui.FieldHudPanel, Int>?>(null)
    private val hudOpenTick = androidx.compose.runtime.mutableIntStateOf(0)
    private val hudPanelOpen = androidx.compose.runtime.mutableStateOf(false)
    /** FEATURE TIPS' card goes on the companion when it has a screen of its own (two screens), else over the game. */
    private val tipsOnCompanion = androidx.compose.runtime.mutableStateOf(false)
    /** Between onResume and onPause: only then does play count. */
    private var tipsResumed = false
    /** Play time for the Library's support window ([com.pokedaisy.app.companion.SupportAsk]): a game running in front,
     *  not asleep, counted every 30 s into [Prefs.playMillis]. */
    private var playClock: kotlinx.coroutines.Job? = null
    private val playScope = kotlinx.coroutines.CoroutineScope(androidx.compose.ui.platform.AndroidUiDispatcher.Main)
    private val playTime by lazy { com.pokedaisy.app.companion.PlayClock(Prefs(this)) }
    private val hudUpright = androidx.compose.runtime.mutableStateOf(false)
    private val hudClear = androidx.compose.runtime.mutableStateOf(0 to 0)
    /** Bumped when a savestate loads: the item toast starts its bag baseline over. */
    private val itemToastReset = androidx.compose.runtime.mutableIntStateOf(0)
    /** ITEM POPUPS (SETTINGS > COMPANION). */
    private val itemToastOn = androidx.compose.runtime.mutableStateOf(true)
    private val hudFrame = androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    /** HUD > LAYOUT > WINGS has its room round the game ([GameViewportView.wingsPlaced]): the HUD stays up off the field too. */
    private val hudWings = androidx.compose.runtime.mutableStateOf(false)
    /** Where the HUD keeps to while touch controls show held sideways, when the game's own picture gives it no frame
     * (EXPAND): the game's middle columns ([syncHudClear]). */
    private val hudTouchFrame = androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    private val hudAvoid = androidx.compose.runtime.mutableStateOf<List<androidx.compose.ui.geometry.Rect>>(emptyList())
    private val hudEngine = kotlinx.coroutines.flow.MutableStateFlow<EmulatorEngine?>(null)
    /** BATTLE BUTTONS (same view as the HUD): SETTINGS' switch, BATTLE HINTS, one screen (no second one), and where the
     * GBA's own picture is (EXPAND: the battle's middle, which [hudFrame] leaves out). */
    private val battleButtonsOn = androidx.compose.runtime.mutableStateOf(true)
    private val battleHints = androidx.compose.runtime.mutableStateOf(true)
    /** HINTS ON GAME: the moves' verdicts in the game's own move box ([com.pokedaisy.app.companion.ui.GameMoveHints]). */
    private val hintsOnGameOn = androidx.compose.runtime.mutableStateOf(true)
    /** SETTINGS > BATTLE STYLE as Compose state: the BATTLE tab redraws when it changes (read from Prefs alone, a pick
     *  mid-game left the old look up until something else redrew the pane). */
    private val battleStyle = androidx.compose.runtime.mutableStateOf(com.pokedaisy.app.companion.BattleStyle.GEN4)
    private val hudSingleScreen = androidx.compose.runtime.mutableStateOf(false)
    /** The voice that says what people in the game say (READ ALOUD, behind FlaggedFeatures.accessibility). Made with the activity, never lazily: the emu
     * thread reaches it first, and Compose state made there isn't readable by a composition already under way. */
    private val voice = DeviceVoice(this, { Prefs(this) }) { mode -> readAloud.set(mode) }
    private val readAloud: ReadAloud = ReadAloud(
        voice, { Prefs(this).voiceByCharacter }, { ::engine.isInitialized && engine.playback.fastForward }, { Prefs(this).readBattles },
        onLongTalk = { if (::engine.isInitialized) engine.playback.tipMoments.longTalk = true },
    ) { voiceAsking.value = true }
    /** The running game's conversations can be read: its text printer is known, and a voice speaks its language. */
    @Volatile private var readAloudWorks = false
    /** No voice on this device: the card that offers one ([com.pokedaisy.app.companion.ui.VoiceAskHost]). */
    private val voiceAsking = androidx.compose.runtime.mutableStateOf(false)
    private val readAloudFont = androidx.compose.runtime.mutableStateOf<com.pokedaisy.app.companion.ui.ReadAloudFont?>(null)
    private val coreFrame = androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    /** EXPAND: the game view's rect (as [coreFrame]'s), whose margins EXPAND draws; null without EXPAND. */
    private val coreWideView = androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    private val battlePicking = androidx.compose.runtime.mutableStateOf(false)
    /** The companion beside the game when there's no second screen (see [SidePanel]). */
    private lateinit var sidePanel: SidePanel
    /** ... and under it, with the screen held upright (see [PortraitPanel]). */
    private lateinit var portraitPanel: PortraitPanel
    /** No second screen for the companion: it's in [sidePanel] or [portraitPanel], by the screen's orientation. */
    private var singleScreen = false
    private var debugMirror = false
    /** The game's stage (game, status bar, touch controls, HUD, side panel): the activity's
     * content, or the second screen's with SWAP SCREENS (see [syncPresentation]). */
    private lateinit var stage: GameScreenView
    private var stageOwner: ComposeHostOwner? = null

    /**
     * The recomposer of every Compose view on [stage] (the FIELD HUD, the touch controls, BATTLE BUTTONS, the status
     * bar, the panels), for this activity's life. Compose otherwise uses the window's, and a ComposeView keeps the
     * coroutine scope of the first one it met: with SWAP SCREENS the stage changes windows (the second screen's is
     * made again after HOME, sleep, the lid), that first one is cancelled with its window, and every tap handler on
     * the stage started in a dead scope - the views still took the touches, but nothing happened.
     */
    private val stageRecomposer = androidx.compose.runtime.Recomposer(androidx.compose.ui.platform.AndroidUiDispatcher.Main)
    private val stageRecomposing = kotlinx.coroutines.CoroutineScope(androidx.compose.ui.platform.AndroidUiDispatcher.Main)
        .launch { stageRecomposer.runRecomposeAndApplyChanges() }
    /**
     * The player is in the game (GameStart): the field or a battle has shown, or they walked (three positions - a game
     * whose field screen isn't learned yet), or the game resumed from a state. Before that (the title screen, the intro,
     * CONTINUE loading the save) the companion's PARTY / BAG / MAP / CARD wait. Emu thread writes, UI reads.
     */
    @Volatile private var playing = true
    private val playPositions = HashSet<Long>()

    /** A boot that starts at the title screen: the save tabs wait until the player is in the game. */
    private fun waitForPlay() {
        playing = false
        synchronized(playPositions) { playPositions.clear() }
        com.pokedaisy.app.companion.ui.GameStart.waiting = true
    }

    /** In the game (or resumed into it): the save tabs show. */
    private fun nowPlaying() {
        playing = true
        runOnUiThread { com.pokedaisy.app.companion.ui.GameStart.waiting = false }
    }

    /** The companion as the activity's content while the screens are swapped, with its owner. */
    private var mainCompanion: View? = null
    private var mainCompanionOwner: ComposeHostOwner? = null
    /** The companion a swap opens on: SETTINGS when the swap came from there. */
    private var companionStartTab = ""
    /** ...and SETTINGS' row it opens on (SWAP SCREENS after a swap), the same one time. */
    private var companionStartRow: String? = null

    // scripts/capture_fixture.sh support: if the EXTRA_DUMP_FIXTURE extra is a
    // directory path, the next successful (connected) telemetry sample dumps
    // raw EWRAM+IWRAM there for app/src/test's FakeMemoryReader fixtures - see
    // dumpFixtureIfPending()'s comment for why full RAM regions, not just the
    // fields a given decoder happens to read.
    private var pendingFixtureDump: File? = null
    // EXTRA_DUMP_FIXTURE_FORCE bypasses the party.isNotEmpty() readiness gate
    // below - for diagnosing a hack whose party/bag addresses are THEMSELVES
    // wrong (the exact case this exists for: party never populates because
    // the addresses are broken, so the normal gate can never fire either -
    // a chicken-and-egg problem the normal gate can't solve for itself).
    private var forceFixtureDump = false

    /** Backs the bottom-screen "States" tab. */
    private val stateSlots = object : com.pokedaisy.app.companion.StateSlots {
        override fun list() = if (::engine.isInitialized) engine.stateSlotList() else emptyList()
        override val currentIndex get() = if (::engine.isInitialized) engine.currentSlot else 0
        override fun requestSave(index: Int) { if (n3ds != null) return n3dsSaveSlot(index); if (::engine.isInitialized && !coopRefuses()) engine.requestSaveState(index) }
        override fun requestLoad(index: Int) { if (n3ds != null) return n3dsLoadSlot(index); if (::engine.isInitialized && !coopRefuses()) engine.requestLoadState(index) }
        override fun requestDelete(index: Int) { if (n3ds != null) {
            val s = states ?: return
            if (index !in SaveStates.SLOT_MIN..SaveStates.SLOT_MAX) return
            val state = s.stateFile(index)
            runCatching {
                state.delete()
                s.thumbFile(index).delete()
                s.bakFile(index).delete()
                s.bakThumbFile(index).delete()
                com.pokedaisy.app.companion.data.SnapshotCache.fileFor(state.toOkioPath()).delete()
                com.pokedaisy.app.achievements.RetroAchievements.progressFile(state).delete()
            }
        } else if (::engine.isInitialized) engine.requestDeleteState(index) }
        override fun requestUndoSave() { if (n3ds != null) return n3dsUndoSave(); if (::engine.isInitialized && !coopRefuses()) engine.requestUndoSave() }
        override fun requestUndoLoad() { if (n3ds != null) return n3dsUndoLoad(); if (::engine.isInitialized && !coopRefuses()) engine.requestUndoLoad() }
    }

    /** Backs the bottom-screen touch battle control (see PLAN.md Phase 5). A pick that hands the turn to the game
     * (a move, a switch, RUN, or BAG / POKéMON opening the game's own screen) closes the one-screen companion's window,
     * so the player sees it play out; FIGHT keeps it open, for the move list in it. */
    private val battleInput = object : com.pokedaisy.app.companion.BattleInput {
        override val menuCursor get() = if (::engine.isInitialized) engine.battleMenuCursor else -1
        override val menuOnCompanion get() = ::engine.isInitialized && engine.battleMenuHide != 0
        override val busy get() = n3ds?.battleTaps?.busy ?: if (::engine.isInitialized) engine.battleInputBusy else false
        override val busyFlow get() = if (n3ds == null && ::engine.isInitialized) engine.battleInputBusyFlow else null
        override val gameSilent get() = ::engine.isInitialized && engine.gameAudioPaused
        // A 3DS game: its own touch-screen buttons pressed (N3dsBattleTaps).
        override fun selectAction(actionIndex: Int) {
            if (actionIndex != 0) closeCompanionWindow()
            n3ds?.let { it.battleTaps.selectAction(actionIndex); return }
            if (::engine.isInitialized) engine.battleSelectAction(actionIndex)
        }
        override fun selectMove(moveIndex: Int) {
            // A double battle asks who to hit next, on the companion: it stays the player's.
            if (!(doubles && telemetry.snapshot.value.isDoubleBattle)) closeCompanionWindow()
            n3ds?.let { it.battleTaps.selectMove(moveIndex); return }
            if (::engine.isInitialized) engine.battleSelectMove(moveIndex)
        }
        override fun back() {
            n3ds?.let { it.battleTaps.back(); return }
            if (::engine.isInitialized) engine.battleBack()
        }
        // Where the DS game's target screen is mapped (NdsBattleTaps.Layout.targets) or the GBA game's target cursor was found
        // (GameBattleInput.doubles); the 3DS games' isn't yet.
        override val doubles get() = n3ds == null && ::engine.isInitialized && if (romIsNds) engine.dsTargetsMapped else engine.gbaDoubles
        override fun selectTarget(box: Int) {
            closeCompanionWindow()
            if (!::engine.isInitialized) return
            if (romIsNds) engine.battleDsSelectTarget(box) else engine.battleGbaSelectTarget(box)
        }
        override val targetScreen get() = if (!doubles) null else if (romIsNds) telemetry.targetScreen() else engine.gbaTargetScreen
        override val canSwitch get() = n3ds?.canSwitch ?: (::engine.isInitialized && (engine.battleSwitchAddrs != null || dsSwitchWorks()))
        override val lastBall get() = if (::engine.isInitialized) engine.playback.lastBall?.current else null
        override fun throwBall() { if (::engine.isInitialized) engine.battleThrowBall() }
        override fun switchTo(personality: Long) = switchTo(personality, -1)
        override fun switchTo(personality: Long, slot: Int) {
            closeCompanionWindow()
            n3ds?.let { it.switchTo(personality, slot); return }
            if (!::engine.isInitialized) return
            if (romIsNds) {
                val r = com.pokedaisy.app.companion.data.InProcessReader
                val place = runCatching {
                    dsSwitchBattle()?.let { com.pokedaisy.app.companion.data.gen4SwitchSlot(r, it, personality, slot) }
                        ?: dsSwitchBattle5()?.let { com.pokedaisy.app.companion.data.gen5SwitchSlot(r, it, personality, slot) }
                }.getOrNull() ?: return
                engine.battleDsSwitchTo(place)
            } else engine.battleSwitchTo(personality, slot)
        }
        override val undoTurns get() = if (::engine.isInitialized && n3ds == null) engine.playback.battleUndo.turns else 0
        override fun undoTurn() { if (::engine.isInitialized) engine.requestUndoTurn() }
    }

    /** The one-screen companion's window goes away (a battle pick, FLY): the game's to see now. Any thread. */
    private fun closeCompanionWindow() {
        runOnUiThread {
            if (::sidePanel.isInitialized) sidePanel.closeWindow()
            // The buttons on the other screen's companion (X): the game's again, it's the game's turn.
            // (The battle's own hand-over: while a menu is up there's more to pick, and the turn takes them back itself.)
            if (!battleButtons.held) setBottomFocus(false)
        }
    }

    /** USE / GIVE / TAKE, the way the game does them (FieldItems.kt): the retail games in every language mapped so
     * far, the hacks that are retail code edited in place and the rebuilds whose config carries its own (Recharged
     * Emerald); the code CRCs decide the rest. */

    /** WHICH GAME IS THIS?: the player's answers, taken by the sampler on its next pass (the emulator thread). */
    private val gamePick get() = telemetry.gamePick

    /** The match notice's SHARE - the player's yes to sending exactly what it listed. */
    private val shareBestEffort = com.pokedaisy.app.companion.data.BestEffortSharing(BuildConfig.VERSION_NAME) { r ->
        BestEffortShare.share(this, r)
    }

    /** NOT SUPPORTED's ASK FOR SUPPORT: the ROM's SHA-1 off the UI thread, then the request form in a browser. */
    private val askForSupport: () -> Unit = {
        rom?.let { r ->
            Thread({
                val url = RomSupportRequest.url(r)
                runOnUiThread { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
            }, "pokedaisy-support-request").apply { isDaemon = true; start() }
        }
    }

    private val fieldSupport = com.pokedaisy.app.companion.data.FieldItemSupportCache()

    /** LEVEL UP ALL's roster from the emu thread on a free field, its plans worked out off it (shared with iOS). */
    private val fieldLevelUpAll = com.pokedaisy.app.companion.FieldLevelUpAll(
        support = ::fieldItemSupport,
        session = { if (::engine.isInitialized && engine.running) engine.gameSession else null },
        snapshot = { telemetry.snapshot.value },
        onField = { ::engine.isInitialized && engine.onField.value },
        deliver = { result -> runOnUiThread(result) },
        onApplied = { RetroAchievements.setLevelUpUsed(true) },
    )

    private fun levelUpOffer(done: (com.pokedaisy.app.companion.data.LevelUpOffer?) -> Unit) = fieldLevelUpAll.offer(done)

    private fun levelUpApply(
        planned: List<com.pokedaisy.app.companion.data.PlannedRaise>,
        rules: com.pokedaisy.app.companion.data.LevelUpRules,
        done: (com.pokedaisy.app.companion.data.LevelUpResult) -> Unit,
    ) = fieldLevelUpAll.apply(planned, rules, done)

    private fun fieldItemSupport(): com.pokedaisy.app.companion.data.FieldItemSupport? {
        val snapshot = telemetry.snapshot.value
        if (romBlocked != null) { com.pokedaisy.app.companion.data.FlyWithoutMoveGame.active = false; return null }
        if (!::engine.isInitialized || !engine.running) return null
        return fieldSupport.get(snapshot, romCode, romRev, telemetry.knownFieldItems())
    }

    private fun centerFound() = if (::engine.isInitialized && engine.running) engine.gameOptions.discovery.center else null

    /** TRADE EVOLUTIONS' calls for the loaded ROM ([com.pokedaisy.app.companion.data.tradeEvoFor]), its code checked once
     * per ROM; null where the game has none (a hack, another language, a Game Boy or DS game). */
    private val verifiedTradeEvolutions by lazy {
        com.pokedaisy.app.companion.FieldTradeSupport(com.pokedaisy.app.companion.data.InProcessReader::readCoreMemory)
    }

    private fun tradeEvoFns(): com.pokedaisy.app.companion.data.TradeEvoFns? {
        if (romIsGameBoy || romIsNds || !::engine.isInitialized || !engine.running) return null
        return verifiedTradeEvolutions.get(telemetry.snapshot.value, romCode, romRev)
    }

    private fun retailFieldKey(): Pair<String, Boolean>? {
        if (romIsGameBoy || romIsNds) return null
        // A rebuild on retail's game code (Recharged Emerald): none of retail's code, its builds' own records (the CRCs pick
        // the build). Emerald Legacy has records of its own; the hacks edited into retail in place (the FireRed ones, Kaizo,
        // the randomized carts...) run its tables. The code CRCs decide.
        val hack = com.pokedaisy.app.companion.data.runningEmeraldHack != null
        return "$romCode/$romRev/${telemetry.snapshot.value.game}/${com.pokedaisy.app.companion.data.romGameCode}" to hack
    }

    private val verifiedTms by lazy {
        com.pokedaisy.app.companion.FieldTmSupport(com.pokedaisy.app.companion.data.InProcessReader::readCoreMemory)
    }

    private fun tmFns(): com.pokedaisy.app.companion.data.TmFns? {
        if (retailFieldKey() == null || !::engine.isInitialized || !engine.running) return null
        return verifiedTms.get(telemetry.snapshot.value, romCode, romRev)
    }

    private val fieldFlash by lazy {
        val verified = com.pokedaisy.app.companion.FieldFlashSupport(
            com.pokedaisy.app.companion.data.InProcessReader::readCoreMemory)
        com.pokedaisy.app.companion.FieldFlashAction(sharedItemUse,
            { if (romIsGameBoy || romIsNds || fieldItemSupport()?.fns?.party == null) null
              else verified.get(telemetry.snapshot.value, romCode, romRev) },
            { telemetry.snapshot.value }, com.pokedaisy.app.companion.data.InProcessReader::readCoreMemory,
            ::closeCompanionWindow)
    }

    /** The shared GB coordinator verifies ROM code and owns queued PC / FLY results. */
    private fun gameBoyFields(): com.pokedaisy.app.companion.GameBoyFieldActions? {
        if (!::engine.isInitialized) return null
        val current = engine
        return current.playback.bindGameBoyFields(
            enabled = { romIsGameBoy && engine === current && current.running && romBlocked == null },
            rom = { off, len -> MgbaCore.pkRomRead(off, len) },
            deliver = { result -> runOnUiThread(result) }, handedOver = ::closeCompanionWindow)
    }
    private fun gbField() = gameBoyFields()?.field

    @Volatile private var gbBoxCache: Pair<com.pokedaisy.app.companion.data.GbField, Boolean>? = null
    /** This game session's save file backed up before its first Game Boy box move (reset on [loadRom]). */
    @Volatile private var gbBoxesBackedUp = false

    /** The Game Boy game's PC moves (Red / Blue / Yellow's and Crystal's current box), their code checked in the cart once per game. */
    private fun gbBoxField(): com.pokedaisy.app.companion.data.GbField? {
        val field = gbField() ?: return null
        val box = field.pcBox ?: return null
        gbBoxCache?.let { (f, ok) -> if (f === field) return field.takeIf { ok } }
        if (!::engine.isInitialized || !engine.running) return null
        val ok = runCatching { box.codeMatches { off, len -> MgbaCore.pkRomRead(off, len) } }.getOrElse { return null }
        Log.i("pokedaisy", "Game Boy PC moves (${field.javaClass.simpleName}): ${if (ok) "code found" else "code not found"}")
        gbBoxCache = field to ok
        return field.takeIf { ok }
    }

    @Volatile private var gbTradeCache: Pair<com.pokedaisy.app.companion.data.GbField, Boolean>? = null

    /** The Game Boy game's TRADE EVOLUTIONS ([com.pokedaisy.app.companion.data.GbTradeEvo]), their code checked in the cart once per game. */
    private fun gbTradeField(): com.pokedaisy.app.companion.data.GbField? {
        val field = gbField()?.takeIf { it.tradeEvo != null } ?: return null
        gbTradeCache?.let { (f, ok) -> if (f === field) return field.takeIf { ok } }
        if (!::engine.isInitialized || !engine.running) return null
        val ok = runCatching { field.tradeCodeMatches { off, len -> MgbaCore.pkRomRead(off, len) } }.getOrElse { return null }
        Log.i("pokedaisy", "Game Boy trade evolutions (${field.javaClass.simpleName}): ${if (ok) "code found" else "code not found"}")
        gbTradeCache = field to ok
        return field.takeIf { ok }
    }

    @Volatile private var gbSwapCache: Pair<com.pokedaisy.app.companion.data.GbField, Boolean>? = null

    /** The Game Boy game's party SWITCH ([com.pokedaisy.app.companion.data.GbField.swapParty]): Red / Blue / Yellow's on the
     * field's own checked code; Crystal / Gold / Silver's calls the game: the PC moves' code ([gbBoxField]) and SwapMonAndMail's,
     * checked on its own so a miss there leaves the PC's moves alone. */
    private fun gbPartySwapField(): com.pokedaisy.app.companion.data.GbField? {
        val field = gbField()?.takeIf { it.swapsParty } ?: return null
        if (field !is com.pokedaisy.app.companion.data.GbField.CrystalEngine) return field
        if (gbBoxField() !== field) return null
        gbSwapCache?.let { (f, ok) -> if (f === field) return field.takeIf { ok } }
        val ok = runCatching { field.partySwapMatches { off, len -> MgbaCore.pkRomRead(off, len) } }.getOrElse { return null }
        Log.i("pokedaisy", "Game Boy party switch: ${if (ok) "code found" else "code not found"}")
        gbSwapCache = field to ok
        return field.takeIf { ok }
    }

    @Volatile private var gbMoveCache: Pair<com.pokedaisy.app.companion.data.GbField, Boolean>? = null

    /** The Game Boy game's move from box to box: the PC moves' code ([gbBoxField]) and InsertPokemonIntoBox's, checked on its own. */
    private fun gbBoxMoveField(): com.pokedaisy.app.companion.data.GbField? {
        val field = gbBoxField() ?: return null
        val box = field.pcBox ?: return null
        gbMoveCache?.let { (f, ok) -> if (f === field) return field.takeIf { ok } }
        val ok = runCatching { box.moveMatches { off, len -> MgbaCore.pkRomRead(off, len) } }.getOrElse { return null }
        Log.i("pokedaisy", "Game Boy box to box move: ${if (ok) "code found" else "code not found"}")
        gbMoveCache = field to ok
        return field.takeIf { ok }
    }

    @Volatile private var gbItemCache: Pair<com.pokedaisy.app.companion.data.GbField, Boolean>? = null

    /** The Game Boy game's bag USE (Gen1ItemUse.kt, Gen2ItemUse.kt), its code checked in the cart once per game. */
    private fun gbItemField(): com.pokedaisy.app.companion.data.GbField? {
        val field = gbField() ?: return null
        val calls = field.bagUse ?: return null
        gbItemCache?.let { (f, ok) -> if (f === field) return field.takeIf { ok } }
        if (!::engine.isInitialized || !engine.running) return null
        val ok = runCatching { calls.codeMatches { off, len -> MgbaCore.pkRomRead(off, len) } }.getOrElse { return null }
        Log.i("pokedaisy", "Game Boy bag USE (${field.javaClass.simpleName}): ${if (ok) "code found" else "code not found"}")
        gbItemCache = field to ok
        return field.takeIf { ok }
    }

    @Volatile private var gbPcItemsCache: Pair<com.pokedaisy.app.companion.data.GbField, Boolean>? = null
    @Volatile private var gbHatchCache: Pair<com.pokedaisy.app.companion.data.GbField, Boolean>? = null
    @Volatile private var gbGiveCache: Pair<com.pokedaisy.app.companion.data.GbField, Boolean>? = null

    /** The bag's GIVE / TAKE on Gold / Silver / Crystal ([com.pokedaisy.app.companion.data.GbField.givesItems]), their code
     * checked in the cart once per game. */
    private fun gbGiveField(): com.pokedaisy.app.companion.data.GbField? {
        val field = gbField() ?: return null
        gbGiveCache?.let { (f, ok) -> if (f === field) return field.takeIf { ok } }
        if (!::engine.isInitialized || !engine.running) return null
        val ok = runCatching { field.givesItems { off, len -> MgbaCore.pkRomRead(off, len) } }.getOrElse { return null }
        Log.i("pokedaisy", "Game Boy GIVE / TAKE (${field.javaClass.simpleName}): ${if (ok) "code found" else "code not found"}")
        gbGiveCache = field to ok
        return field.takeIf { ok }
    }

    /** A Game Boy GIVE of [itemId]: an item of the ITEMS or BALLS pocket the game lets a Pokémon hold. */
    private fun gbGive(itemId: Int) = romIsGameBoy && gbGiveField()?.givable(itemId) == true &&
        telemetry.snapshot.value.items.any { it.itemId == itemId && it.quantity > 0 &&
            (it.pocket == com.pokedaisy.app.companion.data.POCKET_ITEMS || it.pocket == com.pokedaisy.app.companion.data.POCKET_POKE_BALLS) }

    /** A Game Boy job on the emu thread through [gbGiveField] (NOT_NOW in a battle, as the party menu's GIVE / TAKE). */
    private fun <T> gbGiveJob(failed: T, notNow: T, done: (T) -> Unit, job: (com.pokedaisy.app.companion.data.GbField, com.pokedaisy.app.companion.data.GameCalls) -> T) {
        val field = gbGiveField()
        if (field == null || !::engine.isInitialized || !engine.running) return done(failed)
        val inBattle = telemetry.snapshot.value.inBattle
        if (inBattle) return done(com.pokedaisy.app.companion.fieldActionBattleResult(notNow))
        engine.requestFieldItemJob(false) { calls, busy ->
            val out = if (busy) notNow else runCatching { job(field, calls) }
                .getOrElse { Log.e("pokedaisy", "Game Boy GIVE / TAKE failed", it); failed }
            Log.i("pokedaisy", "Game Boy GIVE / TAKE: $out")
            runOnUiThread { done(out) }
        }
    }

    /** QUICK HATCH on a Game Boy Color game ([com.pokedaisy.app.companion.data.GbField.hatchSoon]), its step code found in the
     * cart once per game. */
    private fun gbHatchField(): com.pokedaisy.app.companion.data.GbField? {
        val field = gbField()?.takeIf { it.quickHatch } ?: return null
        gbHatchCache?.let { (f, ok) -> if (f === field) return field.takeIf { ok } }
        if (!::engine.isInitialized || !engine.running) return null
        val ok = runCatching { field.hatchMatches { off, len -> MgbaCore.pkRomRead(off, len) } }.getOrElse { return null }
        Log.i("pokedaisy", "Game Boy QUICK HATCH (${field.javaClass.simpleName}): ${if (ok) "code found" else "code not found"}")
        gbHatchCache = field to ok
        return field.takeIf { ok }
    }

    /** The Game Boy game's PC items (GbPcItems.kt), their code checked in the cart once per game. */
    private fun gbPcItemsField(): com.pokedaisy.app.companion.data.GbField? {
        val field = gbField() ?: return null
        val items = field.pcItems ?: return null
        gbPcItemsCache?.let { (f, ok) -> if (f === field) return field.takeIf { ok } }
        if (!::engine.isInitialized || !engine.running) return null
        val ok = runCatching { items.codeMatches { off, len -> MgbaCore.pkRomRead(off, len) } }.getOrElse { return null }
        Log.i("pokedaisy", "Game Boy PC items (${field.javaClass.simpleName}): ${if (ok) "code found" else "code not found"}")
        gbPcItemsCache = field to ok
        return field.takeIf { ok }
    }

    /** A move between the bag and the PC's items ([move]) on the emu thread, where the bag's PC could open now. Both lists are
     * RAM, saved with the game: no save file is touched. */
    private fun onGbPcItems(
        done: (com.pokedaisy.app.companion.data.PcItemResult) -> Unit,
        move: (com.pokedaisy.app.companion.data.GbPcItems, com.pokedaisy.app.companion.data.GameCalls) ->
            com.pokedaisy.app.companion.data.PcItemResult,
    ) {
        val field = gbPcItemsField()
        if (field == null || !::engine.isInitialized || !engine.running) return done(com.pokedaisy.app.companion.data.PcItemResult.FAILED)
        if (telemetry.snapshot.value.inBattle) return done(com.pokedaisy.app.companion.data.PcItemResult.IN_BATTLE)
        engine.requestFieldItemJob(false) { calls, busy ->
            val res = if (busy) com.pokedaisy.app.companion.data.PcItemResult.NOT_NOW
            else runCatching { field.pcItemMove(calls) { p -> move(p, calls) } }
                .getOrElse { Log.e("pokedaisy", "Game Boy PC item move failed", it); com.pokedaisy.app.companion.data.PcItemResult.FAILED }
            Log.i("pokedaisy", "Game Boy PC item move: $res")
            runOnUiThread { done(res) }
        }
    }

    /** Runs [job] on the emu thread with the Game Boy bag USE's field, a battle's NOT_NOW as IN_BATTLE. */
    private fun <T> gbItemJob(failed: T, done: (T) -> Unit, job: (com.pokedaisy.app.companion.data.GbField, com.pokedaisy.app.companion.data.GameCalls) -> T) {
        val field = gbItemField()
        if (field == null || !::engine.isInitialized || !engine.running) return done(failed)
        val inBattle = telemetry.snapshot.value.inBattle
        engine.requestFieldItemJob(inBattle) { calls, busy ->
            val out = if (busy) failed else runCatching { job(field, calls) }
                .getOrElse { Log.e("pokedaisy", "Game Boy bag USE failed", it); failed }
            Log.i("pokedaisy", "Game Boy bag USE: $out")
            runOnUiThread { done(if (inBattle) com.pokedaisy.app.companion.fieldActionBattleResult(out) else out) }
        }
    }

    /** The save file backed up (whatever SAVE BACKUPS says): before a Game Boy box change or this session's first move. */
    private fun backUpSaveNow(r: File): Boolean {
        val save = SavesLocation.saveFor(this, Prefs(this), r)
        return runCatching {
            val newest = SaveBackups.list(save).firstOrNull()
            SaveBackups.snapshot(save, force = true) != null ||
                newest != null && SaveBackups.sameSave(newest.readBytes(), save.readBytes())
        }.getOrDefault(false).also { if (!it) Log.w("pokedaisy", "Game Boy box: no backup of $save") }
    }

    /** A DS game whose Repel steps the reader knows (Platinum, HeartGold / SoulSilver, Black). */
    private fun dsRepelKnown(): Boolean =
        romIsNds && com.pokedaisy.app.companion.data.DsWildRates.repelKnown(telemetry.snapshot.value.game)

    /** Shared DS field actions (bag USE/GIVE/TAKE, Repel, Trade Evolutions) over `pk_nds_call.h`. */
    private val dsFieldActions = com.pokedaisy.app.companion.DsFieldActions(
        active = { dsJobs && ::engine.isInitialized && engine.running },
        session = { if (::engine.isInitialized && engine.running) engine.gameSession else null },
        snapshot = { telemetry.snapshot.value },
        fieldState = { if (::engine.isInitialized) engine.fieldState else 0 },
        cartFeatures = { dsCart },
        tradeEvoEnabled = { Prefs(this).tradeEvolutions },
        handedOver = ::closeCompanionWindow,
        deliver = { result -> runOnUiThread(result) },
        postAction = MgbaCore::pkNdsAction,
        actionStatus = MgbaCore::pkNdsActionStatus,
        actionResults = MgbaCore::pkNdsActionResults,
        setItemEffect = MgbaCore::pkNdsItemEffect,
        running = { romIsNds && romBlocked == null && ::engine.isInitialized && engine.running },
        hmFree = { Prefs(this).hmFree && dsHmKnown() },
        reusableTms = { com.pokedaisy.app.companion.data.ReusableTms.builtIn || dsReusableTmsWorks() && companionSettings.reusableTms },
    )

    private val sharedItemUse = com.pokedaisy.app.companion.FieldItemUse(
        support = ::fieldItemSupport,
        session = { if (::engine.isInitialized && engine.running) engine.gameSession else null },
        inBattle = { telemetry.snapshot.value.inBattle },
        centerMetadata = ::centerFound,
        tmMetadata = ::tmFns,
        handedOver = ::closeCompanionWindow,
        deliver = { result -> runOnUiThread(result) },
    )

    private val sharedClassicFly = com.pokedaisy.app.companion.ClassicFlyAction(
        sharedItemUse, ::fieldItemSupport,
        session = { if (::engine.isInitialized && engine.running) engine.gameSession else null },
    )

    private val partyActions = com.pokedaisy.app.companion.FieldPartyActions(
        sharedItemUse, { if (::engine.isInitialized && engine.running) engine.gameSession else null },
        { telemetry.snapshot.value },
        { if (romIsNds || romIsGameBoy) null else telemetry.knownPartyReorderConfig() },
        { if (::engine.isInitialized) engine.fieldState else 0 },
        { result -> runOnUiThread(result) },
    )

    private val tradeEvolutions = com.pokedaisy.app.companion.FieldTradeEvolution(
        partyActions, sharedItemUse, ::tradeEvoFns,
        { Prefs(this).tradeEvolutions }, { ::engine.isInitialized && engine.onField.value }, ::closeCompanionWindow,
    )

    /** QUICK HATCH's counter offset for the loaded ROM ([com.pokedaisy.app.companion.data.runningQuickHatchCounterOff]); null on a Game
     * Boy or DS game and in every game it doesn't know. */
    private fun quickHatchOff(): Int? {
        if (romIsGameBoy || romIsNds || !::engine.isInitialized || !engine.running) return null
        return com.pokedaisy.app.companion.data.runningQuickHatchCounterOff(telemetry.snapshot.value.game, romCode)
    }

    private val quickHatchUse = com.pokedaisy.app.companion.FieldQuickHatch(
        tradeEvolutions, sharedItemUse, ::quickHatchOff, { com.pokedaisy.app.companion.data.activeNativeConfig },
        { Prefs(this).quickHatch }, { ::engine.isInitialized && engine.onField.value }, ::closeCompanionWindow,
    )

    private val sharedPc = com.pokedaisy.app.companion.GamePcAction(
        gameBoy = ::gameBoyFields, gba = sharedItemUse, handedOver = ::closeCompanionWindow,
        pcUsed = { com.pokedaisy.app.companion.FeatureTips.used(TipId.PC) },
    )

    private val itemUse = object : com.pokedaisy.app.companion.ItemUse by quickHatchUse {
        private fun dsRepel(itemId: Int) = dsRepelKnown() && com.pokedaisy.app.companion.data.GEN4_REPEL_KINDS.any { it.first == itemId }
        private fun dsBag() = dsFieldActions.canBag() && dsCalls()
        private fun dsUse(itemId: Int) = dsCalls() && dsFieldActions.canUseBag(itemId)
        private fun dsGive(itemId: Int) = dsCalls() && dsFieldActions.canGiveBag(itemId)
        /** A DS TM / HM ([com.pokedaisy.app.companion.data.DsTm]): RAM writes, every DS core. */
        private fun dsTm(itemId: Int) = romIsNds && dsFieldActions.canTeach(itemId)
        /** A 3DS game's session once its cart's items are read ([com.pokedaisy.app.n3ds.N3dsBag]): RAM writes on the free field. */
        private fun n3dsBag() = n3ds?.takeIf { it.bagWorks }
        private fun n3dsRepel(itemId: Int) = n3dsBag()?.repelKnown == true && com.pokedaisy.app.companion.data.GEN4_REPEL_KINDS.any { it.first == itemId }
        private fun n3dsUse(itemId: Int) = n3dsBag()?.canUse(itemId) == true
        private fun n3dsTm(itemId: Int) = n3dsBag()?.canTeach(itemId) == true
        private fun n3dsGive(itemId: Int) = n3dsBag()?.canHold(itemId) == true
        /** [job] on the session off the UI thread (a memory read waits for a frame), its answer back on it. */
        private fun <T> n3dsJob(failed: T, done: (T) -> Unit, job: (com.pokedaisy.app.n3ds.N3dsSession) -> T) {
            val session = n3dsBag() ?: return done(failed)
            Thread({
                val out = runCatching { job(session) }.getOrElse { Log.e("pokedaisy", "3DS bag failed", it); failed }
                runOnUiThread { done(out) }
            }, "pokedaisy-n3ds-bag").start()
        }
        private val noTargets = com.pokedaisy.app.companion.data.PartyTargets(com.pokedaisy.app.companion.data.ItemUseResult.FAILED)
        private fun n3dsBadge() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.N3DS_ITEMS)
        /** The Game Boy game's bag USE ([gbItemField]) takes [itemId]. */
        private fun gbUse(itemId: Int) = romIsGameBoy && gbItemField()?.bagUse?.usable(itemId) == true
        override fun canUse(itemId: Int) = n3dsRepel(itemId) || n3dsUse(itemId) || n3dsTm(itemId) || gbUse(itemId) || dsRepel(itemId) || dsTm(itemId) || dsUse(itemId) || sharedItemUse.canUse(itemId)
        override fun canGive(itemId: Int) = n3dsGive(itemId) || gbGive(itemId) || dsGive(itemId) || sharedItemUse.canGive(itemId)
        override fun useBadge(itemId: Int) =
            if (n3ds != null) n3dsBadge() else if (dsTm(itemId)) com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.DS_TMS) else sharedItemUse.useBadge(itemId)
        override fun giveBadge(itemId: Int) =
            if (n3ds != null) n3dsBadge() else if (gbGive(itemId)) com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GIVE_GEN2) else sharedItemUse.giveBadge(itemId)
        override fun marked(itemId: Int) = n3dsRepel(itemId) || n3dsUse(itemId) || n3dsTm(itemId) || n3dsGive(itemId) || gbUse(itemId) || gbGive(itemId) || dsRepel(itemId) || dsTm(itemId) || dsUse(itemId) || dsGive(itemId) || sharedItemUse.marked(itemId)
        override fun picksMon(itemId: Int) =
            if (romIsGameBoy) gbItemField()?.bagUse?.picksMon(itemId) == true else n3dsUse(itemId) || n3dsTm(itemId) || dsTm(itemId) || dsUse(itemId) || sharedItemUse.picksMon(itemId)
        override fun picksMove(itemId: Int) =
            if (romIsGameBoy) gbItemField()?.bagUse?.picksMove(itemId) == true
            else n3dsBag()?.picksMove(itemId) == true || n3dsTm(itemId) || dsTm(itemId) || (dsCalls() && dsFieldActions.picksMove(itemId)) || sharedItemUse.picksMove(itemId)

        private val failed = com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.FAILED)

        // QUICK HATCH: a 3DS game's, a Gen 4 / 5 DS game's (hatchGen4Soon / hatchGen5Soon), Gold / Silver / Crystal's, or the GBA games'.
        override fun canHatch() = when {
            n3ds != null -> Prefs(this@PokeDaisyActivity).quickHatch && n3dsBag() != null
            romIsNds -> dsQuickHatch && Prefs(this@PokeDaisyActivity).quickHatch
            romIsGameBoy -> Prefs(this@PokeDaisyActivity).quickHatch && gbHatchField() != null
            else -> quickHatchUse.canHatch()
        }

        override fun hatch(slot: Int, personality: Long, done: (com.pokedaisy.app.companion.data.HatchResult) -> Unit) = when {
            // A 3DS game ([com.pokedaisy.app.n3ds.N3dsParty.hatch]): the window over the game goes, the player walks next.
            n3ds != null -> n3dsJob(com.pokedaisy.app.companion.data.HatchResult.FAILED, { r -> if (r == com.pokedaisy.app.companion.data.HatchResult.HATCHING) closeCompanionWindow(); done(r) }) { it.hatch(slot, personality) }
            romIsNds -> dsHatch(slot, personality, done = done)
            romIsGameBoy -> gbHatch(slot, personality, done)
            else -> quickHatchUse.hatch(slot, personality, done)
        }

        /** A Gen 5 DS game (hatchGen5Soon): the Egg's record in RAM with no cycles left, on the emu thread with the field free
         * by its own read; the game hatches it on the next step. [tries]: frames to wait for one where the game isn't reading
         * the party ([com.pokedaisy.app.companion.data.DsCenter.atRest]). */
        private fun dsHatch(slot: Int, personality: Long, tries: Int = 30, done: (com.pokedaisy.app.companion.data.HatchResult) -> Unit) {
            val fail = com.pokedaisy.app.companion.data.HatchResult.FAILED
            if (!canHatch() || !::engine.isInitialized || !engine.running) return done(fail)
            val game = telemetry.snapshot.value.game
            val inBattle = telemetry.snapshot.value.inBattle
            engine.requestFieldItemJob(inBattle) { calls, busy ->
                val bits = engine.fieldState
                val free = !busy && bits and com.pokedaisy.app.companion.data.GameField.SCREEN != 0 &&
                    bits and (com.pokedaisy.app.companion.data.GameField.LOCKED or com.pokedaisy.app.companion.data.GameField.MENU or
                        com.pokedaisy.app.companion.data.GameField.BATTLE) == 0
                if (free && tries > 0 && !com.pokedaisy.app.companion.data.DsCenter.atRest(game, calls::read)) {
                    dsHatch(slot, personality, tries - 1, done)
                    return@requestFieldItemJob
                }
                val gen4 = dsGen4Hatch
                val res = runCatching {
                    if (gen4 != null) {
                        game?.let { com.pokedaisy.app.companion.data.gen4ConfigFor(it) }
                            ?.let { com.pokedaisy.app.companion.data.hatchGen4Soon(it, gen4, calls, slot, personality, free) } ?: fail
                    } else {
                        game?.let { com.pokedaisy.app.companion.data.gen5ConfigFor(it) }
                            ?.let { com.pokedaisy.app.companion.data.hatchGen5Soon(it, calls, slot, personality, free) } ?: fail
                    }
                }.getOrElse { Log.e("pokedaisy", "quick hatch (DS) failed", it); fail }
                Log.i("pokedaisy", "quick hatch (DS): $res")
                runOnUiThread {
                    // The player walks next: the window over the game goes.
                    if (res == com.pokedaisy.app.companion.data.HatchResult.HATCHING) closeCompanionWindow()
                    done(res)
                }
            }
        }

        override fun use(itemId: Int, done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) {
            if (n3dsRepel(itemId)) return n3dsJob(failed, done) { s ->
                s.useRepel(itemId, com.pokedaisy.app.companion.data.GEN4_REPEL_KINDS.first { it.first == itemId }.second)
            }
            if (gbUse(itemId)) {
                // A TM, a party screen or a text of the game's own: the companion window gets out of its way.
                val handsOver = gbItemField()?.bagUse?.inGame(itemId) == true
                return gbItemJob(com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW), { out ->
                    if (handsOver && (out.result == com.pokedaisy.app.companion.data.ItemUseResult.IN_GAME ||
                            out.result == com.pokedaisy.app.companion.data.ItemUseResult.USED)) closeCompanionWindow()
                    done(out)
                }) { f, calls ->
                    f.useItem(calls, itemId, null, 0)
                }
            }
            if (dsRepel(itemId)) {
                // Plain RAM writes on the emu thread, with the field free by its own read (MgbaCore.FIELD_SCREEN, not locked).
                if (!::engine.isInitialized || !engine.running) return done(failed)
                val inBattle = telemetry.snapshot.value.inBattle
                val steps = com.pokedaisy.app.companion.data.GEN4_REPEL_KINDS.first { it.first == itemId }.second
                engine.requestFieldItemJob(inBattle) { calls, _ ->
                    val out = runCatching {
                        com.pokedaisy.app.companion.data.DsWildRates.useRepel(telemetry.snapshot.value.game, calls, itemId, steps, engine.fieldState)
                    }.getOrElse { Log.e("pokedaisy", "repel failed", it); failed }
                    Log.i("pokedaisy", "item use (DS): $out")
                    runOnUiThread { done(if (inBattle) com.pokedaisy.app.companion.fieldActionBattleResult(out) else out) }
                }
                return
            }
            sharedItemUse.use(itemId, done)
        }

        override fun targets(itemId: Int, give: Boolean, done: (com.pokedaisy.app.companion.data.PartyTargets) -> Unit) {
            if (n3ds != null) return n3dsJob(noTargets, done) { if (!give && it.canTeach(itemId)) it.teachTargets(itemId) else it.itemTargets(itemId, give) }
            if (romIsGameBoy) {
                if (give) return gbGiveJob(com.pokedaisy.app.companion.data.PartyTargets(com.pokedaisy.app.companion.data.ItemUseResult.FAILED),
                    com.pokedaisy.app.companion.data.PartyTargets(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW), done) { f, calls ->
                    f.giveTargets(calls, itemId)
                }
                return gbItemJob(com.pokedaisy.app.companion.data.PartyTargets(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW), done) { f, calls ->
                    f.itemTargets(calls, itemId)
                }
            }
            if (!give && dsTm(itemId)) return dsFieldActions.teachTargets(itemId, done)
            if (if (give) dsGive(itemId) else dsUse(itemId)) dsFieldActions.bagTargets(itemId, give, done) else sharedItemUse.targets(itemId, give, done)
        }

        override fun useOn(itemId: Int, target: com.pokedaisy.app.companion.data.PartyTarget, moveIndex: Int, done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) {
            if (n3ds != null) return n3dsJob(failed, done) { if (it.canTeach(itemId)) it.teach(itemId, target, moveIndex) else it.useItem(itemId, target, moveIndex) }
            if (romIsGameBoy) {
                return gbItemJob(com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW), { out ->
                    // A TM, RARE CANDY or a stone: the game's own screens do the rest, so the companion window gets out of their way.
                    if (out.result == com.pokedaisy.app.companion.data.ItemUseResult.TEACHING ||
                        out.result == com.pokedaisy.app.companion.data.ItemUseResult.USING_IN_GAME) closeCompanionWindow()
                    done(out)
                }) { f, calls ->
                    f.useItem(calls, itemId, target, moveIndex)
                }
            }
            if (dsTm(itemId)) return dsFieldActions.teach(itemId, target, moveIndex, done)
            if (dsUse(itemId)) dsFieldActions.bagOnMon(com.pokedaisy.app.companion.data.DsBag.USE, itemId, target, moveIndex, done) else sharedItemUse.useOn(itemId, target, moveIndex, done)
        }

        override fun give(itemId: Int, target: com.pokedaisy.app.companion.data.PartyTarget, done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) =
            if (n3ds != null) n3dsJob(failed, done) { it.giveItem(itemId, target) }
            else if (romIsGameBoy) gbGiveJob(com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.FAILED),
                com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW), done) { f, calls ->
                f.giveItem(calls, itemId, target)
            }
            else if (dsGive(itemId)) dsFieldActions.bagOnMon(com.pokedaisy.app.companion.data.DsBag.GIVE, itemId, target, 0, done) else sharedItemUse.give(itemId, target, done)

        override fun canTake() = if (n3ds != null) n3dsBag() != null else if (romIsGameBoy) gbGiveField() != null else dsBag() || sharedItemUse.canTake()

        /** Gold / Silver / Crystal: two bytes on the free field, the hatch the game's own on the next step. */
        private fun gbHatch(slot: Int, personality: Long, done: (com.pokedaisy.app.companion.data.HatchResult) -> Unit) {
            val field = gbHatchField()
            if (field == null || !Prefs(this@PokeDaisyActivity).quickHatch) return done(com.pokedaisy.app.companion.data.HatchResult.FAILED)
            if (!::engine.isInitialized || !engine.running) return done(com.pokedaisy.app.companion.data.HatchResult.FAILED)
            if (telemetry.snapshot.value.inBattle) return done(com.pokedaisy.app.companion.data.HatchResult.NOT_NOW)
            engine.requestFieldItemJob(false) { calls, busy ->
                val out = if (busy) com.pokedaisy.app.companion.data.HatchResult.NOT_NOW
                else runCatching { field.hatchSoon(calls, slot, personality) }
                    .getOrElse { Log.e("pokedaisy", "Game Boy QUICK HATCH failed", it); com.pokedaisy.app.companion.data.HatchResult.FAILED }
                Log.i("pokedaisy", "Game Boy QUICK HATCH: $out")
                runOnUiThread {
                    // The player walks next: the window over the game goes.
                    if (out == com.pokedaisy.app.companion.data.HatchResult.HATCHING) closeCompanionWindow()
                    done(out)
                }
            }
        }

        // The POKéMON CENTER: the DS games' (DsCenter: RAM writes, on every DS core), the Game Boy games' (GbCenter) or the GBA
        // games' own routines.
        private fun dsCenter() = romIsNds && dsFieldActions.canCenter()
        // A 3DS game's ([com.pokedaisy.app.n3ds.N3dsParty]): RAM writes too.
        override fun relearnable(mon: com.pokedaisy.app.companion.data.MonView): List<Int>? = n3dsBag()?.relearnable(mon)
        override val nicknameMax get() = if (n3ds != null) com.pokedaisy.app.n3ds.N3dsParty.NAME_MAX else 10
        override val centerBadge get() = if (n3ds != null) null else if (romIsNds) com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.DS_CENTER) else null
        override val relearnBadge get() = if (romIsNds) com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.DS_RELEARN) else sharedItemUse.relearnBadge
        override fun relearnsHere() = n3ds != null || dsCenter()
        override fun nicknamesHere() = n3ds != null || dsCenter()
        override val nicknameBadge get() = if (romIsNds) com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.DS_NICKNAME) else sharedItemUse.centerBadge
        override fun centerNicknameTo(slot: Int, personality: Long, name: String, speciesName: String, done: (com.pokedaisy.app.companion.data.CenterResult) -> Unit) =
            if (n3ds != null) n3dsJob(com.pokedaisy.app.companion.data.CenterResult.FAILED, done) { it.nickname(slot, personality, name, speciesName) }
            else if (dsCenter()) dsFieldActions.centerNickname(slot, personality, name, speciesName, done) else done(com.pokedaisy.app.companion.data.CenterResult.FAILED)
        override fun forgettable(moveId: Int) = n3ds?.let { !it.isHmMove(moveId) } ?: !dsCenter() || dsFieldActions.forgettable(moveId)
        override fun centerRelearnMove(slot: Int, personality: Long, move: Int, forgetIndex: Int, done: (com.pokedaisy.app.companion.data.CenterResult) -> Unit) =
            if (n3ds != null) n3dsJob(com.pokedaisy.app.companion.data.CenterResult.FAILED, done) { it.relearn(slot, personality, move, forgetIndex) }
            else if (dsCenter()) dsFieldActions.centerRelearn(slot, personality, move, forgetIndex, done) else done(com.pokedaisy.app.companion.data.CenterResult.FAILED)

        override fun heldItems(done: (com.pokedaisy.app.companion.data.PartyTargets) -> Unit) =
            if (n3ds != null) n3dsJob(noTargets, done) { it.heldItems() }
            else if (romIsGameBoy) gbGiveJob(com.pokedaisy.app.companion.data.PartyTargets(com.pokedaisy.app.companion.data.ItemUseResult.FAILED),
                com.pokedaisy.app.companion.data.PartyTargets(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW), done) { f, calls ->
                f.heldItems(calls)
            }
            else if (dsBag()) dsFieldActions.heldItems(done) else sharedItemUse.heldItems(done)

        override fun take(target: com.pokedaisy.app.companion.data.PartyTarget, done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) =
            if (n3ds != null) n3dsJob(failed, done) { it.takeItem(target) }
            else if (romIsGameBoy) gbGiveJob(com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.FAILED),
                com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW), done) { f, calls ->
                f.takeItem(calls, target)
            }
            else if (dsBag()) dsFieldActions.bagOnMon(com.pokedaisy.app.companion.data.DsBag.TAKE, 0, target, 0, done) else sharedItemUse.take(target, done)

        // The summary's moves: SetMonData on the party record, so the game re-encrypts it and its checksum follows.
        // A DS game's: the records in RAM (DsPartyOrder), on every DS core.
        override fun canReorderMoves() = if (n3ds != null) n3dsBag() != null && !telemetry.snapshot.value.inBattle
            else if (romIsNds) dsFieldActions.canReorder() && !telemetry.snapshot.value.inBattle
            else !romIsGameBoy && ::engine.isInitialized && engine.running &&
            !telemetry.snapshot.value.inBattle && fieldItemSupport()?.fns?.let { it.party != null && it.bagActions } == true
        override fun reorderMoves(
            slot: Int, personality: Long, from: Int, to: Int,
            done: (com.pokedaisy.app.companion.data.MoveOrderResult) -> Unit,
        ) = if (n3ds != null) n3dsJob(com.pokedaisy.app.companion.data.MoveOrderResult.FAILED, done) { it.reorderMoves(slot, personality, from, to) }
            else if (romIsNds) dsFieldActions.reorderMoves(slot, personality, from, to, done)
            else sharedItemUse.onGame(com.pokedaisy.app.companion.data.MoveOrderResult.FAILED, done) { s, calls, busy ->
            com.pokedaisy.app.companion.data.reorderMoves(s.fns, slot, personality, from, to, busy, calls)
        }
        /** Crystal / Gold / Silver's party order: the party menu's own SWITCH ([gbPartySwapField]); every other game's [partyActions]'. */
        override fun canReorderParty() = when {
            n3ds != null -> n3dsBag() != null
            romIsNds -> dsFieldActions.canReorder()
            romIsGameBoy -> gbPartySwapField() != null
            else -> partyActions.canReorderParty()
        }

        override fun reorderParty(a: Int, b: Int, done: (com.pokedaisy.app.companion.data.PartySwapResult) -> Unit) {
            if (n3ds != null) {
                val now = telemetry.snapshot.value.party
                val x = now.getOrNull(a)?.personality
                val y = now.getOrNull(b)?.personality
                if (x == null || y == null) return done(com.pokedaisy.app.companion.data.PartySwapResult.FAILED)
                return n3dsJob(com.pokedaisy.app.companion.data.PartySwapResult.FAILED, done) { it.swapParty(a, x, b, y) }
            }
            if (romIsNds) return dsFieldActions.reorderParty(a, b, done)
            if (!romIsGameBoy) return partyActions.reorderParty(a, b, done)
            val field = gbPartySwapField()
            val r = rom
            val party = telemetry.snapshot.value
            if (field == null || r == null || !::engine.isInitialized || !engine.running) return done(com.pokedaisy.app.companion.data.PartySwapResult.FAILED)
            if (party.inBattle) return done(com.pokedaisy.app.companion.data.PartySwapResult.IN_BATTLE)
            if (a == b || a !in party.party.indices || b !in party.party.indices) return done(com.pokedaisy.app.companion.data.PartySwapResult.FAILED)
            val keyA = party.party[a].personality
            val keyB = party.party[b].personality
            // Gen 2's mail moves with its Pokemon in the battery RAM (sPartyMail), like the game's own SWITCH: the save is backed up
            // first. Gen 1's switch never touches the battery RAM, so it needs none.
            val gen2 = field is com.pokedaisy.app.companion.data.GbField.CrystalEngine
            Thread {
                if (gen2 && !gbBoxesBackedUp) {
                    gbBoxesBackedUp = backUpSaveNow(r)
                    if (!gbBoxesBackedUp) return@Thread runOnUiThread { done(com.pokedaisy.app.companion.data.PartySwapResult.FAILED) }
                }
                engine.requestFieldItemJob(false) { calls, busy ->
                    val res = if (busy) com.pokedaisy.app.companion.data.PartySwapResult.NOT_NOW
                    else runCatching { field.swapParty(calls, a, keyA, b, keyB) }
                        .getOrElse { Log.e("pokedaisy", "Game Boy party switch failed", it); com.pokedaisy.app.companion.data.PartySwapResult.FAILED }
                    // A rewind past it would put the party back in RAM but not the mail in SRAM, even after a switch that
                    // ran and then didn't read back right.
                    if (gen2 && !busy) MgbaCore.pkRewindDrop()
                    Log.i("pokedaisy", "Game Boy party switch: $res")
                    runOnUiThread { done(res) }
                }
            }.start()
        }

        override fun canSwapBox() = gbBoxField() != null || !romIsGameBoy && partyActions.canSwapBox()

        override fun boxMovesCurrentOnly() = romIsGameBoy

        override fun canChangeBox() = gbBoxField() != null

        override fun changeBox(box: Int, done: (com.pokedaisy.app.companion.data.BoxChangeResult) -> Unit) {
            val field = gbBoxField()
            val r = rom
            if (field == null || r == null || !::engine.isInitialized || !engine.running) return done(com.pokedaisy.app.companion.data.BoxChangeResult.FAILED)
            if (telemetry.snapshot.value.inBattle) return done(com.pokedaisy.app.companion.data.BoxChangeResult.IN_BATTLE)
            // The game saves itself here: the save file is backed up first (whatever SAVE BACKUPS says), or nothing happens.
            Thread {
                if (!backUpSaveNow(r)) return@Thread runOnUiThread { done(com.pokedaisy.app.companion.data.BoxChangeResult.NO_BACKUP) }
                engine.requestFieldItemJob(false) { calls, busy ->
                    val res = if (busy) com.pokedaisy.app.companion.data.BoxChangeResult.NOT_NOW
                    else runCatching { field.pcChangeBox(calls, box) }
                        .getOrElse { Log.e("pokedaisy", "Game Boy box change failed", it); com.pokedaisy.app.companion.data.BoxChangeResult.FAILED }
                    // A rewind past it would put the old wCurBox back over the new box in SRAM (the next save loses a box).
                    if (!busy) MgbaCore.pkRewindDrop()
                    Log.i("pokedaisy", "Game Boy box change to $box: $res")
                    runOnUiThread { done(res) }
                }
            }.start()
        }

        override fun canMoveBetweenBoxes() = gbBoxMoveField() != null

        override fun moveBetweenBoxes(from: Int, slot: Int, personality: Long, to: Int, done: (com.pokedaisy.app.companion.data.BoxMoveResult) -> Unit) {
            val field = gbBoxMoveField()
            val r = rom
            if (field == null || r == null || !::engine.isInitialized || !engine.running) return done(com.pokedaisy.app.companion.data.BoxMoveResult.FAILED)
            if (telemetry.snapshot.value.inBattle) return done(com.pokedaisy.app.companion.data.BoxMoveResult.IN_BATTLE)
            // The boxes are written in the battery RAM at once: the save file is backed up first, or nothing happens.
            Thread {
                if (!backUpSaveNow(r)) return@Thread runOnUiThread { done(com.pokedaisy.app.companion.data.BoxMoveResult.NO_BACKUP) }
                engine.requestFieldItemJob(false) { calls, busy ->
                    val res = if (busy) com.pokedaisy.app.companion.data.BoxMoveResult.NOT_NOW
                    else runCatching { field.pcMoveBetweenBoxes(calls, from, slot, personality, to) }
                        .getOrElse { Log.e("pokedaisy", "Game Boy box move failed", it); com.pokedaisy.app.companion.data.BoxMoveResult.FAILED }
                    // A rewind past it would put wCurBox / sBox back in RAM but not the boxes in their places.
                    if (!busy) MgbaCore.pkRewindDrop()
                    Log.i("pokedaisy", "Game Boy box move $from:$slot -> $to: $res")
                    runOnUiThread { done(res) }
                }
            }.start()
        }

        override fun canSortBoxes() = !romIsGameBoy && partyActions.canSwapBox()

        override fun sortBoxes(done: (com.pokedaisy.app.companion.data.BoxSortResult) -> Unit) {
            val inBattle = telemetry.snapshot.value.inBattle
            // Sorted by Pokédex number: the ROM's species -> dex table, read here (off the emu thread) before the sort needs it.
            val dex = com.pokedaisy.app.companion.data.activeNativeConfig?.pokedex
            Thread {
                val dexOf: (Int) -> Int = dex?.let { t -> { s: Int -> com.pokedaisy.app.companion.data.PokedexSource.nationalOf(t, s) } } ?: { 0 }
                dexOf(1)
                sharedItemUse.onGame(com.pokedaisy.app.companion.data.BoxSortResult.FAILED, { r ->
                    done(if (inBattle && r == com.pokedaisy.app.companion.data.BoxSortResult.NOT_NOW) com.pokedaisy.app.companion.data.BoxSortResult.IN_BATTLE else r)
                }) { s, calls, busy ->
                    val fns = com.pokedaisy.app.companion.data.boxSwapFor(s.fns, com.pokedaisy.app.companion.data.activeNativeConfig)
                        ?: return@onGame com.pokedaisy.app.companion.data.BoxSortResult.FAILED
                    com.pokedaisy.app.companion.data.sortBoxes(s.fns, fns, busy, calls, dexOf)
                }
            }.start()
        }

        override fun swapBox(
            box: Int, slot: Int, boxPersonality: Long, partySlot: Int, partyPersonality: Long,
            done: (com.pokedaisy.app.companion.data.BoxSwapResult) -> Unit,
        ) = if (romIsGameBoy) onGbBoxes(done) { b, g -> b.swap(g, slot, boxPersonality, partySlot, partyPersonality) }
        else partyActions.swapBox(box, slot, boxPersonality, partySlot, partyPersonality, done)

        override fun depositToBox(
            partySlot: Int, partyPersonality: Long, box: Int,
            done: (com.pokedaisy.app.companion.data.BoxSwapResult) -> Unit,
        ) = if (romIsGameBoy) onGbBoxes(done) { b, g -> b.deposit(g, partySlot, partyPersonality) }
        else partyActions.depositToBox(partySlot, partyPersonality, box, done)

        override fun withdrawFromBox(
            box: Int, slot: Int, boxPersonality: Long,
            done: (com.pokedaisy.app.companion.data.BoxSwapResult) -> Unit,
        ) = if (romIsGameBoy) onGbBoxes(done) { b, g -> b.withdraw(g, slot, boxPersonality) }
        else partyActions.withdrawFromBox(box, slot, boxPersonality, done)

        /** The Game Boy games' POKéMON CENTER (com.pokedaisy.app.companion.data.GbCenter) on their bag USE's checked cart
         * ([gbItemField]): HEAL THE PARTY and FORGET A MOVE as writes to the party's records; no RELEARN or NICKNAME. */
        private fun gbCenter() = if (romIsGameBoy) gbItemField()?.bagUse?.center else null

        override fun center() = when {
            n3ds != null -> if (n3dsBag() != null) com.pokedaisy.app.companion.CenterSupport(heal = true, nickname = true, forget = true, relearn = true) else null
            dsCenter() -> com.pokedaisy.app.companion.CenterSupport(heal = true, nickname = true, forget = true, relearn = true)
            romIsGameBoy -> gbCenter()?.let { com.pokedaisy.app.companion.CenterSupport(heal = true, nickname = false, forget = true, relearn = false) }
            else -> quickHatchUse.center()
        }

        override val centerButtonBadge get() =
            if (n3ds != null) com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.N3DS_CENTER)
            else if (dsCenter()) com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.DS_CENTER)
            else if (gbCenter() != null) com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GB_CENTER) else null

        override fun centerHeal(done: (com.pokedaisy.app.companion.data.CenterResult) -> Unit) {
            if (n3ds != null) return n3dsJob(com.pokedaisy.app.companion.data.CenterResult.FAILED, done) { it.heal() }
            if (dsCenter()) return dsFieldActions.centerHeal(done)
            if (!romIsGameBoy) return quickHatchUse.centerHeal(done)
            gbItemJob(com.pokedaisy.app.companion.data.CenterResult.NOT_NOW, done) { f, calls -> f.centerHeal(calls) }
        }

        override fun centerForget(slot: Int, personality: Long, moveIndex: Int, move: Int, done: (com.pokedaisy.app.companion.data.CenterResult) -> Unit) {
            if (n3ds != null) return n3dsJob(com.pokedaisy.app.companion.data.CenterResult.FAILED, done) { it.forget(slot, personality, moveIndex, move) }
            if (dsCenter()) return dsFieldActions.centerForget(slot, personality, moveIndex, move, done)
            if (!romIsGameBoy) return quickHatchUse.centerForget(slot, personality, moveIndex, move, done)
            gbItemJob(com.pokedaisy.app.companion.data.CenterResult.NOT_NOW, done) { f, calls ->
                f.centerForget(calls, slot, personality, moveIndex, move, com.pokedaisy.app.companion.data.HmFree.active)
            }
        }

        /** The DS games' TRADE EVOLUTIONS ([com.pokedaisy.app.companion.data.DsTradeEvo]): delegated to shared [dsFieldActions]. */
        private fun dsTradeEvo() = dsTradeEvoKnown() && dsCalls()

        /** The Game Boy games' TRADE EVOLUTIONS: delegated to the shared [gameBoyFields]. */
        private fun gbTradeEvo() = gbTradeField() != null

        override fun canTradeEvolve() = when {
            dsTradeEvo() -> dsFieldActions.tradeEvoActive()
            gbTradeEvo() -> Prefs(this@PokeDaisyActivity).tradeEvolutions
            else -> tradeEvolutions.canTradeEvolve()
        }

        override fun tradeEvolveTargets(done: (Map<Long, Int>) -> Unit) = when {
            dsTradeEvo() -> dsFieldActions.tradeEvolveTargets(done)
            gbTradeEvo() -> if (Prefs(this@PokeDaisyActivity).tradeEvolutions) gameBoyFields()?.tradeTargets(done) ?: done(emptyMap())
                else done(emptyMap())
            else -> tradeEvolutions.tradeEvolveTargets(done)
        }

        override fun tradeEvolve(slot: Int, personality: Long, done: (com.pokedaisy.app.companion.data.TradeEvoResult) -> Unit) = when {
            dsTradeEvo() -> dsFieldActions.tradeEvolve(slot, personality, done)
            gbTradeEvo() -> if (Prefs(this@PokeDaisyActivity).tradeEvolutions) gameBoyFields()?.tradeEvolve(slot, personality, done)
                ?: done(com.pokedaisy.app.companion.data.TradeEvoResult.FAILED)
                else done(com.pokedaisy.app.companion.data.TradeEvoResult.FAILED)
            else -> tradeEvolutions.tradeEvolve(slot, personality, done)
        }

        /** A Game Boy PC move ([move], Gen1BoxSwap.kt / Gen2BoxSwap.kt) on the emu thread, where the bag's PC could open now.
         * Crystal's boxes are cart SRAM: a move reaches the save file within frames, the party only at the next in-game save;
         * Gen 1's current box is RAM, saved with the party. The save file is backed up before this session's first move, or
         * nothing moves. */
        private fun onGbBoxes(
            done: (com.pokedaisy.app.companion.data.BoxSwapResult) -> Unit,
            move: (com.pokedaisy.app.companion.data.GbBoxMoves, com.pokedaisy.app.companion.data.GameCalls) ->
                com.pokedaisy.app.companion.data.BoxSwapResult,
        ) {
            val field = gbBoxField()
            val r = rom
            val inBattle = telemetry.snapshot.value.inBattle
            if (field == null || r == null || !::engine.isInitialized || !engine.running) return done(com.pokedaisy.app.companion.data.BoxSwapResult.FAILED)
            if (inBattle) return done(com.pokedaisy.app.companion.data.BoxSwapResult.IN_BATTLE)
            Thread {
                if (!gbBoxesBackedUp) {
                    gbBoxesBackedUp = backUpSaveNow(r)
                    if (!gbBoxesBackedUp) return@Thread runOnUiThread { done(com.pokedaisy.app.companion.data.BoxSwapResult.FAILED) }
                }
                engine.requestFieldItemJob(false) { calls, busy ->
                    val res = if (busy) com.pokedaisy.app.companion.data.BoxSwapResult.NOT_NOW
                    else runCatching { field.pcMove(calls) { b -> move(b, calls) } }
                        .getOrElse { Log.e("pokedaisy", "Game Boy box move failed", it); com.pokedaisy.app.companion.data.BoxSwapResult.FAILED }
                    // A rewind past the move would undo it in RAM but not in SRAM: a Pokemon doubled or lost.
                    if (!busy) MgbaCore.pkRewindDrop()
                    Log.i("pokedaisy", "Game Boy box move: $res")
                    runOnUiThread { done(res) }
                }
            }.start()
        }

        override fun canSaveGame() = gameSave()?.available() == true

        override fun saveGame(done: (com.pokedaisy.app.companion.data.GameSaveResult) -> Unit) =
            gameSave()?.save(done) ?: done(com.pokedaisy.app.companion.data.GameSaveResult.FAILED)

        override fun canPc() = dsCalls() || sharedPc.available()

        override fun canPcItems() = romIsGameBoy && gbPcItemsField() != null

        override fun withdrawPcItem(itemId: Int, quantity: Int, stack: Int, done: (com.pokedaisy.app.companion.data.PcItemResult) -> Unit) =
            onGbPcItems(done) { p, g -> p.withdraw(g, itemId, quantity, stack) }

        override fun depositsPcItem(pocket: Int) = romIsGameBoy && gbPcItemsField()?.pcItems?.deposits(pocket) == true

        override fun depositPcItem(itemId: Int, quantity: Int, pocket: Int, stack: Int, done: (com.pokedaisy.app.companion.data.PcItemResult) -> Unit) =
            onGbPcItems(done) { p, g -> p.deposit(g, itemId, quantity, pocket, stack) }

        override fun openPc(done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) {
            if (!dsCalls()) return sharedPc.open(done)
            dsAction(MgbaCore.NDS_ACTION_PC, intArrayOf(0, 0, 0, 0)) { result ->
                if (result.result == com.pokedaisy.app.companion.data.ItemUseResult.USED) {
                    closeCompanionWindow()
                    com.pokedaisy.app.companion.FeatureTips.used(TipId.PC)
                }
                done(result)
            }
        }

        /** A DS game whose PC pk_nds_call knows (Platinum, HeartGold / SoulSilver, Black). */
        private fun dsCalls() = dsJobs && !com.pokedaisy.app.companion.data.BoundlessBlack2.callsOff && telemetry.snapshot.value.game.let {
            com.pokedaisy.app.companion.data.gen4ConfigFor(it) != null || com.pokedaisy.app.companion.data.gen5ConfigFor(it) != null
        }
    }

    /** Posts DS [action] (MgbaCore.NDS_ACTION_*) on the emu thread, then waits a few frames for the game to run it:
     * USED once it has (or what [ran] makes of its results), NOT_NOW when the field isn't free (a text box, a menu, a
     * battle) or it never ran. */
    private fun dsAction(
        action: Int, args: IntArray,
        /** Run on the emu thread just before the job is posted (Gen 5's item effect). */
        before: (() -> Unit)? = null,
        ran: ((IntArray?) -> com.pokedaisy.app.companion.data.ItemUseResult)? = null,
        done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit,
    ) {
        if (!::engine.isInitialized || !engine.running) return done(com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.FAILED))
        val inBattle = telemetry.snapshot.value.inBattle
        fun finish(r: com.pokedaisy.app.companion.data.ItemUseResult) {
            val out = com.pokedaisy.app.companion.data.ItemUseOutcome(r)
            Log.i("pokedaisy", "DS action $action: $out")
            runOnUiThread {
                done(if (inBattle && out.result == com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW) out.copy(result = com.pokedaisy.app.companion.data.ItemUseResult.IN_BATTLE) else out)
            }
        }
        fun poll(seq: Int, left: Int) {
            engine.requestFieldItemJob(inBattle) { _, _ ->
                when (MgbaCore.pkNdsActionStatus(seq)) {
                    1 -> finish(ran?.invoke(MgbaCore.pkNdsActionResults(seq)) ?: com.pokedaisy.app.companion.data.ItemUseResult.USED)
                    0 -> if (left > 0) poll(seq, left - 1) else finish(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW)
                    else -> finish(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW)
                }
            }
        }
        engine.requestFieldItemJob(inBattle) { _, _ ->
            before?.invoke()
            val seq = MgbaCore.pkNdsAction(action, args[0], args[1], args[2], args[3])
            if (seq == 0) finish(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW) else poll(seq, 30)
        }
    }

    /** What the QUICK MENU's tiles do here ([quickMenu]). */
    private val quickActions: com.pokedaisy.app.companion.ui.GameQuickActions by lazy {
        com.pokedaisy.app.companion.ui.GameQuickActions(
            quickMenu, Prefs(this), companionSettings, { telemetry.snapshot.value }, { itemUse }, { flyAction },
            ::handleHotkey, { showHud(it) }, active = { ::engine.isInitialized && !isDestroyed },
            // HEAL: the party's bars filling up (HealedAnimation), not a notice.
            healed = { before -> healShow.value = com.pokedaisy.app.companion.ui.HealShow(before) },
            registeredItems = ::registeredItems, flash = { fieldFlash }, leave = ::closeCompanionWindow,
            extra = object : com.pokedaisy.app.companion.ui.QuickActions {
                override fun offered(action: com.pokedaisy.app.companion.QuickAction) = when (action) {
                    com.pokedaisy.app.companion.QuickAction.FLIGHT -> flightSupport() != null
                    com.pokedaisy.app.companion.QuickAction.REPEL -> dsRepelKnown() ||
                        fieldItemSupport()?.let { s -> s.fns.repelItems.any { s.canUse(it) } } == true
                    com.pokedaisy.app.companion.QuickAction.BIKE, com.pokedaisy.app.companion.QuickAction.ROD ->
                        romIsNds && dsKeyItemsWork() || gbKeyItemsWork(action)
                    com.pokedaisy.app.companion.QuickAction.TURBO -> true
                    // A DS / 3DS game whose touch screen floats in on this layout (the TOUCH SCREEN hotkey's rule).
                    com.pokedaisy.app.companion.QuickAction.TOUCH_SCREEN -> dsFloats.value || n3dsFloats
                    // One screen held sideways: the companion's window or side panel (upright, it's always open).
                    com.pokedaisy.app.companion.QuickAction.COMPANION -> hudSingleScreen.value && !hudUpright.value
                    // The game's own soft reset: A + B + START + SELECT on the GBA and Game Boy, L + R + START + SELECT on
                    // the DS (EmulatorEngine.softReset); a 3DS game's runs on another core.
                    com.pokedaisy.app.companion.QuickAction.SOFT_RESET -> !romIs3ds
                    com.pokedaisy.app.companion.QuickAction.READ_ALOUD, com.pokedaisy.app.companion.QuickAction.SAY_AGAIN ->
                        action.shown && readAloudWorks && readAloud.button
                    else -> false
                }

                override fun run(action: com.pokedaisy.app.companion.QuickAction) = runPlatformQuickAction(action)

                override fun readClock(done: (com.pokedaisy.app.companion.data.Gen2Clock.Reading?) -> Unit) {
                    if (!::engine.isInitialized || !engine.running) return done(null)
                    engine.postToEmu { val r = engine.readGen2Clock(); runOnUiThread { done(r) } }
                }

                override fun riding() = ::engine.isInitialized && engine.riding

                override fun flying() = ::engine.isInitialized && engine.flightState != MgbaCore.FLIGHT_IDLE


                override fun turbo() = input.turboLatch != 0

                override fun readingAloud() = readAloud.on
        })
    }

    private fun runQuickAction(action: com.pokedaisy.app.companion.QuickAction) = quickActions.run(action)

    /** The Game Boy game's BICYCLE / rods through its bag USE ([gbItemField]): the QUICK MENU's BIKE / ROD there. */
    private fun gbKeyItemsWork(action: com.pokedaisy.app.companion.QuickAction): Boolean {
        if (!romIsGameBoy) return false
        val use = gbItemField()?.bagUse ?: return false
        val ids = if (action == com.pokedaisy.app.companion.QuickAction.BIKE)
            com.pokedaisy.app.companion.data.KeyItems.BIKES else com.pokedaisy.app.companion.data.KeyItems.RODS
        return ids.any(use::usable)
    }

    private fun runPlatformQuickAction(action: com.pokedaisy.app.companion.QuickAction) {
        if (!::engine.isInitialized) return
        when (action) {
            com.pokedaisy.app.companion.QuickAction.BIKE, com.pokedaisy.app.companion.QuickAction.ROD -> {
                val items = if (action == com.pokedaisy.app.companion.QuickAction.BIKE)
                    com.pokedaisy.app.companion.data.KeyItems.BIKES else com.pokedaisy.app.companion.data.KeyItems.RODS
                val id = com.pokedaisy.app.companion.data.KeyItems.firstIn(telemetry.snapshot.value.items, items) ?: return
                // A Game Boy game: the bag's USE, the game's own bike / fishing (its text, the bite) as from the bag.
                if (romIsGameBoy) itemUse.use(id) { out ->
                    if (out.result != com.pokedaisy.app.companion.data.ItemUseResult.USED &&
                        out.result != com.pokedaisy.app.companion.data.ItemUseResult.IN_GAME) showHud(com.pokedaisy.app.companion.ui.itemUseMessage(out))
                }
                else useKeyItem(id)
            }
            com.pokedaisy.app.companion.QuickAction.FLIGHT -> toggleFlight()
            com.pokedaisy.app.companion.QuickAction.TURBO -> {
                input.turboLatch = if (input.turboLatch != 0) 0 else com.pokedaisy.app.companion.data.CoreKey.A
                showHud(com.pokedaisy.app.companion.i18n.tr("TURBO A") + ": " +
                    com.pokedaisy.app.companion.i18n.tr(if (input.turboLatch != 0) "ON" else "OFF"))
            }
            com.pokedaisy.app.companion.QuickAction.TOUCH_SCREEN -> toggleDsTouch()
            com.pokedaisy.app.companion.QuickAction.READ_ALOUD -> toggleReadAloud()
            com.pokedaisy.app.companion.QuickAction.SAY_AGAIN -> sayAgain()
            com.pokedaisy.app.companion.QuickAction.COMPANION -> if (::sidePanel.isInitialized) sidePanel.openPanel()
            else -> Unit
        }
    }

    /** The hotkey's and the tile's; the button on the text box shows its state itself. */
    private fun toggleReadAloud() {
        if (!readAloudWorks) { showHud(com.pokedaisy.app.companion.i18n.tr("READ ALOUD") + ": " + com.pokedaisy.app.companion.i18n.tr("Unavailable in this game")); return }
        readAloud.toggle()
        showHud(com.pokedaisy.app.companion.i18n.tr("READ ALOUD") + ": " + com.pokedaisy.app.companion.i18n.tr(if (readAloud.on) "ON" else "OFF"))
    }

    private fun sayAgain() {
        if (!readAloudWorks) showHud(com.pokedaisy.app.companion.i18n.tr("READ ALOUD") + ": " + com.pokedaisy.app.companion.i18n.tr("Unavailable in this game"))
        else if (!readAloud.again()) showHud(com.pokedaisy.app.companion.i18n.tr("Nobody has said anything yet"))
    }

    /** One shared loaded-game owner; Android supplies only native transport and UI effects. */
    private fun gameFlight(): com.pokedaisy.app.companion.GameFlight? {
        if (!::engine.isInitialized || !engine.running) return null
        val current = engine
        return current.playback.bindFlight {
            com.pokedaisy.app.companion.GameFlight(
                current.gameSession, current.flightCore, Prefs(this),
                readSupport = { if (engine === current && current.running && !romIsGameBoy && !romIsNds) fieldItemSupport() else null },
                kind = { telemetry.snapshot.value.game }, retail = telemetry::retailRom,
                inBattle = { telemetry.snapshot.value.inBattle },
                standing = { current.onField.value && !current.fieldLocked }, riding = { current.riding },
                bike = { com.pokedaisy.app.companion.data.KeyItems.firstIn(telemetry.snapshot.value.items,
                    com.pokedaisy.app.companion.data.KeyItems.BIKES) }, useItem = ::useKeyItem,
                keeper = com.pokedaisy.app.companion.data.FlightArea.Keeper(filesDir.toOkioPath(), romKey),
                deliver = { runOnUiThread(it) },
                tookOff = { scenic ->
                    if (Prefs(this).flightArea != com.pokedaisy.app.companion.FlightAreaMode.SEEN) RetroAchievements.setFlightAnywhere(true)
                    if (!scenic) {
                        com.pokedaisy.app.companion.FeatureTips.used(TipId.FLY)
                        closeCompanionWindow()
                        hudCloseTick.intValue++
                    }
                }, turned = { showHud(com.pokedaisy.app.companion.i18n.tr("You haven't been there yet.")) },
                askStyle = { com.pokedaisy.app.companion.ui.FlyStyleAsk.showing = true },
            )
        }
    }

    private fun flightSupport() = gameFlight()?.support()
    private fun syncFlight() { gameFlight()?.sync() }
    private fun flightVehicle() = com.pokedaisy.app.companion.data.FlightVehicle.of(Prefs(this).flightVehicleId)
    private fun answerFlyStyle(style: com.pokedaisy.app.companion.FlyStyle?) { gameFlight()?.answerStyle(style) }

    fun toggleFlight() {
        gameFlight()?.toggle { result, notOnFoot ->
            if (notOnFoot) showHud(com.pokedaisy.app.companion.i18n.tr("You can only take off from land."))
            else if (result != null && result != com.pokedaisy.app.companion.data.FlyResult.OK)
                showHud(com.pokedaisy.app.companion.ui.flyMessage(result))
        }
    }

    /** This game session's save file backed up before its first SAVE GAME (reset on [loadRom]): saving often doesn't push the
     * older backups out. */
    @Volatile private var gameSaveBackedUp = false

    /** SAVE GAME ([com.pokedaisy.app.companion.GameSaveAction]): the original GBA and Game Boy games. */
    private fun gameSave(): com.pokedaisy.app.companion.GameSaveAction? {
        if (romIsNds || romIs3ds || romBlocked != null || !::engine.isInitialized || !engine.running) return null
        if (romIsGameBoy) gameBoyFields()
        return engine.playback.bindGameSave(::fieldItemSupport, { romCode }, com.pokedaisy.app.companion.data.InProcessReader::readCoreMemory,
            { off, len -> MgbaCore.pkRomRead(off, len) }, object : com.pokedaisy.app.companion.GameSaveAction.Host {
                override fun backUp(done: (ByteArray?) -> Unit) {
                    val r = rom ?: return done(null)
                    Thread {
                        if (!gameSaveBackedUp) gameSaveBackedUp = backUpSaveNow(r)
                        done(if (!gameSaveBackedUp) null
                            else runCatching { SavesLocation.saveFor(this@PokeDaisyActivity, Prefs(this@PokeDaisyActivity), r).readBytes() }.getOrNull())
                    }.start()
                }
                override fun press(keys: Int) = input.setPress(keys)
                override fun handedOver() = closeCompanionWindow()
                override fun deliver(result: () -> Unit) = runOnUiThread(result)
            })
    }

    /** Registered-item transactions and restoration are shared with iOS. */
    private fun registeredItems() = if (!::engine.isInitialized) null else engine.playback.bindRegisteredItems(
        ::fieldItemSupport, input::setPress,
    ) { runOnUiThread { showHud(com.pokedaisy.app.companion.ui.itemUseMessage(
        com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW))) } }

    /** The DS battle the POKéMON switch reads: HeartGold / SoulSilver, Platinum and their ports (their party screens played
     * headless: Platinum's on 2026-12-15, a wild battle with three, a SHIFT each way; not Origin HeartGold, whose battles are
     * its own engine). */
    private fun dsSwitchBattle(): com.pokedaisy.app.companion.data.Gen4Battle? {
        val game = telemetry.snapshot.value.game
        if (!game.isHgss && game != com.pokedaisy.app.companion.data.GameKind.PLATINUM) return null
        // Renegade Platinum, the Redux builds and Following Platinum's Fairy build run battle overlays of their own: not tried.
        if (game == com.pokedaisy.app.companion.data.GameKind.PLATINUM && com.pokedaisy.app.companion.data.renegadePlatinum) return null
        return com.pokedaisy.app.companion.data.gen4ConfigFor(game)?.takeIf { it.gen5Battle == null }?.battle
            ?.takeIf { it.offBattleInput != 0 && !com.pokedaisy.app.companion.data.originHeartGold }
    }

    /**
     * LAST BALL on a DS game: the battle bag's own buttons tapped ([NdsBattleTaps.throwBall]) where its layout has them and the
     * bag's cursor is read (Platinum, not Renegade's or the other hacks' battles: [dsSwitchBattle]), the battle waiting at its
     * commands, and only for a ball the taps can reach ([com.pokedaisy.app.companion.data.dsBallThrow]).
     */
    private val dsBallThrower = object : com.pokedaisy.app.companion.GameLastBall.Thrower {
        private fun plan(item: com.pokedaisy.app.companion.data.ItemView): com.pokedaisy.app.companion.data.DsBallThrow? {
            if (!::engine.isInitialized || engine.dsBagTapsMapped.not()) return null
            val r = com.pokedaisy.app.companion.data.InProcessReader
            val cursor = runCatching {
                dsSwitchBattle()?.let { com.pokedaisy.app.companion.data.gen4BallCursor(r, it) }
                    ?: dsSwitchBattle5()?.let { com.pokedaisy.app.companion.data.gen5BallCursor(r, it) }
            }.getOrNull() ?: return null
            val balls = com.pokedaisy.app.companion.data.BattleBall.balls(telemetry.snapshot.value.items)
            return com.pokedaisy.app.companion.data.dsBallThrow(balls, item.itemId, cursor)
        }
        override fun ready(item: com.pokedaisy.app.companion.data.ItemView) = plan(item) != null
        override fun throwIt(item: com.pokedaisy.app.companion.data.ItemView) {
            val how = plan(item) ?: return
            engine.battleDsThrowBall(how)
        }
    }

    /** Black 2 / White 2's (and the hacks on them: the Redux builds, Boundless Black 2) and Black / White's: their party
     * screens played headless on Black 2, Boundless and Black (2026-12-15: a wild battle with six, a SHIFT; NdsBattleTaps.GEN5).
     * Not Blaze Black / Volt White, whose battle isn't tried. Platinum Reforged's battles are the same engine (a SHIFT
     * played headless, 2026-12-22). */
    private fun dsSwitchBattle5(): com.pokedaisy.app.companion.data.Gen5Battle? {
        val game = telemetry.snapshot.value.game
        com.pokedaisy.app.companion.data.gen4ConfigFor(game)?.gen5Battle?.let { return it }
        if (!game.isGen5 || (!game.isBw2 && com.pokedaisy.app.companion.data.blazeBlack)) return null
        return com.pokedaisy.app.companion.data.gen5ConfigFor(game)?.battle?.takeIf { it.offView != 0 }
    }

    /** A double's party screen has two sides: gen4SwitchSlot picks there only where it's read (HeartGold's, [dsDoublePlayed]),
     * gen5SwitchSlot nowhere, and elsewhere the game's own screen is the one to use (offered, the companion's list did nothing
     * and hid it after a faint). */
    private fun dsSwitchWorks(): Boolean = DsBottomBattle.companionSwitches(
        mapped = romIsNds && ::engine.isInitialized && engine.dsSwitchMapped && (dsSwitchBattle() != null || dsSwitchBattle5() != null),
        doubleBattle = telemetry.snapshot.value.isDoubleBattle,
        doublePlayed = dsDoublePlayed(),
    )

    /** A double battle whose party screen the companion stands in for ([com.pokedaisy.app.companion.data.gen4DoublePlayed]). */
    private fun dsDoublePlayed(): Boolean = romIsNds && telemetry.snapshot.value.isDoubleBattle && runCatching {
        dsSwitchBattle()?.let { com.pokedaisy.app.companion.data.gen4DoublePlayed(com.pokedaisy.app.companion.data.InProcessReader, it) }
    }.getOrNull() == true

    /** INSTANT TEXT and REUSABLE TMS on a DS game: the Gen 4 carts (DsInstantText / DsReusableTms: code of ours, written
     * through the core's pk_nds_code_write, on every DS core). */
    private fun dsReusableTmsWorks(host: EmulatorEngine? = if (::engine.isInitialized) engine else null): Boolean =
        romIsNds && romBlocked == null && host != null && host.ndsGameCode.take(3) in DS_TEXT_CODES

    /** INSTANT TEXT on a DS game: the Gen 4 carts above, and Black / White / Black 2 / White 2 US / Europe off a hack's
     * header ([dsGen5Text], set by [syncDsExpShare]); every DS core. */
    private fun dsInstantTextWorks(host: EmulatorEngine? = if (::engine.isInitialized) engine else null): Boolean =
        dsReusableTmsWorks(host) && !com.pokedaisy.app.companion.data.DsInstantText.ownPrinter || romIsNds && romBlocked == null && host != null && dsGen5Text


    private fun dsKeyItemsWork(): Boolean = romBlocked == null &&
        !com.pokedaisy.app.companion.data.originHeartGold && !com.pokedaisy.app.companion.data.renegadePlatinum &&
        !com.pokedaisy.app.companion.data.diamondPearl && (
            com.pokedaisy.app.companion.data.gen4ConfigFor(telemetry.snapshot.value.game) != null ||
                gen5KeyItemsConfig() != null)

    /** Black / White and their sequels (every language): Y's list is mapped there; not the hacks on Black 2 (untried). */
    private fun gen5KeyItemsConfig(): com.pokedaisy.app.companion.data.Gen5Config? =
        if (com.pokedaisy.app.companion.data.black2Redux || com.pokedaisy.app.companion.data.boundlessBlack2) null
        else com.pokedaisy.app.companion.data.gen5ConfigFor(telemetry.snapshot.value.game)?.takeIf { it.registerOff != null }

    /** A DS game's BIKE / ROD: the item written into the Bag's register (HG / SS: the first slot, the second cleared so Y uses it
     * at once), Y held 2 frames, the player's own registration put back after. The field free by its own read, as the Repel's. */
    private fun useDsKeyItem(itemId: Int) {
        if (!::engine.isInitialized || !engine.running) return
        gen5KeyItemsConfig()?.let { useGen5KeyItem(it, itemId); return }
        val cfg = com.pokedaisy.app.companion.data.gen4ConfigFor(telemetry.snapshot.value.game) ?: return
        fun le32(v: Long) = ByteArray(4) { (v shr (8 * it)).toByte() }
        fun u32(b: ByteArray) = (0 until 4).fold(0L) { a, i -> a or ((b[i].toLong() and 0xFF) shl (8 * i)) }
        engine.requestFieldItemJob(false) { calls, _ ->
            val ok = runCatching {
                val f = engine.fieldState
                if (f and MgbaCore.FIELD_SCREEN == 0 || f and (MgbaCore.FIELD_LOCKED or MgbaCore.FIELD_MENU or MgbaCore.FIELD_BATTLE) != 0) return@runCatching false
                val addr = com.pokedaisy.app.companion.data.gen4RegisterAddr(cfg, calls::read) ?: return@runCatching false
                val old = u32(calls.read(addr, 4))
                // Item ids (Platinum's one u32, or HG / SS's two u16): anything else isn't the register after all.
                if ((old and 0xFFFF) > 0x3FF || (old ushr 16) > 0x3FF || !calls.write(addr, le32(itemId.toLong()))) return@runCatching false
                input.setPress(CoreKey.Y)
                engine.requestFieldItemJob(false, delayFrames = 2) { _, _ -> input.setPress(0) }
                engine.requestFieldItemJob(false, delayFrames = 30) { c, _ -> if (u32(c.read(addr, 4)) == itemId.toLong()) c.write(addr, le32(old)) }
                true
            }.getOrDefault(false)
            if (!ok) runOnUiThread { showHud(com.pokedaisy.app.companion.ui.itemUseMessage(com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW))) }
        }
    }

    /** Black / White's BIKE / ROD: Y's list made the one item ([GEN5_REGISTER_INDEX]'s place, then the list's end, so Y uses it at
     * once rather than open its menu), Y held 2 frames, the list's first two bytes put back after. */
    private fun useGen5KeyItem(cfg: com.pokedaisy.app.companion.data.Gen5Config, itemId: Int) {
        val index = com.pokedaisy.app.companion.data.GEN5_REGISTER_INDEX[itemId] ?: return
        val mine = byteArrayOf(index.toByte(), cfg.registerNone.toByte())
        engine.requestFieldItemJob(false) { calls, _ ->
            val ok = runCatching {
                val f = engine.fieldState
                if (f and MgbaCore.FIELD_SCREEN == 0 || f and (MgbaCore.FIELD_LOCKED or MgbaCore.FIELD_MENU or MgbaCore.FIELD_BATTLE) != 0) return@runCatching false
                val addr = com.pokedaisy.app.companion.data.gen5RegisterAddr(cfg, calls::read) ?: return@runCatching false
                val old = calls.read(addr, 2)
                // Places in the list (or its end): anything else isn't the list after all.
                if (old.size < 2 || old.any { (it.toInt() and 0xFF) >= 0x40 && (it.toInt() and 0xFF) != cfg.registerNone } ||
                    !calls.write(addr, mine)) return@runCatching false
                input.setPress(CoreKey.Y)
                engine.requestFieldItemJob(false, delayFrames = 2) { _, _ -> input.setPress(0) }
                engine.requestFieldItemJob(false, delayFrames = 30) { c, _ -> if (c.read(addr, 2).contentEquals(mine)) c.write(addr, old) }
                true
            }.getOrDefault(false)
            if (!ok) runOnUiThread { showHud(com.pokedaisy.app.companion.ui.itemUseMessage(com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW))) }
        }
    }

    private fun useKeyItem(itemId: Int) {
        if (romIsNds) {
            if (dsKeyItemsWork()) useDsKeyItem(itemId)
        } else if (::engine.isInitialized && engine.running) registeredItems()?.use(itemId)
    }

    private val sharedFly = com.pokedaisy.app.companion.GameFlyAction(
        gameBoy = ::gameBoyFields, classic = sharedClassicFly,
        gbaAvailable = { ::engine.isInitialized && engine.running && fieldItemSupport()?.canFly == true },
        flight = ::gameFlight,
        beforeGbaFly = { closeCompanionWindow(); hudCloseTick.intValue++ },
        flyUsed = { com.pokedaisy.app.companion.FeatureTips.used(TipId.FLY) },
    )

    private val flyAction = object : com.pokedaisy.app.companion.FlyAction by sharedFly {
        override fun canFly() = dsFly() || gen5Fly() || sharedFly.canFly()

        override fun canFreeFlight() = flightSupport() != null

        override fun flying() = ::engine.isInitialized && engine.flightState != MgbaCore.FLIGHT_IDLE

        override fun toggleFlight(done: (com.pokedaisy.app.companion.data.FlyResult?) -> Unit) {
            this@PokeDaisyActivity.toggleFlight()
            done(null)
        }

        /** A DS game whose FLY pk_nds_call knows (Platinum, HeartGold / SoulSilver): its fly spots are the destinations
         * (spawn ids). */
        private fun dsConfig() = com.pokedaisy.app.companion.data.gen4ConfigFor(telemetry.snapshot.value.game)
        private fun dsFly() = dsJobs && dsConfig()?.flySpots?.isNotEmpty() == true

        /** Black: pk_nds_call's FLY the party menu's way; its destinations are the towns' places (Gen5Field.kt). */
        private fun gen5Config() = com.pokedaisy.app.companion.data.gen5ConfigFor(telemetry.snapshot.value.game)
        private fun gen5Spots() = com.pokedaisy.app.companion.data.gen5FlySpots(telemetry.snapshot.value.game)
        private fun gen5Fly() = dsJobs && !com.pokedaisy.app.companion.data.BoundlessBlack2.callsOff && gen5Config() != null && gen5Spots().isNotEmpty()

        /** Black's FLY check (the skill's own test of this place), then the towns whose arrival flag is set. */
        private fun gen5Targets(done: (com.pokedaisy.app.companion.data.FlyTargets) -> Unit) {
            val flyer = dsFlyer() ?: return done(com.pokedaisy.app.companion.data.FlyTargets(com.pokedaisy.app.companion.data.FlyResult.NO_FLYER))
            val inBattle = telemetry.snapshot.value.inBattle
            val cfg = gen5Config() ?: return done(com.pokedaisy.app.companion.data.FlyTargets(com.pokedaisy.app.companion.data.FlyResult.FAILED))
            val spots = gen5Spots()
            fun finish(t: com.pokedaisy.app.companion.data.FlyTargets) {
                Log.i("pokedaisy", "fly targets (Gen 5): $t")
                val shown = if (inBattle && t.result == com.pokedaisy.app.companion.data.FlyResult.NOT_NOW) t.copy(result = com.pokedaisy.app.companion.data.FlyResult.IN_BATTLE) else t
                runOnUiThread { done(shown) }
            }
            fun poll(seq: Int, left: Int) {
                engine.requestFieldItemJob(inBattle) { calls, _ ->
                    val st = MgbaCore.pkNdsActionStatus(seq)
                    val res = if (st == 1) MgbaCore.pkNdsActionResults(seq) else null
                    when {
                        res != null -> {
                            val result = com.pokedaisy.app.companion.data.gen5FlyResult(res[1])
                            val open = com.pokedaisy.app.companion.data.gen5OpenFlySpots({ a, n -> calls.read(a, n) }, cfg, spots)
                            finish(com.pokedaisy.app.companion.data.FlyTargets(result, if (result == com.pokedaisy.app.companion.data.FlyResult.OK) open else emptyList(), flyer.first, flyer.second))
                        }
                        st == 0 && left > 0 -> poll(seq, left - 1)
                        else -> finish(com.pokedaisy.app.companion.data.FlyTargets(com.pokedaisy.app.companion.data.FlyResult.NOT_NOW))
                    }
                }
            }
            engine.requestFieldItemJob(inBattle) { _, _ ->
                val seq = MgbaCore.pkNdsAction(MgbaCore.NDS_ACTION_FLY_CHECK, 0, 0, 0, 0)
                if (seq == 0) finish(com.pokedaisy.app.companion.data.FlyTargets(com.pokedaisy.app.companion.data.FlyResult.NOT_NOW)) else poll(seq, 30)
            }
        }

        /** The first party Pokémon that knows FLY (not an egg): its slot and the snapshot's personality for it. */
        private fun dsFlyer(): Pair<Int, Long>? = telemetry.snapshot.value.party.withIndex().let { party ->
            party.firstOrNull { (_, m) -> !m.isEgg && m.moves.any { it.id == com.pokedaisy.app.companion.data.GEN4_MOVE_FLY } }
                // NO HMS NEEDED: the first that isn't an egg (the game's FLY check still wants the badge; Gen 5, which has
                // none, the HM in the bag)
                ?: party.firstOrNull { (_, m) -> !m.isEgg }?.takeIf {
                    com.pokedaisy.app.companion.data.HmFree.active &&
                        com.pokedaisy.app.companion.data.DsHmFree.owns(dsHmOwned, com.pokedaisy.app.companion.data.GEN4_MOVE_FLY)
                }
        }?.let { (i, m) -> i to m.personality }

        /** The game's own FLY check (the party menu's), then which spots are unlocked, as [targets] answers it. */
        private fun dsTargets(done: (com.pokedaisy.app.companion.data.FlyTargets) -> Unit) {
            val flyer = dsFlyer() ?: return done(com.pokedaisy.app.companion.data.FlyTargets(com.pokedaisy.app.companion.data.FlyResult.NO_FLYER))
            val inBattle = telemetry.snapshot.value.inBattle
            val cfg = dsConfig() ?: return done(com.pokedaisy.app.companion.data.FlyTargets(com.pokedaisy.app.companion.data.FlyResult.FAILED))
            val spots = cfg.flySpots
            fun finish(t: com.pokedaisy.app.companion.data.FlyTargets) {
                Log.i("pokedaisy", "fly targets (DS): $t")
                val shown = if (inBattle && t.result == com.pokedaisy.app.companion.data.FlyResult.NOT_NOW) t.copy(result = com.pokedaisy.app.companion.data.FlyResult.IN_BATTLE) else t
                runOnUiThread { done(shown) }
            }
            fun poll(seq: Int, left: Int) {
                engine.requestFieldItemJob(inBattle) { calls, _ ->
                    val st = MgbaCore.pkNdsActionStatus(seq)
                    val res = if (st == 1) MgbaCore.pkNdsActionResults(seq) else null
                    when {
                        res != null -> {
                            val result = com.pokedaisy.app.companion.data.gen4FlyResult(res[1])
                            // HeartGold / SoulSilver: the flypoint flags, read here; Platinum: the game's own answers
                            val open = if (cfg.flagsOff >= 0) com.pokedaisy.app.companion.data.gen4OpenFlySpots({ a, n -> calls.read(a, n) }, cfg)
                                else spots.indices.filter { res[2 + it] != 0 }.map { it + 1 }
                            finish(com.pokedaisy.app.companion.data.FlyTargets(result, if (result == com.pokedaisy.app.companion.data.FlyResult.OK) open else emptyList(), flyer.first, flyer.second))
                        }
                        st == 0 && left > 0 -> poll(seq, left - 1)
                        else -> finish(com.pokedaisy.app.companion.data.FlyTargets(com.pokedaisy.app.companion.data.FlyResult.NOT_NOW))
                    }
                }
            }
            engine.requestFieldItemJob(inBattle) { _, _ ->
                val seq = MgbaCore.pkNdsAction(MgbaCore.NDS_ACTION_FLY_CHECK, spots.size, 0, 0, 0)
                if (seq == 0) finish(com.pokedaisy.app.companion.data.FlyTargets(com.pokedaisy.app.companion.data.FlyResult.NOT_NOW)) else poll(seq, 30)
            }
        }

        override fun targets(done: (com.pokedaisy.app.companion.data.FlyTargets) -> Unit) {
            if (gen5Fly()) {
                if (!::engine.isInitialized || !engine.running) return done(com.pokedaisy.app.companion.data.FlyTargets(com.pokedaisy.app.companion.data.FlyResult.FAILED))
                return gen5Targets(done)
            }
            if (dsFly()) {
                if (!::engine.isInitialized || !engine.running) return done(com.pokedaisy.app.companion.data.FlyTargets(com.pokedaisy.app.companion.data.FlyResult.FAILED))
                return dsTargets(done)
            }
            sharedFly.targets(done)
        }

        override fun fly(mapsec: Int, targets: com.pokedaisy.app.companion.data.FlyTargets, done: (com.pokedaisy.app.companion.data.FlyResult) -> Unit) {
            val current = if (::engine.isInitialized) engine else null
            fun completed(result: com.pokedaisy.app.companion.data.FlyResult) {
                if (result == com.pokedaisy.app.companion.data.FlyResult.OK && current != null && engine === current && current.running) {
                    com.pokedaisy.app.companion.FeatureTips.used(TipId.FLY)
                }
                done(result)
            }
            if (gen5Fly()) {
                // [mapsec] is a town's place here (gen5OpenFlySpots); the flyer must still be in its slot.
                val cfg = gen5Config()
                val spot = cfg?.let { com.pokedaisy.app.companion.data.gen5FlySpotAt(it, mapsec, gen5Spots()) }
                val flyer = dsFlyer()
                if (spot == null || !::engine.isInitialized || !engine.running) return done(com.pokedaisy.app.companion.data.FlyResult.FAILED)
                if (flyer == null || flyer.first != targets.flyerSlot || flyer.second != targets.flyerPersonality) {
                    return done(com.pokedaisy.app.companion.data.FlyResult.NO_FLYER)
                }
                // The flight is the game's to show: the window goes, and the HUD's map panel it may come from.
                closeCompanionWindow()
                hudCloseTick.intValue++
                // The job's result 1 is the flight's event: none when the game's own check said no (walked indoors since).
                var refused = false
                dsAction(MgbaCore.NDS_ACTION_FLY, intArrayOf(flyer.first, spot.mapHeader, 0, 0), ran = { res ->
                    if (res != null && res[1] == 0) {
                        refused = true
                        com.pokedaisy.app.companion.data.ItemUseResult.FAILED
                    } else com.pokedaisy.app.companion.data.ItemUseResult.USED
                }) { o ->
                    completed(when (o.result) {
                        com.pokedaisy.app.companion.data.ItemUseResult.USED -> com.pokedaisy.app.companion.data.FlyResult.OK
                        com.pokedaisy.app.companion.data.ItemUseResult.IN_BATTLE -> com.pokedaisy.app.companion.data.FlyResult.IN_BATTLE
                        com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW -> com.pokedaisy.app.companion.data.FlyResult.NOT_NOW
                        else -> if (refused) com.pokedaisy.app.companion.data.FlyResult.CANT_FLY_HERE else com.pokedaisy.app.companion.data.FlyResult.FAILED
                    })
                }
                return
            }
            if (dsFly()) {
                // [mapsec] is a fly spot's spawn id here; the flyer must still be in its slot (the party can change).
                val spot = dsConfig()?.flySpots?.getOrNull(mapsec - 1)
                val flyer = dsFlyer()
                if (spot == null || !::engine.isInitialized || !engine.running) return done(com.pokedaisy.app.companion.data.FlyResult.FAILED)
                if (flyer == null || flyer.first != targets.flyerSlot || flyer.second != targets.flyerPersonality) {
                    return done(com.pokedaisy.app.companion.data.FlyResult.NO_FLYER)
                }
                closeCompanionWindow()
                hudCloseTick.intValue++
                dsAction(MgbaCore.NDS_ACTION_FLY, intArrayOf(flyer.first, spot.mapHeader, spot.x, spot.z)) { o ->
                    completed(when (o.result) {
                        com.pokedaisy.app.companion.data.ItemUseResult.USED -> com.pokedaisy.app.companion.data.FlyResult.OK
                        com.pokedaisy.app.companion.data.ItemUseResult.IN_BATTLE -> com.pokedaisy.app.companion.data.FlyResult.IN_BATTLE
                        com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW -> com.pokedaisy.app.companion.data.FlyResult.NOT_NOW
                        else -> com.pokedaisy.app.companion.data.FlyResult.FAILED
                    })
                }
                return
            }
            sharedFly.fly(mapsec, targets, done)
        }


    }

    /** The loaded ROM is a Game Boy / Color cart (no GBA header, no L/R). */
    @Volatile private var romIsGameBoy = false

    private fun followerSupported() = ::engine.isInitialized && (gbFollower() || engine.playback.followerSupported)

    /** FOLLOWER on Crystal / Gold / Silver / Red / Blue: the party lead's Pokédex number (null: none). */
    @Volatile private var gbFollowerLead: Int? = null

    /** FOLLOWER on Crystal, Gold, Silver, Red and Blue (pk_gb_follow.c): the lead's party icon drawn a step behind the player, on the carts it knows. */
    private fun gbFollower() = romIsGameBoy && gbFollowerIconDir() != null && runCatching { MgbaCore.pkGbFollowRuns() }.getOrDefault(false)

    /** Where the running game's party icons are rebuilt (Crystal's, Gold / Silver's, Red / Blue's), or null for a game without the follower. */
    private fun gbFollowerIconDir(): String? = when (com.pokedaisy.app.companion.data.activeGame) {
        com.pokedaisy.app.companion.data.GameKind.CRYSTAL -> com.pokedaisy.app.companion.data.Gen2Art.CRYSTAL_ICONS
        com.pokedaisy.app.companion.data.GameKind.GOLD, com.pokedaisy.app.companion.data.GameKind.SILVER ->
            com.pokedaisy.app.companion.data.Gen2Art.GOLD_SILVER_ICONS
        com.pokedaisy.app.companion.data.GameKind.RED, com.pokedaisy.app.companion.data.GameKind.BLUE ->
            com.pokedaisy.app.companion.data.Gen1Art.RED_BLUE_ICONS
        com.pokedaisy.app.companion.data.GameKind.GREEN_JP -> com.pokedaisy.app.companion.data.Gen1Art.GREEN_ICONS
        else -> null
    }

    /** The game's party icon for a Pokédex number (two 16 x 16 frames, rebuilt from the cart into rom-art), or null. */
    private fun gbFollowerIcon(dex: Int): IntArray? {
        val dir = gbFollowerIconDir() ?: return null
        val f = com.pokedaisy.app.companion.data.RomArt.dir(filesDir.toOkioPath()) / "$dir/$dex.png"
        val bytes = runCatching { f.toFile().readBytes() }.getOrNull() ?: return null
        val img = com.pokedaisy.app.companion.data.RomArt.Image.decodePng(bytes) ?: return null
        return img.argb.takeIf { img.width == 16 && img.height == 32 }
    }

    /** The engine's Crystal follower: the lead's icon while the row is on (the GBA follower is the shared GameFollower's). */
    private fun applyGbFollower() {
        if (!::engine.isInitialized) return
        val n = gbFollowerLead
        val icon = if (Prefs(this).follower && gbFollower() && n != null) gbFollowerIcon(n) else null
        if (!(icon contentEquals engine.gbFollower)) engine.gbFollower = icon
    }

    /** DAY AND NIGHT works here: a GBA game (not a Game Boy or DS one) that doesn't change with the time itself. */
    /** HIDE BATTLE MENU works in this game: FireRed, LeafGreen, Emerald, Ruby or Sapphire's engine (their text box, pk_wide.c's
     * menuHideBegin; Ruby / Sapphire's cursor sprites hidden with it, the sign drawn in the hidden menu's own tiles) whose
     * battles the companion's buttons can steer (the battle input read). */
    private fun battleMenuHideSupported() = gbBattleMenuHideSupported() || !romIsGameBoy && !romIsNds && romBlocked == null && ::engine.isInitialized &&
        // Ultra Violet (PUVV) is FireRed rev 0 under a code of its own: checked headless, both menus hidden, the sign drawn.
        (listOf("BPR", "BPG", "BPE", "AXV", "AXP").any { romCode.startsWith(it) } ||
            romCode.startsWith(com.pokedaisy.app.companion.data.TelemetrySampler.ULTRA_VIOLET_CODE)) &&
        com.pokedaisy.app.companion.data.activeGame.let {
            it == com.pokedaisy.app.companion.data.GameKind.FIRERED || it == com.pokedaisy.app.companion.data.GameKind.EMERALD
        } && com.pokedaisy.app.companion.data.activeNativeConfig?.hasBattleInputAddrs == true &&
        // The D-pad steers the hidden menu by its cursor (battleSteerTakes): without the cursor's address it would move an
        // unseen 2 x 2 under the companion's differently shaped buttons.
        engine.battleCursorAddrs?.menus == BattleInputController.MenuCells.GEN3

    /** HIDE BATTLE MENU on the Game Boy: Gold, Silver and Crystal in English, German, French, Italian and Spanish (each
     * checked headless), their menus found by their tiles in the finished frame (pk_wide_gb.c's gbmFinish, the action
     * box's column the language's) and their 2 x 2 steered by its menu read (GbPartySwitch). */
    private fun gbBattleMenuHideSupported() = romIsGameBoy && romBlocked == null && ::engine.isInitialized &&
        com.pokedaisy.app.companion.data.activeGame.let {
            it == com.pokedaisy.app.companion.data.GameKind.CRYSTAL || it == com.pokedaisy.app.companion.data.GameKind.GOLD ||
                it == com.pokedaisy.app.companion.data.GameKind.SILVER
        } &&
        com.pokedaisy.app.companion.data.romLanguage in "EDFIS" &&
        engine.battleSwitchAddrs?.gb != null

    /** HIDE BATTLE MENU to the engine: only with the companion on the other screen, where its battle buttons are. The sign
     * lights the bottom screen: SWAP SCREENS is there to put the game on top (a device whose main display is its bottom one). */
    private fun syncBattleMenuHide() {
        if (!::engine.isInitialized) return
        val on = Prefs(this).hideBattleMenu && battleMenuHideSupported() && !debugMirror && !companionClosed &&
            !companionOverGame.value && presentation?.isShowing == true
        // A Game Boy game's is wBattleMode instead: its menus are hidden only while it's set (pk_battle_menu_gb_hide).
        engine.battleTypeFlagsAddr = if (romIsGameBoy) com.pokedaisy.app.companion.data.activeGen2.battleMode
            else com.pokedaisy.app.companion.data.activeNativeConfig?.battleTypeFlags ?: 0L
        engine.battleMenuHide = if (on) 1 else 0
    }

    private fun dayNightSupported() = ::engine.isInitialized && engine.playback.dayNightSupported
    /** The game running is a DS cart (melonDS): two screens, touch, X / Y ([loadRom]). */
    @Volatile private var romIsNds = false
    /** A Mystery Dungeon: Explorers cart: its lower screen is where it's played ([Prefs.dsBottomCompanionPmd]). */
    @Volatile private var romPmdExplorers = false
    /** Pokemon Conquest: played on the DS's lower screen, which comes as the main picture and takes the stylus
     * ([MgbaCore.pkNdsMainFirst], [mainStylus]). */
    @Volatile private var romPlaysLower = false
    /** The game running is a 3DS cart (Azahar, [n3ds]): no EmulatorEngine game (the engine stays idle), DS LAYOUT for
     * its two screens ([load3ds], docs/3DS_GAMES_PLAN.md). */
    @Volatile private var romIs3ds = false
    /** The 3DS game: Azahar's thread, its two surfaces, input, states, the companion's snapshot. */
    private var n3ds: com.pokedaisy.app.n3ds.N3dsSession? = null
    /** ONE SCREEN's 3DS touch screen is up, over a dim of the game (L2, the TOUCH button). */
    private val n3dsFloating = androidx.compose.runtime.mutableStateOf(false)
    private lateinit var n3dsDim: View
    private lateinit var n3dsTouchButton: android.widget.TextView
    /** A DS game on another core than melonDS (DS CORE, companion.DsCore: DSperate or BananaDS; what each one runs is
     * DsCore's runsGameCalls / movesClock / ...). Picked as the game loads and again on RESTART GAME (pickDsCore); the core keeps it until then. */
    @Volatile private var dsperate = false
    /** The DS core picked for the loaded DS game (DsCore.CORE_*; [dsperate] = it isn't melonDS). */
    @Volatile private var dsCoreId = DsCore.CORE_MELONDS
    /** A DS game on a core that runs the game's own functions (PC, FLY, the bag, TRADE EVOS: DsCore.runsGameCalls). */
    private val dsJobs get() = romIsNds && DsCore.runsGameCalls(dsCoreId)
    /** The DS game's generated world (its wild rates for WILD ENCOUNTERS), or null. */
    /** The cart's own encounter rates, by map, for WILD ENCOUNTERS back on (MgbaCore.pkNdsWildRates). */
    @Volatile private var dsWildRates: (() -> IntArray)? = null
    /** A hack's own ITCM code under the PC / FLY jobs' hook (MgbaCore.pkNdsKeepItcm; Boundless Black 2's). */
    @Volatile private var dsItcmKeep: (() -> ByteArray)? = null

    /** OTHER VERSION's slots for the loaded HeartGold / SoulSilver (retail only: a hack's wild tables are its own), or null. */
    @Volatile private var dsOtherVersion: IntArray? = null
    /** A DS game's 4-letter code, for a cheat database imported in a game (GameCheats.dsCode); null for the rest. */
    @Volatile private var dsCheatCode: String? = null

    /** OTHER VERSION on or off for the running game: the slots to the core (none = off); [PD-BP] achievements keep running while on. */
    private fun applyOtherVersion() {
        if (!::engine.isInitialized || !romIsNds) return
        engine.postToEmu { sendOtherVersion() }
    }

    /** OTHER VERSION as it's set, to the core and to achievements (paused while it's on). Emu thread. At every DS game's
     * start too, with no slots for a game without it: the core's are the process's, and the last game's would stay. */
    private fun sendOtherVersion() {
        val slots = dsOtherVersion?.takeIf { DsCore.mixesVersions(dsCoreId) } ?: IntArray(0)
        val on = slots.isNotEmpty() && Prefs(this).otherVersion
        MgbaCore.pkNdsOtherVersion(slots, on)
        com.pokedaisy.app.achievements.RetroAchievements.setOtherVersionActive(on)
    }

    /** The loaded ROM's header code / revision byte, for battle input and language selection. */
    @Volatile private var romCode = ""
    @Volatile private var romRev = -1
    /** The loaded cart is Origin HeartGold's ([com.pokedaisy.app.companion.data.OriginHeartGold]: a Japanese header). */
    @Volatile private var romOrigin = false
    /** Proved melonDS features for the loaded DS cart (shared with iOS via [DsWildRates.cartFeatures]). */
    @Volatile private var dsCart = com.pokedaisy.app.companion.data.DsCartFeatures()

    /** Black / White / Black 2 / White 2 US / Europe, not a hack's header: their text printer is DsInstantText.findGen5's. */
    @Volatile private var dsGen5Text = false
    /** QUICK HATCH on this DS game: a retail Gen 5 cart ([com.pokedaisy.app.companion.data.GEN5_QUICK_HATCH_CARTS]), set
     * with the core's other helpers (syncDsExpShare). */
    @Volatile private var dsQuickHatch = false
    /** CHEATS' BUILT IN on this DS game: a retail Gen 4 / Gen 5 cart ([com.pokedaisy.app.companion.data.BuiltInCheats.GEN4_CARTS],
     * [com.pokedaisy.app.companion.data.BuiltInCheats.GEN5_CARTS]),
     * set with the core's other helpers (syncDsExpShare); plain memory writes between frames, so on every DS core. */
    @Volatile private var dsBuiltInCheats = false
    /** A Gen 4 cart's day care for QUICK HATCH ([com.pokedaisy.app.companion.data.GEN4_QUICK_HATCH_CARTS]), else null. */
    @Volatile private var dsGen4Hatch: com.pokedaisy.app.companion.data.Gen4Hatch? = null

    /** The QoL rows this DS game has on other DS cores only, while it runs on BananaDS (their grey line says so): TRADE
     * EVOS alone, which runs the game's own routines through pk_nds_call's job caller (melonDS's and DSperate's). The code patches
     * (EXP SHARE, LEVEL CAP, ALWAYS CATCH, LOW HP BEEP, FIELD POISON, EASY FISHING, NO HMS NEEDED, INSTANT TEXT, REUSABLE
     * TMS) run on every DS core: each one's glue tells its recompiler of the write. */
    private fun dsCoreLacks(): Set<com.pokedaisy.app.companion.SharedSetting> {
        if (!romIsNds || romBlocked != null || dsJobs) return emptySet()
        return if (dsCart.tradeEvo) setOf(com.pokedaisy.app.companion.SharedSetting.TRADE_EVOS) else emptySet()
    }

    /** NO HMS NEEDED on the loaded DS game: a proved cart, on every DS core (its code hooks go in through the core's glue). */
    private fun dsHmKnown() = dsCart.hmFree && romIsNds

    /** TRADE EVOLUTIONS on the loaded DS game: a proved cart on a core with the job calls. */
    private fun dsTradeEvoKnown() = dsCart.tradeEvo && dsJobs

    /** Backs the bottom-screen "Settings" tab. Unlike SettingsActivity (which
     * only writes Prefs, picked up next launch), this also live-applies to the
     * already-running engine/touch controls since the game keeps running. */
    private val companionSettings by lazy { createCompanionSettings() }
    private fun createCompanionSettings(): com.pokedaisy.app.companion.CompanionSettings {
        val stored = PrefsCompanionSettings(Prefs(this), languageRomCode = { romCode }).apply {
            changed = { change ->
                when (change) {
                    PrefsCompanionSettings.Change.PICTURE -> runOnUiThread { syncGameScreen() }
                    PrefsCompanionSettings.Change.FIELD_OPTIONS -> currentGameOptions()?.let { applyGameOptions(it) }
                    PrefsCompanionSettings.Change.PLAYBACK -> Unit
                }
            }
        }
        return object : com.pokedaisy.app.companion.CompanionSettings,
            com.pokedaisy.app.companion.StoredCompanionSettings by stored {
        override val bugReports get() = bugReportHost
        // GAME CLOCK: every game with a clock the cores can move (not Gen 1's, none; not a 3DS / PC game's).
        override val hasGameClock get() = romKey.isNotEmpty() && !romIs3ds &&
            com.pokedaisy.app.companion.data.activeGame.let { g -> with(com.pokedaisy.app.companion.data.GameClockKinds) { g.hasClock } }
        override val gameClockOff get() = if (romIsNds && !DsCore.movesClock(dsCoreId)) DsCore.unavailableOn(dsCoreId) else null
        override val gameSeasons get() = with(com.pokedaisy.app.companion.data.GameClockKinds) { com.pokedaisy.app.companion.data.activeGame.hasSeasons }
        override val gameClock get() = Prefs(this@PokeDaisyActivity).gameClockFor(romKey)
        override fun setGameClock(id: Int) { Prefs(this@PokeDaisyActivity).setGameClockFor(romKey, id); applyGameClock() }
        override val clockSettable get() = romKey.isNotEmpty() && !romIs3ds && !romIsNds &&
            com.pokedaisy.app.companion.data.Gen2Clock.supported(com.pokedaisy.app.companion.data.activeGame)
        override fun setClockFromDevice(done: (com.pokedaisy.app.companion.data.Gen2Clock.Result) -> Unit) {
            if (::engine.isInitialized && engine.running) engine.setGen2Clock { result -> runOnUiThread { done(result) } }
        }
        override fun setClock(
            pick: com.pokedaisy.app.companion.data.Gen2Clock.Pick, done: (com.pokedaisy.app.companion.data.Gen2Clock.Result) -> Unit,
        ) {
            if (!::engine.isInitialized || !engine.running) return
            engine.setGen2Clock(pick) { result -> runOnUiThread {
                // The engine took GAME CLOCK's shift off for it: the setting says so too.
                if (result == com.pokedaisy.app.companion.data.Gen2Clock.Result.SET && pick !is com.pokedaisy.app.companion.data.Gen2Clock.Pick.Day &&
                    gameClock != com.pokedaisy.app.companion.data.GameClock.Time.REAL.id) setGameClock(com.pokedaisy.app.companion.data.GameClock.Time.REAL.id)
                done(result)
            } }
        }
        override val gameSeason get() = Prefs(this@PokeDaisyActivity).gameSeasonFor(romKey)
        override fun setGameSeason(id: Int) { Prefs(this@PokeDaisyActivity).setGameSeasonFor(romKey, id); applyGameClock() }
        override val hasSpeedChip get() = true
        override val hasNotch get() = notchInsets(ignorePref = true) != null
        override fun setAvoidNotch(on: Boolean) {
            stored.setAvoidNotch(on)
            runOnUiThread { syncNotch() }
        }
        override fun setFfMaxSpeed(v: Float) {
            if (coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_FF_SPEED, true)) return
            stored.setFfMaxSpeed(v)
            if (::engine.isInitialized) engine.ffMaxSpeed = ffMaxSpeed
            // A 3DS game's fast-forward takes the new speed at once while it's on.
            if (romIs3ds) n3dsApplySpeed()
        }
        override val gameSpeed get() = if (::engine.isInitialized) engine.gameSpeed else 1f
        override val gameSpeeds get() = if (::engine.isInitialized) engine.gameSpeeds else super<com.pokedaisy.app.companion.CompanionSettings>.gameSpeeds
        override fun setGameSpeed(v: Float) {
            if (!::engine.isInitialized || coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_GAME_SPEED, true)) return
            engine.setGameSpeed(v)
            Prefs(this@PokeDaisyActivity).setSpeedIndexFor(romKey, engine.savedSpeedIndex)
            // A 3DS game runs on its own core: GAME SPEED is its pace while FF is off.
            if (romIs3ds) n3dsApplySpeed()
        }
        override fun setBattleSpeed(v: Float) {
            if (coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_SCENE, true)) return
            stored.setBattleSpeed(v)
            if (::engine.isInitialized) engine.battleSpeed = battleSpeed
            if (romIs3ds) n3dsApplySpeed()
        }
        override fun setTextSpeed(v: Float) {
            if (coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_SCENE, true)) return
            stored.setTextSpeed(v)
            if (::engine.isInitialized) engine.textSpeed = textSpeed
        }
        override fun setMenuSpeed(v: Float) {
            if (coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_SCENE, true)) return
            stored.setMenuSpeed(v)
            if (::engine.isInitialized) engine.menuSpeed = menuSpeed
            if (romIs3ds) n3dsApplySpeed()
        }
        override fun setBikeSpeed(v: Float) {
            if (coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_SCENE, true)) return
            stored.setBikeSpeed(v)
            if (::engine.isInitialized) engine.bikeSpeed = bikeSpeed
        }
        override fun setSurfSpeed(v: Float) {
            if (coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_SCENE, true)) return
            stored.setSurfSpeed(v)
            if (::engine.isInitialized) engine.surfSpeed = surfSpeed
        }
        override val fieldMovesReadable get() = ::engine.isInitialized && engine.fieldMovesKnown
        // A DS game: its own field read, known once it reports the cart (MgbaCore.FIELD_KNOWN).
        override val fieldReadable get() = fieldGame != WideScreen.OFF ||
            romIsNds && ::engine.isInitialized && engine.fieldState and MgbaCore.FIELD_KNOWN != 0
        // Ruby / Sapphire tell indoor maps by their type, so they do not expose RUN INDOORS.
        override val runIndoorsSupported get() = fieldGame != WideScreen.OFF && com.pokedaisy.app.companion.data.GameField.supportsRunIndoors(romCode)
        override val wildEncountersSupported get() = if (romIs3ds) n3ds?.wildSupported == true else (fieldGame != WideScreen.OFF && currentGameOptions()?.wildFlagFound == true) ||
            currentGameOptions()?.wildGateFound == true || gbField() != null || romIsNds && ::engine.isInitialized && engine.fieldState and MgbaCore.FIELD_KNOWN != 0
        override val tradeEvolutionsSupported get() = tradeEvoFns() != null || dsTradeEvoKnown() || gbTradeField() != null
        override val quickHatchSupported get() = romIs3ds || quickHatchUse.supported() || gbHatchField() != null || romIsNds && dsQuickHatch
        override val flightArea get() = Prefs(this@PokeDaisyActivity).flightArea
        override fun setFlightArea(mode: com.pokedaisy.app.companion.FlightAreaMode) {
            Prefs(this@PokeDaisyActivity).flightAreaId = mode.id
            // Back to the seen maps: what a flight anywhere reached is behind the player, achievements go on.
            if (mode == com.pokedaisy.app.companion.FlightAreaMode.SEEN) RetroAchievements.setFlightAnywhere(false)
            syncFlight()
        }
        override val flyStyle get() = Prefs(this@PokeDaisyActivity).flyStyle
        override fun setFlyStyle(style: com.pokedaisy.app.companion.FlyStyle) { Prefs(this@PokeDaisyActivity).flyStyleId = style.id }
        override val flightVehicle get() = this@PokeDaisyActivity.flightVehicle()
        override fun setFlightVehicle(v: com.pokedaisy.app.companion.data.FlightVehicle) {
            Prefs(this@PokeDaisyActivity).flightVehicleId = v.id
            syncFlight()   // the next frame is drawn in it, mid-flight too
        }
        override val flyStyleSupported get() = flightSupport() != null
        override fun answerFlyStyle(style: com.pokedaisy.app.companion.FlyStyle?) = this@PokeDaisyActivity.answerFlyStyle(style)
        override val levelUpAllSupported get() = com.pokedaisy.app.companion.data.activeNativeConfig?.levelUpAll != null && fieldItemSupport() != null
        override fun levelUpOffer(done: (com.pokedaisy.app.companion.data.LevelUpOffer?) -> Unit) = this@PokeDaisyActivity.levelUpOffer(done)
        override fun levelUpApply(
            planned: List<com.pokedaisy.app.companion.data.PlannedRaise>,
            rules: com.pokedaisy.app.companion.data.LevelUpRules,
            done: (com.pokedaisy.app.companion.data.LevelUpResult) -> Unit,
        ) = this@PokeDaisyActivity.levelUpApply(planned, rules, done)
        override fun setReusableTms(on: Boolean) {
            if (!coopRefuses()) stored.setReusableTms(on)
        }
        override val reusableTmsSupported get() = currentGameOptions()?.reusableTmsSupported == true || dsReusableTmsWorks()
        override val instantTextSupported get() = currentGameOptions()?.instantTextSupported == true || dsInstantTextWorks()
        override fun setHmFree(on: Boolean) {
            if (!coopRefuses()) stored.setHmFree(on)
        }
        override val hmFreeSupported get() = currentGameOptions()?.hmFreeSupported == true || dsHmKnown()
        override fun setLowHpBeep(on: Boolean) {
            if (!coopRefuses()) stored.setLowHpBeep(on)
        }
        override val lowHpBeepSupported get() = currentGameOptions()?.lowHpBeepSupported == true
        override val otherVersionSupported get() = dsOtherVersion != null && DsCore.mixesVersions(dsCoreId)
        override fun setOtherVersion(on: Boolean) {
            if (coopRefuses()) return
            stored.setOtherVersion(on)
            applyOtherVersion()
        }
        override fun setFieldPoison(on: Boolean) {
            if (!coopRefuses()) stored.setFieldPoison(on)
        }
        override val fieldPoisonSupported get() = currentGameOptions()?.fieldPoisonSupported == true
        override fun setAlwaysCatch(on: Boolean) {
            if (!coopRefuses()) stored.setAlwaysCatch(on)
        }
        override val alwaysCatchSupported get() = currentGameOptions()?.alwaysCatchSupported == true
        override fun setEasyFishing(on: Boolean) {
            if (!coopRefuses()) stored.setEasyFishing(on)
        }
        override val easyFishingSupported get() = currentGameOptions()?.easyFishingSupported == true
        override fun setMirageIsland(on: Boolean) {
            if (!coopRefuses()) stored.setMirageIsland(on)
        }
        override val mirageIslandSupported get() = currentGameOptions()?.mirageIslandSupported == true
        override fun setTextClick(on: Boolean) {
            if (!coopRefuses()) stored.setTextClick(on)
        }
        override val textClickSupported get() = currentGameOptions()?.textClickSupported == true
        override fun setSkipNicknames(on: Boolean) {
            if (!coopRefuses()) stored.setSkipNicknames(on)
        }
        override val skipNicknamesSupported get() = currentGameOptions()?.skipNicknamesSupported == true
        override fun setRunningShoes(on: Boolean) {
            if (!coopRefuses()) stored.setRunningShoes(on)
        }
        override val runningShoesSupported get() = currentGameOptions()?.runningShoesSupported == true
        override fun setExpShare(mode: com.pokedaisy.app.companion.data.ExpShare.Mode) {
            if (!coopRefuses()) stored.setExpShare(mode)
        }
        override val expShareSupported get() = currentGameOptions()?.expShareSupported == true
        override val dsCoreLacks get() = dsCoreLacks()
        override val expShareModernSupported get() = currentGameOptions()?.expShareModernSupported == true
        override val expShareGameDivides get() = currentGameOptions()?.expShareGameDivides == true
        override val expShareBuiltIn get() = currentGameOptions()?.expShareBuiltIn == true
        override fun setLevelCap(on: Boolean) {
            if (!coopRefuses()) stored.setLevelCap(on)
        }
        override val levelCapSupported get() = currentGameOptions()?.levelCapSupported == true
        override val levelCapLevel get() = currentGameOptions()?.levelCapNow?.level
        override val repelRefill get() = Prefs(this@PokeDaisyActivity).repelRefill
        override fun setRepelRefill(on: Boolean) {
            if (::engine.isInitialized) engine.playback.autoRefill.set(on)
            else Prefs(this@PokeDaisyActivity).repelRefill = on
        }
        override val repelRefillSupported get() = repelRefillSupported()
        override val repelRefillBadge get() =
            if (gbRepelUse() != null) com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GB_QUICK_ITEMS) else null
        override fun quickActionBadge(action: com.pokedaisy.app.companion.QuickAction): String? = when {
            !romIsGameBoy || gbItemField() == null -> null
            action == com.pokedaisy.app.companion.QuickAction.HEAL ->
                com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GB_CENTER)
            action == com.pokedaisy.app.companion.QuickAction.REPEL || action == com.pokedaisy.app.companion.QuickAction.BIKE ||
                action == com.pokedaisy.app.companion.QuickAction.ROD ->
                com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GB_QUICK_ITEMS)
            else -> null
        }
        override val shinyAlert get() = Prefs(this@PokeDaisyActivity).shinyAlert
        override fun setShinyAlert(on: Boolean) {
            if (::engine.isInitialized) engine.playback.shinyAlert.set(on)
            else Prefs(this@PokeDaisyActivity).shinyAlert = on
        }
        override val uncaughtAlert get() = if (::engine.isInitialized) engine.playback.uncaughtAlert.on else Prefs(this@PokeDaisyActivity).uncaughtAlert
        override fun setUncaughtAlert(on: Boolean) {
            if (::engine.isInitialized) engine.playback.uncaughtAlert.set(on)
            else Prefs(this@PokeDaisyActivity).uncaughtAlert = on
        }
        // A 3DS game needs the foe's own record read: without it a battle isn't known to be wild.
        override val uncaughtAlertSupported get() = (!romIs3ds || n3ds?.readsFoe == true) &&
            ::engine.isInitialized && engine.playback.uncaughtAlertSupported(telemetry.snapshot.value)
        override val shinyHuntCount get() = if (::engine.isInitialized) engine.playback.shinyAlert.count else 0
        override val shinyAlertSupported get() = if (romIs3ds) n3ds?.readsFoe == true
            else ::engine.isInitialized && engine.playback.shinyAlertSupported(telemetry.snapshot.value.game)
        override val battleRetryAsking get() = (if (romIs3ds && ::engine.isInitialized) engine else hudEngine.value)?.playback?.battleRetry?.asking == true
        override val battleRetry get() = Prefs(this@PokeDaisyActivity).battleRetry
        override fun setBattleRetry(on: Boolean) {
            if (::engine.isInitialized) engine.playback.battleRetry.set(on)
            else Prefs(this@PokeDaisyActivity).battleRetry = on
        }
        override fun answerBattleRetry(retry: Boolean) = this@PokeDaisyActivity.answerBattleRetry(retry)
        override val battleUndo get() = Prefs(this@PokeDaisyActivity).battleUndo
        override val battleUndoSupported get() = ::engine.isInitialized && engine.playback.battleUndoSupported
        override fun setBattleUndo(on: Boolean) {
            if (::engine.isInitialized) engine.playback.battleUndo.set(on)
            else Prefs(this@PokeDaisyActivity).battleUndo = on
        }
        override val itemPopups get() = Prefs(this@PokeDaisyActivity).itemPopups
        override fun setItemPopups(on: Boolean) {
            Prefs(this@PokeDaisyActivity).itemPopups = on
            itemToastOn.value = on
        }
        override val lastBallButton get() = Prefs(this@PokeDaisyActivity).lastBallButton
        override fun setLastBallButton(on: Boolean) {
            val ball = if (::engine.isInitialized) engine.playback.lastBall else null
            if (ball != null) ball.set(on) else Prefs(this@PokeDaisyActivity).lastBallButton = on
        }
        override val dsResolution get() = if (romIsNds) Prefs(this@PokeDaisyActivity).dsResolution else null
        override val dsGpuAvailable get() = GlCaps.gles32(this@PokeDaisyActivity) && MgbaCore.pkNdsGpuSupported() != 0
        override val dsMelonDs get() = !dsperate
        override val dsCoreRunning get() = dsCoreId
        override val dsCore get() = if (romIsNds) Prefs(this@PokeDaisyActivity).dsCore else null
        override fun setDsCore(core: DsCore) {
            Prefs(this@PokeDaisyActivity).dsCore = core
        }
        override fun setDsResolution(scale: Int) {
            Prefs(this@PokeDaisyActivity).dsResolution = scale
            if (::engine.isInitialized) engine.ndsScale = scale
        }
        override val n3dsResolution get() = if (romIs3ds) Prefs(this@PokeDaisyActivity).n3dsResolution else null
        override val n3dsCore get() =
            if (romIs3ds && com.pokedaisy.app.companion.N3dsCore.rfRuns) Prefs(this@PokeDaisyActivity).n3dsCore else null
        override fun setN3dsCore(core: com.pokedaisy.app.companion.N3dsCore) {
            Prefs(this@PokeDaisyActivity).n3dsCore = core
        }
        override val n3dsCoreRunning get() = n3ds?.core ?: com.pokedaisy.app.companion.N3dsCore.AZAHAR
        override fun setN3dsResolution(scale: Int) {
            Prefs(this@PokeDaisyActivity).n3dsResolution = scale
            n3ds?.setResolution(scale)
        }
        override val dsCpuBoost get() = if (romIsNds) Prefs(this@PokeDaisyActivity).dsCpuBoost else null
        override fun setDsCpuBoost(on: Boolean) {
            Prefs(this@PokeDaisyActivity).dsCpuBoost = on
            if (::engine.isInitialized) engine.ndsCpuBoost = on
        }
        override val dsSmooth get() = if (romIsNds) Prefs(this@PokeDaisyActivity).dsSmooth else null
        override fun setDsSmooth(on: Boolean) {
            Prefs(this@PokeDaisyActivity).dsSmooth = on
            if (::engine.isInitialized) engine.ndsSmooth = on
        }
        override val battleZoom get() = if (romIsNds || romIs3ds) Prefs(this@PokeDaisyActivity).battleZoom else null
        override val battleZoomWhy: String? get() = when {
            romIs3ds -> null
            !com.pokedaisy.app.companion.DsCore.battleZooms(dsCoreId) -> com.pokedaisy.app.companion.DsCore.unavailableOn(dsCoreId)
            // Gen 4's battles are 2D backdrops with the Pokemon in 3D: zooming them alone would lift them off their ground.
            com.pokedaisy.app.companion.data.activeGame.let { it.isDsGame && !it.isGen5 } -> "Black, White and their sequels only"
            else -> null
        }
        override fun setBattleZoom(percent: Int) {
            Prefs(this@PokeDaisyActivity).battleZoom = percent
            if (::engine.isInitialized) engine.ndsBattleZoom = percent
            n3ds?.battleZoom = percent
        }
        override val dsTouchPlace get() = if (romIsNds && secondScreen() != null) Prefs(this@PokeDaisyActivity).dsTouchPlace else null
        override fun setDsTouchPlace(place: com.pokedaisy.app.companion.DsTouchPlace) {
            Prefs(this@PokeDaisyActivity).dsTouchPlace = place
            dsBottom?.place = place
        }
        override val dsLayout get() = if (romIsNds && secondScreen() == null) Prefs(this@PokeDaisyActivity).dsLayout else null
        override fun setDsLayout(layout: com.pokedaisy.app.companion.DsLayout) {
            Prefs(this@PokeDaisyActivity).dsLayout = layout
            runOnUiThread { syncGameScreen() }
        }
        override val dsBorder get() = if ((romIsNds || romIs3ds) && secondScreen() == null) Prefs(this@PokeDaisyActivity).dsBorder else null
        override fun setDsBorder(on: Boolean) {
            Prefs(this@PokeDaisyActivity).dsBorder = on
            runOnUiThread { syncGameScreen() }
        }
        // A 3DS game: where its foe's own record is read (the encounters need wild or trainer).
        override val nuzlockeSupported get() = ::engine.isInitialized && engine.playback.nuzlockeSupported && (!romIs3ds || n3ds?.readsFoe == true)
        override val nuzlocke get() = com.pokedaisy.app.companion.Nuzlocke.on
        override fun setNuzlocke(on: Boolean) = com.pokedaisy.app.companion.Nuzlocke.setOn(on)
        override val wildPinSupported get() = telemetry.snapshot.value.let {
            !it.unsupported && (com.pokedaisy.app.companion.WildPins.dsOffered || com.pokedaisy.app.companion.data.WildPin.offered(it.guideTables) ||
                // A Game Boy game's PIN sits on its guide's rows.
                com.pokedaisy.app.companion.data.GbWildPin.offered(it.game) && com.pokedaisy.app.companion.data.guideId(it.game, it.guideTables) != null)
        }
        override val shinyOdds get() = if (::engine.isInitialized) engine.shiny.odds else com.pokedaisy.app.companion.data.ShinyOdds.NORMAL
        override fun setShinyOdds(odds: Int) {
            if (::engine.isInitialized) engine.shiny.setOdds(odds)
        }
        override val shinyOddsChoices get() = com.pokedaisy.app.companion.data.ShinyOdds.CHOICES
        override val shinyOddsSupported get() = ::engine.isInitialized && engine.shiny.supported
        override val playerLookSupported get() = lookSession.supported
        override val playerLooks get() = lookSession.choices
        override val playerLook get() = lookSession.selected
        override fun playerLookLabel(name: String) = lookSession.costumeLabel(name)
            ?: com.pokedaisy.app.companion.data.LookChar.byName(name)?.label ?: name
        override val playerLookOwn get() = lookSession.own
        override fun setPlayerLook(look: String?) {
            if (coopRefuses()) return
            lookSession.select(look)
        }
        override val textLooks get() = lookSession.textChoices
        override val textLook get() = lookSession.textSelected
        override fun setTextLook(style: String?) {
            if (coopRefuses()) return
            lookSession.selectText(style)
        }
        override val followerSupported get() = followerSupported()
        override val followerReady get() = gbFollower() || ::engine.isInitialized && engine.playback.follower?.ready == true
        override fun setFollower(on: Boolean) {
            if (::engine.isInitialized) engine.playback.follower?.set(on)
            // Crystal's follower is the activity's (pk_gb_follow.c): the choice saved here too, then its icon sent.
            if (romIsGameBoy) { Prefs(this@PokeDaisyActivity).follower = on; applyGbFollower() }
        }
        override val dayNightSupported get() = dayNightSupported()
        override val rivalLookSupported get() = lookSession.rivalSupported
        override val rideVehicle get() = lookSession.vehicle
        override fun setRideVehicle(v: com.pokedaisy.app.companion.data.RideVehicle) {
            lookSession.selectRide(v)
        }
        override fun setRivalLook(on: Boolean) {
            if (coopRefuses()) return
            stored.setRivalLook(on)
            lookSession.apply()
        }
        override val autoRunBuiltIn get() =
            com.pokedaisy.app.companion.data.gameRunsByItself
        override val reusableTmsBuiltIn get() = com.pokedaisy.app.companion.data.ReusableTms.builtIn || currentGameOptions()?.reusableTmsBuiltIn == true
        // While a co-op shared speed rules the row shows it (on past 1x), not the player's own FF left underneath.
        override val ffToggled get() = if (romIs3ds) n3dsFfOn
            else ::engine.isInitialized && (engine.sharedSpeed?.let { it > 1f } ?: engine.fastForwardToggled)
        override fun setFfToggled(on: Boolean) {
            if (coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_FF, true)) return
            if (romIs3ds) {
                n3dsFfOn = on
                n3dsApplySpeed()
                if (::touchControls.isInitialized) touchControls.ffOn = on
            } else if (::engine.isInitialized) engine.setFastForwardToggled(on)
        }
        // A DS game on BananaDS has no STEADY (no second core to render the music: it plays SPED-UP), so it isn't offered
        // there and the row shows what plays (a 1.6.2 report: STEADY picked, sped-up heard). The saved pick stays.
        // DSperate has its own copy (pk_nds_dsp.cpp's Music).
        private val noSteady get() = romIsNds && dsCoreId == DsCore.CORE_BANANADS
        override val ffMusicModes get() = if (noSteady) FfMusicMode.entries - FfMusicMode.STEADY else FfMusicMode.entries
        override val ffMusicMode get() = stored.ffMusicMode.let { if (noSteady && it == FfMusicMode.STEADY) FfMusicMode.SPED_UP else it }
        override fun setFfMusicMode(mode: FfMusicMode) {
            stored.setFfMusicMode(mode)
            if (::engine.isInitialized) engine.ffMusicMode = mode
        }
        override fun setFfSounds(on: Boolean) {
            stored.setFfSounds(on)
            if (::engine.isInitialized) engine.ffSounds = on
        }
        override val rewindSupported get() = !romIsNds && !romIs3ds
        // A 3DS game runs on Azahar, which draws its own surface: the GBA / DS engine's picture passes, cheats, music
        // clips and scene watches never touch it. SPEED OPTIONS goes with them (its page holds nothing else).
        // A Game Boy game has no CHEATS: the cores run GBA and DS codes only (a code was taken and did nothing).
        override val notInThisGame get() = (if (romIs3ds) N3DS_ABSENT_ROWS else if (romPlaysLower) com.pokedaisy.app.companion.SharedSetting.NOT_IN_CONQUEST else if (romIsNds) NDS_ABSENT_ROWS else if (romIsGameBoy) GB_ABSENT_ROWS else emptySet()) +
            // Only a Game Boy game whose sound engine we know has effect channels to play over STEADY's song.
            (if (::engine.isInitialized && engine.ffSoundsSupported) emptySet() else setOf(com.pokedaisy.app.companion.SharedSetting.FF_SOUNDS))
        override fun setRewind(on: Boolean) {
            stored.setRewind(on)
            if (::engine.isInitialized) {
                gameActions.release(Hotkeys.Action.REWIND_HOLD)
                engine.rewindEntries = rewindEntries(on)
            }
            runOnUiThread { syncTouchExtras() }
        }
        override fun setFfMode(mode: FfMode) {
            stored.setFfMode(mode)
            if (::engine.isInitialized) engine.ffMode = mode
            if (romIs3ds) n3dsApplySpeed()
        }
        override val touchStyle get() = Prefs(this@PokeDaisyActivity).touchControlsStyle
        override fun setTouchStyle(style: com.pokedaisy.app.companion.TouchControlsStyle) {
            Prefs(this@PokeDaisyActivity).touchControlsStyle = style
            runOnUiThread { syncTouchControls() }
        }
        override val touchStage get() = measuredTouchStage()
        override val foldMode: com.pokedaisy.app.companion.FoldMode?
            get() = Prefs(this@PokeDaisyActivity).let { p -> if (p.foldSeen && secondScreen() == null) p.foldMode else null }
        override fun setFoldMode(mode: com.pokedaisy.app.companion.FoldMode) {
            Prefs(this@PokeDaisyActivity).foldMode = mode
            runOnUiThread { if (::sidePanel.isInitialized) syncSingleScreen(singleScreen) }
        }
        override val tabletopControlsBottom: Boolean?
            get() = Prefs(this@PokeDaisyActivity).let { p -> if (p.foldSeen && secondScreen() == null && p.foldLayout) p.tabletopControlsBottom else null }
        override fun setTabletopControlsBottom(on: Boolean) {
            Prefs(this@PokeDaisyActivity).tabletopControlsBottom = on
            runOnUiThread {
                if (::portraitPanel.isInitialized) portraitPanel.refresh()
                if (::sidePanel.isInitialized) syncSingleScreen(singleScreen)
            }
        }
        override val touchSkins get() = skinStore.list()
        override fun touchPreviewShot() = newestStateShot()
        override fun editTouchLayout() = runOnUiThread { openTouchEditor() }
        override val editHudLayout: (() -> Unit)? get() = { runOnUiThread { openHudEditor() } }
        // A Game Boy game's HUD follows pk_wide_gb.c's scene, which only a cart with an EXPAND row has (engine.gbSceneGame).
        override val fieldHudNotHere get() = romIsGameBoy && wideGame == WideScreen.OFF
        override val customize: (() -> Unit)? get() = { runOnUiThread { openCustomize() } }
        override val touchRevision get() = touchRev.intValue
        override val touchControlsShown get() = ::touchControls.isInitialized && touchControls.visibility == View.VISIBLE
        override fun gbaControlBindings() = gameBindings.gameButtons()
        override val keyCapture get() = this@PokeDaisyActivity.keyCapture
        override fun setGbaControlBinding(btn: GbaControls.Btn, keyName: String) {
            gameBindings.setGameButton(btn, keyName)
        }
        override fun clearGbaControlBinding(btn: GbaControls.Btn) {
            gameBindings.clearGameButton(btn)
        }
        override fun resetGbaControls() = gameBindings.resetGameButtons()
        override fun resetHotkeys() = gameBindings.resetHotkeys()
        override val buttonGroup get() = if (romIsNds) GbaControls.Group.DS else GbaControls.Group.GBA
        override val hotkeysEnabled get() = hotkeysOn
        override fun setHotkeysEnabled(on: Boolean) {
            stored.setHotkeysEnabled(on)
            setHotkeysOn(on)
        }
        override fun hotkeyBindings() = gameBindings.hotkeys()
        override fun setHotkeyBinding(action: Hotkeys.Action, keyNames: List<String>?, takeFrom: List<Hotkeys.Action>) {
            gameBindings.setHotkey(action, keyNames, takeFrom)
        }
        override fun restartGame() = this@PokeDaisyActivity.restartGame()
        override fun closeGame() {
            exitGame()   // drives the normal onPause()/onStop() lifecycle, which already suspends+saves
        }
        override fun openDiscord() {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(com.pokedaisy.app.companion.Discord.URL))) }
        }
        override fun openUrl(url: String) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }
        override val canCloseCompanion get() = secondScreen() != null
        override fun closeCompanion() {
            runOnUiThread {
                val target = secondScreen()
                val swap = target != null && Screens.swapped(this@PokeDaisyActivity, Prefs(this@PokeDaisyActivity), target) && !debugMirror && !romIsNds
                this@PokeDaisyActivity.companionClosed = true
                syncPresentation()
                // Swapped, the companion is this activity's screen (the main one): the game moves to the second
                // screen as this activity's own content, its touch and keys its own, and the main screen is free.
                if (swap && target != null) moveToDisplay(target.displayId)
                showHud(com.pokedaisy.app.companion.i18n.tr("Companion closed. Press BACK to bring it back."))
            }
        }
        override val companionClosed get() = companionOverGame.value
        override fun openCompanion() = runOnUiThread { reopenCompanion() }
        override val gameVolume get() = GameVolume.percent
        override fun setGameVolume(percent: Int) = this@PokeDaisyActivity.setGameVolume(percent, GameVolume.muted)
        override val gameMuted get() = GameVolume.muted
        override fun setGameMuted(on: Boolean) = this@PokeDaisyActivity.setGameVolume(GameVolume.percent, on)
        override val clickSound get() = clickSoundOn
        override fun setClickSound(on: Boolean) {
            stored.setClickSound(on)
            clickSoundOn = on
        }
        override fun setStatusBar(on: Boolean) {
            stored.setStatusBar(on)
            runOnUiThread { syncGameScreen() }
        }
        override val fieldHud get() = Prefs(this@PokeDaisyActivity).fieldHud
        override fun setFieldHud(on: Boolean) {
            stored.setFieldHud(on)
            runOnUiThread { syncGameScreen() }
        }
        override val hideBattleMenu get() = if (secondScreen() != null && battleMenuHideSupported()) Prefs(this@PokeDaisyActivity).hideBattleMenu else null
        override fun setHideBattleMenu(on: Boolean) {
            Prefs(this@PokeDaisyActivity).hideBattleMenu = on
            syncBattleMenuHide()
        }
        override val dialogueFont get() = if (com.pokedaisy.app.companion.FlaggedFeatures.accessibility) Prefs(this@PokeDaisyActivity).dialogueFont else null
        override val dialogueFontSupported get() = view.dialogue != null || view.screenText != null
        override fun setDialogueFont(font: com.pokedaisy.app.companion.GameFont) {
            Prefs(this@PokeDaisyActivity).dialogueFont = font
            runOnUiThread { syncGameScreen() }
        }
        override val textColorPrefs get() = if (com.pokedaisy.app.companion.FlaggedFeatures.accessibility) Prefs(this@PokeDaisyActivity) else null
        override fun textColorsChanged() { runOnUiThread { syncGameScreen() } }
        override val voice get() = this@PokeDaisyActivity.voice.takeIf { com.pokedaisy.app.companion.FlaggedFeatures.accessibility }
        override val readAloudSupported get() = readAloudWorks
        override val battleButtons get() = Prefs(this@PokeDaisyActivity).battleButtons
        override fun setBattleButtons(on: Boolean) {
            stored.setBattleButtons(on)
            runOnUiThread { syncGameScreen() }
        }
        override val fieldHudStyle get() = Prefs(this@PokeDaisyActivity).fieldHudStyle
        override fun setFieldHudStyle(style: com.pokedaisy.app.companion.FieldHudStyle) {
            stored.setFieldHudStyle(style)
            runOnUiThread { syncGameScreen() }
        }
        override fun setQuickMenuActions(actions: Set<com.pokedaisy.app.companion.QuickAction>) {
            stored.setQuickMenuActions(actions)
            quickShown.value = actions
        }
        override fun setShowPerformance(on: Boolean) {
            stored.setShowPerformance(on)
            runOnUiThread { syncGameScreen() }
        }
        override fun setShowSpeed(on: Boolean) {
            stored.setShowSpeed(on)
            runOnUiThread { syncGameScreen() }
        }
        override val raProxy get() = com.pokedaisy.app.achievements.RaOfflineProxy.choice.value
        override fun setRaProxy(on: Boolean) = com.pokedaisy.app.achievements.RaOfflineProxy.set(this@PokeDaisyActivity, on)
        override fun setStatusBarOnCompanion(on: Boolean) {
            stored.setStatusBarOnCompanion(on)
            runOnUiThread { syncGameScreen() }
        }
        override fun setGameAspect(aspect: com.pokedaisy.app.companion.GameAspect) {
            if (aspect == com.pokedaisy.app.companion.GameAspect.WIDE) com.pokedaisy.app.companion.FeatureTips.used(TipId.EXPAND)
            stored.setGameAspect(aspect)
        }
        override val wideSupported get() = romIs3ds || wideGame != WideScreen.OFF
        override val expandExtras get() = !romIs3ds
        override val pictureBadge get() = if (romIs3ds) com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.N3DS_EXPAND) else null
        // SETTINGS > QUICK MENU lists only what this game's menu can show (GitHub #1086: HEAL switched on in Emerald
        // Seaglass, which has no POKéMON CENTER call, and no tile). FLASH comes and goes with the party, so it stays.
        override val quickMenuSupportedActions: Set<com.pokedaisy.app.companion.QuickAction>
            get() = com.pokedaisy.app.companion.QuickAction.entries.filterTo(LinkedHashSet()) {
                it == com.pokedaisy.app.companion.QuickAction.FLASH || quickActions.offered(it)
            }
        override val lookAround get() = Prefs(this@PokeDaisyActivity).lookAround
        override fun setLookAround(on: Boolean) {
            Prefs(this@PokeDaisyActivity).lookAround = on
            view.camera.lookAround = on
        }
        override fun feelVibration(level: Int) = TouchHaptics.buzz(this@PokeDaisyActivity, level)
        override val zoomSteps get() = view.camera.zoomFactors()
        override val zoomLevel get() = view.camera.level
        override fun setZoomLevel(level: Int) { runOnUiThread { zoomTo(level) } }
        override val expandZoomOnText get() = Prefs(this@PokeDaisyActivity).expandZoomOnText
        override fun setExpandZoomOnText(on: Boolean) {
            Prefs(this@PokeDaisyActivity).expandZoomOnText = on
            view.camera.zoomOnText = on
        }
        override val expandMenusOffered get() = true
        override val expandMenus get() = Prefs(this@PokeDaisyActivity).expandMenus
        override fun setExpandMenus(on: Boolean) {
            Prefs(this@PokeDaisyActivity).expandMenus = on
            MgbaCore.pkWideMenuWide(on)
        }
        override val autoZoomScreens get() = !romIsNds   // a DS game has no per-screen read here: the one text row
        override val autoZoomText get() = Prefs(this@PokeDaisyActivity).expandZoomText
        override val autoZoomMenu get() = Prefs(this@PokeDaisyActivity).expandZoomMenu
        override val autoZoomBattle get() = Prefs(this@PokeDaisyActivity).expandZoomBattle
        override val autoZoomOther get() = Prefs(this@PokeDaisyActivity).expandZoomOther
        override fun setAutoZoomText(v: AutoZoomMode) { Prefs(this@PokeDaisyActivity).expandZoomText = v; view.camera.autoZoomText = v }
        override fun setAutoZoomMenu(v: AutoZoomMode) { Prefs(this@PokeDaisyActivity).expandZoomMenu = v; view.camera.autoZoomMenu = v }
        override fun setAutoZoomBattle(v: AutoZoomMode) { Prefs(this@PokeDaisyActivity).expandZoomBattle = v; view.camera.autoZoomBattle = v }
        override fun setAutoZoomOther(v: AutoZoomMode) { Prefs(this@PokeDaisyActivity).expandZoomOther = v; view.camera.autoZoomOther = v }
        override val expandOffer get() = expandOfferUp.value
        override fun answerExpandOffer(turnOn: Boolean) {
            val prefs = Prefs(this@PokeDaisyActivity)
            // Either answer settles both offers: the Library's too (never asked twice).
            prefs.expandGameOfferSeen = true
            prefs.expandIntroSeen = true
            expandOfferUp.value = false
            if (turnOn) setGameAspect(com.pokedaisy.app.companion.GameAspect.WIDE)
        }
        override val showsTips get() = tipsOnCompanion.value
        override fun tipKeys(tip: TipId) = this@PokeDaisyActivity.tipKeys(tip)
        override fun tryTip(tip: TipId) = this@PokeDaisyActivity.tryTip(tip)
        override val overlayChoices get() = com.pokedaisy.app.overlay.overlayChoices(overlayStore).map { (c, label) -> c.key to label }
        override val overlay get() = Prefs(this@PokeDaisyActivity).overlay
        override val overlayOff get() = this@PokeDaisyActivity.overlayOff(stage.viewport)
        override fun setOverlay(key: String) {
            Prefs(this@PokeDaisyActivity).overlay = key
            runOnUiThread { syncGameScreen() }
        }
        override val smoothingAvailable get() = GlCaps.gles3(this@PokeDaisyActivity)
        override fun setLightCompanion(mode: com.pokedaisy.app.companion.LightCompanionMode) {
            com.pokedaisy.app.companion.LightCompanion.mode = mode
            Prefs(this@PokeDaisyActivity).lightCompanion = mode.id
            runOnUiThread { syncGameScreen() }
        }
        // The display itself, not `presentation != null`: a swap composes the companion
        // here before the new presentation is assigned, and the remembered rows then lost
        // SWAP SCREENS until the page was rebuilt.
        override val hasSecondScreen get() = Screens.second(this@PokeDaisyActivity) != null
        override val singleScreen get() = Prefs(this@PokeDaisyActivity).singleScreen
        override val gameRotation get() = if (secondScreen() == null && !debugMirror) Prefs(this@PokeDaisyActivity).gameRotation else null
        override fun setGameRotation(rotation: com.pokedaisy.app.companion.GameRotation) {
            Prefs(this@PokeDaisyActivity).gameRotation = rotation
            runOnUiThread { syncOrientation(secondScreen() != null) }
        }
        override fun setSingleScreen(on: Boolean) {
            Prefs(this@PokeDaisyActivity).singleScreen = on
            // Off again: the companion that comes back on the second screen opens on SETTINGS, on this row.
            companionStartTab = "SETTINGS"
            companionStartRow = "SINGLE SCREEN"
            runOnUiThread {
                syncPresentation()
                // On: the companion leaves the second screen; it opens over the game, so it doesn't just vanish.
                if (on && ::sidePanel.isInitialized && sidePanel.enabled) sidePanel.openPanel()
            }
        }
        override val swapScreens get() = Screens.swapped(this@PokeDaisyActivity, Prefs(this@PokeDaisyActivity))
        override val portraitUnderGame get() =
            if (::portraitPanel.isInitialized && portraitPanel.enabled && !portraitPanel.tabletop) Prefs(this@PokeDaisyActivity).portraitCompanionUnderGame else null
        override val uprightUnderGame get() =
            if (secondScreen() == null) Prefs(this@PokeDaisyActivity).portraitCompanionUnderGame else null
        override fun setPortraitUnderGame(on: Boolean) {
            Prefs(this@PokeDaisyActivity).portraitCompanionUnderGame = on
            runOnUiThread { portraitPanel.refresh(); syncTouchControls() }
        }
        override val companionWindow get() =
            if (::sidePanel.isInitialized && sidePanel.enabled) Prefs(this@PokeDaisyActivity).companionWindow else null
        override fun setCompanionWindow(on: Boolean) {
            Prefs(this@PokeDaisyActivity).companionWindow = on
            runOnUiThread { sidePanel.setWindow(on) }
        }
        // The side panel's edge tab / HUD button, or a DS / 3DS game's switch (the second display, the upright pane).
        override val companionButton get() =
            if (::sidePanel.isInitialized && sidePanel.enabled || dsBottom != null || dsOneScreen.value) Prefs(this@PokeDaisyActivity).companionButton else null
        override val companionButtonChoices get() =
            // (picked in a DS game, it's still listed in the others: the picker marks the current choice)
            com.pokedaisy.app.companion.CompanionButton.entries.filter {
                it != com.pokedaisy.app.companion.CompanionButton.BOTTOM_SCREEN_ONLY || romIsNds || romIs3ds || it == companionButton
            }
        override fun setCompanionButton(value: com.pokedaisy.app.companion.CompanionButton) {
            Prefs(this@PokeDaisyActivity).companionButton = value
            runOnUiThread { applyCompanionButton(value) }
        }
        override fun setSwapScreens(on: Boolean) {
            Screens.setSwapped(this@PokeDaisyActivity, Prefs(this@PokeDaisyActivity), on)
            // The companion that asked moves screens: it comes back on SETTINGS, on SWAP SCREENS.
            companionStartTab = "SETTINGS"
            companionStartRow = "SWAP SCREENS"
            runOnUiThread { syncPresentation() }
        }
        override fun setHintsOnGame(on: Boolean) {
            stored.setHintsOnGame(on)
            hintsOnGameOn.value = on
        }
        override fun setShowHints(on: Boolean) {
            stored.setShowHints(on)
            battleHints.value = Prefs(this@PokeDaisyActivity).let { it.showHints && it.battleInfo }
        }

        override fun setDarkMode(v: Int) { Prefs(this@PokeDaisyActivity).darkMode = v }
        override fun setAppFont(v: Int) { Prefs(this@PokeDaisyActivity).appFont = v }
        override fun setAppTheme(id: Int) {
            com.pokedaisy.app.companion.ui.theme.pickTheme(com.pokedaisy.app.companion.ui.theme.themeById(id))
        }
        override fun setBattleInfo(on: Boolean) {
            stored.setBattleInfo(on)
            battleHints.value = Prefs(this@PokeDaisyActivity).let { it.showHints && it.battleInfo }
        }
        override fun setRaIcons(on: Boolean) {
            stored.setRaIcons(on)
            com.pokedaisy.app.companion.ui.AchievementIcons.shown = on
        }
        override val battleStyle get() = this@PokeDaisyActivity.battleStyle.value
        override fun setBattleStyle(style: com.pokedaisy.app.companion.BattleStyle) {
            stored.setBattleStyle(style)
            this@PokeDaisyActivity.battleStyle.value = style
        }
        override val builtInCheats get(): List<Pair<com.pokedaisy.app.companion.data.BuiltInCheats.Kind, Boolean>> {
            val kinds = builtInCheatKinds()
            if (kinds.isEmpty()) return emptyList()
            val on = Prefs(this@PokeDaisyActivity).builtInCheatsFor(romKey)
            return kinds.map { it to (it.name in on) }
        }
        override fun setBuiltInCheat(kind: com.pokedaisy.app.companion.data.BuiltInCheats.Kind, on: Boolean) {
            if (coopRefuses() || romKey.isEmpty()) return
            if (coopCheatsRefuse(on)) return
            val p = Prefs(this@PokeDaisyActivity)
            p.setBuiltInCheats(romKey, p.builtInCheatsFor(romKey).let { if (on) it + kind.name else it - kind.name })
            syncCheats()
        }
        override val cheats get() = gameCheats()?.list.orEmpty()
        override val cheatsBadge get() = if (romIs3ds) com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.N3DS_CHEATS) else null
        override fun setCheatsEnabled(on: Boolean) {
            if (coopRefuses()) return
            if (coopCheatsRefuse(on)) return
            stored.setCheatsEnabled(on)
            syncCheats()
        }
        override fun setCheatEnabled(index: Int, on: Boolean) {
            if (coopRefuses()) return
            if (coopCheatsRefuse(on)) return
            gameCheats()?.setEnabled(index, on)
        }
        // The game's own name as the library has it: the engine's family read Pokemon Diamond as Platinum and every
        // HeartGold hack as HeartGold (Discord, 2026-12-05).
        override val gameName get() = romBlocked?.title ?: libraryTitle ?: com.pokedaisy.app.companion.data.activeGame.displayName()
        override val gameBlocked get() = romBlocked != null
        // SETTINGS FOR: this game's own settings (GameSettings.kt). Made only here, never in the top screen's Settings.
        override val gameSettings get() = gameSettingsKey?.takeIf { com.pokedaisy.app.companion.FlaggedFeatures.gameSettings }?.let {
            ownSettings.control { runOnUiThread { reapplyGameSettings() } }
        }
        override val romFileName get() = rom?.name ?: "(none)"
        override val coopEnabled get() = coopOn
        override val coopState get() = com.pokedaisy.app.companion.coop.CoopSession.link.state.value
        override val coopLock get() = coopLockState.value?.ui?.value
        override val coopLockActions get() = coopLockState.value
        override val coopProposalHere get() = secondScreen() != null
        override val coopJoinPrompt: @androidx.compose.runtime.Composable () -> Unit = {
            coopOverlay.join?.let { j -> com.pokedaisy.app.companion.ui.CoopJoinPrompt(j, onJoin = coopOverlay.onJoin, onDecline = coopOverlay.onDecline) }
        }
        override val coopSpeed get() = coopSpeedRunner.speed.value?.ui?.value
        override val coopSpeedActions get() = coopSpeedRunner.speed.value
        override val coopSpeedRules get() = ::engine.isInitialized && engine.sharedSpeed != null
        override fun openCoopSpeedPicker() {
            coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_FF, true)
        }
        override val coopPairs get() = com.pokedaisy.app.companion.coop.CoopSession.pairsList(this@PokeDaisyActivity)
        override val coopRelayValue get() = Prefs(this@PokeDaisyActivity).let {
            com.pokedaisy.app.companion.coop.CoopRelay.rowValue(it.coopRelayUrl, BuildConfig.COOP_RELAY_URL)
        }
        override val coopRelayOnly get() = Prefs(this@PokeDaisyActivity).coopRelayOnly
        override var coopNearbyRange: Int
            get() = Prefs(this@PokeDaisyActivity).coopNearbyRange
            set(v) { Prefs(this@PokeDaisyActivity).coopNearbyRange = v }
        override fun setCoopRelayOnly(on: Boolean) {
            val prefs = Prefs(this@PokeDaisyActivity)
            CoopSession.bind(this@PokeDaisyActivity, prefs).changeRelay { prefs.coopRelayOnly = on }
        }
        override fun coopUnpair(save: com.pokedaisy.app.companion.coop.CoopSaveId) =
            com.pokedaisy.app.companion.coop.CoopSession.unpair(this@PokeDaisyActivity, save)
        }
    }

    /** Reverses [Hotkeys.keyName] — "BUTTON_A"/"Z"/etc. back to a keyCode, for the companion's GAME BUTTONS
     * (its capture hands over key names, see [CompanionSettings]). */
    private fun keyCodeForName(name: String): Int? {
        val code = KeyEvent.keyCodeFromString("KEYCODE_$name")
        return code.takeIf { it != KeyEvent.KEYCODE_UNKNOWN }
    }

    private val hideHud = Runnable { hudMessage.value = null }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) { invalidateSecondScreen(); syncPresentation() }
        override fun onDisplayRemoved(displayId: Int) { invalidateSecondScreen(); syncPresentation() }
        override fun onDisplayChanged(displayId: Int) { invalidateSecondScreen(); syncPresentation() }
    }
    /** FeatureFlags.coop, read at create (the settings screen asks for it often). */
    private var coopOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SaveStates.openGames.incrementAndGet()
        FeatureFlags.applyBatches(this)
        coopOn = FeatureFlags.coop(this)
        RomFolder.useBestEffortStore(this)
        BestEffortShare.flush(this)   // a shared match that couldn't go out last time
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        goImmersive()
        RetroAchievements.init(this)
        RetroAchievements.onUnlockSound = { unlockSound?.play() }
        AchievementBadges.dir = cacheDir.toOkioPath() / "ra-badges"
        AchievementBadges.download = ::downloadBadge
        // A popup goes to the companion the player can see, else over the game (a DS game's touch screen hides it: #500).
        com.pokedaisy.app.companion.ui.AchievementPopupRoute.shownProbe = {
            val v = androidx.compose.ui.platform.LocalView.current
            remember(v) { { v.isShown } }
        }
        lookGender.launch { telemetry.snapshot.collect { lookSession.observe(it) } }
        // FOLLOWER on Crystal: the party lead's icon, from the cart's first scan (Gen2Art), which may land after the party read.
        lookGender.launch {
            com.pokedaisy.app.companion.data.RomArt.updates.collect {
                if (romIsGameBoy) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { applyGbFollower() }
            }
        }
        lookGender.launch {
            telemetry.snapshot.collect { snap ->
                if (!romIsGameBoy) return@collect
                val lead = snap.party.firstOrNull { m -> !m.isEgg }?.species?.takeIf { it in 1..251 }
                if (lead == gbFollowerLead) return@collect
                gbFollowerLead = lead
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { applyGbFollower() }
            }
        }
        // Two screens, a DS game: its battle's bag / party is on the touch screen, under the companion.
        lookGender.launch { telemetry.snapshot.collect { snap -> if (!romIs3ds) syncDsBottomForBattle(snap.battleInputState) } }
        // The prompts come and go between samples that change nothing the snapshot holds, so the field read is polled too.
        lookGender.launch {
            while (true) {
                // Only a DS game needs it; anything else looks again in a second.
                if (romIsNds && (dsBottom != null || dsOneScreen.value)) {
                    kotlinx.coroutines.delay(100)
                    syncDsBottomForBattle(telemetry.snapshot.value.battleInputState)
                } else kotlinx.coroutines.delay(1000)
            }
        }
        // HIDE BATTLE MENU follows the game being detected, the companion and the second screen.
        lookGender.launch {
            while (true) {
                // HIDE BATTLE MENU follows the game being detected, the companion closed / reopened, a second screen.
                syncBattleMenuHide()
                kotlinx.coroutines.delay(500)
            }
        }
        Prefs(this).let { com.pokedaisy.app.companion.FeatureTips.init(it.tipStore, it.tips) }
        gameTips.attach()

        // Debug-only mirror of the companion UI onto the main display, for
        // Claude's own testing use (screenshotting/tapping over adb): the
        // Thor's second screen (where this normally lives, via
        // DualScreenPresentation) can't be screencap'd - FLAG_SECURE is set at
        // the hardware/display-device level for that panel specifically,
        // confirmed via `dumpsys display` (not something this app requests;
        // there is no FLAG_SECURE call anywhere in this codebase). The main
        // display doesn't have that restriction, so mirroring here makes the
        // companion UI screenshot-able.
        //
        // Gated on a marker file, not just BuildConfig.DEBUG, so a debug build
        // installed for actual play still looks like a normal single-screen
        // app - `adb shell touch <files-dir>/debug_mirror` turns it on,
        // deleting that file turns it back off; nothing the user has to do
        // either way. Never present in a release build regardless.
        debugMirror = isDebugMirrorEnabled()

        view = EmulatorView(this)
        // Focusable, so a DS battle's menu can give it the focus ([dsBattleTakes]: no D-pad press lost to touch mode).
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        // Out of touch mode (a controller's buttons) Android draws its default focus highlight over a focused view: the
        // whole game washed out by a ~30% white (black read 77 grey).
        view.defaultFocusHighlightEnabled = false
        view.setOnTouchListener(::mainStylus)
        view.holdFrame = { ::engine.isInitialized && engine.holdFrame }
        // 1x frames follow the game screen's refresh (EmulatorEngine.onVsync).
        view.onVsync = { if (::engine.isInitialized) engine.onVsync() else 0L }
        // SHADERS on the companion: its grid at the game's own pixel size, so both screens match.
        view.onGamePixel = CompanionColors::setCell
        // The HUD keeps to the game's picture (ORIGINAL / STRETCH / an overlay); EXPAND = the whole view.
        // DS LAYOUT lays the HUD over the whole area, the game's box somewhere in it: its rects move with the box.
        view.onGameRect = { r ->
            val (dx, dy) = if (::stage.isInitialized) stage.viewport.dsGameOffset else 0 to 0
            // (A DS layout: the game's box, even where it starts at the area's corner - LARGE + SMALL's game is at 0, 0 and
            // the HUD spread over its touch screen.)
            val ds = ::stage.isInitialized && stage.viewport.dsArrange != null
            dsHudClear.value = if (ds) stage.viewport.dsTouchOverGame else 0f
            hudDsRoom.value = if (ds) stage.viewport.dsRoom?.let { androidx.compose.ui.geometry.Rect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) } else null
            hudDsTouch.value = if (ds) stage.viewport.dsTouchBox?.let { androidx.compose.ui.geometry.Rect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) } else null
            hudWings.value = ::stage.isInitialized && stage.viewport.wingsPlaced
            // Over the wings (controlsOnTop) or a DS game's touch screen: a tap on no button reaches what's under them.
            if (::touchControls.isInitialized) touchControls.passMisses = ds || hudWings.value || romPlaysLower
            hudFrame.value = r?.let { androidx.compose.ui.geometry.Rect(it.left + dx, it.top + dy, it.right + dx, it.bottom + dy) }
                ?: if (ds || dx != 0 || dy != 0) androidx.compose.ui.geometry.Rect(dx.toFloat(), dy.toFloat(), (dx + view.width).toFloat(), (dy + view.height).toFloat()) else null
        }
        // BATTLE BUTTONS keep right of the GBA's own picture (EXPAND's battle included).
        view.onCoreRect = { r ->
            val (dx, dy) = if (::stage.isInitialized) stage.viewport.dsGameOffset else 0 to 0
            coreFrame.value = androidx.compose.ui.geometry.Rect(r.left + dx, r.top + dy, r.right + dx, r.bottom + dy)
            coreWideView.value = if (view.wide) androidx.compose.ui.geometry.Rect(dx.toFloat(), dy.toFloat(), (dx + view.width).toFloat(), (dy + view.height).toFloat()) else null
        }
        if (debugMirror) view.setZOrderMediaOverlay(true) // see EmulatorView's z-order note
        touchControls = TouchControlsView(this).apply {
            onMask = ::onPadKeys
            onStick = { x, y -> input.setTouchStick(x, y) }
            onAction = ::onTouchAction
            inputAllowed = ::touchWindowsAllowed
            onPlaced = { syncHudClear() }
            visibility = View.GONE
        }
        statusBar = buildStatusBar()
        buildDsStageViews()
        n3dsDim = View(this).apply {
            setBackgroundColor(0x99000000.toInt())
            visibility = View.GONE
            setOnClickListener { if (!n3dsBattleScreenUp) setN3dsFloating(false) }
        }
        val root = GameScreenView(this, view, statusBar).apply {
            setBackgroundColor(Color.BLACK)
            viewport.gameDim = n3dsDim
            viewport.addView(n3dsDim, FrameLayout.LayoutParams(-1, -1))
        }
        stage = root
        // Compose on the stage runs on its own recomposer, for this activity's life (see stageRecomposer).
        root.compositionContext = stageRecomposer
        setContentView(root)
        // Compose's window-level recomposer looks for a ViewTreeLifecycleOwner
        // starting from the window's root view, not just the individual
        // ComposeViews added above (the status bar, the debug mirror) -
        // DualScreenPresentation doesn't need this because its ComposeView
        // *is* the Presentation's own content root; here it's nested inside
        // this Activity's own (plain, non-Compose) root, so the root itself
        // needs the owner too.
        val owner = ComposeHostOwner().apply { create(); resume() }.also { stageOwner = it }
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        root.setViewTreeViewModelStoreOwner(owner)
        // Its panel and tabs above the FIELD HUD (which sits above the touch controls).
        // A DS game's touch screen is on the stage held sideways (DS LAYOUT), so the panel is the companion alone.
        sidePanel = SidePanel(root, Prefs(this), panelBack, panelKeys, playClick, onWindow = ::onCompanionWindow, companion = {
            val snap = rememberCompanionSnapshot(com.pokedaisy.app.companion.ui.LocalCompanionVisible.current)
            CompanionScreen(snap, stateSlots, companionSettings, battleInput, back = panelBack, keys = panelKeys, clickSound = playClick, achievements = RetroAchievements, statusBar = companionStatusBar, itemUse = itemUse, fly = flyAction, askForSupport = askForSupport, gamePick = gamePick, shareBestEffort = shareBestEffort, quickActions = quickActions)
        })
        portraitPanel = PortraitPanel(root, Prefs(this), portraitBack) {
            dsOrCompanion {
                val snap = rememberCompanionSnapshot(com.pokedaisy.app.companion.ui.LocalCompanionVisible.current)
                CompanionFocusHost(bottomFocus.value, bottomKeys) {
                    CompanionScreen(snap, stateSlots, companionSettings, battleInput, back = portraitBack, keys = bottomKeys, clickSound = playClick, achievements = RetroAchievements, statusBar = companionStatusBar, itemUse = itemUse, fly = flyAction, askForSupport = askForSupport, gamePick = gamePick, shareBestEffort = shareBestEffort, quickActions = quickActions)
                }
            }
        }
        root.onCompanionHidden = { setBottomFocus(false) }
        // Moving either region (e.g. toggling tabletop controls above / below the hinge, or EXPAND resizing the game)
        // can change whether the touch controls overlap the HUD even when the controls keep the same size.
        var lastHudBounds = androidx.compose.ui.geometry.Rect.Zero
        var lastTouchBounds = androidx.compose.ui.geometry.Rect.Zero
        root.install(touchControls, dsBackdropView, dsTouchView, playClick,
            underlay = { DsWindowContent() }, gameOverlay = { FieldHudContent() },
            screenOverlay = { PerformanceContent() },
            editorOverlay = { touchEditor.Content() },
            pictureOverlay = { if (keyCaptureShown) com.pokedaisy.app.companion.ui.KeyCapturePopup(keyCapture) },
            message = { hudMessage.value?.let { com.pokedaisy.app.companion.ui.AppMessage(it, overGame = true, tone = hudTone.value) } },
            onPicture = {
                fieldHudBounds = it
                val controls = root.frames?.controls ?: androidx.compose.ui.geometry.Rect.Zero
                if (it != lastHudBounds || controls != lastTouchBounds) {
                    lastHudBounds = it
                    lastTouchBounds = controls
                    androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { syncHudClear() }
                }
            },
            // WINGS' panels fill the sides where the buttons are: the buttons above them (a 1.7.1-beta.1 report: on a
            // Galaxy, whose touch input windows are off, the wings took every tap and only a controller played). Not while
            // the HUD has something open over the game (a summary, the bag, the quick menu, a battle list): that stays on top.
            controlsOnTop = { hudWings.value && !hudPanelOpen.value && !quickMenu.open && !battlePicking.value })
        touchControls.inputExclusions = root::inputExclusions
        // SIDE BARS: behind everything in the game's area, the game's surface showing through its picture.
        sideBarsView = ComposeView(this).apply {
            setContent {
                val bars = com.pokedaisy.app.companion.ui.theme.CustomLook.bars
                if (bars != null && !dsBarsOwn.value) com.pokedaisy.app.companion.ui.SideBarsFill(bars, barsRect.value)
            }
        }
        root.viewport.sideBars = sideBarsView
        root.viewport.addView(sideBarsView, 0, FrameLayout.LayoutParams(-1, -1))
        root.viewport.onContent = { r ->
            val v = androidx.compose.ui.geometry.Rect(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat())
            if (barsRect.value != v) barsRect.value = v
        }
        if (debugMirror) {
            root.reserveRendererRight(dp(DEBUG_MIRROR_WIDTH_DP))
            root.addView(buildDebugCompanionMirror(), debugMirrorLayoutParams())
        }
        // Two screens: the game stays on the landscape top one. One screen (a phone): it turns
        // with the device (the user's rotation setting), the companion under the game upright.
        syncOrientation(secondScreen() != null)
        syncGameScreen()

        reloadHotkeys()
        // L2 / R2 are TOUCH SCREEN / DS LAYOUT's in a DS game on one screen, SPEED CYCLE / FF HOLD's elsewhere.
        Hotkeys.dsActive = { a ->
            when (a) {
                Hotkeys.Action.TOUCH_SCREEN -> dsFloats.value || n3dsFloats
                Hotkeys.Action.DS_LAYOUT -> dsStageOn
                else -> false
            }
        }
        // A DS game keeps its X / Y, which a device with no L3 / R3 gives the QUICK MENU / COMPANION elsewhere.
        Hotkeys.dsOwnKeys = { if (romIsNds) input.dsOwnKeys() else emptySet() }
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        inputManager = getSystemService(Context.INPUT_SERVICE) as android.hardware.input.InputManager

        rom = resolveRom(intent)
        val r = rom
        if (r == null) {
            toastNoRom()
            return
        }
        fromFrontend = intent?.getBooleanExtra(EXTRA_FROM_FRONTEND, false) ?: false
        pendingFixtureDump = intent?.getStringExtra(EXTRA_DUMP_FIXTURE)?.let { File(it).apply { mkdirs() } }
        forceFixtureDump = intent?.getBooleanExtra(EXTRA_DUMP_FIXTURE_FORCE, false) ?: false
        showStartCover(r)
        loadRom(r)
    }

    /** The game's name and a spinner over its screen until it draws ([GameStartCover]). */
    private val startCover by lazy { GameStartCover(this) }

    /** The running game's library name (the status bar's), taken as it starts: off composition, which reads [gameName]. */
    @Volatile private var libraryTitle: String? = null

    private fun showStartCover(romFile: File?) {
        val name = romFile?.let { runCatching { GameTitles.label(this, Prefs(this), it) }.getOrNull() }
        libraryTitle = name?.takeIf { it.isNotBlank() }
        startCover.show(name, romFile) { gameFrames() }
    }

    /** Frames the running game has drawn: the 3DS core's, else the engine's. */
    private fun gameFrames(): Long = when {
        n3ds != null -> runCatching { com.pokedaisy.app.n3ds.N3dsNative.frames() }.getOrDefault(0L)
        ::engine.isInitialized -> engine.framesRun
        else -> 0L
    }

    /**
     * Everything tied to the loaded ROM: its savestates, FF music, art, menu
     * watchers and the emulator engine. From onCreate, and again from
     * onNewIntent when a frontend opens a different game while this one is
     * alive - the activity is always paused before a new intent, so the old
     * engine has already stopped (and suspended its game) by then.
     */
    /** The next [startGame] is this ROM's launch (not a return from HOME): RESUME GAMES decides. */
    private var freshLaunch = true

    private var catchGames: AndroidCatchGames? = null

    private fun loadRom(romFile: File) {
        if (::engine.isInitialized) engine.playback.close()
        endN3ds(resume = true)
        if (com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS.contains(romFile.extension.lowercase()) && FeatureFlags.n3ds()) {
            lookSession.clear()
            load3ds(romFile, launch = true)
            return
        }
        if (!recoverSaveTrade(romFile)) { finish(); return }
        freshLaunch = true
        // An archive unpacks once (cached after) - ~0.5 s for 32 MiB, on the black screen. One with no game in it (a PC
        // fan game's zip) is said so, not played: read as the ROM it threw on its CRC and closed the app (Crashlytics,
        // 1.6.0: "No GBA ROM in Pokemon Uranium.zip").
        val r = RomArchive.playable(romFile, cacheDir) ?: run {
            Log.w("pokedaisy", "no game in ${romFile.name}")
            val why = if (RomArchive.tooBigToUnpack(romFile)) tr("{0} takes too much memory to unpack here. Unpack it on a computer first.", romFile.name)
                else tr("No GBA ROM in {0}", romFile.name)
            Toast.makeText(this, why, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        // A file Android won't let the app read (copied into its folder by another app, under that one's ownership): said
        // so, where reading it for its CRC below closed the app (Crashlytics, 1.7.1: EACCES).
        if (runCatching { r.inputStream().use { it.read() } }.isFailure) {
            Log.w("pokedaisy", "can't read ${r.name}")
            Toast.makeText(this, tr("Can't read the game {0}", romFile.path), Toast.LENGTH_LONG).show()
            finish()
            return
        }
        romData = r
        CrashReports.gameStarted(
            this, romFile, r,
            intent?.getStringExtra(LibraryActivity.EXTRA_LAUNCHED_FROM) ?: if (fromFrontend) "frontend" else null,
        )
        // Known already: the library / frontend launch worked it out off the UI thread (RomCrcs.prepare) - a 512 MB DS
        // cart read here froze the window past Android's 5 s. Keyed by the file played, an archive's by the archive.
        val crc = "%08x".format(RomCrcs.of(this, romFile, r))
        romKey = crc
        // Bug reports: the game, its file and the settings it starts with, in the log (Diagnostics).
        Diagnostics.gameStarted(
            this, romFile, r, crc,
            intent?.getStringExtra(LibraryActivity.EXTRA_LAUNCHED_FROM) ?: if (fromFrontend) "frontend" else "library",
        )
        FeatureFlags.applyBlocked(this)
        FeatureFlags.applyMysteryDungeon(this)
        FeatureFlags.applySaveEditorHacks(this)
        runCatching { GameKitFiles.load(this) }
        com.pokedaisy.app.companion.kits.GameKitRegistry.romCrc = crc
        com.pokedaisy.app.companion.kits.GameKitRegistry.active = null
        kitMarked = false
        // A blocked game stays blocked here even with a game kit (docs/plans/game-kits.md): EXPAND, the field reads, FLY and
        // the game-option patches all go by the app's own tables for that CRC, which the block holds back. The kit reads
        // the companion (Poller's useKit) with its own data, and nothing else.
        romBlocked = com.pokedaisy.app.companion.data.BlockedGames.forCrc(crc)
        // The DEX's ALL MY GAMES: the library's other games, and this one's own file.
        catchGames = if (romBlocked == null) AndroidCatchGames(applicationContext, romFile) else null
        com.pokedaisy.app.companion.CatchGames.source = catchGames
        if (romBlocked == null) com.pokedaisy.app.companion.WebCompanionControl.host = webHost
        RetroAchievements.setFlightAnywhere(false)
        RetroAchievements.setLevelUpUsed(false)
        states = SaveStates.of(this, crc).also { it.noteGame(GameTitles.label(this, Prefs(this), romFile)) }
        val ffMusicCache = androidFfMusicCache(AppStorage.root(this), crc, gameBoy = RomIdentity.isGameBoy(r))
        // STEADY FF music: songs rendered on their own from this ROM, in the
        // background, as the game starts them (see FfMusicRenderer).
        // The companion's button click is rendered from this ROM the same way.
        clickSound?.release()
        clickSound = GameClickSound(filesDir, crc)
        clickSoundOn = Prefs(this).clickSound
        com.pokedaisy.app.companion.ui.CompanionTweaks.load { Prefs(this).tweak(it) }
        Prefs(this).let { prefs ->
            com.pokedaisy.app.companion.FavoriteItems.load(prefs.favoriteItemsFor(crc)) { prefs.setFavoriteItemsFor(crc, it) }
            com.pokedaisy.app.companion.WildPins.load(prefs.wildPin, { prefs.wildPin = it }, prefs.wildPinKeep) { prefs.wildPinKeep = it }
            com.pokedaisy.app.companion.WildPins.setPinned(null)
            com.pokedaisy.app.companion.WildPins.dsOffered = false   // a Gen 4 / 5 cart's set once its core is known (syncDsExpShare)
            com.pokedaisy.app.companion.WildPins.host = com.pokedaisy.app.companion.WildPins.Host(::pinWild, ::unpinWild) { currentCoopPair != null }
        }
        // RetroAchievements unlocks play the game's level-up fanfare, rendered the same way.
        unlockSound?.release()
        unlockSound = GameClickSound(filesDir, crc, GameClickSound.FANFARE)
        ffMusicRenderer?.stop()
        // A Game Boy / Color game: none of the GBA ROM scans below apply (m4a music,
        // GBA art fingerprints, FireRed's region_map.c); its click is borrowed.
        val gameBoy = RomIdentity.isGameBoy(r)
        romIsGameBoy = gameBoy
        // A DS cart (melonDS, nds/pk_nds.cpp): none of the GBA scans either, and no Game Boy ones.
        val nds = RomIdentity.isNds(r)
        romIsNds = nds
        dsQuickHatch = false; dsGen4Hatch = null   // this game's own, once its core is known (syncDsExpShare)
        dsBuiltInCheats = false
        dsGen5Text = false
        if (::portraitPanel.isInitialized) portraitPanel.ds = nds
        val ndsCode = if (nds) RomIdentity.ndsGameCode(r).orEmpty() else ""
        // An encrypted DS dump stops on a white screen (no BIOS key to decrypt it): the library asks first, a frontend's
        // launch gets the reason here.
        if (nds && runCatching { RomIdentity.ndsSecureAreaEncrypted(r) }.getOrDefault(false))
            showHud(com.pokedaisy.app.companion.i18n.tr("This DS ROM is encrypted: use a decrypted copy"), millis = 8000)
        else if (nds && runCatching { RomIdentity.ndsCutShort(r) }.getOrDefault(false))
            showHud(com.pokedaisy.app.companion.i18n.tr("This DS ROM is incomplete: use a complete copy"), millis = 8000)
        dsCheatCode = ndsCode.takeIf { it.length == 4 }
        // Mystery Dungeon: Explorers (Sky C2S*, Time YFT*, Darkness YFY*): played on the DS's lower screen.
        romPmdExplorers = nds && ndsCode.take(3) in setOf("C2S", "YFT", "YFY")
        // Pokemon Conquest: that screen is the main picture here, the companion beside it.
        romPlaysLower = nds && romBlocked == null && ndsCode in com.pokedaisy.app.companion.data.Conquest.CODES
        NdsBottomFrame.takesTouch = !romPlaysLower
        runCatching { MgbaCore.pkNdsMainFirst(true) }
        romOrigin = nds && ndsCode == com.pokedaisy.app.companion.data.OriginHeartGold.CODE &&
            com.pokedaisy.app.companion.data.OriginHeartGold.matches(r.toOkioPath())
        // Retail only: the hacks that keep a retail header (and code) weren't tried with the jobs or the hooks.
        val ndsRev = RomIdentity.ndsRevision(r)
        // A game kit's DS cart (docs/plans/game-kits.md): its port row on the native side and beside the built-in ports,
        // before the core starts; the Poller reads it as that port. Cleared for every other game.
        useDsKit(if (nds && romBlocked == null) CompanionSupport.kitFor(romFile, crc) else null)
        // Boundless Black 2: its build, known, a kit's or read off the cart ([BoundlessBlack2.buildOf], a moment for a new
        // one, kept for the Poller), so the native side takes its ARM9's place and size too.
        val boundless = if (nds && romBlocked == null && ndsCode == com.pokedaisy.app.companion.data.BoundlessBlack2.CODE)
            com.pokedaisy.app.companion.data.BoundlessBlack2.buildOf(r.toOkioPath()) else null
        runCatching { MgbaCore.pkNdsKitArm9(boundless?.arm9Size?.toInt() ?: 0, boundless?.arm9Offset?.toInt() ?: 0) }
        dsCart = if (nds) com.pokedaisy.app.companion.data.DsWildRates.cartFeatures(r.toOkioPath(), ndsCode, ndsRev)
            else com.pokedaisy.app.companion.data.DsCartFeatures()
        // The cart's own rates (a hack's read from its cart in the background; the core may start first, so then here).
        dsWildRates = if (!nds) null else com.pokedaisy.app.companion.data.DsWildRates.resolver(r.toOkioPath(), ndsCode, romOrigin)
        dsItcmKeep = if (!nds) null else com.pokedaisy.app.companion.data.DsWildRates.itcmKeep(r.toOkioPath(), ndsCode)
        // OTHER VERSION: retail HeartGold / SoulSilver (US) only, both versions' tables from the generated guide data.
        dsOtherVersion = if (!nds || romOrigin || romBlocked != null || com.pokedaisy.app.companion.data.HeartfeltGold.matches(r.toOkioPath()) || com.pokedaisy.app.companion.data.HgReloaded.matches(r.toOkioPath())) null else when (ndsCode) {
            "IPKE" -> com.pokedaisy.app.companion.data.HEARTGOLD_WORLD.otherVersionSlots(com.pokedaisy.app.companion.data.SOULSILVER_WORLD)
            "IPGE" -> com.pokedaisy.app.companion.data.SOULSILVER_WORLD.otherVersionSlots(com.pokedaisy.app.companion.data.HEARTGOLD_WORLD)
            else -> null
        }?.takeIf { it.isNotEmpty() }
        input.ds = nds
        val gba = !gameBoy && !nds
        // EXPAND: the GBA games pk_wide.c knows, and Game Boy ones pk_wide_gb.c does (Yellow, Crystal); the field reads are GBA only.
        // A randomized retail cart (RandomizedRetail) goes by retail's CRC here: retail's code, maps and sprites.
        // So does a Game Boy cart the library's RANDOMIZE made (GbRandomizer): its maps are the original's.
        val tablesCrc = when {
            gba -> WideScreen.tablesCrc(r, crc)
            gameBoy && RomArchive.romSize(r) <= 0x200000 -> runCatching {
                com.pokedaisy.app.companion.data.GbRandomizer.recognise(RomArchive.readAll(r))
            }.getOrNull()?.let { "%08x".format(it.retailCrc) } ?: crc
            else -> crc
        }
        wideGame = if (nds || romBlocked != null) WideScreen.OFF else WideScreen.gameFor(tablesCrc)
        fieldGame = if (!gba || romBlocked != null) WideScreen.OFF else WideScreen.fieldGameFor(tablesCrc)
        currentGameOptions()?.resetMetadata()
        syncExpShareAchievements(false)
        runCatching { RetroAchievements.setAlwaysCatchActive(false) }
        runCatching { RetroAchievements.setMirageIslandActive(false) }
        if (::engine.isInitialized) engine.shiny.observe(null)
        syncShinyAchievements()
        gbBoxCache = null
        gbTradeCache = null
        gbSwapCache = null
        gbItemCache = null
        gbPcItemsCache = null
        gbHatchCache = null
        gbGiveCache = null
        gbBoxesBackedUp = false
        gameSaveBackedUp = false
        gbFollowerLead = null
        Prefs(this).let { p ->
            expandOfferUp.value = wideGame != WideScreen.OFF && !p.expandGameOfferSeen &&
                p.gameAspect != com.pokedaisy.app.companion.GameAspect.WIDE
        }
        // FireRed / Emerald party-menu art and region maps come from the ROM
        // itself, once per ROM (see RomArt) - nothing of the game is bundled.
        // Mystery Dungeon's portraits (PmdArt: only for its cart, a header look first).
        if (gba && com.pokedaisy.app.companion.data.PmdRed.enabled &&
            runCatching { RomIdentity.gameCode(r) }.getOrNull().let { it == com.pokedaisy.app.companion.data.PmdRed.GAME_CODE || it == com.pokedaisy.app.companion.data.PmdRed.EU_CODE }
        ) com.pokedaisy.app.companion.data.PmdArt.prefetch(filesDir.toOkioPath(), r.toOkioPath())
        if (gba) RomArt.prefetch(filesDir.toOkioPath(), crc, r.toOkioPath()) else if (gameBoy) com.pokedaisy.app.companion.data.Gen1Art.prefetch(filesDir.toOkioPath(), r.toOkioPath())
        // A DS cart's party icons, from its own file system (NdsArt).
        if (nds) com.pokedaisy.app.companion.data.NdsArt.prefetch(filesDir.toOkioPath(), r.toOkioPath())
        // Explorers of Sky / Time / Darkness' portraits (PmdArt: their kaomado, only for those carts).
        if (nds && com.pokedaisy.app.companion.data.PmdRed.enabled &&
            com.pokedaisy.app.companion.data.PmdArt.explorersDir(runCatching { RomIdentity.ndsGameCode(r) }.getOrNull()) != null
        ) com.pokedaisy.app.companion.data.PmdArt.prefetchSky(filesDir.toOkioPath(), r.toOkioPath())
        // Conquest's faces, icons, map and words (ConquestArt), from its own cart.
        if (romPlaysLower) com.pokedaisy.app.companion.data.ConquestArt.prefetch(filesDir.toOkioPath(), r.toOkioPath())
        if (gameBoy) com.pokedaisy.app.companion.data.Gen2Art.prefetch(filesDir.toOkioPath(), r.toOkioPath())   // a Color cart's (Crystal): its own scan
        // A Game Boy cart's POKéDEX pages are read from its bytes (bank-switched: not on the bus whole); a few MB at most.
        val gbRom = if (gameBoy) runCatching { r.readBytes() }.getOrNull() else null
        com.pokedaisy.app.companion.data.Gen1Dex.rom = gbRom
        // A cart the library's RANDOMIZE made (GbRandomizer) answers to its original's hash for STEADY music: only species
        // and moves moved, so its music and code are the original's.
        val musicSource = SteadyMusicSource.forCartridge(gba) {
            gbRom?.let {
                com.pokedaisy.app.companion.data.GbRandomizer.recognise(it)?.retailSha1
                    ?: java.security.MessageDigest.getInstance("SHA-1").digest(it).joinToString("") { b -> "%02x".format(b) }
            }
        }
        ffMusicRenderer = musicSource?.renderer(r.toOkioPath(), crc, ffMusicCache, androidMusicRenderHost,
            click = clickSound, fanfare = unlockSound)?.also { it.start() }
        // A FireRed-engine hack's own region map (Unbound, Odyssey, ...), read
        // from the ROM on every launch - a few KB of reads (see RomRegionMap).
        if (gba) RomRegionMap.load(filesDir.toOkioPath(), crc, r.toOkioPath()) else RomRegionMap.current = null   // not the last GBA game's
        // SMART FF steps aside while the game's region map or a menu is up (see EmulatorEngine).
        // The game code and revision: a GBA header's 0xAC / 0xBC, a DS header's 0x0C / 0x1E.
        val header = RomIdentity.header(r, nds)
        val gameCode = header?.first.orEmpty()
        romCode = gameCode
        // AUTO = the ROM's own language (its game code's last letter; Origin HeartGold's header is Japanese, its text English).
        com.pokedaisy.app.companion.i18n.L10n.apply(Prefs(this).appLanguage, if (romOrigin) "IPKE" else gameCode)
        romRev = header?.second ?: -1
        // A DS cart's EXPAND: the overworld past the top screen's edges, for a cart its field read knows.
        pickDsCore()
        view.camera.ndsMode(nds)
        // DS RESOLUTION's frames come through a SurfaceTexture the view hands the core (EmulatorView.gpuFrames);
        // only melonDS has a GPU renderer, so leave gpuFrames off on DSperate / BananaDS and keep dsFrameSkip for skipped frames.
        view.gpuFrames = nds && dsCoreId == DsCore.CORE_MELONDS
        view.dsFrameSkip = nds
        // The ZOOM picked last time on this game: the camera holds 1x until the field has been up a moment, then eases
        // out to it (WideCamera.reset), so it comes back once the game has loaded rather than over its title screen.
        view.camera.level = Prefs(this).zoomLevelFor(romKey)
        val battleSession = com.pokedaisy.app.companion.GameBattleInput(telemetry, gameCode, romRev,
            input = input, writer = { a, b -> MgbaCore.pkWriteBytes(a, b) },
            caller = { fn, a0, a1, a2, a3 -> if (MgbaCore.pkCallSafe()) MgbaCore.pkCall(fn, a0, a1, a2, a3) else BattleInputController.CALL_NOT_NOW },
            retryUnshownBattle = true)
        engine = EmulatorEngine(input, states!!, ffMusicCache, battleSession, Prefs(this), telemetry, musicSource).apply {
            appContext = applicationContext
            onShinyChanged = ::syncShinyAchievements
            shiny
            hudEngine.value = this
            lateFramesSource = { view.lateFrames }
            // The game screen's fastest mode, which no tick that waits for the refresh can outrun (VsyncCheck, GitHub #350).
            displayMaxHz = { view.display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 0f }
            drawStatsSource = { view.repeatedDraws to view.unshownFrames }
            // Bug reports' frame path and the stuck-picture watch (docs/plans/bug-reports.md).
            framePathSource = {
                longArrayOf(view.framesShown, view.publishedPlain, view.publishedWide, view.publishedGpu, view.publishSkipped,
                    if (view.gpuFrames) 1L else 0L)
            }
            onPictureProblem = { problem, dump ->
                Diagnostics.pictureProblem(dump)
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    // Frames ran and the GL thread drew none of them: its surface went bad (one failed swap stops
                    // GLSurfaceView for good on it), so the view gets a new one rather than the player a still picture.
                    val drawn = view.lastDrawNanos
                    if (problem == com.pokedaisy.app.diag.PictureWatch.Problem.NOT_SHOWN && view.isShown && view.isAttachedToWindow &&
                        (drawn == 0L || System.nanoTime() - drawn > SURFACE_STALL_NANOS)
                    ) {
                        Diagnostics.note(Log.WARN, Diagnostics.TAG, "the game's surface drew nothing for %d ms: a new one".format(
                            if (drawn == 0L) -1L else (System.nanoTime() - drawn) / 1_000_000))
                        view.renewSurface()
                    } else showHud(tr("The picture seems stuck. SETTINGS > SEND A BUG REPORT helps us fix it."), 6000)
                }
            }
            onGameCrashed = { line ->
                Diagnostics.pictureProblem(line)
                runOnUiThread {
                    if (!isFinishing) showHud(tr("The game itself has crashed. Load a save state, or pick RESTART GAME in SETTINGS."), 8000)
                }
            }
            if (BuildConfig.DEBUG) audioTapDir = getExternalFilesDir("debug")
            this.gba = gba
            if (gba || nds) playback.bindLastBall(
                { fieldItemSupport()?.fns?.removeBagItem ?: 0L }, ::closeCompanionWindow)
            // A DS game's LAST BALL taps its own battle bag (Platinum: dsBallThrower).
            playback.lastBall?.thrower = if (nds) dsBallThrower else null
            playback.bindFollower(followerCore, this@PokeDaisyActivity.filesDir.toOkioPath())
            this.nds = nds
            ndsGameCode = ndsCode
            MgbaCore.pkWideMenuWide(Prefs(this@PokeDaisyActivity).expandMenus)
            wideCamera = view.camera.also {
                val p = Prefs(this@PokeDaisyActivity)
                applyAutoZoom(it, p)
                it.lookAround = p.lookAround
            }
            onResetHeld = { runOnUiThread { showHud(com.pokedaisy.app.companion.i18n.tr("A shiny is out: SOFT RESET waits a moment")) } }
            onResetRestarts = { runOnUiThread { restartGame() } }
            onWideOff = { runOnUiThread { showHud(com.pokedaisy.app.companion.i18n.tr("EXPAND hit a problem and is off for this game")) } }
            // WILD PIN: out by itself (its wild battle, a ROM that didn't match, a new core): the PINs follow.
            onWildPinEnded = { p -> runOnUiThread { if (com.pokedaisy.app.companion.WildPins.pinned === p) com.pokedaisy.app.companion.WildPins.setPinned(null) } }
            onCoreReady = { w, h ->
                // A DS game's bottom screen goes to the bottom display (NdsBottomFrame).
                NdsBottomFrame.bind(if (romIsNds) MgbaCore.pkNdsBottomBuffer() else null)
                // WILD ENCOUNTERS back on: the cart's own rates, whatever a resume state left in RAM.
                if (romIsNds) dsWildRates?.let { MgbaCore.pkNdsWildRates(it()) }
                // Boundless Black 2's own ITCM code under the PC / FLY hook, put back after each job (and over a
                // resume state an older build left written over); none for every other cart.
                if (romIsNds) MgbaCore.pkNdsKeepItcm(
                    com.pokedaisy.app.companion.data.BoundlessBlack2.ITCM_KEEP_ADDR, dsItcmKeep?.invoke() ?: ByteArray(0),
                )
                // OTHER VERSION, as it's set (on the emu thread already: the core's up).
                if (romIsNds) sendOtherVersion()
                // GAME FONT: the game's fonts in its ROM, for the text on its picture, and its text printer, found by its code, for
                // the line being said; neither for a game they aren't in.
                view.screenText = if (gba && romBlocked == null && com.pokedaisy.app.companion.FlaggedFeatures.accessibility && MgbaCore.pkTextOpen() > 0) {
                    com.pokedaisy.app.companion.data.ScreenText(MgbaCore::pkTextScan)
                } else null
                view.dialogue = if (gba && romBlocked == null && com.pokedaisy.app.companion.FlaggedFeatures.accessibility) {
                    com.pokedaisy.app.companion.data.DialogueAddresses.find(r.toOkioPath())
                        ?.let { com.pokedaisy.app.companion.data.DialogueReader(it, com.pokedaisy.app.companion.data.InProcessReader, MgbaCore::pkBattleMenuHidden) }
                } else null
                // READ ALOUD: the Western carts, each in its own language.
                val spoken = com.pokedaisy.app.companion.data.SpokenLanguage.ofCart(RomIdentity.gameCode(r))
                val letters = view.dialogue?.letters?.takeIf { spoken != null }
                if (letters != null && spoken != null) runOnUiThread { voice.tune(spoken) }
                readAloudWorks = letters != null
                readAloud.game(
                    letters?.let { com.pokedaisy.app.companion.data.Speakers(it, com.pokedaisy.app.companion.data.InProcessReader, telemetry::retailRom) },
                    if (letters != null) Prefs(this@PokeDaisyActivity).readAloud else com.pokedaisy.app.companion.ReadAloudMode.OFF,
                )
                view.onDialogue = if (letters != null) readAloud::onDialogue else null
                MgbaCore.pkVideoBuffer()?.let { buf ->
                    // Here on the emu thread, before the first frame (see EmulatorView.bindCore).
                    view.bindCore(buf, MgbaCore.pkWideBuffer(), w, h)
                    runOnUiThread {
                        stage.viewport.aspect = w.toFloat() / h   // 3:2, or a Game Boy's 10:9
                        touchControls.shoulders = !gameBoy
                        touchControls.dsButtons = romIsNds
                        touchControls.n3dsButtons = false
                        syncTouchControls()   // a Game Boy's controls (no L / R) are shorter: EXPAND's strip follows
                    }
                }
            }
            // The emu thread is about to free the frame buffer (pause, close, a crashed
            // loop): the GL thread lets go of it first. unbind takes the renderer's lock,
            // so it's safe from this thread and returns only once no upload is reading it.
            onCoreStopping = {
                NdsBottomFrame.unbind()
                if (romIsNds) MgbaCore.pkNdsSetTopOut(null, 0)
                view.unbindCoreBlocking()
            }
            // CLOUD SYNC: the save is finished (the game closed, or put to sleep, or a copy while it's played): send it.
            // A game still running is copied here, between frames, where it can't be half written.
            onSaveSettled = { closed -> cloudSaveSettled(closed) }
            // GBA SLOT: the DS game took Pokémon out of the GBA game's save. The app's context: the game may be closing.
            onGbaSlotStored = { stored -> runOnUiThread { AppToast.show(applicationContext, stored.notice, long = true) } }
            // The screen shows finished frames only (a copy), never the one being drawn.
            onFrame = {
                view.queueFrames = queuesFrames
                view.publishFrame()
                if (romIsNds) NdsBottomFrame.publish()
            }
            onStateResult = { action, slot, ok ->
                val msg = when (action) {
                    Hotkeys.Action.SAVE_STATE -> if (ok) tr("Saved slot {0}", slot) else tr("Slot {0}: save failed", slot)
                    // BOSS RETRY's state (slot -1): the battle's start.
                    Hotkeys.Action.LOAD_STATE -> if (slot < 0) { if (ok) tr("Back to the battle's start") else tr("Can't go back to that battle") }
                        else if (ok) tr("Loaded slot {0}", slot) else if (playback.loadHeldForShiny()) tr("A shiny is out: LOAD STATE waits a moment") else if (CoopGuards.statesBlockedBy(CoopGuards.StateBlock.LOCK)) tr("Not while you play together only") else dsLoadFailedText(slot)
                    Hotkeys.Action.UNDO_SAVE -> if (ok) tr("Undid save (slot {0})", slot) else tr("Nothing to undo")
                    Hotkeys.Action.UNDO_LOAD -> if (ok) tr("Undid load") else if (CoopGuards.statesBlockedBy(CoopGuards.StateBlock.LOCK)) tr("Not while you play together only") else tr("Nothing to undo")
                    else -> ""
                }
                val reloaded = ok && (action == Hotkeys.Action.LOAD_STATE || action == Hotkeys.Action.UNDO_LOAD)
                if (reloaded) view.dialogue?.reset()
                if (msg.isNotEmpty() || reloaded) runOnUiThread {
                    if (reloaded) itemToastReset.intValue++
                    if (msg.isNotEmpty()) showHud(msg)
                }
            }
            onSlotChanged = { slot ->
                val text = if (states?.exists(slot) == true) tr("Slot {0} (used)", slot) else tr("Slot {0} (empty)", slot)
                runOnUiThread { showHud(text) }
            }
            onSpeedChanged = { label -> runOnUiThread { showHud(label) } }
            onFastForwardToggledChanged = { on ->
                // A co-op shared speed's FF is the link's, never saved as the player's.
                if (fastForwardChoiceIsPlayers) Prefs(this@PokeDaisyActivity).ffToggled = on
                runOnUiThread { if (::touchControls.isInitialized) touchControls.ffOn = on }
            }
            onFfMusicChanged = { clip -> runOnUiThread { ffMusicPlayer.setClip(clip) } }
            onFfMusicWanted = { key -> ffMusicRenderer?.request(key) }
            ffMusicWillRender = { key -> ffMusicRenderer?.willRender(key) == true }
            // What a fresh sample feeds besides the companion: on the emu thread, once the sample is in (startSample).
            val afterSample: (com.pokedaisy.app.companion.data.SnapshotView) -> Unit = { snap ->
                // A game read through a kit: noted as it starts, forgotten once it has played a while; a crash between leaves
                // the note for the next launch (LibraryActivity asks whether to turn the kit off).
                val kit = snap.kit
                if (!kitMarked && kit != null) {
                    kitMarked = true
                    val id = kit.id
                    GameKitFiles.gameStarting(this@PokeDaisyActivity, id)
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ GameKitFiles.gameSettled(this@PokeDaisyActivity) }, GameKitFiles.SETTLED_MS)
                }
                if (!playing && snap.connected) {
                    val moved = synchronized(playPositions) {
                        playPositions.add((snap.mapGroup.toLong() shl 48) or (snap.mapNum.toLong() shl 32) or (snap.x.toLong() shl 16) or (snap.y.toLong() and 0xFFFF))
                        playPositions.size >= PLAY_POSITIONS
                    }
                    // Mystery Dungeon and Conquest have no field to learn: the team, read once the save has loaded, is the sign.
                    if (onField.value || snap.inBattle || moved || ((snap.game.isPmd || snap.game.isConquest) && snap.party.isNotEmpty())) {
                        Log.i("pokedaisy", "playing: field=${onField.value} battle=${snap.inBattle} positions=${synchronized(playPositions) { playPositions.size }} at ${snap.mapGroup}.${snap.mapNum} (${snap.x},${snap.y})")
                        nowPlaying()
                    }
                }
                // AUTO REFILL: another REPEL on before the one working runs out.
                updateRepelRefill(snap)
                // CLOUD SYNC: the GUIDE for the website, built on its own thread while the game's tables are loaded.
                if (cloudGuides) { com.pokedaisy.app.cloud.CloudGuides.observe(snap); com.pokedaisy.app.cloud.CloudLooks.observe(snap); com.pokedaisy.app.cloud.CloudMaps.observe(snap); com.pokedaisy.app.cloud.CloudItems.observe(snap); com.pokedaisy.app.cloud.CloudLive.observe(this@PokeDaisyActivity, snap, com.pokedaisy.app.cloud.CloudMaps.current()?.where?.toMap()) }
                // NO HMS NEEDED in Gen 5: stands in only for the HMs the bag holds (the games have no badge check).
                if (romIsNds && snap.connected) updateDsHmOwned(snap)
                playback.battleRetry.observe(snap, !CoopGuards.battleActive(), ::captureRetry)
                // ALWAYS CATCH's pause follows a Nuzlocke run starting or ending too (its patch is left out meanwhile).
                currentGameOptions()?.let { runCatching { RetroAchievements.setAlwaysCatchActive(it.alwaysCatchActive) } }
                // WILD ENCOUNTERS on a Game Boy game is held by the engine, frame by frame.
                if (snap.connected && romIsGameBoy) gameBoyFields()
                // party.isNotEmpty(), not just connected: `connected` flips true as
                // soon as the native addresses are found, which can be
                // well before the save's party has actually loaded into RAM (e.g.
                // still on the title/continue screen just after boot) - a dump
                // right then faithfully captures a real but useless "partyCount=0"
                // moment. Bit the first fixture capture this existed for.
                if (snap.connected && (snap.party.isNotEmpty() || forceFixtureDump)) dumpFixtureIfPending()
                // WILD PIN: it belongs to its map; on another one it goes.
                com.pokedaisy.app.companion.WildPins.pinned?.let { p ->
                    if (snap.connected && !p.onMap(snap.mapGroup, snap.mapNum)) runOnUiThread { unpinWild() }
                }
                // UNTIL UNPINNED: the kept pin back once its battle is over.
                runOnUiThread { com.pokedaisy.app.companion.WildPins.observe(snap) }
            }
            playback.startSampling(romIsGameBoy, romIsNds,
                game = object : kotlinx.coroutines.CoroutineDispatcher() {
                    override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) = postToEmu(block::run)
                }, current = { ::engine.isInitialized && engine === this && running }, after = afterSample,
                onShinyFound = { alert ->
                    val current = this
                    runOnUiThread {
                        if (!::engine.isInitialized || engine !== current || !current.running) return@runOnUiThread
                        gameActions.stopFastForward()
                        input.releaseAll()
                        unlockSound?.play()
                        showHud(alert.message(), com.pokedaisy.app.companion.GameShinyAlert.NOTICE_MILLIS, com.pokedaisy.app.companion.ui.MessageTone.SHINY)
                    }
                }, onUncaughtFound = { alert ->
                    // UNCAUGHT ALERT: the line alone; only a shiny stops the game.
                    val current = this
                    runOnUiThread {
                        if (!::engine.isInitialized || engine !== current || !current.running) return@runOnUiThread
                        showHud(alert.message(), com.pokedaisy.app.companion.GameUncaughtAlert.NOTICE_MILLIS, com.pokedaisy.app.companion.ui.MessageTone.UNCAUGHT)
                    }
                }, onHuntShiny = { found ->
                    val current = this
                    runOnUiThread {
                        if (!::engine.isInitialized || engine !== current || !current.running) return@runOnUiThread
                        if (found.shiny) {
                            gameActions.stopFastForward()
                            input.releaseAll()
                            unlockSound?.play()
                        }
                        showHud(found.message(), com.pokedaisy.app.companion.ShinyHunts.NOTICE_MILLIS, if (found.shiny) com.pokedaisy.app.companion.ui.MessageTone.SHINY else com.pokedaisy.app.companion.ui.MessageTone.PLAIN)
                    }
                }, onNuzlockeNotices = { notices ->
                    val current = this
                    runOnUiThread {
                        if (::engine.isInitialized && engine === current && current.running)
                            showHud(notices.joinToString("\n"), com.pokedaisy.app.companion.Nuzlocke.NOTICE_MILLIS)
                    }
                })
            onSample = { startSample(this) }   // runs on the emu thread
            onResumeResult = { loaded -> if (!loaded) { telemetry.dropCached(); runOnUiThread { waitForPlay() } } }
            ffMaxSpeed = Prefs(this@PokeDaisyActivity).ffMaxSpeed
            ffMusicMode = Prefs(this@PokeDaisyActivity).ffMusicMode
            ffSounds = Prefs(this@PokeDaisyActivity).ffSounds
            ffMode = Prefs(this@PokeDaisyActivity).ffMode
            rewindEntries = rewindEntries(Prefs(this@PokeDaisyActivity).rewind)
            restoreFastForwardToggled(Prefs(this@PokeDaisyActivity).ffToggled)
            restoreSpeedIndex(Prefs(this@PokeDaisyActivity).speedIndexFor(romKey))
            applyFieldPrefs(this)
        }
        engine.playback.start(r.toOkioPath(), gameCode, crc.toLong(16), gba, tablesCrc.toLongOrNull(16) ?: 0L, nds = nds)
        if (nds) syncDsExpShare()
        if ((gba || gameBoy) && romBlocked == null) {
            val current = engine
            current.gameOptions.start(r.toOkioPath(), gameBoy = gameBoy, wildHeld = fieldGame != WideScreen.OFF, configureWild = { flag, _ ->
                if (romData == r && engine === current) {
                    current.wildFlag = flag
                    flag != 0L
                } else false
            }, ready = {
                if (romData == r && engine === current) applyGameOptions(current.gameOptions)
            }, kit = {
                // Its game kit's [features] (off switches, places): a kit naming this ROM is what reads it, also a game the
                // app supports by itself (the Poller takes the kit's config the same way, useKit).
                if (gameBoy) null
                else CompanionSupport.kitFor(romFile)?.takeIf { it.config != null }?.features
            })
        }
        // PLAYER LOOK: this ROM's scan and patches, in the background; the engine gets the pick once they're in.
        val initialFemale = if (gba) {
            val save = SavesLocation.saveFor(this, Prefs(this), romFile)
            runCatching { Gen3SaveFile.playerFemale(save.readBytes()) }.getOrNull()
        } else null
        lookSession.load(r.toOkioPath(), if (gba && romBlocked == null) gameCode else "", crc,
            initialFemale = initialFemale, prepareFollowers = true, library = ::appearanceLibrary)
    }

    /** [kit]'s DS cart on the native side and as the running port; null clears both ([com.pokedaisy.app.companion.kits.KitMatch.useDs]). */
    private fun useDsKit(kit: com.pokedaisy.app.companion.kits.GameKit?) {
        if (!com.pokedaisy.app.companion.kits.KitMatch.useDs(kit, MgbaCore::pkNdsKitPort))
            Log.w("pokedaisy", "game kit ${kit?.info?.id}: the DS core refused its cart's words")
    }

    /** The library may contain archives. Read each source through the same ROM entry used for play. */
    private fun appearanceLibrary(): List<AppearanceAssets.Source> {
        val context = applicationContext
        return runCatching { RomFolder.libraryRoms(context, Prefs(context)) }.getOrDefault(emptyList()).map { file ->
            AppearanceAssets.Source(file.canonicalPath, "${file.absolutePath}|${file.length()}|${file.lastModified()}", file.name,
                { RomIdentity.gameCode(file) }) { RomArchive.readAll(file) }
        }
    }

    // The confirmed paired game owns this presence and its link receiver.
    private var coopPresence: CoopPresence? = null
    private var coopReceive: kotlinx.coroutines.Job? = null
    private fun createCoopPresence(r: File, link: CoopPresenceChannel) {
        val artRom = java.util.concurrent.atomic.AtomicReference<ByteArray>()
        val coopArt = java.util.concurrent.ConcurrentHashMap<Pair<Boolean, com.pokedaisy.app.companion.data.LookChar?>, ByteArray>()
        val coopBuilding = java.util.concurrent.ConcurrentHashMap.newKeySet<Pair<Boolean, com.pokedaisy.app.companion.data.LookChar?>>()
        val dir = filesDir
        // The art is built on a background thread (it may scan the ROM, ~1 s): answered null until it's in, asked again later.
        val presence = CoopPresence(MgbaPartnerCore, android.os.SystemClock::elapsedRealtime) { female, look ->
            val key = female to look
            coopArt[key] ?: run {
                if (coopBuilding.add(key)) Thread({
                    runCatching {
                        val rom = artRom.get() ?: r.readBytes().also { artRom.set(it) }
                        com.pokedaisy.app.companion.data.coop.PartnerArt.build(dir.toOkioPath(), rom, female, look)?.let { coopArt[key] = it }
                    }
                    coopBuilding.remove(key)
                }, "pokedaisy-partner-art").start()
                null
            }
        }
        coopPresence = presence
        engine.coopPresence = presence
        presence.link = link
        coopReceive = lookGender.launch { link.received.collect(presence::onReceived) }
        lookGender.launch {
            while (coopPresence === presence) {
                presence.myLook = lookSession.wornHero
                presence.myFemale = lookSession.isFemale
                kotlinx.coroutines.delay(500)
            }
        }
    }

    private fun stopCoopPresence() {
        val p = coopPresence ?: return
        coopReceive?.cancel()
        coopReceive = null
        coopPresence = null
        p.link = null
        if (::engine.isInitialized) engine.coopPresence = null
        runOnEmu { p.stop() }
    }

    /** [job] on the emu thread while the engine runs (the core is its alone), else here (the native calls need no core). */
    private fun runOnEmu(job: () -> Unit) {
        if (::engine.isInitialized && engine.running) engine.postToEmu(job) else job()
    }

    /** SCENE SPEEDS, AUTO-RUN, RUN INDOORS, WILD ENCOUNTERS and REUSABLE TMS onto [e], and the game whose field they read (EXPAND on or off). */
    /** SETTINGS FOR flipped or RESET THIS GAME: everything onResume picks up from the settings, again. */
    private fun reapplyGameSettings() {
        if (::engine.isInitialized) {
            val p = Prefs(this)
            engine.ffMaxSpeed = p.ffMaxSpeed
            engine.ffMusicMode = p.ffMusicMode
            engine.ffSounds = p.ffSounds
            engine.ffMode = p.ffMode
            engine.rewindEntries = rewindEntries(p.rewind)
            applyFieldPrefs(engine)
            applyAutoZoom(view.camera, p)
            // UNDO TURN reads its switch once: a reset per-game value must stop (or start) it here too.
            engine.playback.battleUndo.refresh()
        }
        syncGameScreen()
    }

    /** AUTO ZOOM IN onto [camera]. A DS game has only the old ON / OFF row (its menus and battles aren't told apart on
     * this host): everything but a text box pulls in, as before the per-screen rows. */
    private fun applyAutoZoom(camera: WideCamera, p: Prefs) {
        if (romIsNds) {
            camera.zoomOnText = p.expandZoomOnText
            camera.autoZoomMenu = AutoZoomMode.PULL_IN
            camera.autoZoomBattle = AutoZoomMode.PULL_IN
            camera.autoZoomOther = AutoZoomMode.PULL_IN
            return
        }
        camera.autoZoomText = p.expandZoomText
        camera.autoZoomMenu = p.expandZoomMenu
        camera.autoZoomBattle = p.expandZoomBattle
        camera.autoZoomOther = p.expandZoomOther
    }

    private fun applyFieldPrefs(e: EmulatorEngine) {
        val p = Prefs(this)
        e.fieldGame = fieldGame
        e.battleSpeed = p.battleSpeed
        e.textSpeed = p.textSpeed
        e.menuSpeed = p.menuSpeed
        e.bikeSpeed = p.bikeSpeed
        e.surfSpeed = p.surfSpeed
        e.ndsScale = p.dsResolution
        e.ndsCpuBoost = p.dsCpuBoost
        e.ndsSmooth = p.dsSmooth
        e.ndsBattleZoom = p.battleZoom
        applyGameOptions(e.gameOptions, e)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Lets scripts/capture_fixture.sh dump an ALREADY-RUNNING, already-past-
        // the-title-screen session (singleTask means this fires instead of a
        // fresh onCreate when the activity is retargeted while alive) instead of
        // force-stopping + cold-relaunching, which loses party/save state and
        // re-lands on the title screen - fine for a ROM that auto-skips straight
        // to the overworld, but stalls capture indefinitely for one that doesn't.
        // pendingFixtureDump/forceFixtureDump are plain instance vars read fresh
        // every onSample tick (see dumpFixtureIfPending()), so setting them here
        // is picked up by the already-running emu thread on its next tick.
        intent.getStringExtra(EXTRA_DUMP_FIXTURE)?.let { pendingFixtureDump = File(it).apply { mkdirs() } }
        if (intent.hasExtra(EXTRA_DUMP_FIXTURE_FORCE)) {
            forceFixtureDump = intent.getBooleanExtra(EXTRA_DUMP_FIXTURE_FORCE, false)
        }
        // A frontend (LaunchActivity) or the library asking for a game while
        // one is open: the same ROM just comes back to the front; a different
        // one replaces it. Normally we're paused by now, so the old game is
        // already suspended and onResume starts the new one; delivered while
        // resumed (Android 10+ may), suspend and start here instead.
        if (intent.hasExtra(LibraryActivity.EXTRA_ROM)) {
            fromFrontend = intent.getBooleanExtra(EXTRA_FROM_FRONTEND, false)
            val next = intent.getStringExtra(LibraryActivity.EXTRA_ROM)?.let(::File)?.takeIf { it.isFile }
            if (next != null && next.absolutePath != rom?.absolutePath) {
                showStartCover(next)
                val running = ::engine.isInitialized && engine.running
                if (running) {
                    view.unbindCoreBlocking()   // see restartGame
                    stopEngineWithResume()
                }
                rom = next
                telemetry.reset()
                loadRom(next)
                // (An archive with no game closed the screen: nothing to start.)
                if (running && !isFinishing) startGame()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        voice.tune()
        if (readAloudWorks) readAloud.back(Prefs(this).readAloud)
        if (::touchControls.isInitialized) touchControls.resumeInputWindows()
        // COMPANION BUTTON may have changed in the top screen's Settings.
        applyCompanionButton(Prefs(this).companionButton)
        presentation?.let {
            SecondScreenHolder.open(this, it.display)
            it.watchBars()
        }
        listenForFold()
        tipsResumed = true
        coopOn = FeatureFlags.coop(this)
        if (movePause) {
            // The move's pause: the game never stopped. Only the screens follow (their configuration change may have
            // come before the pause).
            movePause = false
            followDisplay()
            return
        }
        ffMusicRenderer?.hold(false)
        startPlayClock()
        // The game's task brought up on the bottom screen (the app's icon tapped there): back to the top one, so the
        // companion can have the bottom (a Presentation can't share the game's display).
        // Not while the companion is closed: then the game is on the second screen on purpose (SWAP SCREENS).
        if (!companionClosed) Screens.bringToMainDisplay(this)
        com.pokedaisy.app.companion.ui.OptionColors.inGame = true
        goImmersive()
        view.onResume()
        // Pick up any Settings changes made since launch.
        if (romCode.isNotEmpty()) com.pokedaisy.app.companion.i18n.L10n.apply(Prefs(this).appLanguage, romCode)
        reloadHotkeys()
        hotkeysOn = Prefs(this).hotkeysEnabled
        input.setControls(GbaControls.load(controlsDir))
        if (::engine.isInitialized) {
            engine.ffMaxSpeed = Prefs(this).ffMaxSpeed
            engine.ffMusicMode = Prefs(this).ffMusicMode
            engine.ffSounds = Prefs(this).ffSounds
            engine.ffMode = Prefs(this).ffMode
            engine.rewindEntries = rewindEntries(Prefs(this).rewind)
            applyFieldPrefs(engine)
        }
        if (!startGame()) return
        invalidateSecondScreen()
        displayListenerRegistered = true
        displayManager.registerDisplayListener(displayListener, null)
        syncPresentation()
        // SETTINGS > COMPANION may have changed in the top-screen Settings.
        portraitPanel.refresh()
        inputManager.registerInputDeviceListener(inputDeviceListener, null)
        for (id in InputDevice.getDeviceIds()) InputDevice.getDevice(id)?.takeIf(::isGamepad)?.let { pads[id] = it.name }
        syncTouchControls()
        syncGameScreen()
        // Sticky: the current reading arrives right away, then every change.
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let(::onBattery)
    }

    /** This ROM's cheats (by CRC, like its states); null before a ROM is loaded. */
    private fun cheatStore(): com.pokedaisy.app.cheats.CheatStore? =
        romKey.takeIf { it.isNotEmpty() }?.let { com.pokedaisy.app.cheats.CheatStore.forCrc(filesDir.toOkioPath(), it) }

    private fun gameCheats(): com.pokedaisy.app.companion.GameCheats? {
        if (romKey.isEmpty() || !::engine.isInitialized) return null
        return (engine.playback.cheats ?: engine.playback.bindCheats(true, ::cheatStore,
            enabled = { Prefs(this).cheatsEnabled }, submit = ::submitCheats)).also { it.dsCode = dsCheatCode }
    }

    /** Hands the engine this ROM's enabled cheats (none with the master switch off); it loads
     * them before the first frame, or on the next one while the game runs. */
    private var coopCheatNoticed = false

    /** [reread]: the file read again (a game starting: the top screen's Settings may have changed it); a switch flipped
     * mid-game only hands the list already read back to the engine - reading an imported file again on the UI thread for
     * each flip held it for seconds (GitHub #786). */
    private fun syncCheats(reread: Boolean = false) {
        if (!::engine.isInitialized) return
        val existing = engine.playback.cheats
        val cheats = existing ?: gameCheats() ?: return
        if (existing != null && (reread || cheats.list.isEmpty())) cheats.refresh()
        cheats.apply()
    }

    /** CHEATS' BUILT IN rows this game can run: a GBA game's by its config, a DS game's only on the Gen 4 / Gen 5 carts
     * ([dsBuiltInCheats]), none on a Game Boy game. */
    private fun builtInCheatKinds(): List<com.pokedaisy.app.companion.data.BuiltInCheats.Kind> = when {
        romKey.isEmpty() || romIsGameBoy || romIs3ds -> emptyList()
        romIsNds -> if (dsBuiltInCheats) com.pokedaisy.app.companion.data.BuiltInCheats.Kind.entries.toList() else emptyList()
        else -> com.pokedaisy.app.companion.data.BuiltInCheats.supported(com.pokedaisy.app.companion.data.activeNativeConfig)
    }

    private fun submitCheats(cheatText: String) {
        if (!::engine.isInitialized) return
        // A 3DS game: Azahar's own cheat engine runs them, the idle engine nothing.
        n3ds?.let { it.setCheats(com.pokedaisy.app.cheats.N3dsCheats.fromText(cheatText)); return }
        val enabled = Prefs(this).cheatsEnabled
        val coopOn = currentCoopPair != null
        val text = com.pokedaisy.app.companion.coop.CoopSession.cheatsForEngine(enabled, coopOn) {
            cheatText
        }
        if (enabled && coopOn) {
            if (!coopCheatNoticed) { coopCheatNoticed = true; showHud(com.pokedaisy.app.companion.i18n.tr("Not while co-op is on.")) }
        } else coopCheatNoticed = false
        // BUILT IN: the ones on for this ROM, with CHEATS on and no co-op (BuiltInCheats: GBA games, the Gen 4 / Gen 5 DS carts).
        engine.builtInCheats = if (!enabled || coopOn) emptySet() else {
            val names = Prefs(this).builtInCheatsFor(romKey)
            // A GBA game isn't recognised yet when it starts (the game's config comes a moment later, so INFINITE HP / PP and MAX
            // MONEY did nothing until its second start): all the picked ones, and BuiltInCheats.step runs what the config has.
            val kinds = if (romIsNds || romIsGameBoy) builtInCheatKinds() else com.pokedaisy.app.companion.data.BuiltInCheats.Kind.entries
            kinds.filter { it.name in names }.toSet()
        }
        engine.setCheats(text)
    }

    private val coopStartup = CoopGameStartup { pending ->
        if (::engine.isInitialized) engine.coopStartupPending = pending
    }

    private var coopSettings: CoopGameSettings? = null
    private var coopShutdown = newCoopShutdown()

    private fun newCoopShutdown() = CoopGameShutdown(
        restoreBattle = { CoopBattles.stopNow() },
        resumeBattles = { CoopBattles.resume() },
        stopEndpoint = { coopEndpoint?.stopGame() },
        detachGame = ::detachCoop,
    )

    private fun detachCoop() {
        CoopBattles.detach(coopApp)
        stopCoopPresence()
        stopCoopLock()
        currentCoopPair = null
        coopSettings?.let { coopEndpoint?.unbindGameSettings(it) }
        coopSettings = null
        coopEndpoint = null
        coopStartup.cancel()
    }

    private var coopEndpoint: CoopEndpointSession? = null

    // --- co-op joined battles (CoopBattles.kt) ---

    /** The overlays over the game (HUD view): join prompt, waits, notices. */
    private val coopOverlay = com.pokedaisy.app.companion.ui.CoopOverlayState()
    private var coopHat = 0
    @Volatile private var currentCoopPair: CoopPair? = null

    /** A joined battle is running: the action [what] is refused with a notice (RESTART, SAVE / LOAD STATE, REWIND, PLAYER LOOK, ...). */
    private fun coopRefuses(): Boolean {
        if (!CoopBattles.busy) return false
        showHud(com.pokedaisy.app.companion.i18n.tr("Not during a co-op battle."))
        return true
    }

    /** Cheats are refused (with a notice) while co-op is on for this game: the start gate's rule, held mid-session. */
    private fun coopCheatsRefuse(turningOn: Boolean): Boolean {
        val on = currentCoopPair != null
        if (!com.pokedaisy.app.companion.coop.CoopSession.refusesCheats(turningOn, on)) return false
        showHud(com.pokedaisy.app.companion.i18n.tr("Not while co-op is on."))
        return true
    }

    private val catchFile by lazy { com.pokedaisy.app.companion.data.coop.FileCatchStore(filesDir.toOkioPath() / "coop" / "catches.txt") }

    private val coopBattleField = EmeraldBattleField(
        MgbaCore::pkReadBytes, MgbaPartnerCore::self, { coopPresence?.lastReceived },
        { (coopLock?.ui?.value?.waiting as? com.pokedaisy.app.companion.coop.lock.LockWait.AtStory)?.eventId },
    )

    private val coopApp = object : CoopApp {
        override val coopOn get() = FeatureFlags.coop(this@PokeDaisyActivity)
        override val emu = object : CoopEmu {
            override fun post(job: () -> Unit) { if (::engine.isInitialized) engine.postToEmu(job) }
            override fun runBetweenFrames(waitMs: Long, job: () -> Unit): Boolean {
                if (::engine.isInitialized && engine.running) return awaitCoopFrame(waitMs, ::post, job)
                job()
                return true
            }
        }
        override val overlay get() = coopOverlay
        override fun core(): com.pokedaisy.app.companion.data.coop.CoopCore =
            MgbaCoopCore()
        override fun setHook(hook: CoopFrameHook?) { if (::engine.isInitialized) engine.coopBattles = hook }
        override val env = object : CoopGlueEnv, CoopBattleField by coopBattleField {
            override val range get() = Prefs(this@PokeDaisyActivity).coopNearbyRange
            override fun partnerName(): String {
                val st = com.pokedaisy.app.companion.coop.CoopSession.link.state.value
                val p = when (st) {
                    is com.pokedaisy.app.companion.coop.CoopState.Connected -> st.partner
                    is com.pokedaisy.app.companion.coop.CoopState.Connecting -> st.partner
                    is com.pokedaisy.app.companion.coop.CoopState.Disconnected -> st.partner
                    else -> null
                }
                return p?.name ?: com.pokedaisy.app.companion.i18n.tr("PARTNER")
            }
            override fun identity(): com.pokedaisy.app.companion.data.coop.CoopIdentity {
                val id = currentCoopPair?.ownSave ?: return com.pokedaisy.app.companion.data.coop.CoopIdentity(ByteArray(8) { 0xFF.toByte() }, 0, 0)
                return com.pokedaisy.app.companion.data.coop.CoopIdentity(id.name, if (lookSession.isFemale) 1 else 0, (id.secretId shl 16) or id.trainerId)
            }
            override fun beforeSave(): Boolean {
                val r = rom ?: return false
                val save = SavesLocation.saveFor(this@PokeDaisyActivity, Prefs(this@PokeDaisyActivity), r)
                return coopBackup(save)
            }
            override fun busyChanged(busy: Boolean) { RetroAchievements.coopBattle = busy }
            override fun playTogetherOnly() = coopLock?.ui?.value?.locked == true
            override fun pairKey() = currentCoopPair?.let { it.ownSave.key + ":" + it.partner.peer.hex }.orEmpty()
            override fun catchStore() = catchFile
            override fun log(text: String) { Log.i("pokedaisy/coop", text) }
        }
    }

    /** The running save copied into the backups folder before co-op writes to the game: true when a copy (or an equal one) is there. */
    private fun coopBackup(save: File): Boolean {
        val newest = SaveBackups.list(save).firstOrNull()
        if (SaveBackups.snapshot(save) != null) return true
        return runCatching { newest != null && SaveBackups.sameSave(newest.readBytes(), save.readBytes()) }.getOrDefault(false)
    }

    /** Stop with a suspend state if the co-op battle was restored. Otherwise boot from the battery save next time. */
    private fun stopEngineWithResume() {
        if (!coopShutdown.terminate()) {
            dropResumeState()
            engine.stop()
            return
        }
        states?.let { engine.stopWithSuspend(it.resumeFile) } ?: engine.stop()
    }

    private fun dropResumeState() {
        states?.resumeFile?.let {
            it.delete()
            com.pokedaisy.app.companion.data.SnapshotCache.fileFor(it.toOkioPath()).delete()
            RetroAchievements.progressFile(it).delete()
        }
    }

    /** A game button while a co-op overlay is up: the prompt's or wait's, kept from the game (like the QUICK MENU's). */
    private fun coopOverlayTakes(event: KeyEvent): Boolean? {
        if (!coopOverlayUp()) return null
        val code = event.keyCode
        val down = event.action == KeyEvent.ACTION_DOWN
        if (code == KeyEvent.KEYCODE_BACK) return null
        if (::hotkeys.isInitialized && hotkeysOn) {
            if (!down || event.repeatCount == 0) for (e in hotkeys.onKey(code, down)) handleHotkey(e)
            if (hotkeys.consumes(code)) return true
        }
        val key = menuKeyFor(input.buttonFor(code) ?: 0) ?: return null
        if (!down) {
            menuHeld.remove(code)
            return true
        }
        menuHeld.add(code)
        coopOverlayKey(key)
        return true
    }

    /** A co-op overlay takes the game's buttons: the battle's join prompt / wait, or FAST FORWARD TOGETHER's prompts over the game. */
    private fun coopOverlayUp(): Boolean = coopOverlay.takesKeys || coopSpeedPromptUp() != null

    /** FAST FORWARD TOGETHER's pick-list or ask, when it's over the game (one screen) and up; else null. */
    private fun coopSpeedPromptUp(): com.pokedaisy.app.companion.coop.speed.CoopSpeed? {
        val speed = coopSpeed ?: return null
        if (!coopSpeedKeys.takesKeys(speed.ui.value) || secondScreen() != null) return null
        return speed
    }

    /** A button for the co-op overlay that's up: the battle's first (it can't wait), else the speed prompt's. */
    private fun coopOverlayKey(key: MenuKey) {
        if (coopOverlay.takesKeys) { CoopBattles.takeKey(key); return }
        coopSpeedPromptUp()?.let { coopSpeedKeys.key(it.ui.value, key, it) }
    }

    /** A joystick's D-pad / stick while a co-op overlay is up: each direction that comes on is a press. */
    private fun coopMotion(event: MotionEvent): Boolean {
        val bits = GbaInput.motionBits(event) ?: return false
        val pressed = bits and coopHat.inv()
        coopHat = bits
        menuKeyFor(pressed)?.let { coopOverlayKey(it) }
        return true
    }

    /** The co-op lock of the running game (PLAY TOGETHER ONLY), null without a pairing / off retail Emerald. The later UI reads `ui` and the actions from it. */
    @Volatile var coopLock: CoopLock? = null
        private set
    /** The lock as Compose state (the overlay and the settings row follow it) and the partner it plays with. */
    private val coopLockState = androidx.compose.runtime.mutableStateOf<CoopLock?>(null)
    private val coopLockPartner = androidx.compose.runtime.mutableStateOf("")
    private var coopLockReceive: kotlinx.coroutines.Job? = null

    private fun stopCoopLock() {
        coopLockReceive?.cancel()
        coopLockReceive = null
        coopLockState.value = null
        stopCoopSpeed()
        val lock = coopLock ?: return
        coopLock = null
        if (::engine.isInitialized) engine.coopLock = null
        lock.releaseGuards()   // at once: a held game must never outlive its lock, whatever the emu thread is doing
        runOnEmu { lock.close() }
    }

    /** The co-op shared speed of the running game (FAST FORWARD TOGETHER), started and closed with [coopLock] (the shared runner). */
    private val coopSpeedRunner by lazy { com.pokedaisy.app.companion.coop.speed.CoopSpeedRunner(lookGender) }
    private val coopSpeed get() = coopSpeedRunner.speed.value
    /** The game's buttons on FAST FORWARD TOGETHER's prompts over the game (one screen). As one opens there, the game lets go of
     *  what was held (like the QUICK MENU): the prompt takes the releases. */
    private val coopSpeedKeys = com.pokedaisy.app.companion.ui.CoopSpeedKeys().apply {
        onTakeKeys = {
            if (secondScreen() == null) {
                input.releaseAll()
                coopHat = 0
            }
        }
    }

    private fun startCoopSpeed(link: com.pokedaisy.app.companion.coop.CoopLink, pair: CoopPair) {
        coopSpeedRunner.hook = engine.playback.coopSpeed
        coopSpeedRunner.start(link, pair, android.os.SystemClock::elapsedRealtime, battleBusy = { CoopGuards.battleActive() })
    }

    /** The engine's next loop turn sees no CoopSpeed and ends the shared speed itself (endSharedSpeed). */
    private fun stopCoopSpeed() = coopSpeedRunner.stop(::runOnEmu)

    /**
     * A speed control while a co-op shared speed rules (connected, or a joined battle's drop wait): taken, the engine left
     * alone. A press opens FAST FORWARD TOGETHER's pick-list while the link is up; a release, or any press during the drop
     * wait, does nothing. False = solo, the control works as always (a paired player whose partner is offline included).
     */
    private fun coopTakesSpeed(control: com.pokedaisy.app.companion.coop.speed.SpeedControl, pressed: Boolean): Boolean {
        if (!::engine.isInitialized) return false
        val connected = CoopSession.link.state.value is com.pokedaisy.app.companion.coop.CoopState.Connected
        return coopSpeedRunner.takes(control, pressed, connected) { speed ->
            runOnUiThread {
                if (coopSpeedPickerHidden()) {
                    // Two screens with the companion closed: the pick-list would open where nobody sees it (and the next press
                    // would find it open). A line on the game says where it is instead, and the pick-list stays shut.
                    speed.closePicker()
                    showHud(com.pokedaisy.app.companion.i18n.tr("OPEN THE COMPANION TO FAST FORWARD TOGETHER"), 3_000)
                } else {
                    speed.openPicker()
                    // One screen: the pick-list is over the game, under the companion's window - which goes, so it shows.
                    if (secondScreen() == null) closeCompanionWindow()
                }
            }
        }
    }

    /**
     * Two screens and the companion closed (CLOSE COMPANION), so FAST FORWARD TOGETHER's pick-list, which is the companion's
     * there, can't be seen: on its own screen it's gone, and over the game (closed while swapped) only while its window is open.
     */
    private fun coopSpeedPickerHidden(): Boolean =
        secondScreen() != null && companionClosed && !(companionOverGame.value && ::sidePanel.isInitialized && sidePanel.windowOpen)

    private fun makeCoopLock(pair: CoopPair) = CoopLock(
        CoopSession.link, com.pokedaisy.app.companion.coop.lock.CoopLockStore(filesDir.toOkioPath() / "coop" / "locks.json"),
        pair.ownSave.key, pair.partner.save.key, MgbaLockNative,
        { coopBattleField.partySize() ?: error("no core") },
        android.os.SystemClock::elapsedRealtime,
        { eventId -> CoopBattles.storyPending(eventId) },
    )

    private fun prepareCoopStart(r: File, save: File) {
        CoopGuards.reset()
        val shutdown = newCoopShutdown().also { coopShutdown = it }
        if (!FeatureFlags.coop(this)) return
        val prefs = Prefs(this)
        val code = romCode
        val rev = romRev
        val endpoint = CoopSession.bind(applicationContext, prefs)
        coopEndpoint = endpoint
        val settings = CoopGameSettings(
            startup = coopStartup,
            ownSave = { currentCoopPair?.ownSave },
            refuseBattle = ::coopRefuses,
            pauseBattles = shutdown::stopBattle,
            resumeBattles = { if (engine.running && !engine.sleeping) shutdown.resume() },
            detach = shutdown::detachAfterEndpointStop,
        )
        coopSettings = settings
        endpoint.bindGameSettings(settings)
        if (!CoopEndpointSession.mayBeRetailEmerald(code, r.takeUnless(RomArchive::isArchive)?.length() ?: 0L)) {
            endpoint.startUnsupportedGame()
            return
        }
        val artRom = romData ?: r
        coopStartup.start(lookGender, resolve = {
            withContext(Dispatchers.IO) {
                val sha = coopRetailSha1(code, rev, RomArchive.romSize(r), { RomIdentity.sha1(r) }) { RomArchive.open(r).source() }
                val selection = endpoint.lookupGame(sha, save.toOkioPath())
                // PLAY TOGETHER ONLY patches English Emerald's code: German Emerald plays together without it.
                selection to selection.decide(false).pair?.takeIf { selection.romSha1 == com.pokedaisy.app.companion.coop.EMERALD_COOP_SHA1 }?.let(::makeCoopLock)
            }
        }) { (selection, lock) ->
            if (isDestroyed || isFinishing || !engine.running) return@start
            val decision = selection.decide(gameCheats()?.hasEnabledCheats == true)
            val pair = decision.pair
            // English Emerald: the lock, presence and joined battles; German Emerald (no lock made): presence alone.
            if (pair != null && (lock != null || selection.romSha1 != com.pokedaisy.app.companion.coop.EMERALD_COOP_SHA1)) {
                currentCoopPair = pair
                // A WILD PIN changes the ROM, which co-op refuses (like cheats): any pin goes, and PIN stays greyed.
                com.pokedaisy.app.companion.WildPins.unpin()
                coopLockPartner.value = pair.partner.name
                if (lock != null) {
                    coopLock = lock
                    coopLockState.value = lock
                    lock.start()
                    engine.coopLock = lock
                    coopLockReceive = lookGender.launch { endpoint.link.messages.collect(lock::onMessage) }
                }
                startCoopSpeed(endpoint.link, pair)
                createCoopPresence(artRom, CoopPresenceChannel(endpoint.link))
                // Joined battles patch English code: CoopBattles.mayHook leaves German Emerald without them.
                CoopBattles.attach(coopApp, endpoint.link, selection.romSha1)
            }
            endpoint.startForGame(decision)
        }
    }

    private fun recoverSaveTrade(game: File): Boolean {
        if (SaveFileEdits.recover(this, Prefs(this), game)) return true
        Toast.makeText(this, ClosedSaveEdits.recoveryError(), Toast.LENGTH_LONG).show()
        return false
    }

    // ---- CLOUD SYNC (hidden: cloud/Cloud.kt) --------------------------------------------------------------------

    /** What the cloud asks over the game before it starts (or after a wake). */
    private sealed class CloudAsk {
        object Checking : CloudAsk()
        class Conflict(val o: com.pokedaisy.app.cloud.CloudSync.Outcome.Conflict) : CloudAsk()
        class Rollback(val o: com.pokedaisy.app.cloud.CloudSync.Outcome.Rollback) : CloudAsk()
        class Lease(val lease: com.pokedaisy.app.cloud.CloudLease) : CloudAsk()
        class Moved(val head: com.pokedaisy.app.cloud.CloudHead) : CloudAsk()
        class Suggest(val o: com.pokedaisy.app.cloud.CloudSync.Outcome.Suggest) : CloudAsk()
    }
    private val cloudAsk = androidx.compose.runtime.mutableStateOf<CloudAsk?>(null)
    /** The ROM the check already ran for since the game last stopped (a start after it goes ahead). */
    private var cloudCheckedFor: String? = null
    /** CLOUD SYNC is on for the running game: its GUIDE is built for the website (cloud/CloudGuides). Read on the emu thread. */
    @Volatile private var cloudGuides = false
    /** The game's save file, for the copy taken while it runs. */
    @Volatile private var cloudSave: File? = null

    /**
     * Before [r] starts: true = the start waits for the cloud (it calls [startGame] again once in step, or once the player
     * answered). False = go ahead now (no cloud, already checked, a 3DS game).
     */
    private fun cloudGate(r: File, save: File): Boolean {
        cloudSave = save
        if (romIs3ds || !com.pokedaisy.app.cloud.Cloud.allowedNow(this)) return false
        if (cloudCheckedFor == r.absolutePath) { cloudStarted(r); return false }
        cloudAsk.value = CloudAsk.Checking
        com.pokedaisy.app.cloud.Cloud.beforeLaunch(this, r) { out, lease ->
            if (isFinishing || rom != r) { cloudAsk.value = null; return@beforeLaunch }
            when (out) {
                is com.pokedaisy.app.cloud.CloudSync.Outcome.Conflict -> cloudAsk.value = CloudAsk.Conflict(out)
                is com.pokedaisy.app.cloud.CloudSync.Outcome.Rollback -> cloudAsk.value = CloudAsk.Rollback(out)
                is com.pokedaisy.app.cloud.CloudSync.Outcome.Suggest -> cloudAsk.value = CloudAsk.Suggest(out)
                else -> {
                    if (out is com.pokedaisy.app.cloud.CloudSync.Outcome.Downloaded) showHud(tr("Your newest save came from the cloud"), 2500)
                    if (lease != null) cloudAsk.value = CloudAsk.Lease(lease) else cloudGo(r)
                }
            }
        }
        return true
    }

    /** The check is done (or the player answered): start the game. */
    private fun cloudGo(r: File) {
        cloudAsk.value = null
        if (isFinishing || rom != r) return
        cloudCheckedFor = r.absolutePath
        if (tipsResumed) startGame()   // (resumed: onResume / onPause keep it)
    }

    /** The game is running: its "open on this device" lease, and a copy of its save every few minutes. */
    private fun cloudStarted(r: File) {
        com.pokedaisy.app.cloud.CloudGuides.reset()
        com.pokedaisy.app.cloud.CloudLooks.reset()
        com.pokedaisy.app.cloud.CloudMaps.reset()
        com.pokedaisy.app.cloud.CloudItems.reset()
        cloudGuides = com.pokedaisy.app.cloud.Cloud.active(this)
        com.pokedaisy.app.cloud.CloudLive.reset(this, cloudGuides)
        if (!cloudGuides) { engine.saveSettledEveryMs = 0; return }
        engine.saveSettledEveryMs = com.pokedaisy.app.cloud.CloudLimits.PLAYING_UPLOAD_MS
        com.pokedaisy.app.cloud.Cloud.gameStarted(this, r)
    }

    /** Emulator thread: the save is finished ([closed]: the core stopped). */
    private fun cloudSaveSettled(closed: Boolean) {
        val r = rom ?: return
        if (closed) {
            cloudCheckedFor = null   // the next start checks again: another device may play meanwhile
            val achievements = engine.achievementsAtStop?.let(com.pokedaisy.app.cloud.RaSnapshot::of)
            engine.achievementsAtStop = null
            com.pokedaisy.app.cloud.Cloud.afterPlay(this, r, stillOpen = false, achievements = achievements,
                guide = com.pokedaisy.app.cloud.CloudGuides.current(), logs = com.pokedaisy.app.cloud.CloudLogs.of(Prefs(this), romKey),
                look = com.pokedaisy.app.cloud.CloudLooks.current(), map = com.pokedaisy.app.cloud.CloudMaps.current(), items = com.pokedaisy.app.cloud.CloudItems.current())
        } else {
            val copy = cloudSave?.takeIf { it.isFile }?.let { runCatching { it.readBytes() }.getOrNull() } ?: return
            com.pokedaisy.app.cloud.Cloud.afterPlay(this, r, stillOpen = true, snapshot = copy,
                achievements = com.pokedaisy.app.cloud.RaSnapshot.of(RetroAchievements.state.value),
                guide = com.pokedaisy.app.cloud.CloudGuides.current(), logs = com.pokedaisy.app.cloud.CloudLogs.of(Prefs(this), romKey),
                look = com.pokedaisy.app.cloud.CloudLooks.current(), map = com.pokedaisy.app.cloud.CloudMaps.current(), items = com.pokedaisy.app.cloud.CloudItems.current())
        }
    }

    /** Back from sleep with the game held: if another device played it meanwhile, offer to close and load that save. */
    private fun cloudAfterWake(r: File) {
        com.pokedaisy.app.cloud.Cloud.movedSince(this, r) { head ->
            if (head != null && rom == r && !isFinishing) cloudAsk.value = CloudAsk.Moved(head)
        }
    }

    /**
     * A joined battle's join prompt with two screens is the companion's (FAST FORWARD TOGETHER's place) and a HUD line on the game
     * says so; on one the companion's window goes, so the prompt isn't left waiting behind it (it runs out). The game's buttons
     * answer it either way.
     */
    @androidx.compose.runtime.Composable
    private fun CoopJoinLayer() {
        val oneScreen = secondScreen() == null
        val join = coopOverlay.join
        androidx.compose.runtime.LaunchedEffect(join != null) {
            val j = join ?: return@LaunchedEffect
            if (oneScreen) closeCompanionWindow() else showHud(com.pokedaisy.app.companion.ui.coopJoinAskText(j), 3_000)
        }
    }

    /**
     * FAST FORWARD TOGETHER over the game (the HUD's ComposeView, beside the lock's overlays): on one screen the pick-list, the
     * partner's YES / NO (the game's buttons steer them, [coopOverlayTakes]) and our waiting line, with a NO / no answer as a
     * HUD line; with two screens the companion shows them all. Either way the touch FF button lights while the shared speed is
     * past 1x.
     */
    @androidx.compose.runtime.Composable
    private fun CoopSpeedLayer() {
        val speed = coopSpeedRunner.speed.collectAsState().value ?: return
        val ui by speed.ui.collectAsState()
        val oneScreen = secondScreen() == null
        // The partner's ask can't wait behind the companion's window (it runs out): the window goes. With two screens the ask
        // is on the companion, and a HUD line on the game says so (like PLAY TOGETHER ONLY's proposal).
        com.pokedaisy.app.companion.ui.CoopSpeedOverlay(speed, coopLockPartner.value, coopSpeedKeys, promptsHere = oneScreen,
            showNotice = { showHud(it, 3_000) }, onAsked = ::closeCompanionWindow)
        // While linked the touch FF shows the shared speed, from the link's first frame (a solo FF left lit goes out at 1x).
        val linked = CoopSession.link.state.collectAsState().value is com.pokedaisy.app.companion.coop.CoopState.Connected
        androidx.compose.runtime.LaunchedEffect(ui.shared, linked) {
            if (linked && ::touchControls.isInitialized) touchControls.ffOn = ui.shared > 100
        }
    }

    @androidx.compose.runtime.Composable
    private fun CloudLayer() {
        val ask = cloudAsk.value ?: return
        val r = rom ?: return
        val m = com.pokedaisy.app.companion.ui.rememberGbaTextMetrics()
        fun answer(keepLocal: Boolean?) {
            cloudAsk.value = CloudAsk.Checking
            com.pokedaisy.app.cloud.Cloud.resolve(this, r, keepLocal) { cloudGo(r) }
        }
        when (ask) {
            CloudAsk.Checking -> com.pokedaisy.app.cloud.CloudChecking(m) { if (com.pokedaisy.app.cloud.Cloud.skipLaunch()) cloudGo(r) }
            is CloudAsk.Conflict -> com.pokedaisy.app.cloud.CloudConflictWindow(
                ask.o.game.title, ask.o.local.summary, ask.o.head, ask.o.first, m,
                onLocal = { answer(true) }, onCloud = { answer(false) }, onLater = { answer(null) },
            )
            is CloudAsk.Rollback -> com.pokedaisy.app.cloud.CloudRollbackWindow(
                ask.o.local.summary, ask.o.head, m, onUpload = { answer(true) }, onCloud = { answer(false) }, onLater = { answer(null) },
            )
            is CloudAsk.Lease -> com.pokedaisy.app.companion.ui.OptionConfirm(
                tk("OPEN ON ANOTHER DEVICE"),
                tr("This game is open on {0}. If you play here too, one of the two saves becomes a conflict to pick from later.", ask.lease.deviceName),
                tk("PLAY HERE"), m, onConfirm = { cloudGo(r) }, onDismiss = { cloudAsk.value = null; com.pokedaisy.app.cloud.Cloud.launchCancelled(r); exitGame() },
                cancelLabel = tk("CANCEL"),
            )
            is CloudAsk.Suggest -> com.pokedaisy.app.companion.ui.OptionConfirm(
                tk("USE THIS SAVE?"),
                tr("There's no save of this game yet, but the cloud has one of {0}, from {1}. Use it here? A new version of a game can usually load the old one's save.", ask.o.from.title, ask.o.from.deviceName),
                tk("USE IT"), m,
                onConfirm = {
                    cloudAsk.value = CloudAsk.Checking
                    com.pokedaisy.app.cloud.Cloud.copyInto(this, r, ask.o.from.gameKey, null, ask.o.from) { cloudGo(r) }
                },
                onDismiss = { cloudGo(r) }, cancelLabel = tk("START FRESH"),
            )
            is CloudAsk.Moved -> com.pokedaisy.app.companion.ui.OptionConfirm(
                tk("PLAYED ON ANOTHER DEVICE"),
                tr("{0} saved this game since you put this device down. Close the game here and load that save?", ask.head.deviceName),
                tk("CLOSE AND LOAD"), m,
                onConfirm = {
                    cloudAsk.value = null
                    view.unbindCoreBlocking()
                    stopEngineWithResume()
                    startGame()
                },
                onDismiss = { cloudAsk.value = null }, cancelLabel = tk("KEEP PLAYING"),
            )
        }
    }

    /** Starts the loaded ROM's engine, resuming where it was left; false with no ROM. */
    private fun startGame(): Boolean {
        val r = rom ?: return false
        n3ds?.let {
            // AUTO STATE, as the other games' below: RESUME GAMES off has no target.
            it.autoStateEveryMs = Prefs(this).autoStateMinutes * 60_000L
            it.autoStateTarget = { n3dsResumeTarget(it) }
            it.start()
            return true
        }
        val st = states ?: return false
        applyGameClock()
        if (isFinishing || !engine.sleeping && !recoverSaveTrade(r)) {
            finish()
            return false
        }
        AudioEffects.load(Prefs(this))
        AudioEffectsTrack.open(this)
        // AUTO STATE: only with RESUME GAMES on (the snapshot is what a launch resumes from).
        Prefs(this).let { p -> engine.autoStateEveryMs = if (p.autoResume) p.autoStateMinutes * 60_000L else 0L }
        val save = SavesLocation.saveFor(this, Prefs(this), r)
        engine.ndsCore = dsCoreId   // DS CORE (pickDsCore)
        syncGbaSlot(r)
        // Cheats may have changed in the library's Settings since the game was last up.
        syncCheats(reread = true)
        // Back from sleep: the game held on its frame (onPause) and goes on from it. The state written as it went to
        // sleep is used up, as a resume's is once loaded.
        if (engine.sleeping) {
            coopShutdown.resume()   // [pauseGame] ended any joined battle before the sleep: battles may start again
            engine.wake()
            st.files.removeState(st.files.resumeFile)
            cloudAfterWake(r)
            return true
        }
        // CLOUD SYNC: the save brought in step before the game opens it (a few seconds at most; a conflict asks).
        if (cloudGate(r, save)) return true
        prepareCoopStart(r, save)
        // Auto-resume from wherever was written most recently: normally that's
        // the auto-suspend snapshot from the last close, but if that session
        // ended in a crash instead of a clean close (stale/missing resumeFile),
        // fall back to the newest manual save slot instead. Stage the winner
        // into resumeFile itself so the one-shot "load then delete" below only
        // ever touches that dedicated file, never a numbered slot.
        // A fresh boot stays fresh across crashes until a new automatic snapshot commits.
        if (st.freshBootFile.exists()) {
            st.files.removeState(st.files.resumeFile)
            waitForPlay()
            engine.start(romData ?: r, save, null)
            view.postDelayed({ startMessage()?.let { showHud(it, LONG_MESSAGE_MS) } }, 1500)
            return true
        }
        // RESUME GAMES off: a launch boots from the save (the title screen); only coming back to
        // this still-open game (after HOME / another app) picks up its suspend state.
        val launch = freshLaunch
        freshLaunch = false
        if (launch && !Prefs(this).autoResume) {
            com.pokedaisy.app.companion.data.StateResume.startFresh(st.files)
            waitForPlay()
            engine.start(romData ?: r, save, null)
            view.postDelayed({ startMessage()?.let { showHud(it, LONG_MESSAGE_MS) } }, 1500)
            return true
        }
        // DS CORE changed since a DS game was left: the state its core left waits beside (SaveStates.parkedResume);
        // the core about to run takes its own back when the game has no other resume state.
        if (romIsNds && !st.resumeFile.let { it.isFile && it.length() > 0 }) {
            SaveStates.parkedResume(st.resumeFile, engine.ndsCore).takeIf { it.isFile }?.let {
                runCatching { st.files.moveState(it.toOkioPath(), st.files.resumeFile) }
            }
        }
        val resume = runCatching { com.pokedaisy.app.companion.data.StateResume.stage(st.files) }
            .getOrNull()?.let { File(it.toString()) }
        // The companion's data as that state left it, until the game's own is read (a few KB).
        // Not over live data (back from HOME: the game was never closed).
        if (resume != null && !telemetry.snapshot.value.hasData) {
            com.pokedaisy.app.companion.data.SnapshotCache.read(resume.toOkioPath())?.let { telemetry.showCached(it) }
        }
        // Resumed from a state: the player was in the game (a menu included). A boot: the title screen first.
        if (resume != null) nowPlaying() else waitForPlay()
        engine.start(romData ?: r, save, resume)
        if (!engine.running) telemetry.dropCached()
        view.postDelayed({ startMessage()?.let { showHud(it, LONG_MESSAGE_MS) } }, 1500)
        return true
    }

    /** What a start has to say: what went wrong, else once a game that it's on another speed than 1x (and what that leaves
     * of its sound) - not again each time the player comes back from HOME. */
    private fun startMessage(): String? = engine.lastError ?: engine.lastNotice
        ?: engine.startSpeedNotice?.takeIf { speedSaidFor != romKey }?.also { speedSaidFor = romKey }
    private var speedSaidFor = ""

    /** Requests originate between frames; common sampling owns capture, decode, coalescing and delivery. */
    private fun startSample(e: EmulatorEngine) {
        if (::engine.isInitialized && engine === e) e.playback.sample()
    }

    override fun onDestroy() {
        SaveStates.openGames.decrementAndGet()
        if (::engine.isInitialized) engine.playback.quiesce()
        if (::touchControls.isInitialized) touchControls.releaseInputWindows()
        stopListeningForFold()
        gameTips.detach()
        Hotkeys.dsActive = { false }
        Hotkeys.dsOwnKeys = { emptySet() }
        endN3ds(resume = true)
        catchGames?.close()
        web?.close()
        web = null
        if (com.pokedaisy.app.companion.WebCompanionControl.host === webHost) com.pokedaisy.app.companion.WebCompanionControl.host = null
        // Not the next game's, whose activity may have started already.
        if (com.pokedaisy.app.companion.CatchGames.source === catchGames) com.pokedaisy.app.companion.CatchGames.source = null
        com.pokedaisy.app.companion.WildPins.host = null
        com.pokedaisy.app.companion.WildPins.setPinned(null)
        fieldLevelUpAll.close()
        // Gone while the game slept (onPause held it): stop it now, as a close would have.
        if (::engine.isInitialized && engine.running) {
            view.unbindCoreBlocking()
            stopEngineWithResume()
        } else if (coopEndpoint != null) coopShutdown.terminate()
        readAloud.release()
        ffMusicRenderer?.stop()
        ffMusicRenderer = null
        clickSound?.release()
        clickSound = null
        RetroAchievements.onUnlockSound = null
        unlockSound?.release()
        unlockSound = null
        stageOwner?.destroy()
        stageOwner = null
        stageRecomposer.cancel()
        stageRecomposing.cancel()
        stopCoopPresence()
        lookGender.cancel()
        lookSession.close()
        playScope.cancel()
        com.pokedaisy.app.companion.ui.GameStart.waiting = false
        if (::engine.isInitialized) engine.playback.close()
        super.onDestroy()
    }

    override fun onPause() {
        companionTriggers.clear()
        super.onPause()
        tipsResumed = false
        com.pokedaisy.app.companion.FeatureTips.scheduler?.save()
        // Android's pause around moving this activity to the other screen (moveToDisplay): the game runs on.
        val moving = movingSince != 0L && android.os.SystemClock.uptimeMillis() - movingSince < MOVE_PAUSE_MS
        movingSince = 0L
        if (moving) { movePause = true; return }
        if (::touchControls.isInitialized) touchControls.holdInputWindows()
        setBottomFocus(false)
        readAloud.stop()
        // CUSTOMIZE over the game closes with what's picked (each pick is saved already, like a SETTINGS row).
        closeCustomize(keep = true)
        pauseGame()
        // An app covered on the second screen comes back while the game isn't up.
        SecondScreenHolder.uncoverApp()
    }

    override fun onStart() {
        super.onStart()
        stageRecomposer.resumeCompositionFrameClock()
        lifecycleStarted = true
        web?.pause(false)
    }

    override fun onStop() {
        // Nothing on the stage is seen: its animations wait, as a window's own recomposer has them do (blinks and bobs went
        // on behind HOME, and Android counts an unseen app's work against it).
        stageRecomposer.pauseCompositionFrameClock()
        lifecycleStarted = false
        web?.pause(true)
        // Left on its own feet: a kit's game that didn't crash (GameKitFiles.gameStarting).
        if (kitMarked) GameKitFiles.gameSettled(this)
        super.onStop()
        // The move's pause turned out to be a real one: stop the game as onPause would have.
        if (movePause) { movePause = false; if (::touchControls.isInitialized) touchControls.holdInputWindows(); pauseGame() }
    }

    private fun startPlayClock() {
        playClock?.cancel()
        playTime.tick(false) // starts the clock: time before this never counts
        playClock = playScope.launch {
            while (true) {
                kotlinx.coroutines.delay(30_000)
                playTime.tick(gamePlaying())
            }
        }
    }

    private fun stopPlayClock() {
        playClock?.cancel()
        playClock = null
        playTime.tick(gamePlaying())
        playTime.flush()
    }

    private fun gamePlaying() = ::engine.isInitialized && engine.running && !engine.sleeping

    /** Everything onPause does: the game stops (or holds, asleep), its listeners and the second screen go. */
    private fun pauseGame() {
        if (::engine.isInitialized) {
            gameActions.cancelTouch()
            engine.rewindHold.revoke()
        }
        stopPlayClock()
        ffMusicRenderer?.hold(true)
        AudioEffectsTrack.close(this)
        keyCapture.cancel()
        displayListenerRegistered = false
        invalidateSecondScreen()
        runCatching { displayManager.unregisterDisplayListener(displayListener) }
        runCatching { inputManager.unregisterInputDeviceListener(inputDeviceListener) }
        runCatching { unregisterReceiver(batteryReceiver) }
        presentation?.let { it.dismiss(); it.releaseContent() }
        presentation = null
        SecondScreenHolder.close()
        ffMusicPlayer.release()
        // A 3DS game holds between two frames (its own thread, its surfaces may go meanwhile); it stops in onDestroy.
        n3ds?.let {
            it.setPaused(true)
            exportN3dsSave(it.titleId, n3dsSaveCopy)
            // RESUME GAMES: the game may not come back from the background (Android takes the memory); leaving it for
            // good writes its own (endN3ds).
            if (!isFinishing) n3dsResumeTarget(it)?.let { (state, save) -> it.saveResume(state, save) }
            view.onPause()
            return
        }
        if (::engine.isInitialized && romKey.isNotEmpty()) {
            Prefs(this).setSpeedIndexFor(romKey, engine.savedSpeedIndex)
        }
        // The screen went off: the game holds on its frame with the core up and goes on from there on wake
        // (EmulatorEngine.sleep; startGame wakes it). HOME, another app or closing the game stop it as before.
        // Restore a joined battle before sleeping, or before tearing down a game that won't stay asleep.
        // No engine: onCreate let go of the game before one was made (a ROM that couldn't load, loadRom's finish()) and
        // Android pauses the activity anyway (Crashlytics: "lateinit property engine has not been initialized").
        if (!::engine.isInitialized) { view.onPause(); return }
        val held = coopShutdown.saveIfRestored {
            val asleep = !(getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isInteractive
            asleep && states?.let { engine.sleep(it.resumeFile) } == true
        }
        if (!held) {
            // Before the engine frees the frame buffer the GL thread draws from.
            view.unbindCoreBlocking()
            stopEngineWithResume()
        }
        view.onPause()
    }

    /** Battery level for the companion's SETTINGS title and the status bar (see DeviceBattery). */
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onBattery(intent)
    }

    private fun onBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        DeviceBattery.status.value = BatteryStatus(level * 100 / scale, charging)
        intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }?.let { batteryTempC = it / 10f }
    }

    /**
     * Puts the game and the companion on the screens: with a second screen the
     * game here and the companion there - or the other way round with SWAP
     * SCREENS (a device whose main display is its bottom screen); with one, the
     * game here and the companion in its side panel. The screens swap their
     * contents, not the activity: the stage (game view included - a
     * GLSurfaceView makes a new GL thread when it's attached again, see
     * EmulatorView's bindCore) moves into the second screen's window and a
     * companion becomes this activity's content.
     */
    /**
     * The player closed the companion (SETTINGS > CLOSE COMPANION): its screen is the device's until BACK. With SWAP
     * SCREENS that's the main one, so this activity moves to the second screen meanwhile (the game its content).
     */
    private var companionClosed = false
    /** A DS game's bottom display (touch screen or companion), while it's up. */
    private var dsBottom: NdsBottomHost? = null

    /**
     * Closed while swapped: the game has the second screen to itself and the companion opens over it, as on one screen
     * (the side panel's tab, the HUD's COMPANION), its SETTINGS offering OPEN COMPANION. Compose state for that button.
     */
    private val companionOverGame = androidx.compose.runtime.mutableStateOf(false)

    /** The companion back on its own screen (the game back to the main screen first if it moved off it; the screens are
     *  arranged again once it's there, onConfigurationChanged). */
    private fun reopenCompanion() {
        if (!companionClosed) return
        companionClosed = false
        if (!Screens.isOnMainDisplay(this)) moveToDisplay(Display.DEFAULT_DISPLAY)
        syncPresentation()
    }

    /** A DS game with no second screen for its touch screen (GitHub #244): held upright it goes where the companion would
     * ([DsTouchPane], the dock under the game), the companion behind its COMPANION switch; sideways DS LAYOUT places it
     * ([syncDsStage]). Compose state, set by [syncPresentation]. */
    private val dsOneScreen = androidx.compose.runtime.mutableStateOf(false)

    /** [dsOneScreen]'s companion put aside for a screen the game needs, not by the player ([syncDsBottomForBattle]). */
    private val dsCompanionAside = androidx.compose.runtime.mutableStateOf(false)

    /** The stylus on the main picture, in a game played there ([romPlaysLower]). What starts off the DS's own screen goes on to
     * whatever else a touch there does. */
    @Suppress("ClickableViewAccessibility")
    private fun mainStylus(v: View, e: android.view.MotionEvent): Boolean {
        if (!romPlaysLower) return false
        return when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> {
                val at = (v as EmulatorView).dsPoint(e.x, e.y)
                MgbaCore.pkNdsTouch(at != null, at?.first ?: 0, at?.second ?: 0)
                at != null || e.actionMasked == android.view.MotionEvent.ACTION_MOVE
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> { MgbaCore.pkNdsTouch(false, 0, 0); true }
            else -> true
        }
    }

    /** Counts [dsCompanionPicked]'s changes: the pref alone is nothing Compose sees, so the pane kept the value from before a
     * tap on COMPANION and a screen the game needed later looked like no change to it. */
    private val dsCompanionPicks = androidx.compose.runtime.mutableIntStateOf(0)

    /** Whose answer it is: Conquest's (2), Mystery Dungeon's (1), every other DS game's (0). */
    private val dsCompanionPickOwner get() = if (romPlaysLower) 2 else if (romPmdExplorers) 1 else 0
    private var dsCompanionPickedOf = -1
    private var dsCompanionPickedCached: Boolean = false

    /** Which of the two the player left up, in the running DS game: the companion, else the touch screen. */
    private var dsCompanionPicked: Boolean
        get() {
            dsCompanionPicks.intValue
            val own = dsCompanionPickOwner
            if (dsCompanionPickedOf != own) {
                dsCompanionPickedCached = when (own) {
                    2 -> Prefs(this).dsBottomCompanionConquest
                    1 -> Prefs(this).dsBottomCompanionPmd
                    else -> Prefs(this).dsBottomCompanion
                }
                dsCompanionPickedOf = own
            }
            return dsCompanionPickedCached
        }
        set(on) {
            val own = dsCompanionPickOwner
            when (own) {
                2 -> Prefs(this).dsBottomCompanionConquest = on
                1 -> Prefs(this).dsBottomCompanionPmd = on
                else -> Prefs(this).dsBottomCompanion = on
            }
            dsCompanionPickedCached = on
            dsCompanionPickedOf = own
            dsCompanionPicks.intValue++
        }

    @androidx.compose.runtime.Composable
    private fun dsOrCompanion(companion: @androidx.compose.runtime.Composable () -> Unit) {
        if (dsOneScreen.value) DsTouchPane(
            dsCompanionPicked && !dsCompanionAside.value,
            { on -> dsCompanionPicked = on; dsCompanionAside.value = false },
            companionSwitchShown.value, companion,
        )
        else companion()
    }

    /** The display this activity was on at the last [syncPresentation]: a move to another one re-arranges the screens. */
    private var shownOnDisplay = Display.DEFAULT_DISPLAY

    private fun syncPresentation() {
        if (!::engine.isInitialized) return
        val target: Display? = secondScreen()
        // A DS game's touch screen stays up whatever CLOSE COMPANION says: the companion is on the game's screen, as on
        // one-screen devices. SWAP SCREENS trades its two screens like a GBA game's: the top one (the stage) goes to
        // the second display, the touch screen with its COMPANION toggle (NdsBottomHost) to this one.
        val swap = target != null && Screens.swapped(this, Prefs(this), target) && !debugMirror
        shownOnDisplay = Screens.displayOf(this)
        // The companion closed, or this activity off the main screen (the companion closed while swapped, or on its
        // way back from there): the game alone, here. A Presentation can't share this activity's display.
        if (((companionClosed && !twoScreenGame) || shownOnDisplay != Display.DEFAULT_DISPLAY) && target != null) {
            setBottomFocus(false)
            presentation?.let { it.dismiss(); it.releaseContent() }
            presentation = null
            SecondScreenHolder.close()
            showStage()
            // Closed while swapped, the game on the second screen: the companion opens over it there, as on one screen.
            // It fills that screen (the companion's own, on a device like the Thor), whatever COMPANION VIEW says.
            val over = companionClosed && shownOnDisplay != Display.DEFAULT_DISPLAY && !debugMirror
            companionOverGame.value = over
            sidePanel.setFullScreen(over)
            syncSingleScreen(over)
            return
        }
        companionOverGame.value = false
        sidePanel.setFullScreen(false)
        val current = presentation
        if (current != null && target != null && current.display.displayId == target.displayId &&
            current.isShowing && swap == (mainCompanion != null)
        ) return
        // The buttons come back from a companion that goes away or moves. One screen (no presentation, none to make) moves
        // nothing: a phone's onDisplayChanged (its refresh rate switching as a button is pressed) brought TO COMPANION's
        // buttons straight back to the game (Discord, 1.7.1-beta.5: Monomyth and Emerald, a phone upright in a controller).
        if (current != null || target != null) setBottomFocus(false)
        current?.let { it.dismiss(); it.releaseContent() }
        presentation = null
        SecondScreenHolder.close()
        dsBottom = null
        syncOrientation(target != null)
        // One screen and a DS game: its touch screen takes the companion's place, the side panel locked beside the game.
        val oneScreen = romIsNds && target == null && !debugMirror
        // Only as it starts: a phone comes by here again whenever its refresh rate changes, mid-menu too.
        if (oneScreen && !dsOneScreen.value) {
            dsCompanionAside.value = false
            dsBottomBattle = DsBottomBattle()
        }
        dsOneScreen.value = oneScreen
        // One screen: the companion goes in a panel beside / under the game instead
        // (not with the debug mirror, which already shows it there).
        syncSingleScreen((target == null || twoScreenGame) && !debugMirror)
        if (swap) showMainCompanion() else showStage()
        if (target == null) return
        presentation = runCatching {
            DualScreenPresentation(this, target) { ctx ->
                if (swap) stage
                // A DS game: its touch screen down here (NdsBottomFrame), or the companion in its place - the player's
                // pick, switched from either (NdsBottomHost); the companion's window over the game above stays too.
                else if (twoScreenGame) dsBottomHost(ctx) {
                    DualScreenPresentation.companionView(
                        ctx, telemetry, stateSlots, companionSettings, battleInput, companionBack, playClick, RetroAchievements,
                        initialTab = companionStartTab, initialSettingsRow = companionStartRow, statusBar = companionStatusBar, itemUse = itemUse, fly = flyAction, askForSupport = askForSupport, gamePick = gamePick, shareBestEffort = shareBestEffort, quickActions = quickActions,
                        keys = bottomKeys, focus = { bottomFocus.value }, onBattleMenu = ::onCompanionBattleMenu,
                    )
                }
                else DualScreenPresentation.companionView(
                    ctx, telemetry, stateSlots, companionSettings, battleInput, companionBack, playClick, RetroAchievements,
                    initialTab = companionStartTab, initialSettingsRow = companionStartRow, statusBar = companionStatusBar, itemUse = itemUse, fly = flyAction, askForSupport = askForSupport, gamePick = gamePick, shareBestEffort = shareBestEffort, quickActions = quickActions,
                    keys = bottomKeys, focus = { bottomFocus.value },
                )
            }.also { p ->
                p.onBarsShowing = { SecondScreenHolder.coverApp(this, target) }
                p.onTouched = { battleButtons.touched(); if (swap) com.pokedaisy.app.companion.ui.HudFade.tapped(); screenTouched(companion = !swap) }
                p.show()
            }
        }.onFailure { Log.w("pokedaisy", "presentation failed", it) }.getOrNull()
        if (presentation != null) SecondScreenHolder.open(this, target)
        companionStartTab = ""
        companionStartRow = null
        if (presentation == null && swap) {
            // The game has to be somewhere: back here, the companion beside it.
            showStage()
            syncSingleScreen(!debugMirror)
        }
    }

    /** The second display the companion goes on, or null: none, or SINGLE SCREEN keeps the game to this one. */
    private fun secondScreen(): Display? {
        val second = if (displayListenerRegistered) {
            val cached = secondScreenDisplay
            if (secondScreenCached && (cached == null || cached.isValid)) cached
            else Screens.second(this).also {
                secondScreenDisplay = it
                secondScreenCached = true
            }
        } else {
            // While DisplayListener is unregistered (paused/creating), keep a short TTL cache for Settings getters.
            val now = android.os.SystemClock.uptimeMillis()
            secondScreenAsked.takeIf { now - it.first < 500 }?.second ?: Screens.second(this).also { secondScreenAsked = now to it }
        }
        return second?.takeIf { !Prefs(this).singleScreen }
    }
    private fun invalidateSecondScreen() {
        secondScreenCached = false
        secondScreenDisplay = null
        secondScreenAsked = 0L to null
    }
    private var displayListenerRegistered = false
    private var secondScreenCached = false
    private var secondScreenDisplay: Display? = null
    private var secondScreenAsked: Pair<Long, Display?> = 0L to null

    /** The companion on the game's screen: beside the game held sideways, under it upright - and on a foldable half
     * open, on the other side of the hinge (FOLD LAYOUT: below it in TABLETOP, on the right page in BOOK). */
    private fun syncSingleScreen(on: Boolean) {
        singleScreen = on
        hudSingleScreen.value = on
        val portrait = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        val fold = foldPosture().takeIf { on }
        foldActive = fold
        val tabletop = fold?.kind == com.pokedaisy.app.companion.FoldPosture.Kind.TABLETOP
        val book = fold?.kind == com.pokedaisy.app.companion.FoldPosture.Kind.BOOK
        // TABLETOP is the upright panel at the hinge whichever way the phone is held; BOOK the side panel at the hinge.
        val under = tabletop || (portrait && !book)
        portraitPanel.hinge = if (tabletop) fold!!.start..fold.end else null
        sidePanel.book = if (book) fold!!.start..fold.end else null
        // Off first, so the two never hold the game's margins at once.
        if (under) sidePanel.setEnabled(false) else portraitPanel.setEnabled(false)
        sidePanel.setEnabled(on && !under)
        portraitPanel.setEnabled(on && under)
        // Upright, the game drops its overlay (and gets it back sideways); a DS game's screens are arranged for the way
        // it's held (syncGameScreen's syncDsStage).
        syncGameScreen()
        // The touch controls' own layout for the way the phone is held.
        syncTouchControls()
    }

    // --- FOLD LAYOUT ---------------------------------------------------------------

    /** The hinge Jetpack WindowManager last reported for this window (null: none - not a foldable, or folded shut). */
    private var foldFeature: androidx.window.layout.FoldingFeature? = null

    /** The fold layout in use since the last [syncSingleScreen] (null: the usual one-screen layouts). */
    private var foldActive: com.pokedaisy.app.companion.FoldPosture? = null

    private val foldTracker by lazy {
        androidx.window.java.layout.WindowInfoTrackerCallbackAdapter(androidx.window.layout.WindowInfoTracker.getOrCreate(this))
    }
    private val foldListener = androidx.core.util.Consumer<androidx.window.layout.WindowLayoutInfo> { info -> onWindowLayout(info) }
    private var foldListening = false

    /** The stage resized with a hinge about (unfolding, a rotation): the hinge is placed again in its new size. */
    private val foldRelayout = View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
        if (foldFeature != null && (r - l != or - ol || b - t != ob - ot)) stage.post { syncSingleScreen(singleScreen) }
    }

    /** Starts listening for the hinge (onResume; it reports the current one at once). */
    private fun listenForFold() {
        if (foldListening) return
        if (::stage.isInitialized) {
            stage.removeOnLayoutChangeListener(foldRelayout)
            stage.addOnLayoutChangeListener(foldRelayout)
        }
        foldListening = runCatching {
            foldTracker.addWindowLayoutInfoListener(this, androidx.core.content.ContextCompat.getMainExecutor(this), foldListener)
        }.onFailure { Log.w("pokedaisy", "no window layout info", it) }.isSuccess
    }

    private fun stopListeningForFold() {
        if (!foldListening) return
        foldListening = false
        runCatching { foldTracker.removeWindowLayoutInfoListener(foldListener) }
    }

    /** The hinge moved, opened, closed or went flat: lay the screen out again (on the UI thread). */
    private fun onWindowLayout(info: androidx.window.layout.WindowLayoutInfo) {
        val f = info.displayFeatures.filterIsInstance<androidx.window.layout.FoldingFeature>().firstOrNull()
        if (f != null) {
            val prefs = Prefs(this)
            if (!prefs.foldSeen) prefs.foldSeen = true
        }
        if (f == foldFeature) return
        foldFeature = f
        if (::sidePanel.isInitialized && ::portraitPanel.isInitialized) syncSingleScreen(singleScreen)
    }

    /** FOLD LAYOUT's posture now, in the stage's coordinates; null = off, no hinge, or not one to lay out around. */
    private fun foldPosture(): FoldPosture? {
        val prefs = Prefs(this)
        val mode = prefs.foldMode
        if (!::stage.isInitialized || mode == FoldMode.OFF || debugMirror) return null
        val f = foldFeature ?: return null
        val at = IntArray(2)
        stage.getLocationInWindow(at)
        val w = stage.width.takeIf { it > 0 } ?: window.decorView.width
        val h = stage.height.takeIf { it > 0 } ?: window.decorView.height
        val b = f.bounds
        return FoldPosture.of(
            halfOpened = f.state == FoldingFeature.State.HALF_OPENED,
            separating = f.isSeparating,
            horizontal = f.orientation == FoldingFeature.Orientation.HORIZONTAL,
            left = b.left, top = b.top, right = b.right, bottom = b.bottom,
            stageX = at[0], stageY = at[1], stageW = w, stageH = h,
            foldMode = mode,
        )
    }

    /** The touch controls' upright layout: a phone held upright with the companion under the game - not a foldable
     * in TABLETOP held sideways, whose game half is landscape, nor with the buttons on both sides of the companion. */
    private val touchUpright: Boolean
        get() = ::portraitPanel.isInitialized && portraitPanel.enabled && !portraitPanel.controlsBesideCompanion &&
            (!portraitPanel.tabletop || resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT)

    /** Locked to landscape with a second screen (the Thor's top one); else ROTATION decides (AUTO: the device's rotation). */
    private fun syncOrientation(twoScreens: Boolean) {
        val want = if (twoScreens || debugMirror) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else when (Prefs(this).gameRotation) {
            com.pokedaisy.app.companion.GameRotation.SIDEWAYS -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            com.pokedaisy.app.companion.GameRotation.UPRIGHT -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            com.pokedaisy.app.companion.GameRotation.AUTO -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER
        }
        if (requestedOrientation != want) requestedOrientation = want
    }

    // A rotation (configChanges keeps the activity, and the game, running through it).
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        // The touch controls' input windows keep frozen resources: another thread's windows can't take a configuration
        // update from this one (Samsung's Android makes one, a crash on rotations in 1.5.0: TouchInputWindows).
        if (::touchControls.isInitialized) touchControls.inputWindowsConfigurationChanged()
        super.onConfigurationChanged(newConfig)
        Trail.note { "game screen changed: ${newConfig.screenWidthDp}x${newConfig.screenHeightDp} dp, " +
            if (newConfig.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT) "upright" else "sideways" }
        // AUTO dark mode follows the device's (uiMode is in configChanges: the game keeps running).
        com.pokedaisy.app.companion.ui.theme.DarkMode.systemDark =
            newConfig.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        if (::sidePanel.isInitialized) syncSingleScreen(singleScreen)
        followDisplay()
        // A 3DS game turned: its surfaces may have to change (a moment later, once the turn has settled).
        if (romIs3ds) window.decorView.let { it.removeCallbacks(n3dsTurnCheck); it.postDelayed(n3dsTurnCheck, N3DS_TURN_DELAY_MS) }
    }

    /**
     * Moves this activity to [displayId] (CLOSE COMPANION while swapped, BACK from there). Android delivers that as a
     * new intent, with a pause and a resume around it: the game keeps running through those ([movePause]).
     */
    private fun moveToDisplay(displayId: Int) {
        movingSince = android.os.SystemClock.uptimeMillis()
        val moved = Screens.moveToDisplay(this, displayId)
        if (!moved) movingSince = 0L
        CrashReports.breadcrumb("move to display $displayId: ${if (moved) "asked" else "refused"}")
    }

    /** When [moveToDisplay] asked Android to move this activity (0 = not moving). */
    private var movingSince = 0L

    /** onPause let the game run on: it was [moveToDisplay]'s pause, which onResume (or a real stop, onStop) ends. */
    private var movePause = false

    /** Moved to the other screen (CLOSE COMPANION while swapped, BACK from there): the screens' contents follow. */
    private fun followDisplay() {
        if (Screens.displayOf(this) == shownOnDisplay) return
        syncPresentation()
        val decor = window.decorView
        decor.removeCallbacks(refocus)
        decor.postDelayed(refocus, REFOCUS_DELAY_MS)
    }

    /**
     * Android can lose this window's focus on the way to another display: the Thor's input dispatcher asked to focus it
     * while its input info still named the old display ("Found window ... in display 0, but it should belong to display
     * 4"), dropped the focus, and never asked again - the game took no buttons until it was closed. Flipping the window
     * unfocusable and back makes the window manager ask again.
     */
    private val refocus = Runnable {
        if (isFinishing || hasWindowFocus()) return@Runnable
        Log.i("pokedaisy", "no focus after a display move: asking again")
        CrashReports.breadcrumb("no focus after a display move: asking again")
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        window.decorView.post { window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) }
    }

    // A move between two screens of one size changes no configuration; the moved activity gets the focus.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        CrashReports.breadcrumb("game window focus: $hasFocus (display ${Screens.displayOf(this)})")
        if (hasFocus) followDisplay()
        else if (::engine.isInitialized) {
            cancelRewindForOverlay()
            // The OS may deliver UP to another window. Reset the old parser's owners before focus returns.
            if (::hotkeys.isInitialized) hotkeys.releaseAll().forEach(::handleHotkey)
            gameActions.cancelHardware()
        }
    }

    /** The game's stage as this activity's content (dropping the swapped companion). */
    private fun showStage() {
        if (stage.parent != null && mainCompanion == null) return
        mainCompanion = null
        mainCompanionOwner?.destroy()
        mainCompanionOwner = null
        (stage.parent as? android.view.ViewGroup)?.removeView(stage)
        setContentView(stage)
    }

    /** A game with a touch screen of its own (DS, 3DS): on two screens that screen goes where a GBA game's companion
     * would, the companion behind its COMPANION switch ([NdsBottomHost]). */
    private val twoScreenGame get() = romIsNds || romIs3ds

    /** [syncDsBottomForBattle]'s state: whether it turned the second display to the touch screen. */
    private var dsBottomBattle = DsBottomBattle()

    /**
     * Two screens, a DS / 3DS game with the companion on the second display: a battle's bag or party is the game's own
     * screen, on the touch screen the companion covers ([DsBottomBattle]). Not for a party the companion picks from
     * itself ([BattleInput.canSwitch]). The same for a DS game's screens outside battles that only the touch screen has
     * (HeartGold's main menu: the top one stays black), and on one screen held upright, where the companion and the touch
     * screen share a place too ([dsOrCompanion]). UI thread.
     */
    private fun syncDsBottomForBattle(input: Int) {
        val host = dsBottom
        if (!twoScreenGame || host == null && !dsOneScreen.value) return
        val up = input == com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN ||
            // A 3DS double battle's "which target": its touch screen's alone.
            (romIs3ds && input == com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT) ||
            (input == com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN && !battleInput.canSwitch)
        // A DS prompt the game answers on its touch screen: the move-learning ones, "Use next Pokémon?". The touch bit
        // debounced as the one-screen layouts take it (DsFieldStateTracker: a frame's flicker doesn't count) and the
        // battle state as the emu thread reads it now: the snapshot's lags a sample behind, and a bag / party the
        // companion steers would read as a prompt (and take the display for the hold) until it caught up.
        val prompt = romIsNds && ::engine.isInitialized && engine.dsTouchWanted.value &&
            DsBottomBattle.asksOnTouchScreen(engine.fieldState, engine.battleInputState,
                // (One screen held upright doesn't say which pane is up.)
                picksTargets = if (host != null) battleButtons.picksTargets else battleInput.doubles)
        val nowMs = android.os.SystemClock.elapsedRealtime()
        val alone = romIsNds && ::engine.isInitialized && dsBottomBattle.onlyOnTouchScreen(engine.fieldState, nowMs)
        val menu = romIsNds && ::engine.isInitialized && dsBottomBattle.overworldHoldsTouchScreen(engine.fieldState, nowMs)
        val wanted = dsBottomBattle.wantsTouchScreen(up, prompt || alone, nowMs) || menu
        val showing = host?.showingCompanion ?: (dsCompanionPicked && !dsCompanionAside.value)
        dsBottomBattle.next(wanted, showing)?.let { companion ->
            if (host == null) {
                dsCompanionAside.value = !companion
                return
            }
            host.showForNow(companion)
            // The buttons go with the screen: on the companion's they'd steer a page nobody sees (merge request !64).
            if (!companion) setBottomFocus(false, keepScreen = true)
        }
        syncBattleButtons(input)
    }

    /** [NdsBottomHost] for the running game: a 3DS game's touch surface moved into it (out of the stage's DS window). */
    private fun dsBottomHost(ctx: Context, companion: () -> View): NdsBottomHost {
        val screen = n3ds?.touchView?.also { v ->
            (v.parent as? android.view.ViewGroup)?.removeView(v)
            // Alone on its display: under the window's views (the FILL tab over it), not over them as when it floats.
            v.setZOrderMediaOverlay(false)
            n3dsTouchOnSecond = true
            v.post { n3ds?.surfacesChanged() }
        }
        return NdsBottomHost(
            ctx, companion,
            dsCompanionPicked,
            onSwitch = { on -> dsCompanionPicked = on },
            place = Prefs(this).dsTouchPlace, switchShown = Prefs(this).companionSwitch, screen = screen, releaseTouch = { n3ds?.releaseTouch() ?: MgbaCore.pkNdsTouch(false, 0, 0) },
        ).also { dsBottom = it; dsBottomBattle = DsBottomBattle() }
    }

    /** The companion as this activity's content (the stage then goes to the second screen); for a DS game its touch
     *  screen with the companion behind the COMPANION toggle ([NdsBottomHost]), as on the bottom display unswapped. */
    private fun showMainCompanion() {
        val shown = mainCompanion
        if (shown != null && (shown is NdsBottomHost) == twoScreenGame) {
            dsBottom = shown as? NdsBottomHost
            return
        }
        if (shown != null) {
            mainCompanionOwner?.destroy()
            mainCompanionOwner = null
            mainCompanion = null
        }
        val owner = ComposeHostOwner().apply { create(); resume() }
        val companion = {
            DualScreenPresentation.companionView(
                this, telemetry, stateSlots, companionSettings, battleInput, companionBack, playClick, RetroAchievements,
                initialTab = companionStartTab, initialSettingsRow = companionStartRow, statusBar = companionStatusBar, itemUse = itemUse, fly = flyAction, askForSupport = askForSupport, gamePick = gamePick, shareBestEffort = shareBestEffort, quickActions = quickActions,
                keys = bottomKeys.takeIf { !twoScreenGame }, focus = { bottomFocus.value },
            )
        }
        val view = if (twoScreenGame) dsBottomHost(this, companion) else companion()
        view.apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
        }
        mainCompanionOwner = owner
        mainCompanion = view
        setContentView(view)
    }

    /** Show the status bar above the game per SETTINGS > STATUS BAR, fit, stretch or widen
     * the game per SETTINGS > ASPECT, and draw it through SETTINGS > SHADERS. */
    private fun syncGameScreen() {
        if (!::statusBar.isInitialized) return
        val prefs = Prefs(this)
        // HUD > LAYOUT > WINGS: the game a size smaller in its own shape, the wings round it (WingsRoom). Its top bar
        // says what the status bar would, so the strip goes meanwhile.
        val wings = wingsWanted(prefs)
        stage.viewport.wings = if (wings) wingsBox(prefs) else null
        // STATUS BAR > COMPANION: the strip goes over the companion's tabs instead.
        statusBar.visibility = if (prefs.statusBar && !prefs.statusBarOnCompanion && !wings) View.VISIBLE else View.GONE
        performanceShown.value = prefs.showPerformance
        speedShown.value = prefs.showSpeed
        syncNotch()
        hudOn.value = prefs.fieldHud
        hudStyle.value = prefs.fieldHudStyle
        itemToastOn.value = prefs.itemPopups
        quickShown.value = prefs.quickMenuActions
        battleButtonsOn.value = prefs.battleButtons
        battleHints.value = prefs.showHints && prefs.battleInfo
        hintsOnGameOn.value = prefs.hintsOnGame
        battleStyle.value = com.pokedaisy.app.companion.BattleStyle.of(prefs.battleStyle)
        com.pokedaisy.app.companion.ui.AchievementIcons.shown = prefs.raIcons
        hudUpright.value = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        companionStatusBarVisible = prefs.statusBar && prefs.statusBarOnCompanion
        val stageLayout = stage.viewport
        // WIDE on a game it doesn't know is ORIGINAL; otherwise the game takes the whole area and
        // the core draws the overworld into the room beside it.
        val aspect = effectiveAspect()
        // SCREEN > OVERLAY: not on a phone held upright, where the game is its own shape across the top, nor with
        // EXPAND, whose map fills the screen.
        // Nor on a DS game's layouts (DS LAYOUT), which put the game's own backdrop round it.
        view.overlay = if (overlayOff(stageLayout, aspect) != null) null else when (val c = OverlayChoice.of(prefs.overlay)) {
            OverlayChoice.None -> null
            is OverlayChoice.BuiltIn -> EmulatorView.OverlaySource.BuiltIn(c.style)
            is OverlayChoice.Imported -> overlayStore.get(c.id)?.let { EmulatorView.OverlaySource.Imported(it) }
        }
        // With an overlay the view takes all the room and places the game in it itself.
        stageLayout.stretch = aspect != GameAspect.ORIGINAL || view.overlay != null
        // A phone upright: WIDE fills everything above the companion, the map going on above and below the game.
        stageLayout.expand = aspect == GameAspect.WIDE
        if (::portraitPanel.isInitialized) portraitPanel.expand = aspect == GameAspect.WIDE
        // EXPAND decides whether UNDER GAME gives the touch controls a strip of their own.
        syncTouchControls()
        view.stretch = aspect == GameAspect.STRETCH
        view.wide = aspect == GameAspect.WIDE
        syncTouchExtras()
        if (::engine.isInitialized) {
            engine.wideGame = if (aspect == GameAspect.WIDE) wideGame else WideScreen.OFF
            // A Game Boy game's field read for the HUD is pk_wide_gb.c's scene, EXPAND or not.
            engine.gbSceneGame = if (romIsGameBoy) wideGame else WideScreen.OFF
        }
        view.gbaColors = prefs.gbaColors
        view.unlit = prefs.unlitScreen
        // LIGHT COMPANION: no shader over the companion's views (one more pass over each, every frame).
        val companionShaders = prefs.companionShaders && !com.pokedaisy.app.companion.LightCompanion.on
        CompanionColors.set(
            CompanionShaders.settings(prefs.gbaColors, prefs.screenFilter, prefs.gridStrength, companionShaders),
            CompanionShaders.settings(prefs.gbaColors, prefs.screenFilter, prefs.gridStrength,
                !com.pokedaisy.app.companion.LightCompanion.on),
        )
        view.screenEffect = ScreenShaders.effectFor(prefs.screenFilter)
        view.screenGrid = ScreenShaders.gridFor(prefs.screenFilter, prefs.gridStrength)
        view.smoothing = prefs.smoothing
        val letters = dialogueTypeface(this, prefs.dialogueFont)
        view.dialogueFont = letters
        view.textPair = prefs.textPair
        view.textShadows = !com.pokedaisy.app.companion.TextShadows.off
        readAloudFont.value = letters?.let { face ->
            val h = android.graphics.Rect()
            android.graphics.Paint().apply { typeface = face; textSize = 200f }.getTextBounds("H", 0, 1, h)
            com.pokedaisy.app.companion.ui.ReadAloudFont(androidx.compose.ui.text.font.FontFamily(face), 200f / h.height().coerceAtLeast(1))
        }
        syncDsStage(aspect)
    }

    /** The DS layouts are on: a DS game on one screen (or SINGLE SCREEN), held sideways, the game in this activity. Not a
     * 3DS game that started with one surface (opened upright, then turned): Azahar draws both its screens on that one
     * for good, so they stay one picture, stacked, at the screen's height ([n3dsStacked]) - laid out as DS LAYOUT's two
     * boxes, they came out small in the first one with the second empty (a player's report, 1.7.0 beta 1). */
    /** Why SCREEN > OVERLAY isn't drawn now (an English key for its row), null = it is: see [syncGameScreen]. */
    private fun overlayOff(stageLayout: GameViewportView, aspect: GameAspect = effectiveAspect()): String? = when {
        dsStageOn -> "Not on DS games yet: SIDE BARS sets what's beside the screens"
        wingsWanted(Prefs(this)) -> "Off while the HUD's LAYOUT is WINGS"
        aspect == GameAspect.WIDE -> "Off while ASPECT is EXPAND"
        stageLayout.topAligned == true -> "Off while the device is upright"
        else -> null
    }

    /** ASPECT as the stage takes it: WIDE on a game EXPAND doesn't know is ORIGINAL. */
    private fun effectiveAspect(): GameAspect = Prefs(this).let { p ->
        p.gameAspect.let { if (it == GameAspect.WIDE && wideGame == WideScreen.OFF && !romIs3ds || wingsWanted(p)) GameAspect.ORIGINAL else it }
    }

    /**
     * HUD > LAYOUT > WINGS can take the screen: the HUD on, held sideways, a GBA or Game Boy game on this activity's stage
     * (a DS / 3DS game has its DS LAYOUTs, an upright phone its companion under the game). Then ASPECT reads ORIGINAL
     * ([effectiveAspect]): the wings are what fills the room EXPAND would.
     */
    private fun wingsWanted(prefs: Prefs): Boolean {
        val style = prefs.fieldHudStyle
        return prefs.fieldHud && style.layout == com.pokedaisy.app.companion.FieldHudLayout.WINGS && style.currentCustom == null &&
            !romIsNds && !romIs3ds &&
            resources.configuration.orientation != android.content.res.Configuration.ORIENTATION_PORTRAIT
    }

    /** Where WINGS puts the game in the stage's area: [com.pokedaisy.app.companion.ui.WingsRoom] with the HUD's GBA pixel at
     * its SIZE (FieldHud's k), so a wing is never narrower than the party's cards. */
    private fun wingsBox(prefs: Prefs): (Int, Int) -> android.graphics.Rect? {
        val k = (kotlin.math.round(resources.displayMetrics.density * 20f / 16f).toInt().coerceAtLeast(2) + prefs.fieldHudStyle.size.step).coerceAtLeast(2)
        val minWing = com.pokedaisy.app.companion.ui.WingsRoom.minWingPx(k)
        val density = resources.displayMetrics.density
        return { w, h ->
            com.pokedaisy.app.companion.ui.WingsRoom.gameRect(w, h, stage.viewport.aspect, minWing)?.takeIf {
                // The touch controls over the wings: each wing between their rows, or no wings (the HUD's CORNERS).
                val buttons = if (::touchControls.isInitialized) touchControls.buttonsIn(w.toFloat(), h.toFloat()) else emptyList()
                com.pokedaisy.app.companion.ui.WingsRoom.fits(buttons, w.toFloat(), h.toFloat(),
                    androidx.compose.ui.geometry.Rect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()),
                    com.pokedaisy.app.companion.ui.WingsRoom.marginPx(density), com.pokedaisy.app.companion.ui.WingsRoom.minRoomPx(k))
            }?.let { android.graphics.Rect(it.left, it.top, it.right, it.bottom) }
        }
    }

    private val dsStageOn: Boolean
        get() = dsStageWanted && !(romIs3ds && n3ds?.let { it.started && it.oneSurface } == true)

    /** [dsStageOn] but for a 3DS game that started on one surface ([switchN3dsSurfaces] restarts it). */
    private val dsStageWanted: Boolean
        get() = (romIsNds || romIs3ds) && secondScreen() == null && !debugMirror && !companionOverGame.value && foldActive == null &&
            resources.configuration.orientation != android.content.res.Configuration.ORIENTATION_PORTRAIT

    /**
     * A 3DS game whose surfaces no longer fit the way the phone is held: started upright (both screens on one surface,
     * for good) and turned sideways, where DS LAYOUT wants the touch screen on a surface of its own, or the other way
     * round. Azahar can't add or drop a surface in a running game, so it was left stacked (Discord, 2026-12-05: ONE
     * SCREEN did nothing on Pokemon X). Now it's restarted with the right surfaces where it was: a state taken, the
     * session started again, the state loaded, under the start cover. Only on one screen, a moment after a turn.
     */
    private fun checkN3dsSurfaces() {
        val s = n3ds ?: return
        if (!s.started || n3dsSwitching || isFinishing || secondScreen() != null || n3dsTouchOnSecond) return
        if (s.pausedNow) return // the activity in the background (onPause pauses the game)
        if (s.oneSurface != dsStageWanted) return
        if (gameFrames() < N3DS_TURN_MIN_FRAMES) return // still booting: nothing to keep yet
        switchN3dsSurfaces(s)
    }

    private var n3dsSwitching = false
    private val n3dsTurnCheck = Runnable { checkN3dsSurfaces() }

    private fun switchN3dsSurfaces(s: com.pokedaisy.app.n3ds.N3dsSession) {
        val r = rom ?: return
        val file = File(cacheDir, "n3ds-turn.state")
        n3dsSwitching = true
        var restored = false
        startCover.show(libraryTitle) { if (restored) gameFrames() else 0L }
        s.saveState(file) { ok ->
            if (n3ds !== s || isFinishing || !ok) {
                n3dsSwitching = false
                startCover.hide()
                file.delete()
                return@saveState
            }
            CrashReports.breadcrumb("3DS game restarted for the new orientation")
            endN3ds()
            load3ds(r)
            startGame()
            val fresh = n3ds ?: run { n3dsSwitching = false; startCover.hide(); return@saveState }
            fresh.loadStateWhenUp(file) { loaded ->
                restored = true
                n3dsSwitching = false
                file.delete()
                if (!loaded && n3ds === fresh) showHud(com.pokedaisy.app.companion.i18n.tr("Couldn't pick up where you were: the game started from its save."))
            }
        }
    }

    /**
     * SETTINGS > DS LAYOUT onto the stage ([GameScreenView.dsArrange]): where the game and its touch screen go, the
     * game's backdrop around them ([aspect] ORIGINAL keeps the game alone at its 4:3; EXPAND / STRETCH fill), and whether
     * the touch screen floats in ([dsFloats]). Off: the stage as for any other game.
     */
    private fun syncDsStage(aspect: GameAspect) {
        if (!::stage.isInitialized || !::dsBackdropView.isInitialized) return
        val on = dsStageOn
        dsBorder.value = Prefs(this).dsBorder
        val chosen = Prefs(this).dsLayout.forGame(com.pokedaisy.app.companion.DsLayout.followed(romCode) || romOrigin || romIs3ds)
        // A menu screen (the party, the bag, the Pokédex...) has something to say on both screens: side by side then, not
        // the touch screen over the top one (whose 4:3 left bars beside it in EXPAND). The Dowsing Machine: in the corner.
        val layout = chosen.shown(dsMenuUp, dsBeside)
        // EXPAND / STRETCH fill the screen only where EXPAND has the scene to widen; elsewhere the backdrop's beside it.
        // (A 3DS game's EXPAND widens its whole top screen: native, from the surface it gets.)
        val fill = aspect != GameAspect.ORIGINAL && (dsWide || aspect == GameAspect.STRETCH || romIs3ds)
        stage.viewport.dsArrange = if (on) dsArranger(layout, fill) else null
        if (romIs3ds) {
            n3ds?.expand = aspect == GameAspect.WIDE
            syncN3dsStage(on, layout)
            return
        }
        // PICTURE IN PICTURE's inset stands off the game behind a white edge (TOUCH SCREEN BORDER).
        val pip = layout == com.pokedaisy.app.companion.DsLayout.PICTURE_IN_PICTURE
        val frame = if (on && pip && dsBorder.value) dp(2) else 0
        stage.viewport.dsTouchFrame = frame
        dsTouchView.setPadding(frame, frame, frame, frame)
        dsTouchView.setBackgroundColor(if (frame > 0) Color.WHITE else Color.TRANSPARENT)
        dsTouchView.isClickable = false
        dsBackdropView.visibility = if (on) View.VISIBLE else View.GONE
        dsBarsOwn.value = on
        dsTouchView.visibility = if (on && layout != com.pokedaisy.app.companion.DsLayout.ONE_SCREEN) View.VISIBLE else View.GONE
        dsFloats.value = on && layout.floats
        dsPip.value = on && pip
        dsFill.value = on && fill
        // The X menu floats in: it comes back after a menu screen however that was left (the game closes it after touch).
        if (::engine.isInitialized) engine.dsKeepStartMenu = on && chosen.floats
        // The black between a menu screen and the field goes by flat out (the overworld's picture covers it).
        if (::engine.isInitialized) engine.dsQuickLoads = on
        dsCornerTaken.value = on && (layout == com.pokedaisy.app.companion.DsLayout.LARGE_SMALL || layout == com.pokedaisy.app.companion.DsLayout.PICTURE_IN_PICTURE)
        // Over the touch screen (beside the game, inset in it, floating over it): a tap on no button reaches it.
        if (::touchControls.isInitialized) touchControls.passMisses = on || hudWings.value || romPlaysLower
        if (!dsFloats.value) dsWindowManual.value = false
        // No stylus left down on a touch screen that went away.
        if (!on) runCatching { MgbaCore.pkNdsTouch(false, 0, 0) }
        // The game's box may have moved without changing size: the HUD's rects follow it after the layout.
        view.post { view.reportGamePixel() }
    }

    /** One arranger per (layout, fill): the stage lays out again only when it changes. */
    private var dsArrangerKey: Pair<com.pokedaisy.app.companion.DsLayout, Boolean>? = null
    private var dsArrangerFn: ((Int, Int) -> com.pokedaisy.app.companion.DsArrangement)? = null
    private fun dsArranger(layout: com.pokedaisy.app.companion.DsLayout, fill: Boolean): (Int, Int) -> com.pokedaisy.app.companion.DsArrangement {
        val key = layout to fill
        // (A 3DS game's floating touch screen moves the arrangement: no reuse there.)
        if (!romIs3ds) dsArrangerFn?.takeIf { dsArrangerKey == key }?.let { return it }
        val fn: (Int, Int) -> com.pokedaisy.app.companion.DsArrangement = if (romIs3ds) { w: Int, h: Int ->
            n3dsArrange(layout, w, h, fill)
        } else { w: Int, h: Int -> com.pokedaisy.app.companion.DsLayouts.arrange(layout, w, h, fill) }
        dsArrangerKey = key
        dsArrangerFn = fn
        return fn
    }

    /** The DS LAYOUT hotkey: the next layout, saved as SETTINGS > DS LAYOUT's, and its name over the game. A game whose
     * touch screen isn't followed skips ONE SCREEN (it would look as PICTURE IN PICTURE does there). */
    private fun nextDsLayout() {
        if (!dsStageOn) return
        val prefs = Prefs(this)
        val followed = com.pokedaisy.app.companion.DsLayout.followed(romCode) || romOrigin || romIs3ds
        val all = com.pokedaisy.app.companion.DsLayout.entries.filter { followed || it != com.pokedaisy.app.companion.DsLayout.ONE_SCREEN }
        val now = prefs.dsLayout.forGame(followed)
        val next = all[(all.indexOf(now) + 1).mod(all.size)]
        prefs.dsLayout = next
        syncGameScreen()
        showHud(tr("DS LAYOUT") + ": " + tr(next.label))
    }

    /** DS LAYOUT puts the touch screen in the screen's bottom right corner (LARGE + SMALL, PICTURE IN PICTURE): the HUD
     * keeps clear of it (FieldHud's dsCorner). */
    private val dsCornerTaken = androidx.compose.runtime.mutableStateOf(false)

    /** DS LAYOUT is PICTURE IN PICTURE now: the game's own command panel is in its inset, so a battle gets no BATTLE
     * BUTTONS / DS battle menu over it, and that panel doesn't float in either. */
    private val dsPip = androidx.compose.runtime.mutableStateOf(false)

    /** TOUCH SCREEN BORDER ([Prefs.dsBorder]): the frame round the floating or inset touch screen, and a menu page's two. */
    private val dsBorder = androidx.compose.runtime.mutableStateOf(true)

    /** DS LAYOUT fills the screen with the game (EXPAND, STRETCH): a battle's text box runs across it, not just the 4:3. */
    private val dsFill = androidx.compose.runtime.mutableStateOf(false)

    /** A DS battle's menu shows / takes its keys ([com.pokedaisy.app.companion.ui.DsBattleMenu]'s shown / active): set
     * by the HUD, drawn by the floating window's view. */
    private val dsStripShown = androidx.compose.runtime.mutableStateOf(false)
    private val dsStripActive = androidx.compose.runtime.mutableStateOf(true)

    /** The share of the game's height, from the bottom, a touch screen over it covers (PICTURE IN PICTURE): the HUD's
     * party keeps above it. */
    private val dsHudClear = androidx.compose.runtime.mutableStateOf(0f)
    /** The empty corner over LARGE + SMALL's touch screen: the HUD's minimap and party go there. */
    private val hudDsRoom = androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    /** The DS layout's touch screen in the HUD's box ([GameViewportView.dsTouchBox]). */
    private val hudDsTouch = androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)

    /** A DS game's menu screen is up ([EmulatorEngine.dsMenuScreen]): [syncDsStage] shows both screens side by side. */
    private var dsMenuUp = false

    /** The player walks with something on the touch screen ([EmulatorEngine.dsTouchBeside]): ONE SCREEN has it in the corner. */
    private var dsBeside = false

    /** A DS scene EXPAND widens ([EmulatorEngine.dsWideScene]); off, [syncDsStage] keeps the game at its 4:3. */
    private var dsWide = true

    /** A DS battle's menus ([com.pokedaisy.app.companion.ui.DsBattleMenu]): their cursor takes the D-pad ([dsBattleTakes]). */
    private val dsBattleMenu = com.pokedaisy.app.companion.ui.DsBattleMenuState()
    /** The hat's directions last seen by [dsBattleMotion] (each new one is a press). */
    private var dsBattleHat = 0

    /** A tap on the dim beside the floating touch screen: one opened by hand closes; the game's own (its X menu, a menu
     * screen) gets B, its own way back - not in a battle, where B can answer a question. */
    private fun dismissDsTouch() {
        if (dsWindowManual.value) { dsWindowManual.value = false; return }
        if (telemetry.snapshot.value.inBattle) return
        input.setPress(CoreKey.B)
        window.decorView.postDelayed({ input.setPress(0) }, DS_B_PRESS_MS)
    }

    /** The TOUCH SCREEN hotkey and the HUD's TOUCH: the floating touch screen opened by hand, or closed again. */
    private fun toggleDsTouch() {
        if (romIs3ds) { if (!(n3dsFloating.value && n3dsBattleScreenUp)) setN3dsFloating(!n3dsFloating.value); return }
        if (!dsFloats.value) return
        dsWindowManual.value = !dsWindowManual.value
    }

    // ---- 3DS games (n3ds/N3dsSession, docs/3DS_GAMES_PLAN.md) --------------------------------------------------------

    /**
     * A 3DS cart in place of [loadRom]'s GBA / DS set-up: none of their ROM scans (the cart is gigabytes, never read
     * whole), keyed by its title id. The engine is made but never started (the activity's guards and settings rows keep
     * working, idle); Azahar draws into [com.pokedaisy.app.n3ds.N3dsSession]'s two surfaces: the top screen laid exactly
     * over the game's box ([GameViewportView.gameCover]), the touch screen in DS LAYOUT's touch box ([dsTouchView]).
     */
    /** [launch]: the game opening (not RESTART GAME, not the restart for a turned phone): RESUME GAMES may pick it up. */
    private fun load3ds(romFile: File, launch: Boolean = false) {
        val header = com.pokedaisy.app.n3ds.N3dsCart.header(romFile)
        // Started from a frontend before the 3DS core was downloaded: the library offers the download.
        if (com.pokedaisy.app.n3ds.N3dsNative.missingPack(this) != null) {
            // A toast outlives the screen, which closes rather than stay black over a game that can't start.
            android.widget.Toast.makeText(this, com.pokedaisy.app.companion.i18n.tr("Start this 3DS game from the library once first: 3DS games need a download."),
                android.widget.Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (header == null || !header.decrypted || !com.pokedaisy.app.n3ds.N3dsNative.available) {
            showHud(com.pokedaisy.app.companion.i18n.tr("This 3DS game can't start here."))
            return
        }
        // The save's copy with the player's other saves (N3dsSaves.copyFor): one edited there comes in before the boot.
        // Both steps read and write the save's files, so they run on the game's thread (N3dsSession.beforeBoot).
        val saveCopy = com.pokedaisy.app.n3ds.N3dsSaves.copyFor(this, romFile)
        n3dsSaveCopy = saveCopy
        val saveRoot = com.pokedaisy.app.n3ds.N3dsSaves.root(this)
        val appContext = applicationContext
        val beforeBoot: () -> Boolean = beforeBoot@{
          try {
            saveCopy?.let { copy ->
                when (val r = com.pokedaisy.app.n3ds.N3dsSaves.importIfNewer(saveRoot, header.titleId, copy)) {
                    is GameSaves.Result.Loaded -> runOnUiThread { showHud(com.pokedaisy.app.companion.i18n.tr("Save loaded from {0}", copy.name)) }
                    // The edit stays where it is for the next try: a game played on without it would write over it at its close.
                    is GameSaves.Result.Failed -> { runOnUiThread { startCover.hide(); showHud(r.reason) }; return@beforeBoot false }
                    null -> Unit
                }
            }
            when (val ready = com.pokedaisy.app.n3ds.N3dsSaves.prepare(appContext, header.titleId)) {
                is com.pokedaisy.app.n3ds.N3dsSaves.Ready.Refused -> { runOnUiThread { startCover.hide(); showHud(com.pokedaisy.app.companion.i18n.tr(ready.reason)) }; false }
                com.pokedaisy.app.n3ds.N3dsSaves.Ready.Ok -> true
            }
          } catch (e: Exception) { // the save's files couldn't be read or written: no boot over a save left half done
            Log.w("pokedaisy/n3ds", "the save's work before the boot failed", e)
            runOnUiThread { startCover.hide(); showHud(com.pokedaisy.app.companion.i18n.tr(com.pokedaisy.app.n3ds.N3dsSaves.NOT_READY)) }
            false
          }
        }
        romData = romFile
        CrashReports.n3dsStarted(
            this, romFile, header.titleId,
            intent?.getStringExtra(LibraryActivity.EXTRA_LAUNCHED_FROM) ?: if (fromFrontend) "frontend" else null,
        )
        romIs3ds = true
        romIsNds = false
        romIsGameBoy = false
        romCode = ""
        romBlocked = null
        input.ds = true
        if (::portraitPanel.isInitialized) portraitPanel.ds = false
        val key = "%016x".format(header.titleId)
        romKey = key
        // AUTO language: the title id names none (its 4th character is a digit); the session sets the save's.
        com.pokedaisy.app.companion.i18n.L10n.apply(Prefs(this).appLanguage, key)
        states = SaveStates.of(this, key)
        engine = EmulatorEngine(input, states!!, androidFfMusicCache(AppStorage.root(this), key), com.pokedaisy.app.companion.GameBattleInput(telemetry, null, 0, input = input), Prefs(this), telemetry)
        val session = com.pokedaisy.app.n3ds.N3dsSession(
            this, romFile, header.titleId, input,
            // SPOILERS, SHINY ALERT, SHINY HUNT, NUZLOCKE and BOSS RETRY (the shared sampler feeds them for the other games).
            onSnapshot = { telemetry.publish(it); n3dsObserve(it) },
            onEnded = { status ->
                if (status != 0 && n3ds != null) {
                    startCover.hide()
                    val lost = status == com.pokedaisy.app.n3ds.N3dsNative.STATUS_DEVICE_LOST
                    showHud(com.pokedaisy.app.companion.i18n.tr(
                        if (lost) "The graphics driver stopped the 3DS game. Open it again to go on." else "The 3DS game stopped."),
                        6000L)
                }
            },
            // The touch screen's surface is laid out where DS LAYOUT places it or on the second display; elsewhere
            // (upright phones, for now) Azahar draws both screens on the one surface.
            wantsTouchSurface = { dsStageOn || n3dsTouchOnSecond },
            onScene = { onN3dsScene(it) },
            onBattle = { onN3dsBattle(it) },
            onFieldShot = { n3dsFieldShot.value = it.asImageBitmap() },
            wantsFieldShots = { n3dsStageOn },
            onFieldHeld = { n3dsFieldHeld.value = it },
            onRepelLow = { steps -> n3ds?.let { n3dsAutoRefill(telemetry.snapshot.value, it, steps) } },
            core = com.pokedaisy.app.n3ds.N3dsNative.chosen(this),
            beforeBoot = beforeBoot,
        )
        session.setResolution(Prefs(this).n3dsResolution)
        session.wantsWild = { Prefs(this).wildEncounters > 0 }
        // EXPAND (ASPECT) and BATTLE ZOOM, before the boot: the native side reads them as the game starts.
        session.expand = Prefs(this).gameAspect == GameAspect.WIDE
        session.battleZoom = Prefs(this).battleZoom
        engine.restoreSpeedIndex(Prefs(this).speedIndexFor(key))
        // FF left on by the 3DS game before this one stays on (its button still shows it), at FF SPEED.
        n3dsFfHeld = false
        n3dsSlowHeld = false
        session.setSpeed(n3dsSpeedFor(session))
        n3ds = session
        // No shared runtime starts for a 3DS game: SPOILERS, SHINY ALERT's count, SHINY HUNT and NUZLOCKE (kept under the
        // title id) are loaded here, and fed in [n3dsObserve].
        engine.playback.startExternal(key)
        syncCheats(reread = true)
        // The idle engine's GL view stays laid out (the stage measures it) but draws nothing: its surface goes.
        view.visibility = View.INVISIBLE
        stage.viewport.addView(session.topView, stage.viewport.indexOfChild(view) + 1, FrameLayout.LayoutParams(-1, -1))
        // The battle strip's picture: the top screen's box in the HUD's coordinates (the stage's area under the bar).
        session.topView.addOnLayoutChangeListener { v, l, t, r, b, _, _, _, _ ->
            val dx = fieldHudBounds.left - (stage.frames?.game?.left ?: 0f)
            val dy = fieldHudBounds.top - (stage.frames?.game?.top ?: 0f)
            n3dsTopRect.value = androidx.compose.ui.geometry.Rect((l - dx).toFloat(), (t - dy).toFloat(), (r - dx).toFloat(), (b - dy).toFloat())
        }
        stage.viewport.gameCover = session.topView
        dsTouchView.getChildAt(0)?.visibility = View.GONE
        dsTouchView.addView(session.touchView, FrameLayout.LayoutParams(-1, -1))
        stage.viewport.aspect = com.pokedaisy.app.companion.DsLayouts.N3DS_TOP_ASPECT
        if (::touchControls.isInitialized) {
            touchControls.shoulders = true
            touchControls.dsButtons = true
            touchControls.n3dsButtons = true
            syncTouchControls()
        }
        telemetry.reset()
        n3dsZoomStep = Prefs(this).zoomLevelFor(key).coerceIn(0, N3DS_CAMERA_PULLS.size - 1)
        session.cameraZoom = N3DS_CAMERA_PULLS[n3dsZoomStep]
        syncGameScreen()
        if (launch) resumeN3ds(session)
    }

    /**
     * A 3DS game's snapshot (on the UI thread; no shared runtime samples it) to what the shared sampler feeds the other
     * games: SPOILERS, SHINY ALERT (wild battles counted, a shiny foe reported once a battle), SHINY HUNT, NUZLOCKE and
     * BOSS RETRY. Shinies, encounters and trainer battles only where the foe's own record is read; and where it is, never a
     * battle snapshot that doesn't yet say wild or trainer (a trainer's battle must not count as an encounter before it's known).
     */
    private fun n3dsObserve(snapshot: com.pokedaisy.app.companion.data.SnapshotView) {
        val session = n3ds ?: return
        if (!::engine.isInitialized) return
        val reads = session.readsFoe
        if (reads && snapshot.inBattle && snapshot.isTrainerBattle == null) return
        val playback = engine.playback
        playback.observeExternal(snapshot, reads, N3DS_SHINY_ODDS,
            onShinyFound = { alert -> n3dsShinyNotice(alert.message(), com.pokedaisy.app.companion.GameShinyAlert.NOTICE_MILLIS) },
            onHuntShiny = { found ->
                if (found.shiny) n3dsShinyNotice(found.message(), com.pokedaisy.app.companion.ShinyHunts.NOTICE_MILLIS)
                else showHud(found.message(), com.pokedaisy.app.companion.ShinyHunts.NOTICE_MILLIS)
            },
            onNuzlockeNotices = { showHud(it.joinToString("\n"), com.pokedaisy.app.companion.Nuzlocke.NOTICE_MILLIS) },
            onUncaughtFound = { alert -> showHud(alert.message(), com.pokedaisy.app.companion.GameUncaughtAlert.NOTICE_MILLIS, com.pokedaisy.app.companion.ui.MessageTone.UNCAUGHT) })
        if (reads) playback.battleRetry.observe(snapshot, !CoopGuards.battleActive()) { n3dsCaptureRetry(session) }
        // AUTO REFILL: another keep-away spray on before the one working runs out.
        n3dsAutoRefill(snapshot, session)
    }

    /** A shiny on a 3DS game: FF off, the buttons let go, the fanfare and [message]. */
    private fun n3dsShinyNotice(message: String, millis: Long) {
        if (n3dsFfOn || n3dsFfHeld) {
            n3dsFfOn = false
            n3dsFfHeld = false
            n3dsApplySpeed()
            if (::touchControls.isInitialized) touchControls.ffOn = false
        }
        input.releaseAll()
        unlockSound?.play()
        showHud(message, millis, com.pokedaisy.app.companion.ui.MessageTone.SHINY)
    }

    /**
     * BOSS RETRY's state at a 3DS trainer battle's start: Azahar's own state into the retry file, off the UI thread. The
     * last battle's file goes first, so a save that fails leaves none and RETRY says it can't go back rather than load an
     * older battle. True = the save was started.
     */
    private fun n3dsCaptureRetry(session: com.pokedaisy.app.n3ds.N3dsSession): Boolean {
        val file = states?.retryFile ?: return false
        file.delete()
        session.saveState(file) { ok -> if (!ok) file.delete() }
        return true
    }

    /** BOSS RETRY's RETRY on a 3DS game: back to the trainer battle's start ([n3dsCaptureRetry]). */
    private fun n3dsLoadRetry(session: com.pokedaisy.app.n3ds.N3dsSession) {
        val file = states?.retryFile ?: return
        session.loadState(file) { ok ->
            if (ok) engine.playback.externalStateLoaded()
            else showHud(tr("Can't go back to that battle"))
        }
    }

    /** [load3ds]'s [com.pokedaisy.app.n3ds.N3dsSaves.copyFor]: where the 3DS game's save is copied at a pause and the close. */
    private var n3dsSaveCopy: File? = null

    /** The 3DS game's save copied out to [dest] (its [n3dsSaveCopy]), off the UI thread. */
    private fun exportN3dsSave(titleId: Long, dest: File?) {
        dest ?: return
        val root = com.pokedaisy.app.n3ds.N3dsSaves.root(this)
        Thread({ com.pokedaisy.app.n3ds.N3dsSaves.exportTo(root, titleId, dest) }, "pokedaisy-n3ds-save").start()
    }

    /** The 3DS game stopped and its views gone (another game, the activity leaving). */
    /** RESUME GAMES' state for [session]'s game and the save folder it's taken over; null with the setting off. */
    private fun n3dsResumeTarget(session: com.pokedaisy.app.n3ds.N3dsSession): Pair<File, File>? {
        if (!Prefs(this).autoResume) return null
        val st = states ?: return null
        return st.resumeFile to com.pokedaisy.app.n3ds.N3dsSaves.saveFolder(this, session.titleId)
    }

    /**
     * A 3DS game opening ([load3ds] from a launch): RESUME GAMES' state loaded once the game is up, where it's the save's
     * ([com.pokedaisy.app.n3ds.N3dsResume.check]). One the save moved on from is set aside; another core's waits for it.
     */
    private fun resumeN3ds(session: com.pokedaisy.app.n3ds.N3dsSession) {
        val (state, save) = n3dsResumeTarget(session) ?: return
        if (!state.isFile) return
        var restored = false
        val skipped = java.util.concurrent.atomic.AtomicBoolean(false) // set on the waiting thread, read on the UI's
        // The cover stays over the boot until the state is in: the title screen never flashes up first.
        startCover.show(libraryTitle) { if (restored) gameFrames() else 0L }
        // The state is checked against the save once the save's work before the boot is done (on the game's thread): a
        // copy the player edited comes in there, and a state older than it must be set aside, never loaded over it.
        val check = check@{
            val verdict = runCatching { com.pokedaisy.app.n3ds.N3dsResume.check(state, save, session.core.name) }
                .getOrDefault(com.pokedaisy.app.n3ds.N3dsResume.Verdict.NONE)
            Log.i("pokedaisy/n3ds", "resume: $verdict")
            if (verdict == com.pokedaisy.app.n3ds.N3dsResume.Verdict.SAVE_CHANGED) com.pokedaisy.app.n3ds.N3dsResume.setAside(state)
            skipped.set(verdict != com.pokedaisy.app.n3ds.N3dsResume.Verdict.LOAD)
            !skipped.get()
        }
        session.loadStateWhenUp(state, check) { loaded ->
            restored = true
            if (!loaded && !skipped.get() && !session.gaveUp && n3ds === session)
                showHud(com.pokedaisy.app.companion.i18n.tr("Couldn't pick up where you were: the game started from its save."))
        }
    }

    /** [resume]: leaving the game for good (the activity going, another game): RESUME GAMES' state written first. */
    private fun endN3ds(resume: Boolean = false) {
        val session = n3ds ?: return
        n3ds = null
        romIs3ds = false
        n3dsTouchOnSecond = false
        n3dsFloating.value = false
        n3dsAutoFloat = false
        n3dsFieldShot.value = null
        n3dsBattle.value = false
        n3dsOnField.value = false
        n3dsFieldHeld.value = false
        n3dsTopRect.value = null
        // The views go once Azahar has let go of their surfaces (stop waits for it off the UI thread).
        val copy = n3dsSaveCopy
        n3dsSaveCopy = null
        session.stop(if (resume) n3dsResumeTarget(session) else null) {
            // Azahar is down, its save written: the copy with the player's saves catches up.
            exportN3dsSave(session.titleId, copy)
            (session.topView.parent as? android.view.ViewGroup)?.removeView(session.topView)
            (session.touchView.parent as? android.view.ViewGroup)?.removeView(session.touchView)
        }
        if (::stage.isInitialized) stage.viewport.gameCover = null
        if (::dsTouchView.isInitialized) dsTouchView.getChildAt(0)?.visibility = View.VISIBLE
        view.visibility = View.VISIBLE
        if (::n3dsDim.isInitialized) n3dsDim.visibility = View.GONE
    }

    /** The 3DS game's touch surface is on the second display ([dsBottomHost]), not in the stage. */
    private var n3dsTouchOnSecond = false

    /** ONE SCREEN's floating touch screen can open now (a 3DS game on one screen, sideways, DS LAYOUT floating it; not
     * while a screen of the game's own shows both screens side by side). */
    private val n3dsFloats: Boolean
        get() = romIs3ds && dsStageOn && Prefs(this).dsLayout.floats && !n3dsBothScreens

    /** The 3DS game's field a moment ago: behind its own screens' two screens side by side ([n3dsBothScreens]). */
    private val n3dsFieldShot = androidx.compose.runtime.mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)

    /** The floating touch screen came in for the game's X menu ([onN3dsScene]), so it goes when the menu does; one the
     * player opened stays until they close it. */
    private var n3dsAutoFloat = false

    /** A 3DS game's screen of its own (party, bag, a battle: [com.pokedaisy.app.n3ds.Gen6Reader.Scene.SCREEN]) on ONE
     * SCREEN: both screens side by side, the top one's text and the touch screen's lists both needed. */
    private val n3dsBothScreens: Boolean
        get() = n3ds?.scene == com.pokedaisy.app.n3ds.Gen6Reader.Scene.SCREEN &&
            Prefs(this).dsLayout == com.pokedaisy.app.companion.DsLayout.ONE_SCREEN

    /** Where the game is ([com.pokedaisy.app.n3ds.N3dsSession.scene]) decides ONE SCREEN's touch screen: in for the X
     * menu, beside the top one for a screen of the game's own, away again on the field (if it came in by itself). */
    private fun onN3dsScene(scene: com.pokedaisy.app.n3ds.Gen6Reader.Scene) {
        if (n3ds == null) return
        n3dsApplySpeed()   // SMART: the game's menus at GAME SPEED; SCENE SPEEDS' MENU
        n3dsOnField.value = scene == com.pokedaisy.app.n3ds.Gen6Reader.Scene.FIELD
        when (scene) {
            com.pokedaisy.app.n3ds.Gen6Reader.Scene.MENU -> if (!n3dsFloating.value && n3dsFloats) {
                setN3dsFloating(true)
                n3dsAutoFloat = true
                return
            }
            com.pokedaisy.app.n3ds.Gen6Reader.Scene.FIELD, com.pokedaisy.app.n3ds.Gen6Reader.Scene.SCREEN,
            com.pokedaisy.app.n3ds.Gen6Reader.Scene.BATTLE -> if (n3dsAutoFloat || scene == com.pokedaisy.app.n3ds.Gen6Reader.Scene.SCREEN) {
                n3dsAutoFloat = false
                if (n3dsFloating.value) { n3dsFloating.value = false; n3ds?.releaseTouch() }
            }
        }
        // A battle on ONE SCREEN: full size, with the app's buttons for its commands (DsBattleMenu) where the touch
        // screen would float. Not in PICTURE IN PICTURE: the touch screen is in that corner already (as for a DS game).
        n3dsBattle.value = scene == com.pokedaisy.app.n3ds.Gen6Reader.Scene.BATTLE && n3dsFloats &&
            Prefs(this).dsLayout == com.pokedaisy.app.companion.DsLayout.ONE_SCREEN
        // The battle's menu as it stands: a bag or party read while the scene wasn't a battle yet (or was a screen of the
        // game's own a moment) floated nothing, and the menu doesn't change again until it closes (Discord, 1.7.0: X Legacy
        // on a Retroid Pocket 6, BAG / POKEMON sometimes left the touch screen away until L2).
        if (n3dsBattle.value) onN3dsBattle(n3ds?.battle)
        syncGameScreen()
    }

    /** 3DS ZOOM (the ZOOM hotkey): the field camera pulled back, its distance times these ([N3dsSession.cameraZoom]: the
     * game's own camera, so more of the map shows, not a cropped picture); the step is kept per game
     * ([Prefs.zoomLevelFor]). Shown as GBA EXPAND's zoom is, the view's size: 1x, 0.7x, 0.6x. */
    private var n3dsZoomStep = 0

    private fun n3dsZoomNext() {
        val session = n3ds ?: return
        n3dsZoomStep = (n3dsZoomStep + 1) % N3DS_CAMERA_PULLS.size
        if (romKey.isNotEmpty()) Prefs(this).setZoomLevelFor(romKey, n3dsZoomStep)
        com.pokedaisy.app.companion.FeatureTips.used(TipId.ZOOM)
        session.cameraZoom = N3DS_CAMERA_PULLS[n3dsZoomStep]
        showHud(com.pokedaisy.app.companion.i18n.tr("Zoom {0}", com.pokedaisy.app.companion.zoomLabel(1f / N3DS_CAMERA_PULLS[n3dsZoomStep])))
    }

    /** A 3DS game holds the player on its field (text, a scene, a door): the HUD's bottom row steps away. */
    private val n3dsFieldHeld = androidx.compose.runtime.mutableStateOf(false)

    /** A 3DS game is on its field ([onN3dsScene]): the HUD shows (Compose state). */
    private val n3dsOnField = androidx.compose.runtime.mutableStateOf(false)

    /** A 3DS battle on ONE SCREEN ([onN3dsScene]): the strip shows ([DsBattleMenu]); Compose state. */
    private val n3dsBattle = androidx.compose.runtime.mutableStateOf(false)

    /** The 3DS top screen's box in the HUD's coordinates: the battle strip's picture. */
    private val n3dsTopRect = androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)

    /** [input] is a 3DS battle's screen of the touch screen alone: the bag, the party, a double battle's "which target". */
    private fun n3dsBattleScreen(input: Int?) = input == com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN ||
        input == com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN || input == com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT

    /** A 3DS battle's bag or party is open: those are on the touch screen alone, so its window stays until the game
     * closes them (its return arrow, B) - closed by itself (a tap beside it: a second tap on POKéMON before it was up),
     * the game sat on its party with neither the window nor the battle's buttons to get back (the user's report). */
    private val n3dsBattleScreenUp: Boolean
        get() = n3dsBattle.value && n3dsBattleScreen(n3ds?.battle?.input)

    /** The battle's menu changed ([com.pokedaisy.app.n3ds.N3dsSession.battle]): its bag and party are the game's own
     * screens, so the touch screen floats in for them (and goes once they close); the strip stands for the rest. */
    private fun onN3dsBattle(battle: com.pokedaisy.app.n3ds.Gen6Reader.Battle?) {
        if (n3ds != null) syncDsBottomForBattle(battle?.input ?: com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE)
        n3dsApplySpeed()   // SMART: the battle's wait at GAME SPEED; SCENE SPEEDS' BATTLE / MENU
        val input = battle?.input ?: com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
        val screen = n3dsBattleScreen(input)
        // The bug report's side of it (see N3dsSession.logBattleInput): what the touch screen did with the bag / party.
        if (n3ds != null && screen) Diagnostics.note(android.util.Log.INFO, Diagnostics.TAG,
            "3ds battle: screen $input, buttons ${n3dsBattle.value}, floats $n3dsFloats, floating ${n3dsFloating.value}, scene ${n3ds?.scene}")
        if (n3ds == null || !n3dsBattle.value) return
        if (screen && !n3dsFloating.value) {
            setN3dsFloating(true)
            n3dsAutoFloat = true
        } else if (!screen && n3dsAutoFloat && n3dsFloating.value) {
            setN3dsFloating(false)
        }
    }

    /**
     * DS LAYOUT for a 3DS game's two screens (a 5:3 top one, a 4:3 touch screen). ONE SCREEN keeps the touch screen's
     * surface laid out at all times - Azahar draws into it every frame - over the game's middle at 82% of the height;
     * [syncN3dsStage] moves it off the screen while it's hidden (translationX: a SurfaceView laid out off the screen
     * from the start never has its surface placed, and showed at the stage's top left).
     */
    private fun n3dsArrange(layout: com.pokedaisy.app.companion.DsLayout, w: Int, h: Int, fill: Boolean): com.pokedaisy.app.companion.DsArrangement {
        val top = com.pokedaisy.app.companion.DsLayouts.N3DS_TOP_ASPECT
        val touch = com.pokedaisy.app.companion.DsLayouts.ASPECT
        if (layout != com.pokedaisy.app.companion.DsLayout.ONE_SCREEN) {
            return com.pokedaisy.app.companion.DsLayouts.arrange(layout, w, h, fill, top, touch)
        }
        if (n3dsBothScreens) {
            return com.pokedaisy.app.companion.DsLayouts.arrange(com.pokedaisy.app.companion.DsLayout.SIDE_BY_SIDE, w, h, fill, top, touch)
        }
        val alone = com.pokedaisy.app.companion.DsLayouts.arrange(layout, w, h, fill, top, touch).top
        // At most the area's width too (a locked side panel leaves the game a narrow area: the window went under it).
        // (Inside its frame: N3dsWindowFrame, [syncN3dsStage].)
        val frame = if (dsBorder.value) (com.pokedaisy.app.n3ds.N3dsWindowFrame.FRAME_DP * resources.displayMetrics.density).toInt() * 2 else 0
        val th = minOf(h * N3DS_FLOAT_HEIGHT, (w * N3DS_FLOAT_WIDTH - frame) / touch).toInt()
        val tw = (th * touch).toInt()
        val x = (w - tw) / 2
        val y = (h - th) / 2
        return com.pokedaisy.app.companion.DsArrangement(alone, com.pokedaisy.app.companion.DsBox(x, y, x + tw, y + th))
    }

    /** [syncDsStage]'s part for a 3DS game: its touch screen's view always laid out (see [n3dsArrange]), no DS window. */
    /** The 3DS game draws both screens on its main surface ([com.pokedaisy.app.n3ds.N3dsSession.oneSurface]; before it
     * starts: it will, with no touch surface laid out - a phone held upright). */
    private val n3dsStacked: Boolean
        get() = n3ds?.let { if (it.started) it.oneSurface else !(dsStageOn || n3dsTouchOnSecond) } ?: false

    /** The 3DS stage is up (one screen held sideways): only there does a game screen of its own show the field behind
     * it, so only then does the session take the field's picture. */
    @Volatile private var n3dsStageOn = false

    private fun syncN3dsStage(on: Boolean, layout: com.pokedaisy.app.companion.DsLayout) {
        n3dsStageOn = on
        // Both screens on the one surface: its box shaped for them stacked, the width of an upright phone (in the top
        // screen's 5:3 they came out a third of it, at the top: a player's report, 1.7.0 beta 1).
        stage.viewport.aspect = if (n3dsStacked) com.pokedaisy.app.companion.DsLayouts.N3DS_STACKED_ASPECT
            else com.pokedaisy.app.companion.DsLayouts.N3DS_TOP_ASPECT
        // ONE SCREEN's floating touch screen in a frame of the game's smooth look (side by side and the other layouts: none).
        val floating = on && layout == com.pokedaisy.app.companion.DsLayout.ONE_SCREEN && !n3dsBothScreens
        val framed = floating && dsBorder.value
        val frame = if (framed) (com.pokedaisy.app.n3ds.N3dsWindowFrame.FRAME_DP * resources.displayMetrics.density).toInt() else 0
        stage.viewport.dsTouchFrame = frame
        dsTouchView.setPadding(frame, frame, frame, frame)
        if (framed) {
            if (dsTouchView.background !is com.pokedaisy.app.n3ds.N3dsWindowFrame) {
                dsTouchView.background = com.pokedaisy.app.n3ds.N3dsWindowFrame(resources.displayMetrics.density)
            }
        } else {
            dsTouchView.setBackgroundColor(Color.TRANSPARENT)
        }
        // A tap on the frame stays the window's (else it reached the dim under it and closed the window).
        dsTouchView.isClickable = floating
        // A screen of the game's own: its two screens framed over the field it came from, as a DS game's menus.
        dsBackdropView.visibility = if (on && n3dsBothScreens) View.VISIBLE else View.GONE
        dsBarsOwn.value = on && n3dsBothScreens
        // Back from the second display (SINGLE SCREEN, the display gone): the touch surface into the stage again.
        n3ds?.touchView?.let { v ->
            if (on && v.parent !== dsTouchView) {
                (v.parent as? android.view.ViewGroup)?.removeView(v)
                v.setZOrderMediaOverlay(true)
                dsTouchView.addView(v, FrameLayout.LayoutParams(-1, -1))
                n3dsTouchOnSecond = false
            }
        }
        dsTouchView.visibility = if (on) View.VISIBLE else View.GONE
        n3ds?.surfacesChanged()
        dsFloats.value = false
        dsPip.value = false
        dsFill.value = false
        dsCornerTaken.value = on && (layout == com.pokedaisy.app.companion.DsLayout.LARGE_SMALL || layout == com.pokedaisy.app.companion.DsLayout.PICTURE_IN_PICTURE)
        if (::touchControls.isInitialized) touchControls.passMisses = on || hudWings.value || romPlaysLower
        if (!on || layout != com.pokedaisy.app.companion.DsLayout.ONE_SCREEN) n3dsFloating.value = false
        // The battle's buttons follow a layout changed mid-battle (DS LAYOUT's hotkey) too.
        n3dsBattle.value = on && layout == com.pokedaisy.app.companion.DsLayout.ONE_SCREEN &&
            n3ds?.scene == com.pokedaisy.app.n3ds.Gen6Reader.Scene.BATTLE
        n3dsDim.visibility = if (on && n3dsFloating.value) View.VISIBLE else View.GONE
        val hidden = on && layout == com.pokedaisy.app.companion.DsLayout.ONE_SCREEN && !n3dsFloating.value && !n3dsBothScreens
        dsTouchView.translationX = if (hidden) (stage.width.coerceAtLeast(resources.displayMetrics.widthPixels) * 2).toFloat() else 0f
        stage.requestLayout()
    }

    private fun setN3dsFloating(open: Boolean) {
        if (open && !n3dsFloats) return
        if (n3dsFloating.value == open) return
        n3dsFloating.value = open
        n3dsAutoFloat = false
        if (!open) n3ds?.releaseTouch()
        syncGameScreen()
    }

    /** The hotkeys a 3DS game answers its own way (Azahar's speed and states); true = taken. */
    /** A 3DS game's state into / out of [slot] (Azahar's own state, between two frames): the hotkeys and STATES. */
    private fun n3dsSaveSlot(slot: Int) {
        val session = n3ds ?: return
        val st = states ?: return
        engine.cycleSlot(slot - engine.currentSlot)
        // Written beside the slot first: a failed write leaves the slot and its UNDO SAVE copy as they were.
        val state = st.stateFile(slot)
        val tmp = File(state.path + ".tmp")
        session.saveState(tmp) { written ->
            val ok = written && tmp.isFile && tmp.length() > 0 && runCatching {
                // UNDO SAVE: the slot's state before this one (with its picture and core), as the other games keep it.
                if (state.isFile) n3dsCopyState(state, st.bakFile(slot))
                if (!tmp.renameTo(state)) error("rename")
            }.isSuccess
            tmp.delete()
            if (ok) session.writeThumb(st.thumbFile(slot))
            // Which 3DS core made it: states don't cross cores (Azahar refuses another build's), and a failed load says so.
            if (ok) runCatching { n3dsCoreMark(state).writeText(session.core.name) }
            showHud(if (ok) tr("Saved slot {0}", slot) else tr("Slot {0}: save failed", slot))
        }
    }

    /** A 3DS state with its picture and its core's mark from [from] to [to] (the slot's UNDO SAVE copy and back). */
    private fun n3dsCopyState(from: File, to: File) {
        from.copyTo(to, overwrite = true)
        for (suffix in listOf(".png", ".core")) {
            val src = File(from.path + suffix)
            val dst = File(to.path + suffix)
            if (src.isFile) src.copyTo(dst, overwrite = true) else dst.delete()
        }
    }

    /** UNDO SAVE on a 3DS game: the current slot's state before its last save puts back ([n3dsSaveSlot] kept it). */
    private fun n3dsUndoSave() {
        val st = states ?: return
        val slot = engine.currentSlot
        val bak = st.bakFile(slot)
        val ok = bak.isFile && runCatching { n3dsCopyState(bak, st.stateFile(slot)) }.isSuccess
        showHud(if (ok) tr("Undid save (slot {0})", slot) else tr("Nothing to undo"))
    }

    /** UNDO LOAD on a 3DS game: back to the moment before the last LOAD STATE ([n3dsLoadSlot] kept it). */
    private fun n3dsUndoLoad() {
        val session = n3ds ?: return
        val st = states ?: return
        if (!st.undoLoadFile.isFile) return showHud(tr("Nothing to undo"))
        session.loadState(st.undoLoadFile) { ok ->
            if (ok) engine.playback.externalStateLoaded()
            showHud(if (ok) tr("Undid load") else tr("Nothing to undo"))
        }
    }

    /** Beside a 3DS game's state: the 3DS CORE that made it (N3dsCore's name). */
    private fun n3dsCoreMark(state: File) = File(state.path + ".core")

    /** Why slot [slot] didn't load, naming the DS core that made its state when that's another one than the game's. */
    private fun dsLoadFailedText(slot: Int): String {
        val state = states?.stateFile(slot)?.takeIf { it.isFile && it.length() > 0 }
        val madeOn = state?.takeIf { romIsNds }?.let(SaveStates::stateCore)?.takeIf { it != dsCoreId }
        return com.pokedaisy.app.companion.stateLoadFailedText(slot, state != null, madeOn?.let(DsCore::labelOf))
    }

    private fun n3dsLoadSlot(slot: Int) {
        val session = n3ds ?: return
        val st = states ?: return
        engine.cycleSlot(slot - engine.currentSlot)
        // SHINY HUNT: not while a shiny is on screen (a slip would lose it).
        if (engine.playback.loadHeldForShiny()) { showHud(tr("A shiny is out: LOAD STATE waits a moment")); return }
        if (!st.stateFile(slot).isFile) return showHud(tr("Slot {0}: nothing to load", slot))
        // UNDO LOAD: the moment before this load, kept first (a failed keep still loads; the last undo copy stays).
        session.saveState(File(st.undoLoadFile.path + ".tmp")) { kept ->
            val tmp = File(st.undoLoadFile.path + ".tmp")
            if (kept && tmp.isFile && tmp.length() > 0) tmp.renameTo(st.undoLoadFile) else tmp.delete()
            n3dsLoadNow(session, st, slot)
        }
    }

    private fun n3dsLoadNow(session: com.pokedaisy.app.n3ds.N3dsSession, st: SaveStates, slot: Int) {
        session.loadState(st.stateFile(slot)) { ok ->
            // A RESETS hunt's next try, BOSS RETRY's battle over.
            if (ok) engine.playback.externalStateLoaded()
            val madeOn = if (ok) null else runCatching { n3dsCoreMark(st.stateFile(slot)).readText().trim() }.getOrNull()
            showHud(when {
                ok -> tr("Loaded slot {0}", slot)
                madeOn != null && madeOn != session.core.name -> tr("Slot {0} was saved on the other 3DS core", slot)
                else -> com.pokedaisy.app.companion.stateLoadFailedText(slot, st.stateFile(slot).isFile)
            })
        }
    }

    private fun n3dsHotkey(e: Hotkeys.Event): Boolean {
        val session = n3ds ?: return false
        if (states == null) return false
        when (e.action) {
            Hotkeys.Action.SAVE_STATE -> if (e.pressed) n3dsSaveSlot(engine.currentSlot)
            Hotkeys.Action.LOAD_STATE -> if (e.pressed) n3dsLoadSlot(engine.currentSlot)
            // Let go: back to the toggle's speed.
            Hotkeys.Action.FF_HOLD -> { n3dsFfHeld = e.pressed; n3dsApplySpeed() }
            Hotkeys.Action.FF_TOGGLE -> if (e.pressed) {
                n3dsFfOn = !n3dsFfOn
                n3dsApplySpeed()
                if (::touchControls.isInitialized) touchControls.ffOn = n3dsFfOn
            }
            Hotkeys.Action.ZOOM -> if (e.pressed && !battleZoomStep()) n3dsZoomNext()
            // Half speed while held; let go: back to the toggle's speed.
            Hotkeys.Action.SLOWMO_HOLD -> { n3dsSlowHeld = e.pressed; n3dsApplySpeed() }
            // The GBA games' steps (1x, 1.5x ... 4x and round), kept per game like GAME SPEED. FF's toggle goes off with it,
            // as in every other game (EmulatorEngine.cycleSpeed); FF HOLD, while held, still wins.
            Hotkeys.Action.SPEED_CYCLE -> if (e.pressed) {
                if (n3dsFfOn) {
                    n3dsFfOn = false
                    if (::touchControls.isInitialized) touchControls.ffOn = false
                }
                engine.cycleSpeed()
                Prefs(this).setSpeedIndexFor(romKey, engine.savedSpeedIndex)
                n3dsApplySpeed()
                val speed = engine.gameSpeed
                showHud(if (speed == 1f) com.pokedaisy.app.companion.i18n.tr("Normal speed") else com.pokedaisy.app.companion.i18n.tr("Speed {0}×", if (speed % 1f == 0f) speed.toInt() else speed))
            }
            Hotkeys.Action.UNDO_SAVE -> if (e.pressed) n3dsUndoSave()
            Hotkeys.Action.UNDO_LOAD -> if (e.pressed) n3dsUndoLoad()
            Hotkeys.Action.REWIND_HOLD, Hotkeys.Action.SOFT_RESET -> Unit
            else -> return false
        }
        return true
    }
    private var n3dsFfOn = false
    /** The FF and slow-motion holds' keys are down (a 3DS game: [n3dsApplySpeed]). */
    private var n3dsFfHeld = false
    private var n3dsSlowHeld = false
    /** The percent last given to Azahar ([n3dsApplySpeed]); -1 = none since the game started. */
    private var n3dsSpeedSet = -1

    /** The pace [session] should run at now ([com.pokedaisy.app.n3ds.N3dsSpeed]: FF, its holds, GAME SPEED, SMART). */
    private fun n3dsSpeedFor(session: com.pokedaisy.app.n3ds.N3dsSession): Int =
        n3dsWanted(session, Prefs(this).ffMode == FfMode.SMART).also { n3dsSpeedSet = it }

    private fun n3dsWanted(session: com.pokedaisy.app.n3ds.N3dsSession, smart: Boolean): Int = com.pokedaisy.app.n3ds.N3dsSpeed.wanted(
        n3dsFfOn, n3dsFfHeld, n3dsSlowHeld, smart,
        session.battle?.input ?: com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE, session.scene,
        n3dsBasePercent(), n3dsFfPercent(),
        n3dsScenePercent(Prefs(this).battleSpeed), n3dsScenePercent(Prefs(this).menuSpeed),
    )

    /** A SCENE SPEEDS step (1x ... 4x; 0 = SAME, GAME SPEED's) as Azahar's frame limit. */
    private fun n3dsScenePercent(v: Float): Int = if (v <= 0f) 0 else (v * 100).toInt().coerceIn(25, 400)

    /** A 3DS game's pace set again after anything it hangs on changed (FF, a hold, GAME SPEED, FF MODE, a scene or the
     * battle's wait under SMART). UI thread. */
    private fun n3dsApplySpeed() {
        val session = n3ds ?: return
        val before = n3dsSpeedSet
        val now = n3dsSpeedFor(session)
        if (now != before) session.setSpeed(now)
    }

    /** A 3DS game's fast-forward as Azahar's frame limit: FF SPEED's own (1.5x ... 4x; uncapped = [N3DS_FF_UNCAPPED]). */
    /** GAME SPEED on a 3DS game (0.25x to 4x, kept per game on the idle engine's step): its pace with FF off. */
    private fun n3dsBasePercent(): Int = if (::engine.isInitialized) (engine.gameSpeed * 100).toInt().coerceIn(25, 400) else 100

    private val GB_ABSENT_ROWS = setOf(com.pokedaisy.app.companion.SharedSetting.CHEATS)
    /** A DS game never rewinds (RewindPolicy.capacity: the DS cores keep no ring), so REWIND isn't offered there (a player
     * turned it on in Platinum and the hotkey did nothing). TEXT CLICK is a Game Boy / GBA patch (TextClick). */
    private val NDS_ABSENT_ROWS = setOf(com.pokedaisy.app.companion.SharedSetting.REWIND, com.pokedaisy.app.companion.SharedSetting.TEXT_CLICK)
    /** Gen 6 and 7's shiny odds without a Shiny Charm: 1 in 4096 (SHINY HUNT's GAME'S odds). */
    private val N3DS_SHINY_ODDS = 4096

    private val N3DS_ABSENT_ROWS = setOf(
        com.pokedaisy.app.companion.SharedSetting.TEXT_CLICK,
        // FF MODE stays (SMART: N3dsSpeed); SPEED OPTIONS opens it alone.
        com.pokedaisy.app.companion.SharedSetting.REWIND, com.pokedaisy.app.companion.SharedSetting.FF_MUSIC,
        com.pokedaisy.app.companion.SharedSetting.SHADERS, com.pokedaisy.app.companion.SharedSetting.FILTER, com.pokedaisy.app.companion.SharedSetting.GRID,
        com.pokedaisy.app.companion.SharedSetting.GBA_COLORS, com.pokedaisy.app.companion.SharedSetting.UNLIT_SCREEN, com.pokedaisy.app.companion.SharedSetting.SMOOTHING, com.pokedaisy.app.companion.SharedSetting.OVERLAY,
    )

    private fun n3dsFfPercent(): Int = Prefs(this).ffMaxSpeed.let { if (it <= 0f) N3DS_FF_UNCAPPED else (it * 100).toInt().coerceIn(110, N3DS_FF_UNCAPPED) }

    /** The views [syncDsStage] places: the game's backdrop, the touch screen (beside / inset), the floating window. */
    private fun buildDsStageViews() {
        dsShots = DsShots(view)
        dsBackdropView = ComposeView(this).apply {
            visibility = View.GONE
            setContent {
                val engine by hudEngine.collectAsState()
                val idle = remember { kotlinx.coroutines.flow.MutableStateFlow(false) }
                // A menu screen: the overworld it came from, its two screens framed over it like a modal. Anything else
                // with room round the game (the title, a layout beside it): the game itself, blurred.
                // SIDE BARS other than the app's own: black or the player's pictures, never the game blurred.
                val bars = com.pokedaisy.app.companion.ui.theme.CustomLook.bars
                if (bars != null) com.pokedaisy.app.companion.ui.SideBarsFill(bars, barsRect.value)
                else {
                    val menuApp by (engine?.dsMenuApp ?: idle).collectAsState()
                    val menuScreen by (engine?.dsMenuScreen ?: idle).collectAsState()
                    val field by dsShots.field
                    val current by dsShots.latest
                    androidx.compose.foundation.layout.BoxWithConstraints(androidx.compose.ui.Modifier.fillMaxSize()) {
                        val w = constraints.maxWidth
                        val h = constraints.maxHeight
                        val modal = if (menuScreen) com.pokedaisy.app.companion.DsLayouts.arrange(
                            com.pokedaisy.app.companion.DsLayout.SIDE_BY_SIDE, w, h, false,
                        ).let { a ->
                            val t = a.top
                            val b = a.touch ?: t
                            androidx.compose.ui.geometry.Rect(t.left.toFloat(), minOf(t.top, b.top).toFloat(), b.right.toFloat(), maxOf(t.bottom, b.bottom).toFloat())
                        } else null
                        if (romIs3ds) {
                            val a = com.pokedaisy.app.companion.DsLayouts.arrange(
                                com.pokedaisy.app.companion.DsLayout.SIDE_BY_SIDE, w, h, false,
                                com.pokedaisy.app.companion.DsLayouts.N3DS_TOP_ASPECT, com.pokedaisy.app.companion.DsLayouts.ASPECT,
                            )
                            val t = a.top
                            val b = a.touch ?: t
                            com.pokedaisy.app.companion.ui.DsShotBackdrop(
                                n3dsFieldShot.value, blurred = false,
                                modal = androidx.compose.ui.geometry.Rect(t.left.toFloat(), minOf(t.top, b.top).toFloat(), b.right.toFloat(), maxOf(t.bottom, b.bottom).toFloat())
                                    .takeIf { dsBorder.value },
                            )
                        } else if (menuApp && field != null) com.pokedaisy.app.companion.ui.DsShotBackdrop(field, blurred = false, modal = modal.takeIf { dsBorder.value })
                        else com.pokedaisy.app.companion.ui.DsShotBackdrop(current, blurred = true, modal = modal.takeIf { dsBorder.value })
                    }
                }
                // About once a second: the overworld while it's up and widened, else the game as it is (only while
                // something shows it).
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    while (true) {
                        kotlinx.coroutines.delay(DS_SHOT_MS)
                        val e = engine ?: continue
                        if (!dsStageOn || !e.running) continue
                        val overworld = dsWide && dsFill.value && e.onField.value && !e.dsTouchWanted.value && !dsWindowManual.value
                        if (overworld) dsShots.capture(intoField = true)
                        else if (com.pokedaisy.app.companion.ui.theme.CustomLook.bars == null &&
                            (!dsFill.value || dsMenuUp || !Prefs(this@PokeDaisyActivity).dsLayout.floats)
                        ) dsShots.capture(intoField = false)
                    }
                }
            }
        }
        dsTouchView = FrameLayout(this).apply {
            visibility = View.GONE
            addView(NdsTouchScreenView(this@PokeDaisyActivity), FrameLayout.LayoutParams(-1, -1))
        }
    }

    @androidx.compose.runtime.Composable
    private fun DsWindowContent() {
        val engine by hudEngine.collectAsState()
        val idle = remember { kotlinx.coroutines.flow.MutableStateFlow(false) }
        val wantedLive by (engine?.dsTouchWanted ?: idle).collectAsState()
        val manual = dsWindowManual.value
        val floats = dsFloats.value
        // The game done with a window the player opened: it stays (their X closes it); the game wanting it
        // again while it's up by hand: the game's now (no X - it goes when the game is done).
        val menuIdle = remember { kotlinx.coroutines.flow.MutableStateFlow(false) }
        val menuLive by (engine?.dsMenuScreen ?: menuIdle).collectAsState()
        val menuAppLive by (engine?.dsMenuApp ?: menuIdle).collectAsState()
        val besideLive by (engine?.dsTouchBeside ?: menuIdle).collectAsState()
        val wideIdle = remember { kotlinx.coroutines.flow.MutableStateFlow(true) }
        val wideLive by (engine?.dsWideScene ?: wideIdle).collectAsState()
        // A blank touch screen (a fade, the black between two screens) never shows: the window waits it out.
        val blankLive by (engine?.dsTouchBlank ?: idle).collectAsState()
        val darkLive by (engine?.dsDark ?: idle).collectAsState()
        // A menu transition held (EmulatorEngine.dsHold): both screens keep their picture from before it, so the
        // stage keeps its arrangement too - the window, the layout - until the next screen is up, then all at once.
        val holding by (engine?.dsHolding ?: idle).collectAsState()
        val latched = remember { arrayOfNulls<BooleanArray>(1) }
        if (!holding || latched[0] == null) latched[0] = booleanArrayOf(wantedLive, menuLive, menuAppLive, wideLive, blankLive, darkLive, besideLive)
        val (wanted, menu, menuApp, wideScene) = latched[0]!!
        val blank = latched[0]!![4]
        val dark = latched[0]!![5]
        val beside = latched[0]!![6]
        androidx.compose.runtime.LaunchedEffect(menu, wideScene, beside) {
            if (dsMenuUp != menu || dsWide != wideScene || dsBeside != beside) {
                dsMenuUp = menu; dsWide = wideScene; dsBeside = beside
                syncGameScreen()
            }
        }
        // (A page for both screens goes side by side, not in the window: at once, before the layout follows.)
        val wantedNow = floats && (wanted || manual) && !menu
        // A window already up when its touch screen goes black (the X menu into the party, the party back out) stays
        // up with a loader in it - one modal loading its next page, not one closing and another opening a moment
        // later. Only through the black between two screens, or a short blank: a touch screen left one colour
        // longer (a picture of its own) isn't a wait.
        val wasOpen = remember { booleanArrayOf(false) }
        var blankLong by remember { androidx.compose.runtime.mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(blank) {
            blankLong = false
            if (blank) { kotlinx.coroutines.delay(DS_BLANK_WAIT_MS); blankLong = true }
        }
        val loading = wantedNow && blank && wasOpen[0] && (dark || !blankLong)
        val open = wantedNow && !blank || loading
        // The held touch screen's picture: drawn over the live one as the hold ends, fading out (a crossfade).
        // Only captured when the window is already open (while hidden, NdsBottomFrame skips refreshing its pixels).
        val frozen = remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
        androidx.compose.runtime.LaunchedEffect(holding) {
            if (holding) frozen.value = if (open) runCatching { NdsBottomFrame.snapshot().asImageBitmap() }.getOrNull() else null
        }
        androidx.compose.runtime.SideEffect { wasOpen[0] = open }
        // PICTURE IN PICTURE: its inset goes while the touch screen is up large (the same screen twice otherwise).
        androidx.compose.runtime.SideEffect { dsTouchView.alpha = if (open) 0f else 1f }
        // A DS battle's menu (the HUD decides when: [dsStripShown]): kept on show behind the floating window - the
        // bag, the party - under its dim, the keys the window's meanwhile. In the HUD's coordinates (the stage's
        // area under the status bar).
        if (romIsNds || romIs3ds) androidx.compose.runtime.CompositionLocalProvider(
            com.pokedaisy.app.companion.ui.LocalClickSound provides playClick,
            com.pokedaisy.app.companion.ui.LocalGameSilent provides { battleInput.gameSilent },
        ) {
            val snap by telemetry.snapshot.collectAsState()
            // SHADERS' FILTER / GBA COLORS as the game gets them: the strip stands in for the game's own text box rows,
            // and kept no grid while the game around it had one (Discord, 2026-11-17).
            val fxVersion = CompanionColors.version.intValue
            val density = androidx.compose.ui.platform.LocalDensity.current.density
            val gameFx = remember(fxVersion, density) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU)
                    CompanionColors.gameEffect(density)?.asComposeRenderEffect() else null
            }
            androidx.compose.foundation.layout.Box(
                androidx.compose.ui.Modifier.fillMaxSize().graphicsLayer {
                    translationY = fieldHudBounds.top - (stage.frames?.game?.top ?: 0f)
                    renderEffect = gameFx
                },
            ) {
                com.pokedaisy.app.companion.ui.DsBattleMenu(
                    snap, dsBattleMenu, battleInput, if (romIs3ds) n3dsTopRect.value else coreFrame.value, shown = dsStripShown.value, active = dsStripActive.value,
                    gameFills = !romIs3ds && dsFill.value, hints = battleHints.value,
                    // FIGHT / BAG / RUN under the touch controls on a phone: the buttons over them step aside (Discord 2026-11-10).
                    onTapArea = { if (::touchControls.isInitialized) touchControls.coverInWindow(it) },
                )
            }
            // The menu's D-pad: with no plain view focused, Android takes the first press after a touch to leave
            // touch mode (a ComposeView gets the focus) and the menu never sees it - so the game view holds it.
            val menuUp = dsBattleMenu.mode != 0
            androidx.compose.runtime.LaunchedEffect(menuUp) { if (menuUp && !view.isFocused) view.requestFocus() }
        }
        // The black between a menu and the overworld (or back to the X menu): the overworld's picture over it all,
        // as the modal's backdrop draws it, going once the game shows something again - never empty frames. Under
        // a window kept up through it (its loader is in the window then).
        val coverActive = dark && (menu || menuApp || wanted || manual)
        val field = if (coverActive) dsShots.field.value else null
        val cover = coverActive && field != null
        val coverAlpha by androidx.compose.animation.core.animateFloatAsState(
            if (cover) 1f else 0f,
            if (cover) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(DS_COVER_FADE_MS),
            label = "dsCover",
        )
        val lastField = remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
        if (cover) lastField.value = field
        // (On at once, the same frame the window goes: an animation's first frame would be 0, a black flash.)
        val coverShown = if (cover) 1f else coverAlpha
        if (coverShown > 0f) lastField.value?.let { shot ->
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().graphicsLayer { alpha = coverShown }) {
                com.pokedaisy.app.companion.ui.DsShotBackdrop(shot, blurred = false, modal = null)
                // The game loading the next screen: something moving on the greyed-out picture.
                if (cover && !open) com.pokedaisy.app.companion.ui.DsLoader(ball = false)
            }
        }
        // Behind a window the game opened (not in a battle, whose own picture and buttons stay on show): the game as
        // it was when the menus began, until the game is back on the field with nothing up - not the stage changing
        // underneath as the game moves between its pages (EXPAND's field, the 4:3 of a menu page, a page on both
        // screens and back: the user's report). Taken once, fresh, as the first window opens (full size, also the
        // overworld the two-screen pages sit on), live until it's in; never again on the way back from a two-screen
        // page, where the stage is still changing shape (a copy then caught it half resized, black round it).
        val inBattle by remember { androidx.compose.runtime.derivedStateOf { telemetry.snapshot.value.inBattle } }
        val sessionShot = remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
        val inSession = (open || wanted || menu || menuApp) && !inBattle
        val freezeBehind = open && (wanted || menuApp) && !inBattle
        androidx.compose.runtime.LaunchedEffect(inSession) {
            if (!inSession) {
                sessionShot.value = null
                // On 4:3 DS layouts where the 1 Hz overworld PixelCopy is skipped, drop the menu-entry field snapshot
                // when returning to the overworld so a later dark transition or direct menu never flashes a stale area.
                if (!dsFill.value) dsShots.field.value = null
            }
        }
        androidx.compose.runtime.LaunchedEffect(freezeBehind) {
            if (!freezeBehind || sessionShot.value != null) return@LaunchedEffect
            // (The companion's battle flag can be a sample behind: the field read's is this frame's.)
            if ((engine?.fieldState ?: 0) and MgbaCore.FIELD_BATTLE != 0) return@LaunchedEffect
            // A menu page already: the overworld it was opened from. Else the game now (the field under the X menu).
            if (menuApp) { sessionShot.value = dsShots.field.value; return@LaunchedEffect }
            repeat(DS_FREEZE_TRIES) {
                if (dsShots.capture(intoField = true, full = true) { if (sessionShot.value == null) sessionShot.value = it }) return@LaunchedEffect
                kotlinx.coroutines.delay(16)
            }
        }
        val frozenBehind = if (freezeBehind) sessionShot.value else null
        com.pokedaisy.app.companion.ui.DsTouchWindow(
            open = open,
            border = dsBorder.value,
            onClose = if (manual && !wanted) ({ dsWindowManual.value = false }) else null,
            onDismiss = ::dismissDsTouch,
            behind = frozenBehind ?: if (menuApp) dsShots.field.value else null,
            loading = loading,
            // Over the cover: it's already the dimmed overworld.
            backdrop = !cover,
            held = holding,
            frozen = frozen.value,
            // (hudClear: re-read when the touch controls move.)
            clearFor = { l, r -> hudClear.value.let { touchControls.clearAcross(l, r) } },
        ) { modifier ->
            androidx.compose.ui.viewinterop.AndroidView({ NdsTouchScreenView(it) }, modifier)
        }
        // Held with no window up (a page side by side, on its way back to the field): the same shade and dots
        // over the stage's held pictures.
        com.pokedaisy.app.companion.ui.DsHeldShade(holding && !open)
    }

    /**
     * The status bar ([com.pokedaisy.app.companion.ui.GameStatusBar]):
     * the ROM's name as the Library shows it, the map section and money from
     * telemetry, the clock (the system's 12/24-hour setting) and the battery.
     */
    // Tracked by CompanionColors: it sits on the game, so GBA COLORS recolours it with it.
    private fun buildStatusBar(): ComposeView = CompanionColors.track(ComposeView(this)).apply {
        setContent { StatusBarContent() }
    }

    /** SETTINGS > FPS / CPU: frames per second and CPU in the corner; a tap opens the rest (PerfReading). */

    /**
     * GAME CLOCK for the game about to run (or running): its picks as an offset from now ([com.pokedaisy.app.companion.data.GameClock]),
     * to the cores (mGBA's, melonDS's, DSperate's: kept for every reset and state load) and to the companion's own reads of the game's
     * time ([com.pokedaisy.app.companion.data.gameClockShiftSeconds]). Worked out again at each start, so the game starts at the pick.
     */
    private fun applyGameClock() {
        val p = Prefs(this)
        val moves = romKey.isNotEmpty() && !romIs3ds && !(romIsNds && !DsCore.movesClock(dsCoreId))
        val offset = if (!moves) 0L else com.pokedaisy.app.companion.data.GameClock.offsetSeconds(
            com.pokedaisy.app.companion.data.localNow(),
            com.pokedaisy.app.companion.data.GameClock.Time.of(p.gameClockFor(romKey)),
            com.pokedaisy.app.companion.data.GameClock.Season.of(p.gameSeasonFor(romKey)),
        )
        com.pokedaisy.app.companion.data.gameClockShiftSeconds = offset
        if (::engine.isInitialized && engine.running) engine.postToEmu { MgbaCore.pkSetClockOffset(offset) }
        else MgbaCore.pkSetClockOffset(offset)
    }

    /** The battery's temperature from its broadcast (°C), for the performance panel. */
    @Volatile private var batteryTempC: Float? = null

    /** FPS / CPU is on: off, the overlay composes nothing (its half-second readings went on behind a hidden view). */
    private val performanceShown = androidx.compose.runtime.mutableStateOf(false)

    /** The front camera's cutout on this window, as margins (null = none, or CAMERA NOTCH is IGNORE unless [ignorePref]). */
    private fun notchInsets(ignorePref: Boolean = false): android.graphics.Rect? {
        if (android.os.Build.VERSION.SDK_INT < 28 || !ignorePref && !Prefs(this).avoidNotch) return null
        val c = window?.decorView?.rootWindowInsets?.displayCutout ?: return null
        return android.graphics.Rect(c.safeInsetLeft, c.safeInsetTop, c.safeInsetRight, c.safeInsetBottom)
            .takeIf { it.left or it.top or it.right or it.bottom != 0 }
    }

    /** Whether the content view's cutout listener is on (it redoes [syncNotch] as the screen turns). */
    private var notchListening = false

    /**
     * CAMERA NOTCH AVOID: the window's content (the game's stage, its HUD, the touch controls, a companion over it) padded
     * clear of the cutout, black there. The window itself stays edge to edge, so the touch windows' places
     * (TouchInputWindows, in the window's own coordinates) keep matching the buttons.
     */
    private fun syncNotch() {
        val content = findViewById<android.view.ViewGroup>(android.R.id.content) ?: return
        if (!notchListening && android.os.Build.VERSION.SDK_INT >= 28) {
            notchListening = true
            content.setOnApplyWindowInsetsListener { v, insets ->
                v.post { syncNotch() }
                v.onApplyWindowInsets(insets)
            }
        }
        val r = notchInsets()
        if (r == null) {
            if (content.paddingLeft or content.paddingTop or content.paddingRight or content.paddingBottom != 0) content.setPadding(0, 0, 0, 0)
            return
        }
        if (content.paddingLeft != r.left || content.paddingTop != r.top || content.paddingRight != r.right || content.paddingBottom != r.bottom) {
            content.setBackgroundColor(android.graphics.Color.BLACK)
            content.setPadding(r.left, r.top, r.right, r.bottom)
        }
    }

    /** SPEED ON SCREEN is on: the game's speed in the corner while it isn't 1x. */
    private val speedShown = androidx.compose.runtime.mutableStateOf(true)

    /** FPS / CPU and SPEED ON SCREEN, down the game's top-left corner. */
    @androidx.compose.runtime.Composable
    private fun PerformanceContent() {
        if (!performanceShown.value && !speedShown.value) return
        // The view fills the stage, and Compose hands its root that whole size as the least it may take: a Box
        // takes it, so the overlay inside keeps its own size (else its tap, FPS / CPU's open / close, was everywhere).
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
            if (performanceShown.value) PerformanceReadout(under = { if (speedShown.value) SpeedContent() })
            else SpeedContent()
        }
    }

    /** SPEED ON SCREEN: the speed the player asked for (FF, GAME SPEED, a scene's), not SMART's 1x in a menu. */
    @androidx.compose.runtime.Composable
    private fun SpeedContent() {
        val speed by produceState(1f to false) {
            while (true) {
                val session = n3ds
                value = if (session != null) {   // A 3DS game: the engine stands idle, its core has the speed.
                    val ff = (n3dsFfOn || n3dsFfHeld) && !n3dsSlowHeld
                    com.pokedaisy.app.n3ds.N3dsSpeed.shown(n3dsWanted(session, smart = false), N3DS_FF_UNCAPPED) to ff
                } else if (::engine.isInitialized && engine.running) {
                    val p = engine.playback
                    p.requestedSpeedNow() to p.fastForward
                } else 1f to false
                delay(250)
            }
        }
        com.pokedaisy.app.companion.ui.SpeedChip(speed.first, speed.second)
    }

    @androidx.compose.runtime.Composable
    private fun PerformanceReadout(under: @androidx.compose.runtime.Composable () -> Unit) {
        val reading by produceState(com.pokedaisy.app.companion.ui.PerfReading()) {
            val cpu = CpuUsage()
            val power = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            val cores = Runtime.getRuntime().availableProcessors()
            // A 3DS game's frames are its core's (gameFrames): the engine stands idle there, so FPS read 0 (Discord, 1.7.0).
            fun take(e: EmulatorEngine?) = gameFrames().let { frames ->
                PerformanceCounters(System.nanoTime(), frames, if (n3ds != null) frames else view.framesShown,
                    e?.workNanos ?: 0, telemetry.samplesTaken, telemetry.battleChecksTaken)
            }
            val initial = if (::engine.isInitialized) engine else null
            var previous = take(initial)
            var late = view.lateFrames
            initial?.takeMaxWorkNanos()
            withContext(Dispatchers.IO) { cpu.sample() }
            var thermalTick = 0
            var cachedThermal = if (android.os.Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else -1
            while (true) {
                delay(500)
                if (!::engine.isInitialized) continue
                val e = engine
                val current = take(e)
                val currentLate = view.lateFrames
                val seconds = ((current.atNanos - previous.atNanos) / 1e9).coerceAtLeast(0.001)
                val frameReading = current.since(previous, e.takeMaxWorkNanos())
                val cpuPct = withContext(Dispatchers.IO) { cpu.sample() }
                if (++thermalTick >= 4) {
                    thermalTick = 0
                    if (android.os.Build.VERSION.SDK_INT >= 29) cachedThermal = power.currentThermalStatus
                }
                val rt = Runtime.getRuntime()
                value = frameReading.copy(
                    latePerSecond = ((currentLate - late).coerceAtLeast(0) / seconds).toFloat(),
                    cpu = cpuPct, cores = cores,
                    refreshHz = e.refreshHz, refreshesPerFrame = e.refreshesPerFrame, timerFallback = e.timerFallback,
                    speed = e.currentSpeed,
                    audioDropouts = e.audioUnderruns,
                    batteryTempC = batteryTempC,
                    thermal = cachedThermal,
                    memoryMb = ((rt.totalMemory() - rt.freeMemory() + android.os.Debug.getNativeHeapAllocatedSize()) shr 20).toInt(),
                )
                previous = current
                late = currentLate
            }
        }
        com.pokedaisy.app.companion.ui.PerformanceOverlay(reading, under = under)
    }

    /**
     * The FIELD HUD ([com.pokedaisy.app.companion.ui.FieldHud]) over the game: shown while the engine says the
     * player is on the field and the snapshot agrees (a game read, no battle), SETTINGS > HUD is on and the
     * screen isn't held upright. Tracked by CompanionColors like the status bar: it sits on the game.
     */
    /**
     * The snapshots the companion draws: a new one whenever something but the frame clock changed, and once a second
     * for the clock alone (PLAY TIME, STATES' re-listing and a load's jump still follow it: a sample a frame apart
     * recomposed every tab for nothing). Shared by every collector.
     */
    private val companionSnapshots by lazy {
        telemetry.snapshot.distinctUntilChanged { a, b ->
            a.frameCounter / CLOCK_STEP_FRAMES == b.frameCounter / CLOCK_STEP_FRAMES && a.copy(frameCounter = b.frameCounter) == b
        }
    }

    /** The HUD's: the same without the clock (what of it the HUD needs it reads when it needs it: GameHudOverlays'
     * `currentFrame`), so a quiet field recomposes nothing. */
    private val hudSnapshots by lazy {
        telemetry.snapshot.distinctUntilChanged { a, b -> a.copy(frameCounter = b.frameCounter) == b }
    }

    /** [companionSnapshots] (or [hudSnapshots]) while [visible]; hidden, the last one stays (nothing collects, nothing
     * recomposes). */
    @androidx.compose.runtime.Composable
    private fun rememberCompanionSnapshot(visible: Boolean, hud: Boolean = false): com.pokedaisy.app.companion.data.SnapshotView {
        val snap by androidx.compose.runtime.produceState(telemetry.snapshot.value, visible) {
            if (visible) (if (hud) hudSnapshots else companionSnapshots).collect { value = it }
        }
        return snap
    }

    @androidx.compose.runtime.Composable
    private fun FieldHudContent() {
        val snap = rememberCompanionSnapshot(true, hud = true)
        val engine by hudEngine.collectAsState()
        val idle = remember { kotlinx.coroutines.flow.MutableStateFlow(false) }
        val onField by (engine?.onField ?: idle).collectAsState()
        val field = if (romIs3ds) n3dsOnField.value && !n3dsFloating.value
            else engine?.playback?.settledOnField == true
        val shown = com.pokedaisy.app.companion.ui.fieldHudShown(hudOn.value, hudUpright.value, field, snap)
        // One screen, the companion's panel closed: its open button joins the HUD's, and the edge tab steps aside
        // (for BATTLE BUTTONS' party window too, which sits in that corner). As the window it stays put while the
        // window is up too (under its dim): it doesn't vanish from the HUD the player sees around it.
        val panelClosed = ::sidePanel.isInitialized && (sidePanel.closed.value || sidePanel.enabled && sidePanel.windowMode)
        // Read here, so the tab steps aside when the DS battle menu comes up (a read in the SideEffect wouldn't redraw).
        val dsMenuMode = dsBattleMenu.mode
        androidx.compose.runtime.SideEffect {
            // A DS battle's menu sits in that corner too: the tab goes to the top right meanwhile (GitHub #595).
            if (::sidePanel.isInitialized) {
                sidePanel.tabInHud = shown && panelClosed || battlePicking.value
                sidePanel.tabRaised = dsMenuMode != 0 || dsCornerTaken.value
            }
        }
        // BATTLE BUTTONS: one screen held sideways, a single battle the game's touch input can steer (its state read
        // at least once this battle - it reads NONE in games without it).
        val battleRead = com.pokedaisy.app.companion.ui.rememberBattleButtonsRead(snap)
        // A DS game: only where DS LAYOUT floats its touch screen (the others, PICTURE IN PICTURE's inset too, show the
        // game's own panel), and out of the way while the floating touch screen is up (a bag, a party, a prompt).
        val dsIdle = remember { kotlinx.coroutines.flow.MutableStateFlow(false) }
        val dsWanted by (engine?.dsTouchWanted ?: dsIdle).collectAsState()
        val dsWindowUp = dsFloats.value && (dsWanted || dsWindowManual.value)
        val buttonsWanted = com.pokedaisy.app.companion.battleButtonsWanted(battleButtonsOn.value, hudSingleScreen.value, hudUpright.value, snap) && (!romIsNds || dsFloats.value && !dsPip.value)
        val buttons = buttonsWanted && battleRead && !dsWindowUp
        // Where BATTLE BUTTONS can't stand in for a DS battle's command panel, that panel floats in too.
        androidx.compose.runtime.SideEffect { engine?.dsBattleMenuFloats = dsFloats.value && !dsPip.value && !buttonsWanted }
        androidx.compose.runtime.CompositionLocalProvider(
            com.pokedaisy.app.companion.ui.LocalCompanionBack provides hudBack,
            com.pokedaisy.app.companion.ui.LocalClickSound provides playClick,
            com.pokedaisy.app.companion.ui.LocalGameSilent provides { battleInput.gameSilent },
        ) {
            // The QUICK MENU up: the HUD fades well back, so the menu is what stands out.
            // The buttons on the other screen's companion (X): the HUD steps back too, under the strip pointing there.
            val hudAlpha by androidx.compose.animation.core.animateFloatAsState(if (quickMenu.open || bottomFocus.value) 0.25f else 1f, label = "hudAlpha")
            val hudAlphaMod = if (hudAlpha < 1f) androidx.compose.ui.Modifier.graphicsLayer { alpha = hudAlpha } else androidx.compose.ui.Modifier
            // A 3DS game: its own HUD, in the game's smooth look (party, WILD, TOUCH, COMPANION).
            val hudPrefs = androidx.compose.runtime.remember { Prefs(this@PokeDaisyActivity) }
            if (romIs3ds) com.pokedaisy.app.companion.ui.XyFieldHud(
                snap, shown, n3dsTopRect.value,
                modifier = hudAlphaMod,
                wild = n3ds?.wildHere.orEmpty(),
                map = n3ds?.mapHere,
                bottomHidden = n3dsFieldHeld.value,
                itemUse = itemUse,
                onTouchScreen = if (n3dsFloats) ::toggleDsTouch else null,
                onOpenCompanion = if (panelClosed && companionButtonShown.value) ({ sidePanel.openPanel() }) else null,
                onTap = { com.pokedaisy.app.companion.FeatureTips.used(TipId.HUD) },
                onPanel = { hudPanelOpen.value = it },
                shows = hudStyle.value::shows,
                avoid = hudAvoid.value,
                fade = hudStyle.value.fade,
            ) else androidx.compose.runtime.CompositionLocalProvider(
                // POKéMON PICTURES (the Game Boy games, `pokemonPicturesOffered`): the HUD's party shows the front pictures too.
                com.pokedaisy.app.companion.ui.LocalPokemonPictures provides
                    com.pokedaisy.app.companion.ui.fieldHudPokemonPictures(snap, hudPrefs),
            ) { com.pokedaisy.app.companion.ui.FieldHud(
                // WINGS: the wings stay round the game in battles and menus too (a battle's matchup on the right).
                snap, (shown || hudWings.value && hudOn.value && snap.connected && snap.game != null) && !dsWindowUp, hudStyle.value,
                modifier = hudAlphaMod,
                clearTop = hudClear.value.first, clearBottom = hudClear.value.second,
                itemUse = itemUse, fly = flyAction,
                onOpenCompanion = if (panelClosed && companionButtonShown.value) ({ sidePanel.openPanel() }) else null,
                // WILD's icons: the companion takes the entry where it is (the other screen, docked upright); on one screen
                // held sideways the side panel / window opens on it, and a window over the game closes the HUD's panel.
                // Not a DS game: its touch screen can hold the other screen, where the jump wouldn't show.
                onOpenDex = if (romIsNds) null else { national, species ->
                    com.pokedaisy.app.companion.ui.DexJump.open(national, species)
                    if (::sidePanel.isInitialized && sidePanel.enabled) {
                        sidePanel.openPanel()
                        sidePanel.windowMode
                    } else false
                },
                onTouchScreen = if (romIsNds && dsFloats.value) ::toggleDsTouch else null,
                dsCorner = dsCornerTaken.value,
                dsClearBottom = dsHudClear.value,
                // The touch controls reach over that corner: the HUD stays on the game, clear of them.
                dsRoom = hudDsRoom.value.takeIf { hudAvoid.value.isEmpty() },
                dsTouch = hudDsTouch.value,
                frame = hudFrame.value ?: hudTouchFrame.value,
                avoid = hudAvoid.value,
                // (Read as the HUD is drawn again, with each sample: a ZOOM press moves the game's gauge within a second.)
                zoom = if (view.wide) view.camera.factor(view.camera.level) else 1f,
                closePanels = hudCloseTick.intValue,
                openPanel = hudOpenPanel.value, openTick = hudOpenTick.intValue,
                onTap = { com.pokedaisy.app.companion.FeatureTips.used(TipId.HUD) },
                onPanel = { hudPanelOpen.value = it },
                clockText = { millis -> android.text.format.DateFormat.getTimeFormat(this@PokeDaisyActivity).format(java.util.Date(millis)) },
            ) }
            // MOVE ADVICE: the card over the game while its summary asks which move to forget (also in a battle or a menu,
            // where the HUD itself is hidden).
            com.pokedaisy.app.companion.ui.MoveLearningOverlay(hudOn.value, hudUpright.value, snap, hudStyle.value)
            // A DS game: the game's own buttons over the end of its text box, driven like Gen 3's menus.
            if (romIsNds) {
                // A DS battle's menu is drawn by the floating window's view, under its dim ([buildDsStageViews]).
                androidx.compose.runtime.SideEffect {
                    dsStripShown.value = buttonsWanted && battleRead
                    dsStripActive.value = !dsWindowUp
                }
            } else if (romIs3ds) {
                androidx.compose.runtime.SideEffect {
                    dsStripShown.value = battleButtonsOn.value && n3dsBattle.value && snap.inBattle
                    dsStripActive.value = !n3dsFloating.value
                }
            } else com.pokedaisy.app.companion.ui.BattleButtons(
                snap, buttons, battleInput, battleHints.value,
                modifier = hudAlphaMod,
                core = coreFrame.value,
                clearTop = hudClear.value.first, clearBottom = hudClear.value.second,
                onWindow = { battlePicking.value = it }, avoid = hudAvoid.value,
                style = battleStyle.value,
            )
            com.pokedaisy.app.companion.ui.ReadAloudButton(
                coreFrame.value, readAloud.box?.first?.takeIf { readAloud.button }, readAloud.box?.second, readAloud.on, readAloud.speaking, hudStyle.value.look, readAloudFont.value, readAloud::toggle,
            )
            // HINTS ON GAME: each move's verdict inside the game's own move box, at its right edge.
            if (!romIsNds && !romIs3ds) com.pokedaisy.app.companion.ui.GameMoveHints(
                snap, hintsOnGameOn.value && battleHints.value, coreFrame.value,
                modifier = hudAlphaMod,
                wideView = coreWideView.value,
            )
            com.pokedaisy.app.companion.ui.QuickMenu(quickMenu, snap, quickActions, quickShown.value, hudStyle.value.look)
            com.pokedaisy.app.companion.ui.HealedAnimation(healShow.value, hudStyle.value.look) { healShow.value = null }
            // Co-op joined battles: the join prompt, the waits, the notices - over the game, HUD on or off.
            com.pokedaisy.app.companion.ui.CoopGameOverlays(
                coopOverlay, coopLockState.value, coopLockPartner.value, proposalOnGameScreen = secondScreen() == null,
                closeGame = { exitGame() }, showNotice = { showHud(it) }, joinHere = secondScreen() == null,
            )
            CoopJoinLayer()
            CoopSpeedLayer()
            CloudLayer()
            // X sent the buttons to the other screen's companion: the strip pointing there; the game leaving the
            // field (a battle, its PC opened from the companion) wants them back. Not a DS or 3DS game's, whose companion
            // has its own screen: a 3DS game never sets the idle engine's onField, so the COMPANION hotkey's companion
            // closed again at once (Discord, 1.7.0: X Legacy on a Retroid Pocket Duo).
            val focused = bottomFocus.value
            androidx.compose.runtime.LaunchedEffect(focused, onField, snap.inBattle) {
                if (focused && !twoScreenGame && (!onField || snap.inBattle)) setBottomFocus(false)
            }
            CompanionFocusStripe(
                // (Not for a battle's menu: the game's own text is there, and the turn gives the buttons back.)
                focused && !battleButtons.held, hudFrame.value, if (engine?.gba == false && engine?.nds == false) GB_ROWS else GBA_ROWS,
                // A DS / 3DS game's companion stays on its screen: the strip gives the game its buttons back (the touch
                // screen comes back with the COMPANION hotkey or BACK), else with COMPANION BUTTON off there was no way
                // to play with the companion showing.
                onClose = { setBottomFocus(false, keepScreen = twoScreenGame) },
            )
            // A feature tip over the game, when the companion has no screen of its own: top centre, clear of the
            // minimap and the area's name.
            androidx.compose.foundation.layout.BoxWithConstraints(androidx.compose.ui.Modifier.fillMaxSize()) {
                val narrow = maxWidth < 600.dp
                val clearTop = with(androidx.compose.ui.platform.LocalDensity.current) { hudClear.value.first.toDp() }
                com.pokedaisy.app.companion.ui.FeatureTipHost(
                    active = !tipsOnCompanion.value, roomy = false,
                    modifier = androidx.compose.ui.Modifier.padding(top = clearTop + 8.dp),
                    cardModifier = androidx.compose.ui.Modifier.width(maxWidth * if (narrow) 0.94f else 0.54f),
                    maxWidth = maxWidth, keys = ::tipKeys, onTry = ::tryTip,
                )
                com.pokedaisy.app.companion.ui.FlyStyleAskHost(
                    active = !tipsOnCompanion.value, roomy = false,
                    modifier = androidx.compose.ui.Modifier.padding(top = clearTop + 8.dp),
                    cardModifier = androidx.compose.ui.Modifier.width(maxWidth * if (narrow) 0.94f else 0.54f),
                    maxWidth = maxWidth, onAnswer = ::answerFlyStyle,
                )
                com.pokedaisy.app.companion.ui.BattleRetryAskHost(
                    asking = companionSettings.battleRetryAsking, active = !tipsOnCompanion.value, roomy = false,
                    modifier = androidx.compose.ui.Modifier.padding(top = clearTop + 8.dp),
                    cardModifier = androidx.compose.ui.Modifier.width(maxWidth * if (narrow) 0.94f else 0.54f),
                    maxWidth = maxWidth, onAnswer = ::answerBattleRetry,
                )
                com.pokedaisy.app.companion.ui.VoiceAskHost(
                    asking = voiceAsking.value && voice.state != com.pokedaisy.app.companion.VoiceSettings.State.READY, language = voice.language,
                    modifier = androidx.compose.ui.Modifier.padding(top = clearTop + 8.dp),
                    cardModifier = androidx.compose.ui.Modifier.width(maxWidth * if (narrow) 0.94f else 0.54f),
                    maxWidth = maxWidth,
                ) { get -> voiceAsking.value = false; if (get) voice.getVoice() }
            }
            com.pokedaisy.app.companion.ui.GameOverlayAlerts(
                snapshot = snap,
                achievements = RetroAchievements,
                itemPopupsOn = itemToastOn.value,
                itemToastReset = itemToastReset.intValue,
                clearTopPx = hudClear.value.first,
                clearBottomPx = hudClear.value.second,
                spoilersActive = !tipsOnCompanion.value,
                roomy = false,
                currentFrame = { telemetry.snapshot.value.frameCounter },
            )
        }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            gameTips.run(
                nowMillis = android.os.SystemClock::uptimeMillis,
                onFailure = { Log.w("pokedaisy", "tips", it) },
                afterTick = { runCatching { syncFlight() }.onFailure { Log.w("pokedaisy", "flight", it) } },
            )
        }
    }

    /** The touch controls' button rows, for the FIELD HUD to keep clear of. */
    private fun syncHudClear() {
        // EDIT LAYOUT hides the controls while their stand-ins move: the HUD stays where it was until DONE (GitHub #493).
        if (touchEditor.isOpen) return
        if (!::touchControls.isInitialized || !::stage.isInitialized) return
        if (touchControls.visibility != View.VISIBLE) {
            hudClear.value = 0 to 0
            hudTouchFrame.value = null
            hudAvoid.value = emptyList()
            return
        }
        // Only apply touch-control clearance / middle-column framing / button avoidance when the controls actually
        // overlap the HUD (e.g. not in foldable tabletop mode when controls sit below the hinge beside the companion).
        val touchBounds = stage.frames?.controls ?: androidx.compose.ui.geometry.Rect.Zero
        val hudBounds = fieldHudBounds
        val buttons = touchControls.buttonRects().map { androidx.compose.ui.geometry.Rect(it.left, it.top, it.right, it.bottom) }
        val insets = com.pokedaisy.app.companion.ui.hudTouchInsets(
            touchBounds, hudBounds,
            touchControls.clearTop, touchControls.clearBottom,
            touchControls.hudColumns(), buttons,
        )
        hudClear.value = insets.clearTop to insets.clearBottom
        hudTouchFrame.value = insets.frame
        hudAvoid.value = insets.avoid
        // WINGS' room depends on where the buttons are ([wingsBox]).
        if (stage.viewport.wings != null) stage.viewport.requestLayout()
    }

    /** The same status bar over the companion's tabs (SETTINGS > STATUS BAR > COMPANION). */
    private var companionStatusBarVisible by androidx.compose.runtime.mutableStateOf(false)
    private val statusBarContent: @androidx.compose.runtime.Composable () -> Unit = { StatusBarContent() }
    private val companionStatusBar get() = statusBarContent.takeIf { companionStatusBarVisible }

    @androidx.compose.runtime.Composable
    private fun StatusBarContent() {
        val snap by remember(telemetry) {
            telemetry.snapshot.distinctUntilChanged { a, b ->
                a.connected == b.connected && a.location.mapSecName == b.location.mapSecName && a.money == b.money
            }
        }.collectAsState(telemetry.snapshot.value)
        // The Library's name; a ROM the library hasn't named yet (a frontend launch) is
        // recognised here, off the main thread.
        val name by produceKeyedState(rom?.let { GameTitles.label(this@PokeDaisyActivity, Prefs(this@PokeDaisyActivity), it) }.orEmpty(), rom) {
            val r = rom ?: return@produceKeyedState
            if (withContext(Dispatchers.IO) { GameTitles.identify(this@PokeDaisyActivity, listOf(r)) }) {
                value = GameTitles.label(this@PokeDaisyActivity, Prefs(this@PokeDaisyActivity), r)
            }
        }
        RunningGameStatusBar(name, snap) { millis ->
            android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date(millis))
        }
    }

    /** Show the on-screen controls per SETTINGS > TOUCH CONTROLS > SHOW (AUTO: only with no controller), in its style. */
    private fun syncTouchControls() {
        if (!::touchControls.isInitialized) return
        val style = Prefs(this).touchControlsStyle
        val show = !touchEditor.isOpen && when (style.show) {
            com.pokedaisy.app.companion.TouchShow.ALWAYS -> true
            com.pokedaisy.app.companion.TouchShow.NEVER -> false
            com.pokedaisy.app.companion.TouchShow.AUTO -> !physicalPadUsed && !Controllers.anyConnected()
        }
        touchControls.style = style
        touchControls.portrait = touchUpright
        touchControls.sideMargin = if (::portraitPanel.isInitialized && portraitPanel.controlsBesideCompanion)
            com.pokedaisy.app.companion.ui.tabletopSideMargin(stage.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels) else 0
        touchControls.gameAspect = if (::stage.isInitialized) stage.viewport.aspect else 1.5f
        if (romIs3ds) touchControls.ffOn = n3dsFfOn
        // A co-op shared speed lights it while past 1x (the player's own FF doesn't run meanwhile).
        else if (::engine.isInitialized) touchControls.ffOn = engine.sharedSpeed?.let { it > 1f } ?: engine.fastForwardToggled
        val wasShown = touchControls.visibility == View.VISIBLE
        touchControls.visibility = if (show) View.VISIBLE else View.GONE
        // WINGS asks where the buttons are as the stage is laid out ([wingsBox]): shown or hidden, it asks again.
        if (show != wasShown && ::stage.isInitialized && stage.viewport.wings != null) stage.viewport.requestLayout()
        syncTouchSkin(style, show)
        // UNDER GAME upright: the controls' own strip under the companion (none while they're hidden), so they never lie
        // over the game - with EXPAND, or where nothing is left under the companion (a tablet, a DS game's 4:3).
        if (::portraitPanel.isInitialized) {
            val prefs = Prefs(this)
            val w = stage.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            portraitPanel.padStrip = if (show && portraitPanel.enabled && prefs.portraitCompanionUnderGame)
                com.pokedaisy.app.companion.ui.TouchGeometry.naturalHeight(style, w.toFloat(), resources.displayMetrics.density, !touchControls.shoulders, touchControls.dsButtons, touchControls.n3dsButtons)
            else 0
        }
        syncTouchExtras()
        syncHudClear()
        if (!show) { padKeys = 0; input.setTouchBits(webKeys); touchHeld = webKeys; touchMenuHeld = 0 }
    }

    /** The touch controls' ZOOM and REWIND drawn only where they can do something: ZOOM with EXPAND on, REWIND in a GBA /
     * Game Boy game (mGBA's rewind ring; with REWIND off a press says where to turn it on). */
    private fun syncTouchExtras() {
        if (!::touchControls.isInitialized || !::view.isInitialized) return
        val off = HashSet<com.pokedaisy.app.companion.TouchButton>()
        if (!view.wide) off += com.pokedaisy.app.companion.TouchButton.ZOOM
        if (romIsNds || romIs3ds) off += com.pokedaisy.app.companion.TouchButton.REWIND
        if (romBlocked != null) off += com.pokedaisy.app.companion.TouchButton.QUICK_MENU
        if (touchControls.unavailable != off) touchControls.unavailable = off
    }

    /** The touch controls' X / Y in a GBA / Game Boy game: the device's X / Y keys, through the same way as theirs (GAME
     * BUTTONS' START 2 / SELECT 2 / TO COMPANION, HOTKEYS, a rebind waiting for a key). A virtual device's, so they
     * never count as a controller (which would hide AUTO's touch controls). */
    private fun touchKey(keyCode: Int, down: Boolean) {
        val now = android.os.SystemClock.uptimeMillis()
        dispatchKeyEvent(KeyEvent(
            now, now, if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, keyCode, 0, 0,
            android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, android.view.InputDevice.SOURCE_KEYBOARD,
        ))
    }

    /** TOUCH CONTROLS > SKIN: the imported Delta skins (files/skins/). */
    private val skinStore by lazy { com.pokedaisy.app.companion.DeltaSkinStore(filesDir.toOkioPath() / "skins") }

    /** The skin's game placement handed to the stage, kept while it's the same skin (a new lambda relays it out). */
    private var skinGameFor: Pair<String, (Int, Int) -> androidx.compose.ui.geometry.Rect?>? = null

    /** SKIN's pick for this game's system on the touch controls, and (held sideways) the game in the skin's screen. */
    private fun syncTouchSkin(style: com.pokedaisy.app.companion.TouchControlsStyle, show: Boolean) {
        val system = when {
            touchControls.dsButtons -> com.pokedaisy.app.companion.SkinSystem.DS
            !touchControls.shoulders -> com.pokedaisy.app.companion.SkinSystem.GB
            else -> com.pokedaisy.app.companion.SkinSystem.GBA
        }
        // (Not on both sides of the companion: a skin is one picture, which would cover it.)
        val skin = if (show && touchControls.sideMargin == 0) style.skinFor(system)?.let { skinStore.load(it) } else null
        touchControls.skin = skin
        if (!::stage.isInitialized) return
        stage.viewport.skinHost = touchControls
        if (skin == null || touchControls.portrait) {
            skinGameFor = null
            stage.viewport.skinGame = null
            return
        }
        val fn = skinGameFor?.takeIf { it.first == skin.id + ":" + skin.dir.lastModified }?.second ?: run {
            val f: (Int, Int) -> androidx.compose.ui.geometry.Rect? = { w, h ->
                com.pokedaisy.app.companion.ui.skinFit(skin, w.toFloat(), h.toFloat(), portrait = false)?.game
            }
            skinGameFor = skin.id + ":" + skin.dir.lastModified to f
            f
        }
        stage.viewport.skinGame = fn
    }

    /** The touch controls' buttons: the game's, or the QUICK MENU's while it's open (each newly held one a press). Its
     * scrim takes new touches then, so that's a finger already down (the MENU button's) sliding on. */
    private var touchHeld = 0
    /** Touch buttons a DS battle's menu took ([dsBattleMenu]): kept from the game until let go, as [menuHeld] is. */
    private var touchMenuHeld = 0
    private fun onTouchKeys(gba: Int, turbo: Int) {
        val newly = gba and touchHeld.inv()
        touchHeld = gba
        touchMenuHeld = touchMenuHeld and gba
        if (quickMenu.open) {
            input.setTouchBits(0)
            menuKeyFor(newly)?.let { quickMenu.key(it) }
            return
        }
        // A co-op overlay (join prompt, wait, the partner's battle menu, FAST FORWARD TOGETHER) takes the touch pad's buttons the same way.
        if (coopOverlayUp()) {
            input.setTouchBits(0)
            menuKeyFor(newly)?.let { coopOverlayKey(it) }
            return
        }
        // A DS battle's menu on one screen steers with the touch controls' D-pad, A and B as with a controller's
        // (dsBattleTakes): they went to the game, whose battle menu (Platinum's) takes only the stylus (a player's report).
        if (dsBattleMenu.mode != 0) menuKeyFor(newly)?.let { if (dsBattleMenu.key(it)) touchMenuHeld = touchMenuHeld or newly }
        input.setTouchBits(gba and touchMenuHeld.inv(), turbo)
    }

    /** The touch controls' own buttons, and the ones a WEB COMPANION page holds: the game gets both. */
    @Volatile private var padKeys = 0
    @Volatile private var padTurbo = 0
    @Volatile private var webKeys = 0
    private fun onPadKeys(gba: Int, turbo: Int) {
        padKeys = gba
        padTurbo = turbo
        onTouchKeysAnyThread(gba or webKeys, turbo)
    }

    /** WEB COMPANION while it's on ([WebCompanion]), and its back stack: a page's companion is its own. */
    private var web: WebCompanion? = null
    private val webBack = com.pokedaisy.app.companion.ui.CompanionBack()
    private val webHost = object : com.pokedaisy.app.companion.WebCompanionControl.Host {
        override fun turn(on: Boolean) {
            web?.close()
            web = null
            if (!on) return
            val opened = WebCompanion(this@PokeDaisyActivity, webControls) { ctx ->
                DualScreenPresentation.companionView(
                    ctx, telemetry, stateSlots, companionSettings, battleInput, webBack, playClick, RetroAchievements,
                    statusBar = companionStatusBar, itemUse = itemUse, fly = flyAction, askForSupport = askForSupport,
                    gamePick = gamePick, shareBestEffort = shareBestEffort, quickActions = quickActions,
                )
            }
            web = opened
            opened.pause(!lifecycleStarted)
            opened.open { ok ->
                if (ok || web !== opened) return@open
                opened.close()
                web = null
                webSays(tr("Connect to Wi-Fi first"))
            }
        }

        override fun copyAddress() {
            val address = com.pokedaisy.app.companion.WebCompanionControl.address ?: return
            getSystemService(android.content.ClipboardManager::class.java)
                .setPrimaryClip(android.content.ClipData.newPlainText("web companion", address))
            webSays(tr("Link copied"))
        }
    }

    /** Over the game, or over the top screen's Settings when the row was tapped there. */
    private fun webSays(text: String) {
        if (lifecycleStarted) showHud(text) else Toast.makeText(applicationContext, text, Toast.LENGTH_SHORT).show()
    }

    private val webControls = object : WebCompanion.Controls {
        override fun buttons(bits: Int) {
            webKeys = webCoreKeys(bits)
            onTouchKeys(padKeys or webKeys, padTurbo)
        }
        override fun fastForward(on: Boolean) = companionSettings.setFfToggled(on)
        override fun quickMenu() = triggerQuickMenu(true)
        override fun zoom() { if (romIs3ds) n3dsZoomNext() else zoomStep() }
        override val dsGame get() = romIsNds || romIs3ds
        override val fastForwarding get() = companionSettings.ffToggled
    }
    private var lifecycleStarted = false

    /** The touch controls' buttons from either thread: the input windows' own (TouchInputWindows) set the game's at once;
     * anything a menu over the game takes (the QUICK MENU, a co-op prompt) goes through the UI thread as before. */
    private fun onTouchKeysAnyThread(gba: Int, turbo: Int) {
        if (android.os.Looper.myLooper() == mainLooper) return onTouchKeys(gba, turbo)
        if (quickMenu.open || coopOverlayUp() || dsBattleMenu.mode != 0 || touchMenuHeld != 0) { runOnUiThread { onTouchKeys(gba, turbo) }; return }
        touchHeld = gba
        input.setTouchBits(gba, turbo)
    }

    /** Nothing a touch could be meant for is open over the game (UI thread): the touch controls' input windows may take
     * the fingers on the buttons ([TouchInputWindows]); else the drawn pad does, under whatever is open. */
    private fun touchWindowsAllowed(): Boolean {
        if (touchEditor.isOpen || keyCapture.request != null || quickMenu.open || hudPanelOpen.value || battlePicking.value) return false
        if (customizeView != null) return false
        if (::sidePanel.isInitialized && sidePanel.overGame) return false
        if (coopOverlayUp() || coopOverlay.linkWait != null) return false
        if (coopLockState.value?.ui?.value?.let { it.waiting != null || it.partnerProposed } == true) return false
        if (expandOfferUp.value || bottomFocus.value || companionOverGame.value) return false
        if (!tipsOnCompanion.value && com.pokedaisy.app.companion.FeatureTips.scheduler?.current != null) return false
        if (!tipsOnCompanion.value && com.pokedaisy.app.companion.ui.FlyStyleAsk.showing) return false
        if (!tipsOnCompanion.value && companionSettings.battleRetryAsking) return false
        if (voiceAsking.value && voice.state != com.pokedaisy.app.companion.VoiceSettings.State.READY) return false
        return true
    }

    /** Touch extras and hotkeys share their action policy. Android retains the extra menu and native key delivery. */
    private fun onTouchAction(button: com.pokedaisy.app.companion.TouchButton, down: Boolean) {
        if (down && touchEditor.isOpen) return
        if (!::engine.isInitialized || gameActions.touch(button, down)) return
        when (button) {
            com.pokedaisy.app.companion.TouchButton.QUICK_MENU -> if (down) handleHotkey(Hotkeys.Event(Hotkeys.Action.QUICK_MENU, true))
            com.pokedaisy.app.companion.TouchButton.ZOOM -> if (down) handleHotkey(Hotkeys.Event(Hotkeys.Action.ZOOM, true))
            com.pokedaisy.app.companion.TouchButton.X -> touchKey(KeyEvent.KEYCODE_BUTTON_X, down)
            com.pokedaisy.app.companion.TouchButton.Y -> touchKey(KeyEvent.KEYCODE_BUTTON_Y, down)
            else -> Unit
        }
    }

    /** The game's screen as the touch controls see it: the stage, the game's picture, the controls' area (an upright
     * phone's gap, or beside a docked side panel), the companion under the game upright. Null before it's laid out. */
    private fun measuredTouchStage(): com.pokedaisy.app.companion.TouchStage? {
        if (!::stage.isInitialized || stage.width == 0 || stage.height == 0) return null
        val w = stage.width.toFloat()
        val h = stage.height.toFloat()
        val area = stage.frames?.controls ?: androidx.compose.ui.geometry.Rect(0f, 0f, w, h)
        val picture = stage.gameBounds()
        val aspect = stage.viewport.aspect
        val portrait = touchUpright
        // EXPAND: the map fills the game's whole view.
        val game = if (::portraitPanel.isInitialized && portraitPanel.expand) {
            picture
        } else hudFrame.value?.translate(fieldHudBounds.left, fieldHudBounds.top) ?: run {
            com.pokedaisy.app.companion.ui.fittedGamePicture(
                view.width.toFloat(), view.height.toFloat(), aspect, topAligned = portrait)
                .translate(picture.left, picture.top)
        }
        return com.pokedaisy.app.companion.TouchStage(
            w, h, resources.displayMetrics.density, portrait, game, area,
            companion = if (portrait || touchControls.sideMargin > 0) portraitPanel.companionBounds() else null,
            gameAspect = aspect, gameBoy = !touchControls.shoulders, ds = touchControls.dsButtons, n3ds = touchControls.n3dsButtons,
            sideMargin = touchControls.sideMargin.toFloat(),
        )
    }

    /** The newest savestate's picture of this game, for TOUCH CONTROLS' preview; null = none. */
    private fun newestStateShot(): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
        states?.allSlots()?.mapNotNull { it.thumb }?.maxByOrNull { it.lastModified() }
            ?.let { android.graphics.BitmapFactory.decodeFile(it.path) }?.asImageBitmap()
    }.getOrNull()

    /** EDIT LAYOUT over the running game (TOUCH CONTROLS' row on the companion): the companion's window steps aside,
     * the controls themselves hide while their stand-ins are moved, and DONE / BACK keeps the layout. */
    private val touchRev = androidx.compose.runtime.mutableIntStateOf(0)
    private val touchEditor = com.pokedaisy.app.companion.ui.TouchEditorState(
        read = { Prefs(this).touchControlsStyle }, write = { Prefs(this).touchControlsStyle = it },
        closed = { touchRev.intValue++; syncTouchControls() })

    /** HUD > EDIT LAYOUT: the HUD's parts dragged over the game ([com.pokedaisy.app.companion.ui.HudEditor]); DONE keeps them
     * as the player's layout in use (a new one when LAYOUT was a built-in one). */
    private fun openHudEditor() {
        if (com.pokedaisy.app.companion.ui.HudEditor.open) return
        if (::sidePanel.isInitialized) sidePanel.closeWindow()
        closeCompanionWindow()
        val prefs = Prefs(this)
        com.pokedaisy.app.companion.ui.HudEditor.begin(prefs.fieldHudStyle) { places ->
            prefs.fieldHudStyle = prefs.fieldHudStyle.withPlaces(places)
            hudStyle.value = prefs.fieldHudStyle
        }
    }

    // --- CUSTOMIZE over the game (docs/plans/customize-wizard.md's phase 2) ---------------------------------------------
    // The wizard in this activity's own window (focusable, so keys and Compose focus work wherever the stage is), the game
    // paused under it. With the companion on the other screen (two screens, not swapped) that companion is the preview
    // (CustomizeLive); otherwise the live companion is drawn beside / over the wizard.

    private val customizeBack = com.pokedaisy.app.companion.ui.CompanionBack()
    private val customizeOverlays = com.pokedaisy.app.companion.ui.OverlayStack()
    private var customizeView: androidx.compose.ui.platform.ComposeView? = null
    private var customizeWizard: com.pokedaisy.app.companion.ui.CustomizeWizard? = null
    private var customizeElsewhere = false

    private fun openCustomize() {
        if (customizeView != null || !::engine.isInitialized) return
        if (::sidePanel.isInitialized) sidePanel.closeWindow()
        closeCompanionWindow()
        setBottomFocus(false)
        if (quickMenu.open) quickMenu.close()
        input.releaseAll()
        if (::hotkeys.isInitialized) for (e in hotkeys.releaseAll()) handleHotkey(e)
        engine.pausedByMenu = true
        // Its settings are every game's (none is in PerGameSettings.KEYS); the library's own steps are left out here.
        val wizard = com.pokedaisy.app.companion.ui.CustomizeWizard(
            com.pokedaisy.app.companion.ui.WizardStep.forPlace(inGame = true), Prefs(this), inGame = true,
        )
        val elsewhere = presentation?.isShowing == true && mainCompanion == null && !twoScreenGame && !debugMirror
        customizeWizard = wizard
        customizeElsewhere = elsewhere
        if (elsewhere) com.pokedaisy.app.companion.ui.CustomizeLive.begin(wizard)
        val owner = stageOwner
        val v = androidx.compose.ui.platform.ComposeView(this).apply {
            if (owner != null) {
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
            }
            compositionContext = stageRecomposer
            isFocusable = true
            isFocusableInTouchMode = true
            // A tap on the dim around the wizard is the wizard's, never the game's.
            isClickable = true
            setContent {
                com.pokedaisy.app.companion.ui.theme.AppTheme {
                    val snap by telemetry.snapshot.collectAsState()
                    com.pokedaisy.app.companion.ui.CustomizeHost(
                        wizard, snap, previewElsewhere = elsewhere, back = customizeBack, overlays = customizeOverlays,
                        onClose = { closeCustomize(keep = true) }, overGame = true,
                    )
                }
            }
        }
        // Anything that replaces this activity's content while it's up (a screen swap) takes the wizard with it: close it
        // then, so the game never stays paused under a wizard nobody can see.
        v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {}
            override fun onViewDetachedFromWindow(view: View) {
                view.post { if (customizeView === v && !v.isAttachedToWindow) closeCustomize(keep = true) }
            }
        })
        addContentView(v, android.view.ViewGroup.LayoutParams(-1, -1))
        customizeView = v
        v.requestFocus()
        // The touch pad's own input windows let every finger through to the wizard now (touchWindowsAllowed).
        if (::touchControls.isInitialized) touchControls.syncInputWindows()
    }

    /** Leaves CUSTOMIZE ([keep]: with what's picked; each pick is saved already) and lets the game go on. */
    private fun closeCustomize(keep: Boolean) {
        val v = customizeView ?: return
        customizeView = null   // first: the detach below must not close it again
        if (keep) customizeWizard?.keep()
        customizeWizard = null
        (v.parent as? android.view.ViewGroup)?.removeView(v)
        v.disposeComposition()
        com.pokedaisy.app.companion.ui.CustomizeLive.end()
        if (::engine.isInitialized) engine.pausedByMenu = false
        input.releaseAll()
        if (::touchControls.isInitialized) touchControls.syncInputWindows()
    }

    /** BACK in CUSTOMIZE: a pop-up first, then the wizard's own back (a step, or KEEP YOUR CHANGES?), else it closes. */
    private fun customizeBackTap() {
        if (!customizeOverlays.dismissTop() && !customizeBack.back()) closeCustomize(keep = true)
    }

    /**
     * A key while CUSTOMIZE is open: the game's buttons as bound - the D-pad and A move Compose's focus over the tiles, B is
     * BACK, L / R a step, Y SEE BEFORE, X FULL VIEW (one screen), START to ALL SET. Nothing reaches the game or the hotkeys.
     * Null = not its business (closed, BACK, the volume keys).
     */
    private fun customizeTakes(event: KeyEvent): Boolean? {
        val v = customizeView ?: return null
        val wizard = customizeWizard ?: return null
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN ||
            code == KeyEvent.KEYCODE_VOLUME_MUTE) return null
        if (event.action != KeyEvent.ACTION_DOWN) return true
        val repeat = event.repeatCount > 0
        val key = when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> MenuKey.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> MenuKey.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> MenuKey.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> MenuKey.RIGHT
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> MenuKey.A
            KeyEvent.KEYCODE_BUTTON_MODE -> MenuKey.B
            else -> menuKeyFor(input.buttonFor(code) ?: 0)
        } ?: return true
        val popUp = customizeOverlays.isOpen
        when (key) {
            MenuKey.UP, MenuKey.DOWN, MenuKey.LEFT, MenuKey.RIGHT, MenuKey.A -> sendFocusKey(v, key, repeat) {}
            MenuKey.B -> if (!repeat) customizeBackTap()
            MenuKey.L -> if (!repeat && !popUp) { if (wizard.first) customizeBack.back() else wizard.back() }
            MenuKey.R -> if (!repeat && !popUp) wizard.next()
            MenuKey.Y -> if (!repeat && !popUp) wizard.toggleBefore()
            MenuKey.X -> if (!repeat && !popUp && !customizeElsewhere) wizard.fullPreview = !wizard.fullPreview
            MenuKey.START -> if (!repeat && !popUp) wizard.goTo(wizard.steps.lastIndex)
            else -> {}
        }
        return true
    }

    private fun openTouchEditor() {
        if (touchEditor.isOpen) return
        val measured = measuredTouchStage() ?: return
        if (::engine.isInitialized) {
            gameActions.cancelTouch()
            engine.rewindHold.revoke()
        }
        if (::sidePanel.isInitialized) sidePanel.closeWindow()
        input.setTouchBits(0)
        touchEditor.open(measured)
        syncTouchControls()
    }

    // --- input ---------------------------------------------------------------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        noteKeyDelay(event)
        noteModeKey(event)
        // The companion's rebind waiting for keys: they're its alone - not the game's, the hotkeys' or BACK's.
        if (keyCapture.onKey(event)) return true
        // CUSTOMIZE over the game: every button is its (the game is paused under it).
        customizeTakes(event)?.let { return it }
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) {
            return super.dispatchKeyEvent(event)
        }
        val down = event.action == KeyEvent.ACTION_DOWN
        val trigger = triggerMenuKey(event.keyCode) != null
        if (trigger && !down) companionTriggers.up(event.keyCode, CompanionTriggers.Source.KEY)
        else if (!trigger && down && !event.isSystem) companionTriggers.gameUsed()
        bottomFocusTakes(event)?.let { return it }
        // The co-op prompt / waits / battle menu first: with the single-screen companion window open it would otherwise own every key
        // and the join prompt would time out unanswered.
        coopOverlayTakes(event)?.let { return it }
        menuKeyTakes(event)?.let { return it }
        quickMenuTakes(event)?.let { return it }
        dsBattleTakes(event)?.let { return it }
        if (down && event.repeatCount == 0 && companionTriggerTakes(event.keyCode, CompanionTriggers.Source.KEY)) {
            menuHeld.add(event.keyCode)
            return true
        }
        if (hotkeyTakes(event.keyCode, down, repeat = down && event.repeatCount > 0)) return true
        battleSteerTakes(event)?.let { return it }
        if (input.onKey(event.keyCode, down)) {
            if (down && !physicalPadUsed && event.device?.isVirtual == false) {
                physicalPadUsed = true
                syncTouchControls()
            }
            return true
        }
        // A controller's HOME / guide button (unbound): a BACK tap - the companion's back, or the side panel.
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_MODE) {
            if (!down && !event.isCanceled) modeBackTap()
            return true
        }
        if (down && event.repeatCount == 0 && event.keyCode != KeyEvent.KEYCODE_BACK) {
            // Helps discover a device's real keycodes (e.g. L2/R2) for rebinding.
            Log.i("pokedaisy", "unmapped key ${event.keyCode} (${KeyEvent.keyCodeToString(event.keyCode)})")
        }
        return super.dispatchKeyEvent(event)
    }

    // --- TO COMPANION (X by default): the buttons on the other screen's companion (two screens, a GBA / Game Boy game's field) ---

    /**
     * The game's buttons steer the companion on the other screen, as a DS game's X opens its menu on the touch screen:
     * GAME BUTTONS' TO COMPANION (X by default) on the field ([canFocusBottom]) sends them down there, the game gets none
     * ([bottomFocusTakes]) and a silver strip on its picture points down ([CompanionFocusStripe]). It again, START, B (or BACK) with nothing
     * left to go back from, a tap on the strip, or the game leaving the field bring them back. Compose state: the
     * companion ([CompanionFocusHost]) and the HUD read it.
     */
    private val bottomFocus = androidx.compose.runtime.mutableStateOf(false)
    /** The companion's keys while [bottomFocus] (L / R step the tabs; the D-pad and A move its focus). */
    private val bottomKeys = com.pokedaisy.app.companion.ui.CompanionKeys()
    /** The joystick's D-pad / stick directions while [bottomFocus], so a new one is a press. */
    private var bottomHat = 0

    /** A DS game with the companion on the second screen's switch, where the game's buttons can reach it (not SWAP SCREENS'). */
    private fun dsCompanionKeyed() = twoScreenGame && dsBottom != null && presentation?.isShowing == true && !Prefs(this).swapScreens

    /** TO COMPANION can take the buttons down now: a GBA / Game Boy game on the field with its controls free (no text box, script or
     * START menu, where the field read knows), the companion on the other screen, nothing else holding the buttons. */
    private fun canFocusBottom(): Boolean {
        if (twoScreenGame || debugMirror || companionClosed || companionOverGame.value) return false
        // The other screen, or the companion under the game on a phone held upright (GitHub discussion #308).
        if (presentation?.isShowing != true && !(::portraitPanel.isInitialized && portraitPanel.enabled)) return false
        if (!::engine.isInitialized || !engine.onField.value || engine.fieldLocked) return false
        if (quickMenu.open || touchEditor.isOpen || keyCapture.request != null) return false
        if (::sidePanel.isInitialized && sidePanel.windowOpen) return false
        val snap = telemetry.snapshot.value
        return snap.hasData && !snap.inBattle
    }

    /** The D-pad on the companion's battle buttons over a DS / 3DS game's touch screen ([com.pokedaisy.app.companion.BattleButtons]). */
    private val battleButtons = com.pokedaisy.app.companion.BattleButtons()

    private fun battleButtonsReach() = dsCompanionKeyed() && dsBottom?.showingCompanion == true && !bottomFocus.value &&
        !quickMenu.open && !touchEditor.isOpen && keyCapture.request == null && customizeView == null &&
        !companionOverGame.value && !(::sidePanel.isInitialized && sidePanel.windowOpen)

    private fun onCompanionBattleMenu(menu: Int) {
        battleButtons.menu = menu
        if (menu != com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE) syncBattleButtons(dsBattleInputNow())
    }

    private fun dsBattleInputNow() = if (romIs3ds) n3ds?.battle?.input ?: com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
        else telemetry.snapshot.value.battleInputState

    private fun syncBattleButtons(input: Int) {
        battleButtons.targets = battleInput.doubles
        when (battleButtons.sync(input, battleButtonsReach())) {
            com.pokedaisy.app.companion.BattleButtons.Move.TAKE -> setBottomFocus(true)
            com.pokedaisy.app.companion.BattleButtons.Move.RELEASE -> setBottomFocus(false, keepScreen = true)
            null -> Unit
        }
    }

    /** The D-pad's first press on a battle menu the companion covers ([battleButtons]): the buttons go down with it. */
    private fun battleButtonsTake(bits: Int): Boolean {
        if (bits and DPAD_KEYS == 0 || battleButtons.held || !battleButtons.press(battleButtonsReach())) return false
        setBottomFocus(true)
        return true
    }

    /** [keepScreen]: the DS bottom screen is left as it is (a raised touch screen isn't the player's pick to save). */
    private fun setBottomFocus(on: Boolean, keepScreen: Boolean = false) {
        if (bottomFocus.value == on) return
        if (on && ::engine.isInitialized) cancelRewindForOverlay()
        bottomFocus.value = on
        // A DS game's second screen goes back to its touch screen with the buttons (but for a battle's own hand-over: the
        // companion was there before it); a hidden upright companion comes up.
        if (!on && twoScreenGame && !keepScreen && !battleButtons.held) dsBottom?.show(false)
        if (!on) battleButtons.released(byPlayer = !keepScreen)
        if (on && ::portraitPanel.isInitialized && portraitPanel.enabled) portraitPanel.reveal()
        // The player's held keys let go in the game (which runs on), and the other way round.
        input.releaseAll()
        bottomHat = 0
        hatRepeat.stop()
        if (on && ::view.isInitialized) view.camera.let { it.stickX = 0f; it.stickY = 0f }
    }

    /**
     * A key with the buttons on the other screen's companion, or TO COMPANION's taking them there - null = not its business. Keys
     * pressed there stay away from the game until let go ([menuHeld]); the hotkeys only hear releases (a hold let go).
     */
    private fun bottomFocusTakes(event: KeyEvent): Boolean? {
        val code = event.keyCode
        val down = event.action == KeyEvent.ACTION_DOWN
        if (code == KeyEvent.KEYCODE_BACK) return null
        // (A battle menu under the companion: the D-pad press that takes the buttons down is the companion's first.)
        if (!bottomFocus.value && !(down && event.repeatCount == 0 && battleButtonsTake(input.buttonFor(code) ?: 0))) {
            if (!down || event.repeatCount != 0 || !input.isCompanion(code) || !canFocusBottom()) return null
            setBottomFocus(true)
            menuHeld.add(code)
            return true
        }
        if (::hotkeys.isInitialized && hotkeysOn && (!down || event.repeatCount == 0)) {
            for (e in hotkeys.onKey(code, down)) if (!e.pressed || e.action == Hotkeys.Action.COMPANION) handleHotkey(e)
        }
        if (code == KeyEvent.KEYCODE_BUTTON_MODE) {
            if (!down && !event.isCanceled) modeBackTap()
            return true
        }
        val x = input.isCompanion(code)
        // TO COMPANION's key goes back whatever it presses in the game (START 2, by default).
        val key = if (x) MenuKey.X else menuKeyFor(input.buttonFor(code) ?: 0) ?: triggerMenuKey(code) ?: return super.dispatchKeyEvent(event)
        if (!down) {
            menuHeld.remove(code)
            return true
        }
        val first = event.repeatCount == 0
        // A key held from before: its repeats aren't presses.
        if (first) menuHeld.add(code) else if (code !in menuHeld) return true
        when (key) {
            MenuKey.X, MenuKey.START -> if (first) setBottomFocus(false)
            MenuKey.B -> if (first && !companionBack.back()) setBottomFocus(false)
            MenuKey.L2, MenuKey.R2 -> if (first && companionTriggers.down(code, CompanionTriggers.Source.KEY)) bottomKeys.key(key)
            else -> bottomKeys.key(key, repeat = !first)
        }
        return true
    }

    /** A joystick's D-pad / stick while the buttons are on the other screen's companion: each direction that comes on
     * is a press (a screen that steers with the stick itself takes it; the hat stays the D-pad). */
    private fun bottomMotion(event: MotionEvent): Boolean {
        var bits = GbaInput.motionBits(event) ?: return false
        if (bottomKeys.stick(event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y))) {
            val hx = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
            bits = (if (hx < -0.5f) CoreKey.LEFT else 0) or (if (hx > 0.5f) CoreKey.RIGHT else 0) or
                (if (hy < -0.5f) CoreKey.UP else 0) or (if (hy > 0.5f) CoreKey.DOWN else 0)
        }
        val pressed = bits and bottomHat.inv()
        bottomHat = bits
        menuKeyFor(pressed)?.let { bottomKeys.key(it) }
        // Held: it repeats, as a held key does (a hat's axes never do by themselves).
        hatRepeat.update(bits, pressed) { bit -> if (bottomFocus.value) menuKeyFor(bit)?.let { bottomKeys.key(it, repeat = true) } else hatRepeat.stop() }
        return true
    }

    /** A hat / stick direction held while the buttons steer the companion (the window or the other screen's), repeated. */
    private val hatRepeat = HatRepeat()

    // --- the companion's window (one screen, SidePanel) -----------------------------

    /** Keys pressed while the window was open: the game doesn't see them until they're let go (the B that closed it). */
    private val menuHeld = HashSet<Int>()
    /** The joystick's D-pad / stick directions while the window is open, so a new one is a press. */
    private var menuHat = 0

    /** The window came up (the buttons are the companion's: the player's held keys let go in the game, which runs
     * on) or went away (the buttons are the game's again). */
    private fun onCompanionWindow(open: Boolean) {
        if (open && ::engine.isInitialized) cancelRewindForOverlay()
        input.releaseAll()
        menuHat = 0
        hatRepeat.stop()
        if (open) view.camera.let { it.stickX = 0f; it.stickY = 0f }
    }

    /**
     * A key while the companion's window is open: the game's buttons (as the player bound them) steer it - null = not
     * the window's business (it's closed and the key wasn't pressed in it, BACK, or a key that's no button, like
     * the volume). The hotkeys still hear every key, but only to let go of a hold (FF / slow-mo held as it opened).
     */
    /**
     * How long a button press waited before it reached here, on the UI thread that also draws the companion: logged when
     * late, and LIGHT COMPANION's AUTO counts the late ones (an RG DS's buttons did nothing after FIGHT until the
     * companion had drawn the move list). A device it finds slow is remembered, and starts light from then on.
     */
    private fun noteKeyDelay(event: KeyEvent) {
        // System keys don't count: Android holds the volume keys back ~150 ms itself (it waits for a volume + power
        // chord), which once made the Thor's AUTO turn LIGHT COMPANION on.
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0 || event.isSystem) return
        val now = android.os.SystemClock.uptimeMillis()
        val delay = now - event.eventTime
        if (delay < com.pokedaisy.app.companion.LightCompanion.LATE_KEY_MS) return
        Log.w("pokedaisy/perf", "key ${KeyEvent.keyCodeToString(event.keyCode)} reached the game $delay ms late")
        if (com.pokedaisy.app.companion.LightCompanion.noteKeyDelay(delay, now)) {
            Log.w("pokedaisy/perf", "buttons keep coming late: LIGHT COMPANION's AUTO turns it on")
            Prefs(this).lightCompanionMeasured = true
            if (com.pokedaisy.app.companion.LightCompanion.on) syncGameScreen()
        }
    }

    private fun menuKeyTakes(event: KeyEvent): Boolean? {
        val code = event.keyCode
        val down = event.action == KeyEvent.ACTION_DOWN
        if (code == KeyEvent.KEYCODE_BACK) return null
        if (!::sidePanel.isInitialized || !sidePanel.windowOpen) {
            if (code !in menuHeld) return null
            if (!down) {
                menuHeld.remove(code)
                // The hotkeys heard it go down (in the window, the QUICK MENU or with X's companion focus): they hear it
                // let go too, else it stays held for them and a later key alone completes its chord (GitHub #264: X
                // that ended the focus, then SELECT minutes later, ran SELECT + X's EXIT GAME).
                if (::hotkeys.isInitialized) for (e in hotkeys.onKey(code, false)) if (!e.pressed) handleHotkey(e)
            }
            return true
        }
        if (::hotkeys.isInitialized && hotkeysOn && (!down || event.repeatCount == 0)) {
            for (e in hotkeys.onKey(code, down)) if (!e.pressed) handleHotkey(e)
        }
        if (code == KeyEvent.KEYCODE_BUTTON_MODE) {
            if (!down && !event.isCanceled) modeBackTap()
            return true
        }
        // The bumpers step the tabs even when no game button has them: the library and Settings read them as they are, and
        // with L / R cleared from GAME BUTTONS the window over the game didn't (Discord, 1.7.1-beta.4: an MCON's L1 / R1).
        val bits = input.buttonFor(code) ?: when (code) {
            KeyEvent.KEYCODE_BUTTON_L1 -> CoreKey.L
            KeyEvent.KEYCODE_BUTTON_R1 -> CoreKey.R
            else -> 0
        }
        val key = menuKeyFor(bits) ?: triggerMenuKey(code) ?: return super.dispatchKeyEvent(event)
        if (!down) {
            menuHeld.remove(code)
            return true
        }
        val first = event.repeatCount == 0
        // A key held from before the window opened: its repeats aren't presses.
        if (first) menuHeld.add(code) else if (code !in menuHeld) return true
        if (key != MenuKey.L2 && key != MenuKey.R2) sidePanel.menuKey(key, repeat = !first)
        else if (first && companionTriggers.down(code, CompanionTriggers.Source.KEY)) sidePanel.menuKey(key)
        return true
    }

    /**
     * A key while the QUICK MENU is open: the game's buttons (as bound) steer it and stay away from the game until let go
     * ([menuHeld], like the companion window's); the hotkeys hear everything (its own button letting go runs a held pick).
     * Null = not its business (closed, BACK, a key that's no button).
     */
    private fun quickMenuTakes(event: KeyEvent): Boolean? {
        if (!quickMenu.open) return null
        val code = event.keyCode
        val down = event.action == KeyEvent.ACTION_DOWN
        if (code == KeyEvent.KEYCODE_BACK) return null
        if (::hotkeys.isInitialized && hotkeysOn) {
            if (!down || event.repeatCount == 0) for (e in hotkeys.onKey(code, down)) handleHotkey(e)
            if (hotkeys.consumes(code)) return true
        }
        val key = menuKeyFor(input.buttonFor(code) ?: 0) ?: return null
        if (!down) {
            menuHeld.remove(code)
            return true
        }
        menuHeld.add(code)
        if (quickMenu.open) quickMenu.key(key)
        return true
    }

    // --- HIDE BATTLE MENU: the D-pad on the companion's battle buttons ---------------------------------

    /** D-pad keys a press of which [battleSteerTakes] took: their releases stay away from the game too. */
    private val steerHeld = HashSet<Int>()
    /** The stick / hat directions while it steers ([steerMotion]), so a new one is a press. */
    private var steerHat = 0

    /**
     * HIDE BATTLE MENU with the game on its action menu (off its screen, the companion's buttons standing in): the D-pad
     * moves the cursor round those buttons as the bottom screen lays them out, FIGHT over BAG / RUN / POKéMON
     * ([EmulatorEngine.steerBattleMenu]), not round the game's unseen 2 x 2. A and B stay the game's own, so they act on the
     * button the companion lights. Null = not its business (another key, or the menu isn't hidden there).
     */
    private fun battleSteerTakes(event: KeyEvent): Boolean? {
        val code = event.keyCode
        if (event.action != KeyEvent.ACTION_DOWN) return if (steerHeld.remove(code)) true else null
        val dir = (input.buttonFor(code) ?: return null) and DPAD_KEYS
        if (dir == 0) return null
        // A held direction's repeats: no more steps (the game moves its cursor once a press too).
        if (event.repeatCount > 0) return if (code in steerHeld) true else null
        if (!steerPress(dir)) return null
        steerHeld.add(code)
        return true
    }

    /** A joystick's D-pad hat / stick while the hidden action menu is up: each direction that comes on is a press
     * ([battleSteerTakes]); centred, it's let go in the game too, so nothing stays held there. */
    private fun steerMotion(event: MotionEvent): Boolean {
        val bits = (GbaInput.motionBits(event) ?: return false) and DPAD_KEYS
        if (!::engine.isInitialized || engine.battleMenuHidden != BATTLE_MENU_ACTIONS) {
            steerHat = 0
            return false
        }
        val pressed = bits and steerHat.inv()
        steerHat = bits
        if (bits == 0) {
            input.onMotion(event)
            return true
        }
        if (pressed != 0) steerPress(pressed)
        return true
    }

    /** One D-pad press for the hidden action menu: taken (with the companion's click when the cursor moves - the game
     * hears no press, so plays no sound of its own) or not. */
    private fun steerPress(dir: Int): Boolean {
        if (!::engine.isInitialized) return false
        val from = engine.battleMenuCursor
        if (!engine.steerBattleMenu(dir)) return false
        if (from >= 0 && HiddenMenuSteer.next(from, dir) != from) playClick()
        return true
    }

    /** A DS battle's Gen 3 menu is up ([dsBattleMenu]): the D-pad, A and B are its, kept from the game until let go. */
    private fun dsBattleTakes(event: KeyEvent): Boolean? {
        val code = event.keyCode
        if (dsBattleMenu.mode == 0 && code !in menuHeld) return null
        if (code == KeyEvent.KEYCODE_BACK) return null
        val key = menuKeyFor(input.buttonFor(code) ?: 0) ?: return null
        if (event.action != KeyEvent.ACTION_DOWN) return if (menuHeld.remove(code)) true else null
        if (dsBattleMenu.mode == 0) return null
        if (event.repeatCount == 0 && !dsBattleMenu.key(key)) return null
        menuHeld.add(code)
        return true
    }

    /** A joystick's D-pad hat while a DS battle's menu is up: each direction that comes on is a press. */
    private fun dsBattleMotion(event: MotionEvent): Boolean {
        val bits = GbaInput.motionBits(event) ?: return false
        val pressed = bits and dsBattleHat.inv()
        dsBattleHat = bits
        menuKeyFor(pressed)?.let { dsBattleMenu.key(it) }
        return true
    }

    /** A joystick's D-pad / stick while the QUICK MENU is open: each direction that comes on is a press. */
    private fun quickMotion(event: MotionEvent): Boolean {
        quickStickOff = GbaInput.motionBits(event)?.let { it != 0 } == true
        // The ring: the left stick points at a tile (its D-pad hat still steps, below).
        if (quickMenu.ring && event.isFromSource(InputDevice.SOURCE_JOYSTICK) &&
            kotlin.math.abs(event.getAxisValue(MotionEvent.AXIS_HAT_X)) < 0.5f && kotlin.math.abs(event.getAxisValue(MotionEvent.AXIS_HAT_Y)) < 0.5f &&
            quickMenu.aim(event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y))
        ) {
            quickHat = 0
            return true
        }
        val bits = GbaInput.motionBits(event) ?: return false
        val pressed = bits and quickHat.inv()
        quickHat = bits
        menuKeyFor(pressed)?.let { quickMenu.key(it) }
        return true
    }

    /** L2 / R2 that no game button is bound to: the companion's own (SETTINGS' group tabs). */
    private fun triggerMenuKey(code: Int): MenuKey? = when (code) {
        KeyEvent.KEYCODE_BUTTON_L2 -> MenuKey.L2
        KeyEvent.KEYCODE_BUTTON_R2 -> MenuKey.R2
        else -> null
    }

    private val companionTriggers = CompanionTriggers()

    /** Two screens, the companion last touched, and its open page takes the triggers (SETTINGS' group tabs): [code]'s press
     * is the companion's. Else it goes on to the hotkeys and the game. */
    private fun companionTriggerTakes(code: Int, source: CompanionTriggers.Source): Boolean {
        val key = triggerMenuKey(code) ?: return false
        if (!companionTriggers.onCompanion || presentation?.isShowing != true || input.buttonFor(code) != null) return false
        // A DS or 3DS game on its touch screen: the companion waits behind it, its page still composed.
        if (twoScreenGame && dsBottom?.showingCompanion != true) return false
        // The pull's second report (a key and an axis both): the first one's.
        if (!companionTriggers.down(code, source)) return true
        return bottomKeys.key(key).also { if (!it) companionTriggers.up(code, source) }
    }

    /** A finger on the screen with the companion ([companion]) or with the game. */
    private fun screenTouched(companion: Boolean) {
        if (companion) companionTriggers.companionTouched() else companionTriggers.gameUsed()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) screenTouched(companion = mainCompanion != null)
        // FADE WHILE WALKING: any finger brings the HUD back but one on a touch control, or it never could stay faded.
        if (mainCompanion == null && (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_POINTER_DOWN)) {
            val i = ev.actionIndex
            if (!::touchControls.isInitialized || !touchControls.buttonInWindow(ev.getX(i), ev.getY(i))) com.pokedaisy.app.companion.ui.HudFade.tapped()
        }
        return super.dispatchTouchEvent(ev)
    }

    /** The window's key for a GBA button bit (a diagonal counts as its up / down). */
    private fun menuKeyFor(bits: Int): MenuKey? = when {
        bits and CoreKey.UP != 0 -> MenuKey.UP
        bits and CoreKey.DOWN != 0 -> MenuKey.DOWN
        bits and CoreKey.LEFT != 0 -> MenuKey.LEFT
        bits and CoreKey.RIGHT != 0 -> MenuKey.RIGHT
        bits and CoreKey.A != 0 -> MenuKey.A
        bits and CoreKey.B != 0 -> MenuKey.B
        bits and CoreKey.L != 0 -> MenuKey.L
        bits and CoreKey.R != 0 -> MenuKey.R
        bits and CoreKey.START != 0 -> MenuKey.START
        bits and CoreKey.SELECT != 0 -> MenuKey.SELECT
        bits and CoreKey.X != 0 -> MenuKey.X
        bits and CoreKey.Y != 0 -> MenuKey.Y
        else -> null
    }

    /** A joystick's D-pad / stick while the window is open: each direction that comes on is a press. */
    private fun menuMotion(event: MotionEvent): Boolean {
        var bits = GbaInput.motionBits(event) ?: return false
        // A screen that steers with the stick itself (HeartGold / SoulSilver's map) takes it; the hat stays the D-pad.
        if (sidePanel.menuStick(event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y))) {
            val hx = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
            bits = (if (hx < -0.5f) CoreKey.LEFT else 0) or (if (hx > 0.5f) CoreKey.RIGHT else 0) or
                (if (hy < -0.5f) CoreKey.UP else 0) or (if (hy > 0.5f) CoreKey.DOWN else 0)
        }
        val pressed = bits and menuHat.inv()
        menuHat = bits
        menuKeyFor(pressed)?.let { sidePanel.menuKey(it) }
        hatRepeat.update(bits, pressed) { bit -> if (sidePanel.windowOpen) menuKeyFor(bit)?.let { sidePanel.menuKey(it, repeat = true) } else hatRepeat.stop() }
        return true
    }

    // BACK: a tap is the companion's back (closes what's open there, else
    // nothing - no accidental exit mid-game); hold to return to the ROM library.
    // With one screen a tap also opens / closes the side panel (SidePanel.onBack).
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) { event.startTracking(); return true }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) { exitGame(); return true }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            // Not after a hold (that's canceled) - the long press already left.
            if (event.isTracking && !event.isCanceled) companionBackTap()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun companionBackTap() {
        // CUSTOMIZE over the game: BACK is its (a pop-up, then a step back, then leaving).
        if (customizeView != null) { customizeBackTap(); return }
        // EDIT LAYOUT over the game: BACK is its DONE.
        if (touchEditor.isOpen) { touchEditor.back.back(); return }
        // DS LAYOUT's touch screen opened by hand (and no companion window over it): BACK closes it first.
        if (dsWindowManual.value && !sidePanel.windowOpen) { dsWindowManual.value = false; return }
        // The companion was closed: BACK brings it back. Not while it opens over the game instead (closed while swapped):
        // then BACK is that companion's, as on one screen, and its OPEN COMPANION puts it back on its own screen.
        if (companionClosed && !companionOverGame.value) {
            reopenCompanion()
        } else if (dsBottom?.showingCompanion == true && !sidePanel.windowOpen) {
            // A DS game's companion on the bottom display (and none open over the game): BACK is its own, and with
            // nothing left to go back from it goes back to the touch screen.
            if (!hudBack.back() && !companionBack.back()) dsBottom?.show(false)
        } else if (bottomFocus.value) {
            // The buttons on the other screen's companion (X): BACK is its own, and with nothing left there they go back.
            if (!companionBack.back()) setBottomFocus(false)
        } else if (!hudBack.back() && !sidePanel.onBack() && !portraitPanel.onBack()) { companionBack.back(); mirrorBack.back() }
    }

    /** Feeds a key change to the hotkeys (only while they're on); true when the game mustn't see it
     *  ([Hotkeys.gameKey]: completing a chord, or SELECT / START of one held back until let go). */
    private fun hotkeyTakes(keyCode: Int, down: Boolean, repeat: Boolean = false): Boolean {
        if (!::hotkeys.isInitialized || !hotkeysOn) return false
        if (repeat) return hotkeys.consumes(keyCode)
        return hotkeys.gameKey(keyCode, down, input, ::handleHotkey)
    }

    /** Another game button: SELECT / START held back for a chord go to the game first, held. */
    private fun letHeldBackThrough() {
        if (::hotkeys.isInitialized) for (k in hotkeys.letThrough()) input.onKey(k, true)
    }

    // Many Android handhelds (Retroid's) report L2/R2 as analog axes, not BUTTON_L2/R2 keys: a trigger
    // crossing half way is that key, through the hotkeys (their switch and bindings, issue #54) and
    // then the game's controls. Hard-wired to FF / slow-mo holds, they used to ignore both.
    private var rtDown = false
    private var ltDown = false

    // A controller's stick / D-pad / triggers, before the views: with the companion in this
    // window (side panel, phone upright) a focused ComposeView would see them first.
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean = motionSteps.each(event, ::dispatchMotionStep)

    private val motionSteps = MotionSteps()

    private fun dispatchMotionStep(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK) && keyCapture.onTriggers(
                maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE)),
                maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS), event.getAxisValue(MotionEvent.AXIS_THROTTLE)),
            )
        ) return true
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK) && onGenericMotionEvent(event)) return true
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (::engine.isInitialized) {
            val rt = maxOf(
                event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
                event.getAxisValue(MotionEvent.AXIS_GAS),
                event.getAxisValue(MotionEvent.AXIS_THROTTLE),
            )
            val lt = maxOf(
                event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
                event.getAxisValue(MotionEvent.AXIS_BRAKE),
            )
            if (GbaInput.motionBits(event)?.let { it != 0 } == true) companionTriggers.gameUsed()
            if ((rt > 0.5f) != rtDown) { rtDown = rt > 0.5f; triggerKey(KeyEvent.KEYCODE_BUTTON_R2, rtDown) }
            if ((lt > 0.5f) != ltDown) { ltDown = lt > 0.5f; triggerKey(KeyEvent.KEYCODE_BUTTON_L2, ltDown) }
        }
        if (::sidePanel.isInitialized && sidePanel.windowOpen && menuMotion(event)) return true
        if ((bottomFocus.value || GbaInput.motionBits(event)?.let(::battleButtonsTake) == true) && bottomMotion(event)) return true
        if (quickMenu.open && quickMotion(event)) return true
        if (dsBattleMenu.mode != 0 && dsBattleMotion(event)) return true
        if (coopOverlayUp() && coopMotion(event)) return true
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            // The right stick: WIDE's look-around (WideCamera). Most pads report it as Z / RZ, some as RX / RY.
            fun axis(a: Int, b: Int) = event.getAxisValue(a).let { v -> if (kotlin.math.abs(v) > 0.05f) v else event.getAxisValue(b) }
            view.camera.stickX = axis(MotionEvent.AXIS_Z, MotionEvent.AXIS_RX)
            view.camera.stickY = axis(MotionEvent.AXIS_RZ, MotionEvent.AXIS_RY)
            if (view.wide && maxOf(kotlin.math.abs(view.camera.stickX), kotlin.math.abs(view.camera.stickY)) > 0.6f) {
                com.pokedaisy.app.companion.FeatureTips.used(TipId.ZOOM)
            }
        }
        // A 3DS game: the left stick is the circle pad, the hat the D-pad (N3dsSession), not the app's stick-as-D-pad.
        n3ds?.let { if (event.isFromSource(InputDevice.SOURCE_JOYSTICK)) { it.onMotion(event); return true } }
        if (quickStickHold) {
            if (GbaInput.motionBits(event)?.let { it != 0 } == true) return true
            quickStickHold = false
        }
        if (steerMotion(event)) return true
        if (GbaInput.motionBits(event)?.let { it != 0 } == true) letHeldBackThrough()
        if (input.onMotion(event)) return true
        return super.onGenericMotionEvent(event)
    }

    /** An analog trigger as its key. A pad that also sends the key itself is harmless: the hotkeys
     *  fire a chord once while it's held, and the game's button is just set twice. */
    private fun triggerKey(keyCode: Int, down: Boolean) {
        if (!down) companionTriggers.up(keyCode, CompanionTriggers.Source.AXIS)
        // The window over the game: a trigger only lets go of a hold (FF held on it as the window opened).
        if (::sidePanel.isInitialized && sidePanel.windowOpen) {
            if (!down) hotkeyTakes(keyCode, false)
            else if (input.buttonFor(keyCode) == null && companionTriggers.down(keyCode, CompanionTriggers.Source.AXIS)) triggerMenuKey(keyCode)?.let { sidePanel.menuKey(it) }
            return
        }
        // The buttons on the other screen's companion (TO COMPANION): a trigger steps its SETTINGS' tabs there too.
        if (bottomFocus.value && down && input.buttonFor(keyCode) == null) {
            if (companionTriggers.down(keyCode, CompanionTriggers.Source.AXIS)) triggerMenuKey(keyCode)?.let { bottomKeys.key(it, repeat = false) }
            return
        }
        if (down && companionTriggerTakes(keyCode, CompanionTriggers.Source.AXIS)) return
        if (!hotkeyTakes(keyCode, down)) input.onKey(keyCode, down)
    }

    private val gameBindings by lazy {
        com.pokedaisy.app.companion.GameBindings(controlsDir, Hotkeys.Action.entries) {
            input.setControls(GbaControls.load(controlsDir))
            reloadHotkeys()
        }
    }

    /** Replacing the parser cannot retain an action owned by its old chords. Touch extras keep their own holds. */
    private fun reloadHotkeys() {
        if (::engine.isInitialized) gameActions.cancelHardware()
        hotkeys = Hotkeys.load(controlsDir)
    }

    /** A companion rebind started / ended: its popup over the game, and nothing left held - the game's keys, a held
     * FF / slow-mo / rewind, a half-pressed chord, the right stick's look-around - since their releases go to it. */
    private fun onKeyCapture(on: Boolean) {
        if (::engine.isInitialized) gameActions.cancelTouch()
        keyCaptureShown = on
        input.releaseAll()
        rtDown = false; ltDown = false
        companionTriggers.clear()
        if (::view.isInitialized) { view.camera.stickX = 0f; view.camera.stickY = 0f }
        if (::engine.isInitialized) gameActions.clear()
        reloadHotkeys()
    }

    /** Turns the hotkeys on/off from the companion. Off lets go of any held one (FF / slow-mo
     * hold) and forgets the keys held so far, so a chord can't fire half-pressed once back on. */
    private fun setHotkeysOn(on: Boolean) {
        hotkeysOn = on
        reloadHotkeys()
    }

    private val gameActions get() = engine.playback.actions ?:
        engine.playback.bindActions(companionSettings, stateSlots,
            selectSlot = { index -> engine.cycleSlot(index - engine.currentSlot) },
            hold = ::holdGameAction, companion = ::toggleGameCompanion,
            rewindHold = engine.rewindHold,
            canRewind = {
                !romIsNds && !romIs3ds && engine.running && engine.canRewind &&
                    !quickMenu.open && !touchEditor.isOpen && keyCapture.request == null && !bottomFocus.value &&
                    !coopOverlayUp() && !(::sidePanel.isInitialized && sidePanel.windowOpen)
            },
            rewindDenied = ::showRewindDenied)

    private fun holdGameAction(action: Hotkeys.Action, down: Boolean) {
        if (romIs3ds) { n3dsHotkey(Hotkeys.Event(action, down)); return }
        when (action) {
            Hotkeys.Action.FF_HOLD -> if (!coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.FF_HOLD, down)) engine.setFastForwardHeld(down)
            Hotkeys.Action.SLOWMO_HOLD -> if (!coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SLOWMO_HOLD, down)) engine.setSlowmoHeld(down)
            Hotkeys.Action.REWIND_HOLD -> if (down) showHud(com.pokedaisy.app.companion.i18n.tr("Rewinding"))
            else -> Unit
        }
    }

    private fun cancelRewindForOverlay() {
        engine.rewindHold.revoke()
        engine.rewindHold.update(com.pokedaisy.app.game.RewindHold.Source.TOUCH, false)
    }

    private fun showRewindDenied() {
        if (romIs3ds) return
        val message = when {
            romIsNds -> com.pokedaisy.app.companion.i18n.tr("Rewind doesn't work in DS games")
            coopRefuses() -> return
            CoopGuards.statesBlockedBy(CoopGuards.StateBlock.LOCK) -> com.pokedaisy.app.companion.i18n.tr("Not while you play together only")
            !Prefs(this).rewind -> com.pokedaisy.app.companion.i18n.tr("Rewind is off - turn it on in SETTINGS")
            else -> return
        }
        showHud(message)
    }

    private fun toggleGameCompanion() {
        // One screen: COMPANION BUTTON can hide the edge tab, so this is the way in. Closed on a device with a
        // second screen (CLOSE COMPANION), it comes back to its own.
        if (companionClosed) reopenCompanion()
        else if (dsCompanionKeyed()) {
            // A DS game's second screen: the game's touch screen or the companion, the buttons going with it.
            val on = dsBottom?.showingCompanion != true || !bottomFocus.value
            dsBottom?.show(on)
            setBottomFocus(on)
        }
        else if (::sidePanel.isInitialized && sidePanel.enabled) sidePanel.togglePanel()
        else if (::portraitPanel.isInitialized && portraitPanel.enabled && !romIsNds) {
            portraitPanel.toggleHidden()
            if (portraitPanel.hidden) setBottomFocus(false)
        }
    }

    /** The controller's MODE (HOME / guide) is down, and a hotkey chord it's part of fired meanwhile ([modeBackTap]). */
    private var modeHeld = false
    private var modeSpent = false

    /** Before each key: a chord with MODE in it that the last keys completed spends MODE's BACK (a player's report,
     * 2026-11-30: MODE + X as a hotkey, X let go first, and MODE's release still opened the companion). */
    private fun noteModeKey(event: KeyEvent) {
        if (modeHeld && ::hotkeys.isInitialized && hotkeys.isInActiveChord(KeyEvent.KEYCODE_BUTTON_MODE)) modeSpent = true
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_MODE && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            modeHeld = true
            modeSpent = false
        }
    }

    /** MODE let go unbound: a BACK tap ([companionBackTap]) - unless a hotkey with MODE in it fired while it was held. */
    private fun modeBackTap() {
        val tap = !modeSpent
        modeHeld = false
        modeSpent = false
        if (tap) companionBackTap()
    }

    private fun handleHotkey(e: Hotkeys.Event) {
        Trail.note { "hotkey ${e.action}${if (e.pressed) "" else " let go"}" }
        if (!::engine.isInitialized) return
        if (romIs3ds && e.action != Hotkeys.Action.FF_HOLD && e.action != Hotkeys.Action.FF_TOGGLE && n3dsHotkey(e)) return
        if (gameActions.hotkey(e)) {
            if (e.action == Hotkeys.Action.MUTE && e.pressed)
                showHud(com.pokedaisy.app.companion.i18n.tr(if (GameVolume.muted) "Game muted" else "Game sound on"))
            return
        }
        when (e.action) {
            Hotkeys.Action.ZOOM -> if (e.pressed && !battleZoomStep()) zoomStep()
            Hotkeys.Action.SOFT_RESET -> if (e.pressed && !coopRefuses()) {
                // SHINY HUNT: not over a shiny, as RESTART GAME and LOAD STATE (the hotkey and the QUICK MENU's tile both come
                // here; a soft reset went through over a shiny: Discord, 1.7.1-beta.4, HeartGold and Platinum on a Thor).
                if (engine.playback.resetHeldForShiny()) {
                    showHud(com.pokedaisy.app.companion.i18n.tr("A shiny is out: SOFT RESET waits a moment"))
                    return
                }
                engine.softReset()
                showHud(com.pokedaisy.app.companion.i18n.tr("Soft reset"))
            }
            Hotkeys.Action.CLOSE_APP -> if (e.pressed) closeApp()
            Hotkeys.Action.QUICK_MENU -> triggerQuickMenu(e.pressed)
            Hotkeys.Action.FREE_FLIGHT -> if (e.pressed) toggleFlight()
            Hotkeys.Action.TOUCH_SCREEN -> if (e.pressed) { com.pokedaisy.app.companion.FeatureTips.used(TipId.DS_TRIGGERS); toggleDsTouch() }
            Hotkeys.Action.DS_LAYOUT -> if (e.pressed) { com.pokedaisy.app.companion.FeatureTips.used(TipId.DS_TRIGGERS); nextDsLayout() }
            Hotkeys.Action.EXPAND -> if (e.pressed) toggleExpand()
            Hotkeys.Action.READ_ALOUD -> if (e.pressed && e.action.shown) toggleReadAloud()
            Hotkeys.Action.SAY_AGAIN -> if (e.pressed && e.action.shown) sayAgain()
            Hotkeys.Action.THROW_BALL -> if (e.pressed) throwBallKey()
            else -> Unit
        }
    }

    /** The EXPAND hotkey: ASPECT between EXPAND and ORIGINAL (STRETCH goes to EXPAND), said on the game. */
    private fun toggleExpand() {
        val s = companionSettings
        if (!s.wideSupported) { showHud(com.pokedaisy.app.companion.i18n.tr("No EXPAND for this game yet")); return }
        val next = if (s.gameAspect == com.pokedaisy.app.companion.GameAspect.WIDE) com.pokedaisy.app.companion.GameAspect.ORIGINAL
            else com.pokedaisy.app.companion.GameAspect.WIDE
        s.setGameAspect(next)
        showHud(com.pokedaisy.app.companion.i18n.tr(next.label))
    }

    /** The THROW BALL hotkey: LAST BALL's throw, or why not (a 3DS game's bag has no such throw). */
    private fun throwBallKey() {
        val ball = if (romIs3ds) null else engine.playback.lastBall
        val no = if (ball == null) com.pokedaisy.app.companion.GameLastBall.Refusal.UNMAPPED else ball.press(battleInput.busy)
        if (no != null) showHud(com.pokedaisy.app.companion.i18n.tr(no.says))
    }

    /** SOUND > GAME VOLUME / MUTE GAME, and the MUTE hotkey: kept, and heard at once (GameVolume). */
    private fun setGameVolume(percent: Int, muted: Boolean) {
        val prefs = Prefs(this)
        prefs.gameVolume = percent
        prefs.gameMuted = muted
        GameVolume.set(percent, muted)
    }

    /**
     * The ZOOM hotkey in a battle BATTLE ZOOM works in (a 3DS battle; a Gen 5 DS battle on melonDS or DSperate): BATTLE ZOOM's next
     * step (OFF, 1.25x, 1.5x, round again), kept as that setting, so the field's ZOOM keeps its own step. False when
     * this isn't such a battle: the hotkey is the field's ZOOM then.
     */
    private fun battleZoomStep(): Boolean {
        val inBattle = when {
            romIs3ds -> n3ds?.scene == com.pokedaisy.app.n3ds.Gen6Reader.Scene.BATTLE
            romIsNds -> companionSettings.battleZoomWhy == null &&
                (::engine.isInitialized && engine.fieldState and MgbaCore.FIELD_BATTLE != 0 || telemetry.snapshot.value.inBattle)
            else -> false
        }
        if (!inBattle) return false
        val steps = com.pokedaisy.app.companion.BattleZoom.STEPS
        val next = steps[(steps.indexOf(Prefs(this).battleZoom).coerceAtLeast(0) + 1) % steps.size]
        companionSettings.setBattleZoom(next)
        showHud(tr("BATTLE ZOOM") + ": " + tr(com.pokedaisy.app.companion.BattleZoom.label(next)))
        return true
    }

    /** ZOOM (its hotkey, or a tip's SHOW ME): EXPAND's next zoom step. */
    private fun zoomStep() = runCatching {
        if (!view.wide) showHud(com.pokedaisy.app.companion.i18n.tr("Zoom needs ASPECT > EXPAND"))
        else zoomTo()
    }

    /** EXPAND's zoom step [step] (the hotkey's next one, or SETTINGS > ZOOM's pick), kept for this game. */
    private fun zoomTo(step: Int? = null) {
        if (!view.wide) return
        val factor = view.camera.changeExpandedZoom(Prefs(this), romKey, step)
        showHud(tr("Zoom {0}", com.pokedaisy.app.companion.zoomLabel(factor)))
    }

    /** The QUICK MENU's key went down ([pressed]) or up: it opens or closes. */
    private fun triggerQuickMenu(pressed: Boolean) {
        // A blocked game has no quick menu (its actions are the game's features).
        if (romBlocked != null && !quickMenu.open) return
        val wasOpen = quickMenu.open
        quickMenu.trigger(pressed)
        // Opened: the buttons are the menu's now, so a held direction stops walking.
        if (!wasOpen && quickMenu.open) {
            if (::engine.isInitialized) cancelRewindForOverlay()
            com.pokedaisy.app.companion.FeatureTips.used(TipId.QUICK_MENU)
            input.releaseAll()
            quickHat = 0
            quickStickHold = false
            hudCloseTick.intValue++
            quickMenu.labels = Prefs(this).quickMenuLabels
            quickMenu.ring = Prefs(this).quickMenuStyle == com.pokedaisy.app.companion.QuickMenuStyle.RING
        }
    }

    // --- feature tips ------------------------------------------------------------

    private fun tipFrame(): GameTipFrame {
        // Screen off or activity in the background: time and events stop counting.
        val e = hudEngine.value?.takeIf { it.running && !it.sleeping && tipsResumed }
        // A 3DS game runs on its own core: its field is the session's scene (the camera free, nothing holding the player).
        val n3 = n3ds?.takeIf { romIs3ds && it.started && tipsResumed }
        val onCompanion = presentation != null || mainCompanion != null
        tipsOnCompanion.value = onCompanion
        val windowOpen = ::sidePanel.isInitialized && sidePanel.windowOpen
        val dismissForOverlay = quickMenu.open || windowOpen
        return GameTipFrame(
            snapshot = telemetry.snapshot.value,
            settledOnField = if (n3 != null) n3dsOnField.value && n3.zoomable && !n3.fieldHeld && !hudUpright.value
                else e != null && playing && e.onField.value && !hudUpright.value,
            blocked = dismissForOverlay || hudPanelOpen.value || expandOfferUp.value || e?.holdFrame == true ||
                n3 != null && n3dsFloating.value,
            dismissForOverlay = dismissForOverlay,
            cardOnCompanion = onCompanion,
            moments = (e ?: if (n3 != null && ::engine.isInitialized) engine else null)?.playback?.tipMoments,
            mapOpen = e?.regionMapOpen == true,
            dsTriggers = (e != null || n3 != null) && dsStageOn,
        )
    }

    private val gameTips by lazy {
        GameTipSession(
            settings = companionSettings,
            snapshot = { telemetry.snapshot.value },
            items = { itemUse },
            fly = { flyAction },
            openQuickMenu = { triggerQuickMenu(true) },
            quickAction = ::runQuickAction,
            notice = { showHud(it) },
            frame = ::tipFrame,
            running = { ::engine.isInitialized && engine.running || romIs3ds && n3ds?.started == true },
            // A 3DS game's EXPAND is its session's; its ZOOM pulls the game's own camera back.
            expanded = { if (romIs3ds) n3ds?.expand == true else view.wide },
            // ExpandIntro offered it already. This is the later reminder.
            expandOfferSeen = { Prefs(this).expandGameOfferSeen },
            shortcut = ::tipKey,
            quickMenuHasActions = { quickShown.value.any(quickActions::offered) },
            hudAvailable = { hudOn.value && !hudUpright.value },
            showLookAroundKey = true,
            dsTriggers = { dsStageOn },
            dsTouchFloats = { if (romIs3ds) n3dsFloats else dsFloats.value },
            cycleZoom = { if (romIs3ds) n3dsZoomNext() else zoomStep() },
            openSummary = {
                hudOpenPanel.value = com.pokedaisy.app.companion.ui.FieldHudPanel.SUMMARY to 0
                hudOpenTick.intValue++
            },
            toggleDsTouch = { toggleDsTouch() },
            nextDsLayout = { nextDsLayout() },
        )
    }

    /** [action]'s key as a tip names it ("R3", "SELECT + R1"): a controller's binding, none without a controller. */
    private fun tipKey(action: Hotkeys.Action): String? {
        if (!Controllers.anyConnected() && !physicalPadUsed) return null
        if (!::hotkeys.isInitialized) return null
        return controllerTipShortcut(hotkeys.rawBindings[action].orEmpty()) { name ->
            when (name) {
                "BUTTON_THUMBL" -> "L3"
                "BUTTON_THUMBR" -> "R3"
                else -> com.pokedaisy.app.companion.KeyCapture.label(name)
            }
        }
    }

    private fun tipKeys(tip: TipId) = gameTips.keys(tip)

    private fun tryTip(tip: TipId) = gameTips.tryIt(tip)

    // --- helpers -----------------------------------------------------------------

    /** REWIND's buffer: 600 states, one every 2 frames - the last ~20 s of play. */
    private fun rewindEntries(on: Boolean) = com.pokedaisy.app.companion.data.RewindPolicy.capacity(on, !romIsNds)

    /** How long a message that used to be a long system toast stays up (Android's LENGTH_LONG, 3.5 s). */
    private val LONG_MESSAGE_MS = 3500L

    private fun showHud(text: String, millis: Long = 1800, tone: com.pokedaisy.app.companion.ui.MessageTone = com.pokedaisy.app.companion.ui.MessageTone.PLAIN) {
        Trail.note { "message: $text" }
        hudTone.value = tone
        hudMessage.value = text
        hudHandler.removeCallbacks(hideHud)
        hudHandler.postDelayed(hideHud, millis)
    }

    private fun resolveRom(intent: Intent?): File? {
        // 1. Explicit choice from LibraryActivity.
        intent?.getStringExtra(LibraryActivity.EXTRA_ROM)?.let { p ->
            File(p).takeIf { it.isFile }?.let { return it }
        }
        // 2. VIEW intent (open a .gba with the app).
        intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data?.let { uri ->
            copyIncoming(uri)?.let { return it }
        }
        // 3. Last played.
        Prefs(this).lastRomPath?.let { p -> File(p).takeIf { it.isFile }?.let { return it } }
        // 4. First ROM in the folder.
        val romsDir = File(AppStorage.root(this), "roms").apply { mkdirs() }
        return romsDir.listFiles { f ->
            f.isFile && f.name.substringAfterLast('.', "").lowercase() in GBA_EXT
        }?.sortedBy { it.name.lowercase() }?.firstOrNull()
    }

    /**
     * scripts/capture_fixture.sh's counterpart: dumps the ENTIRE EWRAM+IWRAM
     * address space (not just whatever fields the current decoder happens to
     * read) to [pendingFixtureDump], once. Full-region rather than a
     * per-field capture so app/src/test's FakeMemoryReader can serve ANY
     * address a decoder asks for - including pointer chases (gSaveBlock1Ptr
     * -> bagPocket_X, gBagPockets[p].itemSlots, ...) that land at a
     * per-boot-randomized offset (SetSaveBlocksPointers' ASLR-style offset -
     * see the FireRed rev0/rev1 gSaveBlock2Ptr bug write-up in this project's
     * memory) a fixed small capture could easily miss. Runs on the emu
     * thread (called from onSample) so the bus reads are safe.
     */
    private fun dumpFixtureIfPending() {
        val dir = pendingFixtureDump ?: return
        try {
            val ewram = MgbaCore.pkReadBytes(EWRAM_BASE, EWRAM_SIZE)
            val iwram = MgbaCore.pkReadBytes(IWRAM_BASE, IWRAM_SIZE)
            if (ewram == null || iwram == null) {
                Log.e("pokedaisy", "fixture dump: pkReadBytes returned null")
                pendingFixtureDump = null
                return
            }
            pendingFixtureDump = null // one-shot
            File(dir, "ewram.bin").writeBytes(ewram)
            File(dir, "iwram.bin").writeBytes(iwram)
            Log.i("pokedaisy", "fixture dump: wrote ${ewram.size}B EWRAM + ${iwram.size}B IWRAM to $dir")
        } catch (t: Throwable) {
            Log.e("pokedaisy", "fixture dump failed", t)
            pendingFixtureDump = null
        }
    }

    /** [uri]'s ROM copied into the cache (unpacked, if it's a .zip / .7z). */
    private fun copyIncoming(uri: Uri): File? = try {
        val out = File(cacheDir, "incoming.gba")
        contentResolver.openInputStream(uri)?.use { input ->
            out.outputStream().use { input.copyTo(it) }
        }
        RomArchive.sniff(out)?.let { format ->
            val packed = File(cacheDir, "incoming.archive")
            out.renameTo(packed)
            RomArchive.extract(packed, out, format).also { packed.delete() } ?: out.delete()
        }
        out.takeIf { it.length() > 0 }
    } catch (t: Throwable) {
        Log.e("pokedaisy", "copyIncoming failed", t)
        null
    }

    /** DS CORE for the DS game that's loaded ([dsperate]), and what follows from it: EXPAND for a cart the field
     * read knows, on every core. The engine starts the game on it ([startGame], [restartGame]). */
    private fun pickDsCore() {
        dsCoreId = if (romIsNds) Prefs(this).dsCore.runs() else DsCore.CORE_MELONDS
        dsperate = dsCoreId != DsCore.CORE_MELONDS
        syncDsHmFree()   // NO HMS NEEDED on a DS cart, handed to the core just picked
        if (!romIsNds) return
        wideGame = if (WideScreen.ndsKnows(romCode, romRev) || romOrigin) WideScreen.NDS else WideScreen.OFF
        if (::view.isInitialized) view.gpuFrames = romIsNds && dsCoreId == DsCore.CORE_MELONDS
        if (::engine.isInitialized) engine.ndsCore = dsCoreId
    }

    /** GBA SLOT: the GBA game picked for DS game [r] in the library, into the engine for its next start. */
    private fun syncGbaSlot(r: File) {
        engine.gbaSlot = if (romIsNds) GbaSlotGame.of(this, Prefs(this), r) else null
    }

    /** EXP SHARE and LEVEL CAP on the DS: the Gen 4 and Gen 5 carts with a table, on every DS core (ExpShare.dsFind, LevelCap.dsFind;
     * none = N/A), into this game's options; again when DS CORE changes. */
    private fun syncDsExpShare() {
        val options = currentGameOptions() ?: return
        if (!romIsNds || romBlocked != null) return
        // Hacks that keep retail's header: only where the file proves the battle's EXP code is the retail cart's
        // (DsRetailCode: Renegade Platinum, Sacred Gold / Storm Silver and the Redux pair; not Heartfelt Gold's hg-engine).
        val hack = romData?.let { com.pokedaisy.app.companion.data.DsWildRates.expShareUnproven(it.toOkioPath(), romCode, romRev) } ?: true
        // Boundless Black 2 (its own code): the builds Black 2's helpers were tried on (BoundlessBlack2.gen5QolProven).
        val boundless = if (romCode == com.pokedaisy.app.companion.data.BoundlessBlack2.CODE) {
            romData?.let { com.pokedaisy.app.companion.data.BoundlessBlack2.buildOf(it.toOkioPath()) }
        } else null
        val found = com.pokedaisy.app.companion.data.ExpShare.dsFind(romCode, romRev, hack, boundless)
        options.setExpFound(found)
        Log.i("pokedaisy", "exp share: ${if (found != null) "found (DS)" else "not found"}")
        val cap = com.pokedaisy.app.companion.data.LevelCap.dsFind(romCode, romRev, hack)
        options.setLevelCapFound(cap)
        Log.i("pokedaisy", "level cap: ${if (cap != null) "found (DS)" else "not found"}")
        // ALWAYS CATCH: the Gen 4 and Gen 5 carts' battle catch routine, patched natively (AlwaysCatch.dsFind); hacks on a retail
        // header only once their code is proven the retail cart's.
        val hackHeader = romData?.let { com.pokedaisy.app.companion.data.DsWildRates.isBattleHack(it.toOkioPath(), romCode) } ?: true
        val catchAll = com.pokedaisy.app.companion.data.AlwaysCatch.dsFind(romCode, romRev, hackHeader, boundless)
        options.setDsCatchFound(catchAll)
        // LOW HP BEEP OFF: the Gen 4 / 5 carts' battle red-gauge check, patched natively (QuietPatches.dsBeepFind).
        val quiet = com.pokedaisy.app.companion.data.QuietPatches.dsBeepFind(romCode, romRev, hackHeader, boundless)
        options.setDsQuietFound(quiet)
        // EASY FISHING: the Gen 4 / 5 carts' bite roll in the field's code, patched natively (EasyFishing.dsFind).
        val fish = com.pokedaisy.app.companion.data.EasyFishing.dsFind(romCode, romRev, hackHeader)
        options.setDsFishFound(fish)
        // FIELD POISON OFF: the Gen 4 carts' field poison step, patched natively (QuietPatches.dsPoisonFind).
        val noPoison = com.pokedaisy.app.companion.data.QuietPatches.dsPoisonFind(romCode, romRev, hackHeader)
        options.setDsPoisonFound(noPoison)
        // INSTANT TEXT: the Gen 5 carts' text printer, found in the ARM9 by its code (DsInstantText.findGen5).
        dsGen5Text = com.pokedaisy.app.companion.data.DsInstantText.gen5Offered(romCode, romRev, hackHeader, boundless)
        Log.i("pokedaisy", "always catch: ${if (catchAll) "found (DS)" else "not found"}")
        dsGen4Hatch = if (hackHeader) null else com.pokedaisy.app.companion.data.GEN4_QUICK_HATCH_CARTS[romCode to romRev]
        dsQuickHatch = com.pokedaisy.app.companion.data.gen5QuickHatchOffered(romCode, romRev, hackHeader, boundless) || dsGen4Hatch != null
        // CHEATS' BUILT IN: the Gen 5 carts' battle and money in RAM (BuiltInCheats.stepGen5); the engine's set again.
        val builtIn = com.pokedaisy.app.companion.data.BuiltInCheats.supportedDs(romCode, romRev, hackHeader, boundless).isNotEmpty()
        if (builtIn != dsBuiltInCheats) { dsBuiltInCheats = builtIn; syncCheats() }
        // WILD PIN: the Gen 4 / Gen 5 carts' encounter slots in RAM, held by the field read every DS core runs (WildPin.dsOffered).
        com.pokedaisy.app.companion.WildPins.dsOffered = com.pokedaisy.app.companion.data.WildPin.dsOffered(romCode, romRev, hack = hackHeader)
        applyGameOptions(options)
    }

    /** RESTART GAME (SETTINGS, and its hotkey): the game booted again from its save, the resume state dropped. */
    private fun restartGame() {
        if (coopRefuses()) return
        // SHINY HUNT: not while a shiny is on screen (a slip would lose it).
        if (::engine.isInitialized && engine.playback.resetHeldForShiny()) {
            showHud(com.pokedaisy.app.companion.i18n.tr("A shiny is out: RESTART waits a moment"))
            return
        }
        val r = rom ?: return
        if (romIs3ds) {
            // From the save, as RESTART GAME means: RESUME GAMES' state goes.
            states?.resumeFile?.let { com.pokedaisy.app.n3ds.N3dsResume.drop(it) }
            endN3ds(); load3ds(r); startGame(); return
        }
        if (!::engine.isInitialized || !recoverSaveTrade(r)) return
        // Unbind the GL view from the current framebuffer FIRST and wait for
        // it to take — engine.stop() frees the native buffer the GL thread
        // (continuous render mode, its own clock) may still be reading; skip
        // this and it's a use-after-free race that crashes the process. See
        // EmulatorView.unbindCoreBlocking().
        view.unbindCoreBlocking()
        if (coopEndpoint != null) coopShutdown.terminate()
        engine.stop()
        states?.let { com.pokedaisy.app.companion.data.StateResume.startFresh(it.files) }
        val save = SavesLocation.saveFor(this, Prefs(this), r)
        syncCheats(reread = true)
        waitForPlay()
        // DS CORE changed while the game ran: the restart is on the new one.
        if (romIsNds) {
            val was = dsCoreId
            pickDsCore()
            syncDsExpShare()
            if (was != dsCoreId) syncGameScreen()
        }
        applyGameClock()   // from now again, and for the core picked above (BananaDS keeps the device's time)
        prepareCoopStart(r, save)
        syncGbaSlot(r)
        engine.start(romData ?: r, save, null)
        showHud(com.pokedaisy.app.companion.i18n.tr("Game restarted"))
    }

    /**
     * Leaves the game. Opened by a frontend, the whole task goes, so the
     * frontend comes back rather than a library left underneath from earlier.
     */
    private fun exitGame() {
        if (fromFrontend) finishAndRemoveTask() else finish()
    }

    /**
     * CLOSE APP (a hotkey): the game left the normal way - onPause writes the resume state once a save the game is
     * writing has finished, and the core lets go of the save file - then every task of the app goes, the library
     * under the game included, so nothing is left in recents to be swiped away mid-way.
     */
    private fun closeApp() {
        val am = getSystemService(ActivityManager::class.java)
        runCatching { am.appTasks.forEach { it.finishAndRemoveTask() } }
            .onFailure { finishAndRemoveTask() }
    }

    private fun toastNoRom() {
        // Asked for a game by its file (a launcher's): that's the one it can't open. "Put a .gba in ..." answered a 3DS game.
        val asked = intent?.getStringExtra(LibraryActivity.EXTRA_ROM)
        val text = if (asked != null) tr("Can't read the game {0}", asked)
            else tr("No ROM found. Put a .gba (or .zip / .7z) in {0}", "Android/data/$packageName/files/roms/")
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    /** See the debug-mirror comment at the `addView` call site. The
     * ViewTreeLifecycleOwner this needs is set on the root content view in
     * onCreate, not here - Compose's window recomposer looks it up starting
     * from the window's root, and one set on the root is inherited by every
     * descendant (including this ComposeView) via the normal parent walk. */
    private fun buildDebugCompanionMirror(): ComposeView {
        return ComposeView(this).apply {
            setContent {
                val snap by telemetry.snapshot.collectAsState()
                CompanionScreen(snap, stateSlots, companionSettings, battleInput, back = mirrorBack, clickSound = playClick, achievements = RetroAchievements, statusBar = companionStatusBar, itemUse = itemUse, fly = flyAction, askForSupport = askForSupport, gamePick = gamePick, shareBestEffort = shareBestEffort, quickActions = quickActions)
            }
        }
    }

    private fun debugMirrorLayoutParams() = FrameLayout.LayoutParams(dp(DEBUG_MIRROR_WIDTH_DP), -1).apply {
        gravity = Gravity.END
    }

    /** `adb shell touch <files-dir>/debug_mirror` (any content, or none) turns
     * this on for the next launch; `adb shell rm <files-dir>/debug_mirror`
     * turns it back off. Always false in a release build regardless. */
    private fun isDebugMirrorEnabled(): Boolean =
        BuildConfig.DEBUG && File(AppStorage.root(this), "debug_mirror").isFile

    private fun goImmersive() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
    }

    companion object {
        /** [companionSnapshots]: the frame clock alone moves the companion once in this many frames (a second). */
        private const val CLOCK_STEP_FRAMES = 60L
        /** The GBA D-pad's key bits. */
        private const val DPAD_KEYS = CoreKey.UP or CoreKey.DOWN or CoreKey.LEFT or CoreKey.RIGHT
        /** [EmulatorEngine.battleMenuHidden] with the action menu (FIGHT / BAG / POKéMON / RUN) off the screen. */
        private const val BATTLE_MENU_ACTIONS = 160
        /** [EmulatorView.lastDrawNanos] this long ago while frames run: the GL thread stopped drawing on its surface. */
        private const val SURFACE_STALL_NANOS = 2_000_000_000L

        /** Retail English Emerald (BPEE): the only game co-op presence runs on. */
        /** BIKE / ROD's SELECT presses before giving up, and the frames each waits to see it take (~3 s in all at 1x). */
        /** How long a tap beside the floating touch screen holds B for the game (a few frames at 1x). */
        private const val DS_B_PRESS_MS = 80L
        /** How often [DsShots] takes the game's picture. */
        private const val DS_SHOT_MS = 1000L
        /** ONE SCREEN: a 3DS game's floating touch screen, as a share of the screen's height. */
        /** 3DS ZOOM's camera distances, times the game's own ([n3dsZoomNext]). */
        private val N3DS_CAMERA_PULLS = floatArrayOf(1f, 1.35f, 1.75f)
        private const val N3DS_FLOAT_HEIGHT = 0.82f
        /** ... and at most this share of its width. */
        private const val N3DS_FLOAT_WIDTH = 0.94f
        /** FF in a 3DS game: Azahar's frame limit, percent. */
        /** A 3DS game's fastest fast-forward (FF SPEED's uncapped): Azahar's frame limit as a percent. */
        private const val N3DS_FF_UNCAPPED = 1000
        /** A 3DS game turned: its surfaces checked this long after ([checkN3dsSurfaces]), once it has drawn this many frames. */
        private const val N3DS_TURN_DELAY_MS = 700L
        private const val N3DS_TURN_MIN_FRAMES = 120L
        /** The overworld's picture over the black between a menu and the field fades out over this once the game is back. */
        const val DS_COVER_FADE_MS = 150

        /** How long a floating window kept up through a blank touch screen waits for it ([DsTouchWindow]'s loading),
         * unless both screens are black: past it, the window goes until the touch screen shows something. */
        private const val DS_BLANK_WAIT_MS = 1000L

        /** Tries (a frame apart) at the game's picture as a floating window opens, while another copy is on its way. */
        private const val DS_FREEZE_TRIES = 10
        /** Set by [LaunchActivity]: leaving the game returns to the frontend. */
        const val EXTRA_FROM_FRONTEND = "fromFrontend"
        private val GBA_EXT = RomArchive.ROM_EXTENSIONS + RomArchive.EXTENSIONS
        private const val DEBUG_MIRROR_WIDTH_DP = 420
        /** The game's picture in its own pixel rows (X's strip is sized in them): a GBA's, a Game Boy's. */
        private const val GBA_ROWS = 160
        private const val GB_ROWS = 144
        /** How long after asking to move to the other screen a pause is that move's (Android delivers it at once). */
        private const val MOVE_PAUSE_MS = 2_000L
        private const val REFOCUS_DELAY_MS = 600L
        /** Places the player has stood on before a game whose field isn't known counts as being played: the title and
         *  CONTINUE already change it two or three times (Too Many Types 2 fills it in on the title), so a couple of
         *  steps more. */
        private const val PLAY_POSITIONS = 5
        /** LEVEL CAP: how often a sample may work the cap out again (a badge moves it). */

        private const val EXTRA_DUMP_FIXTURE = "dumpFixture"
        private const val EXTRA_DUMP_FIXTURE_FORCE = "dumpFixtureForce"
        private const val EWRAM_BASE = 0x02000000L
        private const val EWRAM_SIZE = 0x40000
        private const val IWRAM_BASE = 0x03000000L
        private const val IWRAM_SIZE = 0x8000
    }
}
