package com.pokedaisy.app.companion.data

import androidx.compose.runtime.Immutable
import com.pokedaisy.app.companion.i18n.GameNamesZh
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

val typeNames = mapOf(
    0 to "Normal", 1 to "Fighting", 2 to "Flying", 3 to "Poison", 4 to "Ground",
    5 to "Rock", 6 to "Bug", 7 to "Ghost", 8 to "Steel", 9 to "???",
    10 to "Fire", 11 to "Water", 12 to "Grass", 13 to "Electric", 14 to "Psychic",
    15 to "Ice", 16 to "Dragon", 17 to "Dark",
)

fun typeName(t: Int): String {
    if (t == TYPE_NONE) return ""
    return activeTypeNames[t] ?: "Type#$t"
}

/** One attacking type vs one defending type, as a percentage (100 = 1x). */
fun singleTypeMultiplierPct(atkType: Int, defType: Int): Int {
    return activeTypeEffectiveness[atkType * 100 + defType] ?: 100
}

/**
 * A defender's distinct types, in order: [defType1] always (TYPE_NONE included, as before), then [defType2] and
 * [defType3] where set and not a repeat. Too Many Types 2 gives species a third type (gSpeciesInfo.types[3], unused
 * slots repeating the first), so most games pass TYPE_NONE for [defType3].
 */
internal fun defendingTypes(defType1: Int, defType2: Int, defType3: Int = TYPE_NONE): List<Int> {
    val out = ArrayList<Int>(3)
    out.add(defType1)
    if (defType2 != TYPE_NONE && defType2 !in out) out.add(defType2)
    if (defType3 != TYPE_NONE && defType3 !in out) out.add(defType3)
    return out
}

/** Whether [defs] hold the running game's REVERSE type ([activeReverseType]), so every matchup against them turns around. */
internal fun reversed(defs: List<Int>): Boolean = activeReverseType.let { it != TYPE_NONE && it in defs }

/** One single-type matchup against a REVERSE defender, as Too Many Types 2 takes it: 2x -> ½x, ½x or 0x -> 2x, else 1x. */
internal fun reversedPct(pct: Int): Int = when (pct) {
    200 -> 50
    50, 0 -> 200
    else -> 100
}

/**
 * Combined effectiveness of an attacking type against a (possibly dual- or, in Too Many Types 2, triple-typed) defender:
 * each defending type's matchup multiplied, turned around first against a REVERSE-type defender ([reversedPct]).
 */
fun typeMultiplierPct(atkType: Int, defType1: Int, defType2: Int, defType3: Int = TYPE_NONE): Int =
    typeMultiplierPct(activeTypeEffectiveness, activeReverseType, atkType, defType1, defType2, defType3)

/** [typeMultiplierPct] by a [chart] of the caller's ([TypeTable]), [rev] its REVERSE type or TYPE_NONE. */
internal fun typeMultiplierPct(chart: Map<Int, Int>, rev: Int, atkType: Int, defType1: Int, defType2: Int, defType3: Int = TYPE_NONE): Int {
    val has2 = defType2 != TYPE_NONE && defType2 != defType1
    val has3 = defType3 != TYPE_NONE && defType3 != defType1 && defType3 != defType2
    val reverse = rev != TYPE_NONE && (defType1 == rev || (has2 && defType2 == rev) || (has3 && defType3 == rev))
    val s1 = chart.against(atkType, defType1)
    var pct = if (reverse) reversedPct(s1) else s1
    if (has2) {
        val s2 = chart.against(atkType, defType2)
        pct = pct * (if (reverse) reversedPct(s2) else s2) / 100
    }
    if (has3) {
        val s3 = chart.against(atkType, defType3)
        pct = pct * (if (reverse) reversedPct(s3) else s3) / 100
    }
    return pct
}

private fun Map<Int, Int>.against(atkType: Int, defType: Int): Int = this[atkType * 100 + defType] ?: 100

