package com.pokedaisy.app

import com.pokedaisy.app.diag.Trail
import com.pokedaisy.app.companion.DsCore
import com.pokedaisy.app.companion.data.AutoRunPolicy
import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.data.SnapshotCache
import com.pokedaisy.app.companion.data.delete
import com.pokedaisy.app.companion.data.hasData
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.game.GameSession
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.pokedaisy.app.achievements.RetroAchievements
import com.pokedaisy.app.companion.FfMode
import com.pokedaisy.app.companion.FfMusicMode
import com.pokedaisy.app.companion.PlaybackPolicy
import com.pokedaisy.app.companion.PlaybackPolicy.Scene
import com.pokedaisy.app.companion.coop.speed.SpeedStepChoice
import com.pokedaisy.app.companion.smartSlows
import com.pokedaisy.app.companion.data.FfMenuWatch
import com.pokedaisy.app.companion.data.FfMusicKey
import com.pokedaisy.app.companion.data.InProcessReader
import com.pokedaisy.app.companion.data.RegionMapWatch
import com.pokedaisy.app.companion.data.ShopWatch
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import com.pokedaisy.app.game.FramePacer
import okio.Path.Companion.toOkioPath

/**
 * Owns the single emulator thread: run a frame, push its audio, service any
 * pending savestate request, repeat.
 *
 * At 1x the frames follow the refresh of the screen the game is on, like
 * RetroArch's vsync: one game frame per refresh (60 Hz), or per two (120 Hz),
 * ticked by the game's GL thread ([onVsync]). The game then runs at the display's
 * rate (60 Hz is 0.46% faster than the GBA's 59.73) and every refresh shows a new
 * frame - paced by the audio device or a timer instead, the two clocks drifted
 * apart and a frame was shown twice or skipped every few seconds, and the audio
 * buffer handed frames out in bursts. Its audio is resampled to match (MgbaCore.pkSetAudioRate),
 * nudged by how full the device's buffer is (dynamic rate control), so it never
 * blocks the loop. The buffer also keeps the pacing honest (GitHub #80): a refresh
 * the loop missed costs a frame of audio, so running low runs the next frame at once
 * ([vsyncPace]) and running high waits for a fresh refresh - never silence written in
 * (that was the stutter). Underruns that keep coming send the run back to the timer
 * ([AudioTroubleWatch]). With no usable vsync (the view not drawing, an odd refresh
 * rate) or at any other speed, it falls back to a timer and blocking audio writes.
 *
 * Savestate/loadstate/suspend are always performed on this thread, between
 * frames, so the core is never touched mid-frame.
 */
