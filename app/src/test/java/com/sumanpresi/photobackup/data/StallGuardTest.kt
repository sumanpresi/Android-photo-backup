package com.sumanpresi.photobackup.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A drive that stops answering must not freeze the app. */
class StallGuardTest {

    @Test fun returnsTheResult() = assertEquals(42, runBlocking { StallGuard.run("x") { 42 } })

    @Test fun passesErrorsOnUnchanged() {
        try {
            runBlocking { StallGuard.run("x") { throw IOException("EIO") } }
            fail()
        } catch (e: IOException) {
            assertEquals("EIO", e.message)
            assertFalse(e is StallGuard.DriveStalled)
        }
    }

    @Test fun aCallThatNeverReturnsEndsAsStalled() {
        val stuck = CountDownLatch(1) // never counted down: like a read from an unplugged drive
        val started = System.nanoTime()
        try {
            runBlocking { StallGuard.run("copying a.jpg", idleMs = 300) { stuck.await(); 1 } }
            fail("should have given up")
        } catch (e: StallGuard.DriveStalled) {
            assertTrue(e.message!!.contains("copying a.jpg"))
        }
        val tookMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        assertTrue("took $tookMs ms", tookMs < 3_000)
    }

    @Test fun slowWorkThatKeepsMakingProgressIsNotStopped() {
        val r = runBlocking {
            StallGuard.run("copying a big video", idleMs = 300) { act ->
                repeat(10) { Thread.sleep(100); act.tick() } // 1 s in total, never 300 ms without progress
                "done"
            }
        }
        assertEquals("done", r)
    }

    @Test fun workThatWasGivenUpOnStopsAtItsNextTick() {
        val ticked = CountDownLatch(1)
        var after: Throwable? = null
        val done = CountDownLatch(1)
        try {
            runBlocking {
                StallGuard.run("x", idleMs = 200) { act ->
                    try {
                        try { Thread.sleep(1_000) } catch (_: InterruptedException) { }
                        act.tick()
                        ticked.countDown()
                    } catch (e: Throwable) {
                        after = e
                    } finally {
                        done.countDown()
                    }
                }
            }
            fail()
        } catch (_: StallGuard.DriveStalled) {
        }
        assertTrue(done.await(3, TimeUnit.SECONDS))
        assertTrue(after is java.io.InterruptedIOException)
        assertEquals(1L, ticked.count)
    }

    @Test fun stallIsFoundInsideOtherErrors() {
        assertTrue(StallGuard.isStall(IOException("wrapped", StallGuard.DriveStalled("x"))))
        assertFalse(StallGuard.isStall(IOException("EIO")))
    }
}
