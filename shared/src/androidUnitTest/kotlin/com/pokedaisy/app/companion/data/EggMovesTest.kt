package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.save.Gen3Rules
import com.pokedaisy.app.companion.data.save.Gen3SaveFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** The egg and tutor moves ([EggMoves]) out of made-up tables, and out of the player's ROMs (each skips without its ROM). */
class EggMovesTest {
    private fun words(vararg w: Int) = ByteArray(w.size * 2) { (w[it / 2] shr (8 * (it % 2))).toByte() }

    /** A "ROM": a pointer at its start, the table at 0x100. */
    private fun rom(table: ByteArray): (Long, Int) -> ByteArray {
        val b = ByteArray(0x100 + table.size)
        words(0x0100, 0x0800).copyInto(b)
        table.copyInto(b, 0x100)
        return { a, n -> (a - 0x08000000L).toInt().let { o -> if (o !in b.indices) ByteArray(0) else b.copyOfRange(o, minOf(o + n, b.size)) } }
    }

    @Test fun `a table is taken only when it's whole`() {
        val rows = (1..120).flatMap { listOf(20000 + it, it, it + 1, it) }
        val at = listOf(0x08000000L)
        val good = EggMoves.gba(at, rom(words(*(rows + 0xFFFF).toIntArray())))!!
        assertEquals(120, good.size)
        assertEquals(listOf(7, 8), good[7])                                                        // a move listed twice, once
        assertNull(EggMoves.gba(at, rom(words(*rows.toIntArray()))))                               // no end
        assertNull(EggMoves.gba(at, rom(words(*(rows + 5000 + 0xFFFF).toIntArray()))))             // neither a species nor a move
        assertNull(EggMoves.gba(at, rom(words(*(rows.drop(4) + 0xFFFF).toIntArray()))))            // doesn't start with No.1
        assertNull(EggMoves.gba(listOf(0x08000040L), rom(words(*(rows + 0xFFFF).toIntArray()))))   // nothing points there
    }

    private fun load(name: String): RomFileReader? = RomFileReader.load(RETAIL_ROM_DIR + name)

    @Test fun `the original games' - the bundled table is the ROMs' own`() {
        var read = 0
        for (name in listOf("Pokemon - Emerald Version (USA, Europe).gba", "Pokemon - FireRed Version (USA).gba", "Pokemon - Ruby Version (USA, Europe).gba")) {
            val r = load(name) ?: continue
            val t = EggMoves.gba { a, n -> r.readCoreMemory(a, n) }!!
            assertEquals(name, 165, t.size)
            val rules = Gen3Rules.retail(Gen3SaveFormat.EMERALD)
            for ((s, moves) in t) assertTrue("$name $s", rules.eggMoves(s)!!.containsAll(moves))
            // VENUSAUR's are BULBASAUR's; MEWTWO never hatches.
            assertEquals(t[1]!!.toSet(), rules.eggMoves(3))
            assertEquals(emptySet<Int>(), rules.eggMoves(150))
            read++
        }
        assumeTrue(read > 0)
    }

    @Test fun `the original games' tutors, as the save editor's tables have them`() {
        val f = load("Pokemon - FireRed Version (USA).gba")
        val e = load("Pokemon - Emerald Version (USA, Europe).gba")
        assumeTrue(f != null && e != null)
        // BULBASAUR: SWORDS DANCE, BODY SLAM, DOUBLE-EDGE, MIMIC, SUBSTITUTE; VENUSAUR also FRENZY PLANT.
        assertEquals(listOf(14, 34, 38, 102, 164), EggMoves.tutors(1) { a, n -> f!!.readCoreMemory(a, n) })
        assertTrue(338 in EggMoves.tutors(3) { a, n -> f!!.readCoreMemory(a, n) }!!)
        val fr = Gen3Rules.retail(Gen3SaveFormat.FIRERED_LEAFGREEN)
        val em = Gen3Rules.retail(Gen3SaveFormat.EMERALD)
        for (s in (1..251) + (277..411)) {
            assertTrue("FireRed $s", s == 235 || fr.learnable(s, 100).containsAll(EggMoves.tutors(s) { a, n -> f!!.readCoreMemory(a, n) }!!))
            assertTrue("Emerald $s", s == 235 || em.learnable(s, 100).containsAll(EggMoves.tutors(s) { a, n -> e!!.readCoreMemory(a, n) }!!))
        }
        load("Pokemon - Ruby Version (USA, Europe).gba")?.let { r -> assertNull(EggMoves.tutors(1) { a, n -> r.readCoreMemory(a, n) }) }
    }

