package com.pokedaisy.app.companion.kits

/**
 * A kit's `[names]` table (docs/plans/game-kits.md): where the game keeps its own names and the data behind them, for a
 * game that added Pokémon, moves or items past its base game's (Hyper Emerald's 1,200 species). The kit holds only
 * these addresses; the names themselves are read from the player's ROM when the game starts (KitText.read), never
 * carried. Each table is the base game's shape: names of [speciesNameLength] / [moveNameLength] bytes, gBaseStats'
 * 28-byte entries (types, growth rate), gBattleMoves' 12-byte ones (power, type), gItems' records (a 14-byte name
 * first), gTypeEffectiveness' triples.
 */
data class KitNames(
    val species: Long = 0,
    val speciesCount: Int = 0,
    val speciesNameLength: Int = 11,
    val baseStats: Long = 0,
    val moves: Long = 0,
    val moveCount: Int = 0,
    val moveNameLength: Int = 13,
    val battleMoves: Long = 0,
    val items: Long = 0,
    val itemCount: Int = 0,
    val itemStride: Int = 44,
    val typeChart: Long = 0,
    /** Its names are written in mixed case ("Bulbasaur"): shown as they are, not capitalised like the base game's. */
    val mixedCase: Boolean = false,
) {
    companion object {
        const val MAX_COUNT = 4096
        private val KEYS = setOf("species", "speciesCount", "speciesNameLength", "baseStats", "moves", "moveCount",
            "moveNameLength", "battleMoves", "items", "itemCount", "itemStride", "typeChart", "mixedCase")

        internal fun read(t: KitTomlTable, path: String): KitNames {
            fun fail(k: String, what: String): Nothing = throw KitError("Line ${t.lines[k] ?: t.line}: `$path.$k` $what")
            t.entries.keys.firstOrNull { it !in KEYS }?.let { fail(it, "isn't something [names] has") }
            fun num(k: String): Long? = when (val v = t.entries[k]) {
                null -> null
                is KitValue.Num -> v.value
                else -> fail(k, "should be a number")
            }
            fun rom(k: String): Long = num(k)?.also { if (it != 0L && it !in 0x08000000L..0x09FFFFFFL) fail(k, "isn't in the ROM") } ?: 0
            fun count(k: String): Int = num(k)?.also { if (it !in 0..MAX_COUNT.toLong()) fail(k, "is 0 to $MAX_COUNT") }?.toInt() ?: 0
            fun size(k: String, def: Int, range: IntRange): Int =
                num(k)?.also { if (it !in range.first.toLong()..range.last.toLong()) fail(k, "is $range") }?.toInt() ?: def
            val n = KitNames(
                species = rom("species"), speciesCount = count("speciesCount"), speciesNameLength = size("speciesNameLength", 11, 4..32),
                baseStats = rom("baseStats"), moves = rom("moves"), moveCount = count("moveCount"),
                moveNameLength = size("moveNameLength", 13, 4..32), battleMoves = rom("battleMoves"),
                items = rom("items"), itemCount = count("itemCount"), itemStride = size("itemStride", 44, 16..64),
                typeChart = rom("typeChart"),
                mixedCase = when (val v = t.entries["mixedCase"]) {
                    null -> false
                    is KitValue.Bool -> v.value
                    else -> fail("mixedCase", "should be true or false")
                },
            )
            if (n.species != 0L && n.speciesCount == 0) fail("speciesCount", "is needed with species")
            if (n.moves != 0L && n.moveCount == 0) fail("moveCount", "is needed with moves")
            if (n.items != 0L && n.itemCount == 0) fail("itemCount", "is needed with items")
            if ((n.baseStats != 0L) && n.speciesCount == 0) fail("speciesCount", "is needed with baseStats")
            if ((n.battleMoves != 0L) && n.moveCount == 0) fail("moveCount", "is needed with battleMoves")
            return n
        }
    }
}
