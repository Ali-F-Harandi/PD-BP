package com.pokedaisy.app.game

import com.pokedaisy.app.GbaInput
import com.pokedaisy.app.GbaControls
import com.pokedaisy.app.Hotkeys
import com.pokedaisy.app.companion.KeyCapture
import com.pokedaisy.app.companion.data.KeyCodes
import kotlinx.atomicfu.atomic
import platform.GameController.*
import kotlin.concurrent.Volatile

/** GameController only supplies canonical keys and axes; shared models own mapping, capture and turbo. */
class GameInput internal constructor(
    private val pads: () -> List<GCExtendedGamepad>,
    private val loadControls: () -> GbaControls.KeyMaps,
) {
    /** Immutable manual-input snapshot published on main ([poll]) and consumed on the emulator thread. */
    data class Snapshot(
        val mask: Int = 0,
        val turboMask: Int = 0,
        val cameraX: Float = 0f,
        val cameraY: Float = 0f,
    )

    constructor() : this(
        {
            val raw = GCController.controllers()
            if (raw.isEmpty()) emptyList()
            else raw.mapNotNull { (it as? GCController)?.extendedGamepad }
        },
        IosGameInputBindings::load,
    )
    var touchKeys = 0
    var touchTurbo = 0
    /** Latched turbo buttons (QUICK MENU > TURBO A): holding a latched button mashes it until toggled off. */
    var turboLatch: Int
        get() = buttons.input.turboLatch
        set(value) {
            if (buttons.input.turboLatch == value) return
            buttons.input.turboLatch = value
            publishSnapshot()
        }
    /** On-screen X/Y are canonical controller keys, so the existing bindings and hotkeys decide their meaning. */
    var touchButtonKeys: Set<Int> = emptySet()
    /** A DS game runs: hardware keys follow GAME BUTTONS' DS map (X/Y -> CoreKey.X / CoreKey.Y). */
    var ds: Boolean
        get() = buttons.input.ds
        set(value) {
            if (buttons.input.ds == value) return
            buttons.quarantine(hardware().keys + touchButtonKeys)
            buttons.input.ds = value
            // A DS game keeps the keys on its X / Y, as on Android: a hotkey bound to X alone (COMPANION, a state's)
            // took the press and the game's X menu never opened (iPad, a controller's X).
            val input = buttons.input
            Hotkeys.dsOwnKeys = if (value) { { input.dsOwnKeys() } } else { { emptySet() } }
            publishSnapshot()
        }
    private val frame = atomic(0L)
    private val pressBits = atomic(0)
    private val published = atomic(Snapshot())
    private var lastSnapMask = 0
    private var lastSnapTurbo = 0
    private var lastSnapCameraX = 0f
    private var lastSnapCameraY = 0f
    private val controllerScratch = HashSet<Int>()
    private val combinedScratch = HashSet<Int>()
    private val heldScratch = HashSet<Int>()
    private val hwScratch = Hardware(controllerScratch, combinedScratch)
    private val buttons = PolledGameKeys()

    init {
        // A game's input starts with ds off, and [ds]'s setter only acts on a change: the DS game before this one
        // left its X / Y keys in Hotkeys, so a GBA game's hotkey on them did nothing until the app restarted.
        Hotkeys.dsOwnKeys = { emptySet() }
    }
    // A second view of the same bindings handles only QUICK MENU while it owns manual input.
    // Reusing PolledGameKeys preserves chord quarantine and reentrant ownership changes.
    private val menuShortcut = PolledGameKeys().also { keys ->
        keys.onHotkey = { if (quickMenuCaptured || overlayMenuCaptured) onHotkey(it) }
    }
    val capture: KeyCapture get() = buttons.capture
    var onHotkey: (Hotkeys.Event) -> Unit
        get() = buttons.onHotkey
        set(value) { buttons.onHotkey = value }
    fun setHotkeys(model: Hotkeys?) {
        val held = hardware().keys + touchButtonKeys
        buttons.setHotkeys(model, held)
        menuShortcut.setHotkeys(model?.forActions(listOf(Hotkeys.Action.QUICK_MENU)), held)
        publishSnapshot()
    }
    private val touchGate = ManualInputGate()
    private val axesGate = ManualInputGate()
    private val lookGate = ManualInputGate()
    @Volatile var cameraX = 0f
        private set
    @Volatile var cameraY = 0f
        private set

    init {
        buttons.input.setControls(loadControls())
        capture.onActiveChanged = { ownership(ManualInputGate.Owner.BINDING, it) }
    }

    var companionCaptured = false
        set(value) {
            if (field == value) return
            field = value
            ownership(ManualInputGate.Owner.COMPANION, value)
        }
    var onCompanionButtons: (Int) -> Unit = {}
    var onCompanionAim: (Float, Float) -> Boolean = { _, _ -> false }
    /** While a DS battle strip (`DsBattleMenu`) is active, unclaimed D-pad/A/B steer its cursor while hotkeys stay active. */
    var dsBattleMenuCaptured = false
        set(value) {
            if (field == value) return
            field = value
            val h = hardware()
            if (!value) {
                axesGate.quarantineUntilNeutral()
                battleMaskQuarantine = (buttons.input.hardwareMask or h.axes) and DS_BATTLE_KEYS
            } else {
                battleMaskQuarantine = 0
            }
            publishSnapshot()
        }
    var onDsBattleButtons: (Int) -> Unit = {}
    private var battleMaskQuarantine = 0
    var quickMenuCaptured = false
        set(value) {
            if (field == value) return
            if (!value) axesGate.quarantineUntilNeutral()
            field = value
            menuShortcut.quarantine(hardware().keys + touchButtonKeys)
            publishSnapshot()
        }
    /** HUD/battle modals allow only their Quick Menu shortcut; editor/binding/background still win. */
    var overlayMenuCaptured = false
        set(value) {
            if (field == value) return
            field = value
            menuShortcut.quarantine(hardware().keys + touchButtonKeys)
            publishSnapshot()
        }
    var keyboardCaptured = false
        set(value) {
            if (field == value) return
            field = value
            buttons.quarantine(hardware().keys + touchButtonKeys)
            menuShortcut.quarantine(hardware().keys + touchButtonKeys)
            publishSnapshot()
        }
    fun editorCaptured(on: Boolean) = ownership(ManualInputGate.Owner.EDITOR, on)
    fun backgroundCaptured(on: Boolean) = ownership(ManualInputGate.Owner.BACKGROUND, on)

    private fun ownership(owner: ManualInputGate.Owner, on: Boolean) {
        touchGate.setBlocked(owner, on, touchKeys or touchTurbo)
        val hardware = hardware()
        axesGate.setBlocked(owner, on, hardware.axes)
        lookGate.setBlocked(owner, on, hardware.lookHeld)
        if (on) {
            cameraX = 0f
            cameraY = 0f
        }
        buttons.quarantine(hardware.keys + touchButtonKeys)
        menuShortcut.quarantine(hardware.keys + touchButtonKeys)
        publishSnapshot()
    }

    /** End a sustained game press. The player must release held hardware before it can act again. */
    fun releaseManualInput() {
        axesGate.quarantineUntilNeutral()
        buttons.quarantine(hardware().keys + touchButtonKeys)
        publishSnapshot()
    }

    /** Clear on-screen touch state and immediately publish the cleared snapshot (main thread, before state I/O). */
    fun clearTouch() {
        touchKeys = 0
        touchTurbo = 0
        buttons.input.setTouchBits(0, 0)
        publishSnapshot()
    }

    fun reloadBindings() {
        buttons.quarantine(hardware().keys + touchButtonKeys)
        buttons.input.setControls(loadControls())
        publishSnapshot()
    }

    /** Registered field items use a separate synthetic press channel from battle automation (any thread). */
    fun setPress(bits: Int) {
        pressBits.value = bits
    }

    /** Latest manual input snapshot published by [poll] on main; safe to read from the emulator thread. */
    fun snapshot(): Snapshot = published.value

    private fun publishSnapshot() {
        val suppress = if (dsBattleMenuCaptured && !companionCaptured && !capture.active && !touchGate.blocked) {
            DS_BATTLE_KEYS
        } else {
            battleMaskQuarantine
        }
        val mask = buttons.input.mask and suppress.inv()
        val turboMask = buttons.input.turboMask and suppress.inv()
        val cx = cameraX
        val cy = cameraY
        if (mask == lastSnapMask && turboMask == lastSnapTurbo && cx == lastSnapCameraX && cy == lastSnapCameraY) return
        lastSnapMask = mask
        lastSnapTurbo = turboMask
        lastSnapCameraX = cx
        lastSnapCameraY = cy
        published.value = Snapshot(mask = mask, turboMask = turboMask, cameraX = cx, cameraY = cy)
    }

    fun controllerKeys(): Int = controllerKeys(hardware())
    private fun controllerKeys(h: Hardware): Int = h.controllers.fold(h.axes) { bits, code ->
        bits or (buttons.input.buttonFor(code) ?: 0)
    }

    /** UI and hardware ownership are polled at display pace, including slow-motion refreshes with no game frame. */
    fun poll() {
        val h = hardware()
        // A rebound menu key may also mean A/START. The shortcut closes the menu before that key can select a tile.
        val menuShortcutCaptured = quickMenuCaptured || overlayMenuCaptured
        val menuBlocked = !menuShortcutCaptured || capture.active || touchGate.blockedExcept(ManualInputGate.Owner.COMPANION)
        if (menuShortcutCaptured) menuShortcut.poll((if (keyboardCaptured) h.controllers else h.keys) + touchButtonKeys, menuBlocked)
        if (companionCaptured && !capture.active && !touchGate.blockedExcept(ManualInputGate.Owner.COMPANION)) {
            val aiming = quickMenuCaptured && onCompanionAim(h.stickX, h.stickY)
            val keys = if ((quickMenuCaptured || overlayMenuCaptured) && !keyboardCaptured) h.keys else h.controllers
            val directions = if (aiming) h.dpad else h.axes
            onCompanionButtons(keys.fold(directions) { bits, code -> bits or (buttons.input.buttonFor(code) ?: 0) })
        }
        val beforeButtons = touchButtonKeys
        val beforeTouch = touchKeys
        val beforeTurbo = touchTurbo
        val allowed = touchGate.filter(touchKeys or touchTurbo)
        buttons.input.setTouchBits(touchKeys and allowed, touchTurbo and allowed)
        val look = lookGate.filter(h.lookHeld)
        cameraX = if (look != 0) h.lookX else 0f
        cameraY = if (look != 0) h.lookY else 0f
        val axes = axesGate.filter(h.axes, h.neutral)
        val battleMenuBefore = dsBattleMenuCaptured && !companionCaptured && !capture.active && !touchGate.blocked
        buttons.input.setAxes(if (battleMenuBefore) 0 else axes)
        if ((!battleMenuBefore && axes != 0) || allowed != 0) buttons.letThrough()
        // Resolve hotkeys/shortcuts first over the full held key set so chords using D-pad or A/B still fire.
        fun held(): Set<Int> {
            val base = if (keyboardCaptured && !capture.active) h.controllers else h.keys
            val touchBtns = touchButtonKeys
            if (touchBtns.isEmpty()) return base
            heldScratch.clear()
            heldScratch.addAll(base)
            heldScratch.addAll(touchBtns)
            return heldScratch
        }
        buttons.poll(held(), touchGate.blocked)
        // A state/hotkey callback can release the initiating on-screen key during this same poll.
        if (touchButtonKeys != beforeButtons) buttons.poll(held(), touchGate.blocked)
        // State operations can release touch from a hotkey callback during this poll.
        if (touchKeys != beforeTouch || touchTurbo != beforeTurbo) {
            val after = touchGate.filter(touchKeys or touchTurbo)
            buttons.input.setTouchBits(touchKeys and after, touchTurbo and after)
        }
        val battleMenuActive = dsBattleMenuCaptured && !companionCaptured && !capture.active && !touchGate.blocked
        if (battleMenuActive) {
            buttons.input.setAxes(0)
            // Only keys/axes unclaimed by hotkeys reach the DS battle strip; snapshot masking keeps them from the core.
            val battleBits = (buttons.input.hardwareMask or axes) and DS_BATTLE_KEYS
            onDsBattleButtons(battleBits)
        } else {
            if (battleMenuBefore) buttons.input.setAxes(axesGate.filter(h.axes, h.neutral))
            battleMaskQuarantine = battleMaskQuarantine and (buttons.input.hardwareMask or h.axes)
        }
        publishSnapshot()
    }

    /** The emulator thread consumes the latest manual snapshot; turbo advances at game-frame pace. */
    fun keys(): Int {
        val snap = published.value
        val turbo = if ((frame.getAndIncrement() / 2) % 2 == 0L) snap.turboMask else 0
        return snap.mask or turbo or buttons.input.tapMask() or pressBits.value
    }

    /** Library settings need capture polling without starting the emulator. */
    fun pollCapture() = buttons.poll(hardware().keys, blocked = true)

    private class Hardware(
        val controllers: Set<Int>,
        val keys: Set<Int>,
        var axes: Int = 0,
        var dpad: Int = 0,
        var stickX: Float = 0f,
        var stickY: Float = 0f,
        var neutral: Boolean = true,
        var lookX: Float = 0f,
        var lookY: Float = 0f,
    ) {
        val lookHeld get() = if (kotlin.math.abs(lookX) >= .2f || kotlin.math.abs(lookY) >= .2f) 1 else 0
    }

    private fun hardware(): Hardware {
        val pads = pads()
        controllerScratch.clear()
        for (pad in pads) pad.collectCanonicalKeys(controllerScratch)
        combinedScratch.clear()
        combinedScratch.addAll(controllerScratch)
        // The keyboard is polled like the pads (as before): GCKeyboardInput's keyChangedHandler is one slot that
        // every GameInput (game, library settings, link play) would share, and a key-up missed there sticks.
        GCKeyboard.coalescedKeyboard()?.keyboardInput?.let { keyboard ->
            for ((native, canonical) in KEYBOARD) {
                if (keyboard.buttonForKeyCode(native)?.pressed == true) combinedScratch.add(canonical)
            }
        }
        var axes = 0; var dpad = 0; var x = 0f; var y = 0f; var neutral = true
        var lookX = 0f; var lookY = 0f
        val watchMenuAxes = quickMenuCaptured || axesGate.awaitingNeutral
        for (pad in pads) {
            val rx = pad.rightThumbstick.xAxis.value; val ry = -pad.rightThumbstick.yAxis.value
            if (rx * rx + ry * ry > lookX * lookX + lookY * lookY) { lookX = rx; lookY = ry }
            val sx = pad.leftThumbstick.xAxis.value; val sy = -pad.leftThumbstick.yAxis.value
            val dx = pad.dpad.xAxis.value; val dy = -pad.dpad.yAxis.value
            axes = axes or GbaInput.axisBits(sx, sy, dx, dy)
            if (watchMenuAxes) {
                val hat = GbaInput.axisBits(0f, 0f, dx, dy)
                dpad = dpad or hat
                if (sx * sx + sy * sy > x * x + y * y) { x = sx; y = sy }
                neutral = neutral && sx * sx + sy * sy < .25f && hat == 0
            }
        }
        hwScratch.axes = axes
        hwScratch.dpad = dpad
        hwScratch.stickX = x
        hwScratch.stickY = y
        hwScratch.neutral = neutral
        hwScratch.lookX = lookX
        hwScratch.lookY = lookY
        return hwScratch
    }

    private companion object {
        const val DS_BATTLE_KEYS =
            com.pokedaisy.app.companion.data.CoreKey.UP or com.pokedaisy.app.companion.data.CoreKey.DOWN or
            com.pokedaisy.app.companion.data.CoreKey.LEFT or com.pokedaisy.app.companion.data.CoreKey.RIGHT or
            com.pokedaisy.app.companion.data.CoreKey.A or com.pokedaisy.app.companion.data.CoreKey.B
        val KEYBOARD = listOf(
            GCKeyCodeUpArrow to "DPAD_UP", GCKeyCodeDownArrow to "DPAD_DOWN",
            GCKeyCodeLeftArrow to "DPAD_LEFT", GCKeyCodeRightArrow to "DPAD_RIGHT",
            GCKeyCodeReturnOrEnter to "ENTER", GCKeyCodeDeleteOrBackspace to "DEL", GCKeyCodeEscape to "ESCAPE",
            GCKeyCodeSpacebar to "SPACE", GCKeyCodeTab to "TAB", GCKeyCodeHyphen to "MINUS",
            GCKeyCodeEqualSign to "EQUALS", GCKeyCodeOpenBracket to "LEFT_BRACKET", GCKeyCodeCloseBracket to "RIGHT_BRACKET",
            GCKeyCodeBackslash to "BACKSLASH", GCKeyCodeSemicolon to "SEMICOLON", GCKeyCodeQuote to "APOSTROPHE",
            GCKeyCodeComma to "COMMA", GCKeyCodePeriod to "PERIOD", GCKeyCodeSlash to "SLASH", GCKeyCodeGraveAccentAndTilde to "GRAVE",
            GCKeyCodeLeftShift to "SHIFT_LEFT", GCKeyCodeRightShift to "SHIFT_RIGHT",
            GCKeyCodeLeftControl to "CTRL_LEFT", GCKeyCodeRightControl to "CTRL_RIGHT",
            GCKeyCodeLeftAlt to "ALT_LEFT", GCKeyCodeRightAlt to "ALT_RIGHT",
            GCKeyCodeLeftGUI to "META_LEFT", GCKeyCodeRightGUI to "META_RIGHT",
        ).map { (code, name) -> code to KeyCodes.code(name)!! } +
            ('A'..'Z').mapIndexed { index, key -> (GCKeyCodeKeyA + index) to KeyCodes.code(key.toString())!! } +
            (1..12).map { n -> (GCKeyCodeF1 + n - 1) to KeyCodes.code("F$n")!! } +
            (1..9).map { n -> (GCKeyCodeOne + n - 1) to KeyCodes.code(n.toString())!! } +
            listOf(GCKeyCodeZero to KeyCodes.code("0")!!)
    }
}

