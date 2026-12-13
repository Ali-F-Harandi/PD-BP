package com.pokedaisy.app

import android.net.Uri
import androidx.activity.ComponentActivity
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.RomPatchFlow
import com.pokedaisy.app.n3ds.N3dsCart
import com.pokedaisy.app.n3ds.N3dsImage
import com.pokedaisy.app.n3ds.XyLegacyPatch
import java.io.File
import okio.Path.Companion.toOkioPath
import okio.source

/** Android document URIs, linked folders, archives, and library indexing for the shared patch flow. */
internal class AndroidRomPatches(activity: ComponentActivity, onAdded: (File) -> Unit) {
    private val owner = activity
    private val prefs by lazy { Prefs(activity) }
    private val importedDir by lazy { File(AppStorage.root(activity), "roms") }
    private val crcs by lazy { RomCrcs.cache(activity) }
    val flow = RomPatchFlow(
        find = { patch, patchName, progress ->
            val base = RomPatcher.findBase(RomFolder.allRomFiles(activity, prefs), patch.sourceSize, patch.sourceCrc, crcs, progress)
            base?.let {
                val platform = RomPatcher.platformOf(it)
                RomPatchFlow.Plan(
                    it.absoluteFile.toOkioPath(),
                    GameTitles.label(activity, prefs, it),
                    RomPatcher.outputDir(platform, it, prefs.romsFolders, importedDir).absoluteFile.toOkioPath(),
                    RomPatcher.outputName(patchName, RomPatcher.extensionFor(it, platform)),
                )
            }
        },
        write = { patch, plan, progress ->
            added(RomPatcher.apply(patch, plan.base.toFile(), plan.dir.toFile(), plan.name, progress))
        },
        onAdded = { onAdded(it.file.toFile()) },
    )

    /** The library's bookkeeping for a patched ROM that was just written (or was already there). */
    private fun added(result: RomPatcher.Result): RomPatchFlow.Result {
        val file = result.file
        val verdict = runCatching { CompanionSupport.verdict(file) }.getOrDefault(CompanionSupport.Verdict.UNSUPPORTED)
        val imported = file.absoluteFile.parentFile == importedDir.absoluteFile
        // An imported ROM the companion can't read stays out of the main library (HIDDEN GAMES can show it).
        if (imported && verdict == CompanionSupport.Verdict.UNSUPPORTED && !result.existed) {
            prefs.hiddenRoms = prefs.hiddenRoms + file.absolutePath
        }
        RomAdded.record(owner, listOf(file), initial = false)
        if (imported) RomFolder.checkImported(owner) else RomFolder.scan(owner, prefs)
        GameTitles.identify(owner, listOf(file))
        val support = when (verdict) {
            CompanionSupport.Verdict.SUPPORTED, CompanionSupport.Verdict.MATCHED, CompanionSupport.Verdict.KIT,
            CompanionSupport.Verdict.OFFICIAL_KIT -> RomPatchFlow.Support.LISTED
            CompanionSupport.Verdict.PARTIAL -> RomPatchFlow.Support.PARTIAL
            CompanionSupport.Verdict.TRYABLE -> RomPatchFlow.Support.TRYABLE
            CompanionSupport.Verdict.UNSUPPORTED -> RomPatchFlow.Support.UNLISTED
        }
        return RomPatchFlow.Result(file.toOkioPath(), result.existed, support, GameTitles.label(owner, prefs, file))
    }

