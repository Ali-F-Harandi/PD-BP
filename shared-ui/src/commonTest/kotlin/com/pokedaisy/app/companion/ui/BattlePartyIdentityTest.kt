package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.data.MonView
import kotlin.test.*

class BattlePartyIdentityTest {
    private val first = MonView(64, "Kadabra", 36, 81, 81, "", listOf("Psychic"), null, personality = 11)
    private val second = first.copy(personality = 12, nickname = "SECOND")

    @Test fun matchingSpeciesLevelAndHpDoesNotMakeAnotherPokemonAlreadyOut() {
        assertTrue(isOut(first, listOf(first)))
        assertFalse(isOut(second, listOf(first)))
        assertTrue(canSendIn(second, listOf(first)))
        assertFalse(canSendIn(first, listOf(first)))
    }

    @Test fun battleChangesToSpeciesLevelAndHpDoNotChangeKnownIdentity() {
        assertTrue(isOut(first, listOf(first.copy(species = 132, level = 37, maxHp = 85))))
        assertFalse(isOut(second, listOf(first.copy(hp = 1))))
    }

    @Test fun unidentifiedReadersKeepTheExistingCompatibilityFallback() {
        assertTrue(isOut(first.copy(personality = 0), listOf(first)))
        assertTrue(isOut(first, listOf(first.copy(personality = 0))))
        assertFalse(isOut(first, listOf(first.copy(personality = 0, species = 25))))
    }

    /** A personality of 0 is an unread Pokémon on the GBA, but a real one on a DS / 3DS game (made outside it), sent in by its
     * place in the party. */
    @Test fun aPersonalityOfZeroIsSentInByItsPlace() {
        val game = com.pokedaisy.app.companion.data.activeGame
        try {
            val latios = first.copy(species = 380, personality = 0)
            val suicune = first.copy(species = 245, personality = 0)
            com.pokedaisy.app.companion.data.activeGame = com.pokedaisy.app.companion.data.GameKind.FIRERED
            assertFalse(canSendIn(suicune, listOf(latios)))
            com.pokedaisy.app.companion.data.activeGame = com.pokedaisy.app.companion.data.GameKind.BLACK
            assertTrue(canSendIn(suicune, listOf(latios)))
            assertFalse(canSendIn(latios, listOf(latios)))
            var asked: Pair<Long, Int>? = null
            val input = object : com.pokedaisy.app.companion.BattleInput {
                override val busy = false
                override fun selectAction(actionIndex: Int) {}
                override fun selectMove(moveIndex: Int) {}
                override fun back() {}
                override fun switchTo(personality: Long, slot: Int) { asked = personality to slot }
            }
            input.sendIn(suicune, listOf(latios, first, suicune))
            assertEquals(0L to 2, asked)
        } finally { com.pokedaisy.app.companion.data.activeGame = game }
    }

    /** An edited Moon save with one encryption constant on three of its six (RP6, 2026-12-15): all three read as out. */
    @Test fun aSharedIdentityOnA3dsGameDoesNotMarkTheOthersOut() {
        val game = com.pokedaisy.app.companion.data.activeGame
        try {
            com.pokedaisy.app.companion.data.activeGame = com.pokedaisy.app.companion.data.GameKind.POKEMON_SUN
            val twin = first.copy(species = 724)
            assertTrue(isOut(first, listOf(first)))
            assertFalse(isOut(twin, listOf(first)))
            assertTrue(canSendIn(twin, listOf(first)))
        } finally { com.pokedaisy.app.companion.data.activeGame = game }
    }

    @Test fun doublesExcludeBothActiveIdentitiesButNotALookalikeBenchMember() {
        val third = first.copy(personality = 13)
        assertFalse(canSendIn(first, listOf(first, second)))
        assertFalse(canSendIn(second, listOf(first, second)))
        assertTrue(canSendIn(third, listOf(first, second)))
        assertFalse(canSendIn(third.copy(hp = 0), listOf(first, second)))
        assertFalse(canSendIn(third.copy(isEgg = true), listOf(first, second)))
    }
}
