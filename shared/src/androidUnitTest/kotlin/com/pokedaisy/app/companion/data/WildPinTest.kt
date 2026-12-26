package com.pokedaisy.app.companion.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.zip.CRC32

/**
 * WILD PIN's contract ([WildPin]): the 48-byte block over a map's land slots, the pinned species' level range, the block
 * list it joins with PLAYER LOOK's, when it ends and RetroAchievements idling. The headless check (mgba_dump, the prove
 * stage) uses [WildPin.Pin.toText]: a `romblocks` line at the slots' ROM address ([GuideRomSource.pinSlots]).
 */
class WildPinTest {
    /** A made-up map: species 10 in slots 0, 2, 5 (Lv 2-3, 3-4, 5-5), species 20 elsewhere at Lv 4-6, one rare 30 at Lv 9. */
    private val slotBytes: ByteArray = run {
        val slots = listOf(
            Triple(2, 3, 10), Triple(4, 6, 20), Triple(3, 4, 10), Triple(4, 6, 20), Triple(4, 6, 20), Triple(5, 5, 10),
            Triple(4, 6, 20), Triple(4, 6, 20), Triple(4, 6, 20), Triple(4, 6, 20), Triple(9, 9, 30), Triple(4, 6, 20),
        )
        ByteArray(48).also { b ->
            slots.forEachIndexed { i, (min, max, sp) ->
                b[i * 4] = min.toByte(); b[i * 4 + 1] = max.toByte(); b[i * 4 + 2] = (sp and 0xFF).toByte(); b[i * 4 + 3] = (sp shr 8).toByte()
            }
        }
    }
    private val slots = WildPin.Slots(0x083C9CB8L, slotBytes)

    @Test
    fun blockIsTwelveSlotsOfTheSpeciesAtItsOwnLevels() {
        val pin = must(WildPin.pin(10, 3, 19, 0, slots))
        assertEquals(2, pin.minLevel)
        assertEquals(5, pin.maxLevel)
        val b = pin.block.data
        assertEquals(48, b.size)
        for (i in 0 until 12) {
            assertEquals(2, b[i * 4].toInt())
            assertEquals(5, b[i * 4 + 1].toInt())
            assertEquals(10, (b[i * 4 + 2].toInt() and 0xFF) or ((b[i * 4 + 3].toInt() and 0xFF) shl 8))
        }
        assertEquals(0x083C9CB8, pin.block.addr)
        // Guarded by the file's bytes: the native side puts it in only where the ROM still holds them.
        assertEquals(CRC32().apply { update(slotBytes) }.value.toInt(), pin.block.crc)
    }

    @Test
    fun aSpeciesIdAbove255KeepsBothBytes() {
        val b = WildPin.blockBytes(0x19A, 7, 9)
        assertArrayEquals(byteArrayOf(7, 9, 0x9A.toByte(), 0x01), b.copyOfRange(44, 48))
    }

    @Test
    fun rareSlotKeepsItsOneLevel() {
        val pin = must(WildPin.pin(30, 3, 19, 0, slots))
        assertEquals(9..9, pin.minLevel..pin.maxLevel)
    }

    @Test
    fun noPinForASpeciesTheMapDoesNotHave() {
        assertNull(WildPin.pin(99, 3, 19, 0, slots))
        assertNull(WildPin.pin(10, 3, 19, 0, WildPin.Slots(0x083C9CB8L, ByteArray(40))))
        assertNull(WildPin.pin(10, 3, 19, 0, WildPin.Slots(0x02000000L, slotBytes)))
    }

    @Test
    fun slotsThatCannotBeRealAreSkipped() {
        val b = slotBytes.copyOf()
        b[44] = 0; b[45] = 0 // slot 11 at Lv 0: never the game's
        b[46] = 40
        assertNull(WildPin.levelRange(b, 40))
        b[44] = 8; b[45] = 7 // max below min
        assertNull(WildPin.levelRange(b, 40))
    }

    @Test
    fun romblocksLine() {
        val pin = must(WildPin.pin(30, 3, 19, 0, slots))
        val text = pin.toText()
        assertTrue(text.startsWith("block 083C9CB8 %08X 09091E00".format(pin.block.crc)))
        assertEquals(6 + 9 + 9 + 96 + 1, text.length)
    }

