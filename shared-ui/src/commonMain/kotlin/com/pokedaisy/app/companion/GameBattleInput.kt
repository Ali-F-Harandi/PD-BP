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
    private val reader: MemoryReader = InProcessReader,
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
                else BattleInputController.MenuCells.GEN3,
                target = targetCursor(telemetry.knownDoubles()))
        }
        controller.doubles = snapshot.isDoubleBattle
        controller.switchAddrs = battleSwitchAddrsFor(telemetry, snapshot.game, romCode, romRev)
    }

    // The target cursor and the move table, found once per handler (the ROM's code: TargetCursor), and the engine's rule.
    private var targetFor: Gen3Doubles? = null
    private var targetAt = 0L
    private var movesAt = 0L
    private var rule = Gen3TargetRule.RETAIL
    private fun targetCursor(doubles: Gen3Doubles?): Long {
        val d = doubles ?: return 0L
        if (d != targetFor) {
            targetFor = d
            rule = d.rule
            val read = { addr: Long, size: Int -> runCatching { reader.readCoreMemory(addr, size) }.getOrNull() }
            targetAt = d.cursor.takeIf { it != 0L } ?: TargetCursor.find(d.handler, read) ?: 0L
            movesAt = TargetCursor.moveTable(d.handler, read) ?: 0L
            // A hack's rule goes by its moves' target bytes: without the table its screen isn't known, so it keeps the game's.
            if (movesAt == 0L && d.rule != Gen3TargetRule.RETAIL) targetAt = 0L
        }
        return targetAt
    }

    /** [move]'s target byte in the game's move table ([TargetCursor.moveTable]), 0 (one target) where it isn't read. */
    private fun moveTarget(move: Int): Int {
        if (movesAt == 0L || move <= 0) return 0
        val at = movesAt + move.toLong() * TargetCursor.MOVE_RECORD +
            TargetCursor.MOVE_TARGET_OFF
        return runCatching { reader.readCoreMemory(at, 1)[0].toInt() and 0xFF }.getOrDefault(0)
    }

    /** A Gen 3 double battle's buttons: the game's target cursor was found ([BattleInputController.playsDoubles], retail carts
     * and the hacks proven: [TelemetrySampler.knownDoubles]), so its target screen is picked on the companion ([selectTarget]). */
    override val doubles get() = controller.playsDoubles

    /** The Gen 3 target screen up now: the asking Pokémon's move in the cell the game's move cursor holds, and the boxes the
     * game's cursor can reach for it on this engine ([gen3TargetScreen]: the move's target byte, the engine's rule). */
    override val targetScreen: TargetScreen?
        get() {
            if (!doubles) return null
            val cell = controller.targetMove
            val battler = controller.targetBattler
            if (cell < 0 || battler < 0) return null
            val s = telemetry.snapshot.value
            val mon = s.battlePlayer.getOrNull(s.battlePlayerIds.indexOf(battler)) ?: return null
            val move = mon.moves.getOrNull(cell)?.id ?: return null
            return gen3TargetScreen(move, battler, s.battlePlayerIds, s.battleOpponentIds, rule, moveTarget(move))
        }

    /** The target screen's box [box]: steered there on the game's own cursor and taken ([BattleInputController.selectTarget]). */
    override fun selectTarget(box: Int) {
        if (targetScreen?.boxes?.contains(box) != true) return   // only a box the game's cursor can reach
        val s = telemetry.snapshot.value
        gen3TargetBattler(box, s.battlePlayerIds, s.battleOpponentIds).takeIf { it >= 0 }?.let(controller::selectTarget)
    }
    /** A double battle's second Pokémon choosing: its RUN is the companion's BACK (the buttons label it so), which is the
     * game's B there - back to the first one's command (headless on retail Emerald; RUN would only be refused in a trainer's
     * battle). */
    override fun selectAction(actionIndex: Int) {
        val s = telemetry.snapshot.value
        if (actionIndex == 3 && doubles && s.secondGoesBack()) controller.back()
        else controller.selectAction(actionIndex)
    }
    override fun selectMove(moveIndex: Int) = controller.selectMove(moveIndex)
    override fun back() = controller.back()
    override fun switchTo(personality: Long) = controller.switchTo(personality)
    override fun switchTo(personality: Long, slot: Int) = controller.switchTo(personality, slot)
    fun cancel() = controller.cancel()
}
