package com.pokedaisy.app.companion.kits

/**
 * A kit's `[names]` table (docs/plans/game-kits.md): where the game keeps its own names and the data behind them, for a
 * game that added Pokémon, moves, items or places past its base game's (Hyper Emerald's 1,200 species). The kit holds
 * only these addresses and shapes; the names themselves are read from the player's ROM when the game starts
 * (KitText.read), never carried.
 *
 * By default each table is the base game's shape: names of [speciesNameLength] / [moveNameLength] bytes, gBaseStats'
 * 28-byte entries (types, gender, growth rate), gBattleMoves' 12-byte ones (power, type), gItems' records (a 14-byte name
 * first), gTypeEffectiveness' triples. Since 1.7.2 a table can be another shape (the rebuilt hacks'): names behind a
 * pointer per entry ([speciesPointers], [movePointers], [itemNamePointer]), a name inside a record ([itemNameAt]), records
 * of another size with the fields elsewhere ([baseStatsStride] + [typesAt] / [genderAt] / [growthAt], [battleMovesStride] +
 * [powerAt] / [typeAt]), and the places' names ([mapSections]: gRegionMapEntries, or FireRed's name pointers). An older
 * app refuses a kit that uses them (an unknown key), so such a kit is signed for 1.7.2 on.
 */
