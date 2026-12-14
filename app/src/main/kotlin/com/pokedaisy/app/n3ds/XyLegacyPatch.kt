package com.pokedaisy.app.n3ds

import com.pokedaisy.app.BpsPatch
import com.pokedaisy.app.n3ds.N3dsImage.Companion.le32
import com.pokedaisy.app.n3ds.N3dsImage.Companion.le64
import com.pokedaisy.app.n3ds.N3dsImage.Companion.put32
import com.pokedaisy.app.n3ds.N3dsImage.Companion.u32
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.Inflater
import java.util.zip.ZipFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.apache.commons.compress.archivers.sevenz.SevenZFile

/**
 * X Legacy / Y Legacy's patch set (`X_Legacy_V1.0_patches.zip`), applied to the player's own decrypted Pokemon X / Y
 * into a new `.3ds` with the hack's own title id, the way the hack's patcher builds it. The zip holds no game data,
 * only differences:
 *
 * - `_legacy_hardware_identity.json`: which game it's for and the new title id; `_base_manifest.json`: the base
 *   game's files and sizes;
 * - `exheader.bin.bps`, `plain.bin.bps`, and in `exefs.7z` / `romfs.7z` one `.bps` per changed file (the code's
 *   against the unpacked `.code`);
 * - two `.garcpatch` files for the big archives (GARC): a zip of `manifest.json` (per member: copy it as packed, or
 *   rebuild it) and per rebuilt member a delta ([rdp2]) or an XOR against the unpacked member, plus a "recipe"
 *   ([lzr2]) that packs the result back into the exact LZ11 bytes the hack ships. Each archive's SHA-256 is checked.
 *
 * Every BPS checks its source's CRC32 and its result's; nothing is written beside the `.part` file until all of it
 * came out right. File work only (no Android): `XyLegacyPatchTest`.
 */
