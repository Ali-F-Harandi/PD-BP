package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.BlazeBlack
import com.pokedaisy.app.companion.data.BoundlessBlack2
import com.pokedaisy.app.companion.data.DsPorts
import com.pokedaisy.app.companion.data.RomIdentityReader

/**
 * What a game screen does with a game kit before the Poller reads the game with it ([GameKitRegistry]): which kit a ROM
 * file takes, its DS cart handed to the native side, its EXPAND row. One for Android and iOS, over each one's native calls.
 */
object KitMatch {
    /** The kit [rom] ([size] bytes) is read with: a GBA game, or a DS cart a kit's `[ds]` / `[boundless]` / `[cart]`
     * describes. Hashed only when a kit could be one of its size; [crc32] its CRC32 (8 hex digits), asked for only then.
     * Blocking. */
    fun forRom(rom: RomIdentityReader, size: Long, crc32: () -> String?): GameKit? {
        val reg = GameKitRegistry
        if (!reg.enabled || reg.kits.isEmpty() || rom.isGameBoy()) return null
        // A DS cart: by its header and its CRC32 alone (a 512 MB cart isn't hashed with SHA-1 as it starts: DS kits name
        // theirs by crc32).
        if (rom.isNds()) {
            val code = rom.ndsGameCode() ?: return null
            if (!reg.mayMatch(size, code)) return null
            val crc = runCatching(crc32).getOrNull() ?: return null
            return reg.forRom(null, crc, size, code, rom.ndsRevision())?.takeIf { it.ds != null || it.boundless != null || it.ownTables }
        }
        val code = rom.gameCode() ?: return null
        if (!reg.mayMatch(size, code)) return null
        val crc = if (reg.kits.any { k -> k.matchable().any { it.game.crc32s.isNotEmpty() } }) runCatching(crc32).getOrNull() else null
        return reg.forRom(rom.sha1(), crc, size, code)
    }

    /**
     * [kit]'s DS cart ([KitDs]) on the native side ([setPort]: base, header code, revision, port words; base 0 clears it)
     * and as the running port ([DsPorts.kit]); null clears both. A row the native side refuses isn't used: false, the
     * caller says so. A Boundless Black 2 build ([GameKit.boundless]) goes beside the built-in ones
     * ([BoundlessBlack2.kitBuilds]); a hack of Black / White edited in place (`[cart] ownTables`) is read with its own
     * tables, as Blaze Black's builds are. Before the core starts.
     */
    fun useDs(kit: GameKit?, setPort: (base: Int, code: String?, revision: Int, words: IntArray?) -> Boolean): Boolean {
        val build = kit?.boundless
        BoundlessBlack2.kitBuilds = listOfNotNull(build)
        BlazeBlack.kitCart = kit?.ownTables == true
        if (build != null || kit?.ownTables == true) GameKitRegistry.active = kit
        val ds = kit?.ds
        val port = ds?.port(kit.game, kit.kind)
        val ok = runCatching {
            if (port == null) setPort(0, null, 0, null) else setPort(ds.base.native, port.code, port.revision, ds.nativeWords())
        }.getOrDefault(false)
        DsPorts.kit = port?.takeIf { ok }
        if (port != null && ok) GameKitRegistry.active = kit
        return port == null || ok
    }

    /** [kit]'s EXPAND ([KitWide]) for the ROM with CRC32 [crc], which the tables don't have: its base row ([row]) with its
     * own addresses, added by [add]. Null = nothing to add; else whether the native side took it. */
    fun addWide(kit: GameKit?, crc: Int, knows: (Int) -> Boolean, row: (Int) -> IntArray?, add: (Int, Int, IntArray) -> Boolean): Boolean? {
        val wide = kit?.wide ?: return null
        if (runCatching { knows(crc) }.getOrDefault(true)) return null
        val base = runCatching { row(wide.baseCrc) }.getOrNull() ?: return null
        return runCatching { add(crc, wide.baseCrc, wide.merge(base)) }.getOrDefault(false)
    }
}
