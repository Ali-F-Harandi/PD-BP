package com.pokedaisy.app.companion.data

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DsWildRatesAndWideTest {
    @Test
    fun wideTablesNdsKnowsMatchesSupportedRetailCartsRevisionsAndPorts() {
        // Upstream added explicit ports for Platinum US rev 0 and Europe rev 10.
        for (revision in listOf(0, 1, 10)) {
            assertTrue(WideTables.ndsKnows("CPUE", revision), "Platinum revision $revision should support DS EXPAND")
        }
        assertFalse(WideTables.ndsKnows("CPUE", 2))
        assertTrue(WideTables.ndsKnows("CPUF", 0))

        // HeartGold / SoulSilver retail codes (rev 0).
        for (code in listOf("IPKE", "IPKD", "IPKF", "IPGE", "IPGD", "IPGF")) {
            assertTrue(WideTables.ndsKnows(code, 0), "$code rev 0 should support DS EXPAND")
            assertFalse(WideTables.ndsKnows(code, 9), "$code rev 9 must not match")
        }

        // Gen 5 retail codes (rev 0).
        for (code in listOf("IRBO", "IRBF", "IRAO", "IRAF", "IREO", "IRDO")) {
            assertTrue(WideTables.ndsKnows(code, 0), "$code rev 0 should support DS EXPAND")
        }

        // Diamond / Pearl (USA): rev 5 only (pk_nds_field.cpp's DIAMOND_PEARL_US).
        for (code in listOf("ADAE", "APAE", "ADAI", "APAI")) {
            assertTrue(WideTables.ndsKnows(code, 5), "$code rev 5 should support DS EXPAND")
            assertFalse(WideTables.ndsKnows(code, 0), "$code rev 0 isn't mapped")
        }

        // Every DsPorts entry is recognized at its declared revision.
        val samplePort = DsPorts.byCode("CPUJ") ?: DsPorts.byCode("IPKJ") ?: DsPorts.byCode("IRBJ")
        assertNotNull(samplePort, "Expected at least one DsPorts entry")
        assertTrue(WideTables.ndsKnows(samplePort.code, samplePort.revision))
        assertFalse(WideTables.ndsKnows(samplePort.code, samplePort.revision + 5))

        // Unknown / non-DS codes never match.
        assertFalse(WideTables.ndsKnows("", 0))
        assertFalse(WideTables.ndsKnows("BPEE", 0))
        assertFalse(WideTables.ndsKnows("XXXX", 0))
    }

    @Test
    fun dsWildRatesResolvesRetailPortsAndGen4CodeModEligibility() {
        // Gen 4 code-mod support (Instant Text / Reusable TMs): Platinum, HG, SS only.
        for (code in listOf("IPKE", "IPGF", "CPUE", "CPUJ")) {
            assertTrue(DsWildRates.supportsCodeMods(code), "$code should support Gen 4 code mods")
        }
        for (code in listOf("IRBO", "IRAO", "IREO", "IRDO", "BPEE", "", null)) {
            assertFalse(DsWildRates.supportsCodeMods(code), "$code must not claim Gen 4 code mod support")
        }

        // Retail wild-rate tables return non-empty [map, grass, surf] triples via both eager resolve() and lazy resolver().
        for (code in listOf("CPUE", "CPUF", "ADAE", "APAE", "IPKE", "IPKD", "IPKF", "IPGE", "IPGD", "IPGF", "IRBO", "IRBF", "IRAO", "IRAF", "IREO", "IRDO")) {
            val lazy = assertNotNull(DsWildRates.resolver(path = null, code = code), "$code lazy resolver missing")
            val rates = assertNotNull(DsWildRates.retailRatesForCode(code), "$code wild rates missing")
            assertTrue(rates.isNotEmpty(), "$code wild rates should not be empty")
            assertTrue(rates.size % 3 == 0, "$code wild rates must be triples")
            assertContentEquals(rates, lazy())
            assertContentEquals(rates, DsWildRates.resolve(path = null, code = code))
        }

        // Route 201 walks at 30 in both (headless: the rate the loaded map holds), and the Pearl table is Pearl's own.
        for (code in listOf("ADAE", "APAE")) {
            val r = DsWildRates.retailRatesForCode(code)!!
            val i = (r.indices step 3).first { r[it] == 342 }
            assertContentEquals(intArrayOf(342, 30, 0), r.copyOfRange(i, i + 3))
        }

        // Language ports fall through DsPorts to their game kind's wild rates.
        val port = DsPorts.byCode("IPKJ") ?: DsPorts.byCode("IRBJ")
        assertNotNull(port)
        val portRates = assertNotNull(DsWildRates.retailRatesForCode(port.code))
        assertTrue(portRates.isNotEmpty() && portRates.size % 3 == 0)

        assertNull(DsWildRates.resolver(path = null, code = "XXXX"))
        assertNull(DsWildRates.retailRatesForCode("XXXX"))
        assertNull(DsWildRates.resolve(path = null, code = ""))
    }
}