internal fun GCExtendedGamepad.collectCanonicalKeys(out: MutableSet<Int>) {
    if (buttonA.pressed) out.add(KeyCodes.BUTTON_A)
    if (buttonB.pressed) out.add(KeyCodes.BUTTON_B)
    if (buttonX.pressed) out.add(KeyCodes.BUTTON_X)
    if (buttonY.pressed) out.add(KeyCodes.BUTTON_Y)
    if (buttonMenu.pressed) out.add(KeyCodes.BUTTON_START)
    if (buttonOptions?.pressed == true) out.add(KeyCodes.BUTTON_SELECT)
    if (leftShoulder.pressed) out.add(KeyCodes.BUTTON_L1)
    if (rightShoulder.pressed) out.add(KeyCodes.BUTTON_R1)
    if (leftTrigger.pressed) out.add(KeyCodes.BUTTON_L2)
    if (rightTrigger.pressed) out.add(KeyCodes.BUTTON_R2)
    if (leftThumbstickButton?.pressed == true) out.add(KeyCodes.BUTTON_THUMBL)
    if (rightThumbstickButton?.pressed == true) out.add(KeyCodes.BUTTON_THUMBR)
}

internal fun GCExtendedGamepad.canonicalKeys(): Set<Int> = HashSet<Int>().also { collectCanonicalKeys(it) }

internal fun GCExtendedGamepad.canonicalAxes(): Int =
    GbaInput.axisBits(leftThumbstick.xAxis.value, -leftThumbstick.yAxis.value, dpad.xAxis.value, -dpad.yAxis.value)
