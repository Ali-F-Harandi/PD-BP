package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized


/**
 * Rebuilds a Telemetry snapshot by polling a Gen 3 game's own RAM globals: how
 * every GBA game is read. Kotlin port of tools/telemetry-viewer/native.go - keep in sync.
 */

// pokeemerald-expansion's enum Pocket (include/constants/item.h, built with
// I_COMBINE_BAG_POCKETS=TRUE - confirmed from Heart and Soul v2.0.6's own
// source, and live: Potions in pocket 1, key items in 5): POCKET_ITEMS=0/POCKET_MEDICINE=1/POCKET_POKE_BALLS=2/POCKET_TM_HM=3/
// POCKET_BERRIES=4/POCKET_KEY_ITEMS=5 - SIX pockets, not five. There's no
// separate "medicine" bucket in our stable POCKET_* set, so it folds into
// POCKET_ITEMS same as everything else that isn't balls/TMs/berries/key items.
val HNS_BAG_POCKET_ORDER =
    listOf(POCKET_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_TM_HM, POCKET_BERRIES, POCKET_KEY_ITEMS)

data class NativeConfig(
    val playerParty: Long,
    val playerPartyCount: Long,
    val battleMons: Long,
    val battlerPositions: Long,
    val battlersCount: Long,
    val battleTypeFlags: Long,
    val gMain: Long,
    val saveBlock1Ptr: Long,
    val saveBlock2Ptr: Long,
    val objectEvents: Long,
    val mapHeader: Long,
    val bagPockets: Long,
    val bagPocketCount: Int,
    val encryptionKeyOff: Long,
    /** Mercury's CFRU bag keeps a u16 capacity per pocket. */
    val bagCapacity16: Boolean = false,
    /** Bytes per gBagPockets record: vanilla's { ItemSlot *, capacity } is 8; Super Emerald's (expansion 1.18.0) 12, a second
     * pointer before a u16 of capacity:10 and its pocket id:6 (the capacity in the record's last four bytes). */
    val bagPocketStride: Int = 8,
    // bagPocketOrder[p] is the stable POCKET_* id (see Telemetry.kt) that
    // native gBagPockets[p] holds for THIS game's engine - the array's
    // index-to-pocket assignment is compiled-in per game and FireRed/Emerald
    // order it differently (confirmed by reading both decomps' item.c:
    // FireRed is Items/KeyItems/PokeBalls/TMCase/BerryPouch, Emerald is
    // Items/PokeBalls/TMHM/Berries/KeyItems - same 5 pockets, different array
    // positions). Defaults to FireRed's order since every FireRed-engine
    // config (rev0/rev1/Unbound/Gaia/Radical Red) shares it unmodified.
    val bagPocketOrder: List<Int> = FIRERED_BAG_POCKET_ORDER,
    // ROM addresses of the icon-graphics tables (0 = not known for this game →
    // the app falls back to bundled sprites, if any). Fixed retail addresses
    // read from a vanilla decomp build's ELF.
    val monIconTable: Long = 0,
    val monIconPaletteTable: Long = 0,
    val monIconPaletteIndices: Long = 0,
    val itemIconTable: Long = 0,
    // See IconTables' own comment - only expansion-based hacks change these.
    val monIconStride: Int = 4,
    val monPalIdxStride: Int = 1,
    val monPalIdxMask: Int = 0xFF,
    val itemIconStride: Int = 8,
    val itemPalCompressed: Boolean = true,
    // See IconTables.extraItemIconTable (Emerald Rogue's own items).
    val extraItemIconTable: Long = 0,
    // See IconTables.monIconPalettes (SoulGold's per-species icon palettes).
    val monIconPalettes: Long = 0,
    // See IconTables.monIconPalStride / monIconShinyOff (Epsilon Emerald's per-species icon palettes).
    val monIconPalStride: Int = 0,
    val monIconShinyOff: Long = 4,
    val extraItemFirst: Int = 0,
    val extraItemCount: Int = 0,
    val extraItemStride: Int = 8,
    // sizeof(struct Pokemon): gPlayerParty's stride. Emerald Rogue's is 104
    // (a RoguePartyMon tail after vanilla's 100 bytes, which are unchanged).
    val monStride: Int = MON_STRUCT_SIZE,
    // SaveBlock2 offset of a name the game prints for mapsec 0 instead of the
    // table's (Emerald Rogue's hub, ROGUE_HUB_NAME_OFF); -1 = none.
    val hubNameOff: Long = -1,
    // Newer pokeemerald-expansion packs extra bits next to these BoxPokemon
    // fields (species:11|teraType:5, move:11|evoTracker:5, pp:7|...) - the
    // checksum/decryption is unchanged, only the value needs masking.
    val speciesMask: Int = 0xFFFF,
    val moveMask: Int = 0xFFFF,
    val ppMask: Int = 0xFF,
    val heldItemMask: Int = 0xFFFF,
    // Bottom-screen touch battle control (PLAN.md Phase 5): addresses for the
    // gBattlerControllerFuncs[] scan (readNativeBattleInputFast says why a scan,
    // not a single index read). 0 = not known for this game -> touch battle
    // control just stays disabled.
    val battlerControllerFuncs: Long = 0,
    val handleInputChooseAction: Long = 0,
    val handleInputChooseMove: Long = 0,
    // Bag/Party screen detection (for a BACK button while either is open): the
    // callbacks that wait while the bag / party is up, not
    // OpenBagAndChooseItem/OpenPartyMenuToChooseMon (which only run once).
    val completeWhenChoseItem: Long = 0,
    val waitForMonSelection: Long = 0,
    // "Which mon does this move hit" target-select screen (reachable even in
    // a single battle for MOVE_TARGET_USER_OR_SELECTED moves) - without this,
    // such a move's touch-selected confirm silently stalls one screen short.
    val handleInputChooseTarget: Long = 0,
    // A double battle's target cursor (gMultiUsePlayerCursor) where the target handler's code doesn't show it plainly (gcc's
    // builds: CFRU's handler keeps it in a register); 0 = found from the handler's own loads ([TargetCursor.find]).
    val targetCursor: Long = 0,
    // gActionSelectionCursor / gMoveSelectionCursor (a cell per battler): touch picks go straight to
    // their cell from these (BattleInputController.cursorAddrs). 0 = unknown, the picks walk there blind.
    // Only on configs checked headless (and zeroed on the ones copying them whose RAM differs).
    val actionCursor: Long = 0,
    val moveCursor: Long = 0,
    // SaveBlock1 offset of `pos` (mapGroup/mapNum follow at +4/+5). Heart and
    // Soul puts 4 extra bytes at the start of SaveBlock1, so it's 4 there.
    val saveBlock1PosOff: Long = 0,
    // SaveBlock2 offset of playerGender (after the 8-byte name). Recharged Emerald Rebalanced puts 4 bytes in front
    // of SaveBlock2's fields (and SaveBlock1's: [saveBlock1PosOff]), so it's 0xC there.
    val playerGenderOff: Long = 8,
    /** The facing byte in an ObjectEvent (Wild Indigo's records are 4 bytes longer, so it sits later). */
    val objectFacingOff: Long = 0x18,
    // SaveBlock1 offset of `money` (XOR SaveBlock2.encryptionKey, like bag
    // quantities); -1 = not known for this game, so no money is shown.
    val moneyOff: Long = -1,
    // struct BattlePokemon's size and field offsets (see BattleMonLayout).
    val battleMonLayout: BattleMonLayout = VANILLA_BATTLE_MON,
    // struct Pokemon's party fields and flags byte (see PartyMonLayout).
    val partyMonLayout: PartyMonLayout = VANILLA_PARTY_MON,
    // gMapHeader.regionMapSectionId is a u16 (SoulGold: 314 sections), which
    // moves cave / weather / mapType a byte later (mapType at +0x18).
    val mapSecWide: Boolean = false,
    /** Offset of map type in builds that moved this byte. -1 uses the standard layout. */
    val mapTypeOff: Int = -1,
    // The POKéDEX tab's ROM tables + flag offsets (Pokedex.kt); null = no tab.
    val pokedex: PokedexTables? = null,
    // The GUIDE's ROM tables + save flag/var offsets (GuideRom.kt); null = no HERE / NEXT BOSS.
    val guideTables: GuideTables? = null,
    // Where the ROM keeps the item descriptions the ITEMS tab shows (RomItemText.kt); null = none.
    val itemDescs: ItemDescTable? = null,
    // gMovesInfo of a pokeemerald-expansion game (MoveSplit.kt): its entry 0 and stride, for each move's physical /
    // special / status category; 0 = none (the moves split by type, or not known).
    val movesInfoBase: Long = 0L,
    val movesInfoStride: Int = 0,
    // The species whose icon is the egg's, for games where an egg keeps its own
    // species in the struct (gSpeciesInfo's unnamed entry at the end: SoulGold
    // 1578, Lazarus 1561); 0 = none found (the egg's species icon then).
    val eggSpecies: Int = 0,
    // gPartyMenu, for the battle POKéMON pane's switch where the activity takes
    // it from the config (SoulGold's releases); 0 = not here.
    val partyMenu: Long = 0,
    /** WILD ENCOUNTERS where the game has no switch byte: its StandardWildEncounter, patched to return FALSE while OFF
     * ([WildEncounters.Gate]); 0 = none. */
    val wildGate: Long = 0,
    // sMonSummaryScreen (pokemon_summary_screen.c): the pointer to the summary screen's state, whose mode / newMove
    // tell the game's SELECT_MOVE (learn a move, forget one) screen apart; 0 = not mapped for this game.
    val summaryScreen: Long = 0,
    // gMoveToLearn: the move a level-up is teaching (it stays set after the screen), and gPartyMenu.data1 for a TM /
    // tutor / party-menu learn. Together they say which move a SELECT_MOVE summary is asking about; 0 = not mapped.
    val moveToLearn: Long = 0,
    // Offsets in struct PokemonSummaryScreenData (mode, curMonIndex, newMove) and SUMMARY_MODE_SELECT_MOVE's enum value.
    // Retail Emerald / FireRed defaults; expansion builds with extra fields or SUMMARY_MODE_BOX_CURSOR override these.
    val summaryModeOff: Long = 0x40BCL,
    val summaryCurMonOff: Long = 0x40BEL,
    val summaryNewMoveOff: Long = 0x40C4L,
    val summarySelectMode: Int = SUMMARY_MODE_SELECT_MOVE,
    // MainCB2 of the summary screen (gMain.callback2 while open): when non-zero, sMonSummaryScreen is only treated as
    // active while gMain.callback2 matches it (Heart and Soul calls Free(sMonSummaryScreen) without nulling the pointer).
    val summaryMainCb: Long = 0,
    // sMonSummaryScreen is FireRed / LeafGreen's struct (FRLG_SUMMARY_*): select-move = mode 2 on page 3, the move being
    // learned in moveIds[4], sLastViewedMonIndex 0x2C past the pointer. summaryModeOff / CurMonOff / NewMoveOff /
    // SelectMode are unused then.
    val summaryFireRed: Boolean = false,
    // With summaryFireRed: how far past the pointer sLastViewedMonIndex sits (0x2C in retail; FireRed Reignited: 0x34).
    val summaryMonIndexOff: Long = 0x2C,
    // Where SaveBlock1 keeps a PARTY MENU option that changes the battle party menu's shape (SoulGold's byte: 0 = its
    // own one-column list, 1 = BW, 2 = HGSS, both a two-column grid - BattleInputController.SwitchAddrs.gridOption);
    // -1 = none, the shape is fixed.
    val partyMenuStyleOff: Int = -1,
    // USE / GIVE / TAKE's functions (FieldItems.kt) for a build with no retail code to key them on (Recharged
    // Emerald's gcc rebuilds); null = by game kind and header code (fieldItemsForGame).
    val fieldItems: FieldItemFns? = null,
    // LEVEL UP ALL's storage, name and move tables (LevelUpAll.kt); null = the game doesn't offer it.
    val levelUpAll: LevelUpTables? = null,
    // gEnemyParty (6 encrypted Pokémon structs, like gPlayerParty) for the
    // battle's FOE TEAM; 0 = not known for this game.
    val enemyParty: Long = 0,
    // Which of those is out, and which comes next: gBattlerPartyIndexes (u16
    // per battler) and gBattleStruct (a pointer) -> monToSwitchIntoId[battler]
    // at [monToSwitchIntoOff] - where Cmd_switchhandleorder puts the trainer's
    // pick before "... is about to use X". 0 = not known.
    val battlerPartyIndexes: Long = 0,
    val battleStructPtr: Long = 0,
    val monToSwitchIntoOff: Int = 0,
    // Terastallization (Quetzal): a bitmap a side of the party slots that have terastallized, at gBattleStruct +
    // [teraMaskOff] + side (checked against the battler's party slot: the battler's own marker stays set after a switch),
    // and the Tera type in a party record at [teraTypeOff], stored as the type id + 1. -1 = no Tera in this game.
    val teraMaskOff: Int = -1,
    val teraTypeOff: Int = -1,
    // Ruby/Sapphire's BattleStruct isn't behind a pointer: it sits at a fixed
    // address (gSharedMem), and [battleStructPtr] is that address itself.
    val battleStructStatic: Boolean = false,
    // Ruby/Sapphire have no gSaveBlock1Ptr/2Ptr: the blocks sit at fixed
    // addresses, and [saveBlock1Ptr]/[saveBlock2Ptr] hold those addresses.
    val staticSaveBlocks: Boolean = false,
    // gSaveCounter, and the game's record of the save it loaded, where a state load has to bring them up to date: the C
    // hosts' (3ds/core/pd_save_note.c; a state loaded here brings its own save back).
    val saveCounter: Long = 0,
    val loadedSave: Long = 0,
    // gMain.inBattle's byte (bit 1): FireRed/Emerald's struct Main has it at
    // +0x439, Ruby/Sapphire's (4 bytes more before it) at +0x43D.
    val inBattleOff: Long = 0x439,
    // gMain's frame counter (vblankCounter2) the telemetry carries: +0x24, but +0x20 where struct Main has no intrCheck
    // before its counters (Monomyth's).
    val frameCounterOff: Long = 0x24,
    // Where the save keeps the TRAINER CARD's data (TrainerCard.kt); null = no
    // CARD tab. Retail FireRed / LeafGreen / Emerald only:
    // the hacks below copy these configs and their saves differ.
    val trainerCard: TrainerCardSave? = null,
    // The ROM's language letter (game code BPE<S|D|F|I>): a European Emerald's
    // names come from its own tables (EmeraldLanguages.kt). 'E' = English.
    val language: Char = 'E',
    // Its game code, when it has names of its own (GameText): "BPED", "AXVF".
    val gameCode: String = "",
    // A bag kept as a bit stream in SaveBlock1 instead of gBagPockets (Quetzal); null = gBagPockets.
    val bag3: Bag3Layout? = null,
    // Quetzal Alpha 9 v1's "BAG4" record, read before [bag3] (v1 rewrites a v0 save's BAG3 into it on load).
    val bag4: Bag4Layout? = null,
    // A bag kept as one "owned" bit per item id in SaveBlock1, no counts (Elite Redux); null = gBagPockets.
    val itemFlagsBag: ItemFlagsBag? = null,
    // gBagPockets packed another way, its TM pocket a bit per machine, pockets filtered by each item's own (Epsilon Emerald).
    val packedBag: PackedBagLayout? = null,
    // Map groups whose sections are named from a second table (Quetzal's Johto): read as 0x100 + id.
    val altMapSecGroups: IntRange? = null,
    // The game's money cap: Gen 3's 999,999 (Glazed's AddMoney caps at 9,999,999); above it is a wrong read.
    val maxMoney: Long = 999_999L,
    // Quetzal's IDIOMA options pick each kind of name's language from the save ([readQuetzalNames]);
    // this is LUGARES' default when unset - its release's language (0 English, 1 Spanish). -1 = no such options.
    val quetzalPlacesDefault: Int = -1,
    // Quetzal Alpha 0.8.4 (ActiveTables' quetzalV084): Hoenn on Emerald's map, its map names in one language, its moves.
    val quetzalV084: Boolean = false,
    // Quetzal Alpha 9 v1 (ActiveTables' quetzalV1): v0's names but the Latin American ones of Johto's key items.
    val quetzalV1: Boolean = false,
    /** The game's shiny check, where it's known: shiny when the shiny value is below this (vanilla's 8); 0 = never shown.
     * The battle's SHINY marks and the shiny icons (party, summary, HUD, battle) go by it. Set by the Poller on retail
     * FireRed / Emerald only (by their hash), never on a config a hack copies. */
    val shinyBelow: Int = 0,
    /** gMonPaletteTable, for the shiny icons where [pokedex] (which has it) isn't mapped: English FireRed rev 0. */
    val monPalettes: Long = 0,
    /** gPokemonStoragePtr, for the BOXES tab ([readPcBoxes]); 0 = no tab. Set by the Poller on retail FireRed / LeafGreen /
     * Emerald (gSaveBlock2Ptr + 4), in the config where a hack's was checked. */
    val pokemonStoragePtr: Long = 0,
    /** How the boxes behind [pokemonStoragePtr] are laid out (SoulGold's plaintext ones, CFRU's compressed ones). */
    val pcStorage: PcStorageLayout = VANILLA_PC_STORAGE,
    /** gMonIconTable points at Monomyth's packed icon blobs ([MonomythIcons]), not raw tiles. */
    val monIconPacked: Boolean = false,
    /** A mission log of the game's own (the MISSIONS tab, [MissionLogs]): Unbound's Mission Log; null = no tab. */
    val missions: MissionTable? = null,
) {
    /** [partyMonLayout] with [shinyBelow] as its shiny check, where the layout has none of its own. */
    val monLayout: PartyMonLayout
        get() = if (shinyBelow > 0 && partyMonLayout.shinyBelow == 0) partyMonLayout.copy(shinyBelow = shinyBelow) else partyMonLayout
    val gMainInBattle get() = gMain + inBattleOff
    val gMainVblankCtr get() = gMain + frameCounterOff
    val iconTables get() = IconTables(
        monIconTable, monIconPaletteTable, monIconPaletteIndices, itemIconTable,
        monIconStride, monPalIdxStride, monPalIdxMask, itemIconStride, itemPalCompressed,
        extraItemIconTable, extraItemFirst, extraItemCount, extraItemStride, monIconPalettes,
        // Shiny icons where the game's shiny check is known: recoloured through the battle palettes (decodeMonIcon).
        battlePalettes = if (shinyBelow > 0) pokedex?.palettes ?: monPalettes else 0L,
        monIconPacked = monIconPacked,
        monIconPalStride = monIconPalStride,
        monIconShinyOff = monIconShinyOff,
    )
    val hasBattleInputAddrs get() = battlerControllerFuncs != 0L && handleInputChooseAction != 0L && handleInputChooseMove != 0L
}

