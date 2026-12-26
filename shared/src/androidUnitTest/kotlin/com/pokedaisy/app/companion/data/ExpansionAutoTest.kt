package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * [ExpansionAuto] against the expansion games mapped by hand: with nothing but the ROM and the running game's RAM (no
 * config, no bundled table), it must read the party, the bag, the money and the place the game's own config reads.
 */
class ExpansionAutoTest {
    private class Game(val rom: String, val fixture: String, val own: NativeConfig, val battle: String? = null)

    private val wishes = Game("Pokemon Wishes of Tomorrow (v1.2.6).gba", "wishes", NATIVE_WISHES, "wishes_battle")
    private val evolved = Game("Pokemon Generation 3 Evolved (v1.0.26).gba", "gen3_evolved_v1_0_26", NATIVE_GEN3_EVOLVED_V1_0_26, "gen3_evolved_v1_0_26_battle")
    private val crestfall = Game("Pokemon Crestfall (v2.1.0).gba", "crestfall", NATIVE_CRESTFALL_V2_1_0, "crestfall_battle")
    private val homestead = Game("Pokemon Homestead (v1.0.1).gba", "homestead_party", NATIVE_HOMESTEAD, "homestead_battle")
    private val rougeRogue = Game("Pokemon RougeRogue (v1.0.2).gba", "rougerogue_trainer", NATIVE_ROUGEROGUE, "rougerogue_battle")
    private val superEmerald = Game("Pokemon Super Emerald (v1.8).gba", "super_emerald", NATIVE_SUPER_EMERALD, "super_emerald_battle")

    private class Loaded(val bytes: ByteArray, val rom: ExpansionAuto.Rom?, val globals: Map<String, Long>)

    private fun load(name: String): Loaded {
        val f = File(RETAIL_ROM_DIR + name)
        assumeTrue("$name not here", f.isFile)
        val bytes = f.readBytes()
        val reader = RomFileReader(bytes)
        val globals = EngineSites.find(bytes.size.toLong()) { off, len -> reader.readCoreMemory(0x08000000L + off, len) }.mapValues { it.value.address }
        return Loaded(bytes, ExpansionAuto.describe(reader, bytes.size.toLong()), globals)
    }

    private fun read(reader: MemoryReader, cfg: NativeConfig): Telemetry {
        resetNativeBagCache()
        return readNativeTelemetry(reader, cfg).also { resetNativeBagCache() }
    }

