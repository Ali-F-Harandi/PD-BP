package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.lazy.LazyListState
import org.junit.Assert.assertEquals
import org.junit.Test

/** The DEX's open entry and its form: which page a link, a step and Back show. */
class DexUiStateTest {
    private val ui = DexUiState(LazyListState())

    @Test
    fun `a link opens its form, another entry its own species`() {
        ui.openForm(20, 957)
        assertEquals(20 to 957, ui.open to ui.form)
        ui.open = 21
        assertEquals(21 to 0, ui.open to ui.form)
        // The same number from the list: its own species again.
        ui.openForm(20, 957)
        ui.open = 20
        assertEquals(20 to 0, ui.open to ui.form)
    }

    @Test
    fun `closing keeps the form for the page animating out`() {
        ui.openForm(20, 957)
        ui.open = null
        assertEquals(null to 957, ui.open to ui.form)
        ui.open = 152
        assertEquals(0, ui.form)
    }
}
