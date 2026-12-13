package com.pokedaisy.app.ios

import com.pokedaisy.app.companion.DsFieldActions
import com.pokedaisy.app.companion.data.DsCartFeatures
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.core.PkApiCore
import com.pokedaisy.app.game.GameSession

/**
 * iOS adapter over shared [DsFieldActions], binding `PkApiCore`'s `pk_nds_call.h` entry points.
 */
internal class IosDsFieldActions(
    active: () -> Boolean,
    session: () -> GameSession?,
    snapshot: () -> SnapshotView,
    handedOver: () -> Unit,
    deliver: (() -> Unit) -> Unit,
    pcUsed: () -> Unit = {},
    flyUsed: () -> Unit = {},
    fieldState: () -> Int = { 0 },
    cartFeatures: () -> DsCartFeatures = { DsCartFeatures() },
    tradeEvoEnabled: () -> Boolean = { false },
    postAction: (action: Int, a0: Int, a1: Int, a2: Int, a3: Int) -> Int = PkApiCore::ndsAction,
    actionStatus: (seq: Int) -> Int = PkApiCore::ndsActionStatus,
    actionResults: (seq: Int) -> IntArray? = PkApiCore::ndsActionResults,
    setItemEffect: (heal: Int, healDiv: Int, revive: Int, statusMask: Int, pp: Int, ppAll: Int) -> Unit = PkApiCore::ndsItemEffect,
    cancelNative: () -> Unit = PkApiCore::ndsActionCancel,
) : DsFieldActions(
    active = active,
    session = session,
    snapshot = snapshot,
    fieldState = fieldState,
    cartFeatures = cartFeatures,
    tradeEvoEnabled = tradeEvoEnabled,
    handedOver = handedOver,
    deliver = deliver,
    pcUsed = pcUsed,
    flyUsed = flyUsed,
    postAction = postAction,
    actionStatus = actionStatus,
    actionResults = actionResults,
    setItemEffect = setItemEffect,
    cancelNative = cancelNative,
) {
    companion object {
        const val MAX_POLL_FRAMES = DsFieldActions.MAX_POLL_FRAMES
    }
}
