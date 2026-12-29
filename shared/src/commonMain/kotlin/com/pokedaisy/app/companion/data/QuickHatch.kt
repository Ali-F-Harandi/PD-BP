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
/** FireRed Reignited v2.19.5: SaveBlock1's daycare at 0x30B4 (its longer item pocket moved it), its offspringPersonality a
 * u32, so the u8 stepCounter is 4 bytes past its two DaycareMons (its build's struct DayCare). Hatched headless: an Egg given
 * by giveegg, its cycles 0 and the counter at 254, one step on Route 1 gave "Huh?" and IS_EGG 0 after the scene. */
const val FIRERED_REIGNITED_DAYCARE_STEP_COUNTER = 0x31D0

/** SoulGold v1.2.1: SaveBlock1's daycare at 0x3000 (two 0x88-byte DaycareMons, offspringPersonality at 0x3110), its u32 stepCounter
 * hatching past 127 (P_EGG_CYCLE_LENGTH GEN_8), so [STEP_COUNTER_U32_NEXT_STEP] is past it too. Read off its
 * TryProduceOrHatchEgg (0x081183DC), which asks GetMonData for 55 (IS_EGG), 4 and 40 (FRIENDSHIP) of each 96-byte party
 * record. The older builds' code wasn't at hand to check. */
const val SOULGOLD_DAYCARE_STEP_COUNTER = 0x3114

/** Where the running ROM keeps the daycare's step counter in SaveBlock1, or null where HATCH isn't offered: retail
 * Emerald in every language (they share English's save layout; Kaizo and the randomized builds too), retail FireRed /
 * LeafGreen and Ruby / Sapphire but the Japanese carts (Ruby / Sapphire run as EMERALD under their own codes, LeafGreen as
 * FIRERED), not the hacks and rebuilds whose SaveBlock1 may have moved ([hack]: Legacy, Recharged, the FireRed hacks).
 * [inPlace]: a FireRed / Ruby / Sapphire hack edited in place that keeps retail's save ([QUICK_HATCH_HACKS]). */
fun quickHatchCounterOff(kind: GameKind?, gameCode: String, hack: Boolean, inPlace: Boolean = false, heartAndSoul: Boolean = false, reignited: Boolean = false, soulGold: Boolean = false): Int? = when {
    kind == GameKind.SOULGOLD -> SOULGOLD_DAYCARE_STEP_COUNTER.takeIf { soulGold && gameCode == "BPEE" }
    reignited -> FIRERED_REIGNITED_DAYCARE_STEP_COUNTER.takeIf { kind == GameKind.FIRERED && gameCode == "BPRE" }
    kind == GameKind.HEART_AND_SOUL -> HEART_AND_SOUL_DAYCARE_STEP_COUNTER.takeIf { heartAndSoul && gameCode == "BPEE" }
    kind == GameKind.FIRERED ->
        if ((!hack || inPlace) && (gameCode.startsWith("BPR") || gameCode.startsWith("BPG")) && !gameCode.endsWith("J")) FIRERED_DAYCARE_STEP_COUNTER
        else null
    kind != GameKind.EMERALD -> null
    !hack && gameCode.startsWith("BPE") -> EMERALD_DAYCARE_STEP_COUNTER
    (!hack || inPlace) && (gameCode.startsWith("AXV") || gameCode.startsWith("AXP")) && !gameCode.endsWith("J") ->
        RUBY_SAPPHIRE_DAYCARE_STEP_COUNTER
    else -> null
}

/** Hacks edited in place whose daycare is retail's, each hatched headless: Royal Sapphire v1.7 (retail Sapphire rev 1's
 * code and save, 2026-12-06); the second Light Platinum+ build (retail Ruby rev 0's daycare code byte for byte, 2026-12-16:
 * its own save's Egg, one step in Yellow Town gave "Huh?" and the hatch scene, IS_EGG 0 after it); Light Platinum without
 * the "+" patch (2026-12-22: the same); Phoenix Red v2.0 (FireRed rev 0's daycare code and SaveBlock1, 2026-12-20: an Egg given
 * by giveegg, one step on Route 1 gave "Huh?", the scene and the nickname question, IS_EGG 0 after it). */
private val QUICK_HATCH_HACKS: List<NativeConfig> by lazy {
    listOf(NATIVE_ROYAL_SAPPHIRE, NATIVE_LIGHT_PLATINUM_B, NATIVE_LIGHT_PLATINUM_ORIGINAL, NATIVE_PHOENIX_RED)
}

