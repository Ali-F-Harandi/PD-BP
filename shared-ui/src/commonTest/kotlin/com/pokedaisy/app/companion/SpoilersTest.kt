package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.LocationView
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.SnapshotView
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** SPOILERS ([Spoilers]): the choice per ROM, what counts as seen, moves still to come and when the question comes. */
class SpoilersTest {
    private fun mon(species: Int, level: Int = 5, egg: Boolean = false) = MonView(
        species = species, name = "M$species", level = level, hp = 10, maxHp = 10, status = "", types = emptyList(),
        iconAsset = null, personality = species.toLong(), isEgg = egg,
    )

    private fun field(party: List<MonView>, foes: List<MonView> = emptyList()) = SnapshotView(
        connected = true, game = GameKind.FIRERED, party = party, battleOpponent = foes, inBattle = foes.isNotEmpty(),
        location = LocationView("ROUTE 1", null, 0, 0, 0, 0),
    )

    private lateinit var prefs: Prefs
    private var game = 0

    @BeforeTest fun on() {
        FlaggedFeatures.spoilerFree = true
        prefs = Prefs(PrefsCompanionSettingsTest.Store())
        game = Spoilers.start(prefs, "firered")
    }

    @AfterTest fun off() {
        Spoilers.close(game)
        FlaggedFeatures.spoilerFree = false
    }

    @Test fun nothingIsHiddenUntilHideIsPickedAndTheFlagIsOn() {
        assertEquals(Spoilers.UNANSWERED, Spoilers.choice)
        assertFalse(Spoilers.hiding)
        // No Pokédex: every screen's old rule, all seen.
        assertTrue(Spoilers.seen(150, null))
        Spoilers.set(true)
        assertTrue(Spoilers.hiding)
        assertFalse(Spoilers.seen(150, null))
        FlaggedFeatures.spoilerFree = false
        assertFalse(Spoilers.hiding)
        assertTrue(Spoilers.seen(150, null))
    }

    @Test fun theChoiceIsKeptPerRom() {
        Spoilers.set(true)
        assertEquals(Spoilers.HIDE, prefs.spoilersFor("firered"))
        Spoilers.close(game)
        game = Spoilers.start(prefs, "emerald")
        assertFalse(Spoilers.hiding)
        Spoilers.close(game)
        game = Spoilers.start(prefs, "firered")
        assertTrue(Spoilers.hiding)
    }

    @Test fun whatTheCompanionReadAndWhatWasTappedOpenCountAsSeen() {
        Spoilers.set(true)
        Spoilers.onSample(game, field(listOf(mon(4), mon(0, egg = true)), foes = listOf(mon(16))))
        assertTrue(Spoilers.seen(4, null))
        assertTrue(Spoilers.seen(16, null))
        assertFalse(Spoilers.seen(25, null))
        Spoilers.reveal(Spoilers.monKey(25))
        assertTrue(Spoilers.seen(25, null))
        // Kept for the next start.
        Spoilers.close(game)
        game = Spoilers.start(prefs, "firered")
        assertTrue(Spoilers.seen(16, null))
        assertTrue(Spoilers.seen(25, null))
        assertFalse(Spoilers.seen(150, null))
    }

    @Test fun movesPastTheLevelYouHaveItAtAreStillToCome() {
        Spoilers.set(true)
        Spoilers.onSample(game, field(listOf(mon(4, level = 12))))
        assertEquals(12, Spoilers.knownLevel(4))
        assertFalse(Spoilers.moveAhead(4, 1, 10, Spoilers.knownLevel(4)))
        assertFalse(Spoilers.moveAhead(4, 12, 11, Spoilers.knownLevel(4)))
        assertTrue(Spoilers.moveAhead(4, 13, 12, Spoilers.knownLevel(4)))
        // Not had at all: only its first moves are known; a move on evolving too, once you have one.
        assertTrue(Spoilers.moveAhead(5, 0, 13, Spoilers.knownLevel(5)))
        assertFalse(Spoilers.moveAhead(4, 0, 13, Spoilers.knownLevel(4)))
        Spoilers.reveal(Spoilers.moveKey(4, 13, 12))
        assertFalse(Spoilers.moveAhead(4, 13, 12, 12))
        Spoilers.set(false)
        assertFalse(Spoilers.moveAhead(4, 40, 14, 12))
    }

