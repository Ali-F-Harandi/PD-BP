package com.pokedaisy.app.companion.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.pokedaisy.app.companion.LightCompanion
import com.pokedaisy.app.companion.LightCompanionMode
import com.pokedaisy.app.companion.FlaggedFeatures
import com.pokedaisy.app.companion.ReduceMotion
import com.pokedaisy.app.companion.ReduceMotionMode
import com.pokedaisy.app.companion.ui.CompanionTweaks
import com.pokedaisy.app.companion.ui.OptionColors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HighContrastTest {
    @AfterTest fun back() {
        HighContrast.override = null
        DarkMode.override = null
        AppViews.setting = AppView.DEFAULT
        FlaggedFeatures.accessibility = false
        ReduceMotion.mode = ReduceMotionMode.AUTO
        ReduceMotion.system = false
        LightCompanion.mode = LightCompanionMode.AUTO
    }

    private fun contrast(a: Color, on: Color): Float {
        val x = a.compositeOver(on).luminance() + 0.05f
        val y = on.luminance() + 0.05f
        return if (x > y) x / y else y / x
    }

    private fun looks(check: (String) -> Unit) {
        HighContrast.override = true
        for (view in AppView.entries) for (dark in listOf(false, true)) {
            AppViews.setting = view
            DarkMode.override = dark
            check("$view ${if (dark) "dark" else "light"}")
        }
    }

    /** WCAG AAA, 7:1, for every colour of text on everything it's written on. */
    @Test fun textReads() = looks { look ->
        val o = OptionColors
        val style = o.style!!
        fun text(name: String, c: Color, on: Color) = contrast(c, on).let { assertTrue(it >= 7f, "$look $name: $it") }
        for ((where, fill) in mapOf("list" to o.listFill, "title" to o.titleFill, "stripe" to o.rowStripe, "row" to o.rowSelected, "well" to o.well,
            "tab" to o.tabIdleFill, "open tab" to o.tabSelectedFill, "focused" to o.run { AppColors.focusRing.copy(alpha = 0.12f).compositeOver(listFill) })) {
            text("label on $where", o.label, fill)
            text("value on $where", o.value, fill)
            text("title on $where", o.titleText, fill)
        }
        for ((where, fill) in mapOf("list" to o.listFill, "title" to o.titleFill, "stripe" to o.rowStripe, "row" to o.rowSelected)) {
            text("muted on $where", o.muted, fill)
            text("success on $where", o.success, fill)
            text("field move on $where", o.fieldMove, fill)
        }
        text("header", o.headerText, o.headerFill)
        text("section", style.sectionText, style.sectionFill)
        text("foe band", style.sectionText, o.foeBand!!)
        text("foe ink", o.foeInk!!, o.listFill)
        text("hint", o.hintText, o.hintBar)
        text("group", o.groupTitleText, o.listFill)
        text("badge", o.badgeText, o.value)
        text("new badge", o.badgeText, o.newBadge)
        text("backdrop", o.onBackdrop, o.titleFill)
        text("reading", o.readingText, o.readingPaper)
        text("reading muted", o.readingMuted, o.readingPaper)
        text("reading link", o.readingLink, o.readingPaper)
        text("reading code", o.readingText, o.readingCode)
        text("reading mark", o.readingText, o.readingMark)
        for (key in listOf(style.button!!, style.tab!!, style.tabOpen!!)) { text("key", key.text, key.face); text("key low", key.text, key.low) }
        for (cells in listOf(style.cells!!, style.foeCells!!)) {
            text("cell", o.label, cells.a); text("cell b", o.label, cells.b); text("cell value", o.value, cells.b); text("cell head", cells.headText, cells.head)
        }
    }

    /** 3:1 for the lines that say where something is, the cursor's ring above all. */
    @Test fun linesShow() = looks { look ->
        val o = OptionColors
        val style = o.style!!
        fun line(name: String, c: Color, on: Color) = contrast(c, on).let { assertTrue(it >= 3f, "$look $name: $it") }
        line("list frame", o.listLayers.first().first, o.listFill)
        line("title frame", o.titleLayers.first().first, o.titleFill)
        line("divider", o.divider, o.listFill)
        line("separator", style.separatorDark, o.listFill)
        line("ring on paper", AppColors.focusRing, o.listFill)
        line("ring on the row", AppColors.focusRing, o.rowSelected)
        line("ring on a line", AppColors.focusRing, if (o.dark) Color.Black else o.frameDark)
        for (key in listOf(style.button!!, style.tab!!)) line("key", key.outline, key.face)
        line("cells", style.cells!!.line, style.cells!!.a)
        line("foe cells", style.foeCells!!.line, style.foeCells!!.a)
        assertEquals(0f, o.labelShadow.alpha)
    }

    @Test fun offWithItsFlag() {
        HighContrast.setting = true
        assertFalse(HighContrast.on)
        FlaggedFeatures.accessibility = true
        assertTrue(HighContrast.on)
        HighContrast.setting = false
        assertFalse(HighContrast.on)
    }

    @Test fun motionFollowsTheDeviceUntilPicked() {
        // Another test's startup may have left its store there.
        ReduceMotion.onChange = null
        ReduceMotion.system = true
        LightCompanion.mode = LightCompanionMode.OFF
        assertFalse(ReduceMotion.on)
        assertTrue(CompanionTweaks[CompanionTweaks.Tweak.TAB_ANIMATIONS])
        FlaggedFeatures.accessibility = true
        assertTrue(ReduceMotion.on)
        assertFalse(CompanionTweaks[CompanionTweaks.Tweak.TAB_ANIMATIONS])
        assertTrue(CompanionTweaks[CompanionTweaks.Tweak.JUMP_TO_BATTLE])
        ReduceMotion.set(ReduceMotionMode.OFF)
        assertFalse(ReduceMotion.still)
        ReduceMotion.system = false
        ReduceMotion.set(ReduceMotionMode.ON)
        assertTrue(ReduceMotion.still)
    }
}
