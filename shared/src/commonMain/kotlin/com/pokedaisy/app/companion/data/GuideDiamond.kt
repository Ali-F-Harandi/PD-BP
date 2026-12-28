package com.pokedaisy.app.companion.data

/**
 * Pokémon Diamond's and Pearl's guide (USA rev 5): one text, each with its own wild Pokémon ([DIAMOND_WORLD], [PEARL_WORLD],
 * scripts/gen_dp_world.py). The hand-written pages are from the cart's own scripts (that generator's PEOPLE and ITEM lines have
 * the map each thing is on), in our own words. Where they aren't Platinum's ([GUIDE_PLATINUM]):
 * - the third gym is Veilstone's and Hearthome's the fifth (the leaders' levels, and the League's guard counting badges);
 * - HM04 is handed over on the Lost Tower's 5F, HM05 in the Great Marsh (area 6);
 * - SURF needs the Relic Badge and DEFOG the Fen Badge (pokediamond's field_move.c, FieldMove_CheckSurf / CheckDefog).
 * Item ids are pokediamond's (constants/items.h), the same as Platinum's.
 */
private const val DP_HM01 = 420
private const val DP_BICYCLE = 450
private const val DP_OLD_ROD = 445
private const val DP_GOOD_ROD = 446
private const val DP_SUPER_ROD = 447
private const val DP_VS_SEEKER = 443
private const val DP_EXPLORER_KIT = 428
private const val DP_POKE_RADAR = 431
private const val DP_SECRETPOTION = 464
private const val DP_WORKS_KEY = 438
private const val DP_STORAGE_KEY = 463
private const val DP_GALACTIC_KEY = 440

/** The gyms (done with the badge, constants/badge.h's ids), then the League: each room's trainer flag, or the game
 * completed - a new run through the League clears the rooms' flags again. */
private fun dpBosses(world: Gen4World): List<Boss> {
    fun gym(title: String, where: String, key: String, badge: Int) = gen4Boss(world, title, where, key, GEN4_BADGE_FLAG + badge)
    fun league(title: String, key: String): Boss {
        val flag = DP_TRAINER_FLAGS + world.trainer(key)
        return gen4Boss(world, title, "POKéMON LEAGUE", key, flag, doneIf = { p -> p.flag(DP_FLAG_GAME_COMPLETED) || p.flag(flag) })
    }
    return listOf(
        gym("LEADER ROARK", "OREBURGH CITY GYM", "ROARK", 0),
        gym("LEADER GARDENIA", "ETERNA CITY GYM", "GARDENIA", 1),
        gym("LEADER MAYLENE", "VEILSTONE CITY GYM", "MAYLENE", 2),
        gym("LEADER CRASHER WAKE", "PASTORIA CITY GYM", "WAKE", 3),
        gym("LEADER FANTINA", "HEARTHOME CITY GYM", "FANTINA", 4),
        gym("LEADER BYRON", "CANALAVE CITY GYM", "BYRON", 5),
        gym("LEADER CANDICE", "SNOWPOINT CITY GYM", "CANDICE", 6),
        gym("LEADER VOLKNER", "SUNYSHORE CITY GYM", "VOLKNER", 7),
        league("ELITE FOUR AARON", "AARON"),
        league("ELITE FOUR BERTHA", "BERTHA"),
        league("ELITE FOUR FLINT", "FLINT"),
        league("ELITE FOUR LUCIAN", "LUCIAN"),
        gen4Boss(world, "CHAMPION CYNTHIA", "POKéMON LEAGUE", "CYNTHIA", DP_FLAG_GAME_COMPLETED),
    )
}

private fun hm(n: Int, move: String, answer: String, hint: String, areas: List<String>) =
    entry("HM${n.pad(2)} $move", answer, hint, Have.Item(DP_HM01 + n - 1), areas)

