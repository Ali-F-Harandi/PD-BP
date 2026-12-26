package com.pokedaisy.app

import android.content.Context
import com.pokedaisy.app.companion.data.lastModified
import com.pokedaisy.app.companion.ui.LibraryBackup
import com.pokedaisy.app.n3ds.N3dsSaves
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import okio.Path
import okio.Path.Companion.toOkioPath

/**
 * A game's save backups as the library's RESTORE BACKUP shows and changes them: the ones the player named
 * ([NamedBackups]), then the dated ones each start and each LOAD SAVE takes. Reads and writes files: off the UI thread.
 *
 * A GBA / Game Boy / DS game's are files in the backups folders; a 3DS game's are folders in Azahar's `backups/`, one a
 * copy, whose `main` is what goes back ([LibraryBackup.source] is that file).
 */
class GameBackups private constructor(private val where: Where) {

    /** Where one game's backups are, and what its save is. */
    internal sealed class Where {
        /** [stems]: the names its backups go by, the save's own first. */
        class Battery(val save: File, val stems: List<String>, val automatic: () -> List<File>, val folders: List<File>, val into: File) : Where()
        class Folders(val save: File, val automatic: () -> List<File>, val kept: File) : Where()
    }

    /** What the window lists. [hasSave]: there's a save to name a copy of now. */
    class Listing(val backups: List<LibraryBackup<File>>, val hasSave: Boolean)

    fun list(): Listing = when (where) {
        is Where.Battery -> {
            val kept = kept()
            val dated = NamedBackups.notKept(where.automatic(), kept, { it.toOkioPath() }) { f, k -> stampOf(f).take(STAMP) == k.stamp }
            Listing(kept.map { LibraryBackup(it.path.toFile(), date(it.stamp, it.path.toFile()), it.name) } +
                dated.map { LibraryBackup(it, date(stampOf(it), it)) }, where.save.isFile && where.save.length() > 0L)
        }
        is Where.Folders -> {
            val kept = kept()
            val dated = NamedBackups.notKept(where.automatic(), kept, { it.toOkioPath() }, { it.path / MAIN }) { f, k -> stampOf(f) == k.stamp }
            Listing(kept.map { k -> (k.path / MAIN).toFile().let { LibraryBackup(it, date(k.stamp, it), k.name) } } +
                dated.map { LibraryBackup(it, date(stampOf(it), it)) }, File(where.save, MAIN).isFile)
        }
    }

    private fun kept(): List<NamedBackups.Kept> = when (where) {
        is Where.Battery -> NamedBackups.list(where.folders.map { it.toOkioPath() }, where.stems)
        is Where.Folders -> NamedBackups.listFolders(where.kept.toOkioPath()).filter { (it.path / MAIN).toFile().isFile }
    }

    /** Keeps [backup] (a dated one), or the save as it is now when null, as [name]. The dated copy stays where it is, to be
     *  rotated out like any other. */
    fun keep(backup: File?, name: String, now: Long = System.currentTimeMillis()) {
        when (where) {
            is Where.Battery -> {
                val from = backup ?: where.save
                val stamp = backup?.let(::stampOf)?.take(STAMP)?.takeIf { it.length == STAMP }
                    ?: stamp(if (backup == null) now else backup.toOkioPath().lastModified)
                if (from.length() > GameSaves.MAX_BYTES) throw IOException("${from.name} is too big for a save")
                // In the backups folder the save's new ones go to; under the name the save has, whatever a zip's entry was called.
                NamedBackups.keep(where.into.toOkioPath(), where.stems.first(), where.save.extension.ifEmpty { "sav" }, stamp, name, from.readBytes())
            }
            is Where.Folders -> {
                val from = backup?.parentFile ?: where.save
                val files = from.listFiles()?.filter { it.isFile }.orEmpty()
                if (files.none { it.name == MAIN }) throw IOException("no $MAIN in $from")
                NamedBackups.keepFolder(where.kept.toOkioPath(), backup?.let(::stampOf) ?: stamp(now), name, files.map { it.toOkioPath() })
            }
        }
    }

    fun rename(backup: File, name: String) {
        val kept = keptOf(backup)
        NamedBackups.rename(kept, if (where is Where.Battery) where.stems.first { kept.path.name.startsWith("$it.backup-") } else "", name)
    }

    /** Deletes a named [backup] for good. A dated one is never deleted from here. */
    fun delete(backup: File) = NamedBackups.delete(keptOf(backup))

    private fun keptOf(backup: File): NamedBackups.Kept {
        val path: Path = (if (where is Where.Folders) backup.parentFile else backup).toOkioPath()
        return kept().firstOrNull { it.path == path } ?: throw IOException("$path isn't a named backup")
    }

    private fun date(stamp: String, file: File): String {
        val date = runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).parse(stamp)!!)
        }.getOrDefault(file.name)
        return date + (GameSaves.kind(file.length())?.let { "  $it" } ?: "")
    }

    companion object {
        private const val MAIN = "main"
        private const val STAMP = 15   // yyyyMMdd-HHmmss

        fun of(context: Context, prefs: Prefs, rom: File): GameBackups {
            n3dsTitleId(rom)?.let { return ofN3ds(N3dsSaves.root(context), it) }
            val save = SavesLocation.saveFor(context, prefs, rom).absoluteFile
            return ofSave(save, RomArchive.saveNames(rom), SaveBackups.settings)
        }

        internal fun ofSave(save: File, names: List<String>, settings: SaveBackups.Settings): GameBackups {
            val beside = File(save.parentFile, SaveBackups.DIR_NAME)
            return GameBackups(Where.Battery(
                save, (listOf(save.nameWithoutExtension) + names).distinct(),
                automatic = {
                    GameSaves.restoreBackups(
                        save.parentFile!!.toOkioPath(), names, SaveBackups.list(save, settings).map { it.absoluteFile.toOkioPath() },
                        GameSaves.RestoreBackupOrder.DATED_NAME,
                    ).map { it.toFile() }
                },
                folders = listOfNotNull(beside, settings.folder?.absoluteFile).distinct(),
                into = SaveBackups.dir(save, settings).absoluteFile,
            ))
        }

        internal fun ofN3ds(root: File, titleId: Long) = GameBackups(Where.Folders(
            N3dsSaves.saveFolder(root, titleId), { N3dsSaves.backups(root, titleId) },
            // Beside the games' own folders, never in one: each start keeps the newest ten folders in there.
            File(root, "backups/${NamedBackups.FOLDER}/" + java.lang.Long.toHexString(titleId)),
        ))

        /** `20261007-233512` of `<game>.backup-20261007-233512.srm`; a 3DS game's backup is `<time>/main`, the folder's name. */
        private fun stampOf(f: File) =
            if (f.name == MAIN) f.parentFile?.name.orEmpty() else f.name.substringAfterLast(".backup-").substringBefore('.')

        private fun stamp(millis: Long) = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(millis))
    }
}
