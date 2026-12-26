package com.pokedaisy.app.n3ds

import android.content.Context
import android.util.Log
import com.pokedaisy.app.AppStorage
import com.pokedaisy.app.GameSaves
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.SavesLocation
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
    /** What the closed-game tools write beside `main` before it's moved into place (SaveEditFiles, SaveTradeJournal). */
    private val STAGED = Regex("main\\.(edit|trade)-[0-9a-f]+\\.tmp")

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
        // Ultra Sun's own new save (headless, 2026-12-13): Sun's format; Ultra Moon the same.
        N3dsCart.POKEMON_ULTRA_SUN to Format(0x40000, 1, 1, true),
        N3dsCart.POKEMON_ULTRA_MOON to Format(0x40000, 1, 1, true),
    )

    /** Azahar's user folder: its SD card, NAND, config and shader caches; the player's own folder when they picked one
     * (Settings > FOLDERS > 3DS GAMES, [customRoot]: Azahar's own user folder shares its saves), else `n3ds/` in the
     * app's folder. Read once a process: Azahar takes its user folder at its first start, so a new pick restarts the app. */
    fun root(context: Context): File = processRoot ?: synchronized(this) {
        processRoot ?: (customRoot(context)?.let(::File)?.takeIf { (it.isDirectory || it.mkdirs()) && it.canWrite() }
            ?: defaultRoot(context)).also { processRoot = it }
    }
    @Volatile private var processRoot: File? = null

    /** The app's own 3DS folder, used while no other is picked. */
    fun defaultRoot(context: Context): File = File(AppStorage.root(context), "n3ds")

    private const val DIR_KEY = "n3ds_dir_override"

    /** The folder picked in Settings > FOLDERS > 3DS GAMES, or null (the app's own). */
    fun customRoot(context: Context): String? =
        context.getSharedPreferences("pokedaisy", Context.MODE_PRIVATE).getString(DIR_KEY, null)?.takeIf { it.isNotBlank() }

    /** Kept now (commit, not apply): the app starts again right after ([com.pokedaisy.app.SettingsFile.restart]). */
    fun setCustomRoot(context: Context, path: String?): Boolean =
        context.getSharedPreferences("pokedaisy", Context.MODE_PRIVATE).edit().apply {
            if (path == null) remove(DIR_KEY) else putString(DIR_KEY, path)
        }.commit()

    /**
     * The folder Azahar keeps its files in, for a folder the player picked: its `User` folder when that one holds Azahar's
     * SD card or NAND (a desktop Azahar's portable folder, `Azahar/User/sdmc`: a player picked `Azahar` and PokeDaisy made
     * an `sdmc` of its own beside `User`, so the two apps never shared a save), else the pick itself.
     */
    fun azaharFolder(picked: File): File {
        fun holdsData(d: File) = File(d, "sdmc").isDirectory || File(d, "nand").isDirectory
        return listOf("User", "user").map { File(picked, it) }.firstOrNull(::holdsData) ?: picked
    }

    /** What [copyInto] did: files copied, files already there (left as they were), files it couldn't copy, and the games
     * (title ids) that had a save in both folders, where the new folder's is the one used from now on. */
    class Copied(val copied: Int, val kept: Int, val failed: Int, val savesInBoth: List<Long>)

    /** The folders Azahar remakes on its own: never copied (shader caches can be hundreds of MB). */
    private val NOT_COPIED = setOf("shaders", "log")

    /**
     * Before the 3DS folder changes to [to]: every file of [from] that [to] doesn't have yet is copied there (to a temporary
     * name, then renamed). Nothing already in [to] is written over and nothing in [from] is touched, so a save in both
     * stays as it is in each (reported in [Copied.savesInBoth]). [progress]: files done of the total.
     * One folder may hold the other (Azahar's `User` inside the `Azahar` folder in use): [to]'s own files are never walked
     * as [from]'s, and nothing is copied into [from].
     */
    fun copyInto(from: File, to: File, progress: (Int, Int) -> Unit = { _, _ -> }): Copied {
        val toCanon = runCatching { to.canonicalFile }.getOrDefault(to.absoluteFile)
        val fromCanon = runCatching { from.canonicalFile }.getOrDefault(from.absoluteFile)
        fun inside(f: File, dir: File) = f.path == dir.path || f.path.startsWith(dir.path + File.separator)
        val toInFrom = inside(toCanon, fromCanon)
        val files = if (from.isDirectory) from.walkTopDown()
            .onEnter {
                it == from || (it.relativeTo(from).invariantSeparatorsPath.substringBefore('/') !in NOT_COPIED &&
                    // [to] inside [from]: its files aren't [from]'s to copy.
                    !(toInFrom && inside(runCatching { it.canonicalFile }.getOrDefault(it.absoluteFile), toCanon)))
            }
            .filter { it.isFile }
            // [from] inside [to]: a file whose place in [to] is inside [from] would be copied into the folder being read.
            .filter { toInFrom || !inside(File(toCanon, it.relativeTo(from).path), fromCanon) }
            .toList() else emptyList()
        var copied = 0; var kept = 0; var failed = 0
        val both = mutableListOf<Long>()
        files.forEachIndexed { i, f ->
            val rel = f.relativeTo(from).invariantSeparatorsPath
            val dest = File(to, rel)
            if (dest.exists()) {
                kept++
                if (f.name == "main") titleOfSave(rel)?.let { id -> if (!dest.readBytes().contentEquals(f.readBytes())) both += id }
            } else {
                val ok = runCatching {
                    dest.parentFile?.mkdirs()
                    val tmp = File(dest.parentFile, dest.name + ".pokedaisy-copy")
                    f.copyTo(tmp, overwrite = true)
                    if (!tmp.renameTo(dest)) { tmp.delete(); error("rename") }
                }.isSuccess
                if (ok) copied++ else failed++
            }
            progress(i + 1, files.size)
        }
        return Copied(copied, kept, failed, both.distinct())
    }

    /** A save's title id from its path under the 3DS folder (`sdmc/.../title/<high>/<low>/data/00000001/main`). */
    internal fun titleOfSave(rel: String): Long? {
        val parts = rel.split('/')
        val t = parts.indexOf("title").takeIf { it >= 0 && it + 2 < parts.size } ?: return null
        return runCatching { (parts[t + 1].toLong(16) shl 32) or parts[t + 2].toLong(16) }.getOrNull()
    }

    fun saveFolder(context: Context, titleId: Long): File = saveFolder(root(context), titleId)

    fun saveFolder(root: File, titleId: Long): File {
        val high = String.format(Locale.US, "%08x", (titleId ushr 32).toInt())
        val low = String.format(Locale.US, "%08x", titleId.toInt())
        return File(root, "sdmc/Nintendo 3DS/$ZEROS/$ZEROS/title/$high/$low/data/00000001")
    }

    /** The game's save file, the archive's `main` (EXPORT SAVE copies it out; LOAD SAVE writes it). */
    fun mainFile(root: File, titleId: Long): File = File(saveFolder(root, titleId), "main")

    /** The size of each game's save file, `main` (the save archive's one file; X / Y's checked on Citra saves). */
    private val MAIN_SIZES = mapOf(
        N3dsCart.POKEMON_X_USA to 0x65600, N3dsCart.POKEMON_Y_USA to 0x65600,
        N3dsCart.POKEMON_X_LEGACY to 0x65600, N3dsCart.POKEMON_Y_LEGACY to 0x65600,
        N3dsCart.POKEMON_OR_USA to 0x76000, N3dsCart.POKEMON_AS_USA to 0x76000,
        N3dsCart.POKEMON_SUN_USA to 0x6BE00, N3dsCart.POKEMON_MOON_USA to 0x6BE00,
        N3dsCart.POKEMON_ULTRA_SUN to 0x6CC00, N3dsCart.POKEMON_ULTRA_MOON to 0x6CC00,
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
        val main = mainFile(root, titleId)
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

    /**
     * The copy of a 3DS game's save kept with the player's other saves, `<game>.sav` where [SavesLocation.saveFor] puts
     * a game's save (the saves folder, or the game's own SAVE FOLDER), or null while that's inside the app's own folder.
     * Azahar's save sits under Android/data, which file apps can't write on Android 13+ (Discord, 2026-12-02: a save
     * couldn't be edited without root), so this copy is the one the player can reach. [exportTo] keeps it current,
     * [importIfNewer] brings an edit of it in.
     */
    fun copyFor(context: Context, rom: File): File? {
        val dest = SavesLocation.saveFor(context, Prefs(context), rom)
        return dest.takeUnless { it.absolutePath.startsWith(AppStorage.root(context).absolutePath + File.separator) }
    }

    /**
     * Azahar's `main` copied to [dest] (after the game, at a pause or the close), stamped with `main`'s time. Left
     * alone when [dest] is newer than `main` and holds something else: an edit waiting for [importIfNewer] at the next
     * boot. Returns whether [dest] now holds the save.
     */
    @Synchronized
    fun exportTo(root: File, titleId: Long, dest: File): Boolean {
        val size = MAIN_SIZES[titleId] ?: return false
        val main = File(saveFolder(root, titleId), "main")
        if (!main.isFile || main.length() != size.toLong()) return false
        val tmp = File(dest.parentFile, dest.name + ".tmp")
        return try {
            val bytes = main.readBytes()
            if (dest.isFile) {
                val there = dest.readBytes()
                if (there.contentEquals(bytes)) return true
                if (dest.lastModified() > main.lastModified()) {
                    runCatching { Log.i(TAG, "kept the edited save copy at $dest for the next boot") }
                    return false
                }
            }
            dest.parentFile?.mkdirs()
            FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
            Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
            // Shared storage may refuse the stamp: the copy is then newer, and [importIfNewer] finds the same bytes.
            dest.setLastModified(main.lastModified())
            true
        } catch (e: Exception) {
            runCatching { Log.w(TAG, "copying the save to $dest failed", e) }
            tmp.delete()
            false
        }
    }

    /**
     * Before a boot: [src] (the copy [copyFor] names) brought in with [load] (Azahar's save backed up first, the format
     * file written) when it's this game's size, newer than `main` and different from it. Null: nothing to bring in.
     */
    @Synchronized
    fun importIfNewer(root: File, titleId: Long, src: File): GameSaves.Result? {
        val size = MAIN_SIZES[titleId] ?: return null
        if (!src.isFile || src.length() != size.toLong()) return null
        val main = File(saveFolder(root, titleId), "main")
        if (main.isFile && src.lastModified() <= main.lastModified()) return null
        val bytes = try { src.readBytes() } catch (e: Exception) { return null }
        if (main.isFile && runCatching { main.readBytes() }.getOrNull()?.contentEquals(bytes) == true) return null
        return load(root, titleId, bytes)
    }

    /**
     * The save the game would start from now, for the closed-game tools: the player's [copy] while an edit of it waits
     * ([importIfNewer] brings it in at the next boot, Azahar's save backed up first), else Azahar's `main`.
     */
    fun current(root: File, titleId: Long, copy: File?): File {
        val main = mainFile(root, titleId)
        val size = MAIN_SIZES[titleId]?.toLong() ?: return main
        if (copy == null || !copy.isFile || copy.length() != size) return main
        if (main.isFile && copy.lastModified() <= main.lastModified()) return main
        val same = runCatching { main.isFile && main.readBytes().contentEquals(copy.readBytes()) }.getOrDefault(true)
        return if (same) main else copy
    }

    /** [main] copied to the game's `backups/` as it is now: its copy, or null when it couldn't be made. */
    fun backupNow(main: File): File? {
        val titleId = titleOfSave(main.invariantSeparatorsPath) ?: return null
        val folder = main.parentFile ?: return null
        // sdmc/Nintendo 3DS/<id0>/<id1>/title/<high>/<low>/data/00000001 under the root.
        val root = generateSequence(folder) { it.parentFile }.elementAtOrNull(9) ?: return null
        if (saveFolder(root, titleId).absolutePath != folder.absolutePath) return null
        return runCatching {
            backup(root, titleId, folder.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }.orEmpty())
            backups(root, titleId).firstOrNull()
        }.getOrNull()
    }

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
        // An edit of the closed save that a crash cut short leaves its staging file here, and every file in here is the game's.
        folder.listFiles()?.filter { STAGED.matches(it.name) }?.forEach { it.delete() }
        val files = folder.listFiles()?.filter { it.isFile }.orEmpty()
        if (files.isEmpty()) return Ready.Ok // a new game: the game formats its own save
        try {
            if (!metadata(folder).isFile) {
                val format = FORMATS[titleId]
                    ?: return Ready.Refused("This game's save has no format file, and PokeDaisy doesn't know the game's own.")
                writeFormat(metadata(folder), format)
                Log.i(TAG, "wrote the save format for ${java.lang.Long.toHexString(titleId)}")
            }
            backup(root(context), titleId, files)
        } catch (e: Exception) { // a full or failing card: no boot without the format file and the backup
            Log.w(TAG, "the save couldn't be made ready", e)
            return Ready.Refused(NOT_READY)
        }
        return Ready.Ok
    }

    /** Why a boot was refused when the save's files couldn't be read or written ([prepare]). */
    const val NOT_READY = "The game didn't start: its save couldn't be backed up. Check there's free space and try again."

    private fun writeFormat(file: File, f: Format) {
        val b = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(f.totalSize).putInt(f.directories).putInt(f.files).put(if (f.duplicate) 1 else 0)
        file.writeBytes(b.array())
    }

    /** Every kept backup of the game's `main` ([backup]), newest first: the library's RESTORE BACKUP. */
    fun backups(context: Context, titleId: Long): List<File> = backups(root(context), titleId)

    fun backups(root: File, titleId: Long): List<File> =
        File(root, "backups/" + java.lang.Long.toHexString(titleId)).listFiles()?.filter { it.isDirectory }
            ?.sortedByDescending { it.name }?.map { File(it, "main") }?.filter { it.isFile }.orEmpty()

    /** The save's files, as they are before this boot, into `backups/<title id>/<time>/`; the newest [KEEP_BACKUPS]
     * that differ from each other are kept. */
    private fun backup(root: File, titleId: Long, files: List<File>) {
        val dir = File(root, "backups/" + java.lang.Long.toHexString(titleId))
        val previous = dir.listFiles()?.filter { it.isDirectory }?.maxByOrNull { it.name }
        if (previous != null && files.all { f -> File(previous, f.name).let { it.isFile && it.readBytes().contentEquals(f.readBytes()) } }) return
        // A second one within the second gets its own folder: the first is another save.
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val to = generateSequence(1) { it + 1 }.map { File(dir, if (it == 1) stamp else "$stamp-$it") }.first { !it.exists() }
        to.mkdirs()
        files.forEach { it.copyTo(File(to, it.name), overwrite = true) }
        dir.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }?.drop(KEEP_BACKUPS)?.forEach { it.deleteRecursively() }
    }
}
