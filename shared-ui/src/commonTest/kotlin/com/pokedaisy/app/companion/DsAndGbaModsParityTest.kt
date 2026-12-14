package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.DsBag
import com.pokedaisy.app.companion.data.DsCartFeatures
import com.pokedaisy.app.companion.data.DsTradeEvo
import com.pokedaisy.app.companion.data.DsWildRates
import com.pokedaisy.app.companion.data.GEN4_REPEL_KINDS
import com.pokedaisy.app.companion.data.GameCalls
import com.pokedaisy.app.companion.data.GameField
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.ItemUseOutcome
import com.pokedaisy.app.companion.data.ItemUseResult
import com.pokedaisy.app.companion.data.LevelUpResult
import com.pokedaisy.app.companion.data.LevelUpRules
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.PartyTarget
import com.pokedaisy.app.companion.data.PartyTargets
import com.pokedaisy.app.companion.data.SlotVerdict
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.TradeEvoResult
import com.pokedaisy.app.companion.data.VANILLA_PARTY_MON
import com.pokedaisy.app.companion.data.WildPin
import com.pokedaisy.app.game.GameSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DsAndGbaModsParityTest {
    private fun mon(species: Int = 95, personality: Long = 0x11223344L, heldItemId: Int = 0) = MonView(
        species = species,
        name = "ONIX",
        level = 30,
        hp = 60,
        maxHp = 80,
        status = "",
        types = listOf("ROCK", "GROUND"),
        iconAsset = null,
        moves = emptyList(),
        heldItemId = heldItemId,
        personality = personality,
    )

    private fun testSession(
        readMemory: (Long, Int) -> ByteArray = { _, len -> ByteArray(len) },
        writeMemory: (Long, ByteArray) -> Boolean = { _, _ -> true },
    ): GameSession {
        val calls = object : GameCalls {
            override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
            override fun read(addr: Long, len: Int) = readMemory(addr, len)
            override fun write(addr: Long, bytes: ByteArray) = writeMemory(addr, bytes)
        }
        return GameSession(calls, { true }) { _, _ -> }
    }

    @Test
    fun dsFieldActionsSupportBagItemsAndGen5Effects() {
        val session = testSession()
        val snap = SnapshotView(
            connected = true,
            game = GameKind.BLACK2,
            party = listOf(mon(species = 95, personality = 0xAABBCCDDL, heldItemId = 233)),
        )
        val posted = mutableListOf<List<Int>>()
        val effects = mutableListOf<List<Int>>()
        var results = IntArray(32)
        val actions = DsFieldActions(
            active = { true },
            session = { session },
            snapshot = { snap },
            cartFeatures = { DsCartFeatures(bag = true, bagGen5 = true, hmFree = true, tradeEvo = true) },
            handedOver = {},
            deliver = { it() },
            postAction = { a, a0, a1, a2, a3 -> posted += listOf(a, a0, a1, a2, a3); 1 },
            actionStatus = { 1 },
            actionResults = { results },
            setItemEffect = { h, hd, r, s, pp, ppa -> effects += listOf(h, hd, r, s, pp, ppa) },
        )

        assertTrue(actions.canBag())
        // Potion (item 17) is usable in Gen 5 bag.
        assertTrue(actions.canUseBag(17))
        assertTrue(actions.canRepel())
        assertTrue(actions.isRepel(GEN4_REPEL_KINDS.first().first))

        // CHECK targets for Potion -> mask bit 0 set.
        results = IntArray(32).also { it[DsBag.RESULT] = 0b1 }
        var targets: PartyTargets? = null
        actions.bagTargets(17, give = false) { targets = it }
        repeat(3) { session.serviceField(gba = false, gbOnField = true) }
        assertEquals(ItemUseResult.USED, targets?.result)
        assertEquals(1, targets?.targets?.size)
        assertEquals(DsFieldActions.ACTION_ITEM, posted.last()[0])
        assertTrue(effects.isNotEmpty(), "Gen 5 USE must push pk_nds_item5_effect before posting NDS_ACTION_ITEM")

        // USE on slot 0 -> outcome USED.
        results = IntArray(32).also { it[DsBag.RESULT] = 0 }
        var outcome: ItemUseOutcome? = null
        actions.bagOnMon(DsBag.USE, 17, PartyTarget(0, 0xAABBCCDDL, heldItem = 233, verdict = SlotVerdict.OK), 0) { outcome = it }
        repeat(3) { session.serviceField(gba = false, gbOnField = true) }
        assertEquals(ItemUseResult.USED, outcome?.result)

        // Held items returns party mon holding item 233.
        var held: PartyTargets? = null
        actions.heldItems { held = it }
        assertEquals(1, held?.targets?.size)
    }

    @Test
    fun dsFieldActionsSupportTradeEvolutionsAndHandover() {
        val session = testSession()
        val snap = SnapshotView(
            connected = true,
            game = GameKind.PLATINUM,
            party = listOf(mon(species = 95, personality = 0x11223344L)),
        )
        var evoEnabled = true
        var handedOver = 0
        val posted = mutableListOf<List<Int>>()
        var results = IntArray(32)
        val actions = DsFieldActions(
            active = { true },
            session = { session },
            snapshot = { snap },
            cartFeatures = { DsCartFeatures(tradeEvo = true) },
            tradeEvoEnabled = { evoEnabled },
            handedOver = { handedOver++ },
            deliver = { it() },
            postAction = { a, a0, a1, a2, a3 -> posted += listOf(a, a0, a1, a2, a3); 1 },
            actionStatus = { 1 },
            actionResults = { results },
        )

        assertTrue(actions.canTradeEvo())
        assertTrue(actions.tradeEvoActive())

        // CHECK returns target species 208 (Steelix) for slot 0.
        results = IntArray(32).also {
            it[DsTradeEvo.RESULT] = 0
            it[DsTradeEvo.RESULT + 1] = 208
        }
        var evoMap: Map<Long, Int>? = null
        actions.tradeEvolveTargets { evoMap = it }
        repeat(3) { session.serviceField(gba = false, gbOnField = true) }
        assertEquals(mapOf(0x11223344L to 208), evoMap)
        assertEquals(DsFieldActions.ACTION_TRADE_EVO, posted.last()[0])

        // START returns STARTED -> EVOLVING and closes companion window via handedOver().
        results = IntArray(32).also { it[DsTradeEvo.RESULT] = 0 }
        var evoResult: TradeEvoResult? = null
        actions.tradeEvolve(0, 0x11223344L) { evoResult = it }
        repeat(3) { session.serviceField(gba = false, gbOnField = true) }
        assertEquals(TradeEvoResult.EVOLVING, evoResult)
        assertEquals(1, handedOver)

        // When setting is disabled, targets are empty and tradeEvolve fails without posting native action.
        evoEnabled = false
        val before = posted.size
        actions.tradeEvolveTargets { evoMap = it }
        actions.tradeEvolve(0, 0x11223344L) { evoResult = it }
        assertEquals(emptyMap(), evoMap)
        assertEquals(TradeEvoResult.FAILED, evoResult)
        assertEquals(before, posted.size)
    }

    @Test
    fun dsWildRatesCartFeaturesAndRepelKnownMatchProvedCarts() {
        val plat = DsWildRates.cartFeatures(path = null, code = "CPUE", revision = 1)
        assertTrue(plat.bag)
        assertFalse(plat.bagGen5)
        assertTrue(plat.hmFree)
        assertTrue(plat.tradeEvo)

        val b2 = DsWildRates.cartFeatures(path = null, code = "IREO", revision = 0)
        assertTrue(b2.bag)
        assertTrue(b2.bagGen5)
        assertTrue(b2.hmFree)
        assertTrue(b2.tradeEvo)

        // French Platinum: NO HMS NEEDED alone (its two party checks are read from the cart: DsHmFree.GEN4_BUILDS).
        val french = DsWildRates.cartFeatures(path = null, code = "CPUF", revision = 0)
        assertFalse(french.bag)
        assertTrue(french.hmFree)
        assertFalse(french.tradeEvo)

        // German Platinum's cart wasn't read, and a Gen 5 cart in another language isn't done: nothing.
        for (code in listOf("CPUD", "IRBF")) {
            val unproved = DsWildRates.cartFeatures(path = null, code = code, revision = 0)
            assertFalse(unproved.bag)
            assertFalse(unproved.hmFree)
            assertFalse(unproved.tradeEvo)
        }

        assertTrue(DsWildRates.repelKnown(GameKind.PLATINUM))
        assertTrue(DsWildRates.repelKnown(GameKind.HEARTGOLD))
        assertTrue(DsWildRates.repelKnown(GameKind.BLACK2))
        assertFalse(DsWildRates.repelKnown(GameKind.EMERALD))

        // Busy field returns NOT_NOW without throwing.
        val calls = object : GameCalls {
            override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
            override fun read(addr: Long, len: Int) = ByteArray(len)
            override fun write(addr: Long, bytes: ByteArray) = true
        }
        val busy = DsWildRates.useRepel(GameKind.PLATINUM, calls, 79, 100, GameField.SCREEN or GameField.LOCKED)
        assertEquals(ItemUseResult.NOT_NOW, busy.result)
    }

    @Test
    fun gameWildPinTracksBattleHoldAchievementsAndMapChange() {
        var snap = SnapshotView(connected = true, game = GameKind.EMERALD, mapGroup = 0, mapNum = 10)
        var activePin: WildPin.Pin? = null
        val raLog = mutableListOf<Boolean>()
        val slotBytes = ByteArray(WildPin.BLOCK_BYTES).also { b ->
            // Slot 0: minLevel=5, maxLevel=7, species=25 (LE u16).
            b[0] = 5; b[1] = 7; b[2] = 25; b[3] = 0
        }
        val pin = assertNotNull(WildPin.pin(25, group = 0, num = 10, set = 0, slots = WildPin.Slots(0x08001000L, slotBytes)))
        val controller = GameWildPin(
            snapshot = { snap },
            selectPin = { activePin = it },
            clearPin = { if (activePin === it) { activePin = null; true } else false },
            currentPin = { activePin },
            coop = { false },
            deliver = { it() },
            onAchievementsActive = { raLog += it },
        )
        try {
            WildPins.host = controller.createHost()
            WildPins.setPinned(pin)
            activePin = pin
            controller.onPinResult(pin, installed = true)
            assertEquals(true, raLog.last())

            // Wild battle starts (battleTypeFlags = 0 -> wild): pin clears, RA stays paused via pinBattleHold.
            controller.onFrame(battling = false) { 0 }
            controller.onFrame(battling = true) { 0 }
            assertNull(activePin)
            assertNull(WildPins.pinned)
            // Next service reports pin uninstalled, but pinBattleHold keeps RA paused.
            controller.onPinResult(null, installed = false)
            assertEquals(true, raLog.last())

            // Battle ends -> RA unpauses.
            controller.onFrame(battling = false) { 0 }
            assertEquals(false, raLog.last())

            // Map change unpins an active pin.
            WildPins.setPinned(pin)
            activePin = pin
            snap = snap.copy(mapNum = 11)
            controller.observeSnapshot(snap)
            assertNull(WildPins.pinned)
            assertNull(activePin)
        } finally {
            controller.close()
            assertNull(WildPins.host)
        }
    }

    @Test
    fun fieldLevelUpAllAndSharedSettingsReportAvailability() {
        val levelUp = FieldLevelUpAll(
            support = { null },
            session = { null },
            snapshot = { SnapshotView(connected = false) },
            onField = { false },
            deliver = { it() },
            config = { null },
        )
        try {
            assertFalse(levelUp.supported())
            var offered: Boolean? = null
            levelUp.offer { offered = (it != null) }
            assertEquals(false, offered)
            var result: LevelUpResult? = null
            levelUp.apply(emptyList(), LevelUpRules(VANILLA_PARTY_MON, { null }, { null })) { result = it }
            assertEquals(LevelUpResult.FAILED, result)
        } finally {
            levelUp.close()
        }

        val rows = SharedSetting.available(running = true, cheats = true, gba = true)
        assertTrue(SharedSetting.QUICK_HATCH in rows)
        assertTrue(SharedSetting.RUNNING_SHOES in rows)
    }
}
