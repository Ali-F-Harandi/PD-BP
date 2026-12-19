package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** The Battle Cockpit's numbers: hits to faint the foe, who moves first, the BEST move. Worked out by hand with Gen 3's formula. */
class BattleNumbersTest {
    private var prior = activeGame
    @Before fun setUp() { prior = activeGame; activeGame = GameKind.FIRERED }
    @After fun tearDown() { activeGame = prior }

    private fun mon(
        types: List<String>, stats: List<Int>?, hp: Int = 100, maxHp: Int = 100, stages: List<Int>? = null, status: String = "",
        moves: List<MoveView> = emptyList(),
    ) = MonView(1, "X", 50, hp, maxHp, status, types, null, moves = moves, battleStats = stats, statStages = stages)

    // Power 40 Normal vs Normal, Lv50, Attack = Defense = 100: ((22 * 40 * 100 / 100) / 50 + 2) = 19, x1.5 = 28 max, 23 min.
    private val tackle = MoveView("T", "Normal", 35, 40, vs = listOf(MoveVsFoe("F", "1x", 100)), id = 33)

    @Test
    fun `hits to faint the foe from the HP it has left`() {
        val you = mon(listOf("Normal"), listOf(100, 100, 100, 100, 100))
        // 100 HP: 4 hits at 28, 5 at 23.
        val d = damageRange(you, mon(listOf("Normal"), listOf(100, 100, 100, 100, 100)), tackle)!!
        assertEquals(4, d.hitsMin)
        assertEquals(5, d.hitsMax)
        assertEquals("4HKO?", d.hitsLabel)
        // 46 HP: 2 hits whatever the rolls (2 x 23 = 46).
        assertEquals("2HKO", damageRange(you, mon(listOf("Normal"), listOf(100, 100, 100, 100, 100), hp = 46), tackle)!!.hitsLabel)
        // One hit: the label already says KO.
        assertNull(damageRange(you, mon(listOf("Normal"), listOf(100, 100, 100, 100, 100), hp = 20), tackle)!!.hitsLabel)
        // Past 4 hits: nothing.
        assertNull(damageRange(you, mon(listOf("Normal"), listOf(100, 100, 100, 100, 100), hp = 200, maxHp = 200), tackle)!!.hitsLabel)
    }

    @Test
    fun `who moves first by Speed, its stage and paralysis`() {
        val you = mon(listOf("Normal"), listOf(100, 100, 80, 100, 100))
        val foe = mon(listOf("Normal"), listOf(100, 100, 60, 100, 100))
        assertEquals(TurnOrder.YOU_FIRST, turnOrder(you, foe))
        // -1 Speed: 80 x 2 / 3 = 53, under 60.
        assertEquals(TurnOrder.FOE_FIRST, turnOrder(you.copy(statStages = listOf(0, 0, -1, 0, 0)), foe))
        // Paralysis quarters it in Gen 3: 80 / 4 = 20.
        assertEquals(TurnOrder.FOE_FIRST, turnOrder(you.copy(status = "PAR"), foe))
        assertEquals(TurnOrder.TIE, turnOrder(you, foe.copy(battleStats = listOf(100, 100, 80, 100, 100))))
        assertNull(turnOrder(you, foe.copy(battleStats = null)))
    }

    @Test
    fun `the BEST move faints the foe soonest`() {
        val water = MoveView("S", "Water", 15, 95, vs = listOf(MoveVsFoe("F", "2x", 200)), id = 57)
        val growl = MoveView("G", "Normal", 40, 0, vs = emptyList(), id = 45)
        val you = mon(listOf("Normal"), listOf(100, 100, 100, 100, 100), moves = listOf(growl, tackle, water))
        val foe = mon(listOf("Fire"), listOf(100, 100, 100, 100, 100))
        assertEquals(2, bestMoveIndex(you, foe))
        // Out of PP: not a pick, and one damaging move left is no choice.
        assertNull(bestMoveIndex(you.copy(moves = listOf(growl, tackle, water.copy(pp = 0))), foe))
        // A move that faints its user is never the pick.
        val boom = MoveView("E", "Normal", 5, 250, vs = listOf(MoveVsFoe("F", "1x", 100)), id = 153)
        assertEquals(2, bestMoveIndex(you.copy(moves = listOf(boom, tackle, water)), foe))
    }
}

/** SUGGESTIONS' numbers: a party Pokémon's BEST move against the foe. */
class BestPickTest {
    private var prior = activeGame
    @Before fun setUp() { prior = activeGame; activeGame = GameKind.FIRERED }
    @After fun tearDown() { activeGame = prior }

    private val even = listOf(100, 100, 100, 100, 100)
    private val tackle = MoveView("T", "Normal", 35, 40, id = 33)

