package com.pokedaisy.app.companion.data

// Nintendo DS, Gen 4 (Platinum first): the companion's reads of a DS game's main RAM (nds/pk_nds.cpp's pkReadBytes:
// 0x02000000 + offset). Everything lives in the game's SaveData, a heap block whose pointer is a static word
// (pret/pokeplatinum's sSaveDataPtr, from its .xMAP - the decomp builds the retail ROM byte for byte). Its body is the
// save file's normal block as the game keeps it in RAM, each section at a fixed offset (SaveData's pageInfo table,
// read from a live game: the sections' sizes never change).

/** Where a Gen 4 trainer block (PlayerProfile) keeps the badges: the game's own region's byte, and Kanto's in HeartGold / SoulSilver (-1: none). */
data class Gen4BadgeBytes(val region: Int, val kanto: Int = -1) {
    val total: Int get() = if (kanto >= 0) 16 else 8

    /** The region's badges in the low byte, Kanto's in the high one; [base] is where the trainer block starts in [bytes]. */
    fun mask(bytes: ByteArray, base: Int = 0): Int {
        fun byte(o: Int) = bytes.getOrElse(base + o) { 0 }.toInt() and 0xFF
        return byte(region) or if (kanto >= 0) byte(kanto) shl 8 else 0
    }
}

val GEN4_SINNOH_BADGES = Gen4BadgeBytes(region = 0x1A)

// PlayerProfile: johtoBadges at 0x1A, kantoBadges at 0x1F (pokeheartgold's include/player_data.h)
val GEN4_JOHTO_BADGES = Gen4BadgeBytes(region = 0x1A, kanto = 0x1F)

// Origin HeartGold's PlayerProfile_SetBadgeFlag / TestBadgeFlag (ARM9 0x29428..0x2947C) keep Johto's badges at +0x1C, Kanto's at +0x1F.
val GEN4_ORIGIN_BADGES = Gen4BadgeBytes(region = 0x1C, kanto = 0x1F)

/** Where one Gen 4 game keeps what the companion reads. */
data class Gen4Config(
    /** sSaveDataPtr: the SaveData the game is playing. */
    val saveDataPtr: Long,
    /** SaveData.body within it (after its 5 status words). */
    val bodyOff: Int = 0x14,
    /** SAVE_TABLE_ENTRY_PLAYER's TrainerInfo (the entry's own first word is its options): name, id, money, gender. */
    val trainerOff: Int,
    /** SAVE_TABLE_ENTRY_PARTY: Party { capacity, count, Pokemon[6] }. */
    val partyOff: Int,
    /** SAVE_TABLE_ENTRY_BAG: eight pockets of { u16 item, u16 quantity }. */
    val bagOff: Int,
    /** SAVE_TABLE_ENTRY_FIELD_PLAYER_STATE: FieldOverworldState, whose first Location is where the player is. */
    val locationOff: Int,
    /** SpecialEncounter.repelSteps within the body (SAVE_TABLE_ENTRY_ENCOUNTERS + 0x14F): the steps a Repel has left,
     * a byte the field counts down a step at a time (Repel_UpdateSteps). Found as the byte the game's own Repel set to
     * 100, then checked counting down and the game's "wore off" message coming at 0. Null = not mapped (no REPEL steps). */
    val repelStepsOff: Int?,
    /** The pockets' sizes, in the Bag struct's order: items, key items, TMs / HMs, mail, medicine, berries, balls, battle items. */
    val pocketSizes: IntArray = intArrayOf(165, 50, 100, 12, 40, 64, 15, 30),
    /** Each of the save's pockets ([pocketSizes]' order) as the companion's: set, an item's pocket is where it sits
     * (all eight apart); null, it's [itemPockets]' (the five every game has). */
    val savePockets: IntArray? = null,
    /** The save's Pokédex in the body ([readGen4PokedexState]); null = no DEX. */
    val pokedexOff: Int? = null,
    /** Its National Dex byte (Pokedex.nationalDexObtained) and the game's dex tables. */
    val nationalDexOff: Int = 0,
    /** The game has the National Dex from the start whatever that byte says (Heartfelt Gold's check returns 1). */
    val nationalDexAlways: Boolean = false,
    /** Bytes in each of its flag arrays (caught, seen, the genders'): a bit per species, 0x40 for 493 (Origin HeartGold's
     * 0xC8, for 1600). */
    val dexFlagBytes: Int = 0x40,
    /** Where its seen bits start in the Pokédex (Heartfelt Gold's moved to +0x400); null = right after the caught bits. */
    val dexSeenOff: Int? = null,
    val pokedexTables: PokedexTables? = null,
    /** Each map header's place name (its map label) - the English one: [placeName] reads the cart's own. */
    val mapPlaces: Map<Int, String>,
    /** Each map header's place as a line of the cart's location names ([NdsArt.Names.places]). */
    val mapPlaceIds: Map<Int, Int> = emptyMap(),
    /** A hack that reused the map headers for other maps reads them from its cart, instead of [mapPlaceIds], [mapPlaces] and
     * [pokegear]'s two header tables; null until the cart is read. */
    val cartHeaders: (() -> CartMapHeaders?)? = null,
    /** The companion's pocket for an item (the game's own; the rest under ITEMS). */
    val itemPockets: Map<Int, Int>,
    /** FLY's spots by spawn id - 1 (the town map's destinations; nds/pk_nds_call.cpp checks and flies to them). */
    val flySpots: List<FlySpot> = emptyList(),
    /** Where a battle keeps its battlers and parties; null = no battle reads. */
    val battle: Gen4Battle? = null,
    /** A hack's own battle engine, read instead of [battle] ([Gen4ManagedBattle]). */
    val managedBattle: Gen4ManagedBattle? = null,
    /** Black 2's battle engine in a Gen 4 game (Platinum Reforged), beside [battle], which the game keeps for its link and
     * Battle Frontier battles: whichever's app is running is the one read. */
    val gen5Battle: Gen5Battle? = null,
    /** The Town Map ([Gen4TownMap]); null = none. */
    val townMap: Gen4TownMap? = null,
    /** HeartGold / SoulSilver: the save's event flags in the body (VarsFlags' flags, after its vars), for the flypoint
     * flags; and where the player is on the Pokégear map ([gen4PokegearBlock]). -1 / null = none. */
    val flagsOff: Int = -1,
    val pokegear: Gen4Pokegear? = null,
    /** HeartGold / SoulSilver: SavePokegear's second word in the body (skin in bits 18-24, mapUnlockLevel 27-28), or -1. */
    val pokegearWordOff: Int = -1,
    /** VarsFlags in the body: [numVars] vars from VAR 0x4000, then 2912 flag bits - the GUIDE's [SaveProgress]
     * ([readGen4Progress]); -1 = none. */
    val varsFlagsOff: Int = -1,
    val numVars: Int = 0,
    val badges: Gen4BadgeBytes = GEN4_SINNOH_BADGES,
    /** The last species id a party record may hold (a bigger one is a bad read). */
    val maxSpecies: Int = 493,
    /** A record's species and form (block B's byte 0x18, bits 3-7) as the species id the tables use: a hack whose forms
     * have ids of their own (Origin HeartGold); null = the species as stored. */
    val formSpecies: ((species: Int, form: Int) -> Int)? = null,
)

/** The GUIDE's clock: the hour (0-23) the DS's clock says, as a var past the save's own (the DS games keep no time of
 * day in their save; melonDS's clock is the device's, pk_nds.cpp). */
const val GEN4_VAR_HOUR = 0x10000

/** The badges as flags past the save's own: [GEN4_BADGE_FLAG] + badge id (Platinum's BADGE_ID_*: COAL 0 .. BEACON 7;
 * HG / SS's BADGE_*: ZEPHYR 0 .. RISING 7, then BOULDER 8 .. EARTH 15), from TrainerInfo's badge bytes. Gym leaders'
 * own trainer flags are no good for that: HG / SS clears them again for rematches. */
const val GEN4_BADGE_FLAG = 0x20000

private const val GEN4_FLAG_BYTES = 2912 / 8

/** The save's event flags and vars, as the GUIDE reads them ([Gen4Config.varsFlagsOff]), with the hour as
 * [GEN4_VAR_HOUR]; null without them. */
fun readGen4Progress(r: MemoryReader, cfg: Gen4Config, body: Long, hour: Int = gameNow().hour): SaveProgress? {
    if (cfg.varsFlagsOff < 0) return null
    val vars = r.readCoreMemory(body + cfg.varsFlagsOff, cfg.numVars * 2)
    val flags = r.readCoreMemory(body + cfg.varsFlagsOff + cfg.numVars * 2, GEN4_FLAG_BYTES)
    if (vars.size < cfg.numVars * 2 || flags.size < GEN4_FLAG_BYTES) return null
    val trainer = r.readCoreMemory(body + cfg.trainerOff, 0x20)
    val mask = cfg.badges.mask(trainer)
    val badges = byteArrayOf(mask.toByte(), (mask shr 8).toByte())
    return SaveProgress(
        flags, vars,
        flagBanks = listOf(SaveBank(GEN4_BADGE_FLAG, 0, 16) to badges),
        varBanks = listOf(SaveBank(GEN4_VAR_HOUR, 0, 1) to byteArrayOf(hour.toByte(), 0)),
    )
}

/**
 * Where the player is on HeartGold / SoulSilver's Pokégear map (unk_02092BE8.c): on the main matrix their own block
 * (the player object's x / z, in tiles: 32 a block); elsewhere the map header's world-map block, else the special
 * spawn's (LocalFieldData's fifth Location).
 */
data class Gen4Pokegear(
    val fieldSystemPtr: Long,
    val offPlayerAvatar: Int = 0x40,
    val offAvatarMapObject: Int = 0x30,
    val offObjectX: Int = 0x64,
    val offObjectZ: Int = 0x6C,
    val offSpecialSpawn: Int = 0x50,
    val mainMatrixHeaders: Set<Int>,
    val worldMap: Map<Int, Pair<Int, Int>>,
)

/** What a cart's own map headers say, by header: its place (a line of the location names), whether it's on the main map
 * matrix, and else its Pokégear block where it has one. */
class CartMapHeaders(val placeIds: IntArray, val mainMatrixHeaders: Set<Int>, val worldMap: Map<Int, Pair<Int, Int>>)

/**
 * The Town Map's reads (pret/pokeplatinum's town_map/context.c): the player's block on the main map matrix - their live
 * position (sFieldSystem -> playerAvatar -> its MapObject's x / z, in tiles: 32 a block) while the map they're on is
 * on it, else the save's exit location (the door they went in by) - and the first-arrival flags that colour its towns.
 */
data class Gen4TownMap(
    val fieldSystemPtr: Long,
    /** FieldSystem.location (the live Location) / .playerAvatar; PlayerAvatar.mapObject; MapObject.x / .z. */
    val offLocation: Int = 0x1C,
    val offPlayerAvatar: Int = 0x3C,
    val offAvatarMapObject: Int = 0x30,
    val offObjectX: Int = 0x64,
    val offObjectZ: Int = 0x6C,
    /** FieldOverworldState.exit within the save's FIELD_PLAYER_STATE (its fifth Location). */
    val offExitLocation: Int = 0x50,
    /** VarsFlags in the body (vars from VAR 0x4000, 288 of them, then the flag bits) and the first first-arrival flag. */
    val varsOff: Int = 0xDAC,
    val numVars: Int = 288,
    val firstArrivalFlag: Int = 2480,
    val mainMatrixHeaders: Set<Int>,
    /** Each map header's place (the Town Map's sections). */
    val headerPlaces: Map<Int, Int>,
    /** Each block's place id: 30 x 30 u16, FFFF = none. */
    val grid: ByteArray,
)

/** One of the Town Map's fly locations ([townMapMarksPlatinum]): the block sprite's centre on the top screen ([x], [y]),
 * its cell ([shape]) and visited colour ([palette]: 0 blue, 1 red), and the first-arrival flag that marks it visited. */
data class TownMapMark(val x: Int, val y: Int, val shape: Int, val palette: Int, val firstArrival: Int, val hiddenUntilVisited: Boolean)

/**
 * A battle, reached from the field: sFieldSystem -> processManager -> child, the battle's ApplicationManager (its
 * template's init is gBattleApplicationTemplate's), whose data is the BattleSystem (battle_main.c allocates it there).
 * Offsets from pret/pokeplatinum's structs, checked on a headless battle (the rival's on Route 201: TURTWIG's BattleMon
 * at BattleContext + 0x2D40, field by field, CHIMCHAR's one stride on).
 */
data class Gen4Battle(
    /** sFieldSystem. */
    val fieldSystemPtr: Long,
    /** gBattleApplicationTemplate (its first word, init, is what the battle's ApplicationManager starts with). */
    val battleTemplate: Long,
    /** FieldProcessManager.child, ApplicationManager.data. */
    val offChild: Int = 4,
    val offAppData: Int = 0x1C,
    /** BattleSystem.battleType / .battleCtx / .parties[4]. */
    val offBattleType: Int = 0x2C,
    val offBattleCtx: Int = 0x30,
    val offParties: Int = 0x68,
    /** BattleContext.battleMons[4] and sizeof(BattleMon). */
    val offBattleMons: Int = 0x2D40,
    val battleMonSize: Int = 0xC0,
    /** BattleSystem.battleInput (the touch screen's panels), 0 = its states aren't read ([readGen4BattleInput]). */
    val offBattleInput: Int = 0,
    /** FieldSystem.bagCursor (the bag's remembered places, its battle part read by [gen4BallCursor]); 0 = not mapped. */
    val offBagCursor: Int = 0,
    /** The Poke Balls pocket opens on the cursor's page (checked headless); false = only a pocket of one page is tapped into. */
    val bagPageKnown: Boolean = false,
    /** BattleInput's text objects' first pointer: set while a panel is drawn, NULL while the turn plays (headless dumps). */
    val offPanelShown: Int = 0x4D0,
    /** BattleContext.command (CONTROLLER_COMMAND_*: 5 = the player chooses) and battler 0's selection step (u8 at 0). */
    val offCommand: Int = 0x08,
    /** BattleContext.partyOrder[4][6]: each battler's party in the order its party screen shows it (the one out first; a switch
     * swaps two). pokeplatinum's `partyOrder`, pokeheartgold's `unk_312C`: the same place in both, found headless on HeartGold
     * (a SHIFT to slot 2 turned battler 0's 0 1 2 3 4 5 into 1 0 2 3 4 5). */
    val offPartyOrder: Int = 0x312C,
    /** BattleContext's move each battler picked (u16s, pokeheartgold's `unk_30B4`): set before a double battle's target screen
     * asks who it hits ([readGen4TargetScreen]; headless on HeartGold, both Pokémon's turns). */
    val offChosenMove: Int = 0x30B4,
    /** Whose ball throw the battle runs, null = the CATCH line isn't offered (a hack whose throw isn't checked). */
    val catchFamily: CatchFamily? = null,
    /** BattleContext.totalTurns and .safariCatchStage (the Timer / Quick Balls', the Safari Ball's). */
    val offTotalTurns: Int = 0x150,
    val offSafariStage: Int = 0x311C,
    /** BattleSystem.terrain, .time and .safariBalls, at the same places in both games (headless wild battles in each:
     * Platinum's bedroom battle reads terrain 9, BUILDING). */
    val offTerrain: Int = 0x2400,
    val offTimeOfDay: Int = 0x2410,
    val offSafariBalls: Int = 0x2414,
    /** HeartGold's BattleSystem word whose bit 3 says the battle came from a rod; -1 = none (Platinum has no Lure Ball). */
    val offFishing: Int = -1,
    /** A double battle's party screen ([gen4DoublePlayed]): BattleContext's byte a battler with the party index it makes way for
     * this turn (6 = none), read on a device's German HeartGold. 0 = not mapped: the game's own party screen shows. */
    val offSwitchPick: Int = 0,
)

