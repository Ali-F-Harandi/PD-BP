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
    /** Every kind of game whose support an update can add changes the cache's stamp, so its NOT SUPPORTED answer is read again. */
    @Test fun theStampNamesTheGamesOfEveryKind() {
        val games = RomFolder.SUPPORTED_GAMES
        for (id in com.pokedaisy.app.n3ds.N3dsCart.SUPPORTED) assertTrue("n3ds:$id" in games)
        for (id in com.pokedaisy.app.wii.WiiDisc.SUPPORTED) assertTrue("wii:$id" in games)
        assertTrue(games.any { it.startsWith("hasep:") })
        assertEquals(games.size, games.distinct().size)
    }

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
    /** LOOK FOR NEW GAMES off: the library still looks when its list can't stand. */
    @Test fun aListThatCannotStandIsLookedForAgain() {
        val list = listOf("/r/Retail.gba\t10\t20\t1", "/r/Other.gba\t10\t20\tU")
        assertFalse(RomFolder.owesNow(list, listOf("/r")))
        assertTrue(RomFolder.owesNow(list, listOf("/r", "/new")))
        assertTrue(RomFolder.owesNow(list + "/r/Hack.gba\t10\t20\tN?", listOf("/r")))
        // Written by an older version, or no list at all.
        assertTrue(RomFolder.owes(list, listOf("/r")))
        assertTrue(RomFolder.owes(emptyList(), listOf("/r")))
    }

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

    /** One game's best effort match changing has the others read again, but never takes them out of the library meanwhile (a
     * Discord report: every game not fully supported gone after a game, until the app was started again). */
    @Test fun gamesStayListedWhileTheyAreReadAgain() {
        val dir = "/storage/emulated/0/ROMs/gba"
        val before = listOf("Retail.gba" to "1", "Match.gba" to "M", "Partial.gba" to "P", "Hack.gba" to "T", "Other.gba" to "N", "Not a game.gba" to "U")
            .map { (name, code) -> "$dir/$name\t1234\t1700000000000\t$code" }
        val after = RomFolder.linesAfterMatchChange(before)
        assertEquals(RomFolder.listedPaths(before), RomFolder.listedPaths(after))
        assertEquals(setOf("$dir/Retail.gba"), RomFolder.cachedPaths(after).filterTo(HashSet()) { it.endsWith("Retail.gba") })
        assertEquals(listOf("1", "M?", "P?", "T?", "N?", "U?"), after.map { it.substringAfterLast('\t') })
        // Read once more from the file they're still waiting, not settled.
        assertEquals(after, RomFolder.linesAfterMatchChange(after))
    }

    /** An app update that reads more games (another #supported line) has the rest read again; they stay in the library. */
    @Test fun anUpdateKeepsTheLibrary() {
        val lines = listOf("#supported\told", "/r/Hack.gba\t1234\t1700000000000\tT", "/r/Retail.gba\t1234\t1700000000000\t1")
        assertEquals(setOf("/r/Hack.gba", "/r/Retail.gba"), RomFolder.listedPathsAsWritten(lines))
        assertEquals(setOf("/r/Retail.gba"), RomFolder.cachedPaths(lines + "#blocked\t" + com.pokedaisy.app.companion.data.BlockedGames.stamp))
    }

    /** A file that couldn't be read is read again by the next scan, and keeps the place it had. */
    @Test fun aGameThatCouldNotBeReadIsAskedAgain() {
        val p = "/r/Game.nds"
        assertEquals("$p\t10\t20\t1?", RomFolder.unreadLine("$p\t10\t20\t1", p, 10, 20, named = false))
        assertEquals("$p\t10\t20\tN?", RomFolder.unreadLine(null, p, 10, 20, named = true))
        assertEquals("$p\t10\t20\tU?", RomFolder.unreadLine(null, p, 10, 20, named = false))
        // Another file since (its size changed): the old answer isn't its.
        assertEquals("$p\t11\t20\tU?", RomFolder.unreadLine("$p\t10\t20\t1", p, 11, 20, named = false))
        assertEquals(emptySet<String>(), RomFolder.cachedPaths(listOf("$p\t10\t20\tU?")))
    }

    @Test fun theLogsSummaryCountsByTypeWithoutNames() {
        assertEquals("3ds 2: 2x1, nds 3: 1x1 2xU?", RomFolder.summary(listOf("/r/a.nds" to "U?", "/r/b.3ds" to "1", "/r/c.NDS" to "1", "/r/d.3ds" to "1", "/r/e.nds" to "U?")))
    }

    /** DELETE is for the app's own copies: a frontend's game, or one whose folder was just unlinked, is the player's file. */
    @Test
    fun onlyTheAppsOwnCopiesCanBeDeleted() {
        val own = "/data/app/files/roms"
        assertTrue(RomFolder.heldByApp("$own/Emerald.gba", own, listOf("/sd/gba")))
        assertFalse(RomFolder.heldByApp("/sd/gba/Emerald.gba", own, listOf("/sd/gba")))
        assertFalse(RomFolder.heldByApp("/sd/gba/Emerald.gba", own, emptyList()))
        assertFalse(RomFolder.heldByApp("$own/Emerald.gba", own, listOf(own)))
    }

    /** GAME KITS' DELETE and TURN IT OFF call it on the UI thread: taking the lock a scan holds for minutes froze the app. */
    @Test
    fun aKitChangeDoesNotWaitForARunningScan() {
        fun locks(name: String) = RomFolder::class.java.declaredMethods.single { it.name == name }
            .let { java.lang.reflect.Modifier.isSynchronized(it.modifiers) }
        assertFalse(locks("forgetVerdicts"))
        assertTrue(locks("applyKitChange"))
        assertTrue(locks("scan"))
    }
}
