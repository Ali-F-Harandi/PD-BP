package com.pokedaisy.app.companion.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** INSTANT TEXT, REUSABLE TMS and LOW HP BEEP on the Game Boy carts ([GbGamePatches]): where pret's symbols put the code. */
class GbGamePatchesTest {
    private val dir = File(File(RETAIL_ROM_DIR).parentFile, "gbc")
    private fun rom(name: String) = File(dir, name).takeIf { it.isFile }?.readBytes()
    private val tag = GbGamePatches.TAG

    @Test
    fun `Yellow - PrintLetterDelay, ItemUseTMHM's ret c, the alarm's set`() {
        val f = GbGamePatches.find(rom("Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb") ?: return assumeTrue(false))!!
        assertEquals(tag + 0x38C8, f.text!!.writes.single().addr)                       // 00:38C8 PrintLetterDelay
        assertEquals(tag + 0xE47F, f.tms.single().branch)                               // 03:6374 ItemUseTMHM's end
        assertEquals(0xC9.toByte(), f.tms.single().value.single())
        assertEquals(tag + 0x3CEAE, f.beep!!.writes.single().addr)                      // 0F:4EAB .setLowHealthAlarm + 3
        assertEquals(tag + 0xC407, f.poison!!.writes.single().addr)                     // its jp nz, in ApplyOutOfBattlePoisonDamage
        assertEquals(0x1D057L, f.exp!!.sentPokes)                                         // wPartyGainExpFlags (bank 1)
        assertEquals(1, f.exp!!.width)
        assertEquals(tag + 0x5547B + 17, f.exp!!.full.single().addr)                    // DivideExpDataByNumMonsGainingExp's cp 2
    }

    @Test
    fun `Crystal and Gold - their own TM and alarm code`() {
        rom("Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc")?.let { r ->
            val f = GbGamePatches.find(r)!!
            assertEquals(tag + 0x313D, f.text!!.writes.single().addr)                   // 00:313D PrintLetterDelay
            assertEquals(tag + 0x2C8B1, f.tms.single().branch)                          // call ConsumeTM
            assertEquals(3, f.tms.single().value.size)
            assertEquals(tag + 0x3DFBC, f.beep!!.writes.single().addr)                  // 0F:5FB9 CheckDanger.danger + 3
            assertEquals(0xC664L, f.exp!!.sentPokes)                                     // wBattleParticipantsNotFainted
            assertEquals(tag + 0x3F0D4 + 16, f.exp!!.full.single().addr)               // .EvenlyDivideExpAmongParticipants' cp 2
        }
        rom("Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc")?.let { r ->
            val f = GbGamePatches.find(r)!!
            assertEquals(tag + 0x31E2, f.text!!.writes.single().addr)                   // 00:31E2 PrintLetterDelay
            assertEquals(tag + 0x3DE1D, f.beep!!.writes.single().addr)                  // 0F:5E1A CheckDanger.danger + 3
        }
    }

    @Test
    fun `EXP SHARE MODERN - Gen 2's gained box and done hooked, its trampolines and line in the battle bank's padding`() {
        val carts = listOf(
            "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc", "Pokemon - Kristall-Edition (Germany).gbc",
            "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc",
            "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc",
            "Pokemon - Goldene Edition (Germany) (SGB Enhanced) (GB Compatible).gbc",
            "Pokemon - Silberne Edition (Germany) (SGB Enhanced) (GB Compatible).gbc",
            "Pokemon - Version Cristal (France).gbc", "Pokemon - Versione Cristallo (Italy).gbc", "Pokemon - Edicion Cristal (Spain).gbc",
            "Pokemon - Version Or (France) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Version Argent (France) (SGB Enhanced) (GB Compatible).gbc",
            "Pokemon - Versione Oro (Italy) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Versione Argento (Italy) (SGB Enhanced) (GB Compatible).gbc",
            "Pokemon - Edicion Oro (Spain) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Edicion Plata (Spain) (SGB Enhanced) (GB Compatible).gbc")
        var seen = 0
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        for (name in carts) {
            val r = rom(name) ?: continue
            seen++
            val exp = GbGamePatches.find(r)!!.exp!!
            val m = assertNotNull(name, exp.modern).let { exp.modern!! }
            assertEquals(name, exp.full.single().addr, m.first().addr)                     // FULL's ret first
            // Every write but the two hooks goes over the bank's padding, all in bank 0F.
            assertTrue(name, m.all { (it.addr - tag) / 0x4000 == 0xFL })
            val hooks = m.filter { p -> p.expect.any { it != 0.toByte() } }
            assertEquals(name, 1 + 5 + 2 + 1, hooks.size)                                    // the ret, the check (18 bytes), the call (6), the jp
            // mgba_dump's `rompatch` lines, to play it headless (app/build/exp-modern/<cart>.txt).
            File("build/exp-modern").apply { mkdirs() }.resolve(name.substringBefore(" (") + ".txt")
                .writeText(m.joinToString("") { "rompatch %x %s %x %s\n".format(it.addr, hex(it.expect), it.addr, hex(it.value)) })
        }
        rom("Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc")?.let { r ->
            val m = GbGamePatches.find(r)!!.exp!!.modern!!
            val hooks = m.drop(1).filter { p -> p.expect.any { it != 0.toByte() } }.map { it.addr }
            assertEquals(listOf(0x3EE5A, 0x3EE5E, 0x3EE62, 0x3EE66, 0x3EE6A, 0x3EF0B, 0x3EF0F, 0x3F0B9 + 24).map { tag + it }, hooks)   // the check, the gained box's call, .done's jp
        }
        assumeTrue(seen > 0)
    }

