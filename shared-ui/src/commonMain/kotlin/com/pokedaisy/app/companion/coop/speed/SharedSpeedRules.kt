package com.pokedaisy.app.companion.coop.speed

/**
 * How the engine's speed follows the co-op shared speed ([CoopSpeed.engineSpeed]); pure, so it's tested without an engine.
 *
 * `shared` is the agreed speed (null = no shared speed: the player's own rules, as before co-op). While there is one, the
 * player's FF, slow-mo, speed steps and scene speeds count for nothing ([requested]); our SMART still slows our game, and
 * the partner's SMART slows ours too, whatever FF MODE we picked ([slowed]), so both games wait in the same menus.
 */
object SharedSpeedRules {
    /** The speed asked for: the shared one, else the player's own ([solo]: FF, slow-mo, the scene / speed steps). */
    fun requested(shared: Float?, solo: Float): Float = shared ?: solo

    /** The engine holds 1x now instead of [requested]. */
    fun slowed(shared: Float?, requested: Float, smartMode: Boolean, localSmartSlows: Boolean, partnerSlowed: Boolean): Boolean =
        if (shared != null) requested > 1f && (smartMode && localSmartSlows || partnerSlowed)
        else smartMode && requested > 1f && localSmartSlows

    /** What we tell the partner: our own SMART is slowing our game now (never on NORMAL, never at 1x or below). */
    fun localSlowedToSend(smartMode: Boolean, requested: Float, localSmartSlows: Boolean): Boolean =
        smartMode && requested > 1f && localSmartSlows
}
