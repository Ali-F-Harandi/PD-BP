package com.pokedaisy.app.companion.data

import kotlin.test.*

class BattleIdentityDecodeTest {
    @Test fun mappedLayoutsRetainTheUnsignedPersonalityAlreadyReadForShininess() {
        for (layout in listOf(VANILLA_BATTLE_MON, EXPANSION_BATTLE_MON, SOULGOLD_BATTLE_MON)) {
            val raw = ByteArray(layout.size)
            raw[layout.species] = 64
            val identity = 0xDEADBEEFL
            repeat(4) { raw[layout.personality + it] = (identity shr (8*it)).toByte() }
            assertEquals(identity, assertNotNull(decodeBattleMon(raw, 0, layout)).personality)
        }
        val layout = VANILLA_BATTLE_MON.copy(personality = -1, otId = -1)
        val raw = ByteArray(layout.size); raw[layout.species] = 64
        assertEquals(0L, assertNotNull(decodeBattleMon(raw, 0, layout)).personality)
    }

    private val firstStats = MonStats(List(6) { 1 }, List(6) { 0 }, 0, List(6) { 20 })
    private val secondStats = firstStats.copy(nature = 1)
    private val first = Mon(64, 36, 81, 81, 0, IntArray(4), IntArray(4), personality = 11, stats = firstStats)
    private val second = first.copy(personality = 12, stats = secondStats)
    private val empty = BattleMon(0, 0, 0, 0, 0, 0, 0, IntArray(4), IntArray(4))
    private fun snapshot(identity: Long): SnapshotView {
        val battler = empty.copy(species = 64, level = 36, hp = 81, maxHp = 81, personality = identity)
        return buildSnapshotView(Telemetry(frameCounter = 1, inBattle = true, isDoubleBattle = false,
            mapGroup = 0, mapNum = 0, regionMapSectionId = 0, x = 0, y = 0, facingDirection = 0,
            partyCount = 2, party = listOf(first, second), battleMons = listOf(battler, battler, empty, empty),
            itemCount = 0, items = emptyList()))
    }

    @Test fun snapshotsKeepIdentityAndFindTheCorrectPartyStatsForIdenticalBattlers() {
        val s = snapshot(12)
        assertEquals(12L, s.battlePlayer.single().personality)
        assertEquals(12L, s.battleOpponent.single().personality)
        assertEquals(secondStats, s.battlePlayer.single().stats)
    }

    /** A Ninjask and the Shedinja left behind as it evolved share a personality: each battler gets its own record's stats. */
    @Test fun ofTwoWithOnePersonalityTheBattlersOwnStatsAreFound() {
        val ninjask = first.copy(species = 302, hp = 70, maxHp = 70)
        val shedinja = first.copy(species = 303, hp = 1, maxHp = 1, stats = secondStats)
        for ((mon, stats) in listOf(ninjask to firstStats, shedinja to secondStats)) {
            val battler = empty.copy(species = mon.species, level = 36, hp = mon.hp, maxHp = mon.maxHp, personality = 11)
            val s = buildSnapshotView(Telemetry(frameCounter = 1, inBattle = true, isDoubleBattle = false,
                mapGroup = 0, mapNum = 0, regionMapSectionId = 0, x = 0, y = 0, facingDirection = 0,
                partyCount = 2, party = listOf(ninjask, shedinja), battleMons = listOf(battler, empty, empty, empty),
                itemCount = 0, items = emptyList()))
            assertEquals(stats, s.battlePlayer.single().stats)
        }
    }

    @Test fun anUnknownOrUnmatchedIdentityKeepsTheSpeciesLevelAndHpMatching() {
        assertEquals(firstStats, snapshot(0).battlePlayer.single().stats)
        // A battler is always in its own party: a personality that matches no one was read at a wrong offset, so the
        // species / level / HP match still gives the STATS page (a blank one was the other choice).
        assertEquals(firstStats, snapshot(13).battlePlayer.single().stats)
    }
}
