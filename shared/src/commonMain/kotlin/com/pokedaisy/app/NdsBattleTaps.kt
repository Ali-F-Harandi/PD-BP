package com.pokedaisy.app

import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.concurrent.Volatile

/**
 * BATTLE BUTTONS on a DS game (HeartGold / SoulSilver, Platinum, Black / White): a pick is the game's own touch-screen
 * button pressed with the stylus - FIGHT, then the move's card once the move panel has slid in; BAG / POKéMON / RUN where
 * the battle draws them ([Layout]: each game's panels, their middles). Steps run on the emu thread, one frame each
 * ([tick], before the frame), so the stylus stays down for whole frames at any speed. The battle's state ([onState]: the
 * fast poll's BATTLE_INPUT_*) says when the move panel is up.
 */
class NdsBattleTaps(private val touch: (down: Boolean, x: Int, y: Int) -> Unit) {
    /** Where a game's battle panels have their buttons (touch-screen pixels). */
    class Layout(
        /** FIGHT, BAG, POKéMON, RUN on the command panel. */
        val actions: List<Pair<Int, Int>>,
        /** The move panel's four cards (left to right, then down) and its way back. */
        val moves: List<Pair<Int, Int>>,
        val cancel: Pair<Int, Int>,
        /** The party screen's six panels (left to right, then down) and the SHIFT a panel opens; null = no switch here. */
        val partySlots: List<Pair<Int, Int>>? = null,
        val shift: Pair<Int, Int>? = null,
        /** Frames the party screen is reported up before its panels take a touch, with a margin ([PARTY_SETTLE]). */
        val partySettle: Int = PARTY_SETTLE,
        /** The bag's and the party screen's return arrow; null = BACK can't close them. */
        val screenBack: Pair<Int, Int>? = null,
        /** The battle bag ([throwBall]); null = LAST BALL doesn't press it here. */
        val bag: BagTaps? = null,
        /** A double battle's target screen: its four boxes (the foes over the player's two, each row as the battle is seen
         * from behind the player's side; [selectTarget]), its CANCEL where the move panel has its own; null = not mapped. */
        val targets: List<Pair<Int, Int>>? = null,
    )

    /** Where the battle bag has its buttons (Platinum's battle_bag.c touch rects, their middles). */
    class BagTaps(
        /** The first screen's Poke Balls pocket and LAST USED ITEM. */
        val ballPocket: Pair<Int, Int>,
        val lastUsed: Pair<Int, Int>,
        /** A pocket page's six panels (left to right, then down). */
        val slots: List<Pair<Int, Int>>,
        /** The item page's USE. */
        val use: Pair<Int, Int>,
    )

    /** The running game's panels ([layoutFor]); set before its battles. */
    @Volatile var layout: Layout = GEN4

    /** Whether the battle's own panel (the commands, the moves, a target) takes a tap yet, asked on the emu thread. Origin
     * HeartGold reports a panel up to 40 frames before it does and drops a tap made meanwhile, so the pick needed a second. */
    @Volatile var takesTaps: () -> Boolean = { true }
    private var readyState = 0

    private sealed class Step {
        /** The stylus at ([x], [y]) for [frames] frames, then lifted for [gap]. */
        class Tap(val x: Int, val y: Int, val frames: Int = TAP_FRAMES, val gap: Int = GAP_FRAMES) : Step()
        /** Waits (at most [READY_FRAMES]) until the battle panel takes a tap ([takesTaps]). The pick is dropped if that panel
         * goes meanwhile: a second quick tap on a move would press FIGHT for a double's other Pokémon. */
        data object Ready : Step()
        /** Waits (at most [timeout] frames) for the battle to report [state] for [settle] frames in a row (Black / White's
         * move panel says so for 3 frames between its two slides, which take no touch). */
        class WaitFor(val state: Int, val settle: Int = SETTLE_FRAMES, val timeout: Int = WAIT_FRAMES) : Step()
        /** Nothing for [frames] frames. */
        class Wait(val frames: Int) : Step()
        /** If the battle still reports [state], these steps next (a switch's taps once more); else nothing. */
        class IfStill(val state: Int, val then: List<Step>) : Step()
    }

