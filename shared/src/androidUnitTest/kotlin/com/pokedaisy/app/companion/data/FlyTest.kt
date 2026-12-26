package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.zip.CRC32

/** FLY's rules (Fly.kt) against a fake game, and FireRed rev 1's table against its ROM. */
class FlyTest {
    private companion object { const val SPECIES_FIELD = 0x12 }
    private class Game(stride: Int = 100, tweak: (FlyFns) -> FlyFns = { it }) : GameCalls {
        val zero = CRC32().apply { update(ByteArray(32)) }.value
        val fly = tweak(FLY_FIRERED_REV1.copy(codeCrcs = List(7) { zero }))
        val fns = FIELD_ITEMS_FIRERED_REV1.copy(
            codeCrcs = List(5) { zero }, party = FIELD_ITEMS_FIRERED_REV1.party!!.copy(codeCrcs = List(5) { zero }, monStride = stride), fly = fly,
        )
        val p = fns.party!!
        var locked = false
        var badge = true
        var outdoors = true
        val visited = mutableSetOf(0x58, 0x5B) // PALLET TOWN, CERULEAN CITY
        /** Each slot: personality, moves, egg. */
        val party = mutableListOf(Triple(0x111L, intArrayOf(33, 45, 0, 0), false), Triple(0x222L, intArrayOf(19, 0, 0, 0), false))
        val calls = mutableListOf<String>()
        var flewTo = -1
        val ram = mutableMapOf<Long, Byte>()
        /** ROM bytes a test lays out (a fly spot list). */
        val rom = mutableMapOf<Long, ByteArray>()
        /** sRegionMap as the warp saw it. */
        var pinnedTo = -1L
        /** [FlyWithoutMove]'s state: the flags set, the HM in the bag, the slots that can learn it. */
        val flags = mutableSetOf<Int>()
        var hasHm = false
        val learns = mutableSetOf<Int>()
        /** By species ([FlyWithoutMove.bySpecies]): the species that can learn it, and the way's own badge. */
        val learnSpecies = mutableSetOf<Int>()
        var secondBadge = false
        /** The player's map section, and the region of a map section: from 0x60 on another one (3). */
        var here = 0x58
        fun regionOfSection(sec: Int) = if (sec >= 0x60) 3 else 1
        /** Regions a game's Fly map can show besides the player's own ([FlyFns.regionOpen]). */
        val openRegions = mutableSetOf<Int>()

        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int): Long = when (fn) {
            fns.fieldControlsLocked -> if (locked) 1 else 0
            fly.flagGet -> if (a0 == fly.badgeFlag) (if (badge) 1 else 0)
                else if (a0 == fly.withoutMove?.badge) (if (secondBadge) 1 else 0)
                else { assertTrue("flag $a0", fly.withoutMove?.flags.orEmpty().contains(a0)); if (a0 in flags) 1 else 0 }
            fns.checkBagHasItem, fly.withoutMove?.checkBagHasItem -> { assertEquals(fly.withoutMove?.hmItem, a0); if (hasHm) 1 else 0 }
            fly.withoutMove?.canLearn -> if (fly.withoutMove!!.fieldMove >= 0) {
                // The game's own party-menu check: it looks at the bag itself.
                val w = fly.withoutMove!!
                if (w.wholeParty) { assertEquals(w.fieldMove, a0); if (hasHm) 1 else 0 }
                else {
                    assertEquals(w.fieldMove, a1)
                    val slot = (((a0.toLong() and 0xFFFFFFFFL) - p.party) / p.monStride).toInt()
                    if (hasHm && slot in learns) 1 else 0
                }
            } else if (fly.withoutMove?.bySpecies == true) {
                assertEquals(fly.flyMove, a1)
                if (a0 in learnSpecies) 1 else 0
            } else {
                assertEquals(fly.withoutMove?.hmItem, a1)
                val slot = (((a0.toLong() and 0xFFFFFFFFL) - p.party) / p.monStride).toInt()
                if (slot in learns) 0 else 1
            }
            fly.setUpFieldMoveFly -> if (outdoors) 1 else 0
            fly.getMapsecType -> when {
                a0 !in visited -> 1
                // The region byte keeps a game's GetMapsecType to the player's region (Super Emerald).
                fly.regionOnly != 0L && ram[fly.regionOnly] == 1.toByte() && regionOfSection(a0) != regionOfSection(here) -> 3
                else -> 2
            }
            fly.regionOf -> regionOfSection(a0).toLong()
            fly.regionOpen -> if (a0 == regionOfSection(here) || a0 in openRegions) 1 else 0
            fly.lockControls -> { calls += "lock"; locked = true; 1 }
            fly.unlockControls -> { calls += "unlock"; locked = false; 1 }
            fly.fadeScreen -> { calls += "fade $a0"; 0 }
            fly.setFlyWarpDestination -> {
                calls += "dest $a0"; flewTo = a0
                fly.regionMap?.let { pinnedTo = read(it.pointer, 4).foldIndexed(0L) { i, v, b -> v or ((b.toLong() and 0xFF) shl (8 * i)) } }
                0
            }
            p.getMonData -> {
                val off = ((a0.toLong() and 0xFFFFFFFFL) - p.party).toInt()
                assertEquals("a call past the start of a Pokémon", 0, off % p.monStride)
                val (pid, moves, egg) = party[off / p.monStride]
                when (a1) { 0 -> pid; in 13..16 -> moves[a1 - 13].toLong(); 45 -> if (egg) 1 else 0; SPECIES_FIELD -> 500L + off / p.monStride; else -> error("field $a1") }
            }
            else -> -1
        }

