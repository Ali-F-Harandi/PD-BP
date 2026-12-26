package com.pokedaisy.app.companion.data

/**
 * Pokémon FireRed Reignited's guide: NEXT BOSS over FireRed's gym and League trainers (its trainer ids, badge flags and
 * League rematch flag are FireRed's), their teams and HERE's wild Pokémon read from its own ROM
 * (GUIDE_TABLES_FIRERED_REIGNITED). No area data: its maps moved items and added places.
 */
internal val GUIDE_FIRERED_REIGNITED = GameGuide(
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
                        "lists the wild POKéMON of the place you're in, also read from the game.",
                ),
            ),
        ),
    ),
)