    private val steps = ArrayDeque<Step>()
    private var frames = 0
    private var phase = 0
    private var held = false
    @Volatile private var state = 0
    /** Frames the battle has reported [state] ([tick]'s count). */
    @Volatile private var stateFrames = 0
    private val lock = SynchronizedObject()

    /** A pick is still being pressed: the buttons wait. */
    val busy: Boolean get() = synchronized(lock) { steps.isNotEmpty() }

    /** The fast poll's battle state (emu thread). */
    fun onState(state: Int) {
        if (state != this.state) stateFrames = 0
        this.state = state
    }

    /** 0 FIGHT (the move panel opens), 1 BAG, 2 POKéMON, 3 RUN. */
    fun selectAction(index: Int) = layout.actions.getOrNull(index)?.let { queue(listOf(Step.Ready, Step.Tap(it.first, it.second))) }

    /** FIGHT and move [index] (0-3: the panel's 2 x 2, left to right then down), or just the move with the panel up. */
    fun selectMove(index: Int) {
        val l = layout
        val move = l.moves.getOrNull(index) ?: return
        val pick = Step.Tap(move.first, move.second)
        queue(
            if (state == BATTLE_INPUT_MOVE_SELECT) listOf(Step.Ready, pick)
            else listOf(Step.Ready, Step.Tap(l.actions[0].first, l.actions[0].second), Step.WaitFor(BATTLE_INPUT_MOVE_SELECT), Step.Ready, pick),
        )
    }

    /** A double battle's target screen: box [box] of [Layout.targets] (0 / 1 the foes, 2 / 3 the player's side). Its boxes
     * slide in after the move's tap and take a touch from 6 frames on (headless on HeartGold, Origin HeartGold and Platinum), so a tap
     * that quick waits [TARGET_SETTLE] from the screen's report. */
    fun selectTarget(box: Int) {
        val t = layout.targets?.getOrNull(box) ?: return
        val tap = Step.Tap(t.first, t.second)
        val wait = TARGET_SETTLE - stateFrames
        queue(if (wait > 0) listOf(Step.Wait(wait), Step.Ready, tap) else listOf(Step.Ready, tap), screen = BATTLE_INPUT_TARGET_SELECT)
    }

    /**
     * POKéMON, then the party screen's panel at [place] (0 top left, 1 top right, then down: the battle's own order) and the SHIFT
     * it opens - or, with the party screen already up (after a faint), just the panel and SHIFT. The screen fades in for about
     * 50 frames after it's reported up and drops touches meanwhile (headless on HeartGold: a panel 45 frames after POKéMON did
     * nothing, 60 did), so the panel waits [PARTY_SETTLE]; if the screen is still up a second after SHIFT, the panel and SHIFT
     * once more.
     */
    fun switchTo(place: Int) {
        val l = layout
        val slot = l.partySlots?.getOrNull(place) ?: return
        val shift = l.shift ?: return
        val pick = listOf(Step.Tap(slot.first, slot.second), Step.Wait(SHIFT_FRAMES), Step.Tap(shift.first, shift.second))
        val again = listOf(Step.Wait(SWITCH_CHECK_FRAMES), Step.IfStill(BATTLE_INPUT_PARTY_OPEN, pick))
        val open = if (state == BATTLE_INPUT_PARTY_OPEN) emptyList()
            else listOf(Step.Ready, Step.Tap(l.actions[2].first, l.actions[2].second))
        queue(open + Step.WaitFor(BATTLE_INPUT_PARTY_OPEN, settle = l.partySettle) + pick + again, party = true)
    }

