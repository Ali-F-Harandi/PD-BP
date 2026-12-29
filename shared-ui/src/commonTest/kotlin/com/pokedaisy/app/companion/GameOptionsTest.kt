package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.data.*
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okio.FileSystem
import okio.SYSTEM
import okio.use

class GameOptionsTest {
    /** The English DS carts sold in Europe and US Platinum rev 0: the US cart's code. */
    private val SAME_CODE = listOf("CPUE" to 0, "CPUE" to 10, "IPKE" to 10, "IPGE" to 10)

    private val sites = listOf(ReusableTms.Site(0x08001000L, ByteArray(16)))
    private val text = InstantText.Patch(listOf(InstantText.Write(0x08002000L, byteArrayOf(1), byteArrayOf(2))))
    private class Core : RomOptionPatcher {
        val active = mutableSetOf<Long>()
        var resets = 0
        var duringPatch: () -> Unit = {}
        override fun unpatch() { resets++; active.clear() }
        override fun patch(expectAt: Long, expect: ByteArray, at: Long, value: ByteArray): Boolean {
            active += at; duringPatch(); return true
        }
    }

    @Test fun uiChangesWaitForTheFrameAndInputSettingsNeverRepatch() {
        val core = Core()
        val options = GameOptions(core, { true })
        try {
            options.setReusableTms(sites, true); options.setInstantText(text, true)
            assertTrue(core.active.isEmpty())
            assertEquals(GameOptionPatches.Result(true, true), options.tick())
            assertEquals(setOf(sites.single().branch, text.writes.single().addr), core.active)
            options.autoRun = true; options.runIndoors = true; options.wildEncounters = 0
            assertFalse(options.dirty); assertNull(options.tick()); assertEquals(1, core.resets)
            var indoor = false; var keep = -1
            val step = { run: Boolean, wild: Int -> indoor = run; keep = wild; GameField.AVATAR }
            assertEquals(GameField.AVATAR, options.fieldState(step))
            assertTrue(indoor); assertEquals(100, keep) // Unknown wild switch must retain the game's encounters.
            options.fieldState(step, indoorsSupported = false, wildKnown = true)
            assertFalse(indoor); assertEquals(0, keep)
            options.wildEncounters = 17; options.fieldState(step, wildKnown = true)
            assertEquals(100, keep)
        } finally { options.close() }
    }

    @Test fun aGameBoyBattleHoldsEveryExpShareChangeUntilItEnds() {
        val core = Core()
        val options = GameOptions(core, { true })
        val modern = listOf(InstantText.Write(0x3E000L, byteArrayOf(0), byteArrayOf(0xC9.toByte())))
        val exp = ExpShare.Found(0xD058L, full = listOf(InstantText.Write(0x3E100L, byteArrayOf(0), byteArrayOf(1))), width = 1, modern = modern)
        try {
            options.setExpShare(exp, ExpShare.Mode.MODERN)
            assertTrue(options.tick()!!.full)
            assertEquals(setOf(0x3E000L), core.active)
            // MODERN's line may be waiting for A: turning it off mid-battle waits.
            options.gbBattleSeen(true)
            options.setExpShare(exp, ExpShare.Mode.OFF)
            assertNull(options.tick()); assertTrue(options.dirty); assertEquals(setOf(0x3E000L), core.active)
            // The same bytes again (a settings refresh) aren't a change; another option still goes in.
            options.setExpShare(exp, ExpShare.Mode.MODERN); options.setInstantText(text, true)
            assertNotNull(options.tick()); assertEquals(setOf(0x3E000L, text.writes.single().addr), core.active)
            options.setExpShare(exp, ExpShare.Mode.OFF)
            assertNull(options.tick())
            options.gbBattleSeen(false)
            assertFalse(options.tick()!!.full); assertEquals(setOf(text.writes.single().addr), core.active)
        } finally { options.close() }
    }

