package com.pokedaisy.app.companion

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.ui.battleButtonsColumnWidth
import com.pokedaisy.app.companion.data.*
import kotlin.test.*

class BattleOverlayStateTest {
    @Test fun readinessSurvivesQuietReadsButNeverTheEndOfBattle() {
        val state = BattleOverlayState()
        state.observe(true, BATTLE_INPUT_NONE); assertFalse(state.read)
        state.observe(true, BATTLE_INPUT_ACTION_SELECT); assertTrue(state.read)
        state.observe(true, BATTLE_INPUT_NONE); assertTrue(state.read)
        state.observe(false, BATTLE_INPUT_ACTION_SELECT); assertFalse(state.read)
        state.observe(true, BATTLE_INPUT_NONE); assertFalse(state.read)
        state.observe(true, BATTLE_INPUT_MOVE_SELECT); assertTrue(state.read)
    }

    @Test fun onlySupportedSingleBattlesOnLandscapeSingleScreensAreEligible() {
        val battle = SnapshotView(connected = true, game = GameKind.EMERALD, inBattle = true,
            location = LocationView("Test", null, 0, 0, 0, 0))
        assertTrue(battleButtonsWanted(true, true, false, battle))
        assertFalse(battleButtonsWanted(false, true, false, battle))
        assertFalse(battleButtonsWanted(true, false, false, battle))
        assertFalse(battleButtonsWanted(true, true, true, battle))
        for (snapshot in listOf(battle.copy(inBattle = false), battle.copy(connected = false),
            battle.copy(unsupported = true), battle.copy(isDoubleBattle = true), battle.copy(game = null))) {
            assertFalse(battleButtonsWanted(true, true, false, snapshot))
        }
    }

    // The one the first Pokemon makes way for counts as out for the second's pick.
    @Test fun theFirstsSwitchIsTaken() {
        val party = List(4) { MonView(it + 1, "P$it", 5, 10, 10, "", emptyList(), null) }
        val s = SnapshotView(connected = true, inBattle = true, isDoubleBattle = true, party = party, battlePlayer = party.take(2))
        assertEquals(party.take(2), s.takenMons)
        assertEquals(party.take(2) + party[3], s.copy(battleSwitchPick = 3).takenMons)
        assertEquals(party.take(2), s.copy(battleSwitchPick = 9).takenMons)
    }

    // The second Pokemon's RUN is BACK, but only with a first one to go back to.
    @Test fun theSecondGoesBackOnlyToAFirstThatStands() {
        val left = MonView(1, "A", 5, 10, 10, "", emptyList(), null)
        val right = left.copy(species = 2)
        val s = SnapshotView(connected = true, inBattle = true, isDoubleBattle = true, battlePlayer = listOf(left, right),
            battlePlayerIds = listOf(BATTLE_POS_PLAYER_LEFT, BATTLE_POS_PLAYER_RIGHT), battleActiveBattler = BATTLE_POS_PLAYER_RIGHT)
        assertTrue(s.secondGoesBack())
        assertFalse(s.secondGoesBack(BATTLE_POS_PLAYER_LEFT))
        assertFalse(s.copy(battlePlayer = listOf(left.copy(hp = 0), right)).secondGoesBack())
        assertFalse(s.copy(battlePlayer = listOf(right), battlePlayerIds = listOf(BATTLE_POS_PLAYER_RIGHT)).secondGoesBack())
        assertFalse(s.copy(isDoubleBattle = false).secondGoesBack())
        // A 3DS game's: no battler ids.
        assertTrue(s.copy(battlePlayerIds = emptyList()).secondGoesBack())
        assertFalse(s.copy(battlePlayerIds = emptyList(), battlePlayer = listOf(right)).secondGoesBack())
    }

    // BEST on the party screen: in a double never one that can't come in (out already, or the first's own switch).
    @Test fun aDoublesBestSwitchIsOneThatCanComeIn() {
        fun mon(id: Int, power: Int) = MonView(id, "P$id", 5, 10, 10, "", emptyList(), null,
            moves = listOf(MoveView("TACKLE", "NORMAL", 10, power, emptyList())), personality = id.toLong())
        val party = listOf(mon(1, 90), mon(2, 80), mon(3, 70), mon(4, 60))
        val foe = mon(9, 10)
        // One out: staying in may well be best.
        assertEquals(party[0], com.pokedaisy.app.companion.ui.recommendedSwitch(party, foe, party.take(1)))
        assertEquals(party[2], com.pokedaisy.app.companion.ui.recommendedSwitch(party, foe, party.take(2)))
        assertEquals(party[3], com.pokedaisy.app.companion.ui.recommendedSwitch(party, foe, party.take(3)))
    }

