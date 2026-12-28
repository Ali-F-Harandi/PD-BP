package com.pokedaisy.app.companion.data

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** LEARN in Wishes of Tomorrow 1.3.2: its TMs ([ExpansionMachines]) and moves' effects ([ExpansionAdvice]), from its ROM. */
class WishesLearnTest {
    private val prior = activeGame
    private val priorConfig = activeNativeConfig
    private val priorV13 = wishesV13

    @After fun restore() {
        activeGame = prior; activeNativeConfig = priorConfig; wishesV13 = priorV13
        MoveSplit.use(null); ExpansionMoveFacts.use(null); ExpansionMoveEffects.use(null)
        ExpansionMachines.use(null); ExpansionAdvice.use(null)
        PokedexSource.reader = InProcessReader
        PokedexSource.romChanged()
    }

    private val cfg = NATIVE_WISHES_V1_3_2
    private val dex = cfg.pokedex!!
    private lateinit var rom: RomFileReader

    private fun start() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Wishes of Tomorrow (v1.3.2).gba")
        assumeTrue("no ${f.name}", f.isFile)
        rom = RomFileReader.load(f.path)!!
        activeGame = GameKind.WISHES; activeNativeConfig = cfg; wishesV13 = true
        MoveSplit.use(MoveSplit.read(rom, cfg.movesInfoBase, cfg.movesInfoStride, activeMoveData))
        val n = MoveSplit.categories!!.size
        ExpansionMoveFacts.use(ExpansionMoveFacts.read(rom, cfg.movesInfoBase, cfg.movesInfoStride, n))
        ExpansionMoveEffects.use(ExpansionMoveEffects.read(rom, cfg.movesInfoBase, cfg.movesInfoStride, n))
        ExpansionMachines.use(ExpansionMachines.read(dex, rom::readCoreMemory))
        ExpansionAdvice.use(ExpansionAdvice.read(rom, cfg.movesInfoBase, cfg.movesInfoStride, activeMoveData, n, ExpansionMoveEffects.effects))
        PokedexSource.romChanged()
        PokedexSource.reader = rom
        assertNotNull(ExpansionAdvice.current)
    }

    private fun id(name: String) = activeMoveData.entries.first { it.value.name == name }.key
    private fun fact(name: String) = ExpansionAdvice.current!!.fact(id(name))
    private fun type(name: String) = typeIdOf(name).also { assertTrue(name, it != TYPE_NONE) }
    private fun mon(types: List<String>, atk: Int, spa: Int, level: Int, vararg moves: String) =
        AdviceMon(types.map(::type), atk, spa, level, moves.map(::id))
    private fun advise(m: AdviceMon, move: String) = MoveAdvisor.advise(m, id(move), ExpansionMachines.hmMoves())

    @Test fun `its machines`() {
        start()
        val names = MoveLearning.tmMoveNames(dex)
        assertEquals(67, names.size)
        val items = listOf(582, 595, 640, 682, 689)
        assertEquals(listOf("Focus Punch", "Blizzard", "Knock Off", "Cut", "Dive"), items.map { names[it] })
        assertEquals(listOf("TM01", "TM14", "TM59", "HM01", "HM08"), items.map { MoveLearning.tmLabel(it) })
        assertEquals(id("Blizzard"), MoveLearning.tmMove(dex, 595))
        assertTrue(MoveLearning.isTm(582) && !MoveLearning.isTm(581) && !MoveLearning.isTm(289))
        assertEquals(8, ExpansionMachines.hmMoves().size)
        assertTrue(MoveLearning.available(dex, cfg.guideTables) && MoveLearning.advises)
        // Somewhere else in the ROM, and a game without the table: nothing.
        assertNull(ExpansionMachines.read(dex.copy(machineItems = dex.machineItems + 2), rom::readCoreMemory))
        assertNull(ExpansionMachines.read(NATIVE_WISHES.pokedex!!, rom::readCoreMemory))
        assertNull(ExpansionMachines.read(NATIVE_WISHES_V1_3_0.pokedex!!, rom::readCoreMemory))
        // A rising pair and a 0 is no table.
        assertNull(ExpansionMachines.read(dex) { _, n -> ByteArray(n).also { it[0] = 5; it[2] = 1 } })
    }

    /** A 3DS, DS or PC game started after it sets its kind without the Poller: nothing of this one's may show there. */
    @Test fun `another game doesn't inherit it`() {
        start()
        for (kind in listOf(GameKind.POKEMON_X, GameKind.PLATINUM, GameKind.ESSENTIALS, GameKind.EMERALD)) {
            activeGame = kind
            assertNull(kind.name, ExpansionAdvice.current)
            assertTrue(kind.name, ExpansionMachines.moves.isEmpty() && ExpansionMachines.moveName(595) == null)
        }
        activeGame = GameKind.WISHES
        assertNotNull(ExpansionAdvice.current)
    }

    @Test fun `every move named by the advice is one of the game's`() {
        start()
        assertEquals(emptySet<String>(), ExpansionAdvice.namedMoves - activeMoveData.values.map { it.name }.toSet())
    }

    @Test fun `what moves do, by the original games' names`() {
        start()
        val status = mapOf(
            "Sleep Powder" to "SLEEP", "Thunder Wave" to "PARALYZE", "Toxic" to "TOXIC", "Poison Powder" to "POISON", "Will-O-Wisp" to "WILL_O_WISP",
            "Swords Dance" to "ATTACK_UP_2", "Rock Polish" to "SPEED_UP_2", "Nasty Plot" to "SPECIAL_ATTACK_UP_2", "Heal Order" to "RESTORE_HP",
            "Rain Dance" to "RAIN_DANCE", "Protect" to "PROTECT", "Growl" to "ATTACK_DOWN", "Leech Seed" to "LEECH_SEED",
        )
        for ((name, e) in status) assertEquals(name, e, fact(name)?.effect)
        val hits = mapOf(
            "Tackle" to "HIT", "Earthquake" to "EARTHQUAKE", "Explosion" to "EXPLOSION", "Misty Explosion" to "EXPLOSION", "Hyper Beam" to "RECHARGE",
            "Giga Impact" to "RECHARGE", "Overheat" to "OVERHEAT", "Leaf Storm" to "OVERHEAT", "Outrage" to "RAMPAGE", "Close Combat" to "SUPERPOWER",
            "Head Smash" to "RECOIL", "Solar Blade" to "SOLAR_BEAM", "Phantom Force" to "SEMI_INVULNERABLE", "Bullet Seed" to "MULTI_HIT",
            "Double Kick" to "DOUBLE_HIT", "Focus Punch" to "FOCUS_PUNCH", "Seismic Toss" to "LEVEL_DAMAGE", "Sonic Boom" to "SONICBOOM",
            "Grass Knot" to "LOW_KICK", "Fissure" to "OHKO", "U-turn" to "HIT", "Meteor Beam" to "RAZOR_WIND",
            "Judgment" to "HIT", "Venoshock" to "HIT", "Sparkling Aria" to "HIT", "Gigaton Hammer" to "RECHARGE", "Triple Kick" to "TRIPLE_KICK",
        )
        for ((name, e) in hits) assertEquals(name, e, fact(name)?.effect)
        fun side(name: String) = fact(name)!!.let { it.side to it.chance }
        assertEquals("BURN_HIT" to 10, side("Flamethrower"))
        assertEquals("PARALYZE_HIT" to 30, side("Body Slam"))
        assertEquals("SPEED_DOWN_HIT" to 100, side("Icy Wind"))
        assertEquals("" to 0, side("Surf"))
        // The recoil's share is only a recoil move's: the same byte is Judgment's and Venoshock's own argument.
        fun recoil(name: String) = ExpansionMoveEffects.effects!![id(name)]?.recoilDiv ?: 0
        assertEquals(listOf(4, 3, 2, 0, 0, 0, 0), listOf("Take Down", "Flare Blitz", "Head Smash", "Judgment", "Venoshock", "Techno Blast", "Burn Up").map(::recoil))
        // What it can't weigh gets no verdict, not a guess.
        for (name in listOf("Trick Room", "Wide Guard", "Gyro Ball", "Last Resort", "Mind Blown", "Synchronoise", "Belch", "Steel Roller",
            "Nature Power", "Glaive Rush", "Burn Up", "Triple Axel", "Population Bomb", "Stored Power")) assertNull(name, fact(name))
    }

    @Test fun `verdicts`() {
        start()
        val fire = mon(listOf("Fire"), 30, 33, 20, "Scratch", "Growl", "Ember", "Metal Claw")
        advise(fire, "Flamethrower").let { assertEquals(Verdict.REPLACE, it.verdict); assertEquals(id("Ember"), it.forget) }
        assertEquals(Verdict.SKIP, advise(fire, "Leer").verdict)
        assertEquals(Verdict.UNSURE, advise(fire, "Trick Room").verdict)
        // A hit it can't weigh too, whatever its power says.
        for (name in listOf("Burn Up", "Glaive Rush", "Last Resort", "Belch")) assertEquals(name, Verdict.UNSURE, advise(fire, name).verdict)
        assertEquals(Verdict.KNOWN, advise(fire, "Ember").verdict)
        assertEquals(Verdict.LEARN, advise(fire.copy(moves = fire.moves.take(3)), "Trick Room").verdict)
        // A move it can't weigh is never the one to forget, nor is an HM.
        val odd = mon(listOf("Fire"), 30, 33, 20, "Trick Room", "Growl", "Cut", "Ember")
        assertTrue(advise(odd, "Flamethrower").forget in listOf(id("Growl"), id("Ember")))
        // The physical / special split: a physical attacker keeps its Fire Punch from a special move.
        val punch = mon(listOf("Fire"), 90, 40, 40, "Fire Punch", "Earthquake", "Rock Slide", "Swords Dance")
        assertEquals(Verdict.SKIP, advise(punch, "Flamethrower").verdict)
        // Steel (its type 9, the old games' ???) counts among the types to hit.
        val normal = mon(listOf("Normal"), 60, 60, 30, "Tackle")
        assertEquals(18, activeTypeNames.values.count { it !in setOf("None", "???", "Mystery", "Stellar", "") })
        assertTrue(MoveAdvisor.attackScore(normal, normal.moves + id("Earthquake")) > MoveAdvisor.attackScore(normal, normal.moves))
    }

    /** Every move it can be asked about, printed for a look; the share left without a verdict stays small. */
    @Test fun `most moves get a verdict`() {
        start()
        val teach = (1..dex.speciesCount).asSequence().flatMap { DexDetails.levelUp(dex, cfg.guideTables, it).orEmpty().map { m -> m.move } }.toSet() +
            ExpansionMachines.moves.values
        val out = File("build/wishes_learn.txt").printWriter()
        val none = teach.filter { it in activeMoveData && ExpansionAdvice.current!!.fact(it) == null }
        teach.sorted().forEach { m -> val i = lookupMove(m); val f = ExpansionAdvice.current!!.fact(m); val s = moveStats(m)
            out.println("${i.name}\t${typeName(i.type)}\t${i.power}\t${s?.accuracy}\t${f?.effect ?: "-"}\t${f?.side.orEmpty()} ${f?.chance ?: ""}") }
        out.close()
        assertTrue("${teach.size} moves, none for ${none.size}: ${none.map { lookupMove(it).name }}", teach.size > 500 && none.size * 4 < teach.size)
        assertTrue("machines without one: ${ExpansionMachines.moves.values.filter { it in none }.map { lookupMove(it).name }}",
            ExpansionMachines.moves.values.count { it in none } <= 3)
    }
}
