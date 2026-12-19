package com.pokedaisy.app

import com.pokedaisy.app.companion.GameBattleRetry
import com.pokedaisy.app.companion.PreferenceStore
import com.pokedaisy.app.companion.data.GEN1_BLUE
import com.pokedaisy.app.companion.data.GEN1_RED
import com.pokedaisy.app.companion.data.GEN1_YELLOW
import com.pokedaisy.app.companion.data.GEN2_CRYSTAL
import com.pokedaisy.app.companion.data.GEN2_GOLD
import com.pokedaisy.app.companion.data.GEN2_SILVER
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.Gen1Config
import com.pokedaisy.app.companion.data.Gen2Config
import com.pokedaisy.app.companion.data.MemoryReader
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.Telemetry
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.buildSnapshotView
import com.pokedaisy.app.companion.data.readGen1Telemetry
import com.pokedaisy.app.companion.data.readGen2Telemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * BOSS RETRY ([GameBattleRetry]) on the Game Boy games, fed by the readers the app samples with, against the running game
 * (mgba_dump headless, [GbLiveGame]): a trainer battle started the game's own way (Gen 1: wCurOpponent / wTrainerNo on the
 * field, which the overworld loop turns into a battle; Gen 2: a queued map script `loadtrainer` / `startbattle` /
 * `reloadmapafterbattle`, the trainers' own), lost (the party at 0 HP but the lead's 1, the foe given 999), and the
 * sample after it must ask; a won one (the foe at 1 HP) must not.
 *
 * Opt-in (Docker, the ROMs and the collected saves): POKEDAISY_GB_LIVE=1 make test-quick T='*GbBossRetryLiveTest'.
 */
