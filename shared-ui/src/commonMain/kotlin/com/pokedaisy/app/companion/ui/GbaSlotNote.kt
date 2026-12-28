package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.i18n.tr

/** A game's file name under its name in GBA SLOT's list, when another one in it has the same name (two revisions); else null. */
fun gbaSlotFile(name: String, file: String, names: List<String>): String? = file.takeIf { names.count { it == name } > 1 }

/** The words above GBA SLOT's games in the library ([none]: there are no games to pick). */
fun gbaSlotNote(none: Boolean): String =
    if (none) tr("No GBA game for it here: FireRed, LeafGreen, Ruby, Sapphire or Emerald, in the DS game's language")
    else tr("The GBA game in the DS's second slot, from the game's next start. Moving Pokémon over from the DS game's menu takes them out of the GBA game's save (a backup is kept).")
