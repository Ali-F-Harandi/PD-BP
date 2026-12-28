package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Diamond's and Pearl's GUIDE, DEX, Town Map and CATCH config (GuideDiamond.kt over scripts/gen_dp_world.py's data) on the
 * `diamond` fixture: a new game in the player's room, no badges. The facts pinned are pret/pokediamond's.
 */
class DiamondGuideTest {
    @After fun tearDown() { diamondPearl = false; pearlVersion = false; activeGame = GameKind.FIRERED }

    private fun run(pearl: Boolean = false) { activeGame = GameKind.PLATINUM; diamondPearl = true; pearlVersion = pearl }

    private fun progress(hour: Int = 12): SaveProgress {
        run()
        val r = FixtureMemoryReader.load("diamond")
        val save = r.readCoreMemory(GEN4_DIAMOND_US.saveDataPtr, 4).foldRight(0L) { b, v -> (v shl 8) or (b.toLong() and 0xFF) }
        return readGen4Progress(r, GEN4_DIAMOND_US, save + GEN4_DIAMOND_US.bodyOff, hour)!!
    }

    private fun MapEncounters.grassNames() = grass.map { speciesName(it.species) to it.percent }

    @Test
    fun `each version has its guide, and Platinum keeps its own`() {
        run()
        assertEquals(GuideId.DIAMOND, guideId(GameKind.PLATINUM, null))
        run(pearl = true)
        assertEquals(GuideId.PEARL, guideId(GameKind.PLATINUM, null))
        diamondPearl = false
        assertEquals(GuideId.PLATINUM, guideId(GameKind.PLATINUM, null))
        assertTrue(gameGuide(GuideId.DIAMOND)!!.world === DIAMOND_WORLD)
        assertTrue(gameGuide(GuideId.PEARL)!!.world === PEARL_WORLD)
    }

    @Test
    fun `the save's flags - no badge, and only what the new game's script hides`() {
        val p = progress()
        assertFalse((0 until 8).any { p.flag(GEN4_BADGE_FLAG + it) })
        assertFalse(p.flag(DP_FLAG_GAME_COMPLETED))
        // Nothing the areas list is taken yet: the item balls, the hidden items, the gifts.
        val done = allAreaThings(GuideId.DIAMOND).values.flatten().filter { it.flag > 0 && p.flag(it.flag) }
        assertTrue("$done", done.isEmpty())
        assertEquals(12, p.variable(GEN4_VAR_HOUR))
    }

    @Test
    fun `NEXT BOSS is ROARK, and every leader has a team`() {
        val p = progress()
        val bosses = gameGuide(GuideId.DIAMOND)!!.bosses
        assertEquals(13, bosses.size)
        val next = bosses.first { !it.isDone(p) }
        assertEquals("LEADER ROARK", next.title)
        assertEquals(listOf("GEODUDE" to 12, "ONIX" to 12, "CRANIDOS" to 14),
            DIAMOND_WORLD.party(next.trainer(p), p).map { speciesName(it.species) to it.level })
        val tops = bosses.map { b ->
            val t = DIAMOND_WORLD.party(b.trainer(p), p)
            assertTrue(b.title, t.size in 3..6 && t.all { it.moves.isNotEmpty() && it.level in 2..100 })
            t.maxOf { it.level }
        }
        println("DP bosses' top levels $tops")
        assertEquals("the gyms are in the order their levels rise", tops.take(8), tops.take(8).sorted())
        assertEquals(66, tops.last())   // the CHAMPION's last
    }

    @Test
    fun `wild Pokemon - a version's own`() {
        val p = progress()
        val diamond = DexDetails.worldCatchSpots(DIAMOND_WORLD, GameKind.PLATINUM, 408)   // CRANIDOS is a fossil: nowhere
        assertTrue(diamond.isEmpty())
        // MURKROW is Diamond's and MISDREAVUS Pearl's (ETERNA FOREST at night).
        fun wild(w: GuideWorld, species: Int) = DexDetails.worldCatchSpots(w, GameKind.PLATINUM, species).isNotEmpty()
        assertTrue(wild(DIAMOND_WORLD, 198) && !wild(PEARL_WORLD, 198))
        assertTrue(wild(PEARL_WORLD, 200) && !wild(DIAMOND_WORLD, 200))
        val route201 = DIAMOND_WORLD.encounters(0, 342, p).grassNames()
        assertEquals(setOf("STARLY", "BIDOOF"), route201.map { it.first }.toSet())
        assertEquals(100, route201.sumOf { it.second })
    }

    @Test
    fun `the rods, the HMs and the VS SEEKER are on the maps the guide names`() {
        run()
        val all = allAreaThings(GuideId.DIAMOND)
        fun places(item: Int) = all.filter { (_, v) -> v.any { it.id == item && it.kind in listOf(AreaKind.ITEM, AreaKind.GIFT) } }
            .keys.mapNotNull { areaSectionName(GameKind.PLATINUM, it)?.uppercase() }
        for (e in gameGuide(GuideId.DIAMOND)!!.pages.first { it.title == "WHERE IS" }.sections.flatMap { it.entries }) {
            val item = (e.have as Have.Item).item
            val found = places(item)
            assertTrue("${e.title}: $found", found.isNotEmpty())
            assertTrue("${e.title} is said to be at ${e.areas}, the scripts have it at $found", e.areas.any { it in found })
        }
    }

    @Test
    fun `the Town Map has a place for every header it walks`() {
        run()
        val t = GEN4_DIAMOND_US.townMap!!
        assertNotNull(t)
        for (h in t.mainMatrixHeaders) assertTrue("$h", mapPlaceIdsDiamond[h] in placeNamesDiamond)
        assertTrue(townMapMarksDiamond.size >= 20)
    }
}
