package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.KIT_BASE_KEYS
import com.pokedaisy.app.companion.data.NativeConfig
import com.pokedaisy.app.companion.data.kitBaseConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

/** Game kits (docs/plans/game-kits.md): every built-in config reads back from a kit, and bad kits are refused. */
class GameKitTest {
    private fun header(kitId: String = "someone.test", extra: String = "") = """
        format = 1

        [kit]
        id = '$kitId'
        name = 'Test'
        author = 'Someone'
        version = 1

        [game]
        title = 'A Game'
        engine = 'firered'
        sha1 = 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'
        $extra
    """.trimIndent()

    private fun kit(config: String, kitId: String = "someone.test") = header(kitId) + "\n\n[config]\n" + config.trimIndent() + "\n"

    // ---- every built-in config, as a kit ----

    /** Each config's own tables in gamedata/gen3/ (its `[config.<key>]` and the records under it), as a kit's. */
    private fun gamedataTables(): Map<String, String> {
        val root = listOf(File("../gamedata/gen3"), File("gamedata/gen3")).first { it.isDirectory }
        val out = LinkedHashMap<String, StringBuilder>()
        root.walkTopDown().filter { it.isFile && it.extension == "toml" && "records" !in it.path.split(File.separatorChar) &&
            it.name != "area_maps.toml" }.forEach { f ->
            var current: StringBuilder? = null
            for (line in f.readLines()) {
                val h = Regex("""\[config\.([a-z0-9_]+)((?:\.\w+)*)]""").matchEntire(line.trim())
                if (h != null) {
                    current = out.getOrPut(h.groupValues[1]) { StringBuilder() }
                    current.append("\n[config${h.groupValues[2]}]\n")
                    continue
                }
                if (line.trim().startsWith("[")) { current = null; continue }
                val key = line.trim().substringBefore('=').trim()
                if (key in setOf("private", "lazy", "port", "blocked")) continue
                current?.append(line)?.append('\n')
            }
        }
        return out.mapValues { it.value.toString() }
    }

