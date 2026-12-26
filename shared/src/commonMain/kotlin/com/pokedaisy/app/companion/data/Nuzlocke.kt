package com.pokedaisy.app.companion.data

/**
 * The NUZLOCKE tab's run (companion.Nuzlocke holds it per ROM): a tracker only, it never touches the game or the save.
 * The rules it follows: the first wild Pokémon met in each map section is that area's one encounter (caught, or missed
 * for good), and a Pokémon that faints is out of the run, even revived. Everything here comes from the samples the
 * companion already takes ([NuzlockeSample.of]): the map section, the battle's foe and type, the party by personality,
 * and the Pokédex's caught flags (a catch sent to the PC leaves the party as it was).
 */

/** What became of an area's encounter. NOW = the battle is still on (or just ended and the catch isn't in yet). */
enum class NuzlockeOutcome { NOW, CAUGHT, MISSED }

/** An area's encounter: [area] = the map section id, [areaName] as the game names it, [species] the foe met. */
data class NuzlockeEncounter(
    val area: Int,
    val areaName: String,
    val species: Int,
    val outcome: NuzlockeOutcome,
)

/**
 * A Pokémon of the run, by [personality] (the party read's id) and, for two that share one (a Ninjask and the Shedinja left
 * behind as it evolved), [species]: [name] its nickname or species name, [areaName] where it
 * joined (empty: in the party when the run started), [dead] once it fainted, with where and at which level.
 */
data class NuzlockeMon(
    val personality: Long,
    val species: Int,
    val name: String,
    val level: Int,
    val areaName: String = "",
    val dead: Boolean = false,
    val diedIn: String = "",
    val diedLevel: Int = 0,
)

/** The run's rules: [dupes] = a species already caught doesn't use up an area; [warnings] = notices on the game screen. */
data class NuzlockeRules(val dupes: Boolean = false, val warnings: Boolean = true)

data class NuzlockeRun(
    val encounters: List<NuzlockeEncounter> = emptyList(),
    val mons: List<NuzlockeMon> = emptyList(),
    val rules: NuzlockeRules = NuzlockeRules(),
) {
    fun encounterAt(area: Int): NuzlockeEncounter? = encounters.firstOrNull { it.area == area }
    /** Its entry; [species] tells two with one personality apart (one that evolved since is found without it). */
    fun monOf(personality: Long, species: Int = 0): NuzlockeMon? = if (personality == 0L) null else
        mons.firstOrNull { it.personality == personality && it.species == species } ?: mons.firstOrNull { it.personality == personality }
    fun isDead(personality: Long, species: Int = 0): Boolean = monOf(personality, species)?.dead == true
    val alive: List<NuzlockeMon> get() = mons.filter { !it.dead }
    val dead: List<NuzlockeMon> get() = mons.filter { it.dead }

    /** One line per field, tab-separated (names lose their tabs): what Prefs keeps per ROM. */
    fun encode(): String = buildString {
        append("v1\n")
        append("rules\t${rules.dupes.bit}\t${rules.warnings.bit}\n")
        encounters.forEach { append("enc\t${it.area}\t${it.species}\t${it.outcome.name}\t${clean(it.areaName)}\n") }
        mons.forEach {
            append("mon\t${it.personality}\t${it.species}\t${it.level}\t${it.dead.bit}\t${it.diedLevel}\t")
            append("${clean(it.name)}\t${clean(it.areaName)}\t${clean(it.diedIn)}\n")
        }
    }

    companion object {
        private val Boolean.bit get() = if (this) "1" else "0"
        private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')

        /** [encode]'s text back; a line that doesn't parse is skipped. */
        fun decode(text: String?): NuzlockeRun {
            if (text.isNullOrBlank()) return NuzlockeRun()
            var rules = NuzlockeRules()
            val encounters = mutableListOf<NuzlockeEncounter>()
            val mons = mutableListOf<NuzlockeMon>()
            for (line in text.lines()) {
                val f = line.split('\t')
                runCatching {
                    when (f[0]) {
                        "rules" -> rules = NuzlockeRules(dupes = f[1] == "1", warnings = f[2] == "1")
                        "enc" -> encounters += NuzlockeEncounter(
                            f[1].toInt(), f.getOrElse(4) { "" }, f[2].toInt(),
                            // A battle cut short by closing the game: missed, as it would have been.
                            NuzlockeOutcome.valueOf(f[3]).let { if (it == NuzlockeOutcome.NOW) NuzlockeOutcome.MISSED else it },
                        )
                        "mon" -> mons += NuzlockeMon(
                            personality = f[1].toLong(), species = f[2].toInt(), level = f[3].toInt(), dead = f[4] == "1",
                            diedLevel = f[5].toInt(), name = f[6], areaName = f.getOrElse(7) { "" }, diedIn = f.getOrElse(8) { "" },
                        )
                    }
                }
            }
            return NuzlockeRun(encounters, mons, rules)
        }
    }
}