/**
 * A battle engine of a hack's own ([GEN4_ORIGIN_HEARTGOLD]'s: no BattleSystem / BattleContext). gOverlayTemplate_Battle runs
 * its overlay 14's init, which makes a manager ([managerPtr]: 0x274 bytes) holding a battle object per Pokémon (0x414 bytes,
 * its battle copy: the party record it came from, HP, item, level, stats, types, stages, moves with PP, ability) in two
 * groups - the player's six from [offPlayerObjs], the foe's from [offFoeObjs] ([offFoeCount] of them) - each in battle
 * order: the Pokémon out first (a switch reorders them: headless, SHIFT to SYLVEON put its object first), in a double the
 * two out on each side as the first two, unless a trainer of its own brings the second: a computer partner's Pokémon are
 * a third group ([offPartnerObjs]) and a second foe trainer's a fourth ([offFoe2Objs]), each empty without one, and the
 * first of that group is out. Only the battle type says it's a double: the pointer at +0x58 is the weather
 * ({ id or 0xFF, turns, ... }), which looks like a pair of slots. The BattleSetup it got ([offSetup]) starts
 * with the battle type; the parties ([offParties], in the groups' order) are the save's Party struct. Found headless on
 * Origin HeartGold (wild battles against PIDGEY and AZUMARILL, a trainer's BIDOOF): Leer took the foe's Defense stage
 * 6 -> 5, Agility the user's Speed 6 -> 8, a Tackle its HP and PP.
 */
data class Gen4ManagedBattle(
    val fieldSystemPtr: Long,
    val battleTemplate: Long,
    val managerPtr: Long,
    val offSetup: Int = 0x10,
    val offPlayerObjs: Int = 0x60,
    val offFoeObjs: Int = 0x7C,
    val offFoeCount: Int = 0x94,
    val offPartnerObjs: Int = 0x98,
    val offPartnerCount: Int = 0xB0,
    val offFoe2Objs: Int = 0xB4,
    val offFoe2Count: Int = 0xCC,
    val offParties: Int = 0xD0,
    /** A battle object: species, the party record, max HP, HP, item (u16), level (u8). */
    val objSpecies: Int = 0x00,
    val objRecord: Int = 0x10,
    val objMaxHp: Int = 0x1C,
    val objHp: Int = 0x1E,
    val objItem: Int = 0x20,
    val objLevel: Int = 0x24,
    /** Attack, Defense, Sp. Atk, Sp. Def, Speed (u16s), the two types, the seven stages in that order then accuracy and evasion. */
    val objStats: Int = 0x22C,
    val objTypes: Int = 0x236,
    val objStages: Int = 0x240,
    /** Four moves of [objMoveStride] bytes: the move at +2, its PP at +4. */
    val objMoves: Int = 0x250,
    val objMoveStride: Int = 0x12,
    val objAbility: Int = 0x29A,
    val objSize: Int = 0x2A0,
    /** The touch screen's controller (manager +0x238): its +0x10 input handler is set while the battle waits for a tap. */
    val offBattleUi: Int = 0x238,
    val offUiHandler: Int = 0x10,
    /** Another of its UI objects (manager +0x234): the waiting panel's handler at +0x57C ([readManagedBattleInput]). */
    val offPanels: Int = 0x234,
    val offPanelFn: Int = 0x57C,
    /** The waiting panel's id (the bag and the party share one; [readManagedBattleInput] reads it for the target screen). */
    val offPanelId: Int = 0x580,
    /** The panel's Pokemon: the battle object of the one whose command the game is asking for (a double's second on its turn). */
    val offPanelMon: Int = 0x584,
    /** The panel's entry a Pokémon (12 bytes, the left one's first): the move it picked from bit 8 ([readManagedTargetScreen]). */
    val offPanelMoves: Int = 0x534,
    /** The static pointer to its touch menu's work, 0 = not mapped: the running panel's wait function (0 while it slides in or
     * after a tap) and the byte that function sets once the panel is in place ([managedPanelTakesTaps]). */
    val touchMenuPtr: Long = 0,
    val offTouchWait: Int = 0x1A4,
    val offTouchReady: Int = 0x1B1,
    /** Whose ball throw this battle runs ([OriginCatchRules]); null = no CATCH line. */
    val catchFamily: CatchFamily? = null,
    /** The turns gone by in the battle (a u32: the Timer and Quick Balls read it through the routine at 0x02230A18). */
    val turnCounter: Long = 0,
    /** The second set of battle objects (the thrower in the player's slot, the foe's first): the capture routine reads it and
     * the party screen takes its HP from it. A copy of [offPlayerObjs] / [offFoeObjs]'s, in the same order, which a poke to
     * the first set doesn't reach (headless). */
    val offCatchPlayerObjs: Int = 0x150,
    val offCatchFoeObjs: Int = 0x16C,
    /** The BattleSetup's trainer profile pointer, whose badges ([Gen4Config.badges]) the throw counts. */
    val offSetupProfile: Int = 0xF8,
    /** A battle object's condition slots: five u32s 8 bytes apart, the first with any of its low 3 bits set is the one. */
    val objConditions: Int = 0x44,
    val objBaseSpeed: Int = 0x26,
    val objGender: Int = 0x239,
    val objWeight: Int = 0x29C,
)

/** One of FLY's spots: the town's map header and the tile FLY lands on (its x / z, as GetSpawnIdByMapAndCoords finds it).
 * HeartGold / SoulSilver's also carry their flypoint flag (set = unlocked: the app reads it, Platinum asks the game), the
 * map they're named by and their region (0 Johto, 1 Kanto, 2 either: the Pokégear flies only within the player's). */
data class FlySpot(val mapHeader: Int, val x: Int, val z: Int, val flag: Int = -1, val nameMap: Int = mapHeader, val region: Int = 2)

/** MOVE_FLY: a party Pokémon that knows it can carry the player (Gen 4 keeps Gen 3's move ids). */
const val GEN4_MOVE_FLY = 19

/** FieldMoves_CheckFly's answer (FIELD_MOVE_ERROR_*) as FLY's. */
fun gen4FlyResult(error: Int): FlyResult = when (error) {
    0 -> FlyResult.OK
    1 -> FlyResult.CANT_FLY_HERE   // LOCATION: indoors, a cave, a link room, the Safari Zone / Pal Park
    2 -> FlyResult.NO_BADGE
    3 -> FlyResult.PARTNER
    else -> FlyResult.NOT_NOW       // STATE
}

/** The fly spot [spawnId]'s place name, or null. */
fun Gen4Config.flySpotName(spawnId: Int): String? = flySpots.getOrNull(spawnId - 1)?.let { placeName(it.nameMap) }

/** Map header [header]'s place name in the cart's own words (a translated cart's: GitHub #230), else the US game's. */
fun Gen4Config.placeName(header: Int): String? {
    // No fallback to the base game's tables: they name these headers wrongly.
    cartHeaders?.let { cart -> return cart()?.placeIds?.getOrNull(header)?.let { NdsArt.names?.place(it) } }
    return mapPlaceIds[header]?.let { NdsArt.names?.place(it) } ?: mapPlaces[header]
}

/** Pokegear_RegionFromCoords: 0 Johto, 1 Kanto, 2 Indigo Plateau / Victory Road (either). */
fun pokegearRegion(x: Int, y: Int): Int = when {
    x <= 21 -> 0
    x == 25 && y == 8 -> 0   // Mt. Silver
    x == 28 && y == 6 || x == 28 && y in 9..12 -> 2
    else -> 1
}

/** The player's block on the Pokégear map ([Gen4Pokegear]), or null before the field is up. */
fun gen4PokegearBlock(r: (Long, Int) -> ByteArray, cfg: Gen4Config): Pair<Int, Int>? {
    val g = cfg.pokegear ?: return null
    val ptr = u32(r(cfg.saveDataPtr, 4), 0)
    if (ptr !in MAIN_RAM until MAIN_RAM_END - 0x20000) return null
    val body = ptr + cfg.bodyOff
    val header = u32(r(body + cfg.locationOff, 4), 0).toInt()
    val cart = cfg.cartHeaders?.let { it() ?: return null }
    if (header in (cart?.mainMatrixHeaders ?: g.mainMatrixHeaders)) {
        val fs = u32(r(g.fieldSystemPtr, 4), 0)
        if (!inMain(fs)) return null
        val avatar = u32(r(fs + g.offPlayerAvatar, 4), 0)
        val obj = if (inMain(avatar)) u32(r(avatar + g.offAvatarMapObject, 4), 0) else 0L
        if (!inMain(obj)) return null
        val xz = r(obj + g.offObjectX, g.offObjectZ + 4 - g.offObjectX)
        return u32(xz, 0).toInt() / 32 to u32(xz, g.offObjectZ - g.offObjectX).toInt() / 32
    }
    (cart?.worldMap ?: g.worldMap)[header]?.let { return it }
    val spawn = r(body + cfg.locationOff + g.offSpecialSpawn, 0x14)
    return u32(spawn, 8).toInt() / 32 to u32(spawn, 12).toInt() / 32
}

/** HeartGold / SoulSilver's FLY destinations now (spawn ids, 1-based): flypoints whose flag is set, in the player's
 * region (or either), as the Pokégear's fly map offers them. Empty without [Gen4Config.flagsOff]. */
fun gen4OpenFlySpots(r: (Long, Int) -> ByteArray, cfg: Gen4Config): List<Int> {
    if (cfg.flagsOff < 0) return emptyList()
    val ptr = u32(r(cfg.saveDataPtr, 4), 0)
    if (ptr !in MAIN_RAM until MAIN_RAM_END - 0x20000) return emptyList()
    val flags = r(ptr + cfg.bodyOff + cfg.flagsOff, 0x200)
    val here = gen4PokegearBlock(r, cfg)?.let { (x, y) -> pokegearRegion(x, y) }
    return cfg.flySpots.withIndex().filter { (_, s) ->
        s.flag >= 0 && (u8(flags, s.flag / 8) shr (s.flag % 8)) and 1 != 0 && (s.region == 2 || here == null || here == 2 || s.region == here)
    }.map { it.index + 1 }
}

/** Pokémon Platinum (USA, rev 1; the decomp's default build, sha1 0862ec35…). */
val GEN4_PLATINUM_US = Gen4Config(
    formSpecies = DsForms::formSpecies,
    saveDataPtr = 0x021C0794,
    trainerOff = 0x68,
    partyOff = 0x98,
    bagOff = 0x630,
    locationOff = 0x1280,
    repelStepsOff = 0x8073,
    // SAVE_TABLE_ENTRY_POKEDEX (found by its magic in the `platinum` fixture's SaveData at +0x133C); pokeplatinum's
    // struct Pokedex keeps nationalDexObtained at 0x31B (its recordedLanguages are MAX_SPECIES + 1 = 496 bytes)
    pokedexOff = 0x1328,
    nationalDexOff = 0x31B,
    pokedexTables = POKEDEX_PLATINUM,
    // SAVE_TABLE_ENTRY_VARS_FLAGS: VAR_PLAYER_STARTER (0x4030) holds the starter in the `platinum` fixture, and the
    // flags after them its new game's (FLAG_TALKED_TO_MOM, FLAG_BAG_ACQUIRED, ...); the Town Map reads the same block.
    varsFlagsOff = 0xDAC,
    numVars = 288,
    mapPlaces = mapPlacesPlatinum,
    mapPlaceIds = mapPlaceIdsPlatinum,
    itemPockets = itemPocketsPlatinum,
    flySpots = flySpotsPlatinum,
    // battleInput: BattleSystem.battleSubscreen, HeartGold's place (its first font OAM at 0x4D0 too: headless, set at the
    // commands and the moves, NULL while the turn plays; battler 0's steps 1 / 4 / 8 / 10 at the commands, moves, bag, party).
    battle = Gen4Battle(
        fieldSystemPtr = 0x021C07DC, battleTemplate = 0x020EA358, offBattleInput = 0x19C, catchFamily = CatchFamily.PLATINUM,
        // FieldSystem.bagCursor (field_system.h; headless, 2026-12-15: page / slot / last used item read back after throws).
        offBagCursor = 0x98, bagPageKnown = true,
    ),
    townMap = Gen4TownMap(
        fieldSystemPtr = 0x021C07DC,
        mainMatrixHeaders = mainMatrixHeadersPlatinum,
        headerPlaces = mapPlaceIdsPlatinum,
        grid = hexBytes(TOWN_MAP_GRID_PLATINUM),
    ),
)

/** French Platinum (CPUF rev 0, SHA-1 62f9ec7a…): the US cart's code and save layout, its globals 0x1E0 higher and the
 * battle template 0x88 (scripts/port_nds.py; nds/pk_nds_field.cpp's PLATINUM_FR has the same). */
val GEN4_PLATINUM_FR = GEN4_PLATINUM_US.copy(
    saveDataPtr = 0x021C0974,
    battle = GEN4_PLATINUM_US.battle!!.copy(fieldSystemPtr = 0x021C09BC, battleTemplate = 0x020EA3E0),
    townMap = GEN4_PLATINUM_US.townMap!!.copy(fieldSystemPtr = 0x021C09BC),
)

/**
 * Pokémon Diamond (USA, rev 5; pret/pokediamond builds it, sha1 a46233d8…), run as PLATINUM on its reader. Its SaveData is
 * Platinum's shape with the body 0x214 in (sSaveDataPtr 0x021C59C8: the only static pointing at the block that holds the
 * save file's general block, in a dump of the headless save on the field), and the save file's own offsets for the rest
 * ([com.pokedaisy.app.companion.data.save.Gen4Layout.DP]: trainer 0x64, party 0x90, bag 0x624); its Location at 0x1238
 * (the player's room, map 415, moved x / y as the player walked). Its 559 map headers are its own ([mapPlaceIdsDiamond],
 * from pokediamond's map_header.c); species, moves and items are Platinum's first ids. Its Pokédex is at the save file's
 * place, its vars and flags at 0xD9C (every flag the new game's script sets is on there in the headless save), the Town
 * Map's reads Platinum's with the player's avatar a word earlier (FieldSystem 0x38, its map object at 0x2C). Its battle is Platinum's engine (headless wild battles in Diamond and Pearl): sFieldSystem 0x021C5A08, the battle's
 * template UNK_020F2D94, BattleSystem / BattleContext / BattleMon at Platinum's offsets (the battlers at context +0x2D40,
 * 0xC0 each, read field by field), the touch panels at +0x19C with the panel's first text pointer at +0x4CC (Platinum's
 * +0x4D0) and battler 0's steps 1 / 4 / 7 / 9 at the commands, moves, bag and party. Its ball throw is Platinum's routine compiled again (scripts/gen_ds_catch_code.py),
 * BattleSystem's terrain, time and Safari Balls 4 bytes earlier.
 */
