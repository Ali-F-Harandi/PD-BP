package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** LeafGreen's own wild Pokémon, not FireRed's, from either cart and after a FireRed played in the same session. */
class LeafGreenWildTest {
    private fun rom(file: String): RomFileReader? = RomFileReader.load(RETAIL_ROM_DIR + file)?.also {
        activeGame = GameKind.FIRERED
        PokedexSource.reader = it
        PokedexSource.romChanged()
    }

    private fun species(t: GuideTables, group: Int, num: Int): Set<Int> {
        val e = GuideRomSource.encounters(t, group, num)!!
        return (e.grass + e.water + e.rockSmash + e.oldRod + e.goodRod + e.superRod).map { it.species }.toSet()
    }

    @Test fun `LeafGreen lists its own exclusives`() {
        val fire = "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba"
        for ((file, t) in listOf(
            "Pokemon - LeafGreen Version (USA).gba" to GUIDE_TABLES_LEAFGREEN_REV0,
            "Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba" to GUIDE_TABLES_LEAFGREEN_REV1,
        )) {
            assumeTrue(rom(fire) != null)
            val fr = species(NATIVE_FIRERED_REV1.guideTables!!, 3, 43)
            assumeTrue("$file not on this machine", rom(file) != null)
            val lg = species(t, 3, 43)
            println("$file route 24: fr=$fr lg=$lg mansion=${species(t, 1, 59)}")
            assertTrue("BELLSPROUT in $lg", 69 in lg && 43 !in lg)
            assertTrue("ODDISH in $fr", 43 in fr && 69 !in fr)
        }
    }

    /** A FireRed list still being read as LeafGreen starts isn't kept as LeafGreen's (the map number is the same). */
    @Test fun `a read the next game overtook isn't kept`() {
        val fire = "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba"
        val leaf = "Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba"
        val fr = rom(fire)
        val lgReader = rom(leaf)
        assumeTrue(fr != null && lgReader != null)
        // How many reads FireRed's list takes: LeafGreen starts during the last one.
        fun counting(at: Int): () -> Int {
            var reads = 0
            PokedexSource.reader = object : MemoryReader by fr!! {
                override fun readCoreMemory(addr: Long, size: Int): ByteArray {
                    val bytes = fr!!.readCoreMemory(addr, size)
                    if (++reads == at) {
                        rom(leaf)
                        species(GUIDE_TABLES_LEAFGREEN_REV1, 1, 59)
                    }
                    return bytes
                }
            }
            return { reads }
        }
        rom(fire)
        val reads = counting(-1).also { species(NATIVE_FIRERED_REV1.guideTables!!, 3, 43) }()
        rom(fire)
        counting(reads)
        assertTrue(43 in species(NATIVE_FIRERED_REV1.guideTables!!, 3, 43))
        // LeafGreen's screens ask next, its game already running.
        PokedexSource.reader = lgReader!!
        val lg = species(GUIDE_TABLES_LEAFGREEN_REV1, 3, 43)
        assertTrue("$lg", 69 in lg && 43 !in lg)
    }
}
