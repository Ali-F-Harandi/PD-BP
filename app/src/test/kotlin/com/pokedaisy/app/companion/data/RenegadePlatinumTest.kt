package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * Renegade Platinum (RenegadePlatinum): Platinum's reader on its RAM, on a new game played headless (the
 * renegade_platinum fixtures' READMEs), and its tables read from the cart (skips without the ROM: `-DromDir=`'s ../nds/).
 */
class RenegadePlatinumTest {
    private val rom = File(File(RETAIL_ROM_DIR).parentFile, "nds/Pokemon Renegade Platinum (v1.3.0).nds")
    private val retail = File(File(RETAIL_ROM_DIR).parentFile, "nds/Pokemon - Platinum Version (USA) (Rev 1).nds")

    private fun read(fixture: String = "renegade_platinum"): Telemetry {
        activeGame = GameKind.PLATINUM
        renegadePlatinum = true
        romLanguage = 'E'
        romGameCode = RenegadePlatinum.CODE
        return readGen4Telemetry(FixtureMemoryReader.load(fixture), gen4ConfigFor(GameKind.PLATINUM)!!)
    }

    @After
    fun reset() {
        renegadePlatinum = false
        RenegadePlatinum.data = null
        NdsArt.names = null
        NdsArt.dir = null
        romGameCode = ""
    }

    /** The move advice on the hack: its own move records (accuracy, PP, priority) read from the cart ([NdsArt.readHackMoves]). */
    @Test
    fun `move advice - the hack's own move stats`() {
        assumeTrue(rom.isFile)
        activeGame = GameKind.PLATINUM
        renegadePlatinum = true
        RenegadePlatinum.data = NdsArt.readRenegade(rom.toOkioPath())!!
        try {
            assertFalse(DsMoveStats.known())
            val (stats, effects) = NdsArt.readHackMoves(rom.toOkioPath())!!
            DsMoveStats.hackStats = stats
            DsMoveStats.hackEffects = effects
            assertTrue(DsMoveStats.known() && DsMoveStats.load() && MoveLearning.advises)
            assertEquals(35, moveStats(33)?.pp)                                // Tackle
            assertEquals(1, moveStats(98)?.priority)                           // Quick Attack
            assertEquals(10, moveStats(58)?.pp)                                // Ice Beam
            // A free slot learns a hit; before, every move here read UNSURE.
            val mon = AdviceMon(emptyList(), attack = 20, spAttack = 20, level = 20, moves = listOf(33))
            assertEquals(Verdict.LEARN, MoveAdvisor.advise(mon, 58).verdict)
        } finally {
            DsMoveStats.hackStats = null
            DsMoveStats.hackEffects = null
        }
    }

    @Test
    fun `party - Platinum's struct, the hack's own learnsets`() {
        val t = read()
        assertFalse(t.inBattle)
        assertEquals(listOf(387, 429, 330, 35, 25, 448), t.party.map { it.species })
        assertEquals(listOf(5, 30, 40, 12, 9, 35), t.party.map { it.level })
        assertEquals(listOf(21 to 21, 79 to 79, 131 to 131, 42 to 42, 27 to 27, 95 to 95), t.party.map { it.hp to it.maxHp })
        assertEquals(234, t.party[1].heldItem)
        // TURTWIG's Lv 5 moves are its own here: Tackle, Withdraw, Absorb.
        assertEquals(listOf(33, 110, 71, 0), t.party[0].moves.toList())
        assertEquals(listOf(225, 414, 201, 89), t.party[2].moves.toList())
    }

    @Test
    fun `save - money, the place, the bag and the Pokedex`() {
        val t = read()
        assertEquals(15345L, t.money)
        assertEquals(415, t.mapNum)
        assertEquals("Twinleaf Town", t.mapSecName)
        assertEquals(4 to 6, t.x to t.y)
        assertEquals(0, t.playerGender)
        assertEquals(setOf(79 to 2, 450 to 1, 328 to 1, 17 to 5, 155 to 3, 4 to 10), t.items.map { it.itemId to it.quantity }.toSet())
        val dex = t.pokedex!!
        assertEquals(POKEDEX_RENEGADE, dex.tables)
        assertEquals(setOf(25, 35, 330, 387, 429, 448), dex.caught)
        assertEquals(setOf(25, 35, 330, 387, 429, 448), dex.seen)
        assertFalse(dex.national)
    }

