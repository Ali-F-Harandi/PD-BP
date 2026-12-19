package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.CenterResult
import com.pokedaisy.app.companion.data.ItemUseResult
import com.pokedaisy.app.companion.data.MoveOrderResult
import com.pokedaisy.app.companion.data.PartySwapResult
import com.pokedaisy.app.companion.data.SlotVerdict
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The POKéMON CENTER, TMs and the orders in the 3DS games ([N3dsParty]) on an invented party. */
class N3dsPartyTest {
    private val c = Gen6Reader.POKEMON_X_USA
    private val surf = 57
    private val cut = 15
    private val hms = setOf(surf, cut)
    private fun basePp(move: Int) = if (move == 0) 0 else 20
    private fun ByteArray.u16(o: Int) = (this[o].toInt() and 0xFF) or ((this[o + 1].toInt() and 0xFF) shl 8)

    private fun mon(key: Int, moves: List<Int>, hp: Int = 30, status: Int = 0, egg: Boolean = false, id: Int = 0x00020001, ot: String = "Ana", language: Int = 2): ByteArray {
        val b = ByteBuffer.allocate(Gen6Reader.PARTY_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(0, key).putShort(8, (key + 20).toShort()).putInt(0x0C, id)
        "Old".forEachIndexed { i, ch -> b.putShort(0x40 + 2 * i, ch.code.toShort()) }
        moves.forEachIndexed { i, m -> b.putShort(0x5A + 2 * i, m.toShort()); b.put(0x62 + i, (3 + i).toByte()); b.put(0x66 + i, i.toByte()) }
        b.putInt(0x74, 0x12345 or if (egg) 1 shl 30 else 0)
        ot.forEachIndexed { i, ch -> b.putShort(0xB0 + 2 * i, ch.code.toShort()) }
        b.put(0xE3, language.toByte())
        b.putInt(0xE8, status).put(0xEC, 12).putShort(0xF0, hp.toShort()).putShort(0xF2, 90)
        return b.array()
    }

    /** The heap's bytes between a slot's two blocks are 0x5A, so a write into them shows. */
    private fun state(vararg mons: ByteArray, tms: List<Int> = emptyList()): N3dsBag.State {
        val r = N3dsBag.ranges(c)
        val bytes = ByteBuffer.allocate(r[1] + r[3] + r[5]).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until r[1]) bytes.put(i, 0x5A)
        for (i in 0 until 6) {
            val raw = Gen6Reader.encrypt(mons.getOrElse(i) { ByteArray(Gen6Reader.PARTY_SIZE) })
            bytes.position(i * c.partyStride); bytes.put(raw, 0, Gen6Reader.STORED_SIZE)
            bytes.position(i * c.partyStride + c.partyStatsAt); bytes.put(raw, Gen6Reader.STORED_SIZE, Gen6Reader.PARTY_SIZE - Gen6Reader.STORED_SIZE)
        }
        tms.forEachIndexed { i, id -> bytes.putInt(r[1] + c.pockets[2].offset - (r[2] - c.bag) + 4 * i, id or (1 shl 16)) }
        return N3dsBag.state(c, bytes.array())!!
    }

    private fun after(s: N3dsBag.State, writes: List<N3dsBag.Write>): N3dsBag.State {
        val out = s.bytes.copyOf()
        for (w in writes) {
            assertTrue(w.address - c.party in 0 until 6 * c.partyStride)
            w.bytes.copyInto(out, w.address - c.party)
        }
        for (slot in 0 until 6) for (o in Gen6Reader.STORED_SIZE until c.partyStatsAt) assertEquals(0x5A, out[slot * c.partyStride + o].toInt())
        return N3dsBag.state(c, out)!!
    }

    private fun N3dsBag.State.mon(slot: Int) = Gen6Reader.decrypt(raw(slot))!!
    private fun ByteArray.moves() = List(4) { u16(0x5A + 2 * it) }
    private fun ByteArray.pp() = List(4) { this[0x62 + it].toInt() }
    private fun ByteArray.ups() = List(4) { this[0x66 + it].toInt() }

    @Test fun healsEveryoneButEggs() {
        val s = state(mon(1, listOf(1, 2), hp = 0, status = 3), mon(2, listOf(1), egg = true), mon(3, listOf(1, 2, 3, 4)))
        val e = N3dsParty.heal(s, ::basePp)
        assertEquals(CenterResult.OK, e.result)
        val n = after(s, e.writes)
        assertEquals(90, n.mon(0).u16(0xF0))
        assertEquals(0, n.mon(0)[0xE8].toInt())
        assertEquals(listOf(20, 24, 0, 0), n.mon(0).pp())
        assertEquals(listOf(20, 24, 28, 32), n.mon(2).pp())
        assertArrayEquals(s.raw(1), n.raw(1))
        assertEquals(CenterResult.FAILED, N3dsParty.heal(state(), ::basePp).result)
    }

