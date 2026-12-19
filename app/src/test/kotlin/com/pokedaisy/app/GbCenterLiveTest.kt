package com.pokedaisy.app

import com.pokedaisy.app.companion.data.CenterResult
import com.pokedaisy.app.companion.data.GB_FIELD_RED_BLUE
import com.pokedaisy.app.companion.data.GB_FIELD_YELLOW
import com.pokedaisy.app.companion.data.GEN2_CRYSTAL
import com.pokedaisy.app.companion.data.GEN2_GOLD
import com.pokedaisy.app.companion.data.GEN2_SILVER
import com.pokedaisy.app.companion.data.GameCalls
import com.pokedaisy.app.companion.data.GbField
import com.pokedaisy.app.companion.data.Gen1ItemCalls
import com.pokedaisy.app.companion.data.ItemUseResult
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.gen1MonKey
import com.pokedaisy.app.companion.data.gen2MonKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The Game Boy POKéMON CENTER (GbCenter: HEAL THE PARTY, FORGET A MOVE) and AUTO REFILL's Repel top-up run as the app runs
 * them ([GbField.centerHeal] / [GbField.centerForget] / [GbField.refillRepel]) against the running game (mgba_dump headless,
 * [GbLiveGame]), each result read back from the game's RAM after the game has run on.
 *
 * Opt-in (Docker, the ROMs and saves): POKEDAISY_GB_LIVE=1 make test-quick T='*GbCenterLiveTest'. The saves are the
 * collected ones in ~/Documents/RetroArch/saves/mGBA (GB_CENTER_SAVES moves them). GB_CENTER_SHOTS=<dir> keeps a PPM
 * of the screen after each step.
 */
