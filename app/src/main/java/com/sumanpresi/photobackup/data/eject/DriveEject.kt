package com.sumanpresi.photobackup.data.eject

import android.content.Context

/**
 * Ejects a drive the best way available: first the app's own one-tap Eject ([AdbEject], works
 * without any other app once set up), then Shizuku if it happens to be running ([ShizukuEject]).
 * If neither can, the answer says why and the app falls back to Android's storage settings.
 */
object DriveEject {

    /** Can the app eject by itself right now, without asking anything? (Quick, no prompt.) */
    fun isReady(ctx: Context): Boolean = AdbEject.isSetUp(ctx) || ShizukuEject.isReady()

    /**
     * Blocks (call off the main thread). Answers "ok", "notfound", "failed:<why>", or why the app
     * could not try (see [tipFor]).
     */
    fun unmount(ctx: Context, uuid: String?): String {
        if (uuid.isNullOrEmpty()) return ShizukuEject.NO_ID
        val viaAdb = if (AdbEject.isSetUp(ctx)) AdbEject.unmount(ctx, uuid) else AdbEject.NOT_SET_UP
        if (!AdbEject.isSetupProblem(viaAdb)) return viaAdb
        // The app's own way could not run (not set up, no Wi-Fi, ...): Shizuku, if it is running.
        if (ShizukuEject.isReady()) return ShizukuEject.unmount(ctx, uuid)
        return viaAdb
    }

    /** A short line explaining an answer of [unmount] (null: nothing to add). */
    fun tipFor(reason: String): String? = AdbEject.tipFor(reason) ?: ShizukuEject.tipFor(reason)

    /** Should the dialog offer to set up one-tap Eject for this answer? */
    fun offersSetup(reason: String?): Boolean = reason == AdbEject.NOT_SET_UP
}
