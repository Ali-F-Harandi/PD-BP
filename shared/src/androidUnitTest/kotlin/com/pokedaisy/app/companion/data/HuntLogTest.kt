package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SHINY HUNT's log ([HuntLog]), its counting ([HuntCounter]) and its odds ([HuntOdds]). */
class HuntLogTest {
    private fun mon(species: Int, personality: Long, shiny: Boolean = false, egg: Boolean = false) = MonView(
        species = species, name = "M$species", level = 5, hp = 10, maxHp = 10, status = "", types = emptyList(),
        iconAsset = null, personality = personality, shiny = shiny, isEgg = egg,
    )

    private val party = listOf(mon(1, 11), mon(4, 12))

    @Test
    fun aLogRoundTripsAndKeepsOneActive() {
        val log = HuntLog()
            .with(Hunt(id = 1, method = HuntMethod.RESETS, target = 150, targetName = "MEW\tTWO", count = 4321, odds = 4096,
                playMillis = 90_000, phases = listOf(HuntShiny(16, "PIDGEY", 1200, 5)), status = HuntStatus.ACTIVE))
            .with(Hunt(id = 2, count = 7))
        // The newer one is active, the first went ON HOLD.
        assertEquals(2L, log.active?.id)
        assertEquals(HuntStatus.ON_HOLD, log.hunts.first { it.id == 1L }.status)
        val back = HuntLog.decode(log.encode())
        assertEquals(log.hunts.map { it.copy(targetName = it.targetName.replace('\t', ' ')) }, back.hunts)
        assertTrue(HuntLog.decode("junk\nhunt\tx").hunts.isEmpty())
    }

    @Test
    fun encountersCountEachWildPokemonOnce() {
        val c = HuntCounter()
        var total = 0
        repeat(3) {
            listOf(emptyList(), listOf(mon(16, 100 + it.toLong())), listOf(mon(16, 100 + it.toLong()))).forEach { foes ->
                total += c.sample(HuntMethod.ENCOUNTERS, inBattle = true, wild = true, foes = foes, partyNow = party).add
            }
            c.sample(HuntMethod.ENCOUNTERS, inBattle = false, wild = false, foes = emptyList(), partyNow = party)
        }
        // A double battle: two.
        total += c.sample(HuntMethod.ENCOUNTERS, true, true, listOf(mon(16, 7), mon(19, 8)), party).add
        // A trainer's: none.
        c.sample(HuntMethod.ENCOUNTERS, false, false, emptyList(), party)
        total += c.sample(HuntMethod.ENCOUNTERS, true, false, listOf(mon(16, 9)), party).add
        assertEquals(5, total)
    }

    @Test
    fun aShinyFoeIsReportedOnceABattle() {
        val c = HuntCounter()
        val foes = listOf(mon(16, 1, shiny = true))
        assertEquals(16, c.sample(HuntMethod.ENCOUNTERS, true, true, foes, party).shiny?.species)
        assertNull(c.sample(HuntMethod.ENCOUNTERS, true, true, foes, party).shiny)
    }

    /** The battle after a shiny's can read its foe for a moment: it isn't another shiny. One like it later is. */
    @Test
    fun theLastBattlesShinyIsNotReportedAgain() {
        val c = HuntCounter()
        fun foe(m: MonView) = c.sample(HuntMethod.ENCOUNTERS, true, true, listOf(m), party)
        fun field() = c.sample(HuntMethod.ENCOUNTERS, false, false, emptyList(), party)
        val shiny = mon(16, 1, shiny = true)
        assertEquals(16, foe(shiny).shiny?.species)
        field()
        val stale = foe(shiny)
        assertEquals(1, stale.add)
        assertNull(stale.shiny)
        assertFalse(c.sameShinyStays)
        assertNull(foe(mon(19, 2)).shiny)
        field()
        // Another one of that species, and a shiny in the battle after a stale read.
        assertEquals(16, foe(mon(16, 3, shiny = true)).shiny?.species)
        field()
        assertNull(foe(mon(16, 3, shiny = true)).shiny)
        assertEquals(19, foe(mon(19, 4, shiny = true)).shiny?.species)
        // A state loaded in front of the last one: not logged again, but it stays.
        c.reset()
        repeat(HuntCounter.STAYS_SAMPLES) { assertNull(foe(mon(19, 4, shiny = true)).shiny) }
        assertTrue(c.sameShinyStays)
        field()
        assertFalse(c.sameShinyStays)
    }

