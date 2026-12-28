package com.pokedaisy.app.companion.data

/**
 * PC anywhere (GitHub #85): the game's own PC from the BAG tab. On the retail games its whole menu ([PcMenuScript]: the
 * storage, the player's own PC with its items, and the rest); elsewhere Bill's / Someone's alone (WITHDRAW, DEPOSIT, MOVE
 * POKéMON, MOVE ITEMS), the way a PC's script opens it - a five-command script run through the game's own script engine:
 * `lockall; special ShowPokemonStorageSystemPC; waitstate; releaseall; end`. The special hands the script context
 * back once the player leaves the PC, so the field comes back as a real PC leaves it. FieldItems.kt's idea: the
 * game's code, called between frames, only where it's found where these tables say.
 *
 * The script sits in [script] (EWRAM no build symbol reaches, past FieldItems' scratch word) while the PC is open.
 * Checked headless on FireRed rev 1 and Emerald: the PC's menu over the field, its boxes, and the field's controls
 * free again after backing out. The other languages, FireRed rev 0 and Ruby / Sapphire are mapped by
 * scripts/port_field_items.py (each entry checked against its gSpecials).
 */
data class PcFns(
    /** ScriptContext_SetupScript(script). */
    val setupScript: Long,
    /** ShowPokemonStorageSystemPC's index in gSpecials (FireRed / LeafGreen 60, Emerald 63). */
    val special: Int,
    /** gSpecials: [special]'s entry must be [pcFn] (thumb bit set). */
    val specials: Long,
    val pcFn: Long,
    /** CRC32 of [setupScript]'s and [pcFn]'s first 32 bytes. */
    val codeCrcs: List<Long>,
    val script: Long = 0x0203FFF4L,
    /** Where the game inlines its one-byte field lock rather than exposing a callable check. */
    val fieldLockFlag: Long = 0,
    /** Verify the injected script's scratch space on the exact builds that use a guarded profile. */
    val requireFreeScratch: Boolean = false,
    /** The game's own portable-PC menu setup, where it does not use an injected script. */
    val nativeMenu: NativePcMenu? = null,
)

data class NativePcMenu(
    val callback2Address: Long,
    val fieldCallback2: Long,
    val battleFlagAddress: Long,
    val mapTypeAddress: Long,
    val mapAllowed: Long,
    val unlocked: Long,
)

// PC_FIRERED_REV1 / _LEAFGREEN_REV0 / _REV1 / _EMERALD are records in gamedata/gen3/records/ (GameDataRecordsGen.kt).

/** Ruby / Sapphire rev 1 and 2 (the same in both revisions): ShowPokemonStorageSystem, special 60, the same five
 * commands (pokeruby's opcodes are Emerald's). The other languages' come with FieldItemsPortsGen.kt. */
val PC_RUBY = PcFns(0x080655D8L, 60, 0x0814B1B4L, 0x08096121L, listOf(0xBC36478CL, 0x62C153A4L))
val PC_SAPPHIRE = PcFns(0x080655DCL, 60, 0x0814B1B4L, 0x08096121L, listOf(0xBC36478CL, 0xA79046B8L))

/** Emerald Legacy v1.1.4 (its own build's ELF): ShowPokemonStorageSystemPC is still special 63 in its gSpecials. */
val PC_EMERALD_LEGACY = PcFns(0x0809A294L, 63, 0x081E1168L, 0x080CACA1L, listOf(0xEF3698BAL, 0x3BE7A304L))
/** Whether the running ROM has [pc]'s code and its specials entry where expected. */
fun pcCodeMatches(pc: PcFns, read: (addr: Long, len: Int) -> ByteArray): Boolean {
    fun crc(a: Long) = crc32(read(a and 1L.inv(), 32))
    pc.nativeMenu?.let { menu ->
        return listOf(crc(pc.pcFn), crc(menu.fieldCallback2), crc(menu.mapAllowed), crc(menu.unlocked)) == pc.codeCrcs
    }
    val entry = read(pc.specials + 4L * pc.special, 4).let { b -> (0..3).fold(0L) { v, i -> v or ((b[i].toLong() and 0xFF) shl (8 * i)) } }
    return entry == pc.pcFn && listOf(crc(pc.setupScript), crc(pc.pcFn)) == pc.codeCrcs
}

/** The retail games' code and RAM: a hack may use the EWRAM the menu's copy goes in. A hack edited in place that leaves
 *  that RAM alone is let in once its menu has been opened headless ([PC_MENU_HACKS]). */