class EmulatorEngine(
    private val input: GbaInput,
    private val states: SaveStates,
    private val ffMusicCache: FfMusicCache,
    private val battle: com.pokedaisy.app.companion.GameBattleInput,
    private val preferences: Prefs,
    private val telemetry: com.pokedaisy.app.companion.TelemetryStore,
    private val musicSource: SteadyMusicSource? = null,
) {
    private var thread: Thread? = null
    @Volatile var running = false
        private set
    @Volatile private var loadError: String? = null
    @Volatile private var startNotice: String? = null

    @Volatile private var pendingSave = -1
    @Volatile private var pendingLoad = -1
    @Volatile private var pendingUndoSave = false
    @Volatile private var pendingUndoLoad = false
    @Volatile private var pendingSuspend: File? = null

    @Volatile private var ffHeld = false
    @Volatile private var ffToggled = false
    /** A new D-pad direction while FF HOLD is held, off the free field: the next frames run at GAME SPEED (up to
     *  [STEP_FRAMES], or until the direction is let go), so a tap moves a menu's cursor once instead of skipping
     *  several; held on, FF picks up again. Walking keeps FF ([onField]). Only once this run has read the field
     *  ([fieldSeen]): a game the field read doesn't know (an unsupported ROM, a Game Boy game the field read doesn't cover) is never "on the
     *  field", and every turn dropped FF HOLD to 1x there (a 1.7.0 report). Emu thread. */
    private var stepFrames = 0
    private var fieldSeen = false
    private var lastDpad = 0
    @Volatile private var slowmoHeld = false
    val rewindHold = com.pokedaisy.app.game.RewindHold()
    /** The speed step (index into SPEED_STEPS) running now and the player's own, which is the one saved per ROM. */
    private val speedStep = SpeedStepChoice()
    private val speedIdx: Int get() = speedStep.running

    /** The speed both linked games run at (the game run's [com.pokedaisy.app.companion.coop.speed.CoopSpeedHook], stepped every
     *  loop turn); null = the player's own rules. */
    val sharedSpeed: Float? get() = playback.coopSpeed.shared
    /** [endSharedSpeed] is telling [onFastForwardToggledChanged]: its "off" is the link's, not the player's, so not saved. */
    @Volatile private var endingSharedSpeed = false

    /** [onFastForwardToggledChanged]'s value is the player's own choice, to save (not while a shared speed rules FF). */
    val fastForwardChoiceIsPlayers: Boolean get() = sharedSpeed == null && !endingSharedSpeed

    /** Cap for hold/toggle fast-forward. 0 = unlimited. (Phase 4: make configurable.) */
    var ffMaxSpeed
        get() = playback.ffMaxSpeed
        set(v) { playback.ffMaxSpeed = v }

    /** Debug builds: an `audio_tap` file put in here records the next [AudioTap.SECONDS] s of what the track is given
     * (`audio-tap.pcm`, 48 kHz stereo s16le) and, per frame, what the core made, what the track took and the rate
     * (`audio-tap.txt`): the audio as the device gets it, to set beside a headless `wav` of the same game. */
    @Volatile var audioTapDir: File? = null

    /** REWIND (Settings): states kept for the rewind hotkey, 0 = off. Picked up on the emu thread. */
    @Volatile var rewindEntries = 0
        set(value) {
            if (field == value) return
            field = value
            rewindHold.revoke()
        }
    val canRewind get() = rewindEntries > 0 && rewindAllowed(coopStatesBlocked)

    /** WIDE's native tables for this game ([WideScreen.gameFor]), or [WideScreen.OFF]; applied between frames. */
    @Volatile var wideGame = WideScreen.OFF
    /** A Game Boy game pk_wide_gb.c knows (its [WideScreen.gameFor]), EXPAND on or not: with EXPAND off it's configured
     * anyway with nothing drawn, for its scene (the FIELD HUD's field read: a Game Boy game has no FfMenuWatch). */
    @Volatile var gbSceneGame = WideScreen.OFF

    /** The same tables for the field reads behind SCENE SPEEDS' TEXT, AUTO-RUN and RUN INDOORS, EXPAND on or off
     * ([WideScreen.gameFor], [WideScreen.OFF] = a game they don't know); applied between frames. */
    @Volatile var fieldGame = WideScreen.OFF

    /** SETTINGS > SCENE SPEEDS (GitHub #43 / #85): the speed in a battle, while a text box is up on the field, and on
     * a menu screen, while fast-forward is off; 0 = GAME SPEED's, as on the field. FF and slow-mo still win. */
    var battleSpeed
        get() = playback.battleSpeed
        set(v) { playback.battleSpeed = v }
    var textSpeed
        get() = playback.textSpeed
        set(v) { playback.textSpeed = v }
    var menuSpeed
        get() = playback.menuSpeed
        set(v) { playback.menuSpeed = v }
    /** ... and riding a bike / surfing on the field (batch 2 of #43 / #85): the whole game at that speed meanwhile. */
    var bikeSpeed
        get() = playback.bikeSpeed
        set(v) { playback.bikeSpeed = v }
    var surfSpeed
        get() = playback.surfSpeed
        set(v) { playback.surfSpeed = v }

    /** The field read knows the player's bike / surf state on this game ([MgbaCore.FIELD_AVATAR]): BIKE / SURF SPEED. */
    val fieldMovesKnown get() = playback.fieldMovesReadable

    /** The field read has the player's controls locked (a script, a text box, the START menu); false where the game's
     * field isn't read. X's jump to the companion waits for it to clear. */
    val fieldLocked: Boolean
        get() = fieldState and (MgbaCore.FIELD_KNOWN or MgbaCore.FIELD_LOCKED) == MgbaCore.FIELD_KNOWN or MgbaCore.FIELD_LOCKED

    /** The player is on a bike, as the field read has it ([MgbaCore.FIELD_AVATAR] games only): QUICK MENU's GET OFF. */
    @Volatile var riding = false
        private set

    /** FREE FLIGHT's state after the last frame (pk_flight.c: [MgbaCore.FLIGHT_IDLE] ... [MgbaCore.FLIGHT_DISMOUNT]): the
     * QUICK MENU's TAKE OFF / LAND, the HUD. GBA games only; IDLE elsewhere. */
    val flightState get() = playback.flight?.state ?: MgbaCore.FLIGHT_IDLE

    /** The flight is the scenic FLY's (a route to a town): EXPAND zoomed out and the game at [SCENIC_SPEED] while it's in
     * the air. Cleared once it's down. */
    val scenicFlight get() = playback.flight?.scenic == true

    /** In the air on the scenic FLY. */
    private val scenicAirborne: Boolean
        get() = playback.flight?.scenicAirborne == true

    /** AUTO-RUN: B held for the player while walking on the field (holding B walks); never on a bike or in a menu. */
    private val autoRun get() = gameOptions.autoRun
    /** The running game runs by itself ([com.pokedaisy.app.companion.data.gameRunsByItself]): flipping B there walks. */
    private val ownAutoRun: Boolean get() = com.pokedaisy.app.companion.data.gameRunsByItself

    /** The game's own region map (a Town Map, the Fly map) is up: [RegionMapWatch], GBA only. */
    @Volatile var regionMapOpen = false
        private set

    /** WILD ENCOUNTERS: the game's own switch ([WildEncounters.find]; 0 = not found) and the percent of wild
     * encounters left (100 = the game's own rate, 0 = none). */
    @Volatile var wildFlag = 0L
    private val wildEncounters get() = gameOptions.wildEncounters

    /** DS RESOLUTION ([Prefs.dsResolution]): a DS game's 3D scale, handed to the core before the next frame. */
    @Volatile var ndsScale = 1
    private var ndsScaleSet = -1

    /** Desired option state for the loaded game. */
    val gameOptions get() = playback.options
    @Volatile var onShinyChanged: () -> Unit = {}
    val shiny by lazy { playback.bindShiny(gameCalls) { onShinyChanged() } }

    private val playerLook = com.pokedaisy.app.companion.GamePlayerLook(
        object : com.pokedaisy.app.game.PlayerLookCore {
            override fun replaceLookBlocks(addresses: IntArray, lengths: IntArray, crcs: IntArray, data: ByteArray) =
                if (addresses.isEmpty()) { MgbaCore.pkRomUnblock(); 0 }
                else MgbaCore.pkRomBlocks(addresses, lengths, crcs, data)
            override fun repaletteLook(from: ByteArray, to: ByteArray) = MgbaCore.pkRepalette(from, to)
            override fun refreshLook(palette: ByteArray?) = MgbaCore.pkLookRefresh(palette)
        },
        onPinResult = { pin, installed ->
            pinInstalled = installed
            syncWildPinAchievements()
            if (pin != null && !installed) runCatching { onWildPinEnded?.invoke(pin) }
        },
    )

    /** NO HMS NEEDED on a DS game ([com.pokedaisy.app.companion.data.DsHmFree], melonDS): our hooks of the party move checks, not
     * a ROM patch, so beside [gameOptions]; sent to the core every frame from the emu thread (a flag write), since every
     * pkInit (a start after HOME, RESTART GAME) makes a new core with it off. */
    @Volatile var dsHmFree = false

    fun setPlayerLook(patch: com.pokedaisy.app.companion.data.PlayerLook.Patch?) = playerLook.select(patch)

    /** WILD PIN ([com.pokedaisy.app.companion.data.WildPin]): its block goes into the ROM with PLAYER LOOK's ([playerLook]:
     * one call replaces every block), on the next frame boundary; it comes out on the frame a wild battle starts. */
    fun setWildPin(pin: com.pokedaisy.app.companion.data.WildPin.Pin?) {
        // A Game Boy game's ([com.pokedaisy.app.companion.data.GbWildPin]): Gen 1's slots kept in WRAM by [gbPinRunner],
        // Gen 2's a game-option patch; never a GBA block.
        // The patch first: [gbPinFrame] reads a pin whose patch isn't wanted yet as one the cart refused.
        val gb = pin?.gb
        gameOptions.setWildPin(gb?.rom)
        gbPinRunner.select(gb)
        gbPin = pin.takeIf { gb != null }
        // A DS game's ([dsPin]): Gen 5's zone slots, Gen 4's table writes, in RAM through the core's field read.
        dsPin = pin.takeIf { it?.ds != null || it?.dsWrites != null }
        playerLook.selectPin(pin.takeIf { gb == null && it?.ds == null && it?.dsWrites == null })
        syncWildPinAchievements()
    }
    /** The Game Boy pin that's in ([setWildPin]), and its frames (emu thread). */
    @Volatile private var gbPin: com.pokedaisy.app.companion.data.WildPin.Pin? = null
    private val gbPinRunner = com.pokedaisy.app.companion.data.GbWildPin.Runner()
    /** A DS game's pin ([com.pokedaisy.app.companion.data.WildPin.dsPin], Gen 4's [com.pokedaisy.app.companion.data.WildPin.gen4Pin]): handed to the core's field read on the emu
     * thread ([MgbaCore.pkNdsWildPin]), which writes it over the zone's slots in RAM and ends it at its wild battle. */
    @Volatile private var dsPin: com.pokedaisy.app.companion.data.WildPin.Pin? = null
    /** The DS pin the core has now (emu thread). */
    private var dsPinSent: com.pokedaisy.app.companion.data.WildPin.Pin? = null
    /** Achievements are paused for the DS pin (emu thread): in, or its battle on. */
    private var dsPinPaused = false

    /** A DS pin out by itself (emu thread): its wild battle started, or the zone's table wasn't the cart's. */
    private fun endDsPin(pin: com.pokedaisy.app.companion.data.WildPin.Pin) {
        if (dsPin === pin) dsPin = null
        runCatching { onWildPinEnded?.invoke(pin) }.onFailure { Log.e("pokedaisy", "wild pin end hook failed", it) }
    }
    /** Whether a battle was up last frame (a pin ends on the frame one starts). */
    private var pinWasBattling = false
    /** The pin's block is in the ROM (emu thread, from [playerLook]'s result). */
    private var pinInstalled = false
    /** The pinned Pokémon's battle is on (emu thread): its block came out as the battle started, but catching it is
     * still the pick's doing, so achievements stay paused until that battle ends (or the core stops). */
    private var pinBattleHold = false

    /** RetroAchievements idle while a pin is in or its battle is on. */
    private fun syncWildPinAchievements() {
        runCatching { RetroAchievements.setWildPinActive(pinInstalled || pinBattleHold || gbPin != null || gbPinRunner.hold) }
    }
    /** Fired (emu thread) when the pin goes out by itself: its wild battle started, or its bytes didn't match the ROM. */
    var onWildPinEnded: ((com.pokedaisy.app.companion.data.WildPin.Pin) -> Unit)? = null

    /** The pin out by itself (emu thread): the blocks go back without it on the next frame boundary. */
    private fun endPin(pin: com.pokedaisy.app.companion.data.WildPin.Pin) {
        if (!playerLook.clearPin(pin)) return
        runCatching { onWildPinEnded?.invoke(pin) }.onFailure { Log.e("pokedaisy", "wild pin end hook failed", it) }
    }

    /** ZOOM and the look-around over WIDE: asked for the window to draw before each frame ([EmulatorView.camera]). */
    @Volatile var wideCamera: WideCamera? = null

    /** Called (emu thread) once WIDE has switched itself off for this game: a fault while drawing, caught
     * ([MgbaCore.pkWideFault]), or the camera failing - the game goes on with its plain frame. */
    var onWideOff: ((String) -> Unit)? = null

    /** What fast-forward sounds like (Settings: STEADY / SPED-UP / OFF). */
    @Volatile var ffMusicMode = FfMusicMode.STEADY

    /** FF SOUNDS: the game's sound effects over STEADY's song, where they can be told from its music ([ffSoundsSupported]). */
    @Volatile var ffSounds = false
    val ffSoundsSupported: Boolean get() = musicSource?.effectChannels != null

    /** The game's own audio is paused this frame (FF with a STEADY clip or none yet, slow-mo, rewind, a held frame). */
    @Volatile var gameAudioPaused = false
    /** SMART: 1x while a menu screen or the region map is up ([FfMenuWatch], [RegionMapWatch]) - not a shop's ([ShopWatch]). */
    var ffMode
        get() = playback.ffMode
        set(v) { playback.ffMode = v }

    @Volatile var currentSlot = 0
        private set

    val lastError: String? get() = loadError
    /** Something the player should know about how the game started (not an error). */
    val lastNotice: String? get() = startNotice

    /** Fired from the emu thread; wrap UI work in the callback yourself. */
    var onCoreReady: ((width: Int, height: Int) -> Unit)? = null

    /**
     * Fired from the emu thread right before the core is freed (its frame buffer with
     * it): drop every reference to that buffer here, synchronously - the GL thread
     * reading it after this is a use-after-free that kills the process.
     */
    var onCoreStopping: (() -> Unit)? = null

    /**
     * The save file is finished and on disk: [closed] after the core stopped (the game closed), false after a sleep's
     * finishSave (the game held, its save complete). CLOUD SYNC sends it from here (cloud/Cloud.afterPlay). Off the
     * emulator thread's hot path: it only posts.
     */
    @Volatile
    var onSaveSettled: ((closed: Boolean) -> Unit)? = null
    /** RetroAchievements as the game closed (before its set is let go): CLOUD SYNC sends them with the save. */
    @Volatile var achievementsAtStop: com.pokedaisy.app.companion.AchievementsState? = null
    /** How often [onSaveSettled] fires while the game runs (0 = never); the last time it did. */
    @Volatile var saveSettledEveryMs = 0L
    private var saveSettledAt = 0L

    /** SAVE BACKUPS > WHILE PLAYING ([SaveBackups.Settings.everyMinutes]): the running game's save file, the play
     *  counted toward the next backup (time between two frame services, at most a second each, so a held or sleeping
     *  game adds nothing), the last count. */
    private var playSave: File? = null

    /** AUTO STATE ([Prefs.autoStateMinutes], set by the activity before each start; 0 = off): the resume snapshot
     *  written every this many ms of play, counted the way WHILE PLAYING's are. */
    @Volatile var autoStateEveryMs = 0L
    private var autoStatePlayMs = 0L
    private var autoStateTickAt = 0L
    private var backupPlayMs = 0L
    private var backupTickAt = 0L

    /** Fired on the emu thread after every frame, while the frame buffer holds that whole frame. */
    var onFrame: (() -> Unit)? = null

    /** False for a Game Boy / Color ROM: the GBA-only watchers (region map, menus, m4a songs) stay off. */
    @Volatile var gba = true

    /** A DS game (melonDS): its field read is its own (nds/pk_nds_field.cpp: pkFieldState's bits plus
     * [MgbaCore.FIELD_SCREEN] / [MgbaCore.FIELD_MENU]), standing in for FfMenuWatch and WIDE's tables. */
    @Volatile var nds = false

    /** The field screen is up, positively: FfMenuWatch's learned callback on a GBA game, the field map process on a DS. */
    private val fieldScreen get() = if (nds) fieldState and MgbaCore.FIELD_SCREEN != 0 else gba && FfMenuWatch.onField

    var onStateResult: ((action: Hotkeys.Action, slot: Int, ok: Boolean) -> Unit)? = null
    var onSlotChanged: ((slot: Int) -> Unit)? = null
    var onSpeedChanged: ((label: String) -> Unit)? = null

    /** Fired (emu thread) only when the FF music that should be playing
     * actually changes — a cached clip (its loop, intro and when the song
     * started), or null to stop (nothing cached yet for this state, or FF
     * isn't active). Post the player's work to the UI thread yourself (see FfMusicPlayer). */
    var onFfMusicChanged: ((clip: SteadyMusicClip?) -> Unit)? = null

    /** Fired (emu thread) in STEADY when the game starts a song with no clip
     * yet ([FfMusicKey]) - hand it to [FfMusicRenderer.request]. */
    var onFfMusicWanted: ((key: String) -> Unit)? = null

    /** STEADY: whether this song's clip is cached or on its way (SongRenderer.willRender). While it's on its
     * way FF is silent - the song isn't played sped up first; null = no renderer, SPED-UP stands in. */
    var ffMusicWillRender: ((key: String) -> Boolean)? = null

    /** Invoked on the emu thread ~1×/sec (between frames) — do core memory reads here. */
    var onSample: (() -> Unit)? = null

    /** The start's resume state loaded (true) or was skipped / failed (false), before the first frame.
     * Only fired for a start that was given one. */
    var onResumeResult: ((Boolean) -> Unit)? = null

    /** Bottom-screen touch battle control (see PLAN.md Phase 5):
     * drives the real battle menu via synthetic button presses through the
     * same touch-overlay bitmask the on-screen D-pad uses. */
    private val battleInput = battle.controller

    /** A DS game's battle picks: the game's own touch-screen buttons pressed with the stylus ([NdsBattleTaps]). */
    private val ndsTaps = NdsBattleTaps(MgbaCore::pkNdsTouch).also { it.takesTaps = telemetry::dsPanelTakesTaps }

    /** The DS game's header code: where its battle panels have their buttons ([NdsBattleTaps.layoutFor]). */
    var ndsGameCode: String = ""
        set(v) {
            field = v; ndsTaps.layout = NdsBattleTaps.layoutFor(v)
            dsText = null; dsTextTries = 0; dsTextFrames = 0; dsTms = null; dsTmsTries = 0
        }

    /** INSTANT TEXT on a Gen 4 DS game ([com.pokedaisy.app.companion.data.DsInstantText]); the activity sets it where it works. */
    @Volatile var dsInstantText = false
    /** REUSABLE TMS on a Gen 4 DS game ([com.pokedaisy.app.companion.data.DsReusableTms]). */
    @Volatile var dsReusableTms = false
    @Volatile private var dsTms: com.pokedaisy.app.companion.data.DsReusableTms.Found? = null
    private var dsTmsTries = 0
    @Volatile private var dsText: com.pokedaisy.app.companion.data.DsInstantText.Found? = null
    private var dsTextTries = 0
    private var dsTextFrames = 0

    /** Every 30 frames: the printer task found (once the game has run 5 s and decompressed its ARM9; 20 tries at most, only
     * while wanted), then its call set to the setting. Emu thread, between frames. */
    private fun dsTextTick() {
        if (++dsTextFrames % 30 != 0) return
        val read = com.pokedaisy.app.companion.data.InProcessReader::readCoreMemory
        val tms = dsTms ?: run {
            if (dsReusableTms && dsTextFrames >= 300 && dsTmsTries < 20) {
                dsTmsTries++
                com.pokedaisy.app.companion.data.DsReusableTms.find(read)?.also { dsTms = it }
            } else null
        }
        if (tms != null) runCatching { com.pokedaisy.app.companion.data.DsReusableTms.sync(tms, dsReusableTms, read, MgbaCore::pkNdsCodeWrite) }
        val f = dsText ?: run {
            if (!dsInstantText || dsTextFrames < 300 || dsTextTries >= 20) return
            dsTextTries++
            com.pokedaisy.app.companion.data.DsInstantText.find(read)?.also { dsText = it } ?: return
        }
        runCatching { com.pokedaisy.app.companion.data.DsInstantText.sync(f, dsInstantText, read, MgbaCore::pkNdsCodeWrite) }
    }

    /** True while a queued battle-menu button sequence hasn't fully drained —
     * the touch battle UI should disable further taps while this is true. */
    /** The battle input state read on the emu thread (every few frames), fresher than the companion's snapshot. */
    val battleInputState: Int get() = battleInput.gameState
    val battleInputBusy: Boolean get() = if (nds) ndsTaps.busy else battleInput.isBusy
    private val _battleInputBusy = kotlinx.coroutines.flow.MutableStateFlow(false)
    val battleInputBusyFlow: kotlinx.coroutines.flow.StateFlow<Boolean> = _battleInputBusy

    private fun syncBattleInputBusy() {
        val now = battleInputBusy
        if (_battleInputBusy.value != now) _battleInputBusy.value = now
    }

    /** The game's cursor in the open battle menu ([BattleInputController.menuCursor]). */
    val battleMenuCursor: Int get() = if (nds) -1 else battleInput.menuCursor

    /** Keep showing the last frame: an automated switch is in the game's party menu (see [BattleInputController.holdFrame]). */
    val holdFrame: Boolean get() = battleInput.holdFrame || dsHeld

    /** actionIndex: 0=FIGHT, 1=BAG, 2=POKEMON, 3=RUN. Call from the UI thread. */
    fun battleSelectAction(actionIndex: Int) {
        // [battle], not its controller: a double's second Pokémon has BACK where RUN is.
        if (nds) ndsTaps.selectAction(actionIndex) else battle.selectAction(actionIndex)
        syncBattleInputBusy()
    }

    /** moveIndex 0-3. Call from the UI thread; opens FIGHT first if needed. */
    fun battleSelectMove(moveIndex: Int) {
        if (nds) ndsTaps.selectMove(moveIndex) else battleInput.selectMove(moveIndex)
        syncBattleInputBusy()
    }

    /** Backs out of move-select to action-select (a single B press). */
    fun battleBack() {
        if (nds) ndsTaps.back() else battleInput.back()
        syncBattleInputBusy()
    }

    fun battleCancelInput() { battleInput.cancel(); ndsTaps.cancel(); syncBattleInputBusy() }

    val battleCursorAddrs: BattleInputController.CursorAddrs? get() = battleInput.cursorAddrs

    /** Where [battleSwitchTo] finds the party menu; null = not supported for this game. */
    val battleSwitchAddrs: BattleInputController.SwitchAddrs?
        get() = battleInput.switchAddrs

    /** Switch to the party mon with this personality, at [slot] of the party now. Call from the UI thread. */
    fun battleSwitchTo(personality: Long, slot: Int) { battleInput.switchTo(personality, slot); syncBattleInputBusy() }

    /** A DS game's POKéMON: the party screen's panel at [place] and its SHIFT ([NdsBattleTaps.switchTo]). */
    fun battleDsSwitchTo(place: Int) { ndsTaps.switchTo(place); syncBattleInputBusy() }

    /** LAST BALL on a GBA / DS game: throws the remembered ball and immediately reflects busy state. */
    fun battleThrowBall() { playback.lastBall?.throwBall(); syncBattleInputBusy() }

    /** A DS double battle's target screen: box [box] ([NdsBattleTaps.selectTarget]). */
    fun battleDsSelectTarget(box: Int) { ndsTaps.selectTarget(box); syncBattleInputBusy() }

    /** The running DS game's target screen is mapped ([NdsBattleTaps.Layout.targets]). */
    val dsTargetsMapped: Boolean get() = ndsTaps.layout.targets != null

    /** A GBA double battle's buttons work ([GameBattleInput.doubles]: the game's target cursor found). */
    val gbaDoubles: Boolean get() = !nds && battle.doubles

    /** A GBA double battle's target screen while it's up ([GameBattleInput.targetScreen]), else null. */
    val gbaTargetScreen: com.pokedaisy.app.companion.data.TargetScreen? get() = if (nds) null else battle.targetScreen

    /** A GBA double battle's target screen: box [box] ([GameBattleInput.selectTarget]). Call from the UI thread. */
    fun battleGbaSelectTarget(box: Int) { if (!nds) { battle.selectTarget(box); syncBattleInputBusy() } }

    /** LAST BALL on a DS game: its battle bag's buttons ([NdsBattleTaps.throwBall]). */
    fun battleDsThrowBall(how: com.pokedaisy.app.companion.data.DsBallThrow) { ndsTaps.throwBall(how); syncBattleInputBusy() }

    /** The running DS game's battle bag is mapped ([NdsBattleTaps.Layout.bag]). */
    val dsBagTapsMapped: Boolean get() = ndsTaps.layout.bag != null

    /** The running DS game's party screen is mapped ([NdsBattleTaps.Layout.partySlots]). */
    val dsSwitchMapped: Boolean get() = ndsTaps.layout.partySlots != null

    init { battle.stateObserved = ndsTaps::onState }

    fun setFastForwardHeld(on: Boolean) {
        if (ffHeld == on) return
        ffHeld = on
        announceSpeed()
    }

    fun toggleFastForward() {
        ffToggled = !ffToggled
        onFastForwardToggledChanged?.invoke(ffToggled)
        announceSpeed()
    }

    /** Explicit set (vs. [toggleFastForward]'s flip) — for a UI switch that needs
     * to show/drive an exact on/off state, like the companion Settings tab. */
    fun setFastForwardToggled(on: Boolean) {
        if (ffToggled == on) return
        ffToggled = on
        onFastForwardToggledChanged?.invoke(ffToggled)
        announceSpeed()
    }

    /** Restore a persisted on/off state without flashing the HUD or re-firing
     * [onFastForwardToggledChanged] (same pattern as [restoreSpeedIndex]). */
    fun restoreFastForwardToggled(on: Boolean) { ffToggled = on; playback.fastForward = ffHeld || ffToggled }

    val fastForwardToggled: Boolean get() = ffToggled

    /** Fired (any thread) whenever the on/off state actually changes, from
     * either [toggleFastForward] (hotkey) or [setFastForwardToggled] (the
     * companion Settings switch) — not from [restoreFastForwardToggled]. Wire
     * this to persist the choice (see Prefs.ffToggled). */
    var onFastForwardToggledChanged: ((Boolean) -> Unit)? = null

    /** The rewind hotkey held: the game runs backwards (muted) through what REWIND kept. */
    /** Frames left of SOFT RESET's A + B + SELECT + START. */
    @Volatile private var softResetFrames = 0
    private var resetDownSent = false
    /** The game's own soft reset buttons were pressed over a shiny and held back ([ShinyHunts.resetHeld]); emu thread. */
    var onResetHeld: (() -> Unit)? = null
    private var resetHeldSaid = false
    /** The game was asked for a soft reset that would crash it ([BoundlessBlack2.softResetCrashes]), by SOFT RESET or its own
     * buttons: it never gets them, and the game is restarted from its save instead. Once a press; emu thread. */
    var onResetRestarts: (() -> Unit)? = null
    private var resetRestartSaid = false

    /** SOFT RESET: the games' own reset combo, held for a few frames (Gen 3 and Gen 1 check it every frame and go back to
     * the title screen without saving, wherever they allow it). */
    fun softReset() { softResetFrames = SOFT_RESET_FRAMES }

    fun setSlowmoHeld(on: Boolean) {
        if (slowmoHeld == on) return
        slowmoHeld = on
        announceSpeed()
    }

    /** SPEED CYCLE: 1x, 1.5x ... 4x and round; from a slow step (GAME SPEED's 0.5x / 0.25x), back to 1x.
     * With FF TOGGLE on (it's kept from one game to the next) its steps ran under FF's own speed and the key looked dead
     * (PD-7SKSTS), so it turns FF off as it steps. */
    fun cycleSpeed() {
        if (ffToggled) setFastForwardToggled(false)
        setGameSpeed(PlaybackPolicy.cycleSpeed(gameSpeed))
    }

    /** Current speed-cycle position (1x after a co-op shared speed ended, whatever the player picked). */
    val speedIndex: Int get() = speedIdx

    /** The player's own speed step, for persisting a per-ROM default: never the 1x a co-op shared speed's end set. */
    val savedSpeedIndex: Int get() = speedStep.saved

    /** Restore a persisted speed index without flashing the HUD. */
    fun restoreSpeedIndex(i: Int) { speedStep.pick(i.coerceIn(0, SPEED_STEPS.size - 1)); playback.baseSpeed = gameSpeed }

    /** The game speeds the companion's GAME SPEED offers ([speedIndex] picks one), slowest first. */
    val gameSpeeds: List<Float> get() = SPEED_STEPS.sorted()

    /** The speed step running now (1x unless SPEED CYCLE / GAME SPEED picked another). */
    val gameSpeed: Float get() = SPEED_STEPS[speedIdx]

    /** GAME SPEED: run at [speed] (one of [gameSpeeds]) until another is picked; the HUD says so. */
    fun setGameSpeed(speed: Float) {
        val i = SPEED_STEPS.indexOfFirst { it == speed }.takeIf { it >= 0 } ?: return
        speedStep.pick(i)
        announceSpeed()
    }

    /** Emu thread: the game's region map / a menu screen is up ([RegionMapWatch], [FfMenuWatch]). */
    private var mapOpen = false
    private var menuOpen = false
    /** SMART's menu: [menuOpen] while the player is using it (GameSession.menuInUse). */
    private var menuInUse = false
    private var battleWaiting = false   // a DS battle waits for the player's command (SMART's 1x)

    /**
     * FIELD HUD: the player is on the plain overworld - a GBA game on its field screen (FfMenuWatch: learned from the
     * player's first steps, then remembered per ROM), a Game Boy game's screen matched to its map (pk_wide_gb.c's
     * SCENE_FIELD, [gbSceneGame]), no battle or region map up,
     * and at EXPAND (whose scene is known every frame, [MgbaCore.pkWideScene]) no text box, map preview or battle
     * transition either (without EXPAND, no text box or START menu by the field read's [MgbaCore.FIELD_TEXT], where the
     * game's field is read); a fade between maps changes nothing. Comes on twenty frames after the field is
     * back (a conversation's lines don't make the HUD blink), goes at once. Set on the emu thread.
     */
    val onField = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Shared DS field-state flow and transition-hold tracker ([DsFieldStateTracker]). */
    private val dsField = DsFieldStateTracker()

    /**
     * DS LAYOUT: a DS game wants its touch screen ([MgbaCore.FIELD_TOUCH], or [MgbaCore.FIELD_TOUCH_BATTLE_MENU] while
     * [dsBattleMenuFloats]); a screen the game fades in ([MgbaCore.FIELD_TOUCH_FADES]) once it has. On after
     * [TOUCH_ON_FRAMES], off after [TOUCH_OFF_FRAMES]; while both screens are black ([dsDark]: the fade from the X menu
     * into a menu screen and back) it holds, and the first frame after decides at once. Set on the emu thread.
     */
    val dsTouchWanted get() = dsField.dsTouchWanted

    /** A DS game's menu screen is up (the party, the bag, the Pokédex, the Pokégear...: [MgbaCore.FIELD_MENU], not a battle):
     * DS LAYOUT shows both screens side by side then, both full of what the screen has to say. Same timing as [dsTouchWanted]. */
    val dsMenuScreen get() = dsField.dsMenuScreen

    /** A DS game's menu screen of any kind is up ([dsMenuScreen]'s, or one whose page is all on the touch screen, which
     * floats in alone): the overworld it was opened from goes behind it. Same timing. */
    val dsMenuApp get() = dsField.dsMenuApp

    /** The Dowsing Machine is on a DS game's touch screen: ONE SCREEN keeps it in the corner. */
    val dsTouchBeside get() = dsField.dsTouchBeside

    /** A DS game's scene is one EXPAND widens (the overworld - its menus and boxes over it - or a battle): elsewhere (the
     * title, a menu screen) DS LAYOUT keeps the game at its 4:3 with the backdrop beside it, never black bars. Same timing. */
    val dsWideScene get() = dsField.dsWideScene

    /** Both of a DS game's screens are black (between two scenes; or a side-by-side menu screen's top one): DS LAYOUT
     * covers a menu's way in and out with the overworld's picture and its loader. (The DS flows above hold while both
     * are.) Set on the emu thread. */
    val dsDark get() = dsField.dsDark

    /** A DS game's touch screen is one colour (a fade, an evolution): the floating window hides meanwhile. Emu thread. */
    val dsTouchBlank get() = dsField.dsTouchBlank

    /** One screen's DS LAYOUT is up (the activity's): a menu's way in and out goes by under [dsHold]. */
    @Volatile var dsQuickLoads = false

    private val dsHold get() = dsField.hold
    private val dsHeld get() = dsField.dsHeld
    private val dsHeldFast get() = dsField.dsHeldFast

    /** [dsHold]'s, for the UI (the window's frozen picture, its shade and dots). Set on the emu thread. */
    val dsHolding get() = dsField.dsHolding

    /** DS CPU BOOST ([Prefs.dsCpuBoost]): the emulated ARM9 at twice the DS's clock, set between frames. */
    @Volatile var ndsCpuBoost = true
    /** GBA SLOT: the GBA game in the DS's Slot 2 at the next start, null = none. */
    @Volatile var gbaSlot: com.pokedaisy.app.companion.data.save.GbaSlotHost? = null
    /** The one in it now, and frames since its save was last asked for. Emu thread. */
    private var gbaSlotIn: com.pokedaisy.app.companion.data.save.GbaSlotHost? = null
    private var gbaSlotTick = 0
    /** The DS game changed the GBA game's save: written or not. From the emu thread, also as the game closes. */
    @Volatile var onGbaSlotStored: ((com.pokedaisy.app.companion.data.save.GbaSlotHost.Stored) -> Unit)? = null
    /** DS 60 FPS ([Prefs.dsSmooth]): in-between 3D scenes, set between frames. */
    @Volatile var ndsSmooth = false
    /** BATTLE ZOOM ([Prefs.battleZoom], percent): a Gen 5 battle's 3D further back (melonDS, DSperate), set between frames. */
    @Volatile var ndsBattleZoom = 100
    /** DS CORE ([com.pokedaisy.app.companion.DsCore]): the core the next DS game starts on (DsCore.CORE_*). */
    @Volatile var ndsCore = DsCore.CORE_MELONDS

    /** DS LAYOUT floats the X menu (one screen): it comes back after a menu screen left by touch ([MgbaCore.pkNdsKeepStartMenu]). */
    @Volatile var dsKeepStartMenu = false

    /** The battle's command / move panel floats in too: BATTLE BUTTONS can't stand in for it (off, a double battle). */
    @Volatile var dsBattleMenuFloats = false

    /** The last frame's EXPAND scene ([WideCamera.SCENE_FIELD] ...), -1 without EXPAND. Emu thread. */
    private var wideScene = -1
    private var gbSceneLogged = Int.MIN_VALUE

    /** Emu thread: what's on screen for SCENE SPEEDS, and the field reads' last bits ([MgbaCore.pkFieldState]). */
    private var scene = Scene.FIELD
    @Volatile var fieldState = 0
        private set
    private var fieldApplied = -1
    private var wildApplied = -1L

    /** Debug builds: the scene / speed and AUTO-RUN's state last logged ([logField]). */
    private var loggedScene: Scene? = null
    private var loggedSpeed = Float.NaN
    private var loggedAutoRun: String? = null

    /**
     * Debug builds only: a line when the scene or the speed changes ("scene BATTLE at 2.0x", "(FF)" while fast-forward
     * is on) and when AUTO-RUN becomes ready or blocked, and why - so SCENE SPEEDS, TEXT SPEED and AUTO-RUN's bike /
     * script / battle checks can be read off `adb logcat -s pokedaisy` after a test on a device.
     */
    private val ride = com.pokedaisy.app.companion.GameRide(object : com.pokedaisy.app.game.RideCore {
        override fun setRide(frames: ByteArray?, palette: ByteArray?, width: Int) = MgbaCore.pkRideSet(frames, palette, width)
        override fun showRide(on: Boolean) = MgbaCore.pkRideShow(on)
    })

    /** FOLLOWER on Crystal: the lead's party icon (two 16 x 16 frames, 512 ARGB; null = none), set by the activity. */
    @Volatile var gbFollower: IntArray? = null
    private var gbFollowerSent: IntArray? = null
    private var gbFollowerShown = false

    /** FOLLOWER on Crystal, once a frame (emu thread): the icon to the core when it changed, and wanted or not (the core
     * finds the field itself: it hides the follower in battles, menus and on water). */
    private fun stepGbFollower() {
        val icon = gbFollower
        if (icon !== gbFollowerSent) {
            MgbaCore.pkGbFollowSet(icon)
            gbFollowerSent = icon
        }
        val show = icon != null
        if (show != gbFollowerShown) {
            MgbaCore.pkGbFollowShow(show)
            gbFollowerShown = show
        }
    }

    /**
     * HIDE BATTLE MENU ([Prefs.hideBattleMenu]): what the activity wants - 0 = the game's battle menus shown, 1 = hidden
     * with the two-screens sign lighting the bottom one (the companion's), 2 = the top one (SWAP SCREENS) - and gBattleTypeFlags' address (0 = unknown).
     * The core finds the menus on screen itself and keeps a double battle's and the Safari Zone's.
     */
    @Volatile var battleMenuHide = 0
    @Volatile var battleTypeFlagsAddr = 0L
    private var battleMenuHideSent = -1
    private var battleMenuHideFrames = 0

    /** Which battle menu the core left off the last frame ([MgbaCore.pkBattleMenuHidden]: 160 the action menu, 320 the moves,
     * 0 none); read after every GBA and Game Boy frame while HIDE BATTLE MENU is on. */
    @Volatile var battleMenuHidden = 0
        private set
    private var battleMenuSignLogged = -1

    /**
     * HIDE BATTLE MENU's D-pad: the game's action menu is off the screen and the companion's buttons stand in for it, so a
     * direction moves the game's cursor round them as they're laid out there ([BattleInputController.steerAction]) - true
     * when it's taken. Only while the core really hid the action menu (not a double battle's) and its cursor can be
     * written. Any thread.
     */
    fun steerBattleMenu(key: Int): Boolean {
        if (nds || battleMenuHidden != 160 || !battleInput.canSteerAction) return false
        battleInput.steerAction(key)
        return true
    }

    /** HIDE BATTLE MENU, once a frame (emu thread): to the core when it changed, and every second while on (a core
     * started since - another game, a restart - is hooked when told). */
    private fun stepBattleMenuHide() {
        val mode = battleMenuHide
        if (mode != battleMenuHideSent || (mode != 0 && ++battleMenuHideFrames % 60 == 0)) {
            MgbaCore.pkBattleMenuHide(mode, battleTypeFlagsAddr.toInt())
            battleMenuHideSent = mode
        }
        battleMenuHidden = if (mode != 0) MgbaCore.pkBattleMenuHidden() else 0
        if (BuildConfig.DEBUG && battleMenuHidden != 0) {
            val why = MgbaCore.pkBattleMenuSignWhy()
            if (why != battleMenuSignLogged) {
                battleMenuSignLogged = why
                Log.i("pokedaisy", "battle menu hidden ($battleMenuHidden): " + if (why == 0) "sign drawn" else "no sign, reason $why")
            }
        } else battleMenuSignLogged = -1
    }

    /** Co-op presence ([CoopPresence]): called once per game frame beside FOLLOWER; null = none (not retail Emerald). */
    @Volatile var coopPresence: CoopPresence? = null
    /** The co-op lock (PLAY TOGETHER ONLY): stepped every loop turn, also while a hold runs no frame. */
    @Volatile var coopLock: CoopLock? = null
    @Volatile var coopStartupPending = false
    private val coopStatesBlocked get() = coopStartupPending || CoopGuards.statesBlocked

    /**
     * Co-op joined battles ([CoopBattles]): asked every tick (also while [CoopGuards.held], when no frame runs) for the keys of
     * the next frame - null = no frame this tick - and told after each one. Null = no co-op battles (not retail Emerald, no link).
     */
    @Volatile var coopBattles: CoopFrameHook? = null

    private fun logField(speed: Float) {
        if (!BuildConfig.DEBUG && !Trail.on) return
        if (scene != loggedScene || speed != loggedSpeed) {
            loggedScene = scene
            loggedSpeed = speed
            Log.i("pokedaisy", "scene $scene at ${speedTag(speed)}${if (ffHeld || ffToggled) " (FF)" else ""}")
        }
        if (!autoRun) return
        val s = fieldState
        val why = when {
            s and MgbaCore.FIELD_KNOWN == 0 -> "not a game it reads"
            s and MgbaCore.FIELD_BATTLE != 0 -> "battle"
            s and MgbaCore.FIELD_BIKE != 0 -> "bike"
            s and MgbaCore.FIELD_LOCKED != 0 -> "script / text / START menu"
            s and MgbaCore.FIELD_WINDOW != 0 -> "a window on the field (a START menu that doesn't lock)"
            !FfMenuWatch.onField -> "not the field (a menu screen, or the field not learned yet)"
            else -> null
        }
        val state = why?.let { "blocked: $it" } ?: "ready"
        if (state != loggedAutoRun) {
            loggedAutoRun = state
            Log.i("pokedaisy", "auto-run $state")
        }
    }

    /** The speed asked for: the co-op shared speed while there is one ([sharedSpeed]), else the player's own (GameRuntime.requestedSpeed). */
    private fun requestedSpeed(): Float = playback.requestedSpeed(scene)

    /** Our own SMART would hold this frame at 1x (a menu, the region map, a battle waiting for the player). */
    private fun localSmartSlows(): Boolean = smartSlows(battleInput.gameState, menuInUse, mapOpen, battleWaiting)

    /**
     * Co-op shared speed, once a loop turn (also while a hold runs no frame): tells [coopSpeed] whether our SMART slows us,
     * then takes its speed. A shared speed that ends (link dropped, co-op closed) leaves the player at 1x ([endSharedSpeed]).
     */
    private fun stepSharedSpeed() {
        if (playback.coopSpeed.step(ffMode == FfMode.SMART, requestedSpeed(), localSmartSlows())) endSharedSpeed()
    }

    /**
     * The shared speed is over: back to the player's own rules at 1x - FF off (not saved: the player's saved FF stays what
     * it was before the link), no held FF / slow-mo left over, the speed step at 1x (the saved GAME SPEED stays the player's:
     * [savedSpeedIndex]). [onFastForwardToggledChanged] still fires so the touch FF button unlights; [fastForwardChoiceIsPlayers]
     * is false meanwhile, so the activity doesn't save it.
     */
    fun endSharedSpeed() {
        ffHeld = false
        slowmoHeld = false
        speedStep.endShared()
        ffToggled = false
        playback.baseSpeed = gameSpeed; playback.fastForward = false; playback.slowMotion = false
        endingSharedSpeed = true
        try { onFastForwardToggledChanged?.invoke(false) } finally { endingSharedSpeed = false }
    }

    /** What the emulator actually runs at: [requestedSpeed], unless SMART is holding it at 1x for now. */
    private fun effectiveSpeed(): Float {
        // Rewinding steps back at the display's pace (2 game frames a frame), whatever FF says.
        if (rewindHold.active && rewindEntries > 0) return 1f
        // An automated switch drives the game's party menu behind the held frame: nothing to watch
        // there, so it runs flat out (muted) and the battle comes back in a fraction of a second.
        if (battleInput.holdFrame) return Float.POSITIVE_INFINITY
        val s = requestedSpeed()
        // The scenic FLY: the trip runs faster (it's a show, nothing to steer), FF's own speed when that's faster still.
        if (scenicAirborne) return maxOf(s, SCENIC_SPEED)
        // A DS game going to its next screen behind the held pictures (dsHold): the speed asked for, never SMART's 1x
        // (nothing to steer behind a held picture). Not flat out at 1x: the game's song ran ahead meanwhile, so the music
        // jumped on every menu change, with STEADY's copy standing in or not (Discord, 1.7.0: Black on a Retroid Pocket
        // Nova, HeartGold on an S25+, every DS core on an RP5). At 1x the hold has the game's own speed and sound.
        if (dsHeld) return s
        // SMART: menus and the region map's cursor can't be steered sped up -
        // 1x while one is up, and FF (still on) picks up again when it closes.
        // A battle runs fast but where it waits for the player (its menus, bag and party).
        // CO-OP: under a shared speed the partner's SMART slowing their game slows ours too (FF MODE NORMAL included).
        val smart = playback.smartSpeed(s, battleInput.gameState, menuInUse, mapOpen, battleWaiting)
        // A fresh D-pad press under FF HOLD in a menu (stepFrames): one step at the game's own speed.
        return if (stepFrames > 0 && smart > gameSpeed) gameSpeed else smart
    }

    /** No hold carried past a core (a held touch screen would stay frozen in the next game). */
    private fun endDsHold() {
        dsField.endHold()
        ndsTaps.setHeld(false)
        NdsBottomFrame.held = false
    }

    /** One frame of [dsHold], right after it ran. Emu thread. */
    private fun stepDsHold() {
        if (!dsField.stepHold(MgbaCore.pkNdsFade(), fieldState, dsQuickLoads)) return
        val held = dsHeld
        NdsBottomFrame.held = held
        ndsTaps.setHeld(held)
        if (held) MgbaCore.pkNdsTouch(false, 0, 0)
        if (BuildConfig.DEBUG || Trail.on) Log.i("pokedaisy", if (held) "DS hold: on" else "DS hold: off after ${dsHold.frames} frames")
    }

    private fun speedTag(s: Float): String = if (s.isInfinite()) "ff" else "${s}x"

    private fun announceSpeed() {
        playback.baseSpeed = gameSpeed; playback.fastForward = ffHeld || ffToggled; playback.slowMotion = slowmoHeld
        val label = when {
            ffHeld || ffToggled -> tr("Fast-forward")
            slowmoHeld -> tr("Slow-motion ½×")
            speedIdx == 0 -> tr("Normal speed")
            else -> speedLabel()
        }
        onSpeedChanged?.invoke(label)
    }

    private fun speedLabel(): String {
        val speed = SPEED_STEPS[speedIdx]
        return withSoundNote(tr("Speed {0}×", if (speed % 1f == 0f) speed.toInt() else speed), speed)
    }

    private fun withSoundNote(label: String, speed: Float): String =
        listOfNotNull(label, PlaybackPolicy.soundNote(speed, ffMusicMode, ffSounds && ffSoundsSupported)?.let { tr(it) }).joinToString("\n")

    /** What a game that starts at another speed than 1x says: GAME SPEED (kept per game) or the FF toggle, left on last time. */
    val startSpeedNotice: String? get() = when {
        ffToggled -> withSoundNote(tr("Fast-forward"), requestedSpeed())
        speedIdx != 0 -> speedLabel()
        else -> null
    }

    fun start(rom: File, save: File, resume: File?): Unit = synchronized(coreLock) {
        input.setPressTicks(PressKeeper.MIN_TICKS, PressKeeper.GAP_TICKS)   // a 3DS game before this one read faster
        if (running) return
        // A loop that outlived stop()'s join (stuck in an audio write, a slow disk)
        // still owns the native core: a second loop's pkInit would free it under it.
        // There's one core for the whole process, so this goes for another engine's loop
        // too (a second game activity while the last one's loop still ran: ARMRunLoop /
        // md5_process SIGSEGVs on Crashlytics, its frames and RA's hash on a freed ROM).
        // The wait for it is the new emu thread's, never the caller's: start() runs on the UI thread (onResume, RESTART
        // GAME), and a 5 s join there was an ANR on Crashlytics (EmulatorEngine.start, 13 players, mostly Unbound).
        val old = coreLoop?.takeIf { it.isAlive }
        // Another engine's loop still running its game (an earlier game activity that never stopped it) would never
        // end by itself: it's told to stop, as its own close would have (its battery save finishes first, in the loop).
        if (old != null) coreOwner?.get()?.takeIf { it !== this }?.let { other ->
            Log.w("pokedaisy", "another game's emu thread is still running: stopping it")
            other.requestStop()
        }
        thread = null
        pendingSuspend = null
        sleptTo = null
        looping = false
        running = true
        loadError = null
        startNotice = null
        val r = resume
        thread = Thread({
            // Not only for [old]: a start stopped while it waited is a dead [coreLoop] with the loop it waited for still up.
            if (!coreLease.acquire(OLD_LOOP_WAIT_NANOS) { running }) {
                if (running) {
                    Log.e("pokedaisy", "emu thread still running, not starting another")
                    loadError = tr("The previous game is still closing, try again")
                }
                running = false
                if (r != null) onResumeResult?.invoke(false)
                return@Thread
            }
            try { loop(rom, save, r) } finally { coreLease.release() }
        }, "pokedaisy-emu").also { coreLoop = it; coreOwner = java.lang.ref.WeakReference(this); it.start() }
    }

    /** Another engine's [start] found this loop still running its game: it ends after the frame it's on (a suspend
     * state already asked for is written first: that loop ends by itself after it). */
    private fun requestStop() {
        // A loop that slept wrote its resume state there: it writes it again before it ends, as a close would. Ended
        // plainly it finished its battery save after that state, which then no longer matched the save and was set aside
        // as resume.replaced, and the game booted from the last in-game save (a Thor waking with the game on both screens,
        // 1.7.0: an hour of play gone from the game).
        if (pendingSuspend == null) sleptTo?.let { pendingSuspend = it } ?: run { running = false }
        nudgeSleep()
    }

    /** Hard stop, no state written. */
    fun stop() {
        running = false
        nudgeSleep()
        thread?.join(STOP_WAIT_MS)
        if (thread?.isAlive != true) thread = null
    }

    /** Save to [target] on the next frame boundary, then stop the loop. */
    fun stopWithSuspend(target: File) {
        if (!running) return
        pendingSuspend = target
        nudgeSleep()
        // A [sleep] just before that the loop never answered has had its wait: a second whole one held the UI thread past
        // Android's 5 s (Crashlytics: the ANRs here). The loop still writes the state when it gets there, or as it ends
        // ([writeSuspend]; the next one waits for it: [CoreLease]).
        val stuck = System.nanoTime() - sleepGaveUpAt < SLEEP_WAIT_NANOS
        thread?.join(if (stuck) STUCK_STOP_WAIT_MS else STOP_WAIT_MS)
        if (thread?.isAlive != true) thread = null
        running = false
    }

    // --- Sleep: the screen went off. The loop holds between frames with the core up, so waking goes on from the very
    // frame it stopped on: no core restart and no state load, which players saw as the game restarting on every wake
    // (and where a freed frame buffer was read, a crash). The suspend state is still written first, as on a close, in
    // case Android ends the app while the device sleeps.

    /** True while something over the game pauses it (CUSTOMIZE in a game: the wizard covers it). The loop holds as co-op's
     * hold does - no frame, the last picture stays, no sound - while saves, the suspend state, sleep and stop are still served. */
    @Volatile var pausedByMenu = false

    @Volatile private var pendingSleep: File? = null
    /** Where this game's last [sleep] wrote its resume state ([requestStop] writes it there again). */
    @Volatile private var sleptTo: File? = null
    /** The loop is holding for [sleep] until [wake]. */
    @Volatile var sleeping = false
        private set
    private val sleepLock = Object()
    /** The loop is past opening the game (the ROM, its resume state): it answers [sleep] and a stop within a frame. */
    @Volatile private var looping = false
    /** When [sleep] last gave up on a loop that didn't answer. */
    private var sleepGaveUpAt = System.nanoTime() - SLEEP_WAIT_NANOS

    /** UI thread: on the next frame boundary finishes a save in progress, writes [target], then holds. Waits until it
     * does (bounded); false if the loop isn't running or didn't get there - stop it the usual way then. */
    fun sleep(target: File): Boolean {
        if (!running) return false
        // Still opening the game (seconds, off a slow card): no frame boundary to wait for. Stopped the usual way instead,
        // whose own wait is enough for the UI thread (Crashlytics: an ANR here, the two waits one after the other).
        if (!looping) return false
        pendingSleep = target
        sleptTo = target
        val end = System.nanoTime() + SLEEP_WAIT_NANOS
        synchronized(sleepLock) {
            while (!sleeping && running && System.nanoTime() < end) sleepLock.wait(50)
        }
        if (!sleeping) { pendingSleep = null; sleepGaveUpAt = System.nanoTime() }
        return sleeping
    }

    /** The loop's thread, the core up: the state [stopWithSuspend] asked for, a save in progress finished first. False if none was. */
    private fun writeSuspend(): Boolean {
        val target = pendingSuspend ?: return false
        pendingSuspend = null
        finishSave()
        val ok = saveState(target)
        Log.i("pokedaisy", "suspend state save: $ok -> ${target.name}")
        return true
    }

    /** Lets a sleeping loop go on (from the frame it held on). */
    fun wake() = synchronized(sleepLock) {
        sleeping = false
        sleepLock.notifyAll()
    }

    /** A stop wakes a sleeping loop, so it ends (or writes its suspend state first) at once. */
    private fun nudgeSleep() = synchronized(sleepLock) { sleepLock.notifyAll() }

    /** The game's cheats as mGBA .cheats text (CheatFiles.coreText: the enabled ones,
     * "" with the master switch off), loaded before the first frame and again on the
     * next frame boundary whenever it changes. */
    @Volatile private var cheatText = ""
    @Volatile private var cheatsDirty = false
    /** CHEATS > BUILT IN (BuiltInCheats), set with the cheats; run between frames ([builtInSession]). */
    @Volatile var builtInCheats: Set<com.pokedaisy.app.companion.data.BuiltInCheats.Kind> = emptySet()
    private val builtInSession = com.pokedaisy.app.companion.data.BuiltInCheats.Session()

    fun setCheats(text: String) {
        cheatText = text
        cheatsDirty = true
    }

    val gameSession by lazy {
        com.pokedaisy.app.game.GameSession(gameCalls, MgbaCore::pkCallSafe) { where, error ->
            Log.e("pokedaisy", where, error)
        }
    }

    val playback by lazy {
        com.pokedaisy.app.companion.GameRuntime(gameSession, telemetry, preferences, battle, optionPatcher, { true },
            configureField = { fieldGame != WideScreen.OFF }, restoreOptionPatchesOnClose = false,
            applyTint = MgbaCore::pkSetTint)
    }

    val flightCore = object : com.pokedaisy.app.game.FlightCore {
        override fun configureFlight(words: IntArray?) = MgbaCore.pkFlightConfigure(words)
        override fun flightTakeOff() = MgbaCore.pkFlightTakeOff()
        override fun flightLand() = MgbaCore.pkFlightLand()
        override fun setFlightRoute(directions: ByteArray) = MgbaCore.pkFlightRoute(directions)
        override fun setFlightArea(bits: ByteArray?) = MgbaCore.pkFlightArea(bits)
        override val flightAreaTurned get() = MgbaCore.pkFlightAreaTurned()
        override val flightState get() = MgbaCore.pkFlightState()
    }

    val followerCore = object : com.pokedaisy.app.game.FollowerCore {
        override fun setFollower(frames: ByteArray?, palette: ByteArray?) = MgbaCore.pkFollowerSet(frames, palette)
        override fun showFollower(on: Boolean) = MgbaCore.pkFollowerShow(on)
    }

    /** Runs [job] on the emu thread before the next frame; dropped if the game closes first. */
    fun postToEmu(job: () -> Unit) = gameSession.post(job)

    /** Queued field work uses the same delay, busy and safe-call policy on both platforms. */
    fun requestFieldItemJob(inBattle: Boolean, delayFrames: Int = 0, run: (com.pokedaisy.app.companion.data.GameCalls, Boolean) -> Unit) =
        gameSession.requestField(inBattle, delayFrames, run)

    private val gameCalls = object : com.pokedaisy.app.companion.data.GameCalls {
        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = MgbaCore.pkCall(fn, a0, a1, a2, a3)
        override fun call6(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int, a4: Int, a5: Int) =
            MgbaCore.pkCall6(fn, a0, a1, a2, a3, a4, a5)
        override fun read(addr: Long, len: Int) = InProcessReader.readCoreMemory(addr, len)
        override fun write(addr: Long, bytes: ByteArray) = MgbaCore.pkWriteBytes(addr, bytes)
        override fun rom(off: Long, len: Int) = MgbaCore.pkRomRead(off, len)
        override fun gbCallAt(at: Int, fn: Int, a: Int, b: Int, hl: Int) = MgbaCore.pkGbCallAt(at, fn, a, b, hl)
    }

    /** A Game Boy game's field, as its scene says (pk_wide_gb.c's screen match: no text box, menu or battle); a game
     * with no scene (no EXPAND row: the European Yellows, Red / Blue) leaves it to the shared Game Boy field helper's own RAM checks. */
    private val gbOnField get() = wideScene == WideCamera.SCENE_FIELD || wideScene == -1

    fun requestSaveState(slot: Int) { if (CoopGuards.battleActive()) return; pendingSave = slot.coerceIn(SaveStates.SLOT_MIN, SaveStates.SLOT_MAX) }
    /** False while co-op blocks LOAD STATE (slot loads and UNDO LOAD; the launch's resume is never blocked). */
    fun loadAllowed(): Boolean = !coopStatesBlocked

    fun requestLoadState(slot: Int) { pendingLoad = slot.coerceIn(SaveStates.SLOT_MIN, SaveStates.SLOT_MAX) }
    fun requestUndoSave() { if (!CoopGuards.battleActive()) pendingUndoSave = true }   // no state of a co-op battle is ever written
    fun requestUndoLoad() { pendingUndoLoad = true }
    /** Sample delivery runs on the emulator thread between frames. Co-op battles never write a retry state. */
    fun captureRetry(): Boolean = !CoopGuards.battleActive() && slots.captureRetry()

    fun requestRetryLoad() = postToEmu {
        if (refuseLoad(coopStatesBlocked, isResume = false)) {
            onStateResult?.invoke(Hotkeys.Action.LOAD_STATE, -1, false)
        } else slots.loadRetry()
    }

    /** UNDO TURN: the battle back at an earlier turn's menu ([com.pokedaisy.app.companion.GameBattleUndo]). */
    fun requestUndoTurn() = postToEmu {
        if (refuseLoad(coopStatesBlocked, isResume = false)) onStateResult?.invoke(Hotkeys.Action.LOAD_STATE, -1, false)
        else playback.undoTurn()
    }

    fun cycleSlot(delta: Int) {
        val n = (currentSlot + delta).mod(SaveStates.SLOT_MAX - SaveStates.SLOT_MIN + 1)
        currentSlot = n
        onSlotChanged?.invoke(n)
    }

    /** Refresh ticks from the game's GL thread, at most two frames' worth banked ([onVsync]). */
    private val vsyncTicks = java.util.concurrent.Semaphore(0)
    @Volatile private var lastVsyncNanos = 0L
    /** The game screen's refresh period, averaged over recent ticks; 0 = not known yet. */
    @Volatile private var vsyncPeriodNanos = 0.0
    private val refreshFilter = RefreshRateFilter()
    /** The same over every tick since the screen's rate last changed, for the audio's rate: the ticks come when the GL
     * thread wakes, a millisecond or more either side of the refresh, and [vsyncPeriodNanos] carried that into the
     * resampling - the rate swung 47,390 - 48,660 Hz frame to frame on the Thor (SoulGold), a pitch wobble on held
     * notes (#80's "tonal shifts"). Total time over refreshes cancels it out; 0 = not enough ticks yet. */
    @Volatile private var audioPeriodNanos = 0.0
    private val refreshAverage = RefreshAverage()

    /** Application context (optional) for ADPF PerformanceHintManager on API 31+. */
    @Volatile var appContext: android.content.Context? = null
    /** Flipped after loading a savestate so DS per-frame settings are re-synced on the next frame. */
    @Volatile private var dsSettingsDirty = false

    /** Game frames run since the core started - SETTINGS > FPS / CPU counts them per second. */
    @Volatile var framesRun = 0L
        private set

    // FPS / CPU's performance panel (PerformanceOverlay), all cumulative / latest - the reader takes differences.
    /** Time the emu thread spent on frames (the core, audio and the watchers - not waiting), in total. */
    @Volatile var workNanos = 0L
        private set
    /** The longest frame's work since [takeMaxWorkNanos] last ran. */
    private val maxWork = java.util.concurrent.atomic.AtomicLong(0)
    fun takeMaxWorkNanos(): Long = maxWork.getAndSet(0)
    /** The game screen's refresh as measured (Hz, 0 = unknown) and refreshes per frame (0 = timer pacing). */
    val refreshHz: Float get() = vsyncPeriodNanos.let { if (it > 0.0) (1e9 / it).toFloat() else 0f }
    val refreshesPerFrame: Int get() = pacedPerFrame
    /** Why 1x is on the timer: [TIMER_NONE], [TIMER_AUDIO] (underruns kept coming under vsync pacing) or [TIMER_SCREEN]
     * (the screen's ticks don't follow its refresh, [VsyncCheck]), for FPS / CPU's panel. */
    val timerFallback: Int get() = when {
        vsyncUnreliable != null -> TIMER_SCREEN
        audioFallback -> TIMER_AUDIO
        else -> TIMER_NONE
    }
    /** The audio fallback is on (the loop's own flag, for [timerFallback]). */
    @Volatile private var audioFallback = false
    /** The speed the core runs at now (1 = real time, Infinity = uncapped FF). */
    @Volatile var currentSpeed = 1f
        private set
    /** The audio device ran dry this many times since the game started (each one a crackle). */
    @Volatile var audioUnderruns = 0
        private set

    /** The GL thread's refreshes with no new frame and frames never drawn so far (EmulatorView), for the fps log line. */
    @Volatile var drawStatsSource: (() -> Pair<Long, Long>)? = null
    private var fpsRepeats = 0L
    private var fpsUnshown = 0L

    /** The GL thread's late draws so far (EmulatorView.lateFrames), for the fps log line; null = unknown. */
    @Volatile var lateFramesSource: (() -> Long)? = null

    /**
     * Bug reports' frame path (docs/plans/bug-reports.md): running totals of frames shown by the GL thread, then published
     * plain / as EXPAND's window / through DS RESOLUTION's SurfaceTexture, then left out (EmulatorView's counters), plus
     * whether the view takes DS RESOLUTION's frames. Read on the emu thread every two seconds; null = unknown.
     */
    @Volatile var framePathSource: (() -> LongArray)? = null

    /** The picture stopped following the game ([PictureWatch]): the problem and the state dump just logged. Emu thread. */
    @Volatile var onPictureProblem: ((com.pokedaisy.app.diag.PictureWatch.Problem, String) -> Unit)? = null
    /** The game's own code crashed ([MgbaCore.pkGameCrashed]), once a crash: the line just logged. Emu thread. */
    @Volatile var onGameCrashed: ((String) -> Unit)? = null
    private val pictureWatch = com.pokedaisy.app.diag.PictureWatch()
    /** Frames a DS core was asked to draw (pkNdsSetDraw's first argument) since the last `frames` line. Emu thread. */
    private var fpsDrawAsked = 0

    /** Vsync pacing's refreshes per game frame (0 = timer pacing), and refreshes since the last frame. */
    @Volatile private var pacedPerFrame = 0
    @Volatile private var ticksSinceFrame = 0
    /** This game's frames miss the GL thread's wait too often: drawn a refresh later, never waited for (as a DS
     * game's). Latched until the core stops - flipping back and forth would skip / repeat a frame each time. */
    @Volatile private var slowFrames = false
    /** The frames this game puts out are drawn a refresh later, never waited for ([onVsync]): the view queues them (two
     * deep) instead of showing only the newest, so a frame that took longer than a refresh, followed by one that took
     * less, shows both - one each refresh - rather than the last picture twice and then one frame never drawn. */
    val queuesFrames: Boolean get() = nds || slowFrames
    /** A DS game at 1x that can't keep up skips some frames' drawing (DsFrameSkip); emu thread only. */
    private val dsSkip = DsFrameSkip()
    private var dsSkipDrawn = true    // this frame's plan: drawn
    private var dsSkipTimed = false   // this frame's core time goes to dsSkip

    /** The game screen's fastest display mode (Hz, 0 = unknown), for [VsyncCheck]: asked on the GL thread once a second. */
    @Volatile var displayMaxHz: () -> Float = { 0f }

    /** GL thread: the game's screen just refreshed (EmulatorView.onVsync). Returns how long the draw may
     * wait for the frame this refresh starts (~60% of a refresh), or 0 when none is due. */
    fun onVsync(): Long {
        when (vsyncOwner.tick(Thread.currentThread())) {
            VsyncOwner.IGNORED -> return 0L   // an old game view's GL thread, still drawing: its ticks aren't the screen's
            VsyncOwner.TOOK_OVER -> Log.i("pokedaisy", "pacing: a new GL thread ticks; the old one's ticks are left out")
        }
        val now = System.nanoTime()
        val d = now - lastVsyncNanos
        lastVsyncNanos = now
        val unreliable = vsyncCheck.tick(now, displayMaxHz)
        if (unreliable != (vsyncUnreliable != null)) {
            if (unreliable) {
                vsyncUnreliable = vsyncCheck.reason ?: "unreliable"
                Log.w("pokedaisy", "pacing: the screen's ticks don't follow its refresh (${vsyncUnreliable}); the timer paces until they do")
            } else {
                vsyncUnreliable = null
                Log.i("pokedaisy", "pacing: the screen's ticks follow its refresh again; vsync paces (next time ${vsyncCheck.recoverWindows} s to come back)")
            }
        }
        // The refresh period: a dropped refresh (one long tick) and the quick catch-up tick after it aren't periods, a
        // screen that really changed rate (60 <-> 120, 90 <-> 120, down to 30 Hz) is (RefreshRateFilter).
        if (d in RefreshRateFilter.MIN_TICK..RefreshRateFilter.MAX_TICK) {
            vsyncPeriodNanos = refreshFilter.tick(d)
            audioPeriodNanos = refreshAverage.tick(d, vsyncPeriodNanos)
        }
        // At 1x two frames' worth of refreshes banked: one was too few - refreshes arriving unevenly (two close
        // together, then a gap) were dropped, each a game frame never run and its audio missing (GitHub #80).
        // More let the game race after a hiccup (4 were: a visible rush); the audio fill decides now (vsyncPace).
        // Fast-forward keeps one: its groups run on the tick.
        val n = pacedPerFrame
        if (vsyncTicks.availablePermits() < (if (n == 0) 1 else 2 * n)) vsyncTicks.release()
        if (n == 0) return 0L
        if (CoopGuards.held) return 0L   // a hold runs no frame: nothing to wait for, no late draws to count
        // A DS frame takes 4-20 ms on the RP6 / Thor: waited for within ~60% of a refresh, every one past ~10 ms
        // missed it and the last picture showed twice (GitHub #215: 45 of 120 frames late in HeartGold). It's drawn
        // a refresh later instead, never waited for: a frame of latency, and a whole refresh to finish in.
        // So does a game whose frames keep missing the wait (GitHub #63: Radical Red's frames take 5-9 ms on the
        // RP6 with 12-14 ms ones among them; 1-9 of 120 were late, each a stutter and a 57-58 on FPS / CPU).
        if (nds || slowFrames) { ticksSinceFrame++; return 0L }
        return if (++ticksSinceFrame >= n) (vsyncPeriodNanos * 0.6).toLong() else 0L
    }

    /** Refreshes per game frame while the display paces 1x, or 0 for timer pacing. */
    private fun vsyncsPerFrame(): Int {
        val p = vsyncPeriodNanos
        if (p == 0.0 || System.nanoTime() - lastVsyncNanos > 100_000_000L || vsyncUnreliable != null) return 0
        val n = vsyncLock(1e9 / p, lastVsyncLock)
        lastVsyncLock = n
        return n
    }
    /** [vsyncsPerFrame]'s last answer, for [vsyncLock]'s hysteresis. */
    private var lastVsyncLock = 0

    private var videoBuf: ByteBuffer? = null
    private var raFrameFailed = false
    private var vw = 0
    private var vh = 0

    private fun loop(rom: File, save: File, resume: File?) {
        // A little above the default, as the platform's RenderThread (DISPLAY, -4), never URGENT_DISPLAY (-8): native
        // threads made on this one (melonDS's 3D, BananaDS's 2D) inherit it, and on a 4-core device (RK3568) a DS game
        // running flat out mustn't starve the GL thread or the sample decoder.
        runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY) }
        // The last run's queue was cleared when it stopped: a companion sample waiting in it starts over.
        playback.coreStarted()
        onField.value = false
        fieldSeen = false
        playback.fieldChanged(0)
        SaveBackups.snapshot(save)
        playSave = save
        autoStatePlayMs = 0L
        autoStateTickAt = 0L
        backupPlayMs = 0L
        backupTickAt = 0L
        // RetroArch's compressed .srm, unpacked first: mGBA would take it as the flash itself and the game start anew.
        RzipSave.unpackForPlay(save)?.let { why ->
            loadError = why
            gameSession.close()
            running = false
            if (resume != null) onResumeResult?.invoke(false)
            return
        }
        ndsScaleSet = -1
        MgbaCore.pkNdsSetCore(ndsCore)
        MgbaCore.pkNdsSetLanguage(MgbaCore.dsFirmwareLanguage(com.pokedaisy.app.companion.i18n.L10n.language))
        val slotCart = gbaSlot?.open()
        gbaSlotIn = gbaSlot.takeIf { slotCart != null }
        MgbaCore.pkNdsSetSlot2(slotCart?.rom, slotCart?.save)
        if (!MgbaCore.pkInit(rom.absolutePath, save.absolutePath)) {
            loadError = "mGBA could not load ${rom.name}"
            gameSession.close()
            running = false
            if (resume != null) onResumeResult?.invoke(false)
            return
        }
        // A save the core could only open read-only plays, but nothing the game saves reaches the file (Discord, 1.7.1-beta:
        // a save folder picked and filled by hand never changed). Say so at the start instead of letting the progress go.
        if (MgbaCore.pkSaveReadOnly()) {
            startNotice = tr("Can't write the save to {0}", save.parentFile?.name ?: save.path)
            Diagnostics.note(Log.WARN, Diagnostics.TAG, "save opened read-only: ${save.name} (folder ${if (save.parentFile?.canWrite() == true) "writable" else "not writable"})")
        }
        vw = MgbaCore.pkVideoWidth()
        vh = MgbaCore.pkVideoHeight()
        videoBuf = MgbaCore.pkVideoBuffer()
        // The core starts with no follower and no tint (pk_wide_extras_reset): so do what this engine last sent.
        playback.follower?.reset()
        ride.reset()
        gbFollowerSent = null
        gbFollowerShown = false
        battleMenuHideSent = -1
        playback.resetTint()
        playback.flight?.reset()
        // The field read too: the last core's pkDeinit cleared it (pk_field_configure(0)), and a cache left from that
        // core kept this one unconfigured - AUTO-RUN, RUN INDOORS and WILD ENCOUNTERS dead after HOME and back (#1374).
        fieldApplied = -1
        wildApplied = -1L
        endDsHold()
        onCoreReady?.invoke(vw, vh)

        // A state carries the save as it was when it was made, and loading it writes
        // that copy over the save file. So resume only if the file still holds that
        // save: if it was changed since (another emulator, a save copied in, the saves
        // folder moved), the file wins and the game boots from it.
        var resumed: File? = null
        val dsCore = MgbaCore.pkNdsCore()
        if (resume != null && resume.isFile && resume.length() > 0) {
            val automatic = stateResume(rejected = { source, verdict ->
                if (verdict == MgbaCore.STATE_OTHER_CORE) {
                    // The core that made it (its magic word): with three cores, "the other one" isn't enough.
                    val other = SaveStates.stateCore(File(source.toString()))
                    states.files.moveState(source, SaveStates.parkedResume(File(source.toString()), other).toOkioPath())
                    startNotice = tr("This game was left on the other DS core, so it started from the save file")
                } else {
                    states.files.moveState(source, states.files.directory / "resume.replaced")
                    if (verdict == 0) startNotice = tr("Your save changed since you last played here, so the game started from the save file")
                }
                Log.w("pokedaisy", "resume skipped: save-match verdict $verdict")
            })
            if (automatic.restore(resume.toOkioPath())) {
                resumed = resume
                // Achievement initialization below still reads the progress sidecar after consuming the state.
                resume.delete()
                SnapshotCache.fileFor(resume.toOkioPath()).delete()
            }
            onResumeResult?.invoke(resumed != null)
        }
        // The game's set loads after the resume (it needs the server), so the
        // resumed progress is handed over to be put back once it has.
        runCatching { RetroAchievements.onCoreStarted(rom, resumedFrom = resumed) }
            .onFailure { Log.e("pokedaisy", "achievements start failed", it) }
        // After the resume (a state never carries cheats) and before the first frame.
        // The save was backed up above, before any cheat could touch it.
        applyCheats()
        gameOptions.coreStarted()
        gameOptions.tick()
        // A pin never outlives the core it was put into (a restart, another ROM, a resume): the player pins again.
        playerLook.pin?.let(::endPin)
        gbPin?.let { p -> gbPin = null; gameOptions.setWildPin(null); runCatching { onWildPinEnded?.invoke(p) } }
        gbPinRunner.select(null); gbPinRunner.reset()
        dsPin?.let(::endDsPin)
        dsPinSent = null
        dsPinPaused = false
        pinWasBattling = false
        pinBattleHold = false
        if (gba) playerLook.service(force = true)

        val sampleRate = MgbaCore.pkSampleRate()
        // Out of audio resources (or a device mid-reroute) mustn't take the process down:
        // the game runs without sound instead.
        val track: AudioTrack? = runCatching { buildAudioTrack(sampleRate).also { it.play() } }
            .onFailure { Log.e("pokedaisy", "audio track failed", it) }
            .getOrNull()

        // SOUND > GAME VOLUME / MUTE GAME (GameVolume): the track's own gain, under the device's volume. Set here and
        // whenever it changes below; the writes (and so 1x's pacing) go on as before.
        val trackGain = GameVolume.gain
        runCatching { track?.setVolume(trackGain) }
        slowFrames = false
        audioFallback = false
        pictureWatch.reset()
        // ADPF (Android 12+, FrameHint.kt): made here, after every early return, and closed in the finally below.
        val hint = FrameHints.forThisThread(appContext, (1_000_000_000.0 / if (nds) NDS_FPS else GBA_FPS).toLong())
        val run = GameRun(sampleRate, track, trackGain, hint)
        looping = true
        try {
            while (running) {
                if (!run.beforeFrame()) continue
                run.runCore()
                run.afterCore()
                run.watchScreens()
                run.fieldStep()
                run.musicStep()
                run.pacingMode()
                run.writeAudio()
                run.frameStats()
                run.pace()
            }
            // Told to stop with the resume state still owed: [stopWithSuspend]'s wait ran out while the game was opening
            // (its last resume state read and deleted by then) or in a long frame. Without it the player was back at the
            // last in-game save.
            writeSuspend()
        } catch (t: Throwable) {
            Log.e("pokedaisy", "emu loop crashed", t)
            loadError = t.message ?: t.toString()
        } finally {
            // A loop that died mid-game mustn't look alive, or leave a suspend for the next start.
            running = false
            GpuClocks.want(false)
            gameSession.close()
            onField.value = false
            playback.fieldChanged(0)
            pacedPerFrame = 0   // no frames are coming: the GL thread mustn't wait for one
            pendingSuspend = null
            runCatching { track?.stop() }
            runCatching { track?.release() }
            run.tap.close()
            // The STEADY clip is only told when it changes, and the next loop starts with none: silence it here, or a
            // RESTART GAME (or another ROM) kept the old song playing over the new one.
            runCatching { onFfMusicChanged?.invoke(null) }
            if (nds) runCatching { MgbaCore.pkNdsMusicStop() }
            achievementsAtStop = RetroAchievements.state.value
            runCatching { RetroAchievements.onCoreStopping() }
            // The GL thread lets go of the frame buffer before pkDeinit frees it.
            endDsHold()
            runCatching { onCoreStopping?.invoke() }.onFailure { Log.e("pokedaisy", "core stopping hook failed", it) }
            videoBuf = null
            runCatching { finishSave() }
            MgbaCore.pkDeinit()
            com.pokedaisy.app.companion.LivePosition.clear()
            runCatching { RetroAchievements.onCoreStopped() }
            // A pin and its pause end with the core: the next game (a GB / DS one never services the pin) starts unpaused.
            playerLook.pin?.let(::endPin)
            gbPin?.let { p -> gbPin = null; gameOptions.setWildPin(null); runCatching { onWildPinEnded?.invoke(p) } }
            gbPinRunner.select(null); gbPinRunner.reset()
            dsPin?.let(::endDsPin)
            dsPinSent = null
            dsPinPaused = false
            pinInstalled = false
            pinBattleHold = false
            syncWildPinAchievements()
            runCatching { onSaveSettled?.invoke(true) }
            runCatching { hint?.close() }
        }
    }

    /**
     * One game's run of [loop]: its frame-to-frame state and a method per stage of a frame. ART compiles no method over
     * 10,000 dex code units (CompilerOptions' huge-method threshold, at install and in the JIT): 1.6.0's loop in one
     * method was 7,784 in the release and 18,500 in a debuggable build, where every frame then ran in the interpreter
     * ("Method exceeds compiler instruction limit" in logcat every ~0.35 s). Keep each method well under that
     * (`scripts/check_dex_methods.py`); a new stage of the frame is a new method.
     */
    private inner class GameRun(
        val sampleRate: Int,
        val track: AudioTrack?,
        initialGain: Float,
        private val hint: FrameHint?,
    ) {
        var trackGain = initialGain

        val scratch = ShortArray(4096)
        val tap = AudioTap()
        // The timer's frame: 1/60 s, a hair shorter than the GBA's (59.73) or DS's (59.83), so at 1x the audio buffer
        // fills and the blocking write (the audio clock) paces the frames ([audioBlocked]); at the game's exact rate the
        // two clocks' drift could leave the buffer to run dry with nothing to pace it back.
        val frameNanos = 1_000_000_000L / 60L
        /** This frame's audio write blocked (1x, timer pacing): it paced the frame to the audio clock. */
        var audioBlocked = false
        /** How long that write blocked: not the frame's own work (ADPF's report leaves it out). */
        var audioBlockedNanos = 0L
        var rewindingSent = false
        var dsKeepStartMenuSent: Boolean? = null
        var ndsCpuBoostSent: Boolean? = null
        var ndsSmoothSent: Boolean? = null
        var ndsBattleZoomSent = -1
        var dsExpShareModeSent = -1
        var dsExpShareMaskSent = -1
        var dsLevelCapSent = -1
        var dsAlwaysCatchSent: Boolean? = null
        var dsLowHpQuietSent: Boolean? = null
        var dsEasyFishingSent: Boolean? = null
        var dsFieldPoisonQuietSent: Boolean? = null
        var dsHmFreeSent: Boolean? = null
        var next = System.nanoTime()
        var fpsFrames = 0
        var fpsSince = System.nanoTime()
        var fpsWork = 0L
        var fpsMaxWork = 0L
        // The companion's samples inside that work (onSample: the whole read + decode, on this thread): count, total, worst.
        var fpsSamples = 0
        // Audio over the same window (vsync pacing): frames the core made, frames the track took, how far it played.
        var fpsAudioMade = 0L
        var fpsAudioTaken = 0L
        var fpsPlayedAt = -1L
        var fpsSampleWork = 0L
        var fpsMaxSample = 0L
        var wasHeld = false
        var fpsLate = -1L
        var slowWindows = 0
        var prevSpeed = 1f
        var paused = false
        val cadence = com.pokedaisy.app.companion.TelemetryCadence()
        val ffClipNotice = SteadyClipNotice()
        val steady = SteadyMusic(ffMusicCache, android.os.SystemClock::elapsedRealtime)
        // SPED-UP: the core's audio averaged down to real time (a box
        // filter, so it's the game's own sound pitched and tempo'd up).
        val spedUpOut = ShortArray(scratch.size)
        // A DS game's STEADY (nds/pk_nds_music.h): a copy of the game, its ARM9 stopped, playing on at 1x by itself -
        // started when FF comes on and again for each new song (a few frames on, once the sound driver has it); its
        // audio goes out instead of the game's. Off for the run if a copy ever fails to start (SPED-UP stands in).
        var dsMusicOn = false
        var dsMusicOk = true
        var dsMusicBgm = -1
        var dsMusicWait = -1   // game frames since a copy became due (-1: none due)
        var dsMusicState = -1  // pkNdsBgmState when the copy was taken (-1: taken unsettled, after the longest wait)
        var dsStateSeen = -1   // pkNdsBgmState last frame, and the frames it has held
        var dsStateFrames = 0
        val dsMusicOut = ShortArray(4096)
        var dsMusicFrames = 0   // audio frames the copy wrote since the last fps log line
        var dsMusicPos = 0      // the copy's last frame of audio not written yet: dsMusicOut[pos, pos + left)
        var dsMusicLeft = 0
        var dsMusicPeak = 0     // the loudest sample the copy wrote since the last fps line (the log's peak=)
        var gamePeak = 0        // the loudest of the game's own since then (gamePeak=)
        var decimPhase = 0f
        var decimL = 0
        var decimR = 0
        var decimN = 0
        var measuredSpeed = 4f // uncapped FF's real rate, from the fps log below
        // Vsync pacing (see the class comment): the device buffer's size, and what's been
        // written to it since it started or was flushed (every write counts) - minus its play head, what's still queued.
        val bufferFrames = track?.bufferSizeInFrames ?: 0
        var framesWritten = 0L
        var underruns = track?.underrunCount ?: 0
        var vsyncMode = false
        // The track's buffer is used to half until vsync pacing takes 1x (and in FF): the first frames of every launch
        // run on blocking writes (no refresh reported yet), which filled it to the top, and pacing then took ~30 s to
        // wear a full buffer down to its half-full target, holding every frame and the music 0.5% flat meanwhile.
        var trackHalf = false
        // The same after a flush (FF with a STEADY clip, sleep): a stopped track only plays again once its buffer is as
        // full as its start threshold - all of it - so until its head moves again it's held to half too.
        var trackStarted = false
        var vsyncSeen = false
        // Audio queued after this frame's write (vsync pacing only): picks how the next frame is paced. Null on a
        // frame that wrote none (the game's audio paused for a STEADY clip, say): it paces on the tick alone - a
        // stale "low" once ran SMART's 1x menus at up to 3x while the clip played.
        var queuedAfter: Int? = null
        var lastQueued = -1
        // The audio left after this frame ran low and is being made up again ([AudioReserve]): frames run at once, and a
        // DS game's skip some of their drawing meanwhile.
        val reserve = AudioReserve()
        var catchUpRun = 0
        var frameStartedAt = 0L   // vsync pacing only: when the last frame was let go (holdNanos)
        // Underruns while vsync paces, counted once it has settled; too many and this run goes back to the timer.
        var trouble = AudioTroubleWatch()
        var vsyncFallback = false
        // The audio fallback isn't for the whole run (1.5.0's was: one bad stretch left a game choppy until it was
        // closed): vsync pacing is tried again after [AUDIO_RETRY_NANOS], twice as long after each time it gives up.
        var audioRetryAt = 0L
        var audioRetryNanos = AUDIO_RETRY_NANOS
        var vsyncSettledAt = 0L
        // A game's first seconds aren't counted toward the fallback: a DS game boots with frames of up to ~300 ms while its
        // frame skip finds its level, and 1.6.0 gave HeartGold on the Thor 60 s of the timer 3 s in (9 underruns of boot).
        val runSettledAt = System.nanoTime() + RUN_SETTLE_NANOS
        // For the fps log line: audio a full buffer cut off, frames run at once / held back.
        var fpsDropped = 0
        var fpsCatchUps = 0
        var fpsHolds = 0
        // ... and the timer's blocking writes: how many, their total and longest wait (a device whose audio takes
        // writes in big chunks holds the loop for several frames, then it runs them back to back: GitHub #350).
        var fpsBlocks = 0
        var fpsBlockSum = 0L
        var fpsBlockMax = 0L
        // Fast-forward at a whole number of game frames per refresh (2x / 3x / 4x on 60 Hz): the group of frames
        // for this refresh, run back to back on its tick, the last one drawn. Timer-paced frames with EXPAND's
        // window drawn every 12 ms gave the 60 Hz screen steps of 3, 3, 5 game frames: a judder RetroArch hasn't.
        var ffPerTick = 0
        var ffGroup = 0
        // The group's size this device keeps up with (FfGroupFit: a DS walking HeartGold's 3D at 4x didn't), and when it began.
        val ffFit = FfGroupFit()
        var ffGroupStart = 0L
        var rewindApplied = -1   // pkInit dropped any buffer: set it again for this core
        var wideApplied = WideScreen.OFF   // pkInit starts with WIDE off
        var wideFaultReported = false
        var lastWideDraw = 0L
        var frame = 0L
        // Read across a frame's stages (were the loop's locals).
        var frameStart = 0L
        var rewinding = false
        val frameWork get() = if (rewinding) GameSession.FrameWork.REWINDING else GameSession.FrameWork.ADVANCING
        var probeOnly = false
        var frameCoop: CoopFrameHook? = null
        var speed = 1f
        var wantPaused = false
        /** The core leaves its music out (FF SOUNDS): told only when it changes. */
        var effectsOnly = false
        var perFrame = 0
        var dsBattleExitPollPending = false

        /** Before the core runs: holds, rewind, EXPAND's camera, the keys, DS drawing. False = no frame this time round. */
        fun beforeFrame(): Boolean {
            frameStart = System.nanoTime()
            if (rewindHold.active && !canRewind) rewindHold.revoke()
            if (loopAction(coopStartupPending || CoopGuards.held || pausedByMenu, !running, pendingSave >= 0) != LoopAction.RUN) {
                wasHeld = true
                GpuClocks.want(false)   // no frames, so no GPU waits: the GPU may sleep again
                // Co-op holds the game: no frame, the last picture stays; saves, suspend, sleep and stop still served.
                gameAudioPaused = true
                if (!paused) { paused = true; runCatching { track?.pause(); track?.flush() }; framesWritten = 0L }
                coopBattles?.beforeFrame(input.mask)   // CO-OP BATTLES: its timers and link waits tick while no frame runs
                coopLock?.onFrame()
                stepSharedSpeed()
                servicePending(GameSession.FrameWork.HELD)
                if (sleeping) synchronized(sleepLock) {
                    while (sleeping && running && pendingSuspend == null) sleepLock.wait(SLEEP_POLL_MS)
                    sleeping = false
                    ffClipNotice.forget()   // STEADY's player was released meanwhile (see the wake below)
                } else Thread.sleep(16)
                next = System.nanoTime()
                return false
            }
            if (wasHeld) {
                // The hold's refreshes were never waited for: the first window after it counts no late draws.
                wasHeld = false
                fpsLate = -1L; slowWindows = 0; ticksSinceFrame = 0
                vsyncSettledAt = System.nanoTime() + VSYNC_SETTLE_NANOS
                vsyncTicks.drainPermits()
            }
            battleInput.tick()
            if (nds && !dsHeld) ndsTaps.tick()
            syncBattleInputBusy()
            // No ring while a co-op battle runs: it would fill with the other game's frames.
            val rewindWanted = if (coopStatesBlocked) 0 else rewindEntries
            if (rewindWanted != rewindApplied) {
                MgbaCore.pkSetRewind(rewindWanted)
                rewindApplied = rewindWanted
            }
            probeOnly = wideGame == WideScreen.OFF && gbSceneGame != WideScreen.OFF
            val wideWanted = if (probeOnly) gbSceneGame else wideGame
            if (wideWanted != wideApplied) {
                MgbaCore.pkWideConfigure(wideWanted)
                wideApplied = wideWanted
                wideCamera?.reset()
            }
            val camera = wideCamera
            if (probeOnly) {
                MgbaCore.pkWideSetView(0, 0, 0, 0)   // nothing drawn: the native side only works out the scene
                // Every frame read: a "don't draw" left over from EXPAND's fast-forward (turned off since) would skip the
                // probe for good and freeze its scene.
                MgbaCore.pkWideSetDraw(true)
                wideScene = MgbaCore.pkWideScene()
            } else if (wideApplied != WideScreen.OFF && camera != null) {
                // Never worth the game: a camera that throws leaves the plain frame on screen for this run.
                try {
                    // Fast-forward runs several frames per screen refresh: only one of them is ever seen, so only
                    // that one has its window drawn (the rest just keep the RAM after them) - it was most of the CPU.
                    val now = System.nanoTime()
                    val draw = effectiveSpeed() <= 1f || (if (ffPerTick > 0) ffGroup <= 1 else now - lastWideDraw >= WIDE_DRAW_NANOS)
                    if (draw) lastWideDraw = now
                    MgbaCore.pkWideSetDraw(draw)
                    camera.walking = input.mask and DIRECTIONS != 0
                    camera.flightZoom = scenicAirborne
                    camera.flying = flightState != MgbaCore.FLIGHT_IDLE
                    wideScene = MgbaCore.pkWideScene()
                    val win = camera.frame(wideScene, inBattle = MgbaCore.pkWideInBattle(), inMenu = MgbaCore.pkWideInMenu())
                    if (win != null) MgbaCore.pkWideSetView(win.x, win.y, win.w, win.h)
                    else MgbaCore.pkWideSetView(0, 0, 0, 0)
                } catch (t: Throwable) {
                    Log.e("pokedaisy", "WIDE camera failed; zoom off for this run", t)
                    wideCamera = null
                    MgbaCore.pkWideSetView(-WideCamera.MARGIN_FALLBACK, 0, camera.frameW + 2 * WideCamera.MARGIN_FALLBACK, camera.frameH)
                    runCatching { onWideOff?.invoke("camera") }
                }
            }
            rewinding = rewindHold.active && rewindWanted > 0
            // BOSS RETRY keeps the state it took as the battle began: a rewind within the battle doesn't retake it
            // there, and one back past the battle's start is out of battle at the next sample, which clears it.
            if (rewinding) {
                playback.cancelFieldActions()
                // UNDO TURN: a rewind leaves the ring's turns in a timeline that's gone.
                playback.battleUndo.rewound()
            }
            // Sent every frame while held (native clears it by itself: pkSetRewind's / a state load's / pkRewindDrop's
            // pkRewindOff, which a cached "already on" never heard of), and once when let go.
            if (rewinding || rewindingSent) {
                MgbaCore.pkSetRewinding(rewinding)
                rewindingSent = rewinding
            }
            // TURBO A / B: pressed 2 frames, released 2, in game frames - so FF mashes faster too.
            val reset = if (softResetFrames > 0) { softResetFrames--; if (nds) DS_SOFT_RESET_KEYS else SOFT_RESET_KEYS } else 0
            var keys = input.frameMask() or reset or input.tapMask() or (if ((frame++ / 2) % 2 == 0L) input.turboMask else 0)
            // SHINY HUNT: the game's own soft reset buttons wait over a shiny too, like SOFT RESET's.
            val resetKeys = if (nds) DS_SOFT_RESET_KEYS else SOFT_RESET_KEYS
            if (reset == 0 && keys and resetKeys == resetKeys) {
                if (playback.resetHeldForShiny()) {
                    keys = keys and (CoreKey.START or CoreKey.SELECT).inv()
                    if (!resetHeldSaid) { resetHeldSaid = true; onResetHeld?.invoke() }
                }
            } else resetHeldSaid = false
            if (nds && keys and resetKeys == resetKeys && com.pokedaisy.app.companion.data.BoundlessBlack2.softResetCrashes) {
                keys = keys and (CoreKey.START or CoreKey.SELECT).inv()
                softResetFrames = 0
                if (!resetRestartSaid) { resetRestartSaid = true; onResetRestarts?.invoke() }
            } else if (input.mask and resetKeys != resetKeys) resetRestartSaid = false
            // SHINY HUNT's RESETS: the reset buttons going down reach the game, a reset (once a press).
            val resetDown = keys and resetKeys == resetKeys
            if (resetDown && !resetDownSent) playback.gameResetPressed()
            resetDownSent = resetDown
            // AUTO-RUN: B flipped while walking on the player's own field (holding it walks) - never in a script, a
            // battle, a menu screen (B leaves it) or on a bike (the Acro Bike's wheelie is B). Nor with A held: the
            // expansion's DexNav creeps on A (Seaglass & co.), but checks B's run first, so a held B scared the
            // Pokémon off. A while walking does nothing in the other games.
            if (autoRun && (gba || nds)) keys = gameOptions.keys(keys, fieldState, fieldScreen, ownAutoRun)
            else if (gba || nds) playback.tipMoments.movement(keys, fieldState, fieldScreen, ownAutoRun)
            // CO-OP BATTLES (hook null = nothing changes): the hook gives this frame's keys (always the player's own: a joined
            // battle is the game's own link battle); null = the game is held (a joined battle waiting at its start, a stop in flight).
            val coop = coopBattles
            frameCoop = coop
            if (coop != null) {
                val coopKeys = coop.beforeFrame(keys)
                if (coopKeys == null) {
                    // No frame this tick: nothing runs, no new audio.
                    wasHeld = true
                    gameAudioPaused = true
                    if (!paused) { paused = true; runCatching { track?.pause(); track?.flush() }; framesWritten = 0L }
                    servicePending(GameSession.FrameWork.HELD)
                    if (sleeping) synchronized(sleepLock) {
                        while (sleeping && running && pendingSuspend == null) sleepLock.wait(SLEEP_POLL_MS)
                        sleeping = false
                        ffClipNotice.forget()
                    } else Thread.sleep(2)
                    next = System.nanoTime()
                    return false
                }
                keys = coopKeys
            }
            // Behind DS LAYOUT's held pictures the player can't see what a key would do. SOFT RESET's own buttons still go
            // through: a reset asked for during a fade (the boot and intro after the last one are full of them) used to say
            // "Soft reset" and do nothing until it was asked again (Discord, 1.7.2-beta.2).
            if (dsHeld) keys = reset
            val dpad = keys and DPAD_BITS
            stepFrames = when {
                dpad == 0 -> 0
                dpad and lastDpad.inv() != 0 && ffHeld && fieldSeen && !onField.value -> STEP_FRAMES
                else -> (stepFrames - 1).coerceAtLeast(0)
            }
            lastDpad = dpad
            MgbaCore.pkSetKeys(keys)
            if (nds) {
                if (ndsScale != ndsScaleSet) {
                    MgbaCore.pkNdsSetScale(ndsScale)
                    ndsScaleSet = ndsScale
                }
                // Fast-forward on the refresh shows the last frame of each group: the others skip their drawing, and
                // EXPAND's slices (drawn after a frame, for the next) only come before a shown one - drawing them for
                // every frame was two thirds of a DS frame's cost, and at 3x the group outran the refresh (stutter).
                val ff = ffPerTick > 0
                dsSkipDrawn = true
                val drawAsked: Boolean
                if (dsHeld) {
                    // Held: nothing is seen, so most frames skip their drawing (the hold still reads every
                    // DsTransitionHold.DRAW_EVERY-th, to see the next screen lit).
                    val n = dsHold.frames + 1
                    dsSkip.reset()
                    drawAsked = n % DsTransitionHold.DRAW_EVERY == 0
                    MgbaCore.pkNdsSetDraw(drawAsked, (n + 1) % DsTransitionHold.DRAW_EVERY == 0)
                } else if (!ff && effectiveSpeed() == 1f) {
                    // 1x on a device that can't finish its frames in time: some skip their drawing (DsFrameSkip).
                    val (draw, drawNext) = dsSkip.plan(reserve.low)
                    dsSkipDrawn = draw
                    dsSkipTimed = true
                    drawAsked = draw
                    MgbaCore.pkNdsSetDraw(draw, drawNext)
                } else {
                    dsSkip.reset()
                    drawAsked = !ff || ffGroup <= 1
                    MgbaCore.pkNdsSetDraw(drawAsked, !ff || (if (ffGroup > 1) ffGroup <= 2 else ffFit.size <= 1))
                }
                if (drawAsked) fpsDrawAsked++
            }
            return true
        }

        /** The core's frame and what reads its state right after it. */
        fun runCore() {
            if (nds) NdsBottomFrame.syncBeforeFrame()
            val coreStart = System.nanoTime()
            MgbaCore.pkRunFrame()
            val coreEnd = System.nanoTime()
            // Before the frame is shown: the frame a menu transition starts fading on is never seen.
            if (nds) stepDsHold()
            onFrame?.invoke()
            // DS RESOLUTION's GPU path waiting on the GPU every frame: full GPU clocks meanwhile (GpuClocks). After the
            // publish, so a change of the driver's power control never holds up the frame. Only melonDS uses the GPU path.
            if (nds && ndsCore == com.pokedaisy.app.companion.DsCore.CORE_MELONDS) GpuClocks.want(MgbaCore.pkNdsGpuWaits())
            frameCoop?.afterFrame()
            framesRun++
            ticksSinceFrame = 0
            // Achievements never take the game down with them (a pending JNI
            // exception from a callback would otherwise end this loop).
            try {
                // [PD-BP] the running speed tells RaSession to stride its evaluation while fast-forwarding.
                RetroAchievements.onFrame(frameWork, effectiveSpeed())
            } catch (t: Exception) {
                if (!raFrameFailed) Log.e("pokedaisy", "achievements frame failed", t)
                raFrameFailed = true
            }
            // FREE FLIGHT's state after this frame (pk_flight.c ticks inside pkRunFrame): TAKE OFF / LAND, the scenic FLY.
            if (gba) {
                playback.flight?.afterFrame()
            }
            // DsFrameSkip learns from the core's own time (drawn or not), after the frame is out.
            if (dsSkipTimed) {
                val before = dsSkip.skip
                dsSkip.frameDone(coreStart, coreEnd - coreStart, dsSkipDrawn)
                dsSkipTimed = false
                if (dsSkip.skip != before) Log.i("pokedaisy", "DS frame skip: $before -> ${dsSkip.skip} (${dsSkip.describe()})")
            }
        }

        /** Jobs, sleep, EXPAND's fault check and the companion's samples. */
        fun afterCore() {
            servicePending(frameWork)
            if (sleeping) {
                runCatching { track?.pause(); track?.flush() }
                val sleptAt = android.os.SystemClock.elapsedRealtime()
                synchronized(sleepLock) {
                    while (sleeping && running && pendingSuspend == null) sleepLock.wait(SLEEP_POLL_MS)
                    sleeping = false
                }
                Log.i("pokedaisy", "sleep: woke")
                // STEADY's clip: the activity released its player as the screen went off, so it's told again (the
                // lid closed and opened on the Thor left FF silent). The song held meanwhile: its start moves on.
                ffClipNotice.forget()
                steady.holdFor(android.os.SystemClock.elapsedRealtime() - sleptAt)
                if (!paused) runCatching { track?.play() }
                // As after the audio pausing below: flush() put the play head back at 0. And the frames due while
                // it slept are not owed.
                framesWritten = 0L
                trackStarted = false
                vsyncSettledAt = System.nanoTime() + VSYNC_SETTLE_NANOS
                vsyncTicks.drainPermits()
                next = System.nanoTime()
            }
            if (wideApplied != WideScreen.OFF && !wideFaultReported && MgbaCore.pkWideFault() != 0) {
                wideFaultReported = true
                Log.e("pokedaisy", "WIDE switched itself off: signal ${MgbaCore.pkWideFault()} while drawing")
                runCatching { onWideOff?.invoke("fault") }
            }

            val nowMs = android.os.SystemClock.elapsedRealtime()
            // The companion's full sample and the battle state checks, on the schedule iOS keeps too (TelemetryCadence).
            val inBattle = battleInput.gameState != com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
            if (cadence.shouldSample(nowMs, inBattle)) {
                val sampleStart = System.nanoTime()
                runCatching { onSample?.invoke() }
                val took = System.nanoTime() - sampleStart
                fpsSamples++
                fpsSampleWork += took
                if (took > fpsMaxSample) fpsMaxSample = took
            }
            // The player's tile between samples, for the AREA maps to follow (LivePosition: a few bytes every 50 ms).
            runCatching { com.pokedaisy.app.companion.LivePosition.poll(nowMs, com.pokedaisy.app.companion.data.InProcessReader) }
            // AUTO REFILL's count between samples (a sample a second misses a Repel's last steps in fast-forward).
            if (!rewinding) runCatching { playback.autoRefill.poll(nowMs, com.pokedaisy.app.companion.data.InProcessReader) }
            val fieldBattle = nds && (fieldState and MgbaCore.FIELD_BATTLE) != 0
            if (fieldBattle) dsBattleExitPollPending = true
            if (cadence.shouldPollBattle(nowMs, battleInput.holdFrame)) {
                // On DS games where the native field read already knows we are outside battle (and any battle-exit
                // poll has already flushed) and no battle input is active, skip the 15 Hz JNI RAM read in battle.poll().
                val skipDsOverworldPoll = nds &&
                    (fieldState and MgbaCore.FIELD_KNOWN) != 0 &&
                    !fieldBattle && !dsBattleExitPollPending &&
                    battleInput.gameState == com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE &&
                    !battleInput.holdFrame && !battleInput.isBusy && !ndsTaps.busy
                if (!skipDsOverworldPoll) {
                    runCatching { battle.poll() }
                    if (!fieldBattle) dsBattleExitPollPending = false
                    // UNDO TURN: a turn's state as its action menu opens (between frames, never in a co-op battle).
                    if (!rewinding) runCatching { playback.battleUndo.service { !CoopGuards.battleActive() && slots.captureTurn(it) } }
                }
            }
        }

        /** The game's screens (menus, the region map, DS touch / menu flows) and the HUD's field. */
        fun watchScreens() {
            gameSession.observeScreens(gba, nds && fieldState and MgbaCore.FIELD_MENU != 0,
                playerKeys = input.playerMask, nowMs = System.nanoTime() / 1_000_000L)
            mapOpen = gameSession.mapOpen
            menuOpen = gameSession.menuOpen
            menuInUse = gameSession.menuInUse
            regionMapOpen = mapOpen
            battleWaiting = nds && fieldState and MgbaCore.FIELD_BATTLE_INPUT != 0
            if (nds) {
                dsField.observeField(fieldState, dsBattleMenuFloats)
            } else {
                if (dsTouchWanted.value) dsTouchWanted.value = false
                if (dsMenuScreen.value) dsMenuScreen.value = false
                if (dsMenuApp.value) dsMenuApp.value = false
                if (dsTouchBeside.value) dsTouchBeside.value = false
            }
            if (wideApplied == WideScreen.OFF || (wideCamera == null && !probeOnly)) wideScene = -1
            // A bug report's Game Boy field read: the scene each time it changes (NOT NOW and no HUD on the field, beta reports).
            if (!gba && !nds && wideScene != gbSceneLogged) {
                gbSceneLogged = wideScene
                Diagnostics.note(Log.INFO, Diagnostics.TAG, "gb scene $wideScene (EXPAND row ${if (wideApplied == WideScreen.OFF) "none" else if (probeOnly) "probe" else "drawn"})")
            }
            // A text box or the START menu (the field read's TEXT: controls locked, a window up) isn't the field: EXPAND's
            // scene says so by itself, and without EXPAND (ORIGINAL / STRETCH: the HUD sits on the game's own picture,
            // over those windows - GitHub #1208) the field read does. FREE FLIGHT locks the controls too: not while flying.
            val flying = gba && flightState != MgbaCore.FLIGHT_IDLE
            // A window up with the controls free (a START menu that doesn't lock them, Recharged Yellow's) counts too.
            val textUp = fieldState and (MgbaCore.FIELD_TEXT or MgbaCore.FIELD_WINDOW) != 0 && (nds || wideScene == -1) && !flying
            gameSession.observeField(
                if (gba || nds) fieldScreen && !mapOpen && !textUp else wideScene == WideCamera.SCENE_FIELD,
                wideScene, battleInput.gameState, battleInput.holdFrame, flying = flying)
            if (onField.value != gameSession.onField) onField.value = gameSession.onField
            if (gameSession.onField) fieldSeen = true
        }

        /** WILD PIN on a Game Boy game: out on the frame its wild battle starts, or at once where the cart's bytes refused its
         * ROM patch; achievements idle until that battle ends. */
        private fun gbPinFrame() {
            val holding = gbPinRunner.hold
            val game = com.pokedaisy.app.companion.data.activeGame
            val gen1 = if (com.pokedaisy.app.companion.data.GbWildPin.offered(game))
                com.pokedaisy.app.companion.data.GbField.forGame(game) as? com.pokedaisy.app.companion.data.GbField.Gen1 else null
            val ended = gbPinRunner.frame(gameCalls, gen1)
            val pin = gbPin
            val refused = pin?.gb?.rom != null && !gameOptions.dirty && !gameOptions.wildPinApplied
            if (pin != null && (ended != null && ended === pin.gb || refused)) {
                Log.i("pokedaisy", if (refused) "wild pin: the cart refused its slots" else "wild pin: its battle started, the map's slots go back")
                gbPin = null
                gameOptions.setWildPin(null)
                gbPinRunner.select(null)
                runCatching { onWildPinEnded?.invoke(pin) }.onFailure { Log.e("pokedaisy", "wild pin end hook failed", it) }
                syncWildPinAchievements()
            } else if (holding != gbPinRunner.hold) syncWildPinAchievements()
        }

        /** The field read and everything driven from it (scene, look, ride, follower, tint). */
        fun fieldStep() {
            // SCENE SPEEDS / AUTO-RUN / RUN INDOORS / WILD ENCOUNTERS: the field as WIDE's tables read it (or a
            // pending hack's), every frame on a game they know - a few bytes, and SETTINGS learns from it whether
            // BIKE / SURF SPEED can work here.
            if (fieldGame != fieldApplied || wildFlag != wildApplied) {
                MgbaCore.pkFieldConfigure(if (gba) fieldGame else WideScreen.OFF, wildFlag.toInt(), wildEncounters < 100)
                fieldApplied = fieldGame
                wildApplied = wildFlag
                playback.resetFieldMoves()
            }
            if (!gba && !nds && !rewinding) playback.gameBoyFields?.keepEncounters(gameCalls, wildEncounters == 0, gbOnField)
            if (!gba && !nds && !rewinding) gbPinFrame()
            // A DS game holds its own switch in its field read (pk_nds_field.cpp: the map's rates at 0).
            val wildKeep = if (wildFlag != 0L || nds) wildEncounters else 100
            if (nds) {
                if (dsSettingsDirty) {
                    dsSettingsDirty = false
                    dsKeepStartMenuSent = null
                    ndsCpuBoostSent = null
                    ndsSmoothSent = null
                    ndsBattleZoomSent = -1
                    dsExpShareModeSent = -1
                    dsExpShareMaskSent = -1
                    dsLevelCapSent = -1
                    dsAlwaysCatchSent = null
                    dsLowHpQuietSent = null
                    dsEasyFishingSent = null
                    dsFieldPoisonQuietSent = null
                    dsHmFreeSent = null
                    // The field read's pin outlives a core (its statics): taken out, then the current one sent again below.
                    MgbaCore.pkNdsWildPin(IntArray(0))
                    dsPinSent = null
                }
                val keepStart = dsKeepStartMenu
                if (keepStart != dsKeepStartMenuSent) {
                    MgbaCore.pkNdsKeepStartMenu(keepStart)
                    dsKeepStartMenuSent = keepStart
                }
                dsTextTick()
                val boost = ndsCpuBoost
                if (boost != ndsCpuBoostSent) {
                    MgbaCore.pkNdsCpuBoost(boost)
                    ndsCpuBoostSent = boost
                }
                val smooth = ndsSmooth
                if (smooth != ndsSmoothSent) {
                    MgbaCore.pkNdsSmooth(smooth)
                    ndsSmoothSent = smooth
                }
                val battleZoom = ndsBattleZoom
                if (battleZoom != ndsBattleZoomSent) {
                    MgbaCore.pkNdsBattleZoom(battleZoom)
                    ndsBattleZoomSent = battleZoom
                }
                // EXP SHARE (Gen 4 / 5): the native side marks the battle's party and patches FULL EXP's division.
                val expMode = gameOptions.dsExpShareMode
                val expMask = gameOptions.expSharePartyMask
                if (expMode != dsExpShareModeSent || expMask != dsExpShareMaskSent) {
                    MgbaCore.pkNdsExpShare(expMode, expMask)
                    dsExpShareModeSent = expMode
                    dsExpShareMaskSent = expMask
                }
                // LEVEL CAP: the battle's EXP checks, patched natively while its code is loaded.
                val cap = gameOptions.dsLevelCap
                if (cap != dsLevelCapSent) {
                    MgbaCore.pkNdsLevelCap(cap)
                    dsLevelCapSent = cap
                }
                // ALWAYS CATCH (Gen 4 and 5): the battle's catch routine, patched natively while its code is loaded.
                val catchAll = gameOptions.dsAlwaysCatch
                if (catchAll != dsAlwaysCatchSent) {
                    MgbaCore.pkNdsAlwaysCatch(catchAll)
                    dsAlwaysCatchSent = catchAll
                }
                // LOW HP BEEP OFF (Gen 4 / 5): the battle's red-gauge check, patched natively while its code is loaded.
                val quiet = gameOptions.dsLowHpQuiet
                if (quiet != dsLowHpQuietSent) {
                    MgbaCore.pkNdsLowHpQuiet(quiet)
                    dsLowHpQuietSent = quiet
                }
                // EASY FISHING (Gen 4 / 5): the field's bite roll, patched natively while its code is loaded.
                val fish = gameOptions.dsEasyFishing
                if (fish != dsEasyFishingSent) {
                    MgbaCore.pkNdsEasyFishing(fish)
                    dsEasyFishingSent = fish
                }
                // FIELD POISON OFF (Gen 4): the field's poison step, patched natively while its code is loaded.
                val noPoison = gameOptions.dsFieldPoisonQuiet
                if (noPoison != dsFieldPoisonQuietSent) {
                    MgbaCore.pkNdsFieldPoisonQuiet(noPoison)
                    dsFieldPoisonQuietSent = noPoison
                }
                // WILD PIN (Gen 4 / 5): the map's slots in RAM, held by the field read every DS core runs (pk_nds_field_set_wild_pin*).
                val pinNow = dsPin
                if (pinNow !== dsPinSent) {
                    MgbaCore.pkNdsWildPin(pinNow?.toNative() ?: IntArray(0))
                    dsPinSent = pinNow
                }
                // NO HMS NEEDED's hooks: pk_nds_call_hm_free_frame puts them in or takes them out after each frame.
                val hmFree = dsHmFree
                if (hmFree != dsHmFreeSent) {
                    MgbaCore.pkNdsHmFree(hmFree)
                    dsHmFreeSent = hmFree
                }
            }
            fieldState = when {
                nds -> MgbaCore.pkFieldState(false, wildKeep)
                gba && fieldGame != WideScreen.OFF -> gameOptions.fieldState(MgbaCore::pkFieldState, wildKnown = wildFlag != 0L)
                else -> 0
            }
            // The verified roller handles each platform's wild-foe transition.
            shiny.tick()
            // WILD PIN: out on the frame its wild battle starts (the foe is made by then); a trainer's battle keeps it.
            if (gba) {
                val battling = FfMenuWatch.battling || fieldState and MgbaCore.FIELD_BATTLE != 0
                val pin = playerLook.pin
                if (pin != null && com.pokedaisy.app.companion.data.WildPin.endsNow(pinWasBattling, battling) {
                        com.pokedaisy.app.companion.data.activeNativeConfig?.battleTypeFlags?.takeIf { it != 0L }
                            ?.let { InProcessReader.readCoreMemory(it, 4) }?.takeIf { it.size >= 4 }?.let { b -> (b[0].toInt() and 0xFF) or (b[1].toInt() and 0xFF shl 8) or (b[2].toInt() and 0xFF shl 16) or (b[3].toInt() shl 24) }
                    }) {
                    Log.i("pokedaisy", "wild pin: its battle started, the map's slots go back")
                    // Set first: the next service() reports the pin out, and achievements must stay paused through the catch.
                    pinBattleHold = true
                    endPin(pin)
                }
                if (pinBattleHold && pinWasBattling && !battling) {
                    pinBattleHold = false
                    syncWildPinAchievements()
                }
                pinWasBattling = battling
            }
            // WILD PIN on a DS game: the field read ends it as its wild battle starts (or refuses a table not the cart's).
            if (nds) {
                val battling = fieldState and MgbaCore.FIELD_BATTLE != 0
                val pin = dsPinSent
                val installed = pin != null && when (MgbaCore.pkNdsWildPinState()) {
                    DS_PIN_ENDED -> {
                        Log.i("pokedaisy", "wild pin: its battle started, the zone's slots go back")
                        pinBattleHold = true
                        dsPinSent = null   // the field read let it go itself
                        endDsPin(pin)
                        false
                    }
                    DS_PIN_REFUSED -> {
                        Log.w("pokedaisy", "wild pin: the zone's table isn't the cart's, no pin")
                        endDsPin(pin)   // sent out next frame
                        false
                    }
                    DS_PIN_IN -> true
                    else -> false
                }
                if (pinBattleHold && pinWasBattling && !battling) pinBattleHold = false
                pinWasBattling = battling
                val paused = installed || pinBattleHold
                pinInstalled = installed
                if (paused != dsPinPaused) {
                    dsPinPaused = paused
                    syncWildPinAchievements()
                }
            }
            if (!nds) gameOptions.markExp(InProcessReader::readCoreMemory, MgbaCore::pkWriteBytes)
            playback.fieldChanged(fieldState)
            val bike = MgbaCore.FIELD_AVATAR or MgbaCore.FIELD_BIKE
            riding = (fieldState and bike) == bike
            val battleState = battleInput.gameState
            scene = PlaybackPolicy.scene(battleState, menuOpen, mapOpen, FfMenuWatch.battling, fieldState)
            if (gba && fieldScreen && !mapOpen && !FfMenuWatch.battling) playerLook.fieldFrame()
            if (gba) ride.step(fieldScreen && !mapOpen && !FfMenuWatch.battling &&
                battleInput.gameState == com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE, playerLook.ride)
            if (gba) playback.stepFollower()
            if (!gba && !nds) stepGbFollower()
            if (gba) coopLock?.onFrame()
            stepSharedSpeed()
            if (gba) coopPresence?.onFrame(fieldScreen && !mapOpen && !FfMenuWatch.battling &&
                battleInput.gameState == com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE)
            if (!nds) stepBattleMenuHide()
            playback.stepTint()
            logField(effectiveSpeed())
        }

        /** The speed, FF music (STEADY clips, the DS copy) and whether the game's own audio is heard. */
        fun musicStep() {
            speed = effectiveSpeed()
            // FF the player still has on - SMART only holding it at 1x for a menu. The scenic FLY's trip runs sped up too:
            // its music is FF MUSIC's like FF's, not the game's own played fast (Discord, 1.7.0: warped music on an RP3+).
            val ffWanted = requestedSpeed() > 1f || scenicAirborne
            val mode = ffMusicMode
            // The song the game is playing right now (FfMusicKey): read
            // every frame, so a clip starts and stops exactly with it.
            val ffMusicKey = musicSource?.current(InProcessReader)
            steady.observe(ffMusicKey, mode == FfMusicMode.STEADY, ffWanted,
                request = { key -> runCatching { onFfMusicWanted?.invoke(key) } },
                willRender = { key -> ffMusicWillRender?.invoke(key) == true },
                playhead = musicSource?.takeIf { ffMusicKey != null }?.playhead(InProcessReader))
            val desired = steady.clip
            val clip = desired?.loop
            if (ffClipNotice.changed(desired)) onFfMusicChanged?.invoke(desired)
            val awaitingClip = steady.awaitingClip
            // A DS game: no clips, the copy (above). Like a clip it follows the FF the player asked for, so it
            // plays straight through SMART's 1x menus. A menu change at 1x runs at the game's own speed with its own
            // sound ([effectiveSpeed]): the copy never stands in for one.
            val dsBgm = if (nds && dsMusicOk && mode == FfMusicMode.STEADY && ffWanted) MgbaCore.pkNdsBgm() else -1
            if (dsBgm >= 0) {
                // A copy is due when FF comes on and for each new song: taken once the sound driver has the song
                // (a few frames on) and it's settled (pkNdsBgmState: no volume fade runs, and its player isn't
                // paused - a song coming back after a battle is, at 0, for a few frames before it fades in: a copy
                // taken then stayed silent), or after DS_MUSIC_MAX_WAIT_FRAMES whatever. Settled for a few frames:
                // the ARM9 marks a song started a frame or so before its command reaches the ARM7, and a copy
                // taken in between never starts it (Black 2, leaving a Pokemon Center: silent).
                val bgmState = MgbaCore.pkNdsBgmState()
                if (bgmState != dsStateSeen) {
                    dsStateSeen = bgmState
                    dsStateFrames = 0
                } else dsStateFrames++
                val settled = bgmState >= 0 && dsStateFrames >= DS_MUSIC_SETTLE_FRAMES
                if (!dsMusicOn && dsMusicWait < 0) dsMusicWait = DS_MUSIC_SETTLE_FRAMES
                else if (dsMusicOn && dsBgm != dsMusicBgm) {
                    // 0: the game fading its song out before the next (its fades run on the ARM9, stopped in the
                    // copy).
                    if (dsBgm == 0) MgbaCore.pkNdsMusicFade(DS_MUSIC_FADE_FRAMES) else dsMusicWait = 0
                } else if (dsMusicOn && dsMusicWait < 0 && settled && bgmState != dsMusicState) {
                    // Same song, but the game paused, faded or resumed it since the copy (which can't follow): faded
                    // out with it when it's gone silent (before the next song, usually), else copied again as it is.
                    if ((bgmState and 0xFFFF) == 0) MgbaCore.pkNdsMusicFade(DS_MUSIC_FADE_FRAMES)
                    else dsMusicWait = DS_MUSIC_SETTLE_FRAMES
                    dsMusicState = bgmState
                }
                dsMusicBgm = dsBgm
                if (dsMusicWait >= 0 && ++dsMusicWait > DS_MUSIC_SETTLE_FRAMES &&
                    (settled || dsMusicWait > DS_MUSIC_MAX_WAIT_FRAMES)
                ) {
                    dsMusicWait = -1
                    dsMusicState = bgmState
                    dsMusicLeft = 0
                    dsMusicOn = MgbaCore.pkNdsMusicStart()
                    if (dsMusicOn) Log.i("pokedaisy", "FF music: DS copy playing song %d".format(dsBgm))
                    else {
                        dsMusicOk = false
                        Log.w("pokedaisy", "FF music: the DS music copy didn't start; SPED-UP for this run")
                    }
                }
            } else {
                if (dsMusicOn) MgbaCore.pkNdsMusicStop()
                dsMusicOn = false
                dsMusicLeft = 0
                dsMusicBgm = -1
                dsMusicWait = -1
            }
            // Heard at 1x (unless a clip is playing through SMART's 1x); during FF
            // only as SPED-UP (which STEADY falls back to only for a song or ROM it can't
            // render). Slow-mo stays muted.
            val spedUp = speed > 1f && clip == null && !PlaybackPolicy.muteFastAudio(speed, mode) && !awaitingClip && !dsMusicOn
            // FF SOUNDS: the game's own audio plays along with the clip (or its wait), its music channels left out. At
            // SMART's 1x too, where the clip plays on.
            val effects = if (ffSounds && (clip != null || awaitingClip)) musicSource?.effectChannels else null
            if ((effects != null) != effectsOnly) {
                effectsOnly = effects != null
                if (effects != null) MgbaCore.pkGbEffectsOnly(effects.flags, effects.stride, effects.mask, effects.alarm)
                else MgbaCore.pkGbEffectsOnly(0, 0, 0, 0)
            }
            wantPaused = rewinding || battleInput.holdFrame ||
                !((speed == 1f && clip == null) || spedUp || dsMusicOn || effectsOnly && speed >= 1f)
        }

        /** 1x's pacing (vsync or the timer), FF's groups and the track's buffer / volume / pause. */
        fun pacingMode() {
            val track = track   // a local: smart casts inside the lambdas below
            // Refreshes per frame when the display paces 1x; 0 = the timer and blocking audio.
            // A screen whose ticks don't follow its refresh (VsyncCheck, GitHub #350): the timer and blocking writes,
            // like the audio's own fallback - vsync pacing on its made-up rate flipped on and off, 25-60 fps at 1x.
            // Not latched: vsyncsPerFrame() is 0 while the check finds them unreliable, and vsync paces again once
            // it doesn't. The audio fallback tries vsync pacing again once its wait is over.
            if (vsyncFallback && System.nanoTime() >= audioRetryAt) {
                vsyncFallback = false
                audioFallback = false
                trouble = AudioTroubleWatch()
                Log.i("pokedaisy", "audio: trying vsync pacing again")
            }
            perFrame = if (speed == 1f && track != null && bufferFrames > 0 && !vsyncFallback) vsyncsPerFrame() else 0
            pacedPerFrame = perFrame
            val ffPer = ffFramesPerRefresh(speed, vsyncsPerFrame())
            if (ffPer != ffPerTick) {
                ffPerTick = ffPer
                ffFit.reset(ffPer)
                ffGroup = 1   // this frame ends a group: drawn, then the next refresh's tick
                // Timed from the next tick: kept from FF's last run, the first group "took" all the time FF was
                // off (seconds, minutes), the fit dropped to a frame a refresh - 1x - and FF only came back
                // seconds later, longer the longer it had been off; a refresh gap mid-FF did the same.
                ffGroupStart = 0L
                if (ffPer > 0) vsyncTicks.drainPermits()
            }
            if ((perFrame > 0) != vsyncMode) {
                vsyncMode = perFrame > 0
                if (vsyncMode) {
                    vsyncSeen = true
                    vsyncTicks.drainPermits()   // start on the next refresh, not a banked one
                    vsyncSettledAt = System.nanoTime() + VSYNC_SETTLE_NANOS
                    catchUpRun = 0
                    // framesWritten already counts every write since the track started or was flushed. It was set to
                    // "about full" here, but a new track (every launch and resume) starts empty and FF's writes never
                    // block: the guess ran up to twice the buffer (queued=14886 of 7688 on the Thor), held every frame
                    // and pinned the rate control at its lowest - the music 0.5% flat - for 15 - 30 s.
                } else {
                    MgbaCore.pkSetAudioRate(sampleRate.toDouble())
                }
            }
            // The timer fallback keeps the whole buffer: it's there for devices that ran dry. So does a DS game's
            // STEADY copy, which fills it to the top on purpose (a track starts once its buffer is full).
            if (!trackStarted && !paused && track != null) trackStarted = track.playbackHeadPosition != 0
            val half = !vsyncSeen && (!vsyncMode || !trackStarted) && !vsyncFallback && vsyncUnreliable == null && !dsMusicOn
            if (half != trackHalf && track != null) {
                trackHalf = half
                runCatching { track.bufferSizeInFrames = if (half) bufferFrames / 2 else bufferFrames }
            }
            if (GameVolume.gain != trackGain && track != null) {
                trackGain = GameVolume.gain
                runCatching { track.setVolume(trackGain) }
            }
            gameAudioPaused = wantPaused
            if (wantPaused != paused) {
                paused = wantPaused
                if (paused) runCatching { track?.pause(); track?.flush() }
                else runCatching { track?.play() }
                // flush() empties the buffer and puts the play head back at 0.
                framesWritten = 0L
                trackStarted = false
                vsyncSeen = false
                vsyncSettledAt = System.nanoTime() + VSYNC_SETTLE_NANOS
            }
        }

        /** The frame's audio into the track: the DS copy's, 1x's (vsync or blocking) or SPED-UP's. */
        fun writeAudio() {
            val track = track   // a local: smart casts inside the lambdas below
            queuedAfter = null
            audioBlocked = false
            audioBlockedNanos = 0L
            val n = MgbaCore.pkReadAudio(scratch)
            fpsAudioMade += n / 2
            if (BuildConfig.DEBUG && fpsFrames and 63 == 0) tap.arm(audioTapDir)
            // Every 15th sample, in every build: whether there was any sound at all is what a sound report's log has to tell.
            for (i in 0 until n step PEAK_STEP) gamePeak = maxOf(gamePeak, kotlin.math.abs(scratch[i].toInt()))
            // In FF, the game's sounds for the companion's automated battle presses stay silent but the last.
            if (n > 0 && speed > 1f && battleInput.muteGame) java.util.Arrays.fill(scratch, 0, n, 0.toShort())
            if (dsMusicOn && !paused && track != null) {
                // The copy's audio instead of the game's: as many of its frames as keep the buffer full, so it
                // plays at 1x whatever the game's speed (it makes 1/60 s a frame). Full, not half: a track that
                // hasn't started playing yet starts only once its buffer is (its start threshold) - kept half full,
                // one never made a sound.
                val played = track.playbackHeadPosition
                var queued = framesWritten.toInt() - played
                if (queued < 0) queued = 0
                framesWritten = played.toLong() + queued
                // Seen here, so 1x's guard below doesn't take an underrun from FF (a copy starting) for one of its
                // own: it read it as "ran dry" and zeroed the estimate over a full buffer (Black on the Thor: 1x ran
                // ~2.2x after FF, every frame a catch-up, half its audio cut off).
                underruns = track.underrunCount
                // A copy frame runs only once the last one's audio is all written (what didn't fit waits in
                // dsMusicOut): run per game frame instead, the copy ran at the game's speed and its music skipped.
                var runs = 0
                while (queued < bufferFrames) {
                    if (dsMusicLeft == 0) {
                        if (runs++ >= DS_MUSIC_MAX_FRAMES) break
                        dsMusicLeft = MgbaCore.pkNdsMusicRead(dsMusicOut).coerceAtLeast(0)
                        dsMusicPos = 0
                        if (dsMusicLeft == 0) break
                    }
                    val w = track.write(dsMusicOut, dsMusicPos, dsMusicLeft, AudioTrack.WRITE_NON_BLOCKING)
                    if (w <= 0) break
                    tap.frame(dsMusicOut, dsMusicLeft, w, sampleRate.toDouble(), queued, 's', dsMusicPos)
                    for (i in dsMusicPos until dsMusicPos + w step PEAK_STEP) dsMusicPeak = maxOf(dsMusicPeak, kotlin.math.abs(dsMusicOut[i].toInt()))
                    dsMusicPos += w
                    dsMusicLeft -= w
                    framesWritten += w / 2
                    queued += w / 2
                    dsMusicFrames += w / 2
                }
            } else if (n > 0 && !paused && track != null) {
                // (A flat-out hold's own frames are never heard: the copy's music goes out once it's up.)
                if (vsyncMode) {
                    // The play head wraps as an unsigned int; the difference doesn't care.
                    val played = track.playbackHeadPosition
                    var queued = framesWritten.toInt() - played
                    val nowUnderruns = track.underrunCount
                    if (queued < 0 || nowUnderruns != underruns) queued = 0   // ran dry: the guess was off
                    if (nowUnderruns != underruns && System.nanoTime() >= vsyncSettledAt && System.nanoTime() >= runSettledAt &&
                        trouble.record(System.nanoTime())
                    ) {
                        // The device keeps running dry with this screen's pacing: the timer and blocking
                        // writes for a while, as before vsync pacing (1.1.x), then vsync pacing again.
                        vsyncFallback = true
                        audioFallback = true
                        audioRetryAt = System.nanoTime() + audioRetryNanos
                        Log.w("pokedaisy", "audio: underruns keep coming under vsync pacing; timer pacing for %d s".format(audioRetryNanos / 1_000_000_000L))
                        audioRetryNanos = (audioRetryNanos * 2).coerceAtMost(AUDIO_RETRY_MAX_NANOS)
                    }
                    underruns = nowUnderruns
                    // No silence written in: it was the stutter (30-40 ms of it each time the buffer ran low). A
                    // low buffer runs the next frame at once instead (vsyncPace below).
                    framesWritten = played.toLong() + queued
                    // Samples per emulated second so that a frame's worth lasts one frame of the
                    // display's, nudged towards a half-full buffer (dynamic rate control).
                    val fill = queued.toDouble() / bufferFrames
                    val frameHz = 1e9 / ((audioPeriodNanos.takeIf { it > 0.0 } ?: vsyncPeriodNanos) * perFrame)
                    val drc = 1.0 + DRC_MAX * (1.0 - 2.0 * fill).coerceIn(-1.0, 1.0)
                    // The core's own frame rate: a DS makes 59.83 frames a second, not the GBA's 59.73 (0.17% that DRC
                    // otherwise spent a third of its range on, GitHub #215).
                    val rate = sampleRate * (if (nds) NDS_FPS else GBA_FPS) / frameHz * drc
                    MgbaCore.pkSetAudioRate(rate)
                    val w = track.write(scratch, 0, n, AudioTrack.WRITE_NON_BLOCKING)
                    tap.frame(scratch, n, w, rate, queued, 'v')
                    if (w > 0) fpsAudioTaken += w / 2
                    if (w > 0) framesWritten += w / 2
                    if (w in 0 until n) {
                        fpsDropped += (n - w) / 2   // a full buffer cut it short
                        // ... so it's full, whatever the estimate says: one that had gone low stays low
                        // otherwise (the play head and the writes keep step), every frame a catch-up.
                        framesWritten = played.toLong() + track.bufferSizeInFrames
                    }
                    val queuedNow = (framesWritten - played).toInt()
                    queuedAfter = queuedNow
                    lastQueued = queuedNow
                } else if (speed == 1f) {
                    val blockStart = System.nanoTime()
                    val w = track.write(scratch, 0, n)   // blocking → real-time pacing at 1x
                    val blocked = System.nanoTime() - blockStart
                    // Paced by the audio clock only when the write really waited for room: one that returned at once
                    // (room in the buffer after a flush or at the start, or an error such as ERROR_DEAD_OBJECT after
                    // a route change) leaves this frame to the timer, else the game ran unpaced at "1x".
                    if (w > 0 && blocked >= AUDIO_BLOCKED_NANOS) {
                        audioBlocked = true
                        audioBlockedNanos = blocked
                    }
                    fpsBlocks++
                    fpsBlockSum += blocked
                    if (blocked > fpsBlockMax) fpsBlockMax = blocked
                    if (w > 0) framesWritten += w / 2
                    queuedAfter = (framesWritten.toInt() - track.playbackHeadPosition).coerceAtLeast(0).also { lastQueued = it }
                    // The timer's own underruns, not vsync pacing's once it's tried again.
                    underruns = track.underrunCount
                    tap.frame(scratch, n, w, sampleRate.toDouble(), queuedAfter ?: -1, 'b')
                } else {
                    // The speed the game really runs at: a refresh-paced group the device can't fit runs fewer frames.
                    val factor = if (speed.isInfinite()) measuredSpeed else if (ffPerTick > 0) ffFit.size * speed / ffPerTick else speed
                    var m = 0
                    for (i in 0 until n / 2) {
                        decimL += scratch[i * 2]; decimR += scratch[i * 2 + 1]; decimN++
                        decimPhase += 1f
                        if (decimPhase >= factor) {
                            decimPhase -= factor
                            spedUpOut[m++] = (decimL / decimN).toShort()
                            spedUpOut[m++] = (decimR / decimN).toShort()
                            decimL = 0; decimR = 0; decimN = 0
                        }
                    }
                    // Never block: FF mustn't be paced by the audio device.
                    if (m > 0) {
                        val w = track.write(spedUpOut, 0, m, AudioTrack.WRITE_NON_BLOCKING)
                        if (w > 0) framesWritten += w / 2
                    }
                    underruns = track.underrunCount   // FF's own, not 1x's (as the DS copy's above)
                }
            }
        }

        private var pathLast = LongArray(5)
        private var pathRan = 0L

        /**
         * Bug reports' `frames` line, every 120 frames beside the fps line: where this window's frames went between the
         * core and the screen. ran = frames run, drawn = a DS core asked to draw (- elsewhere), then published plain /
         * EXPAND's window / DS RESOLUTION's, left out, and uploaded by the GL thread (shown). The DS white screen
         * (docs/plans/bug-reports.md) is a window where ran keeps going and one of the later ones stops.
         */
        private fun logFramePath(speed: Float) {
            val now = framePathSource?.invoke()
            val ran = framesRun - pathRan
            pathRan = framesRun
            val d = if (now != null && now.size >= 5) LongArray(5) { now[it] - pathLast[it] } else null
            if (now != null && now.size >= 5) pathLast = now.copyOf(5)
            val gpuView = now != null && now.size >= 6 && now[5] != 0L
            Diagnostics.note(Log.INFO, "pokedaisy", "frames ran=%d drawn=%s plain=%s wide=%s gpu=%s left=%s shown=%s speed=%s ffPerTick=%d hold=%b dsHeld=%b gpuView=%b".format(
                ran, if (nds) fpsDrawAsked.toString() else "-",
                d?.get(1) ?: "-", d?.get(2) ?: "-", d?.get(3) ?: "-", d?.get(4) ?: "-", d?.get(0) ?: "-",
                speedTag(speed), ffPerTick, battleInput.holdFrame, dsHeld, gpuView,
            ))
            fpsDrawAsked = 0
        }

        /** [PictureWatch] a few times a second: frames run against frames shown, and whether the picture is one colour. */
        private fun watchPicture() {
            if (watchCrash()) return
            val shown = framePathSource?.invoke()?.getOrNull(0) ?: return
            val buf = videoBuf
            if (nds && buf != null) MgbaCore.pkNdsSyncTop()
            // (A DS menu page may leave its top screen one colour while its touch screen waits: HeartGold's phrase picker,
            // Black 2's party. Nothing is stuck there, yet eight players got the notice and sent a report.)
            val flat = if (buf != null && vw > 0 && vh > 0 && buf.capacity() >= vw * vh * 4 &&
                !(nds && com.pokedaisy.app.diag.PictureWatch.plainTopPage(fieldState)))
                com.pokedaisy.app.diag.PictureWatch.flatColor(vw, vh) { buf.get(it) } else null
            val problem = pictureWatch.sample(System.currentTimeMillis(), framesRun, shown, flat) ?: return
            val dump = pictureDump(problem, flat)
            Diagnostics.note(Log.WARN, Diagnostics.TAG, dump)
            runCatching { onPictureProblem?.invoke(problem, dump) }
        }

        private var crashTold = false

        /** Whether the game's own code has crashed, told once. Its picture may stand still (the field after a freeze) as
         * well as go one colour, so it isn't left to [PictureWatch], whose "stuck picture" it isn't. */
        private fun watchCrash(): Boolean {
            if (MgbaCore.pkGameCrashed() == 0) {
                crashTold = false
                return false
            }
            if (!crashTold) {
                crashTold = true
                val line = "!! the game itself has crashed: ran=$framesRun nds=$nds scene=$scene field=0x%X cheats=${cheatText.isNotEmpty()}".format(fieldState)
                Diagnostics.note(Log.WARN, Diagnostics.TAG, line)
                runCatching { onGameCrashed?.invoke(line) }
            }
            return true
        }

        /** The `!!` line [watchPicture] logs: everything that decides whether a frame reaches the screen. */
        private fun pictureDump(problem: com.pokedaisy.app.diag.PictureWatch.Problem, flat: Int?): String {
            val path = framePathSource?.invoke()
            return buildString {
                append("!! picture ")
                append(if (problem == com.pokedaisy.app.diag.PictureWatch.Problem.FLAT) "one colour (#%06X) for 15 s".format((flat ?: 0) and 0xFFFFFF) else "not shown for 5 s")
                append(" while the game runs: ran=$framesRun")
                if (path != null && path.size >= 5) append(" shown=${path[0]} plain=${path[1]} wide=${path[2]} gpu=${path[3]} left=${path[4]}")
                if (path != null && path.size >= 6) append(" gpuView=${path[5] != 0L}")
                append(" speed=${speedTag(speed)} effective=${speedTag(effectiveSpeed())} requested=${speedTag(requestedSpeed())}")
                append(" ffPerTick=$ffPerTick ffGroup=$ffGroup perFrame=$pacedPerFrame refresh=%.2fHz slowFrames=$slowFrames".format(refreshHz))
                append(" vsyncUnreliable=${vsyncUnreliable ?: "no"} holdFrame=${battleInput.holdFrame} dsHeld=$dsHeld dsHeldFast=$dsHeldFast")
                append(" nds=$nds")
                if (nds) append(" dsCore=${MgbaCore.pkNdsCore()} dsScale=${MgbaCore.pkNdsScale()} presented=${MgbaCore.pkNdsGlPresented()} dsSkip=${dsSkip.skip} fade=0x%X".format(MgbaCore.pkNdsFade()))
                append(" wide=$wideApplied wideScene=$wideScene scene=$scene field=0x%X".format(fieldState))
                append(" video=${vw}x$vh")
                if (gba) append(gbaScreenDump())
                if (nds) runCatching { MgbaCore.pkNdsDescribePicture() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { append(' ').append(it) }
            }
        }

        /** Which of a GBA game's screens the picture stands on: gMain's two callbacks and the step its screen is at, the
         * display control and fade registers, and whether the palette itself is black. A FireRed left on black after a wild
         * battle said only "not the field, not a battle" (PD-RLW26F). */
        private fun gbaScreenDump(): String = runCatching {
            fun u32(a: Long): Int = MgbaCore.pkReadBytes(a, 4)?.takeIf { it.size == 4 }
                ?.let { b -> (0..3).sumOf { (b[it].toInt() and 0xFF) shl (8 * it) } } ?: 0
            val main = com.pokedaisy.app.companion.data.FfMenuWatch.mainAddress
            val colors = MgbaCore.pkReadBytes(0x05000000L, 0x400)?.count { it.toInt() != 0 } ?: -1
            (if (main >= 0) " cb1=%08X cb2=%08X saved=%08X state=%d".format(u32(main), u32(main + 4), u32(main + 8), u32(main + 0x438) and 0xFF) else "") +
                " dispcnt=%04X bld=%04X bldy=%02X paletteBytes=%d".format(u32(0x04000000L) and 0xFFFF, u32(0x04000050L) and 0xFFFF, u32(0x04000054L) and 0x1F, colors)
        }.getOrDefault("")

        /** Work time, the fps log line every 120 frames and [slowFrames]. */
        fun frameStats() {
            val work = System.nanoTime() - frameStart
            // Exclude blocking audio write wait from work / frame time / EMULATION % (blocking waits are logged in block=).
            val activeWork = (work - audioBlockedNanos).coerceAtLeast(0L)
            // ADPF: the frame's own work (not a blocking audio write's wait) against what a frame may take at this
            // speed (FF's frames get a share of the frame time; uncapped, an eighth).
            hint?.report(activeWork,
                if (speed.isInfinite()) frameNanos / 8 else if (speed > 0f) (frameNanos / speed).toLong() else frameNanos)
            workNanos += activeWork
            if (activeWork > maxWork.get()) maxWork.set(activeWork)
            currentSpeed = speed
            if (fpsFrames and 31 == 0) track?.let { t -> runCatching { audioUnderruns = t.underrunCount } }
            fpsWork += activeWork
            if (activeWork > fpsMaxWork) fpsMaxWork = activeWork
            if (++fpsFrames >= 120) {
                val now = System.nanoTime()
                val fps = fpsFrames * 1e9 / (now - fpsSince)
                val late = lateFramesSource?.invoke() ?: -1L
                // Pacing, for a logcat read and the bug reports: the screen's refresh and refreshes per frame (0 = the
                // timer), the GL thread's late draws since the last line, the frames' work (avg / worst ms) and audio
                // underruns; then vsync pacing's audio guard. Every build: release / benchmark pacing is read here.
                Log.i("pokedaisy", ("fps=%.1f (%s) refresh=%.2fHz paced=%s ffPerTick=%s late=%d work=%.1f/%.1fms sample=%d:%.1f/%.1fms underruns=%d " +
                    "catchup=%d hold=%d dropped=%d queued=%d/%d audio=%d/%d/%d%s").format(
                    fps, speedTag(speed), refreshHz, if (slowFrames) "$pacedPerFrame (slow: not waited for)" else "$pacedPerFrame", if (ffPerTick > 0 && ffFit.size != ffPerTick) "${ffFit.size}/$ffPerTick" else "$ffPerTick", if (late < 0 || fpsLate < 0) -1 else late - fpsLate,
                    fpsWork / fpsFrames / 1e6, fpsMaxWork / 1e6,
                    fpsSamples, if (fpsSamples > 0) fpsSampleWork / fpsSamples / 1e6 else 0.0, fpsMaxSample / 1e6, audioUnderruns,
                    fpsCatchUps, fpsHolds, fpsDropped, lastQueued, bufferFrames,
                    fpsAudioMade, fpsAudioTaken,
                    (track?.playbackHeadPosition?.toLong()?.and(0xFFFFFFFFL) ?: 0L).let { p -> if (fpsPlayedAt < 0) -1 else p - fpsPlayedAt },
                    if (vsyncUnreliable != null) " fallback (ticks don't follow the refresh)" else if (vsyncFallback) " fallback (audio)" else "") +
                    " ticks=%.0f/s".format(vsyncCheck.lastRate) +
                    (if (fpsBlocks > 0) " block=%.1f/%.1fms".format(fpsBlockSum / fpsBlocks / 1e6, fpsBlockMax / 1e6) else "") +
                    (drawStatsSource?.invoke()?.let { (r, u) ->
                        val line = " repeats=%d unshown=%d".format(r - fpsRepeats, u - fpsUnshown)
                        fpsRepeats = r; fpsUnshown = u
                        line
                    } ?: "") +
                    if (nds) " dsMusic=%s/%d written=%d peak=%d gamePeak=%d track=%d skip=%d".format(dsMusicOn, dsMusicBgm, dsMusicFrames, dsMusicPeak, gamePeak, track?.playState ?: -1, dsSkip.skip) else " gamePeak=%d".format(gamePeak))
                logFramePath(speed)
                dsMusicPeak = 0
                gamePeak = 0
                dsMusicFrames = 0
                fpsCatchUps = 0
                fpsHolds = 0
                fpsBlocks = 0
                fpsBlockSum = 0L
                fpsBlockMax = 0L
                fpsDropped = 0
                // [slowFrames]: 3+ late draws in two windows of 1x frames (a single one can be the device's hiccup).
                if (!slowFrames && pacedPerFrame > 0 && speed == 1f && fpsLate >= 0 && late - fpsLate >= SLOW_LATE_FRAMES &&
                    ++slowWindows >= SLOW_WINDOWS
                ) {
                    slowFrames = true
                    Log.i("pokedaisy", "pacing: frames keep missing the refresh; drawn a refresh later from now on")
                }
                fpsLate = late
                fpsWork = 0L
                fpsMaxWork = 0L
                fpsSamples = 0
                fpsAudioMade = 0L
                fpsAudioTaken = 0L
                fpsPlayedAt = track?.playbackHeadPosition?.toLong()?.and(0xFFFFFFFFL) ?: -1L
                fpsSampleWork = 0L
                fpsMaxSample = 0L
                if (speed.isInfinite()) measuredSpeed = (fps / 60.0).toFloat().coerceAtLeast(1f)
                fpsFrames = 0
                fpsSince = now
            }
            if (fpsFrames % 30 == 0) watchPicture()
        }

        /** Waits for the next frame: the refresh (1x / FF on the refresh) or the timer. */
        fun pace() {
            val refill = reserve.after(queuedAfter, if (trackHalf) bufferFrames / 2 else bufferFrames, vsyncMode)
            if (vsyncMode) {
                // Wait for the game screen's next refresh(es); if they stop coming (the view
                // went away) the wait times out and the timer takes over from the next frame.
                // The audio left in the buffer can override that (GitHub #80): low = a refresh was missed,
                // run the next frame now (at most two in a row: a device that never fills can't make the
                // game race); high = ahead, drop the banked refreshes and wait for a fresh one.
                val pace = if (refill) VsyncPace.CATCH_UP else queuedAfter?.let { vsyncPace(it, bufferFrames) } ?: VsyncPace.ON_TICK
                val maxWait = (vsyncPeriodNanos * perFrame * 3).toLong()
                val audioCap = queuedAfter?.let { q ->
                    if (bufferFrames > 0 && sampleRate > 0) {
                        val headroom = (q - bufferFrames / 3).coerceAtLeast(0).toLong()
                        (headroom * 1_000_000_000L / sampleRate).coerceAtLeast((vsyncPeriodNanos * perFrame * 1.25).toLong())
                    } else maxWait
                } ?: maxWait
                val wait = minOf(maxWait, audioCap)
                if (pace == VsyncPace.CATCH_UP && catchUpRun < MAX_CATCH_UP) {
                    catchUpRun++
                    fpsCatchUps++
                    vsyncTicks.tryAcquire(perFrame)   // take the refreshes it stands for, if they came
                } else {
                    catchUpRun = 0
                    if (pace == VsyncPace.HOLD) {
                        fpsHolds++
                        vsyncTicks.drainPermits()
                    }
                    runCatching { vsyncTicks.tryAcquire(perFrame, wait, java.util.concurrent.TimeUnit.NANOSECONDS) }
                    if (pace == VsyncPace.HOLD) {
                        // Ahead, and the refresh came sooner than a frame lasts: quicker ticks than the rate they read
                        // as, so no tick is a frame's worth and only the clock can hold the game back.
                        val early = holdNanos(System.nanoTime() - frameStartedAt)
                        if (early > 0L) java.util.concurrent.locks.LockSupport.parkNanos(early)
                    }
                }
                next = System.nanoTime()
                frameStartedAt = next
                prevSpeed = speed
                return
            }

            if (ffPerTick > 0) {
                // Fast-forward on the refresh: the group's frames run as soon as the tick comes, then the
                // next tick (or the timer takes over if the refreshes stop).
                if (--ffGroup <= 0) {
                    // A group that outran its refresh left that refresh nothing new (GitHub #216: HeartGold at 4x
                    // swung between ~2x and 4x, its SPED-UP music short): fewer frames a group until they fit.
                    val groupDone = System.nanoTime()
                    if (ffGroupStart > 0L) ffFit.groupDone(groupDone - ffGroupStart, vsyncPeriodNanos.toLong())
                    val wait = (vsyncPeriodNanos * 3).toLong()
                    runCatching { vsyncTicks.tryAcquire(1, wait, java.util.concurrent.TimeUnit.NANOSECONDS) }
                    ffGroup = ffFit.size
                    ffGroupStart = System.nanoTime()
                }
                next = System.nanoTime()
                prevSpeed = speed
                return
            }

            if (speed.isInfinite()) {
                next = System.nanoTime()                 // uncapped: no wait
                if (fpsFrames and 63 == 0) Thread.yield()
                return
            }

            // A blocking audio write (1x on the timer) only shortens the sleep below: the schedule keeps its 1/60 s steps.
            // Starting over from now after each one ran the frames as fast as the writes allowed, the buffer stayed full
            // and every write blocked ~8 ms; on a 120 Hz screen the frames then missed the GL thread's wait and latched
            // [slowFrames] in a game's first seconds (the Thor, 2026-12-08).

            // The timer alone never made up for a stall: an emptied buffer stayed empty (the game's exact rate gains it
            // ~0.3%, 40 s to a full one), and every hiccup after it was another gap in the sound. The next frame runs at
            // once until it's refilled, two in a row at most as under vsync pacing.
            if (refill && speed == 1f && catchUpRun < MAX_CATCH_UP) {
                catchUpRun++
                fpsCatchUps++
                next = System.nanoTime()
                prevSpeed = speed
                return
            }
            catchUpRun = 0

            val interval = (frameNanos / speed).toLong()
            if (speed != prevSpeed) next = System.nanoTime() + interval else next += interval
            prevSpeed = speed
            val sleep = next - System.nanoTime()
            if (sleep > 0L) {
                // Parked to within PACE_SPIN_NANOS of the frame (again after an early or spurious unpark, so one never
                // turns into a spin of the whole wait), then a spin of at most that: Thread.sleep's whole-ms steps
                // made the timer's frames uneven.
                var left = sleep
                while (left > PACE_SPIN_NANOS) {
                    java.util.concurrent.locks.LockSupport.parkNanos(left - PACE_SPIN_NANOS)
                    if (Thread.interrupted()) break   // a set interrupt flag would make every park return at once
                    left = next - System.nanoTime()
                }
                while (System.nanoTime() < next) { /* at most PACE_SPIN_NANOS */ }
            } else if (sleep < -interval * 4) {
                next = System.nanoTime()
            }
        }
    }

    /** A save the game is in the middle of writing gets to finish before the core stops or a suspend state is taken
     * (MgbaCore.pkFinishSave): a game left mid-save and then swiped away from recents came back with its newer save
     * slot half written. 600 frames is ten seconds of game time; they run unpaced, a fraction of that. */
    private fun finishSave() {
        playback.cancelFieldActions()
        val n = MgbaCore.pkFinishSave(600)
        if (n > 0) Log.i("pokedaisy", "let the game finish its save: $n frames")
        storeGbaSlot()
    }

    /** GBA SLOT: a save the DS game changed goes to the GBA game's file, on this thread - it happens once a migration, on the
     * game's "saving" screen, and nothing may stop the core or take a state between the two saves. */
    private fun storeGbaSlot() {
        val slot = gbaSlotIn ?: return
        val chip = MgbaCore.pkNdsSlot2Save() ?: return
        val stored = slot.store(chip)
        runCatching { onGbaSlotStored?.invoke(stored) }
    }

    /** Loads [cheatText] into the core (emu thread). [PD-BP] achievements keep running while any is in. */
    private fun applyCheats() {
        cheatsDirty = false
        // A DS game: Action Replay DS codes, into melonDS's own engine (cheats.DsCheats).
        val text = if (gba || nds) cheatText else ""
        val n = if (nds) {
            val w = com.pokedaisy.app.cheats.DsCheats.fromText(text)
            MgbaCore.pkNdsCheats(w.words, w.lengths)
        } else MgbaCore.pkCheatsApply(text)
        if (n < 0) Log.w("pokedaisy", "cheats didn't load")
        else if (text.isNotEmpty()) {
            Log.i("pokedaisy", "cheats loaded: $n")
            // Which codes, for a bug report: one made for another version of the game can hang it (never their names: the player's words).
            val codes = text.lineSequence().map { it.trim() }.filter { CHEAT_LINE.matches(it) }.toList()
            Log.i("pokedaisy", "cheat codes: ${codes.take(24).joinToString(", ")}${if (codes.size > 24) " ... (${codes.size})" else ""}")
        }
        runCatching { RetroAchievements.setCheatsActive(n > 0 || builtInCheats.isNotEmpty()) }
    }

    private val optionPatcher = object : com.pokedaisy.app.companion.data.RomOptionPatcher {
        override fun unpatch() = MgbaCore.pkRomUnpatch()
        override fun patch(expectAt: Long, expect: ByteArray, at: Long, value: ByteArray) =
            MgbaCore.pkRomPatch(expectAt, expect, at, value)
    }

    /** WHILE PLAYING: after [SaveBackups.Settings.everyMinutes] of play, the save read here between frames once the
     *  game isn't writing it, and the copy written on a thread of its own (the game never waits on the card). */
    private fun backupWhilePlaying() {
        val settings = SaveBackups.settings
        val save = playSave
        if (settings.everyMinutes <= 0 || !settings.enabled || save == null) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (backupTickAt != 0L) backupPlayMs += (now - backupTickAt).coerceIn(0L, 1000L)
        backupTickAt = now
        if (backupPlayMs < settings.everyMinutes * 60_000L || MgbaCore.pkSaveDirty()) return
        backupPlayMs = 0L
        val bytes = SaveBackups.readForBackup(save, settings) ?: return
        Thread({
            val out = SaveBackups.store(save, bytes, settings = settings)
            Log.i("pokedaisy", "save backup while playing: ${out?.name ?: "unchanged"}")
        }, "pokedaisy-backup").start()
    }

    /** Gold / Silver / Crystal's clock as it is, or null with no save loaded. Emu thread. */
    fun readGen2Clock(): com.pokedaisy.app.companion.data.Gen2Clock.Reading? {
        val count = MgbaCore.pkGbClock().takeIf { it >= 0 } ?: return null
        return com.pokedaisy.app.companion.data.Gen2Clock.start(InProcessReader)
            ?.let { com.pokedaisy.app.companion.data.Gen2Clock.Reading(count, it) }
    }

    /** SET CLOCK ([com.pokedaisy.app.companion.data.Gen2Clock]): the cartridge's clock put on the device's day and time, GAME CLOCK's
     *  pick kept on top. The save file is backed up first, whatever SAVE BACKUPS says, and only the clock after its data
     *  changes, when the game saves next. [pick]: the CLOCK action's instead; an hour or the device's time ends GAME CLOCK's
     *  shift first. [done] runs on the emu thread. */
    fun setGen2Clock(pick: com.pokedaisy.app.companion.data.Gen2Clock.Pick? = null, done: (com.pokedaisy.app.companion.data.Gen2Clock.Result) -> Unit) {
        postToEmu {
            if (MgbaCore.pkSaveDirty()) return@postToEmu setGen2Clock(pick, done)   // the game is writing it: a frame later
            val clock = com.pokedaisy.app.companion.data.Gen2Clock
            val start = readGen2Clock()?.start
            val save = playSave
            // The clock as it is once GAME CLOCK's shift is off, where the pick ends it.
            fun reading(): com.pokedaisy.app.companion.data.Gen2Clock.Reading? {
                if (pick != null && pick !is com.pokedaisy.app.companion.data.Gen2Clock.Pick.Day) {
                    com.pokedaisy.app.companion.data.gameClockShiftSeconds = 0L
                    MgbaCore.pkSetClockOffset(0L)
                }
                return readGen2Clock()
            }
            done(when {
                start == null -> com.pokedaisy.app.companion.data.Gen2Clock.Result.NOT_LOADED
                save != null && save.length() > 0L && !SaveBackups.has(save) -> com.pokedaisy.app.companion.data.Gen2Clock.Result.NO_BACKUP
                reading()?.let { r ->
                    MgbaCore.pkSetGbClock(clock.count(r, pick ?: com.pokedaisy.app.companion.data.Gen2Clock.Pick.Device, com.pokedaisy.app.companion.data.gameNow()))
                } == true ->
                    com.pokedaisy.app.companion.data.Gen2Clock.Result.SET
                else -> com.pokedaisy.app.companion.data.Gen2Clock.Result.NOT_LOADED
            })
        }
    }

    /** AUTO STATE: the resume snapshot, between frames, once [autoStateEveryMs] of play have gone by and the game isn't
     *  writing its save (the snapshot carries the save; a resume checks it against the file). The write keeps the last
     *  good snapshot until the new one is whole (StateFiles.writeState). Not while a battle switch holds the frame. */
    private fun autoState() {
        val every = autoStateEveryMs
        if (every <= 0L) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (autoStateTickAt != 0L) autoStatePlayMs += (now - autoStateTickAt).coerceIn(0L, 1000L)
        autoStateTickAt = now
        if (autoStatePlayMs < every || holdFrame || MgbaCore.pkSaveDirty()) return
        autoStatePlayMs = 0L
        val t0 = System.nanoTime()
        val ok = saveState(states.resumeFile)
        Log.i("pokedaisy", "auto state: $ok in ${(System.nanoTime() - t0) / 1_000_000} ms")
    }

    private fun servicePending(work: GameSession.FrameWork) {
        gameSession.servicePending(work, gba, { gbOnField }) {
            if (cheatsDirty) applyCheats()
            playback.serviceFramePatches(CoopGuards.battleActive(), { gba && playerLook.service() }) {
                coopLock?.requestReinstall()
            }
        }
        // CLOUD SYNC's copy while the game runs: between frames, and only when the game isn't writing its save.
        val every = saveSettledEveryMs
        if (every > 0 && onSaveSettled != null) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (saveSettledAt == 0L) saveSettledAt = now
            if (now - saveSettledAt >= every && !MgbaCore.pkSaveDirty()) {
                saveSettledAt = now
                runCatching { onSaveSettled?.invoke(false) }
            }
        }
        backupWhilePlaying()
        if (gbaSlotIn != null && ++gbaSlotTick >= 30) { gbaSlotTick = 0; storeGbaSlot() }
        autoState()
        // CHEATS > BUILT IN: between frames, a GBA game the companion maps (its battle by gMain.inBattle, FfMenuWatch), or a
        // Gen 5 / Gen 4 DS game (its battle read from the running proc / the field's child app, BuiltInCheats.stepGen5 / stepGen4).
        val builtIn = builtInCheats
        if (gba && builtIn.isNotEmpty()) com.pokedaisy.app.companion.data.activeNativeConfig?.let { cfg ->
            builtInSession.step(cfg, builtIn, com.pokedaisy.app.companion.data.FfMenuWatch.battling,
                { a, n -> MgbaCore.pkReadBytes(a, n) }, { a, b -> MgbaCore.pkWriteBytes(a, b) })
        } else if (nds && builtIn.isNotEmpty()) {
            val game = com.pokedaisy.app.companion.data.activeGame
            val gen5 = com.pokedaisy.app.companion.data.gen5ConfigFor(game)
            val read = { a: Long, n: Int -> MgbaCore.pkReadBytes(a, n) }
            val write = { a: Long, b: ByteArray -> MgbaCore.pkWriteBytes(a, b) }
            if (gen5 != null) builtInSession.stepGen5(gen5, builtIn, read, write)
            else com.pokedaisy.app.companion.data.gen4ConfigFor(game)?.let { builtInSession.stepGen4(it, builtIn, read, write) }
        }
        if (writeSuspend()) {
            running = false
            return
        }
        pendingSleep?.let { target ->
            pendingSleep = null
            finishSave()
            val ok = saveState(target)
            Log.i("pokedaisy", "sleep: state save $ok -> ${target.name}, holding")
            runCatching { onSaveSettled?.invoke(false) }
            synchronized(sleepLock) {
                sleeping = true
                sleepLock.notifyAll()
            }
            return
        }
        val save = pendingSave
        if (save >= 0) { pendingSave = -1; slots.requestSave(save) }
        val load = pendingLoad
        if (load >= 0) {
            pendingLoad = -1
            // SHINY HUNT's guard: a shiny on screen isn't loaded over by a slip of the button.
            if (playback.loadHeldForShiny() || refuseLoad(coopStatesBlocked, isResume = false)) {
                onStateResult?.invoke(Hotkeys.Action.LOAD_STATE, load, false)
            } else slots.requestLoad(load)
        }
        if (pendingUndoSave) { pendingUndoSave = false; slots.select(currentSlot); slots.requestUndoSave() }
        if (pendingUndoLoad) {
            pendingUndoLoad = false
            if (refuseLoad(coopStatesBlocked, isResume = false)) {
                onStateResult?.invoke(Hotkeys.Action.UNDO_LOAD, currentSlot, false)
            } else { slots.select(currentSlot); slots.requestUndoLoad() }
        }
    }

    /** Called only between frames. The common controller owns slot transactions and undo snapshots. */
    private val slots by lazy { playback.bindStates {
        com.pokedaisy.app.companion.StateSlotController(states.files, onCore = { it() },
            write = ::writeCoreState,
            read = ::readManualState,
            beforeLoad = {}, thumbnail = ::stateThumbnail, snapshot = ::stateSnapshot,
            loaded = { source ->
                playback.afterStateLoad(
                    restoreProgress = { RetroAchievements.afterLoadState(File(source.toString())) },
                    // The state may hold another PLAYER LOOK's palettes.
                    settleAppearance = { if (gba) playerLook.settle() },
                    retryAlreadyReset = true,
                )
            },
            selected = { currentSlot = it }, completed = { action, index, ok -> onStateResult?.invoke(action, index, ok) },
            // UNDO TURN loads only a turn whose save is the file's: the state never writes an older save back.
            matchesSave = { MgbaCore.pkStateMatchesSave(File(it.toString()).absolutePath) != 0 })
    } }

    fun stateSlotList() = slots.list()
    /** Between frames while the game runs (a save to the slot can't be half way); with no loop to post to (the game
     * closed or not started yet), the files go at once - a post there would be dropped and the slot stay. */
    fun requestDeleteState(slot: Int) {
        if (running) postToEmu { slots.requestDelete(slot) }
        else if (slot in SaveStates.SLOT_MIN..SaveStates.SLOT_MAX) runCatching { states.files.deleteSlot(slot) }
    }

    private fun stateSnapshot(): ByteArray? = runCatching {
        telemetry.refresh()
        telemetry.forState()?.takeIf { it.hasData && !it.unsupported }?.let(SnapshotCache::encode)
    }.getOrNull()

    /** Only the native state bytes and Android achievement capture remain platform work. */
    private fun writeCoreState(target: okio.Path): Boolean {
        playback.cancelFieldActions()
        val ok = MgbaCore.pkSaveState(target.toString())
        if (ok) RetroAchievements.afterSaveState(File(target.toString()))
        return ok
    }

    private fun stateResume(rejected: ((okio.Path, Int) -> Unit)? = null) =
        com.pokedaisy.app.companion.data.StateResume(states.files, write = ::writeCoreState,
            read = { MgbaCore.pkLoadState(it.toString()) },
            matchesSave = { MgbaCore.pkStateMatchesSave(it.toString()) }, snapshot = ::stateSnapshot,
            rejected = rejected, crashed = {
                MgbaCore.pkGameCrashed().also { if (it != 0) Log.w("pokedaisy", "the game has crashed ($it): no resume state of it") }
            })

    private fun saveState(target: File): Boolean = if (target == states.resumeFile) stateResume().save()
        else states.files.writeState(target.toOkioPath(), ::writeCoreState, snapshot = stateSnapshot())

    private fun readManualState(source: okio.Path): Boolean {
        rewindHold.revoke()
        // An attempted load invalidates Android's outstanding retry even if the core rejects the file.
        playback.battleRetry.reset()
        playback.cancelFieldActions()
        dsSettingsDirty = true
        return MgbaCore.pkLoadState(File(source.toString()).absolutePath)
    }

    private fun stateThumbnail(): ByteArray? {
        val buf = videoBuf ?: return null
        if (nds) MgbaCore.pkNdsSyncTop()
        return try {
            // Build the pixels by hand from the raw RGBX bytes (the same byte
            // order EmulatorView uploads as GL_RGBA) instead of
            // copyPixelsFromBuffer(): mGBA leaves the 4th byte as junk, not an
            // opaque alpha, and an ARGB_8888 Bitmap is *premultiplied*, so
            // copying the raw bytes in and reading them back via getPixels()
            // un-premultiplied every pixel by that junk alpha - zero-alpha
            // pixels came back black and the rest scaled - leaving thumbnails
            // that looked like faint, patchy "shades" of the screen. Forcing
            // alpha to 0xFF afterwards (the previous fix) was too late: the
            // colors were already destroyed.
            // Absolute gets: they leave the buffer's position alone (the GL
            // thread uploads from this same buffer).
            val px = IntArray(vw * vh)
            for (i in px.indices) {
                val r = buf.get(i * 4).toInt() and 0xFF
                val g = buf.get(i * 4 + 1).toInt() and 0xFF
                val b = buf.get(i * 4 + 2).toInt() and 0xFF
                px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            val full = Bitmap.createBitmap(px, vw, vh, Bitmap.Config.ARGB_8888)
            val tw = 160
            val th = (tw * vh / vw)
            val thumb = Bitmap.createScaledBitmap(full, tw, th, true)
            val bytes = java.io.ByteArrayOutputStream().also { thumb.compress(Bitmap.CompressFormat.PNG, 90, it) }.toByteArray()
            full.recycle()
            thumb.recycle()
            bytes
        } catch (t: Throwable) {
            Log.w("pokedaisy", "thumb write failed", t)
            null
        }
    }

    private fun buildAudioTrack(sampleRate: Int): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)
        return AudioTrack.Builder()
            .setAudioAttributes(AudioEffectsTrack.attributes())
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build(),
            )
            // Room for the vsync pacing's rate control to keep it half full: at least ~85 ms.
            .setBufferSizeInBytes(maxOf(minBuf * 2, 4096 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .let(AudioEffectsTrack::mode)
            .build()
            .also { t ->
                // A low-latency track can start with less of its buffer in use than was asked for: vsync pacing
                // keeps it about half full, so give it all of it (and say what it got, for a logcat read: #80).
                val asked = t.bufferSizeInFrames
                runCatching { t.setBufferSizeInFrames(t.bufferCapacityInFrames) }
                // Start (and start again after a flush) at the half-full level vsync pacing keeps, not all of it.
                if (android.os.Build.VERSION.SDK_INT >= 31) runCatching { t.startThresholdInFrames = t.bufferSizeInFrames / 2 }
                Log.i("pokedaisy", "audio: %d Hz, buffer %d frames (was %d, capacity %d)".format(
                    sampleRate, t.bufferSizeInFrames, asked, t.bufferCapacityInFrames))
            }
    }

    internal companion object {
        /** A line of a cheat that's a code (GameShark / Action Replay / CodeBreaker), not its name or a setting. */
        private val CHEAT_LINE = Regex("[0-9A-Fa-f]{8}[ :+-]?[0-9A-Fa-f]{4}(?:[0-9A-Fa-f]{4})?")
        /** DAY AND NIGHT's ease: per frame, of 256 (a full night's dimming in about half a second). */

        /** The last loop started on the native core, by any engine (there's one core, `g` in pokedaisy_jni.c). */
        @Volatile private var coreLoop: Thread? = null
        /** The engine [coreLoop] is the loop of (weak: it holds its activity's callbacks). */
        @Volatile private var coreOwner: java.lang.ref.WeakReference<EmulatorEngine>? = null
        /** How long a new loop waits for the last one to end before giving up ([start]). */
        const val OLD_LOOP_WAIT_NANOS = 10_000_000_000L
        private val coreLease = CoreLease()
        private val coreLock = Any()

        /** [dsTouchWanted]: frames the game wants its touch screen before it floats in, and frames without before it goes. */
        const val TOUCH_ON_FRAMES = DsFieldStateTracker.TOUCH_ON_FRAMES
        const val TOUCH_OFF_FRAMES = DsFieldStateTracker.TOUCH_OFF_FRAMES

        /** [MgbaCore.FIELD_TOUCH_FADES]: frames to wait for the new touch screen's fade before floating it in anyway. */
        const val FADE_WAIT_FRAMES = DsFieldStateTracker.FADE_WAIT_FRAMES

        /** ...and frames it must stay lit first: the battle's own redraw between the bag and its commands lasts 5. */
        const val FADE_LIT_FRAMES = DsFieldStateTracker.FADE_LIT_FRAMES


        private const val SOFT_RESET_FRAMES = 10
        private const val SOFT_RESET_KEYS = CoreKey.A or CoreKey.B or CoreKey.SELECT or CoreKey.START
        /** Gen 4 / 5's soft reset: L + R + SELECT + START (A + B did nothing there: Discord, 2026-12-05). */
        private const val DS_SOFT_RESET_KEYS = CoreKey.L or CoreKey.R or CoreKey.SELECT or CoreKey.START

        /** The GBA's (and Game Boy's) frame rate: 16777216 Hz / 280896 cycles per frame. */
        const val GBA_FPS = FramePacer.FPS

        /**
         * Refreshes per game frame for a screen measured at [hz], or 0 for the timer. It starts pacing within 1.5% of the
         * GBA's own rate (60 / 120 Hz: +0.46%; a 90 Hz screen would judder either way) and, once pacing with [current]
         * refreshes a frame, keeps them while the measure stays within 5%. A Pixel 8 Pro's ticks measured 57.2 to 61.6 Hz
         * on its 60 Hz screen, and the one band flipped it between vsync and the timer every two seconds: a skipped or
         * doubled frame each time (an in-app report, 1.7.2-beta.5).
         */
        internal fun vsyncLock(hz: Double, current: Int): Int {
            if (hz <= 0.0) return 0
            if (current >= 1 && kotlin.math.abs(hz / current / GBA_FPS - 1.0) < 0.05) return current
            val n = (hz / GBA_FPS).roundToInt()
            return if (n >= 1 && kotlin.math.abs(hz / n / GBA_FPS - 1.0) < 0.015) n else 0
        }
        /** A DS's: its 33.51 MHz bus over 263 lines of 355 dots, 6 cycles each. */
        const val NDS_FPS = 33513982.0 / 560190.0
        /** Late draws in a 120-frame window, in this many windows, that make a game's frames [slowFrames]. */
        private const val SLOW_LATE_FRAMES = 3
        /** A blocking audio write that took at least this long waited for room: it paced the frame (GameRun.pace). */
        private const val AUDIO_BLOCKED_NANOS = 1_000_000L
        /** The timer's wait ends in a spin of at most this (parkNanos wakes late by the kernel's timer slack). */
        private const val PACE_SPIN_NANOS = 200_000L
        private const val SLOW_WINDOWS = 2
        /** [VsyncCheck]'s finding while it holds: kept across games (the device doesn't change), so a game started again
         * doesn't spend its first seconds on vsync pacing's made-up rate; cleared once the ticks follow the refresh
         * again for a while. Null = they follow it. */
        @Volatile private var vsyncUnreliable: String? = null
        /** GL thread: whether its ticks follow the refresh at all (GitHub #350: the RG DS swaps without waiting for it).
         * One per process, like [vsyncUnreliable]. */
        private val vsyncCheck = VsyncCheck()
        /** The GL thread whose ticks pace (the newest game view's): two ticking at once read as a screen twice as fast. */
        private val vsyncOwner = VsyncOwner()
        /** [timerFallback]'s values. */
        const val TIMER_NONE = 0
        const val TIMER_AUDIO = 1
        const val TIMER_SCREEN = 2
        /** The audio fallback's first wait before vsync pacing is tried again, and its longest (it doubles). */
        const val AUDIO_RETRY_NANOS = 60_000_000_000L
        const val AUDIO_RETRY_MAX_NANOS = 960_000_000_000L
        /** Dynamic rate control's most the audio is stretched or squeezed (RetroArch's default). */
        const val DRC_MAX = 0.005
        /** Vsync pacing: frames run at once in a row at most, when the audio buffer runs low ([vsyncPace]). */
        const val MAX_CATCH_UP = 2
        /** Underruns this soon after vsync pacing (re)starts or the audio resumes don't count ([AudioTroubleWatch]). */
        const val VSYNC_SETTLE_NANOS = 2_000_000_000L
        /** A game's start before its underruns count toward the audio fallback ([GameRun.runSettledAt]). */
        const val RUN_SETTLE_NANOS = 10_000_000_000L
        /** [sleep]'s longest wait for the loop to hold (a save it has to finish first runs up to 600 frames). */
        const val SLEEP_WAIT_NANOS = 3_000_000_000L
        /** How long the UI thread waits for a stopped loop to end, and after a [sleep] it never answered. */
        const val STOP_WAIT_MS = 3000L
        const val STUCK_STOP_WAIT_MS = 500L
        /** A held loop looks again this often, should a stop's nudge be missed. */
        const val SLEEP_POLL_MS = 250L
        /** RIGHT, LEFT, UP, DOWN in the keys handed to the core (the GBA's KEYINPUT order, the DS's too). */
        const val DPAD_BITS = 0xF0
        /** A fresh D-pad press under FF HOLD runs at most this long at the game's speed: a quarter second. */
        const val STEP_FRAMES = 15
        /** Speed steps, by the index saved per ROM. Index 0 (1×) is the normal, audio-on state; SPEED CYCLE
         * goes through the first [CYCLE_STEPS], GAME SPEED adds the slow ones (muted, like SLOWMO HOLD) -
         * appended, so the indexes saved before keep their meaning. */
        val SPEED_STEPS = PlaybackPolicy.SPEED_STEPS.toFloatArray()
        const val CYCLE_STEPS = PlaybackPolicy.CYCLE_STEPS
        /** At fast-forward, a WIDE window is drawn at most this often (~80 a second: every refresh of a 60 Hz screen). */
        const val WIDE_DRAW_NANOS = 12_000_000L
        /** The scenic FLY's pace in the air: the trip a Kanto crossing takes about 5 s at. */
        const val SCENIC_SPEED = 2f
        /** A DS game's STEADY copy: game frames after a new song id before copying the game again (the ARM9 hands the
         * sound driver its start command at the end of its frame), and at most this long while a volume fade runs (5 s
         * of game time); copy frames for a song fading out (~0.5 s); and at most this many copy frames run per game
         * frame (it only catches up after a hitch). */
        const val DS_MUSIC_SETTLE_FRAMES = 4
        const val PEAK_STEP = 15   // odd: both channels
        const val DS_MUSIC_MAX_WAIT_FRAMES = 300
        const val DS_MUSIC_FADE_FRAMES = 30
        const val DS_MUSIC_MAX_FRAMES = 4
        /** pkFieldState's bits that keep AUTO-RUN off: a script holding the field, a battle, a bike, a window up with the
         *  controls free (a START menu that doesn't lock them: B closed it, GitHub #610) (known must be set). */
        const val AUTO_RUN_BLOCKERS = AutoRunPolicy.BLOCKERS
        /** The D-pad's bits: one held = the player walking (the look-around glides back). */
        const val DIRECTIONS = CoreKey.UP or CoreKey.DOWN or CoreKey.LEFT or CoreKey.RIGHT
    }
}

