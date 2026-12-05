package com.sumanpresi.photobackup.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupIndexTest {
    private val rec = BackupIndex.Record(
        key = backupKey("DCIM/Camera", "IMG 1.jpg", 1234),
        sha256 = "a".repeat(64),
        size = 1234,
        source = "DCIM/Camera/IMG 1.jpg",
        dest = "Backups/DCIM/Camera/IMG 1.jpg",
        time = 1_700_000_000_000,
        device = "samsung SM-F9xx",
    )

    @Test fun lineRoundTrips() = assertEquals(rec, BackupIndex.parseLine(BackupIndex.formatLine(rec)))

    @Test fun oneRecordPerLine() {
        val line = BackupIndex.formatLine(rec)
        assertEquals(1, line.count { it == '\n' })
        assertEquals('\n', line.last())
    }

    @Test fun cutOffLineIsIgnored() {
        val line = BackupIndex.formatLine(rec)
        assertNull(BackupIndex.parseLine(line.substring(0, line.length / 2)))
    }

    @Test fun blankAndGarbageLinesAreIgnored() {
        assertNull(BackupIndex.parseLine(""))
        assertNull(BackupIndex.parseLine("   "))
        assertNull(BackupIndex.parseLine("not json"))
        assertNull(BackupIndex.parseLine("{\"k\":\"x\"}")) // missing fingerprint
    }

    @Test fun recordAfterDamagedLineStillReads() {
        // What append() writes after an earlier write was cut off: "<half line>" + "\n" + record
        val damaged = BackupIndex.formatLine(rec).take(20)
        val file = damaged + "\n" + BackupIndex.formatLine(rec)
        val parsed = file.lines().mapNotNull { BackupIndex.parseLine(it) }
        assertEquals(listOf(rec), parsed)
    }
}
