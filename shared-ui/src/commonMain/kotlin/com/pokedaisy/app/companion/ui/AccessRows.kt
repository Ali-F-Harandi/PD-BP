package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.FlaggedFeatures
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.ReduceMotion
import com.pokedaisy.app.companion.ReduceMotionMode
import com.pokedaisy.app.companion.TextShadows
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.ui.theme.HighContrast

/** LOOK > HIGH CONTRAST, on both screens ([HighContrast]). Null = its flag is off. */
fun highContrastRow(changed: () -> Unit): SettingRow? = if (!FlaggedFeatures.accessibility) null else SettingRow(
    tk("HIGH CONTRAST"), if (HighContrast.setting) tk("ON") else tk("OFF"),
    subtitle = "Black on white, or white on black in DARK MODE",
    labelBadge = NewFeatures.badge(NewFeatures.HIGH_CONTRAST),
) { HighContrast.set(!HighContrast.setting); changed() }

/** LOOK > TEXT SHADOWS, on both screens ([TextShadows]). Null = its flag is off. */
fun textShadowsRow(changed: () -> Unit): SettingRow? = if (!FlaggedFeatures.accessibility) null else SettingRow(
    tk("TEXT SHADOWS"), if (TextShadows.on) tk("ON") else tk("OFF"),
    // VIEW MODERN's and HIGH CONTRAST's own text has none to take away.
    subtitle = if (modernView || HighContrast.on) "This look has none: it's for GAME FONT's letters" else "Under the app's text and GAME FONT's letters",
    labelBadge = NewFeatures.badge(NewFeatures.TEXT_SHADOWS),
) { TextShadows.set(!TextShadows.on); changed() }

/** LOOK > REDUCE MOTION, on both screens ([ReduceMotion]): AUTO, ON, OFF in turn. Null = its flag is off. */
fun reduceMotionRow(changed: () -> Unit): SettingRow? = if (!FlaggedFeatures.accessibility) null else SettingRow(
    tk("REDUCE MOTION"), ReduceMotion.mode.label,
    subtitle = when {
        ReduceMotion.mode != ReduceMotionMode.AUTO -> "Nothing slides, bounces or drifts"
        ReduceMotion.on -> "On, like your device"
        else -> "Off, like your device"
    },
    labelBadge = NewFeatures.badge(NewFeatures.REDUCE_MOTION),
) { ReduceMotion.set(ReduceMotion.mode.next()); changed() }

/** Why an animation's own row does nothing now, or null while it does. */
fun motionHeldSubtitle(): String? = when {
    ReduceMotion.on -> "Off while REDUCE MOTION is on"
    com.pokedaisy.app.companion.LightCompanion.on -> "Off while LIGHT COMPANION is on"
    else -> null
}

const val ACCESS_PAGE = "ACCESSIBILITY"

/** ACCESSIBILITY's parts, each with rows that also stand in their own group: the page shows them a second time, so nobody has to
 * know where they live. (SETTINGS_PAGES' pages take their rows off the list instead.) */
val ACCESS_PARTS: List<Pair<String, List<String>>> = listOf(
    "SEEING" to listOf("FONT SIZE", "FONT TYPE", "HIGH CONTRAST", "DARK MODE", "GAME FONT", "TEXT COLORS", "TEXT SHADOWS", "MY LOOK"),
    "HEARING AND VOICE" to listOf("READ ALOUD", "VOICE", "GAME VOLUME"),
    "BUTTONS AND SPEED" to listOf("GAME BUTTONS", "HOTKEYS", "TOUCH CONTROLS", "AUTO-RUN", "GAME SPEED"),
    "MOTION" to listOf("REDUCE MOTION"),
)

/** The ACCESSIBILITY page out of a screen's whole list, [rows]: what that screen has of it. */
fun accessibilityRows(rows: List<SettingRow>): List<SettingRow> = ACCESS_PARTS.flatMap { (part, labels) ->
    val members = labels.mapNotNull { l -> rows.firstOrNull { !it.header && it.label == l } }
    if (members.isEmpty()) emptyList() else listOf(groupTitle(tk(part))) + members
}

/** LOOK's first row, on both screens: the page. Null = its flag is off. */
fun accessibilityRow(open: () -> Unit): SettingRow? = if (!FlaggedFeatures.accessibility) null else SettingRow(
    tk("ACCESSIBILITY"), null, subtitle = "Easier to see, hear and play, all in one place", opensPage = true,
    labelBadge = NewFeatures.badge(NewFeatures.ACCESSIBILITY), onClick = open,
)
