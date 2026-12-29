package com.pokedaisy.app.ios

import com.pokedaisy.app.companion.data.isDsGame
import com.pokedaisy.app.companion.data.isGen5
import com.pokedaisy.app.companion.SharedSetting

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.AutoZoomMode
import com.pokedaisy.app.GbaControls
import com.pokedaisy.app.Hotkeys
import com.pokedaisy.app.companion.CompanionSettings
import com.pokedaisy.app.companion.FfMusicMode
import com.pokedaisy.app.companion.GameAspect
import com.pokedaisy.app.companion.PlayerLookSession
import com.pokedaisy.app.companion.Smoothing
import com.pokedaisy.app.companion.changeExpandedZoom
import com.pokedaisy.app.companion.zoomFactors
import com.pokedaisy.app.companion.TouchControlsStyle
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.displayName
import com.pokedaisy.app.companion.ui.theme.pickTheme
import com.pokedaisy.app.companion.ui.theme.themeById
import platform.Foundation.NSUserDefaults
import com.pokedaisy.app.gameAudioGain
import com.pokedaisy.app.game.GameViewController

private val IOS_FF_MUSIC_MODES = FfMusicMode.entries
private val IOS_DS_GAME_SPEEDS = com.pokedaisy.app.companion.PlaybackPolicy.SPEED_STEPS.filter { it >= 0.5f }.sorted()

/**
 * Crash-safe POSIX marker file for DS GPU 3D sessions: unlike NSUserDefaults (flushed asynchronously
 * over XPC to cfprefsd), an fsynced POSIX file in Caches survives an immediate SIGSEGV/SIGABRT inside
 * Metal/ANGLE. Stays armed for the entire active DS GPU > 1x run and is cleared only on clean suspend,
 * clean core stop, or switching back to 1x — never prematurely after a few 2D boot frames.
 */
internal object DsGpuBootGuard {
    private val defaultDir: String by lazy {
        platform.Foundation.NSSearchPathForDirectoriesInDomains(
            platform.Foundation.NSCachesDirectory,
            platform.Foundation.NSUserDomainMask,
            true,
        ).firstOrNull() as? String ?: platform.Foundation.NSTemporaryDirectory()
    }

    internal var dirOverride: String? = null

    private fun markerDir(): String = dirOverride ?: defaultDir

    private fun markerPath(): String = "${markerDir()}/ds_gpu_booting"

    fun isArmed(): Boolean = platform.posix.access(markerPath(), platform.posix.F_OK) == 0

