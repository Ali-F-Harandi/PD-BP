package com.pokedaisy.app.cloud

import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.CloudTradeSave
import com.pokedaisy.app.companion.data.save.Gen3BoxMon
import com.pokedaisy.app.companion.data.save.Gen3CloudTrade
import com.pokedaisy.app.companion.data.save.Gen3SaveFormat
import com.pokedaisy.app.companion.data.save.Gen3Species
import com.pokedaisy.app.companion.data.save.Gen4SaveEditor
import com.pokedaisy.app.companion.data.save.Gen4SaveFile
import com.pokedaisy.app.companion.data.save.Gen5SaveEditor
import com.pokedaisy.app.companion.data.save.Gen5SaveFile
import com.pokedaisy.app.companion.data.save.SaveMon
import com.pokedaisy.app.companion.data.save.TradeRefused
import com.pokedaisy.app.companion.data.speciesTypeData
import com.pokedaisy.app.companion.i18n.tr
import okio.Path.Companion.toOkioPath
import java.io.File

/**
 * A trade between friends, the steps this device takes (the website's `src/lib/cloud/trades.js` is the Gen 3 side of it
 * in JavaScript; functions/friends.js has the server's side of each): each step writes only this account's own save in
 * the cloud (its newest version, as a new one: a device that synced a newer save meanwhile makes it refuse), and a step
 * that didn't finish is settled by looking at the save: the Pokémon is there or it isn't. Gen 3 games trade by their own
 * rules ([Gen3CloudTrade]); DS games by theirs, read with this device's cart ([cartOf]: the ROM with the head's key),
 * which the website never has. Blocking: the cloud's worker.
 */
class CloudTrades(private val api: CloudApi, private val cartOf: (String) -> File? = { null }) {
    /** One of the account's games opened for a trade: its head and its newest save, ready to edit. */
    class Opened(val head: CloudHead, val save: CloudTradeSave) {
        val pc: List<Pair<BoxSlot, SaveMon>> get() = save.pc
    }

    /** [gameKey]'s head as the cloud has it now. */
    fun head(gameKey: String): CloudHead = api.head(gameKey) ?: throw TradeRefused(tr("That game isn't in your cloud any more"))

    fun open(head: CloudHead): Opened {
        val bytes = api.download(head.gameKey, head.versionId)
        val unreadable = { TradeRefused(tr("{0}'s save can't be read here, so it can't trade", head.title)) }
        val label = head.title.uppercase()
        val save = if (head.platform == "nds") {
            val cart = cartOf(head.gameKey) ?: throw TradeRefused(tr("{0} isn't on this device: trade it from a device that has it", head.title))
            when (val g4 = Gen4SaveFile.parse(bytes)) {
                is Gen4SaveFile.Parsed.Ok -> {
                    val game = runCatching { NdsArt.readSaveTables(cart.toOkioPath()) }.getOrNull()?.takeIf { it.layout == g4.save.layout } ?: throw unreadable()
                    CloudTradeSave.Gen4(Gen4SaveEditor(g4.save, game), label)
                }
                is Gen4SaveFile.Parsed.Failed -> when (val g5 = Gen5SaveFile.parse(bytes)) {
                    is Gen5SaveFile.Parsed.Ok -> {
                        val game = runCatching { NdsArt.readGen5SaveTables(cart.toOkioPath()) }.getOrNull()?.takeIf { it.layout == g5.save.layout } ?: throw unreadable()
                        CloudTradeSave.Gen5(Gen5SaveEditor(g5.save, game), label)
                    }
                    is Gen5SaveFile.Parsed.Failed -> throw unreadable()
                }
            }
        } else if (com.pokedaisy.app.GameTitles.isRetail(head.gameKey)) {
            val editor = Gen3CloudTrade.open(bytes) ?: throw unreadable()
            CloudTradeSave.Gen3(editor, label, Gen3CloudTrade.englishRetail(head.title))
        } else {
            // A ROM hack (or a randomized cart): its layout and rules from this device's copy of it, as the save editor reads it.
            val cart = cartOf(head.gameKey) ?: throw TradeRefused(tr("{0} isn't on this device: trade it from a device that has it", head.title))
            val format = runCatching { com.pokedaisy.app.SaveFileEdits.formatFor(cart) }.getOrNull() ?: throw unreadable()
            val rules = com.pokedaisy.app.SaveFileEdits.rulesFor(cart, format)
            val editor = Gen3CloudTrade.openHack(bytes, format, rules) ?: throw unreadable()
            CloudTradeSave.Gen3(editor, label, Gen3CloudTrade.englishRetail(head.title))
        }
        return Opened(head, save)
    }

    /** [o]'s edit as its game's next save in the cloud, over the head it was read from. */
    fun save(o: Opened) {
        val bytes = o.save.build()
        val code = when ((o.save as? CloudTradeSave.Gen3)?.editor?.file?.format) {
            Gen3SaveFormat.FIRERED_LEAFGREEN -> "BPRE"; Gen3SaveFormat.RUBY_SAPPHIRE -> "AXVE"; Gen3SaveFormat.EMERALD -> "BPEE"; else -> null
        }
        val facts = SaveFacts.read(bytes, code, retail = true)
        api.push(o.head.gameKey, SaveUpload(bytes, facts.sha1, o.head.platform, o.head.title, facts.summary ?: o.head.summary, VersionKind.EDITED), o.head)
    }

