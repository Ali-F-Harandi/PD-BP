package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile

/**
 * FLY from the MAP tab, the way the game does it (FieldItems.kt's idea: the game's own functions, called between
 * frames). pokefirered's party menu: FIELD_MOVE_FLY needs FLAG_BADGE01_GET + its index (the Thunder Badge) and
 * SetUpFieldMove_Fly (the map type allows flying), then the Fly map - a town whose GetMapsecType is VISITED (its
 * FLAG_WORLD_MAP_* set) - and its choice: SetFlyWarpDestination(mapsec), which sets the warp and hands the game
 * CB2_ReturnToField with FieldCallback_UseFly. The game then plays its own Fly: the cut-in with the Pokémon under the
 * party cursor (gPartyMenu.slotId), the flight out, the warp and the landing.
 *
 * The companion does the menus' part: LockPlayerFieldControls and FadeScreen(FADE_TO_BLACK) - what closing the
 * Fly map left - then, once the screen is black, the cursor on the Pokémon that knows Fly and SetFlyWarpDestination.
 * Checked headless on the user's FireRed save: the cut-in, the flight and the landing outside the chosen town's
 * Pokémon Center, controls free after.
 */
data class FlyFns(
    val flagGet: Long,
    /** FLAG_BADGE03_GET (FireRed / LeafGreen: the Thunder Badge). */
    val badgeFlag: Int,
    /** SetUpFieldMove_Fly: TRUE where the map type allows flying (outdoors). With [mapHeader], the check it makes:
     * Overworld_MapTypeAllowsTeleportAndFly(gMapHeader.mapType) (Ruby / Sapphire's sets the party menu's callbacks too). */
    val setUpFieldMoveFly: Long,
    /** GetMapsecType(mapsec): [visited] for a town the player has been to. */
    val getMapsecType: Long,
    /** FadeScreen(mode, delay): FADE_TO_BLACK is 1. */
    val fadeScreen: Long,
    val lockControls: Long,
    /** UnlockPlayerFieldControls: only to hand the field back if the second step can't go on. */
    val unlockControls: Long,
    /** SetFlyWarpDestination(mapsec): the Fly map's choice. */
    val setFlyWarpDestination: Long,
    /** gPartyMenu.slotId: the Pokémon the Fly cut-in shows (GetCursorSelectionMonId). */
    val partyMenuSlotId: Long,
    /** sMapFlyDestinations: one {map group, map num, heal location} per map section from [firstMapsec]. */
    val destinations: Long,
    val firstMapsec: Int,
    val count: Int,
    /** CRC32 of each function's first 32 bytes: flagGet, setUpFieldMoveFly, getMapsecType, fadeScreen,
     * lockControls, unlockControls, setFlyWarpDestination ([flagGet] left out with [flagsPtr]). */
    val codeCrcs: List<Long>,
    /** The GetMapsecType answers the Fly map takes (FireRed: VISITED; Emerald: CITY_CANFLY, BATTLE_FRONTIER). */
    val flyTypes: Set<Int> = setOf(2),
    /** Map sections past [destinations]' table that can still be flown to (Emerald's Battle Frontier). */
    val extraMapsecs: List<Int> = emptyList(),
    /** Emerald's way of ending the Fly map, in place of [setFlyWarpDestination]. */
    val healWarp: HealWarp? = null,
    val flyMove: Int = 19,
    /** Another CRC32 [getMapsecType] may have: the FireRed hacks' 16-bit map section patch ([GET_MAPSEC_TYPE_U16]). */
    val getMapsecTypeAltCrc: Long? = null,
    /** GetMonData's MON_DATA_MOVE1 / MON_DATA_IS_EGG (the expansion renumbered them: 20 / 54). */
    val monMoveField: Int = 13,
    val monEggField: Int = 45,
    /** gMapHeader, when [setUpFieldMoveFly] takes its mapType (+0x17); 0 = it takes nothing. */
    val mapHeader: Long = 0,
    /** The game's own list of fly spots, when it has one in place of [destinations]' per-section table (Unbound). */
    val spots: FlySpots? = null,
    /** The Fly map's state the warp reads, pinned for the call (Unbound). */
    val regionMap: RegionMapPin? = null,
    /** A game whose party menu offers Fly to Pokémon that don't know it (Unbound's CFRU field moves). */
    val withoutMove: FlyWithoutMove? = null,
    /** A game with no FlagGet to call (Monomyth reads its flags in place everywhere): [flagGet] 0, and FLY's flag checks
     * read the bit themselves from the block the pointer [flagsPtr] holds, its flags from [flagsOff]. 0 = call [flagGet]. */
    val flagsPtr: Long = 0,
    val flagsOff: Int = 0,
    /** A game whose party menu offers Fly by a bit of a GetMonData field, not by the move (Monomyth: the field-move bits
     * of field 89, Fly's bit 4, which its HM gives a Pokémon); -1 = by the move. */
    val moveBitField: Int = -1,
    val moveBit: Int = 0,
    /** A byte the game's [getMapsecType] reads that leaves out the towns of regions other than the player's (Super
     * Emerald: its Fly map sets it outside Hoenn, so Hoenn's map lists Hoenn and Kanto's Kanto): set to 1 around FLY's
     * [getMapsecType] calls and put back. 0 = none. */
    val regionOnly: Long = 0,
    /** The game's own region of a map section and whether its Fly map can show a region now (Platinum Emerald's:
     * Hoenn, Kanto with its islands and two more, the player's own region always, another once the save has opened
     * it, which its L / R go through): FLY offers only map sections [regionOpen]([regionOf](section)) answers non-zero
     * for. 0 = every region. Their CRC32s end [codeCrcs]. */
    val regionOf: Long = 0,
    val regionOpen: Long = 0,
) {
    val functions get() = listOf(flagGet, setUpFieldMoveFly, getMapsecType, fadeScreen, lockControls, unlockControls).filter {
        it != 0L || flagsPtr == 0L
    } + (healWarp?.let { listOf(it.toHealLocation, it.toMapWarp, it.returnToField) } ?: listOf(setFlyWarpDestination)) +
        listOf(regionOf, regionOpen).filter { it != 0L }
}