    @Test
    fun `EXP SHARE MODERN on Red, Blue and Yellow - four hooks into GainExperience's bank, the line in the cart's language`() {
        val carts = listOf("Pokemon - Rote Edition (Germany) (SGB Enhanced).gb", "Pokemon - Blaue Edition (Germany) (SGB Enhanced).gb",
            "Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb", "Pokemon - Blue Version (USA, Europe) (SGB Enhanced).gb",
            "Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb",
            "Pokemon - Gelbe Edition - Special Pikachu Edition (Germany) (GBC,SGB Enhanced).gb",
            "Pokemon - Version Rouge (France) (SGB Enhanced).gb", "Pokemon - Version Bleue (France) (SGB Enhanced).gb",
            "Pokemon - Versione Rossa (Italy) (SGB Enhanced).gb", "Pokemon - Versione Blu (Italy) (SGB Enhanced).gb",
            "Pokemon - Edicion Roja (Spain) (SGB Enhanced).gb", "Pokemon - Edicion Azul (Spain) (SGB Enhanced).gb")
        var seen = 0
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        for (name in carts) {
            val r = rom(name) ?: continue
            seen++
            val exp = GbGamePatches.find(r)!!.exp!!
            val m = assertNotNull(name, exp.modern).let { exp.modern!! }
            assertEquals(name, exp.full.single().addr, m.first().addr)
            val bank = (exp.full.single().addr - tag) / 0x4000
            assertTrue(name, m.all { (it.addr - tag) / 0x4000 == bank })
            val hooks = m.drop(1).filter { p -> p.expect.any { it != 0.toByte() } }
            assertEquals(name, 4 + 1 + 2 + 1, hooks.size)                                    // the check (16 bytes), the boost's call, the box's (6), .done's jp
            // "erhalten auch EP!" in German: its "EP!" bytes (84 8F E7) in the trampolines' writes.
            val all = m.filter { p -> p.expect.none { it != 0.toByte() } }.flatMap { it.value.toList() }.toByteArray()
            assertEquals(name, "Germany" in name, hex(all).contains("848fe7"))
            // The French / Italian / Spanish line: "gagnent", "ricevono", "también" in the cart's letters.
            assertEquals(name, "France" in name, hex(all).contains("a6a0a6ada4adb3"))
            assertEquals(name, "Italy" in name, hex(all).contains("b1a8a2a4b5aeadae"))
            assertEquals(name, "Spain" in name, hex(all).contains("b3a0aca1a8bcad"))
            File("build/exp-modern").apply { mkdirs() }.resolve(name.substringBefore(" (") + ".txt")
                .writeText(m.joinToString("") { "rompatch %x %s %x %s\n".format(it.addr, hex(it.expect), it.addr, hex(it.value)) })
        }
        assumeTrue(seen > 0)
    }

    @Test
    fun `Japanese Green (translated) - pret-pokegreen's own places, no RUNNING SHOES or EXP MODERN`() {
        val r = rom("Pokemon Green Translated (v1.0) (LandaR).gb")
        assumeTrue(r != null)
        val f = GbGamePatches.find(r!!)!!
        assertEquals(tag + 0x391D, f.text!!.writes.single().addr)                     // 00:391D PrintLetterDelay
        assertEquals(tag + 0x3CF46, f.beep!!.writes.single().addr)                    // 0F:4F43 .setLowHealthAlarm's set 7, [hl]
        assertEquals(tag + 0xCCEB, f.poison!!.writes.single().addr)                   // in 03:4CD5 ApplyOutOfBattlePoisonDamage
        // 03:6706, in ItemUseTMHM (03:663A): its ret c, BootedUpTMText inline after it. Played headless: the TM used up without,
        // kept with it, the move learned either way.
        val tm = f.tms.single()
        assertEquals(tag + 0xE706 to tag + 0xE70C, tm.at to tm.branch)
        assertArrayEquals(byteArrayOf(0xC9.toByte()), tm.value)
        assertEquals(0x1D035L to 0x1D034L, f.exp!!.sentPokes to f.exp!!.battle)    // wPartyGainExpFlags, wIsInBattle
        assertNull(f.exp!!.modern)
        assertNull(f.run)
    }

