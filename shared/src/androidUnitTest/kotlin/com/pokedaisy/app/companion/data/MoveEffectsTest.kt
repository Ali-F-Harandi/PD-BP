package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The battle numbers with the moves' effects ([moveEffect]): the original games' move ids and effects. */
class MoveEffectsTest {
    private var prior = activeGame
    @Before fun setUp() { prior = activeGame; activeGame = GameKind.FIRERED }
    @After fun tearDown() { activeGame = prior }

    private val even = MoveVsFoe("F", "1x", 100)

    // Power 40 Normal vs Normal, Lv50, every stat 100, the user Normal: 23-28 a hit.
    private val tackle = MoveView("TACKLE", "Normal", 35, 40, vs = listOf(even), id = 33)

    private fun mon(hp: Int = 100, level: Int = 50, speed: Int = 100, moves: List<MoveView> = emptyList(), types: List<String> = listOf("Normal")) =
        MonView(1, "X", level, hp, 100, "", types, null, moves = moves, battleStats = listOf(100, 100, speed, 100, 100))

    @Test
    fun `a move that faints its user is never the plan, and its Defense cut is counted`() {
        val boom = MoveView("EXPLOSION", "Normal", 5, 250, vs = listOf(even), id = 153)
        val plain = MoveView("BIG", "Normal", 5, 250, vs = listOf(even), id = 0)
        val you = mon(moves = listOf(tackle, boom))
        val foe = mon(hp = 100)
        val d = damageRange(you, foe, boom)!!
        // Gen 3 halves the target's Defense: about twice a plain 250-power hit.
        assertTrue(d.minPct > damageRange(you, foe, plain)!!.minPct * 3 / 2)
        assertEquals("SELF-KO", d.hitsLabel)
        assertFalse(d.racing)
        // Two moves, the stronger one fainting its user: no choice left to make, so no BEST and the coach takes Tackle.
        assertNull(bestMoveIndex(you, foe))
        assertEquals("TACKLE", coachPlan(you, foe)!!.move)
        // Its turn ends with you fainted, whatever it does to the foe.
        assertEquals(TurnOutcome.FAINT, moveWhatIf(you, foe.copy(moves = listOf(tackle)), boom)!!.outcome)
    }

    @Test
    fun `the foe's self-fainting move races only where it knocks you out`() {
        val boom = MoveView("EXPLOSION", "Normal", 5, 250, vs = listOf(even), id = 153)
        val you = mon(hp = 100)
        // A weak foe: its Explosion only dents you, so its race is Tackle's.
        val weak = mon(level = 10, moves = listOf(tackle, boom))
        assertEquals("TACKLE", raceThreat(weak, you)!!.move.name)
        // A strong one: Explosion takes you down in one, it races.
        val strong = mon(level = 100, moves = listOf(tackle, boom))
        val r = raceThreat(strong, you)!!
        assertEquals("EXPLOSION", r.move.name)
        assertEquals(1, r.turns)
    }

    @Test
    fun `fixed damage is its own number, and an immune type takes none`() {
        val toss = MoveView("SEISMIC TOSS", "Fighting", 20, 1, vs = listOf(even), id = 69)
        val d = damageRange(mon(level = 50), mon(hp = 100), toss)!!
        assertEquals(50, d.minPct)
        assertEquals(50, d.maxPct)
        assertEquals("2HKO", d.hitsLabel)
        assertEquals(0, damageRange(mon(), mon(), toss.copy(vs = listOf(MoveVsFoe("F", "0x", 0))))!!.maxPct)
        assertEquals(20, damageRange(mon(), mon(), MoveView("SONICBOOM", "Normal", 20, 1, vs = listOf(even), id = 49))!!.maxPct)
        assertEquals(40, damageRange(mon(), mon(), MoveView("DRAGON RAGE", "Dragon", 10, 1, vs = listOf(even), id = 82))!!.maxPct)
        // Half the HP left, never below 1: a use for every halving down to 0.
        val fang = damageRange(mon(), mon(hp = 100), MoveView("SUPER FANG", "Normal", 10, 1, vs = listOf(even), id = 162))!!
        assertEquals(50, fang.maxPct)
        assertEquals(8, fang.hitsMin)
        assertFalse(fang.knocksOut)
        // Endeavor stops at the user's HP: never a KO.
        val endeavor = damageRange(mon(hp = 30), mon(hp = 100), MoveView("ENDEAVOR", "Normal", 5, 1, vs = listOf(even), id = 283))!!
        assertEquals(70, endeavor.maxPct)
        assertEquals("CAN'T KO", endeavor.hitsLabel)
        assertFalse(endeavor.racing)
    }