private val MOVE_KEY_LATIN = CharArray(0x250) { code ->
    val c = code.toChar()
    val idx = ACCENTED.indexOf(c)
    val un = if (idx < 0) c else UNACCENTED[idx]
    val up = un.uppercaseChar()
    if (up in 'A'..'Z') up else '\u0000'
}
private val moveKeyCache = LockedLru<String, String>(1024)

/** A move's name with its case, accents and punctuation gone, for [moveMultiplierPct]'s lists. */
internal fun moveKey(name: String): String {
    var allUpperAscii = true
    for (i in 0 until name.length) {
        if (name[i] !in 'A'..'Z') {
            allUpperAscii = false
            break
        }
    }
    if (allUpperAscii) return name
    moveKeyCache[name]?.let { return it }
    val sb = StringBuilder(name.length)
    for (i in 0 until name.length) {
        val c = name[i]
        when {
            c in 'A'..'Z' -> sb.append(c)
            c in 'a'..'z' -> sb.append((c.code - 32).toChar())
            c.code < 128 -> {}
            c == 'ß' -> sb.append("SS")
            c == 'ŉ' -> sb.append('N')
            c.code < 0x250 -> {
                val mapped = MOVE_KEY_LATIN[c.code]
                if (mapped != '\u0000') sb.append(mapped)
            }
            else -> {
                val up = c.uppercase()
                for (j in 0 until up.length) {
                    val uc = up[j]
                    if (uc in 'A'..'Z') sb.append(uc)
                }
            }
        }
    }
    return sb.toString().also { moveKeyCache[name] = it }
}

/** The Latin letters (U+00C0..U+024F) that are a plain letter plus accents, and that letter: what Unicode's NFD
 * decomposition keeps of them once the accents are dropped. */
private const val ACCENTED = "ÀÁÂÃÄÅÇÈÉÊËÌÍÎÏÑÒÓÔÕÖÙÚÛÜÝàáâãäåçèéêëìíîïñòóôõöùúûüýÿĀāĂăĄąĆćĈĉĊċČčĎďĒēĔĕĖėĘęĚěĜĝĞğĠġĢģĤĥĨĩĪīĬĭĮįİĴĵĶķĹĺĻļĽľŃńŅņŇňŌōŎŏŐőŔŕŖŗŘřŚśŜŝŞşŠšŢţŤťŨũŪūŬŭŮůŰűŲųŴŵŶŷŸŹźŻżŽžƠơƯưǍǎǏǐǑǒǓǔǕǖǗǘǙǚǛǜǞǟǠǡǦǧǨǩǪǫǬǭǰǴǵǸǹǺǻȀȁȂȃȄȅȆȇȈȉȊȋȌȍȎȏȐȑȒȓȔȕȖȗȘșȚțȞȟȦȧȨȩȪȫȬȭȮȯȰȱȲȳ"
private const val UNACCENTED = "AAAAAACEEEEIIIINOOOOOUUUUYaaaaaaceeeeiiiinooooouuuuyyAaAaAaCcCcCcCcDdEeEeEeEeEeGgGgGgGgHhIiIiIiIiIJjKkLlLlLlNnNnNnOoOoOoRrRrRrSsSsSsSsTtTtUuUuUuUuUuUuWwYyYZzZzZzOoUuAaIiOoUuUuUuUuUuAaAaGgKkOoOojGgNnAaAaAaEeEeIiIiOoOoRrRrUuUuSsTtHhAaEeOoOoOoOoYy"

// As the games spell them: Unbound FR cuts its name short, Team Rocket Edition 2026's ROM has "Lioflización".
private val FREEZE_DRY = setOf("FREEZEDRY", "LYOPHILISAT", "LYOPHILISATION", "LIOFILIZACION", "LIOFLIZACION", "GEFRIERTROCKNER")
private val FLYING_PRESS = setOf("FLYINGPRESS", "PLANCHAVOLADORA", "PLVOLADORA")
private val THOUSAND_ARROWS = setOf("THOUSANDARROWS", "MILFLECHAS", "TAUSENDPFEILE")
// Revelation Dance in the hacks' spellings: English, Spanish (Team Rocket Edition 3's cut "DANZA DESP.", Quetzal's two),
// French Unbound's.
private val REVELATION_DANCE = setOf("REVELATIONDANCE", "DANZADESP", "DANZADESPERTAR", "DANZAREVELACION", "DANSEEVEIL")

