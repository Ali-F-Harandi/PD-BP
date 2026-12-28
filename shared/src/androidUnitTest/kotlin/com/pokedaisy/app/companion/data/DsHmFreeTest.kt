package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

/** Which DS carts NO HMS NEEDED's hooks were proved on (DsHmFree.kt); the hooks themselves were checked headless. */
class DsHmFreeTest {
    @Test fun provedCartsOnly() {
        for ((code, rev) in listOf("CPUE" to 1, "IPKE" to 0, "IPGE" to 0, "IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0))
            assertTrue(code, DsHmFree.proved(code, rev))
        // The other Gen 4 builds, each read from its cart (scripts/gen_ds_hm_ports.py).
        for ((code, rev) in listOf("CPUE" to 0, "CPUE" to 10, "CPUF" to 0, "CPUS" to 0, "CPUI" to 0, "IPKJ" to 0, "IPGK" to 0, "IPKS" to 0, "IPGD" to 0, "IPKE" to 10))
            assertTrue(code, DsHmFree.proved(code, rev))
        assertEquals(19, DsHmFree.GEN4_BUILDS.size)
        // German Platinum (its cart wasn't read), Gen 5 in another language, a revision nobody saw.
        assertFalse(DsHmFree.proved("CPUD", 0))
        assertFalse(DsHmFree.proved("IRBF", 0))
        assertFalse(DsHmFree.proved("IREO", 1))
        assertFalse(DsHmFree.proved("IPKE", 1))
    }

    /** Every cart the generated native header names a table for is on the Kotlin list (the script prints both). */
    @Test fun theNativeTablesCartsAreListed() {
        val header = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "shared/src/commonMain/cpp/nds/pk_nds_hm_ports_gen.h") }.firstOrNull { it.isFile }
        assumeTrue("the native sources aren't beside the tests", header != null)
        val named = Regex("""(\w{4}) rev (\d+)""").findAll(header!!.readLines().filter { it.startsWith("// ") && " rev " in it }.joinToString(" "))
            .map { it.groupValues[1] to it.groupValues[2].toInt() }.toSet()
        assertTrue("no tables read", named.size >= 6)
        assertEquals(emptySet<Pair<String, Int>>(), named - DsHmFree.GEN4_BUILDS)
    }

    /** Origin HeartGold has the Japanese HeartGold's header and an engine of its own: never the cart's checks. */
    @Test fun originHeartGoldIsLeftAlone() {
        val nds = File(RETAIL_ROM_DIR).parentFile.resolve("nds")
        val origin = nds.resolve("Pokemon Origin HeartGold (v4.0.3) (EN 1.0.0-rc8).nds")
        val japanese = nds.resolve("Pocket Monsters - HeartGold (Japan).nds")
        assumeTrue("the carts aren't here", origin.isFile && japanese.isFile)
        assertFalse(DsWildRates.cartFeatures(origin.toOkioPath(), "IPKJ", 0).hmFree)
        assertTrue(DsWildRates.cartFeatures(japanese.toOkioPath(), "IPKJ", 0).hmFree)
    }

    /** Gen 5 stands in only for the HMs in the bag; Gen 4 for all (its badges still gate them). */
    @Test fun gen5NeedsTheHm() {
        assertEquals(DsHmFree.ALL, DsHmFree.ownedMask(false, emptyList()))
        assertEquals(0, DsHmFree.ownedMask(true, listOf(1, 17, 328)))
        val cutAndSurf = DsHmFree.ownedMask(true, listOf(420, 422, 4))
        assertEquals(0b101, cutAndSurf)
        assertTrue(DsHmFree.owns(cutAndSurf, 57))    // SURF
        assertFalse(DsHmFree.owns(cutAndSurf, 19))   // FLY
        assertTrue(DsHmFree.owns(cutAndSurf, 148))   // not an HM: the game's own answer
        assertEquals(0b111111, DsHmFree.ownedMask(true, (420..425).toList()))
    }
}
