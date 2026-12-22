package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.CoreKey
import com.pokedaisy.app.companion.data.fixed
import androidx.compose.ui.geometry.Rect
import com.pokedaisy.app.companion.i18n.tk

// SETTINGS > TOUCH CONTROLS' choices (the controls themselves are companion.ui.TouchControls, their geometry
// companion.ui.TouchLayout): here, beside the other settings types, so Prefs and CompanionSettings can hold them.

/** When the on-screen controls show. Stored as its ordinal ([com.pokedaisy.app.Prefs.touchControlsMode]: 0 / 1 / 2). */
enum class TouchShow(val label: String) {
    /** Unless a controller is connected (or a real button was pressed this game). */
    AUTO(tk("AUTO")),
    ALWAYS(tk("ALWAYS")),
    NEVER(tk("NEVER")),
}

/** A ready-made arrangement. The player's own (EDIT LAYOUT) is a [TouchLayout] on top of one, per orientation. */
enum class TouchPreset(val label: String) {
    /** D-pad bottom left, A / B bottom right, START / SELECT bottom middle, L / R in the top corners. */
    CLASSIC(tk("CLASSIC")),

    /** Everything in the black margins beside the game, nothing over the picture; [CLASSIC] where the margins are
     * too narrow (an upright phone, a 4:3 screen). The default. */
    SIDES(tk("SIDES")),

    /** [CLASSIC], smaller and pulled into the corners, START / SELECT beside the D-pad and A / B. */
    COMPACT(tk("COMPACT")),

    /** [SIDES] (or [CLASSIC] where it falls back) the other way round: A / B on the left, the D-pad on the right, for
     * left-handed players. L / R stay on their own sides. */
    MIRRORED(tk("MIRRORED")),

    /** Held sideways, [CLASSIC] with the D-pad and A / B raised to where thumbs rest, L / R right above them instead
     * of in the top corners. Upright, [CLASSIC]. */
    RAISED(tk("RAISED")),
}

/** How the buttons are drawn (LOOK). */
enum class TouchLook(val label: String) {
    /** See-through, a light edge to find them by: the HUD's GLASS. The default. */
    GLASS(tk("GLASS")),
    /** Filled in [TouchColors]' colour, nothing of the game showing through a button (OPACITY still applies). */
    SOLID(tk("SOLID")),
    /** Just the outlines and words; a press fills the button. */
    OUTLINE(tk("OUTLINE")),
    /** A handheld's buttons: raised, a shade under each, sinking when pressed, A / B in their colours. */
    CONSOLE(tk("CONSOLE")),
    /** Smooth round buttons and a plain font, see-through like GLASS: nothing pixelated. */
    MODERN(tk("MODERN")),
}

/**
 * The buttons' colours (COLORS), as ARGB: the body, its edge, the words and their shadow, and optionally A / B / X / Y
 * in colours of their own. [fill]'s alpha is GLASS's see-through; the other looks take the colour solid.
 */
