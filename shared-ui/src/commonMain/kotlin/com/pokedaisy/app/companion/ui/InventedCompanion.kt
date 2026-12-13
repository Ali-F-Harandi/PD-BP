package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.data.GENDER_SYMBOL_FEMALE
import com.pokedaisy.app.companion.data.GENDER_SYMBOL_MALE
import com.pokedaisy.app.companion.data.GENDER_SYMBOL_NONE
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.ItemView
import com.pokedaisy.app.companion.data.LocationView
import com.pokedaisy.app.companion.data.MonStats
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.POCKET_ITEMS
import com.pokedaisy.app.companion.data.POCKET_KEY_ITEMS
import com.pokedaisy.app.companion.data.POCKET_MEDICINE
import com.pokedaisy.app.companion.data.POCKET_POKE_BALLS
import com.pokedaisy.app.companion.data.PcGameTypes
import com.pokedaisy.app.companion.data.PcTownMap
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.TYPE_NONE
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.typeMatchups
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * The companion CUSTOMIZE shows outside a game: an invented save (the website's creatures, website/src/lib/creatures.js; invented
 * items and places), never a game's names or art. It reads as a PC fan game ([GameKind.ESSENTIALS]), whose names, types, moves
 * and icons all come with the snapshot, so nothing is looked up in a real game's tables: [install] makes it the
 * [activeGame] (with its own little type table) while the preview is up, [uninstall] puts back what was there.
 */
object InventedCompanion {
    private var saved: Triple<GameKind, Map<Int, String>, Map<Int, Int>>? = null
    /** A PC fan game's Town Map, put back with the rest (the preview's island takes its place: [PcTownMap]). */
    private var savedMap: Pair<com.pokedaisy.app.companion.data.RegionMapModel?, String?>? = null

    /** The preview's game, types and Town Map in, its icons ready. Call before drawing [snapshot]; [uninstall] after. */
    fun install() {
        if (saved == null) saved = Triple(activeGame, PcGameTypes.names, PcGameTypes.chart)
        if (savedMap == null) savedMap = PcTownMap.model to PcTownMap.head
        activeGame = GameKind.ESSENTIALS
        PcGameTypes.set(TYPES)
        loadIcons()
        if (PcTownMap.model !== townMap) {
            PcTownMap.head = null
            PcTownMap.set(townMap)
        }
    }

    fun uninstall() {
        val s = saved ?: return
        activeGame = s.first
        PcGameTypes.names = s.second
        PcGameTypes.chart = s.third
        saved = null
        savedMap?.let { (model, head) ->
            PcTownMap.head = head
            PcTownMap.set(model)
        }
        savedMap = null
    }

    /** The bag's names by the ids [snapshot] gave its rows (the companion's [LocalItemNames]). */
    val itemNames: (Int) -> String? = { id -> ITEMS.firstOrNull { it.itemId == id }?.name }

    fun snapshot(): SnapshotView = SnapshotView(
        connected = true,
        game = GameKind.ESSENTIALS,
        frameCounter = 4200,
        party = PARTY.mapIndexed { i, c -> c.mon(i) },
        items = ITEMS,
        location = LocationView(PLACE, null, 0, 0, 0, 0),
        regionMapSectionId = townMap?.let { PcTownMap.sectionAt(it, HOME_TILE.first, HOME_TILE.second) } ?: 0,
        regionMapTile = HOME_TILE,
        money = 3820,
        playerGender = 1,
    )

    // ---- the save -----------------------------------------------------------------------------------------------

    private const val PLACE = "DAISY TOWN"

    // Gen 3's type numbers, the names the app's type colours are keyed by.
    private const val NORMAL = 0; private const val FLYING = 2; private const val POISON = 3; private const val GROUND = 4
    private const val ROCK = 5; private const val BUG = 6; private const val GHOST = 7; private const val FIRE = 10
    private const val WATER = 11; private const val GRASS = 12; private const val ELECTRIC = 13

