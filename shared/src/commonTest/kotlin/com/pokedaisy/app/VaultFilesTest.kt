package com.pokedaisy.app

import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.CloudTradeSave
import com.pokedaisy.app.companion.data.save.Gen3Gender
import com.pokedaisy.app.companion.data.save.SaveEditRefused
import com.pokedaisy.app.companion.data.save.VaultBook
import com.pokedaisy.app.companion.data.save.VaultCard
import com.pokedaisy.app.companion.data.save.VaultMon
import com.pokedaisy.app.companion.data.save.VaultSource
import com.pokedaisy.app.companion.data.writeBytes
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import okio.Buffer
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.IOException
import okio.Path
import okio.SYSTEM
import okio.Sink

/**
 * The vault's file, its copies, and the promise the whole thing rests on: wherever a write stops, every Pokémon is still
 * somewhere. The saves here are stand-ins, a line of names each, so a lost or doubled one shows.
 */
class VaultFilesTest {
    private val fs = FileSystem.SYSTEM
    private val today = LocalDate(2026, 12, 20)

    private fun source(home: String, family: String = "FRLG") =
        VaultSource(home, "$home's title", "BPRE", 2, CloudTradeSave.Facts(family, national = true, linkRs = false, english = true, maxItem = 376), "84ee4776")

    /** An invented Pokémon: [name] is who it is, its record made from it. */
    private fun mon(name: String, home: String = "red", family: String = "FRLG", size: Int = 80) = VaultMon(
        ByteArray(size) { (name.hashCode() + it * 31).toByte() }, source(home, family),
        VaultCard(name.hashCode().toLong() and 0xFFFFFFFFL, 12345, 54321, "DAISY", 1, 0, "EMBERPUP", name, 36, Gen3Gender.FEMALE, 7, true, false, listOf("SPARK", "NAP\tTIME")),
    )
    private fun VaultBook.names() = all.map { it.second.card.nickname }
    private fun parse(bytes: ByteArray) = assertIs<VaultBook.Parsed.Ok>(VaultBook.parse(bytes)).book

    // ---- The file ----

    @Test fun theFileReadsBackWhole() {
        val book = VaultBook()
        book.put(mon("A"), today)
        val b = book.put(mon("B\\n\n日本", home = "black", family = "BW", size = 136), today, BoxSlot(3, 29))
        book.setBox(3, "  SHINY\tONES  ", 5)
        book.put(mon("C"), today)
        book.takeOut(BoxSlot(0, 1), source("emerald", "E"), LocalDate(2027, 1, 2))
        val bytes = book.encode()
        val again = parse(bytes)
        assertContentEquals(bytes, again.encode())
        assertEquals(listOf("A", "B\\n\n日本"), again.names())
        assertEquals(book.mon(b)!!.card, again.mon(b)!!.card)
        assertEquals(book.mon(b)!!.source, again.mon(b)!!.source)
        assertContentEquals(book.mon(b)!!.record, again.mon(b)!!.record)
        assertEquals(VaultBook.Box("SHINY\tONES", 5), again.boxes[3])
        val gone = again.out.single()
        assertEquals(listOf("C", "emerald", "emerald's title", "2027-01-02"), listOf(gone.card.nickname, gone.toHome, gone.toTitle, gone.on.toString()))
    }

    @Test fun anyDamageShows() {
        val bytes = VaultBook().apply { repeat(40) { put(mon("M$it"), today) } }.encode()
        for (i in bytes.indices step 97) {
            val bad = bytes.copyOf().also { it[i] = (it[i] + 1).toByte() }
            assertFalse(VaultBook.parse(bad) is VaultBook.Parsed.Ok, "byte $i")
        }
        for (cut in listOf(0, 1, 20, 90, bytes.size / 2, bytes.size - 1)) {
            assertEquals(VaultBook.Parsed.Damaged, VaultBook.parse(bytes.copyOf(cut)))
        }
        val newer = bytes.decodeToString().replaceFirst("pokedaisy-vault\t1", "pokedaisy-vault\t${VaultBook.VERSION + 1}").encodeToByteArray()
        assertEquals(VaultBook.Parsed.Newer, VaultBook.parse(newer))
    }

