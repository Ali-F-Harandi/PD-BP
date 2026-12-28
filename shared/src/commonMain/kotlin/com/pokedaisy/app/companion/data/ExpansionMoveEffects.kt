package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile

/**
 * Each move's effect in a game on pokeemerald-expansion, for the battle's numbers, read from the ROM's gMovesInfo (the
 * table [MoveSplit] reads the categories from). Every build of the engine numbers its EFFECT_* constants its own way and
 * moves its fields around, so nothing here is a fixed number: each is learned from the ROM by moves whose effect is
 * known (Explosion faints its user, Seismic Toss deals the level, Double Kick hits twice...), and kept only when every
 * move that should agree does. What the ROM doesn't settle stays a plain hit: no number rather than a wrong one.
 *
 * What's learned, all from one gMovesInfo entry (the same u16 effect at +0x08 in every build):
 * - the effect numbers, by [ANCHORS] (a number shared with Pound / Tackle, the plain hit, is never taken);
 * - single-bit flags: one that faints the user, one for 2-5 hits, an always-critical one;
 * - small fields: the hit count (Double Kick 2), the critical stage (Karate Chop 1), the additional effects' count;
 * - the argument byte (SonicBoom's 20, Dragon Rage's 40; a recoil's or drain's share);
 * - the additional effects' pointer, whose self effects give recharging and the user's own stat drops.
 */
object ExpansionMoveEffects {
    /** The running game's effects by move id (null: a plain hit), or null when the game isn't on the engine. */
    @Volatile
    var effects: Array<MoveEffect?>? = null
        private set

    fun use(e: Array<MoveEffect?>?) {
        effects = e
    }

    /** What the learning found, for tests and the debug log. */
    class Learned(
        val plainEffect: Int,
        val numbers: Map<Int, Anchor>,
        /** Anchor moves whose own effect differs from the one most anchors on their number have (Beat Up shares 2-5
         *  hits' number in older engines): theirs, by id. */
        val byId: Map<Int, Anchor>,
        val faintBit: Int,
        val multiHitBit: Int,
        val strikeBit: Int,
        val critBit: Int,
        val alwaysCritBit: Int,
        val argOffset: Int,
        val addCountBit: Int,
        val addPtrOffset: Int,
        val selfBit: Int,
        val selfEffects: Map<Int, MoveEffect>,
        /** The recoil's share in percent, a 7-bit field (Take Down 25, Double-Edge 33), where the engine keeps it apart
         *  from the argument byte (expansion 1.10, Imperium); -1 elsewhere. */
        val recoilBit: Int = -1,
    )

    /** What an anchor move's effect means: [fx] given the entry's argument byte. */
    class Anchor(val name: String, val fx: (arg: Int) -> MoveEffect?) {
        /** What it does, to compare anchors by: the effect itself, or the name of one that hangs on the argument. */
        val key: Any get() = if (name.endsWith("_ARG")) name else fx(0) ?: name
    }

    private fun named(name: String) = Anchor(name) { moveEffectOf(name) }
    private fun fx(name: String, e: MoveEffect) = Anchor(name) { e }