/**
 * Fast-forward on the refresh: game frames to run on each refresh of a screen that shows one game frame per
 * [refreshesPerFrame] refreshes at 1x (1 on 60 Hz, 2 on 120 Hz), or 0 when [speed] isn't a whole number of
 * frames a refresh there (the timer paces it). 2x is 2 a refresh on 60 Hz but 1 on 120 Hz - multiplying
 * instead ran 120 Hz screens at 4x the speed asked for (GitHub #64).
 */
internal fun ffFramesPerRefresh(speed: Float, refreshesPerFrame: Int): Int {
    if (speed <= 1f || !speed.isFinite() || refreshesPerFrame <= 0) return 0
    val n = speed / refreshesPerFrame
    val r = n.roundToInt()
    return if (r >= 1 && kotlin.math.abs(n - r) < 0.01f) r else 0
}

/**
 * Fast-forward on the refresh runs a group of frames per refresh; [size] is how many this device keeps up with, up to
 * the [reset] value asked for (GitHub #216). Decided on a running average of the groups' time ([EMA]), so one slow
 * group (a GC, a map load) changes nothing:
 * - over [OVER] of a refresh, a frame goes - but only while the smaller group still runs at least [KEEP] of what the
 *   late one manages (4 frames in 17.6 ms make ~3.8 a refresh, unevenly: 3 even ones are smoother; 2 in 17 ms still
 *   make ~2, and 1 would halve it);
 * - under [ROOM] of a refresh for [wait] groups, a frame is tried; a try that ends up over [OVER] within [PROBE_GROUPS]
 *   groups goes back, and the next one waits twice as long ([MAX_WAIT_GROUPS] at most).
 * No cost per frame is modelled: a DS's skipped frames cost a fraction of its drawn one, and a group of 1 has none.
 * A group over [STALL_PERIODS] refreshes is a stall and isn't counted.
 */