/** FlagGet(flag) the way [fly]'s game answers it: its own function, or the bit read from its save block ([FlyFns.flagsPtr]). */
fun flyFlag(fly: FlyFns, flag: Int, g: GameCalls): Long {
    if (fly.flagsPtr == 0L) return g.call(fly.flagGet, flag)
    val block = g.read(fly.flagsPtr, 4).let { b -> (0..3).fold(0L) { v, i -> v or ((b[i].toLong() and 0xFF) shl (8 * i)) } }
    return ((g.read(block + fly.flagsOff + flag / 8, 1)[0].toInt() shr (flag % 8)) and 1).toLong()
}

/**
 * CFRU's ONLY_CHECK_ITEM_FOR_HM_USAGE (SetPartyMonFieldSelectionActions): Fly for a Pokémon that doesn't know it
 * once any of [flags] is set (Unbound: the bought device, sandbox mode), else with [hmItem] in the bag for a Pokémon
 * [canLearn](mon, item, 0) says can learn it (0 = CAN_LEARN_MOVE). [canLearnCrc]: CRC32 of its first 32 bytes.
 */
data class FlyWithoutMove(
    val flags: List<Int>, val hmItem: Int, val canLearn: Long, val canLearnCrc: Long,
    /** [canLearn] takes (species, MOVE_FLY) and answers non-zero when it can (expansion's CanLearnTeachableMove, Lazarus),
     * not CFRU's (mon, item, 0) == CAN_LEARN_MOVE. The species is GetMonData's [speciesField]. */
    val bySpecies: Boolean = false,
    val speciesField: Int = 0,
    /** A badge flag this way wants on top of FLY's own (Lazarus: 0x86D, where knowing the move asks for 0x86C); 0 = none. */
    val badge: Int = 0,
    /** CheckBagHasItem when [FieldItemFns.checkBagHasItem] isn't mapped (0 = that one), with the CRC32 of its first 32 bytes. */
    val checkBagHasItem: Long = 0,
    val checkBagHasItemCrc: Long = 0,
    /** The party menu goes by [hmItem] and the species alone, never by the move known (Generation 3 Evolved: a Pokémon
     * that knows Fly doesn't fly without the HM in the bag), so a knower isn't taken first. */
    val itemOnly: Boolean = false,
    /** [canLearn] is the game's own party-menu check for field move [fieldMove] (FIELD_MOVE_FLY 5), which looks at the
     * bag itself: (mon, [fieldMove]) per Pokémon, or ([fieldMove]) alone for the whole party when [wholeParty] (Platinum
     * Emerald's HM option: then the first Pokémon that isn't an egg flies). -1 = the checks above. */
    val fieldMove: Int = -1,
    val wholeParty: Boolean = false,
)

/** The running game's FLY can go without the move ([FlyFns.withoutMove], its code found): the companion's FLY / FREE
 * FLIGHT buttons don't ask for a Pokémon that knows it then, and the game's own rule answers when they're used. Set by
 * the activity (any thread reads it), like [HmFree.active]. */
object FlyWithoutMoveGame {
    @Volatile var active = false
}

/** A list of [count] fly spots of [stride] bytes from [addr], each starting with its map section. */
data class FlySpots(val addr: Long, val count: Int, val stride: Int)

/**
 * FireRed's sRegionMap (a pointer, set only while a region map screen is up) for a warp that reads the selected region
 * from it - byte [regionOffset] of the struct (GetSelectedRegionMap). For the call the pointer is aimed so that byte is
 * [scratch], holding 0 (the first region), then put back.
 */
data class RegionMapPin(val pointer: Long, val regionOffset: Int, val scratch: Long)

/**
 * Emerald's CB_ExitFlyMap: SetWarpDestinationToHealLocation(the section's heal location, [special] ones first;
 * Littleroot by the player's gender), else SetWarpDestinationToMapWarp(group, num, WARP_ID_NONE) - then
 * ReturnToFieldFromFlyMapSelect (CB2_ReturnToField + FieldCallback_UseFly).
 */