// The game's notes: [config.lazarus] in gamedata/gen3/hacks/lazarus.toml.
val LAZARUS_BAG_POCKET_ORDER = EMERALD_BAG_POCKET_ORDER

// The game's notes: [config.soulgold] in gamedata/gen3/hacks/soulgold.toml.
val SOULGOLD_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS,
    POCKET_TM_HM, POCKET_ITEMS, POCKET_BERRIES, POCKET_KEY_ITEMS,
)

// The game's notes: [config.rowe] in gamedata/gen3/hacks/rowe.toml.
val ROWE_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_ITEMS, POCKET_ITEMS, POCKET_ITEMS,
    POCKET_BERRIES, POCKET_ITEMS, POCKET_TM_HM, POCKET_KEY_ITEMS,
)

// The game's notes: [config.emerald_rogue] in gamedata/gen3/hacks/emerald_rogue.toml.
val ROGUE_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_ITEMS, POCKET_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS,
    POCKET_TM_HM, POCKET_BERRIES, POCKET_ITEMS, POCKET_KEY_ITEMS,
)

// The game's notes: [config.emerald_rogue_vanilla] in gamedata/gen3/hacks/emerald_rogue.toml (vanilla's 8 pockets:
// Items, Held, Medicine, Balls, TM/HM, Berries, Pokeblock, Key).
val ROGUE_VANILLA_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS,
    POCKET_TM_HM, POCKET_BERRIES, POCKET_ITEMS, POCKET_KEY_ITEMS,
)

/** SaveBlock2.pokemonHubName: Rogue prints it for its hub (mapsec 0), which has no name of its own. */
const val ROGUE_HUB_NAME_OFF = 0xEE4L

// The game's notes: [config.tmt2] in gamedata/gen3/hacks/tmt2.toml.
val TMT2_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_TM_HM, POCKET_BERRIES, POCKET_KEY_ITEMS,
)

// The game's notes: [config.imperium] in gamedata/gen3/hacks/imperium.toml.
val IMPERIUM_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_TM_HM, POCKET_BERRIES, POCKET_KEY_ITEMS,
)

/** Quetzal 0.8.4's 11 bag pockets (its bag screen's tabs: ITEMS, MEDICINE, POKé BALLS, BERRIES, TRAINING, EVO / FORMS,
 * BATTLE ITEMS, MEGA STONES, Z CRYSTALS, TERA SHARDS, KEY ITEMS - gItems' +0x12 pocket, 1-based). TMs aren't in it. */
val QUETZAL_V084_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_BERRIES, POCKET_ITEMS, POCKET_ITEMS,
    POCKET_ITEMS, POCKET_ITEMS, POCKET_ITEMS, POCKET_ITEMS, POCKET_KEY_ITEMS,
)

/** Quetzal's IDIOMA options: the language each kind of name is shown in ([quetzalNames]):
 * 0 English, 1 Spanish, 2 Latin American Spanish (3, Portuguese, reads as English). */
data class QuetzalNames(val species: Int = 0, val moves: Int = 0, val items: Int = 0, val places: Int = 0)

/**
 * Quetzal's IDIOMA options, from SaveBlock2 - each read the way the game's own getter does
 * (disassembled in both releases): GetSpeciesName +0x2E0 bits 5-7 (1 or 2: its one Spanish
 * table), GetMoveName +0x2E1 bits 0-2, ItemId_GetName +0x2E2 bits 3-5 (1 Spanish, 2 Latin
 * American, 3 Portuguese), the map names +0x2F4 bits 1-3 (1-4 = English .. Portuguese, else
 * the release's default). Checked on the saves: Spanish everywhere in `quetzal_es`, English in
 * the English ones.
 */
fun readQuetzalNames(c: MemoryReader, cfg: NativeConfig): QuetzalNames {
    if (cfg.quetzalPlacesDefault < 0) return QuetzalNames()
    val sb2 = saveBlock2(c, cfg)
    if (sb2 !in 0x02000000L until 0x04000000L) return QuetzalNames(places = cfg.quetzalPlacesDefault)
    val b = c.readCoreMemory(sb2 + 0x2E0, 3)
    val p = (c.readCoreMemory(sb2 + 0x2F4, 1)[0].toInt() ushr 1) and 7
    fun lang(v: Int) = if (v in 1..2) v else 0
    return QuetzalNames(
        species = if (((b[0].toInt() ushr 5) and 7) in 1..2) 1 else 0,
        moves = lang(b[1].toInt() and 7),
        items = lang((b[2].toInt() ushr 3) and 7),
        // 0.8.4 has no LUGARES option: its map names are its build's language (gRegionMapEntries holds one).
        places = if (p in 1..4 && !cfg.quetzalV084) lang(p - 1) else cfg.quetzalPlacesDefault,
    )
}

// gBagPockets' eight pockets: Items, Medicine, Poké Balls, Battle Items, Berries, Treasures (evolution items), TMs, Key
// Items - its bag screen's order and each pocket's gItems.pocket (1-8).
val TEAM_ROCKET_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_ITEMS, POCKET_BERRIES, POCKET_ITEMS, POCKET_TM_HM, POCKET_KEY_ITEMS,
)

// Team Rocket Edition 2026's eight, by gItemsInfo's pocket (bits 3-7 of +0x1E, 0-7), in its bag screen's order and names
// (the pocket-name table 0x08E853D8): OBJETOS, MEDICINAS, MTs y MOs, OBJ. CLAVE, POKéBALLS, OBJ. BATALLA (its evolution
// items and battle items), BAYAS, MEGAPIEDRAS - each pocket's capacity fits its items (28 balls, 254 TMs). The bag shows
// each apart, so its MEDICINE / BATTLE ITEMS / MEGA STONES keep their own ids (the ITEMS tab's [activePocketOrder]).
val TEAM_ROCKET_V3_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_MEDICINE, POCKET_TM_HM, POCKET_KEY_ITEMS, POCKET_POKE_BALLS, POCKET_BATTLE_ITEMS, POCKET_BERRIES,
    POCKET_MEGA_STONES,
)

/** Pokémon Generation 3 Evolved's gBagPockets: seven, {slots*, capacity:10, id:6}, in its bag screen's order (Items,
 * Medicine, Berries, TMs & HMs, Poké Balls, Power Ups, Key Items); Medicine and Power Ups fold into the app's ITEMS, like the
 * other hacks' extra pockets. */
val GEN3_EVOLVED_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_ITEMS, POCKET_BERRIES, POCKET_TM_HM, POCKET_POKE_BALLS, POCKET_ITEMS, POCKET_KEY_ITEMS,
)

/** Pokémon Dreamstone Mysteries' gBagPockets: seven, in its items' own pocket numbers (gItemsInfo +0x41: 1 Items,
 * 2 Medicine, 3 Battle Items, 4 Poké Balls, 5 Berries, 6 TMs, 7 Key Items), as its bag screen's tabs show them; Medicine
 * and Battle Items fold into the app's ITEMS, like the other hacks' extra pockets. */