        override fun read(addr: Long, len: Int): ByteArray = when {
            addr == p.partyCount -> byteArrayOf(party.size.toByte())
            addr in rom -> rom.getValue(addr).copyOf(len)
            addr == fly.destinations -> ByteArray(len) { 1 } // every map section has a destination
            addr >= 0x08000000L -> ByteArray(len)
            else -> ByteArray(len) { ram[addr + it] ?: 0 }
        }

        override fun write(addr: Long, bytes: ByteArray): Boolean { bytes.forEachIndexed { i, b -> ram[addr + i] = b }; return true }
    }

    @Test
    fun `the visited towns and the Pokemon that knows Fly`() {
        val g = Game()
        val t = flyTargets(g.fns, busy = false, g = g)
        assertEquals(FlyResult.OK, t.result)
        assertEquals(listOf(0x58, 0x5B), t.destinations)
        assertEquals(1 to 0x222L, t.flyerSlot to t.flyerPersonality)
    }

    @Test
    fun `the party menu's checks, in its order`() {
        val g = Game()
        assertEquals(FlyResult.NOT_NOW, flyTargets(g.fns, busy = true, g = g).result)
        g.badge = false
        assertEquals(FlyResult.NO_BADGE, flyTargets(g.fns, false, g).result)
        g.badge = true; g.outdoors = false
        assertEquals(FlyResult.CANT_FLY_HERE, flyTargets(g.fns, false, g).result)
        g.outdoors = true
        g.party[1] = Triple(0x222L, intArrayOf(19, 0, 0, 0), true) // an egg doesn't fly
        assertEquals(FlyResult.NO_FLYER, flyTargets(g.fns, false, g).result)
        g.locked = true
        assertEquals(FlyResult.NOT_NOW, flyTargets(g.fns, false, g).result)
    }

    /** Unbound's party menu (CFRU's ONLY_CHECK_ITEM_FOR_HM_USAGE): Fly without the move, by its flags or the HM and a
     * Pokémon that can learn it. Its quick menu said "No one in your party knows FLY" while the game offered it (Discord). */
    @Test
    fun `a game that offers Fly without the move picks the Pokemon its party menu would`() {
        val g = Game { it.copy(withoutMove = FlyWithoutMove(listOf(0x152D, 0x16E4), 438, 0x089F3B6CL, CRC32().apply { update(ByteArray(32)) }.value)) }
        g.party[1] = Triple(0x222L, intArrayOf(33, 0, 0, 0), false) // nobody knows Fly
        g.party += Triple(0x333L, intArrayOf(33, 0, 0, 0), false)
        assertEquals(FlyResult.NO_FLYER, flyTargets(g.fns, false, g).result)
        // The HM alone: only a Pokémon that can learn it.
        g.hasHm = true
        assertEquals(FlyResult.NO_FLYER, flyTargets(g.fns, false, g).result)
        g.learns += 2
        assertEquals(2 to 0x333L, flyTargets(g.fns, false, g).let { it.flyerSlot to it.flyerPersonality })
        // The bought device: any Pokémon (the first), the HM not needed.
        g.hasHm = false
        g.flags += 0x152D
        assertEquals(0 to 0x111L, flyTargets(g.fns, false, g).let { it.flyerSlot to it.flyerPersonality })
        // One that knows it still goes first.
        g.party[1] = Triple(0x222L, intArrayOf(19, 0, 0, 0), false)
        assertEquals(1, flyTargets(g.fns, false, g).flyerSlot)
    }

    /** Lazarus's party menu: Fly for a Pokémon whose species can learn it (CanLearnTeachableMove), with its own badge flag
     * and the HM in the bag. Its quick menu said "No one in your party knows FLY" while the game offered it (Discord). */
    @Test
    fun `a game that asks by species, with a badge of its own`() {
        val g = Game {
            it.copy(withoutMove = FlyWithoutMove(
                emptyList(), 0x2AB, 0x08EE0000L, CRC32().apply { update(ByteArray(32)) }.value, bySpecies = true,
                speciesField = SPECIES_FIELD, badge = 0x86D, checkBagHasItem = 0x08EE0100L, checkBagHasItemCrc = CRC32().apply { update(ByteArray(32)) }.value,
            ))
        }
        g.party[1] = Triple(0x222L, intArrayOf(33, 0, 0, 0), false) // nobody knows Fly
        g.hasHm = true
        g.learnSpecies += 501 // slot 1's species
        assertEquals(FlyResult.NO_FLYER, flyTargets(g.fns, false, g).result) // its badge not yet
        g.secondBadge = true
        assertEquals(1 to 0x222L, flyTargets(g.fns, false, g).let { it.flyerSlot to it.flyerPersonality })
        g.hasHm = false
        assertEquals(FlyResult.NO_FLYER, flyTargets(g.fns, false, g).result)
    }

    /** Generation 3 Evolved's party menu: Fly by the HM in the bag and a species that can learn it, never by the move
     * known - a Pokémon that knows Fly doesn't fly without the HM, and doesn't go before one that can learn it. */
    @Test
    fun `a game that goes by the HM alone takes no knower first`() {
        val zero = CRC32().apply { update(ByteArray(32)) }.value
        val g = Game {
            it.copy(withoutMove = FlyWithoutMove(
                emptyList(), 0x2AB, 0x08EE0000L, zero, bySpecies = true, speciesField = SPECIES_FIELD,
                checkBagHasItem = 0x08EE0100L, checkBagHasItemCrc = zero, itemOnly = true,
            ))
        }
        // Slot 1 knows Fly, but there's no HM: nobody flies.
        assertEquals(FlyResult.NO_FLYER, flyTargets(g.fns, false, g).result)
        g.hasHm = true
        assertEquals(FlyResult.NO_FLYER, flyTargets(g.fns, false, g).result) // nobody's species can learn it
        g.learnSpecies += 500 // slot 0's species, ahead of the knower
        assertEquals(0 to 0x111L, flyTargets(g.fns, false, g).let { it.flyerSlot to it.flyerPersonality })
    }

    /** Super Emerald's party menu: its own check per Pokémon (the HM in the bag, then the move known or learnable). */
    @Test
    fun `a game whose own party-menu check answers per Pokemon`() {
        val zero = CRC32().apply { update(ByteArray(32)) }.value
        val g = Game { it.copy(withoutMove = FlyWithoutMove(emptyList(), 0x2AB, 0x08EE0000L, zero, itemOnly = true, fieldMove = 5)) }
        g.learns += 1 // the knower, as the game's check says
        assertEquals(FlyResult.NO_FLYER, flyTargets(g.fns, false, g).result) // no HM in the bag
        g.hasHm = true
        assertEquals(1 to 0x222L, flyTargets(g.fns, false, g).let { it.flyerSlot to it.flyerPersonality })
        g.learns.clear(); g.learns += 0
        assertEquals(0 to 0x111L, flyTargets(g.fns, false, g).let { it.flyerSlot to it.flyerPersonality })
    }

    /** Platinum Emerald's HM option: one answer for the whole party, then the first Pokémon that isn't an egg flies;
     * a Pokémon that knows Fly still goes first (the party menu's first pass). */
    @Test
    fun `a game whose HM option answers for the whole party`() {
        val zero = CRC32().apply { update(ByteArray(32)) }.value
        val g = Game { it.copy(withoutMove = FlyWithoutMove(emptyList(), 0x2AB, 0x08EE0000L, zero, fieldMove = 5, wholeParty = true)) }
        assertEquals(1 to 0x222L, flyTargets(g.fns, false, g).let { it.flyerSlot to it.flyerPersonality }) // the knower
        g.party[1] = Triple(0x222L, intArrayOf(33, 0, 0, 0), false)
        assertEquals(FlyResult.NO_FLYER, flyTargets(g.fns, false, g).result) // the option off / no HM
        g.hasHm = true
        g.party[0] = Triple(0x111L, intArrayOf(33, 45, 0, 0), true) // an egg is passed over
        assertEquals(1 to 0x222L, flyTargets(g.fns, false, g).let { it.flyerSlot to it.flyerPersonality })
    }

    /** Platinum Emerald's Fly map shows the player's region and those the save has opened (its L / R go through them). */
    @Test
    fun `a game whose Fly map shows the regions the save has opened`() {
        val g = Game { it.copy(regionOf = 0x08EE0200L, regionOpen = 0x08EE0300L) }
        g.visited += 0x60 // a town of the other region
        assertEquals(listOf(0x58, 0x5B), flyTargets(g.fns, false, g).destinations) // the other region not opened
        g.here = 0x60
        val t = flyTargets(g.fns, false, g)
        assertEquals(listOf(0x60), t.destinations)
        assertEquals(FlyResult.FAILED, flyStart(g.fns, 0x58, t, false, g)) // not on this region's map
        g.openRegions += 1
        assertEquals(listOf(0x58, 0x5B, 0x60), flyTargets(g.fns, false, g).destinations)
        assertEquals(FlyResult.OK, flyStart(g.fns, 0x58, t, false, g))
    }

    /** Super Emerald's GetMapsecType keeps to the player's region while a byte is set: set around FLY's calls, put back. */
    @Test
    fun `a game's region byte is set around the calls and put back`() {
        val g = Game { it.copy(regionOnly = 0x02034260L) }
        g.visited += 0x60
        g.ram[0x02034260L] = 0 // as the game leaves it on the field, where every visited town would count
        assertEquals(listOf(0x58, 0x5B), flyTargets(g.fns, false, g).destinations) // FLY sets it: the player's region
        assertEquals(0.toByte(), g.ram[0x02034260L])
        g.here = 0x60
        assertEquals(listOf(0x60), flyTargets(g.fns, false, g).destinations)
    }

    /** Generation 3 Evolved v1.0.17 / v1.0.22 / v1.0.26 / v1.1.7: each build's table finds its PC and FLY code in its own ROM only. */
    @Test
    fun `Generation 3 Evolved's PC and FLY tables match their own builds`() {
        val builds = listOf(
            "Pokemon Generation 3 Evolved (v1.0.17).gba" to NATIVE_GEN3_EVOLVED_V1_0_17,
            "Pokemon Generation 3 Evolved (v1.0.22).gba" to NATIVE_GEN3_EVOLVED,
            "Pokemon Generation 3 Evolved (v1.0.26).gba" to NATIVE_GEN3_EVOLVED_V1_0_26,
            "Pokemon Generation 3 Evolved (v1.1.7).gba" to NATIVE_GEN3_EVOLVED_V1_1_7,
        )
        var found = 0
        for ((name, _) in builds) {
            val b = File(RETAIL_ROM_DIR + name).takeIf { it.isFile }?.readBytes() ?: continue
            found++
            val r = { a: Long, n: Int -> b.copyOfRange((a - 0x08000000).toInt(), (a - 0x08000000).toInt() + n) }
            for ((other, cfg) in builds) {
                val t = fieldItemsForGame(GameKind.GEN3_EVOLVED, "BPRE", 0, cfg.fieldItems)!!
                val mine = other == name
                assertEquals("$other's table in $name", mine, fieldItemCodeMatches(t, r) && flyCodeMatches(t.fly!!, r) && pcCodeMatches(t.pc!!, r))
                if (!mine) continue
                val support = fieldItemSupport(t, r)!!
                assertTrue(name, support.canFly && support.canPc && !support.canFlight)
                assertFalse(name, support.canTake || support.canUse(86) || support.canGive(13))
                assertTrue(name, t.fly!!.withoutMove!!.itemOnly)
                // sMapHealLocations: Kanto's towns (Pallet 0x59 ... ) have their heal locations, 20 on.
                assertEquals(name, listOf(37, 0, 20), r(t.fly!!.destinations + 0x59 * 3, 3).map { it.toInt() and 0xFF })
            }
        }
        assumeTrue("no Generation 3 Evolved ROM in $RETAIL_ROM_DIR", found > 0)
    }

    /** Platinum Emerald v0.52.1 / v0.54.8 and Super Emerald v1.8: each build's table finds its PC and FLY code in its own ROM only. */
    @Test
    fun `Platinum Emerald's and Super Emerald's PC and FLY tables match their own builds`() {
        val builds = listOf(
            Triple("Pokemon Platinum Emerald (v0.52.1).gba", NATIVE_PLATINUM_EMERALD, GameKind.PLATINUM_EMERALD),
            Triple("Pokemon Platinum Emerald (v0.54.8).gba", NATIVE_PLATINUM_EMERALD_V0_54_8, GameKind.PLATINUM_EMERALD),
            Triple("Pokemon Super Emerald (v1.8).gba", NATIVE_SUPER_EMERALD, GameKind.SUPER_EMERALD),
        )
        var found = 0
        for ((name, _, _) in builds) {
            val b = File(RETAIL_ROM_DIR + name).takeIf { it.isFile }?.readBytes() ?: continue
            found++
            val r = { a: Long, n: Int -> b.copyOfRange((a - 0x08000000).toInt(), (a - 0x08000000).toInt() + n) }
            for ((other, cfg, kind) in builds) {
                val t = fieldItemsForGame(kind, "BPEE", 0, cfg.fieldItems)!!
                val mine = other == name
                assertEquals("$other's table in $name", mine, fieldItemCodeMatches(t, r) && flyCodeMatches(t.fly!!, r) && pcCodeMatches(t.pc!!, r))
                if (!mine) continue
                val support = fieldItemSupport(t, r)!!
                assertTrue(name, support.canFly && support.canPc && !support.canFlight)
                assertFalse(name, support.canTake || support.canUse(86) || support.canGive(13))
                assertEquals(name, 5, t.fly!!.withoutMove!!.fieldMove)
                // sMapHealLocations: Petalburg (section 7) and Pallet Town (0x58) have their heal locations.
                assertEquals(name, 3, r(t.fly!!.destinations + 7 * 3 + 2, 1)[0].toInt())
                assertTrue(name, r(t.fly!!.destinations + 0x58 * 3 + 2, 1)[0].toInt() != 0)
            }
        }
        assumeTrue("no Platinum Emerald / Super Emerald ROM in $RETAIL_ROM_DIR", found > 0)
    }

    @Test
    fun `flying locks the field, fades to black, then hands the game the Fly map's choice`() {
        val g = Game()
        val t = flyTargets(g.fns, false, g)
        assertEquals(FlyResult.OK, flyStart(g.fns, 0x5B, t, false, g))
        assertEquals(listOf("lock", "fade 1"), g.calls)
        assertTrue(flyFinish(g.fns, 0x5B, t, g))
        assertEquals(0x5B, g.flewTo)
        // The cut-in's Pokémon: the one that knows Fly, under gPartyMenu.slotId.
        assertEquals(1, g.read(g.fly.partyMenuSlotId, 1)[0].toInt())
    }

    @Test
    fun `a game's own spot list picks the towns, and the region map is pinned only for the warp`() {
        val pin = RegionMapPin(pointer = 0x020399D4L, regionOffset = 0x479B, scratch = 0x0203FFF0L)
        val g = Game { it.copy(spots = FlySpots(0x09FE6694L, 3, 10), regionMap = pin) }
        // Three spots: PALLET TOWN, VIRIDIAN CITY, CERULEAN CITY (Unbound's list shape: the section, then its map).
        g.rom[0x09FE6694L] = ByteArray(30).also { it[0] = 0x58; it[10] = 0x59; it[20] = 0x5B }
        g.write(pin.pointer, byteArrayOf(0x11, 0x22, 0x33, 0x44))   // whatever was there
        g.write(pin.scratch, byteArrayOf(7))
        val t = flyTargets(g.fns, false, g)
        assertEquals(listOf(0x58, 0x5B), t.destinations)   // VIRIDIAN not visited
        assertEquals(FlyResult.FAILED, flyStart(g.fns, 0x5C, t, false, g))   // not in the list
        assertEquals(FlyResult.OK, flyStart(g.fns, 0x5B, t, false, g))
        assertTrue(flyFinish(g.fns, 0x5B, t, g))
        // During the warp the region byte the game reads (pointer + 0x479B) was the scratch byte, 0; after, as it was.
        assertEquals(pin.scratch - pin.regionOffset, g.pinnedTo)
        assertEquals(0, g.read(pin.scratch, 1)[0].toInt())
        assertEquals(listOf(0x11, 0x22, 0x33, 0x44), g.read(pin.pointer, 4).map { it.toInt() })
    }

    @Test
    fun `a town not visited, or a party that changed, doesn't fly`() {
        val g = Game()
        val t = flyTargets(g.fns, false, g)
        assertEquals(FlyResult.FAILED, flyStart(g.fns, 0x59, t, false, g)) // VIRIDIAN: not visited
        g.party[1] = Triple(0x999L, intArrayOf(19, 0, 0, 0), false)
        assertEquals(FlyResult.NO_FLYER, flyStart(g.fns, 0x5B, t, false, g))
        assertTrue(g.calls.isEmpty())
    }

    @Test
    fun `the game leaving the field during the fade stops the flight, and nothing is touched`() {
        val g = Game()
        val t = flyTargets(g.fns, false, g)
        assertEquals(FlyResult.OK, flyStart(g.fns, 0x5B, t, false, g))
        assertFalse(flyFinish(g.fns, 0x5B, t, g, leftField = true))
        // No warp, no party cursor, no fade back: the screen that took over brings the field back itself.
        assertEquals(listOf("lock", "fade 1"), g.calls)
        assertEquals(-1, g.flewTo)
        assertTrue(g.ram.isEmpty())
    }

    @Test
    fun `a second step that can't go on hands the field back`() {
        val g = Game()
        val t = flyTargets(g.fns, false, g)
        flyStart(g.fns, 0x5B, t, false, g)
        val broken = g.fns.copy(fly = g.fly.copy(setFlyWarpDestination = 0x0BADL))
        assertFalse(flyFinish(broken, 0x5B, t, g))
        assertEquals(listOf("lock", "fade 1", "fade 0", "unlock"), g.calls)
        assertFalse(g.locked)
    }

    @Test
    fun `each game's FLY code is where its table says, and nowhere else`() {
        val lg0 = File(RETAIL_ROM_DIR + "Pokemon - LeafGreen Version (USA).gba")
        if (lg0.isFile) assertTrue(flyCodeMatches(FLY_LEAFGREEN_REV0) { a, n -> lg0.readBytes().copyOfRange((a - 0x08000000).toInt(), (a - 0x08000000).toInt() + n) })
        val roms = listOf("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", "Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba",
            "Pokemon - Emerald Version (USA, Europe).gba").map { File(RETAIL_ROM_DIR + it) }
        assumeTrue(roms.all { it.isFile })
        val reads = roms.map { f -> f.readBytes().let { b -> { a: Long, n: Int -> b.copyOfRange((a - 0x08000000).toInt(), (a - 0x08000000).toInt() + n) } } }
        assertTrue(flyCodeMatches(FLY_FIRERED_REV1, reads[0]))
        assertFalse(flyCodeMatches(FLY_FIRERED_REV1, reads[1]))
        assertFalse(flyCodeMatches(FLY_FIRERED_REV1, reads[2]))
        assertTrue(fieldItemSupport(FIELD_ITEMS_FIRERED_REV1, reads[0])!!.canFly)
        assertTrue(flyCodeMatches(FLY_LEAFGREEN_REV1, reads[1]))
        assertTrue(flyCodeMatches(FLY_EMERALD, reads[2]))
        assertFalse(flyCodeMatches(FLY_EMERALD, reads[0]))
        // sMapHealLocations: LITTLEROOT TOWN is MAP_LITTLEROOT_TOWN (0.9), HEAL_LOCATION_LITTLEROOT_TOWN_BRENDANS_HOUSE_2F (1).
        assertEquals(listOf(0, 9, 1), reads[2](FLY_EMERALD.destinations, 3).map { it.toInt() })
        // Its towns are the first 16 sections, PETALBURG CITY (7) among them though its map is 0.0: {0, 0, heal 3}.
        val emeraldRows = reads[2](FLY_EMERALD.destinations, FLY_EMERALD.count * 3)
        assertEquals(listOf(0, 0, 3), emeraldRows.copyOfRange(7 * 3, 8 * 3).map { it.toInt() })
        assertEquals((0..15).toList(), flyLandingRows(emeraldRows, FLY_EMERALD.count))
        // sMapFlyDestinations: PALLET TOWN's entry is MAP_PALLET_TOWN (3.0) with HEAL_LOCATION_PALLET_TOWN (1).
        assertEquals(listOf(3, 0, 1), reads[0](FLY_FIRERED_REV1.destinations, 3).map { it.toInt() })
    }

    @Test
    fun `the ported and hack tables find FLY's code in their ROMs`() {
        fun read(name: String): ((Long, Int) -> ByteArray)? = File(RETAIL_ROM_DIR + name).takeIf { it.isFile }?.readBytes()
            ?.let { b -> { a: Long, n: Int -> b.copyOfRange((a - 0x08000000).toInt(), (a - 0x08000000).toInt() + n) } }
        val fr0 = FIELD_ITEMS_PORTS.getValue("BPRE0")
        // FireRed rev 0 (ported from rev 1), and the hacks on its code: Ultra Violet / Radical Red as they are, the
        // 16-bit map section ones through GET_MAPSEC_TYPE_U16; Unbound's jumps elsewhere and stays without.
        val cases = listOf(
            "Pokemon - FireRed Version (USA).gba" to fr0.fly!!,
            "Pokemon Ultra Violet (v1.22).gba" to fr0.fly!!,
            "Pokemon Radical Red (v4.1).gba" to fieldItemsForGame(GameKind.RADICAL_RED, "BPRE", 0)!!.fly!!,
            "Pokemon Gaia (v3.2).gba" to fieldItemsForGame(GameKind.GAIA, "BPRE", 0)!!.fly!!,
            "Pokemon Amethyst (v1.4.1).gba" to fieldItemsForGame(GameKind.AMETHYST, "BPRE", 0)!!.fly!!,
            "Pokemon Amethyst (v1.4.3).gba" to fieldItemsForGame(GameKind.AMETHYST, "BPRE", 0)!!.fly!!,
            "Pokemon Orange Islands (Beta 5.7).gba" to fieldItemsForGame(GameKind.ORANGE_ISLANDS, "BPRE", 0)!!.fly!!,
        )
        val more = listOf(
            "Pokemon - Ruby Version (USA, Europe) (Rev 1).gba" to FLY_RUBY,
            "Pokemon - Ruby Version (USA, Europe) (Rev 2).gba" to FLY_RUBY,
            "Pokemon - Sapphire Version (USA, Europe) (Rev 1).gba" to FLY_SAPPHIRE,
            "Pokemon - Sapphire Version (USA, Europe) (Rev 2).gba" to FLY_SAPPHIRE,
            "Pokemon Glazed (v9.2.0).gba" to FIELD_ITEMS_GLAZED.fly!!,
        )
        for ((name, fly) in cases + more) read(name)?.let { assertTrue(name, flyCodeMatches(fly, it)) }
        read("Pokemon - Ruby Version (USA, Europe) (Rev 1).gba")?.let { assertFalse(flyCodeMatches(FLY_SAPPHIRE, it)) }
        // The expansion hacks: FLY / PC only - each whole table matches, and the bag keeps no actions.
        for ((name, kind) in listOf("Pokemon Heart and Soul (v2.0.6).gba" to GameKind.HEART_AND_SOUL,
                "Pokemon Emerald Imperium (v1.3.1).gba" to GameKind.IMPERIUM,
                "Pokemon Lazarus (v2.0).gba" to GameKind.LAZARUS,
                "Pokemon SoulGold (v1.1.4).gba" to GameKind.SOULGOLD, "Pokemon SoulGold (v1.2).gba" to GameKind.SOULGOLD,
                "Pokemon SoulGold (v1.2) (Alt 1).gba" to GameKind.SOULGOLD,
                "Pokemon SoulGold (v1.2) (Alt 2).gba" to GameKind.SOULGOLD,
                "Pokemon SoulGold (v1.2.1).gba" to GameKind.SOULGOLD,
                "Pokemon SoulGold (v1.2.1) (Alt 1).gba" to GameKind.SOULGOLD)) read(name)?.let { r ->
            // Exactly one candidate's code is in the ROM (SoulGold's builds share the kind).
            val matching = fieldItemsCandidatesForGame(kind, "BPEE", 0).filter { fieldItemCodeMatches(it, r) && flyCodeMatches(it.fly!!, r) }
            assertEquals(name, 1, matching.size)
            val t = matching.single()
            assertTrue(fieldItemCodeMatches(t, r))
            assertTrue(flyCodeMatches(t.fly!!, r))
            assertTrue(pcCodeMatches(t.pc!!, r))
            val support = fieldItemSupport(t, r)!!
            assertTrue(support.canFly && support.canPc)
            if (kind == GameKind.HEART_AND_SOUL) {
                assertTrue(support.canTake && support.canUse(28) && support.canUse(114) && !support.canUse(86))
            } else {
                assertFalse(support.canTake || support.canUse(86) || support.canGive(13))
            }
            // SoulGold: its Repels on the spot (GitHub #242), 100 / 200 / 250 steps from its own gItemsInfo.
            if (kind == GameKind.SOULGOLD) {
                assertEquals(name, listOf(100, 200, 250), SOULGOLD_REPEL_ITEMS.sorted().map {
                    r(t.items + it * t.itemSize + t.itemParamOff, 1)[0].toInt() and 0xFF
                })
                assertTrue(name, SOULGOLD_REPEL_ITEMS.all { support.canUse(it) && !support.picksMon(it) })
            }
        }
        // Unbound: its own GetMapsecType / SetFlyWarpDestination (flyUnbound), and its 27 Borrius spots from Frozen Heights.
        for (name in listOf("Pokemon Unbound (v2.1.1.1).gba", "Pokemon Unbound (v2.1.1.1) (French).gba",
            "Pokemon Unbound (v2.1.1.1) (German v2.1.3).gba", "Pokemon Unbound (v2.1.1.1) (Spanish v1.25).gba", "Pokemon Unbound (v2.1.1.1) (ZA Megas v1.2).gba")) read(name)?.let { r ->
            val ub = fieldItemsForGame(GameKind.UNBOUND, "BPRE", 0)!!.fly!!
            assertTrue(name, flyCodeMatches(ub, r))
            assertFalse(name, flyCodeMatches(fr0.fly!!, r))
            val spots = r(ub.spots!!.addr, ub.spots!!.count * ub.spots!!.stride)
            assertEquals(0x58, spots[0].toInt() and 0xFF)
            assertEquals(listOf(66, 3), listOf(spots[2].toInt(), spots[3].toInt()))   // MAP 3.66
        }
        read("Pokemon Gaia (v3.2).gba")?.let { assertFalse("only with the patch allowed", flyCodeMatches(fr0.fly!!, it)) }
    }

    @Test
    fun `Emerald warps by heal location, Littleroot by the player's gender`() {
        val calls = mutableListOf<String>()
        val h = FLY_EMERALD.healWarp!!
        val g = object : GameCalls {
            var female = false
            override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int): Long {
                when (fn) { h.toHealLocation -> calls += "heal $a0"; h.toMapWarp -> calls += "warp $a0.$a1 $a2"; h.returnToField -> calls += "field" }
                return 0
            }
            override fun read(addr: Long, len: Int): ByteArray = when (addr) {
                h.saveBlock2Ptr -> byteArrayOf(0x00, 0x00, 0x02, 0x02) // 0x02020000
                0x02020008L -> byteArrayOf(if (female) 1 else 0)
                FLY_EMERALD.destinations -> byteArrayOf(0, 9, 1)
                FLY_EMERALD.destinations + 11 * 3 -> byteArrayOf(0, 4, 7) // FORTREE CITY
                FLY_EMERALD.destinations + 6 * 3 -> byteArrayOf(0, 13, 0) // PACIFIDLOG: no heal location in this fake
                else -> ByteArray(len)
            }
            override fun write(addr: Long, bytes: ByteArray) = true
        }
        val fns = FIELD_ITEMS_EMERALD
        val t = FlyTargets(FlyResult.OK, emptyList(), 3, 0)
        for (m in listOf(11, 0, 15, 58, 6)) assertTrue(flyFinish(fns, m, t, g))
        g.female = true
        assertTrue(flyFinish(fns, 0, t, g))
        assertEquals(
            listOf("heal 7", "field", "heal 12", "field", "heal 11", "field", "heal 22", "field", "warp 0.13 -1", "field", "heal 13", "field"),
            calls,
        )
    }

    // A SoulGold player's report: FLY said nobody knew it. Its struct Pokemon is 96 bytes, and the search stepped 100.
    @Test fun aFlyerPastTheLeadIsFoundAtTheGamesOwnStride() {
        val g = Game(stride = 96)
        val t = flyTargets(g.fns, busy = false, g)
        assertEquals(FlyResult.OK, t.result)
        assertEquals(1, t.flyerSlot)
    }

    @Test fun everySoulGoldBuildSteps96() {
        for (f in listOf(FIELD_ITEMS_SOULGOLD, FIELD_ITEMS_SOULGOLD_V1_2, FIELD_ITEMS_SOULGOLD_V1_2B, FIELD_ITEMS_SOULGOLD_V1_2C, FIELD_ITEMS_SOULGOLD_V1_2_1)) {
            assertEquals(NATIVE_SOULGOLD.monStride, f.party!!.monStride)
        }
    }

    @Test
    fun landingRowsGoByTheHealByteAlone() {
        // sMapHealLocations' shape (Emerald, Ruby, Sapphire, Quetzal): Littleroot {1, 0, heal 1}, Petalburg at map group 0
        // num 0 {0, 0, heal 3}, Route 101 {0, 16, heal 0}, an unused row {0, 0, 0}, Ever Grande {0, 15, heal 11}.
        val table = byteArrayOf(1, 0, 1, 0, 0, 3, 0, 16, 0, 0, 0, 0, 0, 15, 11)
        assertEquals(listOf(0, 1, 4), flyLandingRows(table, 5))
        // A heal location past 0x7F still counts; a table cut short reads only its whole rows.
        assertEquals(listOf(0), flyLandingRows(byteArrayOf(3, 0, 0x90.toByte(), 0, 0), 2))
    }
}