    @Test fun modernOnTheGbaNeverMarksTheParty() {
        val core = Core()
        val options = GameOptions(core, { true })
        val modern = listOf(InstantText.Write(0x08000100L, byteArrayOf(0), byteArrayOf(1)))
        val exp = ExpShare.Found(0x020243FEL, full = listOf(InstantText.Write(0x08000200L, byteArrayOf(0), byteArrayOf(1))), modern = modern)
        try {
            options.observe(SnapshotView(connected = true, party = List(5) { MonView(1, "test", 5, 10, 10, "", emptyList(), null) }))
            for ((mode, marked) in listOf(ExpShare.Mode.MODERN to 0, ExpShare.Mode.FULL to 1, ExpShare.Mode.SPLIT to 1, ExpShare.Mode.OFF to 0)) {
                var writes = 0
                options.setExpShare(exp, mode)
                options.markExp({ _, n -> ByteArray(n) }, { _, _ -> writes++; true })
                assertEquals(marked, writes, mode.name)
            }
        } finally { options.close() }
    }

    @Test fun settingsUpdatePreservesTheHostsIndoorsSupportAndEncounterRates() {
        val prefs = Prefs(PrefsCompanionSettingsTest.Store()).apply {
            autoRun = true
            runIndoors = true
            wildEncounters = 0
        }
        val settings = PrefsCompanionSettingsTest.Settings(prefs)

        val options = GameOptions(Core(), { true })
        try {
            options.settingsChanged(settings, runIndoorsSupported = false)
            assertTrue(options.autoRun)
            options.fieldState({ indoors, wild ->
                assertFalse(indoors)
                assertEquals(0, wild)
                GameField.AVATAR
            }, wildKnown = true)
            options.settingsChanged(settings)
            assertTrue(options.runIndoors)
        } finally { options.close() }
    }

    @Test fun disablingAndClosingRestoreTheCoreOnlyOnceAndRestartReapplies() {
        val core = Core(); var allowed = false
        val options = GameOptions(core, { allowed })
        options.setReusableTms(sites, true)
        assertNull(options.tick()); assertTrue(core.active.isEmpty())
        allowed = true; options.tick(); assertTrue(core.active.isNotEmpty())
        allowed = false; options.tick(); assertTrue(core.active.isEmpty())
        val resets = core.resets
        assertNull(options.tick()); assertEquals(resets, core.resets)
        allowed = true; options.tick()
        core.active.clear(); options.coreStarted(); options.tick()
        assertEquals(setOf(sites.single().branch), core.active)
        options.close(); val closedResets = core.resets
        options.setInstantText(text, true); options.close()
        assertNull(options.tick()); assertEquals(closedResets, core.resets)
        assertEquals(0, options.fieldState({ _, _ -> error("closed core") }))
    }

    @Test fun anUpdateDuringPatchingRemainsPendingForTheNextFrame() {
        val core = Core(); val options = GameOptions(core, { true })
        try {
            options.setReusableTms(sites, true)
            core.duringPatch = { options.setInstantText(text, true) }
            assertEquals(GameOptionPatches.Result(true, false), options.tick())
            assertTrue(options.dirty)
            core.duringPatch = {}
            assertEquals(GameOptionPatches.Result(true, true), options.tick())
            assertFalse(options.dirty)
        } finally { options.close() }
    }

