package com.pokedaisy.app.ios

import com.pokedaisy.app.SaveEditFiles
import com.pokedaisy.app.companion.data.Logs
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.isFile
import com.pokedaisy.app.companion.data.length
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.data.save.GbaSlot
import com.pokedaisy.app.companion.data.save.GbaSlotHost
import com.pokedaisy.app.companion.data.save.GbaSlotSave
import com.pokedaisy.app.companion.data.save.Gen3SaveReader
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.game.RomPicker
import okio.Path
import okio.Path.Companion.toPath
import kotlin.concurrent.Volatile

/** GBA SLOT on iPhone and iPad: the GBA game [rom] in a DS game's Slot 2, its save written as the save tools write one
 * ([commitIosSaveEdit]). Android's is GbaSlotGame. */
internal class IosGbaSlotGame(private val rom: Path, private val name: String) : GbaSlotHost {
    private var save: GbaSlotSave? = null
    private val file = RomPicker.savePathFor(rom.toString()).toPath(normalize = true)

    override fun open(): GbaSlotHost.Cart? = runCatching {
        val reader = RomIdentityReader.forPath(rom)
        val format = Gen3SaveReader.formatFor(reader) { rom.length } ?: return null
        // A trade the app was stopped in the middle of is put right before the save is read.
        if (!recoverIosSaveTrades()) return null
        save = file.takeIf { it.isFile }?.let { GbaSlotSave(it.readBytes(), format, Gen3SaveReader.rulesFor(reader, format)) }
        GbaSlotHost.Cart(rom.readBytes(), GbaSlotSave.chipOf(save))
    }.onFailure { Logs.i("GBA SLOT: can't open the game: ${it.message}") }.getOrNull()

    override fun store(chip: ByteArray): GbaSlotHost.Stored {
        val held = save
        val edited = held?.updated(chip)
        val result = if (held == null || edited == null) SaveEditFiles.Result.Failed(tr("Can't write the save"))
            else runCatching { commitIosSaveEdit(file, iosStateFiles(StateFiles.romKey(rom)), held.file, edited) }
                .getOrElse { SaveEditFiles.Result.Failed(tr("Can't write the save")) }
        val stored = when (result) {
            is SaveEditFiles.Result.Written -> {
                held?.stored(edited!!)
                GbaSlotHost.Stored(true, tr("{0}'s save was updated too", name))
            }
            is SaveEditFiles.Result.Failed -> GbaSlotHost.Stored(false, tr("{0}'s save wasn't changed: {1}", name, result.reason))
        }
        Logs.i("GBA SLOT: ${stored.notice}")
        notice = stored.notice
        return stored
    }

    companion object {
        /** What the last [store] came to, until it has been shown: over the game, or in the library when the game was closing. */
        @Volatile private var notice: String? = null
        fun takeNotice(): String? = notice.also { notice = null }

        /** [ds]'s GBA game, or null. */
        fun of(ds: String): IosGbaSlotGame? {
            if (!offered(ds)) return null
            val picked = iosPreferences.romGbaSlot(ds.substringAfterLast('/')) ?: return null
            val rom = "${RomPicker.romsDir}/$picked".toPath()
            return if (rom.isFile) IosGbaSlotGame(rom, iosRomTitle(picked)) else null
        }

        fun offered(ds: String): Boolean = RomIdentityReader.forPath(ds.toPath()).let { it.isNds() && GbaSlot.looksInSlot(it.ndsGameCode()) }

        /** The GBA games among [paths] that [ds] would see (GbaSlotGame.games). Blocking: hashes them. */
        fun games(ds: String, paths: List<String>): List<String> {
            val dsCode = RomIdentityReader.forPath(ds.toPath()).ndsGameCode() ?: return emptyList()
            return paths.filter { path ->
                val reader = RomIdentityReader.forPath(path.toPath())
                if (reader.isNds() || reader.isGameBoy()) return@filter false
                val code = reader.gameCode() ?: return@filter false
                val format = Gen3SaveReader.formatFor(reader) { path.toPath().length } ?: return@filter false
                format.retail && GbaSlot.sameLanguage(dsCode, code)
            }
        }
    }
}
