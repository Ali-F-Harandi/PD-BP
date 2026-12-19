package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
import com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
import org.junit.Assert.assertEquals
import org.junit.Test

/** The battle corner's picks against a simulated battle whose menu drops the first tap while it slides in (as Sun / Moon's
 * did headless): each pick is tapped again until the battle answers. */
class N3dsBattleTapsTest {
    /** A battle on its command menu: a tap on FIGHT opens the moves, one on a move starts the turn, but [drop] taps on
     * each menu are lost first. */
    private class Battle(val layout: N3dsBattleTaps.Layout, var drop: Int) {
        @Volatile var state = BATTLE_INPUT_ACTION_SELECT
        val taps = ArrayList<Pair<Int, Int>>()
        private var dropped = 0
        fun touch(down: Boolean, x: Int, y: Int) {
            if (!down) return
            synchronized(taps) { taps += x to y }
            if (dropped < drop) { dropped++; return }
            dropped = 0
            state = when {
                state == BATTLE_INPUT_ACTION_SELECT && (x to y) == layout.actions[0] -> BATTLE_INPUT_MOVE_SELECT
                state == BATTLE_INPUT_ACTION_SELECT && (x to y) == layout.actions[2] && layout.party != null -> BATTLE_INPUT_PARTY_OPEN
                state == BATTLE_INPUT_PARTY_OPEN && (x to y) == layout.switchPlate -> BATTLE_INPUT_NONE
                state == BATTLE_INPUT_ACTION_SELECT -> BATTLE_INPUT_NONE
                state == BATTLE_INPUT_MOVE_SELECT && (x to y) == layout.cancel -> BATTLE_INPUT_ACTION_SELECT
                state == BATTLE_INPUT_MOVE_SELECT && (x to y) in layout.moves -> BATTLE_INPUT_NONE
                else -> state
            }
        }
    }

    private fun play(drop: Int, layout: N3dsBattleTaps.Layout = N3dsBattleTaps.SM, pick: (N3dsBattleTaps) -> Unit): Battle {
        val b = Battle(layout, drop)
        val taps = N3dsBattleTaps({ b.state }, b::touch, layout)
        pick(taps)
        Thread.sleep(50)
        while (taps.busy) Thread.sleep(20)
        return b
    }

    @Test fun aMoveWhoseTapsWereDroppedIsTappedAgain() {
        val b = play(1) { it.selectMove(2) }
        assertEquals(BATTLE_INPUT_NONE, b.state)
        assertEquals(listOf(N3dsBattleTaps.SM.actions[0], N3dsBattleTaps.SM.actions[0], N3dsBattleTaps.SM.moves[2], N3dsBattleTaps.SM.moves[2]), b.taps)
    }

    @Test fun aTakenTapIsntRepeated() {
        val b = play(0) { it.selectAction(3) }
        assertEquals(BATTLE_INPUT_NONE, b.state)
        assertEquals(listOf(N3dsBattleTaps.SM.actions[3]), b.taps)
    }

    @Test fun aBattleThatNeverAnswersGetsThreeTaps() {
        val b = play(99) { it.selectAction(3) }
        assertEquals(BATTLE_INPUT_ACTION_SELECT, b.state)
        assertEquals(3, b.taps.size)
    }

    @Test fun aSwitchPressesPokemonThePlaceAndSwitch() {
        val xy = N3dsBattleTaps.XY
        val b = play(0, xy) { it.switchTo { 2 } }
        assertEquals(BATTLE_INPUT_NONE, b.state)
        assertEquals(listOf(xy.actions[2], xy.party!![2], xy.switchPlate), b.taps)
    }

