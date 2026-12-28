package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import com.pokedaisy.app.companion.TouchControlsStyle
import com.pokedaisy.app.companion.TouchButton
import com.pokedaisy.app.companion.QuickAction
import com.pokedaisy.app.companion.FieldHudLook
import com.pokedaisy.app.companion.ui.theme.AppTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Actual shared game slots, controls and companion; the native game surface is a colored stand-in. */
class GameScreenScreenshotTest {
    private val upright = DeviceConfig.PIXEL_5.copy(screenWidth = 1536, screenHeight = 2048,
        density = Density.XHIGH, orientation = ScreenOrientation.PORTRAIT)
    @get:Rule val paparazzi = Paparazzi(deviceConfig = upright, theme = "android:Theme.Material.NoActionBar")
    @Before fun hosts() = installTestHosts(paparazzi.context)

    @Test fun portrait() = paparazzi.snapshot { Scene() }
    @Test fun quickMenuTabletPortrait() = paparazzi.snapshot { Scene(quick = true) }
    @Test fun quickMenuTabletLandscape() {
        paparazzi.unsafeUpdateConfig(deviceConfig = upright.copy(orientation = ScreenOrientation.LANDSCAPE))
        installTestHosts(paparazzi.context)
        paparazzi.snapshot { Scene(quick = true) }
    }
    @Test fun quickMenuPhonePortrait() {
        paparazzi.unsafeUpdateConfig(deviceConfig = upright.copy(screenWidth = 1179, screenHeight = 2556, density = Density.XXHIGH))
        installTestHosts(paparazzi.context)
        paparazzi.snapshot { Scene(quick = true) }
    }
    @Test fun quickMenuPhoneLandscape() {
        paparazzi.unsafeUpdateConfig(deviceConfig = upright.copy(screenWidth = 1179, screenHeight = 2556,
            density = Density.XXHIGH, orientation = ScreenOrientation.LANDSCAPE))
        installTestHosts(paparazzi.context)
        paparazzi.snapshot { Scene(quick = true) }
    }
    @Test fun fieldHudLandscape() {
        paparazzi.unsafeUpdateConfig(deviceConfig = upright.copy(orientation = ScreenOrientation.LANDSCAPE))
        installTestHosts(paparazzi.context)
        paparazzi.snapshot { Scene(hud = true, sidePanel = SidePanelState(enabled = true)) }
    }
    @Test fun fieldHudPhoneLandscape() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(orientation = ScreenOrientation.LANDSCAPE))
        installTestHosts(paparazzi.context)
        paparazzi.snapshot { Scene(hud = true, sidePanel = SidePanelState(enabled = true)) }
    }
    @Test fun battleButtonsPhoneLandscape() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(orientation = ScreenOrientation.LANDSCAPE))
        installTestHosts(paparazzi.context)
        paparazzi.snapshot { Scene(battleOverlay = true, sidePanel = SidePanelState(enabled = true)) }
    }
    /** HUD > LAYOUT > WINGS on a phone held sideways with the touch controls: the buttons drawn (and pressed) over the wings,
     * whose panels fill the sides where they are (a 1.7.1-beta.1 report: the wings took every tap on a Galaxy). */
    @Test fun wingsTouchControlsPhoneLandscape() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(orientation = ScreenOrientation.LANDSCAPE))
        installTestHosts(paparazzi.context)
        paparazzi.snapshot { Scene(wings = true, sidePanel = SidePanelState(enabled = true)) }
    }
    /** The same with a DS game's X and Y: each wing between the buttons' rows, so none of its buttons is under one (a
     * Discord report, 1.7.0-beta.3: BAG and COMPANION under Y and B on a phone did nothing). */
    @Test fun wingsTouchControlsPhoneDs() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(orientation = ScreenOrientation.LANDSCAPE))
        installTestHosts(paparazzi.context)
        paparazzi.snapshot { Scene(wings = true, ds = true, sidePanel = SidePanelState(enabled = true)) }
    }
    // An iPhone sideways (its notch and home bar 59 / 21 points): EXPAND's picture to the screen's edges, the buttons, the HUD
    // and the companion clear of them, and every dim over all of it (a Discord report, 2026-12-25: black bars round the game).
    private fun iphone(scene: @Composable () -> Unit) {
        paparazzi.unsafeUpdateConfig(deviceConfig = upright.copy(screenWidth = 1179, screenHeight = 2556,
            density = Density.XXHIGH, orientation = ScreenOrientation.LANDSCAPE))
        installTestHosts(paparazzi.context)
        paparazzi.snapshot { scene() }
    }
    private val notch = ScreenBleed(left = 177, right = 177, bottom = 63)
    @Test fun iphoneHud() = iphone { Scene(hud = true, sidePanel = SidePanelState(enabled = true), notch = notch) }
    @Test fun iphoneQuickMenu() = iphone { Scene(quick = true, sidePanel = SidePanelState(enabled = true), notch = notch) }
    @Test fun iphoneBattleButtons() = iphone { Scene(battleOverlay = true, sidePanel = SidePanelState(enabled = true), notch = notch) }
    /** Little height between the touch controls' rows: each button's word whole, its icon only where both fit. */
    @Test fun iphoneBattleButtonsGen5() = iphone { Scene(battleOverlay = true, battleStyle = com.pokedaisy.app.companion.BattleStyle.GEN5, sidePanel = SidePanelState(enabled = true), notch = notch) }
    @Test fun iphoneMoveList() = iphone { Scene(battleOverlay = true, battleWindow = BattleButtonsWindow.MOVES, sidePanel = SidePanelState(enabled = true), notch = notch) }
    @Test fun iphonePartyList() = iphone { Scene(battleOverlay = true, battleWindow = BattleButtonsWindow.PARTY, sidePanel = SidePanelState(enabled = true), notch = notch) }
    @Test fun iphoneWindow() = iphone { Scene(sidePanel = SidePanelState(enabled = true, open = true), notch = notch) }
    @Test fun iphoneDockedPanel() = iphone { Scene(notch = notch) }
    @Test fun iphoneOpenPanel() = iphone { Scene(sidePanel = SidePanelState(enabled = true, open = true, window = false, widthFraction = .4f), notch = notch) }
    @Test fun controller() = paparazzi.snapshot { Scene(visible = false) }
    @Test fun gameBoy() = paparazzi.snapshot { Scene(gameBoy = true) }
    @Test fun landscape() {
        paparazzi.unsafeUpdateConfig(deviceConfig = upright.copy(orientation = ScreenOrientation.LANDSCAPE))
        paparazzi.snapshot { Scene() }
    }
    @Test fun window() {
        paparazzi.unsafeUpdateConfig(deviceConfig = upright.copy(orientation = ScreenOrientation.LANDSCAPE))
        paparazzi.snapshot { Scene(sidePanel = SidePanelState(enabled = true, open = true)) }
    }
    @Test fun unlockedSidePanel() {
        paparazzi.unsafeUpdateConfig(deviceConfig = upright.copy(orientation = ScreenOrientation.LANDSCAPE))
        paparazzi.snapshot { Scene(sidePanel = SidePanelState(enabled = true, open = true, window = false, widthFraction = .4f)) }
    }
    @Test fun hiddenSidePanel() {
        paparazzi.unsafeUpdateConfig(deviceConfig = upright.copy(orientation = ScreenOrientation.LANDSCAPE))
        paparazzi.snapshot { Scene(sidePanel = SidePanelState(enabled = true)) }
    }
    @Test fun hiddenPortraitCompanion() = paparazzi.snapshot { Scene(portraitHidden = true) }
    @Test fun tallBook() = paparazzi.snapshot {
        Scene(sidePanel = SidePanelState().withEnabled(true).withBook(740..796))
    }

    @Composable private fun Scene(
        visible: Boolean = true, gameBoy: Boolean = false, portraitHidden: Boolean = false, quick: Boolean = false, hud: Boolean = false, battleOverlay: Boolean = false, wings: Boolean = false,
        ds: Boolean = false,
        sidePanel: SidePanelState = SidePanelState(enabled = true, open = true, window = false, docked = true),
        notch: ScreenBleed = ScreenBleed.NONE, battleWindow: BattleButtonsWindow? = null,
        battleStyle: com.pokedaisy.app.companion.BattleStyle = com.pokedaisy.app.companion.BattleStyle.GEN4,
    ) {
        AppTheme {
            val style = TouchControlsStyle(xyButtons = false, extras = setOf(TouchButton.FF) +
                if (quick) setOf(TouchButton.QUICK_MENU) else emptySet())
            val edges = with(LocalDensity.current) { PaddingValues(notch.left.toDp(), notch.top.toDp(), notch.right.toDp(), notch.bottom.toDp()) }
            androidx.compose.runtime.CompositionLocalProvider(LocalScrimBleed provides edges) {
            BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).padding(edges)) {
                val dp = LocalDensity.current.density
                val portrait = maxHeight >= maxWidth && sidePanel.book == null
                val state = androidx.compose.runtime.remember { GameScreenState(side = sidePanel,
                    portrait = PortraitPanelState(enabled = portrait, hidden = portraitHidden,
                        padStrip = if (visible) TouchGeometry.naturalHeight(style, maxWidth.value * dp, dp, gameBoy) else 0)) }
                val content: @Composable () -> Unit = {
                    CompanionScreen(SampleCompanion.snapshot, settings = SampleCompanion.Settings())
                }
                val menu = androidx.compose.runtime.remember { QuickMenuState().apply { trigger(true); ring = true } }
                val offered = setOf(QuickAction.PC, QuickAction.FLY, QuickAction.REPEL, QuickAction.WILD,
                    QuickAction.SAVE_STATE, QuickAction.LOAD_STATE, QuickAction.FF) +
                    if (portrait) emptySet() else setOf(QuickAction.COMPANION)
                val actions = object : QuickActions {
                    override fun offered(action: QuickAction) = action in offered
                    override fun run(action: QuickAction) {}
                }
                GameScreen(state, gameHeight = { (it / if (gameBoy) (160f / 144) else 1.5f).toInt() },
                    game = {
                        if (notch != ScreenBleed.NONE) Box(Modifier.fillMaxSize().background(Color(0xFF38684B)))
                        else BoxWithConstraints(Modifier.fillMaxSize()) {
                            val aspect = if (gameBoy) 160f / 144 else 1.5f
                            val width = minOf(maxWidth, maxHeight * aspect)
                            Box(Modifier.size(width, width / aspect).align(if (portrait) androidx.compose.ui.Alignment.TopCenter else androidx.compose.ui.Alignment.Center)
                                .background(Color(0xFF38684B)))
                        }
                    },
                    companion = {
                        if (!portrait) SidePanelHost(window = sidePanel.isWindow, onClose = state::hide, content = content)
                        else SidePanelCompanion(content = content)
                    },
                    gameOverlay = {
                        if (hud) FieldHud(SampleCompanion.snapshot, true, com.pokedaisy.app.companion.FieldHudStyle(),
                            frame = fittedGamePicture(maxWidth.value * dp, maxHeight.value * dp, 1.5f, false),
                            avoid = TouchGeometry.place(style, maxWidth.value * dp, maxHeight.value * dp, dp, false).items.map {
                                androidx.compose.ui.geometry.Rect(it.left, it.top, it.right, it.bottom)
                            })
                        if (battleOverlay) {
                            val frame = fittedGamePicture(maxWidth.value * dp, maxHeight.value * dp, 1.5f, false)
                            val placed = TouchGeometry.place(style, maxWidth.value * dp, maxHeight.value * dp, dp, false)
                            val clear = TouchGeometry.hudClear(placed, frame.left, frame.right)
                            BattleButtons(BattleButtonsScreenshotTest.battle, true, BattleButtonsScreenshotTest.input, true, style = battleStyle,
                                core = frame, clearTop = clear.first, clearBottom = clear.second, initialWindow = battleWindow,
                                allowPictureOverlap = notch != ScreenBleed.NONE, // as iOS
                                avoid = placed.items.map { androidx.compose.ui.geometry.Rect(it.left, it.top, it.right, it.bottom) })
                        }
                        if (wings) {
                            val k = kotlin.math.round(20f * dp / 16f).toInt()
                            val box = WingsRoom.gameRect((maxWidth.value * dp).toInt(), (maxHeight.value * dp).toInt(), 1.5f, WingsRoom.minWingPx(k))!!
                            FieldHud(SampleCompanion.snapshot, true, com.pokedaisy.app.companion.FieldHudStyle(com.pokedaisy.app.companion.FieldHudLayout.WINGS),
                                frame = androidx.compose.ui.geometry.Rect(box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat()),
                                avoid = TouchGeometry.place(style, maxWidth.value * dp, maxHeight.value * dp, dp, false, ds = ds).items.map {
                                    androidx.compose.ui.geometry.Rect(it.left, it.top, it.right, it.bottom)
                                })
                        }
                        if (quick) QuickMenu(menu, SampleCompanion.snapshot, actions, offered, FieldHudLook.GLASS) },
                    controlsOnTop = { wings }, bleed = notch,
                    controls = { if (visible) TouchControls(style, portrait, TouchInput(), Modifier.fillMaxSize(),
                        gameAspect = if (gameBoy) 160f / 144 else 1.5f, gameBoy = gameBoy, ds = ds) })
            }
            }
        }
    }
}
