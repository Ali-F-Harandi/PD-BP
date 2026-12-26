package com.pokedaisy.app.companion.data

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The move page's text and numbers ([Gen3MoveRom]) read from the player's own ROMs, one game per place a game keeps
 * them: retail's gMoveDescriptionPointers (FireRed, Emerald, Ruby), the expansion's gMovesInfo records in their
 * versions' layouts (Heart and Soul, Too Many Types 2, SoulGold, Dreamstone Mysteries), CFRU's moved tables (Unbound,
 * Radical Red, Amethyst), Celia's short one, and the Game Boy carts' move tables (Crystal, Yellow). The games' prose
 * isn't copied here: each move gets a text of its own, a few say what they must (EMBER a burn, TAKE DOWN hurting the
 * user). Every test skips when its ROM isn't on this machine.
 */
class MoveTextsRomTest {
    @After fun reset() {
        activeGame = GameKind.FIRERED
        activeGen2 = GEN2_CRYSTAL
        Gen1Dex.rom = null
    }

    /** [config]: the game's, whose gMovesInfo the app passes in (the Poller's [MoveTexts.useMovesInfo]). */
    private fun read(file: String, game: GameKind, config: NativeConfig? = null, share: Double = 0.75, ember: Boolean = true): Gen3MoveRom.Found? {
        val path = if (File(file).isAbsolute) file else RETAIL_ROM_DIR + file
        val f = File(path).takeIf { it.isFile } ?: return null
        val rom = RomFileReader(f.readBytes())
        activeGame = game
        val moves = activeMoveData
        val found = Gen3MoveRom.find(
            { at, n -> rom.readCoreMemory(at, n) }, f.length(), moves, config?.movesInfoBase ?: 0L, config?.movesInfoStride ?: 0,
            { b -> Gen3Text.decode(b).takeIf { Gen3Text.UNKNOWN !in it } },
        )
        val texts = found.texts
        assertTrue("$file: most moves have a text (${texts.size} of ${moves.size})", texts.size >= moves.size * share)
        assertTrue("$file: no stray letters", texts.values.none { Gen3Text.UNKNOWN in it })
        assertTrue("$file: different texts", texts.values.toSet().size > texts.size / 2)
        // EMBER (52) may burn, in every game.
        if (ember) assertTrue("$file: Ember's text", "BURN" in texts[52].orEmpty().uppercase())
        return found
    }

    @Test fun retail() {
        val fr = read(RomFileReader.FIRERED_REV1_PATH, GameKind.FIRERED)
        val em = read(RomFileReader.EMERALD_PATH, GameKind.EMERALD)
        val ruby = read("Pokemon - Ruby Version (USA, Europe) (Rev 1).gba", GameKind.EMERALD)
        val fr0 = read("Pokemon - FireRed Version (USA).gba", GameKind.FIRERED)
        val all = listOfNotNull(fr, em, ruby, fr0)
        assumeTrue("retail ROMs not on this machine", all.isNotEmpty())
        // The same text by id in the games that share their wording (FireRed and LeafGreen reworded Hoenn's): each table
        // read where it is.
        for (a in all) assertEquals(354, a.texts.size)
        for (family in listOf(listOfNotNull(fr, fr0), listOfNotNull(em, ruby))) for (a in family) for (b in family) {
            assertEquals(a.texts[33], b.texts[33])
        }
        // Retail's gBattleMoves agrees with the companion's own table of it.
        // (Emerald differs on one: NATURE POWER, 267, has 95 accuracy there, FireRed's 0.)
        em?.let { assertEquals(95, it.numbers[267]?.accuracy) }
        for (a in listOfNotNull(fr, fr0, em)) for (id in 1..354) {
            if (a === em && id == 267) continue
            val s = vanillaMoveStats[id]
            assertEquals("move $id", MoveNumbers(s.accuracy, s.pp, s.priority), a.numbers[id])
        }
    }

    @Test fun expansionRecords() {
        val found = read("Pokemon Heart and Soul (v2.0.6).gba", GameKind.HEART_AND_SOUL)
        assumeTrue("Heart and Soul v2.0.6 not on this machine", found != null)
        assertEquals(1, found!!.numbers[98]?.priority)
        assertEquals(35, found.numbers[1]?.pp)
    }