    /** Moves whose effect is known, by their national ids (the engine keeps them), and what that effect does. */
    private val ANCHORS: Map<Int, Anchor> = buildMap {
        fun put(ids: List<Int>, a: Anchor) = ids.forEach { put(it, a) }
        put(listOf(120, 153), named("EXPLOSION"))
        put(listOf(69, 101), named("LEVEL_DAMAGE"))
        put(listOf(49, 82), Anchor("FIXED_ARG") { if (it > 0) MoveEffect(fixed = FixedDamage.AMOUNT, amount = it) else null })
        put(listOf(162), named("SUPER_FANG"))
        put(listOf(149), named("PSYWAVE"))
        put(listOf(283), named("ENDEAVOR"))
        put(listOf(12, 32, 90, 329), named("OHKO"))
        put(listOf(31, 42, 131, 140, 292, 331, 350), named("MULTI_HIT"))
        put(listOf(167), named("TRIPLE_KICK"))
        put(listOf(76), named("SOLAR_BEAM"))
        put(listOf(13), named("RAZOR_WIND"))
        put(listOf(130), named("SKULL_BASH"))
        put(listOf(143), fx("SKY_ATTACK", MoveEffect(charge = 1)))     // its raised critical rate is the crit field's
        put(listOf(19, 91, 291, 340), named("SEMI_INVULNERABLE"))
        put(listOf(467, 566), fx("SHADOW_FORCE", MoveEffect(charge = 1)))
        put(listOf(553, 554), fx("TWO_TURN_STATUS", MoveEffect(charge = 1)))
        put(listOf(251), named("BEAT_UP"))
        put(listOf(255), named("SPIT_UP"))
        put(listOf(217), named("PRESENT"))
        put(listOf(216), named("RETURN"))
        put(listOf(218), named("FRUSTRATION"))
        put(listOf(67, 447), named("LOW_KICK"))
        put(listOf(68), named("COUNTER"))
        put(listOf(243), named("MIRROR_COAT"))
        put(listOf(117), named("BIDE"))
        put(listOf(363, 374, 376, 368, 386), fx("UNKNOWN_POWER", MoveEffect(unknownDamage = true)))
        put(listOf(484, 535), fx("WEIGHT", MoveEffect(unknownDamage = true)))
        put(listOf(36, 38), Anchor("RECOIL_ARG") { if (it in 1..100) MoveEffect(recoilDiv = (100 / it).coerceAtLeast(1)) else null })
        put(listOf(71, 72, 202, 141), named("ABSORB"))
        put(listOf(138), named("DREAM_EATER"))
        put(listOf(173), named("SNORE"))
        put(listOf(264), named("FOCUS_PUNCH"))
        put(listOf(252), named("FAKE_OUT"))
        put(listOf(206), named("FALSE_SWIPE"))
        put(listOf(248, 353), named("FUTURE_SIGHT"))
        put(listOf(263), named("FACADE"))
        put(listOf(284, 323), named("ERUPTION"))
        put(listOf(175, 179), named("FLAIL"))
        put(listOf(222), named("MAGNITUDE"))
        put(listOf(265), named("SMELLINGSALT"))
        put(listOf(205, 301), named("ROLLOUT"))
        put(listOf(210), named("FURY_CUTTER"))
        put(listOf(279, 419), named("REVENGE"))
        put(listOf(358), fx("WAKE_UP_SLAP", MoveEffect(power = PowerRule.WAKE_UP_SLAP)))
        put(listOf(360), fx("GYRO_BALL", MoveEffect(power = PowerRule.GYRO_BALL)))
        put(listOf(362), fx("BRINE", MoveEffect(power = PowerRule.BRINE)))
        put(listOf(378, 462), fx("WRING_OUT", MoveEffect(power = PowerRule.WRING_OUT)))
        put(listOf(371), fx("PAYBACK", MoveEffect(power = PowerRule.PAYBACK)))
        put(listOf(506), fx("HEX", MoveEffect(power = PowerRule.HEX)))
        put(listOf(474), fx("VENOSHOCK", MoveEffect(power = PowerRule.VENOSHOCK)))
        put(listOf(512), fx("ACROBATICS", MoveEffect(power = PowerRule.ACROBATICS)))
        put(listOf(500), fx("STORED_POWER", MoveEffect(power = PowerRule.STORED_POWER)))
        put(listOf(497), fx("ECHOED_VOICE", MoveEffect(power = PowerRule.ECHOED_VOICE)))
        put(listOf(486), fx("ELECTRO_BALL", MoveEffect(power = PowerRule.ELECTRO_BALL)))
        put(listOf(515), fx("FINAL_GAMBIT", MoveEffect(fixed = FixedDamage.USER_HP, selfFaint = true)))
        put(listOf(492), fx("FOUL_PLAY", MoveEffect(targetAttack = true)))
        put(listOf(473, 540, 548), fx("PSYSHOCK", MoveEffect(hitsDefense = true)))
    }

    /** Moves whose self additional effect is known: recharging, the user's own drops (battleStats' order). */
    private val SELF_ANCHORS: Map<Int, MoveEffect> = buildMap {
        listOf(63, 416, 307, 308, 338, 439, 459).forEach { put(it, MoveEffect(recharge = 1)) }
        listOf(315, 434, 437, 354).forEach { put(it, MoveEffect(selfDrops = listOf(3), selfDropBy = 2)) }
        put(276, MoveEffect(selfDrops = listOf(0, 1), selfDropBy = 1))
        put(370, MoveEffect(selfDrops = listOf(1, 4), selfDropBy = 1))
        put(359, MoveEffect(selfDrops = listOf(2), selfDropBy = 1))
        put(557, MoveEffect(selfDrops = listOf(2, 1, 4), selfDropBy = 1))
    }

