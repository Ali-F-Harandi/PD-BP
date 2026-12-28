package com.pokedaisy.app

import com.pokedaisy.app.companion.data.AutoRunPolicy
import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.data.GAMES_WITH_OWN_AUTO_RUN
import com.pokedaisy.app.companion.data.GameField
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.gameRunsByItself
import com.pokedaisy.app.companion.data.wishesV13
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoRunRulesTest {
    /** Under the sea B is what surfaces: flipped while walking, the player came back up at once (GitHub #338). */
    @Test fun leavesBAloneWhileSurfingOrDiving() {
        assertEquals(MgbaCore.FIELD_SURF, EmulatorEngine.AUTO_RUN_BLOCKERS and MgbaCore.FIELD_SURF)
    }

    /** Their own auto-run starts on, so flipping B there walked and B ran. */
    @Test fun leavesGamesThatRunByThemselves() {
        assertTrue(GameKind.SOULGOLD in GAMES_WITH_OWN_AUTO_RUN)
        assertTrue(GameKind.ODYSSEY in GAMES_WITH_OWN_AUTO_RUN)
        // Heart and Soul's AUTORUN option (Legends' too): AUTO-RUN OFF ran and ON walked (Discord, 1.7.1-beta.4).
        assertTrue(GameKind.HEART_AND_SOUL in GAMES_WITH_OWN_AUTO_RUN)
        assertTrue(GameKind.HNS_LEGENDS in GAMES_WITH_OWN_AUTO_RUN)
    }

    /** Wishes of Tomorrow 1.3: each press of B switches its AUTO SPRINT, so AUTO-RUN changed the speed at every start. */
    @Test fun leavesWishesOfTomorrow13Alone() {
        val game = activeGame
        val v13 = wishesV13
        try {
            activeGame = GameKind.WISHES
            wishesV13 = true
            assertTrue(gameRunsByItself)
            assertEquals(CoreKey.RIGHT, AutoRunPolicy.apply(CoreKey.RIGHT, GameField.KNOWN, true, gameRunsByItself))
            wishesV13 = false
            assertFalse(gameRunsByItself)
            activeGame = GameKind.EMERALD
            wishesV13 = true
            assertFalse(gameRunsByItself)
            assertEquals(CoreKey.RIGHT or CoreKey.B, AutoRunPolicy.apply(CoreKey.RIGHT, GameField.KNOWN, true, gameRunsByItself))
            activeGame = GameKind.SOULGOLD
            assertTrue(gameRunsByItself)
        } finally {
            activeGame = game
            wishesV13 = v13
        }
    }
}
