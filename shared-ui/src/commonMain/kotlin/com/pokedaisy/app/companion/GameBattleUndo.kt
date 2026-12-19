package com.pokedaisy.app.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
import com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * UNDO TURN (the Battle Cockpit's idea 17): each turn of a single battle starts with a state, kept in a small ring of
 * files beside BOSS RETRY's ([com.pokedaisy.app.companion.data.StateFiles.turnFile]), and UNDO TURN loads one back: the
 * battle at that turn's menu again. A turn starts when the game's action menu opens after the battle ran (BUSY / NONE in
 * between); moving between the battle's menus is the same turn. The ring empties when the battle ends, when another
 * state loads, or when the game changes. Its own load keeps the ring and BOSS RETRY's state (the battle's start).
 *
 * The battle input state comes in from the host's battle poll ([onState], live, between frames); the state is written
 * by the host where it may write one ([service]), so it never happens inside a frame.
 */
class GameBattleUndo(private val prefs: Prefs) {
    private val lock = SynchronizedObject()
    private var enabled = prefs.battleUndo

    /** Turns UNDO TURN can go back now (Compose state: the buttons' count). */
    var turns by mutableIntStateOf(0)
        private set

    /** Ring slot of the newest turn state, and how many the ring holds. */
    private var head = -1
    private var depth = 0
    /** The game sits at the menu of the newest turn state: UNDO goes one further back. */
    private var atNewest = false
    private var lastState = BATTLE_INPUT_NONE
    private var pending = false
    /** Our own load is on its way: the next action menu is that turn's, not a new one. */
    private var loading = false
    /** The load that comes next is ours ([afterLoad] keeps the ring). */
    private var ownLoad = false
    /** A rewind frame ran since the last [service]: its turns belong to a timeline that's gone, write none. */
    private var rewound = false
    /** The action menu's last cursor read (Gen 3's numbering, 3 = RUN), and whether the menu was left from RUN in a
     *  trainer's battle: the game says no and opens the same turn's menu again, no new turn. */
    private var actionCursor = -1
    private var refusedRun = false
    /** A turn's state is being written ([service]): [take] waits for the next tap. */
    private var capturing = false
    /** The ring before [take] picked (head, depth, at the newest's menu), for [loadFailed] to put back. */
    private var beforeTake: Triple<Int, Int, Boolean>? = null

    fun refresh() {
        enabled = prefs.battleUndo
        if (!enabled) clear()
    }

    fun set(on: Boolean) = synchronized(lock) {
        prefs.battleUndo = on
        enabled = on
        if (!on) clearLocked()
    }

    /**
     * The battle's input state as the host's poll reads it. [allowed]: UNDO TURN may work now (a GBA game, a single
     * battle, no co-op battle, not a NUZLOCKE run); otherwise the ring empties. [trainer]: a trainer's battle, where RUN
     * is refused; [cursor]: the action menu's cursor where the game's is known (Gen 3's numbering), else -1.
     */
    fun onState(state: Int, allowed: Boolean, trainer: Boolean = false, cursor: Int = -1) = synchronized(lock) {
        if (!enabled || !allowed || state == BATTLE_INPUT_NONE) {
            if (depth > 0 || pending || turns > 0) clearLocked()
            lastState = state
            return
        }
        if (state == BATTLE_INPUT_ACTION_SELECT && cursor >= 0) actionCursor = cursor
        if (state == BATTLE_INPUT_ACTION_SELECT && loading) {
            // The loaded turn's menu: that state is the newest already.
            loading = false
            atNewest = true
        } else if (state == BATTLE_INPUT_ACTION_SELECT && lastState !in MENUS) {
            // A refused RUN ("No! There's no running from a trainer battle!") comes back to the same turn's menu.
            if (!refusedRun) pending = true
            refusedRun = false
        } else if (state !in MENUS) {
            if (lastState == BATTLE_INPUT_ACTION_SELECT && trainer && actionCursor == RUN) refusedRun = true
            else if (!refusedRun) atNewest = false
        } else {
            refusedRun = false
        }
        lastState = state
        update()
    }

    /** Writes a pending turn state, where the host may write one: [capture] writes ring slot i, true on success. */
    fun service(capture: (Int) -> Boolean) {
        val slot = synchronized(lock) {
            if (rewound) {
                rewound = false
                pending = false
                return
            }
            if (!pending) return
            pending = false
            capturing = true
            (head + 1).mod(MAX_TURNS)
        }
        val ok = runCatching { capture(slot) }.getOrDefault(false)
        synchronized(lock) {
            capturing = false
            if (!ok || !enabled) return
            head = slot
            depth = (depth + 1).coerceAtMost(MAX_TURNS)
            atNewest = true
            update()
        }
    }

    /**
     * UNDO TURN pressed: the ring slot to load (the newest turn's start, or the one before while the game already sits at
     * the newest's menu), or null with nothing to go back to. The host loads it and then [afterLoad] keeps the ring.
     */
    fun take(): Int? = synchronized(lock) {
        // A turn's state still being written (iOS: the tap on the main thread, the write on the emulator's): the ring
        // would move under the pick, so this tap does nothing.
        if (turns <= 0 || capturing) return null
        beforeTake = Triple(head, depth, atNewest)
        if (atNewest) {
            head = (head - 1).mod(MAX_TURNS)
            depth--
        }
        atNewest = true
        loading = true
        ownLoad = true
        pending = false
        update()
        head
    }

    /** A state was loaded: ours keeps the ring (true), any other empties it. */
    fun afterLoad(): Boolean = synchronized(lock) {
        val own = ownLoad
        ownLoad = false
        if (!own) clearLocked()
        own
    }

    /** Our load didn't happen (refused, or the core turned it down): the ring is as it was before [take] picked. */
    fun loadFailed() = synchronized(lock) {
        ownLoad = false
        loading = false
        // The ring as it was before the pick: the game is still where it was, so no turn is lost to the next write.
        beforeTake?.let { (h, d, newest) -> head = h; depth = d; atNewest = newest }
        beforeTake = null
        update()
    }

    fun clear() = synchronized(lock) { clearLocked() }

    /** A rewind frame ran: the ring's turns are another timeline's (UNDO would go forward in time), so it empties, and no
     *  turn is written until the rewind stops. The host calls it on every rewind frame. */
    fun rewound() = synchronized(lock) {
        clearLocked()
        rewound = true
    }

    private fun clearLocked() {
        beforeTake = null
        head = -1
        depth = 0
        atNewest = false
        pending = false
        loading = false
        ownLoad = false
        refusedRun = false
        actionCursor = -1
        update()
    }

    private fun update() {
        turns = if (atNewest) depth - 1 else depth
    }

    companion object {
        /** How many turns back UNDO TURN reaches. */
        const val MAX_TURNS = 3
        /** RUN's place on the action menu (Gen 3's numbering). */
        private const val RUN = 3
        private val MENUS = setOf(BATTLE_INPUT_ACTION_SELECT, BATTLE_INPUT_MOVE_SELECT, BATTLE_INPUT_TARGET_SELECT,
            BATTLE_INPUT_PARTY_OPEN, BATTLE_INPUT_BAG_OPEN)
    }
}
