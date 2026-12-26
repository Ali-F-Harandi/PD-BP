package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import okio.Path.Companion.toOkioPath

/** Pokemon Conquest's reader over headless captures of the player's saves (each fixture's README says what its screens showed). */
class ConquestTest {
    private var before = GameKind.FIRERED

    @Before fun setUp() { before = activeGame; activeGame = GameKind.CONQUEST; reset(Conquest.US_CODE) }
    @After fun tearDown() { activeGame = before; reset(Conquest.US_CODE) }

    private fun reset(code: String) { Conquest.code = code; Conquest.tables = null; Conquest.maxLinks = null }
    private fun read(name: String) = readConquestTelemetry(FixtureMemoryReader.load(name))
    private val t get() = Conquest.tables!!

    @Test fun theFirstStory() {
        val tel = read("conquest")
        val s = tel.conquest!!
        assertEquals("Hero", s.playerName)
        // March, Year 1; the gold on the game's top line.
        assertEquals(2, s.month % 12)
        assertEquals(1, s.year)
        assertEquals(1200L, tel.money)
        assertEquals("Aurora", tel.mapSecName)
        // The strength beside each Warrior on the game's own list: 78 and 73.
        assertEquals(listOf(78, 73), s.mine.map { it.lead!!.strength })
        assertEquals(listOf("Eevee", "Jigglypuff"), tel.party.map { speciesName(it.species) })
        assertEquals(listOf("Quick Attack", "DoubleSlap"), tel.party.map { lookupMove(it.moves[0]).name })
        // The energy arrows: level, and all the way up.
        assertEquals(listOf(2, 4), s.mine.map { it.lead!!.energy })
        assertEquals(0, s.episode)
        assertFalse(tel.inBattle)
        // Aurora's farm and ravine, and what's in them.
        val here = s.kingdoms[0].sites.filter { it.open }
        assertEquals(listOf("Farm", "Ravine"), here.map { t.sites[it.id].name })
        assertEquals(setOf("Minccino", "Starly"), here.flatMap { it.wild }.map { t.species[it].name }.toSet())
        assertEquals(1, s.kingdoms[1].army)
    }

    @Test fun aBattle() {
        val tel = read("conquest_battle")
        val b = tel.conquest!!.battle!!
        assertTrue(tel.inBattle)
        assertEquals(8, b.turnsLeft)
        assertEquals(listOf("Eevee", "Jigglypuff"), b.mine.map { t.species[it.mon.species].name })
        assertEquals(listOf(36 to 39, 58 to 58), b.mine.map { it.hp to it.maxHp })
        val starly = b.foes.single { t.species[it.mon.species].name == "Starly" }
        // The game's own attack preview said 26 (100%); Starly had done 3 the turn before.
        assertEquals(26 to 100, conquestDamage(tel.conquest!!, t, b.mine[0], starly))
        assertEquals(3 to 100, conquestDamage(tel.conquest!!, t, starly, b.mine[0]))
        // A battle uses the link table's memory for itself: not believed there.
        assertNull(Conquest.maxLinks)
    }

    @Test fun aLaterStory() {
        val tel = read("conquest_hideyoshi")
        val s = tel.conquest!!
        assertEquals("Ignis", tel.mapSecName)
        assertEquals(1600L, tel.money)
        assertEquals(17, s.kingdoms.count { it.inPlay && it.army >= 0 })
        assertEquals(listOf(119, 71, 74), s.mine.map { it.lead!!.strength })
        assertEquals("Hideyoshi", t.warriors[s.leader!!.id].name)
        assertEquals(2, s.episode)
        assertEquals(200, s.linked.size)
        assertEquals(Conquest.EPISODES, s.episodesDone.size)
        assertEquals(1 to 17, conquestGoal(s, t))
        // Hideyoshi's partner here is one of his own.
        assertEquals(100, t.maxLink(s.leader!!.id, s.leader!!.lead!!.species))
        // Wild Pokemon out in his one kingdom, each with whoever would do best with it.
        assertTrue(conquestChances(s, t).all { it.kingdom == 1 })
        assertTrue(conquestRecruits(s).all { it.kingdom == 1 && it.role == ConquestRole.FREE })
    }

