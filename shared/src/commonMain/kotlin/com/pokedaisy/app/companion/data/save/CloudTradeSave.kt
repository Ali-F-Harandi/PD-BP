package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.speciesNames
import com.pokedaisy.app.companion.i18n.tr

/**
 * One game opened for a trade between friends through the cloud, one side at a time: Gen 3 ([Gen3CloudTrade]'s rules)
 * or a DS game ([Gen4Trade] / [Gen5Trade]'s, with this device's cart for its own side). Each side knows only its own
 * game; the other's comes as [Facts] in the offer (its family, and what its rules need: its National Dex, FireRed /
 * LeafGreen's link with Hoenn, English or not, the highest item id it has). Games trade only within their generation,
 * as the link cable does, and a ROM hack only with its own kind.
 */
sealed class CloudTradeSave {
    abstract val editor: MonSaveEditor
    abstract val label: String
    abstract val facts: Facts

    /** What the other side's checks need of a game: functions/friends.js' cleanGame keeps these. */
    data class Facts(
        val family: String, val national: Boolean = true, val linkRs: Boolean = true, val english: Boolean = false, val maxItem: Int = 0,
    ) {
        /** 1 to 6: games trade only within theirs (1 and 2 through the Time Capsule). The Game Boy's and the 3DS' only in the Vault. */
        val generation: Int get() = when (family.substringBefore(':')) {
            "RBY" -> 1; "GSC" -> 2; "RS", "E", "FRLG" -> 3; "BW", "B2W2" -> 5; "XY", "ORAS" -> 6; else -> 4
        }
    }

    /** Its PC's Pokémon, box by box, with where each is. */
    abstract val pc: List<Pair<BoxSlot, SaveMon>>
    abstract fun record(at: BoxSlot): ByteArray
    abstract fun takeOut(at: BoxSlot)
    /** Whether the party or PC holds the Pokémon [record] is. */
    abstract fun holds(record: ByteArray): Boolean
    /** [record] into the first empty PC slot as a trade lands it; [partner]: the record this side sent for it. */
    abstract fun receive(record: ByteArray, partner: ByteArray?): BoxSlot
    /** What a trade with [partner] does after it (Ruby / Sapphire's National Dex). */
    open fun afterTrade(partner: Facts) {}
    /** Why [mon] (one of [pc]'s) can't go to a game of [to], or null. */
    abstract fun outgoingBlocker(mon: SaveMon, to: Facts): String?
    /** Why [record] from a game of [from] can't land here, or null; [name]: that game's, for the player (a family reads like "E:a-hack"). */
    abstract fun incomingBlocker(record: ByteArray, from: Facts, name: String = from.family): String?
    abstract fun nameOf(mon: SaveMon): String
    /** The species [record] becomes arriving here (traded for [partner]), or null. */
    abstract fun evolvesInto(record: ByteArray, partner: ByteArray?): Int?
    abstract fun speciesName(species: Int): String
    fun build(): ByteArray = editor.build()

    protected fun linkBlocker(to: Facts, name: String = to.family): String? = when {
        to.generation != facts.generation -> tr("{0} and {1} can't link", label, name)
        to.family.contains(':') || facts.family.contains(':') -> if (to.family != facts.family) tr("{0} and {1} can't link", label, name) else null
        else -> null
    }

    protected fun firstFree(): BoxSlot {
        val taken = pc.map { it.first }.toSet()
        val boxes = when (val e = editor) { is Gen4SaveEditor -> e.data.boxCount; is Gen5SaveEditor -> e.data.boxCount; is Gen3SaveEditor -> e.file.format.boxes; else -> Gen3SaveData.BOXES }
        return (0 until boxes * 30).map { BoxSlot(it / 30, it % 30) }.firstOrNull { it !in taken } ?: throw TradeRefused(tr("The PC is full"))
    }

