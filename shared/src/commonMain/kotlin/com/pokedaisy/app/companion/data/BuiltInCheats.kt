package com.pokedaisy.app.companion.data

/**
 * CHEATS' BUILT IN rows (GBA games the companion reads natively): cheats with no code to find, done through the game's
 * own memory as the companion maps it, each off until turned on and only while CHEATS is ON (achievements pause, as
 * for any cheat). The engine runs [step] between frames.
 *
 * - [Kind.INFINITE_HP]: in a battle, your Pokémon's HP back to full every frame (gBattleMons[0] / [2], [BattleMonLayout]
 *   hp / maxHp) and its party record's with it ([PartyRefill]). A single hit bigger than its whole HP still knocks it out,
 *   as with the usual codes.
 * - [Kind.INFINITE_PP]: in a battle, a move's PP put back to what it had when the battle started, in both places too.
 * - [Kind.MAX_MONEY]: money held at the most the game allows ([NativeConfig.maxMoney]), stored as the game stores it
 *   (XORed with the save's key, [readMoney]'s way); the save keeps it once the game saves.
 *
 * The Gen 5 DS games (Black, White, Black 2, White 2: [GEN5_CARTS]) run the same three through [Session.stepGen5], on
 * their own structures: the battle's BTL_POKEPARAMs (both of the main module's copies, [Gen5Battle.offParties2]) and the
 * save image's money ([Gen5Config.moneyOff], plain, at most [GEN5_MAX_MONEY]). The Gen 4 ones (Platinum, HeartGold,
 * SoulSilver: [GEN4_CARTS]) through [Session.stepGen4]: the BattleContext's BattleMons and the battle party's records, and
 * the save's TrainerInfo money (at most [GEN4_MAX_MONEY]).
 */
object BuiltInCheats {
    enum class Kind(val label: String) { INFINITE_HP("INFINITE HP"), INFINITE_PP("INFINITE PP"), MAX_MONEY("MAX MONEY") }

    /** The kinds [cfg] can run: the battle ones need the battlers mapped, money its offset. */
    fun supported(cfg: NativeConfig?): List<Kind> {
        if (cfg == null) return emptyList()
        return buildList {
            if (cfg.battleMons != 0L) { add(Kind.INFINITE_HP); add(Kind.INFINITE_PP) }
            if (cfg.moneyOff >= 0) add(Kind.MAX_MONEY)
        }
    }

