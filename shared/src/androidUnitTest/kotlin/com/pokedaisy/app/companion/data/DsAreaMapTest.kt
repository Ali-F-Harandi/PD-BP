package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** The DS games' AREA maps from the carts themselves (skipped without them). `POKEDAISY_AREA_OUT=<dir>` keeps the pictures. */
class DsAreaMapTest {
    private val dir = File(File(RETAIL_ROM_DIR).parentFile, "nds")

    @After fun leave() = DsAreaMap.start(null)

    private fun tables(name: String): DsAreaMap.Tables {
        val rom = File(dir, name)
        assumeTrue("no $name", rom.isFile)
        return requireNotNull(DsAreaMap.tablesFor(rom.toOkioPath())) { "$name: no tables" }
    }

    private fun keep(name: String, img: RomArt.Image?) {
        val out = System.getenv("POKEDAISY_AREA_OUT") ?: return
        File(out).mkdirs()
        img?.let { File(out, "$name.png").writeBytes(it.png()) }
    }

    /** Every zone's place is the one the companion's own tables say, and most of the game's maps draw. */
    private fun whole(name: String, places: Map<Int, Int>, guide: GuideId, least: Int, leastItems: Int): DsAreaMap.Tables {
        val t = tables(name)
        for ((zone, place) in places) assertEquals("$name zone $zone", place, t.zones[zone].place)
        val things = allAreaThings(guide).values.flatten().filter { it.flag != 0 }
        fun of(kind: AreaKind) = things.filter { it.kind == kind }.associate { it.flag to it.id }
        val balls = of(AreaKind.ITEM)
        val hidden = of(AreaKind.HIDDEN)
        var drawn = 0
        val found = mutableSetOf<Int>()
        var astray = 0
        for (z in t.zones) {
            val id = AreaMap.MapId(0, z.id)
            val area = DsAreaMap.area(t, id) ?: continue
            assertTrue("$name zone ${z.id}: not in its own area", area.indexOf(id) >= 0)
            drawn++
            val f = area.floors[area.indexOf(id)]
            for (m in DsAreaMap.markers(t, id, balls, hidden)) {
                if (m.x + f.originX in 0 until f.width && m.y + f.originY in 0 until f.height) found += m.flag else astray++
            }
        }
        println("$name: ${t.zones.size} zones, $drawn drawn, ${found.size} of ${(balls.keys + hidden.keys).size} items, $astray off their map")
        assertTrue("$name: only $drawn maps", drawn >= least)
        assertTrue("$name: only ${found.size} items", found.size >= leastItems)
        return t
    }

    private fun draw(t: DsAreaMap.Tables, game: String, vararg zones: Int) {
        for (z in zones) {
            val area = DsAreaMap.area(t, AreaMap.MapId(0, z)) ?: error("$game $z")
            val f = area.floors[area.indexOf(AreaMap.MapId(0, z))]
            val img = requireNotNull(DsAreaMap.render(t, f.id))
            assertEquals(f.width * DsAreaMap.TILE, img.width)
            assertEquals(f.height * DsAreaMap.TILE, img.height)
            println("$game $z: ${f.width} x ${f.height}, ${area.floors.size} floors ${area.floors.map { it.id.num }}, outdoor ${area.outdoor}")
            keep("${game}_$z", img)
        }
    }

    @Test fun platinum() {
        val t = whole("Pokemon - Platinum Version (USA) (Rev 1).nds", mapPlaceIdsPlatinum, GuideId.PLATINUM, 400, 150)
        draw(t, "pt", 3, 6, 45, 198, 207, 201, 342, 350)
    }

    @Test fun diamond() {
        val t = whole("Pokemon - Diamond Version (USA) (Rev 5).nds", mapPlaceIdsDiamond, GuideId.DIAMOND, 400, 150)
        draw(t, "dp", 3, 198, 342)
    }

    @Test fun heartGold() {
        val t = whole("Pokemon - HeartGold Version (USA).nds", mapPlaceIdsHeartGold, GuideId.HEARTGOLD, 400, 150)
        val outdoors = t.zones.map { it.id }.filter { DsAreaMap.area(t, AreaMap.MapId(0, it))?.outdoor == true }
        assertTrue("${outdoors.size} outdoor maps", outdoors.size > 60)
        draw(t, "hg", 7, 76, 185, *outdoors.take(6).toIntArray())
        // Goldenrod's Pokémon Center: the room alone, not the floor the game leaves in the rest of its block.
        val center = DsAreaMap.area(t, AreaMap.MapId(0, 185))!!.let { it.floors[it.indexOf(AreaMap.MapId(0, 185))] }
        assertTrue("${center.width} x ${center.height}", center.width < 24 && center.height < 24)
    }

    @Test fun black() {
        val t = whole("Pokemon - Black Version (USA, Europe) (NDSi Enhanced).nds", mapPlaceIdsBlack, GuideId.BLACK, 300, 80)
        draw(t, "bw", 331, 321, 423, 6)
    }

    @Test fun black2() {
        val t = whole("Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced).nds", mapPlaceIdsBlack2, GuideId.BLACK2, 400, 80)
        draw(t, "b2", 6, 331, 427)
    }