    class Gen3(override val editor: Gen3SaveEditor, override val label: String, english: Boolean) : CloudTradeSave() {
        private val side = Gen3CloudTrade.sideOf(editor, label, english)
        override val facts = Facts(side.family, side.national, side.linkRs, side.english)
        override val pc get() = editor.data.boxes.flatMapIndexed { box, b -> b.mons.mapIndexedNotNull { slot, m -> if (m.isEmpty) null else BoxSlot(box, slot) to m } }
        override fun record(at: BoxSlot) = Gen3CloudTrade.record(editor, at)
        override fun takeOut(at: BoxSlot) = Gen3CloudTrade.takeOut(editor, at)
        override fun holds(record: ByteArray) = read(record).let { !it.isEmpty && Gen3CloudTrade.holds(editor, it) }
        override fun receive(record: ByteArray, partner: ByteArray?) = Gen3CloudTrade.receive(editor, record, Gen3CloudTrade.evolution(read(record), side))
        override fun afterTrade(partner: Facts) = Gen3CloudTrade.afterTrade(editor, partner.family)
        /** The other game as a side; a hack of this one's family reads with this side's rules (the same hack's). */
        private fun sideOf(f: Facts, name: String = f.family) = Gen3CloudTrade.Side(
            name, Gen3CloudTrade.formatOf(f.family.substringBefore(':')) ?: Gen3SaveFormat.EMERALD, f.national, f.linkRs, f.english,
            side.rules?.takeIf { f.family == side.family },
        )
        override fun outgoingBlocker(mon: SaveMon, to: Facts) = linkBlocker(to) ?: Gen3CloudTrade.blocker(mon as Gen3BoxMon, side, sideOf(to))
        override fun incomingBlocker(record: ByteArray, from: Facts, name: String) = linkBlocker(from, name) ?: Gen3CloudTrade.blocker(read(record), sideOf(from, name), side)
        override fun nameOf(mon: SaveMon) = (mon as Gen3BoxMon).nickname?.takeIf { it.isNotBlank() && !mon.isEgg } ?: if (mon.isEgg) "EGG" else speciesName(mon.species)
        override fun evolvesInto(record: ByteArray, partner: ByteArray?) = Gen3CloudTrade.evolution(read(record), side)?.into
        override fun speciesName(species: Int) = (side.rules?.speciesName(species) ?: speciesNames[species])?.uppercase() ?: "#$species"
        private fun read(record: ByteArray) = Gen3BoxMon.read(record, 0, editor.file.rules)
    }

    /** A Diamond / Pearl / Platinum / HeartGold / SoulSilver save, read with this device's cart ([Gen4SaveEditor.game]). */
    class Gen4(override val editor: Gen4SaveEditor, override val label: String) : CloudTradeSave() {
        private val game get() = editor.game
        override val facts = Facts(
            familyOf(game.layout) + (if (game.family == RETAIL) "" else ":${game.family}"),
            maxItem = (1..2000).lastOrNull { game.hasItem(it) } ?: 0,
        )
        private val side get() = TradeSide(label, editor, "")
        override val pc get() = (0 until editor.data.boxCount).flatMap { box ->
            (0 until 30).mapNotNull { slot -> editor.data.mon(BoxSlot(box, slot)).takeIf { !it.isEmpty }?.let { BoxSlot(box, slot) to it } }
        }
        override fun record(at: BoxSlot): ByteArray = (editor.monAt(MonRef.Pc(at)) ?: throw TradeRefused(tr("There's no Pokémon there"))).encode()
        override fun takeOut(at: BoxSlot) = editor.takeOut(MonRef.Pc(at))
        override fun holds(record: ByteArray): Boolean {
            val m = read(record)
            return !m.isEmpty && (pc.any { (_, p) -> p.sameAs(m) } || editor.data.partyMons.any { p -> p.mon.sameAs(m) })
        }
        override fun receive(record: ByteArray, partner: ByteArray?): BoxSlot {
            val m = read(record)
            if (m.isEmpty || m.isBadEgg) throw TradeRefused(tr("That Pokémon can't be read"))
            if (holds(record)) throw TradeRefused(tr("This save already has that Pokémon"))
            Gen4Trade.blocker(m, side, side)?.let { throw TradeRefused(it) }
            if (game.isMail(m.heldItem)) throw TradeRefused(tr("A Pokémon holding mail can't go in the PC"))
            val at = firstFree()
            editor.putIncoming(MonRef.Pc(at), Gen4Trade.arrive(m, side, evolve = true))
            return at
        }
        override fun outgoingBlocker(mon: SaveMon, to: Facts): String? {
            linkBlocker(to)?.let { return it }
            val m = mon as Gen4BoxMon
            if (m.isBadEgg) return tr("A Bad Egg can't be traded")
            if (m.species == PICHU && m.form == 1) return tr("This Pichu can't be traded")
            if (game.isMail(m.heldItem)) return tr("A Pokémon holding mail can't go in the PC")
            if (m.heldItem != 0 && to.maxItem in 1 until m.heldItem) return tr("{0} doesn't have the item it holds", to.family)
            if (to.family.substringBefore(':') == "DP" && m.form != 0 && m.species in setOf(ROTOM, SHAYMIN)) return tr("{0} doesn't have this form", to.family)
            return null
        }
        override fun incomingBlocker(record: ByteArray, from: Facts, name: String): String? {
            linkBlocker(from, name)?.let { return it }
            val m = read(record)
            return Gen4Trade.blocker(m, side, side) ?: if (game.isMail(m.heldItem)) tr("A Pokémon holding mail can't go in the PC") else null
        }
        override fun nameOf(mon: SaveMon) = if (mon.isEgg) "EGG" else ((mon as Gen4BoxMon).takeIf { it.nicknamed }?.nickname ?: speciesName(mon.species))
        override fun evolvesInto(record: ByteArray, partner: ByteArray?) = Gen4Trade.evolution(read(record), side)?.into
        override fun speciesName(species: Int) = game.speciesName(species)?.uppercase() ?: "#$species"
        private fun read(record: ByteArray) = Gen4BoxMon.read(record, 0, game)

