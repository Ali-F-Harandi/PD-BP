package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.data.*
import com.pokedaisy.app.game.GameSession
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** A DS cart that starts brings its AREA maps with it, and the next game takes them away (skipped without the cart). */
class DsAreaMapStartTest {
    private val gba = File(System.getProperty("romDir") ?: "${System.getProperty("user.home")}/Downloads/Game ROMs & Emulation/gba")
    private val rom = File(gba.parentFile, "nds/Pokemon - HeartGold Version (USA).nds")

    @After fun leave() = DsAreaMap.start(null)

    @Test fun aDsGameStartsWithItsAreaMaps() {
        assumeTrue("no ${rom.name}", rom.isFile)
        val telemetry = TelemetryStore()
        val calls = object : GameCalls {
            override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
            override fun read(addr: Long, len: Int) = ByteArray(len)
            override fun write(addr: Long, bytes: ByteArray) = false
        }
        val patcher = object : RomOptionPatcher {
            override fun unpatch() {}
            override fun patch(expectAt: Long, expect: ByteArray, at: Long, value: ByteArray) = true
        }
        val runtime = GameRuntime(GameSession(calls, { true }) { _, _ -> }, telemetry, Prefs(PrefsCompanionSettingsTest.Store()),
            GameBattleInput(telemetry, null, 0), patcher, { true })
        try {
            runtime.start(rom.toOkioPath(), null, 1, gba = false, nds = true)
            assertNotNull(DsAreaMap.tables())
            runtime.start(rom.toOkioPath(), null, 2, gba = false, nds = false)
            assertNull(DsAreaMap.tables())
        } finally { runtime.close() }
    }
}