    @Test fun `every language and hack has its maps`() {
        val names = listOf(
            "Pokemon - Pearl Version (USA) (Rev 5).nds", "Pokemon - Version Platine (France).nds", "Pocket Monsters - SoulSilver (Korea).nds",
            "Pocket Monsters - HeartGold (Japan).nds", "Pokemon - Schwarze Edition (Germany) (NDSi Enhanced) [b].nds",
            "Pokemon Renegade Platinum (v1.3.0).nds", "Pokemon Heartfelt Gold (v1.0.15).nds", "Pokemon Sacred Gold (v1.05) (Complete).nds",
            "Pokemon HG Reloaded (v0.9.6.4).nds", "Pokemon Origin HeartGold (v4.0.3) (EN 1.0.0-rc8).nds", "Pokemon Boundless Black 2 (v1.1.0).nds",
            "Pokemon Blaze Black 2 Redux (v1.4.1) (EVless).nds",
        ).filter { File(dir, it).isFile }
        assumeTrue("no DS ROMs", names.isNotEmpty())
        for (n in names) {
            val t = tables(n)
            val drawn = t.zones.count { DsAreaMap.area(t, AreaMap.MapId(0, it.id)) != null }
            println("$n: ${t.zones.size} zones, $drawn drawn")
            val places = DsAreaMap.places(t)
            assertTrue("$n: ${places.size} places", places.size > 80)
            assertTrue("$n: $drawn of ${t.zones.size}", drawn * 10 >= t.zones.size * 7)
        }
    }

    /**
     * Every map of every DS cart here for the C copy (3ds/core/pd_area_ds.c, `make -C 3ds test-area-ds DS_AREAS=<folder>`), into
     * `DS_AREA_OUT=<folder>`: the area, a sum of its picture's pixels and its markers. Skipped without the folder.
     */
    @Test fun `every map for the computers' copy`() {
        val out = System.getenv("DS_AREA_OUT")
        assumeTrue("no DS_AREA_OUT", out != null)
        val carts = dir.listFiles().orEmpty().filter { it.extension == "nds" }
        assumeTrue(carts.size > 10)
        val guides = mapOf("AD" to GuideId.DIAMOND, "AP" to GuideId.PEARL, "CP" to GuideId.PLATINUM, "IPK" to GuideId.HEARTGOLD,
            "IPG" to GuideId.SOULSILVER, "IRB" to GuideId.BLACK, "IRA" to GuideId.WHITE, "IRE" to GuideId.BLACK2, "IRD" to GuideId.WHITE2)
        val drawn = carts.parallelStream().mapToInt { rom ->
            val t = DsAreaMap.tablesFor(rom.toOkioPath()) ?: return@mapToInt 0
            val code = rom.inputStream().use { it.skip(0x0C); String(it.readNBytes(4), Charsets.US_ASCII) }
            val things = guides.entries.firstOrNull { code.startsWith(it.key) }?.let { allAreaThings(it.value) }.orEmpty().values.flatten().filter { it.flag != 0 }
            fun of(kind: AreaKind) = things.filter { it.kind == kind }.associate { it.flag to it.id }
            val balls = of(AreaKind.ITEM)
            val hidden = of(AreaKind.HIDDEN)
            val places = DsAreaMap.places(t).values.map { it.num }.toSet()
            val s = StringBuilder("$rom\n${balls.size + hidden.size} ${t.zones.size}\n")
            for ((flag, item) in balls) s.append("0 $flag $item\n")
            for ((flag, item) in hidden) s.append("1 $flag $item\n")
            var n = 0
            for (z in t.zones) {
                val id = AreaMap.MapId(0, z.id)
                val area = DsAreaMap.area(t, id)
                val sum = DsAreaMap.render(t, id)?.argb?.fold(2166136261L) { h, c -> (h xor (c.toLong() and 0xFFFFFF)) * 16777619 and 0xFFFFFFFF } ?: 0
                val marks = DsAreaMap.markers(t, id, balls, hidden)
                s.append("${z.id} ${z.place} ${if (z.id in places) 1 else 0} ${area?.floors?.size ?: 0} ${if (area?.outdoor == true) 1 else 0} $sum ${marks.size}")
                for (f in area?.floors.orEmpty()) s.append(" ${f.id.num} ${f.width} ${f.height} ${f.originX} ${f.originY}")
                for (m in marks) s.append(" ${if (m.kind == AreaMarkers.Kind.HIDDEN) 1 else 0} ${m.x} ${m.y} ${m.item} ${m.flag}")
                s.append("\n")
                if (area != null) n++
            }
            File(out!!, rom.name + ".txt").writeText(s.toString())
            n
        }.sum()
        println("$drawn maps")
        assertTrue(drawn > 5000)
    }

    @Test fun `tiles are what the games say`() {
        assertEquals(DsAreaMap.Kind.GRASS, DsAreaMap.gen4Kind(2, blocked = false, hgss = false))
        assertEquals(DsAreaMap.Kind.LEDGE_S, DsAreaMap.gen4Kind(0x3B, blocked = true, hgss = false))
        // The same number, a tree to HEADBUTT in HeartGold alone.
        assertEquals(DsAreaMap.Kind.TREE, DsAreaMap.gen4Kind(6, blocked = true, hgss = true))
        assertEquals(DsAreaMap.Kind.WALL, DsAreaMap.gen4Kind(6, blocked = true, hgss = false))
        assertEquals(DsAreaMap.Kind.WATER, DsAreaMap.gen5Kind(63, 0x16))
        assertEquals(DsAreaMap.Kind.SHALLOW, DsAreaMap.gen5Kind(23, 0x10))
        assertEquals(DsAreaMap.Kind.SAND, DsAreaMap.gen5Kind(11, 0x88))
        // Bare earth in towns, on the sand's flags.
        assertEquals(DsAreaMap.Kind.FLOOR, DsAreaMap.gen5Kind(2, 0x88))
    }

    @Test fun `no DS game, no DS maps`() {
        DsAreaMap.start(null)
        assertNull(DsAreaMap.tables())
        assertNull(DsAreaMap.tablesFor(File("/nonexistent.nds").toOkioPath()))
    }
}
