package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pokémon Generation 3 Evolved v1.0.17, v1.0.22, v1.0.26, v1.1.6 and v1.1.7: pokeemerald-expansion 1.16.3's FireRed build, its own RAM and names
 * (gen_expansion_tables.py gen3_evolved). A new game played headless in v1.0.22, loaded in both (the fixtures' READMEs say
 * what the game's own screens show). */
class Gen3EvolvedDecodeTest {
    private fun checkSave(fixture: String, cfg: NativeConfig) {
        activeGame = GameKind.GEN3_EVOLVED
        val t = decodeNative(fixture, cfg)
        assertEquals(listOf(Triple("Charmander", 12, 33), Triple("Pikachu", 10, 29), Triple("Gengar", 30, 79),
            Triple("Lucario", 25, 76)), t.party.map { Triple(speciesName(it.species), it.level, it.maxHp) })
        assertEquals(listOf("Oran Berry", "Leftovers"), t.party.drop(1).take(2).map { itemName(it.heldItem) })
        assertEquals(setOf("Repel" to 2, "Potion" to 5, "Oran Berry" to 4, "TM01" to 1, "Poké Ball" to 3),
            t.items.map { itemName(it.itemId) to it.quantity }.toSet())
        assertEquals(3000L, t.money)
        assertEquals("Pallet Town", activeMapSecData[t.regionMapSectionId]?.name)
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    private fun checkBattle(fixture: String, cfg: NativeConfig) {
        activeGame = GameKind.GEN3_EVOLVED
        val ram = FixtureMemoryReader.load(fixture)
        val t = decodeNative(fixture, cfg)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("Charmander" to 12, speciesName(me.species) to me.level)
        assertEquals(listOf("Growl", "Ember", "Smokescreen", "Dragon Breath"), me.moves.map { lookupMove(it).name })
        assertEquals("Pidgey" to 5, speciesName(foe.species) to foe.level)
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, cfg))
    }

    @Test fun `v1_0_22 - the save`() = checkSave("gen3_evolved", NATIVE_GEN3_EVOLVED)
    @Test fun `v1_0_22 - a wild battle`() = checkBattle("gen3_evolved_battle", NATIVE_GEN3_EVOLVED)
    @Test fun `v1_0_17 - the save`() = checkSave("gen3_evolved_v1_0_17", NATIVE_GEN3_EVOLVED_V1_0_17)
    @Test fun `v1_0_17 - a wild battle`() = checkBattle("gen3_evolved_v1_0_17_battle", NATIVE_GEN3_EVOLVED_V1_0_17)
    @Test fun `v1_0_26 - the save`() = checkSave("gen3_evolved_v1_0_26", NATIVE_GEN3_EVOLVED_V1_0_26)
    @Test fun `v1_0_26 - a wild battle`() = checkBattle("gen3_evolved_v1_0_26_battle", NATIVE_GEN3_EVOLVED_V1_0_26)

    /** v1.1.6: its RAM moved and no v1.0.x save was on hand, so its own new game (the same party and bag given, other IVs:
     * the game's party screen shows 34 / 27 / 82 / 74 HP), and the scripted wild battle on it. */
    @Test fun `v1_1_6 - the save`() {
        activeGame = GameKind.GEN3_EVOLVED
        gen3EvolvedV1_1_6 = true
        try {
            val t = decodeNative("gen3_evolved_v1_1_6", NATIVE_GEN3_EVOLVED_V1_1_6)
            assertEquals(listOf(Triple("Charmander", 12, 34), Triple("Pikachu", 10, 27), Triple("Gengar", 30, 82),
                Triple("Lucario", 25, 74)), t.party.map { Triple(speciesName(it.species), it.level, it.maxHp) })
            assertEquals(listOf("Oran Berry", "Leftovers"), t.party.drop(1).take(2).map { itemName(it.heldItem) })
            assertEquals(setOf("Repel" to 2, "Potion" to 5, "Oran Berry" to 4, "TM01" to 1, "Poké Ball" to 3),
                t.items.map { itemName(it.itemId) to it.quantity }.toSet())
            assertEquals(3000L, t.money)
            assertEquals("Pallet Town", activeMapSecData[t.regionMapSectionId]?.name)
            assertFalse(t.inBattle)
            assertPocketsInRange(t)
            // Its own names over v1.0.22's.
            assertEquals("Exotic Lure", itemName(117))
            assertEquals("Torch Cannon" to 120, lookupMove(946).let { it.name to it.power })
        } finally {
            gen3EvolvedV1_1_6 = false
        }
    }

    @Test fun `v1_1_6 - a wild battle`() {
        gen3EvolvedV1_1_6 = true
        try { checkBattle("gen3_evolved_v1_1_6_battle", NATIVE_GEN3_EVOLVED_V1_1_6) } finally { gen3EvolvedV1_1_6 = false }
    }

    /** v1.1.7: rebuilt again, its RAM moved, and v1.0.22's save loads in it; v1.1.6's names (the Poller's gen3EvolvedV1_1_6). */
    @Test fun `v1_1_7 - the save`() {
        gen3EvolvedV1_1_6 = true
        try {
            checkSave("gen3_evolved_v1_1_7", NATIVE_GEN3_EVOLVED_V1_1_7)
            assertEquals("Exotic Lure", itemName(117))
            assertEquals("Torch Cannon" to 120, lookupMove(946).let { it.name to it.power })
        } finally {
            gen3EvolvedV1_1_6 = false
        }
    }

    @Test fun `v1_1_7 - a wild battle`() {
        gen3EvolvedV1_1_6 = true
        try { checkBattle("gen3_evolved_v1_1_7_battle", NATIVE_GEN3_EVOLVED_V1_1_7) } finally { gen3EvolvedV1_1_6 = false }
    }

    /** v1.1.6 and later pack the party icons ([FramePackedIcons]): every one comes out as v1.0.22's plain one. */
    @Test fun `v1_1_7 - packed icons are v1_0_22's`() {
        val plain = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon Generation 3 Evolved (v1.0.22).gba") ?: return
        val packed = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon Generation 3 Evolved (v1.1.7).gba") ?: return
        val a = NATIVE_GEN3_EVOLVED.iconTables
        val b = NATIVE_GEN3_EVOLVED_V1_1_7.iconTables
        for (species in 1..NATIVE_GEN3_EVOLVED.eggSpecies) {
            val want = decodeMonIcon(a, species, rd = plain::readCoreMemory)
            val got = decodeMonIcon(b, species, rd = packed::readCoreMemory)
            // 1172 is an empty slot: no icon in either.
            assertEquals("species $species", want == null, got == null)
            if (want != null) assertTrue("species $species", want.argb.contentEquals(got!!.argb)) else assertEquals(1172, species)
        }
    }

    /** Super Emerald v1.8 packs them the same way: its first Pokemon's are the same pictures too. */
    @Test fun `Super Emerald's packed icons`() {
        val plain = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon Generation 3 Evolved (v1.0.22).gba") ?: return
        val packed = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon Super Emerald (v1.8).gba") ?: return
        val same = (1..386).count { s ->
            val got = decodeMonIcon(NATIVE_SUPER_EMERALD.iconTables, s, rd = packed::readCoreMemory)
            assertTrue("species $s", got != null)
            decodeMonIcon(NATIVE_GEN3_EVOLVED.iconTables, s, rd = plain::readCoreMemory)!!.argb.contentEquals(got!!.argb)
        }
        assertTrue("$same of 386 the same", same > 370)
    }

    @Test fun `a packed icon that doesn't add up is no icon`() {
        assertFalse(FramePackedIcons.isPacked(ByteArray(1024)))
        assertEquals(null, FramePackedIcons.unpack(byteArrayOf(0x0F, 2, 4, 0, 0xCC.toByte(), 0, 0, 2, 0, 2, 0, 0)))
    }
}
