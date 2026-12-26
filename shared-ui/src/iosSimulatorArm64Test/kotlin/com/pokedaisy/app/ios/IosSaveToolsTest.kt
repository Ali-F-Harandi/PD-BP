package com.pokedaisy.app.ios

import com.pokedaisy.app.Hotkeys
import com.pokedaisy.app.SaveEditFiles
import com.pokedaisy.app.SaveTradeJournal
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.ui.PcBoxesState
import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.gen3ExperienceTables
import com.pokedaisy.app.companion.data.gen3GrowthRates
import com.pokedaisy.app.companion.data.itemNamesBlack
import com.pokedaisy.app.companion.data.itemNamesHeartGold
import com.pokedaisy.app.companion.data.moveDataBlack
import com.pokedaisy.app.companion.data.moveDataPlatinum
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.Gen3SaveFormat
import com.pokedaisy.app.companion.data.save.Gen4BoxMon
import com.pokedaisy.app.companion.data.save.Gen4GameData
import com.pokedaisy.app.companion.data.save.Gen4Layout
import com.pokedaisy.app.companion.data.save.Gen4SaveData
import com.pokedaisy.app.companion.data.save.Gen4SaveEditor
import com.pokedaisy.app.companion.data.save.Gen4SaveFile
import com.pokedaisy.app.companion.data.save.Gen4Trade
import com.pokedaisy.app.companion.data.save.Gen5GameData
import com.pokedaisy.app.companion.data.save.Gen5Layout
import com.pokedaisy.app.companion.data.save.Gen5SaveData
import com.pokedaisy.app.companion.data.save.Gen5SaveEditor
import com.pokedaisy.app.companion.data.save.Gen5SaveFile
import com.pokedaisy.app.companion.data.save.Gen5Trade
import com.pokedaisy.app.companion.data.save.MissingDex
import com.pokedaisy.app.companion.data.save.MissingTradeRoute
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.data.save.PalPark
import com.pokedaisy.app.companion.data.save.PokeTransfer
import com.pokedaisy.app.companion.data.save.SaveLibrary
import com.pokedaisy.app.companion.data.speciesNamesBlack
import com.pokedaisy.app.companion.data.speciesNamesPlatinum
import com.pokedaisy.app.companion.data.writeBytes
import com.pokedaisy.app.companion.data.writeText
import com.pokedaisy.app.companion.ui.CollectionState
import com.pokedaisy.app.companion.ui.PalParkState
import com.pokedaisy.app.companion.ui.PokeTransferState
import com.pokedaisy.app.companion.ui.TradeState
import com.pokedaisy.app.game.RomPicker
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM

class IosSaveToolsTest {

    private val fs = FileSystem.SYSTEM
    private val today = LocalDate(2026, 11, 23)

    @Test fun unifiedEligibilityAndGenerationFiltering() = withWorkspace { ws ->
        val fr = ws.addRom("fr.gba", gbaRom("BPRE"))
        val em = ws.addRom("em.gba", gbaRom("BPEE"))
        val hg = ws.addRom("hg.nds", ndsRom("IPKE", rev = 0))
        val pt = ws.addRom("pt.nds", ndsRom("CPUE", rev = 1))
        val ptRev0 = ws.addRom("pt0.nds", ndsRom("CPUE", rev = 0))
        val dp = ws.addRom("dp.nds", ndsRom("ADAE", rev = 0))
        val bw = ws.addRom("bw.nds", ndsRom("IRBO", rev = 0))
        val b2 = ws.addRom("b2.nds", ndsRom("IREO", rev = 0))
        val otherDs = ws.addRom("other.nds", ndsRom("Y99E", rev = 0))

        ws.writeSave(fr, syntheticGen3Save(Gen3SaveFormat.FIRERED_LEAFGREEN))
        ws.writeSave(em, syntheticGen3Save(Gen3SaveFormat.EMERALD))
        ws.writeSave(hg, syntheticGen4Save(national = true))
        ws.writeSave(pt, syntheticGen4PlatinumSave())
        ws.writeSave(ptRev0, syntheticGen4PlatinumSave())
        ws.writeSave(dp, syntheticGen4DpSave())
        ws.writeSave(bw, syntheticGen5Save(national = true, layout = Gen5Layout.BW))
        ws.writeSave(b2, syntheticGen5Save(national = true, layout = Gen5Layout.B2W2))
        ws.writeSave(otherDs, syntheticGen4Save(national = true))

        assertEquals(IosSaveGen.GEN3, iosSaveGen(fr))
        assertEquals(IosSaveGen.GEN3, iosSaveGen(em))
        assertEquals(IosSaveGen.GEN4, iosSaveGen(hg))
        assertEquals(IosSaveGen.GEN4, iosSaveGen(pt))
        assertEquals(IosSaveGen.GEN4, iosSaveGen(ptRev0)) // every Platinum print the app plays
        assertEquals(IosSaveGen.GEN4, iosSaveGen(dp))
        assertEquals(IosSaveGen.GEN5, iosSaveGen(bw))
        assertEquals(IosSaveGen.GEN5, iosSaveGen(b2))
        assertNull(iosSaveGen(otherDs))

        assertTrue(isIosSaveMenuEligible(hg))
        assertTrue(isIosSaveMenuEligible(bw))
        assertTrue(isIosSaveMenuEligible(ptRev0))
        assertFalse(isIosSaveMenuEligible(otherDs))

        val all = listOf(fr, em, hg, pt, ptRev0, dp, bw, b2, otherDs)
        val scanned = scanIosSaveCandidates(all)
        assertEquals(listOf(fr, em, hg, pt, ptRev0, dp, bw, b2), scanned.map { it.path })
        assertEquals(listOf(fr, em), editableIosGames(all, gen = IosSaveGen.GEN3))
        assertEquals(listOf(hg, pt, ptRev0, dp), editableIosGames(all, gen = IosSaveGen.GEN4))
        assertEquals(listOf(bw, b2), editableIosGames(all, gen = IosSaveGen.GEN5))

        // Same-gen trade partners only (both pre-scanned production overload and convenience overload)
        assertEquals(listOf(em), iosTradePartners(scanned, fr).map { it.path })
        assertEquals(listOf(pt, ptRev0, dp), iosTradePartners(scanned, hg).map { it.path })
        assertEquals(listOf(b2), iosTradePartners(scanned, bw).map { it.path })
        assertEquals(listOf(em), iosTradePartners(all, fr, IosSaveGen.GEN3))
        assertEquals(listOf(pt, ptRev0, dp), iosTradePartners(all, hg, IosSaveGen.GEN4))
        assertEquals(listOf(b2), iosTradePartners(all, bw, IosSaveGen.GEN5))

        // MissingDex candidate generations match Android
        assertEquals(listOf(em), iosMissingCandidates(all, fr, IosSaveGen.GEN3))
        assertEquals(listOf(fr, em, pt, ptRev0, dp), iosMissingCandidates(all, hg, IosSaveGen.GEN4))
        assertEquals(listOf(hg, pt, ptRev0, dp, b2), iosMissingCandidates(all, bw, IosSaveGen.GEN5))
    }

    @Test fun sameBasenameGbaAndNdsResolvesToMatchingSave() = withWorkspace { ws ->
        // Game.gba and Game.nds share Documents/saves/<nonce>_Shared.sav
        val gba = ws.addRom("Shared.gba", gbaRom("BPRE"))
        val nds = ws.addRom("Shared.nds", ndsRom("IPKE", rev = 0))
        val otherDs = ws.addRom("OtherPt.nds", ndsRom("CPUE", rev = 1))
        ws.writeSave(otherDs, syntheticGen4PlatinumSave())

        // Case 1: Shared.sav is a valid DS HeartGold save, with Game.gba listed first.
        ws.writeSave(nds, syntheticGen4Save(national = true))
        val dsScan = scanIosSaveCandidates(listOf(gba, nds, otherDs))
        assertEquals(listOf(nds, otherDs), dsScan.map { it.path })
        assertEquals(listOf(nds, otherDs), editableIosGames(listOf(gba, nds, otherDs), gen = IosSaveGen.GEN4))
        assertEquals(emptyList(), editableIosGames(listOf(gba, nds, otherDs), gen = IosSaveGen.GEN3))
        assertEquals(listOf(otherDs), iosTradePartners(dsScan, nds).map { it.path })

        // Case 2: Shared.sav is a valid GBA FireRed save, with Game.nds listed first.
        ws.writeSave(gba, syntheticGen3Save(Gen3SaveFormat.FIRERED_LEAFGREEN))
        val gbaScan = scanIosSaveCandidates(listOf(nds, gba, otherDs))
        assertEquals(listOf(gba, otherDs), gbaScan.map { it.path })
        assertEquals(listOf(gba), editableIosGames(listOf(nds, gba, otherDs), gen = IosSaveGen.GEN3))
        assertEquals(listOf(otherDs), editableIosGames(listOf(nds, gba, otherDs), gen = IosSaveGen.GEN4))
    }