data class KitNames(
    val species: Long = 0,
    val speciesCount: Int = 0,
    val speciesNameLength: Int = 11,
    /** gSpeciesNames is a u32 pointer per species, each to its name (Elite Redux), not names in place. */
    val speciesPointers: Boolean = false,
    /** The species' records, when the name is inside a bigger one (expansion's gSpeciesInfo: 0x108 bytes, the name at
     * 0x2C): [speciesStride] bytes a species, the name (or its pointer) at [speciesNameAt]. 0 = names one after another. */
    val speciesStride: Int = 0,
    val speciesNameAt: Int = 0,
    val baseStats: Long = 0,
    val baseStatsStride: Int = 28,
    val typesAt: Int = 6,
    /** The gender ratio's byte in a base-stats record; -1 = not read (the base game's stay). */
    val genderAt: Int = -1,
    val growthAt: Int = 19,
    val moves: Long = 0,
    val moveCount: Int = 0,
    val moveNameLength: Int = 13,
    val movePointers: Boolean = false,
    /** As [speciesStride] for the moves' names (expansion's gMovesInfo: 0x40 bytes, a name pointer first). */
    val moveStride: Int = 0,
    val moveNameAt: Int = 0,
    val battleMoves: Long = 0,
    val battleMovesStride: Int = 12,
    val powerAt: Int = 1,
    val typeAt: Int = 2,
    /** The move's type and power share the u16 at [typeAt]: type in bits 0-4, power in bits 7-15 (expansion's gMovesInfo). */
    val movePacked: Boolean = false,
    val items: Long = 0,
    val itemCount: Int = 0,
    val itemStride: Int = 44,
    /** Where in an item record its name is: the name itself ([itemNameLength] bytes) or, with [itemNamePointer], a pointer. */
    val itemNameAt: Int = 0,
    val itemNameLength: Int = 14,
    val itemNamePointer: Boolean = false,
    val typeChart: Long = 0,
    /** The places' table: [mapSectionCount] records of [mapSectionStride] bytes from section [mapSectionFirst] on, each
     * with its name (or a pointer to it, [mapSectionNamePointer]) at [mapSectionNameAt]. Emerald's / Ruby's
     * gRegionMapEntries is {x, y, w, h, name pointer}: stride 8, at 4; FireRed's names are a pointer each (stride 4, at 0,
     * from its first Kanto section 0x58). With a `[map]` the first four bytes are the section's box ([KitMap]). */
    val mapSections: Long = 0,
    val mapSectionCount: Int = 0,
    val mapSectionFirst: Int = 0,
    val mapSectionStride: Int = 8,
    val mapSectionNameAt: Int = 4,
    val mapSectionNamePointer: Boolean = true,
    val mapSectionNameLength: Int = 24,
    /** Types past the base game's, by id, as the app names types ("Fairy": its colours are keyed by them). */
    val typeNames: Map<Int, String> = emptyMap(),
    /** Its names are written in mixed case ("Bulbasaur"): shown as they are, not capitalised like the base game's. */
    val mixedCase: Boolean = false,
) {
    /** Whether it gives the places' names (and so, with a `[map]`, their boxes). */
    val hasMapSections: Boolean get() = mapSections != 0L && mapSectionCount > 0

    companion object {
        const val MAX_COUNT = 4096
        /** The type names a kit may give: the app's own (its colours and chart are keyed by them). */
        val TYPE_NAMES = setOf("Normal", "Fighting", "Flying", "Poison", "Ground", "Rock", "Bug", "Ghost", "Steel", "Fire",
            "Water", "Grass", "Electric", "Psychic", "Ice", "Dragon", "Dark", "Fairy")
        private val KEYS = setOf("species", "speciesCount", "speciesNameLength", "speciesPointers", "speciesStride", "speciesNameAt",
            "moveStride", "moveNameAt", "movePacked", "baseStats",
            "baseStatsStride", "typesAt", "genderAt", "growthAt", "moves", "moveCount", "moveNameLength", "movePointers",
            "battleMoves", "battleMovesStride", "powerAt", "typeAt", "items", "itemCount", "itemStride", "itemNameAt",
            "itemNameLength", "itemNamePointer", "typeChart", "mapSections", "mapSectionCount", "mapSectionFirst",
            "mapSectionStride", "mapSectionNameAt", "mapSectionNamePointer", "mapSectionNameLength", "typeNames", "mixedCase")

        internal fun read(t: KitTomlTable, path: String): KitNames {
            fun fail(k: String, what: String): Nothing = throw KitError("Line ${t.lines[k] ?: t.line}: `$path.$k` $what")
            t.entries.keys.firstOrNull { it !in KEYS }?.let { fail(it, "isn't something [names] has") }
            fun num(k: String): Long? = when (val v = t.entries[k]) {
                null -> null
                is KitValue.Num -> v.value
                else -> fail(k, "should be a number")
            }
            fun bool(k: String): Boolean = when (val v = t.entries[k]) {
                null -> false
                is KitValue.Bool -> v.value
                else -> fail(k, "should be true or false")
            }
            fun rom(k: String): Long = num(k)?.also { if (it != 0L && it !in 0x08000000L..0x09FFFFFFL) fail(k, "isn't in the ROM") } ?: 0
            fun count(k: String): Int = num(k)?.also { if (it !in 0..MAX_COUNT.toLong()) fail(k, "is 0 to $MAX_COUNT") }?.toInt() ?: 0
            fun size(k: String, def: Int, range: IntRange): Int =
                num(k)?.also { if (it !in range.first.toLong()..range.last.toLong()) fail(k, "is $range") }?.toInt() ?: def
            val typeNames = when (val v = t.entries["typeNames"]) {
                null -> emptyMap()
                is KitValue.Arr -> v.items.associate { p ->
                    val pair = (p as? KitValue.Arr)?.items ?: fail("typeNames", "should be [[id, 'Name'], ...]")
                    val id = (pair.getOrNull(0) as? KitValue.Num)?.value ?: fail("typeNames", "should be [[id, 'Name'], ...]")
                    val name = (pair.getOrNull(1) as? KitValue.Str)?.value ?: fail("typeNames", "should be [[id, 'Name'], ...]")
                    if (pair.size != 2) fail("typeNames", "should be [[id, 'Name'], ...]")
                    if (id !in 0L..63L) fail("typeNames", "ids are 0 to 63")
                    if (name !in TYPE_NAMES) fail("typeNames", "names one of the app's types (${TYPE_NAMES.joinToString()}), not $name")
                    id.toInt() to name
                }.also { if (it.size != v.items.size) fail("typeNames", "has an id twice") }
                else -> fail("typeNames", "should be [[id, 'Name'], ...]")
            }
            val n = KitNames(
                species = rom("species"), speciesCount = count("speciesCount"), speciesNameLength = size("speciesNameLength", 11, 4..32),
                speciesPointers = bool("speciesPointers"),
                speciesStride = size("speciesStride", 0, 0..1024), speciesNameAt = size("speciesNameAt", 0, 0..1020),
                baseStats = rom("baseStats"), baseStatsStride = size("baseStatsStride", 28, 8..1024),
                typesAt = size("typesAt", 6, 0..1022), genderAt = size("genderAt", -1, 0..1023), growthAt = size("growthAt", 19, 0..1023),
                moves = rom("moves"), moveCount = count("moveCount"), moveNameLength = size("moveNameLength", 13, 4..32),
                movePointers = bool("movePointers"),
                moveStride = size("moveStride", 0, 0..256), moveNameAt = size("moveNameAt", 0, 0..252), movePacked = bool("movePacked"),
                battleMoves = rom("battleMoves"), battleMovesStride = size("battleMovesStride", 12, 4..256),
                powerAt = size("powerAt", 1, 0..255), typeAt = size("typeAt", 2, 0..255),
                items = rom("items"), itemCount = count("itemCount"), itemStride = size("itemStride", 44, 4..256),
                itemNameAt = size("itemNameAt", 0, 0..252), itemNameLength = size("itemNameLength", 14, 4..32),
                itemNamePointer = bool("itemNamePointer"),
                typeChart = rom("typeChart"),
                mapSections = rom("mapSections"), mapSectionCount = count("mapSectionCount"),
                mapSectionFirst = size("mapSectionFirst", 0, 0..1023), mapSectionStride = size("mapSectionStride", 8, 4..64),
                mapSectionNameAt = size("mapSectionNameAt", 4, 0..60),
                mapSectionNamePointer = if ("mapSectionNamePointer" in t.entries) bool("mapSectionNamePointer") else true,
                mapSectionNameLength = size("mapSectionNameLength", 24, 4..32),
                typeNames = typeNames,
                mixedCase = bool("mixedCase"),
            )
            if (n.species != 0L && n.speciesCount == 0) fail("speciesCount", "is needed with species")
            if (n.moves != 0L && n.moveCount == 0) fail("moveCount", "is needed with moves")
            if (n.items != 0L && n.itemCount == 0) fail("itemCount", "is needed with items")
            if ((n.baseStats != 0L) && n.speciesCount == 0) fail("speciesCount", "is needed with baseStats")
            if ((n.battleMoves != 0L) && n.moveCount == 0) fail("moveCount", "is needed with battleMoves")
            if (n.mapSections != 0L && n.mapSectionCount == 0) fail("mapSectionCount", "is needed with mapSections")
            fun inRecord(k: String, at: Int, len: Int, stride: Int) { if (at + len > stride) fail(k, "is past the record's $stride bytes") }
            if (n.baseStats != 0L) {
                inRecord("typesAt", n.typesAt, 2, n.baseStatsStride)
                inRecord("growthAt", n.growthAt, 1, n.baseStatsStride)
                if (n.genderAt >= 0) inRecord("genderAt", n.genderAt, 1, n.baseStatsStride)
            }
            if (n.battleMoves != 0L) {
                inRecord("powerAt", n.powerAt, 1, n.battleMovesStride)
                inRecord("typeAt", n.typeAt, 1, n.battleMovesStride)
            }
            if (n.species != 0L && n.speciesStride > 0)
                inRecord("speciesNameAt", n.speciesNameAt, if (n.speciesPointers) 4 else n.speciesNameLength, n.speciesStride)
            if (n.moves != 0L && n.moveStride > 0)
                inRecord("moveNameAt", n.moveNameAt, if (n.movePointers) 4 else n.moveNameLength, n.moveStride)
            if (n.battleMoves != 0L && n.movePacked) inRecord("typeAt", n.typeAt, 2, n.battleMovesStride)
            if (n.items != 0L) inRecord("itemNameAt", n.itemNameAt, if (n.itemNamePointer) 4 else n.itemNameLength, n.itemStride)
            if (n.mapSections != 0L) {
                inRecord("mapSectionNameAt", n.mapSectionNameAt, if (n.mapSectionNamePointer) 4 else n.mapSectionNameLength, n.mapSectionStride)
                if (n.mapSectionFirst + n.mapSectionCount > 1024) fail("mapSectionCount", "goes past section 1023")
            }
            return n
        }
    }
}
