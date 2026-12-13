package com.pokedaisy.app.cloud

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** A game on this device, as CLOUD SYNC sees it. [gameKey] = its ROM's SHA-1 (the ROM inside, for an archive). */
data class LocalGame(
    val gameKey: String,
    val title: String,
    /** gb / gbc / gba / nds. */
    val platform: String,
    /** Where this device's game reads its save ([com.pokedaisy.app.SavesLocation.saveFor]). */
    val save: File,
    /** The ROM header's game code (Gen 3's layout) and whether it's a retail cart (the badges' and dex's places). */
    val gameCode: String? = null,
    val retail: Boolean = false,
)

/**
 * The device's side of the save-writing the sync does: a backup before every write (no backup, no write: RomM's rule),
 * and what a replaced save means for the game's states (the resume point is dropped, as LOAD SAVE does).
 */
interface SaveHooks {
    /** A copy of [save] as it is now, kept with the game's backups; false = couldn't, so nothing is written over it. */
    fun backup(save: File): Boolean
    /** [game]'s save was just replaced from the cloud. */
    fun replaced(game: LocalGame) {}
}

/**
 * CLOUD SYNC's engine for one signed-in device: runs [SyncPlanner]'s decision for a game and carries out the safe ones
 * (upload, download, adopt); conflicts and rollbacks come back for the player. Blocking, one game at a time: a worker
 * thread, never the UI or emulator thread.
 */
