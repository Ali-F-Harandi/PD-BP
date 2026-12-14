package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** The machines' moves and the items' pictures from each cart's code ([Gen6Code]), on the player's own carts. */
class Gen6CodeTest {
    private val dir = File(File(RETAIL_ROM_DIR).parentFile, "3ds")
    private fun cart(name: String) = File(dir, name).also { assumeTrue(it.isFile) }

    private fun tables(name: String, layout: N3dsLayout): Pair<Gen6Code.Tables, Gen6Text> {
        val cart = cart(name)
        val text = Gen6Text.load(cart, 2, layout)!!
        return Gen6Code.load(cart, layout, text.items.size, Gen6Icons.itemIconCount(cart, layout))!! to text
    }

    private fun learns(info: Gen6Personal.Info, machine: Int) = info.machines[machine / 8].toInt() shr (machine % 8) and 1 != 0

    @Test fun xMachinesAndWhoLearnsThem() {
        val (t, text) = tables("Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds", N3dsLayout.XY)
        assertEquals(105, t.machines.size)
        // Each machine's item is named after its number, and teaches a real move.
        assertEquals("TM06", text.items[Gen6Code.machineItem(5)])
        assertEquals("TM93", text.items[Gen6Code.machineItem(92)])
        assertEquals("TM100", text.items[Gen6Code.machineItem(99)])
        assertEquals("HM01", text.items[Gen6Code.machineItem(100)])
        assertEquals("TM06", Gen6Code.machineLabel(5))
        assertEquals("HM05", Gen6Code.machineLabel(104))
        // The bag names a machine with its move.
        assertEquals("Toxic", N3dsCompanionData.machineMoves(t.machines, text)[Gen6Code.machineItem(5)])
        assertEquals(105, N3dsCompanionData.machineMoves(t.machines, text).size)
        assertEquals(listOf("Toxic", "Solar Beam", "Cut", "Fly"), listOf(5, 21, 100, 101).map { text.moves[t.machines[it]] })
        // The first species takes the poison and the sun moves and the first HM, not the fire one or the flying HM.
        val first = Gen6Personal.info(cart("Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds"), N3dsLayout.XY)!![1]
        assertTrue(learns(first, 5) && learns(first, 21) && learns(first, 100))
        assertFalse(learns(first, 34) || learns(first, 101))
    }

    @Test fun theOtherFamiliesHaveTheirOwnLists() {
        val (oras, orasText) = tables("Pokemon Omega Ruby (USA) (En,Ja,Fr,De,Es,It,Ko) (Rev 2).3ds", N3dsLayout.ORAS)
        assertEquals(107, oras.machines.size)
        assertEquals("Dive", orasText.moves[oras.machines[106]])
        assertEquals("HM07", orasText.items[Gen6Code.machineItem(106)])
        val (sun, sunText) = tables("Pokemon Sun (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds", N3dsLayout.SM)
        assertEquals(100, sun.machines.size)
        assertEquals("Work Up", sunText.moves[sun.machines[0]])
        assertEquals("Rock Smash", orasText.moves[oras.machines[105]])
        assertEquals("Secret Power", orasText.moves[oras.machines[93]])
        // Sun's items have pictures of their own, found the same way.
        val sunCart = cart("Pokemon Sun (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds")
        val sunIcons = sun.itemIcons!!
        assertEquals(sunText.items.size, sunIcons.size)
        assertEquals(listOf(0, 1, 2, 3), sunIcons.slice(1..4))
        val files = RomFs(sunCart).use { it.read(N3dsLayout.SM.itemIconPath!!) }!!.let { Gen6Text.garcFiles(it) }
        assertTrue(Gen6Icons.decodeItem7(files[0])!!.argb.count { it ushr 24 != 0 } > 100)
        System.getenv("POKEDAISY_ITEM_ICON_SHEET")?.let { out ->
            val sheet = com.pokedaisy.app.companion.data.RomArt.Image(320, 128).also { java.util.Arrays.fill(it.argb, 0xFFFFFFFF.toInt()) }
            for (item in 1..40) Gen6Icons.decodeItem7(files[sunIcons[item]])?.let { img ->
                for (y in 0 until 32) for (x in 0 until 32) if (img.argb[y * 32 + x] ushr 24 != 0) sheet.argb[((item - 1) / 10 * 32 + y) * 320 + (item - 1) % 10 * 32 + x] = img.argb[y * 32 + x]
            }
            File("$out.sun.png").writeBytes(sheet.png())
        }
    }

