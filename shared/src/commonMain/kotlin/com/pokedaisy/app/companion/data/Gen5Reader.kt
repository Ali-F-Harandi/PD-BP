package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

// Nintendo DS, Gen 5 (Black first): the companion's reads of the game's main RAM. There is no pret decomp for Gen 5, so
// every address here came from headless captures of the retail cart (native-capture/nds_dump: dumps of the field, a text
// box, the X menu, the party screen and a Battle Subway battle, diffed) and the cart's own files. The game keeps its whole
// save image (the save file's first copy, block for block: Black's 0x24000 bytes, Black 2's 0x26000) in one heap block
// and plays from it: the
// party, the bag, money, the Pokédex and the event flags change there as they change in the game. Its pointer is
// save_control.c's static SaveControl -> its backup system -> the image.

/** Where one Gen 5 game keeps what the companion reads. Offsets into the save image are the save file's own. */
data class Gen5Config(
    /** save_control.c's SaveControl pointer (static); the backup system at [offBackupSystem], the image at [offImage]. */
    val saveControlPtr: Long,
    val offBackupSystem: Int = 0x10,
    val offImage: Int = 0x34,
    /** The save image's size (the save file's first copy): Black / White's 0x24000, Black 2 / White 2's 0x26000. */
    val imageSize: Int = 0x24000,
    /** Party { capacity, count, Pokemon[6] } (0xDC bytes each: Gen 4's struct and encryption). */
    val partyOff: Int = 0x18E00,
    /** The trainer block: name (UTF-16) +4, TID / SID +0x14, language +0x1E, version +0x1F, gender +0x21, play time +0x24. */
    val trainerOff: Int = 0x19400,
    /** The bag: [pocketSizes] slots of { u16 item, u16 quantity }, plain, pocket after pocket. */
    val bagOff: Int = 0x18400,
    val pocketSizes: IntArray = intArrayOf(310, 83, 109, 48, 64),
    /** The companion's pocket for each of the bag's (items, key items, TMs / HMs, medicine, berries). */
    val savePockets: IntArray = intArrayOf(POCKET_ITEMS, POCKET_KEY_ITEMS, POCKET_TM_HM, POCKET_MEDICINE, POCKET_BERRIES),
    /** Money (u32) and the badges (a byte, bit n = badge n) in the misc block. */
    val moneyOff: Int = 0x21200,
    val badgesOff: Int = 0x21204,
    /** The save's Location { u32 type, u16 zone, s16 exit, u16 dir, ..., fx32 x / y / z }: where the last warp left the
     * player (the live zone is the GameData's: [gameSystemPtr]). */
    val locationOff: Int = 0x19500,
    /** The static GameSystem pointer; its GameData at [offGameData], whose player record has the zone (u16) at
     * [offZone] and the position (fx32 x / y / z) after it - live, as the player walks. 0 = the save's Location only. */
    val gameSystemPtr: Long = 0,
    val offGameData: Int = 0x1C,
    val offZone: Int = 0x114,
    /** The Pokédex: magic BEEFCAFE, caught bits at +8, seen in four sets of the same size (male, female, the shiny two). */
    val pokedexOff: Int = 0x21600,
    val pokedexTables: PokedexTables? = null,
    /** The event work: [numVars] u16 vars from VAR 0x4000, then the flags. */
    val varsFlagsOff: Int = 0x20100,
    val numVars: Int = 0x13E,
    val numFlags: Int = 0xB60,
    /** The steps a Repel has left (a byte the field counts down a step at a time), or null when not mapped. */
    val repelStepsOff: Int? = null,
    /** The key items registered to Y, in the misc block: a list of bytes, each an index into the game's list of items that
     * can be registered ([GEN5_REGISTER_INDEX]), [registerNone] after the last; null when not mapped. */
    val registerOff: Int? = null,
    val registerNone: Int = 0x19,
    /** Each zone's place name (the zone header's place-name line) - the English one; [placeName] reads the cart's own. */
    val zonePlaces: Map<Int, String>,
    val zonePlaceIds: Map<Int, Int> = emptyMap(),
    val battle: Gen5Battle? = null,
    /** A form's own species id ([BoundlessBlack2.formSpecies]: its picture, types, stats and moves are that id's) from a
     * record's species and form; null = this game's forms read as their species. */
    val formSpecies: ((species: Int, form: Int) -> Int)? = null,
    /** The highest species id a party / battle record may hold (a hack's added species past retail's 649). */
    val maxSpecies: Int = 649,
    /** The species the save's own Pokédex block has bits for ([pokedexOff]). */
    val pokedexSpecies: Int = 649,
    /** The Town Map ([townMapPlacesBlack]) and each zone's place on it ([townMapZonesBlack]); empty = none. */
    val townMapPlaces: List<Gen5TownMapPlace> = emptyList(),
    val townMapZones: IntArray? = null,
    /** The Liberty Pass (its island shows on the Town Map once the bag holds it); 0 = none. */
    val libertyPass: Int = 0,
    /** The Town Map's arrival flags: [Telemetry.townsVisited]'s bit n is flag [firstArrival] + n, for [arrivalCount]
     * bits (Black's 2480 .. 2511; the sequels' run from 2469 to Victory Road's 2530). */
    val firstArrival: Int = GEN5_FIRST_ARRIVAL,
    val arrivalCount: Int = 32,
    /** The regional dex's species (the reader's National Dex check: anything seen outside it); null = Black's Unova
     * Dex, VICTINI .. GENESECT (494-649). */
    val regionalDex: IntArray? = null,
    /** A hack's Pokédex for the species it added, apart from the save's own ([Gen5ExtraDex]); null = none. */
    val extraDex: Gen5ExtraDex? = null,
    /** A hack's flags past the save's [numFlags], kept in RAM of its own ([Gen5FlagBank]). */
    val flagBanks: List<Gen5FlagBank> = emptyList(),
)

/** Flags [first] .. [last] of a hack's, a bit each from [addr] (flag [first]'s byte, its bit [first] and 7 on, as the save's). */
class Gen5FlagBank(val first: Int, val last: Int, val addr: Long)

/** Whether [flag] past the save's flags is set in [cfg]'s [Gen5Config.flagBanks]; null when no bank holds it. */
fun gen5BankFlag(r: (Long, Int) -> ByteArray, cfg: Gen5Config, flag: Int): Boolean? {
    val bank = cfg.flagBanks.firstOrNull { flag in it.first..it.last } ?: return null
    val b = r(bank.addr + (flag - bank.first) / 8, 1).getOrNull(0) ?: return null
    return (b.toInt() shr (flag and 7)) and 1 != 0
}

/**
 * A Pokédex a hack keeps for the species it added (Boundless Black 2's "B2DEXEXT", a static buffer of its added code,
 * saved in the second half of its 1 MB save): [magic] at [header], then from [data] the save's own sets in its order -
 * caught, the four seen (male, female and their shiny ones), the four shown - each [setBytes] long, bit n species id n
 * (not n - 1: the hack's own get / set, 0x022029C8 / 0x022029D8). [national] gives each of [species] its Dex number.
 */
class Gen5ExtraDex(
    val header: Long, val magic: String, val data: Long, val setBytes: Int, val species: IntRange,
    val national: (Int) -> Int,
)

/**
 * One of a Gen 5 Town Map's places (a/0/8/6's records): [zone], its [place] (the place names' line), its point on the
 * map ([x], [y]: the touch screen's pixels, where the game centres its sprites), its [kind] (0 a town, 1 a route, 2 a
 * place, 3 Victory Road, 4 Liberty Garden, 5 Unity Tower) and its arrival flag ([flag], -1 none).
 */
data class Gen5TownMapPlace(
    val zone: Int, val place: Int, val x: Int, val y: Int, val kind: Int, val flag: Int,
    /** Black 2 / White 2: what shows the place (its +0x20: a flag, 0xF00n one of the game's own checks); -1 always. */
    val shownBy: Int = -1,
)

/** The Town Map's first arrival flag: [Telemetry.townsVisited]'s bit n is flag 2480 + n, as on Platinum. */
const val GEN5_FIRST_ARRIVAL = 2480

