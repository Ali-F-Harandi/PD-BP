package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** MIRAGE ISLAND's place ([MirageIsland]): IsMirageIslandPresent's first four bytes, pinned on the retail carts and turned
 * away where the island's code isn't there. Played headless on retail Emerald: a warp into Route 130 loaded the island's layout
 * with the patch and the open sea without. Skips a ROM that isn't here. */
class MirageIslandTest {
    private fun hex(v: Long) = "%08X".format(v)
    private fun bytes(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    @Test
    fun pinnedPlaces() {
        for ((name, at) in listOf(
            "Pokemon - Emerald Version (USA, Europe).gba" to "0813793C",
            "Pocket Monsters - Emerald (Japan).gba" to "081379AC",
            "Pokemon - Ruby Version (USA, Europe).gba" to "0810D32C",
            "Pokemon - Ruby Version (USA, Europe) (Rev 1).gba" to "0810D34C",
            "Pokemon - Ruby Version (USA, Europe) (Rev 2).gba" to "0810D34C",
            "Pokemon - Sapphire Version (USA, Europe).gba" to "0810D32C",
            "Pokemon - Sapphire Version (USA, Europe) (Rev 1).gba" to "0810D34C",
            "Pokemon - Sapphire Version (USA, Europe) (Rev 2).gba" to "0810D34C",
            "Pocket Monsters - Ruby (Japan) (Rev 1).gba" to "08108328",
            "Pocket Monsters - Sapphire (Japan) (Rev 1).gba" to "08108328",
        )) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            val w = MirageIsland.find(rom.toOkioPath())!!.writes.single()
            assertEquals(name, at, hex(w.addr))
            assertEquals(name, "01207047", bytes(w.value))
            // push {r4-r6, lr}; the first half of `bl GetMirageRnd`.
            assertEquals(name, "70b5fff7", bytes(w.expect))
        }
    }

    /** No island in the FireRed family; gcc's rebuilds build it another way. */
    @Test
    fun notWhereThereIsNoIsland() {
        for (name in listOf("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", "Pokemon - FireRed Version (USA).gba",
            "Pokemon Modern Emerald (v3.6).gba", "Pokemon Emerald Rogue (v2.2.1-EX).gba", "Pokemon Emerald Ex (1.0.5).gba")) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            assertNull(name, MirageIsland.find(rom.toOkioPath()))
        }
    }

    @Test
    fun nothingInAnEmptyRom() {
        assertNull(MirageIsland.find(LittleEndianBytes(ByteArray(0x1000))))
    }
}
