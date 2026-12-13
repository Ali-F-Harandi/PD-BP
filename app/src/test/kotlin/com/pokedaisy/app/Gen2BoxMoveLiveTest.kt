package com.pokedaisy.app

import com.pokedaisy.app.companion.data.BoxMoveResult
import com.pokedaisy.app.companion.data.BoxSwapResult
import com.pokedaisy.app.companion.data.GameCalls
import com.pokedaisy.app.companion.data.GbField
import com.pokedaisy.app.companion.data.GEN2_CRYSTAL
import com.pokedaisy.app.companion.data.GEN2_CRYSTAL_BOXES
import com.pokedaisy.app.companion.data.GEN2_GOLD
import com.pokedaisy.app.companion.data.GEN2_GOLD_SILVER_BOXES
import com.pokedaisy.app.companion.data.Gen2BoxLayout
import com.pokedaisy.app.companion.data.Gen2Config
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.gen2MonKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Gold / Silver / Crystal's move from box to box ([GbField.pcMoveBetweenBoxes], the PC's MOVE PKMN W/O MAIL) run as the app runs it against
 * the running game (mgba_dump headless, [GbLiveGame]): two party Pokémon stored in the current box first (the save's boxes
 * are empty), then moved from the current box to another, between two others and back, each box read back from the cart.
 *
 * Opt-in (Docker, the player's ROM and save): POKEDAISY_GB_LIVE=1 ./gradlew :app:testDebugUnitTest -Pquick --tests '*Gen2BoxMoveLiveTest'.
 * BOX_MOVE_SHOTS=<dir> keeps a PPM of the screen after each step.
 */
class Gen2BoxMoveLiveTest {
    private val gbc = File(File(RETAIL_ROM_DIR).parentFile, "gbc")

    private class Calls(val g: GbLiveGame, val romBytes: ByteArray) : GameCalls {
        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = -1L
        override fun read(addr: Long, len: Int): ByteArray {
            val hi = (addr shr 16).toInt()
            val a = (addr and 0xFFFF).toInt()
            // Cart RAM (cartRam: bank + 0x10) through gbsram, WRAM by bank through gbpeek.
            val (cmd, bank) = if (hi >= 0x10) "gbsram" to hi - 0x10 else "gbpeek" to (hi.takeIf { it != 0 } ?: if (a >= 0xD000) 1 else 0)
            val out = ByteArray(len)
            var done = 0
            while (done < len) {
                val n = minOf(256, len - done)
                val line = g.ask("$cmd %x %x %x".format(bank, a + done, n), "$cmd ")
                line.substringAfter(": ").trim().split(' ').forEachIndexed { i, h -> out[done + i] = h.toInt(16).toByte() }
                done += n
            }
            return out
        }
        override fun write(addr: Long, bytes: ByteArray): Boolean {
            if ((addr shr 16) >= 0x10) return false
            val bank = ((addr shr 16).toInt()).takeIf { it != 0 } ?: if ((addr and 0xFFFF) >= 0xD000) 1 else 0
            g.run("gbpoke %x %x %s".format(bank, (addr and 0xFFFF).toInt(), bytes.joinToString(" ") { "%02x".format(it) }))
            return true
        }
        override fun rom(off: Long, len: Int) = romBytes.copyOfRange(off.toInt(), off.toInt() + len)
        override fun gbCallAt(at: Int, fn: Int, a: Int, b: Int, hl: Int) =
            g.ask("gbcallat %x %x %x %x %x".format(at, fn, a, b, hl), "gbcallat ").endsWith("called")
    }

    private fun saveFile(name: String) = File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA/$name")

    // native-capture/boot/crystal_boxes.txt's start: CONTINUE wants A held 6 frames, three times.
    @Test fun crystal() = run(GbField.Crystal, GEN2_CRYSTAL, GEN2_CRYSTAL_BOXES, "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc",
        saveFile("Pokemon - Crystal Version (USA, Europe) (Rev 1).sav"),
        listOf("wait 600", "press START", "wait 200", "hold A 3", "wait 120", "hold A 3", "wait 120", "hold A 3", "wait 120", "hold A 3", "wait 200",
            "hold A 6", "wait 150", "hold A 6", "wait 150", "hold A 6", "wait 150"))

    // No English save on this machine: the German one loads in it (GoldItemUseLiveTest). native-capture/boot/gold.txt.
    @Test fun gold() = run(GbField.Gold, GEN2_GOLD, GEN2_GOLD_SILVER_BOXES, "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc",
        saveFile("Pokemon - Goldene Edition (Germany) (SGB Enhanced) (GB Compatible).sav"),
        listOf("wait 600", "hold START 3", "wait 200", "hold A 3", "wait 120", "hold A 3", "wait 120", "hold A 3", "wait 300"))

    private fun run(field: GbField, cfg: Gen2Config, layout: Gen2BoxLayout, romName: String, save: File, boot: List<String>) {
        assumeTrue("POKEDAISY_GB_LIVE not set", System.getenv("POKEDAISY_GB_LIVE") != null)
        val rom = File(gbc, romName)
        assumeTrue("ROM / save not on this machine", rom.isFile && save.isFile)
        val shots = System.getenv("BOX_MOVE_SHOTS")?.let { File(it, romName.substringBefore(" (")).also { d -> d.mkdirs() } }
        GbLiveGame(rom, save, log = { println("  mgba_dump: $it") }).use { g ->
            val c = Calls(g, rom.readBytes())
            val box = field.pcBox!!
            assertTrue("InsertPokemonIntoBox in the cart", box.moveMatches { off, len -> c.rom(off, len) })
            var step = 0
            fun shot(name: String) { shots?.let { g.shot(File(it, "%02d-%s.ppm".format(++step, name))) } }
            g.run(*boot.toTypedArray())
            shot("field")

            fun current() = c.read(layout.curBox, 1)[0].toInt() and 0xFF
            val cur = current()
            fun boxBytes(b: Int) = c.read(layout.boxAt(b, cur), 0x450)
            fun count(b: Int) = boxBytes(b)[0].toInt() and 0xFF
            fun keys(b: Int) = boxBytes(b).let { raw -> (0 until (raw[0].toInt() and 0xFF)).map { gen2MonKey(raw, 0x16 + it * 32) } }
            fun total() = (0 until 14).sumOf { count(it) }

            // The last party Pokémon into the current box (the save's boxes are empty; its party is two).
            val partyCount = c.read(cfg.partyCount, 1)[0].toInt() and 0xFF
            println("current box ${cur + 1}, party $partyCount, boxes ${(0 until 14).map { count(it) }}")
            assumeTrue("the save needs two party Pokémon", partyCount >= 2)
            val slot = partyCount - 1
            val a = gen2MonKey(c.read(cfg.partyMons + slot * 0x30L, 0x30), 0)
            assertEquals(BoxSwapResult.SWAPPED, field.pcMove(c) { it.deposit(c, slot, a) })
            g.run("wait 30")
            assertEquals(listOf(a), keys(cur))
            val other = if (cur == 0) 1 else 0
            val third = if (cur == 13) 12 else 13

            // From the current box to another: out of sBox, onto the end of the other box's place.
            assertEquals(BoxMoveResult.MOVED, field.pcMoveBetweenBoxes(c, cur, 0, a, other))
            g.run("wait 30"); shot("moved-1")
            assertEquals("the PC's box", cur, current())
            assertEquals(emptyList<Long>(), keys(cur))
            assertEquals(listOf(a), keys(other))

            // Between two boxes neither of which is the current one.
            assertEquals(BoxMoveResult.MOVED, field.pcMoveBetweenBoxes(c, other, 0, a, third))
            g.run("wait 30")
            assertEquals(cur, current())
            assertEquals(emptyList<Long>(), keys(other))
            assertEquals(listOf(a), keys(third))

            // Back into the current box.
            assertEquals(BoxMoveResult.MOVED, field.pcMoveBetweenBoxes(c, third, 0, a, cur))
            g.run("wait 30")
            assertEquals(cur, current())
            assertEquals(listOf(a), keys(cur))
            assertEquals(emptyList<Long>(), keys(third))
            assertEquals("no Pokémon lost or made", 1, total())

            // A stale key or the same box: refused, nothing moves.
            assertEquals(BoxMoveResult.CHANGED, field.pcMoveBetweenBoxes(c, cur, 0, a xor 1, other))
            assertEquals(BoxMoveResult.FAILED, field.pcMoveBetweenBoxes(c, cur, 0, a, cur))
            assertEquals(listOf(a), keys(cur))

            // The field is still free (the game's loop runs on): another move goes through.
            g.run("wait 120")
            assertEquals(BoxMoveResult.MOVED, field.pcMoveBetweenBoxes(c, cur, 0, a, other))
            assertEquals(listOf(a), keys(other))
            shot("done")
        }
    }
}
