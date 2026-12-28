package com.pokedaisy.app.companion.data

/**
 * SAVE GAME: the game's own save (not a save state) from the QUICK MENU or HOME, on the original GBA and Game Boy games and
 * on the GBA hacks that keep the original save special.
 *
 * GBA: the `SaveGame` special the games' own save clerks run (`lockall; special SaveGame; waitstate; releaseall; end`,
 * Pc.kt's way in), so the game shows its own save window and messages. The app only presses A through them, and only
 * while the script holds the field ([lockFlag]): a press past the unlock would talk to whoever stands in front.
 * VAR_RESULT then says whether it saved.
 *
 * Ruby / Sapphire's "there is a different game file" question starts on YES (Emerald's and FireRed's on NO): the A presses
 * would overwrite another player's save. So the save file's trainer has to be the one playing ([gen3SaveIsOf]) before
 * anything starts.
 *
 * Hacks (2026-12-25): the special is found by its code's shape near the PC's in gSpecials ([saveSpecial]), never by an
 * address, and the save file is read by what every Gen 3 save shares: the section footers, whichever signature they carry.
 * linux/game_save.c is the same in C: keep them in step.
 *
 * Game Boy: SaveGameData itself, called from the overworld loop ([GbField.saveGame]), with nothing on the screen.
 *
 * Checked headless 2026-12-24 on FireRed, LeafGreen, Ruby, Sapphire, Emerald, Red, Yellow, Gold and Crystal: saved,
 * restarted from the file, and the player walks on afterwards.
 */
enum class GameSaveResult {
    /** Saved, with nothing on the game's screen to say so. */
    SAVED,
    /** Saved, and the game said so itself. */
    SHOWN,
    NOT_NOW, IN_BATTLE,
    /** A place the game's own menu has no SAVE in. */
    NOT_HERE,
    /** No save of this player's to save over: their first save is the game's own. */
    OTHER_SAVE,
    NO_BACKUP, FAILED,
}

/** The GBA games' save, found in the running ROM by [gen3GameSave]. */
class Gen3GameSave internal constructor(
    private val pc: PcFns,
    private val varGet: Long,
    /** sLockFieldControls: 1 while a script holds the field. Read as RAM, so it's safe in the middle of a flash write. */
    private val lockFlag: Long,
    private val special: Int,
    private val fireRed: Boolean,
) {
    fun locked(g: GameCalls): Boolean = g.read(lockFlag, 1)[0].toInt() != 0

    /** Starts the game's save, [saveFile] being the save as it is on disk; null = started. Emu thread. */
    fun start(cfg: NativeConfig, saveFile: ByteArray, g: GameCalls): GameSaveResult? {
        if (locked(g)) return GameSaveResult.NOT_NOW
        fun block(ptr: Long) = (if (cfg.staticSaveBlocks) ptr else u32le(g.read(ptr, 4), 0)).takeIf { it in 0x02000000L until 0x02040000L }
        val block1 = block(cfg.saveBlock1Ptr) ?: return GameSaveResult.FAILED
        val block2 = block(cfg.saveBlock2Ptr) ?: return GameSaveResult.FAILED
        val map = g.read(block1 + MAP, 2)
        if (originalMaps(fireRed) && gen3NoSaveMap(fireRed, map[0].toInt() and 0xFF, map[1].toInt() and 0xFF)) return GameSaveResult.NOT_HERE
        if (inSafariZone(cfg, block1, g)) return GameSaveResult.NOT_HERE
        if (!gen3SaveIsOf(saveFile, g.read(block2 + TRAINER_ID, 4))) return GameSaveResult.OTHER_SAVE
        val script = byteArrayOf(0x69, 0x25, special.toByte(), (special shr 8).toByte(), 0x27, 0x6B, 0x02)
        if (pc.requireFreeScratch) {
            val there = g.read(pc.script, script.size)
            // Free, or this app's own last script (the PC's differs in the special only).
            if (there.any { it != 0.toByte() } && !(there[0] == script[0] && there[1] == script[1] &&
                    there.copyOfRange(4, 7).contentEquals(script.copyOfRange(4, 7)))) return GameSaveResult.NOT_NOW
        }
        if (!g.write(pc.script, script) || g.call(pc.setupScript, pc.script.toInt()) < 0L) return GameSaveResult.FAILED
        return null
    }

    /** After the script let the field go: whether the game saved (VAR_RESULT; 0 = the player said NO, or it failed).
     *  Where VarGet isn't mapped, true: the game's own window said how it went. */
    fun saved(g: GameCalls): Boolean = varGet == 0L || g.call(varGet, VAR_RESULT) > 0L

    /** FLAG_SYS_SAFARI_MODE, by its distance from FLAG_SYS_POKEDEX_GET (a hack with more flags moves both). */
    private fun inSafariZone(cfg: NativeConfig, block1: Long, g: GameCalls): Boolean {
        val card = cfg.trainerCard ?: return false
        val flag = card.pokedexFlag + if (fireRed) -0x29 else 0x2B
        return g.read(block1 + card.flagsOff + flag / 8, 1)[0].toInt() shr (flag % 8) and 1 != 0
    }

    private companion object {
        const val MAP = 4L              // SaveBlock1.location: mapGroup, mapNum
        const val TRAINER_ID = GEN3_TRAINER_ID.toLong()
        const val VAR_RESULT = 0x800D
    }
}

