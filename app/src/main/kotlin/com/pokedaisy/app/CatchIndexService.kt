package com.pokedaisy.app

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import com.pokedaisy.app.companion.CatchGame
import com.pokedaisy.app.companion.CatchGameSource
import com.pokedaisy.app.companion.CatchGamesState
import com.pokedaisy.app.companion.data.CatchFiles
import com.pokedaisy.app.companion.data.CatchIndex
import com.pokedaisy.app.companion.data.EmulatorCore
import com.pokedaisy.app.companion.data.RomFileCore
import kotlinx.coroutines.flow.MutableStateFlow
import okio.Path
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** A ROM file read for its wild Pokémon with nothing running ([CatchIndex.read]). Only in [CatchIndexService]'s process. */
object CatchRoms {
    internal val EXTENSIONS = setOf("gba", "agb", "gb", "gbc", "nds")

    /** Whether [rom] can be read on its own: a DS cart in an archive would have to be unpacked first (hundreds of MB). */
    fun readable(rom: File): Boolean = when {
        !RomArchive.isArchive(rom) -> rom.extension.lowercase() in EXTENSIONS
        else -> RomArchive.romEntry(rom)?.extension?.lowercase()?.let { it in EXTENSIONS && it != "nds" } == true
    }

    fun read(rom: File): CatchIndex? {
        if (RomArchive.isArchive(rom)) {
            val bytes = RomArchive.readAll(rom)
            return CatchIndex.read(RomFileCore(bytes.size.toLong(), platform(rom)) { off, len -> bytes.copyOfRange(off.toInt(), off.toInt() + len) })
        }
        return RandomAccessFile(rom, "r").use { f ->
            val map = f.channel.map(FileChannel.MapMode.READ_ONLY, 0, f.length())
            val nds = platform(rom) == EmulatorCore.PLATFORM_NDS
            CatchIndex.read(RomFileCore(f.length(), platform(rom)) { off, len ->
                ByteArray(len).also { b -> map.duplicate().apply { position(off.toInt()) }.get(b) }
            }, rom.toOkioPath().takeIf { nds })
        }
    }

    private fun platform(rom: File) = when {
        RomIdentity.isNds(rom) -> EmulatorCore.PLATFORM_NDS
        RomIdentity.isGameBoy(rom) -> EmulatorCore.PLATFORM_GB
        else -> EmulatorCore.PLATFORM_GBA
    }
}

/**
 * Reads the library's games for the DEX's ALL MY GAMES, in a process of its own (`:games`): the decoders keep the game
 * they read in globals, so reading another one beside a running game would show it that game's names. Bound by
 * [AndroidCatchGames] while the page is open; it finishes the ROM it's on and ends.
 */
class CatchIndexService : Service() {
    @Volatile private var stopped = false

    override fun onCreate() {
        super.onCreate()
        live.incrementAndGet()
    }

    override fun onBind(intent: Intent?): IBinder {
        return Messenger(object : Handler(worker.looper) {
            override fun handleMessage(msg: Message) {
                val roms = msg.data.getStringArray(ROMS).orEmpty()
                val files = msg.data.getStringArray(FILES).orEmpty()
                roms.zip(files).forEach { (rom, file) ->
                    if (stopped) return
                    val out = file.toPath()
                    // A ROM that takes the process down, or can't be read, is left out after a few tries.
                    runCatching {
                        if (CatchFiles.begin(out)) {
                            val f = File(rom)
                            kits(f)
                            CatchFiles.write(out, CatchRoms.read(f))
                        } else CatchFiles.write(out, null)
                    }.onFailure { android.util.Log.w("pokedaisy", "catch index: a game couldn't be read", it) }
                    runCatching { msg.replyTo?.send(Message.obtain(null, READ, Bundle().apply { putString(FILES, file) })) }
                }
            }
        }).binder
    }

    /** A game kit names its ROM by CRC, as it does when it's played. */
    private fun kits(rom: File) {
        val registry = com.pokedaisy.app.companion.kits.GameKitRegistry
        registry.romCrc = if (CompanionSupport.kitFor(rom) == null) null else "%08x".format(RomCrcs.of(this, rom, rom))
        registry.active = null
    }

    override fun onDestroy() {
        stopped = true
        live.decrementAndGet()
        super.onDestroy()
        // The process holds tables of the last game and nothing else: gone once the ROM it's on is written, unless the
        // page was opened again meanwhile.
        Handler(worker.looper).post { if (live.get() == 0) Process.killProcess(Process.myPid()) }
    }