    @Test
    fun pinJoinsPlayerLooksBlocksInOneList() {
        val look = listOf(WildPin.RomBlock(0x08300000, 1, ByteArray(32)), WildPin.RomBlock(0x08310000, 2, ByteArray(8)))
        val pin = must(WildPin.pin(10, 3, 19, 0, slots))
        val all = WildPin.withPin(look, pin)
        assertEquals(listOf(0x08300000, 0x08310000, 0x083C9CB8), all.map { it.addr })
        // After it ends (pin cleared): only the look's go back in, and with no look nothing at all.
        assertEquals(look, WildPin.withPin(look, null))
        assertTrue(WildPin.withPin(emptyList(), null).isEmpty())
        assertEquals(listOf(0x083C9CB8), WildPin.withPin(emptyList(), pin).map { it.addr })
    }

    @Test
    fun endsOnTheFirstWildBattleOnly() {
        assertTrue(WildPin.endsNow(wasBattling = false, battling = true) { 0 }) // wild single
        assertTrue(WildPin.endsNow(false, true) { 0x01 }) // wild double
        assertFalse(WildPin.endsNow(false, true) { 0x08 }) // a trainer's: the pin waits
        assertFalse(WildPin.endsNow(false, true) { 0x09 })
        assertTrue(WildPin.endsNow(false, true) { null }) // unreadable: one encounter is the rule
        assertTrue(WildPin.endsNow(false, true) { error("read failed") })
        assertFalse(WildPin.endsNow(true, true) { 0 }) // already in it
        assertFalse(WildPin.endsNow(false, false) { 0 })
    }

    @Test
    fun pinBelongsToItsMap() {
        val pin = must(WildPin.pin(10, 3, 19, 0, slots))
        assertTrue(pin.onMap(3, 19))
        assertFalse(pin.onMap(3, 20))
        assertFalse(pin.onMap(4, 19))
    }

    @Test
    fun blockedReasons() {
        assertEquals(WildPin.NUZLOCKE_REASON, WildPin.blocked(nuzlocke = true, inBattle = false))
        assertEquals(WildPin.NUZLOCKE_REASON, WildPin.blocked(nuzlocke = true, inBattle = true))
        assertEquals(WildPin.BATTLE_REASON, WildPin.blocked(nuzlocke = false, inBattle = true))
        assertNull(WildPin.blocked(nuzlocke = false, inBattle = false))
        // Co-op on for this game (it refuses ROM changes like cheats): greyed, field or battle.
        assertEquals(WildPin.COOP_REASON, WildPin.blocked(nuzlocke = false, inBattle = false, coop = true))
        assertEquals(WildPin.COOP_REASON, WildPin.blocked(nuzlocke = false, inBattle = true, coop = true))
        assertEquals(WildPin.NUZLOCKE_REASON, WildPin.blocked(nuzlocke = true, inBattle = false, coop = true))
    }

