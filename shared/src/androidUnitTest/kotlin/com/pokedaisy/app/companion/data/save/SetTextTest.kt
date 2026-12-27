package com.pokedaisy.app.companion.data.save

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** A Pokémon as text and a set pasted on one: read as the sites write it, and only what the game allows put in. */
class SetTextTest {
    private val charizard = MonRef.Party(0)   // Level 50, in a FireRed or Emerald save

    private fun editor(format: Gen3SaveFormat = Gen3SaveFormat.EMERALD): Gen3SaveEditor {
        val (sb2, sb1, storage) = SyntheticSave.blocks(format)
        val bytes = SyntheticSave.file(format, SyntheticSave.Slot(3, 1, sb2, sb1, storage), null)
        return Gen3SaveEditor((Gen3SaveFile.parse(bytes, format) as Gen3SaveFile.Parsed.Ok).save)
    }

    private fun reread(e: Gen3SaveEditor) = Gen3SaveData((Gen3SaveFile.parse(e.build(), e.file.format) as Gen3SaveFile.Parsed.Ok).save)

    private fun paste(e: MonSaveEditor, at: MonRef, text: String): SetPlan {
        val before = e.snapshot().parts.map { it.copyOf() }
        val plan = SetPaste.plan(e, at, text)
        e.snapshot().parts.forEachIndexed { i, b -> assertArrayEquals("planning changes nothing", before[i], b) }
        SetPaste.apply(e, at, plan.set)
        return plan
    }

    @Test
    fun aSetIsReadAsTheSitesWriteIt() {
        val team = """
            === [gen3ou] A team ===

            Smoky (Charizard) (M) @ Leftovers
            Ability: Blaze
            Level: 88
            Shiny: Yes
            Happiness: 0
            EVs: 252 SpA / 4 SpD / 252 Spe
            Timid Nature
            IVs: 0 Atk / 30 Def
            - Flamethrower
            - Hidden Power [Grass]
            - Dragon Claw / Earthquake
            - Will-O-Wisp

            Nidoran-F
            - Bite
        """.trimIndent()
        val sets = SetText.parse(team.replace("\n", "\r\n"))
        assertEquals(2, sets.size)
        val s = sets[0]
        assertEquals(listOf("Charizard", "Smoky", "Leftovers", "Blaze", "Timid"), listOf(s.species, s.nickname, s.item, s.ability, s.nature))
        assertEquals(Gen3Gender.MALE, s.gender)
        assertEquals(88, s.level); assertEquals(true, s.shiny); assertEquals(0, s.friendship)
        assertEquals(listOf(0, 0, 0, 252, 252, 4), s.evs!!.toList())
        assertEquals(listOf(31, 0, 30, 31, 31, 31), s.ivs!!.toList())
        assertEquals(listOf("Flamethrower", "Hidden Power [Grass]", "Dragon Claw", "Will-O-Wisp"), s.moves)
        assertEquals("Nidoran-F", sets[1].species)
        assertNull(sets[1].level); assertNull(sets[1].evs); assertNull(sets[1].gender)
        assertTrue(SetText.parse("").isEmpty())
        assertTrue(SetText.parse("hello there").isEmpty())
        assertTrue(SetText.parse("Charizard @ Leftovers\nEVs: lots").isEmpty())
        assertTrue(SetText.parse("x".repeat(SetText.MAX_CHARS + 1)).isEmpty())
    }

    @Test
    fun whatIsCopiedPastesBackWithoutAChange() {
        for (f in listOf(Gen3SaveFormat.EMERALD, Gen3SaveFormat.FIRERED_LEAFGREEN, Gen3SaveFormat.RUBY_SAPPHIRE)) {
            val e = editor(f)
            for (at in listOf(charizard, MonRef.Pc(BoxSlot(0, 0)))) {
                val mon = e.monAt(at)!!
                val plan = SetPaste.plan(e, at, SetText.write(mon, e.data.mon(at)!!.second))
                assertEquals("${f.label} ${plan.refused.map { it.label + it.text }}", 0, plan.refused.size)
                assertEquals("${f.label} ${plan.changes.map { it.label + it.text }}", 0, plan.changes.size)
            }
        }
    }

