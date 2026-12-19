package com.pokedaisy.app.companion.ui.theme

import com.pokedaisy.app.BpsPatch
import okio.Buffer
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.buffer
import okio.openZip
import okio.use
import kotlin.random.Random

/**
 * Platform-neutral theme pack (.zip) and bare theme (.json) I/O: reading with every [LookLimits] cap,
 * scaling/normalizing pictures via a platform hook ([prepare]), and writing a standard ZIP for EXPORT ([zip]).
 */
object ThemePackZip {
    fun isZip(b: ByteArray): Boolean =
        b.size >= 4 && b[0] == 0x50.toByte() && b[1] == 0x4B.toByte() && b[2] == 3.toByte() && b[3] == 4.toByte()

    /** [raw] as a theme pack's entries (if a zip) or a bare JSON file as [ThemePack.THEME_FILE]. */
    fun readBytes(raw: ByteArray): Map<String, ByteArray> {
        LookLimits.checkSize(raw.size.toLong(), LookLimits.PACK_BYTES, "theme")
        return if (isZip(raw)) unzip(raw) else {
            LookLimits.checkSize(raw.size.toLong(), LookLimits.THEME_CHARS, "theme")
            mapOf(ThemePack.THEME_FILE to raw)
        }
    }

    /**
     * Scales a pack's pictures through [processPicture] and re-keys each picture slot so its extension matches the
     * processed bytes (e.g. a BMP converted to JPEG). Non-picture entries are kept as-is.
     */
    fun prepare(files: Map<String, ByteArray>, processPicture: (ByteArray) -> ByteArray): Map<String, ByteArray> =
        files.mapValues { (name, bytes) ->
            if (LookSlot.parse(name) == null) bytes else processPicture(bytes)
        }.entries.associate { (name, bytes) ->
            val slot = LookSlot.parse(name)?.first
            val kind = if (slot != null) PictureKind.of(bytes) else null
            (if (slot != null && kind != null) slot.base + kind.extension else name) to bytes
        }

    /**
     * Unpacks [raw] (a .zip) enforcing [LookLimits.PACK_ENTRIES], [LookLimits.PACK_UNPACKED_BYTES],
     * [ThemePack.allowedName], and [ThemePack.maxBytes] while streaming so a zip bomb stops at the cap.
     */
    fun unzip(raw: ByteArray): Map<String, ByteArray> {
        val temp = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-theme-${Random.nextLong().toULong()}.zip"
        val out = LinkedHashMap<String, ByteArray>()
        try {
            FileSystem.SYSTEM.write(temp) { write(raw) }
            val zip = try {
                FileSystem.SYSTEM.openZip(temp)
            } catch (_: Throwable) {
                throw LookImportError("Not a theme file: it isn't JSON")
            }
            var total = 0L
            for (entry in zip.listRecursively("/".toPath())) {
                if (zip.metadataOrNull(entry)?.isRegularFile != true) continue
                val rel = entry.toString().removePrefix("/").replace('\\', '/')
                // A pack's files sit at its top (a folder some zip tools add around them is dropped); anything else is refused.
                val name = rel.substringAfterLast('/')
                if (name.startsWith("._") || rel.startsWith("__MACOSX/") || "/__MACOSX/" in rel) continue
                if (!ThemePack.allowedName(name)) throw LookImportError("A theme pack can't hold \"{0}\"", name.take(40))
                if (out.size >= LookLimits.PACK_ENTRIES) throw LookImportError("That theme pack has too many files")
                if (name in out) throw LookImportError("That theme pack has \"{0}\" twice", name)
                val maxEntry = ThemePack.maxBytes(name).toLong()
                val buf = Buffer()
                zip.source(entry).buffer().use { src ->
                    while (true) {
                        val n = src.read(buf, 64L * 1024L)
                        if (n < 0L) break
                        total += n
                        if (total > LookLimits.PACK_UNPACKED_BYTES || buf.size > maxEntry) {
                            throw LookImportError("That theme file is too big ({0} at most)", LookLimits.mb(LookLimits.PACK_UNPACKED_BYTES))
                        }
                    }
                }
                out[name] = buf.readByteArray()
            }
        } finally {
            FileSystem.SYSTEM.delete(temp, mustExist = false)
        }
        if (out.isEmpty()) throw LookImportError("Not a theme file: it isn't JSON")
        return out
    }

    /** Packs [files] into a standard ZIP archive (STORE method, UTF-8 names) for EXPORT. */
    fun zip(files: Map<String, ByteArray>): ByteArray {
        val out = Buffer()
        class Central(val name: ByteArray, val crc: Int, val size: Int, val offset: Int)
        val entries = ArrayList<Central>(files.size)
        for ((name, data) in files) {
            val nameBytes = name.encodeToByteArray()
            val crc = BpsPatch.crc32(data, data.size).toInt()
            val offset = out.size.toInt()
            entries += Central(nameBytes, crc, data.size, offset)
            // Local file header
            out.writeIntLe(0x04034B50)
            out.writeShortLe(20) // version needed
            out.writeShortLe(0x0800) // UTF-8 filename flag
            out.writeShortLe(0) // compression: STORE
            out.writeShortLe(0) // mod time
            out.writeShortLe(0) // mod date
            out.writeIntLe(crc)
            out.writeIntLe(data.size)
            out.writeIntLe(data.size)
            out.writeShortLe(nameBytes.size)
            out.writeShortLe(0) // extra length
            out.write(nameBytes)
            out.write(data)
        }
        val cdOffset = out.size.toInt()
        for (e in entries) {
            // Central directory file header
            out.writeIntLe(0x02014B50)
            out.writeShortLe(20) // version made by
            out.writeShortLe(20) // version needed
            out.writeShortLe(0x0800) // UTF-8 filename flag
            out.writeShortLe(0) // compression: STORE
            out.writeShortLe(0) // mod time
            out.writeShortLe(0) // mod date
            out.writeIntLe(e.crc)
            out.writeIntLe(e.size)
            out.writeIntLe(e.size)
            out.writeShortLe(e.name.size)
            out.writeShortLe(0) // extra length
            out.writeShortLe(0) // comment length
            out.writeShortLe(0) // disk number
            out.writeShortLe(0) // internal attrs
            out.writeIntLe(0) // external attrs
            out.writeIntLe(e.offset)
            out.write(e.name)
        }
        val cdSize = out.size.toInt() - cdOffset
        // End of central directory record
        out.writeIntLe(0x06054B50)
        out.writeShortLe(0) // disk number
        out.writeShortLe(0) // cd start disk
        out.writeShortLe(entries.size)
        out.writeShortLe(entries.size)
        out.writeIntLe(cdSize)
        out.writeIntLe(cdOffset)
        out.writeShortLe(0) // comment length
        return out.readByteArray()
    }
}
