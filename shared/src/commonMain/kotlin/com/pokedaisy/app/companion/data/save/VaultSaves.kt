package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.i18n.tr

/** A save the Vault takes from and gives to that no trade between friends opens: a trade's own steps are never asked of it. */
sealed class VaultOnlySave : CloudTradeSave() {
    override fun receive(record: ByteArray, partner: ByteArray?): BoxSlot = throw TradeRefused(noTrade())
    override fun outgoingBlocker(mon: SaveMon, to: Facts): String? = noTrade()
    override fun evolvesInto(record: ByteArray, partner: ByteArray?): Int? = null
    override fun speciesName(species: Int): String = editor.data.game.speciesName(species)?.uppercase() ?: "#$species"
    override fun nameOf(mon: SaveMon): String = if (mon.isEgg) "EGG" else mon.nickname ?: speciesName(mon.species)
    private fun noTrade() = tr("This game's Pokémon can't be sent to a friend")

    protected val everyMon: Sequence<SaveMon> get() = editor.data.let { d ->
        d.partyMons.asSequence().map { it.mon } + (0 until d.boxCount).asSequence().flatMap { d.boxMons(it) }
    }
}

/**
 * A Game Boy save. Its [facts] are what a link asks of it: [Facts.national] = its Cable Club trades already, [Facts.linkRs] =
 * its Time Capsule is open (Gen 1 has no say in that).
 */
class GameBoyVaultSave(override val editor: GbSaveEditor, override val label: String) : VaultOnlySave() {
    override val facts = Facts(if (editor.game.gen == 1) "RBY" else "GSC", national = editor.cableClubOpen, linkRs = editor.timeCapsuleOpen)
    override val pc get() = editor.data.let { d ->
        (0 until d.boxCount).flatMap { box -> (0 until d.boxCountOf(box)).map { slot -> BoxSlot(box, slot).let { it to d.mon(it) } } }
    }
    override fun record(at: BoxSlot): ByteArray = (editor.monAt(MonRef.Pc(at)) ?: throw TradeRefused(tr("There's no Pokémon there"))).encode()
    override fun takeOut(at: BoxSlot) = editor.takeOut(MonRef.Pc(at))
    override fun holds(record: ByteArray): Boolean = VaultCard.of(GbBoxMon.read(record, editor.game)).let { card -> everyMon.any(card::isSame) }

    override fun incomingBlocker(record: ByteArray, from: Facts, name: String): String? {
        if (from.generation > 2) return tr("{0} and {1} can't link", label, name)
        closed(from.generation, from.national, name)?.let { return it }
        closed(facts.generation, facts.national, label)?.let { return it }
        if (from.generation == facts.generation) return null
        val (gen2, title) = if (from.generation == 2) from to name else facts to label
        if (!gen2.linkRs) return tr("{0}'s Time Capsule isn't open: meet Bill in Ecruteak City, then come back the next day", title)
        return if (facts.generation == 1) GbTrade.capsuleBlocker(GbBoxMon.read(record, editor.game), label) else null
    }

    private fun closed(generation: Int, open: Boolean, name: String): String? = when {
        open -> null
        generation == 1 -> tr("{0} can't trade yet: get the Pokédex first", name)
        else -> tr("{0} can't trade yet: bring Prof. Elm the egg first", name)
    }
}

/** An X / Y / Omega Ruby / Alpha Sapphire save. */
class Gen6VaultSave(override val editor: Gen6SaveEditor, override val label: String) : VaultOnlySave() {
    private val game get() = editor.game
    override val facts = Facts(
        (if (game.layout == Gen6Layout.XY) "XY" else "ORAS") + (if (game.family == RETAIL) "" else ":${game.family}"),
        maxItem = (game.itemCount - 1 downTo 1).firstOrNull { game.hasItem(it) } ?: 0,
    )
    private val side get() = TradeSide(label, editor, "")
    override val pc get() = editor.data.let { d ->
        (0 until d.boxCount).flatMap { box -> (0 until Gen6Layout.BOX_SLOTS).map { slot -> BoxSlot(box, slot).let { it to d.mon(it) } } }.filter { !it.second.isEmpty }
    }
    override fun record(at: BoxSlot): ByteArray = (editor.monAt(MonRef.Pc(at)) ?: throw TradeRefused(tr("There's no Pokémon there"))).encode()
    override fun takeOut(at: BoxSlot) = editor.takeOut(MonRef.Pc(at))
    override fun holds(record: ByteArray): Boolean = Gen6BoxMon.read(record, 0, game).let { m -> !m.isEmpty && everyMon.any { !it.isEmpty && it.sameAs(m) } }
    override fun incomingBlocker(record: ByteArray, from: Facts, name: String): String? =
        linkBlocker(from, name) ?: Gen6Trade.blocker(Gen6BoxMon.read(record, 0, game), side, side)
}
