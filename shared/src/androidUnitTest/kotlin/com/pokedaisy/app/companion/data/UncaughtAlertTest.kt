package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** UNCAUGHT ALERT ([UncaughtAlert]): a wild foe missing from the caught flags, once a battle, never the last battle's left over. */
class UncaughtAlertTest {
    private val a = MonView(species = 25, name = "A", level = 5, hp = 10, maxHp = 10, status = "", types = emptyList(), iconAsset = null)
    private val b = a.copy(species = 16, name = "B", level = 3, maxHp = 14)
    private val same: (Int) -> Int = { it }

    private fun UncaughtAlert.wild(foes: List<MonView>, caught: Set<Int>?, menuUp: Boolean = true) = sample(true, false, foes, caught, menuUp, same)
    private fun UncaughtAlert.field() = sample(false, null, emptyList(), emptySet(), false, same)

    /** One that has followed a battle to its end. */
    private fun after(foe: MonView, trainer: Boolean) = UncaughtAlert().apply {
        sample(true, trainer, listOf(foe), setOf(foe.species), true, same)
        field()
    }

    @Test fun anUncaughtFoeOnceABattle() {
        val u = UncaughtAlert()
        assertNull(u.wild(emptyList(), emptySet()))
        assertEquals(a, u.wild(listOf(a), emptySet()))
        repeat(3) { assertNull(u.wild(listOf(a), emptySet())) }
    }

    @Test fun caughtFoesTrainersAndUnreadDexesSayNothing() {
        assertNull(UncaughtAlert().wild(listOf(a), setOf(25)))
        assertNull(UncaughtAlert().sample(true, true, listOf(a), emptySet(), true, same))
        assertNull(UncaughtAlert().wild(listOf(a), null))
        assertNull(UncaughtAlert().wild(listOf(a.copy(level = 0)), emptySet()))
    }

    @Test fun aBattleWhoseKindIsNotReadSaysNothing() {
        // The catching tutorial, or a game whose battles aren't told apart: it may be a trainer's.
        val u = UncaughtAlert()
        repeat(8) { assertNull(u.sample(true, null, listOf(a), emptySet(), true, same)) }
        assertEquals(a, u.wild(listOf(a), emptySet()))
    }

    @Test fun goesByTheNationalNumber() {
        // A game whose species ids part from the National Dex (Hoenn's in Gen 3): 25 is National 300 here.
        val dex: (Int) -> Int = { if (it == 25) 300 else it }
        assertNull(UncaughtAlert().sample(true, false, listOf(a), setOf(300), true, dex))
        assertEquals(a, UncaughtAlert().sample(true, false, listOf(a), setOf(25), true, dex))
    }

    @Test fun theLastBattlesFoeLeftInMemoryIsSkipped() {
        val u = UncaughtAlert()
        assertEquals(a, u.wild(listOf(a), emptySet()))
        u.field()
        // The next battle's first samples still read the one that ran: nothing, then this battle's own foe, at once.
        assertNull(u.wild(listOf(a), emptySet(), menuUp = false))
        assertEquals(b, u.wild(listOf(b), emptySet(), menuUp = false))
    }

    @Test fun aTrainersLastPokemonLeftInMemoryIsNotTheWildOne() {
        val u = after(a, trainer = true)
        // Already read as a wild battle, its foe still the trainer's: not announced, and the real one still is.
        assertNull(u.wild(listOf(a), emptySet(), menuUp = false))
        assertEquals(b, u.wild(listOf(b), emptySet(), menuUp = false))
    }

    @Test fun theSameOneMetAgainIsNamedOnceTheMenuIsUp() {
        // One just like the last (a state loaded in front of it, an equal one in a game without personalities).
        val u = after(a, trainer = false)
        assertNull(u.wild(listOf(a), emptySet(), menuUp = false))
        assertEquals(a, u.wild(listOf(a), emptySet()))
    }

    @Test fun theFirstBattleWaitsForItsMenuOrAFewSamples() {
        // A game just resumed: what its memory holds from before isn't known.
        val u = UncaughtAlert()
        repeat(NuzlockeTracker.FOE_SAMPLES) { assertNull(u.wild(listOf(a), emptySet(), menuUp = false)) }
        assertEquals(b, u.wild(listOf(b), emptySet(), menuUp = false))
    }

    @Test fun inADoubleTheFirstUncaughtOne() {
        assertEquals(b, UncaughtAlert().wild(listOf(a, b), setOf(25)))
    }
}
