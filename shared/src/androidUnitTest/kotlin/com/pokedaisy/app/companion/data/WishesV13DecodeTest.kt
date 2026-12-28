package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Pokémon Wishes of Tomorrow v1.3.2 and v1.3.0: 1.2.6 rebuilt (more species, moves, items and a map section), the two
 * sharing their RAM. 1.2.6's two saves load in both; the fixtures are those saves booted in each build, with the same
 * scripted battles as 1.2.6's (their READMEs).
 */
class WishesV13DecodeTest {
    private class Build(
        val key: String, val cfg: NativeConfig, val rom: String,
        val battle: String, val trainer: String, val next: String, val route: String, val random: String,
    )

    private val builds = listOf(
        Build("wishes_v1_3_2", NATIVE_WISHES_V1_3_2, "Pokemon Wishes of Tomorrow (v1.3.2).gba", "wishes_v1_3_2_battle",
            "wishes_v1_3_2_trainer", "wishes_v1_3_2_trainer_next", "wishes_v1_3_2_route", "wishes_v1_3_2_random"),
        Build("wishes_v1_3_0", NATIVE_WISHES_V1_3_0, "Pokemon Wishes of Tomorrow (v1.3.0).gba", "wishes_v1_3_0_battle",
            "wishes_v1_3_0_trainer", "wishes_v1_3_0_trainer_next", "wishes_v1_3_0_route", "wishes_v1_3_0_random"),
    )

    @Before fun setUp() {
        activeGame = GameKind.WISHES
        wishesV13 = true
    }

    @After fun tearDown() {
        activeGame = GameKind.FIRERED
        wishesV13 = false
        GuideRandomizer.romChanged()
    }

    private fun rom(b: Build): RomFileReader? = RomFileReader.load(RETAIL_ROM_DIR + b.rom)

    @Test
    fun `the save - party, bag, money and place`() {
        for (b in builds) {
            val t = decodeNative(b.key, b.cfg)
            assertEquals(b.key, listOf(155, 25, 6, 94, 448), t.party.take(5).map { it.species })
            assertEquals(listOf("Cyndaquil", "Pikachu", "Charizard", "Gengar", "Lucario"), t.party.take(5).map { speciesName(it.species) })
            assertEquals(listOf(12, 10, 36, 30, 25, 1), t.party.map { it.level })
            assertEquals(listOf(33, 29, 103, 77, 77, 11), t.party.map { it.maxHp })
            assertEquals(listOf(false, false, false, false, false, true), t.party.map { it.isEgg })
            val cyndaquil = t.party[0]
            assertEquals(listOf("Tackle", "Leer", "Smokescreen", "Ember"), cyndaquil.moves.map { lookupMove(it).name })
            assertEquals(listOf(35, 30, 20, 25), cyndaquil.pp.toList())
            assertEquals("Oran Berry", itemName(cyndaquil.heldItem))
            assertEquals(973L, expProgress(cyndaquil.species, cyndaquil.level, cyndaquil.exp)!!.levelStart)
            assertEquals(listOf(33, 18, 17, 23, 21, 20), cyndaquil.stats!!.stats)
            assertEquals("Charizardite X", itemName(t.party[2].heldItem))
            fun pocket(p: Int) = t.items.filter { it.pocket == p }.map { itemName(it.itemId) to it.quantity }
            assertEquals(listOf("Potion" to 5, "Super Potion" to 2, "Repel" to 2, "Rare Candy" to 1), pocket(POCKET_ITEMS))
            assertEquals(listOf("Poké Ball" to 10, "Great Ball" to 3, "Snag Ball" to 2), pocket(POCKET_POKE_BALLS))
            assertEquals(listOf("TM01" to 1), pocket(POCKET_TM_HM))
            assertEquals(listOf("Oran Berry" to 3), pocket(POCKET_BERRIES))
            assertPocketsInRange(t)
            assertEquals(3000L, t.money)
            assertFalse(t.inBattle)
            assertEquals(0xD1, t.regionMapSectionId)
            assertEquals("Munen Village", activeMapSecData[0xD1]!!.name)
            assertEquals(1610, b.cfg.eggSpecies)
        }
    }

