package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.Black2Redux
import com.pokedaisy.app.companion.data.BlazeBlack
import com.pokedaisy.app.companion.data.HeartfeltGold
import com.pokedaisy.app.companion.data.HgReloaded
import com.pokedaisy.app.companion.data.OriginHeartGold
import com.pokedaisy.app.companion.data.RenegadePlatinum
import com.pokedaisy.app.companion.data.SacredGold
import okio.Path
import kotlin.concurrent.Volatile

/**
 * The ROM hacks' saves in the save editor and everything built on it (TRADE, COLLECTION, MISSING, PAL PARK, POKé TRANSFER,
 * cloud trades and the web's rules sheets): the hacks [Gen3SaveReader] knows by hash (their own layouts and rules) and the DS
 * hacks with a family of their own (Renegade Platinum, Sacred Gold / Storm Silver, Heartfelt Gold, Origin HeartGold, the
 * Black 2 / White 2 Redux builds, Blaze Black / Volt White). Off, they're turned away as unreadable; retail carts and carts edited in place under a
 * retail layout read as before. FeatureFlags.saveEditorHacks, set by the app when the process, the library and a game start.
 */
object SaveEditorHacks {
    @Volatile
    var enabled = false

    /** Whether [rom], a DS cart whose header says [code], is one of the hacks above. Reads a word or two: not on the UI thread. */
    fun isDsHack(code: String, rom: Path): Boolean = when (code) {
        RenegadePlatinum.CODE -> RenegadePlatinum.matches(rom)
        Black2Redux.CODE_BLACK2, Black2Redux.CODE_WHITE2 -> Black2Redux.matches(rom)
        BlazeBlack.CODE_BLACK, BlazeBlack.CODE_WHITE -> BlazeBlack.matches(rom)
        HeartfeltGold.CODE, SacredGold.CODE_STORM_SILVER -> HeartfeltGold.matches(rom) || HgReloaded.matches(rom) || SacredGold.matches(rom)
        OriginHeartGold.CODE -> OriginHeartGold.matches(rom)
        else -> false
    }
}