private const val GEN3_TRAINER_ID = 0xA      // SaveBlock2.playerTrainerId
private const val GEN3_SECTOR = 0x1000
private const val GEN3_SECTIONS = 14   // what every one of these saves has at least

/**
 * Whether the save the game would load from [file] is the player's of [id] (playerTrainerId): the newest whole one's
 * SaveBlock2 (section 0). A save is the sections of one signature and one count, in whatever order: the hacks' have 14 to
 * 28 of them and signatures of their own (Unbound, GS Chronicles, SoulGold 1.2.1). Two of one count (Journey's own second
 * copy): either. The number is 0xA into SaveBlock2, a few bytes later where the game packs its save (Monomyth). The
 * originals' two slots of 14 are read first: what's past them can be an older game's leftovers that fit a slot's own.
 */
fun gen3SaveIsOf(file: ByteArray, id: ByteArray): Boolean = gen3NewestIs(file, id, slots = true) ?: gen3NewestIs(file, id, slots = false) ?: false

/** [slots]: only the originals' two slots, each on its own, and null when neither has every checksum right. */
private fun gen3NewestIs(file: ByteArray, id: ByteArray, slots: Boolean): Boolean? {
    class Section(val at: Int) {
        val number = u16le(file, at + 0xFF4) and 0x7FFF   // Platinum Emerald sets the top bit
        val signature = u32le(file, at + 0xFF8)
        val count = u32le(file, at + 0xFFC)
        val slot = if (slots) at / GEN3_SECTOR / GEN3_SECTIONS else 0
    }
    val sections = (0 until minOf(file.size / GEN3_SECTOR, if (slots) 2 * GEN3_SECTIONS else 32)).map { Section(it * GEN3_SECTOR) }.filter { it.signature != 0L && it.signature != 0xFFFFFFFFL }
    var newest: Section? = null
    var newestWhole = false
    var theirs = false
    fun holds(s: Section) = (GEN3_TRAINER_ID..0x14 step 2).any { o -> id.indices.all { file[s.at + o + it] == id[it] } }
    for (first in sections.filter { it.number == 0 && sectionWhole(file, it.at) }) {
        val save = sections.filter { it.signature == first.signature && it.count == first.count && it.slot == first.slot && it.number < GEN3_SECTIONS }
        if (save.map { it.number }.toSet().size != GEN3_SECTIONS) continue
        val whole = save.filter { sectionWhole(file, it.at) }.map { it.number }.toSet().size == GEN3_SECTIONS
        // One whose checksums all hold first, then the games' own rule, the counter's wrap included: 0 is newer than FFFFFFFF.
        val before = newest
        val newer = if (before == null) 1 else (first.count - before.count).toInt()
        if (before == null || whole && !newestWhole || whole == newestWhole && newer > 0) {
            newest = first
            newestWhole = whole
            theirs = holds(first)
        } else if (whole == newestWhole && newer == 0) theirs = theirs || holds(first)
    }
    return theirs.takeIf { newestWhole || !slots }
}

