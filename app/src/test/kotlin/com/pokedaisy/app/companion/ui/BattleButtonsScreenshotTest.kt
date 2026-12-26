package com.pokedaisy.app.companion.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.cash.paparazzi.DeviceConfig
import com.pokedaisy.app.companion.BattleStyle
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation
import com.pokedaisy.app.companion.BattleInput
import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BUSY
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.MoveVsFoe
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.spriteAsset
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * BATTLE BUTTONS beside a battle on one 1920x1080 screen (the Retroid Pocket 6's): EXPAND and ORIGINAL, the move and
 * party windows, dark mode, a foe's turn (dimmed), a trainer battle (no RUN), a 20:9 phone. The frame under them is a real
 * EXPAND battle capture when one is on this machine (`app/build/battle-buttons/battle.png`, 284x160, never
 * committed: game art), else a drawn stand-in.
 *
 *     ./gradlew :app:recordPaparazziDebug --tests '*BattleButtons*'
 */
class BattleButtonsScreenshotTest {
    @Before fun hosts() = installTestHosts(paparazzi.context)
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1920, screenHeight = 1080, orientation = ScreenOrientation.LANDSCAPE),
        theme = "android:Theme.Material.NoActionBar",
    )

    private val setup = FieldHudScreenshotTest()

    @Before fun game() = setup.game()

    @After fun reset() = setup.reset()

    @Test fun expand() = paparazzi.snapshot { BattleScene() }

    @Test fun original() = paparazzi.snapshot { BattleScene(expand = false) }

    @Test fun moveWindow() = paparazzi.snapshot { BattleScene(window = BattleButtonsWindow.MOVES) }

    @Test fun partyWindow() = paparazzi.snapshot { BattleScene(window = BattleButtonsWindow.PARTY) }

    /** BATTLE STYLE GEN 5: the buttons and both lists in Black / White's look. */
    @Test fun gen5() = paparazzi.snapshot { BattleScene(style = BattleStyle.GEN5) }

    @Test fun gen5MoveWindow() = paparazzi.snapshot { BattleScene(window = BattleButtonsWindow.MOVES, style = BattleStyle.GEN5) }

    @Test fun gen5PartyWindow() = paparazzi.snapshot { BattleScene(window = BattleButtonsWindow.PARTY, style = BattleStyle.GEN5) }

    @Test fun gen5Original() = paparazzi.snapshot { BattleScene(expand = false, style = BattleStyle.GEN5) }

    @Test fun matchingPartyMembers() = paparazzi.snapshot {
        val active = lead.copy(personality = 101)
        val bench = active.copy(personality = 102, nickname = "SECOND")
        BattleScene(window = BattleButtonsWindow.PARTY,
            snap = battle.copy(party = listOf(active, bench), battlePlayer = listOf(active)))
    }

    @Test fun dark() {
        com.pokedaisy.app.companion.ui.theme.DarkMode.override = true
        paparazzi.snapshot { BattleScene(window = BattleButtonsWindow.MOVES) }
    }

    @Test fun foesTurn() = paparazzi.snapshot { BattleScene(snap = battle.copy(battleInputState = BATTLE_INPUT_BUSY)) }

    /** A trainer battle: no RUN. */
    @Test fun trainer() = paparazzi.snapshot { BattleScene(snap = battle.copy(enemyParty = party.take(3))) }

    // Hold to preview: a move held (the foe's hardest hit back and the outcome), then a teammate.
    @Test fun moveHold() = paparazzi.snapshot { BattleScene(window = BattleButtonsWindow.MOVES, snap = holdBattle, previewHeld = 0) }
    @Test fun moveHoldLow() = paparazzi.snapshot { BattleScene(window = BattleButtonsWindow.MOVES, snap = holdBattle, previewHeld = 3) }
    @Test fun gen5MoveHold() = paparazzi.snapshot { BattleScene(window = BattleButtonsWindow.MOVES, snap = holdBattle, previewHeld = 0, style = BattleStyle.GEN5) }
    @Test fun partyHold() = paparazzi.snapshot { BattleScene(window = BattleButtonsWindow.PARTY, snap = holdBattle, previewHeld = 2) }

    companion object {
        // Personalities, so the party window can pick them.
        val party = FieldHudScreenshotTest.party.mapIndexed { i, mon -> mon.copy(personality = 1000L + i) }
        private fun vs(label: String, pct: Int) = listOf(MoveVsFoe("PIDGEY", label, pct))
        val lead: MonView = party[0].copy(
            moves = listOf(
                MoveView("THUNDERBOLT", "Electric", 15, 95, vs("2x", 200)),
                MoveView("FLAMETHROWER", "Fire", 0, 95, vs("1x", 100)),
                MoveView("GROWL", "Normal", 40, 0),
                MoveView("METAL CLAW", "Steel", 35, 50, vs("½x", 50)),
            ),
            // The battle's own stats (Attack, Defense, Speed, Sp. Atk, Sp. Def): the move list's damage, hits and BEST.
            battleStats = listOf(30, 22, 48, 28, 26), statStages = List(7) { 0 },
        )
        val battle: SnapshotView = FieldHudScreenshotTest.snapshot.copy(
            inBattle = true,
            // PIKACHU against a bird: SUGGESTIONS' pick (BEST).
            party = listOf(lead, party[1], party[2].copy(types = listOf("Electric"), moves = listOf(MoveView("ThunderShock", "Electric", 30, 40, vs("2x", 200))))) + party.drop(3),
            battlePlayer = listOf(lead),
            battleOpponent = listOf(MonView(16, "PIDGEY", 9, 20, 26, "", listOf("Normal", "Flying"), spriteAsset("pokemon", 16),
                battleStats = listOf(17, 16, 20, 15, 15), statStages = List(7) { 0 })),
            battleInputState = BATTLE_INPUT_ACTION_SELECT,
        )

        /** [battle] with the foe's moves and a teammate's stats, for hold to preview's card. */
        val holdBattle: SnapshotView = battle.copy(
            party = battle.party.mapIndexed { i, mon ->
                if (i != 2) mon else mon.copy(stats = com.pokedaisy.app.companion.data.MonStats(List(6) { 0 }, List(6) { 0 }, 0, listOf(30, 25, 20, 40, 30, 22)))
            },
            battleOpponent = battle.battleOpponent.map {
                it.copy(moves = listOf(MoveView("TACKLE", "Normal", 30, 40, id = 33), MoveView("GUST", "Flying", 30, 40, id = 16)))
            },
        )

        val input = object : BattleInput {
            override val busy = false
            override fun selectAction(actionIndex: Int) {}
            override fun selectMove(moveIndex: Int) {}
            override fun back() {}
            override val canSwitch = true
        }
    }
}

