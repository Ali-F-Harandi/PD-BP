package com.pokedaisy.app.n3ds

import android.content.Context
import android.util.Log
import com.pokedaisy.app.AppStorage
import com.pokedaisy.app.GameSaves
import com.pokedaisy.app.companion.i18n.tr
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import okio.Path.Companion.toOkioPath

/**
 * Where a 3DS game's save lives and what has to be there before the game boots.
 *
 * Azahar keeps a cart's save as the save archive's files (Pokemon X / Y: one file, `main`) in its emulated SD card, under
 * [root]: `sdmc/Nintendo 3DS/<id0>/<id1>/title/<high>/<low>/data/00000001/`, with the archive's format in
 * `00000001.metadata` beside the folder. **Without that file the game is told its save isn't formatted and formats it
 * again at boot, deleting the save** (seen headless: docs/3DS_GAMES_PLAN.md). So before every boot [prepare] writes the
 * format of a game it knows, refuses to boot a save of a game it doesn't, and copies the save aside first.
 */
object N3dsSaves {
    private const val TAG = "pokedaisy/n3ds"
    private const val ZEROS = "00000000000000000000000000000000"
    private const val KEEP_BACKUPS = 10

    /** A save archive's format as the game makes it (FS:FormatSaveData), Azahar's `ArchiveFormatInfo`. */
    class Format(val totalSize: Int, val directories: Int, val files: Int, val duplicate: Boolean)

    /** Formats seen from each game making its own new save. */
    private val FORMATS = mapOf(
        N3dsCart.POKEMON_X_USA to Format(0x40000, 1, 1, true),
        N3dsCart.POKEMON_Y_USA to Format(0x40000, 1, 1, true),
        // X Legacy's own new save (headless, 2026-11-28, the game PATCH A ROM built): X's format under its own title id.
        N3dsCart.POKEMON_X_LEGACY to Format(0x40000, 1, 1, true),
        N3dsCart.POKEMON_Y_LEGACY to Format(0x40000, 1, 1, true),
        // Omega Ruby's own new save (headless, 2026-11-17): X's format; Alpha Sapphire's the same.
        N3dsCart.POKEMON_OR_USA to Format(0x40000, 1, 1, true),
        N3dsCart.POKEMON_AS_USA to Format(0x40000, 1, 1, true),
        // Sun's own new save (headless, 2026-11-17): X's format again; Moon the same.
        N3dsCart.POKEMON_SUN_USA to Format(0x40000, 1, 1, true),
        N3dsCart.POKEMON_MOON_USA to Format(0x40000, 1, 1, true),
    )

    /** Azahar's user folder: its SD card, NAND, config and shader caches. On the shared storage, so a save can be put
     * in or copied out over USB. */
    fun root(context: Context): File = File(AppStorage.root(context), "n3ds")

    fun saveFolder(context: Context, titleId: Long): File = saveFolder(root(context), titleId)

    fun saveFolder(root: File, titleId: Long): File {
        val high = String.format(Locale.US, "%08x", (titleId ushr 32).toInt())
        val low = String.format(Locale.US, "%08x", titleId.toInt())
        return File(root, "sdmc/Nintendo 3DS/$ZEROS/$ZEROS/title/$high/$low/data/00000001")
    }

    /** The size of each game's save file, `main` (the save archive's one file; X / Y's checked on Citra saves). */
    private val MAIN_SIZES = mapOf(
        N3dsCart.POKEMON_X_USA to 0x65600, N3dsCart.POKEMON_Y_USA to 0x65600,
        N3dsCart.POKEMON_X_LEGACY to 0x65600, N3dsCart.POKEMON_Y_LEGACY to 0x65600,
        N3dsCart.POKEMON_OR_USA to 0x76000, N3dsCart.POKEMON_AS_USA to 0x76000,
        N3dsCart.POKEMON_SUN_USA to 0x6BE00, N3dsCart.POKEMON_MOON_USA to 0x6BE00,
    )

    /** The library's LOAD SAVE for a 3DS game: [load] into the app's own folder. Call with the game closed. */
    fun load(context: Context, titleId: Long, picked: ByteArray): GameSaves.Result = load(root(context), titleId, picked)

