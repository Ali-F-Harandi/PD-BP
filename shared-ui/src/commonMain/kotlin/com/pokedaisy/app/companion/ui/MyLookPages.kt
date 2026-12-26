package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.AppFonts
import com.pokedaisy.app.companion.ui.theme.CustomFont
import com.pokedaisy.app.companion.ui.theme.CustomLook
import com.pokedaisy.app.companion.ui.theme.FontChoice
import com.pokedaisy.app.companion.ui.theme.LookBackground
import com.pokedaisy.app.companion.ui.theme.LookImportError
import com.pokedaisy.app.companion.ui.theme.LookSlot
import com.pokedaisy.app.companion.ui.theme.SideBars
import com.pokedaisy.app.companion.ui.theme.ThemeDraft
import com.pokedaisy.app.companion.ui.theme.ThemeFiles
import com.pokedaisy.app.companion.ui.theme.hslColor
import com.pokedaisy.app.companion.ui.theme.hslOf
import com.pokedaisy.app.companion.ui.theme.hueOf
import com.pokedaisy.app.companion.ui.theme.pickTheme

/** Platform file pickers / exporters backing MY LOOK and EDIT THEME. */
interface MyLookHost {
    fun pickPicture(slot: LookSlot, themeId: Int?)
    fun pickTheme()
    fun pickFont(themeId: Int?)
    fun exportTheme(themeId: Int, suggestedName: String)
}

/** A pick-one popup opened from MY LOOK or EDIT THEME. */
class MyLookSelector(
    val title: String,
    val options: List<String>,
    val current: String,
    val font: (String) -> FontChoice? = { null },
    val icon: (String) -> (@Composable () -> Unit)? = { null },
    val onPick: (String) -> Unit,
)

/**
 * Shared Compose state for MY LOOK and EDIT THEME (popups, notices, remove confirmations, theme naming, revision),
 * used by both Android's SettingsActivity and iOS's IosLibraryHost.
 */
class MyLookState(private val onChanged: () -> Unit = {}) {
    /** Notice popup (title, message): what was added, or why not. */
    var notice by mutableStateOf<Pair<String, String>?>(null)
    /** REMOVE / DELETE confirm: (title, item label, action). */
    var removing by mutableStateOf<Triple<String, String, () -> Unit>?>(null)
    /** Pick-one popup opened by a MY LOOK / EDIT THEME row. */
    var selector by mutableStateOf<MyLookSelector?>(null)
    /** Theme currently being edited on EDIT THEME. */
    var editingTheme by mutableStateOf<Int?>(null)
    /** Theme whose name is being typed in LookNameDialog. */
    var themeNaming by mutableStateOf<Int?>(null)
    /** Bumped after every state change so rows recompose. */
    var revision by mutableIntStateOf(0)

    fun bump() {
        revision++
        onChanged()
    }

    fun reason(e: Throwable): String =
        if (e is LookImportError) tr(e.en, e.arg ?: "") else tr("That file couldn't be read.")

    fun onPicturePicked(slot: LookSlot, themeId: Int?, bytes: ByteArray, animated: Boolean) {
        runCatching {
            if (themeId != null) {
                ThemeFiles.setPicture(themeId, slot, bytes, animated)
            } else {
                CustomLook.setPicture(slot, bytes, animated)
                notice = tk("PICTURE SET") to when (slot) {
                    LookSlot.COMPANION -> tr("It's behind the companion now.")
                    LookSlot.APP -> tr("It's behind the app's pages now.")
                    LookSlot.LEFT_BAR, LookSlot.RIGHT_BAR -> tr("It's beside the game now, when the game doesn't fill the screen.")
                }
            }
        }.onFailure { notice = tk("NOT A PICTURE") to reason(it) }
        bump()
    }

    fun onThemeImported(files: Map<String, ByteArray>) {
        runCatching {
            val theme = ThemeFiles.import(files)
            pickTheme(theme)
            notice = tk("THEME ADDED") to tr("{0} is on. Pick it again any time under THEME.", theme.label)
        }.onFailure { notice = tk("NOT A THEME") to reason(it) }
        bump()
    }

