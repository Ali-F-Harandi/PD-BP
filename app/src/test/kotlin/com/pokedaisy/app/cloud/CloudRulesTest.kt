package com.pokedaisy.app.cloud

import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * ROM hacks' rules sheets for the website ([CloudRules]): one upload per account and sheet, the same bytes on every
 * device, none for a retail cart; and from the player's own hack ROMs (skipped without them) a rules sheet and a sprite
 * sheet with the hack's every species, within the server's limits (functions/art.js).
 */
class CloudRulesTest {
    // ROM hacks' saves are behind FeatureFlags.saveEditorHacks (off); these tests read them.
    init { com.pokedaisy.app.companion.data.save.SaveEditorHacks.enabled = true }

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun anAccountSendsASheetOnceAndTheGameNamesIt() {
        val cloud = FakeCloud()
        val gz = CloudRules.gzip("""{"v":1}""")
        assertTrue("the same text gzips to the same bytes", gz.contentEquals(CloudRules.gzip("""{"v":1}""")))
        val a = cloud.device("Thor")
        val b = cloud.device("Phone")
        val stateA = SyncState(File(tmp.newFolder("a"), "state.json"))
        val stateB = SyncState(File(tmp.newFolder("b"), "state.json"))
        val hack = LocalGame("a".repeat(40), "Unbound", "gba", File(tmp.root, "u.sav"))
        var builds = 0
        CloudRules.send(a, stateA, hack) { builds++; gz }
        CloudRules.send(b, stateB, hack) { builds++; gz }
        CloudRules.send(a, stateA, hack) { builds++; gz }
        assertEquals("built once a device", 2, builds)
        assertEquals(1, cloud.rules.size)
        assertEquals(SpriteSheet.sha256(gz), cloud.gameRules[hack.gameKey])
        // Nothing to send (a retail cart): asked once, never again.
        val retail = LocalGame("b".repeat(40), "FireRed", "gba", File(tmp.root, "f.sav"))
        CloudRules.send(a, stateA, retail) { builds++; null }
        CloudRules.send(a, stateA, retail) { builds++; null }
        assertEquals(3, builds)
        assertNull(cloud.gameRules[retail.gameKey])
    }

    private fun sha1(f: File) = MessageDigest.getInstance("SHA-1").digest(f.readBytes()).joinToString("") { "%02x".format(it) }

    @Test
    fun realHacksSendTheirRulesAndEverySpecies() {
        val roms = File(RETAIL_ROM_DIR)
        val fireRed = File(roms, "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba")
        if (fireRed.isFile) assertNull("retail sends none", CloudRules.forGame(LocalGame(sha1(fireRed), "FireRed", "gba", File("x")), fireRed))
        var ran = 0
        for (name in listOf("Pokemon Unbound (v2.1.1.1).gba", "Pokemon Lazarus (v2.0).gba", "Pokemon Emerald Seaglass (v3.0).gba", "Pokemon Glazed (v9.2.0).gba")) {
            val rom = File(roms, name)
            if (!rom.isFile) continue
            ran++
            val game = LocalGame(sha1(rom), name, "gba", File("x"))
            val gz = CloudRules.forGame(game, rom)
            assertTrue("$name sends rules", gz != null && gz.size <= CloudLimits.MAX_RULES)
            val sheet = JSONObject(GZIPInputStream(gz!!.inputStream()).readBytes().toString(Charsets.UTF_8))
            val egg = sheet.getJSONObject("rules").getInt("egg")
            val art = SpriteSheet.forGame(game, rom)
            if (art != null) {
                assertTrue("$name's sprites: ${art.png.size} bytes", art.png.size <= CloudLimits.MAX_ART)
                if (egg > SpriteSheet.GEN3_EGG) assertEquals("$name: every species", egg + 1, art.count)
                File("build/sprites").apply { mkdirs() }.let { File(it, name.substringBefore(" (") + ".png").writeBytes(art.png) }
            }
            println("$name: rules ${gz.size} bytes, egg $egg, sprites ${art?.count} cells ${art?.png?.size} bytes")
        }
        assumeTrue("no hack ROMs here", ran > 0)
    }
}
