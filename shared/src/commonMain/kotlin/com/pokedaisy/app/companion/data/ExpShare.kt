package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.i18n.tk
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import okio.Path

/**
 * EXP SHARE (SETTINGS > GAMEPLAY): the whole party gains EXP from a win, not only the Pokémon that fought.
 *
 * Gen 3's getexp (battle_script_commands.c's Cmd_getexp) pays the Pokémon whose bit is set in gSentPokesToOpponent (a byte per
 * foe flank, set as each one is sent out, cleared for a new foe), the EXP divided by how many there are; nothing else in the
 * games reads those bits. So:
 *  - SPLIT ([Mode.SPLIT]): every party Pokémon that isn't an egg counts as having fought ([mark], each frame: the game's own
 *    switch-ins only ever add bits) - the EXP shared out across the party, as the first games' Exp. All did.
 *  - FULL: the same, and its two divisions by that count (`bl __divsi3` after `adds r1, r5, #0`: with and without an
 *    Exp. Share held) are `nop`s ([Found.full]), so each one gets what one Pokémon alone would have. A held Exp. Share still
 *    adds its half, a Lucky Egg its boost, a traded Pokémon its own.
 *  - MODERN ([modernWrites]): the bits stay the game's own; whoever fought gets all of a win's EXP, the rest half.
 * Eggs are left out (the game never counts one, its sent-out bit is never set). Link battles and the Battle Frontier give no
 * EXP anyway.
 *
 * Found by agbcc's build of Cmd_getexp ([find]): FireRed / LeafGreen / Emerald in every language and the hacks on that code,
 * and (2026-11-18) Ruby / Sapphire's own build of it ([GETEXP_RS]) in every language. Games built from newer source with gcc
 * and CFRU's own routine (2026-12-02, [findNewer]), and the builds that changed it another way (2026-12-22, [findByWriter]):
 * the bits alone, ON / OFF. Hacks whose getexp already pays the whole party say so ([sharedByGame]). Played headless on FireRed rev 1 (a wild battle won three ways, every Pokémon's EXP read before and
 * after).
 */
object ExpShare {
    enum class Mode(val id: Int, val label: String) {
        OFF(0, tk("OFF")),
        SPLIT(1, tk("SPLIT")),
        FULL(2, tk("FULL EXP")),
        /** Gen 6's way (Game Boy carts, the GBA games on agbcc's getexp, HeartGold and SoulSilver: [Found.modern]): the ones
         * that fought get all of a win's EXP, the rest half - on the Game Boy in one line for the rest of the party, elsewhere
         * in the game's box for each. */
        MODERN(3, tk("MODERN"));

        /** What this mode runs as in a game without MODERN ([Found.modern] null): FULL EXP, the nearest. */
        fun effective(modernSupported: Boolean) = if (this == MODERN && !modernSupported) FULL else this

        companion object {
            fun of(id: Int) = entries.firstOrNull { it.id == id } ?: OFF
        }
    }

    /**
     * gSentPokesToOpponent (2 bytes), and FULL's two `nop`s. A Game Boy cart's ([GbGamePatches]): its one participants
     * byte ([width] 1), FULL's `ret`, and the battle byte ([battle]: Gen 1's wIsInBattle, read here; 0 = Gen 2's, which
     * [mark] is given) that says when that byte is the battle's: the same RAM is the field's and the PC's buffer outside
     * one. A DS game ([ds]) has none of them here: its native side (pk_nds.cpp's expShareTick) writes the battle's masks
     * and patches the battle overlay itself. [modern]: MODERN's writes where the game has them (a Game Boy cart's,
     * [GbGamePatches], FULL's `ret` among them; a GBA game's, [modernWrites]); empty = a DS game whose native side has it ([dsFind]); null = no MODERN.
     */
    class Found(val sentPokes: Long, val full: List<InstantText.Write>, val width: Int = 2, val ds: Boolean = false, val battle: Long = 0,
                val modern: List<InstantText.Write>? = null,
                /** Only the bits to mark, no division to patch ([findNewer]): the game itself decides how a win's EXP is
                 * divided, so SPLIT and FULL EXP are one choice there, shown as ON. */
                val gameDivides: Boolean = false) {

        /** The same places with MODERN's writes as the ones the patch set puts in (GameOptions' FULL slot). */
        fun asModern(): Found = Found(sentPokes, modern ?: full, width, ds, battle, modern, gameDivides)

        /** Whether [mode] marks the whole party as having fought ([mark]). MODERN on a GBA game doesn't: its getexp pays by the
         * game's own bits ([modernWrites]); a Game Boy cart's MODERN keeps the real ones itself. */
        fun marks(mode: Mode) = mode != Mode.OFF && (mode != Mode.MODERN || width == 1)
    }

