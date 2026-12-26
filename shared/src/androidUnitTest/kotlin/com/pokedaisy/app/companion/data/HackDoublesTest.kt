package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The ROM hacks whose double battles were played headless ([gen3DoublesRuleFor]): each detected from its ROM file over a capture
 * of its first battler's target screen, the sampler hands out its target handler and rule, the cursor is found (or named by the
 * config) where the game keeps it, on battler 1 as the screen opens, and the screen offers every battler but the one choosing.
 * Skips a ROM or fixture that isn't here.
 */
class HackDoublesTest {
    private data class Case(val rom: String, val fixture: String, val cfg: NativeConfig, val rule: Gen3TargetRule, val cursor: Long)

    private val cases = listOf(
        Case("Pokemon Light Platinum (Light Platinum+) (2026-07-25).gba", "light_platinum_b_double_target", NATIVE_LIGHT_PLATINUM_B, Gen3TargetRule.RETAIL, 0x03004344),
        Case("Pokemon Light Platinum (Light Platinum+).gba", "light_platinum_double_target", NATIVE_LIGHT_PLATINUM, Gen3TargetRule.RETAIL, 0x03004344),
        Case("Pokemon Royal Sapphire (v1.7).gba", "royal_sapphire_double_target", NATIVE_ROYAL_SAPPHIRE, Gen3TargetRule.RETAIL, 0x03004344),
        Case("Pokemon Elysium (v2.5.0) (Part B).gba", "elysium_b_double_target", NATIVE_ELYSIUM_B, Gen3TargetRule.RETAIL, 0x03004FF4),
        Case("Pokemon FireRed & LeafGreen+ (v1.5.1).gba", "frlg_plus_double_target", NATIVE_FRLG_PLUS, Gen3TargetRule.RETAIL, 0x03004FF4),
        Case("Pokemon Rhythm (v1.7.1).gba", "rhythm_v1_7_1_double_target", NATIVE_RHYTHM_V1_7_1, Gen3TargetRule.CFRU, 0x03004FF4),
    )

    @Test
    fun theProvenHacksTargetScreens() {
        val here = FixtureMemoryReader.keys().toSet()
        var checked = 0
        for (c in cases) {
            val file = File(RETAIL_ROM_DIR + c.rom)
            if (!file.isFile || c.fixture !in here) continue
            val bytes = file.readBytes()
            val ram = FixtureMemoryReader.load(c.fixture)
            val bus = RomFileReader(bytes).withRam(ram)
            val before = EmulatorCore.current
            EmulatorCore.current = object : EmulatorCore {
                override fun readBytes(addr: Long, len: Int) = bus.readCoreMemory(addr, len)
                override fun readInto(addr: Long, dst: ByteArray): Boolean { bus.readCoreMemory(addr, dst.size).copyInto(dst); return true }
                override fun romCode() = String(bytes, 0xAC, 4, Charsets.US_ASCII)
                override fun romSize() = bytes.size.toLong()
                override fun platform() = EmulatorCore.PLATFORM_GBA
                override fun romRead(off: Long, len: Int): ByteArray? = null
            }
            try {
                val sampler = TelemetrySampler()
                sampler.sample(bus)
                val known = sampler.knownDoubles
                assertNotNull(c.rom, known)
                val d = known!!
                assertEquals(c.rom, c.rule, d.rule)
                assertEquals(c.rom, c.cfg.handleInputChooseTarget or 1, d.handler or 1)
                // The first battler's controller is that handler: the screen is the one the rule describes.
                assertEquals(c.rom, d.handler or 1, u32le(ram.readCoreMemory(c.cfg.battlerControllerFuncs, 4), 0))
                val read: (Long, Int) -> ByteArray? = { a, n -> bus.readCoreMemory(a, n) }
                val at = d.cursor.takeIf { it != 0L } ?: TargetCursor.find(d.handler, read)
                assertEquals(c.rom, c.cursor, at)
                assertEquals(c.rom, 1, ram.readCoreMemory(c.cursor, 1)[0].toInt())
                val moves = TargetCursor.moveTable(d.handler, read)
                assertNotNull(c.rom, moves)
                val players = listOf(BATTLE_POS_PLAYER_LEFT, BATTLE_POS_PLAYER_RIGHT)
                val foes = listOf(BATTLE_POS_OPPONENT_LEFT, BATTLE_POS_OPPONENT_RIGHT)
                assertEquals(c.rom, listOf(TARGET_FOE_LEFT, TARGET_FOE_RIGHT, TARGET_PLAYER_RIGHT),
                    gen3TargetScreen(1, 0, players, foes, d.rule, 0)?.boxes)
                checked++
            } finally { EmulatorCore.current = before }
        }
        println("HackDoublesTest: $checked hacks")
        assumeTrue("no hack ROM / fixture here", checked > 0)
    }
}
