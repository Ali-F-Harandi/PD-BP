package com.pokedaisy.app

import com.pokedaisy.app.companion.data.save.VaultBook
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VaultStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    /** The Vault stays where it was made: looked for in the wrong folder it would seem empty. */
    @Test
    fun itStaysWhereItWasMade() {
        val app = File("/app"); val inSaves = File("/card/saves/pokedaisy-vault"); val inApp = File("/app/vault")
        fun choose(known: String?, saves: String?, vararg there: File) = VaultStore.choose(known, saves, app) { it in there }
        assertEquals(inSaves, choose(null, "/card/saves"))
        assertEquals(inApp, choose(null, null))
        assertEquals(inApp, choose(null, ""))
        assertEquals(inApp, choose("/app/vault", "/card/saves", inSaves))
        // After a reinstall, or a saves folder picked since: where there is one already.
        assertEquals(inSaves, choose(null, "/card/saves", inSaves))
        assertEquals(inApp, choose(null, "/card/saves", inApp))
    }

    @Test
    fun itsFileIsWrittenAndCopied() {
        val files = VaultStore.files(tmp.newFolder("vault"))
        val open = files.open(known = false) as VaultFiles.Opened.Ready
        val edits = SaveEditFiles(backup = { files.backup() }, writeSynced = SaveFileEdits::sync, publish = { a, b -> File(a.toString()).renameTo(File(b.toString())) })
        val book = VaultBook().apply { setBox(0, "TEAM", 2) }
        assertTrue(edits.write(SaveEditFiles.Edit(files.file, open.bytes, book.encode())) is SaveEditFiles.Result.Written)
        assertEquals("TEAM", (files.open(known = true) as VaultFiles.Opened.Ready).book.boxes[0].name)
        assertArrayEquals(book.encode(), File(files.backups().first().toString()).readBytes())
    }
}