val GEN4_DIAMOND_US = Gen4Config(
    formSpecies = DsForms::formSpecies,
    saveDataPtr = 0x021C59C8,
    bodyOff = 0x214,
    trainerOff = 0x64,
    partyOff = 0x90,
    bagOff = 0x624,
    locationOff = 0x1238,
    repelStepsOff = null,
    pokedexOff = 0x12DC,
    nationalDexOff = 0x139,
    pokedexTables = POKEDEX_DIAMOND,
    varsFlagsOff = 0xD9C,
    numVars = 288,
    mapPlaces = mapPlacesDiamond,
    mapPlaceIds = mapPlaceIdsDiamond,
    itemPockets = itemPocketsPlatinum,
    battle = Gen4Battle(
        fieldSystemPtr = 0x021C5A08, battleTemplate = 0x020F2D94, offBattleInput = 0x19C, offPanelShown = 0x4CC,
        catchFamily = CatchFamily.PLATINUM, offTerrain = 0x23FC, offTimeOfDay = 0x240C, offSafariBalls = 0x2410,
        // Read back after a throw in OREBURGH GATE (headless, 2026-12-24); the pocket opens on its page, as Platinum's.
        offBagCursor = 0x94, bagPageKnown = true,
    ),
    townMap = Gen4TownMap(
        fieldSystemPtr = 0x021C5A08,
        offPlayerAvatar = 0x38,
        offAvatarMapObject = 0x2C,
        varsOff = 0xD9C,
        mainMatrixHeaders = mainMatrixHeadersDiamond,
        headerPlaces = mapPlaceIdsDiamond,
        grid = hexBytes(TOWN_MAP_GRID_DIAMOND),
    ),
    // FLY: the game's own check and fly flags answer per spot, as Platinum's (pk_nds_call.cpp's DIAMOND_PEARL)
    flySpots = flySpotsDiamond,
)

/** Pokémon Pearl (USA, rev 5): Diamond's code at the same addresses (the headless Diamond save reads the same there). */
val GEN4_PEARL_US = GEN4_DIAMOND_US.copy(pokedexTables = POKEDEX_PEARL)

/**
 * Renegade Platinum ([RenegadePlatinum]): retail Platinum edited in place, its RAM and save unchanged (party, bag, money,
 * place, Pokédex and a wild battle read headless on a new game, also after an in-game save and a reboot). Only its DEX
 * differs: its pages, pictures and machines from its own cart ([POKEDEX_RENEGADE]).
 */
val GEN4_RENEGADE_PLATINUM = GEN4_PLATINUM_US.copy(
    pokedexTables = POKEDEX_RENEGADE,
    // Its throw isn't checked against the retail one.
    battle = GEN4_PLATINUM_US.battle?.copy(catchFamily = null),
)

/**
 * Pokémon HeartGold / SoulSilver (USA; pret/pokeheartgold builds both byte for byte, sha1 4fcded0e… / f8dc38ea…). The save
 * sections' offsets are the save file's (the body in RAM is that block): party, trainer, bag and location found in the
 * player's own saves, then checked live. Their own items, pockets (101 TM / HM slots, 24 balls), map places and FLY
 * spots (the Pokégear's flypoints); the Pokégear map and battles come later.
 */
internal fun gen4HeartGoldFamily(
    saveDataPtr: Long, fieldSystemPtr: Long = 0x021D4158, battleTemplate: Long = 0x020FA484,
) = Gen4Config(
    formSpecies = DsForms::formSpecies,
    saveDataPtr = saveDataPtr,
    bodyOff = 0x10,
    trainerOff = 0x64,
    partyOff = 0x90,
    bagOff = 0x644,
    locationOff = 0x1234,
    // SAVE_ROAMER's chunk (0x68A4: the SaveData's arrayHeaders, read live) + RoamerSave_GetRepelAddr's 0x65
    repelStepsOff = 0x6909,
    pocketSizes = intArrayOf(165, 50, 101, 12, 40, 64, 24, 30),
    // struct Bag: items, key items, TMs / HMs, mail, medicine, berries, balls, battle items
    savePockets = intArrayOf(
        POCKET_ITEMS, POCKET_KEY_ITEMS, POCKET_TM_HM, POCKET_MAIL, POCKET_MEDICINE, POCKET_BERRIES, POCKET_POKE_BALLS, POCKET_BATTLE_ITEMS,
    ),
    mapPlaces = mapPlacesHeartGold,
    mapPlaceIds = mapPlaceIdsHeartGold,
    // SAVE_POKEDEX's chunk (found by its magic in the player's save, checked live)
    pokedexOff = 0x12B8,
    nationalDexOff = 0x337,
    pokedexTables = POKEDEX_HEARTGOLD,
    itemPockets = itemPocketsHeartGold,
    flySpots = flySpotsHeartGold,
    // SAVE_FLAGS' chunk (0xDE4) + its 0x170 vars
    flagsOff = 0xDE4 + 0x170 * 2,
    varsFlagsOff = 0xDE4,
    numVars = 0x170,
    badges = GEN4_JOHTO_BADGES,
    // SAVE_POKEGEAR's chunk (0xBAE0) + 4
    pokegearWordOff = 0xBAE4,
    // gOverlayTemplate_Battle; BattleSystem / BattleContext laid out as Platinum's (battleMons at 0x2D40, 0xC0 each:
    // headless dumps of a wild battle), its touch panels behind BattleSystem.battleInput (0x19C).
    battle = Gen4Battle(
        fieldSystemPtr = fieldSystemPtr, battleTemplate = battleTemplate, offBattleInput = 0x19C,
        catchFamily = CatchFamily.HEARTGOLD, offFishing = 0x2474,
        // FieldSystem.bagCursor (field_system.h; headless on HeartGold, 2026-12-15: the battle part as Platinum's after a throw).
        offBagCursor = 0x94,
        offSwitchPick = 0x21A0,
    ),
    pokegear = Gen4Pokegear(
        fieldSystemPtr = fieldSystemPtr,   // sFieldSysPtr
        mainMatrixHeaders = mainMatrixHeadersHeartGold,
        worldMap = worldMapHeartGold,
    ),
)

/** sSaveDataPtr (save.c, from pokeheartgold's .xMAP; read the same in both games' RAM). */
private const val HEARTGOLD_SAVE_DATA_PTR = 0x021D2228L

val GEN4_HEARTGOLD_US = gen4HeartGoldFamily(saveDataPtr = HEARTGOLD_SAVE_DATA_PTR)
val GEN4_SOULSILVER_US = gen4HeartGoldFamily(saveDataPtr = HEARTGOLD_SAVE_DATA_PTR)

/** German HeartGold rev 0 (IPKD, SHA-1 13b6853a…): SaveData_Get and Field_NewGame_AppInit's literal pools.
 * The save layout is shared with the US carts; its two globals moved by 0x20, gOverlayTemplate_Battle by 0x4C
 * (nds/pk_nds_field.cpp's HEARTGOLD_DE has the same three). */
val GEN4_HEARTGOLD_DE = gen4HeartGoldFamily(saveDataPtr = 0x021D2208, fieldSystemPtr = 0x021D4138, battleTemplate = 0x020FA438)

/**
 * Origin HeartGold ([OriginHeartGold]): HeartGold's save, grown. Its globals were found through the US code that uses them
 * (SaveData_Get keeps the save's pointer 4 bytes into a static block here: `ldr r0, [r0, #4]`) and checked headless on a new
 * game; the save sections' offsets are its SaveData's own table (arrayHeaders, read live): the bag holds 151 TMs / HMs (its
 * 130 TMs), so everything after it moved 0xC8 - the flags (VarsFlags: 0x170 vars, then a longer flag array) 0xEAC, the
 * Location 0x1324, the Pokédex 0x13A8 (a bit per species to 1600: 0xC8 bytes an array), the roamers 0x6A48 (REPEL's steps
 * +0x65), the Pokégear 0xBC84. Species to 1440 (forms past 1025, [OriginHeartGold.Data.formSpecies]); its DEX is the
 * National Dex's 1025 from its cart ([POKEDEX_ORIGIN]). No GUIDE; its battles are its own engine's ([Gen4ManagedBattle]).
 */
val GEN4_ORIGIN_HEARTGOLD = gen4HeartGoldFamily(saveDataPtr = 0x021D11B4, fieldSystemPtr = 0x021D31F4).copy(
    pocketSizes = intArrayOf(165, 50, 151, 12, 40, 64, 24, 30),
    locationOff = 0x1324,
    cartHeaders = { OriginHeartGold.data?.headers },
    repelStepsOff = 0x6A48 + 0x65,
    // Its Pokedex: HeartGold's, the four flag arrays 0xC8 bytes each and no caughtLanguages; dexEnabled 0x366 (GivePokedex
    // set it headless), nationalDex 0x367.
    pokedexOff = 0x13A8,
    nationalDexOff = 0x367,
    dexFlagBytes = 0xC8,
    pokedexTables = POKEDEX_ORIGIN,
    flagsOff = 0xEAC + 0x170 * 2,
    varsFlagsOff = 0xEAC,
    badges = GEN4_ORIGIN_BADGES,
    pokegearWordOff = 0xBC84 + 4,
    battle = null,
    managedBattle = Gen4ManagedBattle(
        fieldSystemPtr = 0x021D31F4, battleTemplate = 0x020F70B8, managerPtr = 0x02255BAC,
        catchFamily = CatchFamily.ORIGIN, turnCounter = 0x02255F40, touchMenuPtr = 0x02255B94,
    ),
    maxSpecies = OriginHeartGold.LAST_SPECIES,
    formSpecies = { species, form -> OriginHeartGold.data?.formSpecies(species, form) ?: species },
)

/**
 * Heartfelt Gold ([HeartfeltGold]): the US HeartGold's RAM and save, hg-engine's bag grown (Items 245, Key Items 92, Balls
 * 26: include/bag.h's ITEM_POCKET_EXPANSION), so every section after it moved 0x1F0 - its SaveData's own table
 * (arrayHeaders at +0x2F014, read live): the flags (VarsFlags) 0xFD4, the Location 0x1424, the Pokédex 0x14A8, the roamers
 * 0x721C (REPEL's steps +0x65), the Pokégear 0xC458. Its Pokédex grew to 0x704 bytes: retail's caught bits (+0x04) and
 * National Dex byte (+0x337, which the game no longer reads: its National Dex is always on) where they were, the seen bits at +0x400, each a bit per species id (its ARM9's Pokédex
 * functions, edited in place: 0x02029FF8's caught check reads both); its DEX is the National Dex's 1025 from its cart
 * ([POKEDEX_HEARTFELT]). Species to 1534 (personal records; its forms are ids of their own past the National Dex). No GUIDE.
 */
val GEN4_HEARTFELT_GOLD = gen4HeartGoldFamily(saveDataPtr = HEARTGOLD_SAVE_DATA_PTR).copy(
    pocketSizes = intArrayOf(245, 92, 101, 12, 40, 64, 26, 30),
    locationOff = 0x1424,
    repelStepsOff = 0x721C + 0x65,
    pokedexOff = 0x14A8,
    nationalDexOff = 0x337,
    // Pokedex_GetNatDexFlag (0x0202A55C) is `movs r0, #1` here: the dex opens on NATIONAL from the start.
    nationalDexAlways = true,
    dexFlagBytes = 0xC0,
    dexSeenOff = 0x400,
    formSpecies = { species, form -> HeartfeltGold.data?.formSpecies(species, form) ?: species },
    pokedexTables = POKEDEX_HEARTFELT,
    flagsOff = 0xFD4 + 0x170 * 2,
    varsFlagsOff = 0xFD4,
    pokegearWordOff = 0xC458 + 4,
    maxSpecies = HeartfeltGold.LAST_SPECIES,
    // hg-engine throws by its own rules.
    battle = gen4HeartGoldFamily(saveDataPtr = HEARTGOLD_SAVE_DATA_PTR).battle?.copy(catchFamily = null),
)

/**
 * HG Reloaded ([HgReloaded]): Heartfelt Gold's save layout in the US HeartGold's RAM (its SaveData's own table, read live, is
 * Heartfelt Gold's entry for entry; its bag pockets' sizes too, read off its code), its own DEX, and its forms by species
 * ids of their own.
 */
val GEN4_HG_RELOADED = GEN4_HEARTFELT_GOLD.copy(
    pokedexTables = POKEDEX_HG_RELOADED,
    maxSpecies = HgReloaded.LAST_SPECIES,
    formSpecies = { species, form -> HgReloaded.data?.formSpecies(species, form) ?: species },
)

/** German SoulSilver rev 0 shares HeartGold's globals and save layout (IPGD, SHA-1 576cdb7e…). */
val GEN4_SOULSILVER_DE = gen4HeartGoldFamily(saveDataPtr = 0x021D2208, fieldSystemPtr = 0x021D4138, battleTemplate = 0x020FA438)

/** French HeartGold / SoulSilver rev 0 (IPKF / IPGF, SHA-1 dba64620… / 6ed98d44…): the US carts' save layout, the two
 * globals 0x20 higher, the battle template 0x1C lower (scripts/port_nds.py; pk_nds_field.cpp's HEARTGOLD_FR). */
val GEN4_HEARTGOLD_FR = gen4HeartGoldFamily(saveDataPtr = 0x021D2248, fieldSystemPtr = 0x021D4178, battleTemplate = 0x020FA468)
val GEN4_SOULSILVER_FR = gen4HeartGoldFamily(saveDataPtr = 0x021D2248, fieldSystemPtr = 0x021D4178, battleTemplate = 0x020FA468)

/** A DS game ([readGen4Telemetry], [readGen5Telemetry]): two screens, its own look and tables. */
val GameKind?.isDsGame: Boolean get() = this == GameKind.PLATINUM || isHgss || isGen5

/** A retail DS cart running (Gen 4 / 5 kept Gen 3's Hidden Power rule, [hiddenPowerPower]): not Origin HeartGold, Renegade
 * Platinum or the Redux builds, whose engines may use Gen 6's flat 60. */
internal val retailDsGame: Boolean
    get() = activeGame.isDsGame && !originHeartGold && !renegadePlatinum && !black2Redux && !boundlessBlack2 && !blazeBlack && !hgReloaded

