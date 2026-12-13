package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.RomIdentityReader
import okio.Path.Companion.toPath
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ROM hacks trading between friends through the cloud ([CloudTradeSave.Gen3] over [Gen3CloudTrade]'s hack side): two
 * saves of one hack trade, one side at a time, by its own rules; another hack or a retail game can't link. Over the
 * player's own ROMs and saves (skipped where they're missing).
 */
class HackCloudTradeTest {
    // ROM hacks' saves are behind FeatureFlags.saveEditorHacks (off); these tests read them.
    init { com.pokedaisy.app.companion.data.save.SaveEditorHacks.enabled = true }

    private val roms = File(RETAIL_ROM_DIR)
    private val saves = File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA")
    private val discord = File(roms.parentFile, "rom saves from discord")

    private fun open(rom: File, save: File): CloudTradeSave.Gen3 {
        val reader = RomIdentityReader.forPath(rom.absolutePath.toPath())
        val format = requireNotNull(Gen3SaveReader.formatFor(reader) { rom.length() })
        val rules = Gen3SaveReader.rulesFor(reader, format, rom.path)
        return CloudTradeSave.Gen3(requireNotNull(Gen3CloudTrade.openHack(save.readBytes(), format, rules)), rom.nameWithoutExtension.uppercase(), true)
    }

    @Test
    fun twoSavesOfOneHackTradeAndOthersCantLink() {
        val rom = File(roms, "Pokemon Lazarus (v2.0).gba")
        val a = File(saves, "Pokemon Lazarus (v2.0).srm")
        val b = File(discord, "saves/Pokemon - Lazarus.sav")
        assumeTrue("needs Lazarus and two of its saves", rom.isFile && a.isFile && b.isFile)
        val mine = open(rom, a)
        val theirs = open(rom, b)
        assertEquals("E:lazarus", mine.facts.family)
        assertEquals(mine.facts.family, theirs.facts.family)
        // B's first PC Pokémon to A, one side at a time.
        val (at, mon) = theirs.pc.first()
        assertNull(theirs.outgoingBlocker(mon, mine.facts))
        val record = theirs.record(at)
        assertNull(mine.incomingBlocker(record, theirs.facts))
        theirs.takeOut(at)
        val landed = mine.receive(record, null)
        assertTrue(mine.holds(record))
        assertTrue(!theirs.holds(record))
        assertFailsWith<TradeRefused> { mine.receive(record, null) }
        // Both saves still read in the hack's own layout, the Pokémon where it went.
        val again = Gen3SaveData((Gen3SaveFile.parse(mine.build(), mine.editor.file.format, mine.editor.file.rules) as Gen3SaveFile.Parsed.Ok).save)
        assertEquals(null, again.mismatch())
        assertEquals(mon.personality, again.mon(landed).personality)
        assertEquals(mon.species, again.mon(landed).species)
        // Another hack, or a retail game: no link.
        assertNotNull(mine.outgoingBlocker(mine.pc.first().second, CloudTradeSave.Facts("E:seaglass", national = true)))
        assertNotNull(mine.outgoingBlocker(mine.pc.first().second, CloudTradeSave.Facts("E", national = true)))
    }

    @Test
    fun aHackEvolvesByItsOwnListAndRenamesByItsOwnNames() {
        val rom = File(roms, "Pokemon Unbound (v2.1.1.1).gba")
        val save = File(saves, "Pokemon - Unbound (v2.1.1.1).sav")
        assumeTrue("needs Unbound and its save", rom.isFile && save.isFile)
        val side = open(rom, save)
        val rules = side.editor.file.rules
        val evo = requireNotNull((rules.tradeEvolutions ?: tradeEvolutions).firstOrNull { it.item == 0 })
        // A party Pokémon made into the species that trade-evolves, still called by its species' name.
        val lead = side.editor.data.party[0].mon
        val name = requireNotNull(rules.speciesName(evo.species))
        val record = lead.withChanges(species = evo.species, nickname = Gen3Names.encode(name.uppercase(), 10), heldItem = 0)
        // From "a friend": this save doesn't hold it under another personality.
        val friend = Gen3BoxMon.read(record, 0, rules).let { m ->
            val p = (m.personality + 1) and 0xFFFFFFFFL
            Gen3BoxMon.read(record, 0, rules).withPersonality(p)
        }
        assertEquals(evo.into, side.evolvesInto(friend, null))
        val at = side.receive(friend, null)
        val got = side.editor.data.mon(at)
        assertEquals(evo.into, got.species)
        assertEquals(rules.speciesName(evo.into)?.uppercase(), got.nickname)
        println("Unbound: ${rules.speciesName(evo.species)} -> ${got.nickname}")
    }
}