    @Test
    fun `battle - a wild one, the foe's Fairy type from the battle`() {
        val t = read("renegade_platinum_battle")
        assertTrue(t.inBattle)
        assertFalse(t.isDoubleBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(387 to 5, me.species to me.level)
        assertEquals(21 to 21, me.hp to me.maxHp)
        assertEquals(12 to 12, me.type1 to me.type2)                                  // Grass
        assertEquals(listOf(33, 110, 71, 0), me.moves.toList())
        assertEquals(listOf(35, 40, 25, 0), me.pp.toList())
        assertEquals(35 to 5, foe.species to foe.level)
        assertEquals(22 to 22, foe.hp to foe.maxHp)
        assertEquals(9 to 9, foe.type1 to foe.type2)                                  // Fairy, in "???"'s slot
        assertEquals(listOf(35), t.battleFoes.map { it.species })
        assertEquals(emptyList<Mon>(), t.enemyParty)                                  // a wild one: no FOE TEAM
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    @Test
    fun `the cart - detection and its tables`() {
        assumeTrue("no Renegade Platinum ROM at $rom", rom.isFile)
        assertTrue(RenegadePlatinum.matches(rom.toOkioPath()))
        if (retail.isFile) assertFalse(RenegadePlatinum.matches(retail.toOkioPath()))
        // Following Renegade's header is rev 0's: retail rev 0 and Following Platinum (no Renegade data) stay plain Platinum.
        for (name in listOf("Pokemon - Platinum Version (USA).nds", "Pokemon Following Platinum (v1.1.3).nds")) {
            val other = File(retail.parentFile, name)
            if (other.isFile) assertFalse(name, RenegadePlatinum.matches(other.toOkioPath()))
        }
        val names = NdsArt.readNames(rom.toOkioPath())!!
        assertEquals('E', names.language)
        val data = NdsArt.readRenegade(rom.toOkioPath())!!
        assertEquals(SpeciesTypes(9, 9), data.speciesTypes[35])               // CLEFAIRY: Fairy
        assertEquals(SpeciesTypes(7, 9), data.speciesTypes[429])              // MISMAGIUS: Ghost / Fairy
        assertEquals(SpeciesTypes(6, 16), data.speciesTypes[330])             // FLYGON: Bug / Dragon
        assertEquals(SpeciesTypes(12, 12), data.speciesTypes[387])
        assertEquals(MoveInfo(names.moves[33], 0, 40), data.moveData[33])     // Tackle
        assertEquals(9 to 95, data.moveData.getValue(461).let { it.type to it.power })
        assertEquals(1, data.moveCategories[461])                             // special here, status in retail
        assertEquals(7, data.moveData.getValue(174).type)                     // Curse: Ghost, not "???"
        assertEquals(467, data.moveData.keys.max())
        // Gen 6's chart: Fairy beats Dragon, Dragon can't touch it, Steel no longer resists Ghost or Dark.
        assertEquals(200, data.typeChart[9 * 100 + 16])
        assertEquals(0, data.typeChart[16 * 100 + 9])
        assertEquals(200, data.typeChart[8 * 100 + 9])
        assertEquals(50, data.typeChart[9 * 100 + 8])
        assertNull(data.typeChart[7 * 100 + 8])
        assertNull(data.typeChart[17 * 100 + 8])
        assertEquals(0, data.typeChart[0 * 100 + 7])                          // the foresight pair, after 0xFE
        // Five machines teach other moves: TM57, TM62, TM83, TM85, TM88.
        assertEquals(listOf(344, 405, 304, 295, 239), listOf(56, 61, 82, 84, 87).map { data.machines[it] })
        assertArrayEquals(tmMovesPlatinum.copyOfRange(0, 56), data.machines.copyOfRange(0, 56))
        assertTrue(data.wildRates.size > 100 * 3)
        // The companion's tables over its own, once read.
        RenegadePlatinum.data = data
        NdsArt.names = names
        val t = read()
        assertEquals("Fairy", typeName(activeSpeciesTypeData.getValue(35).type1))
        assertEquals(listOf("Ghost", "Fairy"), activeSpeciesTypeData.getValue(429).let { listOf(typeName(it.type1), typeName(it.type2)) })
        assertEquals(listOf("Tackle", "Withdraw", "Absorb"), t.party[0].moves.take(3).map { lookupMove(it).name })
        // It put new moves in old ones' slots (12 of them) and renamed items: the names come from its text, not ours.
        assertEquals("Drill Run", lookupMove(32).name)                       // Horn Drill's slot
        assertEquals("Play Rough" to 9, lookupMove(66).let { it.name to it.type })  // Submission's, now Fairy
        assertEquals("Prism Scale", activeItemNames[429])
        assertEquals(200, activeTypeEffectiveness[9 * 100 + 16])
        val dir = kotlin.io.path.createTempDirectory("nds-art").toFile()
        try {
            assertTrue(NdsArt.extractTo(rom.toOkioPath(), dir.toOkioPath()))
            for (id in listOf(1, 35, 387, 493, 494)) assertTrue("$id", File(dir, "${NdsArt.RENEGADE_ICONS}/$id.png").isFile)
            for (id in listOf(1, 17, 79)) assertTrue("$id", File(dir, "${NdsArt.RENEGADE_ITEMS}/$id.png").isFile)
            for (id in listOf(1, 35, 493)) assertTrue("$id", File(dir, "${NdsArt.RENEGADE_FRONT}/$id.png").isFile)
            assertFalse(File(dir, NdsArt.PLATINUM_DEX).exists())
            NdsArt.dir = dir.toOkioPath()
            val clefairy = Gen4Dex.entry(GEN4_DEX_RENEGADE, 35)!!
            assertEquals(9 to 9, clefairy.type1 to clefairy.type2)
            // The DEX's machines are the cart's: TM57's move is its own.
            val learns = Gen4Dex.machines(GEN4_DEX_RENEGADE, 151)!!.map { it.label to it.move }
            assertTrue(learns.toString(), "TM57" to 344 in learns)
            val out = File("build/nds-art").apply { mkdirs() }
            for (id in listOf(35, 429)) File(dir, "${NdsArt.RENEGADE_ICONS}/$id.png").copyTo(File(out, "rp-icon-$id.png"), true)
        } finally {
            dir.deleteRecursively()
        }
    }

    /** v1.3.0's shiny rate and Speed Up patches: a few bytes of code, every table read the same as v1.3.0's. */
    @Test
    fun `the code patches - the same check, v1_3_0's tables`() {
        if (!rom.isFile) return
        val base = NdsArt.readRenegade(rom.toOkioPath())!!
        for ((name, sha1) in listOf(
                "Pokemon Renegade Platinum (v1.3.0) (Shiny 1 in 4096).nds" to RenegadePlatinum.V1_3_0_SHINY_4096_SHA1,
                "Pokemon Renegade Platinum (v1.3.0) (Shiny 1 in 8192).nds" to RenegadePlatinum.V1_3_0_SHINY_8192_SHA1,
                "Pokemon Renegade Platinum (v1.3.0) (Speed Up).nds" to RenegadePlatinum.V1_3_0_SPEED_UP_SHA1)) {
            val other = File(rom.parentFile, name)
            if (!other.isFile) continue
            assertEquals(name, sha1, com.pokedaisy.app.RomIdentity.sha1(other))
            assertTrue(name, RenegadePlatinum.matches(other.toOkioPath()))
            val data = NdsArt.readRenegade(other.toOkioPath())!!
            assertEquals(name, base.speciesTypes, data.speciesTypes)
            assertEquals(name, base.moveData, data.moveData)
            assertEquals(name, base.typeChart, data.typeChart)
            assertTrue(name, base.machines.contentEquals(data.machines))
            assertTrue(name, base.iconPalettes.contentEquals(data.iconPalettes))
            assertTrue(name, base.wildRates.contentEquals(data.wildRates))
            assertEquals(name, "Pokémon Renegade Platinum", com.pokedaisy.app.GameTitles.BY_SHA1[sha1])
        }
    }

    /** v1.2.0 and v1.3.0's Classic patch: v1.3.0's code and table places, their own species / move files. */
    @Test
    fun `the other builds - the same check and tables, their own data`() {
        for ((name, sha1) in listOf("Pokemon Renegade Platinum (v1.2.0).nds" to RenegadePlatinum.V1_2_0_SHA1,
                "Pokemon Renegade Platinum (v1.3.0) (Classic).nds" to RenegadePlatinum.V1_3_0_CLASSIC_SHA1)) {
            val other = File(rom.parentFile, name)
            if (!other.isFile) continue
            assertEquals(name, sha1, com.pokedaisy.app.RomIdentity.sha1(other))
            assertTrue(name, RenegadePlatinum.matches(other.toOkioPath()))
            val names = NdsArt.readNames(other.toOkioPath())!!
            assertEquals(name, 'E', names.language)
            val data = NdsArt.readRenegade(other.toOkioPath())!!
            assertEquals(name, SpeciesTypes(9, 9), data.speciesTypes[35])            // CLEFAIRY: Fairy here too
            assertEquals(name, SpeciesTypes(7, 7), data.speciesTypes[429])           // MISMAGIUS: Ghost alone (v1.3.0: + Fairy)
            assertEquals(name, SpeciesTypes(4, 16), data.speciesTypes[330])          // FLYGON: Ground / Dragon (v1.3.0: Bug)
            assertEquals(name, 9 to 95, data.moveData.getValue(461).let { it.type to it.power })
            assertEquals(name, "Play Rough" to 9, data.moveData.getValue(66).let { it.name to it.type })
            assertEquals(name, 467, data.moveData.keys.max())
            assertEquals(name, listOf(344, 405, 304, 295, 239), listOf(56, 61, 82, 84, 87).map { data.machines[it] })
            assertEquals(name, 200, data.typeChart[9 * 100 + 16])
        }
    }

    /** A Gen 4 cart's move powers come from its own records ([NdsArt.Names.movePowers]): retail Platinum, Diamond and
     * HeartGold read exactly the app's table, and a hack the app doesn't know as one keeps its own (a Discord report,
     * 1.7.1-beta.3: a Following Platinum build showed retail's TACKLE 35 and COVET 40). */
    @Test
    fun `the cart's own move powers`() {
        val nds = File(RETAIL_ROM_DIR).parentFile.resolve("nds")
        for (name in listOf("Pokemon - Platinum Version (USA) (Rev 1).nds", "Pokemon - HeartGold Version (USA).nds",
            "Pokemon - Diamond Version (USA) (Rev 5).nds")) {
            val f = File(nds, name)
            if (!f.isFile) continue
            val names = NdsArt.readNames(f.toOkioPath())!!
            assertTrue(name, names.movePowers.size > 400)
            val off = moveDataPlatinum.filter { (id, m) -> names.movesMerged.getValue(id).power != m.power }
            assertEquals("$name: ${off.keys.take(10)}", emptyMap<Int, MoveInfo>(), off)
        }
        // A Renegade build the app doesn't recognise reads like any other Platinum cart: its names' read alone must give
        // its own TACKLE 40 and COVET 60 (retail: 35 and 40).
        assumeTrue("no Renegade Platinum ROM at $rom", rom.isFile)
        val names = NdsArt.readNames(rom.toOkioPath())!!
        assertEquals(40 to 60, names.movesMerged.getValue(33).power to names.movesMerged.getValue(343).power)
        assertEquals(NdsArt.readRenegade(rom.toOkioPath())!!.moveData.mapValues { it.value.power },
            names.movesMerged.filterKeys { it in NdsArt.readRenegade(rom.toOkioPath())!!.moveData }.mapValues { it.value.power })
    }

    /** Following Renegade Platinum (its patch's v1.2.0): its header says rev 0 and its chart sits in a file of its own, but
     * every table the companion reads is v1.3.0's (Mismagius Ghost / Fairy, Flygon Bug / Dragon). */
    @Test
    fun `Following Renegade Platinum - v1_3_0's tables`() {
        val following = File(rom.parentFile, "Pokemon Following Renegade Platinum (v1.2.0).nds")
        assumeTrue("no Following Renegade Platinum ROM", following.isFile && rom.isFile)
        assertEquals(RenegadePlatinum.FOLLOWING_V1_2_0_SHA1, com.pokedaisy.app.RomIdentity.sha1(following))
        assertTrue(RenegadePlatinum.matches(following.toOkioPath()))
        val ours = NdsArt.readRenegade(following.toOkioPath())!!
        val v130 = NdsArt.readRenegade(rom.toOkioPath())!!
        assertEquals(v130.speciesTypes, ours.speciesTypes)
        assertEquals(v130.moveData, ours.moveData)
        assertEquals(v130.moveCategories, ours.moveCategories)
        assertEquals(v130.typeChart, ours.typeChart)
        assertArrayEquals(v130.machines, ours.machines)
        assertArrayEquals(v130.iconPalettes, ours.iconPalettes)
        assertEquals(200, ours.typeChart[9 * 100 + 16])                             // Fairy on Dragon
    }

    /** Following Platinum v1.1.2's Fairy Type build: its header says rev 0, Gen 6's chart packed in battle overlay 16
     * ([RenegadePlatinum.packedChart]), Platinum's species and moves under its own types. The packed chart is the same
     * chart Following Renegade keeps in a file of its own, read both ways. */
    @Test
    fun `Following Platinum Fairy Type - its own types and Gen 6's packed chart`() {
        val nds = File(RETAIL_ROM_DIR).parentFile.resolve("nds")
        val fairy = File(nds, "Pokemon Following Platinum (v1.1.2) (Fairy Type).nds")
        assumeTrue("no Following Platinum Fairy Type ROM", fairy.isFile)
        assertEquals(RenegadePlatinum.FOLLOWING_FAIRY_V1_1_2_SHA1, com.pokedaisy.app.RomIdentity.sha1(fairy))
        assertTrue(RenegadePlatinum.matches(fairy.toOkioPath()))
        fun cart(f: File) = { off: Long, len: Int ->
            java.io.RandomAccessFile(f, "r").use { r -> ByteArray(len).also { r.seek(off); r.readFully(it) } }
        }
        assertTrue(RenegadePlatinum.fairyType(cart(fairy)))
        for (name in listOf("Pokemon Following Renegade Platinum (v1.2.0).nds", "Pokemon Renegade Platinum (v1.3.0).nds")) {
            val other = File(nds, name)
            if (other.isFile) assertFalse(name, RenegadePlatinum.fairyType(cart(other)))
        }
        val data = NdsArt.readRenegade(fairy.toOkioPath())!!
        assertEquals(SpeciesTypes(9, 9), data.speciesTypes[35])                // CLEFAIRY: Fairy
        assertEquals(SpeciesTypes(0, 9), data.speciesTypes[39])                // JIGGLYPUFF: Normal / Fairy
        assertEquals(SpeciesTypes(14, 9), data.speciesTypes[122])              // MR. MIME: Psychic / Fairy
        assertEquals(SpeciesTypes(7, 7), data.speciesTypes[429])               // MISMAGIUS: as in retail
        assertEquals(SpeciesTypes(9, 2), data.speciesTypes[468])               // TOGEKISS: Fairy / Flying
        assertEquals(9, data.moveData.getValue(186).type)                      // Sweet Kiss
        assertEquals(9, data.moveData.getValue(204).type)                      // Charm
        assertEquals(7, data.moveData.getValue(174).type)                      // Curse: Ghost, not "???"
        assertEquals(200, data.typeChart[9 * 100 + 16])                        // Fairy on Dragon
        assertEquals(0, data.typeChart[16 * 100 + 9])                          // Dragon on Fairy
        assertEquals(200, data.typeChart[8 * 100 + 9])                         // Steel on Fairy
        assertEquals(50, data.typeChart[9 * 100 + 8])
        assertEquals(0, data.typeChart[0 * 100 + 7])                           // the foresight pair
        assertNull(data.typeChart[7 * 100 + 8])                                // Steel no longer resists Ghost
        val following = File(nds, "Pokemon Following Renegade Platinum (v1.2.0).nds")
        if (following.isFile) assertEquals(NdsArt.readRenegade(following.toOkioPath())!!.typeChart, data.typeChart)
        assertArrayEquals(tmMovesPlatinum, data.machines)
    }

    @Test
    fun `Platinum Redux - its three builds, types, moves, machines and charts`() {
        val nds = File(RETAIL_ROM_DIR).parentFile.resolve("nds")
        val builds = listOf(
            "Pokemon Platinum Redux (v4.0).nds" to RenegadePlatinum.PLATINUM_REDUX_V4_0_SHA1,
            "Pokemon Platinum Redux (v4.0) (HC).nds" to RenegadePlatinum.PLATINUM_REDUX_V4_0_HC_SHA1,
            "Pokemon Platinum Redux (v4.0) (TC6).nds" to RenegadePlatinum.PLATINUM_REDUX_V4_0_TC6_SHA1,
        )
        fun cart(f: File) = { off: Long, len: Int ->
            java.io.RandomAccessFile(f, "r").use { r -> ByteArray(len).also { r.seek(off); r.readFully(it) } }
        }
        // Every other Platinum cart here (retail, Following, Renegade) isn't Platinum Redux.
        for (name in listOf("Pokemon - Platinum Version (USA).nds", "Pokemon - Platinum Version (USA) (Rev 1).nds",
                "Pokemon Following Platinum (v1.1.3).nds", "Pokemon Following Platinum (v1.1.2) (Fairy Type).nds",
                "Pokemon Following Renegade Platinum (v1.2.0).nds", "Pokemon Renegade Platinum (v1.3.0).nds")) {
            val other = File(nds, name)
            if (other.isFile) assertFalse(name, RenegadePlatinum.platinumRedux(cart(other)))
        }
        var seen = 0
        for ((name, sha1) in builds) {
            val f = File(nds, name).takeIf { it.isFile } ?: continue
            seen++
            assertEquals(name, sha1, com.pokedaisy.app.RomIdentity.sha1(f))
            assertTrue(name, RenegadePlatinum.matches(f.toOkioPath()))
            assertTrue(name, RenegadePlatinum.platinumRedux(cart(f)))
            assertFalse(name, RenegadePlatinum.fairyType(cart(f)))
            val data = NdsArt.readRenegade(f.toOkioPath())!!
            assertEquals(name, SpeciesTypes(13, 2), data.speciesTypes[22])     // FEAROW: Electric / Flying (retail Normal / Flying)
            assertEquals(name, SpeciesTypes(7, 17), data.speciesTypes[429])    // MISMAGIUS: Ghost / Dark
            assertEquals(name, SpeciesTypes(12, 11), data.speciesTypes[3])     // VENUSAUR: Grass / Water
            assertTrue(name, data.speciesTypes.values.none { it.type1 == 9 || it.type2 == 9 })   // no Fairy type
            assertEquals(name, 17 to 55, data.moveData.getValue(13).let { it.type to it.power })   // its own move 13
            assertEquals(name, 0, data.moveCategories[13])                     // physical (retail: special)
            assertEquals(name, listOf(34, 416), data.machines.take(2))         // TM01, TM02
            assertTrue(name, data.wildRates.size > 100 * 3)
            if ("HC" !in name) assertEquals(name, 0, data.typeChart[0 * 100 + 7])   // the foresight pair (HC: below)
            when {
                "TC6" in name -> {
                    // Gen 6's chart without Fairy: Steel no longer resists Ghost or Dark, the rest retail's.
                    assertNull(data.typeChart[7 * 100 + 8])
                    assertNull(data.typeChart[17 * 100 + 8])
                    assertEquals(50, data.typeChart[12 * 100 + 8])            // Grass on Steel, as in retail
                }
                else -> {
                    // Its own 13 matchups: Dragon hits Normal hard, Grass no longer halved by Steel, Ghost neutral on Ghost.
                    assertEquals(200, data.typeChart[16 * 100 + 0])
                    assertEquals(50, data.typeChart[16 * 100 + 15])
                    assertNull(data.typeChart[12 * 100 + 8])
                    assertNull(data.typeChart[7 * 100 + 7])
                    // HC: every immunity a resistance (Electric on Ground, Normal on Ghost).
                    if ("HC" in name) {
                        assertEquals(50, data.typeChart[13 * 100 + 4])
                        assertEquals(50, data.typeChart[0 * 100 + 7])
                    } else {
                        assertEquals(0, data.typeChart[13 * 100 + 4])
                    }
                }
            }
        }
        assumeTrue("no Platinum Redux ROM in $nds", seen > 0)
    }

    @Test
    fun `the cart reader on retail Platinum - its rates, machines and palettes are the decomp's`() {
        assumeTrue("no Platinum ROM at $retail", retail.isFile)
        val data = NdsArt.readRenegade(retail.toOkioPath())!!
        assertArrayEquals(tmMovesPlatinum, data.machines)
        assertArrayEquals(iconPalettesPlatinum, data.iconPalettes.copyOfRange(0, iconPalettesPlatinum.size))
        fun byMap(t: IntArray) = (t.indices step 3).associate { t[it] to (t[it + 1] to t[it + 2]) }
        val mine = byMap(data.wildRates)
        val world = byMap(PLATINUM_WORLD.wildRates())
        assertEquals(world, mine.filterKeys { it in world })
        assertTrue(mine.filterKeys { it !in world }.values.all { it == 0 to 0 })
    }
}
