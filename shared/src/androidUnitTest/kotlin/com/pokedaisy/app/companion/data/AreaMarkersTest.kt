package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.AreaMap.MapId
import com.pokedaisy.app.companion.data.AreaMarkers.Kind
import com.pokedaisy.app.companion.data.AreaMarkers.Marker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The item balls and hidden items of a map's events, read from a synthetic ROM: nothing from a real game. */
class AreaMarkersTest {
    private class Obj(val x: Int, val y: Int, val script: Long, val word0E: Int, val flag: Int)
    private class Bg(val x: Int, val y: Int, val kind: Int, val word: Long)

    /** A 64 KB ROM at 0x08000000 with one 20 x 15 map (group 0, number 0): header +0x400, layout +0x440, events +0x460,
     * object events +0x500, background events +0x1000, two classic ball scripts at +0x2000 and +0x2100. */
    private class FakeRom(
        objs: List<Obj> = emptyList(),
        bgs: List<Bg> = emptyList(),
        objCount: Int = objs.size,
        objPtr: Long = BASE + OBJS,
        eventsPtr: Long = BASE + EVENTS,
        bgPtr: Long = BASE + BGS,
        itemBallScript: Long = 0,
        hiddenFlagBase: Int = -1,
        hiddenIdWide: Boolean = false,
        groundBalls: Boolean = false,
        hiddenPacked: Boolean = false,
        script: IntArray? = null,
    ) {
        val bytes = ByteArray(0x10000)
        val tables = AreaMapTables(
            mapGroups = BASE + 0x100, mapGroupSizes = listOf(1), primaryTiles = 512, primaryMetatiles = 512, primaryPalettes = 6,
            itemBallScript = itemBallScript, hiddenFlagBase = hiddenFlagBase, hiddenIdWide = hiddenIdWide, groundBalls = groundBalls,
            hiddenPacked = hiddenPacked,
        )
        val read: (Long, Int) -> ByteArray = { a, n -> bytes.copyOfRange((a - BASE).toInt(), (a - BASE).toInt() + n) }

        init {
            put32(0x100, BASE + 0x200)
            put32(0x200, BASE + HEADER)
            put32(HEADER, BASE + LAYOUT)
            put32(HEADER + 4, eventsPtr)
            put32(LAYOUT, W.toLong())
            put32(LAYOUT + 4, H.toLong())
            for (o in intArrayOf(0xC, 0x10, 0x14)) put32(LAYOUT + o, BASE + 0x8000)
            bytes[EVENTS] = objCount.toByte()
            bytes[EVENTS + 3] = bgs.size.toByte()
            put32(EVENTS + 4, objPtr)
            put32(EVENTS + 0x10, bgPtr)
            objs.forEachIndexed { i, o ->
                val at = OBJS + 24 * i
                put16(at + 4, o.x); put16(at + 6, o.y)
                put16(at + 0xE, o.word0E)
                put32(at + 0x10, o.script)
                put16(at + 0x14, o.flag)
            }
            bgs.forEachIndexed { i, b ->
                val at = BGS + 12 * i
                put16(at, b.x); put16(at + 2, b.y)
                bytes[at + 5] = b.kind.toByte()
                put32(at + 8, b.word)
            }
            classicBall(SCRIPT, 0x0D)
            classicBall(SCRIPT + 0x100, 0x0E)
            script?.forEachIndexed { i, b -> bytes[SCRIPT + 0x200 + i] = b.toByte() }
        }

        /** setvar 0x8000 item; setvar 0x8001 1; callstd 1. */
        private fun classicBall(at: Int, item: Int) {
            val s = intArrayOf(0x1A, 0, 0x80, item and 0xFF, item shr 8, 0x1A, 1, 0x80, 1, 0, 0x09, 0x01)
            s.forEachIndexed { i, b -> bytes[at + i] = b.toByte() }
        }

        private fun put16(o: Int, v: Int) { bytes[o] = v.toByte(); bytes[o + 1] = (v shr 8).toByte() }
        private fun put32(o: Int, v: Long) { for (k in 0..3) bytes[o + k] = (v shr (8 * k)).toByte() }

        companion object {
            const val BASE = 0x08000000L
            const val W = 20
            const val H = 15
            const val HEADER = 0x400
            const val LAYOUT = 0x440
            const val EVENTS = 0x460
            const val OBJS = 0x500
            const val BGS = 0x1000
            const val SCRIPT = 0x2000
        }
    }

