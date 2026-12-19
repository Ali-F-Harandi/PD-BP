package com.pokedaisy.app.cloud

import android.util.Log
import com.pokedaisy.app.companion.data.RegionWebMap
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.activeRegionMap
import okio.FileSystem
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The running game's region map for the website's MAP tab (cloud.pokedaisy.com): [RegionWebMap] built while the game runs
 * (only then does [activeRegionMap] answer for it, and a ROM hack's own map may land a little after the start), and
 * where the player stands on it, read every few samples. Sent beside the save by [Cloud.afterPlay]: the sheet once per
 * account (one copy server-side, readable only by accounts that sent it, functions/art.js), where the player is when it
 * moved. Never fails a sync, never on the emulator or UI thread past a time check.
 */
object CloudMaps {
    private const val TAG = "pokedaisy/cloud"
    private const val EVERY_MS = 3_000L

    class Built(val gz: ByteArray, val sha256: String, val where: RegionWebMap.Where?)

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "pokedaisy-cloud-map").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val busy = AtomicBoolean(false)
    @Volatile private var lastLook = 0L
    @Volatile private var built: Built? = null
    @Volatile private var generation = 0
    private val sentSheets = ConcurrentHashMap.newKeySet<String>()
    private val sentGame = ConcurrentHashMap<String, String>()

    fun reset() { generation++; built = null; lastLook = 0L }

    fun current(): Built? = built

    /** Emulator thread, each sample: a time check, then the work on the map's own thread. */
    fun observe(snap: SnapshotView) {
        val now = System.currentTimeMillis()
        if (now - lastLook < EVERY_MS || !snap.connected) return
        if (!busy.compareAndSet(false, true)) return
        lastLook = now
        val gen = generation
        worker.execute {
            try {
                val model = activeRegionMap() ?: return@execute
                val where = RegionWebMap.where(model, snap)
                val old = built
                val next = if (old != null) Built(old.gz, old.sha256, where) else {
                    val sheet = RegionWebMap.build(model, ::picture) ?: return@execute   // a picture not made yet: next time
                    val gz = CloudRules.gzip(sheet.json)
                    if (gz.size > CloudLimits.MAX_MAP) { Log.w(TAG, "map sheet too big: ${gz.size}"); return@execute }
                    Built(gz, SpriteSheet.sha256(gz), where)
                }
                if (gen == generation) built = next
            } catch (x: Throwable) {
                Log.w(TAG, "map sheet: ${x.javaClass.simpleName} ${x.message}")
            } finally {
                busy.set(false)
            }
        }
    }

    /** A map picture from the art cache (`regionmap/<name>.png`), or null. */
    private fun picture(name: String): RomArt.Image? = runCatching {
        val path = RomArt.dir() / "regionmap/$name.png"
        RomArt.Image.decodePng(FileSystem.SYSTEM.read(path) { readByteArray() })
    }.getOrNull()

    /** Sync thread ([Cloud.afterPlay]): [b] for [gameKey], each part only when it changed. Throws on a refusal. */
    fun send(api: CloudApi, gameKey: String, b: Built) {
        val where = b.where?.toMap()
        val print = "${b.sha256}|$where"
        if (sentGame[gameKey] == print) return
        if (b.sha256 !in sentSheets && !api.hasMap(b.sha256)) api.uploadMap(b.sha256, b.gz)
        sentSheets += b.sha256
        api.setGameMap(gameKey, b.sha256, where)
        sentGame[gameKey] = print
    }
}