    fun start(uri: Uri, name: String? = null) {
        if (RomIntake.isOwn(owner, uri)) return
        val fileName = name ?: RomUris.displayName(owner, uri) ?: "patch.bps"
        // The first bytes say which kind of patch it is; read off the UI thread like the rest.
        Thread {
            val head = runCatching {
                owner.contentResolver.openInputStream(uri)?.use { s -> ByteArray(4).also { s.read(it) } }
            }.getOrNull() ?: ByteArray(0)
            // A zip: a 3DS game's patch set, read where it is when the picker gave a real path (it's hundreds of MB).
            val zipped = head.size >= 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
            owner.runOnUiThread {
                when {
                    XdeltaPatch.looksLikeXdelta(head) -> flow.startOther { xdelta(uri, fileName) }
                    UpsPatch.looksLikeUps(head) -> flow.startOther { ups(uri, fileName) }
                    head.size >= 4 && head.copyOfRange(0, 4).decodeToString() == "PATC" -> flow.startOther { ips(uri, fileName) }
                    zipped -> flow.startOther {
                        val inPlace = RomUris.originalPath(owner, uri)?.let(::File)?.takeIf { it.isFile && it.canRead() }
                        if (inPlace != null) legacy(inPlace, fileName, temporary = false) else {
                            val copy = File(patchCache(), "patch.zip")
                            checkNotNull(owner.contentResolver.openInputStream(uri)).use { input ->
                                copy.outputStream().use { RomIntake.copyCapped(input, it, LEGACY_MAX_BYTES) }
                            }
                            legacy(copy, fileName, temporary = true)
                        }
                    }
                    else -> flow.start(fileName) { checkNotNull(owner.contentResolver.openInputStream(uri)).source() }
                }
            }
        }.start()
    }

    /** A patch set already on disk as [zip] (ADD A ROM FILE's copy): PATCH A ROM takes it from there. */
    fun startLegacy(zip: File, fileName: String) = flow.startOther { legacy(zip, fileName, temporary = true) }

    private fun patchCache(): File = File(owner.cacheDir, "patches").apply {
        mkdirs()
        listFiles()?.forEach { it.delete() }
    }

    /**
     * X Legacy / Y Legacy's patch set ([XyLegacyPatch]): the player's own decrypted Pokemon X / Y found by title id
     * and file list, the hack built from it as a new `.3ds` beside it.
     */
    private fun legacy(zip: File, fileName: String, temporary: Boolean): RomPatchFlow.Other {
        fun refuse(message: String): Nothing {
            if (temporary) zip.delete()
            throw RomPatchFlow.Refused(message)
        }
        if (!XyLegacyPatch.looksLikePatch(zip)) refuse(RomPatchFlow.messageFor(BpsPatch.Reason.NOT_BPS))
        if (!FeatureFlags.n3ds()) refuse(tr("This patch makes a 3DS game, and this build of the app doesn't play 3DS games."))
        val patch = try {
            XyLegacyPatch.open(zip)
        } catch (error: XyLegacyPatch.Refused) {
            refuse(legacyMessage(error.reason))
        }
        val vanilla = "Pokémon ${patch.game} (USA)"
        val outName = RomUris.sanitizeFileName(
            patch.displayName.replace('é', 'e') + (VERSION.find(fileName)?.let { " (v${it.groupValues[1]})" } ?: "") + ".3ds")
        var size = 0L
        var why: XyLegacyPatch.Reason? = null
        val info = RomPatchFlow.PatchInfo(fileName, 0, 0, 0, "", madeFor = tr("{0}, decrypted", vanilla))
        return RomPatchFlow.Other(
            info,
            find = { progress ->
                val carts = RomFolder.allRomFiles(owner, prefs).filter { it.extension.lowercase() in N3dsCart.EXTENSIONS }
                var found: File? = null
                carts.forEachIndexed { index, cart ->
                    if (found == null) {
                        val reason = runCatching { N3dsImage(cart).use(patch::mismatch) }.getOrDefault(XyLegacyPatch.Reason.WRONG_GAME)
                        if (reason == null) found = cart
                        // The most telling refusal: the right game, but encrypted or another dump.
                        else if (reason != XyLegacyPatch.Reason.WRONG_GAME || why == null) why = reason
                    }
                    progress((index + 1f) / carts.size)
                }
                found?.let { cart ->
                    size = cart.length()
                    val beside = cart.absoluteFile.parentFile?.takeIf { it.canWrite() }
                    RomPatchFlow.Plan(
                        cart.absoluteFile.toOkioPath(), GameTitles.label(owner, prefs, cart),
                        (beside ?: importedDir).absoluteFile.toOkioPath(), outName,
                        check = tr("Its title and file list match"),
                    )
                }
            },
            write = { plan, progress ->
                val dir = plan.dir.toFile().apply { mkdirs() }
                val out = File(dir, plan.name)
                try {
                    // The same hack built before is kept (it's gigabytes to make again).
                    if (N3dsCart.header(out)?.titleId == patch.titleId) added(RomPatcher.Result(out, existed = true)) else {
                        if (dir.usableSpace < size + patch.workBytes) {
                            throw RomPatchFlow.Refused(tr("There isn't enough free space: this game needs about {0}.", RomPatchFlow.sizeText(size + patch.workBytes)))
                        }
                        N3dsImage(plan.base.toFile()).use { base -> patch.build(base, File(dir, ".patch-work"), out, progress) }
                        added(RomPatcher.Result(out, existed = false))
                    }
                } catch (error: XyLegacyPatch.Refused) {
                    throw RomPatchFlow.Refused(legacyMessage(error.reason))
                } catch (error: OutOfMemoryError) {
                    throw RomPatchFlow.Refused(RomPatchFlow.messageFor(BpsPatch.Reason.TOO_BIG))
                } finally {
                    if (temporary) zip.delete()
                }
            },
            notFound = {
                when (why) {
                    XyLegacyPatch.Reason.ENCRYPTED -> tr("Your {0} is an encrypted dump, and the app can only read decrypted ones. Add a decrypted {0} (.3ds) to a ROMs folder, then try again.", vanilla)
                    XyLegacyPatch.Reason.WRONG_DUMP -> tr("Your {0} isn't the dump this patch was made from: its files don't have the sizes the patch lists. It needs the first version of the game, with no update in it.", vanilla)
                    else -> tr("This patch is for {0}, and no ROMs folder of yours has it. Add a decrypted {0} (.3ds) to a ROMs folder, then try again.", vanilla)
                }
            },
        )
    }