    @Test
    fun everyBuiltInConfigReadsBackAsAKit() {
        val tables = gamedataTables()
        val failures = ArrayList<String>()
        for (key in KIT_BASE_KEYS) {
            val text = header() + "\n" + (tables[key] ?: error("no tables for $key"))
            try {
                val kit = GameKits.read(text, official = false)
                if (!deepEquals(kit.config, kitBaseConfig(key)!!)) failures += "$key: differs"
            } catch (e: KitError) {
                failures += "$key: ${e.message}"
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
        assertTrue("${KIT_BASE_KEYS.size} configs", KIT_BASE_KEYS.size > 100)
    }

    @Test
    fun blockedGamesConfigsArentBases() {
        assertTrue(KIT_BASE_KEYS.none { it.startsWith("ghost_grey") })
        assertEquals(null, kitBaseConfig("ghost_grey"))
        refused("base = 'ghost_grey'")
        refused("base = 'firered_rev0'\npokedex = 'POKEDEX_GHOST_GREY'")
        refused("base = 'firered_rev0'\nguideTables = 'GUIDE_TABLES_GHOST_GREY'")
        refused("base = 'firered_rev0'\nplayerParty = { from = 'ghost_grey' }")
    }

    @Test
    fun aSmallKitBuildsOnItsBase() {
        val k = GameKits.read(kit("""
            base = 'emerald'
            moneyOff = 0x494
            pokedex = 'POKEDEX_EMERALD'
        """), official = false)
        assertEquals(kitBaseConfig("emerald")!!.copy(moneyOff = 0x494, pokedex = com.pokedaisy.app.companion.data.POKEDEX_EMERALD), k.config)
        assertEquals("someone.test", k.info.id)
        assertFalse(k.official)
        assertTrue(k.game.matches("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", null, 0x1000000, "BPEE"))
        assertFalse(k.game.matches("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", null, 0x1000000, "BPEE"))
    }

    @Test
    fun buildsInheritTheKitsConfig() {
        val k = GameKits.read("""
            format = 1
            [kit]
            id = 'someone.multi'
            name = 'Multi'
            author = 'X'
            version = 1
            [game]
            title = 'G'
            engine = 'emerald'
            code = 'BPEE'
            [build.v1]
            version = '1.0'
            sha1 = 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'
            [build.v2]
            version = '2.0'
            crc32 = '12345678'
            [config]
            base = 'emerald'
            moneyOff = 0x494
            [config.pokedex]
            base = 'POKEDEX_EMERALD'
            entries = 0x09000000
            [build.v2.config]
            moneyOff = 0x498
            [build.v2.config.pokedex]
            frontPics = 0x09100000
        """.trimIndent(), official = false)
        val (v1, v2) = k.matchable()
        assertEquals("1.0" to 0x494L, v1.game.gameVersion to v1.config!!.moneyOff)
        assertEquals("2.0" to 0x498L, v2.game.gameVersion to v2.config!!.moneyOff)
        // v2's Pokedex is the kit's, with its own front pictures on top.
        assertEquals(0x09000000L, v2.config!!.pokedex!!.entries)
        assertEquals(0x09100000L, v2.config!!.pokedex!!.frontPics)
        assertEquals("BPEE", v2.game.code)
        refusedText(kit("base = 'emerald'") + "\n[build.x]\nversion = 'no hashes'\n")
        refusedText(kit("base = 'emerald'") + "\n[build.x]\nsha1 = 'bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb'\n[build.x.config]\nbase = 'emerald'\n")
        refusedText(kit("base = 'emerald'") + "\n[build.y.config]\nmoneyOff = 1\n")
    }

    // ---- bad kits ----

    private fun refused(config: String, kitId: String = "someone.test") = refusedText(kit(config, kitId))

    private fun refusedText(text: String) {
        try {
            GameKits.read(text, official = false)
            fail("read:\n$text")
        } catch (_: KitError) {
        }
    }

    @Test
    fun badKitsAreRefused() {
        refused("base = 'nothing_like_it'")
        refused("base = 'firered_rev0'\nplayerPartyy = 0x02024284")          // not a field
        refused("base = 'firered_rev0'\nplayerParty = 0x10000000")           // past every GBA address
        refused("base = 'firered_rev0'\nplayerParty = 0x7FFFFFFFFFFFFFFF")
        refused("base = 'firered_rev0'\nplayerParty = 'two'")
        refused("base = 'firered_rev0'\nplayerParty = 1\nplayerParty = 2")  // twice
        refused("base = 'firered_rev0'\npokedex = { kotlin = 'System.exit(0)' }")   // not a compiled value
        refused("base = 'firered_rev0'\npcStorage = 'Runtime.getRuntime()'")
        refused("base = 'firered_rev0'\nplayerParty = { from = 'nothing' }")
        refused("base = 'firered_rev0'\n\n[config.nope]\nx = 1")            // no such record
        refused("base = 'firered_rev0'\n\n[config.pokedex]\nbase = 'POKEDEX_EMERALD'\nnotAField = 1")
        refused("base = 'firered_rev0'\nbagPocketOrder = [1, 2")              // not closed
        refused("playerParty = 0x02024284")                                    // no base: every field needed
        refused("base = 'firered_rev0'", kitId = "official.mine")              // only a signed kit
        refusedText(kit("base = 'firered_rev0'").replace("format = 1", "format = 2"))
        refusedText(kit("base = 'firered_rev0'").replace("format = 1\n", ""))
        refusedText(kit("base = 'firered_rev0'").replace("author = 'Someone'", "author = 'Some‮one'"))
        refusedText(kit("base = 'firered_rev0'").replace("engine = 'firered'", "engine = 'snes'"))
        refusedText(kit("base = 'firered_rev0'").replace("'aaaa", "'zzzz"))
        refusedText(kit("base = 'firered_rev0'").replace("sha1 = 'a", "colour = 'a"))
        refusedText(kit("base = 'firered_rev0'") + "\n[extra]\nx = 1\n")
        refusedText(kit("base = 'firered_rev0'") + "\n[kit]\nid = 'again'\n")
        refusedText(kit("base = 'firered_rev0'").replace("[kit]", "[kit]\nscript = 'rm -rf /'"))
        refusedText(header() + "\n[config]\nbase = 'firered_rev0'\n" + "# x\n".repeat(KitLimits.TOML_LINES))
        refusedText("x".repeat(KitLimits.TOML_CHARS + 1))
        refusedText(header().replace("sha1 = 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'", "") + "\n[config]\nbase = 'firered_rev0'\n")
    }

    // ---- packages and signatures ----

    private val testKey = KitKeys.Key(7, "6c0100211a5568a00c9003244f68aa6cfc9a51c3a6a75f4465266fee83ea0a71")

    private fun fixture(): MutableMap<String, ByteArray> = listOf("kit.toml", "manifest.toml", "signature").associateWith {
        javaClass.getResourceAsStream("/kits/test-odyssey/$it")!!.readBytes()
    }.toMutableMap()

    private fun refusedPackage(files: Map<String, ByteArray>, keys: List<KitKeys.Key> = listOf(testKey), app: String = "1.7.0") {
        try {
            KitPackage.read(files, app, keys)
            fail("read")
        } catch (_: KitError) {
        }
    }

    @Test
    fun aSignedKitIsOfficial() {
        val k = KitPackage.read(fixture(), "1.7.0", listOf(testKey))
        assertTrue(k.official)
        assertEquals("official.test-odyssey", k.info.id)
        assertEquals("1.7.0", k.minApp)
        // What its kit.toml says (exported from Odyssey's config when it was signed; that config has moved on since).
        assertEquals(GameKits.read(String(fixture().getValue("kit.toml")), official = true).config, k.config)
        assertEquals(0x02023FF8L, k.config!!.actionCursor)
    }

    @Test
    fun signedKitsCantBeChangedOrBorrowed() {
        refusedPackage(fixture(), keys = KitKeys.ALL)                          // not one of the app's keys
        refusedPackage(fixture(), app = "1.6.2")                               // too old an app
        refusedPackage(fixture().also { it["kit.toml"] = (String(it["kit.toml"]!!) + "\n").toByteArray() })
        refusedPackage(fixture().also { it["kit.toml"] = String(it["kit.toml"]!!).replace("0x02023FF8", "0x02023FF0").toByteArray() })
        refusedPackage(fixture().also { it["manifest.toml"] = String(it["manifest.toml"]!!).replace("version = 1", "version = 2").toByteArray() })
        refusedPackage(fixture().also { it.remove("signature") })
        refusedPackage(fixture().also { it["map.png"] = png(16, 16) })        // a file the signature doesn't cover
        // Unsigned, the same kit is refused for its official id.
        refusedPackage(fixture().also { it.remove("signature"); it.remove("manifest.toml") })
    }

    @Test
    fun packagesHoldOnlyWhatAKitMay() {
        val plain = mapOf("kit.toml" to kit("base = 'firered_rev0'").toByteArray())
        assertFalse(KitPackage.read(plain, "1.7.0").official)
        assertEquals(1, KitPackage.read(plain + ("map.png" to png(64, 32)), "1.7.0").pictures.size)
        refusedPackage(plain + ("../evil.png" to png(16, 16)))
        refusedPackage(plain + ("lib.so" to ByteArray(10)))
        refusedPackage(plain + ("big.png" to png(1024, 16)))
        refusedPackage(plain + ("fake.png" to ByteArray(100)))
        refusedPackage(plain + ("rom.png" to png(16, 16).copyOf(0x200).also { cartLogo(it, 0x04) }))
        refusedPackage(mapOf("kit.toml" to kit("base = 'firered_rev0'").toByteArray().copyOf(0x200).also { cartLogo(it, 0xC0) }))
        refusedPackage(plain + (1..10).associate { "p$it.png" to png(8, 8) })
        refusedPackage(mapOf("kit.toml" to byteArrayOf(0xC3.toByte(), 0x28)))
    }

    private fun cartLogo(b: ByteArray, at: Int) =
        intArrayOf(0x24, 0xFF, 0xAE, 0x51, 0x69, 0x9A, 0xA2, 0x21).forEachIndexed { i, v -> b[at + i] = v.toByte() }

    private fun png(w: Int, h: Int): ByteArray {
        val b = ByteArray(64)
        intArrayOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13, 'I'.code, 'H'.code, 'D'.code, 'R'.code)
            .forEachIndexed { i, v -> b[i] = v.toByte() }
        for (i in 0 until 4) { b[16 + i] = (w shr (24 - 8 * i)).toByte(); b[20 + i] = (h shr (24 - 8 * i)).toByte() }
        return b
    }

    @Test
    fun ed25519MatchesRfc8032() {
        fun hex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
        val pk1 = hex("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a")
        val sig1 = hex("e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b")
        assertTrue(Ed25519.verify(ByteArray(0), sig1, pk1))
        assertFalse(Ed25519.verify(byteArrayOf(0), sig1, pk1))
        val pk2 = hex("3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c")
        val sig2 = hex("92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00")
        assertTrue(Ed25519.verify(byteArrayOf(0x72), sig2, pk2))
        assertFalse(Ed25519.verify(byteArrayOf(0x72), sig2, pk1))
        assertFalse(Ed25519.verify(byteArrayOf(0x72), sig2.copyOf().also { it[10] = (it[10] + 1).toByte() }, pk2))
        // S + L: the same point, a second signature TweetNaCl would take; refused.
        val l = hex("edd3f55c1a631258d69cf7a2def9de1400000000000000000000000000000010")
        val s = sig2.copyOfRange(32, 64)
        var carry = 0
        val sl = ByteArray(32) { i -> ((s[i].toInt() and 0xFF) + (l[i].toInt() and 0xFF) + carry).let { carry = it shr 8; it.toByte() } }
        assertFalse(Ed25519.verify(byteArrayOf(0x72), sig2.copyOfRange(0, 32) + sl, pk2))
    }

    @Test
    fun theAppsKeysAreTwo() {
        assertEquals(listOf(1, 2), KitKeys.ALL.map { it.id })
        assertTrue(KitKeys.ALL.all { it.bytes.size == 32 })
    }

    @Test
    fun versionsCompareByNumber() {
        assertTrue(KitPackage.compareVersions("1.7.0", "1.6.2.1") > 0)
        assertTrue(KitPackage.compareVersions("1.10.0", "1.9.9") > 0)
        assertEquals(0, KitPackage.compareVersions("1.7", "1.7.0"))
    }

    /** Data classes field by field (arrays by content): a kit's `IntArray(151) { it + 1 }` is a new array. */
    private fun deepEquals(a: Any?, b: Any?): Boolean {
        if (a === b) return true
        if (a == null || b == null || a.javaClass != b.javaClass) return false
        if (a.javaClass.isArray) return java.util.Objects.deepEquals(a, b)
        if (a is Collection<*> || a is Map<*, *> || a is Number || a is String || a is Boolean || a is Char || a is Enum<*> ||
            a is IntRange) return a == b
        if (a == b) return true
        val fields = generateSequence<Class<*>>(a.javaClass) { it.superclass }.flatMap { it.declaredFields.asSequence() }
            .filter { !Modifier.isStatic(it.modifiers) }.toList()
        if (fields.isEmpty()) return false
        return fields.all { f -> f.isAccessible = true; deepEquals(f.get(a), f.get(b)) }
    }

    @Suppress("unused")
    private fun NativeConfig.describe() = toString()
}

/** The official kits' signed list and the registry's choice between kits. */
class OfficialKitIndexTest {
    private val testKey = KitKeys.Key(7, "6c0100211a5568a00c9003244f68aa6cfc9a51c3a6a75f4465266fee83ea0a71")
    private fun res(n: String) = javaClass.getResourceAsStream("/kits/index/$n")!!.readBytes()

