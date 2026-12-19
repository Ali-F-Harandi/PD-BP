package com.pokedaisy.app.companion.data

import okio.Path.Companion.toPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * [DsRetailCode] over the DS carts at hand (each skips when its file isn't there): a retail cart proves itself, the hacks
 * that left the helpers' routines alone prove every helper, the ones that rewrote some prove only the rest.
 */
class DsRetailCodeTest {
    private val dir = File(RETAIL_ROM_DIR).parentFile.resolve("nds")
    private val all = DsHelper.entries.toSet()

    private fun proven(name: String, code: String, rev: Int): Set<DsHelper> {
        val f = File(dir, name)
        assumeTrue("$name not here", f.isFile)
        return DsRetailCode.proof(f.path.toPath(), code, rev).also { println("$name: ${it.report}") }.helpers
    }

    @Test fun everyCartHasEveryHelper() {
        assertEquals(setOf("CPUE" to 1, "IPKE" to 0, "IPGE" to 0, "IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0),
            DS_RETAIL_CODE.map { it.code to it.revision }.toSet())
        for (c in DS_RETAIL_CODE) for (h in DsHelper.entries) assertTrue("${c.code} $h", c.windows[h].orEmpty().isNotEmpty())
    }

    @Test fun retailProvesItself() {
        assertEquals(all, proven("Pokemon - Platinum Version (USA) (Rev 1).nds", "CPUE", 1))
    }

    @Test fun heartGoldAndBlack2ProveThemselves() {
        assertEquals(all, proven("Pokemon - HeartGold Version (USA).nds", "IPKE", 0))
        assertEquals(all, proven("Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced) [b].nds", "IREO", 0))
    }

    /** Data-only hacks: Renegade Platinum (every build here) changes tables and the shiny odds' byte, nothing a helper runs. */
    @Test fun renegadePlatinum() {
        for (name in listOf("Pokemon Renegade Platinum (v1.3.0).nds", "Pokemon Renegade Platinum (v1.2.0).nds",
            "Pokemon Renegade Platinum (v1.3.0) (Speed Up).nds", "Pokemon Renegade Platinum (v1.3.0) (Shiny 1 in 4096).nds")) {
            if (!File(dir, name).isFile) continue
            assertEquals(name, all, proven(name, "CPUE", 1))
        }
    }

    /** Sacred Gold / Storm Silver change no overlay and 212 bytes of the ARM9, none of them a helper's. */
    @Test fun sacredGoldAndStormSilver() {
        assertEquals(all, proven("Pokemon Sacred Gold (v1.05) (Complete).nds", "IPKE", 0))
        assertEquals(all, proven("Pokemon Storm Silver (v1.05) (Complete).nds", "IPGE", 0))
    }

    /**
     * The Redux pair's battle overlay grew at its front (the type chart with a new type) and loads 0x180 lower, so its code
     * sits where retail's does; in the ARM9 it changes the shiny odds, in a routine of its own. Every helper's routines hold.
     */
    @Test fun blazeBlack2AndVoltWhite2Redux() {
        assertEquals(all, proven("Pokemon Blaze Black 2 Redux (v1.4.1) (EVless).nds", "IREO", 0))
        assertEquals(all, proven("Pokemon Volt White 2 Redux (v1.4.1) (EVless).nds", "IRDO", 0))
    }

    /** hg-engine rewrote the battle's EXP, the bag's and the evolution's code; the party move checks and the PC / FLY calls it left. */
    @Test fun heartfeltGold() {
        assertEquals(setOf(DsHelper.CALLS, DsHelper.HM), proven("Pokemon Heartfelt Gold (v1.0.15) (Zoomed In).nds", "IPKE", 0))
    }

    /** The same engine under another hack: the same two left as they were. */
    @Test fun hgReloaded() {
        assertEquals(setOf(DsHelper.CALLS, DsHelper.HM), proven("Pokemon HG Reloaded (v0.9.6.4).nds", "IPKE", 0))
    }

    /** What the helpers' gates then say: the proven hacks get their retail cart's helpers, the others none. */
    @Test fun whatTheGatesSay() {
        fun features(name: String, code: String, rev: Int): Pair<DsCartFeatures, Boolean>? {
            val f = File(dir, name).takeIf { it.isFile } ?: return null
            val p = f.path.toPath()
            return DsWildRates.cartFeatures(p, code, rev) to (ExpShare.dsFind(code, rev, hack = DsWildRates.expShareUnproven(p, code, rev)) != null)
        }
        var ran = 0
        features("Pokemon Renegade Platinum (v1.3.0).nds", "CPUE", 1)?.let { (f, exp) ->
            assertEquals(DsWildRates.cartFeatures(null, "CPUE", 1), f)
            assertTrue(f.hmFree && f.bag && f.tradeEvo && exp)
            ran++
        }
        features("Pokemon Storm Silver (v1.05) (Complete).nds", "IPGE", 0)?.let { (f, exp) ->
            assertEquals(DsWildRates.cartFeatures(null, "IPGE", 0), f)
            assertTrue(f.hmFree && exp)
            ran++
        }
        // Gen 5's bag USE goes by the app's list of the retail items' effects, so a hack keeps the game's own bag.
        features("Pokemon Blaze Black 2 Redux (v1.4.1) (EVless).nds", "IREO", 0)?.let { (f, exp) ->
            assertEquals(DsCartFeatures(hmFree = true, tradeEvo = true), f)
            assertTrue(exp)
            ran++
        }
        features("Pokemon Heartfelt Gold (v1.0.15) (Zoomed In).nds", "IPKE", 0)?.let { (f, exp) ->
            assertEquals(DsCartFeatures(hmFree = true), f)
            assertFalse(exp)
            ran++
        }
        features("Pokemon HG Reloaded (v0.9.6.4).nds", "IPKE", 0)?.let { (f, exp) ->
            assertEquals(DsCartFeatures(hmFree = true), f)
            assertFalse(exp)
            ran++
        }
        assumeTrue("no DS hacks here", ran > 0)
    }
}
