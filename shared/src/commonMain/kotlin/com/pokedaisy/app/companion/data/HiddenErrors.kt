package com.pokedaisy.app.companion.data

import com.pokedaisy.app.diag.Trail

/**
 * This package's [runCatching]: Kotlin's own (a package's function wins over the default import), but with the detailed log
 * on ([Trail]) what it catches is written down. The app carries on from these errors without a word, and the log of a bug
 * report had no sign of them.
 */
internal inline fun <R> runCatching(block: () -> R): Result<R> =
    try { Result.success(block()) } catch (e: Throwable) { Trail.hidden(e); Result.failure(e) }
