package com.pokedaisy.app.companion.coop.speed

/** Every control that changes the game's speed: while a co-op shared speed rules, each asks the partner instead. */
enum class SpeedControl { FF_TOGGLE, FF_HOLD, SPEED_CYCLE, SLOWMO_HOLD, TOUCH_FF, QUICK_FF, SETTINGS_FF, SETTINGS_FF_SPEED, SETTINGS_GAME_SPEED, SETTINGS_SCENE }

/**
 * Where a speed control goes. Linked (a shared speed rules), a press opens FAST FORWARD TOGETHER's pick-list and a release
 * does nothing (a hold's end has nothing to undo: the press never changed the speed); solo, the control works as always.
 */
object SpeedControlRoute {
    @Suppress("UNUSED_PARAMETER")
    fun opensPicker(control: SpeedControl, pressed: Boolean, linked: Boolean): Boolean = linked && pressed
}
