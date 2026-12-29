package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * Ambrosia v3.2.1 on its own save, a new game played headless (the ambrosia* fixtures' READMEs): Crystal's reader at its
 * addresses, over its own 253 species ids, moves, items, chart and places. The art, dex and field tests read the cart
 * (skipped without it). Then v3.2.0 on its own save (`ambrosia_v320*`), and v3.2.2's cart.
 */
class AmbrosiaTest {
    private fun dump(fixture: String) = FixtureMemoryReader.load(fixture)
    private val gbc = File(File(RETAIL_ROM_DIR).parentFile, "gbc")

    private val ambrosia: ByteArray get() {
        val f = File(gbc, "Pokemon Ambrosia (v3.2.1).gbc")
        assumeTrue("${f.name} not on this machine", f.isFile)
        return f.readBytes()
    }

    private val ambrosia320: ByteArray get() {
        val f = File(gbc, "Pokemon Ambrosia (v3.2.0).gbc")
        assumeTrue("${f.name} not on this machine", f.isFile)
        return f.readBytes()
    }

    private val ambrosia322: ByteArray get() {
        val f = File(gbc, "Pokemon Ambrosia (v3.2.2).gbc")
        assumeTrue("${f.name} not on this machine", f.isFile)
        return f.readBytes()
    }

    @After
    fun reset() {
        activeGame = GameKind.FIRERED
        activeGen2 = GEN2_CRYSTAL
        Gen1Dex.rom = null
    }

    private fun play() {
        activeGame = GameKind.AMBROSIA
        activeGen2 = GEN2_AMBROSIA
    }

    @Test
    fun `party, pockets, money and location`() {
        play()
        val t = readGen2Telemetry(dump("ambrosia"), GEN2_AMBROSIA)
        assertFalse(t.inBattle)
        assertEquals(listOf("Charmander", "Mudkip", "Pikachu", "Eevee", "Gastly", "Drilbur"), t.party.map { speciesName(it.species) })
        assertEquals(listOf(14, 12, 11, 10, 11, 13), t.party.map { it.level })
        assertEquals(3000L, t.money)
        val names = t.items.map { itemName(it.itemId) }
        assertTrue(names.toString(), names.containsAll(listOf("Potion", "Antidote", "Bicycle", "Poké Ball")))
        assertEquals(10, t.items.first { itemName(it.itemId) == "Poké Ball" }.quantity)
        assertEquals("New Bark Town", lookupLocation(t.regionMapSectionId).mapSecName)
        assertEquals(6, t.pokedex!!.caught.size)
    }

    @Test
    fun `shiny and gender by its own rules`() {
        // The cart's own toggle writes these: a male 15 / 15 / 15 / 14, a female 15 / 14 / 15 / 15; its shiny ones FD and FE.
        val rules = GEN2_AMBROSIA.dvRules
        val half = intArrayOf(127)
        assertEquals(GENDER_SYMBOL_MALE, gen2Gender(0, 0xFF, 0xFE, half, rules))
        assertEquals(GENDER_SYMBOL_FEMALE, gen2Gender(0, 0xFE, 0xFF, half, rules))
        assertEquals(GENDER_SYMBOL_FEMALE, gen2Gender(0, 0xF0, 0xF1, half, rules))   // Crystal's rule says male
        assertTrue(rules.shiny(0x2D, 0xF0) && rules.shiny(0xFC, 0xFF))
        assertFalse(rules.shiny(0xFE, 0xFF) || rules.shiny(0xDD, 0xFF) || rules.shiny(0xFD, 0xEF))
        assertFalse("Crystal's shiny isn't one here", rules.shiny(0xEA, 0xAA))
        assertTrue(GEN2_CRYSTAL.dvRules.shiny(0xEA, 0xAA))
    }

    @Test
    fun `the cart's shiny and gender code`() {
        val rom = ambrosia
        fun at(off: Int, hex: String) = assertEquals(hex, rom.copyOfRange(off, off + hex.length / 2).joinToString("") { "%02x".format(it) })
        at(0x8A10, "7ee62028142ae60ffe0d2804fe0c20097ee6f0fef0200237c9")   // CheckShininess, past its Battle Tower test
        at(0x50827, "7e2fe610cb3787472ae6018787b0477e2fe601878787b0cb37")   // GetGender's .DVs
    }

    @Test
    fun `its own species, types, moves and items`() {
        play()
        assertEquals("Venipede", speciesName(10))
        assertEquals("Arceus", speciesName(253))
        assertEquals("Fairy", typeName(6))
        assertEquals("TM01", itemName(gen2TmItemsAmbrosia[0]))
        assertEquals(0xC1, gen2TmItemsAmbrosia[0])
        assertEquals("HM01", itemName(gen2TmItemsAmbrosia[50]))
        // FIRE into GRASS, and a move's type with its category bits taken off.
        assertEquals(200, singleTypeMultiplierPct(20, 22))
        assertEquals(0, lookupMove(33).type)   // Tackle: NORMAL
    }

    @Test
    fun `a wild battle and its menu`() {
        play()
        val t = readGen2Telemetry(dump("ambrosia_battle"), GEN2_AMBROSIA)
        assertTrue(t.inBattle)
        assertEquals(false, t.isTrainerBattle)
        assertEquals("Charmander", speciesName(t.battleMons[BATTLE_POS_PLAYER_LEFT].species))
        assertEquals("Venipede", speciesName(t.battleMons[BATTLE_POS_OPPONENT_LEFT].species))
        assertEquals(5, t.battleMons[BATTLE_POS_OPPONENT_LEFT].level)
        assertEquals(BATTLE_INPUT_ACTION_SELECT to 3, readGen2BattleInput(dump("ambrosia_battle"), GEN2_AMBROSIA))
        assertEquals(BATTLE_INPUT_NONE to -1, readGen2BattleInput(dump("ambrosia"), GEN2_AMBROSIA))
    }

    @Test
    fun `the field calls' code is the cart's`() {
        val rom = ambrosia
        play()
        assertTrue(GbField.forGame(GameKind.AMBROSIA) === GbField.Ambrosia)
        assertTrue(GbField.Ambrosia.codeMatches { off, len -> if (off + len <= rom.size) rom.copyOfRange(off.toInt(), (off + len).toInt()) else null })
        // QUICK HATCH: CountStep and DoEggStep on its wStepCount.
        assertTrue(GbField.Ambrosia.hatchMatches { off, len -> if (off + len <= rom.size) rom.copyOfRange(off.toInt(), (off + len).toInt()) else null })
    }

    @Test
    fun `art - a follower's icon a species, each in its palette, the egg, both maps`() {
        val rom = ambrosia
        val out = File("build/gen2-art-ambrosia")
        out.deleteRecursively()
        val wrote = Gen2Art.extractTo(rom, out.toOkioPath())
        assertTrue(Gen2Art.AMBROSIA_FONT in wrote)
        for (map in Gen2Art.AMBROSIA_TOWN_MAPS) assertTrue(map, "regionmap/$map.png" in wrote)
        val icons = Gen2Art.icons(rom, Gen2Art.AMBROSIA)
        assertEquals(254, icons.size)
        for ((id, icon) in icons) assertTrue("$id is blank", icon.argb.any { it != 0 })
        assertTrue(icons.containsKey(0xFE))
        assertNotEquals(icons.getValue(1).argb.filter { it != 0 }.toSet(), icons.getValue(4).argb.filter { it != 0 }.toSet())
    }

    @Test
    fun `the game-option patches found in the cart`() {
        val f = GbGamePatches.find(ambrosia)!!
        println("ambrosia patches: tms=${f.tms.size} text=${f.text != null} beep=${f.beep != null} poison=${f.poison != null} " +
            "exp=${f.exp != null} modern=${f.exp?.modern} run=${f.run != null} cap=${f.cap != null} hm=${f.hm != null} " +
            "catch=${f.catchAll != null} fish=${f.fish != null}")
    }

    @Test
    fun `dex pages from the cart`() {
        val rom = ambrosia
        play()
        val t = GEN2_DEX_AMBROSIA
        assertEquals(253, t.dexCount)
        assertEquals(10, t.speciesOf(10))
        Gen1Dex.rom = rom
        val page = Gen2Dex.entry(t, 10)
        assertTrue(page.toString(), page != null && page.category.contains("Centipede", ignoreCase = true))
        assertTrue(page.toString(), page!!.description.contains("venomous bite"))
        assertEquals(10, page.national)
        assertTrue("no front picture", Gen2Dex.frontPixels(t, 10) != null)
        assertTrue("no item text", Gen2Dex.itemDescription(t, 18).isNotEmpty())
        // EVOLVE and MOVES from its EvosAttacks: CHARMANDER at 16, VENIPEDE at 20; no trade evolutions in this game.
        val e = GbLearnsets.evolutions(POKEDEX_AMBROSIA, rom)!!
        assertEquals(listOf(EvoLink(4, 5, listOf(EvoReq.Level(16)))), e[4])
        assertEquals(listOf(EvoLink(10, 11, listOf(EvoReq.Level(20)))), e[10])
        assertTrue(e.values.flatten().none { EvoReq.Trade in it.reqs })
        assertEquals(1, GbLearnsets.levelUp(POKEDEX_AMBROSIA, 10, rom)!!.first().level)
    }

    // Ambrosia v3.2.0 on its own save, a new game played headless (the ambrosia_v320* fixtures' READMEs): 3.2.1's WRAM, so
    // 3.2.1's reads; its own dex (EvosAttacksPointers) and icon (FollowerSpritePointers) tables.

    private fun play320() {
        activeGame = GameKind.AMBROSIA
        activeGen2 = GEN2_AMBROSIA_V3_2_0
    }

    @Test
    fun `3_2_0 - party, pockets, money and location`() {
        play320()
        val t = readGen2Telemetry(dump("ambrosia_v320"), GEN2_AMBROSIA_V3_2_0)
        assertFalse(t.inBattle)
        assertEquals(listOf("Charmander", "Mudkip", "Pikachu", "Eevee", "Gastly", "Drilbur"), t.party.map { speciesName(it.species) })
        assertEquals(listOf(14, 12, 11, 10, 11, 13), t.party.map { it.level })
        assertEquals(6000L, t.money)          // a new game's 3000 + the 3000 given
        val names = t.items.map { itemName(it.itemId) }
        assertTrue(names.toString(), names.containsAll(listOf("Potion", "Antidote", "Bicycle", "Poké Ball")))
        assertEquals(10, t.items.first { itemName(it.itemId) == "Poké Ball" }.quantity)
        assertEquals("New Bark Town", lookupLocation(t.regionMapSectionId).mapSecName)
        assertEquals(6, t.pokedex!!.caught.size)
    }

    @Test
    fun `3_2_0 - a wild battle and its menu`() {
        play320()
        val t = readGen2Telemetry(dump("ambrosia_v320_battle"), GEN2_AMBROSIA_V3_2_0)
        assertTrue(t.inBattle)
        assertEquals(false, t.isTrainerBattle)
        assertEquals("Charmander", speciesName(t.battleMons[BATTLE_POS_PLAYER_LEFT].species))
        assertEquals("Venipede", speciesName(t.battleMons[BATTLE_POS_OPPONENT_LEFT].species))
        assertEquals(5, t.battleMons[BATTLE_POS_OPPONENT_LEFT].level)
        assertEquals(BATTLE_INPUT_ACTION_SELECT to 0, readGen2BattleInput(dump("ambrosia_v320_battle"), GEN2_AMBROSIA_V3_2_0))
        assertEquals(BATTLE_INPUT_NONE to -1, readGen2BattleInput(dump("ambrosia_v320"), GEN2_AMBROSIA_V3_2_0))
    }

    @Test
    fun `3_2_0 - the field calls, the shiny and gender code and the game options are 3_2_1's`() {
        val rom = ambrosia320
        play320()
        val read = { off: Long, len: Int -> if (off + len <= rom.size) rom.copyOfRange(off.toInt(), (off + len).toInt()) else null }
        assertTrue(GbField.Ambrosia.codeMatches(read))
        assertTrue(GbField.Ambrosia.hatchMatches(read))
        fun at(off: Int, hex: String) = assertEquals(hex, rom.copyOfRange(off, off + hex.length / 2).joinToString("") { "%02x".format(it) })
        at(0x8A10, "7ee62028142ae60ffe0d2804fe0c20097ee6f0fef0200237c9")
        at(0x50827, "7e2fe610cb3787472ae6018787b0477e2fe601878787b0cb37")
        val f = GbGamePatches.find(rom)!!
        assertTrue(f.text != null && f.beep != null && f.poison != null && f.exp != null && f.fish != null)
        assertTrue(f.run == null && f.cap == null && f.hm == null && f.catchAll == null)
    }

    @Test
    fun `3_2_0 - art from its own follower table`() {
        val rom = ambrosia320
        val icons = Gen2Art.icons(rom, Gen2Art.AMBROSIA_V3_2_0)
        assertEquals(254, icons.size)
        for ((id, icon) in icons) assertTrue("$id is blank", icon.argb.any { it != 0 })
        // 3.2.1's table (two bytes earlier) read in 3.2.0 starts mid-entry: no Charmander there.
        val wrong = runCatching { Gen2Art.icons(rom, Gen2Art.AMBROSIA)[4]?.argb?.toList() }.getOrNull()
        assertNotEquals(icons.getValue(4).argb.toList(), wrong)
        val out = File("build/gen2-art-ambrosia-320")
        out.deleteRecursively()
        val wrote = Gen2Art.extractTo(rom, out.toOkioPath())
        for (map in Gen2Art.AMBROSIA_TOWN_MAPS) assertTrue(map, "regionmap/$map.png" in wrote)
    }

    @Test
    fun `3_2_0 - dex pages and EvosAttacks from the cart`() {
        val rom = ambrosia320
        play320()
        val t = GEN2_DEX_AMBROSIA_V3_2_0
        Gen1Dex.rom = rom
        val page = Gen2Dex.entry(t, 10)
        assertTrue(page.toString(), page != null && page.category.contains("Centipede", ignoreCase = true))
        assertTrue("no front picture", Gen2Dex.frontPixels(t, 10) != null)
        val e = GbLearnsets.evolutions(POKEDEX_AMBROSIA_V3_2_0, rom)!!
        assertEquals(listOf(EvoLink(4, 5, listOf(EvoReq.Level(16)))), e[4])
        assertEquals(listOf(EvoLink(10, 11, listOf(EvoReq.Level(20)))), e[10])
        assertTrue(e.values.flatten().none { EvoReq.Trade in it.reqs })
        assertEquals(1, GbLearnsets.levelUp(POKEDEX_AMBROSIA_V3_2_0, 10, rom)!!.first().level)
    }

    // Ambrosia v3.2.2: 3.2.1's WRAM, names and tables; its type chart, move descriptions and bank 0 moved.

    @Test
    fun `3_2_2 - the field calls, the shiny and gender code and the game options are 3_2_1's`() {
        val rom = ambrosia322
        activeGame = GameKind.AMBROSIA
        activeGen2 = GEN2_AMBROSIA_V3_2_2
        val read = { off: Long, len: Int -> if (off + len <= rom.size) rom.copyOfRange(off.toInt(), (off + len).toInt()) else null }
        assertTrue(GbField.Ambrosia.codeMatches(read))
        assertTrue(GbField.Ambrosia.hatchMatches(read))
        fun at(off: Int, hex: String) = assertEquals(hex, rom.copyOfRange(off, off + hex.length / 2).joinToString("") { "%02x".format(it) })
        at(0x8A10, "7ee62028142ae60ffe0d2804fe0c20097ee6f0fef0200237c9")
        at(0x50827, "7e2fe610cb3787472ae6018787b0477e2fe601878787b0cb37")
        val f = GbGamePatches.find(rom)!!
        assertTrue(f.text != null && f.beep != null && f.poison != null && f.exp != null && f.fish != null)
        assertTrue(f.run == null && f.cap == null && f.hm == null && f.catchAll == null)
        // The music's park (a `jr @`) and PlayMusic, three bytes past 3.2.1's.
        at(GEN2_MUSIC_AMBROSIA_V3_2_2.spin, "18fe")
        val old = ambrosia
        assertEquals(old.copyOfRange(0x3C35, 0x3C55).toList(), rom.copyOfRange(0x3C38, 0x3C58).toList())
    }

    @Test
    fun `3_2_2 - art, dex pages, move and item text from the cart`() {
        val rom = ambrosia322
        val icons = Gen2Art.icons(rom, Gen2Art.AMBROSIA_V3_2_2)
        assertEquals(254, icons.size)
        for ((id, icon) in icons) assertTrue("$id is blank", icon.argb.any { it != 0 })
        assertEquals(Gen2Art.icons(ambrosia, Gen2Art.AMBROSIA).getValue(4).argb.toList(), icons.getValue(4).argb.toList())
        val out = File("build/gen2-art-ambrosia-322")
        out.deleteRecursively()
        val wrote = Gen2Art.extractTo(rom, out.toOkioPath())
        for (map in Gen2Art.AMBROSIA_TOWN_MAPS) assertTrue(map, "regionmap/$map.png" in wrote)
        activeGame = GameKind.AMBROSIA
        activeGen2 = GEN2_AMBROSIA_V3_2_2
        // Every page, learnset and text reads as 3.2.1's but the few its notes name.
        fun texts(t: Gen2DexTables, cart: ByteArray): List<String?> {
            Gen1Dex.rom = cart
            return (1..253).map { Gen2Dex.entry(t, it)?.description } + (1..0xFF).map { Gen2Dex.itemDescription(t, it) }
        }
        val old = texts(GEN2_DEX_AMBROSIA, ambrosia)
        val new = texts(GEN2_DEX_AMBROSIA_V3_2_2, rom)
        val changed = old.indices.filter { old[it] != new[it] }
        println("ambrosia 3.2.2: texts that changed: " + changed.map { if (it < 253) "dex ${it + 1}" else "item ${it - 252}" })
        assertTrue("$changed", changed.size < 20)
        assertTrue(new.take(253).none { it.isNullOrBlank() })
        for (n in 1..253) assertTrue("front $n", Gen2Dex.frontPixels(GEN2_DEX_AMBROSIA_V3_2_2, n) != null)
        val e = GbLearnsets.evolutions(POKEDEX_AMBROSIA_V3_2_2, rom)!!
        assertEquals(listOf(EvoLink(4, 5, listOf(EvoReq.Level(16)))), e[4])
        assertEquals(1, GbLearnsets.levelUp(POKEDEX_AMBROSIA_V3_2_2, 10, rom)!!.first().level)
    }

    // v3.2.2's release was replaced under the same number: other bytes, the same tables, RAM and sound places.

    @Test
    fun `3_2_2 replaced - everything read from the cart is 3_2_2's`() {
        val f = File(gbc, "Pokemon Ambrosia (v3.2.2) (Alt 1).gbc")
        assumeTrue("${f.name} not on this machine", f.isFile)
        val rom = f.readBytes()
        val old = ambrosia322
        activeGame = GameKind.AMBROSIA
        activeGen2 = GEN2_AMBROSIA_V3_2_2
        val sha1 = java.security.MessageDigest.getInstance("SHA-1").digest(rom).joinToString("") { "%02x".format(it) }
        assertEquals(TelemetrySampler.AMBROSIA_V3_2_2_ALT1_SHA1, sha1)
        assertTrue(sha1 in Gen2Art.AMBROSIA_V3_2_2.sha1s)
        val read = { off: Long, len: Int -> if (off + len <= rom.size) rom.copyOfRange(off.toInt(), (off + len).toInt()) else null }
        assertTrue(GbField.Ambrosia.codeMatches(read))
        assertTrue(GbField.Ambrosia.hatchMatches(read))
        val music = Gen1Music.forSha1(sha1)!!
        for (at in listOf(music.playMusic, music.spin)) {
            assertEquals(old.copyOfRange(at, at + 32).toList(), rom.copyOfRange(at, at + 32).toList())
        }
        val was = Gen2Art.icons(old, Gen2Art.AMBROSIA_V3_2_2)
        val icons = Gen2Art.icons(rom, Gen2Art.AMBROSIA_V3_2_2)
        assertEquals(254, icons.size)
        for ((id, icon) in icons) assertEquals("icon $id", was.getValue(id).argb.toList(), icon.argb.toList())
        val t = GEN2_DEX_AMBROSIA_V3_2_2
        fun texts(cart: ByteArray): List<String?> {
            Gen1Dex.rom = cart
            return (1..253).map { Gen2Dex.entry(t, it)?.description } + (1..0xFF).map { Gen2Dex.itemDescription(t, it) }
        }
        assertEquals(texts(old), texts(rom))
        assertEquals(GbLearnsets.evolutions(POKEDEX_AMBROSIA_V3_2_2, old), GbLearnsets.evolutions(POKEDEX_AMBROSIA_V3_2_2, rom))
    }
}
