package com.pokedaisy.app.ios

import com.pokedaisy.app.GameInfoDetails
import com.pokedaisy.app.GameSaves
import com.pokedaisy.app.NamedBackups
import com.pokedaisy.app.companion.data.lastModified
import com.pokedaisy.app.companion.data.length
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.ui.LibraryBackup
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import okio.IOException
import okio.Path

/** RESTORE BACKUP on iOS: the backups the player named ([NamedBackups]) in `saves/pokedaisy-backups/named`, then the dated ones. */
internal fun iosNamedAndDatedBackups(save: Path): List<LibraryBackup<Path>> {
    val kept = kept(save)
    val dated = NamedBackups.notKept(iosSaveBackups(save), kept, { it }) { _, _ -> true }
    return kept.map { LibraryBackup(it.path, label(millisOf(it.stamp) ?: it.path.lastModified, it.path), it.name) } +
        dated.map { LibraryBackup(it, label(it.lastModified, it)) }
}

/** Keeps [backup] (a dated one), or [save] as it is now when null, as [name]. */
internal fun iosKeepBackup(save: Path, backup: Path?, name: String) {
    val from = backup ?: save
    if (from.length > GameSaves.MAX_BYTES) throw IOException("${from.name} is too big for a save")
    NamedBackups.keep(folder(save), stem(save), save.name.substringAfterLast('.', "sav"), stampOf(backup?.lastModified), name, from.readBytes())
}

internal fun iosRenameBackup(save: Path, backup: Path, name: String) {
    NamedBackups.rename(keptOf(save, backup), stem(save), name)
}

internal fun iosDeleteBackup(save: Path, backup: Path) = NamedBackups.delete(keptOf(save, backup))

private fun folder(save: Path) = save.parent!! / "pokedaisy-backups"
private fun stem(save: Path) = save.name.substringBeforeLast('.')
private fun kept(save: Path) = NamedBackups.list(listOf(folder(save)), listOf(stem(save)))
private fun keptOf(save: Path, backup: Path) =
    kept(save).firstOrNull { it.path == backup } ?: throw IOException("$backup isn't a named backup")

private fun label(millis: Long, file: Path) = "${FoundationDates.shortDateTime(millis)}  ${GameInfoDetails.sizeLabel(file.length)}"

/** The date a backup's name carries, as [GameSaves.backupName] writes it; [millis] null = now. */
private fun stampOf(millis: Long?): String {
    val name = if (millis == null) GameSaves.backupName("s.sav") else GameSaves.backupName("s.sav", millis)
    return name.removePrefix("s.backup-").removeSuffix(".sav")
}

private fun millisOf(stamp: String): Long? = runCatching {
    fun n(from: Int, to: Int) = stamp.substring(from, to).toInt()
    LocalDateTime(n(0, 4), n(4, 6), n(6, 8), n(9, 11), n(11, 13), n(13, 15)).toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
}.getOrNull()
