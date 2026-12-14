package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.Crc32
import kotlin.random.Random
import okio.Buffer
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.buffer
import okio.openZip
import okio.use

/**
 * Platform-neutral storage, zip/unzip validation, registry loading, crash-guard markers, and official kit sync for
 * game kits (`kits/<id>.pdkit`). Used by Android (`GameKitFiles`, `OfficialKitSync`) and iOS (`IosGameKits`).
 */
object GameKitStore {
    const val SETTLED_MS = 30_000L
    const val MAX_KITS = 100

    /** A kit as kept on disk, or why it can't be read now. */
    class Stored(val path: Path, val kit: GameKit?, val error: String?, val off: Boolean) {
        val id: String get() = kit?.info?.id ?: path.name.substringBeforeLast('.')
    }

    /** A file opened with the app that's a kit: its name says .pdkit, or it's a small zip with a kit.toml at its top. */
    fun looksLikeKit(name: String, path: Path): Boolean {
        if (name.lowercase().endsWith(".pdkit")) return true
        val files = FileSystem.SYSTEM
        val size = files.metadataOrNull(path)?.size ?: return false
        if (size > KitLimits.PACKAGE_BYTES) return false
        return runCatching {
            files.openZip(path).exists("/${KitPackage.KIT}".toPath())
        }.getOrDefault(false)
    }

    /** Reads a capped `.pdkit` file from [path] and unzips it with all [KitLimits] checks. */
    fun unzipFile(path: Path): Map<String, ByteArray> {
        val files = FileSystem.SYSTEM
        val size = files.metadataOrNull(path)?.size ?: throw KitError("That file couldn't be read")
        if (size > KitLimits.PACKAGE_BYTES) throw KitError("That kit is too big")
        val raw = try {
            files.source(path).buffer().use { src ->
                val buf = Buffer()
                while (buf.size <= KitLimits.PACKAGE_BYTES) {
                    val n = src.read(buf, minOf(16L * 1024, KitLimits.PACKAGE_BYTES + 1L - buf.size))
                    if (n < 0L) return@use buf.readByteArray()
                }
                throw KitError("That kit is too big")
            }
        } catch (e: KitError) {
            throw e
        } catch (_: Exception) {
            throw KitError("That file couldn't be read")
        }
        return unzip(raw, existingZip = path)
    }

    /** Validates and unzips [raw] bytes with every [KitLimits] cap (flat layout, allowed names, no duplicates, size caps). */
    fun unzip(raw: ByteArray, existingZip: Path? = null): Map<String, ByteArray> {
        if (raw.size > KitLimits.PACKAGE_BYTES) throw KitError("That kit is too big")
        val entryNames = validateZipDirectory(raw)
        val files = FileSystem.SYSTEM
        val temp = if (existingZip != null) null else {
            val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-kit-unzip"
            files.createDirectories(dir)
            val tmp = dir / "kit-${Random.nextLong().toULong().toString(16)}.pdkit"
            files.sink(tmp).buffer().use { it.write(raw) }
            tmp
        }
        val zipPath = existingZip ?: temp!!
        try {
            val fs = try {
                files.openZip(zipPath)
            } catch (_: Exception) {
                throw KitError("Not a game kit (a .pdkit file)")
            }
            val out = LinkedHashMap<String, ByteArray>(entryNames.size)
            var total = 0L
            for (name in entryNames) {
                val entryPath = "/$name".toPath()
                val buf = Buffer()
                try {
                    fs.source(entryPath).buffer().use { src ->
                        while (true) {
                            val n = src.read(buf, 16L * 1024)
                            if (n < 0L) break
                            total += n
                            if (total > KitLimits.UNPACKED_BYTES) throw KitError("The kit is too big")
                        }
                    }
                } catch (e: KitError) {
                    throw e
                } catch (_: Exception) {
                    throw KitError("Not a game kit (a .pdkit file)")
                }
                out[name] = buf.readByteArray()
            }
            if (out.isEmpty()) throw KitError("Not a game kit (a .pdkit file)")
            return out
        } finally {
            if (temp != null) runCatching { files.delete(temp) }
        }
    }

