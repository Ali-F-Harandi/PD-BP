package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.BattleMonLayout
import com.pokedaisy.app.companion.data.BoxRecordFormat
import com.pokedaisy.app.companion.data.ItemFlagsBag
import com.pokedaisy.app.companion.data.NativeConfig
import com.pokedaisy.app.companion.data.PartyMonLayout
import com.pokedaisy.app.companion.data.PcStorageLayout
import com.pokedaisy.app.companion.data.WildLayout
import com.pokedaisy.app.companion.data.WildOdds

/**
 * The records a kit spells out itself since 1.7.2 (`[config.partyMonLayout]`, `battleMonLayout`, `pcStorage`,
 * `itemFlagsBag`, `[config.guideTables.wildLayout]`; docs/game-kits/README.md's "A game with its own records"): every
 * field they name must be inside the record, so the readers, which trust the built-in layouts, never read past one. Only
 * what the kit's base doesn't have is checked. scripts/kit_check.py's `check_layouts` has the same rules.
 */
object KitLayoutChecks {
    private val ROM = 0x08000000L..0x09FFFFFFL
    private val EWRAM = 0x02000000L..0x0203FFFFL

    fun check(c: NativeConfig, base: NativeConfig?, where: String) {
        if (c.partyMonLayout != base?.partyMonLayout || c.monStride != base.monStride) {
            party(c.partyMonLayout, "$where.partyMonLayout")
            if (c.monStride !in c.partyMonLayout.size..MAX_MON) throw KitError("`$where.monStride` is the party layout's size (${c.partyMonLayout.size}) to $MAX_MON")
        }
        if (c.battleMonLayout != base?.battleMonLayout) battle(c.battleMonLayout, "$where.battleMonLayout")
        if (c.pcStorage != base?.pcStorage) storage(c.pcStorage, "$where.pcStorage")
        c.itemFlagsBag?.takeIf { it != base?.itemFlagsBag }?.let { flagsBag(it, "$where.itemFlagsBag") }
        c.guideTables?.wildLayout?.takeIf { it != base?.guideTables?.wildLayout }?.let { wild(it, "$where.guideTables.wildLayout") }
    }

    /** [off] with [bytes] bytes in a record of [size]; -1 stands for "none" where [none] allows it. */
    private fun inside(name: String, off: Int, bytes: Int, size: Int, where: String, none: Boolean = false) {
        if (none && off == -1) return
        if (off < 0 || off + bytes > size) throw KitError("`$where.$name` (+0x${off.toString(16)}) is outside the $size-byte record")
    }

    private fun range(name: String, v: Int, r: IntRange, where: String) {
        if (v !in r) throw KitError("`$where.$name` is ${r.first} to ${r.last}")
    }

    private fun party(l: PartyMonLayout, w: String) {
        // The bit-packed readers (R.O.W.E.'s, Elite Redux's) and a plaintext box read the first 0x4C bytes; an encrypted box 0x50.
        range("size", l.size, (if (l.rowe || l.eliteRedux) 0x4C else 0x50)..MAX_MON, w)
        inside("status", l.status, 4, l.size, w)
        inside("level", l.level, 1, l.size, w)
        inside("hp", l.hp, 2, l.size, w)
        inside("maxHp", l.maxHp, if (l.hasStats) 12 else 2, l.size, w)
        inside("flags", l.flags, 1, l.size, w)
        inside("plainBox", l.plainBox, 0x2C, l.size, w)
        inside("language", l.language, 1, l.size, w, none = true)
        inside("shinyBits", l.shinyBits, 1, l.size, w, none = true)
        inside("shinyModifier", l.shinyModifier, 1, l.size, w)
        range("nicknameLen", l.nicknameLen, 1..20, w)
        inside("nicknameOff", l.nicknameOff, l.nicknameLen, l.size, w)
        range("hpBits", l.hpBits, 1..16, w)
        range("statusShift", l.statusShift, 0..31, w)
        range("eggMask", l.eggMask, 0..0xFF, w)
        range("shinyBitsMask", l.shinyBitsMask, 0..0xFF, w)
        range("shinyBelow", l.shinyBelow, 0..4096, w)
    }

