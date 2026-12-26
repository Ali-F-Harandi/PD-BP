package com.pokedaisy.app.companion.data

/** Display tables in the exact ROM recognized by the sampler. Names are read from the player's cart. */
internal class MappedExpansionText(
    private val speciesBase: Long,
    private val speciesCount: Int,
    private val movesBase: Long,
    private val moveStride: Int,
    private val moveCount: Int,
    private val itemsBase: Long,
    private val itemCount: Int,
    private val sectionsBase: Long,
    private val speciesStride: Int = 0x108,
    private val speciesNameOffset: Int = 0x2C,
    private val itemStride: Int = 0x30,
    private val sectionCount: Int = 0xD1,
    /** gTypesInfo (its name first) and gTypeEffectivenessTable ([typeCount] squared u32 uq4.12s, attacker by row), for a game
     * with types of its own; 0 = expansion's types and chart. */
    private val typesBase: Long = 0L,
    private val typeStride: Int = 0x28,
    private val typeCount: Int = 0,
    private val chartBase: Long = 0L,
    /** Its places sit on Emerald's Hoenn map: each section's box from its gRegionMapEntries record ([hoennBoxes]). */
    private val onHoennMap: Boolean = false,
    /** The ROM's size when it isn't the running core's to ask (a ROM file read in a test). */
    private val romSize: Long? = null,
) {
    /** [romSize]: the ROM's size when the running core isn't the one to ask (a ROM file read in a test). */
    fun read(reader: MemoryReader, romSize: Long? = this.romSize): HackText {
        val textAt = expansionTextReader(reader, romSize)

        val speciesRecords = reader.readCoreMemory(speciesBase, speciesCount * speciesStride)
        val species = mutableMapOf<Int, String>()
        val types = mutableMapOf<Int, SpeciesTypes>()
        val gender = IntArray(speciesCount) { 255 }
        val growth = ByteArray(speciesCount)
        for (id in 1 until speciesCount) {
            val entry = id * speciesStride
            val name = Gen3Text.decode(speciesRecords, entry + speciesNameOffset, 13).trim()
            if (name.isEmpty()) continue
            species[id] = name
            types[id] = SpeciesTypes(speciesRecords[entry + 6].toInt() and 0xFF, speciesRecords[entry + 7].toInt() and 0xFF)
            gender[id] = speciesRecords[entry + 0x12].toInt() and 0xFF
            growth[id] = speciesRecords[entry + 0x15]
        }

        val moves = readExpansionMoveData(reader, movesBase, moveStride, moveCount, romSize)

        val itemRecords = reader.readCoreMemory(itemsBase, itemCount * itemStride)
        val items = buildMap {
            for (id in 1 until itemCount) {
                textAt(u32le(itemRecords, id * itemStride + 0x14))?.let { put(id, it) }
            }
        }
        val sectionRecords = reader.readCoreMemory(sectionsBase, sectionCount * 8)
        val sections = buildMap {
            for (id in 0 until sectionCount) {
                textAt(u32le(sectionRecords, id * 8 + 4))?.let { put(id, it) }
            }
        }
        return HackText(
            species, types, moves, items, sections, typeNames = typeNames(reader), typeChart = typeChart(reader),
            genderRatios = gender, ownCase = true, growthRates = growth,
            mapSecBoxes = if (onHoennMap) hoennBoxes(sectionRecords, sections) else emptyMap(),
        )
    }

    private fun typeNames(reader: MemoryReader): Map<Int, String> {
        if (typesBase == 0L) return emptyMap()
        val raw = reader.readCoreMemory(typesBase, typeCount * typeStride)
        // The numbers it left empty are called "Unused": no Pokémon or move of its own has them.
        return (0 until typeCount).associateWith { Gen3Text.decode(raw, it * typeStride, 12).trim() }
            .filterValues { it.isNotEmpty() && it != "Unused" }
    }

    /** The chart in the app's shape: only the pairs that aren't 1x, as percent. */
    private fun typeChart(reader: MemoryReader): Map<Int, Int>? {
        if (chartBase == 0L) return null
        val raw = reader.readCoreMemory(chartBase, typeCount * typeCount * 4)
        return buildMap {
            for (atk in 0 until typeCount) for (def in 0 until typeCount) {
                val pct = (u32le(raw, (atk * typeCount + def) * 4) * 100 / 4096).toInt()
                if (pct != 100) put(atk * 100 + def, pct)
            }
        }
    }

    /** Hoenn's sections keep their boxes (x / y moved by the map screen's cursor offset, 1 and 2, like MapSecDataEmerald.kt); the rest -
     * Kanto's leftover names, places the records leave at (0, 0) - aren't on the map. */
    private fun hoennBoxes(records: ByteArray, names: Map<Int, String>): Map<Int, MapSecInfo> = names.mapValues { (id, name) ->
        val o = id * 8
        val (x, y, w, h) = List(4) { records[o + it].toInt() and 0xFF }
        if (id in KANTO_SECTIONS || x == 0 && y == 0) MapSecInfo(name, -1, 0, 0, 0, 0) else MapSecInfo(name, 0, x + 1, y + 2, w, h)
    }

    private companion object {
        /** FireRed's sections, which Emerald's table carries after its own (PALLET TOWN to SPECIAL AREA). */
        val KANTO_SECTIONS = 0x58..0xC0
    }
}

