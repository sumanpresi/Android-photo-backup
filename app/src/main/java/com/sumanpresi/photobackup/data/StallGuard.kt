package com.sumanpresi.photobackup.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Keeps a drive that stops answering from freezing the app.
 *
 * Android gives apps no timeout for reading, writing or listing files on a USB drive or SD card.
 * If the drive is pulled out at the wrong moment, or a failing card stops answering, that call
 * can block for a very long time, and the backup or a "Checking…" screen would hang with it.
 *
 * [run] does the drive work on a separate thread and waits for it while watching for progress.
 * The work calls [Activity.tick] as it goes (for example after every chunk it copies). If nothing
 * happens for [run]'s idle time, the wait ends with [DriveStalled] and the app carries on (the
 * backup pauses with a message). The stuck thread is left behind; it ends by itself once Android
 * gives up on the drive. Nothing it was doing can be half-finished on the drive: copies are only
 * named after they are verified, and a leftover temporary file is removed on the next run.
 */
object StallGuard {
    /** How long drive work may go without any progress before it counts as stalled. */
    const val IDLE_MS = 60_000L

    class DriveStalled(what: String) : IOException("The drive stopped responding while $what.")

    /** Progress signal from the drive work, and its way to notice that the wait was given up. */
    class Activity internal constructor() {
        @Volatile internal var last = System.nanoTime()
        @Volatile internal var abandoned = false

        /** Call after each step that made progress. Throws once the caller has stopped waiting. */
        fun tick() {
            if (abandoned) throw InterruptedIOException("Stopped waiting for the drive")
            last = System.nanoTime()
        }
    }

    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "drive-io").apply { isDaemon = true } }

    /**
     * Runs [block] (blocking drive work) and returns its result, or throws [DriveStalled] if it makes
     * no progress for [idleMs]. Exceptions from [block] are passed on unchanged. Coroutine
     * cancellation stops the wait at once.
     */
    suspend fun <T> run(what: String, idleMs: Long = IDLE_MS, block: (Activity) -> T): T = withContext(Dispatchers.IO) {
        val activity = Activity()
        val future = pool.submit(Callable { block(activity) })
        try {
            while (true) {
                try {
                    return@withContext future.get(POLL_MS, TimeUnit.MILLISECONDS)
                } catch (_: TimeoutException) {
                    // still working; check below
                } catch (e: ExecutionException) {
                    throw e.cause ?: e
                }
                currentCoroutineContext().ensureActive()
                if (isIdle(activity.last, System.nanoTime(), idleMs)) {
                    throw DriveStalled(what)
                }
            }
            @Suppress("UNREACHABLE_CODE")
            throw IllegalStateException()
        } catch (e: Throwable) {
            // Stalled, cancelled or failed: stop the work if it is still running.
            if (!future.isDone) {
                activity.abandoned = true
                future.cancel(true)
            }
            throw e
        }
    }

    /** True when the last progress was more than [idleMs] before [now] (both from System.nanoTime). */
    fun isIdle(lastNanos: Long, nowNanos: Long, idleMs: Long): Boolean = nowNanos - lastNanos > idleMs * 1_000_000

    /** True if [e] or one of its causes is [DriveStalled]. */
    fun isStall(e: Throwable): Boolean {
        var t: Throwable? = e
        while (t != null) {
            if (t is DriveStalled) return true
            t = t.cause
        }
        return false
    }

    private const val POLL_MS = 250L
}
