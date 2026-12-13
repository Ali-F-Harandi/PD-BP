package com.pokedaisy.app

import android.content.Context
import java.io.File
import okio.Path.Companion.toOkioPath

/** Android locations and its existing RZIP decoder; import/backup/rollback rules are common. */
fun GameSaves.backupName(current: File, now: Long = System.currentTimeMillis()): String = backupName(current.name, now)
fun GameSaves.load(context: Context, prefs: Prefs, rom: File, picked: ByteArray): GameSaves.Result {
    // A 3DS game's save is Azahar's `main` in its own folder: a `.sav` beside the others would never be read.
    n3dsTitleId(rom)?.let { return com.pokedaisy.app.n3ds.N3dsSaves.load(context, it, picked) }
    val bytes = when (val decoded = RzipSave.decode(picked)) {
        RzipSave.Result.NotRzip -> picked
        is RzipSave.Result.Unpacked -> decoded.bytes
        is RzipSave.Result.Unreadable -> return GameSaves.Result.Failed(RzipSave.unreadableMessage())
    }
    if (!SaveFileEdits.recover(context)) return GameSaves.Result.Failed(ClosedSaveEdits.recoveryError())
    val current = SavesLocation.saveFor(context, prefs, rom)
    return load(current.toOkioPath(), bytes,
        states = { SaveStates.of(context, SaveStates.crc32(rom), prefs).files })
}

/** [rom]'s title id when it's a 3DS cart, whose save LOAD SAVE puts in Azahar's folder ([com.pokedaisy.app.n3ds.N3dsSaves]). */
fun n3dsTitleId(rom: File): Long? =
    if (rom.extension.lowercase() in com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS) com.pokedaisy.app.n3ds.N3dsCart.header(rom)?.titleId else null