    @Test fun boxesGrowUntilTheVaultIsFull() {
        val book = VaultBook()
        assertEquals(VaultBook.FIRST_BOXES, book.boxes.size)
        repeat(VaultBook.MAX_BOXES * VaultBook.BOX_SIZE) { book.put(mon("M$it"), today) }
        assertEquals(VaultBook.MAX_BOXES, book.boxes.size)
        assertFailsWith<SaveEditRefused> { book.put(mon("one more"), today) }
        // Full, with everything that ever left as well: still inside the journal's limit.
        repeat(VaultBook.MAX_OUT + 10) { book.takeOut(BoxSlot(0, 0), source("emerald", "E"), today); book.put(mon("N$it"), today) }
        assertEquals(VaultBook.MAX_OUT, book.out.size)
        val bytes = book.encode()
        assertTrue(bytes.size < VaultBook.MAX_BYTES / 2, "${bytes.size}")
        assertContentEquals(bytes, parse(bytes).encode())
    }

    @Test fun movingSwapsAndLettingGoIsKept() {
        val book = VaultBook()
        val a = book.put(mon("A"), today); val b = book.put(mon("B"), today)
        book.move(a, b)
        assertEquals(listOf("B", "A"), book.names())
        book.move(a, BoxSlot(19, 0))   // the last box in use: another one after it
        assertEquals(21, book.boxes.size)
        assertEquals(listOf("A", "B"), book.names())
        book.release(b, today)
        assertTrue(book.out.single().released)
        book.putBack(book.out.single(), today, a)
        assertEquals(listOf("A", "B"), book.names())
        assertTrue(book.out.isEmpty())
        assertFailsWith<SaveEditRefused> { book.put(mon("C"), today, a) }
    }

    @Test fun whatTheSaveDidSinceCounts() {
        val book = VaultBook()
        val at = book.put(mon("A"), today)
        assertFalse(book.mon(at)!!.from.linkRs)
        val now = source("red").let { it.copy(facts = it.facts.copy(linkRs = true), rom = "") }
        assertTrue(book.saw(now))
        assertTrue(book.mon(at)!!.from.linkRs)
        assertEquals("84ee4776", book.mon(at)!!.source.rom)
        assertFalse(book.saw(now))
        assertFalse(book.saw(source("never stored")))
    }

    @Test fun importAddsWhatIsMissing() {
        val old = VaultBook()
        old.setBox(0, "FIRST", 3)
        for (n in listOf("A", "B", "C", "TWIN", "TWIN")) old.put(mon(n), today)
        val book = parse(old.encode())
        book.takeOut(BoxSlot(0, 1), source("emerald", "E"), today)   // B left since
        book.release(BoxSlot(0, 4), today)                          // one TWIN too
        book.put(mon("D"), today, BoxSlot(0, 1))
        assertEquals(0, book.merge(parse(old.encode())))
        assertEquals(listOf("A", "D", "C", "TWIN"), book.names())
        // Into a new vault: all of it, as it was.
        val fresh = VaultBook()
        assertEquals(5, fresh.merge(old))
        assertContentEquals(old.encode(), fresh.encode())
        // Into one with its own: theirs after ours, nothing replaced.
        val mine = VaultBook().apply { setBox(0, "MINE", 1); put(mon("Z", home = "blue"), today) }
        assertEquals(5, mine.merge(old))
        assertEquals("MINE", mine.boxes[0].name)
        assertEquals(setOf("Z", "A", "B", "C", "TWIN"), mine.names().toSet())
        assertEquals(6, mine.size)
        assertEquals(0, mine.merge(old))
    }

    // ---- The folder ----