    @Test fun `Gold and Crystal have their own lists`() {
        val dir = File(RETAIL_ROM_DIR).parentFile!!.walkTopDown().filter { it.extension == "gbc" }.toList()
        val crystal = dir.firstOrNull { it.name == "Pokemon - Crystal Version (USA).gbc" }
        assumeTrue(crystal != null)
        val t = EggMoves.gameBoyColor(crystal!!.readBytes())!!
        assertEquals(listOf(113, 130, 219, 13, 80), t[0])
        assertEquals(emptyList<Int>(), t[2])
        dir.firstOrNull { it.name.startsWith("Pokemon - Gold Version (USA") }?.let {
            assertEquals(listOf(113, 130, 219, 204, 13, 80), EggMoves.gameBoyColor(it.readBytes())!![0]) // CHARM too
        }
    }

    /**
     * Every GBA and Game Boy Color ROM here through the app's own detection: a game whose DEX has egg moves lists ones its own
     * move names know, BULBASAUR's family has some, and the original games all have them.
     */
    @Test fun `every ROM's egg moves are its own`() {
        val files = listOf("gba", "gbc").flatMap { d -> File(File(RETAIL_ROM_DIR).parentFile, d).listFiles().orEmpty().toList() }
            .filter { it.extension.lowercase() in setOf("gba", "gb", "gbc") }.sortedBy { it.name }
        assumeTrue(files.size > 20)
        val before = EmulatorCore.current
        val out = StringBuilder()
        val bad = ArrayList<String>()
        try {
            for (f in files) {
                val whole = f.readBytes()
                val gba = f.extension.lowercase() == "gba"
                EmulatorCore.current = RomFileCore(f.length(), if (gba) EmulatorCore.PLATFORM_GBA else EmulatorCore.PLATFORM_GB) { off, len -> whole.copyOfRange(off.toInt(), off.toInt() + len) }
                DexDetails.romChanged(); PokedexSource.romChanged()
                val (g, t) = TelemetrySampler().also { s -> runCatching { s.sample(InProcessReader) } }.romTables ?: continue
                if (t == null) continue
                PokedexSource.reader = InProcessReader
                Gen1Dex.rom = whole.takeUnless { gba }
                val first = activeSpeciesNames.entries.firstOrNull { it.value.equals("BULBASAUR", true) }?.key
                val all = (1 until t.speciesCount).associateWith { DexDetails.otherMoves(t, g, it) }
                val eggs = all.values.mapNotNull { it.eggs }
                val moves = eggs.flatten()
                val unknown = moves.filter { lookupMove(it).name.let { n -> n.isBlank() || n.startsWith("MOVE ") || n.startsWith("#") || n == "?" } }.toSet()
                val some = all.count { it.value.eggs?.isNotEmpty() == true }
                val starter = first?.let { all[it]?.eggs }
                out.append("${f.name}\t$activeGame\tspecies=${t.speciesCount}\twith=$some\tmax=${moves.maxOrNull()}\tunknown=${unknown.take(5)}\t")
                    .append("tutors=${all.count { it.value.tutors?.isNotEmpty() == true }}\t1=${starter?.map { lookupMove(it).name }}\n")
                if (unknown.isNotEmpty()) bad += "${f.name}: ${unknown.take(5)} aren't its moves"
                if (eggs.isNotEmpty() && some < 100) bad += "${f.name}: only $some species"
                if (starter != null && eggs.isNotEmpty() && starter.isEmpty()) bad += "${f.name}: none for its No.1"
                if (gba && f.name.contains(Regex("(FireRed|LeafGreen|Emerald|Ruby|Sapphire) Version \\(USA")) && some < 300) bad += "${f.name}: $some"
            }
        } finally {
            EmulatorCore.current = before
            activeGame = GameKind.FIRERED
            Gen1Dex.rom = null
            DexDetails.romChanged(); GuideRomSource.romChanged(); PokedexSource.romChanged()
        }
        System.getenv("EGG_MOVES_OUT")?.let { File(it).writeText(out.toString()) }
        assertEquals(emptyList<String>(), bad)
    }
}