    /** [forGame] = picked under GAME FONT: it goes there and the app keeps its own. */
    fun onFontImported(fileName: String, bytes: ByteArray, themeId: Int?, forGame: ((CustomFont) -> Unit)? = null) {
        runCatching {
            val font = CustomLook.addFont(fileName, bytes)
            if (forGame != null) {
                forGame(font)
                notice = tk("FONT ADDED") to tr("{0} is on in your games. Pick it again any time under GAME FONT.", font.label)
                return@runCatching
            }
            if (themeId != null) ThemeFiles.setFont(themeId, font)
            AppFonts.wear(font)
            notice = tk("FONT ADDED") to tr("{0} is on. Pick it again any time under FONT TYPE.", font.label)
        }.onFailure { notice = tk("NOT A FONT") to reason(it) }
        bump()
    }

    fun onThemeExported() {
        notice = tk("THEME SAVED") to tr("Share the file with others: ADD A THEME takes it, with its font and pictures.")
        bump()
    }

    fun onError(failTitle: String, error: Throwable) {
        notice = failTitle to reason(error)
        bump()
    }
}

/** SIDE BARS (MY LOOK and the GAME SCREEN group): DEFAULT, BLACK or the player's pictures. */
fun myLookSideBarsRow(state: MyLookState): SettingRow {
    val look = CustomLook
    val now = look.sideBars
    return SettingRow(
        tk("SIDE BARS"), tk(now.label), subtitle = "The black bars beside the game when it doesn't fill the screen", alwaysSubtitle = true,
        labelBadge = NewFeatures.badge(NewFeatures.SIDE_BARS),
    ) {
        state.selector = MyLookSelector(tk("SIDE BARS"), SideBars.entries.map { it.label }, now.label) { l ->
            SideBars.entries.firstOrNull { it.label == l }?.let(look::changeSideBars)
            state.bump()
        }
    }
}

/** MY LOOK's rows: the player's themes (made here or added), the backgrounds, the side bars and the fonts. */
fun myLookRows(
    state: MyLookState,
    host: MyLookHost,
    onOpenTheme: (Int) -> Unit,
): List<SettingRow> {
    val look = CustomLook
    fun backgroundRow(companion: Boolean): SettingRow {
        val now = if (companion) look.companionBackground else look.appBackground
        val slot = if (companion) LookSlot.COMPANION else LookSlot.APP
        val label = tk(slot.label)
        return SettingRow(
            label, tk(now.label),
            subtitle = if (companion) "Behind the companion's tabs, in a game too" else "Behind the library and settings",
        ) {
            val has = look.hasPicture(slot)
            val options = listOfNotNull(
                LookBackground.DEFAULT.label,
                LookBackground.PICTURE.label.takeIf { has },
                LookBackground.SAME_AS_APP.label.takeIf { companion && look.hasPicture(LookSlot.APP) },
                tk("CHOOSE A PICTURE"),
                tk("REMOVE PICTURE").takeIf { has },
            )
            state.selector = MyLookSelector(label, options, now.label) { l ->
                when (l) {
                    tk("CHOOSE A PICTURE") -> host.pickPicture(slot, null)
                    tk("REMOVE PICTURE") -> state.removing = Triple(tk("REMOVE PICTURE?"), tr(label), { look.removePicture(slot) })
                    else -> LookBackground.entries.firstOrNull { it.label == l }?.let { look.setBackground(companion, it) }
                }
                state.bump()
            }
        }
    }
    fun barRow(slot: LookSlot): SettingRow {
        val has = look.hasPicture(slot)
        val label = tk(slot.label)
        return SettingRow(label, if (has) tk(if (look.own[slot]?.animated == true) "MOVING PICTURE" else "PICTURE") else tk("NONE")) {
            state.selector = MyLookSelector(label, listOfNotNull(tk("CHOOSE A PICTURE"), tk("REMOVE PICTURE").takeIf { has }), "") { l ->
                when (l) {
                    tk("CHOOSE A PICTURE") -> host.pickPicture(slot, null)
                    tk("REMOVE PICTURE") -> state.removing = Triple(tk("REMOVE PICTURE?"), tr(label), { look.removePicture(slot) })
                }
                state.bump()
            }
        }
    }
    val worn = AppColors.chosen.id
    return listOfNotNull(
        groupTitle(tk("MY THEMES")),
        SettingRow(tk("CREATE A THEME"), null, subtitle = "Starts from the colors you wear now") {
            runCatching { ThemeFiles.create(AppColors.chosen) }
                .onSuccess { pickTheme(it); state.editingTheme = it.id; onOpenTheme(it.id) }
                .onFailure { state.notice = tk("NOT ADDED") to state.reason(it) }
            state.bump()
        },
    ) + look.themes.map { t ->
        SettingRow(
            t.label, if (t.id == worn) tk("WORN") else null, opensPage = true,
            labelIcon = themeSwatch(t.label),
            subtitle = if (ThemeFiles.hasFiles(t.id)) "With its own font or pictures" else null,
        ) { state.editingTheme = t.id; onOpenTheme(t.id) }
    } + listOfNotNull(
        SettingRow(tk("ADD A THEME"), null, subtitle = "A theme file (.zip or .json) someone shared") {
            host.pickTheme()
        },
        groupTitle(tk("BACKGROUNDS")),
        backgroundRow(false),
        backgroundRow(true),
        groupTitle(tk("SIDE BARS")),
        myLookSideBarsRow(state),
        barRow(LookSlot.LEFT_BAR),
        barRow(LookSlot.RIGHT_BAR),
        groupTitle(tk("FONTS")),
        SettingRow(tk("ADD A FONT"), null, subtitle = "A TTF or OTF font file") { host.pickFont(null) },
        SettingRow(tk("REMOVE A FONT"), null, subtitle = tr("{0} added", look.fonts.size)) {
            state.selector = MyLookSelector(tk("REMOVE A FONT"), look.fonts.map { it.label }, "", font = { fontOption(it) }) { l ->
                look.fonts.firstOrNull { it.label == l }?.let { f -> state.removing = Triple(tk("REMOVE FONT?"), f.label, { look.removeFont(f) }) }
            }
        }.takeIf { look.fonts.isNotEmpty() },
    )
}