    @Test
    fun `every Game Boy cart here - all three or the ones it has, never a guess`() {
        assumeTrue(dir.isDirectory)
        var n = 0
        dir.listFiles()!!.filter { it.extension == "gb" || it.extension == "gbc" }.forEach { file ->
            val f = GbGamePatches.find(file.readBytes()) ?: return@forEach
            val polished = "Polished" in file.name || "Prism" in file.name
            if (polished) assertTrue(file.name, f.tms.isEmpty() && f.text == null && f.beep == null)
            if ("Pokemon - " in file.name) { assertNotNull(file.name, f.poison); assertNotNull(file.name, f.exp) }
            if ("Pokemon - " in file.name) {
                assertNotNull(file.name, f.text); assertNotNull(file.name, f.beep); assertEquals(file.name, 1, f.tms.size)
                // NO HMS NEEDED: the English carts take HmFreeGb's patch, so none here. Elsewhere Gen 1's menu calls its
                // trampoline (last); Gen 2's CheckPartyMove jumps to one, and its party menu's STATS (`ld a, 15; call`,
                // 5 bytes) calls another (`call; nop; nop`, the last two pieces).
                if ("USA" in file.name || "Australia" in file.name) assertNull(file.name, f.hm)
                else {
                    assertNotNull(file.name, f.hm)
                    val w = f.hm!!.writes.map { it.value.toList().map { b -> b.toInt() and 0xFF } }
                    val gen2 = w.any { it.size == 3 && it[0] == 0xC3 }
                    if (gen2) {
                        assertEquals(file.name, listOf(0x00), w.last())
                        assertTrue(file.name, w[w.size - 2].size == 4 && w[w.size - 2][0] == 0xCD && w[w.size - 2][3] == 0x00)
                    } else {
                        assertTrue(file.name, w.last().size == 3 && w.last()[0] == 0xCD)
                    }
                }
                n++
            } else assertNull(file.name, f.hm)   // the hacks: their code matches, but nobody has tried it there
            if ("PureRed" in file.name || "PureBlue" in file.name || "PureGreen" in file.name) assertNull(file.name, f.text)   // three look-alikes
        }
        assertTrue("checked $n", n >= 12)
    }

