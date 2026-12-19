package com.pokedaisy.app.companion.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.BattleStyle
import com.pokedaisy.app.companion.GameAspect
import com.pokedaisy.app.companion.SupportAsk
import com.pokedaisy.app.companion.WhatsNew
import com.pokedaisy.app.companion.ui.theme.AppViews
import com.pokedaisy.app.companion.ui.theme.ThemeClock
import com.pokedaisy.app.companion.ui.theme.ThemeSpec
import com.pokedaisy.app.companion.ui.theme.announceKey
import com.pokedaisy.app.companion.ui.theme.loadTheme
import com.pokedaisy.app.companion.ui.theme.pickTheme
import com.pokedaisy.app.companion.ui.theme.seasonalThemeToAnnounce
import com.pokedaisy.app.companion.ui.theme.windowOn

/**
 * Coordinates the library's one-time intro and announcement modals in priority order:
 * 1. [AppViewIntro] (RETRO / MODERN look)
 * 2. [WhatsNewWindow] (release highlights after an update)
 * 3. [SupportWindow] (support ask after 5h of play)
 * 4. CRASH REPORTS? ([com.pokedaisy.app.companion.CrashAsk])
 * 5. [SeasonalThemeWindow] (limited-time holiday theme)
 * 6. [ExpandIntro] (widescreen GBA)
 * 7. [BattleStyleIntro] (Gen 4 / Gen 5 battle screen)
 *
 * Only one window shows at a time, and none show while [blocked] is true (e.g. setup or update offer).
 */
class LibraryIntroState(private val prefs: Prefs) {
    var customizeIntro by mutableStateOf(false)
    var appViewIntro by mutableStateOf(false)
    var whatsNew by mutableStateOf<WhatsNew.Notes?>(null)
    var supportAsk by mutableStateOf(false)
    /** The host sets it: only it knows whether this build can send reports, and when it was installed. */
    var crashAsk by mutableStateOf(false)
    var seasonalTheme by mutableStateOf<ThemeSpec?>(null)
    var expandIntro by mutableStateOf(false)
    var battleStyleIntro by mutableStateOf(false)

    /** Call once when the library starts. [updated] = true when the app was upgraded from an earlier version. */
    fun checkStartup(appVersion: String, updated: Boolean) {
        expandIntro = !prefs.expandIntroSeen && prefs.gameAspect != GameAspect.WIDE
        battleStyleIntro = !prefs.battleStyleAsked
        customizeIntro = com.pokedaisy.app.companion.FirstLook.askDue(prefs)
        appViewIntro = !customizeIntro && !prefs.appViewAsked
        WhatsNew.due(appVersion, prefs.whatsNewSeen, updated)?.let { whatsNew = it }
        if (!updated && prefs.whatsNewSeen == null) prefs.whatsNewSeen = appVersion
        refreshPeriodic()
    }

    /** Call when returning to the library (e.g. after a game session): checks support ask and seasonal theme. */
    fun refreshPeriodic() {
        if (!supportAsk && whatsNew == null) {
            supportAsk = SupportAsk.due(prefs.playMillis, prefs.supportAskAt, prefs.supportAskSupporter)
        }
        loadTheme()
        if (seasonalTheme == null) {
            seasonalTheme = seasonalThemeToAnnounce(ThemeClock.today(), prefs.seasonalThemesShown, prefs.appTheme)
        }
    }

    val anyActive: Boolean
        get() = customizeIntro || appViewIntro || whatsNew != null || supportAsk || crashAsk || seasonalTheme != null || expandIntro || battleStyleIntro
}

/**
 * Renders whichever one-time modal in [state] is currently highest priority, when not [blocked].
 */