    @Test
    fun resetsCountTheNextPokemonReadAndNotARepeat() {
        val c = HuntCounter()
        val mewtwo = listOf(mon(150, 500))
        // A static Pokémon: load, walk in, the battle reads it: the try once its read has settled (the second read).
        c.reset()
        assertEquals(0, c.sample(HuntMethod.RESETS, true, true, mewtwo, party).add)
        assertEquals(1, c.sample(HuntMethod.RESETS, true, true, mewtwo, party).add)
        // The same battle's later samples: nothing.
        assertEquals(0, c.sample(HuntMethod.RESETS, true, true, mewtwo, party).add)
        // Loaded again and the same one came: a repeat, not counted.
        c.reset()
        c.sample(HuntMethod.RESETS, true, true, mewtwo, party)
        val again = c.sample(HuntMethod.RESETS, true, true, mewtwo, party)
        assertEquals(0, again.add)
        assertTrue(again.repeat)
        // Loaded again, another one.
        c.reset()
        c.sample(HuntMethod.RESETS, true, true, listOf(mon(150, 501)), party)
        assertEquals(1, c.sample(HuntMethod.RESETS, true, true, listOf(mon(150, 501)), party).add)
        // No load in between (a second battle): not a try.
        c.sample(HuntMethod.RESETS, false, false, emptyList(), party)
        c.sample(HuntMethod.RESETS, true, true, listOf(mon(150, 502)), party)
        assertEquals(0, c.sample(HuntMethod.RESETS, true, true, listOf(mon(150, 502)), party).add)
    }

    @Test
    fun aBattlesStaleFirstReadIsNotTheTry() {
        // A 1.7.0 beta report: at a static Mewtwo every load said "Same GOLBAT as last time" and counted nothing. The
        // loaded state's battlers still held the battle before's Golbat for the battle's first read.
        val c = HuntCounter()
        val golbat = listOf(mon(42, 4242))
        var total = 0
        for (i in 0 until 4) {
            total += c.reset()
            val first = c.sample(HuntMethod.RESETS, true, true, golbat, party)
            assertFalse("load $i", first.repeat)
            val settled = c.sample(HuntMethod.RESETS, true, true, listOf(mon(150, 600L + i)), party)
            assertFalse("load $i", settled.repeat)
            total += first.add + settled.add
        }
        assertEquals(4, total)
        // A load before the battle's second read: its last read is the try, counted by the load.
        assertEquals(0, c.reset())
        c.sample(HuntMethod.RESETS, true, true, listOf(mon(150, 700)), party)
        assertEquals(1, c.reset())
        // A battle that ended (a run, a catch) before it settled: its last read, when it ends.
        c.sample(HuntMethod.RESETS, true, true, listOf(mon(150, 701)), party)
        assertEquals(1, c.sample(HuntMethod.RESETS, false, false, emptyList(), party).add)
    }

    @Test
    fun aDsGamesPlayTimeIsItsFrameClock() {
        // HeartGold's TrainerInfo (a real save's): play time 20:30:48 at +0x22.
        val trainer = ByteArray(0x26).also { it[0x22] = 20; it[0x24] = 30; it[0x25] = 48 }
        val frames = dsPlayFrames(trainer, 0x22)
        assertEquals((20 * 3600L + 30 * 60 + 48) * 60, frames)
        // Its own reset puts the saved time back: a reset to RESETS.
        val saved = dsPlayFrames(ByteArray(0x26).also { it[0x22] = 20; it[0x24] = 29 }, 0x22)
        assertTrue(HuntCounter.resetBetween(before = frames, now = saved))
        // A second on: play.
        val next = dsPlayFrames(ByteArray(0x26).also { it[0x22] = 20; it[0x24] = 30; it[0x25] = 49 }, 0x22)
        assertFalse(HuntCounter.resetBetween(before = frames, now = next))
        // A restart's title screen reads no time (0) before the save comes back: the drop is still seen from the last time.
        var last = frames
        for (now in listOf(0L, 0L, saved)) {
            if (now == saved) assertTrue(HuntCounter.resetBetween(before = last, now = now))
            last = HuntCounter.framesKept(last, now)
        }
        assertEquals(saved, last)
        // Not a time (a short read, minutes past 59): none.
        assertEquals(0, dsPlayFrames(ByteArray(4), 0x22))
        assertEquals(0, dsPlayFrames(ByteArray(0x26).also { it[0x24] = 61 }, 0x22))
    }