/** A section's checksum: its words summed, the halves added. How many are summed differs by section and by hack, so any
 *  length that gives the stored one will do. */
private fun sectionWhole(b: ByteArray, at: Int): Boolean {
    val want = u16le(b, at + 0xFF6)
    var sum = 0
    for (o in 0 until 0xFF4 step 4) {
        sum += u32le(b, at + o).toInt()
        if ((sum ushr 16) + sum and 0xFFFF == want) return true
    }
    return false
}

/** Whether [gen3NoSaveMap]'s maps are the running game's: the originals, and the hacks that keep their world. */
private fun originalMaps(fireRed: Boolean): Boolean = when (activeGame) {
    GameKind.GLAZED, GameKind.SOULGOLD, GameKind.HEART_AND_SOUL, GameKind.LAZARUS, GameKind.MARIOMON, GameKind.DREAMSTONE -> false
    GameKind.FIRERED -> runningFireRedHack == null || runningLetsGo || activeNativeConfig === NATIVE_ROCKET_EDITION
    // Light Platinum and the other Ruby / Sapphire hacks have worlds of their own.
    else -> !fireRed && !(romGameCode?.startsWith("AX") == true && runningEmeraldHack != null)
}

/** Where the games' START menu has no SAVE: link rooms, the Union Room, the Safari Zone, the Battle Pyramid and Pike. */
internal fun gen3NoSaveMap(fireRed: Boolean, group: Int, num: Int): Boolean = if (fireRed) when (group) {
    0 -> num in 0..4
    1 -> num in 63..71
    else -> false
} else when (group) {
    25 -> num in 24..27 || num in 44..60
    26 -> num in 0..3 || num in 11..13 || num == 15 || num in 26..27 || num in 35..39
    else -> false
}

/**
 * [code]'s (the cart's four letters) save on the running ROM, or null: a Japanese cart (its saves aren't read, so whose
 * save it is can't be told), a hack whose save isn't the original special, or code that isn't where it should be.
 */
fun gen3GameSave(code: String?, fns: FieldItemFns, read: (addr: Long, len: Int) -> ByteArray): Gen3GameSave? {
    if (code == null || code.length < 4 || code[3] == 'J') return null
    val pc = fns.pc?.takeIf { it.nativeMenu == null } ?: return null
    return runCatching {
        if (!fieldItemCodeMatches(fns, read) || !pcCodeMatches(pc, read)) return null
        // SaveGame is 33 past the PC's in gSpecials in the original games and most hacks; a few moved it a little.
        val special = SAVE_AFTER_PC.map { pc.special + it }.filter { n ->
            val fn = u32le(read(pc.specials + 4L * n, 4), 0)
            fn and 1L != 0L && fn in 0x08000000L until 0x0A000000L && saveSpecial(read(fn - 1, 40))
        }.singleOrNull() ?: return null
        Gen3GameSave(pc, fns.varGet, lockFlag(fns, pc, read) ?: return null, special, code.startsWith("BPR") || code.startsWith("BPG"))
    }.getOrNull()
}

private val SAVE_AFTER_PC = 20..40

/**
 * SaveGame / Field_AskSaveTheGame: the save dialog set up, then `CreateTask(Task_SaveDialog, 0x50)` and nothing after it.
 * FireRed's sets up its help text first; the newer compilers' fold the setting up in, straight on to CreateTask.
 */