/** [BattleButtonsScreenshotTest]'s scenes cropped at 1:1 to the screen's right 600 px (Paparazzi scales 1920 down). */
class BattleButtonsCloseUpScreenshotTest {
    @Before fun hosts() = installTestHosts(paparazzi.context)
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 600, screenHeight = 1080, orientation = ScreenOrientation.PORTRAIT),
        theme = "android:Theme.Material.NoActionBar",
    )

    private val setup = FieldHudScreenshotTest()

    @Before fun game() = setup.game()

    @After fun reset() = setup.reset()

    @Test fun expand() = paparazzi.snapshot { Right { BattleScene() } }

    @Test fun moveWindow() = paparazzi.snapshot { Right { BattleScene(window = BattleButtonsWindow.MOVES) } }

    @Test fun partyWindow() = paparazzi.snapshot { Right { BattleScene(window = BattleButtonsWindow.PARTY) } }

    @Test fun modern() = modern { BattleScene() }

    @Test fun modernMoveWindow() = modern { BattleScene(window = BattleButtonsWindow.MOVES) }

    @Test fun modernPartyWindow() = modern { BattleScene(window = BattleButtonsWindow.PARTY) }

    /** VIEW MODERN, in its own font. */
    private fun modern(content: @Composable () -> Unit) {
        com.pokedaisy.app.companion.ui.theme.AppViews.override = com.pokedaisy.app.companion.ui.theme.AppView.MODERN
        com.pokedaisy.app.companion.ui.theme.AppFonts.override = com.pokedaisy.app.companion.ui.theme.AppFont.MODERN
        try { paparazzi.snapshot { Right(content) } } finally {
            com.pokedaisy.app.companion.ui.theme.AppViews.override = null
            com.pokedaisy.app.companion.ui.theme.AppFonts.override = null
        }
    }

    @Test fun gen5() = paparazzi.snapshot { Right { BattleScene(style = BattleStyle.GEN5) } }

    @Test fun undo() = paparazzi.snapshot { Right { BattleScene(input = undoInput) } }

    @Test fun gen5Undo() = paparazzi.snapshot { Right { BattleScene(style = BattleStyle.GEN5, input = undoInput) } }

    @Test fun lastBall() = paparazzi.snapshot { Right { BattleScene(input = ballInput) } }

    @Test fun modernLastBall() = modern { BattleScene(input = ballInput) }

    @Test fun lastBallAndUndo() = paparazzi.snapshot { Right { BattleScene(input = ballUndoInput) } }

    /** Touch controls' row under them: room for one key only, the ball and UNDO side by side. */
    @Test fun lastBallBesideUndo() = paparazzi.snapshot { Right { BattleScene(input = ballUndoInput, clearBottom = 400) } }

    @Test fun gen5LastBall() = paparazzi.snapshot { Right { BattleScene(style = BattleStyle.GEN5, input = ballInput) } }

    @Test fun gen5LastBallAndUndo() = paparazzi.snapshot { Right { BattleScene(style = BattleStyle.GEN5, input = ballUndoInput) } }

    private val ballInput = object : BattleInput by BattleButtonsScreenshotTest.input {
        override val lastBall = com.pokedaisy.app.companion.data.ItemView(4, "BALL", 12, null, com.pokedaisy.app.companion.data.POCKET_POKE_BALLS)
    }

    private val ballUndoInput = object : BattleInput by ballInput {
        override val undoTurns = 2
    }

    private val undoInput = object : BattleInput by BattleButtonsScreenshotTest.input {
        override val undoTurns = 2
    }

    @Test fun gen5MoveWindow() = paparazzi.snapshot { Right { BattleScene(window = BattleButtonsWindow.MOVES, style = BattleStyle.GEN5) } }

    @Test fun gen5PartyWindow() = paparazzi.snapshot { Right { BattleScene(window = BattleButtonsWindow.PARTY, style = BattleStyle.GEN5) } }

    @Composable
    private fun Right(content: @Composable () -> Unit) {
        val px = LocalDensity.current
        Box(Modifier.fillMaxSize().clipToBounds()) {
            Box(
                Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                    .offset(x = with(px) { -1320.toDp() })
                    .requiredSize(with(px) { 1920.toDp() }, with(px) { 1080.toDp() }),
            ) { content() }
        }
    }
}