    @Test fun anEarlySaveIsAskedAMomentIntoTheGame() {
        repeat(2) { Spoilers.onSample(game, field(listOf(mon(4)))) }
        assertFalse(Spoilers.asking)
        Spoilers.onSample(game, field(listOf(mon(4))))
        assertTrue(Spoilers.asking)
        assertFalse(Spoilers.askingOnCompanion)
        // The bar ran out: nothing kept, not asked again this run.
        Spoilers.answer(null)
        assertFalse(Spoilers.asking)
        assertEquals(Spoilers.UNANSWERED, prefs.spoilersFor("firered"))
        Spoilers.pageOpened("DEX")
        assertFalse(Spoilers.asking)
    }

    @Test fun aSaveFurtherOnIsAskedOverTheFirstDexOrGuide() {
        val team = listOf(mon(4), mon(16), mon(19))
        repeat(5) { Spoilers.onSample(game, field(team)) }
        assertFalse(Spoilers.asking)
        Spoilers.pageOpened("BATTLE")
        assertFalse(Spoilers.asking)
        Spoilers.pageOpened("GUIDE")
        assertTrue(Spoilers.asking)
        assertTrue(Spoilers.askingOnCompanion)
        Spoilers.answer(true)
        assertFalse(Spoilers.asking)
        assertEquals(Spoilers.HIDE, prefs.spoilersFor("firered"))
    }

    @Test fun anAnsweredGameIsNeverAsked() {
        prefs.setSpoilersFor("firered", Spoilers.SHOW)
        Spoilers.close(game)
        game = Spoilers.start(prefs, "firered")
        repeat(5) { Spoilers.onSample(game, field(listOf(mon(4)))) }
        Spoilers.pageOpened("DEX")
        assertFalse(Spoilers.asking)
    }
}

/** The 3DS screens' own check ([com.pokedaisy.app.companion.ui.xyKnown]): they carry their Pokédex as rows, not a state. */
class XySpoilersTest {
    private fun row(species: Int, seen: Boolean) = com.pokedaisy.app.companion.ui.XyDexRow(species, species, "M$species", null, emptyList(), seen, false)
    private var game = 0

    @BeforeTest fun on() {
        FlaggedFeatures.spoilerFree = true
        game = Spoilers.start(Prefs(PrefsCompanionSettingsTest.Store()), "0004000000055d00")
    }

    @AfterTest fun off() {
        Spoilers.close(game)
        FlaggedFeatures.spoilerFree = false
    }

    @Test fun aWildPokemonIsNamedOnceThePokedexOrThePlayerHasSeenIt() {
        val marks = listOf(row(10, seen = true), row(11, seen = false)).associateBy { it.species }
        // SHOW (or never answered): everything is named, as before.
        assertTrue(com.pokedaisy.app.companion.ui.xyKnown(11, marks))
        Spoilers.set(true)
        assertTrue(com.pokedaisy.app.companion.ui.xyKnown(10, marks))
        assertFalse(com.pokedaisy.app.companion.ui.xyKnown(11, marks))
        Spoilers.reveal(Spoilers.monKey(11))
        assertTrue(com.pokedaisy.app.companion.ui.xyKnown(11, marks))
    }

    @Test fun whatTheCompanionReadCountsAsSeen() {
        Spoilers.set(true)
        val mon = MonView(species = 25, name = "M25", level = 12, hp = 10, maxHp = 10, status = "", types = emptyList(), iconAsset = null, personality = 25)
        Spoilers.onSample(game, SnapshotView(connected = true, game = GameKind.FIRERED, party = listOf(mon), location = LocationView("ROUTE 1", null, 0, 0, 0, 0)))
        assertTrue(com.pokedaisy.app.companion.ui.xyKnown(25, emptyMap()))
        assertEquals(12, Spoilers.knownLevel(25))
        // A move past its level is still to come; its own level's isn't.
        assertTrue(Spoilers.moveAhead(25, 20, 85, Spoilers.knownLevel(25)))
        assertFalse(Spoilers.moveAhead(25, 12, 84, Spoilers.knownLevel(25)))
    }
}

