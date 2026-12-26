package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.zip.CRC32
import okio.Path.Companion.toOkioPath

/**
 * NO HMS NEEDED's two places, found in each ROM by their code ([HmFree.locate]): ScrCmd_checkpartymove (rewritten from
 * scripts/hm_free.s) and PartyHasMonWithSurf's `beq`. What they call must be the GetMonData of that build's field-item
 * table (found its own way: port_field_items.py, the decomps). Played headless with mgba_dump's `rompatch` on FireRed rev 1
 * and Emerald. Skips a ROM that isn't here.
 */
class HmFreeTest {
    private val cases = listOf(
        "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba" to true,
        "Pokemon - FireRed Version (USA).gba" to true,
        "Pokemon - LeafGreen Version (USA).gba" to true,
        "Pokemon - Emerald Version (USA, Europe).gba" to true,
        "Pokemon - Ruby Version (USA, Europe) (Rev 1).gba" to true,
        "Pokemon - Sapphire Version (USA, Europe) (Rev 2).gba" to true,
        // Hacks that kept that code.
        "Pokemon Emerald Kaizo (v2.0).gba" to true,
        "Pokemon RiverTeal (2026-12-07).gba" to true,
        "Pokemon Emerald Legacy (v1.1.4).gba" to true,
        "Pokemon Glazed (v9.2.0).gba" to true,
        "Pokemon Unbound (v2.1.1.1).gba" to true,
        "Pokemon Unbound (v2.1.1.1) (Spanish v1.25).gba" to true,
        "Pokemon Unbound (v2.1.1.1) (German v2.1.3).gba" to true,
        "Pokemon Unbound (v2.1.1.1) (ZA Megas v1.2).gba" to true,
        "Pokemon Radical Red (v4.1).gba" to true,
        "Pokemon Ultra Violet (v1.22).gba" to true,
        // Its checkpartymove skips a Nuzlocke run's dead Pokemon: another shape (newerBuilds below).
        "Pokemon FireRed Reignited (v2.19.5).gba" to false,
        // gcc builds: another shape ([HmFree.locateNewer], newerBuilds below).
        "Pokemon Lazarus (v2.0).gba" to false,
        "Pokemon SoulGold (v1.1.4).gba" to false,
        "Pokemon Recharged Emerald (v2.2.8).gba" to false,
        "Pokemon Emerald Rogue (v2.2.1-EX).gba" to false,
        "Pokemon Emerald Rogue (v2.2.1-Vanilla).gba" to false,
        // Celia keeps the command, not Surf's check as agbcc built it (locateNewer finds its own).
        "Pokemon Celia's Stupid Romhack (v1.1.4).gba" to false,
    )

    @Test
    fun findsEachGame() {
        for ((name, want) in cases) {
            val rom = File(RETAIL_ROM_DIR + name)
            if (!rom.isFile) continue
            assertEquals(name, want, HmFree.locate(rom.toOkioPath()) != null)
        }
    }

    @Test
    fun retailFireRedAndEmerald() {
        val fr = File(RETAIL_ROM_DIR + "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba")
        if (fr.isFile) check(fr, check = 0x0806C0BCL, surf = 0x0805C850L, PARTY_ITEMS_FIRERED_REV1, crc = 0x7C34D925L)
        val em = File(RETAIL_ROM_DIR + "Pokemon - Emerald Version (USA, Europe).gba")
        if (em.isFile) check(em, check = 0x0809B3DCL, surf = 0x0808BE00L, PARTY_ITEMS_EMERALD, crc = 0xF28EE489L)
    }

    /** [rom]'s two places, its calls / party, and the rewritten command's bytes as the headless runs had them. */
    private fun check(rom: File, check: Long, surf: Long, party: PartyItemFns, crc: Long) {
        val f = HmFree.locate(rom.toOkioPath())
        assertNotNull(rom.name, f)
        f!!
        assertEquals("%08X".format(check), "%08X".format(f.check))
        assertEquals("%08X".format(surf), "%08X".format(f.surf))
        assertEquals("%08X".format(party.getMonData), "%08X".format(f.getMonData))
        assertEquals("%08X".format(party.party), "%08X".format(f.party))
        val bytes = rom.readBytes()
        val patched = bytes.copyOf()
        f.patch.writes.forEach { w ->
            val at = (w.addr - 0x08000000L).toInt()
            assertTrue(rom.name, w.expect.contentEquals(bytes.copyOfRange(at, at + w.expect.size)))
            w.value.copyInto(patched, at)
        }
        val c = (check - 0x08000000L).toInt()
        assertEquals("%08X".format(crc), "%08X".format(CRC32().apply { update(patched, c, 124) }.value))
        // Surf's `beq` is a `nop` now, nothing else of it changed.
        val s = (surf - 0x08000000L).toInt()
        assertEquals(0xC0, patched[s + 0x1E].toInt() and 0xFF)
        assertEquals(0x46, patched[s + 0x1F].toInt() and 0xFF)
        assertTrue((0 until 0x50).filter { it !in 0x1E..0x1F }.all { patched[s + it] == bytes[s + it] })
    }

