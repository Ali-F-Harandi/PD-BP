package com.pokedaisy.app.companion.data

/**
 * The game as it stands right now, for the website's LIVE tab (cloud.pokedaisy.com, CLOUD SYNC > LIVE VIEW): the place,
 * the GUIDE's area for it, the party and, in a battle, both sides' Pokémon out. Pure: built from a [SnapshotView] by the
 * app's CloudLive, which sends it when it changed, at most every few seconds. The cloud repo's rules check its shape
 * (`users/{uid}/live/now`) and its page reads it: what this writes and what they read change together.
 *
 * Species are the game's own ids, as the GUIDE sheet has them, so the page's coach finds their types and stats there.
 * A foe's HP goes as a share (the game shows a bar, not numbers); the player's own as numbers. Short keys: it goes up often.
 */
object LiveWebState {
    const val VERSION = 1
    const val MAX_NAME = 16
    const val MAX_PLACE = 40
    const val MAX_PARTY = 6
    const val MAX_MOVES = 4

    /** [snap] as the live document's fields (`v`, `place`, `area`, `party`, `battle`, `where`), or null while no game is read. */
    fun of(snap: SnapshotView, where: Map<String, Any?>? = null): Map<String, Any?>? {
        if (!snap.connected || snap.unsupported || snap.blocked != null || snap.game == null) return null
        if (snap.party.isEmpty()) return null
        return buildMap {
            put("v", VERSION)
            put("place", snap.location.mapSecName.trim().take(MAX_PLACE))
            put("area", areaSection(snap.game, snap.mapNum, snap.regionMapSectionId).takeIf { it >= 0 })
            put("party", snap.party.take(MAX_PARTY).map { own(it) + details(it) })
            put("battle", battle(snap))
            where?.let { put("where", it) }
        }
    }

    private fun battle(snap: SnapshotView): Map<String, Any?>? {
        if (!snap.inBattle) return null
        val foes = snap.battleOpponent.filter { it.species > 0 }.take(2)
        val mine = snap.battlePlayer.filter { it.species > 0 }.take(2)
        if (foes.isEmpty() && mine.isEmpty()) return null
        return mapOf(
            "trainer" to (snap.isTrainerBattle == true),
            "foes" to foes.map(::foe),
            "mine" to mine.map { own(it) + fighting(it) },
        )
    }

    /** One of the player's Pokémon: species, name, level, HP, status, egg, shiny. */
    private fun own(m: MonView): Map<String, Any?> = buildMap {
        put("s", m.species)
        put("n", m.shownName.trim().take(MAX_NAME))
        put("l", m.level)
        put("h", m.hp.coerceAtLeast(0))
        put("m", m.maxHp.coerceAtLeast(0))
        if (m.status.isNotEmpty()) put("st", m.status.take(4))
        if (m.isEgg) put("e", true)
        if (m.shiny) put("sh", true)
    }

    /**
     * What the LIVE tab's party cards show past the basics: types and moves (the game's words), the held item, the
     * ability, the nature (0..24, Hardy..Quirky) and how far to the next level, in percent. Each only when known.
     */
    private fun details(m: MonView): Map<String, Any?> = buildMap {
        if (m.isEgg) return@buildMap
        m.types.map { it.trim().take(MAX_NAME) }.filter { it.isNotEmpty() }.distinct().take(2).takeIf { it.isNotEmpty() }?.let { put("t", it) }
        m.moves.filter { it.name.isNotBlank() }.take(MAX_MOVES).map { mv ->
            buildMap {
                put("n", mv.name.trim().take(MAX_NAME))
                if (mv.type.isNotBlank()) put("t", mv.type.trim().take(MAX_NAME))
                put("p", mv.pp.coerceAtLeast(0))
                if (mv.maxPp > 0) put("q", mv.maxPp)
            }
        }.takeIf { it.isNotEmpty() }?.let { put("ms", it) }
        m.heldItem?.trim()?.take(MAX_NAME)?.takeIf { it.isNotEmpty() }?.let { put("it", it) }
        m.abilityName?.trim()?.take(MAX_NAME)?.takeIf { it.isNotEmpty() }?.let { put("ab", it) }
        m.stats?.nature?.takeIf { it in 0..24 }?.let { put("na", it) }
        m.exp?.let { put("xp", (it.fraction * 100).toInt().coerceIn(0, 100)) }
    }

    /** What the coach needs of the player's Pokémon out: its moves by name and its stats as the battle has them. */
    private fun fighting(m: MonView): Map<String, Any?> = buildMap {
        put("mv", m.moves.take(MAX_MOVES).map { it.name.trim().take(MAX_NAME) }.filter { it.isNotEmpty() })
        val s = m.battleStats
        if (s != null && s.size == 5 && m.maxHp > 0) put("stats", listOf(m.maxHp) + s)
    }

    /** A foe out: species, name, level, HP as a percent (0 only when fainted), shiny. */
    private fun foe(m: MonView): Map<String, Any?> = buildMap {
        put("s", m.species)
        put("n", m.name.trim().take(MAX_NAME))
        put("l", m.level)
        put("p", hpPercent(m.hp, m.maxHp))
        if (m.shiny) put("sh", true)
    }

    /** [hp] of [max] as a whole percent: never 0 while it stands, never 100 once hit. */
    fun hpPercent(hp: Int, max: Int): Int {
        if (max <= 0) return 0
        if (hp <= 0) return 0
        if (hp >= max) return 100
        return (hp * 100 / max).coerceIn(1, 99)
    }

    /** Whether two states differ in anything the page shows (the sender skips a write that changes nothing). */
    fun same(a: Map<String, Any?>?, b: Map<String, Any?>?): Boolean = a == b
}
