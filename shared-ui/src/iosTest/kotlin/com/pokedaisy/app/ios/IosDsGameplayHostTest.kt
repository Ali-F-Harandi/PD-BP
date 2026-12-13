package com.pokedaisy.app.ios

import com.pokedaisy.app.achievements.RaSession
import com.pokedaisy.app.cheats.Cheat
import com.pokedaisy.app.cheats.CheatCheck
import com.pokedaisy.app.cheats.CheatStore
import com.pokedaisy.app.cheats.DsCheats
import com.pokedaisy.app.companion.FfMode
import com.pokedaisy.app.companion.FfMusicMode
import com.pokedaisy.app.companion.GameAspect
import com.pokedaisy.app.companion.GameBattleInput
import com.pokedaisy.app.companion.GameCheats
import com.pokedaisy.app.companion.GameRuntime
import com.pokedaisy.app.companion.SharedSetting
import com.pokedaisy.app.companion.TelemetryStore
import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.data.ExpShare
import com.pokedaisy.app.companion.data.FlyResult
import com.pokedaisy.app.companion.data.FlyTargets
import com.pokedaisy.app.companion.data.GEN4_MOVE_FLY
import com.pokedaisy.app.companion.data.GameCalls
import com.pokedaisy.app.companion.data.GameField
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.ItemUseOutcome
import com.pokedaisy.app.companion.data.ItemUseResult
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.companion.data.RomOptionPatcher
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.gen4ConfigFor
import com.pokedaisy.app.companion.data.gen5ConfigFor
import com.pokedaisy.app.companion.data.gen5FlyPlace
import com.pokedaisy.app.companion.data.gen5FlySpots
import com.pokedaisy.app.core.PkApiCore
import com.pokedaisy.app.game.GameSession
import com.pokedaisy.app.game.GameViewController
import com.pokedaisy.app.game.IosFrameBuffer
import com.pokedaisy.app.game.NDS_WIDE_TABLES
import com.pokedaisy.app.game.RaClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.SYSTEM
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * PR 5 iOS host/UI-layer gameplay tests:
 * - DS PC & FLY field actions ([IosDsFieldActions]) for Gen 4 & Gen 5 (async polling, error & refusal handling)
 * - DS companion settings ([IosCompanionSettings]): DS CPU BOOST, Gen 4 Instant Text/Reusable TMs, Wild Encounters,
 *   EXPAND zoom/auto-zoom/look-around, cheatsDs, and DS FF music policy (SPED_UP / OFF only)
 * - DS scene speeds, SMART FF (including BATTLE_INPUT wait), EXP SHARE party mask, and AUTO-RUN
 * - DS Action Replay cheats store/import/validation ([GameCheats], [DsCheats], [CheatCheck])
 * - RetroAchievements NDS console ID (18), NDS RA hash, attach/unload, and cheat/modifier pause gating
 * - [IosDsShots] capturing wide `publishCpuInts` EXPAND frames cleanly
 */
private const val GEN4_MON_SIZE = 0xEC
private const val GEN5_MON_SIZE = 0xDC

class IosDsGameplayHostTest {
    private fun flyerMon(personality: Long = 0x12345678L, hasFly: Boolean = true, isEgg: Boolean = false) = MonView(
        species = 18,
        name = "PIDGEOT",
        level = 42,
        hp = 120,
        maxHp = 120,
        status = "",
        types = listOf("NORMAL", "FLYING"),
        iconAsset = null,
        moves = if (hasFly) listOf(MoveView(name = "FLY", type = "FLYING", pp = 15, power = 90, id = GEN4_MOVE_FLY, maxPp = 15)) else emptyList(),
        isEgg = isEgg,
        personality = personality,
    )

    private fun testSession(readMemory: (Long, Int) -> ByteArray = { _, len -> ByteArray(len) }): GameSession {
        val calls = object : GameCalls {
            override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
            override fun read(addr: Long, len: Int) = readMemory(addr, len)
            override fun write(addr: Long, bytes: ByteArray) = true
        }
        return GameSession(calls, { true }) { _, _ -> }
    }

