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
 * Pokémon Wild Indigo v1.0.2 (pokeemerald-expansion 1.16.0, NATIVE_WILD_INDIGO): its names read from the player's ROM
 * (WILD_INDIGO_ROM_TEXT). A new game played headless; what the game's own screens showed is in the fixtures' READMEs.
 */
class WildIndigoDecodeTest {
    private val previousGame = activeGame
    private val previousText = emeraldHack
    private val cfg = NATIVE_WILD_INDIGO
    private lateinit var rom: ByteArray

    @Before fun names() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Wild Indigo (v1.0.2).gba")
        assumeTrue("Pokemon Wild Indigo (v1.0.2).gba not here", f.isFile)
        rom = f.readBytes()
        activeGame = GameKind.WILD_INDIGO
        emeraldHack = WILD_INDIGO_ROM_TEXT.read(RomFileReader(rom), rom.size.toLong())
        PokedexSource.romChanged()
        PokedexSource.reader = RomFileReader(rom)
    }

    @After fun restore() {
        activeGame = previousGame
        emeraldHack = previousText
        PokedexSource.romChanged()
    }

    @Test fun `the save - party, bag, money and place`() {
        val t = decodeNative("wild_indigo", cfg)
        // Its party screen, row by row (the fifth an Egg).
        assertEquals(listOf(Triple("Lucario", 30, 90), Triple("Charizard", 40, 120), Triple("Absol", 20, 62), Triple("Pikachu", 15, 38)),
            t.party.take(4).map { Triple(speciesName(it.species), it.level, it.maxHp) })
        assertTrue(t.party[4].isEgg)
        assertEquals(cfg.eggSpecies, t.party[4].species)
        assertEquals(Triple("Machop", 12, 42), t.party[5].let { Triple(speciesName(it.species), it.level, it.maxHp) })
        assertEquals("Potion", itemName(t.party[1].heldItem))
        // The moves its battle menu lists.
        assertEquals(listOf("Work Up", "Force Palm", "Calm Mind", "Metal Sound"), t.party[0].moves.map { lookupMove(it).name })
        assertEquals(3000L, t.money)
        val bag = t.items.associate { itemName(it.itemId) to (it.quantity to it.pocket) }
        assertEquals(5 to POCKET_ITEMS, bag["Potion"])
        assertEquals(10 to POCKET_POKE_BALLS, bag["Poké Ball"])
        assertEquals(4 to POCKET_POKE_BALLS, bag["Ultra Ball"])
        assertEquals(3 to POCKET_BERRIES, bag["Cheri Berry"])
        assertEquals("SHIP", emeraldHack?.mapSecs?.get(t.regionMapSectionId))
        // Facing south in both captures: its object events are 4 bytes longer, the facing byte with them.
        assertEquals(1, t.facingDirection)
        assertEquals(1, decodeNative("wild_indigo_route", cfg).facingDirection)
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test fun `a wild battle at its action menu`() {
        val t = decodeNative("wild_indigo_battle", cfg)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(Triple("Lucario", 30, 90), Triple(speciesName(me.species), me.level, me.hp))
        assertEquals(Triple("Zigzagoon", 5, 19), Triple(speciesName(foe.species), foe.level, foe.maxHp))
        assertEquals("Fighting" to "Steel", typeName(me.type1) to typeName(me.type2))
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    @Test fun `a trainer battle, and who comes next`() {
        val t = decodeNative("wild_indigo_trainer", cfg)
        assertEquals(listOf("Geodude" to 12, "Geodude" to 12, "Nosepass" to 15), t.enemyParty.map { speciesName(it.species) to it.level })
        val next = decodeNative("wild_indigo_trainer_next", cfg)
        assertEquals(0, next.enemyParty[0].hp)
        assertEquals(2, next.enemyNext)
    }

    @Test fun `DEX - the save's flags, its own list of 40 and a page`() {
        val dex = readPokedexState(FixtureMemoryReader.load("wild_indigo"), cfg, cfg.pokedex!!)!!
        // A Pokémon of its own sits at national number 380, so those after it are one higher (Lucario 449).
        assertEquals(setOf(6, 25, 66, 360, 449), dex.caught)
        // The game's own screen with every flag set: Magnezone No001, Blissey, Cryogonal ... Jirachi No039, Deoxys No040.
        val order = PokedexSource.regionalOrder(cfg.pokedex!!)!!
        assertEquals(40, order.size)
        val names = order.map { speciesName(PokedexSource.entry(cfg.pokedex!!, it)!!.species) }
        assertEquals(listOf("Magnezone", "Blissey", "Cryogonal", "Rotom", "Bellossom"), names.take(5))
        assertEquals(listOf("Diancie", "Regiclypse", "Jirachi", "Deoxys"), names.takeLast(4))
        // Its own dex screen: OWN 1.
        assertEquals(1, order.count { it in dex.caught })
        assertNotNull(PokedexSource.frontSprite(cfg.pokedex!!, 25))
        assertEquals(listOf(59), DexDetails.family(cfg.pokedex!!, 58)!!.map { it.to })
    }

    @Test fun `GUIDE - HERE's wild Pokémon from the ROM`() {
        val t = cfg.guideTables!!
        assertTrue(guideTablesMatchRom(RomFileReader(rom), t))
        assertEquals(GuideId.WILD_INDIGO, guideId(GameKind.WILD_INDIGO, t))
        val here = decodeNative("wild_indigo_route", cfg)
        assertEquals(76 to 0, here.mapGroup to here.mapNum)
        assertEquals("TWILIGHT PLATEAU", emeraldHack?.mapSecs?.get(here.regionMapSectionId))
        // The DEX's AREA names it too (it has no region map to take the name from).
        assertEquals("TWILIGHT PLATEAU", sectionName(here.regionMapSectionId))
        // Its FOREST (76.1): one Pokémon in the grass, one under the rocks, both level 50.
        val forest = GuideRomSource.encounters(t, 76, 1)!!
        assertEquals(listOf(Triple("Ursamajor", 50, 100)), forest.grass.map { Triple(speciesName(it.species), it.minLevel, it.percent) })
        assertEquals(listOf(Triple("Pshuckle", 50, 100)), forest.rockSmash.map { Triple(speciesName(it.species), it.minLevel, it.percent) })
    }

    @Test fun `PC anywhere, and no FLY - the game has none`() {
        val file = RomFileReader(rom)
        val fns = fieldItemsForGame(GameKind.WILD_INDIGO, "BPEE", 0)!!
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
        for (x in listOf("wild_indigo", "wild_indigo_route")) {
            val here = decodeNative(x, cfg)
            assertNotNull("$x ${here.mapGroup}.${here.mapNum}", AreaMap.info(t, AreaMap.MapId(here.mapGroup, here.mapNum), read))
        }
    }

    @Test fun `the curve to the next level`() {
        val lead = decodeNative("wild_indigo", cfg).party[0]
        assertNotNull(expProgress(lead.species, lead.level, lead.exp))
    }
}