    @Test fun tabletKeepsBattleButtonsWhenTheLandscapePictureFillsTheWidth() {
        val unit = 1.5.dp
        assertEquals(96.dp, battleButtonsColumnWidth(0.dp, unit, allowPictureOverlap = true))
        assertEquals(96.dp, battleButtonsColumnWidth(18.dp, unit, allowPictureOverlap = true))
        assertNull(battleButtonsColumnWidth(18.dp, unit, allowPictureOverlap = false))
        assertEquals(100.dp, battleButtonsColumnWidth(100.dp, unit, allowPictureOverlap = false))
    }

    @Test fun actionLaneMovesOffShouldersAndFaceButtonsAndDeclinesAnObstructedScreen() {
        val box = Rect(0f, 0f, 1000f, 500f)
        val controls = listOf(Rect(880f, 10f, 970f, 60f),
            Rect(850f, 200f, 990f, 330f))
        assertEquals(Rect(750f, 0f, 850f, 500f), battleButtonsLane(box, 100f, controls))
        assertEquals(Rect(900f, 0f, 1000f, 500f), battleButtonsLane(box, 100f, emptyList()))
        assertNull(battleButtonsLane(box, 100f, listOf(box)))
        assertEquals(battleButtonsLane(box, 100f, emptyList()), battleButtonsLane(box, 100f,
            listOf(Rect(0f, 600f, 1000f, 700f))))
    }

    @Test fun actionLaneStaysAtTheEdgeBetweenShoulderAndFaceButtons() {
        val rows = Rect(0f, 96f, 1272f, 392f)
        val shoulder = Rect(1168f, 52f, 1264f, 90f)
        val faceButtons = Rect(1116f, 644f, 1264f, 788f)
        assertEquals(Rect(1148f, 96f, 1272f, 392f), battleButtonsLane(rows, 124f, listOf(shoulder, faceButtons)))

        val raisedButton = Rect(1170f, 214f, 1238f, 272f)
        assertEquals(Rect(1046f, 96f, 1170f, 392f), battleButtonsLane(rows, 124f, listOf(shoulder, faceButtons, raisedButton)))
    }

    @Test fun compactActionRowFitsBetweenThePhoneSideControls() {
        val area = Rect(0f, 12f, 2376f, 1068f)
        val controls = listOf(
            Rect(2090f, 38f, 2320f, 137f),
            Rect(2118f, 263f, 2292f, 347f),
            Rect(2031f, 474f, 2379f, 822f),
            Rect(2107f, 958f, 2302f, 1042f),
        )
        assertEquals(Rect(1544f, 137f, 2376f, 263f), battleButtonsRow(area, 832f, 126f, controls))
        assertNull(battleButtonsRow(area, 832f, 126f, controls + Rect(1544f, 0f, 2400f, 1080f)))
    }

    @Test fun settingsSurviveHostRecreationWithoutChangingHudChoices() {
        val store = PrefsCompanionSettingsTest.Store()
        val settings = PrefsCompanionSettingsTest.Settings(Prefs(store))
        settings.setFieldHud(false); settings.setBattleButtons(false)
        val reopened = PrefsCompanionSettingsTest.Settings(Prefs(store))
        assertFalse(reopened.battleButtons); assertFalse(reopened.fieldHud)
        reopened.setBattleButtons(true)
        assertTrue(settings.battleButtons); assertFalse(settings.fieldHud)
    }

    @Test fun undoKeyStaysOffTheTouchControls() {
        val key = Rect(900f, 400f, 1000f, 450f)
        assertTrue(undoKeyClear(key, 1000f, emptyList()))
        // Past the bottom's clear rows: no key.
        assertFalse(undoKeyClear(key, 440f, emptyList()))
        // A touch control under where the fourth key would go (the lane kept only the three buttons clear of it).
        assertFalse(undoKeyClear(key, 1000f, listOf(Rect(950f, 430f, 1050f, 530f))))
        assertTrue(undoKeyClear(key, 1000f, listOf(Rect(950f, 460f, 1050f, 530f))))
    }
}