/**
 * EDIT THEME: an added theme's name, its colour (HUE / SATURATION / LIGHTNESS, or a ready one), how much the windows
 * take it, a light or dark page, its font and pictures; WEAR IT, EXPORT (a pack with everything in), DELETE. Every
 * change is kept at once, and the theme is worn while it's edited, so the page shows it.
 */
fun myLookThemeEditRows(
    state: MyLookState,
    host: MyLookHost,
    onBackToLook: () -> Unit,
): List<SettingRow> {
    val files = ThemeFiles
    val look = CustomLook
    val id = state.editingTheme ?: return emptyList()
    val draft = files.draft(id) ?: return listOf(SettingRow(tk("BACK"), null) { onBackToLook() })
    val spec = look.themes.firstOrNull { it.id == id } ?: return emptyList()
    fun save(d: ThemeDraft) {
        runCatching { files.update(id, d) }.onFailure { state.notice = tk("NOT SAVED") to state.reason(it) }
        state.bump()
    }
    val (h, sat, light) = hslOf(draft.color)
    fun colorSlider(label: String, v: Int, range: IntRange, step: Int, set: (Int) -> ThemeDraft) =
        SettingRow(tk(label), "$v", slider = SettingSlider(v, range, step) { save(set(it)) }) {}
    fun pictureRow(slot: LookSlot): SettingRow {
        val pic = look.themePictures[id]?.get(slot)
        val label = tk(slot.label)
        return SettingRow(label, if (pic == null) tk("NONE") else tk(if (pic.animated) "MOVING PICTURE" else "PICTURE")) {
            val options = listOfNotNull(
                tk("CHOOSE A PICTURE"),
                tk("USE MY PICTURE").takeIf { look.hasPicture(slot) },
                tk("REMOVE PICTURE").takeIf { pic != null },
            )
            state.selector = MyLookSelector(label, options, "") { l ->
                when (l) {
                    tk("CHOOSE A PICTURE") -> host.pickPicture(slot, id)
                    tk("USE MY PICTURE") -> runCatching { files.copyOwnPicture(id, slot) }.onFailure { state.notice = tk("NOT A PICTURE") to state.reason(it) }
                    tk("REMOVE PICTURE") -> files.removePicture(id, slot)
                }
                state.bump()
            }
        }
    }
    val font = look.fontNamed(draft.fontFile)
    val worn = AppColors.chosen.id == id
    val presets = MY_LOOK_THEME_PRESETS
    return listOfNotNull(
        SettingRow(tk("NAME"), draft.name, opensPage = true) { state.themeNaming = id },
        groupTitle(tk("COLORS")),
        SettingRow(
            tk("COLOR"), ThemeDraft.hex(draft.color),
            labelIcon = themeSwatch(spec.label),
            subtitle = "A ready color, or set it below",
        ) {
            state.selector = MyLookSelector(tk("COLOR"), presets.map { it.first }, "", icon = { name ->
                presets.firstOrNull { it.first == name }?.second?.let { c -> colorSwatch(c) }
            }) { l -> presets.firstOrNull { it.first == l }?.let { save(draft.recolored(it.second)) } }
        },
        colorSlider("HUE", h, 0..355, 5) { draft.recolored(hslColor(it.toFloat(), sat / 100f, light / 100f)) },
        colorSlider("SATURATION", sat, 0..100, 5) { draft.recolored(hslColor(h.toFloat(), it / 100f, light / 100f)) },
        colorSlider("LIGHTNESS", light, 15..85, 5) { draft.recolored(hslColor(h.toFloat(), sat / 100f, it / 100f)) },
        colorSlider("WINDOW TINT", (draft.tint * 100).toInt(), 0..100, 10) { draft.copy(tint = it / 100f) },
        SettingRow(
            tk("TEXT COLOR"), draft.textColor?.let { c -> MY_LOOK_TEXT_PRESETS.firstOrNull { it.second == c }?.first } ?: tk("AUTO"),
            labelIcon = draft.textColor?.let { colorSwatch(it) },
            subtitle = "The words in the windows", labelBadge = NewFeatures.badge(NewFeatures.THEME_COLORS),
        ) {
            val options = listOf(tk("AUTO"), tk("THEME COLOR")) + MY_LOOK_TEXT_PRESETS.map { it.first }
            state.selector = MyLookSelector(tk("TEXT COLOR"), options, "", icon = { name ->
                MY_LOOK_TEXT_PRESETS.firstOrNull { it.first == name }?.second?.let { colorSwatch(it) }
                    ?: if (name == tk("THEME COLOR")) colorSwatch(myLookThemeTextOf(draft.color)) else null
            }) { l ->
                save(when (l) {
                    tk("AUTO") -> draft.copy(textColor = null, darkTextColor = null)
                    tk("THEME COLOR") -> draft.copy(textColor = myLookThemeTextOf(draft.color), darkTextColor = null)
                    else -> draft.copy(textColor = MY_LOOK_TEXT_PRESETS.first { it.first == l }.second, darkTextColor = null)
                })
            }
        },
        SettingRow(
            tk("SECOND COLOR"), draft.secondColor?.let { c -> presets.firstOrNull { it.second == c }?.first ?: ThemeDraft.hex(c) } ?: tk("SAME AS COLOR"),
            labelIcon = draft.secondColor?.let { colorSwatch(it) },
            subtitle = "The bands, buttons and tabs", labelBadge = NewFeatures.badge(NewFeatures.THEME_COLORS),
        ) {
            state.selector = MyLookSelector(tk("SECOND COLOR"), listOf(tk("SAME AS COLOR")) + presets.map { it.first }, "", icon = { name ->
                presets.firstOrNull { it.first == name }?.second?.let { c -> colorSwatch(c) }
            }) { l -> save(draft.copy(secondColor = presets.firstOrNull { it.first == l }?.second, glows = null)) }
        },
        SettingRow(tk("PAGE"), if (draft.darkPage) tk("DARK") else tk("LIGHT"), subtitle = "The backdrop behind the library and settings") {
            save(draft.copy(darkPage = !draft.darkPage, page = null, glows = null))
        },
        groupTitle(tk("FONT AND PICTURES")),
        SettingRow(tk("FONT"), font?.label ?: tk("NONE"), subtitle = "Worn with the theme") {
            state.selector = MyLookSelector(tk("FONT"), listOf(tk("NONE")) + look.fonts.map { it.label } + tk("ADD A FONT"), font?.label ?: tk("NONE"),
                font = { fontOption(it) }) { l ->
                when (l) {
                    tk("NONE") -> files.setFont(id, null)
                    tk("ADD A FONT") -> host.pickFont(id)
                    else -> look.fonts.firstOrNull { it.label == l }?.let { f -> files.setFont(id, f); if (worn) AppFonts.wear(f) }
                }
                state.bump()
            }
        },
        pictureRow(LookSlot.APP),
        pictureRow(LookSlot.COMPANION),
        pictureRow(LookSlot.LEFT_BAR),
        pictureRow(LookSlot.RIGHT_BAR),
        groupTitle(tk("THIS THEME")),
        SettingRow(tk("WEAR IT"), null) { pickTheme(spec); state.bump() }.takeIf { !worn },
        SettingRow(tk("EXPORT"), null, subtitle = "A file to share: its font and pictures go with it") {
            host.exportTheme(id, files.exportName(spec))
        },
        SettingRow(tk("DELETE THEME"), null) {
            state.removing = Triple(tk("DELETE THEME?"), spec.label, { look.removeTheme(spec); onBackToLook() })
        },
    )
}

