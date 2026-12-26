package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Radical Red's own moves ([CfruMoves]) and TMs, read from its ROM (the ROM tests skip without it). */
class RadicalRedMovesTest {
    private val prior = activeGame

    @Before fun setUp() { activeGame = GameKind.RADICAL_RED }

    @After fun tearDown() {
        activeGame = prior
        CfruMoves.use(null)
        MoveSplit.use(null)
        ExpansionMoveEffects.use(null)
        PokedexSource.reader = InProcessReader
        PokedexSource.romChanged()
    }

    private fun load(): RomFileReader {
        val rom = File(RETAIL_ROM_DIR + "Pokemon Radical Red (v4.1).gba")
        assumeTrue("no Radical Red at $rom", rom.isFile)
        val reader = RomFileReader.load(rom.path)!!
        val d = CfruMoves.read(reader, RADICAL_RED_PC_STORAGE.cfru!!.movesTable, moveDataRadicalRed)
        assertNotNull(d)
        CfruMoves.use(d)
        MoveSplit.use(d!!.categories)
        ExpansionMoveEffects.use(d.effects)
        PokedexSource.romChanged()
        PokedexSource.reader = reader
        return reader
    }

    private fun id(name: String) = moveDataRadicalRed.entries.first { it.value.name == name }.key
    private fun view(name: String) = lookupMove(id(name)).let { MoveView(it.name, typeName(it.type), 10, it.power, id = id(name)) }

    @Test fun `every move named by the effects is one of the game's`() {
        val names = moveDataRadicalRed.values.map { it.name }.toSet()
        assertEquals(emptySet<String>(), CfruMoves.namedMoves - names)
    }

    @Test fun `categories, accuracy and priority are the game's own`() {
        load()
        assertEquals(MoveKind.PHYSICAL, moveKind(view("Fire Punch")))     // Fire, special by Gen 3's rule
        assertEquals(MoveKind.SPECIAL, moveKind(view("Sludge Bomb")))     // Poison, physical by Gen 3's rule
        assertEquals(MoveKind.PHYSICAL, moveKind(view("Crunch")))
        assertEquals(MoveKind.STATUS, moveKind(view("Toxic")))
        assertEquals(1, moveStats(id("Quick Attack"))!!.priority)
        assertEquals(10, moveStats(id("Earthquake"))!!.pp)
        assertEquals("BURN_HIT", moveStats(id("Flamethrower"))!!.effect)
        assertEquals(DamageFormula.EXPANSION, MoveSplit.formula)
    }

    @Test fun `what a move does past a plain hit`() {
        load()
        fun fx(name: String) = moveEffect(view(name))
        assertNull(fx("Earthquake"))
        assertNull(fx("Poltergeist"))                                     // Revenge's number in the original games
        assertNull(fx("Fickle Beam"))                                     // Double-Edge's
        assertEquals(1, fx("Meteor Beam")!!.charge)
        assertEquals(1, fx("Giga Impact")!!.recharge)
        assertEquals(2, fx("Head Smash")!!.recoilDiv)
        assertEquals(listOf(1, 4), fx("Close Combat")!!.selfDrops)
        assertTrue(fx("Explosion")!!.selfFaint)
        assertTrue(fx("Body Press")!!.unknownDamage)
        assertTrue(fx("Wildfire")!!.unknownDamage)
    }

    /** By the game's own descriptions: an effect is put in words only where its name tells the whole of it. */
    @Test fun `what's said of a status move is what the game says`() {
        load()
        fun said(name: String) = moveStats(id(name))!!.effect.takeIf { CfruMoves.told(id(name)) && it.isNotEmpty() }
        assertEquals("ATTACK_DOWN_2", said("Feather Dance"))
        assertEquals("ATTACK_DOWN", said("Growl"))
        assertEquals("ATTACK_DOWN", said("Sand Attack"))                  // its accuracy drop in the original games
        assertEquals("SPECIAL_ATTACK_DOWN", said("Confide"))
        listOf("Acupressure", "Hone Claws", "Noble Roar", "Cotton Guard", "Aromatic Mist", "Wide Guard", "Hex", "Salt Cure")
            .forEach { assertNull(it, said(it)) }
        assertTrue(moveEffect(view("Zippy Zap"))!!.alwaysCrit)
        CfruMoves.use(null)
        assertTrue(CfruMoves.told(1))                                     // any other game: as before
    }

