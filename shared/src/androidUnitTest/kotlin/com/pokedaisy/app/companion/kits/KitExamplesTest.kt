package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.BoundlessBlack2
import com.pokedaisy.app.companion.data.FIELD_ITEMS_EPSILON_EMERALD_V1_0_5
import com.pokedaisy.app.companion.data.NATIVE_EPSILON_EMERALD_V1_0_5
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * docs/game-kits/examples/: the worked examples the kit guide points at, written for builds the app reads by itself, so
 * each must be exactly the app's own support (Epsilon Emerald v1.0.5's PC / FLY / USE, Boundless Black 2 v1.0.9).
 */
class KitExamplesTest {
    private fun example(name: String): GameKit {
        val dir = listOf(File("../docs/game-kits/examples/$name"), File("docs/game-kits/examples/$name")).first { it.isDirectory }
        return GameKits.read(File(dir, "kit.toml").readText(), official = false)
    }

    @Test
    fun epsilonEmeraldsFieldTablesAreTheAppsOwn() {
        val k = example("epsilon-emerald-v1.0.5")
        assertEquals(FIELD_ITEMS_EPSILON_EMERALD_V1_0_5, k.config!!.fieldItems)
        assertEquals(NATIVE_EPSILON_EMERALD_V1_0_5, k.config)
    }

    @Test
    fun boundlessBlack2sBuildIsTheAppsOwn() {
        val b = example("boundless-black-2-v1.0.9").boundless!!
        val v = BoundlessBlack2.V1_0_9
        assertEquals(
            listOf(v.arm9Crc, v.arm9Size, v.chart, v.newSpecies, v.itemIconGaps, v.itemIconGapCount, v.newMachines, v.itcmInArm9, v.ramShift),
            listOf(b.arm9Crc, b.arm9Size, b.chart, b.newSpecies, b.itemIconGaps, b.itemIconGapCount, b.newMachines, b.itcmInArm9, b.ramShift),
        )
        assertEquals("v1.0.9", b.version)
    }
}