internal class FfGroupFit {
    var size = 0
        private set
    private var max = 0
    private var avg = 0.0
    private var roomy = 0
    private var wait = PROBE_GROUPS
    /** Groups since a frame was added, while it's on trial. */
    private var trial = -1

    fun reset(perTick: Int) {
        max = perTick
        size = perTick
        avg = 0.0
        roomy = 0
        wait = PROBE_GROUPS
        trial = -1
    }

    /** A group of [size] frames took [groupNanos] against a refresh of [periodNanos]. */
    fun groupDone(groupNanos: Long, periodNanos: Long) {
        if (size <= 0 || periodNanos <= 0) return
        // A stall, not the group's work (a map loading, a GC, the loop held up): left out, or as the first group it set
        // the average outright and FF ran at 1x for seconds.
        if (groupNanos > periodNanos * STALL_PERIODS) return
        avg = if (avg == 0.0) groupNanos.toDouble() else avg + (groupNanos - avg) * EMA
        val period = periodNanos.toDouble()
        if (avg > period * OVER) {
            roomy = 0
            // Frames a refresh the late groups make, run back to back, against the smaller group's.
            val making = size * period / avg
            if (size > 1 && (size - 1) >= making * KEEP) {
                if (trial >= 0) wait = minOf(wait * 2, MAX_WAIT_GROUPS)   // the frame just tried didn't fit
                trial = -1
                avg = avg * (size - 1) / size
                size--
            }
            return
        }
        if (trial >= 0 && ++trial >= PROBE_GROUPS) {
            trial = -1
            wait = PROBE_GROUPS
        }
        if (trial < 0 && size < max && avg < period * ROOM) {
            if (++roomy >= wait) {
                roomy = 0
                trial = 0
                size++
            }
        } else {
            roomy = 0
        }
    }

