package com.pokedaisy.app.companion.data

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A game's own item names ([ownItemName]: a 3DS or a PC game's) win over the GBA tables, where the same id is another item. */
class OwnItemNameTest {
    @AfterTest fun off() { ownItemName = null }

    @Test fun theRunningGamesNameWins() {
        val shared = itemName(155)
        ownItemName = { id -> if (id == 155) "Oran Berry" else if (id == 156) "" else null }
        assertEquals("Oran Berry", itemName(155))
        ownItemName = { "" }
        assertEquals(shared, itemName(155))
    }
}
