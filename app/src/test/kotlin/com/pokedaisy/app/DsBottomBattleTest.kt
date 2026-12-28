package com.pokedaisy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BUSY
import com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT
import com.pokedaisy.app.companion.data.GameField

/** Two screens, a DS battle's bag / party: the touch screen comes up over the companion and goes again after. */
class DsBottomBattleTest {
    @Test fun theGamesPartyTakesTheDisplayAndGivesItBack() {
        val d = DsBottomBattle()
        assertNull(d.next(screenUp = false, showingCompanion = true))   // the action menu
        assertEquals(false, d.next(screenUp = true, showingCompanion = true))   // POKEMON: the touch screen
        assertNull(d.next(screenUp = true, showingCompanion = false))   // still up: nothing every sample
        assertEquals(true, d.next(screenUp = false, showingCompanion = false))   // closed: the companion back
    }

    @Test fun aPlayerOnTheTouchScreenIsLeftThere() {
        val d = DsBottomBattle()
        assertNull(d.next(screenUp = true, showingCompanion = false))
        assertNull(d.next(screenUp = false, showingCompanion = false))
    }

    @Test fun thePlayersOwnSwitchWhileItsUpStays() {
        val d = DsBottomBattle()
        assertEquals(false, d.next(screenUp = true, showingCompanion = true))
        assertNull(d.next(screenUp = true, showingCompanion = true))   // they went back to the companion: left alone
        assertNull(d.next(screenUp = false, showingCompanion = true))   // and it's already showing
    }

    // Platinum headless, a level-up with four moves known: the YES / NO read TOUCH, the forget list TOUCH + TOUCH_FADES, with
    // a gap of about a second between them in which neither reads.
    @Test fun aMoveLearningPromptIsTheTouchScreensAndBridgesItsGaps() {
        val yesNo = GameField.BATTLE or GameField.TOUCH
        val list = yesNo or GameField.TOUCH_FADES
        assertTrue(DsBottomBattle.asksOnTouchScreen(yesNo, BATTLE_INPUT_BUSY))
        assertTrue(DsBottomBattle.asksOnTouchScreen(list, BATTLE_INPUT_BUSY))
        val d = DsBottomBattle()
        assertTrue(d.wantsTouchScreen(screenUp = false, prompt = true, nowMs = 10_000))
        assertTrue(d.wantsTouchScreen(screenUp = false, prompt = false, nowMs = 11_000))
        assertFalse(d.wantsTouchScreen(screenUp = false, prompt = false, nowMs = 12_001))
    }

    // A double battle's "who does this hit" reads TOUCH as the prompts do: the touch screen went over the companion's own picker.
    @Test fun aDoubleBattlesTargetStaysOnTheCompanionThatPicksIt() {
        val target = GameField.BATTLE or GameField.TOUCH
        assertFalse(DsBottomBattle.asksOnTouchScreen(target, BATTLE_INPUT_TARGET_SELECT, picksTargets = true))
        assertTrue(DsBottomBattle.asksOnTouchScreen(target, BATTLE_INPUT_TARGET_SELECT))
        // A triple's reads BUSY: the touch screen's, as before.
        assertTrue(DsBottomBattle.asksOnTouchScreen(target, BATTLE_INPUT_BUSY, picksTargets = true))
    }

    @Test fun theCommandsMovesPartyAndFieldAreNotPrompts() {
        assertFalse(DsBottomBattle.asksOnTouchScreen(GameField.BATTLE or GameField.TOUCH or GameField.TOUCH_BATTLE_MENU, BATTLE_INPUT_BUSY))
        assertFalse(DsBottomBattle.asksOnTouchScreen(GameField.BATTLE, BATTLE_INPUT_BUSY))
        assertFalse(DsBottomBattle.asksOnTouchScreen(GameField.TOUCH, BATTLE_INPUT_BUSY))
        // The party the companion steers is read by its own state, so its touch bit doesn't pull the display over.
        assertFalse(DsBottomBattle.asksOnTouchScreen(GameField.BATTLE or GameField.TOUCH or GameField.TOUCH_FADES, BATTLE_INPUT_PARTY_OPEN))
    }

    /** [runs] of (frames, field bits) at 60 a second, read every 100 ms as the activity does: each change of what the
     * display shows, as (ms, companion), starting on the companion. */
    private fun replay(vararg runs: Pair<Int, Int>): List<Pair<Long, Boolean>> {
        val bits = runs.flatMap { (n, b) -> List(n) { b } }
        val d = DsBottomBattle()
        var companion = true
        val changes = mutableListOf<Pair<Long, Boolean>>()
        var ms = 0L
        while (ms * 60 / 1000 < bits.size) {
            val only = d.onlyOnTouchScreen(bits[(ms * 60 / 1000).toInt()], ms)
            d.next(d.wantsTouchScreen(screenUp = false, prompt = only, nowMs = ms), companion)?.let {
                companion = it
                changes += ms to it
            }
            ms += 100
        }
        return changes
    }

