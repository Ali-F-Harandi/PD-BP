package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Heart and Soul's GUIDE: the expansion trainer / wild layouts read from the
 * release ROM (skipped when it isn't on this machine), checked against its
 * source (trainers.party, wild_encounters.json), NEXT BOSS from the real
 * save, and the WHERE IS page generated from its area data.
 */
class HeartAndSoulGuideTest {
    private val t = GUIDE_TABLES_HEART_AND_SOUL
    private val ROM = "Pokemon Heart and Soul (v2.0.6).gba"

    private fun rom(): RomFileReader? = RomFileReader.load(RETAIL_ROM_DIR + ROM)?.also {
        activeGame = GameKind.HEART_AND_SOUL
        PokedexSource.reader = it
    }

    @Test fun `tables are where the config says`() {
        val rom = rom()
        assumeTrue("Heart and Soul ROM not on this machine", rom != null)
        assertTrue(guideTablesMatchRom(rom!!, t))
        assertFalse(guideTablesMatchRom(rom, GUIDE_TABLES_EMERALD))
    }

    /** TRAINER_FALKNER_1_HNS: PIDGEY Lv8 (TACKLE, SAND ATTACK, QUICK ATTACK), NOCTOWL Lv11. */
    @Test fun falkner() {
        assumeTrue(rom() != null)
        val team = GuideRomSource.party(t, 402)!!
        assertEquals(listOf(16 to 8, 164 to 11), team.map { it.species to it.level })
        assertEquals(listOf(33, 28, 98), team[0].moves)
    }

    /** gRoute29_hns_Day: PIDGEY, SENTRET, HOPPIP, RATTATA, HOOTHOOT (the day table, not the night one). */
    @Test fun route29() {
        assumeTrue(rom() != null)
        val e = GuideRomSource.encounters(t, 0, 11)!!
        assertEquals(setOf(16, 161, 187, 19, 163), e.grass.map { it.species }.toSet())
        assertEquals(16, e.grass.first().species) // PIDGEY is the most common by day
        assertEquals(100, e.grass.sumOf { it.percent })
    }

    /** HERE follows the game's clock (a Discord report: the list ignored the time of day): its night table from 19:00 to
     * 5:59, the day's otherwise (morning and evening have none of their own, so the game reads the day's). */
    @Test fun `route29 by the clock`() {
        assumeTrue(rom() != null)
        fun at(hour: Int) = SaveProgress(ByteArray(0x130), ByteArray(0x200), varBanks = listOf(SaveBank(GBA_VAR_HOUR, 0, 1) to byteArrayOf(hour.toByte(), 0)))
        for (h in listOf(19, 23, 0, 5)) assertEquals("$h:00", 3, t.wildSetOf(0, 11, at(h)))
        for (h in listOf(10, 17)) assertEquals("$h:00", 1, t.wildSetOf(0, 11, at(h)))
        assertEquals(0, t.wildSetOf(0, 11, at(7)))
        assertEquals(2, t.wildSetOf(0, 11, at(18)))
        assertEquals(1, t.wildSetOf(0, 11, null)) // no save read yet: the day's
        assertEquals(3, t.otherTimeSetOf(0, 11, at(12)))
        assertEquals(1, t.otherTimeSetOf(0, 11, at(22)))
        assertTrue(t.isNightSet(3) && !t.isNightSet(1))
        // The HUD's WILD heading for the other set: AT NIGHT by day, BY DAY after dark (it said AT NIGHT at 21:49).
        for (h in listOf(7, 12, 18)) assertTrue("$h:00", t.otherTimeIsNight(0, 11, at(h)))
        for (h in listOf(19, 22, 3)) assertFalse("$h:00", t.otherTimeIsNight(0, 11, at(h)))
        val day = GuideRomSource.encounters(t, 0, 11, 1)!!.grass.map { it.species }
        val night = GuideRomSource.encounters(t, 0, 11, 3)!!.grass.map { it.species }
        assertEquals(day, GuideRomSource.encounters(t, 0, 11, 0)!!.grass.map { it.species }) // morning reads the day's
        assertTrue("night $night vs day $day", night.isNotEmpty() && night.toSet() != day.toSet())
        assertEquals(100, GuideRomSource.encounters(t, 0, 11, 3)!!.grass.sumOf { it.percent })
        // The save's clock is read (gLocalTime.hours).
        val hour = readSaveProgress(FixtureMemoryReader.load("heart_and_soul"), NATIVE_HEART_AND_SOUL, t)!!.variable(GBA_VAR_HOUR)
        assertTrue("hour $hour", hour in 0..23)
    }

    /** Its rock smash table is HEADBUTT's too (a Discord report: bugs listed under ROCK SMASH in New Bark Town): most
     * maps' hold the trees' Pokemon (Route 29: PINECO, EXEGGCUTE, SPINARAK, LEDYBA), a few the rocks'. HERE and the HUD
     * call it HEADBUTT / ROCK SMASH, and its rows still pin. */
    @Test fun `rock smash table is headbutt's too`() {
        assumeTrue(rom() != null)
        val e = GuideRomSource.encounters(t, 0, 11, 1)!!
        assertTrue(e.rockSmashHeadbutt)
        assertTrue("${e.rockSmash}", e.rockSmash.any { it.species == 204 })
        assertEquals("HEADBUTT / ROCK SMASH", e.rockSmashHeading)
        assertEquals(WildPin.Method.ROCK_SMASH, WildPin.Method.forSection(e.rockSmashHeading))
        assertEquals("ROCK SMASH", MapEncounters(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()).rockSmashHeading)
    }

    /**
     * The clock the time of day is read from is gLocalTime itself. An hour in 0..23 is no proof on its own: the word
     * this once pointed at (0x030041D6, inside gSaveBlock2Ptr at 0x030041D4) held a byte that passed that and
     * still wasn't a clock. The whole `struct Time` there has to read as a time, and the ROM's own code has to load
     * its address. Found by reading the game's clock widget headless: showing 3:36 AM, the struct held 3:36:06.
     */
    @Test fun `the time of day comes from gLocalTime`() {
        val rom = rom()
        assumeTrue("Heart and Soul ROM not on this machine", rom != null)
        val tod = t.timeOfDayWild!!
        val base = tod.hourAddr - 2                       // struct Time { s16 days; s8 hours, minutes, seconds; }
        val b = FixtureMemoryReader.load("heart_and_soul").readCoreMemory(base, 6)
        val days = (b[0].toInt() and 0xFF) or ((b[1].toInt() and 0xFF) shl 8)
        val (h, m, sec) = Triple(b[2].toInt() and 0xFF, b[3].toInt() and 0xFF, b[4].toInt() and 0xFF)
        assertTrue("days $days", days in 0..30000)
        assertTrue("$h:$m:$sec is no time of day", h in 0..23 && m in 0..59 && sec in 0..59)
        // The ROM loads it: 28 literal-pool sites for gLocalTime, none for the EWRAM copy the save image holds.
        val bytes = java.io.File(RETAIL_ROM_DIR + ROM).readBytes()
        val word = ByteArray(4) { ((base shr (8 * it)) and 0xFF).toByte() }
        var sites = 0
        var i = 0
        while (i + 4 <= bytes.size) {
            if (bytes[i] == word[0] && bytes[i + 1] == word[1] && bytes[i + 2] == word[2] && bytes[i + 3] == word[3]) sites++
            i += 4
        }
        assertTrue("0x${base.toString(16)} is loaded by $sites sites", sites > 0)
    }

    /**
     * Its whole wild table, not one route: 84-byte headers (the map id and four times of day, each five method
     * pointers) from [GuideTables.wildHeaders] to the terminator. Morning and evening carry none at all, which is why
     * [TimeOfDayWild.fallback] is the day's, and the night's tables are the minority.
     */
    @Test fun `every wild header reads, and only day and night are filled`() {
        assumeTrue(rom() != null)
        var headers = 0
        var day = 0
        var night = 0
        for (grp in 0..60) for (num in 0..140) {
            val sets = (0 until t.wildSets).map { GuideRomSource.encounters(t, grp, num, it) }
            if (sets.all { it == null || it.grass.isEmpty() }) continue
            headers++
            // Morning (0) and evening (2) have no tables of their own: both read the day's.
            assertEquals("$grp.$num morning", sets[1]?.grass?.map { it.species }, sets[0]?.grass?.map { it.species })
            assertEquals("$grp.$num evening", sets[1]?.grass?.map { it.species }, sets[2]?.grass?.map { it.species })
            sets[1]?.grass?.let { if (it.isNotEmpty()) day++ }
            if (sets[3]?.grass?.map { g -> g.species }?.toSet() != sets[1]?.grass?.map { g -> g.species }?.toSet()) night++
            sets.filterNotNull().forEach { e ->
                if (e.grass.isNotEmpty()) assertEquals("$grp.$num grass adds up", 100, e.grass.sumOf { g -> g.percent })
            }
        }
        assertEquals(134, headers)
        assertEquals(134, day)
        assertEquals(68, night)
    }

    /** The save (CYNDAQUIL, no badges yet) is up to FALKNER. */
    @Test fun `next boss from the real save`() {
        val progress = readSaveProgress(FixtureMemoryReader.load("heart_and_soul"), NATIVE_HEART_AND_SOUL, t)
        assertNotNull(progress)
        val guide = gameGuide(guideId(GameKind.HEART_AND_SOUL, t))!!
        assertEquals("LEADER FALKNER", guide.bosses.first { !it.isDone(progress!!) }.title)
        assertEquals(1, progress!!.variable(0x4023)) // VAR_STARTER_MON: CYNDAQUIL
    }

    /** CHUCK / JASMINE / PRYCE: _1, _1_2, _1_3 by how many of the other two are beaten. */
    @Test fun `middle gyms scale with the others beaten`() {
        val chuck = GUIDE_HEART_AND_SOUL.bosses.single { it.title == "LEADER CHUCK" }
        fun save(vararg flags: Int) = SaveProgress(ByteArray(0x130).also { b -> flags.forEach { b[it / 8] = (b[it / 8].toInt() or (1 shl (it % 8))).toByte() } }, ByteArray(0x200))
        assertEquals(418, chuck.trainer(save()))
        assertEquals(420, chuck.trainer(save(0x22C)))
        assertEquals(421, chuck.trainer(save(0x22C, 0x22D)))
        val will = GUIDE_HEART_AND_SOUL.bosses.single { it.title == "ELITE FOUR WILL" }
        assertFalse(will.isDone(save()))
        assertTrue(will.isDone(save(0x860 + 0x3F))) // champion
    }

    /** WHERE IS from the area data: the HMs and the BICYCLE's shop. */
    @Test fun `generated WHERE IS`() {
        activeGame = GameKind.HEART_AND_SOUL
        val page = generatedWhereIs(GuideId.HEART_AND_SOUL, { "AREA $it" }) { false }!!
        val hms = page.sections.single { it.heading == "HMs" }.entries.map { it.title }
        assertTrue("HM01" in hms)
        val keys = page.sections.single { it.heading == "KEY ITEMS" }.entries
        assertTrue(keys.size >= 10)
        assertTrue(keys.all { !it.title.startsWith("Item#") })
    }
}
