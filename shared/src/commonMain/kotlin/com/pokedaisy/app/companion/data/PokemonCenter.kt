package com.pokedaisy.app.companion.data

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * The POKéMON CENTER anywhere: the party healed, a move relearned, a move forgotten, a nickname changed - each the game's own
 * special, the one its nurse / Move Tutor / Move Deleter / Name Rater runs, with the Pokémon the companion's summary is on
 * (gSpecialVar_0x8004) instead of the game's party menu. PC anywhere's idea (Pc.kt): a few script commands in free EWRAM
 * ([SCRIPT]), run by ScriptContext_SetupScript between frames, on the player's free field.
 *
 *  - HEAL: `lockall; special HealPlayerParty; playfanfare MUS_HEAL; waitfanfare; releaseall; end`.
 *  - NICKNAME: the game's EventScript_ChangePokemonNickname - `fadescreen FADE_TO_BLACK; special ChangePokemonNickname;
 *    waitstate` - for slot 0x8004. The Name Rater's rules: not an egg, not a Pokémon from a trade (IsMonOTIDNotPlayers).
 *  - FORGET: the Move Deleter's last step, `special MoveDeleterForgetMove` (0x8004 the Pokémon, 0x8005 the move), then its
 *    fanfare. Its rules: not an egg, not the only move; and Emerald's, kept in every game: not the party's last Surf (with
 *    NO HMS NEEDED on, nobody needs it).
 *  - RELEARN: the Move Tutor's screen, opened the way the TM screen opens (TmTeach.kt): the controls locked and a fade to
 *    black, then what TeachMoveRelearnerMove's task does - gFieldCallback = FieldCB_ContinueScriptHandleMusic, SetMainCallback2
 *    = the screen's init - after CleanupOverworldWindowsAndTilemaps (as every other screen from the field) and a
 *    `releaseall; end` for the field to continue with. FireRed's screen draws its words with the message box's palette (15)
 *    and never loads it: the tutor's message before it always has. Right after a save is loaded, the recap ("Previously on
 *    your quest") has left its own dark one there, and the screen came up with black boxes for words, so FireRed's
 *    LoadStdWindowFrameGfx ([Found.windowFrame]) loads the field's first.
 *
 * Found by their code in the game's gSpecials ([find]): HealPlayerParty is its first entry, the others are matched by agbcc's
 * build of them (calls and literals left out), TeachMoveRelearnerMove three after MoveDeleterForgetMove, its task by shape.
 * Retail FireRed / LeafGreen / Emerald / Ruby / Sapphire in every language, and the hacks on that code (each special on its
 * own: CFRU rewrote ChangePokemonNickname). Played headless on FireRed rev 1 and Emerald.
 */
object PokemonCenter {
    /** Where the scripts go: EWRAM no build symbol reaches, before FieldItems' scratch word and PC anywhere's script. */
    const val SCRIPT = 0x0203FFD8L

    /** What [find] found in a ROM. A special is its index in gSpecials (what `special` takes) and its function. */
    class Found(
        val specials: Long,
        val heal: Int,
        val nickname: Int?,
        val forget: Int?,
        val relearn: Relearn?,
        val otIdNotPlayers: Long?,
        /** FireRed's LoadStdWindowFrameGfx (the field's message box frame and palettes), run before RELEARN's screen. */
        val windowFrame: Long?,
        val var8004: Long,
        val varResult: Long,
        /** MUS_HEAL and MUS_MOVE_DELETED: FireRed's 256 / 270, Emerald's (and Ruby / Sapphire's) 368 / 378. */
        val healSong: Int,
        val forgetSong: Int,
        /** Ruby / Sapphire: DisplayMoveTutorMenu's index (they have no TM screen table for [relearn]'s two steps: the Fallarbor
         * tutor's script is run, the special fading out, opening the screen and handing the script back on the field by itself). */
        val relearnSpecial: Int? = null,
    ) {
        val var8005 get() = var8004 + 2
    }

    /** TeachMoveRelearnerMove's task's two writes: the screen's init and the field's way back into the script. */
    class Relearn(val index: Int, val init: Long, val fieldCallback: Long, val continueScript: Long)

    private const val ANY = -1

    private val HEAL = sig("f0b557464e464546e0b481b0002080462a480078804549d229498a466e466420444644435444201c")
    /** FireRed Reignited's HealPlayerParty: its Nuzlocke mode's dead Pokemon (MON_DATA_DEAD) are left fainted first. */
    private val HEAL_NUZLOCKE = sig("f0b557464e464546e0b482b000273e48007887426fd2002082466e466421381c48433a494418201c5a21????????0028")
    private val NICKNAME = sig(
        "70b556464d46444670b482b02648814600886421884641464143081c234e8019234a0221????????4946088841464143081c80191f498a4602215246????????",
    )
    private val FORGET = sig("70b5464640b416488046008864267043144d4019144c22780021????????41460888704340192178????????2488022c10d80b4801886420")
    private val RELEARN = sig("00b581b0????????07480a21????????012040420021009100221023????????")
    private val RELEARN_TASK = sig("10b50006040e0948c17980200840002808d10748????????064907480860201c????????10bc01bc")
    /** FireRed's LoadStdWindowFrameGfx: its quest log check, then the message box's and the window's frames. */
    private val WINDOW_FRAME = sig(
        "00b50748007802280ed1064a1078042108431070802189000020????????0be0????????????????????????802189000020f022????????852189000020e022????????",
    )
    private val OT_ID = sig("10b5????????041c07480188642048430649401801210022????????844209d103490020")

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

    /** gcc builds whose [findGcc] result was checked against the build's own source and ROM (each special's index and
     * gSpecialVar_0x8004): their gSpecials and gSpecialVar_0x8004. Heart and Soul v2.0.6 (pokehns-expansion Release-v2.0.6).
     * Another build: check it the same way, then add its pair. */
    private val GCC_PROVEN = setOf(0x08294028L to 0x0200177AL)

    fun find(rom: LittleEndianReader): Found? {
        if (rom.limit() < 0x1000) return null
        val code = asciiString(ByteArray(4) { rom.get(0xAC + it) })
        val fireRedSongs = code.startsWith("BPR") || code.startsWith("BPG") || code.startsWith("PUV")
        // A gcc build only where its find was checked ([GCC_PROVEN]): the structural search also matches builds
        // nobody has checked (Generation 3 Evolved, Heart and Soul Legends, Wishes of Tomorrow on 2026-11-28), where a wrong
        // special or var would run another special or write the wrong RAM. Unknown builds stay unmapped.
        return findAgbcc(rom, code) ?: findGcc(rom, fireRedSongs)?.takeIf { (it.specials to it.var8004) in GCC_PROVEN }
    }

    private fun findAgbcc(rom: LittleEndianReader, code: String): Found? {
        // gSpecials: HealPlayerParty first, then a long run of Thumb ROM pointers.
        val tables = ArrayList<Pair<Int, Int>>()
        var o = 0
        while (o + 4 <= rom.limit()) {
            val w = word(rom, o)
            if (isThumbRom(w) && isHeal(rom, fn(w))) {
                val n = specialsFrom(rom, o)
                if (n >= 200) tables += o to n
            }
            o += 4
        }
        val (t, n) = tables.singleOrNull() ?: return null
        return fromTable(rom, code, t, n)
    }

    /** What gSpecials at a game kit's place has ([com.pokedaisy.app.companion.kits.KitFeatures]): ROM offset [t], its first
     * entry HealPlayerParty and 200 Thumb pointers or more after it, as [find] wants for agbcc builds (a gcc build is never
     * taken from a kit's place: only [GCC_PROVEN] ones, found by [find]); else null. */
    fun findAt(rom: LittleEndianReader, t: Int): Found? {
        if (rom.limit() < 0x1000 || t < 0 || t % 4 != 0 || t + 4 > rom.limit()) return null
        val code = asciiString(ByteArray(4) { rom.get(0xAC + it) })
        val w = word(rom, t)
        if (!isThumbRom(w) || !isHeal(rom, fn(w))) return null
        val n = specialsFrom(rom, t)
        return if (n >= 200) fromTable(rom, code, t, n) else null
    }

    /** The entries of a gSpecials at [t]: ROM pointers in a row. Gaia fills six of FireRed's unused specials with even
     * addresses (its 17th on), where a run of Thumb ones alone ended: no HEAL in it. Those are walked past, never taken. */
    private fun specialsFrom(rom: LittleEndianReader, t: Int): Int {
        var n = 0
        while (n < 0x300 && t + 4 * n + 4 <= rom.limit() && word(rom, t + 4 * n) in 0x08000000L..0x09FFFFFFL) n++
        return n
    }

    private fun isHeal(rom: LittleEndianReader, at: Int) = matches(rom, at, HEAL) || matches(rom, at, HEAL_NUZLOCKE)

    private fun fromTable(rom: LittleEndianReader, code: String, t: Int, n: Int): Found? {
        val fireRedSongs = code.startsWith("BPR") || code.startsWith("BPG") || code.startsWith("PUV")
        val entries = (0 until n).map { word(rom, t + 4 * it) }
        fun only(s: IntArray) = entries.indices.filter { isThumbRom(entries[it]) && matches(rom, fn(entries[it]), s) }.singleOrNull()
        val forget = only(FORGET) ?: return null
        val f = fn(entries[forget])
        val var8004 = literal(rom, f + 0x06)
        val var8005 = literal(rom, f + 0x14)
        if (var8005 != var8004 + 2) return null
        val nickname = only(NICKNAME)?.takeIf { literal(rom, fn(entries[it]) + 0x0C) == var8004 }
        val otId = only(OT_ID)?.let { i -> fn(entries[i]).takeIf { literal(rom, it + 0x08) == var8004 } }
        val varResult = otId?.let { literal(rom, it + 0x20) } ?: (var8004 + 0x10)
        val relearn = (forget + 3).takeIf { it < n && matches(rom, fn(entries[it]), RELEARN) }?.let { i ->
            val task = literal(rom, fn(entries[i]) + 0x08)
            if (!isThumbRom(task) || !matches(rom, fn(task), RELEARN_TASK)) return@let null
            val tf = fn(task)
            val init = literal(rom, tf + 0x12)
            val cb = literal(rom, tf + 0x18)
            val cont = literal(rom, tf + 0x1A)
            if (!isThumbRom(init) || !isThumbRom(cont) || cb !in 0x03000000L..0x03007FFFL) return@let null
            Relearn(i, init, cb, cont)
        }
        // Ruby / Sapphire have no TM screen table for RELEARN's two steps: the special (DisplayMoveTutorMenu) run by a script.
        val rubySapphire = code.startsWith("AXV") || code.startsWith("AXP")
        val relearnSpecial = if (rubySapphire) relearn?.index ?: only(RELEARN) else null
        // The FireRed engine's recap leaves its palette where the relearner's words look for the field's: no screen without it.
        val windowFrame = if (fireRedSongs) scan(rom, WINDOW_FRAME).singleOrNull() else null
        val relearnHere = relearn?.takeIf { !fireRedSongs || windowFrame != null }
        return Found(
            0x08000000L + t, 0, nickname, forget, relearnHere, otId?.let { 0x08000000L + it },
            windowFrame?.let { 0x08000000L + it }, var8004, varResult,
            if (fireRedSongs) 256 else 368, if (fireRedSongs) 270 else 378, relearnSpecial,
        )
    }

    /** arm-none-eabi-gcc pokeemerald-expansion finder: locates gSpecials (HealPlayerParty at index 0) and derives
     * MoveDeleterForgetMove, TeachMoveRelearnerMove (and its task), IsMonOTIDNotPlayers, ChangePokemonNickname,
     * gSpecialVar_0x8004, and gSpecialVar_Result structurally from Thumb code patterns. */
    /** [find]'s structural gcc search, ungated (tests: a synthetic build; [find] keeps only [GCC_PROVEN]'s). */
    internal fun findGcc(rom: LittleEndianReader, fireRedSongs: Boolean): Found? {
        data class TableMatch(val offset: Int, val entries: LongArray, val forget: Int, val boxmonHelper: Int?, val var8004: Long)
        val matches = ArrayList<TableMatch>()
        var o = 0
        while (o + 4 <= rom.limit()) {
            val w = word(rom, o)
            if (isSpecialPtr(w)) {
                var n = 0
                while (n < 0x500 && o + 4 * n + 4 <= rom.limit() && isSpecialPtr(word(rom, o + 4 * n))) n++
                if (n >= 200) {
                    val run = LongArray(n) { word(rom, o + 4 * it) }
                    val healIdx = (0..(n - 200)).firstOrNull { i -> isThumbRom(run[i]) && looksLikeGccHeal(rom, fn(run[i])) }
                    if (healIdx != null) {
                        val entries = if (healIdx == 0) run else run.copyOfRange(healIdx, n)
                        val forgetHits = entries.indices.mapNotNull { i ->
                            matchGccForget(rom, specialFn(entries[i]))?.let { (helper, v8004) -> Triple(i, helper, v8004) }
                        }
                        if (forgetHits.size == 1) {
                            val (fi, helper, v8004) = forgetHits[0]
                            if (v8004 != null) matches += TableMatch(o + 4 * healIdx, entries, fi, helper, v8004)
                        }
                    }
                }
                o += 4 * n
            } else {
                o += 4
            }
        }
        val m = matches.singleOrNull() ?: return null
        val entries = m.entries
        val forget = m.forget
        val var8004 = m.var8004

        // TeachMoveRelearnerMove: usually forget + 3; check nearby window if shifted, never colliding with DoInGameTradeScene.
        val relearn = matchGccRelearn(rom, forget + 3, entries)
            ?: ((forget + 1)..minOf(entries.size - 1, forget + 8))
                .filter { it != forget + 3 }
                .mapNotNull { matchGccRelearn(rom, it, entries) }
                .singleOrNull()

        // IsMonOTIDNotPlayers -> otIdNotPlayers + gSpecialVar_Result
        val otHit = entries.indices.mapNotNull { i ->
            val f = specialFn(entries[i])
            matchGccOtId(rom, f, m.boxmonHelper, var8004)?.let { vRes -> f to vRes }
        }.singleOrNull()
        val otId = otHit?.first
        val varResult = otHit?.second ?: (var8004 + 0x10)

        // ChangePokemonNickname: prefer wrapper form (ChangePokemonNicknameWithCallback(cb)), else inline form.
        val nickname = entries.indices.filter { i ->
            matchGccNicknameWrapper(rom, specialFn(entries[i]), var8004)
        }.singleOrNull() ?: entries.indices.filter { i ->
            matchGccNicknameInline(rom, specialFn(entries[i]), var8004)
        }.singleOrNull()

        return Found(
            0x08000000L + m.offset, 0, nickname, forget, relearn, otId?.let { 0x08000000L + it },
            null, var8004, varResult,
            if (fireRedSongs) 256 else 368, if (fireRedSongs) 270 else 378, null,
        )
    }

    /** HealPlayerParty (gcc): loads EWRAM gPlayerPartyCount & gPlayerParty and steps by sizeof(struct Pokemon) == 0x64. */
    private fun looksLikeGccHeal(rom: LittleEndianReader, f: Int): Boolean {
        val end = fnEnd(rom, f, 0x80)
        if (end - f < 0x18) return false
        var ewramCount = 0
        var hasStride64 = false
        var hasBl = false
        var o = f
        while (o < end) {
            if (blTarget(rom, o) != null) { hasBl = true; o += 4; continue }
            val h = half(rom, o)
            if ((h and 0xF8FF) == 0x3064 || (h and 0xF8FF) == 0x2064) hasStride64 = true
            val lit = literalOrNull(rom, o)
            if (lit != null && isEwram(lit)) ewramCount++
            o += 2
        }
        return hasBl && hasStride64 && ewramCount >= 2
    }

    /** MoveDeleterForgetMove (gcc): calls Set/Get(Box)MonData with MON_DATA_MOVE1 (m), MON_DATA_PP1 (m+4),
     * MON_DATA_PP_BONUSES (m+8) and shifts move slots. Returns (boxmonHelper?, var8004?). */
    private fun matchGccForget(rom: LittleEndianReader, f: Int): Pair<Int?, Long?>? {
        val end = fnEnd(rom, f, 0xB0)
        if (end - f < 0x2C || end - f > 0xB0) return null
        val bls = ArrayList<Int>()
        val imms = HashSet<Int>()
        var hasEwram = false
        var hasCmp2 = false
        var directVar8004: Long? = null
        var has64 = false
        var o = f
        while (o < end) {
            val b = blTarget(rom, o)
            if (b != null) { bls += b; o += 4; continue }
            val h = half(rom, o)
            if ((h and 0xF800) == 0x2000 || (h and 0xF800) == 0x3000) imms += (h and 0xFF)
            if ((h and 0xF8FF) == 0x2802 || (h and 0xF8FF) == 0x2803) hasCmp2 = true
            if ((h and 0xF8FF) == 0x2064) has64 = true
            val lit = literalOrNull(rom, o)
            if (lit != null && isEwram(lit)) {
                hasEwram = true
                if (directVar8004 == null) {
                    val reg = (h shr 8) and 7
                    if (o + 2 < end && (half(rom, o + 2) and 0xFFC0) == 0x8800 && ((half(rom, o + 2) shr 3) and 7) == reg) {
                        directVar8004 = lit
                    }
                }
            }
            o += 2
        }
        if (bls.size < 4 || !hasEwram || !hasCmp2) return null
        val hasMovePpTriple = (0x0C..0x24).any { m -> m in imms && (m + 4) in imms && (m + 8) in imms }
        if (!hasMovePpTriple) return null
        // Newer expansion: first bl is GetSelectedBoxMonFromPcOrParty, which loads var8004, compares with #0xFE, and multiplies by #0x64.
        val firstBl = bls[0]
        val helperVar = extractVar8004FromBoxMonHelper(rom, firstBl)
        if (helperVar != null) return firstBl to helperVar
        // Older expansion: indexes gPlayerParty[gSpecialVar_0x8004] directly.
        if (has64 && directVar8004 != null) return null to directVar8004
        return null
    }

    /** GetSelectedBoxMonFromPcOrParty: ldr rX, =var8004; ldrh; cmp #0xFE; movs #0x64; muls; ldr =gPlayerParty. */
    private fun extractVar8004FromBoxMonHelper(rom: LittleEndianReader, f: Int): Long? {
        if (f < 0 || f + 0x20 > rom.limit()) return null
        val end = fnEnd(rom, f, 0x38)
        if (end - f < 0x14 || end - f > 0x38) return null
        var var8004: Long? = null
        var hasFe = false
        var has64 = false
        var ewramCount = 0
        var o = f
        while (o < end) {
            if (blTarget(rom, o) != null) { o += 4; continue }
            val h = half(rom, o)
            if ((h and 0xF8FF) == 0x28FE) hasFe = true
            if ((h and 0xF8FF) == 0x2064) has64 = true
            val lit = literalOrNull(rom, o)
            if (lit != null && isEwram(lit)) {
                ewramCount++
                if (var8004 == null) {
                    val reg = (h shr 8) and 7
                    if (o + 2 < end && (half(rom, o + 2) and 0xFFC0) == 0x8800 && ((half(rom, o + 2) shr 3) and 7) == reg) {
                        var8004 = lit
                    }
                }
            }
            o += 2
        }
        return if (hasFe && has64 && ewramCount >= 2) var8004 else null
    }

    /** TeachMoveRelearnerMove (gcc) + its Task_WaitForFadeOut. */
    private fun matchGccRelearn(rom: LittleEndianReader, index: Int, entries: LongArray): Relearn? {
        if (index !in entries.indices) return null
        val f = specialFn(entries[index])
        val end = fnEnd(rom, f, 0x40)
        if (end - f < 0x16 || end - f > 0x3C) return null
        var blCount = 0
        var task = 0L
        var has10 = false
        var has0x10 = false
        var hasNeg1 = false
        var o = f
        while (o < end) {
            if (blTarget(rom, o) != null) { blCount++; o += 4; continue }
            val h = half(rom, o)
            if (h == 0x210A) has10 = true
            if (h == 0x2310 || h == 0x3310) has0x10 = true
            if (h == 0x4240 || (h and 0xFFC0) == 0x43C0) hasNeg1 = true
            val lit = literalOrNull(rom, o)
            if (lit != null && ((h shr 8) and 7) == 0 && isThumbRom(lit)) task = lit
            o += 2
        }
        if (blCount != 3 || task == 0L || !has10 || !has0x10 || !hasNeg1) return null
        // Task_WaitForFadeOut: checks !gPaletteFade.active, calls SetMainCallback2(CB2_InitLearnMove),
        // writes gFieldCallback = FieldCB_ContinueScriptHandleMusic, calls DestroyTask(taskId).
        val tf = fn(task)
        val tend = fnEnd(rom, tf, 0x40)
        if (tend - tf < 0x16 || tend - tf > 0x3C) return null
        var tBlCount = 0
        var hasPaletteFade = false
        var init = 0L
        var cb = 0L
        var cont = 0L
        o = tf
        while (o < tend) {
            if (blTarget(rom, o) != null) { tBlCount++; o += 4; continue }
            val h = half(rom, o)
            val lit = literalOrNull(rom, o)
            if (lit != null) {
                val reg = (h shr 8) and 7
                when {
                    isEwram(lit) && !hasPaletteFade -> hasPaletteFade = true
                    isThumbRom(lit) && reg == 0 && init == 0L -> init = lit
                    isIwram(lit) && cb == 0L -> cb = lit
                    isThumbRom(lit) && cb != 0L && cont == 0L -> cont = lit
                }
            }
            o += 2
        }
        if (tBlCount != 2 || !hasPaletteFade || init == 0L || cb == 0L || cont == 0L) return null
        return Relearn(index, init, cb, cont)
    }

    /** IsMonOTIDNotPlayers (gcc): returns gSpecialVar_Result address if matched. */
    private fun matchGccOtId(rom: LittleEndianReader, f: Int, boxmonHelper: Int?, var8004: Long): Long? {
        val end = fnEnd(rom, f, 0x50)
        if (end - f < 0x18 || end - f > 0x50) return null
        val bls = ArrayList<Int>()
        var hasTrainerIdLoads = 0
        var hasVar8004 = false
        var varResult: Long? = null
        var o = f
        while (o < end) {
            val b = blTarget(rom, o)
            if (b != null) { bls += b; o += 4; continue }
            val h = half(rom, o)
            if ((h and 0xFFC0) == 0x8940) hasTrainerIdLoads = hasTrainerIdLoads or 1 // ldrh [r, #10]
            if ((h and 0xFFC0) == 0x8980) hasTrainerIdLoads = hasTrainerIdLoads or 2 // ldrh [r, #12]
            val lit = literalOrNull(rom, o)
            if (lit != null) {
                if (lit == var8004) hasVar8004 = true
                if (isEwram(lit)) {
                    val reg = (h shr 8) and 7
                    for (d in 2..6 step 2) {
                        if (o + d < end) {
                            val nh = half(rom, o + d)
                            if ((nh and 0xFFC0) == 0x8000 && ((nh shr 3) and 7) == reg) {
                                varResult = lit
                                break
                            }
                        }
                    }
                }
            }
            o += 2
        }
        val res = varResult ?: return null
        if (boxmonHelper != null && bls.size in 2..3 && bls[0] == boxmonHelper && (hasTrainerIdLoads == 3 || bls.size == 3)) {
            return res
        }
        if (boxmonHelper == null && hasVar8004 && bls.size in 1..3 && (hasTrainerIdLoads == 3 || bls.size >= 2)) {
            return res
        }
        return null
    }

    /** ChangePokemonNickname (modern expansion): 1-call wrapper to ChangePokemonNicknameWithCallback(cb). */
    private fun matchGccNicknameWrapper(rom: LittleEndianReader, f: Int, var8004: Long): Boolean {
        val end = fnEnd(rom, f, 0x20)
        if (end - f < 0x0C || end - f > 0x16) return false
        val bls = ArrayList<Int>()
        var hasThumbArg0 = false
        var o = f
        while (o < end) {
            val b = blTarget(rom, o)
            if (b != null) { bls += b; o += 4; continue }
            val h = half(rom, o)
            val lit = literalOrNull(rom, o)
            if (lit != null && ((h shr 8) and 7) == 0 && isThumbRom(lit)) hasThumbArg0 = true
            o += 2
        }
        if (bls.size != 1 || !hasThumbArg0) return false
        val inner = bls[0]
        val iend = fnEnd(rom, inner, 0x90)
        if (iend - inner < 0x30) return false
        var iHasVar = false
        var iHas64 = false
        var iBlCount = 0
        var io = inner
        while (io < iend) {
            if (blTarget(rom, io) != null) { iBlCount++; io += 4; continue }
            val ih = half(rom, io)
            if ((ih and 0xF8FF) == 0x2064) iHas64 = true
            if (literalOrNull(rom, io) == var8004) iHasVar = true
            io += 2
        }
        return iHasVar && iHas64 && iBlCount >= 3
    }

    /** ChangePokemonNickname (older expansion): inline body loading var8004, #0x64, a Thumb return callback, and >= 4 calls. */
    private fun matchGccNicknameInline(rom: LittleEndianReader, f: Int, var8004: Long): Boolean {
        val end = fnEnd(rom, f, 0x90)
        if (end - f < 0x30) return false
        var blCount = 0
        var hasVar8004 = false
        var has64 = false
        var hasThumbCb = false
        var hasNamingArg = false
        var o = f
        while (o < end) {
            if (blTarget(rom, o) != null) { blCount++; o += 4; continue }
            val h = half(rom, o)
            if ((h and 0xF8FF) == 0x2064) has64 = true
            if (h == 0x2002) hasNamingArg = true // movs r0, #NAMING_SCREEN_NICKNAME (2)
            val lit = literalOrNull(rom, o)
            if (lit != null) {
                if (lit == var8004) hasVar8004 = true
                if (isThumbRom(lit)) hasThumbCb = true
            }
            o += 2
        }
        return hasVar8004 && has64 && hasThumbCb && hasNamingArg && blCount >= 4
    }

    /** Every ROM offset (2-byte steps) [s] matches at. */
    private fun scan(rom: LittleEndianReader, s: IntArray): List<Int> {
        val out = ArrayList<Int>()
        val b0 = s[0].toByte()
        val b1 = s[1].toByte()
        var o = 0
        while (o + s.size <= rom.limit()) {
            if (rom.get(o) == b0 && rom.get(o + 1) == b1 && matches(rom, o, s)) out += o
            o += 2
        }
        return out
    }

    /** Whether [s] matches at ROM offset [at]. */
    private fun matches(rom: LittleEndianReader, at: Int, s: IntArray): Boolean {
        if (at < 0 || at + s.size > rom.limit()) return false
        for (i in s.indices) if (s[i] != ANY && (rom.get(at + i).toInt() and 0xFF) != s[i]) return false
        return true
    }

    private fun isThumbRom(w: Long) = w and 1L == 1L && w in 0x08000001L..0x09FFFFFFL
    /** pokeemerald-expansion `def_special ..., requests_effects=1` adds ROM_SIZE (0x02000000) to the pointer. */
    private fun isSpecialPtr(w: Long) = w and 1L == 1L && (w in 0x08000001L..0x09FFFFFFL || w in 0x0A000001L..0x0BFFFFFFL)
    private fun fn(w: Long) = ((w and 1L.inv()) - 0x08000000L).toInt()
    private fun specialFn(w: Long) = ((w and 1L.inv()) - if (w >= 0x0A000000L) 0x0A000000L else 0x08000000L).toInt()
    private fun isEwram(a: Long) = a in 0x02000000L until 0x02040000L
    private fun isIwram(a: Long) = a in 0x03000000L..0x03007FFFL
    private fun half(rom: LittleEndianReader, at: Int): Int = rom.getShort(at).toInt() and 0xFFFF
    private fun word(rom: LittleEndianReader, at: Int): Long = rom.getInt(at).toLong() and 0xFFFFFFFFL

    /** The word an `ldr rN, [pc, #imm]` at ROM offset [at] loads. */
    private fun literal(rom: LittleEndianReader, at: Int): Long {
        val ins = rom.getShort(at).toInt() and 0xFFFF
        return word(rom, ((at + 4) and 3.inv()) + ((ins and 0xFF) shl 2))
    }

    /** The word an `ldr rN, [pc, #imm]` at ROM offset [at] loads, or null if not a PC-relative load. */
    private fun literalOrNull(rom: LittleEndianReader, at: Int): Long? {
        val ins = half(rom, at)
        if (ins and 0xF800 != 0x4800) return null
        val addr = ((at + 4) and 3.inv()) + ((ins and 0xFF) shl 2)
        if (addr < 0 || addr + 4 > rom.limit()) return null
        return word(rom, addr)
    }

    private fun blTarget(rom: LittleEndianReader, at: Int): Int? {
        if (at + 4 > rom.limit()) return null
        val h1 = half(rom, at)
        val h2 = half(rom, at + 2)
        if (h1 and 0xF800 != 0xF000 || h2 and 0xF800 != 0xF800) return null
        var hi = h1 and 0x7FF
        if (hi and 0x400 != 0) hi -= 0x800
        return at + 4 + (hi shl 12) + ((h2 and 0x7FF) shl 1)
    }

    /** End of code before the function's literal pool (at most [maxLen] bytes from [start]). */
    private fun fnEnd(rom: LittleEndianReader, start: Int, maxLen: Int): Int {
        if (start < 0 || start >= rom.limit()) return start
        var end = minOf(rom.limit() - 2, start + maxLen)
        var o = start
        while (o < end) {
            val ins = half(rom, o)
            if (ins and 0xF800 == 0x4800) {
                val addr = ((o + 4) and 3.inv()) + ((ins and 0xFF) shl 2)
                if (addr in (o + 2) until end) end = addr
            }
            o += 2
        }
        return end
    }

    private fun sig(hex: String) = IntArray(hex.length / 2) { i ->
        val p = hex.substring(i * 2, i * 2 + 2)
        if (p == "??") ANY else p.toInt(16)
    }
}