enum class TouchColors(
    val label: String,
    val fill: Long, val edge: Long, val ink: Long, val shadow: Long,
    val a: Long? = null, val b: Long? = null, val x: Long? = null, val y: Long? = null,
) {
    DARK(tk("DARK"), 0xB8121620, 0xB0FFFFFF, 0xFFF4F6FA, 0xFF0C0F15),
    LIGHT(tk("LIGHT"), 0xD0F2F3F7, 0xE0343846, 0xFF1E2130, 0xFFC4C8D2),
    INDIGO(tk("INDIGO"), 0xD8463C8E, 0xFFB4AAF0, 0xFFFFFFFF, 0xFF1E1840),
    GLACIER(tk("GLACIER"), 0xA06AA6D6, 0xFFE2F4FF, 0xFFFFFFFF, 0xFF1F4466),
    SPICE(tk("SPICE"), 0xD8D9682A, 0xFFFFD2B0, 0xFFFFFFFF, 0xFF5A2408),
    KIWI(tk("KIWI"), 0xD860A034, 0xFFDDF5C0, 0xFFFFFFFF, 0xFF24400E),
    FUCHSIA(tk("FUCHSIA"), 0xD8C23A86, 0xFFFFC8E6, 0xFFFFFFFF, 0xFF4C0F32),
    /** A grey body, A and B in deep berry, like the first handhelds. */
    RETRO(tk("RETRO"), 0xE0C8C6BE, 0xE04A4A52, 0xFF2A2A30, 0xFFE8E6DE, a = 0xFF8E1F4E, b = 0xFF8E1F4E),
    /** A dark body, A red, B yellow, X blue, Y green. */
    PRIMARY(tk("PRIMARY"), 0xC0202028, 0xB0FFFFFF, 0xFFFFFFFF, 0xFF0C0F15, a = 0xFFD03A30, b = 0xFFE8B820, x = 0xFF3060C8, y = 0xFF2E9A48),
    /** An old console's light grey, every face button its own colour: A red, B blue, X green, Y yellow. */
    OLD_SCHOOL(tk("OLD SCHOOL"), 0xE0CFCDC6, 0xE0585860, 0xFF2A2A30, 0xFFF0EEE8, a = 0xFFD8342C, b = 0xFF2F5FC4, x = 0xFF2E9A48, y = 0xFFE8B820);

    /** [button]'s own colour, or null for the body's. */
    fun accent(button: TouchButton): Long? = when (button) {
        TouchButton.A, TouchButton.TURBO_A -> a
        TouchButton.B, TouchButton.TURBO_B -> b
        TouchButton.X -> x
        TouchButton.Y -> y
        else -> null
    }
}

/** Where the controls sit in their room with the phone upright (the gap beside the companion, or over the game). */
enum class TouchPosition(val label: String) {
    TOP(tk("TOP")),
    MIDDLE(tk("MIDDLE")),
    BOTTOM(tk("BOTTOM")),
}

/** One thing on the touch controls. [gba] = the GBA buttons it holds while touched (0 for the extras). */
enum class TouchButton(val label: String, val gba: Int, val extra: Boolean = false) {
    DPAD(tk("D-PAD"), 0),
    A("A", 1), B("B", 2),
    L("L", 512), R("R", 256),
    START(tk("START"), 8), SELECT(tk("SELECT"), 4),
    /** The DS's own X and Y in a DS game; elsewhere the device's X / Y keys ([TouchControlsStyle.xyButtons]): whatever
     * GAME BUTTONS and HOTKEYS put on them (START 2, SELECT 2, TO COMPANION, a hotkey). */
    X("X", CoreKey.X), Y("Y", CoreKey.Y),
    /** A tap turns FF on / off, held = fast while held. */
    FF(tk("FF"), 0, extra = true),
    /** Opens the QUICK MENU (a phone has no L3). */
    QUICK_MENU(tk("QUICK MENU"), 0, extra = true),
    /** A and B pressed and let go 2 frames on / 2 off while held, like GAME BUTTONS' turbo. */
    TURBO_A(tk("TURBO A"), 1, extra = true),
    TURBO_B(tk("TURBO B"), 2, extra = true),
    SAVE_STATE(tk("SAVE STATE"), 0, extra = true),
    LOAD_STATE(tk("LOAD STATE"), 0, extra = true),
    /** EXPAND's next zoom step (the ZOOM hotkey): a phone has no R3. Drawn only while EXPAND is on. */
    ZOOM(tk("ZOOM"), 0, extra = true),
    /** REWIND while held (REWIND HOLD), in a GBA / Game Boy game (with REWIND off, a press says where to turn it on). */
    REWIND(tk("REWIND"), 0, extra = true),
    /** A 3DS game's circle pad: dragged any way, as far as its rim ([TouchControlsStyle.n3dsPad] puts it in the D-pad's
     * place, or over the D-pad). Last, so the others keep their bits. */
    STICK(tk("STICK"), 0);