    /**
     * The DS games EXP SHARE knows: Gen 4's US carts (Platinum rev 1, HeartGold, SoulSilver: pret's BtlCmd_CalcExpGain)
     * and Gen 5's (Black, White, Black 2, White 2: their battle overlay's EXP routine), at the addresses pk_nds_field.cpp
     * patches, checked headless; on every DS core (each one's glue tells its recompiler of the write). [hack]: a hack that
     * keeps retail's header and whose battle EXP code isn't proven the retail cart's ([DsWildRates.expShareUnproven]:
     * Heartfelt Gold's is hg-engine's; Renegade Platinum, Sacred Gold / Storm Silver and the Redux builds prove it).
     * Boundless Black 2 ([boundless], its own code IMWE; the builds [BoundlessBlack2.gen5QolProven]) replaced Black 2's EXP
     * routine in overlay 167 with its own (byte for byte the same in every build tried): each standing party Pokémon that
     * isn't an egg gets a win's EXP, the ones on the foe's who-fought-it list the whole, the rest half, with no division by
     * their count. So FULL's patch has nothing to change there ([Found.gameDivides]: OFF / ON); ON marks the whole party as
     * having fought (the native side's Gen 5 marking, Black 2's BTL_POKEPARAM lists), and all of it get the whole EXP.
     * MODERN: every Gen 4 cart, whose GetExp is one routine (read on the English and German HeartGold, and in pret's Platinum
     * and Diamond; the native side finds it by its code, changes nothing where it isn't there, and runs as FULL EXP then). Gen
     * 5's was never read.
     */
    fun dsFind(code: String, rev: Int, hack: Boolean, boundless: BoundlessBlack2.Build? = null): Found? = when {
        code == BoundlessBlack2.CODE -> if (BoundlessBlack2.gen5QolProven(boundless)) Found(0, emptyList(), ds = true, gameDivides = true) else null
        hack -> null
        code == "CPUE" && rev == 1 || rev == 0 && code in setOf("IPKE", "IPGE", "IRBO", "IRAO", "IREO", "IRDO") -> gen4Or5(code)
        // Diamond / Pearl (USA rev 5, and Europe's rev 13, the same code): Platinum's routine in their battle overlay
        // (pokediamond's CalcExperienceGain).
        code in setOf("ADAE", "APAE") && rev in setOf(5, 13) -> gen4Or5(code)
        (code to rev) in GEN4_OTHER_CARTS -> gen4Or5(code)
        else -> null
    }

    /** MODERN is in every Gen 4 cart but the Japanese Diamond / Pearl, whose GetExp another compiler made; not in Gen 5's. */
    private fun gen4Or5(code: String) =
        Found(0, emptyList(), ds = true, modern = if (code.startsWith("IR") || code == "ADAJ" || code == "APAJ") null else emptyList())

    /** The other Gen 4 carts (2026-11-24): their BtlCmd_CalcExpGain is the US carts' code at their own address
     * (pk_nds_field.cpp's EXP_GEN4_CARTS, found in each one's battle overlay; played on European SoulSilver: OFF / SPLIT /
     * FULL EXP gave a Pokémon that didn't fight 0 / a quarter / all of a win's EXP). German Platinum's is worked out from the French and Spanish carts and proven on the player's own
     * cart ([DsExpRoutine], through [DsWildRates.expShareUnproven]'s `hack`). */
    private val GEN4_OTHER_CARTS = setOf(
        "CPUE" to 0, "CPUE" to 10,   // Platinum rev 1's code (DsBag.SAME_CODE_BUILDS)
        "CPUF" to 0, "CPUS" to 0, "CPUD" to 0, "IPKD" to 0, "IPGD" to 0, "IPKF" to 0, "IPGF" to 0, "IPKE" to 10, "IPGE" to 10,
        "IPKS" to 0, "IPGS" to 0, "IPKI" to 0, "IPGI" to 0, "CPUI" to 0, "ADAI" to 5, "APAI" to 5,
        "ADAF" to 5, "APAF" to 5, "ADAS" to 5, "APAS" to 5, "ADAD" to 5, "APAD" to 5,
        "ADAK" to 0, "APAK" to 0,
        "ADAJ" to 0, "ADAJ" to 5, "APAJ" to 0, "APAJ" to 1, "APAJ" to 5, "APAJ" to 6, "IPKK" to 0, "IPGK" to 0, "IPKJ" to 0, "IPGJ" to 0,
    )