    @Test fun preselectedSlotMismatchClearsSelectionForTradePalParkAndPokeTransfer() = withWorkspace { ws ->
        val frRom = ws.addRom("fr_pre.gba", gbaRom("BPRE"))
        val hgRom = ws.addRom("hg_pre.nds", ndsRom("IPKE", rev = 0))
        val ptRom = ws.addRom("pt_pre.nds", ndsRom("CPUE", rev = 1))
        val blackRom = ws.addRom("bw_pre.nds", ndsRom("IRBO", rev = 0))
        ws.writeSave(frRom, syntheticGen3FireRedSave())
        ws.writeSave(hgRom, syntheticGen4Save(national = true, extraPcSpecies = listOf(152, 155, 158, 25, 133, 143)))
        ws.writeSave(ptRom, syntheticGen4PlatinumSave())
        ws.writeSave(blackRom, syntheticGen5Save(national = true))

        val gba = assertIs<IosSaveFile.Ready.Gen3>(readIosSave(frRom, "FireRed"))
        val hg = assertIs<IosSaveFile.Ready.Gen4>(readIosSave(hgRom, "HeartGold", gen4Tables = { demoGen4Game(Gen4Layout.HGSS) }))
        val pt = assertIs<IosSaveFile.Ready.Gen4>(readIosSave(ptRom, "Platinum", gen4Tables = { demoGen4Game(Gen4Layout.PLATINUM) }))
        val bw = assertIs<IosSaveFile.Ready.Gen5>(readIosSave(blackRom, "Black", gen5Tables = { demoGen5Game() }))

        val gbaSlot = BoxSlot(0, 0)
        val gbaMon = gba.editor().monAt(MonRef.Pc(gbaSlot))!!
        val wrongIdentity = IosMonIdentity(species = 999, personality = 0xDEADBEEFL, otTid = 1, otSid = 2, isEgg = false)

        // Pal Park: matching identity preselects slot; mismatch leaves picks empty.
        val ppOk = PalParkState(gba.tradeSide("FireRed"), hg.tradeSide("HeartGold"))
        assertTrue(applyPreselectedPalParkPick(ppOk, gbaSlot, IosMonIdentity.of(gbaMon)))
        assertEquals(listOf(gbaSlot), ppOk.picks.toList())
        val ppMismatch = PalParkState(gba.tradeSide("FireRed"), hg.tradeSide("HeartGold"))
        assertFalse(applyPreselectedPalParkPick(ppMismatch, gbaSlot, wrongIdentity))
        assertTrue(ppMismatch.picks.isEmpty())

        // Poké Transfer: matching identity preselects slot; mismatch leaves picks empty.
        val hgSlot = BoxSlot(0, 2)
        val hgMon = hg.editor().monAt(MonRef.Pc(hgSlot))!!
        val ptOk = PokeTransferState("HeartGold", hg.editor(), "Black", bw.editor())
        assertTrue(applyPreselectedPokeTransferPick(ptOk, hgSlot, IosMonIdentity.of(hgMon)))
        assertEquals(listOf(hgSlot), ptOk.picks.toList())
        val ptMismatch = PokeTransferState("HeartGold", hg.editor(), "Black", bw.editor())
        assertFalse(applyPreselectedPokeTransferPick(ptMismatch, hgSlot, wrongIdentity))
        assertTrue(ptMismatch.picks.isEmpty())

        // Save Trade: matching identity selects both/either side; mismatch clears both selections.
        val tradeSlotA = MonRef.Pc(BoxSlot(0, 0))
        val tradeSlotB = MonRef.Pc(BoxSlot(0, 1))
        val hgFirst = hg.editor().monAt(tradeSlotA)!!
        val ptSecond = pt.editor().monAt(tradeSlotB)!!
        val trOk = TradeState(hg.tradeSide("HeartGold"), pt.tradeSide("Platinum"))
        assertTrue(applyPreselectedTradePicks(trOk, tradeSlotA, IosMonIdentity.of(hgFirst), tradeSlotB, IosMonIdentity.of(ptSecond)))
        assertEquals(tradeSlotA, trOk.selA)
        assertEquals(tradeSlotB, trOk.selB)
        val trMismatch = TradeState(hg.tradeSide("HeartGold"), pt.tradeSide("Platinum"))
        assertFalse(applyPreselectedTradePicks(trMismatch, tradeSlotA, IosMonIdentity.of(hgFirst), tradeSlotB, wrongIdentity))
        assertNull(trMismatch.selA)
        assertNull(trMismatch.selB)

        // Save Editor: matching identity focuses slot; mismatch ignores stale pick.
        val edOk = PcBoxesState(hg.editor())
        assertTrue(applyPreselectedEditorPick(edOk, tradeSlotA, IosMonIdentity.of(hgFirst)))
        assertEquals(tradeSlotA, edOk.selected)
        val edMismatch = PcBoxesState(hg.editor())
        assertFalse(applyPreselectedEditorPick(edMismatch, tradeSlotA, wrongIdentity))
        assertNull(edMismatch.selected)
    }

    @Test fun gen5MissingTablesErrorIsToolNeutral() = withWorkspace { ws ->
        val bwRom = ws.addRom("bw_notables.nds", ndsRom("IRBO", rev = 0))
        ws.writeSave(bwRom, syntheticGen5Save(national = true))
        val failed = assertIs<IosSaveFile.Failed>(readIosSave(bwRom, "Black", gen5Tables = { null }))
        assertFalse(failed.message.contains("POKé TRANSFER"))
    }

    @Test fun gen4RoundTripEditBacksUpAndInvalidatesResume() = withWorkspace { ws ->
        val hgRom = ws.addRom("hg_edit.nds", ndsRom("IPKE", rev = 0))
        val original = syntheticGen4Save(national = true)
        ws.writeSave(hgRom, original)
        val states = ws.seedResumeState(hgRom)

        val opened = assertIs<IosSaveFile.Ready.Gen4>(
            readIosSave(hgRom, "HeartGold", gen4Tables = { demoGen4Game(Gen4Layout.HGSS) }),
        )
        val editor = opened.editor()
        editor.setMoney(456_789L)
        editor.setIvs(MonRef.Party(0), IntArray(6) { 31 })
        editor.renameBox(0, "IOSBOX")
        val updated = editor.build()

        val result = assertIs<SaveEditFiles.Result.Written>(
            commitIosSaveEdit(opened.path, states, opened.bytes, updated),
        )
        assertContentEquals(original, result.backup.readBytes())
        assertTrue(fs.exists(states.freshBootFile))
        assertFalse(fs.exists(states.resumeFile))
        assertTrue(fs.exists(states.stateFile(2)))

        val reread = assertIs<IosSaveFile.Ready.Gen4>(
            readIosSave(hgRom, "HeartGold", gen4Tables = { demoGen4Game(Gen4Layout.HGSS) }),
        )
        assertNull(Gen4SaveData(reread.game, reread.file.general, reread.file.pc, reread.file.layout).mismatch())
        val ed2 = reread.editor()
        assertEquals(456_789L, ed2.money)
        assertEquals("IOSBOX", ed2.data.boxName(0))
        assertEquals(List(6) { 31 }, ed2.data.partyMons[0].mon.ivs.toList())
    }