    @Test
    fun `NO HMS NEEDED - never over another option's bytes`() {
        assumeTrue(dir.isDirectory)
        var n = 0
        dir.listFiles()!!.filter { it.extension == "gb" || it.extension == "gbc" }.forEach { file ->
            val bytes = file.readBytes()
            val f = GbGamePatches.find(bytes) ?: return@forEach
            val hm = f.hm ?: return@forEach
            fun bytesOf(w: List<InstantText.Write>) = w.flatMap { x -> (0 until x.value.size).map { x.addr + it } }.toSet()
            val mine = bytesOf(hm.writes)
            val others = bytesOf(f.tms.map { InstantText.Write(it.branch, ByteArray(it.value.size), it.value) } +
                listOfNotNull(f.text, f.beep, f.poison, f.run).flatMap { it.writes } + f.exp?.full.orEmpty() + f.exp?.modern.orEmpty() +
                (f.cap?.let { LevelCap.writes(it, 30) }.orEmpty()))
            assertTrue(file.name, mine.none { it in others })
            assertEquals(file.name, hm.writes.sumOf { it.value.size }, mine.size)   // nor over its own
            n++
        }
        assertTrue("checked $n", n >= 4)
    }
    @Test
    fun `LEVEL CAP - GainExperience's party loop hooked and its MAX_LEVEL cuts, in every cart's battle bank`() {
        assumeTrue(dir.isDirectory)
        var n = 0
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        dir.listFiles()!!.filter { "Pokemon - " in it.name }.sortedBy { it.name }.forEach { file ->
            val cap = GbGamePatches.find(file.readBytes())?.cap
            val found = assertNotNull(file.name, cap).let { cap!! }
            val w = LevelCap.writes(found, 30)
            val gen1 = file.extension == "gb"
            // The trampoline (22 / 18 bytes in pieces), the 5-byte hook, the 100s: one cut in Gen 1, two in Gen 2.
            assertEquals(file.name, (if (gen1) 6 else 5) + 2 + (if (gen1) 1 else 2), w.size)
            val bank = (w.first().addr - tag) / 0x4000
            assertTrue(file.name, w.all { (it.addr - tag) / 0x4000 == bank })
            assertTrue(file.name, w.takeLast(if (gen1) 1 else 2).all { it.expect.single() == 100.toByte() && it.value.single() == 30.toByte() })
            n++
            for (c in listOf(5, 6)) File("build/level-cap").apply { mkdirs() }.resolve(file.name.substringBefore(" (") + "-$c.txt")
                .writeText(LevelCap.writes(found, c).joinToString("") { "rompatch %x %s %x %s\n".format(it.addr, hex(it.expect), it.addr, hex(it.value)) })
        }
        assertTrue("checked $n", n >= 12)
        rom("Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc")?.let { r ->
            val w = LevelCap.writes(GbGamePatches.find(r)!!.cap!!, 30)
            // 0F:6E54, GiveExperiencePoints' HP check; the cuts in its CalcExpAtLevel call and AnimateExpBar's.
            assertEquals(tag + 0x3EE54, w[5].addr)
            assertEquals(listOf(0x3EF50, 0x3F187).map { tag + it }, w.takeLast(2).map { it.addr })
        }
        // Japanese Green keeps no padding at that bank's end: no LEVEL CAP.
        rom("Pocket Monsters - Green Version (Japan) (En) (v1.0) (LandaR).gb")?.let { assertNull(GbGamePatches.find(it)!!.cap) }
    }

    /** A cart by any of its names, in gbc/ or gb/ beside the GBA folder. */
    private fun anyRom(vararg names: String) = names.firstNotNullOfOrNull { n ->
        listOf("gbc", "gb").firstNotNullOfOrNull { d -> File(File(RETAIL_ROM_DIR).parentFile, "$d/$n").takeIf { it.isFile }?.readBytes() }
    }
    private val red = arrayOf("Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb")
    private val blue = arrayOf("Pokemon - Blue Version (USA, Europe) (SGB Enhanced).gb")
    private val yellow = arrayOf("Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (GBC,SGB Enhanced).gb",
        "Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb")
    private val gold = arrayOf("Pokemon - Gold Version (USA, Europe) (SGB Enhanced).gbc", "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc")
    private val silver = arrayOf("Pokemon - Silver Version (USA, Europe) (SGB Enhanced).gbc", "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc")
    private val crystal = arrayOf("Pokemon - Crystal Version (USA, Europe) (Rev A).gbc", "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc")

    @Test
    fun `ALWAYS CATCH - the Master Ball's jp z made a jp`() {
        var seen = 0
        for ((names, at) in listOf(red to 0xD704, blue to 0xD704, yellow to 0xD44D, gold to 0xE96C, silver to 0xE96A, crystal to 0xE8E8)) {
            val r = anyRom(*names) ?: continue
            seen++
            val w = GbGamePatches.find(r)!!.catchAll!!.writes.single()
            assertEquals(names[0], tag + at, w.addr)
            assertEquals(0xCA.toByte(), w.expect[0])
            assertArrayEquals(byteArrayOf(0xC3.toByte()), w.value)
        }
        assumeTrue(seen > 0)
    }

    @Test
    fun `EASY FISHING - the rods' bite rolls made bites`() {
        var seen = 0
        // (cart offset, the bytes there, what goes in): Gen 1's Good Rod `jr c` and Super Rod toss, Gen 2's `jr nc, .no_bite`.
        val redRods = listOf(Triple(0xE264, "3812", "0000"), Triple(0xE908, "d8", "00"))
        val gen2 = listOf(Triple(0x92996, "301f", "0000"))
        for ((names, want) in listOf(red to redRods, blue to redRods,
                yellow to listOf(Triple(0xE111, "3812", "0000"), Triple(0xE14E, "cd6d3e", "3e0100")),
                gold to gen2, silver to gen2, crystal to listOf(Triple(0x9241E, "301f", "0000")))) {
            val r = anyRom(*names) ?: continue
            seen++
            val w = GbGamePatches.find(r)!!.fish!!.writes
            fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
            assertEquals(names[0], want.map { Triple(tag + it.first, it.second, it.third) }, w.map { Triple(it.addr, hex(it.expect), hex(it.value)) })
        }
        assumeTrue(seen > 0)
    }
}
