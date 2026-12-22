package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** LAST BALL's functions ([BattleBall.find]), pinned on FireRed rev 1 and Emerald at what was played headless, and its
 * picks. Skips a ROM that isn't here. */
class BattleBallTest {
    private fun hex(v: Long) = "%08X".format(v)

    @Test
    fun retailFireRedRev1AndEmerald() {
        File(RETAIL_ROM_DIR + "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba").takeIf { it.isFile }?.let { rom ->
            val f = BattleBall.find(rom.toOkioPath(), NATIVE_FIRERED_REV1.completeWhenChoseItem, NATIVE_FIRERED_REV1.battlerControllerFuncs)!!
            assertEquals("08030714", hex(f.openBag))
            assertEquals("0203AD30", hex(f.itemIdVar))
            assertEquals("02037AB8", hex(f.paletteFade))
            assertEquals("0807059C", hex(f.beginNormalPaletteFade))
        }
        File(RETAIL_ROM_DIR + "Pokemon - Emerald Version (USA, Europe).gba").takeIf { it.isFile }?.let { rom ->
            val f = BattleBall.find(rom.toOkioPath(), NATIVE_EMERALD_RETAIL.completeWhenChoseItem, NATIVE_EMERALD_RETAIL.battlerControllerFuncs)!!
            assertEquals("080598A4", hex(f.openBag))
            assertEquals("0203CE7C", hex(f.itemIdVar))
            assertEquals("02037FD4", hex(f.paletteFade))
            assertEquals("080A1AD4", hex(f.beginNormalPaletteFade))
        }
    }

    /** Where every game here keeps the fade's `active` bit ([BattleBall.Fns.paletteActiveOff] / `paletteActiveMask`), read from
     * its own test of it. Epsilon Emerald's isn't retail's: the throw cleared another field there and the battle went black. */
    @Test
    fun fadeActiveBit() {
        fun at(name: String, cfg: NativeConfig): String? = File(RETAIL_ROM_DIR + name).takeIf { it.isFile }?.let { rom ->
            val f = BattleBall.find(rom.toOkioPath(), cfg.completeWhenChoseItem, cfg.battlerControllerFuncs)!!
            "${hex(f.paletteFade)} ${f.paletteActiveOff} ${f.paletteActiveMask}"
        }
        at("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", NATIVE_FIRERED_REV1)?.let { assertEquals("02037AB8 7 128", it) }
        at("Pokemon - Emerald Version (USA, Europe).gba", NATIVE_EMERALD_RETAIL)?.let { assertEquals("02037FD4 7 128", it) }
        at("Pokemon Heart and Soul (v2.0.6).gba", NATIVE_HEART_AND_SOUL)?.let { assertEquals("020339DC 15 128", it) }
        at("Pokemon Epsilon Emerald (v1.0.6).gba", NATIVE_EPSILON_EMERALD_V1_0_6)?.let { assertEquals("02038CB0 17 1", it) }
    }

    /** Every retail FireRed / LeafGreen / Emerald cart here, in every language: its config's functions read from the cart
     * (2026-11-18), Ruby / Sapphire's too. FireRed rev 1, Emerald, Japanese Emerald, German FireRed and Ruby rev 1 were played
     * headless; the others share agbcc's code, the shape checked. */
    @Test
    fun everyRetailCartFindsItsFunctions() {
        var n = 0
        retailRomFiles().filter { listOf("Pirate", "Debug").none { x -> x in it.name } }.forEach { rom ->
            val h = rom.inputStream().use { it.readNBytes(0xC0) }
            val code = String(h, 0xAC, 4, Charsets.ISO_8859_1)
            if (listOf("BPR", "BPG", "BPE", "AXV", "AXP").none { code.startsWith(it) }) return@forEach
            val rev = h[0xBC].toInt() and 0xFF
            val cfg = when (code) {
                "BPRE" -> if (rev == 1) NATIVE_FIRERED_REV1 else NATIVE_FIRERED_REV0_RETAIL
                "BPEE" -> NATIVE_EMERALD_RETAIL
                else -> TelemetrySampler.otherRetailConfig(code, rev) ?: if (code == "AXVE") NATIVE_RUBY else if (code == "AXPE") NATIVE_SAPPHIRE else null
            } ?: return@forEach
            val f = BattleBall.find(rom.toOkioPath(), cfg.completeWhenChoseItem, cfg.battlerControllerFuncs)
            assertNotNull("${rom.name} ($code$rev)", f)
            // OpenBagAndChooseItem: 0x3C before CompleteWhenChoseItem, Ruby / Sapphire's 0x38.
            assertEquals(rom.name, (cfg.completeWhenChoseItem and 0xFFFFFFFEL) - if (code.startsWith("AX")) 0x38 else 0x3C, f!!.openBag)
            System.err.println("BB $code$rev ctl=${hex(f.controllerFuncs)} open=${hex(f.openBag)} cwci=${hex(f.completeWhenChose)} item=${hex(f.itemIdVar)} fade=${hex(f.paletteFade)} bnpf=${hex(f.beginNormalPaletteFade)}")
            n++
        }
        if (File(RETAIL_ROM_DIR).isDirectory) assertTrue("only $n carts", n == 0 || n >= 45)
    }