private val pcMenuRamFree: Boolean get() = runningRetailGen3 ||
    (activeGame == GameKind.FIRERED || activeGame == GameKind.EMERALD) && PC_MENU_HACKS.any { it === activeNativeConfig }

/** A retail Gen 3 game (or one edited in place that nothing here tells apart), Ruby / Sapphire included. */
internal val runningRetailGen3: Boolean get() = (activeGame == GameKind.FIRERED || activeGame == GameKind.EMERALD) &&
    runningFireRedHack == null && runningEmeraldHack == null && !emeraldLegacy

/**
 * In-place hacks whose PC menu runs from [PcMenuScript.RAM]: their ROM loads no address in it that retail doesn't, and their
 * RAM there is empty on the field. Royal Sapphire v1.7 (2026-12-06): the menu, SAM's PC's ITEM STORAGE and back out to a
 * free field, headless on the user's save. The second Light Platinum+ build (retail Ruby rev 0's PC code and menu script,
 * 2026-12-16): the menu, the storage system's menu and LOG OFF back to a free field, headless on its own save. Light
 * Platinum without the "+" patch (2026-12-22): the same.
 */
private val PC_MENU_HACKS: List<NativeConfig> by lazy { listOf(NATIVE_ROYAL_SAPPHIRE, NATIVE_LIGHT_PLATINUM_B, NATIVE_LIGHT_PLATINUM_ORIGINAL) }

/** The menu's script if it can go in now: empty RAM, or its own copy from the last time. */
private fun pcMenuScript(pc: PcFns, g: GameCalls): ByteArray? {
    if (!pcMenuRamFree) return null
    val menu = PcMenuScript.forGame(pc, g::read) ?: return null
    val there = g.read(PcMenuScript.RAM, menu.size)
    return menu.takeIf { there.contentEquals(menu) || there.all { it.toInt() == 0 } }
}

/** Opens the PC now, on the player's free field; NOT_NOW in a menu, a battle or a script. Emu thread. */
fun openPc(fns: FieldItemFns, busy: Boolean, g: GameCalls): ItemUseResult {
    val pc = fns.pc ?: return ItemUseResult.FAILED
    return runCatching {
        if (!fieldItemCodeMatches(fns, g::read) || !pcCodeMatches(pc, g::read)) return ItemUseResult.FAILED
        if (busy) return ItemUseResult.NOT_NOW
        val nativeMenu = pc.nativeMenu
        if (nativeMenu != null &&
            (u32le(g.read(nativeMenu.callback2Address, 4), 0) != nativeMenu.fieldCallback2 ||
                g.read(nativeMenu.battleFlagAddress, 1).single().toInt() and 2 != 0)
        ) return ItemUseResult.NOT_NOW
        val locked = if (pc.fieldLockFlag != 0L) g.read(pc.fieldLockFlag, 1).singleOrNull() != 0.toByte()
            else fns.fieldControlsLocked == 0L || g.call(fns.fieldControlsLocked) != 0L
        if (locked) return ItemUseResult.NOT_NOW
        if (nativeMenu != null) {
            val mapType = g.read(nativeMenu.mapTypeAddress, 1).single().toInt() and 0xFF
            if (g.call(nativeMenu.mapAllowed, mapType) <= 0 || g.call(nativeMenu.unlocked) <= 0) return ItemUseResult.NOT_NOW
            return if (g.call(pc.pcFn) < 0) ItemUseResult.FAILED else ItemUseResult.USED
        }
        // The game's whole PC menu (PcMenuScript), where its RAM is known to be free; else the storage alone.
        pcMenuScript(pc, g)?.let { menu ->
            if (!g.write(PcMenuScript.RAM, menu)) return ItemUseResult.FAILED
            return if (g.call(pc.setupScript, PcMenuScript.RAM.toInt()) < 0L) ItemUseResult.FAILED else ItemUseResult.USED
        }
        // lockall; special N; waitstate; releaseall; end (Gen 3's script opcodes, the same in both engines).
        val script = byteArrayOf(0x69, 0x25, pc.special.toByte(), (pc.special shr 8).toByte(), 0x27, 0x6B, 0x02)
        if (pc.requireFreeScratch) {
            val there = g.read(pc.script, script.size)
            if (!there.contentEquals(script) && (there.size != script.size || there.any { it != 0.toByte() })) {
                return ItemUseResult.NOT_NOW
            }
        }
        if (!g.write(pc.script, script)) return ItemUseResult.FAILED
        if (g.call(pc.setupScript, pc.script.toInt()) < 0L) ItemUseResult.FAILED else ItemUseResult.USED
    }.getOrElse { ItemUseResult.FAILED }
}
