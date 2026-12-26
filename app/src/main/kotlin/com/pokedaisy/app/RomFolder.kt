package com.pokedaisy.app

import android.content.Context
import com.pokedaisy.app.companion.data.TelemetrySampler
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * The player's linked ROMs folders ([Prefs.romsFolders]): every ROM in them that the
 * second screen supports ([CompanionSupport]) joins the library and plays from
 * where it is - nothing is copied. Unsupported Pokémon games join too, tagged NOT SUPPORTED
 * ([CompanionSupport.looksPokemon]); other games don't. Checking a ROM can mean hashing 32 MB, so each
 * file's verdict is cached by path + size + modified time and a rescan (every
 * time the library opens) only looks at new or changed files. ROMs packed in
 * `.zip` / `.7z` archives count too ([RomArchive]).
 */
object RomFolder {

    // A getter: ROM_EXTENSIONS follows the DS / Game Boy switches, which LibraryActivity sets after this object may load.
    private val EXTENSIONS get() = RomArchive.ROM_EXTENSIONS + RomArchive.EXTENSIONS +
        // 3DS carts (FeatureFlags.n3ds): played in place, never unpacked or copied.
        (if (FeatureFlags.n3ds()) com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS else emptySet()) +
        // Wii discs (FeatureFlags.wii): played in place too.
        (if (FeatureFlags.wii()) com.pokedaisy.app.wii.WiiDisc.EXTENSIONS else emptySet())
    /** A 3DS cart: up to 4 GB (Pokemon X is 2). */
    private const val MAX_3DS_ROM_BYTES = 4L shl 30
    /** A Wii disc: up to a dual-layer disc's 8.5 GB (Battle Revolution's RVZ is 1). */
    private const val MAX_WII_ROM_BYTES = 9L shl 30
    private const val MAX_ROM_BYTES = 32L shl 20
    /** A DS cart: 512 MB at most (Platinum and HeartGold are 128, Black 256). */
    private const val MAX_DS_ROM_BYTES = 512L shl 20
    /** The folder itself plus a few levels: a frontend's tree nests (`ROMs/gba/Pokemon/Retail/`, GitHub #233). */
    private const val MAX_DEPTH = 6
    /** How often a long [scan] writes what it has checked so far. */
    private const val PARTIAL_SAVE_NANOS = 3_000_000_000L
    private const val FIRST_SAVE_NANOS = 700_000_000L
    /** Files a scan answers from their header alone. */
    private val HEADER_ONLY = com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS + com.pokedaisy.app.wii.WiiDisc.EXTENSIONS + "nds"

    /** A DS cart or an archive (which may hold one: GitHub #315, zipped DS games went missing) up to a DS cart's size. */
    private fun maxBytes(f: File): Long =
        if (f.extension.lowercase() in com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS) MAX_3DS_ROM_BYTES
        else if (f.extension.lowercase() in com.pokedaisy.app.wii.WiiDisc.EXTENSIONS) MAX_WII_ROM_BYTES
        else if (f.name.endsWith(".nds", ignoreCase = true) || RomArchive.isArchive(f)) MAX_DS_ROM_BYTES else MAX_ROM_BYTES

    /** [partial]: read through a PARTIAL best-effort match ([CompanionSupport.Verdict.PARTIAL]) - listed, tagged. */
    /** [tryable]: unsupported but a Gen 3 Pokémon base game - listed, tagged NOT SUPPORTED, so TRY BEST EFFORT is reachable. */
    /** [pokemon]: unsupported, any other Pokémon game ([CompanionSupport.looksPokemon]) - listed, tagged NOT SUPPORTED. */
    private class Entry(
        val size: Long, val modified: Long, val supported: Boolean,
        val partial: Boolean = false, val matched: Boolean = false, val tryable: Boolean = false, val pokemon: Boolean = false,
        /** An answer that may have changed (a best effort match or a game kit added or dropped, an app update that reads more
         * games; "0", from before TRYABLE existed): read again by the next scan, listed as it was until then ("?" after it). */
        val legacy: Boolean = false,
        /** A game on [com.pokedaisy.app.companion.data.BlockedGames]' list: its BLOCKED tag (written "B" while it plays
         * anyway, "X" while it's kept off). */
        val blocked: Boolean = false,
        /** Read through a game kit ([CompanionSupport.Verdict.KIT]): supported, its KIT tag ("K"; an official one's "O"). */
        val kit: Boolean = false,
        val officialKit: Boolean = false,
    ) {
        // A blocked game is listed too, BLOCKED over its name: it still plays as a plain game, and its saves and
        // backups stay in reach. Left out ("X"), it vanished from a linked folder (Discord / Reddit, 2026-12-03: a
        // Recharged Yellow player couldn't find the game or its save and lost the run in another emulator).
        val listed get() = supported || partial || tryable || pokemon || blocked

        /** This answer, to be read again by the next scan. */
        fun again() = Entry(size, modified, supported, partial, matched, tryable, pokemon, legacy = true, blocked = blocked, kit = kit, officialKit = officialKit)
    }