    /** Every retail cart in the retail ROM dir (-DmultiRomDir=...): found, calling its build's GetMonData. */
    @Test
    fun everyRetailBuild() {
        val dir = File(System.getProperty("multiRomDir") ?: RETAIL_ROM_DIR)
        assumeTrue(dir.isDirectory)
        var checked = 0
        for (f in retailRomFiles(dir).filter { listOf("Pirate", "Debug").none { x -> x in it.name } }) {
            val h = f.inputStream().use { ByteArray(0xC0).also { b -> it.read(b) } }
            val found = HmFree.locate(f.toOkioPath())
            assertNotNull(f.name, found)
            val party = fieldItemsFor(String(h, 0xAC, 4), h[0xBC].toInt())?.party ?: continue
            assertEquals(f.name, "%08X".format(party.getMonData), "%08X".format(found!!.getMonData))
            assertEquals(f.name, "%08X".format(party.party), "%08X".format(found.party))
            checked++
        }
        assertTrue("checked $checked", checked >= 30)
    }

    @Test
    fun nothingInAnEmptyRom() {
        assertNull(HmFree.locate(LittleEndianBytes(ByteArray(0x10000))))
        assertNull(HmFree.locateNewer(LittleEndianBytes(ByteArray(0x200000))))
    }

    /**
     * Builds [HmFree.locate] doesn't know ([HmFree.locateNewer]): the command's test of MonKnowsMove and
     * PartyHasMonWithSurf's, each a branch changed in place. name -> the two branches and what they become.
     *
     * Played headless (2026-12-02) in every game listed with writes but Homestead (no save): on its save in the running
     * game, the command called with MOVE_CUT (the expansion's since 1.12: FIELD_MOVE_CUT) and PartyHasMonWithSurf
     * called, with and without the two writes - without, the command answered PARTY_SIZE and the Surf check 0; with,
     * slot 0, its species in VAR_0x8004, and the Surf check 1. (Recharged Yellow's save has a Pokémon that knows both:
     * slot 4 and 1 without, slot 0 and 1 with.) Wishes, Too Many Types 2, Monomyth, Dreamstone, RecordKeepers, Modern
     * Emerald, Team Rocket 2026 and Ceruleum also by a script through the game's own script runner.
     */
    @Test
    fun newerBuilds() {
        val cases = listOf(
            "Pokemon Wishes of Tomorrow (v1.2.6).gba" to "081FC390 e5d1>c046 081408E0 06d1>06e0",
            "Pokemon Wishes of Tomorrow (v1.3.2).gba" to "08200874 e5d1>c046 081440D0 06d1>06e0",
            "Pokemon Wishes of Tomorrow (v1.3.0).gba" to "08200568 e5d1>c046 08143DB4 06d1>06e0",
            "Pokemon Homestead (v1.0.1).gba" to "081F15B4 e7d1>c046 08138608 06d1>06e0",
            "Pokemon Too Many Types 2 (v1.5.2).gba" to "081DADB6 edd1>c046 0812F7F8 07d1>07e0",
            "Pokemon Dreamstone Mysteries.gba" to "081E9848 e9d1>c046 08130378 06d1>06e0",
            "Pokemon Emerald Imperium (v1.3.1).gba" to "081FF9F6 e4d1>c046 0813B210 06d1>06e0",
            "Pokemon Emerald Seaglass (v3.0).gba" to "081EE898 e4d1>c046 0812EA84 06d1>06e0",
            "Pokemon Emerald Ex (v1.0.5).gba" to "081DA2BA e4d1>c046 08129908 06d1>06e0",
            "Pokemon Lazarus (v2.0).gba" to "0820A2DA edd1>c046 08137634 06d1>06e0",
            "Pokemon SoulGold (v1.2.1).gba" to "08239BD6 e6d1>c046 0815B468 06d1>06e0",
            "Pokemon Ceruleum (v1.1.1).gba" to "081E112A ebd1>c046 0812D170 06d1>06e0",
            "Pokemon RecordKeepers (v1.2.1).gba" to "081D635A edd1>c046 0813143C 06d1>06e0",
            "Pokemon Modern Emerald (v3.6).gba" to "081D861C e3d1>c046 08110D24 12d1>12e0",
            "Pokemon Team Rocket Edition 2026 (v3.1) (Spanish).gba" to "0819FDC6 efd1>c046 08108388 06d1>06e0",
            // pokefirered rebuilt with gcc, not the expansion.
            "Pokemon Recharged Yellow (v1.9.7).gba" to "081A4BC2 efd1>c046 080F918C 0cd1>0ce0",
            // agbcc builds that changed the command or the Surf check.
            "Pokemon Monomyth (v1.0).gba" to "08092DF0 08d1>c046 0807E8B6 01d0>c046",
            "Pokemon Quetzal (Alpha 9.0) (English).gba" to "080DDE76 09d1>c046 080CB346 01d0>c046",
            "Pokemon FireRed Reignited (v2.19.5).gba" to "08071456 15d1>c046 0805F0C2 01d0>c046",
            "Super Mariomon (v1.5.2 Anniversary).gba" to "080C150E 2fd0>2fe0 080B0C3E 1cd1>1ce0",
            "Pokemon Celia's Stupid Romhack (v1.1.4).gba" to "08078FD6 09d1>c046 0806886C 25d1>25e0",
            // Rules of their own: Generation 3 Evolved asks for the HM in the bag before the party (a second "nobody"
            // answer in the command). The others' two tests aren't found in these shapes. The row stays N/A in all of them.
            // The command jumps to code of the hack's for its PARTY_SIZE; a second place asks about Surf (the party and boxes).
            "Pokemon Clover (v1.3.3).gba" to "0806C0DA 09d1>c046 0805C85A 01d0>c046",
            "Pokemon FireRed & LeafGreen+ (v1.5.1).gba" to "08070AE2 09d1>c046 0805FCDE 01d0>c046",
            "Pokemon Generation 3 Evolved (v1.0.26).gba" to null,
            "Pokemon Generation 3 Evolved (v1.1.6).gba" to null,
            "Pokemon Generation 3 Evolved (v1.1.7).gba" to null,
            "Pokemon Crestfall (v2.1.0).gba" to null,
            "Pokemon Recharged Emerald (v2.2.8).gba" to null,
            "Pokemon Elite Redux (2.65.4.1b).gba" to null,
            "Pokemon Elite Redux (2.65.5.2b).gba" to null,
            "Pokemon Emerald Rogue (v2.2.1-EX).gba" to null,
            "Pokemon Emerald Rogue (v2.2.1-Vanilla).gba" to null,
        )
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        for ((name, want) in cases) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            val f = HmFree.locateNewer(rom.toOkioPath())
            val got = f?.let { "%08X ${hex(it.patch.writes[0].expect)}>${hex(it.patch.writes[0].value)} %08X ${hex(it.patch.writes[1].expect)}>${hex(it.patch.writes[1].value)}".format(it.check, it.surf) }
            assertEquals(name, want, got)
            if (f != null) {
                assertEquals(name, listOf(f.check, f.surf), f.patch.writes.map { it.addr })
                // The option's patch is these two writes (the older finder knows none of these builds).
                assertEquals(name, f.patch.writes.map { it.addr }, HmFree.find(rom.toOkioPath())!!.writes.map { it.addr })
            }
        }
    }

    /**
     * Heart and Soul v2.0.6, by the relaxed reading: its `checkfieldmove` (0x7C: Surf, Rock Climb) also takes a Pokémon
     * that could learn the move while the HM is in the bag, so it tests MonKnowsMove (0x081A660C) and then
     * CanLearnTeachableMove, both also asked about Surf in PartyHasMonWithSurf; the first is taken. Its own
     * `checkpartymove` (0xF6: Cut, Rock Smash, Headbutt, Strength, Waterfall, Dive) has the same test: [HmFree.Newer.more].
     * Played headless: see HmFreeHeartAndSoulTest's note in docs/ROM_FEATURES.md (NO HMS NEEDED).
     */
    @Test
    fun heartAndSoul() {
        val rom = File(RETAIL_ROM_DIR + "Pokemon Heart and Soul (v2.0.6).gba").takeIf { it.isFile } ?: return
        val f = HmFree.locateNewer(rom.toOkioPath())
        assertNotNull(f)
        f!!
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        assertEquals(listOf(0x08293BF0L, 0x082066DCL, 0x081A660CL), listOf(f.table, f.command, f.monKnowsMove))
        assertEquals(1, f.more.size)
        assertEquals(listOf(f.check, f.surf) + f.more, f.patch.writes.map { it.addr })
        assertEquals(f.patch.writes.map { it.addr }, HmFree.find(rom.toOkioPath())!!.writes.map { it.addr })
    }

    /** A 1 MB "ROM" with a script command table, a gcc-shaped command 0x7C, MonKnowsMove and a Surf check. */
    private fun newerRom(secondAnswer: Boolean = false, surfChecks: Int = 1, numberedCall: Boolean = false): ByteArray {
        val rom = ByteArray(0x100000)
        fun put16(at: Int, vararg v: Int) = v.forEachIndexed { i, x -> rom[at + 2 * i] = x.toByte(); rom[at + 2 * i + 1] = (x shr 8).toByte() }
        fun put32(at: Int, v: Long) { for (i in 0..3) rom[at + i] = (v shr (8 * i)).toByte() }
        fun bl(at: Int, to: Int) { val o = (to - (at + 4)) shr 1; put16(at, 0xF000 or (o shr 11 and 0x7FF), 0xF800 or (o and 0x7FF)) }
        val nop = 0x800; val f = 0x2000; val knows = 0x3000; val get = 0x3100
        put16(nop, 0x2000, 0x4770); put16(nop + 4, 0x2000, 0x4770)
        for (k in 0 until 0xE3) put32(0x1000 + 4 * k, 0x08000001L + if (k == 1) nop + 4 else nop)
        put32(0x1000 + 4 * 0x7C, 0x08000001L + f)
        // push {r4, lr}; movs r2, #6; movs r1, #18; movs r0, r4; bl GetMonData; cmp r0, #0; beq out;
        // mov r1, r8; movs r0, r4; bl MonKnowsMove; cmp r0, #1; bne loop; movs r0, #0; pop; bx
        put16(f, 0xB510, 0x2206, 0x2112, 0x1C20); bl(f + 8, get); put16(f + 12, 0x2800, 0xD006)
        put16(f + 16, if (numberedCall) 0x210F else 0x4641, 0x1C20); bl(f + 20, knows); put16(f + 24, 0x2801, 0xD1F4)
        put16(f + 28, if (secondAnswer) 0x2306 else 0x2000, 0x2000, 0xBC10, 0xBC02, 0x4708)
        for (k in 0 until surfChecks) {
            val s = 0x4000 + 0x100 * k
            // push {r4, lr}; movs r1, #57; movs r0, r4; bl MonKnowsMove; cmp r0, #0; bne yes
            put16(s, 0xB510, 0x2139, 0x1C20); bl(s + 6, knows); put16(s + 10, 0x2800, 0xD106)
        }
        return rom
    }

    @Test
    fun aNewerBuildByHand() {
        val f = HmFree.locateNewer(LittleEndianBytes(newerRom()))
        assertNotNull(f)
        f!!
        assertEquals(listOf(0x08001000L, 0x08002000L, 0x08003000L, 0x0800201AL, 0x0800400CL), listOf(f.table, f.command, f.monKnowsMove, f.check, f.surf))
        // "Doesn't know it" was the branch taken in the command (never now), "knows Surf" the one in the Surf check (always now).
        assertEquals(listOf("f4d1>c046", "06d1>06e0"), f.patch.writes.map { w -> w.expect.joinToString("") { "%02x".format(it) } + ">" + w.value.joinToString("") { "%02x".format(it) } })
        // A second way to answer "nobody", two Surf checks, or no call that takes the move from a register: nothing.
        assertNull(HmFree.locateNewer(LittleEndianBytes(newerRom(secondAnswer = true))))
        assertNull(HmFree.locateNewer(LittleEndianBytes(newerRom(surfChecks = 2))))
        assertNull(HmFree.locateNewer(LittleEndianBytes(newerRom(surfChecks = 0))))
        assertNull(HmFree.locateNewer(LittleEndianBytes(newerRom(numberedCall = true))))
    }
}
