@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package render

import com.pokedaisy.app.companion.ui.openCard
import com.pokedaisy.app.companion.data.save.GbCart.CRYSTAL
import com.pokedaisy.app.companion.data.save.GbCart.YELLOW
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.swipeUp
import com.pokedaisy.app.companion.data.isN3ds
import com.pokedaisy.app.companion.ui.RomPatchFlow
import okio.Path.Companion.toPath
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.SkikoComposeUiTest
import com.pokedaisy.app.companion.data.isGen5
import com.pokedaisy.app.companion.data.save.BoxSlot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.GbaControls
import com.pokedaisy.app.Hotkeys
import com.pokedaisy.app.LibraryActivity
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.SettingsActivity
import com.pokedaisy.app.overlay.BuiltInFrames
import com.pokedaisy.app.overlay.Box
import com.pokedaisy.app.overlay.OverlayChoice
import com.pokedaisy.app.overlay.OverlayGeometry
import com.pokedaisy.app.overlay.OverlayStore
import com.pokedaisy.app.overlay.OverlayWindow
import com.pokedaisy.app.overlay.Sprite
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.pokedaisy.app.SetupState
import com.pokedaisy.app.companion.CompanionSettings
import com.pokedaisy.app.companion.BattleInput
import com.pokedaisy.app.companion.StateSlots
import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_POS_PLAYER_LEFT
import com.pokedaisy.app.companion.data.BATTLE_POS_PLAYER_RIGHT
import com.pokedaisy.app.companion.data.CardStyle
import com.pokedaisy.app.companion.data.isGameBoyGame
import com.pokedaisy.app.companion.data.TrainerCardArt
import com.pokedaisy.app.companion.data.TrainerCardInfo
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN
import com.pokedaisy.app.companion.data.MoveVsFoe
import com.pokedaisy.app.companion.data.GENDER_SYMBOL_FEMALE
import com.pokedaisy.app.companion.data.GENDER_SYMBOL_MALE
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.isPmd
import com.pokedaisy.app.companion.data.ItemView
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.POCKET_ITEMS
import com.pokedaisy.app.companion.data.POCKET_KEY_ITEMS
import com.pokedaisy.app.companion.data.POCKET_POKE_BALLS
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.MemoryReader
import com.pokedaisy.app.companion.data.PokedexSource
import com.pokedaisy.app.companion.data.NATIVE_EMERALD_RETAIL
import com.pokedaisy.app.companion.data.NATIVE_FIRERED_REV1
import com.pokedaisy.app.companion.data.readSaveProgress
import com.pokedaisy.app.companion.data.TypeMatchup
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.expProgress
import com.pokedaisy.app.companion.data.gameCase
import com.pokedaisy.app.companion.data.lookupLocation
import com.pokedaisy.app.companion.data.speciesName
import com.pokedaisy.app.companion.data.TYPE_NONE
import com.pokedaisy.app.companion.data.typeIdOf
import com.pokedaisy.app.companion.data.typeMatchups
import com.pokedaisy.app.companion.data.withMovesVs
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.data.RomRegionMap
import com.pokedaisy.app.companion.data.activeRegionMap
import com.pokedaisy.app.companion.BatteryStatus
import com.pokedaisy.app.companion.DeviceBattery
import com.pokedaisy.app.companion.ui.CompanionScreen
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import okio.Path.Companion.toOkioPath

private val scratch = File(System.getProperty("scratch") ?: "build/scratch").apply { mkdirs() }

/** Slots 0-2 saved (with a stand-in screenshot), the rest empty; slot 1 current. */
class FakeSlots : StateSlots {
    private val thumbs = File(scratch, "thumbs").apply { mkdirs() }

    init {
        // Any 3:2 picture will do for a thumbnail: a party backdrop RomArt rebuilt (romArt()),
        // scaled like a real one (160 wide), else plain stripes.
        val src = sequenceOf("partybg/hns.png", "partybg/firered.png", "partybg/emerald.png")
            .firstNotNullOfOrNull { RomArt.file(android.content.Context().filesDir.toOkioPath(), it) }?.let { ImageIO.read(it.toFile()) }
            ?: BufferedImage(240, 160, BufferedImage.TYPE_INT_RGB).apply {
                for (y in 0 until 160) for (x in 0 until 240) setRGB(x, y, if (y / 2 % 2 == 0) 0xB5B5B5 else 0xA5A5A5)
            }
        val thumb = BufferedImage(160, 106, BufferedImage.TYPE_INT_RGB)
        thumb.createGraphics().apply { drawImage(src, 0, 0, 160, 106, null); dispose() }
        for (i in 0..2) ImageIO.write(thumb, "png", File(thumbs, "ss$i.png"))
    }

    override fun list() = (0..9).map { i ->
        val f = File(thumbs, "ss$i.png")
        StateSlots.Slot(i, f.isFile, 1_790_000_000_000L + i * 3_600_000L, f.takeIf { it.isFile }?.absolutePath)
    }
    override val currentIndex = 1
    override fun requestSave(index: Int) {}
    override fun requestLoad(index: Int) {}
    override fun requestDelete(index: Int) {}
    override fun requestUndoSave() {}
    override fun requestUndoLoad() {}
}

class FakeSettings(showHintsInitially: Boolean = true, initialTabs: List<String>? = null, initialShortcuts: List<String>? = null, oneTap: Boolean = false, expandOffer: Boolean = false,
                   expand: Boolean = false, battleFocus: Boolean = false,
                   coop: com.pokedaisy.app.companion.coop.CoopState? = null,
                   coopPairList: List<com.pokedaisy.app.companion.coop.CoopPair> = emptyList(),
                   lock: com.pokedaisy.app.companion.coop.lock.CoopLockUi? = null,
                   style: com.pokedaisy.app.companion.BattleStyle = com.pokedaisy.app.companion.BattleStyle.GEN4,
                   /** A 3DS game on an Adreno device: 3DS RESOLUTION and 3DS CORE (AZAHAR RF picked, Azahar running). */
                   private val n3ds: Boolean = false) : CompanionSettings {
    private var battleFocusOn = battleFocus
    // LOOK > CUSTOMIZE over the game: its row shows (the shots of the wizard in a game draw it themselves).
    override val customize: (() -> Unit)? get() = {}
    // SEND A BUG REPORT's stand-in (src/shims/AndroidBugReportHost.kt): the companion's, no typing, pictures offered.
    override val bugReports = com.pokedaisy.app.AndroidBugReportHost(Unit, canType = false)
    // SETTINGS FOR: a game with two settings of its own (FF SPEED, REWIND); a tap on the row flips it.
    override val gameSettings = object : com.pokedaisy.app.companion.GameSettingsControl {
        private var own = false
        override val thisGame get() = own
        override fun setThisGame(on: Boolean) { own = on }
        override val overridden = setOf(com.pokedaisy.app.companion.SharedSetting.FF_SPEED, com.pokedaisy.app.companion.SharedSetting.REWIND)
        override fun reset() {}
    }
    // A 3DS game: its two rows (`*-settings-3ds-core`); AZAHAR RF picked while the game runs on Azahar (restart line).
    init { if (n3ds) com.pokedaisy.app.companion.N3dsCore.rfRuns = true } // an Adreno device
    override val n3dsResolution get() = if (n3ds) 3 else null
    override val n3dsCore get() = if (n3ds) com.pokedaisy.app.companion.N3dsCore.AZAHAR_RF else null
    override val n3dsCoreRunning get() = com.pokedaisy.app.companion.N3dsCore.AZAHAR
    override val battleFocus get() = battleFocusOn
    // RAOfflineProxy's row: the stand-in's state (src/shims/RaOfflineProxy.kt), flipped by a tap.
    override val raProxy get() = com.pokedaisy.app.achievements.RaOfflineProxy.choice.value
    override fun setRaProxy(on: Boolean) { com.pokedaisy.app.achievements.RaOfflineProxy.choice.value = com.pokedaisy.app.achievements.RaOfflineProxy.choice.value?.copy(chosen = on) }
    override fun setBattleFocus(on: Boolean) { battleFocusOn = on }
    override val coopLock = lock
    override val coopLockActions = lock?.let {
        object : com.pokedaisy.app.companion.coop.lock.CoopLockActions {
            override fun propose() {}; override fun accept() {}; override fun decline() {}; override fun turnOff() {}
        }
    }
    override val coopEnabled = true
    override val coopLiveRefresh = false
    override val coopState = coop ?: com.pokedaisy.app.companion.coop.CoopState.Off()
    override val coopPairs = coopPairList
    override val coopRelayValue = "BUILT-IN"
    private var relayOnlyOn = false
    override val coopRelayOnly get() = relayOnlyOn
    override fun setCoopRelayOnly(on: Boolean) { relayOnlyOn = on }
    private var oneTapOn = oneTap
    private var styleNow = style
    override val battleStyle get() = styleNow
    override fun setBattleStyle(style: com.pokedaisy.app.companion.BattleStyle) { styleNow = style }
    override val oneTapMoves get() = oneTapOn
    var battleInfoOn = previewBattleInfo
    override val battleInfo get() = battleInfoOn
    override fun setBattleInfo(on: Boolean) { battleInfoOn = on }
    private var battleInfoFirstOn = false
    override val battleInfoFirst get() = battleInfoFirstOn
    override fun setBattleInfoFirst(on: Boolean) { battleInfoFirstOn = on }
    private var battleSuggestionsFirstOn = false
    override val battleSuggestionsFirst get() = battleSuggestionsFirstOn
    override fun setBattleSuggestionsFirst(on: Boolean) { battleSuggestionsFirstOn = on }
    override fun setOneTapMoves(on: Boolean) { oneTapOn = on }
    // The preview turns BATTLE COACH on with ONE-TAP MOVES, so the one-tap shots show both (in the app they are apart).
    private var coachOn = oneTap
    override val battleCoach get() = coachOn
    override fun setBattleCoach(on: Boolean) { coachOn = on }
    private val offer = androidx.compose.runtime.mutableStateOf(expandOffer)
    override val expandOffer get() = offer.value
    override fun answerExpandOffer(turnOn: Boolean) { offer.value = false }
    private var ffSpeed = 4f
    private var ff = false
    private var music = com.pokedaisy.app.companion.FfMusicMode.STEADY
    private var touch = com.pokedaisy.app.companion.TouchControlsStyle()
    private var hints = showHintsInitially
    override val ffMaxSpeed get() = ffSpeed
    override fun setFfMaxSpeed(v: Float) { ffSpeed = v }
    override val ffToggled get() = ff
    override fun setFfToggled(on: Boolean) { ff = on }
    override val ffMusicMode get() = music
    override fun setFfMusicMode(mode: com.pokedaisy.app.companion.FfMusicMode) { music = mode }
    private var ffModeValue = com.pokedaisy.app.companion.FfMode.SMART
    override val ffMode get() = ffModeValue
    override fun setFfMode(mode: com.pokedaisy.app.companion.FfMode) { ffModeValue = mode }
    override val touchStyle get() = touch
    override fun setTouchStyle(style: com.pokedaisy.app.companion.TouchControlsStyle) { touch = style }
    // SCENE SPEEDS: battles at 2x, the rest SAME; AUTO-RUN on (the preview's game is one the field reads know).
    private var sceneBattle = 2f
    private var sceneText = 0f
    private var sceneMenu = 0f
    override val battleSpeed get() = sceneBattle
    override fun setBattleSpeed(v: Float) { sceneBattle = v }
    override val textSpeed get() = sceneText
    override fun setTextSpeed(v: Float) { sceneText = v }
    override val menuSpeed get() = sceneMenu
    private var sceneBike = 3f
    private var sceneSurf = 0f
    override val bikeSpeed get() = sceneBike
    override fun setBikeSpeed(v: Float) { sceneBike = v }
    override val surfSpeed get() = sceneSurf
    override fun setSurfSpeed(v: Float) { sceneSurf = v }
    override val fieldMovesReadable get() = true
    override fun setMenuSpeed(v: Float) { sceneMenu = v }
    override val fieldReadable get() = true
    private var autoRunOn = true
    override val autoRun get() = autoRunOn
    override fun setAutoRun(on: Boolean) { autoRunOn = on }
    private var runIndoorsOn = false
    override val runIndoors get() = runIndoorsOn
    override fun setRunIndoors(on: Boolean) { runIndoorsOn = on }
    override val runIndoorsSupported get() = true
    override val tradeEvolutionsSupported get() = true
    override val quickHatchSupported get() = true
    override val wildPinSupported get() = true
    private var volumePercent = 70
    override val gameVolume get() = volumePercent
    override fun setGameVolume(percent: Int) { volumePercent = percent }
    private var wildPercent = 50
    override val wildEncounters get() = wildPercent
    override fun setWildEncounters(percent: Int) { wildPercent = percent }
    override val wildEncountersSupported get() = true
    private var flyStyleValue = com.pokedaisy.app.companion.FlyStyle.SCENIC
    override val flyStyle get() = flyStyleValue
    override fun setFlyStyle(style: com.pokedaisy.app.companion.FlyStyle) { flyStyleValue = style }
    override val flyStyleSupported get() = com.pokedaisy.app.companion.data.activeGame == com.pokedaisy.app.companion.data.GameKind.FIRERED
    private var vehicle = com.pokedaisy.app.companion.data.FlightVehicle.BIRD
    override val flightVehicle get() = vehicle
    override fun setFlightVehicle(v: com.pokedaisy.app.companion.data.FlightVehicle) { vehicle = v }
    private var ride = com.pokedaisy.app.companion.data.RideVehicle.MOTORCYCLE
    override val rideVehicle get() = ride
    override fun setRideVehicle(v: com.pokedaisy.app.companion.data.RideVehicle) { ride = v }
    private var reusableTmsOn = false
    override val reusableTms get() = reusableTmsOn
    override fun setReusableTms(on: Boolean) { reusableTmsOn = on }
    override val reusableTmsSupported get() = true
    private var hmFreeOn = false
    override val hmFree get() = hmFreeOn
    override fun setHmFree(on: Boolean) { hmFreeOn = on }
    override val hmFreeSupported get() = true
    private var expShareMode = com.pokedaisy.app.companion.data.ExpShare.Mode.OFF
    override val expShare get() = expShareMode
    override fun setExpShare(mode: com.pokedaisy.app.companion.data.ExpShare.Mode) { expShareMode = mode }
    override val expShareSupported get() = true
    override val expShareModernSupported get() = true
    override val expShareBuiltIn get() = expShareByGame
    private var levelCapOn = false
    override val levelCap get() = levelCapOn
    override fun setLevelCap(on: Boolean) { levelCapOn = on }
    override val levelCapSupported get() = true
    override val levelCapLevel get() = 14
    private var repelRefillOn = false
    override val repelRefill get() = repelRefillOn
    override fun setRepelRefill(on: Boolean) { repelRefillOn = on }
    override val repelRefillSupported get() = true
    private var shinyAlertOn = false
    override val shinyAlert get() = shinyAlertOn
    override fun setShinyAlert(on: Boolean) { shinyAlertOn = on }
    override val shinyHuntCount get() = 312
    override val shinyAlertSupported get() = true
    private var uncaughtAlertOn = false
    override val uncaughtAlert get() = uncaughtAlertOn
    override fun setUncaughtAlert(on: Boolean) { uncaughtAlertOn = on }
    override val uncaughtAlertSupported get() = true
    private var beepOn = true
    override val lowHpBeep get() = beepOn
    override fun setLowHpBeep(on: Boolean) { beepOn = on }
    override val lowHpBeepSupported get() = true
    private var poisonOn = true
    override val fieldPoison get() = poisonOn
    override fun setFieldPoison(on: Boolean) { poisonOn = on }
    override val fieldPoisonSupported get() = true
    private var catchOn = true
    override val alwaysCatch get() = catchOn
    override fun setAlwaysCatch(on: Boolean) { catchOn = on }
    override val alwaysCatchSupported get() = true
    // GAME CLOCK: NIGHT picked; SEASON in the Gen 5 games (-Pgame=BLACK).
    private var clockPick = com.pokedaisy.app.companion.data.GameClock.Time.NIGHT.id
    private var seasonPick = com.pokedaisy.app.companion.data.GameClock.Season.WINTER.id
    override val hasGameClock get() = true
    override val gameSeasons get() = with(com.pokedaisy.app.companion.data.GameClockKinds) { com.pokedaisy.app.companion.data.activeGame.hasSeasons }
    override val gameClock get() = clockPick
    override fun setGameClock(id: Int) { clockPick = id }
    // SET CLOCK: Gold, Silver and Crystal (-Pgame=CRYSTAL).
    override val clockSettable get() = com.pokedaisy.app.companion.data.Gen2Clock.supported(com.pokedaisy.app.companion.data.activeGame)
    override fun setClockFromDevice(done: (com.pokedaisy.app.companion.data.Gen2Clock.Result) -> Unit) =
        done(com.pokedaisy.app.companion.data.Gen2Clock.Result.SET)
    override val gameSeason get() = seasonPick
    override fun setGameSeason(id: Int) { seasonPick = id }
    private var fishOn = false
    override val easyFishing get() = fishOn
    override fun setEasyFishing(on: Boolean) { fishOn = on }
    override val easyFishingSupported get() = true
    private var mirageOn = false
    override val mirageIsland get() = mirageOn
    override fun setMirageIsland(on: Boolean) { mirageOn = on }
    override val mirageIslandSupported get() = true
    private var textClickOn = true
    override val textClick get() = textClickOn
    override fun setTextClick(on: Boolean) { textClickOn = on }
    override val textClickSupported get() = true
    private var nicknamesOff = false
    override val skipNicknames get() = nicknamesOff
    override fun setSkipNicknames(on: Boolean) { nicknamesOff = on }
    override val skipNicknamesSupported get() = true
    private var battleRetryOn = false
    override val battleRetry get() = battleRetryOn
    override fun setBattleRetry(on: Boolean) { battleRetryOn = on }
    override val levelUpAllSupported get() = true
    override fun levelUpOffer(done: (com.pokedaisy.app.companion.data.LevelUpOffer?) -> Unit) = done(previewLevelUpOffer())
    private var shinyOddsValue = com.pokedaisy.app.companion.data.ShinyOdds.NORMAL
    override val shinyOdds get() = shinyOddsValue
    override fun setShinyOdds(odds: Int) { shinyOddsValue = odds }
    override val shinyOddsChoices get() = com.pokedaisy.app.companion.data.ShinyOdds.CHOICES
    override val shinyOddsSupported get() = com.pokedaisy.app.companion.data.activeGame == com.pokedaisy.app.companion.data.GameKind.FIRERED ||
        com.pokedaisy.app.companion.data.activeGame == com.pokedaisy.app.companion.data.GameKind.EMERALD
    override val autoRunBuiltIn get() = com.pokedaisy.app.companion.data.gameRunsByItself
    override val reusableTmsBuiltIn get() = com.pokedaisy.app.companion.data.ReusableTms.builtIn
    // PLAYER LOOK: the other games' heroes kept, the player in their own.
    private var lookWorn: String? = null
    override val playerLookSupported get() = true
    override val playerLooks get() =
        (if (com.pokedaisy.app.companion.data.activeGame == com.pokedaisy.app.companion.data.GameKind.EMERALD) listOf("RED", "LEAF", "MAY", "RS_BRENDAN", "RS_MAY", "GOLD", "KRIS")
        else listOf("LEAF", "BRENDAN", "MAY", "RS_BRENDAN", "RS_MAY", "GOLD", "KRIS")) + listOf("MON:25", "MON:258", "MON:384")
    override fun playerLookLabel(name: String) = when (name) { "MON:25" -> "PIKACHU"; "MON:258" -> "MUDKIP"; "MON:384" -> "RAYQUAZA"; else -> super.playerLookLabel(name) }
    override val playerLook get() = lookWorn
    override val playerLookOwn get() =
        if (com.pokedaisy.app.companion.data.activeGame == com.pokedaisy.app.companion.data.GameKind.EMERALD) "BRENDAN" else "RED"
    override fun setPlayerLook(look: String?) { lookWorn = look }
    override val rivalLookSupported get() = com.pokedaisy.app.companion.data.activeGame == com.pokedaisy.app.companion.data.GameKind.EMERALD
    private var rivalOn = true
    override val rivalLook get() = rivalOn
    override fun setRivalLook(on: Boolean) { rivalOn = on }
    private var followerOn = false
    override val followerSupported get() = true
    override val followerReady get() = true
    override val follower get() = followerOn
    override fun setFollower(on: Boolean) { followerOn = on }
    private var dayNightOn = false
    override val dayNightSupported get() = true
    override val dayNight get() = dayNightOn
    override fun setDayNight(on: Boolean) { dayNightOn = on }
    private var textOn: String? = null
    override val textLooks get() =
        listOf(if (com.pokedaisy.app.companion.data.activeGame == com.pokedaisy.app.companion.data.GameKind.EMERALD) "FIRERED" else "EMERALD")
    override val textLook get() = textOn
    override fun setTextLook(style: String?) { textOn = style }
    override fun gbaControlBindings() = GbaControls.Btn.entries.associateWith {
        listOf(when (it) { GbaControls.Btn.X, GbaControls.Btn.START_2, GbaControls.Btn.TO_COMPANION -> "BUTTON_X"; GbaControls.Btn.Y, GbaControls.Btn.SELECT_2 -> "BUTTON_Y"; else -> "BUTTON_${it.name}" })
    }
    override fun setGbaControlBinding(btn: GbaControls.Btn, keyName: String) {}
    // The shots' games are GBA ones (a DS game's rows: X / Y).
    override val buttonGroup get() = GbaControls.Group.GBA
    override val keyCapture get() = previewCapture
    private var hotkeysOn = true
    override val hotkeysEnabled get() = hotkeysOn
    override fun setHotkeysEnabled(on: Boolean) { hotkeysOn = on }
    // SAVE STATE on X, so picking X elsewhere shows the KEY IN USE confirm.
    override fun hotkeyBindings() = Hotkeys.Action.entries.associateWith { if (it == Hotkeys.Action.SAVE_STATE) listOf("BUTTON_X") else listOf("BUTTON_Y") }
    override fun setHotkeyBinding(action: Hotkeys.Action, keyNames: List<String>?, takeFrom: List<Hotkeys.Action>) {}
    override fun restartGame() {}
    override fun closeGame() {}
    override val canCloseCompanion = true   // the Thor: two screens, so SETTINGS shows CLOSE COMPANION
    override val showHints get() = hints
    override fun setShowHints(on: Boolean) { hints = on }
    private var click = true
    override val clickSound get() = click
    override fun setClickSound(on: Boolean) { click = on }
    private var bar = false
    override val statusBar get() = bar
    override fun setStatusBar(on: Boolean) { bar = on }
    private var aspect = if (expand) com.pokedaisy.app.companion.GameAspect.WIDE else com.pokedaisy.app.companion.GameAspect.ORIGINAL
    override val gameAspect get() = aspect
    override fun setGameAspect(aspect: com.pokedaisy.app.companion.GameAspect) { this.aspect = aspect }
    // The Thor's top screen: 6.75 px a GBA pixel at 1x, then 5 / 4 / 3 (WideCamera.levelsFor).
    private var zoom = 1
    override val zoomSteps get() = listOf(1f, 1.35f, 1.6875f, 2.25f)
    override val zoomLevel get() = zoom
    override fun setZoomLevel(level: Int) { zoom = level }
    private var colors = false
    override val gbaColors get() = colors
    override fun setGbaColors(on: Boolean) { colors = on }
    private var unlit = false
    override val unlitScreen get() = unlit
    override fun setUnlitScreen(on: Boolean) { unlit = on }
    private var filter = com.pokedaisy.app.companion.ScreenFilter.NONE
    override val screenFilter get() = filter
    override fun setScreenFilter(filter: com.pokedaisy.app.companion.ScreenFilter) { this.filter = filter }
    private var grid = com.pokedaisy.app.companion.GridStrength.MEDIUM
    override val gridStrength get() = grid
    override fun setGridStrength(strength: com.pokedaisy.app.companion.GridStrength) { grid = strength }
    private var smooth = com.pokedaisy.app.companion.Smoothing.OFF
    override val smoothing get() = smooth
    override fun setSmoothing(mode: com.pokedaisy.app.companion.Smoothing) { smooth = mode }
    private var overlayKey = ""
    override val overlayChoices get() = listOf("" to "NONE", "builtin:DAISY" to "DAISY", "builtin:BEZEL" to "BEZEL", "user:wood-frame" to "WOOD FRAME")
    override val overlay get() = overlayKey
    override fun setOverlay(key: String) { overlayKey = key }
    private var onCompanion = true
    override val companionShaders get() = onCompanion
    override fun setCompanionShaders(on: Boolean) { onCompanion = on }
    // The Thor: SWAP SCREENS shows, and HIDE BATTLE MENU (on, its default) in FireRed / Emerald.
    override val hasSecondScreen = true
    private var hideMenu = true
    override val hideBattleMenu get() = hideMenu
    override fun setHideBattleMenu(on: Boolean) { hideMenu = on }
    private var swap = false
    override val swapScreens get() = swap
    override fun setSwapScreens(on: Boolean) { swap = on }
    // COMPANION BUTTON, as in a DS game on the Thor (its switch under the touch screen on the second display).
    private var button = com.pokedaisy.app.companion.CompanionButton.ON
    override val companionButton get() = button
    override fun setCompanionButton(value: com.pokedaisy.app.companion.CompanionButton) { button = value }
    // SETTINGS > CHEATS: three cheats, one of them on; the master switch on.
    private var cheatsOn = true
    private var cheatList = previewCheats()
    override val cheats get() = cheatList
    override val cheatsEnabled get() = cheatsOn
    override fun setCheatsEnabled(on: Boolean) { cheatsOn = on }
    override fun setCheatEnabled(index: Int, on: Boolean) {
        cheatList = cheatList.toMutableList().also { it[index] = it[index].copy(enabled = on) }
    }
    // The running game's name, as the Library would give it.
    override val gameName get() = when (activeGame) {
        GameKind.EMERALD -> "Pokémon Emerald"
        GameKind.FIRERED -> "Pokémon FireRed"
        else -> activeGame?.name?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Pokémon FireRed"
    }
    override val romFileName = "firered-hack.gba"
    private var tabs = initialTabs ?: com.pokedaisy.app.companion.DEFAULT_COMPANION_TABS
    override val companionTabs get() = tabs
    override fun setCompanionTabs(tabs: List<String>) { this.tabs = tabs }
    private var cards = com.pokedaisy.app.companion.HomeTab.DEFAULT_CARDS
    private var places = initialShortcuts ?: com.pokedaisy.app.companion.HomeTab.DEFAULT_SHORTCUTS
    override val homeCards get() = cards
    override fun setHomeCards(cards: List<String>) { this.cards = cards }
    override val homeShortcuts get() = places
    override fun setHomeShortcuts(places: List<String>) { this.places = places }
    override fun guideNoticeAccepted(game: String) = true
    override fun acceptGuideNotice(game: String) {}
}

/** `-PmonIcons` icon sheets, relative to the app's assets dir (the render working dir); null when unset.
 * The docs render (DocsShots.kt) draws invented creatures instead. */
fun monIcon(species: Int): String? = if (docsMode) creatureIcon(species) else
    System.getProperty("monIcons").orEmpty().takeIf { it.isNotBlank() }?.let { "$it/$species.png" }

/** [snapshot] with the PC's boxes: box 1 nearly full (two gaps), box 2 a few, the rest empty; the default wallpapers. */
fun boxesSnapshot(): SnapshotView {
    val base = snapshot()
    fun mon(species: Int, level: Int) = base.party[species % 2].copy(
        species = species, name = speciesName(species), level = level, hp = 20 + level, maxHp = 20 + level, status = "",
        iconAsset = monIcon(species), exp = expProgress(species, level, 0L),
    )
    val first = listOf(1, 4, 7, 10, 13, 16, 19, 21, 23, 25, 27, 29, 0, 35, 37, 39, 41, 43, 46, 48, 0, 52, 54, 56, 58, 60, 63, 66, 69, 72)
    val boxes = (0 until 14).map { b ->
        val mons = when (b) {
            // The first holds an item (the window's last line); it and the fourth are shiny (the cell's gold and sparkle).
            0 -> first.mapIndexed { i, sp -> if (sp == 0) null else mon(sp, 5 + i).copy(heldItemId = if (i == 0) 13 else 0, shiny = i == 0 || i == 3) }
            1 -> List(30) { i -> listOf(74, 77, 79, 81, 84).getOrNull(i / 3)?.takeIf { i % 3 == 0 }?.let { mon(it, 20 + i) } }
            else -> List(30) { null }
        }
        com.pokedaisy.app.companion.data.BoxView("BOX${b + 1}", b % 4, mons)
    }
    return base.copy(pcBoxes = com.pokedaisy.app.companion.data.BoxesView(0, boxes))
}

/** [boxesSnapshot] with six in the party (its own, round again), so WITHDRAW goes to SWAP's pick. */
fun fullPartyBoxesSnapshot(): SnapshotView = boxesSnapshot().let { s ->
    s.copy(party = List(6) { i -> s.party[i % s.party.size].copy(personality = i + 1L) })
}

fun snapshot() = SnapshotView(
    connected = true, facingDirection = "down", x = 12, y = 7, game = activeGame,
    // Highlight in the region-map image's own 240x160 coordinates.
    // MAPSEC 0x58 (Pallet Town in FireRed) through the data layer, so a game
    // without region data (Odyssey) renders what it really would.
    location = lookupLocation(0x58), regionMapSectionId = 0x58,
    party = listOf(
        MonView(
            4, "CHARMANDER", 12, 30, 35, "", listOf("Fire"), null, GENDER_SYMBOL_MALE,
            moves = listOf(
                MoveView("Scratch", "Normal", 35, 40, id = 10), MoveView("Growl", "Normal", 40, 0, id = 45),
                MoveView("Ember", "Fire", 25, 40, id = 52), MoveView("Metal Claw", "Steel", 35, 50, id = 232),
            ),
            weaknesses = listOf(TypeMatchup("Water", "2x", 200), TypeMatchup("Ground", "2x", 200), TypeMatchup("Rock", "2x", 200)),
            resistances = listOf(
                TypeMatchup("Fire", "½x", 50), TypeMatchup("Grass", "½x", 50), TypeMatchup("Ice", "½x", 50),
                TypeMatchup("Bug", "½x", 50), TypeMatchup("Steel", "½x", 50),
            ),
        ),
        MonView(
            16, "PIDGEY", 9, 5, 26, "PSN", listOf("Normal", "Flying"), null, GENDER_SYMBOL_FEMALE,
            moves = listOf(MoveView("Tackle", "Normal", 35, 35, id = 33), MoveView("Sand-Attack", "Ground", 15, 0, id = 28), MoveView("Gust", "Flying", 35, 40, id = 16)),
            weaknesses = listOf(TypeMatchup("Electric", "2x", 200), TypeMatchup("Ice", "2x", 200), TypeMatchup("Rock", "2x", 200)),
            resistances = listOf(TypeMatchup("Grass", "½x", 50), TypeMatchup("Bug", "½x", 50)),
            immunities = listOf(TypeMatchup("Ground", "0x", 0), TypeMatchup("Ghost", "0x", 0)),
        ),
    // Names through the data layer, so they carry the game's own casing.
    ).map { mon ->
        mon.copy(
            name = speciesName(mon.species), iconAsset = monIcon(mon.species),
            exp = expProgress(mon.species, mon.level, if (mon.species == 4) 1_100L else 500L),
            moves = mon.moves.map { it.copy(name = gameCase(it.name)) },
        )
    },
    items = listOf(
        ItemView(13, "Potion", 3, null, POCKET_ITEMS, "A small spray that heals a little HP (preview text)."),
        ItemView(4, "Poké Ball", 10, null, POCKET_POKE_BALLS),
        ItemView(349, "Oak's Parcel", 1, null, POCKET_KEY_ITEMS),
    ),
)

/** EXP SHARE's row in a game that shares EXP by itself (ON, greyed). */
private val expShareByGameState = androidx.compose.runtime.mutableStateOf(false)
internal var expShareByGame: Boolean
    get() = expShareByGameState.value
    set(v) { expShareByGameState.value = v }

/** Companion SETTINGS' QUALITY OF LIFE page opened (its rows live there, off HOME). */
/** SETTINGS' row [label], opening the page it's on first where it isn't on HOME (SETTINGS_PAGES). */
fun SkikoComposeUiTest.settingRow(label: String): androidx.compose.ui.test.SemanticsNodeInteraction {
    if (onAllNodesWithText(label, ignoreCase = true).fetchSemanticsNodes().isEmpty()) {
        val page = com.pokedaisy.app.companion.ui.SETTINGS_PAGES.entries.first { label in it.value }.key
        onNodeWithText(page, ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        mainClock.advanceTimeBy(300)
    }
    return onNodeWithText(label, ignoreCase = true)
}

private fun SkikoComposeUiTest.openQol() {
    onNodeWithText(com.pokedaisy.app.companion.i18n.tr("QUALITY OF LIFE")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
}

class Shot(
    val name: String,
    val w: Int,
    val h: Int,
    val density: Float,
    val content: () -> (@Composable () -> Unit),
    val action: SkikoComposeUiTest.() -> Unit = {},
)

/** The `*-battle-noinfo` shot: BATTLE INFO off. */
var previewBattleInfo = true

/** The companion's rebind capture (FakeSettings hands it out): the `*-capture` shots press keys into it. */
var previewCapture = com.pokedaisy.app.companion.KeyCapture()

/** Holds [keys] down in [previewCapture] (as the game's activity would pass them on); [release] lets them go. */
fun SkikoComposeUiTest.pressKeys(vararg keys: Int, release: Boolean = false) {
    runOnIdle {
        keys.forEach { previewCapture.onKey(it, true) }
        if (release) keys.forEach { previewCapture.onKey(it, false) }
    }
    waitForIdle()
}

/** The floating jobs ([com.pokedaisy.app.companion.ui.BackgroundTasks]): the covers pass halfway and a cloud sync, or ended. */
fun SkikoComposeUiTest.previewBackgroundTasks(finished: Boolean = false) {
    val tasks = com.pokedaisy.app.companion.ui.BackgroundTasks
    runOnIdle {
        tasks.start(tasks.COVERS, com.pokedaisy.app.companion.i18n.tr("FETCHING COVERS")).progress(12, 40, "Pokémon FireRed")
        if (!finished) tasks.start(tasks.CLOUD, com.pokedaisy.app.companion.i18n.tr("CLOUD SYNC")).progress(3, 9, "Pokémon Emerald")
    }
    mainClock.advanceTimeBy(1500)
    if (finished) {
        runOnIdle { tasks.tasks.first().let { tasks.finish(it, com.pokedaisy.app.companion.i18n.tr("DONE — {0} ROM(S) CHECKED, {1} NEW COVER(S)", 40, 31)) } }
        mainClock.advanceTimeBy(100)
    }
}

/** The device's BACK for the shot being rendered; the `*-back` shots press it. */
var previewBack = com.pokedaisy.app.companion.ui.CompanionBack()

fun SkikoComposeUiTest.pressBack() {
    runOnIdle { previewBack.back() }
    waitForIdle()
}

/** An invented kit's guide.txt, as docs/game-kits/README.md describes it. */
private val KIT_GUIDE = """
    # Where is
    ## KEY ITEMS
    What you need to get past the old mill.
    ### The lantern
    hint: Somebody by the river has no use for it any more.
    has: flag 1
    The miller gives it to you once you bring back the lost cart.

    The cart is in the reeds south of the bridge.
    ### The ferry pass
    hint: Ask at the harbour.
    The harbour master hands it over after the third badge.
    ## MACHINES
    ### The quiet one in the attic
    It's behind the curtain.
    # Tips
    ## BEFORE THE FIRST GYM
    ### Train on the hill
    The grass on top has stronger ones than the road.
""".trimIndent()

/** L2 / R2 as the game's activity hands them over; each must be taken, or the game would get it. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
private fun SkikoComposeUiTest.pressTriggers(keys: com.pokedaisy.app.companion.ui.CompanionKeys, vararg pressed: String) {
    pressed.forEach { name ->
        waitForIdle()
        check(runOnIdle { keys.key(com.pokedaisy.app.companion.ui.MenuKey.valueOf(name)) }) { "SETTINGS didn't take $name" }
    }
    waitForIdle()
}

fun companion(
    tab: String,
    mon: Int? = null,
    busy: Boolean = false,
    hints: Boolean = true,
    battery: BatteryStatus = BatteryStatus(76, charging = false),
    cardBack: Boolean = false,
    oneTap: Boolean = false,
    expandOffer: Boolean = false,
    /** The ITEMS tab's USE / GIVE ([PreviewItemUse]): its row marks and party picks. */
    items: Boolean = false,
    /** With [items]: TAKE finds no room in the bag. */
    bagFull: Boolean = false,
    expand: Boolean = false,
    /** SETTINGS opened on this row, as after SWAP SCREENS. */
    settingsRow: String? = null,
    /** SETTINGS > BATTLE STYLE. */
    style: com.pokedaisy.app.companion.BattleStyle = com.pokedaisy.app.companion.BattleStyle.GEN4,
    /** SETTINGS > TAB BAR's pick (null: the default five). */
    barTabs: List<String>? = null,
    /** HOME's shortcut places ([com.pokedaisy.app.companion.HomeTab.DEFAULT_SHORTCUTS] when null). */
    shortcuts: List<String>? = null,
    /** SETTINGS > BATTLE FOCUS. */
    battleFocus: Boolean = false,
    /** CO-OP: the link's state and the pairings SETTINGS shows. */
    coop: com.pokedaisy.app.companion.coop.CoopState? = null,
    coopPairList: List<com.pokedaisy.app.companion.coop.CoopPair> = emptyList(),
    lock: com.pokedaisy.app.companion.coop.lock.CoopLockUi? = null,
    /** A 3DS game's rows in SETTINGS (3DS RESOLUTION, 3DS CORE). */
    n3ds: Boolean = false,
    partyStorage: Boolean = false,
    /** With [items]: the PC's items (a Game Boy game's): the bag's PC button switches the list to them. */
    pcItems: Boolean = false,
    /** TAB BAR > SHOW AS ICONS, POSITION, SIZE COMPACT. */
    tabIcons: Boolean = false,
    /** SHOW AS PLAIN ICONS (with [tabIcons]). */
    plainIcons: Boolean = false,
    /** SHOW AS ICONS + NAMES (with [tabIcons]). */
    namedIcons: Boolean = false,
    tabPlace: com.pokedaisy.app.companion.ui.theme.TabBarPlace = com.pokedaisy.app.companion.ui.theme.TabBarPlace.BOTTOM,
    tabCompact: Boolean = false,
    /** The MAP's FLY ([PreviewFly]). */
    fly: com.pokedaisy.app.companion.FlyAction? = null,
    /** The game's buttons on the companion (L2 / R2 in SETTINGS). */
    keys: com.pokedaisy.app.companion.ui.CompanionKeys? = null,
    /** A DS game's double battles have the battle buttons ([BattleInput.doubles]), with this target screen up. */
    doubles: Boolean = false,
    target: (() -> com.pokedaisy.app.companion.data.TargetScreen?)? = null,
    snap: () -> SnapshotView = ::snapshot,
): () -> (@Composable () -> Unit) = {
    previewCapture = com.pokedaisy.app.companion.KeyCapture()
    com.pokedaisy.app.companion.ui.theme.CustomLook.changeTabIcons(tabIcons, plainIcons, namedIcons)
    com.pokedaisy.app.companion.ui.theme.CustomLook.changeTabBar(tabPlace, tabCompact)
    DeviceBattery.status.value = battery
    val sv = snap().let { s -> if (pcItems) s.copy(pcItems = s.items.take(3).map { it.copy(quantity = 7) }) else s }
    val back = com.pokedaisy.app.companion.ui.CompanionBack().also { previewBack = it }
    val content: @Composable () -> Unit = {
        CompanionScreen(
            sv, FakeSlots(), FakeSettings(hints, initialTabs = barTabs, initialShortcuts = shortcuts, oneTap = oneTap, expandOffer = expandOffer, expand = expand, battleFocus = battleFocus, coop = coop, coopPairList = coopPairList, lock = lock, style = style, n3ds = n3ds), FakeBattleInput(busy, doubles, target), initialTab = tab,
            initialMonIndex = mon, initialCardBack = cardBack, back = back, keys = keys, initialSettingsRow = settingsRow, itemUse = if (items) PreviewItemUse(sv.party, bagFull, partyStorage, pcItems) else null, fly = fly,
            quickActions = PreviewQuick(),
        )
    }
    content
}

/** HOME's shortcuts that run a QUICK MENU action: the switches flip, the rest does nothing (two screens: no COMPANION). */
class PreviewQuick : com.pokedaisy.app.companion.ui.QuickActions {
    private var wild = 100
    private var ff = false
    override fun offered(action: com.pokedaisy.app.companion.QuickAction) =
        action != com.pokedaisy.app.companion.QuickAction.COMPANION && action != com.pokedaisy.app.companion.QuickAction.TOUCH_SCREEN
    override fun run(action: com.pokedaisy.app.companion.QuickAction) {
        if (action == com.pokedaisy.app.companion.QuickAction.WILD) wild = 100 - wild
        if (action == com.pokedaisy.app.companion.QuickAction.FF) ff = !ff
        if (action == com.pokedaisy.app.companion.QuickAction.CLOCK) menu?.startClock(clock)
    }
    override fun wildEncounters() = wild
    override fun fastForward() = ff
    // CLOCK: a Friday, 20:15.
    private var clock = com.pokedaisy.app.companion.data.Gen2Clock.Reading(21 * 86_400L, 5 * 86_400L + 20 * 3600L + 15 * 60)
    private var menu: com.pokedaisy.app.companion.ui.QuickMenuState? = null
    override fun readClock(done: (com.pokedaisy.app.companion.data.Gen2Clock.Reading?) -> Unit) = done(clock)
    override fun on(menu: com.pokedaisy.app.companion.ui.QuickMenuState, notice: (String) -> Unit) = super.on(menu, notice).also { this.menu = menu }
}

/** HOME's party in every state a row can show: healthy, hurt with a status, fainted, an Egg, two empty places. */
fun homeStates(): SnapshotView = realSnapshot().let { s ->
    val p = s.party
    s.copy(party = listOf(
        p[0].copy(heldItemId = 13, genderSymbol = com.pokedaisy.app.companion.data.GENDER_SYMBOL_MALE),
        p[1].copy(hp = p[1].maxHp / 3, status = "PSN", nickname = "WWWWWWWWWW", heldItemId = 200),
        p[2].copy(hp = 0, status = ""),
        p[0].copy(isEgg = true, name = "EGG", nickname = null),
        p[3].copy(hp = p[3].maxHp / 2, status = "SLP"),
    ))
}

/** The preview party with personalities (the POKéMON CENTER's button needs one to check it against). */
fun centerSnapshot() = snapshot().let { s -> s.copy(party = s.party.mapIndexed { i, m -> m.copy(personality = 0x1000L + i, moves = m.moves.mapIndexed { j, mv -> mv.copy(id = 33 + j) }) }) }
/** The preview save with its lead an Egg (QUICK HATCH's shots). */
fun eggSnapshot(): SnapshotView = snapshot().let { s -> s.copy(party = s.party.mapIndexed { i, m -> if (i == 0) m.copy(isEgg = true) else m }) }

/** MOVE on a box Pokémon's summary (Gold / Silver / Crystal's box to box move): set by the shots that show it. */
var previewBoxMove = false
/** The DS games' POKéMON CENTER: NICKNAME typed on the companion. */
var previewCenterHere = false

/**
 * USE / GIVE as retail FireRed rev 1 answers them (FieldItems.kt), for every game's preview - so each
 * BagPalette shows the row mark, though the app has it on FireRed rev 1 only so far. The lead holds
 * nothing, the second a QUICK CLAW; a Potion helps whoever is below full HP.
 */
class PreviewItemUse(private val party: List<MonView>, private val bagFull: Boolean = false, private val partyStorage: Boolean = false,
    private val pcItems: Boolean = false) : com.pokedaisy.app.companion.ItemUse {
    // The PC's items (Game Boy): the PC button switches the list; a move goes through.
    override fun canPcItems() = pcItems
    override fun depositsPcItem(pocket: Int) = pcItems
    override fun withdrawPcItem(itemId: Int, quantity: Int, stack: Int, done: (com.pokedaisy.app.companion.data.PcItemResult) -> Unit) =
        done(com.pokedaisy.app.companion.data.PcItemResult.MOVED)
    override fun depositPcItem(itemId: Int, quantity: Int, pocket: Int, stack: Int, done: (com.pokedaisy.app.companion.data.PcItemResult) -> Unit) =
        done(com.pokedaisy.app.companion.data.PcItemResult.MOVED)
    override fun canTake() = true
    override fun canReorderParty() = partyStorage
    override val partyBadge get() = if (partyStorage) "NEW" else null
    // BOXES' SWAP: the button shows, a pick goes through.
    override fun canSwapBox() = true
    override fun swapBox(box: Int, slot: Int, boxPersonality: Long, partySlot: Int, partyPersonality: Long, done: (com.pokedaisy.app.companion.data.BoxSwapResult) -> Unit) =
        done(com.pokedaisy.app.companion.data.BoxSwapResult.SWAPPED)
    override fun depositToBox(partySlot: Int, partyPersonality: Long, box: Int, done: (com.pokedaisy.app.companion.data.BoxSwapResult) -> Unit) =
        done(com.pokedaisy.app.companion.data.BoxSwapResult.SWAPPED)
    override fun withdrawFromBox(box: Int, slot: Int, boxPersonality: Long, done: (com.pokedaisy.app.companion.data.BoxSwapResult) -> Unit) =
        done(com.pokedaisy.app.companion.data.BoxSwapResult.SWAPPED)
    override fun canMoveBetweenBoxes() = previewBoxMove
    override fun moveBetweenBoxes(from: Int, slot: Int, personality: Long, to: Int, done: (com.pokedaisy.app.companion.data.BoxMoveResult) -> Unit) =
        done(com.pokedaisy.app.companion.data.BoxMoveResult.MOVED)
    // The POKéMON CENTER: every service; HEAL and FORGET go through, NICKNAME / RELEARN would open the game's screens.
    override fun center() = com.pokedaisy.app.companion.CenterSupport(heal = true, nickname = true, forget = true, relearn = true)
    override fun centerHeal(done: (com.pokedaisy.app.companion.data.CenterResult) -> Unit) = done(com.pokedaisy.app.companion.data.CenterResult.OK)
    override fun nicknamesHere() = previewCenterHere
    override fun centerNicknameTo(slot: Int, personality: Long, name: String, speciesName: String, done: (com.pokedaisy.app.companion.data.CenterResult) -> Unit) =
        done(com.pokedaisy.app.companion.data.CenterResult.OK)
    override fun centerForget(slot: Int, personality: Long, moveIndex: Int, move: Int, done: (com.pokedaisy.app.companion.data.CenterResult) -> Unit) =
        done(com.pokedaisy.app.companion.data.CenterResult.OK)
    // QUICK HATCH: an Egg's summary has HATCH; confirming it says to take a step.
    override fun canHatch() = true
    override fun hatch(slot: Int, personality: Long, done: (com.pokedaisy.app.companion.data.HatchResult) -> Unit) =
        done(com.pokedaisy.app.companion.data.HatchResult.HATCHING)
    // PC anywhere: the button shows; a tap answers "not now" (a menu open), as the BAG pops it up.
    override fun canPc() = true
    override fun openPc(done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) =
        done(com.pokedaisy.app.companion.data.ItemUseOutcome(com.pokedaisy.app.companion.data.ItemUseResult.NOT_NOW))
    // TAKE's answer: the QUICK CLAW can come off, or ([bagFull]) the bag has no room for it.
    override fun heldItems(done: (com.pokedaisy.app.companion.data.PartyTargets) -> Unit) = done(com.pokedaisy.app.companion.data.PartyTargets(
        com.pokedaisy.app.companion.data.ItemUseResult.USED,
        party.mapIndexed { i, m ->
            val held = if (i == 1) 183 else 0
            val verdict = when {
                held == 0 -> com.pokedaisy.app.companion.data.SlotVerdict.NO_EFFECT
                bagFull -> com.pokedaisy.app.companion.data.SlotVerdict.BAG_FULL
                else -> com.pokedaisy.app.companion.data.SlotVerdict.OK
            }
            com.pokedaisy.app.companion.data.PartyTarget(i, m.personality, held, verdict)
        },
    ))
    private val support = com.pokedaisy.app.companion.data.FieldItemSupport(
        com.pokedaisy.app.companion.data.FIELD_ITEMS_FIRERED_REV1, setOf(13, 4, 200, 182, 183),
    )
    override fun canUse(itemId: Int) = support.canUse(itemId)
    override fun canGive(itemId: Int) = support.canGive(itemId)
    override fun marked(itemId: Int) = support.marked(itemId)
    override fun picksMon(itemId: Int) = support.picksMon(itemId)
    override fun picksMove(itemId: Int) = support.picksMove(itemId)
    override fun use(itemId: Int, done: (com.pokedaisy.app.companion.data.ItemUseOutcome) -> Unit) {}
    override fun targets(itemId: Int, give: Boolean, done: (com.pokedaisy.app.companion.data.PartyTargets) -> Unit) {
        done(com.pokedaisy.app.companion.data.PartyTargets(
            com.pokedaisy.app.companion.data.ItemUseResult.USED,
            party.mapIndexed { i, m ->
                val verdict = when {
                    m.isEgg -> com.pokedaisy.app.companion.data.SlotVerdict.EGG
                    give || m.hp in 1 until m.maxHp -> com.pokedaisy.app.companion.data.SlotVerdict.OK
                    else -> com.pokedaisy.app.companion.data.SlotVerdict.NO_EFFECT
                }
                com.pokedaisy.app.companion.data.PartyTarget(i, m.personality, if (i == 1) 183 else 0, verdict)
            },
        ))
    }
}

/** LAST BALL's button in the battle shots that ask for it ($g-battle-last-ball): the preview bag's first ball. */
var previewLastBall: com.pokedaisy.app.companion.data.ItemView? = null

class FakeBattleInput(
    override val busy: Boolean,
    override val doubles: Boolean = false,
    private val target: (() -> com.pokedaisy.app.companion.data.TargetScreen?)? = null,
) : BattleInput {
    override val targetScreen get() = target?.invoke()
    override val lastBall get() = previewLastBall
    override fun selectAction(actionIndex: Int) {}
    override fun selectMove(moveIndex: Int) {}
    override fun back() {}
    // Personalities are faked in party() below, so the POKéMON pane renders like FireRed's / Emerald's.
    override val canSwitch get() = true
}

/** The TRAINER CARD: FireRed's (and Unbound's) for a boy with every badge and the
 * Hall of Fame done, Emerald's for a girl partway through, so both looks get a
 * shot. Unbound's player pics come from its ROM: -Pgame=UNBOUND -Prom=<rom>. */
fun card(): SnapshotView {
    val s = snapshot()
    val kanto = activeGame == GameKind.FIRERED || activeGame == GameKind.UNBOUND
    // Ruby / Sapphire run as EMERALD: -Pgame=EMERALD -PartRoms=<an English Ruby / Sapphire> (or -Prom) draws their own card.
    val rubySapphire = (System.getProperty("artRoms").orEmpty().split(",") + System.getProperty("rom").orEmpty())
        .map(::File).firstOrNull { it.isFile }
        ?.inputStream()?.use { it.readNBytes(0xB0) }?.let { String(it, 0xAC, 3, Charsets.ISO_8859_1) in setOf("AXV", "AXP") } == true
    return s.copy(
        trainerCard = TrainerCardInfo(
            style = when {
                rubySapphire -> CardStyle.RUBY_SAPPHIRE
                else -> when (activeGame) {
                GameKind.FIRERED -> CardStyle.KANTO
                GameKind.UNBOUND -> CardStyle.UNBOUND
                GameKind.GLAZED -> CardStyle.GLAZED
                GameKind.IMPERIUM -> CardStyle.IMPERIUM
                else -> CardStyle.HOENN
                }
            },
            name = TrainerCardArt.enc(if (activeGame == GameKind.UNBOUND) "Kai" else if (kanto) "RED" else "MAY"),
            female = !kanto,
            trainerId = if (kanto) 24601 else 31415,
            hours = if (kanto) 48 else 12, minutes = if (kanto) 14 else 5,
            money = if (kanto) 224300 else 3141,
            dexCaught = if (kanto) 151 else 42,
            badges = if (kanto) 0xFF else 0x1F,
            stars = if (kanto) 1 else 0,
            hofDebut = if (kanto) (45 shl 16) or (20 shl 8) or 53 else 0,
            trades = 3,
            linkWins = if (kanto) 0 else 2, linkLosses = if (kanto) 0 else 1,
            stickers = if (kanto) listOf(1, 0, 0) else emptyList(),
        ),
    )
}

/** A wild battle: the party's lead against a Pidgey, at [state]. */
/** The preview bag's first ball (else a made-up one), for LAST BALL's shots. */
fun lastBallPreview(): com.pokedaisy.app.companion.data.ItemView =
    snapshot().items.firstOrNull { it.pocket == com.pokedaisy.app.companion.data.POCKET_POKE_BALLS }
        ?: com.pokedaisy.app.companion.data.ItemView(4, "POKé BALL", 12, null, pocket = com.pokedaisy.app.companion.data.POCKET_POKE_BALLS)

fun battle(state: Int): SnapshotView {
    val s = snapshot()
    // Battle stats (Attack, Defense, Speed, Sp. Atk, Sp. Def) as gBattleMons has them: INFO's damage ranges.
    val foe = s.party[1].copy(moves = emptyList(), battleStats = listOf(15, 14, 19, 13, 13), statStages = List(7) { 0 })
    val me = s.party[0].let { m ->
        m.copy(moves = m.moves.map { mv ->
            if (mv.power == 0) mv else mv.copy(vs = listOf(MoveVsFoe(foe.name, "1x", 100)))
        }, battleStats = listOf(19, 17, 22, 21, 19), statStages = List(7) { 0 })
    }
    return s.copy(
        inBattle = true, battleInputState = state, battlePlayer = listOf(me), battleOpponent = listOf(foe),
        party = s.party.mapIndexed { i, m -> m.copy(personality = 0x1000L + i) },
    )
}

/** The real save of the <game>_vanilla fixture (FireRed rev 1 / Emerald), read the way the app reads it: HOME's real
 * party, place, money, card and Pokédex. The party's icons loaded first (the screens load them in the background). */
fun realSnapshot(): SnapshotView {
    val (cfg, fixture) = if (activeGame == GameKind.EMERALD) NATIVE_EMERALD_RETAIL to "emerald_vanilla" else NATIVE_FIRERED_REV1 to "firered_vanilla"
    val t = com.pokedaisy.app.companion.data.readNativeTelemetry(RamFixture(ramFixtures.resolve(fixture)), cfg)
    // The icons the app reads from the running ROM, read from -Prom's file instead of a core (buildSnapshotView set the tables).
    val rom = System.getProperty("rom").orEmpty()
    val icons = com.pokedaisy.app.companion.data.DecompIconSource.tables
    val real = com.pokedaisy.app.companion.data.buildSnapshotView(t).copy(connected = true, game = activeGame)
    if (rom.isNotBlank()) {
        com.pokedaisy.app.companion.data.DecompIconSource.reader = RomFile(File(rom).readBytes())
        real.party.forEach { com.pokedaisy.app.companion.data.DecompIconSource.get(it.species) }
    } else com.pokedaisy.app.companion.data.DecompIconSource.tables = icons
    return real
}

/** A real shiny battle, read the way the app reads it: the <game>_shiny_battle fixture (a foe SHINY ODDS made shiny,
 * headless) through the retail config the Poller marks (shinyBelow 8). */
fun realShinyBattle(state: Int): SnapshotView {
    val (cfg, fixture) = if (activeGame == GameKind.EMERALD) NATIVE_EMERALD_RETAIL to "emerald_shiny_battle"
        else NATIVE_FIRERED_REV1 to "firered_shiny_battle"
    // The render task runs in app/src/main/assets.
    val t = com.pokedaisy.app.companion.data.readNativeTelemetry(RamFixture(ramFixtures.resolve(fixture)), cfg.copy(shinyBelow = 8))
    // buildSnapshotView points the icon loader at the ROM's tables (read through the core): keep the preview's own.
    val icons = com.pokedaisy.app.companion.data.DecompIconSource.tables
    val real = com.pokedaisy.app.companion.data.buildSnapshotView(t)
    com.pokedaisy.app.companion.data.DecompIconSource.tables = icons
    // The preview's own battle (connected, its game, its party) with the real battlers in it.
    return battle(state).copy(battlePlayer = real.battlePlayer, battleOpponent = real.battleOpponent)
}

/** LEVEL UP ALL over made-up records: nine below Lv34, six below the next boss's Lv21, two with a move to answer. */
private fun previewLevelUpOffer(): com.pokedaisy.app.companion.data.LevelUpOffer {
    val rules = com.pokedaisy.app.companion.data.LevelUpRules(
        com.pokedaisy.app.companion.data.MONOMYTH_PARTY_MON, expRow = { null }, baseStats = { null }, movePp = { 20 },
    )
    val planned = (0 until 9).map { i ->
        com.pokedaisy.app.companion.data.PlannedRaise(
            com.pokedaisy.app.companion.data.RosterSlot(0x02000000L + i * 100, true, ByteArray(100)),
            com.pokedaisy.app.companion.data.RaisePlan(12, 34, 25, if (i == 0) 1 else 25, if (i < 2) listOf(85) else emptyList()),
            intArrayOf(33, 45, 98, 84),
        )
    }
    return com.pokedaisy.app.companion.data.LevelUpOffer(
        rules, com.pokedaisy.app.companion.data.LevelUpChoice(34, planned),
        com.pokedaisy.app.companion.data.LevelUpChoice(21, planned.take(6)), "SANTANA",
        partyLowest = 12, pcLowest = 9, planAt = { planned },
    )
}

/** The wild foe shiny (SHINY ODDS' marks). */
fun SnapshotView.shinyFoe(): SnapshotView = copy(battleOpponent = battleOpponent.map { it.copy(shiny = true) })

/** A wild battle the game's ball throw reads (battle INFO's CATCH line): the foe at a third of its HP and asleep, a bag of
 * eight kinds of ball, the foe's EV yield. */
fun SnapshotView.withCatch(): SnapshotView {
    val foe = battleOpponent.first().let { it.copy(hp = (it.maxHp / 3).coerceAtLeast(1), status = "SLP", evYield = listOf(0, 1, 0, 1, 0, 0)) }
    val types = foe.types.map(::typeIdOf)
    // The balls' icons are the ROM's (never bundled): from -Prom, else the retail ROM where the tests find it, if it's there.
    val (cfg, name) = if (activeGame == GameKind.EMERALD) NATIVE_EMERALD_RETAIL to "Pokemon - Emerald Version (USA, Europe).gba"
        else NATIVE_FIRERED_REV1 to "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba"
    val rom = System.getProperty("rom").orEmpty().ifBlank { "${System.getProperty("user.home")}/Downloads/Game ROMs & Emulation/gba/$name" }
    if (File(rom).isFile && !com.pokedaisy.app.companion.data.DecompIconSource.tables.itemPresent) {
        com.pokedaisy.app.companion.data.DecompIconSource.reader = RomFile(File(rom).readBytes())
        com.pokedaisy.app.companion.data.DecompIconSource.tables =
            com.pokedaisy.app.companion.data.DecompIconSource.tables.copy(itemIconTable = cfg.iconTables.itemIconTable)
    }
    // The DS games add the Dusk and Quick Balls, and HeartGold / SoulSilver the Apricorn ones (Fast, Heavy, Moon); Origin
    // HeartGold its own throw with the Dream and Beast Balls.
    val origin = com.pokedaisy.app.companion.data.originHeartGold
    val family = when {
        origin -> com.pokedaisy.app.companion.data.CatchFamily.ORIGIN
        else -> when (activeGame) {
        GameKind.PLATINUM -> com.pokedaisy.app.companion.data.CatchFamily.PLATINUM
        GameKind.HEARTGOLD, GameKind.SOULSILVER -> com.pokedaisy.app.companion.data.CatchFamily.HEARTGOLD
        else -> com.pokedaisy.app.companion.data.CatchFamily.GEN3
        }
    }
    val dsBalls = when (family) {
        com.pokedaisy.app.companion.data.CatchFamily.GEN3 -> emptyList()
        com.pokedaisy.app.companion.data.CatchFamily.PLATINUM -> listOf(13 to 3, 15 to 2)
        com.pokedaisy.app.companion.data.CatchFamily.HEARTGOLD -> listOf(13 to 3, 15 to 2, 492 to 1, 495 to 2, 498 to 1)
        com.pokedaisy.app.companion.data.CatchFamily.ORIGIN -> listOf(15 to 2, 492 to 1, 495 to 2, 683 to 1, 684 to 1)
    }
    val balls = (listOf(4 to 10, 3 to 5, 2 to 2, 6 to 3, 8 to 4, 10 to 2, 9 to 1, 12 to 1) + dsBalls).map { (id, n) ->
        ItemView(id, com.pokedaisy.app.companion.data.itemName(id), n, com.pokedaisy.app.companion.data.spriteAsset("items", id), POCKET_POKE_BALLS)
    }
    return copy(
        battleOpponent = listOf(foe), items = items.filter { it.pocket != POCKET_POKE_BALLS } + balls, isTrainerBattle = false,
        // Origin's critical capture counts the Pokedex's caught kinds: 40 of them here.
        pokedex = if (origin) com.pokedaisy.app.companion.data.PokedexState(
            com.pokedaisy.app.companion.data.POKEDEX_ORIGIN, (1..60).toSet(), (1..40).toSet(), true) else pokedex,
        catchRead = com.pokedaisy.app.companion.data.CatchRead(
            0x4, 0x8 or 0x200, foe.species, foe.level, foe.hp, foe.maxHp, 0x2,
            types.getOrElse(0) { TYPE_NONE }, types.getOrElse(1) { TYPE_NONE }, catchRate = 45, turnCounter = 6,
            family = family, terrain = if (family == com.pokedaisy.app.companion.data.CatchFamily.GEN3) -1 else 0,
            timeOfDay = if (family == com.pokedaisy.app.companion.data.CatchFamily.GEN3) -1 else 1, fishing = false,
            gender = 0, playerSpecies = party.firstOrNull()?.species ?: 0, playerLevel = party.firstOrNull()?.level ?: 0,
            playerGender = 0, baseSpeed = 65, weightHg = 900,
            statusSlot = if (origin) 2 else -1, ability = if (origin) 0 else -1, badges = if (origin) 3 else -1,
        ),
    )
}

/** A trainer battle (Brock-like): the party's lead against an Onix, a fainted
 * Geodude and a third, unseen Pokémon behind it - move verdicts computed for real. */
fun trainerBattle(state: Int, six: Boolean = false): SnapshotView {
    val s = snapshot()
    fun foe(species: Int, level: Int, hp: Int, maxHp: Int, vararg types: String): MonView {
        val ids = types.map(::typeIdOf)
        val mu = typeMatchups(ids[0], ids.getOrElse(1) { TYPE_NONE })
        return MonView(
            species, speciesName(species), level, hp, maxHp, "", types.toList(), monIcon(species),
            GENDER_SYMBOL_MALE, weaknesses = mu.weaknesses, resistances = mu.resistances, immunities = mu.immunities,
        )
    }
    val team = listOf(foe(74, 12, 0, 33, "Rock", "Ground"), foe(95, 14, 21, 40, "Rock", "Ground"), foe(74, 12, 33, 33, "Rock", "Ground")) +
        // A full party of six: Geodude and Onix seen, four more behind them.
        if (six) listOf(foe(111, 16, 40, 40, "Ground", "Rock"), foe(27, 13, 35, 35, "Ground"), foe(104, 15, 38, 38, "Ground")) else emptyList()
    val me = s.party[0].withMovesVs(team[1]).let { it.copy(moves = it.moves.mapIndexed { i, mv -> if (i == 1) mv.copy(pp = 0) else mv }) }
    return s.copy(
        // The foe out with its moves, for FOE DETAILS (each with what it does to the lead).
        inBattle = true, battleInputState = state, battlePlayer = listOf(me),
        battleOpponent = listOf(team[1].copy(moves = listOf(
            MoveView("Tackle", "Normal", 35, 35, id = 33), MoveView("Rock Throw", "Rock", 15, 50, id = 88),
            MoveView("Bind", "Normal", 20, 15, id = 20), MoveView("Harden", "Normal", 30, 0, id = 106),
        )).withMovesVs(listOf(me))),
        enemyParty = team, enemyActive = 1,
    )
}

/** A double battle for BATTLE FOCUS: the party's first two against the trainer's GEODUDE and ONIX, [asking] the battler
 * the game asks about. */
fun focusDouble(asking: Int, targeting: Boolean = false): SnapshotView {
    val t = trainerBattle(if (targeting) BATTLE_INPUT_TARGET_SELECT else BATTLE_INPUT_ACTION_SELECT).withBench()
    val foes = listOf(t.enemyParty[2], t.enemyParty[1].copy(hp = 9))
    val mine = listOf(t.party[0], t.party[1]).let { if (targeting) it.map { m -> m.withMovesVs(foes) } else it }
    return t.copy(
        isDoubleBattle = true, battlePlayer = mine, battleOpponent = foes, battleActiveBattler = asking,
        playerBattlers = listOf(0, 1),
    )
}

/** [focusDouble]'s target screen for the first Pokemon's first move: one of three, or ([all]) all three at once. */
fun targetDouble(all: Boolean) = com.pokedaisy.app.companion.data.TargetScreen(
    trainerBattle(BATTLE_INPUT_ACTION_SELECT).party[0].moves.first { it.power > 0 }.id, listOf(0, 1, 3), all)

/** A double battle in [state], the game asking about battler [asking] (0 the left one, 2 the right): two of yours, two foes,
 * each move graded against both. */
fun doubleBattle(state: Int, asking: Int): SnapshotView {
    val t = trainerBattle(state)
    val foes = t.enemyParty.drop(1)
    val mine = listOf(t.party[0], t.party[1]).map { me ->
        me.copy(moves = me.moves.map { mv -> mv.copy(vs = foes.flatMap { f -> me.withMovesVs(f).moves.first { it.name == mv.name }.vs }) })
    }
    return t.copy(isDoubleBattle = true, battlePlayer = mine, battleOpponent = foes, enemyParty = emptyList(), enemyActive = -1,
        battleActiveBattler = asking, battlePlayerIds = listOf(0, 2), battleOpponentIds = listOf(1, 3))
}

/** The content description of [focusDouble]'s second foe's slot. */
fun focusDoubleFoeLabel(): String = focusDouble(0).battleOpponent[1].let { com.pokedaisy.app.companion.i18n.tr("{0} Lv {1}", it.name, it.level) }

/** A fuller party behind the lead, so SUGGESTIONS has picks to rank (Squirtle's
 * Water Gun and Bulbasaur's Vine Whip are 4x on Onix; Pidgey is weak to Rock). */
fun SnapshotView.withBench(): SnapshotView {
    fun mon(species: Int, level: Int, hp: Int, maxHp: Int, types: List<String>, vararg moves: MoveView): MonView {
        val ids = types.map(::typeIdOf)
        val mu = typeMatchups(ids[0], ids.getOrElse(1) { TYPE_NONE })
        return MonView(
            species, speciesName(species), level, hp, maxHp, "", types, monIcon(species), GENDER_SYMBOL_MALE,
            moves = moves.map { it.copy(name = gameCase(it.name)) }.toList(),
            weaknesses = mu.weaknesses, resistances = mu.resistances, immunities = mu.immunities,
        )
    }
    val bench = listOf(
        mon(7, 11, 31, 31, listOf("Water"), MoveView("Tackle", "Normal", 35, 35, id = 33), MoveView("Tail Whip", "Normal", 30, 0, id = 39), MoveView("Bubble", "Water", 30, 20, id = 145), MoveView("Water Gun", "Water", 25, 40, id = 55)),
        mon(1, 10, 12, 30, listOf("Grass", "Poison"), MoveView("Tackle", "Normal", 35, 35, id = 33), MoveView("Growl", "Normal", 40, 0, id = 45), MoveView("Vine Whip", "Grass", 10, 35, id = 22)),
    )
    return copy(party = party + bench)
}

/** Serves ROM reads (0x08000000+) from a ROM file. */
class RomFile(private val rom: ByteArray) : MemoryReader {
    override fun readCoreMemory(addr: Long, size: Int): ByteArray {
        val o = (addr - 0x08000000L).toInt()
        return rom.copyOfRange(o, o + size)
    }
}

// Preview render tasks run from app/src/main/assets. The fixtures are your own captures (test-fixtures/README.md).
private val ramFixtures = File("../../../../test-fixtures/resources/fixtures")

/** Serves RAM reads from a save fixture's ewram.bin / iwram.bin. */
class RamFixture(dir: File) : MemoryReader {
    private val ewram = File(dir, "ewram.bin").readBytes()
    private val iwram = File(dir, "iwram.bin").readBytes()
    override fun readCoreMemory(addr: Long, size: Int): ByteArray {
        val (base, buf) = if (addr >= 0x03000000L) 0x03000000L to iwram else 0x02000000L to ewram
        val o = (addr - base).toInt()
        return buf.copyOfRange(o, o + size)
    }
}

/**
 * The GUIDE's live pages for retail FireRed / Emerald: -Prom=<a ROM
 * byte-identical to retail (rev 1 for FireRed)> plus the repo's
 * <game>_vanilla save fixture. Null when no ROM was given (or it's another game).
 */
fun liveGuide(): ((SnapshotView) -> SnapshotView)? {
    val path = System.getProperty("rom").orEmpty()
    // Gold / Silver: a new save's flags (no badges, daytime) on ROUTE 29 (map 24.3, landmark 2): HERE and NEXT BOSS from their world, no ROM.
    if (activeGame == GameKind.GOLD || activeGame == GameKind.SILVER) {
        val d = com.pokedaisy.app.companion.data.SaveBank(0x10000, 0, 16) to byteArrayOf(0, 0)
        val tod = com.pokedaisy.app.companion.data.SaveBank(0x10000, 0, 1) to byteArrayOf(1, 0)
        val progress = com.pokedaisy.app.companion.data.SaveProgress(ByteArray(256), ByteArray(0), flagBanks = listOf(d), varBanks = listOf(tod))
        return { s -> s.copy(progress = progress, mapGroup = 24, mapNum = 3, location = lookupLocation(2), regionMapSectionId = 2) }
    }
    val (cfg, fixture) = when (activeGame) {
        GameKind.EMERALD -> if (com.pokedaisy.app.companion.data.emeraldLegacy) com.pokedaisy.app.companion.data.NATIVE_EMERALD_LEGACY to "emerald_legacy"
            else NATIVE_EMERALD_RETAIL to "emerald_vanilla"
        GameKind.FIRERED -> NATIVE_FIRERED_REV1 to "firered_vanilla"
        GameKind.LAZARUS -> com.pokedaisy.app.companion.data.NATIVE_LAZARUS to "lazarus"
        else -> return null
    }
    if (path.isBlank()) return null
    val tables = cfg.guideTables!!
    PokedexSource.reader = RomFile(File(path).readBytes())
    // The render task runs in app/src/main/assets. -Phour=22: the game's clock at that hour (Lazarus's night lists).
    val fixtureRam = RamFixture(ramFixtures.resolve(fixture))
    val hour = System.getProperty("hour").orEmpty().toIntOrNull()
    val hourAddr = tables.nightWild?.hourAddr
    val ram = if (hour == null || hourAddr == null) fixtureRam else object : MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int) =
            fixtureRam.readCoreMemory(addr, size).also { if (addr <= hourAddr && hourAddr < addr + size) it[(hourAddr - addr).toInt()] = hour.toByte() }
    }
    val progress = readSaveProgress(ram, cfg, tables)
    val sb1 = ram.readCoreMemory(cfg.saveBlock1Ptr, 4).let { (it[0].toLong() and 0xFF) or (it[1].toLong() and 0xFF shl 8) or (it[2].toLong() and 0xFF shl 16) or (it[3].toLong() and 0xFF shl 24) }
    val pos = ram.readCoreMemory(sb1, 6)
    // gMapHeader.regionMapSectionId (+0x14): the name HERE shows.
    val mapsec = ram.readCoreMemory(cfg.mapHeader + 0x14, 1)[0].toInt() and 0xFF
    return { s ->
        s.copy(
            guideTables = tables, progress = progress, mapGroup = pos[4].toInt(), mapNum = pos[5].toInt(),
            location = lookupLocation(mapsec), regionMapSectionId = mapsec,
        )
    }
}

/** The town the guide-town shots stand in: Emerald's RUSTBORO CITY, Lazarus's ACRISIA CITY (its day / night wild lists), FireRed's CELADON CITY. */
fun guideTown(game: GameKind) = when (game) {
    GameKind.EMERALD -> Triple(0, 3, 10)
    GameKind.LAZARUS -> Triple(0, 57, 0x5A)
    else -> Triple(3, 6, 94)
}

/**
 * The DEX page of a Pokémon with several forms, for Dreamstone Mysteries from -Prom: a few forms (RATICATE's, opened on the
 * second as a link from one would, and tapped back to the first) and more than the strip holds (UNOWN); empty without a ROM.
 */
fun dexFormShots(game: GameKind, w: Int, h: Int, d: Float): List<Shot> {
    val path = System.getProperty("rom").orEmpty()
    if (game != GameKind.DREAMSTONE || path.isBlank()) return emptyList()
    val cfg = com.pokedaisy.app.companion.data.NATIVE_DREAMSTONE
    PokedexSource.reader = RomFile(File(path).readBytes())
    // The strip's icons, from the ROM too.
    com.pokedaisy.app.companion.data.DecompIconSource.reader = PokedexSource.reader
    com.pokedaisy.app.companion.data.DecompIconSource.tables = cfg.iconTables
    val dex = com.pokedaisy.app.companion.data.readPokedexState(RamFixture(ramFixtures.resolve("dreamstone")), cfg, cfg.pokedex!!) ?: return emptyList()
    fun shot(name: String, national: Int, form: Int, section: com.pokedaisy.app.companion.ui.DexSection, tap: (SkikoComposeUiTest.() -> Unit)? = null) =
        Shot("dreamstone-dex-forms-$name", w, h, d, {
            val content: @Composable () -> Unit = {
                com.pokedaisy.app.companion.ui.theme.AppTheme {
                    val ui = androidx.compose.runtime.remember {
                        com.pokedaisy.app.companion.ui.DexUiState(androidx.compose.foundation.lazy.LazyListState())
                            .apply { openForm(national, form); this.section = section }
                    }
                    com.pokedaisy.app.companion.ui.CompanionScreenSize { com.pokedaisy.app.companion.ui.PokedexEntryScreen(dex, ui, ui.open ?: national, guide = cfg.guideTables) }
                }
            }
            content
        }) { tap?.invoke(this) }
    val raticate = PokedexSource.formsOf(dex.tables, 20).species
    return listOf(
        shot("link", 20, raticate[1], com.pokedaisy.app.companion.ui.DexSection.INFO),
        shot("evolve", 20, raticate[1], com.pokedaisy.app.companion.ui.DexSection.EVOLVE),
        shot("tap", 20, raticate[1], com.pokedaisy.app.companion.ui.DexSection.INFO) {
            waitForIdle()
            onNodeWithContentDescription("${speciesName(raticate[0])}: form 1").performSemanticsAction(SemanticsActions.OnClick)
        },
        shot("many", 201, PokedexSource.formsOf(dex.tables, 201).species.last(), com.pokedaisy.app.companion.ui.DexSection.INFO),
        shot("one", 152, 0, com.pokedaisy.app.companion.ui.DexSection.INFO),
    )
}

/** The DEX's ALL MY GAMES with five invented games' files ([com.pokedaisy.app.companion.data.CatchFiles]). */
class PreviewCatchGames(reading: Int = 0, none: Boolean = false) : com.pokedaisy.app.companion.CatchGameSource {
    private val dir = java.nio.file.Files.createTempDirectory("catch").toFile()
    override val state = kotlinx.coroutines.flow.MutableStateFlow(com.pokedaisy.app.companion.CatchGamesState(
        listOf("Amber Version", "Harbor Version", "The Long Road Home: Complete Edition", "Meadow Version", "Quiet Hills").mapIndexed { i, title ->
            val f = dir.resolve("$i.tsv").path.toPath()
            fun spot(place: String, m: com.pokedaisy.app.companion.data.WildMethod?, lo: Int, hi: Int, pct: Int, times: Int = 0) =
                com.pokedaisy.app.companion.data.CatchIndex.Spot(place, m, if (m == null) com.pokedaisy.app.companion.data.AreaKind.EGG else null, lo, hi, pct, times)
            val spots = listOf(
                listOf(spot("ROUTE 4", com.pokedaisy.app.companion.data.WildMethod.OLD_ROD, 5, 5, 100), spot("HARBOR TOWN", com.pokedaisy.app.companion.data.WildMethod.SURF, 10, 25, 30),
                    spot("STILL LAKE", com.pokedaisy.app.companion.data.WildMethod.GOOD_ROD, 5, 15, 60)),
                listOf(spot("WINDY CAVE", com.pokedaisy.app.companion.data.WildMethod.GRASS, 12, 14, 20, 8)),
                listOf(spot("NORTH SHORE", com.pokedaisy.app.companion.data.WildMethod.SUPER_ROD, 15, 35, 40), spot("DAY CARE", null, 0, 0, 0)),
            ).getOrNull(i)
            val mons = if (spots == null || none) emptyList() else (1..400).map { com.pokedaisy.app.companion.data.CatchIndex.Mon(it, i == 1, "", spots) }
            if (i != 4) com.pokedaisy.app.companion.data.CatchFiles.write(f, com.pokedaisy.app.companion.data.CatchIndex(GameKind.EMERALD, 'E', false, mons))
            com.pokedaisy.app.companion.CatchGame(title, f, i != 4)
        }, reading))
    override fun open() {}
    override fun close() {}
    override fun record(make: () -> com.pokedaisy.app.companion.data.CatchIndex?) {}
}

/** [make] with SETTINGS' WEB COMPANION rows, a game running unless [running] is off. */
fun webCompanion(address: String?, make: () -> (@Composable () -> Unit), running: Boolean = true): () -> (@Composable () -> Unit) = {
    val control = com.pokedaisy.app.companion.WebCompanionControl
    control.supported = true
    control.address = address
    control.host = if (!running) null else object : com.pokedaisy.app.companion.WebCompanionControl.Host {
        override fun turn(on: Boolean) {}
        override fun copyAddress() {}
    }
    val inner = make()
    val content: @Composable () -> Unit = {
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { control.supported = false; control.address = null; control.host = null } }
        inner()
    }
    content
}

/** The DEX's AREA > ALL MY GAMES: the list, a game opened, SPOILERS on HIDE, still reading, and none. Needs -Prom. */
fun allGamesShots(dex: com.pokedaisy.app.companion.data.PokedexState, guide: com.pokedaisy.app.companion.data.GuideTables?, g: String, w: Int, h: Int, d: Float): List<Shot> {
    fun shot(name: String, reading: Int = 0, none: Boolean = false, all: Boolean = true, hide: Boolean = false, tap: String? = null) = Shot("$g-dex-all-games-$name", w, h, d, {
        com.pokedaisy.app.companion.CatchGames.source = PreviewCatchGames(reading, none)
        com.pokedaisy.app.companion.Spoilers.preview(if (hide) com.pokedaisy.app.companion.Spoilers.HIDE else com.pokedaisy.app.companion.Spoilers.SHOW, seen = (1..400).toSet())
        val content: @Composable () -> Unit = {
            // Back to usual once the picture is taken: earlier, the page would be redrawn without its games.
            androidx.compose.runtime.DisposableEffect(Unit) {
                onDispose {
                    com.pokedaisy.app.companion.Spoilers.preview(com.pokedaisy.app.companion.Spoilers.SHOW)
                    com.pokedaisy.app.companion.CatchGames.source = null
                }
            }
            com.pokedaisy.app.companion.ui.theme.AppTheme {
                val ui = androidx.compose.runtime.remember {
                    com.pokedaisy.app.companion.ui.DexUiState(androidx.compose.foundation.lazy.LazyListState())
                        .apply { section = com.pokedaisy.app.companion.ui.DexSection.AREA; allGames = all; this.open = 129 }
                }
                com.pokedaisy.app.companion.ui.CompanionScreenSize { com.pokedaisy.app.companion.ui.PokedexEntryScreen(dex, ui, ui.open ?: 129, guide = guide) }
            }
        }
        content
    }) {
        waitForIdle(); Thread.sleep(300); waitForIdle()
        if (all) waitUntil(10_000) { onAllNodesWithText("LOADING...", ignoreCase = true).fetchSemanticsNodes().isEmpty() }
        tap?.let { onNodeWithText(it, substring = true, ignoreCase = true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); waitForIdle() }
    }
    return listOf(shot("list"), shot("opened", tap = "Amber Version"), shot("hidden", hide = true), shot("reading", reading = 12), shot("none", none = true), shot("this-game", all = false),
        shot("hidden-opened", hide = true, tap = "Amber Version"))
}

/**
 * The DEX page's sections (INFO / EVOLVE / AREA / MOVES) for retail FireRed / Emerald,
 * read from -Prom with the save fixture's dex flags; empty without a ROM.
 */
fun dexShots(game: GameKind, live: ((SnapshotView) -> SnapshotView)?, w: Int, h: Int, d: Float): List<Shot> {
    if (live == null || game == GameKind.GOLD || game == GameKind.SILVER) return emptyList()   // Gold / Silver's live is the guide's alone
    val (cfg, fixture) = when {
        game == GameKind.EMERALD && com.pokedaisy.app.companion.data.emeraldLegacy -> com.pokedaisy.app.companion.data.NATIVE_EMERALD_LEGACY to "emerald_legacy"
        game == GameKind.EMERALD -> NATIVE_EMERALD_RETAIL to "emerald_vanilla"
        else -> NATIVE_FIRERED_REV1 to "firered_vanilla"
    }
    val dex = com.pokedaisy.app.companion.data.readPokedexState(RamFixture(ramFixtures.resolve(fixture)), cfg, cfg.pokedex!!)
        ?: return emptyList()
    val g = game.name.lowercase()
    // EEVEE's family / INFO, MAGIKARP's rods and routes (Emerald: ZIGZAGOON's), BULBASAUR's moves (Emerald: TREECKO's).
    val entries = mapOf(
        com.pokedaisy.app.companion.ui.DexSection.INFO to 133,
        com.pokedaisy.app.companion.ui.DexSection.EVOLVE to 133,
        com.pokedaisy.app.companion.ui.DexSection.AREA to if (game == GameKind.EMERALD) 263 else 129,
        com.pokedaisy.app.companion.ui.DexSection.MOVES to if (game == GameKind.EMERALD) 252 else 1,
    )
    val allGames = allGamesShots(dex, cfg.guideTables, g, w, h, d)
    // The list's filters: a type relation with a stat SORT, NAME's letter grid, PARTY + PC (five caught entries stand in
    // for the party and boxes), and the pick-lists.
    fun listShot(name: String, setUp: com.pokedaisy.app.companion.ui.DexUiState.() -> Unit, tap: (SkikoComposeUiTest.() -> Unit)? = null) =
        Shot("$g-dex-list-$name", w, h, d, {
            val holdings = dex.caught.sorted().take(5).withIndex().associate { (i, n) -> PokedexSource.speciesFor(dex.tables, n) to i }
            val content: @Composable () -> Unit = {
                com.pokedaisy.app.companion.ui.theme.AppTheme {
                    val ui = androidx.compose.runtime.remember {
                        com.pokedaisy.app.companion.ui.DexUiState(androidx.compose.foundation.lazy.LazyListState()).apply(setUp)
                    }
                    com.pokedaisy.app.companion.ui.CompanionScreenSize { com.pokedaisy.app.companion.ui.PokedexScreen(dex, ui, holdings = holdings) }
                }
            }
            content
        }) { waitUntil(5_000) { onAllNodesWithText("LOADING").fetchSemanticsNodes().isEmpty() }; tap?.invoke(this) }
    // Back from an entry of a sorted list: the list is where the entry is (three rows above it), not at its top.
    var backUi: com.pokedaisy.app.companion.ui.DexUiState? = null
    val backEntry = dex.caught.sorted().getOrNull(3) ?: 1
    val backShot = Shot("$g-dex-list-sorted-back", w, h, d, {
        val content: @Composable () -> Unit = {
            com.pokedaisy.app.companion.ui.theme.AppTheme {
                val ui = androidx.compose.runtime.remember {
                    com.pokedaisy.app.companion.ui.DexUiState(androidx.compose.foundation.lazy.LazyListState())
                        .apply { sort = com.pokedaisy.app.companion.data.DexSort.SPEED }.also { backUi = it }
                }
                com.pokedaisy.app.companion.ui.CompanionScreenSize {
                    val open = ui.open
                    if (open != null) com.pokedaisy.app.companion.ui.PokedexEntryScreen(dex, ui, open)
                    else com.pokedaisy.app.companion.ui.PokedexScreen(dex, ui)
                }
            }
        }
        content
    }) {
        waitUntil(5_000) { onAllNodesWithText("LOADING").fetchSemanticsNodes().isEmpty() }
        runOnIdle { backUi!!.open = backEntry }
        waitForIdle()
        runOnIdle { backUi!!.open = null }
        waitForIdle()
        println("sorted-back: entry No.$backEntry = species ${PokedexSource.speciesFor(dex.tables, backEntry)}, first row index ${backUi!!.list.firstVisibleItemIndex}")
    }
    val listShots = listOf(
        backShot,
        listShot("query", {
            filter = com.pokedaisy.app.companion.ui.DexFilter.SEEN
            type = "Water"; relation = com.pokedaisy.app.companion.data.TypeRelation.HITS
            sort = com.pokedaisy.app.companion.data.DexSort.ATTACK
        }),
        listShot("name-grid", { name = "AR"; typing = true }),
        listShot("name", { name = "AR"; sort = com.pokedaisy.app.companion.data.DexSort.SPEED }),
        listShot("held", { filter = com.pokedaisy.app.companion.ui.DexFilter.HELD; sort = com.pokedaisy.app.companion.data.DexSort.TOTAL }),
        listShot("relation-pick", {}) {
            onNodeWithText("TYPE: ALL").performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("WATER").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        listShot("sort-pick", {}) { onNodeWithText("SORT: DEX NO.").performSemanticsAction(SemanticsActions.OnClick) },
    )
    fun entryShot(name: String, section: com.pokedaisy.app.companion.ui.DexSection, entry: Int, action: SkikoComposeUiTest.() -> Unit = {}) =
        Shot(name, w, h, d, {
            val s = live(snapshot())
            val content: @Composable () -> Unit = {
                com.pokedaisy.app.companion.ui.theme.AppTheme {
                    val ui = androidx.compose.runtime.remember {
                        com.pokedaisy.app.companion.ui.DexUiState(androidx.compose.foundation.lazy.LazyListState()).apply { open = entry; this.section = section }
                    }
                    // As CompanionScreen sets it up (a short screen: the RG DS's -PcompanionH=480).
                    com.pokedaisy.app.companion.ui.CompanionScreenSize { com.pokedaisy.app.companion.ui.PokedexEntryScreen(dex, ui, entry, guide = s.guideTables) }
                }
            }
            content
        }, action)
    // A tap on ABILITY: what each does, in the game's words (the ROM's table: -Prom).
    val abilityShot = entryShot("$g-dex-ability", com.pokedaisy.app.companion.ui.DexSection.INFO, 133) {
        waitUntil(5_000) { onAllNodesWithText("ABILITY").fetchSemanticsNodes().isNotEmpty() }
        onAllNodesWithText("ABILITY")[0].performClick()
    }
    // A tap on a move in MOVES opens its page (the game's text from -Prom).
    val moves = com.pokedaisy.app.companion.ui.DexSection.MOVES
    val moveEntry = entries.getValue(moves)
    val moveShot = entryShot("$g-dex-move", moves, moveEntry) {
        waitUntil(5_000) { onAllNodesWithText("LV 1").fetchSemanticsNodes().isNotEmpty() }
        onAllNodesWithText("LV 1")[0].performClick()
        waitForIdle()
    }
    // MOVES scrolled to its last lists: the tutors' and the egg moves (EEVEE's; an evolved one shows its family's).
    val eggShot = entryShot("$g-dex-moves-eggs", moves, 134) {
        waitUntil(5_000) { onAllNodesWithText("LOADING...").fetchSemanticsNodes().isEmpty() }
        // By swipes, a few at most: performScrollToNode never ends on this list.
        fun shown(text: String) = onAllNodesWithText(text, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()
        for (n in 1..12) {
            if (shown("EGG MOVES")) break
            onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).onLast().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f, durationMillis = 400) }
            mainClock.advanceTimeBy(1_000)
        }
        onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).onLast().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f, durationMillis = 400) }
        mainClock.advanceTimeBy(1_000)
        check(shown("EGG MOVES")) { "no egg moves on the page" }
        waitForIdle()
    }
    return listShots + entries.map { (section, entry) -> entryShot("$g-dex-${section.name.lowercase()}", section, entry) } + abilityShot + moveShot + eggShot + allGames
}

/**
 * The Game Boy games' DEX sections from -Prom (the cart's own evolution table, the guide world's wild Pokemon): EEVEE's
 * family and a few more, a Pokemon's AREA. Every entry seen and caught; empty without a ROM.
 */
fun gbDexShots(game: GameKind, w: Int, h: Int, d: Float): List<Shot> {
    val path = System.getProperty("rom").orEmpty()
    if (path.isBlank()) return emptyList()
    val tables = when (game) {
        GameKind.YELLOW -> com.pokedaisy.app.companion.data.POKEDEX_YELLOW
        GameKind.RED -> com.pokedaisy.app.companion.data.POKEDEX_RED
        GameKind.BLUE -> com.pokedaisy.app.companion.data.POKEDEX_BLUE
        GameKind.CRYSTAL, GameKind.GOLD, GameKind.SILVER -> com.pokedaisy.app.companion.data.activeGen2.pokedex ?: return emptyList()
        else -> return emptyList()
    }
    val gen2 = tables.gen2 != null
    val all = (1..tables.nationalCount).toSet()
    val dex = com.pokedaisy.app.companion.data.PokedexState(tables, all, all, true)
    val g = game.name.lowercase()
    val entries = listOf("evolve" to 133, "area" to if (gen2) 163 else 16) +
        if (gen2) listOf("evolve-tyrogue" to 236, "evolve-slowpoke" to 79) else listOf("evolve-kadabra" to 64)
    // The GUIDE's EVOLUTIONS, from the same links (the snapshot given the dex, as a game's sample has it).
    val guide = Shot("$g-gb-guide-evolutions", w, h, d, companion("GUIDE", barTabs = listOf("GUIDE", "PARTY")) {
        val bytes = File(path).readBytes()
        com.pokedaisy.app.companion.data.Gen1Dex.rom = bytes
        PokedexSource.reader = RomFile(bytes)
        snapshot().copy(pokedex = dex)
    }) {
        onAllNodesWithText("EVOLUTIONS").let { if (it.fetchSemanticsNodes().isNotEmpty()) it[0].performClick() }
        waitForIdle()
    }
    return listOf(guide) + entries.map { (name, entry) ->
        val section = if (name.startsWith("area")) com.pokedaisy.app.companion.ui.DexSection.AREA else com.pokedaisy.app.companion.ui.DexSection.EVOLVE
        Shot("$g-gb-dex-$name", w, h, d, {
            val bytes = File(path).readBytes()
            com.pokedaisy.app.companion.data.Gen1Dex.rom = bytes
            PokedexSource.reader = RomFile(bytes)
            val content: @Composable () -> Unit = {
                com.pokedaisy.app.companion.ui.theme.AppTheme {
                    val ui = androidx.compose.runtime.remember {
                        com.pokedaisy.app.companion.ui.DexUiState(androidx.compose.foundation.lazy.LazyListState()).apply { open = entry; this.section = section }
                    }
                    com.pokedaisy.app.companion.ui.CompanionScreenSize { com.pokedaisy.app.companion.ui.PokedexEntryScreen(dex, ui, entry, guide = null) }
                }
            }
            content
        }) { waitUntil(5_000) { onAllNodesWithText("LOADING...").fetchSemanticsNodes().isEmpty() } }
    }
}

/** Canned SteamGridDB answers for the cover picker; thumbnails are local mon icons. */
class FakeCoverSource(private val known: Boolean, private val boxArt: Boolean = false, override val steamGridDb: Boolean = true) : com.pokedaisy.app.CoverSource {
    private val icon = { n: Int -> monIcon(n).orEmpty() }
    // The RA box art: a stand-in image (the preview has no network), a bigger mon.
    override fun raBoxArt(rom: File) = if (boxArt) com.pokedaisy.app.raBoxArtIcon(icon(6)) else null
    override fun gameFor(rom: File) =
        if (known) com.pokedaisy.app.SteamGridDbClient.GameHit(33987, "Pokémon FireRed") else null
    override fun search(term: String) = listOf(
        "Pokémon Amethyst", "Pokémon Amethyst Version", "Pokémon Crystal", "Pokémon Emerald",
    ).mapIndexed { i, n -> com.pokedaisy.app.SteamGridDbClient.GameHit(1000 + i, n) }
    override fun icons(gameId: Int) = listOf(6, 3, 9, 25, 150, 1, 4, 7, 144, 145, 146, 94).mapIndexed { i, n ->
        com.pokedaisy.app.SteamGridDbClient.Icon(
            n, icon(n), icon(n),
            if (i < 3) com.pokedaisy.app.SteamGridDbClient.PREFERRED_AUTHOR_STEAM64 else "1",
            if (i < 3) "Favourite" else "Someone$i",
        )
    }
    override fun thumbBytes(url: String) = File(url).takeIf { it.isFile }?.let { f ->
        // The docs' creature sheets have two frames: show the first, like a cover would.
        if (!docsMode) f.readBytes() else ImageIO.read(f).let { img ->
            java.io.ByteArrayOutputStream().also { ImageIO.write(img.getSubimage(0, 0, img.width, minOf(img.width, img.height)), "png", it) }.toByteArray()
        }
    }
}

/** [make] with a SteamGridDB key saved ([activity] clears it first - the prefs shim is shared by every shot). */
fun withApiKey(make: () -> androidx.activity.ComponentActivity): androidx.activity.ComponentActivity {
    Prefs(android.content.Context()).steamGridDbApiKey = "preview-key"
    return make()
}

/** [make] with ASPECT = [aspect] and the STATUS BAR on, plus a savestate thumbnail for the
 * ASPECT preview when a game frame is around: native-capture/menu-shots/thor/top.png (untracked -
 * the Thor's top screen, `adb exec-out screencap`, cropped to the game and scaled to 240x160). */
fun withAspect(aspect: com.pokedaisy.app.companion.GameAspect, make: () -> androidx.activity.ComponentActivity): androidx.activity.ComponentActivity {
    val ctx = android.content.Context()
    Prefs(ctx).gameAspect = aspect
    Prefs(ctx).statusBar = true
    val shot = File("../../../../native-capture/menu-shots/thor/top.png")
    if (shot.isFile) shot.copyTo(File(ctx.filesDir, "states/0badcafe/ss1.png").apply { parentFile.mkdirs() }, overwrite = true)
    return make()
}

/** TOUCH CONTROLS set to [style] before [make] (the activity's reset puts the defaults back first). */
fun withTouch(style: com.pokedaisy.app.companion.TouchControlsStyle, make: () -> androidx.activity.ComponentActivity): androidx.activity.ComponentActivity {
    Prefs(android.content.Context()).touchControlsStyle = style
    return make()
}

/** A [w]x[h] phone at [density] with the touch controls as [style] lays them out, over the stand-in game. */
fun touchScene(w: Int, h: Int, density: Float, style: com.pokedaisy.app.companion.TouchControlsStyle, skin: Boolean = false): () -> (@Composable () -> Unit) = {
    val installed = if (skin) DemoSkin.install(android.content.Context().filesDir) else null
    {
        val stage = com.pokedaisy.app.companion.ui.simulateTouchStage(w.toFloat(), h.toFloat(), density)
        com.pokedaisy.app.companion.ui.TouchControlsPreview(stage, style, null, androidx.compose.ui.Modifier.fillMaxSize(), skin = installed)
    }
}

/** Taps [button] in a [w]x[h] EDIT LAYOUT at [density] (its place worked out the way the editor places it). */
fun SkikoComposeUiTest.tapTouchButton(w: Int, h: Int, density: Float, style: com.pokedaisy.app.companion.TouchControlsStyle, button: com.pokedaisy.app.companion.TouchButton) {
    val stage = com.pokedaisy.app.companion.ui.simulateTouchStage(w.toFloat(), h.toFloat(), density)
    val placed = com.pokedaisy.app.companion.ui.TouchGeometry.place(style, stage.area.width, stage.area.height, density, stage.portrait)
    val item = placed.item(button) ?: return
    onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(stage.area.left + item.cx, stage.area.top + item.cy)) }
}

fun fakeRelease() = com.pokedaisy.app.AppUpdater.Release(
    "1.0.5",
    "## New\n- **LOAD SAVE**: put another save file into a game\n- INFO on every game, see [the manual](https://pokedaisy.com/docs)\n\n## Fixed\n- The ROMs folder scan",
    "", 0, "",
)

/** What a player might have for FireRed: a typed code, two from a RetroArch .cht. */
fun previewCheats() = listOf(
    com.pokedaisy.app.cheats.Cheat("INFINITE MONEY", listOf("82025838 FFFF"), "", true),
    com.pokedaisy.app.cheats.Cheat("Master Code (must be on)", listOf("000014D1 000A", "1003DBB8 0007"), "", false),
    com.pokedaisy.app.cheats.Cheat("Wild Pokemon are always shiny", listOf("12345678 9ABCDEF0"), "GSAv1", false),
)

/** [make] on the fake library's first game's CHEATS page (as its library menu opens it),
 * with [previewCheats] saved for it when [seeded]. */
fun withCheats(seeded: Boolean = true, many: Int = 0, make: () -> SettingsActivity): androidx.activity.ComponentActivity {
    val ctx = android.content.Context()
    val rom = File(ctx.filesDir, "roms/firered-hack.gba")
    val crc = SettingsActivity.cheatCrcOf(rom)!!
    // [many]: an imported cheat file's worth (RetroArch's Platinum one has 2321), GitHub #786.
    val list = if (many > 0) List(many) { i -> com.pokedaisy.app.cheats.Cheat("CODE ${i + 1}", listOf("82025838 %04X".format(i)), enabled = i % 7 == 0) }
        else previewCheats()
    if (seeded) com.pokedaisy.app.cheats.CheatStore.forCrc(okio.Path.Companion.run { ctx.filesDir.toOkioPath() }, crc).save(list)
    Prefs(ctx).cheatsEnabled = seeded
    return make().apply { intent.putExtra(SettingsActivity.EXTRA_CHEATS_ROM, rom.absolutePath) }
}

/** [make] with two of the fake library's games hidden (after [activity]'s reset). */
fun withHidden(make: () -> androidx.activity.ComponentActivity): androidx.activity.ComponentActivity {
    val ctx = android.content.Context()
    val roms = File(ctx.filesDir, "roms")
    Prefs(ctx).hiddenRoms = setOf(File(roms, "Pokemon Gaia (v3.2).gba").absolutePath, File(roms, "1636 - Pokemon Radical Red.gba").absolutePath)
    return make()
}

/** GAME KITS' page: two kits a player added (one turned off) and one this app can't read. */
fun withKits(make: () -> androidx.activity.ComponentActivity): androidx.activity.ComponentActivity {
    val ctx = android.content.Context()
    val dir = File(ctx.filesDir, "kits").apply { deleteRecursively(); mkdirs() }
    fun kit(id: String, name: String, author: String, title: String) = """
        format = 1

        [kit]
        id = '$id'
        name = '$name'
        author = '$author'
        version = 2

        [game]
        title = '$title'
        engine = 'emerald'
        sha1 = '0123456789abcdef0123456789abcdef01234567'

        [config]
        base = 'emerald'
    """.trimIndent()
    fun zip(text: String) = java.io.ByteArrayOutputStream().also { bos ->
        java.util.zip.ZipOutputStream(bos).use { z -> z.putNextEntry(java.util.zip.ZipEntry("kit.toml")); z.write(text.toByteArray()); z.closeEntry() }
    }.toByteArray()
    File(dir, "sam.emberlight.pdkit").writeBytes(zip(kit("sam.emberlight", "Emberlight", "Sam", "Emberlight Version")))
    File(dir, "rio.tidewalker.pdkit").writeBytes(zip(kit("rio.tidewalker", "Tidewalker", "Rio", "Tidewalker 2")))
    File(dir, "old.thing.pdkit").writeBytes(zip(kit("old.thing", "Old", "Someone", "Old").replace("format = 1", "format = 9")))
    Prefs(ctx).gameKitsOff = setOf("rio.tidewalker")
    Prefs(ctx).gameKitsNoticeSeen = false
    com.pokedaisy.app.GameKitFiles.load(ctx)
    // OFFICIAL KITS' list (the catalog), invented: two to GET, one that needs a newer app.
    com.pokedaisy.app.companion.kits.OfficialKitCatalogs.set(com.pokedaisy.app.companion.kits.OfficialKitCatalog.parse("""
        {"format": 1, "kits": [
          {"id": "official.starfall", "version": 1, "file": "official.starfall-1.pdkit", "name": "Starfall", "author": "PokeDaisy",
           "title": "Starfall Version", "platform": "gba", "builds": [{"name": "v2", "version": "2.0"}, {"name": "v2-1", "version": "2.1 QoL"}],
           "parts": ["dex", "guide"], "minApp": "1.0.0", "size": 9216},
          {"id": "official.mossgrove", "version": 3, "file": "official.mossgrove-3.pdkit", "name": "Mossgrove", "author": "PokeDaisy",
           "title": "Mossgrove", "platform": "nds", "builds": [{"name": "fr", "version": "French cart"}], "minApp": "1.0.0", "size": 3072},
          {"id": "official.cinderpeak", "version": 1, "file": "official.cinderpeak-1.pdkit", "name": "Cinder Peak", "author": "PokeDaisy",
           "title": "Cinder Peak", "platform": "gba", "builds": [{"name": "v1", "version": "1.0"}], "minApp": "9.0.0"}
        ]}
    """.trimIndent()), System.currentTimeMillis())
    return make()
}

/** Runs the activity's onCreate against a fake library and returns what it passed to setContent. */
/** The preview library dated ([com.pokedaisy.app.RomAdded]): every game set up a week ago, but
 * Gaia and Lazarus added an hour and a day-and-a-half ago (only Gaia still NEW), Unbound just now. */
fun datedLibrary() {
    val ctx = android.content.Context()
    val now = System.currentTimeMillis()
    val hour = 3_600_000L
    val roms = File(ctx.filesDir, "roms").listFiles().orEmpty().filter { it.isFile }
    val fresh = mapOf("Pokemon Gaia (v3.2).gba" to now - hour, "Pokemon Lazarus (v2.0).gba" to now - 36 * hour, "Pokemon Unbound (v2.1.1.1).gba" to now)
    File(ctx.filesDir, "rom-added.tsv").writeText(roms.joinToString("") { f ->
        val at = fresh[f.name]
        "${f.absolutePath}\t${at ?: now - 7 * 24 * hour}\t${if (at == null) 1 else 0}\n"
    })
    com.pokedaisy.app.RomAdded.reload()
    Prefs(ctx).librarySort = com.pokedaisy.app.LibrarySort.NAME.id
    Prefs(ctx).favoriteRoms = emptySet()
}

/** [datedLibrary] with two favorites: Radical Red and Emerald. */
fun favoriteLibrary() {
    datedLibrary()
    val ctx = android.content.Context()
    val roms = File(ctx.filesDir, "roms")
    Prefs(ctx).favoriteRoms = setOf("1636 - Pokemon Radical Red.gba", "Pokemon - Emerald Version (USA, Europe).gba")
        .map { File(roms, it).absolutePath }.toSet()
}

/**
 * [favoriteLibrary] with a game on every console (Yellow, Crystal, a Crystal hack, Platinum), so every quick
 * view has a pill, and a play history (Emerald last, then Crystal, Unbound, Yellow) for RECENT; [view] open.
 */
/** An immersive view's row dragged by hand, slowly, some way past its second game. */
fun SkikoComposeUiTest.dragShowcase() {
    onRoot().performTouchInput {
        down(androidx.compose.ui.geometry.Offset(width * 0.6f, height * 0.75f))
        repeat(30) { moveBy(androidx.compose.ui.geometry.Offset(-width * 0.0175f, 0f), 16) }
        repeat(8) { moveBy(androidx.compose.ui.geometry.Offset.Zero, 16) }
        up()
    }
}

/** The library with nothing in it. */
fun previewEmptyLibrary() {
    Prefs(android.content.Context()).setupDone = true
    File(android.content.Context().filesDir, "roms").listFiles()?.forEach { it.delete() }
}

/** [platformLibrary]'s games before GameTitles has read any of them. */
fun previewUnnamedLibrary() {
    platformLibrary()
    File(android.content.Context().filesDir, "rom-titles.tsv").delete()
    com.pokedaisy.app.GameTitles.reload()
}

/** The linked folders being looked through, halfway. */
fun SkikoComposeUiTest.previewLooking(empty: Boolean) {
    com.pokedaisy.app.companion.ui.BackgroundTasks.start(com.pokedaisy.app.companion.ui.BackgroundTasks.GAMES,
        com.pokedaisy.app.companion.i18n.tr("LOOKING FOR GAMES…")).progress(if (empty) 18 else 64, 112)
    Thread.sleep(1300)
}

fun platformLibrary(view: com.pokedaisy.app.companion.data.LibraryView = com.pokedaisy.app.companion.data.LibraryView.ALL) {
    favoriteLibrary()
    val ctx = android.content.Context()
    val prefs = Prefs(ctx)
    val roms = File(ctx.filesDir, "roms")
    val extra = mapOf(
        "Pokemon - Yellow Version (USA, Europe).gb" to Triple("Pokémon Yellow", "GB", "GB"),
        "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc" to Triple("Pokémon Crystal", "GBC", "GBC"),
        "Pokemon Crystal Clear (v2.6.0).gbc" to Triple("Pokémon Crystal Clear", "HACK", "GBC"),
        "4997 - Pokemon - Platinum Version (USA).nds" to Triple("Pokémon Platinum", "NDS", "NDS"),
        "Pokemon Emerald Randomized (seed 482913).gba" to Triple("Pokémon Emerald (Randomized)", "GBA", "GBA"),
    )
    extra.keys.forEach { File(roms, it).apply { writeText("x"); setLastModified(1_700_000_000_000L) } }
    // Dated a week ago like the others (datedLibrary), so they aren't NEW.
    val added = File(ctx.filesDir, "rom-added.tsv")
    added.appendText(extra.keys.joinToString("") { "${File(roms, it).absolutePath}\t${System.currentTimeMillis() - 7 * 24 * 3_600_000L}\t1\n" })
    com.pokedaisy.app.RomAdded.reload()
    // Every game's title, category and console (GameTitles' cache): the activity()'s six are GBA.
    val titles = File(ctx.filesDir, "rom-titles.tsv")
    // activity()'s rows (its headers and six GBA carts) and these.
    val lines = titles.readLines().filter { it.isNotBlank() } + extra.map { (n, t) ->
        val f = File(roms, n)
        "${f.absolutePath}\t${f.length()}\t${f.lastModified()}\t${t.first}\t${t.second}\t${t.third}"
    }
    titles.writeText(lines.joinToString("") { "$it\n" })
    com.pokedaisy.app.GameTitles.reload()
    for (n in listOf("Pokemon - Yellow Version (USA, Europe).gb", "Pokemon Unbound (v2.1.1.1).gba",
            "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc", "Pokemon - Emerald Version (USA, Europe).gba")) {
        prefs.pushRecentRom(File(roms, n).absolutePath)
        Thread.sleep(2)
    }
    prefs.lastRomPath = File(roms, "Pokemon - Emerald Version (USA, Europe).gba").absolutePath
    prefs.libraryView = view.id
}

/** The SAVE EDITOR's D-pad starts, as SaveEditorActivity provides them (the `pc-boxes-focus` shot). */
val pcBoxesStarts = com.pokedaisy.app.companion.ui.FocusStarts()

fun pcBoxes(
    icons: Boolean = false, sprites: Boolean = false, ds: Boolean = false, missing: Boolean = false, black: Boolean = false,
    gb: com.pokedaisy.app.companion.data.save.GbCart? = null, journey: Boolean = false, black2: Boolean? = null,
    setup: com.pokedaisy.app.companion.ui.PcBoxesState.() -> Unit = {},
): () -> (@Composable () -> Unit) = {
    val state = (if (black2 != null) pcBoxesBlack2Demo(black2) else if (gb != null) com.pokedaisy.app.companion.ui.PcBoxesState(gbDemoEditor(gb)) else if (black) pcBoxesBlackDemo() else if (ds) pcBoxesDsDemo() else if (missing) missingTargetDemo() else if (journey) pcBoxesJourneyDemo() else pcBoxesDemo()).apply(setup)
    val content: @Composable () -> Unit = { com.pokedaisy.app.companion.ui.SaveEditorText {
        androidx.compose.runtime.CompositionLocalProvider(com.pokedaisy.app.companion.ui.LocalFocusStarts provides pcBoxesStarts) {
            com.pokedaisy.app.companion.ui.PcBoxesScreen(
                state, if (black2 != null) "Pokémon Black 2" else if (gb != null) "Pokémon ${gb.name.lowercase().replaceFirstChar { it.uppercase() }}" else if (black) "Pokémon Black" else if (ds) "Pokémon HeartGold" else "Pokémon FireRed", com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(), onBack = {}, onSave = {},
                icons = if (icons) demoIcons else null, sprites = if (sprites) demoSprites else null, onTrade = if (black) null else ({}),
                onMissing = { state.missing = if (black) missingBlackDemo(state) else missingDemo(state) },
                onAddCard = if (ds) ({ state.openCard(com.pokedaisy.app.companion.data.save.SyntheticGifts.itemCard4(17, "Spring party", 62)) }) else null,
                linkSources = if (black2 != null) ::linkSourcesDemo else null,
            )
        }
    } }
    content
}

/** LOOK AT A SAVE: the made-up Brilliant Diamond save on the editor's pages, nothing to change. */
fun saveView(
    damaged: Boolean = false, setup: com.pokedaisy.app.companion.ui.PcBoxesState.() -> Unit = {},
): () -> (@Composable () -> Unit) = {
    val bytes = com.pokedaisy.app.companion.data.save.SyntheticGen8.demo().also { if (damaged) it[0x100]++ }
    val file = (com.pokedaisy.app.companion.data.save.Gen8SaveFile.parse(bytes) as com.pokedaisy.app.companion.data.save.Gen8SaveFile.Parsed.Ok).save
    val viewer = com.pokedaisy.app.companion.data.save.Gen8SaveViewer(file)
    val state = com.pokedaisy.app.companion.ui.saveViewState(viewer).apply(setup)
    val content: @Composable () -> Unit = { com.pokedaisy.app.companion.ui.SaveEditorText {
        com.pokedaisy.app.companion.ui.PcBoxesScreen(
            state, viewer.gameName, com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(), onBack = {}, onSave = {}, icons = demoIcons,
        )
    } }
    content
}

/** LOOK AT A SAVE before a save is open. */
fun saveViewPick(pick: com.pokedaisy.app.companion.ui.SaveViewPick): () -> (@Composable () -> Unit) = {
    val content: @Composable () -> Unit = { com.pokedaisy.app.companion.ui.SaveEditorText {
        com.pokedaisy.app.companion.ui.SaveViewPicker(
            pick, com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(), onBack = {}, onFile = {}, onFolder = {}, onFound = {},
        )
    } }
    content
}

/** A PC slot as a trade pick. */
fun pc(box: Int, slot: Int): com.pokedaisy.app.companion.data.save.MonRef =
    com.pokedaisy.app.companion.data.save.MonRef.Pc(com.pokedaisy.app.companion.data.save.BoxSlot(box, slot))

fun palPark(setup: com.pokedaisy.app.companion.ui.PalParkState.() -> Unit = {}): () -> (@Composable () -> Unit) = {
    val state = palParkDemo().apply(setup)
    val content: @Composable () -> Unit = { com.pokedaisy.app.companion.ui.SaveEditorText {
        com.pokedaisy.app.companion.ui.PalParkScreen(
            state, com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(), onBack = {}, onSave = {}, iconsGba = demoIcons, iconsDs = demoIcons,
        )
    } }
    content
}

fun transfer(setup: com.pokedaisy.app.companion.ui.PokeTransferState.() -> Unit = {}): () -> (@Composable () -> Unit) = {
    val state = transferDemo().apply(setup)
    val content: @Composable () -> Unit = { com.pokedaisy.app.companion.ui.SaveEditorText {
        com.pokedaisy.app.companion.ui.PokeTransferScreen(state, com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(), onBack = {}, onSave = {}, iconsGen4 = demoIcons, iconsGen5 = demoIcons)
    } }
    content
}

fun vault(empty: Boolean = false, game: String? = "em", gameBoy: Boolean = game == "cr" || game == "ye", setup: com.pokedaisy.app.companion.ui.VaultState.() -> Unit = {}): () -> (@Composable () -> Unit) = {
    val state = vaultDemo(empty, game, gameBoy).apply(setup)
    val content: @Composable () -> Unit = { com.pokedaisy.app.companion.ui.SaveEditorText {
        com.pokedaisy.app.companion.ui.VaultScreen(
            state, com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(), onBack = {}, onSave = {}, onGame = {},
            gameIcons = demoIcons, icons = demoVaultIcons, onFolder = {}, shadows = demoShadows,
        )
    } }
    content
}

fun vaultProblem(problem: com.pokedaisy.app.companion.ui.VaultProblem): () -> (@Composable () -> Unit) = {
    val content: @Composable () -> Unit = { com.pokedaisy.app.companion.ui.SaveEditorText {
        com.pokedaisy.app.companion.ui.VaultProblemScreen(problem, "/storage/0000-0000/Saves/pokedaisy-vault", com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(), {}, {}, {}, {}, {})
    } }
    content
}

fun collection(vault: Boolean = false, setup: com.pokedaisy.app.companion.ui.CollectionState.() -> Unit = {}): () -> (@Composable () -> Unit) = {
    val state = (if (vault) collectionVaultDemo() else collectionDemo()).apply(setup)
    val content: @Composable () -> Unit = { com.pokedaisy.app.companion.ui.SaveEditorText {
        com.pokedaisy.app.companion.ui.CollectionScreen(
            state, com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(), onBack = {}, icons = { demoIcons },
            onOpen = {}, onTrade = {}, onPalPark = {}, onVault = if (vault) { {} } else null, keptIcons = demoVaultIcons, livingDex = vault, shadows = demoShadows,
        )
    } }
    content
}

fun trade(gb: Boolean = false, setup: com.pokedaisy.app.companion.ui.TradeState.() -> Unit = {}): () -> (@Composable () -> Unit) = {
    val state = (if (gb) gbTradeDemo(YELLOW, CRYSTAL) else tradeDemo()).apply(setup)
    val content: @Composable () -> Unit = { com.pokedaisy.app.companion.ui.SaveEditorText {
        com.pokedaisy.app.companion.ui.TradeScreen(
            state, com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(), onBack = {}, onSave = {}, iconsA = demoIcons, iconsB = demoIcons,
        )
    } }
    content
}

/** The library with RESTORE BACKUP open on a game with two named backups and a few dated ones. */
fun backupsLibrary() = LibraryActivity().apply {
    fun row(date: String, name: String? = null) =
        com.pokedaisy.app.companion.ui.LibraryBackup(File("$date.sav"), "$date  FLASH 128K", name)
    backupPick = LibraryActivity.BackupPick(File(android.content.Context().filesDir, "roms/firered-hack.gba"), listOf(
        row("2026-12-23 21:40", "Before the last gym"), row("2026-11-02 18:05", "Team before the big trade"),
        row("2026-12-24 08:12"), row("2026-12-23 23:55"), row("2026-12-22 19:31"),
    ), hasSave = true)
}

/** The Library just after an update, its WHAT'S NEW up with 1.3.2's notes. */
fun whatsNewLibrary() = LibraryActivity().apply { whatsNew = com.pokedaisy.app.companion.WhatsNew.RELEASES.first() }

/** The Library after 5 hours of play: the support window up. */
fun gbaSlotLibrary(games: List<String> = listOf("Pokemon - Emerald Version (USA, Europe).gba", "firered-hack.gba"), modern: Boolean = false) = activity {
    if (modern) com.pokedaisy.app.companion.ui.theme.AppViews.override = com.pokedaisy.app.companion.ui.theme.AppView.MODERN
    favoriteLibrary()
    LibraryActivity().apply { gbaSlotFor = File("Pokemon HeartGold.nds") to games.map(::File) }
}

fun supportLibrary() = LibraryActivity().apply { supportAsk = true }

/** -Ptheme=CHERRY: every shot in that THEME (by its English name), else the default. */
val previewTheme: com.pokedaisy.app.companion.ui.theme.ThemeSpec =
    System.getProperty("theme").orEmpty().takeIf { it.isNotBlank() }?.let { name ->
        (com.pokedaisy.app.companion.ui.theme.APP_THEMES + com.pokedaisy.app.companion.ui.theme.SEASONAL_THEMES)
            .firstOrNull { it.label.equals(name.replace('_', ' '), ignoreCase = true) } ?: error("No theme $name")
    } ?: com.pokedaisy.app.companion.ui.theme.themeById(com.pokedaisy.app.companion.ui.theme.DAISY_THEME_ID)

/** A day inside [t]'s next window (today's, if it's on now); null for a theme that's always there. */
fun previewThemeDay(t: com.pokedaisy.app.companion.ui.theme.ThemeSpec): kotlinx.datetime.LocalDate? {
    val now = kotlin.time.Clock.System.todayIn(kotlinx.datetime.TimeZone.currentSystemDefault())
    return t.season?.let { s -> (now.year..now.year + 2).firstNotNullOf { y -> s.window(y)?.takeIf { it.endInclusive >= now } } }
        ?.let { w -> if (now in w) now else w.start.plus(kotlinx.datetime.DatePeriod(days = 1)) }
}

/** What PokeDaisyApp.onCreate hands the shared screens on Android: art files and theme storage over the shim Context. */
fun installPreviewHosts() {
    // Every screen as the next release has it: every batch on (-PflagsOff=true: as players have it now).
    (System.getProperty("flagsOff") != "true").let {
        com.pokedaisy.app.companion.FlaggedFeatures.settingsPlus = it
        com.pokedaisy.app.companion.FlaggedFeatures.modernLook = it
        com.pokedaisy.app.companion.FlaggedFeatures.gameSettings = it
        com.pokedaisy.app.companion.FlaggedFeatures.homeTab = it
        com.pokedaisy.app.companion.FlaggedFeatures.shinyHunt = it
        com.pokedaisy.app.companion.FlaggedFeatures.spoilerFree = it
        com.pokedaisy.app.companion.FlaggedFeatures.missions = it
    }
    // -Paccess=true: the accessibility batch too (off for players until it's tried); -Pcontrast=true: every shot in HIGH CONTRAST.
    com.pokedaisy.app.companion.FlaggedFeatures.accessibility = System.getProperty("access") == "true"
    if (System.getProperty("contrast") == "true") com.pokedaisy.app.companion.ui.theme.HighContrast.override = true
    val context = android.content.Context()
    com.pokedaisy.app.companion.data.RomArt.filesDir = okio.Path.Companion.run { context.filesDir.toOkioPath() }
    val prefs = Prefs(context)
    com.pokedaisy.app.companion.ui.theme.ThemeStore.current = object : com.pokedaisy.app.companion.ui.theme.ThemeStore {
        override var appTheme by prefs::appTheme
        override var themeBeforeSeasonal by prefs::themeBeforeSeasonal
        override var darkMode by prefs::darkMode
    }
    com.pokedaisy.app.companion.ui.DocsSources.current = com.pokedaisy.app.StoreDocsSource(context)
    com.pokedaisy.app.companion.ui.theme.FontSource.current = com.pokedaisy.app.PreviewFonts(context)
    // The app's own codec, over the android.graphics shims.
    com.pokedaisy.app.companion.ui.PictureCodec.current = com.pokedaisy.app.AndroidPictures
    com.pokedaisy.app.companion.ui.DeviceDates.current = com.pokedaisy.app.JvmDeviceDates
    com.pokedaisy.app.cheats.CheatParser.current = com.pokedaisy.app.cheats.PreviewCheatParser
}

/** Saves and puts on [t]; for a limited-time one the theme clock moves into its window (so it isn't put away). */
fun wearPreviewTheme(t: com.pokedaisy.app.companion.ui.theme.ThemeSpec) {
    val day = previewThemeDay(t)
    // The docs' shots on a day with no holiday theme, so they don't change with the date they're made on.
    val today = kotlin.time.Clock.System.todayIn(kotlinx.datetime.TimeZone.currentSystemDefault())
    val quiet = kotlinx.datetime.LocalDate(today.year, 6, 15).takeIf { System.getProperty("docs") == "true" }
    com.pokedaisy.app.companion.ui.theme.ThemeClock.today = { day ?: quiet ?: today }
    Prefs(android.content.Context()).appTheme = t.id
    com.pokedaisy.app.companion.ui.theme.AppColors.applyTheme(t)
}

internal fun themeNamed(label: String) =
    (com.pokedaisy.app.companion.ui.theme.APP_THEMES + com.pokedaisy.app.companion.ui.theme.SEASONAL_THEMES).first { it.label == label }

/** The Library with a theme on: [label]'s (English) saved before it opens. */
fun themedLibrary(label: String) = run { wearPreviewTheme(themeNamed(label)); LibraryActivity() }

/** The Library as a limited-time theme's dates come ([label], English): its popup up over the theme worn now. */
fun seasonalLibrary(label: String) = run {
    val t = themeNamed(label)
    val day = previewThemeDay(t)!!
    com.pokedaisy.app.companion.ui.theme.ThemeClock.today = { day }
    Prefs(android.content.Context()).seasonalThemesShown = emptySet()
    LibraryActivity().apply { seasonalTheme = t }
}

/**
 * MY LOOK with things added, for its shots: two themes from files (MIDNIGHT worn when [wearTheme]), a font (the app's own
 * Nunito under another name, standing in for a player's), and with [picture] a drawn landscape behind the app ([companion]:
 * behind the companion too). No third-party picture or font is ever used here.
 */
fun withMyLook(picture: Boolean = false, companion: Boolean = false, wearTheme: Boolean = false, wearFont: Boolean = false) {
    val look = com.pokedaisy.app.companion.ui.theme.CustomLook
    fun theme(json: String) = com.pokedaisy.app.companion.ui.theme.ThemeFiles.import(mapOf("theme.json" to json.encodeToByteArray()))
    val midnight = theme("""{ "name": "MIDNIGHT", "color": "#3D6FE0", "glows": ["#C4DAFF", "#FFD6E8", "#D6F0FF"] }""")
    theme("""{ "name": "PEACH", "color": "#E8743C" }""")
    val font = look.addFont("Rounded Demo.ttf", File("fonts/Nunito-ExtraBold.ttf").readBytes())
    if (wearTheme) { Prefs(android.content.Context()).appTheme = midnight.id; com.pokedaisy.app.companion.ui.theme.AppColors.applyTheme(midnight) }
    if (wearFont) com.pokedaisy.app.companion.ui.theme.AppFonts.wear(font)
    if (picture) {
        look.previewApp = demoLookPicture()
        look.setBackground(false, com.pokedaisy.app.companion.ui.theme.LookBackground.PICTURE)
    }
    if (companion) {
        look.previewCompanion = demoLookPicture()
        look.setBackground(true, com.pokedaisy.app.companion.ui.theme.LookBackground.SAME_AS_APP)
    }
}

/** The library's view pick-list (the header's view button), then [label]'s view. */
fun androidx.compose.ui.test.SkikoComposeUiTest.pickLibraryView(label: String) {
    onNodeWithContentDescription("Library view").performSemanticsAction(SemanticsActions.OnClick)
    // By its action, not a pointer: in MODERN and upright the pick-list's row could be outside the window's input area.
    // MODERN writes its pick-lists in mixed case ("Spotlight").
    onNodeWithText(label, ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
}

/** A landscape drawn in code (a dusk sky, a sun, two rows of hills): MY LOOK's stand-in for a player's photo. */
fun demoLookPicture(w: Int = 1280, h: Int = 720): androidx.compose.ui.graphics.ImageBitmap {
    val px = IntArray(w * h)
    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = (((a shr s) and 0xFF) * (1 - t) + ((b shr s) and 0xFF) * t).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
    val sunX = w * 0.68f; val sunY = h * 0.5f; val sunR = h * 0.16f
    for (y in 0 until h) for (x in 0 until w) {
        var c = mix(0xFF8C78D0.toInt(), 0xFFFFCDA0.toInt(), (y.toFloat() / (h * 0.72f)).coerceIn(0f, 1f))
        val d = kotlin.math.hypot(x - sunX, y - sunY)
        if (d < sunR) c = mix(c, 0xFFFFF2C8.toInt(), 0.9f) else if (d < sunR * 2.2f) c = mix(c, 0xFFFFE8B8.toInt(), 0.35f * (1 - (d - sunR) / (sunR * 1.2f)).coerceIn(0f, 1f))
        val far = h * (0.66f + 0.06f * kotlin.math.sin(x / (w * 0.13f)))
        val near = h * (0.8f + 0.07f * kotlin.math.sin(x / (w * 0.21f) + 1.7f))
        if (y > far) c = mix(0xFF5E8F9E.toInt(), 0xFF4A7686.toInt(), ((y - far) / (h - far)).coerceIn(0f, 1f))
        if (y > near) c = mix(0xFF3F6B5E.toInt(), 0xFF2C5046.toInt(), ((y - near) / (h - near)).coerceIn(0f, 1f))
        px[y * w + x] = c
    }
    return com.pokedaisy.app.companion.ui.imageBitmapOf(px, w, h)
}

/** The activity [activity] made last (a shot's action presses its keys). */
var lastActivity: androidx.activity.ComponentActivity? = null

fun activity(expandIntro: Boolean = false, start: Boolean = false, battleStyleIntro: Boolean = false, customizeIntro: Int? = null, make: () -> androidx.activity.ComponentActivity): () -> (@Composable () -> Unit) = {
    val ctx = android.content.Context()
    val roms = File(ctx.filesDir, "roms").apply { mkdirs() }
    // Dump-style file names, as players have them; firered-hack stays unrecognised (a hack it doesn't know).
    val names = listOf(
        "firered-hack.gba", "Pokemon Unbound (v2.1.1.1).gba", "Pokemon - Emerald Version (USA, Europe).gba",
        "1636 - Pokemon Radical Red.gba", "Pokemon Gaia (v3.2).gba", "Pokemon Emerald Imperium (v1.3.1).gba",
    )
    roms.listFiles()?.forEach { it.delete() }
    names.forEach { File(roms, it).apply { writeText("x"); setLastModified(1_700_000_000_000L) } }
    // What GameTitles.identify would have cached for the real ROMs (the fakes don't hash to them).
    val titles = mapOf(names[1] to "Pokémon Unbound", names[2] to "Pokémon Emerald", names[3] to "Pokémon Radical Red", names[4] to "Pokémon Gaia")
    // ... and what kind each is (the cover when a game has no art): Emerald retail GBA, the rest hacks.
    // Headed like GameTitles writes it (#known, #categories), else every row reads as stale; all GBA carts.
    val known = com.pokedaisy.app.GameTitles::class.java.getDeclaredField("KNOWN").apply { isAccessible = true }.get(null) as String
    File(ctx.filesDir, "rom-titles.tsv").writeText("$known\n#categories\t6\n" + names.joinToString("") { n ->
        val f = File(roms, n)
        val kind = if (n == names[2]) "GBA" else "HACK"
        "${f.absolutePath}\t${f.length()}\t${f.lastModified()}\t${titles[n].orEmpty()}\t$kind\tGBA\n"
    })
    com.pokedaisy.app.GameTitles.reload()
    File(ctx.filesDir, "saves").mkdirs()
    File(ctx.filesDir, "saves/firered-hack.sav").writeText("x")
    val prefs = Prefs(ctx)
    // ScreenScraper on, as players get it since 2026-11-23 (FeatureFlags): signed out, so it shows no media.
    com.pokedaisy.app.BuildConfig.FEATURE_SCREENSCRAPER = true
    com.pokedaisy.app.ScreenScraperClient.enabled = true
    // EXPAND's one-time introduction covers the Library: only its own shot shows it.
    prefs.expandIntroSeen = !expandIntro
    // BATTLE STYLE's one-time pick, likewise.
    prefs.battleStyleAsked = !battleStyleIntro
    // CUSTOMIZE's one-time ask, likewise (its value: FirstLook's ASK_DUE, or ASK_LATER for the second ask without LATER).
    prefs.customizeAsk = customizeIntro ?: com.pokedaisy.app.companion.FirstLook.ASK_DONE
    prefs.battleStyle = 0
    // The classic library, no ScreenScraper popup: the launcher / popup shots turn them on in their make().
    prefs.dualScreenLauncher = false
    prefs.launcherSwapped = false
    prefs.screenScraperAsked = true
    prefs.screenScraperUser = null; prefs.screenScraperPassword = null
    File(ctx.filesDir, "media").deleteRecursively()
    prefs.steamGridDbApiKey = null
    prefs.libraryViewMode = 0
    prefs.romsFolders = emptyList()
    prefs.hiddenRoms = emptySet()
    prefs.hotkeysEnabled = true
    prefs.savesDirOverride = null
    prefs.gameAspect = com.pokedaisy.app.companion.GameAspect.ORIGINAL
    prefs.statusBar = false
    // MY LOOK: nothing added (no themes, fonts or pictures of the player's); a shot that wants some calls withMyLook().
    File(ctx.filesDir, "look").deleteRecursively()
    com.pokedaisy.app.companion.ui.theme.CustomLook.let { look ->
        look.dir = okio.Path.Companion.run { File(ctx.filesDir, "look").toOkioPath() }
        look.load()
        look.setBackground(false, com.pokedaisy.app.companion.ui.theme.LookBackground.DEFAULT)
        look.setBackground(true, com.pokedaisy.app.companion.ui.theme.LookBackground.DEFAULT)
        look.changeSideBars(com.pokedaisy.app.companion.ui.theme.SideBars.DEFAULT)
        look.changeTabIcons(false)
        look.changeTabBar(com.pokedaisy.app.companion.ui.theme.TabBarPlace.BOTTOM, false)
        look.changeMenuBar(com.pokedaisy.app.companion.ui.theme.MenuBarPlace.AUTO, com.pokedaisy.app.companion.ui.theme.MenuBarSize.AUTO)
        look.previewApp = null; look.previewCompanion = null; look.previewBars = null
        previewBoxMove = false
        previewCenterHere = false
    }
    if (com.pokedaisy.app.companion.ui.theme.AppFonts.setting == com.pokedaisy.app.companion.ui.theme.AppFont.CUSTOM) {
        com.pokedaisy.app.companion.ui.theme.AppFonts.set(com.pokedaisy.app.companion.ui.theme.AppFont.DEFAULT)
    }
    // The default theme (PokeDaisy, or -Ptheme's); a shot that wants another sets it in its make().
    wearPreviewTheme(previewTheme)
    // No limited-time theme's popup over the library shots: only the shots that want one.
    prefs.seasonalThemesShown = com.pokedaisy.app.companion.ui.theme.SEASONAL_THEMES.mapNotNull { t ->
        t.season?.windowOn(com.pokedaisy.app.companion.ui.theme.ThemeClock.today())?.let { com.pokedaisy.app.companion.ui.theme.announceKey(t, it) }
    }.toSet()
    File(ctx.filesDir, "states").deleteRecursively()
    File(ctx.filesDir, "cheats").deleteRecursively()
    prefs.cheatsEnabled = false
    prefs.coopRelayOnly = false; prefs.coopRelayUrl = null
    prefs.touchControlsStyle = com.pokedaisy.app.companion.TouchControlsStyle()
    prefs.portraitCompanionUnderGame = false
    prefs.libraryView = com.pokedaisy.app.companion.data.LibraryView.ALL.id
    prefs.lastRomPath = File(roms, names[0]).absolutePath
    names.take(3).reversed().forEach { prefs.pushRecentRom(File(roms, it).absolutePath) }
    make().also { a ->
        lastActivity = a
        a.onCreate(null)
        if (start) a.onStart()
    }
    androidx.activity.compose.Captured.content!!
}

// ---- CLOUD SYNC: an in-memory cloud (FakeCloud), never the network ---------------------------------------------------

/** CLOUD SYNC over a fake cloud; [settingsFrom]: another device sent its settings there (USE CLOUD SETTINGS). */
internal fun cloudSettings(signedIn: Boolean, firstSyncDone: Boolean = true, settingsFrom: String? = null, friends: Boolean = false): SettingsActivity {
    val ctx = android.content.Context()
    val cloud = com.pokedaisy.app.cloud.FakeCloud.preview()
    if (friends) previewFriends(cloud)
    settingsFrom?.let { cloud.device(it).putSettings("{\"format\":\"pokedaisy-settings\"}", "1.7.0") }
    if (signedIn) com.pokedaisy.app.cloud.Cloud.usePreview(ctx, cloud.device("AYN Thor", "thor"), firstSyncDone)
    else com.pokedaisy.app.cloud.Cloud.usePreviewSignedOut(ctx)
    return SettingsActivity()
}

/** Made-up friends (invented creatures' names, never real ones), their shown games and a trade each way. */
private fun previewFriends(cloud: com.pokedaisy.app.cloud.FakeCloud) {
    val now = System.currentTimeMillis()
    fun mon(species: Int, name: String, level: Int) = com.pokedaisy.app.cloud.TradeMon(species, species, level, name, null, false, false, listOf(10, 10))
    val misty = com.pokedaisy.app.cloud.CloudFriend("misty", "Misty", now - 20 * 86_400_000L)
    val brock = com.pokedaisy.app.cloud.CloudFriend("brock", "Brock", now - 3 * 86_400_000L)
    cloud.friendName = "Lidor"
    cloud.friends += listOf(brock, misty)
    cloud.friendGames["misty"] = listOf(com.pokedaisy.app.cloud.SharedGame("x", "Pokémon FireRed", "gba", "MISTY", 1234, 5, 88,
        listOf(mon(1, "EMBERPUP", 23), mon(2, "TIDEFIN", 25)), now - 600_000))
    val game = com.pokedaisy.app.cloud.TradeGame("e".repeat(40), "Pokémon Emerald", "E", false, true, true)
    cloud.trades += com.pokedaisy.app.cloud.CloudTrade("t1", "misty", cloud.uid, "Misty", "Lidor", "offered",
        com.pokedaisy.app.cloud.TradeSideInfo(null, mon(1, "EMBERPUP", 23), game), null, now - 3_600_000)
    cloud.trades += com.pokedaisy.app.cloud.CloudTrade("t2", cloud.uid, "brock", "Lidor", "Brock", "accepted",
        com.pokedaisy.app.cloud.TradeSideInfo(null, mon(3, "STONEBUG", 30), game),
        com.pokedaisy.app.cloud.TradeSideInfo(null, mon(4, "BREEZEL", 18), game), now - 7_200_000)
}

private fun androidx.compose.ui.test.SkikoComposeUiTest.openCloud() {
    onNodeWithText(com.pokedaisy.app.companion.i18n.tr("CLOUD SYNC")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    com.pokedaisy.app.cloud.Cloud.settle()
    waitForIdle()
}

/** CLOUD SYNC > FRIENDS: the group's title and its row share the word; the row is the second. */
private fun androidx.compose.ui.test.SkikoComposeUiTest.friendsRow() {
    onAllNodesWithText(com.pokedaisy.app.companion.i18n.tr("FRIENDS"))[1].performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    repeat(3) { com.pokedaisy.app.cloud.Cloud.settle(); waitForIdle() }
}

private fun androidx.compose.ui.test.SkikoComposeUiTest.cloudRow(label: String) {
    onNodeWithText(com.pokedaisy.app.companion.i18n.tr(label)).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    com.pokedaisy.app.cloud.Cloud.settle()
    waitForIdle()
    com.pokedaisy.app.cloud.Cloud.settle()
    waitForIdle()
}

@Composable
private fun cloudConflictShot() {
    val m = com.pokedaisy.app.companion.ui.rememberGbaTextMetrics()
    val now = System.currentTimeMillis()
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF2B3A55))) {
        com.pokedaisy.app.cloud.CloudConflictWindow(
            "FireRed",
            com.pokedaisy.app.cloud.SaveSummary("RED", 1, playMinutes = 1260, badges = 5, dexCaught = 64, saveCounter = 210),
            com.pokedaisy.app.cloud.CloudHead("1".repeat(40), 7, "v7", com.pokedaisy.app.cloud.VersionKind.SAVE, "a", 131072, "gba", "FireRed",
                "phone", "Pixel 8", now - 3 * 3_600_000, "t",
                com.pokedaisy.app.cloud.SaveSummary("RED", 1, playMinutes = 1335, badges = 6, dexCaught = 71, saveCounter = 224)),
            first = false, m = m, onLocal = {}, onCloud = {}, onLater = {},
        )
    }
}

/** ScreenScraper turned on (FeatureFlags.screenScraper), as a build with `-Ppokedaisy.screenScraper=true` would have it. */
fun <T> withScreenScraper(make: () -> T): T {
    com.pokedaisy.app.BuildConfig.FEATURE_SCREENSCRAPER = true
    com.pokedaisy.app.ScreenScraperClient.enabled = true
    return make()
}

// ---- co-op (Settings > CO-OP): invented players and an invented invite, no network ----------------------------------------

/** A trainer name in the Emerald charset: 8 bytes, 0xFF-padded. */
private fun coopName(name: String): ByteArray = ByteArray(8) { 0xFF.toByte() }.also { b ->
    name.forEachIndexed { i, c ->
        b[i] = when (c) { in 'A'..'Z' -> 0xBB + (c - 'A'); in 'a'..'z' -> 0xD5 + (c - 'a'); else -> 0 }.toByte()
    }
}

private fun coopSave(name: String, trainerId: Int) = com.pokedaisy.app.companion.coop.CoopSaveId(trainerId, 0x1234, coopName(name))

private fun coopPartner(name: String, trainerId: Int) = com.pokedaisy.app.companion.coop.CoopPartner(
    com.pokedaisy.app.companion.coop.CoopPeerId("ab".repeat(32)), name, trainerId, false, coopSave(name, trainerId),
)

private fun coopPair() = com.pokedaisy.app.companion.coop.CoopPair(coopSave("RED", 12345), "Emerald (RED)", coopPartner("LEAF", 40404), null, 0L)

/** An invented ticket (no device has this key): what the invite's QR code and link carry. */
private val COOP_TICKET = com.pokedaisy.app.companion.coop.CoopTicket(
    com.pokedaisy.app.companion.coop.CoopPeerId("ab".repeat(32)), ByteArray(16) { it.toByte() }, emptyList(),
).encode()

private val COOP_CHOICES by lazy {
    val dir = File(android.content.Context().filesDir, "coop-saves").apply { mkdirs() }
    listOf(
        com.pokedaisy.app.companion.ui.CoopSaveChoice(okio.Path.Companion.run { File(dir, "a.sav").toOkioPath() }, "Pokémon Emerald", coopSave("RED", 12345), null),
        com.pokedaisy.app.companion.ui.CoopSaveChoice(okio.Path.Companion.run { File(dir, "b.sav").toOkioPath() }, "Pokémon Emerald (second copy)", coopSave("MAY", 777), "LEAF"),
        com.pokedaisy.app.companion.ui.CoopSaveChoice(okio.Path.Companion.run { File(dir, "c.sav").toOkioPath() }, "Pokémon Emerald (never saved)", null, null),
    )
}

/** ROOMS with a code, listed, and two open rooms of invented trainers. */
private val COOP_ROOMS = com.pokedaisy.app.companion.ui.CoopRoomsUi(
    true,
    com.pokedaisy.app.companion.coop.CoopLobby.State(
        code = "K7Q4MX", listed = true,
        rooms = listOf(
            com.pokedaisy.app.companion.coop.CoopLobbyWire.Listing("ZP3W8H", "ANNA", 0),
            com.pokedaisy.app.companion.coop.CoopLobbyWire.Listing("C9TXR2", "BEN", 12),
        ),
    ),
)

/** Settings with RELAY ONLY / a relay / one pairing on disk as the shot wants them; [preview] is the pairing page's stand-in. */
internal fun coopSettings(
    relayOnly: Boolean = false, relay: String? = null, paired: Boolean = false,
    preview: com.pokedaisy.app.companion.ui.CoopPairView? = null,
): SettingsActivity {
    val ctx = android.content.Context()
    val prefs = Prefs(ctx)
    prefs.coopRelayOnly = relayOnly
    prefs.coopRelayUrl = relay
    val file = File(File(ctx.filesDir, "coop"), "pairs.json")
    file.delete()
    if (paired) com.pokedaisy.app.companion.coop.CoopPairs(okio.Path.Companion.run { file.toOkioPath() }).add(coopPair())
    return SettingsActivity().also { it.coop.preview = preview }
}

private fun coopSteps(): Map<String, com.pokedaisy.app.companion.coop.CoopPairing.Step> {
    val lan = listOf(
        com.pokedaisy.app.companion.coop.CoopPairing.LanEntry(com.pokedaisy.app.companion.coop.CoopPeerId("cd".repeat(32)), "LEAF"),
        com.pokedaisy.app.companion.coop.CoopPairing.LanEntry(com.pokedaisy.app.companion.coop.CoopPeerId("ef".repeat(32)), "BRENDAN"),
    )
    return mapOf(
        "invite" to com.pokedaisy.app.companion.coop.CoopPairing.Step.Inviting(COOP_TICKET, lan),
        "confirm" to com.pokedaisy.app.companion.coop.CoopPairing.Step.Confirm(coopPartner("LEAF", 40404)),
        "waiting" to com.pokedaisy.app.companion.coop.CoopPairing.Step.WaitingForPartner(coopPartner("LEAF", 40404)),
        "paired" to com.pokedaisy.app.companion.coop.CoopPairing.Step.Paired(coopPair()),
        "failed-rom" to com.pokedaisy.app.companion.coop.CoopPairing.Step.Failed(com.pokedaisy.app.companion.coop.CoopPairing.CoopPairFail.DIFFERENT_ROM),
        "failed-same-save" to com.pokedaisy.app.companion.coop.CoopPairing.Step.Failed(com.pokedaisy.app.companion.coop.CoopPairing.CoopPairFail.SAME_SAVE),
    )
}

/** The launcher (a second screen, Settings > DUAL-SCREEN LAUNCHER on): [swapped] = the list on the
 * second screen; [media] = stand-in ScreenScraper media for two games; [signedIn] = an account. */
fun launcher(swapped: Boolean = false, media: Boolean = true, signedIn: Boolean = true, second: Boolean = false, grid: Boolean = false,
             save: Boolean = false, empty: Boolean = false, bar: Boolean = false, plain: Boolean = false): () -> (@Composable () -> Unit) {
    val main = activity(start = true) {
        if (bar) com.pokedaisy.app.previewBar = 24.dp
        if (empty) File(android.content.Context().filesDir, "roms").listFiles()?.forEach { it.delete() }
        if (empty) Prefs(android.content.Context()).setupDone = true
        if (plain) File(android.content.Context().filesDir, "covers").listFiles()?.forEach { it.delete() }
        val ctx = android.content.Context()
        val prefs = Prefs(ctx)
        prefs.dualScreenLauncher = true
        prefs.launcherSwapped = swapped
        prefs.libraryViewMode = if (grid) 1 else 0
        if (signedIn) { prefs.screenScraperUser = "preview"; prefs.screenScraperPassword = "x" }
        if (media) fakeMedia(ctx)
        // Media or an account only mean something with ScreenScraper on; without either, the launcher players get now.
        (if (media || signedIn || plain) withScreenScraper { LibraryActivity() } else LibraryActivity()).apply {
            launcherVideo = null
            if (save) launcherGlance = { fakeGlance() }
        }
    }
    return if (!second) main else ({ main(); com.pokedaisy.app.CapturedSecond.content!! })
}

/** A stand-in save card (the launcher's SaveGlance): a made-up trainer and the docs' invented creatures, never a real game's. */
fun fakeGlance(): com.pokedaisy.app.SaveGlance {
    fun icon(species: Int) = creatureIcon(species)?.let { File(it) }?.takeIf { it.isFile }
        ?.let { com.pokedaisy.app.companion.ui.decodeImage(it.readBytes()) }
    return com.pokedaisy.app.SaveGlance(
        trainer = "DAISY", trainerId = 4821, playTime = "23:47", money = 48_210, badges = 5 to 8, dexCaught = 87,
        party = listOf(4 to 36, 25 to 33, 7 to 34, 1 to 31, 133 to 29, 16 to 30).map { (s, lv) -> com.pokedaisy.app.GlanceMon(icon(s), lv, false) },
        tools = listOf(com.pokedaisy.app.SaveTool.EDITOR, com.pokedaisy.app.SaveTool.TRADE, com.pokedaisy.app.SaveTool.COLLECTION, com.pokedaisy.app.SaveTool.PAL_PARK),
    )
}

/**
 * Stand-in ScreenScraper media for the preview library's first two games - drawn shapes and made-up
 * facts, never a game's real art or text (the site / previews' rule).
 */
fun fakeMedia(ctx: android.content.Context) {
    val root = File(ctx.filesDir, "media").apply { deleteRecursively(); mkdirs() }
    // Real media from `gradle sscheck` (-PssMedia): each preview ROM gets its game's folder.
    val real = System.getProperty("ssMedia").orEmpty().takeIf { it.isNotBlank() }?.let(::File)
    if (real != null) {
        mapOf(
            "firered-hack.gba" to "Pokémon FireRed", "Pokemon Unbound (v2.1.1.1).gba" to "Pokémon Unbound",
            "Pokemon - Emerald Version (USA, Europe).gba" to "Pokémon Emerald", "1636 - Pokemon Radical Red.gba" to "Pokémon Radical Red",
            "Pokemon Gaia (v3.2).gba" to "Pokémon Gaia", "Pokemon Emerald Imperium (v1.3.1).gba" to "Pokémon Emerald Imperium",
        ).forEach { (rom, title) -> File(real, title).takeIf { it.isDirectory }?.copyRecursively(File(root, rom), overwrite = true) }
        return
    }
    fun png(f: File, w: Int, h: Int, draw: (java.awt.Graphics2D) -> Unit) {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        draw(g)
        g.dispose()
        f.parentFile.mkdirs()
        javax.imageio.ImageIO.write(img, "png", f)
    }
    listOf(
        Triple("firered-hack.gba", java.awt.Color(0xD8, 0x50, 0x30), "Preview Quest Red"),
        Triple("Pokemon Unbound (v2.1.1.1).gba", java.awt.Color(0x60, 0x40, 0xB0), "Preview Quest Violet"),
    ).forEach { (rom, tint, name) ->
        val dir = File(root, rom)
        png(File(dir, "box.img"), 480, 480) { g ->
            g.paint = java.awt.GradientPaint(0f, 0f, tint, 480f, 480f, tint.darker().darker())
            g.fillRect(0, 0, 480, 480)
            g.color = java.awt.Color(255, 255, 255, 200)
            g.fillOval(120, 140, 240, 240)
            g.color = java.awt.Color.WHITE
            g.font = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 44)
            g.drawString("BOX ART", 150, 90)
        }
        png(File(dir, "screenshot.img"), 240, 160) { g ->
            g.color = java.awt.Color(0x58, 0xA8, 0x48); g.fillRect(0, 0, 240, 160)
            g.color = java.awt.Color(0x38, 0x80, 0x30)
            for (x in 0 until 240 step 16) for (y in 0 until 160 step 16) if ((x + y) / 16 % 3 == 0) g.fillRect(x, y, 16, 16)
            g.color = java.awt.Color(0xF0, 0xE0, 0xA0); g.fillRect(96, 0, 48, 160)
            g.color = tint; g.fillRect(112, 72, 16, 16)
        }
        png(File(dir, "fanart.img"), 1280, 720) { g ->
            g.paint = java.awt.GradientPaint(0f, 0f, tint.brighter(), 1280f, 720f, java.awt.Color(0x20, 0x30, 0x60))
            g.fillRect(0, 0, 1280, 720)
            g.color = java.awt.Color(255, 255, 255, 60)
            for (i in 0 until 9) g.fillOval(i * 150 - 40, 380 - (i % 3) * 120, 260, 260)
        }
        png(File(dir, "wheel.img"), 800, 200) { g ->
            g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.font = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 96)
            g.color = java.awt.Color(0x20, 0x20, 0x40); g.drawString("PREVIEW", 112, 148)
            g.color = java.awt.Color(0xF8, 0xD0, 0x30); g.drawString("PREVIEW", 104, 140)
        }
        // A GBA cartridge's picture, see-through round it (ScreenScraper's support-2D): CARTRIDGES' own one.
        png(File(dir, "cart.img"), 520, 320) { g ->
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
            g.color = java.awt.Color(0x50, 0x50, 0x5C); g.fillRoundRect(4, 4, 512, 312, 40, 40)
            g.color = tint; g.fillRoundRect(50, 70, 420, 210, 24, 24)
            g.color = java.awt.Color.WHITE
            g.font = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 56)
            g.drawString("CART", 175, 195)
        }
        File(dir, "info.json").writeText(
            org.json.JSONObject()
                .put("id", "1").put("found", true).put("checkedAt", 1L)
                .put("name", name)
                .put("synopsis", "A made-up story for the preview: a young trainer sets out from a quiet town with one partner, crosses eight routes, meets a rival at every turn and finds out what the strange tower on the hill is hiding.")
                .put("released", "2026-01-01")
                .put("developer", "Preview Studio")
                .put("publisher", "Sample Games")
                .put("genre", "Role playing game / Adventure")
                .put("players", "1-2")
                .put("rating", "17")
                .toString(),
        )
    }
}

/**
 * Stand-in covers for the preview library's games in the shapes real ones come in (a tall box, a wide one, a square
 * cart label): drawn shapes with BOX ART on them, never a game's real art. The immersive views crop them to their
 * frames; a cover that isn't square once ran over its frame.
 */
fun fakeCovers(ctx: android.content.Context, frontSize: Pair<Int, Int> = 320 to 480) {
    val dir = File(com.pokedaisy.app.AppStorage.root(ctx), "covers").apply { mkdirs() }
    listOf(
        Triple("Pokemon - Emerald Version (USA, Europe).gba", java.awt.Color(0x30, 0x90, 0x60), frontSize),
        Triple("Pokemon Unbound (v2.1.1.1).gba", java.awt.Color(0x60, 0x40, 0xB0), 640 to 360),
        Triple("firered-hack.gba", java.awt.Color(0xD8, 0x50, 0x30), 400 to 400),
        Triple("1636 - Pokemon Radical Red.gba", java.awt.Color(0xB0, 0x20, 0x30), 300 to 500),
        Triple("Pokemon Gaia (v3.2).gba", java.awt.Color(0x30, 0x70, 0xC0), 600 to 300),
    ).forEach { (rom, tint, size) ->
        val (w, h) = size
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.paint = java.awt.GradientPaint(0f, 0f, tint.brighter(), w.toFloat(), h.toFloat(), tint.darker().darker())
        g.fillRect(0, 0, w, h)
        // A frame at the picture's own edges: cut off by the view's crop, it shows where the crop went.
        g.color = java.awt.Color.YELLOW
        g.stroke = java.awt.BasicStroke(10f)
        g.drawRect(5, 5, w - 10, h - 10)
        g.color = java.awt.Color(255, 255, 255, 200)
        val r = minOf(w, h) / 2
        g.fillOval((w - r) / 2, (h - r) / 2, r, r)
        g.color = java.awt.Color.WHITE
        g.font = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, minOf(w, h) / 9)
        g.drawString("BOX ART", w / 10, h / 6)
        g.dispose()
        javax.imageio.ImageIO.write(img, "png", File(dir, "$rom.png"))
    }
    // The game in front (Emerald) with ScreenScraper's stand-in media too: its wheel logo makes SPOTLIGHT's title its tallest.
    val media = File(ctx.filesDir, "media")
    File(media, "firered-hack.gba").takeIf { it.isDirectory }
        ?.copyRecursively(File(media, "Pokemon - Emerald Version (USA, Europe).gba"), overwrite = true)
}

/** Presses [code] (a KeyEvent.KEYCODE_*) on the activity the shot made. */
fun SkikoComposeUiTest.pressKey(code: Int) {
    runOnIdle {
        lastActivity?.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code))
        lastActivity?.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code))
    }
    waitForIdle()
}

/** The window and any popups over it (a DropdownMenu is its own root), each
 * drawn where it sits in the window. */
fun SkikoComposeUiTest.captureAllRoots(): java.awt.image.BufferedImage {
    val roots = onAllNodes(isRoot())
    val nodes = roots.fetchSemanticsNodes()
    val base = roots[0].captureToImage().toAwtImage()
    val g = base.createGraphics()
    for (i in 1 until nodes.size) {
        val pos = nodes[i].positionInWindow
        g.drawImage(roots[i].captureToImage().toAwtImage(), pos.x.toInt(), pos.y.toInt(), null)
    }
    g.dispose()
    return base
}

/**
 * FireRed / Emerald art comes from the ROM (RomArt), so rebuild it into the
 * shimmed filesDir from -PartRoms (comma-separated), -Prom and the decomp
 * builds under $DECOMPS, whichever exist. With none, those games show their fallbacks.
 */
fun romArt() {
    val decomps = System.getProperty("decomps").orEmpty()
    val roms = System.getProperty("artRoms").orEmpty().split(",") + System.getProperty("rom").orEmpty() +
        (if (decomps.isBlank()) emptyList() else
            listOf("pokefirered/pokefirered_rev1.gba", "pokeemerald/pokeemerald.gba").map { File(decomps, it).path })
    val dir = RomArt.dir(android.content.Context().filesDir.toOkioPath())
    for (f in roms.filter { it.isNotBlank() }.map(::File).filter { it.isFile }.distinct()) {
        if (RomArt.OUTPUTS.all { dir.resolve(it).toFile().isFile }) break
        val wrote = RomArt.extractTo(f.readBytes(), dir)
        if (wrote.isNotEmpty()) println("rom art: ${wrote.size} files from ${f.name}")
    }
    RomArt.OUTPUTS.filter { !dir.resolve(it).toFile().isFile }.takeIf { it.isNotEmpty() }?.let { println("rom art missing (no ROM for it): $it") }
    // PLAYER LOOK's heroes, kept from the same ROMs (the `*-look` shots wear one).
    val filesDir = android.content.Context().filesDir.toOkioPath()
    // Ruby's build is retail byte for byte: Ruby / Sapphire's two heroes.
    for (f in (roms + File(decomps, "pokeruby/pokeruby_rev1.gba").path).filter { it.isNotBlank() }.map(::File).filter { it.isFile }.distinct()) {
        if (com.pokedaisy.app.companion.data.LookArt.available(filesDir).size == com.pokedaisy.app.companion.data.LookChar.entries.size) break
        val kept = com.pokedaisy.app.companion.data.LookArt.keep(filesDir, com.pokedaisy.app.companion.data.PlayerLook.scan(f.readBytes()))
        if (kept.isNotEmpty()) println("player look: $kept from ${f.name}")
    }
    // Its Pokémon, from the hacks with following Pokémon among them (each species from the first MonArt.Source that has it).
    for (f in roms.filter { it.isNotBlank() }.map(::File).filter { it.isFile }) {
        val n = com.pokedaisy.app.companion.data.MonArt.keep(filesDir, f.readBytes())
        if (n > 0) println("player look: $n Pokémon from ${f.name}")
    }
}

/** [content] with PLAYER LOOK's [look] worn (the other game's hero: Red in Emerald, Brendan in FireRed). */
fun wearing(game: GameKind, content: () -> (@Composable () -> Unit)): () -> (@Composable () -> Unit) = {
    com.pokedaisy.app.companion.data.PlayerLook.worn.value =
        if (game == GameKind.EMERALD) com.pokedaisy.app.companion.data.LookChar.RED else com.pokedaisy.app.companion.data.LookChar.BRENDAN
    content()
}

/** The game's home town, which its own region map shows (Emerald has no Pallet Town rect). */
/** Where the AREA map shots stand ([areaMapSpot]): a map, a square on it, a floor chip to tap ("" = a one-floor map, no
 * floor shot). */
class AreaSpot(val group: Int, val num: Int, val x: Int, val y: Int, val otherFloor: String, val name: String = "MT.MOON")

/** The CRC32 of the -Prom ROM, read once (only call it when -Prom is set). */
private val romCrc: Long by lazy { java.util.zip.CRC32().apply { update(File(System.getProperty("rom")).readBytes()) }.value }

/** The AREA map shots' spot for [game], with -Prom; null otherwise. */
fun areaMapSpot(game: GameKind): AreaSpot? {
    if (System.getProperty("rom").isNullOrBlank()) return null
    // Monomyth 1.2 (CRC 0xc17b3cf0) is built on Emerald's engine, so it may load as either game: pick its spot by the ROM,
    // so retail Emerald keeps its own. Map 0.17, with three item balls close by.
    if ((game == GameKind.EMERALD || game == GameKind.MONOMYTH) && romCrc == 0xc17b3cf0L) return AreaSpot(0, 17, 15, 38, "")
    return when (game) {
        GameKind.FIRERED -> AreaSpot(1, 2, 34, 35, "3")
        GameKind.EMERALD -> AreaSpot(24, 8, 16, 13, "3")
        GameKind.UNBOUND -> AreaSpot(53, 2, 40, 30, "3F")
        GameKind.YELLOW, GameKind.RED, GameKind.BLUE -> AreaSpot(0, 0x3B, 17, 22, "B1F")   // Mt. Moon 1F
        else -> null
    }
}

/** A Game Boy town's AREA map shots' spot (-Prom): Viridian City, Violet City. */
fun outdoorAreaSpot(game: GameKind): AreaSpot? {
    if (System.getProperty("rom").isNullOrBlank()) return null
    return when (game) {
        GameKind.YELLOW, GameKind.RED, GameKind.BLUE -> AreaSpot(0, 0x01, 21, 28, "", "VIRIDIAN CITY")
        GameKind.CRYSTAL, GameKind.GOLD, GameKind.SILVER -> AreaSpot(10, 5, 20, 18, "", "VIOLET CITY")
        else -> null
    }
}

/** The snapshot for an AREA map shot: [spot]'s map, read from -Prom by its CRC's row (areas and pictures loaded first, as
 * a player who walked in would have them), the AREA map chosen. */
fun areaSnapshot(spot: AreaSpot, pickArea: Boolean = false): SnapshotView {
    val bytes = File(System.getProperty("rom")).readBytes()
    PokedexSource.reader = RomFile(bytes)
    PokedexSource.romChanged()
    val gen1 = activeGame == GameKind.YELLOW || activeGame == GameKind.RED || activeGame == GameKind.BLUE ||
        activeGame == GameKind.CRYSTAL || activeGame == GameKind.GOLD || activeGame == GameKind.SILVER
    if (gen1) com.pokedaisy.app.companion.data.Gen1Dex.rom = bytes
    com.pokedaisy.app.companion.data.AreaMaps.romChanged()
    com.pokedaisy.app.companion.data.activeAreaMapCrc = romCrc
    val id = com.pokedaisy.app.companion.data.AreaMap.MapId(spot.group, spot.num)
    val area = com.pokedaisy.app.companion.data.AreaMaps.area(id)
    area?.floors?.forEach { com.pokedaisy.app.companion.data.AreaMaps.image(it.id) }
    expShareByGame = false
    com.pokedaisy.app.companion.ui.AreaMapChoice.reset(); com.pokedaisy.app.companion.ui.AreaMapChoice.loadZoom(null)
    if (pickArea && area != null) com.pokedaisy.app.companion.ui.AreaMapChoice.showArea(area)
    if (gen1) return snapshot().copy(mapGroup = spot.group, mapNum = spot.num, x = spot.x, y = spot.y, location = snapshot().location.copy(mapSecName = spot.name))
    val sec = area?.mapsec ?: homeMapsec(activeGame)
    return snapshot().copy(
        mapGroup = spot.group, mapNum = spot.num, x = spot.x, y = spot.y, mapType = 4,
        location = lookupLocation(sec), regionMapSectionId = sec,
    )
}

/** FLY on the MAP: [towns] are its destinations; a flight does nothing. */
class PreviewFly(private val towns: List<Int>, private val all: List<Int> = towns) : com.pokedaisy.app.companion.FlyAction {
    override fun canFly() = true
    override fun towns(done: (List<Int>) -> Unit) = done(all)
    override fun targets(done: (com.pokedaisy.app.companion.data.FlyTargets) -> Unit) =
        done(com.pokedaisy.app.companion.data.FlyTargets(com.pokedaisy.app.companion.data.FlyResult.OK, towns, flyerSlot = 0))
    override fun fly(mapsec: Int, targets: com.pokedaisy.app.companion.data.FlyTargets, done: (com.pokedaisy.app.companion.data.FlyResult) -> Unit) {}
}

/** The game's towns, FLY's destinations in the map shots: Hoenn's 16, Kanto's 11. */
fun flyTowns(game: GameKind) = if (game == GameKind.EMERALD) (0x00..0x0F).toList() else (0x58..0x62).toList()

/** A party whose first knows FLY, for the MAP's FLY buttons; with -Prom, its map table read too (a card's AREA MAP). */
fun snapshotWithFlyer(): SnapshotView = snapshot().let { s ->
    System.getProperty("rom")?.takeIf { it.isNotBlank() }?.let { rom ->
        PokedexSource.reader = RomFile(File(rom).readBytes())
        PokedexSource.romChanged()
        com.pokedaisy.app.companion.data.AreaMaps.romChanged()
        com.pokedaisy.app.companion.data.activeAreaMapCrc = romCrc
    }
    s.copy(party = s.party.mapIndexed { i, m -> if (i == 0) m.copy(moves = m.moves.take(3) + MoveView("Fly", "Flying", 15, 90, id = 19)) else m })
}

fun homeMapsec(game: GameKind) = when (game) {
    GameKind.EMERALD, GameKind.EMERALD_ROGUE -> 0x00 // MAPSEC_LITTLEROOT_TOWN
    GameKind.LAZARUS -> 0x5A // Acrisia City
    else -> 0x58 // MAPSEC_PALLET_TOWN
}

/** A Pokémon in the game's regional Dex, for the DEX entry shots: Sinnoh's opens on TURTWIG. */
fun ndsFirstMon(game: GameKind) = when (game) {
    GameKind.PLATINUM -> "TURTWIG"
    GameKind.BLACK, GameKind.WHITE, GameKind.BLACK2, GameKind.WHITE2 -> "Snivy"
    else -> "BULBASAUR"
}

/** Pokemon Conquest's real snapshot: a `conquest*` fixture read the way the app reads it. [army]: that many of the story's
 * Warriors put in the player's army (no save on hand has a big one), so the long lists can be looked at. */
fun conquestSnapshot(fixture: String, army: Int = 0): SnapshotView {
    val main = File(File(ramFixtures, fixture), "mainram.bin").readBytes()
    val reader = object : com.pokedaisy.app.companion.data.MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray {
            val o = (addr - 0x02000000L).toInt()
            return if (o < 0 || o + size > main.size) ByteArray(size) else main.copyOfRange(o, o + size)
        }
    }
    com.pokedaisy.app.companion.data.Conquest.tables = null
    if (fixture.endsWith("_ja")) com.pokedaisy.app.companion.data.Conquest.code = com.pokedaisy.app.companion.data.Conquest.JP_CODE
    val t = com.pokedaisy.app.companion.data.readConquestTelemetry(reader).let { t ->
        val s = t.conquest!!
        if (army == 0) t else t.copy(conquest = s.copy(
            warriors = s.warriors.mapIndexed { i, w -> if (w.index == s.leader?.index || i >= army) w else w.copy(army = s.army, role = com.pokedaisy.app.companion.data.ConquestRole.MEMBER, acted = i % 5 == 0) },
            kingdoms = s.kingdoms.map { k -> if (k.id % 3 == 1) k.copy(army = s.army) else k },
        ))
    }
    return com.pokedaisy.app.companion.data.buildSnapshotView(t).copy(connected = true, game = activeGame)
}

/** Mystery Dungeon's real snapshot: a `pmd_red*` fixture read the way the app reads it. */
fun pmdSnapshot(fixture: String): SnapshotView {
    val dir = File(ramFixtures, fixture)
    val t = if (activeGame != GameKind.PMD_RED) {
        // Explorers of Sky / Time / Darkness: the DS's main RAM, like ndsSnapshot.
        val main = File(dir, "mainram.bin").readBytes()
        val reader = object : com.pokedaisy.app.companion.data.MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int): ByteArray {
                val o = (addr - 0x02000000L).toInt()
                return if (o < 0 || o + size > main.size) ByteArray(size) else main.copyOfRange(o, o + size)
            }
        }
        if (activeGame == GameKind.PMD_SKY) com.pokedaisy.app.companion.data.readPmdSkyTelemetry(reader)
        else com.pokedaisy.app.companion.data.readPmdTdTelemetry(reader)
    } else com.pokedaisy.app.companion.data.readPmdRedTelemetry(RamFixture(dir))
    return com.pokedaisy.app.companion.data.buildSnapshotView(t).copy(connected = true, game = activeGame)
}

/** The DS fixture's main RAM (-PndsFixture). */
private fun ndsReader(): com.pokedaisy.app.companion.data.MemoryReader {
    val main = ramFixtures.resolve("${System.getProperty("ndsFixture")}/mainram.bin").readBytes()
    return object : com.pokedaisy.app.companion.data.MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray {
            val o = (addr - 0x02000000L).toInt()
            return if (o < 0 || o + size > main.size) ByteArray(size) else main.copyOfRange(o, o + size)
        }
    }
}

/** The fixture's double battle target screen, read as the Poller reads it (null when it isn't up). */
fun ndsTargetScreen(): com.pokedaisy.app.companion.data.TargetScreen? {
    val cfg = com.pokedaisy.app.companion.data.gen4ConfigFor(activeGame) ?: return null
    val r = ndsReader()
    return if (com.pokedaisy.app.companion.data.originHeartGold) cfg.managedBattle?.let {
        com.pokedaisy.app.companion.data.readManagedTargetScreen(r, it, com.pokedaisy.app.companion.data.OriginHeartGold.data?.moveTargets.orEmpty())
    } else cfg.battle?.let { com.pokedaisy.app.companion.data.readGen4TargetScreen(r, it, com.pokedaisy.app.companion.data.NdsArt.names?.moveRanges ?: IntArray(0)) }
}

/** A DS game's real snapshot (-PndsFixture): the fixture's main RAM read the way the app reads it. */
fun ndsSnapshot(): SnapshotView {
    val reader = ndsReader()
    // connected / game: what the Poller adds once it has detected the cart
    val telemetry = com.pokedaisy.app.companion.data.gen5ConfigFor(activeGame)?.let { com.pokedaisy.app.companion.data.readGen5Telemetry(reader, it) }
        ?: com.pokedaisy.app.companion.data.readGen4Telemetry(reader, com.pokedaisy.app.companion.data.gen4ConfigFor(activeGame) ?: error("not a DS game: $activeGame"))
    return com.pokedaisy.app.companion.data.buildSnapshotView(telemetry).copy(connected = true, game = activeGame)
}

/** Battle Revolution's battle (-PpbrFixture): a cut `pbr_battle*` fixture (regions.txt) read by PbrReader, as the Wii
 * activity reads the running game. */
fun pbrSnapshot(name: String): SnapshotView {
    val dir = ramFixtures.resolve(name)
    val pieces = File(dir, "regions.txt").readLines().filter { it.isNotBlank() }.map { line ->
        val (addr, _, file) = line.trim().split(Regex("\\s+"))
        addr.removePrefix("0x").toLong(16) to File(dir, file).readBytes()
    }
    val reader = object : com.pokedaisy.app.companion.data.MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray {
            for ((base, data) in pieces) if (addr >= base && addr + size <= base + data.size) {
                val at = (addr - base).toInt()
                return data.copyOfRange(at, at + size)
            }
            return ByteArray(size)
        }
    }
    val t = com.pokedaisy.app.companion.data.PbrReader.read(reader)
    return com.pokedaisy.app.companion.data.buildSnapshotView(t).copy(connected = true, game = GameKind.PLATINUM)
}

/** [FakeBattleInput] with the game's cursor on [cursor]. */
class PbrPreviewInput(private val cursor: Int) : BattleInput {
    override val busy = false
    override val menuCursor get() = cursor
    override val canSwitch get() = true
    override fun selectAction(actionIndex: Int) {}
    override fun selectMove(moveIndex: Int) {}
    override fun back() {}
}

/** Battle Revolution's companion: what the Wii activity shows (no SETTINGS), on [tab]. */
fun pbrCompanion(tab: String, fixture: String, cursor: Int = 0): () -> (@Composable () -> Unit) = {
    val sv = pbrSnapshot(fixture)
    val back = com.pokedaisy.app.companion.ui.CompanionBack().also { previewBack = it }
    val content: @Composable () -> Unit = {
        CompanionScreen(sv, battleInput = PbrPreviewInput(cursor), initialTab = tab, back = back)
    }
    content
}

fun main(args: Array<String>) {
    // The app sets this at start (PokeDaisyApp): the screens find the art under it.
    installPreviewHosts()
    // The docs' shots (gradle docsShots) never show a game's art: no ROM art, only the invented map.
    if (docsMode) installDocsArt() else romArt()
    // A DS game's art from its cart (-PndsRom): icons, item icons, the Pokégear map's pieces.
    System.getProperty("ndsRom").orEmpty().takeIf { it.isNotBlank() }?.let { path ->
        val dir = RomArt.dir(android.content.Context().filesDir.toOkioPath())
        com.pokedaisy.app.companion.data.PokegearMap.dir = dir
        com.pokedaisy.app.companion.data.NdsArt.dir = dir
        if (com.pokedaisy.app.companion.data.NdsArt.extractTo(File(path).toOkioPath(), dir)) println("nds art: from ${File(path).name}")
        // Its own words (the Poller's NdsArt.prefetch), and Origin HeartGold's tables (it runs as HEARTGOLD).
        com.pokedaisy.app.companion.data.NdsArt.names = com.pokedaisy.app.companion.data.NdsArt.readNames(File(path).toOkioPath())
        if (com.pokedaisy.app.companion.data.OriginHeartGold.matches(File(path).toOkioPath())) {
            com.pokedaisy.app.companion.data.originHeartGold = true
            com.pokedaisy.app.companion.data.OriginHeartGold.data = com.pokedaisy.app.companion.data.NdsArt.readOrigin(File(path).toOkioPath())
        }
        // Boundless Black 2 (it runs as BLACK2): its tables, Town Map places and DEX mapping from the cart.
        if (com.pokedaisy.app.companion.data.BoundlessBlack2.matches(File(path).toOkioPath())) {
            com.pokedaisy.app.companion.data.boundlessBlack2 = true
            com.pokedaisy.app.companion.data.BoundlessBlack2.data = com.pokedaisy.app.companion.data.NdsArt.readBoundless(File(path).toOkioPath())
        }
    }
    // Mystery Dungeon's portraits from -Prom (PmdArt: only a Red Rescue Team cart has them).
    System.getProperty("rom").orEmpty().takeIf { it.isNotBlank() }?.let { path ->
        val dir = RomArt.dir(android.content.Context().filesDir.toOkioPath())
        val n = if (path.endsWith(".nds", ignoreCase = true)) com.pokedaisy.app.companion.data.PmdArt.extractSkyTo(File(path).toOkioPath(), dir).size
            else com.pokedaisy.app.companion.data.PmdArt.extractTo(File(path).readBytes(), dir).size
        if (n > 0) println("pmd art: $n portraits from ${File(path).name}")
        // ...and its item descriptions (the cart's own words, cached beside them).
        val pmdGame = System.getProperty("game").orEmpty()
        if (pmdGame.startsWith("PMD_")) com.pokedaisy.app.companion.data.PmdArt.loadItemText(
            dir, File(path).toOkioPath(), redRom = if (pmdGame == "PMD_RED") File(path).readBytes() else null,
        )
    }
    // Pokemon Conquest's pictures and words from -Prom.
    System.getProperty("rom").orEmpty().takeIf { it.endsWith(".nds", ignoreCase = true) && System.getProperty("game") == "CONQUEST" }?.let { path ->
        val dir = RomArt.dir(android.content.Context().filesDir.toOkioPath())
        com.pokedaisy.app.companion.data.ConquestArt.extractTo(File(path).toOkioPath(), dir)
        com.pokedaisy.app.companion.data.ConquestArt.loadText(File(path).toOkioPath(), dir)
    }
    // A FireRed-engine hack's own region map (Unbound, Odyssey, ...) from -Prom.
    System.getProperty("rom").orEmpty().takeIf { it.isNotBlank() }?.let { path ->
        val f = File(path)
        RomRegionMap.current = RomRegionMap.loadNow(android.content.Context().filesDir.toOkioPath(), "preview-%08x".format(f.name.hashCode()), f.toOkioPath())
    }
    val out = File(args.getOrElse(0) { "build/shots" }).apply { mkdirs() }
    val only = args.getOrElse(1) { "" }.split(",").filter { it.isNotBlank() }
    val game = GameKind.valueOf(System.getProperty("game") ?: "FIRERED")
    activeGame = game
    // Gold / Silver: the English carts' reader, as the Poller sets it (their GUIDE goes by it).
    if (game == GameKind.GOLD) com.pokedaisy.app.companion.data.activeGen2 = com.pokedaisy.app.companion.data.GEN2_GOLD
    if (game == GameKind.SILVER) com.pokedaisy.app.companion.data.activeGen2 = com.pokedaisy.app.companion.data.GEN2_SILVER
    // -PgameLook=GAME / THEME: a game up with LOOK > IN GAME on GAME COLORS / MY THEME (the 3DS games' skins and party).
    System.getProperty("gameLook").orEmpty().takeIf { it.isNotBlank() }?.let {
        com.pokedaisy.app.companion.ui.OptionColors.inGame = true
        com.pokedaisy.app.companion.ui.CompanionSkins.enabled = it == "GAME"
    }
    // A 3DS game's HOME MAP card: a Town Map spot as the 3DS session gives one (no cart art here: its blue and the dot).
    if (game.isN3ds) com.pokedaisy.app.companion.ui.XyMapNow.spot = com.pokedaisy.app.companion.ui.XyMapSpot("missing.png", null, 320, 210, 212f, 145f, 15f, 8f)
    // -PgameText=EMERALD_LEGACY: Emerald Legacy runs as EMERALD under its own text key (its names, config, fixture).
    System.getProperty("gameText").orEmpty().takeIf { it.isNotBlank() }?.let { com.pokedaisy.app.companion.data.romGameCode = it }
    // -Plang=FR: the app's text in another language (saved like the LANGUAGE setting, which the activities re-apply).
    System.getProperty("lang").orEmpty().takeIf { it.isNotBlank() }?.let { code ->
        runCatching { com.pokedaisy.app.Prefs(android.content.Context()).appLanguage = code }
        com.pokedaisy.app.companion.i18n.L10n.apply(code, null)
    }
    // The shots scroll to SETTINGS rows off screen, which a lazy list hasn't composed (SettingsLook.lazyHome).
    com.pokedaisy.app.companion.ui.SettingsLook.lazyHome = false
    // DARK MODE is AUTO by default: a light device, whatever this computer is on.
    com.pokedaisy.app.companion.ui.theme.DarkMode.systemOverride = false
    // -Pdark=true: DARK MODE on for every shot.
    com.pokedaisy.app.companion.ui.PadHints.shown = System.getProperty("pad") == "true"
    if (System.getProperty("dark") == "true") com.pokedaisy.app.companion.ui.theme.DarkMode.override = true
    // -Pview=MODERN: VIEW MODERN for every shot, its font with it (unless -Pfont names another).
    System.getProperty("view").orEmpty().takeIf { it.isNotBlank() }?.let {
        val view = com.pokedaisy.app.companion.ui.theme.AppView.valueOf(it)
        com.pokedaisy.app.companion.ui.theme.AppViews.override = view
        if (view == com.pokedaisy.app.companion.ui.theme.AppView.MODERN) {
            com.pokedaisy.app.companion.ui.theme.AppFonts.override = com.pokedaisy.app.companion.ui.theme.AppFont.MODERN
        }
    }
    // -PfontSize=LARGE: that FONT SIZE for every shot.
    System.getProperty("fontSize").orEmpty().takeIf { it.isNotBlank() }?.let {
        com.pokedaisy.app.companion.ui.theme.AppFonts.sizeOverride = com.pokedaisy.app.companion.ui.theme.AppFontSize.valueOf(it)
    }
    // -Pfont=SMOOTH: that FONT for every shot.
    System.getProperty("font").orEmpty().takeIf { it.isNotBlank() }?.let {
        com.pokedaisy.app.companion.ui.theme.AppFonts.override = com.pokedaisy.app.companion.ui.theme.AppFont.valueOf(it)
    }
    // The menus' look for every shot: SUMMARY MINT, or -Pstyle=CLASSIC for the old OPTION look. Set either way, so a game's own
    // colours (Unbound's purple) show as they do with the game up.
    com.pokedaisy.app.companion.ui.theme.UiStyles.override = com.pokedaisy.app.companion.ui.theme.UiStyle.valueOf(
        System.getProperty("style").orEmpty().ifBlank { "SUMMARY_MINT" },
    )
    // -Ptheme=CHERRY: that THEME on for every shot (the top screen's put it on again in activity {}).
    wearPreviewTheme(previewTheme)
    val g = game.name.lowercase()
    // The battle menu's POKéMON button: PkMn on the Game Boy games (drawn twice there, bold: the first copy is tapped).
    val pokemonButton = if (game.isGameBoyGame) "PkMn" else "POKéMON"
    val live = liveGuide()
    // AYN Thor: bottom screen 1240x1080 (landscape), top screen 1920x1080.
    // -PcompanionW / -PcompanionH: a single-screen device's side panel instead, at its density.
    val panelW = System.getProperty("companionW").orEmpty().toIntOrNull()
    val bh = System.getProperty("companionH").orEmpty().toIntOrNull() ?: 1080
    val bw = panelW ?: 1240
    // -PcompanionDensity: a second screen of its own size at the device's density (the RG DS: -PcompanionW=640
    // -PcompanionH=480 -PcompanionDensity=1.5), not a side panel's.
    val bd = System.getProperty("companionDensity").orEmpty().toFloatOrNull()
        ?: if (panelW != null) com.pokedaisy.app.companion.ui.sidePanelDensity(bw, bh) else 2.625f
    val tw = 1920; val th = 1080; val td = 2.5f
    val real = if (System.getProperty("ndsFixture").orEmpty().isNotBlank()) listOf(
        Shot("$g-real-party", bw, bh, bd, companion("PARTY", snap = ::ndsSnapshot)),
        Shot("$g-real-items", bw, bh, bd, companion("ITEMS", snap = ::ndsSnapshot)),
        // Another pocket: its colours on the backdrop and the band.
        Shot("$g-real-items-medicine", bw, bh, bd, companion("ITEMS", snap = ::ndsSnapshot)) {
            onNodeWithContentDescription("Medicine").performClick()
        },
        // The machines: a move's name over its number, HMs in their tag.
        Shot("$g-real-items-tms", bw, bh, bd, companion("ITEMS", snap = ::ndsSnapshot)) {
            onNodeWithContentDescription("TMs & HMs").performClick()
        },
        // An item open and starred: the red card, its star and the FAVORITES button at the end of the pockets.
        Shot("$g-real-items-favorite", bw, bh, bd, companion("ITEMS", snap = ::ndsSnapshot)) {
            onNodeWithText("Quick Claw").performClick()
            repeat(10) { mainClock.advanceTimeByFrame() }
            onNodeWithContentDescription("FAVORITE").performClick()
        },
        Shot("$g-real-map", bw, bh, bd, companion("MAP", snap = ::ndsSnapshot)),
        // Black's Town Map: PLACES, a place picked from it, and a tap by a town's point (the cursor snaps to it).
        *(if (game.isGen5) arrayOf(
            Shot("$g-real-map-places", bw, bh, bd, companion("MAP", snap = ::ndsSnapshot)) { onNodeWithText("PLACES").performClick() },
            Shot("$g-real-map-pick", bw, bh, bd, companion("MAP", snap = ::ndsSnapshot)) {
                onNodeWithText("PLACES").performClick()
                onNodeWithText("Castelia City", ignoreCase = true).performClick()
            },
            Shot("$g-real-map-tap", bw, bh, bd, companion("MAP", snap = ::ndsSnapshot)) {
                onRoot().performTouchInput { click(Offset(37 + 1166 * (136f / 256), 37 + 886 * (46f / 168))) }
            },
        ) else emptyArray()),
        Shot("$g-real-dex", bw, bh, bd, companion("DEX", snap = ::ndsSnapshot)),
        Shot("$g-real-dex-entry", bw, bh, bd, companion("DEX", snap = ::ndsSnapshot)) {
            onAllNodesWithText(ndsFirstMon(game), substring = true, ignoreCase = true).onFirst().performClick()
        },
        Shot("$g-real-dex-johto", bw, bh, bd, companion("DEX", snap = ::ndsSnapshot)) {
            onAllNodesWithText("NATIONAL DEX", ignoreCase = true).onFirst().performClick()
        },
        Shot("$g-real-dex-evolve", bw, bh, bd, companion("DEX", snap = ::ndsSnapshot)) {
            onAllNodesWithText(ndsFirstMon(game), substring = true, ignoreCase = true).onFirst().performClick()
            onAllNodesWithText("EVOLVE", ignoreCase = true).onFirst().performClick()
        },
        Shot("$g-real-dex-moves", bw, bh, bd, companion("DEX", snap = ::ndsSnapshot)) {
            onAllNodesWithText(ndsFirstMon(game), substring = true, ignoreCase = true).onFirst().performClick()
            onAllNodesWithText("MOVES", ignoreCase = true).onFirst().performClick()
        },
        Shot("$g-real-map-zoom", bw, bh, bd, companion("MAP", snap = ::ndsSnapshot)) {
            onNodeWithContentDescription("ZOOM").performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-real-guide", bw, bh, bd, companion("GUIDE", snap = ::ndsSnapshot)),
        // With a battle fixture (-PndsFixture=black_battle, platinum_battle): the companion opens on the battle, as in game.
        Shot("$g-real-battle", bw, bh, bd, companion("PARTY", snap = ::ndsSnapshot)),
        Shot("$g-real-battle-info", bw, bh, bd, companion("PARTY", snap = ::ndsSnapshot)) { onNodeWithText("INFO").performClick() },
        // A double battle's fixture (the commands, or the target screen after a move) with the battle buttons on.
        Shot("$g-real-battle-double", bw, bh, bd, companion("PARTY", doubles = true, target = ::ndsTargetScreen, snap = ::ndsSnapshot)),
        // BATTLE FOCUS on the same battle (-PndsFixture=heartgold_double: a double follows the turn), then turned to the foe.
        Shot("$g-real-battle-focus", bw, bh, bd, companion("PARTY", battleFocus = true, snap = ::ndsSnapshot)),
        Shot("$g-real-battle-focus-foe", bw, bh, bd, companion("PARTY", battleFocus = true, snap = ::ndsSnapshot)) {
            onNodeWithContentDescription("Show the foe").performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-real-battle-suggestions", bw, bh, bd, companion("PARTY", snap = ::ndsSnapshot)) {
            onNodeWithText("SUGGESTIONS").performClick()
        },
        // HERE on a route: the fixture's save moved to its first route's grass (Platinum's ROUTE 201, HG / SS's ROUTE 29,
        // Black's Route 1).
        Shot("$g-real-guide-route", bw, bh, bd, companion("GUIDE", snap = {
            ndsSnapshot().let { s ->
                val header = when (game) {
                    GameKind.PLATINUM -> 342
                    GameKind.BLACK, GameKind.WHITE -> 317
                    GameKind.BLACK2, GameKind.WHITE2 -> 437   // Route 19, by Aspertia City
                    else -> 33
                }
                val name = when (game) {
                    GameKind.PLATINUM -> com.pokedaisy.app.companion.data.mapPlacesPlatinum
                    GameKind.BLACK, GameKind.WHITE -> com.pokedaisy.app.companion.data.mapPlacesBlack
                    GameKind.BLACK2, GameKind.WHITE2 -> com.pokedaisy.app.companion.data.mapPlacesBlack2
                    else -> com.pokedaisy.app.companion.data.mapPlacesHeartGold
                }[header].orEmpty()
                s.copy(mapNum = header, location = s.location.copy(mapSecName = name))
            }
        })),
        Shot("$g-real-guide-boss", bw, bh, bd, companion("GUIDE", snap = ::ndsSnapshot)) {
            onAllNodesWithText("NEXT BOSS", ignoreCase = true).onFirst().performClick()
        },
        Shot("$g-real-guide-whereis", bw, bh, bd, companion("GUIDE", snap = ::ndsSnapshot)) {
            onAllNodesWithText("WHERE IS", ignoreCase = true).onFirst().performClick()
        },
        Shot("$g-real-guide-stuck", bw, bh, bd, companion("GUIDE", snap = ::ndsSnapshot)) {
            onAllNodesWithText("STUCK?", ignoreCase = true).onFirst().performClick()
        },
    ) else emptyList()
    // Mystery Dungeon (-Pgame=PMD_RED, -Prom=<the US Red cart> for the portraits): its TEAM / DUNGEON / toolbox over the
    // two real fixtures (the team base, and Tiny Woods B2F), in its own look.
    val pmdShots = if (game.isPmd) {
        com.pokedaisy.app.companion.ui.OptionColors.inGame = true
        // Red's fixtures, or Sky's (-Pgame=PMD_SKY; -Prom=<the US Sky cart> for its portraits).
        // Time's (-Pgame=PMD_TIME) and Darkness' (-Pgame=PMD_DARKNESS: its town only, no floor fixture of its own).
        val (town, floor, p) = when (game) {
            GameKind.PMD_SKY -> Triple("pmd_sky", "pmd_sky_dungeon", "pmd-sky")
            GameKind.PMD_TIME -> Triple("pmd_time", "pmd_time_dungeon", "pmd-time")
            GameKind.PMD_DARKNESS -> Triple("pmd_darkness", "pmd_darkness", "pmd-darkness")
            else -> Triple("pmd_red", "pmd_red_dungeon", "pmd")
        }
        listOfNotNull(
            Shot("$p-team-town", bw, bh, bd, companion("PARTY", snap = { pmdSnapshot(town) })),
            Shot("$p-team-dungeon", bw, bh, bd, companion("PARTY", snap = { pmdSnapshot(floor) })),
            Shot("$p-dungeon", bw, bh, bd, companion("DUNGEON", snap = { pmdSnapshot(floor) })),
            Shot("$p-dungeon-town", bw, bh, bd, companion("DUNGEON", snap = { pmdSnapshot(town) })),
            Shot("$p-jobs", bw, bh, bd, companion("JOBS", snap = { pmdSnapshot(town) })),
            Shot("$p-items", bw, bh, bd, companion("ITEMS", snap = { pmdSnapshot(town) })),
            if (game == GameKind.PMD_RED) Shot("$p-items-desc", bw, bh, bd, companion("ITEMS", snap = { pmdSnapshot(town) })) {
                onNodeWithText("Oran Berry", substring = true).performClick()
            } else null,
            Shot("$p-settings", bw, bh, bd, companion("SETTINGS", snap = { pmdSnapshot(town) })),
            Shot("$p-states", bw, bh, bd, companion("STATES", snap = { pmdSnapshot(town) })),
        )
    } else emptyList()
    // Pokemon Conquest (-Pgame=CONQUEST, -Prom=<a Conquest cart> for its pictures): its tabs over the real fixtures.
    val conquestShots = if (game == GameKind.CONQUEST) {
        com.pokedaisy.app.companion.ui.OptionColors.inGame = true
        val p = if (System.getProperty("rom").orEmpty().contains("Nobunaga")) "cq-ja" else "cq"
        val first = if (p == "cq-ja") "conquest_ja" else "conquest"
        fun shot(name: String, tab: String, fixture: String = first, army: Int = 0, act: SkikoComposeUiTest.() -> Unit = {}) =
            Shot("$p-$name", bw, bh, bd, companion(tab, snap = { conquestSnapshot(fixture, army) }), act)
        listOf(
            shot("army", "PARTY"), shot("map", "MAP"), shot("links", "LINKS"), shot("goals", "GUIDE"), shot("items", "ITEMS"),
            shot("battle", "BATTLE", if (p == "cq-ja") "conquest_ja" else "conquest_battle"),
            shot("late-army", "PARTY", "conquest_hideyoshi", 46), shot("late-map", "MAP", "conquest_hideyoshi", 46),
            shot("late-links", "LINKS", "conquest_hideyoshi", 46), shot("late-goals", "GUIDE", "conquest_hideyoshi", 46),
            shot("late-items", "ITEMS", "conquest_hideyoshi"),
            shot("warrior", "PARTY") { onAllNodesWithText("Oichi", ignoreCase = true).onFirst().performClick() },
            shot("late-warrior", "PARTY", "conquest_hideyoshi") { onAllNodesWithText("Hanbei", ignoreCase = true).onFirst().performClick() },
            shot("links-mon", "LINKS", "conquest_hideyoshi", 46) { onAllNodesWithText("BY POKéMON", ignoreCase = true).onFirst().performClick() },
            shot("links-who", "LINKS", "conquest_hideyoshi", 46) { onAllNodesWithText("BY WARRIOR", ignoreCase = true).onFirst().performClick() },
            shot("settings", "SETTINGS"), shot("states", "STATES"), shot("more", "MORE"),
        ).filter { p == "cq" || listOf("late-", "links-", "warrior").none { w -> it.name.startsWith("$p-$w") } }   // the other saves are the US cart's
    } else emptyList()
    // Battle Revolution (-PpbrFixture=true, -Pgame=PLATINUM): runs as Platinum with its own look.
    val pbr = if (System.getProperty("pbrFixture").orEmpty().isNotBlank()) {
        com.pokedaisy.app.companion.data.battleRevolution = true
        // A game is up (WiiGameActivity's onResume): its skin applies.
        com.pokedaisy.app.companion.ui.OptionColors.inGame = true
        // -PpbrFiles: the faces from the disc's archives, as the activity rebuilds them.
        System.getProperty("pbrFiles").orEmpty().takeIf { it.isNotBlank() }?.let { path ->
            val dir = RomArt.dir(android.content.Context().filesDir.toOkioPath())
            val ok = com.pokedaisy.app.companion.data.PbrArt.extract(
                File(path, com.pokedaisy.app.companion.data.PbrArt.FACE_ARCHIVE).readBytes(),
                File(path, com.pokedaisy.app.companion.data.PbrArt.TABLE_ARCHIVE).readBytes(), dir,
            )
            println("pbr faces: $ok")
        }
        listOf(
            Shot("pbr-battle", bw, bh, bd, pbrCompanion("BATTLE", "pbr_battle_asleep")),
            Shot("pbr-battle-moves", bw, bh, bd, pbrCompanion("BATTLE", "pbr_battle", cursor = 1)),
            Shot("pbr-battle-fight", bw, bh, bd, pbrCompanion("BATTLE", "pbr_battle_asleep")) { onNodeWithContentDescription("FIGHT").performClick() },
            Shot("pbr-battle-info", bw, bh, bd, pbrCompanion("BATTLE", "pbr_battle_asleep")) { onNodeWithContentDescription("INFO").performClick() },
            Shot("pbr-battle-suggestions", bw, bh, bd, pbrCompanion("BATTLE", "pbr_battle_asleep")) { onNodeWithContentDescription("SUGGESTIONS").performClick() },
            Shot("pbr-battle-switch", bw, bh, bd, pbrCompanion("BATTLE", "pbr_battle_switch", cursor = 2)),
            // POKéMON: the companion's cards, BEST / OUT tagged; and over the game's own party screen (selection 9).
            Shot("pbr-battle-pick", bw, bh, bd, pbrCompanion("BATTLE", "pbr_battle_switch")) { onNodeWithContentDescription("POKéMON").performClick() },
            Shot("pbr-battle-party-open", bw, bh, bd, {
                val sv = pbrSnapshot("pbr_battle_switch").let { it.copy(battleInputState = com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN) }
                val back = com.pokedaisy.app.companion.ui.CompanionBack().also { previewBack = it }
                val content: @Composable () -> Unit = { CompanionScreen(sv, battleInput = PbrPreviewInput(-1), initialTab = "BATTLE", back = back) }
                content
            }),
            Shot("pbr-party", bw, bh, bd, pbrCompanion("PARTY", "pbr_battle_switch")) { onNodeWithText("PARTY").performClick() },
            Shot("pbr-party-summary", bw, bh, bd, pbrCompanion("PARTY", "pbr_battle_switch")) {
                onNodeWithText("PARTY").performClick()
                onNodeWithContentDescription("PIDGEOT").performClick()
            },
        )
    } else emptyList()
    val all = pmdShots + conquestShots + pbr + real + listOf(
        // HOME (docs/plans/companion-home.md): the cards and shortcuts at this size; -PcompanionW/H/Density for the others.
        Shot("$g-home", bw, bh, bd, companion("HOME")),
        // The bag's key items as shortcuts: the game's item pictures, the menu's own drawings on a Game Boy game.
        Shot("$g-home-key-items", bw, bh, bd, companion("HOME", shortcuts = listOf("BIKE", "ROD", "REPEL", "PC", "FF", "WILD").map {
            com.pokedaisy.app.companion.HomeTab.idOf(com.pokedaisy.app.companion.QuickAction.valueOf(it))
        })),
        // HOME over the real save (the <game>_vanilla fixture; -Prom for its map and art).
        Shot("$g-home-real", bw, bh, bd, companion("HOME", snap = ::realSnapshot)),
        // HOME's CLOCK: its tile, its first list, the weekdays and the hours (-Pgame=CRYSTAL).
        Shot("$g-home-clock", bw, bh, bd, companion("HOME", shortcuts = listOf("QUICK.CLOCK", "QUICK.PC", "QUICK.WILD", "QUICK.FF", "BOXES", "GUIDE"))),
        Shot("$g-home-clock-list", bw, bh, bd, companion("HOME", shortcuts = listOf("QUICK.CLOCK", "QUICK.PC", "QUICK.WILD", "QUICK.FF"))) {
            onNodeWithTag("home-QUICK.CLOCK").performClick()
        },
        Shot("$g-home-clock-day", bw, bh, bd, companion("HOME", shortcuts = listOf("QUICK.CLOCK", "QUICK.PC", "QUICK.WILD", "QUICK.FF"))) {
            onNodeWithTag("home-QUICK.CLOCK").performClick()
            onAllNodesWithText("WEEKDAY", ignoreCase = true).onFirst().performClick()
        },
        Shot("$g-home-clock-hour", bw, bh, bd, companion("HOME", shortcuts = listOf("QUICK.CLOCK", "QUICK.PC", "QUICK.WILD", "QUICK.FF"))) {
            onNodeWithTag("home-QUICK.CLOCK").performClick()
            onAllNodesWithText("TIME OF DAY", ignoreCase = true).onFirst().performClick()
        },
        // SETTINGS > HOME TAB, and a card's pick-list.
        Shot("$g-home-settings", bw, bh, bd, companion("SETTINGS", settingsRow = "HOME TAB")) {
            onAllNodesWithText("HOME TAB", ignoreCase = true).onFirst().performClick()
        },
        Shot("$g-home-settings-card", bw, bh, bd, companion("HOME")) {
            onNodeWithTag("home-edit").performClick()
            waitForIdle()
            onAllNodesWithText("TRAINER", ignoreCase = true).onFirst().performClick()
        },
        // A shortcut's pick-list: the QUICK MENU's actions, then the tabs.
        Shot("$g-home-settings-shortcut", bw, bh, bd, companion("HOME")) {
            onNodeWithTag("home-edit").performClick()
            waitForIdle()
            onAllNodesWithText("SHORTCUT 2", ignoreCase = true).onFirst().performClick()
        },
        // Statuses, a held item, a fainted one, an Egg and empty places; FF tapped on, WILD ENCOUNTERS off.
        Shot("$g-home-states", bw, bh, bd, companion("HOME", snap = ::homeStates)) {
            onNodeWithTag("home-QUICK.FF").performClick()
            onNodeWithTag("home-QUICK.WILD").performClick()
        },
        // EDIT opens SETTINGS > HOME TAB; BACK from it is HOME.
        Shot("$g-home-edit", bw, bh, bd, companion("HOME")) { onNodeWithTag("home-edit").performClick() },
        // RESET TO DEFAULTS asks first.
        Shot("$g-home-edit-reset", bw, bh, bd, companion("HOME")) {
            onNodeWithTag("home-edit").performClick()
            onNodeWithText("RESET TO DEFAULTS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-home-edit-back", bw, bh, bd, companion("HOME")) {
            onNodeWithTag("home-edit").performClick()
            waitForIdle()
            runOnIdle { previewBack.back() }
        },
        Shot("$g-party", bw, bh, bd, companion("PARTY")),
        // MY LOOK's picture behind the companion (COMPANION BACKGROUND), in place of the game's backdrop.
        Shot("$g-party-my-look", bw, bh, bd, run {
            val c = companion("PARTY")
            ({ com.pokedaisy.app.companion.ui.theme.CustomLook.previewCompanion = demoLookPicture(); c() })
        }),
        // TAB BAR > SHOW AS ICONS: the tabs as their icons (RETRO's pixel tiles; -Pview=MODERN for the glyphs).
        Shot("$g-party-tab-icons", bw, bh, bd, companion("PARTY", tabIcons = true)),
        // SHOW AS PLAIN ICONS: the same drawings in the tab's one colour.
        Shot("$g-party-tab-icons-plain", bw, bh, bd, companion("PARTY", tabIcons = true, plainIcons = true)),
        // ICONS + NAMES: the picture and the word side by side; along the bottom, compact and in a rail.
        Shot("$g-party-tab-icons-named", bw, bh, bd, companion("PARTY", tabIcons = true, namedIcons = true)),
        Shot("$g-party-tab-icons-plain-named", bw, bh, bd, companion("PARTY", tabIcons = true, plainIcons = true, namedIcons = true)),
        Shot("$g-party-tab-icons-named-compact", bw, bh, bd, companion("PARTY", tabIcons = true, namedIcons = true, tabCompact = true)),
        Shot("$g-party-tab-icons-named-left", bw, bh, bd, companion("PARTY", tabIcons = true, namedIcons = true, tabPlace = com.pokedaisy.app.companion.ui.theme.TabBarPlace.LEFT)),
        // TAB BAR > POSITION / SIZE: a rail down the left with icons, the top bar compact, a rail on the right with names.
        Shot("$g-party-tabs-left", bw, bh, bd, companion("PARTY", tabIcons = true, tabPlace = com.pokedaisy.app.companion.ui.theme.TabBarPlace.LEFT)),
        Shot("$g-party-tabs-top-compact", bw, bh, bd, companion("PARTY", tabPlace = com.pokedaisy.app.companion.ui.theme.TabBarPlace.TOP, tabCompact = true)),
        Shot("$g-party-tabs-right", bw, bh, bd, companion("PARTY", tabPlace = com.pokedaisy.app.companion.ui.theme.TabBarPlace.RIGHT)),
        // BOXES: the PC's box screen (FireRed's art from -Prom / the decomp build), a summary, the box list, the next box.
        Shot("$g-boxes", bw, bh, bd, companion("BOXES", snap = ::boxesSnapshot)),
        Shot("$g-boxes-detail", bw, bh, bd, companion("BOXES", snap = ::boxesSnapshot, items = true)) {
            onAllNodesWithContentDescription(speciesName(4), ignoreCase = true).onFirst().performClick()
        },
        // MOVE (Gold / Silver / Crystal): the summary's button, its box pick, and the message after the move.
        Shot("$g-boxes-detail-move", bw, bh, bd, run {
            val c = companion("BOXES", snap = ::boxesSnapshot, items = true)
            ({ previewBoxMove = true; c() })
        }) {
            onAllNodesWithContentDescription(speciesName(4), ignoreCase = true).onFirst().performClick()
        },
        Shot("$g-boxes-move-pick", bw, bh, bd, run {
            val c = companion("BOXES", snap = ::boxesSnapshot, items = true)
            ({ previewBoxMove = true; c() })
        }) {
            onAllNodesWithContentDescription(speciesName(4), ignoreCase = true).onFirst().performClick()
            waitForIdle()
            onAllNodesWithText("MOVE", ignoreCase = true).onFirst().performClick()
        },
        Shot("$g-boxes-moved", bw, bh, bd, run {
            val c = companion("BOXES", snap = ::boxesSnapshot, items = true)
            ({ previewBoxMove = true; c() })
        }) {
            onAllNodesWithContentDescription(speciesName(4), ignoreCase = true).onFirst().performClick()
            waitForIdle()
            onAllNodesWithText("MOVE", ignoreCase = true).onFirst().performClick()
            waitForIdle()
            onAllNodesWithText("BOX2", substring = true).onFirst().performClick()
        },
        // WITHDRAW with a full party: the summary's button opens SWAP's party pick; a pick plays the swap, then says so.
        Shot("$g-boxes-swap", bw, bh, bd, companion("BOXES", snap = ::fullPartyBoxesSnapshot, items = true)) {
            onAllNodesWithContentDescription(speciesName(4), ignoreCase = true).onFirst().performClick()
            waitForIdle()
            onAllNodesWithText("WITHDRAW", ignoreCase = true).onFirst().performClick()
        },
        Shot("$g-boxes-swapped", bw, bh, bd, companion("BOXES", snap = ::fullPartyBoxesSnapshot, items = true)) {
            onAllNodesWithContentDescription(speciesName(4), ignoreCase = true).onFirst().performClick()
            waitForIdle()
            onAllNodesWithText("WITHDRAW", ignoreCase = true).onFirst().performClick()
            waitForIdle()
            // The first party slot (top left), by where it is: the slots have no text node to find.
            onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.27f, height * 0.15f)) }
        },
        // WITHDRAW with room in the party: straight in, the box's Pokémon flying over, then the message.
        Shot("$g-boxes-withdrawn", bw, bh, bd, companion("BOXES", snap = ::boxesSnapshot, items = true)) {
            onAllNodesWithContentDescription(speciesName(4), ignoreCase = true).onFirst().performClick()
            waitForIdle()
            onAllNodesWithText("WITHDRAW", ignoreCase = true).onFirst().performClick()
        },
        // DEPOSIT: the party summary's button, its box pick, and the move into BOX2 with its message.
        Shot("$g-party-detail-deposit", bw, bh, bd, companion("PARTY", mon = 1, items = true, snap = ::boxesSnapshot)),
        Shot("$g-party-storage-narrow", 600, 800, 1.5f, companion("PARTY", mon = 1, items = true, partyStorage = true,
            snap = { boxesSnapshot().let { s -> s.copy(
                pokedex = com.pokedaisy.app.companion.data.PokedexState(com.pokedaisy.app.companion.data.POKEDEX_EMERALD, emptySet(), emptySet(), true),
                party = s.party.mapIndexed { i, m -> m.copy(personality = 0x1000L + i,
                    stats = com.pokedaisy.app.companion.data.MonStats(List(6) { 1 }, List(6) { 0 }, 0, List(6) { 20 })) }) } })) {
            for (label in listOf("STATS", "LEARN", "SWITCH", "CENTER", "DEPOSIT")) {
                onAllNodesWithText(label, ignoreCase = true).onFirst().assertIsDisplayed()
            }
        },
        // STATS: NATURE / ABILITY, the ability's own text under them (read from the ROM: -Prom).
        Shot("$g-party-detail-stats", bw, bh + 500, bd, companion("PARTY", mon = 1, snap = { snapshot().let { s -> s.copy(
            pokedex = com.pokedaisy.app.companion.data.PokedexState(
                if (activeGame == GameKind.EMERALD) com.pokedaisy.app.companion.data.POKEDEX_EMERALD else com.pokedaisy.app.companion.data.POKEDEX_FIRERED_REV1,
                emptySet(), emptySet(), true),
            party = s.party.map { m -> m.copy(stats = com.pokedaisy.app.companion.data.MonStats(List(6) { 20 }, List(6) { 0 }, 3, List(6) { 30 }, abilityNum = 0)) }) } })) {
            onAllNodesWithText("STATS", ignoreCase = true).onFirst().performClick()
        },
        Shot("$g-party-deposit-pick", bw, bh, bd, companion("PARTY", mon = 1, items = true, snap = ::boxesSnapshot)) {
            onAllNodesWithText("DEPOSIT", ignoreCase = true).onFirst().performClick()
        },
        Shot("$g-party-deposited", bw, bh, bd, companion("PARTY", mon = 1, items = true, snap = ::boxesSnapshot)) {
            onAllNodesWithText("DEPOSIT", ignoreCase = true).onFirst().performClick()
            waitForIdle()
            onAllNodesWithText("BOX2", substring = true).onFirst().performClick()
        },
        // SWAP's animation, held at moments of it: white, shrinking, the sparks crossing, landing, landed, the message.
        *listOf(300L, 470L, 840L, 1220L, 1600L, 2000L).map { ms ->
            Shot("$g-boxes-swapanim-$ms", bw, bh, bd, {
                val tab = companion("BOXES", snap = ::boxesSnapshot)()
                val s = boxesSnapshot()
                val boxMon = s.pcBoxes!!.boxes[0].mons[3]!!
                val anim = com.pokedaisy.app.companion.ui.BoxSwapAnim(boxMon, s.party[0], "BOX1",
                    com.pokedaisy.app.companion.ui.boxSwapMessage(com.pokedaisy.app.companion.data.BoxSwapResult.SWAPPED, boxMon, s.party[0], "BOX1"))
                ({
                    androidx.compose.foundation.layout.Box {
                        tab()
                        com.pokedaisy.app.companion.ui.BoxSwapAnimation(anim, s.pokedex?.tables, onDone = {}, at = ms)
                    }
                })
            })
        }.toTypedArray(),
        Shot("$g-boxes-pick", bw, bh, bd, companion("BOXES", snap = ::boxesSnapshot)) {
            onNodeWithContentDescription("Pick a box").performClick()
        },
        Shot("$g-boxes-next", bw, bh, bd, companion("BOXES", snap = ::boxesSnapshot)) {
            onNodeWithContentDescription("Next box").performClick()
        },
        // The tab on an upright phone: the window over the box.
        Shot("$g-boxes-tall", 1080, 1500, bd, companion("BOXES", snap = ::boxesSnapshot)),
        // The lead holds a Potion, the second a QUICK CLAW: the tag in each slot's corner and the game's marker by the icon.
        Shot("$g-party-held", bw, bh, bd, companion("PARTY") {
            snapshot().let { s -> s.copy(party = s.party.mapIndexed { i, m -> m.copy(heldItemId = listOf(13, 183).getOrElse(i) { 0 }) }) }
        }),
        // The second Pokémon shiny: the gold sparkle (on the Game Boy beside its level), and in its summary.
        Shot("$g-party-shiny", bw, bh, bd, companion("PARTY") {
            snapshot().let { s -> s.copy(party = s.party.mapIndexed { i, m -> if (i == 1) m.copy(shiny = true) else m }) }
        }),
        Shot("$g-party-detail-shiny", bw, bh, bd, companion("PARTY", mon = 1) {
            snapshot().let { s -> s.copy(party = s.party.mapIndexed { i, m -> if (i == 1) m.copy(shiny = true) else m }) }
        }),
        // The second Pokémon nicknamed (GitHub #228): the slot shows the nickname, the summary adds the species.
        Shot("$g-party-nickname", bw, bh, bd, companion("PARTY") {
            snapshot().let { s -> s.copy(party = s.party.mapIndexed { i, m -> if (i == 1) m.copy(nickname = "Skyler") else m }) }
        }),
        Shot("$g-party-detail-nickname", bw, bh, bd, companion("PARTY", mon = 1) {
            snapshot().let { s -> s.copy(party = s.party.mapIndexed { i, m -> if (i == 1) m.copy(nickname = "Skyler") else m }) }
        }),
        // The second Pokémon's summary with its QUICK CLAW: TAKE, or BAG FULL where the bag has no room for it.
        Shot("$g-party-detail-take", bw, bh, bd, companion("PARTY", mon = 1, items = true)),
        Shot("$g-party-detail-bagfull", bw, bh, bd, companion("PARTY", mon = 1, items = true, bagFull = true)),
        // The POKéMON CENTER: the summary's CENTER button, its list, FORGET's moves and question, then HEAL's notice.
        Shot("$g-party-detail-center", bw, bh, bd, companion("PARTY", mon = 1, items = true, snap = ::centerSnapshot)) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("CENTER")).performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-party-detail-center-forget", bw, bh, bd, companion("PARTY", mon = 1, items = true, snap = ::centerSnapshot)) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("CENTER")).performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("FORGET A MOVE")).performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-party-detail-center-forget-ask", bw, bh, bd, companion("PARTY", mon = 1, items = true, snap = ::centerSnapshot)) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("CENTER")).performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("FORGET A MOVE")).performSemanticsAction(SemanticsActions.OnClick)
            val move = snapshot().party[1].moves.first().name
            onAllNodesWithText(move).onLast().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-party-detail-center-healed", bw, bh, bd, companion("PARTY", mon = 1, items = true, snap = ::centerSnapshot)) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("CENTER")).performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("HEAL THE PARTY")).performSemanticsAction(SemanticsActions.OnClick)
        },
        // The DS games' NICKNAME: the letter keys on the companion, a name half typed.
        Shot("$g-party-detail-center-nickname", bw, bh, bd, run {
            val c = companion("PARTY", mon = 1, items = true, snap = ::centerSnapshot)
            ({ previewCenterHere = true; c() })
        }) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("CENTER")).performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("NICKNAME")).performSemanticsAction(SemanticsActions.OnClick)
            for (k in listOf("Z", "E", "D")) onNodeWithText(k).performSemanticsAction(SemanticsActions.OnClick)
        },
        // QUICK HATCH: the lead as an Egg gets HATCH; its question; what it says once done.
        Shot("$g-party-detail-hatch", bw, bh, bd, companion("PARTY", mon = 0, items = true, snap = ::eggSnapshot)),
        Shot("$g-party-detail-hatch-ask", bw, bh, bd, companion("PARTY", mon = 0, items = true, snap = ::eggSnapshot)) {
            onNodeWithText("HATCH").performClick()
        },
        Shot("$g-party-detail-hatch-done", bw, bh, bd, companion("PARTY", mon = 0, items = true, snap = ::eggSnapshot)) {
            onNodeWithText("HATCH").performClick(); waitForIdle(); onAllNodesWithText("HATCH").onLast().performClick()
        },
        Shot("$g-expand-offer", bw, bh, bd, companion("PARTY", expandOffer = true)),
        Shot("$g-party-detail", bw, bh, bd, companion("PARTY", mon = 0)),
        // A move tapped in the summary: its own page (the second move, then the first: a damaging one in every party).
        Shot("$g-party-move", bw, bh, bd, companion("PARTY", mon = 0)) { onNodeWithTag("move-0").performClick() },
        Shot("$g-party-move2", bw, bh, bd, companion("PARTY", mon = 0)) { onNodeWithTag("move-2").performClick() },
        // The DEX's move page (a move tapped in MOVES), at the entry's right column: without -Prom, the page as a game with
        // no move text of its own shows it; LEARNS and the band's back arrow are the DEX's own.
        Shot("$g-dex-move-page", bw, bh, bd, {
            val content: @Composable () -> Unit = {
                com.pokedaisy.app.companion.ui.theme.AppTheme {
                    com.pokedaisy.app.companion.ui.CompanionScreenSize {
                        androidx.compose.foundation.layout.Row(androidx.compose.ui.Modifier.fillMaxSize().padding(16.dp)) {
                            androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.weight(0.42f))
                            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(0.58f).fillMaxSize()) {
                                val m = com.pokedaisy.app.companion.ui.rememberGbaTextMetrics()
                                val small = com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(1f)
                                com.pokedaisy.app.companion.ui.DexMovePage(com.pokedaisy.app.companion.ui.DexMoveOpen(4, 52, "LV 7"), m, small) {}
                            }
                        }
                    }
                }
            }
            content
        }),
        Shot("$g-party-detail-next", bw, bh, bd, companion("PARTY", mon = 0)) {
            onNodeWithContentDescription("Next Pokémon").performClick()
        },
        // In the game's home town, which its own region map shows (Emerald has no Pallet Town rect).
        // After SWAP SCREENS: SETTINGS again, on that row and scrolled to it.
        Shot("$g-settings-after-swap", bw, bh, bd, companion("SETTINGS", settingsRow = "SWAP SCREENS")),
        // COMPANION BUTTON's pick-list (ON, BOTTOM SCREEN ONLY, OFF).
        Shot("$g-settings-companion-button", bw, bh, bd, companion("SETTINGS", settingsRow = "COMPANION BUTTON")) {
            onNodeWithText("COMPANION BUTTON").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // SCREENS > WEB COMPANION: off, and on with its address to copy.
        Shot("$g-settings-web-off", bw, bh, bd, webCompanion(null, companion("SETTINGS", settingsRow = "WEB COMPANION"))),
        Shot("$g-settings-web-on", bw, bh, bd, webCompanion("http://192.168.100.200:8422/k7mq3xpd/", companion("SETTINGS", settingsRow = "WEB COMPANION"))),
        // APP > TIPS, with its NEW tag.
        Shot("$g-settings-tips", bw, bh, bd, companion("SETTINGS", settingsRow = "TIPS")),
        // L2 / R2 step the group tabs: two on and one back from the top, and to the last (the tabs' column follows).
        com.pokedaisy.app.companion.ui.CompanionKeys().let { keys ->
            Shot("$g-settings-triggers", bw, bh, bd, companion("SETTINGS", keys = keys)) { pressTriggers(keys, "R2", "R2", "R2", "L2") }
        },
        com.pokedaisy.app.companion.ui.CompanionKeys().let { keys ->
            Shot("$g-settings-triggers-end", bw, bh, bd, companion("SETTINGS", keys = keys)) { pressTriggers(keys, *Array(14) { "R2" }) }
        },
        Shot("$g-settings-autorun", bw, bh, bd, companion("SETTINGS")) { openQol(); onNodeWithText("AUTO-RUN").performScrollTo() },
        Shot("$g-settings-flystyle", bw, bh, bd, companion("SETTINGS", settingsRow = "FLY STYLE")),
        Shot("$g-settings-rideon", bw, bh, bd, companion("SETTINGS", settingsRow = "RIDE ON")),
        Shot("$g-settings-battleview", bw, bh, bd, companion("SETTINGS", settingsRow = "BATTLE VIEW")),
        Shot("$g-settings-hidemenu", bw, bh, bd, companion("SETTINGS", settingsRow = "HIDE BATTLE MENU")),
        Shot("$g-settings-mapopens", bw, bh, bd, companion("SETTINGS", settingsRow = "MAP OPENS ON")),
        Shot("$g-settings-mapopens-pick", bw, bh, bd, companion("SETTINGS")) { settingRow("MAP OPENS ON").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        Shot("$g-settings-ra-proxy", bw, bh, bd, companion("SETTINGS", settingsRow = "RAOfflineProxy")),
        Shot("$g-settings-battery-low", bw, bh, bd, companion("SETTINGS", battery = BatteryStatus(9, charging = false))),
        Shot("$g-settings-battery-charging", bw, bh, bd, companion("SETTINGS", battery = BatteryStatus(100, charging = true))),
        Shot("$g-card", bw, bh, bd, companion("CARD", snap = ::card)),
        // PLAYER LOOK worn: the other game's hero on the card and the map, as the game's own now show them.
        Shot("$g-card-look", bw, bh, bd, wearing(game, companion("CARD", snap = ::card))),
        Shot("$g-map-look", bw, bh, bd, wearing(game, companion("MAP") {
            val sec = homeMapsec(game)
            snapshot().copy(location = lookupLocation(sec), regionMapSectionId = sec)
        })),
        Shot("$g-card-back", bw, bh, bd, companion("CARD", cardBack = true, snap = ::card)),
        Shot("$g-map", bw, bh, bd, companion("MAP") {
            val sec = homeMapsec(game)
            snapshot().copy(location = lookupLocation(sec), regionMapSectionId = sec)
        }),
        // The female head, partway along a long route (FireRed Route 4 / Emerald Route 104,
        // MAP_TYPE_ROUTE): the head on the tile the game puts it, the cursor round the route.
        Shot("$g-map-route", bw, bh, bd, companion("MAP") {
            val sec = when (game) {
                GameKind.EMERALD, GameKind.EMERALD_ROGUE -> 0x13
                GameKind.LAZARUS -> 0x67 // Erinys Path, 3 tiles wide
                else -> 0x68
            }
            snapshot().copy(
                location = lookupLocation(sec), regionMapSectionId = sec, playerGender = 1, mapType = 3,
                mapWidth = if (game == GameKind.EMERALD) 40 else 90, mapHeight = if (game == GameKind.EMERALD) 60 else 20,
                x = if (game == GameKind.EMERALD) 10 else 40, y = if (game == GameKind.EMERALD) 25 else 8,
            )
        }),
        // FLY on the map: six of the towns visited (FireRed's first six, Emerald's), the rest greyed. A town picked in
        // PLACES (FireRed's Cerulean, Emerald's Lavaridge: each the fourth town, so near the list's top that it's drawn)
        // gets its card by it.
        *(if (game == GameKind.FIRERED || game == GameKind.EMERALD) {
            val town = if (game == GameKind.EMERALD) "Lavaridge Town" else "Cerulean City"
            val flyer = { PreviewFly(flyTowns(game).take(6), flyTowns(game)) }
            // Only the first three visited: the picked town's FLY greyed.
            val early = { PreviewFly(flyTowns(game).take(3), flyTowns(game)) }
            fun pick(name: String): SkikoComposeUiTest.() -> Unit = {
                onNodeWithText("PLACES", ignoreCase = true).performClick()
                mainClock.advanceTimeBy(300)
                onNodeWithText(name, ignoreCase = true).performClick()
                mainClock.advanceTimeBy(400)
                // The card's AREA MAP comes once the place's map is worked out, off the UI thread.
                runCatching { waitUntil(3_000) { mainClock.advanceTimeBy(50); onAllNodesWithText("AREA MAP", ignoreCase = true).fetchSemanticsNodes().isNotEmpty() } }
            }
            arrayOf(
                Shot("$g-map-pick-card", bw, bh, bd, companion("MAP", fly = flyer(), snap = ::snapshotWithFlyer)) { pick(town)() },
                Shot("$g-map-pick-card-greyed", bw, bh, bd, companion("MAP", fly = early(), snap = ::snapshotWithFlyer)) { pick(town)() },
                Shot("$g-map-fly", bw, bh, bd, companion("MAP", fly = flyer(), snap = ::snapshotWithFlyer)),
            )
        } else emptyArray()),
        // A tap on the map: FireRed's Mt. Moon tile on Route 4 (two names), Emerald's Fortree City.
        Shot("$g-map-tap", bw, bh, bd, companion("MAP") {
            val sec = homeMapsec(game)
            snapshot().copy(location = lookupLocation(sec), regionMapSectionId = sec)
        }) {
            val at = if (game == GameKind.EMERALD || game == GameKind.EMERALD_ROGUE) Offset(0.45f, 0.125f) else Offset(0.4375f, 0.306f)
            onRoot().performTouchInput { click(Offset(37 + 1166 * at.x, 37 + 886 * at.y)) }
        },
        // AREA maps (-Prom=<the game's ROM>): the player on a cave's second floor (FireRed's Mt. Moon B1F, Emerald's Granite Cave
        // B1F, an Unbound cave's 2F) - the AREA map first, then REGION MAP, a floor chip, ZOOM.
        *(areaMapSpot(game)?.let { spot ->
            arrayOf(
                Shot("$g-area-map", bw, bh, bd, companion("MAP") { areaSnapshot(spot) }),
                Shot("$g-area-map-region", bw, bh, bd, companion("MAP") { areaSnapshot(spot) }) { onNodeWithText("REGION MAP").performClick() },
                *(if (spot.otherFloor.isEmpty()) emptyArray() else arrayOf(
                    Shot("$g-area-map-floor", bw, bh, bd, companion("MAP") { areaSnapshot(spot) }) {
                        onNodeWithText(spot.otherFloor).performClick()
                    },
                )),
                Shot("$g-area-map-zoom", bw, bh, bd, companion("MAP") { areaSnapshot(spot) }) { onNodeWithContentDescription("ZOOM").performClick() },
            )
        } ?: emptyArray()),
        // A Game Boy town's AREA map (-Prom): the region map with AREA MAP, then the town with the maps it joins, ZOOM.
        *(outdoorAreaSpot(game)?.let { spot ->
            arrayOf(
                Shot("$g-area-town-region", bw, bh, bd, companion("MAP") { areaSnapshot(spot) }),
                // AREA MAP picked (a Game Boy town map isn't drawn here: no button to tap).
                Shot("$g-area-town", bw, bh, bd, companion("MAP") { areaSnapshot(spot, pickArea = true) }),
                Shot("$g-area-town-zoom", bw, bh, bd, companion("MAP") { areaSnapshot(spot, pickArea = true) }) {
                    onNodeWithContentDescription("ZOOM").performClick()
                },
            )
        } ?: emptyArray()),
        *(if (activeRegionMap() != null) arrayOf(
            Shot("$g-map-places", bw, bh, bd, companion("MAP")) { onNodeWithText("PLACES").performClick() },
        ) else emptyArray()),
        *(if (game == GameKind.FIRERED) arrayOf(
            Shot("$g-map-region", bw, bh, bd, companion("MAP")) { onNodeWithText("SEVII", substring = true).performClick() },
        ) else emptyArray()),
        // Quetzal's Hoenn and Johto, after its Kanto and Sevii maps on the region button (-Prom=<Alpha 9 ROM> for the art).
        *(if (game == GameKind.QUETZAL) arrayOf(
            Shot("$g-map-hoenn", bw, bh, bd, companion("MAP")) {
                for (next in listOf("SEVII 1-3", "SEVII 4-5", "SEVII 6-7", "HOENN")) { onNodeWithText(next).performClick(); waitForIdle() }
            },
            Shot("$g-map-johto", bw, bh, bd, companion("MAP")) {
                for (next in listOf("SEVII 1-3", "SEVII 4-5", "SEVII 6-7", "HOENN", "JOHTO")) { onNodeWithText(next).performClick(); waitForIdle() }
            },
        ) else emptyArray()),
        // R.O.W.E.'s three maps (its region button reads MAP 2 / MAP 3): the buttons' bottom-left row on each.
        *(if (game == GameKind.ROWE) arrayOf(
            Shot("$g-map-region", bw, bh, bd, companion("MAP")) { onNodeWithText("MAP ", substring = true).performClick() },
            Shot("$g-map-region2", bw, bh, bd, companion("MAP")) {
                onNodeWithText("MAP ", substring = true).performClick()
                onNodeWithText("MAP ", substring = true).performClick()
            },
        ) else emptyArray()),
        *(if (game == GameKind.FIRERED || game == GameKind.EMERALD) arrayOf(
            Shot("$g-map-pick", bw, bh, bd, companion("MAP")) {
                onNodeWithText("PLACES").performClick()
                onNodeWithText(if (game == GameKind.EMERALD) "LAVARIDGE TOWN" else "CERULEAN CITY").performClick()
            },
        ) else emptyArray()),
        // BACK: each should land where the matching shot without it started.
        Shot("$g-back-party-detail", bw, bh, bd, companion("PARTY", mon = 0)) { pressBack() },
        Shot("$g-back-battle-info", bw, bh, bd, companion("PARTY") { battle(BATTLE_INPUT_ACTION_SELECT) }) {
            onNodeWithText("INFO").performClick(); pressBack()
        },
        Shot("$g-back-battle-suggestions", bw, bh, bd, companion("PARTY") { battle(BATTLE_INPUT_ACTION_SELECT) }) {
            onNodeWithText("SUGGESTIONS").performClick(); pressBack()
        },
        Shot("$g-back-items-desc", bw, bh, bd, companion("ITEMS")) {
            onNodeWithText("Potion", substring = true, ignoreCase = true).performClick(); pressBack()
        },
        Shot("$g-back-settings-ffspeed", bw, bh, bd, companion("SETTINGS")) { onNodeWithText("FF SPEED").performClick(); pressBack() },
        // Rows below the fold need a scroll + semantic click; each step asserts, so a miss
        // fails loudly. (A GbaText is two Text nodes - its shadow - hence the counting.)
        Shot("$g-back-settings-hotkeys", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("HOTKEYS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onAllNodesWithText("SAVE STATE").onFirst().assertExists()
            pressBack()
            onAllNodesWithText("SAVE STATE").assertCountEquals(0)
        },
        // The device's BACK while a hotkey waits for keys reaches the capture first (the game's activity): it stops
        // waiting, the page stays.
        Shot("$g-back-settings-hotkeys-capture", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("HOTKEYS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("SAVE STATE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onAllNodesWithText("PRESS KEYS…").onFirst().assertExists()
            pressKeys(android.view.KeyEvent.KEYCODE_BACK)
            onAllNodesWithText("PRESS KEYS…").assertCountEquals(0) // no longer waiting...
            onAllNodesWithText("SAVE STATE").onFirst().assertExists() // ...still on HOTKEYS
        },
        Shot("$g-back-settings-states", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("STATES").performSemanticsAction(SemanticsActions.OnClick)
            onAllNodesWithText("SAVE STATES").onFirst().assertExists()
            pressBack()
            onAllNodesWithText("SAVE STATES").assertCountEquals(0)
            onAllNodesWithText("OPTION").onFirst().assertExists()
        },
        Shot("$g-back-settings-close", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("CLOSE GAME").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); pressBack()
        },
        Shot("$g-battle", bw, bh, bd, companion("PARTY") { battle(BATTLE_INPUT_ACTION_SELECT) }),
        // Six tabs on the bar (MAX_BAR_TABS): the usual names, the longest ones, and a battle's BATTLE in the last place.
        Shot("$g-party-tabs-six", bw, bh, bd, companion("PARTY", barTabs = listOf("HOME", "PARTY", "DEX", "MAP", "ITEMS", "GUIDE"))),
        Shot("$g-party-tabs-six-long", bw, bh, bd, companion("PARTY", barTabs = listOf("HOME", "PARTY", "NUZLOCKE", "ACHIEVEMENTS", "MISSIONS", "STATES"))),
        Shot("$g-party-tabs-six-named", bw, bh, bd, companion("PARTY", tabIcons = true, namedIcons = true, barTabs = listOf("HOME", "PARTY", "DEX", "MAP", "ITEMS", "GUIDE"))),
        Shot("$g-battle-tabs-six", bw, bh, bd, companion("PARTY", barTabs = listOf("HOME", "PARTY", "DEX", "MAP", "ITEMS", "GUIDE")) { battle(BATTLE_INPUT_ACTION_SELECT) }),
        Shot("$g-battle-trainer", bw, bh, bd, companion("PARTY") { trainerBattle(BATTLE_INPUT_ACTION_SELECT, six = true).withBench() }),
        // BATTLE FOCUS: the foe's page, then yours.
        Shot("$g-battle-focus", bw, bh, bd, companion("PARTY", battleFocus = true) { trainerBattle(BATTLE_INPUT_ACTION_SELECT, six = true).withBench() }) {
            onNodeWithText("INFO").performClick()
        },
        Shot("$g-battle-focus-you", bw, bh, bd, companion("PARTY", battleFocus = true) { trainerBattle(BATTLE_INPUT_ACTION_SELECT, six = true).withBench() }) {
            onNodeWithText("INFO").performClick()
            onNodeWithContentDescription("Show your Pokémon").performClick()
        },
        Shot("$g-battle-trainer3", bw, bh, bd, companion("PARTY") { trainerBattle(BATTLE_INPUT_ACTION_SELECT).withBench() }),
        Shot("$g-battle-noinfo", bw, bh, bd, { previewBattleInfo = false; companion("PARTY") { battle(BATTLE_INPUT_ACTION_SELECT) }() }, { previewBattleInfo = true }),
        Shot("$g-battle-moves", bw, bh, bd, companion("PARTY") { battle(BATTLE_INPUT_MOVE_SELECT) }),
        // LAST BALL: the ball button over the panel's corner, and in ONE-TAP MOVES' row.
        Shot("$g-battle-last-ball", bw, bh, bd, { previewLastBall = lastBallPreview(); companion("PARTY") { battle(BATTLE_INPUT_ACTION_SELECT) }() }, { previewLastBall = null }),
        Shot("$g-battle-last-ball-onetap", bw, bh, bd, { previewLastBall = lastBallPreview(); companion("PARTY", oneTap = true) { battle(BATTLE_INPUT_ACTION_SELECT) }() }, { previewLastBall = null }),
        // SETTINGS > ONE-TAP MOVES + BATTLE COACH: the action menu with the moves where FIGHT was.
        Shot("$g-battle-onetap", bw, bh, bd, companion("PARTY", oneTap = true) { battle(BATTLE_INPUT_ACTION_SELECT) }),
        // The POKéMON pane: from the action menu, and over the game's own party menu.
        Shot("$g-battle-switch", bw, bh, bd, companion("PARTY") { battle(BATTLE_INPUT_ACTION_SELECT) }) {
            onAllNodesWithText(pokemonButton)[0].performClick()
        },
        // A fuller party against Onix: BEST on the pick, OUT on the lead, a fainted Pidgey.
        Shot("$g-battle-switch-trainer", bw, bh, bd, companion("PARTY") {
            trainerBattle(BATTLE_INPUT_ACTION_SELECT).withBench().let { s ->
                s.copy(party = s.party.mapIndexed { i, m -> m.copy(personality = 0x1000L + i, hp = if (i == 1) 0 else m.hp) })
            }
        }) {
            onAllNodesWithText(pokemonButton)[0].performClick()
        },
        Shot("$g-battle-party-open", bw, bh, bd, companion("PARTY") { battle(BATTLE_INPUT_PARTY_OPEN) }),
        // SETTINGS > BATTLE STYLE > GEN 5: the same states in the Black-like look.
        Shot("$g-battle-gen5", bw, bh, bd, companion("PARTY", style = com.pokedaisy.app.companion.BattleStyle.GEN5) { battle(BATTLE_INPUT_ACTION_SELECT) }),
        Shot("$g-battle-gen5-trainer", bw, bh, bd, companion("PARTY", style = com.pokedaisy.app.companion.BattleStyle.GEN5) { trainerBattle(BATTLE_INPUT_ACTION_SELECT, six = true).withBench() }),
        Shot("$g-battle-gen5-moves", bw, bh, bd, companion("PARTY", style = com.pokedaisy.app.companion.BattleStyle.GEN5) { battle(BATTLE_INPUT_MOVE_SELECT) }),
        Shot("$g-battle-gen5-onetap", bw, bh, bd, companion("PARTY", oneTap = true, style = com.pokedaisy.app.companion.BattleStyle.GEN5) { battle(BATTLE_INPUT_ACTION_SELECT) }),
        Shot("$g-battle-gen5-wait", bw, bh, bd, companion("PARTY", style = com.pokedaisy.app.companion.BattleStyle.GEN5) { battle(BATTLE_INPUT_TARGET_SELECT) }),
        Shot("$g-battle-gen5-bag", bw, bh, bd, companion("PARTY", style = com.pokedaisy.app.companion.BattleStyle.GEN5) { battle(BATTLE_INPUT_BAG_OPEN) }),
        Shot("$g-battle-gen5-busy", bw, bh, bd, companion("PARTY", busy = true, style = com.pokedaisy.app.companion.BattleStyle.GEN5) { battle(BATTLE_INPUT_ACTION_SELECT) }),
        Shot("$g-battle-gen5-switch", bw, bh, bd, companion("PARTY", style = com.pokedaisy.app.companion.BattleStyle.GEN5) { battle(BATTLE_INPUT_ACTION_SELECT) }) {
            onNodeWithText("POKéMON").performClick()
        },
        Shot("$g-battle-gen5-fight", bw, bh, bd, companion("PARTY", style = com.pokedaisy.app.companion.BattleStyle.GEN5) { battle(BATTLE_INPUT_ACTION_SELECT) }) {
            onNodeWithText("FIGHT!").performClick()
        },
        // INFO / SUGGESTIONS from GEN 5's controls: Black's dark closed-ball screen behind them, not HeartGold's mint.
        Shot("$g-battle-gen5-info", bw, bh, bd, companion("PARTY", style = com.pokedaisy.app.companion.BattleStyle.GEN5) { battle(BATTLE_INPUT_ACTION_SELECT) }) {
            onNodeWithText("INFO").performClick()
        },
        Shot("$g-battle-gen5-suggestions", bw, bh, bd, companion("PARTY", style = com.pokedaisy.app.companion.BattleStyle.GEN5) { battle(BATTLE_INPUT_ACTION_SELECT) }) {
            onNodeWithText("SUGGESTIONS").performClick()
        },
        Shot("$g-battle-busy", bw, bh, bd, companion("PARTY", busy = true) { battle(BATTLE_INPUT_ACTION_SELECT) }),
        // A shiny wild foe: the battle screen's SHINY plate, INFO's SHINY pill and a double battle's sparkle.
        Shot("$g-battle-shiny", bw, bh, bd, companion("PARTY") { battle(BATTLE_INPUT_ACTION_SELECT).shinyFoe() }),
        Shot("$g-battle-info-shiny", bw, bh, bd, companion("PARTY") { battle(BATTLE_INPUT_ACTION_SELECT).shinyFoe() }) {
            onNodeWithText("INFO").performClick()
        },
        Shot("$g-battle-info-shiny-double", bw, bh, bd, companion("PARTY") {
            val t = trainerBattle(BATTLE_INPUT_ACTION_SELECT)
            val foes = t.enemyParty.drop(1).mapIndexed { i, f -> f.copy(shiny = i == 0) }
            t.copy(isDoubleBattle = true, battlePlayer = listOf(t.party[0], t.party[1]), battleOpponent = foes, enemyParty = emptyList(), enemyActive = -1)
        }),
        Shot("$g-battle-info", bw, bh, bd, companion("PARTY") { battle(BATTLE_INPUT_ACTION_SELECT) }) {
            onNodeWithText("INFO").performClick()
        },
        // CATCH: each ball's chance at the wild foe, best first; a tap on the line shows every ball.
        Shot("$g-battle-info-catch", bw, bh, bd, companion("PARTY") { battle(BATTLE_INPUT_ACTION_SELECT).withCatch() }) {
            onNodeWithText("INFO").performClick()
        },
        Shot("$g-battle-info-catch-open", bw, bh, bd, companion("PARTY") { battle(BATTLE_INPUT_ACTION_SELECT).withCatch() }) {
            onNodeWithText("INFO").performClick()
            onNodeWithContentDescription("Show every ball").performClick()
        },
        Shot("$g-battle-info-catch-details", bw, bh, bd, companion("PARTY") { battle(BATTLE_INPUT_ACTION_SELECT).withCatch() }) {
            onNodeWithText("INFO").performClick()
            onNodeWithContentDescription("Show foe details").performClick()
        },
        Shot("$g-battle-info-trainer", bw, bh, bd, companion("PARTY") { trainerBattle(BATTLE_INPUT_ACTION_SELECT) }) {
            onNodeWithText("INFO").performClick()
        },
        // FOE DETAILS: INFO's corner button gives the foe the page.
        Shot("$g-battle-info-foe-details", bw, bh, bd, companion("PARTY") { trainerBattle(BATTLE_INPUT_ACTION_SELECT) }) {
            onNodeWithText("INFO").performClick()
            onNodeWithContentDescription("Show foe details").performClick()
        },
        // The real thing: a headless battle's shiny foe, read from its RAM (FireRed / Emerald).
        Shot("$g-battle-shiny-real", bw, bh, bd, companion("PARTY") { realShinyBattle(BATTLE_INPUT_ACTION_SELECT) }),
        Shot("$g-battle-info-shiny-real", bw, bh, bd, companion("PARTY") { realShinyBattle(BATTLE_INPUT_ACTION_SELECT) }) {
            onNodeWithText("INFO").performClick()
        },
        // SHINY beside a ten-letter name and a status.
        Shot("$g-battle-info-shiny-long", bw, bh, bd, companion("PARTY") {
            battle(BATTLE_INPUT_ACTION_SELECT).shinyFoe().let { t -> t.copy(battleOpponent = t.battleOpponent.map { it.copy(name = "MASQUERAIN") }) }
        }) {
            onNodeWithText("INFO").performClick()
        },
        Shot("$g-battle-info-trainer6",bw, bh, bd, companion("PARTY") { trainerBattle(BATTLE_INPUT_ACTION_SELECT, six = true) }) {
            onNodeWithText("INFO").performClick()
        },
        Shot("$g-battle-info-trainer6-tapped", bw, bh, bd, companion("PARTY") { trainerBattle(BATTLE_INPUT_ACTION_SELECT, six = true) }) {
            onNodeWithText("INFO").performClick()
            onAllNodesWithContentDescription("Unknown foe Pokémon")[1].performClick()
        },
        Shot("$g-battle-info-nohints", bw, bh, bd, companion("PARTY", hints = false) { trainerBattle(BATTLE_INPUT_ACTION_SELECT) }) {
            onNodeWithText("INFO").performClick()
        },
        // A double battle the buttons don't play: INFO on the first of yours, on the second (its turn), then the other foe tapped.
        Shot("$g-battle-info-double", bw, bh, bd, companion("PARTY") { doubleBattle(BATTLE_INPUT_ACTION_SELECT, 0) }),
        Shot("$g-battle-info-double-second", bw, bh, bd, companion("PARTY") { doubleBattle(BATTLE_INPUT_ACTION_SELECT, 2) }),
        Shot("$g-battle-info-double-foe", bw, bh, bd, companion("PARTY") { doubleBattle(BATTLE_INPUT_ACTION_SELECT, 0) }) {
            onAllNodesWithText(doubleBattle(BATTLE_INPUT_ACTION_SELECT, 0).battleOpponent[1].name)[0].performClick()
        },
        // A GBA double's buttons (retail FireRed / Emerald): the second one's turn, its moves with a verdict chip per foe, then
        // its first move's target screen as the game has it (both foes and the partner, one to pick: gen3TargetScreen).
        Shot("$g-battle-controls-double", bw, bh, bd, companion("PARTY", doubles = true) { doubleBattle(BATTLE_INPUT_ACTION_SELECT, 2) }),
        Shot("$g-battle-moves-double", bw, bh, bd, companion("PARTY", doubles = true) { doubleBattle(BATTLE_INPUT_MOVE_SELECT, 2) }),
        Shot("$g-battle-target-double", bw, bh, bd, companion("PARTY", doubles = true, target = {
            doubleBattle(BATTLE_INPUT_TARGET_SELECT, 2).let { t ->
                com.pokedaisy.app.companion.data.gen3TargetScreen(t.battlePlayer[1].moves.first { it.power > 0 }.id, 2, t.battlePlayerIds, t.battleOpponentIds)
            }
        }) { doubleBattle(BATTLE_INPUT_TARGET_SELECT, 2) }),
        // A DS double's buttons: the second Pokemon's BACK in both styles, then who the move hits (one, all lit, a fainted foe's box dark).
        Shot("$g-battle-double-buttons", bw, bh, bd, companion("PARTY", doubles = true) { focusDouble(BATTLE_POS_PLAYER_RIGHT) }),
        Shot("$g-battle-double-buttons-gen5", bw, bh, bd, companion("PARTY", doubles = true, style = com.pokedaisy.app.companion.BattleStyle.GEN5) { focusDouble(BATTLE_POS_PLAYER_RIGHT) }),
        Shot("$g-battle-double-target", bw, bh, bd, companion("PARTY", doubles = true, target = { targetDouble(false) }) { focusDouble(BATTLE_POS_PLAYER_LEFT, targeting = true) }),
        Shot("$g-battle-double-target-all", bw, bh, bd, companion("PARTY", doubles = true, target = { targetDouble(true) }, style = com.pokedaisy.app.companion.BattleStyle.GEN5) { focusDouble(BATTLE_POS_PLAYER_LEFT, targeting = true) }),
        Shot("$g-battle-double-target-fainted", bw, bh, bd, companion("PARTY", doubles = true, target = { targetDouble(false) }) {
            focusDouble(BATTLE_POS_PLAYER_LEFT, targeting = true).let { t -> t.copy(battleOpponent = listOf(t.battleOpponent[0], t.battleOpponent[1].copy(hp = 0))) }
        }),
        // BATTLE FOCUS in a double: the Pokemon the game asks about (the first, then the second), and a foe tapped as the target.
        Shot("$g-battle-focus-double", bw, bh, bd, companion("PARTY", battleFocus = true) { focusDouble(BATTLE_POS_PLAYER_LEFT) }),
        Shot("$g-battle-focus-double-second", bw, bh, bd, companion("PARTY", battleFocus = true) { focusDouble(BATTLE_POS_PLAYER_RIGHT) }),
        Shot("$g-battle-focus-double-flip", bw, bh, bd, companion("PARTY", battleFocus = true) { focusDouble(BATTLE_POS_PLAYER_LEFT) }) {
            onNodeWithContentDescription("Show the foe").performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-battle-focus-double-foe", bw, bh, bd, companion("PARTY", battleFocus = true) { focusDouble(BATTLE_POS_PLAYER_LEFT) }) {
            onAllNodesWithContentDescription(focusDoubleFoeLabel())[0].performClick()
        },
        Shot("$g-battle-suggestions", bw, bh, bd, companion("PARTY") { battle(BATTLE_INPUT_ACTION_SELECT) }) {
            onNodeWithText("SUGGESTIONS").performClick()
        },
        Shot("$g-battle-suggestions-trainer", bw, bh, bd, companion("PARTY") { trainerBattle(BATTLE_INPUT_ACTION_SELECT, six = true).withBench() }) {
            onNodeWithText("SUGGESTIONS").performClick()
        },
        Shot("$g-loading", bw, bh, bd, companion("PARTY") { SnapshotView(connected = false, error = "starting…") }),
        Shot("$g-items", bw, bh, bd, companion("ITEMS")),
        Shot("$g-items-desc", bw, bh, bd, companion("ITEMS")) {
            onNodeWithText("Potion", substring = true, ignoreCase = true).performClick()
        },
        // Oak's Parcel starred: first in DEFAULT order, a star on its row and a gold one on the button.
        Shot("$g-items-favorite", bw, bh, bd, companion("ITEMS")) {
            onNodeWithText("Parcel", substring = true, ignoreCase = true).performClick()
            repeat(10) { mainClock.advanceTimeByFrame() }
            onNodeWithContentDescription("FAVORITE").performClick()
        },
        // ...and its FAVORITES tab opened: the starred items alone.
        Shot("$g-items-favorites-tab", bw, bh, bd, companion("ITEMS")) {
            onNodeWithText("Parcel", substring = true, ignoreCase = true).performClick()
            repeat(10) { mainClock.advanceTimeByFrame() }
            onNodeWithContentDescription("FAVORITE").performClick()
            repeat(10) { mainClock.advanceTimeByFrame() }
            onNodeWithText("FAVORITES").performClick()
        },
        // USE / GIVE (FieldItems.kt): the row marks (the Potion and the Poké Ball; Oak's Parcel has none)...
        Shot("$g-items-marks", bw, bh, bd, companion("ITEMS", items = true)),
        // The PC's items (Game Boy): the PC button switches the list to them, then a stored item's WITHDRAW asks how many.
        Shot("$g-items-pcitems", bw, bh, bd, companion("ITEMS", items = true, pcItems = true)) {
            onNodeWithText("PC").performClick()
        },
        Shot("$g-items-pcitems-withdraw", bw, bh, bd, companion("ITEMS", items = true, pcItems = true)) {
            onNodeWithText("PC").performClick()
            repeat(10) { mainClock.advanceTimeByFrame() }
            onAllNodesWithText("7", substring = true)[0].performClick()
            repeat(10) { mainClock.advanceTimeByFrame() }
            onNodeWithText("WITHDRAW").performClick()
        },
        // PC anywhere: the PC button over the sort button, then its "not now" popped up over the bag.
        Shot("$g-items-pc", bw, bh, bd, companion("ITEMS", items = true)) {
            onNodeWithText("PC").performClick()
        },
        // ...beside a star, on the FAVORITES tab (Potion starred, as is Oak's Parcel, which gets no mark)...
        Shot("$g-items-marks-favorites", bw, bh, bd, companion("ITEMS", items = true)) {
            for (name in listOf("Potion", "Parcel")) {
                onNodeWithText(name, substring = true, ignoreCase = true).performClick()
                repeat(10) { mainClock.advanceTimeByFrame() }
                onNodeWithContentDescription("FAVORITE").performClick()
                repeat(10) { mainClock.advanceTimeByFrame() }
            }
            onNodeWithText("FAVORITES").performClick()
        },
        // ...and the party picks a Potion's USE and GIVE open.
        Shot("$g-items-use-pick", bw, bh, bd, companion("ITEMS", items = true)) {
            onNodeWithText("Potion", substring = true, ignoreCase = true).performClick()
            repeat(10) { mainClock.advanceTimeByFrame() }
            onNodeWithText("USE").performClick()
            repeat(10) { mainClock.advanceTimeByFrame() }
        },
        Shot("$g-items-give-pick", bw, bh, bd, companion("ITEMS", items = true)) {
            onNodeWithText("Potion", substring = true, ignoreCase = true).performClick()
            repeat(10) { mainClock.advanceTimeByFrame() }
            onNodeWithText("GIVE").performClick()
            repeat(10) { mainClock.advanceTimeByFrame() }
        },
        Shot("$g-states", bw, bh, bd, companion("STATES")),
        // A ROM the companion can't read: the notice over every tab but SETTINGS.
        Shot("$g-unsupported", bw, bh, bd, companion("PARTY") {
            SnapshotView(connected = false, error = "game code AMTE isn't a supported Pokémon game", unsupported = true)
        }),
        // A game its makers asked PokeDaisy not to read: their reason and its link, no ASK FOR SUPPORT.
        Shot("$g-blocked", bw, bh, bd, companion("PARTY") {
            SnapshotView(connected = false, error = "GHOST GREY is blocked", unsupported = true,
                blocked = com.pokedaisy.app.companion.data.BlockedGames.GHOST_GREY)
        }),
        Shot("$g-settings", bw, bh, bd, companion("SETTINGS")),
        Shot("$g-settings-tall", bw, 6400, bd, companion("SETTINGS")),
        // 1.7.2's rows: GUIDE HINTS (COMPANION) and the DS TOUCH SCREEN pick-list.
        Shot("$g-settings-guide-hints", bw, bh, bd, companion("SETTINGS")) { settingRow("GUIDE HINTS").performScrollTo() },
        // SETTINGS FOR flipped to THIS GAME: only the settings a game can have its own value of.
        Shot("$g-settings-thisgame", bw, bh, bd, companion("SETTINGS")) { onNodeWithText("SETTINGS FOR").performClick() },
        Shot("$g-settings-thisgame-ff", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("SETTINGS FOR").performClick(); waitForIdle(); onNodeWithText("REWIND").performScrollTo()
        },
        // DESCRIPTIONS and GROUP TABS hidden: the rows without their grey lines, the list without its tabs.
        Shot("$g-settings-look-hidden", bw, bh, bd, companion("SETTINGS"), {
            settingRow("DESCRIPTIONS").performSemanticsAction(SemanticsActions.OnClick)
            settingRow("GROUP TABS").performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
        }),
        // CUSTOMIZE in a game (phase 2): its row in SETTINGS' LOOK; the wizard over the paused game, the game's own companion as
        // the preview beside it (one screen), or alone with the companion on the other screen as its preview (two screens).
        Shot("$g-settings-customize", bw, bh, bd, companion("SETTINGS")) { onNodeWithText("CUSTOMIZE", ignoreCase = true).performScrollTo() },
        Shot("$g-customize-game-side", 1920, 1080, 2.625f, customizeGame(previewElsewhere = false, step = 1)),
        Shot("$g-customize-game", 1920, 1080, 2.5f, customizeGame(previewElsewhere = true, step = 2)),
        Shot("$g-customize-game-bottom", bw, bh, bd, customizeGameBottom(2)),
        Shot("$g-settings-day-night", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("DAY AND NIGHT").performScrollTo()
        },
        // MORE (left of the gear): the tabs off the bar as app icons, the TAB BAR link under them.
        Shot("$g-more", bw, bh, bd, companion("MORE")),
        // NUZLOCKE is under MORE in every game the tracker follows; off, the tab says so and offers TURN ON.
        Shot("$g-nuzlocke-off", bw, bh, bd, companion("NUZLOCKE")),
        // A run under way: the area here, the team, encounters and a fainted one.
        Shot("$g-nuzlocke-run", bw, bh, bd, {
            val run = com.pokedaisy.app.companion.data.NuzlockeRun(
                encounters = listOf(
                    com.pokedaisy.app.companion.data.NuzlockeEncounter(88, "ROUTE 1", 16, com.pokedaisy.app.companion.data.NuzlockeOutcome.CAUGHT),
                    com.pokedaisy.app.companion.data.NuzlockeEncounter(89, "ROUTE 2", 19, com.pokedaisy.app.companion.data.NuzlockeOutcome.MISSED),
                    com.pokedaisy.app.companion.data.NuzlockeEncounter(90, "VIRIDIAN FOREST", 10, com.pokedaisy.app.companion.data.NuzlockeOutcome.CAUGHT),
                ),
                mons = listOf(
                    com.pokedaisy.app.companion.data.NuzlockeMon(1L, 4, "EMBER", 14, "PALLET TOWN"),
                    com.pokedaisy.app.companion.data.NuzlockeMon(2L, 16, "SKY", 11, "ROUTE 1"),
                    com.pokedaisy.app.companion.data.NuzlockeMon(3L, 10, "BUGSY", 6, "VIRIDIAN FOREST", dead = true, diedIn = "ROUTE 2", diedLevel = 6),
                ),
            )
            val content = companion("NUZLOCKE")()
            val seeded: @Composable () -> Unit = {
                DisposableEffect(Unit) {
                    val game = com.pokedaisy.app.companion.Nuzlocke.preview(run)
                    onDispose { com.pokedaisy.app.companion.Nuzlocke.close(game) }
                }
                content()
            }
            seeded
        }),
        Shot("$g-nuzlocke-copied", bw, bh, bd, {
            val run = com.pokedaisy.app.companion.data.NuzlockeRun(
                encounters = listOf(
                    com.pokedaisy.app.companion.data.NuzlockeEncounter(88, "ROUTE 1", 16, com.pokedaisy.app.companion.data.NuzlockeOutcome.CAUGHT),
                    com.pokedaisy.app.companion.data.NuzlockeEncounter(89, "ROUTE 2", 19, com.pokedaisy.app.companion.data.NuzlockeOutcome.MISSED),
                    com.pokedaisy.app.companion.data.NuzlockeEncounter(90, "VIRIDIAN FOREST", 10, com.pokedaisy.app.companion.data.NuzlockeOutcome.CAUGHT),
                ),
                mons = listOf(
                    com.pokedaisy.app.companion.data.NuzlockeMon(1L, 4, "EMBER", 14, "PALLET TOWN"),
                    com.pokedaisy.app.companion.data.NuzlockeMon(2L, 16, "SKY", 11, "ROUTE 1"),
                    com.pokedaisy.app.companion.data.NuzlockeMon(3L, 10, "BUGSY", 6, "VIRIDIAN FOREST", dead = true, diedIn = "ROUTE 2", diedLevel = 6),
                ),
            )
            val content = companion("NUZLOCKE")()
            val seeded: @Composable () -> Unit = {
                DisposableEffect(Unit) {
                    val game = com.pokedaisy.app.companion.Nuzlocke.preview(run)
                    onDispose { com.pokedaisy.app.companion.Nuzlocke.close(game) }
                }
                content()
            }
            seeded
        }) {
            // COPY AS TEXT, at the page's end: the row says it was copied.
            val row = onNodeWithText("COPY AS TEXT", ignoreCase = true)
            row.performScrollTo()
            mainClock.advanceTimeBy(300)
            row.performSemanticsAction(SemanticsActions.OnClick)
            mainClock.advanceTimeBy(300)
            onNodeWithText("Copied").assertExists()
        },
        // SHINY HUNT (behind its flag): no hunt yet, then one under way with a phase and earlier hunts.
        Shot("$g-hunt-none", bw, bh, bd, companion("HUNT")),
        Shot("$g-hunt", bw, bh, bd, { huntPreview(companion("HUNT")()) }),
        Shot("$g-hunt-resets", bw, bh, bd, { huntPreview(companion("HUNT")(), resets = true) }),
        Shot("$g-hunt-options", bw, bh, bd, { huntPreview(companion("HUNT")()) }) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("OPTIONS")).performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
        },
        // TYPES: nothing picked, one type, two, and a ROM the companion can't read (its chart picked at the top).
        Shot("$g-types", bw, bh, bd, typesPreview(companion("TYPES"))),
        Shot("$g-types-one", bw, bh, bd, typesPreview(companion("TYPES"), "Steel")),
        Shot("$g-types-two", bw, bh, bd, typesPreview(companion("TYPES"), "Fire", "Flying")),
        // (Through MORE, where its tile is the one that works, and a tap on a type.)
        Shot("$g-types-unsupported", bw, bh, bd, typesPreview(companion("MORE") {
            SnapshotView(connected = false, error = "game code AMTE isn't a supported Pokémon game", unsupported = true)
        })) {
            onNodeWithTag("more-TYPES").performClick(); repeat(30) { mainClock.advanceTimeByFrame() }
            onNodeWithTag("type-Fairy").performClick(); waitForIdle()
        },
        Shot("$g-types-unsupported-pick", bw, bh, bd, typesPreview(companion("TYPES") {
            SnapshotView(connected = false, error = "game code AMTE isn't a supported Pokémon game", unsupported = true)
        }, "Fairy")) { onNodeWithTag("types-chart").performClick(); waitForIdle() },
        Shot("$g-types-short", 640, 480, 1.5f, typesPreview(companion("TYPES"), "Fire", "Flying")),
        Shot("$g-types-upright", 1080, 1800, bd, typesPreview(companion("TYPES"), "Fire", "Flying")),
        // MISSIONS (an invented log, InventedMissions.kt): the list, a checklist mission opened, the filter, none yet.
        Shot("$g-missions", bw, bh, bd, companion("MISSIONS", snap = { com.pokedaisy.app.companion.data.InventedMissions.snapshot(snapshot()) })),
        Shot("$g-missions-open", bw, bh, bd, companion("MISSIONS", snap = { com.pokedaisy.app.companion.data.InventedMissions.snapshot(snapshot()) })) {
            onNodeWithText("Seed Collector").performClick()
            waitForIdle()
        },
        Shot("$g-missions-reward", bw, bh, bd, companion("MISSIONS", snap = { com.pokedaisy.app.companion.data.InventedMissions.snapshot(snapshot()) })) {
            onNodeWithText("Bakery Run").performClick()
            waitForIdle()
        },
        Shot("$g-missions-filter", bw, bh, bd, companion("MISSIONS", snap = { com.pokedaisy.app.companion.data.InventedMissions.snapshot(snapshot()) })) {
            onNodeWithText("ALL").performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
        },
        // A quest menu game's INACTIVE quest (Lazarus, Super Mariomon): the grey tag, listed after the active ones.
        Shot("$g-missions-inactive", bw, bh, bd, companion("MISSIONS", snap = {
            com.pokedaisy.app.companion.data.InventedMissions.snapshot(snapshot()).let { sv ->
                sv.copy(missions = sv.missions!!.let { l -> l.copy(missions = l.missions.mapIndexed { i, m ->
                    if (i == 1) m.copy(state = com.pokedaisy.app.companion.data.MissionState.INACTIVE) else m }) })
            }
        })),
        // A game with several lists (Rhythm's Main / Daily / Raid Quests): a heading each, the game's own words.
        Shot("$g-missions-lists", bw, bh, bd, companion("MISSIONS", snap = {
            com.pokedaisy.app.companion.data.InventedMissions.snapshot(snapshot(), lists = true)
        })),
        Shot("$g-missions-empty", bw, bh, bd, companion("MISSIONS", snap = {
            com.pokedaisy.app.companion.data.InventedMissions.snapshot(snapshot()).let { it.copy(missions = it.missions!!.copy(missions = emptyList())) }
        })),
        Shot("$g-more-full", bw, bh, bd, companion("MORE", barTabs = listOf("PARTY", "MAP"))),
        // Every app icon at once (a game can't have all of them off the bar with a ROM-less preview).
        Shot("$g-more-icons", bw, bh, bd, {
            val content: @Composable () -> Unit = {
                com.pokedaisy.app.companion.ui.theme.AppTheme {
                    com.pokedaisy.app.companion.ui.MoreScreen(com.pokedaisy.app.companion.COMPANION_TABS, {}, {})
                }
            }
            content
        }),
        Shot("$g-more-types", bw, bh, bd, companion("MORE", barTabs = listOf("PARTY", "MAP"))) { onNodeWithTag("more-TYPES").performScrollTo() },
        // A tile opens its tab with MORE lit; the link opens SETTINGS > TAB BAR.
        Shot("$g-more-open", bw, bh, bd, companion("MORE")) { onNodeWithTag("more-STATES").performClick(); repeat(30) { mainClock.advanceTimeByFrame() } },
        Shot("$g-more-tabbar", bw, bh, bd, companion("MORE")) { onNodeWithTag("more-tab-bar").performClick(); repeat(30) { mainClock.advanceTimeByFrame() } },
        // ASPECT on EXPAND: AUTO ZOOM under it.
        Shot("$g-settings-expand", bw, bh, bd, companion("SETTINGS", expand = true)) {
            onNodeWithText("AUTO ZOOM", ignoreCase = true).performScrollTo()
        },
        Shot("$g-settings-autozoom-page", bw, bh, bd, companion("SETTINGS", expand = true)) {
            onNodeWithText("AUTO ZOOM", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // One AUTO ZOOM row's pick-list.
        Shot("$g-settings-autozoom", bw, bh, bd, companion("SETTINGS", expand = true)) {
            onNodeWithText("AUTO ZOOM", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("BATTLES", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        // A 3DS game on an Adreno device: 3DS CORE (AZAHAR RF picked, the game on Azahar until it restarts), then its pick-list.
        Shot("$g-settings-3ds-core", bw, bh, bd, companion("SETTINGS", n3ds = true)) {
            settingRow("3DS CORE").performScrollTo()
        },
        Shot("$g-settings-3ds-core-pick", bw, bh, bd, companion("SETTINGS", n3ds = true)) {
            settingRow("3DS CORE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // SETTINGS > ZOOM's pick-list (no right stick needed).
        Shot("$g-settings-zoom", bw, bh, bd, companion("SETTINGS", expand = true)) {
            onNodeWithText("ZOOM").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-ffspeed", bw, bh, bd, companion("SETTINGS")) { onNodeWithText("FF SPEED").performClick() },
        // SOUND: GAME VOLUME's slider (70%), then moved to 35% through its semantics (what a drag or LEFT / RIGHT call).
        Shot("$g-settings-sound", bw, bh, bd, companion("SETTINGS")) { onNodeWithText("AUDIO EFFECTS").performScrollTo() },
        // TEXT CLICK, turned off.
        Shot("$g-settings-textclick", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("TEXT CLICK", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-volume", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("MUTE GAME").performScrollTo()
            onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
                .performSemanticsAction(SemanticsActions.SetProgress) { it(35f) }
        },
        // A tap on GAME VOLUME: its slider in a pop-up.
        Shot("$g-settings-volume-popup", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("GAME VOLUME").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-gameplay", bw, bh, bd, companion("SETTINGS")) { onNodeWithText("QUALITY OF LIFE").performScrollTo() },
        // GAMEPLAY's helpers on their own page.
        Shot("$g-settings-qol", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // SKIP NICKNAMES, further down the page.
        Shot("$g-settings-qol-nicknames", bw, bh, bd, companion("SETTINGS")) {
            // Whatever the case: MODERN writes its labels in small letters.
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("QUALITY OF LIFE"), ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("SKIP NICKNAMES"), ignoreCase = true).performScrollTo()
        },
        Shot("$g-settings-touch", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("TOUCH CONTROLS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // GAME BUTTONS' subtitle, further down the list.
        Shot("$g-settings-subtitles", bw, bh, bd, companion("SETTINGS")) { onNodeWithText("TWEAKS").performScrollTo() },
        // GAMEPLAY's QUALITY OF LIFE row (how many are on), its page, and BATTLE's page (SETTINGS_PAGES).
        Shot("$g-settings-qol-row", bw, bh, bd, companion("SETTINGS")) { onNodeWithText("QUALITY OF LIFE").performScrollTo() },
        Shot("$g-settings-qol", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // ALWAYS CATCH on QUALITY OF LIFE.
        Shot("$g-settings-qol-catch", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("ALWAYS CATCH").performScrollTo()
        },
        // GAME CLOCK on QUALITY OF LIFE (its pick-list open in the second).
        Shot("$g-settings-qol-clock", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onAllNodesWithText("SEASON").let { if (it.fetchSemanticsNodes().isNotEmpty()) it.onFirst().performScrollTo() else onNodeWithText("GAME CLOCK").performScrollTo() }
        },
        // SET CLOCK's question, in the games that have it (-Pgame=CRYSTAL).
        Shot("$g-settings-qol-set-clock", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            if (onAllNodesWithText("SET CLOCK").fetchSemanticsNodes().isNotEmpty())
                onNodeWithText("SET CLOCK").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // WILD PIN's pick-list: OFF / ONE BATTLE / UNTIL UNPINNED.
        Shot("$g-settings-qol-pin-pick", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("WILD PIN").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-qol-clock-pick", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("GAME CLOCK").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-battle", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("How the BATTLE tab helps you", substring = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-ffmusic", bw, bh, bd, companion("SETTINGS")) { onNodeWithText("SPEED OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); onAllNodesWithText("FF MUSIC").onFirst().performScrollTo().performClick() },
        // ASPECT's pick-list: WIDE tagged NOT YET (the preview's settings know no game).
        Shot("$g-settings-aspect", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("ASPECT").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-hotkeys", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("HOTKEYS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // The list's end: RESTART GAME / CLOSE APP with their NEW tags, no keys.
        Shot("$g-settings-hotkeys-end", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("HOTKEYS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("THROW BALL").performScrollTo()
        },
        Shot("$g-settings-buttons", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("GAME BUTTONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // Off: the binds greyed out.
        Shot("$g-settings-hotkeys-off", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("HOTKEYS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("ON").performClick()
        },
        // A hotkey waiting for keys (the game's screen asks for them): SELECT held, R1 on its way - CLEAR / CANCEL above.
        Shot("$g-settings-hotkeys-capture", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("HOTKEYS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("LOAD STATE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            pressKeys(android.view.KeyEvent.KEYCODE_BUTTON_SELECT, android.view.KeyEvent.KEYCODE_BUTTON_R1)
        },
        // A GBA button waiting for its button: CANCEL alone (A always keeps a key).
        Shot("$g-settings-buttons-capture", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("GAME BUTTONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("GBA A").performSemanticsAction(SemanticsActions.OnClick)
        },
        // X is SAVE STATE's: binding it to LOAD STATE asks first.
        Shot("$g-settings-hotkeys-clash", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("HOTKEYS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("LOAD STATE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            pressKeys(android.view.KeyEvent.KEYCODE_BUTTON_X, release = true)
            onAllNodesWithText("KEY IN USE").onFirst().assertExists()
        },
        // CLOSE GAME / RESTART GAME end the scrolling list.
        Shot("$g-settings-bottom", bw, bh, bd, companion("SETTINGS")) { onNodeWithText("CLOSE COMPANION").performScrollTo() },
        Shot("$g-settings-close", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("CLOSE GAME").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // The D-pad onto FF, the first row of FF / SPEED, while MAKEOVER still fills the top: FF / SPEED's group tab lights.
        Shot("$g-settings-group-follow", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("FF").performSemanticsAction(SemanticsActions.RequestFocus)
        },
        // MAKEOVER > FLY ON (a game with FREE FLIGHT: FireRed here), then its pick-list.
        Shot("$g-settings-fly-on", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("FLY ON").performScrollTo()
        },
        Shot("$g-settings-fly-on-pick", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("FLY ON").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // APP > SEND A BUG REPORT on the companion: no typing there, PICTURES OF THE GAME instead.
        Shot("$g-settings-bug-report", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("SEND A BUG REPORT").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
        },
        // The BATTLE page, ONE-TAP MOVES and BATTLE COACH under BATTLE STYLE.
        Shot("$g-settings-companion", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("ONE-TAP MOVES").performScrollTo()
        },
        // GAMEPLAY: WILD ENCOUNTERS, REUSABLE TMS, AUTO-RUN, RUN INDOORS, CHEATS, then WILD ENCOUNTERS flipped OFF and
        // REUSABLE TMS in view (OFF; -Pgame=UNBOUND: ON, greyed).
        Shot("$g-settings-controls", bw, bh, bd, companion("SETTINGS")) {
            openQol()
            onNodeWithText("WILD ENCOUNTERS").performScrollTo()
        },
        Shot("$g-settings-reusable-tms", bw, bh, bd, companion("SETTINGS")) {
            // Scrolled to AUTO-RUN, the row under it: a greyed row (Unbound's, Radical Red's: BUILT_IN) won't scroll to itself here.
            openQol()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("AUTO-RUN")).performScrollTo()
        },
        // NO HMS NEEDED under REUSABLE TMS (OFF), then flipped ON.
        Shot("$g-settings-hm-free", bw, bh, bd, companion("SETTINGS")) {
            openQol()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("NO HMS NEEDED")).performScrollTo()
        },
        // EXP SHARE's pick-list (OFF / SPLIT / FULL EXP, the note on what each does).
        Shot("$g-settings-exp-share", bw, bh, bd, companion("SETTINGS")) {
            openQol()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("EXP SHARE")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // EXP SHARE in a game that shares EXP by itself: ON, greyed.
        Shot("$g-settings-exp-share-own", bw, bh, bd, companion("SETTINGS")) {
            expShareByGame = true
            openQol()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("EXP SHARE")).performScrollTo()
        },
        // LEVEL CAP turned on: the row shows the cap now (the preview's LV 14).
        Shot("$g-settings-level-cap", bw, bh, bd, companion("SETTINGS")) {
            openQol()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("LEVEL CAP")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // AUTO REFILL turned on.
        Shot("$g-settings-auto-refill", bw, bh, bd, companion("SETTINGS")) {
            openQol()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("AUTO REFILL")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // FIELD POISON turned off (LOW HP BEEP above it, still the game's).
        Shot("$g-settings-field-poison", bw, bh, bd, companion("SETTINGS")) {
            openQol()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("FIELD POISON")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // BOSS RETRY turned on.
        Shot("$g-settings-boss-retry", bw, bh, bd, companion("SETTINGS")) {
            openQol()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("BOSS RETRY")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // SHINY ALERT turned on: the subtitle counts the hunt (the preview's 312).
        Shot("$g-settings-shiny-alert", bw, bh, bd, companion("SETTINGS")) {
            openQol()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("SHINY ALERT")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-hm-free-on", bw, bh, bd, companion("SETTINGS")) {
            openQol()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("NO HMS NEEDED")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // PLAYER LOOK under REUSABLE TMS, then its tiles (OFF = the player's own hero, then the other games' heroes).
        Shot("$g-settings-player-look", bw, bh, bd, companion("SETTINGS")) {
            openQol()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("RUN INDOORS")).performScrollTo()
        },
        Shot("$g-settings-player-look-pick", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PLAYER LOOK")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // LEVEL UP ALL's pop-ups, one step further each.
        Shot("$g-settings-level-up-who", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("LEVEL UP ALL")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-level-up-target", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("LEVEL UP ALL")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("PARTY AND PC").performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-level-up-pick", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("LEVEL UP ALL")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("PARTY AND PC").performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("PICK A LEVEL").performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-level-up-picked", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("LEVEL UP ALL")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("PARTY ONLY").performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("PICK A LEVEL").performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("DONE").performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-level-up-moves", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("LEVEL UP ALL")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("PARTY AND PC").performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("HIGHEST", substring = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-level-up-confirm", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("LEVEL UP ALL")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("PARTY AND PC").performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("HIGHEST", substring = true).performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("ASK FOR EACH").performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-level-up-ask", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("QUALITY OF LIFE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("LEVEL UP ALL")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("PARTY AND PC").performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("HIGHEST", substring = true).performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("ASK FOR EACH").performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("RAISE").performSemanticsAction(SemanticsActions.OnClick)
        },
        // SHINY ODDS under REUSABLE TMS, then its pick-list, down to 1 IN 1.
        Shot("$g-settings-shiny-odds", bw, bh, bd, companion("SETTINGS")) {
            openQol()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("SHINY ODDS")).performScrollTo()
        },
        Shot("$g-settings-shiny-odds-pick", bw, bh, bd, companion("SETTINGS")) {
            openQol()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("SHINY ODDS")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-wild", bw, bh, bd, companion("SETTINGS")) {
            openQol()
            onNodeWithText("WILD ENCOUNTERS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // DISPLAY OPTIONS: STATUS BAR, SHADERS, OVERLAY.
        Shot("$g-settings-display", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("DISPLAY OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // LIGHT COMPANION's pick-list (AUTO / ON / OFF).
        Shot("$g-settings-light", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("DISPLAY OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("LIGHT COMPANION").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // SPEED OPTIONS: SCENE SPEEDS (BATTLE / TEXT / MENU SPEED...) over FF MODE / FF MUSIC, then BATTLE SPEED's pick-list.
        Shot("$g-settings-scenes", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("SPEED OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-ffsounds", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("SPEED OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("FF SOUNDS").performScrollTo()
        },
        Shot("$g-settings-scenes-battle", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("SPEED OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("BATTLE SPEED").performClick()
        },
        // TWEAKS: the small on / off preferences.
        Shot("$g-settings-tweaks", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("TWEAKS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // SHADERS: its page (FILTER, GBA COLORS), then after one FILTER tap (it cycles: NONE -> LCD).
        Shot("$g-settings-shaders", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("DISPLAY OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); onNodeWithText("SHADERS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-shaders-filter", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("DISPLAY OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); onNodeWithText("SHADERS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("FILTER").performClick()
        },
        // OVERLAY: its pick-list (NONE, the built-in frames, an import).
        Shot("$g-settings-overlay", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("DISPLAY OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); onNodeWithText("OVERLAY").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("$g-settings-cheats", bw, bh, bd, companion("SETTINGS")) { onNodeWithText("CHEATS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        Shot("$g-settings-tabs", bw, bh, bd, companion("SETTINGS")) { onNodeWithText("TAB BAR").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        Shot("$g-settings-tabs-states", bw, bh, bd, companion("SETTINGS")) {
            onNodeWithText("TAB BAR").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("STATES").performSemanticsAction(SemanticsActions.OnClick)
        },
        *dexShots(game, live, bw, bh, bd).toTypedArray(),
        *dexFormShots(game, bw, bh, bd).toTypedArray(),
        *gbDexShots(game, bw, bh, bd).toTypedArray(),
        Shot("$g-guide", bw, bh, bd, companion("GUIDE") { live?.invoke(snapshot()) ?: snapshot() }),
        // HERE in a town (guideTown), with the save's flags.
        Shot("$g-guide-town", bw, bh, bd, companion("GUIDE") {
            val s = live?.invoke(snapshot()) ?: snapshot()
            val (group, num, sec) = guideTown(game)
            s.copy(mapGroup = group, mapNum = num, regionMapSectionId = sec, location = lookupLocation(sec))
        }),
        // The same, scrolled down to PEOPLE / ITEMS (the harness can't scroll a lazy list by touch).
        // Lazarus also to its end: the other time of day's section (AT NIGHT / BY DAY, -Phour).
        *(if (game == GameKind.LAZARUS) listOf(7, 14, 40) else listOf(7, 14)).map { first ->
            Shot("$g-guide-town-$first", bw, bh, bd, {
                val s = (live?.invoke(snapshot()) ?: snapshot()).let {
                    val (group, num, sec) = guideTown(game)
                    it.copy(mapGroup = group, mapNum = num, regionMapSectionId = sec, location = lookupLocation(sec))
                }
                val content: @Composable () -> Unit = {
                    com.pokedaisy.app.companion.ui.theme.AppTheme {
                        val ui = androidx.compose.runtime.remember { com.pokedaisy.app.companion.ui.GuideUiState() }
                        val source = com.pokedaisy.app.companion.ui.rememberGuide(s.game, s.pokedex, s.guideTables)
                        if (source != null) com.pokedaisy.app.companion.ui.GuideScreen(source, ui, s)
                        androidx.compose.runtime.LaunchedEffect(Unit) {
                            repeat(20) { androidx.compose.runtime.withFrameNanos { } }
                            ui.list.scrollToItem(first)
                        }
                    }
                }
                content
            })
        }.toTypedArray(),
        Shot("$g-guide-where", bw, bh, bd, companion("GUIDE") { live?.invoke(snapshot()) ?: snapshot() }) {
            onNodeWithText("WHERE IS").performClick()
        },
        Shot("$g-guide-where-open", bw, bh, bd, companion("GUIDE") { live?.invoke(snapshot()) ?: snapshot() }) {
            onNodeWithText("WHERE IS").performClick()
            // A row on screen: the list is lazy, and neither performScrollToNode (the
            // manual clock never idles) nor touch swipes work in this harness.
            onNodeWithText("RUNNING SHOES").performClick()
            onNodeWithText("RUNNING SHOES").performClick()
        },
        Shot("$g-guide-boss", bw, bh, bd, companion("GUIDE") { live?.invoke(snapshot()) ?: snapshot() }) {
            if (live != null) onNodeWithText("NEXT BOSS").performClick() // a live page: -Prom only
        },
        // NEXT BOSS's coach (BossCoach) over invented creatures: WHO TO BRING and WATCH FOR as the page draws them, every
        // entry's hint and answer open on the first two (a live boss page needs -Prom and a save that reads its PC).
        Shot("$g-guide-coach", bw, bh, bd, {
            val plan = previewCoachPlan()
            val guide = com.pokedaisy.app.companion.data.GameGuide(
                pages = listOf(com.pokedaisy.app.companion.data.GuidePage("NEXT BOSS", com.pokedaisy.app.companion.ui.coachSections(plan))),
                verified = false,
            )
            val content: @Composable () -> Unit = {
                com.pokedaisy.app.companion.ui.theme.AppTheme {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF2C7868))) {
                        com.pokedaisy.app.companion.ui.GameBackdrop(com.pokedaisy.app.companion.data.activeGame)
                        com.pokedaisy.app.companion.ui.GuideScreen(
                            com.pokedaisy.app.companion.ui.GuideSource(guide, null, null, null),
                            com.pokedaisy.app.companion.ui.GuideUiState().apply { page = "NEXT BOSS" }, snapshot(), androidx.compose.ui.Modifier.padding(12.dp),
                        )
                    }
                }
            }
            content
        }) {
            onNodeWithText("DRIPLET").performClick(); onNodeWithText("DRIPLET").performClick()
            onNodeWithText("EMBERPUP").performClick()
        },
        // A game kit's own GUIDE (KitGuideText, since 1.7.2), from an invented guide.txt; and the notice before it.
        Shot("$g-guide-kit", bw, bh, bd, {
            val pages = com.pokedaisy.app.companion.kits.KitGuideText.read(KIT_GUIDE)
            val guide = com.pokedaisy.app.companion.data.OwnGuide(pages, emptyList(), keep = false).over(null)
            val content: @Composable () -> Unit = {
                com.pokedaisy.app.companion.ui.theme.AppTheme {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF2C7868))) {
                        com.pokedaisy.app.companion.ui.GuideScreen(
                            com.pokedaisy.app.companion.ui.GuideSource(guide, null, null, com.pokedaisy.app.companion.data.GuideId.KIT),
                            com.pokedaisy.app.companion.ui.GuideUiState().apply { page = "WHERE IS" }, snapshot(), androidx.compose.ui.Modifier.padding(12.dp),
                        )
                    }
                }
            }
            content
        }) {
            onNodeWithText("The lantern").performClick(); onNodeWithText("The lantern").performClick()
        },
        Shot("$g-guide-kit-notice", bw, bh, bd, {
            val content: @Composable () -> Unit = {
                com.pokedaisy.app.companion.ui.theme.AppTheme {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF2C7868))) {
                        com.pokedaisy.app.companion.ui.GuideNotice(verified = false, onAccept = {}, onBack = {}, kitAuthor = "Marigold")
                    }
                }
            }
            content
        }),
        Shot("$g-guide-all-bosses", bw, bh, bd, companion("GUIDE") { live?.invoke(snapshot()) ?: snapshot() }) {
            if (live != null) onNodeWithText("ALL BOSSES").performClick() // a live page: -Prom only
        },
        Shot("$g-guide-stuck", bw, bh, bd, companion("GUIDE") { live?.invoke(snapshot()) ?: snapshot() }) {
            onNodeWithText("STUCK?").performClick()
        },
        // EVOLUTIONS: the vanilla table, or the DEX's own evolution reader for a hack's scheme (-Prom: Unbound's CFRU table).
        Shot("$g-guide-evolutions", bw, bh, bd, companion("GUIDE", barTabs = listOf("GUIDE", "PARTY")) { live?.invoke(snapshot()) ?: snapshot() }) {
            onAllNodesWithText("EVOLUTIONS").let { if (it.fetchSemanticsNodes().isNotEmpty()) it[0].performClick() }
        },
        // WILD PIN (WildPins.preview): HERE's GRASS / CAVE rows with a PIN each, the rarest one pinned, and greyed with the
        // NUZLOCKE tracker on. The wild lists need -Prom; the list is scrolled to them.
        *listOf("pin" to 0, "pinned" to 1, "pin-nuzlocke" to 2).map { (name, mode) ->
            Shot("$g-guide-$name", bw, bh, bd, {
                val s = live?.invoke(snapshot()) ?: snapshot()
                val rarest = s.guideTables?.let { com.pokedaisy.app.companion.data.GuideRomSource.encounters(it, s.mapGroup, s.mapNum) }
                    ?.grass?.lastOrNull()?.species ?: 0
                com.pokedaisy.app.companion.WildPins.preview(pinned = if (mode == 1) rarest else 0, nuzlocke = mode == 2)
                val content: @Composable () -> Unit = {
                    com.pokedaisy.app.companion.ui.theme.AppTheme {
                        val ui = androidx.compose.runtime.remember { com.pokedaisy.app.companion.ui.GuideUiState() }
                        val source = com.pokedaisy.app.companion.ui.rememberGuide(s.game, s.pokedex, s.guideTables)
                        if (source != null) com.pokedaisy.app.companion.ui.GuideScreen(source, ui, s)
                        androidx.compose.runtime.LaunchedEffect(Unit) {
                            repeat(20) { androidx.compose.runtime.withFrameNanos { } }
                            ui.list.scrollToItem(1)
                        }
                    }
                }
                content
            })
        }.toTypedArray(),
        // The HUD's WILD (WildPins.preview): its panel with a PIN on every grass, surfing and rod row, one pinned (a grass
        // one, then a fishing one: both rods' rows), NUZLOCKE greyed (its reason once); and the WILD button wearing the pin.
        *listOf("pin" to 0, "pinned" to 1, "pin-nuzlocke" to 2, "pinned-button" to 3, "pinned-rod" to 4, "dock" to 5, "not-caught" to 6).map { (name, mode) ->
            Shot("hud-wild-$name", tw, th, td, {
                // NOT CAUGHT (WildUncaughtOnly): the caught ones left out.
                com.pokedaisy.app.companion.ui.WildUncaughtOnly.on = mode == 6
                val wild = listOf(
                    com.pokedaisy.app.companion.ui.HudWild("GRASS / CAVE", 16, 2, 4, 45, seen = true, caught = true),
                    com.pokedaisy.app.companion.ui.HudWild("GRASS / CAVE", 19, 2, 4, 45, seen = true, caught = false),
                    com.pokedaisy.app.companion.ui.HudWild("GRASS / CAVE", 63, 5, 5, 10, seen = false, caught = false),
                    com.pokedaisy.app.companion.ui.HudWild("SURFING", 72, 5, 30, 100, seen = true, caught = false),
                    com.pokedaisy.app.companion.ui.HudWild("OLD ROD", 129, 5, 5, 100, seen = true, caught = true),
                    com.pokedaisy.app.companion.ui.HudWild("SUPER ROD", 129, 25, 30, 60, seen = true, caught = true),
                    com.pokedaisy.app.companion.ui.HudWild("SUPER ROD", 130, 25, 30, 40, seen = false, caught = false),
                )
                com.pokedaisy.app.companion.WildPins.preview(
                    pinned = when (mode) { 1, 3 -> 19; 4 -> 129; else -> 0 }, nuzlocke = mode == 2,
                    method = if (mode == 4) com.pokedaisy.app.companion.data.WildPin.Method.FISHING else com.pokedaisy.app.companion.data.WildPin.Method.LAND,
                )
                val s = snapshot()
                val content: @Composable () -> Unit = {
                    com.pokedaisy.app.companion.ui.theme.AppTheme {
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF3A6A48)),
                        ) {
                            com.pokedaisy.app.companion.ui.FieldHud(
                                s, shown = true,
                                // DOCK: WILD opens at the picture's left (not in the middle, over the player; the right is the minimap's).
                                if (mode == 5) com.pokedaisy.app.companion.FieldHudStyle(layout = com.pokedaisy.app.companion.FieldHudLayout.DOCK)
                                else com.pokedaisy.app.companion.FieldHudStyle(), wild = wild,
                                initialPanel = if (mode == 3) null else com.pokedaisy.app.companion.ui.FieldHudPanel.WILD,
                            )
                        }
                    }
                }
                content
            })
        }.toTypedArray(),
        // HUD > SHOW > HEAL on: the HEAL button by PC, then its YES / NO.
        *listOf("hud-heal" to false, "hud-heal-ask" to true).map { (name, ask) ->
            Shot(name, tw, th, td, {
                com.pokedaisy.app.companion.ui.WildUncaughtOnly.on = false
                val s = snapshot()
                val content: @Composable () -> Unit = {
                    com.pokedaisy.app.companion.ui.theme.AppTheme {
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF3A6A48)),
                        ) {
                            com.pokedaisy.app.companion.ui.FieldHud(
                                // HEAL is off until turned on (FieldHudStyle's default): on here.
                                s, shown = true, com.pokedaisy.app.companion.FieldHudStyle(hidden = emptySet()), itemUse = PreviewItemUse(s.party, false, false, false),
                            )
                        }
                    }
                }
                content
            }) {
                // The HUD is drawn scaled (a mouse click can't be injected there) and measured twice (two HEALs): the first one's click.
                if (ask) onAllNodesWithText("HEAL")[0].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            }
        }.toTypedArray(),
        // HUD > EDIT LAYOUT over a Game Boy game: the party and the buttons really dragged into the black bars, DONE, then the
        // game widened (EXPAND) and the party moved down alone. The checks fail the render.
        *listOf("hud-drag-bars" to 1, "hud-drag-bars-done" to 2, "hud-drag-bars-expand" to 3).map { (name, step) ->
            var style by androidx.compose.runtime.mutableStateOf(com.pokedaisy.app.companion.FieldHudStyle(look = com.pokedaisy.app.companion.FieldHudLook.GLASS))
            var bars by androidx.compose.runtime.mutableStateOf(true)
            fun edit() = com.pokedaisy.app.companion.ui.HudEditor.begin(style) { style = style.withPlaces(it) }
            Shot(name, tw, th, td, {
                val s = snapshot()
                style = com.pokedaisy.app.companion.FieldHudStyle(look = com.pokedaisy.app.companion.FieldHudLook.GLASS); bars = true
                edit()
                val content: @Composable () -> Unit = {
                    com.pokedaisy.app.companion.ui.theme.AppTheme {
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black),
                            contentAlignment = androidx.compose.ui.Alignment.Center,
                        ) {
                            val dens = androidx.compose.ui.platform.LocalDensity.current
                            val gw = with(dens) { (if (bars) 1200 else tw).toDp() }
                            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size(gw, with(dens) { th.toDp() })
                                .background(androidx.compose.ui.graphics.Color(0xFF3A6A48)))
                            com.pokedaisy.app.companion.ui.FieldHud(
                                s, shown = true, style, onOpenCompanion = {}, itemUse = PreviewItemUse(s.party, false, false, false),
                                frame = if (bars) androidx.compose.ui.geometry.Rect(360f, 0f, 1560f, 1080f) else null,
                            )
                        }
                    }
                }
                content
            }) {
                fun drag(from: Offset, to: Offset) {
                    onRoot().performTouchInput {
                        down(from)
                        for (i in 1..12) moveTo(Offset(from.x + (to.x - from.x) * i / 12, from.y + (to.y - from.y) * i / 12))
                        up()
                    }
                    waitForIdle()
                }
                fun place(b: com.pokedaisy.app.companion.HudBlock) = com.pokedaisy.app.companion.ui.HudEditor.places.getValue(b)
                // The buttons first: they start over the party's end.
                drag(Offset(1500f, 1020f), Offset(2100f, 700f))
                val buttons = place(com.pokedaisy.app.companion.HudBlock.BUTTONS)
                check(buttons.fx == 2f && buttons.fy in 0.3f..0.99f) { "buttons at $buttons" }
                drag(Offset(410f, 1010f), Offset(-300f, 560f))
                val party = place(com.pokedaisy.app.companion.HudBlock.PARTY)
                check(party.fx == -1f && party.fy in 0.2f..0.99f) { "party at $party" }
                if (step >= 2) {
                    onNodeWithText("DONE").performSemanticsAction(SemanticsActions.OnClick)
                    waitForIdle()
                    check(style.currentCustom?.places?.get(com.pokedaisy.app.companion.HudBlock.PARTY) == party) { "kept ${style.currentCustom}" }
                }
                if (step == 3) {
                    bars = false
                    edit()
                    waitForIdle()
                    val y = 1080 * 0.5f
                    drag(Offset(60f, y), Offset(60f, y + 120f))
                    val moved = place(com.pokedaisy.app.companion.HudBlock.PARTY)
                    check(moved.fx == -1f && moved.fy > party.fy) { "moved down to $moved from $party" }
                }
            }
        }.toTypedArray(),
        // A PC fan game's HUD (PcGameActivity): the invented PC game's party, Town Map and bag over a 4:3 stand-in for the
        // game's picture, its WILD from the game's own names and icons (HudWild.name / icon), then its panels.
        *listOf("pc-hud" to null, "pc-hud-wild" to com.pokedaisy.app.companion.ui.FieldHudPanel.WILD,
            "pc-hud-map" to com.pokedaisy.app.companion.ui.FieldHudPanel.MAP, "pc-hud-bag" to com.pokedaisy.app.companion.ui.FieldHudPanel.BAG,
        ).map { (name, panel) ->
            Shot(name, tw, th, td, {
                com.pokedaisy.app.companion.ui.InventedCompanion.install()
                val s = com.pokedaisy.app.companion.ui.InventedCompanion.snapshot()
                val party = s.party
                val wild = listOf(
                    com.pokedaisy.app.companion.ui.HudWild("GRASS / CAVE", 1, 3, 5, 40, seen = true, caught = true, name = party.getOrNull(0)?.name, icon = party.getOrNull(0)?.iconAsset),
                    com.pokedaisy.app.companion.ui.HudWild("GRASS / CAVE", 2, 3, 6, 35, seen = true, caught = false, name = party.getOrNull(1)?.name, icon = party.getOrNull(1)?.iconAsset),
                    com.pokedaisy.app.companion.ui.HudWild("GRASS / CAVE", 3, 4, 4, 25, seen = false, caught = false, name = party.getOrNull(2)?.name, icon = party.getOrNull(2)?.iconAsset),
                    com.pokedaisy.app.companion.ui.HudWild("SURFING", 4, 10, 20, 100, seen = true, caught = false, name = party.getOrNull(3)?.name, icon = party.getOrNull(3)?.iconAsset),
                )
                val content: @Composable () -> Unit = {
                    com.pokedaisy.app.companion.ui.theme.AppTheme {
                        androidx.compose.foundation.layout.BoxWithConstraints(
                            androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black),
                        ) {
                            val dens = androidx.compose.ui.platform.LocalDensity.current
                            val w = with(dens) { maxWidth.toPx() }
                            val h = with(dens) { maxHeight.toPx() }
                            val gw = minOf(w, h * 4f / 3f)
                            val frame = androidx.compose.ui.geometry.Rect((w - gw) / 2, 0f, (w + gw) / 2, h)
                            androidx.compose.foundation.layout.Box(
                                androidx.compose.ui.Modifier.padding(start = with(dens) { frame.left.toDp() })
                                    .size(with(dens) { gw.toDp() }, maxHeight).background(androidx.compose.ui.graphics.Color(0xFF3A6A48)),
                            )
                            androidx.compose.runtime.CompositionLocalProvider(
                                com.pokedaisy.app.companion.ui.LocalItemNames provides com.pokedaisy.app.companion.ui.InventedCompanion.itemNames,
                            ) {
                                com.pokedaisy.app.companion.ui.FieldHud(
                                    s, shown = true, com.pokedaisy.app.companion.FieldHudStyle(), frame = frame, wild = wild,
                                    initialPanel = panel, onOpenCompanion = {},
                                )
                            }
                        }
                    }
                }
                content
            })
        }.toTypedArray(),
        // A randomized FireRed / Emerald (RandomizedRetail): TIPS with its RANDOMIZED section, WHERE IS without the gifts and
        // legendaries (Randomized.HIDE). The tables are retail's here; only the guide's lines change.
        *(if (game != GameKind.FIRERED && game != GameKind.EMERALD) emptyArray() else arrayOf(
            Shot("$g-guide-randomized", bw, bh, bd, companion("GUIDE") {
                com.pokedaisy.app.companion.data.randomizedRetail = com.pokedaisy.app.companion.data.HackText(
                    emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(),
                )
                live?.invoke(snapshot()) ?: snapshot()
            }) { onNodeWithText("TIPS").performClick() },
            Shot("$g-guide-randomized-where", bw, bh, bd, companion("GUIDE") {
                com.pokedaisy.app.companion.data.randomizedRetail = com.pokedaisy.app.companion.data.HackText(
                    emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(),
                )
                live?.invoke(snapshot()) ?: snapshot()
            }) { onNodeWithText("WHERE IS").performClick() },
        )),
        // The top screen's status bar over a stand-in for the game (GameStageLayout's layout).
        // DS LAYOUT's pick-list (each layout's miniature), and ONE SCREEN's touch screen floating over a stand-in game.
        Shot("ds-layout-picker", tw, th, td, {
            {
                com.pokedaisy.app.companion.ui.AppBackdrop()
                com.pokedaisy.app.companion.ui.DsLayoutPicker(
                    com.pokedaisy.app.companion.DsLayout.ONE_SCREEN, com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(), {}, {},
                )
            }
        }),
        Shot("ds-touch-window", tw, th, td, {
            {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF58A048)),
                )
                com.pokedaisy.app.companion.ui.DsTouchWindow(open = true, onClose = {}) { modifier ->
                    androidx.compose.foundation.layout.Box(
                        modifier.background(androidx.compose.ui.graphics.Color(0xFF1E6E3A)),
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                    ) {
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.fillMaxSize(0.9f).background(androidx.compose.ui.graphics.Color(0xFFD8F0DC)),
                        )
                    }
                }
            }
        }),
        // TOUCH SCREEN BORDER off.
        Shot("ds-touch-window-no-border", tw, th, td, {
            {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF58A048)),
                )
                com.pokedaisy.app.companion.ui.DsTouchWindow(open = true, onClose = {}, border = false) { modifier ->
                    androidx.compose.foundation.layout.Box(
                        modifier.background(androidx.compose.ui.graphics.Color(0xFF1E6E3A)),
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                    ) {
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.fillMaxSize(0.9f).background(androidx.compose.ui.graphics.Color(0xFFD8F0DC)),
                        )
                    }
                }
            }
        }),
        // A menu transition held (EmulatorEngine.dsHold): the window's last picture shaded, with the dots.
        Shot("ds-touch-window-held", tw, th, td, {
            {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF58A048)),
                )
                com.pokedaisy.app.companion.ui.DsTouchWindow(open = true, onClose = null, held = true) { modifier ->
                    androidx.compose.foundation.layout.Box(
                        modifier.background(androidx.compose.ui.graphics.Color(0xFF1E6E3A)),
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                    ) {
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.fillMaxSize(0.9f).background(androidx.compose.ui.graphics.Color(0xFFD8F0DC)),
                        )
                    }
                }
            }
        }),
        // The window kept up through the black between two touch screens: its loader in it, over the cover (the field greyed).
        Shot("ds-touch-window-loading", tw, th, td, {
            {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF58A048)),
                )
                com.pokedaisy.app.companion.ui.DsShotBackdrop(null, blurred = false, modal = null)
                com.pokedaisy.app.companion.ui.DsTouchWindow(open = true, onClose = null, loading = true, backdrop = false) { modifier ->
                    androidx.compose.foundation.layout.Box(modifier.background(androidx.compose.ui.graphics.Color.Black))
                }
            }
        }),
        // A DS battle on one screen (DsBattleMenu): each game's look over its battle, the commands and the moves.
        *listOf(GameKind.HEARTGOLD, GameKind.SOULSILVER, GameKind.PLATINUM, GameKind.BLACK, GameKind.BLACK2).flatMap { dsGame ->
            listOf(BATTLE_INPUT_ACTION_SELECT to "commands", com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT to "moves").map { (state, what) ->
                Shot("ds-battle-${dsGame.name.lowercase()}-$what", tw, th, td, { { DsBattlePreview(dsGame, state) } })
            }
        }.toTypedArray(),
        Shot("status-bar", tw, th, td, {
            {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    // 1480 px at 2.5: a 3:2 game under a bar about 90 px tall.
                    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.width(592.dp)) {
                        com.pokedaisy.app.companion.ui.GameStatusBar(
                            "FireRed", "Pallet Town", 224300, "14:05", battery = BatteryStatus(82, charging = false),
                        )
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.fillMaxWidth().aspectRatio(1.5f)
                                .background(androidx.compose.ui.graphics.Color(0xFF3A6B3A)),
                        )
                    }
                }
            }
        }),
        Shot("library-list", tw, th, td, activity { LibraryActivity() }),
        // A quick view held and dragged: RECENT carried two places right, past GBA and HACKS (QuickViewPills' onReorder).
        Shot("library-views-dragged", tw, th, td, activity { LibraryActivity() }) {
            onNodeWithText("RECENT", substring = true).performTouchInput {
                down(center)
                advanceEventTime(900)
                repeat(30) { moveBy(androidx.compose.ui.geometry.Offset(14f, 0f)); advanceEventTime(16) }
                up()
            }
        },
        // The quick views (pills over the games): ALL, FAVORITES, RECENT, one per console the library holds and HACKS,
        // each in its colour; the open one striped like the console's cover art.
        Shot("library-views", tw, th, td, activity { platformLibrary(); LibraryActivity() }),
        Shot("library-views-grid", tw, th, td, activity { platformLibrary(); LibraryActivity() }) {
            pickLibraryView("GRID")
        },
        Shot("library-views-favorites", tw, th, td, activity { platformLibrary(com.pokedaisy.app.companion.data.LibraryView.FAVORITES); LibraryActivity() }),
        Shot("library-views-recent", tw, th, td, activity { platformLibrary(com.pokedaisy.app.companion.data.LibraryView.RECENT); LibraryActivity() }),
        Shot("library-views-gb", tw, th, td, activity { platformLibrary(com.pokedaisy.app.companion.data.LibraryView.GB); LibraryActivity() }),
        Shot("library-views-gbc", tw, th, td, activity { platformLibrary(com.pokedaisy.app.companion.data.LibraryView.GBC); LibraryActivity() }),
        Shot("library-views-gba", tw, th, td, activity { platformLibrary(com.pokedaisy.app.companion.data.LibraryView.GBA); LibraryActivity() }),
        Shot("library-views-ds", tw, th, td, activity { platformLibrary(com.pokedaisy.app.companion.data.LibraryView.DS); LibraryActivity() }),
        Shot("library-views-hacks", tw, th, td, activity { platformLibrary(com.pokedaisy.app.companion.data.LibraryView.HACKS); LibraryActivity() }),
        Shot("library-views-randomized", tw, th, td, activity { platformLibrary(com.pokedaisy.app.companion.data.LibraryView.RANDOMIZED); LibraryActivity() }),
        // GAMES / TOOLS / SETTINGS: a rail down the left of a wide screen, a bar along the bottom of an upright one. Each with
        // the games, then TOOLS open.
        // A big game being got ready to start: the library dimmed under the rocking ball.
        Shot("library-loading", tw, th, td, activity { LibraryActivity().apply { preparing = File(android.content.Context().filesDir, "roms/firered-hack.gba") } }) {
            mainClock.advanceTimeBy(1200)
        },
        // The same over the game's own art (ScreenScraper's).
        Shot("library-loading-art", tw, th, td, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); LibraryActivity().apply { preparing = File(c.filesDir, "roms/firered-hack.gba") } }) {
            mainClock.advanceTimeBy(1200)
        },
        Shot("library-loading-phone", 1080, 2400, 2.625f, activity { LibraryActivity().apply { preparing = File(android.content.Context().filesDir, "roms/firered-hack.gba") } }) {
            mainClock.advanceTimeBy(1200)
        },
        Shot("library-tools", tw, th, td, activity { platformLibrary(); LibraryActivity() }) { pickLibraryView("GRID") },
        Shot("library-tools-open", tw, th, td, activity { platformLibrary(); LibraryActivity().apply { toolsOpen = true } }),
        // MENU BAR SIZE COMPACT: the rail's icons alone.
        Shot("library-tools-compact", tw, th, td, activity { platformLibrary(); LibraryActivity().apply { toolsOpen = true } }) {
            com.pokedaisy.app.companion.ui.theme.CustomLook.changeMenuBar(size = com.pokedaisy.app.companion.ui.theme.MenuBarSize.COMPACT)
        },
        Shot("library-tools-phone", 1080, 2400, 2.625f, activity { platformLibrary(); LibraryActivity() }),
        Shot("library-tools-phone-open", 1080, 2400, 2.625f, activity { platformLibrary(); LibraryActivity().apply { toolsOpen = true } }),
        // Jobs that go on whatever page is open, floating at the bottom with the note that the app can still be used.
        Shot("library-background-tasks", tw, th, td, activity { platformLibrary(); LibraryActivity() }) { previewBackgroundTasks() },
        // The linked folders looked through: in the empty library's own window, then floating once there are games.
        Shot("library-looking-empty", 1920, 1080, 2.306f, activity { LibraryActivity().also { previewEmptyLibrary() } }) { previewLooking(empty = true) },
        Shot("library-looking", 1920, 1080, 2.306f, activity { platformLibrary(); LibraryActivity() }) { previewLooking(empty = false) },
        // Games nobody has named yet: each one's console for a cover at once.
        Shot("library-unnamed", 1920, 1080, 2.306f, activity { previewUnnamedLibrary(); LibraryActivity() }),
        Shot("library-background-tasks-phone", 1080, 2400, 2.625f, activity { platformLibrary(); LibraryActivity() }) { previewBackgroundTasks() },
        Shot("settings-background-tasks", tw, th, td, activity { SettingsActivity() }) { previewBackgroundTasks(finished = true) },
        // LINK PLAY's setup list (LinkActivity can't render here): one game picked, ADD A GAME as a button under it.
        Shot("link-slots", tw, th, td, {
            {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                    com.pokedaisy.app.companion.ui.AppBackdrop()
                    val m = com.pokedaisy.app.companion.ui.rememberGbaTextMetrics()
                    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().padding(16.dp)) {
                        com.pokedaisy.app.companion.ui.OptionTitleWindow("LINK PLAY", m, onBack = {})
                        com.pokedaisy.app.companion.ui.OptionListWindow(m, androidx.compose.ui.Modifier.fillMaxWidth()) {
                            com.pokedaisy.app.companion.ui.LinkSlots(listOf("GAME 1" to "Pokémon FireRed"), canAdd = true, m, onPick = {}, onAdd = {})
                        }
                    }
                }
            }
        }),
        Shot("library-views-phone", 1080, 2400, 2.625f, activity { platformLibrary(com.pokedaisy.app.companion.data.LibraryView.GBA); LibraryActivity() }) {
            mainClock.advanceTimeBy(500)   // the open pill scrolled into view
        },
        // A game with no cover art: its kind (CategoryArt), at a list row's size and a grid tile's.
        Shot("library-category-art", 2000, 560, 2.625f, {
            {
                androidx.compose.foundation.layout.Column(
                    androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color(0xFF202020)).padding(12.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                ) {
                    for (size in listOf(44.dp, 120.dp)) {
                        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                            for (c in com.pokedaisy.app.companion.data.RomCategory.entries) {
                                com.pokedaisy.app.companion.ui.CategoryArt(c, androidx.compose.ui.Modifier.size(size))
                            }
                        }
                    }
                }
            }
        }),
        // The dual-screen launcher: the list on the top screen, the selected game's media on the bottom.
        Shot("launcher-main", tw, th, td, launcher()),
        Shot("launcher-main-bar", tw, th, td, launcher(bar = true)),
        Shot("launcher-second", bw, bh, bd, launcher(second = true)),
        // A game with a save: its card (the trainer, the party, the save tools) in the story's place.
        Shot("launcher-second-save", bw, bh, bd, launcher(second = true, save = true)),
        // No games yet: what the second screen is for, how to add some.
        Shot("launcher-empty", tw, th, td, launcher(empty = true, bar = true)),
        Shot("launcher-second-empty", bw, bh, bd, launcher(second = true, empty = true)),
        // A game with no art and no account: the list's own coloured cover.
        Shot("launcher-second-nocover-save", bw, bh, bd, launcher(second = true, media = false, signedIn = false, plain = true, save = true)) { repeat(3) { pressKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN) } },
        Shot("launcher-second-nocover", bw, bh, bd, launcher(second = true, media = false, signedIn = false, plain = true)) { repeat(3) { pressKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN) } },
        // ... and on the wide top screen (SWAP): the card in the story's place.
        Shot("launcher-main-swapped-save", tw, th, td, launcher(swapped = true, save = true)),
        Shot("launcher-second-down", bw, bh, bd, launcher(second = true)) { pressKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN) },
        // Signed out, no media: the cover, the library's facts and how to get the rest.
        // ScreenScraper off (the release): the list alone on the main screen, no second screen and no SWAP.
        Shot("launcher-main-off", tw, th, td, launcher(media = false, signedIn = false)),
        Shot("launcher-menu", tw, th, td, launcher()) { pressKey(android.view.KeyEvent.KEYCODE_BUTTON_B) },
        Shot("launcher-menu-down", tw, th, td, launcher()) {
            pressKey(android.view.KeyEvent.KEYCODE_BUTTON_B)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        },
        // After X: the media on the top screen (its wide layout), the list on the bottom.
        // The quick views and the grid view, as the classic library has them; DOWN moves the cursor a game down.
        Shot("launcher-main-down", tw, th, td, launcher()) { pressKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN) },
        // UP off the top game: the open quick view's pill; RIGHT opens the next view (FAVORITES, then RECENT).
        Shot("launcher-views", tw, th, td, launcher()) { pressKey(android.view.KeyEvent.KEYCODE_DPAD_UP) },
        Shot("launcher-views-right", tw, th, td, launcher()) {
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_UP)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        },
        // UP again: the header's sort button; RIGHT walks the header.
        Shot("launcher-header", tw, th, td, launcher()) {
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_UP)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_UP)
        },
        Shot("launcher-header-right", tw, th, td, launcher()) {
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_UP)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_UP)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        },
        // The rail (as the classic library's): LEFT off the header's first button onto it, DOWN to TOOLS, A opens it in the
        // games' place, RIGHT walks its cards; LEFT off the grid's first column onto the rail too.
        Shot("launcher-rail", tw, th, td, launcher()) {
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_UP)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_UP)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_LEFT)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        },
        Shot("launcher-tools", tw, th, td, launcher()) {
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_UP)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_UP)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_LEFT)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
            pressKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        },
        Shot("launcher-grid-rail", tw, th, td, launcher(grid = true)) { pressKey(android.view.KeyEvent.KEYCODE_DPAD_LEFT) },
        Shot("launcher-grid", tw, th, td, launcher(grid = true)),
        Shot("launcher-grid-down-right", tw, th, td, launcher(grid = true)) {
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        },
        // INFO from the menu, then B: back to the menu, on INFO (not to the games).
        Shot("launcher-menu-info-back", tw, th, td, launcher()) {
            runOnIdle { lastActivity?.onResume() }
            pressKey(android.view.KeyEvent.KEYCODE_BUTTON_B)
            pressKey(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
            pressKey(android.view.KeyEvent.KEYCODE_BUTTON_A)
            pressKey(android.view.KeyEvent.KEYCODE_BUTTON_B)
        },
        Shot("launcher-swapped-main", tw, th, td, launcher(swapped = true)),
        Shot("launcher-swapped-second", bw, bh, bd, launcher(swapped = true, second = true)),
        Shot("launcher-phone-bottom", 1280, 960, bd, launcher(second = true)),
        // Upright: the legend floats over the bar, not on it.
        Shot("launcher-portrait", 1080, 2400, 2.625f, launcher()),
        // The update's one-time ScreenScraper window, over the classic library.
        Shot("library-ss-intro", tw, th, td, activity { Prefs(android.content.Context()).screenScraperAsked = false; withScreenScraper { LibraryActivity() } }),
        // SAVE EDITOR (a game's library menu): the save's party and boxes, then a Pokémon picked, moved and saved.
        Shot("pc-boxes", tw, th, td, pcBoxes()),
        Shot("pc-boxes-selected", tw, th, td, pcBoxes()) { onAllNodesWithText("ABRA")[0].performClick() },
        // A controller's first D-pad press: the orange cursor ring on the selected slot (SaveEditorActivity's FocusStarts).
        Shot("pc-boxes-focus", tw, th, td, pcBoxes(icons = true)) {
            onAllNodesWithText("ABRA")[0].performClick()
            waitForIdle()
            runOnIdle { pcBoxesStarts.focusNewest() }
        },
        Shot("pc-boxes-moving", tw, th, td, pcBoxes()) {
            onAllNodesWithText("ABRA")[0].performClick(); onNodeWithText("MOVE").performClick()
        },
        Shot("pc-boxes-moved", tw, th, td, pcBoxes()) {
            onAllNodesWithText("ABRA")[0].performClick(); onNodeWithText("MOVE").performClick()
            onNodeWithContentDescription("Next box").performClick(); onAllNodesWithText("PIDGEY")[0].performClick()
        },
        // ABRA into the party, in CHARIZARD's place (CHARIZARD to ABRA's box slot).
        Shot("pc-boxes-to-party", tw, th, td, pcBoxes(icons = true)) {
            onAllNodesWithText("ABRA")[0].performClick(); onNodeWithText("MOVE").performClick()
            onAllNodesWithText("CHARIZARD")[0].performClick()
        },
        // The party's last fighter can't go: a notice says why.
        Shot("pc-boxes-save", tw, th, td, pcBoxes()) {
            onAllNodesWithText("ABRA")[0].performClick(); onNodeWithText("MOVE").performClick()
            onAllNodesWithText("EGG")[0].performClick(); onNodeWithText("SAVE").performClick()
        },
        Shot("pc-boxes-phone", 1080, 2400, 2.625f, pcBoxes()) { onAllNodesWithText("TREECKO")[0].performClick() },
        // With the party icons a ROM gives (stand-in dots here: no game art in this repo).
        Shot("pc-boxes-icons", tw, th, td, pcBoxes(icons = true)) { onAllNodesWithText("ABRA")[0].performClick() },
        Shot("pc-boxes-icons-phone", 1080, 2400, 2.625f, pcBoxes(icons = true)),
        // A Pokémon's page: INFO, STATS, MOVES and their pickers.
        Shot("pc-boxes-page", tw, th, td, pcBoxes(icons = true)) {
            onAllNodesWithText("CHARIZARD")[0].performClick(); onNodeWithText("CHANGE").performClick()
        },
        Shot("pc-boxes-page-sprite", tw, th, td, pcBoxes(icons = true, sprites = true)) {
            onAllNodesWithText("CHARIZARD")[0].performClick(); onNodeWithText("CHANGE").performClick()
        },
        Shot("pc-boxes-page-stats", tw, th, td, pcBoxes(icons = true)) {
            onAllNodesWithText("CHARIZARD")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("STATS").performClick()
        },
        Shot("pc-boxes-page-maxiv", tw, th, td, pcBoxes(icons = true)) {
            onAllNodesWithText("CHARIZARD")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("STATS").performClick()
            onNodeWithText("MAX IVs").performClick()
        },
        Shot("pc-boxes-page-moves", tw, th, td, pcBoxes(icons = true)) {
            onAllNodesWithText("CHARIZARD")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("MOVES").performClick()
        },
        Shot("pc-boxes-move", tw, th, td, pcBoxes(icons = true)) {
            onAllNodesWithText("CHARIZARD")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("MOVES").performClick()
            onNodeWithText("WING ATTACK").performClick()
        },
        Shot("pc-boxes-page-nature", tw, th, td, pcBoxes(icons = true)) {
            onAllNodesWithText("CHARIZARD")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("NATURE").performClick()
        },
        Shot("pc-boxes-page-shiny", tw, th, td, pcBoxes(icons = true)) {
            onAllNodesWithText("CHARIZARD")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("SHINY").performClick()
        },
        Shot("pc-boxes-item", tw, th, td, pcBoxes(icons = true)) {
            onAllNodesWithText("CHARIZARD")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("ITEM").performClick()
        },
        Shot("pc-boxes-page-phone", 1080, 2400, 2.625f, pcBoxes(icons = true)) {
            onAllNodesWithText("CHARIZARD")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("STATS").performClick()
        },
        // Box tools.
        Shot("pc-boxes-sort", tw, th, td, pcBoxes(icons = true)) { onNodeWithText("SORT").performClick() },
        Shot("pc-boxes-sorted", tw, th, td, pcBoxes(icons = true)) { onNodeWithText("SORT").performClick(); onNodeWithText("BY LEVEL").performClick() },
        Shot("pc-boxes-rename", tw, th, td, pcBoxes()) { onNodeWithText("RENAME").performClick() },
        Shot("pc-boxes-search", tw, th, td, pcBoxes()) {
            onNodeWithContentDescription("Search the boxes").performClick()
            onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("PI")
        },
        Shot("pc-boxes-release", tw, th, td, pcBoxes()) { onAllNodesWithText("ABRA")[0].performClick(); onNodeWithText("RELEASE").performClick() },
        // A DS save (HeartGold): its POKéMON page and a Pokémon's page.
        Shot("pc-boxes-ds", tw, th, td, pcBoxes(ds = true)) { onAllNodesWithText("MEGANIUM")[0].performClick() },
        Shot("pc-boxes-black", tw, th, td, pcBoxes(black = true)) { onAllNodesWithText("SNIVY")[0].performClick() },
        Shot("pc-boxes-black-page", tw, th, td, pcBoxes(black = true)) {
            onAllNodesWithText("SNIVY")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("STATS").performClick()
        },
        Shot("pc-boxes-black-bag", tw, th, td, pcBoxes(black = true)) { onNodeWithText("BAG").performClick() },
        Shot("pc-boxes-black-trainer", tw, th, td, pcBoxes(black = true)) { onNodeWithText("TRAINER").performClick() },
        Shot("pc-boxes-black-missing", tw, th, td, pcBoxes(black = true)) {
            onNodeWithText("TRAINER").performClick(); onNodeWithText("MISSING").performClick()
        },
        // A Game Boy save: 20 places a box, DVs and stat experience, no nature or ability; Yellow without items or box names.
        Shot("pc-boxes-gb", tw, th, td, pcBoxes(gb = CRYSTAL, icons = true)) { onAllNodesWithText("Lv31")[0].performClick() },
        Shot("pc-boxes-gb-info", tw, th, td, pcBoxes(gb = CRYSTAL, icons = true, sprites = true)) { onAllNodesWithText("Lv31")[0].performClick(); onNodeWithText("CHANGE").performClick() },
        Shot("pc-boxes-gb-stats", tw, th, td, pcBoxes(gb = CRYSTAL)) { onAllNodesWithText("Lv31")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("STATS").performClick() },
        Shot("pc-boxes-gb-bag", tw, th, td, pcBoxes(gb = CRYSTAL)) { onNodeWithText("BAG").performClick() },
        Shot("pc-boxes-gb-trainer", tw, th, td, pcBoxes(gb = CRYSTAL)) { onNodeWithText("TRAINER").performClick() },
        Shot("pc-boxes-gb-yellow", tw, th, td, pcBoxes(gb = YELLOW, icons = true)) { onAllNodesWithText("Lv31")[0].performClick() },
        Shot("pc-boxes-gb-yellow-stats", tw, th, td, pcBoxes(gb = YELLOW)) { onAllNodesWithText("Lv31")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("STATS").performClick() },
        Shot("pc-boxes-gb-yellow-phone", 1080, 2400, 2.625f, pcBoxes(gb = YELLOW, icons = true)) { onAllNodesWithText("Lv31")[0].performClick() },
        Shot("pc-boxes-gb-yellow-save", tw, th, td, pcBoxes(gb = YELLOW, icons = true)) {
            onAllNodesWithText("Lv31")[0].performClick(); onNodeWithText("MOVE").performClick(); onAllNodesWithText("Lv42")[0].performClick(); onNodeWithText("SAVE").performClick()
        },
        Shot("pc-boxes-ds-page", tw, th, td, pcBoxes(ds = true)) {
            onAllNodesWithText("MEGANIUM")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("STATS").performClick()
        },
        Shot("pc-boxes-ds-info", tw, th, td, pcBoxes(ds = true)) {
            onAllNodesWithText("MEGANIUM")[0].performClick(); onNodeWithText("CHANGE").performClick()
        },
        Shot("pc-boxes-ds-item", tw, th, td, pcBoxes(ds = true)) {
            onAllNodesWithText("MEGANIUM")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("ITEM").performClick()
        },
        Shot("pc-boxes-ds-bag", tw, th, td, pcBoxes(ds = true)) { onNodeWithText("BAG").performClick(); onNodeWithText("MEDICINE").performClick() },
        Shot("pc-boxes-ds-bag-add", tw, th, td, pcBoxes(ds = true)) {
            onNodeWithText("BAG").performClick(); onAllNodesWithText("BERRIES")[0].performClick(); mainClock.advanceTimeBy(1000); onNodeWithText("ADD ITEM").performClick()
        },
        Shot("pc-boxes-ds-trainer", tw, th, td, pcBoxes(ds = true)) { onNodeWithText("TRAINER").performClick() },
        // MORE on a Pokémon's page: the text rows and CHECK, and PASTE A SET's question.
        Shot("pc-boxes-ds-more", tw, th, td, pcBoxes(ds = true)) {
            onAllNodesWithText("MEGANIUM")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("MORE").performClick()
        },
        Shot("pc-boxes-ds-more-set", tw, th, td, pcBoxes(ds = true) { pastedSet() }),
        Shot("pc-boxes-ds-more-set-rgds", 640, 480, 1.5f, pcBoxes(ds = true) { pastedSet() }),
        Shot("pc-boxes-ds-more-rgds", 640, 480, 1.5f, pcBoxes(ds = true) { selected = com.pokedaisy.app.companion.data.save.MonRef.Party(0); detail = selected; detailTab = com.pokedaisy.app.companion.ui.PcBoxesState.DetailTab.MORE }),
        Shot("pc-boxes-ds-more-phone", 1080, 2400, 2.625f, pcBoxes(ds = true)) {
            onAllNodesWithText("MEGANIUM")[0].performClick(); onNodeWithText("CHANGE").performClick(); onNodeWithText("MORE").performClick()
        },
        // A DS save's WONDER CARDS, and ADD A CARD's question.
        Shot("pc-boxes-ds-cards", tw, th, td, pcBoxes(ds = true) { withCards(); page = com.pokedaisy.app.companion.ui.PcBoxesState.Page.TRAINER }),
        Shot("pc-boxes-ds-cards-rgds", 640, 480, 1.5f, pcBoxes(ds = true) { withCards(); page = com.pokedaisy.app.companion.ui.PcBoxesState.Page.TRAINER }),
        Shot("pc-boxes-ds-cards-add", tw, th, td, pcBoxes(ds = true) { withCards() }) {
            onNodeWithText("TRAINER").performClick(); onNodeWithText("ADD A CARD").performClick()
        },
        Shot("pc-boxes-ds-trainer-phone", 1080, 2400, 2.625f, pcBoxes(ds = true)) { onNodeWithText("TRAINER").performClick() },
        Shot("pc-boxes-bag", tw, th, td, pcBoxes()) { onNodeWithText("BAG").performClick() },
        Shot("pc-boxes-bag-tm", tw, th, td, pcBoxes()) { onNodeWithText("BAG").performClick(); onNodeWithText("TMs & HMs").performClick() },
        Shot("pc-boxes-bag-amount", tw, th, td, pcBoxes()) { onNodeWithText("BAG").performClick(); onNodeWithText("POTION").performClick() },
        // The amount set: the list shows it at once (it kept the old one until the editor was opened again, Discord 1.6.1).
        Shot("pc-boxes-bag-amount-set", tw, th, td, pcBoxes()) {
            onNodeWithText("BAG").performClick(); onNodeWithText("POTION").performClick(); mainClock.advanceTimeBy(1000)
            onNodeWithText("MAX").performClick(); mainClock.advanceTimeBy(1000); onNodeWithText("OK").performClick()
        },
        Shot("pc-boxes-bag-add", tw, th, td, pcBoxes()) {
            // Taps a moment apart: two quick ones read as a double tap and the second is lost.
            onNodeWithText("BAG").performClick(); onAllNodesWithText("BERRIES")[0].performClick(); mainClock.advanceTimeBy(1000); onNodeWithText("ADD ITEM").performClick()
        },
        Shot("pc-boxes-bag-phone", 1080, 2400, 2.625f, pcBoxes()) { onNodeWithText("BAG").performClick() },
        // TRAINER: money, coins, the Pokédex and the event tickets.
        Shot("pc-boxes-trainer", tw, th, td, pcBoxes()) { onNodeWithText("TRAINER").performClick() },
        Shot("pc-boxes-bag-money", tw, th, td, pcBoxes()) { onNodeWithText("TRAINER").performClick(); onNodeWithText("MONEY").performClick() },
        Shot("pc-boxes-trainer-event", tw, th, td, pcBoxes()) { onNodeWithText("TRAINER").performClick(); onNodeWithText("AURORA TICKET").performClick() },
        Shot("pc-boxes-trainer-got", tw, th, td, pcBoxes()) {
            onNodeWithText("TRAINER").performClick(); onNodeWithText("AURORA TICKET").performClick(); onAllNodesWithText("GET").let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        },
        Shot("pc-boxes-trainer-phone", 1080, 2400, 2.625f, pcBoxes()) { onNodeWithText("TRAINER").performClick() },
        // JOURNEY: the bosses, the Pokémon met once, the Day Care, the one roaming and the Hall of Fame; BRING BACK's question.
        Shot("pc-boxes-journey", tw, th, td, pcBoxes(journey = true, icons = true) { page = com.pokedaisy.app.companion.ui.PcBoxesState.Page.JOURNEY }),
        Shot("pc-boxes-journey-rgds", 640, 480, 1.5f, pcBoxes(journey = true, icons = true) { page = com.pokedaisy.app.companion.ui.PcBoxesState.Page.JOURNEY }),
        Shot("pc-boxes-journey-fame", tw, th, td, pcBoxes(journey = true, icons = true)) {
            onNodeWithText("JOURNEY").performClick(); onNodeWithText("HALL OF FAME").performScrollTo()
            onNodeWithText("WIN 1").performScrollTo()
        },
        Shot("pc-boxes-journey-items", tw, th, td, pcBoxes(journey = true, icons = true) { page = com.pokedaisy.app.companion.ui.PcBoxesState.Page.JOURNEY; pickups = true }),
        Shot("pc-boxes-journey-items-rgds", 640, 480, 1.5f, pcBoxes(journey = true, icons = true) { page = com.pokedaisy.app.companion.ui.PcBoxesState.Page.JOURNEY; pickups = true; pickupsTaken = false }),
        Shot("pc-boxes-journey-items-ask", tw, th, td, pcBoxes(journey = true, icons = true) {
            page = com.pokedaisy.app.companion.ui.PcBoxesState.Page.JOURNEY; pickups = true
            editing = com.pokedaisy.app.companion.ui.PcBoxesState.Editing.PutBack(com.pokedaisy.app.companion.data.save.SaveJourney.pickups(editor)!!.first { it.taken })
        }),
        Shot("pc-boxes-journey-back", tw, th, td, pcBoxes(journey = true, icons = true)) {
            onNodeWithText("JOURNEY").performClick(); onAllNodesWithText("BRING BACK")[1].performScrollTo().performClick()
        },
        // Black 2's MEMORY LINK: linked once, then its question for another trainer's save.
        // LOOK AT A SAVE: before a save, then a save's pages with nothing to change.
        Shot("save-view-pick", tw, th, td, saveViewPick(com.pokedaisy.app.companion.ui.SaveViewPick.Ask(com.pokedaisy.app.companion.i18n.tr("There's no Brilliant Diamond or Shining Pearl save in that folder")))),
        Shot("save-view-found", tw, th, td, saveViewPick(com.pokedaisy.app.companion.ui.SaveViewPick.Found(listOf("Backups/2026-11-02/SaveData.bin", "Backups/2026-12-20/SaveData.bin")))),
        Shot("save-view", tw, th, td, saveView()),
        Shot("save-view-damaged", tw, th, td, saveView(damaged = true)),
        Shot("save-view-mon", tw, th, td, saveView { selected = com.pokedaisy.app.companion.data.save.MonRef.Party(0) }),
        Shot("save-view-info", tw, th, td, saveView { selected = com.pokedaisy.app.companion.data.save.MonRef.Party(0) }) { onNodeWithText("SEE").performClick() },
        Shot("save-view-stats", tw, th, td, saveView { selected = com.pokedaisy.app.companion.data.save.MonRef.Party(0) }) { onNodeWithText("SEE").performClick(); onNodeWithText("STATS").performClick() },
        Shot("save-view-moves", tw, th, td, saveView { selected = pc(0, 2) }) { onNodeWithText("SEE").performClick(); onNodeWithText("MOVES").performClick() },
        Shot("save-view-more", tw, th, td, saveView { selected = com.pokedaisy.app.companion.data.save.MonRef.Party(0) }) { onNodeWithText("SEE").performClick(); onNodeWithText("MORE").performClick() },
        Shot("save-view-bag", tw, th, td, saveView()) { onNodeWithText("BAG").performClick() },
        Shot("save-view-trainer", tw, th, td, saveView()) { onNodeWithText("TRAINER").performClick() },
        Shot("pc-boxes-ds-mon-rgds", 640, 480, 1.5f, pcBoxes(ds = true) { selected = pc(0, 1) }),
        Shot("pc-boxes-ds-none-rgds", 640, 480, 1.5f, pcBoxes(ds = true)),
        Shot("pc-boxes-ds-cards-rgds-end", 640, 480, 1.5f, pcBoxes(ds = true) { withCards(); page = com.pokedaisy.app.companion.ui.PcBoxesState.Page.TRAINER }) { onNodeWithText("Winter party").performScrollTo() },
        Shot("pc-boxes-ds-cards-long", tw, th, td, pcBoxes(ds = true) { withCards(long = true); page = com.pokedaisy.app.companion.ui.PcBoxesState.Page.TRAINER }),
        Shot("pc-boxes-ds-cards-long-rgds", 640, 480, 1.5f, pcBoxes(ds = true) { withCards(long = true); page = com.pokedaisy.app.companion.ui.PcBoxesState.Page.TRAINER }) { onNodeWithText("The long winter", substring = true).performScrollTo() },
        Shot("pc-boxes-trainer-rgds", 640, 480, 1.5f, pcBoxes(journey = true) { page = com.pokedaisy.app.companion.ui.PcBoxesState.Page.TRAINER }),
        Shot("save-view-rgds", 640, 480, 1.5f, saveView { selected = com.pokedaisy.app.companion.data.save.MonRef.Party(0) }),
        Shot("save-view-pick-rgds", 640, 480, 1.5f, saveViewPick(com.pokedaisy.app.companion.ui.SaveViewPick.Ask())),
        Shot("save-view-phone", 1080, 2400, 2.625f, saveView()),
        Shot("pc-boxes-journey-link", tw, th, td, pcBoxes(black2 = true, icons = true)),
        Shot("pc-boxes-journey-link-ask", tw, th, td, pcBoxes(black2 = true, icons = true) {
            val from = com.pokedaisy.app.companion.data.save.SaveMemoryLink.Source.of(linkSourcesDemo().first().open())
            editing = com.pokedaisy.app.companion.ui.PcBoxesState.Editing.Link("Pokémon Black", from, (editor as com.pokedaisy.app.companion.data.save.Gen5SaveEditor).planLink(from))
        }),
        Shot("pc-boxes-journey-link-rgds", 640, 480, 1.5f, pcBoxes(black2 = true, icons = true)),
        Shot("pc-boxes-journey-link-phone", 1080, 2400, 2.625f, pcBoxes(black2 = false, icons = true)),
        Shot("pc-boxes-journey-phone", 1080, 2400, 2.625f, pcBoxes(journey = true, icons = true)) { onNodeWithText("JOURNEY").performClick() },
        // TRADE: two saves side by side; KADABRA sent over (it evolves on arrival), MEW refused (no event), a swap.
        // Picks are set on the state (Emerald's KADABRA is its 4th, MEW its 6th; FireRed's box 1 has slot 22 free).
        Shot("trade", tw, th, td, trade()),
        Shot("trade-send", tw, th, td, trade { selA = pc(0, 21); selB = pc(0, 3) }),
        // TRADE WITH: the other games, the ones of another generation greyed out with why (SaveEditorActivity.pickPartner).
        Shot("trade-with", tw, th, td, {
            val c: @Composable () -> Unit = {
                com.pokedaisy.app.companion.ui.AppBackdrop()
                val games = listOf("Pokémon Emerald" to null, "Pokémon LeafGreen" to null,
                    "Pokémon HeartGold" to "Another generation: PAL PARK moves Pokémon from GBA to DS",
                    "Pokémon Black" to "Another generation: these games can't trade")
                com.pokedaisy.app.companion.ui.OptionSelector(
                    "TRADE WITH", games.indices.toList(), -1, { games[it].first }, com.pokedaisy.app.companion.ui.rememberGbaTextMetrics(),
                    onPick = {}, onDismiss = {}, enabled = { games[it].second == null }, subtitle = { games[it].second },
                )
            }
            c
        }),
        Shot("trade-evolve", tw, th, td, trade { selA = pc(0, 21); selB = pc(0, 3) }) { onNodeWithText("SEND").performClick() },
        Shot("trade-evolved", tw, th, td, trade { selA = pc(0, 21); selB = pc(0, 3) }) {
            onNodeWithText("SEND").performClick(); onNodeWithText("EVOLVE").performClick()
        },
        // Two Game Boy saves: the Time Capsule takes a Kanto Pokémon, not an egg.
        Shot("trade-gb", tw, th, td, trade(gb = true) { selA = pc(0, 8); selB = com.pokedaisy.app.companion.data.save.MonRef.Party(5) }),
        Shot("trade-gb-refused", tw, th, td, trade(gb = true) { selA = pc(0, 19); selB = com.pokedaisy.app.companion.data.save.MonRef.Party(3) }),
        Shot("trade-gb-phone", 1080, 2400, 2.625f, trade(gb = true) { selA = pc(0, 0); selB = pc(0, 0) }),
        Shot("trade-refused", tw, th, td, trade { selA = pc(0, 21); selB = pc(0, 5) }),
        Shot("trade-swap", tw, th, td, trade { selA = pc(0, 0); selB = pc(0, 0) }),
        // From FireRed's party to the end of Emerald's.
        Shot("trade-party", tw, th, td, trade { selA = com.pokedaisy.app.companion.data.save.MonRef.Party(1); selB = com.pokedaisy.app.companion.data.save.MonRef.Party(2) }),
        Shot("trade-phone", 1080, 2400, 2.625f, trade { selA = pc(0, 0); selB = pc(0, 0) }),
        // TRADE AND BACK: Emerald's KADABRA picked alone (FireRed would evolve it), its confirm, and back home as ALAKAZAM.
        Shot("trade-back", tw, th, td, trade { selB = pc(0, 3) }),
        Shot("trade-back-confirm", tw, th, td, trade { selB = pc(0, 3) }) { onNodeWithText("TRADE AND BACK").performClick() },
        Shot("trade-back-done", tw, th, td, trade { selB = pc(0, 3); tradeBack() }),
        // POKé TRANSFER: HeartGold's PC into Black's, six picked and sent; Black without its National Pokédex.
        Shot("poke-transfer", tw, th, td, transfer()),
        Shot("poke-transfer-picked", tw, th, td, transfer { (2 until 8).forEach { toggle(com.pokedaisy.app.companion.data.save.BoxSlot(0, it)) } }),
        Shot("poke-transfer-sent", tw, th, td, transfer { (2 until 8).forEach { toggle(com.pokedaisy.app.companion.data.save.BoxSlot(0, it)) }; transfer() }),
        Shot("poke-transfer-phone", 1080, 2400, 2.625f, transfer { (2 until 6).forEach { toggle(com.pokedaisy.app.companion.data.save.BoxSlot(0, it)) } }),
        // COLLECTION: the three made-up saves' Pokémon in one list; by level, one game, a search; a Pokémon's choices.
        // THE VAULT: a game beside it, none yet, empty; one picked, several, what stayed; its windows; a phone and the RG DS.
        Shot("vault", tw, th, td, vault()),
        Shot("vault-empty", tw, th, td, vault(empty = true, game = null)),
        Shot("vault-picked", tw, th, td, vault { tapVault(com.pokedaisy.app.companion.data.save.BoxSlot(0, 0)) }),
        Shot("vault-several", tw, th, td, vault { several = true; wholeBox(vault = true) }),
        Shot("vault-withdrawn", tw, th, td, vault { several = true; wholeBox(vault = true); withdraw() }),
        Shot("vault-deposited", tw, th, td, vault { tapGame(com.pokedaisy.app.companion.data.save.MonRef.Party(0)); deposit() }),
        Shot("vault-gb", tw, th, td, vault(game = "cr") { tapGame(com.pokedaisy.app.companion.data.save.MonRef.Party(0)) }),
        Shot("vault-gb-picked", tw, th, td, vault(game = "ye") { goTo(book.all.last { book.mon(it.first)!!.generation == 2 }.first) }),
        Shot("vault-gb-stays", tw, th, td, vault(game = "em", gameBoy = true) { goTo(book.all.last().first); withdraw() }),
        Shot("vault-gb-rgds", 640, 480, 1.5f, vault(game = "cr") { tapGame(com.pokedaisy.app.companion.data.save.MonRef.Party(0)) }),
        Shot("vault-more", tw, th, td, vault { tapVault(com.pokedaisy.app.companion.data.save.BoxSlot(0, 0)); over = com.pokedaisy.app.companion.ui.VaultState.Over.More }),
        Shot("vault-page", tw, th, td, vault { over = com.pokedaisy.app.companion.ui.VaultState.Over.Page(com.pokedaisy.app.companion.data.save.BoxSlot(0, 0)) }),
        Shot("vault-colour", tw, th, td, vault { over = com.pokedaisy.app.companion.ui.VaultState.Over.BoxColour }),
        Shot("vault-taken-out", tw, th, td, vault { several = true; wholeBox(vault = true); withdraw(); wholeBox(vault = true); release(); over = com.pokedaisy.app.companion.ui.VaultState.Over.TakenOut }),
        Shot("vault-save", tw, th, td, vault { several = true; wholeBox(vault = true); withdraw(); over = com.pokedaisy.app.companion.ui.VaultState.Over.Save }),
        Shot("vault-find", tw, th, td, vault { over = com.pokedaisy.app.companion.ui.VaultState.Over.Find }),
        Shot("vault-sort", tw, th, td, vault { over = com.pokedaisy.app.companion.ui.VaultState.Over.Sort }),
        Shot("vault-sort-how", tw, th, td, vault { askSort(com.pokedaisy.app.companion.data.save.VaultSort.Order.LEVEL) }),
        Shot("vault-sort-dex", tw, th, td, vault { askSort(com.pokedaisy.app.companion.data.save.VaultSort.Order.LIVING_DEX) }),
        Shot("vault-sorted", tw, th, td, vault { sort(com.pokedaisy.app.companion.data.save.VaultSort.Order.LIVING_DEX, box = false) }),
        Shot("vault-living-dex", tw, th, td, vault { openLivingDex() }),
        Shot("vault-living-dex-who", tw, th, td, vault { openLivingDex(); livingDex!!.run { picked = region.numbers.first { dex.has(it) } } }),
        Shot("vault-living-dex-missing", tw, th, td, vault { openLivingDex(); livingDex!!.run { picked = region.numbers.first { !dex.has(it) } } }),
        Shot("vault-living-dex-regions", tw, th, td, vault { openLivingDex(); livingDex!!.pickingRegion = true }),
        Shot("vault-living-dex-phone", 1080, 2400, 2.625f, vault { openLivingDex() }),
        Shot("vault-living-dex-rgds", 640, 480, 1.5f, vault { openLivingDex() }),
        Shot("vault-missing", tw, th, td, vaultProblem(com.pokedaisy.app.companion.ui.VaultProblem.MISSING)),
        Shot("vault-phone", 1080, 2400, 2.625f, vault { tapVault(com.pokedaisy.app.companion.data.save.BoxSlot(0, 0)) }),
        Shot("vault-rgds-party", 640, 480, 1.5f, vault { partyPage = true; tapGame(com.pokedaisy.app.companion.data.save.MonRef.Party(0)) }),
        Shot("vault-duo", 1280, 960, 2f, vault { tapVault(com.pokedaisy.app.companion.data.save.BoxSlot(0, 0)) }),
        Shot("vault-rgds", 640, 480, 1.5f, vault { several = true; wholeBox(vault = true) }),
        Shot("collection", tw, th, td, collection()),
        Shot("collection-level", tw, th, td, collection { sort = com.pokedaisy.app.companion.data.save.SaveCollection.Sort.LEVEL }),
        // VIEW: a grid of sprites (names hidden, then shown) and cards.
        Shot("collection-grid", tw, th, td, collection { view = com.pokedaisy.app.companion.ui.CollectionView.GRID }),
        Shot("collection-grid-names", tw, th, td, collection { view = com.pokedaisy.app.companion.ui.CollectionView.GRID }) { onNodeWithText("NAMES").performClick() },
        Shot("collection-cards", tw, th, td, collection { view = com.pokedaisy.app.companion.ui.CollectionView.CARDS }),
        Shot("collection-search", tw, th, td, collection { query = "tr" }),
        Shot("collection-game", tw, th, td, collection()) { onNodeWithText("ALL GAMES").performClick() },
        Shot("collection-picked", tw, th, td, collection { picked = items.first { it.palParkable } }),
        Shot("collection-vault", tw, th, td, collection(vault = true) { this.game = com.pokedaisy.app.companion.ui.CollectionState.VAULT }),
        Shot("collection-vault-picked", tw, th, td, collection(vault = true) { picked = all.last() }),
        Shot("collection-vault-games", tw, th, td, collection(vault = true) { pickingGame = true }),
        Shot("collection-vault-phone", 1080, 2400, 2.625f, collection(vault = true)),
        Shot("collection-vault-duo", 1280, 960, 2f, collection(vault = true)),
        Shot("collection-phone", 1080, 2400, 2.625f, collection()),
        // PAL PARK: FireRed's PC into HeartGold's, six picked and brought over; the egg refused.
        Shot("pal-park", tw, th, td, palPark()),
        Shot("pal-park-picked", tw, th, td, palPark { (0 until 6).forEach { toggle(com.pokedaisy.app.companion.data.save.BoxSlot(0, it)) } }),
        Shot("pal-park-migrated", tw, th, td, palPark { (0 until 6).forEach { toggle(com.pokedaisy.app.companion.data.save.BoxSlot(0, it)) }; migrate() }),
        Shot("pal-park-refused", tw, th, td, palPark { toggle(com.pokedaisy.app.companion.data.save.BoxSlot(0, 23)) }),
        Shot("pal-park-phone", 1080, 2400, 2.625f, palPark { (0 until 4).forEach { toggle(com.pokedaisy.app.companion.data.save.BoxSlot(0, it)) } }),
        // MISSING: what FireRed's Pokédex lacks, and the made-up Emerald save's Pokémon that could fill it.
        Shot("pc-boxes-missing-button", tw, th, td, pcBoxes(missing = true)) { onNodeWithText("TRAINER").performClick() },
        Shot("pc-boxes-missing", tw, th, td, pcBoxes(missing = true)) { onNodeWithText("TRAINER").performClick(); onNodeWithText("MISSING").performClick() },
        Shot("pc-boxes-missing-can-come", tw, th, td, pcBoxes(missing = true)) {
            onNodeWithText("TRAINER").performClick(); onNodeWithText("MISSING").performClick(); onNodeWithText("IN MY SAVES").performClick()
        },
        Shot("pc-boxes-missing-phone", 1080, 2400, 2.625f, pcBoxes(missing = true)) { onNodeWithText("TRAINER").performClick(); onNodeWithText("MISSING").performClick() },
        Shot("library-expand-intro", tw, th, td, activity(expandIntro = true) { LibraryActivity() }),
        Shot("library-battle-style", tw, th, td, activity(battleStyleIntro = true) { LibraryActivity() }),
        // CUSTOMIZE's one-time ask after the update (Thor, RG DS, a phone upright; the second ask, without LATER).
        Shot("library-customize-intro", tw, th, td, activity(customizeIntro = com.pokedaisy.app.companion.FirstLook.ASK_DUE) { LibraryActivity() }),
        Shot("library-customize-intro-rgds", 640, 480, 1.5f, activity(customizeIntro = com.pokedaisy.app.companion.FirstLook.ASK_DUE) { LibraryActivity() }),
        Shot("library-customize-intro-phone", 1080, 2400, 2.625f, activity(customizeIntro = com.pokedaisy.app.companion.FirstLook.ASK_DUE) { LibraryActivity() }),
        Shot("library-customize-intro-again", tw, th, td, activity(customizeIntro = com.pokedaisy.app.companion.FirstLook.ASK_LATER) { LibraryActivity() }),
        // The modern icons, every one as a tile and as a glyph.
        Shot("modern-icons", 1240, 1080, 2.625f, { { ModernIconSheet() } }),
        // Every pixel icon beside what MODERN draws for it (-Pview=MODERN).
        Shot("pixel-twins", 1240, 1080, 2f, { { PixelTwinSheet() } }),
        // CUSTOMIZE (docs/plans/customize-wizard.md): the wizard on the top screen, its preview on the bottom one (two screens),
        // the two side by side (one screen sideways: the RP6, the RG DS) or stacked (a phone upright), FULL VIEW, the DONE list.
        Shot("customize-view", tw, th, td, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.WIZARD_ONLY, 0)),
        Shot("customize-colors", tw, th, td, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.WIZARD_ONLY, 1)),
        Shot("customize-ingame", tw, th, td, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.WIZARD_ONLY, 2)),
        Shot("customize-text", tw, th, td, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.WIZARD_ONLY, 3)),
        Shot("customize-tabbar", tw, th, td, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.WIZARD_ONLY, 5)),
        Shot("customize-pictures", tw, th, td, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.WIZARD_ONLY, 4)),
        Shot("customize-home", tw, th, td, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.WIZARD_ONLY, 6)),
        Shot("customize-battle", tw, th, td, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.WIZARD_ONLY, 7)),
        Shot("customize-library", tw, th, td, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.WIZARD_ONLY, 8)),
        Shot("customize-done", tw, th, td, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.WIZARD_ONLY, 9) { w ->
            com.pokedaisy.app.companion.ui.theme.DarkMode.set(com.pokedaisy.app.companion.ui.theme.DarkModeSetting.ON)
            com.pokedaisy.app.companion.ui.theme.CustomLook.changeTabBar(place = com.pokedaisy.app.companion.ui.theme.TabBarPlace.LEFT)
        }),
        Shot("customize-bottom", 1240, 1080, 2.625f, customizeBottom(0)),
        // LIBRARY's step: the library itself in small on the preview screen.
        Shot("customize-bottom-library", 1240, 1080, 2.625f, customizeBottom(8)),
        Shot("customize-bottom-tabbar", 1240, 1080, 2.625f, customizeBottom(5) {
            com.pokedaisy.app.companion.ui.theme.CustomLook.changeTabBar(place = com.pokedaisy.app.companion.ui.theme.TabBarPlace.TOP)
        }),
        Shot("customize-side", 1920, 1080, 2.625f, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.SIDE, 1)),
        Shot("customize-side-tabbar", 1920, 1080, 2.625f, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.SIDE, 5)),
        Shot("customize-side-home", 1920, 1080, 2.625f, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.SIDE, 6) { w ->
            w.pick(com.pokedaisy.app.companion.ui.WizardChoices.of(com.pokedaisy.app.companion.ui.WizardStep.HOME, w).first().choices.first { it.label == "MAP" })
        }),
        Shot("customize-side-battle", 1920, 1080, 2.625f, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.SIDE, 7)),
        Shot("customize-side-full", 1920, 1080, 2.625f, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.SIDE, 0) { it.fullPreview = true }),
        // MODERN picked once the screen is up (AppTheme reads VIEW from the store first, which keeps none here): the wizard and the
        // preview change together.
        Shot("customize-side-modern", 1920, 1080, 2.625f, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.SIDE, 5)) {
            runOnIdle { com.pokedaisy.app.companion.ui.theme.AppViews.set(com.pokedaisy.app.companion.ui.theme.AppView.MODERN) }
        },
        Shot("customize-rgds", 640, 480, 1.5f, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.SIDE, 1)),
        Shot("customize-phone", 1080, 2400, 2.625f, customize(com.pokedaisy.app.companion.ui.CustomizeLayout.STACKED, 3)),
        // Picking GEN 5 closes it and saves the choice.
        Shot("library-battle-style-picked", tw, th, td, activity(battleStyleIntro = true) { LibraryActivity() }) {
            onNodeWithText("GEN 5").performClick()
            onAllNodesWithText("NEW: BATTLE STYLE").assertCountEquals(0)
            check(com.pokedaisy.app.Prefs(lastActivity!!).battleStyle == 1) { "GEN 5 wasn't saved" }
        },
        // A phone held upright (a Galaxy S9's 1080x2220 at 3x): the smaller text, the picture over the words, the buttons on screen.
        Shot("library-expand-intro-phone", 1080, 2220, 3f, activity(expandIntro = true) { LibraryActivity() }),
        // WHAT'S NEW after an update (1.3.2's notes): the Thor's top screen, phones both ways, the Duo Lite's and the RG DS's
        // 4:3 screens, a tablet.
        Shot("library-whats-new", tw, th, td, activity { whatsNewLibrary() }),
        Shot("library-support", tw, th, td, activity { supportLibrary() }),
        Shot("library-support-phone", 1080, 2400, 2.625f, activity { supportLibrary() }),
        Shot("library-support-phone-side", 2400, 1080, 2.625f, activity { supportLibrary() }),
        Shot("library-support-4x3", 1280, 960, 2f, activity { supportLibrary() }),
        Shot("library-support-rgds", 640, 480, 1.5f, activity { supportLibrary() }),
        // The RG DS's 640x480 top screen (r/PokeDaisy, 2026-11-21: the rail, header and rows didn't fit): the short library.
        Shot("library-rgds", 640, 480, 1.5f, activity { platformLibrary(); LibraryActivity() }),
        Shot("library-rgds-grid", 640, 480, 1.5f, activity { platformLibrary(); LibraryActivity() }) {
            pickLibraryView("GRID")
        },
        Shot("library-rgds-tools", 640, 480, 1.5f, activity { platformLibrary(); LibraryActivity().apply { toolsOpen = true } }),
        Shot("launcher-rgds", 640, 480, 1.5f, launcher(media = false, signedIn = false)),
        Shot("launcher-rgds-rail", 640, 480, 1.5f, launcher(media = false, signedIn = false)) { pressKey(android.view.KeyEvent.KEYCODE_DPAD_LEFT) },
        Shot("library-whats-new-phone", 1080, 2400, 2.625f, activity { whatsNewLibrary() }),
        Shot("library-whats-new-phone-side", 2400, 1080, 2.625f, activity { whatsNewLibrary() }),
        Shot("library-whats-new-4x3", 1280, 960, 2f, activity { whatsNewLibrary() }),
        Shot("library-whats-new-rgds", 640, 480, 1.5f, activity { whatsNewLibrary() }),
        Shot("library-whats-new-tablet", 2560, 1600, 2f, activity { whatsNewLibrary() }),
        Shot("settings-phone", 1080, 2220, 3f, activity { SettingsActivity() }),
        // A foldable (it has reported a hinge): FOLD LAYOUT in the SCREEN group.
        Shot("settings-fold", 2176, 1812, 2.625f, activity {
            Prefs(android.content.Context()).foldSeen = true
            Prefs(android.content.Context()).singleScreen = true
            SettingsActivity()
        }) {
            settingRow("FOLD LAYOUT").performScrollTo()
        },
        // HUD > LAYOUT on WINGS where it shows as another layout: the row says why.
        *com.pokedaisy.app.companion.ui.WingsFit.entries.filter { it != com.pokedaisy.app.companion.ui.WingsFit.SHOWN }.map { fit ->
            Shot("settings-hud-wings-${fit.name.lowercase().replace('_', '-')}", tw, th, td, activity {
                Prefs(android.content.Context()).fieldHudStyle = com.pokedaisy.app.companion.FieldHudStyle(layout = com.pokedaisy.app.companion.FieldHudLayout.WINGS)
                com.pokedaisy.app.companion.ui.FieldHudFit.wings = fit
                SettingsActivity()
            }) { onNodeWithText("HUD").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) }
        }.toTypedArray(),
        // TOUCH CONTROLS: the page with its preview, on a phone both ways, and EDIT LAYOUT over the stand-in.
        Shot("settings-touch", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("TOUCH CONTROLS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // TOUCH CONTROLS: VIBRATION on, its STRENGTH row under it.
        Shot("settings-touch-vibration", tw, th, td, activity {
            Prefs(android.content.Context()).touchControlsStyle = com.pokedaisy.app.companion.TouchControlsStyle(vibrate = true)
            SettingsActivity()
        }) { onNodeWithText("TOUCH CONTROLS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); onNodeWithText("STRENGTH").performScrollTo() },
        Shot("settings-touch-phone", 1080, 2400, 2.625f, activity { SettingsActivity() }) {
            onNodeWithText("TOUCH CONTROLS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-touch-phone-side", 2400, 1080, 2.625f, activity { SettingsActivity() }) {
            onNodeWithText("TOUCH CONTROLS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // Upright, the companion under the game and the controls at the bottom of the space left below it.
        // EXPAND + UNDER GAME upright: the controls' own strip along the bottom, the companion above it, the map above that.
        Shot("settings-touch-phone-expand", 1080, 2400, 2.625f, activity {
            Prefs(android.content.Context()).portraitCompanionUnderGame = true
            Prefs(android.content.Context()).gameAspect = com.pokedaisy.app.companion.GameAspect.WIDE
            SettingsActivity()
        }) {
            onNodeWithText("TOUCH CONTROLS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-touch-phone-bottom", 1080, 2400, 2.625f, activity {
            withTouch(com.pokedaisy.app.companion.TouchControlsStyle(position = com.pokedaisy.app.companion.TouchPosition.BOTTOM)) {
                Prefs(android.content.Context()).portraitCompanionUnderGame = true
                SettingsActivity()
            }
        }) {
            onNodeWithText("TOUCH CONTROLS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-touch-edit", 2400, 1080, 2.625f, activity { SettingsActivity() }) {
            onNodeWithText("TOUCH CONTROLS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("EDIT LAYOUT").performScrollTo().performClick()
        },
        Shot("settings-touch-edit-selected", 2400, 1080, 2.625f, activity { SettingsActivity() }) {
            onNodeWithText("TOUCH CONTROLS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("EDIT LAYOUT").performScrollTo().performClick()
            tapTouchButton(2400, 1080, 2.625f, com.pokedaisy.app.companion.TouchControlsStyle(), com.pokedaisy.app.companion.TouchButton.A)
        },
        Shot("settings-touch-edit-phone", 1080, 2400, 2.625f, activity { SettingsActivity() }) {
            onNodeWithText("TOUCH CONTROLS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("EDIT LAYOUT").performScrollTo().performClick()
        },
        // Each preset as the game draws it: a 20:9 phone sideways and upright, a 16:9 one (SIDES falls back to CLASSIC).
        *com.pokedaisy.app.companion.TouchPreset.entries.flatMap { p ->
            val st = com.pokedaisy.app.companion.TouchControlsStyle(preset = p)
            val n = p.name.lowercase()
            listOf(
                Shot("touch-$n-side", 2400, 1080, 2.625f, touchScene(2400, 1080, 2.625f, st)),
                Shot("touch-$n-upright", 1080, 2400, 2.625f, touchScene(1080, 2400, 2.625f, st)),
                Shot("touch-$n-16x9", 1920, 1080, 2.625f, touchScene(1920, 1080, 2.625f, st)),
            )
        }.toTypedArray(),
        Shot("touch-all-extras-side", 2400, 1080, 2.625f, touchScene(2400, 1080, 2.625f, com.pokedaisy.app.companion.TouchControlsStyle(extras = com.pokedaisy.app.companion.TouchButton.extras.toSet()))),
        Shot("touch-all-extras-upright", 1080, 2400, 2.625f, touchScene(1080, 2400, 2.625f, com.pokedaisy.app.companion.TouchControlsStyle(extras = com.pokedaisy.app.companion.TouchButton.extras.toSet()))),
        // LOOK (each in DARK) and COLORS (each in SOLID, PRIMARY in CONSOLE too).
        *com.pokedaisy.app.companion.TouchLook.entries.map { l ->
            Shot("touch-look-${l.name.lowercase()}", 2400, 1080, 2.625f, touchScene(2400, 1080, 2.625f, com.pokedaisy.app.companion.TouchControlsStyle(look = l, opacity = 100)))
        }.toTypedArray(),
        *com.pokedaisy.app.companion.TouchColors.entries.map { c ->
            Shot("touch-colors-${c.name.lowercase()}", 2400, 1080, 2.625f, touchScene(2400, 1080, 2.625f, com.pokedaisy.app.companion.TouchControlsStyle(look = com.pokedaisy.app.companion.TouchLook.SOLID, colors = c, opacity = 100)))
        }.toTypedArray(),
        Shot("touch-console-primary-upright", 1080, 2400, 2.625f, touchScene(1080, 2400, 2.625f, com.pokedaisy.app.companion.TouchControlsStyle(look = com.pokedaisy.app.companion.TouchLook.CONSOLE, colors = com.pokedaisy.app.companion.TouchColors.PRIMARY, opacity = 100))),
        // SKINS: a Delta skin (our own demo) sideways - the game in its screen - and upright (its buttons under the game).
        Shot("touch-skin-side", 2400, 1080, 2.625f, touchScene(2400, 1080, 2.625f, com.pokedaisy.app.companion.TouchControlsStyle(skinGba = DemoSkin.ID), skin = true)),
        Shot("touch-skin-16x9", 1920, 1080, 2.625f, touchScene(1920, 1080, 2.625f, com.pokedaisy.app.companion.TouchControlsStyle(skinGba = DemoSkin.ID), skin = true)),
        Shot("touch-skin-upright", 1080, 2400, 2.625f, touchScene(1080, 2400, 2.625f, com.pokedaisy.app.companion.TouchControlsStyle(skinGba = DemoSkin.ID), skin = true)),
        Shot("settings-touch-skin", 2400, 1080, 2.625f, activity {
            withTouch(com.pokedaisy.app.companion.TouchControlsStyle(skinGba = DemoSkin.ID)) {
                DemoSkin.install(android.content.Context().filesDir)
                SettingsActivity()
            }
        }) {
            onNodeWithText("TOUCH CONTROLS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("SKINS").performScrollTo()
        },
        Shot("settings-touch-skin-pick", 2400, 1080, 2.625f, activity {
            withTouch(com.pokedaisy.app.companion.TouchControlsStyle(skinGba = DemoSkin.ID)) {
                DemoSkin.install(android.content.Context().filesDir)
                SettingsActivity()
            }
        }) {
            onNodeWithText("TOUCH CONTROLS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("GBA SKIN").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("touch-large-upright", 1080, 2400, 2.625f, touchScene(1080, 2400, 2.625f, com.pokedaisy.app.companion.TouchControlsStyle(size = com.pokedaisy.app.companion.TouchSize.HUGE, opacity = 100))),
        // The top screen's SPEED OPTIONS (FF MODE, FF MUSIC) and DISPLAY OPTIONS (STATUS BAR, SHADERS, OVERLAY).
        Shot("settings-speed", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("SPEED OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-hide-battle-menu", tw, th, td, activity { SettingsActivity() }) { onNodeWithText("HIDE BATTLE MENU").performScrollTo() },
        Shot("settings-map-opens-on", tw, th, td, activity { SettingsActivity() }) { onNodeWithText(com.pokedaisy.app.companion.i18n.tr("MAP OPENS ON")).performScrollTo() },
        Shot("settings-map-opens-on-pick", tw, th, td, activity { SettingsActivity() }) { onNodeWithText(com.pokedaisy.app.companion.i18n.tr("MAP OPENS ON")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        Shot("settings-display", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("DISPLAY OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // A ROM imported with "add anyway?": the library tags what the second screen can't read.
        Shot("library-tag-unsupported", tw, th * 2, td, activity {
            val ctx = android.content.Context()
            val hack = File(ctx.filesDir, "roms/firered-hack.gba").absolutePath
            File(ctx.filesDir, "rom-folder-scan.tsv").writeText("$hack\t1\t1700000000000\t0\n")
            LibraryActivity().apply {
                unsupportedRoms = setOf(hack)
                partialRoms = setOf(File(ctx.filesDir, "roms/Pokemon Gaia (v3.2).gba").absolutePath)
            }
        }),
        Shot("library-tag-unsupported-grid", tw, th * 2, td, activity {
            val ctx = android.content.Context()
            val hack = File(ctx.filesDir, "roms/firered-hack.gba").absolutePath
            File(ctx.filesDir, "rom-folder-scan.tsv").writeText("$hack\t1\t1700000000000\t0\n")
            LibraryActivity().apply { unsupportedRoms = setOf(hack) }
        }) {
            pickLibraryView("GRID")
        },
        // A game on the blocked list (BlockedGames): a black BLOCKED tag, in the list and the grid.
        Shot("library-tag-blocked", tw, th * 2, td, activity {
            val ctx = android.content.Context()
            val hack = File(ctx.filesDir, "roms/firered-hack.gba").absolutePath
            File(ctx.filesDir, "rom-folder-scan.tsv").writeText("$hack\t1\t1700000000000\t0\n")
            LibraryActivity().apply { blockedRoms = setOf(hack) }
        }),
        Shot("library-tag-blocked-grid", tw, th * 2, td, activity {
            val ctx = android.content.Context()
            val hack = File(ctx.filesDir, "roms/firered-hack.gba").absolutePath
            File(ctx.filesDir, "rom-folder-scan.tsv").writeText("$hack\t1\t1700000000000\t0\n")
            LibraryActivity().apply { blockedRoms = setOf(hack) }
        }) {
            pickLibraryView("GRID")
        },
        // Games added in the last day (not by setup): a green NEW tag, in the list and the grid; SORT BY,
        // and the library by DATE ADDED (newest first).
        Shot("library-new", tw, th, td, activity { LibraryActivity().also { datedLibrary() } }),
        Shot("library-new-grid", tw, th * 2, td, activity {
            datedLibrary()
            Prefs(android.content.Context()).librarySort = com.pokedaisy.app.LibrarySort.DATE_ADDED.id
            LibraryActivity()
        }) {
            pickLibraryView("GRID")
        },
        Shot("library-sort", tw, th, td, activity { LibraryActivity().also { datedLibrary() } }) {
            onNodeWithContentDescription("Sort").performClick()
        },
        // The same, and a game's menu, a few frames in (rememberMenuIn).
        Shot("library-sort-opening", tw, th, td, activity { LibraryActivity().also { datedLibrary() } }) {
            onNodeWithContentDescription("Sort").performClick()
            repeat(4) { mainClock.advanceTimeByFrame() }
        },
        Shot("library-list-menu-opening", tw, th, td, activity { favoriteLibrary(); LibraryActivity() }) {
            onAllNodesWithContentDescription("ROM options").onFirst().performClick()
            repeat(6) { mainClock.advanceTimeByFrame() }
        },
        // The header's SEARCH: its window, and the list it leaves.
        Shot("library-search", tw, th, td, activity { LibraryActivity().also { datedLibrary() } }) {
            onNodeWithContentDescription("SEARCH").performClick()
        },
        // The header's +: ADD A ROM FILE / ADD A ROMS FOLDER / MANAGE ROMS FOLDERS.
        Shot("library-add-menu", tw, th, td, activity { LibraryActivity() }) {
            onNodeWithContentDescription("Add games").performClick()
        },
        Shot("library-sorted-added", tw, th, td, activity {
            datedLibrary()
            val ctx = android.content.Context()
            Prefs(ctx).librarySort = com.pokedaisy.app.LibrarySort.DATE_ADDED.id
            LibraryActivity()
        }),
        // Favorites first (Radical Red and Emerald starred), in the list and the grid; a long press on a
        // list row opens its menu like a grid tile's (ADD TO / REMOVE FROM FAVORITES on top).
        Shot("library-favorites", tw, th, td, activity { favoriteLibrary(); LibraryActivity() }),
        Shot("library-favorites-grid", tw, th * 2, td, activity { favoriteLibrary(); LibraryActivity() }) {
            pickLibraryView("GRID")
        },
        Shot("library-list-menu", tw, th, td, activity { favoriteLibrary(); LibraryActivity() }) {
            onAllNodesWithText("Pokémon Radical Red")[0].performSemanticsAction(SemanticsActions.OnLongClick)
        },
        // A phone held upright: two columns sharing its width.
        Shot("library-list-menu-phone", 1080, 2400, 2.625f, activity { favoriteLibrary(); LibraryActivity() }) {
            onAllNodesWithText("Pokémon Radical Red")[0].performSemanticsAction(SemanticsActions.OnLongClick)
        },
        // A tap's read still going (INFO, RESTORE BACKUP, SET COVER): the loader's window over the library.
        Shot("library-loading", tw, th, td, activity { favoriteLibrary(); LibraryActivity().apply { working = 1 } }) {
            mainClock.advanceTimeBy(600)
        },
        // GBA SLOT: the GBA games a Gen 4 game would see in the DS's second slot; none; a phone; MODERN.
        Shot("library-gba-slot", tw, th, td, gbaSlotLibrary()),
        Shot("library-gba-slot-none", tw, th, td, gbaSlotLibrary(games = emptyList())),
        Shot("library-gba-slot-phone", 1080, 2400, 2.625f, gbaSlotLibrary()),
        Shot("library-gba-slot-modern", tw, th, td, gbaSlotLibrary(modern = true)),
        // D-pad focus on a row: the orange ring around it, the row's own size and place unchanged.
        Shot("library-list-focus", tw, th, td, activity { favoriteLibrary(); LibraryActivity() }) {
            onAllNodesWithText("Pokémon Radical Red")[0].performSemanticsAction(SemanticsActions.RequestFocus)
        },
        Shot("library-grid-focus", tw, th * 2, td, activity { favoriteLibrary(); LibraryActivity() }) {
            pickLibraryView("GRID")
            mainClock.advanceTimeBy(500)
            onAllNodesWithText("Pokémon Radical Red")[0].performSemanticsAction(SemanticsActions.RequestFocus)
        },
        // A phone held upright (1080x2400 @ 2.625, a Pixel 6): the library before a game opens.
        Shot("library-list-phone", 1080, 2400, 2.625f, activity { LibraryActivity() }),
        Shot("library-grid-phone", 1080, 2400, 2.625f, activity { LibraryActivity() }) {
            pickLibraryView("GRID")
        },
        // The one-time "send crash reports?" ask (CrashReports.shouldAsk).
        Shot("library-crash-ask", tw, th, td, activity { LibraryActivity().apply { crashAsk = true } }),
        // RAOfflineProxy's one-time "use it?" (RaOfflineProxy.shouldAsk: its proxy runs, no choice yet).
        Shot("library-ra-proxy-ask", tw, th, td, activity { LibraryActivity().apply { raProxyAsk = true } }),
        // Settings' APP group, CRASH REPORTS included.
        // Opened: D-pad focus on the first setting, not the search box.
        Shot("settings-home-focus", tw, th, td, activity { SettingsActivity() }),
        Shot("settings-app", tw, th, td, activity { SettingsActivity() }) { settingRow("CRASH REPORTS").performScrollTo() },
        Shot("settings-library-names", tw, th, td, activity { SettingsActivity() }) { settingRow("GAME NAMES").performScrollTo() },
        // SCREEN's DS rows: DS CORE (AUTO), then on DSPERATE with DS RESOLUTION / DS CPU BOOST greyed out.
        Shot("settings-ds-core", tw, th, td, activity { SettingsActivity() }) { settingRow("DS CPU BOOST").performScrollTo() },
        Shot("settings-ds-core-dsperate", tw, th, td, activity {
            Prefs(android.content.Context()).dsCore = com.pokedaisy.app.companion.DsCore.DSPERATE
            SettingsActivity()
        }) { settingRow("DS CPU BOOST").performScrollTo() },
        // DS 60 FPS on
        Shot("settings-ds-smooth", tw, th, td, activity {
            Prefs(android.content.Context()).dsSmooth = true
            SettingsActivity()
        }) { settingRow("DS 60 FPS").performScrollTo() },
        // BATTLE ZOOM at 1.5x, and its pick-list
        Shot("settings-battle-zoom", tw, th, td, activity {
            Prefs(android.content.Context()).battleZoom = 150
            SettingsActivity()
        }) { onNodeWithText("BATTLE ZOOM").performScrollTo() },
        Shot("settings-battle-zoom-pick", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("BATTLE ZOOM").performScrollTo().performClick()
        },
        Shot("library-grid", tw, th, td, activity { LibraryActivity() }) {
            pickLibraryView("GRID")
        },
        // R3's sizes (LibrarySizes): the grid 7 across, the list a size up and a size down, SPOTLIGHT 4 across.
        Shot("library-grid-r3", tw, th, td, activity { Prefs(android.content.Context()).librarySizes = "1:2"; LibraryActivity() }) {
            pickLibraryView("GRID")
        },
        Shot("library-list-r3", tw, th, td, activity { Prefs(android.content.Context()).librarySizes = "0:1"; LibraryActivity() }),
        Shot("library-list-r3-small", tw, th, td, activity { Prefs(android.content.Context()).librarySizes = "0:-1"; LibraryActivity() }),
        Shot("library-spotlight-r3", tw, th, td, activity { platformLibrary(); Prefs(android.content.Context()).librarySizes = "4:-1"; LibraryActivity() }) {
            pickLibraryView("SPOTLIGHT"); mainClock.advanceTimeBy(800)
        },
        // Long-pressing a library tile opens its options. Taller than the screen so the first row of tiles is whole.
        Shot("library-grid-menu", tw, th * 2, td, activity { LibraryActivity() }) {
            pickLibraryView("GRID")
            mainClock.advanceTimeBy(500) // lay the grid out before looking for its tiles
            onAllNodesWithText("Pokémon Emerald")[0].performSemanticsAction(SemanticsActions.OnLongClick)
        },
        // INFO on a game (hashes and all), and LOAD SAVE's confirm over a game that has a save.
        Shot("library-info", tw, th, td, activity {
            LibraryActivity().apply {
                val ctx = android.content.Context()
                gameInfo = com.pokedaisy.app.AndroidGameInfo.read(ctx, Prefs(ctx), File(ctx.filesDir, "roms/firered-hack.gba"), hashes = true)
            }
        }),
        // INFO's WHAT WORKS HERE: a hack (many of them depend), and an official DS game on an iPad.
        *listOf(
            Triple("library-info-supported", "Pokémon Unbound", com.pokedaisy.app.companion.data.SupportDevice.ANDROID),
            Triple("library-info-works", "Pokémon Unbound", com.pokedaisy.app.companion.data.SupportDevice.ANDROID),
            Triple("library-info-works-ios", "Pokémon Platinum", com.pokedaisy.app.companion.data.SupportDevice.IOS),
        ).map { (name, title, device) ->
            Shot(name, tw, th, td, activity {
                LibraryActivity().apply {
                    val ctx = android.content.Context()
                    val info = com.pokedaisy.app.AndroidGameInfo.read(ctx, Prefs(ctx), File(ctx.filesDir, "roms/firered-hack.gba"), hashes = true)
                    gameInfo = com.pokedaisy.app.GameInfo(title, info.sections, works = com.pokedaisy.app.companion.data.Support.whatWorks(title, null, device)!!)
                }
            }) { if (name != "library-info-supported") onNodeWithText("WHAT WORKS HERE", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick) }
        }.toTypedArray(),
        // A ROM the app doesn't know: INFO's PICK A GAME, tapped (every config of its base game, AUTO, NONE OF THESE).
        Shot("library-info-pick", tw, th, td, activity {
            LibraryActivity().apply {
                val ctx = android.content.Context()
                val info = com.pokedaisy.app.AndroidGameInfo.read(ctx, Prefs(ctx), File(ctx.filesDir, "roms/firered-hack.gba"), hashes = true)
                gameInfo = com.pokedaisy.app.GameInfo(
                    info.title, info.sections, supportUrl = "https://example.invalid",
                    gamePick = com.pokedaisy.app.GameInfo.GamePick("0123456789abcdef0123456789abcdef01234567", "BPEE", "SOULGOLD_V1_2"),
                )
            }
        }) {
            onNodeWithText("PICK A GAME").performClick()
        },
        Shot("library-load-save", tw, th, td, activity {
            LibraryActivity().apply {
                val ctx = android.content.Context()
                val pick = saveImports.begin(File(ctx.filesDir, "roms/firered-hack.gba"))!!
                saveImports.ready(pick, ByteArray(131072), "FireRed - Hall of Fame.sav")
            }
        }),
        // The same over a file with half of the save missing: the longest text the window has, on a wide and a small screen.
        *listOf(Triple(tw, th, td), Triple(640, 480, 1.5f)).map { (w, h, d) ->
            Shot(if (w == 640) "library-load-save-half-rgds" else "library-load-save-half", w, h, d, activity {
                LibraryActivity().apply {
                    val ctx = android.content.Context()
                    val pick = saveImports.begin(File(ctx.filesDir, "roms/firered-hack.gba"))!!
                    saveImports.ready(pick, com.pokedaisy.app.companion.SaveImportFlow.Read(ByteArray(131072), half = true), "FireRed - Hall of Fame.sav")
                }
            })
        }.toTypedArray(),
        // RESTORE BACKUP: the named backups over the dated ones, one's page, its name typed, and deleting it.
        Shot("library-backups", tw, th, td, activity { backupsLibrary() }),
        Shot("library-backups-rgds", 640, 480, 1.5f, activity { backupsLibrary() }),
        Shot("library-backups-named", tw, th, td, activity { backupsLibrary() }) { onNodeWithText("Before the last gym", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick) },
        Shot("library-backups-dated", tw, th, td, activity { backupsLibrary() }) {
            onNodeWithText("2026-12-24 08:12  FLASH 128K", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("library-backups-name", tw, th, td, activity { backupsLibrary() }) { onNodeWithText("NAME A NEW BACKUP", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick) },
        Shot("library-backups-delete", tw, th, td, activity { backupsLibrary() }) {
            onNodeWithText("Before the last gym", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick); waitForIdle()
            onNodeWithText("DELETE", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        // The update offer on opening the app, and while its APK downloads.
        Shot("library-update", tw, th, td, activity {
            LibraryActivity().apply { updates.release = fakeRelease() }
        }),
        // An encrypted DS dump's warning before it would start on a white screen.
        Shot("library-encrypted-ds", tw, th, td, activity {
            LibraryActivity().apply { encryptedDs = java.io.File("Pokemon - White Version (USA, Europe) (NDSi Enhanced).nds") }
        }),
        Shot("library-encrypted-ds-rgds", 640, 480, 1.5f, activity {
            LibraryActivity().apply { encryptedDs = java.io.File("game.nds") }
        }),
        Shot("library-update-downloading", tw, th, td, activity {
            LibraryActivity().apply { updates.release = fakeRelease(); updates.progress = 0.45f }
        }),
        // Notes longer than the screen, on the RG DS: the percent and the bar stay over the buttons.
        Shot("library-update-downloading-rgds", 640, 480, 1.5f, activity {
            LibraryActivity().apply {
                updates.release = fakeRelease().let { com.pokedaisy.app.AppUpdater.Release(it.version, "${it.notes}\n\n${it.notes}\n\n${it.notes}", it.apkUrl, it.apkSize, it.pageUrl) }
                updates.progress = 0.45f
            }
        }),
        // Importing a ROM the second screen can't read asks first.
        Shot("library-unsupported", tw, th, td, activity {
            LibraryActivity().apply {
                pendingImport = LibraryActivity.PendingImport(File("import.gba"), "Metroid Fusion.gba", null, play = false)
            }
        }),
        // PATCH A ROM: found and ready, patching, done (a hack the companion may read as its base game), and not found.
        Shot("library-patch-ready", tw, th, td, activity { LibraryActivity().apply { patcher.flow.step = fakePatch("ready") } }),
        Shot("library-patch-ready-phone", 1080, 2400, 2.625f, activity { LibraryActivity().apply { patcher.flow.step = fakePatch("ready") } }),
        Shot("library-patch-patching", tw, th, td, activity { LibraryActivity().apply { patcher.flow.step = fakePatch("patching") } }),
        Shot("library-patch-done", tw, th, td, activity { LibraryActivity().apply { patcher.flow.step = fakePatch("done") } }),
        Shot("library-patch-done-unsupported", tw, th, td, activity { LibraryActivity().apply { patcher.flow.step = fakePatch("unsupported") } }),
        Shot("library-patch-not-found", tw, th, td, activity { LibraryActivity().apply { patcher.flow.step = fakePatch("notfound") } }),
        Shot("library-patch-not-found-unknown", tw, th, td, activity { LibraryActivity().apply { patcher.flow.step = fakePatch("unknown") } }),
        Shot("library-patch-looking", tw, th, td, activity { LibraryActivity().apply { patcher.flow.step = fakePatch("looking") } }),
        // RANDOMIZE's wizard: GAME (all three platforms: the platform, then its games), STYLE, CUSTOM's pages, READY;
        // then randomizing, done, and no game to take.
        Shot("library-randomize-platforms", tw, th, td, activity { LibraryActivity().apply { randomizer.wizard("platforms", null) } }),
        Shot("library-randomize-games", tw, th, td, activity { LibraryActivity().apply { randomizer.wizard("ready", null) } }),
        Shot("library-randomize-style", tw, th, td, activity { LibraryActivity().apply { randomizer.wizard("ready", com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.STYLE) } }),
        Shot("library-randomize-style-phone", 1080, 2400, 2.625f, activity { LibraryActivity().apply { randomizer.wizard("ready", com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.STYLE) } }),
        Shot("library-randomize-pokemon", tw, th, td, activity { LibraryActivity().apply { randomizer.wizard("ready", com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.POKEMON) } }),
        Shot("library-randomize-wild-page", tw, th, td, activity { LibraryActivity().apply { randomizer.wizard("ready", com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.WILD) } }),
        Shot("library-randomize-wild-types", tw, th, td, activity { LibraryActivity().apply { randomizer.wizard("ready", com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.WILD) } }) {
            onNodeWithText("WILD TYPES").performClick()
        },
        Shot("library-randomize-rules", tw, th, td, activity { LibraryActivity().apply { randomizer.wizard("ready", com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.RULES) } }),
        Shot("library-randomize-trainers", tw, th, td, activity { LibraryActivity().apply { randomizer.wizard("ready", com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.TRAINERS) } }),
        Shot("library-randomize-items", tw, th, td, activity { LibraryActivity().apply { randomizer.wizard("ready", com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.ITEMS) } }),
        Shot("library-randomize-extras", tw, th, td, activity { LibraryActivity().apply { randomizer.wizard("ready", com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.EXTRAS) } }),
        Shot("library-randomize-moves", tw, th, td, activity { LibraryActivity().apply { randomizer.wizard("ready", com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.MOVES) } }),
        Shot("library-randomize-ready", tw, th, td, activity { LibraryActivity().apply { randomizer.wizard("ready", com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.READY) } }),
        Shot("library-randomize-ready-phone", 1080, 2400, 2.625f, activity { LibraryActivity().apply { randomizer.wizard("ready", com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.READY) } }),
        Shot("library-randomize-ready-chaos", tw, th, td, activity { LibraryActivity().apply { randomizer.wizard("ready", com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.READY, com.pokedaisy.app.companion.ui.RomRandomizeFlow.Style.CHAOS) } }),
        Shot("library-randomize-making", tw, th, td, activity { LibraryActivity().apply { randomizer.step = fakeRandomize("making") } }),
        Shot("library-randomize-done", tw, th, td, activity { LibraryActivity().apply { randomizer.step = fakeRandomize("done") } }),
        Shot("library-randomize-not-found", tw, th, td, activity { LibraryActivity().apply { randomizer.step = fakeRandomize("notfound") } }),
        Shot("library-patch-failed", tw, th, td, activity { LibraryActivity().apply { patcher.flow.step = fakePatch("failed") } }),
        // An .xdelta patch: its base matched block by block, and the closest ROM named when none fits.
        Shot("library-patch-xdelta-ready", tw, th, td, activity { LibraryActivity().apply { patcher.flow.step = fakePatch("xdelta") } }),
        Shot("library-patch-xdelta-not-found", tw, th, td, activity { LibraryActivity().apply { patcher.flow.step = fakePatch("xdelta-notfound") } }),
        // A 3DS game's TEXTURE PACK window: none yet, one in use, one being unpacked.
        Shot("library-texture-pack-none", tw, th, td, activity { LibraryActivity().apply { texturePack = com.pokedaisy.app.companion.ui.TexturePackView("Daisy Quest 3D", null) } }),
        Shot("library-texture-pack", tw, th, td, activity { LibraryActivity().apply { texturePack = com.pokedaisy.app.companion.ui.TexturePackView("Daisy Quest 3D", 2057, 62L shl 20, "a fan", "1.0.0") } }),
        Shot("library-texture-pack-working", tw, th, td, activity { LibraryActivity().apply { texturePack = com.pokedaisy.app.companion.ui.TexturePackView("Daisy Quest 3D", null, working = 0.4f) } }),
        // REPLACE COVER: a known game's icons, a search's game list, and no API key.
        Shot("library-cover-picker", tw, th, td, activity {
            LibraryActivity().apply { coverPickerFor = File("firered-hack.gba"); coverSourceOverride = FakeCoverSource(known = true) }
        }),
        Shot("library-cover-picker-search", tw, th, td, activity {
            LibraryActivity().apply { coverPickerFor = File("Pokemon Amethyst.gba"); coverSourceOverride = FakeCoverSource(known = false) }
        }),
        // RetroAchievements box art: first, beside SteamGridDB's icons; alone with no SteamGridDB key.
        Shot("library-cover-picker-boxart", tw, th, td, activity {
            LibraryActivity().apply { coverPickerFor = File("firered-hack.gba"); coverSourceOverride = FakeCoverSource(known = true, boxArt = true) }
        }),
        Shot("library-cover-picker-boxart-only", tw, th, td, activity {
            LibraryActivity().apply { coverPickerFor = File("firered-hack.gba"); coverSourceOverride = FakeCoverSource(known = false, boxArt = true, steamGridDb = false) }
        }),
        Shot("library-cover-picker-nokey", tw, th, td, activity {
            LibraryActivity().apply { coverPickerFor = File("firered-hack.gba") }
        }),
        // First-time setup: each step, before and after its folder is picked.
        Shot("setup-welcome", tw, th, td, activity { LibraryActivity().apply { setup = SetupState() } }),
        Shot("setup-welcome-from-settings", tw, th, td, activity { LibraryActivity().apply { setup = SetupState().apply { fromSettings = true } } }),
        // The Retroid Pocket 6, the RG DS and a phone upright.
        Shot("setup-welcome-rp6", 1920, 1080, 2.306f, activity { LibraryActivity().apply { setup = SetupState() } }),
        Shot("setup-languages", 1920, 1080, 2.306f, activity { LibraryActivity().apply { setup = SetupState().apply { pickingLanguage = true } } }),
        Shot("setup-languages-rgds", 640, 480, 1.5f, activity { LibraryActivity().apply { setup = SetupState().apply { pickingLanguage = true } } }),
        Shot("setup-welcome-rgds", 640, 480, 1.5f, activity { LibraryActivity().apply { setup = SetupState() } }),
        Shot("setup-welcome-phone", 1080, 2400, 2.625f, activity { LibraryActivity().apply { setup = SetupState() } }),
        Shot("setup-roms-rp6", 1920, 1080, 2.306f, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.ROMS } } }),
        Shot("setup-roms-rgds", 640, 480, 1.5f, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.ROMS } } }),
        // GAME BUTTONS is longer than its window: it fades out where it scrolls on.
        Shot("setup-buttons-rp6", 1920, 1080, 2.306f, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.BUTTONS; buttons = PREVIEW_BUTTONS } } }),
        Shot("setup-buttons-rgds", 640, 480, 1.5f, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.BUTTONS; buttons = PREVIEW_BUTTONS } } }) {
            onNodeWithText("GBA R").performScrollTo()
        },
        Shot("setup-roms", tw, th, td, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.ROMS } } }),
        Shot("setup-roms-from-settings", tw, th, td, activity { LibraryActivity().apply { setup = SetupState().apply { fromSettings = true; step = SetupState.Step.ROMS } } }),
        Shot("setup-roms-noaccess", tw, th, td, activity { LibraryActivity().apply { setup = SetupState().apply { hasAccess = false; step = SetupState.Step.ROMS } } }),
        Shot("setup-roms-scanning", tw, th, td, activity {
            LibraryActivity().apply {
                setup = SetupState().apply { step = SetupState.Step.ROMS; romsFolders = listOf("/storage/XXXX-XXXX/ROMs/GBA", "/storage/XXXX-XXXX/ROMs/NDS"); scanning = true; checked = 14; toCheck = 41 }
            }
        }),
        Shot("setup-roms-found", tw, th, td, activity {
            LibraryActivity().apply {
                setup = SetupState().apply {
                    step = SetupState.Step.ROMS
                    romsFolders = listOf("/storage/XXXX-XXXX/ROMs/GBA", "/storage/emulated/0/ROMs/GBC")
                    found = listOf("Pokémon FireRed", "Pokémon Emerald", "Pokémon Unbound", "Pokémon Radical Red", "Pokemon Emerald Imperium")
                }
            }
        }),
        Shot("setup-roms-none", tw, th, td, activity {
            LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.ROMS; romsFolders = listOf("/storage/emulated/0/Download"); found = emptyList() } }
        }),
        Shot("setup-saves", tw, th, td, activity {
            LibraryActivity().apply {
                setup = SetupState().apply {
                    step = SetupState.Step.SAVES
                    suggestions = listOf(
                        com.pokedaisy.app.SavesLocation.Suggestion(File("/storage/XXXX-XXXX/RetroArch/saves/mGBA"), 7),
                        com.pokedaisy.app.SavesLocation.Suggestion(File("/storage/emulated/0/ROMs/GBA"), 1),
                    )
                    savesDir = "/storage/XXXX-XXXX/RetroArch/saves/mGBA"
                }
            }
        }),
        Shot("setup-saves-none", tw, th, td, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.SAVES } } }),
        // MAKE IT YOURS: the last step, CUSTOMIZE offered to a new player.
        // With -Paccess=true.
        *(if (System.getProperty("access") != "true") emptyArray() else arrayOf(
            Shot("access-setup", tw, th, td, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.ACCESS } } }),
            Shot("access-setup-rgds", 640, 480, 1.5f, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.ACCESS } } }),
            Shot("access-setup-phone", 1080, 2400, 2.625f, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.ACCESS } } }),
            Shot("access-settings", tw, th, td, activity { SettingsActivity() }) { onNodeWithText("ACCESSIBILITY").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
            Shot("access-colors", tw, th, td, activity { SettingsActivity() }) { onNodeWithText("TEXT COLORS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        )),
        Shot("setup-look-rp6", 1920, 1080, 2.306f, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.LOOK } } }),
        Shot("setup-look-rgds", 640, 480, 1.5f, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.LOOK } } }),
        Shot("setup-look-phone", 1080, 2400, 2.625f, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.LOOK } } }),
        Shot("setup-look", tw, th, td, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.LOOK } } }),
        Shot("setup-buttons", tw, th, td, activity {
            LibraryActivity().apply {
                setup = SetupState().apply {
                    step = SetupState.Step.BUTTONS
                    buttons = PREVIEW_BUTTONS
                }
            }
        }),
        // A row waiting for its button, in place: what to do and CANCEL under it.
        Shot("setup-buttons-capture", tw, th, td, activity {
            LibraryActivity().apply {
                setup = SetupState().apply {
                    step = SetupState.Step.BUTTONS
                    buttons = PREVIEW_BUTTONS
                    capture.start(com.pokedaisy.app.companion.KeyCapture.Request("GBA B", chord = false, onDone = {}))
                }
            }
        }),
        // TURBO A can go back to unbound: CLEAR beside CANCEL.
        Shot("setup-buttons-capture-turbo", tw, th, td, activity {
            LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.BUTTONS; buttons = PREVIEW_BUTTONS } }
        }) { onNodeWithText("GBA TURBO A").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        // A row at the window's bottom edge, tapped: its CANCEL line scrolls up into view.
        Shot("setup-buttons-capture-low", tw, th, td, activity {
            LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.BUTTONS; buttons = PREVIEW_BUTTONS } }
        }) { onNodeWithText("GBA R").performSemanticsAction(SemanticsActions.OnClick) },
        // Over the game while the companion waits for keys: GBA A first, then a hotkey with SELECT held.
        Shot("game-capture-button", th * 3 / 2, th, td, {
            previewCapture = com.pokedaisy.app.companion.KeyCapture().apply {
                start(com.pokedaisy.app.companion.KeyCapture.Request("GBA A", chord = false, onDone = {}))
            }
            val capture = previewCapture
            ({ PreviewGame { com.pokedaisy.app.companion.ui.KeyCapturePopup(capture) } })
        }),
        Shot("game-capture-hotkey", th * 3 / 2, th, td, {
            previewCapture = com.pokedaisy.app.companion.KeyCapture().apply {
                start(com.pokedaisy.app.companion.KeyCapture.Request("SAVE STATE", chord = true, onDone = {}, onClear = {}))
                onKey(android.view.KeyEvent.KEYCODE_BUTTON_SELECT, true)
            }
            val capture = previewCapture
            ({ PreviewGame { com.pokedaisy.app.companion.ui.KeyCapturePopup(capture) } })
        }),
        Shot("setup-media", tw, th, td, activity { withScreenScraper { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.MEDIA } } } }),
        Shot("setup-media-signed-in", tw, th, td, activity {
            withScreenScraper { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.MEDIA; ssLogin = com.pokedaisy.app.ScreenScraperLogin("preview") } } }
        }),
        Shot("settings-screenscraper", tw, th, td, activity { withScreenScraper { SettingsActivity() } }) {
            onNodeWithText("ScreenScraper").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // A password typed, then shown with the eye; and a refused sign-in with the server's own words under it.
        Shot("settings-screenscraper-password", tw, th, td, activity { withScreenScraper { SettingsActivity() } }) {
            runOnIdle { (lastActivity as SettingsActivity).ssLogin.apply { user = "preview"; password = "hunter2" } }
            onNodeWithText("ScreenScraper").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-screenscraper-password-shown", tw, th, td, activity { withScreenScraper { SettingsActivity() } }) {
            runOnIdle { (lastActivity as SettingsActivity).ssLogin.apply { user = "preview"; password = "hunter2" } }
            onNodeWithText("ScreenScraper").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithContentDescription("Show password").performClick()
        },
        Shot("settings-screenscraper-error", tw, th, td, activity { withScreenScraper { SettingsActivity() } }) {
            runOnIdle {
                (lastActivity as SettingsActivity).ssLogin.apply {
                    user = "preview"; password = "hunter2"
                    error = "This build has no ScreenScraper developer access"
                    errorDetail = "ScreenScraper says: Erreur de login : Vérifier vos identifiants développeur !"
                }
            }
            onNodeWithText("ScreenScraper").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("setup-covers", tw, th, td, activity { LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.COVERS } } }),
        // SAVE runs the real sync over the fake library (matches nothing - no network).
        Shot("setup-covers-saved", tw, th, td, activity {
            LibraryActivity().apply { setup = SetupState().apply { step = SetupState.Step.COVERS; apiKey = "preview-key" } }
        }) { onNodeWithText("SAVE").performClick() },
        // The first DS game on one screen: its triggers' tip (TipId.DS_TRIGGERS), at the one-screen card's width (54%) over a
        // stand-in picture.
        Shot("tip-ds-buttons", 1920, 1080, 2.30625f, {
            {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color(0xFF3A5A40), androidx.compose.ui.graphics.Color(0xFF1E2A22)))),
                    contentAlignment = androidx.compose.ui.Alignment.TopCenter,
                ) {
                    com.pokedaisy.app.companion.ui.FeatureTipCard(
                        com.pokedaisy.app.companion.ui.featureTipText(com.pokedaisy.app.companion.TipId.DS_TRIGGERS),
                        androidx.compose.ui.Modifier.padding(top = 24.dp).fillMaxWidth(0.54f),
                        keys = listOf("L2" to "TOUCH SCREEN", "R2" to "NEXT LAYOUT"),
                        left = 0.7f,
                    )
                }
            }
        }),
        // BOSS RETRY's question after a lost trainer battle (BattleRetryAsk), over the game on one screen.
        Shot("ask-battle-retry", 1920, 1080, 2.30625f, {
            {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color(0xFF3A5A40), androidx.compose.ui.graphics.Color(0xFF1E2A22)))),
                    contentAlignment = androidx.compose.ui.Alignment.TopCenter,
                ) {
                    com.pokedaisy.app.companion.ui.FeatureTipCard(
                        com.pokedaisy.app.companion.ui.battleRetryAskText(),
                        androidx.compose.ui.Modifier.padding(top = 24.dp).fillMaxWidth(0.54f),
                        left = 0.7f, badge = "NEW",
                    )
                }
            }
        }),
        // The first scenic FLY's landing: keep it or the classic FLY (FlyStyleAsk), over the game on one screen and on the companion.
        Shot("ask-fly-style", 1920, 1080, 2.30625f, {
            {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color(0xFF3A5A40), androidx.compose.ui.graphics.Color(0xFF1E2A22)))),
                    contentAlignment = androidx.compose.ui.Alignment.TopCenter,
                ) {
                    com.pokedaisy.app.companion.ui.FeatureTipCard(
                        com.pokedaisy.app.companion.ui.flyStyleAskText(),
                        androidx.compose.ui.Modifier.padding(top = 24.dp).fillMaxWidth(0.54f),
                        left = 0.7f, badge = "NEW", noLabel = "USE CLASSIC",
                    )
                }
            }
        }),
        Shot("ask-fly-style-companion", bw, bh, bd, {
            {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF6C8CB0)).padding(16.dp),
                    contentAlignment = androidx.compose.ui.Alignment.TopCenter,
                ) {
                    com.pokedaisy.app.companion.ui.FeatureTipCard(
                        com.pokedaisy.app.companion.ui.flyStyleAskText(), androidx.compose.ui.Modifier.fillMaxWidth(),
                        left = 0.7f, roomy = true, maxWidth = 1200.dp, badge = "NEW", noLabel = "USE CLASSIC",
                    )
                }
            }
        }),
        Shot("settings-home", tw, th, td, activity { SettingsActivity() }),
        // SCREENS > WEB COMPANION with no game running: it says to start one.
        Shot("settings-web-companion", tw, th, td, webCompanion(null, activity { SettingsActivity() }, running = false)) { onNodeWithText("WEB COMPANION").performScrollTo() },
        // The library's SETTINGS tab: its rail (a bar upright) and header over HOME.
        Shot("settings-tab", tw, th, td, activity { SettingsActivity().apply { intent.putExtra(SettingsActivity.EXTRA_TAB, true).putExtra(SettingsActivity.EXTRA_TOOLS_NEW, true) } }),
        // The Thor's top screen is 2.3 dense (369 dpi): the pixel font is wider in dp there, and SETTINGS once cut short.
        Shot("settings-tab-thor", 1920, 1080, 2.30625f, activity { SettingsActivity().apply { intent.putExtra(SettingsActivity.EXTRA_TAB, true) } }),
        Shot("settings-tab-rgds", 640, 480, 1.5f, activity { SettingsActivity().apply { intent.putExtra(SettingsActivity.EXTRA_TAB, true).putExtra(SettingsActivity.EXTRA_TOOLS_NEW, true) } }),
        Shot("settings-tab-phone", 1080, 2400, 2.625f, activity { SettingsActivity().apply { intent.putExtra(SettingsActivity.EXTRA_TAB, true) } }),
        Shot("settings-volume-popup", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("GAME VOLUME").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // CO-OP: its group on the hub, the save list, the invite (and what follows it), PARTNERS, RELAY.
        Shot("settings-coop", tw, th, td, activity { coopSettings(paired = true) }) { onNodeWithText(com.pokedaisy.app.companion.i18n.tr("RELAY ONLY")).performScrollTo() },
        // CO-OP on the companion (SETTINGS > CO-OP): the link connected, retrying, not paired, and the PARTNERS page.
        Shot("companion-coop-connected", bw, bh, bd, companion("SETTINGS", settingsRow = "LINK", coopPairList = listOf(coopPair()),
            coop = com.pokedaisy.app.companion.coop.CoopState.Connected(coopPartner("LEAF", 40404), direct = true))),
        Shot("companion-coop-reconnecting", bw, bh, bd, companion("SETTINGS", settingsRow = "LINK", coopPairList = listOf(coopPair()),
            coop = com.pokedaisy.app.companion.coop.CoopState.Disconnected(coopPartner("LEAF", 40404), com.pokedaisy.app.companion.coop.CoopDropReason.NETWORK, System.currentTimeMillis() + 12_000))),
        Shot("companion-coop-notpaired", bw, bh, bd, companion("SETTINGS", settingsRow = "LINK",
            coop = com.pokedaisy.app.companion.coop.CoopState.Off(com.pokedaisy.app.companion.coop.CoopOffReason.NOT_PAIRED))),
        Shot("companion-coop-partners", bw, bh, bd, companion("SETTINGS", settingsRow = "LINK", coopPairList = listOf(coopPair()),
            coop = com.pokedaisy.app.companion.coop.CoopState.Connected(coopPartner("LEAF", 40404), direct = true))) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PARTNERS")).performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        },
        Shot("companion-coop-lock-can", bw, bh, bd, companion("SETTINGS", settingsRow = "PLAY TOGETHER ONLY", coopPairList = listOf(coopPair()),
            coop = com.pokedaisy.app.companion.coop.CoopState.Connected(coopPartner("LEAF", 40404), direct = true),
            lock = com.pokedaisy.app.companion.coop.lock.CoopLockUi(refusal = null))),
        Shot("companion-coop-lock-refused", bw, bh, bd, companion("SETTINGS", settingsRow = "PLAY TOGETHER ONLY", coopPairList = listOf(coopPair()),
            coop = com.pokedaisy.app.companion.coop.CoopState.Connected(coopPartner("LEAF", 40404), direct = true),
            lock = com.pokedaisy.app.companion.coop.lock.CoopLockUi(refusal = com.pokedaisy.app.companion.coop.lock.LockRefusal.PARTNER_NOT_NEW))),
        Shot("companion-coop-lock-refused-own", bw, bh, bd, companion("SETTINGS", settingsRow = "PLAY TOGETHER ONLY", coopPairList = listOf(coopPair()),
            coop = com.pokedaisy.app.companion.coop.CoopState.Connected(coopPartner("LEAF", 40404), direct = true),
            lock = com.pokedaisy.app.companion.coop.lock.CoopLockUi(refusal = com.pokedaisy.app.companion.coop.lock.LockRefusal.OWN_NOT_NEW))),
        Shot("companion-coop-lock-sent", bw, bh, bd, companion("SETTINGS", settingsRow = "PLAY TOGETHER ONLY", coopPairList = listOf(coopPair()),
            coop = com.pokedaisy.app.companion.coop.CoopState.Connected(coopPartner("LEAF", 40404), direct = true),
            lock = com.pokedaisy.app.companion.coop.lock.CoopLockUi(refusal = null, proposalSent = true))),
        Shot("companion-coop-lock-on", bw, bh, bd, companion("SETTINGS", settingsRow = "PLAY TOGETHER ONLY", coopPairList = listOf(coopPair()),
            coop = com.pokedaisy.app.companion.coop.CoopState.Connected(coopPartner("LEAF", 40404), direct = true),
            lock = com.pokedaisy.app.companion.coop.lock.CoopLockUi(locked = true, refusal = null))),
        Shot("companion-coop-lock-confirm-on", bw, bh, bd, companion("SETTINGS", settingsRow = "PLAY TOGETHER ONLY", coopPairList = listOf(coopPair()),
            coop = com.pokedaisy.app.companion.coop.CoopState.Connected(coopPartner("LEAF", 40404), direct = true),
            lock = com.pokedaisy.app.companion.coop.lock.CoopLockUi(refusal = null))) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PLAY TOGETHER ONLY")).performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        },
        Shot("companion-coop-lock-confirm-off", bw, bh, bd, companion("SETTINGS", settingsRow = "PLAY TOGETHER ONLY", coopPairList = listOf(coopPair()),
            coop = com.pokedaisy.app.companion.coop.CoopState.Connected(coopPartner("LEAF", 40404), direct = true),
            lock = com.pokedaisy.app.companion.coop.lock.CoopLockUi(locked = true, refusal = null))) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PLAY TOGETHER ONLY")).performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        },
        Shot("companion-coop-lock-proposal", bw, bh, bd, companion("SETTINGS", settingsRow = "PLAY TOGETHER ONLY", coopPairList = listOf(coopPair()),
            coop = com.pokedaisy.app.companion.coop.CoopState.Connected(coopPartner("LEAF", 40404), direct = true),
            lock = com.pokedaisy.app.companion.coop.lock.CoopLockUi(refusal = null, partnerProposed = true))) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PLAY TOGETHER ONLY")).performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        },
        Shot("coop-wait-partner", tw, th, td, { { com.pokedaisy.app.companion.ui.CoopWaitOverlay(com.pokedaisy.app.companion.coop.lock.LockWait.Partner, "LEAF") {} } }),
        Shot("coop-wait-story", tw, th, td, { { com.pokedaisy.app.companion.ui.CoopWaitOverlay(com.pokedaisy.app.companion.coop.lock.LockWait.AtStory(3), "LEAF") {} } }),
        Shot("coop-pick-save", tw, th, td, activity { coopSettings(preview = com.pokedaisy.app.companion.ui.CoopPairView(choices = COOP_CHOICES)) }) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PAIR")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("coop-pick-save-none", tw, th, td, activity { coopSettings(preview = com.pokedaisy.app.companion.ui.CoopPairView(choices = emptyList())) }) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PAIR")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // PAIR's panes, a save picked: no relay (rooms say so), a room, JOIN, NEARBY, RELAY ONLY, the lobby down.
        Shot("coop-invite", tw, th, td, activity {
            coopSettings(preview = com.pokedaisy.app.companion.ui.CoopPairView(COOP_CHOICES, COOP_CHOICES[0], coopSteps().getValue("invite"), wifi = "192.168.1.20:47321"))
        }) { onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PAIR")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        Shot("coop-invite-rooms", tw, th, td, activity {
            coopSettings(preview = com.pokedaisy.app.companion.ui.CoopPairView(COOP_CHOICES, COOP_CHOICES[0], coopSteps().getValue("invite"), wifi = "192.168.1.20:47321", rooms = COOP_ROOMS))
        }) { onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PAIR")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        Shot("coop-invite-join", tw, th, td, activity {
            coopSettings(preview = com.pokedaisy.app.companion.ui.CoopPairView(COOP_CHOICES, COOP_CHOICES[0], coopSteps().getValue("invite"), rooms = COOP_ROOMS, joinError = "No open room has that code", tab = com.pokedaisy.app.companion.ui.CoopPairTab.JOIN))
        }) { onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PAIR")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        Shot("coop-invite-nearby", tw, th, td, activity {
            coopSettings(preview = com.pokedaisy.app.companion.ui.CoopPairView(COOP_CHOICES, COOP_CHOICES[0], coopSteps().getValue("invite"), wifi = "192.168.1.20:47321", nearbyError = "That isn't a valid address", tab = com.pokedaisy.app.companion.ui.CoopPairTab.NEARBY))
        }) { onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PAIR")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        Shot("coop-invite-relayonly", tw, th, td, activity {
            coopSettings(relayOnly = true, preview = com.pokedaisy.app.companion.ui.CoopPairView(COOP_CHOICES, COOP_CHOICES[0], coopSteps().getValue("invite"), relayOnly = true, rooms = COOP_ROOMS))
        }) { onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PAIR")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        Shot("coop-invite-rooms-offline", tw, th, td, activity {
            coopSettings(preview = com.pokedaisy.app.companion.ui.CoopPairView(COOP_CHOICES, COOP_CHOICES[0], coopSteps().getValue("invite"), rooms = com.pokedaisy.app.companion.ui.CoopRoomsUi(true, com.pokedaisy.app.companion.coop.CoopLobby.State(rooms = emptyList(), problem = com.pokedaisy.app.companion.coop.CoopLobby.Problem.OFFLINE))))
        }) { onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PAIR")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        *listOf("confirm", "waiting", "paired", "failed-rom", "failed-same-save").map { name ->
            Shot("coop-$name", tw, th, td, activity {
                coopSettings(preview = com.pokedaisy.app.companion.ui.CoopPairView(COOP_CHOICES, COOP_CHOICES[0], coopSteps().getValue(name)))
            }) { onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PAIR")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) }
        }.toTypedArray(),
        Shot("coop-partners", tw, th, td, activity { coopSettings(paired = true) }) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PARTNERS")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("coop-partners-unpair", tw, th, td, activity { coopSettings(paired = true) }) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("PARTNERS")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("LEAF").performClick()
        },
        Shot("coop-relay", tw, th, td, activity { coopSettings(relay = "https://relay.example.com") }) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("RELAY")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // Two games hidden from the library with HIDE: their page, and the library without them.
        Shot("settings-hidden", tw, th, td, activity { withHidden { SettingsActivity() } }) {
            settingRow("HIDDEN GAMES").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("library-hidden", tw, th, td, activity { withHidden { LibraryActivity() } }),
        // GAME KITS: the page, a kit's window, and the notice before the first one is added.
        Shot("settings-game-kits", tw, th, td, activity { withKits { SettingsActivity() } }) {
            onNodeWithText("GAME KITS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-game-kits-kit", tw, th, td, activity { withKits { SettingsActivity() } }) {
            onNodeWithText("GAME KITS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("Emberlight").performClick()
        },
        Shot("settings-game-kits-official", tw, th, td, activity { withKits { SettingsActivity() } }) {
            onNodeWithText("GAME KITS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("Starfall Version").performClick()
        },
        Shot("settings-game-kits-notice", tw, th, td, activity { withKits { SettingsActivity() } }) {
            onNodeWithText("GAME KITS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("ADD A GAME KIT").performClick()
        },
        // ASPECT's picker: the drawn stand-in (no savestates), then a real frame with the status bar.
        Shot("settings-aspect", tw, th, td, activity { SettingsActivity() }) { onNodeWithText("ASPECT").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        Shot("settings-aspect-stretch", tw, th, td, activity { withAspect(com.pokedaisy.app.companion.GameAspect.STRETCH) { SettingsActivity() } }) {
            settingRow("AUTO ZOOM IN").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-aspect-wide", tw, th, td, activity { withAspect(com.pokedaisy.app.companion.GameAspect.WIDE) { SettingsActivity() } }) {
            onNodeWithText("AUTO ZOOM", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("TEXT / SIGNS", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-autozoom-home", tw, th, td, activity { withAspect(com.pokedaisy.app.companion.GameAspect.WIDE) { SettingsActivity() } }) {
            onNodeWithText("AUTO ZOOM", ignoreCase = true).performScrollTo()
        },
        Shot("settings-autozoom-rows", tw, th, td, activity { withAspect(com.pokedaisy.app.companion.GameAspect.WIDE) { SettingsActivity() } }) {
            onNodeWithText("AUTO ZOOM", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-shaders", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("DISPLAY OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); onNodeWithText("SHADERS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-shaders-filter", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("DISPLAY OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); onNodeWithText("SHADERS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("FILTER").performClick()
        },
        Shot("settings-swap", tw, th, td, activity { SettingsActivity() }) { onNodeWithText("SWAP SCREENS").performScrollTo() },
        Shot("settings-companion-button", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("COMPANION BUTTON").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // OVERLAY: its page with one import (DAISY picked), then REMOVE's mode.
        Shot("settings-overlay", tw, th, td, activity { withOverlays { SettingsActivity() } }) {
            onNodeWithText("DISPLAY OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); onNodeWithText("OVERLAY").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-overlay-remove", tw, th, td, activity { withOverlays { SettingsActivity() } }) {
            onNodeWithText("DISPLAY OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); onNodeWithText("OVERLAY").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("REMOVE").performClick()
        },
        // REMOVE's mode > REMOVE ALL: the confirm.
        Shot("settings-overlay-remove-all", tw, th, td, activity { withOverlays { SettingsActivity() } }) {
            onNodeWithText("DISPLAY OPTIONS").performScrollTo().performSemanticsAction(SemanticsActions.OnClick); onNodeWithText("OVERLAY").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("REMOVE").performClick()
            onNodeWithText("REMOVE ALL").performClick()
        },
        // The top screen with each overlay around a stand-in game, placed as EmulatorView places them.
        Shot("overlay-daisy", tw, th, 1f, overlayView(OverlayChoice.BuiltIn(BuiltInFrames.Style.DAISY), tw, th)),
        Shot("overlay-bezel", tw, th, 1f, overlayView(OverlayChoice.BuiltIn(BuiltInFrames.Style.BEZEL), tw, th)),
        Shot("overlay-daisy-gb", tw, th, 1f, overlayView(OverlayChoice.BuiltIn(BuiltInFrames.Style.DAISY), tw, th, gameW = 160, gameH = 144)),
        // A single screen with the companion's panel locked beside the game (half the screen).
        Shot("overlay-daisy-docked", 960, th, 1f, overlayView(OverlayChoice.BuiltIn(BuiltInFrames.Style.DAISY), 960, th)),
        Shot("overlay-daisy-4x3", 1024, 768, 1f, overlayView(OverlayChoice.BuiltIn(BuiltInFrames.Style.DAISY), 1024, 768)),
        // An import with no viewport in its .cfg: the window found from its alpha.
        Shot("overlay-imported", tw, th, 1f, overlayView(OverlayChoice.Imported("wood-frame"), tw, th)),
        Shot("overlay-imported-stretch", tw, th, 1f, overlayView(OverlayChoice.Imported("wood-frame"), tw, th, stretch = true)),
        Shot("settings-theme", tw, th, td, activity { SettingsActivity() }) { onNodeWithText("THEME").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        // FONT TYPE's pick-list (each name in its own letters) and FONT SIZE's.
        Shot("settings-font-type", tw, th, td, activity { SettingsActivity() }) { settingRow("FONT TYPE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        Shot("settings-font-size", tw, th, td, activity { SettingsActivity() }) { settingRow("FONT SIZE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        // FONT SIZE > MORE SIZES: its slider pop-up.
        Shot("settings-font-more", tw, th, td, activity { SettingsActivity() }) {
            settingRow("FONT SIZE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("MORE SIZES").performSemanticsAction(SemanticsActions.OnClick)
        },
        // MY LOOK: empty, then with two themes and a font added and a picture behind the app (MIDNIGHT and the font worn).
        Shot("settings-my-look", tw, th, td, activity { SettingsActivity() }) {
            settingRow("MY LOOK").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-my-look-added", tw, th, td, activity { withMyLook(picture = true); SettingsActivity() }) {
            settingRow("MY LOOK").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-theme-custom", tw, th, td, activity { withMyLook(wearTheme = true); SettingsActivity() }) {
            onNodeWithText("THEME").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-font-custom", tw, th, td, activity { withMyLook(wearFont = true); SettingsActivity() }) {
            settingRow("FONT TYPE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("library-my-look", tw, th, td, activity { withMyLook(picture = true, wearTheme = true); LibraryActivity() }),
        // MENU BAR: GAMES / TOOLS / SETTINGS down the right, along the top compact; Settings' HOME with it on the right.
        Shot("library-menu-right", tw, th, td, activity { com.pokedaisy.app.companion.ui.theme.CustomLook.changeMenuBar(com.pokedaisy.app.companion.ui.theme.MenuBarPlace.RIGHT); LibraryActivity() }),
        Shot("library-menu-top-compact", tw, th, td, activity { com.pokedaisy.app.companion.ui.theme.CustomLook.changeMenuBar(com.pokedaisy.app.companion.ui.theme.MenuBarPlace.TOP, com.pokedaisy.app.companion.ui.theme.MenuBarSize.COMPACT); LibraryActivity() }),
        Shot("library-menu-compact-modern", tw, th, td, activity {
            com.pokedaisy.app.companion.ui.theme.CustomLook.changeMenuBar(size = com.pokedaisy.app.companion.ui.theme.MenuBarSize.COMPACT)
            com.pokedaisy.app.companion.ui.theme.AppViews.override = com.pokedaisy.app.companion.ui.theme.AppView.MODERN; LibraryActivity()
        }),
        // A theme of two colours with its own text colour (EDIT THEME's TEXT COLOR / SECOND COLOR), worn on Settings.
        Shot("settings-theme-two-colors", tw, th, td, activity {
            val t = com.pokedaisy.app.companion.ui.theme.ThemeFiles.import(mapOf("theme.json" to
                """{ "name": "SUNSET", "color": "#8A4FD0", "secondColor": "#E8743C", "textColor": "#1F2E5C" }""".encodeToByteArray()))
            com.pokedaisy.app.companion.ui.theme.pickTheme(t)
            SettingsActivity()
        }),
        // LIBRARY VIEW: its pick-list, then the three immersive views (CARTRIDGES, CAROUSEL, SPOTLIGHT), RETRO and MODERN.
        Shot("library-view-pick", tw, th, td, activity { platformLibrary(); LibraryActivity() }) {
            onNodeWithContentDescription("Library view").performClick()
        },
        // Over Android's own bar (the gesture line): the art goes on behind it.
        Shot("library-cartridges-bar", 1920, 1080, 2.306f, activity { platformLibrary(com.pokedaisy.app.companion.data.LibraryView.HACKS); com.pokedaisy.app.previewBar = 24.dp; LibraryActivity() }) { pickLibraryView("CARTRIDGES"); mainClock.advanceTimeBy(800) },
        Shot("library-carousel-bar", 1920, 1080, 2.306f, activity { platformLibrary(com.pokedaisy.app.companion.data.LibraryView.HACKS); com.pokedaisy.app.previewBar = 24.dp; LibraryActivity() }) { pickLibraryView("CAROUSEL"); mainClock.advanceTimeBy(800) },
        Shot("library-spotlight-bar", 1920, 1080, 2.306f, activity { platformLibrary(com.pokedaisy.app.companion.data.LibraryView.HACKS); com.pokedaisy.app.previewBar = 24.dp; LibraryActivity() }) { pickLibraryView("SPOTLIGHT"); mainClock.advanceTimeBy(800) },
        Shot("library-cartridges-rp6", 1920, 1080, 2.306f, activity { platformLibrary(); LibraryActivity() }) { pickLibraryView("CARTRIDGES"); mainClock.advanceTimeBy(800) },
        // Dragged a game and a bit, then let go: it stops on one, its name with it.
        Shot("library-cartridges-dragged", 1920, 1080, 2.306f, activity { platformLibrary(); LibraryActivity() }) { pickLibraryView("CARTRIDGES"); mainClock.advanceTimeBy(800); dragShowcase() },
        Shot("library-carousel-dragged", 1920, 1080, 2.306f, activity { platformLibrary(); LibraryActivity() }) { pickLibraryView("CAROUSEL"); mainClock.advanceTimeBy(800); dragShowcase() },
        Shot("library-spotlight-dragged", 1920, 1080, 2.306f, activity { platformLibrary(); LibraryActivity() }) { pickLibraryView("SPOTLIGHT"); mainClock.advanceTimeBy(800); dragShowcase() },
        Shot("settings-home-rp6", 1920, 1080, 2.306f, activity { SettingsActivity() }),
        Shot("library-cartridges", tw, th, td, activity { platformLibrary(); LibraryActivity() }) { pickLibraryView("CARTRIDGES"); mainClock.advanceTimeBy(800) },
        Shot("library-carousel", tw, th, td, activity { platformLibrary(); LibraryActivity() }) { pickLibraryView("CAROUSEL"); mainClock.advanceTimeBy(800) },
        Shot("library-spotlight", tw, th, td, activity { platformLibrary(); LibraryActivity() }) { pickLibraryView("SPOTLIGHT"); mainClock.advanceTimeBy(800) },
        Shot("library-cartridges-modern", tw, th, td, activity { platformLibrary(); com.pokedaisy.app.companion.ui.theme.AppViews.override = com.pokedaisy.app.companion.ui.theme.AppView.MODERN; LibraryActivity() }) {
            pickLibraryView("CARTRIDGES"); mainClock.advanceTimeBy(800)
        },
        Shot("library-spotlight-modern", tw, th, td, activity { platformLibrary(); com.pokedaisy.app.companion.ui.theme.AppViews.override = com.pokedaisy.app.companion.ui.theme.AppView.MODERN; LibraryActivity() }) {
            pickLibraryView("SPOTLIGHT"); mainClock.advanceTimeBy(800)
        },
        Shot("library-cartridges-phone", 1080, 2400, 2.625f, activity { platformLibrary(); LibraryActivity() }) { pickLibraryView("CARTRIDGES"); mainClock.advanceTimeBy(800) },
        // The same with covers of every shape and ScreenScraper's (stand-in) fanart behind the game in front.
        Shot("library-carousel-art-square", tw, th, td, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c, 480 to 480); withScreenScraper { LibraryActivity() } }) { pickLibraryView("CAROUSEL"); mainClock.advanceTimeBy(800) },
        Shot("library-spotlight-art-square", tw, th, td, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c, 480 to 480); withScreenScraper { LibraryActivity() } }) { pickLibraryView("SPOTLIGHT"); mainClock.advanceTimeBy(800) },
        // The D-pad starts on the games as the library opens, and on the first one after a new order.
        Shot("library-focus-open", tw, th, td, activity { platformLibrary(); LibraryActivity() }) {
            pickLibraryView("LIST"); runOnIdle { (lastActivity as LibraryActivity).onWindowFocusChanged(true) }; mainClock.advanceTimeBy(300)
        },
        Shot("library-focus-grid", tw, th, td, activity { platformLibrary(); LibraryActivity() }) {
            runOnIdle { (lastActivity as LibraryActivity).onWindowFocusChanged(true) }; pickLibraryView("GRID"); mainClock.advanceTimeBy(300)
        },
        Shot("library-cartridges-art-square", tw, th, td, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c, 480 to 480); withScreenScraper { LibraryActivity() } }) { pickLibraryView("CARTRIDGES"); mainClock.advanceTimeBy(800) },
        Shot("library-grid-art", tw, th, td, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c); withScreenScraper { LibraryActivity() } }) { pickLibraryView("GRID"); mainClock.advanceTimeBy(800) },
        Shot("library-cartridges-art", tw, th, td, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c); withScreenScraper { LibraryActivity() } }) { pickLibraryView("CARTRIDGES"); mainClock.advanceTimeBy(800) },
        Shot("library-carousel-art", tw, th, td, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c); withScreenScraper { LibraryActivity() } }) { pickLibraryView("CAROUSEL"); mainClock.advanceTimeBy(800) },
        Shot("library-spotlight-art", tw, th, td, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c); withScreenScraper { LibraryActivity() } }) { pickLibraryView("SPOTLIGHT"); mainClock.advanceTimeBy(800) },
        Shot("library-spotlight-art-modern", tw, th, td, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c); com.pokedaisy.app.companion.ui.theme.AppViews.override = com.pokedaisy.app.companion.ui.theme.AppView.MODERN; withScreenScraper { LibraryActivity() } }) { pickLibraryView("SPOTLIGHT"); mainClock.advanceTimeBy(800) },
        Shot("library-carousel-art-modern", tw, th, td, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c); com.pokedaisy.app.companion.ui.theme.AppViews.override = com.pokedaisy.app.companion.ui.theme.AppView.MODERN; withScreenScraper { LibraryActivity() } }) { pickLibraryView("CAROUSEL"); mainClock.advanceTimeBy(800) },
        Shot("library-cartridges-art-phone", 1080, 2400, 2.625f, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c); withScreenScraper { LibraryActivity() } }) { pickLibraryView("CARTRIDGES"); mainClock.advanceTimeBy(800) },
        Shot("library-carousel-art-phone", 1080, 2400, 2.625f, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c); withScreenScraper { LibraryActivity() } }) { pickLibraryView("CAROUSEL"); mainClock.advanceTimeBy(800) },
        Shot("library-spotlight-art-short", 1280, 720, 2f, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c); withScreenScraper { LibraryActivity() } }) { pickLibraryView("SPOTLIGHT"); mainClock.advanceTimeBy(800) },
        Shot("library-spotlight-art-rgds", 640, 480, 1.5f, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c); withScreenScraper { LibraryActivity() } }) { pickLibraryView("SPOTLIGHT"); mainClock.advanceTimeBy(800) },
        Shot("library-carousel-art-short", 1280, 720, 2f, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c); withScreenScraper { LibraryActivity() } }) { pickLibraryView("CAROUSEL"); mainClock.advanceTimeBy(800) },
        Shot("library-cartridges-art-short", 1280, 720, 2f, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c); withScreenScraper { LibraryActivity() } }) { pickLibraryView("CARTRIDGES"); mainClock.advanceTimeBy(800) },
        Shot("library-spotlight-art-phone", 1080, 2400, 2.625f, activity { platformLibrary(); val c = android.content.Context(); fakeMedia(c); fakeCovers(c); withScreenScraper { LibraryActivity() } }) { pickLibraryView("SPOTLIGHT"); mainClock.advanceTimeBy(800) },
        // MY LOOK > a theme's page (EDIT THEME), made with CREATE A THEME.
        Shot("settings-theme-edit", tw, th, td, activity { withMyLook(); SettingsActivity() }) {
            settingRow("MY LOOK").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("CREATE A THEME").performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-theme-edit-files", tw, th, td, activity { withMyLook(); SettingsActivity() }) {
            settingRow("MY LOOK").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("CREATE A THEME").performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("EXPORT").performScrollTo()
        },
        Shot("settings-my-look-bars", tw, th, td, activity { withMyLook(); SettingsActivity() }) {
            settingRow("MY LOOK").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("RIGHT BAR").performScrollTo()
        },
        Shot("library-my-look-modern", tw, th, td, activity { withMyLook(picture = true); com.pokedaisy.app.companion.ui.theme.AppViews.override = com.pokedaisy.app.companion.ui.theme.AppView.MODERN; LibraryActivity() }),
        // THEME: a few themes on the Library and Settings (the rest with -Ptheme), and a limited-time one's popup.
        Shot("library-theme-cherry", tw, th, td, activity { themedLibrary("CHERRY") }),
        Shot("library-theme-rainbow", tw, th, td, activity { themedLibrary("RAINBOW") }),
        Shot("library-theme-halloween", tw, th, td, activity { themedLibrary("HALLOWEEN") }),
        Shot("library-theme-christmas", tw, th, td, activity { themedLibrary("CHRISTMAS") }),
        Shot("settings-theme-ocean", tw, th, td, activity { wearPreviewTheme(themeNamed("OCEAN")); SettingsActivity() }),
        // The THEME pick-list on a day with a limited-time theme (HALLOWEEN's LIMITED tag).
        Shot("settings-theme-limited", tw, th, td, activity { wearPreviewTheme(themeNamed("HALLOWEEN")); SettingsActivity() }) {
            onNodeWithText("THEME").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("library-seasonal-popup", tw, th, td, activity { seasonalLibrary("HALLOWEEN") }),
        Shot("library-seasonal-popup-phone", 1080, 2400, 2.625f, activity { seasonalLibrary("LUNAR NEW YEAR") }),
        Shot("library-seasonal-popup-christmas", tw, th, td, activity { seasonalLibrary("CHRISTMAS") }),
        Shot("library-seasonal-popup-rgds", 640, 480, 1.5f, activity { seasonalLibrary("ST. PATRICK'S DAY") }),
        Shot("settings-hotkeys", tw, th, td, activity { SettingsActivity() }) { onNodeWithText("HOTKEYS", ignoreCase = true).performScrollTo().performClick() },
        // A hotkey waiting for keys: CLEAR (unbind) / CANCEL over the list.
        Shot("settings-hotkeys-capture", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("HOTKEYS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("SAVE STATE", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-hotkeys-end", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("HOTKEYS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("THROW BALL", ignoreCase = true).performScrollTo()
        },
        // The list's end: LIBRARY / ONLINE (RetroAchievements' BETA tag) / APP.
        *com.pokedaisy.app.companion.ui.SETTINGS_PAGES.filterKeys { it !in setOf("BATTLE", "QUALITY OF LIFE", "MAP AND GUIDE", "ROTATION AND FOLD") }.map { (page, _) ->
            Shot("settings-page-${page.lowercase().replace(' ', '-')}", tw, th, td, activity { SettingsActivity() }) {
                onNodeWithText(page, ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            }
        }.toTypedArray(),
        Shot("settings-home-bottom", tw, th, td, activity { SettingsActivity() }) { onNodeWithText("HELP", ignoreCase = true).performScrollTo() },
        // The whole list at once, to see every group's size.
        Shot("settings-home-tall", tw, 6400, td, activity { SettingsActivity() }),
        Shot("settings-sound", tw, th, td, activity { SettingsActivity() }) { onNodeWithText("AUDIO EFFECTS").performScrollTo() },
        Shot("settings-buttons", tw, th * 2, td, activity { SettingsActivity() }) { onNodeWithText("GAME BUTTONS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        // A GBA button waiting for its button, in place.
        Shot("settings-buttons-capture", tw, th * 2, td, activity { SettingsActivity() }) {
            onNodeWithText("GAME BUTTONS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("GBA B", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-hotkeys-off", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("HOTKEYS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onAllNodesWithText("ON").onFirst().performSemanticsAction(SemanticsActions.OnClick)
        },
        // Search: "rebind" isn't a row's name - its keywords find GAME BUTTONS.
        // APP > BETA UPDATES (NEW tag): the updater's pre-release channel, under VERSION.
        Shot("settings-beta-updates", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("BETA UPDATES")).performScrollTo()
        },
        Shot("settings-beta-updates-on", tw, th, td, activity { Prefs(android.content.Context()).setBetaUpdates(true); SettingsActivity() }) {
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("BETA UPDATES")).performScrollTo()
        },
        // A beta on offer (BETA UPDATES on), at the Thor bottom screen's size.
        Shot("library-update-beta", bw, bh, bd, activity {
            LibraryActivity().apply {
                updates.release = com.pokedaisy.app.AppUpdater.Release(
                    "1.6.2-beta.1",
                    "This is a beta: tell us what you find on Discord.\n- New features to try before everyone else\n- Fixes from your reports",
                    "", 0, "",
                )
            }
        }),
        Shot("settings-search", tw, th, td, activity { SettingsActivity() }) {
            onNode(hasSetTextAction()).performTextInput("rebind")
        },
        // DS RESOLUTION: found by "upscale" (its keywords), and its pick-list.
        Shot("settings-ds-resolution", tw, th, td, activity { SettingsActivity() }) {
            onNode(hasSetTextAction()).performTextInput("upscale")
        },
        Shot("settings-ds-resolution-pick", tw, th, td, activity { SettingsActivity() }) {
            settingRow("DS RESOLUTION").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // Search: "hints" finds TIPS (its keywords), with its NEW tag.
        Shot("settings-search-tips", tw, th, td, activity { SettingsActivity() }) {
            onNode(hasSetTextAction()).performTextInput("hints")
        },
        Shot("settings-folders", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("FOLDERS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // FOLDERS > ROMS FOLDERS with two folders linked, then empty.
        Shot("settings-folders-roms", tw, th, td, activity {
            Prefs(android.content.Context()).romsFolders = listOf("/storage/XXXX-XXXX/ROMs/gba", "/storage/emulated/0/ROMs/nds")
            SettingsActivity()
        }) {
            onNodeWithText("FOLDERS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("ROMS FOLDERS", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-folders-roms-empty", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("FOLDERS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("ROMS FOLDERS", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-folders-saves", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("FOLDERS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("GAME SAVES", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        // The player's own folder picked: the line on a DS game's save beside its file.
        Shot("settings-folders-saves-picked", tw, th, td, activity {
            SettingsActivity().also { Prefs(it).savesDirOverride = "/storage/emulated/0/Saves" }
        }) {
            onNodeWithText("FOLDERS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("GAME SAVES", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-folders-also", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("FOLDERS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("ALSO LOOK IN", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        // FOLDERS > SAVE BACKUPS: as it starts (beside each save), then with a folder of its own picked.
        Shot("settings-folders-backups", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("FOLDERS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("SAVE BACKUPS", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-folders-backups-custom", tw, th, td, activity {
            Prefs(android.content.Context()).saveBackupsDir = "/storage/emulated/0/Backups/PokeDaisy"
            SettingsActivity()
        }) {
            onNodeWithText("FOLDERS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("SAVE BACKUPS", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
        },
        // FOLDERS > SAVE STATES: every game's states with its newest picture, then one game's, then a picture large.
        Shot("settings-folders-states", tw, th, td, activity { previewStates(); SettingsActivity() }) {
            onNodeWithText("FOLDERS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("SAVE STATES", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle(); Thread.sleep(300); waitForIdle()
        },
        Shot("settings-folders-states-game", tw, th, td, activity { previewStates(); SettingsActivity() }) {
            onNodeWithText("FOLDERS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("SAVE STATES", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle(); Thread.sleep(300); waitForIdle()
            onNodeWithText("Pokémon Emerald", ignoreCase = true).performScrollTo().performClick()
            waitForIdle(); Thread.sleep(300); waitForIdle()
        },
        Shot("settings-folders-states-preview", tw, th, td, activity { previewStates(); SettingsActivity() }) {
            onNodeWithText("FOLDERS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("SAVE STATES", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle(); Thread.sleep(300); waitForIdle()
            onNodeWithText("Pokémon Emerald", ignoreCase = true).performScrollTo().performClick()
            waitForIdle(); Thread.sleep(300); waitForIdle()
            onNodeWithText("SLOT 1", ignoreCase = true).performScrollTo().performClick()
            waitForIdle(); Thread.sleep(300); waitForIdle()
        },
        // APP > SETTINGS FILE.
        Shot("settings-file", tw, th, td, activity { SettingsActivity() }) {
            settingRow("SETTINGS FILE").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // APP > SEND A BUG REPORT: the form, what's sent, and the code after SEND.
        Shot("settings-bug-report", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("SEND A BUG REPORT").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
        },
        Shot("settings-bug-report-preview", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("SEND A BUG REPORT").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("WHAT'S SENT").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
        },
        Shot("settings-bug-report-sent", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("SEND A BUG REPORT").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
            onNodeWithText("SEND").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            waitForIdle()
        },
        // CHEATS from the hub (no cheats yet), then as a game's library menu opens it.
        Shot("settings-cheats-empty", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("CHEATS", ignoreCase = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        Shot("settings-cheats", tw, th, td, activity { withCheats { SettingsActivity() } }),
        Shot("settings-cheats-many", tw, th, td, activity { withCheats(many = 2400) { SettingsActivity() } }),
        Shot("settings-cheats-remove", tw, th, td, activity { withCheats { SettingsActivity() } }) {
            onNodeWithText("REMOVE", ignoreCase = true).performClick()
            onAllNodesWithText("REMOVE").onFirst().performClick()
        },
        Shot("settings-cheats-remove-all", tw, th, td, activity { withCheats { SettingsActivity() } }) {
            onNodeWithText("REMOVE", ignoreCase = true).performClick()
            onNodeWithText("REMOVE ALL", ignoreCase = true).performClick()
        },
        Shot("settings-cheats-game", tw, th, td, activity { withCheats { SettingsActivity() } }) { onNodeWithText("GAME", ignoreCase = true).performClick() },
        Shot("settings-cheats-import-error", tw, th, td, activity {
            withCheats { SettingsActivity().apply { cheatNotice = SettingsActivity.cheatImportNotice(com.pokedaisy.app.cheats.CheatStore.Import(0, 2, 5, 0)) } }
        }),
        Shot("settings-cheats-imported", tw, th, td, activity {
            withCheats { SettingsActivity().apply { cheatNotice = SettingsActivity.cheatImportNotice(com.pokedaisy.app.cheats.CheatStore.Import(12, 1, 2, 3)) } }
        }),
        Shot("settings-cheats-add", tw, th, td, activity { withCheats { SettingsActivity() } }) { onNodeWithText("ADD CODE", ignoreCase = true).performClick() },
        Shot("settings-cheats-add-error", tw, th, td, activity { withCheats { SettingsActivity() } }) {
            onNodeWithText("ADD CODE", ignoreCase = true).performClick()
            onAllNodes(hasSetTextAction())[1].performTextInput("82025838 FFFF\n1234 NOTHEX")
            onNodeWithText("ADD", ignoreCase = true).performClick()
        },
        Shot("settings-cheats-add-type", tw, th, td, activity { withCheats { SettingsActivity() } }) {
            onNodeWithText("ADD CODE", ignoreCase = true).performClick()
            onNodeWithText("TYPE", ignoreCase = true).performClick()
        },
        Shot("settings-coverart", tw, th, td, activity { SettingsActivity() }) { onNodeWithText("COVER ART").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        Shot("settings-licenses", tw, th, td, activity { SettingsActivity() }) { settingRow("LICENSES").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) },
        Shot("settings-retroachievements", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("RetroAchievements").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // CLOUD SYNC (hidden): signed out, the code page, then signed in over an in-memory cloud (FakeCloud.preview, no network).
        Shot("settings-cloud", tw, th, td, activity { cloudSettings(signedIn = false) }) { openCloud() },
        // The library's CLOUD tab (the rail's CLOUD lit, CLOUD SYNC's pages beside it).
        Shot("settings-cloud-tab", tw, th, td, activity {
            com.pokedaisy.app.companion.ui.LibrarySection.cloudShown = true
            cloudSettings(signedIn = true).apply { intent.putExtra(SettingsActivity.EXTRA_TAB, true).putExtra(SettingsActivity.EXTRA_SCREEN, SettingsActivity.SCREEN_CLOUD) }
        }),
        Shot("settings-cloud-code", tw, th, td, activity { cloudSettings(signedIn = false) }) {
            openCloud()
            runOnIdle {
                (lastActivity as SettingsActivity).cloud.previewCode(
                    com.pokedaisy.app.cloud.LinkTicket("K7QF-2M9X", "s", "https://pokedaisy.com/link/#K7QF-2M9X", Long.MAX_VALUE),
                )
            }
        },
        Shot("settings-cloud-code-full", tw, th, td, activity { cloudSettings(signedIn = false) }) {
            openCloud()
            runOnIdle {
                (lastActivity as SettingsActivity).cloud.previewCode(
                    com.pokedaisy.app.cloud.LinkTicket("K7QF-2M9X", "s", "https://pokedaisy.com/link/#K7QF-2M9X", Long.MAX_VALUE), full = true,
                )
            }
        },
        Shot("settings-cloud-signedin", tw, th, td, activity { cloudSettings(signedIn = true) }) { openCloud() },
        Shot("settings-cloud-firstsync", tw, th, td, activity { cloudSettings(signedIn = true, firstSyncDone = false) }) { openCloud() },
        Shot("settings-cloud-saves", tw, th, td, activity { cloudSettings(signedIn = true) }) { openCloud(); cloudRow("CLOUD SAVES") },
        Shot("settings-cloud-game", tw, th, td, activity { cloudSettings(signedIn = true) }) { openCloud(); cloudRow("CLOUD SAVES"); cloudRow("FireRed") },
        Shot("settings-cloud-devices", tw, th, td, activity { cloudSettings(signedIn = true) }) {
            openCloud()
            // DEVICES is the group's title and its row: the row is the second.
            onAllNodesWithText(com.pokedaisy.app.companion.i18n.tr("DEVICES"))[1].performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            com.pokedaisy.app.cloud.Cloud.settle(); waitForIdle(); com.pokedaisy.app.cloud.Cloud.settle(); waitForIdle()
        },
        // COVERS (and ACHIEVEMENTS / MOBILE DATA) under the account's numbers.
        Shot("settings-cloud-covers", tw, th, td, activity { cloudSettings(signedIn = true) }) {
            openCloud()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("MOBILE DATA")).performScrollTo()
            com.pokedaisy.app.cloud.Cloud.settle(); waitForIdle()
        },
        Shot("settings-cloud-settings", tw, th, td, activity { cloudSettings(signedIn = true) }) {
            openCloud()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("USE CLOUD SETTINGS")).performScrollTo()
            com.pokedaisy.app.cloud.Cloud.settle(); waitForIdle()
        },
        Shot("settings-cloud-settings-use", tw, th, td, activity { cloudSettings(signedIn = true, settingsFrom = "Retroid Pocket 6") }) {
            openCloud()
            onNodeWithText(com.pokedaisy.app.companion.i18n.tr("USE CLOUD SETTINGS")).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            com.pokedaisy.app.cloud.Cloud.settle(); waitForIdle()
        },
        Shot("settings-cloud-friends", tw, th, td, activity { cloudSettings(signedIn = true, friends = true) }) {
            openCloud(); friendsRow()
        },
        Shot("settings-cloud-friend", tw, th, td, activity { cloudSettings(signedIn = true, friends = true) }) {
            openCloud(); friendsRow(); cloudRow("Misty")
        },
        Shot("cloud-conflict", tw, th, td, { { cloudConflictShot() } }),
        Shot("cloud-conflict-phone", 1080, 2400, 2.625f, { { cloudConflictShot() } }),
        // RetroAchievements' page with RAOfflineProxy's row under OFFLINE (the stand-in: on, offline, 3 waiting).
        Shot("settings-retroachievements-proxy", tw, th, td, activity { SettingsActivity() }) {
            onNodeWithText("RetroAchievements").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("RAOfflineProxy").performScrollTo()
        },
        Shot("settings-retroachievements-signedin", tw, th, td, activity {
            com.pokedaisy.app.achievements.RetroAchievements.previewSignedIn(
                com.pokedaisy.app.achievements.RaUser("Lidor", "Lidor", null, 0, 1234),
            )
            SettingsActivity()
        }) {
            onNodeWithText("RetroAchievements").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        },
        // With a key saved: REPLACE ALL's confirm, then the finished run (the fake
        // ROMs match nothing, so everything is kept - no network involved).
        Shot("settings-coverart-replace", tw, th, td, activity { withApiKey { SettingsActivity() } }) {
            onNodeWithText("COVER ART").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("REPLACE ALL").performClick()
        },
        Shot("settings-coverart-replaced", tw, th, td, activity { withApiKey { SettingsActivity() } }) {
            onNodeWithText("COVER ART").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("REPLACE ALL").performClick()
            onNodeWithText("REPLACE").performClick()
        },
    ) + coopBattleShots(bw, bh, bd, tw, th, td) + appMessageShots(tw, th, td)
    val shots = if (docsMode) docsShots(all, bw, bh, bd, tw, th, td) else all
    var failed = 0
    for (shot in shots) {
        // -Ponly=name matches by part of the name; =name only that exact shot.
        if (only.isNotEmpty() && only.none { if (it.startsWith("=")) shot.name == it.drop(1) else shot.name.contains(it) }) continue
        try {
            com.pokedaisy.app.companion.FavoriteItems.load(emptySet()) {} // a shot's stars don't carry into the next
            com.pokedaisy.app.companion.ui.FieldHudFit.wings = com.pokedaisy.app.companion.ui.WingsFit.SHOWN
            com.pokedaisy.app.companion.data.PlayerLook.worn.value = null
            com.pokedaisy.app.previewBar = 0.dp
            com.pokedaisy.app.companion.data.randomizedRetail = null // only the randomized shots set it
            // SETTINGS' DESCRIPTIONS / GROUP TABS are process-wide: each shot starts with both shown.
            com.pokedaisy.app.companion.ui.SettingsLook.descriptions = true
            Prefs(android.content.Context()).librarySizes = ""; com.pokedaisy.app.companion.LibrarySizes.load("")
            com.pokedaisy.app.companion.ui.SettingsLook.tabs = true
            Prefs(android.content.Context()).setBetaUpdates(false) // only settings-beta-updates-on turns it on
            com.pokedaisy.app.companion.WildPins.endPreview() // only the WILD PIN shots set it
            customizeEnd() // the CUSTOMIZE shots' picks and invented game put back
            com.pokedaisy.app.companion.ui.BackgroundTasks.clear() // only the background-tasks shots start any
            val content = shot.content()
            runSkikoComposeUiTest(Size(shot.w.toFloat(), shot.h.toFloat()), Density(shot.density)) {
                // Manual clock: the party icons / map highlight animate forever,
                // so waitForIdle() would never return.
                mainClock.autoAdvance = false
                setContent(content)
                mainClock.advanceTimeBy(500)
                runCatching { shot.action(this) }
                    .onFailure { println("${shot.name}: action failed: ${it.message?.lineSequence()?.first()}"); if (System.getenv("SHOT_TRACE") != null) it.printStackTrace(System.out) }
                // Frame by frame, so transitions started by the action run to the end.
                // A "-opening" shot is the frame its action stopped at.
                if (!shot.name.endsWith("-opening")) {
                    repeat(90) { mainClock.advanceTimeByFrame() }
                    Thread.sleep(300) // bitmaps load on Dispatchers.IO
                    mainClock.advanceTimeBy(500)
                }
                ImageIO.write(captureAllRoots(), "png", File(out, "${shot.name}.png"))
                println("wrote ${File(out, "${shot.name}.png")}")
            }
        } catch (t: Throwable) {
            failed++
            println("${shot.name}: FAILED $t")
            t.printStackTrace()
        }
    }
    System.exit(if (failed > 0) 1 else 0)
}


/** A RetroArch-style overlay of our own drawing (a wooden picture frame, 1920x1080, its window see-through and
 * off-centre), imported through OverlayStore with a .cfg that gives no viewport - so its window is found from alpha. */
fun sampleOverlay(): OverlayStore {
    val store = OverlayStore(android.content.Context().filesDir)
    if (store.get("wood-frame") != null) return store
    val img = java.awt.image.BufferedImage(1920, 1080, java.awt.image.BufferedImage.TYPE_INT_ARGB)
    val g = img.createGraphics()
    g.paint = java.awt.GradientPaint(0f, 0f, java.awt.Color(0x8B5A2B), 1920f, 1080f, java.awt.Color(0x5C3A1A))
    g.fillRect(0, 0, 1920, 1080)
    g.color = java.awt.Color(0x3A220E)
    g.fillRoundRect(330, 70, 1280, 880, 40, 40)
    g.composite = java.awt.AlphaComposite.Clear
    g.fillRoundRect(350, 90, 1240, 840, 24, 24)
    g.dispose()
    val png = java.io.ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
    val cfg = "overlays = 1\noverlay0_overlay = \"img/wood frame.png\"\noverlay0_full_screen = true\n"
    store.import(listOf(OverlayStore.Picked("wood_frame.cfg", cfg.toByteArray()), OverlayStore.Picked("wood frame.png", png)))
    return store
}

/** Settings with [sampleOverlay] imported and DAISY picked. */
fun withOverlays(make: () -> androidx.activity.ComponentActivity): androidx.activity.ComponentActivity {
    sampleOverlay()
    Prefs(android.content.Context()).overlay = OverlayChoice.BuiltIn(BuiltInFrames.Style.DAISY).key
    return make()
}

/** A stand-in for the game: colour bands and an 8-pixel grid, so the scale and edges show. */
private fun standInGame(w: Int, h: Int): IntArray = IntArray(w * h) { i ->
    val x = i % w
    val y = i / w
    val band = intArrayOf(0x58A8F8, 0x88D0F8, 0x70C850, 0x50A030, 0xD8B070)[minOf(4, y * 5 / h)]
    val grid = if (x % 8 == 0 || y % 8 == 0) 0x202020 else band
    (0xFF shl 24) or if ((x / 16 + y / 16) % 7 == 0) 0xF8F8F8 else grid
}

private fun bitmapOf(argb: IntArray, w: Int, h: Int): androidx.compose.ui.graphics.ImageBitmap {
    val img = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB)
    img.setRGB(0, 0, w, h, argb, 0, w)
    return img.toComposeImageBitmap()
}

/** The top screen ([viewW] x [viewH]) with [choice] around a [gameW] x [gameH] stand-in game: the same frame /
 * decode / window / placement steps as EmulatorView + OverlayBitmaps, drawn with Compose instead of GL. */
fun overlayView(
    choice: OverlayChoice, viewW: Int, viewH: Int, gameW: Int = 240, gameH: Int = 160, stretch: Boolean = false,
): () -> (@Composable () -> Unit) = {
    val game = bitmapOf(standInGame(gameW, gameH), gameW, gameH)
    val (art, window, scale) = when (choice) {
        is OverlayChoice.BuiltIn -> {
            val logo = Sprite(com.pokedaisy.app.companion.ui.LOGO_ROWS, com.pokedaisy.app.companion.ui.LOGO_PALETTE.mapValues { it.value.toArgb() })
            val f = BuiltInFrames.render(choice.style, viewW, viewH, gameW, gameH, logo)
            Triple(bitmapOf(f.argb, f.w, f.h), f.window, f.scale)
        }
        is OverlayChoice.Imported -> {
            val layer = sampleOverlay().get(choice.id)!!.layerFor(viewW.toFloat() / viewH)!!
            val img = ImageIO.read(java.io.File(layer.file.toString()))
            val px = img.getRGB(0, 0, img.width, img.height, null, 0, img.width)
            Triple(img.toComposeImageBitmap(), layer.viewport ?: OverlayWindow.find(px, img.width, img.height), 0)
        }
        OverlayChoice.None -> error("no overlay")
    }
    val p = OverlayGeometry.layout(viewW, viewH, art.width, art.height, window, gameW, gameH, stretch, scale)
    println("overlay ${choice.key}: window=$window scale=$scale game=${p.game} overlay=${p.overlay}")
    val content: @Composable () -> Unit = {
        androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.fillMaxSize()) {
            drawRect(androidx.compose.ui.graphics.Color.Black)
            fun androidx.compose.ui.graphics.drawscope.DrawScope.box(img: androidx.compose.ui.graphics.ImageBitmap, b: Box, smooth: Boolean) =
                drawImage(
                    img, dstOffset = androidx.compose.ui.unit.IntOffset(b.x.toInt(), b.y.toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(b.w.toInt(), b.h.toInt()),
                    filterQuality = if (smooth) androidx.compose.ui.graphics.FilterQuality.Medium else androidx.compose.ui.graphics.FilterQuality.None,
                )
            if (!p.onTop) box(art, p.overlay, scale == 0)
            box(game, p.game, false)
            if (p.onTop) box(art, p.overlay, scale == 0)
        }
    }
    content
}

/** The setup / Settings shots' bindings: the defaults, TURBO unbound. */
val PREVIEW_BUTTONS: Map<GbaControls.Btn, List<String>> = GbaControls.Btn.entries.associateWith {
    when (it) {
        GbaControls.Btn.A -> listOf("BUTTON_A", "Z"); GbaControls.Btn.B -> listOf("BUTTON_B", "X")
        GbaControls.Btn.L -> listOf("BUTTON_L1", "A"); GbaControls.Btn.R -> listOf("BUTTON_R1", "S")
        GbaControls.Btn.START -> listOf("BUTTON_START", "ENTER"); GbaControls.Btn.SELECT -> listOf("BUTTON_SELECT")
        GbaControls.Btn.X, GbaControls.Btn.START_2, GbaControls.Btn.TO_COMPANION -> listOf("BUTTON_X")
        GbaControls.Btn.Y, GbaControls.Btn.SELECT_2 -> listOf("BUTTON_Y")
        GbaControls.Btn.TURBO_A, GbaControls.Btn.TURBO_B -> emptyList()
        GbaControls.Btn.UP, GbaControls.Btn.DOWN, GbaControls.Btn.LEFT, GbaControls.Btn.RIGHT -> emptyList()
    }
}

/** A stand-in game screen (no ROM art in the shots) for what's drawn over it. */
@Composable
fun PreviewGame(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(
        androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF58A848)),
    ) { content() }
}

/** PATCH A ROM's window in each state, over a made-up hack (no real patch or ROM). */
/** RANDOMIZE's window in each state (no ROM read). */
private fun fakeRandomize(state: String): com.pokedaisy.app.companion.ui.RomRandomizeFlow.Step {
    val dir = "/storage/emulated/0/ROMs/gba"
    val bases = listOf(
        com.pokedaisy.app.companion.ui.RomRandomizeFlow.Base("$dir/Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", "Pokémon FireRed", "FireRed"),
        com.pokedaisy.app.companion.ui.RomRandomizeFlow.Base("$dir/Pokemon - Emerald Version (USA, Europe).gba", "Pokémon Emerald", "Emerald"),
    )
    return when (state) {
        "ready" -> com.pokedaisy.app.companion.ui.RomRandomizeFlow.Step.Ready(bases)
        "platforms" -> com.pokedaisy.app.companion.ui.RomRandomizeFlow.Step.Ready(listOf(
            com.pokedaisy.app.companion.ui.RomRandomizeFlow.Base("/storage/emulated/0/ROMs/nds/Platinum.nds", "Pokémon Platinum", "Platinum", ds = true),
            com.pokedaisy.app.companion.ui.RomRandomizeFlow.Base("/storage/emulated/0/ROMs/nds/HeartGold.nds", "Pokémon HeartGold", "HeartGold", ds = true),
        ) + bases + listOf(
            com.pokedaisy.app.companion.ui.RomRandomizeFlow.Base("$dir/Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba", "Pokémon LeafGreen", "LeafGreen"),
            com.pokedaisy.app.companion.ui.RomRandomizeFlow.Base("$dir/Pokemon - Ruby Version (USA, Europe) (Rev 2).gba", "Pokémon Ruby", "Ruby"),
            com.pokedaisy.app.companion.ui.RomRandomizeFlow.Base("/storage/emulated/0/ROMs/gbc/Crystal.gbc", "Pokémon Crystal", "Crystal", gb = true),
        ))
        "making" -> com.pokedaisy.app.companion.ui.RomRandomizeFlow.Step.Making(bases[0])
        "done" -> com.pokedaisy.app.companion.ui.RomRandomizeFlow.Step.Done(com.pokedaisy.app.companion.ui.RomRandomizeFlow.Made("$dir/Pokemon FireRed Randomized (seed 482913).gba",
            "Pokemon FireRed Randomized (seed 482913).gba", dir, "Pokémon FireRed (Randomized, seed 482913)"))
        else -> com.pokedaisy.app.companion.ui.RomRandomizeFlow.Step.NotFound
    }
}

/** RANDOMIZE's wizard on [page] (null: its first) over [fakeRandomize]'s [state], the [style] picked for READY. */
private fun com.pokedaisy.app.companion.ui.RomRandomizeFlow.wizard(state: String, page: com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page?, style: com.pokedaisy.app.companion.ui.RomRandomizeFlow.Style = com.pokedaisy.app.companion.ui.RomRandomizeFlow.Style.CLASSIC) {
    val ready = fakeRandomize(state) as com.pokedaisy.app.companion.ui.RomRandomizeFlow.Step.Ready
    step = ready
    this.page = firstPage(ready.bases)
    if (page != null) {
        if (page == com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.READY) { forward(com.pokedaisy.app.companion.ui.RomRandomizeFlow.Page.STYLE); pickStyle(style) } else forward(page)
    }
}

private fun fakePatch(state: String): RomPatchFlow.Step {
    val info = RomPatchFlow.PatchInfo("Daisy Quest (v1.2).bps", 16L shl 20, 0x84EE4776L, 32L shl 20, "")
    val unknown = RomPatchFlow.PatchInfo("Daisy Quest (v1.2).bps", 16L shl 20, 0x12345678L, 32L shl 20, "")
    val plan = RomPatchFlow.Plan(
        "/storage/emulated/0/ROMs/gba/Pokemon - FireRed Version (USA, Europe) (Rev 1).gba".toPath(), "Pokémon FireRed",
        "/storage/emulated/0/ROMs/gba".toPath(), "Daisy Quest (v1.2).gba",
    )
    val out = plan.dir / plan.name
    return when (state) {
        "ready" -> RomPatchFlow.Step.Ready(info, plan)
        "patching" -> RomPatchFlow.Step.Patching(info, plan, 0.6f)
        "done" -> RomPatchFlow.Step.Done(RomPatchFlow.Result(out, false, RomPatchFlow.Support.TRYABLE, "Daisy Quest (v1.2)"))
        "unsupported" -> RomPatchFlow.Step.Done(RomPatchFlow.Result(out, false, RomPatchFlow.Support.UNLISTED, "Daisy Quest (v1.2)"))
        "notfound" -> RomPatchFlow.Step.NotFound(info)
        "xdelta" -> RomPatchFlow.PatchInfo("Daisy Quest DS (v1.0).xdelta", 256L shl 20, 0, 512L shl 20, "", madeFor = "Daisy Quest DS (USA).nds").let {
            RomPatchFlow.Step.Ready(it, RomPatchFlow.Plan(plan.base, plan.baseLabel, plan.dir, "Daisy Quest DS (v1.0).nds", check = "All 64 blocks match"))
        }
        "xdelta-notfound" -> RomPatchFlow.Step.NotFound(
            RomPatchFlow.PatchInfo("Daisy Quest DS (v1.0).xdelta", 256L shl 20, 0, 512L shl 20, "", madeFor = "Daisy Quest DS (USA).nds"),
            "The closest ROM in your library is Daisy Quest DS, but 7 of the patch's 64 blocks don't come out right with it: it's a different dump of the game. Add the exact ROM the patch was made from to your library or a ROMs folder, then try again. The patch was made from: Daisy Quest DS (USA).nds",
        )
        "unknown" -> RomPatchFlow.Step.NotFound(unknown)
        "looking" -> RomPatchFlow.Step.Looking(info, 0.35f)
        else -> RomPatchFlow.Step.Failed(RomPatchFlow.messageFor(com.pokedaisy.app.BpsPatch.Reason.DAMAGED))
    }
}

/** DsBattleMenu over a DS battle at the Thor's top screen (EXPAND's 4:3 top screen in the middle, the strip across): the
 * frame from -PdsBattleShots/<game>.png when given, else a plain stand-in. */
@Composable
fun DsBattlePreview(dsGame: GameKind, state: Int) {
    val snap = battle(state).copy(game = dsGame)
    val menu = androidx.compose.runtime.remember { com.pokedaisy.app.companion.ui.DsBattleMenuState() }
    val frame = androidx.compose.runtime.remember(dsGame) {
        System.getProperty("dsBattleShots").orEmpty().takeIf { it.isNotBlank() }
            ?.let { File(it, dsGame.name.lowercase() + ".png") }?.takeIf { it.exists() }
            ?.let { org.jetbrains.skia.Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap() }
    }
    // <game>_wide.png beside it: an EXPAND frame (nds_dump's wideshot, the top screen in its middle) across the whole shot.
    val wide = androidx.compose.runtime.remember(dsGame) {
        System.getProperty("dsBattleShots").orEmpty().takeIf { it.isNotBlank() }
            ?.let { File(it, dsGame.name.lowercase() + "_wide.png") }?.takeIf { it.exists() }
            ?.let { org.jetbrains.skia.Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap() }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF305838))) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val pw = h * 4f / 3f
        val picture = androidx.compose.ui.geometry.Rect((w - pw) / 2f, 0f, (w + pw) / 2f, h)
        androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.fillMaxSize()) {
            if (wide != null) {
                val ww = h * wide.width / wide.height
                drawImage(
                    wide, dstOffset = androidx.compose.ui.unit.IntOffset(((w - ww) / 2f).toInt(), 0),
                    dstSize = androidx.compose.ui.unit.IntSize(ww.toInt(), h.toInt()), filterQuality = androidx.compose.ui.graphics.FilterQuality.None,
                )
            } else if (frame != null) drawImage(
                frame, dstOffset = androidx.compose.ui.unit.IntOffset(picture.left.toInt(), 0),
                dstSize = androidx.compose.ui.unit.IntSize(pw.toInt(), h.toInt()), filterQuality = androidx.compose.ui.graphics.FilterQuality.None,
            ) else drawRect(androidx.compose.ui.graphics.Color(0xFF7FB0A0), picture.topLeft, picture.size)
        }
        com.pokedaisy.app.companion.ui.DsBattleMenu(snap, menu, FakeBattleInput(false), picture, shown = true, gameFills = wide != null)
    }
}

/** Every [com.pokedaisy.app.companion.ui.ModernGlyph]: its tile over its glyph, its name under them. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ModernIconSheet() {
    androidx.compose.foundation.layout.FlowRow(
        androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFFF3F6FD)).padding(12.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
    ) {
        for (g in com.pokedaisy.app.companion.ui.ModernGlyph.entries) {
            androidx.compose.foundation.layout.Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                if (g.top != androidx.compose.ui.graphics.Color.Unspecified) com.pokedaisy.app.companion.ui.ModernTile(g, androidx.compose.ui.Modifier.size(52.dp))
                com.pokedaisy.app.companion.ui.ModernIcon(g, androidx.compose.ui.graphics.Color(0xFF232B40), androidx.compose.ui.Modifier.size(28.dp))
                androidx.compose.material3.Text(g.name, fontSize = androidx.compose.ui.unit.TextUnit(8f, androidx.compose.ui.unit.TextUnitType.Sp))
            }
        }
    }
}

/** Each pixel icon and, beside it, what [com.pokedaisy.app.companion.ui.PixelArt] draws for it (its twin in VIEW MODERN). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PixelTwinSheet() {
    fun color(argb: Long) = androidx.compose.ui.graphics.Color(argb)
    val ink = color(0xFF232B40)
    val named = mapOf(
        '1' to ink, '2' to color(0xFFB07000), 'K' to ink, 'R' to color(0xFFE83028), 'W' to color(0xFFFFFFFF), 'G' to color(0xFF9AA2B4), 'O' to color(0xFFF89030),
        'Y' to color(0xFFF8E060), 'B' to color(0xFF3868C8), 'C' to color(0xFF90C0F8), 'L' to color(0xFFD0D8E0), 'P' to color(0xFFF088B0), 'D' to color(0xFF707070),
        'F' to color(0xFFE8A020), 'H' to color(0xFFFFFFFF), 'a' to ink, 'b' to ink, 'o' to ink, 's' to color(0xFFC8CCD8),
    )
    val icons = listOf(com.pokedaisy.app.companion.ui.PixelIcons, com.pokedaisy.app.companion.ui.TabIcons).flatMap { o ->
        o.javaClass.declaredFields.onEach { it.isAccessible = true }.mapNotNull { f ->
            @Suppress("UNCHECKED_CAST")
            when (val v = f.get(o)) {
                is com.pokedaisy.app.companion.ui.TabIcons.TabIcon -> Triple(f.name, v.bitmap, v.palette)
                is List<*> -> if (f.name != "IDS" && v.isNotEmpty() && v.all { it is String }) Triple(f.name, v as List<String>, named) else null
                else -> null
            }
        }
    } + run {
        listOf("speaker" to com.pokedaisy.app.companion.ui.SPEAKER, "slash" to com.pokedaisy.app.companion.ui.SLASH_ICON, "pinMark" to com.pokedaisy.app.companion.ui.PIN_MARK,
            "wildPin" to com.pokedaisy.app.companion.ui.WILD_PIN_ICON, "mapPin" to com.pokedaisy.app.companion.ui.MAP_PIN, "money" to com.pokedaisy.app.companion.ui.POKE_DOLLAR,
            "boxArrow" to com.pokedaisy.app.companion.ui.BOX_ARROW, "run" to com.pokedaisy.app.companion.ui.RUN_ICON, "plus" to com.pokedaisy.app.companion.ui.LINK_PLUS)
            .map { (n, b) -> Triple(n, b, named) }
    }
    androidx.compose.foundation.layout.FlowRow(
        androidx.compose.ui.Modifier.fillMaxSize().background(color(0xFFF3F6FD)).padding(10.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) {
        for ((name, bitmap, palette) in icons) androidx.compose.foundation.layout.Column {
            androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(3.dp)) {
                androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.size(24.dp)) {
                    val px = size.minDimension / maxOf(bitmap.size, bitmap.maxOf { it.length })
                    bitmap.forEachIndexed { y, row -> row.forEachIndexed { x, c ->
                        palette[c]?.let { drawRect(it, androidx.compose.ui.geometry.Offset(x * px, y * px), androidx.compose.ui.geometry.Size(px, px)) }
                    } }
                }
                com.pokedaisy.app.companion.ui.PixelArt(bitmap, palette, androidx.compose.ui.Modifier.size(24.dp))
            }
            androidx.compose.material3.Text(name.take(12), fontSize = androidx.compose.ui.unit.TextUnit(7f, androidx.compose.ui.unit.TextUnitType.Sp))
        }
    }
}

/** SAVE STATES' shots: two games' states in the preview's files, each picture an invented scene (no game art). */
internal fun previewStates() {
    val root = java.io.File(android.content.Context().filesDir, "states")
    root.deleteRecursively()
    fun scene(file: java.io.File, sky: Int, ground: Int, seed: Int) {
        val img = java.awt.image.BufferedImage(240, 160, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val r = java.util.Random(seed.toLong())
        for (y in 0 until 160) for (x in 0 until 240) {
            val c = if (y < 70 + ((x / 16 + seed) % 3) * 8) sky else ground
            img.setRGB(x, y, if ((x / 8 + y / 8) % 2 == 0) c else (c and 0xFEFEFE) shr 1 or 0x202020)
        }
        repeat(6) { val x = r.nextInt(220); val y = 80 + r.nextInt(60); for (dy in 0 until 12) for (dx in 0 until 12) img.setRGB(x + dx, y + dy, 0x3D6FE0) }
        javax.imageio.ImageIO.write(img, "png", file)
    }
    val day = 24 * 3600 * 1000L
    val now = 1_795_000_000_000L
    listOf(
        Triple("1a2b3c4d", "Pokémon Emerald", listOf(-1, 0, 1, 2, 5)),
        Triple("5e6f7a8b", "Pokémon FireRed", listOf(-1, 3)),
    ).forEachIndexed { g, (crc, name, slots) ->
        val dir = java.io.File(root, crc).apply { mkdirs() }
        java.io.File(dir, "game.txt").writeText(name)
        slots.forEachIndexed { i, slot ->
            val f = java.io.File(dir, if (slot < 0) "resume" else "ss$slot")
            f.writeBytes(ByteArray(400_000 + i * 1000))
            f.setLastModified(now - (g * 3 + i) * day)
            scene(java.io.File(dir, f.name + ".png"), listOf(0x88C8F8, 0xF8C070, 0x6080C0, 0xA0E0A0)[i % 4], listOf(0x58A848, 0xC09050, 0x406030)[(i + g) % 3], i + g * 7)
        }
    }
}

/** TYPES with [names] picked. */
fun typesPreview(content: () -> (@Composable () -> Unit), vararg names: String): () -> (@Composable () -> Unit) = {
    com.pokedaisy.app.companion.ui.pickTypes(names.toList())
    content()
}

/** SHINY HUNT's preview log: a hunt under way (4,321 encounters, a phase) and two earlier ones; stored nowhere. */
fun huntPreview(content: @Composable () -> Unit, resets: Boolean = false): @Composable () -> Unit = {
    DisposableEffect(Unit) {
        val d = com.pokedaisy.app.companion.data.HuntLog(listOf(
            com.pokedaisy.app.companion.data.Hunt(id = 3, target = if (resets) 4 else 16, targetName = if (resets) "EMBERPUP" else "SKYLARK",
                method = if (resets) com.pokedaisy.app.companion.data.HuntMethod.RESETS else com.pokedaisy.app.companion.data.HuntMethod.ENCOUNTERS,
                count = 4321, playMillis = 3 * 3_600_000L + 17 * 60_000L,
                phases = listOf(com.pokedaisy.app.companion.data.HuntShiny(19, "NIBBLER", 2875, 2))),
            com.pokedaisy.app.companion.data.Hunt(id = 2, method = com.pokedaisy.app.companion.data.HuntMethod.RESETS, target = 4, targetName = "EMBERPUP",
                count = 612, status = com.pokedaisy.app.companion.data.HuntStatus.ON_HOLD),
            com.pokedaisy.app.companion.data.Hunt(id = 1, count = 9120, status = com.pokedaisy.app.companion.data.HuntStatus.FOUND,
                found = com.pokedaisy.app.companion.data.HuntShiny(10, "BUGSY", 9120, 1)),
        ))
        val game = com.pokedaisy.app.companion.ShinyHunts.preview(d)
        onDispose { com.pokedaisy.app.companion.ShinyHunts.close(game) }
    }
    content()
}


/** The look before a CUSTOMIZE shot changed it, put back by [customizeEnd] before the next shot. */
private var customizeBefore: com.pokedaisy.app.companion.ui.LookSnapshot? = null

/** The prefs CUSTOMIZE's shots write (HOME's cards, BATTLE STYLE, LIBRARY VIEW), put back by [customizeEnd]. */
private val customizePrefs get() = com.pokedaisy.app.Prefs(android.content.Context())

fun customizeEnd() {
    customizeBefore?.restore(prefs = customizePrefs)
    customizeBefore = null
    com.pokedaisy.app.companion.ui.InventedCompanion.uninstall()
}

/** CUSTOMIZE's wizard in [layout] on step [step], after [setup] (picks made in it): the invented companion as its preview. */
fun customize(
    layout: com.pokedaisy.app.companion.ui.CustomizeLayout, step: Int,
    setup: (com.pokedaisy.app.companion.ui.CustomizeWizard) -> Unit = {},
): () -> (@Composable () -> Unit) = {
    customizeBefore = com.pokedaisy.app.companion.ui.LookSnapshot.take(customizePrefs)
    com.pokedaisy.app.companion.ui.InventedCompanion.install()
    val wizard = com.pokedaisy.app.companion.ui.CustomizeWizard(prefs = customizePrefs).also { it.goTo(step); setup(it) }
    val snap = com.pokedaisy.app.companion.ui.InventedCompanion.snapshot()
    val content: @Composable () -> Unit = {
        com.pokedaisy.app.companion.ui.theme.AppTheme {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                com.pokedaisy.app.companion.ui.AppBackdrop()
                com.pokedaisy.app.companion.ui.CustomizeScreen(wizard, layout, preview = { mod, zoom ->
                    androidx.compose.foundation.layout.Box(mod) {
                        com.pokedaisy.app.companion.ui.SidePanelCompanion {
                            com.pokedaisy.app.companion.ui.CustomizePreview(
                                wizard, snap, androidx.compose.ui.Modifier.fillMaxSize(), zoom = zoom,
                                itemNames = com.pokedaisy.app.companion.ui.InventedCompanion.itemNames,
                            )
                        }
                    }
                }, onClose = {})
            }
        }
    }
    content
}

/** CUSTOMIZE over a game (the game's activity: [com.pokedaisy.app.companion.ui.CustomizeHost] with `overGame`), on step [step]:
 * the preview is this game's companion over its own save, as in the app. */
fun customizeGame(previewElsewhere: Boolean, step: Int): () -> (@Composable () -> Unit) = {
    customizeBefore = com.pokedaisy.app.companion.ui.LookSnapshot.take()
    com.pokedaisy.app.companion.ui.OptionColors.inGame = true
    val wizard = com.pokedaisy.app.companion.ui.CustomizeWizard().also { it.goTo(step) }
    val snap = snapshot()
    val back = com.pokedaisy.app.companion.ui.CompanionBack()
    val overlays = com.pokedaisy.app.companion.ui.OverlayStack()
    val content: @Composable () -> Unit = {
        com.pokedaisy.app.companion.ui.theme.AppTheme {
            com.pokedaisy.app.companion.ui.CustomizeHost(wizard, snap, previewElsewhere, back, overlays, onClose = {}, overGame = true)
        }
    }
    content
}

/** The companion on the other screen while CUSTOMIZE runs over the game: the wizard's preview over the live game. */
fun customizeGameBottom(step: Int): () -> (@Composable () -> Unit) = {
    customizeBefore = com.pokedaisy.app.companion.ui.LookSnapshot.take()
    com.pokedaisy.app.companion.ui.OptionColors.inGame = true
    val wizard = com.pokedaisy.app.companion.ui.CustomizeWizard().also { it.goTo(step) }
    val snap = snapshot()
    val content: @Composable () -> Unit = {
        com.pokedaisy.app.companion.ui.theme.AppTheme {
            com.pokedaisy.app.companion.ui.CustomizePreview(wizard, snap, androidx.compose.ui.Modifier.fillMaxSize())
        }
    }
    content
}

/** CUSTOMIZE's preview on the second screen, on step [step] after [setup]. */
fun customizeBottom(step: Int, setup: (com.pokedaisy.app.companion.ui.CustomizeWizard) -> Unit = {}): () -> (@Composable () -> Unit) = {
    customizeBefore = com.pokedaisy.app.companion.ui.LookSnapshot.take(customizePrefs)
    com.pokedaisy.app.companion.ui.InventedCompanion.install()
    val wizard = com.pokedaisy.app.companion.ui.CustomizeWizard(prefs = customizePrefs).also { it.goTo(step); setup(it) }
    val snap = com.pokedaisy.app.companion.ui.InventedCompanion.snapshot()
    val content: @Composable () -> Unit = {
        com.pokedaisy.app.companion.ui.theme.AppTheme {
            com.pokedaisy.app.companion.ui.CustomizePreview(
                wizard, snap, androidx.compose.ui.Modifier.fillMaxSize(),
                itemNames = com.pokedaisy.app.companion.ui.InventedCompanion.itemNames,
            )
        }
    }
    content
}


/** An invented boss fight for the coach's shot (the website's test creatures): no game's names or numbers. */
private fun previewCoachPlan(): com.pokedaisy.app.companion.data.BossCoachInput.Plan {
    val bc = com.pokedaisy.app.companion.data.BossCoach
    fun mv(n: String, t: Int, p: Int, c: Int) = com.pokedaisy.app.companion.data.BossCoach.Move(n, t, p, c, 100)
    val tap = mv("TAP", 0, 35, bc.PHYSICAL); val pebble = mv("PEBBLE TOSS", 5, 50, bc.PHYSICAL); val mud = mv("MUD SHOT", 4, 55, bc.SPECIAL)
    val ember = mv("EMBER", 10, 40, bc.SPECIAL); val jet = mv("WATER JET", 11, 40, bc.SPECIAL); val vine = mv("VINE LASH", 12, 45, bc.PHYSICAL)
    fun mon(n: String, sp: Int, lv: Int, types: List<Int>, st: List<Int>, moves: List<com.pokedaisy.app.companion.data.BossCoach.Move>, box: Int = -1, hp: Int = st[0], status: String = "") =
        com.pokedaisy.app.companion.data.BossCoach.Mon(n, sp, lv, types, st, hp, st[0], moves, box, status)
    val chart = mapOf(0 to mapOf(5 to 50), 4 to mapOf(5 to 200, 10 to 200, 12 to 50), 5 to mapOf(10 to 200),
        10 to mapOf(5 to 50, 12 to 200), 11 to mapOf(5 to 200, 4 to 200, 10 to 200), 12 to mapOf(5 to 200, 4 to 200, 10 to 50))
    val facts = com.pokedaisy.app.companion.data.BossCoach.Facts { m, t -> t.distinct().fold(100) { pct, d -> pct * (chart[m.type]?.get(d) ?: 100) / 100 } }
    val foes = listOf(
        mon("ROCKLET", 20, 12, listOf(5, 4), bc.estimateStats(listOf(40, 80, 100, 20, 30, 30), 12)!!, listOf(tap, pebble)),
        mon("BOULDERON", 21, 14, listOf(5, 4), bc.estimateStats(listOf(35, 45, 160, 70, 30, 45), 14)!!, listOf(tap, pebble, mud)),
    )
    val party = listOf(
        mon("EMBERPUP", 30, 13, listOf(10), listOf(38, 20, 17, 23, 22, 19), listOf(tap, ember)),
        mon("SPARKY", 30, 12, listOf(10), listOf(36, 19, 16, 22, 21, 18), listOf(tap, ember)),
        mon("LEAFLING", 32, 11, listOf(12), listOf(33, 17, 17, 16, 21, 21), listOf(vine), hp = 10, status = "PSN"),
    )
    val pc = listOf(mon("DRIPLET", 31, 12, listOf(11), listOf(36, 18, 22, 15, 18, 22), listOf(tap, jet), box = 2))
    return com.pokedaisy.app.companion.data.BossCoachInput.Plan(bc.bringThese(party + pc, foes, facts), bc.tips(party, pc, foes, facts), foes)
}