    @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
    fun arm() {
        val dir = markerDir()
        platform.Foundation.NSFileManager.defaultManager.createDirectoryAtPath(
            dir,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        val fd = platform.posix.open(markerPath(), platform.posix.O_CREAT or platform.posix.O_WRONLY or platform.posix.O_TRUNC, 0x180)
        if (fd >= 0) {
            platform.posix.fsync(fd)
            platform.posix.close(fd)
        }
    }

    fun clear() {
        platform.posix.unlink(markerPath())
    }

    internal var recoveredAtLaunch: Boolean = false
        private set

    fun clearRecovered() {
        recoveredAtLaunch = false
    }

    /** If a previous session crashed while DS GPU > 1x was armed, resets [prefs].dsResolution to 1x and clears the marker. */
    fun recoverIfArmed(
        prefs: com.pokedaisy.app.Prefs = iosPreferences,
        flush: () -> Unit = { NSUserDefaults.standardUserDefaults.synchronize() },
    ): Boolean {
        if (!isArmed()) return false
        recoveredAtLaunch = true
        prefs.dsResolution = 1
        flush()
        clear()
        return true
    }
}

/**
 * The companion's SETTINGS on the iPad: shared battle and appearance options, playback and sound, kept in the
 * app's defaults. Only supported rows are shown ([shownRows]); screen filters wait for their native renderer adapter.
 */
internal class IosCompanionSettings(
    private val romPath: String?,
    /** The ROM header's game code (BPEE / CPUE...), for LANGUAGE's AUTO; null for a Game Boy cart. */
    private val romCode: String?,
    private val game: GameViewController?,
    private val onClose: () -> Unit,
    private val onRestart: () -> Unit,
    private val onDisableResume: () -> Boolean,
    private val onEditTouch: () -> Unit,
    private val readTouchStage: () -> com.pokedaisy.app.companion.TouchStage?,
    private val gameScreen: () -> IosGameScreen? = { null },
    private val playback: () -> com.pokedaisy.app.companion.GameRuntime? = { null },
    private val presentFrom: () -> platform.UIKit.UIViewController? = { game?.view?.window?.rootViewController },
    private val looks: PlayerLookSession? = null,
    private val tradeSupported: () -> Boolean = { false },
    private val dsHmSupported: () -> Boolean = { false },
    private val quickHatchAvailable: () -> Boolean = { false },
    private val levelUpAll: () -> com.pokedaisy.app.companion.FieldLevelUpAll? = { null },
    private val coop: IosCoopGame? = null,
    private val nds: Boolean = false,
    private val prefs: com.pokedaisy.app.Prefs = iosPreferences,
    private val gameSettingsStore: com.pokedaisy.app.companion.GameSettingsStore? = null,
    private val onResetGameSettings: () -> Unit = {},
    private val onEditHud: (() -> Unit)? = null,
    private val onCustomize: (() -> Unit)? = null,
    private val onAnswerBattleRetry: (Boolean) -> Unit = {},
    private val bugReportHost: com.pokedaisy.app.diag.BugReportHost? = null,
    private val stored: com.pokedaisy.app.companion.PrefsCompanionSettings =
        com.pokedaisy.app.companion.PrefsCompanionSettings(prefs,
            languageRomCode = { romCode }, allowDisableResume = onDisableResume),
) : CompanionSettings, com.pokedaisy.app.companion.StoredCompanionSettings by stored {
    override val supportDevice get() = com.pokedaisy.app.companion.data.SupportDevice.IOS

    init {
        if (romPath != null) IosDiagnostics.gameStarted(romPath, romCode, nds)
    }

    private val defaultBugReports by lazy { IosBugReportHost.create(game, nds, presentFrom) }
    override val bugReports: com.pokedaisy.app.diag.BugReportHost get() = bugReportHost ?: defaultBugReports
    override fun openUrl(url: String) {
        IosUrls.open(url)
    }
    override fun openDiscord() = openUrl(com.pokedaisy.app.companion.Discord.URL)
    override val customize: (() -> Unit)? get() = onCustomize
    override val playerLookSupported get() = looks?.supported == true
    override val playerLookBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_POKEMON_COSTUMES) ?:
        com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_PLAYER_LOOK)
    override val playerLooks get() = looks?.choices.orEmpty()
    override val playerLook get() = looks?.selected
    override fun playerLookLabel(name: String) = looks?.costumeLabel(name) ?: super<CompanionSettings>.playerLookLabel(name)
    override val playerLookOwn get() = looks?.own
    override val rivalLookSupported get() = looks?.rivalSupported == true
    override val rivalLookBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_RIVAL_LOOK)
    override fun setRivalLook(on: Boolean) {
        if (!rivalLookSupported) return
        stored.setRivalLook(on)
        looks?.apply()
    }
    override val textLooks get() = looks?.textChoices.orEmpty()
    override val textLook get() = looks?.textSelected
    override val textLookBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_TEXT_LOOK)
    override fun setTextLook(style: String?) { if (coop?.refuseBattle() != true) looks?.selectText(style) }
    override val rideVehicleSupported get() = looks?.supported == true
    override val rideVehicle get() = looks?.vehicle ?: com.pokedaisy.app.companion.data.RideVehicle.BIKE
    override val rideVehicleBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_RIDE_ON)
    override fun setRideVehicle(v: com.pokedaisy.app.companion.data.RideVehicle) { looks?.selectRide(v) }
    override fun setPlayerLook(look: String?) { if (coop?.refuseBattle() != true) looks?.select(look) }

    var canAutoRefill: () -> Boolean = { false }
    override val repelRefill get() = prefs.repelRefill
    override val repelRefillSupported get() = canAutoRefill()
    override val repelRefillBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_AUTO_REFILL)
    override fun setRepelRefill(on: Boolean) { playback()?.autoRefill?.set(on) }

    private fun options() = playback()?.options
    override val followerSupported get() = playback()?.followerSupported == true
    override val followerReady get() = playback()?.follower?.ready == true
    override val followerBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_FOLLOWER)
    override fun setFollower(on: Boolean) { playback()?.follower?.set(on) }
    private fun flight() = playback()?.flight
    override val flyStyleSupported get() = flight()?.support() != null
    override val flightBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_FLIGHT)
    override val flyStyle get() = flight()?.style ?: prefs.flyStyle
    override fun setFlyStyle(style: com.pokedaisy.app.companion.FlyStyle) { flight()?.setStyle(style) }
    override val flightArea get() = flight()?.areaMode ?: prefs.flightArea
    override fun setFlightArea(mode: com.pokedaisy.app.companion.FlightAreaMode) { flight()?.setArea(mode) }
    override val flightVehicle get() = flight()?.vehicle ?: com.pokedaisy.app.companion.data.FlightVehicle.BIRD
    override fun setFlightVehicle(vehicle: com.pokedaisy.app.companion.data.FlightVehicle) { flight()?.setVehicle(vehicle) }
    override fun answerFlyStyle(style: com.pokedaisy.app.companion.FlyStyle?) { flight()?.answerStyle(style) }
    private fun cheatHost() = playback()?.cheats
    private val d = NSUserDefaults.standardUserDefaults
    private val libraryInput = if (game == null) com.pokedaisy.app.game.GameInput() else null
    override val keyCapture get() = game?.keyCapture ?: libraryInput!!.capture
    fun pollKeyCapture() { libraryInput?.pollCapture() }
    private val bindings by lazy {
        com.pokedaisy.app.companion.GameBindings(com.pokedaisy.app.game.IosGameInputBindings.directory,
            hotkeyActions, ::reloadBindings)
    }
    private fun reloadBindings() {
        actions?.cancelHardware()
        game?.reloadBindings() ?: libraryInput?.reloadBindings()
        game?.setHotkeys(if (hotkeysEnabled) Hotkeys.load(com.pokedaisy.app.game.IosGameInputBindings.directory).forActions(hotkeyActions) else null)
    }

    override val hasRunningGame get() = game != null
    override val nuzlocke get() = com.pokedaisy.app.companion.Nuzlocke.on
    override val nuzlockeSupported get() = playback()?.nuzlockeSupported == true
    override val nuzlockeBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_NUZLOCKE)
    override fun setNuzlocke(on: Boolean) { com.pokedaisy.app.companion.Nuzlocke.setOn(on) }

    override val lowHpBeepSupported get() = playback()?.options?.lowHpBeepSupported == true
    override val lowHpBeepBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_LOW_HP_BEEP)
    override val fieldPoisonSupported get() = playback()?.options?.fieldPoisonSupported == true
    override val alwaysCatchSupported get() = playback()?.options?.alwaysCatchSupported == true
    override val easyFishingSupported get() = playback()?.options?.easyFishingSupported == true
    override val mirageIslandSupported get() = playback()?.options?.mirageIslandSupported == true
    override val textClickSupported get() = playback()?.options?.textClickSupported == true
    override val skipNicknamesSupported get() = playback()?.options?.skipNicknamesSupported == true
    override val fieldPoisonBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_FIELD_POISON)
    override val battleRetry get() = prefs.battleRetry
    override val battleRetryAsking get() = playback()?.battleRetry?.asking == true
    override val battleRetryBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_BOSS_RETRY)
    override fun setBattleRetry(on: Boolean) { playback()?.battleRetry?.set(on) }
    override fun answerBattleRetry(retry: Boolean) = onAnswerBattleRetry(retry)
    override val battleUndo get() = prefs.battleUndo
    override val battleUndoSupported get() = playback()?.battleUndoSupported == true
    override val battleUndoBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_UNDO_TURN)
    override fun setBattleUndo(on: Boolean) { playback()?.battleUndo?.set(on) ?: run { prefs.battleUndo = on } }
    private var itemPopupsState by mutableStateOf(prefs.itemPopups)
    override val itemPopups get() = itemPopupsState
    override fun setItemPopups(on: Boolean) {
        prefs.itemPopups = on
        itemPopupsState = on
    }
    override val shinyAlert get() = prefs.shinyAlert
    override val shinyHuntCount get() = playback()?.shinyAlert?.count ?: 0
    override val shinyAlertSupported get() = playback()?.shinyAlertSupported(PokeDaisyHost.telemetry.snapshot.value.game) == true
    override val shinyAlertBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_SHINY_ALERT)
    override fun setShinyAlert(on: Boolean) { playback()?.shinyAlert?.set(on) }
    override val uncaughtAlert get() = prefs.uncaughtAlert
    override val uncaughtAlertSupported get() = playback()?.uncaughtAlertSupported(PokeDaisyHost.telemetry.snapshot.value) == true
    override fun setUncaughtAlert(on: Boolean) { playback()?.uncaughtAlert?.set(on) }
    override val raIcons get() = iosPreferences.raIcons
    override fun setRaIcons(on: Boolean) {
        iosPreferences.raIcons = on
        com.pokedaisy.app.companion.ui.AchievementIcons.shown = on
    }

    override val shinyOdds get() = playback()?.shiny?.odds ?: com.pokedaisy.app.companion.data.ShinyOdds.NORMAL
    override val shinyOddsChoices get() = playback()?.shiny?.choices ?: com.pokedaisy.app.companion.data.ShinyOdds.CHOICES
    override val shinyOddsSupported get() = playback()?.shiny?.supported == true
    override val shinyOddsBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_SHINY_ODDS)
    override fun setShinyOdds(odds: Int) { playback()?.shiny?.setOdds(odds) }
    override val dayNightSupported get() = playback()?.dayNightSupported == true
    override val dayNightBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_DAY_NIGHT)
    override val gamePickBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_GAME_PICKER)
    override val hasNotch get() = gameScreen()?.hasNotch == true
    override fun setAvoidNotch(on: Boolean) {
        stored.setAvoidNotch(on)
        gameScreen()?.refreshPicture()
    }
    override val shownRows get() = SharedSetting.available(
        running = game != null, cheats = cheatHost()?.supported == true, gba = romCode != null && !nds,
    )
    fun syncFromPrefs() {
        stored.refresh()
        ffToggle = prefs.ffToggled
        itemPopupsState = prefs.itemPopups
        game?.rewindEnabled = !nds && rewind
        playback()?.autoRefill?.refresh()
        playback()?.battleRetry?.refresh()
        playback()?.battleUndo?.refresh()
        applyPlayback()
        optionsChanged()
        gameScreen()?.refreshPicture()
        gameScreen()?.refreshDsLayout()
    }

    override val gameSettings get() = gameSettingsStore?.takeIf {
        game != null && com.pokedaisy.app.companion.FlaggedFeatures.gameSettings
    }?.control {
        syncFromPrefs()
        onResetGameSettings()
    }

    override val cheats get() = cheatHost()?.list.orEmpty()
    override fun setCheatsEnabled(on: Boolean) {
        if (coop?.refuseCheats(on) == true) return
        stored.setCheatsEnabled(on)
        cheatHost()?.apply()
    }
    override val cheatsBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_CHEATS)
    override val cheatsEditable get() = cheatHost()?.editable == true
    override val cheatsDs get() = nds
    override fun setCheatEnabled(index: Int, on: Boolean) {
        if (coop?.refuseCheats(on) != true) cheatHost()?.setEnabled(index, on)
    }
    override fun addCheat(cheat: com.pokedaisy.app.cheats.Cheat) { cheatHost()?.add(cheat) }
    override fun removeCheat(index: Int) { cheatHost()?.remove(index) }
    override fun removeAllCheats() { cheatHost()?.removeAll() }
    override fun importCheats(onResult: (com.pokedaisy.app.cheats.CheatStore.Import?) -> Unit) {
        val g = game ?: return
        val host = cheatHost() ?: return
        val from = g.view.window?.rootViewController ?: return
        g.uiPaused = true
        g.pause()
        com.pokedaisy.app.game.RomPicker.pickData(from) { path ->
            try { if (path != null && g.isRunning && cheatHost() === host) onResult(runCatching { host.import(path) }.getOrNull()) }
            finally { g.uiPaused = false; g.resume() }
        }
    }

    var optionsChanged: () -> Unit = {}
    override val rewindSupported get() = !nds
    override val rewindBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_REWIND)
    override fun setRewind(on: Boolean) {
        stored.setRewind(on)
        releaseRewind()
        game?.rewindEnabled = !nds && rewind
    }
    var actions: com.pokedaisy.app.companion.GameActions? = null
    var rewindUnavailable: () -> Unit = {}
    fun showRewindDenied() {
        if (coop?.refuseLoad() == true) return
        if (!rewind) rewindUnavailable()
    }
    fun releaseRewind() {
        actions?.release(Hotkeys.Action.REWIND_HOLD)
        game?.revokeRewind()
    }
    override val autoRunBuiltIn get() = hasRunningGame && com.pokedaisy.app.companion.data.gameRunsByItself
    override val runIndoorsSupported get() = !nds && fieldReadable && com.pokedaisy.app.companion.data.GameField.supportsRunIndoors(romCode.orEmpty())
    override val wildEncountersSupported get() = fieldReadable && options()?.wildFlagFound == true ||
        options()?.wildGateFound == true ||
        playback()?.gameBoyFields?.available == true || (nds && fieldReadable)
    override val fieldOptionsBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(
        if (playback()?.gameBoyFields?.available == true) com.pokedaisy.app.companion.NewFeatures.IOS_GB_ENCOUNTERS
        else com.pokedaisy.app.companion.NewFeatures.IOS_FIELD_OPTIONS)
    override val gameplayModifiersBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_GAMEPLAY_MODIFIERS)
    override val hmFreeSupported get() = options()?.hmFreeSupported == true || dsHmSupported()
    override val runningShoesSupported get() = options()?.runningShoesSupported == true
    override val quickHatchSupported get() = quickHatchAvailable()
    override val wildPinSupported get() = PokeDaisyHost.telemetry.snapshot.value.let {
        !it.unsupported && com.pokedaisy.app.companion.data.WildPin.offered(it.guideTables)
    }
    override val levelUpAllSupported get() = levelUpAll()?.supported() == true
    override fun levelUpOffer(done: (com.pokedaisy.app.companion.data.LevelUpOffer?) -> Unit) =
        levelUpAll()?.offer(done) ?: done(null)
    override fun levelUpApply(
        planned: List<com.pokedaisy.app.companion.data.PlannedRaise>,
        rules: com.pokedaisy.app.companion.data.LevelUpRules,
        done: (com.pokedaisy.app.companion.data.LevelUpResult) -> Unit,
    ) = levelUpAll()?.apply(planned, rules, done) ?: done(com.pokedaisy.app.companion.data.LevelUpResult.FAILED)
    override val expShareSupported get() = options()?.expShareSupported == true
    override val expShareModernSupported get() = options()?.expShareSupported == true && options()?.discovery?.exp?.modern != null
    override val expShareGameDivides get() = options()?.expShareGameDivides == true
    override val expShareBuiltIn get() = options()?.expShareBuiltIn == true
    override val levelCapSupported get() = options()?.levelCapSupported == true
    override val levelCapLevel get() = options()?.levelCapNow?.level
    private fun dsCodeModsSupported(): Boolean =
        nds && playback()?.blocked != true && com.pokedaisy.app.companion.data.DsWildRates.supportsCodeMods(romCode)
    override val instantTextSupported get() = options()?.instantTextSupported == true ||
        dsCodeModsSupported() && !com.pokedaisy.app.companion.data.DsInstantText.ownPrinter
    override val reusableTmsSupported get() = options()?.reusableTmsSupported == true || dsCodeModsSupported()
    override val reusableTmsBuiltIn get() = hasRunningGame && (com.pokedaisy.app.companion.data.ReusableTms.builtIn || options()?.reusableTmsBuiltIn == true)
    override val tradeEvolutionsSupported get() = tradeSupported()
    override val tradeEvolutionsBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_TRADE_EVOLUTION)
    override val gameOptionsBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_GAME_OPTIONS)

    override val touchRevision get() = IosTouchPreferences.revision
    override val touchStyle get() = IosTouchPreferences.style
    override fun setTouchStyle(style: TouchControlsStyle) { IosTouchPreferences.style = style }
    override val touchButtons get() = IosTouchPreferences.buttons
    override val touchSkins get() = IosTouchSkins.store.list()
    override val touchSkinsBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_TOUCH_SKINS)
    private fun pauseForFileImport() {
        actions?.cancelTouch()
        game?.let { it.uiPaused = true; it.pause() }
    }
    private fun resumeAfterFileImport() {
        game?.takeIf { it.isRunning }?.let {
            it.uiPaused = false
            if (platform.UIKit.UIApplication.sharedApplication.applicationState == platform.UIKit.UIApplicationState.UIApplicationStateActive) it.resume()
        }
    }
    override val importTouchSkin: (((Pair<String, String>) -> Unit) -> Unit) get() = { done ->
        presentFrom()?.let { from ->
            IosTouchSkins.pick(from, before = ::pauseForFileImport, done = { notice ->
                resumeAfterFileImport()
                notice?.let(done)
            })
        }
    }
    override fun deleteTouchSkin(skin: com.pokedaisy.app.companion.InstalledSkin) = IosTouchSkins.delete(skin.id)
    override val touchXyBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_TOUCH_XY)
    override val touchBadge get() = touchSkinsBadge ?: touchXyBadge ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_GAME_SCREEN)
        ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IPAD_TOUCH)
    override val companionViewBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_GAME_SCREEN)
    override val companionWindow get() = gameScreen()?.takeUnless { it.portrait || it.state.side.windowOverride }?.window
    override fun setCompanionWindow(on: Boolean) { gameScreen()?.window = on }
    override val foldMode get() = if (prefs.foldSeen) prefs.foldMode else null
    override fun setFoldMode(mode: com.pokedaisy.app.companion.FoldMode) {
        prefs.foldMode = mode
        gameScreen()?.refreshFold()
    }
    override val tabletopControlsBottom get() = if (prefs.foldSeen && prefs.foldLayout) prefs.tabletopControlsBottom else null
    override fun setTabletopControlsBottom(on: Boolean) {
        prefs.tabletopControlsBottom = on
        gameScreen()?.refreshFold()
    }
    override val touchStage get() = readTouchStage()
    override val touchStageInOtherOrientation get() = touchStage?.let {
        gameScreen()?.previewStage(otherOrientation = true) ?:
            com.pokedaisy.app.companion.ui.gamePanelLayout(it.h, it.w, it.dp, gameBoy = it.gameBoy, underGame = IosTouchPreferences.underGame, style = IosTouchPreferences.style, ds = it.ds)
    }
    override val touchControlsShown get() = IosTouchPreferences.visible
    override fun setPortraitUnderGame(on: Boolean) = IosTouchPreferences.setUnderGame(on)
    override val uprightUnderGame get() = IosTouchPreferences.underGame
    override fun editTouchLayout() = onEditTouch()
    override val editHudLayout: (() -> Unit)? get() = onEditHud.takeIf { game != null }
    override fun feelVibration(strength: Int) = IosTouchPreferences.feel(strength)

    override val resumeGamesEditable = true
    override val resumeBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IPAD_RESUME)

    override fun setAppTheme(id: Int) = pickTheme(themeById(id))

    override val coopEnabled get() = coop != null
    override val coopSettingsInLibrary get() = true
    override val coopState get() = IosCoopHost.session.link.state.value
    override val coopPairs get() = IosCoopHost.session.pairsList()
    override val coopLock get() = coop?.storyLock?.ui?.value
    override val coopLockActions get() = coop?.storyLock
    // FAST FORWARD TOGETHER (the shared runner, as Android's): its prompts are over the game (CoopGameOverlays), so the speed
    // rows ask through the same gate as every other speed control.
    override val coopSpeed get() = coop?.speedRunner?.speed?.value?.ui?.value
    override val coopSpeedActions get() = coop?.speedRunner?.speed?.value
    override val coopSpeedRules get() = playback()?.coopSpeed?.shared != null
    override fun openCoopSpeedPicker() { coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_FF, true) }

    /**
     * A speed control while a co-op shared speed rules: taken (the game's speed left alone), a press opening FAST FORWARD
     * TOGETHER's pick-list while linked. False = solo, the control works as always.
     */
    fun coopTakesSpeed(control: com.pokedaisy.app.companion.coop.speed.SpeedControl, pressed: Boolean): Boolean {
        val runner = coop?.speedRunner ?: return false
        val connected = IosCoopHost.session.link.state.value is com.pokedaisy.app.companion.coop.CoopState.Connected
        return runner.takes(control, pressed, connected) { speed ->
            speed.openPicker()
            gameScreen()?.hideCompanionForPrompt()
        }
    }

    /**
     * The shared speed ended (link dropped, co-op closed): back to the player's own rules at 1x, FF off without saving it (the
     * player's saved FF stays what it was before the link), no hold left over. The saved GAME SPEED stays the player's.
     */
    fun endSharedSpeed() {
        ffToggle = false
        ffHeld = false
        slowmoHeld = false
        applyPlayback()
    }
    override val coopRelayOnly get() = IosCoopHost.relayOnly
    override val coopRelayValue get() = com.pokedaisy.app.companion.coop.CoopRelay.rowValue(
        iosPreferences.coopRelayUrl, IosCoopHost.defaultRelay,
    )
    override var coopNearbyRange: Int
        get() = iosPreferences.coopNearbyRange
        set(value) { iosPreferences.coopNearbyRange = value }

    override fun setCoopRelayOnly(on: Boolean) {
        IosCoopHost.session.changeRelay { iosPreferences.coopRelayOnly = on }
    }

    override fun coopUnpair(save: com.pokedaisy.app.companion.coop.CoopSaveId) {
        IosCoopHost.session.unpair(save)
    }

    override val gameName: String get() = if (game == null) "" else activeGame.displayName()
    override val romFileName: String get() = romPath.orEmpty().substringAfterLast('/')

    override fun closeGame() = onClose()
    override fun restartGame() = onRestart()

    override val lastBallButton get() = prefs.lastBallButton
    override val lastBallBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_LAST_BALL)
    override fun setLastBallButton(on: Boolean) {
        val ball = playback()?.lastBall
        if (ball != null) ball.set(on) else prefs.lastBallButton = on
    }

    override val battleButtonsBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_BATTLE_BUTTONS)
    override val fieldHudBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_FIELD_HUD)
    override val statesBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IPAD_STATES)

    override val playbackBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IPAD_PLAYBACK)

    private var ffToggle by mutableStateOf(prefs.ffToggled)
    // While a co-op shared speed rules the row shows it (on past 1x), not the player's own FF left underneath.
    override val ffToggled get() = playback()?.coopSpeed?.shared?.let { it > 1f } ?: ffToggle
    private var ffHeld by mutableStateOf(false)
    var slowmoHeld by mutableStateOf(false)
        private set
    val ffActive get() = ffToggle || ffHeld
    fun holdSlowmo(on: Boolean) { if (coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SLOWMO_HOLD, on)) return; slowmoHeld = on; applyPlayback() }
    fun holdFastForward(on: Boolean) { if (coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.FF_HOLD, on)) return; ffHeld = on; applyPlayback() }

    var playbackChanged: () -> Unit = {}
    init {
        stored.changed = { change ->
            when (change) {
                com.pokedaisy.app.companion.PrefsCompanionSettings.Change.PLAYBACK -> applyPlayback()
                com.pokedaisy.app.companion.PrefsCompanionSettings.Change.FIELD_OPTIONS -> optionsChanged()
                com.pokedaisy.app.companion.PrefsCompanionSettings.Change.PICTURE -> gameScreen()?.refreshPicture()
            }
        }
        applyPlayback(); reloadBindings()
    }

    private fun applyPlayback() {
        val game = game ?: return
        val requested = com.pokedaisy.app.companion.PlaybackPolicy.requestedSpeed(ffActive, ffMaxSpeed, slowmoHeld, gameSpeed)
        val clamped = if (nds && !requested.isInfinite() && requested > 0f && requested < 0.5f) 0.5f else requested
        game.speed = if (clamped.isInfinite()) 0.0 else clamped.toDouble()
        game.volume = gameAudioGain(gameVolume, gameMuted)
        game.muted = gameMuted
        val music = ffMusicMode
        game.muteAudioAtSpeed = { speed -> com.pokedaisy.app.companion.PlaybackPolicy.muteFastAudio(speed.toFloat(), music) }
        playbackChanged()
    }

    override fun setFfToggled(on: Boolean) { if (coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_FF, true)) return; ffToggle = on; stored.setFfToggled(on) }
    override fun setFfMaxSpeed(v: Float) { if (!coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_FF_SPEED, true)) stored.setFfMaxSpeed(v) }
    override fun setBattleSpeed(v: Float) { if (!coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_SCENE, true)) stored.setBattleSpeed(v) }
    override fun setTextSpeed(v: Float) { if (!coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_SCENE, true)) stored.setTextSpeed(v) }
    override fun setMenuSpeed(v: Float) { if (!coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_SCENE, true)) stored.setMenuSpeed(v) }
    override fun setBikeSpeed(v: Float) { if (!coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_SCENE, true)) stored.setBikeSpeed(v) }
    override fun setSurfSpeed(v: Float) { if (!coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_SCENE, true)) stored.setSurfSpeed(v) }
    override val gameSpeeds: List<Float> get() = if (nds) IOS_DS_GAME_SPEEDS else super.gameSpeeds
    override val gameSpeed: Float get() {
        if (romPath == null) return 1f
        val raw = d.floatForKey("game_speed:$romPath")
        if (raw in gameSpeeds) return raw
        if (nds && raw > 0f && raw < 0.5f) return 0.5f
        return 1f
    }
    override fun setGameSpeed(v: Float) {
        if (romPath == null || coopTakesSpeed(com.pokedaisy.app.companion.coop.speed.SpeedControl.SETTINGS_GAME_SPEED, true)) return
        val target = if (nds && v > 0f && v < 0.5f) 0.5f else v
        if (target !in gameSpeeds) return
        d.setFloat(target, "game_speed:$romPath"); applyPlayback()
    }

    override val ffMusicModes get() = IOS_FF_MUSIC_MODES
    override val ffMusicMode get() = stored.ffMusicMode.takeIf { it in ffMusicModes } ?: FfMusicMode.SPED_UP
    override fun setFfMusicMode(mode: FfMusicMode) { if (mode in ffMusicModes) stored.setFfMusicMode(mode) }
    override val ffMusicBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_STEADY_MUSIC)
        ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_FF_AUDIO)
    override val speedOptionsBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_SCENE_SPEEDS)
    override val fieldReadable get() = playback()?.fieldReadable == true
    override val fieldMovesReadable get() = playback()?.fieldMovesReadable == true
    override val gameButtonsBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_GAME_BINDINGS)
    override val buttonGroup: GbaControls.Group? get() = when {
        game == null -> null
        nds -> GbaControls.Group.DS
        else -> GbaControls.Group.GBA
    }
    override fun gbaControlBindings() = bindings.gameButtons()
    override fun setGbaControlBinding(btn: GbaControls.Btn, keyName: String) {
        bindings.setGameButton(btn, keyName)
    }
    override fun clearGbaControlBinding(btn: GbaControls.Btn) {
        bindings.clearGameButton(btn)
    }
    override fun resetGbaControls() = bindings.resetGameButtons()
    override fun resetHotkeys() = bindings.resetHotkeys()
    override val dsResolution: Int? get() = if (nds || game == null) prefs.dsResolution else null
    override val dsGpuAvailable: Boolean get() = com.pokedaisy.app.core.PkApiCore.ndsGpuSupported != 0
    override fun setDsResolution(scale: Int) {
        if (!nds && game != null) return
        val clamped = scale.coerceIn(1, 8)
        DsGpuBootGuard.clearRecovered()
        prefs.dsResolution = clamped
        if (clamped > 1 && game != null) {
            DsGpuBootGuard.arm()
        }
        game?.ndsScale = clamped
    }
    override val dsCpuBoost: Boolean? get() = if (nds) prefs.dsCpuBoost else null
    override val dsCpuBoostBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_DS_CPU_BOOST)
    override fun setDsCpuBoost(on: Boolean) {
        if (!nds) return
        prefs.dsCpuBoost = on
        game?.ndsCpuBoost = on
    }
    override val battleZoom: Int? get() = if (nds) prefs.battleZoom else null
    override val battleZoomBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_BATTLE_ZOOM)
    // Gen 4's battles are 2D backdrops with 3D Pokemon on top: zooming them alone would lift them off their ground.
    override val battleZoomWhy: String? get() = com.pokedaisy.app.companion.data.activeGame.let {
        if (it.isDsGame && !it.isGen5) "Black, White and their sequels only" else null
    }
    override fun setBattleZoom(percent: Int) {
        if (!nds) return
        prefs.battleZoom = percent
        game?.ndsBattleZoom = percent
    }

    /** The ZOOM hotkey in a DS battle BATTLE ZOOM works in: its next step, kept as that setting (and shown). False when this
     * isn't such a battle: the hotkey is the field's zoom then. */
    fun battleZoomStep(): Boolean {
        if (!nds || battleZoomWhy != null || !PokeDaisyHost.telemetry.snapshot.value.inBattle) return false
        val steps = com.pokedaisy.app.companion.BattleZoom.STEPS
        val next = steps[(steps.indexOf(prefs.battleZoom).coerceAtLeast(0) + 1) % steps.size]
        setBattleZoom(next)
        return true
    }
    override val dsLayout: com.pokedaisy.app.companion.DsLayout? get() = if (nds) prefs.dsLayout else null
    override val dsLayoutBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_DS_LAYOUT)
    override fun setDsLayout(layout: com.pokedaisy.app.companion.DsLayout) {
        if (!nds) return
        prefs.dsLayout = layout
        gameScreen()?.refreshDsLayout()
    }
    override val dsBorder: Boolean? get() = if (nds) prefs.dsBorder else null
    override fun setDsBorder(on: Boolean) {
        if (!nds) return
        prefs.dsBorder = on
        gameScreen()?.refreshDsLayout()
    }
    override val hotkeyActions get() = com.pokedaisy.app.companion.GameActions.BASIC_ACTIONS + listOf(
        com.pokedaisy.app.Hotkeys.Action.QUICK_MENU,
        com.pokedaisy.app.Hotkeys.Action.ZOOM,
        com.pokedaisy.app.Hotkeys.Action.SOFT_RESET,
        com.pokedaisy.app.Hotkeys.Action.CLOSE_APP,
        com.pokedaisy.app.Hotkeys.Action.FREE_FLIGHT,
        com.pokedaisy.app.Hotkeys.Action.TOUCH_SCREEN,
        com.pokedaisy.app.Hotkeys.Action.DS_LAYOUT,
        com.pokedaisy.app.Hotkeys.Action.THROW_BALL,
    )
    override val quickMenuSupportedActions get() = setOf(
        com.pokedaisy.app.companion.QuickAction.PC, com.pokedaisy.app.companion.QuickAction.FLY, com.pokedaisy.app.companion.QuickAction.FLIGHT,
        com.pokedaisy.app.companion.QuickAction.HEAL, com.pokedaisy.app.companion.QuickAction.FLASH,
        com.pokedaisy.app.companion.QuickAction.REPEL, com.pokedaisy.app.companion.QuickAction.WILD,
        com.pokedaisy.app.companion.QuickAction.BIKE, com.pokedaisy.app.companion.QuickAction.ROD,
        com.pokedaisy.app.companion.QuickAction.SAVE_GAME,
        com.pokedaisy.app.companion.QuickAction.SAVE_STATE, com.pokedaisy.app.companion.QuickAction.LOAD_STATE,
        com.pokedaisy.app.companion.QuickAction.FF, com.pokedaisy.app.companion.QuickAction.TURBO,
        com.pokedaisy.app.companion.QuickAction.COMPANION, com.pokedaisy.app.companion.QuickAction.HUD,
        com.pokedaisy.app.companion.QuickAction.TOUCH_SCREEN, com.pokedaisy.app.companion.QuickAction.SOFT_RESET)
    override fun quickActionBadge(action: com.pokedaisy.app.companion.QuickAction): String? =
        if (action == com.pokedaisy.app.companion.QuickAction.SOFT_RESET)
            com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_QUICK_SOFT_RESET) else null
    override fun rowBadge(setting: com.pokedaisy.app.companion.SharedSetting): String? =
        when (setting) {
            in IOS_SHOWN_ROWS -> com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_SHOWN_SETTINGS)
            com.pokedaisy.app.companion.SharedSetting.SIDE_BARS ->
                com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_SIDE_BARS)
            com.pokedaisy.app.companion.SharedSetting.CAMERA_NOTCH ->
                com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_CAMERA_NOTCH)
            else -> null
        }
    override val quickMenuBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_QUICK_SOFT_RESET)
        ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.REGISTERED_ITEMS)
        ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_GB_FIELD_ACTIONS)
        ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_GB_ENCOUNTERS)
        ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_FLASH)
        ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.QUICK_SAVE_GAME)
        ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_HEAL)
        ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_QUICK_MENU)
    override val hotkeysBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_GAME_HOTKEYS)
    override fun hotkeyBadge(action: Hotkeys.Action): String? = when (action) {
        Hotkeys.Action.TOUCH_SCREEN, Hotkeys.Action.DS_LAYOUT ->
            com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_DS_LAYOUT)
        else -> null
    }
    // Preserve the old triggers as L/R until the player opts in to emulator shortcuts.
    override fun setHotkeysEnabled(on: Boolean) { stored.setHotkeysEnabled(on); reloadBindings() }
    override fun hotkeyBindings() = bindings.hotkeys()
    override fun setHotkeyBinding(action: Hotkeys.Action, keyNames: List<String>?, takeFrom: List<Hotkeys.Action>) {
        bindings.setHotkey(action, keyNames, takeFrom)
    }
    override val clickSound get() = stored.clickSound
    override val clickSoundBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_CLICK_SOUND)
    override fun setClickSound(on: Boolean) = stored.setClickSound(on)
    override val statusBarBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_STATUS_BAR)
    override val performanceBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_PERFORMANCE)
    override val tipsBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_TIPS)
    override val gameAspect get() = stored.gameAspect
    override fun setGameAspect(aspect: GameAspect) {
        if (aspect == GameAspect.WIDE && wideSupported) com.pokedaisy.app.companion.FeatureTips.used(com.pokedaisy.app.companion.TipId.EXPAND)
        stored.setGameAspect(aspect)
    }
    override val wideSupported get() = game?.wideSupported == true && playback()?.blocked != true
    override val pictureBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_EXPAND)
    @kotlin.concurrent.Volatile var cameraRomKey = ""
    override val zoomSteps get() = game?.camera?.zoomFactors().orEmpty()
    override val zoomLevel get() = game?.camera?.level ?: 0
    override fun setZoomLevel(level: Int) = changeZoom(level)
    fun cycleZoom() = changeZoom()

    private fun changeZoom(step: Int? = null) {
        val game = game ?: return
        if (game.expanded) game.camera.changeExpandedZoom(iosPreferences, cameraRomKey, step)
    }

    override val lookAround get() = prefs.lookAround
    override fun setLookAround(on: Boolean) { prefs.lookAround = on; gameScreen()?.refreshPicture() }
    override val expandZoomOnText get() = prefs.expandZoomOnText
    override fun setExpandZoomOnText(on: Boolean) { prefs.expandZoomOnText = on; gameScreen()?.refreshPicture() }
    override val autoZoomText get() = prefs.expandZoomText
    override val autoZoomMenu get() = prefs.expandZoomMenu
    override val autoZoomBattle get() = prefs.expandZoomBattle
    override val autoZoomOther get() = prefs.expandZoomOther
    override fun setAutoZoomText(v: AutoZoomMode) { prefs.expandZoomText = v; gameScreen()?.refreshPicture() }
    override fun setAutoZoomMenu(v: AutoZoomMode) { prefs.expandZoomMenu = v; gameScreen()?.refreshPicture() }
    override fun setAutoZoomBattle(v: AutoZoomMode) { prefs.expandZoomBattle = v; gameScreen()?.refreshPicture() }
    override fun setAutoZoomOther(v: AutoZoomMode) { prefs.expandZoomOther = v; gameScreen()?.refreshPicture() }
    override val overlayChoices get() = IosOverlays.choices.map { (choice, label) -> choice.key to label }
    override val overlay get() = prefs.overlay
    override val overlayRevision get() = IosOverlays.revision
    override val overlayBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_OVERLAY_IMPORTS)
        ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_SCREEN_BORDERS)
    override fun setOverlay(key: String) {
        if (key.isNotEmpty() && com.pokedaisy.app.overlay.OverlayChoice.of(key) == com.pokedaisy.app.overlay.OverlayChoice.None) return
        prefs.overlay = key
        gameScreen()?.refreshPicture()
    }
    override val importOverlay: (((com.pokedaisy.app.companion.OverlayImport.Completed) -> Unit) -> Unit) get() = { done ->
        presentFrom()?.let { from ->
            IosOverlays.pick(from, before = ::pauseForFileImport, done = { completed ->
                resumeAfterFileImport()
                gameScreen()?.refreshPicture()
                completed?.let(done)
            })
        }
    }
    override fun cancelOverlayImport() = IosOverlays.cancel()
    override fun deleteOverlay(id: String) { IosOverlays.delete(id).invokeOnCompletion { gameScreen()?.refreshPicture() } }
    override fun deleteAllOverlays() { IosOverlays.deleteAll().invokeOnCompletion { gameScreen()?.refreshPicture() } }
    override val shadersBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_SCREEN_EFFECTS)
    override val companionShadersBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_COMPANION_EFFECTS)
    override val smoothingBadge get() = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_SCALEFX_SMOOTHING)
        ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_XBR_SMOOTHING)
        ?: com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.IOS_GAME_SMOOTHING)
    override val smoothingModes get() = IosSmoothing.modes
    override val smoothingAvailable get() = smoothingModes.size > 1
    override val smoothing get() = stored.smoothing.takeIf { it in smoothingModes } ?: Smoothing.OFF
    override fun setSmoothing(mode: Smoothing) {
        if (mode in smoothingModes) stored.setSmoothing(mode)
    }
}

/** Shared rows iOS showed only once they had a [com.pokedaisy.app.companion.SharedSetting] id: NEW on iOS's own date. */
private val IOS_SHOWN_ROWS = setOf(
    com.pokedaisy.app.companion.SharedSetting.WILD_PIN,
    com.pokedaisy.app.companion.SharedSetting.LEVEL_UP_ALL,
    com.pokedaisy.app.companion.SharedSetting.SPOILERS,
    com.pokedaisy.app.companion.SharedSetting.HOME_TAB,
    com.pokedaisy.app.companion.SharedSetting.CHALLENGE_ICONS,
    com.pokedaisy.app.companion.SharedSetting.ACHIEVEMENT_POPUPS,
    com.pokedaisy.app.companion.SharedSetting.PROGRESS_POPUPS,
    com.pokedaisy.app.companion.SharedSetting.ITEM_POPUPS,
    com.pokedaisy.app.companion.SharedSetting.TWEAKS,
    com.pokedaisy.app.companion.SharedSetting.DISCORD,
)
