package com.pokedaisy.app.companion.data

/**
 * TRADE EVOLUTIONS on the Game Boy games (English Red / Blue / Yellow, Gold / Silver, Crystal): each game's own evolution
 * routine with its link flag set to trading, so only EVOLVE_TRADE entries count (Gen 2 also uses up a held item and refuses
 * an Everstone). Addresses from pret's builds of the carts.
 *
 * - Gen 1: a helper in wEnemyMon5 (filled only by battles), called from the overworld loop ([GameCalls.gbCallAt]), runs the
 *   in-game trade NPC's steps inside a text display: TryEvolvingMon with wLinkState / wForceEvolution set, then its screen restore.
 * - Gen 2: a map script in unallocated WRAM0, queued like PC / FLY's: `opentext` (loads the font), wCurPartyMon and wLinkMode,
 *   `callasm EvolvePokemon`, wLinkMode back to 0, `reloadmap` (only pauses the script) and `end`.
 *
 * Neither game says what a Pokémon becomes without running the scene, so [targets] reads the cart's evolution table.
 */
sealed class GbTradeEvo {
    /** Cart offsets and the bytes the code there must have, checked once per ROM. */
    abstract val signatures: List<Pair<Long, String>>

    protected fun u8(g: GameCalls, addr: Long) = g.read(addr, 1)[0].toInt() and 0xFF

    /** The cart's pointer table entry [index] in [bank] (a 16-bit pointer into the same bank), as a cart offset. */
    protected fun pointer(g: GameCalls, bank: Int, table: Int, index: Int): Long? {
        val p = g.rom(bank * 0x4000L + (table - 0x4000) + 2L * index, 2) ?: return null
        val addr = (p[0].toInt() and 0xFF) or ((p[1].toInt() and 0xFF) shl 8)
        return if (addr in 0x4000..0x7FFF) bank * 0x4000L + (addr - 0x4000) else null
    }

    /** Gen 1. [stub]: where the helper goes. Far calls are (bank, address), the rest bank 0's. */
    class Gen1(
        val stub: Long,
        val loadedRomBank: Int,
        val textId: Int,
        val displayTextIdInit: Pair<Int, Int>,
        val saveScreenTiles2: Int,
        val whichPokemon: Int,
        val forceEvolution: Int,
        val linkState: Int,
        val tryEvolvingMon: Pair<Int, Int>,
        val playDefaultMusic: Int,
        val clearScreen: Int,
        val restoreScreen: Pair<Int, Int>,
        val redrawMapView: Pair<Int, Int>,
        val closeTextDisplay: Int,
        /** EvosMovesPointerTable (bank, address): by internal species - 1. */
        val evosMoves: Pair<Int, Int>,
        val internalToDex: IntArray,
        override val signatures: List<Pair<Long, String>>,
    ) : GbTradeEvo() {
        /** The party Pokémon EvolutionAfterBattle would evolve in a trade, by [gen1MonKey]: what each becomes (Dex No.). */
        fun targets(g: GameCalls, partyCount: Long): Map<Long, Int> {
            val n = u8(g, partyCount).coerceAtMost(6)
            val raw = g.read(partyCount + PARTY_OFF, n * MON_SIZE)
            val out = LinkedHashMap<Long, Int>()
            for (i in 0 until n) {
                val internal = raw[i * MON_SIZE].toInt() and 0xFF
                val into = into(g, internal, raw[i * MON_SIZE + LEVEL].toInt() and 0xFF) ?: continue
                val dex = internalToDex.getOrElse(into) { 0 }
                if (dex != 0) out[gen1MonKey(raw, i * MON_SIZE)] = dex
            }
            return out
        }

        /** The internal species [internal] becomes by trade at [level], from its evolution entries: (type, [item], level, species). */
        private fun into(g: GameCalls, internal: Int, level: Int): Int? {
            if (internal == 0) return null
            val at = pointer(g, evosMoves.first, evosMoves.second, internal - 1) ?: return null
            val e = g.rom(at, 16) ?: return null
            var i = 0
            while (i + 2 < e.size) {
                when (e[i].toInt() and 0xFF) {
                    0 -> return null
                    EVOLVE_TRADE -> return (e[i + 2].toInt() and 0xFF).takeIf { level >= (e[i + 1].toInt() and 0xFF) }
                    EVOLVE_ITEM -> i += 4
                    else -> i += 3
                }
            }
            return null
        }

        /** The helper for party slot [slot], called with the loop's return address on the stack. */
        fun helper(slot: Int, bankswitch: Int): ByteArray {
            fun lo(a: Int) = a and 0xFF
            fun hi(a: Int) = (a shr 8) and 0xFF
            fun call(a: Int) = listOf(0xCD, lo(a), hi(a))
            fun far(f: Pair<Int, Int>) = listOf(0x06, f.first, 0x21, lo(f.second), hi(f.second)) + call(bankswitch)
            fun store(v: Int, a: Int) = listOf(0x3E, v, 0xEA, lo(a), hi(a))
            val code = listOf(0xF0, lo(loadedRomBank), 0xF5) +             // ldh a, [hLoadedROMBank]; push af (CloseTextDisplay pops it)
                listOf(0x3E, 0x01, 0xE0, lo(textId)) +                    // hTextID 1: a dialogue's text box, not the START menu's
                far(displayTextIdInit) + call(saveScreenTiles2) +
                store(slot, whichPokemon) + store(1, forceEvolution) + store(LINK_STATE_TRADING, linkState) +
                far(tryEvolvingMon) +
                listOf(0xAF, 0xEA, lo(linkState), hi(linkState), 0xEA, lo(forceEvolution), hi(forceEvolution)) +
                call(playDefaultMusic) + call(clearScreen) + far(restoreScreen) + far(redrawMapView) +
                listOf(0xC3, lo(closeTextDisplay), hi(closeTextDisplay))
            return ByteArray(code.size) { code[it].toByte() }
        }

        private companion object {
            const val PARTY_OFF = 8L     // wPartyMon1 after wPartyCount and its species list
            const val MON_SIZE = 44
            const val LEVEL = 0x21
            const val EVOLVE_ITEM = 2
            const val EVOLVE_TRADE = 3
            const val LINK_STATE_TRADING = 0x32
        }
    }