    /** Packs [files] into a standard flat STORE (method 0) ZIP archive. */
    fun zip(files: Map<String, ByteArray>): ByteArray {
        data class Record(val nameBytes: ByteArray, val crc: Int, val size: Int, val offset: Int)
        val buf = Buffer()
        val records = ArrayList<Record>(files.size)
        for ((name, bytes) in files) {
            val nameBytes = name.encodeToByteArray()
            val crc = Crc32().apply { update(bytes) }.value.toInt()
            val offset = buf.size.toInt()
            records += Record(nameBytes, crc, bytes.size, offset)
            buf.writeIntLe(0x04034b50)
            buf.writeShortLe(20)
            buf.writeShortLe(0x0800) // UTF-8 filename flag
            buf.writeShortLe(0) // STORE
            buf.writeShortLe(0)
            buf.writeShortLe(0)
            buf.writeIntLe(crc)
            buf.writeIntLe(bytes.size)
            buf.writeIntLe(bytes.size)
            buf.writeShortLe(nameBytes.size)
            buf.writeShortLe(0)
            buf.write(nameBytes)
            buf.write(bytes)
        }
        val cdOffset = buf.size.toInt()
        for (r in records) {
            buf.writeIntLe(0x02014b50)
            buf.writeShortLe(20)
            buf.writeShortLe(20)
            buf.writeShortLe(0x0800)
            buf.writeShortLe(0)
            buf.writeShortLe(0)
            buf.writeShortLe(0)
            buf.writeIntLe(r.crc)
            buf.writeIntLe(r.size)
            buf.writeIntLe(r.size)
            buf.writeShortLe(r.nameBytes.size)
            buf.writeShortLe(0)
            buf.writeShortLe(0)
            buf.writeShortLe(0)
            buf.writeShortLe(0)
            buf.writeIntLe(0)
            buf.writeIntLe(r.offset)
            buf.write(r.nameBytes)
        }
        val cdSize = buf.size.toInt() - cdOffset
        buf.writeIntLe(0x06054b50)
        buf.writeShortLe(0)
        buf.writeShortLe(0)
        buf.writeShortLe(records.size)
        buf.writeShortLe(records.size)
        buf.writeIntLe(cdSize)
        buf.writeIntLe(cdOffset)
        buf.writeShortLe(0)
        return buf.readByteArray()
    }

    /** Every kept kit in [dir], read and checked again. */
    fun list(dir: Path, offIds: Set<String>, appVersion: String): List<Stored> {
        val files = FileSystem.SYSTEM
        if (!files.exists(dir)) return emptyList()
        val entries = runCatching { files.list(dir) }.getOrDefault(emptyList())
            .filter { files.metadataOrNull(it)?.isRegularFile == true && it.name.endsWith(".pdkit") }
            .sortedBy { it.name }
        return entries.map { path ->
            try {
                val kit = KitPackage.read(unzipFile(path), appVersion)
                Stored(path, kit, null, kit.info.id in offIds)
            } catch (e: KitError) {
                Stored(path, null, e.message, false)
            } catch (_: Exception) {
                Stored(path, null, "That kit couldn't be read", false)
            }
        }
    }

    /** Checks [files] as a kit and writes it to [dir], over one with the same id (official kits only by same or newer version). */
    fun add(dir: Path, files: Map<String, ByteArray>, offIds: Set<String>, appVersion: String): GameKit {
        val kit = KitPackage.read(files, appVersion)
        val current = list(dir, offIds, appVersion)
        val existing = current.firstOrNull { it.id == kit.info.id }?.kit
        if (existing != null && existing.official && kit.official && kit.info.version < existing.info.version)
            throw KitError("A newer version of this kit is already added")
        if (current.count { it.id != kit.info.id } >= MAX_KITS) throw KitError("You have $MAX_KITS kits: delete one first")
        val fs = FileSystem.SYSTEM
        fs.createDirectories(dir)
        val tmp = dir / "${kit.info.id}.pdkit.tmp"
        val dest = dir / "${kit.info.id}.pdkit"
        try {
            fs.sink(tmp).buffer().use { it.write(zip(files)) }
            fs.atomicMove(tmp, dest)
        } catch (_: Exception) {
            runCatching { fs.delete(tmp) }
            throw KitError("That kit couldn't be kept")
        }
        return kit
    }

    fun delete(dir: Path, id: String) {
        runCatching { FileSystem.SYSTEM.delete(dir / "$id.pdkit") }
    }

    /** Populates [GameKitRegistry] from kept kits in [dir] when [enabled]. */
    fun loadRegistry(enabled: Boolean, dir: Path, offIds: Set<String>, appVersion: String) {
        GameKitRegistry.enabled = enabled
        GameKitRegistry.kits = if (!enabled) emptyList() else list(dir, offIds, appVersion)
            .filter { !it.off && it.kit != null }
            .mapNotNull { it.kit }
    }

