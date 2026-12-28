package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QUICK HATCH on the Gen 4 DS games ([hatchGen4Soon]) over a made-up main RAM: Platinum's SaveData pointer, its body with a
 * party of records built here and the day care at Platinum's / HeartGold's place. The hatch itself was played headless
 * (QuickHatch.kt's note).
 */
class Gen4QuickHatchTest {
    /** Main RAM as a byte array, writes counted. */
    private class Ram : GameCalls {
        val mem = ByteArray(0x400000)
        var writes = 0
        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = -1L
        override fun read(addr: Long, len: Int): ByteArray = mem.copyOfRange((addr - BASE).toInt(), (addr - BASE).toInt() + len)
        override fun write(addr: Long, bytes: ByteArray): Boolean {
            writes++
            bytes.copyInto(mem, (addr - BASE).toInt())
            return true
        }
        fun put32(addr: Long, v: Long) { for (i in 0 until 4) mem[(addr - BASE).toInt() + i] = (v shr (8 * i)).toByte() }
    }

    private val orders = arrayOf(
        "ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
        "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA",
    )

    private fun crypt(data: ByteArray, seed: Long) {
        var x = seed
        for (i in data.indices step 2) {
            x = (x * 0x41C64E6D + 0x6073) and 0xFFFFFFFFL
            val k = (x ushr 16).toInt()
            data[i] = (data[i].toInt() xor k).toByte()
            data[i + 1] = (data[i + 1].toInt() xor (k shr 8)).toByte()
        }
    }

    /** A 236-byte party record: encrypted, or with its blocks in plaintext and the flags clear ([plain]: a frame that ended
     * while the game reads it). Its party fields (level, HP) are encrypted with the personality. */
    private fun record(personality: Long, species: Int, egg: Boolean, friendship: Int, ability: Int = 0, plain: Boolean = false): ByteArray {
        val parts = mapOf('A' to ByteArray(32), 'B' to ByteArray(32), 'C' to ByteArray(32), 'D' to ByteArray(32))
        parts.getValue('A')[0] = species.toByte(); parts.getValue('A')[1] = (species shr 8).toByte()
        parts.getValue('A')[0x0C] = friendship.toByte()
        parts.getValue('A')[0x0D] = ability.toByte()
        if (egg) parts.getValue('B')[0x13] = 0x40
        val order = orders[(((personality ushr 13) and 0x1F) % 24).toInt()]
        val blocks = order.map { parts.getValue(it) }.reduce { a, b -> a + b }
        var sum = 0
        for (i in 0 until 0x80 step 2) sum += (blocks[i].toInt() and 0xFF) or ((blocks[i + 1].toInt() and 0xFF) shl 8)
        if (!plain) crypt(blocks, (sum and 0xFFFF).toLong())
        val out = ByteArray(GEN4_MON_SIZE)
        for (i in 0 until 4) out[i] = (personality shr (8 * i)).toByte()
        out[6] = sum.toByte(); out[7] = (sum shr 8).toByte()
        blocks.copyInto(out, 8)
        val party = ByteArray(GEN4_MON_SIZE - GEN4_BOX_SIZE)
        party[4] = (if (egg) 1 else 5).toByte()
        party[6] = 20; party[8] = 20
        crypt(party, personality)
        party.copyInto(out, GEN4_BOX_SIZE)
        return out
    }

    private val cfg = GEN4_PLATINUM_US
    private val body = SAVE_DATA + cfg.bodyOff
    private val platinum = GEN4_QUICK_HATCH_CARTS.getValue("CPUE" to 1)
    private val heartGold = GEN4_QUICK_HATCH_CARTS.getValue("IPKE" to 0)

    private fun ram(vararg mons: ByteArray, month: Int = 1, day: Int = 1, penalty: Long = 0): Ram = Ram().apply {
        put32(cfg.saveDataPtr, SAVE_DATA)
        put32(body + cfg.partyOff, 6)
        put32(body + cfg.partyOff + 4, mons.size.toLong())
        mons.forEachIndexed { i, r -> r.copyInto(mem, (body + cfg.partyOff + 8 + i * GEN4_MON_SIZE - BASE).toInt()) }
        put32(body + 0x18, month.toLong()); put32(body + 0x1C, day.toLong()); put32(body + 0x44, penalty)
    }

    private fun Ram.slot(i: Int) = read(body + cfg.partyOff + 8 + i * GEN4_MON_SIZE, GEN4_MON_SIZE)
    private fun Ram.counter(h: Gen4Hatch) = mem[(body + h.daycareOff + 0x1DC - BASE).toInt()].toInt() and 0xFF

    @Test
    fun hatchZeroesTheEggsCyclesAndSetsTheCounter() {
        val lead = record(0x12345678, 392, egg = false, friendship = 255)
        val egg = record(0x0BADF00D, 172, egg = true, friendship = 10)
        val r = ram(lead, egg)
        assertEquals(HatchResult.HATCHING, hatchGen4Soon(cfg, platinum, r, 1, 0x0BADF00D, fieldFree = true))
        val facts = gen4RecordFacts(r.slot(1))!!
        assertTrue(facts.isEgg)
        assertEquals(0, gen4Friendship(r.slot(1)))
        assertEquals(254, r.counter(platinum))
        assertTrue(r.slot(0).contentEquals(lead))
    }

    /** A frame that ended while the game reads the Egg (a write then makes it a Bad Egg): the next one. */
    @Test
    fun anEggTheGameIsReadingWaits() {
        val lead = record(0x12345678, 392, egg = false, friendship = 255)
        val egg = record(0x0BADF00D, 172, egg = true, friendship = 10, plain = true)
        val r = ram(lead, egg)
        assertEquals(HatchResult.NOT_NOW, hatchGen4Soon(cfg, platinum, r, 1, 0x0BADF00D, fieldFree = true))
        assertTrue(r.slot(1).contentEquals(egg))
        // A plaintext Egg ahead counts.
        assertEquals(HatchResult.EGG_AHEAD, hatchGen4Soon(cfg, platinum, ram(record(8, 1, true, 0, plain = true), record(9, 172, true, 10)), 1, 9, true))
    }

    @Test
    fun aShortCycleDateNeedsAShorterCounterUnlessTheClockHasAPenalty() {
        val egg = { record(7, 172, egg = true, friendship = 10) }
        ram(egg(), month = 12, day = 14).let { assertEquals(HatchResult.HATCHING, hatchGen4Soon(cfg, platinum, it, 0, 7, true)); assertEquals(229, it.counter(platinum)) }
        ram(egg(), month = 12, day = 14, penalty = 1440).let { hatchGen4Soon(cfg, platinum, it, 0, 7, true); assertEquals(254, it.counter(platinum)) }
        // Halloween is HeartGold's date, not Platinum's.
        ram(egg(), month = 10, day = 31).let { hatchGen4Soon(cfg, platinum, it, 0, 7, true); assertEquals(254, it.counter(platinum)) }
        ram(egg(), month = 10, day = 31).let { hatchGen4Soon(cfg, heartGold, it, 0, 7, true); assertEquals(229, it.counter(heartGold)) }
    }

    @Test
    fun anEggAheadTheWalkBringsToZeroRefuses() {
        val target = record(9, 172, egg = true, friendship = 10)
        assertEquals(HatchResult.EGG_AHEAD, hatchGen4Soon(cfg, platinum, ram(record(8, 1, true, 0), target), 1, 9, true))
        assertEquals(HatchResult.EGG_AHEAD, hatchGen4Soon(cfg, platinum, ram(record(8, 1, true, 1), target), 1, 9, true))
        assertEquals(HatchResult.HATCHING, hatchGen4Soon(cfg, platinum, ram(record(8, 1, true, 2), target), 1, 9, true))
        // A hatched Pokémon with Flame Body makes it two cycles a walk.
        val flame = record(5, 126, egg = false, friendship = 70, ability = 49)
        assertEquals(HatchResult.EGG_AHEAD, hatchGen4Soon(cfg, platinum, ram(flame, record(8, 1, true, 2), target), 2, 9, true))
        assertEquals(HatchResult.HATCHING, hatchGen4Soon(cfg, platinum, ram(flame, record(8, 1, true, 3), target), 2, 9, true))
        // An Egg after it doesn't matter.
        assertEquals(HatchResult.HATCHING, hatchGen4Soon(cfg, platinum, ram(target, record(8, 1, true, 0)), 0, 9, true))
    }

    @Test
    fun refusesWithoutWriting() {
        val lead = record(0x12345678, 392, egg = false, friendship = 255)
        val egg = record(0x0BADF00D, 172, egg = true, friendship = 10)
        val r = ram(lead, egg)
        assertEquals(HatchResult.NOT_EGG, hatchGen4Soon(cfg, platinum, r, 0, 0x12345678, true))
        assertEquals(HatchResult.MOVED, hatchGen4Soon(cfg, platinum, r, 1, 0x0BADF00E, true))
        assertEquals(HatchResult.MOVED, hatchGen4Soon(cfg, platinum, r, 2, 0x0BADF00D, true))
        assertEquals(HatchResult.NOT_NOW, hatchGen4Soon(cfg, platinum, r, 1, 0x0BADF00D, fieldFree = false))
        assertEquals(0, r.writes)
        assertNotNull(GEN4_QUICK_HATCH_CARTS["IPGE" to 0])
        // The US carts' code: the same day care.
        for (cart in DsBag.SAME_CODE_BUILDS) assertEquals(GEN4_QUICK_HATCH_CARTS.getValue(cart.first to if (cart.first == "CPUE") 1 else 0), GEN4_QUICK_HATCH_CARTS[cart])
        assertNull(GEN4_QUICK_HATCH_CARTS["IPGI" to 0])
        assertEquals(0x141C, GEN4_QUICK_HATCH_CARTS.getValue("ADAE" to 5).daycareOff)
        assertEquals(0x141C, GEN4_QUICK_HATCH_CARTS.getValue("APAE" to 5).daycareOff)
        for (code in listOf("ADAE", "APAE")) assertEquals(0x141C, GEN4_QUICK_HATCH_CARTS.getValue(code to 13).daycareOff)
        assertNull(GEN4_QUICK_HATCH_CARTS["ADAE" to 0])
        assertEquals(0x1654, GEN4_QUICK_HATCH_CARTS.getValue("CPUI" to 0).daycareOff)
        for (code in listOf("ADAI", "APAI", "ADAF", "APAF", "ADAS", "APAS", "ADAD", "APAD")) assertEquals(0x141C, GEN4_QUICK_HATCH_CARTS.getValue(code to 5).daycareOff)
        for (code in listOf("ADAK", "APAK", "ADAJ", "APAJ")) assertEquals(0x141C, GEN4_QUICK_HATCH_CARTS.getValue(code to 0).daycareOff)
        for (rev in listOf(1, 5, 6)) assertEquals(0x141C, GEN4_QUICK_HATCH_CARTS.getValue("APAJ" to rev).daycareOff)
        assertNull(GEN4_QUICK_HATCH_CARTS["ADAJ" to 1])
    }

    private companion object {
        const val BASE = 0x02000000L
        const val SAVE_DATA = 0x0227E164L
    }
}
