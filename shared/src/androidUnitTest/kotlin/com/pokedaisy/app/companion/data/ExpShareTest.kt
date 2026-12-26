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
 * EXP SHARE's places, found by agbcc's Cmd_getexp ([ExpShare.find]): gSentPokesToOpponent and the two divisions FULL EXP
 * turns into `nop`s. FireRed rev 1 pinned at what was played headless; every FireRed / LeafGreen / Emerald cart must have
 * them. Skips a ROM that isn't here.
 */
class ExpShareTest {
    private fun hex(v: Long) = "%08X".format(v)

    @Test
    fun retailFireRedRev1AndEmerald() {
        File(RETAIL_ROM_DIR + "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba").takeIf { it.isFile }?.let { rom ->
            val f = ExpShare.find(rom.toOkioPath())!!
            assertEquals("02023F4E", hex(f.sentPokes))
            assertEquals(listOf("08021C10", "08021C50"), f.full.map { hex(it.addr) })
            // Each a `bl` (the division), turned into two `nop`s.
            f.full.forEach { assertEquals(0xF0, it.expect[1].toInt() and 0xF8); assertEquals(0xF8, it.expect[3].toInt() and 0xF8) }
        }
        File(RETAIL_ROM_DIR + "Pokemon - Emerald Version (USA, Europe).gba").takeIf { it.isFile }?.let { rom ->
            val f = ExpShare.find(rom.toOkioPath())!!
            assertEquals("020243FE", hex(f.sentPokes))
            assertEquals(listOf("0804A4C0", "0804A500"), f.full.map { hex(it.addr) })
        }
    }

    @Test
    fun hacks() {
        // Glazed: retail Emerald's code edited in place.
        File(RETAIL_ROM_DIR + "Pokemon Glazed (v9.2.0).gba").takeIf { it.isFile }?.let { assertNotNull(ExpShare.find(it.toOkioPath())) }
        // CFRU keeps the old getexp but runs its own (ExpShare.getexp), built with gcc: FireRed's gSentPokesToOpponent
        // through the newer shape, no patch.
        for (name in listOf("Pokemon Radical Red (v4.1).gba", "Pokemon Unbound (v2.1.1.1).gba", "Pokemon Amethyst (v1.4.3).gba",
            "Pokemon GS Chronicles (v2.7.6).gba", "Pokemon Rhythm (v1.6.0).gba")) {
            File(RETAIL_ROM_DIR + name).takeIf { it.isFile }?.let {
                val f = ExpShare.find(it.toOkioPath())
                assertNotNull(name, f)
                assertEquals(name, "02023F4E", hex(f!!.sentPokes))
                assertTrue(name, f.gameDivides)
            }
        }
        // Odyssey and Gaia rewrote getexp another way: none.
        File(RETAIL_ROM_DIR + "Pokemon Odyssey (v4.1.1).gba").takeIf { it.isFile }?.let { assertNull(ExpShare.find(it.toOkioPath())) }
    }

