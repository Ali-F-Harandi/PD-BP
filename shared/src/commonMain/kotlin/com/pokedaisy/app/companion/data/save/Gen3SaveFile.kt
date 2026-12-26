package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.i18n.tr

/**
 * A Gen 3 save file (Ruby / Sapphire / Emerald / FireRed / LeafGreen's 128 KB flash), read and
 * written the way the games' own save.c does it:
 *
 * - Two save slots of 14 sectors (0x0000 and 0xE000), each sector 4 KB: 0xF80 bytes of data, then
 *   a footer with the sector's id (which chunk of which block it holds), a checksum, the
 *   signature 0x08012025 and the save counter. Sectors 28+ (Hall of Fame, Trainer Hill, recorded
 *   battle) and mGBA's RTC footer past 128 KB are never touched.
 * - The ids are rotated inside a slot (id 0 moves one sector on per save).
 * - The game loads the slot whose 14 sectors are all valid and whose counter is newer
 *   (GetSaveValidStatus), so an edit is written like a save: into the *other* slot with the
 *   counter + 1 and the rotation + 1, the loaded slot left as it was. If anything were wrong with
 *   the new slot, the game would fall back to the old one by itself.
 *
 * Pure Kotlin (no Android): the library's save editor, the tests and ui-preview share it.
 */