    /** Plain hits of many kinds (contact or not, special or physical, one foe or all), for the flags' negatives. */
    private val PLAIN = listOf(1, 33, 85, 53, 89, 57, 58, 94, 55, 10, 17, 52, 84, 93, 98)

    /** Hits with nothing after them, and the fangs with two effects each (a status and a flinch). */
    private val NO_ADD = listOf(1, 33, 89, 57, 55, 17, 98)
    private val TWO_ADDS = listOf(422, 423, 424)

    private const val EFFECT_OFF = 0x08
    /** Mind Blown costs half its user's HP and never faints it, but some builds give it Explosion's Damp bit. */
    private const val MIND_BLOWN = 673
    private const val MAX_MOVES = 1024
    private const val ADD_ENTRY = 4

    /**
     * Learns the effects from gMovesInfo at [base] ([stride] bytes an entry, [count] entries) and [rom] for the additional
     * effects' lists; null when the table doesn't read or the plain hit's number can't be told.
     */
    fun read(reader: MemoryReader, base: Long, stride: Int, count: Int): Array<MoveEffect?>? {
        if (base <= 0L || stride < 0x10 || count <= 0) return null
        val n = count.coerceAtMost(MAX_MOVES)
        val rom = { addr: Long, len: Int -> runCatching { reader.readCoreMemory(addr, len) }.getOrNull() }
        val records = rom(base, n * stride) ?: return null
        val learned = learn(records, stride, n, rom) ?: return null
        return build(records, stride, n, learned, rom)
    }

