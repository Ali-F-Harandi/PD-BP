package com.pokedaisy.app.companion.data.save

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** GBA SLOT's rules: which games, and what may go back into the GBA game's file. The cores' side: pk_nds_slot2_test. */
class GbaSlotTest {
    private val format = Gen3SaveFormat.EMERALD

    /** The newer half in [newer], as the migration leaves it: the other half written, the count one up. */
    private fun save(counter: Long, newer: Int, seed: Int, rtc: Int = 16): ByteArray {
        val (a2, a1, aS) = SyntheticSave.blocks(format, seed = seed)
        val (b2, b1, bS) = SyntheticSave.blocks(format, seed = 1)
        val new = SyntheticSave.Slot(counter, 3, a2, a1, aS)
        val old = SyntheticSave.Slot(counter - 1, 2, b2, b1, bS)
        return if (newer == 0) SyntheticSave.file(format, new, old, rtc) else SyntheticSave.file(format, old, new, rtc)
    }

    @Test
    fun onlyTheFiveGamesLookInTheSlot() {
        for (code in listOf("ADAE", "APAD", "CPUE", "IPKE", "IPGF")) assertTrue(code, GbaSlot.looksInSlot(code))
        for (code in listOf("IRBO", "IREO", "BPEE", "", null)) assertFalse("$code", GbaSlot.looksInSlot(code))
    }

    @Test
    fun aGameInAnotherLanguageIsNotSeen() {
        assertTrue(GbaSlot.sameLanguage("IPKE", "BPEE"))
        assertTrue(GbaSlot.sameLanguage("CPUP", "BPRE"))
        assertTrue(GbaSlot.sameLanguage("IPKD", "BPED"))
        assertFalse(GbaSlot.sameLanguage("IPKE", "BPED"))
        assertFalse(GbaSlot.sameLanguage("IPKJ", "BPEE"))
    }

    @Test
    fun theDsGamesWriteKeepsTheClockAfterTheChip() {
        val before = save(4, newer = 0, seed = 1)
        val slot = GbaSlotSave(before, format)
        assertEquals(GbaSlotSave.CHIP, slot.chip!!.size)
        val after = save(5, newer = 1, seed = 2)
        val file = slot.updated(after.copyOf(GbaSlotSave.CHIP))!!
        assertEquals(before.size, file.size)
        assertArrayEquals(after.copyOf(GbaSlotSave.CHIP), file.copyOf(GbaSlotSave.CHIP))
        assertArrayEquals(before.copyOfRange(GbaSlotSave.CHIP, before.size), file.copyOfRange(GbaSlotSave.CHIP, file.size))
        // The next one is over what was written, not over the first file.
        slot.stored(file)
        assertArrayEquals(file, slot.file)
    }

    @Test
    fun aBrokenWriteNeverReachesTheFile() {
        val slot = GbaSlotSave(save(4, newer = 0, seed = 1), format)
        assertNull("an erased chip", slot.updated(ByteArray(GbaSlotSave.CHIP) { 0xFF.toByte() }))
        assertNull("half a chip", slot.updated(ByteArray(GbaSlotSave.CHIP / 2)))
        assertNotNull(slot.updated(slot.chip!!))
    }

    @Test
    fun aFileThatIsNotThisGamesSaveIsAnErasedChip() {
        assertEquals(GbaSlotSave.CHIP, GbaSlotSave.chipOf(null).size)
        assertTrue(GbaSlotSave.chipOf(null).all { it == 0xFF.toByte() })
        val sound = save(4, newer = 0, seed = 1)
        for (file in listOf(ByteArray(0), ByteArray(0x8000), ByteArray(GbaSlotSave.CHIP) { 0xFF.toByte() }, sound.copyOf(0x10000))) {
            val slot = GbaSlotSave(file, format)
            assertNull(slot.chip)
            assertNull(slot.updated(sound.copyOf(GbaSlotSave.CHIP)))
            assertArrayEquals(GbaSlotSave.chipOf(null), GbaSlotSave.chipOf(slot))
        }
    }
}
