package com.pokedaisy.app

import android.content.Context
import android.net.Uri
import com.pokedaisy.app.companion.kits.GameKit
import com.pokedaisy.app.companion.kits.GameKitRegistry
import com.pokedaisy.app.companion.kits.KitError
import com.pokedaisy.app.companion.kits.KitLimits
import com.pokedaisy.app.companion.kits.KitPackage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Game kits on Android (docs/plans/game-kits.md): `files/kits/<id>.pdkit`, private to the app, never in the SETTINGS FILE
 * or the cloud. A file the player picks is read with every [KitLimits] cap (a zip bomb stops at the cap), checked whole
 * by [KitPackage] and only then kept; the app reads its kept kits again each time ([load]), so an app update that reads
 * a kit differently says so rather than half reading it. A kit that stopped a game ([startingMarker]) is set aside.
 */
object GameKitFiles {
    fun dir(context: Context) = File(context.filesDir, "kits")

    /** A kit as kept, or why it can't be read now. */
    class Stored(val file: File, val kit: GameKit?, val error: String?, val off: Boolean) {
        val id: String get() = kit?.info?.id ?: file.nameWithoutExtension
    }

    /** [uri]'s bytes (capped) unzipped. */
    fun read(context: Context, uri: Uri): Map<String, ByteArray> {
        val raw = try {
            LookPictures.read(context, uri, KitLimits.PACKAGE_BYTES, "kit")
        } catch (e: com.pokedaisy.app.companion.ui.theme.LookImportError) {
            throw KitError(if (e.message.orEmpty().startsWith("That file")) "That file couldn't be read" else "That kit is too big")
        }
        return unzip(raw)
    }

    /** A file opened with the app that's a kit: its name says .pdkit, or it's a small zip with a kit.toml at its top. */
    fun looksLikeKit(name: String, file: File): Boolean {
        if (name.lowercase().endsWith(".pdkit")) return true
        if (file.length() > KitLimits.PACKAGE_BYTES) return false
        return runCatching {
            java.util.zip.ZipFile(file).use { z -> z.getEntry(KitPackage.KIT) != null }
        }.getOrDefault(false)
    }

    /** A kit file of the app's own ([LibraryActivity]'s copy of one opened with it), read and deleted. */
    fun readOwnCopy(file: File): Map<String, ByteArray> = try {
        if (file.length() > KitLimits.PACKAGE_BYTES) throw KitError("That kit is too big")
        unzip(file.readBytes())
    } finally {
        file.delete()
    }

    fun unzip(raw: ByteArray): Map<String, ByteArray> {
        if (raw.size > KitLimits.PACKAGE_BYTES) throw KitError("That kit is too big")
        if (!(raw.size >= 4 && raw[0] == 0x50.toByte() && raw[1] == 0x4B.toByte() && raw[2] == 3.toByte() && raw[3] == 4.toByte()))
            throw KitError("Not a game kit (a .pdkit file)")
        val out = LinkedHashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(raw)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                if (entry.name.startsWith("__MACOSX/") || entry.name.substringAfterLast('/').startsWith("._")) continue
                // A kit's files sit at its top: no folders, no paths.
                val name = entry.name
                if ('/' in name || '\\' in name || !KitPackage.allowedName(name)) throw KitError("A kit can't hold \"${name.take(40)}\"")
                if (name in out) throw KitError("The kit has \"$name\" twice")
                if (out.size >= KitLimits.PACKAGE_ENTRIES) throw KitError("The kit has too many files")
                val bytes = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = zip.read(buf)
                    if (n < 0) break
                    bytes.write(buf, 0, n)
                    total += n
                    if (total > KitLimits.UNPACKED_BYTES) throw KitError("The kit is too big")
                }
                out[name] = bytes.toByteArray()
            }
        }
        if (out.isEmpty()) throw KitError("Not a game kit (a .pdkit file)")
        return out
    }

    private fun zip(files: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { bos ->
        ZipOutputStream(bos).use { z -> for ((n, b) in files) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    /** Checks [files] as a kit and keeps it, over one with the same id: an official kit only by its own or a newer version. */
    fun add(context: Context, files: Map<String, ByteArray>): GameKit {
        val kit = KitPackage.read(files, BuildConfig.VERSION_NAME)
        val existing = list(context).firstOrNull { it.id == kit.info.id }?.kit
        if (existing != null && existing.official && kit.official && kit.info.version < existing.info.version)
            throw KitError("A newer version of this kit is already added")
        if (list(context).count { it.id != kit.info.id } >= MAX_KITS) throw KitError("You have $MAX_KITS kits: delete one first")
        val d = dir(context).apply { mkdirs() }
        val tmp = File(d, "${kit.info.id}.pdkit.tmp")
        tmp.writeBytes(zip(files))
        if (!tmp.renameTo(File(d, "${kit.info.id}.pdkit"))) { tmp.delete(); throw KitError("That kit couldn't be kept") }
        RomFolder.forgetVerdicts(context)
        load(context)
        return kit
    }

    fun delete(context: Context, id: String) {
        File(dir(context), "$id.pdkit").delete()
        Prefs(context).let { it.gameKitsOff = it.gameKitsOff - id }
        RomFolder.forgetVerdicts(context)
        load(context)
    }

    fun setOff(context: Context, id: String, off: Boolean) {
        Prefs(context).let { it.gameKitsOff = if (off) it.gameKitsOff + id else it.gameKitsOff - id }
        RomFolder.forgetVerdicts(context)
        load(context)
    }

    /** Every kept kit, read and checked again. */
    fun list(context: Context): List<Stored> {
        val off = Prefs(context).gameKitsOff
        return (dir(context).listFiles { f -> f.isFile && f.name.endsWith(".pdkit") } ?: emptyArray()).sortedBy { it.name }.map { f ->
            try {
                val kit = KitPackage.read(unzip(f.readBytes()), BuildConfig.VERSION_NAME)
                Stored(f, kit, null, kit.info.id in off)
            } catch (e: KitError) {
                Stored(f, null, e.message, false)
            } catch (e: Exception) {
                Stored(f, null, "That kit couldn't be read", false)
            }
        }
    }

    /** The registry from the kept kits: on with the flag, the turned-off ones left out. Cheap (a few small files). */
    fun load(context: Context) {
        val on = FeatureFlags.gameKits(context)
        GameKitRegistry.enabled = on
        GameKitRegistry.kits = if (!on) emptyList() else list(context).filter { !it.off && it.kit != null }.mapNotNull { it.kit }
    }

    /** Written as a kit's game starts, removed after [SETTLED_MS] of play: found at the next launch, the kit stopped it. */
    fun startingMarker(context: Context) = File(dir(context), "starting")

    fun gameStarting(context: Context, id: String) = runCatching { dir(context).mkdirs(); startingMarker(context).writeText(id) }

    fun gameSettled(context: Context) = runCatching { startingMarker(context).delete() }

    /** The kit whose game didn't settle last time, if any (and forgets it). */
    fun takeSuspect(context: Context): String? = runCatching {
        val f = startingMarker(context)
        if (!f.isFile) null else f.readText().trim().also { f.delete() }.takeIf { it.isNotEmpty() }
    }.getOrNull()

    const val SETTLED_MS = 30_000L
    const val MAX_KITS = 100
}
