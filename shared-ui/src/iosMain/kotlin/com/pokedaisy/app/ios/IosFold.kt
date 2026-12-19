package com.pokedaisy.app.ios

import com.pokedaisy.app.companion.FoldMode
import com.pokedaisy.app.companion.FoldPosture
import com.pokedaisy.app.companion.ui.PortraitLayout
import kotlin.math.roundToInt

/**
 * Native hinge and division-region snapshot reported by `DuoHingeObserver.swift` (iOS 27.1+ `UIHingeInteraction` and
 * `UIView.reservedRegions(kind: .division, options: [.includeInactive])`). All bounds are in window pixels.
 */
internal data class IosHingeState(
    val present: Boolean = false,
    val closed: Boolean = false,
    val halfOpened: Boolean = false,
    val hasDivision: Boolean = false,
    val horizontal: Boolean = false,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
) {
    /** Resolves this raw snapshot into a shared [FoldPosture] in stage-local coordinates, or null when unsplit. */
    fun toFoldPosture(
        stageX: Int,
        stageY: Int,
        stageW: Int,
        stageH: Int,
        foldMode: FoldMode,
    ): FoldPosture? {
        if (!present || !hasDivision || closed) return null
        return FoldPosture.of(
            halfOpened = halfOpened,
            separating = false,
            horizontal = horizontal,
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            stageX = stageX,
            stageY = stageY,
            stageW = stageW,
            stageH = stageH,
            foldMode = foldMode,
        )
    }
}

/** Pure layout routing derived from the current window size, hinge snapshot, and user preferences. */
internal data class IosFoldLayout(
    val fold: FoldPosture?,
    val tabletop: Boolean,
    val book: Boolean,
    /** Closed iPhone Duo 5.4" cover screen: single-screen Window mode for Companion and DS Touch Screen. */
    val closedWindowMode: Boolean,
    /** Companion (or DS touch pane) sits under the game: Tabletop, or standard upright phone. */
    val under: Boolean,
    /** Touch controls use the upright portrait layout (below game) vs landscape side layout. */
    val touchUpright: Boolean,
    /** Game picture aligns to the top of its container (upright phone, Closed Portrait, or tall Book page with deck). */
    val gameTopAligned: Boolean,
    /** Side/window layout places touch controls cleanly below the top-aligned game when enough vertical room exists. */
    val controlsBelowGame: Boolean,
)

internal fun computeIosFoldLayout(
    hinge: IosHingeState?,
    stageX: Int,
    stageY: Int,
    stageW: Int,
    stageH: Int,
    foldMode: FoldMode,
    touchVisible: Boolean,
    aspect: Float,
    barHeight: Int = 0,
): IosFoldLayout {
    val rawUpright = stageH >= stageW
    if (hinge == null || !hinge.present) {
        return IosFoldLayout(
            fold = null,
            tabletop = false,
            book = false,
            closedWindowMode = false,
            under = rawUpright,
            touchUpright = rawUpright,
            gameTopAligned = rawUpright,
            controlsBelowGame = false,
        )
    }
    val closedWindowMode = hinge.closed
    // On iPhone Duo, Book (side-by-side) is not used:
    // - Portrait (horizontal crease, half-open or fully unfolded): Top & Bottom (TABLETOP) split at the crease.
    // - Landscape (vertical crease, half-open or fully unfolded): standard landscape mode (no jump when unfolding flat).
    val fold = if (!closedWindowMode && foldMode != FoldMode.OFF && hinge.hasDivision && hinge.horizontal) {
        hinge.copy(halfOpened = true).toFoldPosture(stageX, stageY, stageW, stageH, foldMode)
    } else null
    val tabletop = fold?.kind == FoldPosture.Kind.TABLETOP
    val book = false
    val under = tabletop || (!closedWindowMode && rawUpright)

    val controlsBelowGame = if (!under && (book || closedWindowMode) && touchVisible && stageW > 0 && stageH > 0 && aspect > 0f) {
        val controlsW = if (book) fold!!.start.coerceIn(0, stageW) else stageW
        val gh = (controlsW / aspect).roundToInt() + barHeight
        gh in 1 until stageH && PortraitLayout.padInGap(controlsW, stageH - gh)
    } else {
        false
    }

    val touchUpright = when {
        tabletop -> false // Each iPhone Duo Tabletop half is wider than tall (1878x1335); use landscape side thumbs.
        under -> true
        else -> controlsBelowGame
    }
    val gameTopAligned = (under && !tabletop) || controlsBelowGame

    return IosFoldLayout(
        fold = fold,
        tabletop = tabletop,
        book = book,
        closedWindowMode = closedWindowMode,
        under = under,
        touchUpright = touchUpright,
        gameTopAligned = gameTopAligned,
        controlsBelowGame = controlsBelowGame,
    )
}