    @Test fun openingMakesOneOnceAndNeverOverOneThatIsGone() = inTemp { dir ->
        val files = VaultFiles(dir / "vault", Path::writeBytes)
        assertFalse(files.exists)
        assertEquals(0, assertIs<VaultFiles.Opened.Ready>(files.open(known = false)).book.size)
        assertTrue(files.exists)
        assertIs<VaultFiles.Opened.Ready>(files.open(known = true))
        // The card is out, or the folder was emptied: not an empty vault.
        fs.deleteRecursively(dir / "vault")
        assertEquals(VaultFiles.Opened.Missing, files.open(known = true))
        fs.createDirectories(dir / "vault")
        assertEquals(VaultFiles.Opened.Missing, files.open(known = true))
        assertFalse(files.exists)
        assertIs<VaultFiles.Opened.Ready>(files.startOver())
    }

    @Test fun aDamagedFileIsKeptAndTheNewestCopyOpens() = inTemp { dir ->
        val files = VaultFiles(dir, Path::writeBytes)
        var open = assertIs<VaultFiles.Opened.Ready>(files.open(known = false))
        for (n in listOf("A", "B", "C")) {
            val book = parse(open.bytes).apply { put(mon(n), today) }
            assertIs<SaveEditFiles.Result.Written>(files.commit(edits(dir, files), open, book, emptyList()))
            open = assertIs<VaultFiles.Opened.Ready>(files.open(known = true))
        }
        val bad = open.bytes.copyOf(open.bytes.size - 10)
        files.file.writeBytes(bad)
        val restored = assertIs<VaultFiles.Opened.Ready>(files.open(known = true))
        assertTrue(restored.restored)
        // Even the last change: its copy was made after the write.
        assertEquals(listOf("A", "B", "C"), restored.book.names())
        assertContentEquals(bad, fs.list(dir).single { it.name.startsWith("pokedaisy.vault.damaged-") }.readBytes())
        // The newest copy damaged too: the one before it.
        files.file.writeBytes(bad)
        files.backups().first().writeBytes(bad)
        assertEquals(listOf("A", "B"), assertIs<VaultFiles.Opened.Ready>(files.open(known = true)).book.names())
        // Nothing reads: left alone until the player says so.
        files.file.writeBytes(bad)
        files.backups().forEach { it.writeBytes(bad) }
        assertEquals(VaultFiles.Opened.Damaged, files.open(known = true))
        assertContentEquals(bad, files.file.readBytes())
        assertEquals(0, assertIs<VaultFiles.Opened.Ready>(files.startOver()).book.size)
    }

    @Test fun movedToAnotherFolderNoneIsLeftBehind() = inTemp { dir ->
        val files = VaultFiles(dir / "here", Path::writeBytes)
        val opened = assertIs<VaultFiles.Opened.Ready>(files.open(known = false))
        val book = opened.book
        book.put(mon("A"), today)
        files.file.writeBytes(book.encode())
        assertIs<VaultFiles.Opened.Ready>(files.open(known = true))   // its copy is made
        val there = VaultFiles(dir / "card" / "pokedaisy-vault", Path::writeBytes)
        assertTrue(files.moveTo(there))
        assertEquals(listOf("A"), assertIs<VaultFiles.Opened.Ready>(there.open(known = true)).book.names())
        assertEquals(1, there.backups().size)
        // The old folder has no vault any more, only what it held under another name.
        assertFalse(files.exists)
        assertEquals(2, fs.list(dir / "here").size)
        assertTrue(fs.list(dir / "here").all { ".moved-" in it.name })
        // Never over one that's there, and never one that doesn't read.
        val another = VaultFiles(dir / "another", Path::writeBytes)
        assertIs<VaultFiles.Opened.Ready>(another.open(known = false))
        val bytes = there.file.readBytes()
        assertFalse(another.moveTo(there))
        assertTrue(another.exists)
        assertContentEquals(bytes, there.file.readBytes())
        another.file.writeBytes("junk".encodeToByteArray())
        assertFalse(another.moveTo(VaultFiles(dir / "third", Path::writeBytes)))
        assertFalse(VaultFiles(dir / "third", Path::writeBytes).exists)
    }

