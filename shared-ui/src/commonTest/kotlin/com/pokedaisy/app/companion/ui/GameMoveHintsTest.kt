package com.pokedaisy.app.companion.ui

import androidx.compose.ui.geometry.Rect
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.lookupMove
import com.pokedaisy.app.companion.i18n.AppLanguage
import com.pokedaisy.app.companion.i18n.L10n
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class GameMoveHintsTest {
    private val rows = moveRowsFor(GameKind.CRYSTAL)!!

    @Test fun ownBoxWithoutExpand() {
        assertEquals(152, moveBoxBorderX(rows, Rect(360f, 0f, 1560f, 1080f), null))
    }

    /** EXPAND at 7.5x on 1920 x 1080: a 256-pixel view, its corner 22 in from the right (pk_wide_gb.c: x 226 of the view),
     * as Crystal's move list showed headless (its right border at view x 228 / 230). */
    @Test fun expandRunsTheBoxIntoTheMargin() {
        assertEquals(226 - 48, moveBoxBorderX(rows, Rect(360f, 0f, 1560f, 1080f), Rect(0f, 0f, 1920f, 1080f)))
    }

    /** A margin too narrow for the corner: the game's own box. */
    @Test fun narrowMarginKeepsTheOwnBox() {
        assertEquals(152, moveBoxBorderX(rows, Rect(40f, 0f, 1240f, 1080f), Rect(0f, 0f, 1280f, 1080f)))
    }

    /** The six Western Game Boy games, not the Japanese carts, the GBA ones or the hacks. */
    @Test fun whichGames() {
        for (g in listOf(GameKind.RED, GameKind.BLUE, GameKind.YELLOW, GameKind.GOLD, GameKind.SILVER, GameKind.CRYSTAL)) {
            assertEquals(rows, moveRowsFor(g, 'E'))
            assertEquals(rows, moveRowsFor(g, 'D'))
            assertNull(moveRowsFor(g, 'J'))
        }
        assertNull(moveRowsFor(GameKind.FIRERED))
        assertNull(moveRowsFor(GameKind.POLISHED_CRYSTAL))
    }

    /** A Chinese screen shows the move's name in Chinese; the tag still goes after the name the cart prints. */
    @Test fun tagFollowsTheCartsName() {
        val game = activeGame
        try {
            activeGame = GameKind.CRYSTAL
            L10n.apply(AppLanguage.ZH.code, null)
            val mv = MoveView(lookupMove(33).name, "NORMAL", pp = 35, power = 40, id = 33)
            assertNotEquals(6, mv.name.length)
            assertEquals(6, printedNameLength(mv))
        } finally {
            activeGame = game
            L10n.apply("EN", null)
        }
    }
}
