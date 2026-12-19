package com.pokedaisy.app

import com.pokedaisy.app.companion.data.FlyResult
import com.pokedaisy.app.companion.data.GB_FIELD_RED_BLUE
import com.pokedaisy.app.companion.data.GB_FIELD_YELLOW
import com.pokedaisy.app.companion.data.GameCalls
import com.pokedaisy.app.companion.data.GbField
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The Game Boy's "free on the field" check (GbField's `free`, which PC anywhere, the bag's USE, FLY, the party swap and
 * TRADE EVOS wait on) against the running game (mgba_dump headless, [GbLiveGame]): NOT NOW on the title, the main menu
 * and the CONTINUE window, free once the player stands on the map, NOT NOW again with the START menu open. Read through
 * [GbField.flyTargets], whose first answer is that check (a free field answers anything but NOT_NOW).
 *
 * Opt-in (Docker, the ROMs and saves): POKEDAISY_GB_LIVE=1 make test-quick T='*GbFreeFieldLiveTest'. The saves are the
 * collected ones in ~/Documents/RetroArch/saves/mGBA (GB_CENTER_SAVES moves them).
 */
class GbFreeFieldLiveTest {
    private val roms = File(RETAIL_ROM_DIR).parentFile
    private val saves = File(System.getenv("GB_CENTER_SAVES") ?: File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA").path)

    private class Calls(val g: GbLiveGame, val romBytes: ByteArray) : GameCalls {
        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = -1L
        private fun bankOf(addr: Long) = ((addr shr 16).toInt()).takeIf { it != 0 } ?: if ((addr and 0xFFFF) >= 0xD000) 1 else 0
        override fun read(addr: Long, len: Int): ByteArray {
            val line = g.ask("gbpeek %x %x %x".format(bankOf(addr), (addr and 0xFFFF).toInt(), len), "gbpeek ")
            return line.substringAfter(": ").trim().split(' ').map { it.toInt(16).toByte() }.toByteArray()
        }
        override fun write(addr: Long, bytes: ByteArray): Boolean = error("the check writes nothing")
        override fun rom(off: Long, len: Int) = romBytes.copyOfRange(off.toInt(), off.toInt() + len)
        override fun gbCallAt(at: Int, fn: Int, a: Int, b: Int, hl: Int) = error("the check calls nothing")
    }

    private val a = listOf("hold A 3", "wait 120")

    // Each list's steps end on the title / main menu / CONTINUE window, the last on the field.
    @Test fun red() = run(GB_FIELD_RED_BLUE, "gbc/Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb", "Pokemon - Red Version (USA, Europe) (SGB Enhanced).sav",
        listOf(listOf("wait 1600"), listOf("hold START 3", "wait 200"), a, listOf("hold A 3", "wait 300")))

    @Test fun yellow() = run(GB_FIELD_YELLOW, "gbc/Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb",
        "Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).sav", listOf(
            listOf("wait 400", "press START", "wait 200", "press START", "wait 120", "press A", "wait 90", "press A", "wait 90", "press A", "wait 90"),
            listOf("press A", "wait 90"), listOf("press A", "wait 300")))

    @Test fun gold() = run(GbField.Gold, "gbc/Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).sav",
        listOf(listOf("wait 600", "hold START 3", "wait 200"), a, a, listOf("hold A 3", "wait 300")))

    @Test fun crystal() = run(GbField.Crystal, "gbc/Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc", "Pokemon - Crystal Version (USA, Europe) (Rev 1).sav",
        listOf(listOf("wait 600", "hold START 3", "wait 200"), a, a, a, listOf("hold A 3", "wait 300")))

    private fun run(field: GbField, romName: String, saveName: String, steps: List<List<String>>) {
        assumeTrue("POKEDAISY_GB_LIVE not set", System.getenv("POKEDAISY_GB_LIVE") != null)
        val rom = File(roms, romName)
        val save = File(saves, saveName)
        assumeTrue("ROM / save not on this machine", rom.isFile && save.isFile)
        GbField.refusedLog = { println("  $it") }
        GbLiveGame(rom, save, log = { println("  mgba_dump: $it") }).use { g ->
            val c = Calls(g, rom.readBytes())
            steps.forEachIndexed { i, step ->
                g.run(*step.toTypedArray())
                val r = field.flyTargets(c).result
                println("step $i (frame ${g.frames}): $r")
                if (i < steps.lastIndex) assertEquals("step $i, before the field", FlyResult.NOT_NOW, r)
                else assertNotEquals("on the field", FlyResult.NOT_NOW, r)
            }
            g.run("hold START 6", "wait 60")
            assertEquals("the START menu", FlyResult.NOT_NOW, field.flyTargets(c).result)
        }
        GbField.refusedLog = null
    }
}