    @Test fun cancelledDiscoveryCannotPublishIntoAClosedGame() = runBlocking {
        val queue = Channel<Runnable>(Channel.UNLIMITED)
        val dispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) { check(queue.trySend(block).isSuccess) }
        }
        val file = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-options-${Random.nextLong().toULong()}.gba"
        FileSystem.SYSTEM.sink(file).use { it.write(okio.Buffer().write(ByteArray(65536)), 65536) }
        val core = Core(); val options = GameOptions(core, { true }, dispatcher)
        try {
            var published = false
            options.start(file, { _, _ -> published = true; true }, { published = true })
            val publication = withTimeout(10_000) { queue.receive() }
            options.close()
            publication.run()
            assertFalse(published); assertTrue(core.active.isEmpty())
            assertEquals(GameOptions.Discovery(), options.discovery)
        } finally { options.close(); FileSystem.SYSTEM.delete(file) }
    }

    /** TEXT CLICK is ON until the player turns it off, also when that was before the ROM was read. */
    @Test fun textClickOffIsPatchedInAndBackOutAgain() = runBlocking {
        val file = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-options-${Random.nextLong().toULong()}.gbc"
        val rom = ByteArray(0x8000)
        rom[0x104] = 0xCE.toByte(); rom[0x105] = 0xED.toByte()
        // Gen 2's PromptButton (TextClickTest).
        intArrayOf(0xFA, 0xDC, 0xC2, 0xA7, 0x20, 0x0E, 0xCD, 0xC5, 0x0A, 0xD5, 0x11, 8, 0, 0xCD, 0xB6, 0x3C, 0xD1, 0xC9, 0x0E, 0x41, 0xC3, 0x41, 4)
            .forEachIndexed { i, v -> rom[0xAAF + i] = v.toByte() }
        FileSystem.SYSTEM.sink(file).use { it.write(okio.Buffer().write(rom), rom.size.toLong()) }
        val core = Core(); val options = GameOptions(core, { true }, Dispatchers.Unconfined)
        try {
            assertFalse(options.textClickSupported)
            options.setTextClick(false)
            val ready = CompletableDeferred<Unit>()
            options.start(file, { _, _ -> false }, { ready.complete(Unit) }, gameBoy = true)
            withTimeout(10_000) { ready.await() }
            assertTrue(options.textClickSupported)
            assertTrue(options.tick()!!.click); assertEquals(setOf(0x10000ABCL), core.active)
            options.setTextClick(true); assertFalse(options.tick()!!.click); assertTrue(core.active.isEmpty())
        } finally { options.close(); FileSystem.SYSTEM.delete(file) }
    }

    @Test fun retiringForAnEngineOwnedCoreNeverUnpatchesOnTheClosingThread() {
        val core = Core()
        val options = GameOptions(core, { true })
        options.setReusableTms(sites, true); options.tick()
        val resets = core.resets
        options.close(restorePatches = false)
        assertEquals(resets, core.resets)
        assertEquals(setOf(sites.single().branch), core.active)
        assertNull(options.tick())
        assertFalse(options.dirty)
    }
    @Test fun upstreamOptionsShareFrameBoundaryAndDoNotEraseExistingPatches() {
        val core = Core(); val options = GameOptions(core, { true })
        val hm = HmFree.Patch(listOf(InstantText.Write(0x08003000, ByteArray(4), ByteArray(4))))
        val full = ExpShare.Found(0x02000000, listOf(InstantText.Write(0x08004000, ByteArray(4), ByteArray(4))))
        val cap = LevelCap.Found(listOf(LevelCap.Site(0x08005000, ByteArray(4), true)))
        try {
            options.setReusableTms(sites, true); options.setInstantText(text, true)
            options.setHmFree(hm, true); options.setFullExp(full, true); options.setLevelCap(cap, 20)
            assertTrue(core.active.isEmpty())
            assertEquals(GameOptionPatches.Result(true, true, true, true, true), options.tick())
            options.setInstantText(text, false); options.setHmFree(hm, false)
            assertTrue(0x08003000L in core.active) // UI writes wait for the next frame.
            assertEquals(GameOptionPatches.Result(true, false, false, true, true), options.tick())
            assertEquals(setOf(sites.single().branch, 0x08004000L, 0x08005000L), core.active)
            options.setLevelCap(cap, 100)
            assertEquals(GameOptionPatches.Result(true, false, false, true, false), options.tick())
            options.close(); assertTrue(core.active.isEmpty())
        } finally { options.close() }
    }

    @Test fun expPartyPolicyIsSharedAndRetiredReadsCannotTouchTheCore() {
        val core = Core(); val options = GameOptions(core, { true })
        val metadata = ExpShare.Found(0x02001000, emptyList())
        val mon = MonView(1, "test", 5, 10, 10, "", emptyList(), null)
        var reads = 0; val writes = mutableListOf<ByteArray>()
        val read = { _: Long, _: Int -> reads++; byteArrayOf(0, 0) }
        val write = { address: Long, bytes: ByteArray -> assertEquals(metadata.sentPokes, address); writes += bytes; true }
        try {
            options.setExpShare(metadata, ExpShare.Mode.SPLIT)
            options.observe(SnapshotView(connected = true, party = listOf(mon, mon.copy(isEgg = true), mon)))
            options.markExp(read, write)
            assertEquals(1, reads); assertContentEquals(byteArrayOf(5, 5), writes.single())
            options.observe(SnapshotView(connected = false)); options.markExp(read, write)
            assertEquals(1, reads)
            options.close(); options.markExp(read, write); assertEquals(1, reads)
        } finally { options.close() }
    }

    @Test fun aDsGamesExpShareComesFromTheHostAndItsNativeSideMarksIt() {
        val core = Core(); val options = GameOptions(core, { true })
        val ds = ExpShare.Found(0, emptyList(), ds = true)
        val mon = MonView(1, "test", 5, 10, 10, "", emptyList(), null)
        var reads = 0
        val read = { _: Long, _: Int -> reads++; byteArrayOf(0, 0) }
        try {
            options.setExpFound(ds)
            assertSame(ds, options.discovery.exp)
            options.setExpShare(options.discovery.exp, ExpShare.Mode.FULL)
            options.observe(SnapshotView(connected = true, party = listOf(mon, mon.copy(isEgg = true), mon)))
            assertEquals(ExpShare.Mode.FULL.id, options.dsExpShareMode); assertEquals(5, options.expSharePartyMask)
            options.markExp(read) { _, _ -> fail("a DS game's party is marked natively") }
            assertEquals(0, reads)
            // MODERN goes to the native side where the cart has it, else as FULL EXP.
            options.setExpShare(ds, ExpShare.Mode.MODERN); assertEquals(ExpShare.Mode.FULL.id, options.dsExpShareMode)
            options.setExpShare(ExpShare.Found(0, emptyList(), ds = true, modern = emptyList()), ExpShare.Mode.MODERN)
            assertEquals(ExpShare.Mode.MODERN.id, options.dsExpShareMode)
            options.setExpShare(ds, ExpShare.Mode.OFF); assertEquals(0, options.dsExpShareMode)
            // A GBA game's (or none) never reaches the native DS call.
            options.setExpShare(ExpShare.Found(0x02001000, emptyList()), ExpShare.Mode.SPLIT); assertEquals(0, options.dsExpShareMode)
        } finally { options.close() }
    }

    @Test fun lateLevelCapWorkerCannotPublishAfterRetirement() = runBlocking {
        val queue = Channel<Runnable>(Channel.UNLIMITED)
        val dispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) { check(queue.trySend(block).isSuccess) }
        }
        val core = Core()
        val options = GameOptions(core, { true }, dispatcher,
            capLookup = { LevelCap.Cap(20, "boss") }, bossesLookup = { true })
        val cap = LevelCap.Found(listOf(LevelCap.Site(0x08005000, ByteArray(4), true)))
        try {
            options.setLevelCapEnabled(true); options.setLevelCap(cap, 20)
            options.observe(SnapshotView(connected = true))
            val publication = withTimeout(10_000) { queue.receive() }
            options.close(); publication.run()
            assertNull(options.levelCapNow); assertNull(options.tick()); assertTrue(core.active.isEmpty())
        } finally { options.close() }
    }

    @Test fun currentLevelCapWorkerPublishesAndDisablingRemovesItsPatch() = runBlocking {
        val queue = Channel<Runnable>(Channel.UNLIMITED)
        val dispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) { check(queue.trySend(block).isSuccess) }
        }
        val core = Core()
        val options = GameOptions(core, { true }, dispatcher,
            capLookup = { LevelCap.Cap(30, "boss") }, bossesLookup = { true })
        val cap = LevelCap.Found(listOf(LevelCap.Site(0x08005000, ByteArray(4), true)))
        try {
            options.setLevelCapEnabled(true); options.setLevelCap(cap, 20)
            options.observe(SnapshotView(connected = true))
            withTimeout(10_000) { queue.receive() }.run()
            assertEquals(LevelCap.Cap(30, "boss"), options.levelCapNow)
            assertEquals(GameOptionPatches.Result(false, false, false, false, true), options.tick())
            assertEquals(setOf(0x08005000L), core.active)
            options.setLevelCapEnabled(false); options.tick(); assertTrue(core.active.isEmpty())
        } finally { options.close() }
    }

    @Test fun aDsGamesLevelCapGoesToItsNativeSideNotTheRom() = runBlocking {
        val queue = Channel<Runnable>(Channel.UNLIMITED)
        val dispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) { check(queue.trySend(block).isSuccess) }
        }
        val core = Core()
        val options = GameOptions(core, { true }, dispatcher,
            capLookup = { LevelCap.Cap(24, "boss") }, bossesLookup = { true })
        try {
            assertEquals(null, LevelCap.dsFind("CPUE", 1, hack = true))
            for ((code, rev) in SAME_CODE) assertTrue(LevelCap.dsFind(code, rev, hack = false)?.ds == true)
            assertEquals(null, LevelCap.dsFind("CPUE", 0, hack = true))
            val ds = LevelCap.dsFind("IPKE", 0, hack = false)!!
            options.setLevelCapFound(ds)
            assertSame(ds, options.discovery.cap)
            options.setLevelCapEnabled(true)
            options.observe(SnapshotView(connected = true))
            withTimeout(10_000) { queue.receive() }.run()
            assertTrue(options.levelCapSupported)
            assertEquals(24, options.dsLevelCap)
            // Nothing written into the ROM: the battle's code is patched natively.
            options.tick(); assertTrue(core.active.isEmpty())
            options.setLevelCapEnabled(false); assertEquals(0, options.dsLevelCap)
            // A GBA game's cap never reaches the native DS call.
            options.setLevelCapEnabled(true)
            options.setLevelCap(LevelCap.Found(listOf(LevelCap.Site(0x08005000, ByteArray(4), true))), 24)
            assertEquals(0, options.dsLevelCap)
        } finally { options.close() }
    }

    @Test fun aDsCartsAlwaysCatchIsTheNativeSidesAndLeavesTheRomAlone() {
        assertFalse(AlwaysCatch.dsFind("IREO", 0, hack = true))
        for ((code, rev) in SAME_CODE) assertTrue(AlwaysCatch.dsFind(code, rev, hack = false))
        assertFalse(AlwaysCatch.dsFind("IPKD", 0, hack = false))   // other languages: not yet
        assertTrue(AlwaysCatch.dsFind("CPUE", 1, hack = false))
        for (code in listOf("IPKE", "IPGE", "IRBO", "IRAO", "IREO", "IRDO")) assertTrue(AlwaysCatch.dsFind(code, 0, hack = false))
        // Boundless Black 2: only the builds it was tried on.
        assertTrue(AlwaysCatch.dsFind("IMWE", 0, hack = false, boundless = BoundlessBlack2.V1_0_9))
        assertTrue(AlwaysCatch.dsFind("IMWE", 0, hack = false, boundless = BoundlessBlack2.DEFINITIVE))
        assertTrue(AlwaysCatch.dsFind("IMWE", 0, hack = false, boundless = BoundlessBlack2.V1_1_0))
        assertFalse(AlwaysCatch.dsFind("IMWE", 0, hack = false, boundless = BoundlessBlack2.V1_0_10))
        assertFalse(AlwaysCatch.dsFind("IMWE", 0, hack = false))
        val core = Core()
        val options = GameOptions(core, { true })
        try {
            assertFalse(options.alwaysCatchSupported)
            options.setDsCatchFound(true)
            assertTrue(options.alwaysCatchSupported)
            assertFalse(options.dsAlwaysCatch)
            options.setAlwaysCatch(true)
            assertTrue(options.dsAlwaysCatch); assertTrue(options.alwaysCatchActive)
            // Nothing written into the ROM: the battle's code is patched natively.
            options.tick(); assertTrue(core.active.isEmpty())
            options.setAlwaysCatch(false); assertFalse(options.dsAlwaysCatch)
        } finally { options.close() }
    }

    @Test fun aGen5CartsLowHpBeepOffIsTheNativeSidesAndLeavesTheRomAlone() {
        assertFalse(QuietPatches.dsBeepFind("IREO", 0, hack = true))
        for ((code, rev) in SAME_CODE) assertTrue(QuietPatches.dsBeepFind(code, rev, hack = false))
        assertTrue(QuietPatches.dsBeepFind("CPUE", 1, hack = false))
        for (code in listOf("IPKE", "IPGE", "IRBO", "IRAO", "IREO", "IRDO")) assertTrue(QuietPatches.dsBeepFind(code, 0, hack = false))
        for (b in listOf(BoundlessBlack2.V1_0_9, BoundlessBlack2.DEFINITIVE, BoundlessBlack2.V1_1_0))
            assertTrue(QuietPatches.dsBeepFind("IMWE", 0, hack = false, boundless = b))
        assertFalse(QuietPatches.dsBeepFind("IMWE", 0, hack = false, boundless = BoundlessBlack2.V1_0_8))
        val core = Core()
        val options = GameOptions(core, { true })
        try {
            assertFalse(options.lowHpBeepSupported)
            options.setDsQuietFound(true)
            assertTrue(options.lowHpBeepSupported)
            options.setQuietOptions(beep = true, poison = true); assertFalse(options.dsLowHpQuiet)
            options.setQuietOptions(beep = false, poison = true); assertTrue(options.dsLowHpQuiet)
            assertFalse(options.fieldPoisonSupported)   // Gen 5 has no field poison damage
            // Nothing written into the ROM: the battle's code is patched natively.
            options.tick(); assertTrue(core.active.isEmpty())
            options.setQuietOptions(beep = true, poison = true); assertFalse(options.dsLowHpQuiet)
        } finally { options.close() }
    }

    @Test fun aDsCartsEasyFishingIsTheNativeSidesAndLeavesTheRomAlone() {
        assertFalse(EasyFishing.dsFind("IREO", 0, hack = true))
        for ((code, rev) in SAME_CODE) assertTrue(EasyFishing.dsFind(code, rev, hack = false))
        assertFalse(EasyFishing.dsFind("IPKD", 0, hack = false))   // other languages: not yet
        assertFalse(EasyFishing.dsFind("IPKE", 0, hack = true))
        assertTrue(EasyFishing.dsFind("CPUE", 1, hack = false))
        for (code in listOf("IPKE", "IPGE", "IRBO", "IRAO", "IREO", "IRDO")) assertTrue(EasyFishing.dsFind(code, 0, hack = false))
        val core = Core()
        val options = GameOptions(core, { true })
        try {
            assertFalse(options.easyFishingSupported)
            options.setDsFishFound(true)
            assertTrue(options.easyFishingSupported)
            options.setEasyFishing(false); assertFalse(options.dsEasyFishing)
            options.setEasyFishing(true); assertTrue(options.dsEasyFishing)
            // Nothing written into the ROM: the field's code is patched natively.
            options.tick(); assertTrue(core.active.isEmpty())
            options.setEasyFishing(false); assertFalse(options.dsEasyFishing)
        } finally { options.close() }
        assertFalse(options.dsEasyFishing)
    }

    @Test fun aGen4CartsFieldPoisonOffIsTheNativeSidesAndLeavesTheRomAlone() {
        assertFalse(QuietPatches.dsPoisonFind("IPKE", 0, hack = true))
        assertFalse(QuietPatches.dsPoisonFind("IREO", 0, hack = false))   // Gen 5: no field poison damage
        for ((code, rev) in SAME_CODE) assertTrue(QuietPatches.dsPoisonFind(code, rev, hack = false))
        for ((code, rev) in listOf("CPUE" to 1, "IPKE" to 0, "IPGE" to 0)) assertTrue(QuietPatches.dsPoisonFind(code, rev, hack = false))
        val core = Core()
        val options = GameOptions(core, { true })
        try {
            assertFalse(options.fieldPoisonSupported)
            options.setDsPoisonFound(true)
            assertTrue(options.fieldPoisonSupported)
            options.setQuietOptions(beep = true, poison = true); assertFalse(options.dsFieldPoisonQuiet)
            options.setQuietOptions(beep = true, poison = false); assertTrue(options.dsFieldPoisonQuiet)
            assertFalse(options.dsLowHpQuiet)   // the beep's own switch
            // Nothing written into the ROM: the field's code is patched natively.
            options.tick(); assertTrue(core.active.isEmpty())
            options.setQuietOptions(beep = true, poison = true); assertFalse(options.dsFieldPoisonQuiet)
        } finally { options.close() }
    }

    @Test fun retiredOptionsCannotClearTheCurrentGamesHmPolicy() {
        val old = GameOptions(Core(), { true }); old.close()
        val current = GameOptions(Core(), { true })
        val hm = HmFree.Patch(listOf(InstantText.Write(0x08003000, ByteArray(4), ByteArray(4))))
        try {
            current.setHmFree(hm, true); assertTrue(HmFree.active)
            old.setHmFree(hm, true); old.resetMetadata(); old.close()
            assertTrue(HmFree.active)
        } finally { current.close() }
        assertFalse(HmFree.active)
    }

    @Test fun aGameWithoutASwitchHasItsWildGatePatchedOnlyWhileOff() {
        val core = Core()
        val options = GameOptions(core, { true })
        val old = activeNativeConfig
        try {
            assertFalse(options.wildGateFound)
            // The gate comes from the running game's config, with a sample read through it.
            activeNativeConfig = NATIVE_MONOMYTH_V1_1
            options.observe(SnapshotView(connected = true))
            assertTrue(options.wildGateFound)
            assertFalse(options.tick()!!.wild); assertTrue(core.active.isEmpty())   // ON: the game's own code
            assertFalse(options.dirty)
            options.wildEncounters = 0
            assertTrue(options.dirty)
            assertTrue(options.tick()!!.wild); assertEquals(setOf(NATIVE_MONOMYTH_V1_1.wildGate), core.active)
            assertNull(options.tick())
            options.wildEncounters = 100
            assertFalse(options.tick()!!.wild); assertTrue(core.active.isEmpty())
            // Another game's sample with no gate: nothing left to patch.
            activeNativeConfig = NATIVE_EMERALD
            options.observe(SnapshotView(connected = true)); options.wildEncounters = 0
            assertFalse(options.wildGateFound); assertFalse(options.dirty)
        } finally { activeNativeConfig = old; options.close() }
    }

    /** A hack that checks its own code ([GuardedCode]): what would change it isn't offered, the rest is. */
    @Test fun optionsInsideCodeTheGameChecksAreDropped() {
        fun patch(at: Long) = InstantText.Patch(listOf(InstantText.Write(at, ByteArray(4), ByteArray(4))))
        val found = GameOptions.Discovery(text = patch(0x08001000L), catchAll = patch(0x08002010L), fish = patch(0x08002100L),
            wildGate = patch(0x08001FFEL), quiet = QuietPatches.Found(patch(0x08002020L), patch(0x08003000L)))
        val kept = found.outside(listOf(0x08002000L until 0x08002100L))
        assertNull(kept.catchAll); assertNull(kept.wildGate); assertNull(kept.quiet!!.beep)
        assertEquals(found.text, kept.text); assertEquals(found.fish, kept.fish); assertEquals(found.quiet!!.poison, kept.quiet!!.poison)
        assertEquals(found, found.outside(emptyList()))
    }

    @Test fun aWildGateOverrideStillTracksOtherSettingsAndCoreRestarts() {
        val core = Core()
        val options = GameOptions(core, { true })
        try {
            options.useWildGate(0x080B41ECL)
            options.wildEncounters = 0
            assertTrue(options.tick()!!.wild)
            assertFalse(options.dirty)
            options.setInstantText(text, true)
            assertTrue(options.dirty)
            assertTrue(options.tick()!!.text)
            assertFalse(options.dirty)
            assertNull(options.tick())
            options.coreStarted()
            assertTrue(options.dirty)
            assertTrue(options.tick()!!.wild)
            options.wildEncounters = 100
            assertTrue(options.dirty)
            assertFalse(options.tick()!!.wild)
            assertEquals(setOf(text.writes.single().addr), core.active)
        } finally { options.close() }
    }

    @Test fun aWildGateTheRomRefusesGoesNotAvailableAndIsNotRetried() {
        var tries = 0
        val refusing = object : RomOptionPatcher {
            override fun unpatch() {}
            override fun patch(expectAt: Long, expect: ByteArray, at: Long, value: ByteArray): Boolean { tries++; return false }
        }
        val options = GameOptions(refusing, { true })
        try {
            options.useWildGate(0x080B41ECL); options.wildEncounters = 0
            assertFalse(options.tick()!!.wild)
            assertFalse(options.wildGateFound); assertFalse(options.dirty); assertNull(options.tick())
            assertEquals(1, tries)
        } finally { options.close() }
    }

}
