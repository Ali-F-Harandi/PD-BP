package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.RomIdentityReader
import java.io.File
import java.security.MessageDigest
import okio.Path.Companion.toPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The JOURNEY page read from every save on this machine (skipped where there are none, only ever read), and BRING BACK on copies. */
class SaveJourneyRealTest {
    init { SaveEditorHacks.enabled = true }

    private val gba = File(RETAIL_ROM_DIR)
    private val gbc = File(gba.parentFile, "gbc")
    private val nds = File(gba.parentFile, "nds")
    private val home = File(System.getProperty("user.home"))
    private val played = File(home, "Documents/RetroArch/saves/mGBA")

    /** Prints what the page would say and checks that none of it is nonsense. */
    private fun look(name: String, e: MonSaveEditor): SaveJourney? {
        val before = e.snapshot().parts
        val j = SaveJourney.read(e) ?: return null.also { println("$name: no page") }
        e.snapshot().parts.zip(before).forEach { (a, b) -> assertTrue("$name: reading changed it", a.contentEquals(b)) }
        val g = e.data.game
        println(
            "$name: bosses ${j.bosses?.let { b -> "${b.count { it.done }}/${b.size}" }}" +
                " | once ${j.once?.filter { it.state != SaveJourney.Met.NOT_YET }?.map { "${it.name} ${it.state}${if (it.canReturn) " (can return)" else ""}" }}" +
                " | day care ${j.dayCares?.map { d -> d.mons.map { "${g.speciesName(it.mon.species)} ${it.level}>${it.levelNow}" } + if (d.eggWaiting) listOf("EGG") else emptyList() }}" +
                " | roaming ${j.roaming?.map { "${g.speciesName(it.species)} ${it.level} ${it.hp}/${it.maxHp}${if (it.shiny) " shiny" else ""}" }}" +
                " | fame ${j.fame?.size}, eggs ${j.fame?.sumOf { t -> t.mons.count { it.egg } }} ${j.fame?.take(2)?.map { t -> "#${t.number} ${t.date} ${t.mons.map { "${it.name} ${it.level}" }}" }}",
        )
        for (d in j.dayCares.orEmpty()) for (m in d.mons) assertTrue(name, m.level in 1..100 && m.levelNow in m.level..100)
        for (r in j.roaming.orEmpty()) assertTrue("$name ${r.hp}/${r.maxHp}", r.maxHp == 0 || r.hp in 0..r.maxHp)
        for (t in j.fame.orEmpty()) assertTrue(name, t.mons.size in 1..6 && t.mons.all { (it.egg || it.level in 1..100) && it.name.isNotBlank() })
        val numbers = j.fame.orEmpty().map { it.number }.filter { it > 0 }
        assertEquals(name, numbers.sortedDescending().distinct(), numbers)
        return j
    }

    /** JOURNEY_DUMP: a folder for what the page reads in every save, and in a copy with all of it planted, for 3ds/test/journey_test.c to compare. */
    private val dump = System.getenv("JOURNEY_DUMP")?.let(::File)

    private fun lines(e: MonSaveEditor): String = buildString {
        val j = SaveJourney.read(e) ?: return "none\n"
        val g = e.data.game
        j.bosses?.forEach { append("B ${it.title}|${it.where}|${it.done}\n") }
        j.once?.forEach { append("M ${it.name}|${it.state}|${it.canReturn}\n") }
        j.pickups?.forEach { append("I ${it.place}|${it.where}|${it.item}|${it.quantity}|${it.hidden}|${it.taken}\n") }
        for (d in j.dayCares.orEmpty()) {
            append("D ${d.name ?: "-"}|${d.eggWaiting}\n")
            for (m in d.mons) append("d ${g.speciesName(m.mon.species)}|${m.mon.nickname?.ifBlank { null } ?: g.speciesName(m.mon.species)}|${m.level}|${m.levelNow}\n")
        }
        append("R ${j.roaming?.size ?: -1}\n")
        j.roaming?.forEach { append("r ${g.speciesName(it.species)}|${it.level}|${it.hp}|${it.maxHp}|${it.shiny}\n") }
        for (t in j.fame.orEmpty()) {
            append("F ${t.number}|${t.date?.let { (y, m, d) -> "$y-$m-$d" } ?: "-"}\n")
            for (m in t.mons) append("f ${if (m.egg) "EGG" else "${m.species}|${m.name}|${m.level}|${m.shiny}"}\n")
        }
    }

