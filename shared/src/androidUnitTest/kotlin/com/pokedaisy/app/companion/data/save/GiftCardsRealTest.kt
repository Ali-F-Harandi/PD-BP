package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import java.io.File
import okio.Path.Companion.toPath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Wonder Cards on the carts and saves on this machine (skipped where they aren't). Only ever copies in memory. */
class GiftCardsRealTest {
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")
    private val home = File(System.getProperty("user.home"))
    private val folders = listOf(nds, File(home, "Documents/RetroArch/saves/mGBA"), File(home, "Downloads")) +
        File(nds, "backups").listFiles().orEmpty().sorted()
    private fun saves(rom: String) = folders.map { File(it, "$rom.sav") }.filter { it.isFile && it.length() >= 0x80000 }

    private val gen4 = listOf(
        "Pokemon - HeartGold Version (USA)", "Pokemon - SoulSilver Version (USA)", "Pokemon - Platinum Version (USA) (Rev 1)", "Pokemon - Diamond Version (USA) (Rev 5)",
    )

    /** With GIFT_OUT set: the saves with cards in, to load in the games. */
    private fun keep(name: String, save: ByteArray) { System.getenv("GIFT_OUT")?.let { File(it).mkdirs(); File(it, "$name.sav").writeBytes(save) } }

    @Test
    fun theGen4SavesTakeACardAndKeepEverythingElse() {
        var n = 0
        for (name in gen4) {
            val rom = File(nds, "$name.nds").takeIf { it.isFile } ?: continue
            val game = NdsArt.readSaveTables(rom.path.toPath())!!
            for (f in saves(name)) {
                var save = (Gen4SaveFile.parse(f.readBytes()) as? Gen4SaveFile.Parsed.Ok)?.save ?: continue
                val early = Gen4SaveEditor(save, game).gifts
                assertNotNull("$name: its album", early)
                // Saved before the Pokédex: refused as it is, then given one here to go on.
                if (early!!.refusal(early.read(SyntheticGifts.itemCard4(50, "TEST CARD", 901))) == "Mystery Gift opens once you have the Pokédex") {
                    val g = save.general.copyOf().also { it[save.layout.dex + save.layout.dexNational - 1] = 1 }
                    save = (Gen4SaveFile.parse(save.withBlocks(g, save.pc)) as Gen4SaveFile.Parsed.Ok).save
                    println("$name ${f.parentFile.name}: no Pokédex yet")
                }
                val ed = Gen4SaveEditor(save, game)
                val album = ed.gifts!!
                assertTrue(name, album.held.isEmpty())
                val mon = SyntheticGen4.mon(0x0001_2345, 25, 1000, level = 10)
                val files = listOf(SyntheticGifts.itemCard4(50, "TEST CARD ONE", 901, once = true), SyntheticGifts.monCard4(mon, "TEST CARD TWO", 902, ownTrainer = true))
                val why = album.refusal(album.read(files[0]))
                if (why != null) { println("$name ${f.parentFile.name}: $why"); continue }
                files.forEach { album.add(album.read(it)) }
                val out = ed.build()
                val back = Gen4SaveEditor((Gen4SaveFile.parse(out) as Gen4SaveFile.Parsed.Ok).save, game)
                assertEquals(listOf("TEST CARD ONE" to CardGift.Item(50), "TEST CARD TWO" to CardGift.Mon(25)), back.gifts!!.held.map { it.title to it.gift })
                val l = save.layout
                val end = l.gifts + (if (l.giftsCrc > 0) l.giftsCrc + 2 else 0x1354)
                for (i in 0 until l.generalSize - 20) if (i !in l.gifts until end) assertEquals("$name byte $i", save.general[i], back.file.general[i])
                println("$name ${f.parentFile.name}: ${back.gifts!!.held.map { it.title + " = " + it.gift!!.label(game) }}")
                keep("$name", out)
                n++
            }
        }
        assumeTrue("no Gen 4 saves", n > 0)
        println("gen 4 saves with cards: $n")
    }

    /** The cards a player's Black received, read, and put in the other Gen 5 saves here. */
    @Test
    fun realCardsReadAndGoIntoTheOtherSaves() {
        val black = "Pokemon - Black Version (USA, Europe) (NDSi Enhanced)"
        val rom = File(nds, "$black.nds")
        assumeTrue(rom.isFile)
        val bw = NdsArt.readGen5SaveTables(rom.path.toPath())!!
        fun open(f: File, game: Gen5GameData) = (Gen5SaveFile.parse(f.readBytes()) as? Gen5SaveFile.Parsed.Ok)?.save?.let { Gen5SaveEditor(it, game) }
        val from = saves(black).mapNotNull { open(it, bw) }.firstOrNull { it.gifts?.held?.isNotEmpty() == true }
        assumeTrue("no save with cards", from != null)
        val held = from!!.gifts!!.held
        println("held: ${held.map { (it.gift?.label(bw) ?: "?") + if (it.waiting) " waiting" else " picked up" }}")
        assertTrue(held.all { it.title.isNotEmpty() && it.gift != null })
        val at = Gen5Layout.GIFTS
        val plain = Gen4BoxMon.crypt(from.file.bytes, at, 0xA90, u32(from.file.bytes, at + 0xA90))
        val cards = held.indices.map { plain.copyOfRange(0x100 + it * 0xCC, 0x100 + (it + 1) * 0xCC) }
        // Its own save had them all.
        cards.forEach { c -> assertEquals("This save already had this card", from.gifts!!.refusal(from.gifts!!.read(c))) }
        var n = 0
        val sequel = NdsArt.readGen5SaveTables(File(nds, "Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced).nds").path.toPath())
        val others = saves(black).map { it to bw } + listOf("Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced)", "Pokemon Black 2 Version", "Pokemon Black 2 Save 2", "Pokemon White 2 Version")
            .flatMap { s -> if (sequel == null) emptyList() else saves(s).map { it to sequel } }
        for ((f, game) in others) {
            val ed = open(f, game) ?: continue
            val album = ed.gifts
            assertNotNull(f.name, album); album!!
            if (album.held.isNotEmpty()) continue
            val taken = ArrayList<String>()
            for (c in cards) try { val card = album.read(c); album.add(card); taken += card.gift.label(game) } catch (e: SaveEditRefused) { println("  ${f.name}: ${e.message}") }
            assertTrue(f.name, taken.size >= 9)
            val out = ed.build()
            val back = open(File.createTempFile("gift", ".sav").apply { writeBytes(out); deleteOnExit() }, game)!!
            assertEquals(taken, back.gifts!!.held.map { it.gift!!.label(game) })
            assertTrue(back.gifts!!.held.all { it.waiting })
            // All but the card's block and the checksums is the same.
            val l = ed.file.layout
            fun rest(b: ByteArray) = b.copyOf(l.size).also { it.fill(0, at, at + Gen5Layout.GIFTS_LEN + 4); it.fill(0, l.checksums, l.checksumsCrc + 2) }
            assertArrayEquals(f.name, rest(ed.file.bytes), rest(out))
            println("${f.name}: ${taken.size} cards")
            keep(f.nameWithoutExtension, out)
            n++
        }
        assumeTrue("no other Gen 5 save", n > 0)
        println("gen 5 saves with cards: $n")
    }
}
