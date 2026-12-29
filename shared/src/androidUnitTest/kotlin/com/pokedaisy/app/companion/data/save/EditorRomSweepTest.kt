package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import okio.Path.Companion.toPath
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Every ROM the player has, as the SAVE EDITOR would take it (skipped without the ROM folder): a GBA ROM it opens
 * reads its save with each party level matching its experience and every species, move and item named; the layouts it
 * can't read are turned away rather than opened; each DS cart gets its own tables and its trade family.
 */
class EditorRomSweepTest {
    // ROM hacks' saves are behind FeatureFlags.saveEditorHacks (off); these tests read them.
    init { com.pokedaisy.app.companion.data.save.SaveEditorHacks.enabled = true }

    private val gba = File(RETAIL_ROM_DIR)
    private val nds = gba.parentFile.resolve("nds")
    private val saveDirs = listOf(
        File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA"), gba, gba.parentFile.resolve("rom saves from discord/saves"),
    )

    @Test fun everyGbaRomTheEditorOpensReadsItsSaveRight() {
        val roms = gba.listFiles { f -> f.name.endsWith(".gba") }?.sortedBy { it.name }.orEmpty()
        assumeTrue("needs the ROM folder", roms.isNotEmpty())
        val failures = mutableListOf<String>()
        var checked = 0
        for (rom in roms) {
            val reader = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(rom.absolutePath.toPath())
            val format = Gen3SaveReader.formatFor(reader, rom.path) { rom.length() }
            if (rom.name.startsWith("Pokemon Clover")) assertEquals(Gen3SaveFormat.CLOVER, format, rom.name)
            if (rom.name.startsWith("Pokemon Elysium")) assertEquals(Gen3SaveFormat.ELYSIUM, format, rom.name)
            // Its bag isn't FireRed's: turned away (Gen3SaveReader.NOT_RETAIL_SAVES) until its layout is mapped.
            if (rom.name.startsWith("Pokemon FireRed & LeafGreen+")) assertNull(format, rom.name)
            // Retail Ruby rev 0 edited in place with its own species and moves: turned away rather than read (and traded) as Ruby.
            if (rom.name.startsWith("Pokemon Light Platinum")) assertNull(format, rom.name)
            if (rom.name == "Pokemon - Ruby Version (USA, Europe).gba") assertEquals(Gen3SaveFormat.forGameCode("AXVE"), format, rom.name)
            format ?: continue
            val rules = Gen3SaveReader.rulesFor(reader, format, rom.path)
            // Each game's own pocket numbers: a Poké Ball in BALLS, TM01 in the TM pocket (FireRed numbers them otherwise).
            if (rules.itemName(4) != null) assertEquals(BagPocket.BALLS, rules.pocketOf(4), "${rom.name}: item 4's pocket")
            val tm01 = (1 until 1000).firstOrNull { rules.itemName(it)?.uppercase() == "TM01" }
            if (tm01 != null) assertEquals(BagPocket.TMHM, rules.pocketOf(tm01), "${rom.name}: TM01's pocket")
            val save = saveDirs.flatMap { d -> listOf("${rom.nameWithoutExtension}.sav", "${rom.nameWithoutExtension}.srm").map { File(d, it) } }
                .firstOrNull { it.isFile } ?: continue
            val ready = Gen3SaveReader.open(save.absolutePath.toPath(), format, rules) as? Gen3SaveReader.Result.Ready ?: continue
            checked++
            val d = Gen3SaveData(ready.save)
            val problems = mutableListOf<String>()
            d.party.forEach { p ->
                // Clover's save was retail FireRed's (it loads it), its Pokémon now on Clover's growth rates.
                if (p.level != p.mon.level && !rom.name.startsWith("Pokemon Clover")) problems += "Lv ${p.level} reads ${p.mon.level}"
                if (rules.speciesName(p.mon.species).isNullOrEmpty()) problems += "species ${p.mon.species}"
                p.mon.moves.filter { it != 0 }.forEach { m -> if (rules.moveName(m).isNullOrEmpty()) problems += "move $m" }
            }
            BagPocket.entries.filter { pk -> format.pockets.any { it.pocket == pk } }.forEach { pk ->
                d.pocket(pk).forEach { if (rules.itemName(it.item).isNullOrEmpty()) problems += "item ${it.item}" }
            }
            (0 until format.boxes).flatMap { d.boxMons(it) }.filter { !it.isEmpty && !it.isBadEgg }
                .forEach { if (it.level !in 1..100) problems += "PC Lv ${it.level}" }
            if (problems.isNotEmpty()) failures += "${rom.name}: ${problems.distinct().take(6)}"
        }
        println("EditorRomSweepTest: $checked GBA saves checked")
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    @Test fun everyDsCartGetsItsOwnTablesAndFamily() {
        val carts = nds.listFiles { f -> f.name.endsWith(".nds") }?.sortedBy { it.name }.orEmpty()
        assumeTrue("needs the DS ROM folder", carts.isNotEmpty())
        for (cart in carts) {
            val p = cart.absolutePath.toPath()
            val g4 = NdsArt.readSaveTables(p)
            val g5 = if (g4 == null) NdsArt.readGen5SaveTables(p) else null
            val n = cart.name
            when {
                // hg-engine: species past 493, moves past 467.
                n.startsWith("Pokemon Heartfelt Gold") -> {
                    assertEquals("heartfelt-gold", g4?.family, n)
                    assertEquals(Gen4Layout.HEARTFELT, g4?.layout, n)
                    assertEquals(1025, g4?.dexIds?.size, n)
                }
                n.startsWith("Pokemon Origin HeartGold") -> {
                    assertEquals("origin-heartgold", g4?.family, n)
                    assertEquals(Gen4Layout.ORIGIN, g4?.layout, n)
                    assertEquals(1025, g4?.dexIds?.size, n)
                }
                // Its record shapes for the editor aren't checked: turned away.
                n.startsWith("Pokemon HG Reloaded") -> assertNull(g4, n)
                // Under the first US print's header with tables of their own: turned away.
                n.startsWith("Pokemon Platinum Redux") || n.startsWith("Pokemon Following Renegade") || n.contains("(Fairy Type)") ->
                    assertNull(g4, n)
                // Every print of the retail game.
                Regex("Pokemon - .*(Platinum|Platino|Platine).*").matches(n) -> {
                    assertEquals(RETAIL, g4?.family, n)
                    assertEquals(Gen4Layout.PLATINUM, g4?.layout, n)
                    assertEquals(264, g4?.tmMove(328), "$n: TM01")
                    assertTrue(com.pokedaisy.app.companion.data.RomIdentityReader.forPath(p).ndsPlatinumSave(), n)
                }
                // v0.8 isn't known yet: turned away.
                n.startsWith("Pokemon Platinum Reforged (v0.8") -> assertNull(g4, n)
                n.startsWith("Pokemon Platinum Reforged") -> {
                    assertEquals("platinum-reforged", g4?.family, n)
                    assertEquals(Gen4Layout.PLATINUM, g4?.layout, n)
                    assertEquals(264, g4?.tmMove(328), "$n: TM01")
                }
                n.startsWith("Pokemon Platinum Kaizo") -> assertEquals("platinum-kaizo", g4?.family, n)
                n.startsWith("Pokemon Renegade Platinum") -> assertEquals("renegade-platinum", g4?.family, n)
                n.startsWith("Pokemon Sacred Gold") || n.startsWith("Pokemon Storm Silver") -> assertEquals("sacred-gold", g4?.family, n)
                n.contains("2 Redux") -> {
                    assertEquals("redux", g5?.family, n)
                    assertEquals(202, g5?.tmMove(346), "$n: its TM19 is Giga Drain")
                }
                n.startsWith("Pokemon Blaze Black (") || n.startsWith("Pokemon Volt White (") -> {
                    assertEquals("blaze-black", g5?.family, n)
                    assertEquals(477, g5?.tmMove(346), "$n: its machines are Black's")
                }
                g4 != null -> assertEquals(RETAIL, g4.family, n)
                g5 != null -> { assertEquals(RETAIL, g5.family, n); assertEquals(477, g5.tmMove(346), "$n: TM19 Telekinesis") }
            }
        }
    }
}
