package com.pokedaisy.app.companion.data.save

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.companion.data.TelemetrySampler
import com.pokedaisy.app.companion.data.isFile
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.i18n.tr
import okio.Path

/** The same cartridge eligibility and save validation on both hosts. Read on a worker with the game closed. */
object Gen3SaveReader {
    private const val MAX_ROM_SIZE = 0x1000000L

    sealed interface Result {
        class Ready(val bytes: ByteArray, val save: Gen3SaveFile) : Result
        class Failed(val message: String) : Result
    }

    /**
     * The layout [rom]'s saves are read in, or null when the editor doesn't read them. [key] (the file's path, size and
     * date) keeps a big ROM's hash for the app's life: the game lists ask for every ROM each time they're built.
     */
    /** The party icon tables of a hack the editor reads, by its whole-file [sha1]: its companion config's (RomMonIcons,
     * for the hacks that keep their icons where retail's tables don't say: expansion's gSpeciesInfo, SoulGold's). */
    fun hackIconTables(sha1: String?): com.pokedaisy.app.companion.data.IconTables? =
        sha1?.let { HACKS[it] }?.config?.invoke()?.iconTables?.takeIf { it.monPresent }

    fun formatFor(rom: RomIdentityReader, key: String? = null, size: () -> Long): Gen3SaveFormat? {
        if (rom.isGameBoy()) return null
        val length = size()
        if (length > 2 * MAX_ROM_SIZE) return null
        val code = rom.gameCode()
        // Full-size hacks under a retail header (or Ultra Violet's own) can move save offsets or change Pokémon records;
        // past 16 MB only the hacks the editor knows ([HACKS]) open.
        // Light Platinum+ is retail Ruby rev 0 edited in place at retail's size (its own species and moves in Ruby's
        // ids): hashed too, so its saves aren't read or traded as retail Ruby's.
        if (length >= MAX_ROM_SIZE && (code == "BPEE" || code == "BPRE" || code == "PUVV" || code == "AXVE")) {
            val sha = if (key == null) rom.sha1() else synchronized(shaCacheLock) { shaCache.getOrPut(key) { rom.sha1() } }
            // A hack the editor knows: its own layout, its rules read from the ROM (once). Behind [SaveEditorHacks].
            if (sha != null) HACKS[sha]?.let { hack -> return hack.format.takeIf { SaveEditorHacks.enabled && loadRules(hack, rom, sha) } }
            if (length > MAX_ROM_SIZE || sha in NOT_RETAIL_SAVES) return null
        }
        if (length > MAX_ROM_SIZE) return null
        return Gen3SaveFormat.forGameCode(code)
    }

    private val shaCacheLock = SynchronizedObject()

    private val shaCache = HashMap<String, String?>()

    private fun soulGoldTables(cfg: com.pokedaisy.app.companion.data.NativeConfig, moves: Long, tmList: Long) =
        expansionTables(cfg, "soulgold", moves = moves, moveStride = 0x48, nameOff = 0x33, plain = true,
            newerItems = tmList to 100, pocketIds = mapOf(
                0 to BagPocket.ITEMS, 1 to BagPocket.MEDICINE, 2 to BagPocket.HELD, 3 to BagPocket.BALLS,
                4 to BagPocket.TMHM, 5 to BagPocket.MEGA, 6 to BagPocket.BERRIES, 7 to BagPocket.KEY,
            ))

    private val LETS_GO_TABLES = Gen3RomTables(
        family = "lets-go", speciesInfo = 0x08A02B50L, learnsets = 0x08A09744L, tmhmLearnsets = 0x08A9F374L,
        tmhmMoves = 0x0845A5A4L, evolutions = 0x08AA19D0L, abilityNames = 0x08950000L, speciesToNational = 0x08A9E40CL,
        regionalOrder = 0, regionalCount = 151, eggSpecies = 987, items = 0x083DB028L, speciesNames = 0x08A000E8L,
        moveNames = 0x08901800L, battleMoves = 0x08900000L, itemLayout = ItemLayout.FIRERED_NO_ID, nationalCount = 855,
    )