        companion object {
            fun familyOf(layout: Gen4Layout) = when (layout) { Gen4Layout.DP -> "DP"; Gen4Layout.PLATINUM -> "PT"; else -> "HGSS" }
            private const val PICHU = 172
            private const val ROTOM = 479
            private const val SHAYMIN = 492
        }
    }

    /** A Black / White / Black 2 / White 2 save, read with this device's cart ([Gen5SaveEditor.game]). */
    class Gen5(override val editor: Gen5SaveEditor, override val label: String) : CloudTradeSave() {
        private val game get() = editor.game
        override val facts = Facts(
            (if (game.layout == Gen5Layout.B2W2) "B2W2" else "BW") + (if (game.family == RETAIL) "" else ":${game.family}"),
            maxItem = (1..2000).lastOrNull { game.hasItem(it) } ?: 0,
        )
        private val side get() = TradeSide(label, editor, "")
        override val pc get() = (0 until editor.data.boxCount).flatMap { box ->
            (0 until 30).mapNotNull { slot -> editor.data.mon(BoxSlot(box, slot)).takeIf { !it.isEmpty }?.let { BoxSlot(box, slot) to it } }
        }
        override fun record(at: BoxSlot): ByteArray = (editor.monAt(MonRef.Pc(at)) ?: throw TradeRefused(tr("There's no Pokémon there"))).encode()
        override fun takeOut(at: BoxSlot) = editor.takeOut(MonRef.Pc(at))
        override fun holds(record: ByteArray): Boolean {
            val m = read(record)
            return !m.isEmpty && (pc.any { (_, p) -> p.sameAs(m) } || editor.data.partyMons.any { p -> p.mon.sameAs(m) })
        }
        override fun receive(record: ByteArray, partner: ByteArray?): BoxSlot {
            val m = read(record)
            if (m.isEmpty || m.isBadEgg) throw TradeRefused(tr("That Pokémon can't be read"))
            if (holds(record)) throw TradeRefused(tr("This save already has that Pokémon"))
            Gen5Trade.blocker(m, side, side)?.let { throw TradeRefused(it) }
            if (game.isMail(m.heldItem)) throw TradeRefused(tr("A Pokémon holding mail can't go in the PC"))
            val at = firstFree()
            editor.putIncoming(MonRef.Pc(at), Gen5Trade.arrive(m, side, evolve = true, partner = partner?.let(::read)))
            return at
        }
        override fun outgoingBlocker(mon: SaveMon, to: Facts): String? {
            linkBlocker(to)?.let { return it }
            if (mon.isBadEgg) return tr("A Bad Egg can't be traded")
            if (game.isMail(mon.heldItem)) return tr("A Pokémon holding mail can't go in the PC")
            if (mon.heldItem != 0 && to.maxItem in 1 until mon.heldItem) return tr("{0} doesn't have the item it holds", to.family)
            return null
        }
        override fun incomingBlocker(record: ByteArray, from: Facts, name: String): String? {
            linkBlocker(from, name)?.let { return it }
            val m = read(record)
            return Gen5Trade.blocker(m, side, side) ?: if (game.isMail(m.heldItem)) tr("A Pokémon holding mail can't go in the PC") else null
        }
        override fun nameOf(mon: SaveMon) = if (mon.isEgg) "EGG" else ((mon as Gen5BoxMon).takeIf { it.nicknamed }?.nickname ?: speciesName(mon.species))
        override fun evolvesInto(record: ByteArray, partner: ByteArray?) = Gen5Trade.evolution(read(record), side, partner?.let(::read))?.into
        override fun speciesName(species: Int) = game.speciesName(species)?.uppercase() ?: "#$species"
        private fun read(record: ByteArray) = Gen5BoxMon.read(record, 0, game)
    }
}