/** A party Pokémon as the tracker needs it. */
data class NuzlockePartyMon(
    val personality: Long,
    val species: Int,
    val name: String,
    val level: Int,
    val hp: Int,
    val maxHp: Int,
    val isEgg: Boolean = false,
    /** Its number in [NuzlockeSample.caught] (national dex). */
    val dex: Int = species,
)

/**
 * One companion sample, cut down to what the tracker reads: [trainer] null = the battle's type wasn't read (no
 * encounter is counted then), [foeSpecies] 0 = no foe read yet, [caught] null = no Pokédex flags.
 */
data class NuzlockeSample(
    val inBattle: Boolean,
    val trainer: Boolean?,
    val area: Int,
    val areaName: String,
    val foeSpecies: Int,
    val foeName: String,
    val party: List<NuzlockePartyMon>,
    val caught: Set<Int>?,
    /** The battle's menu is up, so the foe read is this battle's: as a battle opens, its memory still holds the last one's. */
    val menuUp: Boolean = true,
    /** The foe's number in [caught], which goes by national dex number, not the game's own species id (they part at Hoenn's). */
    val foeDex: Int = foeSpecies,
) {
    companion object {
        fun of(s: SnapshotView): NuzlockeSample {
            // A foe the game's tables can't name, or at no real level, is a battle read wrong (Celia's battlers, a
            // scripted battle's Lv0 foe): no foe, so no encounter, rather than one with a made-up Pokémon.
            val foe = s.battleOpponent.firstOrNull { it.species != 0 && it.level in 1..100 && speciesKnown(it.species) }
            return NuzlockeSample(
                inBattle = s.inBattle,
                trainer = s.isTrainerBattle,
                // Gen 1's map section is the map itself: its town map area instead (a cave's floors, a town's houses as one) on
                // the Kanto carts, whose map ids are Yellow's (Brown's region is its own: its maps as they are).
                area = if (s.game.isGen1 && s.game != GameKind.BROWN) gen1Area(s.regionMapSectionId) else s.regionMapSectionId,
                areaName = s.location.mapSecName,
                foeSpecies = foe?.species ?: 0,
                foeName = foe?.name.orEmpty(),
                party = s.party.map {
                    NuzlockePartyMon(nuzlockeId(it.personality), it.species, it.shownName, it.level, it.hp, it.maxHp, it.isEgg,
                        dex = s.pokedex?.let { d -> PokedexSource.nationalOf(d.tables, it.species) } ?: it.species)
                },
                caught = s.pokedex?.caught ?: s.ownCaught,
                menuUp = battleMenuUp(s),
                foeDex = foe?.species?.let { species -> s.pokedex?.let { PokedexSource.nationalOf(it.tables, species) } } ?: foe?.species ?: 0,
            )
        }
    }
}

/** The battle's own menu is up in [s], so the foe read is this battle's: as a battle opens, its memory still holds the last one's. */
fun battleMenuUp(s: SnapshotView): Boolean =
    s.battleInputState == BATTLE_INPUT_ACTION_SELECT || s.battleInputState == BATTLE_INPUT_MOVE_SELECT ||
        s.battleInputState == BATTLE_INPUT_BAG_OPEN || s.battleInputState == BATTLE_INPUT_PARTY_OPEN

/** A party Pokémon's id in the run: its personality's 32 bits. The GBA and DS personalities are those; the Game Boy's stand-in
 * (gbMonKey) carries the species above them, which an evolution changes - its trainer ID and DVs are what stay. */
fun nuzlockeId(personality: Long): Long = personality and 0xFFFFFFFFL

/**
 * [p]'s index among [mons], or -1: its personality's entry, unless that one is another Pokémon of [party]. A Ninjask and the
 * Shedinja left behind as it evolved share a personality; both stand in the party as the second one appears, so the entry
 * they had goes to the first of the two and the other gets its own. Two of one species share theirs, as a copy read twice would.
 */
private fun entryOf(mons: List<NuzlockeMon>, party: List<NuzlockePartyMon>, p: NuzlockePartyMon): Int {
    fun own(species: Int) = mons.indexOfFirst { it.personality == p.personality && it.species == species }
    own(p.species).let { if (it >= 0) return it }
    val twins = party.filter { it.personality == p.personality }.map { it.species }.distinct()
    val free = mons.indices.filter { mons[it].personality == p.personality && mons[it].species !in twins }
    return free.getOrElse(twins.filter { own(it) < 0 }.indexOf(p.species)) { -1 }
}