    @Test
    fun offeredOnRetailEnglishAndMonomyth() {
        assertTrue(WildPin.offered(GUIDE_TABLES_FIRERED_REV1))
        assertTrue(WildPin.offered(GUIDE_TABLES_LEAFGREEN_REV0))
        assertTrue(WildPin.offered(GUIDE_TABLES_LEAFGREEN_REV1))
        assertTrue(WildPin.offered(GUIDE_TABLES_EMERALD))
        assertTrue(WildPin.offered(GUIDE_TABLES_MONOMYTH))
        assertTrue(WildPin.offered(GUIDE_TABLES_MONOMYTH_V1_1))
        assertTrue(WildPin.offered(GUIDE_TABLES_RUBY))
        assertTrue(WildPin.offered(GUIDE_TABLES_SAPPHIRE))
        assertTrue(WildPin.offered(GUIDE_TABLES_ROYAL_SAPPHIRE))
        // English rev 0: FireRed's retail config and Ruby / Sapphire's port configs, each played headless.
        assertTrue(WildPin.offered(NATIVE_FIRERED_REV0_RETAIL.guideTables))
        assertTrue(WildPin.offered(RETAIL_PORTS.getValue("AXVE0")().guideTables))
        assertTrue(WildPin.offered(RETAIL_PORTS.getValue("AXPE0")().guideTables))
        // The other languages' ports are not proven.
        assertFalse(WildPin.offered(RETAIL_PORTS.getValue("AXVF0")().guideTables))
        assertFalse(WildPin.offered(RETAIL_PORTS.getValue("BPRF0")().guideTables))
        // Phoenix Red v2.0: rev 0's code, its own moved gWildMonHeaders, played headless.
        assertTrue(WildPin.offered(GUIDE_TABLES_PHOENIX_RED))
        assertTrue(WildPin.offered(GUIDE_TABLES_RIVERTEAL))
        // A language port's tables are copies of these at other addresses: not proven, not offered.
        assertFalse(WildPin.offered(GUIDE_TABLES_RUBY.copy(wildHeaders = 0x083A8C5CL)))
        assertFalse(WildPin.offered(null))
        assertFalse(WildPin.offered(GUIDE_TABLES_EMERALD_KAIZO))
        assertFalse(WildPin.offered(GUIDE_TABLES_EMERALD.copy(probeName = "X")))
    }

    /** A made-up 10-slot fishing table: old rod 0-1 (species 40, Lv 5), good rod 2-4 (41 at 10-15, 42 at 12), super rod
     * 5-9 (41 again at 25-30, 43 elsewhere). */
    private val fishBytes: ByteArray = run {
        val slots = listOf(
            Triple(5, 5, 40), Triple(5, 5, 40), Triple(10, 15, 41), Triple(12, 12, 42), Triple(10, 15, 41),
            Triple(25, 30, 43), Triple(25, 30, 41), Triple(25, 30, 43), Triple(25, 30, 43), Triple(25, 30, 43),
        )
        ByteArray(40).also { b ->
            slots.forEachIndexed { i, (min, max, sp) -> b[i * 4] = min.toByte(); b[i * 4 + 1] = max.toByte(); b[i * 4 + 2] = sp.toByte() }
        }
    }

    @Test
    fun methodsHaveTheGamesSlotCounts() {
        assertEquals(listOf(12, 5, 5, 10), WildPin.Method.entries.map { it.slots })
        assertEquals(listOf(0, 1, 2, 3), WildPin.Method.entries.map { it.index })
        assertEquals(WildPin.Method.LAND, WildPin.Method.forSection("GRASS / CAVE"))
        assertEquals(WildPin.Method.WATER, WildPin.Method.forSection("SURFING"))
        assertEquals(WildPin.Method.ROCK_SMASH, WildPin.Method.forSection("ROCK SMASH"))
        for (rod in listOf("OLD ROD", "GOOD ROD", "SUPER ROD")) assertEquals(WildPin.Method.FISHING, WildPin.Method.forSection(rod))
        assertNull(WildPin.Method.forSection("HEADBUTT"))
        assertNull(WildPin.Method.forSection("AT NIGHT"))
    }

    @Test
    fun surfBlockIsFiveSlots() {
        val surf = ByteArray(20).also { b ->
            listOf(Triple(20, 30, 50), Triple(10, 20, 51), Triple(30, 35, 50), Triple(5, 35, 52), Triple(25, 30, 52)).forEachIndexed { i, (min, max, sp) ->
                b[i * 4] = min.toByte(); b[i * 4 + 1] = max.toByte(); b[i * 4 + 2] = sp.toByte()
            }
        }
        val pin = must(WildPin.pin(50, 1, 2, 0, WildPin.Slots(0x08550000L, surf, WildPin.Method.WATER)))
        assertEquals(WildPin.Method.WATER, pin.method)
        assertEquals(20..35, pin.minLevel..pin.maxLevel)
        assertEquals(20, pin.block.size)
        assertEquals(CRC32().apply { update(surf) }.value.toInt(), pin.block.crc)
        for (i in 0 until 5) assertArrayEquals(byteArrayOf(20, 35, 50, 0), pin.block.data.copyOfRange(i * 4, i * 4 + 4))
        // A land-sized table read as water (or the other way) is refused.
        assertNull(WildPin.pin(50, 1, 2, 0, WildPin.Slots(0x08550000L, surf, WildPin.Method.LAND)))
        assertNull(WildPin.pin(10, 3, 19, 0, WildPin.Slots(0x083C9CB8L, slotBytes, WildPin.Method.WATER)))
    }

