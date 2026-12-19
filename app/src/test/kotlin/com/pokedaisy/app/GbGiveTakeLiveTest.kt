package com.pokedaisy.app

import com.pokedaisy.app.companion.data.GEN2_CRYSTAL
import com.pokedaisy.app.companion.data.GEN2_GOLD
import com.pokedaisy.app.companion.data.GEN2_SILVER
import com.pokedaisy.app.companion.data.GameCalls
import com.pokedaisy.app.companion.data.GbField
import com.pokedaisy.app.companion.data.Gen2Config
import com.pokedaisy.app.companion.data.ItemUseResult
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.SlotVerdict
import com.pokedaisy.app.companion.data.gen2MonKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The bag's GIVE / TAKE on Gold / Silver / Crystal ([GbField.giveItem] / [GbField.takeItem]) against the running game
 * (mgba_dump headless, [GbLiveGame]): the bag set to known items, then GIVE onto an empty hand, GIVE over a held item
 * (the swap), TAKE, a full bag refusing the swap and TAKE with nothing changed, Mail and an Egg refused. Each result read
 * back from the game's RAM after the game ran on, and the bag's lists checked well formed (the game's own TossItem /
 * ReceiveItem moved the counts).
 *
 * Opt-in (Docker, the ROMs and saves): POKEDAISY_GB_LIVE=1 make test-quick T='*GbGiveTakeLiveTest'.
 */
class GbGiveTakeLiveTest {
    private val roms = File(RETAIL_ROM_DIR).parentFile
    private val saves = File(System.getenv("GB_GIVE_SAVES") ?: File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA").path)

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
        override fun gbCallAt(at: Int, fn: Int, a: Int, b: Int, hl: Int) =
            g.ask("gbcallat %x %x %x %x %x".format(at, fn, a, b, hl), "gbcallat ").endsWith("called")
    }

    private val gen2Boot = listOf("wait 600", "hold START 3", "wait 200", "hold A 3", "wait 120", "hold A 3", "wait 120", "hold A 3", "wait 300")
    private val crystalBoot = gen2Boot.dropLast(1) + listOf("wait 120", "hold A 3", "wait 300")

    @Test fun gold() = run(GbField.Gold, GEN2_GOLD, "gbc/Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).sav", gen2Boot)
    @Test fun silver() = run(GbField.Silver, GEN2_SILVER, "gbc/Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).sav", gen2Boot)
    @Test fun crystal() = run(GbField.Crystal, GEN2_CRYSTAL, "gbc/Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc", "Pokemon - Crystal Version (USA, Europe) (Rev 1).sav", crystalBoot)