    @Test
    fun `a scripted wild battle - the battlers, the menus`() {
        for (b in builds) {
            val cfg = b.cfg
            val ram = FixtureMemoryReader.load(b.battle)
            val t = decodeNative(b.battle, cfg)
            assertTrue(b.key, t.inBattle)
            val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
            assertEquals(Triple(155, 12, 33), Triple(me.species, me.level, me.hp))
            assertEquals(listOf(35, 30, 20, 25), me.pp.toList())
            assertEquals(66, me.ability)   // BLAZE
            val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
            assertEquals("Zigzagoon" to 5, speciesName(foe.species) to foe.level)
            assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, cfg))
            assertTrue(t.enemyParty.isEmpty())
            assertEquals(0, ram.readCoreMemory(cfg.actionCursor, 1)[0].toInt())
            assertEquals(0, ram.readCoreMemory(cfg.moveCursor, 1)[0].toInt())
        }
    }

    @Test
    fun `a trainer battle - the FOE TEAM, the next foe`() {
        for (b in builds) {
            val t = decodeNative(b.trainer, b.cfg)
            assertTrue(b.key, t.inBattle)
            // 1.3 gave GENERAL EDWARDS a new six (an EXCADRILL for the BLASTOISE), in its own order.
            assertEquals(EDWARDS, t.enemyParty.map { speciesName(it.species) })
            val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
            assertEquals(248, foe.species)
            assertEquals("Tyranitarite", itemName(foe.item))
            val next = decodeNative(b.next, b.cfg)
            assertEquals(listOf("Machop", "Meditite", "Machoke"), next.enemyParty.map { speciesName(it.species) })
            assertEquals(0, next.enemyParty[0].hp)
            assertEquals(2, next.enemyNext)
        }
    }

    @Test
    fun `the Pokédex - seen and caught, entries, the regional list`() {
        for (b in builds) {
            val cfg = b.cfg
            val dex = readPokedexState(FixtureMemoryReader.load(b.key), cfg, cfg.pokedex!!)!!
            assertEquals(setOf(6, 25, 94, 155, 448), dex.seen)
            assertEquals(setOf(6, 25, 94, 155, 448), dex.caught)
            val rom = rom(b) ?: continue
            PokedexSource.reader = rom
            val t = cfg.pokedex!!
            val order = PokedexSource.regionalOrder(t)!!
            assertEquals(214, order.size)
            assertEquals(163, order.indexOf(25))
            val cyndaquil = PokedexSource.entry(t, 155)!!
            assertEquals("Fire Mouse" to (5 to 79), cyndaquil.category to (cyndaquil.heightDm to cyndaquil.weightHg))
            assertEquals(listOf("Blaze"), cyndaquil.abilities)
            assertEquals("Flash Fire", cyndaquil.hiddenAbility)
            assertTrue(DexDetails.evolutions(t)!![155]!!.any { it.to == 156 && it.reqs == listOf(EvoReq.Level(14)) })
            assertEquals(listOf(LevelMove(1, 33), LevelMove(1, 43), LevelMove(6, 108)), DexDetails.levelUp(t, cfg.guideTables, 155)!!.take(3))
            // Its added species: names from its own tables.
            assertEquals("Amoonguss", speciesName(1581))
        }
    }

    /** 1.3.2 paints some item balls into the map, picked up through a sign's script: each looked at on the drawn map. */
    @Test
    fun `AREA map - the balls painted into Walnut Woods and Munen Village`() {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon Wishes of Tomorrow (v1.3.2).gba")
        assumeTrue("no Wishes of Tomorrow 1.3.2 in $RETAIL_ROM_DIR", rom != null)
        val t = AREA_MAP_TABLES[0x0e1f6fbcL]!!
        fun balls(num: Int) = AreaMarkers.read(t, AreaMap.MapId(0, num)) { a, n -> rom!!.readCoreMemory(a, n) }
            .filter { it.kind == AreaMarkers.Kind.BALL }.map { listOf(it.x, it.y, it.item, it.flag) }
        assertEquals(listOf(listOf(27, 25, 595, 0x44), listOf(18, 17, 598, 0x45), listOf(45, 28, 687, 0x28C)), balls(72))
        val village = listOf(listOf(10, 20, 609, 0x468), listOf(28, 9, 54, 0x470), listOf(18, 5, 392, 0x472))
        assertEquals(village, balls(57).filter { it in village })
        assertEquals(village, balls(85).filter { it in village })
    }

    @Test
    fun `GUIDE - HERE from the ROM, trainers`() {
        for (b in builds) {
            val rom = rom(b) ?: continue
            PokedexSource.reader = rom
            val t = b.cfg.guideTables!!
            assertTrue(b.key, guideTablesMatchRom(rom, t))
            assertEquals(GuideId.WISHES, guideId(GameKind.WISHES, t))
            val here = decodeNative(b.route, b.cfg)
            assertEquals(0 to 59, here.mapGroup to here.mapNum)
            assertEquals("Melting Mile", activeMapSecData[here.regionMapSectionId]!!.name)
            val route = GuideRomSource.encounters(t, 0, 59)!!
            // 1.2.6's eight and two more (HOPPIP, COTTONEE).
            assertEquals(
                setOf("Shinx", "Fletchling", "Sewaddle", "Sentret", "Igglybuff", "Ralts", "Caterpie", "Riolu", "Hoppip", "Cottonee"),
                route.grass.map { speciesName(it.species) }.toSet(),
            )
            assertEquals(100, route.grass.sumOf { it.percent })
            // The ROM's party for trainer 885 is what the battle put in gEnemyParty.
            assertEquals(EDWARDS, GuideRomSource.party(t, 885)!!.map { speciesName(it.species) })
        }
    }

    @Test
    fun `the randomizer - the game's own answers, HERE`() {
        for (b in builds) {
            val rom = rom(b) ?: continue
            PokedexSource.reader = rom
            GuideRandomizer.romChanged()
            val cfg = b.cfg
            val t = cfg.guideTables!!
            val p = readSaveProgress(FixtureMemoryReader.load(b.random), cfg, t)!!
            assertEquals(0x0E68C089L, WishesRandomizer.wildSeed(p))
            // What each build's own swap function returned for this save, called headless (the fixture's README).
            val dex = cfg.pokedex!!
            val info = SpeciesInfoView.read(dex.speciesInfo, dex.speciesCount, 0x104) { a, n -> rom.readCoreMemory(a, n) }
            val seed = 0x0E68C089L
            for ((from, to) in listOf(1 to 0xE1, 4 to 0x579, 7 to 0x1CA, 25 to 0x131, 155 to 0x36D, 261 to 0x25D, 263 to 0x9A,
                300 to 0x308, 448 to 0x2E9, 1000 to 0xA1, 1025 to 0x259, 1300 to 0x22A, 1580 to 0x518, 1581 to 0x278,
                1590 to 0x96, 1600 to 0x5F, 1609 to 0x116, 1610 to 0x64A, 0 to 0)) {
                assertEquals("${b.key} species $from", to, WishesRandomizer.species(from, seed, info, dex.speciesCount))
            }
            decodeNative(b.random, cfg)
            assertEquals(seed, GuideRandomizer.wildSeed)
            val route = GuideRomSource.encounters(t, 0, 59)!!
            assertEquals(
                setOf("Wailord", "Celebi", "Yanmega", "Stantler", "Porygon2", "Quilladin", "Golem", "Parasect", "Turtwig", "Sewaddle"),
                route.grass.map { speciesName(it.species) }.toSet(),
            )
            decodeNative(b.route, cfg)
            assertNull(GuideRandomizer.wildSeed)
        }
    }

    private companion object {
        val EDWARDS = listOf("Tyranitar", "Excadrill", "Corviknight", "Lucario", "Falinks", "Volcarona")
    }

    @Test
    fun `detected by hash`() {
        assertTrue(TelemetrySampler.WISHES_OF_TOMORROW_V1_3_2_SHA1 in TelemetrySampler.SUPPORTED_HACK_SHA1S)
        assertTrue(TelemetrySampler.WISHES_OF_TOMORROW_V1_3_0_SHA1 in TelemetrySampler.SUPPORTED_HACK_SHA1S)
    }

    /** 1.3.2's own 1 in 256 (docs/ROM_FEATURES.md, note 127), its foe's hidden values where its battles keep them. */
    @Test
    fun `1_3_2 - its shiny rule`() {
        assertEquals(256, ShinyOdds.HACK_SHINY_BELOW[TelemetrySampler.WISHES_OF_TOMORROW_V1_3_2_SHA1])
        assertTrue(TelemetrySampler.WISHES_OF_TOMORROW_V1_3_2_SHA1 in ShinyOdds.NATIONAL_SHA1S)
        assertFalse(TelemetrySampler.WISHES_OF_TOMORROW_V1_3_0_SHA1 in ShinyOdds.HACK_SHINY_BELOW)
        val cfg = NATIVE_WISHES_V1_3_2
        assertEquals(0x1F, cfg.partyMonLayout.shinyModifier)
        val target = ShinyOdds.targetFor(cfg.copy(shinyBelow = 256), national = true)!!
        assertEquals(0x02031EF0L, target.enemyParty)
        assertEquals(256, target.shinyBelow)
        // A foe at shiny value 255 and one at 256, as the game's battles had them: only the first is shiny.
        for ((personality, shiny) in listOf(0xA00DA42FL to true, 0xA1F2A42FL to false)) {
            val l = cfg.battleMonLayout
            val raw = ByteArray(l.size)
            fun put(at: Int, v: Long) { for (i in 0 until 4) raw[at + i] = (v ushr (8 * i)).toByte() }
            put(l.species, 25)
            put(0x4C, personality)
            put(0x80, 0x99399DE4L)
            assertEquals(shiny, decodeBattleMon(raw, 0, l, shinyBelow = 256)!!.shiny)
        }
        val file = rom(builds[0])
        assumeTrue("${builds[0].rom} not here", file != null)
        // SetBoxMonData's MON_DATA_IS_SHINY: movs r1, #255; ...; cmp r1, r3; adcs r2, r2.
        val code = file!!.readCoreMemory(0x081B946AL, 12).joinToString("") { "%02x".format(it) }
        assertEquals("ff2153400022" + "1b0c" + "9942" + "5241", code)
    }

    @Test
    fun `1_3_2 - PC anywhere, and no FLY`() {
        val b = builds[0]
        val file = rom(b)
        assumeTrue("${b.rom} not here", file != null)
        val before = activeUnmarkedNativeConfig
        try {
            activeUnmarkedNativeConfig = b.cfg
            val fns = fieldItemsForGame(GameKind.WISHES, "BPEE", 0)!!
            val support = fieldItemSupport(fns) { a, n -> file!!.readCoreMemory(a, n) }!!
            assertTrue(support.canPc)
            assertFalse(support.canFly || support.canFlight || support.canUse(28) || support.canGive(28))
            // 1.2.6 and 1.3.0 have their code elsewhere.
            for (other in listOf(NATIVE_WISHES, NATIVE_WISHES_V1_3_0)) {
                activeUnmarkedNativeConfig = other
                assertNull(fieldItemsForGame(GameKind.WISHES, "BPEE", 0))
            }
        } finally {
            activeUnmarkedNativeConfig = before
        }
    }

    @Test
    fun `1_3_2 - AREA has its last groups, and its item balls`() {
        val b = builds[0]
        val file = rom(b)
        assumeTrue("${b.rom} not here", file != null)
        val read = { a: Long, n: Int -> file!!.readCoreMemory(a, n) }
        val t = AREA_MAP_TABLES[0x0E1F6FBCL]!!
        assertTrue(AreaMap.matches(t, read))
        // Groups 34 to 74 are empty; MEGA DIMENSION's maps are in 75, past them.
        for (n in 0..18) assertTrue("75.$n", AreaMap.info(t, AreaMap.MapId(75, n), read) != null)
        assertTrue(AreaMap.info(t, AreaMap.MapId(76, 0), read) != null)
        assertNull(AreaMap.info(t, AreaMap.MapId(33, 1), read))
        assertEquals(0x08351AC8L, t.itemBallScript)
    }

    @Test
    fun `the case whose name starts with a drawn word`() {
        assertEquals("POKéBLOCK Case", itemName(722))
    }
}