    /** [e] as it is in [sav], then a few copies with everything planted by [plant] (which [open] reads again). */
    private fun dump(name: String, e: MonSaveEditor, sav: File, rom: File, open: (ByteArray) -> MonSaveEditor) {
        val out = dump ?: return
        File(out, "$name.txt").writeText("${sav.path}\n${rom.path}\n${lines(e)}")
        if (PlantedJourney.all(e).isEmpty()) return // nobody to leave at the Day Care
        for (n in 1..3) {
            val planted = PlantedJourney(java.util.Random(n * 7919L + name.hashCode())).plant(open(sav.readBytes()))
            val file = File(out, "$name planted $n.sav").also { it.writeBytes(planted) }
            val back = open(planted)
            val j = SaveJourney.read(back)!!
            assertTrue("$name: nothing planted", j.fame!!.size > 3 && j.dayCares!!.any { it.mons.isNotEmpty() } && j.roaming?.isEmpty() != true)
            File(out, "$name planted $n.txt").writeText("${file.path}\n${rom.path}\n${lines(back)}")
        }
    }

    @Test
    fun theGameBoySaves() {
        var n = 0
        for (f in gbc.listFiles().orEmpty().filter { it.name.startsWith("Pokemon - ") }.sorted()) {
            val rom = f.readBytes()
            val cart = GbCart.forSha1(MessageDigest.getInstance("SHA-1").digest(rom).joinToString("") { "%02x".format(it) }) ?: continue
            val sav = File(played, f.nameWithoutExtension + ".sav").takeIf { it.isFile } ?: continue
            val save = (GbSaveFile.parse(sav.readBytes(), cart.layout) as? GbSaveFile.Parsed.Ok)?.save ?: continue
            val data = GbGameData.read(cart, rom)!!
            val e = GbSaveEditor(save, data)
            assertNotNull(look(cart.name, e))
            dump(cart.name, e, sav, f) { b -> GbSaveEditor((GbSaveFile.parse(b, cart.layout) as GbSaveFile.Parsed.Ok).save, data) }
            n++
        }
        assumeTrue("no Game Boy saves", n > 0)
    }

    @Test
    fun theGbaSaves() {
        val dirs = listOf(played, gba, File(gba.parentFile, "rom saves from discord/saves"))
        var n = 0
        for (rom in gba.listFiles { f -> f.name.endsWith(".gba") }.orEmpty().sortedBy { it.name }) {
            val reader = RomIdentityReader.forPath(rom.absolutePath.toPath())
            val format = Gen3SaveReader.formatFor(reader, rom.path) { rom.length() } ?: continue
            for (sav in dirs.flatMap { d -> listOf("sav", "srm").map { File(d, "${rom.nameWithoutExtension}.$it") } }.filter { it.isFile }) {
                val ready = Gen3SaveReader.open(sav.absolutePath.toPath(), format, Gen3SaveReader.rulesFor(reader, format, rom.path)) as? Gen3SaveReader.Result.Ready ?: continue
                val e = Gen3SaveEditor(ready.save)
                val j = look("${rom.nameWithoutExtension}.${sav.extension}", e)
                assertEquals(rom.name, format.retail, j != null)
                if (j != null) comesBack(rom.name, e)
                if (j != null && rom.name.startsWith("Pokemon - ")) dump("${rom.nameWithoutExtension} ${sav.extension} ${sav.parentFile.name}", e, sav, rom) { b ->
                    val f = File.createTempFile("journey", ".sav").also { it.writeBytes(b) }
                    try { Gen3SaveEditor((Gen3SaveReader.open(f.absolutePath.toPath(), format, Gen3SaveReader.rulesFor(reader, format, rom.path)) as Gen3SaveReader.Result.Ready).save) } finally { f.delete() }
                }
                n++
            }
        }
        assumeTrue("no GBA saves", n > 0)
    }

