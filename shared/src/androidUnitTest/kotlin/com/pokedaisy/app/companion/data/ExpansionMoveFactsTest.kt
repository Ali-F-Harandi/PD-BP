package com.pokedaisy.app.companion.data

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * An expansion game's accuracy, PP and priority read from its gMovesInfo ([ExpansionMoveFacts]), on
 * builds of three engine versions (each skips without its ROM), and the damage range against hits measured in the game.
 */
class ExpansionMoveFactsTest {
    private val prior = activeGame
    private val priorText = emeraldHack

    @After fun restore() {
        activeGame = prior
        emeraldHack = priorText
        MoveSplit.use(null); ExpansionMoveFacts.use(null); ExpansionMoveEffects.use(null)
    }

    private fun start(file: String, kind: GameKind, cfg: NativeConfig, text: MappedExpansionText) {
        val f = File(RETAIL_ROM_DIR + file)
        assumeTrue("no $file", f.isFile)
        val reader = RomFileReader(f.readBytes())
        activeGame = kind
        emeraldHack = text.read(reader, f.length())
        MoveSplit.use(MoveSplit.read(reader, cfg.movesInfoBase, cfg.movesInfoStride, activeMoveData))
        val n = MoveSplit.categories!!.size
        ExpansionMoveFacts.use(ExpansionMoveFacts.read(reader, cfg.movesInfoBase, cfg.movesInfoStride, n))
        ExpansionMoveEffects.use(ExpansionMoveEffects.read(reader, cfg.movesInfoBase, cfg.movesInfoStride, n))
        assertNotNull(file, ExpansionMoveFacts.current)
        // What each move does is MoveTexts' to read, from the same table: AGILITY's raises Speed.
        val texts = Gen3MoveRom.find(
            { at, len -> reader.readCoreMemory(at, len) }, f.length(), activeMoveData, cfg.movesInfoBase, cfg.movesInfoStride,
            { b -> Gen3Text.decode(b).takeIf { Gen3Text.UNKNOWN !in it } }, numbers = false,
        ).texts
        assertTrue("$file: ${texts.size} move texts, AGILITY's: ${texts[97]}", "SPEED" in texts[97].orEmpty().uppercase())
    }

    /** The recoil is Take Down's, Double-Edge's and Head Smash's; Fly's, Sing's, Absorb's and Thunder Wave's arguments aren't one. */
    private fun recoilIsOnlyRecoil() {
        val fx = ExpansionMoveEffects.effects!!
        assertEquals(listOf(4, 3, 2, 0, 0, 0, 0), listOf(36, 38, 457, 19, 47, 71, 86).map { fx[it]?.recoilDiv ?: 0 })
    }

    /** Accuracy, PP and priority. */
    private fun facts(id: Int) = moveStats(id)!!.let { Triple(it.accuracy, it.pp, it.priority) }

    @Test fun `Fire of Sky`() {
        start("Pokemon Fire of Sky (v1.0.3).gba", GameKind.FIRE_OF_SKY, NATIVE_FIRE_OF_SKY, FIRE_OF_SKY_ROM_TEXT)
        assertEquals(Triple(100, 35, 0), facts(33))     // Tackle
        assertEquals(Triple(95, 15, 0), facts(422))     // Thunder Fang, 15 PP on the game's move menu
        assertEquals(Triple(0, 30, 0), facts(97))       // Agility: nothing to miss
        assertEquals(Triple(100, 30, 1), facts(98))     // Quick Attack
        assertEquals(Triple(0, 10, 4), facts(182))      // Protect
        assertNull(moveStats(0))
        recoilIsOnlyRecoil()
    }

    @Test fun `Light and Shadow`() {
        start("Pokemon Light and Shadow (v2.0.4).gba", GameKind.LIGHT_AND_SHADOW, NATIVE_LIGHT_AND_SHADOW, LIGHT_AND_SHADOW_ROM_TEXT)
        assertEquals(Triple(100, 25, 0), facts(33))     // its own PP
        assertEquals(1, facts(98).third)
        // Its recoil shares the byte with every other argument, and SonicBoom's 35 isn't the original games' 20.
        val fx = ExpansionMoveEffects.effects!!
        assertEquals(listOf(4, 3, 2, 0, 0, 0), listOf(36, 38, 457, 19, 91, 474).map { fx[it]?.recoilDiv ?: 0 })
        assertEquals(listOf(35, 40), listOf(49, 82).map { fx[it]?.amount })
    }

    @Test fun `Wild Indigo`() {
        start("Pokemon Wild Indigo (v1.0.2).gba", GameKind.WILD_INDIGO, NATIVE_WILD_INDIGO, WILD_INDIGO_ROM_TEXT)
        assertEquals(Triple(70, 10, 0), facts(87))      // Thunder
        assertEquals(-6, facts(18).third)               // Whirlwind
        recoilIsOnlyRecoil()
    }

    @Test fun `the damage range holds the hits the game deals`() {
        start("Pokemon Fire of Sky (v1.0.3).gba", GameKind.FIRE_OF_SKY, NATIVE_FIRE_OF_SKY, FIRE_OF_SKY_ROM_TEXT)
        // Played headless: a Lv30 Growlithe whose Attack a Lv20 Staravia's Intimidate had cut, Thunder Fang on its 57 HP.
        // Ten plain hits took 38, 40, 42, 44 or 46; the only one past that the game called a critical hit.
        val you = MonView(58, "Growlithe", 30, 94, 94, "", listOf(typeName(11)), null,
            battleStats = listOf(53, 71, 47, 53, 67), statStages = listOf(-1, 0, 0, 0, 0))
        val foe = MonView(397, "Staravia", 20, 57, 57, "", listOf(typeName(1), typeName(3)), null,
            battleStats = listOf(42, 30, 36, 25, 21), statStages = listOf(-1, 0, 0, 0, 0))
        val info = lookupMove(422)
        val use = useDamage(you, foe, MoveView(info.name, typeName(info.type), 15, info.power, vs = listOf(MoveVsFoe("F", "2x", 200)), id = 422))!!
        assertEquals(38L, use.min)
        assertEquals(46L, use.max)
    }
}