    private fun legacyMessage(reason: XyLegacyPatch.Reason): String = when (reason) {
        XyLegacyPatch.Reason.NOT_A_PATCH -> RomPatchFlow.messageFor(BpsPatch.Reason.NOT_BPS)
        XyLegacyPatch.Reason.DAMAGED -> RomPatchFlow.messageFor(BpsPatch.Reason.DAMAGED)
        XyLegacyPatch.Reason.UNSUPPORTED -> tr("This patch is a newer kind than the app reads. Update PokeDaisy, or ask for support.")
        XyLegacyPatch.Reason.WRONG_GAME, XyLegacyPatch.Reason.ENCRYPTED, XyLegacyPatch.Reason.WRONG_DUMP ->
            tr("The base game isn't the dump this patch was made from, so nothing was saved.")
        XyLegacyPatch.Reason.BAD_RESULT -> RomPatchFlow.messageFor(BpsPatch.Reason.BAD_RESULT)
    }

    private fun readPatch(uri: Uri): ByteArray = checkNotNull(owner.contentResolver.openInputStream(uri)).use { input ->
        val out = java.io.ByteArrayOutputStream()
        RomIntake.copyCapped(input, out, SMALL_PATCH_MAX_BYTES)
        out.toByteArray()
    }

    private fun planFor(base: File, fileName: String, check: String? = null): RomPatchFlow.Plan {
        val platform = RomPatcher.platformOf(base)
        return RomPatchFlow.Plan(
            base.absoluteFile.toOkioPath(), GameTitles.label(owner, prefs, base),
            RomPatcher.outputDir(platform, base, prefs.romsFolders, importedDir).absoluteFile.toOkioPath(),
            RomPatcher.outputName(fileName, RomPatcher.extensionFor(base, platform)), check = check,
        )
    }

    private fun readBase(base: File): ByteArray = RomArchive.open(base).use { it.readBytes() }

