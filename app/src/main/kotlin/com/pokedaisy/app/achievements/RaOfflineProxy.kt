package com.pokedaisy.app.achievements

import com.pokedaisy.app.companion.RaProxy
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import com.pokedaisy.app.FeatureFlags
import com.pokedaisy.app.Prefs
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * RAOfflineProxy on Android (docs/plans/raofflineproxy.md, [RaProxy]): asks that app whether its proxy runs, through the
 * `status` call of its automation API (content://com.raofflineproxy.config, no permission needed), and points
 * rcheevos' requests at it for the session ([RaSession.proxyHost]). Dolphin does the same (dolphin-emu/dolphin#14671).
 *
 * The player chooses the app once; the choice is pinned to its package and signing certificate ([Prefs.raProxyPin]), so
 * another app that takes the provider's name later is never asked, nor sent the login. Nothing about the host is kept:
 * it's asked again at each game start. Behind [FeatureFlags.raProxy].
 */
object RaOfflineProxy {
    const val AUTHORITY = "com.raofflineproxy.config"
    private const val METHOD_STATUS = "status"
    private const val RESULT_STATUS = "status"
    /** A proxy that doesn't answer this fast is left out: a game start never waits on it longer. */
    private const val QUERY_TIMEOUT_MS = 1_500L
    private const val TAG = "pokedaisy/ra-proxy"

    /** Refreshes [choice] and runs the rows' taps, one at a time. */
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "pokedaisy-ra-proxy").apply { isDaemon = true } }
    /** The provider calls themselves, so a stuck one can be left behind ([QUERY_TIMEOUT_MS]). */
    private val calls = Executors.newCachedThreadPool { r -> Thread(r, "pokedaisy-ra-proxy-call").apply { isDaemon = true } }

    /**
     * The RAOfflineProxy row on both screens (Settings > RetroAchievements, the companion's SETTINGS > ACHIEVEMENTS), as
     * Compose state: null = no row. Set off the UI thread by [refresh]; composition only reads it.
     */
    val choice = mutableStateOf<RaProxy.Choice?>(null)

    @Volatile private var watching = false

    /**
     * Keep [choice] current: once now, then whenever the proxy app says its status changed (its provider's change
     * notices, the automation API's way). From [RetroAchievements.init]; does nothing with the flag off.
     */
    fun watch(context: Context) {
        if (!FeatureFlags.raProxy(context)) return
        val app = context.applicationContext
        if (!watching) {
            watching = true
            runCatching {
                app.contentResolver.registerContentObserver(Uri.parse("content://$AUTHORITY"), false, object : ContentObserver(null) {
                    override fun onChange(selfChange: Boolean) = refresh(app)
                })
            }.onFailure { Log.w(TAG, "can't watch its status: ${it.message}") }
        }
        refresh(app)
    }

    /** Work [choice] out again, off the UI thread. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        worker.execute { choice.value = runCatching { readChoice(app) }.getOrNull() }
    }

    /** The row's tap: use the proxy (from the next request on, this game included) or stop using it. */
    fun set(context: Context, on: Boolean) {
        val app = context.applicationContext
        worker.execute {
            runCatching {
                if (on) choose(app) else decline(app)
                applyForSession(app)
            }.onFailure { Log.w(TAG, "couldn't change it: ${it.message}") }
            choice.value = runCatching { readChoice(app) }.getOrNull()
        }
    }

    private fun readChoice(context: Context): RaProxy.Choice? {
        if (!FeatureFlags.raProxy(context) || installedPackage(context) == null) return null
        return RaProxy.Choice(isChosen(context), RaProxy.parseStatus(queryStatus(context)))
    }

    /** The package that has the proxy's provider, or null (not installed, or hidden from us). */
    fun installedPackage(context: Context): String? =
        runCatching { context.packageManager.resolveContentProvider(AUTHORITY, 0)?.packageName }.getOrNull()

    /** The player chose the proxy app that's installed now, signed as it was then. */
    fun isChosen(context: Context): Boolean {
        val (pkg, digest) = RaProxy.parsePin(Prefs(context).raProxyPin) ?: return false
        return installedPackage(context) == pkg && signingDigest(context, pkg) == digest
    }

    /** Use the installed proxy app from now on. False = none installed (or its certificate can't be read). */
    fun choose(context: Context): Boolean {
        val pin = currentPin(context) ?: return false
        Prefs(context).apply { raProxyPin = pin; raProxyDeclined = false }
        return true
    }

    /** Stop using it (and don't ask again); requests go straight to the server from the next one on. */
    fun decline(context: Context) {
        Prefs(context).apply { raProxyPin = null; raProxyDeclined = true }
        RetroAchievements.account.proxyChecked(null)
    }

    /**
     * Whether to ask the player: the proxy runs, and they haven't chosen, or the app they chose was since replaced by one
     * signed differently. Blocking (a provider call): off the UI thread.
     */
    fun shouldAsk(context: Context): Boolean {
        if (!FeatureFlags.raProxy(context)) return false
        if (installedPackage(context) == null) return false
        val prefs = Prefs(context)
        if (prefs.raToken == null) return false // no RetroAchievements account: nothing to send through it
        val stale = prefs.raProxyPin != null && !isChosen(context)
        if ((prefs.raProxyPin != null || prefs.raProxyDeclined) && !stale) return false
        return queryHost(context) != null
    }

    /**
     * Set [RaSession.proxyHost] for the game about to start: the chosen proxy's host while it runs, else none. Never
     * throws and waits at most [QUERY_TIMEOUT_MS]: a missing or broken proxy must not stop a game. Off the UI thread.
     */
    fun applyForSession(context: Context) = RetroAchievements.account.proxyChecked(lookup(context))

    /**
     * The chosen proxy's host while it runs, else null ([RaSession.proxyLookup]: also asked before the sign-in at the
     * app's start and every 30 s before a request). Never throws; waits at most [QUERY_TIMEOUT_MS]. Off the UI thread.
     */
    fun lookup(context: Context): String? {
        val host = runCatching {
            if (FeatureFlags.raProxy(context) && isChosen(context)) queryHost(context) else null
        }.onFailure { Log.w(TAG, "status failed: ${it.message}") }.getOrNull()
        if (RetroAchievements.account.proxyHost != host) {
            Log.i(TAG, if (host != null) "achievements through RAOfflineProxy at $host" else "straight to RetroAchievements")
        }
        return host
    }

    private fun queryHost(context: Context): String? = RaProxy.hostFromStatus(queryStatus(context))

    private fun queryStatus(context: Context): String? {
        val call = calls.submit<String?> {
            context.contentResolver.call(Uri.parse("content://$AUTHORITY"), METHOD_STATUS, null, null)?.getString(RESULT_STATUS)
        }
        return try {
            call.get(QUERY_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            call.cancel(true)
            null
        }
    }

    private fun currentPin(context: Context): String? {
        val pkg = installedPackage(context) ?: return null
        val digest = signingDigest(context, pkg) ?: return null
        return "$pkg:$digest"
    }

    /** SHA-256 of each signing certificate, sorted and joined with `+` (Dolphin's form, so the two read alike). */
    internal fun digestOf(certificates: List<ByteArray>): String =
        certificates.map { cert -> MessageDigest.getInstance("SHA-256").digest(cert).joinToString("") { "%02x".format(it) } }
            .sorted().joinToString("+")

    private fun signingDigest(context: Context, pkg: String): String? {
        val certs = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = context.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
                    ?: return null
                info.apkContentsSigners?.map { it.toByteArray() }
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures?.map { it.toByteArray() }
            }
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        }
        return certs?.takeIf { it.isNotEmpty() }?.let(::digestOf)
    }
}
