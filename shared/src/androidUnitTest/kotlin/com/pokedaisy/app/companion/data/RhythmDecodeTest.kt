package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pokémon Rhythm v1.4.0: Vedeo on CFRU, FireRed rev 0's RAM, its own names (gen_cfru_tables.py rhythm). A new game played
 * headless (the fixtures' READMEs say what the game's own screens show). */
class RhythmDecodeTest {
    @Test
    fun `the save - party, bag, money, place`() {
        activeGame = GameKind.RHYTHM
        val t = decodeNative("rhythm", NATIVE_RHYTHM)
        assertEquals(listOf(Triple("Charmander", 10, 28), Triple("Pikachu", 8, 23), Triple("Magikarp", 5, 17)),
            t.party.map { Triple(speciesName(it.species), it.level, it.maxHp) })
        assertEquals(listOf("Heart Scale" to 1, "Potion" to 5, "Repel" to 2, "Quest Menu" to 1, "Poké Ball" to 5),
            t.items.map { itemName(it.itemId) to it.quantity })
        assertEquals(5000L, t.money)
        assertEquals("Notewood Town", activeMapSecData[t.regionMapSectionId]?.name)
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test
    fun `a wild battle`() {
        activeGame = GameKind.RHYTHM
        val ram = FixtureMemoryReader.load("rhythm_battle")
        val t = decodeNative("rhythm_battle", NATIVE_RHYTHM)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(listOf("Scratch", "Growl", "Ember", "Smokescreen"), me.moves.map { lookupMove(it).name })
        assertEquals("Pikachu" to 5, speciesName(foe.species) to foe.level)
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, NATIVE_RHYTHM))
    }
}

/** Rhythm v1.6.0 on v1.4.0's save (its login reward taken first: see the rhythm_v1_6_0 fixture's README). */
class RhythmV160DecodeTest {
    @org.junit.After fun tearDown() { rhythmV160 = false }

    private fun use() { activeGame = GameKind.RHYTHM; rhythmV160 = true }

    @Test
    fun `the save - party, bag, money, place`() {
        use()
        val t = decodeNative("rhythm_v1_6_0", NATIVE_RHYTHM_V1_6_0)
        assertEquals(listOf(Triple("Charmander", 10, 28), Triple("Pikachu", 8, 23), Triple("Magikarp", 5, 17)),
            t.party.map { Triple(speciesName(it.species), it.level, it.maxHp) })
        // v1.4.0's bag plus its login reward (random: a STARDUST on this boot, as its message said).
        assertEquals(listOf("Heart Scale" to 1, "Potion" to 5, "Repel" to 2, "Stardust" to 1, "Quest Menu" to 1, "Poké Ball" to 5),
            t.items.map { itemName(it.itemId) to it.quantity })
        assertEquals(5000L, t.money)
        assertEquals("Notewood Town", activeMapSecData[t.regionMapSectionId]?.name)
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test
    fun `a wild battle - a written move cell spent its PP (headless)`() {
        use()
        val ram = FixtureMemoryReader.load("rhythm_v1_6_0_battle")
        val t = decodeNative("rhythm_v1_6_0_battle", NATIVE_RHYTHM_V1_6_0)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(listOf("Scratch", "Growl", "Ember", "Smokescreen"), me.moves.map { lookupMove(it).name })
        t.battleMons[BATTLE_POS_OPPONENT_LEFT].let { assertEquals("Pikachu" to 5, speciesName(it.species) to it.level) }
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, NATIVE_RHYTHM_V1_6_0))
    }

    @Test
    fun `its reused form slots`() {
        use()
        assertEquals("Dialga", speciesName(706))
        assertEquals("Venusaur", speciesName(930))
        rhythmV160 = false
        assertEquals("Warrior", speciesName(706))
    }
}


/** Rhythm v1.7.1 on v1.4.0's save (its login reward and "Day 2 of your journey awaits!" taken first: see the rhythm_v1_7_1
 * fixture's README): v1.6.0's species and moves, its own items and map section names. */
class RhythmV171DecodeTest {
    @org.junit.After fun tearDown() { rhythmV160 = false; rhythmV171 = false }

    private fun use() { activeGame = GameKind.RHYTHM; rhythmV160 = true; rhythmV171 = true }

    @Test
    fun `the save - party, bag, money, place`() {
        use()
        val t = decodeNative("rhythm_v1_7_1", NATIVE_RHYTHM_V1_7_1)
        assertEquals(listOf(Triple("Charmander", 10, 28), Triple("Pikachu", 8, 23), Triple("Magikarp", 5, 17)),
            t.party.map { Triple(speciesName(it.species), it.level, it.maxHp) })
        // v1.4.0's bag plus its login reward (random: a STARDUST on this boot, as its message said and its bag showed).
        assertEquals(listOf("Heart Scale" to 1, "Potion" to 5, "Repel" to 2, "Stardust" to 1, "Quest Menu" to 1, "Poké Ball" to 5),
            t.items.map { itemName(it.itemId) to it.quantity })
        assertEquals(5000L, t.money)
        assertEquals("Notewood Town", activeMapSecData[t.regionMapSectionId]?.name)
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test
    fun `a wild battle - a written move cell spent its PP (headless)`() {
        use()
        val ram = FixtureMemoryReader.load("rhythm_v1_7_1_battle")
        val t = decodeNative("rhythm_v1_7_1_battle", NATIVE_RHYTHM_V1_7_1)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(listOf("Scratch", "Growl", "Ember", "Smokescreen"), me.moves.map { lookupMove(it).name })
        t.battleMons[BATTLE_POS_OPPONENT_LEFT].let { assertEquals("Pikachu" to 5, speciesName(it.species) to it.level) }
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, NATIVE_RHYTHM_V1_7_1))
    }

    @Test
    fun `its own items and map sections, v1_6_0's form slots`() {
        use()
        assertEquals("Shrink Candy", itemName(743))
        assertEquals("Op. Medal", itemName(744))
        assertEquals("Hoenn Operation", activeMapSecData[100]?.name)
        assertEquals("Dialga", speciesName(706))
        rhythmV171 = false
        assertEquals("Mt.Relic outside", activeMapSecData[100]?.name)
    }
}
