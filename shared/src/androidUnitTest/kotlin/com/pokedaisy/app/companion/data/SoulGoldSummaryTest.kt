package com.pokedaisy.app.companion.data

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * SoulGold's summary: STATS (IVs, EVs, nature), the EXP bar and LEARN, from captures of every build and v1.2.1's own ROM.
 * The older builds' base stats, growth rates and learnsets are the same tables elsewhere, so v1.2.1's stand in for them.
 */
class SoulGoldSummaryTest {
    private val dex = NATIVE_SOULGOLD_V1_2_1.pokedex!!
    private var savedConfig: NativeConfig? = null
    private lateinit var savedReader: MemoryReader

    @Before fun setUp() {
        savedConfig = activeNativeConfig
        savedReader = PokedexSource.reader
        activeGame = GameKind.SOULGOLD
        soulGoldV12 = true
    }

    @After fun tearDown() {
        activeNativeConfig = savedConfig
        PokedexSource.reader = savedReader
        soulGoldV12 = false
        MoveSplit.use(null); ExpansionMoveFacts.use(null); ExpansionMoveEffects.use(null)
        ExpansionMachines.use(null); ExpansionAdvice.use(null)
        DexDetails.romChanged()
        PokedexSource.romChanged()
    }

    private fun rom(): MemoryReader {
        val rom = listOf("Pokemon SoulGold (v1.2.1).gba", "Pokemon SoulGold (v1.2.1) (Alt 1).gba").firstNotNullOfOrNull { RomFileReader.load(RETAIL_ROM_DIR + it) }
        assumeTrue("SoulGold v1.2.1 ROM not found", rom != null)
        PokedexSource.reader = rom!!
        PokedexSource.romChanged()
        DexDetails.romChanged()
        return rom
    }

    /** What the Poller reads once per game for LEARN. */
    private fun learnFrom(rom: MemoryReader) {
        val cfg = NATIVE_SOULGOLD_V1_2_1
        MoveSplit.use(MoveSplit.read(rom, cfg.movesInfoBase, cfg.movesInfoStride, activeMoveData))
        val n = MoveSplit.categories!!.size
        ExpansionMoveFacts.use(ExpansionMoveFacts.read(rom, cfg.movesInfoBase, cfg.movesInfoStride, n))
        ExpansionMoveEffects.use(ExpansionMoveEffects.read(rom, cfg.movesInfoBase, cfg.movesInfoStride, n))
        ExpansionMachines.use(ExpansionMachines.byName())
        ExpansionAdvice.use(ExpansionAdvice.read(rom, cfg.movesInfoBase, cfg.movesInfoStride, activeMoveData, n, ExpansionMoveEffects.effects))
    }

    @Test fun `IVs, EVs and nature off a trained party`() {
        val party = decodeNative("soulgold_party", NATIVE_SOULGOLD).party
        val quilava = party[4].stats!!
        assertEquals(listOf(29, 15, 25, 4, 29, 13), quilava.ivs)
        assertEquals(listOf(30, 32, 21, 44, 23, 10), quilava.evs)
        assertEquals(4, quilava.nature) // Naughty
        assertEquals(listOf(75, 48, 42, 50, 55, 37), quilava.stats)
        // v1.2.1 keeps the IV word 8 bytes sooner: the same Cyndaquil from every build's struct.
        val cyndaquil = listOf(
            "soulgold" to NATIVE_SOULGOLD, "soulgold_v12" to NATIVE_SOULGOLD_V1_2, "soulgold_v12b" to NATIVE_SOULGOLD_V1_2B,
            "soulgold_v12c" to NATIVE_SOULGOLD_V1_2C, "soulgold_v121" to NATIVE_SOULGOLD_V1_2_1, "soulgold_v121b" to NATIVE_SOULGOLD_V1_2_1,
        ).map { (fixture, cfg) -> decodeNative(fixture, cfg).party.single() }
        for (mon in cyndaquil) {
            assertEquals(listOf(7, 19, 15, 0, 23, 26), mon.stats!!.ivs)
            assertEquals(listOf(2, 0, 0, 0, 0, 0), mon.stats!!.evs)
            assertEquals(179L, mon.exp)
        }
    }