    @Test
    fun rockSmashBlockIsFiveSlots() {
        val rock = ByteArray(20).also { b -> for (i in 0 until 5) { b[i * 4] = (10 + i).toByte(); b[i * 4 + 1] = (15 + i).toByte(); b[i * 4 + 2] = (60 + i % 2).toByte() } }
        val pin = must(WildPin.pin(61, 1, 2, 0, WildPin.Slots(0x08560000L, rock, WildPin.Method.ROCK_SMASH)))
        assertEquals(11..18, pin.minLevel..pin.maxLevel) // slots 1 and 3
        assertEquals(20, pin.block.size)
    }

    @Test
    fun fishingPinsAllTenSlotsSoAnyRodCatchesIt() {
        val fish = WildPin.Slots(0x08570000L, fishBytes, WildPin.Method.FISHING)
        // On two rods' slots: its levels span both (10-15 good, 25-30 super).
        val pin = must(WildPin.pin(41, 1, 2, 0, fish))
        assertEquals(10..30, pin.minLevel..pin.maxLevel)
        assertEquals(40, pin.block.size)
        for (i in 0 until 10) assertArrayEquals(byteArrayOf(10, 30, 41, 0), pin.block.data.copyOfRange(i * 4, i * 4 + 4))
        assertTrue(pin.toText().startsWith("block 08570000 %08X 0A1E2900".format(pin.block.crc)))
        // An old rod one: its own level, on every rod.
        assertEquals(5..5, must(WildPin.pin(40, 1, 2, 0, fish)).let { it.minLevel..it.maxLevel })
        assertNull(WildPin.pin(99, 1, 2, 0, fish))
    }

    @Test
    fun aPinIsForItsMethod() {
        val fish = must(WildPin.pin(41, 1, 2, 0, WildPin.Slots(0x08570000L, fishBytes, WildPin.Method.FISHING)))
        assertEquals(WildPin.Method.FISHING, fish.method)
        assertEquals(WildPin.Method.LAND, must(WildPin.pin(10, 3, 19, 0, slots)).method)
    }

    @Test
    fun offeredOnPokeemeraldExpansionMultiSetTables() {
        assertTrue(WildPin.offered(GUIDE_TABLES_HEART_AND_SOUL))
        assertTrue(WildPin.offered(GUIDE_TABLES_TMT2))
        assertTrue(WildPin.offered(GUIDE_TABLES_TEAM_ROCKET_V3))
        assertTrue(WildPin.offered(GUIDE_TABLES_WISHES))
        // Custom wildLayout hacks remain excluded even if wildSets were set.
        assertFalse(WildPin.offered(GUIDE_TABLES_IMPERIUM))
        assertFalse(WildPin.offered(GUIDE_TABLES_HEART_AND_SOUL.copy(wildLayout = WildLayout(stride = 24))))
        assertFalse(WildPin.offered(GUIDE_TABLES_HEART_AND_SOUL.copy(wildHeaders = 0L)))
    }

