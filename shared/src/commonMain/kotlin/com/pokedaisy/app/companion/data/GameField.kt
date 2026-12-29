package com.pokedaisy.app.companion.data

/** pk_wide.h's field bits, shared by Android's JNI and the portable core. Unknown games return zero. */
object GameField {
    const val KNOWN = 1
    const val LOCKED = 2
    const val BATTLE = 4
    const val TEXT = 8
    const val BIKE = 16
    const val WILD_HELD = 32
    const val SURF = 64
    const val AVATAR = 128
    /** DS only: the overworld map process is active. */
    const val SCREEN = 256
    /** DS only; GBA uses FfMenuWatch. */
    const val MENU = 512
    /** DS only: a battle waits for the player's command (SMART's 1x). */
    const val BATTLE_INPUT = 1024
    /** DS only: the game wants its touch screen (X menu, menu screen, battle bag/party/prompt). */
    const val TOUCH = 2048
    /** DS only: battle command/move panel wants the touch screen when BATTLE BUTTONS can't stand in. */
    const val TOUCH_BATTLE_MENU = 4096
    /** DS only: a menu screen whose page is all on the touch screen (floats alone over the overworld). */
    const val TOUCH_ONLY = 8192
    /** DS only: the touch screen being requested fades in first (a battle's bag / party). */
    const val TOUCH_FADES = 16384
    /** DS only: the top screen is one flat colour (black / fade). */
    const val DARK_TOP = 32768
    /** DS only: the bottom (touch) screen is one flat colour (black / fade). */
    const val DARK_BOTTOM = 65536
    /** DS only: a menu screen whose page is all on the top screen (Platinum X menu / party / options). */
    const val TOP_ONLY = 131072
    const val WINDOW = 262144
    /** A game that is no field (Pokemon Conquest): EXPAND has its map to widen; nothing that waits for a field runs. */
    const val STAGE = 524288
    /** DS only: HeartGold / SoulSilver's X menu or a script's question holds the touch screen (not set while a menu's screen is up). */
    const val OVERWORLD_TOUCH = 1048576
    /** DS only: the touch screen has something to look at while the player walks (the Dowsing Machine). */
    const val TOUCH_BESIDE = 2097152

    /** Ruby/Sapphire's map type controls weather and lighting too, so it must not be changed for indoor running. */
    fun supportsRunIndoors(code: String) = !code.startsWith("AXV") && !code.startsWith("AXP")
}
