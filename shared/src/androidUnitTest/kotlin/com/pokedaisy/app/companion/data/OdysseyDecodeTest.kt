package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OdysseyDecodeTest {
    @Test
    fun `party populated, pockets are in range`() {
        // Fixture is a live in-progress save (party=2, two items at Viridian
        // City) - see NativeDecodeSupport.kt for the fixture-testing philosophy.
        val t = decodeNative("odyssey", NATIVE_ODYSSEY)
        assertTrue(t.party.isNotEmpty())
        t.party.forEach { assertTrue(it.species > 0) }
        assertPocketsInRange(t)
    }

    @Test
    fun `native gender matches the game's own party screen`() {
        // PID + genderRatiosOdyssey; the game shows Plusle female, Minun male
        // (headless mgba_dump `shot`, 2026-09-27).
        activeGame = GameKind.ODYSSEY
        val t = decodeNative("odyssey", NATIVE_ODYSSEY)
        assertEquals(listOf(GENDER_SYMBOL_FEMALE, GENDER_SYMBOL_MALE), t.party.map { it.genderSymbol })
    }

    @Test
    fun `its own species types and the AETHER type (GitHub #206)`() {
        activeGame = GameKind.ODYSSEY
        try {
            val t = decodeNative("odyssey", NATIVE_ODYSSEY)
            assertEquals(listOf("Plusle", "Minun"), t.party.map { activeSpeciesNames[it.species] })
            // Its regional Plusle / Minun are ELECTRIC / AETHER, in slots 249 / 250 (other species in FireRed).
            assertEquals(SpeciesTypes(13, 9), activeSpeciesTypeData[249])
            assertEquals("Plusle", activeSpeciesNames[249])
            assertEquals("Aether", activeTypeNames[9])
            assertEquals(SpeciesTypes(4, 9), activeSpeciesTypeData[104])   // its CUBONE: GROUND / AETHER
            assertEquals("Roar. Moon", activeSpeciesNames[234])
        } finally {
            activeGame = GameKind.FIRERED
        }
    }

    @Test
    fun `a changed nature is the sheen byte's`() {
        // A player's report: the companion never picked a changed nature up. The game's GetNature answers the sheen byte and,
        // when it's 0, the personality's (called headless on this save: 17, then 3 with the byte poked to 3).
        val ram = FixtureMemoryReader.load("odyssey")
        assertEquals(listOf(17, 16), readNativeTelemetry(ram, NATIVE_ODYSSEY).party.map { it.stats?.nature })
        val raw = ram.readCoreMemory(NATIVE_ODYSSEY.playerParty, MON_STRUCT_SIZE)
        raw[0x43] = 3
        assertEquals(3, decodePartyMon(raw, 0, NATIVE_ODYSSEY.monLayout)?.stats?.nature)
        assertEquals(3, decodeBoxMon(raw, 0, NATIVE_ODYSSEY.monLayout, { IntArray(6) { 50 } }, BoxRecordFormat.PLAIN)?.stats?.nature)
        // Every other game's nature stays the personality's, whatever its contests left there.
        assertEquals(17, decodePartyMon(raw, 0, NATIVE_GAIA_V3_2.monLayout)?.stats?.nature)
    }
}
