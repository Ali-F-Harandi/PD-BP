package com.pokedaisy.app

import android.view.InputDevice
import android.view.MotionEvent

/** Android events end here; the mappings and input state live in the shared GbaInput. */
fun GbaInput.onMotion(event: MotionEvent): Boolean {
    setAxes(GbaInput.motionBits(event) ?: return false)
    return true
}

/**
 * A controller's motion as every position that changes what's pressed. Android packs the moves since the last screen
 * refresh into one event (more of them while the UI thread is busy, and a Bluetooth pad's reports come in bursts): a tap of
 * the D-pad in the middle of one was read as nothing, since only the last position was looked at.
 */
class MotionSteps {
    private var last = 0

    fun each(event: MotionEvent, deliver: (MotionEvent) -> Boolean): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK) && event.action == MotionEvent.ACTION_MOVE) {
            for (h in 0 until event.historySize) {
                val bits = state { event.getHistoricalAxisValue(it, h) }
                if (bits == last) continue
                last = bits
                val step = at(event, h)
                deliver(step)
                step.recycle()
            }
            last = state { event.getAxisValue(it) }
        }
        return deliver(event)
    }

    private fun at(event: MotionEvent, h: Int): MotionEvent {
        val count = event.pointerCount
        val props = Array(count) { i -> MotionEvent.PointerProperties().also { event.getPointerProperties(i, it) } }
        val coords = Array(count) { i -> MotionEvent.PointerCoords().also { event.getHistoricalPointerCoords(i, h, it) } }
        return MotionEvent.obtain(event.downTime, event.getHistoricalEventTime(h), event.action, count, props, coords, event.metaState,
            event.buttonState, event.xPrecision, event.yPrecision, event.deviceId, event.edgeFlags, event.source, event.flags)
    }

    /** What the axes press: the stick / D-pad, and the triggers past half way. */
    private inline fun state(axis: (Int) -> Float): Int = stateOf(
        axis(MotionEvent.AXIS_X), axis(MotionEvent.AXIS_Y), axis(MotionEvent.AXIS_HAT_X), axis(MotionEvent.AXIS_HAT_Y),
        maxOf(axis(MotionEvent.AXIS_LTRIGGER), axis(MotionEvent.AXIS_BRAKE)), maxOf(axis(MotionEvent.AXIS_RTRIGGER), axis(MotionEvent.AXIS_GAS)),
    )

    private fun stateOf(x: Float, y: Float, hatX: Float, hatY: Float, left: Float, right: Float): Int =
        GbaInput.axisBits(x, y, hatX, hatY) or (if (left > 0.5f) 1 shl 16 else 0) or (if (right > 0.5f) 1 shl 17 else 0)
}

fun GbaInput.Companion.motionBits(event: MotionEvent): Int? {
    if (event.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) return null
    return axisBits(
        event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y),
        event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y),
    )
}
