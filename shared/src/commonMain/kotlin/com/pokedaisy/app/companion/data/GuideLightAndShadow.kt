package com.pokedaisy.app.companion.data

/**
 * Pokémon Light and Shadow's guide: HERE's wild Pokémon, read from its ROM (GUIDE_TABLES_LIGHT_AND_SHADOW). No NEXT BOSS or
 * area data yet: its story hasn't been followed, and its maps' scripts haven't been read.
 */
internal val GUIDE_LIGHT_AND_SHADOW = GameGuide(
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
                    "Why don't the types match what I know?",
                    "This game has types of its own and its own chart. The companion reads both from your game, so its " +
                        "matchups are this game's, not the usual ones.",
                ),
                entry(
                    "Why is there no NEXT BOSS page?",
                    "Nobody has followed this game's story for the guide yet, so there's no one boss to show next.",
                ),
            ),
        ),
    ),
)