    @Test fun aNewerAppsVaultIsLeftAlone() = inTemp { dir ->
        val files = VaultFiles(dir, Path::writeBytes)
        val newer = assertIs<VaultFiles.Opened.Ready>(files.open(known = false)).bytes.decodeToString()
            .replaceFirst("pokedaisy-vault\t1", "pokedaisy-vault\t${VaultBook.VERSION + 1}").encodeToByteArray()
        files.file.writeBytes(newer)
        assertEquals(VaultFiles.Opened.Newer, files.open(known = true))
        assertContentEquals(newer, files.file.readBytes())
    }

    @Test fun twentyCopiesAreKept() = inTemp { dir ->
        val files = VaultFiles(dir, Path::writeBytes)
        var open = assertIs<VaultFiles.Opened.Ready>(files.open(known = false))
        repeat(30) {
            val book = parse(open.bytes).apply { put(mon("M$it"), today) }
            assertIs<SaveEditFiles.Result.Written>(files.commit(edits(dir, files), open, book, emptyList()))
            open = assertIs<VaultFiles.Opened.Ready>(files.open(known = true))
        }
        assertEquals(VaultFiles.KEEP, files.backups().size)
        assertEquals((30 downTo 11).toList(), files.backups().map { parse(it.readBytes()).size })
        assertContentEquals(files.file.readBytes(), files.backups().first().readBytes())
    }

    // ---- Stopped anywhere ----

    /** The disk of an app that dies: every change is counted, the one at [dieAt] is half done, and nothing after it happens. */
    private inner class DyingDisk(var dieAt: Int) : ForwardingFileSystem(FileSystem.SYSTEM) {
        var steps = 0
        /** True once for the step it dies in. */
        private fun step(): Boolean {
            val n = steps++
            if (n > dieAt) throw IOException("The app is gone")
            return n == dieAt
        }
        fun sync(path: Path, bytes: ByteArray) {
            if (step()) { path.writeBytes(bytes.copyOf(bytes.size / 2)); throw IOException("Died writing $path") }
            path.writeBytes(bytes)
        }
        override fun atomicMove(source: Path, target: Path) {
            if (step()) throw IOException("Died moving $source")
            super.atomicMove(source, target)
        }
        override fun delete(path: Path, mustExist: Boolean) {
            if (step()) throw IOException("Died deleting $path")
            super.delete(path, mustExist)
        }
        override fun createDirectory(dir: Path, mustCreate: Boolean) {
            if (step()) throw IOException("Died making $dir")
            super.createDirectory(dir, mustCreate)
        }
        override fun sink(file: Path, mustCreate: Boolean): Sink {
            if (step()) throw IOException("Died opening $file")
            return super.sink(file, mustCreate)
        }
    }

    private fun edits(dir: Path, vault: VaultFiles, disk: DyingDisk? = null): ClosedSaveEdits {
        val sync: (Path, ByteArray) -> Unit = if (disk != null) disk::sync else Path::writeBytes
        val on = disk ?: fs
        return ClosedSaveEdits(
            files = SaveEditFiles(
                backup = { path ->
                    if (path.name == VaultFiles.NAME) vault.backup()
                    else (dir / "${path.name}.bak").also { sync(it, path.readBytes()) }
                },
                writeSynced = sync, publish = on::atomicMove, fs = on,
            ),
            journal = SaveTradeJournal(dir / "pending", sync, on),
            accept = { it.isVault || it.edit.path.name.endsWith(".sav") },
            states = { StateFiles(dir / "states" / it) },
        )
    }

    private fun save(vararg names: String) = names.joinToString(",", "save:").encodeToByteArray()
    private fun Path.mons() = readBytes().decodeToString().removePrefix("save:").split(',').filter { it.isNotEmpty() }