    companion object {
        const val EMA = 0.1
        const val OVER = 0.95
        const val KEEP = 0.75
        const val ROOM = 0.85
        const val PROBE_GROUPS = 60
        const val MAX_WAIT_GROUPS = 1800
        /** A group over this many refreshes is a stall ([groupDone]): 4 DS frames at their dearest (~20 ms) are ~5. */
        const val STALL_PERIODS = 8
    }
}

/** How vsync pacing runs the next 1x frame, by the audio the device still holds ([vsyncPace]). */
internal enum class VsyncPace { CATCH_UP, ON_TICK, HOLD }

/**
 * Vsync pacing's audio guard (GitHub #80): with [queued] audio frames left of a [bufferFrames] buffer after this
 * frame's write, the next frame runs at once when it's under 3/8 (a refresh went missing: its frame never ran),
 * waits for a fresh refresh when it's over 7/10 (ahead: one more frame's write would overflow and be cut), else
 * waits for the next refresh as usual. Dynamic rate control keeps it near half full in between.
 */
internal fun vsyncPace(queued: Int, bufferFrames: Int): VsyncPace = when {
    bufferFrames <= 0 -> VsyncPace.ON_TICK
    queued < bufferFrames * 3 / 8 -> VsyncPace.CATCH_UP
    queued > bufferFrames * 7 / 10 -> VsyncPace.HOLD
    else -> VsyncPace.ON_TICK
}

