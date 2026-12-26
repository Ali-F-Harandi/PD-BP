package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * REUSABLE TMS' sites, found in each ROM by their code ([ReusableTms.find]): the TM-number compare, the `bhi` the
 * patch turns into a `b` and the call to the game's RemoveBagItem - which must be the RemoveBagItem FieldItems has for
 * that build (found its own way: port_field_items.py, the decomps). Played headless with mgba_dump's `rompatch`
 * (docs/ROM_FEATURES.md, note 15). Skips a ROM that isn't here.
 */
class ReusableTmsTest {
    private val cases = listOf(
        "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba" to 3,
        "Pokemon - FireRed Version (USA).gba" to 3,
        "Pokemon - LeafGreen Version (USA).gba" to 3,
        "Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba" to 3,
        "Pokemon - Emerald Version (USA, Europe).gba" to 1,
        "Pokemon - Ruby Version (USA, Europe) (Rev 1).gba" to 1,
        "Pokemon - Sapphire Version (USA, Europe) (Rev 2).gba" to 1,
        // Hacks that kept that code.
        "Pokemon Emerald Kaizo (v2.0).gba" to 1,
        "Pokemon Emerald Legacy (v1.1.4).gba" to 1,
        "Pokemon Orange Islands (Beta 5.7).gba" to 3,
        "Pokemon FireRed Rocket Edition.gba" to 3,
        "Pokemon FireRed Reignited (v2.19.5).gba" to 3,
        "Pokemon Ultra Violet (v1.22).gba" to 3,
        "Pokemon Celia's Stupid Romhack (v1.1.4).gba" to 3,
        "Pokemon Royal Sapphire (v1.7).gba" to 1,
        "Pokemon Light Platinum (Light Platinum+).gba" to 1,
        // Their TMs stay by themselves ([hacksThatKeepTheirTms]).
        "Pokemon Ash Gray (v4.5.3).gba" to 0,
        // RiverTeal lowered the compare under the TMs itself: nothing to patch, the row ON, greyed ([riverTealsTmsAreItsOwn]).
        "Pokemon RiverTeal (2026-12-07).gba" to 0,
        "Pokemon Let's Go Pikachu.gba" to 0,
        // Two of FireRed's three edited so TMs stay, the one for a free move slot left: that one's the site.
        "Pokemon Ghost Grey (v1.0.4).gba" to 1,
        "Pokemon Elysium (v2.5.0) (Part A).gba" to 1,
        "Pokemon Elysium (v2.5.0) (Part B).gba" to 1,
        // Their own TM code: Radical Red / Unbound / SoulGold's TMs never run out ([ReusableTms.BUILT_IN]).
        "Pokemon Radical Red (v4.1).gba" to 0,
        "Pokemon Unbound (v2.1.1.1).gba" to 0,
        "Pokemon Unbound (v2.1.1.1) (Spanish v1.25).gba" to 0,
        "Pokemon Unbound (v2.1.1.1) (German v2.1.3).gba" to 0,
        "Pokemon Unbound (v2.1.1.1) (ZA Megas v1.2).gba" to 0,
        "Pokemon SoulGold (v1.1.4).gba" to 0,
        "Pokemon SoulGold (v1.2) (Alt 2).gba" to 0,
        "Pokemon SoulGold (v1.2.1).gba" to 0,
        "Pokemon Glazed (v9.2.0).gba" to 0,
        "Pokemon Lazarus (v2.0).gba" to 0,
    )

    @Test
    fun findsEachGamesSites() {
        for ((name, want) in cases) {
            val rom = File(RETAIL_ROM_DIR + name)
            if (!rom.isFile) continue
            val sites = ReusableTms.find(rom.toOkioPath())
            assertEquals(name, want, sites.size)
            sites.forEach { assertEquals(name, 0x03, it.expect[ReusableTms.BRANCH.toInt()].toInt()) }
        }
    }

    @Test
    fun sitesCallTheBuildsRemoveBagItem() {
        val rom = File(RETAIL_ROM_DIR + "Pokemon Emerald Legacy (v1.1.4).gba")
        if (rom.isFile) assertEquals("%08X".format(FIELD_ITEMS_EMERALD_LEGACY.removeBagItem), "%08X".format(ReusableTms.find(rom.toOkioPath()).single().calls))
    }

