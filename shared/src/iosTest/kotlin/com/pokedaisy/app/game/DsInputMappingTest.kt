package com.pokedaisy.app.game

import com.pokedaisy.app.GbaControls
import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.data.KeyCodes
import com.pokedaisy.app.core.PkApiCore
import platform.GameController.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DsInputMappingTest {
    private fun defaultMaps(): GbaControls.KeyMaps = GbaControls.KeyMaps(
        gba = mapOf(
            KeyCodes.BUTTON_A to CoreKey.A,
            KeyCodes.BUTTON_B to CoreKey.B,
            KeyCodes.BUTTON_X to CoreKey.START,
            KeyCodes.BUTTON_Y to CoreKey.SELECT,
            KeyCodes.BUTTON_L1 to CoreKey.L,
            KeyCodes.BUTTON_R1 to CoreKey.R,
            KeyCodes.BUTTON_START to CoreKey.START,
            KeyCodes.BUTTON_SELECT to CoreKey.SELECT,
        ),
        ds = mapOf(
            KeyCodes.BUTTON_A to CoreKey.A,
            KeyCodes.BUTTON_B to CoreKey.B,
            KeyCodes.BUTTON_X to CoreKey.X,
            KeyCodes.BUTTON_Y to CoreKey.Y,
            KeyCodes.BUTTON_L1 to CoreKey.L,
            KeyCodes.BUTTON_R1 to CoreKey.R,
            KeyCodes.BUTTON_START to CoreKey.START,
            KeyCodes.BUTTON_SELECT to CoreKey.SELECT,
        ),
    )

    @Test
    fun hardwareXyMapToDsKeyBitsOnlyWhenDsModeIsEnabled() {
        val pad = assertNotNull(GCController.controllerWithExtendedGamepad().extendedGamepad)
        val input = GameInput(pads = { listOf(pad) }, loadControls = ::defaultMaps)

        assertFalse(input.ds)
        pad.buttonX.setValue(1f)
        pad.buttonY.setValue(1f)
        input.poll()
        assertEquals(CoreKey.START or CoreKey.SELECT, input.keys())

        // Enabling DS mode quarantines already-held hardware buttons until released.
        input.ds = true
        assertTrue(input.ds)
        input.poll()
        assertEquals(0, input.keys())

        // Releasing and re-pressing maps X/Y to native DS KEY_X / KEY_Y bits.
        pad.buttonX.setValue(0f)
        pad.buttonY.setValue(0f)
        input.poll()
        pad.buttonX.setValue(1f)
        input.poll()
        assertEquals(PkApiCore.KEY_X, input.keys())

        pad.buttonY.setValue(1f)
        input.poll()
        assertEquals(PkApiCore.KEY_X or PkApiCore.KEY_Y, input.keys())

        pad.buttonX.setValue(0f)
        pad.buttonY.setValue(0f)
        input.poll()
        assertEquals(0, input.keys())
    }

    @Test
    fun touchXyBitsFlowThroughGameInputAndClear() {
        val input = GameInput(pads = { emptyList() }, loadControls = ::defaultMaps)
        input.ds = true
        input.touchKeys = PkApiCore.KEY_X or PkApiCore.KEY_Y
        input.poll()
        assertEquals(PkApiCore.KEY_X or PkApiCore.KEY_Y, input.keys())

        input.clearTouch()
        assertEquals(0, input.keys())
    }
}
