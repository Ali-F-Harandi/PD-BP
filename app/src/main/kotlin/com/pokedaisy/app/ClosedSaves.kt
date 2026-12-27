package com.pokedaisy.app

import android.content.Context
import com.pokedaisy.app.companion.data.save.GbCart
import com.pokedaisy.app.companion.data.save.GbSaveEditor
import com.pokedaisy.app.companion.data.save.GbSaves
import com.pokedaisy.app.companion.data.save.Gen3SaveEditor
import com.pokedaisy.app.companion.data.save.Gen3SaveFile
import com.pokedaisy.app.companion.data.save.Gen3SaveReader
import com.pokedaisy.app.companion.data.save.RomMonIcons
import com.pokedaisy.app.companion.data.save.TradeSide
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.FormIconLoader
import com.pokedaisy.app.companion.ui.MonIconLoader
import com.pokedaisy.app.companion.ui.imageBitmap
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * The library's games' saves opened with the games closed, for every tool that works on them ([SaveEditorActivity],
 * [VaultActivity]): which games have one it can read, a save read with its game's own tables, and the sprites from its ROM.
 * Everything here reads files: off the UI thread.
 */
internal class ClosedSaves(private val context: Context, private val prefs: Prefs) {
    /** A game's save as read: what the editor edits, and the bytes the file must still hold when it's written. */
    class Opened(
        val rom: File, val name: String, val gameCode: String, val bytes: ByteArray,
        /** A Gen 3 save (the editor's every page, and TRADE), or [ds]'s HeartGold / SoulSilver / Platinum one, or [gen5]'s Black / White one. */
        val file: Gen3SaveFile?,
        val ds: Pair<com.pokedaisy.app.companion.data.save.Gen4SaveFile, com.pokedaisy.app.companion.data.save.Gen4GameData>? = null,
        val gen5: Pair<com.pokedaisy.app.companion.data.save.Gen5SaveFile, com.pokedaisy.app.companion.data.save.Gen5GameData>? = null,
        /** Red / Blue / Yellow's or Gold / Silver / Crystal's. */
        val gb: GbSaveEditor? = null,
        /** X / Y's to Ultra Sun / Ultra Moon's. */
        val n3ds: com.pokedaisy.app.companion.data.save.Gen6SaveEditor? = null,
    ) {
        fun tradeSide() = TradeSide(name, editor(), gameCode)

        fun editor(): com.pokedaisy.app.companion.data.save.MonSaveEditor = file?.let { Gen3SaveEditor(it) }
            ?: gb?.fresh()
            ?: n3ds?.fresh()
            ?: ds?.let { (f, g) -> com.pokedaisy.app.companion.data.save.Gen4SaveEditor(f, g) }
            ?: gen5!!.let { (f, g) -> com.pokedaisy.app.companion.data.save.Gen5SaveEditor(f, g) }
    }

    /** A Black / White (or sequel) save as read: POKé TRANSFER's receiving side. */
    class OpenedGen5(
        val rom: File, val name: String, val bytes: ByteArray,
        val file: com.pokedaisy.app.companion.data.save.Gen5SaveFile, val game: com.pokedaisy.app.companion.data.save.Gen5GameData,
    ) {
        fun editor() = com.pokedaisy.app.companion.data.save.Gen5SaveEditor(file, game)
    }

    /** A Black / White save as an [OpenedGen5] (the cart's names and personal records read for it), or why there's none. Blocking. */
    fun openGen5(rom: File): Any {
        if (!SaveFileEdits.recover(context)) return ClosedSaveEdits.recoveryError()
        val save = SavesLocation.saveFor(context, prefs, rom)
        if (!save.isFile) return tr("No save yet - save once in the game first.")
        val bytes = runCatching { save.readBytes() }.getOrNull() ?: return tr("Can't read the save {0}", save.path)
        val cart = RomArchive.playable(rom, context.cacheDir) ?: rom
        val game = runCatching { com.pokedaisy.app.companion.data.NdsArt.readGen5SaveTables(cart.toOkioPath()) }.getOrNull()
            ?: return tr("POKé TRANSFER reads Black, White, Black 2 and White 2 saves. This game's isn't one.")
        return when (val parsed = com.pokedaisy.app.companion.data.save.Gen5SaveFile.parse(bytes)) {
            is com.pokedaisy.app.companion.data.save.Gen5SaveFile.Parsed.Failed -> parsed.reason
            is com.pokedaisy.app.companion.data.save.Gen5SaveFile.Parsed.Ok ->
                if (parsed.save.layout != game.layout) tr("This save doesn't look like a {0} save ({1}), so it's left alone.", game.layout.label, parsed.save.layout.label)
                else OpenedGen5(rom, GameTitles.label(context, prefs, rom), bytes, parsed.save, game)
        }
    }