    /** Every retail cart in the retail ROM dir (-DmultiRomDir=...): as many sites as its engine
     * has, each calling the RemoveBagItem of that build's field-item table. */
    @Test
    fun everyRetailBuild() {
        val dir = File(System.getProperty("multiRomDir") ?: RETAIL_ROM_DIR)
        assumeTrue(dir.isDirectory)
        var checked = 0
        for (f in retailRomFiles(dir).filter { listOf("Pirate", "Debug").none { x -> x in it.name } }) {
            val h = f.inputStream().use { ByteArray(0xC0).also { b -> it.read(b) } }
            val code = String(h, 0xAC, 4)
            val sites = ReusableTms.find(f.toOkioPath())
            assertEquals(f.name, ReusableTms.expectedSites(code), sites.size)
            assertFalse(f.name, ReusableTms.alreadyReusable(f.toOkioPath()))
            val remove = fieldItemsFor(code, h[0xBC].toInt())?.removeBagItem ?: continue
            sites.forEach { assertEquals(f.name, "%08X".format(remove), "%08X".format(it.calls)) }
            checked++
        }
        assertTrue("checked $checked", checked >= 30)
    }

    @Test
    fun alwaysSkipLandsWhereTheBhiDid() {
        // bhi +3 (D803) and b +3 (E003): both to the instruction after the call.
        assertTrue(ReusableTms.ALWAYS_SKIP.contentEquals(byteArrayOf(0x03, 0xE0.toByte())))
        assertEquals(3, ReusableTms.expectedSites("BPRF"))
        assertEquals(1, ReusableTms.expectedSites("AXPJ"))
        assertEquals(0, ReusableTms.expectedSites("CGB0"))
    }

    /** The hacks that edited retail's own spots so no TM runs out ([ReusableTms.keptInPlace]): nothing to patch, the row
     * says so. The retail carts and the hacks that kept the code don't. */
    @Test
    fun hacksThatKeepTheirTms() {
        val keeps = listOf("Ash Gray (v4.5.3)", "Ash Gray Fork Bug Fix (v1.0)", "Let's Go Pikachu", "Let's Go Eevee (Translation Only)",
            "Glazed (v9.2.0)", "Crystal Advance Redux (22-11-25)", "Clover (v1.3.3)", "Gaia (v3.2)", "Odyssey (v4.1.1)",
            "Amethyst (v1.3.0)", "Amethyst (v1.4.3)", "Azoth (Beta 33) (English)", "GS Chronicles (v2.7.6)", "Oops All Eevees (v1.3.2)",
            "Radical Red (v4.1)", "Unbound (v2.1.1.1)", "Rhythm (v1.4.0)", "Rhythm (v1.7.1)", "Super Dark Worship (v2.0.3) (English)",
            "Sword and Shield Ultimate Plus (v1.2.1.2) (Casual and Performance Patch)", "Hyper Emerald Lost Artifacts (v5.7)")
        val spends = listOf(" - FireRed Version (USA)", " - Emerald Version (USA, Europe)", " Emerald Kaizo (v2.0)", " Orange Islands (Beta 5.7)",
            " Elysium (v2.5.0) (Part A)")
        var seen = 0
        for ((names, want) in listOf(keeps.map { " $it" } to true, spends to false)) for (name in names) {
            val rom = File(RETAIL_ROM_DIR + "Pokemon$name.gba").takeIf { it.isFile } ?: continue
            seen++
            assertEquals(name, want, ReusableTms.alreadyReusable(rom.toOkioPath()))
            assertEquals(name, want, ReusableTms.find(rom.toOkioPath()).isEmpty())
        }
        println("TMs kept: $seen ROMs")
    }

