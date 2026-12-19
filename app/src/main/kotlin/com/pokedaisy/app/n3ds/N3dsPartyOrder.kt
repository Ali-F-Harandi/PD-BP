package com.pokedaisy.app.n3ds

/**
 * The order of a 3DS battle's party screen, which the battle's own list doesn't keep ([Gen6Reader.playerList]): the one out
 * first, and a switch trades the two places (the one sent out takes the first, the one called back its place), as the DS
 * games' battles do. Followed from the battler that's out, read by the session ten times a second; a battle first seen
 * with another one out (a state loaded mid-battle) starts from the list with that one moved first. Omega Ruby headless,
 * 2026-12-15: a switch to the second Pokémon put it first on the party screen and the first one second (X the same). In a
 * double battle the first two places are the two out.
 */
class N3dsPartyOrder {
    /** The battle's Pokémon objects in the party screen's order; empty out of a battle. */
    @Volatile var order: List<Int> = emptyList()
        private set
    /** The objects that are out as last read. */
    @Volatile var out: List<Int> = emptyList()
        private set

    fun reset() { order = emptyList(); out = emptyList() }

    /** [list] is the battle's party ([Gen6Reader.playerList]), [now] the ones out, in their places. */
    fun update(list: List<Int>, now: List<Int>) {
        if (now.isEmpty() || now.any { it !in list }) return
        val next = (if (order.size == list.size && order.toSet() == list.toSet()) order else list).toMutableList()
        // The places past the ones out never trade with each other: putting each one out in its place is every switch.
        now.forEachIndexed { i, obj -> java.util.Collections.swap(next, i, next.indexOf(obj)) }
        order = next
        out = now
    }

    /** Where [obj] sits on the party screen (0 = the one out), -1 if it isn't there. */
    fun slotOf(obj: Int): Int = order.indexOf(obj)
}
