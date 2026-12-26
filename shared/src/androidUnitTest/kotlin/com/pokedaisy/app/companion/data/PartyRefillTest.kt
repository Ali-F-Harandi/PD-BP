package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.BuiltInCheats.Kind
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * INFINITE HP / PP's party side ([PartyRefill]) on real battles: every game's `<name>_battle` fixture whose config goes by the
 * same name, so vanilla's encrypted records, Monomyth's own key, CFRU's / SoulGold's / Quetzal's plaintext and R.O.W.E.'s and
 * Elite Redux's packed structs, each on the game's own bytes.
 */
class PartyRefillTest {
    private class Ram(private val from: FixtureMemoryReader) {
        val over = HashMap<Long, Byte>()
        var writes = 0
        fun read(a: Long, n: Int): ByteArray? = runCatching { from.readCoreMemory(a, n) }.getOrNull()?.copyOf()?.also { b ->
            for (i in b.indices) over[a + i]?.let { b[i] = it }
        }
        fun write(a: Long, b: ByteArray): Boolean { b.forEachIndexed { i, v -> over[a + i] = v }; writes++; return true }
    }

    private val renamed = mapOf("firered_shiny" to NATIVE_FIRERED_REV1, "emerald_shiny" to NATIVE_EMERALD_RETAIL)

    private fun games(): List<Pair<String, NativeConfig>> = FixtureMemoryReader.keys().filter { it.endsWith("_battle") }.sorted().mapNotNull { f ->
        val name = f.removeSuffix("_battle")
        (renamed[name] ?: kitBaseConfig(name))?.let { f to it }
    }

    private fun Mon.untouched() = listOf(species, level, maxHp, status, moves.toList(), exp, personality, heldItem, nickname, stats?.ivs, stats?.evs)

    @Test
    fun `a used move and lost HP come back in the party record, and nothing else of it changes`() {
        val games = games()
        assumeTrue("no battle fixtures here", games.isNotEmpty())
        val ran = ArrayList<String>()
        val without = ArrayList<String>()
        for ((name, cfg) in games) {
            val ram = Ram(FixtureMemoryReader.load(name))
            val l = cfg.battleMonLayout
            val stride = cfg.monStride
            val mon = ram.read(cfg.battleMons, l.size) ?: continue
            val party = ram.read(cfg.playerParty, PARTY_SIZE * stride) ?: continue
            val slot = PartyRefill.slot(party, stride, cfg, mon, -1)
            if (slot == null) { without += name; continue }
            val before = decodePartyMon(party, slot * stride, cfg.partyMonLayout)!!
            val m = (0 until 4).first { before.moves[it] and cfg.moveMask != 0 }
            val full = mon[l.pp + m].toInt() and 0xFF
            if (full < 2 || full > cfg.ppMask) { without += name; continue }

            val session = BuiltInCheats.Session()
            val on = setOf(Kind.INFINITE_HP, Kind.INFINITE_PP)
            // The Pokémon out: its PP is what's kept. A record already behind (a move used before the fixture) is caught up.
            session.step(cfg, on, true, ram::read, ram::write)
            val start = ram.read(cfg.playerParty, PARTY_SIZE * stride)!!
            val whole = decodePartyMon(start, slot * stride, cfg.partyMonLayout)!!

            // A move used, as the game leaves it: one PP less in both, written in the record's own form.
            val used = usedOnce(start, slot * stride, cfg, m)
            assertEquals("$name: the test's own write", (whole.pp[m] and cfg.ppMask) - 1, decodePartyMon(used, 0, cfg.partyMonLayout)!!.pp[m] and cfg.ppMask)
            ram.write(cfg.playerParty + slot * stride, used)
            ram.write(cfg.battleMons + l.pp + m, byteArrayOf((full - 1).toByte()))
            repeat(8) { session.step(cfg, on, true, ram::read, ram::write) }

            assertEquals("$name: the battle's PP", full, ram.read(cfg.battleMons + l.pp + m, 1)!![0].toInt() and 0xFF)
            val after = ram.read(cfg.playerParty, PARTY_SIZE * stride)!!
            val now = decodePartyMon(after, slot * stride, cfg.partyMonLayout)
            assertNotNull("$name: still reads", now)
            assertEquals("$name: the party's PP", whole.pp.toList(), now!!.pp.toList())
            assertEquals("$name: full HP", now.maxHp, now.hp)
            assertEquals("$name: the rest", before.untouched(), now.untouched())
            assertArrayEquals("$name: the record's own bytes, checksum and all", start, after)
            // Nothing left to do: a quiet battle writes nothing.
            ram.writes = 0
            repeat(16) { session.step(cfg, on, true, ram::read, ram::write) }
            assertEquals("$name: quiet", 0, ram.writes)
            ran += name
        }
        println("PartyRefill ran on ${ran.size}: $ran; no slot or PP to try: $without")
        assertTrue("$without", ran.size > without.size)
    }

