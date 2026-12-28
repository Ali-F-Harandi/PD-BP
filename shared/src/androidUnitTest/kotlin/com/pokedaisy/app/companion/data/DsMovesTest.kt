package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.save.SaveEditorHacks
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** The DS games' egg and tutor moves ([DsMoves]): made-up tables, then the player's carts (these skip without the ROMs). */
class DsMovesTest {
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")
    private val hacks = SaveEditorHacks.enabled

    @After fun reset() { SaveEditorHacks.enabled = hacks }

    private fun words(w: List<Int>) = ByteArray(w.size * 2) { (w[it / 2] shr (8 * (it % 2))).toByte() }

    @Test fun `an egg table is taken only when it's whole`() {
        val rows = (1..120).flatMap { listOf(20000 + it, it, it + 1, it) }
        val good = DsMoves.eggWords(words(listOf(20001, 0, 7) + rows + 0xFFFF))!!      // a stray first word before it
        assertEquals(120, good.size)
        assertEquals(listOf(7, 8), good[7])                                            // a move listed twice, once
        assertNull(DsMoves.eggWords(words(rows)))                                      // no end
        assertNull(DsMoves.eggWords(words(rows + 5000 + 0xFFFF)))                      // neither a species nor a move
        assertNull(DsMoves.eggWords(words(rows.take(200) + 0xFFFF)))                   // too few
        assertNull(DsMoves.eggWords(ByteArray(0)))
    }

    private fun cart(name: String) = nds.listFiles().orEmpty().firstOrNull { it.name.startsWith(name) && it.extension == "nds" }
        .also { assumeTrue("no $name", it != null) }!!.toOkioPath()

    // (Move ids: 338 the grass starters', 307 fire's, 308 water's, 434 the dragons'.)
    @Test fun `Platinum teaches, Diamond only the starters and dragons`() {
        val pt = NdsArt.readSaveTables(cart("Pokemon - Platinum Version (USA)"))!!
        val dp = NdsArt.readSaveTables(cart("Pokemon - Diamond Version (USA) (Rev 5)"))!!
        for (g in listOf(pt, dp)) {
            assertTrue(338 in g.learnable(3, 1) && 307 in g.learnable(6, 1) && 308 in g.learnable(9, 1))
            assertFalse(338 in g.learnable(2, 1))
            assertTrue(434 in g.learnable(149, 1) && 434 !in g.learnable(143, 1))
            assertEquals(g.eggMoves(1), g.eggMoves(3))                                 // the family's
            assertEquals(emptySet<Int>(), g.eggMoves(150))
            assertTrue(g.eggMoves(1)!!.isNotEmpty())
        }
        assertTrue(340 in pt.learnable(129, 1) && 340 !in dp.learnable(129, 1))         // Platinum's own table
    }

    @Test fun `HeartGold's and Black 2's tutors`() {
        val hg = NdsArt.readSaveTables(cart("Pokemon - HeartGold Version (USA)"))!!
        assertTrue(29 in hg.learnable(143, 1) && 340 in hg.learnable(129, 1))
        val b2 = NdsArt.readGen5SaveTables(cart("Pokemon - Black Version 2 (USA, Europe)"))!!
        assertTrue(520 in b2.learnable(1, 1) && 402 in b2.learnable(1, 1) && 338 in b2.learnable(3, 1))
        assertTrue(340 in b2.learnable(129, 1))
        val b = NdsArt.readGen5SaveTables(cart("Pokemon - Black Version (USA, Europe)"))!!
        assertTrue(520 in b.learnable(1, 1) && 340 !in b.learnable(129, 1))            // no shard tutors there
        assertEquals(b.eggMoves(1), b2.eggMoves(2))
    }

