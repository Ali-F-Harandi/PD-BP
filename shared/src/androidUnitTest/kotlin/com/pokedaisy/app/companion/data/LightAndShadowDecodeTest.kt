package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Pokémon Light and Shadow v2.0.4 (pokeemerald-expansion 1.15.2, NATIVE_LIGHT_AND_SHADOW): its names, its own types and
 * their chart read from the player's ROM (LIGHT_AND_SHADOW_ROM_TEXT). A new game played headless; what the game's own screens
 * showed is in the fixtures' READMEs.
 */
class LightAndShadowDecodeTest {
    private val previousGame = activeGame
    private val previousText = emeraldHack
    private val cfg = NATIVE_LIGHT_AND_SHADOW
    private lateinit var rom: ByteArray

    @Before fun names() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Light and Shadow (v2.0.4).gba")
        assumeTrue("Pokemon Light and Shadow (v2.0.4).gba not here", f.isFile)
        rom = f.readBytes()
        activeGame = GameKind.LIGHT_AND_SHADOW
        emeraldHack = LIGHT_AND_SHADOW_ROM_TEXT.read(RomFileReader(rom), rom.size.toLong())
        PokedexSource.romChanged()
        PokedexSource.reader = RomFileReader(rom)
    }

    @After fun restore() {
        activeGame = previousGame
        emeraldHack = previousText
        PokedexSource.romChanged()
    }

    @Test fun `the save - party, bag, money and place`() {
        val t = decodeNative("light_and_shadow", cfg)
        // Its battle party screen: the same six, level and HP; the last one an egg.
        assertEquals(listOf("Machop" to 12, "Pikachu" to 15, "Charizard" to 40, "Magshrew" to 20, "Lucario" to 30),
            t.party.take(5).map { speciesName(it.species) to it.level })
        assertEquals(listOf(53, 45, 156, 66, 112), t.party.take(5).map { it.maxHp })
        assertEquals(listOf(1573, 25, 6, 1610, 448, cfg.eggSpecies), t.party.map { it.species })
        assertTrue(t.party[5].isEgg)
        assertEquals("Potion", itemName(t.party[3].heldItem))
        // The moves its battle menu lists, with the first one's 40 PP.
        assertEquals(listOf("Fury Attack", "Vacuum Wave", "Power-Up Punch", "Pay Day"), t.party[0].moves.map { lookupMove(it).name })
        assertEquals(3000L, t.money)
        val bag = t.items.associate { itemName(it.itemId) to (it.quantity to it.pocket) }
        assertEquals(5 to POCKET_ITEMS, bag["Potion"])
        assertEquals(10 to POCKET_POKE_BALLS, bag["Poké Ball"])
        assertEquals(4 to POCKET_POKE_BALLS, bag["Ultra Ball"])
        assertEquals(3 to POCKET_BERRIES, bag["Cheri Berry"])
        assertEquals(1 to POCKET_KEY_ITEMS, bag["Spirit Stone"])
        assertEquals("KITSUNE VILLAGE", emeraldHack?.mapSecs?.get(t.regionMapSectionId))
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test fun `a wild battle, its menus' cursors and commands`() {
        val t = decodeNative("light_and_shadow_battle", cfg)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(Triple("Machop", 12, 53), Triple(speciesName(me.species), me.level, me.hp))
        assertEquals(Triple("Zigzagoon", 5, 22), Triple(speciesName(foe.species), foe.level, foe.maxHp))
        // This game's own form of it (species 1573).
        assertEquals("Ghost" to "Beast", typeName(me.type1) to typeName(me.type2))
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    @Test fun `trainer battles - the double, and who comes next`() {
        val t = decodeNative("light_and_shadow_trainer", cfg)
        assertEquals(listOf("Vulpix", "Tideshrew", "Buizel"), t.enemyParty.map { speciesName(it.species) })
        assertEquals(listOf("Machop", "Pikachu", "Vulpix", "Tideshrew"), listOf(
            BATTLE_POS_PLAYER_LEFT, BATTLE_POS_PLAYER_RIGHT, BATTLE_POS_OPPONENT_LEFT, BATTLE_POS_OPPONENT_RIGHT,
        ).map { speciesName(t.battleMons[it].species) })
        val next = decodeNative("light_and_shadow_trainer_next", cfg)
        assertEquals(listOf("Zubat", "Grimer", "Croagunk"), next.enemyParty.map { speciesName(it.species) })
        assertEquals(0, next.enemyParty[0].hp)
        assertEquals(2, next.enemyNext)   // "is about to send out Croagunk."
    }

    @Test fun `its own types and chart`() {
        val ids = activeTypeNames.entries.associate { (id, name) -> name to id }
        assertFalse("Unused" in ids)
        assertTrue(listOf("Beast", "Air", "Blight", "Earth", "Ghost", "Metal", "Fire", "Water", "Sylvan", "Electric", "Magic",
            "Ice", "Dragon", "Dark", "Light").all { it in ids })
        fun hit(atk: String, def: String) = activeTypeEffectiveness[ids.getValue(atk) * 100 + ids.getValue(def)] ?: 100
        assertEquals(0, hit("Beast", "Ghost"))
        assertEquals(0, hit("Electric", "Earth"))
        assertEquals(200, hit("Water", "Fire"))
        assertEquals(50, hit("Sylvan", "Fire"))
        assertEquals(200, hit("Light", "Dark"))
        assertEquals(100, hit("Light", "Beast"))
        // Its battle menu: Fury Attack is TYPE/Beast.
        assertEquals("Beast", typeName(lookupMove(31).type))
    }

    @Test fun `DEX - the save's flags, the Hoenn list and a page`() {
        val dex = readPokedexState(FixtureMemoryReader.load("light_and_shadow"), cfg, cfg.pokedex!!)!!
        assertEquals(dex.seen, dex.caught)
        assertTrue(setOf(6, 25, 27, 66, 448).all { it in dex.caught })
        val order = PokedexSource.regionalOrder(cfg.pokedex!!)!!
        assertEquals(214, order.size)
        assertEquals(252, order.first())
        // Its own dex screen: SEEN 3 / OWN 3.
        assertEquals(3, order.count { it in dex.caught })
        val page = PokedexSource.entry(cfg.pokedex!!, 25)!!
        assertEquals(listOf("Electric"), page.types)
        assertNotNull(PokedexSource.frontSprite(cfg.pokedex!!, 25))
        // Sandshrew's number has this game's own form beside the usual ones.
        assertTrue(PokedexSource.formsOf(cfg.pokedex!!, 27).species.contains(1610))
    }

    @Test fun `GUIDE - HERE's wild Pokémon from the ROM`() {
        val t = cfg.guideTables!!
        assertTrue(guideTablesMatchRom(RomFileReader(rom), t))
        assertEquals(GuideId.LIGHT_AND_SHADOW, guideId(GameKind.LIGHT_AND_SHADOW, t))
        val here = decodeNative("light_and_shadow_route", cfg)
        assertEquals(0 to 16, here.mapGroup to here.mapNum)
        assertEquals("ROUTE 101", activeMapSecData[here.regionMapSectionId]!!.name)
        val route = GuideRomSource.encounters(t, 0, 16)!!
        assertTrue(route.grass.isNotEmpty() && route.grass.all { it.minLevel in 1..10 })
        assertEquals(listOf("Vulpix", "Tideshrew", "Buizel"), GuideRomSource.party(t, 989)!!.map { speciesName(it.species) })
    }

    @Test fun `MAP - Emerald's Hoenn, its own places off it`() {
        assertEquals(listOf("hoenn"), activeRegionMapImages.toList())
        // Hoenn's sections stand where Emerald's do.
        for (id in 0x00..0x31) assertEquals(mapSecDataEmerald[id]!!.copy(name = ""), activeMapSecData[id]!!.copy(name = ""))
        assertEquals(-1, activeMapSecData[0xD1]!!.region)
        assertEquals(-1, activeMapSecData[0x58]!!.region)
        assertEquals("hoenn", lookupLocation(0x10).regionMapAsset)
        assertNull(lookupLocation(0xD1).regionMapAsset)
        assertEquals("KITSUNE VILLAGE", lookupLocation(0xD1).mapSecName)
        val art = RomArt.compose(RomArt.find(rom))
        assertTrue("regionmap/hoenn.png" in art)
    }

    @Test fun `AREA - its own places, past a run of empty map groups`() {
        val file = RomFileReader(rom)
        val read = { a: Long, n: Int -> file.readCoreMemory(a, n) }
        val t = AREA_MAP_TABLES[java.util.zip.CRC32().apply { update(rom) }.value]!!
        assertTrue(AreaMap.matches(t, read))
        for (x in listOf("light_and_shadow", "light_and_shadow_route")) {
            val here = decodeNative(x, cfg)
            assertNotNull("$x ${here.mapGroup}.${here.mapNum}", AreaMap.info(t, AreaMap.MapId(here.mapGroup, here.mapNum), read))
        }
    }

    @Test fun `MAP - its own places have no region map, Hoenn's keep theirs`() {
        val village = decodeNative("light_and_shadow", cfg).regionMapSectionId
        val route = decodeNative("light_and_shadow_route", cfg).regionMapSectionId
        assertNull(regionMapAt(village))
        assertNotNull(regionMapAt(route))
        // Every place of its own (0xD1 to 0xDD, WAIKAI BAY with them).
        for (sec in 0xD1..0xDD) assertNull(sec.toString(16), regionMapAt(sec))
        assertTrue((0xD1..0xDD).any { emeraldHack?.mapSecs?.get(it)?.startsWith("WAIKAI") == true })
    }

    @Test fun `the curve to the next level`() {
        val lead = decodeNative("light_and_shadow", cfg).party[0]
        assertNotNull(expProgress(lead.species, lead.level, lead.exp))
    }

    @Test fun `PC and FLY - the game's own functions and landing spots`() {
        val file = RomFileReader(rom)
        val read = { a: Long, n: Int -> file.readCoreMemory(a, n) }
        val fns = fieldItemsForGame(GameKind.LIGHT_AND_SHADOW, "BPEE", 0)!!
        val support = fieldItemSupport(fns, read)!!
        assertTrue(support.canFly && support.canPc)
        assertFalse(support.canFlight || support.canUse(86) || support.canGive(13))
        val fly = fns.fly!!
        // Every Hoenn town's row names a map of its own; Oldale's is 0.10 with heal location 14.
        fun u32(a: Long) = read(a, 4).foldRight(0L) { b, v -> (v shl 8) or (b.toLong() and 0xFF) }
        for (sec in 0 until fly.count) {
            val (group, num) = read(fly.destinations + sec * 3L, 2).map { it.toInt() and 0xFF }
            val header = u32(u32(cfg.guideTables!!.mapGroups + 4L * group) + 4L * num)
            assertEquals(sec, read(header + 0x14, 1)[0].toInt() and 0xFF)
        }
        assertEquals(listOf<Byte>(0, 10, 14), read(fly.destinations + 3, 3).toList())
    }
}