class GbCenterLiveTest {
    private val roms = File(RETAIL_ROM_DIR).parentFile
    private val saves = File(System.getenv("GB_CENTER_SAVES") ?: File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA").path)

    private class Calls(val g: GbLiveGame, val romBytes: ByteArray) : GameCalls {
        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = -1L
        private fun bankOf(addr: Long) = ((addr shr 16).toInt()).takeIf { it != 0 } ?: if ((addr and 0xFFFF) >= 0xD000) 1 else 0
        override fun read(addr: Long, len: Int): ByteArray {
            val a = (addr and 0xFFFF).toInt()
            val out = ByteArray(len)
            var done = 0
            while (done < len) {
                val n = minOf(256, len - done)
                val line = g.ask("gbpeek %x %x %x".format(bankOf(addr), a + done, n), "gbpeek ")
                line.substringAfter(": ").trim().split(' ').forEachIndexed { i, h -> out[done + i] = h.toInt(16).toByte() }
                done += n
            }
            return out
        }
        override fun write(addr: Long, bytes: ByteArray): Boolean {
            g.run("gbpoke %x %x %s".format(bankOf(addr), (addr and 0xFFFF).toInt(), bytes.joinToString(" ") { "%02x".format(it) }))
            return true
        }
        override fun rom(off: Long, len: Int) = romBytes.copyOfRange(off.toInt(), off.toInt() + len)
        override fun gbCallAt(at: Int, fn: Int, a: Int, b: Int, hl: Int) =
            g.ask("gbcallat %x %x %x %x %x".format(at, fn, a, b, hl), "gbcallat ").endsWith("called")
    }

    /** Where a generation keeps a record's fields (GbCenter.gen1 / gen2). */
    private class Shape(val mons: Long, val size: Int, val hp: Int, val maxHp: Int, val status: Int, val moves: Int, val pp: Int,
                        val key: (ByteArray, Int) -> Long, val bag: Long, val repel: Int, val boot: List<String>)

    private val gen1Boot = listOf("wait 1600", "hold START 3", "wait 200", "hold A 3", "wait 120", "hold A 3", "wait 300")
    private val gen2Boot = listOf("wait 600", "hold START 3", "wait 200", "hold A 3", "wait 120", "hold A 3", "wait 120", "hold A 3", "wait 300")

    // native-capture/boot/yellow_boxes.txt: Yellow's intro wants two STARTs.
    private val yellowBoot = listOf("wait 400", "press START", "wait 200", "press START", "wait 120") +
        List(4) { listOf("press A", "wait 90") }.flatten() + listOf("press A", "wait 300", "press A", "wait 200", "press A", "wait 300")

    private fun gen1(f: GbField, boot: List<String> = gen1Boot) = (f.bagUse as Gen1ItemCalls).let {
        Shape(it.partyCount + 8, 44, 0x01, 0x22, 0x04, 0x08, 0x1D, ::gen1MonKey, it.numBagItems, 0x1E, boot)
    }
    // native-capture/boot/crystal.txt: one more A past Crystal's CONTINUE window.
    private val crystalBoot = gen2Boot.dropLast(1) + listOf("wait 120", "hold A 3", "wait 300")

    private fun gen2(f: GbField, cfg: com.pokedaisy.app.companion.data.Gen2Config, boot: List<String> = gen2Boot) =
        Shape(cfg.partyMons, 48, 0x22, 0x24, 0x20, 0x02, 0x17, ::gen2MonKey, cfg.numItems, 0x14, boot)

    @Test fun red() = run(GB_FIELD_RED_BLUE, "gbc/Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb", "Pokemon - Red Version (USA, Europe) (SGB Enhanced).sav") { gen1(it) }
    @Test fun blue() = run(GB_FIELD_RED_BLUE, "gbc/Pokemon - Blue Version (USA, Europe) (SGB Enhanced).gb", "Pokemon - Blue Version (USA, Europe) (SGB Enhanced).sav") { gen1(it) }
    @Test fun yellow() = run(GB_FIELD_YELLOW, "gbc/Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb",
        "Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).sav") { gen1(it, yellowBoot) }
    @Test fun gold() = run(GbField.Gold, "gbc/Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).sav") { gen2(it, GEN2_GOLD) }
    @Test fun silver() = run(GbField.Silver, "gbc/Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).sav") { gen2(it, GEN2_SILVER) }
    @Test fun crystal() = run(GbField.Crystal, "gbc/Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc", "Pokemon - Crystal Version (USA, Europe) (Rev 1).sav") { gen2(it, GEN2_CRYSTAL, crystalBoot) }

    private fun run(field: GbField, romName: String, saveName: String, shapeOf: (GbField) -> Shape) {
        assumeTrue("POKEDAISY_GB_LIVE not set", System.getenv("POKEDAISY_GB_LIVE") != null)
        val rom = File(roms, romName)
        val save = File(saves, saveName)
        assumeTrue("ROM / save not on this machine", rom.isFile && save.isFile)
        val s = shapeOf(field)
        val center = field.bagUse!!.center!!
        val shots = System.getenv("GB_CENTER_SHOTS")?.let { File(it, saveName.substringBefore(" [")).also { d -> d.mkdirs() } }
        GbLiveGame(rom, save, log = { println("  mgba_dump: $it") }).use { g ->
            val c = Calls(g, rom.readBytes())
            var step = 0
            fun shot(name: String) { shots?.let { g.shot(File(it, "%02d-%s.ppm".format(++step, name))) } }
            fun u8(a: Long) = c.read(a, 1)[0].toInt() and 0xFF
            fun be16(a: Long) = c.read(a, 2).let { ((it[0].toInt() and 0xFF) shl 8) or (it[1].toInt() and 0xFF) }
            g.run(*s.boot.toTypedArray())
            shot("field")
            val count = u8(center.partyCount)
            assertTrue("a party", count in 1..6)
            println("party of $count")

            // HEAL: the lead hurt, poisoned, its first move out of PP (its PP Ups kept); the second at 1 HP.
            val lead = s.mons
            val ppUps = u8(lead + s.pp) and 0xC0
            c.write(lead + s.hp, byteArrayOf(0, 1))
            c.write(lead + s.status, byteArrayOf(0x08))
            c.write(lead + s.pp, byteArrayOf(ppUps.toByte()))
            assertEquals(CenterResult.OK, field.centerHeal(c))
            g.run("wait 300")
            for (slot in 0 until count) {
                val m = lead + slot * s.size
                assertEquals("slot $slot HP", be16(m + s.maxHp), be16(m + s.hp))
                assertEquals("slot $slot status", 0, u8(m + s.status))
            }
            val pp0 = u8(lead + s.pp)
            println("lead's first move PP after HEAL: ${pp0 and 0x3F} (ups ${pp0 shr 6})")
            assertEquals("PP Ups kept", ppUps, pp0 and 0xC0)
            assertTrue("PP back", (pp0 and 0x3F) > 0)
            shot("healed")

            // FORGET: give the lead two moves it doesn't need (POUND 0x01, SCRATCH 0x0A) with PP, forget the first; then the last one.
            c.write(lead + s.moves, byteArrayOf(0x01, 0x0A, 0, 0))
            c.write(lead + s.pp, byteArrayOf(35, 35, 0, 0))
            val key = s.key(c.read(s.mons, 6 * s.size), 0)
            assertEquals(CenterResult.PARTY_CHANGED, field.centerForget(c, 0, key, 0, 0x0A, false))
            assertEquals(CenterResult.OK, field.centerForget(c, 0, key, 0, 0x01, false))
            g.run("wait 120")
            assertEquals(listOf(0x0A, 0, 0, 0), c.read(lead + s.moves, 4).map { it.toInt() and 0xFF })
            assertEquals(35, u8(lead + s.pp))
            assertEquals(CenterResult.LAST_MOVE, field.centerForget(c, 0, key, 0, 0x0A, false))
            // An HM's move: kept on Red / Blue / Yellow; SURF kept on its only knower in both.
            c.write(lead + s.moves, byteArrayOf(0x0A, 0x39, 0, 0))
            val othersSurf = (1 until count).any { slot -> 0x39 in c.read(lead + slot * s.size + s.moves, 4).map { it.toInt() and 0xFF } }
            val surf = field.centerForget(c, 0, key, 1, 0x39, false)
            println("forget SURF (another knows it: $othersSurf): $surf")
            when {
                field is GbField.Gen1 -> assertEquals(CenterResult.HM_MOVE, surf)
                othersSurf -> assertEquals(CenterResult.OK, surf)
                else -> assertEquals(CenterResult.LAST_SURFER, surf)
            }
            if (surf != CenterResult.OK) assertEquals(CenterResult.OK, field.centerForget(c, 0, key, 1, 0x39, hmFree = true))
            assertEquals(listOf(0x0A, 0, 0, 0), c.read(lead + s.moves, 4).map { it.toInt() and 0xFF })
            shot("forgot")

            // AUTO REFILL: 5 steps left, three of the plain kind in the bag: one more goes on, its steps added.
            val repelAt = field.bagUse!!.repelStepsAddr!!
            c.write(s.bag, byteArrayOf(1, s.repel.toByte(), 3, 0xFF.toByte()))
            c.write(repelAt, byteArrayOf(5))
            val out = field.refillRepel(c, s.repel)
            println("refill: $out")
            assertEquals(ItemUseResult.USED, out.result)
            g.run("wait 120")
            assertEquals("steps", 105, u8(repelAt))
            assertEquals("one spent", 2, u8(s.bag + 2))
            // Not with plenty left.
            assertTrue(field.refillRepel(c, s.repel).result != ItemUseResult.USED)
            assertEquals("still 2", 2, u8(s.bag + 2))
            shot("refilled")
        }
    }
}
