package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The DS games' GUIDE (GuideGen4.kt over the data scripts/gen_gen4_guide.py generates from pret's decomps) on the
 * `platinum` fixture (a new game: TURTWIG, no badges) and the `heartgold` one (the player's save: all 16 badges, the
 * game cleared). The facts pinned are the decomps' (pokeplatinum res/field/encounters/encounters_route_201.json,
 * res/trainers/data/leader_roark.json; pokeheartgold files/fielddata/encountdata/gs_enc_data.json, trainers.json).
 */
class Gen4GuideTest {
    private fun platinum(hour: Int = 12): SaveProgress {
        activeGame = GameKind.PLATINUM
        val r = FixtureMemoryReader.load("platinum")
        return readGen4Progress(r, GEN4_PLATINUM_US, 0x0227E164L + GEN4_PLATINUM_US.bodyOff, hour)!!
    }

    private fun heartGold(hour: Int = 12): SaveProgress {
        activeGame = GameKind.HEARTGOLD
        val r = FixtureMemoryReader.load("heartgold")
        return readGen4Progress(r, GEN4_HEARTGOLD_US, 0x0227C28CL + GEN4_HEARTGOLD_US.bodyOff, hour)!!
    }

    private fun MapEncounters.grassNames() = grass.map { speciesName(it.species) to it.percent }

    @Test
    fun `the guides are the DS games' own`() {
        assertEquals(GuideId.PLATINUM, guideId(GameKind.PLATINUM, null))
        assertEquals(GuideId.HEARTGOLD, guideId(GameKind.HEARTGOLD, null))
        assertEquals(GuideId.SOULSILVER, guideId(GameKind.SOULSILVER, null))
        assertTrue(gameGuide(GuideId.PLATINUM)!!.world === PLATINUM_WORLD)
        assertTrue(gameGuide(GuideId.SOULSILVER)!!.world === SOULSILVER_WORLD)
        for (id in listOf(GuideId.PLATINUM, GuideId.HEARTGOLD, GuideId.SOULSILVER)) assertFalse(gameGuide(id)!!.verified)
    }

    @Test
    fun `Platinum - the save's flags, vars and badges`() {
        val p = platinum()
        assertTrue(p.flag(135))                       // FLAG_TALKED_TO_MOM
        assertEquals(387, p.variable(0x4030))         // VAR_PLAYER_STARTER: TURTWIG
        assertFalse((0 until 8).any { p.flag(GEN4_BADGE_FLAG + it) })
        assertEquals(12, p.variable(GEN4_VAR_HOUR))
    }

    @Test
    fun `Platinum - NEXT BOSS is ROARK, with his team`() {
        val p = platinum()
        val bosses = gameGuide(GuideId.PLATINUM)!!.bosses
        assertEquals(18, bosses.size)
        val next = bosses.first { !it.isDone(p) }
        assertEquals("LEADER ROARK", next.title)
        val team = PLATINUM_WORLD.party(next.trainer(p), p)
        assertEquals(listOf("GEODUDE" to 12, "ONIX" to 12, "CRANIDOS" to 14), team.map { speciesName(it.species) to it.level })
        assertEquals(listOf("Stealth Rock", "Rock Throw"), team[0].moves.map { lookupMove(it).name })
        for (b in bosses) {
            val t = PLATINUM_WORLD.party(b.trainer(p), p)
            assertTrue(b.title, t.size in 3..6 && t.all { it.moves.isNotEmpty() && it.level in 2..100 })
        }
        val cynthia = bosses.first { it.title == "CHAMPION CYNTHIA" }
        assertEquals("POKéMON LEAGUE", cynthia.where)
        assertEquals(62, PLATINUM_WORLD.party(cynthia.trainer(p), p).maxOf { it.level })   // GARCHOMP
    }

