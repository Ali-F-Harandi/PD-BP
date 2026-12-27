package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * Boundless Black 2 v1.0, v1.0.8, v1.0.9, v1.0.10, v1.1.0 and the add-ons ([BoundlessBlack2]): Black 2's reader on its RAM (a new game played
 * headless: the boundless_black2* fixtures' READMEs; v1.0.8's, v1.0.9's, v1.0.10's and v1.1.0's, boundless_black2_v108* / _v109* / _v1010* /
 * _v110*, that game's save loaded
 * in each) and its tables
 * read from the cart (skips without the ROM: `-DromDir=`'s ../nds/).
 */
class BoundlessBlack2Test {
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")
    private val rom = File(nds, "Pokemon Boundless Black 2 (v1.0).nds")
    private val rom108 = File(nds, "Pokemon Boundless Black 2 (v1.0.8).nds")
    private val rom109 = File(nds, "Pokemon Boundless Black 2 (v1.0.9).nds")
    private val romDefinitive = File(nds, "Pokemon Boundless Black 2 (v1.0.9) (Definitive Edition).nds")
    private val romOverworld = File(nds, "Pokemon Boundless Black 2 (v1.0.9) (Overworld Encounters).nds")
    private val rom1010 = File(nds, "Pokemon Boundless Black 2 (v1.0.10).nds")
    private val rom110 = File(nds, "Pokemon Boundless Black 2 (v1.1.0).nds")
    private val romDefinitive110 = File(nds, "Pokemon Boundless Black 2 (v1.1.0) (Definitive Edition).nds")

    private fun read(fixture: String, build: BoundlessBlack2.Build = BoundlessBlack2.V1_0, reader: MemoryReader? = null): Telemetry {
        activeGame = GameKind.BLACK2
        boundlessBlack2 = true
        BoundlessBlack2.build = build
        romLanguage = 'E'
        romGameCode = ""
        return readGen5Telemetry(reader ?: FixtureMemoryReader.load(fixture), gen5ConfigFor(GameKind.BLACK2)!!)
    }

    @After
    fun reset() {
        boundlessBlack2 = false
        BoundlessBlack2.data = null
        BoundlessBlack2.build = null
        NdsArt.names = null
        NdsArt.dir = null
        DsMoveStats.hackStats = null
        DsMoveStats.hackEffects = null
    }

    @Test
    fun `the config - Black 2's addresses, its own DEX, the Town Map from the cart`() {
        boundlessBlack2 = true
        assertEquals(GEN5_BLACK2_BOUNDLESS, gen5ConfigFor(GameKind.BLACK2))
        assertEquals(GEN5_BLACK2.saveControlPtr, GEN5_BLACK2_BOUNDLESS.saveControlPtr)
        assertEquals(GEN5_BLACK2.gameSystemPtr, GEN5_BLACK2_BOUNDLESS.gameSystemPtr)
        assertEquals(GEN5_BLACK2.battle, GEN5_BLACK2_BOUNDLESS.battle)
        assertEquals(POKEDEX_BOUNDLESS, GEN5_BLACK2_BOUNDLESS.pokedexTables)
        assertEquals(1025, POKEDEX_BOUNDLESS.nationalCount)
        assertEquals(BoundlessBlack2.LAST_SPECIES, GEN5_BLACK2_BOUNDLESS.maxSpecies)
        assertEquals(649, GEN5_BLACK2_BOUNDLESS.pokedexSpecies)
        assertTrue(GEN5_BLACK2_BOUNDLESS.townMapPlaces.isEmpty())             // read from the cart (Data.townMapPlaces)
        assertNull(boundlessTownMap())                                        // not before they're read
        assertNull(guideId(GameKind.BLACK2, null))
        boundlessBlack2 = false
        assertEquals(GEN5_BLACK2, gen5ConfigFor(GameKind.BLACK2))
    }

    @Test
    fun `the field - a new game with its first Pokemon`() {
        val t = read("boundless_black2")
        assertFalse(t.inBattle)
        assertEquals(listOf(498), t.party.map { it.species })
        val lead = t.party[0]
        assertEquals(5 to (22 to 22), lead.level to (lead.hp to lead.maxHp))
        assertEquals(listOf(33, 39, 0, 0), lead.moves.toList())
        assertEquals(listOf(621, 437), t.items.map { it.itemId })             // the two key items a new game starts with
        assertEquals(3000L, t.money)
        assertEquals(427, t.mapNum)
        assertEquals("Aspertia City", t.mapSecName)
        // The save's own Pokédex: the first Pokemon (before the rival's battle); nothing in the hack's own block yet.
        val dex = t.pokedex!!
        assertEquals(setOf(498), dex.caught)
        assertEquals(setOf(498), dex.seen)
        assertFalse(dex.national)
    }

    @Test
    fun `a wild battle with an added species - BATTLE and the hack's own Pokedex`() {
        val t = read("boundless_black2_wild")
        assertTrue(t.inBattle)
        assertEquals(false, t.isTrainerBattle)
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(870 to 75, foe.species to foe.level)                     // MABOSSTIFF: past retail's 649
        assertEquals(foe.maxHp, foe.hp)
        assertEquals(listOf(870), t.battleFoes.map { it.species })
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(498 to 6, me.species to me.level)
        assertEquals(25 to 25, me.hp to me.maxHp)
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
        assertEquals(317, t.mapNum)
        // Its sighting is in the hack's own block (bit 870); by Dex number once the cart's table is read.
        assertFalse(943 in t.pokedex!!.seen)
        BoundlessBlack2.data = BoundlessBlack2.Data(BoundlessBlack2.V1_0, fakeTables, mapOf(870 to 943), emptyMap(), emptyMap())
        val dex = read("boundless_black2_wild").pokedex!!
        assertTrue(943 in dex.seen)
        assertFalse(943 in dex.caught)
        assertTrue(498 in dex.caught)
        assertTrue(dex.national)                                              // seen outside the Unova Dex
    }

    @Test
    fun `Johto - FLY's landing, its arrival flag in the hack's own bank, the Town Map and FLY`() {
        assumeTrue("no Boundless Black 2 ROM at $rom", rom.isFile)
        NdsArt.names = NdsArt.readNames(rom.toOkioPath())
        BoundlessBlack2.data = NdsArt.readBoundless(rom.toOkioPath())
        val d = BoundlessBlack2.data!!
        val t = read("boundless_black2_johto")
        assertEquals(1028, t.mapNum)
        assertEquals("New Bark Town", t.mapSecName)
        val newBark = d.townMapPlaces[d.townMapZones[1028]]
        assertEquals(newBark.x / 8 to newBark.y / 8, t.regionMapTile)
        assertEquals(newBark.place, t.regionMapSectionId)                     // the cart's place, not Black 2's table's
        assertTrue(newBark.x > 256)                                           // Johto's half of the map
        // townsVisited: a bit for each flag the map marks; Aspertia's, Accumula's (the save's) and New Bark's (the bank's).
        val flags = BoundlessBlack2.markFlags(d.townMapPlaces)
        val visited = flags.filterIndexed { k, _ -> (t.townsVisited!! shr k) and 1L != 0L }
        assertTrue(visited.toString(), 15803 in visited)
        fun flagOf(zone: Int) = d.townMapPlaces[d.townMapZones[zone]].flag
        assertEquals(listOf(flagOf(397), flagOf(427), 15803), visited)        // Accumula Town, Aspertia City, New Bark
        assertFalse(15809 in visited)                                         // Olivine City: not yet
        val reader = FixtureMemoryReader.load("boundless_black2_johto")
        val ram = { a: Long, n: Int -> reader.readCoreMemory(a, n) }
        assertEquals(true, gen5BankFlag(ram, GEN5_BLACK2_BOUNDLESS, 15803))
        assertEquals(false, gen5BankFlag(ram, GEN5_BLACK2_BOUNDLESS, 15804))
        assertNull(gen5BankFlag(ram, GEN5_BLACK2_BOUNDLESS, 2471))            // the save's own
        // FLY offers the three towns arrived at, New Bark Town by its place.
        val open = gen5OpenFlySpots(ram, GEN5_BLACK2_BOUNDLESS, gen5FlySpots(GameKind.BLACK2))
        assertEquals(listOf("Accumula Town", "Aspertia City", "New Bark Town"), open.map { NdsArt.names!!.place(it) })
        // The Town Map's mark for New Bark Town lights with that bit.
        val model = boundlessTownMap()!!
        val mark = model.marks.first { it.x == newBark.x && it.y == newBark.y }
        assertEquals(flags.indexOf(15803), mark.visitedFlag)
    }

    private val fakeTables = Black2Redux.Data(
        emptyMap(), emptyMap(), emptyMap(), emptyMap(), IntArray(0), ByteArray(0), emptyMap(), emptyList(),
    )

    @Test
    fun `the first trainer battle - both sides at the command menu`() {
        val t = read("boundless_black2_battle")
        assertTrue(t.inBattle)
        assertEquals(true, t.isTrainerBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(498 to 5, me.species to me.level)
        assertEquals(18 to 22, me.hp to me.maxHp)                             // as the game's own box read
        assertEquals(10 to 10, me.type1 to me.type2)
        assertEquals(listOf(33, 39, 0, 0), me.moves.toList())
        assertEquals(listOf(34, 30, 0, 0), me.pp.toList())
        assertEquals(501 to 5, foe.species to foe.level)
        assertEquals(15 to 20, foe.hp to foe.maxHp)
        assertEquals(11 to 11, foe.type1 to foe.type2)
        assertEquals(listOf(501), t.battleFoes.map { it.species })
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    @Test
    fun `an added item's icon follows the game's own rule`() {
        val gaps = intArrayOf(700, 701, 824)
        assertEquals((0x401 shl 16) or 0x402, BoundlessBlack2.newItemIcon(534, gaps))
        assertEquals((0x403 shl 16) or 0x404, BoundlessBlack2.newItemIcon(535, gaps))
        assertEquals((0x405 shl 16) or 0x406, BoundlessBlack2.newItemIcon(639, gaps))   // the first added item: pair 2
        assertNull(BoundlessBlack2.newItemIcon(700, gaps))                               // listed: no icon of its own
        assertEquals(0x401 + 2 * (702 - 637 - 2), BoundlessBlack2.newItemIcon(702, gaps)!! ushr 16)
        assertNull(BoundlessBlack2.newItemIcon(638, gaps))                               // retail's last: retail's table
        assertNull(BoundlessBlack2.newItemIcon(1179, gaps))
        assertEquals(498, BoundlessBlack2.iconNumber(498))
        assertEquals(710 + 41, BoundlessBlack2.iconNumber(710))
    }

    @Test
    fun `the battle touch panels are Black 2's`() {
        assertEquals(com.pokedaisy.app.NdsBattleTaps.GEN5, com.pokedaisy.app.NdsBattleTaps.layoutFor(BoundlessBlack2.CODE))
        assertTrue(WideTables.ndsKnows(BoundlessBlack2.CODE, 0))
        assertNull(DsWildRates.resolver(null, BoundlessBlack2.CODE))              // by its cart only (below)
        assertEquals(DsCartFeatures(), DsWildRates.cartFeatures(null, BoundlessBlack2.CODE, 0))
    }

    @Test
    fun `the cart - detection, names and its own tables`() {
        assumeTrue("no Boundless Black 2 ROM at $rom", rom.isFile)
        val path = rom.toOkioPath()
        assertTrue(BoundlessBlack2.matches(path))
        assertFalse(Black2Redux.matches(path))
        for (other in listOf("Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced) [b].nds", "Pokemon Blaze Black 2 Redux (v1.4.1).nds")) {
            val f = File(nds, other)
            if (f.isFile) assertFalse(other, BoundlessBlack2.matches(f.toOkioPath()))
        }
        // A build with the same header but other code (a hotfix) isn't taken as v1.0: one ARM9 byte changed.
        java.io.RandomAccessFile(rom, "r").use { f ->
            val read = { off: Long, len: Int ->
                ByteArray(len).also { f.seek(off); f.readFully(it) }.also {
                    val hit = BoundlessBlack2.SIG_ARM9_OFFSET + 0x1000 - off
                    if (hit in 0 until len) it[hit.toInt()] = (it[hit.toInt()] + 1).toByte()
                }
            }
            assertNull(BoundlessBlack2.buildOf(read, BoundlessBlack2.BUILDS, search = false))
            // ... it's found in the cart instead (BoundlessFinderTest), and it's still Boundless Black 2, so NOT SUPPORTED names it and the builds that are.
            assertTrue(BoundlessBlack2.isAnyBuild(read))
            assertEquals("this Boundless Black 2 build isn't supported: v1.0, v1.0.8, v1.0.9, v1.0.10, v1.1.0, the Definitive Edition and the " +
                "Overworld Encounters add-on are (PATCH A ROM makes v1.1.0 from a clean Black 2)", BoundlessBlack2.UNSUPPORTED_BUILD)
        }
        assertTrue(BoundlessBlack2.isAnyBuild { off, len -> java.io.RandomAccessFile(rom, "r").use { f -> ByteArray(len).also { f.seek(off); f.readFully(it) } } })
        for (other in listOf("Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced) [b].nds", "Pokemon Blaze Black 2 Redux (v1.4.1).nds")) {
            val f = File(nds, other)
            if (f.isFile) java.io.RandomAccessFile(f, "r").use { r ->
                assertFalse(other, BoundlessBlack2.isAnyBuild { off, len -> ByteArray(len).also { r.seek(off); r.readFully(it) } })
            }
        }
        val names = NdsArt.readNames(path)!!
        assertEquals('E', names.language)
        assertEquals("Cutiefly", names.species(721))
        assertEquals("Moonblast", names.move(585))
        assertEquals("Gengarite", names.item(639))
        val d = NdsArt.readBoundless(path)!!
        val t = d.tables
        assertEquals(1546, t.speciesTypes.keys.max())                         // the species to 1085, then the forms' records
        assertEquals(SpeciesTypes(9, 9), t.speciesTypes[35])                  // Fairy is the app's 9
        assertEquals(SpeciesTypes(6, 9), t.speciesTypes[721])                 // an added species: Bug / Fairy
        assertEquals(SpeciesTypes(10, 10), t.speciesTypes[498])
        assertEquals(919, t.moveData.keys.max())
        assertEquals(Triple("Moonblast", 9, 95), t.moveData.getValue(585).let { Triple(it.name, it.type, it.power) })
        assertEquals(1, t.moveCategories[585])                                // special
        assertEquals(0, t.moveCategories[33])                                 // Tackle: physical
        // Gen 6's chart, from the code the hack added.
        assertEquals(200, t.typeChart[9 * 100 + 16])
        assertEquals(0, t.typeChart[16 * 100 + 9])
        assertEquals(200, t.typeChart[3 * 100 + 9])
        assertEquals(0, t.typeChart[0 * 100 + 7])
        assertNull(t.typeChart[7 * 100 + 8])                                  // Ghost on Steel: 1x since Gen 6
        // Fire (the app's 10) defending: Water, Ground, Rock 2x, Normal 1x, Fire, Grass ½x (a player's Tepig read as Rock).
        assertEquals(200, t.typeChart[11 * 100 + 10])
        assertEquals(200, t.typeChart[4 * 100 + 10])
        assertEquals(200, t.typeChart[5 * 100 + 10])
        assertNull(t.typeChart[0 * 100 + 10])
        assertEquals(50, t.typeChart[10 * 100 + 10])
        assertEquals(50, t.typeChart[12 * 100 + 10])
        // Retail's machines kept, 25 more past TM95 by item.
        assertEquals(tmMovesBlack.toList(), t.machines.toList())
        assertEquals(BoundlessBlack2.NEW_MACHINE_COUNT, d.newMachines.size)
        assertEquals(581, d.newMachines[1024])                                // TM96
        assertEquals(431, d.newMachines[1178])                                // HM07
        // The added species: their National Dex numbers and icon palettes from one table.
        assertEquals(656, d.national[710])
        assertEquals(742, d.national[721])
        assertEquals(BoundlessBlack2.NEW_SPECIES_COUNT, d.national.size)
        assertTrue(d.national.values.all { it in 650..1025 })
        assertEquals(1, t.iconPalettes[721].toInt())
        assertEquals(iconPalettesBlack2[498], t.iconPalettes[498])
        // Item icons: retail's table, items 534 / 535 redrawn, the added items' pairs after retail's 1025 members.
        assertEquals(itemIconsBlack2[1], t.itemIcons[1])
        assertEquals((0x401 shl 16) or 0x402, t.itemIcons[534])
        assertEquals((0x405 shl 16) or 0x406, t.itemIcons[639])
        // Places: nine bits a zone (the game has 326), Johto's past 255.
        assertEquals("Aspertia City", names.place(d.zonePlaces.getValue(427)))
        assertEquals("Ecruteak City", names.place(d.zonePlaces.getValue(1100)))
        assertEquals(4, t.wildRates.size)
        assertTrue(t.wildRates.all { it.size % 3 == 0 && it.isNotEmpty() })
        // WILD ENCOUNTERS' rates: Route 1's as the game held in RAM headless (1, 3, 1, 10 / 1, 50, 1).
        val rates = DsWildRates.resolve(path, BoundlessBlack2.CODE)!!
        val route1 = (rates.indices step 3).first { rates[it] == 317 }
        assertEquals(0x0A010301 to 0x013201, rates[route1 + 1] to rates[route1 + 2])
        // The Town Map: Black 2's places at Black 2's points (White Forest's left out), then Johto's east of them.
        assertEquals(137, d.townMapPlaces.size)
        assertEquals(townMapPlacesBlack2.map { it.zone to (it.x to it.y) }, d.townMapPlaces.take(84).map { it.zone to (it.x to it.y) })
        // Every retail zone where Black 2 puts it, but zone 356 and the zones under it (355 .. 364): places of the hack's
        // own now, on Unova's north edge (its first two added records).
        val retail = (0 until 615).filter { it !in 355..364 }
        assertEquals(retail.map { townMapZonesBlack2[it] }, retail.map { d.townMapZones[it] })
        assertEquals(356, d.townMapPlaces[84].zone)
        assertEquals(84, d.townMapZones[356])
        assertTrue((355..364).all { d.townMapZones[it] in 84..85 })
        val aspertia = d.townMapPlaces[d.townMapZones[427]]
        assertEquals("Aspertia City", names.place(aspertia.place))
        val ecruteak = d.townMapPlaces[d.townMapZones[1100]]
        assertEquals("Ecruteak City", names.place(ecruteak.place))
        assertTrue(ecruteak.x > 256)
        // FLY's towns: Black 2's 24 as its own table has them, then Johto's 16 (their flags past the save's).
        assertEquals(flySpotsBlack2, d.flySpots.take(24))
        assertEquals(40, d.flySpots.size)
        assertEquals(15803, d.flySpots.first { it.mapHeader == 1028 }.flag)                 // New Bark Town
        assertEquals(42, BoundlessBlack2.markFlags(d.townMapPlaces).size)                    // fits townsVisited's 64
        // The DEX's lines for an added species.
        assertEquals(650, BoundlessBlack2.categoryLine(710))
        assertEquals(733 + 375, BoundlessBlack2.descriptionLine(1085))
        assertEquals(15065, BoundlessBlack2.frontMember(710))
        BoundlessBlack2.data = d
        assertEquals(710, BoundlessBlack2.speciesOf(656))
        assertEquals(1085, BoundlessBlack2.speciesOf(1025))
        assertEquals(1025, BoundlessBlack2.nationalOf(1085))
        assertEquals(0, BoundlessBlack2.nationalOf(700))
    }

    @Test
    fun `the cart - its own ITCM code under the PC and FLY hook, for the core to put back`() {
        assumeTrue("no Boundless Black 2 ROM at $rom", rom.isFile)
        val path = rom.toOkioPath()
        val d = NdsArt.readBoundless(path)!!
        assertEquals(BoundlessBlack2.ITCM_KEEP_LEN, d.itcm.size)
        // The running game's ITCM (headless, before any job of ours): its first words at 0x01FFC000 and its last two.
        fun word(at: Int) = (0..3).fold(0L) { v, i -> v or ((d.itcm[at + i].toLong() and 0xFF) shl (8 * i)) }
        assertEquals(listOf(0x200447B8L, 0x47B87E71L, 0x20410021L, 0x47984B0BL), (0 until 4).map { word(it * 4) })
        assertEquals(listOf(0x47A02003L, 0x20120029L), listOf(word(0x1FF8), word(0x1FFC)))
        BoundlessBlack2.data = d
        assertTrue(DsWildRates.itcmKeep(path, BoundlessBlack2.CODE)!!().contentEquals(d.itcm))
        assertNull(DsWildRates.itcmKeep(path, "IREO"))
    }

    @Test
    fun `the cart - its icons, the added species' and items' too`() {
        assumeTrue("no Boundless Black 2 ROM at $rom", rom.isFile)
        val out = File("build/boundless-art").apply { deleteRecursively() }
        assertTrue(NdsArt.extractTo(rom.toOkioPath(), out.toOkioPath()))
        assertFalse("built once", NdsArt.extractTo(rom.toOkioPath(), out.toOkioPath()))
        val icons = File(out, NdsArt.BOUNDLESS_ICONS)
        for (species in listOf(1, 498, 649, 650, 710, 721, 1000, 1085)) assertTrue("$species", File(icons, "$species.png").length() > 100)
        assertFalse(File(icons, "709.png").exists())                          // between the egg and the added species: only forms
        assertFalse(File(icons, "1221.png").exists())
        for (form in listOf(685, 708, 1222, 1256, 1546)) assertTrue("$form", File(icons, "$form.png").length() > 100)
        assertFalse(File(icons, "1256.png").readBytes().contentEquals(File(icons, "38.png").readBytes()))
        val items = File(out, NdsArt.BOUNDLESS_ITEMS)
        for (item in listOf(1, 534, 639, 1024)) assertTrue("$item", File(items, "$item.png").length() > 100)
        assertFalse(File(out, NdsArt.BLACK2_ICONS).exists())                  // nothing of a retail Black 2's written
        // The Town Map: one picture 512 wide (Unova and Johto).
        val map = RomArt.Image.decodePng(File(out, "regionmap/${NdsArt.BOUNDLESS_MAP}.png").readBytes())!!
        assertEquals(512 to 168, map.width to map.height)
        // The DEX: a line per species, retail's and the added ones', their pictures.
        val lines = File(out, NdsArt.BOUNDLESS_DEX).readLines()
        val forms = NdsArt.readBoundless(rom.toOkioPath())!!.forms
        assertEquals(649 + BoundlessBlack2.NEW_SPECIES_COUNT + forms.size, lines.size)
        val froakie = lines.first { it.startsWith("710\t") }.split('\t')
        assertEquals("Bubble Frog Pokémon", froakie[1])
        assertTrue(froakie[2], froakie[2].contains("bubbles"))
        val front = File(out, NdsArt.BOUNDLESS_FRONT)
        for (species in listOf(1, 498, 649, 710, 1085)) assertTrue("$species", File(front, "$species.png").length() > 100)
        NdsArt.dir = out.toOkioPath()
        BoundlessBlack2.data = NdsArt.readBoundless(rom.toOkioPath())
        val entry = Gen4Dex.entry(GEN5_DEX_BOUNDLESS, 656)!!                  // FROAKIE, No. 656
        assertEquals(710 to "Bubble Frog", entry.species to entry.category)
        assertEquals(11 to 11, entry.type1 to entry.type2)                  // Water
        // A form's row: its own moves, its species' page left as it was.
        val page = Gen4Dex.entry(GEN5_DEX_BOUNDLESS, 38)!!
        assertEquals(Triple(38, 10, 10), Triple(page.species, page.type1, page.type2))     // Fire
        assertTrue(Gen4Dex.levelUp(GEN5_DEX_BOUNDLESS, 1255)!!.any { it.move == 181 })     // Powder Snow
        assertTrue(Gen4Dex.levelUp(GEN5_DEX_BOUNDLESS, 37)!!.none { it.move == 181 })
        assertTrue(Gen4Dex.machines(GEN5_DEX_BOUNDLESS, 1256)!!.map { it.move } != Gen4Dex.machines(GEN5_DEX_BOUNDLESS, 38)!!.map { it.move })
        // ... and the DEX's form strip: No. 38 offers its regional form, whose page has its own types.
        assertTrue(Gen4Dex.formsOf(GEN5_DEX_BOUNDLESS, 38).toString(), 1256 in Gen4Dex.formsOf(GEN5_DEX_BOUNDLESS, 38))
        assertEquals(38, PokedexSource.formsOf(POKEDEX_BOUNDLESS, 38).species.first())
        val regional = PokedexSource.entry(POKEDEX_BOUNDLESS, 38, 1256)!!
        assertEquals(Triple(1256, 38, 15), Triple(regional.species, regional.national, regional.type1))   // Ice
        val evos = Gen4Dex.evolutions(GEN5_DEX_BOUNDLESS)!!
        // A regional form evolves by its own record, into its own next form; its species' page keeps the ordinary way.
        assertEquals(listOf(1256), evos[1255]!!.map { it.to })
        assertEquals(listOf(38), evos[37]!!.map { it.to })
        assertEquals(listOf(1258), evos[1257]!!.map { it.to })
        // ... and a target can name its form (v1.0.8 on: No. 156 becomes 157, or 157's form with another item): its bits over
        // the species. One the target has no row for is its plain page.
        val oneForm = listOf(BoundlessBlack2.Form(1400, 157, 1, 0, 0, 0))
        val record = byteArrayOf(4, 0, 36, 0, 157.toByte(), 0, 44, 0, 108, 0, 157.toByte(), 0x10, 44, 0, 108, 0, 158.toByte(), 0x10) + ByteArray(24)
        assertEquals(listOf(157, 1400, 158), BoundlessBlack2.evolutions(record, 156, oneForm).map { it[2] })
        assertEquals(emptyList<IntArray>(), BoundlessBlack2.evolutions(null, 156, oneForm))
        assertTrue(evos.values.flatten().all { it.to in 1 until POKEDEX_BOUNDLESS.speciesCount || BoundlessBlack2.isForm(it.to) })
        assertEquals(listOf(711), evos[710]!!.map { it.to })
        // The hack's own methods: SYLVEON (friendship and a Fairy move), ESPEON (friendship by day).
        assertEquals(listOf(EvoReq.LevelUp, EvoReq.Friendship, EvoReq.KnowsMoveType(9)), evos[133]!!.first { it.to == 923 }.reqs)
        assertEquals(listOf(EvoReq.LevelUp, EvoReq.Friendship, EvoReq.Time(EvoTime.DAY)), evos[133]!!.first { it.to == 196 }.reqs)
        // TOXEL, and one form (a level at dusk).
        assertEquals(setOf(BoundlessBlack2.speciesOf(848), 1415), evos.values.flatten().filter { EvoReq.Special in it.reqs }.map { it.from }.toSet())
        assertEquals(listOf(EvoReq.Level(25), EvoReq.Special), evos[1415]!!.first { EvoReq.Special in it.reqs }.reqs)
    }

    @Test
    fun `v1_0_8 - its added code's buffers 0x74 later, its own config`() {
        val b = BoundlessBlack2.V1_0_8
        assertEquals(0x02208878L to 0x02208978L, b.dexHeader to b.dexData)
        assertEquals(listOf(0x0220B6F4L, 0x0220B45CL), b.flagBanks.map { it.addr })
        assertEquals(0x02208804L to 0x02208904L, BoundlessBlack2.V1_0.let { it.dexHeader to it.dexData })
        boundlessBlack2 = true
        BoundlessBlack2.build = b
        assertEquals(GEN5_BLACK2_BOUNDLESS_V1_0_8, gen5ConfigFor(GameKind.BLACK2))
        assertTrue(GEN5_BLACK2_BOUNDLESS_V1_0_8.isBoundless)
        assertEquals(b.flagBanks, GEN5_BLACK2_BOUNDLESS_V1_0_8.flagBanks)
        assertEquals(GEN5_BLACK2.gameSystemPtr, GEN5_BLACK2_BOUNDLESS_V1_0_8.gameSystemPtr)
        // Before the Poller has said (a preview, a test): the cart's tables' build.
        BoundlessBlack2.build = null
        assertEquals(GEN5_BLACK2_BOUNDLESS, gen5ConfigFor(GameKind.BLACK2))
        assertFalse(GEN5_BLACK2.isBoundless)
    }

    @Test
    fun `v1_0_8 - v1_0's save loaded, on the lookout`() {
        val t = read("boundless_black2_v108", BoundlessBlack2.V1_0_8)
        assertFalse(t.inBattle)
        assertEquals(listOf(498), t.party.map { it.species })
        val lead = t.party[0]
        assertEquals(5 to (22 to 22), lead.level to (lead.hp to lead.maxHp))
        assertEquals(427, t.mapNum)
        assertEquals("Aspertia City", t.mapSecName)
        assertEquals(setOf(498), t.pokedex!!.caught)
    }

    @Test
    fun `v1_0_8 - the hack's Pokedex block read from its own place, before any save in the session`() {
        // The fixture's RAM with one added species marked seen (bit 870, seen-male set): its header as the game loaded
        // it (0x02208878) is there, the save code's copy (0x022088F8) not yet.
        val base = FixtureMemoryReader.load("boundless_black2_v108")
        val seenBit = BoundlessBlack2.V1_0_8.dexData + BoundlessBlack2.DEX_SET_BYTES + 870 / 8
        val reader = object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int): ByteArray = base.readCoreMemory(addr, size).also {
                val at = seenBit - addr
                if (at in 0 until size) it[at.toInt()] = (it[at.toInt()].toInt() or (1 shl (870 % 8))).toByte()
            }
        }
        assertEquals("B2DEXEXT", reader.readCoreMemory(BoundlessBlack2.V1_0_8.dexHeader, 8).decodeToString())
        assertTrue(reader.readCoreMemory(0x022088F8L, 8).all { it == 0.toByte() })
        BoundlessBlack2.data = BoundlessBlack2.Data(BoundlessBlack2.V1_0_8, fakeTables, mapOf(870 to 943), emptyMap(), emptyMap())
        val dex = read("boundless_black2_v108", BoundlessBlack2.V1_0_8, reader).pokedex!!
        assertTrue(943 in dex.seen)
        assertFalse(943 in dex.caught)
        // v1.0's place in this RAM holds nothing: read with v1.0's config, the mark isn't there.
        BoundlessBlack2.data = BoundlessBlack2.Data(BoundlessBlack2.V1_0, fakeTables, mapOf(870 to 943), emptyMap(), emptyMap())
        assertFalse(943 in read("boundless_black2_v108", BoundlessBlack2.V1_0, reader).pokedex!!.seen)
    }

    @Test
    fun `v1_0_8 - the rival's battle at the command menu`() {
        val t = read("boundless_black2_v108_battle", BoundlessBlack2.V1_0_8)
        assertTrue(t.inBattle)
        assertEquals(true, t.isTrainerBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(498 to 5, me.species to me.level)
        assertEquals(22 to 22, me.hp to me.maxHp)
        assertEquals(501 to 5, foe.species to foe.level)                    // Oshawott
        assertEquals(foe.maxHp, foe.hp)
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    @Test
    fun `v1_0_8 - a wild battle on Route 1`() {
        val t = read("boundless_black2_v108_wild", BoundlessBlack2.V1_0_8)
        assertTrue(t.inBattle)
        assertEquals(false, t.isTrainerBattle)
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(508 to 77, foe.species to foe.level)                   // Stoutland
        assertEquals(foe.maxHp, foe.hp)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(498 to 6, me.species to me.level)
        assertEquals(25 to 25, me.hp to me.maxHp)
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
        assertEquals(317, t.mapNum)
    }

    @Test
    fun `v1_0_8's cart - its build, v1_0's tables from their new places, item 887's icon`() {
        assumeTrue("no Boundless Black 2 v1.0.8 ROM at $rom108", rom108.isFile)
        val path = rom108.toOkioPath()
        assertEquals(BoundlessBlack2.V1_0_8, BoundlessBlack2.buildOf(path))
        assertTrue(BoundlessBlack2.matches(path))
        assertTrue(BoundlessBlack2.matches { off, len ->
            java.io.RandomAccessFile(rom108, "r").use { f -> ByteArray(len).also { f.seek(off); f.readFully(it) } }
        })
        if (rom.isFile) assertEquals(BoundlessBlack2.V1_0, BoundlessBlack2.buildOf(rom.toOkioPath()))
        val d = NdsArt.readBoundless(path)!!
        assertEquals(BoundlessBlack2.V1_0_8, d.build)
        val t = d.tables
        // The same chart (Fire defending, the player's Tepig), species and machines as v1.0's, from their new places.
        assertEquals(200, t.typeChart[11 * 100 + 10])
        assertEquals(50, t.typeChart[12 * 100 + 10])
        assertNull(t.typeChart[7 * 100 + 8])
        assertEquals(656, d.national[710])
        assertEquals(BoundlessBlack2.NEW_SPECIES_COUNT, d.national.size)
        assertEquals(581, d.newMachines[1024])
        assertEquals(431, d.newMachines[1178])
        assertEquals(SpeciesTypes(6, 9), t.speciesTypes[721])
        if (rom.isFile) {
            val old = NdsArt.readBoundless(rom.toOkioPath())!!
            assertEquals(old.national, d.national)
            assertEquals(old.newMachines, d.newMachines)
            assertEquals(old.tables.typeChart, t.typeChart)
            // Item 887 got an icon of its own in v1.0.8 (the list of items without one is one shorter).
            assertNull(old.tables.itemIcons[887])
        }
        assertNotNull(t.itemIcons[887])
        assertEquals((0x401 shl 16) or 0x402, t.itemIcons[534])
        assertEquals((0x405 shl 16) or 0x406, t.itemIcons[639])
        // Its own ITCM window as the running game had it (headless, before any job of ours).
        fun word(at: Int) = (0..3).fold(0L) { v, i -> v or ((d.itcm[at + i].toLong() and 0xFF) shl (8 * i)) }
        assertEquals(BoundlessBlack2.ITCM_KEEP_LEN, d.itcm.size)
        assertEquals(listOf(0x200447B8L, 0x47B87E71L, 0x20410021L, 0x47984B0BL), (0 until 4).map { word(it * 4) })
        assertEquals(listOf(0x47A02003L, 0x20120029L), listOf(word(0x1FF8), word(0x1FFC)))
        assertEquals(40, d.flySpots.size)
        assertEquals("Aspertia City", NdsArt.readNames(path)!!.place(d.zonePlaces.getValue(427)))
        // WILD ENCOUNTERS puts back the cart's own rates: Route 1's as v1.0's.
        val rates = DsWildRates.resolve(path, BoundlessBlack2.CODE)!!
        val route1 = (rates.indices step 3).first { rates[it] == 317 }
        assertEquals(0x0A010301 to 0x013201, rates[route1 + 1] to rates[route1 + 2])
        assertTrue(DsWildRates.itcmKeep(path, BoundlessBlack2.CODE)!!().contentEquals(d.itcm))
    }

    @Test
    fun `v1_0_9 - v1_0_8's buffers and config, its own ARM9`() {
        val b = BoundlessBlack2.V1_0_9
        assertEquals(BoundlessBlack2.V1_0_8.dexHeader to BoundlessBlack2.V1_0_8.dexData, b.dexHeader to b.dexData)
        assertEquals(BoundlessBlack2.V1_0_8.flagBanks.map { it.addr }, b.flagBanks.map { it.addr })
        assertEquals(0x902A4L, b.arm9Size)
        boundlessBlack2 = true
        BoundlessBlack2.build = b
        assertEquals(GEN5_BLACK2_BOUNDLESS_V1_0_8, gen5ConfigFor(GameKind.BLACK2))
    }

    @Test
    fun `v1_0_9 - v1_0's save loaded, on the lookout`() {
        val t = read("boundless_black2_v109", BoundlessBlack2.V1_0_9)
        assertFalse(t.inBattle)
        assertEquals(listOf(498), t.party.map { it.species })
        val lead = t.party[0]
        assertEquals(5 to (22 to 22), lead.level to (lead.hp to lead.maxHp))
        assertEquals(427, t.mapNum)
        assertEquals("Aspertia City", t.mapSecName)
        assertEquals(setOf(498), t.pokedex!!.caught)
        assertEquals("B2DEXEXT", FixtureMemoryReader.load("boundless_black2_v109")
            .readCoreMemory(BoundlessBlack2.V1_0_9.dexHeader, 8).decodeToString())
    }

    @Test
    fun `v1_0_9 - the rival's battle at the command menu`() {
        val t = read("boundless_black2_v109_battle", BoundlessBlack2.V1_0_9)
        assertTrue(t.inBattle)
        assertEquals(true, t.isTrainerBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(498 to 5, me.species to me.level)
        assertEquals(22 to 22, me.hp to me.maxHp)
        assertEquals(501 to 5, foe.species to foe.level)                    // Oshawott
        assertEquals(foe.maxHp, foe.hp)
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    @Test
    fun `v1_0_9 - a wild battle on Route 1 after PC and FLY`() {
        val t = read("boundless_black2_v109_wild", BoundlessBlack2.V1_0_9)
        assertTrue(t.inBattle)
        assertEquals(false, t.isTrainerBattle)
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(210 to 75, foe.species to foe.level)                   // Granbull
        assertEquals(foe.maxHp, foe.hp)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(498 to 5, me.species to me.level)
        assertEquals(22 to 22, me.hp to me.maxHp)
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
        assertEquals(317, t.mapNum)
    }

    @Test
    fun `v1_0_9's cart - its build, v1_0_8's tables in the same places, its own ITCM window`() {
        assumeTrue("no Boundless Black 2 v1.0.9 ROM at $rom109", rom109.isFile)
        val path = rom109.toOkioPath()
        assertEquals(BoundlessBlack2.V1_0_9, BoundlessBlack2.buildOf(path))
        assertTrue(BoundlessBlack2.matches(path))
        if (rom108.isFile) assertEquals(BoundlessBlack2.V1_0_8, BoundlessBlack2.buildOf(rom108.toOkioPath()))
        val d = NdsArt.readBoundless(path)!!
        assertEquals(BoundlessBlack2.V1_0_9, d.build)
        val t = d.tables
        assertEquals(200, t.typeChart[11 * 100 + 10])
        assertEquals(656, d.national[710])
        assertEquals(BoundlessBlack2.NEW_SPECIES_COUNT, d.national.size)
        assertEquals(581, d.newMachines[1024])
        assertNotNull(t.itemIcons[887])
        if (rom108.isFile) {
            val old = NdsArt.readBoundless(rom108.toOkioPath())!!
            assertEquals(old.national, d.national)
            assertEquals(old.newMachines, d.newMachines)
            assertEquals(old.tables.typeChart, t.typeChart)
            assertEquals(old.tables.itemIcons, t.itemIcons)
            assertEquals(old.flySpots, d.flySpots)
            // Its added code under our hook changed (65 bytes): the window is its own, not v1.0.8's.
            assertFalse(old.itcm.contentEquals(d.itcm))
        }
        // The ITCM window as the running game had it (headless after CONTINUE, before any job of ours).
        fun word(at: Int) = (0..3).fold(0L) { v, i -> v or ((d.itcm[at + i].toLong() and 0xFF) shl (8 * i)) }
        assertEquals(BoundlessBlack2.ITCM_KEEP_LEN, d.itcm.size)
        assertEquals(listOf(0x200447B8L, 0x47B87E71L, 0x20410021L, 0x47984B0BL), (0 until 4).map { word(it * 4) })
        assertEquals(listOf(0x47A02003L, 0x20120029L), listOf(word(0x1FF8), word(0x1FFC)))
        assertEquals("Aspertia City", NdsArt.readNames(path)!!.place(d.zonePlaces.getValue(427)))
        assertTrue(DsWildRates.itcmKeep(path, BoundlessBlack2.CODE)!!().contentEquals(d.itcm))
    }

    @Test
    fun `the Definitive Edition - v1_0_8's tables and buffers, its own ARM9 size and ITCM place`() {
        val b = BoundlessBlack2.DEFINITIVE
        val v108 = BoundlessBlack2.V1_0_8
        assertTrue(b in BoundlessBlack2.BUILDS)
        assertEquals(0x93D90L to 0x4000, b.arm9Size to b.crcFrom)
        assertEquals(BoundlessBlack2.SIG_ARM9_SIZE to 0, v108.arm9Size to v108.crcFrom)
        assertEquals(
            listOf(v108.chart, v108.newSpecies, v108.itemIconGaps, v108.itemIconGapCount),
            listOf(b.chart, b.newSpecies, b.itemIconGaps, b.itemIconGapCount),
        )
        // Its machines: v1.0.9's 25 and six more, a copy right after v1.0.9's table (the code reads that one).
        assertEquals(0xB0BFC, b.newMachines)
        assertTrue(v108.newMachines + v108.machineCount * v108.machineStride <= b.newMachines)
        assertEquals(31 to 6, b.machineCount to b.machineStride)
        assertEquals(v108.itcmInArm9 + 0x200, b.itcmInArm9)
        // Its buffers are v1.0.8's, so it reads with v1.0.8's config.
        assertEquals(v108.ramShift, b.ramShift)
        assertEquals(v108.flagBanks.map { it.addr }, b.flagBanks.map { it.addr })
        assertEquals(v108.dexHeader to v108.dexData, b.dexHeader to b.dexData)
        assertEquals(GEN5_BLACK2_BOUNDLESS_V1_0_8, gen5BoundlessConfig(b))
        assertEquals(GEN5_BLACK2_BOUNDLESS_V1_0_8, gen5BoundlessConfig(v108))
        assertEquals(GEN5_BLACK2_BOUNDLESS, gen5BoundlessConfig(BoundlessBlack2.V1_0))
        assertEquals(GEN5_BLACK2_BOUNDLESS, gen5BoundlessConfig(null))
        // The header's ARM9 size picks the builds to try: its size with other code is none, and so is a size no build has.
        fun cart(size: Long): (Long, Int) -> ByteArray? {
            val head = ByteArray(0x30)
            "POKEMON B2".encodeToByteArray().copyInto(head)
            BoundlessBlack2.CODE.encodeToByteArray().copyInto(head, 0x0C)
            for (i in 0 until 4) {
                head[0x20 + i] = (BoundlessBlack2.SIG_ARM9_OFFSET ushr (8 * i)).toByte()
                head[0x2C + i] = (size ushr (8 * i)).toByte()
            }
            return { off, len -> if (off == 0L) head.copyOf(len) else ByteArray(len) }
        }
        assertNull(BoundlessBlack2.buildOf(cart(b.arm9Size)))
        assertNull(BoundlessBlack2.buildOf(cart(0x900A8L)))
    }

    @Test
    fun `the Definitive Edition - v1_0's save loaded, on the lookout`() {
        val t = read("boundless_black2_definitive", BoundlessBlack2.DEFINITIVE)
        assertFalse(t.inBattle)
        assertEquals(listOf(498), t.party.map { it.species })
        val lead = t.party[0]
        assertEquals(5 to (22 to 22), lead.level to (lead.hp to lead.maxHp))
        assertEquals(427, t.mapNum)
        assertEquals("Aspertia City", t.mapSecName)
        assertEquals(setOf(498), t.pokedex!!.caught)
        assertEquals("B2DEXEXT", FixtureMemoryReader.load("boundless_black2_definitive")
            .readCoreMemory(BoundlessBlack2.DEFINITIVE.dexHeader, 8).decodeToString())
    }

    @Test
    fun `the Definitive Edition - the rival's battle at the command menu`() {
        val t = read("boundless_black2_definitive_battle", BoundlessBlack2.DEFINITIVE)
        assertTrue(t.inBattle)
        assertEquals(true, t.isTrainerBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(498 to 5, me.species to me.level)
        assertEquals(22 to 22, me.hp to me.maxHp)
        assertEquals(501 to 5, foe.species to foe.level)                    // Oshawott
        assertEquals(foe.maxHp, foe.hp)
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    /** One of the add-on's own Pokemon walking Route 1's grass ran into the player, after PC and FLY (its README). The
     * add-on catches in the field (a Ball thrown at a Pokemon there), and a Pokemon that runs into the player starts a
     * battle the game sets up as a trainer's (BATTLE_SETUP_PARAM's competitor 1, no trainer: +8 / +C both 0; plain
     * v1.0.9's grass battles are competitor 0), with no running: the app reads it as the game does. */
    @Test
    fun `the Definitive Edition - an overworld Pokemon's battle on Route 1 after PC and FLY`() {
        val t = read("boundless_black2_definitive_wild", BoundlessBlack2.DEFINITIVE)
        assertTrue(t.inBattle)
        assertEquals(true, t.isTrainerBattle)
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(139 to 76, foe.species to foe.level)                   // Omastar
        assertEquals(foe.maxHp, foe.hp)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(498 to 5, me.species to me.level)
        assertEquals(22 to 22, me.hp to me.maxHp)
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
        assertEquals(317, t.mapNum)
    }

    @Test
    fun `the Definitive Edition's cart - its build, v1_0_8's tables, its ITCM window`() {
        assumeTrue("no Boundless Black 2 Definitive Edition ROM at $romDefinitive", romDefinitive.isFile)
        val path = romDefinitive.toOkioPath()
        assertEquals(BoundlessBlack2.DEFINITIVE, BoundlessBlack2.buildOf(path))
        assertTrue(BoundlessBlack2.matches(path))
        if (rom108.isFile) assertEquals(BoundlessBlack2.V1_0_8, BoundlessBlack2.buildOf(rom108.toOkioPath()))
        val d = NdsArt.readBoundless(path)!!
        assertEquals(BoundlessBlack2.DEFINITIVE, d.build)
        val t = d.tables
        // v1.0.8's chart (Fire defending), species and machines, at v1.0.8's offsets.
        assertEquals(200, t.typeChart[11 * 100 + 10])
        assertEquals(50, t.typeChart[12 * 100 + 10])
        assertNull(t.typeChart[7 * 100 + 8])
        assertEquals(656, d.national[710])
        assertEquals(BoundlessBlack2.NEW_SPECIES_COUNT, d.national.size)
        assertEquals(581, d.newMachines[1024])
        assertEquals(431, d.newMachines[1178])
        assertEquals(919, t.moveData.keys.max())                              // its move archive: 920 records, as v1.0.8's
        // Its ITCM window 0x200 further into the ARM9 than v1.0.8's, holding v1.0.8's words.
        fun word(at: Int) = (0..3).fold(0L) { v, i -> v or ((d.itcm[at + i].toLong() and 0xFF) shl (8 * i)) }
        assertEquals(BoundlessBlack2.ITCM_KEEP_LEN, d.itcm.size)
        assertEquals(listOf(0x200447B8L, 0x47B87E71L, 0x20410021L, 0x47984B0BL), (0 until 4).map { word(it * 4) })
        assertEquals(listOf(0x47A02003L, 0x20120029L), listOf(word(0x1FF8), word(0x1FFC)))
        assertTrue(DsWildRates.itcmKeep(path, BoundlessBlack2.CODE)!!().contentEquals(d.itcm))
    }

    @Test
    fun `the Overworld Encounters add-on - v1_0_9's tables, buffers and ITCM place, its own ARM9`() {
        val b = BoundlessBlack2.OVERWORLD
        val v109 = BoundlessBlack2.V1_0_9
        assertTrue(b in BoundlessBlack2.BUILDS)
        assertEquals(0x91564L to 0, b.arm9Size to b.crcFrom)
        assertEquals(
            listOf(v109.chart, v109.newSpecies, v109.itemIconGaps, v109.itemIconGapCount, v109.newMachines, v109.itcmInArm9),
            listOf(b.chart, b.newSpecies, b.itemIconGaps, b.itemIconGapCount, b.newMachines, b.itcmInArm9),
        )
        assertEquals(v109.ramShift, b.ramShift)
        assertEquals(v109.dexHeader to v109.dexData, b.dexHeader to b.dexData)
        assertEquals(GEN5_BLACK2_BOUNDLESS_V1_0_8, gen5BoundlessConfig(b))
        // NOT SUPPORTED names it with the Definitive Edition, not as a version.
        assertFalse("Overworld" in BoundlessBlack2.UNSUPPORTED_BUILD.substringBefore(", the Definitive"))
    }

    @Test
    fun `the Overworld Encounters add-on - v1_0's save loaded, on the lookout`() {
        val t = read("boundless_black2_overworld", BoundlessBlack2.OVERWORLD)
        assertFalse(t.inBattle)
        assertEquals(listOf(498), t.party.map { it.species })
        val lead = t.party[0]
        assertEquals(5 to (22 to 22), lead.level to (lead.hp to lead.maxHp))
        assertEquals(427, t.mapNum)
        assertEquals("Aspertia City", t.mapSecName)
        assertEquals(setOf(498), t.pokedex!!.caught)
        assertEquals("B2DEXEXT", FixtureMemoryReader.load("boundless_black2_overworld")
            .readCoreMemory(BoundlessBlack2.OVERWORLD.dexHeader, 8).decodeToString())
    }

    @Test
    fun `the Overworld Encounters add-on - the rival's battle at the command menu`() {
        val t = read("boundless_black2_overworld_battle", BoundlessBlack2.OVERWORLD)
        assertTrue(t.inBattle)
        assertEquals(true, t.isTrainerBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(498 to 5, me.species to me.level)
        assertEquals(22 to 22, me.hp to me.maxHp)
        assertEquals(501 to 5, foe.species to foe.level)                    // Oshawott
        assertEquals(foe.maxHp, foe.hp)
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    /** One of the add-on's Pokemon walking Route 1's grass ran into the player, after PC and FLY (its README). As on the
     * Definitive Edition, the game sets that battle up as a trainer's: its RUN answers "No! There's no running from a
     * Trainer battle!", and the app reads it so. */
    @Test
    fun `the Overworld Encounters add-on - an overworld Pokemon's battle on Route 1 after PC and FLY`() {
        val t = read("boundless_black2_overworld_wild", BoundlessBlack2.OVERWORLD)
        assertTrue(t.inBattle)
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(139 to 76, foe.species to foe.level)                   // Omastar
        assertEquals(foe.maxHp, foe.hp)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(498 to 5, me.species to me.level)
        assertEquals(22 to 22, me.hp to me.maxHp)
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
        assertEquals(317, t.mapNum)
        assertEquals(true, t.isTrainerBattle)
    }

    @Test
    fun `the Overworld Encounters add-on's cart - its build, v1_0_9's tables, its ITCM window`() {
        assumeTrue("no Boundless Black 2 Overworld Encounters ROM at $romOverworld", romOverworld.isFile)
        val path = romOverworld.toOkioPath()
        assertEquals(BoundlessBlack2.OVERWORLD, BoundlessBlack2.buildOf(path))
        assertTrue(BoundlessBlack2.matches(path))
        val d = NdsArt.readBoundless(path)!!
        assertEquals(BoundlessBlack2.OVERWORLD, d.build)
        val t = d.tables
        assertEquals(200, t.typeChart[11 * 100 + 10])
        assertEquals(656, d.national[710])
        assertEquals(BoundlessBlack2.NEW_SPECIES_COUNT, d.national.size)
        assertEquals(581, d.newMachines[1024])
        assertEquals(431, d.newMachines[1178])
        assertNotNull(t.itemIcons[887])
        if (rom109.isFile) {
            val old = NdsArt.readBoundless(rom109.toOkioPath())!!
            assertEquals(old.national, d.national)
            assertEquals(old.newMachines, d.newMachines)
            assertEquals(old.tables.typeChart, t.typeChart)
            assertEquals(old.tables.itemIcons, t.itemIcons)
            assertEquals(old.flySpots, d.flySpots)
            // The ITCM window is v1.0.9's: the add-on's own ITCM bytes sit past it.
            assertTrue(old.itcm.contentEquals(d.itcm))
        }
        assertEquals(BoundlessBlack2.ITCM_KEEP_LEN, d.itcm.size)
        assertTrue(DsWildRates.itcmKeep(path, BoundlessBlack2.CODE)!!().contentEquals(d.itcm))
    }

    @Test
    fun `v1_0_10 - its own tables, buffers, ITCM place and config`() {
        val b = BoundlessBlack2.V1_0_10
        val v109 = BoundlessBlack2.V1_0_9
        assertTrue(b in BoundlessBlack2.BUILDS)
        assertEquals(0x910A4L to 0, b.arm9Size to b.crcFrom)
        // Rebuilt: the chart, item icon list and machines 0x670 past v1.0.9's, the species words 0x8C, the list's length kept.
        assertEquals(listOf(v109.chart, v109.itemIconGaps, v109.newMachines).map { it + 0x670 }, listOf(b.chart, b.itemIconGaps, b.newMachines))
        assertEquals(v109.newSpecies + 0x8C, b.newSpecies)
        assertEquals(v109.itemIconGapCount, b.itemIconGapCount)
        assertEquals(v109.itcmInArm9 + 0x1428, b.itcmInArm9)
        // Its buffers 0x5AC past v1.0.9's: a config of its own.
        assertEquals(0x02208E24L to 0x02208F24L, b.dexHeader to b.dexData)
        assertEquals(listOf(0x0220BCA0L, 0x0220BA08L), b.flagBanks.map { it.addr })
        assertEquals(GEN5_BLACK2_BOUNDLESS_V1_0_10, gen5BoundlessConfig(b))
        boundlessBlack2 = true
        BoundlessBlack2.build = b
        assertEquals(GEN5_BLACK2_BOUNDLESS_V1_0_10, gen5ConfigFor(GameKind.BLACK2))
        assertEquals(b.dexHeader, GEN5_BLACK2_BOUNDLESS_V1_0_10.extraDex!!.header)
    }

    @Test
    fun `v1_0_10 - v1_0's save loaded, on the lookout`() {
        val t = read("boundless_black2_v1010", BoundlessBlack2.V1_0_10)
        assertFalse(t.inBattle)
        assertEquals(listOf(498), t.party.map { it.species })
        val lead = t.party[0]
        assertEquals(5 to (22 to 22), lead.level to (lead.hp to lead.maxHp))
        assertEquals(427, t.mapNum)
        assertEquals("Aspertia City", t.mapSecName)
        assertEquals(setOf(498), t.pokedex!!.caught)
        assertEquals("B2DEXEXT", FixtureMemoryReader.load("boundless_black2_v1010")
            .readCoreMemory(BoundlessBlack2.V1_0_10.dexHeader, 8).decodeToString())
    }

    /** v1.0.10 has the walking wild Pokemon of the Overworld Encounters add-on: one ran into the player on Route 1, a battle
     * the game sets up as a trainer's (BAG greyed), as the add-on's. */
    @Test
    fun `v1_0_10 - a walking Pokemon's battle on Route 1 after FLY`() {
        val t = read("boundless_black2_v1010_battle", BoundlessBlack2.V1_0_10)
        assertTrue(t.inBattle)
        assertEquals(true, t.isTrainerBattle)
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(139 to 76, foe.species to foe.level)                   // Omastar
        assertEquals(foe.maxHp, foe.hp)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(498 to 5, me.species to me.level)
        assertEquals(22 to 22, me.hp to me.maxHp)
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
        assertEquals(317, t.mapNum)
    }

    @Test
    fun `v1_0_10 - a wild battle in Route 1's grass`() {
        val t = read("boundless_black2_v1010_wild", BoundlessBlack2.V1_0_10)
        assertTrue(t.inBattle)
        assertEquals(false, t.isTrainerBattle)
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(77, foe.level)
        assertTrue(foe.species in BoundlessBlack2.FIRST_NEW_SPECIES..BoundlessBlack2.LAST_SPECIES)   // an added species
        if (rom1010.isFile) {
            BoundlessBlack2.data = NdsArt.readBoundless(rom1010.toOkioPath())
            assertEquals(836, BoundlessBlack2.nationalOf(foe.species))                                // Boltund
        }
        assertEquals(foe.maxHp, foe.hp)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(498 to 5, me.species to me.level)
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
        assertEquals(317, t.mapNum)
    }

    @Test
    fun `v1_0_10's cart - its build, v1_0_9's tables at their new places, its own ITCM window`() {
        assumeTrue("no Boundless Black 2 v1.0.10 ROM at $rom1010", rom1010.isFile)
        val path = rom1010.toOkioPath()
        assertEquals(BoundlessBlack2.V1_0_10, BoundlessBlack2.buildOf(path))
        assertTrue(BoundlessBlack2.matches(path))
        val d = NdsArt.readBoundless(path)!!
        assertEquals(BoundlessBlack2.V1_0_10, d.build)
        val t = d.tables
        assertEquals(200, t.typeChart[11 * 100 + 10])
        assertEquals(656, d.national[710])
        assertEquals(BoundlessBlack2.NEW_SPECIES_COUNT, d.national.size)
        assertEquals(581, d.newMachines[1024])
        assertEquals(431, d.newMachines[1178])
        assertNotNull(t.itemIcons[887])
        if (rom109.isFile) {
            val old = NdsArt.readBoundless(rom109.toOkioPath())!!
            assertEquals(old.national, d.national)
            assertEquals(old.newMachines, d.newMachines)
            assertEquals(old.tables.typeChart, t.typeChart)
            assertEquals(old.tables.itemIcons, t.itemIcons)
            assertFalse(old.itcm.contentEquals(d.itcm))                       // 75 bytes of its window its own
        }
        // The window as the running game had it (headless after CONTINUE, after PC anywhere's job and after FLY's).
        fun word(at: Int) = (0..3).fold(0L) { v, i -> v or ((d.itcm[at + i].toLong() and 0xFF) shl (8 * i)) }
        assertEquals(BoundlessBlack2.ITCM_KEEP_LEN, d.itcm.size)
        assertEquals(listOf(0x200447B8L, 0x47B87E71L, 0x20410021L, 0x47984B0BL), (0 until 4).map { word(it * 4) })
        assertEquals("Aspertia City", NdsArt.readNames(path)!!.place(d.zonePlaces.getValue(427)))
        assertTrue(DsWildRates.itcmKeep(path, BoundlessBlack2.CODE)!!().contentEquals(d.itcm))
    }

    @Test
    fun `v1_1_0 - its ARM9 moved, its own tables, buffers, ITCM place and config`() {
        val b = BoundlessBlack2.V1_1_0
        val v1010 = BoundlessBlack2.V1_0_10
        assertTrue(b in BoundlessBlack2.BUILDS)
        assertEquals(Triple(0x1D176000L, 0x920A4L, 0), Triple(b.arm9Offset, b.arm9Size, b.crcFrom))
        assertTrue(BoundlessBlack2.BUILDS.filter { it !== b && it !== BoundlessBlack2.DEFINITIVE_V1_1_0 }
            .all { it.arm9Offset == BoundlessBlack2.SIG_ARM9_OFFSET })
        // Rebuilt: 211 items without an icon (76 got one), 100 machines of 8 bytes.
        assertEquals(listOf(0xAEAAA, 0xA4462, 0xB19AC, 211, 0xB1CBA), listOf(b.chart, b.newSpecies, b.itemIconGaps, b.itemIconGapCount, b.newMachines))
        assertEquals(100 to 8, b.machineCount to b.machineStride)
        assertEquals(BoundlessBlack2.NEW_MACHINE_COUNT to 6, v1010.machineCount to v1010.machineStride)
        assertEquals(0xBE294, b.itcmInArm9)
        // Its buffers 0x714 past v1.0.10's: a config of its own.
        assertEquals(v1010.ramShift + 0x714, b.ramShift)
        assertEquals(0x02209538L to 0x02209638L, b.dexHeader to b.dexData)
        assertEquals(listOf(0x0220C3B4L, 0x0220C11CL), b.flagBanks.map { it.addr })
        assertEquals(GEN5_BLACK2_BOUNDLESS_V1_1_0, gen5BoundlessConfig(b))
        boundlessBlack2 = true
        BoundlessBlack2.build = b
        assertEquals(GEN5_BLACK2_BOUNDLESS_V1_1_0, gen5ConfigFor(GameKind.BLACK2))
        assertEquals(b.dexHeader, GEN5_BLACK2_BOUNDLESS_V1_1_0.extraDex!!.header)
        // The header's ARM9 offset and size pick the builds: v1.1.0's size at the old offset is none, nor an old size at its.
        fun cart(offset: Long, size: Long): (Long, Int) -> ByteArray? {
            val head = ByteArray(0x30)
            "POKEMON B2".encodeToByteArray().copyInto(head)
            BoundlessBlack2.CODE.encodeToByteArray().copyInto(head, 0x0C)
            for (i in 0 until 4) {
                head[0x20 + i] = (offset ushr (8 * i)).toByte()
                head[0x2C + i] = (size ushr (8 * i)).toByte()
            }
            return { off, len -> if (off == 0L) head.copyOf(len) else ByteArray(len) }
        }
        assertNull(BoundlessBlack2.buildOf(cart(BoundlessBlack2.SIG_ARM9_OFFSET, b.arm9Size)))
        assertNull(BoundlessBlack2.buildOf(cart(b.arm9Offset, v1010.arm9Size)))
        assertTrue(BoundlessBlack2.isAnyBuild(cart(b.arm9Offset, b.arm9Size)))
    }

    @Test
    fun `v1_1_0 - v1_0's save loaded, on the lookout`() {
        val t = read("boundless_black2_v110", BoundlessBlack2.V1_1_0)
        assertFalse(t.inBattle)
        assertEquals(listOf(498), t.party.map { it.species })
        val lead = t.party[0]
        assertEquals(5 to (22 to 22), lead.level to (lead.hp to lead.maxHp))
        assertEquals(427, t.mapNum)
        assertEquals("Aspertia City", t.mapSecName)
        assertEquals(setOf(498), t.pokedex!!.caught)
        assertEquals("B2DEXEXT", FixtureMemoryReader.load("boundless_black2_v110")
            .readCoreMemory(BoundlessBlack2.V1_1_0.dexHeader, 8).decodeToString())
    }

    @Test
    fun `v1_1_0 - a walking Pokemon's battle on Route 1 after FLY`() {
        val t = read("boundless_black2_v110_battle", BoundlessBlack2.V1_1_0)
        assertTrue(t.inBattle)
        assertEquals(true, t.isTrainerBattle)
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(139 to 76, foe.species to foe.level)                   // Omastar
        assertEquals(foe.maxHp, foe.hp)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(498 to 5, me.species to me.level)
        assertEquals(22 to 22, me.hp to me.maxHp)
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
        assertEquals(317, t.mapNum)
    }

    @Test
    fun `v1_1_0 - a wild battle in Route 1's grass`() {
        val t = read("boundless_black2_v110_wild", BoundlessBlack2.V1_1_0)
        assertTrue(t.inBattle)
        assertEquals(false, t.isTrainerBattle)
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(77, foe.level)
        assertTrue(foe.species in BoundlessBlack2.FIRST_NEW_SPECIES..BoundlessBlack2.LAST_SPECIES)   // an added species
        if (rom110.isFile) {
            BoundlessBlack2.data = NdsArt.readBoundless(rom110.toOkioPath())
            assertEquals(836, BoundlessBlack2.nationalOf(foe.species))                                // Boltund
        }
        assertEquals(foe.maxHp, foe.hp)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(498 to 5, me.species to me.level)
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
        assertEquals(317, t.mapNum)
    }

    @Test
    fun `v1_1_0's cart - its build at the moved ARM9, 100 machines, 76 more item icons, its own ITCM window`() {
        assumeTrue("no Boundless Black 2 v1.1.0 ROM at $rom110", rom110.isFile)
        val path = rom110.toOkioPath()
        assertEquals(BoundlessBlack2.V1_1_0, BoundlessBlack2.buildOf(path))
        assertTrue(BoundlessBlack2.matches(path))
        val d = NdsArt.readBoundless(path)!!
        assertEquals(BoundlessBlack2.V1_1_0, d.build)
        val t = d.tables
        assertEquals(200, t.typeChart[11 * 100 + 10])
        assertEquals(656, d.national[710])
        assertEquals(BoundlessBlack2.NEW_SPECIES_COUNT, d.national.size)
        assertEquals(100, d.newMachines.size)
        assertEquals((1024..1122).toSet() + 1178, d.newMachines.keys)
        assertEquals(581, d.newMachines[1024])                                // TM96, as before
        assertEquals(34, d.newMachines[1048])                                 // a machine v1.0.10 didn't have
        assertEquals(431, d.newMachines[1178])
        for (item in listOf(824, 1048, 1122)) assertNotNull("item $item's icon", t.itemIcons[item])
        assertNotNull(t.itemIcons[887])
        if (rom1010.isFile) {
            val old = NdsArt.readBoundless(rom1010.toOkioPath())!!
            assertEquals(old.national, d.national)
            assertEquals(old.tables.typeChart, t.typeChart)
            // The first 24 machines teach what v1.0.10's did; v1.0.10's 1178 too.
            assertEquals(old.newMachines, d.newMachines.filterKeys { it in old.newMachines })
            // Every item with an icon in v1.0.10 has one here, and 76 more do.
            for (item in old.tables.itemIcons.keys) assertNotNull("item $item", t.itemIcons[item])
            assertEquals(76, (t.itemIcons.keys - old.tables.itemIcons.keys).size)
            assertFalse(old.itcm.contentEquals(d.itcm))
        }
        // The window as the running game had it (headless after CONTINUE, after PC anywhere's job and after FLY's).
        assertEquals(BoundlessBlack2.ITCM_KEEP_LEN, d.itcm.size)
        assertEquals("Aspertia City", NdsArt.readNames(path)!!.place(d.zonePlaces.getValue(427)))
        assertTrue(DsWildRates.itcmKeep(path, BoundlessBlack2.CODE)!!().contentEquals(d.itcm))
    }

    @Test
    fun `the Definitive Edition over v1_1_0 - its own ARM9 size, v1_1_0's tables, buffers and ITCM window, 105 machines`() {
        val b = BoundlessBlack2.DEFINITIVE_V1_1_0
        val v110 = BoundlessBlack2.V1_1_0
        assertTrue(b in BoundlessBlack2.BUILDS)
        assertEquals(v110.arm9Offset, b.arm9Offset)
        assertEquals(0x96790L, b.arm9Size)
        assertEquals(
            listOf(v110.chart, v110.newSpecies, v110.itemIconGaps, v110.itemIconGapCount, v110.itcmInArm9, v110.machineStride),
            listOf(b.chart, b.newSpecies, b.itemIconGaps, b.itemIconGapCount, b.itcmInArm9, b.machineStride),
        )
        // Its machines moved past the add-on's code: v1.1.0's 100 and five more.
        assertEquals(0xCACF0 to 105, b.newMachines to b.machineCount)
        assertEquals(v110.ramShift, b.ramShift)
        assertEquals(gen5BoundlessConfig(v110), gen5BoundlessConfig(b))
        assumeTrue("no Boundless Black 2 v1.1.0 Definitive Edition ROM at $romDefinitive110", romDefinitive110.isFile)
        val path = romDefinitive110.toOkioPath()
        assertEquals(b, BoundlessBlack2.buildOf(path))
        assertTrue(BoundlessBlack2.matches(path))
        val d = NdsArt.readBoundless(path)!!
        assertEquals(b, d.build)
        assertEquals(200, d.tables.typeChart[11 * 100 + 10])
        assertEquals(656, d.national[710])
        assertEquals(105, d.newMachines.size)
        assertEquals(581, d.newMachines[1024])
        assertEquals(431, d.newMachines[1178])
        assertEquals("Aspertia City", NdsArt.readNames(path)!!.place(d.zonePlaces.getValue(427)))
        if (rom110.isFile) {
            val old = NdsArt.readBoundless(rom110.toOkioPath())!!
            assertEquals(old.national, d.national)
            assertEquals(old.tables.typeChart, d.tables.typeChart)
            // v1.1.0's 100 machines teach what they did; five more items are machines.
            assertEquals(old.newMachines, d.newMachines.filterKeys { it in old.newMachines })
            assertEquals(5, (d.newMachines.keys - old.newMachines.keys).size)
            assertEquals(old.tables.itemIcons.keys, d.tables.itemIcons.keys)
            // 21 of its bytes fall in the 12 KB window our jobs use (4 in its first 8 KB): the window kept is this cart's own.
            assertEquals(21, old.itcm.indices.count { old.itcm[it] != d.itcm[it] })
        }
        assertTrue(DsWildRates.itcmKeep(path, BoundlessBlack2.CODE)!!().contentEquals(d.itcm))
    }

    @Test
    fun `the cart - the bag on a party Pokemon on the builds it was tried on`() {
        assumeTrue("no Boundless Black 2 v1.0.9 ROM at $rom109", rom109.isFile)
        // Headless on melonDS (v1.0.9, v1.1.0 and both Definitive Editions): a Potion on a hurt Pokemon, an Antidote, an
        // Ether, GIVE and TAKE, the ITCM window put back after each job. The POKéMON CENTER, TMs from the bag and party / move
        // order follow the bag (DsFieldActions.canCenter): HEAL, FORGET, RELEARN, a TM, NICKNAME, a move moved and two Pokemon
        // swapped, the game's party, summary and bag showing each, saved in game and read back after a reboot.
        for (f in listOf(rom109, romDefinitive, rom110, romDefinitive110).filter { it.isFile }) {
            val features = DsWildRates.cartFeatures(f.toOkioPath(), BoundlessBlack2.CODE, 0)
            assertTrue(f.name, features.bag && features.bagGen5)
            assertEquals(f.name, 0x3000, NdsArt.readBoundless(f.toOkioPath())!!.itcm.size)
        }
        // Not tried there: the older builds and the Overworld Encounters add-on.
        for (f in listOf(rom, rom108, rom1010, romOverworld).filter { it.isFile })
            assertFalse(f.name, DsWildRates.cartFeatures(f.toOkioPath(), BoundlessBlack2.CODE, 0).bag)
    }

    @Test
    fun `the cart - TRADE EVOS on the builds it was tried on`() {
        assumeTrue("no Boundless Black 2 v1.0.9 ROM at $rom109", rom109.isFile)
        // Headless on melonDS (the four builds): a KADABRA in the lead got its trade target from CHECK, START played the
        // evolution scene, the field came back with the ITCM window put back.
        for (f in listOf(rom109, romDefinitive, rom110, romDefinitive110).filter { it.isFile })
            assertTrue(f.name, DsWildRates.cartFeatures(f.toOkioPath(), BoundlessBlack2.CODE, 0).tradeEvo)
        for (f in listOf(rom, rom108, rom1010, romOverworld).filter { it.isFile })
            assertFalse(f.name, DsWildRates.cartFeatures(f.toOkioPath(), BoundlessBlack2.CODE, 0).tradeEvo)
    }

    @Test
    fun `SHINY ODDS on the builds it was tried on`() {
        // Headless on v1.0.9 and v1.1.0: a grass foe rewritten in the battle's setup and drawn in its shiny colours.
        assertTrue(BoundlessBlack2.shinyOddsProven(BoundlessBlack2.V1_0_9))
        assertTrue(BoundlessBlack2.shinyOddsProven(BoundlessBlack2.V1_1_0))
        for (b in BoundlessBlack2.BUILDS - BoundlessBlack2.V1_0_9 - BoundlessBlack2.V1_1_0)
            assertFalse(b.version, BoundlessBlack2.shinyOddsProven(b))
        assertFalse(BoundlessBlack2.shinyOddsProven(null))
    }

    @Test
    fun `the cart - its machines past TM95, their numbers, moves and compatibility, on each build`() {
        // Read off each build's code (headless: the TM pocket's list and the party screen's check read these records, the
        // owned bits at Build.ownedMachines and the cart's "TML1" rows) and its bag (TM101 Iron Tail as "No. 101").
        data class Want(val f: File, val count: Int, val last: String, val lastItem: Int)
        val wants = listOf(
            Want(rom109, 25, "HM07", 1178),
            Want(romDefinitive, 31, "TM125", 1053),          // v1.0.9's 25 and six more (TM120 .. TM125), a table of its own
            Want(rom110, 100, "HM07", 1178),
            Want(romDefinitive110, 105, "TM199", 1127),      // v1.1.0's 100 and TM195 .. TM199
        ).filter { it.f.isFile }
        assumeTrue("no Boundless Black 2 ROMs at $nds", wants.isNotEmpty())
        for (w in wants) {
            val d = NdsArt.readBoundless(w.f.toOkioPath())!!
            assertEquals(w.f.name, w.count, d.machines.size)
            assertEquals(w.f.name, w.count, d.shownMachines.size)
            assertEquals(w.f.name, listOf("TM96", 1024, 581, 101), d.machines.first().let { listOf(it.label, it.item, it.move, it.bit) })
            assertEquals(w.f.name, w.last to w.lastItem, d.machines.last().let { it.label to it.item })
            assertEquals(w.f.name, d.machines.associate { it.item to it.move }, d.newMachines)
            assertEquals(w.f.name, "TML1", d.machineFits.decodeToString(0, 4))
            // TM101 (Iron Tail) fits TEPIG, TM98 FROAKIE (710, an added species) and not TEPIG.
            val tm101 = d.machine(1029)!!
            assertEquals(w.f.name, "TM101" to 231, tm101.label to tm101.move)
            assertTrue(w.f.name, d.fits(tm101, 498))
            assertTrue(w.f.name, d.fits(d.machine(1026)!!, 710))
            assertFalse(w.f.name, d.fits(d.machine(1026)!!, 498))
            d.machine(1178)?.let { assertTrue(w.f.name, it.hm && it.label == "HM07" && it.move == 431) }
        }
        wants.firstOrNull { it.f == romDefinitive }?.let { w ->
            val d = NdsArt.readBoundless(w.f.toOkioPath())!!
            assertEquals(listOf(1048 to 797, 1053 to 798), listOf(d.machine(1048)!!, d.machine(1053)!!).map { it.item to it.move })
            assertEquals("TM120", d.machine(1048)!!.label)
            assertTrue(d.fits(d.machine(1048)!!, 54))
        }
        wants.firstOrNull { it.f == romDefinitive110 }?.let { w ->
            val d = NdsArt.readBoundless(w.f.toOkioPath())!!
            assertEquals("TM195" to 797, d.machine(1123)!!.let { it.label to it.move })
            assertTrue(d.fits(d.machine(1123)!!, 54))
        }
        // The builds the bag wasn't tried on read them but don't show them.
        for (f in listOf(rom, rom108, rom1010, romOverworld).filter { it.isFile })
            assertTrue(f.name, NdsArt.readBoundless(f.toOkioPath())!!.shownMachines.isEmpty())
    }

    @Test
    fun `the bag's machines past TM95 - labels, moves and the bag's list only on Boundless Black 2`() {
        assumeTrue("no Boundless Black 2 v1.1.0 ROM at $rom110", rom110.isFile)
        val path = rom110.toOkioPath()
        val d = NdsArt.readBoundless(path)!!
        val t = POKEDEX_BOUNDLESS
        activeGame = GameKind.BLACK2
        BoundlessBlack2.data = d
        boundlessBlack2 = true
        DsMoveStats.hackStats = NdsArt.readHackMoves(path)!!.first
        // Retail Black 2 (no Boundless flag): item 1029 is no machine, whatever tables are around.
        boundlessBlack2 = false
        assertFalse(MoveLearning.isTm(1029))
        assertNull(MoveLearning.machineLabel(POKEDEX_BLACK2, 1029))
        assertNull(MoveLearning.tmMove(POKEDEX_BLACK2, 1029))
        assertFalse(1029 in MoveLearning.tmMoveNames(POKEDEX_BLACK2))
        assertEquals("TM93", MoveLearning.tmLabel(618))
        assertTrue(MoveLearning.boundlessHmMoves(t.gen4!!).isEmpty())
        // Boundless Black 2 v1.1.0: its own numbers and moves.
        boundlessBlack2 = true
        assertTrue(MoveLearning.isTm(1029))
        assertEquals("TM101", MoveLearning.tmLabel(1029))
        assertEquals("TM101", MoveLearning.machineLabel(t, 1029))
        assertEquals(231, MoveLearning.tmMove(t, 1029))
        assertEquals(34, MoveLearning.tmMove(t, 1048))                  // TM120 Body Slam
        assertEquals("HM07", MoveLearning.tmLabel(1178))
        assertEquals(setOf(431), MoveLearning.boundlessHmMoves(t.gen4!!))
        assertEquals(lookupMove(231).name, MoveLearning.tmMoveNames(t)[1029])
        // Retail's machines as before.
        assertEquals("TM06" to 92, MoveLearning.tmLabel(333) to MoveLearning.tmMove(t, 333))
        assertEquals("TM93", MoveLearning.tmLabel(618))
        assertFalse(MoveLearning.isTm(1000))                             // not a machine
        // The bag: the owned bits, one of each, in the TM pocket.
        val ram = ByteArray(0x400000)
        val i = 1029 - BoundlessBlack2.FIRST_MACHINE_ITEM
        ram[(d.build.ownedMachines - 0x02000000L).toInt() + i / 8] = (1 shl (i % 8)).toByte()
        val reader = object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int) = ram.copyOfRange((addr - 0x02000000L).toInt(), (addr - 0x02000000L).toInt() + size)
        }
        assertEquals(listOf(Triple(1029, 1, POCKET_TM_HM)), boundlessMachines(reader).map { Triple(it.itemId, it.quantity, it.pocket) })
        assertTrue(DsTm.ownsAdded(reader::readCoreMemory, 1029))
        assertFalse(DsTm.ownsAdded(reader::readCoreMemory, 1048))
    }

    @Test
    fun `RELEARN and the DEX's machines on an added species, as each build's own Move Relearner lists them`() {
        // Headless on each build: a FROAKIE (710) at Lv. 6 knowing TACKLE and TAIL WHIP, its party menu's MOVE RELEARNER
        // listing POUND, GROWL and WATER GUN (v1.0.9, v1.1.0), POUND, GROWL and BUBBLE (the Definitive Edition over v1.0.9),
        // all four (over v1.1.0): the cart's level-up lists, read where every other species' are.
        val wants = listOf(
            rom109 to listOf(1, 45, 55), romDefinitive to listOf(1, 45, 145),
            rom110 to listOf(1, 45, 55), romDefinitive110 to listOf(1, 45, 55, 145),
        ).filter { it.first.isFile }
        assumeTrue("no Boundless Black 2 ROMs at $nds", wants.isNotEmpty())
        activeGame = GameKind.BLACK2
        boundlessBlack2 = true
        for ((f, moves) in wants) {
            val out = File("build/boundless-relearn/${f.nameWithoutExtension.filter { it.isLetterOrDigit() }}")
            NdsArt.extractTo(f.toOkioPath(), out.toOkioPath())
            NdsArt.dir = out.toOkioPath()
            BoundlessBlack2.data = NdsArt.readBoundless(f.toOkioPath())
            // relearnableMoves' list (DexDetails keeps it per tables, not per cart: the first build through it, each through its pages).
            if (f == wants.first().first) assertEquals(f.name, moves, relearnableMoves(POKEDEX_BOUNDLESS, null, 710, 6, listOf(33, 39)))
            assertEquals(f.name, moves, Gen4Dex.levelUp(GEN5_DEX_BOUNDLESS, 710)!!.filter { it.level <= 6 && it.move !in listOf(33, 39) }.map { it.move }.distinct())
            // Its machines past TM95 on the DEX's list and the party pick (TM98 for FROAKIE, TM101 for TEPIG).
            assertTrue(f.name, Gen4Dex.machines(GEN5_DEX_BOUNDLESS, 710)!!.any { it.label == "TM98" && it.move == 352 })
            val tepig = Gen4Dex.machines(GEN5_DEX_BOUNDLESS, 498)!!
            assertTrue(f.name, tepig.any { it.label == "TM101" && it.move == 231 })
            assertEquals(f.name, tepig.sortedWith(compareBy({ it.label.startsWith("HM") }, { it.label.drop(2).toInt() })), tepig)
        }
    }

    @Test
    fun `the carts - every form's own record and picture, the same on every build`() {
        val carts = listOf(rom, rom108, rom109, romDefinitive, romOverworld, rom1010, rom110, romDefinitive110).filter { it.isFile }
        assumeTrue("no Boundless Black 2 ROM in $nds", carts.isNotEmpty())
        fun key(f: BoundlessBlack2.Form) = listOf(f.id, f.species, f.form, f.icon, f.palette, f.front)
        val read = carts.parallelStream().map { NdsArt.readBoundless(it.toOkioPath())!! }.toList()
        read.forEach { assertEquals(it.build.version, read[0].forms.map(::key), it.forms.map(::key)) }
        val d = read[0]
        assertEquals(d.forms.size, d.forms.distinctBy { it.id }.size)
        assertEquals(BoundlessBlack2.FORM_ROWS, d.forms.count { it.icon >= 1127 })              // every row of the table is used
        assertTrue(d.forms.filter { it.icon < 1127 }.all { it.front == it.icon * 20 })         // retail's own forms: the picture under the icon's number
        assertEquals((1222..1546).toSet(), d.forms.map { it.id }.filter { it > 708 }.toSet())   // and every added record
        assertTrue(d.forms.all { BoundlessBlack2.isForm(it.id) && !BoundlessBlack2.isForm(it.species) })
        activeGame = GameKind.BLACK2
        boundlessBlack2 = true
        BoundlessBlack2.data = d
        NdsArt.names = NdsArt.readNames(carts[0].toOkioPath())
        fun types(id: Int) = d.tables.speciesTypes[id]!!.let { it.type1 to it.type2 }
        // NINETALES' other form: Ice / Fairy, under its species' name and number (the game's own summary, headless).
        assertEquals(1256, d.formSpecies(38, 1))
        assertEquals(15 to 9, types(1256))
        assertEquals(10 to 10, types(38))
        assertEquals("Ninetales", speciesName(1256))
        assertEquals(38, BoundlessBlack2.nationalOf(1256))
        assertEquals(38, baseSpeciesOf(1256))
        assertEquals(38, d.formSpecies(38, 0))
        assertEquals(38, d.formSpecies(38, 9))                                                  // no such form
        // Retail's own forms, in retail's records: ROTOM's five, DEOXYS' three, SHAYMIN's.
        assertEquals((692..696).toList(), (1..5).map { d.formSpecies(479, it) })
        assertEquals(listOf(10, 11, 15, 2, 12), (1..5).map { types(d.formSpecies(479, it)).second })
        assertEquals((685..687).toList(), (1..3).map { d.formSpecies(386, it) })
        assertEquals(12 to 2, types(d.formSpecies(492, 1)))
        assertEquals("Rotom", speciesName(692))
        // One that only looks different has no record: its species.
        assertEquals(201, d.formSpecies(201, 5))
        // An added species' form, by its species' number.
        assertEquals(BoundlessBlack2.nationalOf(712), BoundlessBlack2.nationalOf(d.formSpecies(712, 1)))
        // A hunt for the species takes any form of it, one for a form that form alone.
        assertTrue(Hunt(0, target = 38).wants(1256))
        assertFalse(Hunt(0, target = 1256).wants(38))
        // Another game's ids are its own.
        boundlessBlack2 = false
        assertEquals(1256, baseSpeciesOf(1256))
    }

    @Test
    fun `a form's table that isn't where it was - its species, never another's picture`() {
        val arm9 = ByteArray(0xC0000)
        assertTrue(BoundlessBlack2.formPictures(arm9, BoundlessBlack2.V1_0).isEmpty())
        assertTrue(BoundlessBlack2.formPictures(ByteArray(16), BoundlessBlack2.V1_0).isEmpty())
        assertEquals(38, BoundlessBlack2.formSpecies(38, 1))                                    // no cart read
    }

    /** [base]'s RAM with [bytes] over it at their addresses. */
    private fun poked(base: MemoryReader, vararg bytes: Pair<Long, ByteArray>) = object : MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray = base.readCoreMemory(addr, size).also {
            for ((at, b) in bytes) for (i in b.indices) (at + i - addr).let { o -> if (o in 0 until size) it[o.toInt()] = b[i] }
        }
    }

    @Test
    fun `an Alolan Pokemon - PARTY, BATTLE and BOXES in its own form`() {
        assumeTrue("no Definitive Edition ROM at $romDefinitive", romDefinitive.isFile)
        val fixture = "boundless_black2_definitive_form_battle"
        val base = FixtureMemoryReader.load(fixture)
        NdsArt.names = NdsArt.readNames(romDefinitive.toOkioPath())
        BoundlessBlack2.data = NdsArt.readBoundless(romDefinitive.toOkioPath())
        val t = read(fixture, BoundlessBlack2.DEFINITIVE, base)
        assertEquals(1256 to 5, t.party[0].species to t.party[0].level)
        assertEquals(SpeciesTypes(15, 9), activeSpeciesTypeData[t.party[0].species])
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(1256, me.species)
        assertEquals(15 to 9, me.type1 to me.type2)
        assertEquals(66, me.ability)
        assertEquals(501, t.battleMons[BATTLE_POS_OPPONENT_LEFT].species)                       // no form: itself
        assertTrue(1256 !in t.pokedex!!.seen)

        // The battle's struct in another form (one that changed there), HP down: the party's Pokemon is still that one.
        val param = 0x022A2EE4L
        assertEquals(38, base.readCoreMemory(param + 0x0C, 1)[0].toInt())
        val struct = listOf(0x022A2EE4L, 0x022A332CL)
        val changed = read(fixture, BoundlessBlack2.DEFINITIVE, poked(base, *struct.flatMap {
            listOf(it + 0x141 to byteArrayOf(0), it + 0x10 to byteArrayOf(7))
        }.toTypedArray()))
        assertEquals(38, changed.battleMons[BATTLE_POS_PLAYER_LEFT].species)
        assertEquals(38 to 7, changed.party[0].species to changed.party[0].hp)

        // The same record in the PC: the form's picture and base stats (67 / 81 its Attack, 109 its Speed).
        val cfg = gen5ConfigFor(GameKind.BLACK2)!!
        val image = gen5Image({ a, n -> base.readCoreMemory(a, n) }, cfg)
        val record = base.readCoreMemory(image + cfg.partyOff + 8, 0x88)
        DsBoxes.gen5 = NdsArt.readGen5SaveTables(romDefinitive.toOkioPath())
        try {
            val boxes = DsBoxes.gen5Boxes(poked(base, image + 0x400 to record), image)
            assertNotNull(boxes)
            val mon = boxes!!.boxes[0].mons[0]!!
            assertEquals(1256 to 5, mon.species to mon.level)
            val stats = mon.stats!!
            val base5 = listOf(73, 67, 75, 109, 81, 100)
            val expected = base5.indices.map { i ->
                val n = (2 * base5[i] + stats.ivs[i] + stats.evs[i] / 4) * 5 / 100
                val up = stats.nature / 5
                val down = stats.nature % 5
                if (i == 0) n + 15 else (n + 5) * (if (up == down) 10 else if (i - 1 == up) 11 else if (i - 1 == down) 9 else 10) / 10
            }
            assertEquals(expected, stats.stats)
        } finally {
            DsBoxes.reset()
        }
    }
}