    /** The Gen 5 carts (code + revision) the built-ins were played on headless, 2026-12-13: the US / Europe Black, White,
     * Black 2 and White 2 (a wild battle each with the writes made every frame, money through a save and a reboot). */
    val GEN5_CARTS = setOf("IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0)

    /** The most money a Gen 5 game holds. */
    const val GEN5_MAX_MONEY = 9_999_999L

    /** The Gen 4 carts the built-ins were played on headless, 2026-12-13: Platinum (USA, rev 1), HeartGold and SoulSilver
     * (USA) (a wild battle each with the writes made every frame, money through a save and a reboot). */
    val GEN4_CARTS = setOf("CPUE" to 1, "IPKE" to 0, "IPGE" to 0) + DsBag.SAME_CODE_BUILDS

    /** The most money a Gen 4 game holds (trainer_info.c's MONEY_MAX in both decomps). */
    const val GEN4_MAX_MONEY = 999_999L

    /** The kinds a DS game can run: all three on a [GEN4_CARTS] / [GEN5_CARTS] cart that isn't a hack on its header, or on Boundless Black 2
     * ([boundless], its own code IMWE) on a build Black 2's helpers were tried on ([BoundlessBlack2.gen5QolProven]): its
     * battle keeps Black 2's main module and BTL_POKEPARAMs, its save image Black 2's money (played headless, 2026-12-14);
     * none elsewhere. */
    fun supportedDs(code: String, rev: Int, hackHeader: Boolean, boundless: BoundlessBlack2.Build? = null): List<Kind> =
        if (!hackHeader && ((code to rev) in GEN5_CARTS || (code to rev) in GEN4_CARTS) ||
            code == BoundlessBlack2.CODE && BoundlessBlack2.gen5QolProven(boundless)) Kind.entries.toList() else emptyList()

    /** The party records are looked at every this many frames of a battle: decoding them each frame is work, and a battle
     * goes on for longer than this after its last move or hit. */
    private const val PARTY_EVERY = 8

    /** One game's running state: each of your battlers' PP as it came out (by who it is: species and moves). */
    class Session {
        private class Out(val who: ByteArray, val pp: ByteArray)
        private val out = HashMap<Int, Out>()
        /** Frames of this battle, for the party records' slower look ([PARTY_EVERY]). */
        private var battleFrames = 0

        /**
         * Applies [on] (with [cfg]) between frames: [read] / [write] the core's memory, [inBattle] the battle flag the
         * sample read. Writes only what differs from what's wanted. Returns how many writes it made (for the log).
         */
        fun step(cfg: NativeConfig, on: Set<Kind>, inBattle: Boolean,
                 read: (Long, Int) -> ByteArray?, write: (Long, ByteArray) -> Boolean): Int {
            var writes = 0
            if (!inBattle) { out.clear(); battleFrames = 0 }
            if (inBattle && cfg.battleMons != 0L && (Kind.INFINITE_HP in on || Kind.INFINITE_PP in on)) {
                val l = cfg.battleMonLayout
                val party = if (cfg.playerParty != 0L && battleFrames++ % PARTY_EVERY == 0) read(cfg.playerParty, PARTY_SIZE * cfg.monStride) else null
                val slots = if (party != null && cfg.battlerPartyIndexes != 0L) read(cfg.battlerPartyIndexes, 8) else null
                for (battler in intArrayOf(0, 2)) {
                    val base = cfg.battleMons + battler.toLong() * l.size
                    val mon = read(base, l.size) ?: continue
                    if (u16le(mon, l.species) and l.speciesMask == 0) continue
                    if (Kind.INFINITE_HP in on) {
                        val hp = u16le(mon, l.hp)
                        val max = u16le(mon, l.maxHp)
                        if (hp in 1 until max && write(base + l.hp, byteArrayOf(max.toByte(), (max shr 8).toByte()))) writes++
                    }
                    // A Pokémon switched in is another one: its PP as it came out is what's kept.
                    // Two alike (same species and moves) are told apart by level and personality: one with PP Ups would
                    // lend the other more PP than it can have, and the party keeps it.
                    val who = mon.copyOfRange(l.species, l.species + 2) + mon.copyOfRange(l.moves, l.moves + 8) + mon[l.level] +
                        (if (l.personality >= 0) mon.copyOfRange(l.personality, l.personality + 4) else ByteArray(0))
                    val pp = mon.copyOfRange(l.pp, l.pp + 4)
                    val kept = out[battler]?.takeIf { it.who.contentEquals(who) }?.pp ?: pp.also { out[battler] = Out(who, it) }
                    // PP that went up (an Ether), or that the last battle's copy had lower: this is what's kept now.
                    for (i in 0 until 4) if ((pp[i].toInt() and 0xFF) > (kept[i].toInt() and 0xFF)) kept[i] = pp[i]
                    if (Kind.INFINITE_PP in on && (0 until 4).any { (pp[it].toInt() and 0xFF) < (kept[it].toInt() and 0xFF) }) {
                        val fixed = ByteArray(4) { maxOf(pp[it].toInt() and 0xFF, kept[it].toInt() and 0xFF).toByte() }
                        if (write(base + l.pp, fixed)) writes++
                    }
                    // Its record in the party, which is what's left of it after the battle. Not a battler at 0 HP: the game
                    // is about to put that in its record.
                    if (party == null) continue
                    val slot = PartyRefill.slot(party, cfg.monStride, cfg, mon, slots?.let { u16le(it, battler * 2) } ?: -1) ?: continue
                    val keptPp = if (Kind.INFINITE_PP in on) IntArray(4) { kept[it].toInt() and 0xFF } else null
                    val hp = Kind.INFINITE_HP in on && u16le(mon, l.hp) > 0
                    for (p in PartyRefill.patches(party, slot * cfg.monStride, cfg, keptPp, hp))
                        if (write(cfg.playerParty + slot * cfg.monStride + p.off, p.bytes)) writes++
                }
            }
            if (Kind.MAX_MONEY in on && cfg.moneyOff >= 0) writes += maxMoney(cfg, read, write)
            return writes
        }

        /**
         * [step] for a Gen 5 DS game ([cfg], its battle read from the running proc itself: [Gen5Battle]). In a battle, each
         * of the player's Pokémon out (the battle party's first one, two in a double battle, three in a triple or rotation
         * battle) is written in both of the battle's copies, matched by its id ([GEN5_POKE_ID]): HP to its max while above 0
         * (a fainted one stays fainted), PP back to what it had when it came out. A hit bigger than its whole HP (recoil
         * too) still knocks it out, as with the usual codes. The game writes the battle's HP and PP into the party when the
         * battle ends. Money: the save image's u32 held at [GEN5_MAX_MONEY].
         */
        fun stepGen5(cfg: Gen5Config, on: Set<Kind>, read: (Long, Int) -> ByteArray?, write: (Long, ByteArray) -> Boolean): Int {
            val battle = cfg.battle?.let { gen5Battle(it, cfg.maxSpecies, on, read, write) } ?: 0.also { out.clear() }
            return battle + gen5Money(cfg, on, read, write)
        }

        /** [stepGen5]'s battle, by its engine's own layout ([b]); null outside such a battle. */
        private fun gen5Battle(b: Gen5Battle, maxSpecies: Int, on: Set<Kind>, read: (Long, Int) -> ByteArray?, write: (Long, ByteArray) -> Boolean): Int? {
            var writes = 0
            val main = (if (Kind.INFINITE_HP in on || Kind.INFINITE_PP in on) gen5BattleMain(b, read) else null) ?: return null
            val rule = read(main.second + b.offRule, 4)?.let { u32le(it, 0) } ?: 0L
            val outCount = when (rule) { 0L -> 1; 1L -> 2; else -> 3 }
            val lists = longArrayOf(main.first + b.offParties, main.first + b.offParties2)
                .map { a -> read(a, PARTY_SIZE * 4)?.let { w -> LongArray(PARTY_SIZE) { u32le(w, it * 4) } } }
            val first = lists[0] ?: return writes
            for (i in 0 until outCount) {
                val a = first[i].takeIf { inRam(it) } ?: continue
                val mon = read(a, GEN5_BTL_SIZE) ?: continue
                val species = u16le(mon, GEN5_BTL_SPECIES)
                if (species !in 1..maxSpecies) continue
                val id = mon[GEN5_POKE_ID].toInt() and 0xFF
                // The same Pokémon in the second copy, by its id.
                val twin = lists[1]?.firstOrNull { inRam(it) && read(it + GEN5_POKE_ID, 1)?.get(0)?.toInt()?.and(0xFF) == id }
                val who = mon.copyOfRange(GEN5_BTL_SPECIES, GEN5_BTL_SPECIES + 2) +
                    ByteArray(8) { mon[GEN5_BTL_MOVES + (it / 2) * GEN5_BTL_MOVE_SIZE + it % 2] }
                val pp = ByteArray(4) { mon[GEN5_BTL_MOVES + it * GEN5_BTL_MOVE_SIZE + 2] }
                val key = 0x100 + id
                val kept = out[key]?.takeIf { it.who.contentEquals(who) }?.pp ?: pp.also { out[key] = Out(who, it) }
                for (addr in listOfNotNull(a, twin)) {
                    val m = if (addr == a) mon else read(addr, GEN5_BTL_SIZE) ?: continue
                    if (Kind.INFINITE_HP in on) {
                        val hp = u16le(m, GEN5_BTL_HP)
                        val max = u16le(m, GEN5_BTL_MAX_HP)
                        if (hp in 1 until max && write(addr + GEN5_BTL_HP, byteArrayOf(max.toByte(), (max shr 8).toByte()))) writes++
                    }
                    if (Kind.INFINITE_PP in on) for (k in 0 until 4) {
                        val move = GEN5_BTL_MOVES + k * GEN5_BTL_MOVE_SIZE
                        val shown = move + GEN5_BTL_MOVE_SHOWN
                        // The shown half is another move's under Transform and Mimic: its PP is left alone then.
                        for (o in if (u16le(m, shown) == u16le(m, move)) intArrayOf(move, shown) else intArrayOf(move))
                            if ((m[o + 2].toInt() and 0xFF) < (kept[k].toInt() and 0xFF) && write(addr + o + 2, byteArrayOf(kept[k]))) writes++
                    }
                }
            }
            return writes
        }

        /**
         * [step] for a Gen 4 DS game ([cfg], its battle the field's child app's BattleSystem: [Gen4Battle]). In a battle,
         * each of the player's own Pokémon out (battler 0, and 2 in a double battle; a partner's in a multi battle sits in
         * another party and is left alone) is written in both places the battle keeps it: its BattleMon in the BattleContext
         * and its record in the battle's party (BattleSystem.parties[0], matched by personality), which the battle copies
         * the BattleMon into after each hit and each move (BattleMon_CopyToParty) and hands back to the save when it ends.
         * HP to its max while above 0 (a fainted one stays fainted), PP back to what it had when it came out; the record's
         * PP only while its moves are the BattleMon's (not under a transformation). Money: TrainerInfo's u32 in the save in
         * RAM held at [GEN4_MAX_MONEY].
         */
        fun stepGen4(cfg: Gen4Config, on: Set<Kind>, read: (Long, Int) -> ByteArray?, write: (Long, ByteArray) -> Boolean): Int {
            // A battle on Black 2's engine (Platinum Reforged's) is that engine's to write.
            cfg.gen5Battle?.let { gen5Battle(it, cfg.maxSpecies, on, read, write) }?.let { return it + gen4Money(cfg, on, read, write) }
            var writes = 0
            val b = cfg.battle
            val reader = object : MemoryReader {
                override fun readCoreMemory(addr: Long, size: Int): ByteArray = read(addr, size) ?: ByteArray(size)
            }
            val bs = if (b != null && (Kind.INFINITE_HP in on || Kind.INFINITE_PP in on)) gen4BattleSystem(reader, b) else null
            if (bs == null || b == null) out.clear() else {
                fun p(a: Long) = read(a, 4)?.let { u32le(it, 0) } ?: 0L
                val ctx = p(bs + b.offBattleCtx)
                val party = p(bs + b.offParties)
                if (inRam(ctx) && inRam(party)) {
                    val count = p(party + 4).toInt().coerceIn(0, PARTY_SIZE)
                    val records = read(party + 8, PARTY_SIZE * GEN4_MON_SIZE)
                    for (battler in intArrayOf(BATTLE_POS_PLAYER_LEFT, BATTLE_POS_PLAYER_RIGHT)) {
                        if (records == null) break
                        val addr = ctx + b.offBattleMons + battler.toLong() * b.battleMonSize
                        val mon = read(addr, b.battleMonSize) ?: continue
                        if (u16le(mon, GEN4_BTL_SPECIES) !in 1..cfg.maxSpecies) continue
                        val personality = u32le(mon, GEN4_BTL_PERSONALITY)
                        val slot = (0 until count).firstOrNull { u32le(records, it * GEN4_MON_SIZE) == personality } ?: continue
                        val who = mon.copyOfRange(GEN4_BTL_PERSONALITY, GEN4_BTL_PERSONALITY + 4) +
                            mon.copyOfRange(GEN4_BTL_SPECIES, GEN4_BTL_SPECIES + 2) + mon.copyOfRange(GEN4_BTL_MOVES, GEN4_BTL_MOVES + 8)
                        val pp = mon.copyOfRange(GEN4_BTL_PP, GEN4_BTL_PP + 4)
                        val key = 0x200 + battler
                        val kept = out[key]?.takeIf { it.who.contentEquals(who) }?.pp ?: pp.also { out[key] = Out(who, it) }
                        val hp = u32le(mon, GEN4_BTL_HP).toInt()
                        val max = u32le(mon, GEN4_BTL_MAX_HP).toInt()
                        if (Kind.INFINITE_HP in on && hp in 1 until max &&
                            write(addr + GEN4_BTL_HP, ByteArray(4) { (max shr (8 * it)).toByte() })) writes++
                        if (Kind.INFINITE_PP in on && (0 until 4).any { (pp[it].toInt() and 0xFF) < (kept[it].toInt() and 0xFF) }) {
                            val fixed = ByteArray(4) { maxOf(pp[it].toInt() and 0xFF, kept[it].toInt() and 0xFF).toByte() }
                            if (write(addr + GEN4_BTL_PP, fixed)) writes++
                        }
                        // The battle party's record: its HP and PP the same way, written whole (its checksum and encryption).
                        val recAddr = party + 8 + slot.toLong() * GEN4_MON_SIZE
                        val rec = records.copyOfRange(slot * GEN4_MON_SIZE, (slot + 1) * GEN4_MON_SIZE)
                        val now = decodeGen4PartyMon(rec, 0, cfg.maxSpecies) ?: continue
                        val wantHp = if (Kind.INFINITE_HP in on && now.hp in 1 until now.maxHp) now.maxHp else null
                        val sameMoves = (0 until 4).all { now.moves[it] == u16le(mon, GEN4_BTL_MOVES + it * 2) }
                        val wantPp = if (Kind.INFINITE_PP in on && sameMoves && (0 until 4).any { now.pp[it] < (kept[it].toInt() and 0xFF) })
                            ByteArray(4) { maxOf(now.pp[it], kept[it].toInt() and 0xFF).toByte() } else null
                        if (wantHp == null && wantPp == null) continue
                        // Not while the game is reading it (a Bad Egg, DsCenter): the next frame does.
                        val open = DsCenter.open(rec, gen5 = false)?.takeIf { it.atRest } ?: continue
                        if (wantHp != null) { open.party[6] = wantHp.toByte(); open.party[7] = (wantHp shr 8).toByte() }
                        wantPp?.copyInto(open.blocks, open.block('B') + 8, 0, 4)
                        if (write(recAddr, open.close())) writes++
                    }
                }
            }
            return writes + gen4Money(cfg, on, read, write)
        }

        private fun gen4Money(cfg: Gen4Config, on: Set<Kind>, read: (Long, Int) -> ByteArray?, write: (Long, ByteArray) -> Boolean): Int {
            if (Kind.MAX_MONEY !in on) return 0
            val save = read(cfg.saveDataPtr, 4)?.let { u32le(it, 0) } ?: return 0
            if (save !in 0x02000000L until 0x023E0000L) return 0
            val at = save + cfg.bodyOff + cfg.trainerOff + GEN4_TRAINER_MONEY
            val now = read(at, 4)?.let { u32le(it, 0) } ?: return 0
            if (now == GEN4_MAX_MONEY) return 0
            return if (write(at, ByteArray(4) { (GEN4_MAX_MONEY shr (8 * it)).toByte() })) 1 else 0
        }

        private fun gen5Money(cfg: Gen5Config, on: Set<Kind>, read: (Long, Int) -> ByteArray?, write: (Long, ByteArray) -> Boolean): Int {
            if (Kind.MAX_MONEY !in on) return 0
            val img = gen5Image({ a, n -> read(a, n) ?: ByteArray(n) }, cfg)
            if (img < 0) return 0
            val now = read(img + cfg.moneyOff, 4)?.let { u32le(it, 0) } ?: return 0
            if (now == GEN5_MAX_MONEY) return 0
            return if (write(img + cfg.moneyOff, ByteArray(4) { (GEN5_MAX_MONEY shr (8 * it)).toByte() })) 1 else 0
        }

        private fun maxMoney(cfg: NativeConfig, read: (Long, Int) -> ByteArray?, write: (Long, ByteArray) -> Boolean): Int {
            fun ptr(p: Long) = if (cfg.staticSaveBlocks) p else read(p, 4)?.let { u32le(it, 0) } ?: 0L
            val sb1 = ptr(cfg.saveBlock1Ptr)
            if (sb1 !in 0x02000000L until 0x04000000L) return 0
            var key = 0L
            if (cfg.encryptionKeyOff >= 0) {
                val sb2 = ptr(cfg.saveBlock2Ptr)
                if (sb2 !in 0x02000000L until 0x04000000L) return 0
                key = read(sb2 + cfg.encryptionKeyOff, 4)?.let { u32le(it, 0) } ?: return 0
            }
            val stored = cfg.maxMoney xor key
            val now = read(sb1 + cfg.moneyOff, 4)?.let { u32le(it, 0) } ?: return 0
            if (now == stored) return 0
            return if (write(sb1 + cfg.moneyOff, ByteArray(4) { (stored shr (8 * it)).toByte() })) 1 else 0
        }
    }
}

// A Gen 5 BTL_POKEPARAM's fields the built-ins touch (decodeGen5BattleMon reads the same): species, max HP, HP, and four
// 14-byte moves { u16 move, u8 pp, u8 max pp, ... }.
private const val GEN5_BTL_SIZE = 0x140
private const val GEN5_BTL_SPECIES = 0x0C
private const val GEN5_BTL_MAX_HP = 0x0E
private const val GEN5_BTL_HP = 0x10
private const val GEN5_BTL_MOVES = 0x104
private const val GEN5_BTL_MOVE_SIZE = 14
/** A move slot's second half, laid out as its first (move, PP, max PP): the one the move panel shows and a move is paid from
 * (headless in a double battle on Black 2's engine, 2026-12-26: with only the first put back the panel still counted down). */
private const val GEN5_BTL_MOVE_SHOWN = 6

// A Gen 4 BattleMon's fields the built-ins touch (decodeGen4BattleMon reads the same): species, moves, PP, HP and max HP
// (s32 / u32), the personality.
private const val GEN4_BTL_SPECIES = 0x00
private const val GEN4_BTL_MOVES = 0x0C
private const val GEN4_BTL_PP = 0x2C
private const val GEN4_BTL_HP = 0x4C
private const val GEN4_BTL_MAX_HP = 0x50
private const val GEN4_BTL_PERSONALITY = 0x68

/** TrainerInfo.money (the save's SAVE_TABLE_ENTRY_PLAYER, [Gen4Config.trainerOff]). */
private const val GEN4_TRAINER_MONEY = 0x14

private fun inRam(a: Long) = a in 0x02000000L until 0x02400000L

/** The running battle's main module and its setup (BATTLE_SETUP_PARAM), or null outside a battle ([Gen5Battle]). */
private fun gen5BattleMain(b: Gen5Battle, read: (Long, Int) -> ByteArray?): Pair<Long, Long>? {
    fun p(a: Long) = read(a, 4)?.let { u32le(it, 0) } ?: 0L
    val proc = gen5BattleProc(b, ::p) ?: return null
    val main = p(proc + b.offProcWork).takeIf { inRam(it) } ?: return null
    val param = p(proc + b.offProcParam).takeIf { inRam(it) } ?: return null
    return main to param
}