/** What a sample changed that's worth a notice on the game screen (the companion words them). */
sealed class NuzlockeEvent {
    data class FirstEncounter(val areaName: String, val foe: String) : NuzlockeEvent()
    data class AreaUsed(val areaName: String) : NuzlockeEvent()
    data class Dupe(val foe: String) : NuzlockeEvent()
    data class Caught(val name: String, val areaName: String) : NuzlockeEvent()
    data class Died(val name: String) : NuzlockeEvent()
    /** A dead Pokémon brought back to health (a Pokémon Center, a revive) or taken into a battle. */
    data class DeadInParty(val name: String) : NuzlockeEvent()
}

/**
 * Follows a run sample by sample ([feed]); [run] is the state to keep. Fainting needs [FAINT_SAMPLES] samples in a row
 * at 0 HP (one torn read mustn't end a Pokémon's run), and an encounter is settled [SETTLE_SAMPLES] samples after its
 * battle ends (the catch reaches the party / Pokédex during the battle, but a sample can land in between).
 */
class NuzlockeTracker(run: NuzlockeRun = NuzlockeRun()) {
    var run: NuzlockeRun = run
        private set

    /** Replaces the run (a change made on the tab): the battle being followed is kept. */
    fun set(r: NuzlockeRun) { run = r }

    /** Another ROM's run (or the first): nothing of the last battle carries over. */
    fun reset(r: NuzlockeRun) {
        run = r
        wasInBattle = false
        battleJudged = false
        pendingArea = null
        zeroHp.clear()
        lastHp.clear()
        lastCaught = null
        eggs.clear()
    }

    private var wasInBattle = false
    // This battle's foe was looked at (once a foe was read): one encounter at most per battle.
    private var battleJudged = false
    // The encounter this battle decides: its area, and the party / caught flags from before it.
    private var pendingArea: Int? = null
    private var pendingSpecies = 0
    private var pendingDex = 0
    private var pendingFoe = ""
    private var partyBefore: Set<Long> = emptySet()
    private var caughtBefore: Set<Int>? = null
    private var settleLeft = 0
    // Samples of this battle so far, for a game whose battle menu isn't read.
    private var battleSamples = 0
    // By personality and species, as the run's entries are.
    private val zeroHp = mutableMapOf<Pair<Long, Int>, Int>()
    private val lastHp = mutableMapOf<Pair<Long, Int>, Int>()
    // The last sample's caught flags, and every egg seen (a hatch isn't a gift).
    private var lastCaught: Set<Int>? = null
    private val eggs = mutableSetOf<Long>()

