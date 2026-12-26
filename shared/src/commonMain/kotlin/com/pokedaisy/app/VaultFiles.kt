package com.pokedaisy.app

import com.pokedaisy.app.companion.data.isDirectory
import com.pokedaisy.app.companion.data.isFile
import com.pokedaisy.app.companion.data.length
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.data.save.VaultBook
import com.pokedaisy.app.companion.i18n.tr
import kotlin.random.Random
import okio.FileSystem
import okio.Path
import okio.SYSTEM

/**
 * The vault's folder: its file ([NAME]) and, under `backups/`, the newest [KEEP] copies of it. Every write goes through
 * [ClosedSaveEdits] with the saves it changes, the vault first. A copy is made after each write as well as before: what went
 * in left its save, so a damaged file must not cost even the last change.
 *
 * Nothing here ever starts an empty vault over one that can't be read: the host asks the player ([startOver]).
 */
class VaultFiles(
    private val dir: Path,
    private val sync: (Path, ByteArray) -> Unit,
    private val fs: FileSystem = FileSystem.SYSTEM,
) {
    val file: Path = dir / NAME
    private val backupDir = dir / "backups"

    sealed interface Opened {
        /** [bytes]: the file as read, which a write expects to still find. [restored]: it was damaged or gone, and this is the newest copy. */
        class Ready(val book: VaultBook, val bytes: ByteArray, val restored: Boolean = false) : Opened
        /** Not there, though it was before: an SD card that's out, a folder moved or deleted. */
        data object Missing : Opened
        /** Written by a newer app. */
        data object Newer : Opened
        /** Neither it nor any copy can be read. It's left as it is. */
        data object Damaged : Opened
        /** The folder can't be read or written (no All files access after a reinstall). */
        data object NoAccess : Opened
    }

    /** Opens the vault, making an empty one the first time. [known]: there was one here before. Call after [ClosedSaveEdits.recover]. */
    fun open(known: Boolean): Opened {
        if (!file.isFile) {
            if (fs.exists(file)) return Opened.Damaged
            if (known && !dir.isDirectory) return Opened.Missing
            val copies = backups()
            if (copies.isEmpty()) return if (known) Opened.Missing else start()
            return fromCopy(copies)
        }
        if (file.length > VaultBook.MAX_BYTES) return fromCopy(backups())
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return Opened.NoAccess
        // The first start stopped before anything was in it.
        if (bytes.isEmpty() && !known && backups().isEmpty()) return write(VaultBook())
        return when (val parsed = VaultBook.parse(bytes)) {
            is VaultBook.Parsed.Ok -> { backup(); Opened.Ready(parsed.book, bytes) }
            VaultBook.Parsed.Newer -> Opened.Newer
            VaultBook.Parsed.Damaged -> fromCopy(backups())
        }
    }

    /** The newest copy that reads, in place of a file that doesn't (kept beside it). */
    private fun fromCopy(copies: List<Path>): Opened {
        for (copy in copies) {
            val bytes = runCatching { copy.readBytes() }.getOrNull() ?: continue
            when (val parsed = VaultBook.parse(bytes)) {
                is VaultBook.Parsed.Ok ->
                    return if (runCatching { setAside(); publish(file, bytes) }.isSuccess) Opened.Ready(parsed.book, bytes, restored = true) else Opened.NoAccess
                VaultBook.Parsed.Newer -> return Opened.Newer
                VaultBook.Parsed.Damaged -> {}
            }
        }
        return Opened.Damaged
    }

    /** An empty vault, the player having said so: a file that's there is kept beside it. */
    fun startOver(): Opened = if (runCatching { setAside() }.isSuccess) start() else Opened.NoAccess

    /** The file claimed as a new one first: one Android hides from this install (another's file) must never be moved over. */
    private fun start(): Opened = if (runCatching {
            fs.createDirectories(dir)
            fs.write(file, mustCreate = true) {}
        }.isSuccess) write(VaultBook()) else Opened.NoAccess

    private fun write(book: VaultBook): Opened {
        val bytes = book.encode()
        return if (runCatching { publish(file, bytes) }.isSuccess) Opened.Ready(book, bytes) else Opened.NoAccess
    }

    private fun setAside() {
        if (fs.exists(file)) fs.atomicMove(file, dir / "$NAME.damaged-${nonce()}")
    }

    /**
     * Writes [book] over the vault as [from] read it, with the [saves] it took from or gave to: all or nothing. The vault
     * goes first; whatever came in or went out is in its file by then ([VaultBook.out]).
     */
    fun commit(edits: ClosedSaveEdits, from: Opened.Ready, book: VaultBook, saves: List<SaveTradeJournal.Side>): SaveEditFiles.Result {
        val updated = book.encode()
        if (updated.size > VaultBook.MAX_BYTES) return SaveEditFiles.Result.Failed(tr("The Vault is full"))
        val result = edits.commit(listOf(SaveTradeJournal.Side(SaveEditFiles.Edit(file, from.bytes, updated), SaveTradeJournal.VAULT)) + saves)
        if (result is SaveEditFiles.Result.Written) backup()
        return result
    }

    /**
     * Moves the vault to [other]'s folder, which has none yet: the file and its newest copy written there and read back, then
     * the ones here put out of the way (kept, under names [open] never looks at), so no folder is left with an old vault that
     * could be opened again later and bring back what has left it since. False, with nothing changed here, when it can't.
     */
    fun moveTo(other: VaultFiles): Boolean {
        val bytes = runCatching { file.readBytes() }.getOrNull()?.takeIf { VaultBook.parse(it) is VaultBook.Parsed.Ok } ?: return false
        if (other.exists) return false
        val there = runCatching {
            fs.createDirectories(other.dir)
            fs.write(other.file, mustCreate = true) {}
            other.publish(other.file, bytes)
            checkNotNull(other.backup())
        }.isSuccess
        if (!there) { runCatching { fs.delete(other.file, mustExist = false) }; return false }
        val mark = nonce()
        runCatching { fs.atomicMove(file, dir / "$NAME.moved-$mark") }
        if (fs.exists(backupDir)) runCatching { fs.atomicMove(backupDir, dir / "backups.moved-$mark") }
        return true
    }

    /** Whether a vault was ever here. */
    val exists: Boolean get() = file.isFile || backups().isNotEmpty()

    /** The copies, newest first. Numbered: a handheld's clock can be years off, and the newest must be the newest. */
    fun backups(): List<Path> = runCatching { fs.listOrNull(backupDir) }.getOrNull().orEmpty()
        .mapNotNull { p -> NAMED.matchEntire(p.name)?.let { it.groupValues[1].toLong() to p } }
        .sortedByDescending { it.first }.map { it.second }

    /** A copy of the file as it is: the newest one when that already is it. Null when none could be made. */
    fun backup(): Path? = runCatching {
        val bytes = file.readBytes()
        val have = backups()
        have.firstOrNull()?.let { if (it.length == bytes.size.toLong() && it.readBytes().contentEquals(bytes)) return it }
        fs.createDirectories(backupDir)
        val next = (have.firstOrNull()?.let { NAMED.matchEntire(it.name)!!.groupValues[1].toLong() } ?: 0L) + 1
        val copy = backupDir / "vault-${next.toString().padStart(6, '0')}.$EXTENSION"
        publish(copy, bytes)
        for (old in have.drop(KEEP - 1)) runCatching { fs.delete(old) }
        copy
    }.getOrNull()

    /** [bytes] at [target] in one step, read back. */
    private fun publish(target: Path, bytes: ByteArray) {
        val tmp = target.parent!! / "${target.name}.${nonce()}.tmp"
        try {
            sync(tmp, bytes)
            fs.atomicMove(tmp, target)
            check(target.readBytes().contentEquals(bytes))
        } finally {
            runCatching { fs.delete(tmp) }
        }
    }

    private fun nonce() = Random.nextLong().toULong().toString(16)

    companion object {
        const val EXTENSION = "vault"
        const val NAME = "pokedaisy.$EXTENSION"
        const val KEEP = 20
        private val NAMED = Regex("vault-(\\d{6,12})\\.$EXTENSION")
    }
}
