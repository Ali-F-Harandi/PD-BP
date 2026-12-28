package com.pokedaisy.app.companion.data.save

import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * For the C copy of LOOK AT A SAVE's reader (3ds/core/pd_gen8_save.c, `make -C 3ds test-gen8-save GEN8=<folder>`): with GEN8_DUMP=<folder>,
 * made-up saves full of random Pokémon ([SyntheticGen8]) beside all the app reads out of each.
 */
class Gen8SaveDumpTest {
    private fun hex(s: String?) = s.orEmpty().encodeToByteArray().joinToString("") { "%02x".format(it) }.ifEmpty { "-" }

    @Test fun savesForTheComputers() {
        val out = System.getenv("GEN8_DUMP")?.let(::File)
        assumeTrue("no GEN8_DUMP", out != null)
        out!!.mkdirs()
        val rnd = kotlin.random.Random(2027)
        val updates = listOf("1.0", "1.1", "1.2", "1.3")
        write(out, "demo", SyntheticGen8.demo())
        for (n in 0 until 24) {
            val party = List(rnd.nextInt(7)) { mon(rnd, sane = true) }
            val b = SyntheticGen8.save(
                party, update = updates[n % 4], pearl = rnd.nextBoolean(), money = rnd.nextLong(1L shl 32), badges = rnd.nextInt(12), currentBox = rnd.nextInt(44),
                items = (List(120) { rnd.nextInt(1, 1823) } + Gen8Names.pockets.flatMap { it.second }.shuffled(rnd).take(200))
                    .associateWith { (if (rnd.nextInt(9) == 0) rnd.nextInt(3000) else rnd.nextInt(1, 1000)) to rnd.nextInt(0, 400) },
                boxNames = List(20) { rnd.nextInt(40) }.associateWith { "Box ${"éß♀ポ中A"[rnd.nextInt(6)]}${rnd.nextInt(99)}" },
                dex = (1..493).associateWith { rnd.nextInt(5) },
            )
            val used = rnd.nextInt(1201)
            for (slot in 0 until used) record(rnd).copyInto(b, 0x14EF4 + 344 * slot)
            if (rnd.nextInt(3) == 0) b[rnd.nextInt(0x79BB4, 0x7A000)] = 1
            write(out, "made$n", b)
        }
        // Refused ones.
        val good = SyntheticGen8.demo()
        write(out, "short", good.copyOf(good.size - 1))
        write(out, "number", good.copyOf().also { it[0] = 0x25 })
        write(out, "noise", rnd.nextBytes(good.size).also { good.copyInto(it, 0, 0, 4) })
        write(out, "party", good.copyOf().also { it[0x14098 + 40]++ })
        write(out, "seven", good.copyOf().also { it[0x148A8] = 7 })
    }

    private fun mon(r: kotlin.random.Random, sane: Boolean): SyntheticGen8.Mon = SyntheticGen8.Mon(
        species = if (sane || r.nextInt(20) > 0) r.nextInt(1, 494) else r.nextInt(0, 1100), name = List(r.nextInt(0, 13)) { "ABCdefghi -é♀♂ポ中"[r.nextInt(16)] }.joinToString(""),
        exp = r.nextInt(0, 1_700_000), level = r.nextInt(0, 110), moves = List(4) { if (r.nextInt(5) == 0) 0 else r.nextInt(1, 840) },
        item = if (r.nextBoolean()) 0 else r.nextInt(1, 1900), ability = r.nextInt(0, 275), nature = r.nextInt(25), mint = r.nextInt(25), gender = r.nextInt(4),
        shiny = r.nextInt(3) == 0, egg = r.nextInt(12) == 0, constant = r.nextLong(1L shl 32), form = if (r.nextInt(3) == 0) r.nextInt(8) else 0, version = r.nextInt(55),
        hatched = r.nextBoolean(), stats = List(6) { r.nextInt(if (r.nextInt(8) == 0) 1 else 700) }, iv = List(6) { r.nextInt(32) }, ev = List(6) { r.nextInt(256) },
        friendship = r.nextInt(256),
    )

