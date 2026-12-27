package com.pokedaisy.app

import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates from this repo's GitHub releases (the CI's `.github/workflows/pd-bp.yml` publishes each
 * `v*` tag as a release with the signed APK attached): the newest published release (never a draft;
 * a pre-release - a beta or rc - only with BETA UPDATES on) that carries an `.apk` and whose tag is
 * a higher version than this build's versionName. GitHub's release list JSON has the same shape the
 * site's list had (`tag_name`/`assets`/`browser_download_url`), so the parsing is unchanged. No
 * account, no key; every APK is signed with the repo's committed key, so an update installs in place.
 */
object AppUpdater {

    const val REPO = "Ali-F-Harandi/PD-BP"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases/"
    const val RELEASES_API = "https://api.github.com/repos/$REPO/releases"

    class Release(
        val version: String,
        val notes: String,
        val apkUrl: String,
        val apkSize: Long,
        val pageUrl: String,
    )

    /** The newest release that is newer than [current], or null (none, or offline); pre-releases too when [betas]. Blocking. */
    fun check(current: String, betas: Boolean = false): Release? = runCatching {
        val conn = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "PokeDaisy/$current")
        }
        val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        newest(JSONArray(body), betas)
    }.getOrNull()?.takeIf { isNewer(it.version, current) }

    /** The highest-versioned published release with an APK in [releases] (the site's list, GitHub's JSON shape): pre-releases count only
     *  with [betas], and then a release still outranks its own betas (1.6.2 > 1.6.2-rc.2). */
    fun newest(releases: JSONArray, betas: Boolean = false): Release? {
        val found = (0 until releases.length()).mapNotNull { i ->
            val r = releases.getJSONObject(i)
            if (r.optBoolean("draft") || (r.optBoolean("prerelease") && !betas)) return@mapNotNull null
            val assets = r.optJSONArray("assets") ?: return@mapNotNull null
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) } ?: return@mapNotNull null
            Release(
                version = r.optString("tag_name").removePrefix("v"),
                notes = r.optString("body").trim(),
                apkUrl = apk.optString("browser_download_url"),
                apkSize = apk.optLong("size"),
                pageUrl = r.optString("html_url", RELEASES_PAGE),
            )
        }
        return found.maxWithOrNull { a, b -> compareVersions(a.version, b.version) }
    }

    fun isNewer(candidate: String, current: String): Boolean = compareVersions(candidate, current) > 0

    /** The order every build uses ([com.pokedaisy.app.companion.UpdateList]). */
    fun compareVersions(a: String, b: String): Int = com.pokedaisy.app.companion.UpdateList.compareVersions(a, b)

    /** Downloads [release]'s APK to [dest] (swapped in only once complete and the
     * size the list gave). [onProgress] gets 0..1. Blocking. */
    fun download(release: Release, dest: File, onProgress: (Float) -> Unit): Boolean = runCatching {
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, "${dest.name}.part")
        val conn = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000
            readTimeout = 20000
            instanceFollowRedirects = true
        }
        val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
        var read = 0L
        var shown = -1
        conn.inputStream.use { input ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    read += n
                    // Once a percent: the window draws no finer.
                    val percent = if (total > 0) (read * 100 / total).toInt() else shown
                    if (percent != shown) {
                        shown = percent
                        onProgress((percent / 100f).coerceIn(0f, 1f))
                    }
                }
            }
        }
        val ok = read > 0 && (release.apkSize <= 0 || read == release.apkSize) && tmp.renameTo(dest)
        if (!ok) tmp.delete()
        ok
    }.getOrDefault(false)
}