enum class CenterResult {
    /** Done (HEAL, FORGET), or the game's screen is on its way (NICKNAME, RELEARN). */
    OK,
    NOT_NOW, IN_BATTLE,
    /** An egg: none of these is for one. */
    EGG,
    /** NICKNAME: the Pokémon came from a trade (the Name Rater's rule). */
    TRADED,
    /** FORGET: its only move. */
    LAST_MOVE,
    /** FORGET: the party's last Surf. */
    LAST_SURFER,
    /** FORGET: an HM's move, which Red / Blue / Yellow never let go (GbCenter.kt) while NO HMS NEEDED is off. */
    HM_MOVE,
    /** The party isn't what the summary showed any more. */
    PARTY_CHANGED,
    FAILED,
}

private const val MON_PERSONALITY = 0
private const val MON_MOVE1 = 13
private const val MON_IS_EGG = 45
private const val MOVE_SURF = 57L

private fun le16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
private fun le32(v: Long) = ByteArray(4) { (v shr (8 * it)).toByte() }

/** The player's free field, the PC's script function known: null, or why not. */
private fun centerGate(fns: FieldItemFns, busy: Boolean, g: GameCalls): CenterResult? = when {
    fns.pc == null || !fieldItemCodeMatches(fns, g::read) || !pcCodeMatches(fns.pc, g::read) -> CenterResult.FAILED
    busy || g.call(fns.fieldControlsLocked) != 0L -> CenterResult.NOT_NOW
    else -> null
}