data class HealWarp(
    val toHealLocation: Long,
    val toMapWarp: Long,
    val returnToField: Long,
    /** gSaveBlock2Ptr; playerGender at +8. With [saveBlock2Static], gSaveBlock2 itself (Ruby / Sapphire's). */
    val saveBlock2Ptr: Long,
    val special: Map<Int, Int>,
    val genderMapsec: Int,
    val maleHeal: Int,
    val femaleHeal: Int,
    val saveBlock2Static: Boolean = false,
)

// FLY_FIRERED_REV1, FLY_LEAFGREEN_REV0 / _REV1 and FLY_EMERALD (+ HEAL_WARP_EMERALD) are records in
// gamedata/gen3/records/ (GameDataRecordsGen.kt), shared with the 3DS / Linux companion.

/**
 * Emerald Legacy v1.1.4: retail Emerald's FLY at its own build's addresses (its ELF), FLAG_BADGE06_GET 0x60 later (its
 * 960 trainer flags push the system flags). Its SetUpFieldMove_Fly, SetWarpDestinationToHealLocation and
 * ReturnToFieldFromFlyMapSelect are retail's source (only their calls / pools moved); sMapHealLocations and the heal
 * location ids are retail's.
 */
val FLY_EMERALD_LEGACY = FLY_EMERALD.copy(
    flagGet = 0x0809EBFCL, badgeFlag = 0x8CC, setUpFieldMoveFly = 0x081BA1C8L, getMapsecType = 0x081275ECL,
    fadeScreen = 0x080AD118L, lockControls = 0x0809A1F0L, unlockControls = 0x0809A1FCL,
    partyMenuSlotId = 0x0203D1F9L, destinations = 0x085D46F0L,
    codeCrcs = listOf(0xBCF97BF3L, 0x26C08427L, 0x4B625BC4L, 0xF9959006L, 0xB9FB85A7L, 0xB037C8AFL, 0xE35529C1L, 0x2F1D18CAL, 0x404426C9L),
    healWarp = FLY_EMERALD.healWarp!!.copy(
        toHealLocation = 0x08085D74L, toMapWarp = 0x08085CD0L, returnToField = 0x080B850CL, saveBlock2Ptr = 0x03005F70L,
    ),
)

/**
 * GetMapsecType as the FireRed hacks that widened map sections to 16 bits have it (Amethyst, Sword and Shield, Gaia,
 * Odyssey, Orange Islands: the same bytes in each, `lsls r0, #16` where retail takes a u8) - still the game's own
 * function, in place. Flown headless on each with FireRed rev 0's table. Unbound's jumps into its own code instead (and
 * flies to its own towns): not taken.
 */
const val GET_MAPSEC_TYPE_U16 = 0x7AFF168AL

/**
 * Retail Ruby rev 1 / rev 2 (pret's pokeruby built clean as ruby_rev1, byte for byte retail): Emerald's way - the heal
 * location (sub_8053538) or map warp (warp1_set_2), then sub_80865BC (CB2_ReturnToField + the Fly landing) - with its
 * own Fly map type per section (static sub_80FB758, 0x080FB778: VISITED towns 2, the Battle Tower 4), the cut-in's
 * Pokémon in gLastFieldPokeMenuOpened and gSaveBlock2 in place. FLAG_BADGE06_GET, its sMapHealLocations as Emerald's.
 */
val FLY_RUBY = FlyFns(
    flagGet = 0x08069360L, badgeFlag = 0x80C, setUpFieldMoveFly = 0x08054244L, getMapsecType = 0x080FB778L,
    fadeScreen = 0x0807D664L, lockControls = 0x08065550L, unlockControls = 0x0806555CL, setFlyWarpDestination = 0,
    partyMenuSlotId = 0x03005CE0L, destinations = 0x083E793CL, firstMapsec = 0, count = 50,
    codeCrcs = listOf(0xAC4D17B2L, 0x6F375BAAL, 0x0190971BL, 0xF9959006L, 0xA003C21AL, 0x9807B468L, 0x5BF43808L, 0x2F1D18CAL, 0xB2A1E0F7L),
    flyTypes = setOf(2, 4), extraMapsecs = listOf(58), mapHeader = 0x0202E828L,
    healWarp = HealWarp(
        toHealLocation = 0x08053558L, toMapWarp = 0x080534B0L, returnToField = 0x080865DCL, saveBlock2Ptr = 0x02024EA4L,
        // MAPSEC_EVER_GRANDE_CITY, MAPSEC_BATTLE_TOWER (HEAL_LOCATION_EVER_GRANDE_CITY, _BATTLE_TOWER_OUTSIDE)
        special = mapOf(15 to 11, 58 to 21), genderMapsec = 0, maleHeal = 12, femaleHeal = 13, saveBlock2Static = true,
    ),
)

/**
 * The second Light Platinum+ build: retail Ruby rev 0's FLY (FIELD_ITEMS_PORTS' AXVE0) but for two things it rewrote.
 * GetMapsecType keeps its interface (a map section in, NONE / ROUTE / VISITED / NOT_VISITED out) but reads a u16 flag per
 * section from its own table (0x08EEA500: Ruby's 16 town flags, then flags of its own for the Lauren towns; 0xFFFF a route),
 * so its code has its own CRC. And the Fly map's exit (sub_80FC69C, retail's code) loads its towns' heal locations from
 * 0x08EEA750 (its pool word moved), 56 sections long (Ruby's 50, then its Lauren towns'). Its special cases are retail's.
 */
