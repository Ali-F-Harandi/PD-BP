package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.ItemUseOutcome
import com.pokedaisy.app.companion.data.ItemUseResult
import com.pokedaisy.app.companion.data.POCKET_BERRIES
import com.pokedaisy.app.companion.data.POCKET_ITEMS
import com.pokedaisy.app.companion.data.POCKET_MEDICINE
import com.pokedaisy.app.companion.data.PartyTarget
import com.pokedaisy.app.companion.data.PartyTargets
import com.pokedaisy.app.companion.data.SlotVerdict
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The bag on a party Pokémon in a 3DS game: USE of medicine, PP items and berries, GIVE and TAKE, and USE of a keep-away
 * spray, as plain writes into the game's memory on the free field (the DS bag's way, no game call). What an item does is
 * the cart's own record ([Gen6Items]). Pure: it reads a copy of the party and the bag ([State]) and answers with the bytes
 * to write ([Plan]); [N3dsSession] reads, writes and checks them.
 */
object N3dsBag {
    /** The bytes to put at [address] and what was there; [counts] = the game moves it on by itself (a step), so it isn't
     * read back. */
    class Write(val address: Int, val bytes: ByteArray, val before: ByteArray, val counts: Boolean = false)

    class Plan(val outcome: ItemUseOutcome, val writes: List<Write> = emptyList())

    private fun refuse(r: ItemUseResult) = Plan(ItemUseOutcome(r))

    /** The party's six records, the bag's pockets and the party's list as [ranges] reads them, one after another. A slot is
     * a place in the party's order ([Gen6Reader.partyOrder]), never the record's place in memory. */
    class State(val c: Gen6Reader.Config, val bytes: ByteArray) {
        internal val bagAt = c.partyStride * 6
        internal val b: ByteBuffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        private val order: IntArray = (bagAt + bagEnd(c) - bagStart(c)).let { at ->
            Gen6Reader.partyOrder(c, if (bytes.size >= at + Gen6Reader.PARTY_LIST_SIZE) bytes.copyOfRange(at, at + Gen6Reader.PARTY_LIST_SIZE) else null)
        }
        /** The places with a Pokémon's record. */
        internal val slots: IntRange get() = order.indices
        /** Where [slot]'s record starts, from the party's first. */
        internal fun at(slot: Int): Int = order[slot] * c.partyStride
        internal fun key(slot: Int): Long = b.getInt(at(slot)).toLong() and 0xFFFFFFFFL
        internal fun raw(slot: Int): ByteArray {
            val at = at(slot)
            return bytes.copyOfRange(at, at + Gen6Reader.STORED_SIZE) +
                bytes.copyOfRange(at + c.partyStatsAt, at + c.partyStatsAt + Gen6Reader.PARTY_SIZE - Gen6Reader.STORED_SIZE)
        }
    }

    private fun bagStart(c: Gen6Reader.Config) = c.pockets.minOf { it.offset }
    private fun bagEnd(c: Gen6Reader.Config) = c.pockets.maxOf { it.offset + it.capacity * 4 }

    fun ranges(c: Gen6Reader.Config): IntArray = intArrayOf(
        c.party, c.partyStride * 6, c.bag + bagStart(c), bagEnd(c) - bagStart(c), c.party - Gen6Reader.PARTY_LIST, Gen6Reader.PARTY_LIST_SIZE,
    )

    fun state(c: Gen6Reader.Config, bytes: ByteArray?): State? =
        bytes?.takeIf { it.size >= c.partyStride * 6 + bagEnd(c) - bagStart(c) }?.let { State(c, it) }

    // ---- what an item can do -------------------------------------------------------------------------------------

    /** What changes its holder's form on the game's own screens (the Griseous Orb, the Drives, the Plates, the Memories):
     * left to the game, both ways. */
    private val FORM_ITEMS: Set<Int> = (116..119).toSet() + (298..313) + (904..920) + 112 + 644
    private val HELD_POCKETS = setOf(Gen6Items.ITEMS, Gen6Items.MEDICINE, Gen6Items.BERRIES)

    fun canUse(items: List<Gen6Items.Item>?, id: Int): Boolean = items?.getOrNull(id)?.usable == true

