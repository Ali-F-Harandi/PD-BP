package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.i18n.tr

/** A run as plain text, for a forum post or a chat: the NUZLOCKE tab's COPY AS TEXT. In the app's language, as the tab shows it. */
object NuzlockeReport {
    /** [game] = its name (empty: left out), [species] names a species as the game does. */
    fun write(run: NuzlockeRun, game: String, species: (Int) -> String = ::speciesName): String {
        val parts = mutableListOf<List<String>>()
        parts += listOf(
            listOf(tr("NUZLOCKE"), game).filter { it.isNotBlank() }.joinToString(": "),
            tr("{0} ALIVE · {1} FAINTED", run.alive.size, run.dead.size),
        )
        if (run.alive.isNotEmpty()) parts += listOf(tr("TEAM")) + run.alive.map { mon ->
            line(mon.title(species), tr("Lv{0}", mon.level), if (mon.areaName.isEmpty()) tr("With you from the start") else tr("Joined in {0}", mon.areaName))
        }
        if (run.dead.isNotEmpty()) parts += listOf(tr("GRAVEYARD")) + run.dead.map { mon ->
            line(mon.title(species), tr("Lv{0}", mon.diedLevel), if (mon.diedIn.isEmpty()) "" else tr("Fainted in {0}", mon.diedIn))
        }
        // In the order they were met: the tab has the newest on top, a report reads from the start.
        if (run.encounters.isNotEmpty()) parts += listOf(tr("ENCOUNTERS")) + run.encounters.map { e ->
            "- ${e.areaName.ifEmpty { "?" }}: " + listOf(species(e.species), outcome(e.outcome)).filter { it.isNotEmpty() }.joinToString(", ")
        }
        if (run.rules.dupes) parts += listOf(tr("RULES"), "- " + tr("DUPES CLAUSE"))
        return parts.joinToString("\n\n") { it.joinToString("\n") } + "\n"
    }

    fun outcome(o: NuzlockeOutcome): String = when (o) {
        NuzlockeOutcome.NOW -> tr("NOW")
        NuzlockeOutcome.CAUGHT -> tr("CAUGHT|run")
        NuzlockeOutcome.MISSED -> tr("MISSED")
    }

    private fun line(vararg parts: String) = "- " + parts.filter { it.isNotEmpty() }.joinToString(", ")

    /** Its nickname with the species behind it, or the species alone where it has none. */
    private fun NuzlockeMon.title(species: (Int) -> String): String {
        val kind = species(this.species)
        return if (kind.isEmpty() || name.equals(kind, ignoreCase = true)) name.ifEmpty { kind } else "$name ($kind)"
    }
}
