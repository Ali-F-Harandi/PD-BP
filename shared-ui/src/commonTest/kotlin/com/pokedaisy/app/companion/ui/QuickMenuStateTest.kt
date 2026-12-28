package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.QuickAction
import com.pokedaisy.app.companion.data.Gen2Clock
import kotlin.test.*

/** The QUICK MENU's button: a press opens it for the D-pad + A; letting go never runs anything. */
class QuickMenuStateTest {
    private fun menu(ran: MutableList<QuickAction>) = QuickMenuState().apply {
        items = listOf(QuickAction.PC, QuickAction.BIKE, QuickAction.ROD)
        onRun = { ran += it }
    }

    @Test fun holdMoveRelease_runsNothing() {
        val ran = mutableListOf<QuickAction>()
        val m = menu(ran)
        m.trigger(true)
        m.key(MenuKey.RIGHT)
        m.trigger(false)
        assertEquals(emptyList<QuickAction>(), ran)
        assertTrue(m.open)
    }

    @Test fun tap_staysOpen_thenA() {
        val ran = mutableListOf<QuickAction>()
        val m = menu(ran)
        m.trigger(true)
        m.trigger(false)
        assertTrue(m.open)
        assertEquals(emptyList<QuickAction>(), ran)
        m.key(MenuKey.LEFT)
        m.key(MenuKey.A)
        assertEquals(listOf(QuickAction.ROD), ran)
        assertFalse(m.open)
    }

    @Test fun buttonAgainOrB_closes() {
        val m = menu(mutableListOf())
        m.trigger(true); m.trigger(false)
        m.trigger(true)
        assertFalse(m.open)
        m.trigger(false)
        m.trigger(true); m.trigger(false)
        m.key(MenuKey.B)
        assertFalse(m.open)
    }

    @Test fun dimmedTile_staysOpen() {
        val ran = mutableListOf<QuickAction>()
        val m = menu(ran)
        m.blocked = { if (it == QuickAction.PC) "Not during a battle" else null }
        m.trigger(true); m.trigger(false)
        m.key(MenuKey.A)
        assertTrue(m.open)
        assertEquals(emptyList<QuickAction>(), ran)
    }

    @Test fun ring_stickPointsAtATile_thenA() {
        val ran = mutableListOf<QuickAction>()
        val m = menu(ran)
        m.ring = true
        m.trigger(true)
        // Three tiles: PC at the top, BIKE lower right, ROD lower left.
        m.aim(-0.8f, 0.6f)
        assertEquals(2, m.index)
        m.trigger(false)
        assertEquals(emptyList<QuickAction>(), ran)
        m.key(MenuKey.A)
        assertEquals(listOf(QuickAction.ROD), ran)
    }

    @Test fun repel_oneKindUsedAtOnce_severalAsked() {
        val used = mutableListOf<Int>()
        val m = QuickMenuState().apply {
            items = listOf(QuickAction.REPEL)
            onRepel = { used += it }
        }
        m.repelKinds = listOf(84)
        m.trigger(true); m.trigger(false)
        m.key(MenuKey.A)
        assertEquals(listOf(84), used)
        assertFalse(m.open)
        m.repelKinds = listOf(86, 83, 84)
        m.trigger(true); m.trigger(false)
        m.key(MenuKey.A)
        assertTrue(m.open)
        assertEquals(listOf(86, 83, 84), m.repels)
        m.key(MenuKey.DOWN)
        m.key(MenuKey.A)
        assertEquals(listOf(84, 83), used)
        assertFalse(m.open)
    }

    /** A pick from a list closes it at once ([QuickMenuState.gone]: no tiles flashing back before the flight); B doesn't. */
    @Test fun listPick_closesAtOnce() {
        val used = mutableListOf<Int>()
        val m = QuickMenuState().apply {
            items = listOf(QuickAction.REPEL)
            onRepel = { used += it }
        }
        m.repelKinds = listOf(86, 83)
        m.trigger(true)
        m.key(MenuKey.A)
        m.key(MenuKey.A)
        assertEquals(listOf(86), used)
        assertTrue(m.gone)
        m.trigger(true)
        assertFalse(m.gone)
        m.key(MenuKey.B)
        assertFalse(m.open)
        assertFalse(m.gone)
    }

    /** CLOCK: its first list, then the weekdays or the hours on what it is now; B goes back one list at a time. */
    @Test fun clock_picksADayAnHourOrTheDevicesTime() {
        val set = mutableListOf<Gen2Clock.Pick>()
        // A Friday, 20:15.
        val reading = Gen2Clock.Reading(21 * 86_400L, 5 * 86_400L + 20 * 3600L + 15 * 60)
        fun opened(single: Boolean) = QuickMenuState(single).apply {
            onRun = { startClock(reading) }
            onClock = { set += it }
            start(QuickAction.CLOCK, emptyList())
        }
        val m = opened(single = true)
        assertTrue(m.open && m.listing)
        m.key(MenuKey.A)
        assertEquals(ClockPage.DAY, m.clockPage)
        assertEquals(4, m.pickIndex)
        m.key(MenuKey.B)
        assertTrue(m.open && m.listing)
        assertNull(m.clockPage)
        m.key(MenuKey.DOWN); m.key(MenuKey.A)
        assertEquals(Gen2Clock.Pick.Hour(20), ClockPage.HOUR.picks[m.pickIndex])
        m.key(MenuKey.B); m.key(MenuKey.B)
        assertFalse(m.open)
        assertTrue(set.isEmpty())
        opened(true).apply { key(MenuKey.A); key(MenuKey.DOWN); key(MenuKey.A); assertFalse(open) }
        opened(false).apply { key(MenuKey.UP); key(MenuKey.A); assertFalse(open) }
        assertEquals(listOf(Gen2Clock.Pick.Day(6), Gen2Clock.Pick.Device), set)
    }

