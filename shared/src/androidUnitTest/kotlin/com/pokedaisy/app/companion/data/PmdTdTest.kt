package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Explorers of Time / Darkness' reader over the headless new game (Meowth "Daisy", partner Mudkip, team "Poképals"):
 * `pmd_time` is the save booted in front of the guild, `pmd_time_dungeon` Beach Cave B2F with the leader on the stairs,
 * `pmd_darkness` the same save booted on the Darkness cart, `pmd_time_eu` / `pmd_darkness_eu` on the European ones (the READMEs
 * say how).
 */
class PmdTdTest {
    private var before = GameKind.FIRERED

    @Before fun setUp() { before = activeGame; activeGame = GameKind.PMD_TIME }
    @After fun tearDown() { activeGame = before; PmdTd.europe = false }

    private fun assertTown(t: Telemetry) {
        val pmd = t.pmd!!
        assertEquals(listOf("Daisy", "Mudkip"), t.party.map { it.nickname })
        assertEquals(listOf("Meowth", "Mudkip"), t.party.map { speciesName(it.species) })
        assertEquals(listOf(5, 5), t.party.map { it.level })
        assertEquals(listOf(36, 38), t.party.map { it.maxHp })
        assertEquals(listOf("Growl", "Scratch"), t.party[0].moves.filter { it != 0 }.map { lookupMove(it).name })
        assertEquals(listOf("Tackle", "Growl"), t.party[1].moves.filter { it != 0 }.map { lookupMove(it).name })
        assertEquals("Poképals", pmd.teamName)
        assertTrue(!pmd.inDungeon)
        assertNull(t.mapSecName)
        assertEquals(741L * 60, t.frameCounter)
        assertEquals(0L, t.money)
        assertTrue(t.items.isEmpty())
    }

    @Test fun timeTownTeamAndTeamInfo() = assertTown(readPmdTdTelemetry(FixtureMemoryReader.load("pmd_time")))

    @Test fun darknessLoadsTimesSaveAtItsOwnAddresses() {
        activeGame = GameKind.PMD_DARKNESS
        assertTown(readPmdTdTelemetry(FixtureMemoryReader.load("pmd_darkness")))
        // Time's addresses read nothing there.
        assertTrue(readPmdExplorersTelemetry(FixtureMemoryReader.load("pmd_darkness"), PmdTd.TIME).party.isEmpty())
    }

    @Test fun europeanCartsAtTheirOwnAddresses() {
        PmdTd.europe = true
        assertTown(readPmdTdTelemetry(FixtureMemoryReader.load("pmd_time_eu")))
        activeGame = GameKind.PMD_DARKNESS
        assertTown(readPmdTdTelemetry(FixtureMemoryReader.load("pmd_darkness_eu")))
        // Their one renamed dungeon.
        assertTrue(pmdDungeonNames === dungeonNamesPmdTdEurope)
    }

    @Test fun dungeonFloorExplorersAndStairs() {
        val t = readPmdTdTelemetry(FixtureMemoryReader.load("pmd_time_dungeon"))
        val pmd = t.pmd!!
        assertTrue(pmd.inDungeon)
        assertEquals("Beach Cave B2F", t.mapSecName)
        assertEquals(listOf("Daisy", "Mudkip"), t.party.map { it.nickname })
        assertEquals(listOf("Meowth", "Mudkip"), t.party.map { speciesName(it.species) })
        assertEquals(listOf(36, 38), t.party.map { it.maxHp })
        assertEquals(17 to 17, pmd.leader)
        assertEquals(pmd.leader, pmd.stairs)
        assertEquals(2, pmd.team.size)
        assertTrue(pmd.bellies.all { (now, max) -> max == 100 && now in 1..100 })
        assertEquals(listOf(1, 1), pmd.iq)
        val map = pmd.map!!
        val (sx, sy) = pmd.stairs!!
        assertEquals(PMD_TILE_FLOOR, map[sy * PmdRed.MAP_W + sx])
        assertTrue(map.count { it == PMD_TILE_FLOOR } in 20..800)
    }

    @Test fun tdTablesFromTheCart() {
        assertEquals("Meowth", speciesNamesPmdTd[52])
        assertEquals("Mudkip", speciesNamesPmdTd[286])
        assertEquals(258, nationalDexPmdTd[286])
        assertEquals("Beach Cave", dungeonNamesPmdTd[1])
        assertEquals("Scratch", moveDataPmdTd[260]?.name)
    }
}

/** Explorers of Time / Darkness' portraits rebuilt from the carts ([PmdArt]); skipped without the ROMs. */
class PmdTdArtTest {
    private fun rom(game: String) =
        java.io.File(java.io.File(RETAIL_ROM_DIR).parentFile, "nds/Pokemon Mystery Dungeon - Explorers of $game (USA).nds")

    @Test fun portraitsFromTheCarts() {
        for (game in listOf("Time", "Darkness")) {
            val rom = rom(game)
            val dir = "pmd/td"
            org.junit.Assume.assumeTrue("no Explorers of $game ROM at $rom", rom.isFile)
            val out = okio.FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pmd-td-art-test-${System.nanoTime()}"
            try {
                val wrote = PmdArt.extractSkyTo(okio.Path.Companion.run { rom.absolutePath.toPath() }, out)
                assertTrue("$game: only ${wrote.size} portraits", wrote.size > 400)
                assertTrue(wrote.all { it.startsWith("$dir/kao/") })
                assertTrue(wrote.any { it.endsWith("/52.png") })
            } finally {
                okio.FileSystem.SYSTEM.deleteRecursively(out)
            }
        }
    }
}