    /** A ROM hack whose saves the editor reads: its layout, the config naming its tables, its trade family. */
    private class Hack(
        val format: Gen3SaveFormat, val config: () -> com.pokedaisy.app.companion.data.NativeConfig, val family: String,
        /** Edited in place: its tables at this retail cart's addresses. */
        val inPlace: InPlaceBase? = null,
        /** Null: the base cart's ([gen3RomTables]' default). */
        val itemLayout: ItemLayout? = null,
        /** A pokeemerald-expansion game: its rules from these tables ([ExpansionGen3Rules]), not [gen3RomTables]'. */
        val expansion: ((com.pokedaisy.app.companion.data.NativeConfig) -> ExpansionTables?)? = null,
        /** A CFRU game: its rules from these tables ([CfruGen3Rules]). */
        val cfru: CfruTables? = null,
        /** Vanilla-shaped tables given outright (Gaia's: its config doesn't name its TM tables). */
        val romTables: Gen3RomTables? = null,
    )

    /** Every hack the editor reads, by SHA-1: SupportTest compares them with support/'s answers. */
    internal val hackSha1s: Set<String> get() = HACKS.keys

    private val HACKS: Map<String, Hack> by lazy {
        with(com.pokedaisy.app.companion.data.TelemetrySampler) {
            mapOf(
                EMERALD_LEGACY_V1_1_4_SHA1 to Hack(Gen3SaveFormat.EMERALD_LEGACY, { com.pokedaisy.app.companion.data.NATIVE_EMERALD_LEGACY }, "emerald-legacy"),
                EMERALD_KAIZO_V2_0_SHA1 to Hack(Gen3SaveFormat.EMERALD_KAIZO, { com.pokedaisy.app.companion.data.NATIVE_EMERALD_KAIZO }, "emerald-kaizo", InPlaceBase.EMERALD),
                // RiverTeal: Emerald edited in place, retail Emerald's save as it is.
                RIVERTEAL_2026_12_07_UNVERSIONED_SHA1 to Hack(Gen3SaveFormat.RIVERTEAL, { com.pokedaisy.app.companion.data.NATIVE_RIVERTEAL }, "riverteal", InPlaceBase.EMERALD),
                GLAZED_V9_2_0_SHA1 to Hack(Gen3SaveFormat.GLAZED, { com.pokedaisy.app.companion.data.NATIVE_GLAZED }, "glazed", InPlaceBase.EMERALD),
                ORANGE_ISLANDS_V5_7_BETA_SHA1 to Hack(Gen3SaveFormat.ORANGE_ISLANDS, { com.pokedaisy.app.companion.data.NATIVE_ORANGE_ISLANDS }, "orange-islands", InPlaceBase.FIRERED_REV0),
                ORANGE_ISLANDS_UNVERSIONED_SHA1 to Hack(Gen3SaveFormat.ORANGE_ISLANDS, { com.pokedaisy.app.companion.data.NATIVE_ORANGE_ISLANDS }, "orange-islands", InPlaceBase.FIRERED_REV0),
                ULTRA_VIOLET_V1_22_SHA1 to Hack(Gen3SaveFormat.ULTRA_VIOLET, { com.pokedaisy.app.companion.data.NATIVE_ULTRA_VIOLET }, "ultra-violet", InPlaceBase.FIRERED_REV0),
                ASH_GRAY_V4_5_3_SHA1 to Hack(Gen3SaveFormat.ASH_GRAY, { com.pokedaisy.app.companion.data.NATIVE_ASH_GRAY }, "ash-gray", InPlaceBase.FIRERED_REV0),
                ASH_GRAY_FORK_BUG_FIX_V1_0_SHA1 to Hack(Gen3SaveFormat.ASH_GRAY, { com.pokedaisy.app.companion.data.NATIVE_ASH_GRAY }, "ash-gray", InPlaceBase.FIRERED_REV0),
                // Clover: FireRed rev 0 edited in place under an Emerald header; its tables where rev 0's code points.
                CLOVER_V1_3_3_SHA1 to Hack(Gen3SaveFormat.CLOVER, { com.pokedaisy.app.companion.data.NATIVE_CLOVER }, "clover", InPlaceBase.FIRERED_REV0),
                // Elysium: FireRed rev 0 edited in place, saved in CFRU's chunks (read as "corrupted" with FireRed's).
                ELYSIUM_V2_5_0_A_SHA1 to Hack(Gen3SaveFormat.ELYSIUM, { com.pokedaisy.app.companion.data.NATIVE_ELYSIUM_A }, "elysium", InPlaceBase.FIRERED_REV0),
                ELYSIUM_V2_5_0_B_SHA1 to Hack(Gen3SaveFormat.ELYSIUM, { com.pokedaisy.app.companion.data.NATIVE_ELYSIUM_B }, "elysium", InPlaceBase.FIRERED_REV0),
                // Phoenix Red: FireRed rev 0 edited in place, retail FireRed's save as it is.
                PHOENIX_RED_V2_0_SHA1 to Hack(Gen3SaveFormat.PHOENIX_RED, { com.pokedaisy.app.companion.data.NATIVE_PHOENIX_RED }, "phoenix-red", InPlaceBase.FIRERED_REV0),
                FIRERED_ROCKET_EDITION_UNVERSIONED_SHA1 to Hack(Gen3SaveFormat.ROCKET_EDITION, { com.pokedaisy.app.companion.data.NATIVE_ROCKET_EDITION }, "rocket-edition", InPlaceBase.FIRERED_REV0),
                // gMovesInfo 0x086D29E0 (0x38 a move: "Pound" at 1's name pointer, gen_expansion_tables.py's seaglass).
                EMERALD_SEAGLASS_V3_0_SHA1 to Hack(
                    Gen3SaveFormat.SEAGLASS, { com.pokedaisy.app.companion.data.NATIVE_EMERALD_SEAGLASS }, "seaglass",
                    expansion = { cfg -> expansionTables(cfg, "seaglass", moves = 0x086D29E0L, moveStride = 0x38) },
                ),
                // gMovesInfo 0x088CFAC8 (0x34 a move: "Tackle" at 33's name pointer, gen_expansion_tables.py's lazarus).
                LAZARUS_V2_0_SHA1 to Hack(
                    Gen3SaveFormat.LAZARUS, { com.pokedaisy.app.companion.data.NATIVE_LAZARUS }, "lazarus",
                    expansion = { cfg -> expansionTables(cfg, "lazarus", moves = 0x088CFAC8L, moveStride = 0x34) },
                ),
                // gMovesInfo 0x08759858 (0x30 a move: "Pound" at 1's name pointer, gen_expansion_tables.py's dreamstone); its own
                // pocket numbers (gItemsInfo's: Potion 2, the Gems 3, Poké Ball 4, ...).
                DREAMSTONE_MYSTERIES_UNVERSIONED_SHA1 to Hack(
                    Gen3SaveFormat.DREAMSTONE, { com.pokedaisy.app.companion.data.NATIVE_DREAMSTONE }, "dreamstone",
                    expansion = { cfg ->
                        expansionTables(cfg, "dreamstone", moves = 0x08759858L, moveStride = 0x30, pocketIds = mapOf(
                            1 to BagPocket.ITEMS, 2 to BagPocket.MEDICINE, 3 to BagPocket.BATTLE, 4 to BagPocket.BALLS,
                            5 to BagPocket.BERRIES, 6 to BagPocket.TMHM, 7 to BagPocket.KEY,
                        ))
                    },
                ),
                // gMovesInfo 0x086D00FC (0x44 a move), its items' names behind pointers and its own TM list (gen_expansion_tables.py's wishes).
                WISHES_OF_TOMORROW_V1_2_6_SHA1 to Hack(
                    Gen3SaveFormat.WISHES, { com.pokedaisy.app.companion.data.NATIVE_WISHES }, "wishes",
                    expansion = { cfg ->
                        expansionTables(cfg, "wishes", moves = 0x086D00FCL, moveStride = 0x44, newerItems = 0x086C72A8L to 100, pocketIds = mapOf(
                            0 to BagPocket.ITEMS, 1 to BagPocket.BALLS, 2 to BagPocket.TMHM, 3 to BagPocket.BERRIES, 4 to BagPocket.KEY,
                        ))
                    },
                ),
                // gMovesInfo 0x086DFB2C (0x38 a move, PP + 0x10); gSpeciesInfo's own field places (POKEDEX_TMT2).
                TMT2_V1_5_2_SHA1 to Hack(
                    Gen3SaveFormat.TMT2, { com.pokedaisy.app.companion.data.NATIVE_TMT2 }, "too-many-types-2",
                    expansion = { cfg ->
                        expansionTables(cfg, "too-many-types-2", moves = 0x086DFB2CL, moveStride = 0x38, nameOff = 0x2E, growthOff = 0x17,
                            movePpOff = 0x10, pocketIds = mapOf(
                                1 to BagPocket.ITEMS, 2 to BagPocket.MEDICINE, 3 to BagPocket.BATTLE, 4 to BagPocket.BALLS,
                                5 to BagPocket.TMHM, 6 to BagPocket.BERRIES, 7 to BagPocket.KEY,
                            ))
                    },
                ),
                HEART_AND_SOUL_V2_0_6_SHA1 to Hack(
                    Gen3SaveFormat.HEART_AND_SOUL, { com.pokedaisy.app.companion.data.NATIVE_HEART_AND_SOUL }, "heart-and-soul",
                    expansion = { cfg ->
                        expansionTables(cfg, "heart-and-soul", moves = 0x087B5C68L, moveStride = 0x44, newerItems = 0x087A677CL to 100, pocketIds = mapOf(
                            0 to BagPocket.ITEMS, 1 to BagPocket.MEDICINE, 2 to BagPocket.BALLS, 3 to BagPocket.TMHM, 4 to BagPocket.BERRIES, 5 to BagPocket.KEY,
                        ))
                    },
                ),
                // SoulGold (v1.1.4, v1.2 and its two other builds; v1.2.1 packs its moves another way: not yet): its records through
                // SoulGoldSave, rules from gSpeciesInfo (the name + 0x33) / gMovesInfo (0x48 a move) / gItemsInfo (names behind
                // pointers, pockets 0-7: Items, Medicine, Held Items, Balls, TMs, Mega Stones, Berries, Key Items) and its TM list
                // (100 TMs, then HM01-HM10). One family.
                SOULGOLD_V1_1_4_SHA1 to Hack(Gen3SaveFormat.SOULGOLD, { com.pokedaisy.app.companion.data.NATIVE_SOULGOLD }, "soulgold", expansion = { cfg -> soulGoldTables(cfg, 0x08776778L, 0x08748CE4L) }),
                SOULGOLD_V1_2_SHA1 to Hack(Gen3SaveFormat.SOULGOLD, { com.pokedaisy.app.companion.data.NATIVE_SOULGOLD_V1_2 }, "soulgold", expansion = { cfg -> soulGoldTables(cfg, 0x08777EFCL, 0x0874A478L) }),
                SOULGOLD_V1_2B_SHA1 to Hack(Gen3SaveFormat.SOULGOLD, { com.pokedaisy.app.companion.data.NATIVE_SOULGOLD_V1_2B }, "soulgold", expansion = { cfg -> soulGoldTables(cfg, 0x08777E64L, 0x0874A3E0L) }),
                SOULGOLD_V1_2C_SHA1 to Hack(Gen3SaveFormat.SOULGOLD, { com.pokedaisy.app.companion.data.NATIVE_SOULGOLD_V1_2C }, "soulgold", expansion = { cfg -> soulGoldTables(cfg, 0x08777FF0L, 0x0874A56CL) }),
                // One family: the three builds are one game (Rebalanced only changes moves and types).
                RECHARGED_EMERALD_V2_2_5_SHA1 to Hack(Gen3SaveFormat.RECHARGED_EMERALD_V2_2_5, { com.pokedaisy.app.companion.data.NATIVE_RECHARGED_EMERALD_V2_2_5 }, "recharged-emerald", itemLayout = ItemLayout.RECHARGED),
                RECHARGED_EMERALD_V2_2_8_SHA1 to Hack(Gen3SaveFormat.RECHARGED_EMERALD_V2_2_8, { com.pokedaisy.app.companion.data.NATIVE_RECHARGED_EMERALD_V2_2_8 }, "recharged-emerald", itemLayout = ItemLayout.RECHARGED),
                RECHARGED_EMERALD_REBALANCED_V2_2_8_SHA1 to Hack(Gen3SaveFormat.RECHARGED_EMERALD_REBALANCED, { com.pokedaisy.app.companion.data.NATIVE_RECHARGED_EMERALD_REBALANCED_V2_2_8 }, "recharged-emerald", itemLayout = ItemLayout.RECHARGED),
                // CFRU: a save of its own (CfruSave), 58-byte PC records, 25 boxes.
                UNBOUND_V2_1_1_1_SHA1 to Hack(Gen3SaveFormat.UNBOUND, { com.pokedaisy.app.companion.data.NATIVE_UNBOUND_WITH_DEX }, "unbound", cfru = CFRU_UNBOUND),
                // Its translations: one game, one family.
                UNBOUND_V2_1_1_1_FR_SHA1 to Hack(Gen3SaveFormat.UNBOUND, { com.pokedaisy.app.companion.data.NATIVE_UNBOUND_FR }, "unbound", cfru = CFRU_UNBOUND_FR),
                UNBOUND_V2_1_1_1_IT_SHA1 to Hack(Gen3SaveFormat.UNBOUND, { com.pokedaisy.app.companion.data.NATIVE_UNBOUND_IT }, "unbound", cfru = CFRU_UNBOUND),
                UNBOUND_V2_1_1_1_ES_SHA1 to Hack(Gen3SaveFormat.UNBOUND, { com.pokedaisy.app.companion.data.NATIVE_UNBOUND_ES }, "unbound", cfru = CFRU_UNBOUND_ES),
                // The German one's move names run to 922 too (its table is English's, in place).
                UNBOUND_V2_1_1_1_DE_SHA1 to Hack(Gen3SaveFormat.UNBOUND, { com.pokedaisy.app.companion.data.NATIVE_UNBOUND_DE }, "unbound", cfru = CFRU_UNBOUND_ES),
                UNBOUND_V2_1_1_1_DE_V2_0_0_SHA1 to Hack(Gen3SaveFormat.UNBOUND, { com.pokedaisy.app.companion.data.NATIVE_UNBOUND_DE }, "unbound", cfru = CFRU_UNBOUND_ES),
                // Gaia v3.2: FireRed's shapes (two-byte learnsets, 28-byte base stats, 50 TMs + 8 HMs where FireRed keeps them),
                // tables moved by FireRed rev 0's pools; 16 evolutions a species, its own 721 numbers, records unencrypted.
                GAIA_V3_2_SHA1 to Hack(
                    Gen3SaveFormat.GAIA, { com.pokedaisy.app.companion.data.NATIVE_GAIA_V3_2 }, "gaia",
                    romTables = Gen3RomTables(
                        family = "gaia", speciesInfo = 0x08ACD000L, learnsets = 0x082BDD70L, tmhmLearnsets = 0x08300F00L,
                        tmhmMoves = 0x0845A5A4L, evolutions = 0x08A9556CL, abilityNames = 0x08A66000L, speciesToNational = 0x0993C1D0L,
                        regionalOrder = 0, regionalCount = 721, eggSpecies = 935, items = 0x083DB028L, speciesNames = 0x08745850L,
                        moveNames = 0x08905C00L, battleMoves = 0x08900000L, itemLayout = ItemLayout.FIRERED, evosPerMon = 16,
                        nationalCount = 721, plainRecords = true,
                    ),
                ),
                // Let's Go (both versions, each with its "Translation Only" build): FireRed's shapes, its tables where FireRed rev 0's
                // pools point (the same in all four), 987 species, its own 855 numbers. One family: they trade with each other.
                LETS_GO_PIKACHU_UNVERSIONED_SHA1 to Hack(Gen3SaveFormat.LETS_GO, { com.pokedaisy.app.companion.data.NATIVE_LETS_GO_PIKACHU }, "lets-go", romTables = LETS_GO_TABLES),
                LETS_GO_PIKACHU_TRANSLATION_ONLY_UNVERSIONED_SHA1 to Hack(Gen3SaveFormat.LETS_GO, { com.pokedaisy.app.companion.data.NATIVE_LETS_GO_PIKACHU }, "lets-go", romTables = LETS_GO_TABLES),
                LETS_GO_EEVEE_UNVERSIONED_SHA1 to Hack(Gen3SaveFormat.LETS_GO, { com.pokedaisy.app.companion.data.NATIVE_LETS_GO_EEVEE }, "lets-go", romTables = LETS_GO_TABLES),
                LETS_GO_EEVEE_TRANSLATION_ONLY_UNVERSIONED_SHA1 to Hack(Gen3SaveFormat.LETS_GO, { com.pokedaisy.app.companion.data.NATIVE_LETS_GO_EEVEE }, "lets-go", romTables = LETS_GO_TABLES),
                AMETHYST_V1_3_0_SHA1 to Hack(Gen3SaveFormat.AMETHYST, { com.pokedaisy.app.companion.data.NATIVE_AMETHYST }, "amethyst", cfru = CFRU_AMETHYST_V1_3_0),
                AMETHYST_V1_4_1_SHA1 to Hack(Gen3SaveFormat.AMETHYST, { com.pokedaisy.app.companion.data.NATIVE_AMETHYST_V1_4_1 }, "amethyst", cfru = CFRU_AMETHYST_V1_4_1),
                AMETHYST_V1_4_3_SHA1 to Hack(Gen3SaveFormat.AMETHYST, { com.pokedaisy.app.companion.data.NATIVE_AMETHYST_V1_4_3 }, "amethyst", cfru = CFRU_AMETHYST_V1_4_3),
                GS_CHRONICLES_V2_7_6_SHA1 to Hack(Gen3SaveFormat.GS_CHRONICLES, { com.pokedaisy.app.companion.data.NATIVE_GS_CHRONICLES }, "gs-chronicles", cfru = CFRU_GS_CHRONICLES),
                SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_SHA1 to Hack(Gen3SaveFormat.SWORD_SHIELD, { com.pokedaisy.app.companion.data.NATIVE_SWORD_SHIELD }, "sword-shield", cfru = CFRU_SWORD_SHIELD),
                SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_CASUAL_SHA1 to Hack(Gen3SaveFormat.SWORD_SHIELD, { com.pokedaisy.app.companion.data.NATIVE_SWORD_SHIELD }, "sword-shield", cfru = CFRU_SWORD_SHIELD),
                SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_PERFORMANCE_SHA1 to Hack(Gen3SaveFormat.SWORD_SHIELD, { com.pokedaisy.app.companion.data.NATIVE_SWORD_SHIELD }, "sword-shield", cfru = CFRU_SWORD_SHIELD),
                SWORD_SHIELD_ULTIMATE_PLUS_V1_2_1_2_CASUAL_PERFORMANCE_SHA1 to Hack(Gen3SaveFormat.SWORD_SHIELD, { com.pokedaisy.app.companion.data.NATIVE_SWORD_SHIELD }, "sword-shield", cfru = CFRU_SWORD_SHIELD),
                RADICAL_RED_V4_1_SHA1 to Hack(Gen3SaveFormat.RADICAL_RED, { com.pokedaisy.app.companion.data.NATIVE_RADICAL_RED_V4_1 }, "radical-red", cfru = CFRU_RADICAL_RED),
            )
        }
    }

