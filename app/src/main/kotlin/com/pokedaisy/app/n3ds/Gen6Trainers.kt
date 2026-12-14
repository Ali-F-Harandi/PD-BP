package com.pokedaisy.app.n3ds

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A 3DS cart's trainers, for GUIDE > NEXT BOSS: Pokemon X / Y and Omega Ruby / Alpha Sapphire so far. The trainer archive holds a 20-byte record each
 * (byte 0: bit 0 = the team lists moves, bit 1 = held items; byte 3: how many Pokémon) and the team archive its Pokémon:
 * 8 bytes (IVs, flags, u16 level, u16 species, u16 form), then a u16 item and four u16 moves where the record says so.
 * Read off the X cart 2026-12-04: trainer 6's team is the first gym's two Pokémon at levels 10 and 12.
 */
object Gen6Trainers {
    class Mon(val species: Int, val form: Int, val level: Int, val item: Int, val moves: List<Int>)

    /** Where a game keeps its trainers, and its bosses: the gym leaders by badge (the save's badge bits, in order), then
     * the Elite Four and the Champion. Every number was found by the trainer's name in the English cart's [namesFile]
     * (the first battle's record: rematches have their own). */
    class Game(
        val trainersPath: String, val teamsPath: String,
        /** The trainers' names (the cart's text file), by trainer number. */
        val namesFile: Int,
        /** Which byte of a trainer's record says how many Pokémon (the later games' record has a two-byte class before it). */
        val countAt: Int,
        val gyms: List<Int>, val league: List<Int>,
    ) {
        /** What's ahead with these badge bits: the first gym not beaten, or the League's five with all eight. */
        fun ahead(badges: Int): List<Int> = gyms.withIndex().firstOrNull { badges and (1 shl it.index) == 0 }?.let { listOf(it.value) } ?: league
    }

    val XY = Game("a/0/3/8", "a/0/4/0", namesFile = 21, countAt = 3, gyms = listOf(6, 76, 21, 22, 23, 24, 25, 26), league = listOf(187, 269, 270, 271, 276))
    /** Omega Ruby / Alpha Sapphire: 24-byte records, the seventh gym's pair one trainer (552). */
    val ORAS = Game("a/0/3/6", "a/0/3/8", namesFile = 22, countAt = 7, gyms = listOf(561, 563, 567, 569, 570, 571, 552, 572), league = listOf(553, 554, 555, 556, 557))

    private val cache = HashMap<String, Map<Int, List<Mon>>>()

    /** The teams of [game]'s gyms and League from its [cart]; null when it isn't laid out that way. */
    fun bosses(cart: File, game: Game): Map<Int, List<Mon>>? = synchronized(cache) {
        val key = "${cart.absolutePath}:${cart.length()}"
        cache[key] ?: runCatching {
            RomFs(cart).use { fs ->
                val data = Gen6Text.garcFiles(fs.read(game.trainersPath) ?: return@use null)
                val teams = Gen6Text.garcFiles(fs.read(game.teamsPath) ?: return@use null)
                if (data.size != teams.size) return@use null
                (game.gyms + game.league).associateWith { id ->
                    parse(data.getOrNull(id) ?: return@use null, teams.getOrNull(id) ?: return@use null, game.countAt) ?: return@use null
                }
            }
        }.getOrNull()?.also { cache[key] = it }
    }

    /** A trainer's team from its record and its team file; null when the two don't agree. */
    fun parse(data: ByteArray, team: ByteArray, countAt: Int = 3): List<Mon>? {
        if (data.size <= countAt) return null
        val format = data[0].toInt() and 0xFF
        val count = data[countAt].toInt() and 0xFF
        if (format > 3 || count !in 1..6) return null
        val items = format and 2 != 0
        val moves = format and 1 != 0
        val size = 8 + (if (items) 2 else 0) + (if (moves) 8 else 0)
        if (team.size < count * size) return null
        val b = ByteBuffer.wrap(team).order(ByteOrder.LITTLE_ENDIAN)
        fun u16(o: Int) = b.getShort(o).toInt() and 0xFFFF
        return (0 until count).map { i ->
            val o = i * size
            val species = u16(o + 4)
            val level = u16(o + 2)
            if (species !in 1..2000 || level !in 1..100) return null
            val at = o + 8 + if (items) 2 else 0
            Mon(species, u16(o + 6), level, if (items) u16(o + 8) else 0, if (moves) (0 until 4).map { u16(at + 2 * it) }.filter { it > 0 } else emptyList())
        }
    }
}
