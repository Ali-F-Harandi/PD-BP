package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.CenterResult
import com.pokedaisy.app.companion.data.HatchResult
import com.pokedaisy.app.companion.data.ItemUseResult
import com.pokedaisy.app.companion.data.MoveOrderResult
import com.pokedaisy.app.companion.data.PartySwapResult
import com.pokedaisy.app.companion.data.PartyTarget
import com.pokedaisy.app.companion.data.PartyTargets
import com.pokedaisy.app.companion.data.SlotVerdict
import com.pokedaisy.app.n3ds.N3dsBag.State
import com.pokedaisy.app.n3ds.N3dsBag.Write
import com.pokedaisy.app.n3ds.N3dsBag.isEgg
import com.pokedaisy.app.n3ds.N3dsBag.put16
import com.pokedaisy.app.n3ds.N3dsBag.u16

/**
 * The party's other changes in a 3DS game, the DS games' way (DsCenter, DsTm, DsPartyOrder) over [N3dsBag]'s records:
 * HEAL THE PARTY, RELEARN, FORGET and NICKNAME, a TM / HM from the bag, the moves' order and the party's. Pure: each answers
 * with its result and the bytes to write, which [N3dsSession] puts in on the free field.
 *
 * A party slot is two blocks of the game's heap, the stored record and the party stats, each behind the heap's own header:
 * two Pokémon trade places by trading what's in the blocks, never the bytes between them.
 */
object N3dsParty {
    class Edit<R>(val result: R, val writes: List<Write> = emptyList())

    private const val SPECIES = 0x08
    private const val TRAINER_ID = 0x0C
    private const val NICKNAME = 0x40
    private const val MOVES = 0x5A
    private const val PP = 0x62
    private const val PP_UPS = 0x66
    private const val IV_WORD = 0x74
    private const val OT_NAME = 0xB0
    private const val CYCLES = 0xCA
    private const val LANGUAGE = 0xE3
    private const val STATUS = 0xE8
    private const val HP = 0xF0
    private const val MAX_HP = 0xF2
    private const val MOVE_SURF = 57

    /** A name's most characters: twelve, six for a Japanese, Korean or Chinese Pokémon. */
    const val NAME_MAX = 12
    private val SHORT_NAMES = setOf(1, 8, 9, 10)

    private fun moves(p: ByteArray) = IntArray(4) { p.u16(MOVES + 2 * it) }
    fun maxPp(base: Int, ups: Int) = base + base / 5 * ups.coerceIn(0, 3)

    /** Slot [slot]'s record while it still holds [personality]; null = another one, or none. */
    private fun open(s: State, slot: Int, personality: Long): ByteArray? =
        if (slot !in s.slots || s.key(slot) != personality) null
        else Gen6Reader.decrypt(s.raw(slot))?.takeIf { it.u16(SPECIES) != 0 }

    fun heal(s: State, basePp: (Int) -> Int): Edit<CenterResult> {
        val writes = ArrayList<Write>()
        var any = false
        for (slot in s.slots) {
            // One that doesn't add up stops the whole heal before anything is written.
            val p = Gen6Reader.decrypt(s.raw(slot)) ?: return Edit(CenterResult.FAILED)
            if (p.u16(SPECIES) == 0) continue
            any = true
            if (isEgg(p)) continue
            val out = p.copyOf()
            out.put16(HP, p.u16(MAX_HP))
            for (i in 0 until 4) out[STATUS + i] = 0
            for ((i, m) in moves(p).withIndex()) if (m != 0) basePp(m).takeIf { it > 0 }?.let { out[PP + i] = maxPp(it, p[PP_UPS + i].toInt() and 0xFF).toByte() }
            writes += N3dsBag.monWrites(s, slot, out)
        }
        return Edit(if (any) CenterResult.OK else CenterResult.FAILED, writes)
    }

    /** [move] into [p]: its first empty place, or over [over], which must still be [forget] (0 = not checked) and none of
     * [keeps] (the HMs). [basePp]'s PP, no PP Ups; [keepPp]: no more than the move it replaces had left (a TM that never runs
     * out would refill PP for nothing; the games' own rule). Null = can't. */
    internal fun teach(p: ByteArray, move: Int, over: Int, basePp: Int, keeps: Set<Int>, forget: Int = 0, keepPp: Boolean = false): ByteArray? {
        val now = moves(p)
        if (move <= 0 || basePp <= 0 || move in now) return null
        val into = now.indexOf(0).takeIf { it >= 0 } ?: over.takeIf { it in 0..3 } ?: return null
        if (now[into] in keeps || now[into] != 0 && forget != 0 && now[into] != forget) return null
        val out = p.copyOf()
        out.put16(MOVES + 2 * into, move)
        out[PP + into] = (if (keepPp && now[into] != 0) minOf(basePp, p[PP + into].toInt() and 0xFF) else basePp).toByte()
        out[PP_UPS + into] = 0
        return out
    }

