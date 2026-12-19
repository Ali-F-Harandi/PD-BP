package com.pokedaisy.app.companion.data

// Ruby's flags, which the hack's scripts still set: each Zhery leader's script gives its badge with `setflag
// FLAG_BADGE0n_GET` (0x807..0x80E) after its `trainerbattle`, its Elite Four set 0x4DD..0x4E0 as Ruby's do.
private const val FLAG_BADGE01_GET = 0x807
private const val FLAG_SYS_GAME_CLEAR = 0x804
private const val FLAG_DEFEATED_ELITE_4_FIRST = 0x4DD
// The Lauren region's leaders give no badge flag of Ruby's: they count as beaten by their trainer flag.
private const val TRAINER_FLAG_START = 0x500

private fun beaten(trainer: Int) = TRAINER_FLAG_START + trainer

/**
 * The second Light Platinum+ build's NEXT BOSS: its gTrainers' LEADER / ELITE FOUR / CHAMPION classes, in the order of
 * their teams' levels. Each leader's town is the map section whose map's event scripts lead to its `trainerbattle`
 * (scripts/gen_light_platinum_tables.py's notes). The Zhery region first, then the Lauren region after its League.
 */
private val BOSSES_LIGHT_PLATINUM_B = listOf(
    Boss("LEADER JESSICA", "INHORE CITY GYM", FLAG_BADGE01_GET) { 25 },
    Boss("LEADER ESMERALDA", "ESMERALD CITY GYM", FLAG_BADGE01_GET + 1) { 84 },
    Boss("LEADER LUCAS", "YELLOW TOWN GYM", FLAG_BADGE01_GET + 2) { 101 },
    Boss("LEADER THOMAS", "DARDUSK CITY GYM", FLAG_BADGE01_GET + 3) { 187 },
    Boss("LEADER ATLAS", "GROMENT CITY GYM", FLAG_BADGE01_GET + 4) { 186 },
    Boss("LEADER RAYNER", "SERENITY CITY GYM", FLAG_BADGE01_GET + 5) { 221 },
    Boss("LEADER SOPHIA", "SNOWCE CITY GYM", FLAG_BADGE01_GET + 6) { 279 },
    Boss("LEADER WESLEY", "DRAKEBREATH CITY GYM", FLAG_BADGE01_GET + 7) { 341 },
    Boss("ELITE FOUR AISEY", "ZHERY LEAGUE", FLAG_DEFEATED_ELITE_4_FIRST) { 261 },
    Boss("ELITE FOUR TRITON", "ZHERY LEAGUE", FLAG_DEFEATED_ELITE_4_FIRST + 1) { 262 },
    Boss("ELITE FOUR LUCIA", "ZHERY LEAGUE", FLAG_DEFEATED_ELITE_4_FIRST + 2) { 263 },
    Boss("ELITE FOUR ELIZABETH", "ZHERY LEAGUE", FLAG_DEFEATED_ELITE_4_FIRST + 3) { 264 },
    Boss("CHAMPION KAORI", "ZHERY LEAGUE", FLAG_SYS_GAME_CLEAR) { 335 },
    Boss("LEADER ROCHELLE", "ROCAVELY CITY GYM", beaten(374)) { 374 },
    Boss("LEADER REBECCA", "SKYNER CITY GYM", beaten(383)) { 383 },
    Boss("LEADER LUCY", "KOSAKA CITY GYM", beaten(407)) { 407 },
    Boss("LEADER LUKE", "FLAMERNY CITY GYM", beaten(445)) { 445 },
    Boss("LEADER AIZEN", "MERYDIAN CITY GYM", beaten(448)) { 448 },
    Boss("LEADER SOKA", "RICYAN CITY GYM", beaten(447)) { 447 },
    Boss("LEADER KILUA", "NOORMEAK CITY GYM", beaten(474)) { 474 },
    Boss("LEADER STELLA", "IRONNEM CITY GYM", beaten(491)) { 491 },
    Boss("ELITE FOUR ROBIN", "LAUREN LEAGUE", beaten(509)) { 509 },
    Boss("ELITE FOUR WEISS", "LAUREN LEAGUE", beaten(510)) { 510 },
    Boss("ELITE FOUR HONEY", "LAUREN LEAGUE", beaten(511)) { 511 },
    Boss("ELITE FOUR RAYNE", "LAUREN LEAGUE", beaten(512)) { 512 },
    Boss("CHAMPION BLAKE", "LAUREN LEAGUE", beaten(513)) { 513 },
)

/** The second Light Platinum+ build's guide: HERE (its wild Pokémon) and NEXT BOSS, read from its ROM. No area data. */
internal val GUIDE_LIGHT_PLATINUM_B = GameGuide(
    verified = false,
    bosses = BOSSES_LIGHT_PLATINUM_B,
    pages = listOf(
        page(
            "TIPS",
            section(
                "THIS GUIDE",
                entry(
                    "Where does this guide come from?",
                    "HERE lists the wild POKéMON of the place you're in, and NEXT BOSS the next gym leader or League " +
                        "trainer you haven't beaten, with their team, both read from the game itself.",
                ),
            ),
        ),
    ),
)
