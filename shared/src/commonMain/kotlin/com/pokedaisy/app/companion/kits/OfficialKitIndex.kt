package com.pokedaisy.app.companion.kits

/**
 * The list of official game kits we publish between releases (docs/plans/game-kits.md): `index.toml` beside its
 * `index.sig` at [BASE_URL], signed like a kit's manifest. The app takes every kit it lists (they're a few KB; taking all
 * of them tells the server nothing about a player's games), and drops a kit it lists as [revoked] (`id:version`) or
 * [Entry.retiredIn] an app version that has the game built in. A kit's own signature is checked again when it's added
 * ([KitPackage]); the index only says which to fetch, and [Entry.sha256] that the file is the one it named.
 */
class OfficialKitIndex(val entries: List<Entry>, val revoked: Set<String>) {
    class Entry(
        val id: String,
        val version: Int,
        val file: String,
        val sha256: String,
        val size: Long,
        val minApp: String?,
        val retiredIn: String?,
    )

    companion object {
        const val BASE_URL = "https://dl.pokedaisy.com/kits/v1/"
        const val INDEX = "index.toml"
        const val SIGNATURE = "index.sig"
        const val MAX_INDEX_BYTES = 256 * 1024
        const val MAX_KITS = 200

        private val FILE = Regex("[a-z0-9._-]{1,80}\\.pdkit")
        private val SHA256 = Regex("[0-9a-f]{64}")
        private val REVOKED = Regex("official\\.[a-z0-9._-]{1,60}:[0-9]{1,7}")

        fun read(index: ByteArray, signature: ByteArray, keys: List<KitKeys.Key> = KitKeys.ALL): OfficialKitIndex {
            if (index.size > MAX_INDEX_BYTES) throw KitError("The official kits' list is too big")
            KitPackage.checkSigned(index, signature, keys)
            val doc = KitToml.parse(KitPackage.decode(index))
            val root = doc.table("")!!
            if ((root.entries["format"] as? KitValue.Num)?.value != GameKits.FORMAT.toLong()) throw KitError("The official kits' list isn't one this app reads")
            val revoked = when (val r = root.entries["revoked"]) {
                null -> emptySet()
                is KitValue.Arr -> r.items.map { (it as? KitValue.Str)?.value ?: throw KitError("A revoked kit is named by a string") }
                    .onEach { if (!REVOKED.matches(it)) throw KitError("A revoked kit is official.<id>:<version>") }.toSet()
                else -> throw KitError("revoked is a list")
            }
            val entries = doc.tables.values.filter { it.name.isNotEmpty() }.map { t ->
                fun str(k: String) = (t.entries[k] as? KitValue.Str)?.value
                fun num(k: String) = (t.entries[k] as? KitValue.Num)?.value
                val id = str("id") ?: throw KitError("[${t.name}] has no id")
                if (!id.startsWith(GameKits.OFFICIAL_PREFIX)) throw KitError("[${t.name}] isn't an official kit")
                val file = str("file")?.takeIf { FILE.matches(it) } ?: throw KitError("[${t.name}] names no file")
                val sha = str("sha256")?.lowercase()?.takeIf { SHA256.matches(it) } ?: throw KitError("[${t.name}] has no sha256")
                val size = num("size")?.takeIf { it in 1..KitLimits.PACKAGE_BYTES.toLong() } ?: throw KitError("[${t.name}] has no size")
                val keys = setOf("id", "version", "file", "sha256", "size", "minApp", "retiredIn")
                t.entries.keys.firstOrNull { it !in keys }?.let { throw KitError("[${t.name}] has no $it") }
                Entry(id, num("version")?.toInt() ?: throw KitError("[${t.name}] has no version"), file, sha, size, str("minApp"), str("retiredIn"))
            }
            if (entries.size > MAX_KITS) throw KitError("The official kits' list is too long")
            return OfficialKitIndex(entries, revoked)
        }
    }
}
