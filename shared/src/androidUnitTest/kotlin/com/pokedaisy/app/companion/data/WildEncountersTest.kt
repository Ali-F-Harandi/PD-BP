package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * WILD ENCOUNTERS' switch, found in each ROM by StandardWildEncounter's code ([WildEncounters.find]). The retail
 * addresses are the pret decomps' sWildEncountersDisabled / gWildEncountersDisabled; the hacks' were checked by hand
 * (Glazed / Kaizo keep Emerald's code, the CFRU hacks hook StandardWildEncounter into their own, which reads
 * FireRed's; the gcc builds' were walked: warped onto grass (or water) with the `warp` script command, OFF gave 180
 * steps without a battle and NORMAL one within 80). OFF and 50% were walked headless in Route 101's / Route 1's grass
 * (mgba_dump `wild`). Skips a ROM that isn't here.
 */
class WildEncountersTest {
    private val cases = listOf(
        "Pokemon - Emerald Version (USA, Europe).gba" to 0x02038C00L,
        "Pokemon - FireRed Version (USA).gba" to 0x020386DCL,
        // Let's Go Pikachu / Eevee keep rev 0's StandardWildEncounter (its wild Pokémon also walk the grass, which the
        // switch doesn't touch).
        "Pokemon Let's Go Pikachu.gba" to 0x020386DCL,
        "Pokemon Let's Go Eevee (Translation Only).gba" to 0x020386DCL,
        "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba" to 0x020386DCL,
        "Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba" to 0x020386DCL,
        "Pokemon - Ruby Version (USA, Europe) (Rev 1).gba" to 0x0202FF7CL,
        "Pokemon - Sapphire Version (USA, Europe) (Rev 2).gba" to 0x0202FF7CL,
        // Royal Sapphire: retail Sapphire rev 1 edited in place, so its switch is retail's, at retail's address.
        "Pokemon Royal Sapphire (v1.7).gba" to 0x0202FF7CL,
        // Light Platinum+: retail Ruby rev 0 edited in place, its switch at retail's address.
        "Pokemon Light Platinum (Light Platinum+).gba" to 0x0202FF7CL,
        "Pocket Monsters - Emerald (Japan).gba" to 0x020388A0L,
        "Pokemon - Smaragd-Edition (Germany).gba" to 0x02038C00L,
        "Pokemon Glazed (v9.2.0).gba" to 0x02038C00L,
        "Pokemon Emerald Kaizo (v2.0).gba" to 0x02038C00L,
        "Pokemon RiverTeal (2026-12-07).gba" to 0x02038C00L,
        // Emerald Legacy: its own agbcc build of Emerald's code (its ELF's sWildEncountersDisabled).
        "Pokemon Emerald Legacy (v1.1.4).gba" to 0x02038D8CL,
        "Pokemon Gaia (v3.2).gba" to 0x020386DCL,
        "Pokemon Ultra Violet (v1.22).gba" to 0x020386DCL,
        "Pokemon FireRed Reignited (v2.19.5).gba" to 0x02038818L,
        "Pokemon Celia's Stupid Romhack (v1.1.4).gba" to 0x020388D8L,
        "Pokemon Unbound (v2.1.1.1).gba" to 0x020386DCL,
        "Pokemon Unbound (v2.1.1.1) (Spanish v1.25).gba" to 0x020386DCL,
        "Pokemon Unbound (v2.1.1.1) (German v2.1.3).gba" to 0x020386DCL,
        "Pokemon Unbound (v2.1.1.1) (ZA Megas v1.2).gba" to 0x020386DCL,
        "Pokemon Radical Red (v4.1).gba" to 0x020386DCL,
        "Pokemon Amethyst (v1.4.1).gba" to 0x020386DCL,
        "Pokemon Amethyst (v1.4.3).gba" to 0x020386DCL,
        "Pokemon Sword and Shield Ultimate Plus (v1.2.1.2).gba" to 0x020386DCL,
        // gcc builds (pokeemerald-expansion, Recharged Yellow's pokefirered, R.O.W.E.'s fork): the looser shape.
        "Pokemon Lazarus (v2.0).gba" to 0x0201F5C0L,
        "Pokemon SoulGold (v1.1.4).gba" to 0x0203E42CL,
        "Pokemon SoulGold (v1.2).gba" to 0x0203E434L,
        "Pokemon SoulGold (v1.2) (Alt 1).gba" to 0x0203E434L,
        "Pokemon SoulGold (v1.2) (Alt 2).gba" to 0x0203E434L,
        "Pokemon SoulGold (v1.2.1).gba" to 0x0203E35CL,
        "Pokemon SoulGold (v1.2.1) (Alt 1).gba" to 0x0203E35CL,
        "Pokemon Recharged Yellow (v1.8.0).gba" to 0x0203E374L,
        "Pokemon Recharged Yellow (v1.9.0).gba" to 0x0203E39CL,
        "Pokemon Recharged Yellow (v1.9.4).gba" to 0x0203E3A8L,
        "Pokemon Recharged Yellow (v1.9.7).gba" to 0x0203E3A8L,
        "Pokemon Emerald Seaglass (v3.0).gba" to 0x0201D804L,
        "Pokemon Emerald Imperium (v1.3.1).gba" to 0x0203F94CL,
        "Pokemon Too Many Types 2 (v1.5.2).gba" to 0x020388C0L,
        "Pokemon Heart and Soul (v2.0.6).gba" to 0x0203C794L,
        "Pokemon R.O.W.E. (v2.1.9.1 Experimental).gba" to 0x02039B68L,
        "Super Mariomon (v1.2.1).gba" to 0x02039CC4L,
        "Super Mariomon (v1.4.2).gba" to 0x02039CC4L,
        "Super Mariomon (v1.3).gba" to 0x02039CC4L,
        "Super Mariomon (v1.5.2 Anniversary).gba" to 0x0203A6ACL,
        // Elite Redux (its own gcc pokeemerald): 2.65.4.1b reads the player's coordinates before the header lookup's call.
        "Pokemon Elite Redux (2.65.3b).gba" to 0x0203D214L,
        "Pokemon Elite Redux (2.65.4.1b).gba" to 0x0203D21CL,
        "Pokemon Elite Redux (2.65.5.2b).gba" to 0x0203D234L,
        // Wishes of Tomorrow (expansion 1.15.3): +0xAC from an expansion 1.15.3 build's, like the globals around it. Paced
        // headless in its snowy route's grass since EXPAND's field read rolls it: OFF none in 60, NORMAL within two.
        "Pokemon Wishes of Tomorrow (v1.2.6).gba" to 0x0203788CL,
        // 1.3.2 / 1.3.0 (one RAM): the game's own StandardWildEncounter (0x0824133C / 0x08241030), called headless on
        // MELTING MILE with tall grass's behaviour 60 times, met nothing with the byte set and four battles without.
        "Pokemon Wishes of Tomorrow (v1.3.2).gba" to 0x02037B20L,
        "Pokemon Wishes of Tomorrow (v1.3.0).gba" to 0x02037B20L,
        // Light and Shadow (expansion 1.15.2): set, ~3,800 frames of pacing in Route 101's grass met nothing; left alone, the
        // same walk met a battle in its first steps.
        "Pokemon Light and Shadow (v2.0.4).gba" to 0x02037818L,
        // Wild Indigo (expansion 1.16.0): set, 3,900 frames of pacing in grass met nothing from it (a roaming Pokémon that walked
        // into the player still did); left alone, the same walk met a battle in its first steps.
        "Pokemon Wild Indigo (v1.0.2).gba" to 0x02037648L,
        // Dreamstone Mysteries (expansion 1.11.2): checked headless - set, 160 steps in ROUTE 1's grass met nothing; left
        // alone, a PIDOVE came. Rolled by the field read since EXPAND's row (ROM_FEATURES' note 22).
        "Pokemon Dreamstone Mysteries.gba" to 0x02037F88L,
        // Emerald Ex (expansion 1.8.2): sWildEncountersDisabled where a plain 1.8.2 build keeps it (its RAM is that build's).
        "Pokemon Emerald Ex (v1.0.5).gba" to 0x0201DCBCL,
        // The 2026-12-03 EXPAND batch: each paced headless in its own grass once its field read rolled the switch (OFF none
        // in 60 paces, NORMAL a battle within a few; ROM_FEATURES' note 97). The CFRU hacks read FireRed's.
        "Pokemon Ceruleum (v1.1.1).gba" to 0x0203D388L,
        "Pokemon Ceruleum (v1.1.1) (Alt 1).gba" to 0x0203D388L,
        "Pokemon Modern Emerald (v3.6).gba" to 0x02021867L,
        "Pokemon RecordKeepers (v1.2.1).gba" to 0x0202FBE4L,
        "Pokemon Team Rocket Dragonsden Version.gba" to 0x02039BE0L,
        "Pokemon Team Rocket Edition 2026 (v3.1) (Spanish).gba" to 0x0203E9F4L,
        "Pokemon Generation 3 Evolved (v1.0.17).gba" to 0x0203954CL,
        "Pokemon Generation 3 Evolved (v1.0.22).gba" to 0x020395B4L,
        "Pokemon Generation 3 Evolved (v1.0.26).gba" to 0x020395A0L,
        // 1.1.6 guards its switch (0x0203AA06, beside a copy of its last value) and StandardWildEncounter's code: either
        // changed, it stops on a screen of its own (headless). So none is found there.
        "Pokemon Generation 3 Evolved (v1.1.6).gba" to 0L,
        // Journey (expansion 1.17.2's FireRed build): none of the shapes. Its wild Pokemon walk the grass and start a battle
        // when they meet the player, so a random-encounter switch wouldn't keep them away anyway.
        "Pokemon Journey (v1.0.3).gba" to 0L,
        "Pokemon Journey (v1.0.4).gba" to 0L,
        "Pokemon Generation 3 Evolved (v1.1.7).gba" to 0L,
        "Pokemon Pisces (v1.5.4).gba" to 0x0203A080L,
        "Pokemon Rhythm (v1.4.0).gba" to 0x020386DCL,
        "Pokemon Rhythm (v1.7.1).gba" to 0x020386DCL,
        "Pokemon Oops All Eevees (v1.3.2).gba" to 0x020386DCL,
        "Pokemon Super Dark Worship (v2.0.3) (English).gba" to 0x020386DCL,
        // Not found. Monomyth's StandardWildEncounter (0x080B3F58) has no switch (its WILD ENCOUNTERS patches the function
        // itself: eachWildGateIsStandardWildEncounter); a function of
        // the gcc shape at 0x081B3D64 loads 0xFFFF as an argument, not to compare (its byte 0x02020A44 sits at 1).
        "Pokemon Monomyth (v1.0).gba" to 0L,
        "Pokemon Monomyth (v1.1).gba" to 0L,
        "Pokemon Monomyth (v1.2).gba" to 0L,
        // Epsilon Emerald (gcc): OFF walked 180 steps of Route 101's grass without a battle, NORMAL met one within 20.
        "Pokemon Epsilon Emerald (v1.0.0).gba" to 0x020398E0L,
        "Pokemon Epsilon Emerald (v1.0.3).gba" to 0x020398E0L,
        "Pokemon Epsilon Emerald (v1.0.4).gba" to 0x020398E4L,
        "Pokemon Epsilon Emerald (v1.0.5).gba" to 0x020398E4L,
        "Pokemon Epsilon Emerald (v1.0.6).gba" to 0x020398E4L,
        "Pokemon Emerald Rogue (v2.2.1-EX).gba" to 0L,
        "Pokemon Emerald Rogue (v2.2.1-Vanilla).gba" to 0L,
        "Pokemon Quetzal (Alpha 9.0) (English).gba" to 0L,
    )