/** Black 2 / White 2's first arrival flag (Pokéstar Studios'; Nuvema Town's is 2472, Victory Road's 2530). */
const val GEN5_BW2_FIRST_ARRIVAL = 2469

/** [Telemetry.townsVisited]'s bits past the sequels' arrival flags (62 of them): the flags that show a Town Map place the
 * story reveals (`Gen5TownMapPlace.shownBy` under 0xF000: N's Castle's 0x99F, the Abyssal Ruins' 0x9A0), in that order. */
const val GEN5_BW2_SHOWN_BIT = 62

/** The flags [GEN5_BW2_SHOWN_BIT] and on stand for, from [places]. */
fun gen5ShownFlags(places: List<Gen5TownMapPlace>): List<Int> =
    places.map { it.shownBy }.filter { it in 0 until 0xF000 }.distinct().sorted()

/** [Telemetry.townsVisited]'s bit for the Liberty Pass in the bag (Liberty Garden's island on the Town Map). */
const val GEN5_LIBERTY_PASS_BIT = 40

/** The Town Map's grid: [GEN5_TOWN_MAP_TILE] pixels a cell, the map 256 x 168 pixels. */
const val GEN5_TOWN_MAP_TILE = 8

/**
 * A battle, from the game system: GameSystem -> its proc system -> the running proc, the battle's when its overlay is
 * [battleOverlay]; the proc's work is the battle's main module.
 */
data class Gen5Battle(
    /** The static pointer to the GameSystem (procsys.c's work, which also holds the GameData and the field map). */
    val gameSystemPtr: Long,
    val offProcSys: Int = 0x08,
    val offCurrentProc: Int = 0x08,
    /** The proc's overlay id; [battleOverlay] the battle's (21 is the field's, 91 the party list's). */
    val offProcOverlay: Int = 0x04,
    val battleOverlay: Int = 93,
    /** The proc's param (the battle setup) and work (the main module). */
    val offProcParam: Int = 0x10,
    val offProcWork: Int = 0x14,
    /** BATTLE_SETUP_PARAM: competitor (0 wild, 1 trainer, 2 the Battle Subway, ...), rule (0 single, 1 double, ...),
     * then the parties: the player's, the foe's and, in a tag battle, the partner's and the second foe's (the save's Party struct). */
    val offCompetitor: Int = 0x00,
    val offRule: Int = 0x04,
    val offPlayerParty: Int = 0x24,
    val offFoeParty: Int = 0x28,
    val offFoeParty2: Int = 0x30,
    /** The main module's battle parties: [partyStride] bytes a client, { BTL_POKEPARAM* member[6], u32 count },
     * member 0 (and 1 in a double) the ones out. In a tag battle client 2 is the partner and 3 the second foe, and the ones out are
     * each one's member 0 (headless on Boundless Black 2: a wild double given both parties and the setup's byte +0x22 at 2 / 3). */
    val offParties: Int = 0xCC,
    val partyStride: Int = 0x1C,
    /** The main module's second copy of the battle parties, the same lists over BTL_POKEPARAMs of their own: the battle
     * keeps both and changes both (HP, PP) as a turn plays, so a write meant to last goes into each (CHEATS' BUILT IN,
     * [BuiltInCheats.Session.stepGen5]; headless on all four US / Europe carts, 2026-12-13). */
    val offParties2: Int = 0x1B4,
    /** The main module's client 0 (the player's) and its adapter's command byte (3 while the player chooses, 5 a fainted
     * Pokémon's party, 7 a prompt, 8 the turn playing). */
    val offClient: Int = 0x10,
    /** The client's BTL_POKEPARAM the game is asking for a command ([readGen5BattleInputAt]): member 0, then in a double
     * battle member 1 once the first has picked (White headless, a player's double battle state: Audino, then Patrat). */
    val offAsking: Int = 0x08,
    /** The client's command a Pokémon of its side (a u32 each, the left one's first): the kind in bits 0-3, the target in 4-6,
     * the move from bit 7 (16 bits), set as the move is picked and so before a double battle's target screen asks who it
     * hits ([readGen5TargetScreen]; headless on Black and, 8 bytes on, Black 2, both Pokémon's turns). */
    val offActions: Int = 0x124,
    val offAdapter: Int = 0x50,
    val offAdapterCommand: Int = 0x0F,
    /** The touch screen ([readGen5BattleInput]): client -> btlv_core -> btlv_scd -> btlv_input (the heap names their source
     * files); 0 = not read. */
    val offView: Int = 0,
    val offScd: Int = 0x180,
    val offInput: Int = 0xB0,
    /** btlv_input's slide task (non-NULL while its panel moves in or out: a tap then is lost) and its panel (1 the
     * commands, 2 the moves, 4 a prompt); btlv_scd's "a panel is up" and the screen it opened (2 the bag, 3 the party: left
     * as it was after, so only while the player chooses). */
    val offSlide: Int = 0x08,
    val offPanel: Int = 0x58,
    val offWaiting: Int = 0x60,
    val offSubscreen: Int = 0x98,
    /** The GameSystem's pointer to the bag's cursor ([gen5BallCursor]); 0 = not mapped. */
    val offBagCursor: Int = 0,
    /** This engine inside a Gen 4 game (Platinum Reforged): the battle's proc is found through the field's child app
     * instead of a GameSystem. Null in Black, White and their sequels. */
    val onGen4: Gen5BattleOnGen4? = null,
)

/**
 * Black 2's battle engine as Platinum's child app ([Gen5Battle.onGen4]): the FieldSystem's process manager's child starts from
 * [battleTemplate] (its first word, init, is copied into it) while such a battle runs, and only then is [procSysPtr] - a static
 * in the battle's overlay - the proc system the engine's own proc hangs off ([Gen5Battle.offCurrentProc]). The proc's overlay id
 * is -1 there, so the template says it's a battle; the main module's first word is the proc's param, which is checked too. The
 * setup's parties are the engine's own 0xDC-byte records, made from the save's 0xEC-byte ones as the battle starts.
 */
data class Gen5BattleOnGen4(
    val fieldSystemPtr: Long,
    val battleTemplate: Long,
    val procSysPtr: Long,
    val offChild: Int = 4,
)

/** The running battle's proc ([Gen5Battle]), or null outside a battle. [p] reads a word. */
internal fun gen5BattleProc(b: Gen5Battle, p: (Long) -> Long): Long? {
    val on = b.onGen4
    val ps = if (on == null) {
        val gs = p(b.gameSystemPtr).takeIf { inMain(it) } ?: return null
        p(gs + b.offProcSys)
    } else {
        val fs = p(on.fieldSystemPtr).takeIf { inMain(it) } ?: return null
        val manager = p(fs).takeIf { inMain(it) } ?: return null
        val child = p(manager + on.offChild).takeIf { inMain(it) } ?: return null
        if (p(child) != p(on.battleTemplate)) return null
        p(on.procSysPtr)
    }
    if (!inMain(ps)) return null
    val proc = p(ps + b.offCurrentProc).takeIf { inMain(it) } ?: return null
    if (on == null) return proc.takeIf { p(it + b.offProcOverlay) == b.battleOverlay.toLong() }
    val main = p(proc + b.offProcWork)
    return proc.takeIf { inMain(main) && p(main) == p(it + b.offProcParam) }
}

/**
 * The battle bag's memory on Black / White ([Gen4BallCursor], as [gen4BallCursor] reads it on the Gen 4 games): the cursor the
 * GameSystem points at ([Gen5Battle.offBagCursor]) keeps the Poke Balls pocket's page at +0x1C, its slot at +0x24, then the last
 * item a battle used from the bag (u16 +0x28) and its pocket (u16 +0x2A). Found by throwing balls from both pages of Black's
 * pocket headless (2026-12-15); the pocket opens on that page, and LAST USED ITEM throws that item.
 */
