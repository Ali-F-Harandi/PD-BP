package com.pokedaisy.app.companion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdateListTest {
    private val list = """
        stable ios 1.7.2 100 PokeDaisy.ipa
        beta ios 1.7.3-beta.2 100 PokeDaisy.ipa
        stable windows 1.7.2.4 100 PokeDaisy-1.7.2.4-windows-x86_64.zip
    """.trimIndent()

    @Test
    fun `the newest one of the platform with betas only when wanted`() {
        assertEquals("1.7.2", UpdateList.newest(list, "ios", "1.7.1", betas = false))
        assertEquals("1.7.3-beta.2", UpdateList.newest(list, "ios", "1.7.1", betas = true))
        assertEquals("1.7.3-beta.2", UpdateList.newest(list, "ios", "1.7.3-beta.1", betas = true))
        assertNull(UpdateList.newest(list, "ios", "1.7.2", betas = false)) // Windows' own hotfix isn't an iPhone's
        assertNull(UpdateList.newest(list, "ios", "1.7.3", betas = true)) // a release is past its betas
        assertNull(UpdateList.newest(list, "ios", "1.7.3-beta.1", betas = false)) // no step back to the last release
    }

    @Test
    fun `an error page or a strange version offers nothing`() {
        assertNull(UpdateList.newest("<html><body>stable ios 9.9 1 x</body></html>", "ios", "1.7.2", betas = true))
        assertNull(UpdateList.newest("stable ios 9.9/../x 1 x", "ios", "1.7.2", betas = true))
        assertNull(UpdateList.newest("", "ios", "1.7.2", betas = true))
    }
}
