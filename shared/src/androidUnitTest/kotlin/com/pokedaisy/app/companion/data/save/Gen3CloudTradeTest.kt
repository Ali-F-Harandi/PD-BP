package com.pokedaisy.app.companion.data.save

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * A trade between friends' saves through the cloud, one side at a time ([Gen3CloudTrade]): the same results as the games
 * (and [Gen3Trade], which has both saves at hand), and the website's gen3-trade.js / gen3-edit.js steps.
 */
class Gen3CloudTradeTest {
    private val kadabra = 64
    private val alakazam = 65
    private val treecko = 277

    private fun save(format: Gen3SaveFormat, mons: List<ByteArray> = emptyList(), national: Boolean = false, sevii: Boolean = true): Gen3SaveEditor {
        val (sb2, sb1, storage) = SyntheticSave.blocks(format)
        storage.fill(0, 4, 4 + 14 * 30 * 80)
        mons.forEachIndexed { i, m -> m.copyInto(storage, 4 + i * 80) }
        fun setFlag(id: Int) { val o = format.flagsOff + id / 8; sb1[o] = (sb1[o].toInt() or (1 shl (id % 8))).toByte() }
        if (national) {
            sb2[format.nationalMagicOff] = format.nationalMagic.toByte()
            SyntheticSave.le16(sb1, format.varsOff + (format.nationalVar - 0x4000) * 2, format.nationalVarValue)
            setFlag(format.nationalFlag)
        }
        if (sevii && format.linkRsFlag >= 0) setFlag(format.linkRsFlag)
        return Gen3CloudTrade.open(SyntheticSave.file(format, SyntheticSave.Slot(7, 2, sb2, sb1, storage), null))!!
    }

    private fun mon(species: Int, nickname: String, pid: Long) =
        SyntheticSave.mon(pid, 0x0BAD_F00DL, species, exp = 2000, nickname = nickname)

    @Test
    fun aTradeBothWaysOneSideAtATime() {
        val emerald = save(Gen3SaveFormat.EMERALD, listOf(mon(kadabra, "KADABRA", 0xA11CE)))
        val red = save(Gen3SaveFormat.FIRERED_LEAFGREEN, listOf(mon(treecko, "LEAF", 0xB0B)), national = true)
        val e = Gen3CloudTrade.sideOf(emerald, "EMERALD", english = true)
        val r = Gen3CloudTrade.sideOf(red, "FIRERED", english = true)

        // Both are in the other game's regional dex (TREECKO is Hoenn's, KADABRA in both), so the games would trade them.
        assertNull(Gen3CloudTrade.blocker(red.data.mon(BoxSlot(0, 0)), r, e))
        assertNull(Gen3CloudTrade.blocker(emerald.data.mon(BoxSlot(0, 0)), e, r))

        val offered = Gen3CloudTrade.record(emerald, BoxSlot(0, 0))
        Gen3CloudTrade.takeOut(emerald, BoxSlot(0, 0))
        val back = Gen3CloudTrade.record(red, BoxSlot(0, 0))
        Gen3CloudTrade.takeOut(red, BoxSlot(0, 0))

        val evo = Gen3CloudTrade.evolution(Gen3BoxMon.read(offered, 0), r)
        assertEquals(alakazam, evo?.into)
        val atRed = Gen3CloudTrade.receive(red, offered, evo)
        val atEmerald = Gen3CloudTrade.receive(emerald, back, Gen3CloudTrade.evolution(Gen3BoxMon.read(back, 0), e))
        Gen3CloudTrade.afterTrade(red, e.family)
        Gen3CloudTrade.afterTrade(emerald, r.family)

        val landed = red.data.mon(atRed)
        assertEquals(alakazam, landed.species)
        assertEquals("ALAKAZAM", landed.nickname)
        assertTrue(red.caught(kadabra) && red.caught(alakazam))
        assertEquals(treecko, emerald.data.mon(atEmerald).species)
        assertEquals("LEAF", emerald.data.mon(atEmerald).nickname)
        assertTrue(emerald.caught(treecko))
        assertFalse(Gen3CloudTrade.holds(emerald, Gen3BoxMon.read(offered, 0)))
        assertTrue(Gen3CloudTrade.holds(red, Gen3BoxMon.read(offered, 0)))
        try { Gen3CloudTrade.receive(red, offered, null); fail("the same Pokémon twice") } catch (_: TradeRefused) {}
        for (ed in listOf(emerald, red)) assertNotNull(Gen3CloudTrade.open(ed.build()))
    }

    @Test
    fun theGamesRulesAndRubySapphiresNationalDex() {
        val red = save(Gen3SaveFormat.FIRERED_LEAFGREEN, listOf(mon(treecko, "LEAF", 1)), sevii = false)
        val ruby = save(Gen3SaveFormat.RUBY_SAPPHIRE)
        val r = Gen3CloudTrade.sideOf(red, "FIRERED", true)
        val ru = Gen3CloudTrade.sideOf(ruby, "RUBY", true)
        assertTrue(Gen3CloudTrade.blocker(red.data.mon(BoxSlot(0, 0)), r, ru)!!.contains("Sevii"))
        assertFalse(ruby.nationalDex)
        Gen3CloudTrade.afterTrade(ruby, "E")
        assertTrue(ruby.nationalDex)
        val other = save(Gen3SaveFormat.RUBY_SAPPHIRE)
        Gen3CloudTrade.afterTrade(other, "RS")
        assertFalse("Ruby with Sapphire gives nothing", other.nationalDex)
        assertTrue(Gen3CloudTrade.englishRetail("Pokémon Emerald"))
        assertFalse(Gen3CloudTrade.englishRetail("Pokémon Edición Esmeralda"))
    }
}