fun gen5BallCursor(r: MemoryReader, b: Gen5Battle): Gen4BallCursor? {
    if (b.offBagCursor == 0) return null
    val gs = u32(r.readCoreMemory(b.gameSystemPtr, 4), 0)
    if (!inMain(gs)) return null
    val cursor = u32(r.readCoreMemory(gs + b.offBagCursor, 4), 0)
    if (!inMain(cursor)) return null
    val raw = r.readCoreMemory(cursor + 0x1C, 0x10)
    if (raw.size < 0x10) return null
    val pocket = u16(raw, 0x0E)
    if (pocket > 3) return null
    return Gen4BallCursor(page = raw[0].toInt() and 0xFF, lastUsedItem = u16(raw, 0x0C), lastUsedPocket = pocket)
}

/** Whether [client] (2 the player's partner, 3 the second foe) has a party of its own in the battle. */
private fun gen5ClientPlays(r: MemoryReader, b: Gen5Battle, main: Long, client: Int): Boolean =
    u32(r.readCoreMemory(main + b.offParties + client * b.partyStride + PARTY_SIZE * 4, 4), 0) != 0L

/** A plain double battle: the rule is 1 and the player and the foe have both of their side's Pokémon (in a tag battle
 * the third and fourth clients have parties of their own). [param] BATTLE_SETUP_PARAM, [main] the battle's main module. */
internal fun gen5PlainDouble(r: MemoryReader, b: Gen5Battle, param: Long, main: Long): Boolean {
    if (!inMain(param) || !inMain(main) || u32(r.readCoreMemory(param + b.offRule, 4), 0) != 1L) return false
    return (2..3).none { client -> gen5ClientPlays(r, b, main, client) }
}

/**
 * The battle's input state for BATTLE BUTTONS ([BATTLE_INPUT_*]), Black / White and their sequels (headless on the player's saves, frame by
 * frame through FIGHT, CANCEL, a move, the bag, the party and a faint): while the adapter's command is the choice's (3),
 * the commands / the moves once their panel has slid in (it takes no touch before), the bag / the party by the screen the panel opened; command 5
 * is a fainted Pokémon's party. A plain double battle's "who does this hit" (panel 3) is the target screen, once it has slid in
 * ([gen5PlainDouble]: a triple's has six boxes). Anything else in a battle is BUSY; no battle is NONE.
 */
fun readGen5BattleInput(r: MemoryReader, b: Gen5Battle): Int = readGen5BattleInputAt(r, b).second

/**
 * [readGen5BattleInput] with the player's battler the game is asking ([BATTLE_POS_PLAYER_LEFT], or
 * [BATTLE_POS_PLAYER_RIGHT] in a double battle once the first has picked: the client's [Gen5Battle.offAsking] is the
 * battle party's member 1 then). BATTLE BUTTONS' strip showed the first Pokemon's moves again for the second (a player's
 * report, 1.7.0 beta 1; the Gen 4 games' was fixed before).
 */
fun readGen5BattleInputAt(r: MemoryReader, b: Gen5Battle): Pair<Int, Int> =
    gen5AskingBattler(r, b) to readGen5BattleInputState(r, b)

private fun gen5AskingBattler(r: MemoryReader, b: Gen5Battle): Int {
    fun p(a: Long) = u32(r.readCoreMemory(a, 4), 0)
    val proc = gen5BattleProc(b, ::p) ?: return BATTLE_POS_PLAYER_LEFT
    val main = p(proc + b.offProcWork)
    val client = if (inMain(main)) p(main + b.offClient) else 0
    if (!inMain(client)) return BATTLE_POS_PLAYER_LEFT
    val asking = p(client + b.offAsking)
    val second = p(main + b.offParties + 4)
    return if (inMain(asking) && asking == second) BATTLE_POS_PLAYER_RIGHT else BATTLE_POS_PLAYER_LEFT
}

private fun readGen5BattleInputState(r: MemoryReader, b: Gen5Battle): Int {
    if (b.offView == 0) return BATTLE_INPUT_NONE
    fun p(a: Long) = u32(r.readCoreMemory(a, 4), 0)
    val proc = gen5BattleProc(b, ::p) ?: return BATTLE_INPUT_NONE
    val main = p(proc + b.offProcWork)
    val client = if (inMain(main)) p(main + b.offClient) else 0
    val adapter = if (inMain(client)) p(client + b.offAdapter) else 0
    if (!inMain(adapter)) return BATTLE_INPUT_BUSY
    val command = u8(r.readCoreMemory(adapter + b.offAdapterCommand, 1), 0)
    if (command == GEN5_ACMD_PARTY) return BATTLE_INPUT_PARTY_OPEN
    if (command != GEN5_ACMD_SELECTING) return BATTLE_INPUT_BUSY
    val view = p(client + b.offView)
    val scd = if (inMain(view)) p(view + b.offScd) else 0
    val input = if (inMain(scd)) p(scd + b.offInput) else 0
    if (!inMain(input)) return BATTLE_INPUT_BUSY
    val panel = u8(r.readCoreMemory(input + b.offPanel, 1), 0)
    val s = r.readCoreMemory(scd + b.offWaiting, b.offSubscreen - b.offWaiting + 1)
    val waiting = u8(s, 0) != 0 && p(input + b.offSlide) == 0L
    return when {
        panel == 1 -> if (waiting) BATTLE_INPUT_ACTION_SELECT else BATTLE_INPUT_BUSY
        panel == 2 -> if (waiting) BATTLE_INPUT_MOVE_SELECT else BATTLE_INPUT_BUSY
        panel == 3 -> if (waiting && gen5PlainDouble(r, b, p(proc + b.offProcParam), main)) BATTLE_INPUT_TARGET_SELECT else BATTLE_INPUT_BUSY
        u8(s, b.offSubscreen - b.offWaiting) == 2 -> BATTLE_INPUT_BAG_OPEN
        u8(s, b.offSubscreen - b.offWaiting) == 3 -> BATTLE_INPUT_PARTY_OPEN
        else -> BATTLE_INPUT_BUSY
    }
}

/** BTL_ACMD_*: the player chooses (the commands, the moves, the bag, the party); a fainted Pokémon's replacement. */
private const val GEN5_ACMD_SELECTING = 3
private const val GEN5_ACMD_PARTY = 5

private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
private fun u16(b: ByteArray, o: Int) = u16le(b, o)
private fun u32(b: ByteArray, o: Int) = u32le(b, o)
private const val MAIN_RAM = 0x02000000L
private const val MAIN_RAM_END = 0x02400000L
private fun inMain(p: Long) = p in MAIN_RAM until MAIN_RAM_END
internal const val GEN5_MON_SIZE = 0xDC
private val EMPTY_BATTLE_MON = BattleMon(0, 0, 0, 0, 0, 0, 0, IntArray(4), IntArray(4))

/** Gen 5's type ids drop Gen 4's ??? (9): FIRE is 9 .. DARK 16. The app keeps Gen 3's ids. 17 is no retail type: the
 * Redux hacks' Fairy ([Black2Redux]), which takes "???"'s slot, 9, as Renegade Platinum's does. */
fun gen5Type(t: Int): Int = when {
    t == 17 -> 9
    t >= 9 -> t + 1
    else -> t
}

/** The save image in main RAM, or -1 before the game has loaded one (boot, the title screen). */
fun gen5Image(r: (Long, Int) -> ByteArray, cfg: Gen5Config): Long {
    val sc = u32(r(cfg.saveControlPtr, 4), 0)
    if (!inMain(sc)) return -1
    val bs = u32(r(sc + cfg.offBackupSystem, 4), 0)
    if (!inMain(bs)) return -1
    val img = u32(r(bs + cfg.offImage, 4), 0)
    return if (img in MAIN_RAM until MAIN_RAM_END - cfg.imageSize) img else -1
}

/** A working Repel's steps alone ([Gen5Config.repelStepsOff]), as the sample reads them: for between samples. */
fun readGen5RepelSteps(r: MemoryReader, cfg: Gen5Config): Int? = runCatching {
    val off = cfg.repelStepsOff ?: return@runCatching null
    val img = gen5Image({ a, n -> r.readCoreMemory(a, n) }, cfg)
    if (img < 0) null else u8(r.readCoreMemory(img + off, 1), 0)
}.getOrNull()

