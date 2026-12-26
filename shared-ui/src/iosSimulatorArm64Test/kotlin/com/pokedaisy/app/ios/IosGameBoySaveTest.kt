@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.pokedaisy.app.ios

import com.pokedaisy.app.SaveEditFiles
import com.pokedaisy.app.SaveTradeJournal
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.GbSaveEditor
import com.pokedaisy.app.companion.data.save.GbSaves
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.data.writeBytes
import com.pokedaisy.app.companion.ui.PictureCodec
import com.pokedaisy.app.game.RomPicker
import kotlinx.cinterop.toKString
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import platform.posix.getenv
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Game Boy saves in the iPhone / iPad save tools. */
class IosGameBoySaveTest {
    private val fs = FileSystem.SYSTEM
    private val nonce = Random.nextLong().toULong().toString(16)
    private val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-ios-gb-$nonce"
    private val made = mutableListOf<Path>()
    private val was = GbSaves.enabled

    @BeforeTest fun start() { GbSaves.enabled = true; PictureCodec.current = SkiaPictures; fs.createDirectories(dir) }

    @AfterTest fun end() {
        GbSaves.enabled = was
        for (save in made) {
            fs.listOrNull(save.parent!! / "pokedaisy-backups").orEmpty().filter { it.name.startsWith("${save.name}.") }
                .forEach { runCatching { fs.delete(it) } }
            runCatching { fs.delete(save) }
        }
        runCatching { fs.deleteRecursively(dir) }
    }

    private fun add(name: String, rom: ByteArray, save: ByteArray): String {
        val path = dir / "${nonce}_$name"
        path.writeBytes(rom)
        val battery = RomPicker.savePathFor(path.toString()).toPath(normalize = true)
        fs.createDirectories(battery.parent!!)
        battery.writeBytes(save)
        made += battery
        return path.toString()
    }

    /** A cart the editor doesn't know (a hack, a Japanese cart) is never read as retail, whatever its header says. */
    @Test fun anUnknownCartIsLeftAlone() {
        val rom = ByteArray(0x8000)
        byteArrayOf(0xCE.toByte(), 0xED.toByte(), 0x66, 0x66).copyInto(rom, 0x104)
        "POKEMON RED".encodeToByteArray().copyInto(rom, 0x134)
        val path = add("hack.gb", rom, ByteArray(0x8000))
        assertNull(iosSaveGen(path))
        assertFalse(isIosSaveMenuEligible(path))
        assertEquals(emptyList(), scanIosSaveCandidates(listOf(path)))
        assertIs<IosSaveFile.Failed>(readIosSave(path, "Hack"))
    }

    /** With the player's own carts (PK_GB_DIR): the lists, an edit written and read back, and a Time Capsule trade. */
    @Test fun theRealCarts() {
        val from = getenv("PK_GB_DIR")?.toKString()?.toPath() ?: return
        val games = listOf("RED", "YELLOW", "GOLD", "CRYSTAL").associateWith {
            add("$it.gb", (from / "$it.gb").readBytes(), (from / "$it.sav").readBytes())
        }
        val all = games.values.toList()
        val scanned = scanIosSaveCandidates(all)
        assertEquals(all, scanned.map { it.path })
        assertTrue(scanned.all { it.gen == IosSaveGen.GAME_BOY })
        assertTrue(all.all(::isIosSaveMenuEligible))
        val red = games.getValue("RED")
        val crystal = games.getValue("CRYSTAL")
        assertEquals(all - red, iosTradePartners(scanned, red).map { it.path })
        assertEquals(all - crystal, iosMissingCandidates(all, crystal, IosSaveGen.GAME_BOY))

        for ((name, path) in games) {
            val opened = assertIs<IosSaveFile.Ready.GameBoy>(readIosSave(path, name))
            val species = opened.editor().data.partyMons[0].mon.species
            assertNotNull(opened.icons?.load(species, false), "$name's icon")
            assertNotNull(opened.sprites?.load(species), "$name's picture")
            val editor = opened.editor()
            editor.setMoney(456_789L)
            val updated = editor.build()
            val states = iosStateFiles(opened.stateKey)
            val done = assertIs<SaveEditFiles.Result.Written>(commitIosSaveEdit(opened.path, states, opened.bytes, updated))
            assertContentEquals(opened.bytes, done.backup.readBytes())
            assertTrue(fs.exists(states.freshBootFile))
            assertEquals(456_789L, assertIs<IosSaveFile.Ready.GameBoy>(readIosSave(path, name)).editor().money)
            runCatching { fs.deleteRecursively(states.directory) }
        }

        val a = assertIs<IosSaveFile.Ready.GameBoy>(readIosSave(crystal, "Crystal"))
        val b = assertIs<IosSaveFile.Ready.GameBoy>(readIosSave(red, "Red"))
        val here = a.tradeSide("Crystal")
        val there = b.tradeSide("Red")
        val goes = MonRef.Party(1) // a Gen 1 Pokémon with Gen 1 moves: the others wouldn't fit through
        val to = MonRef.Pc(BoxSlot(5, (there.editor as GbSaveEditor).data.boxCountOf(5)))
        val sent = here.editor.monAt(goes)!!.species
        here.rules.send(here, goes, there, to)
        fun side(r: IosSaveFile.Ready, e: ByteArray) = SaveTradeJournal.Side(SaveEditFiles.Edit(r.path, r.bytes, e), r.stateKey)
        assertIs<SaveEditFiles.Result.Written>(commitIosSaveTrade(side(a, here.editor.build()), side(b, there.editor.build())))
        assertEquals(sent, assertIs<IosSaveFile.Ready.GameBoy>(readIosSave(red, "Red")).editor().monAt(to)?.species)
        listOf(a, b).forEach { runCatching { fs.deleteRecursively(iosStateFiles(it.stateKey).directory) } }
    }
}