    @Test
    fun theDsSaves() {
        val folders = listOf(nds, played, File(home, "Downloads")) + File(nds, "backups").listFiles().orEmpty().sorted()
        val named = mapOf(
            "Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced)" to listOf("Pokemon Black 2 Version", "Pokemon Black 2 Save 2"),
            "Pokemon - White Version 2 (USA, Europe) (NDSi Enhanced)" to listOf("Pokemon White 2 Version"),
        )
        var n = 0
        for (rom in nds.listFiles { f -> f.name.startsWith("Pokemon - ") && f.name.endsWith(".nds") }.orEmpty().sortedBy { it.name }) {
            for (sav in folders.flatMap { d -> (listOf(rom.nameWithoutExtension) + named[rom.nameWithoutExtension].orEmpty()).map { File(d, "$it.sav") } }.filter { it.isFile && it.length() >= 0x80000 }) {
                val e = ds(rom, sav.readBytes()) ?: continue
                val j = look("${rom.nameWithoutExtension} (${sav.parentFile.name})", e)
                if (j != null) comesBack(rom.name, e)
                if (j != null) dump("${rom.nameWithoutExtension} (${sav.parentFile.name}) ${sav.nameWithoutExtension}", e, sav, rom) { ds(rom, it)!! }
                n++
            }
        }
        assumeTrue("no DS saves", n > 0)
    }

    private fun ds(rom: File, bytes: ByteArray): MonSaveEditor? =
        (Gen4SaveFile.parse(bytes) as? Gen4SaveFile.Parsed.Ok)?.let { s -> NdsArt.readSaveTables(rom.path.toPath())?.let { Gen4SaveEditor(s.save, it) } }
            ?: (Gen5SaveFile.parse(bytes) as? Gen5SaveFile.Parsed.Ok)?.let { s -> NdsArt.readGen5SaveTables(rom.path.toPath())?.let { Gen5SaveEditor(s.save, it) } }

    /** BRING BACK on [e]: every one offered comes back by its one flag alone, and every other is refused with nothing changed. */
    private fun comesBack(name: String, e: MonSaveEditor) {
        for (met in SaveJourney.read(e)!!.once.orEmpty()) {
            val before = e.snapshot()
            if (!met.canReturn) {
                val refused = runCatching { SaveJourney.bringBack(e, met.id) }.exceptionOrNull()
                assertTrue("$name ${met.name}", refused is SaveEditRefused)
                assertEquals("$name ${met.name}", 0, bitsChanged(before, e.snapshot()))
                continue
            }
            SaveJourney.bringBack(e, met.id)
            assertEquals("$name ${met.name}", 1, bitsChanged(before, e.snapshot()))
            val now = SaveJourney.read(e)!!.once!!.first { it.id == met.id }
            assertEquals(SaveJourney.Met.NOT_YET, now.state)
            assertFalse(now.canReturn)
            println("  $name: ${met.name} brought back")
            e.restore(before)
        }
        putsBack(name, e)
    }

    /** PUT BACK on every item [e]'s save has taken: its one flag alone, and one still lying there is refused. */
    private fun putsBack(name: String, e: MonSaveEditor) {
        val items = SaveJourney.pickups(e) ?: return
        assertTrue(name, items.size > 200 && items.none { it.place == "?" } && items.map { it.flag }.toSet().size == items.size)
        val before = e.snapshot()
        for (p in items) {
            if (!p.taken) {
                assertTrue("$name ${p.name}", runCatching { SaveJourney.putBack(e, p.flag) }.exceptionOrNull() is SaveEditRefused)
                assertEquals("$name ${p.name}", 0, bitsChanged(before, e.snapshot()))
                continue
            }
            SaveJourney.putBack(e, p.flag)
            assertEquals("$name ${p.name}", 1, bitsChanged(before, e.snapshot()))
            assertFalse(SaveJourney.pickups(e)!!.first { it.flag == p.flag }.taken)
            e.restore(before)
        }
        println("  $name: ${items.count { it.taken }}/${items.size} items taken")
    }

