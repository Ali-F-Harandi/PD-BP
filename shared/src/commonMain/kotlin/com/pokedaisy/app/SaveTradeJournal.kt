package com.pokedaisy.app

import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.save.VaultBook
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.random.Random
import okio.Buffer
import okio.BufferedSource
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import okio.buffer
import okio.use

/**
 * Persists every side of a closed-game trade, or of a change to the vault and the saves it touches ([VAULT]), before
 * publishing any of the files. The host serializes trade, recovery and opening a game. Recovery keeps a fully written
 * change, or restores the sides this one actually wrote when it stopped partway, the last written first.
 *
 * A save can be played elsewhere between the stop and the recovery. It's never touched then, and what it was given or gave
 * can't be undone. So with the vault among the sides the rest is finished instead of undone: the vault's new file has
 * everyone who came in and everyone who left. Two copies may be left, never none.
 *
 * [settle] pushes a file just moved into place out to the disk with its name: a power cut must not keep a later step and
 * lose an earlier one.
 */
class SaveTradeJournal(
    private val file: Path,
    private val sync: (Path, ByteArray) -> Unit,
    private val fs: FileSystem = FileSystem.SYSTEM,
    private val settle: (Path) -> Unit = {},
) {
    /** The journal once every side is written ([written]): only the states are left to do. */
    private val done = file.parent!! / "${file.name}.done"

    /** One file of the change: [stateKey] names its game's states, or is [VAULT] for the vault's own file, which has none. */
    class Side(val edit: SaveEditFiles.Edit, val stateKey: String) {
        val isVault: Boolean get() = stateKey == VAULT
    }

    fun write(a: Side, b: Side) = write(listOf(a, b))

    fun write(sides: List<Side>) {
        require(sides.size in 1..MAX_SIDES && sides.distinctBy { it.edit.path }.size == sides.size)
        check(!fs.exists(file) && !fs.exists(done))
        // Two saves keep the format older apps finish too.
        val data = if (sides.size == 2 && sides.none { it.isVault }) Buffer().writeUtf8(MAGIC)
            else Buffer().writeUtf8(MAGIC_MANY).writeInt(sides.size)
        for (side in sides) {
            val limit = limitOf(side.stateKey)
            data.writeField(side.edit.path.toString().encodeToByteArray(), MAX_PATH_BYTES)
            data.writeField(side.stateKey.encodeToByteArray(), MAX_PATH_BYTES)
            data.writeField(side.edit.expected, limit)
            data.writeField(side.edit.updated, limit)
        }
        fs.createDirectories(file.parent!!)
        replace(file, data.readByteArray())
    }

    /** Every side is written: from here on the change stands, whatever happens to its files. */
    fun written() {
        fs.atomicMove(file, done)
        settle(done)
    }

    private fun read(from: Path): List<Side>? = runCatching {
        fs.source(from).buffer().use { source ->
            val count = when (source.readUtf8(MAGIC.length.toLong())) {
                MAGIC -> 2
                MAGIC_MANY -> source.readInt().also { check(it in 1..MAX_SIDES) }
                else -> error("Not a journal")
            }
            List(count) { source.readSide() }.also { check(source.exhausted()) }
        }
    }.getOrNull()?.takeIf { sides -> sides.distinctBy { it.edit.path }.size == sides.size }

    /** Whether a change still to be put right has [save] in it (or one of its name: its folder may be out of sight), or can't
     * say. Any other game's save has nothing to do with it. */
    fun concerns(save: Path): Boolean {
        val pending = listOf(file, done).filter { fs.exists(it) }
        return pending.any { from -> read(from)?.any { it.edit.path == save || it.edit.path.name == save.name } != false }
    }

    /**
     * False (the journal kept, to retry) while a save's folder is missing - a detached SD card - or a recovery write
     * fails. A journal that can never be finished (unreadable, a path [accept] turns down, a save gone from a folder
     * that is there) is set aside beside itself, untouched, so it can't keep every game from opening. [finish]: writes a
     * side the change hadn't got to, its save backed up first.
     */
    fun recover(accept: (Side) -> Boolean, finish: (SaveEditFiles.Edit) -> Boolean = { false }, finishCommitted: (Side) -> Unit): Boolean = runCatching {
        if (fs.exists(done)) {
            // One played or moved since needs nothing: its states are checked against it like any other's.
            read(done)?.takeIf { it.all(accept) }?.forEach { if (fs.metadataOrNull(it.edit.path) == null || matches(it.edit.path, it.edit.updated)) finishCommitted(it) }
            fs.delete(done)
        }
        if (!fs.exists(file)) return@runCatching true
        val sides = read(file)
        if (sides == null || !sides.all(accept)) return@runCatching setAside()
        // A detached SD card can make a published side temporarily disappear. Retry when all the
        // files are visible before deciding whether to retain or roll back the trade.
        for (side in sides) {
            if (fs.metadataOrNull(side.edit.path)?.isRegularFile == true) continue
            val folder = side.edit.path.parent
            // The folder is there but the save isn't: the player moved or deleted it, and nothing can be put back.
            return@runCatching if (folder != null && fs.metadataOrNull(folder)?.isDirectory == true) setAside() else false
        }
        if (sides.all { matches(it.edit.path, it.edit.updated) }) {
            sides.forEach(finishCommitted)
            fs.delete(file)
            return@runCatching true
        }
        val begun = sides.any { !it.edit.expected.contentEquals(it.edit.updated) && matches(it.edit.path, it.edit.updated) }
        val changedSince = sides.any { !matches(it.edit.path, it.edit.expected) && !matches(it.edit.path, it.edit.updated) }
        if (begun && changedSince && vaultWritten(sides)) {
            for (side in sides) {
                if (side.isVault || matches(side.edit.path, side.edit.updated) || !matches(side.edit.path, side.edit.expected)) continue
                if (!finish(side.edit)) return@runCatching false
            }
            sides.filter { matches(it.edit.path, it.edit.updated) }.forEach(finishCommitted)
            fs.delete(file)
            return@runCatching true
        }
        for (side in sides.asReversed()) {
            val edit = side.edit
            if (!edit.expected.contentEquals(edit.updated) && matches(edit.path, edit.updated)) {
                replace(edit.path, edit.expected, from = edit.updated)
            }
        }
        // Undone around a file someone else changed: what it was given or gave is only in the journal, so that's kept.
        if (begun && changedSince) return@runCatching setAside()
        fs.delete(file)
        true
    }.getOrDefault(false)

    /** The vault among [sides] holds the change: as written, or written now over one left damaged (kept beside it). False
     * with none among them, or one that reads and is neither: another device's. */
    private fun vaultWritten(sides: List<Side>): Boolean {
        val edit = sides.firstOrNull { it.isVault }?.edit ?: return false
        when {
            matches(edit.path, edit.updated) -> return true
            matches(edit.path, edit.expected) -> replace(edit.path, edit.updated, from = edit.expected)
            VaultBook.parse(fs.read(edit.path) { readByteArray() }) !is VaultBook.Parsed.Damaged -> return false
            else -> {
                val nonce = Random.nextLong().toULong().toString(16)
                fs.copy(edit.path, edit.path.parent!! / "${edit.path.name}.damaged-$nonce")
                replace(edit.path, edit.updated)
            }
        }
        return true
    }

    private fun setAside(): Boolean {
        val nonce = Random.nextLong().toULong().toString(16)
        fs.atomicMove(file, file.parent!! / "${file.name}.stuck-$nonce")
        return true
    }

    internal fun unchanged(side: Side): Boolean = runCatching {
        matches(side.edit.path, side.edit.expected)
    }.getOrDefault(false)

    private fun replace(target: Path, bytes: ByteArray, from: ByteArray? = null) {
        val nonce = Random.nextLong().toULong().toString(16)
        val staging = target.parent!! / "${target.name}.trade-$nonce.tmp"
        try {
            sync(staging, bytes)
            check(matches(staging, bytes))
            check(from == null || matches(target, from))
            fs.atomicMove(staging, target)
            settle(target)
            check(matches(target, bytes))
        } finally {
            runCatching { fs.delete(staging) }
        }
    }

    private fun matches(path: Path, bytes: ByteArray): Boolean {
        val metadata = fs.metadataOrNull(path) ?: return false
        return metadata.isRegularFile && metadata.size == bytes.size.toLong() &&
            fs.read(path) { readByteArray(bytes.size.toLong()).contentEquals(bytes) && exhausted() }
    }

    private fun Buffer.writeField(value: ByteArray, limit: Int) {
        require(value.size in 1..limit)
        writeInt(value.size)
        write(value)
    }

    private fun BufferedSource.readField(limit: Int): ByteArray {
        val length = readInt()
        check(length in 1..limit)
        return readByteArray(length.toLong())
    }

    private fun BufferedSource.readSide(): Side {
        val filePath = readField(MAX_PATH_BYTES).decodeToString().toPath(normalize = true)
        val stateKey = readField(MAX_PATH_BYTES).decodeToString()
        val expected = readField(limitOf(stateKey))
        val updated = readField(limitOf(stateKey))
        return Side(SaveEditFiles.Edit(filePath, expected, updated), stateKey)
    }

    private fun limitOf(stateKey: String) = if (stateKey == VAULT) VaultBook.MAX_BYTES else GameSaves.MAX_BYTES

    companion object {
        /** The [Side.stateKey] of the vault's file. */
        const val VAULT = "vault"
        private const val MAGIC = "PKTRADE1"
        private const val MAGIC_MANY = "PKTRADE2"
        private const val MAX_PATH_BYTES = 4096
        /** The vault and the saves changed beside it. */
        private const val MAX_SIDES = 1 + com.pokedaisy.app.companion.data.save.VaultDesk.MAX_GAMES
    }
}


