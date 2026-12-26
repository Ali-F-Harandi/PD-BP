package com.pokedaisy.app.companion.data

/**
 * Pokémon RiverTeal's guide: NEXT BOSS + HERE (GUIDE_TABLES_RIVERTEAL), no area data. It keeps retail Emerald's
 * trainer slots and gym scripts: the leaders are trainers 265..272 (retail's names, its own teams), each one's
 * Defeated script sets retail's badge flag (0x867..0x86E, read from the scripts' setflag bytes), the gyms sit in
 * retail's gym maps under RiverTeal's town names (each map header's section); its Elite Four (YANNY, MOANA, EVA,
 * JULIEN) are 261..264 in retail's League rooms and flags, the champion GENESIS is 335.
 */
private const val FLAG_BADGE01_GET = 0x867
private const val FLAG_SYS_GAME_CLEAR = 0x864
private const val FLAG_DEFEATED_ELITE_4_SIDNEY = 0x4FB

private val BOSSES_RIVERTEAL = listOf(
    Boss("LEADER ROXANNE", "VALLEYSTONE CITY GYM", FLAG_BADGE01_GET) { 265 },
    Boss("LEADER BRAWLY", "AMPRIDGE CITY GYM", FLAG_BADGE01_GET + 1) { 266 },
    Boss("LEADER WATTSON", "TRAYSHO CITY GYM", FLAG_BADGE01_GET + 2) { 267 },
    Boss("LEADER FLANNERY", "SAHERA CITY GYM", FLAG_BADGE01_GET + 3) { 268 },
    Boss("LEADER NORMAN", "HEMLOCK HILL CITY GYM", FLAG_BADGE01_GET + 4) { 269 },
    Boss("LEADER WINONA", "GRINDEL CITY GYM", FLAG_BADGE01_GET + 5) { 270 },
    Boss("LEADERS TATE AND LIZA", "COLORI CITY GYM", FLAG_BADGE01_GET + 6) { 271 },
    Boss("LEADER JUAN", "LODELA CITY GYM", FLAG_BADGE01_GET + 7) { 272 },
    Boss("ELITE FOUR YANNY", "POKéMON LEAGUE", FLAG_DEFEATED_ELITE_4_SIDNEY) { 261 },
    Boss("ELITE FOUR MOANA", "POKéMON LEAGUE", FLAG_DEFEATED_ELITE_4_SIDNEY + 1) { 262 },
    Boss("ELITE FOUR EVA", "POKéMON LEAGUE", FLAG_DEFEATED_ELITE_4_SIDNEY + 2) { 263 },
    Boss("ELITE FOUR JULIEN", "POKéMON LEAGUE", FLAG_DEFEATED_ELITE_4_SIDNEY + 3) { 264 },
    Boss("CHAMPION GENESIS", "POKéMON LEAGUE", FLAG_SYS_GAME_CLEAR) { 335 },
)

internal val GUIDE_RIVERTEAL = GameGuide(
    verified = false,
    bosses = BOSSES_RIVERTEAL,
    pages = emptyList(),
)