/** Party slot [slot]'s address if it still holds [personality] (not an egg); else why not. */
private fun centerMon(fns: FieldItemFns, slot: Int, personality: Long, g: GameCalls): Pair<Int?, CenterResult?> {
    val p = fns.party ?: return null to CenterResult.FAILED
    val count = (g.read(p.partyCount, 1)[0].toInt() and 0xFF).coerceAtMost(6)
    if (slot !in 0 until count) return null to CenterResult.PARTY_CHANGED
    val mon = (p.party + slot * p.monStride).toInt()
    if (g.call(p.getMonData, mon, MON_PERSONALITY) and 0xFFFFFFFFL != personality) return null to CenterResult.PARTY_CHANGED
    if (g.call(p.getMonData, mon, p.isEggField) != 0L) return null to CenterResult.EGG
    return mon to null
}

/** Runs [script] (its last bytes `releaseall; end`) on the field now. */
private fun runScript(fns: FieldItemFns, script: ByteArray, g: GameCalls): CenterResult {
    if (!g.write(PokemonCenter.SCRIPT, script)) return CenterResult.FAILED
    g.call(fns.pc!!.setupScript, PokemonCenter.SCRIPT.toInt())
    return CenterResult.OK
}

/** HEAL: the nurse's special and her jingle. Emu thread. */
fun centerHeal(fns: FieldItemFns, c: PokemonCenter.Found, busy: Boolean, g: GameCalls): CenterResult = runCatching {
    centerGate(fns, busy, g)?.let { return it }
    // lockall; special HealPlayerParty; playfanfare MUS_HEAL; waitfanfare; releaseall; end
    runScript(fns, byteArrayOf(0x69, 0x25) + le16(c.heal) + byteArrayOf(0x31) + le16(c.healSong) + byteArrayOf(0x32, 0x6B, 0x02), g)
}.getOrElse { CenterResult.FAILED }