    /**
     * Two saves and the vault in one SAVE: RED's A and B go in, C comes out to BLUE, and D goes from RED straight on to
     * BLUE. Stopped at every single step of it, then opened again: all of it or none, nobody missing, nobody twice.
     */
    @Test fun stoppedAnywhereNobodyIsLost() {
        var finished = false
        var n = 0
        var kept = 0; var undone = 0
        while (!finished) {
            inTemp { dir ->
                val red = dir / "red.sav"; val blue = dir / "blue.sav"
                red.writeBytes(save("A", "B", "D", "E")); blue.writeBytes(save("F"))
                val healthy = VaultFiles(dir / "vault", Path::writeBytes)
                val start = assertIs<VaultFiles.Opened.Ready>(healthy.open(known = false))
                val first = parse(start.bytes).apply { put(mon("C"), today); put(mon("G"), today) }
                assertIs<SaveEditFiles.Result.Written>(healthy.commit(edits(dir, healthy), start, first, emptyList()))
                val open = assertIs<VaultFiles.Opened.Ready>(healthy.open(known = true))

                val book = parse(open.bytes)
                book.put(mon("A"), today); book.put(mon("B"), today)
                book.takeOut(BoxSlot(0, 0), source("blue"), today)
                book.takeOut(book.put(mon("D"), today), source("blue"), today)
                val sides = listOf(
                    SaveTradeJournal.Side(SaveEditFiles.Edit(red, red.readBytes(), save("E")), "red"),
                    SaveTradeJournal.Side(SaveEditFiles.Edit(blue, blue.readBytes(), save("F", "C", "D")), "blue"),
                )
                val disk = DyingDisk(n)
                val dying = VaultFiles(dir / "vault", disk::sync, disk)
                val result = runCatching { dying.commit(edits(dir, dying, disk), open, book, sides) }.getOrNull()
                finished = disk.steps <= n
                if (finished) assertIs<SaveEditFiles.Result.Written>(result)

                // Before anything is put right, and even if the journal never is: each one is in a save or in the vault's file.
                fun anywhere(): Set<String> {
                    val vault = parse(healthy.file.readBytes())
                    return (red.mons() + blue.mons() + vault.names() + vault.out.map { it.card.nickname }).toSet()
                }
                assertEquals(setOf("A", "B", "C", "D", "E", "F", "G"), anywhere(), "died at $n")

                // The app starts again.
                assertTrue(edits(dir, healthy).recover(), "recovering from $n")
                val after = assertIs<VaultFiles.Opened.Ready>(healthy.open(known = true))
                assertFalse(after.restored)
                assertFalse(fs.exists(dir / "pending"))
                val all = (red.mons() + blue.mons() + after.book.names()).sorted()
                assertEquals(listOf("A", "B", "C", "D", "E", "F", "G"), all, "died at $n")
                if (red.mons() == listOf("E")) {
                    kept++
                    assertEquals(listOf("F", "C", "D"), blue.mons())
                    assertEquals(listOf("D", "C"), after.book.out.map { it.card.nickname })
                    assertTrue(fs.exists(dir / "states" / "red" / "boot_fresh"))
                } else {
                    undone++
                    assertEquals(listOf("A", "B", "D", "E"), red.mons())
                    assertContentEquals(open.bytes, after.bytes)
                }
            }
            n++
            check(n < 500)
        }
        println("$n steps: $undone undone, $kept kept")
        assertTrue(undone > 5 && kept > 1)
    }

    /** Stopped while putting the first stop right, at every step of that too. */
    @Test fun stoppedAgainWhilePuttingItRight() = inTemp { root ->
        for (n in 0 until 60) for (m in 0 until 12) {
            val dir = root / "$n-$m"
            fs.createDirectories(dir)
            val red = dir / "red.sav"
            red.writeBytes(save("A", "B"))
            val healthy = VaultFiles(dir / "vault", Path::writeBytes)
            val open = assertIs<VaultFiles.Opened.Ready>(healthy.open(known = false))
            val book = parse(open.bytes).apply { put(mon("A"), today) }
            val disk = DyingDisk(n)
            val dying = VaultFiles(dir / "vault", disk::sync, disk)
            runCatching {
                dying.commit(edits(dir, dying, disk), open, book, listOf(SaveTradeJournal.Side(SaveEditFiles.Edit(red, red.readBytes(), save("B")), "red")))
            }
            val second = DyingDisk(m)
            runCatching { edits(dir, VaultFiles(dir / "vault", second::sync, second), second).recover() }
            assertTrue(edits(dir, healthy).recover())
            val after = assertIs<VaultFiles.Opened.Ready>(healthy.open(known = true))
            assertEquals(listOf("A", "B"), (red.mons() + after.book.names()).sorted(), "died at $n, then at $m")
            fs.deleteRecursively(dir)
        }
    }