/** [quickHatchCounterOff] for the running ROM ([gameCode] its header's code, null before one is loaded). */
fun runningQuickHatchCounterOff(kind: GameKind?, gameCode: String?): Int? {
    val code = gameCode ?: return null
    return quickHatchCounterOff(
        kind, code, runningFireRedHack != null || runningEmeraldHack != null || emeraldLegacy,
        inPlace = QUICK_HATCH_HACKS.any { it === activeUnmarkedNativeConfig },
        // English Heart and Soul v2.0.6's own config: not the German build or Hasep (their save blocks weren't checked).
        heartAndSoul = activeUnmarkedNativeConfig === NATIVE_HEART_AND_SOUL,
        reignited = activeUnmarkedNativeConfig === NATIVE_FIRERED_REIGNITED,
        soulGold = activeUnmarkedNativeConfig === NATIVE_SOULGOLD_V1_2_1,
    )
}

/**
 * QUICK HATCH on the Gen 5 DS games (Black, White, Black 2, White 2: [GEN5_QUICK_HATCH_CARTS]): their step check hatches
 * the first party Egg with no cycles left (its friendship byte) on the player's next step, whatever the day care's step
 * counter says (the counter only paces the cycles' countdown). So HATCH is one write: the Egg's record in the live party
 * (the save image in RAM) with its friendship 0, re-encrypted with its new checksum ([gen4WithFriendship]). The hatch scene,
 * the nickname question and what the game sets after (friendship 120, the Pokédex) are the game's own.
 *
 * Played headless on Black 2 (2026-12-13, nds_dump): the lead made an Egg with 0 cycles gave "Oh?" and the hatch scene on
 * the next step, IS_EGG 0 and friendship 120 after it; with 5 cycles left nothing hatched.
 */
fun hatchGen5Soon(cfg: Gen5Config, calls: GameCalls, slot: Int, personality: Long, fieldFree: Boolean): HatchResult {
    if (!fieldFree) return HatchResult.NOT_NOW
    val img = gen5Image({ a, n -> calls.read(a, n) }, cfg)
    if (img < 0) return HatchResult.FAILED
    val party = img + cfg.partyOff
    val count = u32le(calls.read(party + 4, 4), 0).toInt()
    if (slot !in 0 until minOf(count, PARTY_SIZE)) return HatchResult.MOVED
    fun record(i: Int) = calls.read(party + 8 + i.toLong() * GEN5_MON_SIZE, GEN5_MON_SIZE)
    // An Egg ahead of it already at 0 would hatch in its place.
    for (i in 0 until slot) {
        val r = record(i)
        if (gen4RecordFacts(r)?.isEgg == true && gen4Friendship(r) == 0) return HatchResult.EGG_AHEAD
    }
    val r = record(slot)
    val facts = gen4RecordFacts(r) ?: return HatchResult.NOT_NOW   // the game has it decrypted right now
    if (facts.personality != personality) return HatchResult.MOVED
    if (!facts.isEgg) return HatchResult.NOT_EGG
    val hatched = gen4WithFriendship(r, 0) ?: return HatchResult.FAILED
    return if (calls.write(party + 8 + slot.toLong() * GEN5_MON_SIZE, hatched)) HatchResult.HATCHING else HatchResult.FAILED
}

/** The Gen 5 carts QUICK HATCH was played on (code + revision): Black 2 headless; Black, White and White 2 share its party
 * record, save image and step check ([hatchGen5Soon]). */