/** Reads a single live Gen 5 party slot directly from main RAM (for emu-thread action validation). */
fun readGen5LivePartySlot(read: (Long, Int) -> ByteArray, cfg: Gen5Config, slot: Int): Mon? {
    if (slot !in 0 until PARTY_SIZE) return null
    val img = gen5Image(read, cfg)
    if (img < 0) return null
    val partyHead = read(img + cfg.partyOff, 8)
    if (partyHead.size < 8) return null
    val count = u32(partyHead, 4).toInt().takeIf { it in 0..PARTY_SIZE } ?: return null
    if (slot >= count) return null
    val raw = read(img + cfg.partyOff + 8 + slot * GEN5_MON_SIZE, GEN5_MON_SIZE)
    if (raw.size < GEN5_MON_SIZE) return null
    return decodeGen4PartyMon(raw, 0, cfg.maxSpecies, GEN5_MON_SIZE, cfg.formSpecies, nicknameTransform = Gen5Text::nickname)
}

/** Zone [zone]'s place name in the cart's own words, else the US game's. */
fun Gen5Config.placeName(zone: Int): String? =
    (if (isBoundless) BoundlessBlack2.data?.zonePlaces?.get(zone) else zonePlaceIds[zone])
        ?.let { NdsArt.names?.place(it) } ?: zonePlaces[zone]

/** Each party slot's last read that decoded ([readGen5Telemetry]). */
private val lastGoodParty = arrayOfNulls<Mon>(PARTY_SIZE)

fun readGen5Bag(r: MemoryReader, cfg: Gen5Config, img: Long): List<Item> {
    val raw = r.readCoreMemory(img + cfg.bagOff, cfg.pocketSizes.sum() * 4)
    val out = ArrayList<Item>()
    var slot = 0
    for ((p, size) in cfg.pocketSizes.withIndex()) {
        for (i in 0 until size) {
            val id = u16(raw, (slot + i) * 4)
            val qty = u16(raw, (slot + i) * 4 + 2)
            if (id != 0 && qty != 0) out += Item(id, qty, cfg.savePockets[p])
        }
        slot += size
    }
    if (cfg.isBoundless) out += boundlessMachines(r)
    return out
}

/** Boundless Black 2's added machines the player has ([BoundlessBlack2.Build.ownedMachines]: a bit each, not in the save's TM
 * pocket), as the game's TM pocket lists them: one of each. */
fun boundlessMachines(r: MemoryReader): List<Item> {
    val d = BoundlessBlack2.data ?: return emptyList()
    val machines = d.shownMachines
    if (machines.isEmpty()) return emptyList()
    val last = machines.maxOf { it.item } - BoundlessBlack2.FIRST_MACHINE_ITEM
    if (last < 0) return emptyList()
    val bits = r.readCoreMemory(d.build.ownedMachines, last / 8 + 1)
    return machines.sortedBy { it.item }.filter {
        val i = it.item - BoundlessBlack2.FIRST_MACHINE_ITEM
        i >= 0 && i / 8 < bits.size && (bits[i / 8].toInt() shr (i % 8)) and 1 != 0
    }.map { Item(it.item, 1, POCKET_TM_HM) }
}

/** A flag past the save's own: the National Dex is in ([readGen5PokedexState]'s national) - Black hands it over after
 * the ending, so it says N and GHETSIS are beaten. */
const val GEN5_NATIONAL_DEX_FLAG = 0x30000

/** The event flags and vars (the GUIDE's [SaveProgress]), with the badges as [GEN4_BADGE_FLAG] + n, the DS clock's
 * hour as [GEN4_VAR_HOUR], like the Gen 4 games', and [GEN5_NATIONAL_DEX_FLAG]. */
fun readGen5Progress(
    r: MemoryReader, cfg: Gen5Config, img: Long, national: Boolean = false, hour: Int = gameNow().hour,
): SaveProgress? {
    val flagBytes = cfg.numFlags / 8
    val vars = r.readCoreMemory(img + cfg.varsFlagsOff, cfg.numVars * 2)
    val flags = r.readCoreMemory(img + cfg.varsFlagsOff + cfg.numVars * 2, flagBytes)
    if (vars.size < cfg.numVars * 2 || flags.size < flagBytes) return null
    val badges = r.readCoreMemory(img + cfg.badgesOff, 1)
    return SaveProgress(
        flags, vars,
        flagBanks = listOf(
            SaveBank(GEN4_BADGE_FLAG, 0, 8) to byteArrayOf(badges[0]),
            SaveBank(GEN5_NATIONAL_DEX_FLAG, 0, 1) to byteArrayOf(if (national) 1 else 0),
        ),
        varBanks = listOf(SaveBank(GEN4_VAR_HOUR, 0, 1) to byteArrayOf(hour.toByte(), 0)),
    )
}

/** The save's Pokédex: caught, and seen in any of its four sets (caught counts as seen). */
fun readGen5PokedexState(r: MemoryReader, cfg: Gen5Config, img: Long): PokedexState? {
    val tables = cfg.pokedexTables ?: return null
    val setBytes = (cfg.pokedexSpecies + 7) / 8 + 3 and 3.inv()   // 0x54 for 649
    val d = r.readCoreMemory(img + cfg.pokedexOff, 8 + setBytes * 5)
    if (d.size < 8 + setBytes * 5 || u32(d, 0) != 0xBEEFCAFEL) return null
    fun bit(base: Int, n: Int) = (d[base + (n - 1) / 8].toInt() shr ((n - 1) % 8)) and 1 != 0
    val caught = (1..cfg.pokedexSpecies).filter { bit(8, it) }.toMutableSet()
    val seen = (1..cfg.pokedexSpecies).filter { n -> n in caught || (1..4).any { bit(8 + setBytes * it, n) } }.toMutableSet()
    // A hack's Pokédex of its own for the species it added (Boundless Black 2's), by National Dex number.
    cfg.extraDex?.let { x ->
        val head = r.readCoreMemory(x.header, x.magic.length)
        if (head.size == x.magic.length && head.decodeToString() == x.magic) {
            val e = r.readCoreMemory(x.data, x.setBytes * 5)
            if (e.size == x.setBytes * 5) for (species in x.species) {
                fun bit(set: Int) = (e[set * x.setBytes + species / 8].toInt() shr (species % 8)) and 1 != 0
                val n = x.national(species).takeIf { it > 0 } ?: continue
                if (bit(0)) caught += n
                if (bit(0) || (1..4).any(::bit)) seen += n
            }
        }
    }
    // Black's Unova Dex holds only Unova's own (VICTINI .. GENESECT, 494-649); the sequels' has 301, older ones among them:
    // anything seen outside it means the National Dex.
    val regional = cfg.regionalDex?.toHashSet()
    val national = seen.any { if (regional != null) it !in regional else it < 494 }
    return PokedexState(tables, seen, caught, national)
}

/** One BTL_POKEPARAM (0x224 bytes): what the battle screens show, with its stats and stages, in the app's order. */
private fun decodeGen5BattleMon(b: ByteArray, o: Int, maxSpecies: Int, formSpecies: ((Int, Int) -> Int)?): BattleMon {
    val species = u16(b, o + 0x0C)
    if (species !in 1..maxSpecies) return EMPTY_BATTLE_MON
    fun stat(i: Int) = u16(b, o + 0xEE + i * 2)
    // Stats: attack, defense, sp. atk, sp. def, speed; stages the same order then accuracy, evasion (6 = unchanged).
    val stage = IntArray(7) { u8(b, o + 0xFC + it) }
    return BattleMon(
        species = formSpecies?.invoke(species, u8(b, o + GEN5_POKE_FORM)) ?: species,
        level = u8(b, o + 0x18),
        type1 = gen5Type(u8(b, o + 0xF8)),
        type2 = gen5Type(u8(b, o + 0xF9)),
        // Max HP first (headless: a Pokémon fainted in White read 245 then 0).
        hp = u16(b, o + 0x10),
        maxHp = u16(b, o + 0x0E),
        status1 = 0,
        moves = IntArray(4) { u16(b, o + 0x104 + it * 14) },
        pp = IntArray(4) { u8(b, o + 0x104 + it * 14 + 2) },
        ability = u16(b, o + 0x16),
        item = u16(b, o + 0x12),
        // the app's order: attack, defense, speed, sp. atk, sp. def (Gen 3's)
        stats = intArrayOf(stat(0), stat(1), stat(4), stat(2), stat(3)),
        statStages = intArrayOf(stage[0], stage[1], stage[4], stage[2], stage[3], stage[5], stage[6]),
    )
}

