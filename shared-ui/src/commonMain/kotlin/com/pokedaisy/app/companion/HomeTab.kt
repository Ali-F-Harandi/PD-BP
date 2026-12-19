package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.i18n.tk

/**
 * The companion's HOME tab (docs/plans/companion-home.md): the useful things in one place, as cards, with a row of
 * shortcuts under them. Which cards and in which order, and which shortcuts, are the player's (SETTINGS > HOME TAB),
 * kept for every game like the tab bar ([com.pokedaisy.app.Prefs.homeCards], [com.pokedaisy.app.Prefs.homeShortcuts]).
 */
enum class HomeCard(val id: String, val label: String) {
    /** The six: icon, level, HP bar, status. A slot opens that Pokémon's summary. */
    PARTY("PARTY", tk("PARTY")),
    /** The region map round the player, the place's name. Opens MAP. */
    MAP("MAP", tk("MAP")),
    /** Play time, badges, the POKéDEX's count. Opens CARD (else DEX). Money, the clock and the battery are HOME's
     * status bar, not a card (the user's call, 2026-11-24). */
    TRAINER("TRAINER", tk("TRAINER")),
    ;

    /** PARTY and MAP take the big places; the others share what's left. */
    val big: Boolean get() = this == PARTY || this == MAP

    companion object {
        fun of(id: String): HomeCard? = entries.firstOrNull { it.id == id }
    }
}

object HomeTab {
    /** The tab's id, in [COMPANION_TABS] and the tab bar. */
    const val ID = "HOME"

    /** This many places for shortcuts; a screen with less room shows the first ones ([com.pokedaisy.app.companion.ui.HomeLayouts]). */
    const val MAX_SHORTCUTS = 8

    val DEFAULT_CARDS: List<String> = HomeCard.entries.map { it.id }

    /** A QUICK MENU action's shortcut id: this before its name ("QUICK.PC"), so it's never a tab's. A build from before
     * them leaves such a place empty. */
    private const val ACTION = "QUICK."

    fun idOf(action: QuickAction): String = ACTION + action.name

    /** The QUICK MENU action the shortcut [id] runs; null = [id] is a tab (or nothing this build knows). */
    fun actionOf(id: String): QuickAction? =
        if (id.startsWith(ACTION)) QuickAction.entries.firstOrNull { it.name == id.substring(ACTION.length) } else null

    /** The PC, WILD ENCOUNTERS and fast-forward first (the user's call, 2026-12-17), then tabs that start off the bar (and
     * NUZLOCKE, while it's on): each only where the game has it, the last ones the first to go where there's no room. */
    val DEFAULT_SHORTCUTS: List<String> =
        listOf(QuickAction.PC, QuickAction.WILD, QuickAction.FF).map(::idOf) + listOf("BOXES", "NUZLOCKE", "ACHIEVEMENTS", "STATES", "GUIDE")

    /** The default before actions could be shortcuts (1.7.0, 1.7.1): a player still on it gets [DEFAULT_SHORTCUTS]. */
    internal val OLD_DEFAULT_SHORTCUTS: List<String> = listOf("BOXES", "NUZLOCKE", "ACHIEVEMENTS", "STATES", "CARD", "GUIDE")

    /**
     * The saved pick: none = the default. [current] = it was saved by a build that has actions; one from before that is the
     * old default as it was (RESET TO DEFAULTS wrote it out) is the default too, anything else is the player's and stays.
     */
    fun savedShortcuts(stored: List<String>?, current: Boolean): List<String> =
        if (stored == null || !current && stored == OLD_DEFAULT_SHORTCUTS) DEFAULT_SHORTCUTS else stored

    /** The tabs a shortcut can open: every tab but HOME itself (BATTLE, MORE and SETTINGS aren't in [COMPANION_TABS]). */
    val shortcutTabs: List<String> get() = COMPANION_TABS.filter { it != ID }

    /** Everything a shortcut can be: the QUICK MENU's actions, then the tabs. */
    val shortcutTargets: List<String> get() = QuickAction.entries.map(::idOf) + shortcutTabs

    /** [stored] read back as cards, in order, each once; unknown ids (a card a newer build added, then went back) dropped. */
    fun cards(stored: List<String>): List<HomeCard> = stored.mapNotNull(HomeCard::of).distinct()

    /** [stored] read back as [MAX_SHORTCUTS] places, "" = empty, each shortcut at most once. */
    fun places(stored: List<String>): List<String> {
        val seen = mutableSetOf<String>()
        val targets = shortcutTargets
        return (0 until MAX_SHORTCUTS).map { i ->
            stored.getOrNull(i)?.takeIf { it in targets && seen.add(it) }.orEmpty()
        }
    }

    /** The shortcuts drawn for a game that has [available] tabs and can run what [offered] says: the filled places, in order. */
    fun shortcuts(stored: List<String>, available: List<String>, offered: (QuickAction) -> Boolean = { false }): List<String> =
        places(stored).filter { id -> actionOf(id)?.let(offered) ?: (id in available) }

    /** [cards] with [card] moved one place up ([by] -1) or down (+1), the order of the others kept. */
    fun move(cards: List<String>, card: String, by: Int): List<String> {
        val i = cards.indexOf(card)
        val j = i + by
        if (i < 0 || j !in cards.indices) return cards
        return cards.toMutableList().apply { add(j, removeAt(i)) }
    }

    /** [cards] with [card] turned off, or turned on at the end (MOVE UP takes it further). */
    fun toggle(cards: List<String>, card: String): List<String> = if (card in cards) cards - card else cards + card
}
