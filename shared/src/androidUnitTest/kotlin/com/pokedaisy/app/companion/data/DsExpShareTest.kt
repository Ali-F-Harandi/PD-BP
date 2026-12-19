package com.pokedaisy.app.companion.data

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** EXP SHARE on the DS ([ExpShare.dsFind]): Gen 4's and Gen 5's US carts, on every DS core. */
class DsExpShareTest {
    @Test
    fun `the Gen 4 and Gen 5 US carts, nothing else`() {
        for ((code, rev) in listOf("CPUE" to 1, "IPKE" to 0, "IPGE" to 0, "IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0)) {
            assertTrue("$code rev $rev", ExpShare.dsFind(code, rev, hack = false)?.ds == true)
        }
        assertNull("Renegade Platinum", ExpShare.dsFind("CPUE", 1, hack = true))
        assertNull("a Redux build", ExpShare.dsFind("IREO", 0, hack = true))
        // Platinum rev 0, German Platinum and Gen 5's other languages (other addresses): not checked.
        for ((code, rev) in listOf("CPUE" to 0, "CPUD" to 0, "IRBF" to 0, "IREF" to 0))
            assertNull("$code rev $rev", ExpShare.dsFind(code, rev, hack = false))
    }

    @Test
    fun `the other Gen 4 carts, found by their code`() {
        for ((code, rev) in listOf("CPUF" to 0, "CPUS" to 0, "IPKD" to 0, "IPGF" to 0, "IPKE" to 10, "IPGE" to 10, "IPKS" to 0,
            "IPGI" to 0, "IPKK" to 0, "IPGJ" to 0)) {
            assertTrue("$code rev $rev", ExpShare.dsFind(code, rev, hack = false)?.ds == true)
        }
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
