package com.pokedaisy.app.companion.data

import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * NATIVE_MODERN_EMERALD (Pokémon Modern Emerald v3.6): a new game played headless (Classic preset), given six Pokémon and a bag
 * through its own givemon / additem and saved in the moving truck (the `modern_emerald` fixtures' READMEs); what each check
 * expects is what the game was given and what its own screens showed.
 */
class ModernEmeraldDecodeTest {
    private val cfg = NATIVE_MODERN_EMERALD

    private fun use(settings: ModernEmerald.Settings = ModernEmerald.Settings()) {
        activeGame = GameKind.EMERALD
        emeraldHack = ModernEmerald.text(settings)
    }

    @After fun tearDown() {
        emeraldHack = null
    }

    @Test
    fun `the save's party, bag, money and place`() {
        use()
        val ram = FixtureMemoryReader.load("modern_emerald")
        assertEquals(ModernEmerald.Settings(trainerId = ModernEmerald.read(ram, cfg).trainerId), ModernEmerald.read(ram, cfg))
        val t = decodeNative("modern_emerald", cfg)
        assertEquals(
            listOf("Treecko" to 5, "Sylveon" to 30, "Gardevoir" to 35, "Marill" to 12, "Gallade" to 40, "Mawile" to 20),
            t.party.map { speciesName(it.species) to it.level },
        )
        assertEquals(200, t.party[1].heldItem)   // LEFTOVERS
        assertTrue(t.party.all { it.hp == it.maxHp && it.maxHp > 0 })
        val bag = t.items.associate { itemName(it.itemId) to (it.quantity to it.pocket) }
        assertEquals(5 to POCKET_ITEMS, bag["Potion"])
        assertEquals(2 to POCKET_ITEMS, bag["Repel"])
        assertEquals(10 to POCKET_POKE_BALLS, bag["Poké Ball"])
        assertEquals(3 to POCKET_BERRIES, bag["Oran Berry"])
        assertEquals(1, t.items.count { it.pocket == POCKET_TM_HM })
        assertPocketsInRange(t)
        assertEquals(3000L, t.money)
        assertEquals(0, t.playerGender)
        assertFalse(t.inBattle)
        // The moving truck (MAP_INSIDE_OF_TRUCK, MAPSEC_INSIDE_OF_TRUCK): Emerald's map ids.
        assertEquals(25 to 40, t.mapGroup to t.mapNum)
        assertEquals(84, t.regionMapSectionId)
    }

    @Test
    fun `a scripted wild battle`() {
        use()
        val ram = FixtureMemoryReader.load("modern_emerald_battle")
        val t = decodeNative("modern_emerald_battle", cfg)
        assertTrue(t.inBattle)
        assertFalse(t.isDoubleBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals("Treecko" to 5, speciesName(me.species) to me.level)
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("Zigzagoon" to 5, speciesName(foe.species) to foe.level)
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, cfg))
        assertTrue(t.enemyParty.isEmpty())
        assertEquals(listOf(288 to 5), t.battleFoes.map { it.species to it.level })
    }

    @Test
    fun `its names, types and chart follow the save's settings`() {
        use()
        assertEquals("Sylveon", speciesName(444))
        assertEquals("Dark Pulse", lookupMove(355).name)
        assertEquals("Timid Mint", itemName(397))
        assertEquals("Fairy", typeName(ModernEmerald.FAIRY))
        assertFalse(movesAreVanilla)
        fun types(species: Int) = activeSpeciesTypeData.getValue(species).let { typeName(it.type1) to typeName(it.type2) }
        // Classic: FAIRY TYPE off keeps GARDEVOIR Psychic (its types_old); new species are Fairy regardless.
        assertEquals("Psychic" to "Psychic", types(394))
        assertEquals("Fairy" to "Fairy", types(444))
        // Gen VI+ chart: Fairy beats Dragon, Dragon doesn't touch it.
        assertEquals(200, activeTypeEffectiveness[18 * 100 + 16])
        assertEquals(0, activeTypeEffectiveness[16 * 100 + 18])
        // FAIRY TYPE on: GARDEVOIR is Psychic / Fairy.
        use(ModernEmerald.Settings(fairyTypes = true))
        assertEquals("Psychic" to "Fairy", types(394))
        // The Modern chart is the other table.
        assertNotEquals(ModernEmerald.typeChart(ModernEmerald.Settings()), ModernEmerald.typeChart(ModernEmerald.Settings(modernChart = true)))
    }

    @Test
    fun `the randomizer's types are its seeded ones`() {
        val plain = ModernEmerald.Settings(trainerId = 0x8750F482)
        val random = plain.copy(randomTypes = true)
        val a = ModernEmerald.speciesTypes(277, random)!!
        assertEquals(a, ModernEmerald.speciesTypes(277, random))   // the same every time for one trainer ID
        assertTrue(a.type1 != 9 && a.type2 != 9)
        // CHAOS draws fresh numbers in the game: nothing to follow, the plain types stay.
        assertEquals(ModernEmerald.speciesTypes(277, plain), ModernEmerald.speciesTypes(277, random.copy(chaos = true)))
    }

    @Test
    fun `a Modern-preset save on Route 101 - its flags, vars and wild set`() {
        // The modern_emerald_modern fixture's README: the badges set by the game's own setflag, Route 101's on-load script
        // setting VAR_ENCOUNTER_TABLE to 2 (Modern, day).
        val t = GUIDE_TABLES_MODERN_EMERALD
        assertEquals(t, cfg.guideTables)
        val p = readSaveProgress(FixtureMemoryReader.load("modern_emerald_modern"), cfg, t)!!
        assertTrue(p.flag(0x860) && p.flag(0x861) && (0x867..0x86E).all { p.flag(it) } && !p.flag(0x862))
        assertEquals(2, p.variable(0x4083))
        assertEquals(1, t.wildSetOf(0, 16, p))
        assertEquals(2, t.otherTimeSetOf(0, 16, p))
        assertTrue(t.isNightSet(2) && !t.isNightSet(1))
        val decoded = decodeNative("modern_emerald_modern", cfg)
        assertEquals(0 to 16, decoded.mapGroup to decoded.mapNum)
    }

    @Test
    fun `its wild sets follow VAR_ENCOUNTER_TABLE`() {
        val t = GUIDE_TABLES_MODERN_EMERALD
        fun at(v: Int) = SaveProgress(ByteArray(0x12C), ByteArray(0x200).also { it[0x83 * 2] = v.toByte() })
        assertEquals(0, t.wildSetOf(0, 16, null))
        assertEquals(0, t.wildSetOf(0, 16, at(0)))   // before any map set it
        assertEquals(0, t.wildSetOf(0, 16, at(1)))   // ORIG
        assertEquals(1, t.wildSetOf(0, 16, at(2)))   // NEW, day
        assertEquals(2, t.wildSetOf(0, 16, at(3)))   // NEW, night
        assertNull(t.otherTimeSetOf(0, 16, at(1)))
        assertEquals(1, t.otherTimeSetOf(0, 16, at(3)))
    }

    @Test
    fun `its ROM - guide tables, bosses, Route 101's three wild sets, area data`() {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon Modern Emerald (v3.6).gba")
        assumeTrue("Modern Emerald's ROM isn't here", rom != null)
        use()
        PokedexSource.reader = rom!!
        val t = GUIDE_TABLES_MODERN_EMERALD
        assertTrue(guideTablesMatchRom(rom, t))
        // Every boss: retail Emerald's trainer ids, each team read from its own gTrainers.
        val guide = gameGuide(t.guide)!!
        assertEquals("CHAMPION WALLACE", guide.bosses.last().title)
        for (id in guide.bosses.flatMap { it.trainers(SaveProgress(ByteArray(0x12C), ByteArray(0x200))) }) {
            val team = GuideRomSource.party(t, id)
            assertTrue("trainer $id", team != null && team.size in 1..6 && team.all { it.species in 1..461 && it.level in 1..100 && it.moves.isNotEmpty() })
        }
        // ROXANNE's team as trainers.h has it (sParty_Roxanne1) starts with GEODUDE.
        val roxanne = GuideRomSource.party(t, 265)!!
        assertEquals("Geodude", speciesName(roxanne.first().species))
        // Route 101: the original set, then the modern day's and night's (gRoute101, gRoute101_2, gRoute101_2_N).
        val sets = (0..2).map { GuideRomSource.encounters(t, 0, 16, it)!! }
        assertTrue(sets.all { s -> s.grass.sumOf { it.percent } == 100 })
        assertEquals(3, sets.map { it.grass }.distinct().size)
        assertEquals(3, GuideRomSource.encounterSets(t, 0, 16).size)
        // Route 105 has two (no night set): NEW at night falls back to the day's, as the game does.
        assertEquals(2, GuideRomSource.encounterSets(t, 0, 20).size)
        assertEquals(GuideRomSource.encounters(t, 0, 20, 1), GuideRomSource.encounters(t, 0, 20, 2))
        assertTrue(allAreaThings(GuideId.MODERN_EMERALD).isNotEmpty())
    }

    @Test
    fun `the Modern-preset save's Pokedex and its settings`() {
        // The six given by givemon (TREECKO, SWELLOW, PELIPPER, MARILL, GALLADE, SYLVEON): its own dex numbers, seen and
        // caught in all three copies; no National Dex yet.
        val r = FixtureMemoryReader.load("modern_emerald_modern")
        val s = ModernEmerald.read(r, cfg)
        assertTrue(s.newStats && s.modernMoves && s.modernTypes && s.fairyTypes)
        val t = ModernEmerald.dexFor(cfg.pokedex!!)
        val dex = readPokedexState(r, cfg, t)!!
        assertEquals(setOf(183, 252, 277, 279, 399, 416), dex.caught)
        assertEquals(dex.caught, dex.seen)
        assertFalse(dex.national)
    }

    @Test
    fun `its ROM - the DEX's pages, stats by NEW STATS, evolutions and learnsets by MODERN MOVES`() {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon Modern Emerald (v3.6).gba")
        assumeTrue("Modern Emerald's ROM isn't here", rom != null)
        use()
        PokedexSource.reader = rom!!
        val base = POKEDEX_MODERN_EMERALD
        assertEquals(base, cfg.pokedex)
        assertTrue(pokedexMatchesRom(rom, base))
        try {
            ModernEmerald.current = ModernEmerald.Settings(newStats = false, modernMoves = false)
            val classic = ModernEmerald.dexFor(base)
            ModernEmerald.current = ModernEmerald.Settings(newStats = true, modernMoves = true)
            val modern = ModernEmerald.dexFor(base)
            assertNotEquals(classic, modern)
            // species_info.h: PIKACHU's Defense 40 (_old 30) and Sp. Atk 50 (_old 40), the rest unchanged.
            assertEquals(listOf(35, 55, 30, 90, 40, 50), PokedexSource.baseStats(classic, 25)!!.toList())
            assertEquals(listOf(35, 55, 40, 90, 50, 50), PokedexSource.baseStats(modern, 25)!!.toList())
            // Its own numbers: GALLADE is No. 399 (after Deoxys' 386, MIME JR. 387 ...), SYLVEON 416, Galar MOLTRES 432.
            val gallade = PokedexSource.entry(modern, 399)!!
            assertEquals("Gallade", speciesName(gallade.species))
            assertEquals(432, PokedexSource.nationalOf(modern, 461))
            assertEquals(252, PokedexSource.regionalOrder(modern)!!.first())
            // EEVEE: three stones, friendship by day / night, then three holding an item (its method 26).
            val eevee = DexDetails.family(modern, 133)!!.filter { it.from == 133 }
            assertEquals(8, eevee.size)
            assertTrue(eevee.none { EvoReq.Special in it.reqs })
            assertEquals(3, eevee.count { l -> l.reqs.any { it is EvoReq.Hold } })
            // KIRLIA (393) -> GALLADE (423): EVO_LEVEL_MALE_MORNING 30, its method 25.
            val gallade423 = DexDetails.family(modern, 393)!!.single { it.from == 393 && it.to == 423 }
            assertEquals(listOf(EvoReq.Level(30), EvoReq.Gender(female = false), EvoReq.Time(EvoTime.MORNING)), gallade423.reqs)
            // The two learnsets differ somewhere, and each starts BULBASAUR the way its table does.
            val g = GUIDE_TABLES_MODERN_EMERALD
            val a = DexDetails.levelUp(classic, g, 1)!!
            val b = DexDetails.levelUp(modern, g, 1)!!
            assertTrue(a.isNotEmpty() && b.isNotEmpty() && a.all { it.level in 1..100 } && b.all { it.level in 1..100 })
            assertTrue((1..461).any { DexDetails.levelUp(classic, g, it) != DexDetails.levelUp(modern, g, it) })
            assertTrue(DexDetails.tmhmMoves(modern)!!.size == 58)
        } finally {
            ModernEmerald.current = ModernEmerald.Settings()
        }
    }

    @Test
    fun `its ROM - the field items', FLY's and FREE FLIGHT's code where the records have it`() {
        val rom = java.io.File(RETAIL_ROM_DIR + "Pokemon Modern Emerald (v3.6).gba").takeIf { it.isFile }?.readBytes()
        assumeTrue("Modern Emerald's ROM isn't here", rom != null)
        val fns = cfg.fieldItems!!
        val read = { a: Long, n: Int -> rom!!.copyOfRange((a - 0x08000000).toInt(), (a - 0x08000000).toInt() + n) }
        assertTrue(fieldItemCodeMatches(fns, read))
        assertTrue(flyCodeMatches(fns.fly!!, read))
        val f = fns.flight!!
        assertTrue(flightCodeMatches(f, read))
        assertTrue(flightSurfMatches(f, read))
        assertTrue(flightAllowed(GameKind.EMERALD, retail = false, flight = f))
        // mgba_dump's `flighton` line, for the headless flights.
        println("flighton " + f.words(water = true).joinToString(" ") { "0x%X".format(it) })
    }

    @Test
    fun `the Modern-preset save's trainer card, as the game draws it`() {
        // The game's own card for this save (headless, START > its name): IDNo.49849, ₽3000, Pokédex 5, 0:00, all eight
        // badges, the green card (no stars), an empty back.
        val c = readTrainerCard(FixtureMemoryReader.load("modern_emerald_modern"), NATIVE_MODERN_EMERALD)!!
        assertEquals(CardStyle.MODERN_EMERALD, c.style)
        assertEquals("Aaaaaaa", c.nameText)
        assertEquals(49849, c.trainerId)
        assertEquals(3000L, c.money)
        assertEquals(5, c.dexCaught)
        assertEquals(0 to 0, c.hours to c.minutes)
        assertEquals(0xFF, c.badges)
        assertEquals(0, c.stars)
        assertEquals(0 to 0, c.linkWins to c.trades)
    }

    @Test
    fun `its ROM - TMs from the bag and FLASH pick its own tables by their code`() {
        val path = RETAIL_ROM_DIR + "Pokemon Modern Emerald (v3.6).gba"
        assumeTrue("Modern Emerald's ROM isn't here", java.io.File(path).isFile)
        val b = java.io.File(path).readBytes()
        val read = { addr: Long, len: Int -> b.copyOfRange((addr - 0x08000000).toInt(), (addr - 0x08000000).toInt() + len) }
        // It runs as an Emerald hack (a rebuild): Recharged Emerald's three tables are offered beside its own, the CRCs decide.
        assertEquals(TM_MODERN_EMERALD, tmCandidatesFor(GameKind.EMERALD, "BPEE", 0, rebuild = true).single { tmCodeMatches(it, read) })
        val flash = flashCandidatesFor(GameKind.EMERALD, "BPEE", 0, rebuild = true).single { flashCodeMatches(it, read) }
        assertEquals(FLASH_MODERN_EMERALD, flash)
        assertEquals(flash, flashBadgeRule(flash, read))
    }

    @Test
    fun `its ROM - LEVEL CAP answers for its own cap routine`() {
        val path = RETAIL_ROM_DIR + "Pokemon Modern Emerald (v3.6).gba"
        assumeTrue("Modern Emerald's ROM isn't here", java.io.File(path).isFile)
        val found = LevelCap.find(path.toPath())!!
        val w = LevelCap.writes(found, 15).single()
        assertEquals(0x0820D684L, w.addr)
        assertEquals(listOf(0x0F, 0x20, 0x70, 0x47), w.value.map { it.toInt() and 0xFF })
    }

    @Test
    fun `its ROM - REUSABLE TMS turns its own finite-TMs check into a branch`() {
        val path = RETAIL_ROM_DIR + "Pokemon Modern Emerald (v3.6).gba"
        assumeTrue("Modern Emerald's ROM isn't here", java.io.File(path).isFile)
        // Task_LearnedMove: `if (item < ITEM_HM01 && FlagGet(FLAG_FINITE_TMS) == TRUE) RemoveBagItem(item, 1)`; the bne
        // after FlagGet made a b to the same place. Taught headless with flag 0x71 set: TM09 gone without, kept with it.
        val site = ReusableTms.find(path.toPath()).single()
        assertEquals(0x0816EA70L, site.at)
        assertEquals(0x0816EA80L, site.branch)
        assertEquals(listOf(0xC0, 0xE7), site.value.map { it.toInt() and 0xFF })
    }
}