    /**
     * Stopped at every step, and then the player goes on with RED or BLUE in another emulator before the app is opened again.
     * That save is left as they have it, and everyone is in a save, in the vault or in what left it.
     */
    @Test fun playedElsewhereBeforeItIsPutRight() = inTemp { root ->
        for (played in listOf("red.sav", "blue.sav")) {
            var n = 0
            while (true) {
                val dir = root / "$played-$n"
                fs.createDirectories(dir)
                val red = dir / "red.sav"; val blue = dir / "blue.sav"
                red.writeBytes(save("A", "E")); blue.writeBytes(save("F"))
                val healthy = VaultFiles(dir / "vault", Path::writeBytes)
                val start = assertIs<VaultFiles.Opened.Ready>(healthy.open(known = false))
                assertIs<SaveEditFiles.Result.Written>(healthy.commit(edits(dir, healthy), start, parse(start.bytes).apply { put(mon("C"), today) }, emptyList()))
                val open = assertIs<VaultFiles.Opened.Ready>(healthy.open(known = true))
                val book = parse(open.bytes)
                book.put(mon("A"), today)
                book.takeOut(BoxSlot(0, 0), source("blue"), today)
                val sides = listOf(
                    SaveTradeJournal.Side(SaveEditFiles.Edit(red, red.readBytes(), save("E")), "red"),
                    SaveTradeJournal.Side(SaveEditFiles.Edit(blue, blue.readBytes(), save("F", "C")), "blue"),
                )
                val disk = DyingDisk(n)
                val dying = VaultFiles(dir / "vault", disk::sync, disk)
                runCatching { dying.commit(edits(dir, dying, disk), open, book, sides) }
                val went = (dir / played).mons() + "NEW"
                (dir / played).writeBytes(save(*went.toTypedArray()))

                assertTrue(edits(dir, healthy).recover(), "$played, died at $n")
                assertEquals(went, (dir / played).mons(), "$played, died at $n")
                val after = assertIs<VaultFiles.Opened.Ready>(healthy.open(known = true)).book
                val saves = red.mons() + blue.mons()
                val all = (saves + after.names() + after.out.map { it.card.nickname }).toSet()
                assertEquals(setOf("A", "C", "E", "F", "NEW"), all, "$played, died at $n")
                // One the vault let go is in the save it went to, or can be put back; never both gone.
                fs.deleteRecursively(dir)
                if (disk.steps <= n) break
                n++
            }
            assertTrue(n > 15, "$n steps")
        }
    }

    /** The vault's file torn by a power cut, and its game played on: the journal's vault comes in, the torn one kept. */
    @Test fun aTornVaultIsWrittenAgainWhenItsGameWentOn() = inTemp { dir ->
        val red = dir / "red.sav"; val blue = dir / "blue.sav"
        red.writeBytes(save("A")); blue.writeBytes(save("F"))
        val files = VaultFiles(dir / "vault", Path::writeBytes)
        val open = assertIs<VaultFiles.Opened.Ready>(files.open(known = false))
        val book = parse(open.bytes).apply { put(mon("A"), today) }
        val journal = SaveTradeJournal(dir / "pending", Path::writeBytes)
        journal.write(listOf(
            SaveTradeJournal.Side(SaveEditFiles.Edit(files.file, open.bytes, book.encode()), SaveTradeJournal.VAULT),
            SaveTradeJournal.Side(SaveEditFiles.Edit(blue, blue.readBytes(), save("F", "G")), "blue"),
            SaveTradeJournal.Side(SaveEditFiles.Edit(red, red.readBytes(), save()), "red"),
        ))
        files.file.writeBytes(ByteArray(300))
        blue.writeBytes(save("F", "G")); red.writeBytes(save("NEW"))
        assertTrue(edits(dir, files).recover())
        assertEquals(listOf("A"), assertIs<VaultFiles.Opened.Ready>(files.open(known = true)).book.names())
        assertEquals(1, fs.list(dir / "vault").count { ".damaged-" in it.name })
        assertEquals(listOf("NEW"), red.mons())
    }

