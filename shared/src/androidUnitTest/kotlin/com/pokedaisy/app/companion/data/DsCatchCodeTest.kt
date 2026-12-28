package com.pokedaisy.app.companion.data

import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * [DsCatchCode]: the CATCH line's proof that a DS battle throws the retail way, over the carts at hand (each skips when its
 * file isn't there), their battle overlay put where it loads: every retail cart proves itself, the data-only hacks keep the
 * retail throw, hg-engine's builds don't.
 */
class DsCatchCodeTest {
    private val dir = File(RETAIL_ROM_DIR).parentFile.resolve("nds")

    /** The cart's battle overlay in RAM where it loads (Platinum's 16, Diamond / Pearl's 11, HeartGold / SoulSilver's 12). */
    private fun reader(name: String, family: CatchFamily, overlay: Int = if (family == CatchFamily.PLATINUM) 16 else 12): MemoryReader {
        val f = File(dir, name)
        assumeTrue("$name not here", f.isFile)
        val (ram, bytes) = FileSystem.SYSTEM.openReadOnly(f.path.toPath()).use { h ->
            DsRetailCode.overlay(h, h.readFully(0, 0x200), overlay)!!
        }
        return object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int): ByteArray {
                val o = (addr - ram).toInt()
                return if (o >= 0 && o + size <= bytes.size) bytes.copyOfRange(o, o + size) else ByteArray(size)
            }
        }
    }

    private fun proves(name: String, family: CatchFamily) = DsCatchCode.proven(reader(name, family), family)

    @Test fun oneChangedByteIsNoLine() {
        val r = reader("Pokemon - Platinum Version (USA) (Rev 1).nds", CatchFamily.PLATINUM)
        assertTrue(DsCatchCode.proven(r, CatchFamily.PLATINUM))
        assertFalse(DsCatchCode.proven(r, CatchFamily.HEARTGOLD))
        val at = DS_CATCH_CODE.first { it.family == CatchFamily.PLATINUM }.windows.first().first + 0x40
        val changed = object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int): ByteArray = r.readCoreMemory(addr, size).also {
                if (at in addr until addr + size) it[(at - addr).toInt()] = (it[(at - addr).toInt()].toInt() xor 1).toByte()
            }
        }
        assertFalse(DsCatchCode.proven(changed, CatchFamily.PLATINUM))
        // The battle fixtures keep only what the reader reads, not the overlay's code: no line there.
        assertFalse(DsCatchCode.proven(FixtureMemoryReader.load("platinum_battle"), CatchFamily.PLATINUM))
    }

    @Test fun retailCartsProveThemselves() {
        val platinum = listOf(
            "Pokemon - Platinum Version (USA).nds", "Pokemon - Platinum Version (USA) (Rev 1).nds",
            "Pokemon - Platinum Version (Europe) (Rev 10).nds", "Pokemon - Version Platine (France).nds",
            "Pokemon - Edicion Platino (Spain).nds", "Pokemon - Versione Platino (Italy).nds",
        )
        val heartGold = listOf(
            "Pokemon - HeartGold Version (USA).nds", "Pokemon - SoulSilver Version (USA).nds",
            "Pokemon - Version Or HeartGold (France).nds", "Pokemon - Goldene Edition HeartGold (Germany).nds",
            "Pokemon - Edicion Oro HeartGold (Spain) [b].nds", "Pokemon - Versione Argento SoulSilver (Italy).nds",
            "Pocket Monsters - HeartGold (Japan).nds", "Pocket Monsters - SoulSilver (Korea).nds",
        )
        for (name in platinum) if (File(dir, name).isFile) assertTrue(name, proves(name, CatchFamily.PLATINUM))
        for (name in heartGold) if (File(dir, name).isFile) assertTrue(name, proves(name, CatchFamily.HEARTGOLD))
    }

    @Test fun diamondAndPearlProveThemselves() {
        for (name in listOf("Pokemon - Diamond Version (USA) (Rev 5).nds", "Pokemon - Pearl Version (USA) (Rev 5).nds")) {
            assertTrue(name, DsCatchCode.proven(reader(name, CatchFamily.PLATINUM, overlay = 11), CatchFamily.PLATINUM))
        }
        for (name in listOf("Pokemon - Versione Diamante (Italy) (Rev 5).nds", "Pokemon - Versione Perla (Italy) (Rev 5).nds",
            "Pokemon - Diamond Version (Europe) (Rev 5).nds", "Pokemon - Pearl Version (Europe) (Rev 5).nds",
            "Pokemon - Version Diamant (France) (Rev 5).nds", "Pokemon - Version Perle (France) (Rev 5).nds",
            "Pokemon - Edicion Diamante (Spain) (Rev 5).nds", "Pokemon - Edicion Perla (Spain) (Rev 5).nds",
            "Pokemon - Diamant-Edition (Germany) (Rev 5).nds", "Pokemon - Perl-Edition (Germany) (Rev 5).nds",
            "Pocket Monsters DP - Dialga (Korea).nds", "Pocket Monsters DP - Palkia (Korea).nds")) if (File(dir, name).isFile) {
            assertTrue(name, DsCatchCode.proven(reader(name, CatchFamily.PLATINUM, overlay = 11), CatchFamily.PLATINUM))
        }
    }

    @Test fun hacksOnARetailHeader() {
        // Sacred Gold / Storm Silver keep the retail throw; Heartfelt Gold's and HG Reloaded's hg-engine has its own.
        assertTrue(proves("Pokemon Sacred Gold (v1.05) (Complete).nds", CatchFamily.HEARTGOLD))
        assertTrue(proves("Pokemon Storm Silver (v1.05) (Complete).nds", CatchFamily.HEARTGOLD))
        assertFalse(proves("Pokemon Heartfelt Gold (v1.0.15).nds", CatchFamily.HEARTGOLD))
        assertFalse(proves("Pokemon HG Reloaded (v0.9.6.4).nds", CatchFamily.HEARTGOLD))
    }

    @Test fun everyTableIsWhole() {
        assertEquals(setOf(CatchFamily.PLATINUM, CatchFamily.HEARTGOLD), DS_CATCH_CODE.map { it.family }.toSet())
        for (c in DS_CATCH_CODE) assertEquals(if (c.family == CatchFamily.PLATINUM) 3 else 4, c.windows.size)
    }
}