    companion object {
        const val ROMS = "roms"
        const val FILES = "files"
        const val READ = 1
        private const val PROCESS = ":games"
        /** One for the process, not for each service: a page opened again starts a new service while the last one's still
         * on a ROM, and two ROMs read at once would mix their tables. */
        private val worker by lazy { HandlerThread("pokedaisy-catch-index", Process.THREAD_PRIORITY_BACKGROUND).apply { start() } }
        private val live = AtomicInteger()

        /** This is the process games are read in: [PokeDaisyApp] sets up only what that needs. */
        fun isItsProcess(): Boolean = runCatching { File("/proc/self/cmdline").readText().trimEnd('\u0000').endsWith(PROCESS) }.getOrDefault(false)
    }
}

/** The Android library for ALL MY GAMES, while [running] plays. */
class AndroidCatchGames(private val context: Context, private val running: File) : CatchGameSource {
    override val state = MutableStateFlow(CatchGamesState())
    private val io = ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS, LinkedBlockingQueue())
    private val dir = File(context.filesDir, CatchFiles.FOLDER).toOkioPath()
    private var connection: ServiceConnection? = null
    private var open = false
    private val main = Handler(Looper.getMainLooper())

    private fun fileOf(rom: File): Path =
        // A launcher may start the same file by another path (/sdcard, a link).
        CatchFiles.file(dir, runCatching { rom.canonicalPath }.getOrDefault(rom.absolutePath), rom.length(), rom.lastModified(), BuildConfig.VERSION_CODE.toString())

    /** On the UI thread, as [close]. */
    override fun open() {
        if (open) return
        open = true
        io.execute {
            val prefs = Prefs(context)
            val out = RomFolder.unsupported(context) + RomFolder.blocked(context)
            val roms = RomFolder.libraryRoms(context, prefs).filter { it.absolutePath !in out && listed(it) }
            val files = roms.associateWith(::fileOf)
            CatchFiles.prune(dir, files.values.toSet())
            val missing = roms.filter { !CatchFiles.looked(files.getValue(it)) && CatchRoms.readable(it) }
            fun publish(left: Int) {
                state.value = CatchGamesState(files.map { (rom, f) -> CatchGame(GameTitles.label(context, prefs, rom), f, CatchFiles.read(f)) }, left)
            }
            publish(missing.size)
            if (missing.isNotEmpty()) main.post { if (open) read(missing.map { it.absolutePath to files.getValue(it).toString() }) { left -> io.execute { publish(left) } } }
        }
    }

    /** The games whose wild Pokémon the companion can read at all: not a 3DS, PC or Wii one. */
    private fun listed(rom: File) = rom.extension.lowercase().let { it in CatchRoms.EXTENSIONS || RomArchive.isArchive(rom) && RomArchive.romEntry(rom) != null }

    private fun read(todo: List<Pair<String, String>>, progress: (left: Int) -> Unit) {
        var left = todo.size
        var told = 0L
        val replies = Messenger(object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(msg: Message) {
                if (msg.what != CatchIndexService.READ || !open) return
                left--
                // A big library's many small games: the page is redone every second or so, not for each.
                val now = android.os.SystemClock.uptimeMillis()
                if (left == 0 || now - told > 1000) { told = now; progress(left) }
                if (left == 0) disconnect()
            }
        })
        val c = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                // Again after the process died: the ones left, by their files.
                val rest = todo.filter { !CatchFiles.looked(it.second.toPath()) }
                left = rest.size
                if (left == 0) { progress(0); disconnect(); return }
                runCatching {
                    Messenger(binder).send(Message.obtain(null, 0).apply {
                        replyTo = replies
                        data = Bundle().apply {
                            putStringArray(CatchIndexService.ROMS, rest.map { it.first }.toTypedArray())
                            putStringArray(CatchIndexService.FILES, rest.map { it.second }.toTypedArray())
                        }
                    })
                }
            }
            override fun onServiceDisconnected(name: ComponentName?) {}
        }
        connection = c
        val bound = runCatching {
            context.bindService(Intent(context, CatchIndexService::class.java), c, Context.BIND_AUTO_CREATE or Context.BIND_NOT_FOREGROUND)
        }.getOrDefault(false)
        if (!bound) { disconnect(); progress(0) }
    }

    private fun disconnect() {
        connection?.let { runCatching { context.unbindService(it) } }
        connection = null
    }

    override fun close() {
        open = false
        disconnect()
    }

    override fun record(make: () -> CatchIndex?) {
        io.execute {
            val file = fileOf(running)
            if (!CatchFiles.read(file)) runCatching { make()?.let { CatchFiles.write(file, it) } }
        }
    }
}