    private val id = MapId(0, 0)
    private fun FakeRom.markers() = AreaMarkers.read(tables, id, read)
    private val classic = FakeRom.BASE + FakeRom.SCRIPT

    @Test fun `classic ball`() {
        val r = FakeRom(objs = listOf(Obj(3, 4, classic, 0, 0x3E8)))
        assertEquals(listOf(Marker(Kind.BALL, 3, 4, 0x0D, 0x3E8)), r.markers())
    }

    @Test fun `newer-style ball`() {
        val ball = Obj(5, 6, 0x08123456, 8, 0x500)
        assertEquals(listOf(Marker(Kind.BALL, 5, 6, 8, 0x500)), FakeRom(objs = listOf(ball), itemBallScript = 0x08123456).markers())
        assertTrue(FakeRom(objs = listOf(ball), itemBallScript = 0).markers().isEmpty())
    }

    @Test fun `berry tree is not a ball`() {
        val tree = Obj(5, 6, 0x08123456, 3, 0)
        assertTrue(FakeRom(objs = listOf(tree), itemBallScript = 0x08123456).markers().isEmpty())
    }

    @Test fun `hidden item, FireRed packing`() {
        val r = FakeRom(bgs = listOf(Bg(2, 3, 7, 0x0005_0021)), hiddenFlagBase = 1000, hiddenIdWide = false)
        assertEquals(listOf(Marker(Kind.HIDDEN, 2, 3, 0x21, 1005)), r.markers())
    }

    @Test fun `hidden item, Emerald packing`() {
        val r = FakeRom(bgs = listOf(Bg(2, 3, 7, 0x0014_0044)), hiddenFlagBase = 500, hiddenIdWide = true)
        assertEquals(listOf(Marker(Kind.HIDDEN, 2, 3, 0x44, 520)), r.markers())
    }

    /** SoulGold's word: item 0x8F, id 2, one of them (its first map's own). */
    @Test fun `hidden item, SoulGold's bit fields`() {
        fun at(word: Long) = FakeRom(bgs = listOf(Bg(2, 3, 7, word)), hiddenFlagBase = 500, hiddenPacked = true).markers()
        assertEquals(listOf(Marker(Kind.HIDDEN, 2, 3, 0x8F, 502)), at(0x0100_108F))
        assertEquals(listOf(Marker(Kind.HIDDEN, 2, 3, 0x7FF, 500 + 0x1FFF)), at(0x01FF_FFFF))
        // No quantity: a word that isn't packed that way (Emerald's item 0x44, id 0x14) says nothing rather than a wrong item.
        assertTrue(at(0x0014_0044).isEmpty())
    }

    @Test fun `wide id reads past the first byte`() {
        val r = FakeRom(bgs = listOf(Bg(2, 3, 7, 0x0102_0044)), hiddenFlagBase = 500, hiddenIdWide = true)
        assertEquals(500 + 0x102, r.markers().single().flag)
    }

    @Test fun `other background events are not hidden items`() {
        val r = FakeRom(bgs = listOf(Bg(2, 3, 0, 0x0005_0021), Bg(4, 4, 1, 0x0005_0021)), hiddenFlagBase = 1000)
        assertTrue(r.markers().isEmpty())
    }

    /** lock (as given); checkflag; goto_if_eq; setvar 0x8000 item; setvar 0x8001 1; callstd; [check]; setflag. */
    private fun groundScript(lock: List<Int>, item: Int, flag: Int, check: Boolean, setFlag: Int = flag): IntArray {
        val taken = listOf(0x06, 0x01, 0x00, 0x30, 0x00, 0x08)
        fun w(v: Int) = listOf(v and 0xFF, v shr 8)
        return (lock + 0x2B + w(flag) + taken + listOf(0x1A, 0x00, 0x80) + w(item) + listOf(0x1A, 0x01, 0x80, 1, 0, 0x09, 0) +
            (if (check) listOf(0x21, 0x07, 0x80, 0, 0) + taken else emptyList()) + 0x29 + w(setFlag)).toIntArray()
    }

    private fun ground(script: IntArray, on: Boolean = true, kind: Int = 0) = FakeRom(
        bgs = listOf(Bg(7, 8, kind, classic + 0x200), Bg(9, 9, 0, classic)), groundBalls = on, script = script,
    ).markers()