    @Test fun theSecondVersionsReadTheSame() {
        val (x, _) = tables("Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds", N3dsLayout.XY)
        val (y, _) = tables("Pokemon Y (USA) (En,Ja,Fr,De,Es,It,Ko).3ds", N3dsLayout.XY)
        assertEquals(x.machines, y.machines)
        assertEquals(x.itemIcons!!.toList(), y.itemIcons!!.toList())
        val (or, _) = tables("Pokemon Omega Ruby (USA) (En,Ja,Fr,De,Es,It,Ko) (Rev 2).3ds", N3dsLayout.ORAS)
        val (sapphire, _) = tables("Pokemon Alpha Sapphire (USA) (En,Ja,Fr,De,Es,It,Ko) (Rev 2).3ds", N3dsLayout.ORAS)
        assertEquals(or.machines, sapphire.machines)
        assertEquals(or.itemIcons!!.toList(), sapphire.itemIcons!!.toList())
        val (sun, _) = tables("Pokemon Sun (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds", N3dsLayout.SM)
        val (moon, _) = tables("Pokemon Moon (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds", N3dsLayout.SM)
        assertEquals(sun.machines, moon.machines)
        assertEquals(sun.itemIcons!!.toList(), moon.itemIcons!!.toList())
    }

    /** Items to pictures: every item has one, the machines share a few (one a type), and the pictures decode at 30 x 30.
     * With POKEDAISY_ITEM_ICON_SHEET set, writes a sheet of the first items' pictures there to look at. */
    @Test fun xItemPictures() {
        val cart = cart("Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        val (t, text) = tables(cart.name, N3dsLayout.XY)
        val icons = assertNotNull(t.itemIcons).let { t.itemIcons!! }
        assertEquals(text.items.size, icons.size)
        assertEquals(listOf(0, 1, 2, 3), icons.slice(1..4))
        val tms = (0 until 100).map { icons[Gen6Code.machineItem(it)] }.distinct()
        assertTrue(tms.size in 2..20)
        val files = RomFs(cart).use { it.read(N3dsLayout.XY.itemIconPath!!) }!!.let { Gen6Text.garcFiles(it) }
        val first = Gen6Icons.decodeItem(files[0])!!
        assertEquals(30 to 30, first.width to first.height)
        assertTrue(first.argb.count { it ushr 24 != 0 } > 100)
        System.getenv("POKEDAISY_ITEM_ICON_SHEET")?.let { out ->
            val sheet = com.pokedaisy.app.companion.data.RomArt.Image(32 * 10, 32 * 4).also { java.util.Arrays.fill(it.argb, 0xFFFFFFFF.toInt()) }
            for (item in 1..40) Gen6Icons.decodeItem(files[icons[item]])?.let { img ->
                for (y in 0 until img.height) for (x in 0 until img.width) if (img.argb[y * img.width + x] ushr 24 != 0) sheet.argb[((item - 1) / 10 * 32 + y) * 320 + (item - 1) % 10 * 32 + x] = img.argb[y * img.width + x]
            }
            File(out).writeBytes(sheet.png())
        }
    }

    /** The move page's facts from the X cart's move records: category, accuracy (none for a move that never misses), PP
     * and priority. */
    @Test fun xMoveFacts() {
        val cart = cart("Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        val text = Gen6Text.load(cart, 2, N3dsLayout.XY)!!
        val facts = N3dsCompanionData.moveFacts(Gen6Moves.load(cart, N3dsLayout.XY)!!)
        fun id(name: String) = text.moves.indexOf(name).also { assertTrue(name, it > 0) }
        assertEquals(com.pokedaisy.app.companion.data.MoveKind.PHYSICAL, facts.kind(id("Tackle")))
        assertEquals(com.pokedaisy.app.companion.data.MoveKind.SPECIAL, facts.kind(id("Thunderbolt")))
        assertEquals(com.pokedaisy.app.companion.data.MoveKind.STATUS, facts.kind(id("Growl")))
        // Gen 4 on: by the move, not its type.
        assertEquals(com.pokedaisy.app.companion.data.MoveKind.PHYSICAL, facts.kind(id("Waterfall")))
        assertEquals(com.pokedaisy.app.companion.data.MoveKind.SPECIAL, facts.kind(id("Sludge Bomb")))
        assertEquals(100 to 15, facts.stats(id("Thunderbolt"))!!.let { it.accuracy to it.pp })
        assertEquals(70, facts.stats(id("Thunder"))!!.accuracy)
        assertEquals(0, facts.stats(id("Swift"))!!.accuracy)
        assertEquals(1, facts.stats(id("Quick Attack"))!!.priority)
        assertEquals(-6, facts.stats(id("Roar"))!!.priority)
        assertEquals(null, facts.kind(0))
        // The game's own words for what a move does.
        assertTrue(N3dsCompanionData.moveFacts(Gen6Moves.load(cart, N3dsLayout.XY)!!, text).description(id("Thunderbolt"))!!.contains("paralysis"))
    }

    @Test fun theOtherFamiliesMoveFacts() {
        for ((name, layout) in listOf("Pokemon Omega Ruby (USA) (En,Ja,Fr,De,Es,It,Ko) (Rev 2).3ds" to N3dsLayout.ORAS, "Pokemon Sun (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds" to N3dsLayout.SM)) {
            val cart = cart(name)
            val text = Gen6Text.load(cart, 2, layout)!!
            val facts = N3dsCompanionData.moveFacts(Gen6Moves.load(cart, layout)!!, text)
            fun id(n: String) = text.moves.indexOf(n)
            assertTrue(name, facts.description(id("Thunderbolt"))!!.contains("paralysis"))
            assertTrue(name, facts.description(id("Tackle"))!!.startsWith("A physical attack"))
            assertEquals(name, null, facts.description(0))
            assertEquals(name, com.pokedaisy.app.companion.data.MoveKind.SPECIAL, facts.kind(id("Thunderbolt")))
            assertEquals(name, 70 to 10, facts.stats(id("Thunder"))!!.let { it.accuracy to it.pp })
            assertEquals(name, 1, facts.stats(id("Quick Attack"))!!.priority)
        }
    }

    /** The shared screens' chart on a 3DS game is Gen 6's: Fairy is there, Steel no longer resists Ghost and Dark. */
    @Test fun theSharedChartIsGenSix() {
        val before = com.pokedaisy.app.companion.data.activeGame
        try {
            com.pokedaisy.app.companion.data.activeGame = com.pokedaisy.app.companion.data.GameKind.POKEMON_X
            com.pokedaisy.app.companion.data.OwnTypeChart.chart = Gen6Types.pairs
            com.pokedaisy.app.companion.data.OwnTypeChart.names = Gen6Types.names
            fun id(n: String) = com.pokedaisy.app.companion.data.typeIdOf(n).also { assertTrue(n, it >= 0 && it != com.pokedaisy.app.companion.data.TYPE_NONE) }
            fun hit(a: String, d: String) = com.pokedaisy.app.companion.data.singleTypeMultiplierPct(id(a), id(d))
            assertEquals(200, hit("FAIRY", "DRAGON"))
            assertEquals(0, hit("DRAGON", "FAIRY"))
            assertEquals(100, hit("GHOST", "STEEL"))
            assertEquals(100, hit("DARK", "STEEL"))
            assertEquals(200, hit("ELECTRIC", "WATER"))
            assertEquals(0, hit("ELECTRIC", "GROUND"))
            assertEquals("FAIRY", com.pokedaisy.app.companion.data.typeName(id("FAIRY")))
        } finally {
            com.pokedaisy.app.companion.data.activeGame = before
            com.pokedaisy.app.companion.data.OwnTypeChart.names = emptyMap()
            com.pokedaisy.app.companion.data.OwnTypeChart.chart = emptyMap()
        }
    }

    /** HT / WT from the personal records: the first species is 0.7 m and 6.9 kg, printed the English games' way or metric. */
    @Test fun heightAndWeight() {
        val cart = cart("Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        val info = Gen6Personal.info(cart, N3dsLayout.XY)!!
        assertEquals(70 to 69, info[1].heightCm to info[1].weightHg)
        val text = Gen6Text.load(cart, 2, N3dsLayout.XY)
        fun page(metric: Boolean) = N3dsCompanionData.dexDetail(1, text, info, null, null, null, null, { "" }, false, metric = metric)!!
        assertEquals("2'04\"" to "15.2 lbs.", page(false).let { it.height to it.weight })
        assertEquals("0.7 m" to "6.9 kg", page(true).let { it.height to it.weight })
    }
}