    /**
     * [entries] with every answer but the ones [stands] picks set to be read again. They keep their place in the library
     * meanwhile: they used to be dropped, so one game getting its best effort match took every game that wasn't fully
     * supported out of the library until a scan had hashed them all again (Discord, 2026-12-14).
     */
    private fun recheck(entries: Map<String, Entry>, stands: (Entry) -> Boolean): Map<String, Entry> =
        entries.mapValues { (_, e) -> if (e.legacy || stands(e)) e else e.again() }

    /**
     * [f]'s answer, never a lasting "not a game" for a file that couldn't be read just now (a card waking up, a permission not
     * there yet): that was kept by its size and date, so the game stayed out of the library for good. It keeps the answer it
     * had ([before]), else its name's, and the next scan reads it again.
     */
    private fun answerFor(before: Entry?, size: Long, modified: Long, f: File): Entry {
        val e = entryOf(size, modified, f)
        return if (e.listed || canRead(f)) e else unread(before, size, modified, CompanionSupport.namedPokemon(f))
    }

    private fun unread(before: Entry?, size: Long, modified: Long, named: Boolean): Entry =
        before?.takeIf { it.size == size && it.modified == modified }?.again()
            ?: Entry(size, modified, false, pokemon = named, legacy = true)

    private fun canRead(f: File): Boolean = runCatching { f.inputStream().use { it.read() >= 0 } }.getOrDefault(false)

    private fun entryOf(size: Long, modified: Long, f: File): Entry {
        val e = verdictEntry(size, modified, f)
        if (e.kit) return e
        val blocked = runCatching { CompanionSupport.listed(f) }.getOrNull() != null
        return if (blocked) Entry(size, modified, e.supported, blocked = true) else e
    }

    private fun verdictEntry(size: Long, modified: Long, f: File): Entry =
        when (runCatching { CompanionSupport.verdict(f) }.getOrDefault(CompanionSupport.Verdict.UNSUPPORTED)) {
            CompanionSupport.Verdict.SUPPORTED -> Entry(size, modified, true)
            CompanionSupport.Verdict.MATCHED -> Entry(size, modified, true, matched = true)
            CompanionSupport.Verdict.KIT -> Entry(size, modified, true, kit = true)
            CompanionSupport.Verdict.OFFICIAL_KIT -> Entry(size, modified, true, kit = true, officialKit = true)
            CompanionSupport.Verdict.PARTIAL -> Entry(size, modified, false, partial = true)
            CompanionSupport.Verdict.TRYABLE -> Entry(size, modified, false, tryable = true)
            CompanionSupport.Verdict.UNSUPPORTED ->
                Entry(size, modified, false, pokemon = runCatching { CompanionSupport.looksPokemon(f) }.getOrDefault(false))
        }

    /** The library: imported ROMs (`files/roms/`), then the linked folders' supported
     * ones from the last scan - minus hidden ones ([Prefs.hiddenRoms]) and any whose
     * file name an imported ROM already has (covers and names are keyed by file
     * name). Cheap: reads the cache, never a ROM. */
    fun libraryRoms(context: Context, prefs: Prefs): List<File> {
        val hidden = prefs.hiddenRoms
        val imported = importedRoms(context).filter { it.absolutePath !in hidden }
        // Only a listed copy stands in for the linked file: a hidden one used to hide that file too.
        val names = imported.mapTo(HashSet()) { it.name }
        val linked = found(context, prefs).filter { it.name !in names }
        return (imported + linked).sortedByLabel(context, prefs)
    }

