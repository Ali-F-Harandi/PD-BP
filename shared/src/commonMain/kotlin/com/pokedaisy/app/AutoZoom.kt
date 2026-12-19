package com.pokedaisy.app

/** EXPAND's AUTO ZOOM IN, per kind of screen: pull in to 1x, keep the player's ZOOM step, or show the game's own
 * picture with no wide margins ([WideCamera]'s native window). Stored by [id], so old settings load. */
enum class AutoZoomMode(val id: Int) {
    PULL_IN(0),
    KEEP(1),
    NO_EXPAND(2);

    companion object {
        fun of(id: Int): AutoZoomMode = entries.firstOrNull { it.id == id } ?: PULL_IN
    }
}
