package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.i18n.tr
import okio.FileSystem
import okio.Path
import okio.SYSTEM

/**
 * The DEX's AREA > ALL MY GAMES: which of the player's games have a Pokémon, and where. One small text file a game
 * ([of], [text]), so a page opens without reading a ROM again.
 *
 * The decoders read one game at a time through the globals in ActiveTables, so a game that isn't running is never read in
 * the process that plays one: Android reads the others in a process of its own (CatchIndexService, over [RomFileCore]).
 * The running game writes its own file wherever the app is ([of] with its live tables).
 */
class CatchIndex(
    val game: GameKind,
    val language: Char,
    /** Its Pokémon aren't the official games' (Mariomon, Clover): matched by name, its dex numbers mean something else. */
    val ownPokemon: Boolean,
    val mons: List<Mon>,
) {
    /** A place it's met at: [place] as [placeKey] has it; [gift] = not in the wild. */
    class Spot(val place: String, val method: WildMethod?, val gift: AreaKind?, val minLevel: Int, val maxLevel: Int, val percent: Int, val times: Int)

    /** [form]: another form of dex number [national] (a regional one), not the usual one. */
    class Mon(val national: Int, val form: Boolean, val name: String, val spots: List<Spot>)

    fun text(): String = buildString {
        append(HEADER).append('\n').append("g\t").append(game.name).append('\t').append(language).append('\t').append(if (ownPokemon) 1 else 0).append('\n')
        for (m in mons) {
            append("m\t").append(m.national).append('\t').append(if (m.form) 1 else 0).append('\t').append(clean(m.name)).append('\n')
            for (s in m.spots) {
                append("s\t").append(clean(s.place)).append('\t').append(s.method?.name ?: s.gift?.name.orEmpty())
                listOf(s.minLevel, s.maxLevel, s.percent, s.times).forEach { append('\t').append(it) }
                append('\n')
            }
        }
    }

    /**
     * This game's entries for dex number [national] named [name] in a game that's [ownPokemon] or not, the usual form
     * first. By number between games with the official Pokémon (their names differ by language), else by name.
     */
    fun find(national: Int, name: String, ownPokemon: Boolean): List<Mon> {
        val byName = this.ownPokemon || ownPokemon || national > LAST_OFFICIAL
        val want = nameKey(name)
        return mons.filter { if (byName) want.isNotEmpty() && nameKey(it.name) == want else it.national == national }.sortedBy { it.form }
    }

    companion object {
        /** Bumped when what's kept changes: files of another version are made again. */
        private const val HEADER = "pokedaisy-catch 1"
        private const val LAST_OFFICIAL = 1025

        private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').trim()

        /** Gen 3's names are ten letters at most, and hacks write them in either case. */
        internal fun nameKey(s: String) = s.uppercase().filter { it.isLetterOrDigit() || it == '♀' || it == '♂' }.take(10)

        /** [text]'s entries, only those dex number [national] or [name] could mean when given: a page needs one of hundreds. */
        fun parse(text: String, national: Int = 0, name: String = ""): CatchIndex? = runCatching {
            if (!current(text)) return null
            val want = nameKey(name)
            val mons = ArrayList<Mon>()
            var spots: ArrayList<Spot>? = null
            var g: List<String>? = null
            var at = HEADER.length + 1
            while (at < text.length) {
                val end = text.indexOf('\n', at).let { if (it < 0) text.length else it }
                when (text[at]) {
                    'g' -> g = text.substring(at, end).split('\t')
                    'm' -> {
                        val p = text.substring(at, end).split('\t')
                        val n = p[1].toInt()
                        spots = if (national == 0 || n == national || nameKey(p[3]) == want) ArrayList<Spot>().also { mons.add(Mon(n, p[2] == "1", p[3], it)) } else null
                    }
                    's' -> spots?.let { list ->
                        val p = text.substring(at, end).split('\t')
                        list.add(Spot(p[1], WildMethod.entries.firstOrNull { it.name == p[2] }, AreaKind.entries.firstOrNull { it.name == p[2] },
                            p[3].toInt(), p[4].toInt(), p[5].toInt(), p[6].toInt()))
                    }
                }
                at = end + 1
            }
            val game = g ?: return null
            CatchIndex(GameKind.valueOf(game[1]), game[2][0], game[3] == "1", mons)
        }.getOrNull()

        /** Whether [text] is a file this version wrote (its first line is enough). */
        fun current(text: String): Boolean = text.startsWith("$HEADER\n")

        /** A place as the file keeps it: its name in the game's own words, "@group.num" for a map with none, "#n" for a nameless section. */
        private fun placeKey(game: GameKind, section: Int, world: Boolean): String {
            if (section < 0) return "@${(-1 - section) shr 8}.${(-1 - section) and 0xFF}"
            return (if (world) areaSectionName(game, section) else null)?.takeIf { it.isNotBlank() }
                ?: sectionName(section).ifBlank { "#$section" }
        }

        fun placeName(key: String): String = when {
            key.startsWith("@") -> tr("MAP {0}", key.drop(1))
            key.startsWith("#") -> tr("AREA {0}", key.drop(1))
            else -> key
        }

        /** The guide world of the game being read, where its wild sets live outside the ROM tables (a DS or Game Boy game's). */
        fun world(): GuideWorld? = gameGuide(guideId(activeGame, null))?.world

        /** Whether the Pokémon of the game being read are its own: most of its first 251 dex numbers aren't FireRed's names
         * (told in English games only). */
        fun ownPokemonOf(t: PokedexTables?): Boolean {
            if (romLanguage != 'E' || t == null) return false
            val names = (1..251).mapNotNull { n -> PokedexSource.speciesFor(t, n).takeIf { it > 0 }?.let { n to nameKey(speciesName(it)) } }
            return names.size >= 20 && names.count { (n, name) -> name == nameKey(speciesNames[n].orEmpty()) } * 2 < names.size
        }

        /**
         * The game being read now ([activeGame] and its globals): its wild Pokémon ([DexDetails]) and the gifts, eggs and
         * trades of its area data. Null = nothing to say about it. Reads the ROM: never on the UI thread.
         */
        fun of(g: GuideTables?, t: PokedexTables?): CatchIndex? {
            val game = activeGame
            val world = if (g == null) world() else null
            val spots = when {
                g != null -> DexDetails.allCatchSpots(g)
                world != null && DexDetails.hasWorldSpots(world) -> DexDetails.allWorldSpots(world, game)
                else -> null
            } ?: return null
            // A GBA game's species ids are its own: without its dex tables nothing says which Pokémon they are.
            if (g != null && t == null) return null
            val bySpecies = LinkedHashMap<Int, MutableList<Spot>>()
            for ((species, list) in spots) for (s in list) bySpecies.getOrPut(species) { ArrayList() }
                .add(Spot(placeKey(game, s.mapsec, world != null), s.method, null, s.minLevel, s.maxLevel, s.percent, s.times))
            for ((section, things) in guideId(game, g)?.let { allAreaThings(it) }.orEmpty()) for (th in things) {
                if (th.kind == AreaKind.MON || th.kind == AreaKind.EGG || th.kind == AreaKind.TRADE)
                    bySpecies.getOrPut(th.id) { ArrayList() }.add(Spot(placeKey(game, section, world != null), null, th.kind, 0, 0, 0, 0))
            }
            val mons = bySpecies.entries.mapNotNull { (species, list) ->
                if (species <= 0) return@mapNotNull null
                val national = when {
                    t != null -> PokedexSource.nationalOf(t, species)
                    game.isDsGame -> DsForms.speciesOf(species)
                    else -> species
                }
                if (national <= 0) return@mapNotNull null
                val usual = if (t != null) PokedexSource.speciesFor(t, national) else national
                Mon(national, species != usual, speciesName(species), list.distinctBy { listOf(it.place, it.method, it.gift, it.minLevel, it.maxLevel, it.percent, it.times) })
            }.sortedWith(compareBy({ it.national }, { it.form }))
            if (mons.isEmpty()) return null
            return CatchIndex(game, romLanguage, ownPokemonOf(t), mons)
        }

        /**
         * A ROM that isn't running, from its bytes: the game is found as it is live ([TelemetrySampler]), then [of]. It
         * sets every global the decoders read by, so only in a process that plays nothing. [dsFile]: a DS cart's file.
         */
        fun read(rom: RomFileCore, dsFile: Path? = null): CatchIndex? {
            EmulatorCore.current = rom
            DexDetails.romChanged(); GuideRomSource.romChanged(); MapSections.romChanged(); PokedexSource.romChanged()
            NdsArt.names = null; DsForms.data = null; DsRandomizer.shuffle = null; GbRandomizer.shuffle = null
            if (dsFile != null) {
                runCatching { NdsArt.names = NdsArt.readNames(dsFile) }
                runCatching { DsForms.data = NdsArt.readForms(dsFile) }
                runCatching { DsRandomizer.shuffle = DsRandomizer.readShuffle(dsFile) }
            } else if (rom.platform() == EmulatorCore.PLATFORM_GB) {
                runCatching { GbRandomizer.shuffle = rom.romRead(0, rom.romSize().toInt())?.let(GbRandomizer::readShuffle) }
            }
            val sampler = TelemetrySampler()
            // It fails for want of RAM, after the game and its tables are known.
            runCatching { sampler.sample(InProcessReader) }
            val (g, t) = sampler.romTables ?: return null
            return of(g, t)
        }
    }
}

