package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.data.GameCalls
import com.pokedaisy.app.companion.data.ItemUseOutcome
import com.pokedaisy.app.companion.data.ItemUseResult
import com.pokedaisy.app.companion.data.Logs
import com.pokedaisy.app.companion.data.MemoryReader
import com.pokedaisy.app.companion.data.RepelRefill
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.activeRepelReader
import com.pokedaisy.app.game.GameSession
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/** Tracks the active Repel from samples and schedules at most one refill between game frames. */
class GameAutoRefill(private val prefs: Prefs, private val session: GameSession) {
    private val lock = SynchronizedObject()
    private var previousSteps = 0
    private var activeKind: Int? = null
    private var pending = false
    private var generation = 0
    private var enabled = prefs.repelRefill

    /** The refill the last sample made ready, while a Repel works. */
    private class Ready(
        val version: Int, val item: Int, val work: (GameCalls, Boolean) -> ItemUseOutcome,
        val read: ((MemoryReader) -> Int?)?, val used: (Int) -> Unit,
    )
    @Volatile private var ready: Ready? = null
    // [poll]'s own, on the emu thread.
    private var lastPollMs = Long.MIN_VALUE
    private var lastPolled = 0

    fun refresh() {
        enabled = prefs.repelRefill
        if (!enabled) reset()
    }

    fun set(on: Boolean) {
        prefs.repelRefill = on
        synchronized(lock) {
            enabled = on
            if (!on) {
                generation++
                pending = false
                ready = null
            }
        }
    }

    /**
     * A sample's count. With a Repel working, its refill is made ready here, for [poll] to put on between samples too.
     * [read]: the count alone, read cheaply on the emu thread (null = only the samples are gone by).
     */
    fun observe(
        snapshot: SnapshotView,
        steps: Int,
        prepare: (Pair<Int, Int>) -> ((GameCalls, Boolean) -> ItemUseOutcome)?,
        read: ((MemoryReader) -> Int?)? = null,
        used: (Int) -> Unit,
    ) {
        if (!snapshot.connected) return
        val (version, kind) = synchronized(lock) {
            if (steps == 0) activeKind = null
            else if (previousSteps == 0) activeKind = RepelRefill.kindOf(REPEL_KINDS, steps)
            previousSteps = steps
            if (pending) return   // one is on its way: [ready] stays for the count after it
            ready = null
            if (!enabled || snapshot.inBattle || steps <= 0) return
            val next = RepelRefill.pick(REPEL_KINDS, { id -> snapshot.items.any { it.itemId == id && it.quantity > 0 } }, activeKind)
                ?: return
            generation to next
        }
        val work = runCatching { prepare(kind) }.onFailure { Logs.w("repel refill preparation failed", it) }.getOrNull() ?: return
        val next = Ready(version, kind.first, work, read, used)
        synchronized(lock) { if (version == generation) ready = next }
        if (steps <= RepelRefill.REFILL_AT) start(next)
    }

    /**
     * The count between two samples, every [POLL_MS] while a Repel works: the host's emulator loop, after a frame. The
     * once-a-second sample alone missed the last [RepelRefill.REFILL_AT] steps in fast-forward (surfing at 4x is through
     * them in 0.7 s), and the Repel wore off. Each count is tried once; a sample tries again.
     */
    fun poll(nowMs: Long, reader: MemoryReader) {
        val now = ready ?: return
        val read = now.read ?: return
        if (lastPollMs != Long.MIN_VALUE && nowMs >= lastPollMs && nowMs - lastPollMs < POLL_MS) return
        lastPollMs = nowMs
        val steps = runCatching { read(reader) }.getOrNull() ?: return
        if (steps == lastPolled) return
        lastPolled = steps
        if (steps in 1..RepelRefill.REFILL_AT) start(now)
    }

    /** Queues [next], unless one is already on its way or the game or the switch has changed since. */
    private fun start(next: Ready) {
        synchronized(lock) {
            if (!enabled || pending || next.version != generation) return
            pending = true
        }
        attempt(next.version, next.item, next.work, next.used, STEP_FRAMES)
    }

    /** One try between frames; a NOT_NOW is tried again for up to a step's length ([left] frames): while the player keeps
     * walking, a Game Boy game's field is only free for a frame between two steps, which a try a second would miss. */
    private fun attempt(version: Int, item: Int, work: (GameCalls, Boolean) -> ItemUseOutcome, used: (Int) -> Unit, left: Int) {
        session.requestField(false) { calls, busy ->
            if (!synchronized(lock) { enabled && version == generation }) return@requestField
            val outcome = runCatching { work(calls, busy) }.onFailure { Logs.w("repel refill failed", it) }.getOrNull()
            if (outcome?.result == ItemUseResult.NOT_NOW && !busy && left > 0) attempt(version, item, work, used, left - 1)
            else if (finish(version, item, outcome)) used(item)
        }
    }

    private fun finish(version: Int, item: Int, outcome: ItemUseOutcome?): Boolean = synchronized(lock) {
        if (version != generation) return@synchronized false
        pending = false
        val ran = outcome?.result == ItemUseResult.USED
        if (ran) activeKind = item
        ran
    }

    private companion object {
        const val STEP_FRAMES = 20
        /** Four steps at 10x on the water. */
        const val POLL_MS = 50L
    }

    /** Jobs are invalidated before resetting or replacing the current game's memory. */
    fun reset() = synchronized(lock) {
        generation++
        previousSteps = 0
        activeKind = null
        pending = false
        ready = null
    }
}

/** The running game's Repel count for [GameAutoRefill.poll]: its reader and, on a GBA game, [items]' var, both as they are now. */
fun liveRepelSteps(items: ItemUse): ((MemoryReader) -> Int?)? {
    val read = activeRepelReader ?: return null
    val id = items.repelVar
    return { r -> read(r, id)?.let { if (id != null) items.repelSteps(it) else it } }
}
