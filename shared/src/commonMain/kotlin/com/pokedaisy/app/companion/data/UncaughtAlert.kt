package com.pokedaisy.app.companion.data

/**
 * UNCAUGHT ALERT (SETTINGS > GAMEPLAY > QUALITY OF LIFE): says so the moment a wild foe the Pokédex hasn't caught shows up,
 * as SHINY ALERT ([ShinyHunt]) does for a shiny one, but in a line alone: FF, turbo and the music go on. Fed one sample
 * at a time ([sample]); a battle alerts once, for its first foe whose National Dex number isn't in the caught flags. Only a
 * battle read as wild does: not a trainer's (its Pokémon can't be caught), not one whose kind isn't read (the catching
 * tutorial, NUZLOCKE's rule too), nor a game without the Pokédex's flags read (caught null).
 *
 * As a battle opens, its first samples can still carry the battle before's foes (a trainer's too) until the game writes its
 * own (ShinyHunt's #1376). So until the battle's menu is up, or [NuzlockeTracker.FOE_SAMPLES] samples went by in a game whose menu isn't
 * read, a foe the last battle had is skipped - and every foe is while no battle was followed yet (a game just started or
 * resumed: what its memory holds from before isn't known).
 */
class UncaughtAlert {
    private var alerted = false
    private var samples = 0
    /** The last battle's foes; null = no battle followed yet. */
    private var stale: Set<Any>? = null
    private val thisBattle = HashSet<Any>()

    /**
     * [trainer] null = the battle's kind isn't read; [menuUp] = [battleMenuUp]; [dexOf] turns a game's species id into the
     * National Dex number [caught] goes by. Returns the foe to announce, or null.
     */
    fun sample(inBattle: Boolean, trainer: Boolean?, foes: List<MonView>, caught: Set<Int>?, menuUp: Boolean, dexOf: (Int) -> Int): MonView? {
        if (!inBattle) {
            if (thisBattle.isNotEmpty()) stale = thisBattle.toSet()
            thisBattle.clear()
            samples = 0
            alerted = false
            return null
        }
        samples++
        // A foe the game's tables can't name, or at no real level, is a battle read wrong (NUZLOCKE's rule).
        val read = foes.filter { !it.isEgg && it.level in 1..100 && speciesKnown(it.species) }
        val own = if (menuUp || samples > NuzlockeTracker.FOE_SAMPLES) read else stale?.let { old -> read.filter { key(it) !in old } }.orEmpty()
        // Any battle's foes are kept, a trainer's too: they're what the next one's first samples may still hold.
        for (f in own) thisBattle += key(f)
        if (trainer != false || caught == null || alerted) return null
        val found = own.firstOrNull { dexOf(it.species).let { d -> d > 0 && d !in caught } } ?: return null
        alerted = true
        return found
    }

    companion object {
        /** A battler as left in memory: what a turn changes (HP, stat stages) isn't part of it. */
        private fun key(m: MonView): Any = listOf(m.species, m.level, m.maxHp, m.personality)

        /** [snap]'s caught flags and its species-to-National-Dex lookup, as NUZLOCKE reads them. */
        fun caughtOf(snap: SnapshotView): Set<Int>? = snap.pokedex?.caught ?: snap.ownCaught
        fun dexOf(snap: SnapshotView): (Int) -> Int =
            snap.pokedex?.let { d -> { species: Int -> PokedexSource.nationalOf(d.tables, species) } } ?: { it }
    }
}