/**
 * The type [moveName] hits with when a Pokémon of [userTypes] uses it. Revelation Dance takes the user's first type
 * (the next one where the first is unset), as the engines that have it do in battle: Too Many Types 2 lists it as
 * DANCE, but a Water / Psychic user's hits as Water. Every other move keeps its own [moveType].
 */
fun moveTypeFor(moveName: String, moveType: Int, userTypes: List<Int>): Int =
    if (moveKey(moveName) !in REVELATION_DANCE) moveType
    else userTypes.firstOrNull { it != TYPE_NONE && it in activeTypeNames } ?: moveType

private fun typeIdIgnoringCase(name: String): Int =
    activeTypeNames.entries.firstOrNull { it.value.equals(name, ignoreCase = true) }?.key ?: TYPE_NONE

/**
 * [typeMultiplierPct] for a move, with the moves whose hit the type chart can't tell (a player's report: Freeze-Dry read RESISTED on
 * a Water foe in Seaglass): Freeze-Dry is 2x against Water whatever Ice does there, Flying Press counts as Fighting and
 * Flying at once, Thousand Arrows is 1x against anything Flying. They only exist in the hacks; by name, because every hack
 * numbers its moves its own way.
 */
fun moveMultiplierPct(moveName: String, atkType: Int, defType1: Int, defType2: Int, defType3: Int = TYPE_NONE): Int {
    val key = moveKey(moveName)
    return when (key) {
        in FREEZE_DRY -> {
            val water = typeIdIgnoringCase("Water")
            val defs = defendingTypes(defType1, defType2, defType3)
            val reverse = reversed(defs)
            fun vs(def: Int): Int {
                if (water != TYPE_NONE && def == water) return 200
                val single = singleTypeMultiplierPct(atkType, def)
                return if (reverse) reversedPct(single) else single
            }
            defs.fold(100) { pct, def -> pct * vs(def) / 100 }
        }
        in FLYING_PRESS -> {
            val fighting = typeIdIgnoringCase("Fighting")
            val flying = typeIdIgnoringCase("Flying")
            if (fighting == TYPE_NONE || flying == TYPE_NONE) typeMultiplierPct(atkType, defType1, defType2, defType3)
            else typeMultiplierPct(fighting, defType1, defType2, defType3) *
                typeMultiplierPct(flying, defType1, defType2, defType3) / 100
        }
        in THOUSAND_ARROWS -> {
            val flying = typeIdIgnoringCase("Flying")
            if (flying != TYPE_NONE && flying in defendingTypes(defType1, defType2, defType3)) 100
            else typeMultiplierPct(atkType, defType1, defType2, defType3)
        }
        else -> typeMultiplierPct(atkType, defType1, defType2, defType3)
    }
}

/** [typeName]'s inverse: the running game's type id for a displayed name, or TYPE_NONE. */
fun typeIdOf(name: String): Int = firstTypeIdByName()[name] ?: TYPE_NONE

fun monTypes(type1: Int, type2: Int, type3: Int = TYPE_NONE): List<String> {
    val names = mutableListOf(typeName(type1))
    if (type2 != TYPE_NONE && type2 != type1) names.add(typeName(type2))
    if (type3 != TYPE_NONE && type3 != type1 && type3 != type2) names.add(typeName(type3))
    return names
}

@Immutable
data class TypeMatchup(val type: String, val label: String, val pct: Int)

data class TypeMatchups(
    val weaknesses: List<TypeMatchup>,
    val resistances: List<TypeMatchup>,
    val immunities: List<TypeMatchup>,
)

private val typeCacheLock = SynchronizedObject()
@Volatile
private var typeIdByNameCache: Pair<Map<Int, String>, Map<String, Int>>? = null
private var firstTypeIdCache: Pair<Map<Int, String>, Map<String, Int>>? = null
private var matchupChartNames: Map<Int, String>? = null
private var matchupChartEff: Map<Int, Int>? = null
private var matchupChartReverse: Int = TYPE_NONE
private var matchupSortedKeys: IntArray? = null
private val matchupCache = HashMap<Long, TypeMatchups>(128)

