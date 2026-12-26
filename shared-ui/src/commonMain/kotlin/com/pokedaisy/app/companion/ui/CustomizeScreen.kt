package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.AppFontSize
import com.pokedaisy.app.companion.ui.theme.AppFonts
import com.pokedaisy.app.companion.ui.theme.DarkModeSetting
import com.pokedaisy.app.companion.ui.theme.TabBarPlace
import com.pokedaisy.app.companion.ui.theme.CustomLook
import com.pokedaisy.app.companion.ui.theme.LookBackground
import com.pokedaisy.app.companion.ui.theme.LookPictureImage
import com.pokedaisy.app.companion.ui.theme.LookSlot
import com.pokedaisy.app.companion.ui.theme.MenuBarPlace
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.delay

/**
 * Where CUSTOMIZE's preview is: [WIZARD_ONLY] = on the other screen (two screens), [SIDE] = beside the wizard (one screen held
 * sideways), [STACKED] = over it (one screen upright).
 */
enum class CustomizeLayout { WIZARD_ONLY, SIDE, STACKED }

/**
 * CUSTOMIZE's screen ([CustomizeWizard]): the step's question as tiles, every pick on at once, BACK / NEXT, SEE BEFORE; on one
 * screen with [preview] beside or over it ([CustomizeLayout]), and FULL VIEW, which gives the preview the whole screen.
 * [onClose] leaves (what's picked is kept: each pick was saved as it was made, like a SETTINGS row).
 */
@Composable
fun CustomizeScreen(
    wizard: CustomizeWizard,
    layout: CustomizeLayout,
    preview: @Composable (Modifier, Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(textScale = 1f)
    var leaving by remember { mutableStateOf(false) }
    val leave = { if (wizard.changes().isEmpty()) onClose() else leaving = true }
    CompanionBackHandler(enabled = !wizard.fullPreview && !leaving) { if (wizard.first) leave() else wizard.back() }
    CompanionBackHandler(enabled = wizard.fullPreview) { wizard.fullPreview = false }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A short screen (the RG DS's 320 dp): one row of smaller buttons, FULL VIEW a tap on the preview.
        val tiny = maxHeight < 360.dp
        val panel = @Composable { mod: Modifier -> WizardPanel(wizard, layout, m, small, tiny, leave, onClose, mod) }
        val margin = m.u * 6
        when (layout) {
            CustomizeLayout.WIZARD_ONLY -> panel(Modifier.fillMaxSize().padding(margin))
            CustomizeLayout.SIDE -> BoxWithConstraints(Modifier.fillMaxSize().padding(margin)) {
                // A small screen (the RG DS's 427 dp, a 4:3 phone): the wizard a bigger share, so its buttons keep their words.
                val share = if (maxWidth < 600.dp) 0.56f else 0.44f
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(margin)) {
                    panel(Modifier.weight(share).fillMaxHeight())
                    PreviewFrame(wizard, m, Modifier.weight(1f - share).fillMaxHeight(), preview)
                }
            }
            CustomizeLayout.STACKED -> BoxWithConstraints(Modifier.fillMaxSize().padding(margin)) {
                // The companion's own shape (the Thor's bottom screen), at most half the screen; the wizard has the rest.
                val h = minOf(maxHeight * 0.5f, maxWidth * (1080f / 1240f))
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(margin)) {
                    PreviewFrame(wizard, m, Modifier.fillMaxWidth().height(h), preview)
                    panel(Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
        if (wizard.fullPreview && layout != CustomizeLayout.WIZARD_ONLY) FullPreview(wizard, m, small, preview)
        if (leaving) {
            val n = wizard.changes().size
            OptionConfirm(
                tr("KEEP YOUR CHANGES?"), tr("You changed {0} of the look's settings.", n.toString()), tk("KEEP"), m,
                onConfirm = { leaving = false; wizard.keep(); onClose() },
                onDismiss = { leaving = false },
                cancelLabel = tk("UNDO ALL"),
                onCancel = { leaving = false; wizard.undoAll(); onClose() },
            )
        }
    }
}

@Composable
private fun WizardPanel(
    wizard: CustomizeWizard, layout: CustomizeLayout, m: GbaTextMetrics, small: GbaTextMetrics, tiny: Boolean,
    leave: () -> Unit, onClose: () -> Unit, modifier: Modifier,
) {
    val step = wizard.step
    Column(modifier) {
        OptionTitleWindow(
            tr(step.title), m, trailing = "${wizard.index + 1} / ${wizard.steps.size}", joined = true,
            onBack = { if (wizard.first) leave() else wizard.back() },
        )
        WindowGap(m)
        OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
            // A new step starts at its top.
            key(step) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(m.u * 4)) {
                    GbaText(tr(step.line), OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE,
                        modifier = Modifier.padding(horizontal = m.u * 2))
                    if (layout == CustomizeLayout.WIZARD_ONLY && step != WizardStep.DONE && !step.libraryOnly) {
                        Spacer(Modifier.height(m.u * 2))
                        GbaText(tr("See it on the other screen."), OptionColors.muted, OptionColors.mutedShadow, small,
                            modifier = Modifier.padding(horizontal = m.u * 2))
                    }
                    // In a game on GAME COLORS a theme doesn't reach the companion (THEME's row is greyed there): say so.
                    themeSubtitle()?.takeIf { step == WizardStep.COLORS }?.let { why ->
                        Spacer(Modifier.height(m.u * 2))
                        GbaText(tr(why), OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
                            modifier = Modifier.padding(horizontal = m.u * 2))
                    }
                    if (step == WizardStep.IN_GAME) {
                        Spacer(Modifier.height(m.u * 2))
                        GbaText(tr("Outside a game the companion always wears your theme."), OptionColors.muted, OptionColors.mutedShadow,
                            small, maxLines = Int.MAX_VALUE, modifier = Modifier.padding(horizontal = m.u * 2))
                    }
                    if (step == WizardStep.LIBRARY) {
                        Spacer(Modifier.height(m.u * 2))
                        GbaText(tr("You'll see it in the library when you close CUSTOMIZE."), OptionColors.muted, OptionColors.mutedShadow,
                            small, maxLines = Int.MAX_VALUE, modifier = Modifier.padding(horizontal = m.u * 2))
                    }
                    for (q in WizardChoices.of(step, wizard)) {
                        Spacer(Modifier.height(m.u * 4))
                        WizardHeading(q.title, m)
                        if (q.multi) GbaText(tr("Tap each to show or hide it."), OptionColors.muted, OptionColors.mutedShadow, small,
                            maxLines = Int.MAX_VALUE, modifier = Modifier.padding(horizontal = m.u * 2, vertical = m.u))
                        // A blocked tile's tap (ON THE BAR full) flashes the note that says why.
                        val refused = remember(q.title) { Animatable(0f) }
                        val scope = androidx.compose.runtime.rememberCoroutineScope()
                        TileGrid(q, wizard, m, small) {
                            scope.launch {
                                refused.snapTo(1f)
                                refused.animateTo(0f, tween(1400))
                            }
                        }
                        q.note?.let { note ->
                            val flash = OptionColors.value
                            val u = m.u
                            Box(Modifier.padding(horizontal = m.u * 2, vertical = m.u * 2).drawBehind {
                                val a = refused.value
                                if (a > 0f) drawPixelRoundRect(flash.copy(alpha = 0.18f * a), Offset(-u.toPx() * 2, -u.toPx()),
                                    Size(size.width + u.toPx() * 4, size.height + u.toPx() * 2), radius = u.toPx() * 3, step = u.toPx())
                            }) {
                                GbaText(tr(note), if (refused.value > 0.05f) flash else OptionColors.muted,
                                    if (refused.value > 0.05f) OptionColors.valueShadow else OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE)
                            }
                        }
                    }
                    if (step == WizardStep.DONE) {
                        ChangesList(wizard, m, small)
                        SaveAsTheme(wizard, m, small)
                    }
                }
            }
        }
        Spacer(Modifier.height(m.u * 4))
        WizardButtons(wizard, layout, if (tiny) small else m, tiny, leave, onClose)
    }
}

