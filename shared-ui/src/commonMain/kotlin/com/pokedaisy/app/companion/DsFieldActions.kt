package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.DsBag
import com.pokedaisy.app.companion.data.DsCartFeatures
import com.pokedaisy.app.companion.data.DsTradeEvo
import com.pokedaisy.app.companion.data.DsWildRates
import com.pokedaisy.app.companion.data.FlyResult
import com.pokedaisy.app.companion.data.FlyTargets
import com.pokedaisy.app.companion.data.GEN4_MOVE_FLY
import com.pokedaisy.app.companion.data.GEN4_REPEL_KINDS
import com.pokedaisy.app.companion.data.GameCalls
import com.pokedaisy.app.companion.data.ItemUseOutcome
import com.pokedaisy.app.companion.data.ItemUseResult
import com.pokedaisy.app.companion.data.Logs
import com.pokedaisy.app.companion.data.Mon
import com.pokedaisy.app.companion.data.PartyTarget
import com.pokedaisy.app.companion.data.PartyTargets
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.TradeEvoResult
import com.pokedaisy.app.companion.data.gen4ConfigFor
import com.pokedaisy.app.companion.data.gen4FlyResult
import com.pokedaisy.app.companion.data.gen4OpenFlySpots
import com.pokedaisy.app.companion.data.gen5ConfigFor
import com.pokedaisy.app.companion.data.gen5FlyResult
import com.pokedaisy.app.companion.data.gen5FlySpotAt
import com.pokedaisy.app.companion.data.gen5FlySpots
import com.pokedaisy.app.companion.data.gen5OpenFlySpots
import com.pokedaisy.app.companion.data.readGen4LivePartySlot
import com.pokedaisy.app.companion.data.readGen5LivePartySlot
import com.pokedaisy.app.game.GameSession
import kotlinx.atomicfu.atomic

/**
 * Shared Gen 4 & Gen 5 Nintendo DS field actions (PC anywhere, FLY, Repel + Auto-Refill, Bag USE/GIVE/TAKE,
 * and Trade Evolutions) driven through `pk_nds_call.h` and RAM writes on the emulator thread.
 *
 * Used by both Android (`PokeDaisyActivity`) and iOS (`IosDsFieldActions` / `PokeDaisyHost`).
 */
