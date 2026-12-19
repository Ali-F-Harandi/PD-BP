package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.EngineSites
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.MemoryReader
import com.pokedaisy.app.companion.data.NativeConfig

/**
 * A kit's `[battle]` (docs/plans/game-kits.md, since 1.7.2): what the battle buttons and SHINY ODDS ask of a game past its
 * addresses, each from the game it reads as when left out.
 */
data class KitBattle(
    /** The battle's party menu is a two-column grid (true) or one list (false), for the POKéMON switch. */
    val partyGrid: Boolean? = null,
    /** Its Pokémon records aren't encrypted (CFRU's): SHINY ODDS writes the personality alone. */
    val plainMons: Boolean? = null,
    /** Its species ids are National Dex numbers (pokeemerald-expansion's). */
    val nationalSpecies: Boolean? = null,
) {
    companion object {
        private val KEYS = listOf("partyGrid", "plainMons", "nationalSpecies")

        internal fun read(t: KitTomlTable, path: String): KitBattle {
            t.entries.keys.firstOrNull { it !in KEYS }
                ?.let { throw KitError("Line ${t.lines[it] ?: t.line}: `$path.$it` isn't something [battle] has (${KEYS.joinToString()})") }
            fun flag(k: String): Boolean? = t.entries[k]?.let {
                (it as? KitValue.Bool)?.value ?: throw KitError("Line ${t.lines[k] ?: t.line}: `$path.$k` should be true or false")
            }
            return KitBattle(flag("partyGrid"), flag("plainMons"), flag("nationalSpecies"))
        }
    }
}

/** What a kit's own battle addresses are worth: checked in the ROM before the app presses or writes by them. */
object KitProof {
    /** The kinds whose Pokémon records are CFRU's, in a fixed order with no encryption ([KitBattle.plainMons]). */
    private val PLAIN = setOf(
        GameKind.GAIA, GameKind.RADICAL_RED, GameKind.ODYSSEY, GameKind.SWORD_SHIELD, GameKind.AMETHYST, GameKind.UNBOUND,
        GameKind.GS_CHRONICLES, GameKind.AZOTH, GameKind.RHYTHM, GameKind.OOPS_ALL_EEVEES, GameKind.SUPER_DARK_WORSHIP,
    )
    /** The kinds on National Dex species ids ([KitBattle.nationalSpecies]). */
    private val NATIONAL = setOf(
        GameKind.LAZARUS, GameKind.EMERALD_SEAGLASS, GameKind.TMT2, GameKind.IMPERIUM, GameKind.DREAMSTONE, GameKind.MARIOMON,
        GameKind.SOULGOLD, GameKind.TEAM_ROCKET, GameKind.ELITE_REDUX, GameKind.ROWE, GameKind.HEART_AND_SOUL, GameKind.WISHES,
        GameKind.CERULEUM, GameKind.GEN3_EVOLVED, GameKind.HNS_LEGENDS, GameKind.PISCES, GameKind.PLATINUM_EMERALD,
        GameKind.RECORDKEEPERS, GameKind.EMERALD_ROGUE, GameKind.EMERALD_EX,
    )

    fun plainMons(kit: GameKit): Boolean = kit.battle?.plainMons ?: (kit.kind in PLAIN)
    fun nationalSpecies(kit: GameKit): Boolean = kit.battle?.nationalSpecies ?: (kit.kind in NATIONAL)

    /**
     * Whether the ROM's own code has [cfg]'s battle cursors where the config says. A pick writes to them, so two sources
     * must agree: the kit's config (its own address or its base game's) and [EngineSites], which finds both in the code
     * the mapped games share. One it can't find, or finds elsewhere: not proven, and picks walk the menus. [size]: the ROM's.
     */
    fun cursors(reader: MemoryReader, size: Long, cfg: NativeConfig): Boolean {
        if (cfg.actionCursor == 0L || cfg.moveCursor == 0L) return false
        val found = EngineSites.find(size) { off, len -> runCatching { reader.readCoreMemory(0x08000000L + off, len) }.getOrNull()?.takeIf { it.size == len } }
        return found["actionCursor"]?.address == cfg.actionCursor && found["moveCursor"]?.address == cfg.moveCursor
    }
}