    @Test
    fun theSignedListReads() {
        val i = OfficialKitIndex.read(res("index.toml"), res("index.sig"), listOf(testKey))
        assertEquals(listOf("official.test-odyssey"), i.entries.map { it.id })
        assertEquals("9.0.0", i.entries.single().retiredIn)
        assertEquals(setOf("official.old-thing:1"), i.revoked)
    }

    @Test
    fun aChangedListIsRefused() {
        fun refused(index: ByteArray, sig: ByteArray = res("index.sig"), keys: List<KitKeys.Key> = listOf(testKey)) {
            try { OfficialKitIndex.read(index, sig, keys); fail("read") } catch (_: KitError) {}
        }
        refused(String(res("index.toml")).replace("revoked = ['official.old-thing:1']", "revoked = []").toByteArray())
        refused(String(res("index.toml")).replace("a864930f", "b864930f").toByteArray())
        refused(res("index.toml"), keys = KitKeys.ALL)
        refused(res("index.toml"), sig = "ed25519 7 AAAA".toByteArray())
    }

    @Test
    fun officialKitsComeFirst() {
        val base = GameKits.read("""
            format = 1
            [kit]
            id = 'someone.a'
            name = 'A'
            author = 'X'
            version = 5
            [game]
            title = 'G'
            engine = 'firered'
            sha1 = 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'
            [config]
            base = 'firered_rev0'
        """.trimIndent(), official = false)
        val official = base.copy(info = base.info.copy(id = "official.a", version = 1), official = true)
        val newer = base.copy(info = base.info.copy(id = "someone.b", version = 9))
        GameKitRegistry.enabled = true
        GameKitRegistry.kits = listOf(base, newer, official)
        try {
            assertEquals("official.a", GameKitRegistry.forRom("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", null, 0x2000000, "BPRE")?.info?.id)
            GameKitRegistry.kits = listOf(base, newer)
            assertEquals("someone.b", GameKitRegistry.forRom("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", null, 0x2000000, "BPRE")?.info?.id)
            assertEquals(null, GameKitRegistry.forRom("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", null, 0x2000000, "BPRE"))
            GameKitRegistry.enabled = false
            assertEquals(null, GameKitRegistry.forRom("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", null, 0x2000000, "BPRE"))
        } finally {
            GameKitRegistry.enabled = false
            GameKitRegistry.kits = emptyList()
        }
    }