    @Test fun `a ball painted into the map, picked up through a sign`() {
        val ball = listOf(Marker(Kind.BALL, 7, 8, 0x253, 0x44))
        assertEquals(ball, ground(groundScript(listOf(0x69), 0x253, 0x44, check = false)))
        assertEquals(ball, ground(groundScript(emptyList(), 0x253, 0x44, check = true)))
        assertEquals(ball, ground(groundScript(listOf(0x6A, 0x5A), 0x253, 0x44, check = true)))
    }

    @Test fun `a sign is a ball only in a game known to paint them, and only when it sets the flag it checks`() {
        val script = groundScript(listOf(0x69), 0x253, 0x44, check = false)
        assertTrue(ground(script, on = false).isEmpty())
        assertTrue(ground(script, kind = 7).none { it.kind == Kind.BALL })
        assertTrue(ground(groundScript(listOf(0x69), 0x253, 0x44, check = false, setFlag = 0x45)).isEmpty())
        assertTrue(ground(groundScript(listOf(0x69), 0, 0x44, check = false)).isEmpty())
    }

    @Test fun `coins skipped`() {
        val r = FakeRom(bgs = listOf(Bg(2, 3, 7, 0x0005_0000)), hiddenFlagBase = 1000)
        assertTrue(r.markers().isEmpty())
    }

    @Test fun `row without fields`() {
        val r = FakeRom(
            objs = listOf(Obj(3, 4, classic, 0, 0x3E8), Obj(5, 6, 0x08123456, 8, 0x500)),
            bgs = listOf(Bg(2, 3, 7, 0x0005_0021)),
        )
        assertEquals(listOf(Marker(Kind.BALL, 3, 4, 0x0D, 0x3E8), Marker(Kind.HIDDEN, 2, 3, 0x21, 0)), r.markers())
    }

    @Test fun `markers outside the map are skipped`() {
        val r = FakeRom(
            objs = listOf(
                Obj(-1, 4, classic, 0, 0x3E8), Obj(FakeRom.W, 4, classic, 0, 0x3E8),
                Obj(3, 0xFFFF, classic, 0, 0x3E8), Obj(3, FakeRom.H, classic, 0, 0x3E8),
            ),
            bgs = listOf(Bg(-1, 0, 7, 0x0005_0021), Bg(0, 0xFFFF, 7, 0x0005_0021), Bg(FakeRom.W, 1, 7, 0x0005_0021)),
            hiddenFlagBase = 1000,
        )
        assertTrue(r.markers().isEmpty())
    }

    @Test fun `edge cells inside the map count`() {
        val r = FakeRom(objs = listOf(Obj(0, 0, classic, 0, 0x3E8), Obj(FakeRom.W - 1, FakeRom.H - 1, classic, 0, 0x3E9)))
        assertEquals(2, r.markers().size)
    }

    @Test fun `garbage events give no markers`() {
        assertTrue(FakeRom(eventsPtr = 0x0C000000L).markers().isEmpty())
        assertTrue(FakeRom(eventsPtr = 0).markers().isEmpty())
        assertTrue(FakeRom(objCount = 255, objPtr = 0x0C000000L).markers().isEmpty())
        // A script pointer in the ROM's range but past what the ROM holds must not take the other objects down.
        val r = FakeRom(objs = listOf(Obj(1, 1, 0x09000000L, 0, 0x10), Obj(3, 4, classic, 0, 0x3E8)))
        assertEquals(listOf(Marker(Kind.BALL, 3, 4, 0x0D, 0x3E8)), r.markers())
    }

    @Test fun `objects past the cap are ignored`() {
        val objs = List(64) { Obj(1, 1, 0x08123456, 0, 0) } + Obj(3, 4, classic, 0, 0x3E8)
        assertTrue(FakeRom(objs = objs).markers().isEmpty())
    }

    @Test fun `an unreadable map gives no markers`() {
        val r = FakeRom()
        assertTrue(AreaMarkers.read(r.tables, MapId(3, 3), r.read).isEmpty())
    }