val FLY_LIGHT_PLATINUM_B: FlyFns by lazy {
    FIELD_ITEMS_PORTS.getValue("AXVE0").fly!!.copy(
        getMapsecTypeAltCrc = 0x677261EDL, destinations = 0x08EEA750L, count = 56, extraMapsecs = emptyList(),
    )
}

/**
 * Light Platinum without the "+" patch: the same rewritten GetMapsecType (its flags at 0x089BE290: Ruby's 16 towns, the
 * Battle Tower's section 58 and section 73), the Fly map's exit and its towns' heal locations retail's, at retail's address.
 */
val FLY_LIGHT_PLATINUM_ORIGINAL: FlyFns by lazy {
    FIELD_ITEMS_PORTS.getValue("AXVE0").fly!!.copy(getMapsecTypeAltCrc = 0x677261EDL)
}

/** Retail Sapphire rev 1 / rev 2: Ruby's code a few bytes on (mapped from Ruby's by scripts/port_field_items.py). */
val FLY_SAPPHIRE = FLY_RUBY.copy(
    flagGet = 0x08069364L, setUpFieldMoveFly = 0x08054248L, lockControls = 0x08065554L, unlockControls = 0x08065560L,
    destinations = 0x083E7998L,
    codeCrcs = listOf(0xAC4D17B2L, 0x6F375BAAL, 0x0190971BL, 0xF9959006L, 0xA003C21AL, 0x9807B468L, 0x5BF43808L, 0x2F1D18CAL, 0xB7ABAD76L),
)

/**
 * Unbound v2.1.1.1 (English and French): CFRU sends GetMapsecType and SetFlyWarpDestination to its own code (a jump
 * at FireRed rev 0's entry - the CRCs are those stubs, which carry the target). Its GetMapsecType reads a visited
 * flag per section (from 0x57), and its SetFlyWarpDestination looks the section up in the selected region's list of
 * fly spots (10 bytes: section, map, x, y; 27 of them for Borrius at 0x09FE6694) - the region read from sRegionMap,
 * NULL on the field, so the call pins it ([RegionMapPin]). Flown headless to Frozen Heights; without the pin the
 * region read garbage and the warp landed in an indoor battle room. FLY's badge is FireRed's (0x822), not checked
 * against Unbound's own party menu.
 */
fun flyUnbound(rev0: FlyFns) = rev0.copy(
    codeCrcs = listOf(0x07BEBC3AL, 0x950F2C97L, 0x31F88DE4L, 0xF9959006L, 0x0111A86EL, 0xBAB654BAL, 0xE6E6C0C1L),
    spots = FlySpots(0x09FE6694L, 27, 10),
    regionMap = RegionMapPin(pointer = 0x020399D4L, regionOffset = 0x479B, scratch = 0x0203FFF0L),
    // Its party menu's Fly entry (0x08A03522, the same in the French build): after the map type and the badge, flag
    // 0x152D (the bought device) or 0x16E4 (sandbox mode) gives any Pokémon Fly, else HM02 (item 438) in the bag and
    // CanMonLearnTMTutor (0x089F3B6C) == 0 for that one. A player whose party didn't know FLY got "No one in your
    // party knows FLY" from the quick menu while the game's own menu offered it (Discord, 2026-11-17).
    withoutMove = FlyWithoutMove(listOf(0x152D, 0x16E4), hmItem = 438, canLearn = 0x089F3B6CL, canLearnCrc = 0x0A68222EL),
)

/** The map sections FLY may offer: [FlyFns.spots]' sections, else the per-section table's filled entries. */
private fun flySections(fly: FlyFns, g: GameCalls): List<Int> {
    fly.spots?.let { s ->
        val t = g.read(s.addr, s.count * s.stride)
        return (0 until s.count).map { t[it * s.stride].toInt() and 0xFF }.distinct()
    }
    val table = g.read(fly.destinations, fly.count * 3)
    return (0 until fly.count).filter { i ->
        (table[i * 3].toInt() or table[i * 3 + 1].toInt() or table[i * 3 + 2].toInt()) != 0
    }.map { fly.firstMapsec + it } + fly.extraMapsecs
}

/** The map sections FLY could ever offer (visited or not): FLIGHT AREA's towns ([FlightArea]). */
fun flyTownSections(fly: FlyFns, g: GameCalls): List<Int> = flySections(fly, g)

/**
 * The map sections FLY lands in (visited or not): the table's rows with a heal location (routes have a row too, with
 * none) and [FlyFns.extraMapsecs]; a game of fly spots, every spot's section. The MAP's towns and its greyed FLY.
 */
fun flyLandingSections(fly: FlyFns, g: GameCalls): List<Int> {
    if (fly.spots != null) return flySections(fly, g)
    val landing = flyLandingRows(g.read(fly.destinations, fly.count * 3), fly.count).map { fly.firstMapsec + it }
    return if (landing.isEmpty()) flySections(fly, g) else landing + fly.extraMapsecs
}