/** BACK / SEE BEFORE / FULL VIEW / NEXT (DONE's UNDO ALL / KEEP IT): one row, or two on a narrow panel. */
@Composable
private fun WizardButtons(wizard: CustomizeWizard, layout: CustomizeLayout, m: GbaTextMetrics, tiny: Boolean, leave: () -> Unit, onClose: () -> Unit) {
    val h = Modifier.height(m.rowHeight * 1.25f)
    val gap = Arrangement.spacedBy(m.u * 4)
    if (wizard.step == WizardStep.DONE) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
            OptionButton(tk("UNDO ALL"), m, onClick = { wizard.undoAll() }, enabled = wizard.changes().isNotEmpty(), modifier = h.weight(1f))
            OptionButton(tk("KEEP IT"), m, onClick = { wizard.keep(); onClose() }, emphasis = true, modifier = h.weight(1f))
        }
        return
    }
    val back = @Composable { mod: Modifier -> OptionButton(tk("BACK"), m, onClick = { if (wizard.first) leave() else wizard.back() }, modifier = mod, padKey = "L".takeIf { !tiny }) }
    val next = @Composable { mod: Modifier -> OptionButton(tk("NEXT"), m, onClick = { wizard.next() }, emphasis = true, modifier = mod, padKey = "R".takeIf { !tiny }) }
    val before = @Composable { mod: Modifier ->
        OptionButton(if (wizard.before) tk("SEE AFTER") else tk("SEE BEFORE"), m, onClick = { wizard.toggleBefore() },
            emphasis = wizard.before, enabled = wizard.step.fields.isNotEmpty(), modifier = mod, padKey = "Y".takeIf { !tiny })
    }
    val full = layout != CustomizeLayout.WIZARD_ONLY && !tiny
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (tiny) Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
            back(h.weight(1f)); before(h.weight(1.9f)); next(h.weight(1f))
        } else if (maxWidth < (if (full) 640.dp else 420.dp)) Column(verticalArrangement = gap) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
                before(h.weight(1f))
                if (full) OptionButton(tk("FULL VIEW"), m, onClick = { wizard.fullPreview = true }, modifier = h.weight(1f), padKey = "X")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) { back(h.weight(1f)); next(h.weight(1f)) }
        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
            back(h.weight(1f))
            before(h.weight(1.3f))
            if (full) OptionButton(tk("FULL VIEW"), m, onClick = { wizard.fullPreview = true }, modifier = h.weight(1.2f), padKey = "X")
            next(h.weight(1f))
        }
    }
}

/** A question's title: the menus' section band. */
@Composable
private fun WizardHeading(title: String, m: GbaTextMetrics) {
    val style = OptionColors.style
    if (style != null) StyledGroupTitle(title, m, first = true, style = style, modifier = Modifier)
    else GbaText(tr(title), OptionColors.value, OptionColors.valueShadow, m, modifier = Modifier.padding(horizontal = m.u * 2, vertical = m.u * 2))
}

