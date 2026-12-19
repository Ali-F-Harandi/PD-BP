package com.pokedaisy.app.cheats

/**
 * An R4-style cheat database (`usrcheat.dat`, the one most DS players have), read for one game: CHEATS' IMPORT FILE on a
 * DS game takes it like any cheat file, but only that game's codes come in, every one OFF, its folders kept in the
 * cheats' names ("Money: Max money"). The file is the player's own; nothing of it is bundled.
 *
 * The format (as DeSmuME's cheat exporter reads it): "R4 CheatCode" at 0; from 0x100 an index of 16-byte entries (the
 * cart's 4-letter game code, a CRC, a u64 offset; a zero offset ends it); at an entry's offset the game's title
 * (NUL-ended, padded to 4), a u32 whose low 28 bits count the entries, 8 u32 more (the database's master codes), then
 * the entries. A folder is a u32 with 0x10000000 set (its entry count in the low 24 bits), its name and note (NUL-ended,
 * padded to 4), then its cheats; a cheat is a u32 (the words of the record after it, low 24 bits), its name and note,
 * padded to 4, a u32 word count, then the code words in pairs.
 */
object UsrCheat {
    private const val MAGIC = "R4 CheatCode"
    private const val INDEX = 0x100

    fun looksLike(head: ByteArray) = head.size >= MAGIC.length && head.copyOfRange(0, MAGIC.length).decodeToString() == MAGIC

    /** [db]'s cheats for the cart with game code [code] ("IPKE"): empty when it has none (or isn't a database). */
    fun cheatsFor(db: ByteArray, code: String): List<Cheat> {
        if (!looksLike(db) || code.length != 4) return emptyList()
        val want = code.encodeToByteArray()
        var at = INDEX
        while (at + 16 <= db.size) {
            val offset = u32(db, at + 8)
            if (offset == 0L) break
            if ((0 until 4).all { db[at + it] == want[it] } && offset < db.size) return game(db, offset.toInt())
            at += 16
        }
        return emptyList()
    }

    private fun game(db: ByteArray, start: Int): List<Cheat> {
        val out = ArrayList<Cheat>()
        var at = align(start + cstrLen(db, start) + 1)
        if (at + 4 > db.size) return out
        val count = (u32(db, at) and 0x0FFFFFFF).toInt()
        at += 4 * 9
        var seen = 0
        while (seen < count && at + 4 <= db.size) {
            var folder: String? = null
            var inFolder = 1
            val head = u32(db, at)
            if (head and 0xF0000000L == 0x10000000L) {
                inFolder = (head and 0x00FFFFFF).toInt()
                val name = at + 4
                folder = cstr(db, name)
                val note = name + cstrLen(db, name) + 1
                at = align(note + cstrLen(db, note) + 1)
                seen++
            }
            repeat(inFolder) {
                if (at + 4 > db.size) return out
                val size = (u32(db, at) and 0x00FFFFFF).toInt()
                val nameAt = at + 4
                val name = cstr(db, nameAt)
                val noteAt = nameAt + cstrLen(db, nameAt) + 1
                var data = align(noteAt + cstrLen(db, noteAt) + 1)
                if (data + 4 <= db.size) {
                    val words = u32(db, data).toInt()
                    data += 4
                    val lines = ArrayList<String>()
                    var i = 0
                    while (i + 1 < words && data + (i + 2) * 4 <= db.size) {
                        lines += pair(u32(db, data + i * 4), u32(db, data + (i + 1) * 4))
                        i += 2
                    }
                    val shown = (if (folder != null) "$folder: $name" else name).trim().ifBlank { "CHEAT" }
                    if (lines.isNotEmpty()) out += Cheat(shown, lines, enabled = false)
                }
                seen++
                at += (size + 1) * 4
            }
        }
        return out
    }

    private fun pair(a: Long, b: Long) =
        a.toString(16).uppercase().padStart(8, '0') + " " + b.toString(16).uppercase().padStart(8, '0')

    private fun align(n: Int) = (n + 3) and 3.inv()
    private fun cstrLen(b: ByteArray, at: Int): Int { var n = 0; while (at + n < b.size && b[at + n] != 0.toByte()) n++; return n }
    private fun cstr(b: ByteArray, at: Int) = b.decodeToString(at, at + cstrLen(b, at))
    private fun u32(b: ByteArray, i: Int): Long =
        (b[i].toLong() and 0xFF) or ((b[i + 1].toLong() and 0xFF) shl 8) or
            ((b[i + 2].toLong() and 0xFF) shl 16) or ((b[i + 3].toLong() and 0xFF) shl 24)
}