/** Buckets every real attacking type into weaknesses (>1x), resistances (<1x but >0), immunities (0x). */
fun typeMatchups(defType1: Int, defType2: Int, defType3: Int = TYPE_NONE): TypeMatchups {
    val names = activeTypeNames
    val eff = activeTypeEffectiveness
    val rev = activeReverseType
    val key = ((defType1.toLong() and 0xFFFFFL) shl 40) or
        ((defType2.toLong() and 0xFFFFFL) shl 20) or
        (defType3.toLong() and 0xFFFFFL)
    val sortedKeys: IntArray = synchronized(typeCacheLock) {
        if (matchupChartNames !== names || matchupChartEff !== eff || matchupChartReverse != rev) {
            matchupCache.clear()
            matchupChartNames = names
            matchupChartEff = eff
            matchupChartReverse = rev
            val ks = names.keys.sorted()
            IntArray(ks.size) { ks[it] }.also { matchupSortedKeys = it }
        } else {
            matchupCache[key]?.let { return it }
            matchupSortedKeys!!
        }
    }
    val weaknesses = mutableListOf<TypeMatchup>()
    val resistances = mutableListOf<TypeMatchup>()
    val immunities = mutableListOf<TypeMatchup>()
    val named = HashSet<String>()
    for (atk in sortedKeys) {
        val atkName = names[atk]
        // TYPE_MYSTERY - no real move uses it. Matched by name, not id 9:
        // expansion-numbered hacks put Steel at 9 (Too Many Types 2).
        if (atkName == "???") continue
        // A second type under a name already listed (PureRGB's BONEMERANG, which it calls GROUND): its one move is
        // shown as it is, the list keeps the real type.
        if (!named.add(atkName.orEmpty())) continue
        val pct = typeMultiplierPct(atk, defType1, defType2, defType3)
        val m = TypeMatchup(atkName ?: "Type#$atk", formatMultiplier(pct), pct)
        when {
            pct == 100 -> {} // normal effectiveness, not worth listing
            pct == 0 -> immunities.add(m)
            pct > 100 -> weaknesses.add(m)
            else -> resistances.add(m)
        }
    }
    val result = TypeMatchups(weaknesses, resistances, immunities)
    synchronized(typeCacheLock) {
        if (matchupChartNames === names && matchupChartEff === eff && matchupChartReverse == rev && matchupCache.size < 4096) {
            matchupCache[key] = result
        }
    }
    return result
}

/** Name -> id for the active game's type table (cached per table instance). A name two types share (PureRed /
 * PureBlue's two GROUNDs) gives the last id, as SUGGESTIONS always read it; [typeIdOf] takes the first. */
fun activeTypeIdByName(): Map<String, Int> {
    val names = activeTypeNames
    typeIdByNameCache?.let { (src, m) -> if (src === names) return m }
    return synchronized(typeCacheLock) {
        typeIdByNameCache?.let { (src, m) -> if (src === names) return m }
        val m = HashMap<String, Int>(names.size * 2)
        for ((id, name) in names) m[name] = id
        typeIdByNameCache = names to m
        m
    }
}

/** [activeTypeIdByName] with the first id for a shared name: [typeIdOf]'s rule. */
private fun firstTypeIdByName(): Map<String, Int> {
    val names = activeTypeNames
    firstTypeIdCache?.let { (src, m) -> if (src === names) return m }
    return synchronized(typeCacheLock) {
        firstTypeIdCache?.let { (src, m) -> if (src === names) return m }
        val m = HashMap<String, Int>(names.size * 2)
        for ((id, name) in names) if (name !in m) m[name] = id
        firstTypeIdCache = names to m
        m
    }
}