    /**
     * LAST BALL: BAG, then the bag's LAST USED ITEM ([how] LastUsed) or its Poke Balls pocket and the ball's panel, then USE.
     * The bag drops touches while it fades in ([Layout.partySettle] after it's reported up, like the party screen), and each of
     * its screens slides in after a tap (headless on Platinum, 2026-12-15: a panel 50 frames after the pocket and USE 40 after
     * the panel took; LAST USED's USE 50 after).
     */
    fun throwBall(how: com.pokedaisy.app.companion.data.DsBallThrow) {
        val l = layout
        val bag = l.bag ?: return
        val pick = when (how) {
            com.pokedaisy.app.companion.data.DsBallThrow.LastUsed -> listOf(Step.Tap(bag.lastUsed.first, bag.lastUsed.second), Step.Wait(BAG_SCREEN_FRAMES))
            is com.pokedaisy.app.companion.data.DsBallThrow.Slot -> {
                val slot = bag.slots.getOrNull(how.slot) ?: return
                listOf(Step.Tap(bag.ballPocket.first, bag.ballPocket.second), Step.Wait(BAG_SCREEN_FRAMES),
                    Step.Tap(slot.first, slot.second), Step.Wait(BAG_SCREEN_FRAMES))
            }
        }
        queue(listOf(Step.Ready, Step.Tap(l.actions[1].first, l.actions[1].second), Step.WaitFor(BATTLE_INPUT_BAG_OPEN, settle = l.partySettle)) +
            pick + Step.Tap(bag.use.first, bag.use.second))
    }

    /** The move panel's CANCEL, or the bag's / party screen's return arrow: back to FIGHT / BAG / RUN / POKéMON. The arrow
     * drops touches while its screen fades in, like the party's panels ([Layout.partySettle]), and sits where the command panel
     * has POKéMON, so it's tapped only while the screen BACK saw is still up. */
    fun back() {
        val l = layout
        when (val seen = state) {
            BATTLE_INPUT_MOVE_SELECT -> l.cancel.let { queue(listOf(Step.Ready, Step.Tap(it.first, it.second))) }
            BATTLE_INPUT_TARGET_SELECT -> if (l.targets != null) queue(listOf(Step.Ready, Step.Tap(l.cancel.first, l.cancel.second)), screen = seen)
            BATTLE_INPUT_BAG_OPEN, BATTLE_INPUT_PARTY_OPEN -> l.screenBack?.let {
                val tap = Step.IfStill(seen, listOf(Step.Tap(it.first, it.second)))
                val wait = l.partySettle - stateFrames
                queue(if (wait > 0) listOf(Step.Wait(wait), tap) else listOf(tap), screen = seen)
            }
        }
    }

    /** While a DS transition hold is active, cancel any in-flight tap and discard new picks until released. */
    fun setHeld(on: Boolean) {
        synchronized(lock) {
            held = on
            if (on) {
                if (steps.isNotEmpty()) touch(false, 0, 0)
                steps.clear()
                frames = 0
                phase = 0
            }
        }
    }

    fun cancel() {
        synchronized(lock) {
            if (steps.isNotEmpty()) touch(false, 0, 0)
            steps.clear()
            frames = 0
            phase = 0
        }
    }

    private fun queue(list: List<Step>, party: Boolean = false, screen: Int? = null) {
        synchronized(lock) {
            // Picks attempted during a transition hold are discarded immediately instead of replaying after release.
            if (held) return
            // One pick at a time: a second tap while one plays is dropped, as the GBA's controller does.
            if (steps.isNotEmpty()) return
            // A pick is made from the menu the battle shows: none up, nothing to press (a switch also from the party screen).
            // BACK from the bag or the party only on that screen: its arrow is POKéMON's place on the command panel.
            val ok = if (screen != null) state == screen
                else state == BATTLE_INPUT_ACTION_SELECT || state == BATTLE_INPUT_MOVE_SELECT || (party && state == BATTLE_INPUT_PARTY_OPEN)
            if (!ok) return
            steps.addAll(list)
            frames = 0
            phase = 0
        }
    }

