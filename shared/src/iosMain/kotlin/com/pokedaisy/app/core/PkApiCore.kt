@file:OptIn(ExperimentalForeignApi::class)

package com.pokedaisy.app.core

import com.pokedaisy.app.game.FlightCore
import com.pokedaisy.app.game.FollowerCore
import com.pokedaisy.app.game.PlayerLookCore
import com.pokedaisy.app.game.RideCore

import com.pokedaisy.app.companion.data.GameCalls
import com.pokedaisy.app.companion.data.InProcessReader
import com.pokedaisy.app.companion.data.EmulatorCore
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.core.pkapi.pk_api_call
import com.pokedaisy.app.core.pkapi.pk_api_call6
import com.pokedaisy.app.core.pkapi.pk_api_look_blocks
import com.pokedaisy.app.core.pkapi.pk_api_look_repalette
import com.pokedaisy.app.core.pkapi.pk_api_look_refresh
import com.pokedaisy.app.core.pkapi.pk_api_ride_set
import com.pokedaisy.app.core.pkapi.pk_api_ride_show
import com.pokedaisy.app.core.pkapi.PK_API_RIDE_FRAME_BYTES
import com.pokedaisy.app.core.pkapi.pk_api_call_safe
import com.pokedaisy.app.core.pkapi.pk_api_write
import com.pokedaisy.app.core.pkapi.pk_api_nds_code_write
import com.pokedaisy.app.core.pkapi.pk_api_gb_call_at
import com.pokedaisy.app.core.pkapi.pk_api_save_state
import com.pokedaisy.app.core.pkapi.pk_api_load_state
import com.pokedaisy.app.core.pkapi.pk_api_game_crashed
import com.pokedaisy.app.core.pkapi.pk_api_state_matches_save
import com.pokedaisy.app.core.pkapi.pk_api_rom_patch
import com.pokedaisy.app.core.pkapi.pk_api_rom_unpatch
import com.pokedaisy.app.core.pkapi.pk_api_cheats_check
import com.pokedaisy.app.core.pkapi.pk_api_cheats_apply
import com.pokedaisy.app.companion.data.RomOptionPatcher
import com.pokedaisy.app.core.pkapi.pk_api_field_wild
import com.pokedaisy.app.core.pkapi.pk_api_field_step
import com.pokedaisy.app.core.pkapi.pk_api_field_configure
import com.pokedaisy.app.core.pkapi.pk_api_field_knows
import com.pokedaisy.app.core.pkapi.pk_api_field_state
import com.pokedaisy.app.core.pkapi.pk_api_set_tint
import com.pokedaisy.app.core.pkapi.pk_api_follower_set
import com.pokedaisy.app.core.pkapi.pk_api_follower_show
import com.pokedaisy.app.core.pkapi.PK_API_FOLLOWER_FRAME_BYTES
import com.pokedaisy.app.core.pkapi.PK_API_FOLLOWER_PALETTE_BYTES
import com.pokedaisy.app.core.pkapi.pk_api_flight_configure
import com.pokedaisy.app.core.pkapi.pk_api_flight_take_off
import com.pokedaisy.app.core.pkapi.pk_api_flight_land
import com.pokedaisy.app.core.pkapi.pk_api_flight_route
import com.pokedaisy.app.core.pkapi.pk_api_flight_area
import com.pokedaisy.app.core.pkapi.pk_api_flight_area_turned
import com.pokedaisy.app.core.pkapi.pk_api_flight_state
import com.pokedaisy.app.core.pkapi.pk_api_flight_route_done
import com.pokedaisy.app.core.pkapi.pk_api_audio
import com.pokedaisy.app.core.pkapi.pk_api_deinit
import com.pokedaisy.app.core.pkapi.pk_api_finish_save
import com.pokedaisy.app.core.pkapi.pk_api_init
import com.pokedaisy.app.core.pkapi.pk_api_platform
import com.pokedaisy.app.core.pkapi.pk_api_read
import com.pokedaisy.app.core.pkapi.pk_api_rom_code
import com.pokedaisy.app.core.pkapi.pk_api_rom_read
import com.pokedaisy.app.core.pkapi.pk_api_rom_size
import com.pokedaisy.app.core.pkapi.pk_api_run_frame
import com.pokedaisy.app.core.pkapi.pk_api_set_audio_rate
import com.pokedaisy.app.core.pkapi.pk_api_set_rewind
import com.pokedaisy.app.core.pkapi.pk_api_set_rewinding
import com.pokedaisy.app.core.pkapi.pk_api_set_keys
import com.pokedaisy.app.core.pkapi.pk_api_video
import com.pokedaisy.app.core.pkapi.pk_api_video_height
import com.pokedaisy.app.core.pkapi.pk_api_video_width
import com.pokedaisy.app.core.pkapi.pk_api_wide_knows
import com.pokedaisy.app.core.pkapi.pk_api_wide_add_derived
import com.pokedaisy.app.core.pkapi.pk_api_wide_configure
import com.pokedaisy.app.core.pkapi.pk_api_wide_set_view
import com.pokedaisy.app.core.pkapi.pk_api_wide_video
import com.pokedaisy.app.core.pkapi.pk_api_wide_width
import com.pokedaisy.app.core.pkapi.pk_api_wide_height
import com.pokedaisy.app.core.pkapi.pk_api_wide_set_draw
import com.pokedaisy.app.core.pkapi.pk_api_wide_skipped
import com.pokedaisy.app.core.pkapi.pk_api_wide_fault
import com.pokedaisy.app.core.pkapi.pk_api_wide_wants_close
import com.pokedaisy.app.core.pkapi.pk_api_wide_in_battle
import com.pokedaisy.app.core.pkapi.pk_api_wide_in_menu
import com.pokedaisy.app.core.pkapi.pk_api_wide_scene
import com.pokedaisy.app.core.pkapi.PK_API_WIDE_MAX_HEIGHT
import com.pokedaisy.app.core.pkapi.PK_API_WIDE_MAX_WIDTH
import com.pokedaisy.app.core.pkapi.PK_NDS_H
import com.pokedaisy.app.core.pkapi.PK_NDS_W
import com.pokedaisy.app.core.pkapi.pk_nds_action
import com.pokedaisy.app.core.pkapi.pk_nds_action_cancel
import com.pokedaisy.app.core.pkapi.pk_nds_action_results
import com.pokedaisy.app.core.pkapi.pk_nds_action_status
import com.pokedaisy.app.core.pkapi.pk_nds_active
import com.pokedaisy.app.core.pkapi.pk_nds_bgm
import com.pokedaisy.app.core.pkapi.pk_nds_bgm_state
import com.pokedaisy.app.core.pkapi.pk_nds_bottom
import com.pokedaisy.app.core.pkapi.pk_nds_bottom_changes
import com.pokedaisy.app.core.pkapi.pk_nds_core
import com.pokedaisy.app.core.pkapi.pk_nds_fade
import com.pokedaisy.app.core.pkapi.pk_nds_frame_drawn
import com.pokedaisy.app.core.pkapi.pk_nds_gpu_disable
import com.pokedaisy.app.core.pkapi.pk_nds_gpu_supported
import com.pokedaisy.app.core.pkapi.pk_nds_iosurface_acquire
import com.pokedaisy.app.core.pkapi.pk_nds_iosurface_release
import com.pokedaisy.app.core.pkapi.pk_nds_is_rom
import com.pokedaisy.app.core.pkapi.pk_nds_item5_effect
import com.pokedaisy.app.core.pkapi.pk_nds_music_fade_out
import com.pokedaisy.app.core.pkapi.pk_nds_music_play
import com.pokedaisy.app.core.pkapi.pk_nds_music_start
import com.pokedaisy.app.core.pkapi.pk_nds_music_stop
import com.pokedaisy.app.core.pkapi.pk_nds_presented
import com.pokedaisy.app.core.pkapi.pk_nds_rom_is_mmap
import com.pokedaisy.app.core.pkapi.pk_nds_rom_revision
import com.pokedaisy.app.core.pkapi.pk_nds_scale
import com.pokedaisy.app.core.pkapi.pk_nds_set_cheats
import com.pokedaisy.app.core.pkapi.pk_nds_set_cpu_boost
import com.pokedaisy.app.core.pkapi.pk_nds_set_slot2
import com.pokedaisy.app.core.pkapi.pk_nds_slot2_save
import com.pokedaisy.app.core.pkapi.pk_nds_set_battle_zoom
import com.pokedaisy.app.core.pkapi.pk_nds_set_draw
import com.pokedaisy.app.core.pkapi.pk_nds_set_exp_share
import com.pokedaisy.app.core.pkapi.pk_nds_set_hm_free
import com.pokedaisy.app.core.pkapi.pk_nds_set_hm_owned
import com.pokedaisy.app.core.pkapi.pk_nds_set_kit_arm9
import com.pokedaisy.app.core.pkapi.pk_nds_set_keep_start_menu
import com.pokedaisy.app.core.pkapi.pk_nds_set_scale
import com.pokedaisy.app.core.pkapi.pk_nds_set_wild_off
import com.pokedaisy.app.core.pkapi.pk_nds_set_wild_rates
import com.pokedaisy.app.core.pkapi.pk_nds_keep_itcm
import com.pokedaisy.app.core.pkapi.pk_nds_touch
import com.pokedaisy.app.core.pkapi.pk_nds_wide_draw
import com.pokedaisy.app.core.pkapi.pk_nds_wide_enable
import com.pokedaisy.app.core.pkapi.pk_nds_wide_scene
import com.pokedaisy.app.core.pkapi.pk_nds_wide_window
import com.pokedaisy.app.core.pkapi.pk_nds_set_kit_port
import com.pokedaisy.app.core.pkapi.pk_api_wide_row
import com.pokedaisy.app.core.pkapi.pk_api_wide_addr_count
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.COpaquePointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.cstr
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.LongVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.Foundation.CFBridgingRelease
import platform.Metal.MTLSharedEventProtocol
import platform.posix.memcpy