    /**
     * [hack]'s rules from [rom] (SHA-1 [sha]), read once and kept by ROM ([hackRules]: several ROMs share a layout, an
     * Unbound and its translations), the first also installed as its format's; false when the ROM can't give them (the
     * editor then leaves it out).
     */
    private fun loadRules(hack: Hack, rom: RomIdentityReader, sha: String): Boolean {
        if (synchronized(hackRulesLock) { sha in hackRules }) return true
        val rules = readRules(hack, rom) ?: return false
        synchronized(hackRulesLock) { hackRules[sha] = rules }
        if (!Gen3Rules.isInstalled(hack.format)) Gen3Rules.install(hack.format, rules)
        return true
    }

    private val hackRulesLock = SynchronizedObject()

    private val hackRules = HashMap<String, Gen3Rules>()

    private fun readRules(hack: Hack, rom: RomIdentityReader): Gen3Rules? = runCatching {
        val bytes = rom.readAll() ?: return null
        hack.cfru?.let { t -> return RomBytes.compact(bytes) { CfruGen3Rules(it, t) } }
        hack.romTables?.let { t -> return RomBytes.compact(bytes) { RomGen3Rules(it, t) } }
        hack.expansion?.let { tables ->
            val t = tables(hack.config()) ?: return null
            return RomBytes.compact(bytes) { ExpansionGen3Rules(it, t) }
        }
        val tables = (if (hack.itemLayout != null) gen3RomTables(hack.config(), hack.family, hack.inPlace, hack.itemLayout)
            else gen3RomTables(hack.config(), hack.family, hack.inPlace))
            ?.let { t -> hack.inPlace?.let { it.follow(bytes, t) ?: return null } ?: t } ?: return null
        RomBytes.compact(bytes) { RomGen3Rules(it, tables) }
    }.getOrNull()

