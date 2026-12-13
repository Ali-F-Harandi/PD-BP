package com.pokedaisy.app

import android.content.Context
import android.util.Log
import com.pokedaisy.app.companion.data.BestEffortReport
import com.pokedaisy.app.companion.data.BestEffortShareQueue
import okio.Path.Companion.toOkioPath
import java.net.HttpURLConnection
import java.net.URL

/**
 * Android transport for shared [BestEffortShareQueue]: posts queued Firestore documents via [HttpURLConnection].
 */
object BestEffortShare {
    /** The Firestore document [BestEffortReport.shareFields] become. */
    internal fun body(r: BestEffortReport, appVersion: String): String? =
        BestEffortShareQueue.body(r, appVersion)

    /** The player said yes: queue [r] and try to send it now (off the UI thread). */
    fun share(context: Context, r: BestEffortReport) {
        val queued = synchronized(this) { BestEffortShareQueue.enqueue(context.filesDir.toOkioPath(), r, BuildConfig.VERSION_NAME) }
        if (queued) flush(context)
    }

    /** Sends what's queued (each activity's start); keeps what couldn't go out for the next time. */
    fun flush(context: Context) {
        val dir = context.applicationContext.filesDir.toOkioPath()
        if (!BestEffortShareQueue.hasQueued(dir)) return
        Thread({
            synchronized(this) {
                BestEffortShareQueue.flush(dir, ::post)
            }
        }, "pokedaisy-best-effort-share").apply { isDaemon = true; start() }
    }

    /** null = done with it (sent, or refused for good); else the reason to keep it queued. */
    private fun post(json: String): String? = try {
        val c = URL(BestEffortShareQueue.ENDPOINT).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(json.toByteArray()) }
        val code = c.responseCode
        c.disconnect()
        when {
            code in 200..299 -> null
            code in 400..499 -> { Log.w("pokedaisy", "best effort share refused: HTTP $code"); null }
            else -> "HTTP $code"
        }
    } catch (e: Exception) {
        e.message ?: "offline"
    }
}
