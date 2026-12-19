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

    override fun report(workNanos: Long, targetNanos: Long) {
        if (closed || workNanos <= 0L) return
        runCatching {
            if (targetNanos > 0L && targetNanos != target) {
                session.updateTargetWorkDuration(targetNanos)
                target = targetNanos
            }
            session.reportActualWorkDuration(workNanos)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { session.close() }
    }

    companion object {
        fun create(context: Context, targetNanos: Long): FrameHint? {
            val manager = context.getSystemService(PerformanceHintManager::class.java) ?: return null
            val session = manager.createHintSession(intArrayOf(Process.myTid()), targetNanos) ?: return null
            return Api31FrameHint(session, targetNanos)
        }
    }
}