    /** The hidden ROMs that are still there to show again (imported or in a linked folder). */
    fun hiddenRoms(context: Context, prefs: Prefs): List<File> =
        prefs.hiddenRoms.map(::File).filter { it.isFile }.sortedByLabel(context, prefs)

    /** Alphabetical by the library's names, accents aside ("Pokemon" next to "Pokémon"). Each name is looked up once (a
     * comparator asking for both sides' names did it n log n times, two file stats each). */
    private fun List<File>.sortedByLabel(context: Context, prefs: Prefs): List<File> {
        val collator = java.text.Collator.getInstance().apply { strength = java.text.Collator.PRIMARY }
        return map { it to collator.getCollationKey(GameTitles.label(context, prefs, it)) }.sortedBy { it.second }.map { it.first }
    }

    private fun importedRoms(context: Context): List<File> =
        File(AppStorage.root(context), "roms").listFiles { f ->
            f.isFile && listsName(f.name)
        }?.toList().orEmpty()

    /**
     * Whether a file called [name] can be a game the library lists: a ROM extension, and never a dot file - macOS leaves a
     * "._<name>" beside every file it copies to a card (its metadata, a few KB), which read as an unsupported game.
     */
    internal fun listsName(name: String): Boolean =
        !name.startsWith(".") && name.substringAfterLast('.', "").lowercase() in EXTENSIONS

    /** Supported, not hidden, still-present ROMs of the linked folders (or of [folder] alone), per the last scan. */
    fun found(context: Context, prefs: Prefs, folder: String? = null): List<File> {
        val roots = folder?.let(::listOf) ?: prefs.romsFolders
        if (roots.isEmpty()) return emptyList()
        val hidden = prefs.hiddenRoms
        // A folder that's gone (an SD card taken out) is checked once, never each game in it: the library asks for this on
        // the UI thread, and a stat per game on a slow card a scan was reading at full speed froze it (Crashlytics,
        // 1.7.1-beta.2: an ANR on a SHARP phone, the scan hashing a hack). A file deleted by hand goes with the next scan.
        return foundPaths(load(context).mapValues { it.value.listed }, roots, hidden) { File(it).isDirectory }.map(::File)
    }

    /** [found]'s rule on the cache's (path to listed) answers: listed, under a linked folder that's [present] (asked once
     * a folder), not hidden. */
    internal fun foundPaths(listed: Map<String, Boolean>, roots: List<String>, hidden: Set<String>, present: (String) -> Boolean): List<String> {
        val here = roots.filter(present)
        return listed.filter { (path, ok) -> ok && here.any { under(path, it) } && path !in hidden }.keys.toList()
    }

    /**
     * With LOOK FOR NEW GAMES off, whether the library has to look anyway: the last scan never finished, an app update or a
     * changed kit has answers read again, or a linked folder was never looked through. Reads the cache file: off the UI thread.
     */
    fun owesScan(context: Context, prefs: Prefs): Boolean =
        prefs.romsFolders.isNotEmpty() && (prefs.romScanOwed || owes(runCatching { cacheFile(context).readLines() }.getOrDefault(emptyList()), prefs.romsFolders))

    /** [owesScan]'s rule on a cache file's [lines] (tests). */
    internal fun owes(lines: List<String>, roots: List<String>): Boolean =
        SUPPORTED !in lines || BLOCKED !in lines || lines.any { it.endsWith("?") } || roots.any { r -> lines.none { it.startsWith("$r/") } }

    /** [owes] over [lines] under this version's header lines (tests). */
    internal fun owesNow(lines: List<String>, roots: List<String>): Boolean = owes(listOf(SUPPORTED, BLOCKED) + lines, roots)