    /** A made-up Pokémon, or (the fields the first kind leaves alone) one of random bytes, a spoilt one now and then. */
    private fun record(r: kotlin.random.Random): ByteArray {
        if (r.nextInt(12) == 0) return ByteArray(344)
        val b = if (r.nextInt(5) > 0) SyntheticGen8.record(mon(r, sane = false)) else {
            val key = r.nextLong(1L shl 32)
            val p = r.nextBytes(344)
            for (i in 0 until 4) p[i] = (key shr (8 * i)).toByte()
            p[4] = 0; p[5] = 0
            p[8] = r.nextInt(1, 256).toByte(); p[9] = r.nextInt(2).toByte()
            if (r.nextBoolean()) p[0xC4] = 1
            for (i in 0 until 13) { p[0x59 + 2 * i] = 0; p[0xF9 + 2 * i] = 0; if (p[0x58 + 2 * i] in 0..0x20 || p[0x58 + 2 * i] in -128..-96) p[0x58 + 2 * i] = 0x41 }
            p[0x20] = r.nextInt(25).toByte(); p[0x21] = r.nextInt(25).toByte()
            SyntheticGen8.seal(p, key)
        }
        if (r.nextInt(15) == 0) b[r.nextInt(4, 344)] = r.nextInt(256).toByte()
        return b
    }

    private fun write(out: File, name: String, bytes: ByteArray) {
        File(out, "$name.sav").writeBytes(bytes)
        File(out, "$name.txt").writeText(when (val p = Gen8SaveFile.parse(bytes)) {
            is Gen8SaveFile.Parsed.Failed -> "refused ${p.reason}\n"
            is Gen8SaveFile.Parsed.Ok -> text(Gen8SaveViewer(p.save))
        })
    }

    private fun text(v: Gen8SaveViewer) = buildString {
        val d = v.data
        append("save ${v.file.update} ${v.file.intact} ${v.gameName}|${hex(d.trainerName)}|${d.trainerIdText}|${v.money}|${v.playTime}|${v.badges.first}|${d.partyCount}|${d.currentBox}|${v.dex.seen}|${v.dex.caught}|${v.dex.national}\n")
        for ((i, p) in v.pockets.withIndex()) append("pocket $i ${p.stacks.joinToString(",") { "${it.item}:${it.quantity}:${Gen8GameData.itemName(it.item)}" }}\n")
        for (b in 0 until d.boxCount) append("box $b ${hex(d.boxName(b))}\n")
        d.partyMons.forEachIndexed { i, p -> mon(-1, i, p.mon as Gen8BoxMon, p.level) }
        for (b in 0 until d.boxCount) d.boxMons(b).forEachIndexed { i, m -> if (!m.isEmpty) mon(b, i, m as Gen8BoxMon, m.level) }
    }

    private fun StringBuilder.mon(box: Int, slot: Int, m: Gen8BoxMon, level: Int) {
        append("mon $box $slot ${m.isBadEgg}")
        if (m.isBadEgg) { append('\n'); return }
        append(" ${m.isEgg} ${m.isShiny} ${m.species} ${m.form} ${m.heldItem} ${m.ability} ${m.nature} ${m.statNature} ${m.gender.ordinal} $level ${m.exp} ${m.friendship} ${m.pokerus}")
        append(" ${m.metLevel} ${m.hp} ${m.personality} ${m.otTid} ${m.otSid} ${m.otIdText} ${m.ivs.joinToString(",")} ${m.evs.joinToString(",")}")
        append(" ${m.game.stats(m, level).joinToString(",")} ${m.moves.joinToString(",")} ${m.pp.joinToString(",")} ${List(4) { m.ppBonuses shr (2 * it) and 3 }.joinToString(",")}")
        // The C hosts' species list has the plain apostrophe.
        append(" ${hex(m.nickname)} ${hex(m.otName)} ${m.metGameLabel}|${m.game.abilityName(m.ability)}|${SetText.write(m, level).replace('\n', '~').replace('’', '\'')}\n")
    }
}