/** A question's tiles, as many to a row as fit their kind. */
@Composable
private fun TileGrid(q: WizardQuestion, wizard: CustomizeWizard, m: GbaTextMetrics, small: GbaTextMetrics, onRefused: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = m.u * 2)) {
        val art = q.choices.firstOrNull()?.art
        val min: Dp = when (art) {
            is WizardArt.View -> 200.dp
            is WizardArt.Battle -> 220.dp
            is WizardArt.Font, is WizardArt.InGame, is WizardArt.Library -> 150.dp
            is WizardArt.Theme -> 120.dp
            is WizardArt.Tab -> 96.dp
            else -> 108.dp
        }
        val columns = (maxWidth / min).toInt().coerceIn(2, maxOf(2, q.choices.size))
        Column(verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
            for (row in q.choices.chunked(columns)) {
                Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    for (c in row) WizardTile(c, wizard::pick, m, small, Modifier.weight(1f), onRefused)
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** A choice: its picture (a tap picks it too; no focus stop of its own) over its button, which the D-pad moves between. */
@Composable
private fun WizardTile(c: WizardChoice, onPick: (WizardChoice) -> Unit, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier,
    onRefused: () -> Unit = {},
    /** The picture at most this high (setup's, on a page with more on it), else its kind's own. */
    artMax: Dp = Dp.Unspecified,
    focus: androidx.compose.ui.focus.FocusRequester? = null) {
    // A blocked tile shakes on a tap (and its question's note flashes, [onRefused]) rather than picking.
    val shake = remember { Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val tap: () -> Unit = {
        if (c.blocked) {
            onRefused()
            scope.launch {
                if (!com.pokedaisy.app.companion.ReduceMotion.on) for (x in listOf(1f, -1f, 0.7f, -0.7f, 0.35f, 0f)) shake.animateTo(x, tween(45))
            }
        } else onPick(c)
    }
    BoxWithConstraints(modifier.graphicsLayer {
        translationX = shake.value * 6.dp.toPx()
        alpha = if (c.blocked) 0.5f else 1f
    }) {
      val tileWidth = maxWidth
      // Narrow tiles (a theme's) take the smaller words, so a long name fits.
      val words = if (tileWidth < 150.dp) small else m
      Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val art = c.art
        if (art != null) {
            val aspect = when (art) {
                is WizardArt.View -> 16f / 10f
                is WizardArt.Battle -> 472f / 360f
                is WizardArt.Font, is WizardArt.InGame -> 2.6f
                else -> 1.6f
            }
            // Never so tall that the buttons go below the fold: a picture at most this high.
            val most = if (artMax != Dp.Unspecified) artMax else if (art is WizardArt.View || art is WizardArt.Battle) 150.dp else if (art is WizardArt.Tab) 44.dp else 72.dp
            val ring = OptionColors.value
            val u = m.u
            Box(
                Modifier.width(minOf(tileWidth, most * aspect)).aspectRatio(aspect)
                    .focusProperties { canFocus = false }
                    .soundClickable(onClick = tap)
                    // The one on now: a frame in the values' colour round its picture.
                    .drawWithContent {
                        drawContent()
                        if (c.isOn && !c.action) drawPixelRoundFrame(ring, Offset.Zero, size, radius = u.toPx() * 3, width = u.toPx() * 2, step = u.toPx())
                    }
                    .padding(m.u * 3),
                contentAlignment = Alignment.Center,
            ) { TileArt(art, m) }
            Spacer(Modifier.height(m.u * 2))
        }
        OptionButton(
            tr(c.label), words, onClick = tap, emphasis = c.isOn,
            modifier = Modifier.fillMaxWidth().height(m.rowHeight * 1.2f).then(if (focus != null) Modifier.focusRequester(focus) else Modifier),
        )
      }
    }
}

/** The view picked last in [QuickLook]: another view draws setup's window anew, and the D-pad's focus goes back to its tile. */
private var viewPicked: String? = null

/**
 * Setup's last step (the user's call, 2026-12-20): CUSTOMIZE's simplest questions on one page - VIEW and FONT SIZE side by side where
 * they fit, then a row of colours. Each is put on and kept at a tap, by the wizard's own choices.
 */
@Composable
internal fun QuickLook(m: GbaTextMetrics, small: GbaTextMetrics) {
    // The same colours while the page is up: today's limited ones, and the one worn, among the first.
    val themes = remember {
        val all = com.pokedaisy.app.companion.ui.theme.availableThemes()
        (all.take(1) + AppColors.chosen + all.filter { it.season != null } + all).distinctBy { it.id }.take(QUICK_THEMES).map { it.label }
    }
    val inputModes = androidx.compose.ui.platform.LocalInputModeManager.current
    @Composable fun Tiles(q: WizardQuestion, modifier: Modifier) = Column(modifier) {
        WizardHeading(q.title, m)
        Row(Modifier.padding(top = m.u * 2), horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
            for (c in q.choices) {
                val view = c.art is WizardArt.View
                val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                if (view) LaunchedEffect(Unit) {
                    if (viewPicked != c.label) return@LaunchedEffect
                    viewPicked = null
                    androidx.compose.runtime.withFrameNanos { }
                    if (inputModes.inputMode == androidx.compose.ui.input.InputMode.Keyboard) runCatching { focus.requestFocus() }
                }
                WizardTile(c, { if (view && !it.isOn) viewPicked = it.label; it.pick() }, m, small, Modifier.weight(1f), artMax = QUICK_ART, focus = focus)
            }
        }
    }
    val view = WizardChoices.of(WizardStep.VIEW).first()
    val size = WizardChoices.of(WizardStep.TEXT).first { q -> q.choices.any { it.art is WizardArt.Size } }
    val theme = WizardChoices.of(WizardStep.COLORS).first { q -> q.choices.any { it.art is WizardArt.Theme } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth >= 600.dp
        Column(verticalArrangement = Arrangement.spacedBy(m.u * 6)) {
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(m.u * 8)) { Tiles(view, Modifier.weight(1f)); Tiles(size, Modifier.weight(1f)) }
            else { Tiles(view, Modifier); Tiles(size, Modifier) }
            Column {
                WizardHeading(theme.title, m)
                val shown = themes.mapNotNull { l -> theme.choices.firstOrNull { it.label == l } }
                Column(Modifier.padding(top = m.u * 2), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    val across = if (wide) QUICK_THEMES else QUICK_THEMES / 2
                    for (row in shown.chunked(across)) Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                        for (c in row) SwatchTile(c, m, small, Modifier.weight(1f))
                        repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private const val QUICK_THEMES = 8
private val QUICK_ART = 60.dp

/** A theme's colours over its name, one stop for the D-pad and one place to tap; the one worn framed. */
@Composable
private fun SwatchTile(c: WizardChoice, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ring = OptionColors.value
    val u = m.u
    Column(
        modifier.gbaFocusRing(focused, PixelRoundedShape(u * 3)).soundClickable(interactionSource = interaction, indication = null, onClick = c.pick).padding(u * 2),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(52.dp).drawWithContent {
            drawContent()
            if (c.isOn) drawPixelRoundFrame(ring, Offset.Zero, size, radius = u.toPx() * 3, width = u.toPx() * 2, step = u.toPx())
        }.padding(u * 3)) { themeSwatch(c.label)?.invoke() }
        GbaText(tr(c.label), if (c.isOn) OptionColors.value else OptionColors.label, if (c.isOn) OptionColors.valueShadow else OptionColors.labelShadow, small)
    }
}

/** A tile's picture, in the look's own colours (it changes with them). */
@Composable
private fun TileArt(art: WizardArt, m: GbaTextMetrics) {
    val paper = OptionColors.titleFill
    val ink = OptionColors.label
    val band = OptionColors.headerFill
    val well = OptionColors.divider
    when (art) {
        is WizardArt.View -> AppViewPreview(art.view, Modifier.fillMaxSize())
        is WizardArt.Theme -> Box(Modifier.fillMaxHeight().aspectRatio(1f)) { themeSwatch(art.label)?.invoke() }
        is WizardArt.Font -> Box(
            Modifier.fillMaxSize().drawBehind { drawPixelRoundRect(paper, radius = m.u.toPx() * 3, step = m.u.toPx()) },
            contentAlignment = Alignment.Center,
        ) { GbaText("Aa Bb 123", ink, OptionColors.labelShadow, m, font = art.font) }
        is WizardArt.Size -> {
            // Each size's letters, against the size worn now (the text around is drawn at that one).
            val k = art.size.factor / AppFonts.currentSize.factor
            val sized = rememberGbaTextMetrics(textScale = 1.25f * k)
            Box(
                Modifier.fillMaxSize().drawBehind { drawPixelRoundRect(paper, radius = m.u.toPx() * 3, step = m.u.toPx()) },
                contentAlignment = Alignment.Center,
            ) { GbaText("Aa", ink, OptionColors.labelShadow, sized) }
        }
        is WizardArt.Dark -> Canvas(Modifier.fillMaxSize()) { drawDarkTile(art.setting, m.u.toPx()) }
        is WizardArt.TabPlace -> Canvas(Modifier.fillMaxSize()) { drawTabPlace(art.place, false, paper, well, band, m.u.toPx()) }
        is WizardArt.TabSize -> Canvas(Modifier.fillMaxSize()) { drawTabPlace(TabBarPlace.BOTTOM, art.compact, paper, well, band, m.u.toPx()) }
        is WizardArt.TabShow -> Canvas(Modifier.fillMaxSize()) { drawTabShow(art, paper, ink, band, m.u.toPx()) }
        is WizardArt.InGame -> if (art.gameColors) Canvas(Modifier.fillMaxSize()) { drawGameHues(m.u.toPx()) }
        else Box(Modifier.fillMaxHeight().aspectRatio(1f)) { themeSwatch(AppColors.chosen.label)?.invoke() }
        is WizardArt.Background -> {
            val slot = when {
                art.choice == LookBackground.PICTURE -> if (art.companion) LookSlot.COMPANION else LookSlot.APP
                art.choice == LookBackground.SAME_AS_APP -> LookSlot.APP
                else -> null
            }
            val picture = slot?.let { CustomLook.own[it] }
            if (picture != null) Box(Modifier.fillMaxSize().clip(PixelRoundedShape(m.u * 3))) { LookPictureImage(picture, still = true) }
            else Box(Modifier.fillMaxHeight().aspectRatio(1f)) { themeSwatch(AppColors.chosen.label)?.invoke() }
        }
        is WizardArt.Tab -> {
            // The tab's icon as the bar draws it with SHOW AS ICONS (HOME: its house; no icon, its name alone).
            val glyph = if (modernView) ModernGlyph.forTab(art.id) else null
            val pixel = if (!modernView) TabIcons.forTab(art.id) else null
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    com.pokedaisy.app.companion.HomeTab.actionOf(art.id) != null -> ShortcutIcon(art.id, Modifier.fillMaxHeight().aspectRatio(1f))
                    glyph != null -> ModernTile(glyph, Modifier.fillMaxHeight().aspectRatio(1f))
                    pixel != null -> PixelArt(pixel.bitmap, pixel.palette, Modifier.fillMaxHeight().aspectRatio(1f))
                    art.id == com.pokedaisy.app.companion.HomeTab.ID -> PixelIcon(PixelIcons.home, color = ink, modifier = Modifier.fillMaxHeight().aspectRatio(1f))
                }
            }
        }
        is WizardArt.AddPicture -> Canvas(Modifier.fillMaxSize()) { drawAddPicture(paper, ink, m.u.toPx()) }
        is WizardArt.Home -> Canvas(Modifier.fillMaxSize()) { drawHomeCard(art.card, paper, well, band, m.u.toPx()) }
        is WizardArt.Battle -> BattleStylePreview(art.style, Modifier.fillMaxSize().clip(PixelRoundedShape(m.u * 3)))
        is WizardArt.Library -> Canvas(Modifier.fillMaxSize()) { drawLibrary(art.layout, paper, well, band, m.u.toPx()) }
        is WizardArt.MenuBar -> Canvas(Modifier.fillMaxSize()) {
            val place = when (art.place) {
                MenuBarPlace.AUTO, MenuBarPlace.LEFT -> TabBarPlace.LEFT
                MenuBarPlace.RIGHT -> TabBarPlace.RIGHT
                MenuBarPlace.TOP -> TabBarPlace.TOP
                MenuBarPlace.BOTTOM -> TabBarPlace.BOTTOM
            }
            drawTabPlace(place, art.compact, paper, well, band, m.u.toPx())
        }
    }
}

/** ADD A PICTURE: a framed landscape with a plus. */
private fun DrawScope.drawAddPicture(paper: Color, ink: Color, p: Float) {
    drawPixelRoundRect(paper, radius = p * 3, step = p)
    val w = size.width
    val h = size.height
    // A hill and a sun, then the plus over its corner.
    drawRect(ink.copy(alpha = 0.25f), Offset(w * 0.2f, h * 0.55f), Size(w * 0.6f, h * 0.25f))
    drawRect(ink.copy(alpha = 0.35f), Offset(w * 0.6f, h * 0.25f), Size(p * 4, p * 4))
    val c = Offset(w * 0.32f, h * 0.36f)
    val arm = minOf(w, h) * 0.16f
    drawRect(ink, Offset(c.x - arm, c.y - p), Size(arm * 2, p * 2))
    drawRect(ink, Offset(c.x - p, c.y - arm), Size(p * 2, arm * 2))
}

/** HOME with [card]'s place lit: PARTY and MAP the two big places, TRAINER the strip under them. */
private fun DrawScope.drawHomeCard(card: com.pokedaisy.app.companion.HomeCard, paper: Color, well: Color, band: Color, p: Float) {
    drawPixelRoundRect(well, radius = p * 3, step = p)
    val inset = p * 3
    val w = size.width - inset * 2
    val h = size.height - inset * 2
    val big = h * 0.62f
    val places = mapOf(
        com.pokedaisy.app.companion.HomeCard.PARTY to Rect(inset, inset, inset + w * 0.49f, inset + big),
        com.pokedaisy.app.companion.HomeCard.MAP to Rect(inset + w * 0.51f, inset, inset + w, inset + big),
        com.pokedaisy.app.companion.HomeCard.TRAINER to Rect(inset, inset + big + p * 2, inset + w, inset + h),
    )
    for ((c, r) in places) drawRect(if (c == card) band else paper.copy(alpha = 0.5f), r.topLeft, r.size)
}

/** The library's [layout] in miniature. */
private fun DrawScope.drawLibrary(layout: com.pokedaisy.app.companion.LibraryLayout, paper: Color, well: Color, band: Color, p: Float) {
    drawPixelRoundRect(well, radius = p * 3, step = p)
    val inset = p * 3
    val w = size.width - inset * 2
    val h = size.height - inset * 2
    fun box(x: Float, y: Float, bw: Float, bh: Float, c: Color = paper) = drawRect(c, Offset(inset + x * w, inset + y * h), Size(bw * w, bh * h))
    when (layout) {
        com.pokedaisy.app.companion.LibraryLayout.LIST -> for (i in 0 until 4) {
            box(0f, i * 0.26f, 0.18f, 0.2f, band); box(0.22f, i * 0.26f + 0.06f, 0.6f - i * 0.06f, 0.08f)
        }
        com.pokedaisy.app.companion.LibraryLayout.GRID -> for (r in 0 until 2) for (c in 0 until 4) box(c * 0.26f, r * 0.52f, 0.22f, 0.44f, if (r == 0 && c == 0) band else paper)
        com.pokedaisy.app.companion.LibraryLayout.CARTRIDGES -> for (c in 0 until 5) {
            val up = if (c == 2) 0f else 0.18f
            box(0.02f + c * 0.2f, up, 0.16f, 0.8f, if (c == 2) band else paper)
        }
        com.pokedaisy.app.companion.LibraryLayout.CAROUSEL -> {
            box(0f, 0.25f, 0.2f, 0.5f); box(0.8f, 0.25f, 0.2f, 0.5f)
            box(0.25f, 0.05f, 0.5f, 0.9f, band)
        }
        com.pokedaisy.app.companion.LibraryLayout.SPOTLIGHT -> {
            box(0f, 0f, 1f, 0.66f, band)
            for (c in 0 until 5) box(c * 0.205f, 0.74f, 0.18f, 0.26f)
        }
    }
}

/** ALL SET's SAVE AS A THEME: the colours worn now, with the font and pictures picked, kept as a theme of your own. */
@Composable
private fun SaveAsTheme(wizard: CustomizeWizard, m: GbaTextMetrics, small: GbaTextMetrics) {
    if (!wizard.canSaveTheme) return
    var said by remember { mutableStateOf<String?>(null) }
    Spacer(Modifier.height(m.u * 6))
    WizardHeading(tk("SAVE AS A THEME"), m)
    GbaText(tr("Keep this look as a theme of your own, to wear again or share."), OptionColors.muted, OptionColors.mutedShadow, small,
        maxLines = Int.MAX_VALUE, modifier = Modifier.padding(horizontal = m.u * 2, vertical = m.u * 2))
    OptionButton(tk("SAVE AS A THEME"), m, onClick = {
        said = runCatching { wizard.saveAsTheme() }.fold(
            onSuccess = { tr("Saved as {0}. It's in THEME's list.", tr(it.label)) },
            onFailure = { e -> (e as? com.pokedaisy.app.companion.ui.theme.LookImportError)?.let { x -> x.arg?.let { a -> tr(x.en, a) } ?: tr(x.en) } ?: tr("Couldn't save it") },
        )
    }, modifier = Modifier.fillMaxWidth().height(m.rowHeight * 1.2f))
    said?.let {
        GbaText(it, OptionColors.value, OptionColors.valueShadow, small, maxLines = Int.MAX_VALUE,
            modifier = Modifier.padding(horizontal = m.u * 2, vertical = m.u * 2))
    }
}

private fun DrawScope.drawDarkTile(s: DarkModeSetting, p: Float) {
    val light = Color(0xFFF4F4F0)
    val dark = Color(0xFF262B34)
    drawPixelRoundRect(Color(0xFF4A4F5A), radius = p * 3, step = p)
    val inner = Size(size.width - 2 * p, size.height - 2 * p)
    fun lines(c: Color, x0: Float, x1: Float) {
        for (i in 0 until 3) drawRect(c, Offset(x0 + p * 4, p * 6 + i * p * 6), Size((x1 - x0) - p * 8 - i * p * 6, p * 2))
    }
    when (s) {
        DarkModeSetting.OFF -> { drawRect(light, Offset(p, p), inner); lines(Color(0xFF8C8C94), p, size.width - p) }
        DarkModeSetting.ON -> { drawRect(dark, Offset(p, p), inner); lines(Color(0xFFCDD1D9), p, size.width - p) }
        DarkModeSetting.AUTO -> {
            val half = size.width / 2f
            drawRect(light, Offset(p, p), Size(half - p, inner.height))
            drawRect(dark, Offset(half, p), Size(half - p, inner.height))
            lines(Color(0xFF8C8C94), p, half)
            lines(Color(0xFFCDD1D9), half, size.width - p)
        }
    }
}

/** A little companion: its tab bar on [place], [compact] a lower one. */
private fun DrawScope.drawTabPlace(place: TabBarPlace, compact: Boolean, paper: Color, well: Color, band: Color, p: Float) {
    drawPixelRoundRect(well, radius = p * 3, step = p)
    val bar = (if (compact) 5 else 9) * p
    val chip = Color.White.copy(alpha = 0.85f)
    val r = when (place) {
        TabBarPlace.BOTTOM -> Rect(p * 3, size.height - bar - p * 3, size.width - p * 3, size.height - p * 3)
        TabBarPlace.TOP -> Rect(p * 3, p * 3, size.width - p * 3, p * 3 + bar)
        TabBarPlace.LEFT -> Rect(p * 3, p * 3, p * 3 + bar * 1.4f, size.height - p * 3)
        TabBarPlace.RIGHT -> Rect(size.width - p * 3 - bar * 1.4f, p * 3, size.width - p * 3, size.height - p * 3)
    }
    drawRect(band, r.topLeft, r.size)
    // Five chips along the bar.
    val n = 5
    for (i in 0 until n) {
        val c = if (place.side) {
            val h = (r.height - p * (n + 1)) / n
            Rect(r.left + p, r.top + p + i * (h + p), r.right - p, r.top + p + i * (h + p) + h)
        } else {
            val w = (r.width - p * (n + 1)) / n
            Rect(r.left + p + i * (w + p), r.top + p, r.left + p + i * (w + p) + w, r.bottom - p)
        }
        drawRect(if (i == 0) paper else chip.copy(alpha = 0.55f), c.topLeft, c.size)
    }
    // The page: a window with lines.
    val page = when (place) {
        TabBarPlace.BOTTOM -> Rect(p * 3, p * 3, size.width - p * 3, r.top - p * 2)
        TabBarPlace.TOP -> Rect(p * 3, r.bottom + p * 2, size.width - p * 3, size.height - p * 3)
        TabBarPlace.LEFT -> Rect(r.right + p * 2, p * 3, size.width - p * 3, size.height - p * 3)
        TabBarPlace.RIGHT -> Rect(p * 3, p * 3, r.left - p * 2, size.height - p * 3)
    }
    drawRect(paper, page.topLeft, page.size)
}

/** The tab bar's chips with names, coloured icons or one-colour icons. */
private fun DrawScope.drawTabShow(art: WizardArt.TabShow, paper: Color, ink: Color, band: Color, p: Float) {
    drawPixelRoundRect(band, radius = p * 3, step = p)
    val colors = listOf(Color(0xFFE85A4A), Color(0xFF3C88E0), Color(0xFF40B048), Color(0xFFE0A010))
    val n = 4
    val w = (size.width - p * (n + 1) * 2) / n
    val h = size.height - p * 8
    for (i in 0 until n) {
        val x = p * 2 + i * (w + p * 2)
        drawRect(paper, Offset(x, p * 4), Size(w, h))
        if (!art.icons) {
            drawRect(ink, Offset(x + w * 0.18f, p * 4 + h * 0.42f), Size(w * 0.64f, h * 0.16f))
        } else if (art.named) {
            // The icon, then a line for its name.
            val s = minOf(w * 0.3f, h * 0.5f)
            drawRect(if (art.plain) ink else colors[i], Offset(x + w * 0.1f, p * 4 + (h - s) / 2f), Size(s, s))
            drawRect(ink, Offset(x + w * 0.1f + s + w * 0.08f, p * 4 + h * 0.42f), Size(w * 0.82f - s - w * 0.08f, h * 0.16f))
        } else {
            val s = minOf(w, h) * 0.6f
            drawRect(if (art.plain) ink else colors[i], Offset(x + (w - s) / 2f, p * 4 + (h - s) / 2f), Size(s, s))
        }
    }
}

/** GAME COLORS: a few games' own colours side by side (FireRed's gold, Emerald's green, HeartGold's orange, Black's slate). */
private fun DrawScope.drawGameHues(p: Float) {
    val hues = listOf(Color(0xFFE0A81C), Color(0xFF2FA86A), Color(0xFFE8742C), Color(0xFF4A5868))
    val d = minOf(size.height * 0.8f, size.width / (hues.size + 1))
    val gap = (size.width - d * hues.size) / (hues.size + 1)
    hues.forEachIndexed { i, c ->
        val tl = Offset(gap + i * (d + gap), (size.height - d) / 2f)
        drawPixelRoundRect(c, radius = d / 2f, step = p, topLeft = tl, size = Size(d, d))
    }
}

/** The DONE page: each setting that changed, what it is now and what it was. */
@Composable
private fun ChangesList(wizard: CustomizeWizard, m: GbaTextMetrics, small: GbaTextMetrics) {
    val changes = wizard.changes()
    Spacer(Modifier.height(m.u * 4))
    if (changes.isEmpty()) {
        GbaText(tr("Nothing changed: the look is as it was."), OptionColors.muted, OptionColors.mutedShadow, small,
            maxLines = Int.MAX_VALUE, modifier = Modifier.padding(horizontal = m.u * 2))
        return
    }
    for (c in changes) {
        Row(Modifier.fillMaxWidth().padding(horizontal = m.u * 2, vertical = m.u), verticalAlignment = Alignment.CenterVertically) {
            GbaText(tr(c.label), OptionColors.label, OptionColors.labelShadow, m, modifier = Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                GbaText(tr(c.now), OptionColors.value, OptionColors.valueShadow, m)
                GbaText(tr("WAS {0}", tr(c.was)), OptionColors.muted, OptionColors.mutedShadow, small)
            }
        }
    }
}

/** The preview inside a window frame (one screen): a tap opens FULL VIEW. */
@Composable
private fun PreviewFrame(wizard: CustomizeWizard, m: GbaTextMetrics, modifier: Modifier, preview: @Composable (Modifier, Boolean) -> Unit) {
    OptionListWindow(m, modifier) {
        Box(Modifier.fillMaxSize().clipToBounds()) {
            preview(Modifier.fillMaxSize(), true)
            // The preview shows, it doesn't play: a tap anywhere is FULL VIEW (the companion's own buttons stay asleep).
            Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                wizard.fullPreview = true
            }.focusProperties { canFocus = false })
        }
    }
}

/** FULL VIEW: the preview on the whole screen, the step's first question as a row of buttons under it, and CLOSE. */
@Composable
private fun FullPreview(wizard: CustomizeWizard, m: GbaTextMetrics, small: GbaTextMetrics, preview: @Composable (Modifier, Boolean) -> Unit) {
    Column(Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF101318)) }) {
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            preview(Modifier.fillMaxSize(), false)
            Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                wizard.fullPreview = false
            }.focusProperties { canFocus = false })
        }
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(m.u * 3), horizontalArrangement = Arrangement.spacedBy(m.u * 3), verticalAlignment = Alignment.CenterVertically) {
                val q = WizardChoices.of(wizard.step, wizard).firstOrNull()
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(m.u * 3)) {
                    q?.choices?.forEach { c ->
                        OptionButton(tr(c.label), m, onClick = { wizard.pick(c) }, emphasis = c.isOn, modifier = Modifier.height(m.rowHeight * 1.2f))
                    }
                }
                OptionButton(tk("CLOSE"), m, onClick = { wizard.fullPreview = false }, modifier = Modifier.height(m.rowHeight * 1.2f))
            }
        }
    }
}

