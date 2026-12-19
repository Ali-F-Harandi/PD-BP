package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.FixtureMemoryReader
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.NATIVE_JOURNEY
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.emeraldHack
import com.pokedaisy.app.companion.data.itemName
import com.pokedaisy.app.companion.data.lookupMove
import com.pokedaisy.app.companion.data.readNativeTelemetry
import com.pokedaisy.app.companion.data.resetNativeBagCache
import com.pokedaisy.app.companion.data.speciesName
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The official Journey kit (kits/official/journey/kit.toml), for 1.7.0 and 1.7.1: Journey's own addresses run as Generation 3
 * Evolved, whose names the app has built in. On the `journey` fixture (a new game: BULBASAUR Lv5, HOPPIP Lv3, 9 Poke
 * Balls, an Exp. Share and five curries) the party, moves and money read right; the curries are Journey's own items,
 * which Generation 3 Evolved's names don't know.
 */
class JourneyKitTest {
    private val kitFile = listOf(File("../kits/official/journey/kit.toml"), File("kits/official/journey/kit.toml")).first { it.isFile }
    private val previousGame = activeGame

    @After fun tearDown() {
        activeGame = previousGame
        emeraldHack = null
    }

    @Test
    fun theKitMatchesTheBuild() {
        val kit = GameKits.read(kitFile.readText(), official = true)
        GameKitRegistry.enabled = true
        GameKitRegistry.kits = listOf(kit)
        try {
            val m = GameKitRegistry.forRom("ad473f849b952efe224a8b968e523b49a8afad65", null, 33554432, "BPRE")
            assertEquals("v1-0-3", m?.buildName)
            assertEquals(GameKind.GEN3_EVOLVED, m?.kind)
            assertEquals(null, m?.names)
            assertEquals("v1-0-3", GameKitRegistry.forRom(null, "7c93b454", 33554432, "BPRE")?.buildName)
        } finally {
            GameKitRegistry.enabled = false
            GameKitRegistry.kits = emptyList()
        }
    }

    /** Every address the kit sets is the built-in config's: the kit is NATIVE_JOURNEY for a release without it. */
    @Test
    fun theKitsConfigIsTheBuiltInOnes() {
        val c = GameKits.read(kitFile.readText(), official = true).matchable().first().config!!
        // movesInfo* came after 1.7.0 (a 1.7.0 kit can't set them); everything the 1.7.0 reader takes is equal.
        // handleInputChooseTarget was read after the kit's version 1 was signed, so the kit has its base's; so are
        // fieldItems (Generation 3 Evolved's PC / FLY, checked by their code's CRCs, which Journey's ROM doesn't have).
        assertEquals(
            NATIVE_JOURNEY.copy(movesInfoBase = c.movesInfoBase, movesInfoStride = c.movesInfoStride,
                handleInputChooseTarget = c.handleInputChooseTarget, fieldItems = c.fieldItems),
            c,
        )
    }

    @Test
    fun theSaveReadsThroughTheKit() {
        val ram = runCatching { FixtureMemoryReader.load("journey") }.getOrNull()
        assumeTrue("journey fixture not found", ram != null)
        val kit = GameKits.read(kitFile.readText(), official = true).matchable().first()
        activeGame = GameKind.GEN3_EVOLVED
        resetNativeBagCache()
        val t = readNativeTelemetry(ram!!, kit.config!!)
        assertEquals(listOf("Bulbasaur" to 5, "Hoppip" to 3), t.party.map { speciesName(it.species) to it.level })
        assertEquals(listOf("Tackle", "Growl"), t.party[0].moves.filter { it != 0 }.map { lookupMove(it).name })
        assertEquals(5000L, t.money)
        val bag = t.items.associate { it.itemId to it.quantity }
        assertEquals(9, bag[1])
        assertEquals("Poké Ball", itemName(1))
        assertEquals("Exp. Share", itemName(461))
    }
}
