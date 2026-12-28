package com.pokedaisy.app.ios

import com.pokedaisy.app.GameSaves
import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.isFile
import com.pokedaisy.app.companion.data.length
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.Gen3SaveEditor
import com.pokedaisy.app.companion.data.save.Gen3SaveFile
import com.pokedaisy.app.companion.data.save.Gen3SaveReader
import com.pokedaisy.app.companion.data.save.Gen4GameData
import com.pokedaisy.app.companion.data.save.Gen4Layout
import com.pokedaisy.app.companion.data.save.Gen4SaveData
import com.pokedaisy.app.companion.data.save.Gen4SaveEditor
import com.pokedaisy.app.companion.data.save.Gen4SaveFile
import com.pokedaisy.app.companion.data.save.GbCart
import com.pokedaisy.app.companion.data.save.GbMonArt
import com.pokedaisy.app.companion.data.save.GbSaveEditor
import com.pokedaisy.app.companion.data.save.GbSaveFile
import com.pokedaisy.app.companion.data.save.GbSaves
import com.pokedaisy.app.companion.data.save.Gen5GameData
import com.pokedaisy.app.companion.data.save.Gen5Layout
import com.pokedaisy.app.companion.data.save.Gen5SaveData
import com.pokedaisy.app.companion.data.save.Gen5SaveEditor
import com.pokedaisy.app.companion.data.save.Gen5SaveFile
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.data.save.MonSaveEditor
import com.pokedaisy.app.companion.data.save.RomMonIcons
import com.pokedaisy.app.companion.data.save.SPECIES_EGG
import com.pokedaisy.app.companion.data.save.SaveMon
import com.pokedaisy.app.companion.data.save.TradeSide
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.FormIconLoader
import com.pokedaisy.app.companion.ui.MonIconLoader
import com.pokedaisy.app.companion.ui.MonSpriteLoader
import com.pokedaisy.app.companion.ui.PalParkState
import com.pokedaisy.app.companion.ui.PcBoxesState
import com.pokedaisy.app.companion.ui.PokeTransferState
import com.pokedaisy.app.companion.ui.TradeState
import com.pokedaisy.app.companion.ui.imageBitmap
import com.pokedaisy.app.game.RomPicker
import okio.Path
import okio.Path.Companion.toPath

internal enum class IosSaveGen { GAME_BOY, GEN3, GEN4, GEN5 }

/** A scanned library ROM whose battery file has been validated to match its save format. */
internal data class IosSaveCandidate(
    val path: String,
    val gen: IosSaveGen,
    val savePath: Path,
)

/**
 * Identity of a creature observed during a MissingDex or Collection scan, verified when the target
 * save is freshly opened for Trade, Pal Park, Poké Transfer, or Save Editor.
 */
internal data class IosMonIdentity(
    val species: Int,
    val personality: Long,
    val otTid: Int,
    val otSid: Int,
    val isEgg: Boolean,
) {
    fun matches(mon: SaveMon?): Boolean = mon != null && !mon.isEmpty && !mon.isBadEgg &&
        mon.species == species &&
        mon.personality == personality &&
        mon.otTid == otTid &&
        mon.otSid == otSid &&
        mon.isEgg == isEgg

    companion object {
        fun of(mon: SaveMon) = IosMonIdentity(mon.species, mon.personality, mon.otTid, mon.otSid, mon.isEgg)
    }
}

internal fun applyPreselectedEditorPick(
    state: PcBoxesState,
    pick: MonRef?,
    expected: IosMonIdentity?,
): Boolean {
    if (pick == null) return true
    if (expected != null && !expected.matches(state.editor.monAt(pick))) return false
    state.focus(pick)
    return true
}

/**
 * Applies preselected trade slot(s) only when each expected creature still occupies its slot in the
 * freshly loaded save. On mismatch, leaves both sides unselected so the player must re-pick.
 */
