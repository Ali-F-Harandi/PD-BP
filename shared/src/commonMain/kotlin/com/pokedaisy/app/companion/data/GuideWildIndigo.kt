package com.pokedaisy.app.companion.data

/**
 * Pokémon Wild Indigo's guide: HERE's wild Pokémon, read from its ROM (GUIDE_TABLES_WILD_INDIGO). No NEXT BOSS or area data yet: its
 * story hasn't been followed, and its maps' scripts haven't been read.
 */
internal val GUIDE_WILD_INDIGO = GameGuide(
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
                    "Why does HERE list so little?",
                    "Most of this game's wild POKéMON walk around where you can see them. HERE only lists the ones that jump " +
                        "out at you.",
                ),
                entry(
                    "Why is there no NEXT BOSS page?",
                    "Nobody has followed this game's story for the guide yet, so there's no one boss to show next.",
                ),
            ),
        ),
    ),
)
