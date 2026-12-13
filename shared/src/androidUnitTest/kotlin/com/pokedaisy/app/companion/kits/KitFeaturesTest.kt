package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.ExpShare
import com.pokedaisy.app.companion.data.HmFree
import com.pokedaisy.app.companion.data.InstantText
import com.pokedaisy.app.companion.data.KitFeatureFinds
import com.pokedaisy.app.companion.data.LittleEndianBytes
import com.pokedaisy.app.companion.data.PokemonCenter
import com.pokedaisy.app.companion.data.QuietPatches
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.ReusableTms
import com.pokedaisy.app.companion.data.WildEncounters
import okio.Path.Companion.toPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.zip.CRC32

/**
 * A kit's `[features]` (KitFeatures): its parsing, and each QoL feature found at a kit's place in retail Emerald /
 * FireRed / Ruby giving exactly what the app's own search finds there, nothing when the place's CRC32 is wrong or
 * the code there isn't the feature's, and nothing for a feature it turns off.
 */
class KitFeaturesTest {
    private fun features(text: String) = KitFeatures.read(KitToml.parse(text).table("features")!!, "features")

    private fun refused(text: String): String =
        try { features(text); fail("taken: $text"); "" } catch (e: KitError) { e.message.orEmpty() }

    @Test
    fun theTableReads() {
        val f = features("""
            [features]
            off = ['lowHpBeep', 'fieldPoison']
            wildEncounters = { at = 0x0804A1B0, crc32 = '1A2B3C4D' }
            hmFree = [{ at = 0x08000100, crc32 = '00000001' }, { at = 0x08000200, crc32 = '00000002' }]
        """.trimIndent())
        assertEquals(setOf(KitFeature.LOW_HP_BEEP, KitFeature.FIELD_POISON), f.off)
        assertEquals(listOf(KitHint(0x0804A1B0, 0x1A2B3C4DL)), f.hints[KitFeature.WILD_ENCOUNTERS])
        assertEquals(2, f.hints[KitFeature.HM_FREE]?.size)
        assertTrue(!f.offers(KitFeature.LOW_HP_BEEP) && f.offers(KitFeature.INSTANT_TEXT))
    }

    @Test
    fun badTablesAreRefused() {
        assertTrue(refused("[features]\noff = ['fly']").contains("can't name fly"))
        assertTrue(refused("[features]\nturbo = { at = 0x08000100, crc32 = '00000001' }").contains("isn't something"))
        assertTrue(refused("[features]\nhmFree = { at = 0x08000100, crc32 = '00000001' }").contains("takes 2 places"))
        assertTrue(refused("[features]\ninstantText = { at = 0x02000100, crc32 = '00000001' }").contains("isn't a place of code"))
        assertTrue(refused("[features]\ninstantText = { at = 0x08000101, crc32 = '00000001' }").contains("isn't a place of code"))
        assertTrue(refused("[features]\ninstantText = { at = 0x08000100 }").contains("crc32"))
        assertTrue(refused("[features]\ninstantText = { at = 0x08000100, crc32 = '1', code = 'x' }").contains("only `at` and `crc32`"))
        assertTrue(refused("[features]\noff = ['expShare']\nexpShare = { at = 0x08000100, crc32 = '00000001' }").contains("also off"))
    }

    @Test
    fun aKitsFeaturesComeWithItsBuilds() {
        val kit = GameKits.read("""
            format = 1
            [kit]
            id = 'test.features'
            name = 'Test'
            author = 'Test'
            version = 1
            [game]
            title = 'Test'
            engine = 'emerald'
            [config]
            base = 'emerald'
            [features]
            off = ['instantText']
            [build.a]
            sha1 = '0123456789012345678901234567890123456789'
            [build.b]
            sha1 = '1123456789012345678901234567890123456789'
            [build.b.features]
            off = ['reusableTms']
        """.trimIndent(), official = false)
        val (a, b) = kit.matchable()
        assertEquals(setOf(KitFeature.INSTANT_TEXT), a.features?.off)
        assertEquals(setOf(KitFeature.REUSABLE_TMS), b.features?.off)
    }

    private fun rom(name: String): ByteArray? = File(RETAIL_ROM_DIR + name).takeIf { it.isFile }?.readBytes()

    private fun hint(rom: ByteArray, at: Long): KitHint {
        val o = (at - 0x08000000L).toInt()
        return KitHint(at, CRC32().apply { update(rom, o, KitHint.BYTES) }.value)
    }

    private fun writes(p: InstantText.Patch?) = p?.writes?.map { it.addr to it.value.toList() }

