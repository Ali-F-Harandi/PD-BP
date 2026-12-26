package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * LEVEL CAP's two places in getexp ([LevelCap.find]): FireRed rev 1 and Emerald pinned at what was played headless, every
 * FireRed / LeafGreen / Emerald cart must have them, and the CFRU hacks (which run their own getexp) none. Skips a ROM that
 * isn't here.
 */
class LevelCapTest {
    private fun hex(v: Long) = "%08X".format(v)

    @Test
    fun retailFireRedRev1AndEmerald() {
        File(RETAIL_ROM_DIR + "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba").takeIf { it.isFile }?.let { rom ->
            val f = LevelCap.find(rom.toOkioPath())!!
            assertEquals(listOf("08021D0E", "08021FCA"), f.sites.map { hex(it.addr) })
            val w = LevelCap.writes(f, 14)
            assertEquals("642812D1", w[0].expect.hex())
            assertEquals("0E2812D3", w[0].value.hex())
            assertEquals("64284BD0", w[1].expect.hex())
            assertEquals("0E284BD2", w[1].value.hex())
        }
        File(RETAIL_ROM_DIR + "Pokemon - Emerald Version (USA, Europe).gba").takeIf { it.isFile }?.let { rom ->
            assertEquals(listOf("0804A5BE", "0804A88E"), LevelCap.find(rom.toOkioPath())!!.sites.map { hex(it.addr) })
        }
    }

    @Test
    fun hacks() {
        val cases = listOf(
            "Pokemon Emerald Legacy (v1.1.4).gba" to true,   // its case 2 is a `beq`
            "Pokemon Emerald Kaizo (v2.0).gba" to true,
            "Pokemon RiverTeal (2026-12-07).gba" to true,
            "Pokemon Glazed (v9.2.0).gba" to true,
            "Pokemon Ultra Violet (v1.22).gba" to true,
            "Pokemon FireRed Reignited (v2.19.5).gba" to true,
            "Pokemon Let's Go Pikachu.gba" to true,
            // CFRU: the old getexp is there, but the game runs its own.
            "Pokemon Radical Red (v4.1).gba" to false,
            "Pokemon Unbound (v2.1.1.1).gba" to false,
            "Pokemon Unbound (v2.1.1.1) (Spanish v1.25).gba" to false,
            "Pokemon Unbound (v2.1.1.1) (German v2.1.3).gba" to false,
            "Pokemon Unbound (v2.1.1.1) (ZA Megas v1.2).gba" to false,
            "Pokemon Amethyst (v1.4.1).gba" to false,
            "Pokemon Amethyst (v1.4.3).gba" to false,
            "Pokemon GS Chronicles (v2.7.6).gba" to false,
            // Rewrote the first check.
            "Pokemon Gaia (v3.2).gba" to false,
            "Pokemon Lazarus (v2.0).gba" to false,
        )
        for ((name, want) in cases) {
            val rom = File(RETAIL_ROM_DIR + name)
            if (!rom.isFile) continue
            assertEquals(name, want, LevelCap.find(rom.toOkioPath()) != null)
        }
    }

    /** Heart and Soul (gcc): its own challenge cap in getexp, the option's test made a nop and GetCurrentLevelCap's call
     * the cap (played headless: a win past the cap stopped there). */
    @Test
    fun heartAndSoul() {
        val rom = File(RETAIL_ROM_DIR + "Pokemon Heart and Soul (v2.0.6).gba")
        assumeTrue(rom.isFile)
        val f = LevelCap.find(rom.toOkioPath())!!
        assertTrue(f.sites.isEmpty())
        val w = LevelCap.writes(f, 21)
        assertEquals(listOf("080B0094", "080B02AC"), w.map { hex(it.addr) })
        assertEquals("06D0", w[0].expect.hex())
        assertEquals("C046", w[0].value.hex())
        assertEquals("3DF0ECFF", w[1].expect.hex())
        assertEquals("1520C046", w[1].value.hex())
    }

