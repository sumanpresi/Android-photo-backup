package com.sumanpresi.photobackup.data.format

import java.io.IOException

/**
 * Decides whether a USB drive may be taken over for formatting, so the app never takes a drive
 * that Android (or this app) is still using.
 *
 * Taking over means claiming the drive's USB interface with force, which makes Android drop the
 * drive at once, like pulling it out. That is only safe once Android has unmounted it (Settings →
 * Storage → Unmount/Eject) and no backup is writing to it. Android doesn't say which USB device a
 * mounted volume belongs to, so if the drive can't be identified, any mounted removable volume
 * counts as "maybe this drive".
 */
object DriveInUse {

    /** What Android reports about one storage volume (from StorageManager). */
    data class Volume(val uuid: String?, val removable: Boolean, val mounted: Boolean)

    /** Thrown right before a takeover that the check refused. Nothing on the drive was touched. */
    class InUseException(message: String) : IOException(message)

    /**
     * Why the drive must not be taken over now, or null if it may be.
     * [targetUuid] is the volume the user chose to format (null if unknown), [driveLabel] its name.
     */
    fun reason(volumes: List<Volume>, targetUuid: String?, driveLabel: String, backupRunning: Boolean): String? {
        if (backupRunning) return "A backup is running and may be writing to the drive. Stop it or let it finish first."
        val mounted = volumes.filter { it.removable && it.mounted }
        return when {
            targetUuid != null && mounted.any { it.uuid == targetUuid } ->
                "Android still has $driveLabel mounted, so apps may be using it. Eject it in Android's storage settings first."
            targetUuid == null && mounted.isNotEmpty() ->
                "Android still has a removable drive mounted, and the app can't tell whether it is this one. Eject it in Android's storage settings first."
            else -> null
        }
    }
}