    @Test fun forgetsAMove() {
        val s = state(mon(1, listOf(10, 11, 12, 13)), mon(2, listOf(surf, 9)), mon(3, listOf(5)))
        val n = after(s, N3dsParty.forget(s, 0, 1, 1, 11, hms).writes).mon(0)
        assertEquals(listOf(10, 12, 13, 0), n.moves())
        assertEquals(listOf(3, 5, 6, 0), n.pp())
        assertEquals(listOf(0, 2, 3, 0), n.ups())
        assertEquals(CenterResult.LAST_SURFER, N3dsParty.forget(s, 1, 2, 0, surf, hms).result)
        assertEquals(CenterResult.OK, N3dsParty.forget(s, 1, 2, 0, surf, emptySet()).result) // Sun / Moon: no HMs
        assertEquals(CenterResult.LAST_MOVE, N3dsParty.forget(s, 2, 3, 0, 5, hms).result)
        assertEquals(CenterResult.PARTY_CHANGED, N3dsParty.forget(s, 0, 1, 1, 99, hms).result)
        assertEquals(CenterResult.PARTY_CHANGED, N3dsParty.forget(s, 0, 7, 1, 11, hms).result)
    }

    @Test fun relearnsIntoAFreePlaceOrOver() {
        val s = state(mon(1, listOf(10, 11)), mon(2, listOf(10, cut, 12, 13)))
        assertEquals(listOf(10, 11, 33, 0), after(s, N3dsParty.relearn(s, 0, 1, 33, -1, 0, hms, ::basePp).writes).mon(0).moves())
        val over = after(s, N3dsParty.relearn(s, 1, 2, 33, 2, 12, hms, ::basePp).writes).mon(1)
        assertEquals(listOf(10, cut, 33, 13), over.moves())
        assertEquals(listOf(3, 4, 20, 6), over.pp())
        assertEquals(0, over.ups()[2])
        for (e in listOf(
            N3dsParty.relearn(s, 1, 2, 33, 1, 0, hms, ::basePp), // an HM's move stays
            N3dsParty.relearn(s, 1, 2, 33, 2, 99, hms, ::basePp), // not the move the player saw
            N3dsParty.relearn(s, 1, 2, 33, -1, 0, hms, ::basePp),
            N3dsParty.relearn(s, 0, 1, 10, -1, 0, hms, ::basePp),
        )) { assertEquals(CenterResult.PARTY_CHANGED, e.result); assertTrue(e.writes.isEmpty()) }
        val list = listOf(Gen6Dex.LevelMove(1, 10), Gen6Dex.LevelMove(5, 33), Gen6Dex.LevelMove(6, 33), Gen6Dex.LevelMove(40, 44))
        assertEquals(listOf(33), N3dsParty.relearnable(list, 12, listOf(10)))
    }

    @Test fun nicknames() {
        val s = state(mon(1, listOf(1)), mon(2, listOf(1), id = 5), mon(3, listOf(1), ot = "Bob"), mon(4, listOf(1), egg = true), mon(5, listOf(1), language = 1))
        fun name(slot: Int, name: String) = N3dsParty.nickname(s, slot, slot + 1L, name, "Emberpup", 0x00020001, "Ana")
        val n = after(s, name(0, "Mr. O'Neil\u2642").writes).mon(0)
        assertEquals("Mr. O\u2019Neil\uE08E", String(n, 0x40, 26, Charsets.UTF_16LE).substringBefore('\u0000'))
        assertEquals("Mr. O\u2019Neil\u2642", N3dsParty.shown("Mr. O\u2019Neil\uE08E"))
        assertEquals(0x80, n[0x77].toInt() and 0x80)
        assertEquals(0x45, n[0x74].toInt()) // the IVs under the bit stay
        assertEquals(0, after(s, name(0, "Emberpup").writes).mon(0)[0x77].toInt() and 0x80)
        assertEquals(CenterResult.TRADED, name(1, "X").result)
        assertEquals(CenterResult.TRADED, name(2, "X").result)
        assertEquals(CenterResult.EGG, name(3, "X").result)
        assertEquals(CenterResult.FAILED, name(4, "Sevenlt").result)
        assertEquals(CenterResult.OK, name(0, "Twelve chars").result)
        assertEquals(CenterResult.FAILED, name(0, "Thirteen char").result)
    }

    @Test fun ordersMovesAndTheParty() {
        val s = state(mon(1, listOf(10, 11, 12)), mon(2, listOf(5)))
        val e = N3dsParty.reorderMoves(s, 0, 1, 2, 0)
        assertEquals(MoveOrderResult.REORDERED, e.result)
        val n = after(s, e.writes).mon(0)
        assertEquals(listOf(12, 10, 11, 0), n.moves())
        assertEquals(listOf(5, 3, 4, 0), n.pp())
        assertEquals(listOf(2, 0, 1, 0), n.ups())
        assertEquals(MoveOrderResult.FAILED, N3dsParty.reorderMoves(s, 0, 1, 2, 3).result)
        val t = N3dsParty.swap(s, 0, 1, 1, 2)
        assertEquals(PartySwapResult.SWAPPED, t.result)
        val w = after(s, t.writes)
        assertArrayEquals(s.raw(0), w.raw(1))
        assertArrayEquals(s.raw(1), w.raw(0))
        assertEquals(PartySwapResult.FAILED, N3dsParty.swap(s, 0, 1, 2, 0).result)
    }

