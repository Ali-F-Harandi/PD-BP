package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * HG Reloaded v0.9.6.4 ([HgReloaded]): its cart told from Heartfelt Gold's and retail's, its tables read from it (these skip
 * without the ROM: `-DromDir=`'s ../nds/), and its game read from headless captures (the hg_reloaded fixtures' READMEs).
 */
class HgReloadedTest {
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")
    private val rom = File(nds, "Pokemon HG Reloaded (v0.9.6.4).nds")

    @After
    fun reset() {
        hgReloaded = false
        HgReloaded.data = null
        NdsArt.names = null
        romGameCode = ""
        DsBoxes.reset()
        activeGame = GameKind.FIRERED
    }

    /** The fixture read as the app reads it; the forms by the cart when it's here, else by the two the fixtures hold. */
    private fun read(name: String): Telemetry {
        activeGame = GameKind.HEARTGOLD
        hgReloaded = true
        romLanguage = 'E'
        romGameCode = HgReloaded.CODE
        val cart = rom.isFile
        if (cart) HgReloaded.data = NdsArt.readHgReloaded(rom.toOkioPath())
        val forms = mapOf((19 to 1) to 1126, (52 to 1) to 1135)
        val cfg = if (cart) GEN4_HG_RELOADED else GEN4_HG_RELOADED.copy(formSpecies = { s, f -> forms[s to f] ?: s })
        return readGen4Telemetry(FixtureMemoryReader.load(name), cfg)
    }

    @Test
    fun `the field - party, bag, money, place and the Pokedex's bits`() {
        val t = read("hg_reloaded")
        assertFalse(t.inBattle)
        assertEquals(listOf(255 to 7, 700 to 12, 1075 to 30, 60 to 18), t.party.map { it.species to it.level })
        assertEquals(listOf(23, 35, 97, 47), t.party.map { it.hp })
        assertEquals(listOf(0, 537, 664, 0), t.party.map { it.heldItem })
        assertEquals(listOf(664 to 2, 700 to 3, 537 to 1, 79 to 5, 94 to 3), t.items.filter { it.pocket == 0 }.map { it.itemId to it.quantity })
        assertEquals(mapOf(800 to 1, 328 to 1, 420 to 1, 17 to 8, 149 to 4, 4 to 20),
            t.items.filter { it.pocket != 0 }.associate { it.itemId to it.quantity })
        assertEquals(3000L, t.money!!.toLong())
        assertEquals(Triple(68, 4, 7), Triple(t.mapNum, t.x, t.y))
        // The game's own Pokédex: SEEN 018, OBTAINED 006.
        assertEquals(18, t.pokedex!!.seen.size)
        assertEquals(setOf(19, 25, 60, 255, 650, 1025), t.pokedex!!.caught.toSet())
    }

    @Test
    fun `the boxes - two Pokemon, one of them a form`() {
        if (!rom.isFile) return
        DsBoxes.gen4 = NdsArt.readHgReloadedBoxes(rom.toOkioPath())
        val boxes = read("hg_reloaded").pcBoxes!!
        assertEquals(30, boxes.boxes.size)
        val mons = boxes.boxes.flatMap { it.mons.filterNotNull() }
        assertEquals(listOf(Triple(1126, 10, 28), Triple(25, 20, 44)), mons.map { Triple(it.species, it.level, it.maxHp) })
        // The editor doesn't open its saves: its records' other shapes aren't checked.
        assertEquals(null, NdsArt.readSaveTables(rom.toOkioPath()))
    }