/** Gen 5 (Black, White, Black 2, White 2): [readGen5Telemetry], their own tables (Black's for the species and moves of
 * all four; the sequels' places, items and Town Map their own: [isBw2]). */
val GameKind?.isGen5: Boolean get() = this == GameKind.BLACK || this == GameKind.WHITE || isBw2

/** Black 2 / White 2: Black's engine rebuilt - Black's species and moves, their own zones, places, Town Map and art. */
val GameKind?.isBw2: Boolean get() = this == GameKind.BLACK2 || this == GameKind.WHITE2

/** The Gen 4 config for [kind], or null. */
fun gen4ConfigFor(kind: GameKind?, code: String = romGameCode): Gen4Config? = when (kind) {
    GameKind.PLATINUM -> when {
        renegadePlatinum -> GEN4_RENEGADE_PLATINUM
        code == "CPUF" -> GEN4_PLATINUM_FR
        // USA rev 0 / Europe rev 10 are ports under the same code with rev 1's globals: rev 1's config for all three.
        code == "CPUE" -> GEN4_PLATINUM_US
        code == "ADAE" -> GEN4_DIAMOND_US
        code == "APAE" -> GEN4_PEARL_US
        else -> DsPorts.byCode(code)?.let(DsPorts::gen4Config) ?: GEN4_PLATINUM_US
    }
    GameKind.HEARTGOLD -> when {
        originHeartGold -> GEN4_ORIGIN_HEARTGOLD
        heartfeltGold -> GEN4_HEARTFELT_GOLD
        hgReloaded -> GEN4_HG_RELOADED
        code == "IPKD" -> GEN4_HEARTGOLD_DE
        code == "IPKF" -> GEN4_HEARTGOLD_FR
        else -> DsPorts.byCode(code)?.let(DsPorts::gen4Config) ?: GEN4_HEARTGOLD_US
    }
    GameKind.SOULSILVER -> when (code) {
        "IPGD" -> GEN4_SOULSILVER_DE
        "IPGF" -> GEN4_SOULSILVER_FR
        else -> DsPorts.byCode(code)?.let(DsPorts::gen4Config) ?: GEN4_SOULSILVER_US
    }
    else -> null
}

/** HeartGold or SoulSilver: one engine, one set of tables. */
val GameKind?.isHgss: Boolean get() = this == GameKind.HEARTGOLD || this == GameKind.SOULSILVER

private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
private fun u16(b: ByteArray, o: Int) = u16le(b, o)
private fun u32(b: ByteArray, o: Int) = u32le(b, o)
private val EMPTY_BATTLE_MON = BattleMon(0, 0, 0, 0, 0, 0, 0, IntArray(4), IntArray(4))

internal const val GEN4_MON_SIZE = 0xEC
internal const val GEN4_BOX_SIZE = 0x88
private const val MAIN_RAM = 0x02000000L
private const val MAIN_RAM_END = 0x02400000L

/** The shuffled order of the four 32-byte blocks (A growth, B moves, C contest, D misc) for (personality >> 13) % 24. */
internal val GEN4_BLOCK_ORDERS = arrayOf(
    "ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
    "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA",
)

/** XORs [len] bytes from [off] with the games' LCG stream from [seed] (one u16 per step), into a new array. */
internal fun gen4Crypt(raw: ByteArray, off: Int, len: Int, seed: Long): ByteArray {
    val out = ByteArray(len)
    var s = seed and 0xFFFFFFFFL
    var i = 0
    while (i < len) {
        s = (s * 0x41C64E6DL + 0x6073L) and 0xFFFFFFFFL
        val w = (u16(raw, off + i) xor (s ushr 16).toInt()) and 0xFFFF
        out[i] = w.toByte()
        out[i + 1] = (w shr 8).toByte()
        i += 2
    }
    return out
}

/** A party Pokémon's 236 bytes (encrypted, as in RAM and the save), or null for an empty / unreadable slot. The game
 * decrypts a Pokémon in place while it reads or changes it (Pokemon_EnterDecryptionContext), saying so in the flags
 * after the personality - bit 0 the party fields, bit 1 the four blocks - so those are taken as they are. (Reading them
 * as encrypted dropped the lead every few seconds: the game looks at it that often on the field.) A plain read decrypts
 * it too, with the flags clear, and on HeartGold / SoulSilver's field a third of the frames end in the middle of one, so
 * whichever way the checksum adds up is taken, and likewise the party fields that make sense. Reading only: a record is
 * never written then ([DsCenter]).
 * Gen 5 keeps the same struct with shorter party fields (Black: [maxSpecies] 649, [size] 220: read as 236, a full
 * party's sixth slot ran past the read and threw, and the companion showed nothing). */
/**
 * A party Pokémon's status as the game keeps it. Gen 4: Gen 3's bits (sleep's turns 1-7, or poison, burn, freeze,
 * paralysis or toxic alone). Gen 5: a number (0 none, 1 paralysis, 2 sleep, 3 freeze, 4 burn, 5 poison, 6 toxic); read as
 * Gen 4's bits, every one showed as sleep (a paralyzed Boundless Black 2 Pokémon "asleep").
 */
internal fun dsStatusValid(status: Long, gen5: Boolean): Boolean =
    if (gen5) status in 0L..6L
    else status in 0L..7L || status == 0x08L || status == 0x10L || status == 0x20L || status == 0x40L || status == 0x80L

/** Gen 5's status number as the app's (Gen 3's) bits, for [statusLabel]. */
internal fun gen5StatusBits(status: Long): Long = when (status) {
    1L -> 0x40L   // paralysis
    2L -> 0x01L   // sleep (its turns aren't kept here)
    3L -> 0x20L   // freeze
    4L -> 0x10L   // burn
    5L -> 0x08L   // poison
    6L -> 0x80L   // toxic
    else -> 0L
}

fun decodeGen4PartyMon(
    raw: ByteArray, off: Int, maxSpecies: Int = 493, size: Int = GEN4_MON_SIZE, formSpecies: ((Int, Int) -> Int)? = null,
    nicknameTransform: (String) -> String = { it },
): Mon? {
    if (off < 0 || off + size > raw.size) return null
    val personality = u32(raw, off)
    val decrypted = u16(raw, off + 4)
    val checksum = u16(raw, off + 6)
    fun sums(b: ByteArray): Boolean {
        var sum = 0
        for (i in 0 until 0x80 step 2) sum += u16(b, i)
        return sum and 0xFFFF == checksum
    }
    val plain = raw.copyOfRange(off + 8, off + 8 + 0x80)
    val blocks = if (decrypted and 2 != 0) plain.takeIf(::sums)
        else gen4Crypt(raw, off + 8, 0x80, checksum.toLong()).takeIf(::sums) ?: plain.takeIf(::sums)
    blocks ?: return null
    val order = GEN4_BLOCK_ORDERS[(((personality ushr 13) and 0x1F) % 24).toInt()]
    fun block(c: Char) = order.indexOf(c) * 32
    val a = block('A')
    val b = block('B')
    val species = u16(blocks, a)
    if (species == 0 || species > maxSpecies) return null
    val ivWord = u32(blocks, b + 0x10)
    val flags = u8(blocks, b + 0x18)
    // The nickname: block C's first 11 characters - the game's charmap (Gen 4), Gen 5's text codes (its shorter record).
    val c = block('C')
    val nickname = if (size == GEN4_MON_SIZE) Gen4Text.name(blocks, c, NICKNAME_CHARS)
        else buildString {
            for (i in 0 until NICKNAME_CHARS) {
                val ch = u16(blocks, c + i * 2)
                if (ch == 0xFFFF || ch == 0) break
                append(Gen5Text.char(ch))
            }
        }
    // The party fields carry no checksum: a level, HP or status no Pokémon has is a read gone wrong (a Platinum party
    // showed a status nobody had now and then, outside battle).
    val gen5 = size != GEN4_MON_SIZE
    fun sane(p: ByteArray) = u8(p, 4) in 1..100 && u16(p, 8) in 1..999 && u16(p, 6) <= u16(p, 8) && dsStatusValid(u32(p, 0), gen5)
    val plainParty = raw.copyOfRange(off + GEN4_BOX_SIZE, off + size)
    val party = (if (decrypted and 1 != 0) plainParty.takeIf(::sane)
        else gen4Crypt(raw, off + GEN4_BOX_SIZE, size - GEN4_BOX_SIZE, personality).takeIf(::sane)
            ?: plainParty.takeIf(::sane)) ?: return null
    return Mon(
        species = formSpecies?.invoke(species, flags ushr 3) ?: species,
        level = u8(party, 4),
        hp = u16(party, 6),
        maxHp = u16(party, 8),
        status = if (gen5) gen5StatusBits(u32(party, 0)) else u32(party, 0),
        moves = IntArray(4) { u16(blocks, b + it * 2) },
        pp = IntArray(4) { u8(blocks, b + 8 + it) },
        genderSymbol = when {
            flags and 4 != 0 -> GENDER_SYMBOL_NONE
            flags and 2 != 0 -> GENDER_SYMBOL_FEMALE
            else -> GENDER_SYMBOL_MALE
        },
        exp = u32(blocks, a + 8),
        personality = personality,
        isEgg = (ivWord ushr 30) and 1L != 0L,
        // Shiny: the trainer ID and secret ID (block A +4: the record's +0x0C) XORed with the personality's halves under 8 (Gen 4 and 5).
        shiny = (ivWord ushr 30) and 1L == 0L && gen45Shiny(personality, u32(blocks, a + 4)),
        heldItem = u16(blocks, a + 2),
        nickname = nicknameTransform(nickname).takeIf { it.isNotBlank() },
        stats = MonStats(
            // Gen 3's IV word and order: HP, ATTACK, DEFENSE, SPEED, SP. ATK, SP. DEF, five bits each.
            ivs = List(6) { ((ivWord shr (5 * it)) and 0x1F).toInt() },
            evs = List(6) { u8(blocks, a + 0x10 + it) },
            // Gen 4's nature is the personality's; Gen 5 keeps its own byte (block B +0x19), which can differ from it.
            nature = if (size == GEN4_MON_SIZE) (personality % 25).toInt() else u8(blocks, b + 0x19).takeIf { it < 25 } ?: (personality % 25).toInt(),
            // Max HP, then the party fields' ATTACK, DEFENSE, SPEED, SP. ATK, SP. DEF.
            stats = List(6) { u16(party, 8 + 2 * it) },
        ).takeIf { (ivWord ushr 30) and 1L == 0L },
    )
}

/** What SHINY ODDS ([ShinyOdds.DsRoller]) needs of a Gen 4 / 5 record: its personality, species, OT ID and egg bit. */
class Gen4RecordFacts(val personality: Long, val species: Int, val otId: Long, val isEgg: Boolean)

/** [record]'s (a whole Gen 4 / 5 record, encrypted) facts; null while the game has it decrypted in place (the flags after
 * the personality) or when its checksum doesn't add up. */
fun gen4RecordFacts(record: ByteArray): Gen4RecordFacts? {
    val blocks = gen4Blocks(record) ?: return null
    val a = blocks.second.indexOf('A') * 32
    val b = blocks.second.indexOf('B') * 32
    val species = u16(blocks.first, a)
    if (species == 0) return null
    return Gen4RecordFacts(u32(record, 0), species, u32(blocks.first, a + 4), (u32(blocks.first, b + 0x10) ushr 30) and 1L != 0L)
}

/** The decrypted blocks (still in their shuffled order) and that order, if the flags are clear and the checksum holds. */
private fun gen4Blocks(record: ByteArray): Pair<ByteArray, String>? {
    if (record.size < GEN4_BOX_SIZE || u16(record, 4) != 0) return null
    val personality = u32(record, 0)
    val checksum = u16(record, 6)
    val blocks = gen4Crypt(record, 8, 0x80, checksum.toLong())
    var sum = 0
    for (i in 0 until 0x80 step 2) sum += u16(blocks, i)
    if (sum and 0xFFFF != checksum) return null
    return blocks to GEN4_BLOCK_ORDERS[(((personality ushr 13) and 0x1F) % 24).toInt()]
}

/**
 * [record] (a whole Gen 4 / 5 record: 236 / 220 bytes, encrypted) under the personality [newPersonality]: its four blocks
 * moved to the new personality's order and encrypted again with the same checksum (their contents, and so the checksum, don't
 * change), its party fields encrypted again with the new personality. Null where [gen4RecordFacts] would be.
 */
fun gen4WithPersonality(record: ByteArray, newPersonality: Long): ByteArray? {
    val (blocks, oldOrder) = gen4Blocks(record) ?: return null
    val personality = u32(record, 0)
    val newOrder = GEN4_BLOCK_ORDERS[(((newPersonality ushr 13) and 0x1F) % 24).toInt()]
    val shuffled = ByteArray(0x80)
    for ((slot, c) in newOrder.withIndex()) blocks.copyInto(shuffled, slot * 32, oldOrder.indexOf(c) * 32, oldOrder.indexOf(c) * 32 + 32)
    val party = gen4Crypt(record, GEN4_BOX_SIZE, record.size - GEN4_BOX_SIZE, personality)
    val out = record.copyOf()
    for (i in 0 until 4) out[i] = (newPersonality ushr (8 * i)).toByte()
    gen4Crypt(shuffled, 0, 0x80, u16(record, 6).toLong()).copyInto(out, 8)
    gen4Crypt(party, 0, party.size, newPersonality).copyInto(out, GEN4_BOX_SIZE)
    return out
}

/**
 * [record] (a whole Gen 4 / 5 record, encrypted) with its friendship (block A +0x0C, an Egg's cycles left) set to [value]:
 * the blocks' checksum worked out again and the blocks encrypted with it, the party fields as they were. Null where
 * [gen4RecordFacts] would be.
 */
fun gen4WithFriendship(record: ByteArray, value: Int): ByteArray? {
    val (blocks, order) = gen4Blocks(record) ?: return null
    blocks[order.indexOf('A') * 32 + 0x0C] = value.toByte()
    var sum = 0
    for (i in 0 until 0x80 step 2) sum += u16(blocks, i)
    val out = record.copyOf()
    out[6] = sum.toByte()
    out[7] = (sum shr 8).toByte()
    gen4Crypt(blocks, 0, 0x80, (sum and 0xFFFF).toLong()).copyInto(out, 8)
    return out
}

/** [record]'s friendship (an Egg's cycles left), or null where [gen4RecordFacts] would be. */
fun gen4Friendship(record: ByteArray): Int? {
    val (blocks, order) = gen4Blocks(record) ?: return null
    return u8(blocks, order.indexOf('A') * 32 + 0x0C)
}

/** A nickname's characters in the record (POKEMON_NAME_LENGTH + 1). */
private const val NICKNAME_CHARS = 11

/** Each party slot's last read that decoded ([readGen4Telemetry]). */
private val lastGoodParty = arrayOfNulls<Mon>(PARTY_SIZE)

/** The battle's own party's, the same way ([gen4BattleParty]). */
private val lastGoodBattleParty = arrayOfNulls<Mon>(PARTY_SIZE)