/**
 * The rows of a {map group, map num, heal location} FLY table ([table], [count] rows) that land somewhere: those with a
 * heal location. The heal byte alone decides: a route's row names its map with heal location 0, and a town's map can be
 * group 0 num 0 (Petalburg City in Emerald, Ruby and Sapphire), so the map bytes say nothing.
 */
internal fun flyLandingRows(table: ByteArray, count: Int): List<Int> =
    (0 until minOf(count, table.size / 3)).filter { table[it * 3 + 2].toInt() and 0xFF != 0 }

/** The towns the game's own Fly map would list now ([FlyFns.flyTypes]), with no party or badge gate: FLIGHT AREA's start. */
fun flyVisitedTowns(fly: FlyFns, g: GameCalls): List<Int> = flyable(fly, flySections(fly, g), g)

/** Those of [sections] the game's Fly map offers now: [FlyFns.flyTypes] by its GetMapsecType, in the regions it can
 * show where the game keeps to some ([FlyFns.regionOnly], [FlyFns.regionOf]). */
private fun flyable(fly: FlyFns, sections: List<Int>, g: GameCalls): List<Int> {
    val old = if (fly.regionOnly != 0L) g.read(fly.regionOnly, 1).also { g.write(fly.regionOnly, byteArrayOf(1)) } else null
    try {
        return sections.filter { sec ->
            (fly.regionOf == 0L || g.call(fly.regionOpen, g.call(fly.regionOf, sec).toInt()) != 0L) &&
                g.call(fly.getMapsecType, sec).toInt() in fly.flyTypes
        }
    } finally {
        if (old != null) g.write(fly.regionOnly, old)
    }
}

/** Whether the running ROM has [fly]'s functions where they're expected. */
fun flyCodeMatches(fly: FlyFns, read: (addr: Long, len: Int) -> ByteArray): Boolean =
    fly.functions.zip(fly.codeCrcs).all { (fn, crc) ->
        val got = crc32(read(fn, 32))
        got == crc || fn == fly.getMapsecType && got == fly.getMapsecTypeAltCrc
    } && fly.withoutMove.let { w ->
        w == null || crc32(read(w.canLearn, 32)) == w.canLearnCrc &&
            (w.checkBagHasItem == 0L || crc32(read(w.checkBagHasItem, 32)) == w.checkBagHasItemCrc)
    }

enum class FlyResult {
    /** Ready ([FlyTargets.destinations]) / on its way. */
    OK,
    NOT_NOW, NO_BADGE,
    /** NOT_NOW in a battle (the app's answer, like [ItemUseResult.IN_BATTLE]). */
    IN_BATTLE,
    /** Not from this map (indoors, a cave). */
    CANT_FLY_HERE,
    /** Someone walks with the player (Platinum's partner flag): the game itself won't fly then. */
    PARTNER,
    /** Nobody in the party knows Fly (any more). */
    NO_FLYER,
    /** No way over the map to the town, in a game without the classic FLY ([FieldItemFns.classicFly]). */
    NO_ROUTE,
    FAILED,
}

/** Where FLY can go now: the visited towns' map sections, and the Pokémon that would carry the player. */
data class FlyTargets(
    val result: FlyResult,
    val destinations: List<Int> = emptyList(),
    val flyerSlot: Int = -1,
    val flyerPersonality: Long = 0,
    /** The names of [destinations] that are a town's second landing spot ([flyPartId]: Ever Grande's POKéMON LEAGUE),
     * in the game's own words; the rest are named by their map section. */
    val partNames: Map<Int, String> = emptyMap(),
)

private const val GET_MON_PERSONALITY = 0

/** The first party Pokémon that knows Fly (not an egg): its slot and personality, or null. Else the one the game's own
 * party menu would offer Fly to without the move ([FlyFns.withoutMove]; only that one with [FlyWithoutMove.itemOnly]),
 * and with NO HMS NEEDED ([HmFree.active]) the first that isn't an egg: the game's own Fly checks no move after the menu. */
private fun flyer(fns: FieldItemFns, fly: FlyFns, g: GameCalls): Pair<Int, Long>? {
    val p = fns.party ?: return null
    val count = (g.read(p.partyCount, 1)[0].toInt() and 0xFF).coerceAtMost(6)
    val mons = ArrayList<Int>()
    for (slot in 0 until count) {
        val mon = (p.party + slot * p.monStride).toInt()
        if (g.call(p.getMonData, mon, fly.monEggField) != 0L) continue
        mons += slot
        val flies = when {
            fly.withoutMove?.itemOnly == true -> false
            fly.moveBitField >= 0 -> (g.call(p.getMonData, mon, fly.moveBitField) shr fly.moveBit) and 1L == 1L
            else -> (0 until 4).any { g.call(p.getMonData, mon, fly.monMoveField + it) == fly.flyMove.toLong() }
        }
        if (flies) {
            return slot to g.call(p.getMonData, mon, GET_MON_PERSONALITY)
        }
    }
    val slot = fly.withoutMove?.let { w -> withoutMoveFlyer(fns, w, mons, g) } ?: mons.firstOrNull()?.takeIf { HmFree.active }
        ?: return null
    return slot to g.call(p.getMonData, (p.party + slot * p.monStride).toInt(), GET_MON_PERSONALITY)
}

