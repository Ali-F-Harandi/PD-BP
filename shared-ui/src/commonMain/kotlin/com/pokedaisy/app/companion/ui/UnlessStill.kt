package com.pokedaisy.app.companion.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import com.pokedaisy.app.companion.ReduceMotion

/** This transition, or none at all while the app holds still ([ReduceMotion.still]). */
fun EnterTransition.unlessStill(): EnterTransition = if (ReduceMotion.still) EnterTransition.None else this
fun ExitTransition.unlessStill(): ExitTransition = if (ReduceMotion.still) ExitTransition.None else this
fun ContentTransform.unlessStill(): ContentTransform =
    if (ReduceMotion.still) EnterTransition.None togetherWith ExitTransition.None else this

/** This animation, or none while the app holds still: for something that slides, grows or turns. */
fun <T> androidx.compose.animation.core.FiniteAnimationSpec<T>.unlessStill(): androidx.compose.animation.core.FiniteAnimationSpec<T> =
    if (com.pokedaisy.app.companion.ReduceMotion.still) androidx.compose.animation.core.snap() else this