enum class Gen3SaveFormat(
    val label: String,
    /** sizeof(SaveBlock2) / sizeof(SaveBlock1) / sizeof(PokemonStorage): each sector's checksum covers its chunk of these. */
    val saveBlock2Size: Int,
    val saveBlock1Size: Int,
    val storageSize: Int = 0x83D0,
    /** SaveBlock1.playerPartyCount / playerParty. */
    val partyCountOff: Int,
    val partyOff: Int,
    /** SaveBlock1.money; XORed with SaveBlock2.encryptionKey ([encryptionKeyOff], -1 = none) like the game. */
    val moneyOff: Int,
    val encryptionKeyOff: Int,
    /** SaveBlock1.flags / .vars (vars[id - 0x4000]). */
    val flagsOff: Int,
    val varsOff: Int,
    /** SaveBlock1's two copies of the Pokédex "seen" bits (seen1 / seen2; R/S's dexSeen2 / dexSeen3), kept equal to
     * SaveBlock2's: GetSetPokedexFlag clears a flag whose copies disagree. */
    val seen1Off: Int,
    val seen2Off: Int,
    /** IsNationalPokedexEnabled: pokedex.nationalMagic (SaveBlock2) == [nationalMagic], VAR_NATIONAL_DEX == [nationalVarValue]
     * and FLAG_SYS_NATIONAL_DEX. */
    val nationalMagicOff: Int,
    val nationalMagic: Int,
    val nationalVar: Int,
    val nationalVarValue: Int,
    val nationalFlag: Int,
    /** FireRed / LeafGreen's FLAG_SYS_CAN_LINK_WITH_RS (the Sevii Islands done): needed to link with R/S/E. -1 elsewhere. */
    val linkRsFlag: Int,
    /** The regional dex a game keeps to before its National Dex. */
    val kanto: Boolean,
    /** SaveBlock1.coins (XORed with the key's low half, like the money). */
    val coinsOff: Int,
    /** SaveBlock1's bag pockets, in the order the struct has them. */
    val pockets: List<PocketLayout>,
    /** The most of one item a stack holds (AddBagItem's slotCapacity): FR / LG 999 everywhere, R/S / E 99 but berries. */
    val stackMax: Int,
    /** A retail game's layout (its rules the decomps' tables); false = a ROM hack's, its rules read from its ROM ([Gen3Rules]). */
    val retail: Boolean = true,
    /** Bytes in front of SaveBlock2 and SaveBlock1 the retail struct doesn't have (Recharged Emerald Rebalanced's 4): kept
     * as read, and the blocks start after them, so every offset here is the struct's own. */
    val blockLead: Int = 0,
    /** The Pokédex's caught / seen bits in SaveBlock1 at these offsets (pokeemerald-expansion moved them there, sized for
     * its own dex: [Gen3Rules.nationalCount] bits) instead of SaveBlock2's pokedex.owned / seen; -1 = SaveBlock2's. */
    val dexOwnedSb1Off: Int = -1,
    val dexSeenSb1Off: Int = -1,
    /** The PC's boxes (CFRU's 25). */
    val boxes: Int = 14,
    /** CFRU's save ([CfruSave]): its blocks are the editor's shape of them, read and written through [CfruSave]. */
    val cfru: Boolean = false,
    /** [cfru]'s chunks and parasite only: no sectors 30 / 31, vanilla's PC (Gaia). */
    val cfruLite: Boolean = false,
    /** SoulGold's records ([SoulGoldSave]): its blocks are the editor's shape of them. */
    val soulGold: Boolean = false,
    /** Each sector's signature (Unbound's own; the others FireRed's). */
    val signature: Long = Gen3SaveFile.SIGNATURE,
) {
    // Offsets from the decomps' global.h (pokeruby / pokeemerald / pokefirered), flag / var ids from their constants.
    RUBY_SAPPHIRE(
        "RUBY / SAPPHIRE", 0x890, 0x3AC0, partyCountOff = 0x234, partyOff = 0x238, moneyOff = 0x490, encryptionKeyOff = -1,
        flagsOff = 0x1220, varsOff = 0x1340, seen1Off = 0x938, seen2Off = 0x3A8C,
        nationalMagicOff = 0x1A, nationalMagic = 0xDA, nationalVar = 0x4046, nationalVarValue = 0x302, nationalFlag = 0x836,
        linkRsFlag = -1, kanto = false, coinsOff = 0x494,
        pockets = pockets(0x560, items = 20, key = 20, balls = 16, tmhm = 64, berries = 46), stackMax = 99,
    ),
    EMERALD(
        "EMERALD", 0xF2C, 0x3D88, partyCountOff = 0x234, partyOff = 0x238, moneyOff = 0x490, encryptionKeyOff = 0xAC,
        flagsOff = 0x1270, varsOff = 0x139C, seen1Off = 0x988, seen2Off = 0x3B24,
        nationalMagicOff = 0x1A, nationalMagic = 0xDA, nationalVar = 0x4046, nationalVarValue = 0x302, nationalFlag = 0x896,
        linkRsFlag = -1, kanto = false, coinsOff = 0x494,
        pockets = pockets(0x560, items = 30, key = 30, balls = 16, tmhm = 64, berries = 46), stackMax = 99,
    ),
    FIRERED_LEAFGREEN(
        "FIRERED / LEAFGREEN", 0xF24, 0x3D68, partyCountOff = 0x34, partyOff = 0x38, moneyOff = 0x290, encryptionKeyOff = 0xF20,
        flagsOff = 0xEE0, varsOff = 0x1000, seen1Off = 0x5F8, seen2Off = 0x3A18,
        nationalMagicOff = 0x1B, nationalMagic = 0xB9, nationalVar = 0x404E, nationalVarValue = 0x6258, nationalFlag = 0x840,
        linkRsFlag = 0x844, kanto = true, coinsOff = 0x294,
        pockets = pockets(0x310, items = 42, key = 30, balls = 13, tmhm = 58, berries = 43), stackMax = 999,
    ),
    /**
     * Pokémon Emerald Legacy v1.1.4: retail Emerald's SaveBlock2 and records, its SaveBlock1 past a 120-slot ITEMS pocket
     * moved (gBagPockets' pointers in its own RAM, the flags / vars / dex copies on its card's and dex's tables), its
     * system flags renumbered (the National Dex's 0x8F6). Its blocks' sizes aren't known without its ELF, so each is
     * taken whole (a sector's 0xF80 bytes): what's past a block is zero in the game's own sectors, so the checksums agree.
     */
    EMERALD_LEGACY(
        "EMERALD LEGACY", 0xF80, 4 * 0xF80, partyCountOff = 0x234, partyOff = 0x238, moneyOff = 0x490, encryptionKeyOff = 0xAC,
        flagsOff = 0x13D8, varsOff = 0x1510, seen1Off = 0xAF0, seen2Off = 0x3B34,
        nationalMagicOff = 0x1A, nationalMagic = 0xDA, nationalVar = 0x4046, nationalVarValue = 0x302, nationalFlag = 0x8F6,
        linkRsFlag = -1, kanto = false, coinsOff = 0x494,
        pockets = pockets(0x560, items = 120, key = 30, balls = 16, tmhm = 64, berries = 46), stackMax = 99, retail = false,
    ),
    /**
     * Pokémon Recharged Emerald (v2.2.5 / v2.2.8): retail Emerald's sectors and SaveBlock2 (0x1C more bytes at its end),
     * its SaveBlock1 up to the bag, then bigger pockets, a Medicine pocket in retail's unused_3598, and no SaveBlock1
     * copies of the Pokédex's seen bits (scripts/convert_save_recharged_emerald.py has the map). Flags / vars +0xD4 from
     * retail; FLAG_SYS_NATIONAL_DEX is retail's 0x896 (its IsNationalPokedexEnabled reads SaveBlock1 + 0x1456 bit 6 after
     * VAR 0x4046 at + 0x14FC). Blocks taken whole, like Legacy's.
     */
    RECHARGED_EMERALD_V2_2_5(
        "RECHARGED EMERALD", 0xF80, 4 * 0xF80, partyCountOff = 0x234, partyOff = 0x238, moneyOff = 0x490, encryptionKeyOff = 0xAC,
        flagsOff = 0x1344, varsOff = 0x1470, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = 0x1A, nationalMagic = 0xDA, nationalVar = 0x4046, nationalVarValue = 0x302, nationalFlag = 0x896,
        linkRsFlag = -1, kanto = false, coinsOff = 0x494,
        pockets = pockets(0x560, items = 60, key = 50, balls = 32, tmhm = 64, berries = 46) + PocketLayout(BagPocket.MEDICINE, 0x366C, 50),
        stackMax = 99, retail = false,
    ),
    RECHARGED_EMERALD_V2_2_8("RECHARGED EMERALD", RECHARGED_EMERALD_V2_2_5),
    /** Recharged Emerald Rebalanced v2.2.8: v2.2.8's blocks with 4 more bytes in front of each ([blockLead]). */
    RECHARGED_EMERALD_REBALANCED("RECHARGED EMERALD REBALANCED", RECHARGED_EMERALD_V2_2_5, blockLead = 4),
    /**
     * Emerald Seaglass v3.0 (pokeemerald-expansion, gcc): retail's sectors, party, money and key; bigger pockets (Items 80,
     * Key 40, Balls 20, TMs 70, Berries 60, 999 a stack), flags 0x13C0 / vars 0x14EC, the Pokédex's bits in SaveBlock1
     * (seen 0x28FC, caught 0x2932, 54 bytes: its own dex of 430), no seen copies. Its IsNationalPokedexEnabled: SaveBlock2
     * + 0x1A 0xDA, VAR 0x4046 (SaveBlock1 + 0x1578) 0x302 and SaveBlock1 + 0x14D2 bit 6 (flag 0x896). Its records are
     * expansion's packed ones ([Gen3BoxMon], [Gen3Rules.packedRecords]). Blocks taken whole.
     */
    SEAGLASS(
        "SEAGLASS", 0xF80, 4 * 0xF80, partyCountOff = 0x234, partyOff = 0x238, moneyOff = 0x490, encryptionKeyOff = 0xAC,
        flagsOff = 0x13C0, varsOff = 0x14EC, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = 0x1A, nationalMagic = 0xDA, nationalVar = 0x4046, nationalVarValue = 0x302, nationalFlag = 0x896,
        linkRsFlag = -1, kanto = false, coinsOff = 0x494,
        pockets = pockets(0x560, items = 80, key = 40, balls = 20, tmhm = 70, berries = 60), stackMax = 999, retail = false,
        dexOwnedSb1Off = 0x2932, dexSeenSb1Off = 0x28FC,
    ),
    /**
     * Pokémon Lazarus v2.0 (pokeemerald-expansion, Seaglass's way): retail's sectors, SaveBlock2's key at + 0xB0 and the
     * National Pokédex's magic at + 0x1E (4 bytes past Emerald's: its IsNationalPokedexEnabled reads there), flags
     * + 0x12E8, vars + 0x1414 (VAR_NATIONAL_DEX at + 0x14A0, FLAG_SYS_NATIONAL_DEX 0x896 at + 0x13FA bit 6, both from
     * that function), the bag at + 0x560 (gBagPockets' views: Items 50, Key Items 30, Balls 20, TMs 70, Berries 46), the
     * Pokédex's bits for its 1028 numbers at + 0x32A8 (seen) / + 0x3329 (caught). The player's save against its RAM.
     */
    LAZARUS(
        "LAZARUS", 0xF80, 4 * 0xF80, partyCountOff = 0x234, partyOff = 0x238, moneyOff = 0x490, encryptionKeyOff = 0xB0,
        flagsOff = 0x12E8, varsOff = 0x1414, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = 0x1E, nationalMagic = 0xDA, nationalVar = 0x4046, nationalVarValue = 0x302, nationalFlag = 0x896,
        linkRsFlag = -1, kanto = false, coinsOff = 0x494,
        pockets = pockets(0x560, items = 50, key = 30, balls = 20, tmhm = 70, berries = 46), stackMax = 999, retail = false,
        dexOwnedSb1Off = 0x3329, dexSeenSb1Off = 0x32A8,
    ),
    /**
     * Pokémon Unbound v2.1.1.1 / Radical Red v4.1 (CFRU, [CfruSave]): FireRed's SaveBlock1 for the party, money, flags and
     * vars; the Pokédex's bits in SaveBlock1 (seen + 0x310, caught after: Unbound's 1000, Radical Red's 1312); 25 boxes;
     * the bag in the parasite / sectors 30 and 31 (Items 194, Key Items 75, Poké Balls 50, TMs 128, Berries 75, as the
     * games' gBagPockets give them); no National Pokédex switch (always on). Both made headless: Pokémon sent into all
     * 25 boxes by the game's SendMonToPC, then saved from its own menu, every block compared with RAM.
     */
    UNBOUND(
        "UNBOUND", CfruSave.SB2, CfruSave.VIRTUAL_SB1, CfruSave.VIRTUAL_STORAGE, partyCountOff = 0x34, partyOff = 0x38,
        moneyOff = 0x290, encryptionKeyOff = 0xF20, flagsOff = 0xEE0, varsOff = 0x1000, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = -1, nationalMagic = 0, nationalVar = 0, nationalVarValue = 0, nationalFlag = 0,
        linkRsFlag = -1, kanto = false, coinsOff = 0x294,
        pockets = listOf(
            PocketLayout(BagPocket.ITEMS, CfruSave.PARASITE_AT + 0x9AC, 194),
            PocketLayout(BagPocket.KEY, CfruSave.EXTRA_AT + 0x1F0, 75),
            PocketLayout(BagPocket.BALLS, CfruSave.EXTRA_AT + 0x31C, 50),
            PocketLayout(BagPocket.TMHM, CfruSave.EXTRA_AT + 0x3E4, 128),
            PocketLayout(BagPocket.BERRIES, CfruSave.EXTRA_AT + 0x5E4, 75),
        ),
        stackMax = 999, retail = false, dexOwnedSb1Off = 0x38D, dexSeenSb1Off = 0x310, boxes = CfruSave.BOXES, cfru = true,
        signature = 0x01121999L,
    ),
    RADICAL_RED(
        "RADICAL RED", CfruSave.SB2, CfruSave.VIRTUAL_SB1, CfruSave.VIRTUAL_STORAGE, partyCountOff = 0x34, partyOff = 0x38,
        moneyOff = 0x290, encryptionKeyOff = 0xF20, flagsOff = 0xEE0, varsOff = 0x1000, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = -1, nationalMagic = 0, nationalVar = 0, nationalVarValue = 0, nationalFlag = 0,
        linkRsFlag = -1, kanto = false, coinsOff = 0x294,
        pockets = listOf(
            PocketLayout(BagPocket.ITEMS, CfruSave.PARASITE_AT + 0x9AC, 194),
            PocketLayout(BagPocket.KEY, CfruSave.EXTRA_AT + 0x1F0, 75),
            PocketLayout(BagPocket.BALLS, CfruSave.EXTRA_AT + 0x31C, 50),
            PocketLayout(BagPocket.TMHM, CfruSave.EXTRA_AT + 0x3E4, 128),
            PocketLayout(BagPocket.BERRIES, CfruSave.EXTRA_AT + 0x5E4, 75),
        ),
        stackMax = 999, retail = false, dexOwnedSb1Off = 0x3B4, dexSeenSb1Off = 0x310, boxes = CfruSave.BOXES, cfru = true,
    ),
    /**
     * Dreamstone Mysteries (pokeemerald-expansion 1.11.2, Seaglass's way): retail's sectors, flags + 0x148C, vars + 0x15B8
     * (its IsNationalPokedexEnabled: the magic at SaveBlock2 + 0x1A, VAR_NATIONAL_DEX, flag 0x896), seven pockets
     * (gBagPockets' views, SaveBlock1's order: Items 40, Key Items 30, Balls 16, TMs 90, Berries 46, Medicine 34, Battle
     * Items 47), the Pokédex's bits for 1025 numbers at + 0x3494 / + 0x3515. The player's save against the game's RAM.
     */
    DREAMSTONE(
        "DREAMSTONE", 0xF80, 4 * 0xF80, partyCountOff = 0x234, partyOff = 0x238, moneyOff = 0x490, encryptionKeyOff = 0xAC,
        flagsOff = 0x148C, varsOff = 0x15B8, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = 0x1A, nationalMagic = 0xDA, nationalVar = 0x4046, nationalVarValue = 0x302, nationalFlag = 0x896,
        linkRsFlag = -1, kanto = false, coinsOff = 0x494,
        pockets = listOf(
            PocketLayout(BagPocket.ITEMS, 0x560, 40), PocketLayout(BagPocket.KEY, 0x600, 30), PocketLayout(BagPocket.BALLS, 0x678, 16),
            PocketLayout(BagPocket.TMHM, 0x6B8, 90), PocketLayout(BagPocket.BERRIES, 0x820, 46), PocketLayout(BagPocket.MEDICINE, 0x8D8, 34),
            PocketLayout(BagPocket.BATTLE, 0x960, 47),
        ),
        stackMax = 999, retail = false, dexOwnedSb1Off = 0x3515, dexSeenSb1Off = 0x3494,
    ),
    /**
     * Too Many Types 2 v1.5.2 (pokeemerald-expansion 1.12.3): retail's sectors, SaveBlock2's key + 0x44, flags + 0x14A8,
     * vars + 0x15D4 (National flag 0x896, magic + 0x1A, both from its IsNationalPokedexEnabled), seven pockets (gBagPockets'
     * views by pocket number: Items 165 + 0x560, Medicine 55 + 0x2C20, Battle Items 62 + 0x2B28, Balls 16 + 0x86C, TMs 110
     * + 0x8AC, Berries 46 + 0xA64, Key Items 30 + 0x7F4), the Pokédex's bits for 1052 numbers at + 0x289C / + 0x2920.
     */
    TMT2(
        "TOO MANY TYPES 2", 0xF80, 4 * 0xF80, partyCountOff = 0x234, partyOff = 0x238, moneyOff = 0x490, encryptionKeyOff = 0x44,
        flagsOff = 0x14A8, varsOff = 0x15D4, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = 0x1A, nationalMagic = 0xDA, nationalVar = 0x4046, nationalVarValue = 0x302, nationalFlag = 0x896,
        linkRsFlag = -1, kanto = false, coinsOff = 0x494,
        pockets = listOf(
            PocketLayout(BagPocket.ITEMS, 0x560, 165), PocketLayout(BagPocket.KEY, 0x7F4, 30), PocketLayout(BagPocket.BALLS, 0x86C, 16),
            PocketLayout(BagPocket.TMHM, 0x8AC, 110), PocketLayout(BagPocket.BERRIES, 0xA64, 46),
            PocketLayout(BagPocket.BATTLE, 0x2B28, 62), PocketLayout(BagPocket.MEDICINE, 0x2C20, 55),
        ),
        stackMax = 999, retail = false, dexOwnedSb1Off = 0x2920, dexSeenSb1Off = 0x289C,
    ),
    /**
     * Wishes of Tomorrow 1.2.6 (pokeemerald-expansion 1.15.3): retail's sectors, Emerald's five pockets in a row (Items 30,
     * Key Items 30, Balls 16, TMs 64, Berries 46), flags + 0x1270, vars + 0x13A0, its National flag 0x8B6 (its
     * IsNationalPokedexEnabled: magic at SaveBlock2 + 0x1A, flag byte + 0x1386 bit 6), the Pokédex's bits at + 0x359C /
     * + 0x361D. Its randomizer build is the same save.
     */
    WISHES(
        "WISHES OF TOMORROW", 0xF80, 4 * 0xF80, partyCountOff = 0x234, partyOff = 0x238, moneyOff = 0x490, encryptionKeyOff = 0xAC,
        flagsOff = 0x1270, varsOff = 0x13A0, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = 0x1A, nationalMagic = 0xDA, nationalVar = 0x4046, nationalVarValue = 0x302, nationalFlag = 0x8B6,
        linkRsFlag = -1, kanto = false, coinsOff = 0x494,
        pockets = pockets(0x560, items = 30, key = 30, balls = 16, tmhm = 64, berries = 46), stackMax = 999, retail = false,
        dexOwnedSb1Off = 0x361D, dexSeenSb1Off = 0x359C,
    ),
    /**
     * Heart and Soul v2.0.6 (pokeemerald-expansion): retail's sectors, its SaveBlock1 4 bytes longer at the start (every
     * offset here past them: party + 0x23C, money + 0x494), six pockets (gBagPockets' views: Items 236, Key Items 60,
     * Balls 39, TMs 160, Berries 66, Medicine 92), flags + 0x198C, vars + 0x1ABC, its National flag 0x894 (flag byte
     * + 0x1A9E bit 4), the Pokédex's bits by its own numbers (to 1080) at + 0x39C0 / + 0x3A7F.
     */
    HEART_AND_SOUL(
        "HEART AND SOUL", 0xF80, 4 * 0xF80, partyCountOff = 0x238, partyOff = 0x23C, moneyOff = 0x494, encryptionKeyOff = 0xAC,
        flagsOff = 0x198C, varsOff = 0x1ABC, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = 0x1A, nationalMagic = 0xDA, nationalVar = 0x4046, nationalVarValue = 0x302, nationalFlag = 0x894,
        linkRsFlag = -1, kanto = false, coinsOff = 0x498,
        pockets = listOf(
            PocketLayout(BagPocket.ITEMS, 0x564, 236), PocketLayout(BagPocket.KEY, 0x914, 60), PocketLayout(BagPocket.BALLS, 0xA04, 39),
            PocketLayout(BagPocket.TMHM, 0xAA0, 160), PocketLayout(BagPocket.BERRIES, 0xD20, 66), PocketLayout(BagPocket.MEDICINE, 0xE28, 92),
        ),
        stackMax = 999, retail = false, dexOwnedSb1Off = 0x3A7F, dexSeenSb1Off = 0x39C0,
    ),
    /**
     * Gaia v3.2: CFRU's chunks and parasite (in the same three sector tails) with no sectors 30 / 31 and vanilla's 14 boxes,
     * unencrypted ([cfruLite]); its parasite is RAM 0x0203C000 on, so the Items (144), Key Items (60) and Balls (28)
     * pockets and the Pokédex's bits for its 721 numbers are there, the TM case (128) and Berries (67) in SaveBlock1. FireRed's
     * SaveBlock1 otherwise, the key 0, one dex. Every block compared with the game's RAM.
     */
    GAIA(
        "GAIA", CfruSave.SB2, CfruSave.SB1 + CfruSave.PARASITE, partyCountOff = 0x34, partyOff = 0x38,
        moneyOff = 0x290, encryptionKeyOff = 0xF20, flagsOff = 0xEE0, varsOff = 0x1000, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = -1, nationalMagic = 0, nationalVar = 0, nationalVarValue = 0, nationalFlag = 0,
        linkRsFlag = -1, kanto = false, coinsOff = 0x294,
        pockets = listOf(
            PocketLayout(BagPocket.ITEMS, CfruSave.PARASITE_AT + 0x930, 144), PocketLayout(BagPocket.KEY, CfruSave.PARASITE_AT + 0x7D0, 60),
            PocketLayout(BagPocket.BALLS, CfruSave.PARASITE_AT + 0x8C0, 28), PocketLayout(BagPocket.TMHM, 0x310, 128),
            PocketLayout(BagPocket.BERRIES, 0x510, 67),
        ),
        stackMax = 999, retail = false, dexOwnedSb1Off = CfruSave.PARASITE_AT + 0x45B, dexSeenSb1Off = CfruSave.PARASITE_AT + 0x400,
        cfru = true, cfruLite = true,
    ),
    /**
     * SoulGold v1.1.4 / v1.2 ([SoulGoldSave]): vanilla's sectors, its own 76 / 96-byte records, 15 boxes; SaveBlock2's key
     * + 0xB4 and National magic + 0x22, money + 0x478, flags + 0x1898 (0x2AA bytes) and vars right after (+ 0x1B42; its
     * IsNationalPokedexEnabled: VAR_NATIONAL_DEX + 0x1BCE, flag 0x9C2), eight pockets (gBagPockets' views: Items 150 + 0x548,
     * Medicine 65, Key Items 50, Balls 27, TMs 128, Mega Stones 35, Held Items 100, Berries 70, end to end), the Pokédex's bits
     * at + 0x31F8 / + 0x3279. Each block compared with the game's RAM.
     */
    SOULGOLD(
        "SOULGOLD", Gen3SaveFile.DATA, SoulGoldSave.VIRTUAL_SB1, SoulGoldSave.VIRTUAL_STORAGE, partyCountOff = 0x234,
        partyOff = SoulGoldSave.VIRTUAL_PARTY, moneyOff = 0x478, encryptionKeyOff = 0xB4, flagsOff = 0x1898, varsOff = 0x1B42,
        seen1Off = -1, seen2Off = -1, nationalMagicOff = 0x22, nationalMagic = 0xDA, nationalVar = 0x4046, nationalVarValue = 0x302,
        nationalFlag = 0x9C2, linkRsFlag = -1, kanto = false, coinsOff = 0x47C,
        pockets = listOf(
            PocketLayout(BagPocket.ITEMS, 0x548, 150), PocketLayout(BagPocket.MEDICINE, 0x7A0, 65), PocketLayout(BagPocket.KEY, 0x8A4, 50),
            PocketLayout(BagPocket.BALLS, 0x96C, 27), PocketLayout(BagPocket.TMHM, 0x9D8, 128), PocketLayout(BagPocket.MEGA, 0xBD8, 35),
            PocketLayout(BagPocket.HELD, 0xC64, 100), PocketLayout(BagPocket.BERRIES, 0xDF4, 70),
        ),
        stackMax = 999, retail = false, dexOwnedSb1Off = 0x3279, dexSeenSb1Off = 0x31F8, boxes = SoulGoldSave.BOXES, soulGold = true,
    ),
    /**
     * Clover v1.3.3: FireRed's save (retail FireRed's loads in it) under an Emerald header, but its bag moved and grown in
     * SaveBlock1 (gBagPockets' views: Items 190 + 0x1850, Key Items 30, Balls 26, TMs 58, Berries 52 after it). A save made
     * in the game headless compared with its RAM.
     */
    CLOVER(
        "CLOVER", 0xF24, 0x3D68, partyCountOff = 0x34, partyOff = 0x38, moneyOff = 0x290, encryptionKeyOff = 0xF20,
        flagsOff = 0xEE0, varsOff = 0x1000, seen1Off = 0x5F8, seen2Off = 0x3A18,
        nationalMagicOff = 0x1B, nationalMagic = 0xB9, nationalVar = 0x404E, nationalVarValue = 0x6258, nationalFlag = 0x840,
        linkRsFlag = -1, kanto = true, coinsOff = 0x294,
        pockets = pockets(0x1850, items = 190, key = 30, balls = 26, tmhm = 58, berries = 52), stackMax = 999, retail = false,
    ),
    /**
     * Elysium v2.5.0 (Parts A and B): FireRed's SaveBlocks, PC and bag, saved in CFRU's 0xFF0 chunks ([cfruLite]: the
     * parasite's sector tails stay empty, no sectors 30 / 31). Its save against the game's RAM.
     */
    ELYSIUM(
        "ELYSIUM", CfruSave.SB2, CfruSave.SB1 + CfruSave.PARASITE, partyCountOff = 0x34, partyOff = 0x38, moneyOff = 0x290,
        encryptionKeyOff = 0xF20, flagsOff = 0xEE0, varsOff = 0x1000, seen1Off = 0x5F8, seen2Off = 0x3A18,
        nationalMagicOff = 0x1B, nationalMagic = 0xB9, nationalVar = 0x404E, nationalVarValue = 0x6258, nationalFlag = 0x840,
        linkRsFlag = -1, kanto = true, coinsOff = 0x294,
        pockets = pockets(0x310, items = 42, key = 30, balls = 13, tmhm = 58, berries = 43), stackMax = 999, retail = false,
        cfru = true, cfruLite = true,
    ),
    /**
     * Let's Go Pikachu / Eevee (all four builds): Gaia's save ([cfruLite], the parasite RAM 0x0203C000 on) with FireRed's
     * SaveBlock1 and bag; the Pokédex's bits for its 855 numbers are the parasite's (+ 0xC8 seen, + 0x133 caught).
     */
    LETS_GO(
        "LET'S GO", CfruSave.SB2, CfruSave.SB1 + CfruSave.PARASITE, partyCountOff = 0x34, partyOff = 0x38,
        moneyOff = 0x290, encryptionKeyOff = 0xF20, flagsOff = 0xEE0, varsOff = 0x1000, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = -1, nationalMagic = 0, nationalVar = 0, nationalVarValue = 0, nationalFlag = 0,
        linkRsFlag = -1, kanto = false, coinsOff = 0x294,
        pockets = pockets(0x310, items = 42, key = 30, balls = 13, tmhm = 58, berries = 43), stackMax = 999, retail = false,
        dexOwnedSb1Off = CfruSave.PARASITE_AT + 0x133, dexSeenSb1Off = CfruSave.PARASITE_AT + 0xC8, cfru = true, cfruLite = true,
    ),
    /**
     * The other CFRU games, CFRU's save as Unbound's (every block compared with each game's RAM): Amethyst (v1.3.0, v1.4.1,
     * v1.4.3: 106 slots in the TM case, so the Berries 0x58C into sectors 30 / 31), GS Chronicles (its own signature,
     * 0x66290096) and Sword and Shield Ultimate Plus (all four builds); their Pokédex bits are CFRU's 125 bytes.
     */
    AMETHYST(
        "AMETHYST", CfruSave.SB2, CfruSave.VIRTUAL_SB1, CfruSave.VIRTUAL_STORAGE, partyCountOff = 0x34, partyOff = 0x38,
        moneyOff = 0x290, encryptionKeyOff = 0xF20, flagsOff = 0xEE0, varsOff = 0x1000, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = -1, nationalMagic = 0, nationalVar = 0, nationalVarValue = 0, nationalFlag = 0,
        linkRsFlag = -1, kanto = false, coinsOff = 0x294, pockets = cfruPockets(tmCase = 106),
        stackMax = 999, retail = false, dexOwnedSb1Off = 0x38D, dexSeenSb1Off = 0x310, boxes = CfruSave.BOXES, cfru = true,
    ),
    GS_CHRONICLES(
        "GS CHRONICLES", CfruSave.SB2, CfruSave.VIRTUAL_SB1, CfruSave.VIRTUAL_STORAGE, partyCountOff = 0x34, partyOff = 0x38,
        moneyOff = 0x290, encryptionKeyOff = 0xF20, flagsOff = 0xEE0, varsOff = 0x1000, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = -1, nationalMagic = 0, nationalVar = 0, nationalVarValue = 0, nationalFlag = 0,
        linkRsFlag = -1, kanto = false, coinsOff = 0x294, pockets = cfruPockets(tmCase = 128),
        stackMax = 999, retail = false, dexOwnedSb1Off = 0x38D, dexSeenSb1Off = 0x310, boxes = CfruSave.BOXES, cfru = true,
        signature = 0x66290096L,
    ),
    SWORD_SHIELD(
        "SWORD AND SHIELD", CfruSave.SB2, CfruSave.VIRTUAL_SB1, CfruSave.VIRTUAL_STORAGE, partyCountOff = 0x34, partyOff = 0x38,
        moneyOff = 0x290, encryptionKeyOff = 0xF20, flagsOff = 0xEE0, varsOff = 0x1000, seen1Off = -1, seen2Off = -1,
        nationalMagicOff = -1, nationalMagic = 0, nationalVar = 0, nationalVarValue = 0, nationalFlag = 0,
        linkRsFlag = -1, kanto = false, coinsOff = 0x294, pockets = cfruPockets(tmCase = 128),
        stackMax = 999, retail = false, dexOwnedSb1Off = 0x38D, dexSeenSb1Off = 0x310, boxes = CfruSave.BOXES, cfru = true,
    ),
    // Hacks edited in place: their base game's layout, their own rules (species, moves, items, learnsets) from the ROM.
    EMERALD_KAIZO("EMERALD KAIZO", EMERALD),
    RIVERTEAL("RIVERTEAL", EMERALD),
    GLAZED("GLAZED", EMERALD),
    ORANGE_ISLANDS("ORANGE ISLANDS", FIRERED_LEAFGREEN),
    ULTRA_VIOLET("ULTRA VIOLET", FIRERED_LEAFGREEN),
    ASH_GRAY("ASH GRAY", FIRERED_LEAFGREEN),
    ROCKET_EDITION("ROCKET EDITION", FIRERED_LEAFGREEN),
    PHOENIX_RED("PHOENIX RED", FIRERED_LEAFGREEN),
    ;

    /** A hack edited in place in [like]'s layout: the same offsets, its own rules ([retail] false). */
    constructor(label: String, like: Gen3SaveFormat, blockLead: Int = like.blockLead) : this(
        label, like.saveBlock2Size - (blockLead - like.blockLead), like.saveBlock1Size - (blockLead - like.blockLead), like.storageSize, like.partyCountOff, like.partyOff, like.moneyOff,
        like.encryptionKeyOff, like.flagsOff, like.varsOff, like.seen1Off, like.seen2Off, like.nationalMagicOff, like.nationalMagic,
        like.nationalVar, like.nationalVarValue, like.nationalFlag, like.linkRsFlag, like.kanto, like.coinsOff, like.pockets,
        like.stackMax, retail = false, blockLead = blockLead, dexOwnedSb1Off = like.dexOwnedSb1Off, dexSeenSb1Off = like.dexSeenSb1Off,
    )

    /** What this layout's saves may hold ([Gen3Rules.of]: retail's tables, or a hack's from its ROM). */
    val rules: Gen3Rules get() = Gen3Rules.of(this)

    /** How many of [item] one stack in [pocket] may hold: berries 999, an HM 1 (the game hands each out once). */
    fun stackMax(pocket: BagPocket, item: Int, isHm: (Int) -> Boolean = { rules.isHm(it) }): Int = when {
        pocket == BagPocket.TMHM && isHm(item) -> 1
        pocket == BagPocket.BERRIES -> 999
        else -> stackMax
    }

    fun pocket(p: BagPocket): PocketLayout = pockets.first { it.pocket == p }

    /** SaveBlock2.pokedex: order, mode, ..., owned[] at +0x10, seen[] at +0x44 (the same in all three). */
    val pokedexOff: Int get() = 0x18

    /** sSaveSlotLayout's size for sector [id]: SaveBlock2 in 0, SaveBlock1 in 1-4, PokemonStorage in 5-13. */
    fun chunkSize(id: Int): Int = if (cfru) when (id) {
        0 -> CfruSave.SB2
        in 1..4 -> (CfruSave.SB1 - (id - 1) * CfruSave.CHUNK).coerceIn(0, CfruSave.CHUNK)
        else -> (CfruSave.STORAGE - (id - 5) * CfruSave.CHUNK).coerceIn(0, CfruSave.CHUNK)
    } else if (soulGold) when (id) {
        in 0..4 -> Gen3SaveFile.DATA
        else -> chunk(SoulGoldSave.REAL_STORAGE, id - 5)
    } else when (id) {
        0 -> saveBlock2Size + blockLead
        in 1..4 -> chunk(saveBlock1Size + blockLead, id - 1)
        else -> chunk(storageSize, id - 5)
    }

    private fun chunk(size: Int, n: Int) = (size - n * Gen3SaveFile.DATA).coerceIn(0, Gen3SaveFile.DATA)

    companion object {
        /** ITEM_HM01: TMs are 289..338, HMs 339..346. */
        const val FIRST_HM = 339

        /**
         * The format a ROM's header game code (AXVE, BPRE, ...) saves in. Japanese builds (a `J` last)
         * have shorter names in their structs and aren't covered yet, so they get none.
         */
        fun forGameCode(code: String?): Gen3SaveFormat? {
            if (code == null || code.length < 4 || code[3] == 'J') return null
            return when (code.take(3)) {
                "AXV", "AXP" -> RUBY_SAPPHIRE
                "BPE" -> EMERALD
                "BPR", "BPG" -> FIRERED_LEAFGREEN
                else -> null
            }
        }
    }
}

