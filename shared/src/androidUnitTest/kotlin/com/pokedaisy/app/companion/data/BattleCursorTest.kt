package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The battle menus' cursors (NativeConfig.actionCursor / moveCursor) on a real capture: the German
 * Emerald battle (English Emerald's RAM) stopped at the action menu, FIGHT highlighted.
 */
class BattleCursorTest {
    @Test
    fun `the action cursor sits on FIGHT at the action menu`() {
        val ram = FixtureMemoryReader.load("emerald_de_battle")
        val cfg = NATIVE_EMERALD_DE
        assertEquals(0, ram.readCoreMemory(cfg.actionCursor, 1)[0].toInt())
        assertTrue((ram.readCoreMemory(cfg.moveCursor, 1)[0].toInt() and 0xFF) in 0..3)
    }

    @Test
    fun `the hacks checked headless sit on FIGHT at their action menus`() {
        val here = FixtureMemoryReader.keys().toSet()
        org.junit.Assume.assumeTrue("no battle fixtures", "unbound_battle" in here)
        // Unbound keeps FireRed's cursors (CFRU's EWRAM is FireRed's); SoulGold's are its own, the same in every build.
        listOf("unbound_battle" to NATIVE_UNBOUND, "soulgold_battle" to NATIVE_SOULGOLD, "soulgold_v12_battle" to NATIVE_SOULGOLD_V1_2,
            "soulgold_v12b_battle" to NATIVE_SOULGOLD_V1_2B, "soulgold_v12c_battle" to NATIVE_SOULGOLD_V1_2C,
            "soulgold_v121_battle" to NATIVE_SOULGOLD_V1_2_1,
            "emerald_kaizo_battle" to NATIVE_EMERALD_KAIZO, "riverteal_battle" to NATIVE_RIVERTEAL, "emerald_mwisbest_battle" to NATIVE_EMERALD_RETAIL, "emerald_legacy_battle" to NATIVE_EMERALD_LEGACY, "radical_red_battle" to NATIVE_RADICAL_RED_V4_1,
            "gaia_battle" to NATIVE_GAIA_V3_2, "glazed_battle" to NATIVE_GLAZED, "lazarus_battle" to NATIVE_LAZARUS,
            "odyssey_battle" to NATIVE_ODYSSEY, "amethyst_battle" to NATIVE_AMETHYST, "amethyst_v143_battle" to NATIVE_AMETHYST_V1_4_3, "crystal_advance_redux_battle" to NATIVE_CRYSTAL_ADVANCE_REDUX, "sword_shield_up_battle" to NATIVE_SWORD_SHIELD,
            "emerald_seaglass_battle" to NATIVE_EMERALD_SEAGLASS, "tmt2_battle" to NATIVE_TMT2, "heart_and_soul_battle" to NATIVE_HEART_AND_SOUL,
            "orange_islands_battle" to NATIVE_ORANGE_ISLANDS, "ultra_violet_battle" to NATIVE_ULTRA_VIOLET, "celia_battle" to NATIVE_CELIA,
            "rocket_edition_battle" to NATIVE_ROCKET_EDITION, "ash_gray_battle" to NATIVE_ASH_GRAY, "ash_gray_fork_battle" to NATIVE_ASH_GRAY,
            "ghost_grey_battle" to NATIVE_GHOST_GREY, "firered_reignited_battle" to NATIVE_FIRERED_REIGNITED, "ghost_grey_v101_battle" to NATIVE_GHOST_GREY_V1_0_1,
            "lets_go_pikachu_battle" to NATIVE_LETS_GO_PIKACHU, "lets_go_eevee_battle" to NATIVE_LETS_GO_EEVEE,
            "clover_battle" to NATIVE_CLOVER, "elysium_a_battle" to NATIVE_ELYSIUM_A, "elysium_b_battle" to NATIVE_ELYSIUM_B,
            "phoenix_red_battle" to NATIVE_PHOENIX_RED,
            "rhythm_battle" to NATIVE_RHYTHM, "rhythm_v1_6_0_battle" to NATIVE_RHYTHM_V1_6_0,
            "rhythm_v1_7_1_battle" to NATIVE_RHYTHM_V1_7_1,
            "oops_all_eevees_battle" to NATIVE_OOPS_ALL_EEVEES,
            "super_dark_worship_battle" to NATIVE_SUPER_DARK_WORSHIP, "frlg_plus_battle" to NATIVE_FRLG_PLUS,
            "pisces_battle" to NATIVE_PISCES, "azoth_battle" to NATIVE_AZOTH, "azoth_beta_32_battle" to NATIVE_AZOTH,
            "platinum_emerald_battle" to NATIVE_PLATINUM_EMERALD, "platinum_emerald_v0_54_8_battle" to NATIVE_PLATINUM_EMERALD_V0_54_8,
            "emerald_ex_battle" to NATIVE_EMERALD_EX,
            "recharged_yellow_v180_battle" to NATIVE_RECHARGED_YELLOW_V1_8_0, "recharged_yellow_v190_battle" to NATIVE_RECHARGED_YELLOW_V1_9_0,
            "recharged_yellow_v194_battle" to NATIVE_RECHARGED_YELLOW_V1_9_4, "recharged_yellow_battle" to NATIVE_RECHARGED_YELLOW_V1_9_7,
            "mariomon_v1_5_1_battle" to NATIVE_MARIOMON_V1_5_1, "mariomon_v1_5_2_battle" to NATIVE_MARIOMON_V1_5_2, "mariomon_v1_4_2_battle" to NATIVE_MARIOMON_V1_4_2, "mariomon_v1_3_battle" to NATIVE_MARIOMON_V1_3,
            "mariomon_v1_2_2_battle" to NATIVE_MARIOMON_V1_2_2, "mariomon_v1_2_1_battle" to NATIVE_MARIOMON_V1_2_1,
            "quetzal_battle" to NATIVE_QUETZAL, "quetzal_es_battle" to NATIVE_QUETZAL_ES,
            "quetzal_v1_battle" to NATIVE_QUETZAL_V1, "quetzal_es_v1_battle" to NATIVE_QUETZAL_ES_V1, "imperium_battle" to NATIVE_IMPERIUM, "rowe_battle" to NATIVE_ROWE,
            "quetzal_084_battle" to NATIVE_QUETZAL_V084, "quetzal_es_084_battle" to NATIVE_QUETZAL_V084_ES,
            "quetzal_moemon_084_battle" to NATIVE_QUETZAL_MOEMON_V084, "quetzal_moemon_es_084_battle" to NATIVE_QUETZAL_MOEMON_V084_ES,
            "gs_chronicles_battle" to NATIVE_GS_CHRONICLES,
            "recharged_emerald_v225_battle" to NATIVE_RECHARGED_EMERALD_V2_2_5, "recharged_emerald_battle" to NATIVE_RECHARGED_EMERALD_V2_2_8,
            "recharged_emerald_rebalanced_battle" to NATIVE_RECHARGED_EMERALD_REBALANCED_V2_2_8,
            "sapphire_rev1_battle" to NATIVE_SAPPHIRE,
            // Elite Redux's own menu: 0 is FIGHT there too.
            "elite_redux_battle" to NATIVE_ELITE_REDUX_V2_65_4_1B, "elite_redux_v2653_battle" to NATIVE_ELITE_REDUX_V2_65_3B,
            "elite_redux_v2655_battle" to NATIVE_ELITE_REDUX_V2_65_5_2B,
            "team_rocket_battle" to NATIVE_TEAM_ROCKET, "team_rocket_trainer" to NATIVE_TEAM_ROCKET,
            "wishes_battle" to NATIVE_WISHES, "wishes_trainer" to NATIVE_WISHES,
            "wishes_v1_3_2_battle" to NATIVE_WISHES_V1_3_2, "wishes_v1_3_2_trainer" to NATIVE_WISHES_V1_3_2,
            "wishes_v1_3_0_battle" to NATIVE_WISHES_V1_3_0, "wishes_v1_3_0_trainer" to NATIVE_WISHES_V1_3_0,
            "light_and_shadow_battle" to NATIVE_LIGHT_AND_SHADOW, "light_and_shadow_trainer" to NATIVE_LIGHT_AND_SHADOW,
            "fire_of_sky_battle" to NATIVE_FIRE_OF_SKY, "fire_of_sky_trainer" to NATIVE_FIRE_OF_SKY,
            "wild_indigo_battle" to NATIVE_WILD_INDIGO, "wild_indigo_trainer" to NATIVE_WILD_INDIGO,
            "ceruleum_battle" to NATIVE_CERULEUM, "ceruleum_alt_battle" to NATIVE_CERULEUM_ALT,
            "gen3_evolved_battle" to NATIVE_GEN3_EVOLVED,
            "gen3_evolved_v1_0_17_battle" to NATIVE_GEN3_EVOLVED_V1_0_17,
            "gen3_evolved_v1_0_26_battle" to NATIVE_GEN3_EVOLVED_V1_0_26,
            "gen3_evolved_v1_1_6_battle" to NATIVE_GEN3_EVOLVED_V1_1_6,
            "gen3_evolved_v1_1_7_battle" to NATIVE_GEN3_EVOLVED_V1_1_7,
            "journey_battle" to NATIVE_JOURNEY,
            "journey_v1_0_4_battle" to NATIVE_JOURNEY_V1_0_4,
            // Super Emerald: RIGHT / DOWN / LEFT walk 0 -> 1 -> 3 -> 2, a written 2 + A opens the party, a written move 2 + A
            // spent that move's PP (headless, 2026-12-18).
            "super_emerald_battle" to NATIVE_SUPER_EMERALD,
            "rougerogue_battle" to NATIVE_ROUGEROGUE, "rougerogue_trainer" to NATIVE_ROUGEROGUE,
            "dreamstone_battle" to NATIVE_DREAMSTONE, "dreamstone_trainer" to NATIVE_DREAMSTONE,
            "monomyth_battle" to NATIVE_MONOMYTH, "monomyth_trainer" to NATIVE_MONOMYTH,
            "monomyth_v1_1_battle" to NATIVE_MONOMYTH_V1_1, "monomyth_v1_1_trainer" to NATIVE_MONOMYTH_V1_1,
            "monomyth_v1_2_battle" to NATIVE_MONOMYTH_V1_2, "monomyth_v1_2_trainer" to NATIVE_MONOMYTH_V1_2,
            // Modern Emerald: its build's gActionSelectionCursor / gMoveSelectionCursor (RIGHT / DOWN walk 0 -> 1 -> 3, a
            // written 2 + A opens the party, a written move 1 + A spent its PP: headless, 2026-11-09).
            "modern_emerald_battle" to NATIVE_MODERN_EMERALD,
            // Epsilon Emerald: RIGHT / DOWN walk 0 -> 1 -> 3, a written 2 + A opens the party, a written move 1 + A spent its
            // PP (headless, 2026-11-15).
            "epsilon_emerald_battle" to NATIVE_EPSILON_EMERALD,
            "epsilon_emerald_v1_0_3_battle" to NATIVE_EPSILON_EMERALD_V1_0_3,
            "epsilon_emerald_v1_0_4_battle" to NATIVE_EPSILON_EMERALD_V1_0_4,
            "epsilon_emerald_v1_0_5_battle" to NATIVE_EPSILON_EMERALD_V1_0_5,
            "epsilon_emerald_v1_0_6_battle" to NATIVE_EPSILON_EMERALD_V1_0_6,
        ).filter { (fixture) -> fixture in here }.forEach { (fixture, cfg) ->   // (one not on this machine skips only itself)
            val ram = FixtureMemoryReader.load(fixture)
            assertEquals(fixture, 0, ram.readCoreMemory(cfg.actionCursor, 1)[0].toInt())
            assertTrue(fixture, (ram.readCoreMemory(cfg.moveCursor, 1)[0].toInt() and 0xFF) in 0..3)
        }
    }

    @Test
    fun `only the configs checked headless have them`() {
        assertEquals(0x020244ACL to 0x020244B0L, NATIVE_EMERALD_RETAIL.actionCursor to NATIVE_EMERALD_RETAIL.moveCursor)
        assertEquals(0x02023FF8L to 0x02023FFCL, NATIVE_FIRERED_REV1.actionCursor to NATIVE_FIRERED_REV1.moveCursor)
        assertEquals(0x02023FF8L to 0x02023FFCL, NATIVE_UNBOUND.actionCursor to NATIVE_UNBOUND.moveCursor)
        assertEquals(0x02023FF8L to 0x02023FFCL, NATIVE_UNBOUND_FR.actionCursor to NATIVE_UNBOUND_FR.moveCursor)
        assertEquals(0x02001E50L to 0x02001E54L, NATIVE_SOULGOLD.actionCursor to NATIVE_SOULGOLD.moveCursor)
        assertEquals(0x02001E50L to 0x02001E54L, NATIVE_SOULGOLD_V1_2C.actionCursor to NATIVE_SOULGOLD_V1_2C.moveCursor)
        assertEquals(0x02001E50L to 0x02001E54L, NATIVE_SOULGOLD_V1_2_1.actionCursor to NATIVE_SOULGOLD_V1_2_1.moveCursor)
        assertEquals(0x02024E60L to 0x02024E64L, NATIVE_RUBY.actionCursor to NATIVE_RUBY.moveCursor)
        // Retail FireRed 1.0 and LeafGreen themselves (checked headless on the retail carts, 2026-11-14): their own configs,
        // which the Poller picks on a retail hash only - the bases below carry the language ports and the hacks.
        listOf(NATIVE_FIRERED_REV0_RETAIL, NATIVE_LEAFGREEN_REV0_RETAIL, NATIVE_LEAFGREEN_REV1_RETAIL).forEach {
            assertEquals(0x02023FF8L to 0x02023FFCL, it.actionCursor to it.moveCursor)
        }
        // Japanese Emerald and the FireRed / LeafGreen language ports (2026-11-18): mapped through the handlers' pools, a written
        // POKéMON cell + A and a written move cell + A checked headless on each cart.
        assertEquals(0x02024150L to 0x02024154L, NATIVE_EMERALD_JA.actionCursor to NATIVE_EMERALD_JA.moveCursor)
        listOf("BPRD0", "BPRF0", "BPRI0", "BPRS0", "BPGD0", "BPGF0", "BPGI0", "BPGS0").forEach {
            val p = RETAIL_PORTS.getValue(it)()
            assertEquals(it, 0x02023FF8L to 0x02023FFCL, p.actionCursor to p.moveCursor)
        }
        listOf("BPRJ0", "BPRJ1", "BPGJ0", "BPGJ1").forEach {
            val p = RETAIL_PORTS.getValue(it)()
            assertEquals(it, 0x02023F58L to 0x02023F5CL, p.actionCursor to p.moveCursor)
        }
        // The bases the hacks copy are zeroed; the hacks' base configs never had them.
        listOf(NATIVE_LEAFGREEN_REV0, NATIVE_LEAFGREEN_REV1, NATIVE_EMERALD, NATIVE_FIRERED_REV0, NATIVE_EMERALD_ROGUE).forEach {
            assertEquals(0L to 0L, it.actionCursor to it.moveCursor)
        }
    }

    @Test
    fun `Ruby and Sapphire's battle controls - the controller sits in HandleInputChooseAction`() {
        val ram = FixtureMemoryReader.load("sapphire_rev1_battle")
        val cfg = NATIVE_SAPPHIRE
        assertTrue(cfg.hasBattleInputAddrs)
        assertEquals(cfg.handleInputChooseAction or 1, u32le(ram.readCoreMemory(cfg.battlerControllerFuncs, 4), 0))
    }

    /** A hack found by its own game code and hash hands out its cursors like any hash-matched hack: Ultra Violet
     * (PUVV) never did, so its battle buttons walked the menus and HIDE BATTLE MENU stayed hidden (a player's report,
     * 1.7.0 beta 1). Detected from the ROM file over its battle fixture. */
    @Test
    fun `Ultra Violet detected from its ROM hands out its battle cursors`() {
        val file = java.io.File(RETAIL_ROM_DIR + "Pokemon Ultra Violet (v1.22).gba")
        org.junit.Assume.assumeTrue("Ultra Violet's ROM isn't here", file.isFile)
        val bytes = file.readBytes()
        val bus = RomFileReader(bytes).withRam(FixtureMemoryReader.load("ultra_violet_battle"))
        val before = EmulatorCore.current
        EmulatorCore.current = object : EmulatorCore {
            override fun readBytes(addr: Long, len: Int) = bus.readCoreMemory(addr, len)
            override fun readInto(addr: Long, dst: ByteArray): Boolean { bus.readCoreMemory(addr, dst.size).copyInto(dst); return true }
            override fun romCode() = String(bytes, 0xAC, 4, Charsets.US_ASCII)
            override fun romSize() = bytes.size.toLong()
            override fun platform() = EmulatorCore.PLATFORM_GBA
            override fun romRead(off: Long, len: Int): ByteArray? = null
        }
        try {
            val sampler = TelemetrySampler()
            sampler.sample(bus)
            assertEquals(NATIVE_ULTRA_VIOLET.actionCursor to NATIVE_ULTRA_VIOLET.moveCursor, sampler.knownCursorAddrs)
        } finally { EmulatorCore.current = before }
    }
}