internal fun saveSpecial(b: ByteArray): Boolean {
    fun op(i: Int) = u16le(b, 2 * i)
    fun bl(i: Int) = op(i) and 0xF800 == 0xF000 && op(i + 1) and 0xF800 == 0xF800
    if (op(0) != 0xB500 || !bl(1)) return false
    var i = 3
    if (op(i) == 0x200C) {
        if (!bl(i + 1) || !bl(i + 3)) return false
        i += 5
    }
    var priority = false
    while (i < 14 && !bl(i)) {
        val op = op(i++)
        // Nothing but ldr =, movs, str and strb on the way.
        if (op == 0x2150) priority = true else if (op and 0xF800 !in setOf(0x4800, 0x2000, 0x6000, 0x7000)) return false
    }
    return priority && i < 14 && op(i + 2) == 0xBC01 && op(i + 3) == 0x4700
}

/** The byte `ldr rN, =flag; ldrb r0, [rN, #i]; bx lr` reads. */
private fun lockFlag(fns: FieldItemFns, pc: PcFns, read: (Long, Int) -> ByteArray): Long? {
    if (pc.fieldLockFlag != 0L) return pc.fieldLockFlag
    val fn = fns.fieldControlsLocked and 1L.inv()
    if (fn == 0L) return null
    val b = read(fn, 6)
    val load = u16le(b, 0)
    val byte = u16le(b, 2)
    if (load and 0xF800 != 0x4800 || byte and 0xF807 != 0x7800 || u16le(b, 4) != 0x4770 || load shr 8 and 7 != byte shr 3 and 7) return null
    val flag = u32le(read(((fn + 4) and 3L.inv()) + 4L * (load and 0xFF), 4), 0) + (byte shr 6 and 31)
    return flag.takeIf { it in 0x02000000L until 0x02040000L || it in 0x03000000L until 0x03008000L }
}

/** A Game Boy game's own save, called from its overworld loop: nothing shows on the game's screen. */
interface GbGameSave {
    /** Whether the code is in this cart. */
    fun matches(rom: (Long, Int) -> ByteArray?): Boolean
    /** Standing free on the field. Refused with no save, or another player's, on the cart. */
    fun save(g: GameCalls): GameSaveResult
}

private const val GB_BANK = 0x4000

private fun codeAt(rom: (Long, Int) -> ByteArray?, sig: Pair<Long, String>): Boolean {
    val want = sig.second.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    return rom(sig.first, want.size)?.contentEquals(want) == true
}

/**
 * Gen 1: SaveGameData, what the START menu's SAVE runs once its questions are answered. [at]: OverworldLoopLessDelay past
 * its wait; [playerId]: wPlayerID, whose copy in the save (sMainData) says whose save it is.
 */
class Gen1GameSave(private val at: Int, private val bankswitch: Int, partyCount: Long, private val playerId: Long) : GbGameSave {
    // A605 in the original carts; a game that keeps more before it (Yellow Legacy's bag) has it that much further on.
    private val savedId = cartRam(1, 0xA605 + (playerId - partyCount - 0x1F6).toInt())

    /**
     * SaveGameData (bank 0x1C): `ld a, 2; ld [wSaveFileStatus], a; call SaveMainData; call SaveCurrentBoxData; jp
     * SavePartyAndDexData`, the only code of that shape in its bank. Found in the cart, as each language and hack has it
     * elsewhere; null if it isn't there exactly once.
     */
    fun saveGameData(rom: (Long, Int) -> ByteArray?): Int? {
        val bank = rom(SAVE_BANK * GB_BANK.toLong(), GB_BANK) ?: return null
        fun op(o: Int, v: Int) = (bank[o].toInt() and 0xFF) == v
        val found = (0..bank.size - 14).filter { o ->
            op(o, 0x3E) && op(o + 1, 2) && op(o + 2, 0xEA) && op(o + 5, 0xCD) && op(o + 8, 0xCD) && op(o + 11, 0xC3)
        }
        return found.singleOrNull()?.let { GB_BANK + it }
    }

    /** Bankswitch's closing `ret`: a call that does nothing. */
    private fun ret(rom: (Long, Int) -> ByteArray?): Int? =
        rom(bankswitch.toLong(), 0x20)?.indexOfFirst { it == 0xC9.toByte() }?.takeIf { it >= 0 }?.let { bankswitch + it }