/** [VsyncPace.HOLD]'s wait past its refresh, [since] the last frame started: the rest of a game frame, when the refresh came
 * well before that was over (a real one is never more than a few ms early). */
internal fun holdNanos(since: Long): Long {
    val frame = 1e9 / EmulatorEngine.GBA_FPS
    return if (since < frame * 0.75) (frame - since).toLong() else 0L
}

/**
 * The audio left in the device's buffer once it has run low, until it's made up again: [after] a frame, whether the next
 * one should run at once. Under vsync pacing it's low under 3/8 of the buffer ([vsyncPace]) and made up at 7/16: stopping
 * right at 3/8 left the next hiccup with no more than the last had. The timer has no rate control to bring it the rest of the
 * way, so there it goes on to 3/4. [low] is the part worth giving up some pictures for (DsFrameSkip): under 7/16 only.
 */
internal class AudioReserve {
    var low = false
        private set
    private var refilling = false

    fun after(queued: Int?, bufferFrames: Int, vsync: Boolean): Boolean {
        if (queued == null || bufferFrames <= 0) {   // nothing of the game's written (FF, a clip playing, slow motion)
            low = false
            refilling = false
            return false
        }
        val dry = queued < bufferFrames * 3 / 8
        low = dry || (low && queued < bufferFrames * 7 / 16)
        refilling = dry || (refilling && queued < if (vsync) bufferFrames * 7 / 16 else bufferFrames * 3 / 4)
        return refilling
    }
}

