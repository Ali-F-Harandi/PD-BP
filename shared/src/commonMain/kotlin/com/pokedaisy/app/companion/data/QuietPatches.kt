package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * LOW HP BEEP and FIELD POISON (SETTINGS > GAMEPLAY): two of the games' habits turned off by one small patch each, game
 * options like INSTANT TEXT (the engine's applyTmPatch, all or none each).
 *
 *  - [beep]: battle_gfx_sfx_util.c's HandleLowHpMusicChange plays SE_LOW_HEALTH when the player's battler drops into the
 *    red (`movs r0, #SE_LOW_HEALTH; bl PlaySE`); its `bl` becomes two `nop`s. Every other use of the sound is
 *    `m4aSongNumStop` (stopping it), left alone, so nothing starts the loop.
 *  - [poison]: field_control_avatar.c's UpdatePoisonStepCounter calls DoPoisonFieldEffect every 4 (Emerald) / 5 (FireRed)
 *    steps; that call becomes `movs r0, #0` (FLDPSN_NONE), so no HP is lost on the field, no flash, no faint. In battle
 *    poison works as ever.
 *
 * Found by agbcc's code (FireRed / LeafGreen / Emerald / Ruby / Sapphire and the hacks on it); played headless on FireRed
 * rev 1 and Emerald. FIELD POISON also by gcc's ([poisonNewer]: the expansion on the Gen 3 rule, Heart and Soul,
 * Dreamstone Mysteries, Platinum Emerald).
 */
