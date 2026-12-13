package com.pokedaisy.app.companion.data

import okio.FileSystem
import okio.SYSTEM
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SupportAndShareTest {
    @Test fun romSupportRequestUrlEncodesFields() {
        val gba = RomSupportRequestUrl.build(
            name = "Pokemon Unbound",
            gameCode = "BPRE",
            revision = 1,
            isGameBoy = false,
            size = 33554432L,
            sha1 = "0ce2a880aa097f1dce4e1db8ee513d0e82d15859",
        )
        assertEquals(
            "https://pokedaisy.com/feedback/#game=Pokemon%20Unbound&game_code=BPRE%20%28rev%201%29&size=33554432&sha1=0ce2a880aa097f1dce4e1db8ee513d0e82d15859",
            gba,
        )
        val gb = RomSupportRequestUrl.build(
            name = "Crystal",
            gameCode = null,
            revision = null,
            isGameBoy = true,
            size = 2097152L,
            sha1 = null,
        )
        assertEquals(
            "https://pokedaisy.com/feedback/#game=Crystal&game_code=Game%20Boy&size=2097152&sha1=",
            gb,
        )
    }

    @Test fun bestEffortShareQueueEnqueuesAndFlushes() {
        val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-share-${Random.nextLong().toULong()}"
        FileSystem.SYSTEM.createDirectories(dir)
        try {
            val valid = BestEffortReport(
                sha1 = "0ce2a880aa097f1dce4e1db8ee513d0e82d15859",
                size = 33554432L,
                gameCode = "BPRE",
                revision = 0,
                matchedAs = "UNBOUND",
                full = false,
                off = setOf(BestEffort.Part.DEX),
            )
            assertNull(BestEffortShareQueue.body(valid.copy(sha1 = "bad"), "1.1.4"))
            assertFalse(BestEffortShareQueue.enqueue(dir, valid.copy(sha1 = "bad"), "1.1.4"))
            assertTrue(BestEffortShareQueue.enqueue(dir, valid, "1.1.4"))
            assertTrue(BestEffortShareQueue.hasQueued(dir))

            // Transient error keeps the record queued.
            BestEffortShareQueue.flush(dir) { "offline" }
            assertTrue(BestEffortShareQueue.hasQueued(dir))

            // Success removes the queue file.
            val sent = mutableListOf<String>()
            BestEffortShareQueue.flush(dir) { sent += it; null }
            assertEquals(1, sent.size)
            assertFalse(BestEffortShareQueue.hasQueued(dir))
        } finally {
            FileSystem.SYSTEM.deleteRecursively(dir)
        }
    }
}