internal fun applyPreselectedTradePicks(
    state: TradeState,
    firstPick: MonRef?,
    firstExpected: IosMonIdentity?,
    secondPick: MonRef?,
    secondExpected: IosMonIdentity?,
): Boolean {
    if (firstPick != null && firstExpected != null && !firstExpected.matches(state.a.editor.monAt(firstPick))) {
        return false
    }
    if (secondPick != null && secondExpected != null && !secondExpected.matches(state.b.editor.monAt(secondPick))) {
        return false
    }
    firstPick?.let { state.focus(it, firstSide = true) }
    secondPick?.let { state.focus(it, firstSide = false) }
    return true
}

/** Pre-toggles a GBA PC slot for Pal Park only when the expected creature still occupies [pick]. */
internal fun applyPreselectedPalParkPick(
    state: PalParkState,
    pick: BoxSlot?,
    expected: IosMonIdentity?,
): Boolean {
    if (pick == null) return true
    if (expected != null && !expected.matches(state.gba.editor.monAt(MonRef.Pc(pick)))) return false
    state.boxGba = pick.box
    state.toggle(pick)
    return true
}

/** Pre-toggles a Gen 4 PC slot for Poké Transfer only when the expected creature still occupies [pick]. */
internal fun applyPreselectedPokeTransferPick(
    state: PokeTransferState,
    pick: BoxSlot?,
    expected: IosMonIdentity?,
): Boolean {
    if (pick == null) return true
    if (expected != null && !expected.matches(state.gen4.monAt(MonRef.Pc(pick)))) return false
    state.boxGen4 = pick.box
    state.toggle(pick)
    return true
}

internal sealed interface IosSaveFile {
    sealed class Ready(
        val path: Path,
        val stateKey: String,
        val gameCode: String,
        val bytes: ByteArray,
        val icons: MonIconLoader?,
        /** The pictures on a Pokémon's own page, where the game's art is read from the ROM file. */
        val sprites: MonSpriteLoader? = null,
    ) : IosSaveFile {
        abstract val gen: IosSaveGen
        abstract fun editor(): MonSaveEditor
        fun tradeSide(title: String) = TradeSide(title, editor(), gameCode)
        abstract fun reparse(editedBytes: ByteArray): MonSaveEditor?

        class Gen3(
            path: Path, stateKey: String, gameCode: String,
            val source: Gen3SaveReader.Result.Ready, icons: MonIconLoader?,
        ) : Ready(path, stateKey, gameCode, source.bytes, icons) {
            override val gen = IosSaveGen.GEN3
            override fun editor(): Gen3SaveEditor = Gen3SaveEditor(source.save)
            override fun reparse(editedBytes: ByteArray): MonSaveEditor? =
                (Gen3SaveFile.parse(editedBytes, source.save.format) as? Gen3SaveFile.Parsed.Ok)
                    ?.let { Gen3SaveEditor(it.save) }
        }

        class GameBoy(
            path: Path, stateKey: String, bytes: ByteArray,
            private val opened: GbSaveEditor, art: GbMonArt,
        ) : Ready(path, stateKey, opened.game.cart.code, bytes,
            MonIconLoader { species, egg -> art.icon(species, egg)?.imageBitmap() },
            MonSpriteLoader { art.front(it)?.imageBitmap() }) {
            override val gen = IosSaveGen.GAME_BOY
            override fun editor(): GbSaveEditor = GbSaveEditor(opened.file, opened.game)
            override fun reparse(editedBytes: ByteArray): MonSaveEditor? =
                (GbSaveFile.parse(editedBytes, opened.game.layout) as? GbSaveFile.Parsed.Ok)
                    ?.let { GbSaveEditor(it.save, opened.game) }
        }

        class Gen4(
            path: Path, stateKey: String, gameCode: String, bytes: ByteArray,
            val file: Gen4SaveFile, val game: Gen4GameData, icons: MonIconLoader?,
        ) : Ready(path, stateKey, gameCode, bytes, icons) {
            override val gen = IosSaveGen.GEN4
            override fun editor(): Gen4SaveEditor = Gen4SaveEditor(file, game)
            override fun reparse(editedBytes: ByteArray): MonSaveEditor? =
                (Gen4SaveFile.parse(editedBytes) as? Gen4SaveFile.Parsed.Ok)
                    ?.takeIf { it.save.layout == game.layout }
                    ?.let { Gen4SaveEditor(it.save, game) }
        }

        class Gen5(
            path: Path, stateKey: String, gameCode: String, bytes: ByteArray,
            val file: Gen5SaveFile, val game: Gen5GameData, icons: MonIconLoader?,
        ) : Ready(path, stateKey, gameCode, bytes, icons) {
            override val gen = IosSaveGen.GEN5
            override fun editor(): Gen5SaveEditor = Gen5SaveEditor(file, game)
            override fun reparse(editedBytes: ByteArray): MonSaveEditor? =
                (Gen5SaveFile.parse(editedBytes) as? Gen5SaveFile.Parsed.Ok)
                    ?.takeIf { it.save.layout == game.layout }
                    ?.let { Gen5SaveEditor(it.save, game) }
        }
    }