/** [FlyWithoutMove]'s Pokémon among [slots] (party slots, eggs left out), in the party menu's own order of checks. */
private fun withoutMoveFlyer(fns: FieldItemFns, w: FlyWithoutMove, slots: List<Int>, g: GameCalls): Int? {
    val p = fns.party ?: return null
    val fly = fns.fly!!
    if (w.flags.any { flyFlag(fly, it, g) != 0L }) return slots.firstOrNull()
    if (w.badge != 0 && flyFlag(fly, w.badge, g) != 1L) return null
    if (w.fieldMove >= 0) {
        if (w.wholeParty) return slots.firstOrNull()?.takeIf { g.call(w.canLearn, w.fieldMove) != 0L }
        return slots.firstOrNull { g.call(w.canLearn, (p.party + it * p.monStride).toInt(), w.fieldMove) != 0L }
    }
    val bag = if (w.checkBagHasItem != 0L) w.checkBagHasItem else fns.checkBagHasItem
    if (bag == 0L || g.call(bag, w.hmItem, 1) == 0L) return null
    return slots.firstOrNull {
        val mon = (p.party + it * p.monStride).toInt()
        if (w.bySpecies) g.call(w.canLearn, g.call(p.getMonData, mon, w.speciesField).toInt(), fly.flyMove) != 0L
        else g.call(w.canLearn, mon, w.hmItem, 0) == 0L
    }
}

/** Why FLY can't start now, or null: the party menu's own checks, in its order. */
private fun flyGate(fns: FieldItemFns, fly: FlyFns, busy: Boolean, g: GameCalls): FlyResult? = when {
    !fieldItemCodeMatches(fns, g::read) || !flyCodeMatches(fly, g::read) -> FlyResult.FAILED
    busy || g.call(fns.fieldControlsLocked) != 0L -> FlyResult.NOT_NOW
    flyFlag(fly, fly.badgeFlag, g) != 1L -> FlyResult.NO_BADGE
    mayFlyHere(fly, g) != 1L -> FlyResult.CANT_FLY_HERE
    else -> null
}

private fun mayFlyHere(fly: FlyFns, g: GameCalls): Long =
    if (fly.mapHeader != 0L) g.call(fly.setUpFieldMoveFly, g.read(fly.mapHeader + 0x17, 1)[0].toInt() and 0xFF)
    else g.call(fly.setUpFieldMoveFly)

/** FREE FLIGHT's checks (Flight.kt): FLY's own - the field free, the badge, a map FLY may leave from - and a Pokémon
 * that knows Fly. OK, or why not. Emu thread. */
fun flightCheck(fns: FieldItemFns, busy: Boolean, g: GameCalls): FlyResult {
    val fly = fns.fly ?: return FlyResult.FAILED
    return runCatching {
        flyGate(fns, fly, busy, g)?.let { return it }
        if (flyer(fns, fly, g) == null) FlyResult.NO_FLYER else FlyResult.OK
    }.getOrElse { FlyResult.FAILED }
}

/** FLY's destinations right now (the Fly map's visited towns) and its Pokémon. Emu thread. */
fun flyTargets(fns: FieldItemFns, busy: Boolean, g: GameCalls): FlyTargets {
    val fly = fns.fly ?: return FlyTargets(FlyResult.FAILED)
    return runCatching {
        flyGate(fns, fly, busy, g)?.let { return FlyTargets(it) }
        val (slot, personality) = flyer(fns, fly, g) ?: return FlyTargets(FlyResult.NO_FLYER)
        val towns = flyable(fly, flySections(fly, g), g)
        // A town's second landing spot, once the game's own flag for it is set: listed right after the town.
        val parts = flyParts(fly, g::read).filter { it.mapsec in towns && flyFlag(fly, it.flag, g) == 1L }
        val list = towns.flatMap { t -> listOf(t) + parts.filter { it.mapsec == t }.map { it.id } }
        FlyTargets(FlyResult.OK, list, slot, personality, parts.associate { it.id to it.name })
    }.getOrElse { FlyTargets(FlyResult.FAILED) }
}

/**
 * FLY's first step, to [mapsec]: the checks again (the destination still visited, the Pokémon still there), then
 * what closing the Fly map leaves - controls locked, the screen fading to black. [flyFinish] follows once it's
 * black. Emu thread.
 */
fun flyStart(fns: FieldItemFns, mapsec: Int, target: FlyTargets, busy: Boolean, g: GameCalls): FlyResult {
    val fly = fns.fly ?: return FlyResult.FAILED
    return runCatching {
        flyGate(fns, fly, busy, g)?.let { return it }
        val sec = flyMapsecOf(mapsec)
        val known = if (fly.spots != null) sec in flySections(fly, g)
        else sec - fly.firstMapsec in 0 until fly.count || sec in fly.extraMapsecs
        if (!known || flyable(fly, listOf(sec), g).isEmpty()) return FlyResult.FAILED
        if (sec != mapsec && flyParts(fly, g::read).none { it.id == mapsec && flyFlag(fly, it.flag, g) == 1L }) return FlyResult.FAILED
        val (slot, personality) = flyer(fns, fly, g) ?: return FlyResult.NO_FLYER
        if (slot != target.flyerSlot || personality != target.flyerPersonality) return FlyResult.NO_FLYER
        g.call(fly.lockControls)
        g.call(fly.fadeScreen, 1, 0)
        FlyResult.OK
    }.getOrElse { FlyResult.FAILED }
}

