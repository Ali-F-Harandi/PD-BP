package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Gold's and Silver's GUIDE (GuideGoldSilver.kt over GuideGoldSilverGen.kt, `scripts/gen_crystal_guide.py gold`) and the LEVEL
 * CAP it gives them. The facts pinned are pret/pokegold's (data/wild/johto_grass.asm, data/trainers/parties.asm, maps/ElmsLab.asm).
 */
class GoldSilverGuideTest {
    private fun progress(vararg events: Int, badges: Int = 0, tod: Int = GS_DAY): SaveProgress {
        val flags = ByteArray(GS_EVENT_FLAG_BYTES)
        for (e in events) flags[e / 8] = (flags[e / 8].toInt() or (1 shl (e % 8))).toByte()
        return SaveProgress(flags, ByteArray(0), flagBanks = listOf(SaveBank(CR_BADGE_FLAG, 0, 16) to byteArrayOf(badges.toByte(), 0)),
            varBanks = listOf(SaveBank(CR_VAR_TIME_OF_DAY, 0, 1) to byteArrayOf(tod.toByte(), 0)))
    }

    @Test
    fun `each version has its guide, the English carts only`() {
        activeGen2 = GEN2_GOLD
        assertEquals(GuideId.GOLD, guideId(GameKind.GOLD, null))
        activeGen2 = GEN2_SILVER
        assertEquals(GuideId.SILVER, guideId(GameKind.SILVER, null))
        activeGen2 = GEN2_GOLD_DE
        assertNull(guideId(GameKind.GOLD, null))
        activeGen2 = GEN2_GOLD
        assertTrue(gameGuide(GuideId.GOLD)!!.world === GoldWorld)
        assertTrue(gameGuide(GuideId.SILVER)!!.world === SilverWorld)
        assertFalse(gameGuide(GuideId.GOLD)!!.verified)
    }

    @Test
    fun `HERE on ROUTE 29 follows the clock`() {
        activeGame = GameKind.GOLD
        fun grass(w: GuideWorld, tod: Int) = w.encounters(24, 3, progress(tod = tod)).grass
            .map { Triple(speciesName(it.species), it.minLevel..it.maxLevel, it.percent) }.sortedByDescending { it.third }
        assertEquals(listOf(Triple("PIDGEY", 2..4, 55), Triple("SENTRET", 2..3, 40), Triple("RATTATA", 4..4, 5)), grass(GoldWorld, GS_DAY))
        assertEquals(listOf(Triple("HOOTHOOT", 2..4, 85), Triple("RATTATA", 2..4, 15)), grass(GoldWorld, GS_NITE))
    }

    @Test
    fun `the versions keep their own wild Pokemon`() {
        activeGame = GameKind.GOLD
        fun all(w: GuideWorld, raw: List<String>) = raw.flatMap { it.lines() }.filter { it.startsWith("G|") }.flatMap { l ->
            val p = l.split('|')
            listOf(GS_MORN, GS_DAY, GS_NITE).flatMap { t -> w.encounters(p[1].toInt(), p[2].toInt(), progress(tod = t)).grass.map { speciesName(it.species) } }
        }.toSet()
        val gold = all(GoldWorld, GS_GOLD_WILD_RAW)
        val silver = all(SilverWorld, GS_SILVER_WILD_RAW)
        for (only in listOf("GROWLITHE", "MANKEY", "SPINARAK", "GLIGAR", "TEDDIURSA")) {
            assertTrue(only, only in gold); assertFalse(only, only in silver)
        }
        for (only in listOf("VULPIX", "MEOWTH", "LEDYBA", "PHANPY")) {
            assertTrue(only, only in silver); assertFalse(only, only in gold)
        }
    }

    @Test
    fun `NEXT BOSS is FALKNER, then the rest in the game's order`() {
        activeGame = GameKind.GOLD
        val bosses = gameGuide(GuideId.GOLD)!!.bosses
        val p = progress()
        val next = bosses.first { !it.isDone(p) }
        assertEquals("LEADER FALKNER", next.title)
        val team = GoldWorld.party(next.trainer(p), p)
        assertEquals(listOf("PIDGEY" to 7, "PIDGEOTTO" to 9), team.map { speciesName(it.species) to it.level })
        assertEquals(listOf("TACKLE", "MUD-SLAP", "GUST"), team[1].moves.map { lookupMove(it).name.uppercase() })
        for (b in bosses) {
            val t = SilverWorld.party(b.trainer(p), p)
            assertTrue(b.title, t.size in 1..6 && t.all { it.moves.isNotEmpty() && it.level in 2..100 })
        }
        assertEquals("LEADER BUGSY", bosses.first { !it.isDone(progress(GS_EVENT_BEAT_FALKNER)) }.title)
        // The League won: Kanto's gyms, then RED until he's gone again.
        val johto = intArrayOf(GS_EVENT_BEAT_FALKNER, GS_EVENT_BEAT_BUGSY, GS_EVENT_BEAT_WHITNEY, GS_EVENT_BEAT_MORTY,
            GS_EVENT_BEAT_CHUCK, GS_EVENT_BEAT_JASMINE, GS_EVENT_BEAT_PRYCE, GS_EVENT_BEAT_CLAIR)
        assertEquals("ELITE FOUR WILL", bosses.first { !it.isDone(progress(*johto, GS_EVENT_RED_IN_MT_SILVER)) }.title)
        assertEquals("LEADER BROCK", bosses.first { !it.isDone(progress(*johto, GS_EVENT_BEAT_ELITE_FOUR)) }.title)
        assertTrue(bosses.last().isDone(progress(*johto, GS_EVENT_BEAT_ELITE_FOUR, GS_EVENT_RED_IN_MT_SILVER)))
    }

    @Test
    fun `HERE lists NEW BARK TOWN's gifts with their flags`() {
        val things = areaThings(GuideId.GOLD, 1)
        assertEquals(setOf(152, 155, 158), things.filter { it.kind == AreaKind.MON }.map { it.id }.toSet())
        assertTrue(things.filter { it.kind == AreaKind.MON }.all { it.flag != 0 && it.where == "ELMS LAB" })
    }

    @Test
    fun `LEVEL CAP has bosses to follow and the cart's code to patch`() {
        activeGame = GameKind.GOLD
        activeGen2 = GEN2_GOLD
        val snap = SnapshotView(connected = true, game = GameKind.GOLD, progress = progress())
        assertEquals(true, LevelCap.hasBosses(snap))
        assertEquals(9, LevelCap.next(snap)?.level)
        val dir = File(File(RETAIL_ROM_DIR).parentFile, "gbc")
        var n = 0
        for (name in listOf("Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc")) {
            val f = File(dir, name).takeIf { it.isFile } ?: continue
            assertNotNull(name, GbGamePatches.find(f.readBytes())?.cap)
            n++
        }
        assumeTrue("the carts aren't on this machine", n > 0)
    }
}