    /** The DEX's pages, as the app builds them: the lists, a form's, and a list that's empty against one that isn't read. */
    @Test fun `the pages carry both lists`() {
        val dir = kotlin.io.path.createTempDirectory("ds-moves").toFile()
        try {
            for ((name, file) in listOf("Pokemon - Platinum Version (USA)" to "platinum", "Pokemon - Diamond Version (USA) (Rev 5)" to "diamond",
                "Pokemon - HeartGold Version (USA)" to "heartgold", "Pokemon - Black Version 2 (USA, Europe)" to "black2", "Pokemon HG Reloaded" to "reloaded")) {
                val rom = nds.listFiles().orEmpty().firstOrNull { it.name.startsWith(name) && it.extension == "nds" } ?: continue
                val out = File(dir, file)
                assertTrue(name, NdsArt.extractTo(rom.toOkioPath(), out.toOkioPath()))
                val tsv = out.walkTopDown().single { it.extension == "tsv" && it.readText().lines()[0].split('\t').size >= 28 }
                val pages = Gen4Dex.parse(tsv.readLines())
                assertTrue(name, pages.eggs.getValue(1).isNotEmpty())
                assertEquals(name, emptyList<Int>(), pages.eggs[150])                    // none, but read
                assertNotNull(name, pages.tutors[1])
                val rotom = DsForms.idOf(479, 1)
                if (file == "platinum") {
                    assertTrue(338 in pages.tutors.getValue(3) && 338 !in pages.tutors.getValue(1))
                    assertNotNull(pages.tutors[rotom])
                }
                if (file == "diamond") assertEquals(emptyList<Int>(), pages.tutors[1])   // read: its tutors teach it nothing
                println("$file: ${pages.eggs.size} egg lists, ${pages.tutors.size} tutor lists, ${pages.tutors[rotom]?.size} for a form")
            }
        } finally { dir.deleteRecursively() }
    }

    /** Every DS cart here: both lists are read, name real moves, and a family has its first stage's. */
    @Test fun `every cart's own lists`() {
        SaveEditorHacks.enabled = true
        val carts = nds.listFiles().orEmpty().filter { it.extension == "nds" }.sortedBy { it.name }
        assumeTrue(carts.size > 10)
        val out = StringBuilder()
        var read = 0
        for (f in carts) {
            val path = f.toOkioPath()
            val g4 = NdsArt.readSaveTables(path)
            val g5 = if (g4 == null) NdsArt.readGen5SaveTables(path) else null
            if (g4 == null && g5 == null) { out.append("-- ${f.name}\n"); continue }
            val eggs = (1..151).map { s -> if (g4 != null) g4.eggMoves(s) else g5!!.eggMoves(s) }
            assertNotNull("${f.name}: no egg moves", eggs[0])
            for ((i, e) in eggs.withIndex()) for (m in e!!) assertNotNull("${f.name} ${i + 1}: move $m", if (g4 != null) g4.moveName(m) else g5!!.moveName(m))
            assertTrue(f.name, eggs.count { it!!.isNotEmpty() } > 100)
            assertEquals(f.name, eggs[0], eggs[2])
            val tutors = (g4?.learnable(129, 1) ?: g5!!.learnable(129, 1)).size
            out.append("${f.name}: ${eggs[0]!!.size} for No.1, $tutors for No.129\n")
            // For the C copy (3ds/core/pd_ds_moves.c, `make -C 3ds test-ds-moves DS_MOVES=<folder>`): every species' egg moves and all it can learn.
            System.getenv("DS_MOVES_OUT")?.let { dir ->
                val rows = (1..if (g5 != null) 649 else 493).joinToString("\n") { s ->
                    val egg = if (g4 != null) g4.eggMoves(s) else g5!!.eggMoves(s)
                    val learn = if (g4 != null) g4.learnable(s, 50) else g5!!.learnable(s, 50)
                    "$s ${egg!!.sorted().joinToString(",").ifEmpty { "-" }} ${learn.sorted().joinToString(",").ifEmpty { "-" }}"
                }
                File(dir, f.name + ".txt").writeText("$f\n${g4?.family ?: g5!!.family}\n$rows\n")
            }
            read++
        }
        println(out)
        assertTrue(read > 10)
    }
}
