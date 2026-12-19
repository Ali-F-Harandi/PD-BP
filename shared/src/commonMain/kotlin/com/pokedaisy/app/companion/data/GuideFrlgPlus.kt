package com.pokedaisy.app.companion.data

/**
 * Pokémon FireRed & LeafGreen+'s guide: NEXT BOSS over FireRed's gym and League trainers (its ids and badge flags are
 * FireRed's), their teams and HERE's wild Pokémon read from its own ROM (GUIDE_TABLES_FRLG_PLUS). No area data: its maps
 * moved items and added places.
 */
internal val GUIDE_FRLG_PLUS = GameGuide(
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
                entry(
                    "Why are a boss's levels different in my game?",
                    "The game's difficulty key moves trainers' levels up or down, and Challenge Mode adds a POKéMON to " +
                        "important trainers. NEXT BOSS shows the teams as the game stores them.",
                ),
            ),
        ),
    ),
)
