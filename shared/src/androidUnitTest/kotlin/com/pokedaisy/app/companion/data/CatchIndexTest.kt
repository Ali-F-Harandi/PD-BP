package com.pokedaisy.app.companion.data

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
import java.io.RandomAccessFile

/** The DEX's ALL MY GAMES ([CatchIndex]): each game's file made from its ROM alone, nothing running. */
class CatchIndexTest {
    private val before = EmulatorCore.current

    @After fun reset() {
        EmulatorCore.current = before
        activeGame = GameKind.FIRERED
        NdsArt.names = null
        activeGen2 = GEN2_CRYSTAL
        DexDetails.romChanged(); GuideRomSource.romChanged(); PokedexSource.romChanged()
    }

    private val base = File(RETAIL_ROM_DIR).parentFile

    private fun read(f: File): CatchIndex? {
        val platform = when (f.extension.lowercase()) { "nds" -> EmulatorCore.PLATFORM_NDS; "gba" -> EmulatorCore.PLATFORM_GBA; else -> EmulatorCore.PLATFORM_GB }
        RandomAccessFile(f, "r").use { raf ->
            val whole = if (platform == EmulatorCore.PLATFORM_NDS) null else f.readBytes()
            return CatchIndex.read(RomFileCore(f.length(), platform) { off, len ->
                if (whole != null) whole.copyOfRange(off.toInt(), off.toInt() + len)
                else ByteArray(len).also { raf.seek(off); raf.readFully(it) }
            }, f.toOkioPath().takeIf { platform == EmulatorCore.PLATFORM_NDS })
        }
    }

    private fun rom(folder: String, name: String): CatchIndex {
        val f = File(File(base, folder), name)
        assumeTrue("no $name", f.isFile)
        return read(f).also { assertNotNull(name, it) }!!
    }

    private fun CatchIndex.places(n: Int) = find(n, "", false).flatMap { it.spots }.map { it.place.uppercase() to (it.method ?: it.gift) }

    @Test fun fireRedAndEmerald() {
        val fr = rom("gba", "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba")
        assertEquals(GameKind.FIRERED, fr.game)
        assertFalse(fr.ownPokemon)
        assertTrue(fr.places(25).toString(), "VIRIDIAN FOREST" to WildMethod.GRASS in fr.places(25))
        val em = rom("gba", "Pokemon - Emerald Version (USA, Europe).gba")
        // RALTS: national 280, species 392, ROUTE 102.
        assertTrue(em.places(280).toString(), "ROUTE 102" to WildMethod.GRASS in em.places(280))
        // Not FireRed's any more: the globals moved on with the game.
        assertTrue(em.places(25).none { it.first == "VIRIDIAN FOREST" })
    }

    @Test fun dsAndGameBoy() {
        val pt = rom("nds", "Pokemon - Platinum Version (USA) (Rev 1).nds")
        assertTrue(pt.places(396).toString(), "ROUTE 201" to WildMethod.GRASS in pt.places(396))
    }

    /** What's written reads back the same, and another version's file is left out. */
    @Test fun text() {
        val spot = CatchIndex.Spot("ROUTE 1", WildMethod.GRASS, null, 2, 5, 50, 8)
        val gift = CatchIndex.Spot("@3.43", null, AreaKind.EGG, 0, 0, 0, 0)
        val index = CatchIndex(GameKind.EMERALD, 'D', false, listOf(CatchIndex.Mon(25, false, "A\tB", listOf(spot, gift)), CatchIndex.Mon(25, true, "AB", listOf(spot))))
        val back = CatchIndex.parse(index.text())!!
        assertEquals(index.text(), back.text())
        assertEquals("A B", back.mons[0].name)
        assertEquals('D', back.language)
        assertEquals(listOf(false, true), back.find(25, "", false).map { it.form })
        assertEquals(WildMethod.GRASS, back.mons[0].spots[0].method)
        assertEquals(AreaKind.EGG, back.mons[0].spots[1].gift)
        assertNull(CatchIndex.parse(index.text().replaceFirst(" 1\n", " 0\n")))
        assertNull(CatchIndex.parse("junk"))
    }