    @Test fun `120 TMs and who learns them`() {
        load()
        val t = POKEDEX_RADICAL_RED
        val moves = DexDetails.tmhmMoves(t)!!
        assertEquals(128, moves.size)
        assertEquals(id("Draco Meteor"), moves[118])
        val bulbasaur = DexDetails.teachable(t, GUIDE_TABLES_RADICAL_RED, 1)!!
        assertEquals(TeachMove("TM04", id("Seed Bomb")), bulbasaur.first())
        assertTrue(TeachMove("TM86", id("Grass Knot")) in bulbasaur)
        assertEquals(TeachMove("HM06", id("Rock Smash")), bulbasaur.last())
        assertTrue(DexDetails.teachable(t, GUIDE_TABLES_RADICAL_RED, 132)!!.isEmpty())
        // The machines' items, by the game's own item names.
        for ((item, name) in itemNamesRadicalRed) if (Regex("(TM|HM)\\d+").matches(name)) {
            assertTrue(name, MoveLearning.isTm(item))
            assertEquals(name, MoveLearning.tmLabel(item))
        }
        assertFalse(MoveLearning.isTm(364))                               // the TM Case
        assertEquals(128, MoveLearning.tmMoveNames(t).size)
        assertEquals("Draco Meteor", MoveLearning.tmMoveNames(t)[444])
    }

    /** The sampler itself, on the battle capture: its moves' kinds and damage are there with nothing set by hand. */
    @Test fun `a battle's moves have their kind and damage`() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Radical Red (v4.1).gba")
        assumeTrue("no Radical Red at $f", f.isFile)
        val bytes = f.readBytes()
        val bus = RomFileReader(bytes).withRam(FixtureMemoryReader.load("radical_red_battle"))
        val before = EmulatorCore.current
        EmulatorCore.current = object : EmulatorCore {
            override fun readBytes(addr: Long, len: Int) = bus.readCoreMemory(addr, len)
            override fun readInto(addr: Long, dst: ByteArray): Boolean { bus.readCoreMemory(addr, dst.size).copyInto(dst); return true }
            override fun romCode() = "BPRE"
            override fun romSize() = bytes.size.toLong()
            override fun platform() = EmulatorCore.PLATFORM_GBA
            override fun romRead(off: Long, len: Int): ByteArray? = null
        }
        try {
            val sampler = TelemetrySampler()
            var s = sampler.sample(bus)
            repeat(2) { s = sampler.sample(bus) }
            assertEquals(GameKind.RADICAL_RED, s.game)
            assertTrue(CfruMoves.known)
            val you = s.battlePlayer.first()
            val foe = s.battleOpponent.first()
            val hit = you.moves.first { it.power > 1 }
            assertNotNull(moveKind(hit))
            val d = damageRange(you, foe, hit)
            assertNotNull("${hit.name} has no damage", d)
            assertTrue(d!!.maxPct > 0)
            // A new game forgets the last one's moves.
            TelemetrySampler()
            assertFalse(CfruMoves.known)
        } finally {
            EmulatorCore.current = before
            resetNativeBagCache()
        }
    }

    @Test fun `LEARN and the bag's TM row on a save`() {
        load()
        val v = buildSnapshotView(decodeNative("radical_red_1636", NATIVE_RADICAL_RED_V4_1))
        val t = POKEDEX_RADICAL_RED
        assertTrue(MoveLearning.available(t, GUIDE_TABLES_RADICAL_RED) && MoveLearning.advises)
        val options = v.party.flatMap { MoveLearning.options(t, GUIDE_TABLES_RADICAL_RED, it, v.items) }
        assertTrue(options.any { it.level > 0 })
        // Seed Bomb's TM: the two here that take it.
        val fits = MoveLearning.learners(t, GUIDE_TABLES_RADICAL_RED, v.party, 292)!!
        assertEquals(listOf(TmFit.ABLE, TmFit.ABLE), fits.take(2).map { it.fit })
    }
}
