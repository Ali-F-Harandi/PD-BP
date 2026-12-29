package com.pokedaisy.app

import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.data.GEN2_AMBROSIA
import com.pokedaisy.app.companion.data.GEN2_AMBROSIA_V3_2_0
import com.pokedaisy.app.companion.data.GEN2_AMBROSIA_V3_2_2
import com.pokedaisy.app.companion.data.Gen2Config
import com.pokedaisy.app.companion.data.Gen2PartySwitch
import com.pokedaisy.app.companion.data.MemoryReader
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.readGen2BattleInput
import com.pokedaisy.app.companion.data.readGen2PartyMenu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Ambrosia's battle POKéMON switch run through the app's own [BattleInputController] against the running game (mgba_dump
 * headless, [GbLiveGame]): its party menu is a 2 x 3 grid with no CANCEL row and no cursor tile, and its SWITCH menu has
 * four items. Each slot is switched to from the battle menu and read back from wCurBattleMon; FIGHT + a move spends that
 * move's PP, RUN ends the wild battle. All three releases (3.2.0's own save: the `ambrosia_v320` fixtures' README; it loads in each).
 *
 * Opt-in (Docker, the ROM and a save of it): POKEDAISY_GB_LIVE=1 make test-quick T='*AmbrosiaLiveControlsTest'.
 */
class AmbrosiaLiveControlsTest {
    private class Build(val version: String, val cfg: Gen2Config, alt: String = "") {
        val rom = File(File(RETAIL_ROM_DIR).parentFile, "gbc/Pokemon Ambrosia (v$version)$alt.gbc")
        val save = File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA/Pokemon Ambrosia (v$version).sav")
    }
    private val v321 = Build("3.2.1", GEN2_AMBROSIA)
    private val v320 = Build("3.2.0", GEN2_AMBROSIA_V3_2_0)
    private val v322 = Build("3.2.2", GEN2_AMBROSIA_V3_2_2)
    private val v322Alt = Build("3.2.2", GEN2_AMBROSIA_V3_2_2, " (Alt 1)")
    private var cfg: Gen2Config = GEN2_AMBROSIA

    /** RAM by WRAM bank, through mgba_dump's gbpeek (the bus copy can't tell bank 1 from the others). */
    private class Ram(val g: GbLiveGame) : MemoryReader {
        private fun bankOf(addr: Long) = ((addr shr 16).toInt()).takeIf { it != 0 } ?: if ((addr and 0xFFFF) >= 0xD000) 1 else 0
        override fun readCoreMemory(addr: Long, size: Int): ByteArray {
            val a = (addr and 0xFFFF).toInt()
            if (a < 0xD000 || a >= 0xE000) return g.readCoreMemory(a.toLong(), size)
            val out = ByteArray(size)
            var done = 0
            while (done < size) {
                val n = minOf(256, size - done)
                val line = g.ask("gbpeek %x %x %x".format(bankOf(addr), a + done, n), "gbpeek ")
                line.substringAfter(": ").trim().split(' ').forEachIndexed { i, h -> out[done + i] = h.toInt(16).toByte() }
                done += n
            }
            return out
        }
    }

    private fun game(b: Build): GbLiveGame {
        assumeTrue("POKEDAISY_GB_LIVE not set", System.getenv("POKEDAISY_GB_LIVE") != null)
        assumeTrue("Ambrosia ${b.version} ROM / save not on this machine", b.rom.isFile && b.save.isFile)
        cfg = b.cfg
        val g = GbLiveGame(b.rom, b.save, log = { println("  mgba_dump: $it") })
        // native-capture/boot/ambrosia_battle.txt: CONTINUE, then a wild battle from a queued map script.
        g.run("wait 600", "hold START 3", "wait 200", "hold A 3", "wait 200", "hold A 3", "wait 200", "hold A 3", "wait 400",
            "gbpoke 1 D9F0 5D 0A 05 5F 60 91", "gbpoke 1 D468 01 F0 D9", "gbpoke 1 D467 01", "wait 600",
            "hold B 3", "wait 200", "hold B 3", "wait 200", "hold B 3", "wait 200", "hold B 3", "wait 300")
        assertEquals("the battle menu", BATTLE_INPUT_ACTION_SELECT, readGen2BattleInput(Ram(g), cfg).first)
        return g
    }

    private val input = GbaInput()
    private val presses = mutableListOf<String>()

