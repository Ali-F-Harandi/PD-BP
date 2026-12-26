package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile

/**
 * [EngineSites] over the ROMs at hand (each case skips when its ROM isn't there). The mapped games check that the
 * reader agrees with the table's maker (scripts/gen_engine_sites.py, whose `--loo` is the honest measure: these games
 * taught the table); Homestead is a game nothing mapped.
 */
class EngineSitesTest {
    private fun find(name: String): Map<String, EngineSites.Found> {
        val f = File(RETAIL_ROM_DIR, name)
        assumeTrue("$name not here", f.isFile)
        return RandomAccessFile(f, "r").use { raf ->
            EngineSites.find(raf.length()) { off, len ->
                if (off < 0 || off >= raf.length()) null
                else ByteArray(minOf(len.toLong(), raf.length() - off).toInt()).also { raf.seek(off.toLong()); raf.readFully(it) }
            }
        }
    }

    /** Every global the ROM's own config names is found where the config has it, and nearly all are found. */
    private fun agrees(name: String, cfg: NativeConfig, atLeast: Int) {
        val found = find(name)
        val known = cfg.globals().filterValues { it != 0L }
        val wrong = known.filter { (k, v) -> found[k]?.let { it.address != v } == true }
            .map { (k, v) -> "$k ${found.getValue(k).address.toString(16)} != ${v.toString(16)}" }
        assertEquals("$name: globals found elsewhere", emptyList<String>(), wrong)
        val hit = known.keys.count { it in found }
        assertTrue("$name: only $hit of ${known.size} globals found (${known.keys - found.keys})", hit >= atLeast)
        // Moving the config onto what was found changes none of the globals it already names.
        assertEquals(known, cfg.withGlobals(found).globals().filterKeys { it in known })
    }

    @Test fun retailFireRed() = agrees("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", NATIVE_FIRERED_REV1, 12)
    @Test fun retailEmerald() = agrees("Pokemon - Emerald Version (USA, Europe).gba", NATIVE_EMERALD_RETAIL, 12)
    @Test fun wishes() = agrees("Pokemon Wishes of Tomorrow (v1.2.6).gba", NATIVE_WISHES, 17)
    @Test fun wishesV132() = agrees("Pokemon Wishes of Tomorrow (v1.3.2).gba", NATIVE_WISHES_V1_3_2, 17)
    @Test fun wishesV130() = agrees("Pokemon Wishes of Tomorrow (v1.3.0).gba", NATIVE_WISHES_V1_3_0, 17)
    @Test fun lightAndShadow() = agrees("Pokemon Light and Shadow (v2.0.4).gba", NATIVE_LIGHT_AND_SHADOW, 15)
    @Test fun wildIndigo() = agrees("Pokemon Wild Indigo (v1.0.2).gba", NATIVE_WILD_INDIGO, 15)
    @Test fun lazarus() = agrees("Pokemon Lazarus (v2.0).gba", NATIVE_LAZARUS, 16)
    @Test fun imperium() = agrees("Pokemon Emerald Imperium (v1.3.1).gba", NATIVE_IMPERIUM, 16)

    /**
     * Homestead v1.0.1 (pokeemerald-expansion 1.16.3, no config of its own): the save block pointers and gMain were read
     * in the running game headless (2026-12-02: both pointers into EWRAM, gMain.callback2 a Thumb ROM pointer); the rest
     * is what the sites say, nearly unanimously (gPokemonStoragePtr, the word after the two save block pointers as in
     * the engine's own builds, since the reference builds teach the table too).
     */
    @Test fun anUnmappedGame() {
        val found = find("Pokemon Homestead (v1.0.1).gba").mapValues { it.value.address }
        assertEquals(
            mapOf(
                "actionCursor" to 0x02000344L, "bagPockets" to 0x02006DC4L, "battleMons" to 0x020004E8L,
                "battleStructPtr" to 0x020000D4L, "battleTypeFlags" to 0x020000CCL, "battlerControllerFuncs" to 0x03002CE8L,
                "battlerPartyIndexes" to 0x02000164L, "battlerPositions" to 0x020001E8L, "battlersCount" to 0x020000D0L,
                "enemyParty" to 0x02033C28L, "gMain" to 0x03005464L, "mapHeader" to 0x02001D48L, "moveCursor" to 0x02000348L,
                "objectEvents" to 0x02001834L, "partyMenu" to 0x02033074L, "playerParty" to 0x020339D0L,
                "playerPartyCount" to 0x020339C8L, "pokemonStoragePtr" to 0x03003F6CL, "saveBlock1Ptr" to 0x03003F68L,
                "saveBlock2Ptr" to 0x03003F64L,
            ),
            found,
        )
    }

    /** Not a Gen 3 game's code: nothing is found (a plain file of zeros and of one repeated load). */
    @Test fun nothingInNoise() {
        val zeros = ByteArray(1 shl 16)
        assertEquals(emptyMap<String, Any>(), EngineSites.find(zeros.size.toLong()) { off, len -> zeros.copyOfRange(off, minOf(zeros.size, off + len)) })
        val loads = ByteArray(1 shl 16) { if (it % 2 == 0) 0x00 else 0x48 }
        assertEquals(emptyMap<String, Any>(), EngineSites.find(loads.size.toLong()) { off, len -> loads.copyOfRange(off, minOf(loads.size, off + len)) })
    }
}
