package com.pokedaisy.app.cloud

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Two devices and one cloud ([FakeCloud], the server's rules in memory), through the cases players will hit. */
class CloudSyncTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val cloud = FakeCloud()
    private val key = "f".repeat(40)

    private inner class Device(name: String) {
        val api = cloud.device(name)
        val dir = tmp.newFolder(name)
        val backups = mutableListOf<ByteArray>()
        var replaced = 0
        val sync = CloudSync(api, SyncState(File(dir, "state.json")), object : SaveHooks {
            override fun backup(save: File): Boolean { backups += save.readBytes(); return true }
            override fun replaced(game: LocalGame) { replaced++ }
        })
        val game = LocalGame(key, "Game", "gba", File(dir, "Game.sav"))
        fun play(b: Int) = game.save.writeBytes(ByteArray(131072) { b.toByte() } + ByteArray(16) { 9 })
        fun bytes() = game.save.readBytes()
    }

    private fun save(b: Int) = ByteArray(131072) { b.toByte() } + ByteArray(16) { 9 }

    @Test
    fun aSaveTravelsBetweenDevices() {
        val thor = Device("thor")
        val phone = Device("phone")
        thor.play(1)
        assertEquals(CloudSync.Outcome.Uploaded, thor.sync.sync(thor.game))
        assertEquals(CloudSync.Outcome.Downloaded, phone.sync.sync(phone.game))
        assertArrayEquals(save(1), phone.bytes())
        assertEquals(1, phone.replaced)
        phone.play(2)
        assertEquals(CloudSync.Outcome.Uploaded, phone.sync.sync(phone.game))
        assertEquals(CloudSync.Outcome.Downloaded, thor.sync.sync(thor.game))
        assertArrayEquals(save(2), thor.bytes())
        // The save it replaced was backed up first.
        assertArrayEquals(save(1), thor.backups.last())
        assertEquals(CloudSync.Outcome.InStep, thor.sync.sync(thor.game))
    }

    @Test
    fun aFullCloudRefusesAndKeepsTheSave() {
        val thor = Device("thor")
        thor.play(1)
        assertEquals(CloudSync.Outcome.Uploaded, thor.sync.sync(thor.game))
        // The admin's override: room for the save already there, not for another version.
        cloud.limits = CloudAccount(maxBytes = cloud.usedBytes() + 1000)
        thor.play(2)
        val out = thor.sync.sync(thor.game)
        assertTrue(out is CloudSync.Outcome.Failed && out.error.reason == CloudException.Reason.FULL)
        assertArrayEquals(save(2), thor.bytes())
        assertEquals(SaveFacts.sha1Of(save(1)), cloud.games[key]!!.head!!.sha1)
        // Room again: it goes up.
        cloud.limits = CloudAccount()
        assertEquals(CloudSync.Outcome.Uploaded, thor.sync.sync(thor.game))
    }

    @Test
    fun aFullAccountTakesNoNewGameButOlderSavesMakeRoom() {
        val thor = Device("thor")
        cloud.limits = CloudAccount(maxSaves = 2)
        thor.play(1)
        assertEquals(CloudSync.Outcome.Uploaded, thor.sync.sync(thor.game))
        thor.play(2)
        assertEquals(CloudSync.Outcome.Uploaded, thor.sync.sync(thor.game))
        thor.play(3)
        // A third version: the oldest older one goes, the current save stays.
        assertEquals(CloudSync.Outcome.Uploaded, thor.sync.sync(thor.game))
        assertEquals(2, cloud.games[key]!!.versions.size)
        assertEquals(SaveFacts.sha1Of(save(3)), cloud.games[key]!!.head!!.sha1)
        // Two games fill two saves: a third game is refused as FULL, and its save stays on the device.
        val other = LocalGame("e".repeat(40), "Other", "gba", File(thor.dir, "Other.sav")).also { it.save.writeBytes(save(7)) }
        assertEquals(CloudSync.Outcome.Uploaded, thor.sync.sync(other))
        val third = LocalGame("d".repeat(40), "Third", "gba", File(thor.dir, "Third.sav")).also { it.save.writeBytes(save(8)) }
        val out = thor.sync.sync(third)
        assertTrue(out is CloudSync.Outcome.Failed && out.error.reason == CloudException.Reason.FULL)
        assertArrayEquals(save(8), third.save.readBytes())
    }

    @Test
    fun anOfflineDeviceNeverOverwritesNewerProgress() {
        val thor = Device("thor")
        val phone = Device("phone")
        thor.play(1)
        thor.sync.sync(thor.game)
        phone.sync.sync(phone.game)
        // The phone goes offline and plays; the Thor plays and uploads meanwhile.
        phone.api.online = false
        phone.play(2)
        assertTrue(phone.sync.sync(phone.game) is CloudSync.Outcome.Failed)
        thor.play(3)
        thor.sync.sync(thor.game)
        // Back online: a conflict, and the cloud still holds the Thor's save.
        phone.api.online = true
        val c = phone.sync.sync(phone.game)
        assertTrue(c is CloudSync.Outcome.Conflict)
        assertTrue(phone.sync.state[key].conflict)
        assertEquals(SaveFacts.sha1Of(save(3)), cloud.games[key]!!.head!!.sha1)
        assertArrayEquals(save(2), phone.bytes())
        // DECIDE LATER: still a conflict next time, nothing moved.
        phone.sync.decideLater(phone.game)
        assertTrue(phone.sync.sync(phone.game) is CloudSync.Outcome.Conflict)
    }

    @Test
    fun keepingTheCloudsSideKeepsTheLocalOneToo() {
        val (thor, phone) = conflicted()
        assertEquals(CloudSync.Outcome.Downloaded, phone.sync.keepCloud(phone.game))
        assertArrayEquals(save(3), phone.bytes())
        val kept = cloud.games[key]!!.versions.single { it.kind == VersionKind.CONFLICT }
        assertEquals(SaveFacts.sha1Of(save(2)), kept.sha1)
        assertArrayEquals(save(2), phone.backups.last())
        assertTrue(!phone.sync.state[key].conflict)
        assertEquals(CloudSync.Outcome.InStep, thor.sync.sync(thor.game))
    }

    @Test
    fun keepingThisDevicesSideMakesItTheNewestAndKeepsTheOther() {
        val (thor, phone) = conflicted()
        assertEquals(CloudSync.Outcome.Uploaded, phone.sync.keepLocal(phone.game))
        assertEquals(SaveFacts.sha1Of(save(2)), cloud.games[key]!!.head!!.sha1)
        assertTrue(cloud.games[key]!!.versions.any { it.sha1 == SaveFacts.sha1Of(save(3)) })
        assertEquals(CloudSync.Outcome.Downloaded, thor.sync.sync(thor.game))
        assertArrayEquals(save(2), thor.bytes())
    }

    @Test
    fun twoUploadsAtOnceNeverBothLand() {
        val thor = Device("thor")
        val phone = Device("phone")
        thor.play(1); thor.sync.sync(thor.game); phone.sync.sync(phone.game)
        // Both read the head (rev 1), then both upload: the second finds the head moved.
        val head = phone.api.head(key)
        thor.play(2); thor.sync.sync(thor.game)
        phone.play(3)
        assertTrue(phone.sync.sync(phone.game, head, headKnown = true) is CloudSync.Outcome.Conflict)
        assertEquals(2, cloud.games[key]!!.head!!.rev)
    }

    @Test
    fun aBlankSaveNeverGoesUpAndAMissingOneComesDown() {
        val thor = Device("thor")
        val phone = Device("phone")
        thor.play(1); thor.sync.sync(thor.game)
        phone.game.save.writeBytes(ByteArray(131072) { -1 })   // a first boot's empty cartridge
        assertEquals(CloudSync.Outcome.Downloaded, phone.sync.sync(phone.game))
        assertArrayEquals(save(1), phone.bytes())
        val fresh = Device("tablet")
        fresh.game.save.writeBytes(ByteArray(131072) { -1 })
        val other = LocalGame("e".repeat(40), "Other", "gba", fresh.game.save)
        assertEquals(CloudSync.Outcome.Nothing, fresh.sync.sync(other))
        assertTrue(cloud.games["e".repeat(40)]?.head == null)
    }

    @Test
    fun aNewDevicesDifferentSaveIsAskedAbout() {
        val thor = Device("thor")
        thor.play(1); thor.sync.sync(thor.game)
        val phone = Device("phone")
        phone.play(4)
        val c = phone.sync.sync(phone.game)
        assertTrue(c is CloudSync.Outcome.Conflict && c.first)
        val same = Device("tablet")
        same.play(1)
        assertEquals(CloudSync.Outcome.InStep, same.sync.sync(same.game))
    }

    @Test
    fun anOldStateLoadedAsksBeforeGoingUp() {
        val thor = Device("thor")
        thor.play(1); thor.sync.sync(thor.game)
        thor.play(2); thor.sync.sync(thor.game)
        // An old state's save written back: the bytes of rev 1, older than the head.
        thor.play(1)
        assertTrue(thor.sync.sync(thor.game) is CloudSync.Outcome.Rollback)
        assertEquals(2, cloud.games[key]!!.head!!.rev)
        assertEquals(CloudSync.Outcome.Uploaded, thor.sync.keepLocal(thor.game))
        assertEquals(3, cloud.games[key]!!.head!!.rev)
    }

    @Test
    fun aGameThatsOpenIsNeverWrittenOver() {
        val thor = Device("thor")
        val phone = Device("phone")
        thor.play(1); thor.sync.sync(thor.game); phone.sync.sync(phone.game)
        thor.play(2); thor.sync.sync(thor.game)
        assertTrue(phone.sync.afterPlay(phone.game) is CloudSync.Outcome.Waiting)
        assertArrayEquals(save(1), phone.bytes())
    }

    @Test
    fun restoreMakesAnOldVersionTheNewest() {
        val thor = Device("thor")
        thor.play(1); thor.sync.sync(thor.game)
        thor.play(2); thor.sync.sync(thor.game)
        val first = thor.api.versions(key).last()
        assertEquals(CloudSync.Outcome.Downloaded, thor.sync.restore(thor.game, first))
        assertArrayEquals(save(1), thor.bytes())
        assertEquals(VersionKind.RESTORED, cloud.games[key]!!.head!!.kind)
        assertEquals(3, cloud.games[key]!!.head!!.rev)
        assertEquals(CloudSync.Outcome.InStep, thor.sync.sync(thor.game))
    }

    @Test
    fun theCloudKeepsTheChosenNumberOfVersionsAndPinnedOnes() {
        val thor = Device("thor")
        cloud.keep = 3
        thor.play(1); thor.sync.sync(thor.game)
        thor.api.setPinned(key, thor.api.versions(key).single(), true)
        for (b in 2..7) { thor.play(b); thor.sync.sync(thor.game) }
        val v = cloud.games[key]!!.versions
        assertEquals(4, v.size)
        assertTrue(v.any { it.pinned && it.sha1 == SaveFacts.sha1Of(save(1)) })
    }

    @Test
    fun aRemovedDeviceOrAPausedCloudOnlyFails() {
        val thor = Device("thor")
        thor.play(1)
        cloud.enabled = false
        val r = thor.sync.sync(thor.game)
        assertTrue(r is CloudSync.Outcome.Failed && r.error.reason == CloudException.Reason.PAUSED)
        cloud.enabled = true
        cloud.devices[thor.api.deviceId] = cloud.devices[thor.api.deviceId]!!.copy(revoked = true)
        val r2 = thor.sync.sync(thor.game)
        assertTrue(r2 is CloudSync.Outcome.Failed && r2.error.reason == CloudException.Reason.REVOKED)
        assertArrayEquals(save(1), thor.bytes())
    }

    @Test
    fun aDeclinedBackupWritesNothing() {
        val thor = Device("thor")
        thor.play(1); thor.sync.sync(thor.game)
        val phoneApi = cloud.device("phone")
        val dir = tmp.newFolder("nobackup")
        val game = LocalGame(key, "Game", "gba", File(dir, "Game.sav").apply { writeBytes(save(1)) })
        val s = CloudSync(phoneApi, SyncState(File(dir, "s.json")), object : SaveHooks { override fun backup(save: File) = false })
        s.sync(game)
        thor.play(2); thor.sync.sync(thor.game)
        assertTrue(s.sync(game) is CloudSync.Outcome.Failed)
        assertArrayEquals(save(1), game.save.readBytes())
    }

    @Test
    fun aNewVersionIsOfferedTheOldOnesSave() {
        val thor = Device("thor")
        val old = LocalGame("1".repeat(40), "Pokemon Unbound (v2.0)", "gba", File(thor.dir, "Unbound 2.0.sav").apply { writeBytes(save(5)) })
        thor.sync.sync(old)
        val phone = Device("phone")
        val new = LocalGame("2".repeat(40), "Pokemon Unbound (v2.1.1.1)", "gba", File(phone.dir, "Unbound.sav"))
        val offer = phone.sync.syncOrSuggest(new, gameOpen = false)
        assertTrue(offer is CloudSync.Outcome.Suggest)
        // USE IT: the old version's save becomes the new one's, in the cloud and here.
        assertEquals(CloudSync.Outcome.Downloaded, phone.sync.copyInto(new, old.gameKey, null, (offer as CloudSync.Outcome.Suggest).from))
        assertArrayEquals(save(5), new.save.readBytes())
        assertEquals(SaveFacts.sha1Of(save(5)), cloud.games[new.gameKey]!!.head!!.sha1)
        // A game with a save of its own is never offered another's; nor while the game is open.
        assertTrue(phone.sync.syncOrSuggest(new, gameOpen = false) !is CloudSync.Outcome.Suggest)
        val other = LocalGame("3".repeat(40), "Pokemon Unbound (v2.2)", "gba", File(phone.dir, "Other.sav"))
        assertTrue(phone.sync.syncOrSuggest(other, gameOpen = true) !is CloudSync.Outcome.Suggest)
        val gb = LocalGame("4".repeat(40), "Pokemon Unbound", "gb", File(phone.dir, "Gb.sav"))
        assertEquals(CloudSync.Outcome.Nothing, phone.sync.syncOrSuggest(gb, gameOpen = false))
    }

    @Test
    fun theFirstSyncSummaryChangesNothing() {
        val thor = Device("thor")
        thor.play(1); thor.sync.sync(thor.game)
        val phone = Device("phone")
        phone.play(2)
        assertEquals(SyncPlanner.Action.FIRST_CONFLICT, phone.sync.preview(phone.game, phone.api.head(key)))
        assertArrayEquals(save(2), phone.bytes())
        assertEquals(1, cloud.games[key]!!.head!!.rev)
        assertTrue(phone.sync.state[key].base == null)
    }

    private fun conflicted(): Pair<Device, Device> {
        val thor = Device("thor")
        val phone = Device("phone")
        thor.play(1); thor.sync.sync(thor.game); phone.sync.sync(phone.game)
        phone.api.online = false; phone.play(2); phone.sync.sync(phone.game)
        thor.play(3); thor.sync.sync(thor.game)
        phone.api.online = true
        assertTrue(phone.sync.sync(phone.game) is CloudSync.Outcome.Conflict)
        return thor to phone
    }
}
