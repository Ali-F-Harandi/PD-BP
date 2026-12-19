package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.Gen3Text

/**
 * A Gen 3 ROM's type names by type id, found in the ROM by their table (the decomps' gTypeNames: 7 bytes a name; CFRU's,
 * repointed and longer; pokeemerald-expansion's gTypesInfo, the name inline at the start of each record, in the case the
 * hack writes it): "NORMAL" / "Normal", then "FIGHT" / "Fighting" and "FLYING" / "Flying" a record further each (the
 * expansion's "None" before them is type 0, so its NORMAL is 1). Ids run
 * on to 31, a record that holds no name skipped (Orange Islands' CRYSTL is 23, after five empty ones; a hack's FAIRY and the
 * "???" at 9 kept). For the website's sheets ([Gen3WebSheet]).
 */
object Gen3TypeNames {
    private const val EOS = 0xFF
    private val CHARS: Map<Char, Int> = buildMap {
        put(' ', 0x00); put('?', 0xAC); put('-', 0xAE); put('.', 0xAD)
        for (i in 0..9) put('0' + i, 0xA1 + i)
        for (i in 0 until 26) { put('A' + i, 0xBB + i); put('a' + i, 0xD5 + i) }
    }
    private fun enc(s: String) = ByteArray(s.length) { CHARS.getValue(s[it]).toByte() }

    private fun at(rom: ByteArray, i: Int, p: ByteArray): Boolean = i >= 0 && i + p.size <= rom.size && p.indices.all { rom[i + it] == p[it] }

    /**
     * The names, or null when no table is found. A hack that added types repointed the table and left retail's where it
     * was: of the tables found, the one with the most names.
     */
    fun find(rom: ByteArray): Map<Int, String>? {
        var best: Map<Int, String>? = null
        for (normal in listOf("NORMAL", "Normal")) {
            val first = enc(normal) + EOS.toByte()
            val fights = listOf(enc("FIGHT"), enc("Fight"), enc("FIGHTING"), enc("Fighting"))
            val flying = listOf(enc("FLYING"), enc("Flying"))
            var i = 0
            while (i < rom.size - first.size) {
                if (at(rom, i, first)) {
                    for (stride in 7..64) {
                        if (fights.none { at(rom, i + stride, it) } || flying.none { at(rom, i + 2 * stride, it) }) continue
                        // pokeemerald-expansion's TYPE_NONE before NORMAL: its ids start a record earlier.
                        val none = listOf("NONE", "None").any { at(rom, i - stride, enc(it) + EOS.toByte()) }
                        val t = read(rom, if (none) i - stride else i, stride).filterValues { it != "NONE" }
                        if (t.size > (best?.size ?: 0)) best = t
                    }
                }
                i++
            }
        }
        return best
    }

    private fun read(rom: ByteArray, base: Int, stride: Int): Map<Int, String> {
        val out = LinkedHashMap<Int, String>()
        for (id in 0 until 32) {
            val at = base + id * stride
            if (at + stride > rom.size) break
            val n = (0 until minOf(stride, 16)).firstOrNull { rom[at + it].toInt() and 0xFF == EOS } ?: continue
            if (n < 3) continue
            val name = Gen3Text.decode(rom, at, n).trim()
            if (name.length < 3 || name.any { !(it.isLetter() || it == '?') }) continue
            out[id] = name.uppercase()
        }
        return out
    }
}
