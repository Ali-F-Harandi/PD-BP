package com.pokedaisy.app.companion.data.save

/**
 * Game Boy carts and saves made in code: only the tables [GbGameData.read] looks for (plain numbers, BULBASAUR's and the first
 * moves' own so they're found), and a save with an empty party, so the editor is tested without anyone's ROM or save.
 */
internal object GbTestSave {
    private fun put(b: ByteArray, o: Int, vararg v: Int) = v.forEachIndexed { i, x -> b[o + i] = x.toByte() }

    fun rom(cart: GbCart): ByteArray {
        val gen1 = cart.layout.gen == 1
        val rom = ByteArray(0x80000)
        val count = if (gen1) 151 else 251
        val size = if (gen1) 28 else 32
        val base = 0x2_0100
        for (s in 1..count) {
            val o = base + (s - 1) * size
            if (gen1) {
                put(rom, o, s, 45, 49, 49, 45, 65, 0x16, 0x03, 45, 64)
                put(rom, o + 15, 33, 0, 0, 0, if (s % 2 == 0) 0 else 3)
                put(rom, o + 20, 0x05)                       // TM01 and TM03
            } else {
                put(rom, o, s, 45, 49, 49, 45, 65, 65, 0x16, 0x03, 45, 64, 0, 0, when (s) { 81, 137, 201, 233 -> 255; else -> 127 })
                put(rom, o + 22, if (s % 2 == 0) 0 else 3)
                put(rom, o + 24, 0x05)
            }
        }
        val moves = 0x3_0000
        val moveSize = if (gen1) 6 else 7
        for (m in 1..if (gen1) 165 else 251) put(rom, moves + (m - 1) * moveSize, m, 0, 40, 0, 0xFF, if (m == 2) 25 else 35)
        val tms = 0x3_4000
        if (gen1) put(rom, tms, 5, 13, 14, 18, 25, 0x5C, 0x20, 0x22, *IntArray(47) { 40 + it })
        else put(rom, tms, 0xDF, 0x1D, 0xAE, 0xCD, 0x2E, 0x5C, 0xC0, 0xF9, *IntArray(49) { 40 + it })
        // Evolutions: 64 -> 65 and 95 -> 208 / 61 -> 186 by trade, the rest learn move 45 at 10; the first at 16 like BULBASAUR's.
        val bank = if (gen1) 0x0E else 0x10
        val n = if (gen1) 190 else 251
        val table = bank * 0x4000 + 0x123
        var o = table + n * 2
        for (i in 1..n) {
            put(rom, table + (i - 1) * 2, (0x4000 + (o and 0x3FFF)) and 0xFF, (0x4000 + (o and 0x3FFF)) shr 8)
            val s = if (gen1) GbGameData.dexOf(i) else i
            fun id(dex: Int) = if (gen1) GbGameData.internalOf(dex) else dex
            val evos = when {
                s == 1 -> intArrayOf(1, 16, id(2))
                s == 64 -> if (gen1) intArrayOf(3, 1, id(65)) else intArrayOf(3, 0xFF, 65)
                s == 95 && !gen1 -> intArrayOf(3, 0x8F, 208)
                else -> IntArray(0)
            }
            put(rom, o, *evos, 0, 1, 33, 10, 45, 30, 22, 0)
            o += evos.size + 8
        }
        if (!gen1) {
            val items = 0x2_8000
            for (i in 1..255) {
                val pocket = when (i) { 1, 2, 4, 5 -> 3; 7, 0x36 -> 2; in 0xBF..0xF9 -> 4; else -> 1 }
                put(rom, items + (i - 1) * 7, 0, 0, 0, 0, 0x40, pocket, 0)
            }
            put(rom, items + 7, 0xB0, 0x04)
        }
        return rom
    }

    fun game(cart: GbCart): GbGameData = GbGameData.read(cart, rom(cart))!!

    /** A save of a new game: trainer RED, ID 0x1234, no Pokémon; every checksum right. */
    fun blank(game: GbGameData): ByteArray {
        val l = game.layout
        val d = ByteArray(GbLayout.SIZE)
        game.names.encode("RED")!!.copyInto(d, l.playerName)
        put(d, l.playerId, 0x12, 0x34)
        put(d, l.party + 1, 0xFF)
        put(d, l.items + 1, 0xFF)
        put(d, l.curBox + 1, 0xFF)
        if (l.gen == 2) {
            put(d, l.keyItems + 1, 0xFF)
            put(d, l.balls + 1, 0xFF)
            for (b in 0 until l.boxCount) put(d, l.box(b) + 1, 0xFF)
            for (b in 0 until l.boxCount) game.names.encode("BOX${b + 1}", 9)!!.copyInto(d, l.boxNames + b * 9)
            for ((a, b) in l.checkValues) { put(d, a, 99); put(d, b, 127) }
        }
        return seal(d, l)
    }

    /** The checksums made right by hand (not through [GbSaveFile.withData], which this stands apart from). */
    fun seal(d: ByteArray, l: GbLayout): ByteArray {
        val sum = l.main.sumOf { d[it].toInt() and 0xFF }
        if (l.gen == 1) put(d, l.checksum, sum.inv() and 0xFF)
        else {
            for ((a, b, n) in l.backup) d.copyInto(d, b, a, a + n)
            put(d, l.checksum, sum and 0xFF, sum shr 8 and 0xFF)
            put(d, l.backupChecksum, sum and 0xFF, sum shr 8 and 0xFF)
        }
        return d
    }

    fun editor(game: GbGameData, bytes: ByteArray = blank(game)): GbSaveEditor =
        GbSaveEditor((GbSaveFile.parse(bytes, game.layout) as GbSaveFile.Parsed.Ok).save, game)

    /** A Pokémon of the save's own trainer. */
    fun mon(game: GbGameData, species: Int, level: Int = 20, dvs: Pair<Int, Int> = 0x98 to 0x76, item: Int = 0, moves: IntArray = intArrayOf(33), nick: String? = null, egg: Boolean = false, ot: String = "RED", id: Int = 0x1234): GbBoxMon {
        val gen1 = game.gen == 1
        val s = ByteArray(game.layout.partyMon)
        s[0] = (if (gen1) GbGameData.internalOf(species) else species).toByte()
        put(s, if (gen1) 12 else 6, id shr 8, id and 0xFF)
        val listed = if (egg) GbGameData.EGG else s[0].toInt() and 0xFF
        return GbBoxMon(game, s, game.names.encode(ot)!!, game.names.encode(nick ?: game.speciesName(species)!!)!!, listed).with(
            exp = game.expForLevel(species, level), moves = moves.copyOf(4), pp = IntArray(4) { if (it < moves.size) game.basePp(moves[it]) else 0 },
            dvs = dvs, heldItem = item, friendship = 70, heal = true,
        )
    }
}
