@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.pokedaisy.app.ios

import com.pokedaisy.app.ClosedSaveEdits
import com.pokedaisy.app.SaveEditFiles
import com.pokedaisy.app.SaveTradeJournal
import com.pokedaisy.app.VaultFiles
import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.save.VaultBook
import com.pokedaisy.app.companion.data.writeBytes
import com.pokedaisy.app.game.RomPicker
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import platform.posix.O_RDONLY
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.fsync
import platform.posix.open

/** Save edits publish while the game is closed. */
internal fun commitIosSaveEdit(
    save: Path, states: StateFiles, expected: ByteArray, edited: ByteArray,
): SaveEditFiles.Result = transactions().write(SaveEditFiles.Edit(save, expected, edited)) { states }

internal fun iosSaveTradeRecoveryError() = ClosedSaveEdits.recoveryError()

internal fun recoverIosSaveTrades(): Boolean = transactions().recover()

internal fun commitIosSaveTrade(a: SaveTradeJournal.Side, b: SaveTradeJournal.Side): SaveEditFiles.Result =
    transactions().trade(a, b)

/** The Vault as [book] now and the [saves] it took from or gave to: all or nothing. */
internal fun commitIosVault(
    vault: VaultFiles, from: VaultFiles.Opened.Ready, book: VaultBook, saves: List<SaveTradeJournal.Side>,
): SaveEditFiles.Result = vault.commit(transactions(), from, book, saves)

private fun transactions() = ClosedSaveEdits(
    files = SaveEditFiles(
        backup = { if (it.name == VaultFiles.NAME) IosVault.files(it.parent!!).backup() else StateFiles.backupBattery(it) },
        writeSynced = ::writeSyncedIos,
        publish = { from, to -> FileSystem.SYSTEM.atomicMove(from, to); settle(to) },
    ),
    journal = SaveTradeJournal(appFilesDir() / "save-trade.pending", ::writeSyncedIos, settle = ::settle),
    accept = { side ->
        val saveDir = RomPicker.savesDir.toPath(normalize = true)
        val key = side.stateKey
        if (side.isVault) side.edit.path == IosVault.dir() / VaultFiles.NAME
        else side.edit.path.parent == saveDir && side.edit.path.name.endsWith(".sav") &&
            key.length == 64 && key.all { it in '0'..'9' || it in 'a'..'f' }
    },
    states = ::iosStateFiles,
)

internal fun writeSyncedIos(path: Path, data: ByteArray) {
    path.writeBytes(data)
    val fd = open(path.toString(), O_WRONLY)
    check(fd >= 0)
    try { check(fsync(fd) == 0) } finally { close(fd) }
}

/** [path], just moved into place, out to the disk under its new name before the next step. */
private fun settle(path: Path) {
    val fd = open(path.toString(), O_RDONLY)
    if (fd < 0) return
    fsync(fd)
    close(fd)
}
