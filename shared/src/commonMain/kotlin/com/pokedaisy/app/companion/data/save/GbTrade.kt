package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.moveDataCrystal
import com.pokedaisy.app.companion.data.speciesNamesCrystal
import com.pokedaisy.app.companion.i18n.tr

/**
 * Trading between two Game Boy saves by the games' rules (pret's cable club and trade code): Red, Blue and Yellow with each other,
 * Gold, Silver and Crystal with each other, and one of each through the Time Capsule, which takes only Red's 151 with only their
 * moves and no Mail. The Pokédex registers what arrives (and what it evolves into), Gen 2 sets its friendship back to 70, and a
 * trade evolution happens on arrival: in the Time Capsule only one that needs no item. A Pokémon holding Mail takes its letter
 * along, into the other party (the PC takes none). Yellow's own Pikachu stays. Nothing changes until every check has passed.
 */
object GbTrade : TradeRules {
    private val TradeSide.gb: GbSaveEditor get() = editor as GbSaveEditor

    /** The last of Red's moves (STRUGGLE): the Time Capsule takes none past it. */
    private const val GEN1_LAST_MOVE = 165
    private const val GEN1_LAST_SPECIES = 151
    private const val BASE_FRIENDSHIP = 70
    private const val MAGNEMITE = 81
    private const val MAGNETON = 82
    private const val ELECTRIC = 0x17

    override fun linkBlocker(a: TradeSide, b: TradeSide): String? {
        for (side in listOf(a, b)) if (!side.gb.cableClubOpen) {
            return if (side.gb.game.gen == 1) tr("{0} can't trade yet: get the Pokédex first", side.label)
            else tr("{0} can't trade yet: bring Prof. Elm the egg first", side.label)
        }
        if (a.gb.game.gen == b.gb.game.gen) return null
        val gen2 = if (a.gb.game.gen == 2) a else b
        return if (gen2.gb.timeCapsuleOpen) null
        else tr("{0}'s Time Capsule isn't open: meet Bill in Ecruteak City, then come back the next day", gen2.label)
    }

    override fun blocker(mon: SaveMon, from: TradeSide, to: TradeSide): String? {
        if (mon.isEmpty) return null
        mon as GbBoxMon
        if (mon.isBadEgg) return tr("A glitch Pokémon can't be traded")
        linkBlocker(from, to)?.let { return it }
        if (from.gb.isWalkingPikachu(mon)) return tr("Your own Pikachu stays with you")
        if (from.gb.game.gen == 2 && to.gb.game.gen == 1) {
            if (mon.game.isMail(mon.heldItem)) return tr("Mail can't go through the Time Capsule: take it off in the game first")
            return capsuleBlocker(mon, to.label)
        }
        return null
    }

    /** Why a Gen 2 [mon] can't go back to a Gen 1 game, called [label]. */
    internal fun capsuleBlocker(mon: GbBoxMon, label: String): String? {
        if (mon.isEgg) return tr("Eggs can't go through the Time Capsule")
        if (mon.species > GEN1_LAST_SPECIES) return tr("{0} doesn't have {1}", label, nameOf(mon))
        return mon.moves.firstOrNull { it > GEN1_LAST_MOVE }?.let { tr("{0} doesn't have the move {1}", label, moveOf(mon, it)) }
    }

    // A Gen 2 one read with a Gen 1 cart (the Vault's) has names that cart doesn't know.
    private fun nameOf(mon: GbBoxMon) = (mon.game.speciesName(mon.species) ?: speciesNamesCrystal[mon.species])?.uppercase() ?: "#${mon.species}"
    private fun moveOf(mon: GbBoxMon, move: Int) = (mon.game.moveName(move) ?: moveDataCrystal[move]?.name)?.uppercase() ?: "#$move"

