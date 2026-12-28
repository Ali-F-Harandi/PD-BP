package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_BUSY
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
import com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT
import com.pokedaisy.app.companion.ui.battleButtonIconFits
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BattleButtonsTest {
    private val buttons = BattleButtons()

    @Test fun aPressOnTheMenuTakesThemAndTheTurnGivesThemBack() {
        assertFalse(buttons.press(reachable = true), "no battle menu on the companion")
        buttons.menu = BATTLE_INPUT_ACTION_SELECT
        assertNull(buttons.sync(BATTLE_INPUT_ACTION_SELECT, true), "nothing by itself before the first press")
        assertFalse(buttons.press(reachable = false), "the touch screen is up")
        assertTrue(buttons.press(reachable = true))
        assertFalse(buttons.press(reachable = true), "they're down there already")
        assertNull(buttons.sync(BATTLE_INPUT_MOVE_SELECT, true))
        assertEquals(BattleButtons.Move.RELEASE, buttons.sync(BATTLE_INPUT_BUSY, true))
    }

    @Test fun onceUsedTheyGoDownWithTheNextMenu() {
        buttons.menu = BATTLE_INPUT_ACTION_SELECT
        buttons.press(true)
        buttons.released(byPlayer = false)   // a move picked
        buttons.menu = BATTLE_INPUT_NONE
        assertNull(buttons.sync(BATTLE_INPUT_ACTION_SELECT, true), "the companion's buttons aren't up yet")
        buttons.menu = BATTLE_INPUT_ACTION_SELECT
        assertEquals(BattleButtons.Move.TAKE, buttons.sync(BATTLE_INPUT_ACTION_SELECT, true))
        assertTrue(buttons.held)
    }

    // An iPhone sideways: the icon was drawn on a button with room for the word alone, and the word was cut in half.
    @Test fun aShortButtonKeepsItsWordAndDropsItsIcon() {
        val u = (4 / 3f).dp
        assertFalse(battleButtonIconFits(46.dp, u * 16, frame = 12.dp, unit = u, line = u * 16), "the border counts")
        assertTrue(battleButtonIconFits(46.dp, u * 16, frame = 0.dp, unit = u, line = u * 16), "a button without one")
        assertTrue(battleButtonIconFits(58.dp, u * 16, frame = 12.dp, unit = u, line = u * 16))
        assertFalse(battleButtonIconFits(58.dp, u * 16, frame = 12.dp, unit = u, line = u * 20), "FONT SIZE LARGE")
    }

    // A double battle's "who does this hit": the companion's own picker on a DS game, the game's touch screen on a 3DS one.
    @Test fun aDoubleBattlesTargetKeepsThemOnlyWhereTheCompanionPicksIt() {
        buttons.menu = BATTLE_INPUT_MOVE_SELECT
        buttons.press(true)
        assertEquals(BattleButtons.Move.RELEASE, buttons.sync(BATTLE_INPUT_TARGET_SELECT, true))
        buttons.targets = true
        buttons.press(true)
        assertNull(buttons.sync(BATTLE_INPUT_TARGET_SELECT, true))
        assertTrue(buttons.held)
        assertEquals(BattleButtons.Move.RELEASE, buttons.sync(BATTLE_INPUT_BUSY, true))
    }

    // BATTLE VIEW on INFO, or another tab: the game's touch screen comes up for "who does this hit", or nobody sees it.
    @Test fun theTargetIsTheCompanionsOnlyWithItsButtonsUp() {
        buttons.targets = true
        buttons.sync(BATTLE_INPUT_MOVE_SELECT, true)
        assertFalse(buttons.picksTargets)
        buttons.menu = BATTLE_INPUT_MOVE_SELECT
        buttons.sync(BATTLE_INPUT_MOVE_SELECT, true)
        buttons.menu = BATTLE_INPUT_BUSY   // the frames between the move's tap and the target screen
        buttons.sync(BATTLE_INPUT_BUSY, true)
        buttons.sync(BATTLE_INPUT_TARGET_SELECT, true)
        assertTrue(buttons.picksTargets)
        buttons.targets = false
        assertFalse(buttons.picksTargets)
    }

    @Test fun sentBackOrTouchedTheyWaitForAPress() {
        buttons.menu = BATTLE_INPUT_ACTION_SELECT
        buttons.press(true)
        buttons.released(byPlayer = true)
        assertNull(buttons.sync(BATTLE_INPUT_ACTION_SELECT, true))
        buttons.press(true)
        buttons.released(byPlayer = false)
        buttons.touched()
        assertNull(buttons.sync(BATTLE_INPUT_ACTION_SELECT, true))
    }
}