    private const val ROM_BASE = 0x08000000L
    private const val ANY = -1

    /** Cmd_getexp's start, through gSentPokesToOpponent's load (its call and literals left out). */
    private val GETEXP = sig("f0b54f464646c0b400260f480068503081460e4800684078????????0c4908700c4a022101400906490e891809788846")
    private const val SENT_POKES_LDR = 0x20
    /** Ruby / Sapphire's (pokeruby's atk23_getexp, every language and revision): r8 - r10 pushed the other way round, its
     * pools a word apart; gSentPokesToOpponent's load at +0x1E. The divisions and level checks below are FireRed's. */
    private val GETEXP_RS = sig("f0b557464e464546e0b40026??488246??4800684078??????????490870??4a022101400906490e891809788846")
    private const val SENT_POKES_LDR_RS = 0x1E
    private const val BODY = 0x300
    private val NOP2 = byteArrayOf(0xC0.toByte(), 0x46, 0xC0.toByte(), 0x46)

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
        val c = getexp(rom, at) ?: return if (at == null) findNewer(rom) ?: findByWriter(rom) else null
        if (c + BODY > rom.limit()) return null
        val sent = literal(rom, c + if (matches(rom, c, GETEXP_RS)) SENT_POKES_LDR_RS else SENT_POKES_LDR)
        if (sent !in 0x02000000L..0x0203FFFFL) return null
        // A hack's own switch answers "did this one fight?" ([ownTest]: Elysium, Crystal Advance Redux). With it off the bits
        // still decide, so they're marked; the divisions stay the hack's.
        if (ownTest(rom, c)) return Found(sent, emptyList(), gameDivides = true)
        // The division: the call after `movs r1, #7` (the yield * level / 7).
        val div = (0 until BODY - 6 step 2).firstNotNullOfOrNull { i ->
            if ((rom.getShort(c + i).toInt() and 0xFFFF) == 0x2107) blTarget(rom, c + i + 2) else null
        } ?: return null
        // `adds r0, rN, #0; adds r1, r5, #0; bl __divsi3`: the two divisions by how many fought.
        val sites = (0 until BODY - 8 step 2).filter { i ->
            (rom.get(c + i + 1).toInt() and 0xFF) == 0x1C && (rom.getShort(c + i + 2).toInt() and 0xFFFF) == 0x1C29 &&
                blTarget(rom, c + i + 4) == div
        }
        if (sites.size != 2) return null
        val full = sites.map { i ->
            val at = c + i + 4
            InstantText.Write(ROM_BASE + at, ByteArray(4) { rom.get(at + it) }, NOP2)
        }
        return Found(sent, full, modern = modernWrites(rom, c, sites, full))
    }

    /**
     * MODERN on agbcc's getexp ([c]; [divisions]: the two `adds r0, rN, #0; adds r1, r5, #0; bl __divsi3`, [full]: their
     * `nop`s), as Gen 6 pays a win: whoever fought all of it, the rest of the party half. The game's bits stay its own
     * ([Found.marks]) and three places are rewritten in the room they had:
     *  - the first division (an Exp. Share held: half the EXP over those that fought) starts from the whole EXP instead of
     *    the half; a holder's own part (gExpShareExp) still comes on top.
     *  - case 2's "holds an Exp. Share or fought?" becomes "isn't an egg?": the party pointer the level check after it works
     *    out, GetMonData's MON_DATA_IS_EGG, and an egg goes the level-100 Pokémon's way (its bit shifted out, the next one's
     *    turn). An empty slot has no HP and gets nothing, as a fainted one.
     *  - the amount, `if (sentInPokes & 1) damage = exp; else damage = 0`, becomes `if (!(sentInPokes & 1)) exp = max(exp / 2, 1)`.
     * Each Pokémon keeps its own "gained N EXP. Points!". The same in FireRed / LeafGreen, Emerald and Ruby / Sapphire but for
     * registers and pools, which are read from the code there; null where any of it reads another way.
     */
    private fun modernWrites(rom: LittleEndianReader, c: Int, divisions: List<Int>, full: List<InstantText.Write>): List<InstantText.Write>? {
        if (c + MODERN_BODY > rom.limit()) return null
        fun op(o: Int) = rom.getShort(c + o).toInt() and 0xFFFF
        /** Where the conditional branch / the `b` at [o] goes. */
        fun cond(o: Int) = o + 4 + 2 * (op(o) and 0xFF).toByte()
        fun jump(o: Int) = o + 4 + 2 * (((op(o) and 0x7FF) xor 0x400) - 0x400)
        fun bcond(cc: Int, at: Int, to: Int): Int? = ((to - at - 4) / 2).takeIf { it in -128..127 }?.let { 0xD000 or (cc shl 8) or (it and 0xFF) }
        fun b(at: Int, to: Int) = 0xE000 or ((to - at - 4) / 2 and 0x7FF)
        /** [ops] from [o] on, 4 bytes at most a write (pk_cheats_patch refuses more). */
        fun write(o: Int, ops: List<Int>) = ops.chunked(2).mapIndexed { i, two ->
            val at = c + o + 4 * i
            InstantText.Write(ROM_BASE + at, ByteArray(2 * two.size) { rom.get(at + it) }, ByteArray(2 * two.size) { (two[it / 2] shr (8 * (it % 2))).toByte() })
        }

        // `lsrs r1, r0, #16; cmp r6, #0; beq; lsrs r4, r0, #17; adds r0, r4, #0`: r1 = the whole EXP, r4 = half of it.
        val d = divisions[0]
        if (op(d - 8) != 0x0C01 || op(d - 6) != 0x2E00 || op(d - 4) and 0xFF00 != 0xD000 || op(d - 2) != 0x0C44 || op(d) != 0x1C20) return null

        // `cmp r4, #25; beq pays; ... movs r2, #1; ands r2, r0; cmp r2, #0; bne pays; lsrs r0, r0, #1; strb r0, [r1] ... b`.
        val q = (d until MODERN_BODY - 0x80 step 2).firstOrNull { op(it) == 0x2C19 && op(it + 2) and 0xFF00 == 0xD000 } ?: return null
        val t = (q + 4..q + 14 step 2).firstOrNull { op(it) == 0x2201 && op(it + 2) == 0x4002 && op(it + 4) == 0x2A00 && op(it + 6) and 0xFF00 == 0xD100 &&
            op(it + 8) == 0x0840 && op(it + 10) == 0x7008 } ?: return null
        val pays = cond(q + 2)
        val end = (t + 12..t + 18 step 2).firstOrNull { op(it) and 0xF800 == 0xE000 }?.plus(2) ?: return null
        if (cond(t + 6) != pays || pays < end || pays > end + 0x20) return null
        // `&gPlayerParty[expGetterMonId]; movs r1, #MON_DATA_LEVEL; bl GetMonData; cmp r0, #100; bne`, then a level 100's way.
        val pointer = ArrayList<Int>()
        var o = pays
        while (op(o) != 0x2138) {
            val w = op(o)
            if (pointer.size == 8 || w and 0xF000 == 0xA000 || w and 0xF000 == 0xB000 || w >= 0xC000) return null
            pointer += if (w and 0xF800 != 0x4800) w else {
                val words = ((((c + o + 4) and 3.inv()) + (w and 0xFF) * 4) - ((c + q + 2 * pointer.size + 4) and 3.inv())) / 4
                if (words > 0xFF) return null
                (w and 0xFF00) or words
            }
            o += 2
        }
        val getMonData = blTarget(rom, c + o + 2) ?: return null
        if (op(o + 6) != 0x2864 || op(o + 8) and 0xFF00 != 0xD100) return null
        val skips = o + 10
        val call = q + 2 * pointer.size + 2
        val far = getMonData - (c + call + 4)
        val egg = pointer + listOf(0x2100 or MON_DATA_IS_EGG, 0xF000 or (far shr 12 and 0x7FF), 0xF800 or (far shr 1 and 0x7FF), 0x2800,
            bcond(NE, call + 6, skips) ?: return null, b(call + 8, pays))
        if (q + 2 * egg.size > end) return null

        // `ldrb r0, [r0]; movs r3, #1; ands r3, r0; cmp r3, #0; beq other; ldr r1, =damage; mov rA, exp; ldrh r0, [rA]; str r0, [r1];
        // mov rD, r1; b on` ... `other: ldr r0, =damage; str r3, [r0]; mov rD, r0; on:`.
        val p = (skips until MODERN_BODY - 0x40 step 2).firstOrNull { op(it) == 0x7800 && op(it + 2) == 0x2301 && op(it + 4) == 0x4003 && op(it + 6) == 0x2B00 } ?: return null
        val other = cond(p + 8)
        val a = op(p + 12) and 7
        if (op(p + 8) and 0xFF00 != 0xD000 || op(p + 10) and 0xFF00 != 0x4900 || op(p + 12) and 0xFFC0 != 0x4640 || a !in 2..3 ||
            op(p + 14) != (0x8800 or (a shl 3)) || op(p + 16) != 0x6008 || op(p + 18) and 0xFF78 != 0x4608 ||
            op(p + 20) and 0xF800 != 0xE000 || other !in p + 22..MODERN_BODY - 6 || jump(p + 20) != other + 6 ||
            op(other) and 0xFF00 != 0x4800 || op(other + 2) != 0x6003 || op(other + 4) != op(p + 18) - 8 ||
            literal(rom, c + other) != literal(rom, c + p + 10)) return null
        val amount = listOf(0x7801, op(p + 12), op(p + 14), 0x0849, bcond(CS, p + 8, other) ?: return null, 0x0840,
            bcond(NE, p + 12, other) ?: return null, 0x2001, b(p + 16, other))
        return write(d, listOf(0x1C08, op(d + 2), 0x46C0, 0x46C0)) + full[1] + write(q, egg) + write(p, amount) +
            write(other, listOf(op(other) or 0x100, 0x6008, op(p + 18)))
    }

    private const val MODERN_BODY = 0x400
    private const val MON_DATA_IS_EGG = 0x2D
    private const val NE = 1
    private const val CS = 2

    /**
     * Where Cmd_getexp starts in [rom] (a ROM offset), only if the game runs it: its address is entry 0x23 (getexp) of a
     * battle script command table the code loads. CFRU's hacks (Radical Red, Unbound, Amethyst, Sword and Shield, GS
     * Chronicles) keep the old function but run their own from a new table, and the old table is no longer loaded by
     * anything: null there. Scans the whole ROM twice (about 50 ms for 32 MB).
     */
    internal fun getexp(rom: LittleEndianReader, at: Int? = null): Int? {
        val hits = ArrayList<Int>()
        var o = 0
        // A kit's place: the shape there, nothing else (the table check below still holds).
        if (at != null) {
            if (at % 4 == 0 && (matches(rom, at, GETEXP) || matches(rom, at, GETEXP_RS))) hits += at
        } else while (o + GETEXP.size <= rom.limit()) {
            if (rom.get(o) == 0xF0.toByte() && rom.get(o + 1) == 0xB5.toByte() && (matches(rom, o, GETEXP) || matches(rom, o, GETEXP_RS))) hits += o
            o += 4
        }
        val c = hits.singleOrNull() ?: return null
        val fn = (ROM_BASE + c + 1).toInt()
        val tables = HashSet<Int>()
        o = 0
        while (o + 4 <= rom.limit()) {
            if (rom.getInt(o) == fn && o >= CMD_GETEXP * 4) tables += (ROM_BASE + o - CMD_GETEXP * 4).toInt()
            o += 4
        }
        if (tables.isEmpty()) return null
        o = 0
        while (o + 4 <= rom.limit()) {
            if (rom.getInt(o) in tables) return c
            o += 4
        }
        return null
    }

    /**
     * gSentPokesToOpponent in a game whose getexp was built from C with gcc: pokeemerald-expansion and the hacks on it,
     * Recharged, Elite Redux, and CFRU's own routine (Radical Red, Unbound, Amethyst, GS Chronicles, Rhythm: FireRed's
     * address, read by CFRU's code). It still starts from `gSentPokesToOpponent[(gBattlerFainted & 2) >> 1]`, the only
     * byte array those games index by a battler's flank, and gcc writes that the same way wherever it lands: `lsls rI, rN,
     * #30`, `lsrs rI, rI, #31`, the array's address from the pool, `ldrb rD, [rB, rI]`. Found when the whole ROM has that
     * shape for one address only, in EWRAM, which the code also loads elsewhere (the battle's own setting of the bits).
     *
     * No patch comes with it ([Found.gameDivides]): how a win's EXP is divided among those that fought is the game's own
     * build setting there, so marking the whole party ([mark]) is all there is to do. On the two reference builds (1.15.2,
     * 1.16.3) the address is the ELF's gSentPokesToOpponent; 16 hacks give one address each, every one a battle fixture
     * covers holding the lead's bit; on Dreamstone Mysteries, the same wild battle won twice headless gave the four on the
     * bench twice the EXP with their bits set (its own share pays the bench half), and on Radical Red (two copies of the
     * lead on the bench) the bench gained nothing without them and its share with them.
     */
    internal fun findNewer(rom: LittleEndianReader): Found? {
        val n = rom.limit() and 3.inv()
        var found = 0L
        var i = 8
        while (i + 8 <= n) {
            val w = rom.getShort(i).toInt() and 0xFFFF
            // lsrs rI, rI, #31
            if (w and 0xFFC0 == 0x0FC0 && (w shr 3 and 7) == (w and 7)) {
                val index = w and 7
                val shifted = (1..3).any { (rom.getShort(i - 2 * it).toInt() and 0xFFC7) == (0x0780 or index) }
                if (shifted) for (k in 1..3) {
                    val x = rom.getShort(i + 2 * k).toInt() and 0xFFFF
                    if (x and 0xFE00 != 0x5C00) continue
                    val a = x shr 3 and 7
                    val b = x shr 6 and 7
                    val base = if (b == index) a else if (a == index) b else break
                    for (j in i - 8 until i + 2 * k step 2) {
                        val y = rom.getShort(j).toInt() and 0xFFFF
                        if (y and 0xF800 != 0x4800 || (y shr 8 and 7) != base) continue
                        val pool = ((j + 4) and 3.inv()) + (y and 0xFF) * 4
                        if (pool + 4 > n) continue
                        val addr = rom.getInt(pool).toLong() and 0xFFFFFFFFL
                        if (addr !in 0x02000000L..0x0203FFFEL) continue
                        if (found != 0L && found != addr) return null
                        found = addr
                    }
                    break
                }
            }
            i += 2
        }
        if (found == 0L) return null
        // The battle sets and clears those bits too: the same address in other pools.
        var loads = 0
        i = 0
        while (i + 4 <= n) {
            if ((rom.getInt(i).toLong() and 0xFFFFFFFFL) == found) loads++
            i += 4
        }
        return if (loads >= 2) Found(found, emptyList(), gameDivides = true) else null
    }

    /**
     * The same array where [findNewer]'s read isn't written that way (2026-12-22), by the code that writes it:
     *  - agbcc's builds whose getexp was changed (Quetzal, Monomyth, R.O.W.E., Super Mariomon, Epsilon Emerald, Pisces, Team
     *    Rocket Dragonsden, Celia's, Clover): the loop that sets every foe flank's byte ([RESET_LOOP]) is the retail games' byte for
     *    byte, and its literal is the array. Taken only when the getexp the battle runs reads it too ([readByGetexp]): the
     *    hacks whose own routine reads it another way (Hyper Emerald's, not played) keep the loop too, and stay N/A.
     *  - gcc's builds that shift before they mask (Platinum Emerald): `asrs rI, rX, #1`, `ands rI, rY`, then a byte read
     *    or written at [array, rI]: one address in the whole ROM, both read and written.
     * On 11 of these ROMs a wild battle was won twice headless with two copies of the lead on the bench: without the bits
     * the bench got nothing (or the half the game's own share pays), with them the lead's share.
     */
    internal fun findByWriter(rom: LittleEndianReader): Found? {
        val n = rom.limit() and 3.inv()
        val loops = ArrayList<Int>()
        var masked = 0L
        var several = false
        var read = false
        var written = false
        var i = 24
        while (i + 24 <= n) {
            val w = rom.getShort(i).toInt() and 0xFFFF
            if (w == RESET_LOOP[0] && RESET_LOOP.indices.all { (rom.getShort(i + 2 * it).toInt() and 0xFFFF) == RESET_LOOP[it] } &&
                (rom.getShort(i - 2).toInt() and 0xFF00) == 0x4D00) loops += i - 2
            else if (w and 0xFFC0 == 0x1040 || w and 0xFFC0 == 0x0840) maskedIndex(rom, i, n)?.let { (addr, write) ->
                if (masked != 0L && masked != addr) several = true
                masked = addr
                if (write) written = true else read = true
            }
            i += 2
        }
        val loop = loops.singleOrNull()?.let { literal(rom, it) }?.takeIf { it in EWRAM }
        if (loop != null) return if (readByGetexp(rom, loop)) Found(loop, emptyList(), gameDivides = true) else null
        return if (masked != 0L && !several && read && written) Found(masked, emptyList(), gameDivides = true) else null
    }

    /** `movs r4, #2; adds r0, r1, #0; ands r0, r4; asrs r0, r0, #1; adds r0, r0, r5; strb r3, [r0]; adds r1, #2`: agbcc's
     * loop in SetAllPlayersInBattle's reset (after `ldr r5, =gSentPokesToOpponent`), the same in every game it built. */
    private val RESET_LOOP = intArrayOf(0x2402, 0x1C08, 0x4020, 0x1040, 0x1940, 0x7003, 0x3102)

    /** The EWRAM array the shift at [i] ends up indexing after its mask, and whether by a write; null when it doesn't. */
    private fun maskedIndex(rom: LittleEndianReader, i: Int, n: Int): Pair<Long, Boolean>? {
        val index = rom.getShort(i).toInt() and 7
        val mask = (1..4).firstOrNull { (rom.getShort(i + 2 * it).toInt() and 0xFFC7) == (0x4000 or index) } ?: return null
        for (k in mask + 1..mask + 3) {
            val x = rom.getShort(i + 2 * k).toInt() and 0xFFFF
            val write = when (x and 0xFE00) { 0x5C00 -> false; 0x5400 -> true; else -> continue }
            val a = x shr 3 and 7
            val b = x shr 6 and 7
            val base = if (b == index) a else if (a == index) b else return null
            for (j in i + 2 * k - 2 downTo i - 22 step 2) {
                val y = rom.getShort(j).toInt() and 0xFFFF
                if (y and 0xF800 != 0x4800 || (y shr 8 and 7) != base) continue
                if (((j + 4) and 3.inv()) + (y and 0xFF) * 4 + 4 > n) return null
                return literal(rom, j).takeIf { it in EWRAM }?.let { it to write }
            }
            return null
        }
        return null
    }

    /**
     * Whether the battle's own getexp reads [array] by the fainted foe's flank: a load of it, `lsrs rI, #25` (the masked
     * bit, as agbcc shifts a u8; Clover's `lsrs rI, #1` comes before the load), `adds`, `ldrb`, within [READ_IN] bytes of the start of the function that is command 0x23
     * of a script command table the code loads.
     */
    private fun readByGetexp(rom: LittleEndianReader, array: Long): Boolean {
        val n = rom.limit() and 3.inv()
        val reads = ArrayList<Int>()
        for (pool in 0 until n step 4) {
            if ((rom.getInt(pool).toLong() and 0xFFFFFFFFL) != array) continue
            for (j in maxOf(2, pool - 1024) until pool step 2) {
                val y = rom.getShort(j).toInt() and 0xFFFF
                if (y and 0xF800 != 0x4800 || ((j + 4) and 3.inv()) + (y and 0xFF) * 4 != pool || j + 26 > n) continue
                val before = rom.getShort(j - 2).toInt() and 0xFFFF
                var index = if (before and 0xFFC0 == 0x0840) before and 7 else -1
                for (k in 1..11) {
                    val x = rom.getShort(j + 2 * k).toInt() and 0xFFFF
                    if (x and 0xFFC0 == 0x0E40) index = x and 7
                    else if (index >= 0 && x and 0xFE00 == 0x1800 && ((x shr 3 and 7) == index || (x shr 6 and 7) == index)) {
                        val load = rom.getShort(j + 2 * k + 2).toInt() and 0xFFFF
                        if (load and 0xFFC0 == 0x7800 && (load shr 3 and 7) == (x and 7)) reads += j
                        break
                    }
                }
            }
        }
        if (reads.isEmpty()) return false
        val tables = HashSet<Int>()
        for (o in CMD_GETEXP * 4 until n step 4) {
            val fn = (rom.getInt(o).toLong() and 0xFFFFFFFFL) - ROM_BASE - 1
            if (fn and 3L == 0L && reads.any { it - fn in 0..READ_IN }) tables += (ROM_BASE + o - CMD_GETEXP * 4).toInt()
        }
        return tables.isNotEmpty() && (0 until n step 4).any { rom.getInt(it) in tables }
    }

    private const val READ_IN = 0x140L
    private val EWRAM = 0x02000000L..0x0203FFFEL

    /** The "did this one fight?" test of retail's getexp (`ands r2, r0; cmp r2, #0`), this far in. */
    private const val OWN_TEST = 0x268
    private val shareCache = HashMap<String, Boolean>()

    private fun testOp(rom: LittleEndianReader, c: Int, o: Int) = rom.getShort(c + OWN_TEST + o).toInt() and 0xFFFF

    /** The test sent to a routine of the hack's: `ldr r2, =hook; bx r2` ... `pop {r2}; cmp r2, #0`. */
    private fun ownTest(rom: LittleEndianReader, c: Int): Boolean = matches(rom, c, GETEXP) &&
        testOp(rom, c, -8) == 0x4A00 && testOp(rom, c, -6) == 0x4710 && testOp(rom, c, 0) == 0xBC04 && testOp(rom, c, 2) == 0x2A00

    /**
     * Whether the game pays the whole party itself, always (2026-12-22): a FireRed hack whose getexp is retail's with that
     * test made to pass for everyone, `movs r2, #1; cmp r2, #0` (Odyssey, Let's Go Pikachu / Eevee; a wild battle won
     * headless gave the bench the lead's EXP). Marking the bits changes nothing there, so [find] stays null and the row
     * reads ON, greyed. Reads the file: off the UI thread; cached per file.
     */
    fun sharedByGame(rom: Path): Boolean {
        val key = fileKey(rom)
        synchronized(lock) { shareCache[key]?.let { return it } }
        val found = runCatching { withRomFile(rom) { sharedByGame(FileLittleEndian(it)) } }.getOrDefault(false)
        synchronized(lock) { shareCache[key] = found }
        return found
    }

    internal fun sharedByGame(rom: LittleEndianReader): Boolean {
        val c = getexp(rom)?.takeIf { matches(rom, it, GETEXP) && it + BODY <= rom.limit() } ?: return false
        return testOp(rom, c, 0) == 0x2201 && testOp(rom, c, 2) == 0x2A00
    }

    /** getexp's command number (B_SCR_OP_GETEXP) in every Gen 3 game. */
    private const val CMD_GETEXP = 0x23

    /**
     * SPLIT / FULL's every frame: both flanks' bits set to [mask] (the party's slots that aren't eggs) if they aren't already.
     * Emu thread.
     */
    fun mark(f: Found, mask: Int, read: (Long, Int) -> ByteArray, write: (Long, ByteArray) -> Boolean, gbBattle: Long = 0) {
        if (f.width == 1) {
            // A Game Boy cart: only while its battle byte says a wild (1) or trainer (2) battle is on. Outside one the
            // participants byte is other RAM (Gen 2's: the field's tiles round the player, a PC box being saved). No
            // battle byte known: nothing written.
            val at = if (f.battle != 0L) f.battle else gbBattle
            if (at == 0L) return
            val battle = read(at, 1).firstOrNull()?.toInt()?.and(0xFF) ?: return
            if (battle != 1 && battle != 2) return
        }
        val now = read(f.sentPokes, f.width)
        val m = mask.toByte()
        if (now.size == f.width && now.all { it == m }) return
        if (f.gameDivides) {
            // Found by its shape in the code, so one more look before a write: the bytes there must read as the game's
            // own sent-in bits - somebody sent in (the game clears both for a new battle and sets the lead's), and no
            // bit past the sixth party slot.
            val bits = now.fold(0) { acc, b -> acc or (b.toInt() and 0xFF) }
            if (now.size != f.width || bits == 0 || bits and 0xC0 != 0) return
        }
        write(f.sentPokes, ByteArray(f.width) { m })
    }

    /** The party slots that aren't eggs or fainted, as getexp's bits (Gen 1 counts a fainted one's bit in its division). */
    fun maskOf(party: List<MonView>): Int =
        party.take(6).withIndex().filter { !it.value.isEgg && it.value.species > 0 && it.value.hp > 0 }.fold(0) { m, (i, _) -> m or (1 shl i) }

    private fun matches(rom: LittleEndianReader, at: Int, s: IntArray): Boolean {
        if (at < 0 || at + s.size > rom.limit()) return false
        for (i in s.indices) if (s[i] != ANY && (rom.get(at + i).toInt() and 0xFF) != s[i]) return false
        return true
    }

    private fun literal(rom: LittleEndianReader, at: Int): Long {
        val ins = rom.getShort(at).toInt() and 0xFFFF
        return rom.getInt(((at + 4) and 3.inv()) + ((ins and 0xFF) shl 2)).toLong() and 0xFFFFFFFFL
    }

    private fun blTarget(rom: LittleEndianReader, at: Int): Int? {
        val h1 = rom.getShort(at).toInt() and 0xFFFF
        val h2 = rom.getShort(at + 2).toInt() and 0xFFFF
        if (h1 and 0xF800 != 0xF000 || h2 and 0xF800 != 0xF800) return null
        var hi = h1 and 0x7FF
        if (hi and 0x400 != 0) hi -= 0x800
        return at + 4 + (hi shl 12) + ((h2 and 0x7FF) shl 1)
    }

    private fun sig(hex: String) = IntArray(hex.length / 2) { i ->
        val p = hex.substring(i * 2, i * 2 + 2)
        if (p == "??") ANY else p.toInt(16)
    }
}
