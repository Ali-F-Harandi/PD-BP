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

    @Test
    fun theGameBoySaves() {
        var n = 0
        for (f in gbc.listFiles().orEmpty().filter { it.name.startsWith("Pokemon - ") }.sorted()) {
            val rom = f.readBytes()
            val cart = GbCart.forSha1(MessageDigest.getInstance("SHA-1").digest(rom).joinToString("") { "%02x".format(it) }) ?: continue
            val sav = File(played, f.nameWithoutExtension + ".sav").takeIf { it.isFile } ?: continue
            val save = (GbSaveFile.parse(sav.readBytes(), cart.layout) as? GbSaveFile.Parsed.Ok)?.save ?: continue
            assertNotNull(look(cart.name, GbSaveEditor(save, GbGameData.read(cart, rom)!!)))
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