    private fun drive(c: BattleInputController, g: GbLiveGame, r: MemoryReader, max: Int, done: () -> Boolean): Int {
        var last = 0
        for (f in 0 until max) {
            if (done()) return f
            if (f % 4 == 0) readGen2BattleInput(r, cfg).let { (state, cursor) -> c.onState(0, state, cursor) }
            c.tick()
            val now = input.mask
            val new = now and last.inv()
            last = now
            KEYS.filter { (bit, _) -> new and bit != 0 }.forEach { presses += it.second }
            if (System.getenv("POKEDAISY_GB_LIVE") == "trace") println("  frame ${g.frames}: ${readGen2BattleInput(r, cfg)} " +
                "menu ${readGen2PartyMenu(r, cfg)} keys $now busy ${c.isBusy}")
            g.frame(KEYS.filter { (bit, _) -> now and bit != 0 }.joinToString(",") { it.second })
        }
        return max
    }

    private fun controller(r: MemoryReader, s: Gen2PartySwitch) = BattleInputController(input, r, log = { println("  controller: $it") }).apply {
        gen1 = true
        switchAddrs = BattleInputController.SwitchAddrs(gb = s)
        stateNow = { readGen2BattleInput(r, cfg).first }
    }

    /** wBattleMonPP (C634, WRAM0), the low 6 bits of each. */
    private fun pp(r: MemoryReader) = r.readCoreMemory(0xC634, 4).map { it.toInt() and 0x3F }

    @Test fun `the POKEMON switch to every slot of the grid`() = switches(v321)
    @Test fun `3_2_0 - the POKEMON switch to every slot of the grid`() = switches(v320)
    @Test fun `3_2_0 - FIGHT and the second move, its PP goes down`() = fight(v320, 1)
    @Test fun `3_2_0 - RUN gets away`() = run(v320)
    @Test fun `3_2_2 - the POKEMON switch to every slot of the grid`() = switches(v322)
    @Test fun `3_2_2 - FIGHT and the second move, its PP goes down`() = fight(v322, 1)
    @Test fun `3_2_2 - RUN gets away`() = run(v322)
    @Test fun `3_2_2 replaced - the POKEMON switch to every slot of the grid`() = switches(v322Alt)
    @Test fun `3_2_2 replaced - FIGHT and the second move, its PP goes down`() = fight(v322Alt, 1)
    @Test fun `3_2_2 replaced - RUN gets away`() = run(v322Alt)

    private fun fight(b: Build, move: Int) = game(b).use { g ->
        val r = Ram(g)
        val c = controller(r, Gen2PartySwitch(cfg))
        drive(c, g, r, 8) { false }
        val before = pp(r)
        c.selectMove(move)
        val n = drive(c, g, r, 900) { pp(r)[move] < before[move] }
        println("FIGHT + move ${move + 1}: $n frames, presses $presses")
        assertEquals(before.toMutableList().also { it[move]-- }, pp(r))
    }

    private fun run(b: Build) = game(b).use { g ->
        val r = Ram(g)
        val c = controller(r, Gen2PartySwitch(cfg))
        drive(c, g, r, 8) { false }
        c.selectAction(3)
        val battle = { r.readCoreMemory(cfg.battleMode, 1)[0].toInt() }
        val n = drive(c, g, r, 1200) { battle() == 0 }
        println("RUN: $n frames, presses $presses")
        assertTrue(battle() == 0)
    }

    private fun switches(b: Build) {
        for (slot in listOf(5, 2, 3)) game(b).use { g ->
            val r = Ram(g)
            val s = Gen2PartySwitch(cfg)
            val c = controller(r, s)
            drive(c, g, r, 8) { false }
            presses.clear()
            c.switchTo(s.party(r)[slot].key)
            val n = drive(c, g, r, 1200) { s.outSlot(r) == slot && !c.isBusy }
            println("switch to slot ${slot + 1}: $n frames, presses $presses")
            assertEquals(slot, s.outSlot(r))
            drive(c, g, r, 60) { !c.holdFrame }               // the held frame lets go once the battle is back
            assertFalse(c.holdFrame)
        }
    }

    companion object {
        val KEYS = listOf(
            CoreKey.A to "A", CoreKey.B to "B", CoreKey.LEFT to "LEFT",
            CoreKey.RIGHT to "RIGHT", CoreKey.UP to "UP", CoreKey.DOWN to "DOWN",
        )
    }
}