    /** The short word drawn on the button. */
    val face: String get() = when (this) {
        DPAD, STICK -> ""
        QUICK_MENU -> tk("MENU")
        // Two lines in a round button: "TURBO" over the letter.
        TURBO_A -> tk("TURBO") + "\nA"
        TURBO_B -> tk("TURBO") + "\nB"
        SAVE_STATE -> tk("SAVE")
        LOAD_STATE -> tk("LOAD")
        REWIND -> tk("REWIND|button")
        else -> label
    }

    companion object {
        val extras get() = entries.filter { it.extra }
    }
}

/** 3DS GAMES: what the left thumb gets in a 3DS game. The circle pad walks in every one of them (Sun / Moon walk with
 * nothing else) and moves every menu's cursor; the D-pad walks X / Y and Omega Ruby / Alpha Sapphire a square at a time. */
enum class N3dsPad(val label: String) {
    /** The circle pad in the D-pad's place. The default. */
    STICK(tk("STICK")),
    /** The D-pad, as in the other games. */
    DPAD(tk("D-PAD")),
    /** The circle pad over the D-pad, as on the console. */
    BOTH(tk("BOTH")),
}

/** SIZE: every control's scale (the player's own per-control size multiplies it). */
enum class TouchSize(val label: String, val scale: Float) {
    SMALL(tk("SMALL"), 0.8f),
    NORMAL(tk("NORMAL"), 1f),
    LARGE(tk("LARGE"), 1.2f),
    HUGE(tk("X-LARGE"), 1.4f),
}

/**
 * Where one control sits in a layout the player moved: its centre as a distance from an edge of the controls' area
 * (or its middle), in dp, so a thumb finds it in the same place on another phone or with the status bar on;
 * [scale] = its own size on top of SIZE; [hidden] = taken off in EDIT LAYOUT.
 */
data class TouchPlace(
    val ax: Anchor, val dx: Float,
    val ay: Anchor, val dy: Float,
    val scale: Float = 1f,
    val hidden: Boolean = false,
) {
    /** START = left / top edge, CENTER = the middle, END = right / bottom edge; the distance runs inwards from it. */
    enum class Anchor { START, CENTER, END }
}