    fun picksMove(items: List<Gen6Items.Item>?, id: Int): Boolean = items?.getOrNull(id)?.picksMove == true

    /** GIVE and TAKE move [id]: something a Pokémon holds, from a pocket it can go back to. */
    fun canHold(items: List<Gen6Items.Item>?, id: Int): Boolean =
        id > 0 && id !in FORM_ITEMS && items?.getOrNull(id)?.pocket in HELD_POCKETS

    // ---- the party's record -------------------------------------------------------------------------------------

    private const val HELD = 0x0A
    private const val MOVES = 0x5A
    private const val PP = 0x62
    private const val PP_UPS = 0x66
    private const val STATUS = 0xE8
    private const val HP = 0xF0
    private const val MAX_HP = 0xF2

    internal fun ByteArray.u16(o: Int) = (this[o].toInt() and 0xFF) or ((this[o + 1].toInt() and 0xFF) shl 8)
    internal fun ByteArray.put16(o: Int, v: Int) { this[o] = v.toByte(); this[o + 1] = (v ushr 8).toByte() }
    internal fun isEgg(p: ByteArray) = (p[0x77].toInt() and 0x40) != 0

    private fun cureOf(status: Int) = when (status) {
        1 -> Gen6Items.PARALYSIS
        2 -> Gen6Items.SLEEP
        3 -> Gen6Items.FREEZE
        4 -> Gen6Items.BURN
        5 -> Gen6Items.POISON
        else -> 0
    }

    /** [p] (a decrypted record) after [item], or null when it has no effect. [move] is a one-move item's. */
    internal fun used(p: ByteArray, item: Gen6Items.Item, move: Int, basePp: (Int) -> Int): ByteArray? {
        val out = p.copyOf()
        val hp = p.u16(HP)
        val max = p.u16(MAX_HP)
        var changed = false
        fun amount() = when (item.hp) {
            Gen6Items.HP_ALL -> max
            Gen6Items.HP_HALF -> max / 2
            Gen6Items.HP_QUARTER -> max / 4
            else -> item.hp
        }.coerceAtLeast(1)
        if (item.revives) {
            if (hp != 0 || max == 0) return null
            out.put16(HP, amount().coerceAtMost(max))
            for (i in 0 until 4) out[STATUS + i] = 0
            return out
        }
        if (item.hp != 0 && hp in 1 until max) {
            out.put16(HP, (hp + amount()).coerceAtMost(max))
            changed = true
        }
        if (hp > 0 && cureOf(p[STATUS].toInt() and 0xFF) and item.cures != 0) {
            for (i in 0 until 4) out[STATUS + i] = 0
            changed = true
        }
        if (item.pp != 0) {
            for (m in if (item.everyMove) 0..3 else move..move) {
                if (m !in 0..3) continue
                val id = p.u16(MOVES + 2 * m)
                if (id == 0) continue
                val top = basePp(id).let { it + it / 5 * (p[PP_UPS + m].toInt() and 0xFF).coerceAtMost(3) }
                val now = p[PP + m].toInt() and 0xFF
                if (now >= top) continue
                out[PP + m] = (if (item.pp == Gen6Items.PP_ALL) top else (now + item.pp).coerceAtMost(top)).toByte()
                changed = true
            }
        }
        return out.takeIf { changed }
    }

    /** [after] in place of slot [slot]'s [before]: the record's own 0xE8 bytes, its party stats, or both, as changed. */
    internal fun monWrites(s: State, slot: Int, after: ByteArray): List<Write> {
        val old = s.raw(slot)
        val new = Gen6Reader.encrypt(after)
        val at = s.c.party + s.at(slot)
        return listOfNotNull(
            part(at, old, new, 0, Gen6Reader.STORED_SIZE),
            part(at + s.c.partyStatsAt, old, new, Gen6Reader.STORED_SIZE, Gen6Reader.PARTY_SIZE),
        )
    }

    private fun part(address: Int, old: ByteArray, new: ByteArray, from: Int, to: Int): Write? {
        val a = old.copyOfRange(from, to)
        val b = new.copyOfRange(from, to)
        return if (a.contentEquals(b)) null else Write(address, b, a)
    }

