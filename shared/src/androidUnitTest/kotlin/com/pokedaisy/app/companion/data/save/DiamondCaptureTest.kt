package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.*
import java.io.File
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * What this reader says of RAM captures of the Diamond / Pearl carts, for the computers' companion to be compared with
 * (`ds-diamond-test`). The captures hold the player's own save, so they stay outside the repo:
 *  - `DIAMOND_FULL_SAVE_OUT=<file>` writes a USA Diamond save with a party, boxes and a bag to boot in nds_dump;
 *  - `DIAMOND_RAM=<folder>` reads each `<code>-<revision>.bin` there (4 MB of main RAM) and writes `<code>-<revision>.txt`.
 */
class DiamondCaptureTest {
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")

    @After fun leave() {
        diamondPearl = false; pearlVersion = false; activeGame = GameKind.FIRERED
        DsPorts.running = null; romLanguage = 'E'; romGameCode = ""
    }

    @Test
    fun aFullDiamondSave() {
        val out = System.getenv("DIAMOND_FULL_SAVE_OUT")
        assumeTrue(out != null)
        fun parse(f: File) = (Gen4SaveFile.parse(f.readBytes()) as Gen4SaveFile.Parsed.Ok).save
        val diamond = NdsArt.readSaveTables(File(nds, "Pokemon - Diamond Version (USA) (Rev 5).nds").toOkioPath())!!
        val gold = NdsArt.readSaveTables(File(nds, "Pokemon - HeartGold Version (USA).nds").toOkioPath())!!
        val hg = TradeSide("HG", Gen4SaveEditor(parse(File(nds, "backups/rp6-20261103-201146/Pokemon - HeartGold Version (USA).sav")), gold), "IPKE")
        val dp = TradeSide("D", Gen4SaveEditor(parse(File(nds, "Pokemon - Diamond Version (USA) (Rev 5).sav")), diamond), "ADAE")
        val from = (hg.editor as Gen4SaveEditor).data
        val ed = dp.editor as Gen4SaveEditor
        var sent = 0
        for (box in 0 until 18) for (slot in 0 until 30) {
            val m = from.mon(BoxSlot(box, slot))
            if (sent >= 30 || m.isEmpty || !diamond.hasItem(m.heldItem)) continue
            // Boxes 1 and 3, so an empty one lies between.
            Gen4Trade.send(hg, MonRef.Pc(BoxSlot(box, slot)), dp, MonRef.Pc(BoxSlot(if (sent % 2 == 0) 0 else 2, sent)), evolve = false)
            sent++
        }
        assertTrue("$sent", sent >= 5)
        for (i in 0 until 3) ed.move(MonRef.Pc(BoxSlot(if (i % 2 == 0) 0 else 2, i)), MonRef.Party(i))
        ed.setMoney(654_321)
        ed.addItem(PocketKind.MEDICINE, 17, 5)
        ed.addItem(PocketKind.BALLS, 4, 12)
        ed.addItem(PocketKind.ITEMS, 79, 3)
        val built = ed.build()
        assertNull(Gen4SaveData(diamond, (Gen4SaveFile.parse(built) as Gen4SaveFile.Parsed.Ok).save.general, (Gen4SaveFile.parse(built) as Gen4SaveFile.Parsed.Ok).save.pc, Gen4Layout.DP).mismatch())
        File(out!!).writeBytes(built)
    }

    private class Ram(private val bytes: ByteArray) : MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray {
            val at = addr - 0x02000000L
            return if (at < 0 || size < 0 || at + size > bytes.size) ByteArray(size.coerceAtLeast(0)) else bytes.copyOfRange(at.toInt(), at.toInt() + size)
        }
    }

    @Test
    fun readsTheCaptures() {
        val dir = System.getenv("DIAMOND_RAM")
        assumeTrue(dir != null)
        val captures = File(dir!!).listFiles()!!.filter { it.extension == "bin" }.sorted()
        assertTrue(captures.isNotEmpty())
        for (f in captures) {
            val (code, rev) = f.nameWithoutExtension.split("-")
            val port = DsPorts.of(code, rev.toInt())
            DsPorts.running = port
            activeGame = GameKind.PLATINUM
            diamondPearl = true
            pearlVersion = DsPorts.isPearl(code)
            romGameCode = code
            romLanguage = code[3]
            val t = readGen4Telemetry(Ram(f.readBytes()), gen4ConfigFor(GameKind.PLATINUM, code)!!)
            val text = buildString {
                appendLine("map ${t.mapNum} ${t.x} ${t.y} money ${t.money} gender ${t.playerGender}")
                appendLine("place ${mapPlacesDiamond[t.mapNum]}")
                for (m in t.party) appendLine("mon ${m.species} ${m.level} ${m.hp} ${m.maxHp} ${m.exp} ${m.personality} ${m.heldItem} " +
                    "${if (m.isEgg) 1 else 0} ${if (m.shiny) 1 else 0} ${m.moves.joinToString(" ")} ${m.pp.joinToString(" ")}")
                for (i in t.items) appendLine("item ${i.itemId} ${i.quantity}")
                val dex = t.pokedex
                appendLine("dex ${dex?.seen?.size} ${dex?.caught?.size} ${if (dex?.national == true) 1 else 0}")
            }
            File(dir, f.nameWithoutExtension + ".txt").writeText(text)
            assertEquals(f.name, true, t.partyCount in 0..6)
        }
    }
}