    @Test fun gen5RoundTripEditBacksUpAndInvalidatesResume() = withWorkspace { ws ->
        val blackRom = ws.addRom("black_edit.nds", ndsRom("IRBO", rev = 0))
        val original = syntheticGen5Save(national = true)
        ws.writeSave(blackRom, original)
        val states = ws.seedResumeState(blackRom)

        val opened = assertIs<IosSaveFile.Ready.Gen5>(
            readIosSave(blackRom, "Black", gen5Tables = { demoGen5Game() }),
        )
        val editor = opened.editor()
        editor.setMoney(999_999L)
        editor.setIvs(MonRef.Party(0), IntArray(6) { 31 })
        editor.renameBox(0, "UNOVA")
        val updated = editor.build()

        val result = assertIs<SaveEditFiles.Result.Written>(
            commitIosSaveEdit(opened.path, states, opened.bytes, updated),
        )
        assertContentEquals(original, result.backup.readBytes())
        assertTrue(fs.exists(states.freshBootFile))
        assertFalse(fs.exists(states.resumeFile))
        assertTrue(fs.exists(states.stateFile(2)))

        val reread = assertIs<IosSaveFile.Ready.Gen5>(
            readIosSave(blackRom, "Black", gen5Tables = { demoGen5Game() }),
        )
        assertNull(Gen5SaveData(reread.game, reread.file.data).mismatch())
        val ed2 = reread.editor()
        assertEquals(999_999L, ed2.money)
        assertEquals("UNOVA", ed2.data.boxName(0))
        assertEquals(List(6) { 31 }, ed2.data.partyMons[0].mon.ivs.toList())
    }

    @Test fun gen4ToGen4TradeCommitsAtomicallyWithBackupsAndFreshBoot() = withWorkspace { ws ->
        val hgRom = ws.addRom("hg_trade.nds", ndsRom("IPKE", rev = 0))
        val ptRom = ws.addRom("pt_trade.nds", ndsRom("CPUE", rev = 1))
        val hgRaw = syntheticGen4Save(national = true)
        val ptRaw = syntheticGen4PlatinumSave()
        ws.writeSave(hgRom, hgRaw)
        ws.writeSave(ptRom, ptRaw)
        val hgStates = ws.seedResumeState(hgRom)
        val ptStates = ws.seedResumeState(ptRom)

        val a = assertIs<IosSaveFile.Ready.Gen4>(
            readIosSave(hgRom, "HeartGold", gen4Tables = { demoGen4Game(Gen4Layout.HGSS) }),
        )
        val b = assertIs<IosSaveFile.Ready.Gen4>(
            readIosSave(ptRom, "Platinum", gen4Tables = { demoGen4Game(Gen4Layout.PLATINUM) }),
        )
        val sideA = a.tradeSide("HeartGold")
        val sideB = b.tradeSide("Platinum")
        assertEquals(Gen4Trade, sideA.rules)
        assertEquals(Gen4Trade, sideB.rules)

        // Put a trade-evolving Kadabra (64 -> 65) in HG box 0 slot 5 and trade it for Platinum's box 0 slot 1 (species 4).
        (sideA.editor as Gen4SaveEditor).putIncoming(MonRef.Pc(BoxSlot(0, 5)), gen4Mon(0x4444_1234L, 64, 5000))
        val state = TradeState(sideA, sideB)
        state.selA = MonRef.Pc(BoxSlot(0, 5))
        state.selB = MonRef.Pc(BoxSlot(0, 1))
        assertEquals(TradeState.Kind.SWAP, state.kind)
        assertNull(state.blocker)
        assertEquals(1, state.evolutions().size)
        state.perform(evolve = true)

        val result = assertIs<SaveEditFiles.Result.Written>(
            commitIosSaveTrade(
                SaveTradeJournal.Side(SaveEditFiles.Edit(a.path, a.bytes, state.a.editor.build()), a.stateKey),
                SaveTradeJournal.Side(SaveEditFiles.Edit(b.path, b.bytes, state.b.editor.build()), b.stateKey),
            ),
        )
        assertNotNull(result.backup)
        assertTrue(StateFiles.batteryBackups(a.path).isNotEmpty())
        assertTrue(StateFiles.batteryBackups(b.path).isNotEmpty())
        assertTrue(fs.exists(hgStates.freshBootFile))
        assertTrue(fs.exists(ptStates.freshBootFile))
        assertFalse(fs.exists(hgStates.resumeFile))
        assertFalse(fs.exists(ptStates.resumeFile))

        val aAfter = assertIs<IosSaveFile.Ready.Gen4>(
            readIosSave(hgRom, "HeartGold", gen4Tables = { demoGen4Game(Gen4Layout.HGSS) }),
        )
        val bAfter = assertIs<IosSaveFile.Ready.Gen4>(
            readIosSave(ptRom, "Platinum", gen4Tables = { demoGen4Game(Gen4Layout.PLATINUM) }),
        )
        assertEquals(4, aAfter.editor().data.mon(BoxSlot(0, 5)).species)
        assertEquals(65, bAfter.editor().data.mon(BoxSlot(0, 1)).species)
        assertTrue(bAfter.editor().caughtInDex(64))
        assertTrue(bAfter.editor().caughtInDex(65))
    }

    @Test fun gen5ToGen5TradeCommitsAtomicallyWithBackupsAndFreshBoot() = withWorkspace { ws ->
        val blackRom = ws.addRom("black_trade.nds", ndsRom("IRBO", rev = 0))
        val whiteRom = ws.addRom("white_trade.nds", ndsRom("IRAO", rev = 0))
        ws.writeSave(blackRom, syntheticGen5Save(national = true))
        ws.writeSave(whiteRom, syntheticGen5Save(national = true))
        val blackStates = ws.seedResumeState(blackRom)
        val whiteStates = ws.seedResumeState(whiteRom)

        val a = assertIs<IosSaveFile.Ready.Gen5>(
            readIosSave(blackRom, "Black", gen5Tables = { demoGen5Game() }),
        )
        val b = assertIs<IosSaveFile.Ready.Gen5>(
            readIosSave(whiteRom, "White", gen5Tables = { demoGen5Game() }),
        )
        val sideA = a.tradeSide("Black")
        val sideB = b.tradeSide("White")
        assertEquals(Gen5Trade, sideA.rules)
        assertEquals(Gen5Trade, sideB.rules)

        val state = TradeState(sideA, sideB)
        val spA = sideA.editor.monAt(MonRef.Pc(BoxSlot(0, 0)))!!.species
        val spB = sideB.editor.monAt(MonRef.Pc(BoxSlot(0, 1)))!!.species
        state.selA = MonRef.Pc(BoxSlot(0, 0))
        state.selB = MonRef.Pc(BoxSlot(0, 1))
        assertEquals(TradeState.Kind.SWAP, state.kind)
        assertNull(state.blocker)
        state.perform(evolve = false)

        assertIs<SaveEditFiles.Result.Written>(
            commitIosSaveTrade(
                SaveTradeJournal.Side(SaveEditFiles.Edit(a.path, a.bytes, state.a.editor.build()), a.stateKey),
                SaveTradeJournal.Side(SaveEditFiles.Edit(b.path, b.bytes, state.b.editor.build()), b.stateKey),
            ),
        )
        assertTrue(StateFiles.batteryBackups(a.path).isNotEmpty())
        assertTrue(StateFiles.batteryBackups(b.path).isNotEmpty())
        assertTrue(fs.exists(blackStates.freshBootFile))
        assertTrue(fs.exists(whiteStates.freshBootFile))
        assertFalse(fs.exists(blackStates.resumeFile))
        assertFalse(fs.exists(whiteStates.resumeFile))

        val aAfter = assertIs<IosSaveFile.Ready.Gen5>(
            readIosSave(blackRom, "Black", gen5Tables = { demoGen5Game() }),
        )
        val bAfter = assertIs<IosSaveFile.Ready.Gen5>(
            readIosSave(whiteRom, "White", gen5Tables = { demoGen5Game() }),
        )
        assertEquals(spB, aAfter.editor().data.mon(BoxSlot(0, 0)).species)
        assertEquals(spA, bAfter.editor().data.mon(BoxSlot(0, 1)).species)
    }

