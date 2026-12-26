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
 * The POKéMON CENTER's specials, found in each ROM's gSpecials by their code ([PokemonCenter.find]). FireRed rev 1 and
 * Emerald pinned at what was played headless (heal, rename, forget, the relearner from right after a loaded save); every
 * retail cart must have all four. Skips a ROM that isn't here.
 */
class PokemonCenterTest {
    private fun hex(v: Long?) = v?.let { "%08X".format(it) }

    @Test
    fun retailFireRedRev1() {
        val rom = File(RETAIL_ROM_DIR + "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba")
        if (!rom.isFile) return
        val c = PokemonCenter.find(rom.toOkioPath())!!
        assertEquals("0815FDD8", hex(c.specials))
        assertEquals(0, c.heal)
        assertEquals(158, c.nickname)
        assertEquals(221, c.forget)
        assertEquals(224, c.relearn?.index)
        assertEquals("080E47A1", hex(c.relearn?.init))
        assertEquals("03005020", hex(c.relearn?.fieldCallback))
        assertEquals("0807DD39", hex(c.relearn?.continueScript))
        assertEquals("020370C0", hex(c.var8004))
        assertEquals("020370D0", hex(c.varResult))
        assertEquals("080CC1B4", hex(c.otIdNotPlayers))
        assertEquals("080F6F14", hex(c.windowFrame))
        assertEquals(256 to 270, c.healSong to c.forgetSong)
        // The PC's table is the same gSpecials.
        assertEquals(hex(PC_FIRERED_REV1.specials), hex(c.specials))
    }

    @Test
    fun retailEmerald() {
        val rom = File(RETAIL_ROM_DIR + "Pokemon - Emerald Version (USA, Europe).gba")
        if (!rom.isFile) return
        val c = PokemonCenter.find(rom.toOkioPath())!!
        assertEquals(hex(PC_EMERALD.specials), hex(c.specials))
        assertEquals(161, c.nickname)
        assertEquals(224, c.forget)
        assertEquals(227, c.relearn?.index)
        assertEquals("081606A1", hex(c.relearn?.init))
        assertEquals("03005DAC", hex(c.relearn?.fieldCallback))
        assertEquals("080AF169", hex(c.relearn?.continueScript))
        assertEquals("020375E0", hex(c.var8004))
        assertNull(c.windowFrame)   // no recap in Emerald: the relearner's palette is always there
        assertEquals(368 to 378, c.healSong to c.forgetSong)
    }

    @Test
    fun hacks() {
        // CFRU rewrote ChangePokemonNickname: the rest stays.
        File(RETAIL_ROM_DIR + "Pokemon Unbound (v2.1.1.1).gba").takeIf { it.isFile }?.let { rom ->
            val c = PokemonCenter.find(rom.toOkioPath())
            assertNotNull(c)
            assertNull(c!!.nickname)
            assertNotNull(c.forget)
        }
        // Gaia has even addresses among its specials: walked past, retail's own found where FireRed has them.
        File(RETAIL_ROM_DIR + "Pokemon Gaia (v3.2).gba").takeIf { it.isFile }?.let { rom ->
            val c = PokemonCenter.find(rom.toOkioPath())
            assertNotNull(c)
            assertEquals("0815FD60", hex(c!!.specials))
            assertEquals(158, c.nickname)
            assertEquals(221, c.forget)
        }
        // A gcc pokeemerald-expansion build nobody has checked stays unmapped (only GCC_PROVEN's builds get a gcc result).
        File(RETAIL_ROM_DIR + "Pokemon Lazarus (v2.0).gba").takeIf { it.isFile }?.let { rom ->
            assertNull(PokemonCenter.find(rom.toOkioPath()))
        }
        File(RETAIL_ROM_DIR + "Pokemon Wishes of Tomorrow (v1.2.6).gba").takeIf { it.isFile }?.let { rom ->
            assertNull(PokemonCenter.find(rom.toOkioPath()))
        }
    }

    @Test
    fun gccExpansionHeartAndSoulV206() {
        val rom = File(RETAIL_ROM_DIR + "Pokemon Heart and Soul (v2.0.6).gba").takeIf { it.isFile } ?: return
        val c = PokemonCenter.find(rom.toOkioPath())!!
        assertEquals("08294028", hex(c.specials))
        assertEquals(0, c.heal)
        assertEquals(161, c.nickname)
        assertEquals(224, c.forget)
        assertEquals(227, c.relearn?.index)
        assertEquals("0818C3B9", hex(c.relearn?.init))
        assertEquals("03006058", hex(c.relearn?.fieldCallback))
        assertEquals("08145035", hex(c.relearn?.continueScript))
        assertEquals("08238E4C", hex(c.otIdNotPlayers))
        assertEquals("0200177A", hex(c.var8004))
        assertEquals("0200176A", hex(c.varResult))
        assertNull(c.windowFrame)
        assertEquals(368 to 378, c.healSong to c.forgetSong)
    }