    /** Every FireRed / LeafGreen / Emerald / Ruby / Sapphire cart in the retail ROM dir (-DmultiRomDir=...). */
    @Test
    fun everyRetailBuild() {
        val dir = File(System.getProperty("multiRomDir") ?: RETAIL_ROM_DIR)
        assumeTrue(dir.isDirectory)
        var checked = 0
        for (f in retailRomFiles(dir).filter { listOf("Pirate", "Debug").none { x -> x in it.name } }) {
            val code = f.inputStream().use { ByteArray(0xB0).also { b -> it.read(b) } }.let { String(it, 0xAC, 4) }
            assertNotNull(f.name, LevelCap.find(f.toOkioPath()))
            checked++
        }
        assertTrue("checked $checked", checked >= 40)
    }

    /** The cap for the real saves: the top level of the first boss their guide has ahead (FireRed's and Emerald's). */
    @Test
    fun capFromTheSaves() {
        for ((fixture, rom, cfg, game) in listOf(
            Quad("firered_vanilla", "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", NATIVE_FIRERED_REV1, GameKind.FIRERED),
            Quad("emerald_vanilla", "Pokemon - Emerald Version (USA, Europe).gba", NATIVE_EMERALD_RETAIL, GameKind.EMERALD),
        )) {
            val reader = RomFileReader.load(RETAIL_ROM_DIR + rom) ?: continue
            activeGame = game
            PokedexSource.reader = reader
            val t = cfg.guideTables!!
            val progress = readSaveProgress(FixtureMemoryReader.load(fixture), cfg, t)!!
            val snap = SnapshotView(connected = true, game = game, guideTables = t, progress = progress)
            assertEquals(fixture, true, LevelCap.hasBosses(snap))
            val guide = gameGuide(guideId(game, t))!!
            val boss = guide.bosses.firstOrNull { !it.isDone(progress) }
            val cap = LevelCap.next(snap)
            if (boss == null) { assertNull(fixture, cap); continue }
            fun top(b: Boss) = b.trainers(progress).maxOf { GuideRomSource.party(t, it)!!.maxOf { m -> m.level } }
            // The League is one run (theLeagueIsCappedAsOneRun): from its first boss the cap is the highest one ahead there.
            val run = if (boss.where.startsWith("POKéMON LEAGUE")) {
                guide.bosses.dropWhile { it.isDone(progress) }.takeWhile { it.where == boss.where && !it.isDone(progress) }
            } else listOf(boss)
            val highest = run.maxBy { top(it) }
            assertEquals(fixture, LevelCap.Cap(top(highest), highest.title), cap)
            println("$fixture: cap ${cap!!.level} (${cap.boss})")
        }
    }

    /** A 1.7.0 report (FireRed): with eight badges the cap was Lorelei's, so the team couldn't grow for the champion. The
     * League is one run: its cap is the highest level still ahead there, the champion's. */
    @Test
    fun theLeagueIsCappedAsOneRun() {
        val reader = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba")
        assumeTrue("FireRed rev 1 not here", reader != null)
        activeGame = GameKind.FIRERED
        PokedexSource.reader = reader!!
        val t = NATIVE_FIRERED_REV1.guideTables!!
        val guide = gameGuide(guideId(GameKind.FIRERED, t))!!
        val league = guide.bosses.filter { it.where == "POKéMON LEAGUE" }
        assertEquals(5, league.size)
        fun progress(done: List<Boss>): SaveProgress {
            val flags = ByteArray(0x200)
            for (b in done) flags[b.done / 8] = (flags[b.done / 8].toInt() or (1 shl (b.done % 8))).toByte()
            return SaveProgress(flags, ByteArray(0x400))
        }
        fun top(b: Boss, p: SaveProgress) = b.trainers(p).maxOf { GuideRomSource.party(t, it)!!.maxOf { m -> m.level } }
        val gyms = guide.bosses - league.toSet()
        val eightBadges = progress(gyms)
        val champion = league.last()
        val cap = LevelCap.next(SnapshotView(connected = true, game = GameKind.FIRERED, guideTables = t, progress = eightBadges))
        assertEquals(LevelCap.Cap(league.maxOf { top(it, eightBadges) }, champion.title), cap)
        assertTrue("the champion's team is above Lorelei's", cap!!.level > top(league.first(), eightBadges))
        // Halfway through, the same: what's ahead.
        val half = progress(gyms + league.take(2))
        assertEquals(LevelCap.Cap(league.drop(2).maxOf { top(it, half) }, champion.title),
            LevelCap.next(SnapshotView(connected = true, game = GameKind.FIRERED, guideTables = t, progress = half)))
        // A gym ahead is still capped alone.
        val oneBadge = progress(gyms.take(1))
        assertEquals(LevelCap.Cap(top(gyms[1], oneBadge), gyms[1].title),
            LevelCap.next(SnapshotView(connected = true, game = GameKind.FIRERED, guideTables = t, progress = oneBadge)))
    }

