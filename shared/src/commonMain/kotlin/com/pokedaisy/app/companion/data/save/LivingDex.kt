package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.speciesNamesNationalDex

/**
 * LIVING DEX: one of every kind, living in the player's saves or the Vault. Every species by region, with who has it
 * ([SaveCollection]'s Pokémon, the same count of kinds).
 */
class LivingDex(entries: List<SaveCollection.Entry>) {
    /** A region's part of the National Pokédex. */
    enum class Region(val from: Int, val to: Int) {
        KANTO(1, 151), JOHTO(152, 251), HOENN(252, 386), SINNOH(387, 493), UNOVA(494, 649),
        KALOS(650, 721), ALOLA(722, 809), GALAR(810, 905), PALDEA(906, 1025);

        val size: Int get() = to - from + 1
        val numbers: IntRange get() = from..to
    }

    private val owned: Map<Int, List<SaveCollection.Entry>> = entries.filter { it.national in 1..LAST && !it.isEgg && isThatKind(it) }
        .groupBy { it.national }.mapValues { (_, them) -> them.sortedWith(compareBy({ !it.isShiny }, { -it.level })) }

    /** The regions shown: as far as the player's games go, and a ROM hack's newer ones while one of theirs is here. */
    val regions: List<Region> = run {
        val games = entries.maxOfOrNull { generation(it) } ?: 3
        val last = maxOf(when (games) { 1 -> 151; 2 -> 251; 3 -> 386; 4 -> 493; 5 -> 649; else -> 721 }, owned.keys.maxOrNull() ?: 0)
        Region.entries.filter { it.from <= last }
    }

    /** Who [national] is, the one to show first: shiny ones, then the highest level. */
    fun of(national: Int): List<SaveCollection.Entry> = owned[national].orEmpty()

    /** How many kinds of [region] are here; [shiny]: shiny ones alone. */
    fun count(region: Region, shiny: Boolean = false): Int = region.numbers.count { n -> has(n, shiny) }
    fun has(national: Int, shiny: Boolean = false): Boolean = owned[national]?.let { !shiny || it.first().isShiny } == true
    val count: Int get() = owned.size
    val total: Int get() = regions.sumOf { it.size }

    companion object {
        const val LAST = 1025

        /** [national]'s English name, as the app's tables have it. */
        fun name(national: Int): String? = speciesNamesNationalDex[national]

        private fun generation(e: SaveCollection.Entry) = when (e) {
            is SaveCollection.Kept -> e.mon.generation
            is SaveCollection.Item -> when (e.mon) { is Gen6BoxMon -> if ((e.mon.game as? Gen6GameData)?.layout?.gen7 == true) 7 else 6; is Gen5BoxMon -> 5; is Gen4BoxMon -> 4; is GbBoxMon -> e.mon.gen; else -> 3 }
        }

        /** ROM hacks that put creatures of their own under the real ones' numbers: theirs count only by the name a number has. */
        private val OWN_CREATURES = setOf("clover", "elysium")

        private fun isThatKind(e: SaveCollection.Entry): Boolean {
            val (family, name) = when (e) {
                is SaveCollection.Kept -> e.mon.from.family.substringAfter(':', RETAIL) to e.mon.card.speciesName
                is SaveCollection.Item -> ((e.mon as? Gen3BoxMon)?.rules?.family ?: RETAIL) to e.mon.game.speciesName(e.mon.species).orEmpty()
            }
            return family !in OWN_CREATURES || letters(name) == letters(name(e.national).orEmpty())
        }

        private fun letters(s: String) = s.lowercase().replace('é', 'e').filter { it.isLetterOrDigit() || it == '♀' || it == '♂' }
    }
}