    /**
     * A save with a legendary that got away and the same save with it brought back, written to JOURNEY_OUT to load in the games;
     * JOURNEY_BACK has the second one after the game saved it again.
     */
    @Test
    fun theWrittenSaveInTheGames() {
        val out = System.getenv("JOURNEY_OUT")?.let(::File)
        val back = System.getenv("JOURNEY_BACK")?.let(::File)
        var n = 0
        fun check(name: String, id: OneTime, e: MonSaveEditor, open: (ByteArray) -> MonSaveEditor) {
            out?.let { File(it, "$name gone.sav").writeBytes(e.build()) }
            SaveJourney.bringBack(e, id)
            val written = e.build()
            out?.let { File(it, "$name.sav").writeBytes(written) }
            fun state(b: ByteArray) = SaveJourney.read(open(b))!!.once!!.first { it.id == id }.state
            assertEquals(name, SaveJourney.Met.NOT_YET, state(written))
            back?.let { File(it, "$name.sav") }?.takeIf { it.isFile }?.let {
                assertEquals("$name after the game saved", SaveJourney.Met.NOT_YET, state(it.readBytes())); println("$name: the game kept it")
            }
            n++
        }
        for ((name, id, gone, clear) in listOf(
            Quad("Emerald Version (USA, Europe)", OneTime.LUGIA, 0x1DD, 0x864), Quad("FireRed Version (USA, Europe) (Rev 1)", OneTime.LUGIA, 0x2F5, 0x82C),
        )) {
            val rom = File(gba, "Pokemon - $name.gba").takeIf { it.isFile } ?: continue
            val reader = RomIdentityReader.forPath(rom.absolutePath.toPath())
            val format = Gen3SaveReader.formatFor(reader, rom.path) { rom.length() } ?: continue
            val sav = listOf("srm", "sav").map { File(played, "${rom.nameWithoutExtension}.$it") }.firstOrNull { it.isFile } ?: continue
            fun open(b: ByteArray): MonSaveEditor {
                val f = File.createTempFile("journey", ".sav").also { it.writeBytes(b) }
                try { return Gen3SaveEditor((Gen3SaveReader.open(f.absolutePath.toPath(), format, Gen3SaveReader.rulesFor(reader, format, rom.path)) as Gen3SaveReader.Result.Ready).save) } finally { f.delete() }
            }
            val e = open(sav.readBytes())
            val s = e.snapshot()
            for (flag in listOf(gone, clear)) (format.flagsOff + flag / 8).let { s.parts[1][it] = (s.parts[1][it].toInt() or (1 shl (flag % 8))).toByte() }
            e.restore(s)
            check(name, id, e, ::open)
        }
        // A real one: SNORLAX beaten in a HeartGold save.
        val rom = File(nds, "Pokemon - HeartGold Version (USA).nds")
        val sav = File(nds, "backups").listFiles().orEmpty().sorted().map { File(it, rom.nameWithoutExtension + ".sav") }.firstOrNull { it.isFile && it.length() >= 0x80000 }
        if (rom.isFile && sav != null) ds(rom, sav.readBytes())?.let { e -> if (SaveJourney.read(e)!!.once!!.first { it.id == OneTime.SNORLAX }.canReturn) check("HeartGold Version (USA)", OneTime.SNORLAX, e) { b -> ds(rom, b)!! } }
        assumeTrue("no carts with a save", n > 0)
    }

    private data class Quad(val name: String, val id: OneTime, val gone: Int, val clear: Int)

