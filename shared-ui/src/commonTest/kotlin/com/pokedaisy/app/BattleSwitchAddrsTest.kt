package com.pokedaisy.app

import com.pokedaisy.app.companion.TelemetryStore
import com.pokedaisy.app.companion.data.GameKind
import kotlin.test.*

class BattleSwitchAddrsTest {
    private val telemetry = TelemetryStore()

    @Test fun fireRedRequiresTheVerifiedRevision() {
        assertNull(battleSwitchAddrsFor(telemetry, GameKind.FIRERED, "BPRE", 0))
        assertEquals(0x0203B0A0L, battleSwitchAddrsFor(telemetry, GameKind.FIRERED, "BPRE", 1)?.partyMenu)
        assertNull(battleSwitchAddrsFor(telemetry, null, "BPRE", 1))
    }

    @Test fun emeraldAndPackedGridHacksKeepTheirOwnLayouts() {
        val emerald = battleSwitchAddrsFor(telemetry, GameKind.EMERALD, "BPEE", 0)!!
        assertEquals(0x0203CEC8L, emerald.partyMenu)
        assertEquals(100, emerald.monStride)
        assertFalse(emerald.grid)
        val rowe = battleSwitchAddrsFor(telemetry, GameKind.ROWE, "BPEE", 0)!!
        assertEquals(0x4C, rowe.monStride)
        assertTrue(rowe.grid)
    }

    /** Royal Sapphire runs as an Emerald hack (its own names), but its switch is Ruby / Sapphire's cursor sprite, not the
     * Recharged Emerald line's gPartyMenu (it has none: that line answered null and the switch never came). */
    @Test fun royalSapphireSteersLikeSapphire() {
        val game = com.pokedaisy.app.companion.data.activeGame
        val hack = com.pokedaisy.app.companion.data.emeraldHack
        val cfg = com.pokedaisy.app.companion.data.activeNativeConfig
        try {
            com.pokedaisy.app.companion.data.activeGame = GameKind.EMERALD
            com.pokedaisy.app.companion.data.emeraldHack =
                com.pokedaisy.app.companion.data.emeraldHackFor(com.pokedaisy.app.companion.data.NATIVE_ROYAL_SAPPHIRE)
            com.pokedaisy.app.companion.data.activeNativeConfig = com.pokedaisy.app.companion.data.NATIVE_ROYAL_SAPPHIRE
            val rs = battleSwitchAddrsFor(telemetry, GameKind.EMERALD, "AXPE", 1)!!
            assertEquals(0x08001211L, rs.cursorSpriteCallback)
            assertEquals(com.pokedaisy.app.companion.data.NATIVE_ROYAL_SAPPHIRE.playerParty, rs.party)
        } finally {
            com.pokedaisy.app.companion.data.activeGame = game
            com.pokedaisy.app.companion.data.emeraldHack = hack
            com.pokedaisy.app.companion.data.activeNativeConfig = cfg
        }
    }

    /** Light Platinum+ is retail Ruby rev 0 edited in place, run as an Emerald hack: Ruby's cursor sprite steers it too. */
    @Test fun lightPlatinumSteersLikeRuby() {
        val game = com.pokedaisy.app.companion.data.activeGame
        val hack = com.pokedaisy.app.companion.data.emeraldHack
        val cfg = com.pokedaisy.app.companion.data.activeNativeConfig
        try {
            com.pokedaisy.app.companion.data.activeGame = GameKind.EMERALD
            com.pokedaisy.app.companion.data.emeraldHack =
                com.pokedaisy.app.companion.data.emeraldHackFor(com.pokedaisy.app.companion.data.NATIVE_LIGHT_PLATINUM)
            com.pokedaisy.app.companion.data.activeNativeConfig = com.pokedaisy.app.companion.data.NATIVE_LIGHT_PLATINUM
            val rs = battleSwitchAddrsFor(telemetry, GameKind.EMERALD, "AXVE", 0)!!
            assertEquals(0x08001211L, rs.cursorSpriteCallback)
            assertEquals(com.pokedaisy.app.companion.data.NATIVE_LIGHT_PLATINUM.playerParty, rs.party)
        } finally {
            com.pokedaisy.app.companion.data.activeGame = game
            com.pokedaisy.app.companion.data.emeraldHack = hack
            com.pokedaisy.app.companion.data.activeNativeConfig = cfg
        }
    }
}

/** A game kit's POKéMON switch ([kitSwitchAddrs]): the kit's own gPartyMenu, else the built-in line only for the same party. */
class KitSwitchAddrsTest {
    private fun kit(config: String, battle: String = "") = com.pokedaisy.app.companion.kits.GameKits.read("""
        |format = 1
        |[kit]
        |id = 'test.switch'
        |name = 'Test'
        |author = 'Test'
        |version = 1
        |[game]
        |title = 'Test'
        |engine = 'emerald'
        |crc32 = '00000001'
        |[config]
        |base = 'emerald'
        |$config
        |$battle
    """.trimMargin(), official = false)

    private val emerald = BattleInputController.SwitchAddrs(partyMenu = 0x0203CEC8L, party = 0x020244ECL)

    @Test fun aKitOnRetailsRamKeepsTheBuiltInLine() {
        assertEquals(emerald, kitSwitchAddrs(kit(""), emerald))
        assertEquals(emerald.copy(grid = true), kitSwitchAddrs(kit("", "[battle]\npartyGrid = true"), emerald))
    }

    @Test fun aMovedPartyNeverGetsRetailsPartyMenu() {
        assertNull(kitSwitchAddrs(kit("playerParty = 0x02025000"), emerald))
        val named = kitSwitchAddrs(kit("playerParty = 0x02025000\npartyMenu = 0x0203D000", "[battle]\npartyGrid = true"), emerald)
        assertEquals(BattleInputController.SwitchAddrs(partyMenu = 0x0203D000L, party = 0x02025000L, grid = true), named)
    }
}