    private fun sameAsItsOwnConfig(g: Game) {
        val l = load(g.rom)
        val rom = l.rom
        assertNotNull("${g.rom}: not read as an expansion game (${ExpansionAuto.why})", rom)
        val reader = RomFileReader(l.bytes).withRam(FixtureMemoryReader.load(g.fixture))
        val base = ExpansionAuto.config(rom!!, l.globals)
        assertNotNull("${g.rom}: a global it needs wasn't found (${l.globals.keys})", base)
        val settled = ExpansionAuto.settle(reader, rom, base!!)
        assertTrue("${g.rom}: the save key wasn't found", settled.keyed)
        val saved = activeGame
        try {
            activeGame = GameKind.CRESTFALL
            val mine = read(reader, settled.cfg)
            val theirs = read(reader, g.own)
            assertTrue(g.rom, theirs.partyCount in 1..6)
            assertEquals(g.rom, theirs.party.take(theirs.partyCount).map { listOf(it.species, it.level, it.hp, it.maxHp) + it.moves.toList() },
                mine.party.take(mine.partyCount).map { listOf(it.species, it.level, it.hp, it.maxHp) + it.moves.toList() })
            assertEquals(g.rom, theirs.items.map { it.itemId to it.quantity }.sortedBy { it.first }, mine.items.map { it.itemId to it.quantity }.sortedBy { it.first })
            assertEquals(g.rom, theirs.money, mine.money)
            assertEquals(g.rom, theirs.regionMapSectionId, mine.regionMapSectionId)
            assertEquals(g.rom, g.own.encryptionKeyOff, settled.cfg.encryptionKeyOff)
            assertEquals(g.rom, g.own.bagPocketCount, settled.cfg.bagPocketCount)
            assertEquals(g.rom, g.own.bagPocketStride, settled.cfg.bagPocketStride)
            assertEquals(g.rom, g.own.moneyOff, settled.cfg.moneyOff)
            assertEquals(g.rom, g.own.saveBlock1PosOff, settled.cfg.saveBlock1PosOff)
            assertEquals(g.rom, g.own.playerGenderOff, settled.cfg.playerGenderOff)
            // Until the key is known neither the bag nor the money is read.
            assertEquals(g.rom, 0, base.bagPocketCount)
            assertNull(g.rom, read(reader, base).money)
            assertTrue(g.rom, read(reader, base).items.isEmpty())
            // gBagPockets is found in RAM by its shape too, where the code doesn't name it.
            val shaped = ExpansionAuto.settle(reader, rom, ExpansionAuto.config(rom, l.globals - "bagPockets")!!)
            assertEquals(g.rom, g.own.bagPockets, shaped.cfg.bagPockets)
            assertTrue(g.rom, shaped.keyed)
            // The ROM tables it worked out are the ones the hand-made config names.
            assertEquals(g.rom, g.own.monIconTable, settled.cfg.monIconTable)
            assertEquals(g.rom, g.own.monIconPaletteTable, settled.cfg.monIconPaletteTable)
            assertEquals(g.rom, g.own.itemIconTable, settled.cfg.itemIconTable)
            assertEquals(g.rom, g.own.eggSpecies, settled.cfg.eggSpecies)

            // Its names, from the ROM: every Pokémon, move and item the save holds has one, and the place too.
            val text = rom.text().read(reader)
            assertEquals("Bulbasaur", text.species[1])
            assertEquals("Pound", text.moves[1]?.name)
            assertEquals(40, text.moves[1]?.power)
            for (m in mine.party.take(mine.partyCount)) {
                assertNotNull("${g.rom}: species ${m.species}", text.species[m.species])
                for (mv in m.moves.filter { it != 0 }) assertNotNull("${g.rom}: move $mv", text.moves[mv])
            }
            // (Super Emerald's save is retail Emerald's: past its key items, its longer pocket holds junk ids.)
            for (i in mine.items.filter { it.itemId < rom.itemCount }) assertNotNull("${g.rom}: item ${i.itemId}", text.items[i.itemId])
            assertNotNull("${g.rom}: place ${mine.regionMapSectionId}", text.mapSecs[mine.regionMapSectionId])

            // In a battle, the layout the game's own config has (the foe a real Pokémon one record on).
            g.battle?.let { b ->
                val inBattle = RomFileReader(l.bytes).withRam(FixtureMemoryReader.load(b))
                val s = ExpansionAuto.settle(inBattle, rom, base)
                assertTrue("${g.rom}: no battle seen in $b", s.battleSeen)
                assertEquals("${g.rom}: battle layout", g.own.battleMonLayout.size, s.cfg.battleMonLayout.size)
            }
        } finally {
            activeGame = saved
        }
    }

    /** A build nobody mapped (Super Emerald's of 2026-12-13, older than v1.8: every address moved) with v1.8's save: the same party,
     * money and place as v1.8's own config reads in v1.8. Players send in a new build of this hack every few days. */
    @Test fun anUnmappedBuildOfSuperEmerald() {
        val l = load("Pokemon Super Emerald (2026-12-13 build).gba")
        val rom = l.rom
        assertNotNull("not read as an expansion game (${ExpansionAuto.why})", rom)
        val reader = RomFileReader(l.bytes).withRam(FixtureMemoryReader.load("super_emerald_older"))
        val settled = ExpansionAuto.settle(reader, rom!!, ExpansionAuto.config(rom, l.globals)!!)
        assertTrue("the save key wasn't found", settled.keyed)
        val saved = activeGame
        try {
            activeGame = GameKind.CRESTFALL
            val mine = read(reader, settled.cfg)
            val v18 = read(RomFileReader(load(superEmerald.rom).bytes).withRam(FixtureMemoryReader.load(superEmerald.fixture)), superEmerald.own)
            assertEquals(6, mine.partyCount)
            assertEquals(v18.party.take(6).map { listOf(it.species, it.level, it.maxHp) + it.moves.toList() },
                mine.party.take(6).map { listOf(it.species, it.level, it.maxHp) + it.moves.toList() })
            assertEquals(v18.money, mine.money)
            assertEquals(v18.items.map { it.itemId to it.quantity }.sortedBy { it.first }, mine.items.map { it.itemId to it.quantity }.sortedBy { it.first })
            assertEquals(v18.regionMapSectionId, mine.regionMapSectionId)
            assertEquals("Bulbasaur", rom.text().read(reader).species[1])
        } finally {
            activeGame = saved
        }
    }