    private fun bitsChanged(a: EditorSnapshot, b: EditorSnapshot): Int =
        a.parts.zip(b.parts).sumOf { (x, y) -> x.indices.sumOf { ((x[it].toInt() xor y[it].toInt()) and 0xFF).countOneBits() } }
}

/** Fills a save's Day Care, roaming Pokémon, flags and Hall of Fame with made-up ones, where each game keeps them (SaveJourney.kt's places). */
private class PlantedJourney(private val r: java.util.Random) {
    private fun put(b: ByteArray, o: Int, v: Long, n: Int) { for (i in 0 until n) b[o + i] = (v shr (8 * i)).toByte() }
    private fun bits(b: ByteArray, o: Int, n: Int) { for (i in 0 until n) b[o + i] = r.nextInt(256).toByte() }
    /** A Pokémon of the save. */
    private fun some(e: MonSaveEditor): SaveMon = all(e).let { it[r.nextInt(it.size)] }

    companion object {
        fun all(e: MonSaveEditor): List<SaveMon> {
            val d = e.data
            val places = (0 until d.partyCount).map { MonRef.Party(it) } + (0 until d.boxCount).flatMap { b -> (0 until d.game.traits.boxSlots).map { MonRef.Pc(BoxSlot(b, it)) } }
            return places.mapNotNull { runCatching { d.mon(it) }.getOrNull()?.first }.filter { !it.isEmpty && !it.isBadEgg && !it.isEgg }
        }
    }

    fun plant(e: MonSaveEditor): ByteArray = when (e) {
        is Gen3SaveEditor -> gen3(e)
        is Gen4SaveEditor -> gen4(e)
        is Gen5SaveEditor -> gen5(e)
        is GbSaveEditor -> gb(e)
        else -> error("no such save")
    }

    private fun roamer(b: ByteArray, ivs: Int, active: Int, species: Int) {
        put(b, ivs, r.nextInt().toLong(), 4)
        put(b, ivs + 4, r.nextInt().toLong(), 4)
        put(b, ivs + 8, species.toLong(), 2)
        put(b, ivs + 10, r.nextInt(40).toLong(), 2)
        b[ivs + 12] = (5 + r.nextInt(90)).toByte()
        b[ivs + 13] = 0
        b[active] = 1
    }

    private fun gen3(e: Gen3SaveEditor): ByteArray {
        val f = e.file.format
        val emerald = f == Gen3SaveFormat.EMERALD
        val frlg = f == Gen3SaveFormat.FIRERED_LEAFGREEN
        val s = e.snapshot()
        val b = s.parts[1]
        bits(b, f.flagsOff + 1, 0x11F)
        val at = if (emerald) 0x3030 else if (frlg) 0x2F80 else 0x2F9C
        val rs = !emerald && !frlg
        for (i in 0..1) {
            (some(e) as Gen3BoxMon).encode().copyInto(b, at + i * (if (rs) 0x50 else 0x8C))
            put(b, if (rs) at + 0x110 + i * 4 else at + i * 0x8C + 0x88, r.nextInt(60000).toLong(), 4)
        }
        put(b, at + 0x118, r.nextInt(2).toLong(), if (emerald) 4 else 2)
        if (frlg) { (some(e) as Gen3BoxMon).encode().copyInto(b, 0x3C98); put(b, 0x3C98 + 0x88, r.nextInt(9000).toLong(), 4) }
        (if (emerald) 0x31DC else if (frlg) 0x30D0 else 0x3144).let { roamer(b, it, it + 0x13, 1 + r.nextInt(251)) }
        e.restore(s)
        val raw = e.build()
        val data = ByteArray(2 * 0xF80)
        for (t in 0 until (if (r.nextBoolean()) 50 else 7)) for (m in 0 until 1 + r.nextInt(6)) {
            val o = t * 120 + m * 20
            bits(data, o, 8)
            if (r.nextInt(4) == 0) { put(data, o + 4, 0, 4); put(data, o, 0x00010001, 4) }
            put(data, o + 8, (if (r.nextInt(9) == 0) 412 else if (r.nextBoolean()) 1 + r.nextInt(251) else 277 + r.nextInt(134)).toLong() or ((1L + r.nextInt(100)) shl 9), 2)
            val letters = r.nextInt(11)
            for (c in 0 until 10) data[o + 10 + c] = (if (c < letters) 0xBB + r.nextInt(52) else 0xFF).toByte()
        }
        for (i in 0..1) {
            val o = (28 + i) * 0x1000
            data.copyInto(raw, o, i * 0xF80, (i + 1) * 0xF80)
            var sum = 0L
            for (k in 0 until 0xF80 step 4) sum += u32(raw, o + k)
            put(raw, o + 0xFF4, ((sum shr 16) and 0xFFFF) + (sum and 0xFFFF), 2)
            put(raw, o + 0xFF6, 0, 2)
            put(raw, o + 0xFF8, 0x08012025, 4)
        }
        return raw
    }

