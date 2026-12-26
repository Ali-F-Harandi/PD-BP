package com.pokedaisy.app.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import com.pokedaisy.app.CompanionShaders
import com.pokedaisy.app.companion.ScreenFilter
import org.jetbrains.skia.impl.use
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import platform.Foundation.NSLog

/** Skia transport for the same premultiplied UI shader Android runs through RuntimeShader. */
internal object IosCompanionEffects {
    private val programs = HashMap<Pair<Boolean, ScreenFilter>, RuntimeEffect?>()

    private fun programFor(colors: Boolean, filter: ScreenFilter): RuntimeEffect? =
        programs.getOrPut(colors to filter) {
            runCatching { RuntimeEffect.makeForShader(CompanionShaders.sourceFor(colors, filter)) }
                .onFailure { NSLog("PokeDaisy: companion shader failed: %@", it.message) }.getOrNull()
        }

    fun imageFilter(settings: CompanionShaders.Settings, cell: Float): ImageFilter? {
        if (!settings.active) return null
        val effect = programFor(settings.colors, settings.filter) ?: return null
        return RuntimeShaderBuilder(effect).use { builder ->
            if (settings.filter != ScreenFilter.NONE) builder.uniform("uUnit", cell)
            if (settings.filter == ScreenFilter.LCD || settings.filter == ScreenFilter.LCD_PAPER) {
                builder.uniform("uGrid", settings.gridX, settings.gridY)
            }
            ImageFilter.makeRuntimeShader(builder, "content", null)
        }
    }

    @Composable
    fun effect(settings: CompanionShaders.Settings, cell: Float): RenderEffect? = remember(settings, cell) {
        imageFilter(settings, cell)?.asComposeRenderEffect()
    }
}