/** NICKNAME: the game's naming screen for slot [slot]. Emu thread. */
fun centerNickname(fns: FieldItemFns, c: PokemonCenter.Found, slot: Int, personality: Long, busy: Boolean, g: GameCalls): CenterResult = runCatching {
    val special = c.nickname ?: return CenterResult.FAILED
    centerGate(fns, busy, g)?.let { return it }
    centerMon(fns, slot, personality, g).second?.let { return it }
    c.otIdNotPlayers?.let { fn ->
        g.write(c.var8004, le16(slot))
        g.call(fn)
        if ((g.read(c.varResult, 1)[0].toInt() and 0xFF) != 0) return CenterResult.TRADED
    }
    // lockall; setvar 0x8004, slot; fadescreen FADE_TO_BLACK; special ChangePokemonNickname; waitstate; releaseall; end
    runScript(fns, byteArrayOf(0x69, 0x16, 0x04, 0x80.toByte()) + le16(slot) + byteArrayOf(0x97.toByte(), 0x01, 0x25) + le16(special) +
        byteArrayOf(0x27, 0x6B, 0x02), g)
}.getOrElse { CenterResult.FAILED }

/** FORGET: move [moveIndex] (0-3) of slot [slot], which must still be [move]. Emu thread. */
fun centerForget(
    fns: FieldItemFns, c: PokemonCenter.Found, slot: Int, personality: Long, moveIndex: Int, move: Int, busy: Boolean, g: GameCalls,
): CenterResult = runCatching {
    val special = c.forget ?: return CenterResult.FAILED
    val p = fns.party ?: return CenterResult.FAILED
    centerGate(fns, busy, g)?.let { return it }
    val (mon, why) = centerMon(fns, slot, personality, g)
    why?.let { return it }
    val move1 = MON_MOVE1 + p.monFieldShift
    val moves = (0 until 4).map { g.call(p.getMonData, mon!!, move1 + it) }
    if (moveIndex !in 0 until 4 || moves[moveIndex] != move.toLong() || move == 0) return CenterResult.PARTY_CHANGED
    if (moves.count { it != 0L } <= 1) return CenterResult.LAST_MOVE
    if (move.toLong() == MOVE_SURF && !HmFree.active) {
        val count = (g.read(p.partyCount, 1)[0].toInt() and 0xFF).coerceAtMost(6)
        val others = (0 until count).filter { it != slot }.any { s ->
            val m = (p.party + s * p.monStride).toInt()
            g.call(p.getMonData, m, p.isEggField) == 0L && (0 until 4).any { g.call(p.getMonData, m, move1 + it) == MOVE_SURF }
        }
        if (!others) return CenterResult.LAST_SURFER
    }
    // lockall; setvar 0x8004, slot; setvar 0x8005, move; special MoveDeleterForgetMove; playfanfare MUS_MOVE_DELETED;
    // waitfanfare; releaseall; end
    runScript(fns, byteArrayOf(0x69, 0x16, 0x04, 0x80.toByte()) + le16(slot) + byteArrayOf(0x16, 0x05, 0x80.toByte()) + le16(moveIndex) +
        byteArrayOf(0x25) + le16(special) + byteArrayOf(0x31) + le16(c.forgetSong) + byteArrayOf(0x32, 0x6B, 0x02), g)
}.getOrElse { CenterResult.FAILED }

