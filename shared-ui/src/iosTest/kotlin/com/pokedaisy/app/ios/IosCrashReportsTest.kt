package com.pokedaisy.app.ios

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.PreferenceStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IosCrashReportsTest {
    private class Store(val values: MutableMap<String, Any?> = mutableMapOf()) : PreferenceStore {
        override fun keys() = values.keys.toSet()
        override fun contains(key: String) = values.containsKey(key)
        override fun getBoolean(key: String, default: Boolean) = values[key] as? Boolean ?: default
        override fun getInt(key: String, default: Int) = values[key] as? Int ?: default
        override fun getLong(key: String, default: Long) = values[key] as? Long ?: default
        override fun getFloat(key: String, default: Float) = values[key] as? Float ?: default
        override fun getString(key: String, default: String?) = values[key] as? String ?: default
        override fun write(values: Map<String, Any?>) {
            for ((k, v) in values) if (v == null) this.values.remove(k) else this.values[k] = v
        }
    }

    private class Reporter : IosCrashReporter {
        val calls = mutableListOf<String>()
        override fun setEnabled(on: Boolean) { calls += "enabled $on" }
        override fun setValue(value: String, key: String) { calls += "$key=$value" }
        override fun note(text: String) { calls += "note" }
    }

    private val game = listOf("name" to "Emberlight", "file" to "emberlight.gba", "platform" to "GBA",
        "code" to "ABCD", "size" to "16")
    private val hour = 60L * 60 * 1000

    @Test
    fun nothingReachesTheReporterUntilThePlayerSaysYes() {
        val r = Reporter()
        val prefs = Prefs(Store(), IOS_PREF_DEFAULTS)
        IosCrashReports.install(r, prefs)
        IosCrashReports.gameStarted(game)
        IosCrashReports.gameIdentified("EMERALD")
        assertEquals(emptyList(), r.calls)

        IosCrashReports.setEnabled(prefs, true)
        assertTrue(prefs.crashReportsEnabled)
        assertEquals("enabled true", r.calls.first())
        IosCrashReports.gameStarted(game)
        assertTrue("game=Emberlight" in r.calls && "rom_file=emberlight.gba" in r.calls && "game_code=ABCD" in r.calls)

        IosCrashReports.setEnabled(prefs, false)
        assertEquals("enabled false", r.calls.last())
        r.calls.clear()
        IosCrashReports.gameStarted(game)
        assertEquals(emptyList(), r.calls)
    }

    @Test
    fun aYesFromBeforeStartsItWithTheApp() {
        val r = Reporter()
        IosCrashReports.install(r, Prefs(Store(), IOS_PREF_DEFAULTS).apply { crashReportsEnabled = true })
        assertEquals("enabled true", r.calls.first())
        IosCrashReports.install(Reporter(), Prefs(Store(), IOS_PREF_DEFAULTS))
    }

    @Test
    fun asksOnceAndNeverWhileOn() {
        IosCrashReports.install(Reporter(), Prefs(Store(), IOS_PREF_DEFAULTS))
        fun prefs(change: Prefs.() -> Unit = {}) = Prefs(Store(), IOS_PREF_DEFAULTS).apply { appOpenCount = 3; change() }
        assertTrue(IosCrashReports.askDue(prefs(), installedAt = 0, now = 48 * hour))
        assertFalse(IosCrashReports.askDue(prefs(), installedAt = 0, now = 47 * hour))
        assertFalse(IosCrashReports.askDue(prefs { crashReportsAsked = true }, installedAt = 0, now = 48 * hour))
        assertFalse(IosCrashReports.askDue(prefs { crashReportsEnabled = true }, installedAt = 0, now = 48 * hour))
    }
}
