package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.*
import com.pokedaisy.app.game.GameSession
import kotlin.test.*

/** SAVE GAME on the GBA against a game that only does what the script and the A button make it do. */
class GameSaveActionTest {
    private val memory = HashMap<Long, Byte>()
    private fun put(a: Long, vararg v: Int) = v.forEachIndexed { i, b -> memory[a + i] = b.toByte() }
    private fun word(a: Long, v: Long) = put(a, *IntArray(4) { (v shr (8 * it)).toInt() and 0xFF })
    private fun halves(a: Long, vararg v: Int) = v.forEachIndexed { i, h -> put(a + 2 * i, h and 0xFF, h shr 8) }

    private var keys = 0
    private var started = 0
    private var answer = 1L
    private val calls = object : GameCalls {
        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int): Long = when (fn) {
            SETUP -> { started++; boxes = BOXES; startIn = 2; 0 }
            VAR_GET -> { assertEquals(0x800D, a0); answer }
            else -> fail("called $fn")
        }
        override fun read(addr: Long, len: Int) = ByteArray(len) { memory[addr + it] ?: 0 }
        override fun write(addr: Long, bytes: ByteArray): Boolean { bytes.forEachIndexed { i, b -> memory[addr + i] = b }; return true }
    }

    // The game: the script takes the field, each new A press is one text box less, then the field is free.
    private var boxes = 0
    private var startIn = 0
    private var lastKeys = 0
    private var strayPresses = 0
    private fun gameFrame() {
        val newA = keys and CoreKey.A != 0 && lastKeys and CoreKey.A == 0
        lastKeys = keys
        if (startIn > 0) { if (--startIn == 0) put(LOCK, 1) }
        else if (memory[LOCK] == 1.toByte()) { if (newA && --boxes == 0) put(LOCK, 0) }
        else if (newA) strayPresses++
    }

    private val session = GameSession(calls, { true }) { _, e -> throw e }
    private val pc = PcFns(SETUP, 60, SPECIALS, PC_FN, listOf(ZERO_CRC, ZERO_CRC))
    private val fields = FieldItemSupport(FieldItemFns(VAR_GET, 0, 0, 0, LOCKED_FN, 0, 0, emptyList(), pc = pc), emptySet(), canPc = true)
    private var battle = false
    private var file: ByteArray? = saveFile(TRAINER)
    private var backUps = 0
    private var handedOver = 0
    private val config = NATIVE_FIRERED_REV1
    private val action = GameSaveAction(session, { fields }, { "BPRE" }, { config }, { null }, calls::read, { _, _ -> null },
        { battle }, object : GameSaveAction.Host {
            override fun backUp(done: (ByteArray?) -> Unit) { backUps++; done(file) }
            override fun press(keys: Int) { this@GameSaveActionTest.keys = keys }
            override fun handedOver() { this@GameSaveActionTest.handedOver++ }
            override fun deliver(result: () -> Unit) = result()
        })
    private val results = mutableListOf<GameSaveResult>()

    private fun frames(n: Int) = repeat(n) { session.servicePending(GameSession.FrameWork.ADVANCING, true, { true }); gameFrame() }

    private val kindBefore = activeGame
    private val codeBefore = romGameCode
    @BeforeTest fun cart() {
        activeGame = GameKind.FIRERED; romGameCode = "BPRE"
        word(SPECIALS + 4 * 60, PC_FN)
        word(SPECIALS + 4 * 93, SAVE_FN + 1)
        halves(SAVE_FN, 0xB500, 0xF000, 0xF801, 0x200C, 0xF000, 0xF801, 0xF000, 0xF801, 0x4802, 0x2150, 0xF000, 0xF801, 0xBC01, 0x4700)
        halves(LOCKED_FN, 0x4801, 0x7800, 0x4770); word(LOCKED_FN + 8, LOCK)
        word(config.saveBlock1Ptr, BLOCK1); word(config.saveBlock2Ptr, BLOCK2)
        put(BLOCK1 + 4, 3, 1)
        put(BLOCK2 + 0xA, *TRAINER)
    }
    @AfterTest fun back() { activeGame = kindBefore; romGameCode = codeBefore }

    @Test fun savesThroughTheGamesOwnWindowAndStopsPressingWhenItCloses() {
        assertTrue(action.available())
        action.save(results::add)
        frames(200)
        assertEquals(listOf(GameSaveResult.SHOWN), results)
        assertEquals(listOf(1, 1, 1), listOf(started, backUps, handedOver))
        assertEquals(0, strayPresses); assertEquals(0, keys)
        assertContentEquals(byteArrayOf(0x69, 0x25, 93, 0, 0x27, 0x6B, 0x02), calls.read(pc.script, 7))
        action.save(results::add); frames(200)
        assertEquals(2, results.size)
    }

    @Test fun theGameNotSavingIsSaid() {
        answer = 0
        action.save(results::add); frames(200)
        assertEquals(listOf(GameSaveResult.FAILED), results)
    }

    @Test fun anotherPlayersSaveOrNoneIsNeverSavedOver() {
        for (f in listOf(saveFile(intArrayOf(1, 2, 3, 4)), ByteArray(0x20000) { -1 }, ByteArray(0))) {
            file = f; action.save(results::add); frames(5)
        }
        assertEquals(List(3) { GameSaveResult.OTHER_SAVE }, results)
        file = null; action.save(results::add); frames(5)
        assertEquals(GameSaveResult.NO_BACKUP, results.last())
        assertEquals(0, started); assertEquals(0, handedOver)
    }

    @Test fun refusedWhereTheGameWouldNot() {
        battle = true; action.save(results::add); battle = false
        put(BLOCK1 + 4, 1, 63); action.save(results::add); frames(5)   // the Safari Zone
        put(BLOCK1 + 4, 3, 1); put(LOCK, 1); action.save(results::add); frames(1)
        assertEquals(listOf(GameSaveResult.IN_BATTLE, GameSaveResult.NOT_HERE, GameSaveResult.NOT_NOW), results)
        assertEquals(0, started)
    }

    @Test fun oneAtATimeAndAStateLoadLetsGoOfTheButton() {
        action.save(results::add)
        action.save(results::add)
        assertEquals(listOf(GameSaveResult.NOT_NOW), results)
        while (keys == 0) frames(1)
        action.cancel()
        assertEquals(0, keys)
        put(LOCK, 0)
        frames(50)
        assertEquals(0, keys); assertEquals(1, results.size)
        action.save(results::add); frames(200)
        assertEquals(GameSaveResult.SHOWN, results.last())
    }

    @Test fun aStuckScriptEndsWithTheButtonUp() {
        action.save(results::add)
        frames(3); boxes = Int.MAX_VALUE
        frames(1900)
        assertEquals(listOf(GameSaveResult.FAILED), results); assertEquals(0, keys)
    }

    @Test fun theSafariZoneIsKnownByItsFlagToo() {
        val card = config.trainerCard!!
        put(BLOCK1 + card.flagsOff + 0x800 / 8, 1)
        action.save(results::add); frames(5)
        assertEquals(listOf(GameSaveResult.NOT_HERE), results); assertEquals(0, started)
    }

    /** Unbound and others sign their sections with a word of their own; the newer whole slot is whose save it is. */
    @Test fun theSaveIsReadWhateverItsSignature() {
        val mine = ByteArray(4) { TRAINER[it].toByte() }
        val own = saveFile(TRAINER, signature = 0x01121999)
        assertTrue(gen3SaveIsOf(own, mine))
        val other = saveFile(intArrayOf(1, 2, 3, 4), count = 2)
        fun both(second: ByteArray) = own.copyOf().also { second.copyInto(it, 14 * 0x1000, 0, 14 * 0x1000) }
        assertFalse(gen3SaveIsOf(both(other), mine))
        // The newer slot broken (a section missing, a checksum off): the game loads the other one.
        assertTrue(gen3SaveIsOf(both(other.copyOf().also { it[5 * 0x1000 + 0xFF4] = 6 }), mine))
        assertTrue(gen3SaveIsOf(both(other.copyOf().also { it[0xFF6] = (it[0xFF6] + 1).toByte() }), mine))
        // Another player's leftovers past the slots, whole only together with what the second slot has of them.
        val leftovers = own.copyOf().also { other.copyInto(it, 16 * 0x1000, 0, 14 * 0x1000) }
        assertTrue(gen3SaveIsOf(leftovers, mine))
        // A hack whose slots are longer: its save starts wherever, its section numbers may have the top bit.
        val moved = ByteArray(0x20000).also { own.copyInto(it, 10 * 0x1000, 0, 14 * 0x1000) }
        for (s in 10 until 24) moved[s * 0x1000 + 0xFF5] = 0x80.toByte()
        assertTrue(gen3SaveIsOf(moved, mine))
        assertFalse(gen3SaveIsOf(moved, byteArrayOf(1, 2, 3, 4)))
    }

    @Test fun aSaveThatIsntTheOriginalOneAndJapaneseCartsHaveNone() {
        assertNull(gen3GameSave("BPRJ", fields.fns, calls::read))
        halves(SAVE_FN, 0xB510)
        assertNull(gen3GameSave("BPRE", fields.fns, calls::read))
    }

    private companion object {
        const val SETUP = 0x08001000L
        const val VAR_GET = 0x08002000L
        const val PC_FN = 0x08003001L
        const val SAVE_FN = 0x08004000L
        const val LOCKED_FN = 0x08005000L
        const val SPECIALS = 0x08160000L
        const val LOCK = 0x03000F9CL
        const val BLOCK1 = 0x02025000L
        const val BLOCK2 = 0x02024000L
        const val BOXES = 4
        const val ZERO_CRC = 0x190A55ADL   // 32 zero bytes
        val TRAINER = intArrayOf(0x39, 0x30, 0x01, 0xD4)

        /** An all-zero save of the trainer [id], as the game lays one out. */
        fun saveFile(id: IntArray, signature: Int = 0x08012025, count: Int = 1): ByteArray = ByteArray(0x20000).also { b ->
            fun half(o: Int, v: Int) { b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte() }
            for (s in 0 until 14) {
                val at = s * 0x1000
                half(at + 0xFF4, s); half(at + 0xFF8, signature and 0xFFFF); half(at + 0xFFA, signature shr 16); half(at + 0xFFC, count)
            }
            id.forEachIndexed { i, v -> b[0xA + i] = v.toByte() }
            // Two words hold the id: one's top half, the other's bottom half.
            val sum = ((id[0] or (id[1] shl 8)).toLong() shl 16) + (id[2] or (id[3] shl 8))
            half(0xFF6, ((sum shr 16) + (sum and 0xFFFF)).toInt() and 0xFFFF)
        }
    }
}
