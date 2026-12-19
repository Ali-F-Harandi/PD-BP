package com.pokedaisy.app.diag

/**
 * What a bug report must never carry, taken out of every line before it leaves the device (docs/plans/bug-reports.md):
 * the device's own folder names become `~` / `~app` / `SD`, e-mail addresses `<email>`, and anything that looks like a
 * key or a token after a word that names one `<hidden>`. File names stay (a ROM's name is what tells us the game).
 *
 * [homes] are the platform's own folders, longest first is not needed: they're applied in order, so pass the app's
 * private folders before the storage root they sit in.
 */
class LogRedactor(private val homes: List<Pair<String, String>> = emptyList()) {

    fun line(text: String): String {
        var s = text
        for ((path, name) in homes) if (path.length > 1) s = s.replace(path, name)
        s = SHARED_STORAGE.replace(s, "~")
        s = SD_CARD.replace(s, "SD")
        s = IOS_DATA_CONTAINER.replace(s, "~app")
        s = IOS_BUNDLE_CONTAINER.replace(s, "~bundle")
        s = MAC_USER_HOME.replace(s, "~/")
        s = EMAIL.replace(s, "<email>")
        s = SECRET.replace(s) { m -> m.groupValues[1] + "<hidden>" }
        return s
    }

    /** Every line of [text]. */
    fun text(text: String): String = text.lineSequence().joinToString("\n") { line(it) }

    companion object {
        /** Android's shared storage, by every name it goes by. */
        private val SHARED_STORAGE = Regex("""/(?:storage/emulated/\d+|sdcard|mnt/sdcard|storage/self/primary)(?=/|\b)""")
        /** A removable card's volume id (`/storage/1A2B-3C4D`). */
        private val SD_CARD = Regex("""/storage/[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}""")
        /** iOS app data container UUID path. */
        private val IOS_DATA_CONTAINER = Regex("""(?:/private)?/var/mobile/Containers/Data/Application/[0-9A-Fa-f-]+""")
        /** iOS app bundle container UUID path. */
        private val IOS_BUNDLE_CONTAINER = Regex("""(?:/private)?/var/mobile/Containers/Bundle/Application/[0-9A-Fa-f-]+""")
        /** macOS / Simulator user home path (`/Users/<name>/`). */
        private val MAC_USER_HOME = Regex("""/Users/[^/\s]+/""")
        private val EMAIL = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
        /** `token=...`, `password: ...`, `Authorization: Bearer ...`: the value after a word that names a secret. */
        private val SECRET = Regex(
            """(?i)((?:token|password|passwd|secret|api[_-]?key|apikey|authorization|bearer|cookie|session[_-]?id)["']?\s*[:=]\s*["']?(?:bearer\s+)?)[^\s"',;&]+""",
        )

        /** Android's: the app's private data folders, then its external one, then shared storage and SD cards (by rule). */
        fun android(filesDir: String?, externalFilesDir: String?): LogRedactor {
            val homes = mutableListOf<Pair<String, String>>()
            externalFilesDir?.let { homes += it.substringBefore("/files").let { root -> root to "~app-ext" } }
            filesDir?.let { f ->
                val root = f.substringBeforeLast("/files")
                homes += root to "~app"
                // The same folder by its other name (/data/user/0 is /data/data on most devices).
                if (root.startsWith("/data/user/0/")) homes += root.replaceFirst("/data/user/0/", "/data/data/") to "~app"
                else if (root.startsWith("/data/data/")) homes += root.replaceFirst("/data/data/", "/data/user/0/") to "~app"
            }
            return LogRedactor(homes)
        }

        /** iOS's: app files dir, sandbox home dir, and app bundle dir (with `/private` symlink variants). */
        fun ios(homeDir: String?, filesDir: String?, bundleDir: String? = null): LogRedactor {
            val homes = mutableListOf<Pair<String, String>>()
            fun addVariants(raw: String?, alias: String) {
                val p = raw?.trimEnd('/')?.takeIf { it.length > 1 } ?: return
                // Put the longer `/private/var/...` form before `/var/...` so `/var/...` doesn't leave `/private` behind.
                if (p.startsWith("/private/var/")) {
                    homes += p to alias
                    homes += p.removePrefix("/private") to alias
                } else if (p.startsWith("/var/")) {
                    homes += "/private$p" to alias
                    homes += p to alias
                } else {
                    homes += p to alias
                }
            }
            // Most specific paths first so `filesDir` inside `homeDir` becomes `~app/files` before `homeDir` -> `~app`.
            addVariants(filesDir, "~app/files")
            addVariants(homeDir, "~app")
            addVariants(bundleDir, "~bundle")
            return LogRedactor(homes)
        }
    }
}