class GbBossRetryLiveTest {
    private val roms = File(RETAIL_ROM_DIR).parentFile
    /** GB_RETRY_SHOTS=<dir>: a PPM of the screen every 20 samples. */
    private val shots = System.getenv("GB_RETRY_SHOTS")?.let { File(it).also { d -> d.mkdirs() } }
    private val saves = File(System.getenv("GB_CENTER_SAVES") ?: File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA").path)

    private class Store : PreferenceStore {
        val m = HashMap<String, Any?>()
        override fun keys() = m.keys
        override fun contains(key: String) = key in m
        override fun getBoolean(key: String, default: Boolean) = m[key] as? Boolean ?: default
        override fun getInt(key: String, default: Int) = m[key] as? Int ?: default
        override fun getLong(key: String, default: Long) = m[key] as? Long ?: default
        override fun getFloat(key: String, default: Float) = m[key] as? Float ?: default
        override fun getString(key: String, default: String?) = m[key] as? String ?: default
        override fun write(values: Map<String, Any?>) { m.putAll(values) }
    }

    /** RAM by WRAM bank ([com.pokedaisy.app.companion.data.wramx] addresses), through mgba_dump's gbpeek / gbpoke. */
    private class Ram(val g: GbLiveGame) : MemoryReader {
        private fun bankOf(addr: Long) = ((addr shr 16).toInt()).takeIf { it != 0 } ?: if ((addr and 0xFFFF) >= 0xD000) 1 else 0
        override fun readCoreMemory(addr: Long, size: Int): ByteArray {
            val a = (addr and 0xFFFF).toInt()
            val out = ByteArray(size)
            var done = 0
            while (done < size) {
                val n = minOf(256, size - done)
                val line = g.ask("gbpeek %x %x %x".format(bankOf(addr), a + done, n), "gbpeek ")
                line.substringAfter(": ").trim().split(' ').forEachIndexed { i, h -> out[done + i] = h.toInt(16).toByte() }
                done += n
            }
            return out
        }
        fun u8(addr: Long) = readCoreMemory(addr, 1)[0].toInt() and 0xFF
        fun poke(addr: Long, vararg b: Int) =
            g.run("gbpoke %x %x %s".format(bankOf(addr), (addr and 0xFFFF).toInt(), b.joinToString(" ") { "%02x".format(it) }))
    }

    /** Where a battle is set up and lost, per game. */
    private class Shape(
        val kind: GameKind,
        val read: (MemoryReader) -> Telemetry,
        val battleFlag: Long,           // wIsInBattle / wBattleMode
        val partyCount: Long, val partyMons: Long, val monSize: Int, val monHp: Int,
        val battleMonHp: Long, val enemyMonHp: Long, val enemyMaxHp: Long,
        val boot: List<String>,
        val options: Long,              // wOptions: BATTLE_SHIFT (bit 6) set = no "switch Pokemon?" after each foe
        val start: (Ram) -> Unit,
    )

    private val gen1Boot = listOf("wait 1600", "hold START 3", "wait 200", "hold A 3", "wait 120", "hold A 3", "wait 300")
    private val yellowBoot = listOf("wait 400", "press START", "wait 200", "press START", "wait 120") +
        List(4) { listOf("press A", "wait 90") }.flatten() + listOf("press A", "wait 300", "press A", "wait 200", "press A", "wait 300")
    private val gen2Boot = listOf("wait 600", "hold START 3", "wait 200", "hold A 3", "wait 120", "hold A 3", "wait 120", "hold A 3", "wait 300")
    private val crystalBoot = gen2Boot.dropLast(1) + listOf("wait 120", "hold A 3", "wait 300")

    /** Gen 1: a YOUNGSTER's first team (OPP_YOUNGSTER 201, trainer 1) through wCurOpponent / wTrainerNo. */
    private fun gen1(kind: GameKind, cfg: Gen1Config, curOpponent: Long, options: Long, boot: List<String> = gen1Boot) = Shape(
        kind, { readGen1Telemetry(it, cfg) }, cfg.isInBattle, cfg.partyCount, cfg.partyMons, 44, 0x01,
        cfg.battleMon + 1, cfg.enemyMon + 1, cfg.enemyMon + 0x0F, boot, options,
    ) { r -> r.poke(curOpponent + 4, 1); r.poke(curOpponent, 201) }

    /**
     * Gen 2: `winlosstext` (an empty line: without one Crystal hung on the win's) / `loadtrainer YOUNGSTER, 1` / `startbattle` / `reloadmapafterbattle` / `end` written to free WRAM0 ([script], the
     * trade evolutions' place) and queued as a map script (wMapReentryScript*).
     */
    private fun gen2(kind: GameKind, cfg: Gen2Config, script: Int, queue: Long, ops: IntArray, options: Long, boot: List<String> = gen2Boot) = Shape(
        kind, { readGen2Telemetry(it, cfg) }, cfg.battleMode, cfg.partyCount, cfg.partyMons, 48, 0x22,
        cfg.battleMon + 0x10, cfg.enemyMon + 0x10, cfg.enemyMon + 0x12, boot, options,
    ) { r ->
        val text = script + 11   // an empty text (TX_START, "@", TX_END) for the win / loss lines
        r.poke(script.toLong(), ops[4], text and 0xFF, text shr 8, text and 0xFF, text shr 8, ops[0], 0x16, 0x01, ops[1], ops[2], ops[3], 0x00, 0x50, 0x50)
        r.poke(queue + 1, 0x01, script and 0xFF, script shr 8)
        r.poke(queue, 1)
    }

    private val goldOps = intArrayOf(0x5D, 0x5E, 0x5F, 0x90, 0x63)
    private val crystalOps = intArrayOf(0x5E, 0x5F, 0x60, 0x91, 0x64)

    @Test fun red() = run("gbc/Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb", "Pokemon - Red Version (USA, Europe) (SGB Enhanced).sav", gen1(GameKind.RED, GEN1_RED, 0xD059, 0xD355))
    @Test fun blue() = run("gbc/Pokemon - Blue Version (USA, Europe) (SGB Enhanced).gb", "Pokemon - Blue Version (USA, Europe) (SGB Enhanced).sav", gen1(GameKind.BLUE, GEN1_BLUE, 0xD059, 0xD355))
    @Test fun yellow() = run("gbc/Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb", "Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).sav",
        gen1(GameKind.YELLOW, GEN1_YELLOW, 0xD058, 0xD354, yellowBoot))
    @Test fun gold() = run("gbc/Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).sav",
        gen2(GameKind.GOLD, GEN2_GOLD, 0xC1D9, 0x1D183, goldOps, 0x1D199))
    @Test fun silver() = run("gbc/Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).sav",
        gen2(GameKind.SILVER, GEN2_SILVER, 0xC1D9, 0x1D183, goldOps, 0x1D199))
    @Test fun crystal() = run("gbc/Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc", "Pokemon - Crystal Version (USA, Europe) (Rev 1).sav",
        gen2(GameKind.CRYSTAL, GEN2_CRYSTAL, 0xCFD8, 0x1D45C, crystalOps, 0xCFCC, crystalBoot))

    private fun run(romName: String, saveName: String, s: Shape) {
        assumeTrue("POKEDAISY_GB_LIVE not set", System.getenv("POKEDAISY_GB_LIVE") != null)
        val rom = File(roms, romName)
        val save = File(saves, saveName)
        assumeTrue("ROM / save not on this machine", rom.isFile && save.isFile)
        activeGame = s.kind
        // Each battle from its own boot: a state loaded back in Crystal hung its next battle (a foe fainting left the screen there).
        for (lose in listOf(true, false)) GbLiveGame(rom, save, log = { println("  mgba_dump: $it") }).use { g ->
            val r = Ram(g)
            g.run(*s.boot.toTypedArray())
            if (lose) assertTrue("lost: asked", battle(g, r, s, lose = true))
            else assertFalse("won: not asked", battle(g, r, s, lose = false))
        }
    }

    /** One trainer battle from the field, sampled every 30 frames as the app does: whether BOSS RETRY asked after it. */
    private fun battle(g: GbLiveGame, r: Ram, s: Shape, lose: Boolean): Boolean {
        val retry = GameBattleRetry(com.pokedaisy.app.Prefs(Store())).also { it.set(true) }
        var captures = 0
        fun sample() = retry.observe(buildSnapshotView(s.read(r)), allowed = true) { captures++; true }
        sample()
        if (!lose) r.poke(s.options, r.u8(s.options) or 0x40)
        s.start(r)
        var started = false
        for (i in 0 until 40) {
            g.run("wait 30")
            if (r.u8(s.battleFlag) == 2) { started = true; break }
        }
        assertTrue("a trainer battle started", started)
        g.run("wait 240")
        // Lost: the whole party at 0 HP but the battler out (1 HP), the foe at 999. Won: each foe at 1 HP, the battle style SET.
        val n = r.u8(s.partyCount)
        if (lose) {
            for (i in 0 until n) r.poke(s.partyMons + i * s.monSize + s.monHp, 0, 0)
            r.poke(s.battleMonHp, 0, 1)
            r.poke(s.enemyMaxHp, 0x03, 0xE7); r.poke(s.enemyMonHp, 0x03, 0xE7)
        }
        var asked = false
        var ended = 0
        for (i in 0 until 400) {
            if (!lose && r.u8(s.battleFlag) == 2 && r.u8(s.enemyMonHp + 1) > 1) r.poke(s.enemyMonHp, 0, 1)
            g.run("hold A 3", "wait 27")
            sample()
            if (retry.asking) asked = true
            val flag = r.u8(s.battleFlag)
            if (i % 10 == 0) println("  ${s.kind} lose=$lose #$i: battle $flag, HP ${r.u8(s.battleMonHp + 1)} vs ${r.u8(s.enemyMonHp + 1)}")
            shots?.let { if (i % 20 == 0) g.shot(File(it, "${s.kind}-$lose-%03d.ppm".format(i))) }
            if (flag != 1 && flag != 2) { if (++ended >= 8) break } else ended = 0
            if (!lose && i % 4 == 3) g.run("hold B 3", "wait 10")   // "learn a new move?" and the like: no (now and then: Gen 2 drops the A after FIGHT)
        }
        assertTrue("the battle ended", ended >= 8)
        assertEquals("one state at the battle's start", 1, captures)
        println("${s.kind} lose=$lose: asked=$asked, party HP after ${(0 until n).map { i ->
            r.readCoreMemory(s.partyMons + i * s.monSize + s.monHp, 2).let { ((it[0].toInt() and 0xFF) shl 8) or (it[1].toInt() and 0xFF) } }}")
        return asked
    }
}
