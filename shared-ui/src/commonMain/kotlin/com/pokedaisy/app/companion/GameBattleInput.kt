package com.pokedaisy.app.companion

import com.pokedaisy.app.BattleInputController
import com.pokedaisy.app.ScriptInput
import com.pokedaisy.app.battleSwitchAddrsFor
import com.pokedaisy.app.companion.data.*

/** Per-game battle wiring. Hosts schedule [poll] and controller ticks between frames; [keys] supplies
 * the frame-based polling/mixing used by a host without its own ScriptInput channel. */
class GameBattleInput(
    private val telemetry: TelemetryStore,
    private val romCode: String?,
    private val romRev: Int,
    input: ScriptInput? = null,
    reader: MemoryReader = InProcessReader,
    writer: ((Long, ByteArray) -> Boolean)? = null,
    /** Calls a game function between frames (LAST BALL: [BattleInputController.throwBall]); null = no throws. */
    caller: ((fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) -> Long)? = null,
    var changed: () -> Unit = {},
    private val silent: () -> Boolean = { false },
    private val retryUnshownBattle: Boolean = false,
    ballWriter: ((Long, ByteArray) -> Boolean)? = writer,
) : BattleInput {
    private var script = 0
    private var exclusive = false
    private var frames = 0
    private var lastState: Pair<Int, Int>? = null
    var stateObserved: (Int) -> Unit = {}
    /** UNDO TURN's turns ([GameBattleUndo.onState]): the battle input state each poll, with the action menu's cursor
     *  ([BattleInputController.menuCursor]). */
    var turnObserved: (state: Int, cursor: Int) -> Unit = { _, _ -> }
    /** UNDO TURN's count and button ([GameRuntime.battleUndo]); the host wires them. */
    var undoTurnsOf: () -> Int = { 0 }
    var onUndoTurn: () -> Unit = {}
    override val undoTurns get() = undoTurnsOf()
    override fun undoTurn() = onUndoTurn()
    val controller = BattleInputController(ScriptInput { bits, owns ->
        script = bits; exclusive = owns
        input?.setScript(bits, owns)
    }, reader, writer = writer, caller = caller, ballWriter = ballWriter).apply {
        stateNow = { telemetry.refreshBattleInputFast()?.second }
    }

    var ball: GameLastBall? = null
        internal set
    override val lastBall get() = ball?.current
    override fun throwBall() { ball?.throwBall() }

    override val busy get() = controller.isBusy
    override val menuCursor get() = controller.menuCursor
    override val gameSilent get() = silent()
    override val canSwitch get() = controller.switchAddrs != null
    val gameState get() = controller.gameState
    val holdPicture get() = controller.holdFrame
    val quietPress get() = controller.muteGame

    fun poll() {
        telemetry.refreshBattleInputFast()?.let { state ->
            controller.onState(state.first, state.second, telemetry.battleMenuCursor())
            stateObserved(state.second)
            turnObserved(state.second, controller.menuCursor)
            val waiting = retryUnshownBattle && state.second != BATTLE_INPUT_NONE && !telemetry.snapshot.value.showsBattle
            if (state != lastState || waiting) { lastState = state; changed() }
        }
    }

    /** [pollNow]: the host's schedule says check the battle now (iOS: [TelemetryCadence]); else every 4th frame. */
    fun keys(held: Int, pollNow: Boolean = frames++ % 4 == 0): Int {
        if (pollNow) poll()
        controller.tick()
        return if (exclusive) script else held or script
    }

    /** Only detected addresses enable switching; disconnected samples retain the last trusted mapping. */
    fun sampled() {
        val snapshot = telemetry.snapshot.value
        // CFRU's "run away?" on a shiny foe (Unbound): a GBA question - the Game Boy and DS games read shinies too, and ask nothing.
        controller.runAsksFirst = !snapshot.game.isGameBoyGame && !snapshot.game.isDsGame && snapshot.battleOpponent.any { it.shiny }
        if (!snapshot.connected) return
        controller.gen1 = snapshot.game.isGen1 || snapshot.game.isGen2
        controller.cursorAddrs = telemetry.knownCursorAddrs()?.let { (action, move) ->
            BattleInputController.CursorAddrs(action, move,
                if (snapshot.game == GameKind.ELITE_REDUX) BattleInputController.MenuCells.ELITE_REDUX
                else BattleInputController.MenuCells.GEN3)
        }
        controller.switchAddrs = battleSwitchAddrsFor(telemetry, snapshot.game, romCode, romRev)
    }

    override fun selectAction(actionIndex: Int) = controller.selectAction(actionIndex)
    override fun selectMove(moveIndex: Int) = controller.selectMove(moveIndex)
    override fun back() = controller.back()
    override fun switchTo(personality: Long) = controller.switchTo(personality)
    override fun switchTo(personality: Long, slot: Int) = controller.switchTo(personality, slot)
    fun cancel() = controller.cancel()
}
