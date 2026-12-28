package com.pokedaisy.app.companion.data.save

import okio.ByteString.Companion.toByteString

/**
 * A made-up Brilliant Diamond / Shining Pearl save, written from the format's description with places and a cipher of its own, so a
 * slip in [Gen8SaveFile]'s isn't repeated here. Also ui-preview's demo.
 */
object SyntheticGen8 {
    class Mon(
        val species: Int, val name: String, val exp: Int, val level: Int, val moves: List<Int>, val item: Int = 0, val ability: Int = 1,
        val nature: Int = 0, val mint: Int = nature, val gender: Int = 0, val shiny: Boolean = false, val egg: Boolean = false,
        val constant: Long = 0x1234_5678L + species * 0x2001L, val form: Int = 0, val version: Int = 48, val hatched: Boolean = false,
        val stats: List<Int> = listOf(120, 80, 70, 95, 60, 65), val iv: List<Int> = listOf(31, 30, 29, 28, 27, 26),
        val ev: List<Int> = listOf(4, 252, 0, 252, 0, 0), val friendship: Int = 70,
    )

    const val TID = 0x3039
    const val SID = 0x0102
    private val SIZES = mapOf("1.0" to (956_456 to 37), "1.1" to (973_856 to 44), "1.2" to (978_316 to 50), "1.3" to (979_108 to 52))

    private fun ByteArray.p8(o: Int, v: Int) { this[o] = v.toByte() }
    private fun ByteArray.p16(o: Int, v: Int) { p8(o, v); p8(o + 1, v shr 8) }
    private fun ByteArray.p32(o: Int, v: Long) { p16(o, (v and 0xFFFF).toInt()); p16(o + 2, (v shr 16 and 0xFFFF).toInt()) }
    private fun ByteArray.g16(o: Int) = (this[o].toInt() and 0xFF) or ((this[o + 1].toInt() and 0xFF) shl 8)
    private fun ByteArray.name(o: Int, s: String) = s.forEachIndexed { i, c -> p16(o + i * 2, c.code) }

    /** Where each part of the record is read from, by (constant >> 13 & 31) % 24. */
    private val FROM = ("0123 0132 0213 0312 0231 0321 1023 1032 2013 3012 2031 3021 1203 1302 2103 3102 2301 3201 1230 1320 2130 3120 " +
        "2310 3210").split(' ')

    fun record(m: Mon?): ByteArray {
        val p = ByteArray(344)
        if (m != null) {
            p.p32(0, m.constant)
            p.p16(8, m.species); p.p16(10, m.item); p.p16(12, TID); p.p16(14, SID); p.p32(16, m.exp.toLong())
            p.p16(20, m.ability); p.p8(22, 1)
            val low = 0x4321
            p.p32(28, ((TID xor SID xor low xor (if (m.shiny) 3 else 0x100)).toLong() shl 16) or low.toLong())
            p.p8(32, m.nature); p.p8(33, m.mint); p.p8(34, m.gender shl 2); p.p8(36, m.form)
            m.ev.forEachIndexed { i, v -> p.p8(38 + i, v) }
            p.name(88, m.name)
            m.moves.forEachIndexed { i, v -> p.p16(114 + 2 * i, v); p.p8(122 + i, 10 + i); p.p8(126 + i, i) }
            var w = 0L
            m.iv.forEachIndexed { i, v -> w = w or (v.toLong() shl (5 * i)) }
            p.p32(140, w or (if (m.egg) 1L shl 30 else 0L))
            p.p16(138, m.stats[0])
            p.p8(222, m.version); p.p8(226, 2)
            p.name(248, "DAWN"); p.p8(274, m.friendship)
            p.p16(288, if (m.hatched) 60010 else 0xFFFF); p.p8(293, 5)
            p.p8(328, m.level)
            m.stats.forEachIndexed { i, v -> p.p16(330 + 2 * i, v) }
        }
        return seal(p, if (m == null) 0L else m.constant)
    }

    /** A plain record as the save keeps it: its checksum, the parts to their places, then the cipher from [key] (its first word). */
    fun seal(p: ByteArray, key: Long): ByteArray {
        var sum = 0
        for (i in 8 until 328 step 2) sum += p.g16(i)
        p.p16(6, sum)
        // The parts to their places, then the cipher over them and, from its start again, over the stats.
        val from = FROM[((key shr 13) and 31).toInt() % 24]
        val out = p.copyOf()
        for (part in 0 until 4) p.copyInto(out, 8 + 80 * (from[part] - '0'), 8 + 80 * part, 88 + 80 * part)
        for (range in listOf(8 until 328, 328 until 344)) {
            var seed = key
            for (i in range step 2) { seed = (seed * 0x41C64E6DL + 0x6073L) and 0xFFFFFFFFL; out.p16(i, out.g16(i) xor (seed shr 16).toInt()) }
        }
        return out
    }