    /**
     * The 16 MB builds the Poller knows whose save isn't laid out as their header's retail game's:
     * (Emerald Legacy, whose 120-slot ITEMS pocket moves everything after it, has a layout of its own: [HACKS].)
     * (Emerald Seaglass, whose pokeemerald-expansion records once read as level 100 and none shiny - GitHub #1167 - is in
     * [HACKS] now, its records read packed.)
     * - Recharged Yellow: a SaveBlock1 of its own past the bag (Recharged Emerald's is in [HACKS]).
     * - FireRed & LeafGreen+ v1.5.1 (a 16 MB BPRE rev 0 the companion doesn't support yet): its bag isn't where FireRed's
     *   is - read there, a new game's key items pocket held Poke Balls and an item 11823 (EditorRomSweepTest).
     * - Azul Agua beta 1.4 (BPRE rev 0): a longer SaveBlock2, its encryption key at +0xF24, not +0xF20.
     * - Light Platinum, with and without the "+": Ruby edited in place, its own species and moves in Ruby's ids.
     */
    private val NOT_RETAIL_SAVES = with(com.pokedaisy.app.companion.data.TelemetrySampler) {
        setOf(
            RECHARGED_YELLOW_V1_8_0_SHA1, RECHARGED_YELLOW_V1_9_0_SHA1, RECHARGED_YELLOW_V1_9_4_SHA1, RECHARGED_YELLOW_V1_9_7_SHA1,
            FIRERED_LEAFGREEN_PLUS_V1_5_1_SHA1, AZUL_AGUA_V1_4_BETA_SHA1, LIGHT_PLATINUM_PLUS_UNVERSIONED_SHA1, LIGHT_PLATINUM_PLUS_B_UNVERSIONED_SHA1, LIGHT_PLATINUM_UNVERSIONED_SHA1,
        )
    }