    /** The library's games with a save the editor can read; a trade's partner ([with]): one of the same generation. Blocking. */
    fun readableGames(
        except: File? = null, with: File? = null, onlyDs: Boolean? = null,
        /** Black / White and their sequels too (the editor, COLLECTION, TRADE, the Vault). */
        gen5: Boolean = false,
        /** The Game Boy games too: everywhere those are. */
        gameBoy: Boolean = gen5,
        /** The 3DS games too, as [gameBoy]. */
        n3ds: Boolean = gameBoy,
    ): List<Pair<File, String>> {
        // A Black / White save trades with the others of its generation alone.
        if (with != null && SaveFileEdits.isGen5(with)) {
            return RomFolder.libraryRoms(context, prefs)
                .filter { it.absolutePath != except?.absolutePath && SaveFileEdits.isGen5(it) && SavesLocation.saveFor(context, prefs, it).isFile }
                .map { it to GameTitles.label(context, prefs, it) }
        }
        val ds = onlyDs ?: with?.let { SaveFileEdits.isDsEditable(it) }
        return RomFolder.libraryRoms(context, prefs)
            .filter {
                it.absolutePath != except?.absolutePath &&
                    when (ds) {
                        null -> SaveFileEdits.formatFor(it) != null || SaveFileEdits.isDsEditable(it) ||
                            (gen5 && SaveFileEdits.isGen5(it)) || (gameBoy && SaveFileEdits.gameBoyCart(it) != null) ||
                            (n3ds && SaveFileEdits.n3dsTitle(it) != null)
                        true -> SaveFileEdits.isDsEditable(it)
                        false -> SaveFileEdits.formatFor(it) != null
                    } &&
                    SaveFileEdits.saveOf(context, prefs, it).isFile
            }
            .map { it to GameTitles.label(context, prefs, it) }
    }

    /** [rom]'s save as an [Opened], or why there's none (a String). Blocking. */
    fun open(rom: File): Any {
        if (!SaveFileEdits.recover(context)) return ClosedSaveEdits.recoveryError()
        if (SaveFileEdits.isDsEditable(rom)) return openDs(rom)
        if (SaveFileEdits.isGen5(rom)) return openGen5Editor(rom)
        SaveFileEdits.gameBoyCart(rom)?.let { return openGameBoy(rom, it) }
        SaveFileEdits.n3dsTitle(rom)?.let { return open3ds(rom, it) }
        val format = SaveFileEdits.formatFor(rom)
            ?: return tr("The save editor reads the main Game Boy, GBA and DS games' saves (and builds that keep their save layout). This game's isn't one yet.")
        val save = SavesLocation.saveFor(context, prefs, rom)
        return when (val result = Gen3SaveReader.open(save.toOkioPath(), format, SaveFileEdits.rulesFor(rom, format))) {
            is Gen3SaveReader.Result.Failed -> result.message
            is Gen3SaveReader.Result.Ready ->
                Opened(rom, GameTitles.label(context, prefs, rom), RomIdentity.gameCode(rom).orEmpty(), result.bytes, result.save)
        }
    }

    /** A 3DS game's save as an [Opened] (its cart's own tables read for it), or why there's none. Blocking. */
    private fun open3ds(rom: File, titleId: Long): Any {
        val save = SaveFileEdits.saveOf(context, prefs, rom)
        if (!save.isFile) return tr("No save yet - save once in the game first.")
        val bytes = runCatching { save.readBytes() }.getOrNull() ?: return tr("Can't read the save {0}", save.path)
        return when (val o = com.pokedaisy.app.n3ds.N3dsSaveTables.open(rom, titleId, bytes)) {
            is com.pokedaisy.app.companion.data.save.Gen6SaveEditor -> Opened(rom, GameTitles.label(context, prefs, rom), "%016x".format(titleId), bytes, null, n3ds = o)
            else -> o as String
        }
    }

