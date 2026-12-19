package com.pokedaisy.app

import com.pokedaisy.app.companion.data.BestEffortStore
import com.pokedaisy.app.companion.data.RomSupportClassifier
import java.io.File
import okio.source

/**
 * Whether the second-screen companion can read [rom] - the same call
 * [TelemetrySampler]'s detect() makes live, made from the file at import so
 * the library can warn before adding a ROM the companion will only show a
 * "not supported" notice for. Retail LeafGreen / Ruby / Sapphire (the
 * revisions detect() has addresses for), retail FireRed / Emerald by their SHA1 (or as a trimmed /
 * save-patched dump of one, [com.pokedaisy.app.companion.data.RetailDumps], or randomized by Universal Pokémon
 * Randomizer ZX, [com.pokedaisy.app.companion.data.RandomizedRetail]), and
 * a hack only when its SHA1 is one detect() knows. An archive is judged by the ROM
 * inside it ([RomArchive]). Blocking (hashes up to 32 MB) - never on the UI thread.
 * The website's ROM check (`website/src/lib/compat.js`) is the same rules in JavaScript, over
 * the tables `SiteDataExportTest` exports: change this, change that.
 */
object CompanionSupport {
    /** MATCHED: supported through a FULL best-effort match - kept apart so forgetting it is noticed.
     * TRYABLE: not supported, but a Gen 3 Pokémon base game, so TRY BEST EFFORT may read it. */
    enum class Verdict { SUPPORTED, MATCHED, PARTIAL, TRYABLE, UNSUPPORTED, KIT, OFFICIAL_KIT }

    /**
     * [isSupported], then a BEST EFFORT match the player kept for this ROM ([BestEffortStore], by
     * SHA-1): every part holding counts as supported (a supported version under another hash),
     * some off as PARTIAL. Blocking, like [isSupported].
     */
    fun verdict(rom: File): Verdict {
        // A game kit naming this exact ROM (docs/plans/game-kits.md) reads it, before the app's own support and the
        // blocked list: the kit's data wins (Poller's useKit), so the library tags it KIT / OFFICIAL KIT.
        kitFor(rom)?.let { return if (it.official) Verdict.OFFICIAL_KIT else Verdict.KIT }
        if (isSupported(rom)) return Verdict.SUPPORTED
        // A game its makers asked PokéDaisy not to read: never TRYABLE (no picker, no best effort).
        if (blocked(rom) != null) return Verdict.UNSUPPORTED
        // Best effort only ever matches a Gen 3 base game's code: anything else (another console's ROM in a frontend's
        // folder) is turned away without hashing the whole file.
        if (RomIdentity.gameCode(rom)?.let(com.pokedaisy.app.companion.data.BestEffort::canTry) != true) return Verdict.UNSUPPORTED
        val e = BestEffortStore.load(RomIdentity.sha1(rom))
            // An expansion hack the app reads by itself (ExpansionAuto): PARTIALLY SUPPORTED, no picker needed.
            ?: return if (com.pokedaisy.app.companion.data.ExpansionAuto.reads(
                    RomArchive.romSize(rom), { off, len -> RomArchive.readAt(rom, off, len) }, { RomArchive.open(rom).use { it.readBytes() } },
                )) Verdict.PARTIAL else Verdict.TRYABLE
        return if (e.full) Verdict.MATCHED else Verdict.PARTIAL
    }

    fun isSupported(rom: File): Boolean {
        // A 3DS cart (FeatureFlags.n3ds): by its header's title id, decrypted only (never hashed: they're gigabytes).
        if (rom.extension.lowercase() in com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS)
            return FeatureFlags.n3ds() && com.pokedaisy.app.n3ds.N3dsCart.supported(rom)
        // A Wii disc (FeatureFlags.wii): by its header's game id (never hashed: gigabytes).
        if (rom.extension.lowercase() in com.pokedaisy.app.wii.WiiDisc.EXTENSIONS && com.pokedaisy.app.wii.WiiDisc.isDisc(rom))
            return FeatureFlags.wii() && com.pokedaisy.app.wii.WiiDisc.supported(rom)
        return RomSupportClassifier.isSupported(
            reader = RomIdentity.reader(rom),
            size = RomArchive.romSize(rom),
            readAt = { off, len -> RomArchive.readAt(rom, off, len) },
            openSource = { RomArchive.open(rom).source() },
        )
    }

