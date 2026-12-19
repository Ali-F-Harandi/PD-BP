package com.pokedaisy.app.cloud

import android.content.Context
import android.util.Log
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.data.LiveWebState
import com.pokedaisy.app.companion.data.SnapshotView
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * CLOUD SYNC > LIVE VIEW: the game as it stands, for the website's LIVE tab (users/{uid}/live/now, only the account
 * reads it). Built from each sample ([LiveWebState]) and sent when it changed, at most every [CloudLimits.LIVE_EVERY_MS]
 * (the server refuses closer writes); marked ended when the game closes ([ended]). Whether the game is still open is the
 * lease's heartbeat, which the page reads too. Never on the emulator or UI thread past a time check; never fails a sync.
 */
object CloudLive {
    private const val TAG = "pokedaisy/cloud"
    private const val LOOK_MS = 1_000L

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "pokedaisy-cloud-live").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val busy = AtomicBoolean(false)
    @Volatile private var lastLook = 0L
    @Volatile private var lastSent = 0L
    @Volatile private var sent: Map<String, Any?>? = null
    @Volatile private var latest: Map<String, Any?>? = null
    @Volatile private var on = false

    /** A game started: [enabled] = CLOUD SYNC on for it and LIVE VIEW on. */
    fun reset(context: Context, enabled: Boolean) {
        on = enabled && Prefs(context).cloudLiveView
        sent = null; latest = null; lastLook = 0L; lastSent = 0L
    }

    /** Emulator thread, each sample: a time check, then the send on the live view's own thread. */
    fun observe(context: Context, snap: SnapshotView, where: Map<String, Any?>?) {
        if (!on) return
        val now = System.currentTimeMillis()
        if (now - lastLook < LOOK_MS) return
        lastLook = now
        val state = LiveWebState.of(snap, where) ?: return
        latest = state
        if (state == sent || now - lastSent < CloudLimits.LIVE_EVERY_MS) return
        if (!busy.compareAndSet(false, true)) return
        lastSent = now
        worker.execute {
            try {
                if (!Cloud.allowedNow(context)) return@execute
                val key = Cloud.openGame ?: return@execute
                if (Cloud.sendLive(key, state, ended = false)) sent = state
            } catch (x: Throwable) {
                Log.i(TAG, "live view not sent: ${x.javaClass.simpleName} ${x.message}")
            } finally {
                busy.set(false)
            }
        }
    }

    /** Sync thread ([Cloud.afterPlay]), the game closed: the page shows it ended, with how it was left. */
    fun ended(api: CloudApi, gameKey: String) {
        if (!on) return
        on = false
        val last = latest ?: sent ?: return
        runCatching { api.setLive(gameKey, last, ended = true) }
            .onFailure { Log.i(TAG, "live view not ended: ${it.message}") }
    }
}