/** [pct] / 100 to two significant digits, as `%.2g` printed it (1.5, 3.0, 0.13, 16). */
private fun twoDigits(pct: Int): String = when {
    pct >= 1000 -> ((pct + 50) / 100).toString()
    pct >= 100 -> ((pct + 5) / 10).let { if (it >= 100) "10" else "${it / 10}.${it % 10}" }
    pct >= 10 -> "0.${pct.pad(2)}"
    else -> "0.0${pct}0"
}

fun formatMultiplier(pct: Int): String = when (pct) {
    0 -> "0x"
    25 -> "¼x" // ¼x
    50 -> "½x" // ½x
    100 -> "1x"
    200 -> "2x"
    400 -> "4x"
    else -> twoDigits(pct) + "x"
}

private const val STATUS1_SLEEP_MASK = 0x7L
private const val STATUS1_POISON = 1L shl 3
private const val STATUS1_BURN = 1L shl 4
private const val STATUS1_FREEZE = 1L shl 5
private const val STATUS1_PARALYSIS = 1L shl 6
private const val STATUS1_TOXIC_POISON = 1L shl 7

/** Mirrors STATUS1_* bit layout in build/pokefirered/include/constants/battle.h. */
fun statusLabel(status: Long): String = when {
    status and STATUS1_SLEEP_MASK != 0L -> "SLP"
    status and STATUS1_FREEZE != 0L -> "FRZ"
    status and STATUS1_BURN != 0L -> "BRN"
    status and STATUS1_PARALYSIS != 0L -> "PAR"
    status and STATUS1_TOXIC_POISON != 0L -> "TOX"
    status and STATUS1_POISON != 0L -> "PSN"
    else -> ""
}

/** [ownSpeciesNames] for items (the shared UI's OwnItemNames sets it): a 3DS game's ids mean other items in the GBA tables
 * (its Oran Berry, 155, read QUALOT BERRY on the summary: Discord, Omega Ruby on 1.7.2 beta 3). */
@kotlin.concurrent.Volatile var ownItemName: ((Int) -> String?)? = null

/** A running game's own species names by National Dex number, for a game the shared tables don't cover (a 3DS cart:
 * the session sets it from the cart's text while its game runs, and takes it away after); null = [activeSpeciesNames]. */
@Volatile var ownSpeciesNames: ((Int) -> String?)? = null

/** [id] has a name in the running game's tables ([ownSpeciesNames] first): a species the game really has. */
fun speciesKnown(id: Int): Boolean = id != 0 && (ownSpeciesNames?.invoke(id) ?: activeSpeciesNames[id]) != null

fun speciesName(id: Int): String {
    if (id == 0) return "-"
    // The cart's own words, already in the game's language and casing.
    ownSpeciesNames?.invoke(id)?.takeIf { it.isNotEmpty() }?.let { return GameNamesZh.species(it) ?: it }
    val name = activeSpeciesNames[id] ?: return "Species#$id"
    // A Chinese screen: the official name, found by the game's English one (GameNamesZh, null on any other language).
    return GameNamesZh.species(name) ?: gameCase(name)
}

fun itemName(id: Int): String {
    ownItemName?.invoke(id)?.takeIf { it.isNotEmpty() }?.let { return GameNamesZh.item(it) ?: it }
    val name = activeItemNames[id] ?: return "Item#$id"
    return GameNamesZh.item(name) ?: gameCase(name)
}

private val gameCaseCache = LockedLru<String, String>(2048)

/**
 * [name] as the running game prints it. The shared vanilla tables are
 * title-cased ("Charmander", "Poké Ball"), but FireRed and Emerald print
 * species, move and item names in capitals ("CHARMANDER", "POKé BALL" - the
 * é stays small). Tables extracted from a hack's own ROM already carry that
 * game's casing, so everything else is left alone.
 */
