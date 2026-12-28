package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import java.io.File
import kotlinx.datetime.LocalDate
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

    /**
     * GIFT_DUMP: a folder for what this reads and writes on every retail cart here, for 3ds/test/gifts_test.c to compare the C
     * editor with (`make -C 3ds test-gifts GIFTS=<folder>`). It holds saves: never in the repo.
     */
    @Test
    fun cardsForTheComputers() {
        val dir = System.getenv("GIFT_DUMP")?.let(::File)
        assumeTrue("no GIFT_DUMP", dir != null)
        dir!!.mkdirs()
        val r = java.util.Random(1)
        var n = 0
        for (rom in nds.listFiles().orEmpty().filter { it.extension == "nds" }.sorted()) {
            val code = rom.inputStream().use { it.skip(12); String(it.readNBytes(4)) }
            if (code[3] in "JK") continue // the C editor doesn't open these
            val gen4 = when (code.take(3)) { "IPK", "IPG" -> Gen4Layout.HGSS; "CPU" -> Gen4Layout.PLATINUM; "ADA", "APA" -> Gen4Layout.DP; else -> null }
            val sequel = code.startsWith("IRE") || code.startsWith("IRD")
            if (gen4 == null && !sequel && !code.startsWith("IRB") && !code.startsWith("IRA")) continue
            // The real saves of its family, and one made up.
            val real = when {
                gen4 != null -> gen4Saves(gen4)
                sequel -> listOf("Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced)", "Pokemon Black 2 Version", "Pokemon Black 2 Save 2", "Pokemon White 2 Version").flatMap(::saves)
                else -> saves("Pokemon - Black Version (USA, Europe) (NDSi Enhanced)")
            }.map { it.readBytes() }.take(3)
            val made = when (gen4) {
                Gen4Layout.HGSS -> listOf(SyntheticGifts.ready4(SyntheticGen4.save()))
                Gen4Layout.PLATINUM -> listOf(SyntheticGifts.ready4(SyntheticGen4.savePlatinum()))
                null -> if (sequel) emptyList() else listOf(SyntheticGifts.ready5(SyntheticGen5.save()))
                else -> emptyList()
            }
            for ((i, bytes) in (real + made).withIndex()) {
                val name = "$code-${rom.nameWithoutExtension.hashCode().toUInt()}-$i"
                val ed: MonSaveEditor = if (gen4 != null) {
                    val game = NdsArt.readSaveTables(rom.path.toPath()) ?: continue
                    Gen4SaveEditor((Gen4SaveFile.parse(bytes) as? Gen4SaveFile.Parsed.Ok)?.save ?: continue, game)
                } else {
                    val game = NdsArt.readGen5SaveTables(rom.path.toPath()) ?: continue
                    Gen5SaveEditor((Gen5SaveFile.parse(bytes) as? Gen5SaveFile.Parsed.Ok)?.save ?: continue, game)
                }
                val album = (ed as GiftCardEditor).gifts ?: continue
                File(dir, "$name.sav").writeBytes(bytes)
                File(dir, "$name.txt").printWriter().use { out ->
                    out.println("ROM ${rom.path}\nSAVE ${File(dir, "$name.sav").path}")
                    fun held() = out.println("HELD " + album.held.joinToString("") { "${it.title}|${it.gift?.label(ed.game()) ?: "?"}|${if (it.waiting) 1 else 0};" })
                    fun read(file: ByteArray): GiftCard? {
                        val card = try { album.read(file) } catch (e: SaveEditRefused) { null to e.message }
                        val say = when (card) {
                            is GiftCard -> "${card.title}|${card.gift.label(ed.game())}|${album.refusal(card).orEmpty()}"
                            else -> "NO ${(card as Pair<*, *>).second}"
                        }
                        out.println("READ ${if (file.isEmpty()) "-" else file.joinToString("") { "%02x".format(it) }} $say")
                        return (card as? GiftCard)?.takeIf { album.refusal(it) == null }
                    }
                    held()
                    cards(gen4, r).forEach(::read)
                    // Some of them in, until the game has no room, on days of all kinds.
                    var k = 0
                    while (k < 30) {
                        val day = LocalDate(2000 + r.nextInt(80), 1 + r.nextInt(12), 1 + r.nextInt(28))
                        read(some(gen4, r)) ?.let { out.println("ADD ${day.year} ${day.month.ordinal + 1} ${day.day}"); album.add(it, day); held() }
                        k++
                    }
                    File(dir, "$name.out").writeBytes(ed.build())
                    out.println("OUT ${File(dir, "$name.out").path}")
                }
                n++
            }
        }
        println("written: $n")
        assertTrue(n > 0)
    }

    private fun gen4Saves(l: Gen4Layout) = when (l) {
        Gen4Layout.HGSS -> saves(gen4[0]) + saves(gen4[1])
        Gen4Layout.PLATINUM -> saves(gen4[2])
        else -> saves(gen4[3])
    }
    private fun MonSaveEditor.game(): SaveGameData = when (this) { is Gen4SaveEditor -> game; is Gen5SaveEditor -> game; else -> error("a DS save") }

    private fun title(r: java.util.Random) = (0..r.nextInt(30)).map { "ABC XYZ abc 019!?"[r.nextInt(17)] }.joinToString("")
    /** One the game may take: an item or a Pokémon, with or without its card, once or again. */
    private fun some(gen4: Gen4Layout?, r: java.util.Random): ByteArray {
        val number = 1 + r.nextInt(0x7FE)
        if (gen4 == null) return if (r.nextBoolean()) SyntheticGifts.itemCard5(1 + r.nextInt(100), title(r), number)
            else SyntheticGifts.monCard5(1 + r.nextInt(649), 1 + r.nextInt(500), title(r), number, egg = r.nextBoolean())
        val once = r.nextBoolean(); val hasCard = r.nextInt(4) != 0; val givesGift = r.nextInt(5) != 0; val passed = r.nextInt(3)
        val card = if (r.nextBoolean()) SyntheticGifts.card4(3, SyntheticGifts.word(1 + r.nextInt(100)), title(r), number, 0, once, hasCard, givesGift, passed)
            else SyntheticGifts.card4(1 + r.nextInt(2), SyntheticGifts.word(r.nextInt(4)) + SyntheticGen4.mon(r.nextInt().toLong() and 0xFFFFFFFFL, 1 + r.nextInt(493), 1000, level = 10, egg = r.nextBoolean()),
                title(r), number, 0, once, hasCard, givesGift, passed)
        if (r.nextBoolean()) card[0x152] = (card[0x152].toInt() or 0x10).toByte()
        card[2] = r.nextInt(256).toByte(); card[0x350] = r.nextInt(3).toByte()
        return if (r.nextInt(4) == 0) SyntheticGifts.bare(card) else card
    }

    /** Every item, species and move the games number, every kind, every letter, and what isn't a card at all. */
    private fun cards(gen4: Gen4Layout?, r: java.util.Random): List<ByteArray> = buildList {
        for (size in listOf(0, 1, 0xCB, 0xCC, 0xCD, 0x104, 0x358, 0x400)) { add(ByteArray(size)); add(ByteArray(size).also(r::nextBytes)) }
        if (gen4 == null) {
            for (i in 0..700) add(SyntheticGifts.itemCard5(i, title(r), 1 + r.nextInt(2100)))
            for (s in 0..655) add(SyntheticGifts.monCard5(s, r.nextInt(565), title(r), 1 + r.nextInt(2047), form = r.nextInt(2), egg = r.nextInt(3) == 0)
                .also { if (r.nextInt(3) == 0) SyntheticSave.le16(it, 0x10, r.nextInt(660)) })
            for (k in 0..5) add(SyntheticGifts.itemCard5(17, "K", 5).also { it[0xB3] = k.toByte() })
            for (c in listOf(0x20, 0x246D, 0x246E, 0xE9, 0x3042, 0x2026)) add(SyntheticGifts.itemCard5(17, "ab", 5).also { SyntheticSave.le16(it, 0x62, c) })
        } else {
            for (i in 0..560) add(SyntheticGifts.itemCard4(i, title(r), r.nextInt(2100), r.nextInt(3).let { if (it == 0) r.nextInt(8192).toLong() else 0 }, r.nextBoolean()))
            for (s in 0..497) add(SyntheticGifts.monCard4(SyntheticGen4.mon(r.nextInt().toLong() and 0xFFFFFFFFL, s, 500, level = 5, egg = r.nextInt(3) == 0, item = if (r.nextInt(3) == 0) r.nextInt(545) else 0),
                title(r), r.nextInt(2047), egg = r.nextInt(3) == 0))
            for (k in 0..17) for (b in 0..30 step 3) add(SyntheticGifts.card4(k, SyntheticGifts.word(b), "KIND $k", 5))
            for (c in 1..0x1ED step 30) add(SyntheticGifts.itemCard4(17, "", 5).also { for (j in 0 until 30) SyntheticSave.le16(it, 0x104 + j * 2, c + j) })
        }
    }
}