    @Test fun `a short script read skips that object only`() {
        val r = FakeRom(objs = listOf(Obj(1, 1, FakeRom.BASE + FakeRom.SCRIPT + 0x100, 0, 0x10), Obj(3, 4, classic, 0, 0x3E8)))
        // The read hands back fewer bytes than asked for the first script, as a read near the end of the ROM can (here a valid start, cut short).
        val short: (Long, Int) -> ByteArray = { a, n -> if (a == FakeRom.BASE + FakeRom.SCRIPT + 0x100) r.read(a, 8) else r.read(a, n) }
        assertEquals(listOf(Marker(Kind.BALL, 3, 4, 0x0D, 0x3E8)), AreaMarkers.read(r.tables, id, short))
    }

    @Test fun `a classic ball with flag 0 keeps its marker and is never taken`() {
        val m = FakeRom(objs = listOf(Obj(3, 4, classic, 0, 0))).markers().single()
        assertEquals(Marker(Kind.BALL, 3, 4, 0x0D, 0), m)
        val flags = ByteArray(0x200).also { it[0] = 1 }
        assertFalse(AreaMarkers.collected(m, SaveProgress(flags, ByteArray(0))))
    }

    @Test fun `a background events pointer outside the ROM skips the hidden items only`() {
        val r = FakeRom(
            objs = listOf(Obj(3, 4, classic, 0, 0x3E8)),
            bgs = listOf(Bg(2, 3, 7, 0x0005_0021)),
            bgPtr = 0x0C000000L,
            hiddenFlagBase = 1000,
        )
        assertEquals(listOf(Marker(Kind.BALL, 3, 4, 0x0D, 0x3E8)), r.markers())
    }

    @Test fun `a wide hidden id wraps the flag at 16 bits`() {
        val r = FakeRom(bgs = listOf(Bg(2, 3, 7, 0xFFF0_0044L)), hiddenFlagBase = 500, hiddenIdWide = true)
        assertEquals(0x1E4, r.markers().single().flag)
    }

    @Test fun `hit picks the nearest marker within the radius`() {
        val a = Marker(Kind.BALL, 4, 4, 1, 0x10)
        val b = Marker(Kind.HIDDEN, 5, 4, 2, 0x11)
        val list = listOf(a, b)
        // Marker (x, y) is centred on the tile, so tile coordinates of the tap are in tile units from the map's corner.
        assertEquals(b, AreaMarkers.hit(list, 5.1f, 4.6f))
        assertEquals(a, AreaMarkers.hit(list, 4.4f, 4.5f))
        assertNull(AreaMarkers.hit(list, 7.5f, 4.5f))
        assertNull(AreaMarkers.hit(emptyList(), 4.5f, 4.5f))
    }

    @Test fun collected() {
        val flags = ByteArray(0x200)
        flags[0x3E8 / 8] = (1 shl (0x3E8 % 8)).toByte()
        val progress = SaveProgress(flags, ByteArray(0))
        assertTrue(AreaMarkers.collected(Marker(Kind.BALL, 1, 1, 1, 0x3E8), progress))
        assertFalse(AreaMarkers.collected(Marker(Kind.BALL, 1, 1, 1, 0x3E9), progress))
        assertFalse(AreaMarkers.collected(Marker(Kind.HIDDEN, 1, 1, 1, 0), progress))
        assertFalse(AreaMarkers.collected(Marker(Kind.BALL, 1, 1, 1, 0x3E8), null))
    }

    /** An item still there opens a small room on its AREA map: only a marker with a flag the save hasn't set counts. */
    @Test fun anyLeft() {
        val flags = ByteArray(0x200)
        flags[0x3E8 / 8] = (1 shl (0x3E8 % 8)).toByte()
        val progress = SaveProgress(flags, ByteArray(0))
        val taken = Marker(Kind.BALL, 1, 1, 1, 0x3E8)
        val left = Marker(Kind.HIDDEN, 2, 2, 1, 0x3E9)
        val noFlag = Marker(Kind.HIDDEN, 3, 3, 1, 0)
        assertTrue(AreaMarkers.anyLeft(listOf(taken, left), progress))
        assertFalse(AreaMarkers.anyLeft(listOf(taken), progress))
        assertFalse(AreaMarkers.anyLeft(listOf(taken, noFlag), progress))
        assertFalse(AreaMarkers.anyLeft(emptyList(), progress))
        assertFalse(AreaMarkers.anyLeft(listOf(left), null))
    }
}
