package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.ItemUseResult
import com.pokedaisy.app.companion.data.PartyTarget
import com.pokedaisy.app.companion.data.SlotVerdict
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** USE, GIVE and TAKE in the 3DS games ([N3dsBag]) on an invented party and bag, in both games' bag shapes. */
class N3dsBagTest {
    private val x = Gen6Reader.POKEMON_X_USA
    private val sun = Gen6Reader.POKEMON_SM_USA
    private val potion = 17
    private val reviveId = 28
    private val ether = 38
    private val elixir = 40
    private val antidote = 18
    private val berry = 155
    private val ball = 4
    private val plate = 298
    private val items = MutableList(960) { Gen6Items.Item(Gen6Items.ITEMS) }.also {
        it[potion] = Gen6Items.Item(1, hp = 20, usable = true)
        it[antidote] = Gen6Items.Item(1, cures = Gen6Items.POISON, usable = true)
        it[reviveId] = Gen6Items.Item(1, revives = true, hp = Gen6Items.HP_HALF, usable = true)
        it[ether] = Gen6Items.Item(1, pp = 10, usable = true)
        it[elixir] = Gen6Items.Item(1, pp = Gen6Items.PP_ALL, everyMove = true, usable = true)
        it[berry] = Gen6Items.Item(3, hp = 10, usable = true)
        it[216] = Gen6Items.Item(4)
    }
    private fun basePp(move: Int) = if (move == 0) 0 else 20

    private fun ByteArray.u16(o: Int) = (this[o].toInt() and 0xFF) or ((this[o + 1].toInt() and 0xFF) shl 8)