    /** The files: one a copy and version, read for one Pokémon at a time, a game with nothing told from one not read. */
    @Test fun files() {
        val dir = java.nio.file.Files.createTempDirectory("catch").toFile().toOkioPath()
        val a = CatchFiles.file(dir, "/roms/a.gba", 10, 20, "1")
        assertFalse(a == CatchFiles.file(dir, "/roms/a.gba", 10, 21, "1") || a == CatchFiles.file(dir, "/roms/a.gba", 10, 20, "2"))
        assertFalse(CatchFiles.looked(a))
        // Three tries that write nothing, then it's given up; a file written clears them.
        assertEquals(listOf(true, true, true, false), List(4) { CatchFiles.begin(a) })
        CatchFiles.prune(dir, setOf(a))
        assertFalse(CatchFiles.begin(a))
        CatchFiles.write(a, null)
        assertTrue(CatchFiles.begin(a))
        assertTrue(CatchFiles.looked(a) && !CatchFiles.read(a))
        assertNull(CatchFiles.find(a, 25, "PIKACHU", false))
        val spot = CatchIndex.Spot("ROUTE 1", WildMethod.GRASS, null, 2, 5, 50, 0)
        CatchFiles.write(a, CatchIndex(GameKind.EMERALD, 'E', false, listOf(CatchIndex.Mon(25, false, "PIKACHU", listOf(spot)), CatchIndex.Mon(26, false, "RAICHU", listOf(spot, spot)))))
        assertTrue(CatchFiles.read(a))
        assertEquals(2, CatchFiles.find(a, 26, "RAICHU", false)!!.single().spots.size)
        assertEquals(emptyList<Any>(), CatchFiles.find(a, 27, "SANDSHREW", false))
        val b = CatchFiles.file(dir, "/roms/b.gba", 1, 1, "1").also { CatchFiles.write(it, null) }
        CatchFiles.prune(dir, setOf(a))
        assertTrue(CatchFiles.looked(a) && !CatchFiles.looked(b))
    }

    /** A game with Pokémon of its own is matched by name, never by number. */
    @Test fun ownPokemonByName() {
        val spot = CatchIndex.Spot("A", WildMethod.SURF, null, 1, 1, 1, 0)
        val own = CatchIndex(GameKind.MARIOMON, 'E', true, listOf(CatchIndex.Mon(1, false, "Someone", listOf(spot)), CatchIndex.Mon(2, false, "PIKACHU", listOf(spot))))
        assertTrue(own.find(1, "BULBASAUR", false).isEmpty())
        assertEquals(listOf(2), own.find(25, "Pikachu", false).map { it.national })
        val usual = CatchIndex(GameKind.EMERALD, 'E', false, listOf(CatchIndex.Mon(1, false, "BULBASAUR", listOf(spot))))
        assertTrue(usual.find(1, "Someone", true).isEmpty())
        assertEquals(1, usual.find(1, "BISASAM", false).size)
    }

    /** Every ROM in the folder: which can be read, how long each takes. */
    @Test fun everyRom() {
        val files = listOf("gba", "gbc", "nds").flatMap { d -> File(base, d).listFiles().orEmpty().filter { it.extension.lowercase() in setOf("gba", "gb", "gbc", "nds") } }.sortedBy { it.name }
        assumeTrue(files.isNotEmpty())
        val out = StringBuilder()
        var ok = 0
        for (f in files) {
            val t0 = System.nanoTime()
            val i = runCatching { read(f) }.onFailure { out.append("THREW $it ") }.getOrNull()
            val ms = (System.nanoTime() - t0) / 1_000_000
            if (i != null) ok++
            // What a game with none lacks: it isn't read at all, or has no wild tables / dex tables.
            val why = if (i != null) "" else TelemetrySampler().also { s -> runCatching { s.sample(InProcessReader) } }.romTables
                .let { r -> if (r == null) "unknown" else "$activeGame wild=${r.first != null || CatchIndex.world() != null} dex=${r.second != null}" }
            val odd = i?.mons.orEmpty().flatMap { it.spots }.count { it.place[0] in "@#" }
            out.append("${f.parentFile.name}/${f.name}\t${i?.game}\t${i?.language}\town=${i?.ownPokemon}\tmons=${i?.mons?.size}\tnameless=$odd\t${(i?.text()?.length ?: 0) / 1024}KB\t$why\t${ms}ms\n")
        }
        System.getenv("CATCH_INDEX_OUT")?.let { File(it).writeText(out.toString()) }
        assertTrue("$ok of ${files.size}", ok * 2 > files.size)
    }
}
