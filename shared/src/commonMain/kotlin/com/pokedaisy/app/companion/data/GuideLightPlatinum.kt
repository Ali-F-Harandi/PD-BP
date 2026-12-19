package com.pokedaisy.app.companion.data

/**
 * Pokémon Light Platinum+'s guide: HERE's wild Pokémon, read from its ROM (GUIDE_TABLES_LIGHT_PLATINUM). No NEXT BOSS or
 * area data yet: its gym leaders and their badges' flags haven't been traced, and its maps' scripts haven't been read.
 */
internal val GUIDE_LIGHT_PLATINUM = GameGuide(
    verified = false,
    pages = listOf(
        page(
            "TIPS",
            section(
                "THIS GUIDE",
                entry(
                    "Where does this guide come from?",
                    "HERE lists the wild POKéMON of the place you're in, read from the game itself.",
                ),
                entry(
                    "Why is there no NEXT BOSS page?",
                    "This game's gyms and story are its own, and they haven't been mapped yet, so there's no boss to " +
                        "show next yet.",
                ),
            ),
        ),
    ),
)