    /**
     * [picked] (another emulator's or a console's `main`) becomes the game's save: checked to be this game's by its size,
     * the save there now copied to `backups/` first, the format file written if missing (else the game formats the save
     * away at boot), and `main` replaced in one rename, so a failure leaves the old save in place.
     */
    fun load(root: File, titleId: Long, picked: ByteArray): GameSaves.Result {
        val size = MAIN_SIZES[titleId] ?: return GameSaves.Result.Failed(tr("PokeDaisy can't load a save into this game yet"))
        val format = FORMATS[titleId] ?: return GameSaves.Result.Failed(tr("PokeDaisy can't load a save into this game yet"))
        if (picked.size != size) return GameSaves.Result.Failed(tr("That isn't a save of this game"))
        val folder = saveFolder(root, titleId)
        val main = File(folder, "main")
        // Beside the archive's folder, never in it: every file in there is one of the save's.
        val tmp = File(folder.parentFile, "main.tmp")
        return try {
            folder.mkdirs()
            folder.listFiles()?.filter { it.isFile }.orEmpty().takeIf { it.isNotEmpty() }?.let { backup(root, titleId, it) }
            FileOutputStream(tmp).use { it.write(picked); it.fd.sync() }
            if (!metadata(folder).isFile) writeFormat(metadata(folder), format)
            Files.move(tmp.toPath(), main.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            runCatching { Log.i(TAG, "loaded a save into ${java.lang.Long.toHexString(titleId)}") }   // (JVM tests: no Log)
            GameSaves.Result.Loaded(main.toOkioPath(), null)
        } catch (e: Exception) {
            runCatching { Log.w(TAG, "loading a save into ${java.lang.Long.toHexString(titleId)} failed", e) }
            tmp.delete()
            GameSaves.Result.Failed(tr("Can't write the save"))
        }
    }

    private fun metadata(folder: File) = File(folder.parentFile, "00000001.metadata")

    /** What [prepare] found: OK to boot, or why not. */
    sealed class Ready {
        object Ok : Ready()
        class Refused(val reason: String) : Ready()
    }

    /**
     * Before a boot: a save without its format file gets the game's format written (or, for a game whose format isn't
     * known, the boot is refused: it would format the save away), and a save there is copied to `backups/` first.
     */
    fun prepare(context: Context, titleId: Long): Ready {
        val folder = saveFolder(context, titleId)
        val files = folder.listFiles()?.filter { it.isFile }.orEmpty()
        if (files.isEmpty()) return Ready.Ok // a new game: the game formats its own save
        if (!metadata(folder).isFile) {
            val format = FORMATS[titleId]
                ?: return Ready.Refused("This game's save has no format file, and PokeDaisy doesn't know the game's own.")
            writeFormat(metadata(folder), format)
            Log.i(TAG, "wrote the save format for ${java.lang.Long.toHexString(titleId)}")
        }
        backup(root(context), titleId, files)
        return Ready.Ok
    }

    private fun writeFormat(file: File, f: Format) {
        val b = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(f.totalSize).putInt(f.directories).putInt(f.files).put(if (f.duplicate) 1 else 0)
        file.writeBytes(b.array())
    }

    /** The save's files, as they are before this boot, into `backups/<title id>/<time>/`; the newest [KEEP_BACKUPS]
     * that differ from each other are kept. */
    private fun backup(root: File, titleId: Long, files: List<File>) {
        val dir = File(root, "backups/" + java.lang.Long.toHexString(titleId))
        val previous = dir.listFiles()?.filter { it.isDirectory }?.maxByOrNull { it.name }
        if (previous != null && files.all { f -> File(previous, f.name).let { it.isFile && it.readBytes().contentEquals(f.readBytes()) } }) return
        val to = File(dir, SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()))
        to.mkdirs()
        files.forEach { it.copyTo(File(to, it.name), overwrite = true) }
        dir.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }?.drop(KEEP_BACKUPS)?.forEach { it.deleteRecursively() }
    }
}
