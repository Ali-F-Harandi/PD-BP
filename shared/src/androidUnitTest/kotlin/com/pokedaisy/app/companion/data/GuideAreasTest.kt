package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** HERE's area data (GuideAreas*Gen.kt), checked against the decomps' own maps and scripts. */
class GuideAreasTest {
    /** MAPSEC_CELADON_CITY: the rooftop EEVEE (CeladonCity_Condominiums_RoofRoom) and the TEA. */
    @Test fun celadonCity() {
        val things = areaThings(GuideId.FIRERED, 94)
        assertTrue(things.any { it.kind == AreaKind.MON && it.id == 133 && it.where == "CONDOMINIUMS ROOF ROOM" })
        assertTrue(things.any { it.kind == AreaKind.GIFT && it.id == 369 && it.flag != 0 }) // ITEM_TEA
    }

    /** MAPSEC_RUSTBORO_CITY: HM01 CUT in the CUTTER's house, flagged FLAG_RECEIVED_HM_CUT (0x89). */
    @Test fun rustboroCity() {
        val cut = areaThings(GuideId.EMERALD, 10).single { it.kind == AreaKind.GIFT && it.id == 339 }
        assertEquals("CUTTERS HOUSE", cut.where)
        assertEquals(0x89, cut.flag)
    }

    /** Route 104's ITEM_POTION item ball; hidden items there too. */
    @Test fun route104() {
        val things = areaThings(GuideId.EMERALD, 19)
        assertTrue(things.any { it.kind == AreaKind.ITEM && it.id == 13 })
        assertTrue(things.count { it.kind == AreaKind.HIDDEN } >= 3)
    }

    /** pokefirered's `#if defined(LEAFGREEN)` trades: ROUTE 5's gate wants NIDORAN♀ for NIDORAN♂ in LeafGreen. */
    @Test fun leafGreenTrades() {
        val fr = areaThings(GuideId.FIRERED, 129).single { it.kind == AreaKind.TRADE }
        val lg = areaThings(GuideId.LEAFGREEN, 129).single { it.kind == AreaKind.TRADE }
        assertEquals(29 to 32, fr.id to fr.wants) // NIDORAN♀ for NIDORAN♂
        assertEquals(32 to 29, lg.id to lg.wants)
        assertEquals(fr.flag, lg.flag)
    }

    /** Monomyth v1.2 (from its ROM): ROUTE 1 (map section 16) has item balls 8, 74 and 37 (flags 0x196, 0x197, 0x8B4) and
     *  hidden items 42 and 4 (0x1F4 + their ids 0 and 0xFFA4: flags 0x1F4 and 0x198); CHAMOMILE TOWN (0) hands out 5 of
     *  item 4 and 2 of item 32 under flag 0x881. v1.0 and v1.1 have none. */
    @Test fun monomythV12() {
        assertEquals(GuideId.MONOMYTH_V1_2, GUIDE_TABLES_MONOMYTH_V1_2.guide)
        val route1 = areaThings(GuideId.MONOMYTH_V1_2, 16)
        assertEquals(listOf(8 to 0x196, 37 to 0x8B4, 74 to 0x197),
            route1.filter { it.kind == AreaKind.ITEM }.map { it.id to it.flag }.sortedBy { it.first })
        assertEquals(listOf(4 to 0x198, 42 to 0x1F4),
            route1.filter { it.kind == AreaKind.HIDDEN }.map { it.id to it.flag }.sortedBy { it.first })
        val town = areaThings(GuideId.MONOMYTH_V1_2, 0)
        assertTrue(town.any { it.kind == AreaKind.GIFT && it.id == 4 && it.qty == 5 && it.flag == 0x881 })
        assertTrue(town.any { it.kind == AreaKind.GIFT && it.id == 32 && it.qty == 2 && it.flag == 0x881 })
        assertTrue(areaThings(GuideId.MONOMYTH, 16).isEmpty())
        assertTrue(areaThings(GUIDE_TABLES_MONOMYTH_V1_1.guide, 16).isEmpty())
    }

    @Test fun otherGamesHaveNone() {
        assertTrue(areaThings(guideId(GameKind.UNBOUND, null), 10).isEmpty())
        assertEquals(areaKey("Pokémon Tower"), areaKey("POKEMON TOWER"))
    }
}