    @Test
    fun nothingInAnEmptyRom() {
        assertNull(BattleBall.find(LittleEndianBytes(ByteArray(0x40000)), 0x08030750L, 0x03004FE0L))
    }

    @Test
    fun gccExpansionHeartAndSoulV206() {
        val rom = File(RETAIL_ROM_DIR + "Pokemon Heart and Soul (v2.0.6).gba").takeIf { it.isFile } ?: return
        val f = BattleBall.find(rom.toOkioPath(), NATIVE_HEART_AND_SOUL.completeWhenChoseItem, NATIVE_HEART_AND_SOUL.battlerControllerFuncs)!!
        assertEquals("03002F54", hex(f.controllerFuncs))
        assertEquals("0805AA90", hex(f.openBag))
        assertEquals("0805A95C", hex(f.completeWhenChose))
        assertEquals("02006E2C", hex(f.itemIdVar))
        assertEquals("020339DC", hex(f.paletteFade))
        assertEquals("0819BFEC", hex(f.beginNormalPaletteFade))
    }

    @Test
    fun gccExpansionSyntheticRom() {
        val rom = ByteArray(0x4000)
        fun put16(at: Int, v: Int) { rom[at] = v.toByte(); rom[at + 1] = (v shr 8).toByte() }
        fun put32(at: Int, v: Long) { for (i in 0..3) rom[at + i] = (v shr (8 * i)).toByte() }
        fun ldrPc(at: Int, reg: Int, pool: Int) = put16(at, 0x4800 or (reg shl 8) or ((pool - ((at + 4) and 3.inv())) shr 2))
        fun putBl(at: Int, tgt: Int) {
            val d = (tgt - (at + 4)) shr 1
            put16(at, 0xF000 or ((d shr 11) and 0x7FF))
            put16(at + 2, 0xF800 or (d and 0x7FF))
        }

        val ctl = 0x03002F54L
        val gMain = 0x03005BD8L
        val paletteFade = 0x020339DCL
        val itemId = 0x02006E2CL
        val battleMain = 0x08003001L

        // BeginNormalPaletteFade at 0x2000: push {r4-r7, lr}; ldr r4, =gPaletteFade; ...
        val bnpf = 0x2000
        put16(bnpf, 0xB5F0)
        ldrPc(bnpf + 2, 4, bnpf + 0x10)
        put16(bnpf + 4, 0x7BE6)
        put32(bnpf + 0x10, paletteFade)

        // CompleteWhenChoseItem at 0x1000 (gcc hoists ldr before push {r4, lr})
        val cwci = 0x1000
        ldrPc(cwci + 0x00, 2, cwci + 0x30) // gMain
        ldrPc(cwci + 0x02, 3, cwci + 0x34) // BattleMainCB2
        put16(cwci + 0x04, 0x6852)
        put16(cwci + 0x06, 0xB510)
        ldrPc(cwci + 0x10, 3, cwci + 0x38) // gPaletteFade
        put16(cwci + 0x12, 0x7BDB)         // ldrb r3, [r3, #15]
        put16(cwci + 0x14, 0x2B7F)         // cmp r3, #0x7F; bhi
        put16(cwci + 0x16, 0xD8F8)
        ldrPc(cwci + 0x18, 3, cwci + 0x3C) // gSpecialVar_ItemId
        put16(cwci + 0x1A, 0x0020)
        put16(cwci + 0x1C, 0x2101)
        put16(cwci + 0x1E, 0x881A)         // ldrh r2, [r3, #0]
        put32(cwci + 0x30, gMain)
        put32(cwci + 0x34, battleMain)
        put32(cwci + 0x38, paletteFade)
        put32(cwci + 0x3C, itemId)

        // OpenBagAndChooseItem at 0x1100 (AFTER CompleteWhenChoseItem, ldr hoisted before push {lr})
        val openBag = 0x1100
        ldrPc(openBag + 0x00, 3, openBag + 0x24) // gPaletteFade
        put16(openBag + 0x02, 0x7BDB)
        put16(openBag + 0x04, 0xB500)
        ldrPc(openBag + 0x0C, 3, openBag + 0x28) // controllerFuncs
        ldrPc(openBag + 0x0E, 2, openBag + 0x2C) // CompleteWhenChoseItem|1
        put16(openBag + 0x10, 0x50C2)
        put32(openBag + 0x24, paletteFade)
        put32(openBag + 0x28, ctl)
        put32(openBag + 0x2C, 0x08000000L + cwci + 1)

        // PlayerHandleChooseItem at 0x0800
        val handle = 0x0800
        put16(handle + 0x00, 0xB510)
        put16(handle + 0x02, 0x2001)
        put16(handle + 0x04, 0x4240)
        putBl(handle + 0x08, bnpf)
        ldrPc(handle + 0x10, 3, handle + 0x24) // controllerFuncs
        ldrPc(handle + 0x12, 1, handle + 0x28) // OpenBagAndChooseItem|1
        put32(handle + 0x24, ctl)
        put32(handle + 0x28, 0x08000000L + openBag + 1)

        val f = BattleBall.find(LittleEndianBytes(rom), 0x08000000L + cwci + 1, ctl)!!
        assertEquals(ctl, f.controllerFuncs)
        assertEquals(0x08000000L + openBag, f.openBag)
        assertEquals(0x08000000L + cwci, f.completeWhenChose)
        assertEquals(itemId, f.itemIdVar)
        assertEquals(paletteFade, f.paletteFade)
        assertEquals(0x08000000L + bnpf, f.beginNormalPaletteFade)
    }

