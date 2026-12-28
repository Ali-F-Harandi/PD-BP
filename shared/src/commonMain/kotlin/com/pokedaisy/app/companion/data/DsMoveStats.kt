package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile
import okio.Path.Companion.toPath

/**
 * The DS games' move stats for the move advice ([MoveAdvisor]): each move's accuracy, PP and priority from the player's
 * own cart (NdsArt writes them when it extracts the cart: 4 bytes a move id), and its effect from the original games'
 * table where the move is one of theirs (moves 1-354 kept their ids and what they do). A Gen 4 / 5 move has no effect name
 * here: a hit is scored on its power alone, and a status move gets no verdict ([MoveAdvisor.unsure]).
 *
 * The hacks that changed their moves but kept the retail engine's move records (Renegade Platinum, the Redux hacks, Boundless
 * Black 2, Blaze Black / Volt White, Heartfelt Gold, Sacred Gold / Storm Silver) have theirs read from their own cart as the
 * game starts ([hackStats]); Origin HeartGold's records are its own shape, so it gets none.
 */
object DsMoveStats {
    const val PLATINUM = "nds/platinum/moves.bin"
    const val DIAMOND = "nds/diamond/moves.bin"
    const val HEARTGOLD = "nds/heartgold/moves.bin"
    const val BLACK = "nds/black/moves.bin"
    const val BLACK2 = "nds/black2/moves.bin"

    /** The original games' moves: their effects stand for the DS's. */
    const val GEN3_MOVES = 354

    /** Never misses: Gen 5's records say 101 (Gen 4's 0, as [MoveStats] has it). */
    private const val GEN5_SURE_HIT = 101

    /** Each move's effect beside [PLATINUM] & co. (NdsArt, 4 bytes a move id: the record's u16 effect number, then Gen 5's
     *  hit count, its recoil / drain share as a signed byte; Gen 4's records have neither, 0). */
    const val EFFECTS_FILE = "move-effects.bin"

    /** Where [moves] ("nds/platinum/moves.bin") keeps its effects. */
    fun effectsPath(moves: String): String = moves.substringBeforeLast('/') + "/" + EFFECTS_FILE

    @Volatile private var loaded: Pair<String, ByteArray>? = null

    /** The running hack's move effects, read from its cart as the game starts ([NdsArt.readHackMoveEffects]); null on retail. */
    @Volatile var hackEffects: ByteArray? = null
    /** The running hack's accuracy, PP and priority, 4 bytes a move id as [PLATINUM]'s file ([NdsArt.readHackMoves]); null on retail. */
    @Volatile var hackStats: ByteArray? = null

    /** A hack that keeps the retail engine's move records ([hackStats]); Origin HeartGold's aren't. */
    private fun ownMoves(): Boolean = !originHeartGold && (renegadePlatinum || black2Redux || boundlessBlack2 || heartfeltGold || hgReloaded || sacredGold || blazeBlack)
    @Volatile private var effects: Pair<String, ByteArray?>? = null

    /** The running game's file, or null where there's no advice (not a DS game, a hack). */
    private fun path(): String? = when {
        renegadePlatinum || black2Redux || boundlessBlack2 || originHeartGold || heartfeltGold || hgReloaded || sacredGold || blazeBlack -> null
        activeGame == GameKind.PLATINUM -> if (diamondPearl) DIAMOND else PLATINUM
        activeGame.isHgss -> HEARTGOLD
        activeGame.isBw2 -> BLACK2
        activeGame.isGen5 -> BLACK
        else -> null
    }

    /** The running game's file under rom-art (NdsArt's folder), the key [loaded] keeps. */
    private fun file(): String? {
        val p = path() ?: return null
        return (NdsArt.dir ?: return null).div(p).toString()
    }

    /** The running game's stats as loaded ([load]); never reads the disk (composition reads these). */
    private fun bytes(): ByteArray? {
        if (ownMoves()) return hackStats
        val f = file() ?: return null
        return loaded?.takeIf { it.first == f }?.second
    }

    /** Reads the running game's files if they aren't loaded yet: IO only (MoveLearning's work calls it first). */
    fun load(): Boolean {
        if (ownMoves()) return hackStats != null
        val f = file() ?: return false
        if (effects?.first != f || effects?.second == null) effects = f to runCatching { effectsPath(f).toPath().readBytes() }.getOrNull()
        if (loaded?.first == f) return true
        val b = runCatching { f.toPath().readBytes() }.getOrNull() ?: return false
        loaded = f to b
        return true
    }

    /** A move's effect as its cart's record has it: [fx] null for a plain hit. */
    class Effect(val fx: MoveEffect?)

    /** [id]'s effect in the running DS game from its cart; null where the cart's effects weren't read ([load]). */
    fun effect(id: Int): Effect? {
        val b = when {
            originHeartGold -> null
            renegadePlatinum || black2Redux || boundlessBlack2 || heartfeltGold || hgReloaded || sacredGold || blazeBlack -> hackEffects
            else -> file()?.let { f -> effects?.takeIf { it.first == f }?.second }
        } ?: return null
        if (id <= 0 || id * 4 + 3 >= b.size) return null
        val effect = (b[id * 4].toInt() and 0xFF) or ((b[id * 4 + 1].toInt() and 0xFF) shl 8)
        val hits = b[id * 4 + 2].toInt() and 0xFF
        val drain = b[id * 4 + 3].toInt()
        // The critical stage isn't kept: Storm Throw and its kind are told by their effect number.
        return Effect(dsMoveEffect(effect, hits, drain))
    }

    /** Whether the running game can have them (a retail DS cart, or a hack whose own were read: no disk read). */
    fun known(): Boolean = path() != null || ownMoves() && hackStats != null

    /** [id]'s stats in the running DS game; null where there are none. */
    fun stats(id: Int): MoveStats? {
        val b = bytes() ?: return null
        if (id <= 0 || id * 4 + 3 >= b.size) return null
        val acc = b[id * 4].toInt() and 0xFF
        val pp = b[id * 4 + 1].toInt() and 0xFF
        if (pp == 0) return null
        val gen3 = if (id <= GEN3_MOVES) vanillaMoveStats.getOrNull(id) else null
        return MoveStats(
            effect = gen3?.effect ?: "",
            accuracy = if (activeGame.isGen5 && acc >= GEN5_SURE_HIT) 0 else acc,
            pp = pp,
            effectChance = gen3?.effectChance ?: 0,
            priority = b[id * 4 + 2].toInt(),
        )
    }

    /** The DS games keep a category on each move ([moveKind]): physical unless it's one of the special ones. */
    fun physical(id: Int): Boolean = id !in dsSpecialMoves
}