    /** HEAL asks first: NO goes back to the tiles, YES heals and closes at once. */
    @Test fun heal_asksFirst() {
        val ran = mutableListOf<QuickAction>()
        val m = QuickMenuState().apply {
            items = listOf(QuickAction.HEAL)
            onRun = { ran += it }
        }
        m.trigger(true)
        m.key(MenuKey.A)
        assertEquals(QuickAction.HEAL, m.confirm)
        assertTrue(ran.isEmpty())
        m.key(MenuKey.RIGHT)
        m.key(MenuKey.A)
        assertTrue(m.open)
        assertEquals(null, m.confirm)
        assertTrue(ran.isEmpty())
        m.key(MenuKey.A)
        m.key(MenuKey.A)
        assertEquals(listOf(QuickAction.HEAL), ran)
        assertFalse(m.open)
        assertTrue(m.gone)
    }

    private fun grid(n: Int, cols: Int) = QuickMenuState().apply {
        items = QuickAction.entries.take(n)
        this.cols = cols
        trigger(true)
    }

    @Test fun grid_upAndDownMoveBetweenRows() {
        // 5 + 4, the short row centred: its tiles sit between the columns above.
        val m = grid(9, 5)
        m.key(MenuKey.RIGHT)
        assertEquals(1, m.index)
        m.key(MenuKey.DOWN)
        assertEquals(5, m.index)
        // Back up to where it came from, not to the nearest of the short row's place.
        m.key(MenuKey.UP)
        assertEquals(1, m.index)
        // Past the first row: round to the last.
        m.key(MenuKey.UP)
        assertEquals(5, m.index)
        m.key(MenuKey.RIGHT)
        assertEquals(6, m.index)
    }

    @Test fun grid_downKeepsItsColumn() {
        val m = grid(12, 4)
        m.key(MenuKey.LEFT)
        assertEquals(11, m.index)
        for (at in listOf(3, 7, 11)) {
            m.key(MenuKey.DOWN)
            assertEquals(at, m.index)
        }
    }

    @Test fun grid_oneRow_upAndDownStay() {
        val m = grid(4, 4)
        m.key(MenuKey.RIGHT)
        m.key(MenuKey.DOWN)
        m.key(MenuKey.UP)
        assertEquals(1, m.index)
    }

    @Test fun ring_upAndDownStepRound() {
        val m = grid(9, 5)
        m.ring = true
        m.key(MenuKey.DOWN)
        assertEquals(1, m.index)
        // No room for the ring: the grid stands in.
        m.ringRoom = false
        m.key(MenuKey.DOWN)
        assertEquals(5, m.index)
    }

    @Test fun ring_holdsTwelve() {
        val all = QuickAction.entries.toList()
        val ring = com.pokedaisy.app.companion.ringActions(all)
        assertEquals(com.pokedaisy.app.companion.RING_MAX, ring.size)
        assertEquals(ring.sortedBy { it.ordinal }, ring)
        assertTrue(QuickAction.HUD in ring && QuickAction.PC in ring && QuickAction.SOFT_RESET !in ring)
        assertEquals(all.take(12), com.pokedaisy.app.companion.ringActions(all.take(12)))
    }

    @Test fun settings_sayWhenTheRingDoesNotFit() {
        val all = QuickAction.entries.toSet()
        fun rows(limH: Int, shown: Set<QuickAction> = all) = quickMenuRows(
            shown, "L3", com.pokedaisy.app.companion.QuickMenuStyle.RING, true, {}, {}, {}, {},
            room = com.pokedaisy.app.companion.QuickMenuRoom.decode(
                com.pokedaisy.app.companion.QuickMenuRoom(150, 130, 30, 1800, limH, all).encode()),
        )
        val small = rows(300).first { it.label == "STYLE" }
        assertFalse(small.enabled)
        assertEquals("GRID", small.value)
        val big = rows(1700)
        assertEquals("RING", big.first { it.label == "STYLE" }.value)
        assertTrue(big.first { it.label == "SOFT RESET" }.subtitle!!.contains("12"))
        assertNull(big.first { it.label == "PC" }.subtitle)
        // Fewer actions: they all fit.
        assertNull(rows(1700, all.take(12).toSet()).first { it.label == "SOFT RESET" }.subtitle)
    }
}