    /** One PP of move [m] less in the record at [off], in the form the game keeps it. */
    private fun usedOnce(party: ByteArray, off: Int, cfg: NativeConfig, m: Int): ByteArray {
        val l = cfg.partyMonLayout
        val r = party.copyOfRange(off, off + cfg.monStride)
        fun u16(o: Int) = (r[o].toInt() and 0xFF) or ((r[o + 1].toInt() and 0xFF) shl 8)
        if (l.rowe || l.eliteRedux) { r[0x34 + m]--; return r }
        val key = if (l.monomythKey) monomythKey(u32le(r, 0), u32le(r, 4)) else u32le(r, 0) xor u32le(r, 4)
        val plain = ByteArray(48) { i -> (r[0x20 + i].toInt() xor (key shr (8 * (i % 4))).toInt()).toByte() }
        fun sum(b: ByteArray) = (0 until 24).sumOf { (b[it * 2].toInt() and 0xFF) or ((b[it * 2 + 1].toInt() and 0xFF) shl 8) } and 0xFFFF
        if (u16(0x1C) != 0 && sum(plain) == u16(0x1C)) {
            plain[gen3SubstructOrder[(u32le(r, 0) % 24).toInt()].indexOf(1) * 12 + 8 + m]--
            for (i in plain.indices) r[0x20 + i] = (plain[i].toInt() xor (key shr (8 * (i % 4))).toInt()).toByte()
            sum(plain).let { r[0x1C] = it.toByte(); r[0x1D] = (it shr 8).toByte() }
        } else if (l.packedAttacks) {
            val at = l.plainBox + 0x14
            val w = u32le(r, at) - (1L shl (7 * m))
            for (i in 0 until 4) r[at + i] = (w shr (8 * i)).toByte()
        } else r[l.plainBox + 0x14 + m]--
        return r
    }

    /** A 100-byte record as Emerald keeps it: [moves] with [pp], [hp] of 60, level 20. */
    private fun record(personality: Long, species: Int, moves: IntArray, pp: IntArray, hp: Int): ByteArray {
        val order = gen3SubstructOrder[(personality % 24).toInt()]
        val plain = ByteArray(48)
        fun put16(o: Int, v: Int) { plain[o] = v.toByte(); plain[o + 1] = (v shr 8).toByte() }
        put16(order.indexOf(0) * 12, species)
        for (i in 0 until 4) { put16(order.indexOf(1) * 12 + i * 2, moves[i]); plain[order.indexOf(1) * 12 + 8 + i] = pp[i].toByte() }
        val sum = (0 until 24).sumOf { (plain[it * 2].toInt() and 0xFF) or ((plain[it * 2 + 1].toInt() and 0xFF) shl 8) } and 0xFFFF
        val r = ByteArray(100)
        val otId = 0x5D31B7C4L
        for (i in 0 until 4) { r[i] = (personality shr (8 * i)).toByte(); r[4 + i] = (otId shr (8 * i)).toByte() }
        r[0x1C] = sum.toByte(); r[0x1D] = (sum shr 8).toByte()
        for (i in plain.indices) r[0x20 + i] = (plain[i].toInt() xor ((personality xor otId) shr (8 * (i % 4))).toInt()).toByte()
        r[0x54] = 20; r[0x56] = hp.toByte(); r[0x58] = 60
        return r
    }

    private val cfg = NATIVE_EMERALD_RETAIL
    private val moves = intArrayOf(33, 45, 0, 0)

    private fun battler(species: Int, moves: IntArray, level: Int = 20) = ByteArray(cfg.battleMonLayout.size).also { b ->
        val l = cfg.battleMonLayout
        b[l.species] = species.toByte(); b[l.level] = level.toByte()
        for (i in 0 until 4) { b[l.moves + i * 2] = moves[i].toByte(); b[l.moves + i * 2 + 1] = (moves[i] shr 8).toByte() }
    }

    @Test
    fun `a record the game has open is left alone, and so is one that isn't the battler's`() {
        val party = ByteArray(600)
        for (p in 0 until 24) {
            val r = record(0x1000L * 24 + p, 25, moves, intArrayOf(10, 40, 0, 0), 60)
            r.copyInto(party, 0)
            val want = intArrayOf(35, 40, 0, 0)
            assertEquals("order $p", 2, PartyRefill.patches(party, 0, cfg, want, false).size)
            // Decrypted in place, all of it or only the first words: no write, whatever the order of the substructs.
            val key = u32le(r, 0) xor u32le(r, 4)
            for (words in 1..12) {
                val open = r.copyOf()
                for (i in 0 until words * 4) open[0x20 + i] = (open[0x20 + i].toInt() xor (key shr (8 * (i % 4))).toInt()).toByte()
                open.copyInto(party, 0)
                assertEquals("order $p, $words words open", 0, PartyRefill.patches(party, 0, cfg, want, false).size)
            }
        }
        record(24, 25, moves, intArrayOf(35, 40, 0, 0), 60).copyInto(party, 0)
        record(48, 25, moves, intArrayOf(35, 40, 0, 0), 60).copyInto(party, 100)
        // Transformed (other moves), another level, or two alike with no slot to go by: nobody's.
        assertNull(PartyRefill.slot(party, 100, cfg, battler(25, intArrayOf(53, 0, 0, 0)), 0))
        assertNull(PartyRefill.slot(party, 100, cfg, battler(25, moves, level = 21), 0))
        assertNull(PartyRefill.slot(party, 100, cfg, battler(25, moves), -1))
        assertEquals(1, PartyRefill.slot(party, 100, cfg, battler(25, moves), 1))
        // A fainted one stays fainted.
        record(24, 25, moves, intArrayOf(35, 40, 0, 0), 0).copyInto(party, 0)
        assertEquals(0, PartyRefill.patches(party, 0, cfg, null, true).size)
    }
}
