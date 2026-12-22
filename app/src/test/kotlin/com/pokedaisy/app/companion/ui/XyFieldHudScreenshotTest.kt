package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.SnapshotView
import org.junit.Rule
import org.junit.Test

/**
 * Pokemon X's field HUD (XyFieldHud) with a full party of six, the minimap and all four buttons, where the top screen
 * is the whole height: 16:9, a 4:3 screen (the 5:3 picture letterboxed), and a small dense 640 x 480 one (the cells
 * shrink to fit); and Pokemon Y's, in its red (XyTint), with and without the WILD panel. Its pictures (map, icons) come
 * from the cart, so blanks here.
 *
 *     ./gradlew :app:recordPaparazziDebug --tests '*XyFieldHudScreenshotTest'
 */
abstract class XyFieldHudShots(w: Int, h: Int, density: Density = Density.XHIGH) {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = w, screenHeight = h, density = density, orientation = ScreenOrientation.LANDSCAPE),
        theme = "android:Theme.Material.NoActionBar",
    )

    private fun mon(n: String, hp: Int, st: String = "") =
        MonView(species = 1, name = n, level = 50, hp = hp, maxHp = 100, status = st, types = emptyList(), iconAsset = null)

    private fun snap(game: GameKind) = SnapshotView(
        connected = true, game = game,
        party = listOf(mon("A", 100), mon("B", 40, "PAR"), mon("C", 10), mon("D", 0), mon("E", 100, "PSN"), mon("F", 75)),
    )

    @Test fun hud() = shot(GameKind.POKEMON_X)
    @Test fun hudY() = shot(GameKind.POKEMON_Y)
    @Test fun hudYWild() = shot(GameKind.POKEMON_Y, openWild = true)
    @Test fun hudOmegaRuby() = shot(GameKind.POKEMON_OMEGA_RUBY, openWild = true)
    @Test fun hudAlphaSapphire() = shot(GameKind.POKEMON_ALPHA_SAPPHIRE)
    @Test fun hudSun() = shot(GameKind.POKEMON_SUN, openWild = true)
    @Test fun hudMoon() = shot(GameKind.POKEMON_MOON)
    /** The game holds the player (a text box): the party, the buttons and the minimap step away. */
    @Test fun hudHeld() = shot(GameKind.POKEMON_X, held = true)

    /** The keep-away spray's steps left over the party, and alone with PARTY off. */
    @Test fun hudSteps() = shot(GameKind.POKEMON_X, steps = 180)
    @Test fun hudStepsLow() = shot(GameKind.POKEMON_OMEGA_RUBY, steps = 12, party = false)

    /** The touch controls on, the top screen over the whole width (EXPAND): everything steps off the buttons. */
    @Test fun hudTouchControls() = shot(GameKind.POKEMON_OMEGA_RUBY, steps = 180, touch = true)

    private fun shot(
        game: GameKind, openWild: Boolean = false, held: Boolean = false, steps: Int = 0, party: Boolean = true, touch: Boolean = false,
    ) = paparazzi.snapshot {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            // The 5:3 top screen, as large as fits, centred.
            val fw = minOf(w, h * 5f / 3f)
            val fh = fw * 3f / 5f
            val frame = if (touch) Rect(0f, 0f, w, h) else Rect((w - fw) / 2, (h - fh) / 2, (w + fw) / 2, (h + fh) / 2)
            val avoid = if (!touch) emptyList() else TouchGeometry.place(
                com.pokedaisy.app.companion.TouchControlsStyle(), w, h, androidx.compose.ui.platform.LocalDensity.current.density, false, 5f / 3f, true, n3ds = true,
            ).items.map { Rect(it.left, it.top, it.right, it.bottom) }
            Box(Modifier.fillMaxSize()) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    drawRect(Color(0xFF5E8A54), frame.topLeft, frame.size)
                    avoid.forEach { drawRect(Color.White.copy(alpha = 0.4f), it.topLeft, it.size) }
                }
                XyFieldHud(
                    snap(game).copy(repelSteps = steps), true, frame, openWild = openWild, bottomHidden = held,
                    shows = { party || it != com.pokedaisy.app.companion.FieldHudPart.PARTY },
                    wild = listOf(XyWildRow("GRASS / CAVE", "Pidgey", null, 2, 3, 40)),
                    map = XyMapSpot("missing.png", null, 320, 210, 212f, 145f, 15f, 8f),
                    onTouchScreen = {}, onOpenCompanion = {}, avoid = avoid,
                )
            }
        }
    }
}

class XyFieldHudScreenshotTest : XyFieldHudShots(1920, 1080)
/** A wide phone (a Galaxy S25+). */
class XyFieldHudPhoneScreenshotTest : XyFieldHudShots(2340, 1080)
class XyFieldHud43ScreenshotTest : XyFieldHudShots(1440, 1080)
class XyFieldHudSmallScreenshotTest : XyFieldHudShots(640, 480, Density.HIGH)
