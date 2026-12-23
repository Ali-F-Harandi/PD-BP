package com.pokedaisy.app

import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Who may run the native core: one emu thread at a time, in the whole process (there's one `g` in pokedaisy_jni.c).
 *
 * Held from before a loop's pkInit until after its pkDeinit. Waiting for "the last thread started" instead wasn't
 * enough: a start stopped while it still waited left a dead thread as the last one, so the next start waited for
 * nothing and opened its game while the first game's loop was still closing (that loop's pkDeinit then freed it).
 */
internal class CoreLease {
    private val permit = Semaphore(1, true)

    /** Waits up to [waitNanos] for the core, giving up as soon as [wanted] says no. True: the caller has it and must [release] it. */
    fun acquire(waitNanos: Long, wanted: () -> Boolean): Boolean {
        val end = System.nanoTime() + waitNanos
        while (wanted()) {
            val left = end - System.nanoTime()
            val got = runCatching { permit.tryAcquire(left.coerceIn(0, STEP_NANOS), TimeUnit.NANOSECONDS) }.getOrDefault(false)
            if (got) {
                if (wanted()) return true
                permit.release()
                return false
            }
            if (left <= 0) return false
        }
        return false
    }

    fun release() = permit.release()

    private companion object {
        /** How often a waiting thread looks whether it's still wanted (stop() joins it on the UI thread). */
        const val STEP_NANOS = 100_000_000L
    }
}