    override fun matches(rom: (Long, Int) -> ByteArray?) = saveGameData(rom) != null && ret(rom) != null

    override fun save(g: GameCalls): GameSaveResult {
        val fn = saveGameData(g::rom) ?: return GameSaveResult.FAILED
        val ret = ret(g::rom) ?: return GameSaveResult.FAILED
        fun mine() = g.read(playerId, 2).contentEquals(g.read(savedId, 2))
        if (!mine()) return GameSaveResult.OTHER_SAVE
        if (!g.gbCallAt(at, bankswitch, 0, SAVE_BANK, fn)) return GameSaveResult.NOT_NOW
        val back = (0 until SETTLE_TRIES).any { g.gbCallAt(at, ret, 0, 0, 0) }
        return if (back && mine()) GameSaveResult.SAVED else GameSaveResult.FAILED
    }

    private companion object {
        const val SAVE_BANK = 0x1C
        /** The save and its sound take about a second: the loop comes by again only then. */
        const val SETTLE_TRIES = 160
    }
}

/**
 * Gen 2: SaveGameData (bank 5) at [saveGameData]. [at]: HandleMap, (bank << 16) | address; [code]: cart offsets and the
 * bytes there, SaveGameData's among them.
 */
class Gen2GameSave(
    private val at: Int,
    val saveGameData: Int,
    private val playerId: Long,
    private val savedPlayerId: Long = cartRam(1, 0xA009),
    private val saveCheck: Long = cartRam(1, 0xA008),
    private val code: List<Pair<Long, String>>,
) : GbGameSave {
    override fun matches(rom: (Long, Int) -> ByteArray?) = code.all { codeAt(rom, it) }

    override fun save(g: GameCalls): GameSaveResult {
        fun mine() = g.read(saveCheck, 1)[0].toInt() == SAVE_CHECK_VALUE && g.read(playerId, 2).contentEquals(g.read(savedPlayerId, 2))
        if (!mine()) return GameSaveResult.OTHER_SAVE
        if (!g.gbCallAt(at, FARCALL, SAVE_BANK, 0, saveGameData)) return GameSaveResult.NOT_NOW
        val back = (0 until SETTLE_TRIES).any { g.gbCallAt(at, SETTLE, 0, 0, 0) }
        return if (back && mine()) GameSaveResult.SAVED else GameSaveResult.FAILED
    }

    private companion object {
        const val FARCALL = 0x0008   // FarCall_hl: a = bank, hl = address
        const val SETTLE = 0x0015    // rst $10's (Bankswitch's) closing `ret`
        const val SAVE_BANK = 5
        const val SAVE_CHECK_VALUE = 99
        const val SETTLE_TRIES = 40
    }
}

/** Crystal Legacy v1.3.1: the second of the two saves in the bank, the one that marks the game as saved. */
val GAME_SAVE_CRYSTAL_LEGACY = Gen2GameSave(
    at = 0x256773,
    saveGameData = 0x4A7A,
    playerId = wramx(1, 0xD486),
    code = listOf(
        0x25 * 0x4000L + (0x6773 - 0x4000) to "cdb067cdc1673e2521677ecf",   // HandleMap
        0x05 * 0x4000L + (0x4A7A - 0x4000) to "3e01eacdcf3e05215640cf",
    ),
)

/** Ambrosia v3.2.0 to v3.2.2: the same places in all three. */
val GAME_SAVE_AMBROSIA = Gen2GameSave(
    at = 0x254F61,
    saveGameData = 0x4BB1,
    playerId = wramx(1, 0xD486),
    code = listOf(
        0x25 * 0x4000L + (0x4F61 - 0x4000) to "cda54fcdbf4fcd0e67",         // HandleMap
        0x05 * 0x4000L + (0x4BB1 - 0x4000) to "3e01eacdcf3e05215040cfcd7a4d",
    ),
)