/** [own]: the player's battle Pokemon by their place in the save's party ([GEN5_POKE_ID]): the game writes the save's
 * party only when the battle ends, so a Pokemon fainted or levelled up in it read as before until then. */
internal class Gen5BattleRead(
    val mons: List<BattleMon>, val foes: List<Mon>, val foeActive: Int, val trainer: Boolean, val doubles: Boolean,
    val own: Map<Int, BattleMon> = emptyMap(), val plainDouble: Boolean = false,
    /** The place each of [mons] has in the party it came from (its [GEN5_POKE_ID] modulo 6): the player's or the first
     * foe's. -1 where there's none, or it's a tag battle's partner or second foe. */
    val places: List<Int> = emptyList(),
    /** The second foe's team in a tag battle. */
    val foes2: List<Mon> = emptyList(),
)

/** [party] with the battle's own HP, max HP and level where a slot's species is the battle's (Boundless Black 2's companion
 * showed Pokemon fainted in the battle at full HP: Discord, 2026-12-04). Not where the battle set the level lower: a
 * facility's level 50 (the Battle Subway's) keeps the save's Pokemon, its stats and level together. */
internal fun List<Mon>.withBattle(own: Map<Int, BattleMon>): List<Mon> = mapIndexed { i, m ->
    // (In the form it has in the battle: one that changed there is still the same Pokemon.)
    own[i]?.takeIf { sameSpecies(it.species, m.species) && it.maxHp > 0 && it.level >= m.level }
        ?.let { b -> m.copy(species = b.species, level = b.level, hp = b.hp, maxHp = b.maxHp) } ?: m
}

/** Whether two species ids are one species, whatever their forms ([baseSpeciesOf]). */
private fun sameSpecies(a: Int, b: Int) = a == b || baseSpeciesOf(a) == baseSpeciesOf(b)

/** BTL_POKEPARAM's id: its place in the party it came from, plus 6 for each step to its side (the player's 0-5, the foe's
 * 12-17, in a tag battle the partner's 6-11 and the second foe's 18-23). The battle's own array reorders on a switch; this doesn't. */
internal const val GEN5_POKE_ID = 0x19

/** BTL_POKEPARAM's form as it is now (a Zen Mode's too; the one it came with is +0x1B's low five bits). Headless on Boundless
 * Black 2's Definitive Edition, one battle with four forms in turn, then on Black and Black 2 with three: the only byte that was each one's number. */
private const val GEN5_POKE_FORM = 0x141
private const val GEN5_POKE_READ = 0x142

/**
 * POKéMON on a Gen 5 battle's touch screen: where its party screen shows the Pokémon with [personality] (0 top left, 1 top
 * right, then down), or null - no battle, not a single battle, a personality not in the player's party, or the one out
 * (place 0). The battle's own party (the main module's member list) is that screen's order (headless on Black 2: after a
 * switch the screen showed it, the save's order unchanged); each member's [GEN5_POKE_ID] says which of the save's party
 * (BATTLE_SETUP_PARAM's) it is. [slot]: its place in the companion's
 * party (the save's order, which the battle's party keeps), which tells Pokémon with one personality apart (0, on ones made
 * outside the game); -1 = the first with it.
 */
fun gen5SwitchSlot(r: MemoryReader, b: Gen5Battle, personality: Long, slot: Int = -1): Int? {
    fun p(a: Long) = u32(r.readCoreMemory(a, 4), 0)
    val proc = gen5BattleProc(b, ::p) ?: return null
    val param = p(proc + b.offProcParam)
    val main = p(proc + b.offProcWork)
    if (!inMain(param) || !inMain(main)) return null
    val head = r.readCoreMemory(param, b.offFoeParty + 4)
    if (u32(head, b.offRule) != 0L) return null
    val party = u32(head, b.offPlayerParty)
    if (!inMain(party)) return null
    val count = u32(r.readCoreMemory(party + 4, 4), 0).toInt().coerceIn(0, PARTY_SIZE)
    val raw = r.readCoreMemory(party + 8, PARTY_SIZE * GEN5_MON_SIZE)
    val index = partyIndex(raw, count, GEN5_MON_SIZE, personality, slot) ?: return null
    val members = r.readCoreMemory(main + b.offParties, PARTY_SIZE * 4)
    val place = (0 until PARTY_SIZE).firstOrNull { i ->
        val m = u32(members, i * 4)
        inMain(m) && u8(r.readCoreMemory(m + GEN5_POKE_ID, 1), 0) == index
    } ?: return null
    return place.takeIf { it > 0 }
}

/** Null outside a battle (the field, a menu, the moments before the battle's proc runs). */
internal fun readGen5Battle(r: MemoryReader, b: Gen5Battle, maxSpecies: Int, formSpecies: ((Int, Int) -> Int)?): Gen5BattleRead? {
    fun p(a: Long) = u32(r.readCoreMemory(a, 4), 0)
    val proc = gen5BattleProc(b, ::p) ?: return null
    val param = p(proc + b.offProcParam)
    val main = p(proc + b.offProcWork)
    if (!inMain(param) || !inMain(main)) return null
    val head = r.readCoreMemory(param, b.offFoeParty2 + 4)
    val competitor = u32(head, b.offCompetitor).toInt()
    val rule = u32(head, b.offRule).toInt()
    val parties = r.readCoreMemory(main + b.offParties, b.partyStride * 4)
    fun member(client: Int, i: Int) = u32(parties, client * b.partyStride + i * 4).takeIf { inMain(it) }
    fun mon(addr: Long?) = addr?.let { decodeGen5BattleMon(r.readCoreMemory(it, GEN5_POKE_READ), 0, maxSpecies, formSpecies) } ?: EMPTY_BATTLE_MON
    val foeOut = member(1, 0)?.let { u8(r.readCoreMemory(it + GEN5_POKE_ID, 1), 0) % 6 } ?: -1
    // Anything but a single battle (1 double, 2 triple, 3 rotation): BATTLE BUTTONS' strip is a single battle's panel, so
    // these float the game's own touch screen in (GitHub #833). The second battler shown is a double's or triple's next one;
    // a rotation has one out at a time.
    val doubles = rule != 0
    // In a tag battle it's the partner's or the second foe's first (Hugh's beside the player's read as the player's own second one).
    val second = rule == 1 || rule == 2
    fun beside(client: Int): Long? = when {
        !second -> null
        gen5ClientPlays(r, b, main, client + 2) -> member(client + 2, 0)
        else -> member(client, 1)
    }
    val out = listOf(member(0, 0), member(1, 0), beside(0), beside(1))
    val mons = out.map { mon(it) }
    fun team(party: Long): List<Mon> = if (inMain(party)) {
        val count = u32(r.readCoreMemory(party + 4, 4), 0).toInt().coerceIn(0, PARTY_SIZE)
        val raw = r.readCoreMemory(party + 8, PARTY_SIZE * GEN5_MON_SIZE)
        (0 until count).mapNotNull { decodeGen4PartyMon(raw, it * GEN5_MON_SIZE, maxSpecies, GEN5_MON_SIZE, formSpecies, nicknameTransform = Gen5Text::nickname) }
            // A foe out in another form than its party record's (it changed in the battle) is still that one.
            .toMutableList().also { list ->
                for (out in listOf(mons[1], mons[3])) {
                    if (out.species == 0 || list.any { it.species == out.species && it.level == out.level }) continue
                    val i = list.indexOfFirst { sameSpecies(it.species, out.species) && it.level == out.level }
                    if (i >= 0) list[i] = list[i].copy(species = out.species)
                }
            }
    } else emptyList()
    val foes = team(u32(head, b.offFoeParty))
    val foes2 = if (second && gen5ClientPlays(r, b, main, 3)) team(u32(head, b.offFoeParty2)) else emptyList()
    val own = HashMap<Int, BattleMon>()
    for (i in 0 until PARTY_SIZE) {
        val m = member(0, i) ?: continue
        val raw = r.readCoreMemory(m, GEN5_POKE_READ)
        val id = u8(raw, GEN5_POKE_ID)
        if (id < PARTY_SIZE) decodeGen5BattleMon(raw, 0, maxSpecies, formSpecies).takeIf { it.species != 0 }?.let { own[id] = it }
    }
    return Gen5BattleRead(mons, foes, foeOut.takeIf { it in foes.indices } ?: -1, competitor != 0, doubles, own,
        plainDouble = rule == 1 && gen5PlainDouble(r, b, param, main),
        foes2 = foes2,
        places = out.map { a ->
            val id = a?.let { u8(r.readCoreMemory(it + GEN5_POKE_ID, 1), 0) } ?: -1
            if (id in 0 until PARTY_SIZE || id in 12 until 18) id % 6 else -1
        })
}