    class Failed(val message: String) : IosSaveFile
}

internal fun expectedGen4Layout(reader: RomIdentityReader): Gen4Layout? {
    if (!reader.isNds()) return null
    val code = reader.ndsGameCode() ?: return null
    return when {
        code.take(3) in setOf("IPK", "IPG") -> Gen4Layout.HGSS
        reader.ndsPlatinumSave() -> Gen4Layout.PLATINUM
        com.pokedaisy.app.companion.data.DsPorts.isDiamondPearl(code) -> Gen4Layout.DP
        else -> null
    }
}

internal fun expectedGen5Layout(reader: RomIdentityReader): Gen5Layout? {
    if (!reader.isNds()) return null
    val code = reader.ndsGameCode() ?: return null
    return when (code.take(3)) {
        "IRB", "IRA" -> Gen5Layout.BW
        "IRE", "IRD" -> Gen5Layout.B2W2
        else -> null
    }
}

/**
 * Matches Android SaveFileEdits.isDsEditable: HeartGold / SoulSilver in any language (IPK / IPG),
 * every Platinum the app plays (including Renegade Platinum), and the Diamond / Pearl carts it plays.
 */
internal fun isIosGen4Editable(rom: Path, reader: RomIdentityReader = RomIdentityReader.forPath(rom)): Boolean =
    expectedGen4Layout(reader) != null

/** Matches Android SaveFileEdits.isGen5: Black / White and Black 2 / White 2 in any language. */
internal fun isIosGen5Editable(rom: Path, reader: RomIdentityReader = RomIdentityReader.forPath(rom)): Boolean =
    expectedGen5Layout(reader) != null

/** Black / White (not their sequels): what Memory Link reads from. */
internal fun isIosBlackWhite(path: String): Boolean = expectedGen5Layout(RomIdentityReader.forPath(path.toPath())) == Gen5Layout.BW

/** The Game Boy cart whose save this ROM keeps (Red to Crystal, the Western carts by their SHA-1), or null. */
internal fun iosGameBoyCart(reader: RomIdentityReader): GbCart? =
    if (GbSaves.enabled && reader.isGameBoy()) GbSaves.cartFor(reader.sha1()) else null

internal fun iosSaveGen(path: String): IosSaveGen? {
    val rom = path.toPath()
    return iosSaveGen(rom, RomIdentityReader.forPath(rom))
}

private fun iosSaveGen(rom: Path, reader: RomIdentityReader): IosSaveGen? = when {
    expectedGen4Layout(reader) != null -> IosSaveGen.GEN4
    expectedGen5Layout(reader) != null -> IosSaveGen.GEN5
    reader.isGameBoy() -> IosSaveGen.GAME_BOY.takeIf { iosGameBoyCart(reader) != null }
    Gen3SaveReader.formatFor(reader) { rom.length } != null -> IosSaveGen.GEN3
    else -> null
}

/** Whether a DS or Game Boy ROM in the library context menu should offer SAVE EDITOR (GBA games always do, matching Android). */
internal fun isIosSaveMenuEligible(path: String): Boolean {
    val rom = path.toPath()
    val reader = RomIdentityReader.forPath(rom)
    return isIosGen4Editable(rom, reader) || isIosGen5Editable(rom, reader) || iosGameBoyCart(reader) != null
}

/**
 * Verifies that [battery] actually parses as a save matching [rom]'s generation and layout.
 * Used before deduplicating by battery path so same-basename ROMs (e.g. `Game.gba` and `Game.nds`
 * sharing `Game.sav`) resolve to the ROM that matches the save file instead of dropping the winner.
 */