// ---- the preview ---------------------------------------------------------------------------------------------------

/** Where the preview's spotlit parts are on screen (window pixels), as they report themselves ([wizardTarget]). */
class WizardTargets {
    var rects by mutableStateOf<Map<WizardFocus, Rect>>(emptyMap())
        private set

    fun report(focus: WizardFocus, r: Rect) {
        if (rects[focus] != r) rects = rects + (focus to r)
    }
}

/** Set only inside CUSTOMIZE's preview: the companion's parts a step spotlights say where they are. */
val LocalWizardTargets = staticCompositionLocalOf<WizardTargets?> { null }

/** This part is [focus] for CUSTOMIZE's spotlight; nothing outside the preview. */
fun Modifier.wizardTarget(focus: WizardFocus): Modifier = composed {
    val targets = LocalWizardTargets.current
    if (targets == null) this else onGloballyPositioned { targets.report(focus, it.boundsInWindow()) }
}

/**
 * CUSTOMIZE's preview: the real companion over [snapshot] (the invented save, or the game's own in a game), opened on the
 * step's tab ([WizardStep.previewTab]). After each pick the part the step changes blinks in a frame, and with [zoom] (a small
 * preview, one screen) the preview leans in on it for a moment. It doesn't take the D-pad: the wizard's tiles do.
 */