    /** CheckAnyOtherAliveMonsForTrade: another one that can battle stays in the party. */
    override fun partyBlocker(side: TradeSide, at: MonRef): String? {
        if (at !is MonRef.Party) return null
        val others = side.gb.data.partyMons.withIndex().count { (i, p) -> i != at.index && !p.mon.isEgg && !p.mon.isBadEgg && (p.mon as GbBoxMon).hp > 0 }
        return if (others == 0) tr("That's {0}'s last Pokémon able to battle: it stays in the party", side.label) else null
    }

    override fun evolution(mon: SaveMon, to: TradeSide, partner: SaveMon?): TradeEvolution? {
        if (mon.isEmpty || mon.isBadEgg || mon.isEgg) return null
        val game = to.gb.game
        val timeCapsule = (mon as GbBoxMon).gen != game.gen
        if (timeCapsule && game.gen == 1 && mon.species > GEN1_LAST_SPECIES) return null
        val item = if (timeCapsule) 0 else mon.heldItem
        return game.tradeEvolution(mon.species, item, timeCapsule)
    }

    private fun mailBlocker(mon: GbBoxMon, to: MonRef): String? =
        if (to is MonRef.Pc && mon.game.isMail(mon.heldItem)) tr("A Pokémon holding mail can't go in the PC") else null

    override fun send(src: TradeSide, at: MonRef, dest: TradeSide, to: MonRef, evolve: Boolean) {
        val mon = src.gb.monAt(at) ?: throw TradeRefused(tr("There's no Pokémon there"))
        if (dest.gb.monAt(to) != null) throw TradeRefused(tr("That slot isn't empty"))
        if (to is MonRef.Party && dest.gb.data.partyCount >= GbLayout.PARTY_SLOTS) throw TradeRefused(tr("{0}'s party is full", dest.label))
        blocker(mon, src, dest)?.let { throw TradeRefused(it) }
        partyBlocker(src, at)?.let { throw TradeRefused(it) }
        mailBlocker(mon, to)?.let { throw TradeRefused(it) }
        dest.gb.putIncoming(to, arrive(mon, dest, evolve))
        src.gb.takeOut(at)
    }

    override fun swap(a: TradeSide, atA: MonRef, b: TradeSide, atB: MonRef, evolveA: Boolean, evolveB: Boolean) {
        val monA = a.gb.monAt(atA)
        val monB = b.gb.monAt(atB)
        if (monA == null || monB == null) throw TradeRefused(tr("There's no Pokémon there"))
        blocker(monA, a, b)?.let { throw TradeRefused(it) }
        blocker(monB, b, a)?.let { throw TradeRefused(it) }
        partyBlocker(a, atA)?.let { throw TradeRefused(it) }
        partyBlocker(b, atB)?.let { throw TradeRefused(it) }
        mailBlocker(monA, atB)?.let { throw TradeRefused(it) }
        mailBlocker(monB, atA)?.let { throw TradeRefused(it) }
        val toB = arrive(monA, b, evolveA)
        val toA = arrive(monB, a, evolveB)
        b.gb.putIncoming(atB, toB)
        a.gb.putIncoming(atA, toA)
    }

    /** [mon] in [game]'s own record, as a trade hands it over. */
    internal fun received(mon: GbBoxMon, game: GbGameData): GbBoxMon = when {
        mon.gen == game.gen -> {
            val struct = mon.struct.copyOf()
            if (game.gen == 2 && !mon.isEgg) struct[27] = BASE_FRIENDSHIP.toByte()
            GbBoxMon(game, struct, mon.ot, mon.nick, mon.listed, mon.mail)
        }
        game.gen == 1 -> toGen1(mon, game)
        else -> toGen2(mon, game)
    }