    /** The game's own numbers come out of the IVs, EVs and nature read, for the party and the wild foe of every capture. */
    @Test fun `the stats are vanilla's formula on what was read`() {
        rom()
        var checked = 0
        for ((fixture, cfg) in listOf(
            "soulgold_party" to NATIVE_SOULGOLD, "soulgold_battle" to NATIVE_SOULGOLD, "soulgold_v12_battle" to NATIVE_SOULGOLD_V1_2,
            "soulgold_v12b_battle" to NATIVE_SOULGOLD_V1_2B, "soulgold_v12c_battle" to NATIVE_SOULGOLD_V1_2C,
            "soulgold_v121_battle" to NATIVE_SOULGOLD_V1_2_1,
        )) {
            val ram = FixtureMemoryReader.load(fixture)
            val foe = if (fixture.endsWith("_battle")) decodePartyMon(ram.readCoreMemory(cfg.enemyParty, 96), 0, cfg.partyMonLayout) else null
            for (mon in decodeNative(fixture, cfg).party.filter { !it.isEgg } + listOfNotNull(foe)) {
                val s = mon.stats!!
                val base = PokedexSource.baseStats(dex, mon.species and 0x7FF)!!
                assertEquals("$fixture ${mon.species}", gen3Stats(mon.species, base, s.ivs, s.evs, s.nature, mon.level), s.stats)
                checked++
            }
        }
        assertEquals(19, checked)
    }

    /** Each battler's own ability is the one its record's slot picks from the species' three, on every build's captures. */
    @Test fun `the ability slot picks the battler's own ability`() {
        rom()
        activeNativeConfig = NATIVE_SOULGOLD_V1_2_1
        assertTrue(abilitySlotReadable(dex, GameKind.SOULGOLD))
        val slots = ArrayList<Int>()
        for ((fixture, cfg) in listOf(
            "soulgold_battle" to NATIVE_SOULGOLD, "soulgold_v12_battle" to NATIVE_SOULGOLD_V1_2, "soulgold_v12b_battle" to NATIVE_SOULGOLD_V1_2B,
            "soulgold_v12c_battle" to NATIVE_SOULGOLD_V1_2C, "soulgold_v121_battle" to NATIVE_SOULGOLD_V1_2_1,
        )) {
            val ram = FixtureMemoryReader.load(fixture)
            for ((side, at) in listOf(0 to cfg.playerParty, 1 to cfg.enemyParty)) {
                val battler = decodeBattleMon(ram.readCoreMemory(cfg.battleMons + 0x98L * side, 0x98), 0, SOULGOLD_BATTLE_MON)!!
                val mon = decodePartyMon(ram.readCoreMemory(at, 96), 0, cfg.partyMonLayout)!!
                val slot = mon.stats!!.abilityNum!!
                val entry = PokedexSource.entry(dex, PokedexSource.nationalOf(dex, mon.species and 0x7FF))!!
                assertEquals("$fixture side $side", battler.ability, entry.abilityIn(slot)!!.second)
                slots += slot
            }
        }
        assertEquals(10, slots.size)
        // All three slots on one species, and an empty one falls to the first.
        val e = PokedexSource.entry(dex, 16)!!
        assertEquals(3, (0..2).map { e.abilityIn(it)!!.second }.toSet().size)
        assertEquals(e.hiddenAbilityId, e.abilityIn(2)!!.second)
        assertEquals(e.abilityIds[0], e.copy(abilities = e.abilities.take(1), abilityIds = e.abilityIds.take(1)).abilityIn(1)!!.second)
        assertEquals(e.abilityIds[0], e.copy(hiddenAbility = null, hiddenAbilityId = 0).abilityIn(2)!!.second)
    }

    /** Slots other than 0, off v1.1.4's trained party: a caught Pokémon's is its personality's low bit where its species has a
     * second ability, else 0 (CreateBoxMon). Move 4, under those bits, still reads as a move. */
    @Test fun `a trained party's slots follow their personalities`() {
        rom()
        activeNativeConfig = NATIVE_SOULGOLD_V1_2_1
        val party = decodeNative("soulgold_party", NATIVE_SOULGOLD).party.filter { !it.isEgg }
        val slots = party.map { mon ->
            val e = PokedexSource.entry(dex, PokedexSource.nationalOf(dex, mon.species), mon.species)!!
            assertFalse(PokedexSource.abilityDescription(dex, e.abilityIn(mon.stats!!.abilityNum!!)!!.second).isNullOrBlank())
            assertEquals(mon.species, e.species) // a regional form's own page, not its number's
            val two = e.abilities.size > 1
            assertEquals(speciesName(mon.species), if (two) (mon.personality and 1).toInt() else 0, mon.stats!!.abilityNum)
            mon.stats!!.abilityNum
        }
        assertEquals(listOf(0, 1, 1, 0, 0), slots)
        for (mon in party) for (m in mon.moves) assertTrue("$m", m in 0..934)
    }

