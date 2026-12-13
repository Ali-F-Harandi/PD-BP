package com.pokedaisy.app.wii

import android.os.SystemClock
import android.util.Log
import com.pokedaisy.app.companion.BattleInput
import com.pokedaisy.app.companion.data.MemoryReader
import com.pokedaisy.app.companion.data.PbrReader
import kotlin.concurrent.thread

/**
 * The companion's battle buttons in Battle Revolution (docs/plans/battle-revolution.md, "Steering"): writing the game's
 * cursor does nothing (milestone 2), so a pick walks the game's own menu with the Wii Remote's D-pad in a closed loop
 * on its focus byte - a press toward the button, read again, until the focus is on it - then A. The D-pad works in
 * pointer mode too; the pointer is taken off the screen first (it would move the focus back under it).
 *
 * The menus as the game lays them out (its focus byte's values): the action menu FIGHT (1) over POKéMON (2) and GIVE IN
 * (3); the moves 1 2 over 3 4. [press] holds a button for [HOLD_MS] (the game reads keys once a frame; a 1-frame press
 * can be missed), then lets go for [GAP_MS] before the next read. Left alone a few seconds the game turns its camera and
 * hides the menu, and the next press only brings it back (found on the emulator, 2026-11-25): a direction that was eaten
 * is pressed again by the loop, and an A that leaves the game on the same menu, its cursor still on the button, is
 * pressed again after [CONFIRM_FRAMES] - safe, since A can only pick that button.
 */