    @Test
    fun `Platinum - ROUTE 201's grass by the clock`() {
        // Its 12 slots: STARLY / BIDOOF, KRICKETOT in slot 4 (the morning's); slots 3 and 4 take the day pair (STARLY,
        // BIDOOF) or the night's (KRICKETOT, BIDOOF).
        val morning = PLATINUM_WORLD.encounters(0, 342, platinum(hour = 6))
        assertEquals(listOf("STARLY" to 50, "BIDOOF" to 40, "KRICKETOT" to 10), morning.grassNames())
        assertEquals(2 to 3, morning.grass.first().minLevel to morning.grass.first().maxLevel)
        val day = PLATINUM_WORLD.encounters(0, 342, platinum(hour = 12))
        assertEquals(setOf("STARLY" to 50, "BIDOOF" to 50), day.grassNames().toSet())
        val night = PLATINUM_WORLD.encounters(0, 342, platinum(hour = 22))
        assertEquals(listOf("BIDOOF" to 50, "STARLY" to 40, "KRICKETOT" to 10), night.grassNames())
        assertEquals("DAY", PLATINUM_WORLD.clockNote(platinum(hour = 12)))
        assertEquals("NIGHT", PLATINUM_WORLD.clockNote(platinum(hour = 2)))
        // The player's house: no wild Pokémon.
        assertTrue(PLATINUM_WORLD.encounters(0, 414, platinum()).isEmpty)
    }

    @Test
    fun `HeartGold - every badge and the game cleared, so NEXT BOSS is RED`() {
        val p = heartGold()
        assertTrue((0 until 16).all { p.flag(GEN4_BADGE_FLAG + it) })
        assertTrue(p.flag(HG_FLAG_GAME_CLEAR))
        val bosses = gameGuide(GuideId.HEARTGOLD)!!.bosses
        val next = bosses.first { !it.isDone(p) }
        assertEquals("RED", next.title)
        val red = HEARTGOLD_WORLD.party(next.trainer(p), p)
        assertEquals("PIKACHU" to 88, speciesName(red[0].species) to red[0].level)
        val falkner = HEARTGOLD_WORLD.party(HEARTGOLD_WORLD.trainer("FALKNER"), p)
        assertEquals(listOf("PIDGEY" to 9, "PIDGEOTTO" to 13), falkner.map { speciesName(it.species) to it.level })
        assertEquals(listOf("Tackle", "Sand-Attack"), falkner[0].moves.map { lookupMove(it).name })
    }

    @Test
    fun `HeartGold and SoulSilver - each game's own wild Pokemon, by the clock`() {
        // ROUTE 29: PIDGEY / SENTRET by day, HOOTHOOT / RATTATA at night.
        val morning = HEARTGOLD_WORLD.encounters(0, 33, heartGold(hour = 6)).grassNames().toMap()
        assertEquals(mapOf("PIDGEY" to 55, "SENTRET" to 40, "RATTATA" to 5), morning)
        val night = HEARTGOLD_WORLD.encounters(0, 33, heartGold(hour = 22)).grassNames().toMap()
        assertTrue("HOOTHOOT" in night && "PIDGEY" !in night)
        assertEquals(100, night.values.sum())
        assertEquals("MORNING", HEARTGOLD_WORLD.clockNote(heartGold(hour = 6)))
        // ROUTE 36: GROWLITHE in HeartGold's grass, VULPIX in SoulSilver's.
        val hg = HEARTGOLD_WORLD.encounters(0, 40, heartGold()).grassNames().toMap()
        val ss = SOULSILVER_WORLD.encounters(0, 40, heartGold()).grassNames().toMap()
        assertTrue("GROWLITHE" in hg && "VULPIX" !in hg)
        assertTrue("VULPIX" in ss && "GROWLITHE" !in ss)
    }