open class DsFieldActions(
    private val active: () -> Boolean,
    private val session: () -> GameSession?,
    private val snapshot: () -> SnapshotView,
    private val fieldState: () -> Int = { 0 },
    private val cartFeatures: () -> DsCartFeatures = { DsCartFeatures() },
    private val tradeEvoEnabled: () -> Boolean = { false },
    private val handedOver: () -> Unit,
    private val deliver: (() -> Unit) -> Unit,
    private val pcUsed: () -> Unit = {},
    private val flyUsed: () -> Unit = {},
    private val postAction: (action: Int, a0: Int, a1: Int, a2: Int, a3: Int) -> Int,
    private val actionStatus: (seq: Int) -> Int,
    private val actionResults: (seq: Int) -> IntArray?,
    private val setItemEffect: (heal: Int, healDiv: Int, revive: Int, statusMask: Int, pp: Int, ppAll: Int) -> Unit = { _, _, _, _, _, _ -> },
    private val cancelNative: () -> Unit = {},
) {
    private val generation = atomic(0)

    /** Invalidates in-flight DS field requests and unhooks any armed native job across state transactions or teardown. */
    fun cancel() {
        generation.incrementAndGet()
        cancelNative()
    }

    private fun isCurrent(visit: Int): Boolean = generation.value == visit

    private fun send(visit: Int, block: () -> Unit) = deliver {
        if (isCurrent(visit)) block()
    }

    private fun dsConfig() = gen4ConfigFor(snapshot().game)
    private fun gen5Config() = gen5ConfigFor(snapshot().game)
    private fun gen5Spots() = gen5FlySpots(snapshot().game)

    /** A DS game whose PC `pk_nds_call` supports (Gen 4 & Gen 5). */
    fun canPc(): Boolean = active() && snapshot().game.let { gen4ConfigFor(it) != null || gen5ConfigFor(it) != null }

    /** A DS game whose FLY `pk_nds_call` supports (Gen 4 Platinum/HG/SS or Gen 5 B/W/B2/W2). */
    fun canFly(): Boolean = active() && (dsFly() || gen5Fly())

    private fun dsFly(): Boolean = active() && dsConfig()?.flySpots?.isNotEmpty() == true
    private fun gen5Fly(): Boolean = active() && gen5Config() != null && gen5Spots().isNotEmpty()

    /** A DS game whose Repel steps offset is known (Platinum, HG/SS, B/W/B2/W2). */
    fun canRepel(): Boolean = active() && DsWildRates.repelKnown(snapshot().game)

    /** Whether [itemId] is a DS Repel usable in the current game. */
    fun isRepel(itemId: Int): Boolean = canRepel() && GEN4_REPEL_KINDS.any { it.first == itemId }

    /** Whether DS Bag USE/GIVE/TAKE (`NDS_ACTION_ITEM`) is supported on the current cart. */
    fun canBag(): Boolean = active() && cartFeatures().bag

    /** Whether [itemId] can be used on a party Pokémon via `NDS_ACTION_ITEM`. */
    fun canUseBag(itemId: Int): Boolean = canBag() && DsBag.canUse(itemId, cartFeatures().bagGen5)

    /** Whether [itemId] can be given to a party Pokémon via `NDS_ACTION_ITEM`. */
    fun canGiveBag(itemId: Int): Boolean {
        if (!canBag()) return false
        val gen5 = cartFeatures().bagGen5
        val snap = snapshot()
        val pocket = if (gen5) snap.items.firstOrNull { it.itemId == itemId }?.pocket
        else gen4ConfigFor(snap.game)?.itemPockets?.get(itemId)
        return DsBag.canGive(itemId, pocket, gen5)
    }

    /** Whether using [itemId] on a party Pokémon requires choosing a move slot. */
    fun picksMove(itemId: Int): Boolean = canUseBag(itemId) && DsBag.picksMove(itemId, cartFeatures().bagGen5)

    /** Whether DS Trade Evolutions (`NDS_ACTION_TRADE_EVO`) are supported on the current cart. */
    fun canTradeEvo(): Boolean = active() && cartFeatures().tradeEvo

    /** Whether DS Trade Evolutions are both supported and enabled in settings. */
    fun tradeEvoActive(): Boolean = canTradeEvo() && tradeEvoEnabled()

    /** The first non-egg party Pokémon that knows FLY: its party slot and personality. */
    private fun dsFlyer(): Pair<Int, Long>? = snapshot().party.withIndex().firstOrNull { (_, m) ->
        !m.isEgg && m.moves.any { it.id == GEN4_MOVE_FLY }
    }?.let { (i, m) -> i to m.personality }

    private fun flyerMatches(targets: FlyTargets): Pair<Int, Long>? =
        dsFlyer()?.takeIf { it.first == targets.flyerSlot && it.second == targets.flyerPersonality }

    private fun liveFlyerMatches(mon: Mon?, targets: FlyTargets): Boolean =
        mon != null && !mon.isEgg && mon.personality == targets.flyerPersonality && GEN4_MOVE_FLY in mon.moves

    fun openPc(done: (ItemUseOutcome) -> Unit) {
        if (!canPc()) return deliver { done(ItemUseOutcome(ItemUseResult.FAILED)) }
        dsAction(ACTION_PC, intArrayOf(0, 0, 0, 0)) { result ->
            if (result.result == ItemUseResult.USED) {
                handedOver()
                pcUsed()
            }
            done(result)
        }
    }

    /** Uses a DS Repel directly via RAM writes on the emulator thread when the field is free. */
    fun useRepel(itemId: Int, done: (ItemUseOutcome) -> Unit) {
        val currentSession = session().takeIf { isRepel(itemId) }
            ?: return deliver { done(ItemUseOutcome(ItemUseResult.FAILED)) }
        val inBattle = snapshot().inBattle
        val steps = GEN4_REPEL_KINDS.firstOrNull { it.first == itemId }?.second
            ?: return deliver { done(ItemUseOutcome(ItemUseResult.FAILED)) }
        val visit = generation.value
        currentSession.requestField(inBattle) { calls, _ ->
            if (!isCurrent(visit)) return@requestField
            val out = runCatching {
                DsWildRates.useRepel(snapshot().game, calls, itemId, steps, fieldState())
            }.getOrElse {
                Logs.i("DS repel failed: $it")
                ItemUseOutcome(ItemUseResult.FAILED)
            }
            Logs.i("item use (DS): $out")
            send(visit) {
                done(if (inBattle) fieldActionBattleResult(out) else out)
            }
        }
    }

    /** Prepares an auto-refill callback for [GameAutoRefill.observe] on a DS game, or null if unsupported. */
    fun prepareAutoRefill(item: Int, added: Int): ((GameCalls, Boolean) -> ItemUseOutcome)? {
        if (!canRepel()) return null
        val game = snapshot().game
        return { calls, _ -> DsWildRates.useRepel(game, calls, item, added, fieldState(), topUp = true) }
    }

    private fun <T> dsBagJob(
        itemId: Int,
        args: IntArray,
        notNow: (ItemUseResult) -> T,
        done: (T) -> Unit,
        map: (Long, Int) -> T,
    ) {
        var out: T? = null
        val gen5 = cartFeatures().bagGen5
        val effect = if (gen5) (DsBag.effect(itemId) ?: DsBag.Effect()).words() else null
        dsAction(
            action = ACTION_ITEM,
            args = args,
            beforeDispatch = effect?.let { e ->
                {
                    setItemEffect(e[0], e[1], e[2], e[3], e[4], e[5])
                    true
                }
            },
            ran = { res ->
                val r = res ?: return@dsAction ItemUseResult.FAILED
                out = map(r[DsBag.RESULT].toLong() and 0xFFFFFFFFL, r[DsBag.RESULT + 1])
                ItemUseResult.USED
            },
        ) { o ->
            done(out?.takeIf { o.result == ItemUseResult.USED } ?: notNow(o.result))
        }
    }

    fun bagTargets(itemId: Int, give: Boolean, done: (PartyTargets) -> Unit) {
        val party = snapshot().party
        val gen5 = cartFeatures().bagGen5
        if (give) return deliver { done(DsBag.targets(itemId, true, 0, party, gen5)) }
        dsBagJob(
            itemId = itemId,
            args = DsBag.checkArgs(itemId, party.size, gen5),
            notNow = { PartyTargets(it) },
            done = done,
        ) { mask, _ ->
            DsBag.targets(itemId, false, mask, party, gen5)
        }
    }

    fun bagOnMon(mode: Int, itemId: Int, target: PartyTarget, move: Int, done: (ItemUseOutcome) -> Unit) {
        val count = snapshot().party.size
        dsBagJob(
            itemId = itemId,
            args = DsBag.args(mode, itemId, target.slot, move, target.personality, count),
            notNow = { ItemUseOutcome(it) },
            done = done,
        ) { code, held ->
            DsBag.outcome(mode, code.toInt(), held)
        }
    }

    fun heldItems(done: (PartyTargets) -> Unit) {
        deliver { done(DsBag.held(snapshot().party, cartFeatures().bagGen5)) }
    }

    fun tradeEvolveTargets(done: (Map<Long, Int>) -> Unit) {
        if (!tradeEvoActive()) return deliver { done(emptyMap()) }
        val party = snapshot().party
        var out = emptyMap<Long, Int>()
        dsAction(
            action = ACTION_TRADE_EVO,
            args = DsTradeEvo.args(DsTradeEvo.CHECK, 0, 0, party.size),
            ran = { res ->
                out = res?.let { DsTradeEvo.targets(it, party) } ?: emptyMap()
                ItemUseResult.USED
            },
        ) { done(out) }
    }

    fun tradeEvolve(slot: Int, personality: Long, done: (TradeEvoResult) -> Unit) {
        if (!tradeEvoActive()) return deliver { done(TradeEvoResult.FAILED) }
        var result = TradeEvoResult.NOT_NOW
        dsAction(
            action = ACTION_TRADE_EVO,
            args = DsTradeEvo.args(DsTradeEvo.START, slot, personality, snapshot().party.size),
            ran = { res ->
                result = res?.getOrNull(DsTradeEvo.RESULT)?.let { DsTradeEvo.result(it) } ?: TradeEvoResult.FAILED
                ItemUseResult.USED
            },
        ) { o ->
            if (o.result == ItemUseResult.FAILED) result = TradeEvoResult.FAILED
            if (result == TradeEvoResult.EVOLVING) handedOver()
            done(result)
        }
    }

    fun targets(done: (FlyTargets) -> Unit) {
        if (gen5Fly()) {
            gen5Targets(done)
            return
        }
        if (dsFly()) {
            dsTargets(done)
            return
        }
        deliver { done(FlyTargets(FlyResult.FAILED)) }
    }

    fun fly(mapsec: Int, targets: FlyTargets, done: (FlyResult) -> Unit) {
        fun completed(result: FlyResult) {
            if (result == FlyResult.OK && active()) flyUsed()
            done(result)
        }
        if (gen5Fly()) {
            val cfg = gen5Config()
            val spot = cfg?.let { gen5FlySpotAt(it, mapsec, gen5Spots()) }
            val flyer = flyerMatches(targets)
            if (cfg == null || spot == null || !active()) return deliver { done(FlyResult.FAILED) }
            if (flyer == null) return deliver { done(FlyResult.NO_FLYER) }
            var refused = false
            var missingFlyer = false
            dsAction(
                action = ACTION_FLY,
                args = intArrayOf(flyer.first, spot.mapHeader, 0, 0),
                beforeDispatch = { calls ->
                    val liveMon = runCatching { readGen5LivePartySlot(calls::read, cfg, targets.flyerSlot) }.getOrNull()
                    if (!liveFlyerMatches(liveMon, targets)) {
                        missingFlyer = true
                        false
                    } else {
                        handedOver()
                        true
                    }
                },
                ran = { res ->
                    if (res != null && res[1] == 0) {
                        refused = true
                        ItemUseResult.FAILED
                    } else {
                        ItemUseResult.USED
                    }
                },
            ) { o ->
                completed(
                    when {
                        missingFlyer -> FlyResult.NO_FLYER
                        o.result == ItemUseResult.USED -> FlyResult.OK
                        o.result == ItemUseResult.IN_BATTLE -> FlyResult.IN_BATTLE
                        o.result == ItemUseResult.NOT_NOW -> FlyResult.NOT_NOW
                        refused -> FlyResult.CANT_FLY_HERE
                        else -> FlyResult.FAILED
                    },
                )
            }
            return
        }
        if (dsFly()) {
            val cfg = dsConfig()
            val spot = cfg?.flySpots?.getOrNull(mapsec - 1)
            val flyer = flyerMatches(targets)
            if (cfg == null || spot == null || !active()) return deliver { done(FlyResult.FAILED) }
            if (flyer == null) return deliver { done(FlyResult.NO_FLYER) }
            var missingFlyer = false
            dsAction(
                action = ACTION_FLY,
                args = intArrayOf(flyer.first, spot.mapHeader, spot.x, spot.z),
                beforeDispatch = { calls ->
                    val liveMon = runCatching { readGen4LivePartySlot(calls::read, cfg, targets.flyerSlot) }.getOrNull()
                    if (!liveFlyerMatches(liveMon, targets)) {
                        missingFlyer = true
                        false
                    } else {
                        handedOver()
                        true
                    }
                },
            ) { o ->
                completed(
                    when {
                        missingFlyer -> FlyResult.NO_FLYER
                        o.result == ItemUseResult.USED -> FlyResult.OK
                        o.result == ItemUseResult.IN_BATTLE -> FlyResult.IN_BATTLE
                        o.result == ItemUseResult.NOT_NOW -> FlyResult.NOT_NOW
                        else -> FlyResult.FAILED
                    },
                )
            }
            return
        }
        deliver { done(FlyResult.FAILED) }
    }

    private fun dsTargets(done: (FlyTargets) -> Unit) {
        val flyer = dsFlyer() ?: return deliver { done(FlyTargets(FlyResult.NO_FLYER)) }
        val inBattle = snapshot().inBattle
        val cfg = dsConfig() ?: return deliver { done(FlyTargets(FlyResult.FAILED)) }
        val currentSession = session() ?: return deliver { done(FlyTargets(FlyResult.FAILED)) }
        val visit = generation.value
        val spots = cfg.flySpots
        fun finish(t: FlyTargets) {
            Logs.i("fly targets (DS): $t")
            val shown = if (inBattle && t.result == FlyResult.NOT_NOW) t.copy(result = FlyResult.IN_BATTLE) else t
            send(visit) { done(shown) }
        }
        fun poll(seq: Int, left: Int) {
            currentSession.requestField(inBattle) { calls, _ ->
                if (!isCurrent(visit)) return@requestField
                val st = actionStatus(seq)
                val res = if (st == 1) actionResults(seq) else null
                when {
                    res != null -> {
                        val result = gen4FlyResult(res[1])
                        val open = if (cfg.flagsOff >= 0) gen4OpenFlySpots(calls::read, cfg)
                        else spots.indices.filter { res[2 + it] != 0 }.map { it + 1 }
                        finish(FlyTargets(result, if (result == FlyResult.OK) open else emptyList(), flyer.first, flyer.second))
                    }
                    st == 0 && left > 0 -> poll(seq, left - 1)
                    else -> finish(FlyTargets(FlyResult.NOT_NOW))
                }
            }
        }
        currentSession.requestField(inBattle) { _, _ ->
            if (!isCurrent(visit)) return@requestField
            val seq = postAction(ACTION_FLY_CHECK, spots.size, 0, 0, 0)
            if (seq == 0) finish(FlyTargets(FlyResult.NOT_NOW)) else poll(seq, MAX_POLL_FRAMES)
        }
    }

    private fun gen5Targets(done: (FlyTargets) -> Unit) {
        val flyer = dsFlyer() ?: return deliver { done(FlyTargets(FlyResult.NO_FLYER)) }
        val inBattle = snapshot().inBattle
        val cfg = gen5Config() ?: return deliver { done(FlyTargets(FlyResult.FAILED)) }
        val currentSession = session() ?: return deliver { done(FlyTargets(FlyResult.FAILED)) }
        val visit = generation.value
        val spots = gen5Spots()
        fun finish(t: FlyTargets) {
            Logs.i("fly targets (Gen 5): $t")
            val shown = if (inBattle && t.result == FlyResult.NOT_NOW) t.copy(result = FlyResult.IN_BATTLE) else t
            send(visit) { done(shown) }
        }
        fun poll(seq: Int, left: Int) {
            currentSession.requestField(inBattle) { calls, _ ->
                if (!isCurrent(visit)) return@requestField
                val st = actionStatus(seq)
                val res = if (st == 1) actionResults(seq) else null
                when {
                    res != null -> {
                        val result = gen5FlyResult(res[1])
                        val open = gen5OpenFlySpots(calls::read, cfg, spots)
                        finish(FlyTargets(result, if (result == FlyResult.OK) open else emptyList(), flyer.first, flyer.second))
                    }
                    st == 0 && left > 0 -> poll(seq, left - 1)
                    else -> finish(FlyTargets(FlyResult.NOT_NOW))
                }
            }
        }
        currentSession.requestField(inBattle) { _, _ ->
            if (!isCurrent(visit)) return@requestField
            val seq = postAction(ACTION_FLY_CHECK, 0, 0, 0, 0)
            if (seq == 0) finish(FlyTargets(FlyResult.NOT_NOW)) else poll(seq, MAX_POLL_FRAMES)
        }
    }

    private fun dsAction(
        action: Int,
        args: IntArray,
        beforeDispatch: ((GameCalls) -> Boolean)? = null,
        ran: ((IntArray?) -> ItemUseResult)? = null,
        done: (ItemUseOutcome) -> Unit,
    ) {
        val currentSession = session().takeIf { active() }
            ?: return deliver { done(ItemUseOutcome(ItemUseResult.FAILED)) }
        val visit = generation.value
        val inBattle = snapshot().inBattle
        fun finish(r: ItemUseResult) {
            val out = ItemUseOutcome(r)
            Logs.i("DS action $action: $out")
            send(visit) {
                done(
                    if (inBattle && out.result == ItemUseResult.NOT_NOW) out.copy(result = ItemUseResult.IN_BATTLE)
                    else out,
                )
            }
        }
        fun poll(seq: Int, left: Int) {
            currentSession.requestField(inBattle) { _, _ ->
                if (!isCurrent(visit)) return@requestField
                when (actionStatus(seq)) {
                    1 -> finish(ran?.invoke(actionResults(seq)) ?: ItemUseResult.USED)
                    0 -> if (left > 0) poll(seq, left - 1) else finish(ItemUseResult.NOT_NOW)
                    else -> finish(ItemUseResult.NOT_NOW)
                }
            }
        }
        currentSession.requestField(inBattle) { calls, _ ->
            if (!isCurrent(visit)) return@requestField
            if (beforeDispatch != null && !beforeDispatch(calls)) {
                finish(ItemUseResult.FAILED)
                return@requestField
            }
            val seq = postAction(action, args[0], args[1], args[2], args[3])
            if (seq == 0) finish(ItemUseResult.NOT_NOW) else poll(seq, MAX_POLL_FRAMES)
        }
    }

    companion object {
        const val ACTION_PC = 1
        const val ACTION_FLY_CHECK = 2
        const val ACTION_FLY = 3
        const val ACTION_ITEM = 4
        const val ACTION_TRADE_EVO = 5
        const val MAX_POLL_FRAMES = 30
    }
}
