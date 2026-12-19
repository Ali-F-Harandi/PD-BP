package com.pokedaisy.app.companion.data

/** What kind of game a ROM is, for the library's tag when it has no cover art: its platform, or a hack. */
enum class RomCategory(val label: String) { GB("GB"), GBC("GBC"), GBA("GBA"), NDS("NDS"), N3DS("3DS"), WII("WII"), HACK("HACK") }

/**
 * The library's quick views (the pills over the games, [com.pokedaisy.app.Prefs.libraryView]). [id] is what Prefs keeps (stable, never
 * renamed); [platform]: the console a platform view shows ([com.pokedaisy.app.GameTitles.platform], so a hack shows under its base game's
 * too); [category]: the kind a view shows ([com.pokedaisy.app.GameTitles.category]: HACKS); [randomized]: randomized copies
 * ([com.pokedaisy.app.GameTitles.isRandomized]: the library's RANDOMIZE's, a randomizer's).
 */
enum class LibraryView(
    val id: Int, val label: String, val platform: RomCategory? = null, val category: RomCategory? = null, val randomized: Boolean = false,
) {
    ALL(0, "ALL"),
    FAVORITES(1, "FAVORITES"),
    RECENT(2, "RECENT"),
    GB(3, "GB", platform = RomCategory.GB),
    GBC(4, "GBC", platform = RomCategory.GBC),
    GBA(5, "GBA", platform = RomCategory.GBA),
    DS(6, "DS", platform = RomCategory.NDS),
    N3DS(8, "3DS", platform = RomCategory.N3DS),
    WII(9, "WII", platform = RomCategory.WII),
    HACKS(7, "HACKS", category = RomCategory.HACK),
    RANDOMIZED(10, "RANDOM", randomized = true);

    /** A view of some games by what they are (a console, the hacks, randomized copies): shown only while the library has one. */
    val byKind get() = platform != null || category != null || randomized

    companion object {
        fun of(id: Int) = entries.firstOrNull { it.id == id } ?: ALL
    }
}
