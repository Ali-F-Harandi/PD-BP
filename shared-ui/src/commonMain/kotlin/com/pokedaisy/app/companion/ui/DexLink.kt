package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing

/**
 * Opens a Pokémon's DEX entry from a picture of it elsewhere in the companion (battle INFO / SUGGESTIONS / BATTLE FOCUS'
 * cards, GUIDE's rows), by species id. [CompanionScreen] provides it while the game has a Pokédex it can open, and BACK on
 * the entry puts the screen the tap came from back; null = no link, the pictures stay plain.
 */
val LocalDexLink = compositionLocalOf<((Int) -> Unit)?> { null }

/**
 * A Pokémon's picture that opens its DEX entry ([LocalDexLink]) on a tap: a D-pad stop with the focus ring on [shape] (the
 * picture's own outline). Nothing where there's no link, no species (an egg, a PC fan game's own Pokémon) or no [name].
 */
fun Modifier.dexLink(species: Int, name: String, shape: Shape): Modifier = composed {
    val open = LocalDexLink.current
    if (open == null || species <= 0 || name.isEmpty()) return@composed Modifier
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Modifier
        .gbaFocusRing(focused, shape)
        .soundClickable(interactionSource = source, indication = null) { open(species) }
        .semantics { contentDescription = tr("{0}: DEX entry", name) }
}

/**
 * A Pokémon's name beside its [dexLink] picture: a tap opens the same entry (players reach for the name too), but it's no
 * D-pad stop of its own, since the picture already is one.
 */
fun Modifier.dexNameLink(species: Int, name: String): Modifier = composed {
    val open = LocalDexLink.current
    if (open == null || species <= 0 || name.isEmpty()) return@composed Modifier
    Modifier
        .focusProperties { canFocus = false }
        .soundClickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open(species) }
}