    @Test fun gen3ToGen4PalParkCommitsBothSavesAtomically() = withWorkspace { ws ->
        val frRom = ws.addRom("fr_palpark.gba", gbaRom("BPRE"))
        val hgRom = ws.addRom("hg_palpark.nds", ndsRom("IPKE", rev = 0))
        ws.writeSave(frRom, syntheticGen3FireRedSave())
        ws.writeSave(hgRom, syntheticGen4Save(national = true))
        val frStates = ws.seedResumeState(frRom)
        val hgStates = ws.seedResumeState(hgRom)

        val gba = assertIs<IosSaveFile.Ready.Gen3>(readIosSave(frRom, "FireRed"))
        val ds = assertIs<IosSaveFile.Ready.Gen4>(
            readIosSave(hgRom, "HeartGold", gen4Tables = { demoGen4Game(Gen4Layout.HGSS) }),
        )
        val state = PalParkState(gba.tradeSide("FireRed"), ds.tradeSide("HeartGold"))
        assertNull(state.linkBlocker)
        val picks = (0 until 6).map { BoxSlot(0, it) }
        val expectedSpecies = picks.map { state.gba.editor.monAt(MonRef.Pc(it))!!.species }
        picks.forEach { state.toggle(it) }
        assertEquals(PalPark.COUNT, state.picks.size)
        state.migrate()
        assertEquals(6, state.arrived.size)
        assertTrue(state.changed)

        assertIs<SaveEditFiles.Result.Written>(
            commitIosSaveTrade(
                SaveTradeJournal.Side(SaveEditFiles.Edit(gba.path, gba.bytes, state.gba.editor.build()), gba.stateKey),
                SaveTradeJournal.Side(SaveEditFiles.Edit(ds.path, ds.bytes, state.ds.editor.build()), ds.stateKey),
            ),
        )
        assertTrue(StateFiles.batteryBackups(gba.path).isNotEmpty())
        assertTrue(StateFiles.batteryBackups(ds.path).isNotEmpty())
        assertTrue(fs.exists(frStates.freshBootFile))
        assertTrue(fs.exists(hgStates.freshBootFile))
        assertFalse(fs.exists(frStates.resumeFile))
        assertFalse(fs.exists(hgStates.resumeFile))

        val gbaAfter = assertIs<IosSaveFile.Ready.Gen3>(readIosSave(frRom, "FireRed"))
        val dsAfter = assertIs<IosSaveFile.Ready.Gen4>(
            readIosSave(hgRom, "HeartGold", gen4Tables = { demoGen4Game(Gen4Layout.HGSS) }),
        )
        picks.forEach { assertTrue(gbaAfter.editor().data.mon(it).isEmpty) }
        assertEquals(expectedSpecies, state.arrived.map { dsAfter.editor().data.mon(it).species })
        expectedSpecies.forEach { assertTrue(dsAfter.editor().caughtInDex(it)) }
    }

    @Test fun gen4ToGen5PokeTransferCommitsBothSavesAtomically() = withWorkspace { ws ->
        val hgRom = ws.addRom("hg_transfer.nds", ndsRom("IPKE", rev = 0))
        val blackRom = ws.addRom("black_transfer.nds", ndsRom("IRBO", rev = 0))
        ws.writeSave(hgRom, syntheticGen4Save(national = true, extraPcSpecies = listOf(152, 155, 158, 25, 133, 143)))
        ws.writeSave(blackRom, syntheticGen5Save(national = true))
        val hgStates = ws.seedResumeState(hgRom)
        val blackStates = ws.seedResumeState(blackRom)

        val gen4 = assertIs<IosSaveFile.Ready.Gen4>(
            readIosSave(hgRom, "HeartGold", gen4Tables = { demoGen4Game(Gen4Layout.HGSS) }),
        )
        val gen5 = assertIs<IosSaveFile.Ready.Gen5>(
            readIosSave(blackRom, "Black", gen5Tables = { demoGen5Game() }),
        )
        val state = PokeTransferState("HeartGold", gen4.editor(), "Black", gen5.editor())
        state.today = { today }
        assertNull(state.linkBlocker)
        val picks = (0 until 6).map { BoxSlot(0, 2 + it) }
        val expectedSpecies = picks.map { state.gen4.data.mon(it).species }
        picks.forEach { state.toggle(it) }
        assertEquals(PokeTransfer.COUNT, state.picks.size)
        state.transfer()
        assertEquals(6, state.arrived.size)
        assertTrue(state.changed)

        assertIs<SaveEditFiles.Result.Written>(
            commitIosSaveTrade(
                SaveTradeJournal.Side(SaveEditFiles.Edit(gen4.path, gen4.bytes, state.gen4.build()), gen4.stateKey),
                SaveTradeJournal.Side(SaveEditFiles.Edit(gen5.path, gen5.bytes, state.gen5.build()), gen5.stateKey),
            ),
        )
        assertTrue(StateFiles.batteryBackups(gen4.path).isNotEmpty())
        assertTrue(StateFiles.batteryBackups(gen5.path).isNotEmpty())
        assertTrue(fs.exists(hgStates.freshBootFile))
        assertTrue(fs.exists(blackStates.freshBootFile))
        assertFalse(fs.exists(hgStates.resumeFile))
        assertFalse(fs.exists(blackStates.resumeFile))

        val gen4After = assertIs<IosSaveFile.Ready.Gen4>(
            readIosSave(hgRom, "HeartGold", gen4Tables = { demoGen4Game(Gen4Layout.HGSS) }),
        )
        val gen5After = assertIs<IosSaveFile.Ready.Gen5>(
            readIosSave(blackRom, "Black", gen5Tables = { demoGen5Game() }),
        )
        picks.forEach { assertTrue(gen4After.editor().data.mon(it).isEmpty) }
        state.arrived.zip(expectedSpecies).forEach { (slot, sp) ->
            val mon = gen5After.editor().data.mon(slot)
            assertEquals(sp, mon.species)
            assertEquals(PokeTransfer.MET_LOCATION, mon.metLocation)
            assertEquals(70, mon.friendship)
            assertTrue(gen5After.editor().caughtInDex(sp))
        }
    }

    @Test fun collectionInspectsGen3Gen4AndGen5Together() = withWorkspace { ws ->
        val frRom = ws.addRom("fr_col.gba", gbaRom("BPRE"))
        val hgRom = ws.addRom("hg_col.nds", ndsRom("IPKE", rev = 0))
        val ptRom = ws.addRom("pt_col.nds", ndsRom("CPUE", rev = 1))
        val blackRom = ws.addRom("bw_col.nds", ndsRom("IRBO", rev = 0))
        ws.writeSave(frRom, syntheticGen3FireRedSave())
        ws.writeSave(hgRom, syntheticGen4Save(national = true))
        ws.writeSave(ptRom, syntheticGen4PlatinumSave())
        ws.writeSave(blackRom, syntheticGen5Save(national = true))

        val titles = mapOf(frRom to "FireRed", hgRom to "HeartGold", ptRom to "Platinum", blackRom to "Black")
        val paths = listOf(frRom, hgRom, ptRom, blackRom)
        val collection = SaveLibrary.collection(
            editableIosGames(paths),
            read = { p ->
                val t = titles.getValue(p)
                val gen4Table: (Path) -> Gen4GameData = {
                    if (p == ptRom) demoGen4Game(Gen4Layout.PLATINUM) else demoGen4Game(Gen4Layout.HGSS)
                }
                (readIosSave(p, t, gen4Tables = gen4Table, gen5Tables = { demoGen5Game() }) as? IosSaveFile.Ready)
                    ?.let { p to it }
            },
            side = { (p, save) -> save.tradeSide(titles.getValue(p)) },
        )
        val state = CollectionState()
        state.load(collection.sides, collection.items)

        assertEquals(4, state.sides?.size)
        assertTrue(collection.items.any { it.source == 0 }) // Gen 3
        assertTrue(collection.items.any { it.source == 1 }) // Gen 4 HG
        assertTrue(collection.items.any { it.source == 2 }) // Gen 4 Pt
        assertTrue(collection.items.any { it.source == 3 }) // Gen 5 Black

        val frPcItem = collection.items.first { it.source == 0 && it.at is MonRef.Pc && !it.mon.isEgg }
        val hgItem = collection.items.first { it.source == 1 }
        val bwItem = collection.items.first { it.source == 3 }
        assertFalse(state.canTrade(frPcItem)) // only one Gen 3 game
        assertTrue(state.canTrade(hgItem))    // HG + Pt
        assertFalse(state.canTrade(bwItem))   // only one Gen 5 game
        assertTrue(state.canPalPark(frPcItem))
        assertFalse(state.canPalPark(hgItem))
        assertFalse(state.canPalPark(bwItem))
    }