    /** Too Many Types 2 (expansion 1.12): its records keep the power in a byte of their own and accuracy one bit up,
     * and its song names make a table of texts that once passed for the descriptions ("MUS-RG-CYCLING"). */
    @Test fun tooManyTypes2() {
        val found = read("Pokemon Too Many Types 2 (v1.5.2).gba", GameKind.TMT2)
        assumeTrue("Too Many Types 2 v1.5.2 not on this machine", found != null)
        assertTrue("Take Down's text: ${found!!.texts[36]}", "USER" in found.texts[36].orEmpty().uppercase())
        assertTrue("no song names", found.texts.values.none { it.startsWith("MUS-") })
        assertEquals(MoveNumbers(100, 35, 0), found.numbers[1])
        assertEquals(85, found.numbers[36]?.accuracy)
        assertEquals(1, found.numbers[98]?.priority)
        assertTrue("Counter goes last", (found.numbers[68]?.priority ?: 0) < 0)
    }

    /** Other builds: SoulGold and Dreamstone Mysteries (gcc, their own records), Celia (FireRed's engine, moved). Each
     * reads its own texts by id where it has any, and never a wrong table's. */
    @Test fun otherHacks() {
        val games = listOf(
            read("Pokemon SoulGold (v1.2.1).gba", GameKind.SOULGOLD),
            read("Pokemon Dreamstone Mysteries.gba", GameKind.DREAMSTONE, NATIVE_DREAMSTONE),  // its header names no table: its config does
        )
        var any = false
        for (found in games.filterNotNull()) {
            any = true
            assertTrue("Take Down's text: ${found.texts[36]}", "USER" in found.texts[36].orEmpty().uppercase())
            assertEquals(MoveNumbers(85, 20, 0), found.numbers[36])
            assertEquals(1, found.numbers[98]?.priority)
        }
        // Celia's texts are jokes, for 627 of its 1189 moves; DOUBLE-EDGE (38) still hurts the user.
        read("Pokemon Celia's Stupid Romhack (v1.1.4).gba", GameKind.CELIA, share = 0.5, ember = false)?.let { found ->
            any = true
            assertTrue("Double-Edge's text: ${found.texts[38]}", "USER" in found.texts[38].orEmpty().uppercase())
        }
        assumeTrue("none of them on this machine", any)
    }

    @Test fun cfru() {
        val found = listOfNotNull(
            read("Pokemon Unbound (v2.1.1.1).gba", GameKind.UNBOUND),
            read("Pokemon Radical Red (v4.1).gba", GameKind.RADICAL_RED),
            read("Pokemon Amethyst (v1.3.0).gba", GameKind.AMETHYST),
        )
        assumeTrue("no CFRU ROM on this machine", found.isNotEmpty())
        for (f in found) {
            assertTrue("past the original moves", f.texts.keys.any { it > 354 })
            // Radical Red's table starts with a move 0 entry: read from it, every move had the text of the one before
            // (TAKE DOWN, 36, said WRAP's). TAKE DOWN hurts the user too, in every game.
            assertTrue("Take Down's text: ${f.texts[36]}", "USER" in f.texts[36].orEmpty().uppercase())
            assertEquals(35, f.numbers[1]?.pp)
        }
    }

    private fun gbc(name: String) = File(RETAIL_ROM_DIR.replace("/gba/", "/gbc/") + name).takeIf { it.isFile }

    /** Crystal's MoveDescriptions by move id, and the cart's move table for accuracy / PP. */
    @Test fun crystal() {
        val f = gbc("Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc")
        assumeTrue("Crystal not on this machine", f != null)
        Gen1Dex.rom = f!!.readBytes()
        activeGame = GameKind.CRYSTAL
        activeGen2 = GEN2_CRYSTAL
        val t = activeGen2.pokedex!!.gen2!!
        val texts = (1..251).mapNotNull { Gen2Dex.moveDescription(t, it) }
        assertEquals(251, texts.size)
        // Crystal repeats a description for moves that do the same (198 different ones in rev 1).
        assertTrue(texts.toSet().size > 180)
        assertTrue("BURN" in Gen2Dex.moveDescription(t, 52)!!.uppercase())
        val numbers = GbMoveRom.find(Gen1Dex.rom!!, activeMoveData, gen2 = true)
        assertEquals(MoveNumbers(100, 35, null), numbers[1])
    }

    /** Yellow has no move text; its move table still gives accuracy / PP. */
    @Test fun yellow() {
        val f = gbc("Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb")
        assumeTrue("Yellow not on this machine", f != null)
        activeGame = GameKind.YELLOW
        val numbers = GbMoveRom.find(f!!.readBytes(), activeMoveData, gen2 = false)
        assertEquals(MoveNumbers(100, 35, null), numbers[1])
        assertTrue(numbers.size >= 160)
    }
}