@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun CustomizePreview(
    wizard: CustomizeWizard,
    snapshot: SnapshotView,
    modifier: Modifier = Modifier,
    zoom: Boolean = false,
    itemNames: ((Int) -> String?)? = null,
) {
    val targets = remember { WizardTargets() }
    var box by remember { mutableStateOf(Rect.Zero) }
    val step = wizard.step
    val glow = remember { Animatable(0f) }
    val lean = remember { Animatable(1f) }
    // The target as it is unzoomed: what the lean is aimed at (measured while zoomed, it would chase itself).
    var aim by remember { mutableStateOf<Rect?>(null) }
    val target = targets.rects[step.focus]?.takeIf { step.focus != WizardFocus.WHOLE }
    if (lean.value == 1f && target != null && target != aim) aim = target
    LaunchedEffect(wizard.pulse, step) {
        if (step.focus == WizardFocus.WHOLE) { glow.snapTo(0f); lean.snapTo(1f); return@LaunchedEffect }
        // Laid out first (a new tab, a moved bar), then the blink.
        delay(120)
        if (com.pokedaisy.app.companion.ReduceMotion.still) { glow.snapTo(1f); return@LaunchedEffect }
        val lens = aim?.let { a ->
            kotlin.math.floor(minOf(2f, box.width * 0.9f / a.width, box.height * 0.9f / a.height)).coerceAtLeast(1f)
        } ?: 1f
        if (zoom && lens > 1f) lean.animateTo(lens, tween(320))
        repeat(2) {
            glow.animateTo(1f, tween(220))
            glow.animateTo(0.25f, tween(300))
        }
        glow.animateTo(1f, tween(220))
        delay(700)
        if (lean.value != 1f) lean.animateTo(1f, tween(320))
        glow.animateTo(0f, tween(400))
    }
    val ring = AppColors.focusRing
    Box(modifier.clipToBounds().onGloballyPositioned { box = it.boundsInWindow() }
        .focusProperties { enter = { FocusRequester.Cancel } }.focusGroup()) {
        val a = aim
        Box(Modifier.fillMaxSize().graphicsLayer {
            val s = lean.value
            scaleX = s; scaleY = s
            transformOrigin = if (a != null && box.width > 0f) TransformOrigin(
                ((a.center.x - box.left) / box.width).coerceIn(0f, 1f), ((a.center.y - box.top) / box.height).coerceIn(0f, 1f),
            ) else TransformOrigin.Center
        }) {
            // The preview's own pages never take BACK or a pop-up's place: the wizard's do.
            CompositionLocalProvider(
                LocalWizardTargets provides targets, LocalItemNames provides itemNames,
                LocalCompanionBack provides null, LocalOverlayStack provides null,
            ) {
                if (step == WizardStep.BATTLE) {
                    // No battle in the invented save (or the game, paused on the field): the battle screen as it looks.
                    BattleStylePreview(wizard.battleStyle, Modifier.fillMaxSize())
                } else if (step == WizardStep.LIBRARY) {
                    // The library itself, in small: its LIBRARY VIEW and MENU BAR as picked.
                    LibraryMiniPreview(wizard.libraryLayout, Modifier.fillMaxSize())
                } else key(step.previewTab, step.previewMon, wizard.companionTabs) {
                    val settings = remember(wizard) { PreviewSettings(wizard) }
                    CompanionScreen(snapshot, settings = settings, initialTab = step.previewTab, initialMonIndex = step.previewMon)
                }
            }
        }
        // The spotlight: a frame round the part, drawn over the (possibly leaning) preview where the part is now.
        val t = target
        if (t != null) Canvas(Modifier.fillMaxSize()) {
            val g = glow.value
            if (g <= 0f) return@Canvas
            val w = 3.dp.toPx()
            val pad = 2.dp.toPx()
            val r = Rect(t.left - box.left - pad, t.top - box.top - pad, t.right - box.left + pad, t.bottom - box.top + pad)
            val tl = Offset(r.left.coerceAtLeast(w / 2), r.top.coerceAtLeast(w / 2))
            val br = Offset(r.right.coerceAtMost(size.width - w / 2), r.bottom.coerceAtMost(size.height - w / 2))
            drawRect(ring.copy(alpha = g), tl, Size(br.x - tl.x, br.y - tl.y), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
        }
    }
}

/** The preview companion's settings: the defaults (over a store of its own, kept in memory), but HOME's cards and BATTLE STYLE
 * as the wizard has them; nothing acts. */
private class PreviewSettings(private val wizard: CustomizeWizard) :
    com.pokedaisy.app.companion.CompanionSettings,
    com.pokedaisy.app.companion.StoredCompanionSettings by com.pokedaisy.app.companion.PrefsCompanionSettings(com.pokedaisy.app.Prefs(MemoryStore())) {
    override val homeCards get() = wizard.homeCards
    override val battleStyle get() = wizard.battleStyle
    override val companionTabs get() = wizard.companionTabs
    override val homeShortcuts get() = wizard.homeShortcuts
    override val gameName get() = ""
    override val romFileName get() = ""
    override fun gbaControlBindings(): Map<com.pokedaisy.app.GbaControls.Btn, List<String>> = emptyMap()
    override fun setGbaControlBinding(btn: com.pokedaisy.app.GbaControls.Btn, keyName: String) {}
    override fun hotkeyBindings(): Map<com.pokedaisy.app.Hotkeys.Action, List<String>> = emptyMap()
    override fun setHotkeyBinding(action: com.pokedaisy.app.Hotkeys.Action, keyNames: List<String>?, takeFrom: List<com.pokedaisy.app.Hotkeys.Action>) {}
    override fun restartGame() {}
    override fun closeGame() {}
}

/** Prefs kept in memory only (the preview's). */
private class MemoryStore : com.pokedaisy.app.companion.PreferenceStore {
    private val values = mutableMapOf<String, Any?>()
    override fun contains(key: String) = values.containsKey(key)
    override fun getBoolean(key: String, default: Boolean) = values[key] as? Boolean ?: default
    override fun getInt(key: String, default: Int) = values[key] as? Int ?: default
    override fun getLong(key: String, default: Long) = values[key] as? Long ?: default
    override fun getFloat(key: String, default: Float) = values[key] as? Float ?: default
    override fun getString(key: String, default: String?) = values[key] as? String ?: default
    override fun write(values: Map<String, Any?>) {
        for ((key, value) in values) if (value == null) this.values.remove(key) else this.values[key] = value
    }
}
