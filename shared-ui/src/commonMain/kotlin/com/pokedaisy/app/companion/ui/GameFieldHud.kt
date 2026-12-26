package com.pokedaisy.app.companion.ui

import androidx.compose.ui.geometry.Rect
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.hasData

/** Both hosts show the field overlay only after the core's settled field signal. */
fun fieldHudShown(enabled: Boolean, portrait: Boolean, onField: Boolean, snapshot: SnapshotView) =
    enabled && !portrait && onField && snapshot.hasData && !snapshot.unsupported && !snapshot.inBattle && snapshot.blocked == null

/**
 * Where a game draws a gauge of its own over the field, for the HUD's corners to keep off ([FieldHud]'s `avoid`): Wild
 * Indigo's Oxygen, always up away from its ship, at (168, 16) to (232, 32) of its 240 x 160 - under CORNERS' minimap. In
 * the HUD's box ([boxW] x [boxH] px): [frame] = the game's picture there, else (EXPAND) its 3:2 in the middle, shrunk
 * about its centre by the ZOOM step ([zoom], 1 = 1x). Null: the game has none.
 */
fun fieldGaugeRect(game: GameKind?, boxW: Float, boxH: Float, frame: Rect?, zoom: Float = 1f): Rect? {
    if (game != GameKind.WILD_INDIGO || boxW <= 0f || boxH <= 0f) return null
    // (The touch controls' columns come as a frame with no bottom: not the picture.)
    val picture = frame?.takeIf { it.width > 0f && it.bottom <= boxH + 1f }
    val scale = if (picture != null) minOf(picture.width / 240f, picture.height / 160f)
        else minOf(boxW / 240f, boxH / 160f) / zoom.coerceAtLeast(1f)
    val cx = picture?.center?.x ?: (boxW / 2f)
    val cy = picture?.center?.y ?: (boxH / 2f)
    return Rect(cx + 48f * scale, cy - 64f * scale, cx + 112f * scale, cy - 48f * scale)
}