    /** What the table says about its own layout, from [ANCHORS] and the moves' flags. */
    fun learn(records: ByteArray, stride: Int, n: Int, rom: (Long, Int) -> ByteArray?): Learned? {
        fun has(id: Int) = id in 1 until n
        fun eff(id: Int) = u16le(records, id * stride + EFFECT_OFF)
        fun field(id: Int, b: Int, w: Int) = bitField(records, id * stride, b, w)
        if (!has(33) || eff(1) != eff(33)) return null
        val plain = eff(1)
        val bits = stride * 8
        // The argument byte: SonicBoom 20 and Dragon Rage 40; where a hack set those anew (Light and Shadow's 35), the
        // recoil's share, for moves whose recoil is an effect of its own: Take Down 25, Double-Edge 33, Head Smash 50.
        fun byteAt(id: Int, o: Int) = records[id * stride + o].toInt()
        val argOffset = (0x0C until stride).singleOrNull { o ->
            has(82) && records[49 * stride + o].toInt() == 20 && records[82 * stride + o].toInt() == 40 && records[33 * stride + o].toInt() == 0
        } ?: (0x0C until stride).singleOrNull { o ->
            has(457) && eff(36) != plain && eff(36) == eff(38) && eff(38) == eff(457) && byteAt(36, o) == 25 && byteAt(38, o) == 33 &&
                byteAt(457, o) == 50 && byteAt(49, o) > 0 && byteAt(82, o) > 0 && byteAt(33, o) == 0
        } ?: -1

        // Effect numbers: every anchor sharing one must mean the same; the plain hit's never counts.
        val byNumber = HashMap<Int, MutableList<Pair<Int, Anchor>>>()
        for ((id, a) in ANCHORS) if (has(id)) byNumber.getOrPut(eff(id)) { ArrayList() } += id to a
        val numbers = HashMap<Int, Anchor>()
        val byId = HashMap<Int, Anchor>()
        for ((num, list) in byNumber) {
            if (num == plain || num == 0) continue
            // Anchors that do the same (Fly and Shadow Force both take a turn first) may share a number. Where they
            // disagree, a clear majority (three or more, against one) names it and the one apart keeps its own.
            val keys = list.groupBy { it.second.key }
            if (keys.size == 1) { numbers[num] = list.first().second; continue }
            val top = keys.values.maxBy { it.size }
            if (top.size >= 3 && list.size - top.size == 1) {
                numbers[num] = top.first().second
                list.filter { it !in top }.forEach { (id, a) -> byId[id] = a }
            }
        }

        // A flag: set in every positive, in none of the plain hits, and in few other moves; the fewest others, unless tied.
        fun flag(positives: List<Int>, maxOthers: Int, negatives: List<Int> = emptyList()): Int {
            val pos = positives.filter(::has)
            if (pos.size < 2) return -1
            val found = (0 until bits).filter { b -> pos.all { field(it, b, 1) == 1 } && (PLAIN + negatives).filter(::has).none { field(it, b, 1) == 1 } }
                .map { b -> b to (1 until n).count { it !in pos && field(it, b, 1) == 1 } }.filter { it.second <= maxOthers }
            val best = found.minOfOrNull { it.second } ?: return -1
            return found.filter { it.second == best }.singleOrNull()?.first ?: -1
        }
        // Some builds keep it as the "Damp stops it" bit, which Mind Blown has too: build() leaves that one out.
        val faintBit = flag(listOf(120, 153), 3)
        val multiHitBit = flag(listOf(31, 42, 131, 140, 292, 331, 350), 30)
        val alwaysCritBit = flag(listOf(480, 524), 8)
        // The hit count: 4 bits where Double Kick and Bonemerang are 2, the plain hits 0 or 1.
        val strikeBit = (0..bits - 4).singleOrNull { b ->
            has(155) && field(24, b, 4) == 2 && field(155, b, 4) == 2 && PLAIN.filter(::has).all { field(it, b, 4) in 0..1 }
        } ?: -1
        // The critical stage: 2 bits where the high-critical moves are 1, the plain hits 0.
        val critBit = (0..bits - 2).singleOrNull { b ->
            listOf(2, 163, 152, 75).filter(::has).let { p -> p.size >= 3 && p.all { field(it, b, 2) == 1 } } &&
                PLAIN.filter(::has).all { field(it, b, 2) == 0 }
        } ?: -1

        // The additional effects: a ROM pointer every move with one has, and a count of 1 for those (0 for the plain
        // physical hits without one: Tackle, Pound).
        val withAdd = listOf(63, 315, 85, 53, 58, 7, 8, 9, 52, 59).filter(::has)
        val addPtrOffset = (0x0C..stride - 4 step 4).singleOrNull { o ->
            withAdd.all { u32le(records, it * stride + o) in 0x08000000L..0x09FFFFFFL } && u32le(records, 33 * stride + o) == 0L && u32le(records, 1 * stride + o) == 0L
        } ?: -1
        // Of the fields that fit, the one whose count goes with a pointer most often (the table's tail past its last move
        // is other data, so not always).
        val addCountBit = if (addPtrOffset < 0) -1 else (0..bits - 2).filter { b ->
            withAdd.all { field(it, b, 2) == 1 } && NO_ADD.filter(::has).all { field(it, b, 2) == 0 } &&
                TWO_ADDS.filter(::has).all { field(it, b, 2) == 2 }
        }.map { b -> b to (1 until n).count { id -> field(id, b, 2) != 0 && u32le(records, id * stride + addPtrOffset) !in 0x08000000L..0x09FFFFFFL } }
            .let { c -> val best = c.minOfOrNull { it.second }; c.filter { it.second == best }.singleOrNull()?.first } ?: -1
        // Each additional effect: its move effect in the low half, and somewhere a bit that puts it on the user, learned
        // as the one set in every self anchor's entry and in none of the foe-side ones (paralysis, burns, freezing, flinching).
        val selfEffects = HashMap<Int, MoveEffect>()
        var selfBit = -1
        if (addCountBit >= 0) {
            fun entry(id: Int): Long? {
                if (!has(id) || field(id, addCountBit, 2) != 1) return null
                return rom(u32le(records, id * stride + addPtrOffset), ADD_ENTRY)?.let { u32le(it, 0) }
            }
            val selfs = SELF_ANCHORS.keys.mapNotNull(::entry)
            val foes = listOf(85, 53, 58, 252).mapNotNull(::entry)
            if (selfs.size >= 3 && foes.size >= 2) {
                selfBit = (0 until 32).filter { b -> selfs.all { (it ushr b) and 1L == 1L } && foes.none { (it ushr b) and 1L == 1L } }
                    .singleOrNull() ?: -1
            }
            if (selfBit >= 0) {
                val seen = HashMap<Int, MutableList<MoveEffect>>()
                for ((id, e) in SELF_ANCHORS) {
                    val v = entry(id) ?: continue
                    seen.getOrPut(addKey(v, selfBit)) { ArrayList() } += e
                }
                for ((num, list) in seen) if (list.distinct().size == 1) selfEffects[num] = list.first()
            }
        }
        // A recoil kept as its own field: 7 bits where Take Down is 25, Double-Edge 33, Head Smash 50, the plain hits 0.
        // Not the argument byte itself where the recoil is an effect of its own: there it's Judgment's or Venoshock's
        // argument too, and RECOIL_ARG has read it (expansion 1.15, Wishes).
        val inArgument = if (argOffset >= 0 && has(36) && numbers[eff(36)]?.name == "RECOIL_ARG") argOffset * 8 - 6..argOffset * 8 + 7 else IntRange.EMPTY
        val recoilBit = (0..bits - 7).filter { it !in inArgument }.singleOrNull { b ->
            has(457) && field(36, b, 7) == 25 && field(38, b, 7) == 33 && field(457, b, 7) == 50 && PLAIN.filter(::has).all { field(it, b, 7) == 0 }
        } ?: -1
        return Learned(plain, numbers, byId, faintBit, multiHitBit, strikeBit, critBit, alwaysCritBit, argOffset, addCountBit, addPtrOffset, selfBit, selfEffects, recoilBit)
    }

