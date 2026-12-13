package com.pokedaisy.app

import android.content.Context
import com.pokedaisy.app.companion.kits.KitError
import com.pokedaisy.app.companion.kits.KitLimits
import com.pokedaisy.app.companion.kits.KitPackage
import com.pokedaisy.app.companion.kits.OfficialKitIndex
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * OFFICIAL KITS AUTO (docs/plans/game-kits.md): the library reads our signed list ([OfficialKitIndex]) at most every
 * [EVERY_MS], takes each kit it lists that's newer than the one kept (every one: they're tiny, and taking them all says
 * nothing about a player's games), and drops the ones it revokes or retires. Off the UI thread; a failed read changes
 * nothing. A kit is added through [GameKitFiles.add], which checks its own signature again.
 */
object OfficialKitSync {
    const val EVERY_MS = 6 * 60 * 60 * 1000L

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
    fun sync(context: Context): Boolean {
        val index = OfficialKitIndex.read(
            get(OfficialKitIndex.BASE_URL + OfficialKitIndex.INDEX, OfficialKitIndex.MAX_INDEX_BYTES),
            get(OfficialKitIndex.BASE_URL + OfficialKitIndex.SIGNATURE, 1024),
        )
        val app = BuildConfig.VERSION_NAME
        var changed = false
        val kept = GameKitFiles.list(context).mapNotNull { it.kit }.filter { it.official }.associateBy { it.info.id }
        // Revoked or retired: gone.
        for (k in kept.values) {
            val e = index.entries.firstOrNull { it.id == k.info.id }
            val retired = e?.retiredIn?.let { KitPackage.compareVersions(app, it) >= 0 } == true
            if ("${k.info.id}:${k.info.version}" in index.revoked || retired) {
                GameKitFiles.delete(context, k.info.id)
                changed = true
            }
        }
        for (e in index.entries) {
            if ("${e.id}:${e.version}" in index.revoked) continue
            if (e.retiredIn?.let { KitPackage.compareVersions(app, it) >= 0 } == true) continue
            if (e.minApp?.let { KitPackage.compareVersions(app, it) < 0 } == true) continue
            val have = kept[e.id]
            if (have != null && have.info.version >= e.version) continue
            try {
                val bytes = get(OfficialKitIndex.BASE_URL + e.file, KitLimits.PACKAGE_BYTES)
                val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                if (bytes.size.toLong() != e.size || sha != e.sha256) throw KitError("${e.file} isn't the file the list names")
                val kit = GameKitFiles.add(context, GameKitFiles.unzip(bytes))
                if (!kit.official || kit.info.id != e.id) { GameKitFiles.delete(context, kit.info.id); continue }
                changed = true
            } catch (x: Exception) {
                android.util.Log.w("pokedaisy", "official kit ${e.id}: ${x.message}")
            }
        }
        return changed
    }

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