    @Test
    fun `HERE's items - item balls and hidden items by the map's place, with the save's done flags`() {
        // ROUTE 202's POTION ball (FLAG_OBTAINED_ROUTE_202_POTION), not picked up in the new game.
        val route202 = areaThings(GuideId.PLATINUM, areaSection(GameKind.PLATINUM, 343, -1))
        val potion = route202.single { it.kind == AreaKind.ITEM && it.flag == 1014 }
        assertEquals(17 to "", potion.id to potion.where)
        assertFalse(platinum().flag(potion.flag))
        // ROUTE 29's POTION ball and its hidden NUGGET: the player's HeartGold save left both (it picked up 6 of the
        // game's 257 item balls - FLAG_HIDE_ITEMBALL_*, set by the ball's HidePerson - and none of its hidden items).
        val route29 = areaThings(GuideId.HEARTGOLD, areaSection(GameKind.HEARTGOLD, 33, -1))
        val ball = route29.single { it.kind == AreaKind.ITEM && it.flag == 0x439 }
        assertEquals(17, ball.id)
        assertTrue(route29.any { it.kind == AreaKind.HIDDEN && it.id == 92 })   // NUGGET
        // By the entry's index, not its place in the table: FLAG_HIDDENITEM_R30_POTION and FLAG_HIDDENITEM_T23_FULL_HEAL.
        val hidden = allAreaThings(GuideId.HEARTGOLD).values.flatten().filter { it.kind == AreaKind.HIDDEN }
        assertEquals(setOf(17), hidden.filter { it.flag == 802 }.map { it.id }.toSet())
        assertEquals(setOf(27), hidden.filter { it.flag == 806 }.map { it.id }.toSet())
        val p = heartGold()
        assertFalse(route29.any { p.flag(it.flag) })
        assertTrue(p.flag(0x442))   // one of the balls it did pick up
        // A building's items count with its town, named by the map they're in.
        assertTrue(areaThings(GuideId.HEARTGOLD, areaSection(GameKind.HEARTGOLD, 33, -1)).isNotEmpty())
        assertTrue(allAreaThings(GuideId.PLATINUM).values.flatten().any { it.where.isNotEmpty() })
    }

    @Test
    fun `HeartGold and SoulSilver - each game's own wing and bell on the hand-written pages`() {
        fun titles(id: GuideId) = gameGuide(id)!!.pages.flatMap { p -> p.sections.flatMap { it.entries.map { e -> e.title } } }
        assertTrue("RAINBOW WING" in titles(GuideId.HEARTGOLD) && "CLEAR BELL" in titles(GuideId.HEARTGOLD))
        assertTrue("SILVER WING" in titles(GuideId.SOULSILVER) && "TIDAL BELL" in titles(GuideId.SOULSILVER))
        // The player's save has every HM: WHERE IS marks all eight.
        val bag = readGen4Telemetry(FixtureMemoryReader.load("heartgold").also { activeGame = GameKind.HEARTGOLD }, GEN4_HEARTGOLD_US)
            .items.map { it.itemId }.toSet()
        val hms = gameGuide(GuideId.HEARTGOLD)!!.pages.first { it.title == "WHERE IS" }.sections.first().entries
        assertEquals(8, hms.size)
        assertTrue(hms.all { GuideContext(null, bag, null).has(it.have) })
    }

    /** A save with [flags] set and [vars] (0x4000-based) as Gen4World reads them. */
    private fun save(flags: List<Int> = emptyList(), vars: Map<Int, Int> = emptyMap()): SaveProgress {
        val f = ByteArray(0x200)
        for (n in flags) f[n / 8] = (f[n / 8].toInt() or (1 shl (n % 8))).toByte()
        val v = ByteArray(0x200 * 2)
        for ((id, value) in vars) { v[(id - 0x4000) * 2] = value.toByte(); v[(id - 0x4000) * 2 + 1] = (value shr 8).toByte() }
        return SaveProgress(f, v)
    }