    @Test
    fun multiTimeOfDayPinPatchesAllDistinctTablesAndSpansLevels() {
        // Day table: species 16 (Lv 2-3) and 163 (Lv 2-3); Night table: species 163 (Lv 4-6) and 19 (Lv 3-4).
        val dayBytes = ByteArray(48).also { b ->
            for (i in 0 until 12) {
                val sp = if (i < 6) 16 else 163
                b[i * 4] = 2; b[i * 4 + 1] = 3; b[i * 4 + 2] = (sp and 0xFF).toByte(); b[i * 4 + 3] = (sp shr 8).toByte()
            }
        }
        val nightBytes = ByteArray(48).also { b ->
            for (i in 0 until 12) {
                val sp = if (i < 6) 163 else 19
                val mn = if (sp == 163) 4 else 3
                val mx = if (sp == 163) 6 else 4
                b[i * 4] = mn.toByte(); b[i * 4 + 1] = mx.toByte(); b[i * 4 + 2] = (sp and 0xFF).toByte(); b[i * 4 + 3] = (sp shr 8).toByte()
            }
        }
        val day = WildPin.Slots(0x0919063CL, dayBytes)
        val night = WildPin.Slots(0x091905E8L, nightBytes)

        // Species present in both tables: level range spans both (2..6), both tables patched with their own CRCs.
        val both = must(WildPin.pin(163, 0, 11, 0, listOf(day, night)))
        assertEquals(2..6, both.minLevel..both.maxLevel)
        assertEquals(listOf(0x0919063C, 0x091905E8), both.blocks.map { it.addr })
        assertEquals(CRC32().apply { update(dayBytes) }.value.toInt(), both.blocks[0].crc)
        assertEquals(CRC32().apply { update(nightBytes) }.value.toInt(), both.blocks[1].crc)
        assertEquals(2, both.toText().trimEnd().lines().size)
        assertEquals(listOf(0x08300000, 0x0919063C, 0x091905E8),
            WildPin.withPin(listOf(WildPin.RomBlock(0x08300000, 1, ByteArray(4))), both).map { it.addr })

        // Daytime-only species still patches both tables so the pin works regardless of in-game clock.
        val dayOnly = must(WildPin.pin(16, 0, 11, 0, listOf(day, night)))
        assertEquals(2..3, dayOnly.minLevel..dayOnly.maxLevel)
        assertEquals(listOf(0x0919063C, 0x091905E8), dayOnly.blocks.map { it.addr })

        // Identical addresses are deduplicated; overlapping distinct addresses and absent species are rejected.
        val dedup = must(WildPin.pin(16, 0, 11, 0, listOf(day, day, night)))
        assertEquals(2, dedup.blocks.size)
        assertNull(WildPin.pin(16, 0, 11, 0, listOf(day, WildPin.Slots(0x09190640L, nightBytes))))
        assertNull(WildPin.pin(999, 0, 11, 0, listOf(day, night)))
        assertNull(WildPin.pin(16, 0, 11, 0, emptyList()))
    }

    @Test
    fun heartAndSoulReleaseRomRoute29MultiTimeOfDayPin() {
        val romPath = listOf(
            RETAIL_ROM_DIR + "Pokemon Heart and Soul (v2.0.6).gba",
        ).firstOrNull { File(it).isFile }
        assumeTrue("Heart and Soul v2.0.6 ROM not on this machine", romPath != null)
        val rom = RomFileReader.load(romPath!!)!!
        PokedexSource.reader = rom
        val slotSets = GuideRomSource.pinSlotSets(GUIDE_TABLES_HEART_AND_SOUL, WildPin.Method.LAND, 0, 11)
        assertEquals(listOf(0x0919063CL, 0x091905E8L), slotSets.map { it.addr })
        // PIDGEY (16): Day-only on Route 29, patches both Day and Night slot arrays.
        val pidgey = must(WildPin.pin(16, 0, 11, 0, slotSets))
        assertEquals(listOf(0x0919063C, 0x091905E8), pidgey.blocks.map { it.addr })
        assertTrue(pidgey.minLevel in 2..4 && pidgey.maxLevel in pidgey.minLevel..5)
        // HOOTHOOT (163): present in both Day and Night.
        val hoothoot = must(WildPin.pin(163, 0, 11, 0, slotSets))
        assertEquals(2, hoothoot.blocks.size)
        // Unrelated species (CHIKORITA = 152) is refused.
        assertNull(WildPin.pin(152, 0, 11, 0, slotSets))
    }

