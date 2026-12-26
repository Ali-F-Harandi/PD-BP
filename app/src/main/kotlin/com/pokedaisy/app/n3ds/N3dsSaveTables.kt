package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.save.Gen6GameData
import com.pokedaisy.app.companion.data.save.Gen6Layout
import com.pokedaisy.app.companion.data.save.Gen6SaveData
import com.pokedaisy.app.companion.data.save.Gen6SaveEditor
import com.pokedaisy.app.companion.data.save.Gen6SaveFile
import com.pokedaisy.app.companion.i18n.tr
import java.io.File

/** What the SAVE EDITOR needs from a 3DS cart for its save ([Gen6GameData]): the names, records and moves the companion reads too. */
object N3dsSaveTables {
    /** The carts whose saves open. X / Y Legacy's have X's layout too, but no save of one has been checked yet. */
    fun layoutFor(titleId: Long): Gen6Layout? = when (titleId) {
        N3dsCart.POKEMON_X_USA, N3dsCart.POKEMON_Y_USA -> Gen6Layout.XY
        N3dsCart.POKEMON_OR_USA, N3dsCart.POKEMON_AS_USA -> Gen6Layout.ORAS
        N3dsCart.POKEMON_SUN_USA, N3dsCart.POKEMON_MOON_USA -> Gen6Layout.SM
        N3dsCart.POKEMON_ULTRA_SUN, N3dsCart.POKEMON_ULTRA_MOON -> Gen6Layout.USUM
        else -> null
    }

    /** [language]: the save's, for the names (0 = English). Null when the cart can't be read. Blocking. */
    fun read(cart: File, titleId: Long, language: Int = 0): Gen6GameData? {
        val save = layoutFor(titleId) ?: return null
        val layout = N3dsLayout.forTitle(titleId)
        val text = Gen6Text.load(cart, if (language == 0) 2 else language, layout) ?: return null
        val info = Gen6Personal.info(cart, layout) ?: return null
        val moves = Gen6Moves.load(cart, layout) ?: return null
        val items = Gen6Items.load(cart, layout) ?: return null
        val code = Gen6Code.load(cart, layout, items.size, Gen6Icons.itemIconCount(cart, layout))
        val machines = code?.machines.orEmpty()
        return Gen6GameData(
            layout = save, species = text.species, moveNames = text.moves, items = text.items, abilityNames = text.abilities,
            personal = info.map {
                com.pokedaisy.app.companion.data.save.Gen6Personal(it.stats, it.genderRatio, it.growth, it.abilities, it.formStats, it.formCount, it.machines, it.friendship)
            },
            levelUp = Gen6Dex.levelUp(cart, layout)?.map { l -> l.map { it.level to it.move } }.orEmpty(),
            evolutions = Gen6Dex.evolutions(cart, layout)?.map { l -> l.map { Gen6GameData.Evolution(it.method, it.argument, it.species, it.form) } }.orEmpty(),
            movePp = IntArray(moves.size) { moves[it].pp },
            machineMoves = machines, machineItems = machines.indices.map(Gen6Code::machineItem),
            itemPockets = IntArray(items.size) { items[it].pocket },
            formRows = code?.dexForms.orEmpty(),
            family = com.pokedaisy.app.companion.data.save.RETAIL,
        )
    }

    /** [bytes], the save of [cart], ready for the save tools ([Gen6SaveEditor]), or why not (a String). Blocking. */
    fun open(cart: File, titleId: Long, bytes: ByteArray): Any {
        val file = when (val p = Gen6SaveFile.parse(bytes)) {
            is Gen6SaveFile.Parsed.Failed -> return p.reason
            is Gen6SaveFile.Parsed.Ok -> p.save
        }
        // Names in the language the save is played in, as the games write a Pokemon's own.
        val language = file.bytes[file.layout.trainer + file.layout.languageAt].toInt() and 0xFF
        val game = runCatching { read(cart, titleId, language) }.getOrNull()
            ?: return tr("Can't read the game {0}", cart.path)
        val why = if (file.layout != game.layout) "another game's" else Gen6SaveData(game, file.bytes).mismatch()
        if (why != null) return tr("This save doesn't look like a {0} save ({1}), so it's left alone.", game.layout.label, why)
        return Gen6SaveEditor(file, game)
    }
}