/** The 3DS DEX list's SHOW, TYPE and SORT ([com.pokedaisy.app.companion.ui.xyDexList]). */
class XyDexListTest {
    private fun row(n: Int, seen: Boolean, caught: Boolean = false, types: List<String> = emptyList(), speed: Int = 0) =
        com.pokedaisy.app.companion.ui.XyDexRow(n, n, "M$n", null, types, seen, caught, stats = listOf(1, 1, 1, 1, 1, speed))
    private val all = listOf(
        row(1, seen = true, caught = true, types = listOf("GRASS", "POISON"), speed = 45),
        row(2, seen = true, types = listOf("FIRE"), speed = 65),
        row(3, seen = false, types = listOf("FIRE", "FLYING"), speed = 100),
        row(4, seen = true, types = listOf("WATER"), speed = 65),
    )
    private fun list(filter: com.pokedaisy.app.companion.ui.XyDexFilter = com.pokedaisy.app.companion.ui.XyDexFilter.ALL, type: String? = null, sort: com.pokedaisy.app.companion.data.DexSort = com.pokedaisy.app.companion.data.DexSort.NUMBER) =
        com.pokedaisy.app.companion.ui.xyDexList(all, filter, type, sort).map { it.number }

    @Test fun theDexOrderKeepsEveryEntry() = assertEquals(listOf(1, 2, 3, 4), list())

    @Test fun aTypeNeverGivesAnUnseenEntryAway() {
        assertEquals(listOf(2), list(type = "FIRE"))
        assertEquals(listOf("GRASS", "POISON", "FIRE", "WATER"), com.pokedaisy.app.companion.ui.xyDexTypes(all))
    }

    @Test fun aStatSortIsHighestFirstAmongTheSeenTiesByNumber() =
        assertEquals(listOf(2, 4, 1), list(sort = com.pokedaisy.app.companion.data.DexSort.SPEED))

    @Test fun showAndTypeAndSortCombine() =
        assertEquals(listOf(1), list(com.pokedaisy.app.companion.ui.XyDexFilter.CAUGHT, "POISON", com.pokedaisy.app.companion.data.DexSort.HP))

    @Test fun partyAndPcKeepsWhatTheSaveHoldsAndEverythingUntilTheBoxesAreRead() {
        val held = com.pokedaisy.app.companion.ui.XyDexFilter.HELD
        assertEquals(listOf(1, 4), com.pokedaisy.app.companion.ui.xyDexList(all, held, null, com.pokedaisy.app.companion.data.DexSort.NUMBER, setOf(1, 4)).map { it.number })
        assertEquals(listOf(1, 2, 3, 4), list(held))
    }

    /** SPOILERS on SHOW names every entry, as in the other games' DEX; on HIDE only those seen. */
    @Test fun nameFindsWhatTheListNames() {
        val named = listOf(row(1, seen = true).copy(name = "Bulba"), row(2, seen = true).copy(name = "ivy"), row(3, seen = false).copy(name = "Bird"), row(4, seen = false).copy(name = "Cat"))
        fun letters() = com.pokedaisy.app.companion.ui.xyDexLetters(named)
        fun b() = com.pokedaisy.app.companion.ui.xyDexList(named, com.pokedaisy.app.companion.ui.XyDexFilter.ALL, null, com.pokedaisy.app.companion.data.DexSort.NUMBER, letter = 'B').map { it.number }
        assertEquals(listOf('B', 'C', 'I'), letters())
        assertEquals(listOf(1, 3), b())
        val flag = FlaggedFeatures.spoilerFree
        FlaggedFeatures.spoilerFree = true
        val game = Spoilers.preview(Spoilers.HIDE)
        try {
            assertEquals(listOf('B', 'I'), letters())
            assertEquals(listOf(1), b())
            assertFalse(com.pokedaisy.app.companion.ui.xyNamed(named[2]))
        } finally { Spoilers.close(game); FlaggedFeatures.spoilerFree = flag }
    }

    @Test fun sortIsOfferedOnlyWithStats() {
        assertEquals(com.pokedaisy.app.companion.data.DexSort.offered(false), com.pokedaisy.app.companion.ui.xyDexSorts(all))
        assertEquals(listOf(com.pokedaisy.app.companion.data.DexSort.NUMBER), com.pokedaisy.app.companion.ui.xyDexSorts(all.map { it.copy(stats = emptyList()) }))
    }
}

