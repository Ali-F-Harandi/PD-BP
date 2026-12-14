package com.pokedaisy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

/** Linking several ROMs folders ([RomFolder.coveredBy], [RomFolder.withFolder]): each file is looked through once. */
class RomFolderTest {
    private val gba = "/storage/emulated/0/ROMs/gba"
    private val nds = "/storage/emulated/0/ROMs/nds"

    @Test fun aFolderBesideTheOthersIsAdded() {
        assertNull(RomFolder.coveredBy(listOf(gba), nds))
        assertEquals(listOf(gba, nds), RomFolder.withFolder(listOf(gba), nds))
    }

    @Test fun theSameFolderOrOneInsideIsAlreadyLinked() {
        assertEquals(gba, RomFolder.coveredBy(listOf(gba, nds), gba))
        assertEquals(gba, RomFolder.coveredBy(listOf(gba, nds), "$gba/Retail"))
        assertEquals(gba, RomFolder.coveredBy(listOf(gba), "$gba/"))
    }

    @Test fun aNameThatOnlyStartsTheSameIsNotInside() {
        assertNull(RomFolder.coveredBy(listOf(gba), "${gba}c"))
    }

    @Test fun aFolderHoldingLinkedOnesTakesTheirPlace() {
        val roms = "/storage/emulated/0/ROMs"
        val sd = "/storage/XXXX-XXXX/gb"
        assertEquals(listOf(sd, roms), RomFolder.withFolder(listOf(gba, sd, nds), roms))
    }

    /** One folder under two names (/sdcard is /storage/emulated/0): already linked, and a folder holding the other name
     * replaces it (a player's library listed every ROM twice). */
    @Test fun aFolderLinkedUnderAnotherNameIsTheSame() {
        val root = Files.createTempDirectory("roms").toFile()
        val real = java.io.File(root, "emulated/ROMs/gba").apply { mkdirs() }
        val alias = java.io.File(root, "sdcard")
        Files.createSymbolicLink(alias.toPath(), java.io.File(root, "emulated").toPath())
        val viaAlias = java.io.File(alias, "ROMs/gba").path
        assertEquals(real.path, RomFolder.coveredBy(listOf(real.path), viaAlias))
        assertEquals(real.path, RomFolder.coveredBy(listOf(real.path), "$viaAlias/Retail"))
        assertEquals(listOf(java.io.File(alias, "ROMs").path), RomFolder.withFolder(listOf(real.path), java.io.File(alias, "ROMs").path))
        root.deleteRecursively()
    }

    /** macOS's "._" metadata files beside each game on a card are never listed as games of their own. */
    @Test fun macMetadataFilesAreNotGames() {
        assertTrue(RomFolder.listsName("Pokemon - FireRed Version (USA).gba"))
        assertTrue(RomFolder.listsName("Pokemon - HeartGold Version.nds"))
        assertFalse(RomFolder.listsName("._Pokemon - FireRed Version (USA).gba"))
        assertFalse(RomFolder.listsName("._Pokemon - HeartGold Version.nds"))
        assertFalse(RomFolder.listsName(".hidden.gba"))
        assertFalse(RomFolder.listsName("notes.txt"))
    }

    /** A 1.5.x scan cache (no #blocked line) after the update: its games stay listed, only a file the size of a blocked
     * game is checked again. 1.6.0 dropped the whole cache and the library stood empty until a full rescan finished. */
    @Test fun anUpdateKeepsTheScanCache() {
        val oldCache = listOf(
            "#supported\t0",
            "/storage/emulated/0/ROMs/gba/FireRed.gba\t16777216\t1700000000000\t1",
            "/storage/emulated/0/ROMs/gba/Big Hack.gba\t33554432\t1700000000000\t1",
            "/storage/emulated/0/ROMs/gbc/Crystal.gbc\t2097152\t1700000000000\t1",
            "/storage/emulated/0/ROMs/nds/HeartGold.nds\t134217728\t1700000000000\t1",
        )
        val kept = RomFolder.cachedPaths(oldCache)
        assertTrue("/storage/emulated/0/ROMs/gbc/Crystal.gbc" in kept)
        assertTrue("/storage/emulated/0/ROMs/nds/HeartGold.nds" in kept)
        // 32 MB (Ghost Grey) and 16 MB (Recharged): a blocked game's size, so they're checked again.
        assertFalse("/storage/emulated/0/ROMs/gba/Big Hack.gba" in kept)
        assertFalse("/storage/emulated/0/ROMs/gba/FireRed.gba" in kept)
    }

    /** A blocked game in a linked folder stays in the library under its BLOCKED tag, kept off ("X") or not ("B"); a plain
     * unsupported file ("U") doesn't. */
    /** The library asks on the UI thread: a linked folder is checked once, never each game in it (a stat per game on a slow
     * SD card a scan was reading froze it, Crashlytics 1.7.1-beta.2); a folder that's gone takes its games with it. */
    @Test fun foundAsksEachFolderOnceNotEachGame() {
        val listed = mapOf("/sd/gba/a.gba" to true, "/sd/gba/b.gba" to true, "/sd/gba/c.gba" to false, "/sd/nds/d.nds" to true, "/sd/gba/h.gba" to true)
        val asked = mutableListOf<String>()
        val found = RomFolder.foundPaths(listed, listOf("/sd/gba", "/sd/nds"), setOf("/sd/gba/h.gba")) { asked += it; it != "/sd/nds" }
        assertEquals(listOf("/sd/gba/a.gba", "/sd/gba/b.gba"), found)
        assertEquals(listOf("/sd/gba", "/sd/nds"), asked)
    }

    @Test fun blockedGamesStayListed() {
        val listed = RomFolder.listedPaths(listOf(
            "/storage/emulated/0/ROMs/gba/Blocked.gba\t1234\t1700000000000\tX",
            "/storage/emulated/0/ROMs/gba/Blocked Debug.gba\t1234\t1700000000000\tB",
            "/storage/emulated/0/ROMs/gba/Other.gba\t1234\t1700000000000\tU",
        ))
        assertEquals(setOf("/storage/emulated/0/ROMs/gba/Blocked.gba", "/storage/emulated/0/ROMs/gba/Blocked Debug.gba"), listed)
    }
}