/**
 * A screen's refresh period as total time over refreshes ([EmulatorEngine]'s audioPeriodNanos): each tick's own
 * lateness cancels out, so the longer it runs the steadier it gets. An interval of two or more refreshes (a skipped
 * tick) counts as that many; a [fast] average more than [CHANGE] off this one for [CHANGED_TICKS] ticks in a row means
 * the screen's rate changed (60 / 120 Hz), and it starts over (a skipped tick alone throws the quick one ~5% for a few).
 */
/**
 * The game screen's refresh period from the GL thread's ticks ([tick]: nanoseconds since the last one), followed
 * through the mean of the last [WINDOW] ticks less the [TRIM] longest and shortest: a dropped refresh (one ~2x tick,
 * then a short catch-up tick) is trimmed away (folded into the average it pulled the period out of vsync pacing's
 * 1.5%), and the ticks' jitter averages out. A middle more than [NEAR] off the period whose ticks agree with each other
 * is a new rate (60 <-> 120, 90 <-> 120, down to 30 Hz), taken at once, ~7 ticks after the switch. (A 25 ms cap tried before hid a
 * real drop to 30 Hz, and left 90 <-> 120 Hz switches between the average's band and the snap's.)
 *
 * A screen whose drawing takes two refreshes for a while (EXPAND on a 120 Hz Retroid Pocket Duo) ticks as a 60 Hz one and
 * is followed there. The mix of one and two refreshes after it agrees on nothing, and stayed at 60 Hz: a game frame per
 * tick, up to 100 a second (1.7.3-beta.1). So ticks quicker than the period go back to the last rate that held ([held]).
 */