val GEN5_QUICK_HATCH_CARTS = setOf("IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0)

/**
 * QUICK HATCH on the Gen 4 DS games: where a cart keeps its day care in the save body ([Gen4Config.bodyOff]'s body:
 * struct Daycare, its u8 egg-cycle step counter at +0x1DC) and the dates its step check counts a cycle in 230 steps
 * instead of 255 (month * 100 + day, each game's own table: Daycare_GetEggCycleLength).
 */
class Gen4Hatch(val daycareOff: Int, val shortCycleDates: Set<Int>)

/**
 * Their step check (pokeplatinum's Daycare_Update, pokeheartgold's HandleDaycareStep) is Gen 3's: every step adds one to
 * the day care's counter, and only when it reaches the cycle length (255, or 230 on the cart's dates unless the clock has
 * a penalty, SystemData's GameTime.penaltyInMinutes) does it walk the party: each Egg with cycles left (its friendship)
 * loses one (two with a Flame Body / Magma Armor in the party; an Egg at fewer than that goes to 0), and the first Egg
 * already at 0 stops the walk and the hatch script starts, which hatches the party's first Egg at 0. So HATCH writes the
 * Egg's record in the save image in RAM with its friendship 0 (while the game isn't reading it, [DsCenter.Open.atRest]) and the counter one below the length
 * the game will use today. An Egg ahead that the walk would bring to 0 hatches in its place: [HatchResult.EGG_AHEAD].
 *
 * Played headless (2026-12-13, nds_dump) on US Platinum rev 1, HeartGold and SoulSilver (Diamond and Pearl rev 5 too): a party record made an
 * Egg at 0 cycles and the counter at 254 (their clock had a penalty, so 255): one step, "Oh?", the hatch scene and the
 * nickname question, IS_EGG 0 and friendship 120 after. Without the counter one step only moved it; at 5 cycles the cycle
 * ran (5 -> 4) and nothing hatched.
 */
fun hatchGen4Soon(cfg: Gen4Config, hatch: Gen4Hatch, calls: GameCalls, slot: Int, personality: Long, fieldFree: Boolean): HatchResult {
    if (!fieldFree) return HatchResult.NOT_NOW
    val ptr = u32le(calls.read(cfg.saveDataPtr, 4), 0)
    if (ptr !in 0x02000000L until 0x023E0000L) return HatchResult.FAILED
    val body = ptr + cfg.bodyOff
    val party = body + cfg.partyOff
    val count = u32le(calls.read(party + 4, 4), 0).toInt()
    if (slot !in 0 until minOf(count, PARTY_SIZE)) return HatchResult.MOVED
    // Each record opened the way the game has it now (DsCenter.open: one can be in plaintext, the frame ended in a read of it).
    val records = (0 until count.coerceAtMost(PARTY_SIZE)).map {
        DsCenter.open(calls.read(party + 8 + it.toLong() * GEN4_MON_SIZE, GEN4_MON_SIZE), gen5 = false)
    }
    fun friendship(o: DsCenter.Open) = o.blocks[o.block('A') + 0x0C].toInt() and 0xFF
    // Party_GetEggCyclesToSubtract: a hatched Pokémon with either ability.
    val toSubtract = if (records.any { o ->
            o != null && !o.isEgg && (o.blocks[o.block('A') + 0x0D].toInt() and 0xFF).let { it == ABILITY_FLAME_BODY || it == ABILITY_MAGMA_ARMOR }
        }) 2 else 1
    for (i in 0 until slot) {
        val o = records[i] ?: return HatchResult.NOT_NOW   // the game is changing it right now
        if (o.isEgg && friendship(o) <= toSubtract) return HatchResult.EGG_AHEAD
    }
    val o = records[slot] ?: return HatchResult.NOT_NOW
    if (o.personality != personality) return HatchResult.MOVED
    if (!o.isEgg) return HatchResult.NOT_EGG
    if (!o.atRest) return HatchResult.NOT_NOW
    o.blocks[o.block('A') + 0x0C] = 0
    val hatched = o.close()
    // SystemData's GameTime: its date's month / day words and the penalty after them.
    val time = calls.read(body + 0x18, 0x30)
    val date = u32le(time, 0).toInt() * 100 + u32le(time, 4).toInt()
    val length = if (u32le(time, 0x2C) == 0L && date in hatch.shortCycleDates) 230 else 255
    if (!calls.write(party + 8 + slot.toLong() * GEN4_MON_SIZE, hatched)) return HatchResult.FAILED
    return if (calls.write(body + hatch.daycareOff + 0x1DC, byteArrayOf((length - 1).toByte()))) HatchResult.HATCHING else HatchResult.FAILED
}

private const val ABILITY_MAGMA_ARMOR = 40
private const val ABILITY_FLAME_BODY = 49

/** The day care's place in each game's save body (after its Pokédex, SAVE_TABLE_ENTRY_DAYCARE), each counter read going
 * up one a step headless, and the dates of each cart's sEggCycleSpecialDates. Diamond / Pearl rev 5 keep theirs at 0x141C
 * and both hatched headless the same way (their SysInfo, so the date and penalty words, sit where Platinum's do); offered since
 * their field read (nds/pk_nds_field.cpp's DIAMOND_PEARL_US, 2026-12-18) tells HATCH when the field is free. */
private val PLATINUM_HATCH = Gen4Hatch(0x1654, setOf(112, 214, 303, 401, 501, 611, 707, 821, 907, 928, 1121, 1214))
private val DIAMOND_PEARL_HATCH = Gen4Hatch(0x141C, setOf(112, 214, 303, 401, 501, 611, 707, 821, 928, 1031, 1121, 1224, 1225))
private val HEARTGOLD_HATCH = Gen4Hatch(
    0x15FC, setOf(112, 214, 303, 401, 501, 611, 707, 821, 907, 928, 1031, 1121, 1214, 1224, 1225),
)

/** The Gen 4 carts QUICK HATCH was played on (code + revision), each with its day care ([hatchGen4Soon]). */
val GEN4_QUICK_HATCH_CARTS: Map<Pair<String, Int>, Gen4Hatch> = mapOf(
    ("CPUE" to 1) to PLATINUM_HATCH,
    ("IPKE" to 0) to HEARTGOLD_HATCH,
    ("IPGE" to 0) to HEARTGOLD_HATCH,
    // The same code ([DsBag.SAME_CODE_BUILDS]).
    ("CPUE" to 0) to PLATINUM_HATCH,
    ("CPUE" to 10) to PLATINUM_HATCH,
    ("IPKE" to 10) to HEARTGOLD_HATCH,
    ("IPGE" to 10) to HEARTGOLD_HATCH,
    ("ADAE" to 5) to DIAMOND_PEARL_HATCH,
    ("APAE" to 5) to DIAMOND_PEARL_HATCH,
    // Europe's English carts: the USA ones' code whole.
    ("ADAE" to 13) to DIAMOND_PEARL_HATCH,
    ("APAE" to 13) to DIAMOND_PEARL_HATCH,
    // Italian (2026-12-25): the same saves; an Egg hatched on each cart.
    ("CPUI" to 0) to PLATINUM_HATCH,
    ("ADAI" to 5) to DIAMOND_PEARL_HATCH,
    ("APAI" to 5) to DIAMOND_PEARL_HATCH,
    // French, Spanish and German (2026-12-27): the same again.
    ("ADAF" to 5) to DIAMOND_PEARL_HATCH,
    ("APAF" to 5) to DIAMOND_PEARL_HATCH,
    ("ADAS" to 5) to DIAMOND_PEARL_HATCH,
    ("APAS" to 5) to DIAMOND_PEARL_HATCH,
    ("ADAD" to 5) to DIAMOND_PEARL_HATCH,
    ("APAD" to 5) to DIAMOND_PEARL_HATCH,
    // Korean (2026-12-27).
    ("ADAK" to 0) to DIAMOND_PEARL_HATCH,
    ("APAK" to 0) to DIAMOND_PEARL_HATCH,
    // Japanese (2026-12-27): every revision here.
    ("ADAJ" to 0) to DIAMOND_PEARL_HATCH,
    ("ADAJ" to 5) to DIAMOND_PEARL_HATCH,
    ("APAJ" to 0) to DIAMOND_PEARL_HATCH,
    ("APAJ" to 1) to DIAMOND_PEARL_HATCH,
    ("APAJ" to 5) to DIAMOND_PEARL_HATCH,
    ("APAJ" to 6) to DIAMOND_PEARL_HATCH,
)

/**
 * Whether a Gen 5 game gets QUICK HATCH ([hatchGen5Soon]): one of [GEN5_QUICK_HATCH_CARTS] off a hack's header ([hack]), or
 * Boundless Black 2 ([boundless], its own code IMWE) on a build Black 2's helpers were tried on
 * ([BoundlessBlack2.gen5QolProven]): Black 2's save image, party and step check. Played headless on v1.0.9, v1.1.0 and the
 * Definitive Edition (2026-12-13, the Definitive Edition's save): the lead made an Egg at 0 cycles gave "Oh?" on the next
 * step (on the Definitive Edition the whole hatch scene, IS_EGG 0 and friendship 120 after); at 5 cycles nothing hatched.
 */
fun gen5QuickHatchOffered(code: String, rev: Int, hack: Boolean, boundless: BoundlessBlack2.Build? = null): Boolean =
    !hack && (code to rev) in GEN5_QUICK_HATCH_CARTS ||
        code == BoundlessBlack2.CODE && BoundlessBlack2.gen5QolProven(boundless)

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

private const val MON_DATA_PERSONALITY = 0
private const val MON_DATA_SANITY_IS_BAD_EGG = 4
/** One below the 255 TryProduceOrHatchEgg checks for: the next step reaches it. */
private const val STEP_COUNTER_NEXT_STEP = 254
/** The same for a u32 counter that hatches past 255, or sooner ([FieldItemFns.daycareCounterU32]). */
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
    val mon = (p.party + slot * p.monStride).toInt()
    if (g.call(p.getMonData, mon, MON_DATA_PERSONALITY) and 0xFFFFFFFFL != personality) return HatchResult.MOVED
    if (g.call(p.getMonData, mon, p.isEggField) == 0L) return HatchResult.NOT_EGG
    if (g.call(p.getMonData, mon, MON_DATA_SANITY_IS_BAD_EGG) != 0L) return HatchResult.NOT_EGG
    val friendship = p.friendshipField
    // TryProduceOrHatchEgg hatches the first Egg at 0 cycles in party order: one ahead of this one would hatch instead,
    // and this one wait another 255 steps. Refused before anything is written.
    for (i in 0 until slot) {
        val ahead = (p.party + i * p.monStride).toInt()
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
