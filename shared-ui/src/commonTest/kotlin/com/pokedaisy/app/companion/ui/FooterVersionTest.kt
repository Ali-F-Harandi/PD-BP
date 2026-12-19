package com.pokedaisy.app.companion.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** Settings' footer writes the version short: a beta as "b", a release candidate as "rc". */
class FooterVersionTest {
    @Test
    fun short() {
        assertEquals("v1.7.0", footerVersion("1.7.0"))
        assertEquals("v1.7.0b2", footerVersion("1.7.0-beta.2"))
        assertEquals("v1.7.0rc1", footerVersion("1.7.0-rc.1"))
        assertEquals("v1.6.2.2", footerVersion("1.6.2.2"))
    }
}