    @Test
    fun findsEachGamesSwitch() {
        for ((name, want) in cases) {
            val rom = File(RETAIL_ROM_DIR + name)
            if (!rom.isFile) continue
            assertEquals(name, "%08X".format(want), "%08X".format(WildEncounters.find(rom.toOkioPath())))
        }
    }

    /**
     * The games with no switch: their config's StandardWildEncounter ([NativeConfig.wildGate]) holds the code the patch
     * expects ([WildEncounters.Gate.EXPECT]) in each build's ROM. Monomyth's three were also walked headless in ROUTE 1's
     * grass with the patch in (mgba_dump `rompatch`): 363 steps and no battle; without it, a battle within 72.
     */
    @Test
    fun eachWildGateIsStandardWildEncounter() {
        for ((name, cfg) in listOf(
            "Pokemon Monomyth (v1.0).gba" to NATIVE_MONOMYTH,
            "Pokemon Monomyth (v1.1).gba" to NATIVE_MONOMYTH_V1_1,
            "Pokemon Monomyth (v1.2).gba" to NATIVE_MONOMYTH_V1_2,
        )) {
            val rom = File(RETAIL_ROM_DIR + name)
            if (!rom.isFile) continue
            val at = cfg.wildGate - 0x08000000L
            val bytes = ByteArray(WildEncounters.Gate.EXPECT.size)
            java.io.RandomAccessFile(rom, "r").use { it.seek(at); it.readFully(bytes) }
            assertEquals(name, WildEncounters.Gate.EXPECT.toList(), bytes.toList())
        }
    }