    @Test
    fun aSetTheGameAllowsGoesInWhole() {
        val e = editor()
        val plan = paste(
            e, charizard, "Charizard (F) @ Leftovers\nAbility: Blaze\nLevel: 60\nShiny: Yes\nHappiness: 255\nEVs: 252 SpA / 4 SpD / 252 Spe\nTimid Nature\n" +
                "IVs: 0 Atk\n- Flamethrower\n- Dragon Claw\n- Earthquake\n- Fly",
        )
        assertEquals(plan.refused.map { it.label + " " + it.text }.toString(), 0, plan.refused.size)
        val m = reread(e).mon(charizard)!!
        assertEquals(60, m.second)
        assertTrue(m.first.isShiny); assertEquals(Gen3Gender.FEMALE, m.first.gender)
        assertEquals(10, m.first.nature)
        assertEquals(listOf(0, 0, 0, 252, 252, 4), m.first.evs.toList())
        assertEquals(listOf(31, 0, 31, 31, 31, 31), m.first.ivs.toList())
        assertEquals(255, m.first.friendship)
        assertEquals(200, m.first.heldItem)
        assertEquals(listOf(53, 337, 89, 19), m.first.moves.toList())
        assertEquals(15, m.first.pp[0])
    }

    @Test
    fun whatTheGameWouldNotAllowStaysOutAndSaysWhy() {
        val e = editor()
        val before = e.monAt(charizard)!!
        val plan = paste(
            e, charizard, "Charizard @ Choice Scarf\nAbility: Solar Power\nLevel: 10\nHappiness: 300\nEVs: 252 HP / 252 Atk / 252 Spe\nBrave-ish Nature\n" +
                "IVs: 32 HP\n- Surf\n- Roost\n- Flamethrower",
        )
        assertEquals(setOf("LEVEL", "IVs", "NATURE", "ABILITY", "EVs", "FRIENDSHIP", "ITEM", "MOVES"), plan.refused.map { it.label }.toSet())
        assertEquals(listOf("MOVES"), plan.changes.map { it.label })
        val m = e.monAt(charizard)!!
        assertEquals(before.exp, m.exp); assertEquals(before.ivs.toList(), m.ivs.toList()); assertEquals(before.evs.toList(), m.evs.toList())
        assertEquals(before.personality, m.personality); assertEquals(before.heldItem, m.heldItem); assertEquals(before.friendship, m.friendship)
        assertTrue(53 in m.moves); assertFalse(57 in m.moves)
        // A place the set couldn't fill keeps a move it knew.
        assertEquals(before.moves.count { it != 0 }.coerceAtLeast(3).coerceAtMost(before.moves.count { it != 0 } + 1), m.moves.count { it != 0 })
    }

    @Test
    fun aSetForAnotherPokemonIsTurnedAway() {
        val e = editor()
        fun says(text: String): String = try { SetPaste.plan(e, charizard, text); fail("taken").toString() } catch (x: SaveEditRefused) { x.message!! }
        assertEquals("That set is for Blastoise. Open that Pokémon to paste it", says("Blastoise @ Leftovers\n- Surf"))
        assertEquals("None of those sets is for this Pokémon", says("Blastoise @ Leftovers\n\nVenusaur @ Leftovers"))
        assertEquals("There's no Pokémon set in what you copied", says("https://example.com"))
        // In a team, the one that is this Pokémon's; a form's name after it is no other species.
        assertEquals("Charizard", SetPaste.plan(e, charizard, "Blastoise @ Leftovers\n\nCharizard @ Leftovers").set.species)
        assertEquals(listOf("Its form stays as it is"), SetPaste.plan(e, charizard, "Charizard-Mega-X @ Leftovers").notes)
    }

    @Test
    fun namesThatChangedSinceTheOldGamesAreFound() {
        val g = Gen3Rules.RETAIL
        assertEquals(185, SetNames.findMove(g, "Feint Attack")); assertEquals(185, SetNames.findMove(g, "Faint Attack"))
        assertEquals(136, SetNames.findMove(g, "High Jump Kick")); assertEquals(265, SetNames.findMove(g, "Smelling Salts"))
        assertEquals(9, SetNames.findMove(g, "Thunder Punch")); assertEquals("High Jump Kick", SetNames.move(g, 136))
        assertEquals("Lightning Rod", SetNames.ability(g, 31)); assertEquals("Air Lock", SetNames.ability(g, 77))
        assertEquals("Nidoran-F", SetNames.species(g, 29)); assertTrue(SetNames.isSpecies(g, 29, "Nidoran-F")); assertFalse(SetNames.isSpecies(g, 29, "Nidoran-M"))
        assertTrue(SetNames.isSpecies(g, 83, "Farfetch’d"))
    }

