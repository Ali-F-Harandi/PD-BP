package com.pokedaisy.app.companion

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * RAOfflineProxy (docs/plans/raofflineproxy.md): a local proxy app between emulators and RetroAchievements. While it runs,
 * it answers rcheevos' requests from its cache and queues the unlocks made offline, sending them once the device is back
 * online. An emulator asks it for its host (its automation API's `status`, the way Dolphin does) and sends rcheevos'
 * requests there for that session; nothing about it is kept.
 *
 * The pure half, shared by every host: reading its status and moving a request to it. The Android host asks the app
 * (achievements/RaOfflineProxy.kt) and sets [com.pokedaisy.app.achievements.RaSession.proxyHost].
 */
object RaProxy {
    /** The server rcheevos talks to; only its requests move to the proxy (box art, the Web API stay where they are). */
    const val RA_ORIGIN = "https://retroachievements.org"

    private val json = Json { ignoreUnknownKeys = true }

    /** What its `status` says: [host] null while it isn't running; [pending] = unlocks waiting to be sent. */
    data class Status(val host: String?, val online: Boolean, val pending: Int) {
        val running get() = host != null
    }

    /** Its `status` JSON read ([hostFromStatus] for the host), or null when it isn't JSON. */
    fun parseStatus(status: String?): Status? {
        val obj = status?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: return null
        val pending = runCatching { obj["pendingAwards"]?.jsonObject?.get("count")?.jsonPrimitive?.intOrNull }.getOrNull() ?: 0
        return Status(hostFromStatus(status), obj["online"]?.jsonPrimitive?.booleanOrNull == true, pending.coerceAtLeast(0))
    }

    /**
     * The RAOfflineProxy row on both screens (the companion's ACHIEVEMENTS group, the top screen's RetroAchievements page):
     * shown only while its app is installed. [chosen] = the player uses it ([status] null = it didn't answer).
     */
    data class Choice(val chosen: Boolean, val status: Status?) {
        val value: String get() = if (chosen) tk("ON") else tk("OFF")

        /** The row's grey line: what it does, else what it's doing now. */
        val subtitle: String get() {
            val st = status
            return when {
                !chosen -> tr("Earn achievements offline, sent when you're back online")
                st == null || !st.running -> tr("Its proxy isn't running: start it in RAOfflineProxy")
                st.pending == 1 -> tr("1 unlock waiting to be sent")
                st.pending > 1 -> tr("{0} unlocks waiting to be sent", st.pending)
                !st.online -> tr("Offline: your unlocks wait there until you're back online")
                else -> tr("Achievements go through its proxy")
            }
        }
    }

    /** The row's label: the app's own name, never translated (like RetroAchievements'). */
    const val LABEL = "RAOfflineProxy"

    /**
     * The proxy's `host:port` from its `status` JSON (`{"running": true, "host": "127.0.0.1:8080", ...}`), or null when
     * it isn't running, gives no host (a status older than version 3) or gives one that isn't a plain host and port.
     */
    fun hostFromStatus(status: String?): String? {
        val obj = status?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: return null
        if (obj["running"]?.jsonPrimitive?.booleanOrNull != true) return null
        return normalizeHost(obj["host"]?.jsonPrimitive?.contentOrNull)
    }

    /**
     * `host:port` alone, lower case, or null. Only this device itself: the proxy runs on it, and a status naming any other
     * machine would send the player's token there (the release build allows plain HTTP to 127.0.0.1 alone, too).
     */
    fun normalizeHost(value: String?): String? {
        var v = value?.trim().orEmpty()
        if (v.isEmpty()) return null
        if (v.startsWith("http://", ignoreCase = true)) v = v.substring(7)
        v = v.removeSuffix("/")
        val colon = v.lastIndexOf(':')
        if (colon <= 0) return null
        val host = v.substring(0, colon).lowercase()
        val port = v.substring(colon + 1).toIntOrNull() ?: return null
        if (port !in 1..65535 || v.substring(colon + 1) != port.toString()) return null
        if (host != "127.0.0.1" && host != "localhost") return null
        return "127.0.0.1:$port"
    }

    /** [url] on the proxy at [host] (`host:port`) if it's one of RetroAchievements' server requests, else as it is. */
    fun route(url: String, host: String?): String {
        if (host == null) return url
        if (!url.startsWith(RA_ORIGIN)) return url
        val rest = url.substring(RA_ORIGIN.length)
        if (rest.isNotEmpty() && rest[0] != '/' && rest[0] != '?') return url // retroachievements.org.example.com
        return "http://$host$rest"
    }

    /** A pinned proxy app: `package:certificate digest`, as the host keeps it in Prefs. Null = not a pin. */
    fun parsePin(value: String?): Pair<String, String>? {
        val parts = value?.split(':', limit = 2) ?: return null
        return if (parts.size == 2 && parts[0].isNotEmpty() && parts[1].isNotEmpty()) parts[0] to parts[1] else null
    }
}
