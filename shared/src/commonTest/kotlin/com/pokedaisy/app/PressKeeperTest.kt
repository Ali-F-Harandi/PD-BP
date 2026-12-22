package com.pokedaisy.app

import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.data.KeyCodes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class PressKeeperTest {
    private val clock = TestTimeSource()
    private val keeper = PressKeeper(clock = clock)
    private val input = GbaInput()

    private fun tap(bit: Int) { keeper.held(bit); keeper.held(0) }
    private fun reads(n: Int) = List(n) { keeper.tick() }
    private val a = CoreKey.A

    @Test fun aPressBetweenTwoReadsIsSeen() {
        assertEquals(0, keeper.tick())
        tap(a)
        assertEquals(listOf(a, a, a, 0, 0), reads(5))
    }

    @Test fun aLongerPressIsPassedOnAsItIs() {
        keeper.held(a)
        assertEquals(List(10) { a }, reads(10))
        keeper.held(0)
        assertEquals(listOf(0, 0), reads(2))
    }

    @Test fun twoTapsAreTwo() {
        tap(a)
        assertEquals(a, keeper.tick())
        tap(a)
        assertEquals(listOf(a, a, 0, 0, a, a, a, 0), reads(8))
    }

    @Test fun aButtonPressedAgainWhileHeldForTheGameIsLetGoFirst() {
        keeper.held(a)
        reads(5)
        keeper.held(0); keeper.held(a)
        assertEquals(listOf(0, 0, a, a, a, a), reads(6))
    }

    @Test fun aDirectionFlickeringBetweenReadsStaysHeld() {
        keeper.held(CoreKey.LEFT)
        reads(5)
        keeper.held(0); keeper.held(CoreKey.LEFT)
        assertEquals(List(4) { CoreKey.LEFT }, reads(4))
    }

    @Test fun neverBothWaysAtOnce() {
        tap(CoreKey.LEFT)
        assertEquals(CoreKey.LEFT, keeper.tick())
        keeper.held(CoreKey.RIGHT)
        assertEquals(List(4) { CoreKey.RIGHT }, reads(4))
    }

    @Test fun aPressFromBeforeAPauseIsNotForNow() {
        tap(a)
        clock += 400.milliseconds
        assertEquals(listOf(0, 0), reads(2))
        keeper.held(a)
        clock += 400.milliseconds
        assertEquals(a, keeper.tick())
    }

    @Test fun theGamesInputKeepsThePlayersTaps() {
        input.onKey(KeyCodes.BUTTON_A, true); input.onKey(KeyCodes.BUTTON_A, false)
        assertEquals(0, input.mask)
        assertEquals(listOf(a, a, a, 0), List(4) { input.frameMask() })
        input.setAxes(CoreKey.UP); input.setAxes(0)
        assertEquals(listOf(CoreKey.UP, CoreKey.UP, CoreKey.UP, 0), List(4) { input.frameMask() })
    }

    @Test fun aScriptsPressesAreExactAndThePlayersWait() {
        input.onKey(KeyCodes.BUTTON_A, true); input.onKey(KeyCodes.BUTTON_A, false)
        input.setScript(CoreKey.B, exclusive = true)
        assertEquals(CoreKey.B, input.frameMask())
        input.setScript(0, exclusive = true)
        assertEquals(0, input.frameMask())
        input.setScript(0, exclusive = false)
        assertEquals(0, input.frameMask())
    }

    @Test fun nothingIsLeftOnceTheButtonsWentElsewhere() {
        input.onKey(KeyCodes.BUTTON_A, true)
        assertEquals(a, input.frameMask())
        input.releaseAll()
        assertEquals(0, input.frameMask())
    }
}
