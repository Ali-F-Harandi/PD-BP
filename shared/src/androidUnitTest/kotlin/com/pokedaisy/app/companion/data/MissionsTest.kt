package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * The MISSIONS tab's read of Unbound's Mission Log (docs/plans/missions-tab.md) against what the game's own log showed
 * headless on the `unbound_missions` fixture (its README), and the story line against the game's own GetStory called
 * headless for every chapter (the fixture's story_calls.txt). Needs the Unbound ROM (skips without it).
 */
class MissionsTest {
    private lateinit var rom: RomFileReader
    private val cfg = NATIVE_UNBOUND_WITH_DEX
    private val t get() = cfg.missions!!

    @Before fun setUp() {
        val r = RomFileReader.load(RomFileReader.UNBOUND_PATH)
        assumeTrue("Unbound ROM not found", r != null)
        rom = r!!
        PokedexSource.reader = rom
        activeGame = GameKind.UNBOUND
    }

    private fun text(p: Long) = Gen3Text.decode(rom.readCoreMemory(p, 200)).replace('’', '\'').split(Regex("\\s+")).joinToString(" ")

    private fun log(ram: MemoryReader): MissionLog {
        val save = readMissionSave(ram, cfg, t)!!
        return MissionLogs.read(ram, t, save) { sp -> PokedexSource.nationalOf(cfg.pokedex!!, sp) }!!
    }

    @Test fun recordsAreTheTable() {
        val recs = MissionLogs.records(rom, t)
        assertEquals(84, recs.size)
        assertEquals(MissionRecord.KIND_STORY, recs[0].kind)
        assertEquals(0x5011, recs[0].variable)
        assertEquals("A Hero's Journey", text(recs[0].name))
        assertEquals("Portal Purge", text(recs[3].name))
        // Missions sharing a var take the next range: the pies.
        val pies = recs.filter { it.variable == 0x507E }.map { Triple(it.activeAt, it.rewardAt, it.doneAt) }
        assertEquals(listOf(Triple(1, 2, 3), Triple(4, 5, 6), Triple(7, 8, 9)), pies)
        assertEquals(25, MissionLogs.items(rom, t, 3).size)
        assertEquals(9, MissionLogs.items(rom, t, 6).size)
    }

    @Test fun theUsersSaveHasOnlyTheStory() {
        val log = log(rom.withRam(FixtureMemoryReader.load("unbound")))
        assertNotNull(log.story)
        assertEquals(emptyList<Mission>(), log.missions)
        // Story var 0x5011 at 12, chapter 0: the start menu's "Get Prof. Log's package ..." in Bellin Town.
        assertEquals("Get Prof. Log's package from the Bellin Town Mart!", text(log.storyLine!!.text))
        assertEquals(89, log.storyLine?.mapsec)
    }

    @Test fun everyKindAsTheGameShowedIt() {
        val log = log(rom.withRam(FixtureMemoryReader.load("unbound_missions")))
        val recs = MissionLogs.records(rom, t)
        val byName = log.missions.associateBy { text(recs[it.index].name) }
        assertEquals(
            listOf("The West Borrius Pokédex", "Portal Purge", "Neighbourly Assistance", "Am I Blind?", "Honey Gather",
                "Leg Day", "Major Miner", "Sweet Pie", "Juicy Pie", "Seasonal Research", "A Life of No Regrets"),
            log.missions.map { text(recs[it.index].name) },
        )
        assertEquals(9, log.all.count { it.state == MissionState.ACTIVE })
        assertEquals(MissionState.REWARD, byName.getValue("Honey Gather").state)
        assertEquals(MissionState.DONE, byName.getValue("Neighbourly Assistance").state)
        assertEquals(MissionState.DONE, byName.getValue("Sweet Pie").state)
        assertEquals(MissionState.ACTIVE, byName.getValue("Juicy Pie").state)
        assertEquals(148844L, byName.getValue("Leg Day").remaining)
        assertEquals(150000L, byName.getValue("Leg Day").number)
        assertEquals(1L, byName.getValue("Major Miner").number)
        assertEquals(2000L, byName.getValue("A Life of No Regrets").number)
        assertEquals(24L, byName.getValue("Portal Purge").remaining)
        val blind = byName.getValue("Am I Blind?")
        assertEquals(8L, blind.remaining)
        assertEquals(true, blind.items[0])
        assertEquals("Icicle Cave", text(MissionLogs.items(rom, t, blind.index)[0].name))
        // Seasonal Research at stage 2: the Summer form's line.
        assert(text(byName.getValue("Seasonal Research").text).contains("Summer"))
        assertEquals("Challenge the Dresco Town Gym!", text(log.storyLine!!.text))
        assertEquals(90, log.storyLine?.mapsec)
    }

    /** GetStory run on the side for chapters 0-90 gives what the game's own call gave headless (story_calls.txt). */
    @Test fun storyLineMatchesTheGamesOwnCall() {
        // The fixture first: without it (a checkout with no RAM dumps) the test skips rather than failing on its file.
        val base = rom.withRam(FixtureMemoryReader.load("unbound_missions"))
        val rows = FixtureMemoryReader::class.java.classLoader!!.getResourceAsStream("fixtures/unbound_missions/story_calls.txt")!!
            .bufferedReader().readLines().filter { it.isNotBlank() }
        assertEquals(91, rows.size)
        rows.forEachIndexed { chapter, row ->
            val words = Regex("0203ff0[048]: ([0-9a-f]{8})").findAll(row).map { it.groupValues[1].toLong(16) }.toList()
            val ram = poked(base, t.varsAddr + (0x500C - t.varsFirst) * 2, chapter)
            val line = MissionLogs.story(ram, t, readMissionSave(ram, cfg, t)!!)
            val want = words[2]
            if (!Gfx.inRom(want)) {
                assertNull("chapter $chapter", line)
            } else {
                assertEquals("chapter $chapter text", want, line?.text)
                assertEquals("chapter $chapter mapsec", (words[0] and 0xFF).toInt(), line!!.mapsec)
            }
        }
    }

    /** The words as the game's log printed them: {FD}02 per kind, its "Remaining:", the reward line, the rival's name. */
    @Test fun textsFillTheGamesBuffers() {
        val log = log(rom.withRam(FixtureMemoryReader.load("unbound_missions")))
        val recs = MissionLogs.records(rom, t)
        val byName = log.missions.associateBy { RomMissionText.name(recs[it.index]) }
        val legDay = byName.getValue("Leg Day")
        assert(RomMissionText.description(legDay, log).contains(" 150000 "))
        assertEquals("Remaining: 148844", RomMissionText.remaining(t, legDay))
        assert(RomMissionText.description(byName.getValue("Major Miner"), log).contains(" 1 "))
        assertEquals("Remaining: 24", RomMissionText.remaining(t, byName.getValue("Portal Purge")))
        assertNull(RomMissionText.remaining(t, byName.getValue("Honey Gather")))
        assertEquals("Return to Flower Paradise to receive your reward!", RomMissionText.reward(t, "Flower Paradise"))
        assertEquals("Raikou", RomMissionText.itemName(MissionLogs.items(rom, t, 3)[0]))
        // Story line 18 prints the rival's name (SaveBlock1.rivalName) where the game does.
        val base = rom.withRam(FixtureMemoryReader.load("unbound"))
        val ram = poked(base, t.varsAddr + (0x5011 - t.varsFirst) * 2, 18)
        val story = log(ram)
        assertEquals("Lidor", story.names[1])
        assert(RomMissionText.text(story.storyLine!!.text, story.names).contains("Gary's Pok"))
    }

    private fun poked(r: MemoryReader, at: Long, value: Int) = object : MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray {
            val b = r.readCoreMemory(addr, size)
            for (k in 0..1) {
                val i = (at + k - addr).toInt()
                if (at + k >= addr && i < size) b[i] = (value shr (8 * k)).toByte()
            }
            return b
        }
    }
}
