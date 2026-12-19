package com.pokedaisy.app.companion.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QUICK HATCH on the Gen 5 DS games ([hatchGen5Soon]) over the player's Black 2 save (the black2 fixture): the record's
 * friendship rewritten keeps a valid record, and HATCH refuses what isn't an Egg, a Pokémon that moved and a busy field
 * without writing a byte. The hatch itself was played headless (QuickHatch.kt's note).
 */
class Gen5QuickHatchTest {
    /** The fixture's RAM with writes kept in an overlay (what [GameCalls] a field job gets). */
    private class Calls(private val ram: FixtureMemoryReader) : GameCalls {
        val written = HashMap<Long, Byte>()
        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = -1L
        override fun read(addr: Long, len: Int): ByteArray =
            ram.readCoreMemory(addr, len).also { b -> for (i in b.indices) written[addr + i]?.let { b[i] = it } }
        override fun write(addr: Long, bytes: ByteArray): Boolean {
            bytes.forEachIndexed { i, v -> written[addr + i] = v }
            return true
        }
    }

    private fun setup(): Triple<Calls, Long, ByteArray> {
        activeGame = GameKind.BLACK2
        val calls = Calls(FixtureMemoryReader.load("black2"))
        val img = gen5Image({ a, n -> calls.read(a, n) }, GEN5_BLACK2)
        assertTrue(img > 0)
        val lead = img + GEN5_BLACK2.partyOff + 8
        return Triple(calls, lead, calls.read(lead, GEN5_MON_SIZE))
    }

    @Test
    fun aRecordsFriendshipRewrittenKeepsItValid() {
        val (_, _, record) = setup()
        val facts = gen4RecordFacts(record)!!
        assertEquals(500, facts.species)
        assertFalse(facts.isEgg)
        val zero = gen4WithFriendship(record, 0)!!
        assertEquals(0, gen4Friendship(zero))
        val back = gen4RecordFacts(zero)!!   // the checksum adds up
        assertEquals(facts.personality, back.personality)
        assertEquals(facts.species, back.species)
        // The party fields (encrypted by the personality) are untouched.
        assertArrayEquals(record.copyOfRange(0x88, GEN5_MON_SIZE), zero.copyOfRange(0x88, GEN5_MON_SIZE))
        // Put back, it's the same record.
        assertArrayEquals(record, gen4WithFriendship(zero, gen4Friendship(record)!!))
    }

    @Test
    fun hatchRefusesWithoutWriting() {
        val (calls, _, record) = setup()
        val personality = gen4RecordFacts(record)!!.personality
        assertEquals(HatchResult.NOT_EGG, hatchGen5Soon(GEN5_BLACK2, calls, 0, personality, fieldFree = true))
        assertEquals(HatchResult.MOVED, hatchGen5Soon(GEN5_BLACK2, calls, 0, personality xor 1, fieldFree = true))
        assertEquals(HatchResult.MOVED, hatchGen5Soon(GEN5_BLACK2, calls, 6, personality, fieldFree = true))
        assertEquals(HatchResult.NOT_NOW, hatchGen5Soon(GEN5_BLACK2, calls, 0, personality, fieldFree = false))
        assertTrue(calls.written.isEmpty())
        assertTrue(("IREO" to 0) in GEN5_QUICK_HATCH_CARTS)
        assertFalse(("IMWE" to 0) in GEN5_QUICK_HATCH_CARTS)
    }

    @Test fun offeredOnRetailAndTheBoundlessBuildsItWasTriedOn() {
        assertTrue(gen5QuickHatchOffered("IREO", 0, hack = false))
        assertFalse(gen5QuickHatchOffered("IREO", 0, hack = true))
        for (b in listOf(BoundlessBlack2.V1_0_9, BoundlessBlack2.DEFINITIVE, BoundlessBlack2.V1_1_0))
            assertTrue(gen5QuickHatchOffered("IMWE", 0, hack = false, boundless = b))
        assertFalse(gen5QuickHatchOffered("IMWE", 0, hack = false, boundless = BoundlessBlack2.V1_0))
        assertFalse(gen5QuickHatchOffered("IMWE", 0, hack = false))
    }
}