    /** Every feature at its place in [name]: the same as searched; a wrong CRC32 and a wrong place find nothing. */
    private fun sameAtTheirPlaces(name: String) {
        val bytes = rom(name)
        assumeTrue("$name not found", bytes != null)
        val rom = bytes!!
        val r = LittleEndianBytes(rom)
        val path = (RETAIL_ROM_DIR + name).toPath()

        // The places the app's own search matches at.
        val wild = WildEncounters.find(r)
        val wildAt = (0 until rom.size - 64 step 2).first { WildEncounters.findAt(r, it) == wild }
        val tms = ReusableTms.find(r)
        val text = InstantText.find(r)
        val textAt = (0 until 0x10000 step 2).first { writes(InstantText.findAt(r, listOf(it))) == writes(text) }
        val hm = HmFree.locate(r)!!
        val getexp = ExpShare.getexp(r)!!
        val quiet = QuietPatches.find(r)!!
        val center = PokemonCenter.find(r)!!
        val places = KitFeatures(hints = mapOf(
            KitFeature.WILD_ENCOUNTERS to listOf(hint(rom, 0x08000000L + wildAt)),
            KitFeature.REUSABLE_TMS to tms.map { hint(rom, it.at) },
            KitFeature.INSTANT_TEXT to listOf(hint(rom, 0x08000000L + textAt)),
            KitFeature.HM_FREE to listOf(hint(rom, hm.check), hint(rom, hm.surf)),
            KitFeature.EXP_SHARE to listOf(hint(rom, 0x08000000L + getexp)),
            KitFeature.LOW_HP_BEEP to listOf(hint(rom, quiet.beep!!.writes[0].addr - 2)),
            KitFeature.FIELD_POISON to listOf(hint(rom, quiet.poison!!.writes[0].addr)),
            KitFeature.POKEMON_CENTER to listOf(hint(rom, center.specials)),
        ))
        val at = KitFeatureFinds(path, places)
        assertEquals(wild, at.wild())
        assertEquals(tms.map { it.at to it.branch }, at.tms().map { it.at to it.branch })
        assertEquals(writes(text), writes(at.text()))
        assertEquals(hm.patch.writes.map { it.addr to it.value.toList() }, at.hm()?.writes?.map { it.addr to it.value.toList() })
        val exp = ExpShare.find(r)!!
        assertEquals(exp.sentPokes, at.exp()?.sentPokes)
        assertEquals(exp.full.map { it.addr }, at.exp()?.full?.map { it.addr })
        assertNotNull(at.cap())
        assertEquals(writes(quiet.beep), writes(at.quiet()?.beep))
        assertEquals(writes(quiet.poison), writes(at.quiet()?.poison))
        assertEquals(center.specials, at.center()?.specials)
        assertTrue(at.refused.toString(), at.refused.isEmpty())

        // A CRC32 that isn't the ROM's: nothing, and no search elsewhere.
        val wrong = KitFeatureFinds(path, KitFeatures(hints = places.hints.mapValues { (_, h) -> h.map { it.copy(crc32 = it.crc32 xor 1) } }))
        assertEquals(0L, wrong.wild())
        assertTrue(wrong.tms().isEmpty())
        assertNull(wrong.text()); assertNull(wrong.hm()); assertNull(wrong.exp()); assertNull(wrong.cap())
        assertNull(wrong.quiet()); assertNull(wrong.center())
        assertEquals(KitFeature.entries.toSet() - KitFeature.LEVEL_CAP, wrong.refused.keys)

        // A place whose CRC32 holds but isn't the feature's code (each one's place moved to another's).
        val moved = KitFeatureFinds(path, KitFeatures(hints = mapOf(
            KitFeature.WILD_ENCOUNTERS to listOf(hint(rom, 0x08000000L + getexp)),
            KitFeature.INSTANT_TEXT to listOf(hint(rom, 0x08000000L + wildAt)),
            KitFeature.EXP_SHARE to listOf(hint(rom, 0x08000000L + textAt)),
        )))
        assertEquals(0L, moved.wild()); assertNull(moved.text()); assertNull(moved.exp())

        // Turned off: nothing, whatever the ROM has.
        val off = KitFeatureFinds(path, KitFeatures(off = KitFeature.entries.toSet()))
        assertEquals(0L, off.wild()); assertTrue(off.tms().isEmpty()); assertNull(off.text()); assertNull(off.hm())
        assertNull(off.exp()); assertNull(off.cap()); assertNull(off.quiet()); assertNull(off.center())

        // No kit: the app's own search.
        val none = KitFeatureFinds(path, null)
        assertEquals(wild, none.wild()); assertEquals(writes(text), writes(none.text()))
    }

    @Test fun emerald() = sameAtTheirPlaces("Pokemon - Emerald Version (USA, Europe).gba")

    @Test fun fireRed() = sameAtTheirPlaces("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba")

    /** Ruby's INSTANT TEXT takes two places: UpdateWindowText's PrintNextChar call and the delay. */
    @Test
    fun rubysTextTakesTwoPlaces() {
        val name = "Pokemon - Ruby Version (USA, Europe) (Rev 1).gba"
        val bytes = rom(name)
        assumeTrue("$name not found", bytes != null)
        val r = LittleEndianBytes(bytes!!)
        val text = InstantText.find(r)!!
        val delay = (text.writes[0].addr - 0x08000000L).toInt()
        val print = (0 until delay step 2).first { writes(InstantText.findAt(r, listOf(it, delay))) == writes(text) }
        val at = KitFeatureFinds((RETAIL_ROM_DIR + name).toPath(), KitFeatures(hints = mapOf(
            KitFeature.INSTANT_TEXT to listOf(hint(bytes, 0x08000000L + print), hint(bytes, 0x08000000L + delay)))))
        assertEquals(writes(text), writes(at.text()))
    }
}
