package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Game Boy games' DEX AREA ([DexDetails.worldCatchSpots] over their guide worlds, generated from pret's builds, which
 * are the carts byte for byte): known places, methods and times of day, by the names the MAP tab gives them.
 */
class GbDexAreaTest {
    @After fun reset() { activeGen2 = GEN2_CRYSTAL; DexDetails.romChanged() }

    private fun gen1Places(world: GuideWorld, game: GameKind, species: Int) =
        DexDetails.worldCatchSpots(world, game, species).map { mapSecDataYellow[it.mapsec]?.name?.uppercase() to it.method }

    @Test
    fun gen1() {
        for ((world, game) in listOf(RED_WORLD to GameKind.RED, BLUE_WORLD to GameKind.BLUE, YELLOW_WORLD to GameKind.YELLOW)) {
            assertTrue(DexDetails.hasWorldSpots(world))
            // MAGIKARP bites the OLD ROD wherever there's water, PALLET TOWN's sea included.
            assertTrue(game.name, "PALLET TOWN" to WildMethod.OLD_ROD in gen1Places(world, game, 129))
            // Every place is a town map name and a map's floors / houses count as one place (one line per method).
            val all = (1..151).flatMap { DexDetails.worldCatchSpots(world, game, it) }
            assertTrue(game.name, all.all { mapSecDataYellow[it.mapsec] != null && it.percent in 1..100 && it.minLevel <= it.maxLevel })
            assertTrue(game.name, all.all { it.times == 0 })
        }
        // PIKACHU: VIRIDIAN FOREST's grass and the POWER PLANT in Red and Blue, nowhere wild in Yellow.
        val red = gen1Places(RED_WORLD, GameKind.RED, 25)
        assertTrue(red.toString(), "VIRIDIAN FOREST" to WildMethod.GRASS in red && "POWER PLANT" to WildMethod.GRASS in red)
        assertEquals(emptyList<Any>(), gen1Places(YELLOW_WORLD, GameKind.YELLOW, 25))
    }

    @Test
    fun crystal() {
        activeGen2 = GEN2_CRYSTAL
        assertTrue(DexDetails.hasWorldSpots(CrystalWorld))
        fun spots(species: Int) = DexDetails.worldCatchSpots(CrystalWorld, GameKind.CRYSTAL, species)
            .map { Triple(mapSecDataCrystal[it.mapsec]?.name?.uppercase(), it.method, it.times) }
        // HOOTHOOT: ROUTE 29's grass at night only (bit 3), and its trees at any time.
        val hoot = spots(163)
        assertTrue(hoot.toString(), Triple("ROUTE 29", WildMethod.GRASS, 8) in hoot)
        assertTrue(hoot.toString(), hoot.any { it.second == WildMethod.HEADBUTT && it.third == 0 })
        // PIDGEY: ROUTE 29's grass in the morning and by day (bits 0 and 1).
        assertTrue(Triple("ROUTE 29", WildMethod.GRASS, 3) in spots(16))
        // PINECO is only in the trees; MAGIKARP takes every rod.
        assertTrue(spots(204).isNotEmpty() && spots(204).all { it.second == WildMethod.HEADBUTT || it.second == WildMethod.HEADBUTT_RARE })
        assertTrue(spots(129).map { it.second }.toSet().containsAll(listOf(WildMethod.OLD_ROD, WildMethod.GOOD_ROD, WildMethod.SUPER_ROD)))
        // Every map with wild Pokemon is under a landmark the MAP tab names.
        val all = (1..251).flatMap { DexDetails.worldCatchSpots(CrystalWorld, GameKind.CRYSTAL, it) }
        assertTrue(all.isNotEmpty() && all.all { mapSecDataCrystal[it.mapsec] != null })
    }

    @Test
    fun goldAndSilver() {
        for ((world, game, config) in listOf(Triple(GoldWorld, GameKind.GOLD, GEN2_GOLD), Triple(SilverWorld, GameKind.SILVER, GEN2_SILVER))) {
            activeGen2 = config
            DexDetails.romChanged()
            assertTrue(game.name, DexDetails.hasWorldSpots(world))
            fun spots(species: Int) = DexDetails.worldCatchSpots(world, game, species)
            // HOOTHOOT: grass at night; PINECO only in trees; every map under a landmark the MAP tab names.
            assertTrue(game.name, spots(163).any { it.method == WildMethod.GRASS && it.times == 8 })
            assertTrue(game.name, spots(204).isNotEmpty() && spots(204).all { it.method == WildMethod.HEADBUTT || it.method == WildMethod.HEADBUTT_RARE })
            assertTrue(game.name, (1..251).flatMap { spots(it) }.all { mapSecDataCrystal[it.mapsec] != null })
        }
    }
}
