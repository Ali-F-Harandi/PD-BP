package com.pokedaisy.app.game

import com.pokedaisy.app.companion.data.*
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * Per-game work and field visibility shared by the two frame loops. Posting is thread safe; servicing,
 * scene observation, reset and close belong to the game thread, between frames. Render/audio pacing
 * stays with the host.
 */
class GameSession(
    private val calls: GameCalls,
    private val callSafe: () -> Boolean,
    private val failed: (String, Throwable) -> Unit,
) {
    private class FieldJob(val inBattle: Boolean, var delay: Int, val run: (GameCalls, Boolean) -> Unit) {
        var waited = 0
    }
    private class PostedJob(val forwardOnly: Boolean, val run: () -> Unit)
    private val lock = SynchronizedObject()
    private val posted = ArrayDeque<PostedJob>()
    private val fields = ArrayDeque<FieldJob>()
    private var open = true
    @Volatile var mapOpen = false
        private set
    @Volatile var menuOpen = false
        private set
    @Volatile var onField = false
        private set
    /**
     * What SMART fast-forward slows for outside battles: a menu screen ([menuOpen]) the player is using - a key held, or
     * one pressed or let go in the last [MENU_IN_USE_MS]. A screen the game plays by itself (a stone's evolution, the
     * credits, the Hall of Fame: each its own screen routine, so a "menu" to [FfMenuWatch]) runs fast; it slows the
     * moment the player presses a key in it. [menuOpen] itself stays what the scene speeds and the field jobs go by.
     */
    @Volatile var menuInUse = false
        private set
    private var lastPlayerKeys = 0
    private var playerInputAt = Long.MIN_VALUE / 2
    private var fieldFrames = 0
    private var screenPollTick = 0
    private var menuPollFrames = 0

    fun post(job: () -> Unit) = enqueue(PostedJob(false, job))

    /** A gameplay mutation can wait until the game runs forward again. */
    fun postForward(job: () -> Unit) = enqueue(PostedJob(true, job))

    private fun enqueue(job: PostedJob) = synchronized(lock) { if (open) posted.addLast(job) }
    fun requestField(inBattle: Boolean, delayFrames: Int = 0, run: (GameCalls, Boolean) -> Unit) =
        synchronized(lock) { if (open) fields.addLast(FieldJob(inBattle, delayFrames, run)) }

    enum class FrameWork { ADVANCING, HELD, REWINDING }

    /** Service worker callbacks and patches between frames. Field delays count only forward frames. */
    fun servicePending(work: FrameWork, gba: Boolean, gbOnField: () -> Boolean, applyPatches: () -> Unit = {}) {
        servicePosted(work)
        if (work == FrameWork.REWINDING) return
        applyPatches()
        if (work == FrameWork.ADVANCING) serviceField(gba, gbOnField())
    }

    /** Snapshot the batch: work posted by a callback waits until the next service pass. */
    fun servicePosted(work: FrameWork = FrameWork.ADVANCING) {
        val count = synchronized(lock) { posted.size }
        var next = 0
        repeat(count) {
            val job = synchronized(lock) {
                val candidate = if (open) posted.getOrNull(next) else null
                when {
                    candidate == null -> null
                    candidate.forwardOnly && work != FrameWork.ADVANCING -> {
                        next++
                        null
                    }
                    else -> posted.removeAt(next)
                }
            } ?: return@repeat
            runCatching(job.run).onFailure { failed("emu job failed", it) }
        }
    }

    /** Jobs wait up to 120 advancing frames for a safe GBA depth, then report their own call failure.
     * Skip this call while a host holds the core without advancing frames (co-op / rewind). */
    fun serviceField(gba: Boolean, gbOnField: Boolean) {
        val count = synchronized(lock) { fields.size }
        repeat(count) {
            val job = synchronized(lock) { if (open) fields.removeFirstOrNull() else null } ?: return@repeat
            if (job.delay > 0) {
                job.delay--
                requeue(job)
            } else if (gba && job.waited < CALL_WAIT_FRAMES && !callSafe()) {
                job.waited++
                requeue(job)
            } else {
                val busy = job.inBattle || if (gba) menuOpen || mapOpen else !gbOnField
                runCatching { job.run(calls, busy) }.onFailure { failed("field item job failed", it) }
            }
        }
    }

    private fun requeue(job: FieldJob) = synchronized(lock) { if (open) fields.addLast(job) }

    /** GBA watcher policy, including shops staying fast; the DS host supplies its existing menu read.
     * [pollInterval] throttles GBA callback polling (e.g., during fast-forward) once gMain is settled;
     * [RegionMapWatch] is always throttled to [MAP_POLL_INTERVAL] frames to reduce per-frame FFI traffic.
     * [playerKeys]: the player's own keys this frame (never the app's scripted presses), [nowMs] a monotonic clock, for
     * [menuInUse]; -1 = a host that doesn't say, where every menu counts as in use (SMART as before). */
    fun observeScreens(
        gba: Boolean,
        dsMenu: Boolean = false,
        reader: MemoryReader = InProcessReader,
        pollInterval: Int = 1,
        playerKeys: Int = -1,
        nowMs: Long = 0L,
    ) {
        observeScreensOnly(gba, dsMenu, reader, pollInterval)
        menuInUse = menuOpen && menuUsed(playerKeys, nowMs)
    }

    private fun menuUsed(keys: Int, nowMs: Long): Boolean {
        if (keys < 0) return true
        if (keys != 0 || keys != lastPlayerKeys) playerInputAt = nowMs
        lastPlayerKeys = keys
        return nowMs - playerInputAt < MENU_IN_USE_MS
    }

    private fun observeScreensOnly(gba: Boolean, dsMenu: Boolean, reader: MemoryReader, pollInterval: Int) {
        if (!gba) {
            mapOpen = false
            menuOpen = dsMenu
            return
        }
        val tick = screenPollTick++
        if (tick % MAP_POLL_INTERVAL == 0) {
            mapOpen = RegionMapWatch.isOpen(reader)
        }
        val interval = if (FfMenuWatch.settled) pollInterval.coerceAtLeast(1) else 1
        // The frames since the last poll go with it: FfMenuWatch learns the battle and re-checks gMain by frames.
        if (++menuPollFrames >= interval) {
            menuOpen = FfMenuWatch.tick(reader, menuPollFrames) && !ShopWatch.isOpen(reader) || dsMenu
            menuPollFrames = 0
        }
    }

    /**
     * Positive field detection; fades keep the prior value, field re-entry settles for twenty frames. [flying] (FREE
     * FLIGHT up): the controls are locked and nothing can open, so a new area's name sign doesn't read as a text box
     * over the field - the HUD stayed hidden through each sign and for twenty frames after it (the user's report,
     * 2026-11-22: it blinked out on every map crossing).
     */
    fun observeField(screen: Boolean, wideScene: Int, battleState: Int, holdPicture: Boolean, flying: Boolean = false) {
        if (wideScene == SCENE_FADE) return
        val field = screen && !holdPicture && battleState == BATTLE_INPUT_NONE &&
            (wideScene == -1 || wideScene == SCENE_FIELD || flying && (wideScene == SCENE_TEXT || wideScene == SCENE_OVERLAY))
        fieldFrames = if (field) (fieldFrames + 1).coerceAtMost(FIELD_SETTLE_FRAMES) else 0
        onField = fieldFrames >= FIELD_SETTLE_FRAMES
    }

    /** A new game cannot inherit delayed calls or field visibility from its predecessor. */
    fun reset() {
        close()
        synchronized(lock) { open = true }
    }

    fun close() {
        synchronized(lock) { open = false; posted.clear(); fields.clear() }
        mapOpen = false; menuOpen = false; menuInUse = false; lastPlayerKeys = 0; playerInputAt = Long.MIN_VALUE / 2
        onField = false; fieldFrames = 0; screenPollTick = 0; menuPollFrames = 0
    }

    companion object {
        private const val CALL_WAIT_FRAMES = 120
        private const val FIELD_SETTLE_FRAMES = 20
        private const val MAP_POLL_INTERVAL = 3
        /** How long after the player's last key a menu screen still counts as in use ([menuInUse]). */
        const val MENU_IN_USE_MS = 1500L
        private const val SCENE_FIELD = 0
        private const val SCENE_TEXT = 1
        private const val SCENE_OVERLAY = 2
        private const val SCENE_FADE = 5
    }
}
