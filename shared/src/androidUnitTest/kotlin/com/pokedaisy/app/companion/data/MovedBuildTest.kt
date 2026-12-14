package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * A build of a game the app has no config for, read through another build's ([BestEffort]'s moved match): the globals
 * come from the ROM's own code ([EngineSites]), the layouts from the other build. Each case is a real pair of builds
 * with different RAM, played with only the other build's config: the party must read, be the one the build's own config
 * reads, and every name it shows must be the ROM's.
 */
class MovedBuildTest {
    private class Case(val rom: String, val fixture: String, val code: String, val ownId: String, val otherId: String, val sure: Boolean = true) {
        val own get() = BestEffort.candidate(ownId)!!.cfg
        val other get() = BestEffort.candidate(otherId)!!.cfg
    }

    private val cases = listOf(
        // v1.2.1 moved the party globals, gMapHeader, gObjectEvents and gBagPockets from v1.2's.
        Case("Pokemon SoulGold (v1.2.1).gba", "soulgold_v121", "BPEE", "SOULGOLD_V1_2_1", "SOULGOLD_V1_2"),
        Case("Pokemon SoulGold (v1.2).gba", "soulgold_v12", "BPEE", "SOULGOLD_V1_2", "SOULGOLD_V1_2_1"),
        // v1.3's EWRAM sits 0x100-0xA00 below v1.5's. v1.5 has species of its own (88% of its table is v1.3's), so the
        // party reads but the match is the player's to pick, not taken unasked.
        Case("Super Mariomon (v1.3).gba", "mariomon_v1_3", "BPEE", "MARIOMON_V1_3", "MARIOMON_V1_5_1", sure = false),
    )

    private fun run(c: Case) {
        val f = File(RETAIL_ROM_DIR + c.rom)
        assumeTrue("${c.rom} not here", f.isFile)
        val bytes = f.readBytes()
        val reader = RomFileReader(bytes).withRam(FixtureMemoryReader.load(c.fixture))
        val size = bytes.size.toLong()
        val text = BestEffort.romText(reader, c.code, size)

        // The two builds really differ, and the ROM's code names its own build's globals.
        assertNotEquals(c.rom, c.own.globals(), c.other.globals())
        val wrong = text.globals.filter { (k, v) -> c.own.globals()[k].let { it != null && it != 0L && it != v } }
        assertEquals("${c.rom}: globals the ROM's own config has elsewhere", emptyMap<String, Long>(), wrong)

        val other = BestEffort.candidate(c.otherId)!!
        val fit = BestEffort.evaluate(reader, c.code, size, text, tries = listOf(other)).fits.single()
        assertNotNull("${c.rom}: read as a rebuild", fit.moved)
        assertNotNull("${c.rom}: no party through the other build's layouts: $fit", fit.party)
        assertTrue("${c.rom}: names shown don't hold: $fit", fit.shownHolds)
        assertEquals("${c.rom}: used without asking: $fit", c.sure, fit.sure)

        // The same party the build's own config reads.
        val own = BestEffort.candidate(c.ownId)!!
        val ownFit = BestEffort.evaluate(reader, c.code, size, text, tries = listOf(own)).fits.single()
        assertNull("${c.rom}: its own config is read as it is", ownFit.moved)
        resetNativeBagCache()
        val a = readNativeTelemetry(reader, fit.match().config)
        resetNativeBagCache()
        val b = readNativeTelemetry(reader, c.own)
        resetNativeBagCache()
        assertEquals(c.rom, b.party.take(b.partyCount).map { Triple(it.species, it.level, it.hp) }, a.party.take(a.partyCount).map { Triple(it.species, it.level, it.hp) })
        assertEquals(c.rom, b.regionMapSectionId, a.regionMapSectionId)
        assertEquals(c.rom, b.items.map { it.itemId to it.quantity }, a.items.map { it.itemId to it.quantity })
    }

    @Test fun soulGold121ThroughV12() = run(cases[0])
    @Test fun soulGold12ThroughV121() = run(cases[1])
    @Test fun mariomon13ThroughV151() = run(cases[2])

    /** Builds that only moved their ROM tables keep their RAM: read as they are, nothing moved. */
    @Test fun sameRamIsNotMoved() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Generation 3 Evolved (v1.0.26).gba")
        assumeTrue("Gen 3 Evolved v1.0.26 not here", f.isFile)
        val bytes = f.readBytes()
        val reader = RomFileReader(bytes).withRam(FixtureMemoryReader.load("gen3_evolved_v1_0_26"))
        val text = BestEffort.romText(reader, "BPRE", bytes.size.toLong())
        val fit = BestEffort.evaluate(reader, "BPRE", bytes.size.toLong(), text, tries = listOf(BestEffort.candidate("GEN3_EVOLVED")!!)).fits.single()
        assertNull(fit.moved)
        assertNotNull(fit.party)
    }
}