class CloudSync(
    val api: CloudApi,
    val state: SyncState,
    private val hooks: SaveHooks,
) {
    /** What [sync] did, or what it needs the player for. */
    sealed class Outcome {
        object InStep : Outcome()
        object Uploaded : Outcome()
        object Downloaded : Outcome()
        /** Nothing to sync (no save yet, or the game is turned off). */
        object Nothing : Outcome()
        /** A download is due once the game closes. */
        class Waiting(val head: CloudHead) : Outcome()
        /** Both sides changed (or a new device's first sync): THIS DEVICE'S / THE CLOUD'S / DECIDE LATER. */
        class Conflict(val game: LocalGame, val local: SaveFacts, val head: CloudHead, val first: Boolean) : Outcome()
        /** The local save looks older than the cloud's: upload it anyway? */
        class Rollback(val game: LocalGame, val local: SaveFacts, val head: CloudHead) : Outcome()
        /** A corrupted save with nothing in the cloud: left alone. */
        object Unreadable : Outcome()
        /**
         * The game has no save here or in the cloud, but a game with the same name does ([SyncPlanner.titleFamily]): most
         * often the same hack's older version, whose saves carry over. USE IT copies that save over.
         */
        class Suggest(val game: LocalGame, val from: CloudHead) : Outcome()
        /** Couldn't reach the cloud, or it said no: the game plays its local save, synced later. */
        class Failed(val error: CloudException) : Outcome()
    }

    /**
     * Brings [game] in step. [head]: the cloud's, when the caller already has it (a sync of the whole library reads
     * every head at once); [gameOpen]: a core has the save open, so no download now.
     */
    fun sync(game: LocalGame, head: CloudHead? = null, headKnown: Boolean = false, gameOpen: Boolean = false): Outcome = guarded(game) {
        val s = state[game.gameKey]
        if (s.off) return@guarded Outcome.Nothing
        val h = if (headKnown) head else api.head(game.gameKey)
        val local = facts(game)
        val older = if (h != null && local != null && s.base != null && local.sha1 != s.base.sha1 && h.rev == s.base.rev) olderSha1s(game.gameKey, h) else emptySet()
        when (SyncPlanner.plan(local, s.base, h, gameOpen, older)) {
            SyncPlanner.Action.NOTHING -> { mark(game, h!!); Outcome.InStep }
            SyncPlanner.Action.ADOPT -> { mark(game, h!!); Outcome.InStep }
            SyncPlanner.Action.UPLOAD -> upload(game, local!!, h)
            SyncPlanner.Action.DOWNLOAD -> download(game, h!!)
            SyncPlanner.Action.WAIT -> Outcome.Waiting(h!!)
            SyncPlanner.Action.CONFLICT -> conflict(game, local!!, h!!, first = false)
            SyncPlanner.Action.FIRST_CONFLICT -> conflict(game, local!!, h!!, first = true)
            SyncPlanner.Action.ASK_ROLLBACK -> Outcome.Rollback(game, local!!, h!!)
            SyncPlanner.Action.EMPTY -> Outcome.Nothing
            SyncPlanner.Action.UNREADABLE -> Outcome.Unreadable
        }
    }

    /** What [sync] would do for [game] against [head], without doing it (FIRST SYNC's summary). */
    fun preview(game: LocalGame, head: CloudHead?): SyncPlanner.Action {
        val local = facts(game)
        return SyncPlanner.plan(local, state[game.gameKey].base, head)
    }

    /** Before a game starts: [sync], then, for a game with nothing to sync yet, a same-named game's cloud save to offer. */
    fun syncOrSuggest(game: LocalGame, gameOpen: Boolean): Outcome {
        val out = sync(game, gameOpen = gameOpen)
        if (out !== Outcome.Nothing || gameOpen || state[game.gameKey].off) return out
        val family = SyncPlanner.titleFamily(game.title)
        if (family.isEmpty()) return out
        val from = runCatching { api.heads() }.getOrNull()
            ?.filter { it.gameKey != game.gameKey && it.platform == game.platform && SyncPlanner.titleFamily(it.title) == family }
            ?.maxByOrNull { it.updatedAt }
            ?: return out
        return Outcome.Suggest(game, from)
    }

    /**
     * USE IT / USE FOR ANOTHER GAME: [version] of another game ([fromKey]) becomes [game]'s newest cloud save, then its save
     * here (the one there backed up first).
     */
    fun copyInto(game: LocalGame, fromKey: String, version: CloudVersion?, from: CloudHead? = null): Outcome = guarded(game) {
        val vid = version?.id ?: from?.versionId ?: return@guarded Outcome.Nothing
        val sha = version?.sha1 ?: from!!.sha1
        val bytes = api.download(fromKey, vid)
        check(SaveFacts.sha1Of(bytes) == sha) { "the version's bytes don't match" }
        val h = api.head(game.gameKey)
        val summary = version?.summary ?: from?.summary
        val pushed = api.push(game.gameKey, SaveUpload(bytes, sha, game.platform, game.title, summary, VersionKind.RESTORED), h)
        write(game, bytes, pushed)
        Outcome.Downloaded
    }

    /** USE THIS DEVICE'S: the local save becomes the cloud's next rev; the cloud's old one stays in its history. */
    fun keepLocal(game: LocalGame): Outcome = guarded(game) {
        val local = facts(game) ?: return@guarded Outcome.Nothing
        val h = api.head(game.gameKey)
        upload(game, local, h, force = true)
    }

    /** USE THE CLOUD'S: the local save is kept in the cloud as a conflict version (30 days), then the cloud's comes down. */
    fun keepCloud(game: LocalGame): Outcome = guarded(game) {
        val h = api.head(game.gameKey) ?: return@guarded keepLocal(game)
        val bytes = readSave(game)
        if (bytes != null && !SaveFacts.isBlank(bytes) && SaveFacts.sha1Of(bytes) != h.sha1) {
            api.keepConflict(game.gameKey, upload(game, bytes, VersionKind.SAVE), state[game.gameKey].base?.rev ?: 0)
        }
        download(game, h)
    }

    /** DECIDE LATER: the game keeps its CONFLICT tag and plays its local save; asked again next time. */
    fun decideLater(game: LocalGame) = state.update(game.gameKey) { it.copy(conflict = true) }

    /** RESTORE in a game's history: [version] becomes the newest cloud save, then this device's (old one backed up). */
    fun restore(game: LocalGame, version: CloudVersion): Outcome = guarded(game) {
        val bytes = api.download(game.gameKey, version.id)
        check(SaveFacts.sha1Of(bytes) == version.sha1) { "the version's bytes don't match" }
        val h = api.head(game.gameKey)
        val pushed = api.push(game.gameKey, SaveUpload(bytes, version.sha1, game.platform, game.title, version.summary, VersionKind.RESTORED), h)
        write(game, bytes, pushed)
        Outcome.Downloaded
    }

    /** The game was just closed / put to sleep / is being played: send its save if it changed (never downloads here). */
    fun afterPlay(game: LocalGame): Outcome = sync(game, gameOpen = true)

    // ---- the work ----

    private fun upload(game: LocalGame, local: SaveFacts, h: CloudHead?, force: Boolean = false): Outcome {
        val bytes = readSave(game) ?: return Outcome.Nothing
        // The file may have changed since [local] was read: what goes up is what's read now.
        val now = SaveFacts.read(bytes, game.gameCode, game.retail)
        if (now.blank) return Outcome.Nothing
        if (now.unreadable && !force) return Outcome.Unreadable
        val pushed = try {
            api.push(game.gameKey, upload(game, bytes, VersionKind.SAVE, now), h)
        } catch (c: CloudConflict) {
            // Someone else got there first: plan again against what's there now.
            val head = c.head ?: return Outcome.Failed(CloudException(CloudException.Reason.REFUSED, "conflict without a head"))
            return if (now.sha1 == head.sha1) { mark(game, head); Outcome.InStep } else conflict(game, now, head, first = state[game.gameKey].base == null)
        }
        mark(game, pushed)
        return Outcome.Uploaded
    }

    private fun download(game: LocalGame, h: CloudHead): Outcome {
        val bytes = api.download(game.gameKey, h.versionId)
        if (SaveFacts.sha1Of(bytes) != h.sha1) throw CloudException(CloudException.Reason.REFUSED, "download didn't match")
        write(game, bytes, h)
        return Outcome.Downloaded
    }

    private fun conflict(game: LocalGame, local: SaveFacts, h: CloudHead, first: Boolean): Outcome {
        state.update(game.gameKey) { it.copy(conflict = true) }
        return Outcome.Conflict(game, local, h, first)
    }

    /** Backup, then tmp + fsync + atomic rename, then read back; the baseline moves only once the bytes are there. */
    private fun write(game: LocalGame, bytes: ByteArray, h: CloudHead) {
        val save = game.save
        if (save.isFile && save.length() > 0 && !hooks.backup(save)) {
            throw CloudException(CloudException.Reason.REFUSED, "no backup, so nothing was written")
        }
        save.parentFile?.mkdirs()
        val tmp = File(save.path + ".cloud.tmp")
        FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
        try {
            Files.move(tmp.toPath(), save.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(tmp.toPath(), save.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        if (!save.readBytes().contentEquals(bytes)) throw CloudException(CloudException.Reason.REFUSED, "the save didn't read back")
        mark(game, h)
        hooks.replaced(game)
    }

    private fun mark(game: LocalGame, h: CloudHead) = state.update(game.gameKey) {
        it.copy(base = Baseline(h.rev, h.sha1), syncedAt = api.serverNow(), conflict = false, problem = null)
    }

    private fun upload(game: LocalGame, bytes: ByteArray, kind: VersionKind, facts: SaveFacts = SaveFacts.read(bytes, game.gameCode, game.retail)) =
        SaveUpload(bytes, facts.sha1, game.platform, game.title, facts.summary, kind)

    private fun facts(game: LocalGame): SaveFacts? = readSave(game)?.let { SaveFacts.read(it, game.gameCode, game.retail) }

    private fun readSave(game: LocalGame): ByteArray? {
        val f = game.save
        if (!f.isFile || f.length() == 0L) return null
        if (f.length() > CloudLimits.maxSave(game.platform)) throw CloudException(CloudException.Reason.LIMIT, "save too big")
        return f.readBytes()
    }

    private fun olderSha1s(gameKey: String, head: CloudHead): Set<String> =
        runCatching { api.versions(gameKey).filter { it.id != head.versionId && it.kind != VersionKind.CONFLICT }.map { it.sha1 }.toSet() }
            .getOrDefault(emptySet())

    private inline fun guarded(game: LocalGame, block: () -> Outcome): Outcome = try {
        block()
    } catch (e: CloudException) {
        if (e.reason != CloudException.Reason.OFFLINE) state.update(game.gameKey) { it.copy(problem = e.reason.name) }
        Outcome.Failed(e)
    } catch (e: Exception) {
        state.update(game.gameKey) { it.copy(problem = e.message ?: e.javaClass.simpleName) }
        Outcome.Failed(CloudException(CloudException.Reason.REFUSED, e.message ?: "", e))
    }
}