private fun batteryMatchesRom(rom: Path, reader: RomIdentityReader, gen: IosSaveGen, battery: Path): Boolean {
    if (!battery.isFile) return false
    val size = battery.length
    if (size <= 0L || size > GameSaves.MAX_BYTES.toLong()) return false
    return when (gen) {
        IosSaveGen.GAME_BOY -> {
            val cart = iosGameBoyCart(reader) ?: return false
            val bytes = runCatching { battery.readBytes() }.getOrNull() ?: return false
            GbSaveFile.parse(bytes, cart.layout) is GbSaveFile.Parsed.Ok
        }
        IosSaveGen.GEN3 -> {
            val format = Gen3SaveReader.formatFor(reader) { rom.length } ?: return false
            Gen3SaveReader.open(battery, format) is Gen3SaveReader.Result.Ready
        }
        IosSaveGen.GEN4 -> {
            val layout = expectedGen4Layout(reader) ?: return false
            if (size < Gen4SaveFile.SIZE.toLong()) return false
            val bytes = runCatching { battery.readBytes() }.getOrNull() ?: return false
            val parsed = Gen4SaveFile.parse(bytes) as? Gen4SaveFile.Parsed.Ok ?: return false
            parsed.save.layout == layout
        }
        IosSaveGen.GEN5 -> {
            val layout = expectedGen5Layout(reader) ?: return false
            if (size < Gen5Layout.FILE_SIZE.toLong()) return false
            val bytes = runCatching { battery.readBytes() }.getOrNull() ?: return false
            val parsed = Gen5SaveFile.parse(bytes) as? Gen5SaveFile.Parsed.Ok ?: return false
            parsed.save.layout == layout
        }
    }
}

/**
 * Scans [paths] off the UI thread, validating each ROM against its battery save before deduplicating
 * by normalized save path so a same-basename mismatch (e.g. `Game.gba` vs `Game.nds`) never hides
 * the matching ROM. Returns pre-resolved [IosSaveCandidate]s carrying normalized [IosSaveCandidate.savePath].
 */
internal fun scanIosSaveCandidates(
    paths: List<String>,
    gen: IosSaveGen? = null,
    allowed: Set<IosSaveGen>? = null,
    savePathFor: (String) -> String = RomPicker::savePathFor,
): List<IosSaveCandidate> {
    val validated = paths.mapNotNull { path ->
        val rom = path.toPath()
        val reader = RomIdentityReader.forPath(rom)
        val saveGen = iosSaveGen(rom, reader) ?: return@mapNotNull null
        val battery = savePathFor(path).toPath(normalize = true)
        if (!batteryMatchesRom(rom, reader, saveGen, battery)) return@mapNotNull null
        IosSaveCandidate(path, saveGen, battery)
    }.distinctBy { it.savePath }
    return validated.filter { (gen == null || it.gen == gen) && (allowed == null || it.gen in allowed) }
}

internal fun editableIosGames(
    paths: List<String>,
    gen: IosSaveGen? = null,
    allowed: Set<IosSaveGen>? = null,
    savePathFor: (String) -> String = RomPicker::savePathFor,
): List<String> = scanIosSaveCandidates(paths, gen = gen, allowed = allowed, savePathFor = savePathFor).map { it.path }

/**
 * Pure partner filter over pre-scanned [candidates] (safe on Compose thread — performs no file I/O):
 * same-generation partners only, excluding [sourcePath] and any ROM sharing its battery path.
 */
internal fun iosTradePartners(
    candidates: List<IosSaveCandidate>,
    sourcePath: String,
): List<IosSaveCandidate> {
    val source = candidates.firstOrNull { it.path == sourcePath } ?: return emptyList()
    return candidates.filter { it.path != source.path && it.gen == source.gen && it.savePath != source.savePath }
}

