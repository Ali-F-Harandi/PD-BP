package com.pokedaisy.app.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.companion.data.*
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.Hotkeys
import com.pokedaisy.app.CoopGuards
import com.pokedaisy.app.cheats.CheatStore
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CoroutineDispatcher
import com.pokedaisy.app.game.GameSession
import okio.Path

/** Owns per-game playback, option discovery/patches, battle sample delivery and the sampler lifetime.
 * Core frame scheduling, exceptional modes and rendering remain native. Closing ends the loaded-game lifetime;
 * stopping/restarting a native core for the same ROM does not close this owner. */
class GameRuntime(
    val session: GameSession,
    private val telemetry: TelemetryStore,
    private val prefs: Prefs,
    private val battle: GameBattleInput,
    optionPatcher: RomOptionPatcher,
    private val optionsAllowed: () -> Boolean,
    private val configureField: (Long) -> Boolean = { false },
    private val disableField: () -> Unit = {},
    private val restoreOptionPatchesOnClose: Boolean = true,
    private val applyTint: (Int, Int, Int) -> Unit = { _, _, _ -> },
) {
    private val closed = atomic(false)
    private val tint = DayNight.Transition()
    @Volatile private var desiredTint = DayNight.NONE
    val dayNightSupported get() = !closed.value && DayNight.supported(gba,
        blocked || telemetry.snapshot.value.blocked != null, activeGame)

    /** The native core starts without a tint, even when this game-run owner is reused. */
    fun resetTint() { tint.reset(); desiredTint = DayNight.NONE }

    /** Both hosts call between frames, after the shared screen observers have run. */
    fun stepTint() {
        if (closed.value || !gba) return
        tint.step(if (dayNightSupported) desiredTint else DayNight.NONE,
            onField && !map && !FfMenuWatch.battling && battle.gameState == BATTLE_INPUT_NONE, applyTint)
    }
    @Volatile private var sampler: GameSampler? = null
    private val shinyOwner = atomic<GameShinyOdds?>(null)
    val shiny get() = shinyOwner.value
    private val flightOwner = atomic<GameFlight?>(null)
    val flight get() = flightOwner.value
    private val followerOwner = atomic<GameFollower?>(null)
    val follower get() = followerOwner.value
    val followerSupported get() = GameFollower.supported(gba,
        blocked || telemetry.snapshot.value.blocked != null, fieldReadable, activeGame)

    fun bindFollower(core: com.pokedaisy.app.game.FollowerCore, files: Path,
                     prepareAssets: ((() -> Boolean) -> Unit) = {}): GameFollower {
        followerOwner.value?.let { return it }
        val owner = GameFollower(prefs, core, files, { followerSupported }, prepareAssets)
        if (!followerOwner.compareAndSet(null, owner)) { owner.close(); return followerOwner.value!! }
        if (closed.value) owner.close()
        return owner
    }

    fun stepFollower() {
        follower?.step(onField && !map && !FfMenuWatch.battling && battle.gameState == BATTLE_INPUT_NONE &&
            fieldState and GameField.SURF == 0)
    }

    fun bindFlight(create: () -> GameFlight): GameFlight {
        flightOwner.value?.let { return it }
        val owner = create()
        if (!flightOwner.compareAndSet(null, owner)) { owner.close(); return flightOwner.value!! }
        if (closed.value) owner.close()
        return owner
    }

    fun bindShiny(core: GameCalls, changed: () -> Unit = {}): GameShinyOdds {
        shinyOwner.value?.let { return it }
        val owner = GameShinyOdds(prefs, core,
            { !closed.value && optionsAllowed() && !blocked && telemetry.snapshot.value.blocked == null }, changed)
        if (!shinyOwner.compareAndSet(null, owner)) { owner.close(); return shinyOwner.value!! }
        if (closed.value) owner.close()
        return owner
    }
    val options = GameOptions(optionPatcher, { !closed.value && !blocked &&
        telemetry.snapshot.value.blocked == null && optionsAllowed() })
    val tipMoments = GameTipMoments()

    private val stateSlots = atomic<StateSlotController?>(null)

    /** Native state transports differ; their controller has the same loaded-game lifetime. */
    fun bindStates(create: () -> StateSlotController): StateSlotController {
        stateSlots.value?.let { return it }
        val controller = create()
        if (!stateSlots.compareAndSet(null, controller)) {
            controller.close()
            return stateSlots.value!!
        }
        if (closed.value) controller.close()
        return controller
    }

    /** Restore state-dependent effects after the native core accepted a load, while still between frames.
     * Some adapters clear retry at the start of an attempt or already stage telemetry before boot. */
    fun afterStateLoad(
        restoreProgress: () -> Unit,
        settleAppearance: () -> Unit,
        reinstallStoryLock: () -> Unit = {},
        companionState: Path? = null,
        retryAlreadyReset: Boolean = false,
    ) {
        if (closed.value) return
        restoreProgress()
        huntGame?.let(ShinyHunts::stateLoaded)
        shinyOwner.value?.stateLoaded()
        if (!retryAlreadyReset) battleRetry.reset()
        battleUndo.afterLoad()
        settleAppearance()
        reinstallStoryLock()
        if (companionState != null) {
            telemetry.reset()
            SnapshotCache.read(companionState)?.let(telemetry::showCached)
            sample()
        }
    }

    var actions: GameActions? = null
        private set
    var cheats: GameCheats? = null
        private set
    private val registeredItemOwner = atomic<RegisteredItemUse?>(null)
    val registeredItems get() = registeredItemOwner.value
    private val gameBoyFieldOwner = atomic<GameBoyFieldActions?>(null)
    val gameBoyFields get() = gameBoyFieldOwner.value
    private val gameBoySupport = GameBoyFieldSupport()

    fun bindGameBoyFields(enabled: () -> Boolean, rom: (Long, Int) -> ByteArray?,
                          deliver: (() -> Unit) -> Unit, handedOver: () -> Unit): GameBoyFieldActions {
        gameBoyFieldOwner.value?.let { return it }
        val owner = GameBoyFieldActions(session,
            {
                val snapshot = telemetry.snapshot.value
                if (!closed.value && enabled() && snapshot.connected && snapshot.cachedTabs == null)
                    gameBoySupport.get(snapshot.game, rom) else null
            },
            { telemetry.snapshot.value.inBattle }, deliver, handedOver,
        )
        if (!gameBoyFieldOwner.compareAndSet(null, owner)) { owner.close(); return gameBoyFieldOwner.value!! }
        if (closed.value) owner.close()
        return owner
    }

    fun bindRegisteredItems(support: () -> FieldItemSupport?, press: (Int) -> Unit,
                            rejected: () -> Unit): RegisteredItemUse {
        registeredItemOwner.value?.let { return it }
        val owner = RegisteredItemUse(
            session, support, { activeNativeConfig }, { telemetry.snapshot.value.game },
            { telemetry.snapshot.value.inBattle }, { riding }, { fieldMovesReadable },
            press, { if (!closed.value) rejected() },
        )
        if (!registeredItemOwner.compareAndSet(null, owner)) { owner.cancel(); return registeredItemOwner.value!! }
        if (closed.value) owner.cancel()
        return owner
    }

    private val gameSaveOwner = atomic<GameSaveAction?>(null)
    val gameSave get() = gameSaveOwner.value

    /** SAVE GAME ([GameSaveAction]). [code]: the cart's four letters. */
    fun bindGameSave(support: () -> FieldItemSupport?, code: () -> String?, read: (Long, Int) -> ByteArray,
                     rom: (Long, Int) -> ByteArray?, host: GameSaveAction.Host): GameSaveAction {
        gameSaveOwner.value?.let { return it }
        val owner = GameSaveAction(session, { if (closed.value) null else support() }, code, { activeNativeConfig }, { gameBoyFields?.field },
            read, rom, { telemetry.snapshot.value.inBattle }, host)
        return if (gameSaveOwner.compareAndSet(null, owner)) owner else gameSaveOwner.value!!
    }

    val autoRefill = GameAutoRefill(prefs, session)
    val shinyAlert = GameShinyAlert(prefs)
    val uncaughtAlert = GameUncaughtAlert(prefs)

    val battleRetry = GameBattleRetry(prefs)
    val battleUndo = GameBattleUndo(prefs).also { undo ->
        // The turn as the battle poll reads it: a GBA game's single battle, outside co-op and a NUZLOCKE run.
        battle.turnObserved = { state, cursor ->
            val snap = telemetry.snapshot.value
            undo.onState(state, gba && !CoopGuards.battleActive() && !Nuzlocke.on &&
                snap.battlePlayer.size <= 1 && snap.battleOpponent.size <= 1, trainer = snap.isTrainerBattle == true, cursor = cursor)
        }
        battle.undoTurnsOf = { undo.turns }
    }
    /** UNDO TURN works in this game: a GBA one, not closed ([battleUndo] drops every other game's turns). */
    val battleUndoSupported get() = !closed.value && gba

    /**
     * UNDO TURN pressed (between frames, where the host loads states): loads the turn [battleUndo] picks, keeping BOSS
     * RETRY's battle start. False with nothing to undo or no state slots yet.
     */
    fun undoTurn(): Boolean {
        val slots = stateSlots.value ?: return false
        val turn = battleUndo.take() ?: return false
        battleRetry.keepNext()
        slots.loadTurn(turn) { ok ->
            if (!ok) { battleUndo.loadFailed(); battleRetry.cancelKeep() }
        }
        return true
    }
    @Volatile private var nuzlockeGame: Int? = null
    /** SHINY HUNT's game ([ShinyHunts]), with its flag on. */
    @Volatile private var huntGame: Int? = null
    /** SPOILERS' game ([Spoilers]), with its flag on. */
    @Volatile private var spoilerGame: Int? = null
    val nuzlockeSupported get() = nuzlockeGame != null && telemetry.snapshot.value.let {
        !it.unsupported && Nuzlocke.supports(it.game)
    }
    val lastBall get() = battle.ball

    fun bindLastBall(removeBagItem: () -> Long, handOver: () -> Unit) {
        if (closed.value || battle.ball != null) return
        battle.ball = GameLastBall(prefs, { telemetry.snapshot.value }, removeBagItem, handOver, battle.controller::throwBall)
    }

    /** Between frames, while the old state still exists: native save/load/rewind adapters share this cleanup. */
    fun cancelFieldActions() {
        autoRefill.reset()
        battle.ball?.resetSample()
        flight?.cancelActions()
        try { registeredItems?.cancel() } finally { try { gameSave?.cancel() } finally { gameBoyFields?.cancel() } }
    }

    fun bindActions(settings: CompanionSettings, slots: StateSlots, selectSlot: (Int) -> Unit,
                    hold: (Hotkeys.Action, Boolean) -> Unit, companion: () -> Unit,
                    rewindHold: com.pokedaisy.app.game.RewindHold = com.pokedaisy.app.game.RewindHold(),
                    canRewind: () -> Boolean = { true }, rewindDenied: () -> Unit = {}): GameActions =
        actions ?: GameActions(settings, slots, selectSlot, hold, companion,
            rewindHold = rewindHold, canRewind = canRewind, rewindDenied = rewindDenied).also {
            actions = it
            if (closed.value) it.close()
        }

    fun bindCheats(supported: Boolean, openStore: () -> CheatStore?, enabled: () -> Boolean,
                   submit: (String) -> Unit, ds: Boolean = false, refreshOnBind: Boolean = true): GameCheats =
        cheats ?: GameCheats(supported, openStore, enabled, submit, ds = ds).also {
            cheats = it
            if (closed.value) it.close() else if (refreshOnBind) it.refresh()
        }

    /** Configure once per loaded game. Capture uses [game], decode runs on the sampler worker, delivery uses [deliver]. */
    fun startSampling(gameBoy: Boolean, nds: Boolean = false, game: CoroutineDispatcher,
                      current: () -> Boolean, after: (SnapshotView) -> Unit = {}, periodMillis: Long? = null,
                      onShinyFound: (GameShinyAlert.Alert) -> Unit = {},
                      onHuntShiny: (ShinyHunts.Found) -> Unit = {},
                      onNuzlockeNotices: (List<String>) -> Unit = {},
                      onUncaughtFound: (GameUncaughtAlert.Alert) -> Unit = {},
                      deliver: CoroutineDispatcher = game) {
        if (closed.value) return
        check(sampler == null) { "Sampling is already configured for this game" }
        require(periodMillis == null || periodMillis > 0)
        sampler = GameSampler.forGame(telemetry, gameBoy, nds, game,
            current = { !closed.value && current() }, after = { snapshot ->
                sampled()
                battle.sampled()
                val reads = shinyAlertSupported(snapshot.game)
                observeTrackers(snapshot, reads, HuntOdds.forGame(shiny?.takeIf { it.active }?.odds), onShinyFound, onHuntShiny, onUncaughtFound)
                after(snapshot)
                val notices = observeNuzlocke(snapshot)
                if (notices.isNotEmpty()) onNuzlockeNotices(notices)
            }, deliver = deliver).also { if (periodMillis != null) it.startPeriodic(periodMillis) }
        battle.changed = ::sample
    }

    /** SHINY HUNT, SPOILERS, SHINY ALERT and UNCAUGHT ALERT on a fresh [snapshot]; [reads] = the game's shinies are read. */
    private fun observeTrackers(snapshot: SnapshotView, reads: Boolean, odds: Int,
                                onShinyFound: (GameShinyAlert.Alert) -> Unit, onHuntShiny: (ShinyHunts.Found) -> Unit,
                                onUncaughtFound: (GameUncaughtAlert.Alert) -> Unit) {
        if (huntGame != null) ShinyHunts.gameOdds = odds
        // An active hunt has its own notice; SHINY ALERT's stays for the games without one going.
        val hunted = huntGame?.let { ShinyHunts.onSample(it, snapshot, reads) }
        hunted?.let(onHuntShiny)
        spoilerGame?.let { Spoilers.onSample(it, snapshot) }
        val shown = shinyAlert.observe(snapshot, reads)?.let { alert ->
            if (huntGame != null) ShinyHunts.shinyShown(snapshot.inBattle)
            if (hunted == null && ShinyHunts.active == null) onShinyFound(alert)
        } != null
        // A shiny's own line says enough: an uncaught one that's also shiny isn't announced twice.
        val uncaught = if (!blocked && snapshot.blocked == null) uncaughtAlert.observe(snapshot) else null
        if (uncaught != null && !shown && hunted?.shiny != true) onUncaughtFound(uncaught)
    }

    /**
     * A game the shared sampler doesn't read (a 3DS game: its own session samples it and no core of this runtime runs):
     * SHINY ALERT's count, NUZLOCKE, SHINY HUNT and SPOILERS kept under [romKey] (the title id), fed by [observeExternal],
     * closed by the next [startExternal] / [start] or [close].
     */
    fun startExternal(romKey: String) {
        if (closed.value) return
        blocked = false
        battleRetry.reset()
        shinyAlert.start(romKey)
        uncaughtAlert.start()
        nuzlockeGame?.let(Nuzlocke::close)
        nuzlockeGame = Nuzlocke.start(prefs, romKey)
        huntGame?.let(ShinyHunts::close)
        huntGame = if (FlaggedFeatures.shinyHunt) ShinyHunts.start(prefs, romKey) else null
        spoilerGame?.let(Spoilers::close)
        spoilerGame = if (FlaggedFeatures.spoilerFree) Spoilers.start(prefs, romKey) else null
    }

    /**
     * [startExternal]'s game sampled ([snapshot], on any one thread): what [startSampling]'s samples get. [reads] = its
     * shinies are read (a foe's record); [odds] = its own shiny odds (1 in [odds]). The callbacks come on this thread.
     */
    fun observeExternal(snapshot: SnapshotView, reads: Boolean, odds: Int,
                        onShinyFound: (GameShinyAlert.Alert) -> Unit, onHuntShiny: (ShinyHunts.Found) -> Unit,
                        onNuzlockeNotices: (List<String>) -> Unit, onUncaughtFound: (GameUncaughtAlert.Alert) -> Unit = {}) {
        if (closed.value) return
        observeTrackers(snapshot, reads, odds, onShinyFound, onHuntShiny, onUncaughtFound)
        val notices = observeNuzlocke(snapshot)
        if (notices.isNotEmpty()) onNuzlockeNotices(notices)
    }

    /** [startExternal]'s game: a state was loaded or the game restarted (SHINY HUNT's RESETS count it, BOSS RETRY starts over). */
    fun externalStateLoaded() {
        if (closed.value) return
        huntGame?.let(ShinyHunts::stateLoaded)
        battleRetry.reset()
    }

    internal fun observeNuzlocke(snapshot: SnapshotView): List<String> =
        nuzlockeGame?.let { Nuzlocke.onSample(it, snapshot) }.orEmpty()

    /** UNCAUGHT ALERT works here: the game's Pokédex flags are read, and it isn't blocked. */
    fun uncaughtAlertSupported(snapshot: SnapshotView): Boolean =
        !closed.value && !blocked && snapshot.blocked == null && GameUncaughtAlert.reads(snapshot)

    fun shinyAlertSupported(kind: GameKind?): Boolean =
        !closed.value && !blocked && telemetry.snapshot.value.blocked == null &&
            (kind.isDsGame || optionsAllowed() && (shiny?.supported == true || kind.isGen2 && kind != GameKind.POLISHED_CRYSTAL))

    fun sample() { if (!closed.value) sampler?.requestOnGame() }

    /** A native core (re)starts for this game, between frames: the game queue starts empty, and a sample that was waiting
     * in the old one is given up rather than waited for ([GameSampler.restart]). */
    fun coreStarted() {
        session.reset()
        sampler?.restart()
    }

    /** LOAD STATE / RESTART wait while a shiny is on screen (SHINY HUNT's guard). */
    fun loadHeldForShiny(): Boolean = huntGame != null && ShinyHunts.loadHeld()

    /** SHINY HUNT: whether SOFT RESET, the game's own reset buttons and RESTART GAME wait ([ShinyHunts.resetHeld]). */
    fun resetHeldForShiny(): Boolean = huntGame != null && ShinyHunts.resetHeld()

    /**
     * The game's soft reset buttons went down (SOFT RESET or the player's own), on the emu thread: SHINY HUNT's RESETS
     * wait for the next try. Black / White and their sequels keep the saved play time still between saves, so the frame
     * counter's drop never showed them (Discord, 1.7.1: a hunt counted one reset, then none).
     */
    fun gameResetPressed() {
        if (closed.value) return
        huntGame?.let(ShinyHunts::stateLoaded)
    }

    /** Stop producers before native host teardown; safe before or after sampling was configured. */
    fun quiesce() {
        settledOnField = false
        sampler?.close()
        sampler = null
        options.cancelDiscovery()
    }

    @Volatile private var gba = false
    @Volatile private var nds = false
    private var learnedCallback: ((Long, Long) -> Unit)? = null
    private val menu get() = session.menuOpen
    /** SMART's menu: [menu] while the player is using it (GameSession.menuInUse; the same as [menu] where no keys are given). */
    private val menuUsed get() = session.menuInUse
    private val map get() = session.mapOpen
    @Volatile private var field = 0
    val fieldState get() = field
    val riding get() = field and (GameField.AVATAR or GameField.BIKE) == (GameField.AVATAR or GameField.BIKE)
    var settledOnField by mutableStateOf(false)
        private set
    val onField get() = gba && !blocked && FfMenuWatch.onField
    @Volatile var readField: () -> Int = { 0 }
    @Volatile var blocked = false
        private set
    @Volatile var baseSpeed = 1f
    @Volatile var fastForward = false
    @Volatile var slowMotion = false
    @Volatile var ffMaxSpeed = 2f
    @Volatile var ffMode = FfMode.SMART
    @Volatile var battleSpeed = 0f
    @Volatile var textSpeed = 0f
    @Volatile var menuSpeed = 0f
    @Volatile var bikeSpeed = 0f
    @Volatile var surfSpeed = 0f
    var fieldReadable by mutableStateOf(false)
        private set
    var fieldMovesReadable by mutableStateOf(false)
        private set

    fun settingsChanged(s: CompanionSettings, fastForward: Boolean, slowMotion: Boolean) {
        this.slowMotion = slowMotion
        baseSpeed = s.gameSpeed; this.fastForward = fastForward; ffMaxSpeed = s.ffMaxSpeed; ffMode = s.ffMode
        battleSpeed = s.battleSpeed; textSpeed = s.textSpeed; menuSpeed = s.menuSpeed
        bikeSpeed = s.bikeSpeed; surfSpeed = s.surfSpeed
    }

    /** [nds] has no default: Android forgot it, and its DS games had no AREA map without a word. */
    fun start(romPath: Path, code: String?, crc: Long, gba: Boolean = code != null, areaMapCrc: Long = crc, nds: Boolean) {
        if (closed.value) return
        this.gba = gba
        this.nds = nds
        shiny?.observe(null)
        resetTint()
        follower?.reset()
        autoRefill.reset()
        battleRetry.reset()
        battleUndo.clear()
        coreStarted()
        flight?.reset()
        settledOnField = false
        val romKey = crc.toString(16).padStart(8, '0')
        shinyAlert.start(romKey)
        uncaughtAlert.start()
        blocked = BlockedGames.forCrc(romKey) != null
        nuzlockeGame?.let(Nuzlocke::close)
        nuzlockeGame = if (!blocked) Nuzlocke.start(prefs, romKey) else null
        huntGame?.let(ShinyHunts::close)
        huntGame = if (!blocked && FlaggedFeatures.shinyHunt) ShinyHunts.start(prefs, romKey) else null
        spoilerGame?.let(Spoilers::close)
        spoilerGame = if (!blocked && FlaggedFeatures.spoilerFree) Spoilers.start(prefs, romKey) else null
        if ((gba || battle.ball?.thrower != null) && !blocked) battle.ball?.start(romPath, romKey)
        activeAreaMapCrc = if (gba && !blocked) areaMapCrc else 0L
        com.pokedaisy.app.companion.data.DsAreaMap.start(romPath.takeIf { nds && !blocked })
        AreaMaps.romChanged()
        val learned = prefs.ffMenuCallbacks(romKey)
        FfMenuWatch.load(code.orEmpty(), learned.first, learned.second)
        val preferences = prefs
        learnedCallback = { field, battle -> preferences.setFfMenuCallbacks(romKey, field, battle) }
        FfMenuWatch.onLearned = learnedCallback
        ShopWatch.load()
        RegionMapWatch.load(if (gba && !blocked) romPath else null)
        CatchChance.load(if (gba && !blocked) romPath else null)
        fieldReadable = gba && !blocked && configureField(crc)
        fieldMovesReadable = false
    }

    private fun sampled() {
        val snapshot = telemetry.snapshot.value
        follower?.observe(snapshot)
        if (snapshot.blocked != null) {
            blocked = true
            disableField()
            fieldReadable = false
            fieldMovesReadable = false
            shiny?.observe(null)
            return
        }
        if (snapshot.connected) shiny?.observe(telemetry.knownShinyTarget())
        options.observe(snapshot)
        if (!gba) {
            // A DS game's LAST BALL is pressed on its battle bag (GameLastBall.thrower).
            battle.ball?.takeIf { it.thrower != null }?.observe(snapshot, null)
            return
        }
        battle.ball?.observe(snapshot, activeNativeConfig)
        desiredTint = DayNight.desired(prefs.dayNight, dayNightSupported, snapshot.mapType)
        telemetry.knownGMain()?.let { (addr, offset) -> FfMenuWatch.useKnownGMain(addr, offset) }
        if (snapshot.connected) FfMenuWatch.notePosition(snapshot.x, snapshot.y, snapshot.mapGroup, snapshot.mapNum, snapshot.inBattle)
    }

    /** Option and appearance patches can both remove native co-op hooks. Restore the story lock
     * after each operation and defer both while a joined battle owns the hooks. */
    inline fun serviceFramePatches(
        coopBattleActive: Boolean,
        serviceAppearance: () -> Boolean,
        reinstallStoryLock: () -> Unit,
    ) {
        if (coopBattleActive) return
        if (options.dirty) {
            options.tick()
            reinstallStoryLock()
        }
        if (serviceAppearance()) reinstallStoryLock()
    }

    fun beforeFrame(work: GameSession.FrameWork = GameSession.FrameWork.ADVANCING, applyPatches: () -> Unit = {}) {
        // As Android with an unknown GB scene: each GB helper validates its own field RAM.
        session.servicePending(work, gba, { true }, applyPatches)
    }

    fun tick(reader: MemoryReader = InProcessReader, wideScene: Int = -1, dsFieldBits: Int = 0) {
        val unblocked = !blocked && telemetry.snapshot.value.blocked == null
        val readable = gba && unblocked
        val dsReadable = nds && unblocked
        session.observeScreens(
            readable,
            dsMenu = dsReadable && dsFieldBits and GameField.MENU != 0,
            reader = reader,
            pollInterval = if (fastForward) 4 else 1,
        )
        val onFieldScreen = when {
            readable -> FfMenuWatch.onField && !map
            dsReadable -> dsFieldBits and GameField.SCREEN != 0 && dsFieldBits and GameField.TEXT == 0
            else -> false
        }
        session.observeField(onFieldScreen, wideScene, battle.gameState, battle.holdPicture)
        fieldChanged(when {
            readable && fieldReadable -> readField()
            dsReadable -> dsFieldBits
            else -> 0
        })
        shiny?.tick()
        stepFollower()
        stepTint()
    }

    fun fieldChanged(bits: Int) {
        if (closed.value) return
        field = bits
        val unblocked = !blocked && telemetry.snapshot.value.blocked == null
        // DS field reads announce cart support through GameField.KNOWN once running.
        if (nds && unblocked && !fieldReadable && bits and GameField.KNOWN != 0) fieldReadable = true
        // START, dialogue and cutscenes retain the overworld callback. Native field reads know when the game
        // owns its controls or text layer; presentation can step aside without changing queued field-job ownership.
        // A DS game's text box or script menu (the field read's TEXT: an event with the text layer drawn; a warp or a door
        // alone isn't one) too: the HUD stayed over Black 2's PC text and menu (the user's report, 2026-11-29).
        val fieldWindow = gba && bits and (GameField.LOCKED or GameField.BATTLE or GameField.WINDOW) != 0 ||
            nds && bits and (GameField.TEXT or GameField.BATTLE or GameField.MENU) != 0
        val nextSettled = unblocked && session.onField && !fieldWindow
        if (settledOnField != nextSettled) settledOnField = nextSettled
        if (!fieldMovesReadable && bits and GameField.AVATAR != 0) fieldMovesReadable = true
    }
    fun resetFieldMoves() { fieldMovesReadable = false }

    /** FAST FORWARD TOGETHER: the co-op shared speed both hosts' engines follow ([CoopSpeedRunner] sets its [CoopSpeedHook.speed]). */
    val coopSpeed = com.pokedaisy.app.companion.coop.speed.CoopSpeedHook()

    /** The speed asked for: the co-op shared speed while there is one, else the player's own (FF, slow-mo, the scene / speed steps). */
    fun requestedSpeed(scene: PlaybackPolicy.Scene): Float = coopSpeed.requested(PlaybackPolicy.requestedSpeed(fastForward, ffMaxSpeed, slowMotion,
        PlaybackPolicy.sceneSpeed(scene, baseSpeed, battleSpeed, textSpeed, menuSpeed, bikeSpeed, surfSpeed)))

    /** SMART's 1x; under a co-op shared speed the partner's SMART slowing their game slows ours too (FF MODE NORMAL included). */
    fun smartSpeed(requested: Float, battleState: Int, menu: Boolean, map: Boolean, waiting: Boolean = false): Float =
        coopSpeed.slowed(requested, ffMode == FfMode.SMART, smartSlows(battleState, menu, map, waiting))?.let { if (it) 1f else requested }
            ?: PlaybackPolicy.smartSpeed(requested, ffMode == FfMode.SMART, battleState, menu, map, waiting)

    /**
     * The co-op shared speed's turn, once a loop turn on the emu thread with the run's own scene (the iOS host; Android's engine
     * steps [coopSpeed] with its own). True = a shared speed just ended: the host puts the player back on their own rules at 1x.
     */
    fun stepCoopSpeed(): Boolean {
        val waiting = nds && field and GameField.BATTLE_INPUT != 0
        return coopSpeed.step(ffMode == FfMode.SMART, requestedSpeedNow(), smartSlows(battle.gameState, menuUsed, map, waiting))
    }

    fun requestedSpeedNow(): Float =
        requestedSpeed(PlaybackPolicy.scene(battle.gameState, menu, map, gba && FfMenuWatch.battling, field))

    /** Common uncapped value is infinity; each renderer converts its own pacing sentinel. */
    fun speed(): Float = if (battle.holdPicture) Float.POSITIVE_INFINITY else
        smartSpeed(requestedSpeedNow(), battle.gameState, menuUsed, map, waiting = nds && field and GameField.BATTLE_INPUT != 0)

    /** Native hosts call after stopping the core or between frames; patch cleanup may touch the core. */
    fun close() {
        if (!closed.compareAndSet(false, true)) return
        var failure: Throwable? = null
        fun release(block: () -> Unit) {
            try { block() } catch (error: Throwable) {
                if (failure == null) failure = error else failure!!.addSuppressed(error)
            }
        }
        release(::quiesce)
        release { registeredItems?.cancel() }
        release { gameSave?.cancel() }
        release { gameBoyFields?.close() }
        battle.changed = {}
        release { actions?.close() }
        release { cheats?.close() }
        release { shiny?.close() }
        release { flight?.close() }
        release { follower?.close() }
        release { battle.ball?.close() }
        release { stateSlots.value?.close() }
        release { options.close(restoreOptionPatchesOnClose) }
        release { battle.cancel() }
        battleRetry.reset()
        battleUndo.clear()
        nuzlockeGame?.let(Nuzlocke::close)
        huntGame?.let(ShinyHunts::close)
        spoilerGame?.let(Spoilers::close)
        release { autoRefill.reset(); session.close() }
        release {
            if (learnedCallback != null && FfMenuWatch.onLearned === learnedCallback) {
                FfMenuWatch.onLearned = null
                RegionMapWatch.load(null)
                CatchChance.load(null)
            }
        }
        failure?.let { throw it }
    }
}
