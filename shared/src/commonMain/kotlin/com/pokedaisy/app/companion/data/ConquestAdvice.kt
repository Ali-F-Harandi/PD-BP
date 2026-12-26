package com.pokedaisy.app.companion.data

/*
 * What a Pokemon Conquest player looks up elsewhere, worked out from the running game ([ConquestState], [ConquestTables]):
 * why a Pokemon isn't evolving, what a Warlord still needs to rise, who to link with the Pokemon out there this month.
 * Every rule is the game's own data; nothing here is a list of ours.
 */

/** [need] as it stands: [met] null = the game doesn't say until it happens; [now] = how far along a number is. */
data class ConquestCheck(val need: ConquestNeed, val met: Boolean?, val now: Int? = null)

/** Whether [m], with [w], could evolve by each of [needs]. */
fun conquestEvolutionChecks(needs: List<ConquestNeed>, m: ConquestMon, w: ConquestWarrior, t: ConquestTables): List<ConquestCheck> = needs.map { n ->
    fun atLeast(v: Int) = ConquestCheck(n, v >= n.value, v)
    when (n.kind) {
        ConquestCondition.HP -> atLeast(m.hp)
        ConquestCondition.ATTACK -> atLeast(m.attack)
        ConquestCondition.DEFENSE -> atLeast(m.defense)
        ConquestCondition.SPEED -> atLeast(m.speed)
        ConquestCondition.LINK -> atLeast(m.link)
        ConquestCondition.KINGDOM -> ConquestCheck(n, w.kingdom == n.value)
        ConquestCondition.GENDER -> ConquestCheck(n, t.warriors.getOrNull(w.id)?.woman == (n.value == Conquest.WOMAN))
        ConquestCondition.ITEM -> ConquestCheck(n, w.item == n.value)
        else -> ConquestCheck(n, null)
    }
}

/** What [w] still needs for the next rank: the link with one of its Pokemon first (as a LINK need), then the rest. */
fun conquestRankChecks(w: ConquestWarrior, s: ConquestState, t: ConquestTables): List<ConquestCheck> {
    val b = t.warriors.getOrNull(w.id)?.takeIf { it.rankUpTo >= 0 } ?: return emptyList()
    val link = w.mons.filter { it.species in b.rankUpSpecies }.maxOfOrNull { it.link } ?: 0
    val warlords = t.episodes.map { it.warrior }.toSet()
    val here = s.mine.filter { it.kingdom == w.kingdom && it.index != w.index }
    val rest = b.rankUpNeeds.map { n ->
        when (n.kind) {
            ConquestCondition.AFTER_EPISODE -> ConquestCheck(n, n.value in s.episodesDone)
            ConquestCondition.DURING_EPISODE -> ConquestCheck(n, n.value == s.episode)
            ConquestCondition.WARRIOR_AWAY -> ConquestCheck(n, s.mine.any { it.index == n.value && it.kingdom != w.kingdom })
            ConquestCondition.WARRIOR_HERE -> ConquestCheck(n, here.any { it.index == n.value })
            ConquestCondition.WOMEN_HERE -> here.count { it.index in warlords && t.warriors.getOrNull(it.id)?.woman == true }.let { ConquestCheck(n, it >= n.value, it) }
            ConquestCondition.GALLERY_POKEMON -> ConquestCheck(n, s.linked.size >= n.value, s.linked.size)
            ConquestCondition.GALLERY_WARRIORS -> ConquestCheck(n, s.gallery.size >= n.value, s.gallery.size)
            ConquestCondition.GALLERY_TYPE -> {
                val of = t.species.filter { it.type1 == n.value || it.type2 == n.value }
                ConquestCheck(n, of.all { it.id in s.linked }, of.count { it.id in s.linked })
            }
            else -> ConquestCheck(n, null)
        }
    }
    return listOf(ConquestCheck(ConquestNeed(ConquestCondition.LINK, b.rankUpLink), link >= b.rankUpLink, link)) + rest
}

/** A Pokemon out in one of the player's kingdoms this month, and the Warrior of theirs it links best with. */
data class ConquestChance(val species: Int, val site: Int, val kingdom: Int, val warrior: ConquestWarrior, val maxLink: Int) {
    /** The Warrior stands in that kingdom already. */
    val near: Boolean get() = warrior.kingdom == kingdom
}

/**
 * The links worth making now, the best first: each wild Pokemon in the player's own kingdoms (the only ones whose places
 * they can send Warriors to) with the army's best partner for it. Only where that beats what the Warrior has.
 */
fun conquestChances(s: ConquestState, t: ConquestTables): List<ConquestChance> =
    s.kingdoms.filter { it.army == s.army }.flatMap { k ->
        k.sites.filter { it.open }.flatMap { site ->
            site.wild.mapNotNull { sp ->
                s.mine.filter { w -> w.mons.none { it.species == sp } }
                    .maxWithOrNull(compareBy<ConquestWarrior> { t.maxLink(it.id, sp) }.thenBy { it.kingdom == k.id })
                    ?.let { w -> ConquestChance(sp, site.id, k.id, w, t.maxLink(w.id, sp)) }
            }
        }
    }.filter { c -> c.maxLink > (c.warrior.mons.maxOfOrNull { t.maxLink(c.warrior.id, it.species) } ?: 0) }
        .sortedWith(compareByDescending<ConquestChance> { it.maxLink }.thenByDescending { it.near }).distinctBy { it.species to it.kingdom }

/** Warriors with no army standing in the player's kingdoms: beat them well in a battle there and they may join. */
fun conquestRecruits(s: ConquestState): List<ConquestWarrior> {
    val mine = s.kingdoms.filter { it.army == s.army }
    val there = mine.flatMap { k -> k.sites.filter { it.open }.flatMap { it.warriors } }.toSet()
    return s.warriors.filter { it.role == ConquestRole.FREE && it.index in there }
}

/** Every species' best partners: story Warriors (a rank each), the most link first; perfect ones only unless there are few. */
fun conquestPartners(species: Int, s: ConquestState, t: ConquestTables): List<Pair<ConquestWarrior, Int>> =
    s.warriors.map { it to t.maxLink(it.id, species) }.filter { it.second > 0 }.sortedWith(compareByDescending<Pair<ConquestWarrior, Int>> { it.second }.thenByDescending { it.first.army == s.army })

/** Where [species] is this month: (kingdom, site), the player's own kingdoms first. */
fun conquestWildNow(species: Int, s: ConquestState): List<Pair<Int, Int>> =
    s.kingdoms.flatMap { k -> k.sites.filter { it.open && species in it.wild }.map { k.id to it.id } }
        .sortedByDescending { (k, _) -> s.kingdoms[k].army == s.army }

/** [s]'s story's goal in numbers: (done, wanted); null where it isn't a count. */
fun conquestGoal(s: ConquestState, t: ConquestTables): Pair<Int, Int>? = when (t.episodes.getOrNull(s.episode)?.goal) {
    0, 1, 5 -> s.kingdoms.count { it.inPlay && it.army == s.army } to s.kingdoms.count { it.inPlay }
    2 -> s.mine.flatMap { w -> w.mons.map { it.species } }.distinct().size to 100
    3 -> s.mine.size to 40
    else -> null
}