    @Test fun missingTradeRouteWithTransfersResolvesPalParkAndPokeTransfer() = withWorkspace { ws ->
        val frRom = ws.addRom("fr_miss.gba", gbaRom("BPRE"))
        val hgRom = ws.addRom("hg_miss.nds", ndsRom("IPKE", rev = 0))
        val blackRom = ws.addRom("bw_miss.nds", ndsRom("IRBO", rev = 0))
        ws.writeSave(frRom, syntheticGen3FireRedSave())
        ws.writeSave(hgRom, syntheticGen4Save(national = true, extraPcSpecies = listOf(152, 155, 158, 25, 133, 143)))
        ws.writeSave(blackRom, syntheticGen5Save(national = true))

        val gba = assertIs<IosSaveFile.Ready.Gen3>(readIosSave(frRom, "FireRed"))
        val gen4 = assertIs<IosSaveFile.Ready.Gen4>(
            readIosSave(hgRom, "HeartGold", gen4Tables = { demoGen4Game(Gen4Layout.HGSS) }),
        )
        val gen5 = assertIs<IosSaveFile.Ready.Gen5>(
            readIosSave(blackRom, "Black", gen5Tables = { demoGen5Game() }),
        )

        // Gen 4 MissingDex finds Gen 3 PC Pokémon reachable via PAL_PARK
        val missingForGen4 = MissingDex.find(gen4.tradeSide("HeartGold"), listOf(gba.tradeSide("FireRed")))
        val palParkOwned = missingForGen4.mapNotNull { it.best }.firstOrNull { it.way == MissingDex.Way.PAL_PARK && it.reachable }
        assertNotNull(palParkOwned)
        val palParkRoute = MissingTradeRoute.resolve(palParkOwned, listOf(frRom), changed = false, supportsTransfers = true)
        assertIs<MissingTradeRoute.PalPark<String>>(palParkRoute)
        assertEquals(frRom, palParkRoute.source)
        assertEquals(MissingTradeRoute.SaveChangesFirst, MissingTradeRoute.resolve(palParkOwned, listOf(frRom), changed = true, supportsTransfers = true))

        // Gen 5 MissingDex finds Gen 4 PC Pokémon reachable via POKE_TRANSFER
        val missingForGen5 = MissingDex.find(gen5.tradeSide("Black"), listOf(gen4.tradeSide("HeartGold")))
        val transferOwned = missingForGen5.mapNotNull { it.best }.firstOrNull { it.way == MissingDex.Way.POKE_TRANSFER && it.reachable }
        assertNotNull(transferOwned)
        val transferRoute = MissingTradeRoute.resolve(transferOwned, listOf(hgRom), changed = false, supportsTransfers = true)
        assertIs<MissingTradeRoute.PokeTransfer<String>>(transferRoute)
        assertEquals(hgRom, transferRoute.source)
    }