/** A 20:9 phone (2400x1080): wide margins beside the battle. */
class BattleButtonsPhoneScreenshotTest {
    @Before fun hosts() = installTestHosts(paparazzi.context)
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 2400, screenHeight = 1080, orientation = ScreenOrientation.LANDSCAPE),
        theme = "android:Theme.Material.NoActionBar",
    )

    private val setup = FieldHudScreenshotTest()

    @Before fun game() = setup.game()

    @After fun reset() = setup.reset()

    @Test fun original() = paparazzi.snapshot { BattleScene(expand = false, width = 2400) }

    /** Between the touch controls' rows: the words stay whole. */
    @Test fun squeezed() = paparazzi.snapshot { BattleScene(expand = false, width = 2400, clearTop = 131, clearBottom = 549) }

    /** The four Game Boy moves and CANCEL must all fit in the visible landscape stage. */
    @Test fun gameBoyMoves() {
        activeGame = GameKind.YELLOW
        paparazzi.snapshot {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                val picture = Rect(600f, 0f, 1800f, 1080f)
                Box(Modifier.align(Alignment.Center).fillMaxWidth(0.5f).fillMaxHeight().background(Color(0xFF487050)))
                BattleButtons(
                    BattleButtonsScreenshotTest.battle, shown = true, BattleButtonsScreenshotTest.input, showHints = true,
                    core = picture, initialWindow = BattleButtonsWindow.MOVES, clearTop = 270,
                )
            }
        }
    }
}

@Composable
internal fun BattleScene(
    expand: Boolean = true,
    window: BattleButtonsWindow? = null,
    snap: SnapshotView = BattleButtonsScreenshotTest.battle,
    width: Int = 1920,
    clearTop: Int = 0,
    clearBottom: Int = 0,
    style: BattleStyle = BattleStyle.GEN4,
    previewHeld: Int? = null,
    input: BattleInput = BattleButtonsScreenshotTest.input,
) {
    val left = (width - 1620) / 2f
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        BattleFrame(expand, left)
        BattleButtons(
            snap, shown = true, input, showHints = true,
            core = if (expand) null else Rect(left, 0f, left + 1620f, 1080f),
            initialWindow = window, clearTop = clearTop, clearBottom = clearBottom, style = style, previewHeld = previewHeld,
        )
    }
}

/** The captured battle (284x160: EXPAND's 22 px margins), whole at EXPAND, its middle 240x160 at ORIGINAL. */
@Composable
private fun BattleFrame(expand: Boolean, left: Float) {
    val file = java.io.File("build/battle-buttons/battle.png")
    val image = remember(file) { file.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
    val px = LocalDensity.current
    if (image == null) {
        FakeGame(Modifier.padding(start = with(px) { left.toDp() }).width(with(px) { 1620.toDp() }).fillMaxHeight())
        return
    }
    Canvas(Modifier.fillMaxSize()) {
        if (expand) {
            // EXPAND: the wide frame at the screen's height, its middle centred.
            val k = size.height / 160f
            val w = (284 * k).toInt()
            drawImage(
                image, dstOffset = IntOffset(((size.width - w) / 2).toInt(), 0), dstSize = IntSize(w, size.height.toInt()),
                filterQuality = FilterQuality.None,
            )
        } else {
            drawImage(
                image, srcOffset = IntOffset(22, 0), srcSize = IntSize(240, 160),
                dstOffset = IntOffset(left.toInt(), 0), dstSize = IntSize(1620, 1080), filterQuality = FilterQuality.None,
            )
        }
    }
}