private fun inMain(p: Long) = p in MAIN_RAM until MAIN_RAM_END

/** BATTLE_TYPE_TRAINER / BATTLE_TYPE_DOUBLES (constants/battle.h). */
private const val GEN4_BATTLE_TRAINER = 1L
private const val GEN4_BATTLE_DOUBLES = 2L
/** A link battle, a multi battle, an AI partner: the second Pokemon isn't the player's, or the party screen is another. */
private const val GEN4_BATTLE_PARTNER = 0x4L or 0x8L or 0x40L
private const val GEN4_BATTLE_TUTORIAL = 0x400L   // pret: BATTLE_TYPE_CATCH_TUTORIAL

/** One BattleMon (battle/battle_mon.h, plaintext): what the battle screens show, with its stats and stages. [maxSpecies]
 * the game's ([Gen4Config.maxSpecies]): Heartfelt Gold's Pokemon past ARCEUS were dropped at 493, and with them their moves
 * on the battle buttons (Discord, 2026-12-04). [formSpecies] ([Gen4Config.formSpecies]): its form's own id (the low five
 * bits of +0x26), where the game has ids for them. */
private fun decodeGen4BattleMon(b: ByteArray, o: Int, maxSpecies: Int, formSpecies: ((Int, Int) -> Int)?): BattleMon {
    val species = u16(b, o)
    if (species !in 1..maxSpecies) return EMPTY_BATTLE_MON
    return BattleMon(
        species = formSpecies?.invoke(species, u8(b, o + 0x26) and 0x1F) ?: species,
        level = u8(b, o + 0x34),
        type1 = u8(b, o + 0x24),
        type2 = u8(b, o + 0x25),
        hp = u32(b, o + 0x4C).toInt().coerceAtLeast(0),
        maxHp = u32(b, o + 0x50).toInt(),
        status1 = u32(b, o + 0x6C),
        moves = IntArray(4) { u16(b, o + 0x0C + it * 2) },
        pp = IntArray(4) { u8(b, o + 0x2C + it) },
        ability = u8(b, o + 0x27),
        item = u16(b, o + 0x78),
        // attack, defense, speed, sp. attack, sp. defense: Gen 3's order
        stats = IntArray(5) { u16(b, o + 2 + it * 2) },
        // statBoosts[8] starts with HP's (never used): the seven the companion shows, 6 = unchanged
        statStages = IntArray(7) { u8(b, o + 0x19 + it) },
    )
}

/** Gen 4 / 5's shiny rule: (trainer ID ^ secret ID ^ the personality's two halves) < 8. */
fun gen45Shiny(personality: Long, otId: Long): Boolean =
    ((otId and 0xFFFF) xor (otId ushr 16) xor (personality and 0xFFFF) xor ((personality ushr 16) and 0xFFFF)) < 8

/** The battle running now ([Gen4Battle]): its battlers (and their personalities), the foe's party, whether it's a
 * trainer's / a double. */
internal class Gen4BattleRead(
    val mons: List<BattleMon>, val personalities: List<Long>, val foes: List<Mon>, val trainer: Boolean, val doubles: Boolean,
    /** The player's battler the game is asking about, where the engine says ([BATTLE_POS_PLAYER_LEFT] / [BATTLE_POS_PLAYER_RIGHT]). */
    val asking: Int? = null,
    /** What the ball throw reads beside the battlers, where [Gen4Battle.catchFamily] is set. */
    val throwState: Gen4ThrowState? = null,
    /** The catching lesson: somebody else's battle. */
    val tutorial: Boolean = false,
    /** Origin HeartGold's live numbers for the player's party, by the save's order (retail updates its records itself). */
    val own: List<Gen4LiveMon?> = emptyList(),
)

/** A battle on Black 2's engine ([Gen4Config.gen5Battle]) as this reader's: the battlers' personalities are their party
 * records', by the places they came from. */
private fun Gen5BattleRead.asGen4(party: List<Mon>): Gen4BattleRead = Gen4BattleRead(
    mons,
    places.mapIndexed { i, at -> (if (i % 2 == 0) party else foes).getOrNull(at)?.takeIf { mons[i].species != 0 }?.personality ?: 0L },
    foes, trainer, doubles,
)

/** What an Origin HeartGold battle object says about one party member. */
internal class Gen4LiveMon(val personality: Long, val level: Int, val hp: Int, val maxHp: Int, val status: Long)

/** The BattleSystem / BattleContext numbers a Gen 4 ball throw reads ([CatchRead]'s DS fields). */
internal class Gen4ThrowState(
    val family: CatchFamily, val battleType: Int, val totalTurns: Int, val safariStage: Int, val terrain: Int,
    val timeOfDay: Int, val safariBalls: Int, val fishing: Boolean?,
    /** Origin HeartGold's battle objects say these themselves ([Gen4ManagedBattle]); -1 = read from the cart's pages. */
    val foeGender: Int = -1, val playerGender: Int = -1, val baseSpeed: Int = -1, val weightHg: Int = -1,
    val statusSlot: Int = -1, val badges: Int = -1,
    /** The objects the capture routine reads, where they aren't the battlers the companion shows. */
    val foe: Gen4ThrowMon? = null, val player: Gen4ThrowMon? = null,
)

internal class Gen4ThrowMon(val species: Int, val level: Int, val hp: Int, val maxHp: Int, val type1: Int, val type2: Int)

/**
 * The battle's input state for BATTLE BUTTONS ([BATTLE_INPUT_*]), where [Gen4Battle.offBattleInput] is known: while the
 * controller waits for the player (command 5, SELECTION_SCREEN_INPUT), battler 0's selection step says which panel -
 * battle_controller_player.c's SSI states: 1 / 2 the commands, 3 / 4 the moves, 5 / 6 a double battle's target screen,
 * 7 / 8 the bag, 9 / 10 the party (headless on HeartGold: 1, 4, 6, 8, 10) - and the touch screen's panel has to be drawn
 * for a pick to land. The target screen draws no panel text, so it's taken as it is (its boxes took a tap 6 frames after
 * the move's, headless; [com.pokedaisy.app.NdsBattleTaps.selectTarget] waits that long). Anything else in a battle is
 * BUSY; no battle is NONE.
 */
fun readGen4BattleInput(r: MemoryReader, b: Gen4Battle): Int = readGen4BattleInputAt(r, b).second

/**
 * [readGen4BattleInput] with the player's battler the game is asking ([BATTLE_POS_PLAYER_LEFT], or
 * [BATTLE_POS_PLAYER_RIGHT] in a double battle once the first has picked: BattleContext.curCommandState holds a byte a
 * battler, and the second stays at INIT until the first is END). BATTLE BUTTONS' strip showed the first Pokemon's
 * moves and name again for the second (a player's report, 1.7.0 beta 1).
 */
fun readGen4BattleInputAt(r: MemoryReader, b: Gen4Battle): Pair<Int, Int> {
    if (b.offBattleInput == 0) return BATTLE_POS_PLAYER_LEFT to BATTLE_INPUT_NONE
    val bs = gen4BattleSystem(r, b) ?: return BATTLE_POS_PLAYER_LEFT to BATTLE_INPUT_NONE
    val ctx = u32(r.readCoreMemory(bs + b.offBattleCtx, 4), 0)
    if (!inMain(ctx)) return BATTLE_POS_PLAYER_LEFT to BATTLE_INPUT_NONE
    val head = r.readCoreMemory(ctx, b.offCommand + 4)
    if (u32(head, b.offCommand) != GEN4_COMMAND_SELECTING) return BATTLE_POS_PLAYER_LEFT to BATTLE_INPUT_BUSY
    val input = u32(r.readCoreMemory(bs + b.offBattleInput, 4), 0)
    val shown = inMain(input) && inMain(u32(r.readCoreMemory(input + b.offPanelShown, 4), 0))
    val battler = if (u8(head, BATTLE_POS_PLAYER_LEFT) !in 1..10 && u8(head, BATTLE_POS_PLAYER_RIGHT) in 1..10) BATTLE_POS_PLAYER_RIGHT
        else BATTLE_POS_PLAYER_LEFT
    return battler to when (u8(head, battler)) {
        1, 2 -> if (shown) BATTLE_INPUT_ACTION_SELECT else BATTLE_INPUT_BUSY
        3, 4 -> if (shown) BATTLE_INPUT_MOVE_SELECT else BATTLE_INPUT_BUSY
        5, 6 -> BATTLE_INPUT_TARGET_SELECT
        7, 8 -> BATTLE_INPUT_BAG_OPEN
        9, 10 -> BATTLE_INPUT_PARTY_OPEN
        else -> BATTLE_INPUT_BUSY
    }
}

/**
 * Origin HeartGold's battle panels as [readGen4BattleInput]'s states, by the handler the panel object runs while the
 * touch controller waits (headless, a wild and a trainer battle). Not by the panel's id at +0x580: the bag and the party
 * share one, and on the way back to the commands after a turn it still reads the moves' (then the party's) for a few
 * frames while the commands' handler runs, so a move tapped then would land on the command panel. A double battle's target
 * screen keeps the moves' handler with the panel id 5 (the moves' is 2), from the move's tap until a box or CANCEL is
 * tapped (headless, frame by frame).
 */
fun readManagedBattleInput(r: MemoryReader, b: Gen4ManagedBattle): Int {
    val mgr = u32(r.readCoreMemory(b.managerPtr, 4), 0)
    if (!inMain(mgr)) return BATTLE_INPUT_NONE
    val head = r.readCoreMemory(mgr + b.offPanels, 8)
    val panels = u32(head, 0)
    val ui = u32(head, b.offBattleUi - b.offPanels)
    if (!inMain(ui) || !inMain(panels)) return BATTLE_INPUT_BUSY
    if (u32(r.readCoreMemory(ui + b.offUiHandler, 4), 0) == 0L) return BATTLE_INPUT_BUSY
    return when (u32(r.readCoreMemory(panels + b.offPanelFn, 4), 0)) {
        ORIGIN_COMMANDS_FN -> BATTLE_INPUT_ACTION_SELECT
        ORIGIN_MOVES_FN ->
            if (u32(r.readCoreMemory(panels + b.offPanelId, 4), 0) == ORIGIN_TARGET_PANEL) BATTLE_INPUT_TARGET_SELECT
            else BATTLE_INPUT_MOVE_SELECT
        ORIGIN_BAG_FN -> BATTLE_INPUT_BAG_OPEN
        ORIGIN_PARTY_FN -> BATTLE_INPUT_PARTY_OPEN
        else -> BATTLE_INPUT_BUSY
    }
}

/**
 * Whether the battle panel [readManagedBattleInput] reports takes a tap yet. Its handler runs from the first frame of its
 * slide, and the game drops a tap until the slide ends: 1 to 6 frames on the moves, 15 to 18 on the commands after a turn, up
 * to 39 in a double (headless: a tap on the first frame this is true was always taken, one a frame earlier almost never).
 */
fun managedPanelTakesTaps(r: MemoryReader, b: Gen4ManagedBattle): Boolean {
    if (b.touchMenuPtr == 0L) return true
    val menu = u32(r.readCoreMemory(b.touchMenuPtr, 4), 0)
    if (!inMain(menu)) return false
    val head = r.readCoreMemory(menu + b.offTouchWait, b.offTouchReady - b.offTouchWait + 1)
    return u32(head, 0) != 0L && u8(head, b.offTouchReady - b.offTouchWait) == 1
}

/** Origin HeartGold v4.0.3's panel handlers ([readManagedBattleInput]); pk_nds_field.cpp's ORIGIN_HEARTGOLD config has
 * the first two. */
const val ORIGIN_COMMANDS_FN = 0x02202445L
const val ORIGIN_MOVES_FN = 0x02202F4DL
const val ORIGIN_BAG_FN = 0x02202955L
const val ORIGIN_PARTY_FN = 0x0220270DL
/** The panel id ([Gen4ManagedBattle.offPanelId]) while the moves' handler runs a double battle's target screen. */
private const val ORIGIN_TARGET_PANEL = 5L

/** Whether the battle is a double whose party screen is read here: HeartGold's ([Gen4Battle.offSwitchPick]), both Pokémon on
 * the near side the player's own. */
fun gen4DoublePlayed(r: MemoryReader, b: Gen4Battle): Boolean {
    if (b.offSwitchPick == 0) return false
    val bs = gen4BattleSystem(r, b) ?: return false
    val type = u32(r.readCoreMemory(bs + b.offBattleType, 4), 0)
    return type and GEN4_BATTLE_DOUBLES != 0L && type and GEN4_BATTLE_PARTNER == 0L
}

/** The party index the first Pokémon makes way for this turn while the second is asked, or -1. */
fun gen4SwitchPick(r: MemoryReader, b: Gen4Battle): Int {
    if (!gen4DoublePlayed(r, b)) return -1
    val ctx = gen4BattleSystem(r, b)?.let { u32(r.readCoreMemory(it + b.offBattleCtx, 4), 0) } ?: return -1
    if (!inMain(ctx)) return -1
    return u8(r.readCoreMemory(ctx + b.offSwitchPick, 1), 0).takeIf { it < PARTY_SIZE } ?: -1
}

/**
 * POKéMON on a DS battle's touch screen: where its party screen shows the Pokémon with [personality] (0 top left, 1 top
 * right, then down), or null - no battle, a double (its screen has two sides), a personality not in the battle's party, or
 * the one already out (place 0). The battle's own party (BattleSystem.parties[0], the save's order) gives its index,
 * BattleContext.partyOrder[0] where that index sits now. [slot]: its place in the companion's
 * party (the save's order, which the battle's party keeps), which tells Pokémon with one personality apart (0, on ones made
 * outside the game); -1 = the first with it.
 */
fun gen4SwitchSlot(r: MemoryReader, b: Gen4Battle, personality: Long, slot: Int = -1): Int? {
    val bs = gen4BattleSystem(r, b) ?: return null
    val head = r.readCoreMemory(bs + b.offBattleType, b.offParties + 16 - b.offBattleType)
    val double = u32(head, 0) and GEN4_BATTLE_DOUBLES != 0L
    if (double && !gen4DoublePlayed(r, b)) return null
    val ctx = u32(head, b.offBattleCtx - b.offBattleType)
    val party = u32(head, b.offParties - b.offBattleType)
    if (!inMain(ctx) || !inMain(party)) return null
    val count = u32(r.readCoreMemory(party + 4, 4), 0).toInt().coerceIn(0, PARTY_SIZE)
    val raw = r.readCoreMemory(party + 8, PARTY_SIZE * GEN4_MON_SIZE)
    val index = partyIndex(raw, count, GEN4_MON_SIZE, personality, slot) ?: return null
    if (double && index == gen4SwitchPick(r, b)) return null
    val order = r.readCoreMemory(ctx + b.offPartyOrder, PARTY_SIZE)
    // The battle's order is the party shuffled: anything else (a hack whose BattleContext moved) would tap a wrong panel.
    if ((0 until count).map { order[it].toInt() }.sorted() != (0 until count).toList()) return null
    val place = (0 until PARTY_SIZE).firstOrNull { order[it].toInt() == index } ?: return null
    return place.takeIf { it > if (double) 1 else 0 }
}

