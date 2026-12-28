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

    /**
     * For the C copy (3ds/core/pd_memory_link.c, `make -C 3ds test-memory-link LINKS=<folder>`): with MEMORY_LINK_DUMP=<folder>, this
     * machine's saves (with none, made-up ones) and thousands of changed copies of them linked, each with the answer. Never in the repo.
     */
    @Test
    fun linksForTheComputers() {
        val out = System.getenv("MEMORY_LINK_DUMP")?.let(::File)
        assumeTrue("no MEMORY_LINK_DUMP", out != null)
        out!!.mkdirs()
        val sources = saves(Gen5Layout.BW).map { it.second } + SyntheticMemoryLink.black() + SyntheticMemoryLink.black(name = "Hilda", won = false, badges = 3, props = 0)
        val targets = saves(Gen5Layout.B2W2).map { it.second } + SyntheticMemoryLink.black2().file + SyntheticMemoryLink.black2(propCase = true).file
        sources.forEachIndexed { i, s -> File(out, "from$i.sav").writeBytes(s.bytes) }
        targets.forEachIndexed { i, s -> File(out, "into$i.sav").writeBytes(s.bytes) }
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        fun hex(s: String) = hex(s.encodeToByteArray()).ifEmpty { "-" }
        // The runs of bytes that differ, as "offset:hex,...".
        fun patch(was: ByteArray, now: ByteArray): String {
            val runs = mutableListOf<String>()
            var i = 0
            while (i < was.size) {
                if (was[i] == now[i]) { i++; continue }
                val from = i
                while (i < was.size && was[i] != now[i]) i++
                runs += "%x:%s".format(from, hex(now.copyOfRange(from, i)))
            }
            return runs.joinToString(",").ifEmpty { "-" }
        }
        val rnd = kotlin.random.Random(2026)
        fun le16(b: ByteArray, o: Int, v: Int) { b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte() }
        fun someBits(b: ByteArray, o: Int, len: Int, times: Int) = repeat(times) { val i = o + rnd.nextInt(len); b[i] = (b[i].toInt() xor (1 shl rnd.nextInt(8))).toByte() }
        fun from(s: Gen5SaveFile): ByteArray {
            val b = s.bytes.copyOf()
            val l = Gen5Layout.BW
            if (rnd.nextInt(3) == 0) le16(b, 0x19404, 0x41 + rnd.nextInt(26))
            if (rnd.nextInt(4) == 0) b[0x19400 + 0x1F] = (19 + rnd.nextInt(4)).toByte()
            for (f in listOf(2400, 2401, 2427) + (681..685)) if (rnd.nextInt(3) == 0) someFlag(b, 0x20100 + 0x27C, f)
            for (w in listOf(0x30, 0x8E, 0xBC)) if (rnd.nextInt(3) == 0) le16(b, 0x20100 + w * 2, rnd.nextInt(4))
            if (rnd.nextInt(2) == 0) b[l.money + 4] = rnd.nextInt(256).toByte()
            if (rnd.nextInt(2) == 0) someBits(b, 0x1F700 + 0x258, 0x20, rnd.nextInt(160))
            if (rnd.nextInt(2) == 0) le16(b, 0x1F700 + 0x252, rnd.nextInt(3))
            if (rnd.nextInt(3) == 0) someBits(b, 0x23B00, 0x168, 3)
            for ((off, len, i) in listOf(Triple(0x19400, 0x68, 27), Triple(0x1F700, 0x2A4, 42), Triple(0x20100, 0x3EC, 45), Triple(l.money, 0xEC, 52), Triple(0x23B00, 0x16C, 66))) {
                val crc = Gen4SaveFile.crc16(b, off, len)
                le16(b, off + len + 2, if (rnd.nextInt(60) == 0) crc xor 1 else crc)
                le16(b, l.checksums + i * 2, if (rnd.nextInt(60) == 0) crc xor 1 else crc)
            }
            le16(b, l.checksumsCrc, Gen4SaveFile.crc16(b, l.checksums, l.checksumsLen))
            return b
        }
        fun into(s: Gen5SaveFile, before: ByteArray?): ByteArray {
            val b = s.bytes.copyOf()
            if (rnd.nextInt(3) == 0) b[0x1F700 + 0x2A0] = rnd.nextInt(2).toByte()
            if (rnd.nextInt(3) == 0) someBits(b, 0x1F700 + 0x258, 0x20, rnd.nextInt(200))
            if (rnd.nextInt(3) == 0) someBits(b, 0x25828, 0x38, 4)
            if (before != null) before.copyInto(b, SaveMemoryLink.BLOCK)
            if (rnd.nextInt(20) == 0) someBits(b, SaveMemoryLink.BLOCK, SaveMemoryLink.BLOCK_LEN, 1)
            return b
        }
        fun parsed(b: ByteArray) = (Gen5SaveFile.parse(b) as Gen5SaveFile.Parsed.Ok).save
        val game = SyntheticMemoryLink.game
        val lines = mutableListOf<String>()
        nds.listFiles { f -> f.extension == "nds" }.orEmpty().sorted().forEach { f ->
            val code = java.io.RandomAccessFile(f, "r").use { r -> r.seek(12); ByteArray(4).also(r::readFully).decodeToString() }
            if (!code.startsWith("IRE") && !code.startsWith("IRD")) return@forEach
            val g = NdsArt.readGen5SaveTables(f.path.toPath()) ?: return@forEach
            lines += "CART $code ${f.path}"
            g.memoryTitles.forEachIndexed { i, t -> lines += "WORDS $i ${hex(t)} ${hex(g.memoryHints[i])}" }
        }
        val last = arrayOfNulls<ByteArray>(targets.size)
        val asIs = sources.indices.flatMap { s -> targets.indices.map { t -> s to t } }
        repeat(asIs.size + 6000) { n ->
            val (s, t) = asIs.getOrNull(n) ?: (rnd.nextInt(sources.size) to rnd.nextInt(targets.size))
            val a = if (n < asIs.size) sources[s].bytes else from(sources[s])
            val b = if (n < asIs.size) targets[t].bytes else into(targets[t], last[t].takeIf { rnd.nextInt(4) != 0 })
            val e = Gen5SaveEditor(parsed(b), game)
            val answer = run {
                val source = try { SaveMemoryLink.Source.of(parsed(a)) } catch (x: SaveEditRefused) { return@run "REFUSED ${x.message}" }
                e.memoryLink ?: return@run "DAMAGED"
                val plan = e.planLink(source)
                if (plan.nothingNew) return@run "NOTHING"
                e.link(source)
                val built = e.build()
                last[t] = built.copyOfRange(SaveMemoryLink.BLOCK, SaveMemoryLink.BLOCK + SaveMemoryLink.BLOCK_LEN)
                val crc = java.util.zip.CRC32().apply { update(built) }.value
                val open = e.memoryLink!!.memories.joinToString("") { if (it.open) "1" else "0" }
                "LINKED ${plan.opens.size} ${SaveMemoryLink.Kind.entries.joinToString("") { if (it in plan.kinds) "1" else "0" }} " +
                    "${hex(plan.trainer.name)} ${plan.replaces?.let { hex(it.name) } ?: "NOBODY"} $open %08x".format(crc)
            }
            lines += "LINK $s $t ${patch(sources[s].bytes, a)} ${patch(targets[t].bytes, b)} $answer"
        }
        File(out, "links.txt").writeText(lines.joinToString("\n", postfix = "\n"))
        println("${sources.size} x ${targets.size} saves, ${lines.groupingBy { l -> l.split(' ').let { if (it[0] == "LINK") it[5] else it[0] } }.eachCount()}")
    }

    private fun someFlag(b: ByteArray, at: Int, flag: Int) { b[at + flag / 8] = (b[at + flag / 8].toInt() xor (1 shl (flag % 8))).toByte() }
}
