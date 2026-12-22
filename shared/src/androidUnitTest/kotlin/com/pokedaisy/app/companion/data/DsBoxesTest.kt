package com.pokedaisy.app.companion.data

import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The DS games' BOXES tab ([DsBoxes]): the PC read from the game's memory with the cart's tables.
 *
 * `platinum` (a new game: 18 named boxes, all empty) is the repo's own fixture. The players' saves have full boxes, but
 * their memory isn't kept anywhere: POKEDAISY_DS_BOX_DUMPS names a folder of `<game>/mainram.bin` dumps made by nds_dump
 * (heartgold, black, black2), read with the carts in the ROM folder. Opt-in, never committed.
 */
class DsBoxesTest {
    @After fun reset() { DsBoxes.reset(); activeGame = GameKind.FIRERED }

    private fun cart(name: String) = File(File(RETAIL_ROM_DIR).parentFile, "nds/$name")

    private class Ram(file: File) : MemoryReader {
        private val ram = file.readBytes()
        override fun readCoreMemory(addr: Long, size: Int): ByteArray =
            ram.copyOfRange((addr - 0x02000000L).toInt(), (addr - 0x02000000L).toInt() + size)
    }

    @Test
    fun `Platinum - a new game's eighteen empty boxes`() {
        val rom = cart("Pokemon - Platinum Version (USA) (Rev 1).nds")
        assumeTrue(rom.isFile)
        val r = FixtureMemoryReader.load("platinum")
        DsBoxes.gen4 = NdsArt.readSaveTables(rom.path.toPath())
        assertNotNull(DsBoxes.gen4)
        val boxes = DsBoxes.gen4Boxes(r, 0x0227E164L + GEN4_PLATINUM_US.bodyOff)!!
        assertEquals(18, boxes.boxes.size)
        assertEquals("BOX 1", boxes.boxes[0].name.uppercase())
        assertTrue(boxes.boxes.all { b -> b.mons.size == 30 && b.mons.all { it == null } })
        // The same bytes again: the same object (the view isn't rebuilt).
        assertTrue(boxes === DsBoxes.gen4Boxes(r, 0x0227E164L + GEN4_PLATINUM_US.bodyOff))
    }

    /** Memory that isn't a PC block (the same game's, read a page off): no boxes, not eighteen boxes of bad records. */
    @Test
    fun `a block that isn't the PC gives no tab`() {
        val rom = cart("Pokemon - Platinum Version (USA) (Rev 1).nds")
        assumeTrue(rom.isFile)
        val r = FixtureMemoryReader.load("platinum")
        DsBoxes.gen4 = NdsArt.readSaveTables(rom.path.toPath())
        assertEquals(null, DsBoxes.gen4Boxes(r, 0x0227E164L + GEN4_PLATINUM_US.bodyOff + 0x1234))
    }

    private fun dump(name: String): File? = System.getenv("POKEDAISY_DS_BOX_DUMPS")?.let { File(it, "$name/mainram.bin") }?.takeIf { it.isFile }

    /** [filled]: the save is known to have Pokémon in its PC (a player's Black PC can be empty: every box named, no one in). */
    private fun check(boxes: PcBoxes, what: String, filled: Boolean = true) {
        val mons = boxes.boxes.flatMap { it.mons.filterNotNull() }
        println("DSBOX $what: ${boxes.boxes.size} boxes (${boxes.boxes.take(2).map { it.name }}), current ${boxes.currentBox}, ${mons.size} Pokemon; " +
            boxes.boxes.firstOrNull { b -> b.mons.any { it != null } }?.let { b -> b.name + ": " + b.mons.filterNotNull().take(8).joinToString { "${speciesName(it.species)} Lv${it.level} ${it.maxHp}hp ${it.nickname}" } })
        assertTrue(boxes.boxes.all { it.name.isNotBlank() && it.mons.size == 30 })
        if (filled) assertTrue(mons.isNotEmpty())
        assertTrue(mons.all { it.level in 1..100 && it.species > 0 && (it.isEgg || it.maxHp > 0) })
    }

    @Test
    fun `HeartGold - a player's boxes from a dump`() {
        val ram = dump("heartgold")
        val rom = cart("Pokemon - HeartGold Version (USA).nds")
        assumeTrue(ram != null && rom.isFile)
        activeGame = GameKind.HEARTGOLD
        val r = Ram(ram!!)
        DsBoxes.gen4 = NdsArt.readSaveTables(rom.path.toPath())
        val ptr = (0..3).sumOf { (r.readCoreMemory(GEN4_HEARTGOLD_US.saveDataPtr, 4)[it].toLong() and 0xFF) shl (8 * it) }
        check(DsBoxes.gen4Boxes(r, ptr + GEN4_HEARTGOLD_US.bodyOff)!!, "HeartGold")
    }

    @Test
    fun `Black and Black 2 - a player's boxes from a dump`() {
        for ((name, file, cfg, kind) in listOf(
            Quad("black", "Pokemon - Black Version (USA, Europe) (NDSi Enhanced).nds", GEN5_BLACK, GameKind.BLACK),
            Quad("black2", "Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced) [b].nds", GEN5_BLACK2, GameKind.BLACK2),
        )) {
            val ram = dump(name) ?: continue
            val rom = cart(file).takeIf { it.isFile } ?: continue
            activeGame = kind
            val r = Ram(ram)
            DsBoxes.reset()
            DsBoxes.gen5 = NdsArt.readGen5SaveTables(rom.path.toPath())
            val img = gen5Image({ a, n -> r.readCoreMemory(a, n) }, cfg)
            val boxes = DsBoxes.gen5Boxes(r, img)!!
            assertEquals(24, boxes.boxes.size)
            check(boxes, name, filled = name == "black2")
        }
    }

    /** HOME's TRAINER card: the bytes a player's HeartGold and Black 2 had in memory (the PlayerProfile / trainer block
     * and, for Black 2, the money block's start), 2026-12-04. */
    @Test
    fun `the trainer in short`() {
        fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val hg = bytes("35015d0150014901ffff00000000000071e56a07620e09000002ff05070300ff00001400243600000000000006000000")
        val g = gen4TrainerGlance(hg, GEN4_JOHTO_BADGES)!!
        assertEquals(58737, g.trainerId)
        assertEquals(0xFFFF, g.badges)
        assertEquals(20 to 36, g.hours to g.minutes)
        assertEquals(0xFF, gen4TrainerGlance(hg, GEN4_SINNOH_BADGES)!!.badges)
        // Origin HeartGold keeps Johto's badges two bytes later (+0x1C, HeartGold's version byte): 0x07 there.
        assertEquals(0xFF07, gen4TrainerGlance(hg, GEN4_ORIGIN_HEARTGOLD.badges)!!.badges)
        val b2 = bytes("120600004d00690063006800610065006c00ffff0824083e0000000000000217050000000c0038140c85930600000000")
        val t = gen5TrainerGlance(b2, bytes("7f969800ff0000000000000000010000"))!!
        assertEquals(9224, t.trainerId)
        assertEquals("Michael", t.name)
        assertTrue(g.name.isNotBlank())
        assertEquals(0xFF, t.badges)
        assertEquals(12 to 56, t.hours to t.minutes)
        // Not a save's block: no card.
        assertEquals(null, gen4TrainerGlance(ByteArray(0x28) { 0xFF.toByte() }, GEN4_SINNOH_BADGES))
    }

    private data class Quad(val a: String, val b: String, val c: Gen5Config, val d: GameKind)
}
