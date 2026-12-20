package com.sumanpresi.photobackup.data.format

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The check that runs right before a drive is taken from Android for formatting. */
class DriveInUseTest {
    private val internal = DriveInUse.Volume(uuid = null, removable = false, mounted = true)
    private fun usb(uuid: String, mounted: Boolean) = DriveInUse.Volume(uuid, removable = true, mounted = mounted)

    @Test fun mountedTargetIsInUse() =
        assertNotNull(DriveInUse.reason(listOf(internal, usb("AB12-CD34", true)), "AB12-CD34", "USB drive", backupRunning = false))

    @Test fun ejectedTargetIsFree() =
        assertNull(DriveInUse.reason(listOf(internal, usb("AB12-CD34", false)), "AB12-CD34", "USB drive", backupRunning = false))

    @Test fun targetGoneFromTheListIsFree() =
        assertNull(DriveInUse.reason(listOf(internal), "AB12-CD34", "USB drive", backupRunning = false))

    @Test fun otherMountedDriveDoesNotBlockAKnownTarget() =
        assertNull(DriveInUse.reason(listOf(internal, usb("AB12-CD34", false), usb("9999-0000", true)), "AB12-CD34", "USB drive", backupRunning = false))

    @Test fun unknownTargetWithAnyMountedRemovableDriveIsInUse() =
        assertNotNull(DriveInUse.reason(listOf(internal, usb("9999-0000", true)), null, "USB drive", backupRunning = false))

    @Test fun unknownTargetWithNothingMountedIsFree() =
        assertNull(DriveInUse.reason(listOf(internal, usb("9999-0000", false)), null, "USB drive", backupRunning = false))

    @Test fun internalStorageNeverCounts() =
        assertNull(DriveInUse.reason(listOf(internal), null, "USB drive", backupRunning = false))

    @Test fun aRunningBackupAlwaysBlocks() =
        assertNotNull(DriveInUse.reason(listOf(internal, usb("AB12-CD34", false)), "AB12-CD34", "USB drive", backupRunning = true))
}
