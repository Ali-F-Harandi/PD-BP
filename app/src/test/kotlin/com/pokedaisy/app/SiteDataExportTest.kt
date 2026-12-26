package com.pokedaisy.app

import com.pokedaisy.app.companion.data.RANDOMIZED_RETAIL
import com.pokedaisy.app.companion.data.RETAIL_DUMPS
import com.pokedaisy.app.companion.data.RETAIL_PORT_CODE_TITLES
import com.pokedaisy.app.companion.data.OriginHeartGold
import com.pokedaisy.app.companion.data.HeartfeltGold
import com.pokedaisy.app.companion.data.HgReloaded
import com.pokedaisy.app.companion.data.SacredGold
import com.pokedaisy.app.companion.data.RenegadePlatinum
import com.pokedaisy.app.companion.data.Black2Redux
import com.pokedaisy.app.companion.data.Black2Edition251
import com.pokedaisy.app.companion.data.BlazeBlack
import com.pokedaisy.app.companion.data.BoundlessBlack2
import com.pokedaisy.app.companion.data.HasepSymbols
import com.pokedaisy.app.companion.data.TelemetrySampler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The website's compatibility data (`website/src/data/compat.json`), built from the tables
 * [CompanionSupport.isSupported] and the Poller's detect() use, so the site's ROM checker
 * (`website/src/lib/compat.js`, the same rules in JavaScript) can't drift from the app, plus
 * README.md's feature matrix (the site's game list), so the two pages say the same.
 * Fails when the checked-in file is stale; regenerate it with
 * `UPDATE_SITE_DATA=1 ./gradlew :app:testDebugUnitTest --tests '*SiteDataExportTest'`.
 */
class SiteDataExportTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }
    private val out = File(root, "website/src/data/compat.json")

    /** English and the other Emeralds have no generated port, so no entry in [RETAIL_PORT_CODE_TITLES]. */
    private val codeTitles = RETAIL_PORT_CODE_TITLES + mapOf(
        "BPRE" to "Pokémon FireRed",
        "BPEE" to "Pokémon Emerald",
        "BPGE" to "Pokémon LeafGreen",
        "BPES" to "Pokémon Edición Esmeralda",
        "BPED" to "Pokémon Smaragd-Edition",
        "BPEF" to "Pokémon Version Émeraude",
        "BPEI" to "Pokémon Versione Smeraldo",
        "BPEJ" to "ポケットモンスター エメラルド",
    )

    /** The DS carts' titles by game code ([TelemetrySampler.NDS_GAMES]). */
    private val dsTitles = mapOf("CPUE" to "Pokémon Platinum", "IPKE" to "Pokémon HeartGold", "IPKD" to "Pokémon Goldene Edition HeartGold",
        "IPGE" to "Pokémon SoulSilver", "IPGD" to "Pokémon Silberne Edition SoulSilver", "IRBO" to "Pokémon Black",
        "IRAO" to "Pokémon White", "IREO" to "Pokémon Black 2", "IRDO" to "Pokémon White 2",
        "CPUF" to "Pokémon Version Platine", "IPKF" to "Pokémon Version Or HeartGold", "IPGF" to "Pokémon Version Argent SoulSilver",
        "IRBF" to "Pokémon Version Noire", "IRAF" to "Pokémon Version Blanche",
        "ADAE" to "Pokémon Diamond", "APAE" to "Pokémon Pearl",
        "VPYT" to "Pokémon Conquest", "VPYP" to "Pokémon Conquest", "VPYJ" to "Pokémon + Nobunaga's Ambition") +
        com.pokedaisy.app.companion.data.NDS_PORTS.associate { it.code to it.title }

    /** The base game of each hack that has a game code of its own ([TelemetrySampler.HACK_GAME_CODES]). */
    private val hackCodeBases = mapOf(TelemetrySampler.ULTRA_VIOLET_CODE to "BPRE", TelemetrySampler.MONOMYTH_CODE to "BPEE")

    /** `LAZARUS_V2_0_SHA1` -> v2.0, `EMERALD_ROGUE_V2_2_1_EX_SHA1` -> v2.2.1-EX, `SOULGOLD_V1_2B_SHA1` -> v1.2b,
     * `QUETZAL_V9_0_ALPHA_ES_SHA1` -> v9.0-ALPHA-ES, `MARIOMON_V1_5_2_Anniversary_SHA1` -> v1.5.2-Anniversary (a tag
     * keeps its own case); a build with no version of its own is `*_UNVERSIONED_SHA1` -> "". */
    private val hackVersions: Map<String, String> by lazy {
        val name = Regex("""_V(\d+(?:_\d+)*)([A-Z]?)((?:_[A-Z][A-Za-z]*)*)_SHA1$""")
        TelemetrySampler::class.java.declaredFields
            .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .mapNotNull { f ->
                f.isAccessible = true
                if (f.name.endsWith("_UNVERSIONED_SHA1")) return@mapNotNull f.get(null) as String to ""
                val m = name.find(f.name) ?: return@mapNotNull null
                val (digits, letter, tags) = m.destructured
                f.get(null) as String to buildString {
                    append("v").append(digits.replace('_', '.')).append(letter.lowercase())
                    tags.split('_').filter { it.isNotEmpty() }.forEach { append("-").append(it) }
                }
            }.toMap() + mapOf(
                TelemetrySampler.HEART_AND_SOUL_DE_SHA1 to "German patch (CRC32 DCC4406E)",
                TelemetrySampler.HNS_LEGENDS_M8_1B_SHA1 to "M8.1b",
                TelemetrySampler.HNS_LEGENDS_M9_17F_SHA1 to "M9.17f",
                TelemetrySampler.MERCURY_DE_B28_SHA1 to "DE Beta 28",
                TelemetrySampler.AZOTH_BETA_33_EN_SHA1 to "Beta 33 (English)",
                TelemetrySampler.AZOTH_BETA_32_EN_SHA1 to "Beta 32 (English)",
                TelemetrySampler.QUETZAL_V9_1_ALPHA_DE_V017_SHA1 to "Alpha 9 v1 (DE v0.17)",
                TelemetrySampler.SOULGOLD_V1_2_DE_ALPHA1_SHA1 to "v1.2 German Alpha 1",
                TelemetrySampler.RIVERTEAL_2026_12_07_UNVERSIONED_SHA1 to "2026-12-07 build",
            )
    }

    /** README's "Supported games" table (the hand-checked feature matrix): its columns, then each row's
     * game, version and cells (`yes` ✅ / `part` ◐ / `no` —). */
    private fun readmeMatrix(): Pair<List<String>, List<List<String>>> {
        val lines = File(root, "README.md").readLines()
        val from = lines.indexOfFirst { it.trim() == "## Supported games" }
        val table = lines.drop(from + 1).takeWhile { !it.startsWith("## ") }
            .filter { it.trimStart().startsWith("|") }
            .map { row -> row.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() } }
        assertTrue("no Supported games table in README.md", table.size > 2)
        val cell = mapOf("✅" to "yes", "◐" to "part", "—" to "no")
        val rows = table.drop(2).map { r -> r.take(2) + r.drop(2).map { c -> cell[c] ?: error("README matrix: unknown cell '$c' in $r") } }
        return table[0].drop(2) to rows
    }

    private fun generate(): String {
        val retail = TelemetrySampler.OTHER_RETAIL_CODES.sorted().mapNotNull { code ->
            val revs = (0..3).filter { TelemetrySampler.otherRetailConfig(code, it) != null }
            if (revs.isEmpty()) null else Triple(code, revs, codeTitles.getValue(code))
        }
        // A game its makers asked PokeDaisy not to read (BlockedGames) isn't on the site at all: not supported, no title.
        val blocked = com.pokedaisy.app.companion.data.BlockedGames.ALL.flatMap { it.sha1s }.toSet()
        val hackSha1s = TelemetrySampler.SUPPORTED_HACK_SHA1S - blocked
        // A game whose README row is all "—" plays but has no companion yet (R.O.W.E.): the site lists it
        // as in progress, not as supported, and leaves it out of the matrix.
        val (columns, allRows) = readmeMatrix()
        val inProgressGames = allRows.filter { r -> r.drop(2).all { it == "no" } }.map { it[0] }.toSet()
        val rows = allRows.filter { it[0] !in inProgressGames }
        val (inProgress, hacks) = hackSha1s.map { Triple(it, GameTitles.BY_SHA1.getValue(it), hackVersions.getValue(it)) }
            .sortedWith(compareBy({ it.second }, { it.third }))
            .partition { it.second in inProgressGames }
        val gameBoy = if (TelemetrySampler.GAME_BOY_SUPPORT) TelemetrySampler.SUPPORTED_GB_SHA1S.sorted() else emptyList()
        val ds = if (TelemetrySampler.NDS_SUPPORT) TelemetrySampler.NDS_GAMES.sortedWith(compareBy({ it.first }, { it.second })) else emptyList()
        // DS carts go by their header's code and revision (`ds`), as the app takes them, not by hash.
        val titles = GameTitles.BY_SHA1.filterKeys { it !in hackSha1s && it !in blocked && it !in gameBoy && it !in GameTitles.NDS_SHA1S }.toSortedMap()

        return buildString {
            append("{\n")
            append("  \"_generated\": ${q("by app/src/test/kotlin/com/pokedaisy/app/SiteDataExportTest.kt - don't edit by hand")},\n")
            append("  \"maxBaseSize\": 16777216,\n")
            append("  \"baseCodes\": {${listOf("BPRE", "BPEE").joinToString(", ") { "${q(it)}: ${q(codeTitles.getValue(it))}" }}},\n")
            // Hacks under a game code of their own (Ultra Violet's PUVV): their base game's title.
            append("  \"hackCodes\": {${TelemetrySampler.HACK_GAME_CODES.sorted().joinToString(", ") { "${q(it)}: ${q(codeTitles.getValue(hackCodeBases.getValue(it)))}" }}},\n")
            append("  \"retail\": [\n")
            append(retail.joinToString(",\n") { (code, revs, title) ->
                "    {\"code\": ${q(code)}, \"revs\": [${revs.joinToString(", ")}], \"title\": ${q(title)}}"
            })
            append("\n  ],\n")
            for ((key, list) in listOf("hacks" to hacks, "inProgress" to inProgress)) {
                append("  ${q(key)}: [\n")
                append(list.joinToString(",\n") { (sha1, title, version) ->
                    "    {\"sha1\": ${q(sha1)}, \"title\": ${q(title)}, \"version\": ${q(version)}}"
                })
                append("\n  ],\n")
            }
            // Retail FireRed / Emerald dumps with the end trimmed / save code patched (RetailDumps): read as retail.
            append("  \"retailDumps\": [\n")
            append(RETAIL_DUMPS.joinToString(",\n") { d ->
                "    {\"code\": ${q(d.code)}, \"rev\": ${d.rev}, \"end\": ${d.end}, \"ranges\": [" +
                    d.ranges.joinToString(", ") { "[${it.first}, ${it.last + 1}]" } +
                    "], \"sha1\": ${q(d.sha1)}, \"retailSha1\": ${q(d.retailSha1)}}"
            })
            append("\n  ],\n")
            // Retail FireRed / Emerald randomized by Universal Pokemon Randomizer ZX (RandomizedRetail): their names
            // upper-cased (fold), the randomizer's sites (mask, "start:len[:count:stride]" in hex) and the dump ranges zeroed.
            append("  \"randomizedRetail\": [\n")
            append(RANDOMIZED_RETAIL.joinToString(",\n") { r ->
                "    {\"code\": ${q(r.code)}, \"rev\": ${r.rev}, \"end\": ${r.end}, \"fold\": ${q(r.fold)}, \"mask\": ${q(r.mask)}, " +
                    "\"sha1\": ${q(r.sha1)}, \"retailSha1\": ${q(r.retailSha1)}}"
            })
            append("\n  ],\n")
            append("  \"gameBoy\": [\n")
            append(gameBoy.joinToString(",\n") { "    {\"sha1\": ${q(it)}, \"title\": ${q(GameTitles.BY_SHA1.getValue(it))}}" })
            append("\n  ],\n")
            append("  \"ds\": [\n")
            append(ds.joinToString(",\n") { (code, rev) -> "    {\"code\": ${q(code)}, \"rev\": $rev, \"title\": ${q(dsTitles.getValue(code))}}" })
            append("\n  ],\n")
            // DS hacks under a retail header (OriginHeartGold: a Japanese HeartGold's), told apart by a word of their code.
            append("  \"dsHacks\": [\n")
            if (TelemetrySampler.NDS_SUPPORT) append(
                "    {\"code\": ${q(OriginHeartGold.CODE)}, \"rev\": 0, \"offset\": ${OriginHeartGold.SIG_OFFSET}, " +
                    "\"word\": ${OriginHeartGold.SIG}, \"title\": ${q(GameTitles.BY_SHA1.getValue(OriginHeartGold.V4_0_3_EN_RC8_SHA1))}, " +
                    "\"version\": \"v4.0.3 English 1.0.0\"},\n" +
                    // Renegade Platinum (RenegadePlatinum): the retail Platinum's header.
                    "    {\"code\": ${q(RenegadePlatinum.CODE)}, \"rev\": ${RenegadePlatinum.REV}, \"offset\": ${RenegadePlatinum.SIG_OFFSET}, " +
                    "\"word\": ${RenegadePlatinum.SIG}, \"title\": ${q(GameTitles.BY_SHA1.getValue(RenegadePlatinum.V1_3_0_SHA1))}, " +
                    "\"version\": \"v1.3.0\"},\n" +
                    // Following Renegade Platinum (RenegadePlatinum's FOLLOWING_*): the header says rev 0, its chart at its own place.
                    "    {\"code\": ${q(RenegadePlatinum.CODE)}, \"rev\": ${RenegadePlatinum.FOLLOWING_REV}, \"offset\": ${RenegadePlatinum.FOLLOWING_SIG_OFFSET}, " +
                    "\"word\": ${RenegadePlatinum.FOLLOWING_SIG}, \"title\": ${q(GameTitles.BY_SHA1.getValue(RenegadePlatinum.FOLLOWING_V1_2_0_SHA1))}, " +
                    "\"version\": \"v1.2.0\"},\n" +
                    // Following Platinum's Fairy Type build (RenegadePlatinum's FAIRY_*): rev 0, its packed chart in overlay 16.
                    "    {\"code\": ${q(RenegadePlatinum.CODE)}, \"rev\": ${RenegadePlatinum.FOLLOWING_REV}, \"offset\": ${RenegadePlatinum.FAIRY_CHART_OFFSET}, " +
                    "\"word\": ${RenegadePlatinum.FAIRY_SIG}, \"title\": ${q(GameTitles.BY_SHA1.getValue(RenegadePlatinum.FOLLOWING_FAIRY_V1_1_2_SHA1))}, " +
                    "\"version\": \"v1.1.2 Fairy Type\"},\n" +
                    // Platinum Redux v4.0 (RenegadePlatinum's REDUX_*): rev 0, its own TM01 and TM02 in the ARM9's machine table.
                    "    {\"code\": ${q(RenegadePlatinum.CODE)}, \"rev\": ${RenegadePlatinum.FOLLOWING_REV}, \"offset\": ${RenegadePlatinum.TM_MOVES_OFFSET}, " +
                    "\"word\": ${RenegadePlatinum.REDUX_SIG}, \"title\": ${q(GameTitles.BY_SHA1.getValue(RenegadePlatinum.PLATINUM_REDUX_V4_0_SHA1))}, " +
                    "\"version\": \"v4.0\"},\n" +
                    // Platinum Kaizo (RenegadePlatinum's KAIZO_*): a game code of its own, retail's chart 0x1C further on.
                    "    {\"code\": ${q(RenegadePlatinum.KAIZO_CODE)}, \"rev\": ${RenegadePlatinum.REV}, \"offset\": ${RenegadePlatinum.KAIZO_CHART_OFFSET}, " +
                    "\"word\": ${RenegadePlatinum.KAIZO_SIG}, \"title\": ${q(GameTitles.BY_SHA1.getValue(RenegadePlatinum.KAIZO_NIGHTMARE_SHA1))}, " +
                    "\"version\": \"Nightmare\"},\n" +
                    // HG Reloaded (HgReloaded): the US HeartGold's header, the word its ARM9 carries. Before Heartfelt Gold,
                    // whose ARM9 size is also this one's.
                    "    {\"code\": ${q(HgReloaded.CODE)}, \"rev\": ${HgReloaded.REV}, \"offset\": ${HgReloaded.SIG_OFFSET}, " +
                    "\"word\": ${HgReloaded.SIG}, \"title\": ${q(GameTitles.BY_SHA1.getValue(HgReloaded.V0_9_6_4_SHA1))}, " +
                    "\"version\": \"v0.9.6.4\"},\n" +
                    // Heartfelt Gold (HeartfeltGold): the US HeartGold's header, its ARM9 size.
                    "    {\"code\": ${q(HeartfeltGold.CODE)}, \"rev\": ${HeartfeltGold.REV}, \"offset\": ${HeartfeltGold.SIG_OFFSET}, " +
                    "\"word\": ${HeartfeltGold.SIG}, \"title\": ${q(GameTitles.BY_SHA1.getValue(HeartfeltGold.V1_0_15_SHA1))}, " +
                    "\"version\": \"v1.0.15\"},\n" +
                    // Sacred Gold / Storm Silver (SacredGold): the US HeartGold's / SoulSilver's header, their ARM9 size.
                    "    {\"code\": ${q(SacredGold.CODE_SACRED_GOLD)}, \"rev\": ${SacredGold.REV}, \"offset\": ${SacredGold.SIG_OFFSET}, " +
                    "\"word\": ${SacredGold.SIG}, \"title\": ${q(GameTitles.BY_SHA1.getValue(SacredGold.SACRED_GOLD_V1_05_SHA1))}, " +
                    "\"version\": \"v1.05\"},\n" +
                    "    {\"code\": ${q(SacredGold.CODE_STORM_SILVER)}, \"rev\": ${SacredGold.REV}, \"offset\": ${SacredGold.SIG_OFFSET}, " +
                    "\"word\": ${SacredGold.SIG}, \"title\": ${q(GameTitles.BY_SHA1.getValue(SacredGold.STORM_SILVER_V1_05_SHA1))}, " +
                    "\"version\": \"v1.05\"},\n" +
                    // Blaze Black 2 / Volt White 2 Redux (Black2Redux): the retail Black 2's / White 2's header.
                    "    {\"code\": ${q(Black2Redux.CODE_BLACK2)}, \"rev\": ${Black2Redux.REV}, \"offset\": ${Black2Redux.SIG_OFFSET}, " +
                    "\"word\": ${Black2Redux.SIG_BLACK2}, \"title\": ${q(GameTitles.BY_SHA1.getValue(Black2Redux.BLAZE_BLACK2_V1_4_1_SHA1))}, " +
                    "\"version\": \"v1.4.1\"},\n" +
                    "    {\"code\": ${q(Black2Redux.CODE_WHITE2)}, \"rev\": ${Black2Redux.REV}, \"offset\": ${Black2Redux.SIG_OFFSET}, " +
                    "\"word\": ${Black2Redux.SIG_WHITE2}, \"title\": ${q(GameTitles.BY_SHA1.getValue(Black2Redux.VOLT_WHITE2_V1_4_1_SHA1))}, " +
                    "\"version\": \"v1.4.1\"},\n" +
                    // Black 2 251 Edition v2.1 (Black2Edition251): the retail Black 2's header, its overlay table moved, its
                    // wild encounter archive's CRC.
                    "    {\"code\": ${q(Black2Edition251.CODE)}, \"rev\": ${Black2Edition251.REV}, \"offset\": ${Black2Edition251.SIG_OFFSET}, " +
                    "\"word\": ${Black2Edition251.SIG}, \"crc\": {\"offset\": ${Black2Edition251.ENCOUNTERS_AT}, " +
                    "\"size\": ${Black2Edition251.ENCOUNTERS_SIZE}, \"value\": ${Black2Edition251.ENCOUNTERS_CRC}}, " +
                    "\"title\": ${q(GameTitles.BY_SHA1.getValue(Black2Edition251.V2_1_SHA1))}, \"version\": \"v2.1\"},\n" +
                    // Blaze Black / Volt White v3.1 (BlazeBlack): the retail Black's / White's header, its maker code word.
                    "    {\"code\": ${q(BlazeBlack.CODE_BLACK)}, \"rev\": ${BlazeBlack.REV}, \"offset\": ${BlazeBlack.SIG_OFFSET}, " +
                    "\"word\": ${BlazeBlack.SIG}, \"title\": ${q(GameTitles.BY_SHA1.getValue(BlazeBlack.BLAZE_BLACK_V3_1_FULL_SHA1))}, " +
                    "\"version\": \"v3.1\"},\n" +
                    "    {\"code\": ${q(BlazeBlack.CODE_WHITE)}, \"rev\": ${BlazeBlack.REV}, \"offset\": ${BlazeBlack.SIG_OFFSET}, " +
                    "\"word\": ${BlazeBlack.SIG}, \"title\": ${q(GameTitles.BY_SHA1.getValue(BlazeBlack.VOLT_WHITE_V3_1_FULL_SHA1))}, " +
                    "\"version\": \"v3.1\"},\n" +
                    // Boundless Black 2 (BoundlessBlack2): a game code of its own, told by its header's ARM9 offset and
                    // that ARM9's CRC32 (over the build's own range of it), an entry a build (each build's code is its own).
                    BoundlessBlack2.BUILDS.joinToString(",\n") { b ->
                        "    {\"code\": ${q(BoundlessBlack2.CODE)}, \"rev\": ${BoundlessBlack2.REV}, \"offset\": ${BoundlessBlack2.SIG_OFFSET}, " +
                            "\"word\": ${b.arm9Offset}, \"crc\": {\"offset\": ${b.arm9Offset + b.crcFrom}, " +
                            "\"size\": ${b.arm9Size - b.crcFrom}, \"value\": ${b.arm9Crc}}, " +
                            "\"title\": ${q(GameTitles.BY_SHA1.getValue(b.sha1))}, \"version\": ${q(b.version)}}"
                    },
            )
            append("\n  ],\n")
            // Hacks known by the table of addresses their ROM carries, every build whatever its hash (Hasep:
            // HasepSymbols.parse, RomSupportClassifier.isSupported): the site's ROM check looks for the same table.
            append("  \"tableHacks\": [\n")
            append(
                "    {\"code\": \"BPEE\", \"minSize\": 16777216, \"magic\": ${q(HasepSymbols.MAGIC)}, " +
                    "\"format\": ${HasepSymbols.FORMAT_VERSION}, \"layout\": ${HasepSymbols.LAYOUT_VERSION}, " +
                    "\"search\": ${HasepSymbols.SEARCH_BYTES}, \"title\": ${q(HasepSymbols.TITLE)}, \"version\": ${q(HasepSymbols.VERSIONS)}}",
            )
            append("\n  ],\n")
            append("  \"titles\": {\n")
            append(titles.entries.joinToString(",\n") { (sha1, title) -> "    ${q(sha1)}: ${q(title)}" })
            append("\n  },\n")
            append("  \"matrix\": {\n")
            append("    \"columns\": [${columns.joinToString(", ") { q(it) }}],\n")
            append("    \"rows\": [\n")
            append(rows.joinToString(",\n") { r ->
                "      {\"game\": ${q(r[0])}, \"version\": ${q(r[1])}, \"cells\": [${r.drop(2).joinToString(", ") { q(it) }}]}"
            })
            append("\n    ]\n  }\n}\n")
        }
    }

    private fun q(s: String) = buildString {
        append('"')
        for (c in s) when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c < ' ' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    }

    @Test
    fun `every supported hack has a version`() {
        val missing = TelemetrySampler.SUPPORTED_HACK_SHA1S - hackVersions.keys
        assertTrue("no *_V<version>_SHA1 constant for $missing", missing.isEmpty())
        assertEquals("v2.2.1-EX", hackVersions[TelemetrySampler.EMERALD_ROGUE_V2_2_1_EX_SHA1])
        assertEquals("v1.2b", hackVersions[TelemetrySampler.SOULGOLD_V1_2B_SHA1])
    }

    @Test
    fun `every DS cart has a title`() {
        assertEquals(TelemetrySampler.NDS_GAMES.map { it.first }.toSet(), dsTitles.keys)
    }

    @Test
    fun `every hack game code has a base game`() {
        assertEquals(TelemetrySampler.HACK_GAME_CODES, hackCodeBases.keys)
    }

    @Test
    fun `website compat json is up to date`() {
        val json = generate()
        if (System.getenv("UPDATE_SITE_DATA") == "1") {
            out.parentFile.mkdirs()
            out.writeText(json)
            return
        }
        assertTrue("${out.path} is missing - run with UPDATE_SITE_DATA=1", out.isFile)
        assertEquals(
            "${out.path} is stale: UPDATE_SITE_DATA=1 ./gradlew :app:testDebugUnitTest --tests '*SiteDataExportTest'",
            json, out.readText(),
        )
    }
}