/** The [CatchIndex] files, one a game, in the app's own folder. */
object CatchFiles {
    const val FOLDER = "catch-index"
    /** Read, and the app has nothing on its wild Pokémon: not read again by itself. */
    private const val NOTHING = "nothing"
    private const val TRIES = 3

    /** The file of the game at [path]: another copy, a changed ROM or another version of the app ([version]) is another file. */
    fun file(dir: Path, path: String, size: Long, modified: Long, version: String): Path =
        dir / (Sha1().apply { update("$path|$size|$modified|$version".encodeToByteArray()) }.digest().hex().take(24) + ".tsv")

    fun write(file: Path, index: CatchIndex?) {
        val fs = FileSystem.SYSTEM
        file.parent?.let { fs.createDirectories(it) }
        val tmp = file.parent!! / (".tmp-" + file.name)
        fs.write(tmp) { writeUtf8(index?.text() ?: NOTHING) }
        fs.atomicMove(tmp, file)
        fs.delete(tries(file))
    }

    private fun tries(file: Path): Path = file.parent!! / (".try-" + file.name)

    /** Another try at reading a game for [file]: false after [TRIES] that wrote none (the process went down, the file
     * couldn't be read). */
    fun begin(file: Path): Boolean {
        val fs = FileSystem.SYSTEM
        file.parent?.let { fs.createDirectories(it) }
        val done = fs.metadataOrNull(tries(file))?.size ?: 0
        if (done >= TRIES) return false
        fs.write(tries(file)) { writeUtf8("x".repeat(done.toInt() + 1)) }
        return true
    }