    /**
     * Games built from newer source with gcc ([ExpShare.findNewer]): gSentPokesToOpponent alone, no patch, ON / OFF. Each
     * address is what the ROM's one `[(battler & 2) >> 1]` byte load names; where a `*_battle` fixture exists (a wild battle
     * at its first menu) the lead's bit is set there, and two were played headless, the same wild battle won with and
     * without the party's bits set: Dreamstone Mysteries gave the bench twice the EXP (its own share pays the bench half),
     * Radical Red gave a bench that got none its share.
     */
    @Test
    fun newerEngineHacks() {
        var ran = 0
        for ((name, want, battle) in listOf(
            Triple("Pokemon Wishes of Tomorrow (v1.2.6).gba", "020003FC", "wishes_battle"),
            Triple("Pokemon Wishes of Tomorrow (v1.3.2).gba", "02000400", "wishes_v1_3_2_battle"),
            Triple("Pokemon Wishes of Tomorrow (v1.3.0).gba", "02000400", "wishes_v1_3_0_battle"),
            Triple("Pokemon Generation 3 Evolved (v1.0.26).gba", "020003A8", "gen3_evolved_v1_0_26_battle"),
            Triple("Pokemon Generation 3 Evolved (v1.1.6).gba", "020003B0", "gen3_evolved_v1_1_6_battle"),
            Triple("Pokemon Generation 3 Evolved (v1.1.7).gba", "020003B0", "gen3_evolved_v1_1_7_battle"),
            Triple("Pokemon Lazarus (v2.0).gba", "0200077C", "lazarus_battle"),
            Triple("Pokemon Emerald Imperium (v1.3.1).gba", "02000780", "imperium_battle"),
            Triple("Pokemon SoulGold (v1.2.1).gba", "02001EA0", "soulgold_v121_battle"),
            Triple("Pokemon Emerald Seaglass (v3.0).gba", "02000774", null),
            Triple("Pokemon Emerald Ex (v1.0.5).gba", "02000768", "emerald_ex_battle"),
            Triple("Pokemon Heart and Soul (v2.0.6).gba", "020003FC", null),
            Triple("Pokemon Dreamstone Mysteries.gba", "02000490", "dreamstone_battle"),
            Triple("Pokemon Too Many Types 2 (v1.5.2).gba", "02000478", "tmt2_battle"),
            Triple("Pokemon Recharged Emerald (v2.2.8).gba", "020017D8", null),
            Triple("Pokemon Recharged Yellow (v1.9.7).gba", "020017E0", "recharged_yellow_battle"),
            Triple("Pokemon RecordKeepers (v1.2.1).gba", "020005C0", "recordkeepers_battle"),
            Triple("Pokemon Ceruleum (v1.1.1).gba", "02000428", "ceruleum_battle"),
            Triple("Pokemon Elite Redux (2.65.4.1b).gba", "0201CA2C", "elite_redux_battle"),
            Triple("Pokemon Elite Redux (2.65.5.2b).gba", "0201CA40", "elite_redux_v2655_battle"),
            Triple("Pokemon Homestead (v1.0.1).gba", "02000394", null),
        )) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            val f = ExpShare.find(rom.toOkioPath())
            assertNotNull(name, f)
            assertEquals(name, want, hex(f!!.sentPokes))
            assertTrue(name, f.gameDivides && f.full.isEmpty())
            if (battle != null && battle in FixtureMemoryReader.keys()) {
                val bits = FixtureMemoryReader.load(battle).readCoreMemory(f.sentPokes, 2)
                assertEquals("$name: the lead's bit in $battle", 1, bits[0].toInt() and 1)
                assertEquals("$name: only party bits in $battle", 0, (bits[0].toInt() or bits[1].toInt()) and 0xC0)
            }
            ran++
        }
        assumeTrue("no newer-engine hacks here", ran > 0)
        // Not this shape: retail (agbcc's getexp, with its patch), and the hacks whose EXP routine neither finder knows.
        File(RETAIL_ROM_DIR + "Pokemon - Emerald Version (USA, Europe).gba").takeIf { it.isFile }?.let {
            assertNull(ExpShare.findNewer(FileBytes(it)))
            assertTrue(ExpShare.find(it.toOkioPath())!!.let { f -> !f.gameDivides && f.full.size == 2 })
        }
    }

    /**
     * The builds whose getexp reads the bits another way (found by the code that writes them, [ExpShare.findByWriter]): the
     * address holds the lead's bit in each one's own battle fixture. In each a wild battle was won twice headless with two
     * copies of the lead on the bench: the bench's EXP went from none (Epsilon, Pisces, Celia, Dragonsden, Platinum Emerald) or
     * half (Quetzal, Monomyth, R.O.W.E., Super Mariomon, Clover) to the lead's share. Elysium and Crystal Advance Redux keep
     * retail's getexp with a switch of their own in it, off in their saves: none, then the lead's share.
     */
    @Test
    fun changedGetexpHacks() {
        var ran = 0
        for ((name, want, battle) in listOf(
            Triple("Pokemon Quetzal (Alpha 0.8.4) (English).gba", "0202347E", "quetzal_084_battle"),
            Triple("Pokemon Quetzal (Alpha 9.0) (English).gba", "0202347E", "quetzal_battle"),
            Triple("Pokemon Quetzal (Alpha 9v1) (Spanish).gba", "0202347E", "quetzal_es_v1_battle"),
            Triple("Moemon Quetzal (Alpha 0.8.4 Hotfix) (English).gba", "0202347E", "quetzal_moemon_084_battle"),
            Triple("Pokemon Monomyth (v1.0).gba", "020257D6", "monomyth_battle"),
            Triple("Pokemon Monomyth (v1.2).gba", "020257D6", "monomyth_v1_2_battle"),
            Triple("Pokemon R.O.W.E. (v2.1.9.1 Experimental).gba", "02024FF6", "rowe_battle"),
            Triple("Super Mariomon (v1.3).gba", "02024EEE", "mariomon_v1_3_battle"),
            Triple("Super Mariomon (v1.5.2 Anniversary).gba", "0202500E", "mariomon_v1_5_2_battle"),
            Triple("Pokemon Epsilon Emerald (v1.0.6).gba", "0202504E", "epsilon_emerald_v1_0_6_battle"),
            Triple("Pokemon Pisces (v1.5.4).gba", "02024FF6", "pisces_battle"),
            Triple("Pokemon Celia's Stupid Romhack (v1.1.4).gba", "02023FF2", "celia_battle"),
            Triple("Pokemon Team Rocket Dragonsden Version.gba", "0202503E", "team_rocket_battle"),
            Triple("Pokemon Clover (v1.3.3).gba", "02023F4E", "clover_battle"),
            Triple("Pokemon Elysium (v2.5.0) (Part A).gba", "02023F4E", "elysium_a_battle"),
            Triple("Pokemon Crystal Advance Redux (22-11-25).gba", "02023F4E", "crystal_advance_redux_battle"),
            Triple("Pokemon Platinum Emerald (v0.52.1).gba", "02000218", "platinum_emerald_battle"),
            Triple("Pokemon Platinum Emerald (v0.54.8).gba", "02000228", "platinum_emerald_v0_54_8_battle"),
        )) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            val f = ExpShare.find(rom.toOkioPath())
            assertNotNull(name, f)
            assertEquals(name, want, hex(f!!.sentPokes))
            assertTrue(name, f.gameDivides && f.full.isEmpty())
            assertTrue(name, !ExpShare.sharedByGame(rom.toOkioPath()))
            if (battle in FixtureMemoryReader.keys()) {
                val bits = FixtureMemoryReader.load(battle).readCoreMemory(f.sentPokes, 2)
                assertEquals("$name: the lead's bit in $battle", 1, bits[0].toInt() and 1)
                assertEquals("$name: only party bits in $battle", 0, (bits[0].toInt() or bits[1].toInt()) and 0xC0)
            }
            ran++
        }
        // Runs an EXP routine of its own beside retail's untouched one, never played here: not offered.
        File(RETAIL_ROM_DIR + "Pokemon Hyper Emerald Lost Artifacts (v5.7).gba").takeIf { it.isFile }?.let { assertNull(ExpShare.find(it.toOkioPath())) }
        assumeTrue("none of them here", ran > 0)
    }

    /** The hacks that pay the whole party themselves: nothing to switch, the row says why. */
    @Test
    fun gamesThatShareAlready() {
        var ran = 0
        for ((name, want) in listOf(
            "Pokemon Odyssey (v4.1.1).gba" to true,
            "Pokemon Let's Go Pikachu.gba" to true,
            "Pokemon Let's Go Eevee (Translation Only).gba" to true,
            "Pokemon - FireRed Version (USA).gba" to false, "Pokemon Gaia (v3.2).gba" to false, "Pokemon Radical Red (v4.1).gba" to false,
        )) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            assertEquals(name, want, ExpShare.sharedByGame(rom.toOkioPath()))
            if (want) assertNull(name, ExpShare.find(rom.toOkioPath()))
            ran++
        }
        assumeTrue("none of them here", ran > 0)
    }

    private fun FileBytes(f: File) = LittleEndianBytes(f.readBytes())

    /** A newer-engine find marks only bytes that read as sent-in bits: never zeros (no one sent in yet), never past slot six. */
    @Test
    fun aNewerEngineFindLooksBeforeItWrites() {
        val f = ExpShare.Found(0x02000400L, emptyList(), gameDivides = true)
        fun marked(before: ByteArray): ByteArray {
            val ram = before.copyOf()
            ExpShare.mark(f, 0x3F, { _, n -> ram.copyOf(n) }, { _, b -> b.copyInto(ram); true })
            return ram
        }
        assertEquals(listOf<Byte>(0x3F, 0x3F), marked(byteArrayOf(1, 0)).toList())
        assertEquals(listOf<Byte>(0, 0), marked(byteArrayOf(0, 0)).toList())
        assertEquals(listOf<Byte>(0x41, 0), marked(byteArrayOf(0x41, 0)).toList())
        // The older games' find (with its patch) writes as it always did.
        val old = ExpShare.Found(0x02000400L, listOf(InstantText.Write(0x08000000L, ByteArray(4), ByteArray(4))))
        val ram = byteArrayOf(0, 0)
        ExpShare.mark(old, 0x3F, { _, n -> ram.copyOf(n) }, { _, b -> b.copyInto(ram); true })
        assertEquals(listOf<Byte>(0x3F, 0x3F), ram.toList())
    }

    /** How long the whole-ROM look takes on a 32 MB game (printed; a loose bound so a slow path shows). */
    @Test
    fun theNewerLookIsQuick() {
        val rom = File(RETAIL_ROM_DIR + "Pokemon Wishes of Tomorrow (v1.2.6).gba").takeIf { it.isFile } ?: return
        val t0 = System.nanoTime()
        // Straight from the file, as the app reads it (find's own answer is cached).
        assertNotNull(withRomFile(rom.toOkioPath()) { ExpShare.findNewer(FileLittleEndian(it)) })
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("EXPTIME newer-engine find: $ms ms")
        assertTrue("took $ms ms", ms < 20_000)
    }

    /** Every FireRed / LeafGreen / Emerald / Ruby / Sapphire cart in the retail ROM dir (-DmultiRomDir=...). */
    @Test
    fun everyRetailBuild() {
        val dir = File(System.getProperty("multiRomDir") ?: RETAIL_ROM_DIR)
        assumeTrue(dir.isDirectory)
        var checked = 0
        for (f in retailRomFiles(dir).filter { listOf("Pirate", "Debug").none { x -> x in it.name } }) {
            val code = f.inputStream().use { ByteArray(0xB0).also { b -> it.read(b) } }.let { String(it, 0xAC, 4) }
            assertNotNull(f.name, ExpShare.find(f.toOkioPath()))
            checked++
        }
        assertTrue("checked $checked", checked >= 40)
    }

    @Test
    fun maskLeavesEggsOut() {
        val mon = MonView(species = 25, name = "A", level = 5, hp = 10, maxHp = 10, status = "", types = emptyList(), iconAsset = null)
        assertEquals(0b101101, ExpShare.maskOf(listOf(mon, mon.copy(isEgg = true), mon, mon, mon.copy(isEgg = true), mon)))
        assertNull(ExpShare.find(LittleEndianBytes(ByteArray(0x1000))))
    }
}