    /** The form of the party's [species] with [personality]; null = not there. */
    fun formOf(s: State, personality: Long, species: Int): Int? = s.slots.firstNotNullOfOrNull { slot ->
        open(s, slot, personality)?.takeIf { it.u16(SPECIES) == species }?.let { (it[0x1D].toInt() and 0xFF) ushr 3 }
    }

    /** The level-up [list]'s moves so far that aren't in [know]. */
    fun relearnable(list: List<Gen6Dex.LevelMove>, level: Int, know: Collection<Int>): List<Int> =
        list.filter { it.level <= level && it.move != 0 && it.move !in know }.map { it.move }.distinct()

    fun relearn(s: State, slot: Int, personality: Long, move: Int, over: Int, forget: Int, keeps: Set<Int>, basePp: (Int) -> Int): Edit<CenterResult> {
        val p = open(s, slot, personality) ?: return Edit(CenterResult.PARTY_CHANGED)
        if (isEgg(p)) return Edit(CenterResult.EGG)
        val out = teach(p, move, over, basePp(move), keeps, forget) ?: return Edit(CenterResult.PARTY_CHANGED)
        return Edit(CenterResult.OK, N3dsBag.monWrites(s, slot, out))
    }

    /** [hms]: the game's HM moves (none in Sun / Moon); the party's last SURF stays while it's one of them. */
    fun forget(s: State, slot: Int, personality: Long, index: Int, move: Int, hms: Set<Int>): Edit<CenterResult> {
        val p = open(s, slot, personality) ?: return Edit(CenterResult.PARTY_CHANGED)
        if (isEgg(p)) return Edit(CenterResult.EGG)
        val now = moves(p)
        if (index !in 0..3 || move == 0 || now[index] != move) return Edit(CenterResult.PARTY_CHANGED)
        if (now.count { it != 0 } <= 1) return Edit(CenterResult.LAST_MOVE)
        if (move == MOVE_SURF && move in hms && s.slots.none { o ->
                o != slot && Gen6Reader.decrypt(s.raw(o))?.let { it.u16(SPECIES) != 0 && !isEgg(it) && MOVE_SURF in moves(it) } == true
            }) return Edit(CenterResult.LAST_SURFER)
        val out = p.copyOf()
        for (i in index until 4) {
            out.put16(MOVES + 2 * i, if (i < 3) now[i + 1] else 0)
            out[PP + i] = if (i < 3) p[PP + i + 1] else 0
            out[PP_UPS + i] = if (i < 3) p[PP_UPS + i + 1] else 0
        }
        return Edit(CenterResult.OK, N3dsBag.monWrites(s, slot, out))
    }

    fun reorderMoves(s: State, slot: Int, personality: Long, from: Int, to: Int): Edit<MoveOrderResult> {
        if (from !in 0..3 || to !in 0..3) return Edit(MoveOrderResult.FAILED)
        val p = open(s, slot, personality) ?: return Edit(MoveOrderResult.CHANGED)
        val now = moves(p)
        if (isEgg(p) || now[from] == 0 || now[to] == 0) return Edit(MoveOrderResult.FAILED)
        val order = (0..3).toMutableList().also { it.add(to, it.removeAt(from)) }
        val out = p.copyOf()
        order.forEachIndexed { i, was ->
            out.put16(MOVES + 2 * i, now[was])
            out[PP + i] = p[PP + was]
            out[PP_UPS + i] = p[PP_UPS + was]
        }
        return Edit(MoveOrderResult.REORDERED, N3dsBag.monWrites(s, slot, out))
    }

    fun swap(s: State, a: Int, personalityA: Long, b: Int, personalityB: Long): Edit<PartySwapResult> {
        if (a == b) return Edit(PartySwapResult.FAILED)
        val pa = open(s, a, personalityA) ?: return Edit(PartySwapResult.FAILED)
        val pb = open(s, b, personalityB) ?: return Edit(PartySwapResult.FAILED)
        return Edit(PartySwapResult.SWAPPED, N3dsBag.monWrites(s, a, pb) + N3dsBag.monWrites(s, b, pa))
    }

