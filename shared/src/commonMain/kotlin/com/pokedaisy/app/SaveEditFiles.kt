package com.pokedaisy.app

import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.random.Random
import okio.FileSystem
import okio.Path
import okio.SYSTEM

/** Read/backup/stage/verify for closed games. Hosts supply their backup policy and durable file operations. */
class SaveEditFiles(
    private val backup: (Path) -> Path?,
    private val writeSynced: (Path, ByteArray) -> Unit,
    private val publish: (Path, Path) -> Unit,
    private val fs: FileSystem = FileSystem.SYSTEM,
) {
    sealed interface Result {
        class Written(val save: Path, val backup: Path) : Result
        class Failed(val reason: String) : Result
    }

    class Edit(val path: Path, val expected: ByteArray, val updated: ByteArray)

    fun write(edit: Edit, states: (() -> StateFiles)? = null): Result = synchronized(lock) {
        var state: StateFiles? = null
        var previousMarker: ByteArray? = null
        val result = writeLocked(edit) {
            if (states != null) {
                val files = states()
                val marker = files.freshBootFile
                previousMarker = if (fs.exists(marker)) marker.readBytes() else null
                replaceMarker(marker, FRESH)
                state = files
            }
        }
        state?.let { files ->
            if (result is Result.Written) {
                discardResume(files)
            } else if (matches(edit.path, edit.expected)) {
                runCatching {
                    val old = previousMarker
                    if (old == null) fs.delete(files.freshBootFile)
                    else replaceMarker(files.freshBootFile, old)
                }
            }
        }
        result
    }

    /** Finalization can be repeated until the trade journal is removed. */
    internal fun finishFresh(states: StateFiles) {
        replaceMarker(states.freshBootFile, FRESH)
        discardResume(states)
    }

    private fun discardResume(states: StateFiles) {
        runCatching { states.removeState(states.resumeFile) }
    }

    private fun replaceMarker(path: Path, bytes: ByteArray) {
        val tmp = stagedPath(path.parent!!, path.name)
        try {
            writeSynced(tmp, bytes)
            check(matches(tmp, bytes))
            fs.atomicMove(tmp, path)
        } finally {
            removeStaged(tmp)
        }
    }

    /** [b] first, then [a], whose result it is. */
    fun writeBoth(a: Edit, b: Edit): Result = writeAll(listOf(b, a))

    /** Every edit in order; when one fails, those before it are put back, the last written first. The result is the last one's. */
    fun writeAll(edits: List<Edit>): Result = synchronized(lock) {
        require(edits.isNotEmpty())
        if (edits.distinctBy { it.path }.size != edits.size) return@synchronized Result.Failed(tr("Both games use the same save file"))
        val written = mutableListOf<Pair<Edit, Result.Written>>()
        for (edit in edits) when (val result = writeLocked(edit)) {
            is Result.Written -> written += edit to result
            is Result.Failed -> return@synchronized putBack(written) ?: result
        }
        written.last().second
    }

    /** Restores each file only while it still contains our edit. Null when all are back; else the first whose original backup is all that's left. */
    private fun putBack(written: List<Pair<Edit, Result.Written>>): Result? {
        var failed: Result? = null
        for ((edit, result) in written.asReversed()) {
            val tmp = stagedPath(edit.path.parent!!, edit.path.name)
            val restored = try {
                matches(result.backup, edit.expected) && restore(tmp, edit.path, edit.expected, still = edit.updated)
            } finally {
                removeStaged(tmp)
            }
            if (!restored && failed == null) failed = restorationFailed(result.backup)
        }
        return failed
    }

    private fun writeLocked(edit: Edit, beforePublish: () -> Unit = {}): Result {
        val save = edit.path
        val dir = save.parent ?: return Result.Failed(tr("Can't write the save to {0}", save.toString()))
        val current = runCatching { save.readBytes() }.getOrNull()
            ?: return Result.Failed(tr("Can't read the save {0}", save.toString()))
        if (!current.contentEquals(edit.expected)) return changed()

        val backupFile = runCatching { backup(save) }.getOrNull()
        if (backupFile == null || !matches(backupFile, current)) {
            return Result.Failed(tr("Can't back up the save in {0} - nothing was changed", dir.toString()))
        }
        val tmp = stagedPath(dir, save.name)
        try {
            val staged = runCatching { writeSynced(tmp, edit.updated) }.isSuccess
            if (!staged || !matches(tmp, edit.updated)) return Result.Failed(tr("Can't write the save to {0}", dir.toString()))
            if (!matches(save, current)) return changed()
            if (runCatching(beforePublish).isFailure) {
                return Result.Failed(tr("Can't write the save to {0}", dir.toString()))
            }
            if (!matches(save, current)) return changed()
            if (runCatching { publish(tmp, save) }.isFailure) {
                return Result.Failed(tr("Can't write the save to {0}", dir.toString()))
            }
            if (!matches(save, edit.updated)) {
                return if (restore(tmp, save, current)) {
                    Result.Failed(tr("The save didn't read back as written - the backup was put back"))
                } else restorationFailed(backupFile)
            }
            return Result.Written(save, backupFile)
        } finally {
            removeStaged(tmp)
        }
    }

    private fun restore(tmp: Path, save: Path, original: ByteArray, still: ByteArray? = null): Boolean = runCatching {
        writeSynced(tmp, original)
        if (!matches(tmp, original) || (still != null && !matches(save, still))) return@runCatching false
        publish(tmp, save)
        matches(save, original)
    }.getOrDefault(false)

    private fun stagedPath(dir: Path, name: String) =
        dir / "$name.edit-${Random.nextLong().toULong().toString(16)}.tmp"

    private fun removeStaged(tmp: Path) { runCatching { fs.delete(tmp) } }

    private fun restorationFailed(backup: Path) =
        Result.Failed(tr("Couldn't restore the previous save. Its backup is {0}", backup.toString()))

    private fun changed() = Result.Failed(tr("The save changed since it was opened - open it again"))

    private fun matches(path: Path, expected: ByteArray): Boolean =
        runCatching { path.readBytes().contentEquals(expected) }.getOrDefault(false)

    private companion object {
        val lock = SynchronizedObject()
        val FRESH = "fresh".encodeToByteArray()
    }
}
