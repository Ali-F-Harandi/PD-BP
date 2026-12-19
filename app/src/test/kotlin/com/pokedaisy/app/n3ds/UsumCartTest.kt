package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.isSm
import com.pokedaisy.app.companion.data.isUsum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Ultra Sun / Ultra Moon read through the 3DS readers with their own [N3dsLayout.USUM] (docs/3DS_GAMES_PLAN.md "Ultra
 * Sun / Ultra Moon"): names, moves, types, zones, wild Pokemon, icons, the Town Map and the code's tables from the
 * player's own carts (`3ds/` beside the GBA folder: the US and the Europe carts), checked against the games' known facts.
 * Skipped without the carts.
 */
class UsumCartTest {
    private val dir = File(File(RETAIL_ROM_DIR).parentFile, "3ds")
    private val us = File(dir, "Pokemon Ultra Sun (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds")
    private val um = File(dir, "Pokemon Ultra Moon (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds")
    private val usEu = File(dir, "Pokemon Ultra Sun (Europe) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds")
    private val umEu = File(dir, "Pokemon Ultra Moon (Europe) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds")

    @Test fun cartsAreKnown() {
        assertEquals(GameKind.POKEMON_ULTRA_SUN, N3dsCart.kindOf(N3dsCart.POKEMON_ULTRA_SUN))
        assertEquals(GameKind.POKEMON_ULTRA_MOON, N3dsCart.kindOf(N3dsCart.POKEMON_ULTRA_MOON))
        assertTrue(GameKind.POKEMON_ULTRA_SUN.isSm && GameKind.POKEMON_ULTRA_MOON.isUsum && !GameKind.POKEMON_SUN.isUsum)
        assertEquals(N3dsLayout.USUM, N3dsLayout.forTitle(N3dsCart.POKEMON_ULTRA_MOON))
        assertEquals(Gen6Reader.POKEMON_USUM, Gen6Reader.configFor(N3dsCart.POKEMON_ULTRA_SUN))
        for ((cart, id) in listOf(us to N3dsCart.POKEMON_ULTRA_SUN, um to N3dsCart.POKEMON_ULTRA_MOON, usEu to N3dsCart.POKEMON_ULTRA_SUN, umEu to N3dsCart.POKEMON_ULTRA_MOON)) {
            if (!cart.isFile) continue
            assertEquals(cart.name, id, N3dsCart.header(cart)!!.titleId)
            assertTrue(cart.name, N3dsCart.supported(cart))
        }
    }

    @Test fun ultraSunReadsItsCart() {
        assumeTrue(us.isFile)
        val l = N3dsLayout.USUM
        val t = Gen6Text.load(us, 2, l)!!
        assertEquals("Bulbasaur", t.species[1])
        assertEquals("Rowlet", t.species[722])
        assertEquals("Necrozma", t.species[800])
        assertEquals("Blacephalon", t.species[806])
        assertEquals("Zeraora", t.species[807])
        assertEquals("Pound", t.moves[1])
        assertEquals("Potion", t.items[17])
        assertEquals("Seed Pokémon", t.categories[1])
        assertTrue(t.moves.size >= 729)
        val moves = Gen6Moves.load(us, l)!!
        assertEquals(40, moves[33].power)        // Tackle, Gen 7's
        val personal = Gen6Personal.load(us, l)!!
        assertEquals(listOf(11, 2), personal[722].toList()) // Rowlet GRASS / FLYING
        assertEquals(listOf(9, 7), personal[806].toList())  // Blacephalon FIRE / GHOST
        val zones = Gen6Zones.load(us, l)!!
        assertEquals("Route 1", Gen6Zones.placeName(zones, t, 0))
        // The player's save stood on Poni's stairs (zone 280).
        println("USUM zone 280: " + Gen6Zones.placeName(zones, t, 280))
        val wild = Gen6Wild.load(us, l) ?: throw AssertionError("no wild", Gen6Wild.lastError)
        fun species(z: Int, method: String) = wild[z].firstOrNull { it.method == method }?.slots?.map { it.species }?.toSet().orEmpty()
        // The Ultra games number their zones their own way: Route 1's grass is zone 3 (Sun / Moon's 1), with Ultra Sun's
        // Grubbin, Yungoos and Pikipek by day and Alolan Rattata at night; Route 3 is zone 6, Kala'e Bay 8.
        assertEquals("Route 1", Gen6Zones.placeName(zones, t, 3))
        val route1 = species(3, "GRASS / CAVE")
        assertTrue(route1.containsAll(setOf(736, 734, 731)))
        assertTrue(wild[3].first { it.method == "AT NIGHT" }.slots.any { it.species == 19 && it.form == 1 })
        assertEquals("Kala’e Bay", Gen6Zones.placeName(zones, t, 8))
        assertTrue(371 in species(8, "GRASS / CAVE"))       // Bagon
        assertTrue(species(9, "SURFING").containsAll(setOf(72, 278))) // Melemele Sea: Tentacool, Wingull
        assertEquals(1, l.iconIndex(1, 0, false))
        val icons = RomFs(us).use { it.read(l.iconPath) }!!.let { Gen6Text.garcFiles(it) }
        assertEquals(1154, icons.size)
        val zeraora = l.iconIndex(807, 0, false)!!
        assertTrue(zeraora < icons.size && Gen6Icons.decode7(icons[zeraora])!!.argb.count { it != 0 } > 150)
        // The Pokédex's text: Ultra Sun's, then Ultra Moon's, a line a species.
        assertTrue(t.dexText(25, false).isNotBlank())
        assertTrue(t.dexText(25, true).isNotBlank() && t.dexText(25, true) != t.dexText(25, false))
    }

    @Test fun ultraSunsTownMap() {
        assumeTrue(us.isFile)
        val pictures = SmTownMap.readPictures(us)
        assertEquals(setOf(1, 2, 3, 4), pictures.keys)
        assertTrue(pictures.values.all { it.width == 256 && it.height == 256 })
        val zones = SmTownMap.zones(us)!!
        assertTrue(zones.island.size > 280)
        File("build/n3ds-usum-poni.png").writeBytes(pictures.getValue(4).png())
    }

    @Test fun ultraSunsCode() {
        assumeTrue(us.isFile)
        val l = N3dsLayout.USUM
        val text = Gen6Text.load(us, 2, l)!!
        val t = Gen6Code.load(us, l, text.items.size, Gen6Icons.itemIconCount(us, l))!!
        assertEquals(100, t.machines.size)
        assertEquals("Work Up", text.moves[t.machines[0]])
        val icons = t.itemIcons!!
        assertEquals(text.items.size, icons.size)
    }

    @Test fun ultraMoonHasItsOwnWildPokemonAndText() {
        assumeTrue(us.isFile && um.isFile)
        val l = N3dsLayout.USUM
        assertEquals(Gen6Text.load(us, 2, l)!!.species, Gen6Text.load(um, 2, l)!!.species)
        val s = Gen6Wild.load(us, l)!!
        val m = Gen6Wild.load(um, l)!!
        assertEquals(s.size, m.size)
    }

    @Test fun europeCartsReadAsTheUsOnes() {
        assumeTrue(us.isFile && usEu.isFile)
        val l = N3dsLayout.USUM
        assertEquals(Gen6Text.load(us, 2, l)!!.species, Gen6Text.load(usEu, 2, l)!!.species)
        assertNotNull(Gen6Code.load(usEu, l, Gen6Text.load(usEu, 2, l)!!.items.size, Gen6Icons.itemIconCount(usEu, l)))
        // The same code: the reader's addresses hold for both.
        assertTrue(RomFs(us).use { a -> RomFs(usEu).use { b -> a.read("a/0/1/7")!!.contentEquals(b.read("a/0/1/7")!!) } })
    }
}
