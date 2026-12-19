package com.pokedaisy.app.companion.data

/**
 * Pokémon Modern Emerald's guide (resetes12/pokeemerald at Release3.6, the release's source). Its bosses are retail
 * Emerald's trainers and flags ([BOSSES_EMERALD]: every gym leader, the ELITE FOUR and WALLACE keep their ids), but its
 * story hands out other things, so WHERE IS is generated from its own area data ([generatedWhereIs],
 * GuideAreasModernEmeraldGen.kt). HERE's wild POKéMON follow the save's ENCOUNTERS option and the clock
 * ([GUIDE_TABLES_MODERN_EMERALD]'s [WildSetVar]). Boss levels are the NORMAL difficulty's: battle_setup.c's GetScaledLevel
 * takes 1 to 10 off on EASY and adds as much on HARD, by badges.
 */
internal val GUIDE_MODERN_EMERALD = GameGuide(
    // From its source; nobody has walked through it in-game yet.
    verified = false,
    bosses = BOSSES_EMERALD,
    pages = listOf(
        page(
            "TIPS",
            section(
                "WILD POKéMON",
                entry(
                    "Which wild POKéMON does HERE show?",
                    "The ones your game picks now. With ENCOUNTERS on ORIG it's the original game's list; on NEW many places " +
                        "have a day list and a night list (night from 20:00 to 5:59), and HERE shows tonight's or today's. " +
                        "On POST you get the original list until the HALL OF FAME, then the new ones.",
                ),
            ),
            section(
                "BATTLES",
                entry(
                    "Why are the boss levels a little different?",
                    "NEXT BOSS shows the NORMAL difficulty's teams. On EASY the game takes a few levels off every trainer's " +
                        "POKéMON, and on HARD it adds a few (more as you earn badges, the most once you're the champion).",
                    hint = "It depends on your difficulty.",
                ),
            ),
        ),
    ),
)