/** The Pokémon with [personality] among [raw]'s [count] records of [size] bytes: the one at [slot] if it has it, else the first. */
internal fun partyIndex(raw: ByteArray, count: Int, size: Int, personality: Long, slot: Int): Int? =
    (0 until count).filter { u32(raw, it * size) == personality }.let { same -> slot.takeIf { it in same } ?: same.firstOrNull() }

/** The battle bag's memory of its Poke Balls pocket ([gen4BallCursor]): the page it opens on and the last item a battle used
 * from the bag, with that item's pocket (2 = Poke Balls). */
data class Gen4BallCursor(val page: Int, val lastUsedItem: Int, val lastUsedPocket: Int, val pageKnown: Boolean = true)

/**
 * The bag's BagCursor (bag.h): the field's part (scroll[8], index[8], pocket, padding: 0x14 bytes), then the battle bag's
 * scroll[5] (its pages, the Poke Balls pocket's third), index[5], lastUsedItemID, lastUsedCategory. The battle bag reads it as it
 * opens and writes it back as it closes. Null where it isn't mapped ([Gen4Battle.offBagCursor]) or doesn't read right.
 */
fun gen4BallCursor(r: MemoryReader, b: Gen4Battle): Gen4BallCursor? {
    if (b.offBagCursor == 0) return null
    val fs = u32(r.readCoreMemory(b.fieldSystemPtr, 4), 0)
    if (!inMain(fs)) return null
    val cursor = u32(r.readCoreMemory(fs + b.offBagCursor, 4), 0)
    if (!inMain(cursor)) return null
    val raw = r.readCoreMemory(cursor + BAG_CURSOR_BATTLE, 0x0E)
    if (raw.size < 0x0E) return null
    val pocket = u16(raw, 0x0C)
    if (pocket > BATTLE_POCKET_LAST) return null
    return Gen4BallCursor(page = raw[BATTLE_POCKET_BALLS].toInt() and 0xFF, lastUsedItem = u16(raw, 0x0A), lastUsedPocket = pocket,
        pageKnown = b.bagPageKnown)
}

private const val BAG_CURSOR_BATTLE = 0x14
/** The battle bag's pockets: HP / PP, status, Poke Balls, battle items. */
const val BATTLE_POCKET_BALLS = 2
private const val BATTLE_POCKET_LAST = 3

/** CONTROLLER_COMMAND_SELECTION_SCREEN_INPUT. */
private const val GEN4_COMMAND_SELECTING = 5L

/** The running battle's BattleSystem (the field's child process's data), or null. */
internal fun gen4BattleSystem(r: MemoryReader, b: Gen4Battle): Long? {
    val fs = u32(r.readCoreMemory(b.fieldSystemPtr, 4), 0)
    if (!inMain(fs)) return null
    val pm = u32(r.readCoreMemory(fs, 4), 0)
    if (!inMain(pm)) return null
    val child = u32(r.readCoreMemory(pm + b.offChild, 4), 0)
    if (!inMain(child)) return null
    if (u32(r.readCoreMemory(child, 4), 0) != u32(r.readCoreMemory(b.battleTemplate, 4), 0)) return null
    if (gen4BattleEvolving(r, child)) return null
    return u32(r.readCoreMemory(child + b.offAppData, 4), 0).takeIf { inMain(it) }
}

/** The battle's app on to evolution (its OverlayManager state, +0x14, 13 or 14: Platinum's CHECK / WAIT_FOR_EVOLUTION,
 * HeartGold's EVOLUTION_INIT / MAIN): its BattleSystem is freed by then, so there's no battle to read (pk_nds_field.cpp's
 * battleEvolving, the same rule). */
private fun gen4BattleEvolving(r: MemoryReader, child: Long): Boolean =
    u32(r.readCoreMemory(child + 0x14, 4), 0).let { it == 13L || it == 14L }

/**
 * The player's party as the battle has it (BattleSystem.parties[0], the save's order), where HP, status and level change while
 * the save's party keeps them from before the battle. Read twice like the save's ([readGen4Telemetry]); a place that doesn't
 * read keeps its last good one of the same Pokémon, else null.
 */
internal fun gen4BattleParty(r: MemoryReader, b: Gen4Battle, maxSpecies: Int, formSpecies: ((Int, Int) -> Int)?): List<Mon?> {
    val bs = gen4BattleSystem(r, b) ?: return emptyList()
    val party = u32(r.readCoreMemory(bs + b.offParties, 4), 0)
    if (!inMain(party)) return emptyList()
    val count = u32(r.readCoreMemory(party + 4, 4), 0).toInt().coerceIn(0, PARTY_SIZE)
    val raw = r.readCoreMemory(party + 8, PARTY_SIZE * GEN4_MON_SIZE)
    val again = r.readCoreMemory(party + 8, PARTY_SIZE * GEN4_MON_SIZE)
    return List(count) { slot ->
        val off = slot * GEN4_MON_SIZE
        val steady = (off until off + GEN4_MON_SIZE).all { raw[it] == again[it] }
        val mon = if (steady) decodeGen4PartyMon(raw, off, maxSpecies, formSpecies = formSpecies) else null
        mon?.also { lastGoodBattleParty[slot] = it } ?: lastGoodBattleParty[slot]?.takeIf { it.personality == u32(raw, off) }
    }
}

/** The save's party with the battle's HP, status, level and stats ([own], [gen4BattleParty]) where a place holds the same Pokémon. Not
 * where the battle set the level lower (a facility's): the save's level and stats stay together, as in Gen 5's withBattle. */
internal fun List<Mon?>.withGen4Battle(own: List<Mon?>): List<Mon> = mapIndexedNotNull { i, m ->
    if (m == null) return@mapIndexedNotNull null
    fun same(o: Mon?) = o != null && o.personality == m.personality && o.species == m.species && o.level >= m.level
    // Its own place first: a party can hold several with one personality (0).
    (own.getOrNull(i)?.takeIf(::same) ?: own.firstOrNull(::same))
        ?.let { m.copy(level = it.level, hp = it.hp, maxHp = it.maxHp, status = it.status, stats = it.stats) } ?: m
}

/** A party with an Origin HeartGold battle's HP, status and level ([live], by the party's own order). */
internal fun List<Mon?>.withManagedBattle(live: List<Gen4LiveMon?>): List<Mon> = withGen4Battle(mapIndexed { i, m ->
    live.getOrNull(i)?.takeIf { it.personality == m?.personality }
        ?.let { m?.copy(level = it.level, hp = it.hp, maxHp = it.maxHp, status = it.status) }
})

/** The status bits of a [Gen4ManagedBattle] object's condition slots: paralysis, sleep, freeze, burn, poison. */
private val MANAGED_STATUS = longArrayOf(0x40, 0x01, 0x20, 0x10, 0x08)

/** The slot (1..5, [MANAGED_STATUS]'s order) a battle object's condition is in, 0 = none. */
private fun managedStatusSlot(o: ByteArray, b: Gen4ManagedBattle): Int =
    (1..5).firstOrNull { u32(o, b.objConditions + (it - 1) * 8) and 7L != 0L } ?: 0

private fun managedStatus(o: ByteArray, b: Gen4ManagedBattle): Long =
    managedStatusSlot(o, b).let { if (it == 0) 0L else MANAGED_STATUS[it - 1] }

/** Convert the game's slot to the displayed index only after accounting for unreadable save records. */
internal fun List<Mon?>.gen4VisibleSlot(slot: Int): Int {
    if (getOrNull(slot) == null) return -1
    return (0 until slot).count { this[it] != null }
}

/** Null when there's no battle (the field, a menu, the moments before its BattleSystem exists). */
private fun readGen4Battle(r: MemoryReader, b: Gen4Battle, maxSpecies: Int, formSpecies: ((Int, Int) -> Int)?): Gen4BattleRead? {
    val bs = gen4BattleSystem(r, b) ?: return null
    val head = r.readCoreMemory(bs + b.offBattleType, b.offParties + 16 - b.offBattleType)
    val type = u32(head, 0)
    val ctx = u32(head, b.offBattleCtx - b.offBattleType)
    if (!inMain(ctx)) return null
    val raw = r.readCoreMemory(ctx + b.offBattleMons, 4 * b.battleMonSize)
    val mons = List(4) { decodeGen4BattleMon(raw, it * b.battleMonSize, maxSpecies, formSpecies) }
    val personalities = List(4) { u32(raw, it * b.battleMonSize + 0x68) }
    // parties[1]: the foe's side (a wild Pokémon's too), the same Party struct as the save's
    val foeParty = u32(head, b.offParties + 4 - b.offBattleType)
    val foes = if (inMain(foeParty)) {
        val count = u32(r.readCoreMemory(foeParty + 4, 4), 0).toInt().coerceIn(0, PARTY_SIZE)
        val foeRaw = r.readCoreMemory(foeParty + 8, PARTY_SIZE * GEN4_MON_SIZE)
        (0 until count).mapNotNull { decodeGen4PartyMon(foeRaw, it * GEN4_MON_SIZE, maxSpecies, formSpecies = formSpecies) }
    } else emptyList()
    val throwState = b.catchFamily?.takeIf { DsCatchCode.proven(r, it) }?.let { family -> readThrowState(r, b, family, bs, ctx, type) }
    return Gen4BattleRead(
        mons, personalities, foes, type and GEN4_BATTLE_TRAINER != 0L, type and GEN4_BATTLE_DOUBLES != 0L, tutorial = type and GEN4_BATTLE_TUTORIAL != 0L, throwState = throwState,
    )
}

/**
 * What the retail throw reads beside the battlers, or null when a number is outside what the games use (the line is left
 * out rather than guessed): the terrain (TERRAIN_MAX 24 in both), the time of day (0..4), the turn count and, in a Safari
 * battle, the foe's stage (0..12) and the balls left (the zones hand out 30). Outside the Safari Zone those two aren't used.
 */
private fun readThrowState(r: MemoryReader, b: Gen4Battle, family: CatchFamily, bs: Long, ctx: Long, type: Long): Gen4ThrowState? {
    val sys = r.readCoreMemory(bs + b.offTerrain, b.offSafariBalls + 4 - b.offTerrain)
    val terrain = u32(sys, 0).takeIf { it < 24 } ?: return null
    val time = u32(sys, b.offTimeOfDay - b.offTerrain).takeIf { it <= 4 } ?: return null
    val turns = u32(r.readCoreMemory(ctx + b.offTotalTurns, 4), 0).takeIf { it <= 0xFFFF } ?: return null
    val safari = type and Gen4CatchRules.BATTLE_TYPE_SAFARI.toLong() != 0L
    val stage = if (safari) u8(r.readCoreMemory(ctx + b.offSafariStage, 1), 0).takeIf { it <= 12 } ?: return null else -1
    val balls = if (safari) u32(sys, b.offSafariBalls - b.offTerrain).takeIf { it <= 30 } ?: return null else -1L
    val fishing = if (b.offFishing >= 0) (u32(r.readCoreMemory(bs + b.offFishing, 4), 0) and 0x8L) != 0L else null
    return Gen4ThrowState(
        family, type.toInt(), totalTurns = turns.toInt(), safariStage = stage, terrain = terrain.toInt(), timeOfDay = time.toInt(),
        safariBalls = balls.toInt(), fishing = fishing,
    )
}