    /** The games' own signs for male and female, in their private part of Unicode. */
    private val SIGNS = mapOf('♂' to '', '♀' to '', '\'' to '’')

    /** The game's text as the companion shows it. */
    fun shown(name: String): String = name.replace('', '♂').replace('', '♀')

    /**
     * NICKNAME: the Name Rater's rules (not an Egg, only one whose first trainer is the player: [trainerId] the ID and secret
     * ID, [trainerName] the name). [name] as [speciesName] takes the "nicknamed" bit off.
     */
    fun nickname(s: State, slot: Int, personality: Long, name: String, speciesName: String, trainerId: Int, trainerName: String): Edit<CenterResult> {
        val p = open(s, slot, personality) ?: return Edit(CenterResult.PARTY_CHANGED)
        if (isEgg(p)) return Edit(CenterResult.EGG)
        val ot = String(p, OT_NAME, 24, Charsets.UTF_16LE).substringBefore('\u0000')
        if (p.u16(TRAINER_ID) or (p.u16(TRAINER_ID + 2) shl 16) != trainerId || ot != trainerName) return Edit(CenterResult.TRADED)
        val most = if ((p[LANGUAGE].toInt() and 0xFF) in SHORT_NAMES) 6 else NAME_MAX
        if (name.isEmpty() || name.length > most) return Edit(CenterResult.FAILED)
        val out = p.copyOf()
        for (i in 0..NAME_MAX) out.put16(NICKNAME + 2 * i, name.getOrNull(i)?.let { SIGNS[it] ?: it }?.code ?: 0)
        val top = out[IV_WORD + 3].toInt() and 0x7F
        out[IV_WORD + 3] = (if (name != speciesName) top or 0x80 else top).toByte()
        return Edit(CenterResult.OK, N3dsBag.monWrites(s, slot, out))
    }

    /** QUICK HATCH: the Egg's cycles (its first trainer's friendship byte) to 0, so the game hatches it as the player walks on.
     * An Egg ahead of it already at 0 would hatch in its place. */
    fun hatch(s: State, slot: Int, personality: Long): Edit<HatchResult> {
        val p = open(s, slot, personality) ?: return Edit(HatchResult.MOVED)
        if (!isEgg(p)) return Edit(HatchResult.NOT_EGG)
        for (i in 0 until slot) Gen6Reader.decrypt(s.raw(i))?.let { if (isEgg(it) && it[CYCLES].toInt() == 0) return Edit(HatchResult.EGG_AHEAD) }
        return Edit(HatchResult.HATCHING, N3dsBag.monWrites(s, slot, p.copyOf().also { it[CYCLES] = 0 }))
    }

    /** Who can learn the machine's [move] ([able]: the cart's word for a species and form); one who knows four picks which goes,
     * never an HM's ([keeps]). */
    fun teachTargets(s: State, move: Int, keeps: Set<Int>, able: (Int, Int) -> Boolean): PartyTargets =
        N3dsBag.party(s) { slot, key, p ->
            val now = moves(p)
            val forget = if (0 in now) emptyList() else now.map { it !in keeps }
            PartyTarget(slot, key, p.u16(0x0A), when {
                isEgg(p) -> SlotVerdict.EGG
                move in now || !able(p.u16(SPECIES), (p[0x1D].toInt() and 0xFF) ushr 3) -> SlotVerdict.NO_EFFECT
                forget.isNotEmpty() && forget.none { it } -> SlotVerdict.NO_EFFECT
                else -> SlotVerdict.OK
            }, forget)
        }.copy(move = move)

    /** A TM / HM on [t]: the machines never run out in these games, so the bag stays as it is (but must hold it). */
    fun useMachine(s: State, item: Int, move: Int, t: PartyTarget, over: Int, forget: Int, keeps: Set<Int>,
                   able: (Int, Int) -> Boolean, basePp: (Int) -> Int): Edit<ItemUseResult> {
        val p = open(s, t.slot, t.personality) ?: return Edit(ItemUseResult.PARTY_CHANGED)
        if (isEgg(p) || !able(p.u16(SPECIES), (p[0x1D].toInt() and 0xFF) ushr 3)) return Edit(ItemUseResult.NO_EFFECT)
        if (!N3dsBag.holds(s, item)) return Edit(ItemUseResult.NONE_LEFT)
        val out = teach(p, move, over, basePp(move), keeps, forget, keepPp = true) ?: return Edit(ItemUseResult.NO_EFFECT)
        return Edit(ItemUseResult.USED, N3dsBag.monWrites(s, t.slot, out))
    }
}