/** The bag's pockets; [id] is the generated tables' pocket number (bagItems*), KEY's 5 isn't in them (never edited).
 * MEDICINE, BATTLE, HELD and MEGA are hacks' (Recharged Emerald's Medicine, Dreamstone's Battle Items, SoulGold's Held Items
 * and Mega Stones): retail has none. */
enum class BagPocket(val id: Int) { ITEMS(1), BALLS(2), TMHM(3), BERRIES(4), KEY(5), MEDICINE(6), BATTLE(7), HELD(8), MEGA(9) }

/** A pocket's ItemSlot array ({u16 itemId; u16 quantity}) in SaveBlock1. */
class PocketLayout(val pocket: BagPocket, val off: Int, val slots: Int)

/** global.h's bagPocket_Items, _KeyItems, _PokeBalls, _TMHM, _Berries: back to back from [start], 4 bytes a slot.
 * (Top level: an enum's entries are built before its companion object.) */
/** CFRU's bag (gBagPockets' views): Items in the parasite, the rest in sectors 30 / 31 after the TM case's [tmCase] slots. */
private fun cfruPockets(tmCase: Int): List<PocketLayout> = listOf(
    PocketLayout(BagPocket.ITEMS, CfruSave.PARASITE_AT + 0x9AC, 194),
    PocketLayout(BagPocket.KEY, CfruSave.EXTRA_AT + 0x1F0, 75),
    PocketLayout(BagPocket.BALLS, CfruSave.EXTRA_AT + 0x31C, 50),
    PocketLayout(BagPocket.TMHM, CfruSave.EXTRA_AT + 0x3E4, tmCase),
    PocketLayout(BagPocket.BERRIES, CfruSave.EXTRA_AT + 0x3E4 + tmCase * 4, 75),
)