/** SETTINGS without the rows a game can't use ([com.pokedaisy.app.companion.ui.withoutRows]): a 3DS game's list. */
class RowsNotInThisGameTest {
    private fun title(name: String) = com.pokedaisy.app.companion.ui.SettingRow(name, null, header = true) {}
    private fun row(name: String, id: SharedSetting? = null) = com.pokedaisy.app.companion.ui.SettingRow(name, "ON", setting = id) {}
    private val rows = listOf(
        title("FF / SPEED"), row("FF", SharedSetting.FF), row("REWIND", SharedSetting.REWIND),
        title("SHADERS"), row("FILTER", SharedSetting.FILTER), row("GRID", SharedSetting.GRID),
        title("APP"), row("HELP"),
    )

    @Test fun nothingHiddenIsTheSameList() =
        assertEquals(rows.map { it.label }, com.pokedaisy.app.companion.ui.withoutRows(rows, emptySet()).map { it.label })

    @Test fun aHiddenRowGoesAndATitleLeftEmptyGoesWithIt() = assertEquals(
        listOf("FF / SPEED", "FF", "APP", "HELP"),
        com.pokedaisy.app.companion.ui.withoutRows(rows, setOf(SharedSetting.REWIND, SharedSetting.FILTER, SharedSetting.GRID)).map { it.label },
    )
}

/** The bag's who-can-use-it row on a 3DS game ([com.pokedaisy.app.companion.ui.xyTmFits]). */
class XyTmFitsTest {
    private fun mon(species: Int, moves: List<String> = emptyList(), egg: Boolean = false) = MonView(
        species = species, name = "M$species", level = 5, hp = 10, maxHp = 10, status = "", types = emptyList(), iconAsset = null,
        personality = species.toLong(), isEgg = egg,
        moves = moves.map { com.pokedaisy.app.companion.data.MoveView(name = it, type = "NORMAL", pp = 5, power = 0, id = 1) },
    )
    private fun detail(vararg items: Int) = com.pokedaisy.app.companion.ui.XyDexDetail(
        emptyList(), emptyList(), null, emptyList(), emptyList(), emptyList(),
        machines = items.map { com.pokedaisy.app.companion.ui.XyDexMachine("TM", it, "Move$it", "NORMAL") },
    )

    @Test fun ableLearnedOrNot() {
        val pages = mapOf(1 to detail(333, 349), 2 to detail(349))
        val party = listOf(mon(1), mon(1, listOf("Move333")), mon(2), mon(1, egg = true), mon(9))
        assertEquals(
            listOf(com.pokedaisy.app.companion.data.TmFit.ABLE, com.pokedaisy.app.companion.data.TmFit.LEARNED, com.pokedaisy.app.companion.data.TmFit.NOT_ABLE,
                com.pokedaisy.app.companion.data.TmFit.NOT_ABLE, com.pokedaisy.app.companion.data.TmFit.NOT_ABLE),
            com.pokedaisy.app.companion.ui.xyTmFits(party, 333) { pages[it] },
        )
    }
}

/** GUIDE > EVOLUTIONS on a 3DS game ([com.pokedaisy.app.companion.ui.xyPartyEvolutions]). */
class XyPartyEvolutionsTest {
    private fun evo(from: Int, to: Int) = com.pokedaisy.app.companion.ui.XyDexEvo("M$from", "M$to", "LV", from, to)
    private fun page(vararg steps: com.pokedaisy.app.companion.ui.XyDexEvo) =
        com.pokedaisy.app.companion.ui.XyDexDetail(emptyList(), emptyList(), null, steps.toList(), emptyList(), emptyList())

    @Test fun onlyWhatEachPartySpeciesBecomesNext() {
        // A page carries the whole family: 1 > 2 > 3.
        val family = page(evo(1, 2), evo(2, 3))
        val pages = mapOf(1 to family, 2 to family, 3 to family, 133 to page(evo(133, 134), evo(133, 135)))
        assertEquals(listOf(1 to 2), com.pokedaisy.app.companion.ui.xyPartyEvolutions(listOf(1)) { pages[it] }.map { it.fromSpecies to it.toSpecies })
        assertEquals(emptyList(), com.pokedaisy.app.companion.ui.xyPartyEvolutions(listOf(3, 9)) { pages[it] })
        assertEquals(listOf(2 to 3, 133 to 134, 133 to 135), com.pokedaisy.app.companion.ui.xyPartyEvolutions(listOf(2, 133)) { pages[it] }.map { it.fromSpecies to it.toSpecies })
    }
}

