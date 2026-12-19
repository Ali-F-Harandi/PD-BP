package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.DsPorts
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.NDS_PORTS
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * DS game kits (KitDs): a language port row of gamedata/nds/ports.toml written as a kit's `[ds]`, under a header no cart
 * has, gives the Kotlin side the same port the generator makes of that row (globals, kind, followed), for each base; and
 * what a DS kit may not be (a cart the app reads, a word it hasn't, a GBA table).
 */
class DsKitTest {
    @After fun tearDown() {
        DsPorts.kit = null
        GameKitRegistry.enabled = false
        GameKitRegistry.kits = emptyList()
    }

    private val portsToml = listOf(File("../gamedata/nds/ports.toml"), File("gamedata/nds/ports.toml")).first { it.isFile }

    /** One [[port]] of ports.toml, its keys and their values as written. */
    private fun row(code: String, rev: Int): Map<String, String> =
        portsToml.readText().split("[[port]]").drop(1).map { block ->
            block.lines().map { it.substringBefore('#').trim() }.filter { '=' in it }
                .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
        }.first { it["code"] == "\"$code\"" && it["rev"] == "$rev" }

    private val meta = setOf("code", "rev", "kind", "base", "name", "title", "sha1", "cart")

    private fun kitText(r: Map<String, String>, code: String = "ZZZZ", rev: Int = 7, extra: String = ""): String = buildString {
        appendLine("format = 1")
        appendLine("[kit]\nid = 'test.ds'\nname = 'DS test'\nauthor = 'Test'\nversion = 1")
        appendLine("[game]\ntitle = 'DS test'\nengine = ${r["base"]}\nkind = ${r["kind"]}\ncode = '$code'\nrevision = $rev\ncrc32 = '0123abcd'")
        appendLine("[ds]")
        r.filterKeys { it !in meta }.forEach { (k, v) -> appendLine("$k = $v") }
        append(extra)
    }

    private fun refused(text: String): String =
        try { GameKits.read(text, official = false); fail("taken"); "" } catch (e: KitError) { e.message.orEmpty() }

    @Test
    fun aPortRowAsAKitIsThatPort() {
        for ((code, rev) in listOf("CPUS" to 0, "IPKS" to 0, "IRBS" to 0, "IREF" to 0)) {
            val r = row(code, rev)
            val kit = GameKits.read(kitText(r), official = false)
            val ds = kit.ds!!
            assertNull(kit.config)
            val port = ds.port(kit.game, kit.kind)
            val builtIn = NDS_PORTS.first { it.code == code && it.revision == rev }
            assertEquals(code, builtIn.kind, port.kind)
            assertEquals(code, builtIn.saveData, port.saveData)
            assertEquals(code, builtIn.system, port.system)
            assertEquals(code, builtIn.battleTemplate, port.battleTemplate)
            assertEquals(code, builtIn.followed, port.followed)
            assertEquals("ZZZZ" to 7, port.code to port.revision)
            // Its native words: the row's, in the struct's order.
            assertEquals(ds.base.words.size, ds.nativeWords().size)
            assertTrue(ds.base.words.withIndex().all { (i, w) -> ds.nativeWords()[i].toLong() and 0xFFFFFFFFL == (ds.words[w.name] ?: 0L) })
        }
    }

    @Test
    fun theKitsCartIsFoundByItsHeaderAndCrc() {
        val kit = GameKits.read(kitText(row("CPUS", 0)), official = false)
        GameKitRegistry.enabled = true
        GameKitRegistry.kits = listOf(kit)
        assertNotNull(GameKitRegistry.forRom(null, "0123abcd", 128L shl 20, "ZZZZ", 7))
        assertNull(GameKitRegistry.forRom(null, "0123abcd", 128L shl 20, "ZZZZ", 6))
        assertNull(GameKitRegistry.forRom(null, "0123abcd", 128L shl 20, "CPUE", 7))
        // As the running port: the readers' lookups find it after the built-in ones.
        DsPorts.kit = kit.ds!!.port(kit.game, kit.kind)
        assertEquals(DsPorts.kit, DsPorts.of("ZZZZ", 7))
        assertEquals(GameKind.PLATINUM, DsPorts.byCode("ZZZZ")?.kind)
        assertTrue("ZZZZ" in DsPorts.codes)
        assertNotNull(DsPorts.gen4Config(DsPorts.kit!!))
        assertEquals(NDS_PORTS.first { it.code == "CPUS" }, DsPorts.of("CPUS", 0))
    }

    @Test
    fun whatADsKitCantBe() {
        val r = row("CPUS", 0)
        assertTrue(refused(kitText(r, code = "CPUS", rev = 0)).contains("already reads CPUS"))
        assertTrue(refused(kitText(r, code = "CPUE", rev = 1)).contains("already reads"))
        assertTrue(refused(kitText(r - "sFieldSystem")).contains("needs sFieldSystem"))
        assertTrue(refused(kitText(r + ("sSaveDataPtr" to "0x08000000"))).contains("main RAM"))
        assertTrue(refused(kitText(r + ("GameSystem" to "0x02000000"))).contains("isn't a word"))
        assertTrue(refused(kitText(r, extra = "[config]\nbase = 'emerald'\n")).contains("A DS kit has no [config]"))
        assertTrue(refused(kitText(r + ("kind" to "'BLACK'"))).contains("kind is PLATINUM"))
        assertTrue(refused(kitText(r).replace("crc32 = '0123abcd'", "sha1 = '0123456789012345678901234567890123456789'")).contains("crc32"))
        assertTrue(refused(kitText(r).replace("revision = 7\n", "")).contains("code and revision"))
        // A GBA kit has no revision.
        assertTrue(refused("""
            format = 1
            [kit]
            id = 'test.gba'
            name = 'Test'
            author = 'Test'
            version = 1
            [game]
            title = 'Test'
            engine = 'emerald'
            revision = 0
            sha1 = '0123456789012345678901234567890123456789'
            [config]
            base = 'emerald'
        """.trimIndent()).contains("DS cart's"))
    }

    @Test
    fun aBuildIsAnotherCartOnTheSameWords() {
        val r = row("IPKS", 0)
        val text = kitText(r).replace("crc32 = '0123abcd'\n", "") + """
            [build.heartgold]
            crc32 = '11111111'
            [build.soulsilver]
            code = 'ZZZY'
            kind = 'SOULSILVER'
            crc32 = '22222222'
            [build.soulsilver.ds]
            Pokedex_Init = 0x021E5A9D
        """.trimIndent()
        val kit = GameKits.read(text, official = false)
        val (hg, ss) = kit.matchable()
        assertEquals(GameKind.HEARTGOLD to "ZZZZ", hg.kind to hg.game.code)
        assertEquals(GameKind.SOULSILVER to "ZZZY", ss.kind to ss.game.code)
        assertEquals(0x021E5A9DL, ss.ds!!.words["Pokedex_Init"])
        assertEquals(hg.ds!!.words["sFieldSysPtr"], ss.ds!!.words["sFieldSysPtr"])
    }
}
