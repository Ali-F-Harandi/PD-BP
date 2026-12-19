package com.pokedaisy.app.companion.data

/**
 * Gold's and Silver's guide (USA / Europe): HERE and NEXT BOSS from GuideGoldSilverGen.kt, which `scripts/gen_crystal_guide.py
 * gold` reads out of pret/pokegold's two builds (byte-identical to the carts). The two share their bosses, gifts and items
 * and keep their own wild Pokémon, read the way Crystal's are ([CrystalEngineWorld]); the save's side is Crystal's
 * ([readCrystalProgress]) at Gold / Silver's addresses.
 *
 * NEXT BOSS follows the scripts as Crystal's does: each leader's `setevent EVENT_BEAT_*` after the battle, the Elite Four's
 * rooms also done once the League is won (EVENT_BEAT_ELITE_FOUR), RED gone from MT. SILVER once beaten.
 */

internal val GOLD_SILVER_GUIDE_RAM = CrystalGuideRam(GS_EVENT_FLAGS, GS_EVENT_FLAG_BYTES, GS_TIME_OF_DAY, GS_BADGES, GS_TRADE_FLAGS, GS_TRADE_FLAG_BYTES)

object GoldWorld : CrystalEngineWorld(GS_GOLD_WILD_RAW, GS_BOSSES_RAW, GS_GRASS_ODDS, GS_WATER_ODDS, randomized = "Gold")
object SilverWorld : CrystalEngineWorld(GS_SILVER_WILD_RAW, GS_BOSSES_RAW, GS_GRASS_ODDS, GS_WATER_ODDS, randomized = "Silver")

private fun gsLeague(own: Int): (SaveProgress) -> Boolean = { p -> p.flag(GS_EVENT_BEAT_ELITE_FOUR) || p.flag(own) }

/** The bosses' teams are the same in both versions: [GoldWorld]'s key stands for both. */
private fun gsBoss(title: String, where: String, done: Int, key: String, doneIf: ((SaveProgress) -> Boolean)? = null) =
    Boss(title, where, done, doneIf = doneIf) { GoldWorld.trainer(key) }

private val BOSSES_GOLD_SILVER = listOf(
    gsBoss("LEADER FALKNER", "VIOLET CITY GYM", GS_EVENT_BEAT_FALKNER, "FALKNER"),
    gsBoss("LEADER BUGSY", "AZALEA TOWN GYM", GS_EVENT_BEAT_BUGSY, "BUGSY"),
    gsBoss("LEADER WHITNEY", "GOLDENROD CITY GYM", GS_EVENT_BEAT_WHITNEY, "WHITNEY"),
    gsBoss("LEADER MORTY", "ECRUTEAK CITY GYM", GS_EVENT_BEAT_MORTY, "MORTY"),
    gsBoss("LEADER CHUCK", "CIANWOOD CITY GYM", GS_EVENT_BEAT_CHUCK, "CHUCK"),
    gsBoss("LEADER JASMINE", "OLIVINE CITY GYM", GS_EVENT_BEAT_JASMINE, "JASMINE"),
    gsBoss("LEADER PRYCE", "MAHOGANY TOWN GYM", GS_EVENT_BEAT_PRYCE, "PRYCE"),
    gsBoss("LEADER CLAIR", "BLACKTHORN CITY GYM", GS_EVENT_BEAT_CLAIR, "CLAIR"),
    gsBoss("ELITE FOUR WILL", "POKéMON LEAGUE", 0, "WILL", gsLeague(GS_EVENT_BEAT_ELITE_4_WILL)),
    gsBoss("ELITE FOUR KOGA", "POKéMON LEAGUE", 0, "KOGA", gsLeague(GS_EVENT_BEAT_ELITE_4_KOGA)),
    gsBoss("ELITE FOUR BRUNO", "POKéMON LEAGUE", 0, "BRUNO", gsLeague(GS_EVENT_BEAT_ELITE_4_BRUNO)),
    gsBoss("ELITE FOUR KAREN", "POKéMON LEAGUE", 0, "KAREN", gsLeague(GS_EVENT_BEAT_ELITE_4_KAREN)),
    gsBoss("CHAMPION LANCE", "POKéMON LEAGUE", GS_EVENT_BEAT_ELITE_FOUR, "LANCE"),
    gsBoss("LEADER BROCK", "PEWTER CITY GYM", GS_EVENT_BEAT_BROCK, "BROCK"),
    gsBoss("LEADER MISTY", "CERULEAN CITY GYM", GS_EVENT_BEAT_MISTY, "MISTY"),
    gsBoss("LEADER LT. SURGE", "VERMILION CITY GYM", GS_EVENT_BEAT_LTSURGE, "LT_SURGE"),
    gsBoss("LEADER ERIKA", "CELADON CITY GYM", GS_EVENT_BEAT_ERIKA, "ERIKA"),
    gsBoss("LEADER JANINE", "FUCHSIA CITY GYM", GS_EVENT_BEAT_JANINE, "JANINE"),
    gsBoss("LEADER SABRINA", "SAFFRON CITY GYM", GS_EVENT_BEAT_SABRINA, "SABRINA"),
    gsBoss("LEADER BLAINE", "SEAFOAM ISLANDS GYM", GS_EVENT_BEAT_BLAINE, "BLAINE"),
    gsBoss("LEADER BLUE", "VIRIDIAN CITY GYM", GS_EVENT_BEAT_BLUE, "BLUE"),
    // As in Crystal: no flag of his own, hidden until the Hall of Fame shows him, gone (EVENT_RED_IN_MT_SILVER) once beaten.
    gsBoss("RED", "MT. SILVER", 0, "RED") { p -> p.flag(GS_EVENT_BEAT_ELITE_FOUR) && p.flag(GS_EVENT_RED_IN_MT_SILVER) },
)

internal val GUIDE_GOLD = GameGuide(verified = false, bosses = BOSSES_GOLD_SILVER, world = GoldWorld, pages = listOf(CRYSTAL_TIPS))
internal val GUIDE_SILVER = GameGuide(verified = false, bosses = BOSSES_GOLD_SILVER, world = SilverWorld, pages = listOf(CRYSTAL_TIPS))
