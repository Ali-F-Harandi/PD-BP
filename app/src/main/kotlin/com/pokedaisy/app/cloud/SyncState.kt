package com.pokedaisy.app.cloud

import org.json.JSONObject
import java.io.File

/**
 * What this device remembers about each game's cloud save, for one account (a file per uid, so another account on the
 * same device starts from no baselines and goes through its first sync): the [Baseline], when it last synced, and
 * whether a conflict waits for the player. `filesDir/cloud/<uid>/state.json`, written whole (tmp, then rename).
 */
class SyncState(private val file: File) {
    data class Game(
        val base: Baseline? = null,
        val syncedAt: Long = 0,
        /** A conflict the player hasn't picked a side of (DECIDE LATER): the library's CONFLICT tag. */
        val conflict: Boolean = false,
        /** The player chose DON'T SYNC THIS GAME. */
        val off: Boolean = false,
        /** The last thing that went wrong for this game, for its row (null = fine). */
        val problem: String? = null,
        /**
         * The ROM file on this device whose save syncs, when the device has the same game twice (two files, separate
         * saves: both would fight over one cloud save). The other copies play on, unsynced, until SYNC THIS COPY.
         */
        val path: String? = null,
        /** The sprite sheet this device sent for the game ([CloudArt]): "<version>:<sha256>", or "<version>:none". */
        val art: String? = null,
        /** The rules sheet this device sent for the game ([CloudRules]): "<version>:<sha256>", or "<version>:none". */
        val rules: String? = null,
        /**
         * The cover this device sent for the game ([CloudCovers]), by its file's size and time: "<size>:<modified>:<sha256>"
         * once named, "<size>:<modified>:sent:<sha256>" while the server checks it, "<size>:<modified>:none" for nothing to send.
         */
        val cover: String? = null,
    )

    private val games = HashMap<String, Game>()

    /**
     * The player saw this device's first sync (FIRST SYNC: what goes up, what comes down, what differs) and said go. Until
     * then nothing syncs on this device for this account.
     */
    var confirmed: Boolean
        @Synchronized get() = confirmedAt
        @Synchronized set(v) { confirmedAt = v; save() }
    private var confirmedAt = false

    init { load() }

    @Synchronized
    operator fun get(gameKey: String): Game = games[gameKey] ?: Game()

    @Synchronized
    fun update(gameKey: String, change: (Game) -> Game) {
        games[gameKey] = change(get(gameKey))
        save()
    }

    @Synchronized
    fun all(): Map<String, Game> = HashMap(games)

    @Synchronized
    private fun load() {
        val j = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return
        confirmedAt = j.optBoolean("confirmed")
        val g = j.optJSONObject("games") ?: return
        for (k in g.keys()) {
            val o = g.getJSONObject(k)
            games[k] = Game(
                base = if (o.has("rev")) Baseline(o.getInt("rev"), o.getString("sha1")) else null,
                syncedAt = o.optLong("at"),
                conflict = o.optBoolean("conflict"),
                off = o.optBoolean("off"),
                problem = o.optString("problem").takeIf { it.isNotEmpty() },
                path = o.optString("path").takeIf { it.isNotEmpty() },
                art = o.optString("art").takeIf { it.isNotEmpty() },
                rules = o.optString("rules").takeIf { it.isNotEmpty() },
                cover = o.optString("cover").takeIf { it.isNotEmpty() },
            )
        }
    }

    private fun save() {
        val g = JSONObject()
        for ((k, v) in games) {
            g.put(k, JSONObject().apply {
                v.base?.let { put("rev", it.rev); put("sha1", it.sha1) }
                put("at", v.syncedAt)
                if (v.conflict) put("conflict", true)
                if (v.off) put("off", true)
                v.problem?.let { put("problem", it) }
                v.path?.let { put("path", it) }
                v.art?.let { put("art", it) }
                v.rules?.let { put("rules", it) }
                v.cover?.let { put("cover", it) }
            })
        }
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(JSONObject().put("games", g).put("confirmed", confirmedAt).toString())
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }
}
