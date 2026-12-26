package com.pokedaisy.app

import com.pokedaisy.app.companion.data.isDirectory
import com.pokedaisy.app.companion.data.isFile
import com.pokedaisy.app.companion.data.length
import com.pokedaisy.app.companion.data.listFiles
import com.pokedaisy.app.companion.data.readBytes
import okio.FileSystem
import okio.IOException
import okio.Path

/**
 * Save backups the player named (the library's RESTORE BACKUP): copies kept until the player deletes them.
 *
 * They sit in a [FOLDER] of their own inside the backups folder, `<game>.backup-<yyyyMMdd-HHmmss> - <name>.<ext>`, the
 * name in the file's own so it outlives the app and a file manager shows it. The folder is what keeps them: every
 * rotation (SaveBackups, StateFiles, the desktop hosts' save_backup_as, and older versions of all of them) counts and
 * deletes only the files directly in the backups folder. A 3DS game's save is a folder of files, so its kept copy is a
 * folder too, `<yyyyMMdd-HHmmss> - <name>` (the same functions with an empty stem).
 *
 * Nothing here writes a save, and a kept copy is never written over: a name already taken gets a number.
 */
object NamedBackups {
    const val FOLDER = "named"

    /** The most characters a name takes. */
    const val MAX_NAME = 32

    /** The longest file name most file systems take, in bytes, with room for [UNFINISHED]. */
    private const val MAX_FILE_NAME = 250
    /** Before a copy's name while it's being written: in front, so it reads as no game's backup (a name can end in anything). */
    private const val UNFINISHED = ".tmp-"
    private const val BETWEEN = " - "
    private const val FORBIDDEN = "/\\:*?\"<>|"
    private val STAMPED = Regex("""^(\d{8}-\d{6})(?:-\d+)?(?: - (.*))?$""")

    /** One kept backup: [path] a file (a 3DS game's: a folder), when its save was copied, and its name. */
    class Kept(val path: Path, val stamp: String, val name: String)

    /** [typed] with what a file name can't hold left out, at most [MAX_NAME] long: what the field shows while typing. */
    fun typed(typed: String): String {
        val fits = typed.filter { it !in FORBIDDEN && !it.isISOControl() }.trimStart(' ', '.')
        val cut = fits.take(MAX_NAME)
        return if (cut.isNotEmpty() && cut.last().isHighSurrogate()) cut.dropLast(1) else cut
    }

    /** The name [text] is kept under; blank = not a name. */
    fun cleaned(text: String): String = typed(text).trimEnd(' ', '.')

    private fun prefix(stem: String) = if (stem.isEmpty()) "" else "$stem.backup-"

    /** The kept backups of the saves named [stems] in each of [backupFolders]' own [FOLDER], newest save first. */
    fun list(backupFolders: List<Path>, stems: List<String>): List<Kept> =
        backupFolders.distinct().flatMap { (it / FOLDER).listFiles() }.filter { it.isFile }
            .mapNotNull { f -> stems.firstNotNullOfOrNull { read(f, f.name.substringBeforeLast('.'), it) } }.newestFirst()

    /** The kept backups in [folder] that are folders themselves (3DS games). */
    fun listFolders(folder: Path): List<Kept> =
        folder.listFiles().filter { it.isDirectory }.mapNotNull { read(it, it.name, "") }.newestFirst()

    private fun List<Kept>.newestFirst() = sortedWith(compareByDescending<Kept> { it.stamp }.thenBy { it.name })

    private fun read(path: Path, label: String, stem: String): Kept? {
        val prefix = prefix(stem)
        if (!label.startsWith(prefix)) return null
        val (stamp, name) = STAMPED.matchEntire(label.substring(prefix.length))?.destructured ?: return null
        return Kept(path, stamp, name)
    }

    /** A free path in [folder] for a backup of [stem] taken at [stamp] and called [name]. */
    private fun free(folder: Path, stem: String, stamp: String, name: String, ext: String): Path {
        val head = prefix(stem) + stamp
        val tail = if (ext.isEmpty()) "" else ".$ext"
        // A long ROM name leaves less room: the name gives way, never the part that says which game's it is.
        var fits = cleaned(name)
        while (fits.isNotEmpty() && (head + BETWEEN + fits + tail).encodeToByteArray().size > MAX_FILE_NAME - UNFINISHED.length) {
            fits = cleaned(if (fits.last().isLowSurrogate()) fits.dropLast(2) else fits.dropLast(1))
        }
        if (fits.isEmpty()) throw IOException("no room for a name after $head")
        var n = 1
        while (true) {
            val path = folder / (head + (if (n > 1) "-$n" else "") + BETWEEN + fits + tail)
            if (!FileSystem.SYSTEM.exists(path)) return path
            n++
        }
    }