    @Test
    fun aKitsKindComesFromItsBaseOrItsTable() {
        fun kit(extra: String, base: String) = GameKits.read("""
            format = 1
            [kit]
            id = 'someone.a'
            name = 'A'
            author = 'X'
            version = 1
            [game]
            title = 'G'
            engine = 'firered'
            sha1 = 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'
            $extra
            [config]
            base = '$base'
        """.trimIndent(), official = false)
        assertEquals(com.pokedaisy.app.companion.data.GameKind.FIRERED, kit("", "firered_rev0").kind)
        assertEquals(com.pokedaisy.app.companion.data.GameKind.UNBOUND, kit("kind = 'UNBOUND'", "unbound").kind)
        try { kit("kind = 'PLATINUM'", "firered_rev0"); fail("a DS kind") } catch (_: KitError) {}
    }
}

/** A kit's [wide] table: only pk_wide.h's addresses, by their names there. */
class KitWideTest {
    @Test
    fun theFieldsArePkWideHsAddresses() {
        val h = listOf(java.io.File("../shared/src/commonMain/cpp/pk_wide.h"), java.io.File("src/commonMain/cpp/pk_wide.h")).first { it.isFile }
        val body = h.readText().substringAfter("enum {\n    PK_WIDE_VMAP").let { "    PK_WIDE_VMAP$it" }.substringBefore("    PK_WIDE_ADDRS,")
        val rows = Regex("""^\s+PK_WIDE_([A-Z0-9_]+),(.*)$""", RegexOption.MULTILINE).findAll(body).map { it.groupValues[1] to it.groupValues[2] }.toList()
        assertEquals(rows.size, KitWide.FIELDS.size)
        rows.forEachIndexed { i, (name, comment) ->
            val address = "not an address" !in comment
            assertEquals("$name", if (address) name.lowercase() else null, KitWide.FIELDS[i])
        }
    }

    @Test
    fun aWideTableMovesAddressesOnly() {
        fun read(table: String) = GameKits.read("""
            format = 1
            [kit]
            id = 'someone.a'
            name = 'A'
            author = 'X'
            version = 1
            [game]
            title = 'G'
            engine = 'emerald'
            sha1 = 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'
            [config]
            base = 'emerald'
            [wide]
            $table
        """.trimIndent(), official = false)
        val w = read("base = '1f1c08fb'\ngmain = 0x030022C0\nmap_groups = 0x08486578").wide!!
        assertEquals(0x1F1C08FB, w.baseCrc)
        assertEquals(0x030022C0, w.merge(IntArray(36))[10])
        for (bad in listOf("base = '1f1c08fb'\nmetatile_size = 24", "base = '1f1c08fb'\ngmain = 0x04000000",
            "base = '1f1c08fb'\ngmain = 0x02040000", "base = 'emerald'", "gmain = 0x030022C0")) {
            try { read(bad); fail(bad) } catch (_: KitError) {}
        }
    }
}
