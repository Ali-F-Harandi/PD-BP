package com.pokedaisy.app.cloud

import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.RomArt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The website's sprite sheets ([SpriteSheet], [CloudArt]): where each icon lands, the name being the file's SHA-256, one
 * upload per account and ROM (a sheet the account already has isn't sent again), and real sheets from the player's own
 * FireRed ROM and HeartGold cart within the server's limits (functions/art.js), written to app/build/sprites/ to look at.
 */
class CloudArtTest {
    @get:Rule
    val tmp = TemporaryFolder()

    /** A 32 x 64 icon (both frames) whose first frame is one colour per species, the second another. */
    private fun icon(i: Int) = RomArt.Image(32, 64).also { img ->
        for (y in 0 until 64) for (x in 0 until 32) img.argb[y * 32 + x] = if (y < 32) (0xFF shl 24) or i else 0xFF00FF00.toInt()
    }

    @Test
    fun eachIconLandsInItsCellAndTheNameIsTheFilesHash() {
        val sheet = SpriteSheet.build(SpriteSheet.GEN3_COUNT, SpriteSheet.GEN3_EGG) { if (it == 0) null else icon(it) }!!
        assertEquals(SpriteSheet.sha256(sheet.png), sheet.sha256)
        val img = RomArt.Image.decodePng(sheet.png)!!
        assertEquals(32 * 32, img.width)
        assertEquals(13 * 32, img.height)   // 413 cells, 32 to a row
        for (i in listOf(1, 31, 32, 277, 412)) {
            val x = (i % 32) * 32 + 5
            val y = (i / 32) * 32 + 7
            assertEquals("cell $i", (0xFF shl 24) or i, img.argb[y * img.width + x])
        }
        assertEquals("species 0 has no icon", 0, img.argb[3 * img.width + 3])
        // The same icons, the same bytes: two devices (or two games with the same art) make the same sheet.
        val again = SpriteSheet.build(SpriteSheet.GEN3_COUNT, SpriteSheet.GEN3_EGG) { if (it == 0) null else icon(it) }!!
        assertEquals(sheet.sha256, again.sha256)
    }

    @Test
    fun aRomWithHardlyAnyIconsMakesNoSheet() {
        assertNull(SpriteSheet.build(SpriteSheet.GEN3_COUNT, SpriteSheet.GEN3_EGG) { if (it in 1..5) icon(it) else null })
    }

    @Test
    fun anAccountSendsASheetOnceAndEveryGameNamesIt() {
        val cloud = FakeCloud()
        val sheet = SpriteSheet.build(SpriteSheet.GEN3_COUNT, SpriteSheet.GEN3_EGG) { icon(it) }!!
        val a = cloud.device("Thor")
        val b = cloud.device("Phone")
        val stateA = SyncState(File(tmp.newFolder("a"), "state.json"))
        val stateB = SyncState(File(tmp.newFolder("b"), "state.json"))
        val fireRed = LocalGame("a".repeat(40), "FireRed", "gba", File(tmp.root, "fr.sav"))
        val randomized = LocalGame("b".repeat(40), "FireRed (Randomized)", "gba", File(tmp.root, "frr.sav"))
        var builds = 0
        CloudArt.send(a, stateA, fireRed) { builds++; sheet }
        assertEquals(1, cloud.artUploads)
        assertTrue(sheet.sha256 in cloud.art)
        // Another game with the same art, and the other device: the account has it, nothing goes up again.
        CloudArt.send(a, stateA, randomized) { builds++; sheet }
        CloudArt.send(b, stateB, fireRed) { builds++; sheet }
        assertEquals(1, cloud.artUploads)
        assertEquals(sheet.sha256, cloud.gameArt[fireRed.gameKey]?.sheet)
        assertEquals(sheet.sha256, cloud.gameArt[randomized.gameKey]?.sheet)
        assertEquals(SpriteSheet.GEN3_EGG, cloud.gameArt[fireRed.gameKey]?.egg)
        // A game whose sheet this device sent isn't read again.
        CloudArt.send(a, stateA, fireRed) { builds++; sheet }
        assertEquals(3, builds)
    }

    @Test
    fun aRomWithNoIconsIsntReadAgain() {
        val cloud = FakeCloud()
        val state = SyncState(File(tmp.newFolder("s"), "state.json"))
        val game = LocalGame("c".repeat(40), "Hack", "gba", File(tmp.root, "h.sav"))
        var builds = 0
        CloudArt.send(cloud.device("Thor"), state, game) { builds++; null }
        CloudArt.send(cloud.device("Thor"), state, game) { builds++; null }
        assertEquals(1, builds)
        assertEquals(0, cloud.artUploads)
        assertNull(cloud.gameArt[game.gameKey])
    }

    /** The player's own carts (skipped without them): a sheet per game, under the server's 1 MB, every species drawn. */
    @Test
    fun realSheetsFromThePlayersOwnCarts() {
        val gba = File(RETAIL_ROM_DIR, "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba")
        val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds/Pokemon - HeartGold Version (USA).nds")
        assumeTrue("needs the FireRed ROM", gba.isFile)
        val out = File("build/sprites").apply { mkdirs() }
        val fr = SpriteSheet.forGame(LocalGame("dd5945db9b930750cb39d00c84da8571feebf417", "FireRed", "gba", File("x")), gba)
        assertNotNull(fr)
        assertTrue("FireRed's sheet is ${fr!!.png.size} bytes", fr.png.size <= CloudLimits.MAX_ART)
        File(out, "firered.png").writeBytes(fr.png)
        if (nds.isFile) {
            val hg = SpriteSheet.forGame(LocalGame("e".repeat(40), "HeartGold", "nds", File("x")), nds)
            assertNotNull(hg)
            assertTrue("HeartGold's sheet is ${hg!!.png.size} bytes", hg.png.size <= CloudLimits.MAX_ART)
            assertEquals(SpriteSheet.DS_EGG, hg.egg)
            File(out, "heartgold.png").writeBytes(hg.png)
        }
    }
}
