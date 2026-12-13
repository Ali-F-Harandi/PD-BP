package com.pokedaisy.app.cloud

import com.pokedaisy.app.SettingsBackup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** SETTINGS on the CLOUD SYNC page: one device sends its settings file, another takes it; this device's cloud setup never goes. */
class CloudSettingsTest {
    @Test
    fun oneDeviceSendsAnotherTakes() {
        val cloud = FakeCloud()
        val thor = cloud.device("Thor")
        val phone = cloud.device("Phone")
        assertNull(phone.settings())
        val text = SettingsBackup.encode(mapOf("app_theme" to 12, "cloud_device_name" to "Thor"), emptyMap(), "1.7.0", 5)
        thor.putSettings(text, "1.7.0")
        val got = phone.settings()!!
        assertEquals("Thor", got.deviceName)
        assertEquals(text, got.text)
        val backup = SettingsBackup.decode(got.text)
        assertEquals(12, backup.prefs["app_theme"])
        assertFalse("a device's own cloud setup stays with it", "cloud_device_name" in backup.prefs)
    }

    @Test
    fun aSettingsFilePastTheLimitIsRefused() {
        val e = assertThrows(CloudException::class.java) { FakeCloud().device("Thor").putSettings("x".repeat(CloudLimits.MAX_SETTINGS + 1), "1.7.0") }
        assertEquals(CloudException.Reason.LIMIT, e.reason)
        assertTrue(CloudLimits.MAX_SETTINGS < 1_000_000)
    }
}
