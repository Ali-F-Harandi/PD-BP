package com.pokedaisy.app.companion.coop.speed

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedControlTest {
    @Test fun everyControlOpensThePickerWhileLinked() {
        for (c in SpeedControl.values()) assertTrue(c.name, SpeedControlRoute.opensPicker(c, pressed = true, linked = true))
    }

    @Test fun releasesNeverOpenIt() {
        for (c in SpeedControl.values()) {
            assertFalse(c.name, SpeedControlRoute.opensPicker(c, pressed = false, linked = true))
            assertFalse(c.name, SpeedControlRoute.opensPicker(c, pressed = false, linked = false))
        }
    }

    @Test fun nothingChangesSolo() {
        for (c in SpeedControl.values()) assertFalse(c.name, SpeedControlRoute.opensPicker(c, pressed = true, linked = false))
    }
}
