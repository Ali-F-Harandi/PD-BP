package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.CompanionAchievements
import com.pokedaisy.app.companion.FieldHudPart
import com.pokedaisy.app.companion.FieldHudStyle
import com.pokedaisy.app.companion.PokemonPicturesSwitch
import com.pokedaisy.app.companion.data.PokedexTables
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.hasData
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Resolves the active GB/GBC front-sprite tables for [LocalPokemonPictures] on [FieldHud]. */
fun fieldHudPokemonPictures(snapshot: SnapshotView, prefs: Prefs): PokedexTables? =
    snapshot.pokedex?.tables?.takeIf {
        // Read the switch's version first so flipping POKéMON PICTURES redraws immediately.
        PokemonPicturesSwitch.version >= 0 && prefs.pokemonPictures && pokemonPicturesOffered(snapshot.game)
    }

/** Renders [MoveLearningHudCard] over the game when the move-learning prompt is active and enabled in [style]. */
@Composable
fun MoveLearningOverlay(
    hudOn: Boolean,
    upright: Boolean,
    snapshot: SnapshotView,
    style: FieldHudStyle,
) {
    if (hudOn && !upright && snapshot.moveLearning != null && style.shows(FieldHudPart.MOVE_ADVICE)) {
        MoveLearningHudCard(snapshot, style)
    }
}

/**
 * Shared over-game alerts & popups layer used by both Android and iOS:
 * - [SpoilerAskHost]
 * - Over-game [AchievementPopupHost]
 * - [ItemToastHost] (when [itemPopupsOn])
 * - Over-game [AchievementIndicators] when the companion is not currently visible
 */
@Composable
fun GameOverlayAlerts(
    snapshot: SnapshotView,
    achievements: CompanionAchievements?,
    itemPopupsOn: Boolean,
    itemToastReset: Int,
    clearTopPx: Int,
    clearBottomPx: Int,
    spoilersActive: Boolean = true,
    roomy: Boolean = false,
    topPadding: Dp? = null,
    modifier: Modifier = Modifier,
    currentFrame: () -> Long = { snapshot.frameCounter },
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val narrow = maxWidth < 600.dp
        val density = LocalDensity.current
        val clearTop = topPadding ?: with(density) { clearTopPx.toDp() }
        val clearBottom = with(density) { clearBottomPx.toDp() }
        SpoilerAskHost(
            active = spoilersActive,
            roomy = roomy,
            onCompanion = false,
            modifier = Modifier.padding(top = clearTop + 8.dp),
            cardModifier = Modifier.width(maxWidth * if (narrow) 0.94f else 0.54f),
            maxWidth = maxWidth,
        )
        AchievementPopupHost(
            achievements,
            Modifier.padding(top = clearTop + 8.dp),
            overGame = true,
        )
        val companionSeen by produceState(AchievementPopupRoute.companionSeen()) {
            // A host added / removed or the panel shown / hidden by the app comes at once ([AchievementPopupRoute.seenState]);
            // a host's view hidden by the platform alone (a DS touch screen over the companion, the Presentation) sends no
            // event, so it's also checked twice a second. An unchanged value recomposes nothing.
            while (true) {
                value = AchievementPopupRoute.companionSeen()
                withTimeoutOrNull(500) { AchievementPopupRoute.seenState.drop(1).first() }
            }
        }
        if (itemPopupsOn) {
            ItemToastHost(
                snapshot.items,
                snapshot.connected,
                snapshot.hasData,
                itemToastReset,
                snapshot.frameCounter,
                Modifier.align(Alignment.TopCenter).padding(top = clearTop + 8.dp),
                inBattle = snapshot.inBattle,
                currentFrame = currentFrame,
            )
        }
        if (!companionSeen) {
            AchievementIndicators(
                achievements,
                Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = clearBottom + 8.dp),
            )
        }
    }
}