    @Test
    fun `a one-hit KO is a gamble, and nothing against a higher level`() {
        val fissure = MoveView("FISSURE", "Ground", 5, 1, vs = listOf(even), id = 90)
        val d = damageRange(mon(level = 50), mon(level = 40), fissure)!!
        assertTrue(d.mayKnockOut)
        assertFalse(d.knocksOut)
        assertEquals("OHKO", d.hitsLabel)
        assertFalse(d.racing)
        assertEquals(0, damageRange(mon(level = 40), mon(level = 50), fissure)!!.maxPct)
    }

    @Test
    fun `every hit of a multi-hit move counts`() {
        val one = damageRange(mon(), mon(), MoveView("A", "Fighting", 30, 30, vs = listOf(even), id = 0))!!
        val kick = damageRange(mon(), mon(), MoveView("DOUBLE KICK", "Fighting", 30, 30, vs = listOf(even), id = 24))!!
        assertTrue(kick.maxPct >= one.maxPct * 2 - 1)
        // 2 to 5 hits: the fewest at the lowest roll, the most at the highest.
        val fury = damageRange(mon(), mon(), MoveView("FURY ATTACK", "Normal", 20, 15, vs = listOf(even), id = 31))!!
        val single = damageRange(mon(), mon(), MoveView("A", "Normal", 20, 15, vs = listOf(even), id = 0))!!
        assertTrue(fury.minPct >= single.minPct * 2 - 1)
        assertTrue(fury.maxPct >= single.maxPct * 5 - 4)
    }

    @Test
    fun `a charging move takes two turns a use and never knocks out first`() {
        val beam = MoveView("SOLARBEAM", "Grass", 10, 120, vs = listOf(even), id = 76)
        val you = mon(speed = 200, moves = listOf(beam))
        val foe = mon(hp = 30, speed = 10, moves = listOf(tackle))
        val d = damageRange(you, foe, beam)!!
        assertTrue(d.knocksOut)
        assertEquals(2, d.turnsMin)
        assertEquals("2 TURNS", d.hitsLabel)
        assertNotEquals(TurnOutcome.KO_FIRST, moveWhatIf(you, foe, beam)!!.outcome)
        assertNotEquals(CoachVerdict.KO_NOW, coachPlan(you, foe)!!.verdict)
        // Hyper Beam: a turn's rest after each use but the last.
        val beam2 = damageRange(you, mon(hp = 100), MoveView("HYPER BEAM", "Normal", 5, 150, vs = listOf(even), id = 63))!!
        assertEquals(beam2.hitsMin * 2 - 1, beam2.turnsMin)
    }

    @Test
    fun `the Game Boy's moves have the same effects by id`() {
        activeGame = GameKind.YELLOW
        assertEquals(FixedDamage.LEVEL, moveEffect(MoveView("SEISMIC TOSS", "FIGHTING", 20, 1, id = 69))?.fixed)
        assertTrue(moveEffect(MoveView("SELFDESTRUCT", "NORMAL", 5, 130, id = 120))!!.selfFaint)
        // A Gen 3 move id past the Game Boy's moves has none.
        assertNull(moveEffect(MoveView("X", "NORMAL", 5, 130, id = 300)))
    }