    @Test fun staleSecondSideRefusesTradeWithoutTouchingEitherSave() = withWorkspace { ws ->
        val hgRom = ws.addRom("hg_stale.nds", ndsRom("IPKE", rev = 0))
        val ptRom = ws.addRom("pt_stale.nds", ndsRom("CPUE", rev = 1))
        val hgRaw = syntheticGen4Save(national = true)
        val ptRaw = syntheticGen4PlatinumSave()
        ws.writeSave(hgRom, hgRaw)
        ws.writeSave(ptRom, ptRaw)
        val hgStates = ws.seedResumeState(hgRom)
        val ptStates = ws.seedResumeState(ptRom)

        val a = assertIs<IosSaveFile.Ready.Gen4>(
            readIosSave(hgRom, "HeartGold", gen4Tables = { demoGen4Game(Gen4Layout.HGSS) }),
        )
        val b = assertIs<IosSaveFile.Ready.Gen4>(
            readIosSave(ptRom, "Platinum", gen4Tables = { demoGen4Game(Gen4Layout.PLATINUM) }),
        )
        // Simulate external modification to Platinum's save on disk after opening.
        val externalPt = ptRaw.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0x55).toByte() }
        b.path.writeBytes(externalPt)

        val result = commitIosSaveTrade(
            SaveTradeJournal.Side(SaveEditFiles.Edit(a.path, a.bytes, hgRaw.copyOf().also { it[0] = 1 }), a.stateKey),
            SaveTradeJournal.Side(SaveEditFiles.Edit(b.path, b.bytes, ptRaw.copyOf().also { it[0] = 2 }), b.stateKey),
        )
        assertIs<SaveEditFiles.Result.Failed>(result)
        assertContentEquals(hgRaw, a.path.readBytes())
        assertContentEquals(externalPt, b.path.readBytes())
        assertTrue(fs.exists(hgStates.resumeFile))
        assertTrue(fs.exists(ptStates.resumeFile))
        assertFalse(fs.exists(hgStates.freshBootFile))
        assertFalse(fs.exists(ptStates.freshBootFile))
    }

    @Test fun dsNewFeatureIdsAndHotkeyBadgesAreRegistered() {
        val ids = listOf(
            NewFeatures.IOS_DS_LAYOUT,
            NewFeatures.IOS_DS_CPU_BOOST,
            NewFeatures.IOS_DS_SAVE_TOOLS,
            NewFeatures.IOS_PAL_PARK,
            NewFeatures.IOS_POKE_TRANSFER,
        )
        ids.forEach { assertTrue(it in NewFeatures.ALL, "missing $it in NewFeatures.ALL") }

        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        val old = now - 30L * 24 * 60 * 60 * 1000L
        val seen = NewFeatures.ALL.filter { it != NewFeatures.IOS_DS_LAYOUT }.associateWith { old }
        NewFeatures.init(seen, save = {}, now = now)
        assertFalse(NewFeatures.isNew(NewFeatures.DS_LAYOUT, now = now))
        assertFalse(NewFeatures.isNew(NewFeatures.IOS_GAME_HOTKEYS, now = now))
        assertTrue(NewFeatures.isNew(NewFeatures.IOS_DS_LAYOUT, now = now))

        val settings = IosCompanionSettings(
            romPath = null, romCode = null, game = null,
            onClose = {}, onRestart = {}, onDisableResume = { true },
            onEditTouch = {}, readTouchStage = { null }, nds = true,
        )
        assertEquals(NewFeatures.NEW_TAG, settings.hotkeyBadge(Hotkeys.Action.DS_LAYOUT))
        assertEquals(NewFeatures.NEW_TAG, settings.hotkeyBadge(Hotkeys.Action.TOUCH_SCREEN))
        assertNull(settings.hotkeyBadge(Hotkeys.Action.SAVE_STATE))
    }

    /** Rows iOS only just shows, and its new SOFT RESET tile, are NEW on iOS's own ids, not the shared ones that ran out. */
    @Test fun newlyShownRowsAndSoftResetGetIosNewTags() {
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        val old = now - 30L * 24 * 60 * 60 * 1000L
        val fresh = setOf(NewFeatures.IOS_SHOWN_SETTINGS, NewFeatures.IOS_QUICK_SOFT_RESET)
        fresh.forEach { assertTrue(it in NewFeatures.ALL, "missing $it in NewFeatures.ALL") }
        NewFeatures.init(NewFeatures.ALL.filter { it !in fresh }.associateWith { old }, save = {}, now = now)
        assertFalse(NewFeatures.isNew(NewFeatures.DISCORD, now = now))

        val settings = IosCompanionSettings(
            romPath = null, romCode = null, game = null,
            onClose = {}, onRestart = {}, onDisableResume = { true },
            onEditTouch = {}, readTouchStage = { null }, nds = false,
        )
        listOf(
            com.pokedaisy.app.companion.SharedSetting.WILD_PIN, com.pokedaisy.app.companion.SharedSetting.TWEAKS,
            com.pokedaisy.app.companion.SharedSetting.DISCORD, com.pokedaisy.app.companion.SharedSetting.ACHIEVEMENT_POPUPS,
        ).forEach { assertEquals(NewFeatures.NEW_TAG, settings.rowBadge(it), "$it") }
        assertNull(settings.rowBadge(com.pokedaisy.app.companion.SharedSetting.CLICK_SOUND))
        assertEquals(NewFeatures.NEW_TAG, settings.quickActionBadge(com.pokedaisy.app.companion.QuickAction.SOFT_RESET))
        assertNull(settings.quickActionBadge(com.pokedaisy.app.companion.QuickAction.PC))
        assertEquals(NewFeatures.NEW_TAG, settings.quickMenuBadge)
        assertTrue(com.pokedaisy.app.companion.QuickAction.SOFT_RESET in settings.quickMenuSupportedActions)
    }

    // ---- Test Workspace & Synthetic ROM / Save Builders ----

    private inner class Workspace(val nonce: String) {
        val romDir: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-ios-save-tools-$nonce"
        private val createdSaves = mutableListOf<Path>()
        private val createdStates = mutableListOf<Path>()

        init { fs.createDirectories(romDir) }

        fun addRom(name: String, bytes: ByteArray): String {
            val path = romDir / "${nonce}_$name"
            path.writeBytes(bytes)
            return path.toString()
        }

        fun writeSave(romPath: String, bytes: ByteArray): Path {
            val save = RomPicker.savePathFor(romPath).toPath(normalize = true)
            fs.createDirectories(save.parent!!)
            save.writeBytes(bytes)
            createdSaves += save
            return save
        }

        fun seedResumeState(romPath: String): StateFiles {
            val states = iosStateFiles(romPath.toPath())
            createdStates += states.directory
            states.resumeFile.writeText("stale-resume")
            states.stateFile(2).writeText("manual-slot")
            return states
        }

        fun cleanup() {
            createdSaves.forEach { save ->
                runCatching { fs.delete(save) }
                val backups = save.parent?.resolve("pokedaisy-backups")
                if (backups != null) {
                    fs.listOrNull(backups).orEmpty()
                        .filter { it.name.startsWith("${save.name}.") }
                        .forEach { runCatching { fs.delete(it) } }
                }
            }
            createdStates.forEach { runCatching { fs.deleteRecursively(it) } }
            runCatching { fs.deleteRecursively(romDir) }
        }
    }

    private fun withWorkspace(block: (Workspace) -> Unit) {
        val ws = Workspace(Random.nextLong().toULong().toString(16))
        try { block(ws) } finally { ws.cleanup() }
    }

    private fun gbaRom(code: String): ByteArray = ByteArray(0x200).also { rom ->
        rom[0xB2] = 0x96.toByte()
        code.encodeToByteArray().copyInto(rom, 0xAC)
    }

    private fun ndsRom(code: String, rev: Int): ByteArray = ByteArray(0x200).also { rom ->
        code.encodeToByteArray().copyInto(rom, 0x0C)
        rom[0x1E] = rev.toByte()
        rom[0x15C] = 0x56.toByte()
        rom[0x15D] = 0xCF.toByte()
    }

    // ---- Synthetic Gen 3 Save (FireRed with 8 PC Pokémon for Pal Park) ----

    private fun syntheticGen3FireRedSave(): ByteArray = syntheticGen3Save(Gen3SaveFormat.FIRERED_LEAFGREEN)

    private fun syntheticGen3Save(f: Gen3SaveFormat): ByteArray {
        val sb2 = ByteArray(f.saveBlock2Size)
        byteArrayOf(0xCC.toByte(), 0xBF.toByte(), 0xBE.toByte(), 0xFF.toByte()).copyInto(sb2, 0)
        le16(sb2, 0x0A, 12345); le16(sb2, 0x0C, 54321); le16(sb2, 0x0E, 12); sb2[0x10] = 34
        val key = if (f.encryptionKeyOff >= 0) 0xA5A5_1235L else 0L
        if (f.encryptionKeyOff >= 0) le32(sb2, f.encryptionKeyOff, key)

        val sb1 = ByteArray(f.saveBlock1Size)
        le32(sb1, f.moneyOff, 3000L xor key)
        sb1[f.partyCountOff] = 2
        gen3Mon(0x1234_5678L, 0x0BAD_3039L, 6, 125_000, "CHARIZARD").copyInto(sb1, f.partyOff)
        sb1[f.partyOff + 0x54] = 50; le16(sb1, f.partyOff + 0x56, 150); le16(sb1, f.partyOff + 0x58, 150); sb1[f.partyOff + 0x55] = 0xFF.toByte()
        gen3Mon(0x0000_0017L, 0x0BAD_3039L, 25, 1000, "PIKACHU").copyInto(sb1, f.partyOff + 100)
        sb1[f.partyOff + 100 + 0x54] = 10; le16(sb1, f.partyOff + 100 + 0x56, 30); le16(sb1, f.partyOff + 100 + 0x58, 30); sb1[f.partyOff + 100 + 0x55] = 0xFF.toByte()

        val storage = ByteArray(f.storageSize)
        storage[0] = 0
        val pcSpecies = listOf(7 to "SQUIRTLE", 16 to "PIDGEY", 19 to "RATTATA", 35 to "CLEFAIRY", 39 to "JIGGLYPUFF", 41 to "ZUBAT", 52 to "MEOWTH", 54 to "PSYDUCK")
        pcSpecies.forEachIndexed { i, (sp, name) ->
            val exp = gen3ExperienceTables[gen3GrowthRates[sp].toInt()][12].toLong()
            gen3Mon(0x2468_0000L + i * 7919L, 0x0BAD_3039L, sp, exp, name).copyInto(storage, 4 + i * 80)
        }
        for (b in 0 until 14) {
            val o = 4 + 14 * 30 * 80 + b * 9
            byteArrayOf(0xBC.toByte(), 0xC9.toByte(), 0xD2.toByte(), (0xA2 + b.coerceAtMost(8)).toByte(), 0xFF.toByte()).copyInto(storage, o)
        }

        val out = ByteArray(0x20000) { 0xFF.toByte() }
        for (id in 0 until 14) {
            val base = id * 0x1000
            out.fill(0, base, base + 0x1000)
            val (block, start, size) = when (id) {
                0 -> Triple(sb2, 0, sb2.size)
                in 1..4 -> Triple(sb1, (id - 1) * 0xF80, minOf(0xF80, sb1.size - (id - 1) * 0xF80))
                else -> Triple(storage, (id - 5) * 0xF80, minOf(0xF80, storage.size - (id - 5) * 0xF80).coerceAtLeast(0))
            }
            block.copyInto(out, base, start, start + size)
            var sum = 0L
            for (i in 0 until size / 4) sum += rd32(out, base + i * 4)
            sum = sum and 0xFFFFFFFFL
            le16(out, base + 0xFF4, id)
            le16(out, base + 0xFF6, (((sum shr 16) + sum) and 0xFFFF).toInt())
            le32(out, base + 0xFF8, 0x08012025L)
            le32(out, base + 0xFFC, 5L)
        }
        return out
    }

    private fun gen3Mon(personality: Long, otId: Long, species: Int, exp: Long, nickname: String): ByteArray {
        val growth = ByteArray(12).also { le16(it, 0, species); le32(it, 4, exp); it[9] = 70 }
        val attacks = ByteArray(12).also { le16(it, 0, 33); it[8] = 35 }
        val evs = ByteArray(12)
        val misc = ByteArray(12).also { it[1] = 88; le16(it, 2, 5 or (4 shl 7) or (4 shl 11)); le32(it, 4, 0x1E39_E41FL) }
        val logical = arrayOf(growth, attacks, evs, misc)
        var sum = 0
        for (s in logical) for (i in 0 until 6) sum = (sum + ((s[i * 2].toInt() and 0xFF) or ((s[i * 2 + 1].toInt() and 0xFF) shl 8))) and 0xFFFF
        val out = ByteArray(80)
        le32(out, 0, personality); le32(out, 4, otId)
        gen3Text(nickname, 10).copyInto(out, 8)
        out[0x12] = 2; out[0x13] = 2
        gen3Text("RED", 7).copyInto(out, 0x14)
        le16(out, 0x1C, sum)
        val orders = listOf(
            "GAEM", "GAME", "GEAM", "GEMA", "GMAE", "GMEA", "AGEM", "AGME", "AEGM", "AEMG", "AMGE", "AMEG",
            "EGAM", "EGMA", "EAGM", "EAMG", "EMGA", "EMAG", "MGAE", "MGEA", "MAGE", "MAEG", "MEGA", "MEAG",
        )
        val key = personality xor otId
        orders[(personality % 24).toInt()].forEachIndexed { slot, name ->
            val sub = logical["GAEM".indexOf(name)]
            for (w in 0 until 3) le32(out, 0x20 + slot * 12 + w * 4, (rd32(sub, w * 4) xor key) and 0xFFFFFFFFL)
        }
        return out
    }

    private fun gen3Text(s: String, len: Int): ByteArray = ByteArray(len) { 0xFF.toByte() }.also { out ->
        s.take(len).forEachIndexed { i, c ->
            out[i] = when (c) {
                in 'A'..'Z' -> 0xBB + (c - 'A')
                in '0'..'9' -> 0xA1 + (c - '0')
                else -> 0x00
            }.toByte()
        }
    }

    // ---- Synthetic Gen 4 Saves (HGSS & Platinum) ----

    private fun gen4Crypt(b: ByteArray, seed: Long): ByteArray {
        val out = ByteArray(b.size)
        var s = seed
        for (i in b.indices step 2) {
            s = (s * 1103515245L + 24691L) and 0xFFFFFFFFL
            val w = (((b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)) xor (s ushr 16).toInt()) and 0xFFFF
            out[i] = w.toByte(); out[i + 1] = (w shr 8).toByte()
        }
        return out
    }

    private fun gen4Mon(pid: Long, species: Int, exp: Long, otId: Long = 0x0BAD_3039, level: Int? = null, hp: Int = 50): ByteArray {
        val orders = listOf(
            "ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
            "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA",
        )
        val blocks = Array(4) { ByteArray(32) }
        le16(blocks[0], 0, species); le32(blocks[0], 4, otId); le32(blocks[0], 8, exp)
        blocks[0][0x0C] = 70; blocks[0][0x0D] = 65; blocks[0][0x0F] = 2
        le16(blocks[1], 0, 33); blocks[1][8] = 35
        le32(blocks[1], 0x10, 0x0F7B_DEF7L)
        blocks[1][0x18] = ((if ((pid and 0xFF) < 127) 1 else 0) shl 1).toByte()
        le16(blocks[2], 0, 0xFFFF)
        "RED".forEachIndexed { i, ch -> le16(blocks[3], i * 2, 0x12B + (ch - 'A')) }
        le16(blocks[3], 6, 0xFFFF)
        val logical = blocks.reduce { a, b -> a + b }
        var sum = 0
        for (i in 0 until 64) sum = (sum + ((logical[i * 2].toInt() and 0xFF) or ((logical[i * 2 + 1].toInt() and 0xFF) shl 8))) and 0xFFFF
        val stored = orders[(((pid shr 13) and 31) % 24).toInt()].map { blocks["ABCD".indexOf(it)] }.reduce { a, b -> a + b }
        val box = ByteArray(0x88)
        le32(box, 0, pid); le16(box, 6, sum)
        gen4Crypt(stored, sum.toLong()).copyInto(box, 8)
        if (level == null) return box
        val ext = ByteArray(100).also { it[4] = level.toByte(); le16(it, 6, hp); le16(it, 8, hp) }
        return box + gen4Crypt(ext, pid)
    }

    private fun syntheticGen4Save(national: Boolean = true, extraPcSpecies: List<Int> = emptyList()): ByteArray {
        val out = ByteArray(Gen4SaveFile.SIZE)
        for ((half, count) in listOf(0 to 7L, 1 to 8L)) {
            val base = half * 0x40000
            "RED".forEachIndexed { i, ch -> le16(out, base + 0x64 + i * 2, 0x12B + (ch - 'A')) }
            le16(out, base + 0x64 + 6, 0xFFFF)
            le32(out, base + 0x74, 0x0BAD_3039); le32(out, base + 0x78, 3000)
            le32(out, base + 0x90, 6); le32(out, base + 0x94, 2)
            gen4Mon(0x1234_5678, 154, 125_000, level = 50).copyInto(out, base + 0x98)
            gen4Mon(0x0000_0017, 25, 1000, level = 10).copyInto(out, base + 0x98 + 236)
            for (i in 2 until 6) (Gen4BoxMon.emptyRecord() + gen4Crypt(ByteArray(100), 0)).copyInto(out, base + 0x98 + i * 236)
            val pc = base + 0xF700
            for (s in 0 until 18 * 30) Gen4BoxMon.emptyRecord().copyInto(out, pc + (s / 30) * 0x1000 + (s % 30) * 0x88)
            gen4Mon(0x100, 1, 500).copyInto(out, pc)
            gen4Mon(0x205, 4, 900).copyInto(out, pc + 0x88)
            extraPcSpecies.forEachIndexed { i, sp -> gen4Mon(0x3000L + i * 131, sp, 2000).copyInto(out, pc + (2 + i) * 0x88) }
            for (bx in 0 until 18) {
                val codes = listOf(0x12C, 0x139, 0x142, 0x1DE) + (bx + 1).toString().map { 0x121 + (it - '0') } + 0xFFFF
                codes.forEachIndexed { i, c -> le16(out, pc + 0x12008 + bx * 40 + i * 2, c) }
            }
            if (national) out[base + 0x12B8 + 0x337] = 1
            hgssFooter(out, base, 0xF628, count, 0)
            hgssFooter(out, pc, 0x12310, count, 1)
        }
        return out
    }

    private fun syntheticGen4PlatinumSave(): ByteArray {
        val out = ByteArray(Gen4SaveFile.SIZE)
        for ((half, global) in listOf(0 to 4L, 1 to 5L)) {
            val base = half * 0x40000
            "RED".forEachIndexed { i, ch -> le16(out, base + 0x68 + i * 2, 0x12B + (ch - 'A')) }
            le16(out, base + 0x68 + 6, 0xFFFF)
            le32(out, base + 0x78, 0x0BAD_3039); le32(out, base + 0x7C, 3000)
            le32(out, base + 0x98, 6); le32(out, base + 0x9C, 2)
            gen4Mon(0x1234_5678, 154, 125_000, level = 50).copyInto(out, base + 0xA0)
            gen4Mon(0x0000_0017, 25, 1000, level = 10).copyInto(out, base + 0xA0 + 236)
            for (i in 2 until 6) (Gen4BoxMon.emptyRecord() + gen4Crypt(ByteArray(100), 0)).copyInto(out, base + 0xA0 + i * 236)
            val pc = base + 0xCF2C
            for (sl in 0 until 18 * 30) Gen4BoxMon.emptyRecord().copyInto(out, pc + 4 + sl * 0x88)
            gen4Mon(0x100, 1, 500).copyInto(out, pc + 4)
            gen4Mon(0x205, 4, 900).copyInto(out, pc + 4 + 0x88)
            val names = pc + 4 + 18 * 30 * 0x88
            for (bx in 0 until 18) {
                val codes = listOf(0x12C, 0x139, 0x142, 0x1DE) + (bx + 1).toString().map { 0x121 + (it - '0') } + 0xFFFF
                codes.forEachIndexed { i, c -> le16(out, names + bx * 40 + i * 2, c) }
            }
            out[base + 0x1328 + 0x319] = 1
            ptFooter(out, base, 0xCF2C, global, global * 2, 0)
            ptFooter(out, pc, 0x121E4, global, global * 3, 1)
        }
        return out
    }

    private fun syntheticGen4DpSave(): ByteArray {
        val l = Gen4Layout.DP
        val out = ByteArray(Gen4SaveFile.SIZE)
        for ((half, global) in listOf(0 to 4L, 1 to 5L)) {
            val base = half * 0x40000
            "RED".forEachIndexed { i, ch -> le16(out, base + l.trainer + i * 2, 0x12B + (ch - 'A')) }
            le16(out, base + l.trainer + 6, 0xFFFF)
            le32(out, base + l.trainer + 0x10, 0x0BAD_3039); le32(out, base + l.trainer + 0x14, 3000)
            le32(out, base + l.party, 6); le32(out, base + l.party + 4, 2)
            gen4Mon(0x1234_5678, 154, 125_000, level = 50).copyInto(out, base + l.party + 8)
            gen4Mon(0x0000_0017, 25, 1000, level = 10).copyInto(out, base + l.party + 8 + 236)
            for (i in 2 until 6) (Gen4BoxMon.emptyRecord() + gen4Crypt(ByteArray(100), 0)).copyInto(out, base + l.party + 8 + i * 236)
            val pc = base + l.pcOff
            for (sl in 0 until 18 * 30) Gen4BoxMon.emptyRecord().copyInto(out, pc + l.boxes + sl * 0x88)
            gen4Mon(0x100, 1, 500).copyInto(out, pc + l.boxes)
            for (bx in 0 until 18) {
                val codes = listOf(0x12C, 0x139, 0x142, 0x1DE) + (bx + 1).toString().map { 0x121 + (it - '0') } + 0xFFFF
                codes.forEachIndexed { i, c -> le16(out, pc + l.boxNames + bx * 40 + i * 2, c) }
            }
            out[base + l.dex + l.dexNational] = 1
            ptFooter(out, base, l.generalSize, global, global * 2, 0)
            ptFooter(out, pc, l.pcSize, global, global * 3, 1)
        }
        return out
    }

    private fun hgssFooter(out: ByteArray, off: Int, size: Int, count: Long, slot: Int) {
        val f = off + size - 16
        le32(out, f, count); le32(out, f + 4, size.toLong()); le32(out, f + 8, 0x20060623)
        le16(out, f + 12, slot); le16(out, f + 14, Gen4SaveFile.crc16(out, off, size - 16))
    }

    private fun ptFooter(out: ByteArray, off: Int, size: Int, global: Long, count: Long, id: Int) {
        val f = off + size - 20
        le32(out, f, global); le32(out, f + 4, count); le32(out, f + 8, size.toLong())
        le32(out, f + 12, 0x20060623); out[f + 16] = id.toByte()
        le16(out, f + 18, Gen4SaveFile.crc16(out, off, size - 20))
    }

    private fun demoGen4Game(layout: Gen4Layout): Gen4GameData = Gen4GameData(
        species = List(494) { speciesNamesPlatinum[it]?.uppercase() ?: "" },
        moveNames = List(468) { moveDataPlatinum[it]?.name?.uppercase() ?: "" },
        items = List(537) { itemNamesHeartGold[it]?.uppercase() ?: "" },
        abilityNames = List(124) { if (it == 65) "OVERGROW" else if (it == 34) "CHLOROPHYLL" else "ABILITY $it" },
        personal = List(494) { s ->
            if (s == 0) null else ByteArray(0x2C).also { r ->
                for (i in 0 until 6) r[i] = (40 + s % 60 + i * 5).toByte()
                r[0x10] = 127; r[0x13] = 0; r[0x16] = 65; r[0x17] = 34; r[0x1C] = 1
            }
        },
        levelUp = List(494) { listOf(1 to 33, 7 to 45, 20 to 22) },
        preEvolution = IntArray(494),
        tmMoves = IntArray(100) { 264 + it },
        movePp = IntArray(468) { if (it == 0) 0 else 20 },
        itemPockets = IntArray(537) { -1 }.also { it[17] = 1; it[234] = 0; it[233] = 0; it[229] = 0; it[155] = 4; it[137] = 5 },
        evolutions = List(494) { s -> when (s) { 64 -> listOf(Triple(5, 0, 65)); 95 -> listOf(Triple(6, 233, 208)); else -> emptyList() } },
        layout = layout,
    )

    // ---- Synthetic Gen 5 Save (Black / White) ----

    private fun syntheticGen5Save(national: Boolean = true, layout: Gen5Layout = Gen5Layout.BW): ByteArray {
        val l = layout
        val out = ByteArray(Gen5Layout.FILE_SIZE)
        for (b in 0 until Gen5Layout.BOXES) {
            val name = "BOX ${b + 1}"
            name.forEachIndexed { i, c -> le16(out, 4 + 0x28 * b + i * 2, c.code) }
            le16(out, 4 + 0x28 * b + name.length * 2, 0xFFFF)
        }
        out[0x3DD] = Gen5Layout.BOXES.toByte()
        for (b in 0 until Gen5Layout.BOXES) for (s in 0 until Gen5Layout.BOX_SLOTS) {
            Gen4BoxMon.emptyRecord().copyInto(out, Gen5Layout.FIRST_BOX + b * Gen5Layout.BOX_STRIDE + s * 0x88)
        }
        listOf(495 to 5, 498 to 12, 501 to 18, 570 to 30).forEachIndexed { i, (species, level) ->
            val n = ByteArray(128)
            le16(n, 0, species); le32(n, 4, 0x1234_5678L); le32(n, 8, gen3ExperienceTables[0][level].toLong())
            n[0x20 + 0x19] = (i * 3).toByte()
            "HILBERT".forEachIndexed { k, c -> le16(n, 96 + k * 2, c.code) }
            le16(n, 96 + 14, 0xFFFF)
            for (k in 0 until 11) le16(n, 64 + k * 2, 0xFFFF)
            n[96 + 0x1C] = level.toByte()
            le16(n, 0x20, 33); n[0x20 + 8] = 30
            Gen4BoxMon.build(0x1000L + i * 977, n).copyInto(out, Gen5Layout.FIRST_BOX + i * 0x88)
        }
        le32(out, Gen5Layout.PARTY + 4, 0)
        le32(out, l.money, 23_456)
        le16(out, Gen5Layout.TRAINER + 0x24, 12); out[Gen5Layout.TRAINER + 0x26] = 34
        "Hilbert".forEachIndexed { i, c -> le16(out, Gen5Layout.TRAINER + 4 + i * 2, c.code) }
        le16(out, Gen5Layout.TRAINER + 4 + 14, 0xFFFF)
        out[Gen5Layout.TRAINER + 0x1E] = 2
        le32(out, l.dex, Gen5Layout.DEX_MAGIC)
        le32(out, l.dex + 4, if (national) 1 else 0)
        le32(out, l.footerMagic, Gen5Layout.MAGIC)
        le16(out, l.checksumsCrc, Gen4SaveFile.crc16(out, l.checksums, l.checksumsLen))
        val file = (Gen5SaveFile.parse(out) as Gen5SaveFile.Parsed.Ok).save
        val ed = Gen5SaveEditor(file, demoGen5Game(layout = layout))
        ed.move(MonRef.Pc(BoxSlot(0, 3)), MonRef.Party(0))
        ed.move(MonRef.Pc(BoxSlot(0, 2)), MonRef.Party(1))
        ed.registerOwned()
        return ed.build()
    }

    private fun demoGen5Game(language: Int = 2, layout: Gen5Layout = Gen5Layout.BW): Gen5GameData = Gen5GameData(
        species = List(650) { speciesNamesBlack[it]?.uppercase() ?: "" },
        moveNames = List(560) { moveDataBlack[it]?.name ?: "" },
        items = List(639) { itemNamesBlack[it] ?: "" },
        abilityNames = emptyList(),
        personal = List(650) { s -> if (s == 0) null else ByteArray(0x3C).also { r -> for (i in 0 until 6) r[i] = 60; r[0x12] = 127 } },
        gameLanguage = language,
        layout = layout,
        levelUp = List(650) { listOf(1 to 33, 1 to 10, 7 to 45, 13 to 22) },
        movePp = IntArray(560) { if (it == 0) 0 else 20 },
        itemPockets = IntArray(639) { i ->
            when (i) {
                in 1..16, 81 -> 0
                in 17..54 -> 1
                in 328..425, in 618..620 -> 2
                in 149..212 -> 3
                437, 450 -> 4
                else -> -1
            }
        },
        regional = IntArray(650) { if (it >= 494) it - 494 else -1 },
    )

    private fun le16(b: ByteArray, o: Int, v: Int) { b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte() }
    private fun le32(b: ByteArray, o: Int, v: Long) { for (i in 0 until 4) b[o + i] = (v shr (8 * i)).toByte() }
    private fun rd32(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xFF) or
            ((b[o + 1].toLong() and 0xFF) shl 8) or
            ((b[o + 2].toLong() and 0xFF) shl 16) or
            ((b[o + 3].toLong() and 0xFF) shl 24)
}
