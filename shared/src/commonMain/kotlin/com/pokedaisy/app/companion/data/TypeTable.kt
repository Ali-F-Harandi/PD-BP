package com.pokedaisy.app.companion.data

/** The official games' three type charts, for a game whose own the companion doesn't have. */
enum class StandardChart(val label: String) {
    /** X / Y's and every game's since: Fairy, and Steel no longer resists Ghost and Dark. */
    GEN6("GEN 6+"),
    GEN2("GEN 2-5"),
    GEN1("GEN 1"),
}

/** One type of a [TypeTable]: its [id] in the chart and its [name] (the tables' own, [typeLabel] for the screen). */
data class ChartType(val id: Int, val name: String)

/**
 * A whole type chart for the TYPES tab: the running game's own ([own]), else one of the official ones ([StandardChart]).
 * [types]: the ones worth listing, in the chart's order.
 */
class TypeTable(names: Map<Int, String>, private val chart: Map<Int, Int>, private val reverse: Int, val own: Boolean) {
    val types: List<ChartType> = run {
        val paired = HashSet<Int>()
        for (k in chart.keys) { paired += k / 100; paired += k % 100 }
        names.entries.sortedBy { it.key }
            .filter { (id, name) -> name.uppercase().let { n -> n !in NOT_TYPES && (n != "BIRD" || id in paired) } }
            // Two types under one name (PureRGB's second GROUND, one move's): the first is the real one.
            .distinctBy { it.value }
            .map { ChartType(it.key, it.value) }
    }

    /** What each type does to a Pokémon of [a] and (or not) [b]; 1x is left out. The hardest hits come first. */
    fun against(a: ChartType, b: ChartType?): TypeMatchups {
        val hits = types.map { atk -> matchup(atk, typeMultiplierPct(chart, reverse, atk.id, a.id, b?.id ?: TYPE_NONE)) }
        return TypeMatchups(
            weaknesses = hits.filter { it.pct > 100 }.sortedByDescending { it.pct },
            resistances = hits.filter { it.pct in 1..99 }.sortedBy { it.pct },
            immunities = hits.filter { it.pct == 0 },
        )
    }

    /** What a move of [atk] does to each single type, in the same shape: super effective, not very effective, no effect. */
    fun from(atk: ChartType): TypeMatchups {
        val hits = types.map { def -> matchup(def, typeMultiplierPct(chart, reverse, atk.id, def.id, TYPE_NONE)) }
        return TypeMatchups(hits.filter { it.pct > 100 }, hits.filter { it.pct in 1..99 }, hits.filter { it.pct == 0 })
    }

    private fun matchup(t: ChartType, pct: Int) = TypeMatchup(t.name, formatMultiplier(pct), pct)

    companion object {
        /** Names in the games' tables that no Pokémon has. Gen 1's BIRD too, where its chart has nothing for it. */
        private val NOT_TYPES = setOf("???", "NONE", "TYPELESS")

        fun of(standard: StandardChart): TypeTable = when (standard) {
            StandardChart.GEN6 -> TypeTable(typeNamesHns, typeEffectivenessHns, TYPE_NONE, own = false)
            StandardChart.GEN2 -> TypeTable(typeNames, typeEffectiveness, TYPE_NONE, own = false)
            StandardChart.GEN1 -> TypeTable(typeNamesYellow, typeEffectivenessYellow, TYPE_NONE, own = false)
        }

        /** The running game's own chart, or null where the companion doesn't have it: an unsupported ROM ([unsupported]),
         * a game with no chart mapped, or a 3DS / PC game that hasn't sent its own yet. */
        fun ofGame(unsupported: Boolean): TypeTable? {
            if (unsupported || activeGame.isN3ds && OwnTypeChart.names.isEmpty()) return null
            val names = activeTypeNames
            val chart = activeTypeEffectiveness
            return if (names.isEmpty() || chart.isEmpty()) null else TypeTable(names, chart, activeReverseType, own = true)
        }
    }
}