    @Test
    fun aGen5PinIsTheZonesSlotsInRamAsTheNativeSideTakesThem() {
        // Black 2's zone 437 (its Route 20 by Floccesy): grass slots alternate PATRAT 504 and PURRLOIN 509 at Lv 2-4, as
        // the cart's encounter table has them (checked against RAM headless: slot 0 = 0x020201F8).
        val world = must(gen5World("IREO"))
        val (way, first) = must(WildPin.gen5Way(WildPin.Method.LAND))
        val words = must(world.pinSlots(437, null, way))
        assertEquals(12, words.size)
        assertEquals(0x020201F8, words[0])
        assertEquals(0x020201FD, words[1])
        val pin = must(WildPin.dsPin(509, 437, WildPin.Method.LAND, WildPin.DsSlots(437, first, words)))
        assertEquals(2 to 4, pin.minLevel to pin.maxLevel)
        assertTrue(pin.onMap(0, 437))
        assertFalse(pin.onMap(0, 438))
        assertEquals(WildPin.Method.LAND, pin.method)
        assertTrue(pin.blocks.isEmpty())
        val native = pin.toNative()
        assertArrayEquals(intArrayOf(437, 0, 509, 2, 4), native.copyOfRange(0, 5))
        assertArrayEquals(words, native.copyOfRange(5, native.size))
        // Not there: no pin; no way for rock smash; a grass pin's words must be the grass's 12.
        assertNull(WildPin.dsPin(1, 437, WildPin.Method.LAND, WildPin.DsSlots(437, first, words)))
        assertNull(WildPin.gen5Way(WildPin.Method.ROCK_SMASH))
        assertNull(WildPin.dsPin(509, 437, WildPin.Method.WATER, WildPin.DsSlots(437, 36, words)))
        // Surfing and fishing sit at slots 36 and 46 of the table.
        assertEquals(3 to 36, WildPin.gen5Way(WildPin.Method.WATER))
        assertEquals(5 to 46, WildPin.gen5Way(WildPin.Method.FISHING))
    }