private fun expansionTextReader(reader: MemoryReader, romSize: Long? = null): (Long) -> String? {
    val romEnd = 0x08000000L + (romSize ?: EmulatorCore.current.romSize())
    return text@{ ptr ->
        if (ptr !in 0x08000000L until romEnd) return@text null
        val bytes = reader.readCoreMemory(ptr, minOf(40L, romEnd - ptr).toInt())
        if (0xFF.toByte() !in bytes) return@text null
        Gen3Text.decode(bytes).trim().takeIf { it.isNotEmpty() }
    }
}

/** The pointed-to name and packed type/power from a verified expansion move table. */
internal fun readExpansionMoveData(reader: MemoryReader, base: Long, stride: Int, count: Int, romSize: Long? = null): Map<Int, MoveInfo> {
    val textAt = expansionTextReader(reader, romSize)
    val records = reader.readCoreMemory(base, count * stride)
    return buildMap {
        for (id in 1 until count) {
            val entry = id * stride
            val name = textAt(u32le(records, entry)) ?: continue
            val bits = u16le(records, entry + 0x0A)
            put(id, MoveInfo(name, bits and 0x1F, bits ushr 7))
        }
    }
}

// The cartridge headers locate the three data tables. Entry sizes and the map sections
// were cross-checked against the names and IDs shown in each game.
internal val CRESTFALL_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x08A057B0L, speciesCount = 1573,
    movesBase = 0x089F66BCL, moveStride = 0x40, moveCount = 848,
    itemsBase = 0x089EBCBCL, itemCount = 884, sectionsBase = 0x08D235C4L,
)
// Crestfall 2.1.0: its GF ROM header's tables, every one 0x1820 past 2.0.0's; gRegionMapEntries' same 209 places, 0x191C on.
internal val CRESTFALL_V2_1_0_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x08A06FD0L, speciesCount = 1573,
    movesBase = 0x089F7EDCL, moveStride = 0x40, moveCount = 848,
    itemsBase = 0x089ED4DCL, itemCount = 884, sectionsBase = 0x08D24EE0L,
)
// Pokémon Journey v1.0.3: its GF ROM header's gSpeciesInfo / gMovesInfo / gItemsInfo and gRegionMapEntries' 213 places
// (ExpansionAuto read the same; checked against the game's own screens in JourneyDecodeTest).
internal val JOURNEY_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x08ABB51CL, speciesCount = 1573,
    movesBase = 0x08B20C4CL, moveStride = 0x40, moveCount = 863,
    itemsBase = 0x08AAF85CL, itemCount = 984, sectionsBase = 0x08EEBBC0L, sectionCount = 213,
)
// Journey v1.0.4: the same tables, moved (its GF ROM header's words in 1.0.3's slots; gRegionMapEntries found by its 213
// places' geometry, every name equal).
internal val JOURNEY_V1_0_4_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x089C5278L, speciesCount = 1573,
    movesBase = 0x0896F6C0L, moveStride = 0x40, moveCount = 863,
    itemsBase = 0x088C8524L, itemCount = 984, sectionsBase = 0x08F8BF40L, sectionCount = 213,
)
// Pokémon Homestead v1.0.1 (expansion 1.16.3): its GF ROM header's tables and gRegionMapEntries' 210 places (ExpansionAuto
// read the same; checked against the game's own screens in HomesteadDecodeTest).
internal val HOMESTEAD_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x0871A784L, speciesCount = 1573,
    movesBase = 0x086E9904L, moveStride = 0x44, moveCount = 848,
    itemsBase = 0x086BB404L, itemCount = 876, sectionsBase = 0x08CBE870L, sectionCount = 210,
)
// Pokémon Super Emerald v1.8 (expansion 1.18.0): its GF ROM header's tables (Homestead's record sizes) and gRegionMapEntries'
// 209 places (checked against the game's own screens in SuperEmeraldDecodeTest).
internal val SUPER_EMERALD_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x089938F0L, speciesCount = 1573,
    movesBase = 0x089717C4L, moveStride = 0x40, moveCount = 848,
    itemsBase = 0x0893CED8L, itemCount = 887, sectionsBase = 0x08F6A0FCL, sectionCount = 209,
)
// Pokémon RougeRogue v1.0.2 (expansion 1.16.4): its GF ROM header's tables and gRegionMapEntries' 209 places (ExpansionAuto
// read the same; checked against the game's own screens in RougeRogueDecodeTest). Its battles all sit on one map whose
// section is LITTLEROOT TOWN, a name the game never shows, so the Poller leaves the place out for it.
internal val ROUGEROGUE_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x089FA524L, speciesCount = 1573,
    movesBase = 0x089EA65CL, moveStride = 0x44, moveCount = 848,
    itemsBase = 0x089DFC5CL, itemCount = 884, sectionsBase = 0x08D67710L, sectionCount = 209,
)
// Pokémon Light and Shadow v2.0.4 (expansion 1.15.2): its GF ROM header's tables and gRegionMapEntries' 222 places (Hoenn,
// the leftover Kanto names and its own from KITSUNE VILLAGE, 0xD1). 1745 species: Pokémon with forms of its own past the
// expansion's. It replaced the types (Beast, Air, Blight, Earth, Metal, Sylvan, Magic, Light...) and their chart, so both
// are read from it (gTypesInfo, gTypeEffectivenessTable: found by the names, each read on its battle and move screens).
internal val LIGHT_AND_SHADOW_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x086C8BD0L, speciesCount = 1746, speciesStride = 0x104,
    movesBase = 0x0869E264L, moveStride = 0x44, moveCount = 848,
    itemsBase = 0x0867E4ACL, itemCount = 876, itemStride = 0x2C, sectionsBase = 0x08D27D90L, sectionCount = 222,
    typesBase = 0x083CA10CL, typeCount = 21, chartBase = 0x083CA454L, onHoennMap = true,
)
// Pokémon Fire of Sky v1.0.3 (expansion 1.13.4): its GF ROM header's tables and gRegionMapEntries' 213 places (its own took over
// LITTLEROOT TOWN's number and others', so its PokéNav puts them on Hoenn's map: not shown). Its Shadow type (21, and a chart of 22) is its own:
// the types and the chart are read from it (gTypesInfo, gTypeEffectivenessTable, found by the names).
internal val FIRE_OF_SKY_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x08959574L, speciesCount = 1525,
    movesBase = 0x0894DC3CL, moveStride = 0x30, moveCount = 866,
    itemsBase = 0x08944980L, itemCount = 829, itemStride = 0x2C, sectionsBase = 0x08BC2A14L, sectionCount = 213,
    typesBase = 0x08A3785CL, typeCount = 22, chartBase = 0x08A4C734L,
)
// Pokémon Wild Indigo v1.0.2 (expansion 1.16.0): its GF ROM header's tables and gRegionMapEntries' 219 places (its own from the
// SHIP, 0xD2, on a leftover Hoenn map: not shown). The types and the chart are expansion's.
internal val WILD_INDIGO_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x086F8684L, speciesCount = 1574,
    movesBase = 0x086DDEDCL, moveStride = 0x44, moveCount = 848,
    itemsBase = 0x086AF1A0L, itemCount = 874, sectionsBase = 0x08CA31B8L, sectionCount = 219,
)
internal val PETALBURG_DYNASTY_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x0874BC34L, speciesCount = 1574,
    movesBase = 0x0872AFACL, moveStride = 0x44, moveCount = 849,
    itemsBase = 0x086F9188L, itemCount = 1018, sectionsBase = 0x08D10688L,
)
// Petalburg Dynasty v1.9.1: its GF ROM header's tables (the same shapes as 1.11.1's) and gRegionMapEntries' 209 places.
internal val PETALBURG_DYNASTY_V1_9_1_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x08741EECL, speciesCount = 1574,
    movesBase = 0x0872135CL, moveStride = 0x44, moveCount = 849,
    itemsBase = 0x086EF56CL, itemCount = 1017, sectionsBase = 0x08D0603CL,
)
internal val HEART_AND_SOUL_DE_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x089C83D0L, speciesCount = 1573, speciesStride = 0x10C, speciesNameOffset = 0x2F,
    movesBase = 0x08A2F398L, moveStride = 0x44, moveCount = 848,
    itemsBase = 0x089BE4B4L, itemCount = 901, itemStride = 0x2C, sectionsBase = 0x08D99428L,
)
