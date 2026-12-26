package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import java.io.File
import okio.Path.Companion.toPath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Every Black / White save on this machine linked to copies of every Black 2 / White 2 one (skipped where there are none). */
class SaveMemoryLinkRealTest {
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")
    private val home = File(System.getProperty("user.home"))

    private fun saves(layout: Gen5Layout): List<Pair<String, Gen5SaveFile>> =
        (listOf(nds, File(home, "Documents/RetroArch/saves/mGBA"), File(home, "Downloads")) + File(nds, "backups").listFiles().orEmpty().sorted())
            .flatMap { it.listFiles { f -> f.isFile && f.extension == "sav" && f.length() in 0x80000L..0x80200L }.orEmpty().sorted() }
            .mapNotNull { f -> (Gen5SaveFile.parse(f.readBytes()) as? Gen5SaveFile.Parsed.Ok)?.save?.takeIf { it.layout == layout }?.let { "${f.parentFile.name}/${f.name}" to it } }
            .distinctBy { it.second.bytes.contentHashCode() }

    @Test
    fun theyLink() {
        val rom = File(nds, "Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced).nds").takeIf { it.isFile }
        assumeTrue("no Black 2 cart", rom != null)
        val game = NdsArt.readGen5SaveTables(rom!!.path.toPath())!!
        assertEquals("A TRIPLE TEAM", game.memoryTitles.first())
        assertEquals("MEETING FRIENDS, SAYING GOOD-BYE", game.memoryTitles.last())
        assertTrue(game.memoryHints.toString(), game.memoryHints.size == 8 && game.memoryHints.all { it.isNotBlank() && '\n' !in it })
        val sources = saves(Gen5Layout.BW)
        val targets = saves(Gen5Layout.B2W2)
        assumeTrue("no saves of both", sources.isNotEmpty() && targets.isNotEmpty())
        val out = System.getenv("MEMORY_LINK_OUT")?.let(::File)
        var n = 0
        for ((sn, s) in sources) {
            val from = runCatching { SaveMemoryLink.Source.of(s) }.getOrElse { println("$sn: ${it.message}"); null } ?: continue
            for ((tn, t) in targets) {
                val e = Gen5SaveEditor(t, game)
                val had = e.memoryLink
                if (had == null) { println("$tn: no link (${e.linkable})"); continue }
                val plan = e.planLink(from)
                println("$sn (${from.trainer.name}) > $tn (${e.data.trainerName}): had ${had.memories.count { it.open }}, opens ${plan.opens.map { it.title }}, ${plan.kinds}, instead of ${plan.replaces?.name}")
                if (plan.nothingNew) continue
                e.link(from)
                val b = e.build()
                assertArrayEquals("$tn: the save proper", t.bytes.copyOf(0x7E800), b.copyOf(0x7E800))
                assertArrayEquals("$tn: after the block", t.bytes.copyOfRange(0x7EA20, t.bytes.size), b.copyOfRange(0x7EA20, b.size))
                val again = Gen5SaveEditor((Gen5SaveFile.parse(b) as Gen5SaveFile.Parsed.Ok).save, game)
                assertTrue(again.planLink(from).nothingNew)
                assertEquals(had.memories.count { it.open } + plan.opens.size, again.memoryLink!!.memories.count { it.open })
                out?.let { File(it, "${n}.sav").writeBytes(b); println("$n.sav") }
                n++
            }
        }
        System.getenv("MEMORY_LINK_BACK")?.let(::File)?.takeIf { it.isFile }?.let { f ->
            val e = Gen5SaveEditor((Gen5SaveFile.parse(f.readBytes()) as Gen5SaveFile.Parsed.Ok).save, game)
            println("back: ${e.memoryLink?.memories?.filter { it.open }?.map { it.title }} ${e.memoryLink?.linked?.mapValues { it.value.name }}")
            assertTrue("the game kept it", e.memoryLink!!.memories.any { it.open })
        }
        assertTrue(n > 0)
    }
}