/** RELEARN on Ruby / Sapphire ([PokemonCenter.Found.relearnSpecial]): the Fallarbor tutor's own script for slot [slot] -
 * lockall; setvar 0x8004, slot; special DisplayMoveTutorMenu; waitstate; releaseall; end - the special fades out, opens the
 * screen and comes back to the field into the script by itself. Emu thread. */
fun centerRelearnScript(
    fns: FieldItemFns, c: PokemonCenter.Found, slot: Int, personality: Long, busy: Boolean, g: GameCalls,
): CenterResult = runCatching {
    val special = c.relearnSpecial ?: return CenterResult.FAILED
    centerGate(fns, busy, g)?.let { return it }
    centerMon(fns, slot, personality, g).second?.let { return it }
    runScript(fns, byteArrayOf(0x69, 0x16, 0x04, 0x80.toByte()) + le16(slot) + byteArrayOf(0x25) + le16(special) +
        byteArrayOf(0x27, 0x6B, 0x02), g)
}.getOrElse { CenterResult.FAILED }

/** RELEARN's first step: the checks, then the controls locked and the screen fading to black; [centerRelearnFinish] follows
 * once it's black ([TM_FADE_FRAMES]). Emu thread. */
fun centerRelearnStart(
    fns: FieldItemFns, c: PokemonCenter.Found, tm: TmFns, slot: Int, personality: Long, busy: Boolean, g: GameCalls,
): CenterResult = runCatching {
    if (c.relearn == null || !tmCodeMatches(tm, g::read)) return CenterResult.FAILED
    centerGate(fns, busy, g)?.let { return it }
    centerMon(fns, slot, personality, g).second?.let { return it }
    g.call(tm.lockControls)
    g.call(tm.fadeScreen, 1, 0)
    CenterResult.OK
}.getOrElse { CenterResult.FAILED }