    /** Gen 2. [script]: where the queued script goes (WRAM0: the same whatever WRAM bank is in). */
    class Gen2(
        val script: Int,
        /** wCurPartyMon's bus address (WRAM bank 1 is in on the field). */
        val curPartyMon: Int,
        val linkMode: Int,
        val evolvePokemon: Pair<Int, Int>,
        /** EvosAttacksPointers (bank, address): by species - 1. */
        val evosAttacks: Pair<Int, Int>,
        override val signatures: List<Pair<Long, String>>,
        /** Gold / Silver number these one lower than Crystal. */
        val reloadmapCommand: Int = 0x7B,
        val endCommand: Int = 0x91,
    ) : GbTradeEvo() {
        /** The party Pokémon EvolvePokemon would evolve in a trade, by [gen2MonKey]: what each becomes. Eggs are skipped. */
        fun targets(g: GameCalls, partyCount: Long): Map<Long, Int> {
            val n = u8(g, partyCount).coerceAtMost(6)
            val species = g.read(partyCount + 1, n)
            val raw = g.read(partyCount + PARTY_OFF, n * MON_SIZE)
            val out = LinkedHashMap<Long, Int>()
            for (i in 0 until n) {
                if ((species[i].toInt() and 0xFF) == EGG) continue
                val o = i * MON_SIZE
                val into = into(g, raw[o].toInt() and 0xFF, raw[o + ITEM].toInt() and 0xFF) ?: continue
                out[gen2MonKey(raw, o)] = into
            }
            return out
        }

        /** What [species] holding [item] becomes by trade: EVOLVE_TRADE's item (-1 = none needed), an Everstone stops it. */
        private fun into(g: GameCalls, species: Int, item: Int): Int? {
            if (species == 0 || item == EVERSTONE) return null
            val at = pointer(g, evosAttacks.first, evosAttacks.second, species - 1) ?: return null
            val e = g.rom(at, 24) ?: return null
            var i = 0
            while (i + 2 < e.size) {
                when (e[i].toInt() and 0xFF) {
                    0 -> return null
                    EVOLVE_TRADE -> {
                        val need = e[i + 1].toInt() and 0xFF
                        if (need == 0xFF || need == item) return e[i + 2].toInt() and 0xFF
                        i += 3
                    }
                    EVOLVE_STAT -> i += 4
                    else -> i += 3
                }
            }
            return null
        }

        /** The queued script for party slot [slot]. */
        fun queuedScript(slot: Int): ByteArray {
            fun lo(a: Int) = a and 0xFF
            fun hi(a: Int) = (a shr 8) and 0xFF
            fun loadmem(a: Int, v: Int) = listOf(LOADMEM, lo(a), hi(a), v)
            val code = listOf(OPENTEXT) + loadmem(curPartyMon, slot) + loadmem(linkMode, LINK_TRADECENTER) +
                listOf(CALLASM, evolvePokemon.first, lo(evolvePokemon.second), hi(evolvePokemon.second)) +
                loadmem(linkMode, 0) + listOf(reloadmapCommand, endCommand)
            return ByteArray(code.size) { code[it].toByte() }
        }

        private companion object {
            const val PARTY_OFF = 8L     // wPartyMon1 after wPartyCount and its species list
            const val MON_SIZE = 0x30
            const val ITEM = 1
            const val EGG = 0xFD
            const val EVERSTONE = 0x70
            const val EVOLVE_TRADE = 3
            const val EVOLVE_STAT = 5
            const val LINK_TRADECENTER = 2
            const val CALLASM = 0x0E
            const val OPENTEXT = 0x47
            const val LOADMEM = 0x1B
        }
    }
}