fun gameCase(name: String): String {
    // A localized game's names come from its ROM, already in its casing.
    if (localText != null) return name
    // A mixed-case hack (Rocket Edition, Recharged Emerald): its own tables, already in the game's casing.
    if (runningFireRedHack?.ownCase == true || runningEmeraldHack?.ownCase == true) return name
    if (activeGame != GameKind.FIRERED && activeGame != GameKind.EMERALD) return name
    var needsUpper = false
    for (i in 0 until name.length) {
        val c = name[i]
        if (c in 'a'..'z' || (c.code >= 128 && c != 'é' && c.uppercaseChar() != c)) {
            needsUpper = true
            break
        }
    }
    if (!needsUpper) return name
    gameCaseCache[name]?.let { return it }
    val out = buildString(name.length) {
        for (i in 0 until name.length) {
            val c = name[i]
            append(if (c == 'é') c else c.uppercaseChar())
        }
    }
    gameCaseCache[name] = out
    return out
}

/**
 * Item [id]'s description as the running game's bag shows it - read from the player's own
 * ROM (RomItemText; the games' text isn't bundled), "" without one.
 */
fun itemDescription(id: Int): String = when (activeGame) {
    // Gen 1 items have no descriptions of their own: ours, and what each TM / HM teaches.
    // ... in English: the German / French / Italian / Spanish carts get none rather than English under their names.
    // Red and Blue have Yellow's items (gen_gen1_tables.py checks it): its text fits them.
    GameKind.YELLOW, GameKind.RED, GameKind.BLUE, GameKind.GREEN_JP -> if (romLanguage != 'E') "" else itemDescriptionsYellow[id] ?: tmDescriptionsYellow[id] ?: ""
    // PureRGB renamed, replaced and added items: Yellow's text only where the item is still Yellow's (same id, same name);
    // its own TMs teach other moves (tmDescriptionsPureRgb).
    GameKind.PURE_RED, GameKind.PURE_BLUE, GameKind.PURE_GREEN -> tmDescriptionsPureRgb[id]
        ?: itemDescriptionsYellow[id]?.takeIf { itemNamesPureRgb[id] == itemNamesYellow[id] } ?: ""
    // Yellow Legacy kept Yellow's items; its TMs teach its own moves.
    GameKind.YELLOW_LEGACY -> tmDescriptionsYellowLegacy[id] ?: itemDescriptionsYellow[id] ?: ""
    // Brown: its TMs teach its own moves; Yellow's text where the item is still Yellow's (its names are mixed case).
    GameKind.BROWN -> tmDescriptionsBrown[id]
        ?: itemDescriptionsYellow[id]?.takeIf { activeItemNames[id]?.uppercase() == itemNamesYellow[id]?.uppercase() } ?: ""
    // Crystal's own text, from the cart (a TM's: its move's), like the GBA games'.
    // (Prism's are compressed: none.)
    GameKind.CRYSTAL, GameKind.CRYSTAL_CLEAR, GameKind.PRISM, GameKind.GOLD, GameKind.SILVER, GameKind.POLISHED_CRYSTAL,
    GameKind.CRYSTAL_LEGACY, GameKind.AMBROSIA -> activeGen2.pokedex?.gen2?.let { Gen2Dex.itemDescription(it, id) }.orEmpty()
    // Mystery Dungeon: the cart's own words, read once and cached (PmdArt.loadItemText).
    GameKind.PMD_RED, GameKind.PMD_SKY, GameKind.PMD_TIME, GameKind.PMD_DARKNESS -> PmdArt.itemDescription(id)
    GameKind.CONQUEST -> ConquestArt.itemDescription(id - 1)
    // The DS games': the cart's own bag text, read with its names (NdsArt.Names.itemText; a TM's is its move's). Until
    // 1.7.0 beta 2 they had none: the bag showed "TM27" and nothing else (a player's report, Platinum).
    else -> if (activeGame.isDsGame) NdsArt.names?.itemText(id).orEmpty() else RomItemText.description(id)
}

// Display order/labels for Item.pocket (POCKET_* in Telemetry.kt), matching
// the in-game bag's own tab order.
val pocketOrder: List<Int> = listOf(POCKET_ITEMS, POCKET_POKE_BALLS, POCKET_TM_HM, POCKET_BERRIES, POCKET_KEY_ITEMS)

/** A game kit's own bag tabs, set by the Poller each sample: its pocket order where it names more pockets than the five
 * every game has (Medicine, Battle Items...), so each gets its tab. Null = the game's as below. */