    /** A .ups patch: like a BPS one, its base found by its CRC32 among the library's ROMs. */
    private fun ups(uri: Uri, fileName: String): RomPatchFlow.Other {
        val patch = try { UpsPatch.parse(readPatch(uri)) } catch (error: BpsPatch.Error) {
            throw RomPatchFlow.Refused(RomPatchFlow.messageFor(error.reason))
        }
        val info = RomPatchFlow.PatchInfo(fileName, patch.sourceSize, patch.sourceCrc, patch.targetSize, "")
        return RomPatchFlow.Other(
            info,
            find = { progress ->
                RomPatcher.findBase(RomFolder.allRomFiles(owner, prefs), patch.sourceSize, patch.sourceCrc, crcs, progress)
                    ?.let { planFor(it, fileName) }
            },
            write = { plan, progress ->
                try {
                    val out = patch.apply(readBase(plan.base.toFile()))
                    progress(0.9f)
                    added(RomPatcher.writePatched(out, plan.dir.toFile(), plan.name)).also { progress(1f) }
                } catch (error: BpsPatch.Error) {
                    throw RomPatchFlow.Refused(RomPatchFlow.messageFor(error.reason))
                }
            },
            notFound = { tr("No ROM in your library fits this patch. Add its base ROM to your library or a ROMs folder, then try again.") },
        )
    }

    /**
     * An .ips patch. It names nothing of its base and checks nothing, so the base is one of the library's ROMs whose
     * patched result is a ROM the app knows by its SHA-1 (a supported hack); failing that, the one ROM of the retail
     * game the patch's file name names ("... FireRed ..."), said so in the window. Anything less, it won't guess.
     */
    private fun ips(uri: Uri, fileName: String): RomPatchFlow.Other {
        val patch = try { IpsPatch.parse(readPatch(uri)) } catch (error: BpsPatch.Error) {
            throw RomPatchFlow.Refused(RomPatchFlow.messageFor(error.reason))
        }
        val info = RomPatchFlow.PatchInfo(fileName, 0, 0, 0, "", madeFor = tr("A ROM the patch's name says, or one it makes a game the app knows"))
        fun letters(s: String) = s.lowercase().filter { it in 'a'..'z' }
        val wanted = IPS_GAMES.filter { letters(fileName).contains(it) }
        return RomPatchFlow.Other(
            info,
            find = { progress ->
                val all = RomFolder.allRomFiles(owner, prefs).distinctBy { it.absolutePath }
                    .filter { it.isFile && RomArchive.romSize(it) in (patch.extent.toLong() / 2)..BpsPatch.MAX_BYTES }
                val named = all.filter { f -> wanted.any { letters(GameTitles.label(owner, prefs, f)).contains(it) } }
                // Named ones first; at most a dozen read in full.
                val tries = (named + (all - named.toSet())).take(IPS_MAX_TRIES)
                var found: File? = null
                tries.forEachIndexed { i, rom ->
                    if (found == null) {
                        val sha = runCatching { sha1Hex(patch.apply(readBase(rom))) }.getOrNull()
                        if (sha != null && GameTitles.BY_SHA1.containsKey(sha)) found = rom
                    }
                    progress((i + 1f) / tries.size)
                }
                found?.let { planFor(it, fileName, check = tr("The patched ROM is one the app knows")) }
                    ?: named.singleOrNull()?.let { planFor(it, fileName, check = tr("Matched by the patch's name: an IPS patch can't be checked")) }
            },
            write = { plan, progress ->
                try {
                    val out = patch.apply(readBase(plan.base.toFile()))
                    progress(0.9f)
                    added(RomPatcher.writePatched(out, plan.dir.toFile(), plan.name)).also { progress(1f) }
                } catch (error: BpsPatch.Error) {
                    throw RomPatchFlow.Refused(RomPatchFlow.messageFor(error.reason))
                }
            },
            notFound = {
                tr("An IPS patch doesn't say which ROM it's for. Put the base game's name in the patch's file name (for example \"FireRed\"), keep one copy of that game in your library, then try again.")
            },
        )
    }

