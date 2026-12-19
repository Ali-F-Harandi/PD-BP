package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.MoveVsFoe
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * The 3DS battle on one screen as a player sees it: a real top-screen battle frame (headless, the players' carts and saves:
 * never committed, so opt-in: POKEDAISY_N3DS_FRAMES names a folder of 400 x 240 `sun.png`, `moon.png`, `oras.png`, `usum.png`)
 * filling a 16:9 screen at 5:3, with the battle corner over its bottom right (Sun / Moon and the Ultra games: SmBattleCorner,
 * Alpha Sapphire: XyBattleCorner), on its command menu and its moves with BATTLE HINTS. The moves are the frames' own
 * battlers'.
 *
 *     POKEDAISY_N3DS_FRAMES=<dir> ./gradlew :app:recordPaparazziDebug --tests '*N3dsBattleOneScreenScreenshotTest'
 */
open class N3dsBattleOneScreenScreenshotTest {
    /** The screen (a getter, read while the rule is made): 16:9 here, 4:3 in [N3dsBattleOneScreen43ScreenshotTest]. */
    protected open val screen: Pair<Int, Int> get() = 1920 to 1080

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = screen.first, screenHeight = screen.second, orientation = ScreenOrientation.LANDSCAPE),
        theme = "android:Theme.Material.NoActionBar",
    )

    private fun vs(m: String, pct: Int) = listOf(MoveVsFoe("FOE", m, pct))

    // Sun: Sylveon against a Grubbin (BUG).
    private val sun = listOf(
        MoveView("Hyper Voice", "NORMAL", 16, 90, vs("1x", 100), maxPp = 16),
        MoveView("Psyshock", "PSYCHIC", 16, 80, vs("1x", 100), maxPp = 16),
        MoveView("Hidden Power", "NORMAL", 24, 60, vs("1x", 100), maxPp = 24),
        MoveView("Shadow Ball", "GHOST", 24, 80, vs("1x", 100), maxPp = 24),
    )
    // Moon: Mimikyu against a Gumshoos (NORMAL).
    private val moon = listOf(
        MoveView("Shadow Sneak", "GHOST", 47, 40, vs("0x", 0), maxPp = 48),
        MoveView("Play Rough", "FAIRY", 16, 90, vs("1x", 100), maxPp = 16),
        MoveView("Swords Dance", "NORMAL", 31, 0, maxPp = 32),
        MoveView("Leech Life", "BUG", 16, 80, vs("1x", 100), maxPp = 16),
    )
    // Alpha Sapphire: Latias against a Zigzagoon (NORMAL).
    private val oras = listOf(
        MoveView("Heal Pulse", "PSYCHIC", 10, 0, maxPp = 10),
        MoveView("Dragon Breath", "DRAGON", 20, 60, vs("1x", 100), maxPp = 20),
        MoveView("Mist Ball", "PSYCHIC", 5, 70, vs("1x", 100), maxPp = 5),
        MoveView("Psycho Shift", "PSYCHIC", 10, 0, maxPp = 10),
    )

    // Ultra Sun: Smeargle against Tapu Koko (ELECTRIC / FAIRY).
    private val usum = listOf(
        MoveView("False Swipe", "NORMAL", 64, 40, vs("1x", 100), maxPp = 64),
        MoveView("Spore", "GRASS", 24, 0, maxPp = 24),
        MoveView("Skill Swap", "PSYCHIC", 16, 0, maxPp = 16),
        MoveView("Soak", "WATER", 20, 0, maxPp = 20),
    )

    private fun shot(frame: String, mode: Int, moves: List<MoveView>, gen7: Boolean = !frame.startsWith("oras"), second: Boolean = false) {
        val dir = System.getenv("POKEDAISY_N3DS_FRAMES")?.let(::File)
        val file = dir?.let { File(it, "$frame.png") }
        assumeTrue(file != null && file.isFile)
        val picture = android.graphics.BitmapFactory.decodeFile(file!!.path).asImageBitmap()
        paparazzi.snapshot {
            BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
                val w = constraints.maxWidth.toFloat()
                val h = constraints.maxHeight.toFloat()
                val fw = minOf(w, h * 5f / 3f)
                val fh = fw * 3f / 5f
                val rect = Rect((w - fw) / 2, (h - fh) / 2, (w + fw) / 2, (h + fh) / 2)
                val d = LocalDensity.current
                Box(Modifier.fillMaxSize()) {
                    Image(
                        picture, null,
                        Modifier.offset(with(d) { rect.left.toDp() }, with(d) { rect.top.toDp() })
                            .size(with(d) { rect.width.toDp() }, with(d) { rect.height.toDp() }),
                        contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.Low,
                    )
                    val state = DsBattleMenuState().also { it.second = second; if (second) it.actionEnabled = { i -> i != 3 && i != SM_BALL } }
                    if (gen7) SmBattleCorner(state, rect, mode, false, moves, 0.5f, power = mode == 2)
                    else XyBattleCorner(state, rect, mode, false, moves, null, 0.5f, power = mode == 2)
                }
            }
        }
    }

    @Test fun sunCommand() = shot("sun", 1, sun)
    @Test fun sunMoves() = shot("sun", 2, sun)
    @Test fun moonCommand() = shot("moon", 1, moon)
    @Test fun moonMoves() = shot("moon", 2, moon)
    @Test fun ultraSunCommand() = shot("usum", 1, usum)
    @Test fun ultraSunMoves() = shot("usum", 2, usum)
    @Test fun alphaSapphireCommand() = shot("oras", 1, oras)
    @Test fun alphaSapphireMoves() = shot("oras", 2, oras)
    // A double battle's second one: the way back where RUN is.
    @Test fun sunSecondCommand() = shot("sun-double", 1, sun, second = true)
    // Two foes: a mark each, left to right as they stand; one where it's the same for both.
    private fun two(moves: List<MoveView>) = moves.mapIndexed { i, m ->
        if (m.vs.isEmpty()) m else m.copy(vs = if (i % 2 == 0) vs("2x", 200) + vs("½x", 50) else m.vs + m.vs)
    }
    @Test fun sunDoubleMoves() = shot("sun-double", 2, two(sun))
    @Test fun alphaSapphireDoubleMoves() = shot("oras-double", 2, two(moon))
    @Test fun alphaSapphireSecondCommand() = shot("oras-double", 1, oras, second = true)
}

/** The same battles on a 4:3 screen (the Retroid Pocket Duo Lite's 1280 x 960), the picture letterboxed at 5:3. */
class N3dsBattleOneScreen43ScreenshotTest : N3dsBattleOneScreenScreenshotTest() {
    override val screen: Pair<Int, Int> get() = 1280 to 960
}
