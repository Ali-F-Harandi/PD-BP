package com.pokedaisy.app.companion.data

/**
 * QUICK HATCH (a GAMEPLAY setting, off by default): an Egg in the party hatches on the player's next step, the game's own
 * way. daycare.c's TryProduceOrHatchEgg runs on every step the player takes (field_control_avatar.c's
 * TryStartStepCountScript): it adds one to SaveBlock1's daycare.stepCounter and, when that reaches 255, walks the party
 * in order: each Egg with cycles left (the count lives in MON_DATA_FRIENDSHIP) loses one (two when a party Pokémon has
 * Flame Body or Magma Armor, GetEggCyclesToSubtract), and the first Egg already at 0 stops the walk and starts
 * EventScript_EggHatch ("Huh?", the hatch scene, the nickname question). So HATCH sets the Egg's count to 0 through the
 * game's SetMonData (it re-encrypts the box and fixes its checksum) and the counter to 254. The hatch, its Pokédex entry
 * and the HATCHED EGGS game stat are the game's own. Only the Eggs ahead of it in the party lose their cycle early (the
 * walk stops at it, so the ones after it keep theirs), and an Egg ahead already at 0 would hatch in its place: HATCH
 * refuses then ([HatchResult.EGG_AHEAD]) and that Egg's own HATCH goes first.
 *
 * Checked headless on retail English Emerald (2026-11-12, mgba_dump): the lead made an Egg with 20 cycles (SetMonData
 * IS_EGG / FRIENDSHIP), then these two writes; one step on Route 101 gave "Huh?" and the hatch scene, IS_EGG 0 after it.
 * Without them, three steps took the counter 0x3D -> 0x40 and nothing hatched.
 *
 * Ruby / Sapphire keep it at 0x30B6 (pret's global.h: daycare 0x2F9C, DayCareStepCountersEtc.eggCycleStepsRemaining;
 * linkBattleRecords 0x30B8), in the static gSaveBlock1. Checked headless on retail English Sapphire rev 1 and rev 2 and Royal
 * Sapphire v1.7 (2026-12-06, the same save): the byte went up one a step, then the lead made an Egg the same way and these
 * two writes, and one step gave "Huh?", the hatch scene and the nickname question, IS_EGG 0 after it.
 * Ruby rev 0 the same (2026-12-06, the Sapphire save loads in it).
 *
 * FireRed / LeafGreen keep it at 0x309A (daycare 0x2F80, giftRibbons 0x309C), behind gSaveBlock1Ptr. Checked headless on
 * retail English FireRed rev 0 and LeafGreen rev 0 (2026-12-06): no save on hand, so a new game was played to the
 * bedroom and given a Pokemon by the game's own `givemon` script; the byte went up one a step, and the same Egg and two
 * writes hatched it on the next step (the scene, the nickname question, IS_EGG 0). Their revisions and languages share
 * the save layout (the English saves load in every port). Not the Japanese FireRed, LeafGreen, Ruby or Sapphire, whose save blocks
 * weren't checked.
 */
const val EMERALD_DAYCARE_STEP_COUNTER = 0x314C
const val RUBY_SAPPHIRE_DAYCARE_STEP_COUNTER = 0x30B6
const val FIRERED_DAYCARE_STEP_COUNTER = 0x309A
/** Heart and Soul v2.0.6: SaveBlock1's daycare at 0x3750 (its source's struct DayCare: two 0x88-byte DaycareMons, then
 * offspringPersonality), the u32 stepCounter after them ([FieldItemFns.daycareCounterU32]); read off ShouldEggHatch's
 * literal pool at 0x08104E60 too. */
const val HEART_AND_SOUL_DAYCARE_STEP_COUNTER = 0x386C

/** Where the running ROM keeps the daycare's step counter in SaveBlock1, or null where HATCH isn't offered: retail
 * Emerald in every language (they share English's save layout; Kaizo and the randomized builds too), retail FireRed /
 * LeafGreen and Ruby / Sapphire but the Japanese carts (Ruby / Sapphire run as EMERALD under their own codes, LeafGreen as
 * FIRERED), not the hacks and rebuilds whose SaveBlock1 may have moved ([hack]: Legacy, Recharged, the FireRed hacks).
 * [inPlace]: a Ruby / Sapphire hack edited in place that keeps retail's save ([QUICK_HATCH_HACKS]). */
fun quickHatchCounterOff(kind: GameKind?, gameCode: String, hack: Boolean, inPlace: Boolean = false, heartAndSoul: Boolean = false): Int? = when {
    kind == GameKind.HEART_AND_SOUL -> HEART_AND_SOUL_DAYCARE_STEP_COUNTER.takeIf { heartAndSoul && gameCode == "BPEE" }
    kind == GameKind.FIRERED ->
        if (!hack && (gameCode.startsWith("BPR") || gameCode.startsWith("BPG")) && !gameCode.endsWith("J")) FIRERED_DAYCARE_STEP_COUNTER
        else null
    kind != GameKind.EMERALD -> null
    !hack && gameCode.startsWith("BPE") -> EMERALD_DAYCARE_STEP_COUNTER
    (!hack || inPlace) && (gameCode.startsWith("AXV") || gameCode.startsWith("AXP")) && !gameCode.endsWith("J") ->
        RUBY_SAPPHIRE_DAYCARE_STEP_COUNTER
    else -> null
}

/** Hacks edited in place whose daycare is retail's, each hatched headless: Royal Sapphire v1.7 (retail Sapphire rev 1's
 * code and save, 2026-12-06). */
private val QUICK_HATCH_HACKS: List<NativeConfig> by lazy { listOf(NATIVE_ROYAL_SAPPHIRE) }