    fun startingMarker(dir: Path): Path = dir / "starting"

    fun gameStarting(dir: Path, id: String) = runCatching {
        val fs = FileSystem.SYSTEM
        fs.createDirectories(dir)
        fs.sink(startingMarker(dir)).buffer().use { it.writeUtf8(id) }
    }

    fun gameSettled(dir: Path) = runCatching { FileSystem.SYSTEM.delete(startingMarker(dir)) }

    /** The kit whose game didn't settle last time, if any (and forgets it). */
    fun takeSuspect(dir: Path): String? = runCatching {
        val fs = FileSystem.SYSTEM
        val f = startingMarker(dir)
        if (fs.metadataOrNull(f)?.isRegularFile != true) null else {
            val text = fs.source(f).buffer().use { it.readUtf8() }.trim()
            runCatching { fs.delete(f) }
            text.takeIf { it.isNotEmpty() }
        }
    }.getOrNull()

    /**
     * Validates raw ZIP headers before okio normalizes paths: rejects non-ZIPs, traversal/subfolders, disallowed names,
     * duplicate entries, and excess entry counts.
     */
    private fun validateZipDirectory(raw: ByteArray): List<String> {
        if (!(raw.size >= 4 && raw[0] == 0x50.toByte() && raw[1] == 0x4B.toByte() && raw[2] == 3.toByte() && raw[3] == 4.toByte()))
            throw KitError("Not a game kit (a .pdkit file)")
        val minEocd = maxOf(0, raw.size - 22 - 65535)
        var eocd = -1
        for (i in raw.size - 22 downTo minEocd) {
            if (raw[i] == 0x50.toByte() && raw[i + 1] == 0x4B.toByte() &&
                raw[i + 2] == 5.toByte() && raw[i + 3] == 6.toByte()
            ) {
                val commentLen = le16(raw, i + 20)
                if (i + 22 + commentLen == raw.size) {
                    eocd = i
                    break
                }
            }
        }
        if (eocd < 0) throw KitError("Not a game kit (a .pdkit file)")
        val entryCount = le16(raw, eocd + 10)
        val cdSize = le32(raw, eocd + 12)
        val cdOffset = le32(raw, eocd + 16)
        val cdEnd = cdOffset + cdSize
        if (cdOffset < 0 || cdSize < 0 || cdEnd > eocd) throw KitError("Not a game kit (a .pdkit file)")
        val seen = LinkedHashSet<String>()
        var pos = cdOffset.toInt()
        for (i in 0 until entryCount) {
            if (pos + 46 > cdEnd) throw KitError("Not a game kit (a .pdkit file)")
            if (raw[pos] != 0x50.toByte() || raw[pos + 1] != 0x4B.toByte() ||
                raw[pos + 2] != 1.toByte() || raw[pos + 3] != 2.toByte()
            ) throw KitError("Not a game kit (a .pdkit file)")
            val nameLen = le16(raw, pos + 28)
            val extraLen = le16(raw, pos + 30)
            val commentLen = le16(raw, pos + 32)
            val nameStart = pos + 46
            val next = nameStart + nameLen + extraLen + commentLen
            if (next > cdEnd) throw KitError("Not a game kit (a .pdkit file)")
            val name = raw.decodeToString(nameStart, nameStart + nameLen)
            pos = next
            if (name.endsWith("/")) continue
            if (name.startsWith("__MACOSX/") || name.substringAfterLast('/').startsWith("._")) continue
            if ('/' in name || '\\' in name || !KitPackage.allowedName(name))
                throw KitError("A kit can't hold \"${name.take(40)}\"")
            if (!seen.add(name)) throw KitError("The kit has \"$name\" twice")
            if (seen.size > KitLimits.PACKAGE_ENTRIES) throw KitError("The kit has too many files")
        }
        if (seen.isEmpty()) throw KitError("Not a game kit (a .pdkit file)")
        return seen.toList()
    }

    private fun le16(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)

    private fun le32(b: ByteArray, at: Int): Long =
        (b[at].toLong() and 0xFF) or
            ((b[at + 1].toLong() and 0xFF) shl 8) or
            ((b[at + 2].toLong() and 0xFF) shl 16) or
            ((b[at + 3].toLong() and 0xFF) shl 24)
}

/**
 * Shared OFFICIAL KITS sync logic ([OfficialKitIndex]): downloads the signed index, removes revoked/retired official
 * kits, and fetches newer official kits after verifying size, SHA-256, and package signature.
 */