    // ---- the bag -----------------------------------------------------------------------------------------------

    private const val MAX_COUNT = 999

    /** The bag's bytes as they change: an item less, an item more, then the writes for what's different. */
    private class Bag(val s: State) {
        private val c = s.c
        private val bytes = s.bytes.copyOfRange(s.bagAt, s.bagAt + bagEnd(c) - bagStart(c))
        private val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        private fun at(p: Gen6Reader.Pocket, i: Int) = p.offset - bagStart(c) + 4 * i
        private fun id(v: Int) = if (c.bagGen7) v and 0x3FF else v and 0xFFFF
        private fun count(v: Int) = if (c.bagGen7) (v ushr 10) and 0x3FF else (v ushr 16) and 0xFFFF
        private fun with(v: Int, n: Int) = if (c.bagGen7) (v and (0x3FF shl 10).inv()) or (n shl 10) else (v and 0xFFFF) or (n shl 16)
        private fun used(p: Gen6Reader.Pocket) = (0 until p.capacity).firstOrNull { id(b.getInt(at(p, it))) == 0 } ?: p.capacity

        private fun find(item: Int): Pair<Gen6Reader.Pocket, Int>? {
            for (p in c.pockets) for (i in 0 until used(p)) if (id(b.getInt(at(p, i))) == item) return p to i
            return null
        }

        /** One [item] out. X / Y and Omega Ruby / Alpha Sapphire drop an entry with its last one and move the rest up; Sun /
         * Moon's stays at 0, as their own bag leaves it. */
        fun take(item: Int): Boolean {
            val (p, i) = find(item) ?: return false
            val v = b.getInt(at(p, i))
            val left = count(v) - 1
            if (left < 0) return false
            if (left > 0 || c.bagGen7) b.putInt(at(p, i), with(v, left))
            else {
                val n = used(p)
                for (k in i until n) b.putInt(at(p, k), if (k + 1 < n) b.getInt(at(p, k + 1)) else 0)
            }
            return true
        }

        /** One [item] in, in [pocket] (the companion's); false = no room. */
        fun add(item: Int, pocket: Int): Boolean {
            find(item)?.let { (p, i) ->
                val v = b.getInt(at(p, i))
                if (count(v) >= MAX_COUNT) return false
                b.putInt(at(p, i), with(v, count(v) + 1))
                return true
            }
            val p = c.pockets.firstOrNull { it.companionPocket == pocket } ?: return false
            val n = used(p)
            if (n >= p.capacity) return false
            b.putInt(at(p, n), with(item, 1))
            return true
        }

        fun has(item: Int): Boolean = find(item)?.let { (p, i) -> count(b.getInt(at(p, i))) > 0 } == true

        /** [tidy]: every entry of [from] for which [misfiled] is true into the pocket [to]; true = something moved. */
        fun move(from: Int, to: Int, misfiled: (Int) -> Boolean): Boolean {
            val p = c.pockets.firstOrNull { it.companionPocket == from } ?: return false
            val q = c.pockets.firstOrNull { it.companionPocket == to } ?: return false
            // (Past a gap too: ours went into the last slots, the game closes the gap when its bag is opened.)
            val all = (0 until p.capacity).map { b.getInt(at(p, it)) }.filter { id(it) != 0 }
            val keep = ArrayList<Int>()
            var moved = false
            for (v in all) {
                if (!misfiled(id(v))) { keep += v; continue }
                val there = (0 until used(q)).firstOrNull { id(b.getInt(at(q, it))) == id(v) }
                val n = there ?: used(q)
                if (n >= q.capacity) { keep += v; continue }
                val old = if (there == null) 0 else count(b.getInt(at(q, n)))
                b.putInt(at(q, n), with(id(v), (old + count(v)).coerceAtMost(MAX_COUNT)))
                moved = true
            }
            if (moved) for (i in 0 until p.capacity) b.putInt(at(p, i), keep.getOrElse(i) { 0 })
            return moved
        }