/** FLY's second step: the cut-in's Pokémon under the party cursor, then the Fly map's choice; the game flies.
 * If that can't happen, the field comes back as it was (faded in, controls free). [leftField]: the game's main
 * callback isn't the field's any more (a menu, a script's screen, a battle, a map load started during the fade) -
 * then nothing at all: SetFlyWarpDestination hands the game CB2_ReturnToField, and on top of another screen or a map
 * load that crashed FireRed (2026-10-20: a black screen, its save blocks zeroed, after a quick-menu FLY on the Thor).
 * Whatever took the game off the field brings it back, faded in. */
fun flyFinish(fns: FieldItemFns, mapsec: Int, target: FlyTargets, g: GameCalls, leftField: Boolean = false): Boolean {
    val fly = fns.fly ?: return false
    if (leftField) return false
    val ok = runCatching {
        g.write(fly.partyMenuSlotId, byteArrayOf(target.flyerSlot.toByte())) && warp(fly, mapsec, g)
    }.getOrDefault(false)
    if (!ok) runCatching { g.call(fly.fadeScreen, 0, 0); g.call(fly.unlockControls) }
    return ok
}

private fun warp(fly: FlyFns, mapsec: Int, g: GameCalls): Boolean {
    val h = fly.healWarp ?: return pinned(fly.regionMap, g) { g.call(fly.setFlyWarpDestination, mapsec) >= 0 }
    fun u32(a: Long) = g.read(a, 4).let { b -> (0..3).fold(0L) { v, i -> v or ((b[i].toLong() and 0xFF) shl (8 * i)) } }
    // A town's second landing spot: its own heal location, then back to the field like any other.
    if (flyMapsecOf(mapsec) != mapsec) {
        val part = flyParts(fly, g::read).firstOrNull { it.id == mapsec } ?: return false
        return g.call(h.toHealLocation, part.heal) >= 0 && g.call(h.returnToField) >= 0
    }
    val i = mapsec - fly.firstMapsec
    val entry = if (i in 0 until fly.count) g.read(fly.destinations + i * 3, 3).map { it.toInt() and 0xFF } else listOf(0, 0, 0)
    val heal = h.special[mapsec] ?: if (mapsec == h.genderMapsec) {
        val block = if (h.saveBlock2Static) h.saveBlock2Ptr else u32(h.saveBlock2Ptr)
        if (g.read(block + 8, 1)[0].toInt() == 0) h.maleHeal else h.femaleHeal
    } else entry[2]
    val ok = if (heal != 0) g.call(h.toHealLocation, heal) >= 0
    else entry[0] or entry[1] != 0 && g.call(h.toMapWarp, entry[0], entry[1], -1) >= 0
    return ok && g.call(h.returnToField) >= 0
}

/** [block] with [pin]'s pointer aimed at its zero byte, then put back as it was. */
private fun <T> pinned(pin: RegionMapPin?, g: GameCalls, block: () -> T): T {
    if (pin == null) return block()
    fun word(v: Long) = ByteArray(4) { (v shr (8 * it)).toByte() }
    val old = g.read(pin.pointer, 4)
    g.write(pin.scratch, byteArrayOf(0))
    g.write(pin.pointer, word(pin.scratch - pin.regionOffset))
    try {
        return block()
    } finally {
        g.write(pin.pointer, old)
    }
}

/** MOVE_FLY: the same id in every game the companion flies in. */
const val FLY_MOVE = 19

/** Frames [flyStart]'s fade takes to reach black before [flyFinish]: FadeScreen at delay 0, with room to spare. */
const val FLY_FADE_FRAMES = 30

/**
 * A FLY destination for a town's second landing spot ([FlyPart]): its map section in the low 16 bits, so whatever names or
 * places a destination by its section ([flyMapsecOf]) finds the town.
 */
fun flyPartId(mapsec: Int, part: Int): Int = mapsec or ((part + 1) shl 16)

/** The map section of a FLY destination: itself, or a [flyPartId]'s town. */
fun flyMapsecOf(id: Int): Int = id and 0xFFFF

/**
 * A town the Fly map names in two parts, landing apart (Ever Grande City's POKéMON LEAGUE, at the Victory Road's end, and its
 * POKéMON CENTER): [id] ([flyPartId]) lands at [heal], once [flag] is set; the town's own row keeps the other part.
 */
data class FlyPart(val id: Int, val mapsec: Int, val name: String, val flag: Int, val heal: Int)

