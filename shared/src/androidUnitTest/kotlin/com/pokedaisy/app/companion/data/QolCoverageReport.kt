package com.pokedaisy.app.companion.data

import okio.Path.Companion.toPath
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Not a check: a table of which GBA ROM each QoL helper finds its code in (`build/qol-coverage.tsv`), to see where the
 * helpers still read N/A. Opt in: `QOL_REPORT=1 ./gradlew :shared:testDebugUnitTest --tests '*QolCoverageReport'`.
 */
class QolCoverageReport {
    @Test fun report() {
        assumeTrue(System.getenv("QOL_REPORT") == "1")
        val out = StringBuilder("rom\tcode\tsize\twild\ttms\ttext\thm\texpShare\tlevelCap\tbeep\tpoison\tcatch\tfish\tnick\n")
        for (f in File(RETAIL_ROM_DIR).listFiles { x -> x.extension == "gba" }.orEmpty().sortedBy { it.name }) {
            if (f.length() < (1 shl 20)) continue
            val p = f.path.toPath()
            val head = f.inputStream().use { it.readNBytes(0xC0) }
            val code = String(head, 0xAC, 4, Charsets.ISO_8859_1)
            fun <T> t(b: () -> T?): String = runCatching { b() }.getOrNull().let { v ->
                when (v) { null -> "-"; is Long -> if (v == 0L) "-" else "Y"; is List<*> -> if (v.isEmpty()) "-" else "Y${v.size}"; else -> "Y" }
            }
            val q = runCatching { QuietPatches.find(p) }.getOrNull()
            out.append(listOf(f.name, code, f.length() shr 20, t { WildEncounters.find(p) }, if (ReusableTms.alreadyReusable(p)) "own" else t { ReusableTms.find(p) }, t { InstantText.find(p) },
                t { HmFree.find(p) }, t { ExpShare.find(p) }, t { LevelCap.find(p) }, if (q?.beep != null) "Y" else "-", if (q?.poison != null) "Y" else "-", t { AlwaysCatch.find(p) }, t { EasyFishing.find(p) }, t { SkipNicknames.find(p) }).joinToString("\t")).append('\n')
        }
        File("build").mkdirs()
        File("build/qol-coverage.tsv").writeText(out.toString())
    }
}