    private fun battle(l: BattleMonLayout, w: String) {
        range("size", l.size, 0x40..0x100, w)
        for ((name, off, bytes) in listOf(
            Triple("species", l.species, 2), Triple("stats", l.stats, 10), Triple("moves", l.moves, 8), Triple("pp", l.pp, 4),
            Triple("type1", l.type1, 1), Triple("type2", l.type2, 1), Triple("hp", l.hp, 2), Triple("maxHp", l.maxHp, 2),
            Triple("level", l.level, 1), Triple("status1", l.status1, 4), Triple("ability", l.ability, if (l.abilityU16) 2 else 1),
            Triple("item", l.item, 2), Triple("statStages", l.statStages, 8),
        )) inside(name, off, bytes, l.size, w)
        inside("personality", l.personality, 4, l.size, w, none = true)
        inside("otId", l.otId, 4, l.size, w, none = true)
        inside("type3", l.type3, 1, l.size, w, none = true)
    }

    private fun storage(l: PcStorageLayout, w: String) {
        range("boxes", l.boxes, 1..32, w)
        range("monsOff", l.monsOff, 0..0x1000, w)
        range("currentBoxOff", l.currentBoxOff, -1..l.monsOff, w)
        when (l.format) {
            BoxRecordFormat.ENCRYPTED -> range("recordSize", l.recordSize, 80..MAX_MON, w)
            BoxRecordFormat.PLAIN -> range("recordSize", l.recordSize, 0x30..MAX_MON, w)
            BoxRecordFormat.CFRU -> range("recordSize", l.recordSize, 58..58, w)
        }
        range("plainIvs", l.plainIvs, 0..l.recordSize - 4, w)
        if ((l.format == BoxRecordFormat.CFRU) != (l.cfru != null)) throw KitError("`$w`: format CFRU and [$w.cfru] go together")
        l.cfru?.let { c ->
            if (l.boxes != 25 || c.extraBoxes.size != 6) throw KitError("`$w.cfru` is 25 boxes, the last 6 in extraBoxes")
            for (a in c.extraBoxes + c.storage) if (a !in EWRAM) throw KitError("`$w.cfru` has an address outside the work RAM")
            if (c.movesTable !in ROM || c.expTables !in ROM) throw KitError("`$w.cfru`'s movesTable and expTables are in the ROM")
        }
        l.expansionSpecies?.let { s ->
            if (s.table !in ROM) throw KitError("`$w.expansionSpecies.table` isn't in the ROM")
            range("stride", s.stride, 0x16..0x400, "$w.expansionSpecies")
            range("count", s.count, 1..4096, "$w.expansionSpecies")
        }
        if (l.size > 0x20000) throw KitError("`$w` is larger than any game's boxes")
    }

    private fun flagsBag(b: ItemFlagsBag, w: String) {
        if (b.off !in 0L..0xFFFFL) throw KitError("`$w.off` is an offset in SaveBlock1")
        range("count", b.count, 1..4096, w)
        if (b.pockets.any { it.key !in 1..4095 || it.value !in 0..8 }) throw KitError("`$w.pockets` is [[item, pocket], ...], pockets 0 to 8")
    }

    private fun wild(l: WildLayout, w: String) {
        range("stride", l.stride, 8..128, w)
        val last = (l.stride - 4) / 4 - 1
        for ((name, v) in listOf("land" to l.land, "water" to l.water, "rockSmash" to l.rockSmash, "fishing" to l.fishing)) range(name, v, 0..last, w)
        range("sand", l.sand, -1..last, w)
        odds(l.odds, "$w.odds")
    }

    private fun odds(o: WildOdds, w: String) {
        for ((name, list, n) in listOf(
            Triple("land", o.land, 12), Triple("water", o.water, 5), Triple("rockSmash", o.rockSmash, 5), Triple("oldRod", o.oldRod, 2),
            Triple("goodRod", o.goodRod, 3), Triple("superRod", o.superRod, 5), Triple("sand", o.sand, -1),
        )) {
            if (n >= 0 && list.size != n || list.size > 12) throw KitError("`$w.$name` has ${if (n >= 0) n else "up to 12"} chances, a slot each")
            if (list.any { it !in 0..100 } || list.isNotEmpty() && list.sum() != 100) throw KitError("`$w.$name`'s chances add up to 100")
        }
    }

    private const val MAX_MON = 128
}
