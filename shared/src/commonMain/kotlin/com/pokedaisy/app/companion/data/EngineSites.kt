package com.pokedaisy.app.companion.data

/**
 * A ROM nobody mapped, read by the code it shares with the games we did map: where a Gen 3 game loads each RAM global
 * (gPlayerParty, the save block pointers, gBattleMons, ...) from a literal pool, the instructions around the load are
 * the same in every build the same compiler made, whatever the hack moved. EngineSitesGen.kt
 * (scripts/gen_engine_sites.py) holds the fingerprints of those places, learned from every game in gamedata/; here each
 * place of the ROM that carries one votes for "this global is my pool word".
 *
 * Holding a game family out and finding its globals from the rest gave 448 right, none wrong and 17 not found
 * (2026-12-02, 28 families). What it finds is still only a claim about the ROM: the caller reads the running game
 * through it and keeps what holds (BEST EFFORT's checks), never the other way round.
 */
object EngineSites {
    /** A global's address in this ROM: [votes] of the [of] sites that named the global agree on it. */
    class Found(val address: Long, val votes: Int, val of: Int)

    private const val MULT = 1000003
    private const val BLOCK = 1 shl 18
    /** A pc-relative load reaches 1020 bytes on, and a fingerprint a few instructions each way. */
    private const val LEAD = 2 * ENGINE_SITE_BEFORE
    private const val TAIL = 1024 + 4 + 2 * ENGINE_SITE_AFTER

    /** Fingerprint -> index into [ENGINE_SITES]; built once. */
    private val table: HashMap<Int, Int> by lazy {
        val out = HashMap<Int, Int>(32768)
        ENGINE_SITES.forEachIndexed { i, (_, pieces) ->
            for (p in pieces) for (k in 0 until p.length / 8) out[p.substring(8 * k, 8 * k + 8).toLong(16).toInt()] = i
        }
        out
    }

    /** The globals the table knows (NativeConfig's field names). */
    val globals: List<String> get() = ENGINE_SITES.map { it.first }

    /**
     * Every global found in a ROM of [size] bytes, by NativeConfig field name. [read]: the ROM's bytes (offset from its
     * start, length; null or short past its end). Pure, about a second for 32 MB.
     */
    fun find(size: Long, read: (Int, Int) -> ByteArray?): Map<String, Found> {
        val votes = Array(ENGINE_SITES.size) { HashMap<Int, Int>() }
        val end = minOf(size, 0x02000000L).toInt() and 3.inv()
        var start = 0
        while (start < end) {
            val from = maxOf(0, start - LEAD)
            val b = read(from, minOf(end, start + BLOCK + TAIL) - from) ?: break
            scan(b, from, start, minOf(end, start + BLOCK), votes)
            start += BLOCK
        }
        val out = LinkedHashMap<String, Found>()
        ENGINE_SITES.forEachIndexed { i, (name, _) ->
            val v = votes[i]
            val top = v.maxByOrNull { it.value } ?: return@forEachIndexed
            val total = v.values.sum()
            if (top.value >= ENGINE_SITE_MIN_VOTES && top.value >= ENGINE_SITE_MIN_SHARE * total)
                out[name] = Found(top.key.toLong() and 0xFFFFFFFFL, top.value, total)
        }
        return out
    }

    /** The sites whose instruction sits in [[start], [stop]) of the ROM, in [b] (the ROM from [from]). */
    private fun scan(b: ByteArray, from: Int, start: Int, stop: Int, votes: Array<HashMap<Int, Int>>) {
        fun half(off: Int): Int = (b[off - from].toInt() and 0xFF) or (b[off - from + 1].toInt() and 0xFF shl 8)
        val last = from + b.size
        var at = start
        while (at < stop) {
            val insn = half(at)
            if (insn and 0xF800 == 0x4800) {
                val pool = ((at + 4) and 3.inv()) + (insn and 0xFF) * 4
                val lo = at - 2 * ENGINE_SITE_BEFORE
                if (pool + 4 <= last && lo >= from && at + 2 * ENGINE_SITE_AFTER + 2 <= last) {
                    val p = pool - from
                    val word = (b[p].toInt() and 0xFF) or (b[p + 1].toInt() and 0xFF shl 8) or (b[p + 2].toInt() and 0xFF shl 16) or
                        (b[p + 3].toInt() and 0xFF shl 24)
                    if (isRam(word)) {
                        var x = 0
                        for (k in -ENGINE_SITE_BEFORE..ENGINE_SITE_AFTER) {
                            var c = half(at + 2 * k)
                            val top = c and 0xF800
                            if (top == 0x4800) c = c and 0xFF00 else if (top == 0xF000 || top == 0xF800) c = top
                            x = x * MULT + c + k + 17
                        }
                        table[x]?.let { votes[it][word] = (votes[it][word] ?: 0) + 1 }
                    }
                }
            }
            at += 2
        }
    }

    private fun isRam(v: Int): Boolean = v in 0x02000000 until 0x02040000 || v in 0x03000000 until 0x03008000
}