    /** [mon] as it lands in [to]: in that game's own record, registered in its Pokédex, then evolved if it trade-evolves. */
    internal fun arrive(mon: GbBoxMon, to: TradeSide, evolve: Boolean): GbBoxMon {
        val game = to.gb.game
        val evo = evolution(mon, to)?.takeIf { evolve }
        var here = received(mon, game)
        to.gb.registerCaught(here)
        if (evo == null) return here
        // EvolvePokemon: its new species' name unless it was nicknamed, the item it needed used up, a move its new form learns at
        // this very level, when there's room for one.
        val plain = !here.nicknamed
        here = here.with(
            species = evo.into, heldItem = if (evo.item != 0) 0 else null,
            nick = if (plain) game.speciesName(evo.into)?.let { game.names.encode(it) } else null,
        )
        for (move in game.movesAt(evo.into, here.level)) {
            val free = here.moves.indexOf(0)
            if (free < 0 || move in here.moves) continue
            here = here.with(moves = here.moves.also { it[free] = move }, pp = here.rawPp().also { it[free] = game.basePp(move) })
        }
        to.gb.registerCaught(here)
        return here
    }

    /**
     * Link_PrepPartyData_Gen1: Gen 1's record of a Gen 2 Pokémon. Its held item goes along in the catch rate's byte, its Special
     * is worked out from Gen 1's base; friendship, Pokérus and where it was caught stay behind.
     */
    internal fun toGen1(mon: GbBoxMon, game: GbGameData): GbBoxMon {
        val g2 = mon.struct
        val out = ByteArray(GbLayout.GEN1.partyMon)
        out[0] = GbGameData.internalOf(mon.species).toByte()
        g2.copyInto(out, 1, 34, 36)
        out[3] = g2[31]
        out[4] = g2[32]
        val types = if (mon.species == MAGNEMITE || mon.species == MAGNETON) intArrayOf(ELECTRIC, ELECTRIC) else game.types[mon.species]
        out[5] = types[0].toByte()
        out[6] = types[1].toByte()
        g2.copyInto(out, 7, 1, 27)
        out[33] = g2[31]
        g2.copyInto(out, 34, 36, 44)
        be16(out, 42, game.stats(mon.species, u8(g2, 31), mon.ivs, mon.evs, 0)[4])
        return GbBoxMon(game, out, mon.ot, mon.nick, u8(out, 0))
    }

    /** Link_ConvertPartyStruct1to2: the other way. The catch rate's byte becomes the item it holds ([CATCH_RATE_ITEMS]). */
    internal fun toGen2(mon: GbBoxMon, game: GbGameData): GbBoxMon {
        val g1 = mon.struct
        val out = ByteArray(GbLayout.CRYSTAL.partyMon)
        out[0] = mon.species.toByte()
        g1.copyInto(out, 1, 7, 33)
        out[1] = u8(g1, 7).let { CATCH_RATE_ITEMS[it] ?: it }.toByte()
        out[27] = BASE_FRIENDSHIP.toByte()
        out[31] = g1[33]
        out[32] = g1[4]
        g1.copyInto(out, 34, 1, 3)
        g1.copyInto(out, 36, 34, 42)
        val stats = game.stats(mon.species, u8(g1, 33), mon.ivs, mon.evs, 0)
        be16(out, 44, stats[4])
        be16(out, 46, stats[5])
        return GbBoxMon(game, out, mon.ot, mon.nick, u8(out, 0))
    }

    private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
    private fun be16(b: ByteArray, o: Int, v: Int) { b[o] = (v shr 8).toByte(); b[o + 1] = v.toByte() }

    /** TimeCapsule_CatchRateItems: the catch rates that aren't an item in Gen 2, and what the game gives instead. */
    private const val BERRY = 0xAD
    private val CATCH_RATE_ITEMS = mapOf(
        0x19 to 0x92, 0x2D to 0x53, 0x32 to 0xAE, 0x5A to BERRY, 0x64 to BERRY, 0x78 to BERRY, 0x87 to BERRY,
        0xBE to BERRY, 0xC3 to BERRY, 0xDC to BERRY, 0xFA to BERRY, 0xFF to BERRY,
    )
}