    /** The ROM's own numbers and code behind [InnateRules], and three species' innates. */
    @Test fun `innates are the ROM's`() {
        val rom = rom()
        activeNativeConfig = NATIVE_SOULGOLD_V1_2_1
        val rules = dex.expansion!!.innates!!
        assertEquals(rules.levels, rom.readCoreMemory(0x087DD8FC, 3).map { it.toInt() and 0xFF })
        fun word(at: Long) = Gfx.u32(rom.readCoreMemory(at, 4), 0)
        assertEquals(rules.offFlag.toLong(), word(0x0822AE5C))
        assertEquals(rules.allFlag.toLong(), word(0x081F9630))
        assertEquals(rules.facilityOffFlag.toLong(), word(0x08172204))
        assertEquals(rules.facilityByte, word(0x080C56EC) + 7)
        fun of(species: Int) = PokedexSource.entry(dex, PokedexSource.nationalOf(dex, species), species)!!.innates.map { it.name to it.level }
        assertEquals(listOf("Filter" to 75, "Berserk" to 85, "Magic Bounce" to 95), of(150))
        assertEquals(listOf("Plus" to 75, "Battery" to 85), of(25))
        // Every species' are abilities with a name and words of their own.
        var three = 0
        for (s in 1 until dex.speciesCount) {
            val info = rom.readCoreMemory(dex.speciesInfo + s * 0x120L + 0x18, 14)
            fun half(o: Int) = (info[o].toInt() and 0xFF) or ((info[o + 1].toInt() and 0xFF) shl 8)
            if (half(0) == 0) continue
            val ids = (0..2).map { half(8 + it * 2) }.filter { it != 0 }
            if (ids.size == 3) three++
            for (id in ids) assertFalse("$s $id", PokedexSource.abilityDescription(dex, id).isNullOrBlank())
        }
        assertEquals(667, three)
    }

    /** The two Artifacts and the facilities' own switch, as 0x081F95E4 and 0x0822AE3C combine them. */
    @Test fun `when an innate works`() {
        val r = dex.expansion!!.innates!!
        fun mode(facility: Boolean, vararg set: Int) = Innates.modeOf(r, facility) { it in set }
        assertEquals(InnateMode.LEVELS, mode(false))
        assertEquals(InnateMode.ALL, mode(false, r.allFlag))
        assertEquals(InnateMode.OFF, mode(false, r.offFlag))
        assertEquals(InnateMode.OFF, mode(false, r.offFlag, r.allFlag)) // off wins
        assertEquals(InnateMode.ALL, mode(true))
        assertEquals(InnateMode.ALL, mode(true, r.offFlag)) // Order doesn't reach a facility
        assertEquals(InnateMode.OFF, mode(true, r.facilityOffFlag, r.allFlag))
        assertEquals(InnateMode.LEVELS, mode(false, r.facilityOffFlag))
        val i = Innate(1, "x", 75)
        assertEquals(listOf(false, true), listOf(74, 75).map { i.works(it, InnateMode.LEVELS) })
        assertEquals(listOf(true, false), listOf(i.works(1, InnateMode.ALL), i.works(100, InnateMode.OFF)))
        // A new game's save, in the field and in a wild battle: by level. The older builds aren't read.
        for (f in listOf("soulgold_v121", "soulgold_v121_battle")) assertEquals(f, InnateMode.LEVELS, decodeNative(f, NATIVE_SOULGOLD_V1_2_1).innates)
        assertNull(decodeNative("soulgold_v12_battle", NATIVE_SOULGOLD_V1_2).innates)
    }