/** A [Gen4ManagedBattle]'s battle now, or null outside one. */
internal fun readManagedBattle(r: MemoryReader, b: Gen4ManagedBattle, cfg: Gen4Config): Gen4BattleRead? {
    val fs = u32(r.readCoreMemory(b.fieldSystemPtr, 4), 0)
    if (!inMain(fs)) return null
    val child = u32(r.readCoreMemory(u32(r.readCoreMemory(fs, 4), 0) + 4, 4), 0)
    if (!inMain(child) || u32(r.readCoreMemory(child, 4), 0) != u32(r.readCoreMemory(b.battleTemplate, 4), 0)) return null
    if (gen4BattleEvolving(r, child)) return null
    val mgr = u32(r.readCoreMemory(b.managerPtr, 4), 0)
    if (!inMain(mgr)) return null
    val head = r.readCoreMemory(mgr, b.offParties + 16)
    val setup = u32(head, b.offSetup)
    val type = if (inMain(setup)) u32(r.readCoreMemory(setup, 4), 0) else 0L
    fun obj(base: Int, slot: Int): Pair<BattleMon, Long>? {
        if (slot !in 0 until PARTY_SIZE) return null
        val p = u32(head, base + slot * 4)
        if (!inMain(p)) return null
        val o = r.readCoreMemory(p, b.objSize)
        val species = u16(o, b.objSpecies)
        if (species == 0 || species > cfg.maxSpecies) return null
        val record = u32(o, b.objRecord)
        val mon = if (inMain(record)) decodeGen4PartyMon(r.readCoreMemory(record, GEN4_MON_SIZE), 0, cfg.maxSpecies, formSpecies = cfg.formSpecies) else null
        // Its order: Attack, Defense, Sp. Atk, Sp. Def, Speed - the companion's: Attack, Defense, Speed, Sp. Atk, Sp. Def.
        val st = IntArray(5) { u16(o, b.objStats + it * 2) }
        val sg = IntArray(7) { u8(o, b.objStages + it) }
        return BattleMon(
            species = species,
            level = u8(o, b.objLevel),
            type1 = u8(o, b.objTypes),
            type2 = u8(o, b.objTypes + 1),
            hp = u16(o, b.objHp),
            maxHp = u16(o, b.objMaxHp),
            status1 = managedStatus(o, b),
            moves = IntArray(4) { u16(o, b.objMoves + it * b.objMoveStride + 2) },
            pp = IntArray(4) { u8(o, b.objMoves + it * b.objMoveStride + 4) },
            ability = u16(o, b.objAbility),
            item = u16(o, b.objItem),
            stats = intArrayOf(st[0], st[1], st[4], st[2], st[3]),
            statStages = intArrayOf(sg[0], sg[1], sg[4], sg[2], sg[3], sg[5], sg[6]),
            // A partner's Pokémon is in neither party the telemetry matches shinies against.
            shiny = mon?.shiny == true,
        ) to (mon?.personality ?: 0L)
    }
    val doubles = type and GEN4_BATTLE_DOUBLES != 0L
    val foes = u8(head, b.offFoeCount).coerceIn(0, PARTY_SIZE)
    val partner = doubles && u8(head, b.offPartnerCount) > 0
    val foe2 = doubles && u8(head, b.offFoe2Count) > 0
    val battlers = listOf(
        obj(b.offPlayerObjs, 0),
        obj(b.offFoeObjs, 0),
        if (partner) obj(b.offPartnerObjs, 0) else if (doubles) obj(b.offPlayerObjs, 1) else null,
        if (foe2) obj(b.offFoe2Objs, 0) else if (doubles && foes > 1) obj(b.offFoeObjs, 1) else null,
    )
    // Both sides' party records (the save's order) keep their pre-battle HP; every member's battle object has the live
    // numbers, in the battle's order.
    // [hpObjs]: the set HP is read from, place by place, where it holds the same Pokémon as [objs].
    fun live(objs: Int, party: Long, hpObjs: Int = objs): List<Gen4LiveMon?> {
        val out = arrayOfNulls<Gen4LiveMon>(PARTY_SIZE)
        for (i in 0 until PARTY_SIZE) {
            val p = u32(head, objs + i * 4)
            if (!inMain(p)) continue
            val o = r.readCoreMemory(p, b.objSize)
            val record = u32(o, b.objRecord)
            val at = record - (party + 8)
            if (!inMain(record) || at < 0 || at % GEN4_MON_SIZE != 0L || at / GEN4_MON_SIZE >= PARTY_SIZE) continue
            val personality = u32(r.readCoreMemory(record, 4), 0)
            val other = u32(r.readCoreMemory(mgr + hpObjs + i * 4, 4), 0)
                .takeIf { hpObjs != objs && inMain(it) }?.let { r.readCoreMemory(it, b.objSize) }
            val shown = other?.takeIf {
                val its = u32(it, b.objRecord)
                u16(it, b.objSpecies) == u16(o, b.objSpecies) && u16(it, b.objMaxHp) != 0 && inMain(its) &&
                    u32(r.readCoreMemory(its, 4), 0) == personality
            } ?: o
            val maxHp = u16(shown, b.objMaxHp)
            if (maxHp == 0) continue
            out[(at / GEN4_MON_SIZE).toInt()] = Gen4LiveMon(
                personality, u8(o, b.objLevel), u16(shown, b.objHp), maxHp, managedStatus(o, b),
            )
        }
        return out.toList()
    }
    fun foeTeam(party: Long, objs: Int): List<Mon> {
        if (!inMain(party)) return emptyList()
        val count = u32(r.readCoreMemory(party + 4, 4), 0).toInt().coerceIn(0, PARTY_SIZE)
        val raw = r.readCoreMemory(party + 8, PARTY_SIZE * GEN4_MON_SIZE)
        return (0 until count).map { decodeGen4PartyMon(raw, it * GEN4_MON_SIZE, cfg.maxSpecies, formSpecies = cfg.formSpecies) }
            .withManagedBattle(live(objs, party))
    }
    val foeMons = foeTeam(u32(head, b.offParties + 4), b.offFoeObjs) +
        if (foe2) foeTeam(u32(head, b.offParties + 12), b.offFoe2Objs) else emptyList()
    // Whose command the panel is for: its Pokemon's battle object against the second's.
    val panels = u32(r.readCoreMemory(mgr + b.offPanels, 4), 0)
    val panelMon = if (doubles && inMain(panels)) u32(r.readCoreMemory(panels + b.offPanelMon, 4), 0) else 0L
    val asking = if (inMain(panelMon) && panelMon == u32(head, b.offPlayerObjs + 4)) BATTLE_POS_PLAYER_RIGHT
        else BATTLE_POS_PLAYER_LEFT
    val throwState = b.catchFamily?.let { family -> managedThrowState(r, b, cfg.badges, family, setup, type) }
    return Gen4BattleRead(
        battlers.map { it?.first ?: EMPTY_BATTLE_MON }, battlers.map { it?.second ?: 0L }, foeMons,
        type and GEN4_BATTLE_TRAINER != 0L, doubles, asking, throwState, // The game's own party screen takes HP from the second set (headless: a poke there shows, one to the first doesn't).
        own = live(b.offPlayerObjs, u32(head, b.offParties), hpObjs = b.offCatchPlayerObjs),
    )
}

/** What Origin HeartGold's throw reads beside the battlers: the foe's and the thrower's objects, the turns and the badges. */
private fun managedThrowState(
    r: MemoryReader, b: Gen4ManagedBattle, badgeBytes: Gen4BadgeBytes, family: CatchFamily, setup: Long, type: Long,
): Gen4ThrowState? {
    val mgr = u32(r.readCoreMemory(b.managerPtr, 4), 0)
    val sets = r.readCoreMemory(mgr + b.offCatchPlayerObjs, b.offCatchFoeObjs + 4 - b.offCatchPlayerObjs)
    val foe = u32(sets, b.offCatchFoeObjs - b.offCatchPlayerObjs)
    val mine = u32(sets, 0)
    if (!inMain(foe) || !inMain(mine) || !inMain(setup)) return null
    val o = r.readCoreMemory(foe, b.objSize)
    val m = r.readCoreMemory(mine, b.objSize)
    val slot = managedStatusSlot(o, b)
    val profile = u32(r.readCoreMemory(setup + b.offSetupProfile, 4), 0)
    val badges = if (inMain(profile)) {
        val p = r.readCoreMemory(profile, 0x20)
        badgeBytes.mask(p).countOneBits()
    } else -1
    return Gen4ThrowState(
        family, type.toInt(),
        totalTurns = u32(r.readCoreMemory(b.turnCounter, 4), 0).toInt(),
        safariStage = -1, terrain = -1, timeOfDay = -1, safariBalls = -1, fishing = null,
        foeGender = u8(o, b.objGender),
        playerGender = u8(m, b.objGender),
        baseSpeed = u8(o, b.objBaseSpeed),
        weightHg = u16(o, b.objWeight),
        statusSlot = slot,
        badges = badges,
        foe = Gen4ThrowMon(u16(o, b.objSpecies), u8(o, b.objLevel), u16(o, b.objHp), u16(o, b.objMaxHp), u8(o, b.objTypes), u8(o, b.objTypes + 1)),
        player = Gen4ThrowMon(u16(m, b.objSpecies), u8(m, b.objLevel), u16(m, b.objHp), u16(m, b.objMaxHp), u8(m, b.objTypes), u8(m, b.objTypes + 1)),
    )
}

/** Where the player is on the Town Map: their block, its place and the first-arrival flags (bit n = first arrival n). */
private class Gen4MapRead(val block: Pair<Int, Int>?, val place: Int, val live: Triple<Int, Int, Int>?, val firstArrivals: Long)

private fun readGen4TownMap(r: MemoryReader, t: Gen4TownMap, body: Long, locationOff: Int): Gen4MapRead {
    // The live map and position, while the field is up.
    var live: Triple<Int, Int, Int>? = null
    val fs = u32(r.readCoreMemory(t.fieldSystemPtr, 4), 0)
    if (inMain(fs)) {
        val loc = u32(r.readCoreMemory(fs + t.offLocation, 4), 0)
        val avatar = u32(r.readCoreMemory(fs + t.offPlayerAvatar, 4), 0)
        val obj = if (inMain(avatar)) u32(r.readCoreMemory(avatar + t.offAvatarMapObject, 4), 0) else 0L
        if (inMain(loc) && inMain(obj)) {
            val xz = r.readCoreMemory(obj + t.offObjectX, t.offObjectZ + 4 - t.offObjectX)
            live = Triple(u32(r.readCoreMemory(loc, 4), 0).toInt(), u32(xz, 0).toInt(), u32(xz, t.offObjectZ - t.offObjectX).toInt())
        }
    }
    val (header, x, z) = live ?: run {
        val saved = r.readCoreMemory(body + locationOff, 0x14)
        Triple(u32(saved, 0).toInt(), u32(saved, 8).toInt(), u32(saved, 12).toInt())
    }
    // On the overworld their own block; anywhere else (a house, a cave) the door they went in by, as the game's map does.
    val (bx, bz) = if (header in t.mainMatrixHeaders) x / 32 to z / 32 else {
        val exit = r.readCoreMemory(body + locationOff + t.offExitLocation, 0x14)
        u32(exit, 8).toInt() / 32 to u32(exit, 12).toInt() / 32
    }
    val block = (bx to bz).takeIf { bx in 0 until 30 && bz in 0 until 30 }
    val place = block?.let { (cx, cz) -> u16(t.grid, (cz * 30 + cx) * 2) }?.takeIf { it != 0xFFFF } ?: (t.headerPlaces[header] ?: -1)
    val flagsAt = body + t.varsOff + t.numVars * 2 + t.firstArrivalFlag / 8
    val bits = r.readCoreMemory(flagsAt, 8)
    val shift = t.firstArrivalFlag % 8
    var arrivals = 0L
    for (i in 0 until 56) {
        val bit = shift + i
        if ((u8(bits, bit / 8) shr (bit % 8)) and 1 != 0) arrivals = arrivals or (1L shl i)
    }
    return Gen4MapRead(block, place, live, arrivals)
}

/** The SaveData's body in main RAM, or -1 before the game has one (boot, title screen). */
private fun gen4Body(r: MemoryReader, cfg: Gen4Config): Long {
    val ptr = u32(r.readCoreMemory(cfg.saveDataPtr, 4), 0)
    return if (ptr in MAIN_RAM until MAIN_RAM_END - 0x20000) ptr + cfg.bodyOff else -1
}

/** Reads a single live Gen 4 party slot directly from main RAM (for emu-thread action validation). */
fun readGen4LivePartySlot(read: (Long, Int) -> ByteArray, cfg: Gen4Config, slot: Int): Mon? {
    if (slot !in 0 until PARTY_SIZE) return null
    val ptr = u32(read(cfg.saveDataPtr, 4), 0)
    if (ptr !in MAIN_RAM until MAIN_RAM_END - 0x20000) return null
    val body = ptr + cfg.bodyOff
    val partyHead = read(body + cfg.partyOff, 8)
    if (partyHead.size < 8) return null
    val count = u32(partyHead, 4).toInt().takeIf { it in 0..PARTY_SIZE } ?: return null
    if (slot >= count) return null
    val raw = read(body + cfg.partyOff + 8 + slot * GEN4_MON_SIZE, GEN4_MON_SIZE)
    if (raw.size < GEN4_MON_SIZE) return null
    return decodeGen4PartyMon(raw, 0, cfg.maxSpecies, GEN4_MON_SIZE, cfg.formSpecies)
}

fun readGen4Bag(r: MemoryReader, cfg: Gen4Config, body: Long): List<Item> {
    val raw = r.readCoreMemory(body + cfg.bagOff, cfg.pocketSizes.sum() * 4)
    val out = ArrayList<Item>()
    var slot = 0
    for ((p, size) in cfg.pocketSizes.withIndex()) {
        for (i in 0 until size) {
            val id = u16(raw, (slot + i) * 4)
            val qty = u16(raw, (slot + i) * 4 + 2)
            if (id != 0 && qty != 0) out += Item(id, qty, cfg.savePockets?.getOrNull(p) ?: cfg.itemPockets[id] ?: POCKET_ITEMS)
        }
        slot += size
    }
    return out
}

fun readGen4Telemetry(r: MemoryReader, cfg: Gen4Config): Telemetry {
    // The cart's move stats and effects for the battle's numbers (off the UI thread: the sample's decode).
    DsMoveStats.load()
    val body = gen4Body(r, cfg)
    if (body < 0) return emptyTelemetry()
    val partyHead = r.readCoreMemory(body + cfg.partyOff, 8)
    val count = u32(partyHead, 4).toInt().takeIf { it in 0..PARTY_SIZE } ?: 0
    // The game runs while this reads, and it decrypts a Pokémon in place, field by field, whenever it looks at one: a
    // read can catch it half done (the flags saying one thing, the bytes another; the party fields have no checksum, so
    // a lead read as Lv 48 asleep). So the party is read twice, back to back, and a slot counts only when both agree
    // and it decodes to something real; else it keeps its last good read of the same Pokémon.
    val partyRaw = r.readCoreMemory(body + cfg.partyOff + 8, PARTY_SIZE * GEN4_MON_SIZE)
    val again = r.readCoreMemory(body + cfg.partyOff + 8, PARTY_SIZE * GEN4_MON_SIZE)
    val partySlots = List(count) { slot ->
        val off = slot * GEN4_MON_SIZE
        val personality = u32(partyRaw, off)
        val steady = (off until off + GEN4_MON_SIZE).all { partyRaw[it] == again[it] }
        val mon = if (steady) decodeGen4PartyMon(partyRaw, off, cfg.maxSpecies, formSpecies = cfg.formSpecies) else null
        if (steady) DsPartyWatch.sample(slot, partyRaw, off, GEN4_MON_SIZE, mon != null, gen5 = false)
        mon?.also { lastGoodParty[slot] = it } ?: lastGoodParty[slot]?.takeIf { it.personality == personality }
    }
    val items = readGen4Bag(r, cfg, body)
    val trainer = r.readCoreMemory(body + cfg.trainerOff, 0x28)
    val location = r.readCoreMemory(body + cfg.locationOff, 0x14)
    val map = cfg.townMap?.let { readGen4TownMap(r, it, body, cfg.locationOff) }
    // The live map and position where the field has them (the save's Location only moves on a warp or a save).
    // (FieldSystem.location is the save's own Location, so its map id is live too; its x / z move only on a warp.)
    val mapHeader = map?.live?.first ?: u32(location, 0).toInt()
    val savedParty = partySlots.filterNotNull()
    val battle5 = cfg.gen5Battle?.let { readGen5Battle(r, it, cfg.maxSpecies, cfg.formSpecies) }
    val battle = battle5?.asGen4(savedParty) ?: cfg.battle?.let { readGen4Battle(r, it, cfg.maxSpecies, cfg.formSpecies) }
        ?: cfg.managedBattle?.let { readManagedBattle(r, it, cfg) }
    val party = when {
        battle == null || battle5 != null -> savedParty
        cfg.battle != null -> partySlots.withGen4Battle(gen4BattleParty(r, cfg.battle, cfg.maxSpecies, cfg.formSpecies))
        else -> partySlots.withManagedBattle(battle.own)
    }
    // HeartGold / SoulSilver: the Pokégear map - the player's cell (their block two rows down), its place, the flypoint
    // flags and the Pokégear's skin / unlock level ([PokegearMap]).
    val pgCell = if (cfg.pokegear != null) gen4PokegearBlock({ a, n -> r.readCoreMemory(a, n) }, cfg)?.let { (x, y) -> x to y + 2 } else null
    val flypoints = if (cfg.flagsOff >= 0) {
        val bits = r.readCoreMemory(body + cfg.flagsOff + PokegearMap.FIRST_FLYPOINT_FLAG / 8, 8)
        var v = 0L
        for (i in 0 until 38) {
            val bit = PokegearMap.FIRST_FLYPOINT_FLAG % 8 + i
            if ((u8(bits, bit / 8) shr (bit % 8)) and 1 != 0) v = v or (1L shl i)
        }
        v
    } else null
    val pokegearState = if (cfg.pokegearWordOff >= 0) {
        val w = u32(r.readCoreMemory(body + cfg.pokegearWordOff, 4), 0)
        (((w ushr 18) and 0x7F).toInt() shl 2) or ((w ushr 27) and 3).toInt()
    } else null
    // The foe that's out, by its personality among the foe's party (no slot index to read).
    val gen4Input = if (battle5 != null) readGen5BattleInputAt(r, cfg.gen5Battle!!)
        else if (battle != null) cfg.battle?.let { readGen4BattleInputAt(r, it) } else null
    val foePid = battle?.personalities?.getOrNull(BATTLE_POS_OPPONENT_LEFT)
    val enemyActive = battle?.foes?.indexOfFirst { it.personality == foePid } ?: -1
    return Telemetry(
        frameCounter = dsPlayFrames(trainer, GEN4_PLAY_TIME),
        inBattle = battle != null,
        // The battle type's trainer bit (BOSS RETRY, SHINY ALERT's count, NUZLOCKE); the catching lesson is neither kind.
        isTrainerBattle = battle?.takeIf { !it.tutorial }?.trainer,
        isDoubleBattle = battle?.doubles == true,
        unmappedDouble = battle5 != null && battle5.doubles && !battle5.plainDouble,
        battleSwitchPick = if (battle5 == null && battle?.doubles == true && cfg.battle != null) {
            partySlots.gen4VisibleSlot(gen4SwitchPick(r, cfg.battle))
        } else -1,
        battleActiveBattler = gen4Input?.first ?: battle?.asking ?: BATTLE_POS_PLAYER_LEFT,
        battleInputState = if (battle != null) gen4Input?.second
            ?: cfg.managedBattle?.let { readManagedBattleInput(r, it) } ?: BATTLE_INPUT_NONE else BATTLE_INPUT_NONE,
        mapGroup = 0,
        mapNum = mapHeader,
        regionMapSectionId = map?.place ?: pgCell?.let { (x, y) -> PokegearMap.placeAt(x, y) } ?: -1,
        x = map?.live?.second ?: u32(location, 8).toInt(),
        y = map?.live?.third ?: u32(location, 12).toInt(),
        facingDirection = u32(location, 16).toInt(),
        partyCount = party.size,
        party = battle5?.let { party.withBattle(it.own) } ?: party,
        // A battler is shiny when its party record is (the foe's party, or the player's), matched by personality.
        battleMons = battle?.let { bt ->
            val shinies = (bt.foes + party).filter { it.shiny }.map { it.personality }.toSet()
            bt.mons.mapIndexed { i, m -> if (bt.personalities.getOrNull(i)?.let { it != 0L && it in shinies } == true) m.copy(shiny = true) else m }
        } ?: List(4) { EMPTY_BATTLE_MON },
        itemCount = items.size,
        items = items,
        money = u32(trainer, 0x14).takeIf { it <= 999_999 },
        playerGender = u8(trainer, 0x18).takeIf { it <= 1 } ?: -1,
        mapSecName = cfg.placeName(mapHeader),
        repelSteps = cfg.repelStepsOff?.let { u8(r.readCoreMemory(body + it, 1), 0) },
        enemyParty = if (battle?.trainer == true) battle.foes else emptyList(),
        battleFoes = battle?.foes ?: emptyList(),
        enemyActive = if (battle?.trainer == true) enemyActive else -1,
        regionMapTile = map?.block ?: pgCell,
        townsVisited = map?.firstArrivals ?: flypoints,
        pokegearState = pokegearState,
        pokedex = readGen4PokedexState(r, cfg, body),
        progress = readGen4Progress(r, cfg, body),
        pcBoxes = DsBoxes.gen4Boxes(r, body),
        trainerGlance = gen4TrainerGlance(trainer, cfg.badges),
        catchRead = battle?.let { gen4CatchRead(cfg, it) },
    )
}