        fun writes(): List<Write> = c.pockets.mapNotNull { p ->
            val words = (0 until p.capacity).filter { i -> (0..3).any { bytes[at(p, i) + it] != s.bytes[s.bagAt + at(p, i) + it] } }
            if (words.isEmpty()) return@mapNotNull null
            val from = at(p, words.first())
            val to = at(p, words.last() + 1)
            Write(c.bag + bagStart(c) + from, bytes.copyOfRange(from, to), s.bytes.copyOfRange(s.bagAt + from, s.bagAt + to))
        }
    }

    /** At least one [item] in the bag. */
    fun holds(s: State, item: Int): Boolean = Bag(s).has(item)

    private fun pocketOf(items: List<Gen6Items.Item>, id: Int) = when (items[id].pocket) {
        Gen6Items.MEDICINE -> POCKET_MEDICINE
        Gen6Items.BERRIES -> POCKET_BERRIES
        else -> POCKET_ITEMS
    }

    // ---- the jobs ----------------------------------------------------------------------------------------------

    /** The picked Pokémon's record, or null when the slot holds another one by now. */
    private fun picked(s: State, t: PartyTarget): ByteArray? {
        if (t.slot !in s.slots) return null
        val p = Gen6Reader.decrypt(s.raw(t.slot)) ?: return null
        return p.takeIf { it.u16(8) != 0 && s.key(t.slot) == t.personality && it.u16(HELD) == t.heldItem && !isEgg(it) }
    }

    /** One [id] on [t]'s Pokémon ([move] for a one-move item). */
    fun use(s: State, items: List<Gen6Items.Item>, id: Int, t: PartyTarget, move: Int, basePp: (Int) -> Int): Plan {
        val item = items.getOrNull(id)?.takeIf { it.usable } ?: return refuse(ItemUseResult.FAILED)
        val p = picked(s, t) ?: return refuse(ItemUseResult.PARTY_CHANGED)
        val after = used(p, item, move, basePp) ?: return refuse(ItemUseResult.NO_EFFECT)
        val bag = Bag(s)
        if (!bag.take(id)) return refuse(ItemUseResult.NONE_LEFT)
        return Plan(ItemUseOutcome(ItemUseResult.USED), bag.writes() + monWrites(s, t.slot, after))
    }

    /** [id] for [t]'s Pokémon to hold, what it held back in the bag. */
    fun give(s: State, items: List<Gen6Items.Item>, id: Int, t: PartyTarget): Plan {
        if (!canHold(items, id)) return refuse(ItemUseResult.FAILED)
        val p = picked(s, t) ?: return refuse(ItemUseResult.PARTY_CHANGED)
        val held = p.u16(HELD)
        if (held == id || held != 0 && !canHold(items, held)) return refuse(ItemUseResult.PARTY_CHANGED)
        val bag = Bag(s)
        if (!bag.take(id)) return refuse(ItemUseResult.NONE_LEFT)
        if (held != 0 && !bag.add(held, pocketOf(items, held))) return refuse(ItemUseResult.BAG_FULL)
        val after = p.copyOf().also { it.put16(HELD, id) }
        return Plan(ItemUseOutcome(ItemUseResult.GIVEN, swapped = held), bag.writes() + monWrites(s, t.slot, after))
    }

    /** What [t]'s Pokémon holds, into the bag. */
    fun take(s: State, items: List<Gen6Items.Item>, t: PartyTarget): Plan {
        val p = picked(s, t) ?: return refuse(ItemUseResult.PARTY_CHANGED)
        val held = p.u16(HELD)
        if (!canHold(items, held)) return refuse(ItemUseResult.PARTY_CHANGED)
        val bag = Bag(s)
        if (!bag.add(held, pocketOf(items, held))) return refuse(ItemUseResult.BAG_FULL)
        val after = p.copyOf().also { it.put16(HELD, 0) }
        return Plan(ItemUseOutcome(ItemUseResult.TAKEN, swapped = held), monWrites(s, t.slot, after) + bag.writes())
    }

