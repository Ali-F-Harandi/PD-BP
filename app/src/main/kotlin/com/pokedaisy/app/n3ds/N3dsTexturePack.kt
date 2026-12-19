package com.pokedaisy.app.n3ds

import java.io.File
import java.io.IOException
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.ZipFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * A texture pack for a 3DS game, in the format Citra and Azahar share: a zip of replacement pictures named for the
 * texture they stand in for (`tex1_256x128_<hash>_<format>_mip0.png`, in any folders) and a `pack.json` saying how
 * they're stored. The emulator looks in `<user folder>/load/textures/<program id>/`, so a pack is unpacked there for
 * one game ([install]) and the game's next boot turns custom textures on ([N3dsNative.setCustomTextures]).
 *
 * Only the pictures and `pack.json` are taken: a pack's emulator settings file (`<title id>.ini`) is left out, since
 * the app sets its emulator up itself. A pack is somebody's files off the internet, so every entry is checked: its
 * name, where it would land, its size, how many there are. File work only (no Android): `N3dsTexturePackTest`.
 */
object N3dsTexturePack {
    class Refused(val reason: Reason) : Exception(reason.name)

    enum class Reason { NOT_A_PACK, TOO_BIG, DAMAGED }

    /** What a pack says about itself, and what's in it. */
    class Info(val author: String, val version: String, val description: String, val textures: Int, val bytes: Long)

    private const val MAX_TEXTURES = 60_000
    private const val MAX_TEXTURE_BYTES = 64L shl 20
    private const val MAX_PACK_BYTES = 4L shl 30
    private const val MAX_JSON_BYTES = 4 shl 20
    private val PICTURES = setOf("png", "dds")
    private const val MARK = ".pokedaisy-pack"

    /** Where Azahar looks for [titleId]'s replacement textures under its user folder [root]. */
    fun folder(root: File, titleId: Long): File = File(root, "load/textures/${String.format(Locale.US, "%016X", titleId)}")

    private fun isTexture(name: String): Boolean {
        val file = name.substringAfterLast('/')
        return file.startsWith("tex1_") && file.substringAfterLast('.', "").lowercase() in PICTURES
    }

    /**
     * How [zip] spells its names: UTF-8, else the DOS code page Windows' own zipper writes without saying so ("Pokémon"
     * in a folder's name isn't UTF-8 there and Java refuses the whole zip: an Alpha Sapphire pack on a Thor Max said
     * "check there's free space", Discord, 1.7.1-beta.2).
     */
    private fun namesIn(zip: File): Charset = try {
        ZipFile(zip).use { z -> z.entries().asSequence().forEach { it.name } }
        Charsets.UTF_8
    } catch (e: Exception) {
        // Android's ZipFile refuses such a name as it's read (IllegalArgumentException), a newer Java's as the zip opens
        // (ZipException "bad entry name"). A zip that's damaged for another reason fails again below, as damaged.
        if (e !is IllegalArgumentException && e !is java.util.zip.ZipException) throw e
        Charset.forName("IBM437")
    }

    /** True for a zip holding replacement textures (its file list alone is read). */
    fun looksLikePack(zip: File): Boolean = runCatching {
        ZipFile(zip, namesIn(zip)).use { z -> z.entries().asSequence().any { !it.isDirectory && isTexture(it.name) } }
    }.getOrDefault(false)

    /** The pack added for [titleId] with [install], or null (textures a player copied in by hand count too). */
    fun installed(root: File, titleId: Long): Info? {
        val dir = folder(root, titleId)
        var count = 0
        var bytes = 0L
        dir.walkTopDown().maxDepth(8).forEach { f ->
            if (f.isFile && isTexture(f.name)) { count++; bytes += f.length() }
        }
        if (count == 0) return null
        return info(File(dir, "pack.json").takeIf { it.isFile && it.length() <= MAX_JSON_BYTES }?.readText(), count, bytes)
    }

    private fun info(json: String?, textures: Int, bytes: Long): Info {
        val o = json?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        fun text(key: String) = (o?.get(key) as? JsonPrimitive)?.content.orEmpty().take(200)
        return Info(text("author"), text("version"), text("description"), textures, bytes)
    }

    /**
     * [zip]'s textures unpacked for [titleId], in place of any pack there before. Unpacked beside the folder first
     * and swapped in whole, so a pack that turns out broken halfway leaves the old one. [onProgress]: 0..1.
     */
    fun install(zip: File, root: File, titleId: Long, onProgress: (Float) -> Unit = {}): Info {
        val dir = folder(root, titleId)
        val fresh = File(dir.parentFile, dir.name + ".new")
        try {
            ZipFile(zip, namesIn(zip)).use { z ->
                val entries = z.entries().asSequence().filter { !it.isDirectory }.toList()
                val textures = entries.filter { isTexture(it.name) }
                if (textures.isEmpty()) throw Refused(Reason.NOT_A_PACK)
                if (textures.size > MAX_TEXTURES || textures.any { it.size > MAX_TEXTURE_BYTES } ||
                    textures.sumOf { maxOf(0L, it.size) } > MAX_PACK_BYTES) throw Refused(Reason.TOO_BIG)
                fresh.deleteRecursively()
                if (!fresh.mkdirs()) throw IOException("texture folder")
                val base = fresh.canonicalFile
                // The pack's own settings: the pack.json nearest the zip's top.
                val json = entries.filter { it.name.substringAfterLast('/') == "pack.json" && it.size in 1..MAX_JSON_BYTES }
                    .minByOrNull { it.name.count { c -> c == '/' } }
                    ?.let { e -> z.getInputStream(e).use { it.readBytes() }.decodeToString() }
                    // It must at least parse: Azahar reads its three options without checking them.
                    ?.takeIf { text -> runCatching { Json.parseToJsonElement(text).jsonObject["options"]?.jsonObject }.getOrNull() != null }
                if (json != null) File(base, "pack.json").writeText(json)
                var written = 0L
                val buffer = ByteArray(1 shl 16)
                textures.forEachIndexed { index, e ->
                    // The entry's own folders, each name cleaned; nothing may land outside the pack's folder.
                    val parts = e.name.split('/').filter { it.isNotEmpty() && it != "." }
                    if (parts.any { it == ".." } || parts.size > 8) throw Refused(Reason.DAMAGED)
                    val target = File(base, parts.joinToString("/") { it.replace(Regex("[\\\\:*?\"<>|\\u0000-\\u001f]"), "_") }).canonicalFile
                    if (!target.path.startsWith(base.path + File.separator)) throw Refused(Reason.DAMAGED)
                    target.parentFile?.mkdirs()
                    z.getInputStream(e).use { input ->
                        target.outputStream().use { out ->
                            var size = 0L
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                size += n
                                written += n
                                // A zip can lie about an entry's size: count what really comes out.
                                if (size > MAX_TEXTURE_BYTES || written > MAX_PACK_BYTES) throw Refused(Reason.TOO_BIG)
                                out.write(buffer, 0, n)
                            }
                        }
                    }
                    onProgress((index + 1f) / textures.size)
                }
                File(base, MARK).writeText(zip.name)
                dir.deleteRecursively()
                if (!fresh.renameTo(dir)) throw IOException("texture folder swap")
                return info(json, textures.size, written)
            }
        } catch (e: java.util.zip.ZipException) {
            throw Refused(Reason.DAMAGED)
        } finally {
            fresh.deleteRecursively()
        }
    }

    /** The pack for [titleId] taken away (the game looks as it was from its next boot). */
    fun remove(root: File, titleId: Long) {
        folder(root, titleId).deleteRecursively()
    }
}
