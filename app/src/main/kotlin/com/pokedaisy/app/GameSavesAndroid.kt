package com.pokedaisy.app

import android.content.Context
import android.net.Uri
import com.pokedaisy.app.companion.i18n.tr
import java.io.File
import okio.Path.Companion.toOkioPath
import okio.sink

/** Android locations and its existing RZIP decoder; import/backup/rollback/export rules are common. */
fun GameSaves.backupName(current: File, now: Long = System.currentTimeMillis()): String = backupName(current.name, now)
fun GameSaves.load(context: Context, prefs: Prefs, rom: File, picked: ByteArray): GameSaves.Result {
    // A 3DS game's save is Azahar's `main` in its own folder: a `.sav` beside the others would never be read.
    n3dsTitleId(rom)?.let { return com.pokedaisy.app.n3ds.N3dsSaves.load(context, it, picked) }
    val bytes = when (val decoded = RzipSave.decode(picked)) {
        RzipSave.Result.NotRzip -> picked
        is RzipSave.Result.Unpacked -> decoded.bytes
        is RzipSave.Result.Unreadable -> return GameSaves.Result.Failed(RzipSave.unreadableMessage())
    }
    if (!SaveFileEdits.recover(context, prefs, rom)) return GameSaves.Result.Failed(ClosedSaveEdits.recoveryError())
    val current = SavesLocation.saveFor(context, prefs, rom)
    return load(current.toOkioPath(), bytes,
        states = { SaveStates.of(context, SaveStates.crc32(rom), prefs).files })
}

/** [picked] as [rom]'s save, for LOAD SAVE's confirmation: RetroArch's compression off, then a GBA save out of whatever
 * another emulator put around it. A 3DS game's is judged by [load]; one that won't unpack too, which says why. */
fun GameSaves.readFor(rom: File, picked: ByteArray?): com.pokedaisy.app.companion.SaveImportFlow.Read {
    if (picked == null || n3dsTitleId(rom) != null) return com.pokedaisy.app.companion.SaveImportFlow.Read(picked)
    val bytes = when (val decoded = RzipSave.decode(picked)) {
        RzipSave.Result.NotRzip -> picked
        is RzipSave.Result.Unpacked -> decoded.bytes
        is RzipSave.Result.Unreadable -> return com.pokedaisy.app.companion.SaveImportFlow.Read(picked)
    }
    return com.pokedaisy.app.companion.SaveImportFlow.read(RomIdentity.reader(rom), bytes, MAX_BYTES)
}

/** [rom]'s title id when it's a 3DS cart, whose save LOAD SAVE puts in Azahar's folder ([com.pokedaisy.app.n3ds.N3dsSaves]). */
fun n3dsTitleId(rom: File): Long? =
    if (rom.extension.lowercase() in com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS) com.pokedaisy.app.n3ds.N3dsCart.header(rom)?.titleId else null

/** The file EXPORT SAVE copies out: a 3DS game's Azahar `main` (never a same-name battery file beside the ROM), else the
 * battery save LOAD SAVE would replace. */
fun GameSaves.exportFile(context: Context, prefs: Prefs, rom: File): File =
    exportFile(rom, com.pokedaisy.app.n3ds.N3dsSaves.root(context)) { SavesLocation.saveFor(context, prefs, rom) }

/** [exportFile] with Azahar's folder [n3dsRoot] given: [battery] is asked only for a game that isn't a 3DS cart. */
fun GameSaves.exportFile(rom: File, n3dsRoot: File, battery: () -> File): File =
    n3dsTitleId(rom)?.let { com.pokedaisy.app.n3ds.N3dsSaves.mainFile(n3dsRoot, it) } ?: battery()

/** EXPORT SAVE: [save] (from [exportFile], worked out when the picker opened) copied to the picked [destination]. */
fun GameSaves.export(context: Context, save: File, destination: Uri): GameSaves.ExportResult {
    if (!SaveFileEdits.recover(context)) return GameSaves.ExportResult.Failed(ClosedSaveEdits.recoveryError())
    val sink = runCatching { context.contentResolver.openOutputStream(destination)?.sink() }.getOrNull()
        ?: return GameSaves.ExportResult.Failed(tr("Can't write the file"))
    return export(save.toOkioPath(), sink)
}