    /** The size and date the last scan (or [checkImported]) saw [path] at, from the cache: no read of the file itself
     * (the library's names, [GameTitles.title], ask for every game on the UI thread). Null for a file it doesn't know. */
    fun scannedStat(context: Context, path: String): Pair<Long, Long>? = load(context)[path]?.let { it.size to it.modified }

    /** Every ROM file the app knows, whatever its verdict: imported ones and the linked folders' from the last scan,
     * hidden ones too - where PATCH A ROM looks for a patch's base ROM ([RomPatcher.findBase]). Cheap, the cache only. */
    fun allRomFiles(context: Context, prefs: Prefs): List<File> {
        val roots = prefs.romsFolders
        val linked = load(context).keys.filter { path -> roots.any { under(path, it) } }.map(::File)
        return (importedRoms(context) + linked + prefs.hiddenRoms.map(::File)).filter { it.isFile }.distinctBy { it.absolutePath }
    }

    /** Whether [rom] came from a linked folder (the player's own file: HIDE only, no DELETE). */
    fun isLinked(prefs: Prefs, rom: File): Boolean =
        prefs.romsFolders.any { under(rom.absolutePath, it) }

    /** Whether DELETE may take [rom] away: a file the app holds itself (added with +, in its own roms folder). A game a
     * frontend opened, or one whose folder was just unlinked, is in no linked folder but still the player's own file. */
    fun isImported(context: Context, prefs: Prefs, rom: File): Boolean =
        heldByApp(rom.absolutePath, File(AppStorage.root(context), "roms").absolutePath, prefs.romsFolders)

    internal fun heldByApp(path: String, importedDir: String, linked: List<String>): Boolean =
        under(path, importedDir) && linked.none { under(path, it) }

    private fun under(path: String, root: String) = path.startsWith("$root/")

    /** The linked folder [path] is already part of (itself, or one it sits in), else null: linking it again
     * would only look through the same files twice. */
    fun coveredBy(folders: List<String>, path: String): String? {
        val p = File(path).absolutePath
        val c = canonical(p)
        return folders.firstOrNull { p == it || under(p, it) || canonical(it).let { f -> c == f || under(c, f) } }
    }

    /** [folders] with [path] linked too (not [coveredBy] one of them): the folders inside it go, it covers them now. */
    fun withFolder(folders: List<String>, path: String): List<String> {
        val p = File(path).absolutePath
        val c = canonical(p)
        return folders.filterNot { under(it, p) || under(canonical(it), c) } + p
    }

    /** [path] with links resolved (/sdcard is /storage/emulated/0): two linked folders that are one folder under two names
     * listed every ROM twice (a player's report after updating from 1.3, Discord 2026-11-14). */
    internal fun canonical(path: String): String = runCatching { File(path).canonicalPath }.getOrDefault(File(path).absolutePath)

    /** What a [scan] saw: the supported ROMs it found that the previous one didn't
     * have, how many ROM files it looked at and how many of those are supported;
     * [unreadable] are the folders it couldn't read at all, [readable] is false while there's one. */
    class ScanResult(val added: List<File>, val files: Int, val supported: Int, val unreadable: List<String> = emptyList()) {
        val readable get() = unreadable.isEmpty()
    }

