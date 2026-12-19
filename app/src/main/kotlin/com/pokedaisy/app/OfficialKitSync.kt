package com.pokedaisy.app

import android.content.Context
import com.pokedaisy.app.companion.kits.KitError
import com.pokedaisy.app.companion.kits.OfficialKitUpdater
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import okio.Path.Companion.toOkioPath

/**
 * Android host for [OfficialKitUpdater]: schedules periodic background sync, GAME KITS' GET, and performs HTTP GET via
 * [HttpURLConnection] (a kit's file comes through pokedaisy.com's counter, which redirects to dl.pokedaisy.com: followed,
 * both https).
 */
object OfficialKitSync {
    const val EVERY_MS = OfficialKitUpdater.EVERY_MS

    @Volatile private var running = false

    /** Reads the list when it's due; [onChanged] (any thread) after kits came or went. */
    fun syncIfDue(context: Context, onChanged: () -> Unit) {
        val app = context.applicationContext
        val prefs = Prefs(app)
        if (!FeatureFlags.gameKits(app) || !prefs.officialKitsAuto || running) return
        if (System.currentTimeMillis() - prefs.officialKitsCheckedAt < EVERY_MS) return
        running = true
        Thread({
            try {
                if (sync(app)) onChanged()
                prefs.officialKitsCheckedAt = System.currentTimeMillis()
            } catch (e: Exception) {
                android.util.Log.w("pokedaisy", "official kits: ${e.message}")
            } finally {
                running = false
            }
        }, "pokedaisy-official-kits").start()
    }

    /** One read of the list; whether any kit came or went. Blocking. */
    fun sync(context: Context): Boolean = OfficialKitUpdater.sync(
        dir = GameKitFiles.dir(context).toOkioPath(),
        appVersion = BuildConfig.VERSION_NAME,
        offIds = { Prefs(context).gameKitsOff },
        onAdd = { GameKitFiles.add(context, it) },
        onDelete = { GameKitFiles.delete(context, it) },
        fetch = ::get,
        onWarn = { android.util.Log.w("pokedaisy", it) },
    )

    /** GAME KITS' GET: one official kit, fetched through the counter, checked and kept. Blocking. */
    fun getOne(context: Context, id: String) = OfficialKitUpdater.getOne(
        id = id,
        appVersion = BuildConfig.VERSION_NAME,
        onAdd = { GameKitFiles.add(context, it) },
        onDelete = { GameKitFiles.delete(context, it) },
        fetch = ::get,
    )

    /** A GET of [url], at most [max] bytes (the catalog). Blocking. */
    fun fetch(url: String, max: Int): ByteArray = get(url, max)

    private fun get(url: String, max: Int): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "PokeDaisy/${BuildConfig.VERSION_NAME} (Android)")
        }
        try {
            if (conn.responseCode != 200) throw KitError("$url: HTTP ${conn.responseCode}")
            return conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > max) throw KitError("$url is too big")
                }
                out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }
}