    @Test
    fun `SUGGESTIONS' pick is the move BEST tags`() {
        val foe = MonView(1, "X", 50, 100, 100, "", listOf("Normal"), null, moves = listOf(tackle),
            battleStats = even, statStages = List(7) { 0 })
        val weak = MoveView("W", "Normal", 35, 20, id = 1)
        val mate = MonView(2, "M", 50, 100, 100, "", listOf("Normal"), null, moves = listOf(weak, tackle),
            stats = MonStats(List(6) { 0 }, List(6) { 0 }, 0, listOf(100) + even))
        val (mv, d) = bestPick(mate, foe)!!
        assertEquals("T", mv.name)
        assertEquals(28, d.maxPct)
        // One damaging move: nothing to choose between.
        assertNull(bestPick(mate.copy(moves = listOf(tackle)), foe))
    }
}

/** Hold to preview's what-ifs: the foe's hardest hit back, the turn's outcome, a teammate switching in. */
class WhatIfTest {
    private var prior = activeGame
    @Before fun setUp() { prior = activeGame; activeGame = GameKind.FIRERED }
    @After fun tearDown() { activeGame = prior }

    private val even = listOf(100, 100, 100, 100, 100)
    // Power 40, no matchup set: [against] works it out. Normal on Normal with the same-type bonus: 23-28 (see above).
    private val tackle = MoveView("T", "Normal", 35, 40, id = 33)
    private fun mon(hp: Int, speed: Int = 100, moves: List<MoveView> = listOf(tackle)) =
        MonView(1, "X", 50, hp, 100, "", listOf("Normal"), null, moves = moves,
            battleStats = listOf(100, 100, speed, 100, 100), statStages = List(7) { 0 })

    @Test
    fun `its hardest hit back and whether you live`() {
        val mine = tackle.copy(vs = listOf(MoveVsFoe("F", "1x", 100)))
        // 100 HP left: its 23-28 leaves you up.
        assertEquals(TurnOutcome.SURVIVE, moveWhatIf(mon(100), mon(100), mine)!!.outcome)
        assertEquals(28, moveWhatIf(mon(100), mon(100), mine)!!.hitBack!!.maxPct)
        // 25 HP: only its high rolls faint you; 20: any roll.
        assertEquals(TurnOutcome.MAY_FAINT, moveWhatIf(mon(25), mon(100), mine)!!.outcome)
        assertEquals(TurnOutcome.FAINT, moveWhatIf(mon(20), mon(100), mine)!!.outcome)
        // Faster, and the foe has 20 HP: you faint it before it moves.
        assertEquals(TurnOutcome.KO_FIRST, moveWhatIf(mon(20, speed = 120), mon(20), mine)!!.outcome)
        // Slower: it hits first, so the KO doesn't save you.
        assertEquals(TurnOutcome.FAINT, moveWhatIf(mon(20, speed = 80), mon(20), mine)!!.outcome)
        // A move that goes first (QUICK ATTACK's priority) does, even slower.
        val quick = MoveView("Q", "Normal", 30, 40, vs = listOf(MoveVsFoe("F", "1x", 100)), id = 98)
        assertEquals(TurnOutcome.KO_FIRST, moveWhatIf(mon(20, speed = 80), mon(20), quick)!!.outcome)
        // Unless the foe has a quick move of its own: then speed decides again.
        assertEquals(TurnOutcome.FAINT, moveWhatIf(mon(20, speed = 80), mon(20, moves = listOf(quick)), quick)!!.outcome)
        assertEquals(TurnOutcome.FAINT, moveWhatIf(mon(20, speed = 120), mon(20, moves = listOf(quick)), mine)!!.outcome)
    }

    @Test
    fun `each reply counts on its own, a protecting move first and a slower KO`() {
        val mine = tackle.copy(vs = listOf(MoveVsFoe("F", "1x", 100)))
        // PROTECT (182) goes first at +3 and does no damage; the foe's lethal move comes after yours.
        val protect = MoveView("P", "Normal", 10, 0, id = 182)
        val big = MoveView("B", "Normal", 15, 200, id = 34)
        val foe = mon(20, moves = listOf(protect, big))
        // Faster and a sure KO: the big hit never lands; the worst is a protected turn, which you live through.
        assertEquals(TurnOutcome.SURVIVE, moveWhatIf(mon(20, speed = 120), foe, mine)!!.outcome)
        // Slower: the big hit comes first and faints you.
        assertEquals(TurnOutcome.FAINT, moveWhatIf(mon(20, speed = 80), foe, mine)!!.outcome)
    }

    @Test
    fun `with the foe's Speed hidden, KO FIRST comes from priority alone`() {
        val mine = tackle.copy(vs = listOf(MoveVsFoe("F", "1x", 100)))
        val quick = MoveView("Q", "Normal", 30, 40, vs = listOf(MoveVsFoe("F", "1x", 100)), id = 98)
        // SPOILERS hide the foe's moves and Speed: faster or not, a plain KO says nothing about who's first.
        val hidden = mon(20, moves = emptyList())
        assertEquals(null, moveWhatIf(mon(20, speed = 120), hidden, mine, speedKnown = false)!!.outcome)
        assertEquals(TurnOutcome.KO_FIRST, moveWhatIf(mon(20, speed = 120), hidden, mine)!!.outcome)
        // A quick move is first by priority whatever the Speeds.
        assertEquals(TurnOutcome.KO_FIRST, moveWhatIf(mon(20, speed = 80), hidden, quick, speedKnown = false)!!.outcome)
    }