/** Same-generation trade partners for [sourcePath] (excluding any game sharing its battery file). */
internal fun iosTradePartners(
    paths: List<String>,
    sourcePath: String,
    sourceGen: IosSaveGen,
    savePathFor: (String) -> String = RomPicker::savePathFor,
): List<String> {
    val candidates = scanIosSaveCandidates(paths, savePathFor = savePathFor)
    val source = candidates.firstOrNull { it.path == sourcePath }
    val sourceSave = source?.savePath ?: savePathFor(sourcePath).toPath(normalize = true)
    return candidates.filter { it.path != sourcePath && it.gen == sourceGen && it.savePath != sourceSave }.map { it.path }
}

/**
 * Other saves that MissingDex can source Pokémon from for [sourceGen], matching Android:
 * Game Boy -> Game Boy (the Time Capsule between the generations); Gen 3 -> Gen 3; Gen 4 -> Gen 3 (Pal Park) + Gen 4; Gen 5 -> Gen 4 (Poké Transfer) + Gen 5.
 */
internal fun iosMissingCandidates(
    paths: List<String>,
    sourcePath: String,
    sourceGen: IosSaveGen,
    savePathFor: (String) -> String = RomPicker::savePathFor,
): List<String> {
    val allowed = when (sourceGen) {
        IosSaveGen.GAME_BOY -> setOf(IosSaveGen.GAME_BOY)
        IosSaveGen.GEN3 -> setOf(IosSaveGen.GEN3)
        IosSaveGen.GEN4 -> setOf(IosSaveGen.GEN3, IosSaveGen.GEN4)
        IosSaveGen.GEN5 -> setOf(IosSaveGen.GEN4, IosSaveGen.GEN5)
    }
    val sourceSave = savePathFor(sourcePath).toPath(normalize = true)
    return scanIosSaveCandidates(paths, allowed = allowed, savePathFor = savePathFor)
        .filter { it.path != sourcePath && it.savePath != sourceSave }
        .map { it.path }
}

internal fun loadIosDsMonIcons(rom: Path): MonIconLoader? {
    val source = runCatching { NdsArt.monIcons(rom) }.getOrNull() ?: return null
    return FormIconLoader { species, egg, form, _ -> source.get(species, egg, form)?.imageBitmap() }
}

/** Unified Game Boy / Gen 3 / Gen 4 / Gen 5 save reader over the raw battery files iOS plays from. Blocking. */
internal fun readIosSave(
    path: String,
    title: String,
    savePathFor: (String) -> String = RomPicker::savePathFor,
    gen4Tables: (Path) -> Gen4GameData? = NdsArt::readSaveTables,
    gen5Tables: (Path) -> Gen5GameData? = NdsArt::readGen5SaveTables,
    recover: () -> Boolean = ::recoverIosSaveTrades,
): IosSaveFile {
    if (!recover()) return IosSaveFile.Failed(iosSaveTradeRecoveryError())
    return runCatching {
        val rom = path.toPath()
        val reader = RomIdentityReader.forPath(rom)
        val battery = savePathFor(path).toPath(normalize = true)
        when {
            isIosGen4Editable(rom, reader) -> readIosGen4Save(rom, reader, battery, title, gen4Tables)
            isIosGen5Editable(rom, reader) -> readIosGen5Save(rom, reader, battery, title, gen5Tables)
            reader.isGameBoy() -> readIosGameBoySave(rom, reader, battery, title)
            else -> readIosGen3SaveInternal(rom, reader, battery)
        }
    }.getOrElse { IosSaveFile.Failed(tr("Can't read the save {0}", title)) }
}

private fun readIosGen3SaveInternal(rom: Path, reader: RomIdentityReader, battery: Path): IosSaveFile {
    val format = Gen3SaveReader.formatFor(reader) { rom.length }
        ?: return IosSaveFile.Failed(tr("The save editor can't read this game's save format."))
    return when (val result = Gen3SaveReader.open(battery, format)) {
        is Gen3SaveReader.Result.Failed -> IosSaveFile.Failed(result.message)
        is Gen3SaveReader.Result.Ready -> {
            val code = reader.gameCode().orEmpty()
            val icons = RomMonIcons.forRom(rom, reader.sha1(), code, reader.revision())?.let { source ->
                MonIconLoader { species, egg -> source.get(if (egg) SPECIES_EGG else species)?.imageBitmap() }
            }
            IosSaveFile.Ready.Gen3(battery, StateFiles.romKey(rom), code, result, icons)
        }
    }
}

