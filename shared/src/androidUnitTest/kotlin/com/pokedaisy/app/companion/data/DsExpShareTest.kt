package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** EXP SHARE on the DS ([ExpShare.dsFind]): Gen 4's and Gen 5's US carts, on every DS core. */
class DsExpShareTest {
    @Test
    fun `the Gen 4 and Gen 5 US carts, nothing else`() {
        for ((code, rev) in listOf("CPUE" to 1, "IPKE" to 0, "IPGE" to 0, "IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0)) {
            assertTrue("$code rev $rev", ExpShare.dsFind(code, rev, hack = false)?.ds == true)
        }
        assertNull("Renegade Platinum", ExpShare.dsFind("CPUE", 1, hack = true))
        assertNull("a Redux build", ExpShare.dsFind("IREO", 0, hack = true))
        // Gen 5's other languages, and Diamond / Pearl's other revisions (other addresses): not checked.
        for ((code, rev) in listOf("IRBF" to 0, "IREF" to 0, "ADAE" to 0, "ADAF" to 0, "ADAJ" to 1))
            assertNull("$code rev $rev", ExpShare.dsFind(code, rev, hack = false))
    }

    @Test
    fun `the other Gen 4 carts, found by their code`() {
        for ((code, rev) in listOf("CPUE" to 0, "CPUE" to 10, "CPUF" to 0, "CPUS" to 0, "IPKD" to 0, "IPGF" to 0, "IPKE" to 10, "IPGE" to 10, "IPKS" to 0,
            "IPGI" to 0, "IPKK" to 0, "IPGJ" to 0, "CPUI" to 0, "ADAI" to 5, "APAI" to 5,
            "ADAF" to 5, "APAF" to 5, "ADAS" to 5, "APAS" to 5, "ADAD" to 5, "APAD" to 5, "ADAK" to 0, "APAK" to 0,
            "ADAJ" to 0, "ADAJ" to 5, "APAJ" to 0, "APAJ" to 1, "APAJ" to 5, "APAJ" to 6)) {
            assertTrue("$code rev $rev", ExpShare.dsFind(code, rev, hack = false)?.ds == true)
        }
    }

    @Test
    fun `Diamond and Pearl, their USA revision 5`() {
        for (code in listOf("ADAE", "APAE")) for (rev in listOf(5, 13)) assertTrue("$code $rev", ExpShare.dsFind(code, rev, hack = false)?.ds == true)
    }

    @Test
    fun `German Platinum only where its own cart has the routine`() {
        assertTrue(ExpShare.dsFind("CPUD", 0, hack = false)?.ds == true)
        assertNull(ExpShare.dsFind("CPUD", 0, hack = true))
        val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")
        // The check itself, on the carts here: each has the routine at its own address and not at a neighbour's.
        val carts = mapOf(
            "Pokemon - Platinum Version (USA) (Rev 1).nds" to 0x02241D34L, "Pokemon - Platinum Version (USA).nds" to 0x02241D34L,
            "Pokemon - Platinum Version (Europe) (Rev 10).nds" to 0x02241D34L, "Pokemon - Version Platine (France).nds" to 0x0224201CL,
            "Pokemon - Edicion Platino (Spain).nds" to 0x0224203CL,
        ).filterKeys { File(nds, it).isFile }
        assumeTrue("no Platinum in $nds", carts.isNotEmpty())
        val german = DsExpRoutine.UNSEEN_CARTS.getValue("CPUD" to 0)
        for ((name, at) in carts) {
            val rom = File(nds, name).toOkioPath()
            assertTrue(name, DsExpRoutine.at(rom, DsExpRoutine.Place(16, at)))
            assertFalse("$name at the German address", DsExpRoutine.at(rom, german))
            assertTrue("$name taken for a German cart", DsWildRates.expShareUnproven(rom, "CPUD", 0))
        }
        // The German one is where both neighbours put it: 0x40 below France's, 0x60 below Spain's (NdsPortsGen's own words).
        assertEquals(german.address, 0x0224201CL - 0x40)
        assertEquals(german.address, 0x0224203CL - 0x60)
    }

    @Test
    fun `Boundless Black 2 - its own routine shares, so OFF or ON, on the builds tried`() {
        for (b in BoundlessBlack2.BUILDS) {
            val f = ExpShare.dsFind(BoundlessBlack2.CODE, 0, hack = true, boundless = b)
            if (BoundlessBlack2.gen5QolProven(b)) {
                assertTrue(b.version, f?.ds == true && f.gameDivides && f.full.isEmpty())
            } else {
                assertNull(b.version, f)
            }
        }
        assertNull("an unknown build", ExpShare.dsFind(BoundlessBlack2.CODE, 0, hack = false, boundless = null))
    }
}