    private fun dsFame(b: ByteArray, at: Int, slots: Int, letter: (Int) -> Int, last: Int) {
        val total = 4 + r.nextInt(slots * 2)
        for (t in 0 until minOf(slots, total)) {
            val o = at + t * 0x16C
            for (m in 0 until 1 + r.nextInt(6)) {
                val p = o + m * 0x3C
                put(b, p, 1L + r.nextInt(last), 2)
                b[p + 2] = (1 + r.nextInt(100)).toByte()
                bits(b, p + 4, 8)
                if (r.nextInt(4) == 0) { put(b, p + 4, 0x00010001, 4); put(b, p + 8, 0, 4) }
                val letters = r.nextInt(11)
                for (c in 0 until 11) put(b, p + 0xC + c * 2, if (c < letters) letter(r.nextInt(26)).toLong() else 0xFFFF, 2)
            }
            put(b, o + 0x168, 26L + r.nextInt(3), 2)
            b[o + 0x16A] = r.nextInt(14).toByte()
            b[o + 0x16B] = (1 + r.nextInt(31)).toByte()
        }
        put(b, at + slots * 0x16C, (total % slots).toLong(), 4)
        put(b, at + slots * 0x16C + 4, total.toLong(), 4)
    }

    private fun gen4(e: Gen4SaveEditor): ByteArray {
        val l = e.file.layout
        val johto = l == Gen4Layout.HGSS
        val platinum = l == Gen4Layout.PLATINUM
        val s = e.snapshot()
        val b = s.parts[0]
        if (johto) bits(b, 0xDE4 + 0x170 * 2 + 1, 2912 / 8 - 1) else if (platinum) bits(b, 0xDAC + 288 * 2 + 1, 2912 / 8 - 1)
        val at = if (johto) 0x15FC else if (platinum) 0x1654 else 0x141C
        for (i in 0..1) { (some(e) as Gen4BoxMon).encode().copyInto(b, at + i * 0xEC); put(b, at + i * 0xEC + 0xE8, r.nextInt(60000).toLong(), 4) }
        put(b, at + 2 * 0xEC, r.nextInt(2).toLong(), 4)
        if (johto || platinum) for (i in 0 until if (johto) 4 else 6) (if (johto) 0x68B4 else 0x7FF4).let { roamer(b, it + i * 0x14 + 4, it + i * 0x14 + 0x12, 1 + r.nextInt(493)) }
        e.restore(s)
        val raw = e.build()
        for (half in 0..1) {
            val o = half * Gen4SaveFile.HALF + if (johto) 0x23000 else 0x20000
            raw.fill(0, o, o + 0x2AB0 + 0x10)
            dsFame(raw, o, 30, { 0x12B + it }, 493)
            put(raw, o + 0x2AB0, 0x20060623, 4)
            put(raw, o + 0x2AB4, 5L + r.nextInt(9) * 2 + half, 4)
            put(raw, o + 0x2AB8, 0x2AB0, 4)
            put(raw, o + 0x2ABE, Gen4SaveFile.crc16(raw, o, 0x2AB0 + 0xE).toLong(), 2)
        }
        return raw
    }