    @Test
    fun `a wild battle - two forms against each other`() {
        val t = read("hg_reloaded_battle")
        assertTrue(t.inBattle)
        assertEquals(false, t.isTrainerBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(Triple(1126, 10, 22), Triple(me.species, me.level, me.hp))
        assertEquals(17 to 0, me.type1 to me.type2)      // DARK / NORMAL
        assertEquals(Triple(1135, 12, 31), Triple(foe.species, foe.level, foe.hp))
        assertEquals(17 to 17, foe.type1 to foe.type2)
        assertEquals(listOf(1135 to 12), t.battleFoes.map { it.species to it.level })
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
        // The POKéMON switch: the third was sent in, so it and the lead traded panels; the one out has none to tap.
        val r = FixtureMemoryReader.load("hg_reloaded_battle")
        val panels = t.party.mapIndexed { i, m -> gen4SwitchSlot(r, GEN4_HG_RELOADED.battle!!, m.personality, i) }
        assertEquals(listOf(2, 1, null, 3, 4, 5), panels)
    }

    @Test
    fun `a trainer battle - the foe's team`() {
        val t = read("hg_reloaded_trainer")
        assertTrue(t.inBattle)
        assertEquals(true, t.isTrainerBattle)
        assertEquals(155 to 5, t.battleMons[BATTLE_POS_OPPONENT_LEFT].let { it.species to it.level })
        assertEquals(listOf(155 to 5), t.enemyParty.map { it.species to it.level })
    }

    @Test
    fun `its own TMs and text printer - no patch of ours`() {
        activeGame = GameKind.HEARTGOLD
        hgReloaded = true
        assertTrue(ReusableTms.builtIn)
        assertTrue(DsInstantText.ownPrinter)
    }

    private fun sha1(f: File): String = java.security.MessageDigest.getInstance("SHA-1").let { md ->
        f.inputStream().use { i -> val b = ByteArray(1 shl 20); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        md.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun `the cart - told apart from its sibling and retail`() {
        if (!rom.isFile) return
        assertEquals(HgReloaded.V0_9_6_4_SHA1, sha1(rom))
        assertTrue(HgReloaded.matches(rom.toOkioPath()))
        assertFalse(HeartfeltGold.matches(rom.toOkioPath()))
        for (other in listOf("Pokemon - HeartGold Version (USA).nds", "Pokemon Heartfelt Gold (v1.0.15).nds", "Pokemon Sacred Gold (v1.05).nds")) {
            val f = File(nds, other)
            if (f.isFile) assertFalse(other, HgReloaded.matches(f.toOkioPath()))
        }
    }

    @Test
    fun `the cart - its names, types, moves, chart and forms`() {
        if (!rom.isFile) return
        val names = NdsArt.readNames(rom.toOkioPath())!!
        assertEquals("Chespin", names.species[700])
        assertEquals("Venusaurite", names.items[537])
        assertEquals("Exp. All", names.items[800])
        val data = NdsArt.readHgReloaded(rom.toOkioPath())!!
        val t = data.tables
        assertEquals(SpeciesTypes(9, 9), t.speciesTypes[35])           // Fairy
        assertEquals("Pound" to 40, t.moveData.getValue(1).let { it.name to it.power })
        assertEquals(2, t.moveCategories[45])
        assertEquals(200, t.typeChart[9 * 100 + 16])                    // Fairy on Dragon
        assertEquals(0, t.typeChart[16 * 100 + 9])
        assertEquals(50, t.typeChart[0 * 100 + 5])
        assertEquals(1076, data.formSpecies(3, 1))
        assertEquals(1363, data.formSpecies(951, 1))
        assertEquals(3, data.formSpecies(3, 0))
        val alola = data.formSpecies(19, 1)                              // RATTATA's other form: Dark / Normal, under its name
        assertTrue(alola >= HgReloaded.FIRST_FORM)
        assertEquals(setOf(17, 0), t.speciesTypes.getValue(alola).let { setOf(it.type1, it.type2) })
        assertEquals("Rattata", names.species[alola])
        assertEquals(6, data.base(1078))
        HgReloaded.data = data
        assertEquals(6, HgReloaded.nationalOf(1078))
        assertEquals(1025, HgReloaded.nationalOf(1075))
        assertEquals(0, HgReloaded.nationalOf(494))
        assertTrue(t.wildRates.size > 300)
    }

    @Test
    fun `the cart - its DEX pages, pictures and icons`() {
        if (!rom.isFile) return
        val dir = kotlin.io.path.createTempDirectory("hgreloaded-art").toFile()
        val before = NdsArt.dir
        try {
            HgReloaded.data = NdsArt.readHgReloaded(rom.toOkioPath())
            NdsArt.names = NdsArt.readNames(rom.toOkioPath())
            assertTrue(NdsArt.extractTo(rom.toOkioPath(), dir.toOkioPath()))
            NdsArt.dir = dir.toOkioPath()
            for (sp in listOf(1, 493, 494, 544, 1075, 1076, 1363)) assertTrue("icon $sp", File(dir, "${NdsArt.HG_RELOADED_ICONS}/$sp.png").isFile)
            for (it in listOf(1, 536, 537, 664, 799, 800)) assertTrue("item $it", File(dir, "${NdsArt.HG_RELOADED_ITEMS}/$it.png").isFile)
            val t = POKEDEX_HG_RELOADED
            val entries = (1..HeartfeltGold.LAST_NATIONAL).map { PokedexSource.entry(t, it) }
            assertEquals(emptyList<Int>(), entries.indices.filter { entries[it] == null })
            entries[0]!!.run { assertEquals(listOf(1, 12, 3, 28, 152), listOf(species, type1, type2, heightIn, weightLbs10)) }
            assertEquals(listOf("Rock Head", "Sturdy"), entries[73]!!.abilities)
            assertEquals(544, entries[493]!!.species)                    // the first past ARCEUS: the eggs and forms sit between
            assertEquals(listOf(103, 105, 72, 105, 75, 65), entries[898]!!.baseStats.toList())
            assertEquals(1075, entries[1024]!!.species)
            assertTrue(entries.all { it!!.description.length > 20 && (it.heightIn ?: 0) > 0 })
            PokedexSource.regionalOrder(t)!!.let { assertEquals(Triple(256, 152, 251), Triple(it.size, it.first(), it.last())) }
            val evo = Gen4Dex.evolutions(GEN4_DEX_HG_RELOADED)!!
            assertEquals(listOf(2 to listOf(EvoReq.Level(16))), evo.getValue(1).map { it.to to it.reqs })
            assertEquals(listOf(EvoReq.Level(7)), evo.getValue(79).first { it.to == 80 }.reqs)   // the hack's own, 37 in the original
            assertEquals(LevelMove(1, 33), Gen4Dex.levelUp(GEN4_DEX_HG_RELOADED, 1)!!.first())
            // TM01 on the game's own party screen: ABLE for CHESPIN, PIKACHU and POLIWAG, UNABLE for the others.
            val tm01 = listOf(255, 700, 1126, 1075, 25, 60).filter { sp -> Gen4Dex.machines(GEN4_DEX_HG_RELOADED, sp).orEmpty().any { it.move == 264 } }
            assertEquals(listOf(700, 25, 60), tm01)
            assertTrue(LevelMove(16, 194) in Gen4Dex.levelUp(GEN4_DEX_HG_RELOADED, 1075)!!)
        } finally {
            NdsArt.dir = before
            PokedexSource.romChanged()
            dir.deleteRecursively()
        }
    }
}
