package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Battle Revolution's battle read off the `pbr_battle*` fixtures (cut by native-capture/wii_dump/cut_fixture.py: only the
 * regions the reader follows), against what the game showed (their READMEs).
 */
class PbrReaderTest {
    /** A cut fixture: `regions.txt` lines `ADDRESS SIZE FILE`, each piece read where it was. */
    private class Regions(name: String) : MemoryReader {
        private val dir = FixtureMemoryReader.dir(name)
        private val pieces = File(dir, "regions.txt").readLines().filter { it.isNotBlank() }.map { line ->
            val (addr, _, file) = line.trim().split(Regex("\\s+"))
            addr.removePrefix("0x").toLong(16) to File(dir, file).readBytes()
        }

        override fun readCoreMemory(addr: Long, size: Int): ByteArray {
            for ((base, data) in pieces) {
                if (addr >= base && addr + size <= base + data.size) {
                    val at = (addr - base).toInt()
                    return data.copyOfRange(at, at + size)
                }
            }
            throw TelemetryDecodeException("0x${addr.toString(16)}+$size isn't in the fixture")
        }
    }

    @Test fun readsBothBattlersAtTheMoveMenu() {
        val r = Regions("pbr_battle")
        val t = PbrReader.read(r)
        assertTrue(t.inBattle)
        assertFalse(t.isDoubleBattle)
        assertEquals(BATTLE_INPUT_MOVE_SELECT, t.battleInputState)
        val ivysaur = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(2, ivysaur.species)
        assertEquals(50, ivysaur.level)
        assertEquals(140 to 140, ivysaur.hp to ivysaur.maxHp)
        assertEquals(listOf(345, 92, 73, 15), ivysaur.moves.toList())
        assertEquals(listOf(20, 10, 10, 30), ivysaur.pp.toList())
        assertEquals(12 to 3, ivysaur.type1 to ivysaur.type2)   // GRASS / POISON
        assertEquals(65, ivysaur.ability)                         // Overgrow
        assertEquals(239, ivysaur.item)
        assertEquals(listOf(67, 96, 66, 78, 88), ivysaur.stats!!.toList())
        val butterfree = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(12, butterfree.species)
        assertEquals(122, butterfree.maxHp)
        assertEquals(listOf(318, 60, 79, 219), butterfree.moves.toList())
        assertEquals(6 to 2, butterfree.type1 to butterfree.type2)   // BUG / FLYING
        // The move menu's focus: Magical Leaf, the first.
        assertEquals(0, PbrReader.focus(r))
        assertEquals(PbrReader.SELECTING_MOVE, PbrReader.selection(r))
    }

    @Test fun readsBothTeams() {
        val t = PbrReader.read(Regions("pbr_battle"))
        assertEquals(listOf(2, 5, 8), t.party.map { it.species })
        assertEquals(listOf("IVYSAUR", "CHARMELEON", "WARTORTLE"), t.party.map { it.nickname })
        assertEquals(listOf(424, 82, 241, 44), t.party[1].moves.toList())
        assertEquals(listOf(12, 390, 77), t.enemyParty.map { it.species })   // BUTTERFREE, CHIMCHAR, PONYTA
        assertEquals(0, t.enemyActive)
        assertEquals(t.enemyParty, t.battleFoes)
        assertTrue(t.isTrainerBattle == true)
    }

    @Test fun followsTheTurn() {
        val t = PbrReader.read(Regions("pbr_battle_asleep"))
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
        assertEquals(PbrReader.SELECTING_ACTION, PbrReader.selection(Regions("pbr_battle_asleep")))
        // IVYSAUR asleep (Gen 4's sleep counter, the status' low 3 bits), BUTTERFREE's Sleep Powder down to 13 PP, in the
        // battler and in its party record.
        assertTrue(t.battleMons[BATTLE_POS_PLAYER_LEFT].status1 and 7L in 1L..7L)
        assertEquals(13, t.battleMons[BATTLE_POS_OPPONENT_LEFT].pp[2])
        assertEquals(13, t.enemyParty[0].pp[2])
    }

    @Test fun readsAFaintsPartyScreenAsTheParty() {
        // The turn's selection state (0x0D), the party screen's flag up: the companion's cards pick on it.
        val r = Regions("pbr_battle_faint")
        val t = PbrReader.read(r)
        assertEquals(BATTLE_INPUT_PARTY_OPEN, t.battleInputState)
        assertTrue(PbrReader.partyScreen(r))
        assertEquals(PbrReader.MENU_PARTY, PbrReader.lastMenu(r))
        assertEquals(0, t.battleMons[BATTLE_POS_PLAYER_LEFT].hp)   // RHYHORN, fainted
        assertEquals(listOf(1, 0, 2, 3, 4, 5), PbrReader.partyOrder(r).toList())
        // Elsewhere the flag is down (the action menu's fixture has no such region: read as down).
        assertFalse(PbrReader.partyScreen(Regions("pbr_battle_asleep")))
    }

    @Test fun keepsTheBenchedPokemonsHpAfterASwitch() {
        val t = PbrReader.read(Regions("pbr_battle_switch"))
        val out = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(111, out.species)   // RHYHORN
        assertEquals(131 to 143, out.hp to out.maxHp)
        assertEquals(listOf(18, 111, 148), t.party.map { it.species })   // PIDGEOT, RHYHORN, DRAGONAIR
        // As the game's own screens show them: DRAGONAIR female, the others male.
        assertEquals(listOf(GENDER_SYMBOL_MALE, GENDER_SYMBOL_MALE, GENDER_SYMBOL_FEMALE), t.party.map { it.genderSymbol })
        assertEquals(119 to 144, t.party[0].hp to t.party[0].maxHp)
        assertEquals(66, t.battleMons[BATTLE_POS_OPPONENT_LEFT].hp)
        assertEquals(66, t.enemyParty[0].hp)
        // The party screen's places after the switch: RHYHORN (record 1) first, then PIDGEOT, DRAGONAIR (the game's
        // screen, headless).
        assertEquals(listOf(1, 0, 2, 3, 4, 5), PbrReader.partyOrder(Regions("pbr_battle_switch")).toList())
    }
}