    /**
     * The hacks on pokeemerald-expansion keep the rule as data ([ReusableTms.readNewer]): a byte in each TM's item
     * record. Those whose TMs are used up get a site a TM (its byte -> the HMs'); those built with reusable TMs get none
     * and say so. Played headless in Wishes of Tomorrow (2026-12-02: a TM taught with and without the bytes changed - it
     * left the bag without, stayed and could be used again with; docs/ROM_FEATURES.md, note 15).
     */
    @Test
    fun newerEngineHacks() {
        // name -> a TM's byte and the HMs', or null = built with reusable TMs.
        val cases = listOf(
            "Pokemon Wishes of Tomorrow (v1.2.6).gba" to (0x10 to 0x11),
            // 1.3.x: its TMs carry the HMs' byte already (built reusable).
            "Pokemon Wishes of Tomorrow (v1.3.2).gba" to null,
            "Pokemon Wishes of Tomorrow (v1.3.0).gba" to null,
            "Pokemon Homestead (v1.0.1).gba" to (0x10 to 0x11),
            "Pokemon Light and Shadow (v2.0.4).gba" to (0x10 to 0x11),   // its own 41 named after their moves
            "Pokemon Emerald Ex (v1.0.5).gba" to (0x00 to 0x01),
            "Pokemon Heart and Soul (v2.0.6).gba" to (0x18 to 0x19),
            "Pokemon Heart and Soul Legends (M9.16).gba" to (0x18 to 0x19),
            "Pokemon Emerald Seaglass (v3.0).gba" to (0x00 to 0x01),
            "Pokemon Lazarus (v2.0).gba" to null,
            "Pokemon Emerald Imperium (v1.3.1).gba" to null,
            "Pokemon Too Many Types 2 (v1.5.2).gba" to null,
            "Pokemon Generation 3 Evolved (v1.0.26).gba" to null,
            "Pokemon Generation 3 Evolved (v1.1.6).gba" to null,
            "Pokemon Generation 3 Evolved (v1.1.7).gba" to null,
            "Pokemon Ceruleum (v1.1.1).gba" to null,
            "Pokemon Crestfall (v2.1.0).gba" to null,
            "Pokemon SoulGold (v1.2.1).gba" to null,
            "Pokemon Team Rocket Edition 2026 (v3.1) (Spanish).gba" to null,
            // agbcc's three FireRed sites, their RemoveBagItem calls made nops by the hack itself (keptInPlace).
            "Pokemon Phoenix Red (v2.0).gba" to null,
        )
        for ((name, want) in cases) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            val sites = ReusableTms.find(rom.toOkioPath())
            assertEquals(name, want == null, ReusableTms.alreadyReusable(rom.toOkioPath()))
            if (want == null) { assertEquals(name, 0, sites.size); continue }
            assertEquals(name, 100, sites.size)
            for (site in sites) {
                assertEquals(name, listOf(want.first), site.expect.map { it.toInt() and 0xFF })
                assertEquals(name, listOf(want.second), site.value.map { it.toInt() and 0xFF })
                assertEquals(name, site.at, site.branch)
                assertEquals(name, 0L, site.calls)
            }
            // One byte in each of a hundred records, a record apart.
            assertEquals(name, 1, sites.zipWithNext { a, b -> b.at - a.at }.distinct().size)
        }
    }

    /** A newer-engine ROM made by hand: pointer names, [tm] / [hm] as the TMs' and HMs' importance byte. */
    private fun newerRom(tm: Int, hm: Int, version: Int = 15, tmWord: String = "TM", someTm: Int = tm, named: IntRange = IntRange.EMPTY): ByteArray {
        val stride = 44
        val count = 320
        val items = 0x1000
        val names = 0x8000
        val rom = ByteArray(0x10000)
        fun put32(at: Int, v: Long) { for (i in 0..3) rom[at + i] = (v shr (8 * i)).toByte() }
        fun text(t: String) = t.map { c ->
            when (c) { in 'A'..'Z' -> 0xBB + (c - 'A'); in 'a'..'z' -> 0xD5 + (c - 'a'); in '0'..'9' -> 0xA1 + (c - '0'); else -> 0 }.toByte()
        }.toByteArray() + 0xFF.toByte()
        "BPEE".encodeToByteArray().copyInto(rom, 0xAC)
        "RHHEXP".encodeToByteArray().copyInto(rom, 0x200)
        rom[0x206] = 1; rom[0x207] = version.toByte(); rom[0x208] = 2
        rom[0x200 + 20] = (count and 0xFF).toByte(); rom[0x200 + 21] = (count shr 8).toByte()
        put32(0x1C8, 0x08000000L + items)
        var next = names
        fun item(k: Int, name: String, use: Long, importance: Int) {
            val at = items + k * stride
            text(name).copyInto(rom, next)
            put32(at + 8, use); put32(at + 0x14, 0x08000000L + next)
            rom[at + 0x1E] = importance.toByte(); rom[at + 0x20] = 1
            next += 16
        }
        for (k in 0 until count) item(k, "Thing", 0, 0)
        listOf("Poke Ball", "Great Ball", "Ultra Ball", "Master Ball").forEachIndexed { i, n -> item(1 + i, n, 0x08000401L, 0x08) }
        for (n in 1..50) item(100 + n, if (n in named) "Swift" else "$tmWord${n.toString().padStart(2, '0')}", 0x08000501L, if (n % 7 == 0) someTm else tm)
        for (n in 1..8) item(200 + n, "HM0$n", if (n == 2) 0x08000601L else 0x08000501L, hm)
        return rom
    }

    @Test
    fun aNewerEngineRomByHand() {
        // TMs used up: a site each, on the byte alone.
        val used = ReusableTms.readNewer(LittleEndianBytes(newerRom(tm = 0x10, hm = 0x11)))
        assertFalse(used.builtIn)
        assertEquals((1..50).map { 0x08000000L + 0x1000 + (100 + it) * 44 + 0x1E }, used.sites.map { it.at })
        assertTrue(used.sites.all { it.expect.single() == 0x10.toByte() && it.value.single() == 0x11.toByte() })
        assertEquals(used.sites.map { it.at }, ReusableTms.find(LittleEndianBytes(newerRom(tm = 0x10, hm = 0x11))).map { it.at })
        // Another language's word for them reads the same.
        assertEquals(50, ReusableTms.readNewer(LittleEndianBytes(newerRom(tm = 0x10, hm = 0x11, tmWord = "MT"))).sites.size)
        // TMs named after their moves (Light and Shadow) are found by the routine they share with the others.
        assertEquals(used.sites.map { it.at }, ReusableTms.readNewer(LittleEndianBytes(newerRom(tm = 0x10, hm = 0x11, named = 1..30))).sites.map { it.at })
        // Built with reusable TMs: nothing to change, and it says so.
        val built = ReusableTms.readNewer(LittleEndianBytes(newerRom(tm = 0x11, hm = 0x11)))
        assertTrue(built.builtIn && built.sites.isEmpty())
        // Some TMs already stay: only the others are sites.
        val mixed = ReusableTms.readNewer(LittleEndianBytes(newerRom(tm = 0x10, hm = 0x11, someTm = 0x11)))
        assertEquals(43, mixed.sites.size)
        // TMs that differ from the HMs by more than the bit, and an engine too old for the rule: left alone.
        for (rom in listOf(newerRom(tm = 0x20, hm = 0x11), newerRom(tm = 0x10, hm = 0x12), newerRom(tm = 0x10, hm = 0x11, version = 5))) {
            val none = ReusableTms.readNewer(LittleEndianBytes(rom))
            assertTrue(none.sites.isEmpty() && !none.builtIn)
        }
        // No engine block: not looked at.
        val plain = newerRom(tm = 0x10, hm = 0x11).also { "XXXXXX".encodeToByteArray().copyInto(it, 0x200) }
        assertTrue(ReusableTms.find(LittleEndianBytes(plain)).isEmpty())
    }

    @Test
    fun riverTealsTmsAreItsOwn() {
        // Emerald's one site with `movs r0, #0x90` for `#0xA9`: every TM (289 on) takes the `bhi` past RemoveBagItem.
        val rom = File(RETAIL_ROM_DIR + "Pokemon RiverTeal (2026-12-07).gba")
        assumeTrue(rom.isFile)
        assertTrue(ReusableTms.alreadyReusable(rom.toOkioPath()))
        assertFalse(ReusableTms.alreadyReusable(File(RETAIL_ROM_DIR + "Pokemon - Emerald Version (USA, Europe).gba").toOkioPath()))
    }
}