fun readGen5Telemetry(r: MemoryReader, cfg: Gen5Config): Telemetry {
    // The cart's move stats and effects for the battle's numbers (off the UI thread: the sample's decode).
    DsMoveStats.load()
    val img = gen5Image({ a, n -> r.readCoreMemory(a, n) }, cfg)
    if (img < 0) return emptyGen5Telemetry()
    val partyHead = r.readCoreMemory(img + cfg.partyOff, 8)
    val count = u32(partyHead, 4).toInt().takeIf { it in 0..PARTY_SIZE } ?: 0
    // Read twice, a slot counting only when both agree (the game decrypts a Pokémon in place while it looks at it).
    val partyRaw = r.readCoreMemory(img + cfg.partyOff + 8, PARTY_SIZE * GEN5_MON_SIZE)
    val again = r.readCoreMemory(img + cfg.partyOff + 8, PARTY_SIZE * GEN5_MON_SIZE)
    val party = (0 until count).mapNotNull { slot ->
        val off = slot * GEN5_MON_SIZE
        val personality = u32(partyRaw, off)
        val steady = (off until off + GEN5_MON_SIZE).all { partyRaw[it] == again[it] }
        val mon = if (steady) decodeGen4PartyMon(partyRaw, off, cfg.maxSpecies, GEN5_MON_SIZE, cfg.formSpecies, nicknameTransform = Gen5Text::nickname) else null
        if (steady) DsPartyWatch.sample(slot, partyRaw, off, GEN5_MON_SIZE, mon != null, gen5 = true)
        mon?.also { lastGoodParty[slot] = it } ?: lastGoodParty[slot]?.takeIf { it.personality == personality }
    }
    val items = readGen5Bag(r, cfg, img)
    val trainer = r.readCoreMemory(img + cfg.trainerOff, 0x28)
    val saved = r.readCoreMemory(img + cfg.locationOff, 0x1C)
    // The live zone and position where the game has them (the save's Location only moves on a warp).
    val gd = if (cfg.gameSystemPtr != 0L) u32(r.readCoreMemory(cfg.gameSystemPtr, 4), 0).takeIf { inMain(it) }
        ?.let { u32(r.readCoreMemory(it + cfg.offGameData, 4), 0) }?.takeIf { inMain(it) } else null
    val live = gd?.let { r.readCoreMemory(it + cfg.offZone, 0x10) }
    val zone = live?.let { u16(it, 0) } ?: u16(saved, 4)
    val battle = cfg.battle?.let { readGen5Battle(r, it, cfg.maxSpecies, cfg.formSpecies) }
    val gen5Input = if (battle != null) cfg.battle?.let { readGen5BattleInputAt(r, it) } else null
    val dex = readGen5PokedexState(r, cfg, img)
    val progress = readGen5Progress(r, cfg, img, national = dex?.national == true)
    // The Town Map: the zone's place on it (a house or a cave's floor: its parent zone's), and which of its towns the
    // player has arrived at (the arrival flags from 2480; the game colours those).
    // Boundless Black 2's places are its cart's ([BoundlessBlack2.Data.townMapPlaces]), read when the game starts.
    val boundless = if (cfg.isBoundless) BoundlessBlack2.data else null
    val townPlaces = boundless?.townMapPlaces ?: cfg.townMapPlaces
    val town = (boundless?.townMapZones ?: cfg.townMapZones)?.getOrNull(zone)?.let { townPlaces.getOrNull(it) }
    val arrivals = if (boundless != null) progress?.let { p ->
        // Boundless: a bit for each flag its Town Map marks (BoundlessBlack2.markFlags), Johto's past the save's.
        var bits = 0L
        for ((k, flag) in BoundlessBlack2.markFlags(townPlaces).withIndex()) {
            val set = if (flag < cfg.numFlags) p.flag(flag) else gen5BankFlag({ a, n -> r.readCoreMemory(a, n) }, cfg, flag) == true
            if (set && k < 64) bits = bits or (1L shl k)
        }
        bits
    } else progress?.let { p ->
        var bits = 0L
        for (n in 0 until cfg.arrivalCount) if (p.flag(cfg.firstArrival + n)) bits = bits or (1L shl n)
        if (cfg.firstArrival == GEN5_BW2_FIRST_ARRIVAL) for ((k, flag) in gen5ShownFlags(townPlaces).withIndex()) {
            if (GEN5_BW2_SHOWN_BIT + k < 64 && p.flag(flag)) bits = bits or (1L shl (GEN5_BW2_SHOWN_BIT + k))
        }
        if (cfg.libertyPass != 0 && items.any { it.itemId == cfg.libertyPass }) bits = bits or (1L shl GEN5_LIBERTY_PASS_BIT)
        bits
    }
    return Telemetry(
        // The trainer block's play time (+0x24, Gen 4's layout): SHINY HUNT's RESETS sees the game's own reset by it.
        frameCounter = dsPlayFrames(trainer, 0x24),
        inBattle = battle != null,
        isDoubleBattle = battle?.doubles == true,
        unmappedDouble = battle != null && battle.doubles && !battle.plainDouble,
        battleActiveBattler = gen5Input?.first ?: BATTLE_POS_PLAYER_LEFT,
        battleInputState = gen5Input?.second ?: BATTLE_INPUT_NONE,
        mapGroup = 0,
        mapNum = zone,
        // Boundless's from its cart (nine bits, Johto's zones past Black 2's table).
        regionMapSectionId = (if (boundless != null) boundless.zonePlaces[zone] else cfg.zonePlaceIds[zone]) ?: -1,
        x = (live?.let { u32(it, 4) } ?: u32(saved, 0x10)).toInt() shr 16,
        y = (live?.let { u32(it, 0xC) } ?: u32(saved, 0x18)).toInt() shr 16,
        facingDirection = u16(saved, 8),
        partyCount = party.size,
        party = battle?.let { party.withBattle(it.own) } ?: party,
        // The foe out is shiny when its party record is (its battle struct carries no personality).
        battleMons = battle?.let { bt ->
            if (bt.foes.getOrNull(bt.foeActive)?.shiny == true) bt.mons.mapIndexed { i, m -> if (i == BATTLE_POS_OPPONENT_LEFT) m.copy(shiny = true) else m }
            else bt.mons
        } ?: List(4) { EMPTY_BATTLE_MON },
        itemCount = items.size,
        items = items,
        money = u32(r.readCoreMemory(img + cfg.moneyOff, 4), 0).takeIf { it <= 9_999_999 },
        playerGender = u8(trainer, 0x21).takeIf { it <= 1 } ?: -1,
        mapSecName = cfg.placeName(zone),
        repelSteps = cfg.repelStepsOff?.let { u8(r.readCoreMemory(img + it, 1), 0) },
        enemyParty = if (battle?.trainer == true) battle.foes else emptyList(),
        battleFoes = battle?.let { it.foes + it.foes2 } ?: emptyList(),
        isTrainerBattle = battle?.trainer,
        enemyActive = if (battle?.trainer == true) battle.foeActive else -1,
        pokedex = dex,
        progress = progress,
        regionMapTile = town?.let { it.x / GEN5_TOWN_MAP_TILE to it.y / GEN5_TOWN_MAP_TILE },
        townsVisited = if (townPlaces.isEmpty()) null else arrivals,
        pcBoxes = DsBoxes.gen5Boxes(r, img),
        trainerGlance = gen5TrainerGlance(trainer, r.readCoreMemory(img + cfg.moneyOff, 8)),
    )
}