    @Test
    fun aGiftAfterAResetIsATryAndItsShininessShows() {
        val c = HuntCounter()
        c.reset()
        c.sample(HuntMethod.RESETS, false, false, emptyList(), party)
        val gift = c.sample(HuntMethod.RESETS, false, false, emptyList(), party + mon(1, 900, shiny = true))
        assertEquals(1, gift.add)
        assertEquals(1, gift.shiny?.species)
    }

    @Test
    fun aHuntKeepsItsStepAndOneKeptBeforeCountsOne() {
        val log = HuntLog().with(Hunt(id = 7, method = HuntMethod.BY_HAND, count = 30, step = 5))
        assertEquals(5, HuntLog.decode(log.encode()).active?.step)
        // A hunt written before STEP: its line has ten fields.
        val old = "v1\nhunt\t8\tENCOUNTERS\t0\t\t12\t0\t0\tACTIVE\t0\n"
        assertEquals(1, HuntLog.decode(old).active?.step)
        assertEquals(12, HuntLog.decode(old).active?.count)
    }

    @Test
    fun aGiftIsTheTryAndNotThePartyTheSaveLoads() {
        // A RESETS hunt for a gift with a shiny in the party (a 1.7.3-beta.1 report, Unbound): no party on the title screen.
        for (saved in listOf(listOf(mon(25, 1, shiny = true), mon(16, 2)), listOf(mon(25, 1, shiny = true)))) {
            val c = HuntCounter()
            c.restart()
            c.sample(HuntMethod.RESETS, false, false, emptyList(), saved)
            repeat(3) { i ->
                c.reset()
                c.sample(HuntMethod.RESETS, false, false, emptyList(), emptyList())
                val load = c.sample(HuntMethod.RESETS, false, false, emptyList(), saved)
                assertEquals(0, load.add); assertNull(load.shiny); assertEquals(false, load.repeat)
                val gift = c.sample(HuntMethod.RESETS, false, false, emptyList(), saved + mon(133, 900L + i, shiny = i == 2))
                assertEquals("try $i", 1, gift.add)
                assertEquals(if (i == 2) 133 else null, gift.shiny?.species)
            }
        }
    }

    @Test
    fun aStarterPickedFromNoPartyIsATryEveryReset() {
        // A RESETS hunt for a starter (a beta 1 report, Sapphire): reset to a save with no party, then the pick.
        val c = HuntCounter()
        c.restart()
        c.sample(HuntMethod.RESETS, false, false, emptyList(), listOf(mon(258, 700)))   // the last try, before a reset
        repeat(3) { i ->
            c.reset()
            c.sample(HuntMethod.RESETS, false, false, emptyList(), emptyList())   // the title, the bag: no party
            assertEquals("try $i", 1, c.sample(HuntMethod.RESETS, false, false, emptyList(), listOf(mon(258, 800L + i))).add)
        }
        // No reset: a read of no party mid-game doesn't make the same party a new try.
        c.sample(HuntMethod.RESETS, false, false, emptyList(), emptyList())
        assertEquals(0, c.sample(HuntMethod.RESETS, false, false, emptyList(), listOf(mon(258, 802))).add)
    }

    @Test
    fun aStarterAfterTheLastTrysRivalBattleIsATryEveryReset() {
        // Black / White: the starter, then the rival's battle, then a soft reset; the battle is still read while the game
        // boots again, and the next pick comes a few seconds after the save loads (Discord, 1.7.2-beta.6).
        val c = HuntCounter()
        c.restart()
        c.reset()
        c.sample(HuntMethod.RESETS, false, false, emptyList(), emptyList())
        assertEquals(1, c.sample(HuntMethod.RESETS, false, false, emptyList(), listOf(mon(495, 900))).add)
        repeat(3) { i ->
            val last = listOf(mon(495, 900L + i))
            c.sample(HuntMethod.RESETS, true, false, listOf(mon(498, 50)), last)   // the rival's battle
            c.reset()
            c.sample(HuntMethod.RESETS, true, false, listOf(mon(498, 50)), last)   // still in memory as the game boots
            c.sample(HuntMethod.RESETS, false, false, emptyList(), emptyList())   // the save: no party yet
            assertEquals("try $i", 1, c.sample(HuntMethod.RESETS, false, false, emptyList(), listOf(mon(495, 901L + i))).add)
        }
    }

