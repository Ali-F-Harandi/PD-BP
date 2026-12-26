package com.pokedaisy.app.companion.data

/**
 * Pokémon Fire of Sky's guide: HERE's wild Pokémon, read from its ROM (GUIDE_TABLES_FIRE_OF_SKY). No NEXT BOSS or area data yet: its
 * story hasn't been followed, and its maps' scripts haven't been read.
 */
internal val GUIDE_FIRE_OF_SKY = GameGuide(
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
                    "Why does a move say SHADOW?",
                    "This game has a type of its own by that name. The companion reads it and its matchups from your game.",
                ),
                entry(
                    "Why is there no NEXT BOSS page?",
                    "Nobody has followed this game's story for the guide yet, so there's no one boss to show next.",
                ),
            ),
        ),
    ),
)