/**
 * HOME's TRAINER card on Black / White and their sequels: the trainer block's name (+4, eight characters), OT ID (+0x14) and play time (hours u16
 * at +0x24, minutes +0x26; [trainer] is its first 0x28 bytes) and the badges' byte right after the money ([misc]: the
 * money block's first 8 bytes). Read back from a player's Black 2 in memory (2026-12-04: eight badges, 12:56).
 */
internal fun gen5TrainerGlance(trainer: ByteArray, misc: ByteArray): TrainerGlance? {
    if (trainer.size < 0x28 || misc.size < 5) return null
    val hours = u16(trainer, 0x24)
    val minutes = u8(trainer, 0x26)
    if (hours > 999 || minutes > 59) return null
    val name = buildString {
        for (i in 0 until 8) {
            val ch = u16(trainer, 4 + i * 2)
            if (ch == 0xFFFF || ch == 0) break
            append(Gen5Text.char(ch))
        }
    }
    return TrainerGlance(name, u16(trainer, 0x14), hours, minutes, u8(misc, 4))
}

private fun emptyGen5Telemetry() = Telemetry(
    frameCounter = 0, inBattle = false, isDoubleBattle = false, mapGroup = 0, mapNum = 0, regionMapSectionId = -1,
    x = 0, y = 0, facingDirection = 0, partyCount = 0, party = emptyList(), battleMons = List(4) { EMPTY_BATTLE_MON },
    itemCount = 0, items = emptyList(),
)

/** Pokémon Black (USA / Europe, IRBO rev 0, sha1 26ad0b99…): every address from headless captures of the user's save
 * (the field, a text box, the X menu, the party screen, a Battle Subway battle). */
val GEN5_BLACK = Gen5Config(
    formSpecies = DsForms::formSpecies,
    saveControlPtr = 0x020A7298,
    pokedexTables = POKEDEX_BLACK,
    gameSystemPtr = 0x02146248,
    // the encounter block's Repel counter: 250 after a Max Repel, one less a step
    repelStepsOff = 0x21B31,
    registerOff = 0x21500,
    zonePlaces = mapPlacesBlack,
    zonePlaceIds = mapPlaceIdsBlack,
    battle = Gen5Battle(gameSystemPtr = 0x02146248, offView = 0x54, offBagCursor = 0x238),
    townMapPlaces = townMapPlacesBlack,
    townMapZones = townMapZonesBlack,
    libertyPass = 574,
)

/** Pokémon White (USA / Europe, IRAO rev 0): Black's code with its statics 0x20 higher (the SaveControl and GameSystem
 * pointers, found through the code that uses them in both carts and checked on White's headless captures of Black's
 * save, which it loads), Black's save layout, its own DEX text and Town Map. */
val GEN5_WHITE = GEN5_BLACK.copy(
    saveControlPtr = 0x020A72B8,
    pokedexTables = POKEDEX_WHITE,
    gameSystemPtr = 0x02146268,
    battle = Gen5Battle(gameSystemPtr = 0x02146268, offView = 0x54, offBagCursor = 0x238),
    townMapPlaces = townMapPlacesWhite,
    townMapZones = townMapZonesWhite,
)

/** French Black (IRBF rev 0, sha1 a559da54…): the US / Europe cart's code and save layout, its statics 0x80 lower
 * (scripts/port_nds.py; pk_nds_field.cpp's BLACK_FR). */
val GEN5_BLACK_FR = GEN5_BLACK.copy(
    saveControlPtr = 0x020A7218,
    gameSystemPtr = 0x021461C8,
    battle = Gen5Battle(gameSystemPtr = 0x021461C8, offView = 0x54),
)

/** French White (IRAF rev 0, sha1 28f07591…): as [GEN5_BLACK_FR], from White's statics. */
val GEN5_WHITE_FR = GEN5_WHITE.copy(
    saveControlPtr = 0x020A7238,
    gameSystemPtr = 0x021461E8,
    battle = Gen5Battle(gameSystemPtr = 0x021461E8, offView = 0x54),
)

/**
 * Pokémon Black 2 (USA / Europe, IREO rev 0, sha1 e51e6dfb…): a new build of Black's engine, every static moved but the
 * structs kept (each found again through the code that uses it in Black and Black 2, then checked in headless captures of
 * the player's saves: the field, the X menu, the party screen, the Pokédex, the bag, a wild battle on Route 21's water).
 * Its save is bigger and its blocks moved: event work 0x1FF00 (431 vars, 3064 flags), money / badges 0x21100 / 0x21104,
 * the Pokédex 0x21400, the Repel's steps 0x2192D (250 after a Max Repel); the party, bag, trainer and Location kept
 * Black's places.
 */
val GEN5_BLACK2 = GEN5_BLACK.copy(
    saveControlPtr = 0x0209A338,
    imageSize = 0x26000,
    pokedexTables = POKEDEX_BLACK2,
    gameSystemPtr = 0x021410F4,
    moneyOff = 0x21100,
    badgesOff = 0x21104,
    pokedexOff = 0x21400,
    varsFlagsOff = 0x1FF00,
    numVars = 0x1AF,
    numFlags = 0xBF8,
    repelStepsOff = 0x2192D,
    registerOff = 0x1C05C,
    registerNone = 0xFF,
    zonePlaces = mapPlacesBlack2,
    zonePlaceIds = mapPlaceIdsBlack2,
    // The battle's touch screen: Black's chain, btlv_scd and btlv_input further into their structs (headless).
    battle = Gen5Battle(gameSystemPtr = 0x021410F4, battleOverlay = 167, offView = 0x54, offScd = 0x1C4, offInput = 0xBC, offSubscreen = 0xA4, offActions = 0x12C),
    townMapPlaces = townMapPlacesBlack2,
    townMapZones = townMapZonesBlack2,
    libertyPass = 0,
    firstArrival = GEN5_BW2_FIRST_ARRIVAL,
    arrivalCount = 62,
    regionalDex = unovaDexBlack2,
)

/** Pokémon White 2 (USA / Europe, IRDO rev 0): Black 2's code with its statics 0x40 higher (found through the code that
 * uses them in both carts, checked on White 2's headless captures of the player's save), Black 2's save layout, its own
 * DEX text and Town Map (White Forest where Black City is). */
val GEN5_WHITE2 = GEN5_BLACK2.copy(
    saveControlPtr = 0x0209A378,
    pokedexTables = POKEDEX_WHITE2,
    gameSystemPtr = 0x02141134,
    battle = Gen5Battle(gameSystemPtr = 0x02141134, battleOverlay = 167, offView = 0x54, offScd = 0x1C4, offInput = 0xBC, offSubscreen = 0xA4, offActions = 0x12C),
    townMapPlaces = townMapPlacesWhite2,
    townMapZones = townMapZonesWhite2,
)

/** Blaze Black 2 Redux and Volt White 2 Redux ([Black2Redux]): Black 2's and White 2's RAM, save and code, their own
 * DEX pages from the cart. */
val GEN5_BLACK2_REDUX = GEN5_BLACK2.copy(pokedexTables = POKEDEX_REDUX)
val GEN5_WHITE2_REDUX = GEN5_WHITE2.copy(pokedexTables = POKEDEX_REDUX)

