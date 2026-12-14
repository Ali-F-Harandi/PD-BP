package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.coop.speed.CoopSpeedActions
import com.pokedaisy.app.companion.coop.speed.CoopSpeedUi
import com.pokedaisy.app.companion.coop.speed.SpeedNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoopSpeedUiTest {
    private class Calls : CoopSpeedActions {
        val log = mutableListOf<String>()
        override fun openPicker() { log += "open" }
        override fun closePicker() { log += "close" }
        override fun request(speed: Int) { log += "request $speed" }
        override fun accept() { log += "accept" }
        override fun decline() { log += "decline" }
        override fun clearNotice() { log += "clear" }
    }

    private val eight = listOf(150, 200, 300, 400, 500, 600, 800, 1000)

    @Test fun labels() {
        assertEquals("1.5x", coopSpeedLabel(150))
        assertEquals("2x", coopSpeedLabel(200))
        assertEquals("10x", coopSpeedLabel(1000))
        assertEquals("1x", coopSpeedLabel(100))
    }

    @Test fun pickerRows() {
        assertEquals(eight, coopSpeedRows(100))
        // STOP (1x) only while a shared speed is on, first.
        assertEquals(listOf(100) + eight, coopSpeedRows(300))
        assertEquals("STOP", coopSpeedRowLabel(100))
        assertEquals("1.5x", coopSpeedRowLabel(150))
    }

    @Test fun noticeTexts() {
        assertEquals("LEAF SAID NO.", speedNoticeText(SpeedNotice.DECLINED, "LEAF"))
        assertEquals("LEAF DIDN'T ANSWER.", speedNoticeText(SpeedNotice.NO_ANSWER, "LEAF"))
    }

    @Test fun askAndWaitTexts() {
        assertEquals("LEAF WANTS 3x SPEED", coopSpeedAskText(300, "LEAF"))
        assertEquals("LEAF WANTS TO STOP FAST FORWARD", coopSpeedAskText(100, "LEAF"))
        assertEquals("WAITING FOR LEAF...", coopSpeedWaitText("LEAF"))
    }

    @Test fun pickerKeys() {
        val keys = CoopSpeedKeys()
        val a = Calls()
        val ui = CoopSpeedUi(picking = true)
        assertTrue(keys.takesKeys(ui))
        keys.sync(ui)
        assertEquals(0, keys.cursor)
        keys.key(ui, MenuKey.DOWN, a)
        keys.key(ui, MenuKey.A, a)
        assertEquals(listOf("request 200"), a.log)
        // UP from the first row wraps to CANCEL.
        keys.key(ui, MenuKey.UP, a)
        keys.key(ui, MenuKey.UP, a)
        assertEquals(eight.size, keys.cursor)
        keys.key(ui, MenuKey.A, a)
        keys.key(ui, MenuKey.B, a)
        assertEquals(listOf("request 200", "close", "close"), a.log)
        // A game button the picker doesn't use still stays away from the game.
        assertTrue(keys.key(ui, MenuKey.START, a))
    }

    @Test fun pickerStartsOnTheSharedSpeed() {
        val keys = CoopSpeedKeys()
        val ui = CoopSpeedUi(shared = 300, picking = true)
        keys.sync(ui)
        assertEquals(coopSpeedRows(300).indexOf(300), keys.cursor)
        val a = Calls()
        repeat(3) { keys.key(ui, MenuKey.UP, a) }
        keys.key(ui, MenuKey.A, a)
        assertEquals(listOf("request 100"), a.log)
    }

    @Test fun askKeys() {
        val keys = CoopSpeedKeys()
        val a = Calls()
        val ui = CoopSpeedUi(asked = 200)
        assertTrue(keys.takesKeys(ui))
        keys.key(ui, MenuKey.A, a)   // starts on YES
        keys.key(ui, MenuKey.LEFT, a)
        keys.key(ui, MenuKey.A, a)
        keys.key(ui, MenuKey.B, a)
        assertEquals(listOf("accept", "decline", "decline"), a.log)
    }

    @Test fun takingKeysLetsGoOfTheGamesOnce() {
        val keys = CoopSpeedKeys()
        var released = 0
        keys.onTakeKeys = { released++ }
        val a = Calls()
        keys.sync(CoopSpeedUi())
        assertEquals(0, released)
        // A key can reach the prompt before the layer's sync: either way, one release per opening.
        keys.key(CoopSpeedUi(picking = true), MenuKey.DOWN, a)
        keys.sync(CoopSpeedUi(picking = true))
        assertEquals(1, released)
        // Picker -> ask: the keys were already the prompt's.
        keys.sync(CoopSpeedUi(asked = 200))
        assertEquals(1, released)
        keys.sync(CoopSpeedUi())
        keys.sync(CoopSpeedUi(asked = 200))
        assertEquals(2, released)
    }

    @Test fun idleTakesNoKeys() {
        val keys = CoopSpeedKeys()
        val a = Calls()
        val waiting = CoopSpeedUi(waitingFor = 200)
        assertFalse(keys.takesKeys(waiting))
        assertFalse(keys.key(waiting, MenuKey.A, a))
        assertTrue(a.log.isEmpty())
    }
}
