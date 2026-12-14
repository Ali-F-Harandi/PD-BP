package com.pokedaisy.app

import android.content.Context
import android.net.Uri
import com.pokedaisy.app.companion.kits.GameKit
import com.pokedaisy.app.companion.kits.GameKitStore
import com.pokedaisy.app.companion.kits.KitError
import com.pokedaisy.app.companion.kits.KitLimits
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * Android host for [GameKitStore]: `files/kits/<id>.pdkit`, private to the app, never in the SETTINGS FILE or the
 * cloud. Delegates zip/unzip validation, storage, registry loading, and crash-guard markers to [GameKitStore].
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
    fun looksLikeKit(name: String, file: File): Boolean = GameKitStore.looksLikeKit(name, file.toOkioPath())

    /** A kit file of the app's own ([LibraryActivity]'s copy of one opened with it), read and deleted. */
    fun readOwnCopy(file: File): Map<String, ByteArray> = try {
        GameKitStore.unzipFile(file.toOkioPath())
    } finally {
        file.delete()
    }

    fun unzip(raw: ByteArray): Map<String, ByteArray> = GameKitStore.unzip(raw)

    /** Checks [files] as a kit and keeps it, over one with the same id: an official kit only by its own or a newer version. */
    fun add(context: Context, files: Map<String, ByteArray>): GameKit {
        val kit = GameKitStore.add(dir(context).toOkioPath(), files, Prefs(context).gameKitsOff, BuildConfig.VERSION_NAME)
        RomFolder.forgetVerdicts(context)
        load(context)
        return kit
    }

    fun delete(context: Context, id: String) {
        GameKitStore.delete(dir(context).toOkioPath(), id)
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
    fun list(context: Context): List<Stored> = listStored(context).map { Stored(it.path.toFile(), it.kit, it.error, it.off) }

    internal fun listStored(context: Context): List<GameKitStore.Stored> =
        GameKitStore.list(dir(context).toOkioPath(), Prefs(context).gameKitsOff, BuildConfig.VERSION_NAME)

    /** The registry from the kept kits: on with the flag, the turned-off ones left out. Cheap (a few small files). */
    fun load(context: Context) {
        GameKitStore.loadRegistry(
            enabled = FeatureFlags.gameKits(context),
            dir = dir(context).toOkioPath(),
            offIds = Prefs(context).gameKitsOff,
            appVersion = BuildConfig.VERSION_NAME,
        )
    }

    /** Written as a kit's game starts, removed after [SETTLED_MS] of play: found at the next launch, the kit stopped it. */
    fun startingMarker(context: Context) = GameKitStore.startingMarker(dir(context).toOkioPath()).toFile()

    fun gameStarting(context: Context, id: String) = GameKitStore.gameStarting(dir(context).toOkioPath(), id)

    fun gameSettled(context: Context) = GameKitStore.gameSettled(dir(context).toOkioPath())

    /** The kit whose game didn't settle last time, if any (and forgets it). */
    fun takeSuspect(context: Context): String? = GameKitStore.takeSuspect(dir(context).toOkioPath())

    const val SETTLED_MS = GameKitStore.SETTLED_MS
    const val MAX_KITS = GameKitStore.MAX_KITS
}
