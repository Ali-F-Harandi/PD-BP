package com.pokedaisy.app.companion.data

import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** The gameplay helpers in SoulGold v1.2.1, each checked against its ROM's own code: LEVEL CAP, QUICK HATCH, WILD PIN, LAST BALL. */
class SoulGoldHelpersTest {
    private val cfg = NATIVE_SOULGOLD_V1_2_1
    private var savedConfig: NativeConfig? = null
    private lateinit var savedReader: MemoryReader

    @Before fun setUp() {
        savedConfig = activeNativeConfig
        savedReader = PokedexSource.reader
        activeGame = GameKind.SOULGOLD
        soulGoldV12 = true
        romLanguage = 'E'
    }

    @After fun tearDown() {
        activeNativeConfig = savedConfig
        activeUnmarkedNativeConfig = null
        PokedexSource.reader = savedReader
        soulGoldV12 = false
        PokedexSource.romChanged()
    }

    private val path = listOf("Pokemon SoulGold (v1.2.1).gba", "Pokemon SoulGold (v1.2.1) (Alt 1).gba").map { RETAIL_ROM_DIR + it }
        .firstOrNull { java.io.File(it).isFile }

    private fun rom(): MemoryReader {
        assumeTrue("SoulGold v1.2.1 ROM not found", path != null)
        val rom = RomFileReader.load(path!!)!!
        PokedexSource.reader = rom
        PokedexSource.romChanged()
        activeNativeConfig = cfg
        return rom
    }

    private fun half(b: ByteArray, i: Int) = u16le(b, i * 2)

    @Test fun `LEVEL CAP - getexp's two checks at the cap or past it`() {
        val rom = rom()
        val found = LevelCap.find(path!!.toPath())!!
        assertEquals(listOf(0x080B726CL to false, 0x080B6DECL to true), found.sites.map { it.addr to it.skipsOnEqual })
        val w = LevelCap.writes(found, 14)
        // cmp r0, #14; bcc (on with the win only below it) and cmp r3, #14; bcs (no further step at it).
        assertArrayEquals(byteArrayOf(14, 0x28, 0x00, 0xD3.toByte()), w[0].value)
        assertArrayEquals(byteArrayOf(14, 0x2B, 0x65, 0xD2.toByte()), w[1].value)
        for (x in w) assertArrayEquals(x.expect, rom.readCoreMemory(x.addr, 4))
    }

    /** The cap follows the guide's next boss: Falkner's best, on the save every build of v1.2 was captured with. */
    @Test fun `LEVEL CAP - the next boss's top level`() {
        rom()
        val cap = LevelCap.next(buildSnapshotView(decodeNative("soulgold_v121", cfg)))
        println("cap $cap")
        assertNotNull(cap)
    }

    /** TryProduceOrHatchEgg: `ldr r3, =off; add r4, r12; ++*r4; cmp #127; bhi`, then fields 55, 4 and 40 of 96-byte records. */
    @Test fun `QUICK HATCH - the game's own step counter and fields`() {
        val rom = rom()
        val code = rom.readCoreMemory(0x08118430L, 0x70)
        assertEquals(SOULGOLD_DAYCARE_STEP_COUNTER, u32le(rom.readCoreMemory(0x08118514L, 4), 0).toInt())
        assertEquals(cfg.saveBlock1Ptr, u32le(rom.readCoreMemory(0x08118500L, 4), 0))
        assertEquals(listOf(0x6823, 0x3301, 0x6023, 0x2B7F), (3..6).map { half(code, it) })
        val p = FIELD_ITEMS_SOULGOLD_V1_2_1.party!!
        assertEquals(listOf(0x2100 or p.isEggField, 0x2104, 0x2100 or p.friendshipField), listOf(0x30, 0x3C, 0x48).map { half(code, it / 2) })
        assertEquals(0x3400 or p.monStride, half(code, 0x6C / 2))
        assertEquals(55 to 40, p.isEggField to p.friendshipField)
        activeUnmarkedNativeConfig = cfg
        assertEquals(SOULGOLD_DAYCARE_STEP_COUNTER, runningQuickHatchCounterOff(GameKind.SOULGOLD, "BPEE"))
        // Its older builds weren't at hand to check.
        activeUnmarkedNativeConfig = NATIVE_SOULGOLD_V1_2
        assertNull(runningQuickHatchCounterOff(GameKind.SOULGOLD, "BPEE"))
        // The others' fields are as they were.
        assertEquals(32, FIELD_ITEMS_EMERALD.party!!.friendshipField)
        assertEquals(39, FIELD_ITEMS_HEART_AND_SOUL.party!!.friendshipField)
    }

