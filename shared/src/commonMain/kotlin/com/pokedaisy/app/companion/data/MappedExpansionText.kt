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
    /** The ROM's size when it isn't the running core's to ask (a ROM file read in a test). */
    private val romSize: Long? = null,
) {
    fun read(reader: MemoryReader): HackText {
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
        return HackText(species, types, moves, items, sections, genderRatios = gender, ownCase = true, growthRates = growth)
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
internal val PETALBURG_DYNASTY_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x0874BC34L, speciesCount = 1574,
    movesBase = 0x0872AFACL, moveStride = 0x44, moveCount = 849,
    itemsBase = 0x086F9188L, itemCount = 1018, sectionsBase = 0x08D10688L,
)
internal val HEART_AND_SOUL_DE_ROM_TEXT = MappedExpansionText(
    speciesBase = 0x089C83D0L, speciesCount = 1573, speciesStride = 0x10C, speciesNameOffset = 0x2F,
    movesBase = 0x08A2F398L, moveStride = 0x44, moveCount = 848,
    itemsBase = 0x089BE4B4L, itemCount = 901, itemStride = 0x2C, sectionsBase = 0x08D99428L,
)