    /** What SoulGold's own struct and tables turned on is SoulGold's alone: every other config keeps the old reading. */
    @Test fun `no other game gets any of it`() {
        var others = 0
        // Every generated config, by its val's name.
        val configs = Class.forName("com.pokedaisy.app.companion.data.NativeConfigsGenKt").methods
            .filter { it.parameterCount == 0 && it.returnType == NativeConfig::class.java }
        for (m in configs) {
            val name = m.name.removePrefix("get")
            val cfg = m.invoke(null) as NativeConfig
            if (name.startsWith("NATIVE_SOULGOLD")) continue
            others++
            assertNull(name, cfg.pokedex?.expansion?.innates)
            assertEquals(name, -1, cfg.partyMonLayout.abilitySlotAt)
        }
        assertTrue("$others", others > 130)
        for ((crc, t) in AREA_MAP_TABLES) if (t.hiddenPacked) assertTrue(crc.toString(16), crc in setOf(
            0xBA7394A6, 0x6ABC86CF, 0x98D5CA7E, 0x283238A6, 0x5578EBEA, 0x601664C3))
        // The ABILITY row: the originals and SoulGold, as before but for SoulGold.
        val vanilla = POKEDEX_EMERALD
        assertEquals(setOf(GameKind.FIRERED, GameKind.EMERALD, GameKind.SOULGOLD), GameKind.entries.filter { abilitySlotReadable(vanilla, it) }.toSet())
    }

    /** The two bits by themselves, next to move 4's: v1.2.1's sit one higher. */
    @Test fun `the ability slot's bits`() {
        val raw = ByteArray(96)
        raw[0x20] = 25
        for ((layout, bit) in listOf(SOULGOLD_PARTY_MON to 4, SOULGOLD_V1_2_1_PARTY_MON to 5)) for (slot in 0..2) {
            raw[0x33] = (0x80 or (slot shl bit)).toByte()
            assertEquals(slot, decodePartyMon(raw, 0, layout)!!.stats!!.abilityNum)
        }
    }

    @Test fun `a mint's nature sits by the language, past the longer nickname`() {
        val raw = ByteArray(96)
        raw[0] = 3 // personality 3: Adamant
        raw[0x12] = 0x7F // a nickname's eleventh letter, nothing to do with it
        raw[0x14] = ((5 xor 3) shl 3 or 2).toByte() // language 2, Minted to Bold (5)
        raw[0x20] = 25
        assertEquals(5, decodePartyMon(raw, 0, SOULGOLD_PARTY_MON)!!.stats!!.nature)
        // The same in a box, on both builds' records.
        for ((layout, storage) in listOf(SOULGOLD_PARTY_MON to SOULGOLD_PC_STORAGE, SOULGOLD_V1_2_1_PARTY_MON to SOULGOLD_V1_2_1_PC_STORAGE)) {
            val boxed = decodeBoxMon(raw, 0, layout, baseStats = { IntArray(6) { 50 } }, format = storage.format, plainIvs = storage.plainIvs)!!
            assertEquals(5, boxed.stats!!.nature)
        }
    }

    @Test fun `the EXP bar, on the ROM's growth rates`() {
        rom()
        activeNativeConfig = NATIVE_SOULGOLD_V1_2_1
        val party = decodeNative("soulgold_party", NATIVE_SOULGOLD).party.filter { !it.isEgg }
        assertEquals(5, party.size)
        for (mon in party) assertNotNull(speciesName(mon.species), expProgress(mon.species, mon.level, mon.exp))
        assertEquals(ExpProgress(17810, 17576, 19683), expProgress(15, 26, 17810)) // Beedrill: 26 cubed to 27 cubed
        // Another level's total: the rate wasn't read right, so no bar rather than a wrong one.
        assertNull(expProgress(15, 40, 17810))
        activeNativeConfig = null
        assertNull(expProgress(15, 26, 17810))
    }

    /** The names' machines are the ROM's own list ({item, move} pairs, v1.2.1), all 110: TM75 and the unnumbered one included. */
    @Test fun `every machine teaches what the ROM says`() {
        val rom = rom()
        val named = ExpansionMachines.byName()!!
        assertEquals(ExpansionMachines.read(dex.copy(machineItems = 0x0875B194), rom::readCoreMemory), named)
        assertEquals(110, named.size)
        ExpansionMachines.use(named)
        assertEquals(97, MoveLearning.tmMove(dex, SOULGOLD_V12_TM75)) // Agility
        assertEquals(listOf("TM75", "TM", "HM01"), listOf(SOULGOLD_V12_TM75, 591, 682).map(MoveLearning::tmLabel)) // 591: "TM Hidden Power"
        assertFalse(MoveLearning.isTm(28)) // a Potion
        assertTrue(MoveLearning.tmMoveNames(dex).isEmpty()) // the bag's names have the move already
        assertEquals(10, ExpansionMachines.hmMoves().size) // HM09 and HM10 too: Johto's and Sinnoh's
        soulGoldV12 = false
        assertEquals(14, ExpansionMachines.byName()!![SOULGOLD_V12_TM75]) // v1.1.4's Swords Dance
        activeGame = GameKind.LAZARUS
        assertNull(ExpansionMachines.byName())
    }