/**
 * The iPad's emulator core: a GBA or Game Boy game on mGBA through the plain C API in shared/src/commonMain/cpp/pk_api.h (built
 * by shared/native/build_ios_core.sh, reached through cinterop), the same code Android's JNI bridge calls. [start] opens
 * a game and makes it the data code's [EmulatorCore.current]; [stop] closes it.
 *
 * Threads, as pk_api.h says: one thread (the game's) starts, runs and stops it; the reads may come from any thread.
 */
object PkApiCore : EmulatorCore, RomOptionPatcher, GameCalls, FlightCore, FollowerCore, PlayerLookCore, RideCore {
    /** Existing field actions use this same interface on Android. Game thread between frames only. */
    fun callSafe(): Boolean = pk_api_call_safe()
    override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int): Long =
        pk_api_call(fn.toUInt(), a0.toUInt(), a1.toUInt(), a2.toUInt(), a3.toUInt())
    override fun call6(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int, a4: Int, a5: Int): Long =
        pk_api_call6(fn.toUInt(), a0.toUInt(), a1.toUInt(), a2.toUInt(), a3.toUInt(), a4.toUInt(), a5.toUInt())
    override fun read(addr: Long, len: Int): ByteArray = InProcessReader.readCoreMemory(addr, len)
    override fun rom(off: Long, len: Int): ByteArray? = romRead(off, len)
    override fun write(addr: Long, bytes: ByteArray): Boolean {
        if (addr !in 0L..0xFFFFFFFFL || bytes.isEmpty()) return false
        return bytes.usePinned { pk_api_write(addr.toUInt(), it.addressOf(0).reinterpret(), bytes.size) }
    }
    override fun gbCallAt(at: Int, fn: Int, a: Int, b: Int, hl: Int): Boolean =
        pk_api_gb_call_at(at.toUInt(), fn.toUShort(), a.toUByte(), b.toUByte(), hl.toUShort())


    /** Existing mGBA GBA parser, independent of a running game. */
    fun checkCheat(code: String, type: Int, directive: String): String? {
        val result = pk_api_cheats_check(code, type, directive) ?: return null
        return try { result.toKString() } finally { platform.posix.free(result) }
    }

    /** Replace enabled GBA cheats between frames; the C API owns the existing core lock and patch bookkeeping. */
    fun applyCheats(text: String): Int = pk_api_cheats_apply(text)

    /** The keys as [setKeys] takes them (pk_api.h's PK_API_KEY_*; Game Boy ignores L/R/X/Y; GBA ignores X/Y). */
    const val KEY_A = 1 shl 0
    const val KEY_B = 1 shl 1
    const val KEY_SELECT = 1 shl 2
    const val KEY_START = 1 shl 3
    const val KEY_RIGHT = 1 shl 4
    const val KEY_LEFT = 1 shl 5
    const val KEY_UP = 1 shl 6
    const val KEY_DOWN = 1 shl 7
    const val KEY_R = 1 shl 8
    const val KEY_L = 1 shl 9
    const val KEY_X = 1 shl 10
    const val KEY_Y = 1 shl 11

    const val NDS_WIDTH = PK_NDS_W
    const val NDS_HEIGHT = PK_NDS_H

    /** DS field actions (`pk_nds_call.h` `PkNdsAction`). */
    const val NDS_ACTION_PC = 1
    const val NDS_ACTION_FLY_CHECK = 2
    const val NDS_ACTION_FLY = 3
    const val NDS_ACTION_ITEM = 4
    const val NDS_ACTION_TRADE_EVO = 5

    /** The rate [audio]'s samples come at, unless [setAudioRate] moves it. */
    const val SAMPLE_RATE = 48000

    /** The longest read, as on Android (MgbaCore's pkReadBytes). */
    private const val MAX_READ = 1 shl 24

    /** Starts the game at [romPath] (a .gba, .gb or .gbc), closing any before it; [savePath] is its battery save. */
    fun start(romPath: String, savePath: String?): Boolean {
        val ok = pk_api_init(romPath, savePath)
        EmulatorCore.current = if (ok) this else EmulatorCore.None
        return ok
    }

    /** Closes the game, its save written. */
    fun stop() {
        if (EmulatorCore.current === this) EmulatorCore.current = EmulatorCore.None
        pk_api_deinit()
    }

    fun runFrame() = pk_api_run_frame()

    /** The keys held from the next frame on ([KEY_A] ...). */
    fun setKeys(keys: Int) = pk_api_set_keys(keys.toUInt())

    /** The last frame: [videoWidth] x [videoHeight] pixels of 4 bytes (R, G, B, unused), rows packed; null with no game. */
    fun video(): COpaquePointer? = pk_api_video()
    val videoWidth: Int get() = pk_api_video_width()
    val videoHeight: Int get() = pk_api_video_height()

    /** The last frame's sound into [dst]: interleaved stereo samples; returns how many (at most [dst]'s size). */
    fun audio(dst: ShortArray): Int = memScoped {
        val count = alloc<IntVar>()
        val samples = pk_api_audio(count.ptr) ?: return 0
        val n = minOf(count.value, dst.size)
        if (n > 0) {
            dst.usePinned { memcpy(it.addressOf(0), samples, (n * 2).toULong()) }
        }
        n
    }

    /** Drains the native audio FIFO without copying samples (used while muted or fast-forwarding). */
    fun discardAudio(): Int = memScoped {
        val count = alloc<IntVar>()
        if (pk_api_audio(count.ptr) == null) 0 else count.value
    }

    fun setAudioRate(rate: Double) = pk_api_set_audio_rate(rate)

    /** Lets a save the game is writing finish (up to [maxFrames] frames): before [stop] or a state. */
    fun finishSave(maxFrames: Int): Int = pk_api_finish_save(maxFrames)

    /** A small opaque screenshot for the shared STATES cards, made only on a state save. */
    fun stateThumbnail(): ByteArray? {
        val src = video()?.reinterpret<ByteVar>() ?: return null
        val width = videoWidth
        val height = videoHeight
        if (width <= 0 || height <= 0) return null
        val tw = 160
        val th = tw * height / width
        val pixels = IntArray(tw * th) { i ->
            val at = (((i / tw) * height / th) * width + (i % tw) * width / tw) * 4
            (0xFF shl 24) or ((src[at].toInt() and 0xFF) shl 16) or
                ((src[at + 1].toInt() and 0xFF) shl 8) or (src[at + 2].toInt() and 0xFF)
        }
        return RomArt.Image(tw, th, pixels).png()
    }

    override fun unpatch() = pk_api_rom_unpatch()
    override fun patch(expectAt: Long, expect: ByteArray, at: Long, value: ByteArray): Boolean {
        if (expect.size !in 1..64 || value.size !in 1..4) return false
        val gbaRange = expectAt in 0x08000000L..0x0DFFFFFFL && at in 0x08000000L..0x0DFFFFFFL
        val gbTag = com.pokedaisy.app.companion.data.GbGamePatches.TAG
        val gbRange = expectAt in gbTag..(gbTag + 0x7FFFFFL) && at in gbTag..(gbTag + 0x7FFFFFL)
        if (!gbaRange && !gbRange) return false
        return expect.usePinned { expected -> value.usePinned { replacement ->
            pk_api_rom_patch(expectAt.toUInt(), expected.addressOf(0).reinterpret(), expect.size,
                at.toUInt(), replacement.addressOf(0).reinterpret(), value.size)
        } }
    }

    /** Read-only field observation for scene speeds; never enables patches or wild encounter changes. */
    fun fieldKnows(crc: Long): Boolean = crc in 0L..0xFFFFFFFFL && pk_api_field_knows(crc.toUInt())
    fun configureField(crc: Long): Boolean = pk_api_field_configure(crc.toUInt())
    fun fieldState(): Int = pk_api_field_state()
    fun setTint(red: Int, green: Int, blue: Int) = pk_api_set_tint(red, green, blue)
    override fun replaceLookBlocks(addresses: IntArray, lengths: IntArray, crcs: IntArray, data: ByteArray): Int {
        val count = addresses.size
        if (count != lengths.size || count != crcs.size) return -1
        if (count == 0) return if (data.isEmpty()) pk_api_look_blocks(null, null, null, 0, null, 0) else -1
        if (data.isEmpty()) return -1
        return addresses.usePinned { a -> lengths.usePinned { l -> crcs.usePinned { c -> data.usePinned { d ->
            pk_api_look_blocks(a.addressOf(0), l.addressOf(0), c.addressOf(0), count, d.addressOf(0).reinterpret(), data.size)
        } } } }
    }

    override fun repaletteLook(from: ByteArray, to: ByteArray): Int {
        if (from.isEmpty() || from.size % 32 != 0 || to.size != 32) return 0
        return from.usePinned { f -> to.usePinned { t ->
            pk_api_look_repalette(f.addressOf(0).reinterpret(), from.size, t.addressOf(0).reinterpret(), to.size)
        } }
    }

    override fun refreshLook(palette: ByteArray?): Boolean =
        if (palette?.size == 32) palette.usePinned { pk_api_look_refresh(it.addressOf(0).reinterpret(), palette.size) }
        else pk_api_look_refresh(null, 0)

    override fun setRide(frames: ByteArray?, palette: ByteArray?, width: Int) {
        if (frames == null || palette == null ||
            frames.size != PK_API_RIDE_FRAME_BYTES.toInt() || palette.size != 32) {
            pk_api_ride_set(null, 0, null, 0, width)
            return
        }
        frames.usePinned { f -> palette.usePinned { p ->
            pk_api_ride_set(f.addressOf(0).reinterpret(), frames.size, p.addressOf(0).reinterpret(), palette.size, width)
        } }
    }

    override fun showRide(on: Boolean) = pk_api_ride_show(on)

    override fun setFollower(frames: ByteArray?, palette: ByteArray?) {
        if (frames == null || palette == null || frames.size != PK_API_FOLLOWER_FRAME_BYTES.toInt() ||
            palette.size != PK_API_FOLLOWER_PALETTE_BYTES.toInt())
            pk_api_follower_set(null, 0, null, 0)
        else frames.usePinned { f -> palette.usePinned { p ->
            pk_api_follower_set(f.addressOf(0).reinterpret(), frames.size, p.addressOf(0).reinterpret(), palette.size)
        } }
    }
    override fun showFollower(on: Boolean) = pk_api_follower_show(on)
    override fun configureFlight(words: IntArray?) {
        if (words == null || words.isEmpty()) pk_api_flight_configure(null, 0)
        else words.usePinned { pk_api_flight_configure(it.addressOf(0).reinterpret(), words.size) }
    }
    override fun flightTakeOff(): Int = pk_api_flight_take_off()
    override fun flightLand() = pk_api_flight_land()
    override fun setFlightRoute(directions: ByteArray): Int = if (directions.isEmpty()) pk_api_flight_route(null, 0)
        else directions.usePinned { pk_api_flight_route(it.addressOf(0).reinterpret(), directions.size) }
    override fun setFlightArea(bits: ByteArray?) {
        if (bits == null || bits.isEmpty()) pk_api_flight_area(null, 0)
        else bits.usePinned { pk_api_flight_area(it.addressOf(0).reinterpret(), bits.size) }
    }
    override val flightAreaTurned get() = pk_api_flight_area_turned()
    override val flightState get() = pk_api_flight_state()
    val flightRouteDone get() = pk_api_flight_route_done()
    fun configureWild(addr: Long, wasOff: Boolean): Boolean =
        addr in 0L..0xFFFFFFFFL && pk_api_field_wild(addr.toUInt(), wasOff)
    fun stepField(runIndoors: Boolean, wildKeep: Int): Int = pk_api_field_step(runIndoors, wildKeep)

    /** EXPAND shares the existing native renderer. Configure/draw/read between frames on the game thread. */
    fun wideKnows(crc: Long): Boolean = crc in 0L..0xFFFFFFFFL && pk_api_wide_knows(crc.toUInt())
    fun addWideDerived(crc: Long, baseCrc: Long, row: IntArray): Boolean {
        if (crc !in 0L..0xFFFFFFFFL || baseCrc !in 0L..0xFFFFFFFFL || row.isEmpty()) return false
        return row.usePinned { pk_api_wide_add_derived(crc.toUInt(), baseCrc.toUInt(), it.addressOf(0), row.size) }
    }
    /** A built-in EXPAND row's addresses (a game kit's EXPAND starts from one, KitMatch.addWide); null = no such row. */
    fun wideRow(crc: Long): IntArray? {
        val n = pk_api_wide_addr_count()
        if (crc !in 0L..0xFFFFFFFFL || n !in 1..64) return null
        val row = IntArray(n)
        return row.takeIf { row.usePinned { pk_api_wide_row(crc.toUInt(), it.addressOf(0), n) } }
    }
    fun configureWide(crc: Long): Boolean = crc in 0L..0xFFFFFFFFL && pk_api_wide_configure(crc.toUInt())
    fun setWideView(x: Int, y: Int, width: Int, height: Int) = pk_api_wide_set_view(x, y, width, height)
    fun wideVideo(): COpaquePointer? = pk_api_wide_video()
    val wideWidth: Int get() = pk_api_wide_width()
    val wideHeight: Int get() = pk_api_wide_height()
    fun setWideDraw(draw: Boolean) = pk_api_wide_set_draw(draw)
    val wideSkipped: Boolean get() = pk_api_wide_skipped()
    val wideFault: Int get() = pk_api_wide_fault()
    val wideWantsClose: Boolean get() = pk_api_wide_wants_close()
    val wideScene: Int get() = pk_api_wide_scene()
    val wideInBattle: Boolean get() = pk_api_wide_in_battle()
    val wideInMenu: Boolean get() = pk_api_wide_in_menu()

    /** The existing diff ring, with battery data excluded. Main/game thread only. */
    fun setRewind(entries: Int) = pk_api_set_rewind(entries)
    fun setRewinding(on: Boolean) = pk_api_set_rewinding(on)

    /** Extended states include the battery save: a manual load rewinds it too. Game thread only. */
    fun saveState(path: String): Boolean = pk_api_save_state(path)
    fun loadState(path: String): Boolean = pk_api_load_state(path)
    /** 1 = matches the battery file, 0 = changed, -1 = absent/unreadable; only 1 permits automatic resume. */
    fun stateMatchesSave(path: String): Int = pk_api_state_matches_save(path)
    /** The GBA game has crashed: 0 = no, 1 = yes, 2 = yes, right after the start or a state load. Between frames. */
    fun gameCrashed(): Int = pk_api_game_crashed()

    override fun readBytes(addr: Long, len: Int): ByteArray? {
        if (len <= 0 || len > MAX_READ) return null
        val out = ByteArray(len)
        return if (readInto(addr, out)) out else null
    }

    override fun readInto(addr: Long, dst: ByteArray): Boolean {
        if (dst.isEmpty() || dst.size > MAX_READ) return false
        return dst.usePinned { pk_api_read(addr.toUInt(), it.addressOf(0).reinterpret(), dst.size) }
    }

    override fun romCode(): String? = memScoped {
        val code = allocArray<ByteVar>(5)
        if (pk_api_rom_code(code)) code.toKString() else null
    }

    override fun romSize(): Long = pk_api_rom_size()

    override fun platform(): Int = pk_api_platform()

    override fun romRead(off: Long, len: Int): ByteArray? {
        if (off < 0 || len <= 0 || len > MAX_READ) return null
        val out = ByteArray(len)
        val ok = out.usePinned { pk_api_rom_read(off, it.addressOf(0).reinterpret(), len) }
        return if (ok) out else null
    }

    // --- Nintendo DS (melonDS interpreter, pk_nds.h) ---

    /** Whether [path] has a Nintendo DS cartridge header (Nintendo logo CRC16 at 0x15C). */
    fun ndsIsRom(path: String): Boolean = pk_nds_is_rom(path)

    /** True while a Nintendo DS game is running. */
    val ndsActive: Boolean get() = pk_nds_active()

    /** The active DS core id (0 = melonDS), or -1 when no DS game is up. */
    val ndsCore: Int get() = pk_nds_core()

    /** Bottom screen RGBA8888 framebuffer (256x192 words), or null with no DS game up. Emu thread. */
    fun ndsBottom(): COpaquePointer? = if (pk_nds_active()) pk_nds_bottom() else null

    /** The bottom screen's change count (pk_nds_bottom_changes, the same compare for every DS core): an unchanged number
     * since the last frame taken = the same picture. Emu thread, once per frame. */
    fun ndsBottomChanges(): UInt = pk_nds_bottom_changes()

    /** Stylus input on the bottom screen (0..255, 0..191), or lifted when [down] is false. Any thread. */
    fun ndsTouch(down: Boolean, x: Int, y: Int) = pk_nds_touch(down, x, y)

    /** Fast-forward frame skip hints for this frame and the next. Emu thread, before [runFrame]. */
    fun ndsSetDraw(draw: Boolean, drawNext: Boolean) {
        if (pk_nds_active()) pk_nds_set_draw(draw, drawNext)
    }

    /** Whether the last [runFrame] actually drew its frame. Emu thread. */
    val ndsFrameDrawn: Boolean get() = pk_nds_active() && pk_nds_frame_drawn()

    /** GBA SLOT: the GBA game in the DS's Slot 2 from the next [start] on; null = empty. Emu thread. */
    fun ndsSetSlot2(rom: ByteArray?, save: ByteArray?) {
        if (rom == null || rom.isEmpty()) { pk_nds_set_slot2(null, 0u, null, 0u); return }
        rom.usePinned { r ->
            val from = r.addressOf(0).reinterpret<UByteVar>()
            if (save == null || save.isEmpty()) pk_nds_set_slot2(from, rom.size.toULong(), null, 0u)
            else save.usePinned { pk_nds_set_slot2(from, rom.size.toULong(), it.addressOf(0).reinterpret<UByteVar>(), save.size.toULong()) }
        }
    }

    private val slot2Bytes by lazy { ByteArray(0x20000 + 0x1000) }

    /** The GBA save as the DS game left it, once, when it's done with it and its own is on the disk; else null. Emu thread. */
    fun ndsSlot2Save(): ByteArray? {
        if (!pk_nds_active()) return null
        val n = slot2Bytes.usePinned { pk_nds_slot2_save(it.addressOf(0).reinterpret<UByteVar>(), slot2Bytes.size.toULong()) }.toInt()
        return if (n > 0) slot2Bytes.copyOf(n) else null
    }

    /** DS CPU BOOST (2x ARM9 clock). Emu thread. */
    fun ndsCpuBoost(on: Boolean) {
        if (pk_nds_active()) pk_nds_set_cpu_boost(on)
    }

    /** BATTLE ZOOM, percent: a Gen 5 battle's 3D further back (melonDS's GPU3D::PkZoom, eased by the core). Emu thread. */
    fun ndsBattleZoom(percent: Int) {
        if (pk_nds_active()) pk_nds_set_battle_zoom(percent)
    }

    /** Action Replay DS cheat codes; returns count loaded or -1 when no DS game is up. Emu thread. */
    fun ndsCheats(words: IntArray, lengths: IntArray): Int {
        if (!pk_nds_active()) return -1
        if (lengths.isEmpty()) return pk_nds_set_cheats(null, 0, null, 0)
        if (words.isEmpty()) return pk_nds_set_cheats(null, 0, null, 0)
        return words.usePinned { w ->
            lengths.usePinned { l ->
                pk_nds_set_cheats(w.addressOf(0).reinterpret(), words.size, l.addressOf(0), lengths.size)
            }
        }
    }

    /** Gen 4/5 EXP SHARE (0 off, 1 SPLIT, 2 FULL EXP) with non-egg party slot bitmask. Emu thread. */
    fun ndsExpShare(mode: Int, mask: Int) {
        if (pk_nds_active()) pk_nds_set_exp_share(mode, mask.toUInt())
    }

    /** DS NO HMS NEEDED hooks (every DS core). Emu thread. */
    fun ndsHmFree(on: Boolean) {
        if (pk_nds_active()) pk_nds_set_hm_free(on)
    }

    /** Gen 5's NO HMS NEEDED: the HMs the bag holds ([com.pokedaisy.app.companion.data.DsHmFree.ownedMask]). Emu thread. */
    fun ndsHmOwned(mask: Int) = pk_nds_set_hm_owned(mask.toUInt())

    /** Gen 5 USE item effect for the next [NDS_ACTION_ITEM] (`pk_nds_call.h` `PkNdsItem5Effect`). Emu thread. */
    fun ndsItemEffect(heal: Int, healDiv: Int, revive: Int, statusMask: Int, pp: Int, ppAll: Int) {
        if (!pk_nds_active()) return
        val effect = intArrayOf(heal, healDiv, revive, statusMask, pp, ppAll)
        effect.usePinned { pk_nds_item5_effect(it.addressOf(0).reinterpret()) }
    }

    /** Writes code bytes into DS Main RAM or spare ITCM (Instant Text / Reusable TMs). Emu thread. */
    fun ndsCodeWrite(addr: Long, bytes: ByteArray): Boolean {
        if (addr !in 0L..0xFFFFFFFFL || bytes.isEmpty()) return false
        return bytes.usePinned { pk_api_nds_code_write(addr.toUInt(), it.addressOf(0).reinterpret(), bytes.size) }
    }

    /** Keep the floating X menu open after leaving a touch menu screen. Emu thread. */
    fun ndsKeepStartMenu(on: Boolean) {
        if (pk_nds_active()) pk_nds_set_keep_start_menu(on)
    }

    /** Master brightness fade factor for both engines (engine A bits 0..7, B bits 8..15). Emu thread. */
    val ndsFade: Int get() = if (pk_nds_active()) pk_nds_fade() else 0

    /** Field state bits for the current DS frame. Emu thread. */
    val ndsFieldBits: Int get() = if (pk_nds_active()) pk_api_field_state() else 0

    /** Suppress DS random wild encounters when [off] is true. Emu thread. */
    fun ndsSetWildOff(off: Boolean) {
        if (pk_nds_active()) pk_nds_set_wild_off(off)
    }

    /** Provide [map, grass, surf] triples for restoring wild encounter rates. Emu thread. */
    fun ndsWildRates(triples: IntArray) {
        if (!pk_nds_active()) return
        if (triples.isEmpty()) pk_nds_set_wild_rates(null, 0)
        else triples.usePinned { pk_nds_set_wild_rates(it.addressOf(0), triples.size / 3) }
    }

    /** A game kit's DS cart (KitMatch.useDs): its base (0 clears it), header code and revision, its port words; false =
     * refused. Android's MgbaCore.pkNdsKitPort. Before the game starts. */
    fun ndsKitPort(base: Int, code: String?, revision: Int, words: IntArray?): Boolean {
        if (base == 0 || code == null || words == null || words.isEmpty()) return pk_nds_set_kit_port(0, null, 0, null, 0) != 0
        if (code.length != 4) return false
        return words.usePinned { pk_nds_set_kit_port(base, code.cstr, revision, it.addressOf(0).reinterpret(), words.size) } != 0
    }

    /** The running Boundless Black 2 build's ARM9 size and offset for the native header check (BoundlessBlack2.buildOf: one
     * read off the cart has no row there); 0 clears it. Android's MgbaCore.pkNdsKitArm9. Before the game starts. */
    fun ndsKitArm9(size: Int, offset: Int) = pk_nds_set_kit_arm9(size.toUInt(), offset.toUInt())

    /** A hack's own ITCM code under the PC / FLY jobs' hook (DsWildRates.itcmKeep: Boundless Black 2's), put back by the
     * core after every job and over a loaded state; empty [bytes] = none. Android's MgbaCore.pkNdsKeepItcm. Emu thread. */
    fun ndsKeepItcm(addr: Int, bytes: ByteArray) {
        if (!pk_nds_active()) return
        if (bytes.isEmpty()) pk_nds_keep_itcm(addr.toUInt(), null, 0u)
        else bytes.usePinned { pk_nds_keep_itcm(addr.toUInt(), it.addressOf(0).reinterpret(), bytes.size.toUInt()) }
    }

    /** Queue a DS field action (PC, FLY_CHECK, FLY) for the next frame; returns sequence id or 0. Emu thread. */
    fun ndsAction(action: Int, a0: Int = 0, a1: Int = 0, a2: Int = 0, a3: Int = 0): Int {
        if (!pk_nds_active()) return 0
        val args = intArrayOf(a0, a1, a2, a3)
        return args.usePinned { pk_nds_action(action, it.addressOf(0).reinterpret()) }
    }

    /** Status of a queued DS action: 1 ran, 0 waiting, -1 failed/unavailable. Emu thread. */
    fun ndsActionStatus(seq: Int): Int = if (pk_nds_active()) pk_nds_action_status(seq) else -1

    /** Results of a completed DS action (32 words), or null if not ready. Emu thread. */
    fun ndsActionResults(seq: Int): IntArray? {
        if (!pk_nds_active()) return null
        val out = IntArray(32)
        val ok = out.usePinned { pk_nds_action_results(seq, it.addressOf(0).reinterpret()) }
        return if (ok) out else null
    }

    /** Cancels and unhooks any armed DS field action immediately (before save/load/rewind/stop). Emu thread. */
    fun ndsActionCancel() {
        if (pk_nds_active()) pk_nds_action_cancel()
    }

    /** DS EXPAND controls. Emu thread. */
    fun ndsWideEnable(on: Boolean) {
        if (pk_nds_active()) pk_nds_wide_enable(on)
    }
    fun ndsWideWindow(x: Int, y: Int, w: Int, h: Int) {
        if (pk_nds_active()) pk_nds_wide_window(x, y, w, h)
    }
    fun ndsWideDraw(out: IntArray, x: Int, y: Int, w: Int, h: Int): Boolean {
        if (!pk_nds_active() || w <= 0 || h <= 0 ||
            w > PK_API_WIDE_MAX_WIDTH.toInt() || h > PK_API_WIDE_MAX_HEIGHT.toInt()) return false
        if (w.toLong() * h.toLong() > out.size.toLong()) return false
        return out.usePinned { pk_nds_wide_draw(it.addressOf(0).reinterpret(), x, y, w, h) }
    }
    val ndsWideScene: Int get() = if (pk_nds_active()) pk_nds_wide_scene() else com.pokedaisy.app.WideCamera.SCENE_OFF

    /** DS RESOLUTION (ANGLE Metal GPU 3D at 2x-8x, or 1x software fallback). */
    fun ndsSetScale(scale: Int) {
        if (pk_nds_active()) pk_nds_set_scale(scale)
    }
    val ndsScale: Int get() = if (pk_nds_active()) pk_nds_scale() else 1
    val ndsGpuSupported: Int get() = pk_nds_gpu_supported()
    val ndsPresented: Boolean get() = pk_nds_active() && pk_nds_presented()

    /**
     * Acquired GPU-composited IOSurfaceRef + generation-qualified lease token; must be paired with [ndsIosurfaceRelease].
     * When ANGLE supports `EGL_ANGLE_metal_shared_event_sync`, [sharedEvent] and [signalValue] (> 0) carry the GPU fence
     * that Metal waits on before sampling the wrapped IOSurface; otherwise null / 0 (native `glFinish` completed).
     */
    data class NdsIosurface(
        val surface: COpaquePointer,
        val token: Long,
        val sharedEvent: MTLSharedEventProtocol? = null,
        val signalValue: ULong = 0uL,
    )

    /**
     * Retains and returns the latest GPU-composited IOSurfaceRef for the DS top screen (+ EXPAND window), writing
     * `[x, y, w, h, texelW, texelH]` into [info] when provided. Caller must pair every non-null return with
     * [ndsIosurfaceRelease]. Emu thread.
     */
    fun ndsIosurfaceAcquire(info: IntArray? = null): NdsIosurface? = memScoped {
        if (!pk_nds_active()) return@memScoped null
        val token = alloc<LongVar>()
        val eventPtr = alloc<COpaquePointerVar>()
        val signalVal = alloc<ULongVar>()
        val surf = if (info != null && info.size >= 6) {
            info.usePinned { pk_nds_iosurface_acquire(it.addressOf(0), token.ptr, eventPtr.ptr, signalVal.ptr) }
        } else {
            pk_nds_iosurface_acquire(null, token.ptr, eventPtr.ptr, signalVal.ptr)
        } ?: return@memScoped null
        val rawEvent = eventPtr.value
        val sharedEvent = rawEvent?.let { CFBridgingRelease(it.reinterpret()) as? MTLSharedEventProtocol }
        val waitValue = if (sharedEvent != null) signalVal.value else 0uL
        NdsIosurface(surf, token.value, sharedEvent, waitValue)
    }

    /** Releases a lease token retained by [ndsIosurfaceAcquire]. Safe from any thread; stale generations are ignored. */
    fun ndsIosurfaceRelease(token: Long) = pk_nds_iosurface_release(token)

    /** Disables the GPU path after a persistent Metal/IOSurface interop failure and falls back to 1x software 3D. Emu thread. */
    fun ndsGpuDisable() {
        if (pk_nds_active()) pk_nds_gpu_disable()
    }

    /** Loaded DS cart header revision byte, or -1 with no DS game. */
    val ndsRomRevision: Int get() = if (pk_nds_active()) pk_nds_rom_revision() else -1

    /** Diagnostic: true when the active DS ROM is backed by MAP_PRIVATE mmap rather than heap copy. */
    val ndsRomIsMmap: Boolean get() = pk_nds_rom_is_mmap()

    /** STEADY FF music for Nintendo DS (pk_nds_music.h). Emu thread, between frames. */
    val ndsBgm: Int get() = if (pk_nds_active()) pk_nds_bgm() else -1
    val ndsBgmState: Int get() = if (pk_nds_active()) pk_nds_bgm_state() else -1
    fun ndsMusicStart(): Boolean = pk_nds_active() && pk_nds_music_start()
    /** Fills [dst] (interleaved stereo shorts) with one frame of the music copy's audio; returns shorts written. */
    fun ndsMusicRead(dst: ShortArray): Int {
        if (!pk_nds_active() || dst.size < 2) return 0
        val frames = dst.usePinned { pk_nds_music_play(it.addressOf(0), dst.size / 2) }
        return if (frames > 0) frames * 2 else 0
    }
    fun ndsMusicFadeOut(frames: Int) {
        if (pk_nds_active()) pk_nds_music_fade_out(frames)
    }
    fun ndsMusicStop() {
        if (pk_nds_active()) pk_nds_music_stop()
    }
}
