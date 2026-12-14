package com.pokedaisy.app.companion.kits

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OfficialKitCatalogTest {
    private val json = """
        {"format": 1, "kits": [
          {"id": "official.starfall", "version": 2, "file": "official.starfall-2.pdkit", "name": "Starfall", "author": "PokeDaisy",
           "title": "Starfall Version", "platform": "gba", "parts": ["dex", "guide", "rumble"], "minApp": "1.7.0", "size": 9216,
           "builds": [{"name": "v2", "version": "2.0", "sha1": ["AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"], "crc32": ["0badf00d"]},
                      {"name": "v2-1", "version": "2.1 QoL", "sha1": ["bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", "not-a-sha1"]}]},
          {"id": "official.mossgrove", "version": 1, "file": "official.mossgrove-1.pdkit", "title": "Mossgrove", "platform": "nds",
           "retiredIn": "1.8.0", "builds": [{"name": "fr", "version": "French cart", "crc32": ["12345678"]}]},
          {"id": "official.later", "version": 1, "file": "official.later-1.pdkit", "minApp": "9.0.0", "builds": []},
          {"id": "tester.notours", "version": 1, "file": "tester.notours-1.pdkit"},
          {"id": "official.badfile", "version": 1, "file": "../escape.pdkit"},
          {"id": "official.noversion", "file": "official.noversion-1.pdkit"}
        ]}
    """.trimIndent()

    @Test
    fun readsEntriesAndLeavesOutWhatIsNotRight() {
        val cat = OfficialKitCatalog.parse(json)
        assertEquals(listOf("official.starfall", "official.mossgrove", "official.later"), cat.entries.map { it.id })
        val star = cat.entries[0]
        assertEquals(listOf("2.0", "2.1 QoL"), star.versions)
        assertEquals(listOf("dex", "guide"), star.parts) // an unknown part is dropped
        assertEquals(listOf("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"), star.builds[0].sha1) // lower-cased
        assertEquals(listOf("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"), star.builds[1].sha1) // a bad hash is dropped
        assertEquals(9216L, star.size)
        assertEquals("nds", cat.entries[1].platform)
        assertEquals("official.later", cat.entries[2].title) // no title: the id
    }

    @Test
    fun matchesByHashOnlyWhileTheKitIsOffered() {
        val cat = OfficialKitCatalog.parse(json)
        assertEquals("2.0", cat.match("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", null, "1.7.0")?.second?.version)
        assertEquals("official.starfall", cat.match(null, "0BADF00D", "1.7.0")?.first?.id)
        assertEquals("official.mossgrove", cat.match(null, "12345678", "1.7.1")?.first?.id)
        assertNull(cat.match(null, "12345678", "1.8.0")) // retired: the app reads it itself
        assertNull(cat.match("cccccccccccccccccccccccccccccccccccccccc", "ffffffff", "1.7.0"))
        assertEquals(listOf("official.starfall", "official.later"), cat.offered("1.8.0").map { it.id })
    }

    @Test
    fun knowsWhenAKitNeedsANewerApp() {
        val (star, moss, later) = OfficialKitCatalog.parse(json).entries
        assertFalse(star.needsNewerApp("1.7.0"))
        assertTrue(star.needsNewerApp("1.6.2.2"))
        assertFalse(moss.needsNewerApp("1.0")) // no minApp
        assertTrue(later.needsNewerApp("1.7.1"))
    }

    @Test
    fun refusesWhatIsNotACatalog() {
        assertFailsWith<KitError> { OfficialKitCatalog.parse("[]") }
        assertFailsWith<KitError> { OfficialKitCatalog.parse("""{"format": 2, "kits": []}""") }
        assertEquals(0, OfficialKitCatalog.parse("""{"format": 1}""").entries.size)
    }

    @Test
    fun keepsTheLastCatalogForHalfAnHour() {
        var reads = 0
        val fetch = { url: String, _: Int -> reads++; assertEquals(OfficialKitCatalog.URL, url); json.encodeToByteArray() }
        OfficialKitCatalogs.set(null)
        OfficialKitCatalogs.load(1_000L, fetch)
        OfficialKitCatalogs.load(1_000L + OfficialKitCatalogs.MAX_AGE_MS - 1, fetch)
        assertEquals(1, reads)
        OfficialKitCatalogs.load(1_000L + OfficialKitCatalogs.MAX_AGE_MS, fetch)
        OfficialKitCatalogs.load(1_000L + OfficialKitCatalogs.MAX_AGE_MS, fetch, force = true)
        assertEquals(3, reads)
        OfficialKitCatalogs.set(null)
    }

    @Test
    fun kitFilesGoThroughTheSitesCounter() {
        assertEquals("https://pokedaisy.com/dl/kits/official.starfall-2.pdkit?via=app", OfficialKitUpdater.fileUrl("official.starfall-2.pdkit", OfficialKitUpdater.VIA_APP))
        assertEquals("https://pokedaisy.com/dl/kits/official.starfall-2.pdkit?via=auto", OfficialKitUpdater.fileUrl("official.starfall-2.pdkit", OfficialKitUpdater.VIA_AUTO))
    }
}
