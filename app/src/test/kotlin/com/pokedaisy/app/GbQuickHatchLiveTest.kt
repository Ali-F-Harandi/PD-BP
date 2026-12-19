package com.pokedaisy.app

import com.pokedaisy.app.companion.data.GEN2_CRYSTAL
import com.pokedaisy.app.companion.data.GEN2_GOLD
import com.pokedaisy.app.companion.data.GEN2_SILVER
import com.pokedaisy.app.companion.data.GameCalls
import com.pokedaisy.app.companion.data.GbField
import com.pokedaisy.app.companion.data.Gen2Config
import com.pokedaisy.app.companion.data.HatchResult
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.gen2MonKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * QUICK HATCH on Gold / Silver / Crystal ([GbField.hatchSoon]) against the running game (mgba_dump headless, [GbLiveGame]):
 * an Egg put in the party's last place (the lead's record copied, wPartySpecies saying EGG, 20 cycles), then the player
 * walks. Without HATCH a few steps hatch nothing; with it the next counted step starts the game's own hatch scene, after
 * which wPartySpecies has the Pokemon and its cycles are back to the species' friendship. An Egg ahead at 1 cycle refuses.
 *
 * Opt-in (Docker, the ROMs and saves): POKEDAISY_GB_LIVE=1 make test-quick T='*GbQuickHatchLiveTest'. The saves are the
 * collected ones in ~/Documents/RetroArch/saves/mGBA (GB_HATCH_SAVES moves them). GB_HATCH_SHOTS=<dir> keeps PPMs.
 */
class GbQuickHatchLiveTest {
    private val roms = File(RETAIL_ROM_DIR).parentFile
    private val saves = File(System.getenv("GB_HATCH_SAVES") ?: File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA").path)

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
        override fun rom(off: Long, len: Int) = if (off + len > romBytes.size) null else romBytes.copyOfRange(off.toInt(), off.toInt() + len)
    }

    private val gen2Boot = listOf("wait 600", "hold START 3", "wait 200", "hold A 3", "wait 120", "hold A 3", "wait 120", "hold A 3", "wait 300")
    // native-capture/boot/crystal.txt: one more A past Crystal's CONTINUE window.
    private val crystalBoot = gen2Boot.dropLast(1) + listOf("wait 120", "hold A 3", "wait 300")

    @Test fun gold() = run(GbField.Gold, GEN2_GOLD, "gbc/Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).sav", 0x1D9BDL, gen2Boot)
    @Test fun silver() = run(GbField.Silver, GEN2_SILVER, "gbc/Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).sav", 0x1D9BDL, gen2Boot)
    @Test fun crystal() = run(GbField.Crystal, GEN2_CRYSTAL, "gbc/Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc", "Pokemon - Crystal Version (USA, Europe) (Rev 1).sav", 0x1DC73L, crystalBoot)

    private fun run(field: GbField, cfg: Gen2Config, romName: String, saveName: String, stepCount: Long, boot: List<String>) {
        assumeTrue("POKEDAISY_GB_LIVE not set", System.getenv("POKEDAISY_GB_LIVE") != null)
        val rom = File(roms, romName)
        val save = File(saves, saveName)
        assumeTrue("ROM / save not on this machine", rom.isFile && save.isFile)
        val shots = System.getenv("GB_HATCH_SHOTS")?.let { File(it, saveName.substringBefore(" [")).also { d -> d.mkdirs() } }
        GbLiveGame(rom, save, log = { println("  mgba_dump: $it") }).use { g ->
            val c = Calls(g, rom.readBytes())
            assertTrue("the step code is in the cart", field.hatchMatches(c::rom))
            var step = 0
            fun shot(name: String) { shots?.let { g.shot(File(it, "%02d-%s.ppm".format(++step, name))) } }
            fun u8(a: Long) = c.read(a, 1)[0].toInt() and 0xFF
            g.run(*boot.toTypedArray())
            shot("field")
            // The Egg: the party's last place (a new one if there's room, else slot 5), the lead's record with 20 cycles.
            val count = u8(cfg.partyCount)
            assertTrue("a party", count in 1..6)
            val slot = if (count < 6) count else 5
            val lead = c.read(cfg.partyMons, 48)
            val species = lead[0].toInt() and 0xFF
            c.write(cfg.partyMons + slot * 48, lead)
            c.write(cfg.partyMons + slot * 48 + 0x1B, byteArrayOf(20))
            c.write(cfg.partyCount, byteArrayOf((maxOf(count, slot + 1)).toByte()))
            c.write(cfg.partyCount + 1 + slot, byteArrayOf(0xFD.toByte()))
            if (slot < 5) c.write(cfg.partyCount + 2 + slot, byteArrayOf(0xFF.toByte()))
            val key = gen2MonKey(c.read(cfg.partyMons + slot * 48, 48), 0)

            // Walks until [n] steps were counted (wStepCount moved), turning at walls.
            fun walk(n: Int) {
                var counted = 0
                var last = u8(stepCount)
                val dirs = listOf("LEFT", "RIGHT", "UP", "DOWN")
                var d = 0
                var tries = 0
                while (counted < n && tries < 200) {
                    tries++
                    g.run("hold ${dirs[d]} 16", "wait 4")
                    val now = u8(stepCount)
                    if (now != last) { counted += (now - last) and 0xFF; last = now } else d = (d + 1) % 4
                }
                assertTrue("walked $n steps", counted >= n)
            }
            // Without HATCH: wStepCount kept off 0x7F, so a few steps reach no egg check.
            c.write(stepCount, byteArrayOf(0x10))
            walk(3)
            assertEquals("no hatch without HATCH", 0xFD, u8(cfg.partyCount + 1 + slot))
            assertEquals("its cycles", 20, u8(cfg.partyMons + slot * 48 + 0x1B))

            // An Egg ahead at 1 cycle would hatch first: refused.
            if (slot > 0) {
                val aheadSpecies = u8(cfg.partyCount + 1)
                val aheadHappy = u8(cfg.partyMons + 0x1B)
                c.write(cfg.partyCount + 1, byteArrayOf(0xFD.toByte()))
                c.write(cfg.partyMons + 0x1B, byteArrayOf(1))
                assertEquals(HatchResult.EGG_AHEAD, field.hatchSoon(c, slot, key))
                c.write(cfg.partyCount + 1, byteArrayOf(aheadSpecies.toByte()))
                c.write(cfg.partyMons + 0x1B, byteArrayOf(aheadHappy.toByte()))
            }
            assertEquals(HatchResult.MOVED, field.hatchSoon(c, slot, key xor 1))
            assertEquals(HatchResult.NOT_EGG, field.hatchSoon(c, 0, gen2MonKey(lead, 0)))
            assertEquals(HatchResult.HATCHING, field.hatchSoon(c, slot, key))
            walk(1)
            shot("huh")
            // The scene: its texts and the nickname question (B = NO), then the field again.
            var hatched = false
            for (i in 0 until 60) {
                g.run("wait 40")
                if (i == 0) shot("scene")
                if (u8(cfg.partyCount + 1 + slot) == species) hatched = true
                if (hatched && i > 30) break
                g.run("press B")
            }
            shot("after")
            println("species after: ${u8(cfg.partyCount + 1 + slot)}, cycles byte ${u8(cfg.partyMons + slot * 48 + 0x1B)}")
            assertTrue("hatched", hatched)
            assertEquals(species, u8(cfg.partyCount + 1 + slot))
        }
    }
}