    private fun sha1Hex(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * An .xdelta patch: copied into the cache (it's read window by window, more than once), its base found by trying
     * the library's ROMs against its blocks' checksums.
     */
    private fun xdelta(uri: Uri, fileName: String): RomPatchFlow.Other {
        val copy = File(patchCache(), "patch.xdelta")
        checkNotNull(owner.contentResolver.openInputStream(uri)).use { input ->
            copy.outputStream().use { RomIntake.copyCapped(input, it, XDELTA_MAX_BYTES) }
        }
        val patch = try {
            XdeltaPatch.open(copy.toOkioPath())
        } catch (error: XdeltaPatch.Error) {
            copy.delete()
            throw RomPatchFlow.Refused(xdeltaMessage(error.reason))
        }
        if (patch.secondary != 0 && patch.secondary != XdeltaLzma.ID) {
            copy.delete()
            throw RomPatchFlow.Refused(xdeltaMessage(XdeltaPatch.Reason.UNSUPPORTED))
        }
        val info = RomPatchFlow.PatchInfo(
            fileName, patch.sourceExtent, 0, patch.targetSize, "",
            madeFor = patch.sourceName ?: tr("A ROM of {0} or more", RomPatchFlow.sizeText(patch.sourceExtent)),
        )
        var match: RomPatcher.XdeltaMatch? = null
        return RomPatchFlow.Other(
            info,
            find = { progress ->
                val found = RomPatcher.findXdeltaBase(patch, RomFolder.allRomFiles(owner, prefs), progress)
                match = found
                found.base?.let {
                    val platform = RomPatcher.platformOf(it)
                    RomPatchFlow.Plan(
                        it.absoluteFile.toOkioPath(),
                        GameTitles.label(owner, prefs, it),
                        RomPatcher.outputDir(platform, it, prefs.romsFolders, importedDir).absoluteFile.toOkioPath(),
                        RomPatcher.outputName(fileName, RomPatcher.extensionFor(it, platform)),
                        check = tr("All {0} blocks match", patch.windows.size),
                    )
                }
            },
            write = { plan, progress ->
                try {
                    added(RomPatcher.applyXdelta(patch, plan.base.toFile(), plan.dir.toFile(), plan.name, progress))
                } catch (error: XdeltaPatch.Error) {
                    throw RomPatchFlow.Refused(xdeltaMessage(error.reason))
                } finally {
                    copy.delete()
                }
            },
            notFound = {
                val found = match
                val closest = found?.closest
                val madeFrom = patch.sourceName?.let { " " + tr("The patch was made from: {0}", it) }.orEmpty()
                when {
                    !patch.checked -> tr("This patch was made without checksums, so the app can't tell which ROM it's for and won't guess. Ask the hack's maker for a patch with checksums.")
                    closest != null -> tr("The closest ROM in your library is {0}, but {1} of the patch's {2} blocks don't come out right with it: it's a different dump of the game. Add the exact ROM the patch was made from to your library or a ROMs folder, then try again.",
                        GameTitles.label(owner, prefs, closest), found.closestBad, patch.windows.size) + madeFrom
                    else -> tr("No ROM in your library fits this patch. Add its base ROM to your library or a ROMs folder (not inside a zip), then try again.") + madeFrom
                }
            },
        )
    }

    private fun xdeltaMessage(reason: XdeltaPatch.Reason): String = when (reason) {
        XdeltaPatch.Reason.NOT_XDELTA -> RomPatchFlow.messageFor(BpsPatch.Reason.NOT_BPS)
        XdeltaPatch.Reason.DAMAGED -> RomPatchFlow.messageFor(BpsPatch.Reason.DAMAGED)
        XdeltaPatch.Reason.UNSUPPORTED -> tr("This xdelta patch is packed in a way the app doesn't read yet.")
        XdeltaPatch.Reason.WRONG_SOURCE -> RomPatchFlow.messageFor(BpsPatch.Reason.BAD_RESULT)
    }

    private companion object {
        /** A DS hack's patch runs to tens of MB; past this it isn't one. */
        const val XDELTA_MAX_BYTES = 512L shl 20
        /** An IPS or UPS patch is read whole: far bigger than any GBA / DS hack's. */
        const val SMALL_PATCH_MAX_BYTES = 64L shl 20
        const val IPS_MAX_TRIES = 12
        /** The retail games an IPS patch's file name may name (matched against the library's titles). */
        val IPS_GAMES = listOf("firered", "leafgreen", "emerald", "ruby", "sapphire", "crystal", "yellow", "platinum",
            "heartgold", "soulsilver", "black", "white", "diamond", "pearl")
        /** X / Y Legacy's set is 300 MB. */
        const val LEGACY_MAX_BYTES = 1L shl 30
        /** "V1.0" in a patch set's file name. */
        val VERSION = Regex("""[Vv](\d+(?:\.\d+)+)""")
    }
}
