package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PcFns.setupScript] is ScriptContext_SetupScript, never RunScriptImmediately: the two look alike, but that one runs the
 * script to its end at once, so the PC's `waitstate` never returned and R.O.W.E.'s PC said "It can't be used here"
 * everywhere (a website report on 1.7.1 beta 5).
 */
class PcSetupScriptTest {
    /** RunScriptImmediately's loop: `cmp r0, #1; beq` back, within its first words. */
    private fun runsAtOnce(code: ByteArray): Boolean = (0 until code.size - 3 step 2).any {
        code[it] == 0x01.toByte() && code[it + 1] == 0x28.toByte() && code[it + 2] < 0 && code[it + 3] == 0xD0.toByte()
    }

    @Test
    fun theScriptIsSetUpNotRunAtOnce() {
        var seen = 0
        for ((name, kind) in listOf("Pokemon R.O.W.E. (v2.1.9.1 Experimental).gba" to GameKind.ROWE,
                "Super Mariomon (v1.5.1 Anniversary).gba" to GameKind.MARIOMON, "Pokemon Emerald Seaglass (v3.0).gba" to GameKind.EMERALD_SEAGLASS,
                "Pokemon Quetzal (Alpha 9.0) (English).gba" to GameKind.QUETZAL, "Pokemon Lazarus (v2.0).gba" to GameKind.LAZARUS,
                "Pokemon Emerald Imperium (v1.3.1).gba" to GameKind.IMPERIUM, "Pokemon SoulGold (v1.2.1).gba" to GameKind.SOULGOLD)) {
            val rom = RomFileReader.load(RETAIL_ROM_DIR + name) ?: continue
            val pc = fieldItemsCandidatesForGame(kind, "BPEE", 0).mapNotNull { it.pc }.filter { pcCodeMatches(it, rom::readCoreMemory) }
            assertEquals(name, 1, pc.size)
            assertFalse(name, runsAtOnce(rom.readCoreMemory(pc.single().setupScript, 44)))
            if (kind == GameKind.ROWE) assertTrue(runsAtOnce(rom.readCoreMemory(0x080D9540L, 44)))
            seen++
        }
        println("PcSetupScriptTest: $seen ROMs")
    }

    /** Journey's two builds: each build's PC table by its own config, its code and specials entry in that ROM only. */
    @Test
    fun journeysPcIsEachBuildsOwn() {
        val before = activeUnmarkedNativeConfig
        try {
            val builds = listOf("Pokemon Journey (v1.0.3).gba" to NATIVE_JOURNEY, "Pokemon Journey (v1.0.4).gba" to NATIVE_JOURNEY_V1_0_4)
            val roms = builds.map { (name, _) -> RomFileReader.load(RETAIL_ROM_DIR + name) }
            for ((i, b) in builds.withIndex()) {
                activeUnmarkedNativeConfig = b.second
                val pc = fieldItemsForGame(GameKind.JOURNEY, "BPRE", 0)?.pc
                assertTrue(b.first, pc != null)
                for ((j, rom) in roms.withIndex()) {
                    rom ?: continue
                    assertEquals("${b.first} on ${builds[j].first}", i == j, pcCodeMatches(pc!!, rom::readCoreMemory))
                    if (i == j) assertFalse(b.first, runsAtOnce(rom.readCoreMemory(pc.setupScript, 44)))
                }
            }
        } finally {
            activeUnmarkedNativeConfig = before
        }
    }
}
