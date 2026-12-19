@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.pokedaisy.app.game

import kotlinx.atomicfu.atomic
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.autoreleasepool
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.NSLog
import platform.Foundation.NSQualityOfServiceUserInteractive
import platform.Foundation.NSThread
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.QuartzCore.CACurrentMediaTime
import kotlin.concurrent.Volatile

/**
 * Owns the single dedicated background emulator thread for iOS, matching Android's `EmulatorEngine`
 * and `pk_api.h`'s single-emu-thread contract (as well as future ANGLE GL context thread affinity).
 *
 * Locking rule (deadlock-free): the emulator thread never blocks waiting on the main thread. Main
 * and helper threads may park the loop or submit bounded synchronous transactions to run between
 * frames on the emulator thread (including while paused).
 */
class IosEmulatorLoop(
    private val name: String = "pokedaisy-emu",
    private val acquireCoreLock: Boolean = true,
    private val onStart: () -> Boolean,
    private val onStartFailed: () -> Unit = {},
    private val onTick: (nowSeconds: Double, shouldYield: () -> Boolean) -> Unit,
    private val onResumed: () -> Unit = {},
    private val onStop: () -> Unit = {},
    private val shouldContinue: () -> Boolean = { false },
    private val nowSeconds: () -> Double = { CACurrentMediaTime() },
) {
    private enum class State { IDLE, STARTING, RUNNING, STOPPING, STOPPED }

    private enum class TxState { QUEUED, RUNNING, COMPLETED, CANCELLED }

    private class Transaction<T>(val deadline: Double, val block: () -> T) {
        var result: T? = null
        var error: Throwable? = null
        var state = TxState.QUEUED
    }

    private val condition = NSCondition()
    @Volatile private var state = State.IDLE
    @Volatile private var yieldRequested = false
    @Volatile private var emuThread: NSThread? = null
    private val runningTxWaits = atomic(0)
    internal val runningTxWaitPasses: Int get() = runningTxWaits.value

    private var stopRequested = false
    private var parkCount = 0
    private var parked = false
    private var needsResumeReset = false
    private var vsyncPending = false
    private var vsyncTime = 0.0
    private var vsyncRequestedSeq = 0L
    private val vsyncProcessedSeq = atomic(0L)
    private val vsyncWaiters = atomic(0)
    private val transactions = ArrayDeque<Transaction<*>>()
    private val postedJobs = ArrayDeque<() -> Unit>()

    /** True while starting or running; false before [start], on failed start, or once stopping/stopped. */
    val isRunning: Boolean
        get() = state == State.STARTING || state == State.RUNNING

    /** True once [onStart] succeeded and before shutdown begins. */
    val isReady: Boolean
        get() = state == State.RUNNING

    /** True when the caller is executing on this loop's dedicated emulator thread. */
    val isEmuThread: Boolean
        get() = emuThread != null && NSThread.currentThread == emuThread

    fun start(): Boolean {
        condition.lock()
        val thread = try {
            if (state != State.IDLE) return false
            state = State.STARTING
            stopRequested = false
            parked = false
            vsyncPending = false
            updateYieldFlagLocked()
            NSThread(block = { runLoop() }).also {
                it.name = name
                it.qualityOfService = NSQualityOfServiceUserInteractive
                emuThread = it
            }
        } finally {
            condition.unlock()
        }
        thread.start()
        return true
    }

    /** Signals a display refresh timestamp from the presentation thread without blocking. */
    fun signalVsync(nowSeconds: Double): Long {
        condition.lock()
        return try {
            if (state != State.STARTING && state != State.RUNNING) return vsyncRequestedSeq
            vsyncTime = nowSeconds
            vsyncPending = true
            vsyncRequestedSeq++
            condition.signal()
            vsyncRequestedSeq
        } finally {
            condition.unlock()
        }
    }

    /** Queues asynchronous work to run between frames on the emulator thread. */
    fun post(job: () -> Unit): Boolean {
        condition.lock()
        return try {
            if (state != State.IDLE && state != State.STARTING && state != State.RUNNING) return false
            postedJobs.addLast(job)
            condition.signal()
            true
        } finally {
            condition.unlock()
        }
    }

    /**
     * Runs [block] synchronously on the emulator thread between frames (or inline if already on it).
     * Also serviced while the loop is parked (e.g. saving a resume state during [park]).
     * Returns null if the loop is stopped, fails to start, or [timeoutMs] expires before [block] starts.
     * Once the emulator thread starts executing [block], this waits for completion so callers never observe
     * a failure while [block] is still mutating emulator state.
     */
    fun <T> runSync(timeoutMs: Long = DEFAULT_WAIT_MS, block: () -> T): T? {
        if (isEmuThread) return block()
        val deadline = nowSeconds() + timeoutMs / 1000.0
        val tx = Transaction(deadline, block)
        condition.lock()
        try {
            if (state != State.STARTING && state != State.RUNNING) return null
            transactions.addLast(tx)
            updateYieldFlagLocked()
            condition.broadcast()
            while (tx.state == TxState.QUEUED && (state == State.STARTING || state == State.RUNNING)) {
                val left = deadline - nowSeconds()
                if (left <= 0.0) {
                    tx.state = TxState.CANCELLED
                    transactions.remove(tx)
                    updateYieldFlagLocked()
                    return null
                }
                condition.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(left))
            }
            if (tx.state == TxState.QUEUED) {
                tx.state = TxState.CANCELLED
                transactions.remove(tx)
                updateYieldFlagLocked()
                return null
            }
            while (tx.state == TxState.RUNNING) {
                runningTxWaits.incrementAndGet()
                condition.wait()
            }
            if (tx.state != TxState.COMPLETED) return null
            tx.error?.let { throw it }
            return tx.result
        } finally {
            condition.unlock()
        }
    }

    /**
     * Reference-counted pause barrier: requests the emulator thread to park at a frame boundary and
     * waits up to [timeoutMs] until it is parked. Safe to nest (e.g. pause + withState).
     * Returns true iff a park hold was acquired (caller must later call [unpark]); on timeout or shutdown,
     * rolls back the hold and returns false.
     */
    fun park(timeoutMs: Long = DEFAULT_WAIT_MS): Boolean {
        if (isEmuThread) return true
        val deadline = CACurrentMediaTime() + timeoutMs / 1000.0
        condition.lock()
        try {
            if (state == State.STOPPING || state == State.STOPPED) return false
            parkCount++
            updateYieldFlagLocked()
            condition.broadcast()
            if (state == State.IDLE) return true
            while (!parked && (state == State.STARTING || state == State.RUNNING)) {
                val left = deadline - CACurrentMediaTime()
                if (left <= 0.0) {
                    rollbackParkLocked()
                    return false
                }
                condition.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(left))
            }
            if (!parked) {
                rollbackParkLocked()
                return false
            }
            return true
        } finally {
            condition.unlock()
        }
    }

    private fun rollbackParkLocked() {
        if (parkCount > 0) parkCount--
        if (parkCount == 0) {
            needsResumeReset = true
        }
        updateYieldFlagLocked()
        condition.broadcast()
    }

    /** Releases one [park] hold; resumes frame execution once all holds are released. */
    fun unpark() {
        if (isEmuThread) return
        condition.lock()
        try {
            if (parkCount > 0) parkCount--
            if (parkCount == 0) {
                vsyncPending = false
                needsResumeReset = true
            }
            updateYieldFlagLocked()
            condition.broadcast()
        } finally {
            condition.unlock()
        }
    }

    /** Signals shutdown and waits up to [timeoutMs] for [onStop] and thread exit to complete. */
    fun stopAndJoin(timeoutMs: Long = DEFAULT_WAIT_MS): Boolean {
        val deadline = CACurrentMediaTime() + timeoutMs / 1000.0
        condition.lock()
        try {
            if (state == State.IDLE) {
                state = State.STOPPED
                postedJobs.clear()
                updateYieldFlagLocked()
                condition.broadcast()
                return true
            }
            stopRequested = true
            if (state == State.STARTING || state == State.RUNNING) state = State.STOPPING
            updateYieldFlagLocked()
            condition.broadcast()
            if (isEmuThread) return true
            while (state != State.STOPPED) {
                val left = deadline - CACurrentMediaTime()
                if (left <= 0.0) return false
                condition.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(left))
            }
            return true
        } finally {
            condition.unlock()
        }
    }

    /** Waits until [onStart] has finished (returns true if running, false if failed/stopped/timed out). */
    internal fun awaitStarted(timeoutMs: Long = DEFAULT_WAIT_MS): Boolean {
        if (isEmuThread) return state == State.RUNNING
        val deadline = CACurrentMediaTime() + timeoutMs / 1000.0
        condition.lock()
        try {
            while (state == State.STARTING) {
                val left = deadline - CACurrentMediaTime()
                if (left <= 0.0) return false
                condition.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(left))
            }
            return state == State.RUNNING
        } finally {
            condition.unlock()
        }
    }

    /** Waits until the emulator thread has finished processing vsync [seq] (for deterministic tests). */
    internal fun awaitVsync(seq: Long, timeoutMs: Long = DEFAULT_WAIT_MS): Boolean {
        val deadline = CACurrentMediaTime() + timeoutMs / 1000.0
        condition.lock()
        vsyncWaiters.incrementAndGet()
        try {
            while (vsyncProcessedSeq.value < seq && (state == State.STARTING || state == State.RUNNING)) {
                val left = deadline - CACurrentMediaTime()
                if (left <= 0.0) return false
                condition.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(left))
            }
            return vsyncProcessedSeq.value >= seq
        } finally {
            vsyncWaiters.decrementAndGet()
            condition.unlock()
        }
    }

    /** Lock-free check called between frames in a batch so park/transactions/stop preempt immediately. */
    fun shouldYield(): Boolean = yieldRequested

    private fun updateYieldFlagLocked() {
        yieldRequested = stopRequested || parkCount > 0 || transactions.isNotEmpty()
    }

    private fun <T> executeTransaction(tx: Transaction<T>) {
        var value: T? = null
        var failure: Throwable? = null
        try {
            value = tx.block()
        } catch (t: Throwable) {
            failure = t
        }
        condition.lock()
        try {
            tx.result = value
            tx.error = failure
            tx.state = TxState.COMPLETED
            updateYieldFlagLocked()
            condition.broadcast()
        } finally {
            condition.unlock()
        }
    }

    private fun runLoop() {
        autoreleasepool {
            if (acquireCoreLock) CoreOwner.acquire()
            var started = false
            try {
                started = runCatching { onStart() }.getOrElse {
                    NSLog("PokeDaisy: emu thread start failed: %s", it.message ?: it.toString())
                    false
                }
                if (!started) {
                    condition.lock()
                    try {
                        state = State.STOPPED
                        parked = false
                        while (transactions.isNotEmpty()) {
                            val pending = transactions.removeFirst()
                            if (pending.state == TxState.QUEUED) pending.state = TxState.CANCELLED
                        }
                        postedJobs.clear()
                        updateYieldFlagLocked()
                        condition.broadcast()
                    } finally {
                        condition.unlock()
                    }
                    runCatching { onStartFailed() }
                    return@autoreleasepool
                }
                condition.lock()
                try {
                    if (!stopRequested) {
                        state = State.RUNNING
                        condition.broadcast()
                    }
                } finally {
                    condition.unlock()
                }

                // A tick (vsync or continuous) goes before a posted job, but the next pick after a tick goes to
                // the posted jobs: when a tick takes longer than a refresh another vsync is always pending, and
                // posted work (telemetry samples, co-op, cancels) must not starve behind it.
                var jobsTurn = false
                while (true) {
                    var shouldExit = false
                    autoreleasepool {
                        var txToRun: Transaction<*>? = null
                        var postedToRun: (() -> Unit)? = null
                        var runVsync = false
                        var runContinuous = false
                        var tickTime = 0.0
                        var tickSeq = 0L
                        var didResume = false

                        condition.lock()
                        try {
                            while (true) {
                                if (stopRequested) {
                                    parked = false
                                    shouldExit = true
                                    break
                                }
                                if (transactions.isNotEmpty()) {
                                    val candidate = transactions.removeFirst()
                                    updateYieldFlagLocked()
                                    if (candidate.state == TxState.QUEUED) {
                                        if (nowSeconds() >= candidate.deadline) {
                                            candidate.state = TxState.CANCELLED
                                            condition.broadcast()
                                            continue
                                        }
                                        candidate.state = TxState.RUNNING
                                        condition.broadcast()
                                        txToRun = candidate
                                        break
                                    }
                                    continue
                                }
                                if (parkCount > 0) {
                                    vsyncPending = false
                                    if (!parked) {
                                        parked = true
                                        condition.broadcast()
                                    }
                                    condition.wait()
                                    continue
                                }
                                if (parked) {
                                    parked = false
                                    condition.broadcast()
                                }
                                if (needsResumeReset) {
                                    needsResumeReset = false
                                    didResume = true
                                }
                                if (postedJobs.isNotEmpty() && (jobsTurn || !vsyncPending)) {
                                    postedToRun = postedJobs.removeFirst()
                                    jobsTurn = false
                                    break
                                }
                                if (vsyncPending) {
                                    vsyncPending = false
                                    runVsync = true
                                    tickTime = vsyncTime
                                    tickSeq = vsyncRequestedSeq
                                    break
                                }
                                if (shouldContinue()) {
                                    runContinuous = true
                                    tickTime = nowSeconds()
                                    break
                                }
                                condition.wait()
                            }
                        } finally {
                            condition.unlock()
                        }

                        if (shouldExit) return@autoreleasepool

                        if (txToRun != null) {
                            executeTransaction(txToRun)
                            return@autoreleasepool
                        }
                        if (didResume) {
                            runCatching { onResumed() }
                        }
                        if (postedToRun != null) {
                            runCatching { postedToRun.invoke() }
                            return@autoreleasepool
                        }
                        if (runVsync || runContinuous) {
                            runCatching { onTick(tickTime, ::shouldYield) }
                            jobsTurn = true
                            if (runVsync) {
                                vsyncProcessedSeq.value = tickSeq
                                if (vsyncWaiters.value > 0) {
                                    condition.lock()
                                    try {
                                        condition.broadcast()
                                    } finally {
                                        condition.unlock()
                                    }
                                }
                            }
                        }
                    }
                    if (shouldExit) break
                }
            } finally {
                if (started) {
                    runCatching { onStop() }
                }
                condition.lock()
                try {
                    state = State.STOPPED
                    parked = false
                    while (transactions.isNotEmpty()) {
                        val pending = transactions.removeFirst()
                        if (pending.state == TxState.QUEUED) pending.state = TxState.CANCELLED
                    }
                    postedJobs.clear()
                    updateYieldFlagLocked()
                    condition.broadcast()
                } finally {
                    condition.unlock()
                }
                if (acquireCoreLock) CoreOwner.release()
            }
        }
    }

    /** Process-wide serialization for the single native PkApiCore instance (matching Android coreLock). */
    private object CoreOwner {
        private val condition = NSCondition()
        private var owned = false

        fun acquire() {
            condition.lock()
            try {
                while (owned) condition.wait()
                owned = true
            } finally {
                condition.unlock()
            }
        }

        fun release() {
            condition.lock()
            try {
                owned = false
                condition.broadcast()
            } finally {
                condition.unlock()
            }
        }
    }

    companion object {
        const val DEFAULT_WAIT_MS = 5_000L
    }
}
