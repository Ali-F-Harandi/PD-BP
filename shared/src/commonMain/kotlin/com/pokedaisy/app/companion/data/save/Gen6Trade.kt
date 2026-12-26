package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.i18n.tr

/**
 * Trading between two X / Y / Omega Ruby / Alpha Sapphire saves, the way their link trade does it: the received Pokémon
 * gets its new trainer ([Gen6SaveEditor.received]) and is registered in the Pokédex, and the trade evolutions the cart lists
 * happen (an Everstone stops one). X / Y don't have Omega Ruby / Alpha Sapphire's newer moves, items and forms, so a Pokémon
 * with one can't go there. Sun, Moon and the Ultra games' saves are read only. Nothing changes until every check has passed.
 */
object Gen6Trade : TradeRules {
    private val TradeSide.ed6: Gen6SaveEditor get() = editor as Gen6SaveEditor

    override fun blocker(mon: SaveMon, from: TradeSide, to: TradeSide): String? {
        if (mon.isEmpty) return null
        if (mon.isBadEgg) return tr("A Bad Egg can't be traded")
        val m = mon as Gen6BoxMon
        val g = to.ed6.game
        if (!g.hasItem(m.heldItem)) return tr("{0} doesn't have the item it holds", to.label)
        if ((m.moves + m.relearnMoves).any { it != 0 && g.basePp(it) == 0 }) return tr("{0} doesn't have one of its moves", to.label)
        if (g.speciesName(m.species) == null || !g.hasForm(m.species, m.form) || g.abilityName(m.ability).isBlank()) {
            return tr("{0} doesn't have this Pokémon's form", to.label)
        }
        return null
    }

    override fun linkBlocker(a: TradeSide, b: TradeSide): String? = when {
        !a.ed6.writable || !b.ed6.writable -> tr("This game's save can only be looked at")
        a.ed6.game.family != b.ed6.game.family -> tr("{0} and {1} can't link", a.label, b.label)
        else -> null
    }

    override fun partyBlocker(side: TradeSide, at: MonRef): String? {
        if (at !is MonRef.Party) return null
        val others = side.ed6.data.partyMons.withIndex().count { (i, p) -> i != at.index && !p.mon.isEgg && !p.mon.isBadEgg }
        return if (others == 0) tr("That's {0}'s last Pokémon that isn't an egg: it stays in the party", side.label) else null
    }

    override fun evolution(mon: SaveMon, to: TradeSide, partner: SaveMon?): TradeEvolution? = evolved(mon, to, partner)?.first

    private fun evolved(mon: SaveMon, to: TradeSide, partner: SaveMon?): Pair<TradeEvolution, Int>? {
        if (mon.isEmpty || mon.isBadEgg || mon.isEgg) return null
        return to.ed6.game.tradeEvolution(mon as Gen6BoxMon, partner?.takeIf { !it.isEmpty && !it.isEgg && !it.isBadEgg }?.species)
    }

    private fun check(mon: SaveMon, src: TradeSide, at: MonRef, dest: TradeSide) {
        linkBlocker(src, dest)?.let { throw TradeRefused(it) }
        blocker(mon, src, dest)?.let { throw TradeRefused(it) }
        partyBlocker(src, at)?.let { throw TradeRefused(it) }
    }

    override fun send(src: TradeSide, at: MonRef, dest: TradeSide, to: MonRef, evolve: Boolean) {
        val mon = src.ed6.monAt(at) ?: throw TradeRefused(tr("There's no Pokémon there"))
        when (to) {
            is MonRef.Pc -> if (!dest.ed6.data.mon(to.at).isEmpty) throw TradeRefused(tr("That slot isn't empty"))
            is MonRef.Party -> {
                val count = dest.ed6.data.partyCount
                if (to.index < count) throw TradeRefused(tr("That slot isn't empty"))
                if (count >= 6) throw TradeRefused(tr("{0}'s party is full", dest.label))
            }
        }
        check(mon, src, at, dest)
        val keep = (at as? MonRef.Party)?.let { src.ed6.partyRecord(it.index) }
        dest.ed6.putIncoming(to, arrive(mon, dest, evolve, partner = null), keep)
        src.ed6.takeOut(at)
    }

    override fun swap(a: TradeSide, atA: MonRef, b: TradeSide, atB: MonRef, evolveA: Boolean, evolveB: Boolean) {
        val monA = a.ed6.monAt(atA)
        val monB = b.ed6.monAt(atB)
        if (monA == null || monB == null) throw TradeRefused(tr("There's no Pokémon there"))
        check(monA, a, atA, b)
        check(monB, b, atB, a)
        val keepA = (atA as? MonRef.Party)?.let { a.ed6.partyRecord(it.index) }
        val keepB = (atB as? MonRef.Party)?.let { b.ed6.partyRecord(it.index) }
        val toB = arrive(monA, b, evolveA, partner = monB)
        val toA = arrive(monB, a, evolveB, partner = monA)
        b.ed6.putIncoming(atB, toB, keepA)
        a.ed6.putIncoming(atA, toA, keepB)
    }

    /** [mon]'s record as it lands in [to]; the evolved one keeps which of its species' abilities it has. */
    private fun arrive(mon: Gen6BoxMon, to: TradeSide, evolve: Boolean, partner: SaveMon?): ByteArray {
        val e = to.ed6
        val g = e.game
        var now = Gen6BoxMon.read(e.received(mon), 0, g)
        if (!now.isEgg) e.registerCaught(now)
        val (evo, form) = evolved(now, to, partner)?.takeIf { evolve } ?: return now.encode()
        val abilities = g.abilities(evo.into, form)
        val ability = if (now.hiddenAbility) g.hiddenAbility(evo.into, form).takeIf { it != 0 } ?: abilities[0]
            else abilities.getOrElse(now.abilityNum) { abilities[0] }
        now = Gen6BoxMon.read(now.withChanges(
            species = evo.into, form = form, heldItem = if (evo.item != 0) 0 else null, ability = ability,
            nickname = if (!now.nicknamed) g.speciesName(evo.into)?.takeIf { it.length <= Gen6BoxMon.NAME_MAX } else null,
        ), 0, g)
        e.registerCaught(now)
        return now.encode()
    }
}