    /**
     * StandardWildEncounter found by its code ([WildEncounters.Gate.find]) where no switch is known: Monomyth's at its
     * configs' addresses, and the ones no config names. Generation 3 Evolved 1.1.7's is found too, but the game checks that
     * code ([GuardedCode]), so it isn't offered.
     */
    @Test
    fun findsTheGateByItsCode() {
        for ((name, want) in listOf(
            "Pokemon Monomyth (v1.0).gba" to 0x080B3F58L,
            "Pokemon Monomyth (v1.1).gba" to 0x080B41ECL,
            "Pokemon Monomyth (v1.2).gba" to 0x080B4414L,
            "Pokemon Quetzal (Alpha 9.0) (English).gba" to 0x0810E118L,
            "Pokemon Quetzal (Alpha 9.0) (Spanish).gba" to 0x0810E130L,
            "Pokemon Quetzal (Alpha 9v1) (English).gba" to 0x08111210L,
            "Pokemon Quetzal (Alpha 9v1) (Spanish).gba" to 0x08111228L,
            "Pokemon Quetzal (Alpha 0.8.4) (English).gba" to 0x080FEF1CL,
            "Pokemon Quetzal (Alpha 0.8.4) (Spanish).gba" to 0x080FEF38L,
            "Pokemon Platinum Emerald (v0.52.1).gba" to 0x08215850L,
            "Pokemon Platinum Emerald (v0.54.8).gba" to 0x0821966CL,
            "Pokemon Super Emerald (v1.8).gba" to 0x0825A338L,
            "Pokemon Generation 3 Evolved (v1.1.7).gba" to 0x08253B30L,
            "Pokemon Journey (v1.0.4).gba" to 0L,
            "Pokemon - Emerald Version (USA, Europe).gba" to 0x080B5288L,
        )) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            val w = WildEncounters.Gate.find(rom.toOkioPath())?.writes?.single()
            assertEquals(name, "%08X".format(want), "%08X".format(w?.addr ?: 0L))
        }
    }

    /** Generation 3 Evolved 1.1.7's own list of the code it checks: the wild encounters and the catch roll are in it, the
     * options that work there aren't; no other GBA game here has one. */
    @Test
    fun guardedCode() {
        val dir = File(RETAIL_ROM_DIR)
        for (rom in dir.listFiles().orEmpty().filter { it.extension == "gba" }) {
            val guarded = GuardedCode.find(rom.toOkioPath())
            if (!rom.name.startsWith("Pokemon Generation 3 Evolved (v1.1.")) { assertEquals(rom.name, 0, guarded.size); continue }
            val f = rom.toOkioPath()
            assertEquals(rom.name, 94, guarded.size)
            assertEquals(true, GuardedCode.touched(guarded, WildEncounters.Gate.find(f)?.writes))
            assertEquals(true, GuardedCode.touched(guarded, AlwaysCatch.find(f)?.writes))
            assertEquals(false, GuardedCode.touched(guarded, EasyFishing.find(f)?.writes))
            assertEquals(false, GuardedCode.touched(guarded, InstantText.find(f)?.writes))
            assertEquals(false, GuardedCode.touched(guarded, QuietPatches.find(f)?.let { it.beep!!.writes + it.poison!!.writes }))
        }
    }
}
