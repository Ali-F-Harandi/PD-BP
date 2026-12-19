package com.pokedaisy.app.cloud

/** The cloud save this device last matched for a game: its rev and its bytes' [SaveFacts.sha1]. */
data class Baseline(val rev: Int, val sha1: String)

/**
 * CLOUD SYNC's one rule, kept pure so every case is a test (SyncPlannerTest). Nothing here trusts a device's clock:
 * "newer" is the head's rev against the rev this device last matched ([Baseline]).
 *
 * - local unchanged, cloud unchanged: nothing.
 * - local changed, cloud unchanged: upload (the server still refuses it if someone got there first).
 * - local unchanged, cloud moved: download (backup first; never while the game has the save open).
 * - both changed (the device played offline, or hadn't pulled): a conflict, the player picks; nothing is overwritten.
 * - no baseline (a new device, another account): equal = linked, different = a conflict.
 * Guards: a blank save is never progress, an unreadable one is never uploaded over a cloud save, and a save that looks
 * older than the cloud's (a lower Gen 3 save counter for the same trainer, or an older version's bytes: an old state
 * loaded writes its old save back) asks before it goes up.
 */
object SyncPlanner {
    enum class Action {
        /** In step: nothing to do. */
        NOTHING,
        /** The local save becomes the cloud's next rev. */
        UPLOAD,
        /** The cloud's head replaces the local save (after a backup). */
        DOWNLOAD,
        /** Same bytes on both sides: only the baseline moves. */
        ADOPT,
        /** Both changed since the baseline: the player picks. */
        CONFLICT,
        /** No baseline and different bytes: a new device's first sync, the player picks. */
        FIRST_CONFLICT,
        /** The local save looks older than the cloud's: ask before uploading it. */
        ASK_ROLLBACK,
        /** A download is due, but the game has its save open: after it closes. */
        WAIT,
        /** A save that holds nothing, nothing in the cloud: nothing to sync yet. */
        EMPTY,
        /** A corrupted save with nothing in the cloud: not uploaded. */
        UNREADABLE,
    }

    /**
     * [local]: the save file's facts, null when there's no file. [olderSha1s]: the bytes of the game's older cloud versions
     * (not the head's), when known. [gameOpen]: a core has the save open now.
     */
    fun plan(local: SaveFacts?, base: Baseline?, head: CloudHead?, gameOpen: Boolean = false, olderSha1s: Set<String> = emptySet()): Action {
        val wantsDownload = if (gameOpen) Action.WAIT else Action.DOWNLOAD
        if (local == null || local.blank) return if (head == null) Action.EMPTY else wantsDownload
        if (head == null) return if (local.unreadable) Action.UNREADABLE else Action.UPLOAD
        if (local.sha1 == head.sha1) return if (base?.rev == head.rev && base.sha1 == head.sha1) Action.NOTHING else Action.ADOPT
        // A corrupted save never goes up; the cloud's comes down (the corrupted one is backed up first).
        if (local.unreadable) return wantsDownload
        if (base == null) return Action.FIRST_CONFLICT
        val localChanged = local.sha1 != base.sha1
        val cloudMoved = head.rev != base.rev
        return when {
            !localChanged && !cloudMoved -> Action.NOTHING
            localChanged && !cloudMoved -> if (looksOlder(local, head, olderSha1s)) Action.ASK_ROLLBACK else Action.UPLOAD
            !localChanged -> wantsDownload
            else -> Action.CONFLICT
        }
    }

    /** The local save looks like an earlier point of the cloud's game than the cloud's head. */
    fun looksOlder(local: SaveFacts, head: CloudHead, olderSha1s: Set<String>): Boolean {
        if (local.sha1 in olderSha1s) return true
        val a = local.summary ?: return false
        val b = head.summary ?: return false
        val sameTrainer = a.trainerId != null && a.trainerId == b.trainerId && a.trainer == b.trainer
        return sameTrainer && a.saveCounter != null && b.saveCounter != null && a.saveCounter < b.saveCounter
    }

    /**
     * Which side of a conflict looks further on, for the FURTHER tag: more play time, else a higher save counter for the
     * same trainer. Null when the saves can't tell.
     */
    fun furtherSide(local: SaveSummary?, cloud: SaveSummary?): Side? {
        if (local == null || cloud == null) return null
        val lp = local.playMinutes
        val cp = cloud.playMinutes
        if (lp != null && cp != null && lp != cp) return if (lp > cp) Side.LOCAL else Side.CLOUD
        val sameTrainer = local.trainerId != null && local.trainerId == cloud.trainerId
        val lc = local.saveCounter
        val cc = cloud.saveCounter
        if (sameTrainer && lc != null && cc != null && lc != cc) return if (lc > cc) Side.LOCAL else Side.CLOUD
        return null
    }

    enum class Side { LOCAL, CLOUD }

    /**
     * A game's name without what tells its versions and dumps apart, to find "the same game" across versions: case, accents
     * and punctuation dropped, and any (...) / [...] part and version word (v2.1.1.1, 1.3, Rev 1, Beta 5.7). "Pokémon Unbound
     * (v2.1.1.1)" and "Pokemon Unbound v2.0" give the same. Empty when nothing's left.
     */
    fun titleFamily(title: String): String {
        var t = java.text.Normalizer.normalize(title.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        t = t.replace(Regex("[(\\[][^)\\]]*[)\\]]"), " ")
        t = t.replace(Regex("\\b(v|ver|version|rev|beta|alpha)\\s*\\.?\\s*[0-9][0-9a-z.]*\\b"), " ")
        t = t.replace(Regex("\\b[0-9]+(\\.[0-9]+)+[a-z]?\\b"), " ")
        t = t.replace(Regex("[^a-z0-9]+"), " ").trim()
        return t
    }
}