    @Test
    fun `the League's rematch teams once the game brings them`() {
        // Platinum: the rematch entries come after the first run, offered once Charon is arrested, until each is beaten.
        val pt = gameGuide(GuideId.PLATINUM)!!.bosses
        assertEquals(18, pt.size)
        val aaron2 = pt.first { it.where == "POKéMON LEAGUE REMATCH" }
        assertEquals("ELITE FOUR AARON", aaron2.title)
        assertTrue(aaron2.isDone(save(listOf(PT_FLAG_GAME_COMPLETED))))
        val after = save(listOf(PT_FLAG_GAME_COMPLETED, PT_FLAG_E4_REMATCH))
        assertFalse(aaron2.isDone(after))
        assertEquals(aaron2, pt.filter { !it.isDone(after) }.first { it.where == "POKéMON LEAGUE REMATCH" })
        assertEquals(PLATINUM_WORLD.trainer("AARON_2"), aaron2.trainer(after))
        assertTrue(PLATINUM_WORLD.party(aaron2.trainer(after), after).minOf { it.level } >
            PLATINUM_WORLD.party(PLATINUM_WORLD.trainer("AARON"), after).maxOf { it.level })
        assertTrue(aaron2.isDone(save(listOf(PT_FLAG_GAME_COMPLETED, PT_FLAG_E4_REMATCH, PT_TRAINER_FLAGS + aaron2.trainer(after)))))
        assertEquals(PLATINUM_WORLD.trainer("CYNTHIA_2"), pt.last().trainer(after))
        // HeartGold / SoulSilver: after RED, while VAR 0x4135 is 8 or more.
        for (id in listOf(GuideId.HEARTGOLD, GuideId.SOULSILVER)) {
            val hg = gameGuide(id)!!.bosses
            val will2 = hg.first { it.where == "POKéMON LEAGUE REMATCH" }
            assertEquals("RED", hg[hg.indexOf(will2) - 1].title)
            assertTrue(will2.isDone(save(listOf(HG_FLAG_GAME_CLEAR))))
            val later = save(listOf(HG_FLAG_GAME_CLEAR), mapOf(HG_VAR_E4_REMATCH to 8))
            assertFalse(will2.isDone(later))
            assertEquals(702, will2.trainer(later))
            assertEquals(701, hg.last().trainer(later))
            assertTrue(will2.isDone(save(listOf(HG_FLAG_GAME_CLEAR, HG_TRAINER_FLAGS + 702), mapOf(HG_VAR_E4_REMATCH to 8))))
        }
    }

    @Test
    fun `OTHER VERSION's slots are where HeartGold and SoulSilver differ`() {
        val hg = HEARTGOLD_WORLD.otherVersionSlots(SOULSILVER_WORLD)
        val ss = SOULSILVER_WORLD.otherVersionSlots(HEARTGOLD_WORLD)
        assertTrue(hg.size > 100 && hg.size % 4 == 0)
        assertEquals(hg.size, ss.size)
        for (i in hg.indices step 4) {
            val off = hg[i + 1]
            assertTrue(off in 0x14 until 0xC4 && off % 2 == 0)
            assertTrue(hg[i + 2] != hg[i + 3] && hg[i + 2] in 1..493 && hg[i + 3] in 1..493)
            // The same slot seen from SoulSilver: the two species swapped.
            assertEquals(listOf(hg[i], off, hg[i + 3], hg[i + 2]), ss.slice(i until i + 4))
        }
        // GROWLITHE (58) is HeartGold's where SoulSilver has VULPIX (37), somewhere.
        assertTrue((hg.indices step 4).any { hg[it + 2] == 58 && hg[it + 3] == 37 })
        assertTrue(PLATINUM_WORLD.otherVersionSlots(PLATINUM_WORLD).isEmpty())
    }

    /** The DEX's AREA on a DS game: a species' places from the guide world's wild sets (no GuideTables there). */
    @Test
    fun `the DEX's AREA comes from the world's wild sets`() {
        activeGame = GameKind.PLATINUM
        assertTrue(DexDetails.hasWorldSpots(PLATINUM_WORLD))
        fun places(world: GuideWorld, game: GameKind, species: Int) =
            DexDetails.worldCatchSpots(world, game, species).map { Triple(areaSectionName(game, it.mapsec)?.uppercase(), it.method, it.times) }
        // STARLY (396): Route 201's grass, pokeplatinum's encounters_route_201.json.
        val starly = places(PLATINUM_WORLD, GameKind.PLATINUM, 396)
        println("AREA starly $starly")
        assertTrue(starly.any { it.first == "ROUTE 201" && it.second == WildMethod.GRASS })
        // MAGIKARP (129) is fished, and only fished or surfed.
        val karp = DexDetails.worldCatchSpots(PLATINUM_WORLD, GameKind.PLATINUM, 129)
        assertTrue(karp.any { it.method == WildMethod.OLD_ROD })
        assertTrue(karp.none { it.method == WildMethod.GRASS })
        // ARCEUS (493): nowhere in the wild.
        assertTrue(DexDetails.worldCatchSpots(PLATINUM_WORLD, GameKind.PLATINUM, 493).isEmpty())
        // A Pokémon out at night only is marked with its time; one out all day isn't.
        val all = (1..493).flatMap { DexDetails.worldCatchSpots(PLATINUM_WORLD, GameKind.PLATINUM, it) }
        assertTrue(all.any { it.times != 0 } && all.any { it.times == 0 })
        println("AREA cached ${DexDetails.cachedWorldSpots(PLATINUM_WORLD, GameKind.PLATINUM, 396)?.size}")

        activeGame = GameKind.HEARTGOLD
        val hoothoot = places(HEARTGOLD_WORLD, GameKind.HEARTGOLD, 163)
        println("AREA hoothoot $hoothoot")
        // HOOTHOOT: Route 29's grass, at night only (bit 3).
        assertTrue(hoothoot.any { it.first == "ROUTE 29" && it.second == WildMethod.GRASS && it.third == (1 shl 3) })

        activeGame = GameKind.BLACK
        assertTrue(DexDetails.hasWorldSpots(BLACK_WORLD))
        val patrat = places(BLACK_WORLD, GameKind.BLACK, 504)
        println("AREA patrat $patrat")
        assertTrue(patrat.any { it.first == "ROUTE 1" && it.second == WildMethod.GRASS })
        activeGame = GameKind.FIRERED
    }