/** Shared overlays for MY LOOK / EDIT THEME: selector, theme name dialog, notice, and remove confirmation. */
@Composable
fun MyLookOverlays(state: MyLookState, m: GbaTextMetrics, small: GbaTextMetrics) {
    state.selector?.let { sel ->
        OptionSelector(
            sel.title, sel.options, sel.current, { it }, m,
            onPick = { state.selector = null; sel.onPick(it) },
            onDismiss = { state.selector = null },
            labelFont = sel.font, labelIcon = sel.icon,
        )
    }
    state.themeNaming?.let { id ->
        val now = ThemeFiles.draft(id)?.name ?: ""
        LookNameDialog(tk("THEME NAME"), now, m, small, onDismiss = { state.themeNaming = null }) { name ->
            state.themeNaming = null
            val d = ThemeFiles.draft(id)
            val clean = ThemeDraft.cleanName(name)
            if (d != null && clean != null) runCatching { ThemeFiles.update(id, d.copy(name = clean)) }
            state.bump()
        }
    }
    state.notice?.let { (title, message) ->
        OptionConfirm(title, message, tk("OK"), m, onConfirm = { state.notice = null }, onDismiss = { state.notice = null }, cancelLabel = null)
    }
    state.removing?.let { (title, label, action) ->
        OptionConfirm(
            title = title, message = label, confirmLabel = tk("REMOVE"), m = m,
            onDismiss = { state.removing = null },
            onConfirm = { state.removing = null; action(); state.bump() },
        )
    }
}

