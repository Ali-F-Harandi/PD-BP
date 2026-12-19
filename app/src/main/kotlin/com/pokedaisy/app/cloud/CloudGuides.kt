package com.pokedaisy.app.cloud

import android.util.Log
import com.pokedaisy.app.companion.data.GuideWebSheet
import com.pokedaisy.app.companion.data.SnapshotView
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The running game's GUIDE for the website's GUIDE tab (cloud.pokedaisy.com): [GuideWebSheet] built while the game runs,
 * since only then are its guide, tables and names loaded, and sent beside the save by [Cloud.afterPlay]. The sheet is
 * built again only when its [GuideWebSheet.key] moves (a starter picked, a difficulty set); where the save stands in it
 * ([GuideWebSheet.Progress]: bosses beaten, the area) is read on every few samples and sent when it changes. One copy of
 * each sheet is kept server-side, readable only by accounts that sent it (functions/art.js), like [CloudRules]. Never
 * fails a sync, never on the emulator or UI thread past a time check.
 */
object CloudGuides {
    private const val TAG = "pokedaisy/cloud"
    /** A sample looked at at most this often. */
    private const val EVERY_MS = 3_000L

    class Built(val key: String, val gz: ByteArray, val sha256: String, val progress: GuideWebSheet.Progress)

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "pokedaisy-cloud-guide").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val busy = AtomicBoolean(false)
    @Volatile private var lastLook = 0L
    @Volatile private var built: Built? = null
    /** The game's this session ([reset] on every start): a sample of another game is never mixed in. */
    @Volatile private var generation = 0

    /** What was last sent: sheets the account has, and each game's (sheet, progress). */
    private val sentSheets = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val sentGame = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** A game starts: what was built for the last one goes. */
    fun reset() { generation++; built = null; lastLook = 0L }

    /** The sheet as it stands, or null (not built yet, or the game has no guide). */
    fun current(): Built? = built

    /** Emulator thread, each sample: a time check, then the work on the guide's own thread. */
    fun observe(snap: SnapshotView) {
        val now = System.currentTimeMillis()
        if (now - lastLook < EVERY_MS || !snap.connected || snap.progress == null) return
        if (!busy.compareAndSet(false, true)) return
        lastLook = now
        val gen = generation
        worker.execute {
            try {
                val s = GuideWebSheet.Source.of(snap) ?: return@execute
                val key = GuideWebSheet.key(s)
                val progress = GuideWebSheet.progress(s, snap)
                val old = built
                val next = if (old != null && old.key == key) Built(key, old.gz, old.sha256, progress)
                else {
                    val gz = CloudRules.gzip(GuideWebSheet.build(s))
                    if (gz.size > CloudLimits.MAX_GUIDE) { Log.w(TAG, "guide sheet too big: ${gz.size}"); return@execute }
                    Built(key, gz, SpriteSheet.sha256(gz), progress)
                }
                if (gen == generation) built = next
            } catch (x: Throwable) {
                Log.w(TAG, "guide sheet: ${x.javaClass.simpleName} ${x.message}")
            } finally {
                busy.set(false)
            }
        }
    }

    /** Worker thread ([Cloud.afterPlay]): [b] for [gameKey], each part only when it changed. Throws on a refusal. */
    fun send(api: CloudApi, gameKey: String, b: Built) {
        val progress = b.progress.toMap()
        val print = "${b.sha256}|$progress"
        if (sentGame[gameKey] == print) return
        if (b.sha256 !in sentSheets && !api.hasGuide(b.sha256)) api.uploadGuide(b.sha256, b.gz)
        sentSheets += b.sha256
        api.setGameGuide(gameKey, b.sha256, progress)
        sentGame[gameKey] = print
    }
}
