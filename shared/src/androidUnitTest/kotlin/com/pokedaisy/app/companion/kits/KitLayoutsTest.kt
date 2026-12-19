package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The party, battle, box, bag and wild records a kit spells out itself (since 1.7.2): [KitLayoutChecks], KitNode.pocketOrder. */
class KitLayoutsTest {
    private fun kit(config: String) = GameKits.read(
        """
        format = 1
        [kit]
        id = 'a.layouts'
        name = 'Layouts'
        author = 'Me'
        version = 1
        [game]
        title = 'T'
        engine = 'emerald'
        crc32 = '00000001'
        [config]
        base = 'emerald_retail'
        """.trimIndent() + "\n" + config.trimIndent(),
        official = false,
    ).config!!

    private fun refused(config: String, what: String) {
        val e = assertThrows(KitError::class.java) { kit(config) }
        assertTrue("\"${e.message}\" should say \"$what\"", what in e.message!!)
    }

    @Test fun aKitSpellsOutItsRecords() {
        val c = kit(
            """
            monStride = 104
            bagPocketOrder = ['ITEMS', 'MEDICINE', 'POKE_BALLS', 'TM_HM', 'BERRIES', 'KEY_ITEMS']
            [config.partyMonLayout]
            base = 'VANILLA_PARTY_MON'
            size = 104
            shinyBelow = 64
            [config.battleMonLayout]
            base = 'EXPANSION_BATTLE_MON'
            size = 0x8C
            type3 = 0x24
            [config.pcStorage]
            boxes = 18
            [config.pcStorage.expansionSpecies]
            table = 0x089C83D0
            stride = 0x10C
            count = 1573
            """,
        )
        assertEquals(VANILLA_PARTY_MON.copy(size = 104, shinyBelow = 64), c.partyMonLayout)
        assertEquals(EXPANSION_BATTLE_MON.copy(size = 0x8C, type3 = 0x24), c.battleMonLayout)
        assertEquals(PcStorageLayout(boxes = 18, expansionSpecies = PcSpeciesInfo(0x089C83D0L, 0x10C, 1573)), c.pcStorage)
        val order = listOf(POCKET_ITEMS, POCKET_MEDICINE, POCKET_POKE_BALLS, POCKET_TM_HM, POCKET_BERRIES, POCKET_KEY_ITEMS)
        assertEquals(order, c.bagPocketOrder)
        // Medicine is a pocket of its own in that bag, so it gets a tab; the usual five leave the tabs alone.
        assertEquals(order, kitPocketTabs(c.bagPocketOrder))
        assertNull(kitPocketTabs(EMERALD_BAG_POCKET_ORDER))
        // Vanilla's, spelled out, is vanilla's: what compares layouts (moving Pokémon between the boxes) still knows it.
        assertEquals(VANILLA_PC_STORAGE, kit("[config.pcStorage]\nboxes = 14").pcStorage)
    }

    @Test fun aPlaintextBoxWithItsOwnFormat() {
        val c = kit("[config.pcStorage]\nboxes = 15\nrecordSize = 0x4C\nformat = 'PLAIN'\nmagic = 0xFFFFFFFE")
        assertEquals(PcStorageLayout(boxes = 15, recordSize = 0x4C, format = BoxRecordFormat.PLAIN, magic = 0xFFFFFFFEL), c.pcStorage)
        refused("[config.pcStorage]\nformat = 'ZIPPED'", "ZIPPED")
    }

    @Test fun nothingOutsideTheRecord() {
        refused("[config.partyMonLayout]\nstatus = 0x62", "`config.partyMonLayout.status` (+0x62) is outside the 100-byte record")
        refused("[config.partyMonLayout]\nsize = 104", "`config.monStride` is the party layout's size (104)")
        refused("[config.partyMonLayout]\nnicknameOff = 95", "nicknameOff")
        refused("[config.partyMonLayout]\nhpBits = 40", "hpBits")
        refused("[config.battleMonLayout]\nbase = 'VANILLA_BATTLE_MON'\nmoves = 0x54", "moves")
        refused("[config.battleMonLayout]\nsize = 0x58", "moves")   // without a base, every field is the kit's to give
        refused("[config.pcStorage]\nboxes = 900", "boxes")
        refused("[config.pcStorage]\nformat = 'CFRU'\nrecordSize = 58", "go together")
        refused("bagPocketOrder = ['ITEMS', 'SOCKS']", "SOCKS")
        refused("[config.partyMonLayout]\nsocks = 1", "socks")
    }

    @Test fun wildHeadersAndOddsOfItsOwn() {
        val g = "[config.guideTables]\nbase = 'GUIDE_TABLES_EMERALD'\n"
        val odds = "[config.guideTables.wildLayout.odds]\nland = [10, 10, 10, 10, 10, 10, 10, 10, 5, 5, 5, 5]\nwater = [60, 30, 5, 4, 1]\n" +
            "rockSmash = [60, 30, 5, 4, 1]\noldRod = [70, 30]\ngoodRod = [60, 20, 20]\nsuperRod = "
        val w = kit("$g[config.guideTables.wildLayout]\nstride = 24\nfishing = 4\n$odds[40, 40, 15, 4, 1]").guideTables!!.wildLayout!!
        assertEquals(24 to 4, w.stride to w.fishing)
        assertEquals(WildOdds.GEN3.copy(land = listOf(10, 10, 10, 10, 10, 10, 10, 10, 5, 5, 5, 5)), w.odds)
        refused("$g[config.guideTables.wildLayout]\nstride = 20\nfishing = 4", "fishing")
        refused("$g[config.guideTables.wildLayout]\nstride = 20\n$odds[40, 40, 15, 4, 2]", "superRod")
    }

    /** The rules are ones the app's own games keep: none of their layouts would be refused in a kit. */
    @Test fun everyGameTheAppReadsKeepsTheRules() {
        for (c in BestEffort.candidates) KitLayoutChecks.check(c.cfg, null, c.kind.name)
    }
}
