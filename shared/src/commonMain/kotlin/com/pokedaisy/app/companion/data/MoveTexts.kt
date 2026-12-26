package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.concurrent.Volatile

/**
 * What the move page ([com.pokedaisy.app.companion.ui.MoveDetailPage], the DEX's move page) says about a move beyond its
 * name, type and power, from the running game's own cart, never bundled:
 * - [description]: the game's own text for it (the summary screen's), one line;
 * - [numbers]: accuracy, PP and priority.
 *
 * Where each comes from, by platform:
 * - a 3DS game: its session's [ownMoveFacts];
 * - a DS game: the cart's move text bank ([NdsArt.Names.moveText]); numbers from [moveStats] ([DsMoveStats]);
 * - Gold / Silver / Crystal and their hacks: the cart's MoveDescriptions ([Gen2Dex.moveDescription]); numbers from the
 *   cart's move table ([GbMoveRom]), as Red / Blue / Yellow's (which have no move text in the game at all);
 * - a GBA game: [Gen3MoveRom] (gMovesInfo or gMoveDescriptionPointers; gBattleMoves), read once per ROM; numbers from
 *   [moveStats] first where the companion has the game's own table already.
 *
 * Reads may touch the ROM: call [description] / [numbers] off the UI thread; [cachedDescription] / [cachedNumbers] only
 * look at what's been read. Every miss is null: the page then shows what it did before (the companion's own words for an
 * effect, [com.pokedaisy.app.companion.ui.moveEffectWords]).
 */
object MoveTexts {
    private val lock = SynchronizedObject()
    @Volatile private var gen3: Gen3MoveRom.Found? = null
    @Volatile private var gb: Map<Int, MoveNumbers>? = null
    @Volatile private var gen3Info: Pair<Long, Int> = 0L to 0

    /** The running GBA game's gMovesInfo, from its config (the Poller, once per game); 0 = none named. */
    fun useMovesInfo(base: Long, stride: Int) {
        synchronized(lock) {
            if (gen3Info != base to stride) gen3 = null
            gen3Info = base to stride
        }
    }

    /** A new ROM: what was read of the last one goes ([PokedexSource.romChanged]). */
    fun romChanged() {
        synchronized(lock) {
            gen3 = null
            gb = null
        }
    }

    private val isGba: Boolean get() {
        val g = activeGame
        return !g.isGameBoyGame && !g.isDsGame && !g.isN3ds && !g.isPmd && !g.isPcGame
    }

    /** Move [id]'s text in the game's words, one line; null where the game has none or it isn't read. May read the ROM. */
    fun description(id: Int): String? {
        if (id <= 0) return null
        val g = activeGame
        return when {
            g.isN3ds -> ownMoveFacts?.description?.invoke(id)
            g.isDsGame -> NdsArt.names?.moveText(id)
            g.isGen2 -> activeGen2.pokedex?.gen2?.let { t -> runCatching { Gen2Dex.moveDescription(t, id) }.getOrNull() }
            isGba -> gen3Found().texts[id]
            else -> null
        }?.let(::oneLine)
    }

    /** [description] if it's known without reading anything. */
    fun cachedDescription(id: Int): String? {
        val g = activeGame
        return when {
            g.isN3ds || g.isDsGame || g.isGen2 -> description(id)
            isGba -> gen3?.texts?.get(id)?.let(::oneLine)
            else -> null
        }
    }

    /** Move [id]'s accuracy / PP / priority: the companion's [moveStats] where it has the game's own, else the cart's. */
    fun numbers(id: Int): MoveNumbers? {
        if (id <= 0) return null
        moveStats(id)?.let { return MoveNumbers(it.accuracy, it.pp, it.priority) }
        val g = activeGame
        return when {
            g.isGameBoyGame -> gbNumbers()[id]
            isGba -> gen3Found().numbers[id]
            else -> null
        }
    }

    /** [numbers] if it's known without reading anything. */
    fun cachedNumbers(id: Int): MoveNumbers? {
        if (id <= 0) return null
        moveStats(id)?.let { return MoveNumbers(it.accuracy, it.pp, it.priority) }
        val g = activeGame
        return when {
            g.isGameBoyGame -> gb?.get(id)
            isGba -> gen3?.numbers?.get(id)
            else -> null
        }
    }