/** [this] with every global [found] names moved to where the ROM has it; the rest (layouts, ROM tables) stay the config's. */
fun NativeConfig.withGlobals(found: Map<String, EngineSites.Found>): NativeConfig {
    fun at(name: String, now: Long): Long = found[name]?.address ?: now
    return copy(
        actionCursor = at("actionCursor", actionCursor), bagPockets = at("bagPockets", bagPockets),
        battleMons = at("battleMons", battleMons), battleStructPtr = at("battleStructPtr", battleStructPtr),
        battleTypeFlags = at("battleTypeFlags", battleTypeFlags),
        battlerControllerFuncs = at("battlerControllerFuncs", battlerControllerFuncs),
        battlerPartyIndexes = at("battlerPartyIndexes", battlerPartyIndexes),
        battlerPositions = at("battlerPositions", battlerPositions), battlersCount = at("battlersCount", battlersCount),
        enemyParty = at("enemyParty", enemyParty), gMain = at("gMain", gMain), mapHeader = at("mapHeader", mapHeader),
        moveCursor = at("moveCursor", moveCursor), objectEvents = at("objectEvents", objectEvents),
        partyMenu = at("partyMenu", partyMenu), playerParty = at("playerParty", playerParty),
        playerPartyCount = at("playerPartyCount", playerPartyCount),
        pokemonStoragePtr = at("pokemonStoragePtr", pokemonStoragePtr), saveBlock1Ptr = at("saveBlock1Ptr", saveBlock1Ptr),
        saveBlock2Ptr = at("saveBlock2Ptr", saveBlock2Ptr),
    )
}

/** The globals [EngineSites] can find, as [this] has them (0 = the config doesn't name it). */
fun NativeConfig.globals(): Map<String, Long> = mapOf(
    "actionCursor" to actionCursor, "bagPockets" to bagPockets, "battleMons" to battleMons, "battleStructPtr" to battleStructPtr,
    "battleTypeFlags" to battleTypeFlags, "battlerControllerFuncs" to battlerControllerFuncs,
    "battlerPartyIndexes" to battlerPartyIndexes, "battlerPositions" to battlerPositions, "battlersCount" to battlersCount,
    "enemyParty" to enemyParty, "gMain" to gMain, "mapHeader" to mapHeader, "moveCursor" to moveCursor,
    "objectEvents" to objectEvents, "partyMenu" to partyMenu, "playerParty" to playerParty,
    "playerPartyCount" to playerPartyCount, "pokemonStoragePtr" to pokemonStoragePtr, "saveBlock1Ptr" to saveBlock1Ptr,
    "saveBlock2Ptr" to saveBlock2Ptr,
)

/** The globals a moved config can't read a game without ([movedTo]). */
private val CORE_GLOBALS = listOf(
    "playerParty", "playerPartyCount", "saveBlock1Ptr", "saveBlock2Ptr", "gMain", "mapHeader", "objectEvents", "bagPockets",
    "battleMons", "battlerPositions", "battlersCount", "battleTypeFlags",
)

/**
 * [this] game rebuilt: its layouts and ROM tables with the RAM globals where [found] (name -> address, [EngineSites])
 * says this ROM has them. Null when the ROM's globals are the config's own (nothing moved: the config as it is), when
 * one it can't do without wasn't found, or for a config whose bag or save blocks aren't behind those globals.
 *
 * What only held at the old addresses goes: a global that wasn't found reads as absent (0), and everything that names
 * the old build's code (the battle menus' handlers, the bag's and FLY's functions, the card, LEVEL UP ALL, the
 * missions) is left out. The ROM tables stay for BEST EFFORT to check against the ROM one by one.
 */
fun NativeConfig.movedTo(found: Map<String, Long>): NativeConfig? {
    if (staticSaveBlocks || bag3 != null || bag4 != null || itemFlagsBag != null || packedBag != null) return null
    val mine = globals()
    if (found.none { (k, v) -> (mine[k] ?: 0L) != 0L && mine[k] != v }) return null
    if (CORE_GLOBALS.any { it !in found }) return null
    fun at(name: String): Long = found[name] ?: 0L
    return copy(
        playerParty = at("playerParty"), playerPartyCount = at("playerPartyCount"), saveBlock1Ptr = at("saveBlock1Ptr"),
        saveBlock2Ptr = at("saveBlock2Ptr"), gMain = at("gMain"), mapHeader = at("mapHeader"), objectEvents = at("objectEvents"),
        bagPockets = at("bagPockets"), battleMons = at("battleMons"), battlerPositions = at("battlerPositions"),
        battlersCount = at("battlersCount"), battleTypeFlags = at("battleTypeFlags"),
        enemyParty = at("enemyParty"), battlerPartyIndexes = at("battlerPartyIndexes"), battleStructPtr = at("battleStructPtr"),
        battlerControllerFuncs = at("battlerControllerFuncs"), actionCursor = at("actionCursor"), moveCursor = at("moveCursor"),
        partyMenu = at("partyMenu"), pokemonStoragePtr = at("pokemonStoragePtr"),
        handleInputChooseAction = 0, handleInputChooseMove = 0, completeWhenChoseItem = 0, waitForMonSelection = 0,
        handleInputChooseTarget = 0, summaryScreen = 0, moveToLearn = 0, summaryMainCb = 0, monPalettes = 0,
        fieldItems = null, levelUpAll = null, trainerCard = null, missions = null,
    )
}