    @Test fun japan() {
        reset(Conquest.JP_CODE)
        val tel = read("conquest_ja")
        val s = tel.conquest!!
        assertEquals("ハジメ", tel.mapSecName)
        assertEquals(listOf("イーブイ", "プリン"), tel.party.map { speciesName(it.species) })
        // The player defends here: their two are the second side.
        assertEquals(listOf(6, 7), s.battle!!.mine.map { it.slot })
        assertEquals(20, s.battle!!.turnsLeft)
        // Ransei is the same land: Japan's shorter records give the neighbours the western cart's do.
        val west = t.kingdoms.map { it.neighbours }
        val sites = t.sites.map { it.kingdom to it.function }
        val evolutions = t.species.map { it.evolutions }
        reset(Conquest.US_CODE)
        read("conquest")
        assertEquals(t.kingdoms.map { it.neighbours }, west)
        assertEquals(t.sites.map { it.kingdom to it.function }, sites)
        assertEquals(t.species.map { it.evolutions }, evolutions)
        // Roads go both ways.
        for (k in t.kingdoms) for (n in k.neighbours) assertTrue("${k.name} - ${t.kingdoms[n].name}", k.id in t.kingdoms[n].neighbours)
    }

    @Test fun theGamesRules() {
        read("conquest")
        fun needs(from: String, into: String) = t.species.single { it.name == from }.evolutions.single { t.species[it.into].name == into }.needs
        assertEquals(listOf(ConquestNeed(ConquestCondition.LINK, 70), ConquestNeed(ConquestCondition.KINGDOM, 10)), needs("Eevee", "Espeon"))
        // Only with a man for one, only with a woman for the other.
        assertTrue(ConquestNeed(ConquestCondition.GENDER, Conquest.WOMAN) in needs("Snorunt", "Froslass"))
        assertTrue(needs("Kirlia", "Gallade").any { it.kind == ConquestCondition.GENDER && it.value != Conquest.WOMAN })
        val oichi = t.warriors.first { it.name == "Oichi" }
        assertTrue(oichi.woman)
        assertEquals(55, oichi.rankUpLink)
        assertEquals("Oichi", t.warriors[oichi.rankUpTo].name)
        // The link curve: the ends, and that it never goes back.
        assertEquals(0, Conquest.link(0))
        assertEquals(100, Conquest.link(32767))
        assertTrue((0..32767 step 7).map(Conquest::link).zipWithNext().all { (a, b) -> b >= a })

    }

    /** The carts themselves, where this machine has them: pictures, words and links out of each. */
    @Test fun theCartsArt() {
        val carts = java.io.File(java.io.File(RETAIL_ROM_DIR).parentFile, "nds").listFiles().orEmpty().filter { "Conquest" in it.name || "Nobunaga" in it.name }
        assumeTrue(carts.isNotEmpty())
        for (rom in carts) {
            val dir = kotlin.io.path.createTempDirectory("conquest").toFile()
            try {
                Conquest.maxLinks = null
                assertTrue(rom.name, ConquestArt.extractTo(rom.toOkioPath(), dir.toOkioPath()))
                for (p in listOf("${ConquestArt.ICONS}/200.png", ConquestArt.face(0), ConquestArt.smallFace(159), ConquestArt.MAP, ConquestArt.kingdom(16))) {
                    assertTrue("${rom.name}: $p", java.io.File(dir, p).length() > 100)
                }
                ConquestArt.loadText(rom.toOkioPath(), dir.toOkioPath())
                assertTrue(rom.name, Conquest.maxLinks != null)
                val words = ConquestArt.words!!
                if ("Conquest" in rom.name) {
                    assertEquals(rom.name, Conquest.EPISODES, words.episodes.count { it.isNotBlank() })
                    assertTrue(rom.name, words.moves.all { it.isNotBlank() } && words.skills.all { it.isNotBlank() })
                } else assertTrue(words.items.isEmpty())
            } finally { dir.deleteRecursively() }
        }
    }
}