internal class PbrBattleInput(
    private val memory: MemoryReader,
    /** Holds these Wii Remote buttons (0 = let go): the activity's own presses are OR'ed with them. */
    private val hold: (Int) -> Unit,
    /** Takes the pointer off the screen. */
    private val pointerOff: () -> Unit,
    /** The game's frames run ([WiiNative.frames]): waits count the game's time, which slows with the device. */
    private val frames: () -> Long = { SystemClock.uptimeMillis() * 60 / 1000 },
) : BattleInput {
    @Volatile private var steering = false
    /** The game's cursor, as [menuCursor] numbers, from [poll]. */
    @Volatile private var cursor = -1

    override val busy: Boolean get() = steering

    override val menuCursor: Int get() = cursor

    /** Reads the game's cursor for [menuCursor] (the activity's sample thread, a few times a second). */
    fun poll() {
        cursor = runCatching { cursorNow() }.getOrDefault(-1)
    }

    private fun focus(): Int = runCatching { PbrReader.focus(memory) + 1 }.getOrDefault(0)
    private fun selection(): Int = runCatching { PbrReader.selection(memory) }.getOrDefault(-1)

    /** The focus as the companion numbers its buttons: FIGHT 0, POKéMON 2, GIVE IN 3; a move 0-3. */
    private fun cursorNow(): Int {
        val f = focus()
        return when (selection()) {
            PbrReader.SELECTING_ACTION -> ACTION_OF_FOCUS[f] ?: -1
            PbrReader.SELECTING_MOVE -> if (f in 1..4) f - 1 else -1
            else -> -1
        }
    }

    override fun selectAction(actionIndex: Int) {
        val target = FOCUS_OF_ACTION[actionIndex] ?: return
        steer("action $actionIndex") { waitFor(PbrReader.SELECTING_ACTION) && pick(PbrReader.SELECTING_ACTION, target, ACTION_PLACES) }
    }

    override fun selectMove(moveIndex: Int) {
        if (moveIndex !in 0..3) return
        steer("move $moveIndex") {
            if (selection() == PbrReader.SELECTING_ACTION && !pick(PbrReader.SELECTING_ACTION, 1, ACTION_PLACES)) return@steer false
            waitFor(PbrReader.SELECTING_MOVE) && pick(PbrReader.SELECTING_MOVE, moveIndex + 1, MOVE_PLACES)
        }
    }

    override fun back() = steer("back") { press(WiiNative.Button.B); true }

    override val canSwitch: Boolean get() = true

    /**
     * POKéMON, then the Pokemon with [personality] on the game's party screen, then SHIFT: the screen lists the party in
     * battle order (the one out first; a switch swaps places), read from the context's partyOrder, so its place is found
     * there; its sub-menu opens on SHIFT. Each step waits for the game to show the next (the last-menu byte, the
     * selection state). A Pokemon that can't come in (out already, fainted) the game refuses on its own screen.
     */
    override fun switchTo(personality: Long) = steer("switch") {
        // After a faint the game opens the screen itself, in the turn's state: its own flag says it's up.
        val forced = selection() != PbrReader.SELECTING_ACTION && selection() != PbrReader.SELECTING_PARTY
        if (selection() == PbrReader.SELECTING_ACTION && !pick(PbrReader.SELECTING_ACTION, 2, ACTION_PLACES)) return@steer false
        if (!waitUntil { lastMenu() == PbrReader.MENU_PARTY && (selection() == PbrReader.SELECTING_PARTY || partyScreen()) }) return@steer false
        val record = runCatching { PbrReader.read(memory).party.indexOfFirst { it.personality == personality } }.getOrDefault(-1)
        val place = runCatching { PbrReader.partyOrder(memory).indexOf(record) }.getOrDefault(-1)
        if (record < 0 || place < 0) return@steer false
        // The list: walk to the place, A until its sub-menu is up.
        walk(place + 1, PARTY_PLACES) { lastMenu() == PbrReader.MENU_PARTY } &&
            confirm(place + 1) { lastMenu() != PbrReader.MENU_PARTY } &&
            // The sub-menu: SHIFT (1), A until the screen closes - after a faint (no state of its own to leave), until the
            // Pokemon is out, its send-out given time.
            walk(1, SUBMENU_PLACES) { lastMenu() != PbrReader.MENU_PARTY } &&
            if (forced) confirm(1, SEND_OUT_FRAMES) { outPersonality() == personality }
            else confirm(1) { selection() != PbrReader.SELECTING_PARTY }
    }

    private fun partyScreen(): Boolean = PbrReader.partyScreen(memory)

    /** The player's battler's personality (0 unread). */
    private fun outPersonality(): Long = runCatching { PbrReader.read(memory).battleMons[0].personality }.getOrDefault(0L)

    private fun lastMenu(): Int = runCatching { PbrReader.lastMenu(memory) }.getOrDefault(-1)

    /** Until [ready] (polled every 50 ms), for [WAIT_FRAMES] of the game's frames (at most [WAIT_CAP_MS]: a paused game). */
    private fun waitUntil(gameFrames: Int = WAIT_FRAMES, ready: () -> Boolean): Boolean {
        val start = frames()
        val cap = SystemClock.uptimeMillis() + WAIT_CAP_MS
        while (frames() - start < gameFrames && SystemClock.uptimeMillis() < cap) {
            if (ready()) return true
            SystemClock.sleep(50)
        }
        return ready()
    }

    /** Walks the focus to [target] by its [places] while [on] holds; true once there. */
    private fun walk(target: Int, places: Map<Int, Pair<Float, Int>>, on: () -> Boolean): Boolean {
        val to = places[target] ?: return false
        repeat(MAX_STEPS) {
            if (!on()) return false
            val now = focus()
            if (now == target) return true
            press(direction(places[now], to))
        }
        return false
    }

    /** A on [target], again while the game hasn't [left] with its focus still there (an A that only woke the menu). */
    private fun confirm(target: Int, frames: Int = CONFIRM_FRAMES, left: () -> Boolean): Boolean {
        repeat(3) {
            press(WiiNative.Button.A)
            if (waitUntil(frames, left)) return true
            if (focus() != target) return false
        }
        return false
    }

    private fun direction(at: Pair<Float, Int>?, to: Pair<Float, Int>): Int = when {
        // Nothing focused: any direction puts the cursor on the menu.
        at == null -> WiiNative.Button.UP
        to.second < at.second -> WiiNative.Button.UP
        to.second > at.second -> WiiNative.Button.DOWN
        to.first < at.first -> WiiNative.Button.LEFT
        else -> WiiNative.Button.RIGHT
    }

    /** Runs [walk] on a thread of its own, one at a time; [busy] meanwhile. */
    private fun steer(what: String, job: () -> Boolean) {
        if (steering) return
        steering = true
        thread(name = "pokedaisy-wii-steer") {
            try {
                pointerOff()
                val ok = job()
                if (com.pokedaisy.app.BuildConfig.DEBUG) Log.d(TAG, "steer $what: ${if (ok) "done" else "gave up"}")
            } finally {
                hold(0)
                poll()
                steering = false
            }
        }
    }

    /** Until the battle is waiting on [state] (a menu takes a moment to open). */
    private fun waitFor(state: Int): Boolean = waitUntil { selection() == state }

    /** On the [menu] (a selection state), walks the focus to [target] by its [places] (column, row), then A until the
     * game leaves the menu. */
    private fun pick(menu: Int, target: Int, places: Map<Int, Pair<Float, Int>>): Boolean =
        walk(target, places) { selection() == menu } && confirm(target) { selection() != menu }

    private fun press(bits: Int) {
        hold(bits)
        SystemClock.sleep(HOLD_MS)
        hold(0)
        SystemClock.sleep(GAP_MS)
    }

    private companion object {
        const val TAG = "pokedaisy/wii"
        const val HOLD_MS = 60L
        const val GAP_MS = 90L
        /** A menu's opening, and an A's taking, in the game's frames (headless: ~40 for the party screen). */
        const val WAIT_FRAMES = 240
        const val CONFIRM_FRAMES = 120
        /** A faint's SHIFT: the new Pokemon is out within this (headless: under 300). */
        const val SEND_OUT_FRAMES = 420
        const val WAIT_CAP_MS = 15_000L
        const val MAX_STEPS = 16

        /** BattleInput's action numbers (FIGHT 0, BAG 1, POKéMON 2, RUN 3) to the game's focus values; no BAG in PBR. */
        val FOCUS_OF_ACTION = mapOf(0 to 1, 2 to 2, 3 to 3)
        val ACTION_OF_FOCUS = FOCUS_OF_ACTION.entries.associate { (k, v) -> v to k }

        /** Where each button sits (column, row): FIGHT across the top, POKéMON and GIVE IN under it. */
        val ACTION_PLACES = mapOf(1 to (0.5f to 0), 2 to (0f to 1), 3 to (1f to 1))
        val MOVE_PLACES = mapOf(1 to (0f to 0), 2 to (1f to 0), 3 to (0f to 1), 4 to (1f to 1))
        /** The party screen's six places, two columns (the right one set a little lower), three rows. */
        val PARTY_PLACES = (1..6).associateWith { f -> ((f - 1) % 2).toFloat() to (f - 1) / 2 }
        /** A party slot's sub-menu: SHIFT, SUMMARY, CHECK MOVES in a row. */
        val SUBMENU_PLACES = mapOf(1 to (0f to 0), 2 to (1f to 0), 3 to (2f to 0))
    }
}