    fun gameOf(o: Opened): TradeGame = o.save.facts.let {
        TradeGame(o.head.gameKey, o.head.title, it.family, it.national, it.linkRs, it.english, it.maxItem)
    }

    /** OFFER: the PC Pokémon at [at] of [o] to friend [to]; it leaves the save at once and the cloud holds it. */
    fun sendOffer(to: String, o: Opened, at: BoxSlot): String {
        val mon = o.pc.firstOrNull { it.first == at }?.second ?: throw TradeRefused(tr("There's no Pokémon there"))
        val record = o.save.record(at)
        val id = api.tradeOffer(to, record, monOf(o.save, mon), gameOf(o))
        try {
            o.save.takeOut(at)
            save(o)
        } catch (e: Exception) {
            runCatching { api.tradeStep(id, "returning"); api.tradeStep(id, "closed") }
            throw e
        }
        api.tradeStep(id, "offered")
        return id
    }

    /** TAKE IT BACK: the offered Pokémon back into [o] (its own game), unless it's there already. */
    fun takeBack(t: CloudTrade, o: Opened) {
        if (t.state != "returning") api.tradeStep(t.id, "returning")
        val record = t.offer.record ?: throw TradeRefused(tr("That Pokémon can't be read"))
        if (!o.save.holds(record)) {
            o.save.receive(record, null)
            save(o)
        }
        api.tradeStep(t.id, "closed")
    }

    /** ANSWER: the friend's Pokémon at PC [at] of [o] for the offer (both ways checked first: [incomingBlocker]). */
    fun accept(t: CloudTrade, o: Opened, at: BoxSlot) {
        val offered = t.offer.record ?: throw TradeRefused(tr("That Pokémon can't be read"))
        val mine = o.pc.firstOrNull { it.first == at }?.second ?: throw TradeRefused(tr("There's no Pokémon there"))
        val record = o.save.record(at)
        api.tradeStep(t.id, "accepting", Triple(record, monOf(o.save, mine), gameOf(o)))
        try {
            o.save.takeOut(at)
            o.save.receive(offered, record)
            t.offer.game?.let { o.save.afterTrade(factsOf(it)) }
            save(o)
        } catch (e: Exception) {
            runCatching { api.tradeStep(t.id, "offered") }
            throw e
        }
        api.tradeStep(t.id, "accepted")
    }

    /** TAKE YOURS IN: once the friend's side is done, their Pokémon into [o], evolved if the trade does that. */
    fun takeIn(t: CloudTrade, o: Opened) {
        val record = t.answer?.record ?: throw TradeRefused(tr("That Pokémon can't be read"))
        if (!o.save.holds(record)) {
            o.save.receive(record, t.offer.record)
            t.answer.game?.let { o.save.afterTrade(factsOf(it)) }
            save(o)
        }
        api.tradeStep(t.id, "done")
    }

    /** An answer whose step didn't finish: done if [o] (the answering game) has the offer, else back to waiting. */
    fun settleAnswer(t: CloudTrade, o: Opened?) {
        val offered = t.offer.record
        api.tradeStep(t.id, if (o != null && offered != null && o.save.holds(offered)) "accepted" else "offered")
    }

    fun decline(t: CloudTrade) = api.tradeStep(t.id, "declined")

    companion object {
        fun factsOf(g: TradeGame) = CloudTradeSave.Facts(g.family, g.national, g.linkRs, g.english, g.maxItem)

        /** Why the offer can't land in [o], or null. */
        fun incomingBlocker(t: CloudTrade, o: Opened): String? {
            val g = t.offer.game ?: return tr("That Pokémon can't be read")
            val record = t.offer.record ?: return tr("That Pokémon can't be read")
            return o.save.incomingBlocker(record, factsOf(g))
        }

        /** Why [mine] (one of [o]'s PC Pokémon) can't go back for the offer, or null. */
        fun outgoingBlocker(t: CloudTrade, o: Opened, mine: SaveMon): String? =
            t.offer.game?.let { o.save.outgoingBlocker(mine, factsOf(it)) } ?: tr("That Pokémon can't be read")

        /** What an offer shows of a Pokémon. */
        fun monOf(save: CloudTradeSave, m: SaveMon): TradeMon {
            val species = save.speciesName(m.species)
            val shown = save.nameOf(m)
            val (dex, types) = if (m is Gen3BoxMon) {
                (Gen3Species.nationalDex(m.species) ?: 0) to (speciesTypeData[m.species]?.let { listOf(it.type1, it.type2) } ?: listOf(0, 0))
            } else (m.game.nationalDex(m.species) ?: m.species) to listOf(0, 0)
            return TradeMon(m.species, dex, levelOf(m), (if (m.isEgg) "Egg" else species).take(20),
                shown.takeIf { !m.isEgg && it != species }?.take(20), m.isShiny, m.isEgg, types)
        }

        /** A Pokémon's level from its EXP, by its game's growth (what a box record keeps). */
        fun levelOf(m: SaveMon): Int =
            if (m is Gen3BoxMon) m.level else (100 downTo 1).firstOrNull { m.game.expForLevel(m.species, it) <= m.exp } ?: 1
    }
}