    /** Emu thread, before each frame. */
    fun tick() {
        synchronized(lock) {
            if (stateFrames < Int.MAX_VALUE) stateFrames++
            if (held) return
            // Ready already: the tap goes down this frame, as it does in a game that never waits.
            if (steps.firstOrNull() == Step.Ready) {
                if (frames == 0) readyState = state
                if (state != readyState) { steps.clear(); frames = 0 }
                else if (takesTaps() || ++frames >= READY_FRAMES) next()
            }
            val step = steps.firstOrNull() ?: return
            when (step) {
                is Step.Tap -> {
                    // Down for [frames], up for [gap]: the game reads a press, then its release.
                    if (frames < step.frames) touch(true, step.x, step.y)
                    else if (frames == step.frames) touch(false, 0, 0)
                    if (++frames >= step.frames + step.gap) next()
                }
                is Step.WaitFor -> {
                    if (phase == 0) {
                        if (state == step.state) { phase = 1; frames = 0 }
                        else if (++frames >= step.timeout) { steps.clear(); frames = 0; phase = 0 }
                    } else if (state != step.state) { phase = 0; frames = 0 }
                    else if (++frames >= step.settle) next()
                }
                Step.Ready -> {}
                is Step.Wait -> if (++frames >= step.frames) next()
                is Step.IfStill -> {
                    next()
                    if (state == step.state) step.then.asReversed().forEach { steps.addFirst(it) }
                }
            }
        }
    }

    private fun next() {
        if (steps.isNotEmpty()) steps.removeFirst()
        frames = 0
        phase = 0
    }