    /**
     * An unsupported ROM that is still a Pokémon game (GitHub #943: a player's Game Boy hacks, spin-offs and patched DS
     * hacks never showed up from their linked folders): its file name says so, or its header's title does (a GBA
     * cart's at 0xA0, a Game Boy one's at 0x134, a DS one's at 0). The library lists these as NOT SUPPORTED, playable as
     * any game; anything else in a linked folder (a whole frontend's other games) stays out. Header reads only.
     */
    fun looksPokemon(rom: File): Boolean {
        // An archive with no GBA / Game Boy / DS ROM in it (a zipped N64 Pokemon Snap) is nothing the app plays, whatever
        // its name: it was listed under GBA, NOT SUPPORTED.
        if (RomArchive.isArchive(rom) && RomArchive.romEntry(rom) == null) return false
        if (POKEMON_NAME.containsMatchIn(rom.name)) return true
        // A 3DS cart: by its header's title id, readable even in an encrypted dump (which the app can't play: listed, so
        // the library can say why; such carts went missing from linked folders when their file name didn't say Pokemon).
        if (rom.extension.lowercase() in com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS)
            return com.pokedaisy.app.n3ds.N3dsCart.header(rom)?.titleId?.let { it in com.pokedaisy.app.n3ds.N3dsCart.KINDS } == true
        val title = when {
            RomIdentity.isGameBoy(rom) -> RomArchive.readAt(rom, 0x134L, 16)
            RomIdentity.isNds(rom) -> RomArchive.readAt(rom, 0x0L, 12)
            else -> RomArchive.readAt(rom, 0xA0L, 12)
        }?.let { String(it, Charsets.US_ASCII).uppercase() } ?: return false
        return POKEMON_TITLES.any { title.startsWith(it) }
    }

    private val POKEMON_NAME = Regex("pok[eé]mon|pocket monsters", RegexOption.IGNORE_CASE)

    /** Header titles of Pokémon carts: the main games and their hacks (POKEMON ..., Crystal's PM_CRYSTAL), the card games
     * (POKECARD), Mystery Dungeon (POKEDUN). */
    private val POKEMON_TITLES = listOf("POKEMON", "PM_", "POKECARD", "POKEDUN", "POKE DUN")

    /** The game kit [rom] would be read with ([com.pokedaisy.app.companion.kits.GameKitRegistry]): a GBA game, or a DS cart
     * a kit's `[ds]` / `[boundless]` describes; hashed only when a kit could be one of its size. Blocking. */
    fun kitFor(rom: File, crc32: String? = null): com.pokedaisy.app.companion.kits.GameKit? {
        val reg = com.pokedaisy.app.companion.kits.GameKitRegistry
        if (!reg.enabled || reg.kits.isEmpty() || RomIdentity.isGameBoy(rom)) return null
        // A DS cart: by its header and its CRC32 alone (a 512 MB cart isn't hashed with SHA-1 as it starts: GameKits'
        // DS kits name theirs by crc32). [crc32]: known already (RomCrcs, as a game starts).
        if (RomIdentity.isNds(rom)) {
            val code = RomIdentity.ndsGameCode(rom) ?: return null
            val size = RomArchive.romSize(rom)
            if (!reg.mayMatch(size, code)) return null
            val crc = crc32 ?: runCatching { SaveStates.crc32(rom) }.getOrNull() ?: return null
            return reg.forRom(null, crc, size, code, RomIdentity.ndsRevision(rom))?.takeIf { it.ds != null || it.boundless != null }
        }
        val code = RomIdentity.gameCode(rom) ?: return null
        val size = RomArchive.romSize(rom)
        if (!reg.mayMatch(size, code)) return null
        val crc = if (reg.kits.any { it.game.crc32s.isNotEmpty() }) runCatching { SaveStates.crc32(rom) }.getOrNull() else null
        return reg.forRom(RomIdentity.sha1(rom), crc, size, code)
    }

    /** [rom] is a game its makers asked PokéDaisy not to read ([com.pokedaisy.app.companion.data.BlockedGames]), by its
     * SHA-1. Only a GBA cart's file is hashed here (a cheap header look first); blocking. */
    fun blocked(rom: File): com.pokedaisy.app.companion.data.BlockedGame? =
        RomSupportClassifier.blocked(RomIdentity.reader(rom))

    /** [rom] is on the blocked list, kept or not (the library's BLOCKED tag): hashed only at a listed game's size. */
    fun listed(rom: File): com.pokedaisy.app.companion.data.BlockedGame? =
        RomSupportClassifier.listed(RomIdentity.reader(rom), RomArchive.romSize(rom))
}
