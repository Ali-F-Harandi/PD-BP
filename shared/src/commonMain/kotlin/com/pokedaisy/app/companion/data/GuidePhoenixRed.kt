package com.pokedaisy.app.companion.data

/**
 * Pokémon Phoenix Red's guide: NEXT BOSS over FireRed's gym and League trainers (its badge scripts battle FireRed's
 * leaders 414..420 and GIOVANNI 350 with FireRed's flags, gen_guide_areas_rom.py --bosses), their teams and HERE's wild
 * Pokémon read from its own ROM (GUIDE_TABLES_PHOENIX_RED); WHERE IS and HERE's items and people from its own maps
 * (GuideAreasPhoenixRedGen.kt). FireRed's hand-written pages aren't used: its items and gifts moved.
 */
internal val GUIDE_PHOENIX_RED = GameGuide(
    verified = false,
    bosses = BOSSES_FIRERED,
    pages = listOf(
        page(
            "TIPS",
            section(
                "THIS GUIDE",
                entry(
                    "Where does this guide come from?",
                    "NEXT BOSS follows the game's gym and League trainers and reads their teams from the game itself. HERE " +
                        "lists the wild POKéMON, items and people of the place you're in, also read from the game.",
                ),
            ),
            section(
                "BATTLES",
                entry(
                    "Physical or special?",
                    "Each move decides it for itself in this game, not its type, as in the later games.",
                ),
                entry(
                    "Is there a FAIRY type?",
                    "Yes. FAIRY moves hit DRAGON, DARK and FIGHTING hard, and DRAGON moves don't touch FAIRY at all; " +
                        "POISON and STEEL moves hit it hard.",
                ),
            ),
        ),
    ),
)