    /** The Game Boy saves: no GBA tables, the teams from the guide's world (Red's and Crystal's first gym ahead). */
    @Test
    fun capFromTheGameBoySaves() {
        for ((fixture, game, progress) in listOf(
            Triple("red", GameKind.RED) { r: MemoryReader -> readGen1Telemetry(r, GEN1_RED).progress },
            Triple("crystal", GameKind.CRYSTAL) { r: MemoryReader -> readGen2Telemetry(r, GEN2_CRYSTAL).progress },
        )) {
            activeGame = game
            val p = progress(FixtureMemoryReader.load(fixture))!!
            val snap = SnapshotView(connected = true, game = game, progress = p)
            assertEquals(fixture, true, LevelCap.hasBosses(snap))
            val guide = gameGuide(guideId(game, null))!!
            val boss = guide.bosses.first { !it.isDone(p) }
            val top = boss.trainers(p).maxOf { guide.world!!.party(it, p)!!.maxOf { m -> m.level } }
            assertEquals(fixture, LevelCap.Cap(top, boss.title), LevelCap.next(snap))
            println("$fixture: cap $top (${boss.title})")
        }
    }

    /** The DS saves: the teams from the guide's world too (Gen4World / Gen5World), the cap native ([LevelCap.dsFind]). */
    @Test
    fun capFromTheDsSaves() {
        for ((fixture, game, progress) in listOf(
            Triple("platinum", GameKind.PLATINUM) { r: MemoryReader -> readGen4Telemetry(r, GEN4_PLATINUM_US).progress },
            Triple("heartgold", GameKind.HEARTGOLD) { r: MemoryReader -> readGen4Telemetry(r, GEN4_HEARTGOLD_US).progress },
            Triple("black2", GameKind.BLACK2) { r: MemoryReader -> readGen5Telemetry(r, GEN5_BLACK2).progress },
        )) {
            activeGame = game
            val p = progress(FixtureMemoryReader.load(fixture))!!
            val snap = SnapshotView(connected = true, game = game, progress = p)
            assertEquals(fixture, true, LevelCap.hasBosses(snap))
            val guide = gameGuide(guideId(game, null))!!
            val boss = guide.bosses.firstOrNull { !it.isDone(p) }
            val top = boss?.trainers(p)?.maxOf { guide.world!!.party(it, p)!!.maxOf { m -> m.level } }
            assertEquals(fixture, top?.takeIf { it < 100 }?.let { LevelCap.Cap(it, boss.title) }, LevelCap.next(snap))
            println("$fixture: cap $top (${boss?.title})")
        }
        assertEquals(true, LevelCap.dsFind("IREO", 0, hack = false)?.ds)
        assertNull(LevelCap.dsFind("IREO", 0, hack = true))
        assertNull(LevelCap.dsFind("IPKF", 0, hack = false))
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    @Test
    fun nothingInAnEmptyRom() {
        assertNull(LevelCap.find(LittleEndianBytes(ByteArray(0x1000))))
    }

    private fun ByteArray.hex() = joinToString("") { "%02X".format(it) }
}