    @Test fun `LEARN - the next level-up moves, then the bag's machines`() {
        val rom = rom()
        activeNativeConfig = NATIVE_SOULGOLD_V1_2_1
        val g = NATIVE_SOULGOLD_V1_2_1.guideTables
        val view = buildSnapshotView(decodeNative("soulgold_v121", NATIVE_SOULGOLD_V1_2_1))
        val cyndaquil = view.party.single()
        fun item(id: Int) = ItemView(id, "", 1, null)
        // TM13 Ice Beam isn't for it; HM01 Cut and TM01 Work Up are; a Potion is no machine.
        val bag = listOf(item(682), item(594), item(28), item(582))
        fun check() {
            assertTrue(MoveLearning.available(dex, g))
            val options = MoveLearning.options(dex, g, cyndaquil, bag)
            assertEquals(listOf("Ember" to 7, "Smokescreen" to 9, "Quick Attack" to 12, "Flame Wheel" to 19), options.filter { it.level > 0 }.map { lookupMove(it.move).name to it.level })
            assertEquals(setOf("TM01" to "Work Up", "HM01" to "Cut"), options.filter { it.level == 0 }.map { it.tm to lookupMove(it.move).name }.toSet())
            assertEquals(options, MoveLearning.cachedOptions(dex, g, cyndaquil, bag))
            // The bag's side: who a TM suits.
            assertEquals(listOf(TmFit.ABLE), MoveLearning.learners(dex, g, view.party, 582)!!.map { it.fit })
            assertEquals(listOf(TmFit.NOT_ABLE), MoveLearning.learners(dex, g, view.party, 594)!!.map { it.fit })
            assertNull(MoveLearning.learners(dex, g, view.party, 28))
        }
        // v1.2's builds: their move table isn't located, so the list alone.
        ExpansionMachines.use(ExpansionMachines.byName())
        assertFalse(MoveLearning.advises)
        check()
        assertTrue(MoveLearning.options(dex, g, cyndaquil, bag).all { it.advice.verdict == Verdict.UNSURE })
        learnFrom(rom)
        assertTrue(MoveLearning.advises)
        check()
        // Two moves known, so there's room for a stronger one of its own type.
        assertEquals(Verdict.LEARN, MoveLearning.options(dex, g, cyndaquil, bag).first { lookupMove(it.move).name == "Ember" }.advice.verdict)
    }

    /** Every move it can be asked about, written out for a look (build/soulgold_learn.txt); few left without a verdict. */
    @Test fun `most moves get a verdict`() {
        learnFrom(rom())
        val g = NATIVE_SOULGOLD_V1_2_1.guideTables
        val advice = ExpansionAdvice.current!!
        val teach = (1..dex.speciesCount).asSequence().flatMap { DexDetails.levelUp(dex, g, it).orEmpty().map { m -> m.move } }.toSet() + ExpansionMachines.moves.values
        File("build/soulgold_learn.txt").printWriter().use { out ->
            teach.sorted().forEach { m -> val i = lookupMove(m); val f = advice.fact(m); val s = moveStats(m)
                out.println("${i.name}\t${typeName(i.type)}\t${i.power}\t${s?.accuracy}\t${f?.effect ?: "-"}\t${f?.side.orEmpty()} ${f?.chance ?: ""}") }
        }
        val none = teach.filter { it in activeMoveData && advice.fact(it) == null }.map { lookupMove(it).name }
        assertTrue("${teach.size} moves, none for ${none.size}: $none", teach.size > 500 && none.size * 4 < teach.size)
        val machines = ExpansionMachines.moves.values.map { lookupMove(it).name }.filter { it in none }
        assertTrue("machines without one: $machines", machines.size <= 8)
        assertEquals(emptySet<String>(), ExpansionAdvice.namedMoves - activeMoveData.values.map { it.name }.toSet())
    }
}
