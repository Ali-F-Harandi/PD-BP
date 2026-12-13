package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Explorers of Sky's reader over the headless new game (Shinx "Daisy", partner Chikorita, team "Poképals"): `pmd_sky` is the
 * save booted in front of the guild, `pmd_sky_dungeon` Beach Cave B2F with the leader on the stairs (both READMEs say how).
 */
class PmdSkyTest {
    private var before = GameKind.FIRERED

    @Before fun setUp() { before = activeGame; activeGame = GameKind.PMD_SKY }
    @After fun tearDown() { activeGame = before }

    @Test fun townTeamAndTeamInfo() {
        val t = readPmdSkyTelemetry(FixtureMemoryReader.load("pmd_sky"))
        val pmd = t.pmd!!
        assertEquals(listOf("Daisy", "Chikorita"), t.party.map { it.nickname })
        // Chikorita is the female form: the game's id 752, its species' name.
        assertEquals(listOf(438, 752), t.party.map { it.species })
        assertEquals(listOf("Shinx", "Chikorita"), t.party.map { speciesName(it.species) })
        assertEquals(listOf(5, 5), t.party.map { it.level })
        assertEquals(listOf("Tackle", "Leer", "Quick Attack"), t.party[0].moves.filter { it != 0 }.map { lookupMove(it).name })
        assertEquals(listOf("Tackle", "Growl"), t.party[1].moves.filter { it != 0 }.map { lookupMove(it).name })
        assertEquals(30, pmdMovePp(t.party[0].moves[0]))
        assertEquals("Poképals", pmd.teamName)
        assertTrue(!pmd.inDungeon)
        assertNull(t.mapSecName)
        assertEquals(703L * 60, t.frameCounter)
        assertTrue(t.items.isEmpty())
    }

    @Test fun floorsReadAsTheGameWritesThem() {
        // Beach Cave goes down, Mt. Bristle up (the cart's restrictions table, bit 0); Time / Darkness agree.
        assertEquals("Beach Cave B2F", pmdFloorName(1, 2))
        assertEquals("Mt. Bristle 4F", pmdFloorName(4, 4))
        assertEquals(dungeonGoesUpPmdSky.filter { it < 100 }.toSet(), dungeonGoesUpPmdTd)
    }

    @Test fun jobsAreEmptyThisEarly() {
        val pmd = readPmdSkyTelemetry(FixtureMemoryReader.load("pmd_sky")).pmd!!
        // The mission block is there (Chapter 2's start), every slot still empty; Sky has an outlaw board, so not null.
        assertEquals(emptyList<PmdJob>(), pmd.jobs)
        assertEquals(emptyList<PmdJob>(), pmd.board)
        assertEquals(emptyList<PmdJob>(), pmd.outlaws)
    }

    @Test fun aMissionInPmdskyDebugsLayout() {
        // One job-board mission written by hand where the game keeps them (the board's first slot, the block's start) (no save has one yet): pmdsky-debug's struct
        // mission - status 1, type 6 (find an item), Beach Cave (1) B3F, client 438, item wanted 70, reward item + ?? (3), 71.
        val ram = ByteArray(0x400000)
        fun put(a: Long, v: Long, n: Int) { for (i in 0 until n) ram[(a - 0x02000000L).toInt() + i] = (v shr (8 * i)).toByte() }
        val block = 0x02300000L
        put(0x020B0A60L + 0x18, block, 4)
        val m = block
        put(m, 1, 1); put(m + 1, 6, 1); put(m + 4, 1, 1); put(m + 5, 3, 1)
        put(m + 0x0E, 438, 2); put(m + 0x10, 438, 2); put(m + 0x14, 70, 2); put(m + 0x16, 3, 1); put(m + 0x18, 71, 2)
        val pmd = readPmdSkyTelemetry(object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int): ByteArray {
                val o = (addr - 0x02000000L).toInt()
                return if (o < 0 || o + size > ram.size) ByteArray(size) else ram.copyOfRange(o, o + size)
            }
        }).pmd!!
        assertEquals(1, pmd.board.size)
        val job = pmd.board[0]
        assertEquals(PmdJobKind.FIND_ITEM, job.kind)
        assertEquals("Shinx", speciesName(job.client))
        assertEquals(1 to 3, job.dungeonId to job.floor)
        assertEquals(70, job.item)
        assertEquals(PmdReward.ITEM_EXTRA, job.reward)
        assertEquals(71, job.rewardItem)
    }

    @Test fun dungeonFloorExplorersAndStairs() {
        val t = readPmdSkyTelemetry(FixtureMemoryReader.load("pmd_sky_dungeon"))
        val pmd = t.pmd!!
        assertTrue(pmd.inDungeon)
        assertEquals("Beach Cave B2F", t.mapSecName)
        assertEquals(listOf("Daisy", "Chikorita"), t.party.map { it.nickname })
        assertEquals(listOf("Shinx", "Chikorita"), t.party.map { speciesName(it.species) })
        // The leader walked onto the stairs: they're the leader's tile.
        assertEquals(pmd.leader, pmd.stairs)
        assertEquals(2, pmd.team.size)
        assertTrue(pmd.bellies.all { (now, max) -> max == 100 && now in 1..100 })
        // The floor's map: what the team has walked by, the stairs' tile among it.
        val map = pmd.map!!
        val (sx, sy) = pmd.stairs!!
        assertEquals(PMD_TILE_FLOOR, map[sy * PmdRed.MAP_W + sx])
        assertTrue(map.count { it == PMD_TILE_FLOOR } in 20..800)
    }

    @Test fun skyTablesFromTheCart() {
        assertEquals("Shinx", speciesNamesPmdSky[438])
        assertEquals(403, nationalDexPmdSky[438])
        assertEquals(SpeciesTypes(13, 13), speciesTypeDataPmdSky[438])   // Electric
        assertEquals("Beach Cave", dungeonNamesPmdSky[1])
        assertEquals("Iron Tail", moveDataPmdSky[1]?.name)
    }
}

/** Explorers of Sky's portraits rebuilt from the cart ([PmdArt]); skipped without the ROM. */
class PmdSkyArtTest {
    private val rom = java.io.File(java.io.File(RETAIL_ROM_DIR).parentFile, "nds/Pokemon Mystery Dungeon - Explorers of Sky (USA).nds")

    @Test fun portraitsFromTheCart() {
        org.junit.Assume.assumeTrue("no Explorers of Sky ROM at $rom", rom.isFile)
        val dir = okio.FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pmd-sky-art-test-${System.nanoTime()}"
        try {
            val wrote = PmdArt.extractSkyTo(okio.Path.Companion.run { rom.absolutePath.toPath() }, dir)
            // Nearly every species has a face in Sky (Red had 73).
            assertTrue("only ${wrote.size} portraits", wrote.size > 500)
            assertTrue(wrote.any { it.endsWith("/438.png") })
        } finally {
            okio.FileSystem.SYSTEM.deleteRecursively(dir)
        }
    }
}
