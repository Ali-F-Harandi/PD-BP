package com.pokedaisy.app.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [CloudLogs.send]: a game's logs go up once per change, and with neither the document goes. [CloudLogs.trim] keeps whole lines. */
class CloudLogsTest {
    @Test
    fun logsGoUpOncePerChange() {
        CloudLogs.forget()
        val cloud = FakeCloud()
        val a = cloud.device("Thor")
        val key = "d".repeat(40)
        val run = "v1\nrules\t0\t1\nenc\t3\t25\tCAUGHT\tROUTE 1\n"
        CloudLogs.send(a, key, CloudLogs.Logs(run, null))
        assertEquals(run to null, cloud.gameLogs[key])

        // The same again: nothing written (the fake's entry is left as a marker).
        cloud.gameLogs[key] = "unchanged" to null
        CloudLogs.send(a, key, CloudLogs.Logs(run, null))
        assertEquals("unchanged", cloud.gameLogs[key]!!.first)

        // A hunt started: both go.
        val hunts = "v1\nhunt\t1\tENCOUNTERS\t25\tEMBERPUP\t10\t8192\t0\tACTIVE\t0\t1\n"
        CloudLogs.send(a, key, CloudLogs.Logs(run, hunts))
        assertEquals(run to hunts, cloud.gameLogs[key])

        // The tracker off and no hunt: the document goes.
        CloudLogs.send(a, key, CloudLogs.Logs(null, null))
        assertFalse(key in cloud.gameLogs)
    }

    @Test
    fun trimKeepsWholeLines() {
        val line = "enc\t1\t2\tCAUGHT\t" + "X".repeat(90) + "\n"
        val long = "v1\n" + line.repeat(CloudLogs.MAX_CHARS / line.length + 50)
        val cut = CloudLogs.trim(long)
        assertTrue(cut.length <= CloudLogs.MAX_CHARS)
        assertTrue(cut.lines().drop(1).filter { it.isNotEmpty() }.all { it == line.trimEnd() })
        assertEquals("v1\n", CloudLogs.trim("v1\n"))
    }
}
