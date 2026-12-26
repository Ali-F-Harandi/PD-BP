package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.i18n.tr

/** Where every Pokémon goes when the Vault, or one of its boxes, is put in order. Nothing moves until [VaultDesk.sort]. */
object VaultSort {
    enum class Order { NUMBER, LEVEL, GAME,
        /** One of each kind at its National number's own place, with the places of the ones missing left empty; the rest in the boxes after. */
        LIVING_DEX,
    }

    /** [moves]: from where to where, only those that move. A living dex: [placed] kinds in its first [boxes] boxes, [gaps] missing, [spare] after them. */
    class Plan(val moves: Map<BoxSlot, BoxSlot>, val placed: Int, val boxes: Int = 0, val gaps: Int = 0, val spare: Int = 0)

    /** [box]: that box alone (not a living dex, which takes them all). */
    fun plan(book: VaultBook, order: Order, box: Int? = null): Plan {
        val mons = SaveCollection.kept(book).filter { box == null || order == Order.LIVING_DEX || it.at.box == box }
        if (order == Order.LIVING_DEX) return livingDex(mons)
        val sorted = mons.sortedWith(when (order) {
            Order.LEVEL -> compareBy({ it.isEgg }, { -it.level }, { number(it) })
            Order.GAME -> compareBy({ it.mon.source.title }, { it.mon.source.home }, { it.isEgg }, { number(it) }, { -it.level })
            else -> byNumber
        })
        return Plan(moves(sorted.mapIndexed { i, k -> k to at(i + (box ?: 0) * VaultBook.BOX_SIZE) }), sorted.size)
    }

    private fun livingDex(mons: List<SaveCollection.Kept>): Plan {
        // A hack's own creature under a real number isn't that kind: it goes with the rest.
        val dex = LivingDex(mons)
        val first = dex.regions.flatMap { it.numbers }.mapNotNull { n -> dex.of(n).firstOrNull()?.let { n to (it as SaveCollection.Kept) } }
        val chosen = first.map { it.second }.toSet()
        val last = dex.regions.last().to
        val boxes = (last + VaultBook.BOX_SIZE - 1) / VaultBook.BOX_SIZE
        val rest = mons.filter { it !in chosen }.sortedWith(byNumber)
        if (boxes * VaultBook.BOX_SIZE + rest.size > VaultBook.MAX_BOXES * VaultBook.BOX_SIZE) throw SaveEditRefused(tr("There isn't room for the gaps: the Vault is too full"))
        val places = first.map { (n, k) -> k to at(n - 1) } + rest.mapIndexed { i, k -> k to at(boxes * VaultBook.BOX_SIZE + i) }
        return Plan(moves(places), first.size, boxes, last - first.size, rest.size)
    }

    private val byNumber = compareBy<SaveCollection.Kept>({ it.isEgg }, { number(it) }, { -it.level })
    /** One with no National number after those that have one. */
    private fun number(k: SaveCollection.Kept) = if (k.national == 0) Int.MAX_VALUE else k.national
    private fun at(place: Int) = BoxSlot(place / VaultBook.BOX_SIZE, place % VaultBook.BOX_SIZE)
    private fun moves(places: List<Pair<SaveCollection.Kept, BoxSlot>>) = places.filter { (k, to) -> k.at != to }.associate { (k, to) -> k.at to to }
}