@kotlin.concurrent.Volatile
var kitPocketOrder: List<Int>? = null

/** [order] as a kit's bag tabs ([kitPocketOrder]), or null when the usual five do. */
fun kitPocketTabs(order: List<Int>): List<Int>? = order.distinct().takeIf { o -> o.any { it >= POCKET_MEDICINE } }

/** The running game's bag tabs: [pocketOrder], or a game's own pockets where its bag shows more of them apart (Team Rocket
 * Edition 2026's eight, in its gBagPockets' order: [TEAM_ROCKET_V3_BAG_POCKET_ORDER]). */
val activePocketOrder: List<Int> get() = kitPocketOrder ?: when {
    activeGame == GameKind.TEAM_ROCKET && teamRocketV3 -> TEAM_ROCKET_V3_BAG_POCKET_ORDER
    // The DS games' pockets as their bags show them (HeartGold / SoulSilver draw their own eight: HgssBagBody), so
    // their Medicine, Mail and Battle Items get a tab rather than showing under ALL alone.
    activeGame == GameKind.PLATINUM -> PLATINUM_BAG_POCKET_ORDER
    activeGame.isGen5 -> GEN5_BAG_POCKET_ORDER
    activeGame.isConquest -> CONQUEST_BAG_POCKET_ORDER
    else -> pocketOrder
}

/** Platinum's bag: eight pockets (Gen4Reader's), in the game's order. */
val PLATINUM_BAG_POCKET_ORDER: List<Int> = listOf(
    POCKET_ITEMS, POCKET_MEDICINE, POCKET_POKE_BALLS, POCKET_TM_HM, POCKET_BERRIES, POCKET_MAIL, POCKET_BATTLE_ITEMS, POCKET_KEY_ITEMS,
)

/** Black / White and their sequels' bag: five pockets (Gen5Reader's; Poké Balls sit in Items), in the game's order. */
val GEN5_BAG_POCKET_ORDER: List<Int> = listOf(POCKET_ITEMS, POCKET_MEDICINE, POCKET_TM_HM, POCKET_BERRIES, POCKET_KEY_ITEMS)

/** Pokemon Conquest's list, by the kind each item's record has: 0 used once in battle, 1 kept on a Warrior, 2 used on one, 3 the rest. */
val CONQUEST_BAG_POCKET_ORDER: List<Int> = listOf(POCKET_BATTLE_ITEMS, POCKET_HELD, POCKET_BOOSTS, POCKET_TREASURES)

fun pocketLabel(pocket: Int): String = when (pocket) {
    POCKET_ITEMS -> "Items"
    POCKET_POKE_BALLS -> "Poke Balls"
    POCKET_TM_HM -> "TMs & HMs"
    POCKET_BERRIES -> "Berries"
    POCKET_KEY_ITEMS -> "Key Items"
    POCKET_MEDICINE -> "Medicine"
    POCKET_MAIL -> "Mail"
    POCKET_BATTLE_ITEMS -> "Battle Items"
    POCKET_MEGA_STONES -> "Mega Stones"
    POCKET_HELD -> "Held Items"
    POCKET_BOOSTS -> "Boosts"
    POCKET_TREASURES -> "Treasures"
    else -> "Items"
}

data class MoveInfoLookup(val name: String, val type: Int, val power: Int = 0)

fun lookupMove(id: Int): MoveInfoLookup {
    if (id == 0) return MoveInfoLookup("-", TYPE_NONE)
    // A 3DS game: the cart's own moves, set by its session.
    if (activeGame.isN3ds) ownMoveFacts?.info?.invoke(id)?.let { return MoveInfoLookup(it.name, it.type, it.power) }
    val info = activeMoveData[id] ?: return MoveInfoLookup("Move#$id", TYPE_NONE)
    return MoveInfoLookup(GameNamesZh.move(info.name) ?: gameCase(info.name), info.type, info.power)
}

val directionNames = mapOf(
    1 to "South", 2 to "North", 3 to "West", 4 to "East",
    5 to "Southwest", 6 to "Southeast", 7 to "Northwest", 8 to "Northeast",
)
