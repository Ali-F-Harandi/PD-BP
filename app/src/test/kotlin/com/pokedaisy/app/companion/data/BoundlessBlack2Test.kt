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
 * Boundless Black 2 v1.0 and v1.0.8 ([BoundlessBlack2]): Black 2's reader on its RAM (a new game played headless: the
 * boundless_black2* fixtures' READMEs; v1.0.8's, boundless_black2_v108*, that game's save loaded in it) and its tables
 * read from the cart (skips without the ROM: `-DromDir=`'s ../nds/).
 */
class BoundlessBlack2Test {
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")
    private val rom = File(nds, "Pokemon Boundless Black 2 (v1.0).nds")
    private val rom108 = File(nds, "Pokemon Boundless Black 2 (v1.0.8).nds")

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
        // A build with the same header but other code (a hotfix that moved it) is not v1.0: one ARM9 byte changed.
        java.io.RandomAccessFile(rom, "r").use { f ->
            val read = { off: Long, len: Int ->
                ByteArray(len).also { f.seek(off); f.readFully(it) }.also {
                    val hit = BoundlessBlack2.SIG_ARM9_OFFSET + 0x1000 - off
                    if (hit in 0 until len) it[hit.toInt()] = (it[hit.toInt()] + 1).toByte()
                }
            }
            assertFalse(BoundlessBlack2.matches(read))
        }
        val names = NdsArt.readNames(path)!!
        assertEquals('E', names.language)
        assertEquals("Cutiefly", names.species(721))
        assertEquals("Moonblast", names.move(585))
        assertEquals("Gengarite", names.item(639))
        val d = NdsArt.readBoundless(path)!!
        val t = d.tables
        assertEquals(BoundlessBlack2.LAST_SPECIES, t.speciesTypes.keys.max())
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
        assertFalse(File(icons, "700.png").exists())                          // between the egg and the added species: none
        val items = File(out, NdsArt.BOUNDLESS_ITEMS)
        for (item in listOf(1, 534, 639, 1024)) assertTrue("$item", File(items, "$item.png").length() > 100)
        assertFalse(File(out, NdsArt.BLACK2_ICONS).exists())                  // nothing of a retail Black 2's written
        // The Town Map: one picture 512 wide (Unova and Johto).
        val map = RomArt.Image.decodePng(File(out, "regionmap/${NdsArt.BOUNDLESS_MAP}.png").readBytes())!!
        assertEquals(512 to 168, map.width to map.height)
        // The DEX: a line per species, retail's and the added ones', their pictures.
        val lines = File(out, NdsArt.BOUNDLESS_DEX).readLines()
        assertEquals(649 + BoundlessBlack2.NEW_SPECIES_COUNT, lines.size)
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
        val evos = Gen4Dex.evolutions(GEN5_DEX_BOUNDLESS)!!
        assertEquals(listOf(711), evos[710]!!.map { it.to })
        // The hack's own methods: SYLVEON (friendship and a Fairy move), ESPEON (friendship by day).
        assertEquals(listOf(EvoReq.LevelUp, EvoReq.Friendship, EvoReq.KnowsMoveType(9)), evos[133]!!.first { it.to == 923 }.reqs)
        assertEquals(listOf(EvoReq.LevelUp, EvoReq.Friendship, EvoReq.Time(EvoTime.DAY)), evos[133]!!.first { it.to == 196 }.reqs)
        assertTrue(evos.values.flatten().none { EvoReq.Special in it.reqs && it.from != BoundlessBlack2.speciesOf(848) })   // TOXEL only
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
}