private fun pockets(start: Int, items: Int, key: Int, balls: Int, tmhm: Int, berries: Int): List<PocketLayout> {
    var off = start
    return listOf(BagPocket.ITEMS to items, BagPocket.KEY to key, BagPocket.BALLS to balls, BagPocket.TMHM to tmhm, BagPocket.BERRIES to berries)
        .map { (p, n) -> PocketLayout(p, off, n).also { off += n * 4 } }
}

class Gen3SaveFile private constructor(
    val format: Gen3SaveFormat,
    /** The whole file as read (both slots, the extra sectors, any RTC footer). */
    val raw: ByteArray,
    /** The slot the game would load (0 or 1), its save counter and where its id 0 sits. */
    val slot: Int,
    val counter: Long,
    val rotation: Int,
    /** The other slot - the game's fallback - as the game would judge it. */
    val otherSlot: SlotStatus,
    val saveBlock2: ByteArray,
    val saveBlock1: ByteArray,
    val storage: ByteArray,
    /** What the save's game knows and allows: its layout's ([Gen3SaveFormat.rules]) or its own ROM's ([Gen3SaveReader]). */
    val rules: Gen3Rules,
    /** The [Gen3SaveFormat.blockLead] bytes in front of SaveBlock2 / SaveBlock1, as read (written back as they were). */
    private val lead2: ByteArray = ByteArray(0),
    private val lead1: ByteArray = ByteArray(0),
    /** A CFRU save's blocks as they are in the file ([CfruSave]); its [saveBlock2] / [saveBlock1] / [storage] are the editor's shape. */
    private val cfruReal: CfruSave.Real? = null,
    /** A SoulGold save's PC block as it is in the file ([SoulGoldSave]: its bytes past the wallpapers kept). */
    private val soulGoldStorage: ByteArray? = null,
) {
    enum class SlotStatus { OK, EMPTY, CORRUPT }

    sealed class Parsed {
        class Ok(val save: Gen3SaveFile) : Parsed()
        class Failed(val reason: String) : Parsed()
    }

    /**
     * The file with these blocks saved over it the way the game saves: the other slot, counter + 1,
     * rotation + 1, each sector zeroed then filled, with its checksum over its chunk. Everything
     * outside that slot is copied byte for byte. Throws if the result doesn't read back as exactly
     * these blocks in that slot (see [verifyWritten]) - a write that can't be proven is never handed out.
     */
    fun withBlocks(saveBlock2: ByteArray, saveBlock1: ByteArray, storage: ByteArray): ByteArray {
        require(saveBlock2.size == format.saveBlock2Size && saveBlock1.size == format.saveBlock1Size && storage.size == format.storageSize) {
            "block sizes don't match ${format.label}"
        }
        val out = raw.copyOf()
        val target = 1 - slot
        val newCounter = (counter + 1) and 0xFFFFFFFFL
        val newRotation = (rotation + 1) % SECTORS_PER_SLOT
        if (format.cfru) {
            val real = CfruSave.toReal(CfruSave.Virtual(saveBlock2, saveBlock1, storage), cfruReal!!, rules, format.cfruLite)
            val tails = HashMap<Int, ByteArray>()
            var p = 0
            for ((id, at, len) in CfruSave.TAILS) { tails[id] = real.parasite.copyOfRange(p, p + len).also { p += len }; check(at + len == CfruSave.CHUNK) }
            for (id in 0 until SECTORS_PER_SLOT) {
                val base = (target * SECTORS_PER_SLOT + (id + newRotation) % SECTORS_PER_SLOT) * SECTOR
                // The sector as the game left it in the slot it loads (anything this doesn't write stays), then the chunk.
                val from = (slot * SECTORS_PER_SLOT + (id + rotation) % SECTORS_PER_SLOT) * SECTOR
                raw.copyInto(out, base, from, from + SECTOR)
                val size = format.chunkSize(id)
                val (block, start) = when (id) {
                    0 -> real.sb2 to 0
                    in 1..4 -> real.sb1 to (id - 1) * CfruSave.CHUNK
                    else -> real.storage to (id - 5) * CfruSave.CHUNK
                }
                block.copyInto(out, base, start, start + size)
                tails[id]?.let { t -> t.copyInto(out, base + size) }
                putU16(out, base + ID_OFF, id)
                putU16(out, base + CHECKSUM_OFF, checksum(out, base, size))
                putU32(out, base + SIGNATURE_OFF, format.signature)
                putU32(out, base + COUNTER_OFF, newCounter)
            }
            // Sectors 30 and 31: written over in place, as the game does on every save.
            if (!format.cfruLite) {
                real.extra.copyInto(out, CfruSave.EXTRA_SECTOR * SECTOR, 0, CfruSave.CHUNK)
                real.extra.copyInto(out, (CfruSave.EXTRA_SECTOR + 1) * SECTOR, CfruSave.CHUNK, CfruSave.EXTRA)
            }
            // Checked against what CFRU keeps: a box record comes back with full PP and no contest stats or ribbons, as
            // the game gives it back.
            val kept = CfruSave.toVirtual(real, rules, format.cfruLite)
            verifyWritten(out, kept.sb2, kept.sb1, kept.storage)?.let { error("save write check failed: $it") }
            return out
        }
        if (format.soulGold) {
            val (sb1, real) = SoulGoldSave.toReal(saveBlock1, storage, soulGoldStorage!!)
            for (id in 0 until SECTORS_PER_SLOT) {
                val base = (target * SECTORS_PER_SLOT + (id + newRotation) % SECTORS_PER_SLOT) * SECTOR
                // The sector as the game left it in the slot it loads (its tail kept), then the chunk.
                val from = (slot * SECTORS_PER_SLOT + (id + rotation) % SECTORS_PER_SLOT) * SECTOR
                raw.copyInto(out, base, from, from + SECTOR)
                val size = format.chunkSize(id)
                val (block, start) = when (id) {
                    0 -> saveBlock2 to 0
                    in 1..4 -> sb1 to (id - 1) * DATA
                    else -> real to (id - 5) * DATA
                }
                block.copyInto(out, base, start, start + size)
                putU16(out, base + ID_OFF, id)
                putU16(out, base + CHECKSUM_OFF, checksum(out, base, size))
                putU32(out, base + SIGNATURE_OFF, SIGNATURE)
                putU32(out, base + COUNTER_OFF, newCounter)
            }
            // Each slot has two sectors of its own past the slots (28 / 30 for slot 0, 29 / 31 for slot 1), stamped with its
            // counter: the game calls a slot corrupt when they don't carry it. The loaded slot's, with the new counter.
            for (extra in SoulGoldSave.SLOT_SECTORS) {
                val from = (extra + slot) * SECTOR
                val to = (extra + target) * SECTOR
                raw.copyInto(out, to, from, from + SECTOR)
                putU16(out, to + ID_OFF, extra + target)
                putU32(out, to + COUNTER_OFF, newCounter)
            }
            val (v1, vs) = SoulGoldSave.toVirtual(sb1, real)
            verifyWritten(out, saveBlock2, v1, vs)?.let { error("save write check failed: $it") }
            return out
        }
        for (id in 0 until SECTORS_PER_SLOT) {
            val base = (target * SECTORS_PER_SLOT + (id + newRotation) % SECTORS_PER_SLOT) * SECTOR
            out.fill(0, base, base + SECTOR)
            val size = format.chunkSize(id)
            val (block, start) = when (id) {
                0 -> lead2 + saveBlock2 to 0
                in 1..4 -> lead1 + saveBlock1 to (id - 1) * DATA
                else -> storage to (id - 5) * DATA
            }
            block.copyInto(out, base, start, start + size)
            // pokeemerald-expansion keeps a SaveBlock3 in each sector's spare bytes past the data (0xF80 to the footer):
            // Heart and Soul's challenge and randomizer options, Lazarus' and Too Many Types 2's settings. Outside the
            // checksum, so the loaded slot's own bytes go along unchanged (zero in retail, where the game zeroes them too).
            val tail = maxOf(size, DATA)
            val from = (slot * SECTORS_PER_SLOT + (id + rotation) % SECTORS_PER_SLOT) * SECTOR
            raw.copyInto(out, base + tail, from + tail, from + ID_OFF)
            putU16(out, base + ID_OFF, id)
            putU16(out, base + CHECKSUM_OFF, checksum(out, base, size))
            putU32(out, base + SIGNATURE_OFF, SIGNATURE)
            putU32(out, base + COUNTER_OFF, newCounter)
        }
        verifyWritten(out, saveBlock2, saveBlock1, storage)?.let { error("save write check failed: $it") }
        return out
    }

    /** Each sector's spare bytes past its data (pokeemerald-expansion's SaveBlock3), by sector id, as [slot] keeps them. */
    private fun sectorTails(bytes: ByteArray, slot: Int, rotation: Int): List<ByteArray> = (0 until SECTORS_PER_SLOT).map { id ->
        val tail = maxOf(format.chunkSize(id), DATA)
        val base = (slot * SECTORS_PER_SLOT + (id + rotation) % SECTORS_PER_SLOT) * SECTOR
        bytes.copyOfRange(base + tail, base + ID_OFF)
    }

    /** Why [written] isn't exactly this save with the given blocks saved over it, or null if it is. */
    fun verifyWritten(written: ByteArray, saveBlock2: ByteArray, saveBlock1: ByteArray, storage: ByteArray): String? {
        if (written.size != raw.size) return "size changed"
        val again = (parse(written, format, rules) as? Parsed.Ok)?.save ?: return "doesn't read back"
        if (again.slot == slot) return "the game would still load the old slot"
        if (again.counter != ((counter + 1) and 0xFFFFFFFFL)) return "wrong save counter"
        if (again.otherSlot != SlotStatus.OK) return "the previous save didn't survive"
        for ((name, a, b) in listOf(Triple("SaveBlock2", again.saveBlock2, saveBlock2), Triple("SaveBlock1", again.saveBlock1, saveBlock1), Triple("the PC", again.storage, storage))) {
            if (!a.contentEquals(b)) return "blocks differ after reading back ($name at 0x${a.indices.firstOrNull { it >= b.size || a[it] != b[it] }?.toString(16)})"
        }
        if (!format.cfru && !format.soulGold) {
            val before = sectorTails(raw, slot, rotation)
            val after = sectorTails(written, again.slot, again.rotation)
            before.indices.firstOrNull { !before[it].contentEquals(after[it]) }?.let { return "sector $it's spare bytes (SaveBlock3) changed" }
        }
        val slotStart = (1 - slot) * SECTORS_PER_SLOT * SECTOR
        val slotEnd = slotStart + SECTORS_PER_SLOT * SECTOR
        val extra = if (format.cfru && !format.cfruLite) CfruSave.EXTRA_SECTOR * SECTOR until (CfruSave.EXTRA_SECTOR + 2) * SECTOR else IntRange.EMPTY
        val slotSectors = if (format.soulGold) SoulGoldSave.SLOT_SECTORS.map { (it + 1 - slot) * SECTOR } else emptyList()
        for (i in raw.indices) if ((i < slotStart || i >= slotEnd) && i !in extra && slotSectors.none { i in it until it + SECTOR } &&
            raw[i] != written[i]) return "a byte outside the new slot changed (0x${i.toString(16)})"
        return null
    }

    companion object {
        const val SECTOR = 0x1000
        const val DATA = 0xF80
        const val SECTORS_PER_SLOT = 14
        const val ID_OFF = 0xFF4
        const val CHECKSUM_OFF = 0xFF6
        const val SIGNATURE_OFF = 0xFF8
        const val COUNTER_OFF = 0xFFC
        const val SIGNATURE = 0x08012025L
        /** Both slots; Hall of Fame and the rest come after, and aren't needed. */
        const val MIN_SIZE = 2 * SECTORS_PER_SLOT * SECTOR

        /** An initial gender for appearance before RAM is available. A SaveBlock2 sector is enough, even
         * when the rest of the save is incomplete or has a ROM hack's layout. */
        fun playerFemale(bytes: ByteArray): Boolean? {
            var bestCounter = -1L
            var female: Boolean? = null
            for (sector in 0 until minOf(32, bytes.size / SECTOR)) {
                val base = sector * SECTOR
                if (u32(bytes, base + SIGNATURE_OFF) !in setOf(SIGNATURE, Gen3SaveFormat.UNBOUND.signature) || u16(bytes, base + ID_OFF) != 0) continue
                val counter = u32(bytes, base + COUNTER_OFF)
                val gender = bytes[base + 8].toInt() and 0xFF
                if (counter > bestCounter && gender <= 1) {
                    bestCounter = counter
                    female = gender == 1
                }
            }
            return female
        }

        /** save.c's CalculateChecksum: the u32 words of [size] bytes summed, both halves folded into a u16. */
        fun checksum(b: ByteArray, off: Int, size: Int): Int {
            var sum = 0L
            for (i in 0 until size / 4) sum += u32(b, off + i * 4)
            sum = sum and 0xFFFFFFFFL
            return ((sum shr 16) + sum).toInt() and 0xFFFF
        }

        fun parse(bytes: ByteArray, format: Gen3SaveFormat, rules: Gen3Rules = format.rules): Parsed {
            if (bytes.size < MIN_SIZE) return Parsed.Failed(tr("Too small for a Gen 3 save ({0} bytes)", bytes.size))
            val slots = (0..1).map { readSlot(bytes, it, format) }
            val ok = slots.indices.filter { slots[it].status == SlotStatus.OK }
            if (ok.isEmpty()) {
                return Parsed.Failed(
                    if (slots.all { it.status == SlotStatus.EMPTY }) tr("The save is empty - save once in the game first")
                    else tr("Neither save slot is intact - the game would call this save corrupted"),
                )
            }
            val pick = if (ok.size == 1) ok[0] else newer(slots[0].counter, slots[1].counter)
            val s = slots[pick]
            if (!s.sameCounter) return Parsed.Failed(tr("The save's sectors disagree on its save counter"))
            val other = slots[1 - pick].status
            if (format.cfru) {
                if (!format.cfruLite && bytes.size < (CfruSave.EXTRA_SECTOR + 2) * SECTOR) return Parsed.Failed(tr("Too small for a Gen 3 save ({0} bytes)", bytes.size))
                val sb2 = ByteArray(CfruSave.SB2)
                val sb1 = ByteArray(CfruSave.SB1)
                val storage = ByteArray(CfruSave.STORAGE)
                val parasite = ByteArray(CfruSave.PARASITE)
                var p = 0
                val tails = CfruSave.TAILS.associate { (id, at, len) -> id to Triple(at, len, p).also { p += len } }
                for (id in 0 until SECTORS_PER_SLOT) {
                    val base = s.sectorBase[id]
                    val size = format.chunkSize(id)
                    when (id) {
                        0 -> bytes.copyInto(sb2, 0, base, base + size)
                        in 1..4 -> bytes.copyInto(sb1, (id - 1) * CfruSave.CHUNK, base, base + size)
                        else -> bytes.copyInto(storage, (id - 5) * CfruSave.CHUNK, base, base + size)
                    }
                    tails[id]?.let { (at, len, into) -> bytes.copyInto(parasite, into, base + at, base + at + len) }
                }
                val extra = if (format.cfruLite) ByteArray(0)
                    else bytes.copyOfRange(CfruSave.EXTRA_SECTOR * SECTOR, CfruSave.EXTRA_SECTOR * SECTOR + CfruSave.CHUNK) +
                        bytes.copyOfRange((CfruSave.EXTRA_SECTOR + 1) * SECTOR, (CfruSave.EXTRA_SECTOR + 1) * SECTOR + CfruSave.CHUNK)
                val real = CfruSave.Real(sb2, sb1, storage, parasite, extra)
                val v = runCatching { CfruSave.toVirtual(real, rules, format.cfruLite) }.getOrElse { return Parsed.Failed(it.message ?: "PC") }
                val rotation = (s.sectorBase[0] / SECTOR) % SECTORS_PER_SLOT
                return Parsed.Ok(Gen3SaveFile(format, bytes.copyOf(), pick, s.counter, rotation, other, v.sb2, v.sb1, v.storage, rules, cfruReal = real))
            }
            if (format.soulGold) {
                val sb2 = ByteArray(format.saveBlock2Size)
                val sb1 = ByteArray(SoulGoldSave.REAL_SB1)
                val storage = ByteArray(SoulGoldSave.REAL_STORAGE)
                for (id in 0 until SECTORS_PER_SLOT) {
                    val base = s.sectorBase[id]
                    val size = format.chunkSize(id)
                    when (id) {
                        0 -> bytes.copyInto(sb2, 0, base, base + size)
                        in 1..4 -> bytes.copyInto(sb1, (id - 1) * DATA, base, base + size)
                        else -> bytes.copyInto(storage, (id - 5) * DATA, base, base + size)
                    }
                }
                val (v1, vs) = SoulGoldSave.toVirtual(sb1, storage)
                val rotation = (s.sectorBase[0] / SECTOR) % SECTORS_PER_SLOT
                return Parsed.Ok(Gen3SaveFile(format, bytes.copyOf(), pick, s.counter, rotation, other, sb2, v1, vs, rules, soulGoldStorage = storage))
            }
            val lead = format.blockLead
            val sb2 = ByteArray(format.saveBlock2Size + lead)
            val sb1 = ByteArray(format.saveBlock1Size + lead)
            val storage = ByteArray(format.storageSize)
            for (id in 0 until SECTORS_PER_SLOT) {
                val base = s.sectorBase[id]
                val size = format.chunkSize(id)
                when (id) {
                    0 -> bytes.copyInto(sb2, 0, base, base + size)
                    in 1..4 -> bytes.copyInto(sb1, (id - 1) * DATA, base, base + size)
                    else -> bytes.copyInto(storage, (id - 5) * DATA, base, base + size)
                }
            }
            val rotation = (s.sectorBase[0] / SECTOR) % SECTORS_PER_SLOT
            return Parsed.Ok(Gen3SaveFile(
                format, bytes.copyOf(), pick, s.counter, rotation, other, sb2.copyOfRange(lead, sb2.size),
                sb1.copyOfRange(lead, sb1.size), storage, rules, sb2.copyOf(lead), sb1.copyOf(lead),
            ))
        }

        /** GetSaveValidStatus's pick between two good slots: the larger counter, with its 0xFFFFFFFF -> 0 wrap. */
        private fun newer(c0: Long, c1: Long): Int {
            val wrap = (c0 == 0xFFFFFFFFL && c1 == 0L) || (c0 == 0L && c1 == 0xFFFFFFFFL)
            return if (wrap) { if (c0 == 0xFFFFFFFFL) 1 else 0 } else if (c0 < c1) 1 else 0
        }

        private class Slot(val status: SlotStatus, val counter: Long, val sameCounter: Boolean, val sectorBase: IntArray)

        private fun readSlot(b: ByteArray, slot: Int, format: Gen3SaveFormat): Slot {
            var anySignature = false
            var valid = 0
            var counter = 0L
            val counters = HashSet<Long>()
            val base = IntArray(SECTORS_PER_SLOT) { -1 }
            for (i in 0 until SECTORS_PER_SLOT) {
                val off = (slot * SECTORS_PER_SLOT + i) * SECTOR
                if (u32(b, off + SIGNATURE_OFF) != format.signature) continue
                anySignature = true
                val id = u16(b, off + ID_OFF)
                if (id >= SECTORS_PER_SLOT) continue
                if (u16(b, off + CHECKSUM_OFF) != checksum(b, off, format.chunkSize(id))) continue
                // Each id once: a slot holding one chunk twice isn't one the game wrote.
                if (base[id] >= 0) return Slot(SlotStatus.CORRUPT, 0, false, base)
                base[id] = off
                valid = valid or (1 shl id)
                counter = u32(b, off + COUNTER_OFF)
                counters += counter
            }
            val status = when {
                !anySignature -> SlotStatus.EMPTY
                valid == (1 shl SECTORS_PER_SLOT) - 1 -> SlotStatus.OK
                else -> SlotStatus.CORRUPT
            }
            return Slot(status, counter, counters.size == 1, base)
        }
    }
}

fun u16(b: ByteArray, off: Int): Int = (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

fun u32(b: ByteArray, off: Int): Long =
    (u16(b, off).toLong() or (u16(b, off + 2).toLong() shl 16)) and 0xFFFFFFFFL

internal fun putU16(b: ByteArray, off: Int, v: Int) {
    b[off] = v.toByte(); b[off + 1] = (v shr 8).toByte()
}

internal fun putU32(b: ByteArray, off: Int, v: Long) {
    putU16(b, off, (v and 0xFFFF).toInt()); putU16(b, off + 2, ((v shr 16) and 0xFFFF).toInt())
}
