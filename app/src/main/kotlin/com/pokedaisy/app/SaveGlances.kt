package com.pokedaisy.app

import android.content.Context
import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.save.Gen3SaveEditor
import com.pokedaisy.app.companion.data.save.Gen3SaveReader
import com.pokedaisy.app.companion.data.save.Gen4SaveEditor
import com.pokedaisy.app.companion.data.save.Gen4SaveFile
import com.pokedaisy.app.companion.data.save.Gen5SaveEditor
import com.pokedaisy.app.companion.data.save.Gen5SaveFile
import com.pokedaisy.app.companion.data.save.GbMonArt
import com.pokedaisy.app.companion.data.save.GbSaves
import com.pokedaisy.app.companion.data.save.MonSaveEditor
import com.pokedaisy.app.companion.data.save.RomMonIcons
import com.pokedaisy.app.companion.data.save.TrainerBagEditor
import com.pokedaisy.app.companion.ui.imageBitmap
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * A game's save as the launcher's save card shows it ([SaveGlance]), read from the save file the way the SAVE EDITOR opens
 * it (Gen 3, Diamond / Pearl / Platinum / HeartGold / SoulSilver, Black / White and their sequels, the Game Boy games): nothing is written.
 * Kept per ROM until its save file changes (a game played writes it), so moving the launcher's cursor is a cache hit.
 */
object SaveGlances {
    private class Entry(val stamp: String, val glance: SaveGlance?)
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Entry>()

    /** The save tools [rom]'s save opens in, or none (a game the editor doesn't read). Blocking, off the main thread: a
     * FireRed / Emerald-sized cart is hashed whole, and a hack's rules read from it, the first time. */
    fun tools(rom: File): List<SaveTool> = when {
        SaveFileEdits.isDsEditable(rom) -> listOf(SaveTool.EDITOR, SaveTool.TRADE, SaveTool.COLLECTION, SaveTool.POKE_TRANSFER)
        SaveFileEdits.isGen5(rom) -> listOf(SaveTool.EDITOR, SaveTool.TRADE, SaveTool.COLLECTION)
        SaveFileEdits.gameBoyCart(rom) != null -> listOf(SaveTool.EDITOR, SaveTool.TRADE, SaveTool.COLLECTION)
        SaveFileEdits.n3dsTitle(rom) != null -> listOf(SaveTool.EDITOR, SaveTool.TRADE, SaveTool.COLLECTION)
        SaveFileEdits.formatFor(rom) != null -> listOf(SaveTool.EDITOR, SaveTool.TRADE, SaveTool.COLLECTION, SaveTool.PAL_PARK)
        else -> emptyList()
    }

    /** [rom]'s save card, or null (no save, one it can't read, a game it doesn't read). Blocking: off the main thread. */
    fun read(context: Context, prefs: Prefs, rom: File): SaveGlance? {
        val save = SaveFileEdits.saveOf(context, prefs, rom)
        if (!save.isFile) return null
        val stamp = "${save.path}#${save.length()}#${save.lastModified()}"
        cache[rom.absolutePath]?.takeIf { it.stamp == stamp }?.let { return it.glance }
        val glance = runCatching { open(context, rom, save) }.getOrNull()
        cache[rom.absolutePath] = Entry(stamp, glance)
        return glance
    }

    private fun open(context: Context, rom: File, save: File): SaveGlance? {
        val tools = tools(rom)
        if (tools.isEmpty()) return null
        val cart = RomArchive.playable(rom, context.cacheDir) ?: rom
        // The editor and the party's icons for each kind of game (the editor's own readers, the ROM's own icons).
        val (editor, icon) = when {
            SaveFileEdits.isDsEditable(rom) -> {
                val game = NdsArt.readSaveTables(cart.toOkioPath()) ?: return null
                val parsed = Gen4SaveFile.parse(save.readBytes()) as? Gen4SaveFile.Parsed.Ok ?: return null
                if (parsed.save.layout != game.layout) return null
                val icons = runCatching { NdsArt.monIcons(cart.toOkioPath()) }.getOrNull()
                Gen4SaveEditor(parsed.save, game) to { species: Int, egg: Boolean -> icons?.get(species, egg)?.imageBitmap() }
            }
            SaveFileEdits.isGen5(rom) -> {
                val game = NdsArt.readGen5SaveTables(cart.toOkioPath()) ?: return null
                val parsed = Gen5SaveFile.parse(save.readBytes()) as? Gen5SaveFile.Parsed.Ok ?: return null
                if (parsed.save.layout != game.layout) return null
                val icons = runCatching { NdsArt.monIcons(cart.toOkioPath()) }.getOrNull()
                Gen5SaveEditor(parsed.save, game) to { species: Int, egg: Boolean -> icons?.get(species, egg)?.imageBitmap() }
            }
            SaveFileEdits.gameBoyCart(rom) != null -> {
                val gb = SaveFileEdits.gameBoyCart(rom)!!
                val bytes = cart.readBytes()
                val ready = GbSaves.open(gb, bytes, save.readBytes()) as? GbSaves.Result.Ready ?: return null
                val art = GbMonArt(gb, RomIdentity.sha1(rom).orEmpty(), bytes)
                ready.editor to { species: Int, egg: Boolean -> art.icon(species, egg)?.imageBitmap() }
            }
            SaveFileEdits.n3dsTitle(rom) != null -> {
                val title = SaveFileEdits.n3dsTitle(rom)!!
                val editor = com.pokedaisy.app.n3ds.N3dsSaveTables.open(rom, title, save.readBytes()) as? com.pokedaisy.app.companion.data.save.Gen6SaveEditor
                    ?: return null
                val icons = com.pokedaisy.app.n3ds.Gen6MonIcons.open(rom, com.pokedaisy.app.n3ds.N3dsLayout.forTitle(title))
                editor to { species: Int, egg: Boolean -> icons?.get(species, egg)?.imageBitmap() }
            }
            else -> {
                val format = SaveFileEdits.formatFor(rom) ?: return null
                val ready = Gen3SaveReader.open(save.toOkioPath(), format, SaveFileEdits.rulesFor(rom, format)) as? Gen3SaveReader.Result.Ready
                    ?: return null
                val icons = RomMonIcons.forRom(cart.toOkioPath(), RomIdentity.sha1(rom), RomIdentity.gameCode(rom), RomIdentity.revision(rom))
                // Gen 3's eggs are their own species id: the icon the game draws for one.
                Gen3SaveEditor(ready.save) to { species: Int, egg: Boolean ->
                    icons?.get(if (egg) com.pokedaisy.app.companion.data.save.SPECIES_EGG else species)?.imageBitmap()
                }
            }
        }
        return glanceOf(editor, editor as TrainerBagEditor, tools, icon)
    }

    private fun glanceOf(
        editor: MonSaveEditor, trainer: TrainerBagEditor, tools: List<SaveTool>,
        icon: (Int, Boolean) -> androidx.compose.ui.graphics.ImageBitmap?,
    ): SaveGlance? {
        val data = editor.data
        if (data.trainerName.isBlank() && data.partyCount == 0) return null
        return SaveGlance(
            trainer = data.trainerName.trim(),
            trainerId = data.trainerId,
            playTime = trainer.playTime,
            money = trainer.money,
            badges = trainer.badges,
            dexCaught = runCatching { trainer.dex.caught }.getOrNull(),
            party = data.partyMons.take(6).map { e ->
                GlanceMon(runCatching { icon(e.mon.species, e.mon.isEgg) }.getOrNull(), e.level, e.mon.isEgg)
            },
            tools = tools,
        )
    }
}