class XyLegacyPatch private constructor(
    private val zip: File,
    private val root: String,
    /** "X" or "Y". */
    val game: String,
    val vanillaTitleId: Long,
    val titleId: Long,
    /** The hack's own name for the result ("Pokémon X Legacy"). */
    val displayName: String,
    private val baseFiles: Map<String, Long>,
) {
    class Refused(val reason: Reason, detail: String = "") : Exception("$reason $detail")

    enum class Reason { NOT_A_PATCH, DAMAGED, WRONG_GAME, ENCRYPTED, WRONG_DUMP, UNSUPPORTED, BAD_RESULT }

    /** The size of the files the patch works with on the way (the two inner archives, unpacked): free space to ask for. */
    val workBytes: Long = ZipFile(zip).use { z -> z.entries().asSequence().sumOf { it.size } } * 2 + (64L shl 20)

    /** Why [base] can't be this patch's base, or null when its header and file list fit (its bytes are checked as they're patched). */
    fun mismatch(base: N3dsImage): Reason? = when {
        base.titleId != vanillaTitleId -> Reason.WRONG_GAME
        !base.decrypted -> Reason.ENCRYPTED
        baseFiles.any { (path, size) -> path.startsWith("romfs/") && base.romFile(path.removePrefix("romfs/"))?.size != size } -> Reason.WRONG_DUMP
        else -> null
    }

    /**
     * The patched game written to [out] (a `.part` beside it until it's whole). [work] is an empty folder for the
     * unpacked patch files, emptied again at the end. [onProgress]: 0..1.
     */
    fun build(base: N3dsImage, work: File, out: File, onProgress: (Float) -> Unit = {}) {
        mismatch(base)?.let { throw Refused(it) }
        work.deleteRecursively()
        if (!work.mkdirs()) throw IOException("work folder")
        val part = File(out.parentFile, ".${out.name}.part")
        val changes = HashMap<String, Change>()
        try {
            onProgress(0f)
            val topLevel = HashMap<String, ByteArray>()
            ZipFile(zip).use { z ->
                for (e in z.entries()) {
                    val name = e.name.removePrefix(root)
                    when {
                        e.isDirectory || name.contains('/') || name.contains("..") -> {}
                        name.endsWith(".7z") -> z.getInputStream(e).use { input -> File(work, name).outputStream().use { input.copyTo(it, 1 shl 16) } }
                        name.endsWith(".bps") -> topLevel[name] = z.getInputStream(e).use { it.readBytes() }
                    }
                }
            }
            onProgress(0.04f)
            val patches = File(work, "files")
            for (archive in listOf("exefs.7z", "romfs.7z")) {
                val f = File(work, archive)
                if (f.isFile) { unpack7z(f, patches); f.delete() }
            }
            onProgress(0.12f)

            fun bps(bytes: ByteArray, source: ByteArray): ByteArray = try {
                BpsPatch.parse(bytes).apply(source)
            } catch (e: BpsPatch.Error) {
                throw Refused(if (e.reason == BpsPatch.Reason.WRONG_SOURCE) Reason.WRONG_DUMP else Reason.DAMAGED, e.reason.name)
            }
            fun patched(name: String, source: ByteArray): ByteArray =
                (topLevel[name] ?: File(patches, name).takeIf { it.isFile }?.readBytes())?.let { bps(it, source) } ?: source

            // The extended header: the hack's, with "the code is packed" cleared, since the code is stored unpacked.
            val exheader = patched("exheader.bin.bps", base.exheader)
            if (exheader.size != 0x800) throw Refused(Reason.DAMAGED, "extended header")
            val codePacked = base.exheader[0x0D].toInt() and 1 != 0
            exheader[0x0D] = (exheader[0x0D].toInt() and 1.inv()).toByte()
            val exe = base.exeFiles.map { f ->
                val bytes = checkNotNull(base.readExe(f.name))
                val plain = if (f.name == ".code" && codePacked) N3dsImage.unpackCode(bytes) else bytes
                f.name to patched("exefs/${EXE_NAMES[f.name] ?: f.name}.bps", plain)
            }

            // The RomFS: which files change, and to what size, before any of it is written.
            val romRoot = File(patches, "romfs")
            romRoot.walkTopDown().filter { it.isFile }.forEach { f ->
                val rel = f.relativeTo(romRoot).invariantSeparatorsPath
                val change = when {
                    rel.endsWith(".bps") -> Change.Bps(try { BpsPatch.parse(f.readBytes()) } catch (e: BpsPatch.Error) { throw Refused(Reason.DAMAGED, rel) })
                    rel.endsWith(".garcpatch") -> Change.Garc(GarcPatch(f))
                    else -> throw Refused(Reason.UNSUPPORTED, rel)
                }
                val path = rel.substringBeforeLast('.')
                // Only files the game already has: a patch that adds one is a newer format than this reads.
                base.romFile(path) ?: throw Refused(Reason.UNSUPPORTED, "new file $path")
                changes[path] = change
            }
            val writer = N3dsImageWriter(base)
            writer.write(part, N3dsImageWriter.Parts(
                titleId = titleId,
                exheader = exheader,
                logo = base.logo,
                plain = patched("plain.bin.bps", base.plain),
                exe = exe,
                romSize = { f -> changes[f.path]?.size ?: f.size },
                romData = { f, sink ->
                    when (val change = changes[f.path]) {
                        null -> copy(base, f, sink)
                        is Change.Bps -> sink.write(try {
                            change.patch.apply(base.readRom(f))
                        } catch (e: BpsPatch.Error) {
                            throw Refused(if (e.reason == BpsPatch.Reason.WRONG_SOURCE) Reason.WRONG_DUMP else Reason.DAMAGED, f.path)
                        })
                        is Change.Garc -> change.patch.write(base, f, sink)
                    }
                },
            )) { onProgress(0.12f + it * 0.88f) }
            out.delete()
            if (!part.renameTo(out)) throw IOException("rename")
        } finally {
            changes.values.forEach { (it as? Change.Garc)?.patch?.close() }
            part.delete()
            work.deleteRecursively()
        }
    }

    private sealed class Change(val size: Long) {
        class Bps(val patch: BpsPatch) : Change(patch.targetSize)
        class Garc(val patch: GarcPatch) : Change(patch.targetSize)
    }

    private fun copy(base: N3dsImage, f: N3dsImage.RomFile, sink: OutputStream) {
        val buffer = ByteArray(1 shl 18)
        var at = 0L
        while (at < f.size) {
            val n = minOf(buffer.size.toLong(), f.size - at).toInt()
            base.readRom(f, at, buffer, 0, n)
            sink.write(buffer, 0, n)
            at += n
        }
    }

    /**
     * [archive]'s files into [into], by their paths inside it (none may climb out). Natively where the app's library
     * is loaded: X / Y Legacy's romfs.7z wants a 384 MB dictionary, more than the Java heap holds on most phones
     * (Discord, 2026-12-05). Commons Compress elsewhere (the JVM tests).
     */
    private fun unpack7z(archive: File, into: File) {
        val root = into.canonicalFile
        val opened = try {
            com.pokedaisy.app.MgbaCore.pk7zOpen(archive.path)
        } catch (e: LinkageError) {
            return unpack7zJava(archive, root)
        } ?: throw OutOfMemoryError("7z")
        val handle = opened[0]
        if (handle == 0L) {
            if (opened[1] == 2L) throw OutOfMemoryError("7z")
            throw Refused(Reason.DAMAGED, archive.name)
        }
        try {
            for (i in 0 until com.pokedaisy.app.MgbaCore.pk7zCount(handle)) {
                if (com.pokedaisy.app.MgbaCore.pk7zIsDir(handle, i)) continue
                val name = com.pokedaisy.app.MgbaCore.pk7zName(handle, i) ?: throw OutOfMemoryError("7z")
                val target = File(root, name).canonicalFile
                if (!target.path.startsWith(root.path + File.separator)) throw Refused(Reason.DAMAGED, name)
                target.parentFile?.mkdirs()
                when (val res = com.pokedaisy.app.MgbaCore.pk7zExtract(handle, i, target.path)) {
                    0 -> {}
                    2 -> throw OutOfMemoryError("7z")
                    -1 -> throw IOException(name)
                    else -> throw Refused(Reason.DAMAGED, "$name ($res)")
                }
            }
        } finally {
            com.pokedaisy.app.MgbaCore.pk7zClose(handle)
        }
    }

    private fun unpack7zJava(archive: File, into: File) {
        SevenZFile.builder().setFile(archive).get().use { z ->
            val root = into.canonicalFile
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                val target = File(root, e.name).canonicalFile
                if (!target.path.startsWith(root.path + File.separator)) throw Refused(Reason.DAMAGED, e.name)
                target.parentFile?.mkdirs()
                target.outputStream().use { out ->
                    val buffer = ByteArray(1 shl 16)
                    while (true) {
                        val n = z.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                    }
                }
            }
        }
    }

    /**
     * One `.garcpatch`: the archive's header and file table are the base's with each member's new place and size
     * (all in the manifest, so the size is known up front), then the members one after another.
     */
    internal class GarcPatch(file: File) : AutoCloseable {
        private val zip = ZipFile(file)
        private class Record(
            val entry: Int, val sub: Int, val copy: Boolean, val sourceOffset: Long, val sourceLength: Int,
            val targetLength: Int, val padded: Int, val rawBlob: String?, val recipeBlob: String?, val rawMode: String?,
            val rawSize: Int, val sourceLz: Boolean, val targetLz: Boolean,
        )
        private val records: List<Record>
        val targetSize: Long
        private val targetSha: String

        init {
            val m = zip.getInputStream(zip.getEntry("manifest.json") ?: throw Refused(Reason.DAMAGED, "manifest")).use {
                Json.parseToJsonElement(it.readBytes().decodeToString()).jsonObject
            }
            if (m.string("format") != "XY-GARC-PATCH-2") throw Refused(Reason.UNSUPPORTED, m.string("format").orEmpty())
            targetSize = m.long("target_size")
            targetSha = m.string("target_sha256").orEmpty()
            records = m.getValue("records").jsonArray.map { it.jsonObject }.map { r ->
                val mode = r.string("mode")
                if (mode != "copy_packed" && mode != "rebuild_raw") throw Refused(Reason.UNSUPPORTED, mode.orEmpty())
                fun lz(key: String) = when (r.string(key)) {
                    null, "raw" -> false
                    "lz11" -> true
                    else -> throw Refused(Reason.UNSUPPORTED, r.string(key).orEmpty())
                }
                val rawMode = r.string("raw_mode")
                if (mode == "rebuild_raw" && rawMode != "delta" && rawMode != "xor_zlib") throw Refused(Reason.UNSUPPORTED, rawMode.orEmpty())
                Record(
                    r.long("entry_index").toInt(), r.long("sub_index").toInt(), mode == "copy_packed",
                    r.long("source_offset"), size(r.long("source_length")), size(r.long("target_length")),
                    size(r.long("target_padded_length")), r.string("raw_blob"), r.string("recipe_blob"), rawMode,
                    if (mode == "rebuild_raw") size(r.long("raw_size")) else 0, lz("source_encoding"), lz("target_encoding"),
                )
            }
        }

        fun write(base: N3dsImage, f: N3dsImage.RomFile, sink: OutputStream) {
            val sha = MessageDigest.getInstance("SHA-256")
            fun emit(b: ByteArray, count: Int = b.size) { sha.update(b, 0, count); sink.write(b, 0, count) }

            val start = ByteArray(0x1C).also { base.readRom(f, 0, it) }
            if (String(start, 0, 4, Charsets.US_ASCII) != "CRAG" || le32(start, 4) != 0x1C) throw Refused(Reason.WRONG_DUMP, f.path)
            val dataAt = size(u32(start, 0x10))
            val head = ByteArray(dataAt).also { base.readRom(f, 0, it) }
            // FATO (the entries' places in FATB), FATB (per entry a bit per sub-file, then start / end / length), FIMB.
            val fatb = 0x1C + le32(head, 0x1C + 4)
            val entries = le32(head, fatb + 8)
            val fimb = fatb + le32(head, fatb + 4)
            if (String(head, fatb, 4, Charsets.US_ASCII) != "BTAF" || fimb + 12 != dataAt) throw Refused(Reason.WRONG_DUMP, f.path)
            var at = fatb + 12
            var next = 0
            var offset = 0L
            var largest = 0
            for (entry in 0 until entries) {
                val bits = le32(head, at)
                at += 4
                for (sub in 0 until 32) {
                    if (bits ushr sub and 1 == 0) continue
                    val r = records.getOrNull(next++)?.takeIf { it.entry == entry && it.sub == sub } ?: throw Refused(Reason.WRONG_DUMP, f.path)
                    put32(head, at, offset)
                    put32(head, at + 4, offset + r.padded)
                    put32(head, at + 8, r.targetLength.toLong())
                    at += 12
                    offset += r.padded
                    largest = maxOf(largest, r.targetLength)
                }
            }
            if (next != records.size || dataAt + offset != targetSize) throw Refused(Reason.DAMAGED, f.path)
            put32(head, 0x14, targetSize)
            put32(head, 0x18, largest.toLong())
            put32(head, fimb + 8, offset)
            emit(head)

            val padding = ByteArray(16) { 0xFF.toByte() }
            for (r in records) {
                if (r.sourceOffset + r.sourceLength > f.size) throw Refused(Reason.WRONG_DUMP, f.path)
                val source = ByteArray(r.sourceLength).also { base.readRom(f, r.sourceOffset, it) }
                val target = if (r.copy) source else {
                    val raw = if (r.sourceLz) Lz11.unpack(source) else source
                    val blob = inflate(r.rawBlob)
                    val changed = if (r.rawMode == "delta") rdp2(raw, blob) else {
                        if (blob.size != r.rawSize) throw Refused(Reason.DAMAGED, r.rawBlob.orEmpty())
                        for (i in 0 until minOf(blob.size, raw.size)) blob[i] = (blob[i].toInt() xor raw[i].toInt()).toByte()
                        blob
                    }
                    if (changed.size != r.rawSize) throw Refused(Reason.BAD_RESULT, f.path)
                    if (r.targetLz) lzr2(changed, inflate(r.recipeBlob)) else changed
                }
                if (target.size != r.targetLength || r.padded < r.targetLength || r.padded - r.targetLength > padding.size) throw Refused(Reason.BAD_RESULT, f.path)
                emit(target)
                emit(padding, r.padded - r.targetLength)
            }
            if (sha.digest().joinToString("") { "%02x".format(it) } != targetSha) throw Refused(Reason.BAD_RESULT, f.path)
        }

        /** A zlib-packed member of the patch, at most [MAX_BLOB] unpacked. */
        private fun inflate(name: String?): ByteArray {
            val e = name?.let { zip.getEntry(it) } ?: throw Refused(Reason.DAMAGED, name.orEmpty())
            val packed = zip.getInputStream(e).use { it.readBytes() }
            val inflater = Inflater()
            try {
                inflater.setInput(packed)
                val out = java.io.ByteArrayOutputStream(packed.size * 3)
                val buffer = ByteArray(1 shl 16)
                while (!inflater.finished()) {
                    val n = inflater.inflate(buffer)
                    if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) throw Refused(Reason.DAMAGED, name)
                    out.write(buffer, 0, n)
                    if (out.size() > MAX_BLOB) throw Refused(Reason.DAMAGED, name)
                }
                return out.toByteArray()
            } catch (e: java.util.zip.DataFormatException) {
                throw Refused(Reason.DAMAGED, name)
            } finally {
                inflater.end()
            }
        }

        override fun close() = zip.close()
    }

    companion object {
        private const val MAX_BLOB = 64 shl 20

        /** The ExeFS's own names and what the patch calls their files. */
        private val EXE_NAMES = mapOf(".code" to "code.bin", "banner" to "banner.bin", "icon" to "icon.bin", "logo" to "logo.bin")

        private fun size(v: Long): Int {
            if (v < 0 || v > MAX_BLOB) throw Refused(Reason.DAMAGED, "size $v")
            return v.toInt()
        }

        private fun JsonObject.string(key: String): String? = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
        private fun JsonObject.long(key: String): Long = runCatching { getValue(key).jsonPrimitive.long }.getOrElse { throw Refused(Reason.DAMAGED, key) }

        private fun titleId(text: String?): Long =
            text?.removePrefix("0x")?.toLongOrNull(16) ?: throw Refused(Reason.DAMAGED, "title id")

        /** True for a zip that names itself an X / Y Legacy patch set (cheap: the zip's file list alone). */
        fun looksLikePatch(zip: File): Boolean = runCatching {
            ZipFile(zip).use { z -> z.entries().asSequence().any { it.name.endsWith(IDENTITY) } }
        }.getOrDefault(false)

        private const val IDENTITY = "_legacy_hardware_identity.json"

        /** [zip] read as a patch set: its two small JSON files. */
        fun open(zip: File): XyLegacyPatch {
            try {
                ZipFile(zip).use { z ->
                    val identity = z.entries().asSequence().firstOrNull { it.name.endsWith(IDENTITY) } ?: throw Refused(Reason.NOT_A_PATCH)
                    val root = identity.name.removeSuffix(IDENTITY)
                    fun json(name: String): JsonObject {
                        val e = z.getEntry(root + name) ?: throw Refused(Reason.DAMAGED, name)
                        if (e.size > (8 shl 20)) throw Refused(Reason.DAMAGED, name)
                        return Json.parseToJsonElement(z.getInputStream(e).use { it.readBytes() }.decodeToString()).jsonObject
                    }
                    val id = json(IDENTITY)
                    if (id.string("format")?.startsWith("XY-LEGACY-HARDWARE-CCI") != true) throw Refused(Reason.UNSUPPORTED, id.string("format").orEmpty())
                    val manifest = json("_base_manifest.json")
                    if (manifest.string("format") != "XY-BASE-MANIFEST-1") throw Refused(Reason.UNSUPPORTED, manifest.string("format").orEmpty())
                    val files = manifest.getValue("files").jsonArray.map { it.jsonObject }.associate { (it.string("path") ?: throw Refused(Reason.DAMAGED)) to it.long("size") }
                    return XyLegacyPatch(
                        zip, root, id.string("game").orEmpty(), titleId(id.string("vanilla_title_id")),
                        titleId(id.string("application_title_id")), manifest.string("display_name") ?: "Legacy", files,
                    )
                }
            } catch (e: Refused) {
                throw e
            } catch (e: Exception) {
                throw Refused(Reason.DAMAGED, e.toString())
            }
        }

        /**
         * A delta of the hack's own ("RDP2"): the source's and target's sizes, a count, then that many steps, each
         * a copy from the source (offset, length) or bytes of its own (length, the bytes).
         */
        internal fun rdp2(source: ByteArray, delta: ByteArray): ByteArray {
            try {
                if (String(delta, 0, 4, Charsets.US_ASCII) != "RDP2" || le64(delta, 4) != source.size.toLong()) throw Refused(Reason.WRONG_DUMP, "delta")
                val out = ByteArray(size(le64(delta, 12)))
                val steps = u32(delta, 24)
                var at = 28
                var to = 0
                for (i in 0 until steps) {
                    when (delta[at++].toInt()) {
                        0 -> {
                            val from = size(le64(delta, at)); val n = size(le64(delta, at + 8)); at += 16
                            source.copyInto(out, to, from, from + n); to += n
                        }
                        1 -> {
                            val n = size(le64(delta, at)); at += 8
                            delta.copyInto(out, to, at, at + n); at += n; to += n
                        }
                        else -> throw Refused(Reason.UNSUPPORTED, "delta step")
                    }
                }
                if (to != out.size || at != delta.size) throw Refused(Reason.DAMAGED, "delta")
                return out
            } catch (e: IndexOutOfBoundsException) {
                throw Refused(Reason.DAMAGED, "delta")
            }
        }

        /**
         * [raw] packed as LZ11 by a "recipe" ("LZR2"): the packed stream's flag bytes and its back-reference
         * tokens as the hack's packer chose them, so the bytes come out the same; the literals are [raw]'s own.
         */
        internal fun lzr2(raw: ByteArray, recipe: ByteArray): ByteArray {
            try {
                if (String(recipe, 0, 4, Charsets.US_ASCII) != "LZR2" || le64(recipe, 4) != raw.size.toLong()) throw Refused(Reason.DAMAGED, "recipe")
                val out = ByteArray(size(le64(recipe, 12)))
                val flagCount = size(u32(recipe, 20))
                val tokenBytes = size(u32(recipe, 24))
                if (28 + flagCount + tokenBytes != recipe.size) throw Refused(Reason.DAMAGED, "recipe")
                var token = 28 + flagCount
                var to = 0
                out[to++] = 0x11
                if (raw.size < (1 shl 24)) {
                    out[to++] = raw.size.toByte(); out[to++] = (raw.size shr 8).toByte(); out[to++] = (raw.size shr 16).toByte()
                } else {
                    to += 3
                    put32(out, to, raw.size.toLong()); to += 4
                }
                var from = 0
                for (f in 0 until flagCount) {
                    val flags = recipe[28 + f].toInt() and 0xFF
                    out[to++] = flags.toByte()
                    for (bit in 0 until 8) {
                        if (from >= raw.size) break
                        if (flags and (0x80 shr bit) == 0) { out[to++] = raw[from++]; continue }
                        val a = recipe[token].toInt() and 0xFF
                        val length: Int
                        val bytes: Int
                        when (a shr 4) {
                            0 -> { bytes = 3; length = ((a and 15) shl 4 or ((recipe[token + 1].toInt() and 0xFF) shr 4)) + 0x11 }
                            1 -> { bytes = 4; length = ((a and 15) shl 12 or ((recipe[token + 1].toInt() and 0xFF) shl 4) or ((recipe[token + 2].toInt() and 0xFF) shr 4)) + 0x111 }
                            else -> { bytes = 2; length = (a shr 4) + 1 }
                        }
                        recipe.copyInto(out, to, token, token + bytes)
                        to += bytes; token += bytes; from += length
                    }
                }
                if (from != raw.size || token != recipe.size || to != out.size) throw Refused(Reason.DAMAGED, "recipe")
                return out
            } catch (e: IndexOutOfBoundsException) {
                throw Refused(Reason.DAMAGED, "recipe")
            }
        }
    }

    /** Nintendo's LZ11 (type 0x11), as the games' archives pack their members. */
    internal object Lz11 {
        fun unpack(d: ByteArray): ByteArray {
            try {
                if (d[0].toInt() != 0x11) throw Refused(Reason.WRONG_DUMP, "not LZ11")
                var size = (d[1].toInt() and 0xFF) or ((d[2].toInt() and 0xFF) shl 8) or ((d[3].toInt() and 0xFF) shl 16)
                var p = 4
                if (size == 0) { size = size(u32(d, 4)); p = 8 }
                val out = ByteArray(size)
                var q = 0
                while (q < size) {
                    val flags = d[p++].toInt() and 0xFF
                    for (bit in 0 until 8) {
                        if (q >= size) break
                        if (flags and (0x80 shr bit) == 0) { out[q++] = d[p++]; continue }
                        val a = d[p].toInt() and 0xFF
                        val b = d[p + 1].toInt() and 0xFF
                        val length: Int
                        val back: Int
                        when (a shr 4) {
                            0 -> { val c = d[p + 2].toInt() and 0xFF; length = ((a and 15) shl 4 or (b shr 4)) + 0x11; back = ((b and 15) shl 8 or c) + 1; p += 3 }
                            1 -> {
                                val c = d[p + 2].toInt() and 0xFF; val e = d[p + 3].toInt() and 0xFF
                                length = ((a and 15) shl 12 or (b shl 4) or (c shr 4)) + 0x111; back = ((c and 15) shl 8 or e) + 1; p += 4
                            }
                            else -> { length = (a shr 4) + 1; back = ((a and 15) shl 8 or b) + 1; p += 2 }
                        }
                        for (k in 0 until length) { out[q] = out[q - back]; q++ }
                    }
                }
                return out
            } catch (e: IndexOutOfBoundsException) {
                throw Refused(Reason.WRONG_DUMP, "LZ11")
            }
        }
    }
}
