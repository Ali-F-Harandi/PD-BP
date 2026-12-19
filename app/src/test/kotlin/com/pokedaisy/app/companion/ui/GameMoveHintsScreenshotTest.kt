package com.pokedaisy.app.companion.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.MoveVsFoe
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.activeGame
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * HINTS ON GAME in Crystal's move box on the Thor's top screen (1920x1080), with EXPAND: the 256x144 picture at 7.5x, the
 * game's own 160x144 in its middle. The frame is a headless capture of the player's own Crystal when one is on this
 * machine (`app/build/game-move-hints/crystal.png`: mgba_dump's `wideon 48` + `wideshot` on the move list with
 * THUNDERPUNCH / EMBER / WATER GUN / DRAGONBREATH, never committed: game art), else a drawn stand-in with the same names.
 *
 *     ./gradlew :app:recordPaparazziDebug --tests '*GameMoveHints*'
 */
class GameMoveHintsScreenshotTest {
    @Before fun hosts() = installTestHosts(paparazzi.context)
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1920, screenHeight = 1080, orientation = ScreenOrientation.LANDSCAPE),
        theme = "android:Theme.Material.NoActionBar",
    )

    private var before = activeGame
    @Before fun game() { before = activeGame; activeGame = GameKind.CRYSTAL }
    @After fun reset() { activeGame = before }

    @Test fun expand() = paparazzi.snapshot { Scene() }

    /** The game's own box (no EXPAND), short names: a tag on every damaging move. */
    @Test fun shortNames() = paparazzi.snapshot { Scene(short = true, own = true) }

    /** The game's own box (no EXPAND), 12-letter names: a dot where no tag fits. */
    @Test fun ownBoxLongNames() = paparazzi.snapshot { Scene(own = true) }

    // The other games, each over its own headless capture (`<game>.png` with EXPAND, `<game>_own.png` the game's own 160 x 144),
    // taken on the move list as below; the verdicts are made up so every colour shows.
    @Test fun goldExpand() = paparazzi.snapshot { RealFrame("gold", GameKind.GOLD, 'D', twoMoves("TACKLE")) }
    @Test fun silverExpand() = paparazzi.snapshot { RealFrame("silver", GameKind.SILVER, 'D', twoMoves("TACKLE")) }
    @Test fun redExpand() = paparazzi.snapshot { RealFrame("red", GameKind.RED, 'E', pikachu("THUNDERBOLT", "THUNDER", "SLAM", "LIGHT SCREEN")) }
    @Test fun blueExpand() = paparazzi.snapshot { RealFrame("blue", GameKind.BLUE, 'D', pikachu("DONNERBLITZ", "DONNER", "SLAM", "LICHTSCHILD")) }
    @Test fun yellowExpand() = paparazzi.snapshot { RealFrame("yellow", GameKind.YELLOW, 'E', pikachu("THUNDERBOLT", "THUNDER", "SLAM", "LIGHT SCREEN")) }
    /** Red without EXPAND: THUNDERBOLT / LIGHT SCREEN leave room for a dot only. */
    @Test fun redOwn() = paparazzi.snapshot { RealFrame("red_own", GameKind.RED, 'E', pikachu("THUNDERBOLT", "THUNDER", "SLAM", "LIGHT SCREEN"), wide = false) }

    /**
     * A capture from `app/build/game-move-hints/` (nothing drawn when it isn't there): Gold / Silver's move list holds TACKLE
     * and SILBERBLICK (German carts: CYNDAQUIL against a wild TAUBSI / WIESOR), Red / Blue / Yellow's Joseph's four moves
     * against a poked-in CHARMANDER (mgba_dump, `wideon 48`, as the crystal capture).
     */
    @Composable
    private fun RealFrame(name: String, game: GameKind, language: Char, moves: List<MoveView>, wide: Boolean = true) {
        val before = activeGame
        activeGame = game
        val file = java.io.File("build/game-move-hints/$name.png")
        val image = remember(file) { file.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
        val px = 7.5f
        val core = Rect(360f, 0f, 1560f, 1080f)
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Canvas(Modifier.fillMaxSize()) {
                if (image == null) return@Canvas
                if (wide) drawImage(image, dstSize = IntSize(1920, 1080), filterQuality = FilterQuality.None)
                else drawImage(image, dstOffset = androidx.compose.ui.unit.IntOffset(360, 0), dstSize = IntSize((160 * px).toInt(), 1080), filterQuality = FilterQuality.None)
            }
            GameMoveHints(snap(moves, game, language), true, core, wideView = if (wide) Rect(0f, 0f, 1920f, 1080f) else null)
        }
        activeGame = before
    }

    @Composable
    private fun Scene(short: Boolean = false, own: Boolean = false) {
        val density = LocalDensity.current
        val file = java.io.File("build/game-move-hints/crystal.png")
        val image = remember(file) { file.takeIf { it.isFile && !own }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
        // EXPAND: 256 x 144 at 7.5x fills 1920 x 1080; the game's own 160 x 144 is its middle.
        val px = 7.5f
        val core = Rect(48 * px, 0f, 208 * px, 1080f)
        val moves = if (short) shortMoves else longMoves
        val measurer = rememberTextMeasurer()
        Box(Modifier.fillMaxSize().background(Color.White)) {
            Canvas(Modifier.fillMaxSize()) {
                if (image != null) {
                    drawImage(image, dstSize = IntSize(1920, 1080), filterQuality = FilterQuality.None)
                    return@Canvas
                }
                // MoveSelectionScreen's box: tiles (4, 12) to (19, 17), a move a row from (6, 13), the cursor at 5.
                val box = Rect(core.left + 4 * 8 * px, core.top + 12 * 8 * px, core.left + 20 * 8 * px, core.top + 18 * 8 * px)
                drawRect(Color(0xFF303030), Offset(box.left + 2 * px, box.top + 2 * px), Size(box.width - 4 * px, box.height - 4 * px), style = Stroke(2 * px))
                moves.forEachIndexed { i, mv ->
                    // Monospaced like the game's tiles: a letter a tile.
                    mv.name.forEachIndexed { c, ch ->
                        drawText(
                            measurer, ch.toString(), Offset(core.left + (6 + c) * 8 * px, core.top + (13 + i) * 8 * px),
                            TextStyle(color = Color(0xFF181818), fontSize = with(density) { (8 * px).toSp() }),
                        )
                    }
                }
                drawRect(Color(0xFF181818), Offset(core.left + 5 * 8 * px + px, core.top + 13 * 8 * px + 2 * px), Size(4 * px, 4 * px))
            }
            // The real frame is EXPAND's (its box runs into the margin); the stand-in is the game's own box.
            GameMoveHints(snap(moves), true, core, wideView = if (image != null) Rect(0f, 0f, 1920f, 1080f) else null)
        }
    }

    companion object {
        private fun vs(label: String, pct: Int) = listOf(MoveVsFoe("PIDGEY", label, pct))
        val longMoves = listOf(
            MoveView("THUNDERPUNCH", "Electric", 10, 75, vs("2x", 200)),
            MoveView("EMBER", "Fire", 10, 40, vs("1x", 100)),
            MoveView("WATER GUN", "Water", 10, 40, vs("½x", 50)),
            MoveView("DRAGONBREATH", "Dragon", 10, 60, vs("0x", 0)),
        )
        val shortMoves = listOf(
            MoveView("SURF", "Water", 15, 95, vs("4x", 400)),
            MoveView("EMBER", "Fire", 25, 40, vs("1x", 100)),
            MoveView("GROWL", "Normal", 40, 0),
            MoveView("TACKLE", "Normal", 35, 35, vs("0x", 0)),
        )
        fun snap(moves: List<MoveView>, game: GameKind = GameKind.CRYSTAL, language: Char = 'E'): SnapshotView {
            val mon = MonView(152, "CHIKORITA", 5, 19, 19, "", listOf("Grass"), null, moves = moves)
            return SnapshotView(
                connected = true, game = game, textLanguage = language, inBattle = true, battleInputState = BATTLE_INPUT_MOVE_SELECT,
                battlePlayer = listOf(mon), party = listOf(mon),
            )
        }
        fun twoMoves(first: String) = listOf(MoveView(first, "Normal", 35, 35, vs("2x", 200)), MoveView("SILBERBLICK", "Normal", 30, 0))
        fun pikachu(a: String, b: String, c: String, d: String) = listOf(
            MoveView(a, "Electric", 15, 95, vs("2x", 200)),
            MoveView(b, "Electric", 10, 120, vs("½x", 50)),
            MoveView(c, "Normal", 20, 80, vs("1x", 100)),
            MoveView(d, "Psychic", 30, 90, vs("0x", 0)),
        )
    }
}
