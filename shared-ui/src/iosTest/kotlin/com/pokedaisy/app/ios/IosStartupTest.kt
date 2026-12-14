package com.pokedaisy.app.ios

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.PreferenceStore
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IosStartupTest {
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

    @Test
    fun freshInstallIsTrueOnlyWhenNoPriorLaunchStateExists() {
        val fresh = Prefs(Store(), IOS_PREF_DEFAULTS)
        assertTrue(IosHosts.isFreshInstall(fresh))

        val withNewFeatures = Prefs(Store(), IOS_PREF_DEFAULTS).apply {
            newFeatureSince = mapOf("ios_expand" to 1_700_000_000_000L)
        }
        assertFalse(IosHosts.isFreshInstall(withNewFeatures))

        val withSetup = Prefs(Store(), IOS_PREF_DEFAULTS).apply { setupDone = true }
        assertFalse(IosHosts.isFreshInstall(withSetup))

        val withOpens = Prefs(Store(), IOS_PREF_DEFAULTS).apply { appOpenCount = 1 }
        assertFalse(IosHosts.isFreshInstall(withOpens))
    }
}
