package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** 3DS RESOLUTION starts at 1x on a weak device, 3x elsewhere, and a scale the player picked is kept either way. */
class N3dsResolutionDefaultTest {
    @AfterTest fun reset() { DsCore.deviceWeak = false }

    @Test fun weakDeviceStartsAtOneX() {
        assertEquals(1, n3dsResolutionDefault(weak = true))
        assertEquals(3, n3dsResolutionDefault(weak = false))
        DsCore.deviceWeak = true
        assertEquals(1, Prefs(PrefsCompanionSettingsTest.Store()).n3dsResolution)
        DsCore.deviceWeak = false
        assertEquals(3, Prefs(PrefsCompanionSettingsTest.Store()).n3dsResolution)
    }

    @Test fun aPickedScaleIsKept() {
        val store = PrefsCompanionSettingsTest.Store()
        Prefs(store).n3dsResolution = 4
        DsCore.deviceWeak = true
        assertEquals(4, Prefs(store).n3dsResolution)
    }
}
