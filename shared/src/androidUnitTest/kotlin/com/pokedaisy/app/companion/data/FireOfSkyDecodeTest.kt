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
 * Pokémon Fire of Sky v1.0.3 (pokeemerald-expansion 1.13.4, NATIVE_FIRE_OF_SKY): its names, its Shadow type and the chart
 * read from the player's ROM
 * (FIRE_OF_SKY_ROM_TEXT). A new game played headless; what the game's own screens showed is in the fixtures' READMEs.
 */
class FireOfSkyDecodeTest {
    private val previousGame = activeGame
    private val previousText = emeraldHack
    private val cfg = NATIVE_FIRE_OF_SKY
    private lateinit var rom: ByteArray

    @Before fun names() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Fire of Sky (v1.0.3).gba")
        assumeTrue("Pokemon Fire of Sky (v1.0.3).gba not here", f.isFile)
        rom = f.readBytes()
        activeGame = GameKind.FIRE_OF_SKY
        emeraldHack = FIRE_OF_SKY_ROM_TEXT.read(RomFileReader(rom), rom.size.toLong())
        PokedexSource.romChanged()
        PokedexSource.reader = RomFileReader(rom)
    }

    @After fun restore() {
        activeGame = previousGame
        emeraldHack = previousText
        PokedexSource.romChanged()
    }

    @Test fun `the save - party, bag, money and place`() {
        val t = decodeNative("fire_of_sky", cfg)
        // Its party screen: GROWLITHE Lv30 94/94 in the middle, the other four and the egg round it.
        assertEquals(listOf("Growlithe" to 30, "Lucario" to 30, "Charizard" to 40, "Ho-Oh" to 20, "Pikachu" to 15),
            t.party.take(5).map { speciesName(it.species) to it.level })
        assertEquals(listOf(94, 87, 123, 78, 37), t.party.take(5).map { it.maxHp })
        assertTrue(t.party[5].isEgg)
        assertEquals(cfg.eggSpecies, t.party[5].species)
        assertEquals("Oran Berry", itemName(t.party[0].heldItem))
        // Its own Ho-Oh (species 1524) and its Shadow moves.
        assertEquals(1524, t.party[3].species)
        assertEquals(listOf("Shadow Storm", "Shadow Fire", "Shadow Sky", "Shadow Rave"), t.party[3].moves.map { lookupMove(it).name })
        assertEquals("Shadow", typeName(lookupMove(t.party[3].moves[0]).type))
        assertEquals(1000L, t.money)
        // Its bag screen: ITEMS, BERRIES and SCROLLS (its pockets in an order of its own).
        val bag = t.items.associate { itemName(it.itemId) to (it.quantity to it.pocket) }
        assertEquals(3 to POCKET_ITEMS, bag["Heal Powder"])
        assertEquals(5 to POCKET_ITEMS, bag["Potion"])
        assertEquals(10 to POCKET_POKE_BALLS, bag["Poké Ball"])
        assertEquals(3 to POCKET_BERRIES, bag["Cheri Berry"])
        assertEquals(5 to POCKET_BERRIES, bag["Oran Berry"])
        assertEquals(1 to POCKET_TM_HM, bag["TS01"])
        assertEquals("TOWN SQUARE", emeraldHack?.mapSecs?.get(t.regionMapSectionId))
        assertEquals(1, t.facingDirection) // south
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test fun `a wild battle at its action menu`() {
        val t = decodeNative("fire_of_sky_battle", cfg)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(Triple("Growlithe", 30, 94), Triple(speciesName(me.species), me.level, me.hp))
        assertEquals(Triple("Zigzagoon", 5, 20), Triple(speciesName(foe.species), foe.level, foe.maxHp))
        assertEquals("Fire" to "Normal", typeName(me.type1) to typeName(foe.type1))
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    @Test fun `a trainer battle, and who comes next`() {
        val t = decodeNative("fire_of_sky_trainer", cfg)
        assertEquals(listOf("Geodude" to 12, "Geodude" to 12, "Nosepass" to 15), t.enemyParty.map { speciesName(it.species) to it.level })
        val next = decodeNative("fire_of_sky_trainer_next", cfg)
        assertEquals(0, next.enemyParty[0].hp)
        assertEquals(1, next.enemyNext)
    }

    @Test fun `its Shadow type and chart`() {
        val ids = activeTypeNames.entries.associate { (id, name) -> name to id }
        assertEquals(21, ids["Shadow"])
        fun hit(atk: String, def: String) = activeTypeEffectiveness[ids.getValue(atk) * 100 + ids.getValue(def)] ?: 100
        assertEquals(0, hit("Normal", "Ghost"))
        assertEquals(200, hit("Water", "Fire"))
        assertEquals(50, hit("Fire", "Dragon"))
        // Shadow moves hit every usual type twice as hard and Shadow itself half as hard; nothing usual is strong against it.
        for (def in listOf("Normal", "Fighting", "Steel", "Ghost", "Fairy")) assertEquals(def, 200, hit("Shadow", def))
        assertEquals(50, hit("Shadow", "Shadow"))
        assertEquals(100, hit("Fighting", "Shadow"))
    }

    @Test fun `DEX - the save's flags, the Hoenn list and a page`() {
        val dex = readPokedexState(FixtureMemoryReader.load("fire_of_sky"), cfg, cfg.pokedex!!)!!
        assertEquals(setOf(6, 25, 58, 250, 448), dex.caught)
        // The game's own screen with every flag set: Treecko No001 ... Deoxys No214.
        val order = PokedexSource.regionalOrder(cfg.pokedex!!)!!
        assertEquals(listOf(214, 252, 386), listOf(order.size, order.first(), order.last()))
        // Its own dex screen: OWN 1.
        assertEquals(1, order.count { it in dex.caught })
        val page = PokedexSource.entry(cfg.pokedex!!, 386)!!
        assertEquals("DNA" to listOf("Psychic"), page.category to page.types)
        assertNotNull(PokedexSource.frontSprite(cfg.pokedex!!, 25))
        assertEquals(listOf(59), DexDetails.family(cfg.pokedex!!, 58)!!.map { it.to })
    }

    @Test fun `GUIDE - HERE's wild Pokémon from the ROM`() {
        val t = cfg.guideTables!!
        assertTrue(guideTablesMatchRom(RomFileReader(rom), t))
        assertEquals(GuideId.FIRE_OF_SKY, guideId(GameKind.FIRE_OF_SKY, t))
        val here = decodeNative("fire_of_sky_route", cfg)
        assertEquals(35 to 6, here.mapGroup to here.mapNum)
        assertEquals("MOUNTAIN PATH", emeraldHack?.mapSecs?.get(here.regionMapSectionId))
        // The DEX's AREA names it too (it has no region map to take the name from).
        assertEquals("MOUNTAIN PATH", sectionName(here.regionMapSectionId))
        val path = GuideRomSource.encounters(t, 35, 6)!!
        assertEquals(100, path.grass.sumOf { it.percent })
        assertTrue(path.grass.all { it.minLevel in 20..21 && it.maxLevel in 23..24 })
        assertEquals(listOf("Geodude", "Geodude", "Nosepass"), GuideRomSource.party(t, 265)!!.map { speciesName(it.species) })
    }

    @Test fun `PC anywhere, and no FLY - the game has none`() {
        val file = RomFileReader(rom)
        val fns = fieldItemsForGame(GameKind.FIRE_OF_SKY, "BPEE", 0)!!
        val support = fieldItemSupport(fns) { a, n -> file.readCoreMemory(a, n) }!!
        assertTrue(support.canPc)
        assertNull(fns.fly)
        assertFalse(support.canFly || support.canFlight || support.canUse(28) || support.canGive(28))
    }

    @Test fun `AREA - its own places' maps`() {
        val file = RomFileReader(rom)
        val read = { a: Long, n: Int -> file.readCoreMemory(a, n) }
        val t = AREA_MAP_TABLES[java.util.zip.CRC32().apply { update(rom) }.value]!!
        assertTrue(AreaMap.matches(t, read))
        for (x in listOf("fire_of_sky", "fire_of_sky_route")) {
            val here = decodeNative(x, cfg)
            assertNotNull("$x ${here.mapGroup}.${here.mapNum}", AreaMap.info(t, AreaMap.MapId(here.mapGroup, here.mapNum), read))
        }
    }

    @Test fun `the curve to the next level`() {
        val lead = decodeNative("fire_of_sky", cfg).party[0]
        assertNotNull(expProgress(lead.species, lead.level, lead.exp))
    }
}