    /** Another device's vault in its place: never written over. The saves go back to how they were. */
    @Test fun anotherDevicesVaultIsNeverWrittenOver() = inTemp { dir ->
        val red = dir / "red.sav"
        red.writeBytes(save("A"))
        val files = VaultFiles(dir / "vault", Path::writeBytes)
        val open = assertIs<VaultFiles.Opened.Ready>(files.open(known = false))
        val old = red.readBytes()
        SaveTradeJournal(dir / "pending", Path::writeBytes).write(listOf(
            SaveTradeJournal.Side(SaveEditFiles.Edit(files.file, open.bytes, parse(open.bytes).apply { put(mon("A"), today) }.encode()), SaveTradeJournal.VAULT),
            SaveTradeJournal.Side(SaveEditFiles.Edit(red, old, save()), "red"),
        ))
        val theirs = parse(open.bytes).apply { put(mon("X"), today) }.encode()
        files.file.writeBytes(theirs); red.writeBytes(save())
        assertTrue(edits(dir, files).recover())
        assertContentEquals(theirs, files.file.readBytes())
        assertEquals(listOf("A"), red.mons())
        assertEquals(1, fs.list(dir).count { ".stuck-" in it.name })
    }

    /** A power cut: a file moved into place but not settled yet may be the old one again, whatever was settled after it. */
    @Test fun everyStepIsOnTheDiskBeforeTheNext() = inTemp { dir ->
        val red = dir / "red.sav"
        red.writeBytes(save("A"))
        val files = VaultFiles(dir / "vault", Path::writeBytes)
        val open = assertIs<VaultFiles.Opened.Ready>(files.open(known = false))
        val log = mutableListOf<String>()
        val settle = { p: Path -> log += "settled ${p.name}" }
        val disk = object : ForwardingFileSystem(FileSystem.SYSTEM) {
            override fun atomicMove(source: Path, target: Path) { super.atomicMove(source, target); if (target.name != "boot_fresh") log += "moved ${target.name}" }
            override fun delete(path: Path, mustExist: Boolean) { if (path.name.startsWith("pending") && !path.name.endsWith(".tmp") && fs.exists(path)) log += "deleted ${path.name}"; super.delete(path, mustExist) }
        }
        val edits = ClosedSaveEdits(
            files = SaveEditFiles(
                backup = { p -> if (p.name == VaultFiles.NAME) files.backup() else (dir / "${p.name}.bak").also { it.writeBytes(p.readBytes()) } },
                writeSynced = Path::writeBytes, publish = { a, b -> disk.atomicMove(a, b); settle(b) }, fs = disk,
            ),
            journal = SaveTradeJournal(dir / "pending", Path::writeBytes, disk, settle),
            accept = { true }, states = { StateFiles(dir / "states" / it) },
        )
        val book = parse(open.bytes).apply { put(mon("A"), today) }
        assertIs<SaveEditFiles.Result.Written>(files.commit(edits, open, book, listOf(SaveTradeJournal.Side(SaveEditFiles.Edit(red, red.readBytes(), save()), "red"))))
        assertEquals(
            listOf("pending", "pokedaisy.vault", "red.sav", "pending.done").flatMap { listOf("moved $it", "settled $it") } + "deleted pending.done",
            log,
        )
    }