    fun looked(file: Path): Boolean = FileSystem.SYSTEM.exists(file)

    /** The game was read and has places. */
    fun read(file: Path): Boolean = runCatching { (FileSystem.SYSTEM.metadataOrNull(file)?.size ?: 0) > NOTHING.length }.getOrDefault(false)

    fun find(file: Path, national: Int, name: String, ownPokemon: Boolean): List<CatchIndex.Mon>? = runCatching {
        CatchIndex.parse(FileSystem.SYSTEM.read(file) { readUtf8() }, national, name)?.find(national, name, ownPokemon)
    }.getOrNull()

    /** Files of games gone, changed or read by another version. */
    fun prune(dir: Path, keep: Set<Path>) {
        runCatching { FileSystem.SYSTEM.listOrNull(dir).orEmpty().filter { it !in keep && dir / it.name.removePrefix(".try-") !in keep }.forEach { FileSystem.SYSTEM.delete(it) } }
    }
}

/**
 * A ROM file in the running core's place ([EmulatorCore.current]) for [CatchIndex.read]: the cartridge's bytes, no RAM.
 * [readAt] = bytes of the file, null past its end.
 */
class RomFileCore(private val size: Long, private val platform: Int, private val readAt: (off: Long, len: Int) -> ByteArray?) : EmulatorCore {
    override fun readBytes(addr: Long, len: Int): ByteArray? {
        val off = addr - ROM
        if (platform == EmulatorCore.PLATFORM_GB || len < 0 || off < 0 || off + len > size) return null
        return readAt(off, len)
    }

    override fun readInto(addr: Long, dst: ByteArray): Boolean {
        readBytes(addr, dst.size)?.takeIf { it.size == dst.size }?.copyInto(dst) ?: return false
        return true
    }

    override fun romCode(): String? = when (platform) {
        EmulatorCore.PLATFORM_GB -> null
        else -> readAt(if (platform == EmulatorCore.PLATFORM_NDS) 0x0CL else 0xACL, 4)?.decodeToString()
    }

    override fun romSize() = size
    override fun platform() = platform
    override fun romRead(off: Long, len: Int): ByteArray? = if (off < 0 || off + len > size) null else readAt(off, len)

    private companion object { const val ROM = 0x08000000L }
}
