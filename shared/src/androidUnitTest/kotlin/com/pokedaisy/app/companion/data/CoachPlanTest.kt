package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** The BATTLE page's coach line ([coachPlan]) and threat ([hardestHit]), on BattleNumbersTest's hand-worked numbers. */
class CoachPlanTest {
    private var prior = activeGame
    @Before fun setUp() { prior = activeGame; activeGame = GameKind.FIRERED }
    @After fun tearDown() { activeGame = prior }

    // Power 40 Normal vs Normal, Lv50, every stat 100, the user Normal: 23-28 a hit.
    private val tackle = MoveView("TACKLE", "Normal", 35, 40, vs = listOf(MoveVsFoe("F", "1x", 100)), id = 33)
    private val pound = MoveView("POUND", "Normal", 35, 20, vs = listOf(MoveVsFoe("F", "1x", 100)), id = 1)

    private fun mon(hp: Int, speed: Int, moves: List<MoveView>) =
        MonView(1, "X", 50, hp, 100, "", listOf("Normal"), null, moves = moves, battleStats = listOf(100, 100, speed, 100, 100))

    @Test
    fun `the race of hits decides the verdict`() {
        // You faint it in 2 (46 HP, 23 a hit at least); it needs at least 4 on you.
        val win = coachPlan(mon(100, 80, listOf(pound, tackle)), mon(46, 60, listOf(tackle)))!!
        assertEquals(CoachVerdict.WINS, win.verdict)
        assertEquals("TACKLE", win.move)
        assertEquals(1, win.moveIndex)
        assertEquals(2, win.hits)
        assertEquals(4, win.foeHits)
        assertEquals(true, win.first)
        // The other way round: it needs at most 2 on you, you at least 4.
        assertEquals(CoachVerdict.LOSES, coachPlan(mon(46, 80, listOf(pound, tackle)), mon(100, 60, listOf(tackle)))!!.verdict)
        // Rolls decide: both 4-5 hits.
        assertEquals(CoachVerdict.CLOSE, coachPlan(mon(100, 80, listOf(pound, tackle)), mon(100, 60, listOf(tackle)))!!.verdict)
    }

    @Test
    fun `a move that faints its user is never the plan, even the only one with PP`() {
        // EXPLOSION (153): the only damaging move with PP left, and a sure KO moving first. Still no plan: it costs you
        // the battler.
        val explosion = MoveView("EXPLOSION", "Normal", 5, 250, vs = listOf(MoveVsFoe("F", "1x", 100)), id = 153)
        assertNull(coachPlan(mon(100, 80, listOf(explosion, tackle.copy(pp = 0))), mon(20, 60, listOf(tackle))))
        // With TACKLE usable again, TACKLE is the plan.
        assertEquals("TACKLE", coachPlan(mon(100, 80, listOf(explosion, tackle)), mon(20, 60, listOf(tackle)))!!.move)
    }

    @Test
    fun `a sure knockout moving first, and what's left unsaid`() {
        assertEquals(CoachVerdict.KO_NOW, coachPlan(mon(100, 80, listOf(pound, tackle)), mon(20, 60, listOf(tackle)))!!.verdict)
        // Slower, it hits first, but it can't faint you before.
        assertEquals(CoachVerdict.WINS, coachPlan(mon(100, 40, listOf(pound, tackle)), mon(20, 60, listOf(tackle)))!!.verdict)
        // The foe's moves unread: only your side.
        val unknown = coachPlan(mon(100, 80, listOf(pound, tackle)), mon(46, 60, emptyList()))!!
        assertEquals(CoachVerdict.UNKNOWN, unknown.verdict)
        assertNull(unknown.foeHits)
        // One damaging move: no choice, but still the race; no stats, no line.
        assertEquals(0, coachPlan(mon(100, 80, listOf(tackle)), mon(46, 60, listOf(tackle)))!!.moveIndex)
        assertNull(coachPlan(mon(100, 80, listOf(pound, tackle)), mon(46, 60, listOf(tackle)).copy(battleStats = null)))
    }

    @Test
    fun `the threat is the foe's hardest hit`() {
        val (move, range) = hardestHit(mon(100, 60, listOf(pound, tackle)), mon(100, 80, emptyList()))!!
        assertEquals("TACKLE", move.name)
        assertEquals(23, range.minPct)
        assertEquals(28, range.maxPct)
        assertNull(hardestHit(mon(100, 60, emptyList()), mon(100, 80, emptyList())))
    }
}