    @Test
    fun theDsCartsAreTheRetailGen4AndGen5OnesOnEveryCore() {
        for ((code, rev) in listOf("IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0, "CPUE" to 1, "IPKE" to 0, "IPGE" to 0)) {
            assertTrue(code, WildPin.dsOffered(code, rev, hack = false))
            assertFalse(code, WildPin.dsOffered(code, rev, hack = true))
        }
        assertFalse(WildPin.dsOffered("IMWE", 0, hack = false))
        for ((code, rev) in DsBag.SAME_CODE_BUILDS) assertTrue("$code $rev", WildPin.dsOffered(code, rev, hack = false))
        assertFalse(WildPin.dsOffered("IPGI", 0, hack = false))   // Italian: other addresses, not tried
        assertTrue(WildPin.dsGen4("IPKE"))
        assertFalse(WildPin.dsGen4("IRBO"))
    }

    @Test
    fun aGen4PinIsTheMapsLoadedTableValueByValue() {
        // Platinum's Ravaged Path (map header 254): its grass levels and species as WildEncounters holds them in RAM
        // (MapHeaderData + 0x920; checked headless), PSYDUCK 54 in slots 1, 3 and 6 at Lv 4 / 5 / 6.
        val pin = must(PLATINUM_WORLD.pinWrites(254, null, WildPin.Method.LAND, 54)?.let { WildPin.gen4Pin(54, WildPin.Method.LAND, it) })
        assertEquals(4 to 6, pin.minLevel to pin.maxLevel)
        assertTrue(pin.onMap(0, 254))
        val n = pin.toNative()
        assertArrayEquals(intArrayOf(254, -1, 54, 4, 6), n.copyOfRange(0, 5))
        val writes = n.copyOfRange(5, n.size).toList().chunked(3)
        // Slot 0: level byte at 4 (Lv 4, now the pin's lowest), species word at 8 (ZUBAT 41), both checked.
        assertEquals(listOf(4 or (1 shl 16) or (1 shl 24), 4, 4), writes[0])
        assertEquals(listOf(8 or (4 shl 16) or (1 shl 24), 41, 54), writes[1])
        // Every write lands in the table and the unchecked swarm / radar / dual-slot words come last.
        assertTrue(writes.all { (it[0] and 0xFFFF) + (it[0] shr 16 and 0xFF) <= 0x1A8 })
        assertEquals(12 * 2 + 4 + 16, writes.size)
        // HeartGold's Union Cave (99): ONIX 95 at Lv 6, its three times of day's species and the radio / swarm words.
        val hg = must(HEARTGOLD_WORLD.pinWrites(99, null, WildPin.Method.LAND, 95))
        assertEquals(6 to 6, hg.minLevel to hg.maxLevel)
        assertEquals(12 * 4 + 5, hg.triples.size / 3)
        // Surfing: each slot's min, max and species. Not on the map that way: none. Rock smash isn't Platinum's.
        val surf = must(HEARTGOLD_WORLD.pinWrites(99, null, WildPin.Method.WATER, 194))
        assertEquals(10 to 20, surf.minLevel to surf.maxLevel)
        assertEquals(5 * 3 + 1, surf.triples.size / 3)
        assertNull(HEARTGOLD_WORLD.pinWrites(99, null, WildPin.Method.LAND, 1))
        assertNull(PLATINUM_WORLD.pinWrites(254, null, WildPin.Method.ROCK_SMASH, 74))
        assertNull(gen4World("IRBO"))
    }

    /**
     * English rev 0's grass pins as the app makes them from each ROM (FireRed's Route 1, Ruby / Sapphire's Route 101), for the
     * headless check: each `romblocks` file goes to build/wild-pin/, and those runs met the pinned species on that grass.
     */
    @Test
    fun englishRev0GrassPinsFromTheirRoms() {
        data class Case(val rom: String, val tables: GuideTables?, val group: Int, val num: Int, val species: Int, val levels: IntRange, val name: String)
        val cases = listOf(
            // Route 1: PIDGEY 16 / RATTATA 19 at Lv 2-5; RATTATA pinned.
            Case("Pokemon - FireRed Version (USA).gba", NATIVE_FIRERED_REV0_RETAIL.guideTables, 3, 19, 19, 2..4, "firered_rev0_route1"),
            // Route 101: ZIGZAGOON 288, WURMPLE 290, POOCHYENA 286 at Lv 2-3; POOCHYENA pinned.
            Case("Pokemon - Ruby Version (USA, Europe).gba", RETAIL_PORTS.getValue("AXVE0")().guideTables, 0, 16, 286, 2..3, "ruby_rev0_route101"),
            Case("Pokemon - Sapphire Version (USA, Europe).gba", RETAIL_PORTS.getValue("AXPE0")().guideTables, 0, 16, 286, 2..3, "sapphire_rev0_route101"),
        )
        var ran = 0
        for (c in cases) {
            val rom = RomFileReader.load(RETAIL_ROM_DIR + c.rom) ?: continue
            PokedexSource.reader = rom
            val slots = must(GuideRomSource.pinSlots(must(c.tables), WildPin.Method.LAND, c.group, c.num))
            val pin = must(WildPin.pin(c.species, c.group, c.num, 0, slots))
            assertEquals(c.name, c.levels, pin.minLevel..pin.maxLevel)
            File("build/wild-pin").apply { mkdirs() }.resolve("${c.name}.txt").writeText(pin.toText())
            ran++
        }
        assumeTrue("no English rev 0 ROM on this machine", ran > 0)
    }

    /**
     * Phoenix Red v2.0's Route 1 pin as the app makes it from the ROM (its own moved gWildMonHeaders), for the headless
     * check: the `romblocks` file goes to build/wild-pin/, and that run met the pinned species on that grass.
     */
    @Test
    fun phoenixRedRoute1PinFromItsRom() {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon Phoenix Red (v2.0).gba")
        assumeTrue("Phoenix Red v2.0 ROM not on this machine", rom != null)
        PokedexSource.reader = rom!!
        val slots = must(GuideRomSource.pinSlots(GUIDE_TABLES_PHOENIX_RED, WildPin.Method.LAND, 3, 19))
        assertEquals(0x0871AC00L, slots.addr)
        // Route 1's 12 slots hold 8 species; 133 is one slot at Lv 3-4.
        val pin = must(WildPin.pin(133, 3, 19, 0, slots))
        assertEquals(3..4, pin.minLevel..pin.maxLevel)
        File("build/wild-pin").apply { mkdirs() }.resolve("phoenix_red_route1.txt").writeText(pin.toText())
        assertNull(WildPin.pin(16, 3, 19, 0, slots))
    }

    private fun <T> must(v: T?): T = requireNotNull(v)
}