    /**
     * Walks the linked folders and checks every new or changed ROM file. Blocking
     * (may hash several 32 MB files) - never on the UI thread. [onProgress] gets
     * (checked, total) as it goes. A folder that can't be read (no All files
     * access, SD card out) keeps its games from the scan before. [onSaved] runs (on the scan's thread) each time a long
     * scan has saved what it checked so far, so the library can list those games before the scan ends. [onNew] runs once, before
     * the first file that has to be read: a scan of files all known from before is over in a moment. [onFile] runs before each
     * file that has to be read, so the page says what it's on from the start (a slow or busy SD card took minutes over the
     * first, with nothing to show for it: the user's report on the Duo Lite, 2026-12-20).
     */
    @Synchronized
    fun scan(
        context: Context, prefs: Prefs, onSaved: () -> Unit = {}, onNew: () -> Unit = {},
        onFile: (checked: Int, total: Int, file: File) -> Unit = { _, _, _ -> }, onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): ScanResult {
        val folders = prefs.romsFolders
        if (folders.isEmpty()) return ScanResult(emptyList(), 0, 0)
        val (roots, unreadable) = folders.map(::File).partition { it.listFiles() != null }
        val unread = unreadable.map { it.path }
        if (roots.isEmpty()) return ScanResult(emptyList(), 0, 0, unread)
        prefs.romScanOwed = true
        val candidates = roots.flatMap { root ->
            root.walkTopDown().maxDepth(MAX_DEPTH)
                .onEnter { it == root || !it.name.startsWith(".") }
                .filter { f ->
                    f.isFile && listsName(f.name) &&
                        f.length() in 0x200L..maxBytes(f)
                }
                .toList()
        }.distinctBy { canonical(it.path) }   // one file reached through two linked names: listed once
        applyKitChange(context)
        val old = load(context)
        val fresh = LinkedHashMap<String, Entry>()
        var savedAt = System.nanoTime()
        // An empty library gets its first games sooner.
        var saveAfter = if (old.values.none { it.listed }) FIRST_SAVE_NANOS else PARTIAL_SAVE_NANOS
        var reading = false
        // The quick ones first, so the library fills at once: files known from before, then those a header settles (DS, 3DS and
        // Wii games, never hashed here), then the rest by how much there is to read.
        val ordered = candidates.map { it to it.length() }.sortedWith(
            compareBy({ (f, size) -> if (old[f.absolutePath]?.size == size) 0 else if (f.extension.lowercase() in HEADER_ONLY) 1 else 2 }, { it.second }),
        )
        ordered.forEachIndexed { i, (f, _) ->
            val size = f.length()
            val modified = f.lastModified()
            val cached = old[f.absolutePath]?.takeIf { it.size == size && it.modified == modified && !it.legacy }
            if (cached == null && !reading) { reading = true; onNew() }
            if (cached == null) onFile(i, ordered.size, f)
            fresh[f.absolutePath] = cached
                ?: answerFor(old[f.absolutePath], size, modified, f)
            // A long scan keeps what it has checked so far: closed halfway, the next one starts from there, and the
            // library lists the games already checked meanwhile.
            if (cached == null && System.nanoTime() - savedAt > saveAfter) {
                saveAfter = PARTIAL_SAVE_NANOS
                save(context, LinkedHashMap(old).apply { putAll(fresh) })
                savedAt = System.nanoTime()
                onSaved()
            }
            onProgress(i + 1, candidates.size)
        }
        // For a bug report about games that went missing: what there was and what became of it, never a file's name.
        android.util.Log.i(Diagnostics.TAG, "scan: " + summary(fresh.map { (path, e) -> path to line(path, e).substringAfterLast('\t') }) +
            " | folders=${roots.size} unreadable=${unread.size} all files access=${StorageAccess.hasAllFilesAccess(context)}")
        // Imported ROMs' verdicts ([checkImported]) live in the same cache, and so do an unreadable folder's.
        for ((path, e) in old) if (roots.none { under(path, it.path) }) fresh.putIfAbsent(path, e)
        save(context, fresh)
        prefs.romScanOwed = false
        return ScanResult(
            added = fresh.filter { (path, e) -> e.listed && old[path]?.listed != true }.map { File(it.key) },
            files = fresh.size,
            supported = fresh.values.count { it.supported },
            unreadable = unread,
        )
    }

    /**
     * Checks imported ROMs (`files/roms/`, the ones added with "add anyway?" included) into the
     * verdict cache, for the library's NOT SUPPORTED tag ([unsupported]). Blocking; only new or
     * changed files are read.
     */
    @Synchronized
    fun checkImported(context: Context) {
        applyKitChange(context)
        val old = load(context)
        val fresh = LinkedHashMap(old)
        var changed = false
        for (f in importedRoms(context)) {
            val size = f.length()
            val modified = f.lastModified()
            if (old[f.absolutePath]?.let { it.size == size && it.modified == modified && !it.legacy } == true) continue
            fresh[f.absolutePath] = answerFor(old[f.absolutePath], size, modified, f)
            changed = true
        }
        if (changed) save(context, fresh)
    }