/** Serializes closed-game edits and recovery for a host. The caller still owns the core's lifecycle. */
class ClosedSaveEdits(
    private val files: SaveEditFiles,
    private val journal: SaveTradeJournal,
    private val accept: (SaveTradeJournal.Side) -> Boolean,
    private val states: (String) -> StateFiles,
) {
    fun recover(): Boolean = synchronized(lock) { recoverLocked() }

    /** [recover], or that it has nothing to do with [save]: a card that's out must not keep every other game shut. */
    fun recoverFor(save: Path): Boolean = synchronized(lock) { recoverLocked() || !journal.concerns(save) }

    fun write(edit: SaveEditFiles.Edit, state: () -> StateFiles): SaveEditFiles.Result = synchronized(lock) {
        if (!recoverLocked()) return@synchronized recoveryFailed()
        files.write(edit, state)
    }

    fun trade(a: SaveTradeJournal.Side, b: SaveTradeJournal.Side): SaveEditFiles.Result =
        commit(listOf(a, b), order = listOf(b, a))

    /** All of [sides] or none, written in their order; the result is the last one's. */
    fun commit(sides: List<SaveTradeJournal.Side>): SaveEditFiles.Result = commit(sides, order = sides)

    private fun commit(sides: List<SaveTradeJournal.Side>, order: List<SaveTradeJournal.Side>): SaveEditFiles.Result = synchronized(lock) {
        if (sides.distinctBy { it.edit.path }.size != sides.size) {
            return@synchronized SaveEditFiles.Result.Failed(tr("Both games use the same save file"))
        }
        if (!recoverLocked()) return@synchronized recoveryFailed()
        if (!sides.all(journal::unchanged)) {
            return@synchronized SaveEditFiles.Result.Failed(tr("The save changed since it was opened - open it again"))
        }
        if (!runCatching {
                check(sides.all(accept))
                journal.write(sides)
            }.isSuccess) {
            return@synchronized SaveEditFiles.Result.Failed(tr("Can't write the save"))
        }
        val result = files.writeAll(order.map { it.edit })
        // When this can't be done the recovery below still finds every side written.
        if (result is SaveEditFiles.Result.Written) runCatching { journal.written() }
        if (recoverLocked()) result else recoveryFailed()
    }

    private fun recoverLocked(): Boolean =
        journal.recover(accept, finish = { files.writeAll(listOf(it)) is SaveEditFiles.Result.Written }) { if (!it.isVault) files.finishFresh(states(it.stateKey)) }

    private fun recoveryFailed() = SaveEditFiles.Result.Failed(recoveryError())

    companion object {
        private val lock = SynchronizedObject()

        fun recoveryError() = tr("A save was interrupted and can't be finished yet. If it's on an SD card, put the card back, then open the app again.")
    }
}
