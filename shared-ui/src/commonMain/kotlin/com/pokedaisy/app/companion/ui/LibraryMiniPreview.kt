package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.LibraryActions
import com.pokedaisy.app.companion.LibraryLayout
import com.pokedaisy.app.companion.LibrarySection
import com.pokedaisy.app.companion.data.LibraryView
import com.pokedaisy.app.companion.data.RomCategory

/**
 * CUSTOMIZE's LIBRARY step on the preview screen (the user's call, 2026-11-29): the library in small, in the LIBRARY VIEW and
 * MENU BAR picked, over invented games (never a real game's name or art). It's the real [LibraryScreen] laid out at a
 * phone's landscape size and scaled to fit; nothing in it acts.
 */
@Composable
fun LibraryMiniPreview(layout: LibraryLayout, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        AppBackdrop()
        // A screen in small: the page framed, a margin round it.
        val scale = minOf((maxWidth.value - 2 * MARGIN) / PAGE_W, (maxHeight.value - 2 * MARGIN) / PAGE_H)
        val frame = OptionColors.headerFill
        Box(Modifier.requiredSize((PAGE_W * scale).dp, (PAGE_H * scale).dp)
            .drawWithContent {
                drawContent()
                drawRoundRect(frame, cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
            }
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))) {
            Box(
                Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(PAGE_W.dp, PAGE_H.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) },
            ) {
                AppBackdrop(logos = true)
                val m = rememberGbaTextMetrics()
                val small = rememberGbaTextMetrics(1f)
                val state = remember(layout) {
                    LibraryPresentation(
                        games = GAMES, grid = layout == LibraryLayout.GRID, section = LibrarySection.GAMES,
                        views = VIEWS, view = LibraryView.ALL,
                        counts = VIEWS.associateWith { v ->
                            GAMES.count { (g, c) ->
                                when (v) {
                                    LibraryView.FAVORITES -> g.favorite
                                    LibraryView.RECENT -> g.hasSave
                                    else -> v.platform == null || c == v.platform
                                }
                            }
                        },
                        hasCatalog = true, query = "", emptyText = "", layout = layout,
                    )
                }
                val showcase = remember {
                    LibraryShowcase<Pair<LibraryGame, RomCategory>>(
                        game = { it.first }, shape = { it.second }, cover = { null }, play = {}, menu = { _, _, _ -> },
                        facts = { listOf(it.second.label) },
                    )
                }
                CompositionLocalProvider(LocalKeyDriven provides true) {
                    LibraryScreen(state, NO_ACTIONS, m, small, key = { it.first.id }, showcase = showcase) { (game, category), _ ->
                        val cover = @Composable { mod: Modifier -> LibraryCover(null, category, m, mod) }
                        if (state.grid) LibraryRomTile(game, m, small, onClick = {}, cover = cover, menu = {})
                        else LibraryRomRow(game, m, small, path = null, onClick = {}, cover = cover, menu = {})
                    }
                }
            }
        }
        // Over it all: taps are the preview's, never a card's.
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) {})
    }
}

private const val PAGE_W = 960f
private const val PAGE_H = 540f
private const val MARGIN = 16f

private val VIEWS = listOf(LibraryView.ALL, LibraryView.FAVORITES, LibraryView.RECENT, LibraryView.GBA, LibraryView.DS)

// Invented games (the website's creatures' names), never a real one's.
private val GAMES: List<Pair<LibraryGame, RomCategory>> = listOf(
    LibraryGame("daisy-quest", "Daisy Quest", playing = true, hasSave = true, favorite = true) to RomCategory.GBA,
    LibraryGame("emberpup-red", "Emberpup Red", hasSave = true) to RomCategory.GBA,
    LibraryGame("bubblefin-blue", "Bubblefin Blue", isNew = true) to RomCategory.NDS,
    LibraryGame("voltmouse-gold", "Voltmouse Gold", hasSave = true) to RomCategory.GBC,
    LibraryGame("pebblon-crystal", "Pebblon Crystal") to RomCategory.GB,
    LibraryGame("wisplet-night", "Wisplet Night") to RomCategory.NDS,
)

private val NO_ACTIONS = LibraryActions(
    add = {}, refresh = {}, search = {}, sort = {}, toggleGrid = {}, help = {}, query = {}, view = {}, section = {},
)
