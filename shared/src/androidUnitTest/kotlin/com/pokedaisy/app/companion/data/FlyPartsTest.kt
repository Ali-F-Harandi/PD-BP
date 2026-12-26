package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * FLY's two-part towns ([flyParts]) read from the retail carts (the player's ROMs, skipped without them): Ever Grande City's
 * POKéMON LEAGUE, its flag and its heal location, in Emerald, Ruby and Sapphire; none in FireRed, whose League is a town
 * of its own.
 */
class FlyPartsTest {
    private fun reader(name: String): ((Long, Int) -> ByteArray)? {
        val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile }?.readBytes() ?: return null
        return { a, n ->
            val o = (a - 0x08000000L).toInt()
            ByteArray(n) { rom.getOrElse(o + it) { 0 } }
        }
    }

    private fun check(rom: String, fly: FlyFns, flag: Int) {
        val read = reader(rom)
        assumeTrue(read != null)
        val parts = flyParts(fly, read!!)
        assertEquals(1, parts.size)
        val league = parts.single()
        assertEquals(EVER_GRANDE, league.mapsec)
        assertEquals(flyPartId(EVER_GRANDE, 0), league.id)
        assertEquals(EVER_GRANDE, flyMapsecOf(league.id))
        assertEquals(flag, league.flag)
        assertEquals(HEAL_LOCATION_EVER_GRANDE_CITY_POKEMON_LEAGUE, league.heal)
        assertEquals("POKéMON LEAGUE", league.name)
    }

    @Test fun emeraldsLeague() = check("Pokemon - Emerald Version (USA, Europe).gba", FLY_EMERALD, 0x8B4)
    @Test fun rubysLeague() = check("Pokemon - Ruby Version (USA, Europe) (Rev 1).gba", FLY_RUBY, 0x854)
    @Test fun sapphiresLeague() = check("Pokemon - Sapphire Version (USA, Europe) (Rev 1).gba", FLY_SAPPHIRE, 0x854)

    /** The scenic FLY lands at the League's own spot, on Ever Grande's map but not at the city's POKéMON CENTER. */
    @Test fun emeraldsScenicFlyLandsAtTheLeague() {
        val read = reader("Pokemon - Emerald Version (USA, Europe).gba")
        assumeTrue(read != null)
        val city = ScenicFly.destination(FLY_EMERALD, FLIGHT_EMERALD, EVER_GRANDE, read!!)!!
        val league = ScenicFly.destination(FLY_EMERALD, FLIGHT_EMERALD, flyPartId(EVER_GRANDE, 0), read)!!
        assertEquals(city.first, league.first)
        assertNotEquals(city.second to city.third, league.second to league.third)
    }

    @Test fun fireRedHasNone() {
        val read = reader("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba")
        assumeTrue(read != null)
        assertEquals(emptyList<FlyPart>(), flyParts(FLY_FIRERED_REV1, read!!))
    }

    @Test fun aPlainSectionIsItself() = assertEquals(EVER_GRANDE, flyMapsecOf(EVER_GRANDE))

    private companion object {
        const val EVER_GRANDE = 15
        const val HEAL_LOCATION_EVER_GRANDE_CITY_POKEMON_LEAGUE = 20
    }
}
