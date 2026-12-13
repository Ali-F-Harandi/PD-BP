package com.pokedaisy.app.companion.data

/** Tables from the exact Mercury DE B28 cartridge. FireRed's code and header point to its own German text. */
internal fun readMercuryRomText(reader: MemoryReader): HackText {
    fun name(bytes: ByteArray, start: Int, size: Int): String? {
        if ((start until start + size).none { bytes[it] == 0xFF.toByte() }) return null
        return Gen3Text.decode(bytes, start, size)
            .takeIf { Gen3Text.UNKNOWN !in it && it.any(Char::isLetter) }
    }

    val speciesCount = 1554
    val speciesNames = reader.readCoreMemory(0x0941B350L, speciesCount * 11)
    val baseStats = reader.readCoreMemory(0x0976DFBCL, speciesCount * 28)
    val species = mutableMapOf<Int, String>()
    val types = mutableMapOf<Int, SpeciesTypes>()
    val gender = IntArray(speciesCount) { 255 }
    val growth = ByteArray(speciesCount) { -1 }
    for (id in 1 until speciesCount) {
        species[id] = name(speciesNames, id * 11, 11) ?: continue
        val stats = id * 28
        if (baseStats[stats] == 0.toByte()) continue
        types[id] = SpeciesTypes(baseStats[stats + 6].toInt() and 0xFF, baseStats[stats + 7].toInt() and 0xFF)
        gender[id] = baseStats[stats + 0x10].toInt() and 0xFF
        growth[id] = baseStats[stats + 0x13]
    }

    val moveCount = 1000
    val moveNames = reader.readCoreMemory(0x09D97378L, moveCount * 13)
    val moveStats = reader.readCoreMemory(0x09E0326FL, moveCount * 12)
    val moves = buildMap {
        for (id in 1 until moveCount) {
            val label = name(moveNames, id * 13, 13) ?: continue
            put(id, MoveInfo(label, moveStats[id * 12 + 2].toInt() and 0xFF, moveStats[id * 12 + 1].toInt() and 0xFF))
        }
    }

    val itemCount = 750
    val itemRecords = reader.readCoreMemory(0x087C7E00L, itemCount * 44)
    val items = buildMap {
        for (id in 1 until itemCount) {
            val offset = id * 44
            if (u16le(itemRecords, offset + 0x0E) != id) continue
            name(itemRecords, offset, 14)?.let { put(id, it) }
        }
    }

    val firstSection = 0x58
    val sectionCount = 0xDD - firstSection + 1
    val sectionPointers = reader.readCoreMemory(0x08C2B000L, sectionCount * 4)
    val sections = buildMap {
        for (i in 0 until sectionCount) {
            val address = u32le(sectionPointers, i * 4)
            if (address !in 0x08000000L until 0x0A000000L) continue
            val bytes = reader.readCoreMemory(address, minOf(48L, 0x0A000000L - address).toInt())
            name(bytes, 0, bytes.size)?.let { put(firstSection + i, it) }
        }
    }
    return HackText(species, types, moves, items, sections, typeNames = mapOf(23 to "Fairy"),
        genderRatios = gender, ownCase = true, growthRates = growth)
}