/** Self-contained MY LOOK / EDIT THEME page body with its list and overlays (used by iOS Settings sub-pages). */
@Composable
fun MyLookSubPage(
    state: MyLookState,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    rows: () -> List<SettingRow>,
) {
    @Suppress("UNUSED_EXPRESSION") state.revision
    val list = rows()
    Box(Modifier.fillMaxSize()) {
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            GroupedRows(list, m, cursor = -1, onClick = { list[it].onClick() })
        }
        MyLookOverlays(state, m, small)
    }
}

/** EDIT THEME > COLOR's ready colours, by name. */
val MY_LOOK_THEME_PRESETS: List<Pair<String, Color>> = listOf(
    "BLUE" to 0xFF3D6FE0, "SKY" to 0xFF2E9CDB, "TEAL" to 0xFF1E9E8E, "GREEN" to 0xFF3E9E48, "LIME" to 0xFF8AB82A,
    "YELLOW" to 0xFFE0B020, "ORANGE" to 0xFFE8743C, "RED" to 0xFFD23A3A, "PINK" to 0xFFE0508C, "PURPLE" to 0xFF8A4FD0,
    "INDIGO" to 0xFF4F4FB8, "BROWN" to 0xFF8E5E3A, "GREY" to 0xFF6E7681,
).map { (n, c) -> tk(n) to Color(c) }

/** EDIT THEME > TEXT COLOR's ready colours: dark enough to read on the light windows (dark mode takes a light twin). */
val MY_LOOK_TEXT_PRESETS: List<Pair<String, Color>> = listOf(
    "CHARCOAL" to 0xFF2E2E36, "SLATE" to 0xFF3C4A5C, "NAVY" to 0xFF1F2E5C, "FOREST" to 0xFF1F4A2E,
    "WINE" to 0xFF5C1F2E, "PLUM" to 0xFF4A2A5C, "COCOA" to 0xFF4A3426,
).map { (n, c) -> tk(n) to Color(c) }

/** TEXT COLOR's THEME COLOR: the theme's colour, deep enough to read as text. */
fun myLookThemeTextOf(c: Color): Color = hslColor(hueOf(c), 0.55f, 0.28f)
