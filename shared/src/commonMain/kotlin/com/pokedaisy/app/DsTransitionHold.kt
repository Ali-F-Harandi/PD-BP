package com.pokedaisy.app

import com.pokedaisy.app.companion.data.GameField

/**
 * DS LAYOUT's transition hold (one screen; the players' "loading takes too long", 2026-11-09): from the moment a DS game
 * starts going from one screen to the next on the way into or out of a menu (the X menu to the party, the party back to
 * the field) until the new screen has been fully lit for [LIT_FRAMES], both screens keep the last picture from before
 * the fade and the game runs flat out behind them (EmulatorEngine.dsHold / GameViewController). Nothing in between is
 * worth watching: a fade to black, black while the game loads, the new screen fading or sliding in.
 *
 * HeartGold's, headless (nds_dump `trace`, Goldenrod City, X menu > POKéMON and back): into the party ~12 frames of a
 * master-brightness fade, ~32 of black, ~16 of a blank touch screen, then ~12 of its rows sliding in; back out ~17 frames
 * of its own, a ~12 frame fade, ~78 of black, a ~15 frame fade in. Black 2's (Humilau City, the same): a 4 frame fade,
 * ~32 of black, ~12 fading in (its party's top screen stays one colour); back out ~100 of black. DsTransitionHoldTest
 * replays both.
 *
 * [fast]: the top screen faded or went dark too. It no longer changes the speed (the engines keep the speed asked for: run
 * flat out at 1x, the game's song ran ahead and the music jumped on every menu, 1.7.0's reports); it's kept for the logs.
 * Before, only then did the game run flat out and muted. A fade of the touch screen
 * alone may be a page of its own turning over - Black's X menu fades only that screen, ~11 frames in and ~9 out, the top
 * screen lit, and run muted those were a cut in the music each time a menu opened (GitHub #840) - or the first part of a
 * change of both (HeartGold's party fades its touch screen 11 frames before the top one): held at the game's own speed,
 * with its sound, until it's clear which.
 *
 * Fed once a frame, right after it ran and before its picture is shown, so the frame the fade starts on is never seen.
 */
class DsTransitionHold {
    /** Both screens are held. */
    var holding = false
        private set

    /** The top screen has faded or gone dark during this hold: a change of both screens, run flat out and muted. Before
     * that (the touch screen alone fading) the hold keeps the pictures but the game runs at its own speed, with sound. */
    var fast = false
        private set

    /** Frames run since the hold began. */
    var frames = 0
        private set

    private var lit = 0
    private var halfLit = 0
    private var lastFade = 0
    private var stillFrames = 0
    private var darkFrames = 0
    // Released without the game coming back (a shade that stayed, the cap): not again until the screens are lit.
    private var blocked = false

    /**
     * One frame: [fade] is the core's master brightness fade (engine A bits 0-7, engine B bits 8-15),
     * [state] the field read (its DARK_TOP / DARK_BOTTOM / BATTLE bits), [inFlow] whether the game wants its touch
     * screen or a menu screen is up (flows which hold through the black), [on] whether one screen's DS stage is up.
     * Returns [holding].
     */
    fun step(fade: Int, state: Int, inFlow: Boolean, on: Boolean): Boolean {
        val darkTop = state and GameField.DARK_TOP != 0
        val darkBottom = state and GameField.DARK_BOTTOM != 0
        val black = darkTop && darkBottom
        val fading = fade != 0
        // The top screen's part in it (engine A's fade, bits 0-7).
        val topGoing = fade and 0xFF != 0 || darkTop
        if (!fading && !black) blocked = false
        if (!on) return release()
        if (!holding) {
            // A battle's own fades (its bag, its party, a move's flash) are its business: DS LAYOUT's battle rules.
            if (blocked || !inFlow || state and GameField.BATTLE != 0 || !(fading || black)) return false
            holding = true
            fast = topGoing
            frames = 0
            lit = 0
            halfLit = 0
            lastFade = fade
            stillFrames = 0
            darkFrames = 0
            return true
        }
        frames++
        if (topGoing) fast = true
        // A shade that holds still part way down (a page's own, not a fade on its way): not a transition.
        stillFrames = if (fading && fade == lastFade && partial(fade)) stillFrames + 1 else 0
        // One screen kept all the way down while the other is lit and steady: a game that leaves its touch screen dark on
        // the field (Heartfelt Gold and Boundless Black 2 after a battle, engine B at 16), not a load. Before, only the cap
        // let go: the picture stood still 10 s while the game ran (PD-Q6KLJH, PD-G4GZ3M, 1.7.1 / 1.7.2-beta.1).
        darkFrames = if (fade == lastFade && oneScreenDown(fade, darkTop, darkBottom)) darkFrames + 1 else 0
        lastFade = fade
        if (stillFrames >= STILL_FRAMES || darkFrames >= DARK_FRAMES || frames >= MAX_FRAMES) {
            blocked = true
            return release()
        }
        // The touch screen lit, no fade left on either: what's next is up (a page may leave its top screen one colour -
        // Black 2's party does, the whole time it's up).
        lit = if (!fading && !darkBottom) lit + 1 else 0
        // Only the top screen lit (a page with nothing on its touch screen): lit enough after a while.
        halfLit = if (!fading && !black) halfLit + 1 else 0
        if (lit >= LIT_FRAMES || halfLit >= HALF_LIT_FRAMES) return release()
        return true
    }

    /** Ends a hold now (the game closed, the stage changed). */
    fun release(): Boolean {
        holding = false
        fast = false
        return false
    }

    private fun partial(fade: Int): Boolean = (fade and 0xFF) in 1..15 || (fade shr 8 and 0xFF) in 1..15

    /** One engine's brightness all the way down (16), the other screen untouched and not dark. */
    private fun oneScreenDown(fade: Int, darkTop: Boolean, darkBottom: Boolean): Boolean {
        val a = fade and 0xFF
        val b = fade shr 8 and 0xFF
        return a == 0 && !darkTop && b >= 16 || b == 0 && !darkBottom && a >= 16
    }

    companion object {
        /** Frames the touch screen must be lit (and no fade running) before the hold lets go: HeartGold's party slides its
         * rows in for ~12 after its first lit frame. */
        const val LIT_FRAMES = 12

        /** ...or this many with only the top screen lit. */
        const val HALF_LIT_FRAMES = 45

        /** Frames a fade may stay at one step part way before it counts as a page's shade, not a fade. */
        const val STILL_FRAMES = 20

        /** Frames one screen may stay all the way down, the other lit, before that counts as the game's own look (a second:
         * HeartGold's party darkens its touch screen ~11 frames before the top one, a load ~32 with both down). */
        const val DARK_FRAMES = 60

        /** The most a hold runs (~10 s of game time). */
        const val MAX_FRAMES = 600

        /** While held, only every this many frames is drawn (the rest aren't seen): a DS frame's drawing is much of its cost. */
        const val DRAW_EVERY = 4
    }
}