    @Test
    fun theCheckTellsWhatTheGameNeverMakesFromWhatItCant() {
        val e = editor()
        fun state(find: String) = MonCheck.check(e, charizard)!!.findings.firstOrNull { find in it.text }?.state
        assertEquals(MonCheck.State.OK, state("IVs and EVs"))
        assertTrue(MonCheck.check(e, charizard)!!.notCovered.any { "Where and how it was met" in it })
        val m = e.monAt(charizard)!! as Gen3BoxMon
        fun check(record: ByteArray, level: Int = 50) = MonCheck.check(Gen3BoxMon.read(record, 0, m.rules), level, setOf(53))
        // More EVs than battles give, PP over its limit, a move twice, a move of no game.
        assertEquals(MonCheck.State.WRONG, check(m.withChanges(evs = IntArray(6) { 200 })).worst)
        assertEquals(MonCheck.State.WRONG, check(m.withChanges(moves = intArrayOf(53, 0, 0, 0), pp = intArrayOf(63, 0, 0, 0), ppBonuses = 0)).worst)
        assertEquals(MonCheck.State.WRONG, check(m.withChanges(moves = intArrayOf(53, 53, 0, 0), pp = intArrayOf(1, 1, 0, 0), ppBonuses = 0)).worst)
        assertTrue(check(m.withChanges(moves = intArrayOf(400, 0, 0, 0), pp = intArrayOf(1, 0, 0, 0), ppBonuses = 0)).findings.any { it.state == MonCheck.State.WRONG })
        // A move it doesn't learn here may be an egg move: no more than odd.
        val egg = check(m.withChanges(moves = intArrayOf(53, 57, 0, 0), pp = intArrayOf(15, 15, 0, 0), ppBonuses = 0))
        assertTrue(egg.findings.any { it.state == MonCheck.State.ODD && "Surf" in it.text })
        assertTrue(egg.findings.none { it.state == MonCheck.State.WRONG })
        // With its egg moves known, one of them is fine and says why; another stays odd.
        val two = m.withChanges(moves = intArrayOf(53, 57, 14, 0), pp = intArrayOf(15, 15, 1, 0), ppBonuses = 0)
        val known = MonCheck.check(Gen3BoxMon.read(two, 0, m.rules), 50, setOf(53), setOf(14)).findings
        assertEquals(MonCheck.State.OK, known.first { "egg move" in it.text }.state)
        assertEquals(1, known.count { it.state == MonCheck.State.ODD && "Surf" in it.text })
        // CHARIZARD's are its family's: CHARMANDER's BELLY DRUM.
        assertTrue(187 in e.eggMoves(charizard)!!)
    }

    @Test
    fun theRandomNumbersOfOneRollAreKnown() {
        // The games' own order: the personality's lower and upper half, then the IVs' two words.
        var s = 0x1234_5678
        fun roll(): Int { s = MonCheck.next(s); return s ushr 16 }
        val low = roll(); val high = roll(); val a = roll() and 0x7FFF; val b = roll() and 0x7FFF; val c = roll() and 0x7FFF
        assertTrue(MonCheck.rolled(low, high, a, b))
        assertTrue(MonCheck.rolled(low, high, b, c))
        assertTrue(MonCheck.rolled(low, high, a, c))
        assertTrue(MonCheck.rolled(high, low, a, b))
        assertFalse(MonCheck.rolled(low, high, a xor 1, b))
        assertFalse(MonCheck.rolled(low, high xor 1, a, b))
    }

    @Test
    fun aShinyTheDsGamesGiveIsNotCalledOdd() {
        // They build its personality bit by bit, so its IVs are no neighbours of it: that says nothing. The same on one that isn't shiny does.
        fun one(pid: Long) = MonCheck.personality(Gen4BoxMon.read(SyntheticGen4.mon(pid, 25, 1000, origin = 7, met = 30), 0, SyntheticGen4.demoGame()))
        val otId = 0x0BAD_3039L
        val shiny = ((otId shr 16) xor (otId and 0xFFFF)) shl 16
        assertEquals(null, one(shiny))
        assertEquals(false, one(shiny xor 0x1234_0000))
    }
}
