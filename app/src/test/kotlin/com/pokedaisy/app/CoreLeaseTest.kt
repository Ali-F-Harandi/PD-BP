package com.pokedaisy.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class CoreLeaseTest {
    private val second = 1_000_000_000L

    @Test fun `a start stopped while it waits doesn't let the next one in beside the first`() {
        val lease = CoreLease()
        assertTrue(lease.acquire(second) { true })          // game A, still closing
        val wantB = AtomicBoolean(true)
        val gotB = AtomicBoolean(true)
        val b = thread { gotB.set(lease.acquire(10 * second) { wantB.get() }) }
        wantB.set(false)
        b.join(3000)
        assertFalse("a stopped start ends at once", b.isAlive)
        assertFalse(gotB.get())

        val inC = CountDownLatch(1)
        val c = thread { if (lease.acquire(10 * second) { true }) { inC.countDown(); lease.release() } }
        assertFalse("C is in while A still has the core", inC.await(300, TimeUnit.MILLISECONDS))
        lease.release()                                     // A's pkDeinit is done
        assertTrue(inC.await(3, TimeUnit.SECONDS))
        c.join(3000)
    }

    @Test fun `gives up after its wait and leaves the core to whoever has it`() {
        val lease = CoreLease()
        assertTrue(lease.acquire(second) { true })
        assertFalse(lease.acquire(second / 20) { true })
        lease.release()
        assertTrue(lease.acquire(0) { true })
    }

    @Test fun `never two at once`() {
        val lease = CoreLease()
        val inside = AtomicInteger()
        val most = AtomicInteger()
        val runs = AtomicInteger()
        List(6) {
            thread {
                repeat(20) {
                    if (lease.acquire(20 * second) { true }) try {
                        most.accumulateAndGet(inside.incrementAndGet(), ::maxOf)
                        Thread.sleep(1)
                        runs.incrementAndGet()
                    } finally { inside.decrementAndGet(); lease.release() }
                }
            }
        }.forEach { it.join(30_000) }
        assertEquals(1, most.get())
        assertEquals(120, runs.get())
    }
}
