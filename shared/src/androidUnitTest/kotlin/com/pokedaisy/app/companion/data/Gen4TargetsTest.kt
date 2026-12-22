package com.pokedaisy.app.companion.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The boxes BATTLE BUTTONS' target picker lights must be the ones the game lights, or a tap lands on a box the game
 * ignores. Each case was put in front of HeartGold and Origin HeartGold headless (nds_dump, a move poked into the slot).
 */
class Gen4TargetsTest {
    private val foes = listOf(TARGET_FOE_LEFT, TARGET_FOE_RIGHT)

    @Test
    fun `retail ranges, from the left Pokemon`() {
        assertEquals(foes + TARGET_PLAYER_RIGHT to false, gen4TargetBoxes(RANGE_SINGLE_TARGET, 0))
        assertEquals(foes to true, gen4TargetBoxes(RANGE_ADJACENT_OPPONENTS, 0))
        assertEquals(foes + TARGET_PLAYER_RIGHT to true, gen4TargetBoxes(RANGE_ALL_ADJACENT, 0))
        assertEquals(listOf(TARGET_PLAYER_LEFT) to false, gen4TargetBoxes(RANGE_USER, 0))
        assertEquals(listOf(TARGET_PLAYER_LEFT) to false, gen4TargetBoxes(RANGE_SINGLE_TARGET_SPECIAL, 0))
        assertEquals(listOf(TARGET_PLAYER_LEFT) to false, gen4TargetBoxes(RANGE_RANDOM_OPPONENT, 0))
        assertEquals(listOf(TARGET_PLAYER_LEFT, TARGET_PLAYER_RIGHT) to true, gen4TargetBoxes(RANGE_USER_SIDE, 0))
        assertEquals(foes + listOf(TARGET_PLAYER_LEFT, TARGET_PLAYER_RIGHT) to true, gen4TargetBoxes(RANGE_FIELD, 0))
        assertEquals(foes to true, gen4TargetBoxes(RANGE_OPPONENT_SIDE, 0))
        assertEquals(listOf(TARGET_PLAYER_RIGHT) to false, gen4TargetBoxes(RANGE_ALLY, 0))
        assertEquals(listOf(TARGET_PLAYER_LEFT, TARGET_PLAYER_RIGHT) to false, gen4TargetBoxes(RANGE_SINGLE_TARGET_USER_SIDE, 0))
    }

    @Test
    fun `the right Pokemon's partner is on the left`() {
        assertEquals(foes + TARGET_PLAYER_LEFT to false, gen4TargetBoxes(RANGE_SINGLE_TARGET, 1))
        assertEquals(listOf(TARGET_PLAYER_RIGHT) to false, gen4TargetBoxes(RANGE_USER, 1))
        assertEquals(listOf(TARGET_PLAYER_LEFT) to false, gen4TargetBoxes(RANGE_ALLY, 1))
    }

    @Test
    fun `Origin's own target numbers`() {
        assertEquals(foes + TARGET_PLAYER_RIGHT to false, originTargetBoxes(0, 0))  // Tackle
        assertEquals(listOf(TARGET_PLAYER_LEFT, TARGET_PLAYER_RIGHT) to false, originTargetBoxes(1, 0))  // Acupressure
        assertEquals(listOf(TARGET_PLAYER_RIGHT) to false, originTargetBoxes(2, 0))  // Helping Hand
        assertEquals(foes + TARGET_PLAYER_RIGHT to true, originTargetBoxes(4, 0))  // Surf
        assertEquals(foes to true, originTargetBoxes(5, 0))  // Leer
        assertEquals(listOf(TARGET_PLAYER_LEFT) to false, originTargetBoxes(7, 0))  // Swords Dance
        assertEquals(listOf(TARGET_PLAYER_LEFT) to false, originTargetBoxes(9, 0))  // Outrage
        // Counter's kind lit all four in Origin (HeartGold lights only the user).
        assertEquals(foes + listOf(TARGET_PLAYER_LEFT, TARGET_PLAYER_RIGHT) to true, originTargetBoxes(13, 0))
    }

    // The words of a headless double battle's target screen: the panel object's entry per Pokémon holds the move it picked.
    @Test
    fun `Origin's target screen reads the asking Pokemon's move`() {
        val b = GEN4_ORIGIN_HEARTGOLD.managedBattle!!
        fun read(panelId: Long, panelMon: Long): TargetScreen? {
            val words = mapOf(
                b.managerPtr to 0x022C0F78L,
                0x022C0F78L + b.offPanels to 0x0230F860L,
                0x022C0F78L + b.offBattleUi to 0x0230E4F4L,
                0x0230E4F4L + b.offUiHandler to 0x0220368DL,
                0x0230F860L + b.offPanelFn to ORIGIN_MOVES_FN,
                0x0230F860L + b.offPanelId to panelId,
                0x0230F860L + b.offPanelMon to panelMon,
                0x022C0F78L + b.offPlayerObjs to 0x02309FF4L,
                0x022C0F78L + b.offPlayerObjs + 4 to 0x0230A5F4L,
                0x0230F860L + b.offPanelMoves to 0x2151L,
                0x0230F860L + b.offPanelMoves + 12 to 0xE51L,
            )
            val r = object : MemoryReader {
                override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { i ->
                    val a = addr + i
                    ((words[a and 3L.inv()] ?: 0L) shr (8 * (a and 3L).toInt())).toByte()
                }
            }
            return readManagedTargetScreen(r, b, mapOf(33 to 0, 14 to 7))
        }
        // The move panel (id 2) isn't the target screen.
        assertNull(read(2, 0x02309FF4L))
        assertEquals(TargetScreen(33, foes + TARGET_PLAYER_RIGHT, false), read(5, 0x02309FF4L))
        // The second Pokémon's Swords Dance: its own box.
        assertEquals(TargetScreen(14, listOf(TARGET_PLAYER_RIGHT), false), read(5, 0x0230A5F4L))
    }
}
