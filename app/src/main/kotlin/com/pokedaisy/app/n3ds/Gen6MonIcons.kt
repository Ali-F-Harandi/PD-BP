package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.RomArt
import java.io.File

/** A 3DS cart's party icons for the save tools, each decoded as it's asked for: nothing is written, unlike [Gen6Icons.extractTo]. */
class Gen6MonIcons private constructor(private val files: List<ByteArray>, private val layout: N3dsLayout) {
    /** [species]' icon in its form [form] as a party-slot sheet, or null: an egg's isn't known, so it shows as the tools show
     * one without. A form with no icon of its own is drawn as the first. */
    fun get(species: Int, egg: Boolean, form: Int = 0, female: Boolean = false): RomArt.Image? {
        if (egg) return null
        val file = (layout.iconIndex(species, form, female) ?: layout.iconIndex(species, 0, false))?.let(files::getOrNull) ?: return null
        return (if (layout.iconsGen7) Gen6Icons.decode7(file) else Gen6Icons.decode(file))?.let(Gen6Icons::sheet)
    }

    companion object {
        /** Null when the cart can't be read that far. Blocking. */
        fun open(cart: File, layout: N3dsLayout): Gen6MonIcons? = runCatching {
            RomFs(cart).use { it.read(layout.iconPath) }?.let { Gen6MonIcons(Gen6Text.garcFiles(it), layout) }
        }.getOrNull()
    }
}