    /** HERE's PEOPLE in HeartGold / SoulSilver: gift Pokémon, eggs, in-game trades and items handed over, from the maps'
     * own scripts (the generator's doc). Violet City is place 128. */
    @Test fun heartGoldPeople() {
        val violet = areaThings(GuideId.HEARTGOLD, 128)
        // The egg from the professor's aide, the three from the man in the Pokémon Center (each with its own flag).
        assertEquals(listOf(175, 179, 194, 218), violet.filter { it.kind == AreaKind.EGG }.map { it.id }.sorted())
        assertTrue(violet.filter { it.kind == AreaKind.EGG }.all { it.flag > 0 })
        // The house's trade: theirs for the one they ask.
        val trade = violet.single { it.kind == AreaKind.TRADE }
        assertEquals(95 to 69, trade.id to trade.wants)
        // The gym leader's TM, marked done by its own flag.
        assertTrue(violet.any { it.kind == AreaKind.GIFT && it.flag > 0 && it.where.contains("GYM") })
        // No daily berry lottery listed as a dozen gifts.
        assertTrue(violet.count { it.kind == AreaKind.GIFT && it.id in 149..212 } <= 3)
        // SoulSilver shares the lines.
        assertEquals(violet, areaThings(GuideId.SOULSILVER, 128))
        // Every trade in the game names two real species.
        val all = (0..400).flatMap { areaThings(GuideId.HEARTGOLD, it) }
        assertTrue(all.count { it.kind == AreaKind.TRADE } >= 9)
        assertTrue(all.filter { it.kind == AreaKind.TRADE }.all { it.id in 1..493 && it.wants in 1..493 })
    }

    /** HERE's PEOPLE in Platinum: its four in-game trades, the two eggs, gift Pokémon and the gym leaders' TMs. Oreburgh
     * City is place 8, Eterna City 9. */
    @Test fun platinumPeople() {
        val all = (0..130).flatMap { areaThings(GuideId.PLATINUM, it) }
        assertEquals(setOf(63 to 66, 441 to 418, 93 to 308, 129 to 456), all.filter { it.kind == AreaKind.TRADE }.map { it.id to it.wants }.toSet())
        assertEquals(listOf(175, 447), all.filter { it.kind == AreaKind.EGG }.map { it.id }.sorted())
        assertTrue(all.any { it.kind == AreaKind.MON && it.id == 133 && it.flag > 0 })
        val oreburgh = areaThings(GuideId.PLATINUM, 8)
        assertTrue(oreburgh.any { it.kind == AreaKind.TRADE && it.where == "OREBURGH CITY NORTH HOUSE 1F" })
        assertTrue(oreburgh.any { it.kind == AreaKind.GIFT && it.flag > 0 && it.where.contains("GYM") })
        // The items the generator wrote before are all still there.
        assertTrue(all.count { it.kind == AreaKind.ITEM || it.kind == AreaKind.HIDDEN } >= 591)
    }
}