val DREAMSTONE_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_BERRIES, POCKET_TM_HM, POCKET_KEY_ITEMS,
)

/** Pokémon Monomyth's gBagPockets: eight, by its items' pocket bits (gItems +0x1F bits 3-5: 1 Items, 2 Medicine, 3 Poké
 * Balls with the Apricorns, 4 held items, 5 TMs, 6 Berries, 7 Key Items, 8 none seen), as its bag screen shows them;
 * Medicine and held items fold into the app's ITEMS. */
val MONOMYTH_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_ITEMS, POCKET_TM_HM, POCKET_BERRIES, POCKET_KEY_ITEMS, POCKET_ITEMS,
)

/** Pokémon Fire of Sky's gBagPockets, in an order of its own (its bag screen: ITEMS, BERRIES, SCROLLS = the TMs). */
val FIRE_OF_SKY_BAG_POCKET_ORDER = listOf(POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_KEY_ITEMS, POCKET_BERRIES, POCKET_TM_HM)

/** Pokémon FireRed & LeafGreen+'s gBagPockets: seven, by its items' own pocket numbers (gItems +0x1A: 1 Items, 2 Medicine,
 * 3 Key Items, 4 Held Items, 5 Poké Balls, 6 TM Case, 7 Berry Pouch); Medicine and Held Items fold into the app's ITEMS. */
val FRLG_PLUS_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_ITEMS, POCKET_KEY_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_TM_HM, POCKET_BERRIES,
)

// The game's notes: [config.recharged_yellow_v1_8_0] in gamedata/gen3/hacks/recharged_yellow.toml.
val RECHARGED_YELLOW_BAG_POCKET_ORDER =
    listOf(POCKET_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_TM_HM, POCKET_BERRIES, POCKET_KEY_ITEMS)

/** Recharged Yellow's gItems slots 0..408 (409 on is other data). */
const val RECHARGED_YELLOW_ITEMS = 409

/** A Recharged Yellow ROM (any release), from its first bytes: its GF ROM header's SaveBlock1 size is
 * 0x3D94 (FireRed's 0x3D68) - for code that runs before detection on the ROM file alone (the music
 * renderer, [RegionMapWatch]). */
fun isRechargedYellowRom(head: ByteArray): Boolean = head.size >= GF_HEADER_SB1_SIZE + 4 &&
    asciiString(head, 0xAC, 3) == "BPR" && u32le(head, GF_HEADER_SB1_SIZE) == RECHARGED_YELLOW_SB1_SIZE

/** FireRed 1.0's code under Emerald's game code (Pokémon Clover): the cart header says BPEE, but the GF ROM header after it
 * still names "pokemon red version" (0x108; Emerald's says "pokemon emerald version"). [head] from the ROM's start. */
fun isFireRedUnderEmeraldHeader(head: ByteArray): Boolean = head.size >= 0x11B &&
    asciiString(head, 0xAC, 4) == "BPEE" && asciiString(head, 0x108, 19) == "pokemon red version"

private const val GF_HEADER_SB1_SIZE = 0x18C // struct GFRomHeader.saveBlock1Size
private const val RECHARGED_YELLOW_SB1_SIZE = 0x3D94L

/** Pokémon Pisces' gBagPockets: seven, by its items' own pocket byte (gItems +0x19: 1 Items, 2 Poké Balls, 3 TMs,
 * 4 Medicine, 5 Held Items, 6 Berries, 7 Key Items); Medicine and Held Items fold into the app's ITEMS. */
val PISCES_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_TM_HM, POCKET_ITEMS, POCKET_ITEMS, POCKET_BERRIES, POCKET_KEY_ITEMS,
)

// The game's notes: [config.mariomon_v1_5_1] in gamedata/gen3/hacks/mariomon.toml.
val MARIOMON_BAG_POCKET_ORDER = listOf(
    POCKET_ITEMS, POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_TM_HM, POCKET_BERRIES, POCKET_KEY_ITEMS,
)

/** The egg's icon: the last gMonIconTable entry, 1402 in v1.5 (1401 before: no TIPTRON). */
const val MARIOMON_EGG = 1402

/** Every Super Mariomon release's config, newest first. Lazy: the configs live in NativeConfigsGen.kt,
 * whose vals read this file's (the bag pocket orders), so a plain val here could see them still null. */
val NATIVE_MARIOMON_ALL by lazy {
    listOf(NATIVE_MARIOMON_V1_5_2, NATIVE_MARIOMON_V1_5_1, NATIVE_MARIOMON_V1_4_2, NATIVE_MARIOMON_V1_3, NATIVE_MARIOMON_V1_2_2, NATIVE_MARIOMON_V1_2_1)
}

private const val MAP_HEADER_REGION_MAPSEC_OFF = 0x14L
private const val BATTLE_TYPE_DOUBLE = 0x0001
private const val BATTLE_TYPE_TRAINER = 0x0008
/** FireRed / LeafGreen's BATTLE_TYPE_OLD_MAN_TUTORIAL, Emerald and Ruby / Sapphire's BATTLE_TYPE_WALLY_TUTORIAL (pret's
 * constants/battle.h): the catching lesson, someone else's Pokémon. Read only where the game runs as one of those. */
private const val BATTLE_TYPE_CATCH_TUTORIAL = 0x0200
private const val BATTLE_TYPE_LINK = 0x0002
private const val BAG_POCKET_STRIDE = 8
private const val BAG_POCKET_SLOTS = 255 // a pocket's u8 capacity (SoulGold's Items pocket holds 150)
private const val BAG_MAX_ITEMS = 300

/** Where the player stands: their map and tile, as SaveBlock1 keeps it. */
data class PlayerPosition(val mapGroup: Int, val mapNum: Int, val x: Int, val y: Int)

/**
 * The player's map and tile alone (SaveBlock1's pointer and 6 bytes): what a sample reads for its location, cheap enough
 * for the companion's maps to follow the player between samples (LivePosition). Null when SaveBlock1 isn't set up yet.
 */
fun readNativePosition(client: MemoryReader, cfg: NativeConfig): PlayerPosition? = runCatching {
    val sb1 = saveBlock1(client, cfg)
    if (sb1 !in 0x02000000L until 0x04000000L) return@runCatching null
    val b = client.readCoreMemory(sb1 + cfg.saveBlock1PosOff, 6)
    PlayerPosition(b[4].toInt() and 0xFF, b[5].toInt() and 0xFF, u16le(b, 0), u16le(b, 2))
}.getOrNull()

/** SaveBlock1's address: read through gSaveBlock1Ptr, or fixed (Ruby/Sapphire). */
internal fun saveBlock1(c: MemoryReader, cfg: NativeConfig): Long =
    if (cfg.staticSaveBlocks) cfg.saveBlock1Ptr else u32le(c.readCoreMemory(cfg.saveBlock1Ptr, 4), 0)

internal fun saveBlock2(c: MemoryReader, cfg: NativeConfig): Long =
    if (cfg.staticSaveBlocks) cfg.saveBlock2Ptr else u32le(c.readCoreMemory(cfg.saveBlock2Ptr, 4), 0)