    @Test
    fun `a teammate switching in takes the hit and hits back`() {
        val foe = mon(100)
        // A party Pokémon: stats from the summary's (HP, Attack, Defense, Speed, Sp. Atk, Sp. Def), no battle stats.
        val mate = MonView(2, "M", 50, 100, 100, "", listOf("Normal"), null, moves = listOf(tackle),
            stats = MonStats(List(6) { 0 }, List(6) { 0 }, 0, listOf(100) + even))
        val w = switchWhatIf(mate, foe)!!
        assertEquals(TurnOutcome.SURVIVE, w.outcome)
        assertEquals("4HKO?", w.dealt!!.hitsLabel)
        // Nothing read of its stats: no what-if.
        assertNull(switchWhatIf(mate.copy(stats = null), foe))
    }
}

/** The switch-in pick (POKéMON's BEST, SUGGESTIONS' order): a race in real damage, the free hit coming in counted. */
class SwitchRankTest {
    private var prior = activeGame
    @Before fun setUp() { prior = activeGame; activeGame = GameKind.FIRERED }
    @After fun tearDown() { activeGame = prior }

    private val tackle = MoveView("T", "Normal", 35, 40, vs = listOf(MoveVsFoe("F", "1x", 100)), id = 33)

    private fun mon(types: List<String>, stats: List<Int>?, hp: Int = 100, moves: List<MoveView> = emptyList()) =
        MonView(1, "X", 50, hp, 100, "", types, null, moves = moves, battleStats = stats)

    @Test
    fun `the switch-in pick runs the race in real damage`() {
        val stats = listOf(100, 100, 100, 100, 100)
        // The foe: 100 HP, a TACKLE that does 23-28 to a 100-HP Normal.
        val foe = mon(listOf("Normal"), stats, moves = listOf(tackle))
        // Fast and fit: 4-5 hits to win, the foe needs 4 on it (one spent coming in): too close.
        val even = mon(listOf("Normal"), listOf(100, 100, 120, 100, 100), moves = listOf(tackle))
        // Strong: SURF-like 2x hits do the job in fewer hits.
        val water = MoveView("S", "Water", 15, 95, vs = emptyList(), id = 57)
        val strong = mon(listOf("Water"), listOf(100, 100, 120, 100, 100), moves = listOf(water))
        val fireFoe = foe.copy(types = listOf("Fire"))
        // Nearly fainted: the free hit coming in (16-19, no own-type bonus for a Fire foe) finishes it.
        val weak = mon(listOf("Normal"), stats, hp = 15, moves = listOf(tackle))
        val rStrong = switchRank(strong, fireFoe)!!
        val rWeak = switchRank(weak, fireFoe)!!
        assertEquals(3, rStrong.tier)
        assertEquals(0, rWeak.tier)
        assertEquals(true, rStrong > rWeak)
        assertEquals(true, switchRank(even, foe)!!.tier in 1..3)
        // The foe's moves unknown (SPOILERS, unread): no race, only how fast it knocks the foe out.
        assertEquals(2, switchRank(strong, fireFoe.copy(moves = emptyList()))!!.tier)
        // No stats read: no rank (the type chart's order takes over).
        assertNull(switchRank(strong.copy(battleStats = null), fireFoe))
        // Fainted: never a pick.
        assertNull(switchRank(strong.copy(hp = 0), fireFoe))
    }

    @Test
    fun `the one out stays in without the free hit`() {
        val fireFoe = mon(listOf("Fire"), listOf(100, 100, 100, 100, 100), moves = listOf(tackle))
        // 15 HP: a switch-in would faint to the hit it takes coming in, but staying in it hits first.
        val weak = mon(listOf("Normal"), listOf(100, 100, 120, 100, 100), hp = 15, moves = listOf(tackle))
        assertEquals(0, switchRank(weak, fireFoe)!!.tier)
        val stay = switchRank(weak, fireFoe, staying = true)!!
        assertEquals(true, stay > switchRank(weak, fireFoe)!!)
        assertEquals(true, stay.tier >= 1)
    }

    @Test
    fun `a move out of PP never runs the race`() {
        val stats = listOf(100, 100, 100, 100, 100)
        val fireFoe = mon(listOf("Fire"), stats, moves = listOf(tackle))
        // Only TACKLE can be used: its race is a loss; a big hit with no PP left mustn't turn it into a win.
        val big = MoveView("B", "Normal", 0, 250, vs = emptyList(), id = 34)
        val mate = mon(listOf("Normal"), listOf(100, 100, 80, 100, 100), hp = 40, moves = listOf(tackle))
        val r = switchRank(mate, fireFoe)!!
        assertEquals(r, switchRank(mate.copy(moves = listOf(tackle, big)), fireFoe))
        // Nothing usable at all: no rank.
        assertNull(switchRank(mate.copy(moves = listOf(big)), fireFoe))
    }
}