    private val TYPES = listOf(
        PcGameTypes.Type(NORMAL, "Normal", weak = listOf(), resist = listOf(), immune = listOf(GHOST)),
        PcGameTypes.Type(FLYING, "Flying", weak = listOf(ELECTRIC, ROCK), resist = listOf(GRASS, BUG), immune = listOf(GROUND)),
        PcGameTypes.Type(POISON, "Poison", weak = listOf(GROUND), resist = listOf(GRASS, POISON, BUG), immune = listOf()),
        PcGameTypes.Type(GROUND, "Ground", weak = listOf(WATER, GRASS), resist = listOf(POISON, ROCK), immune = listOf(ELECTRIC)),
        PcGameTypes.Type(ROCK, "Rock", weak = listOf(WATER, GRASS, GROUND), resist = listOf(NORMAL, FIRE, POISON, FLYING), immune = listOf()),
        PcGameTypes.Type(BUG, "Bug", weak = listOf(FIRE, FLYING, ROCK), resist = listOf(GRASS, GROUND), immune = listOf()),
        PcGameTypes.Type(GHOST, "Ghost", weak = listOf(GHOST), resist = listOf(POISON, BUG), immune = listOf(NORMAL)),
        PcGameTypes.Type(FIRE, "Fire", weak = listOf(WATER, GROUND, ROCK), resist = listOf(FIRE, GRASS, BUG), immune = listOf()),
        PcGameTypes.Type(WATER, "Water", weak = listOf(ELECTRIC, GRASS), resist = listOf(FIRE, WATER), immune = listOf()),
        PcGameTypes.Type(GRASS, "Grass", weak = listOf(FIRE, FLYING, POISON, BUG), resist = listOf(WATER, ELECTRIC, GRASS, GROUND), immune = listOf()),
        PcGameTypes.Type(ELECTRIC, "Electric", weak = listOf(GROUND), resist = listOf(ELECTRIC, FLYING), immune = listOf()),
    )
    private fun typeName(id: Int) = TYPES.first { it.id == id }.name

    private class Move(val name: String, val type: Int, val pp: Int, val maxPp: Int, val power: Int)

    private class Creature(
        val id: String, val types: List<Int>, val level: Int, val hp: Int, val maxHp: Int,
        val status: String = "", val gender: Int = GENDER_SYMBOL_MALE, val held: String = "", val shiny: Boolean = false,
        val moves: List<Move>,
    ) {
        fun mon(slot: Int): MonView {
            val m = typeMatchups(types[0], types.getOrElse(1) { TYPE_NONE })
            return MonView(
                species = slot + 1,
                name = id.uppercase(),
                level = level,
                hp = hp,
                maxHp = maxHp,
                status = if (hp == 0) "FNT" else status,
                types = types.map(::typeName),
                iconAsset = iconPath(id),
                genderSymbol = gender,
                moves = moves.mapIndexed { i, mv -> MoveView(mv.name, typeName(mv.type), mv.pp, mv.power, id = i + 1, maxPp = mv.maxPp) },
                weaknesses = m.weaknesses,
                resistances = m.resistances,
                immunities = m.immunities,
                stats = MonStats(
                    ivs = listOf(24, 18, 21, 30, 12, 16), evs = listOf(12, 40, 0, 30, 4, 0), nature = 3,
                    stats = listOf(maxHp, level * 2 + 14, level * 2 + 9, level * 2 + 16, level * 2 + 11, level * 2 + 10),
                ),
                abilityName = "SPARK HEART",
                heldItem = held,
                personality = (slot + 1).toLong(),
                shiny = shiny,
            )
        }
    }

    private val PARTY = listOf(
        Creature("emberpup", listOf(FIRE), 18, 51, 51, moves = listOf(
            Move("CINDER SPIT", FIRE, 21, 25, 40), Move("PAW SWIPE", NORMAL, 35, 35, 40), Move("WARY GLARE", NORMAL, 40, 40, 0),
        )),
        Creature("galefinch", listOf(NORMAL, FLYING), 16, 33, 44, gender = GENDER_SYMBOL_FEMALE, moves = listOf(
            Move("BREEZE CUT", FLYING, 30, 35, 40), Move("DUST FLICK", GROUND, 15, 15, 0),
        )),
        Creature("bubblefin", listOf(WATER), 16, 12, 44, status = "PSN", held = "PETAL CHARM", shiny = true, moves = listOf(
            Move("FIZZ POP", WATER, 30, 30, 40), Move("SPLASH JET", WATER, 25, 25, 40),
        )),
        Creature("voltmouse", listOf(ELECTRIC), 17, 40, 46, gender = GENDER_SYMBOL_FEMALE, moves = listOf(
            Move("STATIC NIP", ELECTRIC, 30, 30, 40), Move("TAIL FLICK", NORMAL, 30, 30, 0),
        )),
        Creature("pebblon", listOf(ROCK, GROUND), 14, 0, 48, gender = GENDER_SYMBOL_NONE, moves = listOf(
            Move("BODY BUMP", NORMAL, 35, 35, 40),
        )),
        Creature("wisplet", listOf(GHOST), 12, 30, 31, moves = listOf(
            Move("FAINT GLOW", GHOST, 30, 30, 30),
        )),
    )

