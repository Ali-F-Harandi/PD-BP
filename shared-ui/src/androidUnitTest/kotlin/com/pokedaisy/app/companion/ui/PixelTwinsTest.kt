package com.pokedaisy.app.companion.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** VIEW MODERN shows no pixel icon: each of our drawings has a smooth twin ([ModernGlyph.forPixel], [ModernArt]). */
class PixelTwinsTest {
    /** Drawn their own way in MODERN where they're used (the sites' marks), or by hand on the AREA map ([ModernArt.marker]). */
    private val ownWay = setOf("coffee", "kofi", "patreon", "discord", "github", "itemBall", "hiddenItem")

    @Suppress("UNCHECKED_CAST")
    private fun drawings(o: Any): Map<String, List<String>> = o.javaClass.declaredFields.onEach { it.isAccessible = true }
        .mapNotNull { f ->
            when (val v = f.get(o)) {
                is List<*> -> if (v.isNotEmpty() && v.all { it is String }) f.name to v as List<String> else null
                is TabIcons.TabIcon -> f.name to v.bitmap
                else -> null
            }
        }.toMap()

    @Test fun everyPixelIconHasASmoothTwin() {
        val all = drawings(PixelIcons)
        assertTrue(all.size > 40, "only found ${all.keys}")
        assertEquals(emptyList<String>(), all.filter { (n, b) -> n !in ownWay && !ModernArt.hasTwin(b) }.keys.sorted())
    }

    @Test fun everyTabIconHasASmoothTwin() {
        assertEquals(emptyList<String>(), TabIcons.IDS.filter { TabIcons.forTab(it)?.bitmap?.let(ModernArt::hasTwin) != true })
        val tabs = drawings(TabIcons).filterKeys { it != "IDS" }
        assertEquals(emptyList<String>(), tabs.filterValues { !ModernArt.hasTwin(it) }.keys.sorted())
    }
}