    /** A SWITCH tapped while its panel was still fading in (Moon's, black for half a second) is tapped again. */
    @Test fun aSwitchTappedTooEarlyIsTappedAgain() {
        val sm = N3dsBattleTaps.SM
        var state = BATTLE_INPUT_ACTION_SELECT
        val tapped = ArrayList<Pair<Int, Int>>()
        val taps = N3dsBattleTaps({ state }, { down, x, y ->
            if (down) {
                tapped += x to y
                if ((x to y) == sm.actions[2]) state = BATTLE_INPUT_PARTY_OPEN
                if (tapped.count { it == sm.switchPlate } == 2) state = BATTLE_INPUT_NONE
            }
        }, sm)
        taps.switchTo { 3 }
        Thread.sleep(50)
        while (taps.busy) Thread.sleep(20)
        assertEquals(listOf(sm.actions[2], sm.party!![3], sm.switchPlate, sm.switchPlate), tapped)
    }

    @Test fun aSwitchToTheOneOutOrNobodyPressesNothing() {
        assertEquals(emptyList<Pair<Int, Int>>(), play(0, N3dsBattleTaps.XY) { it.switchTo { 0 } }.taps)
        assertEquals(emptyList<Pair<Int, Int>>(), play(0, N3dsBattleTaps.XY) { it.switchTo { null } }.taps)
    }

    /** Every 3DS game has the pick: six places on the touch screen and the plate that sends one out. */
    @Test fun everyGameSwitches() {
        for (layout in listOf(N3dsBattleTaps.XY, N3dsBattleTaps.ORAS, N3dsBattleTaps.SM)) {
            assertEquals(true, N3dsBattleTaps({ BATTLE_INPUT_ACTION_SELECT }, { _, _, _ -> }, layout).canSwitch)
            assertEquals(6, layout.party!!.toSet().size)
            for ((x, y) in layout.party!! + layout.switchPlate!!) assertEquals(true, x in 0..319 && y in 0..239)
            val b = play(0, layout) { it.switchTo { 5 } }
            assertEquals(listOf(layout.actions[2], layout.party!![5], layout.switchPlate), b.taps)
        }
    }

    /** A double battle's second one: the command menu's way back, tapped once; nothing for the first. */
    @Test fun theSecondOfTwoGoesBackToTheFirst() {
        for ((second, want) in listOf(true to listOf(N3dsBattleTaps.SM.secondBack), false to emptyList())) {
            val tapped = ArrayList<Pair<Int, Int>>()
            val taps = N3dsBattleTaps({ BATTLE_INPUT_ACTION_SELECT }, { down, x, y -> if (down) synchronized(tapped) { tapped += x to y } },
                N3dsBattleTaps.SM, second = { second })
            taps.back()
            Thread.sleep(50)
            while (taps.busy) Thread.sleep(20)
            assertEquals(want, tapped)
        }
    }

    /** The party screen's order: the one out first, a switch trading two places (Omega Ruby headless, 2026-12-15). */
    @Test fun thePartyScreensOrderFollowsTheSwitches() {
        val o = N3dsPartyOrder()
        val list = listOf(10, 20, 30, 40)
        o.update(list, listOf(10))
        assertEquals(list, o.order)
        o.update(list, listOf(30))
        assertEquals(listOf(30, 20, 10, 40), o.order)
        o.update(list, listOf(20))
        assertEquals(listOf(20, 30, 10, 40), o.order)
        assertEquals(2, o.slotOf(10))
        // A state loaded mid-battle with the third one out: it goes first.
        val fresh = N3dsPartyOrder()
        fresh.update(list, listOf(30))
        assertEquals(listOf(30, 20, 10, 40), fresh.order)
        // Another battle's party starts over.
        o.update(listOf(50, 60), listOf(50))
        assertEquals(listOf(50, 60), o.order)
        // A double battle: the two out in the first two places, a switch of either trading with its new one's place.
        val two = N3dsPartyOrder()
        two.update(list, listOf(10, 20))
        assertEquals(list, two.order)
        two.update(list, listOf(10, 40))
        assertEquals(listOf(10, 40, 30, 20), two.order)
        two.update(list, listOf(30, 40))
        assertEquals(listOf(30, 40, 10, 20), two.order)
        // One that isn't in the party (a partner's): nothing moves.
        two.update(list, listOf(30, 99))
        assertEquals(listOf(30, 40, 10, 20), two.order)
    }
}