    @Test
    fun gccExpansionSyntheticRom() {
        val rom = ByteArray(0x4000)
        "BPEE".toByteArray().copyInto(rom, 0xAC)
        fun put16(at: Int, v: Int) { rom[at] = v.toByte(); rom[at + 1] = (v shr 8).toByte() }
        fun put32(at: Int, v: Long) { for (i in 0..3) rom[at + i] = (v shr (8 * i)).toByte() }
        fun ldrPc(at: Int, reg: Int, pool: Int) = put16(at, 0x4800 or (reg shl 8) or ((pool - ((at + 4) and 3.inv())) shr 2))
        fun putBl(at: Int, tgt: Int) {
            val d = (tgt - (at + 4)) shr 1
            put16(at, 0xF000 or ((d shr 11) and 0x7FF))
            put16(at + 2, 0xF800 or (d and 0x7FF))
        }

        val var8004 = 0x0200177AL
        val var8005 = 0x02001778L // gcc places vars in arbitrary order!
        val varResult = 0x0200176AL
        val party = 0x02034764L
        val partyCount = 0x020342A4L
        val paletteFade = 0x020339DCL
        val saveBlock2Ptr = 0x030041D4L
        val fieldCb = 0x03006058L
        val initLearnMove = 0x08003501L
        val continueScript = 0x08003601L
        val dummyFn = 0x08003F01L

        // Dummy helper at 0x3F00
        put16(0x3F00, 0x4770)

        // HealPlayerParty at 0x1000
        val heal = 0x1000
        put16(heal + 0x00, 0xB5F0)
        ldrPc(heal + 0x02, 6, heal + 0x20) // partyCount
        ldrPc(heal + 0x04, 5, heal + 0x24) // party
        putBl(heal + 0x06, 0x3F00)
        put16(heal + 0x0A, 0x3564)         // adds r5, #0x64
        put16(heal + 0x18, 0x4700)
        put32(heal + 0x20, partyCount)
        put32(heal + 0x24, party)

        // GetSelectedBoxMonFromPcOrParty at 0x1100
        val boxmonHelper = 0x1100
        ldrPc(boxmonHelper + 0x00, 3, boxmonHelper + 0x20) // var8004
        put16(boxmonHelper + 0x02, 0x881B)                 // ldrh r3, [r3]
        put16(boxmonHelper + 0x04, 0xB500)
        put16(boxmonHelper + 0x06, 0x2BFE)                 // cmp r3, #0xFE
        put16(boxmonHelper + 0x08, 0x2064)                 // movs r0, #0x64
        put16(boxmonHelper + 0x0A, 0x4358)
        ldrPc(boxmonHelper + 0x0C, 3, boxmonHelper + 0x24) // party
        put16(boxmonHelper + 0x18, 0x4708)
        put32(boxmonHelper + 0x20, var8004)
        put32(boxmonHelper + 0x24, party)

        // MoveDeleterForgetMove at 0x1200
        val forget = 0x1200
        put16(forget + 0x00, 0xB570)
        putBl(forget + 0x02, boxmonHelper)
        ldrPc(forget + 0x06, 4, forget + 0x40) // var8005
        put16(forget + 0x08, 0x8821)
        put16(forget + 0x0A, 0x3114)           // MON_DATA_MOVE1 (0x14)
        putBl(forget + 0x0C, 0x3F00)
        put16(forget + 0x10, 0x3118)           // MON_DATA_PP1 (0x18)
        putBl(forget + 0x12, 0x3F00)
        put16(forget + 0x16, 0x211C)           // MON_DATA_PP_BONUSES (0x1C)
        putBl(forget + 0x18, 0x3F00)
        put16(forget + 0x1C, 0x2A02)           // cmp r2, #2
        putBl(forget + 0x1E, 0x3F00)
        put16(forget + 0x30, 0x4700)
        put32(forget + 0x40, var8005)

        // Task_WaitForFadeOut at 0x1300
        val task = 0x1300
        ldrPc(task + 0x00, 3, task + 0x24)     // paletteFade
        put16(task + 0x02, 0x7BDB)
        put16(task + 0x04, 0xB510)
        ldrPc(task + 0x08, 0, task + 0x28)     // CB2_InitLearnMove
        putBl(task + 0x0A, 0x3F00)
        ldrPc(task + 0x0E, 3, task + 0x2C)     // gFieldCallback
        ldrPc(task + 0x10, 2, task + 0x30)     // FieldCB_ContinueScriptHandleMusic
        put16(task + 0x12, 0x601A)
        putBl(task + 0x14, 0x3F00)
        put16(task + 0x1C, 0x4700)
        put32(task + 0x24, paletteFade)
        put32(task + 0x28, initLearnMove)
        put32(task + 0x2C, fieldCb)
        put32(task + 0x30, continueScript)

        // TeachMoveRelearnerMove at 0x1400
        val relearn = 0x1400
        put16(relearn + 0x00, 0xB500)
        putBl(relearn + 0x02, 0x3F00)
        put16(relearn + 0x06, 0x210A)          // movs r1, #10
        ldrPc(relearn + 0x08, 0, relearn + 0x24) // Task_WaitForFadeOut|1
        putBl(relearn + 0x0A, 0x3F00)
        put16(relearn + 0x0E, 0x3310)          // adds r3, #0x10
        put16(relearn + 0x10, 0x4240)          // rsbs r0, r0, #0
        putBl(relearn + 0x12, 0x3F00)
        put16(relearn + 0x1A, 0x4700)
        put32(relearn + 0x24, 0x08000000L + task + 1)

        // IsMonOTIDNotPlayers at 0x1500
        val otId = 0x1500
        put16(otId + 0x00, 0xB510)
        putBl(otId + 0x02, boxmonHelper)
        ldrPc(otId + 0x06, 3, otId + 0x24)     // gSaveBlock2Ptr
        put16(otId + 0x08, 0x681B)
        put16(otId + 0x0A, 0x899C)             // ldrh r4, [r3, #12]
        put16(otId + 0x0C, 0x895A)             // ldrh r2, [r3, #10]
        putBl(otId + 0x0E, 0x3F00)
        ldrPc(otId + 0x14, 3, otId + 0x28)     // varResult
        put16(otId + 0x16, 0x8018)             // strh r0, [r3]
        put16(otId + 0x1E, 0x4700)
        put32(otId + 0x24, saveBlock2Ptr)
        put32(otId + 0x28, varResult)

        // ChangePokemonNicknameWithCallback at 0x1600 & ChangePokemonNickname at 0x1700
        val nickInner = 0x1600
        put16(nickInner + 0x00, 0xB5F0)
        ldrPc(nickInner + 0x02, 3, nickInner + 0x40) // var8004
        put16(nickInner + 0x04, 0x2464)              // movs r4, #0x64
        putBl(nickInner + 0x06, 0x3F00)
        putBl(nickInner + 0x0A, 0x3F00)
        putBl(nickInner + 0x0E, 0x3F00)
        put16(nickInner + 0x34, 0x4700)
        put32(nickInner + 0x40, var8004)

        val nick = 0x1700
        put16(nick + 0x00, 0xB500)
        ldrPc(nick + 0x02, 0, nick + 0x10)           // callback
        putBl(nick + 0x04, nickInner)
        put16(nick + 0x08, 0xBC01)
        put16(nick + 0x0A, 0x4700)
        put32(nick + 0x10, 0x08003701L)

        // gSpecials table at 0x2000 with 210 entries (including a requests_effects=1 entry with +0x02000000!)
        val table = 0x2000
        for (i in 0 until 210) put32(table + 4 * i, if (i == 50) dummyFn + 0x02000000L else dummyFn)
        put32(table + 4 * 0, 0x08000000L + heal + 1)
        put32(table + 4 * 120, 0x08000000L + otId + 1)
        put32(table + 4 * 150, 0x08000000L + nick + 1)
        put32(table + 4 * 190, 0x08000000L + forget + 1)
        put32(table + 4 * 193, 0x08000000L + relearn + 1)

        // The structural search itself: [PokemonCenter.find] keeps a gcc result only for a checked build (GCC_PROVEN).
        assertNull(PokemonCenter.find(LittleEndianBytes(rom)))
        val c = PokemonCenter.findGcc(LittleEndianBytes(rom), fireRedSongs = false)!!
        assertEquals(0x08000000L + table, c.specials)
        assertEquals(0, c.heal)
        assertEquals(150, c.nickname)
        assertEquals(190, c.forget)
        assertEquals(193, c.relearn?.index)
        assertEquals(initLearnMove, c.relearn?.init)
        assertEquals(fieldCb, c.relearn?.fieldCallback)
        assertEquals(continueScript, c.relearn?.continueScript)
        assertEquals(0x08000000L + otId, c.otIdNotPlayers)
        assertEquals(var8004, c.var8004)
        assertEquals(varResult, c.varResult)
        assertEquals(368 to 378, c.healSong to c.forgetSong)
    }

    /** Every retail cart in the retail ROM dir (-DmultiRomDir=...): all four, in the PC's own gSpecials. */
    @Test
    fun everyRetailBuild() {
        val dir = File(System.getProperty("multiRomDir") ?: RETAIL_ROM_DIR)
        assumeTrue(dir.isDirectory)
        var checked = 0
        for (f in retailRomFiles(dir).filter { listOf("Pirate", "Debug").none { x -> x in it.name } }) {
            val c = PokemonCenter.find(f.toOkioPath())
            assertNotNull(f.name, c)
            c!!
            assertNotNull(f.name, c.nickname)
            assertNotNull(f.name, c.forget)
            assertNotNull(f.name, c.relearn)
            val h = f.inputStream().use { ByteArray(0xC0).also { b -> it.read(b) } }
            fieldItemsFor(String(h, 0xAC, 4), h[0xBC].toInt())?.pc?.let { assertEquals(f.name, hex(it.specials), hex(c.specials)) }
            checked++
        }
        assertTrue("checked $checked", checked >= 30)
    }

    @Test
    fun nothingInAnEmptyRom() {
        assertNull(PokemonCenter.find(LittleEndianBytes(ByteArray(0x10000))))
    }
}