    companion object {
        /** HeartGold / SoulSilver's panels (battle_input.c's, sampled headless) - Platinum's too: its battle_subscreen.c's
         * touch rects are the same (FIGHT 0x18-0x90 the whole width, BAG / POKéMON 0x90-0xC0 at the sides, RUN 0x98-0xC0
         * between; the cards 0x18-0x50 / 0x58-0x90, CANCEL 0x98-0xC0). */
        val GEN4 = Layout(
            actions = listOf(128 to 90, 40 to 170, 215 to 170, 128 to 170),
            moves = listOf(64 to 42, 192 to 42, 64 to 113, 192 to 113),
            cancel = 128 to 175,
            // The party screen's panels (two columns of three) and the SHIFT plate a panel opens (headless on HeartGold).
            partySlots = listOf(64 to 23, 192 to 23, 64 to 71, 192 to 71, 64 to 119, 192 to 119),
            shift = 128 to 80,
        )
        /** HeartGold / SoulSilver's and Platinum's: [GEN4] and the bag's and party screen's return arrow, bottom right
         * (headless on HeartGold and Origin HeartGold; Heartfelt Gold runs HeartGold's battle screens; on Platinum,
         * 2026-12-15, the arrow closed both, and a party panel 60 frames after POKéMON then SHIFT switched). */
        /** The battle bag of Platinum and HeartGold / SoulSilver (Platinum's battle_bag.c rects: pockets in two columns of two,
         * LAST USED ITEM and USE along the bottom left of the return arrow, a page's panels two columns of three; HeartGold's
         * bag the same places, headless 2026-12-15). */
        private val GEN4_BAG = BagTaps(
            ballPocket = 192 to 43, lastUsed = 104 to 172,
            slots = listOf(64 to 31, 192 to 31, 64 to 79, 192 to 79, 64 to 127, 192 to 127),
            use = 104 to 172,
        )
        /** A Gen 4 double battle's target screen: the foes' boxes over the player's two (headless on HeartGold, Origin
         * HeartGold and Platinum). */
        private val GEN4_TARGETS = listOf(64 to 39, 192 to 39, 64 to 118, 192 to 118)
        val HEARTGOLD = Layout(GEN4.actions, GEN4.moves, GEN4.cancel, GEN4.partySlots, GEN4.shift, screenBack = 236 to 172, bag = GEN4_BAG,
            targets = GEN4_TARGETS)
        /** Platinum's: [HEARTGOLD]'s (its own value, so the two can part). */
        val PLATINUM = Layout(HEARTGOLD.actions, HEARTGOLD.moves, HEARTGOLD.cancel, HEARTGOLD.partySlots, HEARTGOLD.shift,
            screenBack = HEARTGOLD.screenBack, bag = GEN4_BAG, targets = GEN4_TARGETS)
        /** Black / White's and their sequels' (headless in White and Black 2: FIGHT the big plate up top, BAG / RUN /
         * POKéMON along the bottom, the cards 2 x 2 from y 35, the return arrow bottom right). The party screen's panels and
         * the SHIFT a panel opens are HeartGold's places (headless on Black 2, 2026-11-30: a panel then SHIFT switched). It's
         * reported up 11 frames after POKéMON, but a panel tapped 66 frames after POKéMON was lost and one at 65 opened
         * another Pokémon's page; from 72 on each took: so 75 frames' settle (the panel at about 86; on Black, 2026-12-15, a panel
         * at 86 took). */
        val GEN5 = Layout(
            actions = listOf(128 to 80, 30 to 172, 222 to 172, 128 to 178),
            moves = listOf(63 to 56, 191 to 56, 63 to 104, 191 to 104),
            cancel = 230 to 175,
            partySlots = GEN4.partySlots,
            shift = GEN4.shift,
            partySettle = 75,
            // The bag's menu and Poke Balls pocket: Gen 4's places (Black, headless).
            bag = GEN4_BAG,
            // A double battle's target screen, its way back the moves' arrow (headless on Black and
            // Black 2: every box, the arrow; they take a tap from the frame the screen is reported).
            targets = listOf(63 to 45, 191 to 45, 63 to 92, 191 to 92),
        )

        /** The panels of the DS game with this header code: Black, White and their sequels' start IR, and Boundless
         * Black 2 is Black 2 under a code of its own; Platinum is CPU, Diamond / Pearl [com.pokedaisy.app.companion.data.DsPorts.isDiamondPearl]. */
        fun layoutFor(gameCode: String) = when {
            gameCode.startsWith("IR") || gameCode == com.pokedaisy.app.companion.data.BoundlessBlack2.CODE -> GEN5
            // Black 2's battle engine and its screens in a Platinum.
            gameCode == com.pokedaisy.app.companion.data.PlatinumReforged.CODE -> GEN5
            // Diamond / Pearl's battle screens are Platinum's places (headless in Diamond: FIGHT and a move, the bag's and
            // the party's return arrow, a party panel then SHIFT switched).
            gameCode.startsWith("CPU") || com.pokedaisy.app.companion.data.DsPorts.isDiamondPearl(gameCode) -> PLATINUM
            gameCode.startsWith("IPK") || gameCode.startsWith("IPG") -> HEARTGOLD
            else -> GEN4
        }

        private const val TAP_FRAMES = 3
        private const val GAP_FRAMES = 2
        /** After FIGHT the move panel slides in; its cards take a touch from the frame it's reported drawn (headless on
         * HeartGold: 7 frames after FIGHT, a tap then or 4 / 12 frames later all used the move). A few frames' margin. */
        private const val SETTLE_FRAMES = 4
        private const val WAIT_FRAMES = 120
        private const val READY_FRAMES = 120
        /** The party screen's fade (above): frames reported up before its panels take a touch, with a margin. */
        private const val PARTY_SETTLE = 60
        /** A panel's page (SHIFT) takes a touch 10 frames after the panel's (headless); a little more. */
        private const val SHIFT_FRAMES = 12
        private const val SWITCH_CHECK_FRAMES = 60
        /** The target screen's boxes from its report (above), with a margin. */
        private const val TARGET_SETTLE = 8
        /** A battle bag screen after the tap that opens it, before its panels take a touch (above), with a margin. */
        private const val BAG_SCREEN_FRAMES = 55
    }
}