    /** The same HATCH on a pretend game with SoulGold's 96-byte records and field ids: the picked Egg's cycles, then the u32 counter. */
    @Test fun `QUICK HATCH - the picked Egg, by the game's record size`() {
        val zero = java.util.zip.CRC32().apply { update(ByteArray(32)) }.value
        val real = FIELD_ITEMS_SOULGOLD_V1_2_1
        val p = real.party!!.copy(codeCrcs = real.party!!.codeCrcs.map { zero })
        val fns = real.copy(codeCrcs = real.codeCrcs.map { zero }, party = p)
        val base = 0x02021000L
        val cycles = intArrayOf(70, 9, 12) // a Pokemon's friendship, then two Eggs' cycles
        val ram = mutableMapOf<Long, Byte>()
        val g = object : GameCalls {
            private fun slot(a: Int): Int {
                val off = (a.toLong() and 0xFFFFFFFFL) - p.party
                assertEquals(0L, off % 96)
                return (off / 96).toInt()
            }
            override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int): Long = when (fn) {
                fns.fieldControlsLocked -> 0
                p.getMonData -> when (a1) {
                    0 -> slot(a0) + 1L
                    4 -> 0
                    40 -> cycles[slot(a0)].toLong()
                    55 -> if (slot(a0) > 0) 1 else 0
                    else -> error("field $a1")
                }
                p.setMonData -> { assertEquals(40, a1); cycles[slot(a0)] = read(a2.toLong() and 0xFFFFFFFFL, 1)[0].toInt(); 0 }
                else -> -1
            }
            override fun read(addr: Long, len: Int) =
                if (addr == p.partyCount) byteArrayOf(3) else ByteArray(len) { if (addr >= 0x08000000L) 0 else ram[addr + it] ?: 0 }
            override fun write(addr: Long, bytes: ByteArray): Boolean { bytes.forEachIndexed { i, b -> ram[addr + i] = b }; return true }
        }
        g.write(cfg.saveBlock1Ptr, byteArrayOf(0x00, 0x10, 0x02, 0x02))
        g.write(base + SOULGOLD_DAYCARE_STEP_COUNTER, byteArrayOf(0x3D, 0, 0, 0))
        fun hatch(slot: Int) = hatchSoon(fns, cfg.saveBlock1Ptr, false, SOULGOLD_DAYCARE_STEP_COUNTER, slot, slot + 1L, false, g)
        assertEquals(HatchResult.NOT_EGG, hatch(0))
        assertEquals(HatchResult.HATCHING, hatch(2))
        assertEquals(listOf(70, 9, 0), cycles.toList())
        // Past 127, the most SoulGold's own check lets it count to.
        assertTrue(u32le(g.read(base + SOULGOLD_DAYCARE_STEP_COUNTER, 4), 0) >= 127)
    }

    /** Every ball and hidden item of every map: an item the game has, each with a flag of its own in the save's array. */
    @Test fun `AREA map - the item balls and hidden items`() {
        val rom = rom()
        val t = AREA_MAP_TABLES[java.util.zip.CRC32().apply { update(java.io.File(path!!).readBytes()) }.value]!!
        val read = { a: Long, n: Int -> rom.readCoreMemory(a, n) }
        val all = t.mapGroupSizes.flatMapIndexed { g, n -> (0 until n).flatMap { AreaMarkers.read(t, AreaMap.MapId(g, it), read) } }
        val (hidden, balls) = all.partition { it.kind == AreaMarkers.Kind.HIDDEN }
        assertEquals(56, hidden.size)
        assertTrue("${balls.size} balls", balls.size >= 300)
        for (m in all) assertTrue("$m", m.item in itemNamesSoulGold && m.flag in 1 until cfg.guideTables!!.flagBytes * 8)
        assertEquals(hidden.size, hidden.map { it.flag }.toSet().size)
        assertTrue(hidden.none { h -> balls.any { it.flag == h.flag } })
        // Two of them by name, off the first routes.
        assertEquals("Stardust", itemNamesSoulGold[hidden.first { it.flag == 502 }.item])
        assertEquals("Rare Candy", itemNamesSoulGold[hidden.first { it.flag == 508 }.item])
        // The pickup code itself: ldr word; lsls #8; lsrs #19; + 500, and the item its low 11 bits.
        val code = rom.readCoreMemory(0x0814F520L, 0x18)
        assertEquals(listOf(0x6890, 0x0200, 0x0CC0), (0..2).map { half(code, it) })
        assertEquals(500, (half(code, 4) and 0xFF) + (half(code, 5) and 0xFF))
        assertEquals(listOf(0x0552, 0x0D52), listOf(half(code, 10), half(code, 11)))
    }

    /** The older builds pack a hidden item's word the same way, and share one item ball script each: real items, a flag each. */
    @Test fun `AREA map - the older builds' item balls and hidden items`() {
        var checked = 0
        for (name in listOf("(v1.1.4)", "(v1.2)", "(v1.2) (Alt 1)", "(v1.2) (Alt 2)")) {
            val file = java.io.File(RETAIL_ROM_DIR + "Pokemon SoulGold $name.gba")
            if (!file.isFile) continue
            checked++
            val rom = RomFileReader.load(file.path)!!
            val t = AREA_MAP_TABLES[java.util.zip.CRC32().apply { update(file.readBytes()) }.value]!!
            assertTrue(name, t.hiddenPacked)
            val read = { a: Long, n: Int -> rom.readCoreMemory(a, n) }
            val all = t.mapGroupSizes.flatMapIndexed { g, n -> (0 until n).flatMap { AreaMarkers.read(t, AreaMap.MapId(g, it), read) } }
            val (hidden, balls) = all.partition { it.kind == AreaMarkers.Kind.HIDDEN }
            println("$name: ${hidden.size} hidden, ${balls.size} balls")
            assertTrue("$name ${hidden.size}", hidden.size >= 50)
            assertTrue("$name ${balls.size}", balls.size >= 250)
            for (m in all) assertTrue("$name $m", m.item in itemNamesSoulGold && m.flag in 1 until cfg.guideTables!!.flagBytes * 8)
            assertEquals(name, hidden.size, hidden.map { it.flag }.toSet().size)
            assertTrue(name, hidden.none { h -> balls.any { it.flag == h.flag } })
            assertEquals(name, "Stardust", itemNamesSoulGold[hidden.first { it.flag == 502 }.item])
            assertEquals(name, "Rare Candy", itemNamesSoulGold[hidden.first { it.flag == 508 }.item])
        }
        assumeTrue("no older SoulGold ROM", checked > 0)
    }

    @Test fun `WILD PIN - a Route 29 species goes in every time of day's table`() {
        rom()
        val t = cfg.guideTables!!
        assertTrue(WildPin.offered(t))
        val sets = (0..60).asSequence().flatMap { g -> (0..60).asSequence().map { g to it } }
            .map { (g, n) -> Triple(g, n, GuideRomSource.pinSlotSets(t, WildPin.Method.LAND, g, n)) }.first { it.third.size > 1 }
        val slots = sets.third
        val species = u16le(PokedexSource.reader.readCoreMemory(slots[0].addr, 4), 2)
        println("pin ${sets.first}.${sets.second} ${slots.map { it.addr.toString(16) to it.slotCount }} species $species ${speciesName(species)}")
        val pin = WildPin.pin(species, sets.first, sets.second, 0, slots)!!
        assertEquals(slots.map { it.addr.toInt() }, pin.blocks.map { it.addr })
    }

    @Test fun `LAST BALL - the throw's functions`() {
        rom()
        val found = BattleBall.find(path!!.toPath(), cfg.completeWhenChoseItem, cfg.battlerControllerFuncs)
        println("ball $found")
        assertNotNull(found)
    }
}