object OfficialKitUpdater {
    const val EVERY_MS = 6 * 60 * 60 * 1000L

    /**
     * Where a kit's file is fetched: the site's counter (website/functions/downloads.js), which counts one download of that
     * kit by who asked and redirects to [OfficialKitIndex.BASE_URL]. Anonymous: the kit's id and [via] only.
     */
    const val FILES_URL = "https://pokedaisy.com/dl/kits/"

    /** Who asked for a kit: the app's own OFFICIAL KITS: AUTO, or a player's GET in GAME KITS. */
    const val VIA_AUTO = "auto"
    const val VIA_APP = "app"

    fun fileUrl(file: String, via: String) = "$FILES_URL$file?via=$via"

    private fun readIndex(fetch: (url: String, maxBytes: Int) -> ByteArray) = OfficialKitIndex.read(
        fetch(OfficialKitIndex.BASE_URL + OfficialKitIndex.INDEX, OfficialKitIndex.MAX_INDEX_BYTES),
        fetch(OfficialKitIndex.BASE_URL + OfficialKitIndex.SIGNATURE, 1024),
    )

    /** A listed kit's file fetched and checked against the signed list (its size and SHA-256), unzipped. */
    private fun fetchKit(e: OfficialKitIndex.Entry, via: String, fetch: (url: String, maxBytes: Int) -> ByteArray): Map<String, ByteArray> {
        val bytes = fetch(fileUrl(e.file, via), KitLimits.PACKAGE_BYTES)
        val sha = bytes.toByteString().sha256().hex()
        if (bytes.size.toLong() != e.size || sha != e.sha256) throw KitError("${e.file} isn't the file the list names")
        return GameKitStore.unzip(bytes)
    }

    /**
     * GAME KITS' GET: one official kit by [id], as the signed list names it now, checked and added through [onAdd] (which
     * checks its signature again). Throws [KitError] with the reason when it can't be had. Blocking.
     */
    fun getOne(
        id: String,
        appVersion: String,
        onAdd: (Map<String, ByteArray>) -> GameKit,
        onDelete: (String) -> Unit,
        fetch: (url: String, maxBytes: Int) -> ByteArray,
    ): GameKit {
        val index = readIndex(fetch)
        val e = index.entries.firstOrNull { it.id == id } ?: throw KitError("That kit isn't on the official list any more")
        if ("${e.id}:${e.version}" in index.revoked) throw KitError("That kit was taken off the official list")
        if (e.minApp?.let { KitPackage.compareVersions(appVersion, it) < 0 } == true) throw KitError("That kit needs a newer PokéDaisy")
        val kit = onAdd(fetchKit(e, VIA_APP, fetch))
        if (!kit.official || kit.info.id != e.id) {
            onDelete(kit.info.id)
            throw KitError("That kit isn't the one the list names")
        }
        return kit
    }

    fun sync(
        dir: Path,
        appVersion: String,
        offIds: () -> Set<String>,
        onAdd: (Map<String, ByteArray>) -> GameKit,
        onDelete: (String) -> Unit,
        fetch: (url: String, maxBytes: Int) -> ByteArray,
        onWarn: (String) -> Unit = {},
    ): Boolean {
        val index = readIndex(fetch)
        var changed = false
        val kept = GameKitStore.list(dir, offIds(), appVersion)
            .mapNotNull { it.kit }
            .filter { it.official }
            .associateBy { it.info.id }
        for (k in kept.values) {
            val e = index.entries.firstOrNull { it.id == k.info.id }
            val retired = e?.retiredIn?.let { KitPackage.compareVersions(appVersion, it) >= 0 } == true
            if ("${k.info.id}:${k.info.version}" in index.revoked || retired) {
                onDelete(k.info.id)
                changed = true
            }
        }
        for (e in index.entries) {
            if ("${e.id}:${e.version}" in index.revoked) continue
            if (e.retiredIn?.let { KitPackage.compareVersions(appVersion, it) >= 0 } == true) continue
            if (e.minApp?.let { KitPackage.compareVersions(appVersion, it) < 0 } == true) continue
            val have = kept[e.id]
            if (have != null && have.info.version >= e.version) continue
            try {
                val kit = onAdd(fetchKit(e, VIA_AUTO, fetch))
                if (!kit.official || kit.info.id != e.id) {
                    onDelete(kit.info.id)
                    continue
                }
                changed = true
            } catch (x: Exception) {
                onWarn("official kit ${e.id}: ${x.message}")
            }
        }
        return changed
    }
}
