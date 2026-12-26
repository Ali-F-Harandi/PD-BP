package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.Gen1Art
import com.pokedaisy.app.companion.data.Gen1Dex
import com.pokedaisy.app.companion.data.Gen2Art
import com.pokedaisy.app.companion.data.Gen2Dex
import com.pokedaisy.app.companion.data.LockedMap
import com.pokedaisy.app.companion.data.POKEDEX_BLUE
import com.pokedaisy.app.companion.data.POKEDEX_BLUE_DE
import com.pokedaisy.app.companion.data.POKEDEX_BLUE_ES
import com.pokedaisy.app.companion.data.POKEDEX_BLUE_FR
import com.pokedaisy.app.companion.data.POKEDEX_BLUE_IT
import com.pokedaisy.app.companion.data.POKEDEX_CRYSTAL
import com.pokedaisy.app.companion.data.POKEDEX_CRYSTAL_DE
import com.pokedaisy.app.companion.data.POKEDEX_CRYSTAL_ES
import com.pokedaisy.app.companion.data.POKEDEX_CRYSTAL_FR
import com.pokedaisy.app.companion.data.POKEDEX_CRYSTAL_IT
import com.pokedaisy.app.companion.data.POKEDEX_GOLD
import com.pokedaisy.app.companion.data.POKEDEX_GOLD_DE
import com.pokedaisy.app.companion.data.POKEDEX_GOLD_ES
import com.pokedaisy.app.companion.data.POKEDEX_GOLD_FR
import com.pokedaisy.app.companion.data.POKEDEX_GOLD_IT
import com.pokedaisy.app.companion.data.POKEDEX_RED
import com.pokedaisy.app.companion.data.POKEDEX_RED_DE
import com.pokedaisy.app.companion.data.POKEDEX_RED_ES
import com.pokedaisy.app.companion.data.POKEDEX_RED_FR
import com.pokedaisy.app.companion.data.POKEDEX_RED_IT
import com.pokedaisy.app.companion.data.POKEDEX_YELLOW
import com.pokedaisy.app.companion.data.POKEDEX_YELLOW_DE
import com.pokedaisy.app.companion.data.POKEDEX_YELLOW_ES
import com.pokedaisy.app.companion.data.POKEDEX_YELLOW_FR
import com.pokedaisy.app.companion.data.POKEDEX_YELLOW_IT
import com.pokedaisy.app.companion.data.PokedexTables
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.i18n.tr
import kotlin.concurrent.Volatile

/**
 * Game Boy and Game Boy Color saves in the save editor and what's built on it: Red, Blue, Yellow, Gold, Silver and Crystal, every
 * Western retail cart ([GbCart]). FeatureFlags.gbSaves, set by the app when the process, the library and a game start; off, no cart is one.
 */
object GbSaves {
    @Volatile
    var enabled = false

    /** The cart with this whole-file SHA-1 when its saves can be read, or null (a hack, a Japanese cart, or the flag is off). */
    fun cartFor(sha1: String?): GbCart? = if (enabled) GbCart.forSha1(sha1) else null

    sealed class Result {
        class Ready(val editor: GbSaveEditor) : Result()
        class Failed(val reason: String) : Result()
    }

    /** [save] read with [cart]'s own [rom]. Blocking: off the UI thread. */
    fun open(cart: GbCart, rom: ByteArray, save: ByteArray): Result {
        val game = runCatching { GbGameData.read(cart, rom) }.getOrNull()
            ?: return Result.Failed(tr("This cart's tables aren't where they should be, so its save is left alone."))
        return when (val parsed = GbSaveFile.parse(save, cart.layout)) {
            is GbSaveFile.Parsed.Failed -> Result.Failed(parsed.reason)
            is GbSaveFile.Parsed.Ok -> Result.Ready(GbSaveEditor(parsed.save, game))
        }
    }
}

/**
 * The pictures the save tools draw a Game Boy Pokémon with, read from the player's own cart: its party icon (16x32, both
 * frames) and its 56x56 front picture. Species are Dex numbers, as [GbGameData]'s. Kept once made; blocking, off the UI thread.
 */
class GbMonArt(private val cart: GbCart, private val sha1: String, private val rom: ByteArray) {
    private val icons: Map<Int, RomArt.Image> by lazy {
        runCatching {
            if (cart.layout.gen == 1) Gen1Art.tablesFor(sha1)?.let { Gen1Art.icons(rom, it) }
            else Gen2Art.tablesFor(sha1)?.let { Gen2Art.icons(rom, it) }
        }.getOrNull().orEmpty()
    }
    private val fronts = LockedMap<Int, RomArt.Image>()

    fun icon(species: Int, egg: Boolean): RomArt.Image? = icons[if (egg) GbGameData.EGG else species]

    fun front(species: Int): RomArt.Image? {
        fronts[species]?.let { return it }
        val dex = dexOf(cart)
        val px = runCatching {
            dex.gen1?.let { Gen1Dex.frontPixels(it, species, rom) } ?: dex.gen2?.let { Gen2Dex.frontPixels(it, species, from = rom) }
        }.getOrNull() ?: return null
        return RomArt.Image(56, 56, px).also { fronts[species] = it }
    }

    private companion object {
        fun dexOf(cart: GbCart): PokedexTables = when (cart) {
            GbCart.RED -> POKEDEX_RED
            GbCart.RED_DE -> POKEDEX_RED_DE
            GbCart.RED_FR -> POKEDEX_RED_FR
            GbCart.RED_IT -> POKEDEX_RED_IT
            GbCart.RED_ES -> POKEDEX_RED_ES
            GbCart.BLUE -> POKEDEX_BLUE
            GbCart.BLUE_DE -> POKEDEX_BLUE_DE
            GbCart.BLUE_FR -> POKEDEX_BLUE_FR
            GbCart.BLUE_IT -> POKEDEX_BLUE_IT
            GbCart.BLUE_ES -> POKEDEX_BLUE_ES
            GbCart.YELLOW -> POKEDEX_YELLOW
            GbCart.YELLOW_DE -> POKEDEX_YELLOW_DE
            GbCart.YELLOW_FR -> POKEDEX_YELLOW_FR
            GbCart.YELLOW_IT -> POKEDEX_YELLOW_IT
            GbCart.YELLOW_ES -> POKEDEX_YELLOW_ES
            // Silver's pictures are its own, at Gold's places.
            GbCart.GOLD, GbCart.SILVER -> POKEDEX_GOLD
            GbCart.GOLD_DE, GbCart.SILVER_DE -> POKEDEX_GOLD_DE
            GbCart.GOLD_FR, GbCart.SILVER_FR -> POKEDEX_GOLD_FR
            GbCart.GOLD_IT, GbCart.SILVER_IT -> POKEDEX_GOLD_IT
            GbCart.GOLD_ES, GbCart.SILVER_ES -> POKEDEX_GOLD_ES
            GbCart.CRYSTAL -> POKEDEX_CRYSTAL
            GbCart.CRYSTAL_DE -> POKEDEX_CRYSTAL_DE
            GbCart.CRYSTAL_FR -> POKEDEX_CRYSTAL_FR
            GbCart.CRYSTAL_IT -> POKEDEX_CRYSTAL_IT
            GbCart.CRYSTAL_ES -> POKEDEX_CRYSTAL_ES
        }
    }
}
