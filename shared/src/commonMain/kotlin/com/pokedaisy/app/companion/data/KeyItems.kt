package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile

/**
 * The QUICK MENU's BIKE and ROD: the key items the games let the player register to SELECT, used the way SELECT uses
 * them - the item written into SaveBlock1.registeredItem, SELECT pressed for the game, the player's own registered item
 * put back. The game then does everything itself (mounting, the "can't use that here" line, the fishing cast), so no
 * per-game function table is needed, only where the register is: right after money (u32) and coins (u16) in every
 * retail layout (pokefirered 0x296, pokeemerald / pokeruby 0x496, = [NativeConfig.moneyOff] + 6). Dreamstone Mysteries
 * (pokeemerald-expansion 1.11.2) keeps Emerald's: its UseRegisteredKeyItemOnField (0x08157E5C) reads SaveBlock1 + 0x496.
 */
object KeyItems {
    /** FireRed / LeafGreen's BICYCLE; Ruby / Sapphire / Emerald's MACH and ACRO BIKE (the ids are shared); SoulGold's own;
     * Dreamstone Mysteries' RANGER BIKE, ACRO BIKE and BICYCLE (expansion's MACH / ACRO BIKE and BICYCLE slots). */
    val BIKES: List<Int> get() = when {
        activeGame.isDsGame -> GEN4_BIKES
        // The Game Boy games' BICYCLE, used through their bag USE (Gen1ItemUse.kt / Gen2ItemUse.kt), not a register.
        activeGame.isGen1 -> listOf(Gen1ItemCalls.BICYCLE)
        activeGame.isGen2 -> listOf(Gen2ItemCalls.BICYCLE)
        selectWheel -> listOf(709, 710)
        activeGame == GameKind.DREAMSTONE -> listOf(707, 708, 706)
        else -> listOf(360, 259, 272)
    }

    /** SUPER, GOOD, OLD ROD: the best first (Dreamstone Mysteries: TROLLING, CASTING, OLD ROD). */
    val RODS: List<Int> get() = when {
        activeGame.isDsGame -> GEN4_RODS
        activeGame.isGen1 -> Gen1ItemCalls.RODS
        activeGame.isGen2 -> Gen2ItemCalls.RODS.reversed()
        selectWheel -> listOf(713, 712, 711)
        activeGame == GameKind.DREAMSTONE -> listOf(711, 710, 709)
        else -> listOf(264, 263, 262)
    }

    /**
     * SoulGold's SELECT opens a wheel of four registered key items (GitHub #242) - SaveBlock1 +0x3484: up, right, down,
     * left (an empty up shows the Pokégear) - and a direction uses one; the single register after the coins only keeps the
     * last item registered. So there the item goes into the wheel's DOWN slot and DOWN follows SELECT ([WHEEL_DOWN_AFTER]
     * frames later: the wheel takes it from its 6th frame, headless on v1.2 with a player's save).
     */
    val selectWheel: Boolean get() = activeGame == GameKind.SOULGOLD
    const val WHEEL_DOWN_SLOT = 0x3488L
    const val WHEEL_DOWN_AFTER = 8

    /** FireRed Reignited's SELECT opens a menu of up to 16 registered items (its tx_registered_items_menu, a list at the end
     * of SaveBlock1) and the single register after the coins is gone: BIKE / ROD aren't offered there. */
    val selectMenu: Boolean get() = runningFireRedHack === fireRedHackFireRedReignited

    /** The money offsets of the layouts the register is known to follow (FireRed's, Emerald's / Ruby's). */
    private val RETAIL_MONEY_OFFS = setOf(0x290L, 0x490L)

    /** The first of [ids] the bag holds, or null. */
    fun firstIn(items: List<ItemView>, ids: List<Int>): Int? = ids.firstOrNull { id -> items.any { it.itemId == id && it.quantity > 0 } }

    /** SaveBlock1.registeredItem's address for [cfg]; null where its layout isn't a retail one. Emu thread. */
    fun registerAddr(cfg: NativeConfig, read: (addr: Long, len: Int) -> ByteArray): Long? {
        if (cfg.moneyOff !in RETAIL_MONEY_OFFS && !selectWheel || selectMenu) return null
        val sb1 = if (cfg.staticSaveBlocks) cfg.saveBlock1Ptr else u32le(read(cfg.saveBlock1Ptr, 4), 0)
        if (sb1 !in 0x02000000L until 0x02040000L) return null
        return sb1 + if (selectWheel) WHEEL_DOWN_SLOT else cfg.moneyOff + 6
    }
}

/** The running GBA game's addresses (the Poller's), for the few uses outside a sample (the QUICK MENU's BIKE / ROD);
 * null when none (Game Boy, an unrecognised ROM). */
@Volatile
var activeNativeConfig: NativeConfig? = null

/** How the running game's sample reads the player's map and tile, for LivePosition to read between samples: a GBA game's
 * config (English Unbound's too, which the Poller reads through without handing it out), a Game Boy game's WRAM. Null
 * where it isn't known (the DS games). */
@Volatile
var activePositionReader: ((MemoryReader) -> PlayerPosition?)? = null

/** How the running game's sample reads a working Repel's steps, for AUTO REFILL to read between samples: a GBA game's var
 * (its id given: VAR_REPEL_STEP_COUNT, raw), a DS or Game Boy game's own byte (the id unused). Null where it isn't known. */
@Volatile
var activeRepelReader: ((MemoryReader, Int?) -> Int?)? = null

/** [activeNativeConfig] as detect() picked it, before the Poller marked a hack's shiny check by its hash (a copy): what
 * goes by a config's identity (QUICK HATCH's games) asks this one. */
@Volatile
var activeUnmarkedNativeConfig: NativeConfig? = null