    /** A scan's answers counted by file type ("nds 4: 3x1 1xU?"), for the log: the codes are [line]'s. */
    internal fun summary(answers: List<Pair<String, String>>): String =
        answers.groupBy { it.first.substringAfterLast('.', "").lowercase() }.toSortedMap().entries.joinToString(", ") { (ext, of) ->
            "$ext ${of.size}: " + of.groupingBy { it.second }.eachCount().toSortedMap().entries.joinToString(" ") { (code, n) -> "${n}x$code" }
        }.ifEmpty { "no games" }

    /** The cache line a file that couldn't be read gets, for tests: [before] is its line from the scan before, if any. */
    internal fun unreadLine(before: String?, path: String, size: Long, modified: Long, named: Boolean): String =
        line(path, unread(before?.let { parseCache(listOf(SUPPORTED, BLOCKED, it)).values.single() }, size, modified, named))

    /** Paths the cache knows the second screen can't read - cheap, never reads a ROM. */
    fun unsupported(context: Context): Set<String> =
        load(context).filterValues { !it.supported && !it.partial }.keys

    /** Paths of games on [com.pokedaisy.app.companion.data.BlockedGames]' list - the BLOCKED tag (over NOT SUPPORTED). */
    fun blocked(context: Context): Set<String> =
        load(context).filterValues { it.blocked }.keys

    /** Paths read through a game kit - the KIT tag. */
    fun kits(context: Context): Set<String> =
        load(context).filterValues { it.kit && !it.officialKit }.keys

    /** Paths read through an official game kit - the OFFICIAL KIT tag. */
    fun officialKits(context: Context): Set<String> =
        load(context).filterValues { it.officialKit }.keys

    /**
     * The game kits changed (one added, turned off or deleted, GameKitFiles): every answer but the app's own SUPPORTED
     * is read again on the next scan (a kit's game may now be one, or not any more). At once, on any thread: a running
     * [scan] holds the lock while it hashes ROMs, and DELETE / TURN IT OFF waited for it on the UI thread until Android
     * called the app not responding (Crashlytics, 1.6.2 to 1.7.2: up to 10 people). The change is noted, then made by whoever
     * has the lock next: the thread started here, or the scan that reads the games again ([applyKitChange]).
     */
    fun forgetVerdicts(context: Context) {
        val app = context.applicationContext
        kitsChanged.set(true)
        Thread({ runCatching { applyKitChange(app) } }, "pokedaisy-rom-forget").start()
    }

    private val kitsChanged = java.util.concurrent.atomic.AtomicBoolean()

    /** Under the lock, before the cache is read for a scan: a scan that got it first would take the old answers for good. */
    @Synchronized
    private fun applyKitChange(context: Context) {
        if (kitsChanged.getAndSet(false)) save(context, recheck(load(context)) { it.supported && !it.kit && !it.matched })
    }

    /** Paths read through a PARTIAL best-effort match - the PARTIALLY SUPPORTED tag. */
    fun partial(context: Context): Set<String> =
        load(context).filterValues { it.partial }.keys

    /**
     * A best-effort match was kept or forgotten ([com.pokedaisy.app.companion.data.BestEffortStore]):
     * the next scan reads the verdicts that could change (all but SUPPORTED) again.
     */
    @Synchronized
    fun forgetUnsupported(context: Context) {
        save(context, recheck(load(context)) { it.supported && !it.matched })
    }