@Composable
fun LibraryIntroModals(
    state: LibraryIntroState,
    prefs: Prefs,
    blocked: Boolean,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onOpenUrl: (String) -> Unit,
    releasesPageBase: String = "https://pokedaisy.com/releases/",
    onCustomize: (() -> Unit)? = null,
    onCrashReports: () -> Unit = {},
) {
    if (blocked) return
    val customizeShown = state.customizeIntro && onCustomize != null
    val appViewShown = state.appViewIntro && !customizeShown
    val whatsNewShown = state.whatsNew != null && !customizeShown && !appViewShown
    val supportShown = state.supportAsk && !customizeShown && !whatsNewShown && !appViewShown
    val crashShown = state.crashAsk && !customizeShown && !appViewShown && !whatsNewShown && !supportShown
    val seasonalShown = state.seasonalTheme != null && !customizeShown && !appViewShown && !whatsNewShown && !supportShown && !crashShown
    val expandShown = state.expandIntro && !customizeShown && !appViewShown && !whatsNewShown && !supportShown && !crashShown && !seasonalShown
    val battleStyleShown = state.battleStyleIntro && !customizeShown && !appViewShown && !whatsNewShown && !supportShown && !crashShown && !seasonalShown && !expandShown

    if (customizeShown) {
        val later = prefs.customizeAsk == com.pokedaisy.app.companion.FirstLook.ASK_LATER
        CustomizeIntro(
            m, small, canWait = !later,
            onTry = {
                prefs.customizeAsk = com.pokedaisy.app.companion.FirstLook.ASK_DONE
                state.customizeIntro = false
                onCustomize?.invoke()
            },
            onLater = {
                prefs.customizeAsk = com.pokedaisy.app.companion.FirstLook.ASK_LATER
                state.customizeIntro = false
            },
            onNoThanks = {
                prefs.customizeAsk = com.pokedaisy.app.companion.FirstLook.ASK_DONE
                state.customizeIntro = false
            },
        )
    } else if (appViewShown) {
        AppViewIntro(
            m, small, AppViews.current,
            onPick = { AppViews.set(it); prefs.appViewAsked = true; state.appViewIntro = false },
            onKeep = { prefs.appViewAsked = true; state.appViewIntro = false },
        )
    } else if (whatsNewShown) {
        val notes = state.whatsNew ?: return
        LaunchedEffect(notes) { prefs.whatsNewSeen = notes.version }
        WhatsNewWindow(
            notes, m, small,
            onReleasePage = { onOpenUrl("${releasesPageBase}v${notes.version}/") },
            onClose = { state.whatsNew = null },
        )
    } else if (supportShown) {
        SupportWindow(
            m, small,
            onSite = { site -> prefs.supportAskAt = SupportAsk.remindAt(prefs.playMillis); state.supportAsk = false; onOpenUrl(site.url) },
            onLater = { prefs.supportAskAt = SupportAsk.remindAt(prefs.playMillis); state.supportAsk = false },
            onNoThanks = { prefs.supportAskAt = SupportAsk.noThanksAt(prefs.playMillis); state.supportAsk = false },
            onSupporter = { prefs.supportAskSupporter = true; state.supportAsk = false },
        )
    } else if (crashShown) {
        // Shown = asked, whatever the answer (or none, if the app goes away): only once.
        LaunchedEffect(Unit) { prefs.crashReportsAsked = true }
        OptionConfirm(
            title = com.pokedaisy.app.companion.i18n.tr("CRASH REPORTS?"),
            message = com.pokedaisy.app.companion.i18n.tr(
                "When PokéDaisy crashes, it can send a report so the bug gets fixed sooner: the device model, iOS version and where the app crashed. Never your ROMs, saves or anything personal. You can change this any time in Settings.",
            ),
            confirmLabel = com.pokedaisy.app.companion.i18n.tr("SEND REPORTS"),
            cancelLabel = com.pokedaisy.app.companion.i18n.tk("NO THANKS"),
            m = m,
            onDismiss = { state.crashAsk = false },
            onConfirm = { state.crashAsk = false; onCrashReports() },
        )
    } else if (seasonalShown) {
        val theme = state.seasonalTheme ?: return
        val window = theme.windowOn()
        if (window == null) { state.seasonalTheme = null; return }
        LaunchedEffect(theme.id) {
            prefs.seasonalThemesShown = prefs.seasonalThemesShown + announceKey(theme, window)
        }
        SeasonalThemeWindow(
            theme, window.endInclusive, m, small,
            onTry = { pickTheme(theme); state.seasonalTheme = null },
            onNoThanks = { state.seasonalTheme = null },
        )
    } else if (expandShown) {
        ExpandIntro(
            m, small,
            onTurnOn = { prefs.gameAspect = GameAspect.WIDE; prefs.expandIntroSeen = true; state.expandIntro = false },
            onNotNow = { prefs.expandIntroSeen = true; state.expandIntro = false },
        )
    } else if (battleStyleShown) {
        BattleStyleIntro(
            m, small, BattleStyle.of(prefs.battleStyle),
            onPick = { prefs.battleStyle = it.id; prefs.battleStyleAsked = true; state.battleStyleIntro = false },
            onDismiss = { prefs.battleStyleAsked = true; state.battleStyleIntro = false },
        )
    }
}
