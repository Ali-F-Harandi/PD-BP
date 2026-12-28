package com.pokedaisy.app

import android.content.Context
import android.util.Log
import com.pokedaisy.app.companion.data.save.GbaSlot
import com.pokedaisy.app.companion.data.save.GbaSlotHost
import com.pokedaisy.app.companion.data.save.GbaSlotSave
import com.pokedaisy.app.companion.i18n.tr
import java.io.File

/** GBA SLOT on Android: the GBA game [rom] the player picked for a DS game, and its save written as the save tools write
 * one ([SaveFileEdits.commit]: a backup first, only over the file it read, read back, the game's old states set aside). */
class GbaSlotGame(private val context: Context, private val prefs: Prefs, private val rom: File) : GbaSlotHost {
    private var save: GbaSlotSave? = null

    override fun open(): GbaSlotHost.Cart? = runCatching {
        val format = SaveFileEdits.formatFor(rom) ?: return null
        // A trade the app was stopped in the middle of is put right before the save is read.
        if (!SaveFileEdits.recover(context, prefs, rom)) return null
        val file = SavesLocation.saveFor(context, prefs, rom)
        save = file.takeIf { it.isFile }?.let { GbaSlotSave(it.readBytes(), format, SaveFileEdits.rulesFor(rom, format)) }
        GbaSlotHost.Cart(RomArchive.readAll(rom), GbaSlotSave.chipOf(save))
    }.onFailure { Log.e("pokedaisy", "GBA SLOT: can't open ${rom.name}", it) }.getOrNull()

    override fun store(chip: ByteArray): GbaSlotHost.Stored {
        val name = GameTitles.label(context, prefs, rom)
        val held = save
        val edited = held?.updated(chip)
        if (held == null || edited == null) {
            Log.e("pokedaisy", "GBA SLOT: what the DS game wrote isn't a sound save, ${rom.name}'s stays as it is")
            return GbaSlotHost.Stored(false, tr("{0}'s save wasn't changed: {1}", name, tr("Can't write the save")))
        }
        return when (val result = SaveFileEdits.commit(context, prefs, rom, held.file, edited)) {
            is SaveFileEdits.Result.Written -> {
                held.stored(edited)
                Log.i("pokedaisy", "GBA SLOT: ${rom.name}'s save written, backup ${result.backup.name}")
                GbaSlotHost.Stored(true, tr("{0}'s save was updated too", name))
            }
            is SaveFileEdits.Result.Failed -> {
                Log.e("pokedaisy", "GBA SLOT: ${rom.name}'s save not written: ${result.reason}")
                GbaSlotHost.Stored(false, tr("{0}'s save wasn't changed: {1}", name, result.reason))
            }
        }
    }

    companion object {
        /** [ds]'s GBA game, or null: none picked, gone since, or not a DS game that looks. */
        fun of(context: Context, prefs: Prefs, ds: File): GbaSlotGame? {
            if (!offered(ds)) return null
            val rom = prefs.romGbaSlot(ds.name)?.let(::File)?.takeIf { it.isFile } ?: return null
            return GbaSlotGame(context.applicationContext, prefs, rom)
        }

        /** Whether [ds]'s menu has GBA SLOT. Reads the header. */
        fun offered(ds: File): Boolean = RomIdentity.isNds(ds) && GbaSlot.looksInSlot(RomIdentity.ndsGameCode(ds))

        /** The library's GBA games [ds] would see: retail Gen 3 in its language (a hack's save isn't laid out as the DS game
         * reads it). Blocking: hashes them. */
        fun games(context: Context, prefs: Prefs, ds: File): List<File> {
            val dsCode = RomIdentity.ndsGameCode(ds) ?: return emptyList()
            return RomFolder.libraryRoms(context, prefs).filter { rom ->
                if (RomIdentity.isNds(rom) || RomIdentity.isGameBoy(rom)) return@filter false
                val code = RomIdentity.reader(rom).gameCode() ?: return@filter false
                val format = SaveFileEdits.formatFor(rom) ?: return@filter false
                format.retail && GbaSlot.sameLanguage(dsCode, code)
            }
        }
    }
}
