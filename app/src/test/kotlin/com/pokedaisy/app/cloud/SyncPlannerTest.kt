package com.pokedaisy.app.cloud

import com.pokedaisy.app.cloud.SyncPlanner.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPlannerTest {
    private fun facts(sha: String, blank: Boolean = false, unreadable: Boolean = false, summary: SaveSummary? = null) =
        SaveFacts(sha, 131072, blank, unreadable, summary)

    private fun head(rev: Int, sha: String, summary: SaveSummary? = null) =
        CloudHead("k".repeat(40), rev, "v$rev", VersionKind.SAVE, sha, 131072, "gba", "Game", "other", "Phone", 0, "t", summary)

    @Test
    fun theTable() {
        val base = Baseline(3, "A")
        assertEquals(Action.NOTHING, SyncPlanner.plan(facts("A"), base, head(3, "A")))
        assertEquals(Action.UPLOAD, SyncPlanner.plan(facts("B"), base, head(3, "A")))
        assertEquals(Action.DOWNLOAD, SyncPlanner.plan(facts("A"), base, head(4, "C")))
        assertEquals(Action.CONFLICT, SyncPlanner.plan(facts("B"), base, head(4, "C")))
        assertEquals(Action.ADOPT, SyncPlanner.plan(facts("C"), base, head(4, "C")))
        assertEquals(Action.UPLOAD, SyncPlanner.plan(facts("B"), null, null))
        assertEquals(Action.ADOPT, SyncPlanner.plan(facts("C"), null, head(4, "C")))
        assertEquals(Action.FIRST_CONFLICT, SyncPlanner.plan(facts("B"), null, head(4, "C")))
    }

    @Test
    fun theOfflineDevice() {
        // Played offline from rev 3 while another device took the cloud to rev 5: never an upload, a conflict.
        assertEquals(Action.CONFLICT, SyncPlanner.plan(facts("offline"), Baseline(3, "A"), head(5, "E")))
        // The same device back online without having played: just behind.
        assertEquals(Action.DOWNLOAD, SyncPlanner.plan(facts("A"), Baseline(3, "A"), head(5, "E")))
    }

    @Test
    fun blankAndMissingSavesAreNeverProgress() {
        assertEquals(Action.DOWNLOAD, SyncPlanner.plan(facts("FF", blank = true), Baseline(3, "A"), head(3, "A")))
        assertEquals(Action.DOWNLOAD, SyncPlanner.plan(null, Baseline(3, "A"), head(3, "A")))
        assertEquals(Action.DOWNLOAD, SyncPlanner.plan(facts("FF", blank = true), null, head(1, "A")))
        assertEquals(Action.EMPTY, SyncPlanner.plan(facts("FF", blank = true), null, null))
        assertEquals(Action.EMPTY, SyncPlanner.plan(null, null, null))
    }

    @Test
    fun aCorruptedSaveIsNeverUploaded() {
        assertEquals(Action.UNREADABLE, SyncPlanner.plan(facts("X", unreadable = true), null, null))
        assertEquals(Action.DOWNLOAD, SyncPlanner.plan(facts("X", unreadable = true), Baseline(3, "A"), head(3, "A")))
        assertEquals(Action.DOWNLOAD, SyncPlanner.plan(facts("X", unreadable = true), null, head(3, "A")))
    }

    @Test
    fun noDownloadWhileTheGameIsOpen() {
        assertEquals(Action.WAIT, SyncPlanner.plan(facts("A"), Baseline(3, "A"), head(4, "C"), gameOpen = true))
        assertEquals(Action.WAIT, SyncPlanner.plan(null, null, head(4, "C"), gameOpen = true))
        assertEquals(Action.UPLOAD, SyncPlanner.plan(facts("B"), Baseline(3, "A"), head(3, "A"), gameOpen = true))
    }

    @Test
    fun anOlderSaveAsksFirst() {
        val trainer = SaveSummary("RED", 777, 600, 4, saveCounter = 40)
        val cloud = head(3, "A", trainer)
        // An old state loaded wrote its old save back: same trainer, a lower save counter.
        assertEquals(Action.ASK_ROLLBACK, SyncPlanner.plan(facts("B", summary = trainer.copy(saveCounter = 31)), Baseline(3, "A"), cloud))
        assertEquals(Action.UPLOAD, SyncPlanner.plan(facts("B", summary = trainer.copy(saveCounter = 41)), Baseline(3, "A"), cloud))
        // A new game (another trainer) isn't "older".
        assertEquals(Action.UPLOAD, SyncPlanner.plan(facts("B", summary = trainer.copy(trainerId = 1, saveCounter = 2)), Baseline(3, "A"), cloud))
        // The bytes of an older cloud version.
        assertEquals(Action.ASK_ROLLBACK, SyncPlanner.plan(facts("OLD"), Baseline(3, "A"), head(3, "A"), olderSha1s = setOf("OLD")))
    }

    @Test
    fun furtherSide() {
        val a = SaveSummary("RED", 1, playMinutes = 100, saveCounter = 9)
        assertEquals(SyncPlanner.Side.LOCAL, SyncPlanner.furtherSide(a, a.copy(playMinutes = 90)))
        assertEquals(SyncPlanner.Side.CLOUD, SyncPlanner.furtherSide(a, a.copy(playMinutes = 101)))
        assertEquals(SyncPlanner.Side.CLOUD, SyncPlanner.furtherSide(a, a.copy(saveCounter = 10)))
        assertNull(SyncPlanner.furtherSide(a, a.copy(trainerId = 2, saveCounter = 10)))
        assertNull(SyncPlanner.furtherSide(null, a))
    }

    @Test
    fun theClockFooterIsNotTheSave() {
        val data = ByteArray(131072) { (it % 7).toByte() }
        val one = data + ByteArray(16) { 1 }
        val two = data + ByteArray(16) { 2 }
        assertEquals(SaveFacts.sha1Of(one), SaveFacts.sha1Of(two))
        assertEquals(SaveFacts.sha1Of(data), SaveFacts.sha1Of(one))
        assertTrue(SaveFacts.isBlank(ByteArray(131072) { -1 } + ByteArray(16) { 5 }))
        assertTrue(SaveFacts.isBlank(ByteArray(32768)))
        assertFalse(SaveFacts.isBlank(data))
    }

    @Test
    fun theSameGameAcrossVersions() {
        val f = SyncPlanner::titleFamily
        assertEquals(f("Pokémon Unbound (v2.1.1.1)"), f("Pokemon Unbound v2.0"))
        assertEquals(f("Pokemon Orange Islands (Beta 5.7)"), f("Pokemon Orange Islands"))
        assertEquals(f("Pokemon Emerald Rogue 2.2.1"), f("Pokémon Emerald Rogue"))
        assertEquals(f("Pokemon FireRed (USA, Europe) (Rev 1)"), f("Pokemon FireRed"))
        assertTrue(f("Pokemon Crystal") != f("Pokemon Crystal Clear"))
        assertTrue(f("Pokemon FireRed") != f("Pokemon LeafGreen"))
        assertEquals("", f("(v1.0)"))
    }
}
