package com.pokedaisy.app.companion.kits

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * What the official kits are (docs/plans/game-kits.md's "Kit downloads"): `catalog.json` beside the signed index on
 * dl.pokedaisy.com/kits/v1/, written by scripts/kits_catalog.py / publish_kits.py. GAME KITS' OFFICIAL KITS list and a
 * game's INFO read it to show a kit's game, the versions it fits and its size. It isn't signed: it only names kits. GET
 * goes through the signed index and the kit's own signature ([OfficialKitUpdater.getOne]). A game is matched against it
 * on the device, by its hashes, so nothing about the player's games leaves it.
 */
class OfficialKitCatalog(val entries: List<Entry>) {
    class Build(val name: String, val version: String, val sha1: List<String>, val crc32: List<String>)

    class Entry(
        val id: String,
        val version: Int,
        val file: String,
        val name: String,
        val author: String,
        val title: String,
        val platform: String,
        val builds: List<Build>,
        val parts: List<String>,
        val minApp: String?,
        val retiredIn: String?,
        val size: Long?,
    ) {
        /** The versions it fits, as the kit names them. */
        val versions: List<String> get() = builds.map { it.version }.filter { it.isNotEmpty() }

        /** This app reads the game itself from [retiredIn] on: the kit isn't offered. */
        fun retired(appVersion: String) = retiredIn?.let { KitPackage.compareVersions(appVersion, it) >= 0 } == true

        /** The kit needs a newer app than [appVersion]. */
        fun needsNewerApp(appVersion: String) = minApp?.let { KitPackage.compareVersions(appVersion, it) < 0 } == true
    }

    /** The entries this app may offer (not retired in it). */
    fun offered(appVersion: String) = entries.filter { !it.retired(appVersion) }

    /** The kit (and build) a ROM is, by its SHA-1 or CRC32 (lower-case hex). */
    fun match(sha1: String?, crc32: String?, appVersion: String): Pair<Entry, Build>? {
        for (e in offered(appVersion)) for (b in e.builds) {
            if ((sha1 != null && sha1.lowercase() in b.sha1) || (crc32 != null && crc32.lowercase() in b.crc32)) return e to b
        }
        return null
    }

    companion object {
        const val URL = OfficialKitIndex.BASE_URL + "catalog.json"
        const val MAX_BYTES = 512 * 1024

        private val ID = Regex("official\\.[a-z0-9._-]{1,60}")
        private val FILE = Regex("[a-z0-9._-]{1,80}\\.pdkit")
        private val SHA1 = Regex("[0-9a-f]{40}")
        private val CRC = Regex("[0-9a-f]{8}")

        /** Reads a catalog; entries that don't look right are left out. */
        fun parse(json: String): OfficialKitCatalog {
            val root = Json.parseToJsonElement(json) as? JsonObject ?: throw KitError("The official kits' catalog isn't one")
            if ((root["format"] as? JsonPrimitive)?.intOrNull != 1) throw KitError("The official kits' catalog isn't one this app reads")
            val kits = root["kits"] as? JsonArray ?: return OfficialKitCatalog(emptyList())
            return OfficialKitCatalog(kits.take(OfficialKitIndex.MAX_KITS).mapNotNull { (it as? JsonObject)?.let(::entry) })
        }

        private fun JsonObject.str(key: String, max: Int = 64): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.length <= max && it.none { c -> c.isISOControl() } }

        private fun JsonObject.hex(key: String, re: Regex): List<String> =
            (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.lowercase()?.takeIf(re::matches) } ?: emptyList()

        private fun entry(o: JsonObject): Entry? {
            val id = o.str("id")?.takeIf(ID::matches) ?: return null
            val file = o.str("file", 80)?.takeIf(FILE::matches) ?: return null
            val version = (o["version"] as? JsonPrimitive)?.intOrNull ?: return null
            val builds = (o["builds"] as? JsonArray)?.take(32)?.mapNotNull { b ->
                (b as? JsonObject)?.let { Build(it.str("name") ?: "", it.str("version") ?: "", it.hex("sha1", SHA1), it.hex("crc32", CRC)) }
            } ?: emptyList()
            return Entry(
                id = id, version = version, file = file,
                name = o.str("name") ?: id, author = o.str("author") ?: "", title = o.str("title") ?: o.str("name") ?: id,
                platform = if (o.str("platform") == "nds") "nds" else "gba", builds = builds,
                parts = (o["parts"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { p -> p in PARTS } } ?: emptyList(),
                minApp = o.str("minApp", 20), retiredIn = o.str("retiredIn", 20),
                size = (o["size"] as? JsonPrimitive)?.longOrNull?.takeIf { it in 1..KitLimits.PACKAGE_BYTES.toLong() },
            )
        }

        private val PARTS = setOf("dex", "guide", "expand", "fly")
    }
}

/**
 * The catalog this process last read, shared by GAME KITS and a game's INFO: read again after [MAX_AGE_MS] or when asked.
 * [load] blocks (call it off the UI thread).
 */
object OfficialKitCatalogs {
    const val MAX_AGE_MS = 30 * 60 * 1000L

    private var cached: OfficialKitCatalog? = null
    private var readAt = 0L

    /** The last catalog read, if any (no network). */
    val last: OfficialKitCatalog? get() = cached

    fun load(now: Long, fetch: (url: String, maxBytes: Int) -> ByteArray, force: Boolean = false): OfficialKitCatalog {
        cached?.let { if (!force && now - readAt < MAX_AGE_MS) return it }
        val cat = OfficialKitCatalog.parse(fetch(OfficialKitCatalog.URL, OfficialKitCatalog.MAX_BYTES).decodeToString())
        cached = cat
        readAt = now
        return cat
    }

    /** For previews and tests. */
    fun set(cat: OfficialKitCatalog?, now: Long = 0L) {
        cached = cat
        readAt = now
    }
}