    fun feed(s: NuzlockeSample): List<NuzlockeEvent> {
        // The title screen, a save not loaded yet: nothing to follow.
        if (s.party.isEmpty()) return emptyList()
        val events = mutableListOf<NuzlockeEvent>()
        val party = s.party.filter { it.personality != 0L && it.species != 0 && !it.isEgg }
        s.party.filter { it.isEgg && it.personality != 0L }.forEach { eggs += it.personality }

        // New faces join the run where they're first seen; the living keep their name and level up to date.
        var mons = run.mons
        // The party the run starts with has been along from the start (no area).
        val first = mons.isEmpty()
        val gifts = mutableListOf<NuzlockePartyMon>()
        for (p in party) {
            val known = entryOf(mons, party, p)
            if (known < 0) {
                // Left behind by its twin's evolution: not a gift, and from where that one came.
                val twin = mons.firstOrNull { it.personality == p.personality }
                mons = mons + NuzlockeMon(p.personality, p.species, p.name, p.level, areaName = twin?.areaName ?: if (first) "" else s.areaName)
                // A gift (SoulGold's ZIGZAGOON in Cherrygrove: Discord, 2026-12-04): joined outside a battle, its species
                // caught just now. A Pokemon from the PC was caught before; an egg that hatched isn't one.
                if (twin == null && !first && !s.inBattle && !wasInBattle && pendingArea == null && p.personality !in eggs &&
                    lastCaught?.contains(p.dex) == false && s.caught?.contains(p.dex) == true) gifts += p
            } else if (!mons[known].dead && (mons[known].name != p.name || mons[known].level != p.level || mons[known].species != p.species)) {
                mons = mons.toMutableList().also { it[known] = it[known].copy(name = p.name, level = p.level, species = p.species) }
            }
        }
        if (mons !== run.mons) run = run.copy(mons = mons)
        // A gift uses up the area like a catch (NOT USED on the tab gives it back).
        gifts.firstOrNull()?.let { g ->
            if (run.encounterAt(s.area) == null) {
                run = run.copy(
                    encounters = run.encounters + NuzlockeEncounter(s.area, s.areaName, g.species, NuzlockeOutcome.CAUGHT),
                    mons = run.mons.map { if (it.personality == g.personality) it.copy(areaName = s.areaName) else it },
                )
                events += NuzlockeEvent.Caught(g.name, s.areaName)
            }
        }

        if (s.inBattle && !wasInBattle) { battleJudged = false; battleSamples = 0 }
        if (s.inBattle) battleSamples++
        // A wild battle's first foe: the area's encounter, if it hasn't had one. Not on the battle's first samples: it opens
        // with the last battle's foe still in memory, and an encounter judged on that named the wrong Pokémon and then
        // never saw it caught (a player's report: every encounter MISSED). So at its menu, or after a few samples without one.
        val foeIsThisBattles = s.menuUp || battleSamples > FOE_SAMPLES
        if (s.inBattle && !battleJudged && foeIsThisBattles && s.foeSpecies != 0 && s.trainer != null) {
            battleJudged = true
            party.filter { it.hp > 0 && entryOf(run.mons, party, it).let { i -> i >= 0 && run.mons[i].dead } }.forEach { events += NuzlockeEvent.DeadInParty(it.name) }
            if (s.trainer == false) {
                when {
                    run.encounterAt(s.area) != null -> events += NuzlockeEvent.AreaUsed(s.areaName)
                    run.rules.dupes && s.caught?.contains(s.foeDex) == true -> events += NuzlockeEvent.Dupe(s.foeName)
                    else -> {
                        run = run.copy(encounters = run.encounters + NuzlockeEncounter(s.area, s.areaName, s.foeSpecies, NuzlockeOutcome.NOW))
                        pendingArea = s.area
                        pendingSpecies = s.foeSpecies
                        pendingDex = s.foeDex
                        pendingFoe = s.foeName
                        partyBefore = s.party.map { it.personality }.toSet()
                        caughtBefore = s.caught
                        settleLeft = SETTLE_SAMPLES
                        events += NuzlockeEvent.FirstEncounter(s.areaName, s.foeName)
                    }
                }
            }
        }

        pendingArea?.let { area -> settle(area, s, events) }

        // Fainting: out of the run for good. A dead Pokémon healed again gets a reminder, once each time.
        for (p in party) {
            val at = entryOf(run.mons, party, p)
            val mon = run.mons.getOrNull(at) ?: continue
            val id = p.personality to p.species
            if (p.hp == 0 && p.maxHp > 0) {
                val n = (zeroHp[id] ?: 0) + 1
                zeroHp[id] = n
                if (!mon.dead && n >= FAINT_SAMPLES) {
                    run = run.copy(mons = run.mons.mapIndexed { i, it ->
                        if (i == at) it.copy(dead = true, diedIn = s.areaName, diedLevel = p.level) else it
                    })
                    events += NuzlockeEvent.Died(mon.name)
                }
            } else {
                zeroHp.remove(id)
                if (mon.dead && p.hp > 0 && lastHp[id] == 0 && !s.inBattle) events += NuzlockeEvent.DeadInParty(mon.name)
            }
            lastHp[id] = p.hp
        }
        wasInBattle = s.inBattle
        if (s.caught != null) lastCaught = s.caught
        return events
    }

    private fun settle(area: Int, s: NuzlockeSample, events: MutableList<NuzlockeEvent>) {
        val joined = s.party.firstOrNull { it.personality != 0L && it.personality !in partyBefore && it.species == pendingSpecies }
        val toPc = caughtBefore?.contains(pendingDex) == false && s.caught?.contains(pendingDex) == true
        val outcome = when {
            joined != null || toPc -> NuzlockeOutcome.CAUGHT
            s.inBattle -> return
            --settleLeft > 0 -> return
            else -> NuzlockeOutcome.MISSED
        }
        pendingArea = null
        // Changed on the tab meanwhile (cleared or set by hand): the player's word stands.
        val e = run.encounterAt(area)?.takeIf { it.outcome == NuzlockeOutcome.NOW } ?: return
        run = run.copy(encounters = run.encounters.map { if (it.area == area) e.copy(outcome = outcome) else it })
        if (outcome == NuzlockeOutcome.CAUGHT) {
            events += NuzlockeEvent.Caught(joined?.name ?: pendingFoe, e.areaName)
            // The catch joined where it was met (the roster above saw it first in this sample).
            if (joined != null) run = run.copy(mons = run.mons.map { if (it.personality == joined.personality && it.species == joined.species) it.copy(areaName = e.areaName) else it })
        }
    }

    companion object {
        const val FAINT_SAMPLES = 2
        const val SETTLE_SAMPLES = 4
        /** A battle's samples before its foe is trusted with no menu read. */
        const val FOE_SAMPLES = 4
    }
}
