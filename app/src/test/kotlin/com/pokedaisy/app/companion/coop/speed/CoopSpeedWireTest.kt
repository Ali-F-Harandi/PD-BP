package com.pokedaisy.app.companion.coop.speed

import org.junit.Assert.*
import org.junit.Test

class CoopSpeedWireTest {
    private fun everyKind(): List<SpeedMsg> = buildList {
        for (id in listOf(0, 255)) {
            for (s in CoopSpeedWire.SPEEDS) add(SpeedMsg.Request(id, s))
            add(SpeedMsg.Answer(id, true)); add(SpeedMsg.Answer(id, false))
        }
        add(SpeedMsg.Slowed(true)); add(SpeedMsg.Slowed(false))
        for (s in CoopSpeedWire.SPEEDS) add(SpeedMsg.State(s))
    }

    @Test fun everyMessageRoundTrips() {
        everyKind().forEach { m -> val (t, b) = CoopSpeedWire.encode(m); assertEquals(m, CoopSpeedWire.decode(t, b)) }
    }

    @Test fun refusesSpeedsOffTheList() {
        for (s in listOf(0, 99, 175, 1100, 0xFFFF)) {
            val lo = (s and 0xFF).toByte(); val hi = ((s shr 8) and 0xFF).toByte()
            assertNull("request $s", CoopSpeedWire.decode(CoopSpeedWire.REQUEST, byteArrayOf(1, 3, lo, hi)))
            assertNull("state $s", CoopSpeedWire.decode(CoopSpeedWire.STATE, byteArrayOf(1, lo, hi)))
        }
    }

    @Test fun refusesWrongSizeVersionOrFlag() {
        everyKind().forEach { m ->
            val (t, b) = CoopSpeedWire.encode(m)
            assertNull(CoopSpeedWire.decode(t, b.copyOf(b.size - 1)))
            assertNull(CoopSpeedWire.decode(t, b + 0))
            assertNull(CoopSpeedWire.decode(t, b.copyOf().also { it[0] = 2 }))
        }
        assertNull(CoopSpeedWire.decode(CoopSpeedWire.ANSWER, byteArrayOf(1, 0, 2)))
        assertNull(CoopSpeedWire.decode(CoopSpeedWire.SLOWED, byteArrayOf(1, 2)))
    }

    @Test fun refusesOtherTypes() {
        val b = CoopSpeedWire.encode(SpeedMsg.Slowed(true)).second
        for (t in listOf(0x0400, 0x0405, 0x0301)) assertNull(CoopSpeedWire.decode(t, b))
    }
}