    fun save(
        party: List<Mon>, boxes: Map<Pair<Int, Int>, Mon> = emptyMap(), update: String = "1.3", pearl: Boolean = false,
        items: Map<Int, Pair<Int, Int>> = emptyMap(), boxNames: Map<Int, String> = emptyMap(), dex: Map<Int, Int> = emptyMap(),
        money: Long = 123_456, badges: Int = 5, currentBox: Int = 0,
    ): ByteArray {
        val (size, number) = SIZES.getValue(update)
        val b = ByteArray(size)
        b.p32(0, number.toLong())
        for ((id, v) in items) { b.p32(0x563C + 16 * id, v.first.toLong()); b.p16(0x563C + 16 * id + 12, v.second) }
        for (i in 0 until 6) record(party.getOrNull(i)).copyInto(b, 0x14098 + 344 * i)
        b.p8(0x148A8, party.size)
        for ((i, n) in boxNames) b.name(0x148AA + 34 * i, n)
        b.p8(0x14EC8, currentBox)
        val empty = record(null)
        for (box in 0 until 40) for (slot in 0 until 30)
            (boxes[box to slot]?.let(::record) ?: empty).copyInto(b, 0x14EF4 + 344 * (30 * box + slot))
        b.name(0x79BB4, "DAWN"); b.p16(0x79BD0, TID); b.p16(0x79BD2, SID); b.p32(0x79BD4, money)
        b.p8(0x79BDD, badges); b.p8(0x79BDF, if (pearl) 1 else 0)
        b.p16(0x79C04, 47); b.p8(0x79C06, 5); b.p8(0x79C07, 59)
        for ((n, state) in dex) b.p32(0x7A328 + 4 * (n - 1), state.toLong())
        b.p32(0x7D3DC, 1)
        b.toByteString().md5().toByteArray().copyInto(b, 0xE9818)
        return b
    }

    /** The shots' save. */
    fun demo(): ByteArray = save(
        party = listOf(
            Mon(392, "INFERNAPE", 125_000, 52, listOf(394, 370, 14, 252), item = 270, ability = 66, nature = 13, mint = 3),
            Mon(405, "Sparky", 130_000, 50, listOf(242, 423, 86, 44), ability = 79, nature = 3, gender = 1, shiny = true, item = 234),
            Mon(398, "STARAPTOR", 125_000, 50, listOf(413, 370, 369, 355), ability = 22, nature = 13),
        ),
        boxes = listOf(
            Mon(387, "TURTWIG", 2_000, 13, listOf(33, 110, 71), ability = 65), Mon(393, "PIPLUP", 2_000, 13, listOf(1, 45, 145), ability = 67, gender = 1),
            Mon(25, "PIKACHU", 8_000, 20, listOf(84, 45, 98), ability = 9, gender = 1), Mon(447, "RIOLU", 1, 1, listOf(98), ability = 80, hatched = true),
            Mon(479, "ROTOM", 27_000, 30, listOf(84, 109), ability = 26, gender = 2, form = 2), Mon(175, "EGG", 1, 1, listOf(45), egg = true),
            Mon(133, "EEVEE", 8_000, 20, listOf(33, 98), ability = 50, version = 44), Mon(130, "GYARADOS", 125_000, 47, listOf(127, 44), ability = 22, shiny = true),
        ).mapIndexed { i, m -> (0 to i) to m }.toMap(),
        items = mapOf(
            4 to (12 to 1), 1 to (1 to 2), 492 to (3 to 3), 17 to (9 to 1), 28 to (5 to 2), 45 to (2 to 1), 1232 to (3 to 2), 645 to (1 to 3),
            328 to (3 to 1), 420 to (1 to 2), 155 to (14 to 1), 86 to (4 to 1), 1811 to (1 to 2), 428 to (1 to 1), 450 to (1 to 2), 1822 to (1 to 3), 57 to (2 to 1),
        ),
        boxNames = mapOf(0 to "BOX 1", 1 to "Favorites"),
        dex = (1..210).associateWith { if (it % 3 == 0) 3 else 2 },
    )
}