/** [quickHatchCounterOff] for the running ROM ([gameCode] its header's code, null before one is loaded). */
fun runningQuickHatchCounterOff(kind: GameKind?, gameCode: String?): Int? {
    val code = gameCode ?: return null
    return quickHatchCounterOff(
        kind, code, runningFireRedHack != null || runningEmeraldHack != null || emeraldLegacy,
        inPlace = QUICK_HATCH_HACKS.any { it === activeUnmarkedNativeConfig },
        // English Heart and Soul v2.0.6's own config: not the German build or Hasep (their save blocks weren't checked).
        heartAndSoul = activeUnmarkedNativeConfig === NATIVE_HEART_AND_SOUL,
    )
}

enum class HatchResult {
    /** The Egg hatches on the player's next step. */
    HATCHING,
    /** Not on the free field right now (a menu, a script, a battle). */
    NOT_NOW,
    /** The Pokémon in that slot isn't an Egg (or is a Bad Egg, which never hatches). */
    NOT_EGG,
    /** The party changed under the summary (the Egg isn't in that slot any more). */
    MOVED,
    /** An Egg higher in the party is at 0 cycles: the game's walk would hatch that one instead. */
    EGG_AHEAD,
    FAILED,
}

private const val MON_SIZE = 100
private const val MON_DATA_PERSONALITY = 0
private const val MON_DATA_SANITY_IS_BAD_EGG = 4
private const val MON_DATA_FRIENDSHIP = 32
/** One below the 255 TryProduceOrHatchEgg checks for: the next step reaches it. */
private const val STEP_COUNTER_NEXT_STEP = 254
/** The same for a u32 counter that hatches past 255 ([FieldItemFns.daycareCounterU32]). */
private const val STEP_COUNTER_U32_NEXT_STEP = 255
private const val EWRAM_FIRST = 0x02000000L
private const val EWRAM_LAST = 0x0203FFFFL

/**
 * Makes party slot [slot] ([personality]), an Egg, hatch on the next step: its egg cycles to 0, the daycare's step counter
 * ([counterOff] into SaveBlock1, whose pointer is [saveBlock1Ptr] - or SaveBlock1 itself when [staticSaveBlocks]) to 254.
 * Only on the free field, like the bag's USE. Emu thread.
 */
fun hatchSoon(
    fns: FieldItemFns, saveBlock1Ptr: Long, staticSaveBlocks: Boolean, counterOff: Int,
    slot: Int, personality: Long, busy: Boolean, g: GameCalls,
): HatchResult = runCatching {
    val p = fns.party ?: return HatchResult.FAILED
    if (!fieldItemCodeMatches(fns, g::read)) return HatchResult.FAILED
    if (busy || g.call(fns.fieldControlsLocked) != 0L) return HatchResult.NOT_NOW
    val count = g.read(p.partyCount, 1)[0].toInt() and 0xFF
    if (slot !in 0 until count.coerceAtMost(6)) return HatchResult.MOVED
    val mon = (p.party + slot * MON_SIZE).toInt()
    if (g.call(p.getMonData, mon, MON_DATA_PERSONALITY) and 0xFFFFFFFFL != personality) return HatchResult.MOVED
    if (g.call(p.getMonData, mon, p.isEggField) == 0L) return HatchResult.NOT_EGG
    if (g.call(p.getMonData, mon, MON_DATA_SANITY_IS_BAD_EGG) != 0L) return HatchResult.NOT_EGG
    val friendship = MON_DATA_FRIENDSHIP + p.monFieldShift
    // TryProduceOrHatchEgg hatches the first Egg at 0 cycles in party order: one ahead of this one would hatch instead,
    // and this one wait another 255 steps. Refused before anything is written.
    for (i in 0 until slot) {
        val ahead = (p.party + i * MON_SIZE).toInt()
        if (g.call(p.getMonData, ahead, p.isEggField) == 0L) continue
        if (g.call(p.getMonData, ahead, MON_DATA_SANITY_IS_BAD_EGG) != 0L) continue
        if (g.call(p.getMonData, ahead, friendship) == 0L) return HatchResult.EGG_AHEAD
    }
    val base = if (staticSaveBlocks) saveBlock1Ptr else u32le(g.read(saveBlock1Ptr, 4), 0)
    val counter = base + counterOff
    if (base < EWRAM_FIRST || counter > EWRAM_LAST) return HatchResult.FAILED
    // The Egg's cycles to 0: SetMonData reads the value through a pointer, a byte for FRIENDSHIP.
    val before = g.read(p.scratch, 2)
    if (!g.write(p.scratch, byteArrayOf(0, 0))) return HatchResult.FAILED
    g.call(p.setMonData, mon, friendship, p.scratch.toInt())
    g.write(p.scratch, before)
    if (g.call(p.getMonData, mon, friendship) != 0L) return HatchResult.FAILED
    if (fns.daycareCounterU32) {
        if (counter % 4 != 0L || counter + 3 > EWRAM_LAST) return HatchResult.FAILED
        if (!g.write(counter, byteArrayOf(STEP_COUNTER_U32_NEXT_STEP.toByte(), 0, 0, 0))) return HatchResult.FAILED
        if (u32le(g.read(counter, 4), 0) != STEP_COUNTER_U32_NEXT_STEP.toLong()) return HatchResult.FAILED
        return HatchResult.HATCHING
    }
    if (!g.write(counter, byteArrayOf(STEP_COUNTER_NEXT_STEP.toByte()))) return HatchResult.FAILED
    if (g.read(counter, 1)[0].toInt() and 0xFF != STEP_COUNTER_NEXT_STEP) return HatchResult.FAILED
    HatchResult.HATCHING
}.getOrDefault(HatchResult.FAILED)