    /** Where best effort keeps its matches, and the verdicts to drop when one changes. Each activity's onCreate. */
    fun useBestEffortStore(context: Context) {
        val app = context.applicationContext
        com.pokedaisy.app.companion.data.BestEffortStore.dir = app.filesDir.toOkioPath()
        com.pokedaisy.app.companion.data.BestEffortStore.onChanged = {
            // Never on the UI thread: a running scan holds the lock while it hashes ROMs (see [forgetLater]).
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                Thread({ runCatching { forgetUnsupported(app) } }, "pokedaisy-rom-forget").start()
            } else forgetUnsupported(app)
        }
    }

    /** [forget] on a thread of its own: a running [scan] holds the lock while it hashes ROMs, and REMOVE waiting for it
     * on the UI thread froze Settings until Android called it not responding (Crashlytics, 1.3.3). The folder's games
     * leave the library at once anyway: they're listed by the linked folders. */
    fun forgetLater(context: Context, folder: String) {
        val app = context.applicationContext
        Thread({ runCatching { forget(app, folder) } }, "pokedaisy-rom-forget").start()
    }

    /** Forgets [folder]'s cached verdicts (it was unlinked): linked again, it is read from scratch. Blocking. */
    @Synchronized
    fun forget(context: Context, folder: String) {
        val old = load(context)
        val kept = old.filterKeys { !under(it, folder) }
        if (kept.size != old.size) save(context, kept)
    }

    private fun cacheFile(context: Context) = File(context.filesDir, "rom-folder-scan.tsv")

    /** Which games the companion supported when the cache was written ([CompanionSupport]'s sets, the retail dumps it
     * takes as retail and the DS carts by code and revision: a ROM it turned away before is checked again - a Black cart
     * linked before Black was supported stayed out of the library). */
    internal val SUPPORTED_GAMES: List<String> =
        // "pokemon": the cache from before unsupported Pokémon games were listed ([Entry.pokemon]) read again once.
        listOf("pokemon") + TelemetrySampler.SUPPORTED_HACK_SHA1S.sorted() + TelemetrySampler.SUPPORTED_GB_SHA1S.sorted() +
            com.pokedaisy.app.companion.data.RETAIL_DUMPS.map { it.sha1 } +
            TelemetrySampler.NDS_GAMES.map { (code, rev) -> "$code:$rev" }.sorted() +
            com.pokedaisy.app.companion.data.OriginHeartGold.V4_0_3_EN_RC8_SHA1 +
            // Hasep by its table (RomSupportClassifier), so a Hasep ROM turned away before is read again.
            // Boundless Black 2's builds and the search for one the app doesn't know: turned away before, read again.
            com.pokedaisy.app.companion.data.BoundlessBlack2.SUPPORT_STAMP +
            "hasep:${com.pokedaisy.app.companion.data.HasepSymbols.FORMAT_VERSION}.${com.pokedaisy.app.companion.data.HasepSymbols.LAYOUT_VERSION}" +
            // The 3DS carts and the Wii's: left out, Ultra Sun kept its NOT SUPPORTED tag after the update that added it
            // (a player's report, 1.7.2-beta.1).
            com.pokedaisy.app.n3ds.N3dsCart.SUPPORTED.map { "n3ds:$it" }.sorted() +
            com.pokedaisy.app.wii.WiiDisc.SUPPORTED.map { "wii:$it" }.sorted()

    private val SUPPORTED = "#supported\t" + Integer.toHexString(SUPPORTED_GAMES.hashCode())

    /** Which games were blocked when the cache was written ([com.pokedaisy.app.companion.data.BlockedGames]): a newly
     * blocked game may sit in it as SUPPORTED, so on a change every answer is read again (once, after that update). */
    private val BLOCKED get() = "#blocked\t" + com.pokedaisy.app.companion.data.BlockedGames.stamp

    private fun load(context: Context): Map<String, Entry> {
        val f = cacheFile(context)
        if (!f.isFile) return emptyMap()
        // Read again only when the file (or what its answers depend on) changed: the library asked for it several times
        // each time it came back, every time parsing the whole file on the UI thread.
        val stamp = "${f.length()}:${f.lastModified()}:${com.pokedaisy.app.companion.kits.GameKitRegistry.enabled}:${com.pokedaisy.app.companion.data.BlockedGames.stamp}"
        loaded?.takeIf { it.first == stamp }?.let { return it.second }
        return runCatching { parseCache(f.readLines()) }.getOrDefault(emptyMap()).also { loaded = stamp to it }
    }

    /** [load]'s last answer and the file stamp it was read at; [save] drops it (a rewrite within the clock's second keeps
     * the time). */
    @Volatile private var loaded: Pair<String, Map<String, Entry>>? = null

    /** The paths [load] keeps from a cache file's [lines], for tests: which answers stand after an app update. */
    internal fun cachedPaths(lines: List<String>): Set<String> = parseCache(lines).filterValues { !it.legacy }.keys

    /** A cache file's lines after a best effort match changed ([forgetUnsupported]), for tests. */
    internal fun linesAfterMatchChange(lines: List<String>): List<String> =
        recheck(parseCache(listOf(SUPPORTED, BLOCKED) + lines)) { it.supported && !it.matched }.map { (path, e) -> line(path, e) }

    /** The paths a cache file's [lines] list in the library, after this version's header lines (tests). */
    internal fun listedPaths(lines: List<String>): Set<String> =
        parseCache(listOf(SUPPORTED, BLOCKED) + lines).filterValues { it.listed }.keys

    /** [listedPaths] under the header lines the file has (tests: one an older version wrote). */
    internal fun listedPathsAsWritten(lines: List<String>): Set<String> = parseCache(lines).filterValues { it.listed }.keys

    private fun parseCache(lines: List<String>): Map<String, Entry> {
        // Written before a game got its companion (an app update): only SUPPORTED answers still stand, the rest are read
        // again (and stay listed meanwhile: dropped, an updated library lost its hacks until the scan was through).
        val stale = SUPPORTED !in lines
        // Written before the blocked list changed (1.5.x's has no #blocked line at all): only a file the size of a blocked
        // game is read again. 1.6.0 dropped the whole cache here, and an updated library stood empty ("No ROMs yet")
        // for the minutes a full rescan of a big folder took, from zero again if the app was closed meanwhile.
        val blockedStale = BLOCKED !in lines
        return lines.mapNotNull { line ->
            val p = line.split('\t')
            if (p.size != 4) return@mapNotNull null
            val size = p[1].toLongOrNull() ?: return@mapNotNull null
            val modified = p[2].toLongOrNull() ?: return@mapNotNull null
            val code = p[3].removeSuffix("?")
            val again = code != p[3] || (stale && code != "1") ||
                (blockedStale && com.pokedaisy.app.companion.data.BlockedGames.mayList(size))
            // A kit's answer stands only while kits are read (their list changing has them read again: forgetVerdicts).
            if ((code == "K" || code == "O") && !com.pokedaisy.app.companion.kits.GameKitRegistry.enabled) return@mapNotNull null
            // An archive listed as another Pokémon game ("N") before such a listing needed a ROM of ours inside it (a
            // zipped N64 game showed under GBA) is checked once more; one checked since is "Z".
            val oldArchive = code == "N" && RomArchive.isArchive(File(p[0]))
            // A 3DS cart left out ("U") is read again: a Pokemon cart is listed by its header now (an encrypted dump
            // went missing); its header is two small reads.
            val unlisted3ds = code == "U" && p[0].substringAfterLast('.').lowercase() in com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS
            p[0] to Entry(
                size, modified, code == "1" || code == "M" || code == "B" || code == "K" || code == "O", partial = code == "P", matched = code == "M",
                tryable = code == "T", pokemon = code == "N" || code == "Z", legacy = again || code == "0" || oldArchive || unlisted3ds,
                blocked = code == "B" || code == "X", kit = code == "K" || code == "O", officialKit = code == "O",
            )
        }.toMap()
    }

    /** One game's line in the cache file: its path, size, date and answer. */
    private fun line(path: String, e: Entry): String {
        val code = when {
            e.blocked -> if (e.supported) "B" else "X"
            e.officialKit -> "O"
            e.kit -> "K"
            e.matched -> "M"
            e.supported -> "1"
            e.partial -> "P"
            e.tryable -> "T"
            e.pokemon -> if (RomArchive.isArchive(File(path))) "Z" else "N"
            else -> "U"
        }
        return "$path\t${e.size}\t${e.modified}\t$code${if (e.legacy) "?" else ""}"
    }

    private fun save(context: Context, entries: Map<String, Entry>) {
        loaded = null
        val f = cacheFile(context)
        val tmp = File(f.parentFile, "${f.name}.tmp")
        runCatching {
            tmp.writeText(SUPPORTED + "\n" + BLOCKED + "\n" + entries.entries.joinToString("") { (path, e) ->
                line(path, e) + "\n"
            })
            tmp.renameTo(f)
        }
    }
}
