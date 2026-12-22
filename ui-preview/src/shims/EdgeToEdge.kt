package com.pokedaisy.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.ui.LocalEdgeInsets

/** Stand-in for the app's EdgeToEdge: no system bar, but in a shot that asks for one along the bottom ([previewBar]). */
internal fun ComponentActivity.edgeToEdge() {}

var previewBar: Dp = 0.dp

@Composable
internal fun ComponentActivity.EdgePage(inside: Boolean = false, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalEdgeInsets provides PaddingValues(bottom = if (inside) 0.dp else previewBar)) { content() }
