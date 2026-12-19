package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.*
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.*

private object StagedSampler

/** Captures on [game] (the emulator thread between frames), decodes one immutable RAM image at a time on [worker],
 * then publishes and delivers on [deliver] (UI/main thread or [game]). A burst of requests is coalesced into one
 * follow-up; closing discards pending delivery. */
class GameSampler private constructor(
    private val prepareWork: () -> (() -> (() -> SnapshotView?))?,
    private val current: () -> Boolean,
    private val game: CoroutineDispatcher,
    private val after: (SnapshotView) -> Unit,
    private val asynchronous: Boolean,
    worker: CoroutineDispatcher,
    private val deliver: CoroutineDispatcher,
    @Suppress("UNUSED_PARAMETER") marker: StagedSampler,
) {
    constructor(
        prepare: () -> (() -> SnapshotView?)?,
        current: () -> Boolean,
        game: CoroutineDispatcher,
        after: (SnapshotView) -> Unit,
        asynchronous: Boolean = true,
        worker: CoroutineDispatcher = Dispatchers.Default,
        deliver: CoroutineDispatcher = game,
    ) : this(
        prepareWork = {
            prepare()?.let { work -> { val snap = work(); { snap } } }
        },
        current = current,
        game = game,
        after = after,
        asynchronous = asynchronous,
        worker = worker,
        deliver = deliver,
        marker = StagedSampler,
    )

    private val scope = CoroutineScope(SupervisorJob() + worker)
    private val closed = atomic(false)
    private val dispatchQueued = atomic(false)
    // Single atomic state machine combining in-flight reading + follow-up coalescing so releasing reading
    // and consuming a pending follow-up are strictly atomic (a concurrent request can never be dropped).
    private val readState = atomic(READ_IDLE)
    // Bumped by [restart]: a read begun before it can't end or follow up a read begun after it.
    private val epoch = atomic(0)
    private var timer: Job? = null

    private fun tryBeginReading(): Boolean {
        while (true) {
            when (readState.value) {
                READ_IDLE -> if (readState.compareAndSet(READ_IDLE, READ_ACTIVE)) return true
                READ_ACTIVE -> if (readState.compareAndSet(READ_ACTIVE, READ_AGAIN)) return false
                READ_AGAIN -> return false
            }
        }
    }

    private fun endRead(allowFollowUp: Boolean, began: Int): Boolean {
        if (began != epoch.value) return false
        while (true) {
            when (readState.value) {
                READ_IDLE -> return false
                READ_ACTIVE -> if (readState.compareAndSet(READ_ACTIVE, READ_IDLE)) return false
                READ_AGAIN -> if (readState.compareAndSet(READ_AGAIN, READ_IDLE)) return allowFollowUp
            }
        }
    }

    /** Safe from any thread (UI, timer, or emulator thread). Coalesces pending dispatches onto [game]. */
    fun requestOnGame() {
        if (closed.value) return
        if (!dispatchQueued.compareAndSet(false, true)) return
        scope.launch(game) {
            dispatchQueued.value = false
            request()
        }
    }

    fun request() {
        if (closed.value || !current()) return
        if (!tryBeginReading()) return
        val began = epoch.value
        fun endReading(allowFollowUp: Boolean) = endRead(allowFollowUp, began)
        val work = runCatching(prepareWork).onFailure { Logs.i("sample capture failed: $it") }.getOrNull()
        if (work == null) { endReading(allowFollowUp = false); return }
        fun decode(): (() -> SnapshotView?)? = try {
            if (closed.value) null else work()
        } catch (t: Throwable) {
            Logs.i("sample failed: $t"); null
        }
        if (!asynchronous) {
            val publish = decode()
            if (deliver === game) {
                finish(publish, began)
            } else {
                var scheduled = false
                try {
                    scope.launch(deliver) { finish(publish, began) }
                    scheduled = true
                } finally {
                    if (!scheduled) endReading(allowFollowUp = false)
                }
            }
        } else {
            var scheduled = false
            try {
                scope.launch {
                    val publish = decode()
                    if (closed.value) {
                        endReading(allowFollowUp = false)
                        return@launch
                    }
                    var delivered = false
                    try {
                        scope.launch(deliver) { finish(publish, began) }
                        delivered = true
                    } finally {
                        if (!delivered) endReading(allowFollowUp = false)
                    }
                }
                scheduled = true
            } finally {
                if (!scheduled) endReading(allowFollowUp = false)
            }
        }
    }

    private fun finish(publish: (() -> SnapshotView?)?, began: Int) {
        fun endReading(allowFollowUp: Boolean) = endRead(allowFollowUp, began)
        var canFollowUp = false
        val runAgain = try {
            if (!closed.value && current()) {
                val value = publish?.let {
                    runCatching(it).onFailure { err -> Logs.i("sample publish failed: $err") }.getOrNull()
                }
                if (!closed.value && current()) {
                    value?.let(after)
                    canFollowUp = true
                }
            }
            endReading(allowFollowUp = canFollowUp)
        } catch (t: Throwable) {
            endReading(allowFollowUp = false)
            throw t
        }
        if (runAgain && !closed.value) {
            if (deliver === game) request() else requestOnGame()
        }
    }

    /** Hosts with a frame-based cadence call [request] themselves; iOS uses this foreground-safe timer. */
    fun startPeriodic(millis: Long) {
        require(millis > 0)
        timer?.cancel()
        timer = scope.launch {
            while (isActive) { delay(millis); requestOnGame() }
        }
    }

    fun close() { closed.value = true; timer?.cancel(); scope.cancel() }

    /**
     * The host's game queue was cleared (the core stopped and starts again: HOME, another app). A dispatch or delivery
     * that was waiting in it never runs, and without this the sampler waited for it for good: the companion, HUD and
     * battle buttons kept the last sample until the game was closed (a player's report on Platinum, 1.7.0 beta 1).
     * Reads begun before this end without effect.
     */
    fun restart() {
        epoch.incrementAndGet()
        readState.value = READ_IDLE
        dispatchQueued.value = false
    }

    companion object {
        private const val READ_IDLE = 0
        private const val READ_ACTIVE = 1
        private const val READ_AGAIN = 2

        internal fun forCapture(
            telemetry: TelemetryStore,
            capture: () -> MemoryReader?,
            asynchronous: Boolean,
            game: CoroutineDispatcher,
            current: () -> Boolean,
            after: (SnapshotView) -> Unit,
            deliver: CoroutineDispatcher = game,
            worker: CoroutineDispatcher = Dispatchers.Default,
        ): GameSampler = GameSampler(
            prepareWork = {
                capture()?.let(telemetry::deferredDecode)?.let { decode ->
                    {
                        val pending = decode();
                        { pending?.let(telemetry::commit) }
                    }
                }
            },
            current = current,
            game = game,
            after = after,
            asynchronous = asynchronous,
            worker = worker,
            deliver = deliver,
            marker = StagedSampler,
        )

        fun forGame(
            telemetry: TelemetryStore,
            gameBoy: Boolean,
            nds: Boolean = false,
            game: CoroutineDispatcher,
            current: () -> Boolean,
            after: (SnapshotView) -> Unit,
            deliver: CoroutineDispatcher = game,
            worker: CoroutineDispatcher = Dispatchers.Default,
        ): GameSampler {
            val buffers = if (gameBoy) null else RamSnapshot.Buffers(nds)
            return forCapture(
                telemetry = telemetry,
                capture = { if (gameBoy) InProcessReader else RamSnapshot.capture(buffers!!) },
                asynchronous = !gameBoy,
                game = game,
                current = current,
                after = after,
                deliver = deliver,
                worker = worker,
            )
        }
    }
}