internal fun u16le(b: ByteArray, off: Int) =
    (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

internal fun u32le(b: ByteArray, off: Int) =
    s32le(b, off).toLong() and 0xFFFFFFFFL

private const val BAG_REFRESH_EVERY = 6

/**
 * The player's money: SaveBlock1.money XOR SaveBlock2.encryptionKey (Ruby /
 * Sapphire store it plain). Null when [NativeConfig.moneyOff] isn't known or
 * the value can't be money.
 */
internal fun readMoney(c: MemoryReader, cfg: NativeConfig): Long? = runCatching {
    if (cfg.moneyOff < 0) return null
    val sb1 = saveBlock1(c, cfg)
    if (sb1 !in 0x02000000L until 0x04000000L) return null
    var key = 0L
    if (cfg.encryptionKeyOff >= 0) {
        val sb2 = saveBlock2(c, cfg)
        if (sb2 !in 0x02000000L until 0x04000000L) return null
        key = u32le(c.readCoreMemory(sb2 + cfg.encryptionKeyOff, 4), 0)
    }
    (u32le(c.readCoreMemory(sb1 + cfg.moneyOff, 4), 0) xor key).takeIf { it <= cfg.maxMoney }
}.getOrNull()
/** gMapHeader's map size (its layout's width / height, in metatiles) and mapType; null if unreadable. */
internal data class MapShape(val width: Int, val height: Int, val type: Int)

internal fun readMapShape(c: MemoryReader, mapHeader: Long, typeOff: Int = MAP_HEADER_MAP_TYPE_OFF): MapShape? = runCatching {
    val h = c.readCoreMemory(mapHeader, typeOff + 1)
    val layout = u32le(h, 0)
    if (layout !in 0x02000000L until 0x04000000L && layout !in 0x08000000L until 0x0A000000L) return null
    val l = c.readCoreMemory(layout, 8)
    val w = u32le(l, 0).toInt()
    val hgt = u32le(l, 4).toInt()
    if (w !in 1..MAX_MAP_SIDE || hgt !in 1..MAX_MAP_SIDE) return null
    MapShape(w, hgt, h[typeOff].toInt() and 0xFF)
}.getOrNull()

internal fun Telemetry.withMapShape(s: MapShape?): Telemetry =
    if (s == null) this else copy(mapWidth = s.width, mapHeight = s.height, mapType = s.type)

/** SaveBlock2.playerGender (right after the 8-byte name in every Gen 3 game: [NativeConfig.playerGenderOff]); -1 if unreadable. */
internal fun readPlayerGender(c: MemoryReader, cfg: NativeConfig): Int = runCatching {
    val sb2 = saveBlock2(c, cfg)
    if (sb2 !in 0x02000000L until 0x04000000L) return -1
    (c.readCoreMemory(sb2 + cfg.playerGenderOff, 1)[0].toInt() and 0xFF).takeIf { it <= 1 } ?: -1
}.getOrDefault(-1)

/** [NativeConfig.hubNameOff]'s name, or null. */
private fun readHubName(c: MemoryReader, cfg: NativeConfig): String? = runCatching {
    if (cfg.hubNameOff < 0) return null
    val sb2 = saveBlock2(c, cfg)
    if (sb2 !in 0x02000000L until 0x04000000L) return null
    Gen3Text.decode(c.readCoreMemory(sb2 + cfg.hubNameOff, 16)).trim().takeIf { it.isNotEmpty() && Gen3Text.UNKNOWN !in it }
}.getOrNull()

private const val MAP_HEADER_MAP_TYPE_OFF = 0x17
private const val MAX_MAP_SIDE = 1024

private var bagTick = 0
private var lastBag: List<Item> = emptyList()
private var bagValid = false
/** This battle's battlers have matched the parties once ([freshBattlers]); false again out of battle. */
private var battlersFresh = false

/** Forget the cached bag: it's process-wide, so a newly launched game (or the
 * next game's test) would otherwise show the previous game's bag until the
 * next throttled refresh. */
fun resetNativeBagCache() {
    bagTick = 0; lastBag = emptyList(); bagValid = false
    battlersFresh = false
    resetGbStaleBattlers()
    synchronized(pcBoxesLock) {
        lastStorageRaw = null
        lastStorage = null
        pcReadScratch = null
    }
    synchronized(cfruExpTableLock) { cfruExpTableCache.clear() }   // kept by address: another CFRU hack can have its own there
    resetPokedexStateCache()
}

// struct PokemonSummaryScreenData (pokemon_summary_screen.c): monList / callback / markings / the 100-byte currentMon
// (0x70), then PokeSummary (0x4C), then the four pages' 2 x 0x400 u16 tilemap buffers: mode at 0x40BC, curMonIndex at
// 0x40BE, newMove at 0x40C4 (the struct's own filler40CA names the byte after bgDisplayOrder). SELECT_MOVE is the
// learn-a-move / forget-one screen.
private const val SUMMARY_MODE_OFF = 0x40BC
private const val SUMMARY_CUR_MON_OFF = 0x40BE
private const val SUMMARY_NEW_MOVE_OFF = 0x40C4

// FireRed / LeafGreen's struct PokemonSummaryScreenData (pokefirered's pokemon_summary_screen.c, its own layout): page 3
// (PSS_PAGE_MOVES_INFO) is the select-move page, mode 2 is PSS_MODE_SELECT_MOVE, and ShowSelectMovePokemonSummaryScreen
// writes the move being learned into moveIds[4] at +0x3260. sLastViewedMonIndex sits 0x2C bytes after the
// sMonSummaryScreen pointer itself (0x0203B140 -> 0x0203B16C), not inside the struct.
private const val FRLG_SUMMARY_MODE_OFF = 0x3208
private const val FRLG_SUMMARY_PAGE_OFF = 0x3214
private const val FRLG_SUMMARY_NEW_MOVE_OFF = 0x3260
private const val FRLG_SUMMARY_INPUT_STATE_OFF = 0x3288
private const val FRLG_SUMMARY_MODE_SELECT_MOVE = 2
private const val FRLG_SUMMARY_PAGE_MOVES_INFO = 3
// Select-move input states 0-5 are on the page (5 is the passing "HM moves can't be forgotten" note); 6 starts the
// exit fade and 7 tears the screen down, so the page is gone while the struct still says mode 2 / page 3.
private const val FRLG_SUMMARY_INPUT_EXIT = 6

/** What sMonSummaryScreen says right now: its mode, curMonIndex and newMove. */
private data class SummarySelect(val mode: Int, val mon: Int, val newMove: Int)

/** [moveWatch]: the sampler's own [MoveLearningWatch], for the move-learning card; null (BEST EFFORT's candidates, tests)
 * = no card read. */
/** Type 19: Stellar, which keeps the battler's own types for defence. 9 (the old ??? / Mystery): no Tera type set. */
private const val TERA_STELLAR = 19
private const val TERA_UNSET = 9

/**
 * [mon] with its Tera type as its only type once its party slot has terastallized ([NativeConfig.teraMaskOff]), so INFO's
 * matchups and SUGGESTIONS weigh what it is now (a Ground Tera BARBARACLE took a Thunderbolt marked 2x). Its own types stay
 * for a Stellar Tera, an unknown Tera type, a slot that hasn't terastallized or a read that fails. Quetzal Alpha 9 v1 (the
 * offsets from Quetzal+'s developers' captures, checked against the game's own Tera routines).
 */
internal fun teraTyped(client: MemoryReader, cfg: NativeConfig, battler: Int, pos: Int, mon: BattleMon): BattleMon {
    if (cfg.teraMaskOff < 0 || cfg.teraTypeOff < 0 || cfg.battleStructPtr == 0L || cfg.battlerPartyIndexes == 0L) return mon
    if (mon.hp == 0) return mon
    return runCatching {
        val side = pos and 1
        val struct = u32le(client.readCoreMemory(cfg.battleStructPtr, 4), 0)
        if (struct !in 0x02000000L until 0x02040000L) return mon
        val slot = u16le(client.readCoreMemory(cfg.battlerPartyIndexes + 2L * battler, 2), 0)
        if (slot !in 0 until PARTY_SIZE) return mon
        val mask = client.readCoreMemory(struct + cfg.teraMaskOff + side, 1)[0].toInt() and 0xFF
        if (mask and (1 shl slot) == 0) return mon
        val party = if (side == 0) cfg.playerParty else cfg.enemyParty
        if (party == 0L) return mon
        val tera = (client.readCoreMemory(party + slot.toLong() * cfg.monStride + cfg.teraTypeOff, 1)[0].toInt() and 0xFF) - 1
        if (tera == TERA_STELLAR || tera == TERA_UNSET || tera !in activeTypeNames) mon else mon.copy(type1 = tera, type2 = tera, type3 = TYPE_NONE)
    }.getOrDefault(mon)
}

/**
 * Whether the battlers read are this battle's: every foe battler is one of gEnemyParty's Pokémon and the player's first
 * battler one of the party's (species and level). Not the player's right one: in a multi battle (Steven, the Frontier's
 * partners, co-op) it's the partner's, kept in party slots 3-5 past gPlayerPartyCount, which the party read leaves out.
 * A side with nothing to compare against (no party read) doesn't count against it.
 */
internal fun freshBattlers(battleMons: List<BattleMon>, party: List<Mon>, foes: List<Mon>): Boolean {
    fun fits(pos: Int, side: List<Mon>): Boolean {
        val b = battleMons[pos]
        return b.species == 0 || side.isEmpty() || side.any { it.species == b.species && it.level == b.level }
    }
    if (battleMons.all { it.species == 0 }) return false
    return fits(BATTLE_POS_OPPONENT_LEFT, foes) && fits(BATTLE_POS_OPPONENT_RIGHT, foes) &&
        fits(BATTLE_POS_PLAYER_LEFT, party)
}

fun readNativeTelemetry(client: MemoryReader, cfg: NativeConfig, moveWatch: MoveLearningWatch? = null): Telemetry {
    val frameCounter = runCatching { u32le(client.readCoreMemory(cfg.gMainVblankCtr, 4), 0) }.getOrDefault(0L)

    // --- party ---
    val count = (client.readCoreMemory(cfg.playerPartyCount, 1)[0].toInt() and 0xFF).coerceAtMost(PARTY_SIZE)
    val party = mutableListOf<Mon>()
    if (count > 0) {
        val raw = client.readCoreMemory(cfg.playerParty, count * cfg.monStride)
        for (i in 0 until count) decodePartyMon(raw, i * cfg.monStride, cfg.monLayout)?.let {
            party.add(it.masked(cfg).withNativeGender(raw, i * cfg.monStride, cfg.partyMonLayout, cfg.eggSpecies))
        }
    }

    // --- battle --- (.inBattle is bit 1 of the byte at gMain+0x439)
    val inBattle = runCatching { (client.readCoreMemory(cfg.gMainInBattle, 1)[0].toInt() and 0x02) != 0 }
        .getOrDefault(false)
    var isDouble = false
    var isTrainer = false
    var trainerRead = false
    var tutorial = false
    var linked = false
    var typeFlags = 0
    var catchRead: CatchRead? = null
    var foeBattler = -1
    // Which battler is at each position, so gBattlerPartyIndexes can be read by position.
    val battlerAt = IntArray(4) { -1 }
    val battleMons = MutableList(4) { emptyBattleMon() }
    // battleMons == 0: not found for this game - show the battle as on with no
    // mons rather than decoding whatever sits at another build's address.
    if (inBattle && cfg.battleMons != 0L) {
        runCatching { client.readCoreMemory(cfg.battleTypeFlags, 4) }
            .onSuccess {
                typeFlags = u32le(it, 0).toInt()
                linked = (u32le(it, 0).toInt() and BATTLE_TYPE_LINK) != 0
                isDouble = (u32le(it, 0).toInt() and BATTLE_TYPE_DOUBLE) != 0
                isTrainer = (u32le(it, 0).toInt() and BATTLE_TYPE_TRAINER) != 0
                trainerRead = cfg.battleTypeFlags != 0L
                tutorial = (u32le(it, 0).toInt() and BATTLE_TYPE_CATCH_TUTORIAL) != 0 &&
                    (activeGame == GameKind.FIRERED || activeGame == GameKind.EMERALD)
            }
        val nRaw = runCatching { client.readCoreMemory(cfg.battlersCount, 1) }.getOrNull()
        val posRaw = runCatching { client.readCoreMemory(cfg.battlerPositions, 4) }.getOrNull()
        val layout = cfg.battleMonLayout
        val monsRaw = client.readCoreMemory(cfg.battleMons, 4 * layout.size)
        // A game that keeps shininess as bits of its own: never from the battlers' personality (matched below).
        val pidShiny = if (cfg.partyMonLayout.shinyBits < 0) cfg.shinyBelow else 0
        val n = (nRaw?.get(0)?.toInt()?.and(0xFF)?.takeIf { it in 1..4 }) ?: 4
        for (battler in 0 until n) {
            val pos = (posRaw?.get(battler)?.toInt()?.and(0xFF)?.takeIf { it < 4 }) ?: battler
            decodeBattleMon(monsRaw, battler * layout.size, layout, pidShiny)?.let { battleMons[pos] = teraTyped(client, cfg, battler, pos, it) }
            if (pos == BATTLE_POS_OPPONENT_LEFT) foeBattler = battler
            battlerAt[pos] = battler
        }
        // A joined co-op battle's partner is not the link master: only the master runs the engine, so its gBattleMons
        // stay zero. Its party RAM is live (gPlayerParty holds both teams, gEnemyParty the foes), so the battlers come from there.
        if (linked && battleMons.all { it.species == 0 } && cfg.battlerPartyIndexes != 0L) runCatching {
            val idx = client.readCoreMemory(cfg.battlerPartyIndexes, 8)
            fun slot(base: Long, i: Int): Mon? = if (i !in 0 until PARTY_SIZE) null else {
                val raw = client.readCoreMemory(base + i * cfg.monStride, cfg.monStride)
                decodePartyMon(raw, 0, cfg.monLayout)?.masked(cfg)?.takeIf { m -> m.species != 0 }
            }
            fun asBattler(m: Mon?): BattleMon? = m?.let {
                val st = activeSpeciesTypeData[it.species]
                BattleMon(it.species, it.level, st?.type1 ?: TYPE_NONE, st?.type2 ?: TYPE_NONE, it.hp, it.maxHp, it.status,
                    it.moves, it.pp, item = it.heldItem)
            }
            for (b in intArrayOf(0, 2)) asBattler(slot(cfg.playerParty, u16le(idx, b * 2)))?.let { battleMons[b] = it }
            // The foes: the battlers' own slots when they hold a Pokémon, else the first still standing.
            val alive = (0 until PARTY_SIZE).filter { slot(cfg.enemyParty, it)?.let { m -> m.hp > 0 } == true }.toMutableList()
            for (b in intArrayOf(1, 3)) {
                val own = u16le(idx, b * 2).takeIf { it in alive }
                val i = own ?: alive.firstOrNull() ?: continue
                alive.remove(i)
                asBattler(slot(cfg.enemyParty, i))?.let { battleMons[b] = it }
            }
        }
        // The game's own ball throw, where it's retail's (CatchChance): what it reads for a throw now, and the foes' EV
        // yields from the same gBaseStats.
        CatchChance.active?.let { sites ->
            for (pos in intArrayOf(BATTLE_POS_OPPONENT_LEFT, BATTLE_POS_OPPONENT_RIGHT)) {
                val b = battleMons[pos].takeIf { it.species != 0 } ?: continue
                runCatching { CatchChance.evYield(client, sites, b.species) }.getOrNull()?.let { battleMons[pos] = b.copy(evYield = it) }
            }
            if (trainerRead && !linked) {
                catchRead = runCatching { CatchChance.read(client, sites, typeFlags, battleMons[BATTLE_POS_OPPONENT_LEFT]) }.getOrNull()
            }
        }
    }

    // --- location ---
    var x = 0; var y = 0; var mapGroup = 0; var mapNum = 0
    readNativePosition(client, cfg)?.let { x = it.x; y = it.y; mapGroup = it.mapGroup; mapNum = it.mapNum }
    val regionMapSectionId = runCatching {
        val b = client.readCoreMemory(cfg.mapHeader + MAP_HEADER_REGION_MAPSEC_OFF, 2)
        val id = if (cfg.mapSecWide) u16le(b, 0) else b[0].toInt() and 0xFF
        if (cfg.altMapSecGroups?.contains(mapGroup) == true) 0x100 + id else id
    }.getOrDefault(0)
    val facing = runCatching {
        client.readCoreMemory(cfg.objectEvents + cfg.objectFacingOff, 1)[0].toInt() and 0x0F
    }.getOrDefault(0)

    // --- bag (throttled) ---
    bagTick++
    if (!bagValid || bagTick % BAG_REFRESH_EVERY == 0) {
        runCatching { readNativeBag(client, cfg) }.onSuccess { lastBag = it; bagValid = true }
    }
    val items = lastBag

    val battleInput = if (inBattle) readNativeBattleInputFast(client, cfg) else null

    val pokedex = cfg.pokedex?.let { runCatching { readPokedexState(client, cfg, ModernEmerald.dexFor(it)) }.getOrNull() }
    val progress = cfg.guideTables?.let { runCatching { readSaveProgress(client, cfg, it) }.getOrNull() }
    // MISSIONS: the game's own mission log (Unbound's), its words left in the ROM.
    val missions = cfg.missions?.takeIf { MissionLogs.enabled }?.let { t ->
        runCatching {
            readMissionSave(client, cfg, t)?.let { save ->
                MissionLogs.read(client, t, save) { sp -> cfg.pokedex?.let { PokedexSource.nationalOf(it, sp) } ?: sp }
            }
        }.getOrNull()
    }
    // A save that plays randomized wild Pokémon (Wishes of Tomorrow's randomizer): the GUIDE swaps them the same way.
    GuideRandomizer.update(cfg.guideTables, progress, cfg.pokedex)
    // gEnemyParty: a trainer's whole party (the FOE TEAM strip), or the wild
    // one(s) - read in every battle for the foes' IVs.
    // Keep each foe's slot too: with two trainers the second team starts at slot 3, even if the first has a gap.
    val foeRead = if (inBattle && cfg.enemyParty != 0L) runCatching {
        val raw = client.readCoreMemory(cfg.enemyParty, PARTY_SIZE * cfg.monStride)
        (0 until PARTY_SIZE).mapNotNull { i -> decodePartyMon(raw, i * cfg.monStride, cfg.monLayout)?.masked(cfg)?.let { i to it } }
            .filter { it.second.species != 0 }
    }.getOrDefault(emptyList()) else emptyList()
    val battleFoes = foeRead.map { it.second }
    // A game whose battlers don't tell (Elite Redux and R.O.W.E. keep shininess as bits of the party record alone): the
    // foe's SHINY marks from its gEnemyParty record, matched by species, level and HP.
    if (cfg.shinyBelow > 0 && (cfg.battleMonLayout.personality < 0 || cfg.partyMonLayout.shinyBits >= 0)) {
        for (pos in listOf(BATTLE_POS_OPPONENT_LEFT, BATTLE_POS_OPPONENT_RIGHT)) {
            val b = battleMons[pos].takeIf { it.species != 0 } ?: continue
            val mon = battleFoes.firstOrNull { it.species == b.species && it.level == b.level && it.hp == b.hp } ?: continue
            if (mon.shiny) battleMons[pos] = b.copy(shiny = true)
        }
    }
    if (!inBattle) battlersFresh = false
    // The battle menu waiting for the player: the game has loaded both sides by then (and a game whose party read
    // doesn't match its battlers - a hack masking species another way - still gets its battlers there).
    else if (!battlersFresh) battlersFresh = freshBattlers(battleMons, party, battleFoes) ||
        battleMenuWaits(battleInput?.second ?: BATTLE_INPUT_NONE)
    // The first frames of a battle: the game has set inBattle and built gEnemyParty, but gBattleMons still hold the last
    // battle's Pokémon until the intro copies the new ones in. Show no battlers until they match the parties once (after
    // that a Transform may change a battler's species, so it isn't checked again). A trainer's "wants to battle!" waits as
    // long as the player likes, so there's no time limit.
    if (inBattle && !battlersFresh) { for (i in battleMons.indices) battleMons[i] = emptyBattleMon(); catchRead = null }
    val enemyParty = if (isTrainer) battleFoes else emptyList()
    // The foe (left) that's out, and the one it's about to send in.
    var enemyActive = -1
    var enemyNext = -1
    if (enemyParty.isNotEmpty() && foeBattler >= 0 && cfg.battlerPartyIndexes != 0L) runCatching {
        enemyActive = u16le(client.readCoreMemory(cfg.battlerPartyIndexes + foeBattler * 2L, 2), 0)
            .takeIf { it in enemyParty.indices } ?: -1
        val bs = if (cfg.battleStructStatic) cfg.battleStructPtr else u32le(client.readCoreMemory(cfg.battleStructPtr, 4), 0)
        if (bs in 0x02000000L until 0x04000000L) {
            enemyNext = (client.readCoreMemory(bs + cfg.monToSwitchIntoOff + foeBattler, 1)[0].toInt() and 0xFF)
                .takeIf { it in enemyParty.indices } ?: -1
        }
    }

    // Party slot of each battler, by position. Only BATTLE FOCUS uses it, for double battles.
    val battlerPartySlots = if (inBattle && cfg.battlerPartyIndexes != 0L) runCatching {
        val raw = client.readCoreMemory(cfg.battlerPartyIndexes, 8)
        battlerAt.map { b -> if (b < 0) -1 else u16le(raw, b * 2) }
    }.getOrDefault(emptyList()) else emptyList()

    // A double's second Pokémon choosing: the party mon the first one is already going to switch to (gBattleStruct ->
    // monToSwitchIntoId[0], 6 for none), which the game refuses for this one too.
    val battleSwitchPick = if (inBattle && isDouble && cfg.battleStructPtr != 0L && cfg.monToSwitchIntoOff != 0 &&
        battleInput?.first == BATTLE_POS_PLAYER_RIGHT) runCatching {
        val bs = if (cfg.battleStructStatic) cfg.battleStructPtr else u32le(client.readCoreMemory(cfg.battleStructPtr, 4), 0)
        if (bs !in 0x02000000L until 0x04000000L) -1
        else (client.readCoreMemory(bs + cfg.monToSwitchIntoOff, 1)[0].toInt() and 0xFF).takeIf { it in party.indices } ?: -1
    }.getOrDefault(-1) else -1

    // The summary screen's SELECT_MOVE mode: the game is asking which move to forget. Its state outlives the screen,
    // so MoveLearningWatch pairs it with a fresh gMoveToLearn / gPartyMenu.data1 event and, where the game frees
    // sMonSummaryScreen without nulling it (Heart and Soul), requires gMain.callback2 == summaryMainCb.
    val summaryCbActive = cfg.summaryMainCb == 0L ||
        runCatching { u32le(client.readCoreMemory(cfg.gMain + 4, 4), 0) }.getOrDefault(0L) == cfg.summaryMainCb
    val summaryPtr = if (cfg.summaryScreen == 0L || !summaryCbActive) 0L else
        runCatching { u32le(client.readCoreMemory(cfg.summaryScreen, 4), 0) }.getOrDefault(-1L)
    val summary = if (summaryPtr <= 0L || summaryPtr < 0x02000000L || summaryPtr >= 0x02040000L || summaryPtr and 3L != 0L) {
        null
    } else if (cfg.summaryFireRed) runCatching {
        // Read through the input state, past moveIds[4].
        val raw = client.readCoreMemory(summaryPtr + FRLG_SUMMARY_MODE_OFF, FRLG_SUMMARY_INPUT_STATE_OFF - FRLG_SUMMARY_MODE_OFF + 1)
        val mode = raw[0].toInt() and 0xFF
        val page = raw[FRLG_SUMMARY_PAGE_OFF - FRLG_SUMMARY_MODE_OFF].toInt() and 0xFF
        val inputState = raw[FRLG_SUMMARY_INPUT_STATE_OFF - FRLG_SUMMARY_MODE_OFF].toInt() and 0xFF
        // Backing out to the plain moves page sets the page to 2; picking a move starts the exit fade (state 6) without
        // clearing either: both mean the replacement page is gone though the struct lives on.
        if (mode != FRLG_SUMMARY_MODE_SELECT_MOVE || page != FRLG_SUMMARY_PAGE_MOVES_INFO || inputState >= FRLG_SUMMARY_INPUT_EXIT) null
        else SummarySelect(
            // In the watch's terms (cfg.summarySelectMode), not the game's 2.
            mode = cfg.summarySelectMode,
            mon = client.readCoreMemory(cfg.summaryScreen + cfg.summaryMonIndexOff, 1)[0].toInt() and 0xFF,
            newMove = u16le(raw, FRLG_SUMMARY_NEW_MOVE_OFF - FRLG_SUMMARY_MODE_OFF),
        )
    }.getOrNull() else runCatching {
        val base = minOf(cfg.summaryModeOff, cfg.summaryCurMonOff, cfg.summaryNewMoveOff)
        val end = maxOf(cfg.summaryModeOff + 1, cfg.summaryCurMonOff + 1, cfg.summaryNewMoveOff + 2)
        val raw = client.readCoreMemory(summaryPtr + base, (end - base).toInt())
        SummarySelect(
            mode = raw[(cfg.summaryModeOff - base).toInt()].toInt() and 0xFF,
            mon = raw[(cfg.summaryCurMonOff - base).toInt()].toInt() and 0xFF,
            newMove = u16le(raw, (cfg.summaryNewMoveOff - base).toInt()),
        )
    }.getOrNull()
    // FireRed / LeafGreen's summary carries the move being learned itself (moveIds[4]), and its page / input state say
    // when it's up; Emerald pairs its struct with gMoveToLearn or gPartyMenu.data1.
    val levelMove = if (cfg.summaryFireRed) summary?.newMove ?: 0 else if (cfg.moveToLearn == 0L) 0 else
        runCatching { u16le(client.readCoreMemory(cfg.moveToLearn, 2), 0) }.getOrDefault(0)
    // gPartyMenu.data1 (s16 at +0xE): the move a TM / tutor / party-menu learn is teaching.
    val menuMove = if (cfg.partyMenu == 0L) 0 else
        runCatching { u16le(client.readCoreMemory(cfg.partyMenu + 14, 4), 0) }.getOrDefault(0)
    val moveLearning = moveWatch?.check(
        levelMove = levelMove,
        menuMove = menuMove,
        mode = summary?.mode ?: 0,
        newMove = summary?.newMove?.takeIf { it in 1..0x7FF } ?: 0,
        monIndex = summary?.mon ?: -1,
        partySize = party.size,
        selectMode = cfg.summarySelectMode,
    )

    return Telemetry(
        frameCounter = frameCounter,
        inBattle = inBattle,
        isDoubleBattle = isDouble,
        mapGroup = mapGroup,
        mapNum = mapNum,
        regionMapSectionId = regionMapSectionId,
        x = x,
        y = y,
        facingDirection = facing,
        partyCount = party.size,
        party = party,
        battleMons = battleMons,
        itemCount = items.size,
        items = items,
        icons = cfg.iconTables,   // 0s for games we don't have addresses for
        battleActiveBattler = battleInput?.first ?: 0,
        battleInputState = battleInput?.second ?: BATTLE_INPUT_NONE,
        battleSwitchPick = battleSwitchPick,
        pokedex = pokedex,
        progress = progress,
        innates = Innates.read(client, cfg, progress, inBattle),
        missions = missions,
        guideTables = cfg.guideTables,
        enemyParty = enemyParty,
        battleFoes = battleFoes,
        // The catching lesson (Viridian's old man, Wally on Route 102) is no encounter of the player's: not judged
        // (GitHub #829: LeafGreen's WEEDLE was counted).
        isTrainerBattle = if (inBattle && trainerRead && !tutorial) isTrainer else null,
        enemyActive = enemyActive,
        enemyNext = enemyNext,
        battlerPartySlots = battlerPartySlots,
        enemyPartySlots = if (isTrainer) foeRead.map { it.first } else emptyList(),
        money = readMoney(client, cfg),
        moveLearning = moveLearning,
        catchRead = catchRead,
    ).withMapShape(readMapShape(client, cfg.mapHeader,
        cfg.mapTypeOff.takeIf { it >= 0 } ?: (MAP_HEADER_MAP_TYPE_OFF + if (cfg.mapSecWide) 1 else 0))).copy(
        playerGender = readPlayerGender(client, cfg),
        mapSecName = if (regionMapSectionId == 0) readHubName(client, cfg) else null,
        trainerCard = readTrainerCard(client, cfg),
        pcBoxes = if (cfg.pokemonStoragePtr != 0L) readPcBoxes(client, cfg) else null,
    ).let { t ->
        // The DEX's PARTY + PC in a game whose BOXES aren't read but LEVEL UP ALL knows the storage of (Monomyth).
        if (t.pcBoxes != null) t else t.copy(boxSpecies = cfg.levelUpAll?.let { runCatching { boxSpecies(client, it) }.getOrNull() })
    }
}

// struct PokemonStorage (pokefirered's include/pokemon_storage_system.h): u8 currentBox (+ 3 bytes of padding), then
// boxes[14][30] of BoxPokemon, boxNames[14][9], boxWallpapers[14].
const val PC_BOXES = 14
const val PC_BOX_SLOTS = 30
private const val PC_BOX_NAME_LEN = 9
private const val PC_STORAGE_MONS_OFF = 4

/**
 * How a game keeps its PC boxes ([readPcBoxes]): vanilla's struct PokemonStorage behind [NativeConfig.pokemonStoragePtr]
 * with [boxes] boxes of [recordSize]-byte records in [format], or CFRU's 25 boxes in its own places ([cfru]). [direct]:
 * the struct sits at [NativeConfig.pokemonStoragePtr] itself (Ruby / Sapphire's gPokemonStorage, no pointer).
 */
data class PcStorageLayout(
    val boxes: Int = PC_BOXES,
    val recordSize: Int = BOX_MON_SIZE,
    val format: BoxRecordFormat = BoxRecordFormat.ENCRYPTED,
    val cfru: CfruStorage? = null,
    val direct: Boolean = false,
    val expansionSpecies: PcSpeciesInfo? = null,
    /** Where the records start (after the current box, or a header of the game's own) and the current box's byte (-1:
     * none known, box 1 first). */
    val monsOff: Int = PC_STORAGE_MONS_OFF,
    val currentBoxOff: Int = 0,
    /** The struct's first word when it has a header of its own (0 = none): anything else isn't this layout's storage. */
    val magic: Long = 0L,
    /** A [BoxRecordFormat.PLAIN] record's IV word, from its growth substruct. */
    val plainIvs: Int = PLAIN_BOX_IVS,
) {
    /** The struct's bytes: current box, the records, the names, the wallpapers (CFRU's stays vanilla's size). */
    val size: Int get() = if (cfru != null) CFRU_STORAGE_SIZE else monsOff + boxes * PC_BOX_SLOTS * recordSize + boxes * (PC_BOX_NAME_LEN + 1)
}

/** gSpeciesInfo for packed expansion boxes, where the full Pokédex layout is unavailable. */
data class PcSpeciesInfo(val table: Long, val stride: Int, val count: Int)

/**
 * CFRU's PC (Complete-Fire-Red-Upgrade's src/pokemon_storage_system.c): 25 boxes of 58-byte CompressedPokemon. Boxes
 * 1-19 fill vanilla's struct PokemonStorage at [storage] (its 14 x 30 x 80 bytes hold 19 x 30 x 58), boxes 20-25 sit at
 * [extraBoxes] (one address per box); boxes 1-14's names and wallpapers are vanilla's, boxes 15-25's names count back
 * from box 1's (9 bytes each) and their wallpapers follow box 19's last record. The game's code hardcodes it all, so
 * the storage pointer must lead to [storage]. A record keeps no PP: they're worked out from the moves' base PP in the
 * ROM's gBattleMoves ([movesTable], 12-byte records, PP at +4), as the game does (CalculatePPWithBonus). The level comes
 * from CFRU's own gExperienceTables ([expTables]: 6 rows of 256 levels; its medium slow is a point under vanilla's at a
 * few levels - 134 for Lv5, not 135).
 */
data class CfruStorage(val storage: Long, val extraBoxes: List<Long>, val movesTable: Long, val expTables: Long)

const val CFRU_PC_BOXES = 25
private const val CFRU_BOXES_IN_PLACE = 19
private const val CFRU_RECORD = 58
private const val CFRU_NAMES_OFF = 0x8344
private const val CFRU_WALLPAPERS_OFF = 0x83C2
private const val CFRU_STORAGE_SIZE = CFRU_WALLPAPERS_OFF + PC_BOXES
private const val CFRU_EXTRA_WALLPAPERS_OFF = PC_STORAGE_MONS_OFF + CFRU_BOXES_IN_PLACE * PC_BOX_SLOTS * CFRU_RECORD

val VANILLA_PC_STORAGE = PcStorageLayout()

/** SoulGold: 15 boxes of its 76-byte plaintext BoxPokemon (its 96-byte struct Pokemon up to the status; headless on the
 * user's save, `soulgold_party`: 31 boxed Pokémon, each one's stats worked out the game's way equal to a party copy's). */
val SOULGOLD_PC_STORAGE = PcStorageLayout(boxes = 15, recordSize = 0x4C, format = BoxRecordFormat.PLAIN)

/** SoulGold v1.2.1: 21 boxes of 68-byte records after a 0x194-byte header ("BX21", u16 1, ...): v1.2's record without 8
 * bytes, its IV word at +0x20 of the growth substruct (not +0x28) and its PP bit-packed like the party's. v1.2's layout
 * read its boxes as other Pokémon (a player's Arceus at Lv100 it didn't have, the box names blank). Headless: the
 * user's v1.1.4 save, 31 boxed, on v1.2.1 (`soulgold_v121_boxes`), the same Pokémon as v1.1.4 reads. Its current box
 * isn't found yet: box 1 first. */
val SOULGOLD_V1_2_1_PC_STORAGE = PcStorageLayout(
    boxes = 21, recordSize = 0x44, format = BoxRecordFormat.PLAIN, monsOff = 0x194, currentBoxOff = -1, magic = 0x31325842L,
    plainIvs = 0x20,
)

/** Ruby / Sapphire: vanilla's boxes in gPokemonStorage itself (their save blocks never move: 0x020300A0 in English). */
val STATIC_PC_STORAGE = PcStorageLayout(direct = true)

/** Odyssey, Gaia: vanilla's 14 boxes of 80 bytes, plaintext like their party (the party struct's first 80 bytes, byte for
 * byte: the game's SendMonToPC headless, a party Pokémon sent into boxes 1 and 14, `odyssey_boxes` / `gaia_boxes`). */
val PLAIN_PC_STORAGE = PcStorageLayout(format = BoxRecordFormat.PLAIN)

/** CFRU's 25 boxes at its own addresses, a hack's gBattleMoves ([movesTable]) giving the PP and its gExperienceTables
 * ([expTables]) the level. */
private fun cfruPcStorage(movesTable: Long, expTables: Long) = PcStorageLayout(
    boxes = CFRU_PC_BOXES, recordSize = CFRU_RECORD, format = BoxRecordFormat.CFRU,
    cfru = CfruStorage(
        storage = 0x02029314L,
        extraBoxes = listOf(0x0203CB44L, 0x0203CB44L + 30 * 58, 0x0203CB44L + 60 * 58, 0x02027434L, 0x02027434L + 30 * 58, 0x02024638L),
        movesTable = movesTable, expTables = expTables,
    ),
)

/** Unbound (CFRU's own addresses): checked headless - the game's SendMonToPC put a party Pokémon at box 1's, 20's, 23's
 * and 25's place with the current box set before each, record for record equal to it. */
val UNBOUND_PC_STORAGE = cfruPcStorage(0x08A769AFL, 0x08A79560L)

// The other CFRU hacks keep Unbound's places (each checked the same way: `<hack>_boxes`); their gBattleMoves is the word
// in the literal pools where Unbound's code loads its own (122+ places each, every move's PP retail's), their
// gExperienceTables the word where FireRed rev 0's code loads its own (all 18).
val RADICAL_RED_PC_STORAGE = cfruPcStorage(0x091521D0L, 0x0915514CL)
val AMETHYST_PC_STORAGE = cfruPcStorage(0x089B6358L, 0x089C419CL)
val AMETHYST_V141_PC_STORAGE = cfruPcStorage(0x089FFCA8L, 0x08A0DAECL)
/** v1.4.3: the same, its gBattleMoves and the second table 0x1E10 later (the same literal-pool slots). */
val AMETHYST_V143_PC_STORAGE = cfruPcStorage(0x08A01AB8L, 0x08A0F8FCL)
val SWORD_SHIELD_PC_STORAGE = cfruPcStorage(0x094BFA7CL, 0x094C24E8L)
val GS_CHRONICLES_PC_STORAGE = cfruPcStorage(0x09D10BE3L, 0x09D13854L)

// CFRU's gExperienceTables as read from the ROM (levels 0..100 of each row), by address.
private val cfruExpTableCache = HashMap<Long, Array<IntArray>>()
private val cfruExpTableLock = SynchronizedObject()

private fun cfruExpTables(c: MemoryReader, at: Long): Array<IntArray>? = synchronized(cfruExpTableLock) {
    cfruExpTableCache[at] ?: runCatching {
        Array(6) { r -> c.readCoreMemory(at + r * 256L * 4, 101 * 4).let { b -> IntArray(101) { u32le(b, 4 * it).toInt() } } }
            // A real table climbs from 0: anything else (no ROM on the bus) falls back to vanilla's.
            .takeIf { t -> t.all { it[0] == 0 && it[2] > 0 && it[100] > it[50] } }
    }.getOrNull()?.also { cfruExpTableCache[at] = it }
}

// The last storage read and what it decoded to: the boxes only change while the player is at a PC, so a sample whose
// bytes are the same hands back the same object (the BOXES tab then has nothing to redraw).
/** Guards [lastStorageRaw] / [lastStorage] (SnapshotView's box views too). */
internal val pcBoxesLock = SynchronizedObject()
private var lastStorageRaw: ByteArray? = null
private var lastStorage: PcBoxes? = null
private var lastStorageArceus = false   // the boxes' stats depend on Hasep's ARCEUS FORMULAS too
private var pcReadScratch: ByteArray? = null
private val pcPtrScratch = ByteArray(4)

internal fun bytesEqual(a: ByteArray, b: ByteArray, len: Int): Boolean {
    for (i in 0 until len) {
        if (a[i] != b[i]) return false
    }
    return true
}

/**
 * The PC's boxes through [NativeConfig.pokemonStoragePtr] laid out as [NativeConfig.pcStorage] says, each slot decoded
 * like a party member's (gender, egg, shiny) with its level and stats worked out ([decodeBoxMon]: base stats and growth
 * rates from the ROM's DEX tables). Null when the pointer doesn't lead into EWRAM (or, CFRU, to its storage).
 */
internal fun readPcBoxes(c: MemoryReader, cfg: NativeConfig): PcBoxes? = runCatching {
    val layout = cfg.pcStorage
    val cfru = layout.cfru
    val rec = layout.recordSize
    val expansion = layout.expansionSpecies
    val ramEnd = if (expansion == null) 0x04000000L else 0x02040000L
    // The struct, then (CFRU) its boxes kept elsewhere, one after another.
    val boxBytes = PC_BOX_SLOTS * rec
    val extraBoxes = cfru?.extraBoxes
    val totalLen = layout.size + (extraBoxes?.size ?: 0) * boxBytes
    var arceus = false
    val raw: ByteArray = synchronized(pcBoxesLock) {
        val at = if (layout.direct) cfg.pokemonStoragePtr else {
            if (!c.readInto(cfg.pokemonStoragePtr, pcPtrScratch, 0, 4)) return null
            u32le(pcPtrScratch, 0)
        }
        if (at !in 0x02000000L until ramEnd - layout.size) return null
        if (cfru != null && at != cfru.storage) return null
        var scratch = pcReadScratch
        if (scratch == null || scratch.size < totalLen) {
            scratch = ByteArray(totalLen)
            pcReadScratch = scratch
        }
        if (!c.readInto(at, scratch, 0, layout.size)) return null
        if (layout.magic != 0L && u32le(scratch, 0) != layout.magic) return null
        if (extraBoxes != null) {
            for (i in extraBoxes.indices) {
                if (!c.readInto(extraBoxes[i], scratch, layout.size + i * boxBytes, boxBytes)) return null
            }
        }
        // With Hasep's ARCEUS FORMULAS on, the game's stats aren't the classic ones (hasepArceusStats).
        arceus = runningHasep?.let { hasepArceusFormulasOn(it, c::readCoreMemory) } == true
        val prev = lastStorageRaw
        if (arceus == lastStorageArceus && prev != null && prev.size == totalLen && bytesEqual(scratch, prev, totalLen)) {
            lastStorage?.let { return it }
        }
        scratch.copyOf(totalLen)
    }
    val statsFormula = if (arceus) ::hasepArceusStats else ::gen3Stats
    val dex = cfg.pokedex?.let(ModernEmerald::dexFor)
    val records = HashMap<Int, ByteArray?>()
    fun expansionRecord(species: Int): ByteArray? = expansion
        ?.takeIf { species in 1 until it.count }
        ?.let { table -> records.getOrPut(species) {
            runCatching { c.readCoreMemory(table.table + species.toLong() * table.stride, 0x16) }
                .getOrNull()?.takeIf { it.size == 0x16 && (it[0].toInt() and 0xFF) in 1..255 }
        } }
    val base = { species: Int ->
        expansionRecord(species)?.let { data -> IntArray(6) { data[it].toInt() and 0xFF } }
            ?: dex?.let { PokedexSource.baseStats(it, species) }
    }
    val growth = { species: Int ->
        expansionRecord(species)?.let { it[0x15].toInt() and 0xFF }
            ?: dex?.let { PokedexSource.growthRate(it, species) }
    }
    val expTables = cfru?.let { cfruExpTables(c, it.expTables) } ?: gen3ExperienceTables
    val pp = HashMap<Int, Int?>()
    val movePp = { move: Int ->
        pp.getOrPut(move) {
            cfru?.let { runCatching { c.readCoreMemory(it.movesTable + 12L * move + 4, 1)[0].toInt() and 0xFF }.getOrNull() }
        }
    }
    fun slot(b: Int, s: Int): Int = when {
        cfru == null || b < CFRU_BOXES_IN_PLACE -> layout.monsOff + (b * PC_BOX_SLOTS + s) * rec
        else -> layout.size + ((b - CFRU_BOXES_IN_PLACE) * PC_BOX_SLOTS + s) * rec
    }
    val namesOff = layout.monsOff + layout.boxes * PC_BOX_SLOTS * rec
    fun name(b: Int): Int = when {
        cfru == null -> namesOff + b * PC_BOX_NAME_LEN
        b < PC_BOXES -> CFRU_NAMES_OFF + b * PC_BOX_NAME_LEN
        else -> CFRU_NAMES_OFF - (b - PC_BOXES + 1) * PC_BOX_NAME_LEN
    }
    fun wallpaper(b: Int): Int = when {
        cfru == null -> namesOff + layout.boxes * PC_BOX_NAME_LEN + b
        b < PC_BOXES -> CFRU_WALLPAPERS_OFF + b
        else -> CFRU_EXTRA_WALLPAPERS_OFF + (b - PC_BOXES)
    }
    val boxes = List(layout.boxes) { b ->
        PcBox(
            name = Gen3Text.decode(raw, name(b), PC_BOX_NAME_LEN),
            wallpaper = raw[wallpaper(b)].toInt() and 0xFF,
            mons = List(PC_BOX_SLOTS) { s ->
                val o = slot(b, s)
                decodeBoxMon(
                    raw, o, cfg.monLayout, base, layout.format, growth, movePp, expTables,
                    speciesMask = if (expansion == null) 0xFFFF else cfg.speciesMask,
                    expMask = if (expansion == null) 0xFFFFFFFFL else 0x1FFFFFL,
                    stats = statsFormula, plainIvs = layout.plainIvs,
                )?.masked(cfg)?.withNativeGender(raw, o, cfg.partyMonLayout, cfg.eggSpecies)
            },
        )
    }
    val current = if (layout.currentBoxOff < 0) 0 else raw[layout.currentBoxOff].toInt() and 0xFF
    PcBoxes(currentBox = current.coerceIn(0, layout.boxes - 1), boxes = boxes).also {
        synchronized(pcBoxesLock) { lastStorageRaw = raw; lastStorage = it; lastStorageArceus = arceus }
    }
}.getOrNull()

/**
 * Pokémon Quetzal's bag: no gBagPockets, but a "BAG3" bit stream in SaveBlock1
 * (read off the game's own code, 0x0813C5B4-0x0813CDC0). Stream byte o sits at
 * SB1 + [off] + o up to [splitAt], at SB1 + [tailOff] + o after it; bits run
 * little-endian. A 16-byte header ("BAG3", u16 version 2, u16, then u16 counts:
 * item slots in all, key items in all, item slots in the bag, key items in the
 * bag - the slots past the bag's are the PC's), then 25-bit item slots from bit
 * 0x80 (id: 11 bits, quantity: 14 bits XOR the encryption key) and 11-bit key
 * item ids from bit [keyItemsBit]. Which pocket an item goes in is its gItems
 * entry's ([pockets], generated).
 */
data class Bag3Layout(
    val off: Long, val splitAt: Int, val tailOff: Long, val keyItemsBit: Int, val pockets: Map<Int, Int>,
)

/**
 * Quetzal Alpha 9 v1's bag, a "BAG4" record in three pieces of SaveBlock1 (its offsets 0..0xC07 at [off], 0xC08..0x10DF at
 * [midOff], the rest at [tailOff], as offsets from 0xC08 - the game's own accessor, 0x08142D40 in English v1). It keeps a
 * bag per campaign: byte 5 is the current one (0..2). Header: "BAG4", version 4 at +4; key items per bag at +8 / +9 / +0xA;
 * from +0x10, 30 u16 running totals of item entries, 10 pockets per bag. Item entry n is 22 bits at bit 0x300 * 8 + 22 n:
 * the low 8 an index into its pocket's ROM list of item ids ([lists] / [counts]: 11 lists, a pointer / u16 length each),
 * the high 14 the quantity XOR the encryption key. Key item j of bag g is a byte at 0x100 + 128 g + j: its index (low 7
 * bits) into the 11th list. Read off the game's code (the BAG4 check 0x08144F88, the entry and key readers) and checked
 * against v0's BAG3 of the same saves, item for item.
 */
data class Bag4Layout(
    val off: Long, val midOff: Long, val tailOff: Long, val lists: Long, val counts: Long, val pockets: Map<Int, Int>,
)

private fun readBag4(c: MemoryReader, cfg: NativeConfig, b: Bag4Layout): List<Item>? {
    val sb1 = saveBlock1(c, cfg)
    val sb2 = saveBlock2(c, cfg)
    if (sb1 !in 0x02000000L until 0x04000000L || sb2 !in 0x02000000L until 0x04000000L) return null
    val key = u32le(c.readCoreMemory(sb2 + cfg.encryptionKeyOff, 4), 0).toInt() and 0x3FFF
    val head = c.readCoreMemory(sb1 + b.off, 0xC08)
    val mid = c.readCoreMemory(sb1 + b.midOff, 0x4D8)
    val tail = c.readCoreMemory(sb1 + b.tailOff + 0x4D8, 0x400)
    fun byte(o: Int): Int = when {
        o < 0xC08 -> head.getOrElse(o) { 0 }
        o - 0xC08 < 0x4D8 -> mid.getOrElse(o - 0xC08) { 0 }
        else -> tail.getOrElse(o - 0xC08 - 0x4D8) { 0 }
    }.toInt() and 0xFF
    fun u16(o: Int) = byte(o) or (byte(o + 1) shl 8)
    if (byte(0) != 'B'.code || byte(1) != 'A'.code || byte(2) != 'G'.code || byte(3) != '4'.code || byte(4) != 4) return null
    val bag = byte(5).takeIf { it <= 2 } ?: return null
    val lists = c.readCoreMemory(b.lists, 11 * 4)
    val counts = c.readCoreMemory(b.counts, 11 * 2)
    fun itemAt(list: Int, index: Int): Int {
        if (index >= u16le(counts, 2 * list)) return 0
        return u16le(c.readCoreMemory(u32le(lists, 4 * list) + 2 * index, 2), 0)
    }
    val out = mutableListOf<Item>()
    var n = if (bag == 0) 0 else u16(0x10 + 2 * (10 * bag - 1))
    for (p in 0 until 10) {
        val end = u16(0x10 + 2 * (10 * bag + p))
        while (n < end && n < 0x5BC && out.size < BAG_MAX_ITEMS) {
            val bit = 0x300 * 8 + 22 * n
            var v = 0L
            for (k in 0 until 4) v = v or (byte((bit ushr 3) + k).toLong() shl (8 * k))
            val e = ((v ushr (bit and 7)) and 0x3FFFFF).toInt()
            val id = itemAt(p, e and 0xFF)
            if (id != 0) out.add(Item(id, ((e ushr 8) xor key) and 0x3FFF, b.pockets[id] ?: POCKET_ITEMS))
            n++
        }
    }
    for (j in 0 until minOf(byte(8 + bag), 128)) {
        val id = itemAt(10, byte(0x100 + 128 * bag + j) and 0x7F)
        if (id != 0) out.add(Item(id, 1, POCKET_KEY_ITEMS))
    }
    return out
}

private fun readBag3(c: MemoryReader, cfg: NativeConfig, b: Bag3Layout): List<Item> {
    val sb1 = saveBlock1(c, cfg)
    val sb2 = saveBlock2(c, cfg)
    if (sb1 !in 0x02000000L until 0x04000000L || sb2 !in 0x02000000L until 0x04000000L) return emptyList()
    val key = u32le(c.readCoreMemory(sb2 + cfg.encryptionKeyOff, 4), 0).toInt()
    val head = c.readCoreMemory(sb1 + b.off, b.splitAt)
    val tail = c.readCoreMemory(sb1 + b.tailOff + b.splitAt, (b.keyItemsBit + 11 * 256) / 8 + 8 - b.splitAt)
    fun byte(o: Int): Int = (if (o < b.splitAt) head.getOrElse(o) { 0 } else tail.getOrElse(o - b.splitAt) { 0 }).toInt() and 0xFF
    fun bits(pos: Int, n: Int): Int {
        var v = 0L
        for (k in 0 until 5) v = v or (byte((pos ushr 3) + k).toLong() shl (8 * k))
        return ((v ushr (pos and 7)) and ((1L shl n) - 1)).toInt()
    }
    if (byte(0) != 'B'.code || byte(1) != 'A'.code || byte(2) != 'G'.code || byte(3) != '3'.code) return emptyList()
    val bagSlots = byte(0xC) or (byte(0xD) shl 8)
    val bagKeys = byte(0xE) or (byte(0xF) shl 8)
    val out = mutableListOf<Item>()
    for (i in 0 until minOf(bagSlots, BAG_MAX_ITEMS)) {
        val v = bits(0x80 + 25 * i, 25)
        val id = v and 0x7FF
        if (id != 0) out.add(Item(id, ((v ushr 11) xor key) and 0x3FFF, b.pockets[id] ?: POCKET_ITEMS))
    }
    for (i in 0 until minOf(bagKeys, 256)) {
        val id = bits(b.keyItemsBit + 11 * i, 11)
        if (id != 0) out.add(Item(id, 1, POCKET_KEY_ITEMS))
    }
    return out
}

/**
 * Elite Redux's bag: no pockets of slots and no counts - every item is owned or not, a bit per item id in the u16 array
 * at SaveBlock1 + [off] (bit id % 16 of word id / 16), and the game lets an owned item be used without end. Which pocket
 * an item shows in is its gItems entry's ([pockets], generated). Only ids below [count] (ITEMS_COUNT) are items: the
 * save's union carries more past them. Each owned item reads as one.
 */
data class ItemFlagsBag(val off: Long, val count: Int, val pockets: Map<Int, Int>)

private fun readItemFlagsBag(c: MemoryReader, cfg: NativeConfig, b: ItemFlagsBag): List<Item> {
    val sb1 = saveBlock1(c, cfg)
    if (sb1 !in 0x02000000L until 0x04000000L) return emptyList()
    val raw = c.readCoreMemory(sb1 + b.off, (b.count + 7) / 8)
    val out = mutableListOf<Item>()
    for (id in 1 until b.count) {
        if ((raw[id / 8].toInt() shr (id % 8)) and 1 != 0) out.add(Item(id, 1, b.pockets[id] ?: POCKET_ITEMS))
        if (out.size >= BAG_MAX_ITEMS) break
    }
    return out
}

/**
 * Epsilon Emerald's gBagPockets: { *slots, u16 capacity } packed into [stride] bytes (6), in [order]. Its TM pocket
 * ([flagPocket]) is one bit per machine, in [flagItems]' order, with no counts. Every other pocket shows only the items
 * whose own pocket ([itemPockets], gItems') is that pocket, as its bag does: an Emerald save's Items pocket runs on over the
 * old Key Items and Poké Balls slots there.
 */
class PackedBagLayout(
    val stride: Int,
    val flagPocket: Int,
    val flagItems: IntArray,
    val itemPockets: Map<Int, Int>,
)

private fun readPackedBag(c: MemoryReader, cfg: NativeConfig, b: PackedBagLayout, key: Int): List<Item> {
    val pockets = c.readCoreMemory(cfg.bagPockets, cfg.bagPocketCount * b.stride)
    val out = mutableListOf<Item>()
    for (p in 0 until cfg.bagPocketCount) {
        val slotsPtr = u32le(pockets, p * b.stride)
        val capacity = u16le(pockets, p * b.stride + 4)
        if (slotsPtr < 0x02000000L || slotsPtr >= 0x04000000L || capacity == 0) continue
        val pocket = cfg.bagPocketOrder.getOrElse(p) { POCKET_ITEMS }
        if (p == b.flagPocket) {
            val n = minOf(capacity, b.flagItems.size)
            val raw = c.readCoreMemory(slotsPtr, (n + 7) / 8)
            for (i in 0 until n) {
                if ((raw[i / 8].toInt() shr (i % 8)) and 1 != 0 && out.size < BAG_MAX_ITEMS) out.add(Item(b.flagItems[i], 1, pocket))
            }
            continue
        }
        val readSlots = minOf(capacity, BAG_POCKET_SLOTS)
        val raw = c.readCoreMemory(slotsPtr, readSlots * 4)
        for (i in 0 until readSlots) {
            val id = u16le(raw, i * 4)
            if (id == 0 || b.itemPockets[id] != pocket || out.size >= BAG_MAX_ITEMS) continue
            out.add(Item(id, u16le(raw, i * 4 + 2) xor key, pocket))
        }
    }
    return out
}

// gBagPockets: 5 pockets of { *itemSlots, capacity }. Quantities XOR
// SaveBlock2.encryptionKey (retail FireRed obfuscates them; Unbound leaves it 0).
private fun readNativeBag(c: MemoryReader, cfg: NativeConfig): List<Item> {
    cfg.bag4?.let { b -> readBag4(c, cfg, b)?.let { return it } }
    cfg.bag3?.let { return readBag3(c, cfg, it) }
    cfg.itemFlagsBag?.let { return readItemFlagsBag(c, cfg, it) }
    var key = 0
    // encryptionKeyOff < 0: Ruby/Sapphire don't obfuscate bag quantities.
    if (cfg.encryptionKeyOff >= 0) runCatching {
        val sb2 = saveBlock2(c, cfg)
        if (sb2 in 0x02000000L until 0x04000000L) {
            key = u32le(c.readCoreMemory(sb2 + cfg.encryptionKeyOff, 4), 0).toInt() and 0xFFFF
        }
    }
    cfg.packedBag?.let { return readPackedBag(c, cfg, it, key) }
    val stride = cfg.bagPocketStride
    val pockets = c.readCoreMemory(cfg.bagPockets, cfg.bagPocketCount * stride)
    val slotLimit = if (cfg.bagCapacity16) 512 else BAG_POCKET_SLOTS
    val itemLimit = if (cfg.bagCapacity16) cfg.bagPocketCount * slotLimit else BAG_MAX_ITEMS
    val out = mutableListOf<Item>()
    for (p in 0 until cfg.bagPocketCount) {
        val entry = p * stride
        val slotsPtr = u32le(pockets, entry)
        val capacity = when {
            stride != BAG_POCKET_STRIDE -> u16le(pockets, entry + stride - 4) and 0x3FF   // capacity:10, id:6
            cfg.bagCapacity16 -> u16le(pockets, entry + 4)
            // Expansion 1.18's first builds: capacity:10, id:6 in the 8-byte record too (0 above the older ones' u8).
            u16le(pockets, entry + 4) ushr 10 == p -> u16le(pockets, entry + 4) and 0x3FF
            else -> pockets[entry + 4].toInt() and 0xFF
        }
        if (slotsPtr < 0x02000000L || slotsPtr >= 0x04000000L || capacity == 0) continue
        val readSlots = minOf(capacity, slotLimit)
        val raw = c.readCoreMemory(slotsPtr, readSlots * 4)
        val pocket = cfg.bagPocketOrder.getOrElse(p) { POCKET_ITEMS }
        var i = 0
        while (i < readSlots && out.size < itemLimit) {
            val id = u16le(raw, i * 4)
            if (id != 0) out.add(Item(id, u16le(raw, i * 4 + 2) xor key, pocket))
            i++
        }
    }
    return out
}

// Gen3 "NIDORAN♀" / "NIDORAN♂" (species 29 / 32) as stored in a nickname.
private val NIDORAN_F_NAME = byteArrayOf(0xC8.toByte(), 0xC3.toByte(), 0xBE.toByte(), 0xC9.toByte(), 0xCC.toByte(), 0xBB.toByte(), 0xC8.toByte(), 0xB6.toByte(), 0xFF.toByte())
private val NIDORAN_M_NAME = byteArrayOf(0xC8.toByte(), 0xC3.toByte(), 0xBE.toByte(), 0xC9.toByte(), 0xCC.toByte(), 0xBB.toByte(), 0xC8.toByte(), 0xB5.toByte(), 0xFF.toByte())

/**
 * The party-menu gender symbol for the native RAM path, computed the way the
 * game does (GetMonGender: personality & 0xFF vs the species' genderRatio;
 * DisplayPartyPokemonGender's Nidoran rule). Needs the game's own gBaseStats ratios, keyed by its own
 * species ids: retail FireRed/Emerald share [genderRatiosFireRed]; the CFRU
 * hacks have theirs in GenderRatiosCfru.kt.
 */
private fun Mon.withNativeGender(raw: ByteArray, off: Int, layout: PartyMonLayout, eggSpecies: Int = 0): Mon {
    val ratios = when (activeGame) {
        // Emerald shares FireRed's internal Gen3 species ids and base-stat gender ratios; so does
        // Recharged Yellow (gen_recharged_yellow_tables.py checks its gBaseStats against FireRed's).
        GameKind.FIRERED -> runningFireRedHack?.genderRatios ?: genderRatiosFireRed
        GameKind.MERCURY -> runningFireRedHack?.genderRatios ?: return this
        // Modern Emerald grew the list to 461 (its gSpeciesInfo's own, ModernEmeraldGen.kt).
        GameKind.EMERALD -> runningEmeraldHack?.genderRatios ?: genderRatiosFireRed
        GameKind.RECHARGED_YELLOW -> genderRatiosFireRed
        GameKind.UNBOUND -> genderRatiosUnbound
        GameKind.RADICAL_RED -> genderRatiosRadicalRed
        GameKind.ODYSSEY -> genderRatiosOdyssey
        GameKind.AMETHYST -> if (amethystV141) genderRatiosAmethystV141 else genderRatiosAmethyst
        GameKind.HEART_AND_SOUL -> mappedExpansionText?.genderRatios ?: genderRatiosHns
        GameKind.LAZARUS -> genderRatiosLazarus
        GameKind.SOULGOLD -> genderRatiosSoulGold
        GameKind.EMERALD_SEAGLASS -> genderRatiosSeaglass
        GameKind.GLAZED -> genderRatiosGlazed
        GameKind.IMPERIUM -> genderRatiosImperium
        GameKind.QUETZAL -> genderRatiosQuetzal
        GameKind.ROWE -> genderRatiosRowe
        GameKind.ORANGE_ISLANDS -> genderRatiosOrangeIslands
        GameKind.SWORD_SHIELD -> genderRatiosSwordShield
        GameKind.GS_CHRONICLES -> genderRatiosGsChronicles
        GameKind.RHYTHM -> if (rhythmV160) genderRatiosRhythmV160 else genderRatiosRhythm
        GameKind.OOPS_ALL_EEVEES -> genderRatiosOopsAllEevees
        GameKind.SUPER_DARK_WORSHIP -> genderRatiosSuperDarkWorship
        GameKind.PISCES -> genderRatiosPisces
        GameKind.AZOTH -> genderRatiosAzoth
        GameKind.MARIOMON -> if (mariomonV13) genderRatiosMariomonV13 else genderRatiosMariomon
        GameKind.ELITE_REDUX -> if (eliteRedux265_5) genderRatiosEliteRedux265_5 else genderRatiosEliteRedux
        GameKind.TEAM_ROCKET -> if (teamRocketV3) genderRatiosTeamRocketV3 else genderRatiosTeamRocket
        GameKind.WISHES -> if (wishesV13) genderRatiosWishesV13 else genderRatiosWishes
        GameKind.CERULEUM -> genderRatiosCeruleum
        GameKind.GEN3_EVOLVED -> genderRatiosGen3Evolved
        GameKind.PLATINUM_EMERALD -> genderRatiosPlatinumEmerald
        GameKind.HNS_LEGENDS -> genderRatiosHnsLegends
        GameKind.RECORDKEEPERS -> genderRatiosRecordKeepers
        GameKind.MONOMYTH -> genderRatiosMonomyth
        GameKind.DREAMSTONE -> genderRatiosDreamstone
        GameKind.EMERALD_EX -> genderRatiosEmeraldEx
        GameKind.CRESTFALL, GameKind.PETALBURG_DYNASTY, GameKind.EXPANSION, GameKind.JOURNEY, GameKind.HOMESTEAD, GameKind.SUPER_EMERALD, GameKind.ROUGEROGUE, GameKind.LIGHT_AND_SHADOW, GameKind.FIRE_OF_SKY, GameKind.WILD_INDIGO -> mappedExpansionText?.genderRatios ?: return this
        else -> return this
    }
    // BoxPokemon +0x13 flags byte (isBadEgg:1, hasSpecies:1, isEgg:1): an egg
    // shows as SPECIES_EGG with no gender, like the party menu
    // (MON_DATA_SPECIES_OR_EGG). The CFRU hacks kept
    // vanilla's SPECIES_EGG (412 - checked against each ROM's icon table).
    // Quetzal keeps it in the IV word's bit 30 instead (QUETZAL_PARTY_MON).
    val egg = if (layout.eggInIvWord) (raw[off + layout.plainBox + 0x28 + 3].toInt() and 0x40) != 0
        else (raw[off + layout.flags].toInt() and layout.eggMask) != 0
    if (egg) {
        // The egg keeps its species: the summary draws the egg's name and icon from isEgg, but the species' own
        // types and base stats let the companion show matchups and a STATS page before it hatches. [eggSpecies]
        // replaces it only where a hack stores a placeholder instead of the real species. No gender, as the game
        // shows none on an egg (the party slots draw the symbol).
        return copy(species = if (eggSpecies != 0) eggSpecies else species, genderSymbol = GENDER_SYMBOL_NONE, isEgg = true)
    }
    if (species !in ratios.indices) return this
    if (species == 29 || species == 32) {
        val want = if (species == 29) NIDORAN_F_NAME else NIDORAN_M_NAME
        if ((want.indices).all { raw[off + 8 + it] == want[it] }) return copy(genderSymbol = GENDER_SYMBOL_NONE)
    }
    val ratio = ratios[species]
    val pidLow = raw[off].toInt() and 0xFF
    val g = when (ratio) {
        255 -> GENDER_SYMBOL_NONE
        0 -> GENDER_SYMBOL_MALE
        254 -> GENDER_SYMBOL_FEMALE
        else -> if (pidLow < ratio) GENDER_SYMBOL_FEMALE else GENDER_SYMBOL_MALE
    }
    return copy(genderSymbol = g)
}

private fun Mon.masked(cfg: NativeConfig): Mon =
    if (cfg.speciesMask == 0xFFFF && cfg.moveMask == 0xFFFF && cfg.ppMask == 0xFF && cfg.heldItemMask == 0xFFFF) this
    else copy(
        species = species and cfg.speciesMask,
        moves = IntArray(moves.size) { moves[it] and cfg.moveMask },
        pp = IntArray(pp.size) { pp[it] and cfg.ppMask },
        // The same packing puts experience in 21 bits, the nickname's 11th character above
        // them (Imperium's Charmander: 0x1FE00087, 135 exp).
        exp = exp?.let { it and 0x1FFFFFL },
        heldItem = heldItem and cfg.heldItemMask,
    )

private fun emptyBattleMon() = BattleMon(0, 0, 0, 0, 0, 0, 0L, IntArray(NUM_MOVES), IntArray(NUM_MOVES))

private const val MAX_BATTLERS_COUNT = 4
private var lastLoggedFn0 = -1L

/**
 * Fast, non-1Hz-throttled peek at (battleActiveBattler, battleInputState),
 * for TelemetrySampler.sampleBattleInputFast. See PLAN.md Phase 5. Returns null if [cfg] doesn't have the
 * addresses this needs (Unbound - Tier C, unimplemented).
 *
 * Reads the whole gBattlerControllerFuncs[MAX_BATTLERS_COUNT] array and scans
 * it host-side - NOT a single gActiveBattler-indexed read, which is a stale/out-of-range
 * loop variable by the time anything outside battle_main.c's own per-frame
 * dispatch loop gets to look at it (see gactivebattler-loop-var-gotcha memory).
 *
 * Matches with bit 0 masked off both sides: confirmed by disassembling the
 * literal pool at the exact site that does
 * `gBattlerControllerFuncs[i] = HandleInputChooseAction;` (in a genuinely
 * vanilla firered_rev1 build) that the ARM/Thumb-interworking bit is set in
 * the actual runtime pointer value (e.g. `.word 0x0802e44d`) even though
 * `arm-none-eabi-nm` reports the plain even code address (`0802e44c`) for
 * that same symbol - this toolchain's `nm` doesn't reflect the ELF
 * Thumb-symbol convention. The hardcoded addresses below are nm's (even)
 * values; masking makes the comparison correct regardless of which
 * convention either side happens to follow.
 */
fun readNativeBattleInputFast(client: MemoryReader, cfg: NativeConfig): Pair<Int, Int>? {
    if (!cfg.hasBattleInputAddrs) return null
    val inBattle = runCatching { (client.readCoreMemory(cfg.gMainInBattle, 1)[0].toInt() and 0x02) != 0 }
        .getOrDefault(false)
    if (!inBattle) return 0 to BATTLE_INPUT_NONE
    val thumbMask = 0xFFFFFFFEL
    val wantAction = cfg.handleInputChooseAction and thumbMask
    val wantMove = cfg.handleInputChooseMove and thumbMask
    val wantBag = cfg.completeWhenChoseItem and thumbMask
    val wantParty = cfg.waitForMonSelection and thumbMask
    val wantTarget = cfg.handleInputChooseTarget and thumbMask
    return runCatching {
        val raw = client.readCoreMemory(cfg.battlerControllerFuncs, MAX_BATTLERS_COUNT * 4)
        val fn0 = u32le(raw, 0) and thumbMask
        if (fn0 != lastLoggedFn0) {
            lastLoggedFn0 = fn0
            Logs.i(
                tag = "pokedaisy-battle",
                message = "raw battler0 fn=0x${fn0.toString(16)} (wantAction=0x${wantAction.toString(16)} " +
                    "wantMove=0x${wantMove.toString(16)} wantBag=0x${wantBag.toString(16)} " +
                    "wantParty=0x${wantParty.toString(16)} wantTarget=0x${wantTarget.toString(16)})",
            )
        }
        for (i in 0 until MAX_BATTLERS_COUNT) {
            val fn = u32le(raw, i * 4) and thumbMask
            if (fn == wantAction) return@runCatching i to BATTLE_INPUT_ACTION_SELECT
            if (fn == wantMove) return@runCatching i to BATTLE_INPUT_MOVE_SELECT
            if (cfg.completeWhenChoseItem != 0L && fn == wantBag) return@runCatching i to BATTLE_INPUT_BAG_OPEN
            if (cfg.waitForMonSelection != 0L && fn == wantParty) return@runCatching i to BATTLE_INPUT_PARTY_OPEN
            if (cfg.handleInputChooseTarget != 0L && fn == wantTarget) return@runCatching i to BATTLE_INPUT_TARGET_SELECT
        }
        0 to BATTLE_INPUT_BUSY
    }.getOrNull()
}
