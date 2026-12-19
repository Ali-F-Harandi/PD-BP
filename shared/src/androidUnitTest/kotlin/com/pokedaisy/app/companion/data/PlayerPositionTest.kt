package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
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
}