/** RELEARN's second step, the screen black: the Move Tutor's screen for slot [slot], back to the field when it closes. If it
 * can't start, the field comes back as it was; [leftField] (something else took the game off the field during the fade):
 * nothing at all, as FLY does. Emu thread. */
fun centerRelearnFinish(
    fns: FieldItemFns, c: PokemonCenter.Found, tm: TmFns, slot: Int, personality: Long, g: GameCalls, leftField: Boolean = false,
): Boolean {
    if (leftField) return false
    val r = c.relearn ?: return false
    val ok = runCatching {
        if (centerMon(fns, slot, personality, g).second != null) return@runCatching false
        if (!g.write(c.var8004, le16(slot))) return@runCatching false
        // The field's way back: FieldCB_ContinueScriptHandleMusic fades in and runs this, which hands the controls back.
        if (runScript(fns, byteArrayOf(0x6B, 0x02), g) != CenterResult.OK) return@runCatching false
        c.windowFrame?.let { g.call(it) }
        g.call(tm.cleanupOverworld)
        g.write(r.fieldCallback, le32(r.continueScript))
        g.call(tm.setMainCallback2, r.init.toInt())
        true
    }.getOrDefault(false)
    if (!ok) runCatching { g.call(tm.fadeScreen, 0, 0); g.call(tm.unlockControls) }
    return ok
}

/** The level-up moves [species] could relearn at [level] that it doesn't [know] (GetMoveRelearnerMoves' rule): what the
 * Move Tutor's list would show. Null where this game's learnsets aren't located. */
fun relearnableMoves(t: PokedexTables, g: GuideTables?, species: Int, level: Int, know: Collection<Int>): List<Int>? =
    DexDetails.levelUp(t, g, species)?.filter { it.level <= level && it.move != 0 && it.move !in know }?.map { it.move }?.distinct()
