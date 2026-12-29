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
    fun `MODERN on every Gen 4 cart EXP SHARE knows, not on Gen 5's`() {
        for ((code, rev) in listOf("CPUE" to 0, "CPUE" to 1, "CPUE" to 10, "CPUF" to 0, "CPUS" to 0, "CPUD" to 0, "ADAE" to 5, "APAE" to 5,
            "IPKE" to 0, "IPGE" to 0, "IPKE" to 10, "IPGE" to 10, "IPKD" to 0, "IPGD" to 0, "IPKF" to 0, "IPGS" to 0, "IPKI" to 0, "IPGK" to 0, "IPKJ" to 0))
            assertTrue("$code rev $rev", ExpShare.dsFind(code, rev, hack = false)?.modern != null)
        for ((code, rev) in listOf("IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0))
            assertNull("$code rev $rev", ExpShare.dsFind(code, rev, hack = false)?.modern)
        for ((code, rev) in listOf("ADAF" to 5, "APAK" to 0, "ADAE" to 13, "CPUI" to 0)) assertTrue(code, ExpShare.dsFind(code, rev, hack = false)?.modern != null)
        for ((code, rev) in listOf("ADAJ" to 0, "ADAJ" to 5, "APAJ" to 1, "APAJ" to 6)) {
            val found = ExpShare.dsFind(code, rev, hack = false)
            assertTrue("$code rev $rev", found != null && found.modern == null)
        }
        assertNull("a hack that isn't proven", ExpShare.dsFind("ADAE", 5, hack = true))
    }

    /** pk_nds_field.cpp's EXP_MODERN / EXP_MODERN_DP: what MODERN's places read in the cart, by offset. */
    private fun modernPlaces(dp: Boolean): Map<Int, Int> {
        val pay = if (dp) listOf(0x4208, 0xD003, 0x9808, 0x309C, 0x6800, 0x900D, 0x9806, 0x2832, 0xD106, 0x9808, 0x30A0, 0x9008, 0x6801, 0x980D, 0x1840, 0x900D)
            else listOf(0x4208, 0xD003, 0x9809, 0x309C, 0x6800, 0x900E, 0x9806, 0x2833, 0xD106, 0x9809, 0x30A0, 0x9009, 0x6801, 0x980E, 0x1840, 0x900E)
        return mapOf(0 to 0x2106, 0xA to 0x0400, 0xC to 0x0C00, 0xE to 0x2101) + pay.withIndex().associate { (i, w) -> 0x16C + 2 * i to w }
    }

    /** Every Gen 4 cart here: MODERN's code is in its battle overlay once, within reach of where the native side looks, exactly where
     * [ExpShare.dsFind] offers it. */
    @Test
    fun `MODERN's places on the carts themselves`() {
        val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")
        var ran = 0
        for (file in nds.listFiles().orEmpty().filter { it.name.endsWith(".nds") }.sortedBy { it.name }) withRomFile(file.toOkioPath()) { f ->
            val header = f.readFully(0, 0x200)
            val code = String(header, 0x0C, 4, Charsets.US_ASCII)
            val rev = header[0x1E].toInt() and 0xFF
            val family = code.take(3)
            val (overlay, distance) = when (family) {
                "CPU" -> 16 to 0x7184
                "IPK", "IPG" -> 12 to 0x723C
                "ADA", "APA" -> 11 to 0x6EE4
                else -> return@withRomFile
            }
            val body = runCatching { DsRetailCode.overlay(f, header, overlay) }.getOrNull()?.second
            fun op(at: Int) = (body!![at].toInt() and 0xFF) or (body[at + 1].toInt() and 0xFF shl 8)
            fun places(words: Map<Int, Int>) = if (body == null) emptyList() else (0..body.size - 0x200 step 2).filter { at -> words.all { (o, w) -> op(at + o) == w } }
            val calc = places(mapOf(0 to 0xB5F8, 2 to 0xB082, 0x100 to 0x0844, 0x102 to 0x9901, 0x104 to 0x1C20, 0x142 to 0x9901))
            val getExp = places(modernPlaces(dp = family == "ADA" || family == "APA"))
            val off = if (calc.size == 1 && getExp.size == 1) getExp[0] - calc[0] - distance else null
            println("DSMODERN ${file.name}|$code $rev|calc ${calc.size} getExp ${getExp.size} off ${off?.toString(16)}")
            val hack = file.name.startsWith("Pokemon ") && !file.name.startsWith("Pokemon - ")
            if (hack) return@withRomFile
            val offered = ExpShare.dsFind(code, rev, hack = false) ?: return@withRomFile
            assertEquals(file.name, offered.modern != null, getExp.size == 1)
            if (offered.modern != null) assertTrue("${file.name} $off", off != null && off in -0x100..0x100)
            ran++
        }
        assumeTrue("no Gen 4 carts in $nds", ran > 0)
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