object QuietPatches {
    /** The DS carts LOW HP BEEP OFF was played on (code to revision): Platinum (USA, rev 1), HeartGold and SoulSilver
     * (USA), Black, White, Black 2 and White 2 (USA / Europe), whose battle's red-gauge check pk_nds_field.cpp's
     * pk_nds_low_hp_quiet_tick patches while it's loaded. Gen 5 has no field poison damage, so FIELD POISON has nothing to
     * turn off there. */
    val DS_BEEP_CARTS = setOf("CPUE" to 1, "IPKE" to 0, "IPGE" to 0, "IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0) + DsBag.SAME_CODE_BUILDS

    /** Whether a DS game has LOW HP BEEP OFF: one of [DS_BEEP_CARTS] (on every DS core), and not a hack on a retail header
     * ([hack]: its battle code isn't proven the retail cart's). Boundless Black 2 ([boundless], its own code IMWE): the
     * builds Black 2's helpers were tried on ([BoundlessBlack2.gen5QolProven]), whose battle overlay 168 keeps the sound
     * manager byte for byte at Black 2's address; played headless on v1.0.9, v1.1.0 and the Definitive Edition
     * (2026-12-13): the lead at 3 / 24 HP into a wild battle, the low-HP sound player started without the patch, not with
     * it, nor at full HP. */
    fun dsBeepFind(code: String, rev: Int, hack: Boolean, boundless: BoundlessBlack2.Build? = null): Boolean =
        !hack && (code to rev) in DS_BEEP_CARTS || code == BoundlessBlack2.CODE && BoundlessBlack2.gen5QolProven(boundless)

    /** The DS carts FIELD POISON OFF was played on (code to revision): Platinum (USA, rev 1), HeartGold and SoulSilver
     * (USA), whose field step pk_nds_field.cpp's pk_nds_field_poison_quiet_tick keeps from the poison damage while the field's
     * code is loaded. */
    val DS_POISON_CARTS = setOf("CPUE" to 1, "IPKE" to 0, "IPGE" to 0) + DsBag.SAME_CODE_BUILDS

    /** Whether a DS game has FIELD POISON OFF: one of [DS_POISON_CARTS] (on every DS core), and not a hack on a retail header. */
    fun dsPoisonFind(code: String, rev: Int, hack: Boolean): Boolean =
        !hack && (code to rev) in DS_POISON_CARTS

    class Found(val beep: InstantText.Patch?, val poison: InstantText.Patch?)

    private const val ROM_BASE = 0x08000000L
    /** SE_LOW_HEALTH in each song table: FireRed / LeafGreen's, Emerald / Ruby / Sapphire's. */
    private val LOW_HEALTH_SE = intArrayOf(83, 90)
    private val NOP2 = byteArrayOf(0xC0.toByte(), 0x46, 0xC0.toByte(), 0x46)
    /** `movs r0, #0; nop`: DoPoisonFieldEffect's FLDPSN_NONE. */
    private val NO_POISON = byteArrayOf(0x00, 0x20, 0xC0.toByte(), 0x46)

    private val cache = HashMap<String, Found?>()
    private val lock = SynchronizedObject()

    /** What [rom] has (either can be null), or null for neither. Reads the file (a window at a time): off the UI thread;
     * cached per file. */
    fun find(rom: Path): Found? {
        val key = fileKey(rom)
        synchronized(lock) { if (key in cache) return cache[key] }
        val found = runCatching { withRomFile(rom) { find(FileLittleEndian(it)) } }.getOrNull()
        synchronized(lock) { cache[key] = found }
        return found
    }

    fun find(rom: LittleEndianReader): Found? {
        val beep = beep(rom)
        val poison = poison(rom)
        return if (beep == null && poison == null) null else Found(beep, poison)
    }

    /**
     * At a game kit's places ([com.pokedaisy.app.companion.kits.KitFeatures]): [beepAt] the `movs r0, #SE_LOW_HEALTH` of
     * the low-HP PlaySE call, [poisonAt] UpdatePoisonStepCounter's DoPoisonFieldEffect `bl` (its switch after it); either
     * one not given is searched for as [find] does.
     */
    fun findAt(rom: LittleEndianReader, beepAt: Int?, poisonAt: Int?): Found? {
        val beep = if (beepAt == null) beep(rom) else beepAt.takeIf { o ->
            o >= 0 && o % 2 == 0 && o + 6 <= rom.limit() && LOW_HEALTH_SE.any { half(rom, o) == 0x2000 or it } && blTarget(rom, o + 2) != null
        }?.let { o -> InstantText.Patch(listOf(InstantText.Write(ROM_BASE + o + 2, ByteArray(4) { rom.get(o + 2 + it) }, NOP2))) }
        val poison = if (poisonAt == null) poison(rom) else poisonAt.takeIf { o ->
            o >= 0 && o % 2 == 0 && o + 14 <= rom.limit() && blTarget(rom, o) != null && poisonSwitch(rom, o)
        }?.let { o -> InstantText.Patch(listOf(InstantText.Write(ROM_BASE + o, ByteArray(4) { rom.get(o + it) }, NO_POISON))) }
        return if (beep == null && poison == null) null else Found(beep, poison)
    }

    /** The one `movs r0, #SE_LOW_HEALTH; bl X` whose X no other such call shares (the rest: m4aSongNumStop, 4 or more). */
    private fun beep(rom: LittleEndianReader): InstantText.Patch? {
        for (se in LOW_HEALTH_SE) {
            val sites = ArrayList<Pair<Int, Int>>()
            var i = 0
            val end = rom.limit() - 6
            while (i < end) {
                if (half(rom, i) == (0x2000 or se)) blTarget(rom, i + 2)?.let { sites += i + 2 to it }
                i += 2
            }
            val byTarget = sites.groupBy { it.second }
            val stops = byTarget.values.maxOfOrNull { it.size } ?: 0
            val lone = byTarget.values.filter { it.size == 1 }
            if (stops >= 4 && lone.size == 1) {
                val at = lone[0][0].first
                return InstantText.Patch(listOf(InstantText.Write(ROM_BASE + at, ByteArray(4) { rom.get(at + it) }, NOP2)))
            }
        }
        return null
    }

    /** UpdatePoisonStepCounter's DoPoisonFieldEffect call: after `ldrb r0, [r0, #0x17]; cmp r0, #MAP_TYPE_SECRET_BASE; beq`,
     * the first `bl` followed by its switch (`cmp r0, #1; beq; cmp r0, #1; ble; cmp r0, #2`). Exactly one in the ROM. */
    private fun poison(rom: LittleEndianReader): InstantText.Patch? {
        var at = -1
        var i = 0
        val end = rom.limit() - 0x50
        while (i < end) {
            if (half(rom, i) == 0x7DC0 && half(rom, i + 2) == 0x2809 && (half(rom, i + 4) and 0xFF00) == 0xD000) {
                for (o in i + 6 until i + 0x40 step 2) {
                    if (blTarget(rom, o) == null) continue
                    if (poisonSwitch(rom, o)) {
                        if (at >= 0) return null
                        at = o
                        break
                    }
                }
            }
            i += 2
        }
        if (at < 0) return poisonNewer(rom)
        return InstantText.Patch(listOf(InstantText.Write(ROM_BASE + at, ByteArray(4) { rom.get(at + it) }, NO_POISON)))
    }

    /**
     * gcc's build of the same (pokeemerald-expansion with OW_POISON_DAMAGE below Gen 5, UpdatePoisonStepCounter inlined
     * into its caller): `ldrb rA, [rA, #0x17]; cmp rA, #MAP_TYPE_SECRET_BASE; beq` (gMapHeader.mapType), the step
     * counter's `% 4` (`movs rN, #3`), then a branch to `bl DoPoisonFieldEffect; cmp r0, #FLDPSN_FNT; b<cond>`. That `bl`
     * becomes `movs r0, #0` like agbcc's: no HP lost, no flash, no faint. Exactly one in the ROM, else nothing. Heart and
     * Soul v2.0.6: 0x08137890 (its source's field_control_avatar.c; walked headless with a poisoned party, docs/ROM_FEATURES.md);
     * Dreamstone Mysteries 0x08125E4C and Platinum Emerald v0.52.1 0x081058CC (each walked headless the same way).
     * Not inlined (Modern Emerald v3.6, `make modern`): `cmp rA, #9; bne`, the `% 4`, then the `bl` in place followed by
     * `subs r0, #FLDPSN_FNT; negs; adcs` (r0 == 2); 0x08106506 there, walked headless the same way.
     */
    private fun poisonNewer(rom: LittleEndianReader): InstantText.Patch? {
        var at = -1
        var i = 0
        val end = rom.limit() - 0x40
        while (i < end) {
            val h = half(rom, i)
            // ldrb rA, [rA, #0x17]; cmp rA, #9; beq
            val ra = h and 7
            if (h and 0xFFC0 == 0x7DC0 && (h shr 3) and 7 == ra && half(rom, i + 2) == (0x2809 or (ra shl 8)) &&
                (half(rom, i + 4) and 0xFE00) == 0xD000
            ) {
                var mod4 = false
                for (o in i + 6 until i + 0x30 step 2) {
                    val x = half(rom, o)
                    if (x and 0xF8FF == 0x2003) mod4 = true
                    if (!mod4) continue
                    // The call in place: `bl DoPoisonFieldEffect; subs r0, #2; negs rB, r0` (gcc's r0 == FLDPSN_FNT).
                    if (blTarget(rom, o) != null && half(rom, o + 4) == 0x3802 && (half(rom, o + 6) and 0xFFF8) == 0x4240) {
                        if (at >= 0 && at != o) return null
                        at = o
                        break
                    }
                    val target = when {
                        x and 0xF800 == 0xE000 -> o + 4 + (((x and 0x7FF) xor 0x400) - 0x400) * 2
                        x and 0xF000 == 0xD000 && x and 0x0F00 < 0x0E00 -> o + 4 + (((x and 0xFF) xor 0x80) - 0x80) * 2
                        else -> continue
                    }
                    if (target < 0 || target + 8 > rom.limit()) continue
                    if (blTarget(rom, target) != null && half(rom, target + 4) == 0x2802 && (half(rom, target + 6) and 0xF000) == 0xD000) {
                        if (at >= 0 && at != target) return null
                        at = target
                        break
                    }
                }
            }
            i += 2
        }
        if (at < 0) return null
        return InstantText.Patch(listOf(InstantText.Write(ROM_BASE + at, ByteArray(4) { rom.get(at + it) }, NO_POISON)))
    }

    /** The switch after the `bl` at [o]: `cmp r0, #1; beq; cmp r0, #1; ble; cmp r0, #2`. */
    private fun poisonSwitch(rom: LittleEndianReader, o: Int) =
        half(rom, o + 4) == 0x2801 && (half(rom, o + 6) and 0xFF00) == 0xD000 && half(rom, o + 8) == 0x2801 &&
            (half(rom, o + 10) and 0xFF00) == 0xDD00 && half(rom, o + 12) == 0x2802

    private fun half(rom: LittleEndianReader, at: Int) = rom.getShort(at).toInt() and 0xFFFF

    private fun blTarget(rom: LittleEndianReader, at: Int): Int? {
        val h1 = half(rom, at)
        val h2 = half(rom, at + 2)
        if (h1 and 0xF800 != 0xF000 || h2 and 0xF800 != 0xF800) return null
        var hi = h1 and 0x7FF
        if (hi and 0x400 != 0) hi -= 0x800
        return at + 4 + (hi shl 12) + ((h2 and 0x7FF) shl 1)
    }
}