    @Test
    fun theGamesOwnSoftResetIsSeenByItsFrameCounter() {
        assertTrue(HuntCounter.resetBetween(before = 90_000, now = 300))
        assertFalse(HuntCounter.resetBetween(before = 90_000, now = 90_060))   // samples a few frames apart
        assertFalse(HuntCounter.resetBetween(before = 90_000, now = 89_950))   // a little back: not a reset
        assertFalse(HuntCounter.resetBetween(before = 0, now = 300))   // nothing read before
        assertFalse(HuntCounter.resetBetween(before = 90_000, now = 0))   // not read (the DS games)
    }

    @Test
    fun aJustCaughtOrWithdrawnPokemonIsNotAGift() {
        val c = HuntCounter()
        c.sample(HuntMethod.ENCOUNTERS, false, false, emptyList(), party)
        // Taken out of the PC on an ENCOUNTERS hunt: no shiny reported.
        assertNull(c.sample(HuntMethod.ENCOUNTERS, false, false, emptyList(), party + mon(25, 77, shiny = true)).shiny)
        // RESETS: one that joins right after a battle was caught in it.
        val r = HuntCounter()
        r.sample(HuntMethod.RESETS, false, false, emptyList(), party)
        r.sample(HuntMethod.RESETS, true, true, listOf(mon(25, 78, shiny = true)), party)
        assertNull(r.sample(HuntMethod.RESETS, false, false, emptyList(), party + mon(25, 78, shiny = true)).shiny)
    }

    @Test
    fun eggsCountHatchesAndAShinyHatch() {
        val c = HuntCounter()
        val eggs = party + mon(0, 300, egg = true) + mon(0, 301, egg = true)
        c.sample(HuntMethod.EGGS, false, false, emptyList(), eggs)
        val one = c.sample(HuntMethod.EGGS, false, false, emptyList(), party + mon(25, 300) + mon(0, 301, egg = true))
        assertEquals(1, one.add)
        assertNull(one.shiny)
        val two = c.sample(HuntMethod.EGGS, false, false, emptyList(), party + mon(25, 300) + mon(25, 301, shiny = true))
        assertEquals(1, two.add)
        assertEquals(25, two.shiny?.species)
    }

    @Test
    fun byHandCountsNothingItself() {
        val c = HuntCounter()
        assertEquals(0, c.sample(HuntMethod.BY_HAND, true, true, listOf(mon(16, 1)), party).add)
        assertFalse(c.sample(HuntMethod.BY_HAND, true, true, listOf(mon(16, 1)), party).repeat)
    }

    @Test
    fun oddsMilestones() {
        assertEquals(5678, HuntOdds.countFor(0.5, 8192))
        assertEquals(18862, HuntOdds.countFor(0.9, 8192))
        assertEquals(0.5, HuntOdds.chanceBy(5678, 8192), 0.001)
        assertEquals(8192, HuntOdds.forGame(null))
        assertEquals(512, HuntOdds.forGame(512))
    }
}

/** SHINY HUNT's target picture: the front picture in gMonShinyPaletteTable's colours, read from retail FireRed rev 1. */
class HuntSpriteTest {
    @Test
    fun aFireRedTargetIsDrawnInItsShinyColours() {
        val rom = RomFileReader.load(RomFileReader.FIRERED_REV1_PATH) ?: return
        val before = PokedexSource.reader
        PokedexSource.reader = rom
        try {
            val t = POKEDEX_FIRERED_REV1
            // The table sits right after gMonPaletteTable's 440 entries (0xDC0 on).
            assertEquals(t.palettes + 0xDC0, findShinyPalettes(t.palettes) { a, n -> rom.readCoreMemory(a, n) })
            for (species in listOf(4, 16, 25, 150)) {
                val plain = PokedexSource.frontSprite(t, species)!!
                val shiny = PokedexSource.huntSprite(t, species)!!
                // The same picture, other colours.
                assertEquals(plain.argb.map { it ushr 24 }, shiny.argb.map { it ushr 24 })
                assertFalse("$species", plain.argb.contentEquals(shiny.argb))
            }
        } finally { PokedexSource.reader = before }
    }
}