    @Test
    fun `power the battle decides`() {
        val facade = MoveView("FACADE", "Normal", 20, 70, vs = listOf(even), id = 263)
        val plain = damageRange(mon(), mon(), facade)!!
        assertTrue(damageRange(mon().copy(status = "BRN"), mon(), facade)!!.minPct >= plain.minPct * 2 - 1)
        val eruption = MoveView("ERUPTION", "Fire", 5, 150, vs = listOf(even), id = 284)
        assertTrue(damageRange(mon(hp = 50), mon(), eruption)!!.maxPct < damageRange(mon(), mon(), eruption)!!.maxPct * 2 / 3)
        // Flail carries 1 in the data: 20 at full HP, 200 at the last sliver.
        val flail = MoveView("FLAIL", "Normal", 15, 1, vs = listOf(even), id = 175)
        assertTrue(damageRange(mon(hp = 1), mon(), flail)!!.minPct > damageRange(mon(), mon(), flail)!!.maxPct * 5)
        // Fury Cutter doubles use after use: fewer uses than its first hit alone would say.
        val cutter = damageRange(mon(), mon(), MoveView("FURY CUTTER", "Bug", 20, 10, vs = listOf(even), id = 210))!!
        val flat = damageRange(mon(), mon(), MoveView("A", "Bug", 20, 10, vs = listOf(even), id = 0))!!
        assertTrue(cutter.hitsMax < flat.hitsMax)
        // Overheat lowers its user's Sp. Atk: more uses than the first hit alone would say.
        val overheat = damageRange(mon(), mon(hp = 100), MoveView("OVERHEAT", "Fire", 5, 140, vs = listOf(even), id = 315))!!
        val same = damageRange(mon(), mon(hp = 100), MoveView("A", "Fire", 5, 140, vs = listOf(even), id = 0))!!
        assertTrue(overheat.hitsMax > same.hitsMax)
    }

    @Test
    fun `moves that only sometimes work`() {
        val swipe = MoveView("FALSE SWIPE", "Normal", 40, 40, vs = listOf(even), id = 206)
        val d = damageRange(mon(), mon(hp = 10), swipe)!!
        assertFalse(d.knocksOut)
        assertEquals("CAN'T KO", d.hitsLabel)
        assertEquals(0, damageRange(mon(), mon(hp = 1), swipe)!!.maxPct)
        val eater = MoveView("DREAM EATER", "Psychic", 15, 100, vs = listOf(even), id = 138)
        assertEquals(0, damageRange(mon(), mon(), eater)!!.maxPct)
        assertTrue(damageRange(mon(), mon().copy(status = "SLP"), eater)!!.maxPct > 0)
        assertEquals("1ST TURN", damageRange(mon(), mon(), MoveView("FAKE OUT", "Normal", 10, 40, vs = listOf(even), id = 252))!!.hitsLabel)
        val punch = MoveView("FOCUS PUNCH", "Fighting", 20, 150, vs = listOf(even), id = 264)
        assertFalse(damageRange(mon(), mon(), punch)!!.racing)
        // Raced against a foe that hits first, Focus Punch never lands.
        assertFalse(race(mon(), punch, mon(moves = listOf(tackle)), tackle, youFirst = false, worst = false)!!.win)
    }

    @Test
    fun `recoil and draining count in the race`() {
        val foe = mon(level = 5, hp = 100)
        val you = mon(hp = 30)
        // Double-Edge knocks it out in two, but its recoil (a third of ~60 a hit) takes your last 30 HP first.
        val edge = MoveView("DOUBLE-EDGE", "Normal", 15, 120, vs = listOf(even), id = 38)
        val plain = MoveView("A", "Normal", 15, 120, vs = listOf(even), id = 0)
        assertTrue(race(you, plain, foe, tackle, youFirst = true, worst = true)!!.win)
        assertFalse(race(you, edge, foe, tackle, youFirst = true, worst = true)!!.win)
        // Draining back half of what it deals: more HP left than the same hit without.
        val drain = MoveView("GIGA DRAIN", "Grass", 5, 60, vs = listOf(even), id = 202)
        val dry = MoveView("A", "Grass", 5, 60, vs = listOf(even), id = 0)
        val strongFoe = mon(hp = 100, moves = listOf(tackle))
        assertTrue(race(mon(hp = 60), drain, strongFoe, tackle, youFirst = true, worst = true)!!.margin >
            race(mon(hp = 60), dry, strongFoe, tackle, youFirst = true, worst = true)!!.margin)
    }

    @Test
    fun `a plan on a move that can miss says how often it hits`() {
        val punch = MoveView("MEGA PUNCH", "Normal", 20, 80, vs = listOf(even), id = 5)
        assertEquals(85, coachPlan(mon(moves = listOf(punch)), mon(moves = listOf(tackle)))!!.accuracy)
        val pound = MoveView("POUND", "Normal", 35, 40, vs = listOf(even), id = 1)
        assertEquals(100, coachPlan(mon(moves = listOf(pound)), mon(moves = listOf(tackle)))!!.accuracy)
    }
}