    /** Keeps [bytes], a copy of the save [stem].[ext] made at [stamp], as [name] in [backups]' [FOLDER]. The copy is read
     *  back before it takes its name, and a failure (thrown) leaves nothing behind. */
    fun keep(backups: Path, stem: String, ext: String, stamp: String, name: String, bytes: ByteArray): Path {
        require(bytes.isNotEmpty() && stem.isNotEmpty())
        val folder = backups / FOLDER
        FileSystem.SYSTEM.createDirectories(folder)
        val target = free(folder, stem, stamp, name, ext)
        return whole(target, folder / (UNFINISHED + target.name)) { tmp ->
            FileSystem.SYSTEM.write(tmp) { write(bytes) }
            if (!tmp.readBytes().contentEquals(bytes)) throw IOException("the copy doesn't read back")
        }
    }

    /** [files] (a 3DS game's save, as [stamp] had it) kept as one folder called [name] in [folder]. */
    fun keepFolder(folder: Path, stamp: String, name: String, files: List<Path>): Path {
        require(files.isNotEmpty())
        FileSystem.SYSTEM.createDirectories(folder)
        val target = free(folder, "", stamp, name, "")
        return whole(target, folder / (UNFINISHED + target.name)) { tmp ->
            FileSystem.SYSTEM.createDirectory(tmp)
            files.forEach { f ->
                val bytes = f.readBytes()
                FileSystem.SYSTEM.write(tmp / f.name) { write(bytes) }
                if (!(tmp / f.name).readBytes().contentEquals(bytes)) throw IOException("the copy doesn't read back")
            }
        }
    }

    private fun whole(target: Path, tmp: Path, write: (Path) -> Unit): Path = try {
        FileSystem.SYSTEM.deleteRecursively(tmp)   // a copy an earlier try was stopped in
        write(tmp)
        FileSystem.SYSTEM.atomicMove(tmp, target)
        target
    } catch (e: Exception) {
        runCatching { FileSystem.SYSTEM.deleteRecursively(tmp) }
        throw e
    }

    /** [kept], of the save [stem] ("" for a 3DS game's folder), under a new [name]. */
    fun rename(kept: Kept, stem: String, name: String): Path {
        ours(kept.path)
        if (cleaned(name) == kept.name) return kept.path
        val ext = if (stem.isEmpty()) "" else kept.path.name.substringAfterLast('.', "")
        val target = free(kept.path.parent!!, stem, kept.stamp, name, ext)
        FileSystem.SYSTEM.atomicMove(kept.path, target)
        return target
    }

    /** Deletes [kept] for good (the player's own ask, confirmed). Throws when it's still there. */
    fun delete(kept: Kept) {
        ours(kept.path)
        FileSystem.SYSTEM.deleteRecursively(kept.path)
        if (FileSystem.SYSTEM.exists(kept.path)) throw IOException("${kept.path.name} is still there")
    }

    /** Only what's inside a [FOLDER] is ever renamed or deleted here: never a save or an automatic backup. */
    private fun ours(path: Path) = require(path.segments.dropLast(1).any { it == FOLDER }) { "$path isn't a kept backup" }

    /** [automatic] without the copies [kept] already holds: naming one shows it once, under its name. [sameTime]: whether the
     *  two could be the same copy (their dates), so only those are read. */
    fun <T> notKept(automatic: List<T>, kept: List<Kept>, file: (T) -> Path, keptFile: (Kept) -> Path = { it.path }, sameTime: (T, Kept) -> Boolean): List<T> =
        automatic.filterNot { a ->
            kept.any { k ->
                sameTime(a, k) && file(a).length == keptFile(k).length &&
                    runCatching { file(a).readBytes().contentEquals(keptFile(k).readBytes()) }.getOrDefault(false)
            }
        }
}