private fun readIosGameBoySave(rom: Path, reader: RomIdentityReader, battery: Path, title: String): IosSaveFile {
    val cart = iosGameBoyCart(reader)
        ?: return IosSaveFile.Failed(tr("The save editor can't read this game's save format."))
    if (!battery.isFile) return IosSaveFile.Failed(tr("No save yet - save once in the game first."))
    val bytes = runCatching { battery.readBytes() }.getOrNull()
        ?: return IosSaveFile.Failed(tr("Can't read the save {0}", title))
    val cartBytes = runCatching { rom.readBytes() }.getOrNull()
        ?: return IosSaveFile.Failed(tr("Can't read the game {0}", title))
    return when (val opened = GbSaves.open(cart, cartBytes, bytes)) {
        is GbSaves.Result.Failed -> IosSaveFile.Failed(opened.reason)
        is GbSaves.Result.Ready -> IosSaveFile.Ready.GameBoy(battery, StateFiles.romKey(rom), bytes, opened.editor,
            GbMonArt(cart, reader.sha1().orEmpty(), cartBytes))
    }
}

private fun readIosGen4Save(
    rom: Path, reader: RomIdentityReader, battery: Path, title: String,
    gen4Tables: (Path) -> Gen4GameData?,
): IosSaveFile {
    if (!battery.isFile) return IosSaveFile.Failed(tr("No save yet - save once in the game first."))
    val bytes = runCatching { battery.readBytes() }.getOrNull()
        ?: return IosSaveFile.Failed(tr("Can't read the save {0}", title))
    val game = runCatching { gen4Tables(rom) }.getOrNull()
        ?: return IosSaveFile.Failed(tr("The save editor can't read this game's save format."))
    return when (val parsed = Gen4SaveFile.parse(bytes)) {
        is Gen4SaveFile.Parsed.Failed -> IosSaveFile.Failed(parsed.reason)
        is Gen4SaveFile.Parsed.Ok -> {
            val why = if (parsed.save.layout != game.layout) "it's a ${parsed.save.layout.label} save"
                else Gen4SaveData(game, parsed.save.general, parsed.save.pc, parsed.save.layout).mismatch()
            if (why != null) {
                IosSaveFile.Failed(tr("This save doesn't look like a {0} save ({1}), so it's left alone.", game.layout.label, why))
            } else {
                val code = reader.ndsGameCode().orEmpty()
                IosSaveFile.Ready.Gen4(battery, StateFiles.romKey(rom), code, bytes, parsed.save, game, loadIosDsMonIcons(rom))
            }
        }
    }
}

private fun readIosGen5Save(
    rom: Path, reader: RomIdentityReader, battery: Path, title: String,
    gen5Tables: (Path) -> Gen5GameData?,
): IosSaveFile {
    if (!battery.isFile) return IosSaveFile.Failed(tr("No save yet - save once in the game first."))
    val bytes = runCatching { battery.readBytes() }.getOrNull()
        ?: return IosSaveFile.Failed(tr("Can't read the save {0}", title))
    val game = runCatching { gen5Tables(rom) }.getOrNull()
        ?: return IosSaveFile.Failed(tr("The save editor can't read this game's save format."))
    return when (val parsed = Gen5SaveFile.parse(bytes)) {
        is Gen5SaveFile.Parsed.Failed -> IosSaveFile.Failed(parsed.reason)
        is Gen5SaveFile.Parsed.Ok -> {
            if (parsed.save.layout != game.layout) {
                return IosSaveFile.Failed(tr("This save doesn't look like a {0} save ({1}), so it's left alone.", game.layout.label, parsed.save.layout.label))
            }
            val why = Gen5SaveData(game, parsed.save.data).mismatch()
            if (why != null) {
                IosSaveFile.Failed(tr("This save doesn't look like a {0} save ({1}), so it's left alone.", game.layout.label, why))
            } else {
                val code = reader.ndsGameCode().orEmpty()
                IosSaveFile.Ready.Gen5(battery, StateFiles.romKey(rom), code, bytes, parsed.save, game, loadIosDsMonIcons(rom))
            }
        }
    }
}
