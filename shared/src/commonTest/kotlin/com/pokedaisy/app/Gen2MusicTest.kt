package com.pokedaisy.app

import com.pokedaisy.app.companion.data.GEN2_MUSIC_CRYSTAL_REV1
import com.pokedaisy.app.companion.data.Gen1Music
import com.pokedaisy.app.companion.data.MemoryReader
import com.pokedaisy.app.companion.data.TelemetrySampler
import kotlin.test.*

class Gen2MusicTest {
    /** Crystal's audio WRAM, C100-C2FF. */
    private class FakeWram : MemoryReader {
        val ram = ByteArray(0x200)
        override fun readCoreMemory(addr: Long, size: Int) = ram.copyOfRange((addr - 0xC100).toInt(), (addr - 0xC100).toInt() + size)
        fun channel(n: Int, id: Int, on: Boolean) {
            val b = 1 + 0x32 * n
            ram[b] = id.toByte()
            ram[b + 3] = if (on) 1 else 0
        }
    }

    @Test fun theSongIsWhatTheChannelsPlayNotWMusicId() {
        // The Thor's state after a save loaded on ROUTE 29: wMusicID still 0x08, the channels playing 0x34.
        val r = FakeWram()
        r.ram[0x19D] = 0x08
        for (n in 0 until 4) r.channel(n, 0x34, on = true)
        assertEquals(Gen1Music.key(0, 0x34), Gen1Music.current(r, GEN2_MUSIC_CRYSTAL_REV1))
        // Channel 1 off (a song without it): the first one that's on.
        r.channel(0, 0x11, on = false)
        assertEquals(Gen1Music.key(0, 0x34), Gen1Music.current(r, GEN2_MUSIC_CRYSTAL_REV1))
    }

    @Test fun steadyMusicSourcePairsAKnownCartridgeWithItsLiveSongKey() {
        val source = assertNotNull(SteadyMusicSource.forCartridge(gba = false) { GEN2_MUSIC_CRYSTAL_REV1.sha1 })
        val r = FakeWram()
        r.channel(0, 0x34, on = true)
        assertEquals(Gen1Music.key(0, 0x34), source.current(r))
        assertNull(SteadyMusicSource.forCartridge(gba = false) { "unknown SHA-1" })
        assertNull(SteadyMusicSource.forCartridge(gba = false) { null })
        assertNotNull(SteadyMusicSource.forCartridge(gba = true) { error("GBA doesn't need the Game Boy hash") })
    }

    @Test fun silenceIsNoSong() {
        val r = FakeWram()
        r.channel(0, 0x34, on = false)
        assertNull(Gen1Music.current(r, GEN2_MUSIC_CRYSTAL_REV1))
    }

    /** FF SOUNDS: wChannel5Flags1 - wChannel8Flags1 (what WaitSFX polls: C1CC, C1FE, C230, C262) and wLowHealthAlarm. */
    @Test fun effectChannelsAreTheOnesTheGameWaitsOn() {
        val crystal = GEN2_MUSIC_CRYSTAL_REV1.effectChannels
        assertEquals(listOf(0xC1CC, 0xC1FE, 0xC230, 0xC262), List(4) { crystal.flags + it * crystal.stride })
        assertEquals(1, crystal.mask)
        assertEquals(0xC2A6, crystal.alarm)
        assertEquals(0xC1A6, Gen1Music.forSha1(TelemetrySampler.GOLD_SHA1)!!.effectChannels.alarm)
        // A hack's alarm isn't looked up; its channels are the engine's.
        assertEquals(0, Gen1Music.forSha1(TelemetrySampler.CRYSTAL_LEGACY_V1_3_1_SHA1)!!.effectChannels.alarm)
        val polished = Gen1Music.forSha1(TelemetrySampler.POLISHED_CRYSTAL_V3_2_3_SHA1)!!.effectChannels
        assertEquals(0xCB86 + 4 * 0x24 to 0x24, polished.flags to polished.stride)
        val v330 = Gen1Music.forSha1(TelemetrySampler.POLISHED_CRYSTAL_V3_3_0_SHA1)!!.effectChannels
        assertEquals(0xC2FC + 4 * 0x24 to 0x24, v330.flags to v330.stride)
        // Gen 1: wChannelSoundIDs' CHAN5-8.
        val red = Gen1Music.forSha1(TelemetrySampler.RED_SHA1)!!.effectChannels
        assertEquals(listOf(0xC02A, 1, 0xFF, 0), listOf(red.flags, red.stride, red.mask, red.alarm))
        assertNull(SteadyMusicSource.forCartridge(gba = true) { null }!!.effectChannels)
    }

    // GitHub #390: every Gen 2 game but Crystal had no table, so STEADY played the sped-up game audio.
    @Test fun gen2GamesHaveTheirMusicTables() {
        val games = TelemetrySampler.CRYSTAL_CLEAR_SHA1S + TelemetrySampler.POLISHED_CRYSTAL_SHA1S +
            TelemetrySampler.GOLD_SHA1 + TelemetrySampler.SILVER_SHA1
        for (sha1 in games) assertNotNull(Gen1Music.forSha1(sha1), sha1)
    }

    @Test fun goldReadsItsOwnChannels() {
        val t = Gen1Music.forSha1(TelemetrySampler.GOLD_SHA1)!!
        val r = object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int) = when (addr) {
                0xC004L -> byteArrayOf(1)        // wChannel1Flags1: on
                0xC001L -> byteArrayOf(0x2A, 0)  // wChannel1MusicID
                else -> ByteArray(size)
            }
        }
        assertEquals(Gen1Music.key(0, 0x2A), Gen1Music.current(r, t))
    }

    @Test fun polishedCrystalsIdSitsSevenBytesBeforeItsFlags() {
        val t = Gen1Music.forSha1(TelemetrySampler.POLISHED_CRYSTAL_V3_2_3_SHA1)!!
        val r = object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int) = when (addr) {
                0xCB86L -> byteArrayOf(1)        // wChannel1Flags: on
                0xCB7FL -> byteArrayOf(0x78, 0)  // wChannel1MusicID: ROUTE 1
                else -> ByteArray(size)
            }
        }
        assertEquals(Gen1Music.key(0, 0x78), Gen1Music.current(r, t))
    }
}