/**
 * The game's own two-part towns ([FlyPart]): Emerald's sMultiNameFlyDestinations / Ruby and Sapphire's sMultiPartMapSections,
 * read from the ROM, never a list of ours. Both keep it right after [FlyFns.destinations]' table ({names, u16 map section,
 * u16 flag} records), and both land part 0 ("POKéMON LEAGUE") at the heal location that shares the town's map with the town's
 * own (CB_ExitFlyMap: the flag set and the cursor on the section's first tile). The heal locations come from GetHealLocation's
 * code (the first call of [HealWarp.toHealLocation]). Anything that doesn't read that way - a game of fly spots, another
 * shape, no second heal location on the town's map - gives none: FLY as before.
 */
fun flyParts(fly: FlyFns, read: (Long, Int) -> ByteArray): List<FlyPart> = runCatching {
    if (fly.spots != null) return emptyList()
    val h = fly.healWarp ?: return emptyList()
    val heals = healLocations(h.toHealLocation, read) ?: return emptyList()
    val table = read(fly.destinations, fly.count * 3)
    val after = fly.destinations + ((fly.count * 3 + 3) and 3.inv())
    val near = read(after, PART_WINDOW)
    val parts = ArrayList<FlyPart>()
    var o = 0
    while (o + 8 <= near.size) {
        val names = partU32(near, o)
        val sec = (near[o + 4].toInt() and 0xFF) or ((near[o + 5].toInt() and 0xFF) shl 8)
        val flag = (near[o + 6].toInt() and 0xFF) or ((near[o + 7].toInt() and 0xFF) shl 8)
        val row = sec - fly.firstMapsec
        val own = if (row in 0 until fly.count) h.special[sec] ?: (table[row * 3 + 2].toInt() and 0xFF) else 0
        if (!partInRom(names) || flag !in PART_FLAGS || own !in 1..heals.size) { if (parts.isEmpty()) { o += 4; continue } else break }
        val ptrs = read(names, 8)
        val first = partU32(ptrs, 0)
        if (!partInRom(first) || !partInRom(partU32(ptrs, 4))) break
        val map = heals[own - 1]
        val others = heals.indices.filter { it + 1 != own && heals[it] == map }
        if (others.size == 1) {
            val name = Gen3Text.decode(read(first, NAME_MAX)).trim()
            if (name.isNotEmpty()) parts += FlyPart(flyPartId(sec, 0), sec, name, flag, others.single() + 1)
        }
        o += 8
    }
    parts
}.getOrDefault(emptyList())

/** Each heal location's map (group, num), id - 1 = index; read from GetHealLocation's code, or null if it isn't that shape. */
private fun healLocations(toHealLocation: Long, read: (Long, Int) -> ByteArray): List<Pair<Int, Int>>? {
    val code = read(toHealLocation, 32)
    var fn = 0L
    for (k in 0 until 30 step 2) {
        val h1 = (code[k].toInt() and 0xFF) or ((code[k + 1].toInt() and 0xFF) shl 8)
        val h2 = (code[k + 2].toInt() and 0xFF) or ((code[k + 3].toInt() and 0xFF) shl 8)
        if (h1 shr 11 == 0x1E && h2 shr 11 == 0x1F) {
            var off = ((h1 and 0x7FF) shl 12) or ((h2 and 0x7FF) shl 1)
            if (off and 0x400000 != 0) off -= 0x800000
            fn = toHealLocation + k + 4 + off
            break
        }
    }
    if (fn == 0L) return null
    // push {lr}; cmp r0, #0; beq; cmp r0, #COUNT; bhi; lsls r0, #3; ldr r1, =table - 8; adds r0, r1
    val c = read(fn, 16)
    val shape = GET_HEAL_LOCATION.indices.all { it == 6 || c[it] == GET_HEAL_LOCATION[it] }
    if (!shape) return null
    val count = c[6].toInt() and 0xFF
    val lit = ((fn + 0xC + 4) and 3L.inv()) + (c[0xC].toInt() and 0xFF) * 4
    val base = partU32(read(lit, 4), 0) + 8
    if (!partInRom(base) || count == 0) return null
    val t = read(base, count * 8)
    return (0 until count).map { (t[it * 8].toInt() and 0xFF) to (t[it * 8 + 1].toInt() and 0xFF) }
}

private fun partU32(b: ByteArray, o: Int): Long = (0..3).fold(0L) { v, i -> v or ((b[o + i].toLong() and 0xFF) shl (8 * i)) }
private fun partInRom(a: Long) = a in 0x08000000L until 0x0A000000L

/** GetHealLocation as agbcc builds it (Ruby, Sapphire, Emerald; byte 6 is the heal locations' count). */
private val GET_HEAL_LOCATION = byteArrayOf(
    0x00, 0xB5.toByte(), 0x00, 0x28, 0x08, 0xD0.toByte(), 0x16, 0x28, 0x06, 0xD8.toByte(), 0xC0.toByte(), 0x00, 0x01, 0x49,
    0x40, 0x18,
)
/** How far past the destinations' table the two-part towns may start (both games: right after it). */
private const val PART_WINDOW = 0x40
/** The flags a two-part town's second part waits on: system flags (Ruby / Sapphire 0x854, Emerald 0x8B4). */
private val PART_FLAGS = 0x800..0xFFF
private const val NAME_MAX = 32
