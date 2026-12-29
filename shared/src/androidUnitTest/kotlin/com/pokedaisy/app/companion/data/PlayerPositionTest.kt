package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** LivePosition's readers between samples give the map and tile the full sample reads. */
class PlayerPositionTest {
    private fun of(t: Telemetry) = PlayerPosition(t.mapGroup, t.mapNum, t.x, t.y)

    @Test fun gbaPositionMatchesTheSample() {
        val r = FixtureMemoryReader.load("firered_vanilla")
        assertEquals(of(readNativeTelemetry(r, NATIVE_FIRERED_REV1)), readNativePosition(r, NATIVE_FIRERED_REV1))
    }

    @Test fun gen2PositionMatchesTheSample() {
        val r = FixtureMemoryReader.load("gold")
        assertEquals(of(readGen2Telemetry(r, GEN2_GOLD)), readGen2Position(r, GEN2_GOLD))
    }

    /** AUTO REFILL's read between samples ([activeRepelReader]) is the sample's own count, every var. */
    private fun varsMatch(fixture: String, cfg: NativeConfig) {
        val r = FixtureMemoryReader.load(fixture)
        val t = cfg.guideTables!!
        val all = readSaveProgress(r, cfg, t)!!
        val ids = 0x4000 until 0x4000 + t.varCount
        assertTrue(ids.any { all.variable(it) != 0 })
        for (id in ids) assertEquals("%04x".format(id), all.variable(id), readSaveVariable(r, cfg, t, id))
        for (b in t.varBanks) for (id in b.firstId until b.firstId + b.count) assertEquals("%04x".format(id), all.variable(id), readSaveVariable(r, cfg, t, id))
    }

    @Test fun aVarAloneMatchesTheSampleInEmerald() = varsMatch("emerald_vanilla", NATIVE_EMERALD_RETAIL)
    @Test fun aVarAloneMatchesTheSampleInFireRed() = varsMatch("firered_vanilla", NATIVE_FIRERED_REV1)
    /** Its SaveBlock1 is at a fixed address. */
    @Test fun aVarAloneMatchesTheSampleInSapphire() = varsMatch("sapphire_rev1", NATIVE_SAPPHIRE)
    @Test fun aVarAloneMatchesTheSampleInHeartAndSoul() = varsMatch("heart_and_soul", NATIVE_HEART_AND_SOUL)

    /** A DS game's count is a byte of its save block: with 77 steps put there, both reads give 77. */
    private fun stepsMatch(fixture: String, base: Long, sample: (MemoryReader) -> Int?, alone: (MemoryReader) -> Int?) {
        val r = FixtureMemoryReader.load(fixture)
        val walking = object : MemoryReader {
            override fun readCoreMemory(address: Long, length: Int) = r.readCoreMemory(address, length).also {
                if (base in address until address + length) it[(base - address).toInt()] = 77
            }
        }
        assertEquals(77, sample(walking))
        assertEquals(77, alone(walking))
    }

    @Test fun theStepsAloneMatchTheSampleInHeartGoldAndPlatinum() {
        for ((fixture, cfg) in listOf("heartgold" to GEN4_HEARTGOLD_US, "platinum" to GEN4_PLATINUM_US)) {
            val save = FixtureMemoryReader.load(fixture).readCoreMemory(cfg.saveDataPtr, 4)
                .foldRight(0L) { b, all -> all shl 8 or (b.toLong() and 0xFF) }
            stepsMatch(fixture, save + cfg.bodyOff + cfg.repelStepsOff!!,
                { readGen4Telemetry(it, cfg).repelSteps }, { readGen4RepelSteps(it, cfg) })
        }
    }

    @Test fun theStepsAloneMatchTheSampleInBlackAndBlack2() {
        for ((fixture, cfg) in listOf("black" to GEN5_BLACK, "black2" to GEN5_BLACK2)) {
            val r = FixtureMemoryReader.load(fixture)
            stepsMatch(fixture, gen5Image({ a, n -> r.readCoreMemory(a, n) }, cfg) + cfg.repelStepsOff!!,
                { readGen5Telemetry(it, cfg).repelSteps }, { readGen5RepelSteps(it, cfg) })
        }
    }
}
