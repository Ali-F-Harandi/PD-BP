package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pokedaisy.app.companion.ui.theme.FontSource
import kotlin.test.*
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.posix.getenv

/**
 * [GbaText]'s shadow and its text keep their own colours on iOS, with the same word on several labels and colours changing in
 * place. Without [GbaShadowLayout.apart] about half of these come out in one colour (TOOLS all shadow, OFF all text).
 */
class GbaTextColorTest {
    @OptIn(ExperimentalForeignApi::class)
    private object Fonts : FontSource {
        private val assets = assertNotNull(getenv("PK_SHADER_DIR")?.toKString(), "PK_SHADER_DIR not set") + "/../fonts"
        private val family by lazy {
            FontFamily(listOf("PixelSmall", "PixelOperator", "PixelMplusJP").map { name ->
                Font(name, FileSystem.SYSTEM.read("$assets/$name.ttf".toPath()) { readByteArray() })
            })
        }
        override fun pixel() = family
        override fun reading() = family
        override fun game(file: Path): FontFamily? = null
    }

    private var apartBefore = false
    @BeforeTest fun setUp() { FontSource.current = Fonts; apartBefore = GbaShadowLayout.apart; GbaShadowLayout.apart = true }
    @AfterTest fun tearDown() { GbaShadowLayout.apart = apartBefore }

    @Test fun aWordOnSeveralLabelsKeepsTextAndShadowColors() = check { text, color, shadow ->
        GbaText(text, color, shadow, rememberGbaTextMetrics())
    }

    /** The battle buttons' outlined letters (a stroke under a fill). */
    @Test fun outlinedWordsKeepBothColors() {
        check { text, color, outline -> XyText(text, 60f, color, outline, 6f) }
    }

    /** GEN 5's plates: an outline drawn many times under a gradient. */
    @Test fun wordsUnderAGradientKeepTheirOutline() = check { text, color, outline ->
        val layout = rememberTextMeasurer().measure(text, TextStyle(fontFamily = Fonts.pixel(), fontSize = 16.sp))
        val under = layout.ownColor(outline); val over = layout.ownColor(color)
        Spacer(Modifier.size(180.dp, 30.dp).drawBehind {
            for (dx in 0..2) for (dy in 0..2) drawText(under, outline, Offset(dx * 3f, dy * 3f))
            drawText(over, Brush.verticalGradient(listOf(color, color)), Offset(3f, 3f))
        })
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun check(label: @Composable (String, Color, Color) -> Unit) {
        val black = Color(0xFF202020); val pale = Color(0xFFD0D0E0); val red = Color(0xFFD00000); val gold = Color(0xFFE0A060)
        val all = setOf(black, pale, red, gold)
        val wrong = ArrayList<String>()
        repeat(5) { s ->
            val swap = mutableIntStateOf(0)
            val scene = ImageComposeScene(600, 120 * 12, Density(3f)) {
                Column {
                    for (i in 0 until 12) Box(Modifier.height(40.dp)) {
                        val r = (i + swap.intValue) % 2 == 0
                        label("LABEL ${s * 4 + i / 3}", if (r) black else red, if (r) pale else gold)
                    }
                }
            }
            repeat(4) { f ->
                swap.intValue = f
                Snapshot.sendApplyNotifications()
                val map = scene.render(f * 16_000_000L).toComposeImageBitmap().toPixelMap()
                for (i in 0 until 12) {
                    val got = HashSet<Color>()
                    for (y in i * 120 until i * 120 + 120) for (x in 0 until 600) map[x, y].let { if (it in all) got += it }
                    if (got != if ((i + f) % 2 == 0) setOf(black, pale) else setOf(red, gold)) wrong += "scene $s frame $f label $i"
                }
            }
            scene.close()
        }
        assertEquals(emptyList(), wrong, "${wrong.size} of 240 labels")
    }
}