    // HeartGold headless, the player's save from power on: the logos, the title, CONTINUE (the top screen black, all of it on
    // the touch screen: a Retroid Duo player saw a black screen under their companion), the field.
    @Test fun heartGoldsMainMenuIsTheTouchScreensUntilTheField() {
        val changes = replay(
            249 to 0x18001, 178 to 0x8801, 42 to 0x18001, 132 to 0x8801, 32 to 0x18001, 2 to 0x10001, 222 to 0x1, 4 to 0x18001,
            118 to 0x1, 39 to 0x18001, 150 to 0x8801, 72 to 0x18001, 1 to 0x18003, 81 to 0x18083, 6 to 0x1818B, 11 to 0x18B,
            557 to 0x181,
        )
        assertEquals(listOf(false, true), changes.map { it.second })
        assertTrue("up with the first logo: $changes", changes[0].first in 4_900..5_100)
        assertTrue("back two seconds into the field: $changes", changes[1].first in 22_500..22_800)
    }

    // HeartGold's bag from the X menu and back (headless): its fades leave the top screen blank for 16 frames.
    @Test fun aMenusFadeLeavesTheCompanionAlone() {
        assertEquals(emptyList<Pair<Long, Boolean>>(), replay(
            149 to 0x181, 128 to 0x98B, 2 to 0x1898B, 60 to 0x18A03, 16 to 0x8A03, 74 to 0xA03, 16 to 0x8A03, 10 to 0x18A03,
            74 to 0x18883, 6 to 0x1898B, 129 to 0x98B, 149 to 0x181,
        ))
    }

    // Its phrase picker leaves the top screen a plain yellow (PD-ERKNB5's 0x8A03), and the companion is back after it.
    @Test fun aPageWithNothingOnTopIsTheTouchScreens() {
        assertEquals(listOf(false, true), replay(60 to 0x181, 600 to 0x8A03, 300 to 0x181).map { it.second })
    }

    // Platinum's and Black 2's main menus are on the top screen, the touch screen blank.
    @Test fun aMainMenuOnTheTopScreenLeavesTheCompanion() {
        assertEquals(emptyList<Pair<Long, Boolean>>(), replay(250 to 0x1, 117 to 0x18001, 172 to 0x10001, 45 to 0x18001, 600 to 0x181))
    }

    // A double battle's switch only where its party screen is read (HeartGold's: gen4DoublePlayed); else the game's party shows.
    @Test fun aDoubleBattlesPartyIsTheCompanionsWhereItsRead() {
        assertTrue(DsBottomBattle.companionSwitches(mapped = true, doubleBattle = false, doublePlayed = false))
        assertTrue(DsBottomBattle.companionSwitches(mapped = true, doubleBattle = true, doublePlayed = true))
        assertFalse(DsBottomBattle.companionSwitches(mapped = true, doubleBattle = true, doublePlayed = false))
        assertFalse(DsBottomBattle.companionSwitches(mapped = false, doubleBattle = true, doublePlayed = true))
    }

    @Test fun theStartMenuHoldsTheDisplayUntilTheFieldIsBack() {
        val field = GameField.KNOWN or GameField.SCREEN
        val menu = field or GameField.LOCKED or GameField.TOUCH or GameField.OVERWORLD_TOUCH
        val screen = GameField.KNOWN or GameField.MENU or GameField.LOCKED or GameField.TOUCH
        val d = DsBottomBattle()
        assertFalse(d.overworldHoldsTouchScreen(field, 0))
        assertTrue(d.overworldHoldsTouchScreen(menu, 100))
        assertTrue(d.overworldHoldsTouchScreen(screen, 5_000))
        // A text box one of its screens left on the overworld.
        assertTrue(d.overworldHoldsTouchScreen(field or GameField.LOCKED or GameField.TEXT, 9_000))
        assertTrue(d.overworldHoldsTouchScreen(field, 9_100))
        assertTrue(d.overworldHoldsTouchScreen(menu, 9_200))
        assertTrue(d.overworldHoldsTouchScreen(field, 9_300))
        assertFalse(d.overworldHoldsTouchScreen(field, 9_300 + DsBottomBattle.FIELD_MS))
    }

    @Test fun aScriptsTouchScreenAndABattleAreNotTheStartMenus() {
        val script = GameField.KNOWN or GameField.SCREEN or GameField.LOCKED or GameField.TOUCH
        val d = DsBottomBattle()
        assertFalse(d.overworldHoldsTouchScreen(script, 0))
        assertTrue(d.overworldHoldsTouchScreen(script or GameField.OVERWORLD_TOUCH, 100))
        // Sweet Scent, a rod from the bag: the battle's own rules take over.
        assertFalse(d.overworldHoldsTouchScreen(GameField.KNOWN or GameField.BATTLE or GameField.LOCKED, 200))
    }

    @Test fun aScriptsQuestionHoldsTheDisplayUntilTheScriptEnds() {
        val field = GameField.KNOWN or GameField.SCREEN
        val text = field or GameField.LOCKED or GameField.TEXT
        val question = text or GameField.TOUCH or GameField.OVERWORLD_TOUCH
        val d = DsBottomBattle()
        assertFalse(d.overworldHoldsTouchScreen(text, 0))
        assertTrue(d.overworldHoldsTouchScreen(question, 1_000))
        // The answer's text, then the player free to walk.
        assertTrue(d.overworldHoldsTouchScreen(text, 8_000))
        assertTrue(d.overworldHoldsTouchScreen(field, 9_000))
        assertFalse(d.overworldHoldsTouchScreen(field, 9_000 + DsBottomBattle.FIELD_MS))
        // The next character who only talks leaves the companion up.
        assertFalse(d.overworldHoldsTouchScreen(text, 10_000))
    }

    @Test fun noPromptNoHold() {
        assertFalse(DsBottomBattle().wantsTouchScreen(screenUp = false, prompt = false, nowMs = 0))
    }
}