/** English Yellow, pret/pokeyellow. */
val GB_TRADE_EVO_YELLOW = GbTradeEvo.Gen1(
    stub = 0xD953L, loadedRomBank = 0xFFB8, textId = 0xFF8C,
    displayTextIdInit = 0x01 to 0x6F0E, saveScreenTiles2 = 0x36EC,
    whichPokemon = 0xCF91, forceEvolution = 0xCCD4, linkState = 0xD12A,
    tryEvolvingMon = 0x0E to 0x6DB8, playDefaultMusic = 0x216B, clearScreen = 0x16DD,
    restoreScreen = 0x1C to 0x5D36, redrawMapView = 0x03 to 0x6D59, closeTextDisplay = 0x28D8,
    evosMoves = 0x0E to 0x71E5, internalToDex = gen1InternalToDexYellow,
    signatures = listOf(
        0x3ADB8L to "21d3ccaf77fa91cf4f0601cd", // TryEvolvingMon
        0x6F0EL to "afea93cffa0ccfcb472023f0",  // DisplayTextIDInit
        0x71D36L to "cdd83dcdc23dcd832fcdf836", // InGameTrade_RestoreScreen
        0xED59L to "fa56d03cc8f0baf5f0d7",      // RedrawMapView
        0x28D8L to "fa5dd3cd8b0f3e90e0b0",      // CloseTextDisplay
        0x36ECL to "21a0c31181cd0168",          // SaveScreenTilesToBuffer2
        0x216BL to "cd3e37af4f57eac9",          // PlayDefaultMusic
        0x16DDL to "0168010421a0c33e",          // ClearScreen
        0x3B1E5L to "61736f73",                 // EvosMovesPointerTable: RHYDON's, KANGASKHAN's
    ),
)

/** Red and Blue (USA / Europe), pret/pokered: Blue's code is Red's at every address used. */
val GB_TRADE_EVO_RED_BLUE = GbTradeEvo.Gen1(
    stub = 0xD954L, loadedRomBank = 0xFFB8, textId = 0xFF8C,
    displayTextIdInit = 0x01 to 0x7096, saveScreenTiles2 = 0x36F4,
    whichPokemon = 0xCF92, forceEvolution = 0xCCD4, linkState = 0xD12B,
    tryEvolvingMon = 0x0E to 0x6D0E, playDefaultMusic = 0x2307, clearScreen = 0x190F,
    restoreScreen = 0x1C to 0x5CA2, redrawMapView = 0x03 to 0x6EDC, closeTextDisplay = 0x29E8,
    evosMoves = 0x0E to 0x705C, internalToDex = gen1InternalToDexYellow,
    signatures = listOf(
        0x3AD0EL to "21d3ccaf77fa92cf4f0601cd", // TryEvolvingMon
        0x7096L to "afea94cffa0ccfcb472026f0",  // DisplayTextIDInit
        0x71CA2L to "cdd43dcdbe3dcd9030cd0137", // InGameTrade_RestoreScreen
        0xEEDCL to "fa57d03cc8f0baf5f0d7",      // RedrawMapView
        0x29E8L to "fa5ed3cdbc123e90e0b0",      // CloseTextDisplay
        0x36F4L to "21a0c31181cd0168",          // SaveScreenTilesToBuffer2
        0x2307L to "cd4837af4f57eaca",          // PlayDefaultMusic
        0x190FL to "0168010421a0c33e",          // ClearScreen
        0x3B05CL to "d871e671",                 // EvosMovesPointerTable: RHYDON's, KANGASKHAN's
    ),
)

/** Gold and Silver (USA / Europe), pret/pokegold: the same addresses in both. */
val GB_TRADE_EVO_GOLD_SILVER = GbTradeEvo.Gen2(
    script = 0xC1D9, curPartyMon = 0xD005, linkMode = 0xD042,
    evolvePokemon = 0x10 to 0x61DB, evosAttacks = 0x10 to 0x67BD,
    reloadmapCommand = 0x7A, endCommand = 0x90,
    signatures = listOf(
        0x421DBL to "21d1d0af77fa05d04f0601cd", // EvolvePokemon
        0x427BDL to "b369ce69",                 // EvosAttacksPointers: BULBASAUR's, IVYSAUR's
        0x96C00L to "3a6d",                     // ScriptCommandTable: callasm
        0x96C1AL to "9574",                     // loadmem
        0x96CD8L to "0373",                     // reloadmap
        0x96D04L to "cc79",                     // end
    ),
)

/** Crystal rev 0, rev 1 and Australia, pret/pokecrystal: the same addresses in all three. */
val GB_TRADE_EVO_CRYSTAL = GbTradeEvo.Gen2(
    script = 0xCFD8, curPartyMon = 0xD109, linkMode = 0xC2DC,
    evolvePokemon = 0x10 to 0x61D8, evosAttacks = 0x10 to 0x65B1,
    signatures = listOf(
        0x421D8L to "21e8d1af77fa09d14f0601cd", // EvolvePokemon
        0x425B1L to "a767c267",                 // EvosAttacksPointers: BULBASAUR's, IVYSAUR's
        0x96CCDL to "176e",                     // ScriptCommandTable: callasm
        0x96CE7L to "2376",                     // loadmem
        0x96DA7L to "9174",                     // reloadmap
        0x96DD3L to "747b",                     // end
    ),
)