    /** Each move's effect by what [l] learned. */
    fun build(records: ByteArray, stride: Int, n: Int, l: Learned, rom: (Long, Int) -> ByteArray?): Array<MoveEffect?> {
        fun field(id: Int, b: Int, w: Int) = bitField(records, id * stride, b, w)
        fun bit(id: Int, b: Int) = field(id, b, 1) == 1
        return Array(n) { id ->
            if (id == 0) return@Array null
            val arg = if (l.argOffset < 0) 0 else records[id * stride + l.argOffset].toInt() and 0xFF
            var fx = (l.byId[id] ?: l.numbers[u16le(records, id * stride + EFFECT_OFF)])?.fx?.invoke(arg)
            fun edit(f: (MoveEffect) -> MoveEffect) { fx = f(fx ?: MoveEffect()) }
            if (bit(id, l.faintBit) && id != MIND_BLOWN) edit { it.copy(selfFaint = true) }
            if (bit(id, l.multiHitBit)) edit { it.copy(hitsMin = 2, hitsMax = 5) }
            val strikes = field(id, l.strikeBit, 4)
            if (strikes >= 2 && fx?.tripleKick != true && !bit(id, l.multiHitBit)) edit { it.copy(hitsMin = strikes, hitsMax = strikes) }
            val recoil = field(id, l.recoilBit, 7)
            if (recoil in 1..100) edit { it.copy(recoilDiv = (100 / recoil).coerceAtLeast(1)) }
            if (field(id, l.critBit, 2) > 0) edit { it.copy(highCrit = true) }
            if (bit(id, l.alwaysCritBit)) edit { it.copy(alwaysCrit = true, highCrit = true) }
            val adds = field(id, l.addCountBit, 2)
            if (adds > 0 && l.selfEffects.isNotEmpty()) {
                val list = rom(u32le(records, id * stride + l.addPtrOffset), adds * ADD_ENTRY)
                if (list != null) for (k in 0 until adds) {
                    val v = u32le(list, k * ADD_ENTRY)
                    if ((v ushr l.selfBit) and 1L == 0L) continue
                    val e = l.selfEffects[addKey(v, l.selfBit)] ?: continue
                    edit { it.copy(recharge = maxOf(it.recharge, e.recharge), selfDrops = it.selfDrops + e.selfDrops, selfDropBy = maxOf(it.selfDropBy, e.selfDropBy)) }
                }
            }
            fx
        }
    }

    /** An additional effect's move effect: the entry's low half without the self bit. */
    private fun addKey(entry: Long, selfBit: Int): Int = ((entry and 0xFFFF) and (1L shl selfBit).inv()).toInt()

    /** [w] bits from bit [b] of the record at [at], low bit first; 0 for a bit that wasn't found (-1). */
    internal fun bitField(records: ByteArray, at: Int, b: Int, w: Int): Int {
        if (b < 0) return 0
        var v = 0
        for (i in 0 until w) v = v or (((records[at + (b + i) / 8].toInt() ushr ((b + i) % 8)) and 1) shl i)
        return v
    }
}