/**
 * What the game's throw reads at the foe on the left ([Gen4CatchRules]), or null where the line isn't offered or the cart's
 * pages (the catch rate, base Speed, weight, gender ratio) aren't in yet. The species ids here are National Dex numbers.
 */
internal fun gen4CatchRead(cfg: Gen4Config, battle: Gen4BattleRead): CatchRead? {
    val state = battle.throwState ?: return null
    val tables = cfg.pokedexTables?.gen4 ?: return null
    val foe = battle.mons.getOrNull(BATTLE_POS_OPPONENT_LEFT)?.takeIf { it.species > 0 } ?: return null
    // The throw's own foe object (Origin HeartGold's) must be the battler shown: both are the objects' raw species ids.
    if (state.foe != null && state.foe.species != foe.species) return null
    val page = Gen4Dex.ofSpecies(tables, foe.species) ?: return null
    val mine = battle.mons.getOrNull(BATTLE_POS_PLAYER_LEFT)?.takeIf { it.species > 0 }
    fun gender(species: Int, personality: Long): Int {
        val ratio = (if (species == foe.species) page else Gen4Dex.ofSpecies(tables, species))?.genderRatio ?: return -1
        return when (ratio) {
            0 -> 0
            254 -> 1
            255 -> 2
            else -> if ((personality and 0xFF) < ratio) 1 else 0
        }
    }
    return CatchRead(
        battleTypeFlags = state.battleType,
        refused = Gen4CatchRules.REFUSED,
        species = foe.species,
        level = state.foe?.level ?: foe.level,
        hp = state.foe?.hp ?: foe.hp,
        maxHp = state.foe?.maxHp ?: foe.maxHp,
        status1 = foe.status1.toInt(),
        type1 = state.foe?.type1 ?: foe.type1,
        type2 = state.foe?.type2 ?: foe.type2,
        catchRate = page.catchRate,
        turnCounter = state.totalTurns,
        family = state.family,
        terrain = state.terrain,
        timeOfDay = state.timeOfDay,
        safariStage = state.safariStage,
        safariBalls = state.safariBalls,
        fishing = state.fishing,
        gender = state.foeGender.takeIf { it >= 0 } ?: gender(foe.species, battle.personalities.getOrElse(BATTLE_POS_OPPONENT_LEFT) { 0L }),
        playerSpecies = state.player?.species ?: mine?.species ?: 0,
        playerLevel = state.player?.level ?: mine?.level ?: 0,
        playerGender = state.playerGender.takeIf { it >= 0 }
            ?: mine?.let { gender(it.species, battle.personalities.getOrElse(BATTLE_POS_PLAYER_LEFT) { 0L }) } ?: -1,
        // The page's order: HP, Attack, Defense, Sp. Atk, Sp. Def, Speed.
        baseSpeed = state.baseSpeed.takeIf { it >= 0 } ?: page.baseStats.getOrElse(5) { -1 },
        weightHg = state.weightHg.takeIf { it >= 0 } ?: page.weightHg,
        statusSlot = state.statusSlot,
        ability = foe.ability,
        badges = state.badges,
    )
}

/**
 * HOME's TRAINER card from a Gen 4 PlayerProfile and the play time after it ([trainer]: 0x28 bytes from
 * [Gen4Config.trainerOff]): the name (eight characters of the game's own), the OT ID at +0x10, the [badges] (HeartGold / SoulSilver's
 * Kanto badges as the second eight), the hours (u16) and minutes at +0x22 / +0x24. Read back from a player's
 * HeartGold in memory (2026-12-04: 16 badges, 20:36). Null for a block that isn't a save's (hours past the games' 999).
 */
internal fun gen4TrainerGlance(trainer: ByteArray, badges: Gen4BadgeBytes): TrainerGlance? {
    if (trainer.size < 0x26) return null
    val hours = u16(trainer, 0x22)
    val minutes = u8(trainer, 0x24)
    if (hours > 999 || minutes > 59) return null
    return TrainerGlance(Gen4Text.name(trainer, 0, 8), u16(trainer, 0x10), hours, minutes, badges.mask(trainer))
}

/** REPEL's kinds on a Gen 4 game, weakest first: item id and steps (Platinum's REPEL / SUPER REPEL / MAX REPEL). */
val GEN4_REPEL_KINDS = listOf(79 to 100, 76 to 200, 77 to 250)

/**
 * The QUICK MENU's BIKE / ROD on Platinum and HeartGold / SoulSilver: the Bag's registered key item - what Y uses - right after
 * its eight pockets (pret's struct Bag: Platinum's `u32 registeredItem`, HG / SS's `u16 registeredItems[2]`, Y's quick menu
 * only when both are set). Null when the SaveData pointer isn't sane. Checked headless on HeartGold (2026-11-18): the register
 * cleared, Y did nothing; the BICYCLE written there and Y held 2 frames, the player rode (PlayerAvatar state 0 -> 1).
 */
fun gen4RegisterAddr(cfg: Gen4Config, read: (addr: Long, len: Int) -> ByteArray): Long? {
    val ptr = u32(read(cfg.saveDataPtr, 4), 0)
    if (ptr !in MAIN_RAM until MAIN_RAM_END - 0x20000) return null
    return ptr + cfg.bodyOff + cfg.bagOff + cfg.pocketSizes.sum() * 4L
}

/** A working Repel's steps alone ([Gen4Config.repelStepsOff]), as the sample reads them: for between samples. */
fun readGen4RepelSteps(r: MemoryReader, cfg: Gen4Config): Int? = runCatching {
    val off = cfg.repelStepsOff ?: return@runCatching null
    val ptr = u32(r.readCoreMemory(cfg.saveDataPtr, 4), 0)
    if (ptr !in MAIN_RAM until MAIN_RAM_END - 0x20000) return@runCatching null
    u8(r.readCoreMemory(ptr + cfg.bodyOff + off, 1), 0)
}.getOrNull()

/** Gen 4's BICYCLE and SUPER / GOOD / OLD ROD (the best first). */
val GEN4_BIKES = listOf(450)
val GEN4_RODS = listOf(447, 446, 445)

/**
 * Uses one Repel ([itemId], [steps]) the way the game's bag does (applications/bag: SetRepelSteps, then
 * Bag_TryRemoveItem): one off its slot in the ITEMS pocket - an emptied slot moves to the pocket's end, the rest keep
 * their order (Pocket_SortEmpty) - and the step count into [Gen4Config.repelStepsOff]. Plain RAM writes, no game code:
 * the field counts the steps down and says when it wore off by itself. Only with the field free ([fieldFree]) and no
 * Repel still working. Emu thread, between frames.
 */
fun useGen4Repel(cfg: Gen4Config, calls: GameCalls, itemId: Int, steps: Int, fieldFree: Boolean, topUp: Boolean = false): ItemUseOutcome {
    if (!fieldFree) return ItemUseOutcome(ItemUseResult.NOT_NOW)
    val repelStepsOff = cfg.repelStepsOff ?: return ItemUseOutcome(ItemUseResult.FAILED)
    val ptr = u32(calls.read(cfg.saveDataPtr, 4), 0)
    if (ptr !in MAIN_RAM until MAIN_RAM_END - 0x20000) return ItemUseOutcome(ItemUseResult.FAILED)
    val body = ptr + cfg.bodyOff
    // AUTO REFILL (topUp): added to the 1..REFILL_AT steps left, the byte capped at 255; otherwise only with none left.
    val stepsLeft = u8(calls.read(body + repelStepsOff, 1), 0)
    if (topUp && stepsLeft !in 1..RepelRefill.REFILL_AT) return ItemUseOutcome(ItemUseResult.NOT_NOW)
    if (!topUp && stepsLeft > 0) return ItemUseOutcome(ItemUseResult.STILL_ACTIVE)
    val pocket = body + cfg.bagOff   // ITEMS is the bag's first pocket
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
        // The empty slot to the end, the others moved up in order.
        raw.copyInto(out, slot * 4, (slot + 1) * 4, size * 4)
        for (i in (size - 1) * 4 until size * 4) out[i] = 0
    }
    if (!calls.write(pocket, out)) return ItemUseOutcome(ItemUseResult.FAILED)
    if (!calls.write(body + repelStepsOff, byteArrayOf((if (topUp) minOf(255, stepsLeft + steps) else steps).toByte()))) return ItemUseOutcome(ItemUseResult.FAILED)
    return ItemUseOutcome(ItemUseResult.USED, steps = steps)
}

/** TrainerInfo's play time ([dsPlayFrames]): hours (u16), minutes, seconds (HeartGold's save: 20:30:48 there). */
private const val GEN4_PLAY_TIME = 0x22

/**
 * The save's play time at [at] in [trainer] (u16 hours, then minutes and seconds, live in RAM: the trainer card's), as
 * frames: the DS games' [Telemetry.frameCounter]. It goes back to the saved time when the game resets itself (A + B +
 * START + SELECT: the save read again), which is how SHINY HUNT's RESETS sees a DS game's own reset ([HuntCounter.resetBetween]);
 * until 1.7.1 the DS games had none, and a starter hunt there never counted a reset. 0 = not read.
 */
internal fun dsPlayFrames(trainer: ByteArray, at: Int): Long {
    if (trainer.size < at + 4) return 0
    val hours = u16(trainer, at)
    val minutes = u8(trainer, at + 2)
    val seconds = u8(trainer, at + 3)
    if (hours > 999 || minutes > 59 || seconds > 59) return 0
    return ((hours * 3600L) + minutes * 60L + seconds) * 60L
}

private fun emptyTelemetry() = Telemetry(
    frameCounter = 0, inBattle = false, isDoubleBattle = false, mapGroup = 0, mapNum = 0, regionMapSectionId = -1,
    x = 0, y = 0, facingDirection = 0, partyCount = 0, party = emptyList(), battleMons = List(4) { EMPTY_BATTLE_MON },
    itemCount = 0, items = emptyList(),
)

/** How LAST BALL throws a ball from a DS battle bag ([dsBallThrow]). */
sealed class DsBallThrow {
    /** The bag's LAST USED ITEM button: straight to the ball's USE screen. */
    data object LastUsed : DsBallThrow()
    /** The Poke Balls pocket, then the ball's panel [slot] (0-5: left to right, then down) on the page it opens on. */
    data class Slot(val slot: Int) : DsBallThrow()
}

/**
 * The taps that throw [item] ([balls]: the bag's balls in its order, the battle pocket's own) given the bag's [cursor]: the
 * game's LAST USED ITEM when that's this ball, else its panel when it's on the page the pocket opens on (the remembered one,
 * kept to the pocket's pages; where that isn't checked, [Gen4BallCursor.pageKnown], only a pocket of one page). Null on any other page: the first page arrow tapped on a pocket that opens past its first page
 * is lost (headless on Platinum, 2026-12-15), so turning pages can't be counted on.
 */
fun dsBallThrow(balls: List<ItemView>, item: Int, cursor: Gen4BallCursor): DsBallThrow? {
    val index = balls.indexOfFirst { it.itemId == item }
    if (index < 0) return null
    if (cursor.lastUsedItem == item && cursor.lastUsedPocket == BATTLE_POCKET_BALLS) return DsBallThrow.LastUsed
    val pages = (balls.size + DS_BAG_PAGE - 1) / DS_BAG_PAGE
    if (pages > 1 && !cursor.pageKnown) return null
    val opens = cursor.page.coerceAtMost(pages - 1)
    return if (index / DS_BAG_PAGE == opens) DsBallThrow.Slot(index % DS_BAG_PAGE) else null
}

private const val DS_BAG_PAGE = 6
