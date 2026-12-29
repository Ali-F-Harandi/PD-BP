package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * LEVEL CAP (SETTINGS > GAMEPLAY): no Pokémon goes past the next boss's top level, as the hard-mode hacks do. The cap is
 * the highest level on the team of the first boss NEXT BOSS lists ([next]), so it rises with each badge; with every boss
 * beaten there is none.
 *
 * Gen 3's getexp (battle_script_commands.c's Cmd_getexp) already stops a Pokémon at MAX_LEVEL twice, and the cap is those
 * two checks turned into "the cap or above" ([sites]):
 *  - case 2, before the "gained N EXP" message: a level-100 Pokémon gets nothing, no message, no EVs (`cmp r0, #100; bne`,
 *    or Emerald Legacy's `beq` the other way round) - now one at the cap or past it.
 *  - case 3, before each EXP step: Task_GiveExpToMon gives EXP one level at a time (exactly the next level's EXP, the rest
 *    handed back), and getexp asks again before giving the rest (`cmp r0, #100; beq`). So a Pokémon that reaches the cap
 *    mid-win stops there, with that level's EXP; the rest of the win is dropped.
 * The `cmp`'s 100 becomes the cap and `bne` / `beq` become `bcc` / `bcs`. Items that raise a level and the day care aren't
 * getexp: they still work.
 *
 * Found in agbcc's getexp ([ExpShare.getexp], so only where the game runs it): FireRed / LeafGreen / Emerald / Ruby / Sapphire
 * in every language and the hacks on that code. Patched with the other game options ([com.pokedaisy.app.EmulatorEngine]'s
 * applyTmPatch), again whenever the cap moves. Played headless on FireRed rev 1 and Emerald.
 *
 * The Game Boy games ([Found.writer], found by [GbGamePatches.levelCap]) have no such checks per level: Gen 1's GainExperience and
 * Gen 2's GiveExperiencePoints add the whole win and then cut the EXP down to MAX_LEVEL's. So a Pokémon at the cap or past it
 * is skipped where the loop checks its HP (no EXP, no stat EXP, no message, as Gen 3's case 2), and the cut is at the cap's
 * level instead of 100 (Gen 2's EXP bar too): one below the cap stops there with that level's EXP. Their NEXT BOSS comes from
 * the guide's own world ([GameGuide.world]), not the GBA tables.
 */
object LevelCap {
    /** A `cmp r0, #100` + its branch: where ([addr]), the 4 bytes now, and whether the branch skips (beq) or goes on (bne)
     * when the level is 100. */
    class Site(val addr: Long, val expect: ByteArray, val skipsOnEqual: Boolean)

    /** [sites]: Gen 3's two checks; [writer]: a game's own writes for a cap instead (a Game Boy cart's hook, trampoline and
     * MAX_LEVEL cuts; a gcc build's challenge cap, [findChallengeCap]); [ds]: a DS game's, whose battle code its native side
     * patches itself (pk_nds_field.cpp's pk_nds_level_cap_tick). */
    class Found(val sites: List<Site>, val ds: Boolean = false, val writer: ((Int) -> List<InstantText.Write>)? = null)

    /** The DS games whose battle EXP checks are known (Platinum rev 1, HeartGold / SoulSilver, Black / White / Black 2 /
     * White 2, US / Europe), on every DS core; null = N/A (a hack keeping retail's header, another cart). */
    fun dsFind(code: String, rev: Int, hack: Boolean): Found? = when {
        hack -> null
        code == "CPUE" && rev == 1 || rev == 0 && code in setOf("IPKE", "IPGE", "IRBO", "IRAO", "IREO", "IRDO") ||
            (code to rev) in DsBag.SAME_CODE_BUILDS -> Found(emptyList(), ds = true)
        else -> null
    }

    /** The cap now: [level], from [boss]'s team (its title as the guide has it). */
    data class Cap(val level: Int, val boss: String)

    private const val ROM_BASE = 0x08000000L
    private const val BODY = 0x900
    private const val MAX_LEVEL = 100
    private const val MON_DATA_LEVEL = 0x38

    private val cache = HashMap<String, Found?>()

    private val lock = SynchronizedObject()

    /** What [rom] has, or null. Reads the file (a window at a time): off the UI thread; cached per file. */
    fun find(rom: Path): Found? {
        val key = fileKey(rom)
        synchronized(lock) { if (key in cache) return cache[key] }
        val found = runCatching {
            withRomFile(rom) { find(FileLittleEndian(it)) }
        }.getOrNull()
        synchronized(lock) { cache[key] = found }
        return found
    }

    /** [at] = Cmd_getexp's ROM offset from a game kit ([com.pokedaisy.app.companion.kits.KitFeatures]), else searched. */
    fun find(rom: LittleEndianReader, at: Int? = null): Found? {
        val c = ExpShare.getexp(rom, at) ?: return if (at == null) findChallengeCap(rom) ?: findPartyLevelCap(rom) ?: findSoulGold(rom) else null
        return getexpChecks(rom, c) ?: if (at == null) findPartyLevelCap(rom) else null
    }

    /** getexp's two `cmp r0, #100` level checks from [c] (Cmd_getexp's ROM offset), or null. */
    private fun getexpChecks(rom: LittleEndianReader, c: Int): Found? {
        val end = minOf(rom.limit() - 10, c + BODY)
        // `movs r1, #MON_DATA_LEVEL; bl GetMonData; cmp r0, #100; b<eq|ne>`: the level checks, both calling one GetMonData.
        val hits = ArrayList<Pair<Int, Int>>()
        var i = c
        while (i < end) {
            if ((rom.getShort(i).toInt() and 0xFFFF) == (0x2100 or MON_DATA_LEVEL) &&
                (rom.getShort(i + 6).toInt() and 0xFFFF) == (0x2800 or MAX_LEVEL)
            ) {
                val cond = rom.get(i + 9).toInt() and 0xFF
                val target = blTarget(rom, i + 2)
                if (target != null && (cond == 0xD0 || cond == 0xD1)) hits += (i + 6) to target
            }
            i += 2
        }
        if (hits.size != 2 || hits[0].second != hits[1].second) return null
        val sites = hits.map { (at, _) ->
            Site(ROM_BASE + at, ByteArray(4) { rom.get(at + it) }, (rom.get(at + 3).toInt() and 0xFF) == 0xD0)
        }
        // The second one (case 3) always skips on equal; the first goes on past it (retail) or skips (Emerald Legacy).
        if (!sites[1].skipsOnEqual) return null
        return Found(sites)
    }

    /**
     * A gcc build of pokeemerald-expansion with a level cap of its own behind a challenge option (Heart and Soul's
     * `tx_Challenges_LevelCap`): Cmd_getexp already cuts a win to the cap's EXP, but only while that option is on -
     * `if ((B_EXP_CAP_TYPE == EXP_CAP_HARD || <option>) && reward != 0)`, then `levelCap = GetCurrentLevelCap()`, a Pokémon at
     * it or past it gets nothing and one below stops at that level's EXP. So the option's test (`tst` + `beq` past the
     * block) becomes a `nop` and the call becomes `movs r0, #cap`: the game's own cap code with ours, in battles only (the
     * day care and candies still ask GetCurrentLevelCap, the game's).
     *
     * Found by shape: GetCurrentLevelCap is called between GetMonData(EXP) and GetMonData(LEVEL) + `cmp r0, rN; bcc`, and
     * returns MAX_LEVEL early (`movs r0, #100` in its first instructions); a `b` into that block sits right after the
     * `tst` / `beq` that skips it. Only where all of it is in the ROM once. Heart and Soul 0x080B0094 / 0x080B02AC.
     */
    internal fun findChallengeCap(rom: LittleEndianReader): Found? {
        val n = rom.limit() and 1.inv()
        fun h(at: Int) = if (at in 0 until n - 1) rom.getShort(at).toInt() and 0xFFFF else -1
        fun returnsMax(f: Int) = (0 until 0x20 step 2).any { h(f + it) == (0x2000 or MAX_LEVEL) }
        fun movsR1(at: Int) = h(at) and 0xFF00 == 0x2100
        val found = ArrayList<Pair<Int, Int>>()
        var i = 0x10
        while (i + 0x40 < n) {
            val f = blTarget(rom, i)
            if (f == null || !returnsMax(f)) { i += 2; continue }
            // GetMonData(mon, MON_DATA_EXP) just before: `movs r1, #imm` ... `bl G` (str r0 in between at most).
            val g = (4..12 step 2).firstNotNullOfOrNull { k -> blTarget(rom, i - k)?.takeIf { movsR1(i - k - 2) || movsR1(i - k - 4) || movsR1(i - k - 6) } }
            // Then GetMonData(mon, MON_DATA_LEVEL) and `cmp r0, rN; bcc`.
            val then = g != null && (4 until 0x20 step 2).any { k ->
                blTarget(rom, i + k) == g && (4..10 step 2).any { m ->
                    h(i + k + m) and 0xFFC7 == 0x4280 && (2..6 step 2).any { b -> h(i + k + m + b) and 0xFF00 == 0xD300 }
                }
            }
            if (!then) { i += 2; continue }
            // A `b` into the block (from i - 0x40) whose `tst` + `beq` just before skips it.
            for (b in maxOf(0, i - 0x800) until i step 2) {
                val w = h(b)
                if (w and 0xF800 != 0xE000) continue
                var off = w and 0x7FF
                if (off and 0x400 != 0) off -= 0x800
                val t = b + 4 + off * 2
                if (t !in i - 0x40 until i) continue
                for (q in b - 0x14 until b step 2) {
                    val e = h(q)
                    if (e and 0xFF00 != 0xD000 || h(q - 2) and 0xFFC0 != 0x4200) continue
                    if (q + 4 + (e and 0xFF).toByte() * 2 == b + 2) found += q to i
                }
            }
            i += 2
        }
        val (guard, call) = found.distinct().singleOrNull() ?: return null
        val guardNow = ByteArray(2) { rom.get(guard + it) }
        val callNow = ByteArray(4) { rom.get(call + it) }
        return Found(emptyList()) { cap ->
            listOf(
                InstantText.Write(ROM_BASE + guard, guardNow, byteArrayOf(0xC0.toByte(), 0x46)),
                InstantText.Write(ROM_BASE + call, callNow, byteArrayOf(cap.toByte(), 0x20, 0xC0.toByte(), 0x46)),
            )
        }
    }

    /**
     * A game whose every level check asks one routine of its own for the cap (Modern Emerald's GetCurrentPartyLevelCap:
     * getexp, Rare Candies, the day care and the summary all call it; its LEVEL CAP challenge option picks a table by
     * badges, else MAX_LEVEL). That routine is found by the option's test - the save's two bits read (`movs rA, #3; ands
     * rA, rB; cmp rA, #1; beq`), `movs r0, #MAX_LEVEL`, then `cmp rA, #2; beq` - and its `push` at most 0x60 bytes before;
     * its first instruction becomes `movs r0, #cap; bx lr`, so the game's own checks hold everything at ours. Only where the
     * shape is in the ROM once. Modern Emerald v3.6: 0x0820D684.
     */
    internal fun findPartyLevelCap(rom: LittleEndianReader): Found? {
        val n = rom.limit() and 1.inv()
        fun h(at: Int) = if (at in 0 until n - 1) rom.getShort(at).toInt() and 0xFFFF else -1
        val found = ArrayList<Int>()
        var i = 0x60
        while (i + 0x10 < n) {
            val x = h(i)
            // movs rA, #3; ands rA, rB; cmp rA, #1; beq; movs r0, #100; cmp rA, #2; beq
            if (x and 0xF8FF == 0x2003) {
                val ra = (x shr 8) and 7
                if (h(i + 2) and 0xFFC7 == (0x4000 or ra) && h(i + 4) == (0x2801 or (ra shl 8)) && h(i + 6) and 0xFF00 == 0xD000 &&
                    h(i + 8) == (0x2000 or MAX_LEVEL) && h(i + 10) == (0x2802 or (ra shl 8)) && h(i + 12) and 0xFF00 == 0xD000
                ) {
                    // The routine's `push {..., lr}`, with no other routine's return between it and here.
                    var p = i - 2
                    while (p >= i - 0x60 && h(p) and 0xFF00 != 0xB500 && h(p) != 0x4770 && h(p) and 0xFF00 != 0xBD00) p -= 2
                    if (p >= i - 0x60 && h(p) and 0xFF00 == 0xB500) found += p
                }
            }
            i += 2
        }
        val at = found.distinct().singleOrNull() ?: return null
        val now = ByteArray(4) { rom.get(at + it) }
        return Found(emptyList()) { cap -> listOf(InstantText.Write(ROM_BASE + at, now, byteArrayOf(cap.toByte(), 0x20, 0x70, 0x47))) }
    }

    /**
     * SoulGold's getexp (pokeemerald-expansion by gcc) keeps retail's two checks, so the same [Site]s do: the one before the
     * message (`GetMonData(mon, LEVEL)`, `cmp r0, #100; bne`, else a jump to where the EXP becomes 0) and the one before each
     * one-level step (`cmp r3, #100; beq` past it; what's left of the win comes back there after every level). Found by both
     * shapes, once each and calling one GetMonData; its 96-byte party records (`* 3 << 5`) and LEVEL's field id 65 are in
     * them, so another expansion hack's getexp isn't taken for it. v1.2.1: 0x080B726C and 0x080B6DEC.
     */
    internal fun findSoulGold(rom: LittleEndianReader): Found? {
        val n = rom.limit() and 1.inv()
        fun h(at: Int) = if (at in 0 until n - 1) rom.getShort(at).toInt() and 0xFFFF else -1
        fun has(at: Int, vararg code: Int) = code.indices.all { code[it] < 0 || h(at + it * 2) == code[it] }
        val message = ArrayList<Pair<Int, Long>>()
        val step = ArrayList<Pair<Int, Long>>()
        for (i in 0x20 until n - 0x40 step 2) {
            if (h(i) != (0x2100 or SOULGOLD_LEVEL)) continue
            // lsls r0, r3, #1; adds r0, r0, r3; lsls r0, r0, #5; [movs r1, #LEVEL]; add r0, r8; bl; cmp r0, #100; bne .+4; b
            if (has(i - 6, 0x0058, 0x18C0, 0x0140) && has(i + 2, 0x4440, -1, -1, 0x2800 or MAX_LEVEL, 0xD100) && h(i + 12) and 0xF800 == 0xE000)
                blTarget(rom, i + 4)?.let { message += (i + 8) to it.toLong() }
            // [movs r1, #LEVEL]; adds r0, r0, r6; bl; mov r3, r11; ldrb r3, [r3, r7]; mov r8, r0; ... mov r3, r8; cmp r3, #100; beq
            if (has(i + 2, 0x1980, -1, -1, 0x465B, 0x5DDB, 0x4680) && has(i + 0x20, 0x4643, 0x2B00 or MAX_LEVEL) && h(i + 0x24) and 0xFF00 == 0xD000)
                blTarget(rom, i + 4)?.let { step += (i + 0x22) to it.toLong() }
        }
        val (m, get) = message.singleOrNull() ?: return null
        val (s, get2) = step.singleOrNull() ?: return null
        if (get != get2 || m - s !in 0 until BODY) return null
        return Found(listOf(m to false, s to true).map { (at, skips) -> Site(ROM_BASE + at, ByteArray(4) { rom.get(at + it) }, skips) })
    }

    /** SoulGold's MON_DATA_LEVEL. */
    private const val SOULGOLD_LEVEL = 65

    /** [f]'s writes for a cap of [level] (1..99): each `cmp r0, #level` and its branch taken on "at or past it". */
    fun writes(f: Found, level: Int): List<InstantText.Write> {
        require(level in 1 until MAX_LEVEL)
        if (f.ds) return emptyList()
        f.writer?.let { return it(level) }
        return f.sites.map { s ->
            val v = s.expect.copyOf()
            v[0] = level.toByte()
            // beq -> bcs (skip when level >= cap); bne -> bcc (go on only when level < cap).
            v[3] = (if (s.skipsOnEqual) 0xD2 else 0xD3).toByte()
            InstantText.Write(s.addr, s.expect, v)
        }
    }

    /**
     * The cap for [snap]'s save: the top level of the first boss its guide still has ahead, or null (no guide with
     * bosses, the teams unknown, every boss beaten, or a top level of 100). A boss whose team the save can't settle (a
     * difficulty) counts its highest. Reads the ROM's trainer table the first time: off the UI thread.
     */
    fun next(snap: SnapshotView): Cap? {
        val p = snap.progress ?: return null
        val live = snap.guideTables
        val guide = gameGuide(guideId(snap.game, live)) ?: return null
        // A Game Boy game's teams come from its guide's world; a GBA game's from the ROM's trainer table.
        if (live == null && guide.world == null && guide.bosses.none { it.level != null }) return null
        val bosses = guide.bossesFor?.invoke(snap.mapGroup) ?: guide.bosses
        val ahead = bosses.dropWhile { it.isDone(p) }
        val boss = ahead.firstOrNull() ?: return null
        fun topOf(b: Boss): Int? = b.level ?: b.trainers(p).mapNotNull { id ->
            (guide.world?.party(id, p) ?: live?.let { GuideRomSource.party(it, id) })?.maxOfOrNull { it.level }
        }.maxOrNull()
        // The League is one run (no way out between the Elite Four's rooms): its cap is the highest level of what's
        // still ahead there, the champion's in the end, not the first member's (a 1.7.0 report: FireRed's cap after the
        // eighth badge was Lorelei's, so the team couldn't grow for the champion).
        val run = if (boss.where in LEAGUE) ahead.takeWhile { it.where == boss.where && !it.isDone(p) } else listOf(boss)
        val (top, title) = run.mapNotNull { b -> topOf(b)?.let { it to b.title } }.maxByOrNull { it.first } ?: return null
        return if (top in 1 until MAX_LEVEL) Cap(top, title) else null
    }

    /** Where the guides put a League run's bosses: the Elite Four and the champion, fought one after another. */
    internal val LEAGUE = setOf("POKéMON LEAGUE", "POKéMON LEAGUE REMATCH", "ZHERY LEAGUE", "LAUREN LEAGUE")

    /** Whether [snap]'s game has a NEXT BOSS list for the cap to follow (null = not known yet: no save read). */
    fun hasBosses(snap: SnapshotView): Boolean? {
        if (!snap.connected || snap.game == null) return null
        val guide = gameGuide(guideId(snap.game, snap.guideTables)) ?: return false
        return (snap.guideTables != null || guide.world != null) && (guide.bosses.isNotEmpty() || guide.bossesFor != null)
    }

    private fun blTarget(rom: LittleEndianReader, at: Int): Int? {
        val h1 = rom.getShort(at).toInt() and 0xFFFF
        val h2 = rom.getShort(at + 2).toInt() and 0xFFFF
        if (h1 and 0xF800 != 0xF000 || h2 and 0xF800 != 0xF800) return null
        var hi = h1 and 0x7FF
        if (hi and 0x400 != 0) hi -= 0x800
        return at + 4 + (hi shl 12) + ((h2 and 0x7FF) shl 1)
    }
}