    /** The card with one game's save is out: that game waits for it, the others don't. */
    @Test fun aCardThatIsOutHoldsOnlyItsOwnGames() = inTemp { dir ->
        val card = dir / "card"; fs.createDirectories(card)
        val red = card / "red.sav"; val blue = dir / "blue.sav"; val other = dir / "other.sav"
        red.writeBytes(save("A")); blue.writeBytes(save("F")); other.writeBytes(save("O"))
        val files = VaultFiles(dir / "vault", Path::writeBytes)
        SaveTradeJournal(dir / "pending", Path::writeBytes).write(listOf(
            SaveTradeJournal.Side(SaveEditFiles.Edit(red, red.readBytes(), save()), "red"),
            SaveTradeJournal.Side(SaveEditFiles.Edit(blue, blue.readBytes(), save("F", "A")), "blue"),
        ))
        red.writeBytes(save())
        fs.atomicMove(card, dir / "out")
        val edits = edits(dir, files)
        assertFalse(edits.recover())
        assertFalse(edits.recoverFor(red)); assertFalse(edits.recoverFor(blue))
        // The same game's save found somewhere else meanwhile.
        assertFalse(edits.recoverFor(dir / "red.sav"))
        assertTrue(edits.recoverFor(other))
        fs.atomicMove(dir / "out", card)
        assertTrue(edits.recoverFor(red))
        assertEquals(listOf("A"), red.mons())
        assertTrue(edits.recover())
    }

    /** A save that can't be written stops the whole change, the vault with it. */
    @Test fun aSaveThatChangedMeanwhileLeavesTheVaultAlone() = inTemp { dir ->
        val red = dir / "red.sav"
        red.writeBytes(save("A"))
        val files = VaultFiles(dir / "vault", Path::writeBytes)
        val open = assertIs<VaultFiles.Opened.Ready>(files.open(known = false))
        val book = parse(open.bytes).apply { put(mon("A"), today) }
        val side = SaveTradeJournal.Side(SaveEditFiles.Edit(red, red.readBytes(), save()), "red")
        red.writeBytes(save("A", "NEW"))
        assertIs<SaveEditFiles.Result.Failed>(files.commit(edits(dir, files), open, book, listOf(side)))
        assertEquals(listOf("A", "NEW"), red.mons())
        assertContentEquals(open.bytes, files.file.readBytes())
        // And a vault another device wrote over meanwhile.
        red.writeBytes(save("A"))
        val other = parse(open.bytes).apply { put(mon("X"), today) }.encode()
        files.file.writeBytes(other)
        assertIs<SaveEditFiles.Result.Failed>(files.commit(edits(dir, files), open, book, listOf(side)))
        assertEquals(listOf("A"), red.mons())
        assertContentEquals(other, files.file.readBytes())
    }

    /** A trade 1.7.2 left half done still reads: the two-save form hasn't changed. */
    @Test fun anOlderAppsJournalStillReads() = inTemp { dir ->
        val paths = listOf(dir / "a.sav", dir / "b.sav")
        val data = Buffer().writeUtf8("PKTRADE1")
        fun field(b: ByteArray) { data.writeInt(b.size); data.write(b) }
        for (p in paths) { field(p.toString().encodeToByteArray()); field("key".encodeToByteArray()); field(save("old")); field(save("new")) }
        val bytes = data.readByteArray()
        (dir / "pending").writeBytes(bytes)
        paths[0].writeBytes(save("old")); paths[1].writeBytes(save("new"))
        val vault = VaultFiles(dir / "vault", Path::writeBytes)
        assertTrue(edits(dir, vault).recover())
        assertEquals(listOf("old", "old"), paths.flatMap { it.mons() })
        SaveTradeJournal(dir / "pending", Path::writeBytes).write(paths.map { SaveTradeJournal.Side(SaveEditFiles.Edit(it, save("old"), save("new")), "key") })
        assertContentEquals(bytes, (dir / "pending").readBytes())
    }

    private fun inTemp(action: (Path) -> Unit) {
        val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-vault-${Random.nextLong().toULong()}"
        fs.createDirectories(dir)
        try { action(dir) } finally { fs.deleteRecursively(dir) }
    }
}
