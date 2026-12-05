package com.sumanpresi.photobackup.data

import com.sumanpresi.photobackup.data.FormatGuide.FileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatGuideTest {
    private val gb = 1_000_000_000L

    @Test fun smallDriveGetsFat32() {
        assertEquals(FileSystem.FAT32, FormatGuide.phoneWouldUse(16 * gb))
        assertEquals(FileSystem.FAT32, FormatGuide.phoneWouldUse(32 * gb))
    }

    @Test fun bigDriveGetsExfat() {
        assertEquals(FileSystem.EXFAT, FormatGuide.phoneWouldUse(64 * gb))
        assertEquals(FileSystem.EXFAT, FormatGuide.phoneWouldUse(118L * 1024 * 1024 * 1024))
        assertEquals(FileSystem.EXFAT, FormatGuide.phoneWouldUse(null))
    }

    @Test fun ntfsAlwaysNeedsComputer() {
        assertFalse(FormatGuide.phoneCanMake(FileSystem.NTFS, 16 * gb))
        assertFalse(FormatGuide.phoneCanMake(FileSystem.NTFS, 1000 * gb))
        assertTrue(FormatGuide.phoneCanMake(FileSystem.EXFAT, 128 * gb))
        assertFalse(FormatGuide.phoneCanMake(FileSystem.FAT32, 128 * gb))
    }

    @Test fun appMakesExfatAndFat32NotNtfs() {
        assertTrue(FormatGuide.appCanMake(FileSystem.EXFAT))
        assertTrue(FormatGuide.appCanMake(FileSystem.FAT32))
        assertFalse(FormatGuide.appCanMake(FileSystem.NTFS))
    }

    @Test fun everyFormatHasInfo() {
        FileSystem.entries.forEach { assertTrue(FormatGuide.info(it).short.isNotBlank()) }
    }
}