    private val ITEMS = listOf(
        ItemView(1001, "PETAL CHARM", 1, null, POCKET_ITEMS, "A charm of pressed petals. It smells of spring."),
        ItemView(1002, "ESCAPE TWINE", 2, null, POCKET_ITEMS, "A long twine that leads you back out of a cave."),
        ItemView(2001, "SODA SPRAY", 5, null, POCKET_MEDICINE, "A fizzy spray that brings back a little HP."),
        ItemView(2002, "FIZZ TONIC", 2, null, POCKET_MEDICINE, "A sweet tonic that cures poison."),
        ItemView(3001, "DAISY BALL", 12, null, POCKET_POKE_BALLS, "A ball with a daisy painted on it."),
        ItemView(4001, "SEALED LETTER", 1, null, POCKET_KEY_ITEMS, "A letter to deliver. It must not be opened."),
    )

    // ---- the island ---------------------------------------------------------------------------------------------

    /** Where the save stands: DAISY TOWN's tile on the island (docs-art.mjs: "where the docs save stands"). */
    private val HOME_TILE = 8 to 15

    /**
     * Daisy Isle, the docs' invented island (website/scripts/docs-art.mjs: 240x160, 8 px tiles), as a PC fan game's Town Map:
     * its towns and the routes between them, every name ours. Decoded into [GameArt] once, built as [PcTownMap] does.
     */
    @OptIn(ExperimentalEncodingApi::class)
    private val townMap: com.pokedaisy.app.companion.data.RegionMapModel? by lazy {
        val picture = "invented/daisy-isle"
        if (GameArt.peek("regionmap/$picture.png") == null)
            runCatching { decodeImage(Base64.decode(INVENTED_REGION_MAP_PNG)) }.getOrNull()?.let { GameArt.put("regionmap/$picture.png", it) }
        fun town(x: Int, y: Int, name: String) = listOf(PcTownMap.Point(x, y, name, null))
        fun route(name: String, vararg legs: Pair<Pair<Int, Int>, Pair<Int, Int>>) = legs.flatMap { (a, b) ->
            (minOf(a.first, b.first)..maxOf(a.first, b.first)).flatMap { x ->
                (minOf(a.second, b.second)..maxOf(a.second, b.second)).map { y -> PcTownMap.Point(x, y, name, null) }
            }
        }
        val towns = town(8, 15, PLACE) + town(8, 10, "CLOVER CITY") + town(14, 10, "BREEZE TOWN") + town(14, 6, "SUMMIT CITY") +
            town(20, 10, "HARBOR CITY") + town(17, 15, "SHELL TOWN") + town(24, 15, "LANTERN POINT") +
            listOf(PcTownMap.Point(6, 6, "HOLLOW CAVE", null))
        val taken = towns.map { it.x to it.y }.toSet()
        val routes = route("ROUTE 1", (8 to 11) to (8 to 14)) +
            route("ROUTE 2", (9 to 10) to (13 to 10), (14 to 7) to (14 to 9)) +
            route("ROUTE 3", (15 to 10) to (19 to 10)) +
            route("ROUTE 4", (20 to 11) to (20 to 14), (18 to 15) to (19 to 15), (20 to 15) to (20 to 15)) +
            route("ROUTE 5", (15 to 6) to (20 to 6), (21 to 6) to (21 to 9)) +
            route("ROUTE 6", (21 to 15) to (23 to 15)) +
            route("ROUTE 7", (6 to 10) to (7 to 10), (6 to 7) to (6 to 9))
        PcTownMap.build(picture, tile = 8, centre = 4, points = towns + routes.filter { (it.x to it.y) !in taken })
    }

    // ---- the icons ----------------------------------------------------------------------------------------------

    private fun iconPath(id: String) = "invented/$id.png"

    /** [id]'s icon ("emberpup"), loaded into [GameArt] if it isn't yet: for pictures drawn outside the invented save
     * (BATTLE STYLE's preview). */
    fun icon(id: String): String {
        loadIcons()
        return iconPath(id)
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun loadIcons() {
        for ((id, png) in INVENTED_ICONS_PNG) {
            if (GameArt.peek(iconPath(id)) != null) continue
            runCatching { decodeImage(Base64.decode(png)) }.getOrNull()?.let { GameArt.put(iconPath(id), it) }
        }
    }
}