    private fun ball(id: Int, n: Int) = ItemView(id, "B$id", n, null, pocket = POCKET_POKE_BALLS)

    @Test
    fun picksTheLastBallElseTheFirst() {
        val bag = listOf(ItemView(13, "P", 5, null), ball(4, 10), ball(2, 3))
        assertEquals(2, BattleBall.pick(bag, last = 2)?.itemId)
        assertEquals(4, BattleBall.pick(bag, last = 3)?.itemId)
        assertEquals(4, BattleBall.pick(bag, last = null)?.itemId)
        assertNull(BattleBall.pick(listOf(ItemView(13, "P", 5, null)), last = null))
        assertEquals(2, BattleBall.thrown(bag, listOf(ball(4, 10), ball(2, 2))))
        assertEquals(2, BattleBall.thrown(bag, listOf(ball(4, 10))))
        assertNull(BattleBall.thrown(bag, bag))
    }

    /** A Master Ball only when the player threw one last: the first other ball else, and none when it's all there is. */
    @Test
    fun neverAMasterBallByItself() {
        val game = activeGame
        try {
            activeGame = GameKind.FIRERED
            val bag = listOf(ball(1, 1), ball(4, 10))
            assertEquals(4, BattleBall.pick(bag, last = null)?.itemId)
            assertEquals(4, BattleBall.pick(bag, last = 2)?.itemId)
            assertEquals(1, BattleBall.pick(bag, last = 1)?.itemId)
            assertNull(BattleBall.pick(listOf(ball(1, 1)), last = 4))
            // The newer expansion's hacks: the Poke Ball is item 1, the Master Ball 4.
            activeGame = GameKind.HEART_AND_SOUL
            assertEquals(1, BattleBall.pick(listOf(ball(4, 1), ball(1, 5)), last = null)?.itemId)
            assertNull(BattleBall.pick(listOf(ball(4, 1)), last = null))
        } finally { activeGame = game }
    }

    /** Black / White and their sequels keep the balls among the Items (the player's Black on the RP6, 2026-12-15: the button
     * never showed). The same ids in another game's Items pocket are other things. */
    @Test
    fun blacksBallsAreAmongTheItems() {
        fun item(id: Int, n: Int) = ItemView(id, "I$id", n, null)
        val bag = listOf(item(17, 3), item(2, 5), item(14, 1), item(6, 0), item(13, 4), item(851, 2), item(576, 1))
        val game = activeGame
        try {
            for (kind in listOf(GameKind.BLACK, GameKind.WHITE, GameKind.BLACK2, GameKind.WHITE2)) {
                activeGame = kind
                assertEquals(listOf(2, 14, 13, 576), BattleBall.balls(bag).map { it.itemId })
                assertEquals(13, BattleBall.pick(bag, last = 13)?.itemId)
                assertEquals(DsBallThrow.Slot(2), dsBallThrow(BattleBall.balls(bag), 13, Gen4BallCursor(0, 0, 0)))
            }
            activeGame = GameKind.EMERALD
            assertEquals(emptyList<Int>(), BattleBall.balls(bag).map { it.itemId })
        } finally { activeGame = game }
    }

    @Test
    fun onlyWhereTheGameWouldLetYou() {
        val mon = MonView(species = 25, name = "A", level = 5, hp = 10, maxHp = 10, status = "", types = emptyList(), iconAsset = null)
        val wild = SnapshotView(connected = true, inBattle = true, isTrainerBattle = false, battleOpponent = listOf(mon), party = listOf(mon))
        assertTrue(BattleBall.canThrow(wild))
        assertFalse(BattleBall.canThrow(wild.copy(isTrainerBattle = true)))
        assertFalse(BattleBall.canThrow(wild.copy(battleOpponent = listOf(mon, mon))))
        assertFalse(BattleBall.canThrow(wild.copy(inBattle = false)))
        val full = wild.copy(party = List(6) { mon })
        assertFalse(BattleBall.canThrow(full))
        assertTrue(BattleBall.canThrow(full.copy(pcBoxes = BoxesView(0, listOf(BoxView("1", 0, List(30) { if (it == 29) null else mon }))))))
        assertFalse(BattleBall.canThrow(full.copy(pcBoxes = BoxesView(0, listOf(BoxView("1", 0, List(30) { mon }))))))
    }
}
