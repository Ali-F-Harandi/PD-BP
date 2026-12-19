package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The battle numbers' fixes from the stack's review: each one pinned by the case that showed it. */
class BattleNumbersReviewTest {
    private val prior = activeGame
    private val priorDir = NdsArt.dir

    @After fun tearDown() {
        activeGame = prior
        NdsArt.dir = priorDir
    }

    private fun mon(types: List<String>, moves: List<MoveView> = emptyList()) =
        MonView(1, "X", 50, 100, 100, "", types, null, moves = moves, battleStats = listOf(100, 100, 100, 100, 100))

    @Test
    fun `Revelation Dance gets the same-type bonus from the type it hits with`() {
        activeGame = GameKind.FIRERED
        // Listed Normal, hits as the user's first type: a Fire / Flying user gets the bonus, as the engines give it.
        val dance = MoveView("REVELATION DANCE", "Normal", 15, 90, vs = listOf(MoveVsFoe("F", "1x", 100)), id = 0)
        val plain = dance.copy(name = "X")
        val user = mon(listOf("Fire", "Flying"))
        val foe = mon(listOf("Water"))
        val withBonus = damageRange(user, foe, dance)!!
        val without = damageRange(user, foe, plain)!!
        assertTrue("${without.maxPct} -> ${withBonus.maxPct}", kotlin.math.abs(without.maxPct * 3 / 2 - withBonus.maxPct) <= 1)
        // A Normal user's hit is Normal and keeps its bonus.
        assertEquals(damageRange(mon(listOf("Normal")), foe, plain)!!.maxPct, damageRange(mon(listOf("Normal")), foe, dance)!!.maxPct)
    }

    @Test
    fun `a DS game's move data is loaded by the sample, not only by move learning`() {
        activeGame = GameKind.PLATINUM
        val dir = kotlin.io.path.createTempDirectory("nds-art").toFile()
        dir.resolve("nds/platinum").mkdirs()
        // Explosion (153): accuracy 100, PP 5, priority 0 - the record NdsArt writes from the cart.
        dir.resolve(DsMoveStats.PLATINUM).writeBytes(ByteArray(4 * 500).also { it[153 * 4] = 100; it[153 * 4 + 1] = 5 })
        NdsArt.dir = dir.toOkioPath()
        assertNull("not loaded yet", DsMoveStats.stats(153))
        // A cold session: the battle's numbers come before any move-learning work, so the sample loads them.
        runCatching { readGen4Telemetry(object : MemoryReader { override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) }, GEN4_PLATINUM_US) }
        assertNotNull(DsMoveStats.stats(153))
        assertEquals("EXPLOSION", DsMoveStats.stats(153)!!.effect)
    }
}