    /** A decrypted record. */
    private fun mon(key: Int, hp: Int = 30, max: Int = 101, status: Int = 0, held: Int = 0, egg: Boolean = false): ByteArray {
        val b = ByteBuffer.allocate(Gen6Reader.PARTY_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(0, key).putShort(8, 25).putShort(0x0A, held.toShort())
        b.putShort(0x5A, 33).putShort(0x5C, 45)
        b.put(0x62, 5).put(0x63, 24).put(0x67, 1) // the second move with one PP Up: 24 of 24
        if (egg) b.putInt(0x74, 1 shl 30)
        b.putInt(0xE8, status).put(0xEC, 12).putShort(0xF0, hp.toShort()).putShort(0xF2, max.toShort())
        return b.array()
    }

    private fun entry(c: Gen6Reader.Config, id: Int, n: Int, flags: Int = 0) = if (c.bagGen7) id or (n shl 10) or flags else id or (n shl 16)

    private fun state(c: Gen6Reader.Config, mons: List<ByteArray>, bag: Map<Int, List<Int>>): N3dsBag.State {
        val r = N3dsBag.ranges(c)
        val bytes = ByteBuffer.allocate(r[1] + r[3]).order(ByteOrder.LITTLE_ENDIAN)
        mons.forEachIndexed { i, m ->
            val raw = Gen6Reader.encrypt(m)
            bytes.position(i * c.partyStride); bytes.put(raw, 0, Gen6Reader.STORED_SIZE)
            bytes.position(i * c.partyStride + c.partyStatsAt); bytes.put(raw, Gen6Reader.STORED_SIZE, Gen6Reader.PARTY_SIZE - Gen6Reader.STORED_SIZE)
        }
        val start = r[2] - c.bag
        for ((pocket, list) in bag) list.forEachIndexed { i, v -> bytes.putInt(r[1] + c.pockets[pocket].offset - start + 4 * i, v) }
        return N3dsBag.state(c, bytes.array())!!
    }

    /** [p]'s writes put into a copy of [s]. */
    private fun after(s: N3dsBag.State, p: N3dsBag.Plan): N3dsBag.State {
        val r = N3dsBag.ranges(s.c)
        val out = s.bytes.copyOf()
        for (w in p.writes) {
            val at = if (w.address >= r[0] && w.address < r[0] + r[1]) w.address - r[0] else w.address - r[2] + r[1]
            assertArrayEquals(w.before, s.bytes.copyOfRange(at, at + w.bytes.size))
            w.bytes.copyInto(out, at)
        }
        return N3dsBag.state(s.c, out)!!
    }

    private fun N3dsBag.State.mon(slot: Int) = Gen6Reader.decrypt(raw(slot))!!
    private fun N3dsBag.State.pocket(i: Int, n: Int): List<Int> {
        val r = N3dsBag.ranges(c)
        return List(n) { b.getInt(r[1] + c.pockets[i].offset - (r[2] - c.bag) + 4 * it) }
    }
    private fun target(s: N3dsBag.State, slot: Int = 0, id: Int = potion, give: Boolean = false) =
        N3dsBag.targets(s, items, id, give, ::basePp).targets.first { it.slot == slot }

    @Test fun encryptIsDecryptsInverse() {
        for (key in listOf(1, 0x12345678, -5, 0x7FFFE000, 24 shl 13, 31 shl 13)) {
            val m = mon(key)
            val back = Gen6Reader.decrypt(Gen6Reader.encrypt(m))
            assertNotNull(back)
            m[6] = back!![6]; m[7] = back[7] // the checksum
            assertArrayEquals(m, back)
        }
    }

    @Test fun potionHealsAndLeavesTheBag() {
        val s = state(x, listOf(mon(77), mon(78)), mapOf(3 to listOf(entry(x, potion, 1), entry(x, antidote, 3))))
        val p = N3dsBag.use(s, items, potion, target(s), 0, ::basePp)
        assertEquals(ItemUseResult.USED, p.outcome.result)
        val n = after(s, p)
        assertEquals(50, n.mon(0).u16(0xF0))
        assertArrayEquals(s.raw(1), n.raw(1))
        assertEquals(listOf(entry(x, antidote, 3), 0), n.pocket(3, 2)) // X moves the rest up
        // Only the party stats changed, not the record the game checks.
        assertTrue(p.writes.none { it.address == x.party })
    }

    /** Sun / Moon leaves the entry at 0, its flags kept; one at 0 can't be used. */
    @Test fun sunKeepsTheEmptyEntry() {
        val flag = 1 shl 21
        val s = state(sun, listOf(mon(77)), mapOf(3 to listOf(entry(sun, potion, 1, flag), entry(sun, antidote, 3))))
        val n = after(s, N3dsBag.use(s, items, potion, target(s), 0, ::basePp))
        assertEquals(listOf(potion or flag, entry(sun, antidote, 3), 0), n.pocket(3, 3))
        assertEquals(ItemUseResult.NONE_LEFT, N3dsBag.use(n, items, potion, target(n), 0, ::basePp).outcome.result)
    }

    @Test fun whoAnItemHelps() {
        val s = state(x, listOf(mon(1), mon(2, hp = 0), mon(3, hp = 101, status = 5), mon(4, egg = true)), emptyMap())
        fun verdicts(id: Int) = N3dsBag.targets(s, items, id, false, ::basePp).targets.map { it.verdict }
        val ok = SlotVerdict.OK; val no = SlotVerdict.NO_EFFECT; val egg = SlotVerdict.EGG
        assertEquals(listOf(ok, no, no, egg), verdicts(potion))
        assertEquals(listOf(no, ok, no, egg), verdicts(reviveId))
        assertEquals(listOf(no, no, ok, egg), verdicts(antidote))
        assertEquals(listOf(true, false, false, false), target(s, id = ether).moves)
    }

    @Test fun reviveCureAndPp() {
        val bag = mapOf(3 to listOf(entry(x, reviveId, 2), entry(x, antidote, 2), entry(x, ether, 2), entry(x, elixir, 2)))
        val s = state(x, listOf(mon(1), mon(2, hp = 0), mon(3, hp = 101, status = 5)), bag)
        fun used(id: Int, slot: Int, move: Int = 0) = after(s, N3dsBag.use(s, items, id, target(s, slot, id), move, ::basePp)).mon(slot)
        assertEquals(50, used(reviveId, 1).u16(0xF0))
        assertEquals(0, used(antidote, 2)[0xE8].toInt())
        assertEquals(15, used(ether, 0)[0x62].toInt())
        assertEquals(20, used(elixir, 0)[0x62].toInt())
        assertEquals(24, used(elixir, 0)[0x63].toInt())
        assertEquals(ItemUseResult.NO_EFFECT, N3dsBag.use(s, items, ether, target(s, 0, ether), 1, ::basePp).outcome.result)
    }

    private val oras = Gen6Reader.POKEMON_ORAS_USA

    /** Omega Ruby / Alpha Sapphire's medicine and Berries start 8 bytes past X's (two machines more), as the players' save
     * files have them: TAKE puts a medicine with the medicine. */
    @Test fun omegaRubysOwnPockets() {
        assertEquals(listOf(0x400, 0xA40, 0xBC0, 0xD70, 0xE70), oras.pockets.map { it.offset })
        for (c in listOf(x, oras, sun)) for ((p, q) in c.pockets.zipWithNext()) assertTrue("pockets overlap", p.offset + p.capacity * 4 <= q.offset)
        val s = state(oras, listOf(mon(77, held = potion)), mapOf(2 to listOf(entry(oras, 420, 1)), 3 to listOf(entry(oras, antidote, 3))))
        val n = after(s, N3dsBag.take(s, items, N3dsBag.held(s, items).targets.first()))
        assertEquals(listOf(entry(oras, antidote, 3), entry(oras, potion, 1), 0), n.pocket(3, 3))
        assertEquals(entry(oras, 420, 1), n.pocket(2, 108).single { it != 0 })
    }

    /** What the betas filed at X's places: in the last machine slots, or behind the machines once the game has moved them
     * up, and Berries in the last medicine ones. Each goes home, added to what's there; a second look finds nothing. */
    @Test fun misfiledItemsGoHome() {
        items[420] = Gen6Items.Item(2)
        val cut = entry(oras, 420, 1)
        fun check(machines: List<Int>, medicine: List<Int>, wantMedicine: List<Int>) {
            val s = state(oras, listOf(mon(77)), mapOf(2 to machines, 3 to medicine, 4 to listOf(entry(oras, berry, 2))))
            val writes = N3dsBag.tidy(s, items)
            val n = after(s, N3dsBag.Plan(com.pokedaisy.app.companion.data.ItemUseOutcome(ItemUseResult.USED), writes))
            assertEquals(listOf(cut, 0, 0), n.pocket(2, 3))
            assertEquals(1, n.pocket(2, 108).count { it != 0 })
            assertEquals(wantMedicine, n.pocket(3, 64).filter { it != 0 })
            assertTrue(writes.none { it.address == oras.party })
            assertTrue(N3dsBag.tidy(n, items).isEmpty())
        }
        val potions = entry(oras, potion, 1)
        // As the game shows them after its bag was opened (Discord, pr1m3.gaming_bs), then as they were written.
        check(listOf(potions, cut, entry(oras, antidote, 1)), listOf(entry(oras, potion, 4)), listOf(entry(oras, potion, 5), entry(oras, antidote, 1)))
        check(List(108) { if (it == 0) cut else if (it >= 106) entry(oras, if (it == 106) potion else antidote, 1) else 0 }, emptyList(), listOf(potions, entry(oras, antidote, 1)))
        // A Berry in the medicine pocket's end.
        val s = state(oras, listOf(mon(77)), mapOf(2 to listOf(cut), 3 to List(64) { if (it == 0) potions else if (it == 62) entry(oras, berry, 1) else 0 }))
        val n = after(s, N3dsBag.Plan(com.pokedaisy.app.companion.data.ItemUseOutcome(ItemUseResult.USED), N3dsBag.tidy(s, items)))
        assertEquals(listOf(potions), n.pocket(3, 64).filter { it != 0 })
        assertEquals(listOf(entry(oras, berry, 1), 0), n.pocket(4, 2))
        // A bag in order is left alone.
        assertTrue(N3dsBag.tidy(state(x, listOf(mon(77)), mapOf(2 to listOf(cut), 3 to listOf(potions))), items).isEmpty())
    }

    @Test fun giveSwapsWhatWasHeld() {
        for (c in listOf(x, sun)) {
            val s = state(c, listOf(mon(9, held = berry)), mapOf(0 to listOf(entry(c, ball, 5)), 4 to listOf(entry(c, berry, 2))))
            val p = N3dsBag.give(s, items, ball, target(s, id = ball, give = true))
            assertEquals(ItemUseResult.GIVEN, p.outcome.result)
            assertEquals(berry, p.outcome.swapped)
            val n = after(s, p)
            assertEquals(ball, n.mon(0).u16(0x0A))
            assertEquals(listOf(entry(c, ball, 4), 0), n.pocket(0, 2))
            assertEquals(listOf(entry(c, berry, 3), 0), n.pocket(4, 2))
        }
    }

    @Test fun takeAddsAnEntry() {
        val s = state(x, listOf(mon(9, held = berry)), mapOf(0 to listOf(entry(x, ball, 5))))
        val t = N3dsBag.held(s, items).targets.single()
        assertEquals(SlotVerdict.OK, t.verdict)
        val p = N3dsBag.take(s, items, t)
        assertEquals(ItemUseResult.TAKEN, p.outcome.result)
        val n = after(s, p)
        assertEquals(0, n.mon(0).u16(0x0A))
        assertEquals(listOf(entry(x, berry, 1), 0), n.pocket(4, 2))
    }

    /** What changes its holder's form stays the game's to give and take, key items are never held, a full stack has no room. */
    @Test fun whatIsLeftAlone() {
        assertFalse(N3dsBag.canHold(items, plate))
        assertFalse(N3dsBag.canHold(items, 216))
        assertFalse(N3dsBag.canHold(null, ball))
        val s = state(x, listOf(mon(1, held = plate), mon(2, held = berry)), mapOf(0 to listOf(entry(x, ball, 5)), 4 to listOf(entry(x, berry, 999))))
        assertEquals(listOf(SlotVerdict.HOLDS_MAIL, SlotVerdict.BAG_FULL), N3dsBag.held(s, items).targets.map { it.verdict })
        assertEquals(SlotVerdict.HOLDS_MAIL, target(s, 0, ball, true).verdict)
        assertEquals(ItemUseResult.PARTY_CHANGED, N3dsBag.give(s, items, ball, target(s, 0, ball, true)).outcome.result)
        assertEquals(ItemUseResult.BAG_FULL, N3dsBag.give(s, items, ball, target(s, 1, ball, true)).outcome.result)
    }

    /** The slot holds another Pokémon, or another item, than the pick saw. */
    @Test fun aMovedPartyIsRefused() {
        val s = state(x, listOf(mon(1)), mapOf(3 to listOf(entry(x, potion, 1))))
        for (t in listOf(PartyTarget(0, 2, 0, SlotVerdict.OK), PartyTarget(0, 1, berry, SlotVerdict.OK), PartyTarget(3, 1, 0, SlotVerdict.OK))) {
            val p = N3dsBag.use(s, items, potion, t, 0, ::basePp)
            assertEquals(ItemUseResult.PARTY_CHANGED, p.outcome.result)
            assertTrue(p.writes.isEmpty())
        }
        assertNull(N3dsBag.state(x, ByteArray(10)))
    }

    @Test fun repelSetsTheCount() {
        val s = state(x, listOf(mon(1)), mapOf(0 to listOf(entry(x, 77, 2))))
        val p = N3dsBag.useRepel(s, 77, 250, byteArrayOf(0, 9))
        assertEquals(ItemUseResult.USED, p.outcome.result)
        val count = p.writes.last()
        assertEquals(x.bag + x.save!!.repel, count.address)
        assertArrayEquals(byteArrayOf(250.toByte()), count.bytes)
        assertEquals(ItemUseResult.STILL_ACTIVE, N3dsBag.useRepel(s, 77, 250, byteArrayOf(3, 0)).outcome.result)
        val m = state(sun, listOf(mon(1)), mapOf(0 to listOf(entry(sun, 77, 2))))
        assertArrayEquals(byteArrayOf(0xF4.toByte(), 1), N3dsBag.useRepel(m, 77, 250, byteArrayOf(0, 0)).writes.last().bytes) // two a step
    }
}