    private fun run(field: GbField, cfg: Gen2Config, romName: String, saveName: String, boot: List<String>) {
        assumeTrue("POKEDAISY_GB_LIVE not set", System.getenv("POKEDAISY_GB_LIVE") != null)
        val rom = File(roms, romName)
        val save = File(saves, saveName)
        assumeTrue("ROM / save not on this machine", rom.isFile && save.isFile)
        GbLiveGame(rom, save, log = { println("  mgba_dump: $it") }).use { g ->
            val c = Calls(g, rom.readBytes())
            assertTrue("GIVE's code is in the cart", field.givesItems(c::rom))
            fun u8(a: Long) = c.read(a, 1)[0].toInt() and 0xFF
            fun pocket(addr: Long, max: Int): List<Pair<Int, Int>> {
                val raw = c.read(addr, 2 + 2 * max).map { it.toInt() and 0xFF }
                val n = raw[0]
                assertTrue("pocket well formed", n <= max && raw[1 + 2 * n] == 0xFF)
                return (0 until n).map { raw[1 + 2 * it] to raw[2 + 2 * it] }
            }
            g.run(*boot.toTypedArray())
            val count = u8(cfg.partyCount)
            assertTrue("a party", count in 1..6)
            // The bag: ITEMS = POTION x3, LEFTOVERS x1, BERRY x2; BALLS = POKE BALL x5. The lead holds nothing.
            val potion = 0x12; val leftovers = 0x92; val berry = 0xAD; val ball = 0x05
            c.write(cfg.numItems, byteArrayOf(3, potion.toByte(), 3, leftovers.toByte(), 1, berry.toByte(), 2, 0xFF.toByte()))
            c.write(cfg.numBalls, byteArrayOf(1, ball.toByte(), 5, 0xFF.toByte()))
            val lead = cfg.partyMons
            c.write(lead + 1, byteArrayOf(0))
            fun key() = gen2MonKey(c.read(lead, 48), 0)
            fun target(slot: Int = 0) = field.giveTargets(c, leftovers).targets[slot]

            // GIVE onto an empty hand: LEFTOVERS leaves the bag (its row goes), the lead holds it.
            assertEquals(SlotVerdict.OK, target().verdict)
            val given = field.giveItem(c, leftovers, target())
            println("give: $given")
            assertEquals(ItemUseResult.GIVEN, given.result)
            assertEquals(0, given.swapped)
            g.run("wait 60")
            assertEquals(leftovers, u8(lead + 1))
            assertEquals(listOf(potion to 3, berry to 2), pocket(cfg.numItems, cfg.itemsMax))

            // GIVE over it (a POKE BALL from its own pocket): LEFTOVERS back into ITEMS, one ball out.
            val swap = field.giveItem(c, ball, field.giveTargets(c, ball).targets[0])
            println("swap: $swap")
            assertEquals(ItemUseResult.GIVEN, swap.result)
            assertEquals(leftovers, swap.swapped)
            g.run("wait 60")
            assertEquals(ball, u8(lead + 1))
            assertEquals(listOf(potion to 3, berry to 2, leftovers to 1), pocket(cfg.numItems, cfg.itemsMax))
            assertEquals(listOf(ball to 4), pocket(cfg.numBalls, cfg.ballsMax))

            // TAKE: the ball back into BALLS.
            val held = field.heldItems(c).targets[0]
            assertEquals(SlotVerdict.OK, held.verdict)
            val taken = field.takeItem(c, held)
            println("take: $taken")
            assertEquals(ItemUseResult.TAKEN, taken.result)
            assertEquals(ball, taken.swapped)
            g.run("wait 60")
            assertEquals(0, u8(lead + 1))
            assertEquals(listOf(ball to 5), pocket(cfg.numBalls, cfg.ballsMax))
            assertEquals(SlotVerdict.NO_EFFECT, field.heldItems(c).targets[0].verdict)

            // A full ITEMS pocket (20 kinds) refuses the swap back of a held BERRY; nothing changes. TAKE refuses the same.
            val full = ByteArray(2 + 2 * cfg.itemsMax)
            full[0] = cfg.itemsMax.toByte()
            for (i in 0 until cfg.itemsMax) { full[1 + 2 * i] = (if (i == 0) potion else 0x40 + i).toByte(); full[2 + 2 * i] = (if (i == 0) 2 else 1).toByte() }
            full[1 + 2 * cfg.itemsMax] = 0xFF.toByte()
            c.write(cfg.numItems, full)
            c.write(lead + 1, byteArrayOf(berry.toByte()))
            val before = pocket(cfg.numItems, cfg.itemsMax)
            val refused = field.giveItem(c, potion, field.giveTargets(c, potion).targets[0])
            println("give with a full bag: $refused")
            assertEquals(ItemUseResult.BAG_FULL, refused.result)
            g.run("wait 60")
            assertEquals(berry, u8(lead + 1))
            assertEquals(before, pocket(cfg.numItems, cfg.itemsMax))
            assertEquals(ItemUseResult.BAG_FULL, field.takeItem(c, field.heldItems(c).targets[0]).result)
            assertEquals(berry, u8(lead + 1))

            // Mail: the holder keeps it (GIVE and TAKE), and Mail itself isn't given. An Egg holds nothing.
            c.write(lead + 1, byteArrayOf(0xB5.toByte()))
            assertEquals(SlotVerdict.HOLDS_MAIL, field.giveTargets(c, potion).targets[0].verdict)
            assertEquals(SlotVerdict.HOLDS_MAIL, field.heldItems(c).targets[0].verdict)
            assertEquals(ItemUseResult.FAILED, field.giveItem(c, potion, field.giveTargets(c, potion).targets[0]).result)
            assertTrue(!field.givable(0xB5))
            c.write(lead + 1, byteArrayOf(0))
            val species0 = u8(cfg.partyCount + 1)
            c.write(cfg.partyCount + 1, byteArrayOf(0xFD.toByte()))
            assertEquals(SlotVerdict.EGG, field.giveTargets(c, potion).targets[0].verdict)
            c.write(cfg.partyCount + 1, byteArrayOf(species0.toByte()))
            println("key ${key()}")
        }
    }
}