/** Boundless Black 2 ([BoundlessBlack2]): Black 2's RAM, save pointers and code, species to 1085. Its DEX: the save's
 * own for retail's species, its own block for the ones it added ([Gen5ExtraDex]); its Town Map's places come from its
 * cart when the game starts ([BoundlessBlack2.Data.townMapPlaces]), so the config's stay empty. One config a build: its
 * added code's buffers moved between them ([BoundlessBlack2.Build.ramShift]). */
private fun gen5Boundless(build: BoundlessBlack2.Build) = GEN5_BLACK2.copy(
    pokedexTables = POKEDEX_BOUNDLESS, townMapPlaces = emptyList(), townMapZones = null, maxSpecies = BoundlessBlack2.LAST_SPECIES,
    formSpecies = BoundlessBlack2::formSpecies,
    extraDex = Gen5ExtraDex(
        build.dexHeader, "B2DEXEXT", build.dexData, BoundlessBlack2.DEX_SET_BYTES,
        BoundlessBlack2.FIRST_NEW_SPECIES..BoundlessBlack2.LAST_SPECIES, BoundlessBlack2::nationalOf,
    ),
    flagBanks = build.flagBanks,
)
val GEN5_BLACK2_BOUNDLESS = gen5Boundless(BoundlessBlack2.V1_0)
val GEN5_BLACK2_BOUNDLESS_V1_0_8 = gen5Boundless(BoundlessBlack2.V1_0_8)
val GEN5_BLACK2_BOUNDLESS_V1_0_10 = gen5Boundless(BoundlessBlack2.V1_0_10)
val GEN5_BLACK2_BOUNDLESS_V1_1_0 = gen5Boundless(BoundlessBlack2.V1_1_0)

/** Configs for a kit's builds ([BoundlessBlack2.kitBuilds]) whose buffers sit where no built-in build's do, by shift. */
private val boundlessByShift = HashMap<Long, Gen5Config>()
private val boundlessLock = SynchronizedObject()

/** The config for Boundless Black 2's [build] (v1.0.9 keeps v1.0.8's buffers: the same [BoundlessBlack2.Build.ramShift]; v1.0.10's moved;
 * a kit's build gets the built-in config with its shift, else one made for it). */
fun gen5BoundlessConfig(build: BoundlessBlack2.Build?): Gen5Config = when (build?.ramShift ?: 0L) {
    0L -> GEN5_BLACK2_BOUNDLESS
    BoundlessBlack2.V1_0_8.ramShift -> GEN5_BLACK2_BOUNDLESS_V1_0_8
    BoundlessBlack2.V1_0_10.ramShift -> GEN5_BLACK2_BOUNDLESS_V1_0_10
    BoundlessBlack2.V1_1_0.ramShift -> GEN5_BLACK2_BOUNDLESS_V1_1_0
    else -> synchronized(boundlessLock) { boundlessByShift.getOrPut(build!!.ramShift) { gen5Boundless(build) } }
}

/** Whether this is one of Boundless Black 2's configs (its added species' Pokédex block). */
val Gen5Config.isBoundless: Boolean get() = extraDex?.magic == "B2DEXEXT"

/** The Gen 5 config for [kind], or null. */
fun gen5ConfigFor(kind: GameKind?, code: String = romGameCode): Gen5Config? = when {
    boundlessBlack2 && kind == GameKind.BLACK2 -> gen5BoundlessConfig(BoundlessBlack2.build ?: BoundlessBlack2.data?.build)
    black2Redux && kind == GameKind.BLACK2 -> GEN5_BLACK2_REDUX
    black2Redux && kind == GameKind.WHITE2 -> GEN5_WHITE2_REDUX
    else -> gen5ConfigForRetail(kind, code)
}

private fun gen5ConfigForRetail(kind: GameKind?, code: String): Gen5Config? = when (kind) {
    GameKind.BLACK -> if (code == "IRBF") GEN5_BLACK_FR else DsPorts.byCode(code)?.let(DsPorts::gen5Config) ?: GEN5_BLACK
    GameKind.WHITE -> if (code == "IRAF") GEN5_WHITE_FR else DsPorts.byCode(code)?.let(DsPorts::gen5Config) ?: GEN5_WHITE
    GameKind.BLACK2 -> DsPorts.byCode(code)?.let(DsPorts::gen5Config) ?: GEN5_BLACK2
    GameKind.WHITE2 -> DsPorts.byCode(code)?.let(DsPorts::gen5Config) ?: GEN5_WHITE2
    else -> null
}

/** The QUICK MENU's BIKE / ROD: a key item's place in the game's list of what Y can use (the BICYCLE first, the SUPER ROD
 * fifth, in Black and Black 2 alike (White / White 2 are their code): found by ticking each in the bag headless and reading [Gen5Config.registerOff]). */
val GEN5_REGISTER_INDEX = mapOf(450 to 0, 447 to 4)

/** Where Y's list of key items is in main RAM ([Gen5Config.registerOff]), or null before a save image is loaded / where it
 * isn't mapped. Checked headless on Black and Black 2 (2026-12-14): the list cleared, Y did nothing; two items, Y's menu of
 * both; the BICYCLE alone, the player rode; the SUPER ROD alone, the game's "no fishing here" line. */
fun gen5RegisterAddr(cfg: Gen5Config, read: (addr: Long, len: Int) -> ByteArray): Long? {
    val off = cfg.registerOff ?: return null
    val img = gen5Image(read, cfg)
    return if (img < 0) null else img + off
}

/**
 * Uses one Repel ([itemId], [steps]) the way [useGen4Repel] does on Gen 4: one off its slot in the bag's first pocket
 * (an emptied slot to the pocket's end, the rest in order) and the steps into [Gen5Config.repelStepsOff], which the
 * field counts down by itself. Only with the field free ([fieldFree]) and no Repel still working. Emu thread.
 */
fun useGen5Repel(cfg: Gen5Config, calls: GameCalls, itemId: Int, steps: Int, fieldFree: Boolean, topUp: Boolean = false): ItemUseOutcome {
    if (!fieldFree) return ItemUseOutcome(ItemUseResult.NOT_NOW)
    val repelOff = cfg.repelStepsOff ?: return ItemUseOutcome(ItemUseResult.FAILED)
    val img = gen5Image({ a, n -> calls.read(a, n) }, cfg)
    if (img < 0) return ItemUseOutcome(ItemUseResult.FAILED)
    // AUTO REFILL (topUp): added to the 1..REFILL_AT steps left, the byte capped at 255; otherwise only with none left.
    val stepsLeft = u8(calls.read(img + repelOff, 1), 0)
    if (topUp && stepsLeft !in 1..RepelRefill.REFILL_AT) return ItemUseOutcome(ItemUseResult.NOT_NOW)
    if (!topUp && stepsLeft > 0) return ItemUseOutcome(ItemUseResult.STILL_ACTIVE)
    val pocket = img + cfg.bagOff   // the items pocket is the bag's first
    val size = cfg.pocketSizes[0]
    val raw = calls.read(pocket, size * 4)
    val slot = (0 until size).firstOrNull { u16(raw, it * 4) == itemId && u16(raw, it * 4 + 2) > 0 }
        ?: return ItemUseOutcome(ItemUseResult.NONE_LEFT)
    val out = raw.copyOf()
    val left = u16(raw, slot * 4 + 2) - 1
    if (left > 0) {
        out[slot * 4 + 2] = left.toByte()
        out[slot * 4 + 3] = (left shr 8).toByte()
    } else {
        raw.copyInto(out, slot * 4, (slot + 1) * 4, size * 4)
        for (i in (size - 1) * 4 until size * 4) out[i] = 0
    }
    if (!calls.write(pocket, out)) return ItemUseOutcome(ItemUseResult.FAILED)
    if (!calls.write(img + repelOff, byteArrayOf((if (topUp) minOf(255, stepsLeft + steps) else steps).toByte()))) return ItemUseOutcome(ItemUseResult.FAILED)
    return ItemUseOutcome(ItemUseResult.USED, steps = steps)
}
