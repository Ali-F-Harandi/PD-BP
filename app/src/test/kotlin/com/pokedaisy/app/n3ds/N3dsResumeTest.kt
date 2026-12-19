package com.pokedaisy.app.n3ds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class N3dsResumeTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun saveFolder(main: ByteArray): File = tmp.newFolder().also { File(it, "main").writeBytes(main) }

    @Test
    fun loadsOnlyOverTheSaveItWasTakenOver() {
        val save = saveFolder(ByteArray(0x1000) { it.toByte() })
        val state = File(tmp.newFolder(), "resume.ss").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        N3dsResume.note(state, save, "AZAHAR")
        assertEquals(N3dsResume.Verdict.LOAD, N3dsResume.check(state, save, "AZAHAR"))
        // The other 3DS core can't take it: it waits (not set aside).
        assertEquals(N3dsResume.Verdict.OTHER_CORE, N3dsResume.check(state, save, "AZAHAR_RF"))
        // The player saved in the game (or a save was loaded): the state would bring the older save back.
        File(save, "main").writeBytes(ByteArray(0x1000) { (it + 1).toByte() })
        assertEquals(N3dsResume.Verdict.SAVE_CHANGED, N3dsResume.check(state, save, "AZAHAR"))
        N3dsResume.setAside(state)
        assertFalse(state.exists())
        assertTrue(File(state.path + ".replaced").isFile)
        assertEquals(N3dsResume.Verdict.NONE, N3dsResume.check(state, save, "AZAHAR"))
    }

    @Test
    fun aSaveMadeWhileTheStateWasTakenDropsIt() {
        val save = saveFolder(byteArrayOf(1))
        val before = N3dsResume.digest(save)
        val state = File(tmp.newFolder(), "resume.ss").apply { writeBytes(byteArrayOf(1)) }
        assertTrue(N3dsResume.note(state, save, "AZAHAR", before))
        assertEquals(N3dsResume.Verdict.LOAD, N3dsResume.check(state, save, "AZAHAR"))
        File(save, "main").writeBytes(byteArrayOf(2))
        assertFalse(N3dsResume.note(state, save, "AZAHAR", before))
        assertEquals(N3dsResume.Verdict.NONE, N3dsResume.check(state, save, "AZAHAR"))
    }

    @Test
    fun aStateWithoutItsDigestIsNeverLoaded() {
        val save = saveFolder(byteArrayOf(7))
        val state = File(tmp.newFolder(), "resume.ss").apply { writeBytes(byteArrayOf(1)) }
        assertEquals(N3dsResume.Verdict.SAVE_CHANGED, N3dsResume.check(state, save, "AZAHAR"))
    }

    @Test
    fun theDigestCoversEveryFileAndItsName() {
        val a = saveFolder(byteArrayOf(1, 2))
        val b = saveFolder(byteArrayOf(1, 2))
        assertEquals(N3dsResume.digest(a), N3dsResume.digest(b))
        File(b, "extra").writeBytes(byteArrayOf(0))
        assertNotEquals(N3dsResume.digest(a), N3dsResume.digest(b))
        assertEquals("none", N3dsResume.digest(tmp.newFolder()))
        assertEquals("none", N3dsResume.digest(File(tmp.root, "missing")))
    }

    @Test
    fun dropTakesEverythingBesideIt() {
        val save = saveFolder(byteArrayOf(1))
        val state = File(tmp.newFolder(), "resume.ss").apply { writeBytes(byteArrayOf(1)) }
        N3dsResume.note(state, save, "AZAHAR")
        N3dsResume.drop(state)
        assertFalse(state.exists() || N3dsResume.digestFile(state).exists() || N3dsResume.coreFile(state).exists())
    }
}