    /** A Game Boy save as an [Opened] (its cart's own tables read for it), or why there's none. Blocking. */
    private fun openGameBoy(rom: File, cart: GbCart): Any {
        val save = SavesLocation.saveFor(context, prefs, rom)
        if (!save.isFile) return tr("No save yet - save once in the game first.")
        val bytes = runCatching { save.readBytes() }.getOrNull() ?: return tr("Can't read the save {0}", save.path)
        val file = RomArchive.playable(rom, context.cacheDir) ?: rom
        val cartBytes = runCatching { file.readBytes() }.getOrNull() ?: return tr("Can't read the game {0}", rom.path)
        return when (val o = GbSaves.open(cart, cartBytes, bytes)) {
            is GbSaves.Result.Failed -> o.reason
            is GbSaves.Result.Ready -> Opened(rom, GameTitles.label(context, prefs, rom), cart.code, bytes, null, gb = o.editor)
        }
    }

    /** A HeartGold / SoulSilver or Platinum save as an [Opened] (the cart's own tables read for it), or why there's none. Blocking. */
    private fun openDs(rom: File): Any {
        val save = SavesLocation.saveFor(context, prefs, rom)
        if (!save.isFile) return tr("No save yet - save once in the game first.")
        val bytes = runCatching { save.readBytes() }.getOrNull() ?: return tr("Can't read the save {0}", save.path)
        val cart = RomArchive.playable(rom, context.cacheDir) ?: rom
        val game = runCatching { com.pokedaisy.app.companion.data.NdsArt.readSaveTables(cart.toOkioPath()) }.getOrNull()
            ?: return tr("The save editor reads the main Game Boy, GBA and DS games' saves (and builds that keep their save layout). This game's isn't one yet.")
        return when (val parsed = com.pokedaisy.app.companion.data.save.Gen4SaveFile.parse(bytes)) {
            is com.pokedaisy.app.companion.data.save.Gen4SaveFile.Parsed.Failed -> parsed.reason
            is com.pokedaisy.app.companion.data.save.Gen4SaveFile.Parsed.Ok -> {
                val why = if (parsed.save.layout != game.layout) "it's a ${parsed.save.layout.label} save"
                    else com.pokedaisy.app.companion.data.save.Gen4SaveData(game, parsed.save.general, parsed.save.pc, parsed.save.layout).mismatch()
                if (why != null) tr("This save doesn't look like a {0} save ({1}), so it's left alone.", game.layout.label, why)
                else Opened(rom, GameTitles.label(context, prefs, rom), RomIdentity.ndsGameCode(rom).orEmpty(), bytes, null, parsed.save to game)
            }
        }
    }

    /** A Black / White (or sequel) save for the editor's pages, or why there's none. Blocking. */
    private fun openGen5Editor(rom: File): Any = when (val o = openGen5(rom)) {
        is OpenedGen5 -> o.file.let { f ->
            com.pokedaisy.app.companion.data.save.Gen5SaveData(o.game, f.data).mismatch()
                ?.let { why -> tr("This save doesn't look like a {0} save ({1}), so it's left alone.", o.game.layout.label, why) }
                ?: Opened(rom, o.name, RomIdentity.ndsGameCode(rom).orEmpty(), o.bytes, null, gen5 = f to o.game)
        }
        else -> o
    }

    /** [rom]'s party icons from the ROM file: a DS cart's own archive (NdsArt.monIcons), a GBA ROM's tables when they're
     * known and check out (RomMonIcons). Null when it has none to give. [sha1]: the ROM's, asked for a GBA one. */
    fun icons(rom: File, sha1: () -> String? = { RomIdentity.sha1(rom) }): MonIconLoader? {
        SaveFileEdits.n3dsTitle(rom)?.let { title ->
            val source = com.pokedaisy.app.n3ds.Gen6MonIcons.open(rom, com.pokedaisy.app.n3ds.N3dsLayout.forTitle(title)) ?: return null
            return FormIconLoader { species, egg, form, female -> source.get(species, egg, form, female)?.imageBitmap() }
        }
        return if (RomIdentity.isNds(rom)) {
            val cart = RomArchive.playable(rom, context.cacheDir) ?: rom
            val source = runCatching { com.pokedaisy.app.companion.data.NdsArt.monIcons(cart.toOkioPath()) }.getOrNull() ?: return null
            FormIconLoader { species, egg, form, _ -> source.get(species, egg, form)?.imageBitmap() }
        } else {
            val file = RomArchive.playable(rom, context.cacheDir) ?: rom
            val source = RomMonIcons.forRom(file.toOkioPath(), sha1(), RomIdentity.gameCode(rom), RomIdentity.revision(rom))
                ?: return null
            MonIconLoader { species, egg ->
                source.get(if (egg) com.pokedaisy.app.companion.data.save.SPECIES_EGG else species)?.imageBitmap()
            }
        }
    }
}
