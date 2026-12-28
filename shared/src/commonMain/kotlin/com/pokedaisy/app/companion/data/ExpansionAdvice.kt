package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile

/**
 * Each move's effect for the move advice ([MoveAdvisor]) in a game on pokeemerald-expansion, read from its gMovesInfo.
 * The advice values the original games' effects by name ("SLEEP", "RECOIL"); every build of the engine numbers its own
 * way. So the numbers are learned here: the moves the original games had vote for what a number (with its argument)
 * means, and a newer move with the same number gets the same name. What they can't settle has no name, and the advice
 * gives no verdict on it rather than a guess. The few newer effects worth exactly an old one are listed by move.
 */
class ExpansionAdvice private constructor(private val facts: Array<Fact?>) {
    /** [effect]: what the move does or what its damage hangs on; [side]: what a hit may do besides, [chance] in percent. */
    class Fact(val effect: String, val side: String = "", val chance: Int = 0)

    /** Move [id]'s; null = nothing the advice can value. */
    fun fact(id: Int): Fact? = facts.getOrNull(id)

    companion object {
        @Volatile
        private var held: Pair<GameKind, ExpansionAdvice>? = null

        /** The running game's (from the Poller, once per game); null for a game whose advice doesn't come from here. Kept
         * with its game, as [ExpansionMachines.moves]. */
        val current: ExpansionAdvice? get() = held?.takeIf { it.first == activeGame }?.second

        fun use(a: ExpansionAdvice?) {
            held = a?.let { activeGame to it }
        }

        private const val EFFECT_OFF = 0x08
        private const val ADD_ENTRY = 4
        private const val HIT = "HIT"

        /** Newer moves worth an effect the advice knows: the same boost, a boost and a bit more, or the same job. */
        private val SAME_AS = mapOf(
            "Nasty Plot" to "SPECIAL_ATTACK_UP_2", "Quiver Dance" to "CALM_MIND", "Coil" to "BULK_UP", "Victory Dance" to "BULK_UP",
            "Shift Gear" to "DRAGON_DANCE", "Hone Claws" to "ATTACK_UP", "Autotomize" to "SPEED_UP_2", "Cotton Guard" to "DEFENSE_UP_2",
            "Roost" to "RESTORE_HP", "Shore Up" to "RESTORE_HP", "Aurora Veil" to "REFLECT",
            "Stealth Rock" to "SPIKES", "Toxic Spikes" to "SPIKES", "Sticky Web" to "SPIKES",
            "Gigaton Hammer" to "RECHARGE", "Blood Moon" to "RECHARGE",     // never twice in a row
        )

        /** Hits with an effect number of their own whose power is what it says, whatever else they do. */
        private val PLAIN_HITS = setOf(
            "U-turn", "Volt Switch", "Flip Turn", "Assurance", "Payback", "Round", "Brine", "Retaliate", "Psyshock", "Psystrike",
            "Secret Sword", "Freeze-Dry", "Flying Press", "Circle Throw", "Dragon Tail", "Acrobatics", "Snipe Shot", "Lash Out",
            "Grassy Glide", "Expanding Force", "Rising Voltage", "Psyblade", "Water Pledge", "Fire Pledge", "Grass Pledge",
            "Smack Down", "Thousand Arrows", "Ice Spinner", "Stone Axe", "Ceaseless Edge", "Stomping Tantrum", "Temper Flare",
            "Venoshock", "Hex", "Barb Barrage", "Infernal Parade", "Smelling Salts", "Wake-Up Slap", "Judgment", "Techno Blast",
            "Multi-Attack", "Fusion Flare", "Fusion Bolt", "Fell Stinger", "Grav Apple", "Hydro Steam", "Bolt Beak", "Fishious Rend",
        )

        /** Every move named above, for the test that the game has them. */
        internal val namedMoves: Set<String> get() = SAME_AS.keys + PLAIN_HITS

        /** The name most of [names] have; null without a majority. */
        private fun majority(names: List<String>): String? =
            names.groupingBy { it }.eachCount().maxByOrNull { it.value }?.takeIf { it.value * 2 > names.size }?.key

        /**
         * From gMovesInfo at [base] ([stride] bytes an entry) for [moves], the running game's; [damage] is what
         * [ExpansionMoveEffects] read there. Null when the table's own layout can't be told.
         */
        fun read(reader: MemoryReader, base: Long, stride: Int, moves: Map<Int, MoveInfo>, count: Int, damage: Array<MoveEffect?>?): ExpansionAdvice? {
            if (base <= 0L || damage == null || count <= vanillaMoveStats.size) return null
            fun rom(a: Long, n: Int) = runCatching { reader.readCoreMemory(a, n) }.getOrNull()?.takeIf { it.size >= n }
            val b = rom(base, count * stride) ?: return null
            val l = ExpansionMoveEffects.learn(b, stride, count, ::rom) ?: return null
            if (l.argOffset < 0 || l.addCountBit < 0 || l.addPtrOffset < 0 || l.selfBit < 0) return null

            fun number(id: Int) = u16le(b, id * stride + EFFECT_OFF)
            fun statusKey(id: Int) = number(id) to b[id * stride + l.argOffset].toInt()
            fun adds(id: Int): List<Long> {
                val n = ExpansionMoveEffects.bitField(b, id * stride, l.addCountBit, 2)
                val raw = if (n == 0) null else rom(u32le(b, id * stride + l.addPtrOffset), n * ADD_ENTRY)
                return if (raw == null) emptyList() else List(n) { u32le(raw, it * ADD_ENTRY) }
            }
            fun key(add: Long) = (add and 0xFFFF).toInt()                       // with the bit that puts it on the user
            fun onUser(add: Long) = (add ushr l.selfBit) and 1L == 1L
            fun chance(add: Long) = (add ushr 24).toInt() and 0xFF              // 0 = always

            // The original games' moves this game still has: what each does there, by its name and kind.
            val old = (1 until vanillaMoveStats.size).filter { id ->
                val now = moves[id]
                val then = moveData[id]
                now != null && then != null && moveKey(now.name) == moveKey(then.name) && (now.power == 0) == (then.power == 0)
            }
            fun was(id: Int) = vanillaMoveStats[id].effect
            val (oldStatus, oldHits) = old.partition { moves.getValue(it).power == 0 }
            val status = oldStatus.groupBy(::statusKey).mapValues { (_, ids) -> majority(ids.map(::was)) }
            val hits = oldHits.filter { number(it) != l.plainEffect }.groupBy(::number).mapValues { (_, ids) -> majority(ids.map(::was)) }
            val added = oldHits.filter { number(it) == l.plainEffect && was(it) != HIT }
                .mapNotNull { id -> adds(id).singleOrNull()?.let { key(it) to was(id) } }
                .groupBy({ it.first }, { it.second }).mapValues { (_, names) -> majority(names) }

            /** What a hit's own damage says of it; null = a plain one. */
            fun byDamage(e: MoveEffect?): String? = when {
                e == null || e.unknownDamage -> null
                e.selfFaint -> "EXPLOSION".takeIf { e.fixed == null }
                e.hitsMax > 5 || e.tripleKick -> null                           // ten hits, or ones that grow
                e.hitsMax >= 3 -> "MULTI_HIT"
                e.hitsMax == 2 -> "DOUBLE_HIT"
                e.recharge > 0 -> "RECHARGE"
                e.charge > 0 -> "RAZOR_WIND"
                e.recoilDiv > 0 -> "RECOIL"
                e.selfDropBy >= 2 -> "OVERHEAT"
                e.selfDrops.size >= 2 -> "SUPERPOWER"
                e.selfDrops.isNotEmpty() -> "RECOIL"
                e.fixed == FixedDamage.AMOUNT -> "SONICBOOM"
                else -> null
            }

            fun hit(id: Int, info: MoveInfo): Fact? {
                val list = adds(id)
                val named = list.map { it to added[key(it)] }
                val side = named.firstOrNull { (_, n) -> n != null && MoveAdvisor.isSideEffect(n) }
                val fx = byDamage(damage.getOrNull(id))
                val own = when {
                    info.name in PLAIN_HITS -> HIT
                    info.name in SAME_AS -> SAME_AS.getValue(info.name)
                    fx == "EXPLOSION" -> fx
                    number(id) != l.plainEffect -> (if (id in oldHits) was(id) else hits[number(id)]?.takeIf { it != "TRIPLE_KICK" } ?: fx)
                    // A cost of its own that nothing here names (it always comes, and on the user): no guess.
                    fx == null && list.any { onUser(it) && chance(it) == 0 && added[key(it)] == null } -> null
                    else -> fx ?: named.firstNotNullOfOrNull { (_, n) -> n?.takeIf { !MoveAdvisor.isSideEffect(it) } } ?: HIT.takeIf { info.power > 1 }
                } ?: return null
                return Fact(own, side?.second.orEmpty(), side?.let { chance(it.first).takeIf { c -> c > 0 } ?: 100 } ?: 0)
            }

            val out = arrayOfNulls<Fact>(count)
            for ((id, info) in moves) {
                if (id !in 1 until count) continue
                out[id] = if (info.power == 0) (SAME_AS[info.name] ?: status[statusKey(id)])?.let { Fact(it) } else hit(id, info)
            }
            return ExpansionAdvice(out)
        }
    }
}
