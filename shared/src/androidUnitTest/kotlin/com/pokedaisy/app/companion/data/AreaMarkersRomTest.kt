package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.AreaMap.MapId
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.CRC32

/**
 * The AREA map markers ([AreaMarkers]) against the guide's HERE rows, on the player's own ROMs (skips a missing one): every
 * item ball and hidden item the maps' events hold should be a row the guide lists for the same area, and the other way
 * round. Differences with a reason are in [KNOWN]; anything else fails with the area and the diff.
 */
class AreaMarkersRomTest {
    private data class Case(val file: String, val guide: GuideId)

    private val cases = listOf(
        Case("Pokemon - Emerald Version (USA, Europe).gba", GuideId.EMERALD),
        Case("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", GuideId.FIRERED),
        Case("Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba", GuideId.LEAFGREEN),
    )

    /** A thing as both sides spell it: ITEM or HIDDEN, the item and the flag. */
    private data class Key(val kind: AreaKind, val item: Int, val flag: Int) {
        override fun toString() = "$kind item $item flag 0x${flag.toString(16)}"
    }

    /**
     * Explained differences, "<file> <mapsec> <side> <kind> <item> <flag>" -> reason. Side is ROM (a marker the guide
     * doesn't list) or GUIDE (a row no marker matches).
     */
    private val KNOWN = mapOf<String, String>()

    private fun load(c: Case): Pair<AreaMapTables, (Long, Int) -> ByteArray>? {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + c.file) ?: return null
        val bytes = java.io.File(RETAIL_ROM_DIR + c.file).readBytes()
        val t = AREA_MAP_TABLES[CRC32().apply { update(bytes) }.value] ?: error("${c.file}: no row by its CRC")
        return t to { a, n -> rom.readCoreMemory(a, n) }
    }

    /** The ROM's markers by map section, as [Key]s. */
    private fun fromRom(t: AreaMapTables, read: (Long, Int) -> ByteArray): Map<Int, List<Key>> {
        val out = HashMap<Int, MutableList<Key>>()
        for (g in t.mapGroupSizes.indices) for (n in 0 until t.mapGroupSizes[g]) {
            val id = MapId(g, n)
            val sec = AreaMap.info(t, id, read)?.mapsec ?: continue
            for (m in AreaMarkers.read(t, id, read)) {
                val kind = if (m.kind == AreaMarkers.Kind.BALL) AreaKind.ITEM else AreaKind.HIDDEN
                out.getOrPut(sec) { mutableListOf() } += Key(kind, m.item, m.flag)
            }
        }
        return out
    }

    /** The guide's ITEM and HIDDEN rows by map section, as [Key]s. */
    private fun fromGuide(guide: GuideId): Map<Int, List<Key>> {
        randomizedRetail = null
        return allAreaThings(guide).mapValues { (_, things) ->
            things.filter { it.kind == AreaKind.ITEM || it.kind == AreaKind.HIDDEN }.map { Key(it.kind, it.id, it.flag) }
        }.filterValues { it.isNotEmpty() }
    }

    @Test fun `markers match the HERE rows`() {
        var ran = 0
        for (c in cases) {
            val (t, read) = load(c) ?: continue
            ran++
            val rom = fromRom(t, read)
            val guide = fromGuide(c.guide)
            val bad = mutableListOf<String>()
            var compared = 0
            for (sec in (rom.keys + guide.keys).toSortedSet()) {
                val r = rom[sec].orEmpty().groupingBy { it }.eachCount()
                val g = guide[sec].orEmpty().groupingBy { it }.eachCount()
                compared += g.values.sum()
                for (k in (r.keys + g.keys)) {
                    val romOnly = (r[k] ?: 0) - (g[k] ?: 0)
                    if (romOnly == 0) continue
                    val side = if (romOnly > 0) "ROM" else "GUIDE"
                    val id = "${c.file} $sec $side ${k.kind} ${k.item} ${k.flag}"
                    if (id !in KNOWN) bad += "mapsec $sec: $side has ${Math.abs(romOnly)} more of $k"
                }
            }
            println("${c.file}: ${rom.size} map sections with markers, ${guide.size} with guide rows, $compared guide rows compared, ${bad.size} differences")
            assertTrue("${c.file}: no guide rows to compare", compared > 0)
            assertTrue("${c.file}:\n" + bad.joinToString("\n"), bad.isEmpty())
        }
        org.junit.Assume.assumeTrue("no retail Emerald / FireRed / LeafGreen in $RETAIL_ROM_DIR", ran > 0)
    }
}
