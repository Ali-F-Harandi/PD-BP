package com.pokedaisy.app.companion.data

/**
 * CHEATS' BUILT IN rows (GBA games the companion reads natively): cheats with no code to find, done through the game's
 * own memory as the companion maps it, each off until turned on and only while CHEATS is ON (achievements pause, as
 * for any cheat). The engine runs [step] between frames.
 *
 * - [Kind.INFINITE_HP]: in a battle, your Pokémon's HP back to full every frame (gBattleMons[0] / [2], [BattleMonLayout]
 *   hp / maxHp). A single hit bigger than its whole HP still knocks it out, as with the usual codes.
 * - [Kind.INFINITE_PP]: in a battle, a move's PP put back to what it had when the battle started.
 * - [Kind.MAX_MONEY]: money held at the most the game allows ([NativeConfig.maxMoney]), stored as the game stores it
 *   (XORed with the save's key, [readMoney]'s way); the save keeps it once the game saves.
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

    /** One game's running state: each of your battlers' PP as it came out (by who it is: species and moves). */
    class Session {
        private class Out(val who: ByteArray, val pp: ByteArray)
        private val out = HashMap<Int, Out>()

        /**
         * Applies [on] (with [cfg]) between frames: [read] / [write] the core's memory, [inBattle] the battle flag the
         * sample read. Writes only what differs from what's wanted. Returns how many writes it made (for the log).
         */
        fun step(cfg: NativeConfig, on: Set<Kind>, inBattle: Boolean,
                 read: (Long, Int) -> ByteArray?, write: (Long, ByteArray) -> Boolean): Int {
            var writes = 0
            if (!inBattle) out.clear()
            if (inBattle && cfg.battleMons != 0L && (Kind.INFINITE_HP in on || Kind.INFINITE_PP in on)) {
                val l = cfg.battleMonLayout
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
                    val who = mon.copyOfRange(l.species, l.species + 2) + mon.copyOfRange(l.moves, l.moves + 8)
                    val pp = mon.copyOfRange(l.pp, l.pp + 4)
                    val kept = out[battler]?.takeIf { it.who.contentEquals(who) }?.pp ?: pp.also { out[battler] = Out(who, it) }
                    if (Kind.INFINITE_PP in on && (0 until 4).any { (pp[it].toInt() and 0xFF) < (kept[it].toInt() and 0xFF) }) {
                        val fixed = ByteArray(4) { maxOf(pp[it].toInt() and 0xFF, kept[it].toInt() and 0xFF).toByte() }
                        if (write(base + l.pp, fixed)) writes++
                    }
                }
            }
            if (Kind.MAX_MONEY in on && cfg.moneyOff >= 0) writes += maxMoney(cfg, read, write)
            return writes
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
