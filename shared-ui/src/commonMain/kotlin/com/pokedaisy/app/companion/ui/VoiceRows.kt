package com.pokedaisy.app.companion.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.ReadAloudMode
import com.pokedaisy.app.companion.VoiceRole
import com.pokedaisy.app.companion.VoiceSettings
import com.pokedaisy.app.companion.data.SpokenLanguage
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr

/** How a settings screen opens what a row asks for: a pick-list, or a slider in its pop-up. */
class RowAsks(
    val choose: (title: String, options: List<String>, current: String, icon: (String) -> (@Composable () -> Unit)?, onPick: (String) -> Unit) -> Unit,
    val slide: (title: String, slider: () -> Pair<String, SettingSlider>) -> Unit,
) {
    /** [icon]: a picture before an option's name. */
    fun pick(title: String, options: List<String>, current: String, icon: (String) -> (@Composable () -> Unit)? = { null }, onPick: (String) -> Unit) =
        choose(title, options, current, icon, onPick)
}

/** ON THE GAME's two rows, the same on both screens: READ ALOUD, and VOICE's page. [supported]: the running game can be read. */
fun readAloudRows(v: VoiceSettings, supported: Boolean, asks: RowAsks, openPage: () -> Unit, changed: () -> Unit): List<SettingRow> = listOf(
    SettingRow(
        tk("READ ALOUD"), if (supported) v.mode.label else tk("N/A"), enabled = supported,
        subtitle = if (supported) "A voice reads what people say" else "Unavailable in this game",
        labelBadge = NewFeatures.badge(NewFeatures.READ_ALOUD),
    ) {
        if (supported) asks.pick("READ ALOUD", ReadAloudMode.entries.map { it.label }, v.mode.label) { l ->
            v.mode = ReadAloudMode.entries.first { it.label == l }
            changed()
        }
    },
    SettingRow(tk("VOICE"), null, subtitle = "How fast, how loud and who it sounds like", opensPage = true, labelBadge = NewFeatures.badge(NewFeatures.READ_ALOUD)) {
        v.open()
        openPage()
    },
)

/** The VOICE page. */
fun voiceRows(v: VoiceSettings, asks: RowAsks, changed: () -> Unit): List<SettingRow> {
    val none = v.state == VoiceSettings.State.NONE
    val why = if (none) noVoiceText(v.language) else null
    fun slider(title: String, value: () -> Int, range: IntRange, set: (Int) -> Unit): SettingRow {
        val now = { SettingSlider(value(), range, STEP) { set(it); changed() } }
        return SettingRow(title, "${value()}%", slider = now()) { asks.slide(title) { "${value()}%" to now() } }
    }
    fun voice(role: VoiceRole): SettingRow {
        // Android names its voices by codes, so they go by number.
        val names = v.voices.mapIndexed { i, id -> tr("VOICE {0}", i + 1) to id }
        val now = names.firstOrNull { it.second == v.chosen(role) }?.first ?: tk("AUTO")
        return SettingRow(
            role.label, now, enabled = names.isNotEmpty(),
            subtitle = why ?: "Signs, items and anyone the game doesn't tell about".takeIf { role == VoiceRole.OTHER },
        ) {
            if (names.isNotEmpty()) asks.pick(role.label, listOf(tk("AUTO")) + names.map { it.first }, now) { l ->
                v.choose(role, names.firstOrNull { it.first == l }?.second)
                changed()
                v.tryIt(role)
            }
        }
    }
    return buildList {
        if (none) add(SettingRow(tk("GET A VOICE"), null, subtitle = noVoiceText(v.language)) { v.getVoice() })
        val quiet = v.volume == 0
        add(SettingRow(
            tk("TEST VOICE"), v.testing?.let { if (it == VoiceRole.ONE) tk("ON") else it.label }, enabled = !none && !quiet, alwaysSubtitle = true,
            subtitle = why ?: when {
                quiet -> "VOICE VOLUME is at 0%"
                v.testing != null -> "Tap again to stop"
                v.byCharacter -> "Hear each voice in turn: men, women, everything else"
                else -> "Hear how it sounds"
            },
        ) { if (!none && !quiet) v.test() })
        add(SettingRow(tk("READ BATTLES"), if (v.battles) tk("ON") else tk("OFF"), subtitle = "Battle messages too, as many as there's time for") {
            v.battles = !v.battles
            changed()
        })
        add(slider(tk("VOICE SPEED"), { v.speed }, VoiceSettings.SPEEDS) { v.speed = it })
        add(slider(tk("VOICE VOLUME"), { v.volume }, 0..100) { v.volume = it })
        add((v.pickedLanguage?.label ?: tk("AUTO")).let { now ->
            SettingRow(tk("VOICE LANGUAGE"), now, subtitle = "AUTO is the game's own. Pick one for a translated hack") {
                asks.pick("VOICE LANGUAGE", listOf(tk("AUTO")) + SpokenLanguage.entries.map { it.label }, now) { l ->
                    v.pickedLanguage = SpokenLanguage.entries.firstOrNull { it.label == l }
                    v.open()
                    changed()
                }
            }
        })
        add(SettingRow(tk("VOICES"), if (v.byCharacter) tk("BY CHARACTER") else tk("ONE VOICE"), subtitle = "Men and women sound different where the game tells who's talking") {
            v.byCharacter = !v.byCharacter
            changed()
        })
        VoiceRole.used(v.byCharacter).forEach { add(voice(it)) }
        if (!none) add(SettingRow(tk("MORE VOICES"), null, subtitle = "Opens this device's own voice settings") { v.getVoice() })
    }
}

/** On the VOICE page: TEST VOICE goes quiet when the page is left. */
@Composable
fun QuietOnLeave(v: VoiceSettings) = DisposableEffect(v) { onDispose { if (v.testing != null) v.test() } }

/** Which voice is missing, by its language where it isn't the usual one. */
private fun noVoiceText(l: SpokenLanguage): String =
    if (l == SpokenLanguage.ENGLISH) "This device has no voice yet" else tr("This device has no voice for {0} yet", l.label)

private const val STEP = 5