internal class RefreshRateFilter {
    var period = 0.0
        private set
    /** The last rate the ticks kept for [HELD_TICKS]; [steady] counts the ones that agree with the period now. */
    private var held = 0.0
    private var steady = 0
    private val recent = LongArray(WINDOW)
    private val sorted = LongArray(WINDOW)
    private var count = 0
    private var next = 0

    fun tick(d: Long): Double {
        recent[next] = d
        next = (next + 1) % WINDOW
        if (count < WINDOW) count++
        for (i in 0 until count) sorted[i] = recent[i]
        sorted.sort(0, count)
        // The middle of the window: the TRIM highest and lowest ticks left out once it's full.
        val lo = if (count == WINDOW) TRIM else 0
        val hi = count - lo
        var sum = 0.0
        for (i in lo until hi) sum += sorted[i]
        val m = sum / (hi - lo)
        val p = period
        period = when {
            p == 0.0 -> m
            kotlin.math.abs(m / p - 1.0) <= NEAR -> p + (m - p) * EMA
            // Off the period: a new rate once the middle of the window agrees on one, else a change still under way.
            sorted[hi - 1] < sorted[lo] * (1 + NEAR) -> m
            m < p * (1 - NEAR) && held > 0.0 && held < p * (1 - NEAR) -> held
            else -> p
        }
        steady = if (kotlin.math.abs(d / period - 1.0) <= NEAR) steady + 1 else 0
        if (steady >= HELD_TICKS) held = period
        return period
    }

    companion object {
        /** Ticks outside this are gaps (the view paused) or nothing at all: [tick] is never given them. */
        const val MIN_TICK = 4_000_000L
        const val MAX_TICK = 50_000_000L
        const val WINDOW = 9
        const val TRIM = 2
        /** A median further than this from the period is another rate (90 vs 120 Hz is 1.33x). */
        const val NEAR = 0.12
        const val EMA = 0.05
        /** Ticks in a row that make a rate the screen's own: half a second to a second. */
        const val HELD_TICKS = 60
    }
}

internal class RefreshAverage {
    private var nanos = 0L
    private var refreshes = 0L
    private var offTicks = 0

    /** One tick [interval] after the last ([fast]: the quick average including it); the period, or 0 while too few. */
    fun tick(interval: Long, fast: Double): Double {
        if (fast <= 0.0) return 0.0
        val off = if (refreshes > 0) kotlin.math.abs(fast * refreshes / nanos - 1.0) else 0.0
        offTicks = if (off > CHANGE) offTicks + 1 else 0
        if (offTicks >= CHANGED_TICKS || off > RefreshRateFilter.NEAR) {
            nanos = 0L
            refreshes = 0L
            offTicks = 0
        }
        val n = kotlin.math.round(interval / fast).toLong().coerceAtLeast(1L)
        nanos += interval
        refreshes += n
        return if (refreshes >= MIN_REFRESHES) nanos.toDouble() / refreshes else 0.0
    }

    private companion object {
        /** Off the quick average by this for [CHANGED_TICKS] ticks: started over. By more than [RefreshRateFilter.NEAR]
         * it's another rate, and at once: a frame's sound was made for the old rate meanwhile, half of it after
         * 120 -> 60 Hz, and the catch-up for the low buffer ran the game at 75 fps (1.7.3-beta.2). */
        const val CHANGE = 0.03
        const val CHANGED_TICKS = 30
        const val MIN_REFRESHES = 120L
    }
}

/**
 * [max] times the audio ran dry within [windowNanos] under vsync pacing: [record] says it's time to go back to the timer.
 * Android counts an underrun for every few ms the buffer stays empty, so one hiccup (the companion opening on a slow
 * device) read as four and gave the game a minute on the timer: those within [episodeNanos] count once. A device that stays
 * dry still gets there, one every [episodeNanos].
 */
internal class AudioTroubleWatch(
    private val max: Int = 4,
    private val windowNanos: Long = 10_000_000_000L,
    private val episodeNanos: Long = 1_500_000_000L,
) {
    private val times = ArrayDeque<Long>()

    /** One underrun at [now] (System.nanoTime); true once [max] fell within [windowNanos]. */
    fun record(now: Long): Boolean {
        if (times.isNotEmpty() && now - times.last() < episodeNanos) return false
        times.addLast(now)
        while (now - times.first() > windowNanos) times.removeFirst()
        return times.size >= max
    }
}

/** Debug builds' recording of what the audio track is given ([EmulatorEngine.audioTapDir]): emu thread only. */
private class AudioTap {
    private var pcm: java.io.OutputStream? = null
    private var log: java.io.PrintWriter? = null
    private var left = 0L   // audio frames still to record
    private val bytes = ByteArray(8192)

    /** Starts a recording when [dir] holds the `audio_tap` marker (taken away, so one marker = one recording). */
    fun arm(dir: File?) {
        if (pcm != null || dir == null) return
        val marker = File(dir, "audio_tap")
        if (!marker.isFile || !marker.delete()) return
        pcm = File(dir, "audio-tap.pcm").outputStream().buffered(1 shl 16)
        log = File(dir, "audio-tap.txt").printWriter().also { it.println("made taken rate queued mode") }
        left = SECONDS * 48_000L
        Log.i("pokedaisy", "audio tap: recording $SECONDS s")
    }

    /** One frame's audio: [made] shorts from the core, the first [taken] of [data] (from [from]) given to the track.
     * Modes: v vsync-paced 1x, b blocking 1x, s a DS game's STEADY copy. */
    fun frame(data: ShortArray, made: Int, taken: Int, rate: Double, queued: Int, mode: Char, from: Int = 0) {
        val out = pcm ?: return
        log?.println("$made $taken ${"%.1f".format(rate)} $queued $mode")
        val n = taken.coerceIn(0, minOf(data.size - from, bytes.size / 2))
        for (i in 0 until n) {
            bytes[i * 2] = data[from + i].toByte()
            bytes[i * 2 + 1] = (data[from + i].toInt() shr 8).toByte()
        }
        out.write(bytes, 0, n * 2)
        left -= n / 2
        if (left <= 0) close()
    }

    fun close() {
        val out = pcm ?: return
        runCatching { out.close() }
        runCatching { log?.close() }
        pcm = null
        log = null
        Log.i("pokedaisy", "audio tap: done")
    }

    companion object {
        const val SECONDS = 30
    }
}

internal enum class LoopAction { STOP, SAVE_STATE, HOLD, RUN }

/** No game frame while co-op holds the game. */
internal fun EmulatorEngine.Companion.shouldRunFrame(held: Boolean): Boolean = !held

/** A slot load / UNDO LOAD is refused while co-op blocks states; the launch's resume never is. */
internal fun EmulatorEngine.Companion.refuseLoad(statesBlocked: Boolean, isResume: Boolean): Boolean = statesBlocked && !isResume

internal fun EmulatorEngine.Companion.rewindAllowed(statesBlocked: Boolean): Boolean = !statesBlocked

/** What a loop turn does: not held = RUN; held = no frame, but a stop or a pending save is still served (all three
 * take the held branch, which serves them through servicePending). */
internal fun EmulatorEngine.Companion.loopAction(held: Boolean, stopRequested: Boolean, saveRequested: Boolean): LoopAction = when {
    !shouldRunFrame(held) && stopRequested -> LoopAction.STOP
    !shouldRunFrame(held) && saveRequested -> LoopAction.SAVE_STATE
    !shouldRunFrame(held) -> LoopAction.HOLD
    else -> LoopAction.RUN
}

// pk_nds_field_wild_pin_state's answers (WILD PIN on a DS game).
private const val DS_PIN_IN = 2
private const val DS_PIN_ENDED = 3
private const val DS_PIN_REFUSED = 4
