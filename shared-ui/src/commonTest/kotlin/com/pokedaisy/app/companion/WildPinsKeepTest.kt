package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.WildPin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** WILD PIN's UNTIL UNPINNED ([WildPins.keep], [WildPins.observe]): the pin asked for again once each battle is over, never
 * twice for one battle, and let go on UNPIN, another map or ONE BATTLE. */
class WildPinsKeepTest {
    private val asks = mutableListOf<Pair<WildPin.Method, Int>>()
    private var unpins = 0
    private val pin = assertNotNull(WildPin.pin(25, group = 0, num = 10, set = 0,
        slots = WildPin.Slots(0x08001000L, ByteArray(WildPin.BLOCK_BYTES).also { it[0] = 5; it[1] = 7; it[2] = 25 })))
    private val field = SnapshotView(connected = true, game = GameKind.EMERALD, mapGroup = 0, mapNum = 10)
    private val battle = field.copy(inBattle = true)

    private fun start(keep: Boolean) {
        WildPins.load(true, {}, keep) {}
        WildPins.host = WildPins.Host({ m, s -> asks += m to s }, { unpins++; WildPins.setPinned(null) })
        WildPins.setPinned(pin)
    }

    /** The engine takes the pin out as its wild battle starts. */
    private fun battleStarts() {
        WildPins.setPinned(null)
        WildPins.observe(battle)
    }

    @AfterTest fun reset() {
        WildPins.setPinned(null)
        WildPins.host = null
        WildPins.load(true, {})
    }

    @Test fun keptPinComesBackAfterEachBattle() {
        start(keep = true)
        WildPins.observe(field)
        assertEquals(0, asks.size, "still pinned: nothing to ask")
        repeat(3) { round ->
            battleStarts()
            WildPins.observe(battle)
            assertEquals(round, asks.size, "not during the battle")
            WildPins.observe(field)
            WildPins.observe(field)
            assertEquals(round + 1, asks.size, "once after the battle")
            assertEquals(WildPin.Method.LAND to 25, asks.last())
            WildPins.setPinned(pin)
        }
    }

    @Test fun oneBattleLetsItGo() {
        start(keep = false)
        battleStarts()
        WildPins.observe(field)
        assertTrue(asks.isEmpty())
    }

    @Test fun unpinAnotherMapAndOneBattleEndTheKeep() {
        start(keep = true)
        WildPins.toggle(PinControl(WildPin.Method.LAND, 25, pinned = true, blocked = null))
        assertEquals(1, unpins)
        battleStarts(); WildPins.observe(field)
        assertTrue(asks.isEmpty(), "UNPIN ends it")

        start(keep = true)
        battleStarts()
        WildPins.observe(field.copy(mapNum = 11))
        WildPins.observe(field)
        assertTrue(asks.isEmpty(), "another map ends it")

        start(keep = true)
        battleStarts()
        WildPins.setKeep(false)
        WildPins.observe(field)
        assertTrue(asks.isEmpty(), "ONE BATTLE ends it")
    }
}