    private fun gen3Found(): Gen3MoveRom.Found {
        gen3?.let { return it }
        synchronized(lock) {
            gen3?.let { return it }
            val (base, stride) = gen3Info
            val reader = PokedexSource.reader
            val size = runCatching { EmulatorCore.current.romSize() }.getOrDefault(0L)
            val found = runCatching {
                Gen3MoveRom.find(
                    read = { at, n -> reader.readCoreMemory(at, n) }, romSize = size, moves = activeMoveData,
                    movesInfoBase = base, movesInfoStride = stride,
                    decode = { b -> Gen3Text.decode(b).takeIf { Gen3Text.UNKNOWN !in it } },
                    // The companion's own numbers for the game (retail, the hacks it reads gBattleMoves of): no search.
                    numbers = moveStats(1) == null,
                )
            }.onFailure { Logs.w("MoveTexts: the ROM's move text failed", it) }.getOrNull()
            // A failed read (no ROM yet) isn't kept: the next ask tries again.
            if (found == null || size <= 0) return found ?: Gen3MoveRom.NONE
            Logs.i("MoveTexts: ${found.texts.size} move texts, ${found.numbers.size} move numbers")
            gen3 = found
            return found
        }
    }

    private fun gbNumbers(): Map<Int, MoveNumbers> {
        gb?.let { return it }
        synchronized(lock) {
            gb?.let { return it }
            val rom = Gen1Dex.rom ?: return emptyMap()
            val found = runCatching { GbMoveRom.find(rom, activeMoveData, activeGame.isGen2) }.getOrNull().orEmpty()
            gb = found
            return found
        }
    }

    /** A text on one line, as the move page rewraps it: line breaks and runs of spaces become one space, the apostrophe
     * straight. Japanese keeps its full-width spaces. */
    internal fun oneLine(s: String): String? {
        val t = s.replace('’', '\'').replace(Gen3Text.UNKNOWN.toString(), "")
        val line = if (romLanguage == 'J') t.trim() else t.trim().split(WHITESPACE).joinToString(" ")
        return line.takeIf { it.isNotEmpty() && it != "?" }
    }

    private val WHITESPACE = Regex("\\s+")
}

/**
 * A Game Boy cart's move table (pret's `Moves`: animation, effect, power, type, accuracy, PP, and Gen 2's effect chance;
 * 6 bytes a move in Gen 1, 7 in Gen 2), found by its first moves' animation ids and powers and kept only if its powers
 * agree with the companion's move table ([MoveInfo.power]) on nine moves in ten. Accuracy is stored out of 255.
 */
internal object GbMoveRom {
    fun find(rom: ByteArray, moves: Map<Int, MoveInfo>, gen2: Boolean): Map<Int, MoveNumbers> {
        if (moves.isEmpty()) return emptyMap()
        val stride = if (gen2) 7 else 6
        val anchors = (1..ANCHORS).map { moves[it]?.power ?: return emptyMap() }
        val span = ANCHORS * stride
        var p = 0
        while (p + span <= rom.size) {
            if (rom[p].toInt() and 0xFF == 1 && (rom[p + 2].toInt() and 0xFF) == anchors[0] &&
                (1 until ANCHORS).all { i -> (rom[p + i * stride].toInt() and 0xFF) == i + 1 && (rom[p + i * stride + 2].toInt() and 0xFF) == anchors[i] }
            ) {
                read(rom, p, stride, moves)?.let { return it }
            }
            p++
        }
        return emptyMap()
    }

    private fun read(rom: ByteArray, at: Int, stride: Int, moves: Map<Int, MoveInfo>): Map<Int, MoveNumbers>? {
        var checked = 0
        var agree = 0
        val out = HashMap<Int, MoveNumbers>()
        for ((id, m) in moves) {
            val o = at + (id - 1) * stride
            if (id <= 0 || o + stride > rom.size) continue
            checked++
            if ((rom[o + 2].toInt() and 0xFF) == m.power) agree++
            val acc = rom[o + 4].toInt() and 0xFF
            out[id] = MoveNumbers((acc * 100 + 127) / 255, rom[o + 5].toInt() and 0xFF, null)
        }
        return out.takeIf { checked >= ANCHORS && agree >= checked * 0.9 }
    }

    private const val ANCHORS = 20
}
