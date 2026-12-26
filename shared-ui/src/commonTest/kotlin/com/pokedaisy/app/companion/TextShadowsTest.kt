package com.pokedaisy.app.companion

import androidx.compose.ui.graphics.Color
import com.pokedaisy.app.companion.ui.textShadowsRow
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TextShadowsTest {
    @BeforeTest @AfterTest fun asShipped() {
        FlaggedFeatures.accessibility = false
        TextShadows.onChange = null
        TextShadows.on = true
    }

    @Test fun offTakesTheShadowAndOnGivesItBack() {
        FlaggedFeatures.accessibility = true
        assertEquals(Color.Red, TextShadows.of(Color.Red))
        TextShadows.set(false)
        assertEquals(Color.Transparent, TextShadows.of(Color.Red))
        TextShadows.set(true)
        assertEquals(Color.Red, TextShadows.of(Color.Red))
    }

    @Test fun theRowTurnsThemOffAndTheChoiceIsKept() {
        FlaggedFeatures.accessibility = true
        var kept: Boolean? = null
        var changes = 0
        TextShadows.onChange = { kept = it }
        val row = textShadowsRow { changes++ }!!
        assertEquals("ON", row.value)
        row.onClick()
        assertEquals(false, kept)
        assertEquals(1, changes)
        assertTrue(TextShadows.off)
        assertEquals("OFF", textShadowsRow {}!!.value)
    }

    @Test fun aPaleTagTurnsBlackOnlyWithoutItsShadow() {
        val pale = Color(0xFFB8B8D0)
        val deep = Color(0xFF9068D0)
        assertEquals(Color.White, TextShadows.ink(Color.White, pale))
        FlaggedFeatures.accessibility = true
        TextShadows.set(false)
        assertEquals(Color.Black, TextShadows.ink(Color.White, pale))
        assertEquals(Color.White, TextShadows.ink(Color.White, deep))
    }

    @Test fun withoutItsFlagNothingChanges() {
        TextShadows.on = false
        assertFalse(TextShadows.off)
        assertNull(textShadowsRow {})
    }
}