    private const val FIRERED_LEAFGREEN_PLUS_V1_5_1_SHA1 = "c34a4401f2fe86c515fc6d9a6d231224a98f55d5"

    /**
     * The rules [rom]'s saves read with: a known hack's ([HACKS]), else - a cart that isn't a retail dump, edited in place
     * (a randomizer's output, a small hack) - its own ROM's at its base cart's addresses ([InPlaceBase]: never worse than
     * retail's, the tables it didn't move still retail's), else retail's. [key] keeps them for the app's life.
     */
    fun rulesFor(rom: RomIdentityReader, format: Gen3SaveFormat, key: String? = null): Gen3Rules {
        if (!format.retail) {
            val sha = if (key == null) rom.sha1() else synchronized(shaCacheLock) { shaCache.getOrPut(key) { rom.sha1() } }
            return sha?.let { synchronized(hackRulesLock) { hackRules[it] } } ?: format.rules
        }
        val base = when (rom.gameCode()) {
            "BPEE" -> InPlaceBase.EMERALD
            "BPRE" -> if (rom.revision() == 1) InPlaceBase.FIRERED_REV1 else InPlaceBase.FIRERED_REV0
            else -> null
        } ?: return format.rules
        val cached = key?.let { synchronized(inPlaceLock) { inPlace[it] } }
        if (cached != null) return cached
        val sha = if (key == null) rom.sha1() else synchronized(shaCacheLock) { shaCache.getOrPut(key) { rom.sha1() } }
        if (sha == null || com.pokedaisy.app.GameTitleCatalog.isRetail(sha)) return format.rules
        val cfg = if (base == InPlaceBase.EMERALD) com.pokedaisy.app.companion.data.NATIVE_EMERALD_RETAIL
            else if (base == InPlaceBase.FIRERED_REV1) com.pokedaisy.app.companion.data.NATIVE_FIRERED_REV1
            else com.pokedaisy.app.companion.data.NATIVE_FIRERED_REV0_RETAIL
        val rules = runCatching {
            val bytes = rom.readAll() ?: return format.rules
            // Its tables where its code points (a rebuild's don't follow: retail's then).
            val tables = gen3RomTables(cfg, RETAIL, base)?.let { base.follow(bytes, it) } ?: return format.rules
            RomBytes.compact(bytes) { RomGen3Rules(it, tables) }
        }.getOrNull() ?: return format.rules
        key?.let { synchronized(inPlaceLock) { inPlace[it] = rules } }
        return rules
    }

    private val inPlaceLock = SynchronizedObject()

    private val inPlace = HashMap<String, Gen3Rules>()

    fun open(path: Path, format: Gen3SaveFormat, rules: Gen3Rules = format.rules): Result {
        if (!path.isFile) return Result.Failed(tr("No save yet - save once in the game first."))
        val bytes = runCatching { path.readBytes() }.getOrNull()
            ?: return Result.Failed(tr("Can't read the save {0}", path.toString()))
        return when (val parsed = Gen3SaveFile.parse(bytes, format, rules)) {
            is Gen3SaveFile.Parsed.Failed -> Result.Failed(parsed.reason)
            is Gen3SaveFile.Parsed.Ok -> {
                val mismatch = Gen3SaveData(parsed.save).mismatch()
                if (mismatch == null) Result.Ready(bytes, parsed.save)
                else Result.Failed(tr("This save doesn't look like a {0} save ({1}), so it's left alone.", format.label, mismatch))
            }
        }
    }
}
