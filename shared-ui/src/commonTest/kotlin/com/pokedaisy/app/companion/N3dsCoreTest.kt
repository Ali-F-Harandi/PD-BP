package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** 3DS CORE: Azahar by default; AZAHAR RF offered and run only where it can run (an Adreno GPU, the build has it). */
class N3dsCoreTest {
    @AfterTest fun reset() { N3dsCore.rfRuns = false }

    @Test fun azaharByDefault() {
        assertEquals(N3dsCore.AZAHAR, Prefs(PrefsCompanionSettingsTest.Store()).n3dsCore)
        assertEquals(N3dsCore.AZAHAR, N3dsCore.of(7))
    }

    @Test fun rfOnlyWhereItRuns() {
        assertEquals(listOf(N3dsCore.AZAHAR), N3dsCore.offered(rf = false))
        assertEquals(listOf(N3dsCore.AZAHAR, N3dsCore.AZAHAR_RF), N3dsCore.offered(rf = true))
        // A saved AZAHAR RF on a device where it can't run plays on Azahar.
        assertEquals(N3dsCore.AZAHAR, N3dsCore.AZAHAR_RF.runs(rf = false))
        assertEquals(N3dsCore.AZAHAR_RF, N3dsCore.AZAHAR_RF.runs(rf = true))
    }

    @Test fun keptByItsId() {
        val prefs = Prefs(PrefsCompanionSettingsTest.Store())
        prefs.n3dsCore = N3dsCore.AZAHAR_RF
        assertEquals(N3dsCore.AZAHAR_RF, prefs.n3dsCore)
        N3dsCore.rfRuns = false
        assertEquals(N3dsCore.AZAHAR, prefs.n3dsCore.runs())
    }
}