    private fun u32Le(v: Long) = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 24) and 0xFF).toByte(),
    )

    /** Builds an unencrypted (flags = 3), checksum-valid Gen 4 (236 B) or Gen 5 (220 B) party mon struct for live RAM tests. */
    private fun encodeLiveDsPartyMon(
        personality: Long,
        species: Int = 18,
        move0: Int = GEN4_MOVE_FLY,
        isEgg: Boolean = false,
        size: Int = GEN4_MON_SIZE,
    ): ByteArray {
        val out = ByteArray(size)
        fun put16(dst: ByteArray, off: Int, v: Int) {
            dst[off] = (v and 0xFF).toByte()
            dst[off + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        fun put32(dst: ByteArray, off: Int, v: Long) {
            dst[off] = (v and 0xFF).toByte()
            dst[off + 1] = ((v ushr 8) and 0xFF).toByte()
            dst[off + 2] = ((v ushr 16) and 0xFF).toByte()
            dst[off + 3] = ((v ushr 24) and 0xFF).toByte()
        }
        // Standard Gen 4/5 24-entry substruct block permutation table (matching Gen4Reader.kt).
        val orders = arrayOf(
            "ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB",
            "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
            "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA",
            "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA",
        )
        val order = orders[(((personality ushr 13) and 0x1F) % 24).toInt()]
        val blocks = ByteArray(0x80)
        val offA = order.indexOf('A') * 32
        val offB = order.indexOf('B') * 32
        put16(blocks, offA, species)
        put16(blocks, offB, move0)
        if (isEgg) put32(blocks, offB + 0x10, 1L shl 30)
        var sum = 0
        for (i in 0 until 0x80 step 2) {
            sum += (blocks[i].toInt() and 0xFF) or ((blocks[i + 1].toInt() and 0xFF) shl 8)
        }
        put32(out, 0, personality)
        put16(out, 4, 3) // decrypted blocks + party fields
        put16(out, 6, sum and 0xFFFF)
        blocks.copyInto(out, 8)
        // Sane party tail at +0x88 (level=42, hp=120, maxHp=120).
        out[0x88 + 4] = 42
        put16(out, 0x88 + 6, 120)
        put16(out, 0x88 + 8, 120)
        return out
    }

    @Test
    fun dsFieldActionsRunGen4PcAndFlyWithAsyncPollingAndErrorHandling() {
        val platCfg = assertNotNull(gen4ConfigFor(GameKind.PLATINUM))
        val savePtrBase = 0x02100000L
        val bodyBase = savePtrBase + platCfg.bodyOff
        var livePartyCount = 1
        var liveSlot0 = encodeLiveDsPartyMon(personality = 0xCAFEBABEL, move0 = GEN4_MOVE_FLY, size = GEN4_MON_SIZE)
        val session = testSession { addr, len ->
            when {
                addr == platCfg.saveDataPtr && len == 4 -> u32Le(savePtrBase)
                addr == bodyBase + platCfg.partyOff && len == 8 -> ByteArray(8).also {
                    u32Le(livePartyCount.toLong()).copyInto(it, 4)
                }
                addr == bodyBase + platCfg.partyOff + 8 && len == GEN4_MON_SIZE -> liveSlot0.copyOf()
                else -> ByteArray(len)
            }
        }
        var snap = SnapshotView(
            connected = true,
            game = GameKind.PLATINUM,
            inBattle = false,
            party = listOf(flyerMon(personality = 0xCAFEBABEL)),
        )
        var handedOver = 0
        var pcUsed = 0
        var flyUsed = 0
        val posted = mutableListOf<List<Int>>()
        var nextSeq = 1
        val statusQueue = mutableListOf<Int>()
        var resultsArray: IntArray? = null

        val actions = IosDsFieldActions(
            active = { true },
            session = { session },
            snapshot = { snap },
            handedOver = { handedOver++ },
            deliver = { it() },
            pcUsed = { pcUsed++ },
            flyUsed = { flyUsed++ },
            postAction = { a, a0, a1, a2, a3 ->
                posted += listOf(a, a0, a1, a2, a3)
                nextSeq++
            },
            actionStatus = { if (statusQueue.isNotEmpty()) statusQueue.removeAt(0) else 1 },
            actionResults = { resultsArray },
            cancelNative = {},
        )

        assertTrue(actions.canPc())
        assertTrue(actions.canFly())

        // 1) PC anywhere: polls 2 pending frames (0, 0) then completes (1).
        statusQueue += listOf(0, 0, 1)
        var pcOutcome: ItemUseOutcome? = null
        actions.openPc { pcOutcome = it }
        repeat(4) { session.serviceField(gba = false, gbOnField = true) }
        assertEquals(ItemUseResult.USED, pcOutcome?.result)
        assertEquals(listOf(PkApiCore.NDS_ACTION_PC, 0, 0, 0, 0), posted.last())
        assertEquals(1, handedOver)
        assertEquals(1, pcUsed)

        // 2) PC while in battle maps NOT_NOW (status -1) to IN_BATTLE.
        snap = snap.copy(inBattle = true)
        statusQueue += listOf(-1)
        pcOutcome = null
        actions.openPc { pcOutcome = it }
        repeat(3) { session.serviceField(gba = false, gbOnField = true) }
        assertEquals(ItemUseResult.IN_BATTLE, pcOutcome?.result)
        snap = snap.copy(inBattle = false)

        // 3) PC timeout after MAX_POLL_FRAMES returns NOT_NOW without invoking pcUsed.
        repeat(IosDsFieldActions.MAX_POLL_FRAMES + 2) { statusQueue += 0 }
        pcOutcome = null
        actions.openPc { pcOutcome = it }
        repeat(IosDsFieldActions.MAX_POLL_FRAMES + 5) { session.serviceField(gba = false, gbOnField = true) }
        assertEquals(ItemUseResult.NOT_NOW, pcOutcome?.result)
        assertEquals(1, pcUsed)
        statusQueue.clear()

        // 4) Gen 4 Platinum FLY_CHECK (flagsOff < 0 -> uses res[2+i] unlocked flags) + FLY.
        assertTrue(platCfg.flagsOff < 0)
        statusQueue += listOf(0, 1)
        // res[1] = 0 (OK), res[2] = 1 (spot 1 open), res[3] = 0, res[4] = 1 (spot 3 open).
        resultsArray = IntArray(2 + platCfg.flySpots.size).apply {
            this[1] = 0
            this[2] = 1
            this[4] = 1
        }
        var flyTargets: FlyTargets? = null
        actions.targets { flyTargets = it }
        repeat(4) { session.serviceField(gba = false, gbOnField = true) }
        val targets = assertNotNull(flyTargets)
        assertEquals(FlyResult.OK, targets.result)
        assertEquals(listOf(1, 3), targets.destinations)
        assertEquals(0, targets.flyerSlot)
        assertEquals(0xCAFEBABEL, targets.flyerPersonality)
        assertEquals(listOf(PkApiCore.NDS_ACTION_FLY_CHECK, platCfg.flySpots.size, 0, 0, 0), posted.last())

        // Fly to spot 1 -> validates live party RAM and posts NDS_ACTION_FLY with (slot, mapHeader, x, z).
        statusQueue += listOf(1)
        var flyResult: FlyResult? = null
        actions.fly(1, targets) { flyResult = it }
        repeat(3) { session.serviceField(gba = false, gbOnField = true) }
        assertEquals(FlyResult.OK, flyResult)
        val spot0 = platCfg.flySpots[0]
        assertEquals(listOf(PkApiCore.NDS_ACTION_FLY, 0, spot0.mapHeader, spot0.x, spot0.z), posted.last())
        assertEquals(1, flyUsed)

        // Flyer moved / missing in snapshot -> NO_FLYER without posting native action.
        val postCountBefore = posted.size
        livePartyCount = 1
        liveSlot0 = encodeLiveDsPartyMon(personality = 0x11111111L, move0 = 33, size = GEN4_MON_SIZE)
        snap = snap.copy(party = listOf(flyerMon(personality = 0x11111111L, hasFly = false)))
        flyResult = null
        actions.fly(1, targets) { flyResult = it }
        assertEquals(FlyResult.NO_FLYER, flyResult)
        assertEquals(postCountBefore, posted.size)
    }

    @Test
    fun dsFieldActionsRunGen5FlyIncludingCantFlyHereRefusal() {
        val b2Cfg = assertNotNull(gen5ConfigFor(GameKind.BLACK2))
        val spots = gen5FlySpots(GameKind.BLACK2)
        assertTrue(spots.isNotEmpty())
        val firstSpot = spots.first { gen5FlyPlace(b2Cfg, it) >= 0 }
        val firstPlace = gen5FlyPlace(b2Cfg, firstSpot)

        // Fake Gen 5 RAM: saveControlPtr -> sc -> bs -> img, with arrival flag bit + live flyer in party slot 0.
        val scAddr = 0x02100000L
        val bsAddr = 0x02110000L
        val imgAddr = 0x02200000L
        val flagsBase = imgAddr + b2Cfg.varsFlagsOff + b2Cfg.numVars * 2
        val flagByteOff = firstSpot.flag / 8
        val flagBit = 1 shl (firstSpot.flag % 8)
        val liveSlot0 = encodeLiveDsPartyMon(personality = 0x55AA55AAL, move0 = GEN4_MOVE_FLY, size = GEN5_MON_SIZE)
        val session = testSession { addr, len ->
            when {
                addr == b2Cfg.saveControlPtr && len == 4 -> u32Le(scAddr)
                addr == scAddr + b2Cfg.offBackupSystem && len == 4 -> u32Le(bsAddr)
                addr == bsAddr + b2Cfg.offImage && len == 4 -> u32Le(imgAddr)
                addr == imgAddr + b2Cfg.partyOff && len == 8 -> ByteArray(8).also { u32Le(1L).copyInto(it, 4) }
                addr == imgAddr + b2Cfg.partyOff + 8 && len == GEN5_MON_SIZE -> liveSlot0.copyOf()
                addr == flagsBase && len == b2Cfg.numFlags / 8 -> ByteArray(len).also {
                    it[flagByteOff] = flagBit.toByte()
                }
                else -> ByteArray(len)
            }
        }

        val snap = SnapshotView(
            connected = true,
            game = GameKind.BLACK2,
            inBattle = false,
            party = listOf(flyerMon(personality = 0x55AA55AAL)),
        )
        val posted = mutableListOf<List<Int>>()
        var resultsArray = intArrayOf(1, 0)
        var flyUsed = 0
        val actions = IosDsFieldActions(
            active = { true },
            session = { session },
            snapshot = { snap },
            handedOver = {},
            deliver = { it() },
            flyUsed = { flyUsed++ },
            postAction = { a, a0, a1, a2, a3 -> posted += listOf(a, a0, a1, a2, a3); 7 },
            actionStatus = { 1 },
            actionResults = { resultsArray },
            cancelNative = {},
        )

        assertTrue(actions.canPc())
        assertTrue(actions.canFly())

        // Gen 5 FLY_CHECK -> OK with firstSpot's place id open.
        resultsArray = intArrayOf(1, 0)
        var flyTargets: FlyTargets? = null
        actions.targets { flyTargets = it }
        repeat(3) { session.serviceField(gba = false, gbOnField = true) }
        val targets = assertNotNull(flyTargets)
        assertEquals(FlyResult.OK, targets.result)
        assertTrue(firstPlace in targets.destinations, "Expected place $firstPlace in ${targets.destinations}")
        assertEquals(listOf(PkApiCore.NDS_ACTION_FLY_CHECK, 0, 0, 0, 0), posted.last())

        // Gen 5 FLY refusal (res[1] == 0) -> CANT_FLY_HERE and no flyUsed increment.
        resultsArray = intArrayOf(1, 0)
        var flyResult: FlyResult? = null
        actions.fly(firstPlace, targets) { flyResult = it }
        repeat(3) { session.serviceField(gba = false, gbOnField = true) }
        assertEquals(FlyResult.CANT_FLY_HERE, flyResult)
        assertEquals(0, flyUsed)
        assertEquals(listOf(PkApiCore.NDS_ACTION_FLY, 0, firstSpot.mapHeader, 0, 0), posted.last())

        // Gen 5 FLY accepted (res[1] == 1) -> OK and flyUsed increments.
        resultsArray = intArrayOf(1, 1)
        flyResult = null
        actions.fly(firstPlace, targets) { flyResult = it }
        repeat(3) { session.serviceField(gba = false, gbOnField = true) }
        assertEquals(FlyResult.OK, flyResult)
        assertEquals(1, flyUsed)
    }

    @Test
    fun dsSettingsExposeCpuBoostCodeModsWildEncountersExpandAndAllFfMusicModes() {
        val prevBoost = iosPreferences.dsCpuBoost
        val prevFfMusic = iosPreferences.ffMusicMode
        val prevAspect = iosPreferences.gameAspect
        val prevZoomOnText = iosPreferences.expandZoomOnText
        val prevLookAround = iosPreferences.lookAround
        val prevGame = activeGame
        try {
            val telemetry = TelemetryStore()
            val battle = GameBattleInput(telemetry, romCode = null, romRev = 0)
            val patcher = object : RomOptionPatcher {
                override fun patch(expectAt: Long, expect: ByteArray, at: Long, value: ByteArray) = false
                override fun unpatch() {}
            }
            val runtime = GameRuntime(
                session = testSession(),
                telemetry = telemetry,
                prefs = iosPreferences,
                battle = battle,
                optionPatcher = patcher,
                optionsAllowed = { true },
            )
            val game = GameViewController("/Documents/roms/HeartGold.nds", null)
            game.setExpandedTables(NDS_WIDE_TABLES)
            game.camera.viewW = 2360
            game.camera.viewH = 1640
            val touch = IosTouchControls({ game }, { null })
            val screen = IosGameScreen(game, touch, gameBoy = false, nds = true, romCode = "IPKE")

            try {
                runtime.start("/Documents/roms/HeartGold.nds".toPath(), code = null, crc = 0x11223344L, gba = false, nds = true)
                val settings = IosCompanionSettings(
                    romPath = "/Documents/roms/HeartGold.nds",
                    romCode = "IPKE",
                    game = game,
                    onClose = {},
                    onRestart = {},
                    onDisableResume = { true },
                    onEditTouch = {},
                    readTouchStage = { null },
                    gameScreen = { screen },
                    playback = { runtime },
                    tradeSupported = { true },
                    dsHmSupported = { true },
                    quickHatchAvailable = { true },
                    nds = true,
                )

                // DS CPU BOOST, QUICK HATCH, RUNNING SHOES, DS NO HMS NEEDED, and DS TRADE EVOLUTIONS are wired.
                assertTrue(SharedSetting.DS_CPU_BOOST in settings.shownRows)
                assertTrue(SharedSetting.QUICK_HATCH in settings.shownRows)
                assertTrue(SharedSetting.RUNNING_SHOES in settings.shownRows)
                assertTrue(settings.hmFreeSupported)
                assertTrue(settings.tradeEvolutionsSupported)
                assertTrue(settings.quickHatchSupported)
                settings.setDsCpuBoost(false)
                assertEquals(false, settings.dsCpuBoost)
                assertFalse(game.ndsCpuBoost)
                settings.setDsCpuBoost(true)
                assertEquals(true, settings.dsCpuBoost)
                assertTrue(game.ndsCpuBoost)

                // Gen 4 code mods & cheatsDs.
                assertTrue(settings.instantTextSupported)
                assertTrue(settings.reusableTmsSupported)
                assertTrue(settings.cheatsDs)

                // DS wild encounters and fieldReadable unlock once native GameField.KNOWN is observed; runIndoors stays false.
                assertFalse(settings.fieldReadable)
                assertFalse(settings.wildEncountersSupported)
                runtime.fieldChanged(GameField.KNOWN or GameField.SCREEN)
                assertTrue(settings.fieldReadable)
                assertTrue(settings.wildEncountersSupported)
                assertFalse(settings.runIndoorsSupported)

                // DS EXP SHARE via ExpShare.dsFind.
                val dsExp = assertNotNull(ExpShare.dsFind("IPKE", 0, dsperate = false, hack = false))
                runtime.options.setExpFound(dsExp)
                assertTrue(settings.expShareSupported)

                // Audio policy: DS ffMusicModes includes STEADY, SPED_UP, and OFF.
                assertEquals(FfMusicMode.entries, settings.ffMusicModes)
                settings.setFfMusicMode(FfMusicMode.STEADY)
                assertEquals(FfMusicMode.STEADY, settings.ffMusicMode)
                settings.setFfMusicMode(FfMusicMode.OFF)
                assertEquals(FfMusicMode.OFF, settings.ffMusicMode)

                // EXPAND, ZOOM, AUTO ZOOM IN, LOOK AROUND.
                assertTrue(settings.wideSupported)
                assertTrue(settings.zoomSteps.isNotEmpty())
                settings.setGameAspect(GameAspect.WIDE)
                assertTrue(screen.expanded)
                assertTrue(game.expanded)
                settings.setExpandZoomOnText(false)
                assertFalse(game.camera.zoomOnText)
                settings.setLookAround(false)
                assertFalse(game.camera.lookAround)
                settings.setZoomLevel(1)
                assertEquals(1, settings.zoomLevel)

                // Gen 5 settings hide Gen 4 code mods and mark Reusable TMs as built-in.
                activeGame = GameKind.BLACK2
                val gen5Settings = IosCompanionSettings(
                    romPath = "/Documents/roms/Black2.nds",
                    romCode = "IREO",
                    game = game,
                    onClose = {},
                    onRestart = {},
                    onDisableResume = { true },
                    onEditTouch = {},
                    readTouchStage = { null },
                    playback = { runtime },
                    nds = true,
                )
                assertFalse(gen5Settings.instantTextSupported)
                assertFalse(gen5Settings.reusableTmsSupported)
                assertTrue(gen5Settings.reusableTmsBuiltIn)

                // Non-DS settings have dsCpuBoost == null and cheatsDs == false.
                val gbaSettings = IosCompanionSettings(
                    romPath = "/Documents/roms/Emerald.gba",
                    romCode = "BPEE",
                    game = null,
                    onClose = {},
                    onRestart = {},
                    onDisableResume = { true },
                    onEditTouch = {},
                    readTouchStage = { null },
                    nds = false,
                )
                assertNull(gbaSettings.dsCpuBoost)
                assertFalse(gbaSettings.cheatsDs)
            } finally {
                screen.close()
                game.close()
                runtime.close()
            }
        } finally {
            iosPreferences.dsCpuBoost = prevBoost
            iosPreferences.ffMusicMode = prevFfMusic
            iosPreferences.gameAspect = prevAspect
            iosPreferences.expandZoomOnText = prevZoomOnText
            iosPreferences.lookAround = prevLookAround
            activeGame = prevGame
        }
    }

    @Test
    fun dsSceneSpeedsSmartFfExpShareMaskAndAutoRunMatchAndroidParity() {
        val telemetry = TelemetryStore()
        val battle = GameBattleInput(telemetry, romCode = null, romRev = 0)
        val patcher = object : RomOptionPatcher {
            override fun patch(expectAt: Long, expect: ByteArray, at: Long, value: ByteArray) = false
            override fun unpatch() {}
        }
        val runtime = GameRuntime(
            session = testSession(),
            telemetry = telemetry,
            prefs = iosPreferences,
            battle = battle,
            optionPatcher = patcher,
            optionsAllowed = { true },
        )
        try {
            runtime.start("/Documents/roms/HeartGold.nds".toPath(), code = null, crc = 0x22334455L, gba = false, nds = true)
            runtime.baseSpeed = 1f
            runtime.battleSpeed = 2f
            runtime.textSpeed = 3f
            runtime.menuSpeed = 1.5f
            runtime.bikeSpeed = 2.5f
            runtime.surfSpeed = 2f

            // Scene speeds from DS field bits.
            runtime.tick(dsFieldBits = GameField.KNOWN or GameField.SCREEN)
            assertEquals(1f, runtime.speed())

            runtime.tick(dsFieldBits = GameField.KNOWN or GameField.SCREEN or GameField.AVATAR or GameField.BIKE)
            assertEquals(2.5f, runtime.speed())
            assertTrue(runtime.fieldMovesReadable)

            runtime.tick(dsFieldBits = GameField.KNOWN or GameField.SCREEN or GameField.AVATAR or GameField.SURF)
            assertEquals(2f, runtime.speed())

            runtime.tick(dsFieldBits = GameField.KNOWN or GameField.SCREEN or GameField.TEXT)
            assertEquals(3f, runtime.speed())

            runtime.tick(dsFieldBits = GameField.KNOWN or GameField.BATTLE)
            assertEquals(2f, runtime.speed())

            runtime.tick(dsFieldBits = GameField.KNOWN or GameField.MENU)
            assertEquals(1.5f, runtime.requestedSpeedNow())
            assertEquals(1f, runtime.speed(), "SMART mode slows menu speed > 1x to 1x")
            runtime.ffMode = FfMode.NORMAL
            assertEquals(1.5f, runtime.speed())

            // SMART FF slows to 1x on DS MENU and on DS BATTLE_INPUT (waiting for command input).
            runtime.fastForward = true
            runtime.ffMode = FfMode.SMART
            runtime.ffMaxSpeed = 4f
            runtime.tick(dsFieldBits = GameField.KNOWN or GameField.BATTLE)
            assertEquals(4f, runtime.speed())

            runtime.tick(dsFieldBits = GameField.KNOWN or GameField.BATTLE or GameField.BATTLE_INPUT)
            assertEquals(1f, runtime.speed(), "SMART FF must slow to 1x when DS battle awaits input")

            runtime.tick(dsFieldBits = GameField.KNOWN or GameField.MENU)
            assertEquals(1f, runtime.speed(), "SMART FF must slow to 1x on DS menu")

            // EXP SHARE party mask excludes eggs.
            val expFound = assertNotNull(ExpShare.dsFind("IPKE", 0, dsperate = false, hack = false))
            runtime.options.setExpFound(expFound)
            runtime.options.setExpShare(expFound, ExpShare.Mode.FULL)
            runtime.options.observe(
                SnapshotView(
                    connected = true,
                    game = GameKind.HEARTGOLD,
                    party = listOf(
                        flyerMon(personality = 1L, isEgg = false),
                        flyerMon(personality = 2L, isEgg = true),
                        flyerMon(personality = 3L, isEgg = false),
                    ),
                ),
            )
            assertEquals(ExpShare.Mode.FULL.id, runtime.options.dsExpShareMode)
            assertEquals(0b101, runtime.options.expSharePartyMask)

            // DS AUTO-RUN holds B on overworld movement and yields on blockers (LOCKED, BATTLE, BIKE, SURF, A held).
            runtime.options.autoRun = true
            val onFieldBits = GameField.KNOWN or GameField.SCREEN
            assertEquals(
                CoreKey.RIGHT or CoreKey.B,
                runtime.options.keys(CoreKey.RIGHT, onFieldBits, onField = true, ownAutoRun = false),
            )
            for (blocker in listOf(GameField.LOCKED, GameField.BATTLE, GameField.BIKE, GameField.SURF)) {
                assertEquals(
                    CoreKey.RIGHT,
                    runtime.options.keys(CoreKey.RIGHT, onFieldBits or blocker, onField = true, ownAutoRun = false),
                    "Auto-run must yield for DS blocker $blocker",
                )
            }
            assertEquals(
                CoreKey.RIGHT or CoreKey.A,
                runtime.options.keys(CoreKey.RIGHT or CoreKey.A, onFieldBits, onField = true, ownAutoRun = false),
            )
        } finally {
            runtime.close()
        }
    }

    @Test
    fun dsActionReplayCheatsParseImportAndValidateThroughGameCheats() {
        val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-ds-ar-${Random.nextLong().toULong()}"
        FileSystem.SYSTEM.createDirectories(dir)
        try {
            val store = CheatStore(dir / "ds.cheats")
            val submitted = mutableListOf<String>()
            val cheats = GameCheats(
                supported = true,
                openStore = { store },
                enabled = { true },
                submit = { submitted += it },
                ds = true,
            )
            cheats.start()

            // Import from a file path via import(String) must automatically pass ds = true.
            val importFile = dir / "ar-ds.cht"
            FileSystem.SYSTEM.write(importFile) {
                writeUtf8("# Master Code\n02100800 12345678\n94000130 FFFB0000\nD2000000 00000000\n")
            }
            val imported = assertNotNull(cheats.import(importFile.toString()))
            assertEquals(1, imported.added)
            assertEquals(1, cheats.list.size)
            assertFalse(cheats.list.single().enabled)

            // Enabling the AR DS cheat submits text that DsCheats.fromText encodes into word/length arrays.
            cheats.setEnabled(0, true)
            val encoded = DsCheats.fromText(submitted.last())
            assertContentEquals(intArrayOf(6), encoded.lengths)
            assertContentEquals(
                intArrayOf(0x02100800, 0x12345678, 0x94000130.toInt(), 0xFFFB0000.toInt(), 0xD2000000.toInt(), 0x00000000),
                encoded.words,
            )

            // CheatCheck with ds = true accepts 8+8 AR DS lines and rejects GBA 8:2 lines.
            assertNotNull(CheatCheck.check(Cheat("AR", listOf("02100800 12345678")), ds = true).cheat)
            assertNull(CheatCheck.check(Cheat("GBA", listOf("02000010:7F")), ds = true).cheat)

            // Adding a cheat via GameCheats persists cleanly.
            cheats.add(Cheat("Walk Speed", listOf("02100900 00000002"), enabled = true))
            assertEquals(2, cheats.list.size)
            cheats.close()
        } finally {
            FileSystem.SYSTEM.deleteRecursively(dir)
        }
    }

    @Test
    fun retroAchievementsNdsHashConsoleIdAndModifierGating() {
        val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-ds-ra-${Random.nextLong().toULong()}"
        FileSystem.SYSTEM.createDirectories(dir)
        val prevUser = iosPreferences.raUsername
        val prevToken = iosPreferences.raToken
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            // Minimal valid NDS header with ARM9, ARM7, and icon/title spans for RA hashing.
            val rom = ByteArray(0x6000)
            "POKEMON HG  ".encodeToByteArray().copyInto(rom, 0x00)
            "IPKE".encodeToByteArray().copyInto(rom, 0x0C)
            fun putU32(off: Int, v: Int) {
                rom[off] = (v and 0xFF).toByte()
                rom[off + 1] = ((v ushr 8) and 0xFF).toByte()
                rom[off + 2] = ((v ushr 16) and 0xFF).toByte()
                rom[off + 3] = ((v ushr 24) and 0xFF).toByte()
            }
            putU32(0x20, 0x4000) // ARM9 offset
            putU32(0x2C, 0x400)  // ARM9 size
            putU32(0x30, 0x4400) // ARM7 offset
            putU32(0x3C, 0x200)  // ARM7 size
            putU32(0x68, 0x4800) // Icon/title offset
            rom[0x15C] = 0x56.toByte()
            rom[0x15D] = 0xCF.toByte()
            for (i in 0 until 0x400) rom[0x4000 + i] = (i and 0xFF).toByte()
            for (i in 0 until 0x200) rom[0x4400 + i] = ((i * 3) and 0xFF).toByte()
            for (i in 0 until 0xA00) rom[0x4800 + i] = ((i * 7) and 0xFF).toByte()

            val romPath = dir / "HeartGold.nds"
            FileSystem.SYSTEM.write(romPath) { write(rom) }

            assertEquals(18, IosAchievements.consoleFor(romPath), "NDS must map to RC_CONSOLE_NINTENDO_DS (18)")
            val hash = assertNotNull(IosAchievements.hashFor(romPath))
            assertEquals(32, hash.length)
            assertEquals(RomIdentityReader.forPath(romPath).ndsRaHash(), hash)

            // Verify RaSession loads NDS hash and pauses evaluation (raIdle) when AR cheats / EXP SHARE / SHINY ODDS are on.
            var loadedHash: String? = null
            var unloaded = 0
            var doFrames = 0
            var idles = 0
            val fakeClient = object : RaClient {
                override fun initialize(callbacks: RaClient.Callbacks) = true
                override fun raUserAgentClause() = "rcheevos/test"
                override fun raLoginWithPassword(user: String, password: String) {}
                override fun raLoginWithToken(user: String, token: String) {}
                override fun raLogout() {}
            override fun raSetSoftcoreAsHardcore(enabled: Boolean) {}
                override fun raLoadGame(hash: String?): Boolean { loadedHash = hash; return hash != null }
                override fun raUnloadGame() { unloaded++ }
                override fun raDoFrame() { doFrames++ }
                override fun raIdle() { idles++ }
                override fun raPump() {}
                override fun raQueueResponse(id: Int, status: Int, body: ByteArray?) {}
                override fun raSerializeProgress(): ByteArray? = null
                override fun raDeserializeProgress(data: ByteArray?) {}
                override fun raDebugStatus() = ""
                override fun raAchievementList(): ByteArray? = null
                override fun raLeaderboardList(): ByteArray? = null
                override fun raFetchLeaderboard(token: Int, id: Int, aroundUser: Boolean, first: Int, count: Int) {}
                override fun raFetchAllProgress(token: Int, console: Int) {}
            }

            iosPreferences.raUsername = "Tester"
            iosPreferences.raToken = "Token123"
            val ra = RaSession(fakeClient, { iosPreferences }, scope)
            ra.init("PokeDaisy/test")
            ra.onCoreStarted({ IosAchievements.hashFor(romPath) })
            assertEquals(hash, loadedHash)

            // Clean gameplay runs raDoFrame().
            ra.onFrame(GameSession.FrameWork.ADVANCING)
            assertEquals(1, doFrames)
            assertEquals(0, idles)

            // AR DS cheats pause RA.
            ra.setCheatsActive(true)
            assertTrue(ra.state.value.cheatsPaused)
            ra.onFrame(GameSession.FrameWork.ADVANCING)
            assertEquals(1, doFrames)
            assertEquals(1, idles)
            ra.setCheatsActive(false)
            assertFalse(ra.state.value.cheatsPaused)

            // DS EXP SHARE pauses RA.
            ra.setExpShareActive(true)
            assertTrue(ra.state.value.expSharePaused)
            ra.onFrame(GameSession.FrameWork.ADVANCING)
            assertEquals(1, doFrames)
            assertEquals(2, idles)
            ra.setExpShareActive(false)

            // DS SHINY ODDS pauses RA.
            ra.setShinyOddsActive(true)
            assertTrue(ra.state.value.shinyOddsPaused)
            ra.onFrame(GameSession.FrameWork.ADVANCING)
            assertEquals(1, doFrames)
            assertEquals(3, idles)
            ra.setShinyOddsActive(false)

            // Resumes raDoFrame once all modifiers are off.
            ra.onFrame(GameSession.FrameWork.ADVANCING)
            assertEquals(2, doFrames)

            ra.onCoreStopping()
            ra.onCoreStopped()
            assertEquals(1, unloaded)
        } finally {
            scope.cancel()
            iosPreferences.raUsername = prevUser
            iosPreferences.raToken = prevToken
            FileSystem.SYSTEM.deleteRecursively(dir)
        }
    }

    @Test
    fun dsFieldActionsCancelPendingJobsOnStateLoadAndRecheckFlyerAgainstLiveRamOnEmuThread() {
        val platCfg = assertNotNull(gen4ConfigFor(GameKind.PLATINUM))
        val savePtrBase = 0x02100000L
        val bodyBase = savePtrBase + platCfg.bodyOff
        var livePartyCount = 1
        var liveSlot0 = encodeLiveDsPartyMon(personality = 0xCAFEBABEL, move0 = GEN4_MOVE_FLY, size = GEN4_MON_SIZE)

        val session = testSession { addr, len ->
            when {
                addr == platCfg.saveDataPtr && len == 4 -> u32Le(savePtrBase)
                addr == bodyBase + platCfg.partyOff && len == 8 -> ByteArray(8).also {
                    u32Le(livePartyCount.toLong()).copyInto(it, 4)
                }
                addr == bodyBase + platCfg.partyOff + 8 && len == GEN4_MON_SIZE -> liveSlot0.copyOf()
                else -> ByteArray(len)
            }
        }
        // Cached snapshot keeps the old flyer permanently (simulating a stale telemetry snapshot).
        val staleSnap = SnapshotView(
            connected = true,
            game = GameKind.PLATINUM,
            inBattle = false,
            party = listOf(flyerMon(personality = 0xCAFEBABEL)),
        )
        var handedOver = 0
        var pcUsed = 0
        var flyUsed = 0
        var nativeCancels = 0
        val posted = mutableListOf<List<Int>>()
        var status = 0

        val actions = IosDsFieldActions(
            active = { true },
            session = { session },
            snapshot = { staleSnap },
            handedOver = { handedOver++ },
            deliver = { it() },
            pcUsed = { pcUsed++ },
            flyUsed = { flyUsed++ },
            postAction = { a, a0, a1, a2, a3 -> posted += listOf(a, a0, a1, a2, a3); 1 },
            actionStatus = { status },
            actionResults = { intArrayOf(1, 0, 1) },
            cancelNative = { nativeCancels++ },
        )

        // 1) State load (cancel) before emu-thread dispatch prevents posting PC, invokes cancelNative, and suppresses callback.
        var pcOutcome: ItemUseOutcome? = null
        actions.openPc { pcOutcome = it }
        actions.cancel()
        assertEquals(1, nativeCancels)
        repeat(3) { session.serviceField(gba = false, gbOnField = true) }
        assertTrue(posted.isEmpty(), "Cancelled PC job must not dispatch to native core")
        assertNull(pcOutcome, "Cancelled PC job must not deliver stale completion")
        assertEquals(0, handedOver)
        assertEquals(0, pcUsed)

        // 2) Cancel mid-poll (after native dispatch) invokes cancelNative to unhook armed job and suppresses completion.
        status = 0
        actions.openPc { pcOutcome = it }
        session.serviceField(gba = false, gbOnField = true) // dispatches NDS_ACTION_PC
        assertEquals(1, posted.size)
        actions.cancel()
        assertEquals(2, nativeCancels, "Cancel after native dispatch must unhook armed native job")
        status = 1
        repeat(3) { session.serviceField(gba = false, gbOnField = true) }
        assertNull(pcOutcome, "Mid-poll cancelled PC job must not deliver completion")
        assertEquals(0, handedOver)
        assertEquals(0, pcUsed)

        // 3) Live party RAM changes while cached snapshot().party STILL holds the old flyer:
        //    emu-thread live-RAM validation detects the mismatch (swapped mon, egg, lost Fly, or empty party)
        //    and aborts before dispatching NDS_ACTION_FLY or closing companion window.
        val targets = FlyTargets(FlyResult.OK, listOf(1), flyerSlot = 0, flyerPersonality = 0xCAFEBABEL)
        val mutatedStates = listOf(
            "different personality in live RAM" to {
                livePartyCount = 1
                liveSlot0 = encodeLiveDsPartyMon(personality = 0xDEADBEEFL, move0 = GEN4_MOVE_FLY, size = GEN4_MON_SIZE)
            },
            "egg in live RAM" to {
                livePartyCount = 1
                liveSlot0 = encodeLiveDsPartyMon(personality = 0xCAFEBABEL, move0 = GEN4_MOVE_FLY, isEgg = true, size = GEN4_MON_SIZE)
            },
            "lost Fly move in live RAM" to {
                livePartyCount = 1
                liveSlot0 = encodeLiveDsPartyMon(personality = 0xCAFEBABEL, move0 = 33, size = GEN4_MON_SIZE)
            },
            "party count shrunk below slot" to {
                livePartyCount = 0
            },
        )
        for ((label, mutate) in mutatedStates) {
            posted.clear()
            handedOver = 0
            flyUsed = 0
            mutate()
            var flyResult: FlyResult? = null
            actions.fly(1, targets) { flyResult = it }
            repeat(3) { session.serviceField(gba = false, gbOnField = true) }
            assertTrue(posted.isEmpty(), "$label: stale snapshot must not dispatch NDS_ACTION_FLY")
            assertEquals(0, handedOver, "$label: aborted FLY must not close companion window")
            assertEquals(0, flyUsed, "$label: aborted FLY must not mark flyUsed")
            assertEquals(FlyResult.NO_FLYER, flyResult, "$label: expected NO_FLYER")
        }
    }

    @Test
    fun bindCheatsWithDeferredRefreshSkipsMainThreadRomScanUntilCoreStart() {
        val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-ds-defer-cheats-${Random.nextLong().toULong()}"
        FileSystem.SYSTEM.createDirectories(dir)
        val telemetry = TelemetryStore()
        val battle = GameBattleInput(telemetry, romCode = null, romRev = 0)
        val patcher = object : RomOptionPatcher {
            override fun patch(expectAt: Long, expect: ByteArray, at: Long, value: ByteArray) = false
            override fun unpatch() {}
        }
        val runtime = GameRuntime(
            session = testSession(),
            telemetry = telemetry,
            prefs = iosPreferences,
            battle = battle,
            optionPatcher = patcher,
            optionsAllowed = { true },
        )
        try {
            val storeFile = dir / "abcd1234.cheats"
            CheatStore(storeFile).save(listOf(Cheat("AR Test", listOf("02100800 12345678"), enabled = true)))
            var openCalls = 0
            var romKey: String? = null
            val submitted = mutableListOf<String>()

            // Binding on UIKit main thread with refreshOnBind = false must NOT call openStore / scan the ROM.
            val bound = runtime.bindCheats(
                supported = true,
                openStore = {
                    openCalls++
                    romKey?.let { CheatStore(dir / "$it.cheats") }
                },
                enabled = { true },
                submit = { submitted += it },
                ds = true,
                refreshOnBind = false,
            )
            assertEquals(0, openCalls, "bindCheats(refreshOnBind=false) must not scan ROM or open store on main thread")
            assertFalse(bound.editable)
            assertTrue(bound.list.isEmpty())

            // Once background onCoreStarted computes the CRC key and calls start(), cheats load once with no extra scan.
            romKey = "abcd1234"
            bound.start()
            assertEquals(1, openCalls)
            assertTrue(bound.editable)
            assertEquals(1, bound.list.size)
            assertTrue(submitted.last().contains("02100800 12345678"))
        } finally {
            runtime.close()
            FileSystem.SYSTEM.deleteRecursively(dir)
        }
    }

    @Test
    fun iosDsShotsCapturesWidePublishCpuIntsFrames() {
        val fb = IosFrameBuffer()
        val shots = IosDsShots { fb.snapshotLatestCpuFrame() }
        val wideWords = IntArray(384 * 192) { 0x004080C0 }
        assertTrue(fb.publishCpuInts(wideWords, logicalW = 384, logicalH = 192))
        assertTrue(shots.capture(intoField = true))
        val bmp = assertNotNull(shots.field.value)
        assertEquals(384, bmp.width)
        assertEquals(192, bmp.height)
    }
}