private val PAGES_DIAMOND = listOf(
    page(
        "TIPS",
        section(
            "WILD POKéMON",
            entry(
                "Why did the POKéMON in this grass change?",
                "Two of the grass's slots follow the clock: one pair of POKéMON in the morning (4 AM to 10 AM), " +
                    "another by day (until 8 PM) and another at night. HERE shows the list for the time on your " +
                    "DS clock, which is your device's.",
                hint = "Look at the clock.",
            ),
        ),
        section(
            "FIELD MOVES",
            entry(
                "Which badge lets me use each HM outside battle?",
                "ROCK SMASH needs the COAL BADGE (ROARK), CUT the FOREST BADGE (GARDENIA), FLY the COBBLE BADGE (MAYLENE), " +
                    "DEFOG the FEN BADGE (CRASHER WAKE), SURF the RELIC BADGE (FANTINA), STRENGTH the MINE BADGE (BYRON), " +
                    "ROCK CLIMB the ICICLE BADGE (CANDICE) and WATERFALL the BEACON BADGE (VOLKNER).",
                hint = "Each one has its own badge.",
            ),
        ),
    ),
    page(
        "WHERE IS",
        section(
            "HMs",
            hm(1, "CUT", "CYNTHIA hands it to you in ETERNA CITY.", "ETERNA CITY.", listOf("ETERNA CITY")),
            hm(2, "FLY", "It's an item ball inside the GALACTIC WAREHOUSE in VEILSTONE CITY.", "VEILSTONE CITY.", listOf("VEILSTONE CITY")),
            hm(3, "SURF", "The elder gives it to you in the cave in CELESTIC TOWN.", "CELESTIC TOWN.", listOf("CELESTIC TOWN")),
            hm(4, "STRENGTH", "Somebody at the top of the LOST TOWER (5F), on ROUTE 209, gives it to you.", "ROUTE 209.", listOf("ROUTE 209", "LOST TOWER")),
            hm(5, "DEFOG", "Somebody in the GREAT MARSH (area 6) in PASTORIA CITY gives it to you.", "PASTORIA CITY.", listOf("GREAT MARSH", "PASTORIA CITY")),
            hm(6, "ROCK SMASH", "A hiker gives it to you in OREBURGH GATE.", "OREBURGH GATE.", listOf("OREBURGH GATE")),
            hm(7, "WATERFALL", "JASMINE gives it to you in SUNYSHORE CITY.", "SUNYSHORE CITY.", listOf("SUNYSHORE CITY")),
            hm(8, "ROCK CLIMB", "It's an item ball on ROUTE 217, in the snow.", "ROUTE 217.", listOf("ROUTE 217")),
        ),
        section(
            "KEY ITEMS",
            entry("BICYCLE", "The cycle shop's owner in ETERNA CITY gives it to you once you've freed him from the top floor of TEAM GALACTIC's building there.",
                "ETERNA CITY.", Have.Item(DP_BICYCLE), listOf("ETERNA CITY", "CYCLE SHOP")),
            entry("OLD ROD", "A fisherman in the gate between ROUTE 218 and JUBILIFE CITY.", "Near JUBILIFE CITY.",
                Have.Item(DP_OLD_ROD), listOf("ROUTE 218", "JUBILIFE CITY")),
            entry("GOOD ROD", "A fisherman on ROUTE 209.", "ROUTE 209.", Have.Item(DP_GOOD_ROD), listOf("ROUTE 209")),
            entry("SUPER ROD", "A fisherman in the FIGHT AREA, after the LEAGUE.", "The FIGHT AREA.", Have.Item(DP_SUPER_ROD), listOf("FIGHT AREA")),
            entry("VS SEEKER", "PROF. ROWAN's assistant gives it to you on ROUTE 207.", "ROUTE 207.",
                Have.Item(DP_VS_SEEKER), listOf("ROUTE 207")),
            entry("EXPLORER KIT", "The UNDERGROUND MAN gives it to you in his house in ETERNA CITY.", "ETERNA CITY.",
                Have.Item(DP_EXPLORER_KIT), listOf("ETERNA CITY")),
            entry("POKé RADAR", "PROF. ROWAN gives it to you in SANDGEM TOWN once you've seen every POKéMON in the SINNOH DEX.",
                "SANDGEM TOWN.", Have.Item(DP_POKE_RADAR), listOf("SANDGEM TOWN")),
        ),
    ),
    page(
        "STUCK?",
        section(
            "BLOCKED PATHS",
            entry("PSYDUCK block ROUTE 210", "They need the SECRETPOTION, which CYNTHIA gives you at VALOR LAKEFRONT. Talk to them with it in your bag.",
                "A medicine.", Have.Item(DP_SECRETPOTION), listOf("ROUTE 210")),
            entry("Thick fog on ROUTE 210", "Use DEFOG (HM05, from the GREAT MARSH; it needs the FEN BADGE).", "A field move clears it.",
                Have.Item(DP_HM01 + 4), listOf("ROUTE 210")),
            entry("The VALLEY WINDWORKS is locked", "Beat the grunts in FLOAROMA MEADOW: one of them drops the WORKS KEY there.",
                "Somebody has the key.", Have.Item(DP_WORKS_KEY), listOf("VALLEY WINDWORKS", "FLOAROMA MEADOW")),
            entry("A locked door in the GALACTIC WAREHOUSE", "It opens with the STORAGE KEY, which turns up on the ground in VEILSTONE CITY " +
                "later in the story.", "A key in VEILSTONE CITY.", Have.Item(DP_STORAGE_KEY), listOf("VEILSTONE CITY")),
            entry("Locked doors in the GALACTIC HQ", "The GALACTIC KEY is an item ball on the HQ's B2F.", "Look downstairs.",
                Have.Item(DP_GALACTIC_KEY), listOf("VEILSTONE CITY")),
            entry("Rocks in the way", "Small cracked rocks break with ROCK SMASH, big round ones move with STRENGTH, rocky walls are climbed " +
                "with ROCK CLIMB. WHERE IS has each HM.", "A field move."),
        ),
    ),
)

internal val GUIDE_DIAMOND = GameGuide(verified = false, bosses = dpBosses(DIAMOND_WORLD), world = DIAMOND_WORLD, pages = PAGES_DIAMOND)
internal val GUIDE_PEARL = GameGuide(verified = false, bosses = dpBosses(PEARL_WORLD), world = PEARL_WORLD, pages = PAGES_DIAMOND)