    /** A SWITCH in the game traded two of its list's pointers: the places follow the list, the records stay. */
    @Test fun theGamesOwnSwitchIsFollowed() {
        val s = state(mon(1, listOf(1)), mon(2, listOf(1)), mon(3, listOf(1)), mon(4, listOf(1)))
        fun list(order: List<Int>, count: Int) = ByteBuffer.allocate(Gen6Reader.PARTY_LIST_SIZE).order(ByteOrder.LITTLE_ENDIAN).also { b ->
            order.forEach { b.putInt(c.party - 0x40 + it * c.partyStride) }
            b.putInt(0x100 or count)
        }.array()
        assertArrayEquals(intArrayOf(1, 0, 2, 3), Gen6Reader.partyOrder(c, list(listOf(1, 0, 2, 3, 5, 4), 4)))
        assertArrayEquals(intArrayOf(0, 1, 2, 3, 4, 5), Gen6Reader.partyOrder(c, list(listOf(1, 1, 2, 3, 5, 4), 4)))
        assertArrayEquals(intArrayOf(0, 1, 2, 3, 4, 5), Gen6Reader.partyOrder(c, ByteArray(Gen6Reader.PARTY_LIST_SIZE)))
        list(listOf(1, 0, 2, 3, 5, 4), 3).copyInto(s.bytes, s.bytes.size - Gen6Reader.PARTY_LIST_SIZE)
        val t = N3dsBag.state(c, s.bytes)!!
        assertEquals(listOf(22, 21, 23), N3dsBag.party(t) { slot, key, p -> com.pokedaisy.app.companion.data.PartyTarget(slot, key, p.u16(8), SlotVerdict.OK) }.targets.map { it.heldItem })
        // The third place traded with the first: the records of 3 and 2 trade.
        val w = N3dsParty.swap(t, 0, 2, 2, 3).writes
        assertEquals(setOf(c.party + c.partyStride, c.party + 2 * c.partyStride), w.map { it.address }.filter { (it - c.party) % c.partyStride == 0 }.toSet())
    }

    @Test fun hatches() {
        fun egg(key: Int, cycles: Int) = mon(key, listOf(1), egg = true).also { it[0xCA] = cycles.toByte() }
        val s = state(mon(1, listOf(1)), egg(2, 9), egg(3, 0), egg(4, 5))
        val e = N3dsParty.hatch(s, 1, 2)
        assertEquals(com.pokedaisy.app.companion.data.HatchResult.HATCHING, e.result)
        assertEquals(0, after(s, e.writes).mon(1)[0xCA].toInt())
        assertEquals(com.pokedaisy.app.companion.data.HatchResult.NOT_EGG, N3dsParty.hatch(s, 0, 1).result)
        assertEquals(com.pokedaisy.app.companion.data.HatchResult.MOVED, N3dsParty.hatch(s, 0, 2).result)
        assertEquals(com.pokedaisy.app.companion.data.HatchResult.EGG_AHEAD, N3dsParty.hatch(s, 3, 4).result)
    }

    @Test fun machinesTeach() {
        val tm = 333
        val able = { species: Int, _: Int -> species != 22 }
        val s = state(mon(1, listOf(10, 11)), mon(2, listOf(10)), mon(3, listOf(10, cut, 12, 13)), mon(4, listOf(99)), mon(5, listOf(1), egg = true), tms = listOf(tm))
        val t = N3dsParty.teachTargets(s, 99, hms, able)
        assertEquals(99, t.move)
        assertEquals(listOf(SlotVerdict.OK, SlotVerdict.NO_EFFECT, SlotVerdict.OK, SlotVerdict.NO_EFFECT, SlotVerdict.EGG), t.targets.map { it.verdict })
        assertEquals(listOf(true, false, true, true), t.targets[2].moves)
        fun use(slot: Int, over: Int, item: Int = tm) = N3dsParty.useMachine(s, item, 99, t.targets[slot], over, 0, hms, able, ::basePp)
        assertEquals(listOf(10, 11, 99, 0), after(s, use(0, 0).writes).mon(0).moves())
        val over = after(s, use(2, 3).writes).mon(2)
        assertEquals(listOf(10, cut, 12, 99), over.moves())
        assertEquals(6, over.pp()[3]) // no more than the old move had left
        assertEquals(ItemUseResult.NO_EFFECT, use(2, 1).result)
        assertEquals(ItemUseResult.NO_EFFECT, use(1, 0).result)
        assertEquals(ItemUseResult.NONE_LEFT, use(0, 0, item = 334).result)
    }
}