    @Test fun wishesOfTomorrow() = sameAsItsOwnConfig(wishes)
    @Test fun generation3Evolved() = sameAsItsOwnConfig(evolved)
    @Test fun crestfall() = sameAsItsOwnConfig(crestfall)
    @Test fun homestead() = sameAsItsOwnConfig(homestead)
    @Test fun rougeRogue() = sameAsItsOwnConfig(rougeRogue)

    /** Expansion 1.18's 12-byte pocket records, the TMs' slots outside SaveBlock1. */
    @Test fun superEmerald() = sameAsItsOwnConfig(superEmerald)

    /** Two games read with no config (Homestead and Crestfall 2.1.0, both mapped since, kept as second shapes): their
     * tables are found, and every global a config needs. */
    @Test fun unmappedGames() {
        for (name in listOf("Pokemon Homestead (v1.0.1).gba", "Pokemon Crestfall (v2.1.0).gba")) {
            val l = load(name)
            assertNotNull("$name: not read as an expansion game (${ExpansionAuto.why})", l.rom)
            assertNotNull("$name: ${l.globals.keys}", ExpansionAuto.config(l.rom!!, l.globals))
            val text = l.rom.text().read(RomFileReader(l.bytes))
            assertEquals(name, "Bulbasaur", text.species[1])
            assertEquals(name, "Ivysaur", text.species[2])
            assertEquals(name, "Karate Chop", text.moves[2]?.name)
            assertTrue("$name: ${text.items.size} items", text.items.size > 300)
            assertEquals(name, "LITTLEROOT TOWN", text.mapSecs[0])
        }
    }

    /** Not an expansion game, one without the expansion's header block (RecordKeepers), or an older shape of one (Lazarus's
     * 1.9, Imperium's inline item names, Ceruleum's species names): left to BEST EFFORT. */
    @Test fun othersAreLeftAlone() {
        for (name in listOf("Pokemon - Emerald Version (USA, Europe).gba", "Pokemon Lazarus (v2.0).gba", "Pokemon Emerald Imperium (v1.3.1).gba",
            "Pokemon RecordKeepers (v1.2.1).gba", "Pokemon Ceruleum (v1.1.1).gba")) {
            val f = File(RETAIL_ROM_DIR + name)
            if (!f.isFile) continue
            assertNull(name, ExpansionAuto.describe(RomFileReader(f.readBytes()), f.length()))
        }
    }
}

/** The library's answer for a ROM file ([ExpansionAuto.reads]): the unmapped expansion games yes, the others no. */
class ExpansionAutoLibraryTest {
    private fun reads(name: String): Boolean? {
        val f = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: return null
        var whole = 0
        val answer = ExpansionAuto.reads(f.length(), { off, len -> java.io.RandomAccessFile(f, "r").use { r -> ByteArray(len).also { r.seek(off); r.readFully(it) } } }) {
            whole++
            f.readBytes()
        }
        // The whole file is read only for a ROM carrying the expansion's header block.
        assertTrue(name, whole <= 1)
        return answer
    }

    @Test fun whatTheLibrarySays() {
        var ran = 0
        for ((name, want) in listOf(
            "Pokemon Homestead (v1.0.1).gba" to true, "Pokemon Crestfall (v2.1.0).gba" to true,
            "Pokemon Wishes of Tomorrow (v1.2.6).gba" to true,
            "Pokemon - Emerald Version (USA, Europe).gba" to false, "Pokemon Lazarus (v2.0).gba" to false,
            "Pokemon RecordKeepers (v1.2.1).gba" to false, "Pokemon Unbound (v2.1.1.1).gba" to false,
        )) {
            val got = reads(name) ?: continue
            assertEquals(name, want, got)
            ran++
        }
        assumeTrue("no ROMs here", ran > 0)
    }
}