/** The player's own layout for one orientation: the controls they moved, resized or hid (the rest follow the preset). */
data class TouchLayout(
    val places: Map<TouchButton, TouchPlace> = emptyMap(),
    /** A DS game's own A, B, X and Y ([DS_OWN]): the DS preset puts them in a diamond of its own, so a GBA game's moved
     * B dropped among them out of place, and fixing it there moved it in the GBA games too (Discord, 2026-12-04). */
    val ds: Map<TouchButton, TouchPlace> = emptyMap(),
) {
    val isEmpty get() = places.isEmpty() && ds.isEmpty()

    /** The places a game uses: a DS game's A, B, X and Y from [ds], the preset's until moved in a DS game. With none of
     * its own, a DS game takes the other games' A, B, X and Y when all four are placed and shown there: a whole layout,
     * like one made in SETTINGS' EDIT LAYOUT (which edits the GBA games'), never lands among the diamond out of place,
     * and the DS games went back to the preset (Discord, 1.7.1-beta.3: "A, B, X and Y keep resetting when I launch the
     * game"). A part of one (B alone moved) still leaves the DS game the preset's diamond. */
    fun forGame(dsGame: Boolean): Map<TouchButton, TouchPlace> {
        if (!dsGame) return places
        val own = if (ds.isEmpty() && DS_OWN.all { places[it]?.hidden == false }) places.filterKeys { it in DS_OWN } else ds
        return places.filterKeys { it !in DS_OWN } + own
    }

    /** [game] ([forGame]'s, edited) put back: in a DS game its A, B, X and Y go to [ds], the rest are shared. */
    fun withGame(dsGame: Boolean, game: Map<TouchButton, TouchPlace>): TouchLayout =
        if (!dsGame) copy(places = game)
        else TouchLayout(places.filterKeys { it in DS_OWN } + game.filterKeys { it !in DS_OWN }, game.filterKeys { it in DS_OWN })

    /** Stored as `NAME:ax,dx,ay,dy,scale,hidden;...`, a DS game's own as `DS_NAME:...` ([com.pokedaisy.app.Prefs.touchLayoutFor]). */
    fun encode(): String = (places.entries.map { it.key.name to it.value } + ds.entries.map { DS_PREFIX + it.key.name to it.value })
        .joinToString(";") { (name, p) ->
            "$name:${p.ax.ordinal},${p.dx.toDouble().fixed(1)},${p.ay.ordinal},${p.dy.toDouble().fixed(1)}," +
                "${p.scale.toDouble().fixed(2)},${if (p.hidden) 1 else 0}"
        }

    companion object {
        fun decode(s: String?): TouchLayout {
            if (s.isNullOrBlank()) return TouchLayout()
            val anchors = TouchPlace.Anchor.entries
            val read = s.split(';').mapNotNull { part ->
                val (key, v) = part.split(':', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
                val dsOwn = key.startsWith(DS_PREFIX)
                val name = key.removePrefix(DS_PREFIX)
                val b = TouchButton.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
                if (dsOwn && b !in DS_OWN) return@mapNotNull null
                val f = v.split(',')
                if (f.size < 6) return@mapNotNull null
                runCatching {
                    Triple(dsOwn, b, TouchPlace(
                        anchors[f[0].toInt()], f[1].toFloat(), anchors[f[2].toInt()], f[3].toFloat(),
                        f[4].toFloat().coerceIn(MIN_SCALE, MAX_SCALE), f[5] == "1",
                    ))
                }.getOrNull()
            }
            return TouchLayout(
                read.filter { !it.first }.associate { it.second to it.third },
                read.filter { it.first }.associate { it.second to it.third },
            )
        }

        /** The buttons a DS game places on its own ([ds]). */
        val DS_OWN = setOf(TouchButton.A, TouchButton.B, TouchButton.X, TouchButton.Y)
        private const val DS_PREFIX = "DS_"

        /** A control's own size in EDIT LAYOUT: from half to twice SIZE's. */
        const val MIN_SCALE = 0.5f
        const val MAX_SCALE = 2f
    }
}

/** The player's choices for the touch controls (SETTINGS > TOUCH CONTROLS). */
data class TouchControlsStyle(
    val show: TouchShow = TouchShow.AUTO,
    val preset: TouchPreset = TouchPreset.SIDES,
    val size: TouchSize = TouchSize.NORMAL,
    /** How the buttons are drawn, and in which colours. */
    val look: TouchLook = TouchLook.GLASS,
    val colors: TouchColors = TouchColors.DARK,
    /** SKIN: the imported Delta skin used for GBA games and for Game Boy games (its folder, [InstalledSkin.id]), or
     * null for the drawn buttons. */
    val skinGba: String? = null,
    val skinGb: String? = null,
    /** How solid the controls are: 25 / 50 / 75 / 100 %. */
    val opacity: Int = 50,
    /** The extras switched on ([TouchButton.extra]): [DEFAULT_EXTRAS] to start with. */
    val extras: Set<TouchButton> = DEFAULT_EXTRAS,
    /** X and Y in a GBA / Game Boy game too (the device's X / Y keys, [TouchButton.X]); a DS game always has its own. */
    val xyButtons: Boolean = true,
    /** Upright, where the preset's buttons sit in their room (a CUSTOM layout keeps its own places). */
    val position: TouchPosition = TouchPosition.MIDDLE,
    /** Off = the D-pad presses one direction at a time (no diagonals). */
    val eightWay: Boolean = true,
    /** 3DS GAMES: the circle pad, the D-pad or both on the left. */
    val n3dsPad: N3dsPad = N3dsPad.STICK,
    /** The controls fade to a trace after a few seconds without a touch, and come back on the next one. */
    val fadeIdle: Boolean = false,
    /** VIBRATION: a buzz on each press (off to start with), at [vibrationStrength]. */
    val vibrate: Boolean = false,
    /** STRENGTH, kept while VIBRATION is off: 1 LIGHT, 2 MEDIUM, 3 STRONG. */
    val vibrationStrength: Int = 2,
    /** LAYOUT is CUSTOM: EDIT LAYOUT's work below is used (else it's kept for later, and [preset] alone counts). */
    val useCustom: Boolean = false,
    /** EDIT LAYOUT's work for a phone upright and held sideways (the controls not in it follow [preset]): the layout in
     * use, [customs]' [customIndex] (kept in step with it). */
    val portrait: TouchLayout = TouchLayout(),
    val landscape: TouchLayout = TouchLayout(),
    /** Every layout the player made (the user's call, 2026-11-23: several, and none lost to a preset), by name. */
    val customs: List<TouchCustom> = emptyList(),
    val customIndex: Int = 0,
) {
    /** The layout in use when LAYOUT is one of the player's, or null on a preset. */
    val currentCustom: TouchCustom? get() = if (useCustom) customs.getOrNull(customIndex) else null

    /** LAYOUT: the player's layout [i] in use. */
    fun pickCustom(i: Int): TouchControlsStyle {
        val c = customs.getOrNull(i) ?: return this
        // Its own preset back: its buttons keep that preset's sizes (a player's report: made on one preset, picked again
        // after another, its buttons came out the other's size, on top of each other).
        return copy(useCustom = true, customIndex = i, portrait = c.portrait, landscape = c.landscape, preset = c.preset ?: preset)
    }

    /** A new layout of the player's ("MY LAYOUT 2"), empty (the preset's places until EDIT LAYOUT moves them), in use. */
    fun newCustom(): TouchControlsStyle {
        val list = customs.ifEmpty { if (portrait.isEmpty && landscape.isEmpty) emptyList() else listOf(TouchCustom(customName(emptyList()), portrait, landscape, preset)) }
        val added = list + TouchCustom(customName(list), TouchLayout(), TouchLayout(), preset)
        return copy(customs = added).pickCustom(added.size - 1)
    }

    /** DELETE LAYOUT: the layout in use goes; the preset comes back. */
    fun deleteCustom(): TouchControlsStyle {
        if (!useCustom) return this
        val rest = customs.filterIndexed { i, _ -> i != customIndex }
        return copy(customs = rest, customIndex = 0, useCustom = false, portrait = TouchLayout(), landscape = TouchLayout())
    }

    /** The buzz a press gets: 0 none, else [vibrationStrength] (com.pokedaisy.app.TouchHaptics). */
    val vibration: Int get() = if (vibrate) vibrationStrength.coerceIn(1, 3) else 0

    /** SKIN's pick for a game of [system] (DS: none yet). */
    fun skinFor(system: SkinSystem): String? = when (system) {
        SkinSystem.GBA -> skinGba
        SkinSystem.GB -> skinGb
        SkinSystem.DS -> null
    }
    fun withSkin(system: SkinSystem, id: String?) = when (system) {
        SkinSystem.GBA -> copy(skinGba = id)
        SkinSystem.GB -> copy(skinGb = id)
        SkinSystem.DS -> this
    }
    /** Removing one imported file leaves the other system and the drawn layout untouched. */
    fun withoutSkin(id: String) = copy(skinGba = skinGba.takeIf { it != id }, skinGb = skinGb.takeIf { it != id })


    /** The moved controls in use for this orientation: none while LAYOUT is a preset. */
    fun layoutFor(portrait: Boolean) = if (!useCustom) TouchLayout() else if (portrait) this.portrait else landscape
    /** EDIT LAYOUT's DONE: [layout] for this orientation of the layout in use (a new one of the player's when LAYOUT was
     * a preset: a preset is never written over, nor is another layout). */
    fun withLayout(portrait: Boolean, layout: TouchLayout): TouchControlsStyle {
        val base = if (useCustom && customs.isNotEmpty()) this else if (useCustom) copy(customs = listOf(TouchCustom(customName(emptyList()), this.portrait, landscape, preset)), customIndex = 0) else newCustom()
        val edited = if (portrait) base.copy(portrait = layout) else base.copy(landscape = layout)
        val i = edited.customIndex
        return edited.copy(useCustom = true, customs = edited.customs.mapIndexed { j, c ->
            if (j == i) c.copy(portrait = edited.portrait, landscape = edited.landscape, preset = c.preset ?: edited.preset) else c
        })
    }
    /** Whether EDIT LAYOUT has saved anything (a layout of the player's can be picked). */
    val hasCustom get() = customs.isNotEmpty() || !portrait.isEmpty || !landscape.isEmpty

    /** What a control-by-control layout is built from: the GBA buttons and the extras switched on. */
    /** The buttons on screen for a game: [unavailable] are extras switched on that do nothing in it now (ZOOM without
     * EXPAND, REWIND with REWIND off), left off rather than drawn dead. */
    fun shown(gameBoy: Boolean, ds: Boolean = false, unavailable: Set<TouchButton> = emptySet(), n3ds: Boolean = false): List<TouchButton> = TouchButton.entries.filter { b ->
        when {
            b.extra -> b in extras && b !in unavailable
            b == TouchButton.STICK -> n3ds && n3dsPad != N3dsPad.DPAD
            b == TouchButton.DPAD -> !n3ds || n3dsPad != N3dsPad.STICK
            gameBoy && (b == TouchButton.L || b == TouchButton.R) -> false
            !ds && !xyButtons && (b == TouchButton.X || b == TouchButton.Y) -> false
            else -> true
        }
    }

    companion object {
        val OPACITIES = listOf(25, 50, 75, 100)
        /** FF and the QUICK MENU to start with (a phone has no other way to open it), ZOOM and REWIND (no R3, no hotkey). */
        val DEFAULT_EXTRAS = setOf(TouchButton.FF, TouchButton.QUICK_MENU, TouchButton.ZOOM, TouchButton.REWIND)
    }

    /** Draw only controls a host can act on, preserving the stored choices for future capabilities. */
    fun forButtons(available: Set<TouchButton>) = copy(
        extras = extras.intersect(available), xyButtons = xyButtons && TouchButton.X in available && TouchButton.Y in available,
    )
}

/** The docked companion's first width, as a fraction of the window (Prefs.sidePanelWidth's default; the iPad's). */
const val SIDE_PANEL_DEFAULT_WIDTH = 0.5f

/**
 * The game screen as the touch controls see it, in px: its size, the game's picture, the companion (a phone held
 * upright) and the area the controls lie in. The game's activity measures the real one; SETTINGS (no game open)
 * builds one with companion.ui.simulateTouchStage the way the game's screen would be laid out.
 */
data class TouchStage(
    val w: Float, val h: Float, val dp: Float,
    val portrait: Boolean,
    val game: Rect,
    val area: Rect,
    val companion: Rect? = null,
    val gameAspect: Float = 1.5f,
    val gameBoy: Boolean = false,
    /** A DS game: X and Y join A and B. */
    val ds: Boolean = false,
    /** A 3DS game: the circle pad too ([TouchControlsStyle.n3dsPad]). */
    val n3ds: Boolean = false,
    /** TABLETOP CONTROLS > BOTTOM SIDES: the room (px) the buttons keep to on each side of the companion; 0 = not there. */
    val sideMargin: Float = 0f,
)

/** One of the player's touch layouts (TOUCH CONTROLS > LAYOUT): its name and its places upright and sideways. [preset]:
 * the preset it was made on, whose sizes its buttons keep (null: saved before it was kept, the preset picked now). */
data class TouchCustom(val name: String, val portrait: TouchLayout, val landscape: TouchLayout, val preset: TouchPreset? = null)

/** A new layout's name: "MY LAYOUT" and the first number free among [taken]'s. */
fun customName(taken: List<TouchCustom>): String = customLayoutName(taken.map { it.name })

fun customLayoutName(taken: List<String>): String =
    generateSequence(1) { it + 1 }.map { "MY LAYOUT $it" }.first { it !in taken }
