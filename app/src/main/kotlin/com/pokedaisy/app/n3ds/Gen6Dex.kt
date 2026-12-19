package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.i18n.tr
import java.io.File

/**
 * What a species learns and becomes, from the player's own cart (never bundled): the level-up archive (a file per
 * personal record - species, then forms, as [Gen6Personal.index] numbers them - of u16 move / u16 level pairs ended by
 * 0xFFFF) and the evolution archive (a file per record of eight entries: u16 method, u16 argument, u16 species, and in
 * Sun / Moon a form byte and a level byte after them). X / Y `a/2/1/4` and `a/2/1/5`, Omega Ruby / Alpha Sapphire
 * `a/1/9/1` and `a/1/9/2`, Sun / Moon `a/0/1/3` and `a/0/1/4`: the archives right after each game's moves. Kept per cart.
 */
object Gen6Dex {
    class LevelMove(val level: Int, val move: Int)

    /** One way a species evolves: the game's own [method] number and its [argument] (a level, an item, a move...);
     * [form] the target's form (-1 = the same one) and [level] a level it also needs (Sun / Moon; else -1 and 0). */
    class Evolution(val method: Int, val argument: Int, val species: Int, val form: Int = -1, val level: Int = 0)

    private val levelUpCache = HashMap<String, List<List<LevelMove>>>()
    private val evolutionCache = HashMap<String, List<List<Evolution>>>()

    fun levelUp(cart: File, layout: N3dsLayout = N3dsLayout.XY): List<List<LevelMove>>? = synchronized(levelUpCache) {
        val key = "${cart.absolutePath}:${cart.length()}"
        levelUpCache[key] ?: runCatching {
            RomFs(cart).use { fs -> fs.read(layout.levelUpPath)?.let { Gen6Text.garcFiles(it) }?.map(::parseLevelUp) }
        }.getOrNull()?.also { levelUpCache[key] = it }
    }

    fun evolutions(cart: File, layout: N3dsLayout = N3dsLayout.XY): List<List<Evolution>>? = synchronized(evolutionCache) {
        val key = "${cart.absolutePath}:${cart.length()}"
        evolutionCache[key] ?: runCatching {
            RomFs(cart).use { fs ->
                fs.read(layout.evolutionPath)?.let { Gen6Text.garcFiles(it) }?.map { parseEvolutions(it, layout.evolutionRecord) }
            }
        }.getOrNull()?.also { evolutionCache[key] = it }
    }

    private fun u16(f: ByteArray, o: Int) = (f[o].toInt() and 0xFF) or ((f[o + 1].toInt() and 0xFF) shl 8)

    fun parseLevelUp(f: ByteArray): List<LevelMove> {
        val out = ArrayList<LevelMove>()
        var o = 0
        while (o + 4 <= f.size) {
            val move = u16(f, o)
            val level = u16(f, o + 2)
            if (move == 0xFFFF) break
            out += LevelMove(level, move)
            o += 4
        }
        return out
    }

    fun parseEvolutions(f: ByteArray, record: Int): List<Evolution> {
        val out = ArrayList<Evolution>()
        var o = 0
        while (o + record <= f.size) {
            val method = u16(f, o)
            if (method != 0) out += Evolution(
                method, u16(f, o + 2), u16(f, o + 4),
                form = if (record >= 8) f[o + 6].toInt() else -1,
                level = if (record >= 8) f[o + 7].toInt() and 0xFF else 0,
            )
            o += record
        }
        return out
    }

    /** Gen 6's evolution methods whose argument is the level (Sun / Moon keep the level in its own byte). */
    private val LEVEL_ARGUMENT = setOf(4, 9, 10, 11, 12, 13, 14, 15, 23, 24, 28, 30, 31, 32, 33, 34)

    /**
     * An evolution's requirements in plain words, in the DEX pages' own phrases ("LV 16", "Use ...", "Level up, high
     * friendship, by day"), the names from the cart's [text]. The methods are the games' own numbers (the same in
     * Gen 6 and 7 up to 34; Sun / Moon add the version and place ones).
     */
    fun how(e: Evolution, sunMoon: Boolean, text: Gen6Text?): String {
        fun item() = text?.items?.getOrNull(e.argument) ?: "#${e.argument}"
        fun move() = text?.moves?.getOrNull(e.argument) ?: "#${e.argument}"
        fun species() = text?.species?.getOrNull(e.argument) ?: "#${e.argument}"
        fun type() = Gen6Moves.TYPES.getOrNull(e.argument) ?: ""
        val level = if (sunMoon) e.level else if (e.method in LEVEL_ARGUMENT) e.argument else 0
        val lv = if (level > 0) tr("LV {0}", level) else tr("Level up")
        val parts = when (e.method) {
            1 -> listOf(tr("Level up"), tr("high friendship"))
            2 -> listOf(tr("Level up"), tr("high friendship"), tr("by day"))
            3 -> listOf(tr("Level up"), tr("high friendship"), tr("at night"))
            4 -> listOf(lv)
            5 -> listOf(tr("Trade"))
            6 -> listOf(tr("Trade"), tr("holding {0}", item()))
            7 -> listOf(tr("Trade for {0}", species()))
            8, 42 -> listOf(tr("Use {0}", item()))
            9 -> listOf(lv, tr("ATTACK > DEFENSE"))
            10 -> listOf(lv, tr("ATTACK = DEFENSE"))
            11 -> listOf(lv, tr("ATTACK < DEFENSE"))
            12, 13 -> listOf(lv, tr("by chance (personality)"))
            14 -> listOf(lv)
            15 -> listOf(lv, tr("a free slot and a POKé BALL"))
            16 -> listOf(tr("Level up"), tr("BEAUTY {0}+", e.argument))
            17 -> listOf(tr("Use {0}", item()), "♂")
            18 -> listOf(tr("Use {0}", item()), "♀")
            19 -> listOf(tr("Level up"), tr("holding {0}", item()), tr("by day"))
            20 -> listOf(tr("Level up"), tr("holding {0}", item()), tr("at night"))
            21 -> listOf(tr("Level up"), tr("knows {0}", move()))
            22 -> listOf(tr("Level up"), tr("{0} in the party", species()))
            23 -> listOf(lv, "♂")
            24, 34 -> listOf(lv, "♀")
            25, 26, 27, 39 -> listOf(tr("Level up"), tr("at a special place"))
            28 -> listOf(lv, tr("Special condition"))
            // Affection (Pokémon-Amie), which isn't friendship: left unsaid rather than said wrong.
            29 -> listOf(tr("Level up"), tr("knows a {0} move", type()))
            30 -> listOf(lv, tr("a {0} type in the party", "DARK"))
            31 -> listOf(lv, tr("in the rain"))
            32, 37 -> listOf(lv, tr("by day"))
            33, 38 -> listOf(lv, tr("at night"))
            36 -> listOf(lv)
            40 -> listOf(lv, tr("at dusk"))
            else -> listOf(tr("Special condition"))
        }
        return parts.joinToString(", ").replaceFirstChar { it.uppercase() }
    }
}
