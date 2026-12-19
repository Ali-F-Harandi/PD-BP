package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.BossCoach.Mon
import com.pokedaisy.app.companion.data.BossCoach.Move
import com.pokedaisy.app.companion.data.BossCoach.PHYSICAL
import com.pokedaisy.app.companion.data.BossCoach.SPECIAL
import com.pokedaisy.app.companion.data.BossCoach.STATUS
import com.pokedaisy.app.companion.data.BossCoach.Tip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The website's COACH tests (the cloud repo's test/cloud-coach.test.js) over the same made-up creatures and moves (no
 * game's data), so the two coaches are checked to pick alike. Types are the games' ids: 0 Normal, 4 Ground, 5 Rock,
 * 10 Fire, 11 Water, 12 Grass.
 */
class BossCoachTest {
    private val chart = mapOf(
        0 to mapOf(5 to 50), 4 to mapOf(5 to 200, 10 to 200, 12 to 50), 5 to mapOf(10 to 200, 4 to 50),
        10 to mapOf(5 to 50, 12 to 200, 10 to 50, 11 to 50), 11 to mapOf(5 to 200, 4 to 200, 10 to 200, 11 to 50, 12 to 50),
        12 to mapOf(5 to 200, 4 to 200, 11 to 200, 10 to 50, 12 to 50),
    )
    private val facts = BossCoach.Facts { m, types -> types.distinct().fold(100) { pct, d -> pct * (chart[m.type]?.get(d) ?: 100) / 100 } }

    private val TAP = Move("TAP", 0, 35, PHYSICAL, 95)
    private val PEBBLE = Move("PEBBLE TOSS", 5, 50, PHYSICAL, 90)
    private val MUD = Move("MUD SHOT", 4, 55, SPECIAL, 95)
    private val EMBER = Move("EMBER", 10, 40, SPECIAL, 100)
    private val JET = Move("WATER JET", 11, 40, SPECIAL, 100)
    private val GROWL = Move("GROWL", 0, 0, STATUS, 100)
    private val VINE = Move("VINE LASH", 12, 45, PHYSICAL, 100)

    private fun own(name: String, species: Int, level: Int, types: List<Int>, stats: List<Int>, moves: List<Move>, hp: Int = stats[0], status: String = "", box: Int = -1) =
        Mon(name, species, level, types, stats, hp, stats[0], moves, box, status)

    private fun boss(name: String, species: Int, level: Int, types: List<Int>, base: List<Int>, moves: List<Move>): Mon {
        val s = BossCoach.estimateStats(base, level)!!
        return Mon(name, species, level, types, s, s[0], s[0], moves)
    }

    private val ember = own("EMBERPUP", 30, 13, listOf(10), listOf(38, 20, 17, 23, 22, 19), listOf(TAP, EMBER))
    private val drip = own("DRIPLET", 31, 12, listOf(11), listOf(36, 18, 22, 15, 18, 22), listOf(TAP, JET))
    private val leaf = own("LEAFLING", 32, 11, listOf(12), listOf(33, 17, 17, 16, 21, 21), listOf(GROWL, VINE), hp = 10, status = "PSN")
    private val foes = listOf(
        boss("ROCKLET", 20, 12, listOf(5, 4), listOf(40, 80, 100, 20, 30, 30), listOf(TAP, PEBBLE)),
        boss("BOULDERON", 21, 14, listOf(5, 4), listOf(35, 45, 160, 70, 30, 45), listOf(TAP, PEBBLE, MUD)),
    )

    @Test fun aBossStatsAtItsLevel() {
        assertEquals(listOf(33, 26, 30, 11, 14, 14), BossCoach.estimateStats(listOf(40, 80, 100, 20, 30, 30), 12))
        assertNull(BossCoach.estimateStats(listOf(1, 2, 3), 12))
    }

    @Test fun damageAsTheWebsite() {
        val hit = BossCoach.damage(drip, foes[0], JET, facts)!!
        assertEquals(400, hit.mult)
        // floor(floor(floor(2*12/5+2)*40*18/14)/50)+2 = 8; x1.5 = 12; x4 = 48; 85% = 40, of 33 HP
        assertEquals(48 * 100.0 / 33, hit.maxPct, 1e-9)
        assertEquals(40 * 100.0 / 33, hit.minPct, 1e-9)
        assertEquals(1, hit.hitsBest); assertEquals(1, hit.hitsWorst)
        assertEquals(50, BossCoach.damage(ember, foes[0], EMBER, facts)!!.mult)
        assertNull(BossCoach.damage(ember, foes[0], GROWL, facts))
        assertEquals("WATER JET", BossCoach.bestMove(drip, foes[0], facts)!!.move)
    }

    @Test fun matchupsBothSides() {
        val grid = BossCoach.matchups(listOf(drip), foes, facts)
        assertEquals("WATER JET", grid[0][0].you!!.move)
        assertEquals(1, grid[0][0].faster)
        assertTrue(grid[0][1].them!!.maxPct > 0)
    }

    @Test fun theSixToBring() {
        val team = BossCoach.bringThese(listOf(ember, leaf, drip.copy(box = 0)), foes, facts, size = 2)
        assertEquals("DRIPLET", team[0].mon.name)
        assertEquals(listOf(0, 1), team[0].answers)
        assertEquals("WATER JET", team[0].best!!.move)
        assertEquals(2, team.size)
        // At or under a level cap: DRIPLET (12) stays, EMBERPUP (13) goes.
        assertEquals(listOf("DRIPLET", "LEAFLING"), BossCoach.bringThese(listOf(ember, leaf, drip), foes, facts, cap = 12).map { it.mon.name }.sorted())
        assertTrue(BossCoach.bringThese(emptyList(), foes, facts).isEmpty())
    }

    @Test fun whatToWatchFor() {
        val sparky = own("SPARKY", 30, 13, listOf(10), listOf(38, 20, 17, 23, 22, 19), listOf(TAP, EMBER))
        val tips = BossCoach.tips(listOf(ember, sparky, leaf), listOf(drip.copy(box = 0)), foes, facts)
        assertTrue(tips.toString(), tips.any { it is Tip.Hurt && it.who.single().name == "LEAFLING" })
        assertTrue(tips.toString(), tips.any { it is Tip.FromPc && it.who.single().name == "DRIPLET" })
        assertTrue(tips.toString(), tips.any { it is Tip.Threat && it.move == "MUD SHOT" && it.hit.size == 2 })
        assertTrue(tips.toString(), tips.none { it is Tip.Levels })
        assertTrue(BossCoach.tips(listOf(ember.copy(level = 5)), emptyList(), foes, facts).any { it is Tip.Levels })
        assertTrue(BossCoach.tips(emptyList(), emptyList(), foes, facts).isEmpty())
    }
}
