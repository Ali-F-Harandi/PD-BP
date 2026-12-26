package com.pokedaisy.app

import android.content.Context
import android.os.Build
import android.os.PerformanceHintManager
import android.os.Process
import androidx.annotation.RequiresApi

/**
 * ADPF (Android 12+): tells the system how long each game frame's own work took against the time it may take, so a
 * big.LITTLE scheduler keeps the emu thread where it can keep up. No ADPF type appears outside this file: the engine
 * holds a [FrameHint], and [PerformanceHintManager] is only touched by [Api31FrameHint], made behind the SDK check
 * (minSdk is 26 and the app isn't minified: an API 31 class named in EmulatorEngine / its GameRun would fail their
 * verification on Android 8 - 11, the classes the frame loop runs in).
 */
internal interface FrameHint : AutoCloseable {
    /** A frame's work ([workNanos]) against the time it may take now ([targetNanos]: shorter in FF). */
    fun report(workNanos: Long, targetNanos: Long)
}

internal object FrameHints {
    /** A session for the calling thread (the emu thread), or null (before Android 12, or none to be had). */
    fun forThisThread(context: Context?, targetNanos: Long): FrameHint? {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || targetNanos <= 0L) return null
        return runCatching { Api31FrameHint.create(context, targetNanos) }.getOrNull()
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private class Api31FrameHint(private val session: PerformanceHintManager.Session, private var target: Long) : FrameHint {
    private var closed = false
    private var workSum = 0L
    private var workCount = 0

    override fun report(workNanos: Long, targetNanos: Long) {
        if (closed || workNanos <= 0L) return
        val targetChanged = targetNanos > 0L && targetNanos != target
        workSum += workNanos
        workCount++
        // Batch ADPF reports (~8 frames = ~133 ms at 60 Hz) so we don't pay a Binder IPC to power-service every frame,
        // while still reporting immediately when target changes (FF toggle) or a frame nears the deadline.
        val nearDeadline = workNanos * 10 >= target * 8
        if (!targetChanged && workCount < REPORT_BATCH && !nearDeadline) return
        // A frame near its deadline goes in as itself: averaged with the quiet frames before it, the one ADPF should
        // boost for came in under the target and the clocks stayed down.
        val actual = if (nearDeadline) workNanos else workSum / workCount
        workSum = 0L
        workCount = 0
        runCatching {
            if (targetChanged) {
                session.updateTargetWorkDuration(targetNanos)
                target = targetNanos
            }
            session.reportActualWorkDuration(actual)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { session.close() }
    }

    companion object {
        private const val REPORT_BATCH = 8

        fun create(context: Context, targetNanos: Long): FrameHint? {
            val manager = context.getSystemService(PerformanceHintManager::class.java) ?: return null
            val session = manager.createHintSession(intArrayOf(Process.myTid()), targetNanos) ?: return null
            return Api31FrameHint(session, targetNanos)
        }
    }
}
