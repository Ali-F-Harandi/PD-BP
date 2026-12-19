package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The sampler on an expansion hack it has never seen ([ExpansionAuto]): Wishes of Tomorrow with one byte of its padding
 * changed, so no hash knows it, over the real game's RAM. It must open as a game (not NOT SUPPORTED) and show what the
 * real Wishes shows: the same Pokémon, moves, items and place, by the names in the ROM.
 */
class ExpansionAutoSamplerTest {
    private fun sample(bytes: ByteArray, fixture: String, times: Int = 3): SnapshotView {
        val bus = RomFileReader(bytes).withRam(FixtureMemoryReader.load(fixture))
        val before = EmulatorCore.current
        val saved = activeGame
        EmulatorCore.current = object : EmulatorCore {
            override fun readBytes(addr: Long, len: Int) = bus.readCoreMemory(addr, len)
            override fun readInto(addr: Long, dst: ByteArray): Boolean { bus.readCoreMemory(addr, dst.size).copyInto(dst); return true }
            override fun romCode() = String(bytes, 0xAC, 4, Charsets.US_ASCII)
            override fun romSize() = bytes.size.toLong()
            override fun platform() = EmulatorCore.PLATFORM_GBA
            override fun romRead(off: Long, len: Int): ByteArray? = null
        }
        try {
            val sampler = TelemetrySampler()
            var s = sampler.sample(bus)
            repeat(times - 1) { s = sampler.sample(bus) }
            return s
        } finally {
            EmulatorCore.current = before
            activeGame = saved
            resetNativeBagCache()
        }
    }

    private fun unknown(bytes: ByteArray): ByteArray = bytes.copyOf().also { b ->
        // A byte of the end's padding (0xFF), far from anything the game reads.
        val at = b.size - 0x40
        assertEquals(0xFF.toByte(), b[at])
        b[at] = 0x00
    }

    @Test fun anUnknownExpansionHackOpensWithItsOwnNames() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Wishes of Tomorrow (v1.2.6).gba")
        assumeTrue("Wishes of Tomorrow isn't here", f.isFile)
        val bytes = f.readBytes()
        val known = sample(bytes, "wishes")
        assertEquals(GameKind.WISHES, known.game)

        val s = sample(unknown(bytes), "wishes")
        assertFalse("still NOT SUPPORTED: ${s.error}", s.unsupported)
        assertEquals(GameKind.EXPANSION, s.game)
        assertNull(s.bestEffort)
        assertTrue(s.party.isNotEmpty())
        fun key(n: String) = n.lowercase().filter { it.isLetterOrDigit() }
        assertEquals(known.party.map { listOf(it.species, it.level, it.hp, it.maxHp, it.isEgg) }, s.party.map { listOf(it.species, it.level, it.hp, it.maxHp, it.isEgg) })
        assertEquals(known.party.filter { !it.isEgg }.map { key(it.name) }, s.party.filter { !it.isEgg }.map { key(it.name) })
        assertEquals(known.party.map { m -> m.moves.map { key(it.name) } }, s.party.map { m -> m.moves.map { key(it.name) } })
        assertEquals(known.party.map { it.types.map(::key) }, s.party.map { it.types.map(::key) })
        assertEquals(known.items.map { it.itemId to it.quantity }.sortedBy { it.first }, s.items.map { it.itemId to it.quantity }.sortedBy { it.first })
        assertEquals(known.items.sortedBy { it.itemId }.map { key(it.name) }, s.items.sortedBy { it.itemId }.map { key(it.name) })
        assertEquals(key(known.location.mapSecName), key(s.location.mapSecName))
        // Sprites come from the ROM's own tables.
        assertTrue(s.party.all { it.iconAsset != null } == known.party.all { it.iconAsset != null })
    }

    /**
     * A game nothing mapped, against its own party screen: Homestead v1.0.1 (expansion 1.16.3; mapped since, so a byte of its
     * padding changed as for Wishes above), a new game played headless
     * with three Pokémon put into its party (the `homestead_party` fixture's README). The game's party screen lists
     * Cyndaquil Lv12, Pikachu Lv10, Charizard Lv36 and Buneary Lv7; so must the companion, by the ROM's names.
     */
    @Test fun aGameNothingMappedReadsAsItsOwnPartyScreenShows() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Homestead (v1.0.1).gba")
        assumeTrue("Homestead isn't here", f.isFile)
        val s = sample(unknown(f.readBytes()), "homestead_party")
        assertFalse(s.unsupported)
        assertEquals(GameKind.EXPANSION, s.game)
        assertEquals(listOf("Cyndaquil" to 12, "Pikachu" to 10, "Charizard" to 36, "Buneary" to 7), s.party.map { it.name to it.level })
        assertEquals(listOf(listOf("Fire"), listOf("Electric"), listOf("Fire", "Flying"), listOf("Normal")), s.party.map { it.types })
        assertTrue(s.party.all { it.hp in 1..it.maxHp && it.moves.isNotEmpty() && it.moves.all { m -> m.name.isNotBlank() } })
        // Its bag screen's Treats pocket: these four at x3 first (headless shots of each), eight items in all with the candy.
        val bag = s.items.associate { it.name to it.quantity }
        for (berry in listOf("Cheri Berry", "Chesto Berry", "Pecha Berry", "Rawst Berry")) assertEquals(berry, 3, bag[berry])
        assertEquals(3000L, s.money)
        assertEquals("The Daycare", s.location.mapSecName)
    }

    /** In a battle the foe is read too, with the battle record's size settled from the game. */
    @Test fun itsBattleShowsBothSides() {
        val f = File(RETAIL_ROM_DIR + "Pokemon Wishes of Tomorrow (v1.2.6).gba")
        assumeTrue("Wishes of Tomorrow isn't here", f.isFile)
        val bytes = f.readBytes()
        val known = sample(bytes, "wishes_battle")
        val s = sample(unknown(bytes), "wishes_battle")
        assertTrue(known.inBattle && s.inBattle)
        assertEquals(known.battlePlayer.map { listOf(it.species, it.level, it.hp, it.maxHp) }, s.battlePlayer.map { listOf(it.species, it.level, it.hp, it.maxHp) })
        assertEquals(known.battleOpponent.map { listOf(it.species, it.level, it.hp, it.maxHp) }, s.battleOpponent.map { listOf(it.species, it.level, it.hp, it.maxHp) })
        assertTrue(s.battleOpponent.isNotEmpty())
    }
}
