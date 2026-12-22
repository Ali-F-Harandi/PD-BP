package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.i18n.tk

/**
 * What works where, for the app itself (a game's INFO, why a setting says N/A): the website's What works page answered by the
 * same table, support/ (SupportGen.kt, by scripts/gen_support.py; support/README.md says how it's kept).
 *
 * The answers are one letter per system (Game Boy, GBA, DS, 3DS): y works, p partly, n no, a the feature isn't for that system.
 * [anywhere]: the best of every device PokéDaisy runs on.
 */
internal class SupportFeature(
    val id: String, val label: String, private val android: String, private val ios: String, private val anywhere: String,
    /** The settings rows that are this feature. */
    vararg val settings: String,
) {
    fun here(device: SupportDevice, system: Int): Char = (if (device == SupportDevice.IOS) ios else android)[system]
    fun elsewhere(system: Int): Boolean = anywhere[system] in "yp"
}

/** A game of the supported games' table: [has], a letter per feature: y, p, m some versions only, v it depends, n no, a doesn't apply. */
internal class SupportGame(val name: String, val system: Int, val has: String)

enum class SupportDevice { ANDROID, IOS }

/** A game on a device: the names of its features by how they stand there (English: translated where they're drawn). */
class WhatWorks(
    val works: List<String>, val partly: List<String>, val depends: List<String>,
    /** Not built for this device, or for this kind of game on any. */
    val notHere: List<String>,
    /** This game hasn't got it on any device. */
    val notInGame: List<String>,
) {
    val total: Int get() = works.size + partly.size + depends.size + notHere.size + notInGame.size
}

object Support {
    private val byName by lazy { SUPPORT_GAMES.associateBy { it.name } }
    private val bySetting by lazy { SUPPORT_FEATURES.flatMapIndexed { i, f -> f.settings.map { it to i } }.toMap() }

    /**
     * The table's game for one the app calls [title] ("Pokémon Unbound"), else by an official cart's [code], whose title is in
     * its own language. support.js' gameOfTitle. Null: none of them (a blocked game too, which has no answers).
     */
    internal fun game(title: String?, code: String? = null): SupportGame? {
        val t = title?.removePrefix("Pokémon ")
        if (t != null) {
            if (t.endsWith("(Randomized)")) return byName["FireRed / Emerald, randomized"]
            val own = SUPPORT_TITLES[t] ?: t
            byName[own]?.let { return it }
            SUPPORT_GAMES.firstOrNull { " / " in it.name && own in it.name.split(" / ") }?.let { return it }
            // "Let's Go Pikachu (Translation Only)" is the table's "Let's Go Pikachu / Eevee".
            if (own.startsWith("Let's Go ")) return SUPPORT_GAMES.firstOrNull { it.name.startsWith("Let's Go ") }
        }
        return code?.take(3)?.let { SUPPORT_CODES[it] }?.let { byName[it] }
    }

    /** What works in the game called [title] (or an official cart's [code]) on [device], or null for a game the table hasn't. */
    fun whatWorks(title: String?, code: String?, device: SupportDevice): WhatWorks? {
        val g = game(title, code) ?: return null
        val lists = Array(5) { mutableListOf<String>() }
        SUPPORT_FEATURES.forEachIndexed { i, f ->
            val here = f.here(device, g.system)
            val has = g.has[i]
            if (here == 'a' || has == 'a') return@forEachIndexed
            val where = when {
                has == 'n' || (here == 'n' && !f.elsewhere(g.system)) -> 4
                here == 'n' -> 3
                has == 'v' || has == 'm' -> 2
                here == 'p' || has == 'p' -> 1
                else -> 0
            }
            lists[where] += f.label
        }
        return WhatWorks(lists[0], lists[1], lists[2], lists[3], lists[4])
    }

    /**
     * Why the settings row [label] says N/A in the running game, of [kind] ([title]: what it's called): this device hasn't got it
     * yet, no game of its kind has, the game has nothing for it to do, or it isn't done for this game. Null: not a feature's row,
     * or, with [starting] (the title screen: some rows say N/A until the save is read), one the game may still turn out to have.
     */
    fun whyNot(label: String, kind: GameKind?, title: String?, device: SupportDevice, starting: Boolean = false): String? {
        val i = bySetting[label] ?: return null
        val f = SUPPORT_FEATURES[i]
        val game = game(title)
        val system = game?.system ?: when {
            kind.isN3ds -> 3
            kind.isDsGame -> 2
            kind.isGameBoyGame -> 0
            else -> 1
        }
        return when {
            game?.has?.get(i) == 'a' -> tk("Nothing for it to do in this game")
            f.here(device, system) in "yp" -> tk("Not in this game yet").takeUnless { starting && game?.has?.get(i) != 'n' }
            f.elsewhere(system) -> tk("Not on this device yet")
            else -> listOf(
                tk("Not in Game Boy games"), tk("Not in GBA games"), tk("Not in DS games"), tk("Not in 3DS games"),
            )[system]
        }
    }
}
