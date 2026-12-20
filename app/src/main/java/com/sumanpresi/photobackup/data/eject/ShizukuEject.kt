package com.sumanpresi.photobackup.data.eject

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Ejects (unmounts) a USB drive or SD card right from the app. Android lets only the system
 * unmount storage; Shizuku (a free app the user starts with Wireless debugging) lends the app the
 * rights of ADB's shell, which may. Without Shizuku the app falls back to Android's storage page.
 * No root, no hidden APIs and no new Android permission. Ported from FoldDesk OS.
 */
object ShizukuEject {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST = 4711

    /** Answers of [unmount] besides "ok", "notfound" and "failed:<why>". */
    const val OK = "ok"
    const val NOT_INSTALLED = "not-installed"
    const val NOT_RUNNING = "not-running"
    const val OLD = "old"
    const val DENIED = "denied"
    const val NO_ID = "no-id"

    /** Quick check (no prompt): could the app eject by itself right now? */
    fun isReady(): Boolean = runCatching { Shizuku.pingBinder() && !Shizuku.isPreV11() }.getOrDefault(false)

    /** Why the app can't eject by itself (one of the answers above), or null when Shizuku is ready. */
    fun notReadyReason(ctx: Context): String? = when {
        !runCatching { Shizuku.pingBinder() }.getOrDefault(false) -> if (isInstalled(ctx)) NOT_RUNNING else NOT_INSTALLED
        runCatching { Shizuku.isPreV11() }.getOrDefault(true) -> OLD
        else -> null
    }

    /**
     * Blocks (call it off the main thread): may wait for the user to answer Shizuku's permission
     * prompt. [uuid] is the drive's file-system UUID (StorageVolume.getUuid()). Answers "ok",
     * "not-installed", "not-running", "old", "denied", "no-id", "notfound" or "failed:<why>".
     */
    fun unmount(ctx: Context, uuid: String?): String {
        if (uuid.isNullOrEmpty()) return NO_ID
        notReadyReason(ctx)?.let { return it }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            if (Shizuku.shouldShowRequestPermissionRationale()) return DENIED // "Deny and don't ask again"
            val answered = CountDownLatch(1)
            val result = AtomicInteger(PackageManager.PERMISSION_DENIED)
            val l = Shizuku.OnRequestPermissionResultListener { code, grant ->
                if (code == REQUEST) {
                    result.set(grant)
                    answered.countDown()
                }
            }
            Shizuku.addRequestPermissionResultListener(l)
            try {
                Shizuku.requestPermission(REQUEST)
                answered.await(90, TimeUnit.SECONDS)
            } finally {
                Shizuku.removeRequestPermissionResultListener(l)
            }
            if (result.get() != PackageManager.PERMISSION_GRANTED) return DENIED
        }

        val args = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, EjectService::class.java.name))
            .daemon(false)
            .processNameSuffix("eject")
            .tag("photobackup-eject")
            .version(versionCode(ctx))
        val service = AtomicReference<IBinder?>(null)
        val connected = CountDownLatch(1)
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder != null && binder.pingBinder()) service.set(binder)
                connected.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName?) {}
        }
        Shizuku.bindUserService(args, conn)
        try {
            connected.await(20, TimeUnit.SECONDS)
            val b = service.get() ?: return "failed:Shizuku did not start the eject helper"
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(EjectService.DESCRIPTOR)
                data.writeString(uuid)
                b.transact(EjectService.UNMOUNT, data, reply, 0)
                reply.readException()
                return reply.readString() ?: "failed:no answer"
            } finally {
                data.recycle()
                reply.recycle()
            }
        } catch (e: RemoteException) {
            return "failed:the eject helper stopped"
        } finally {
            try {
                Shizuku.unbindUserService(args, conn, true)
            } catch (_: RuntimeException) {
                // Shizuku already gone
            }
        }
    }

    fun isInstalled(ctx: Context): Boolean = try {
        ctx.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** Intent that opens Shizuku (to start it), or its download page when it is not installed. */
    fun shizukuIntent(ctx: Context): Intent =
        (ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Pushes everything written onto the drives to the hardware (the system's "sync"). */
    fun flush(): Boolean = runCatching {
        val p = ProcessBuilder("sync").redirectErrorStream(true).start()
        val done = p.waitFor(60, TimeUnit.SECONDS) && p.exitValue() == 0
        if (!done) p.destroy()
        done
    }.getOrDefault(false)

    /** A short line for the dialog when the app could not eject by itself (null: nothing to add). */
    fun tipFor(reason: String): String? = when {
        reason == NOT_INSTALLED -> "Tip: with the free Shizuku app, this app can eject drives itself, without opening Settings."
        reason == NOT_RUNNING -> "Tip: start Shizuku (it stops when the phone restarts) and this app will eject drives itself."
        reason == DENIED -> "Shizuku permission was not given to this app, so the drive has to be ejected in Android's settings."
        reason == OLD -> "Tip: update Shizuku so this app can eject drives itself."
        reason == NO_ID -> "Android did not report an id for this drive, so it has to be ejected in Android's settings."
        reason == "notfound" -> "Shizuku could not find this drive, so it has to be ejected in Android's settings."
        reason.startsWith("failed:") -> "The app could not eject it (${reason.removePrefix("failed:")}). Usually another app still has a file open on it."
        else -> null
    }

    /** Should the dialog offer an "Open Shizuku" button for this answer? */
    fun offersShizuku(reason: String): Boolean = reason == NOT_INSTALLED || reason == NOT_RUNNING || reason == OLD

    private fun versionCode(ctx: Context): Int = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()
    } catch (_: PackageManager.NameNotFoundException) {
        1
    }
}