    /** A keep-away spray ([id], [steps] steps) with none working: one out of the bag, the count set ([counter] as it is). */
    fun useRepel(s: State, id: Int, steps: Int, counter: ByteArray): Plan {
        val blocks = s.c.save?.takeIf { it.repel >= 0 } ?: return refuse(ItemUseResult.FAILED)
        if (counter.size < 2) return refuse(ItemUseResult.FAILED)
        if (counter.u16(0) and blocks.repelMax != 0) return refuse(ItemUseResult.STILL_ACTIVE)
        val bag = Bag(s)
        if (!bag.take(id)) return refuse(ItemUseResult.NONE_LEFT)
        val n = (steps * blocks.repelPerStep).coerceAtMost(blocks.repelMax)
        // (A one-byte count's neighbour isn't its own.)
        val size = if (blocks.repelMax > 0xFF) 2 else 1
        val count = ByteArray(size) { (n ushr (8 * it)).toByte() }
        return Plan(ItemUseOutcome(ItemUseResult.USED, steps = steps), bag.writes() + Write(s.c.bag + blocks.repel, count, counter.copyOf(size), counts = true))
    }

    /**
     * What 1.7.1 and 1.7.2's first betas put in the wrong pocket of Omega Ruby / Alpha Sapphire's bag (TAKE and GIVE's swap,
     * at X's places: a medicine in the last machine slots, a Berry in the last medicine ones), back in its own. Empty = all
     * in place, which is every other save. Only where the cart says whose it is, and only Gen 6's bags.
     */
    fun tidy(s: State, items: List<Gen6Items.Item>): List<Write> {
        if (s.c.bagGen7) return emptyList()
        val bag = Bag(s)
        // Berries first: the slots they leave are the medicine's own.
        val berries = bag.move(POCKET_MEDICINE, POCKET_BERRIES) { items.getOrNull(it)?.pocket == Gen6Items.BERRIES }
        val medicine = bag.move(com.pokedaisy.app.companion.data.POCKET_TM_HM, POCKET_MEDICINE) { items.getOrNull(it)?.pocket == Gen6Items.MEDICINE }
        return if (berries || medicine) bag.writes() else emptyList()
    }

    /** Who USE or GIVE of [id] could go to. */
    fun targets(s: State, items: List<Gen6Items.Item>, id: Int, give: Boolean, basePp: (Int) -> Int): PartyTargets {
        val item = items.getOrNull(id) ?: return PartyTargets(ItemUseResult.FAILED)
        return party(s) { slot, key, p ->
            val held = p.u16(HELD)
            when {
                isEgg(p) -> PartyTarget(slot, key, held, SlotVerdict.EGG)
                give && held == id -> PartyTarget(slot, key, held, SlotVerdict.HOLDS_IT)
                give -> PartyTarget(slot, key, held, if (held == 0 || canHold(items, held)) SlotVerdict.OK else SlotVerdict.HOLDS_MAIL)
                item.picksMove -> {
                    val moves = (0 until 4).map { used(p, item, it, basePp) != null }
                    PartyTarget(slot, key, held, if (moves.any { it }) SlotVerdict.OK else SlotVerdict.NO_EFFECT, moves)
                }
                else -> PartyTarget(slot, key, held, if (used(p, item, 0, basePp) != null) SlotVerdict.OK else SlotVerdict.NO_EFFECT)
            }
        }
    }

    /** What each holds, OK where TAKE can have it. */
    fun held(s: State, items: List<Gen6Items.Item>): PartyTargets = party(s) { slot, key, p ->
        val held = p.u16(HELD)
        PartyTarget(slot, key, held, when {
            isEgg(p) -> SlotVerdict.EGG
            held == 0 -> SlotVerdict.NO_EFFECT
            !canHold(items, held) -> SlotVerdict.HOLDS_MAIL
            !Bag(s).add(held, pocketOf(items, held)) -> SlotVerdict.BAG_FULL
            else -> SlotVerdict.OK
        })
    }

    internal fun party(s: State, of: (Int, Long, ByteArray) -> PartyTarget): PartyTargets =
        PartyTargets(ItemUseResult.USED, s.slots.mapNotNull { slot ->
            val p = Gen6Reader.decrypt(s.raw(slot))?.takeIf { it.u16(8) != 0 } ?: return@mapNotNull null
            of(slot, s.key(slot), p)
        })
}