    private fun gen5(e: Gen5SaveEditor): ByteArray {
        val first = e.file.layout == Gen5Layout.BW
        val s = e.snapshot()
        val b = s.parts[0]
        val vars = if (first) 0x20100 else 0x1FF00
        bits(b, vars + (if (first) 0x13E else 0x1AF) * 2 + 1, (if (first) 0xB60 else 0xBF8) / 8 - 1)
        for (i in 0..1) {
            val o = (if (first) 0x20E00 else 0x20D00) + i * 0xE4
            put(b, o, if (i == 0 || r.nextBoolean()) 1 else 0, 4)
            (some(e) as Gen5BoxMon).encode().copyInto(b, o + 4)
            put(b, o + 0xE0, r.nextInt(60000).toLong(), 4)
        }
        e.restore(s)
        val raw = e.build()
        for (o in if (first) listOf(0x7C800, 0x7E000) else listOf(0x74000, 0x75800)) {
            val end = 15 * 0x16C + 8
            raw.fill(0, o, o + end + 4)
            dsFame(raw, o, 15, { 'A'.code + it }, 649)
            put(raw, o + end + 2, Gen4SaveFile.crc16(raw, o, end).toLong(), 2)
        }
        return raw
    }

    private fun gb(e: GbSaveEditor): ByteArray {
        val l = e.file.layout
        val gen1 = l.gen == 1
        val crystal = l == GbLayout.CRYSTAL
        val s = e.snapshot()
        val d = s.parts[0]
        bits(d, l.events + 1, (if (gen1) 320 else 256) - 1)
        bits(d, l.badges, l.badgeBytes)
        fun care(at: Int) {
            val m = some(e) as GbBoxMon
            val rec = m.encode()
            rec.copyInto(d, at, rec.size - 12, rec.size - 1)
            rec.copyInto(d, at + 11, rec.size - 23, rec.size - 12)
            rec.copyInto(d, at + 22, 0, l.boxMon)
            d[at + 22 + if (gen1) 3 else 31] = (2 + r.nextInt(5)).toByte()
        }
        fun name(o: Int, n: Int) { val k = r.nextInt(n); for (c in 0 until n) d[o + c] = if (c < k) (0x80 + r.nextInt(26)).toByte() else 0x50 }
        if (gen1) {
            d[0x2CF4] = 1
            care(0x2CF5)
            val won = 4 + r.nextInt(80)
            d[0x284E] = won.toByte()
            for (t in 0 until minOf(won, 50)) for (m in 0 until 6) {
                val o = 0x598 + t * 96 + m * 16
                d[o] = if (m > t % 6) 0xFF.toByte() else r.nextInt(190).toByte()
                d[o + 1] = (1 + r.nextInt(100)).toByte()
                name(o + 2, 11)
            }
        } else {
            val man = l.firstUnown + 1
            d[man] = (if (r.nextBoolean()) 0x41 else 1).toByte()
            care(man + 1)
            d[man + 55] = r.nextInt(2).toByte()
            care(man + 58)
            for (i in 0 until if (crystal) 2 else 3) {
                val o = (if (crystal) 0x2B5D else 0x2B82) + i * 7
                d[o] = (243 + i).toByte(); d[o + 1] = 40; d[o + 4] = r.nextInt(120).toByte()
            }
            for (t in 0 until 30) {
                val o = (if (crystal) 0x32C0 else 0x321A) + t * 98
                d[o] = (if (t < 25) 40 - t else 0).toByte()
                for (m in 0 until 6) {
                    val p = o + 1 + m * 16
                    d[p] = if (m > t % 6) 0xFF.toByte() else (1 + r.nextInt(251)).toByte()
                    d[p + 3] = if (r.nextInt(3) == 0) 0x2A else 0x11
                    d[p + 4] = 0xAA.toByte()
                    d[p + 5] = (1 + r.nextInt(100)).toByte()
                    name(p + 6, 10)
                }
            }
        }
        e.restore(s)
        return e.build()
    }
}
