package com.pokedaisy.app

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Debug builds only: logs the main thread's stack whenever it stops for [STALL_MS] or more (`adb logcat -s pokedaisy/stall`),
 * once a stall, with how long it lasted. A file or ROM read on the main thread shows here long before it's an ANR (Android
 * gives up at 5 s): the library once hashed whole ROM hacks while drawing its tiles (the Thor, 2026-11-30). StrictMode's
 * disk-read check would flag every settings read too; this one flags only what a player would feel.
 */
object UiStallWatch {
    private const val TAG = "pokedaisy/stall"
    private const val STALL_MS = 300L
    private const val TICK_MS = 100L

    fun start(context: Context) {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        val main = Handler(Looper.getMainLooper())
        val answered = java.util.concurrent.atomic.AtomicLong(SystemClock.uptimeMillis())
        Thread({
            // The last answer a stall was logged after: one line a stall, however long it lasts.
            var reported = -1L
            while (true) {
                main.post { answered.set(SystemClock.uptimeMillis()) }
                Thread.sleep(TICK_MS)
                val since = answered.get()
                val late = SystemClock.uptimeMillis() - since
                if (late >= STALL_MS && reported != since) {
                    reported = since
                    val stack = Looper.getMainLooper().thread.stackTrace.take(40).joinToString("\n") { "    at $it" }
                    android.util.Log.w(TAG, "main thread stopped $late ms (and counting):\n$stack")
                }
            }
        }, "pokedaisy-stall-watch").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }
}
