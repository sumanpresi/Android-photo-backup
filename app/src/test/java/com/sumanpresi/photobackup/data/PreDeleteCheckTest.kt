package com.sumanpresi.photobackup.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** The rules that decide which photos may be removed from the phone. */
class PreDeleteCheckTest {
    private val shaA = "a".repeat(64)
    private val shaB = "b".repeat(64)

    private fun rec(key: String, sha: String, size: Long, dest: String) =
        BackupIndex.Record(key, sha, size, "src", dest, 0, "test")

    private class Fake(
        val records: Map<String, BackupIndex.Record>,
        val drive: Map<String, Pair<Long, String?>>,
        val phone: Map<Long, String?>,
    ) : PreDeleteCheck.Source {
        var driveReads = 0
        override suspend fun records() = records
        override suspend fun driveCopy(dest: String) = drive[dest]?.let { (size, sha) ->
            PreDeleteCheck.DriveCopy(size) { driveReads++; sha }
        }
        override suspend fun phoneSha256(id: Long) = phone[id]
    }

    private val k1 = backupKey("DCIM/Camera", "1.jpg", 100)
    private val k2 = backupKey("DCIM/Camera", "2.jpg", 200)

    private fun check(fake: Fake, vararg c: PreDeleteCheck.Candidate) =
        runBlocking { PreDeleteCheck.verified(c.toList(), fake) }

    @Test fun matchingCopyPasses() {
        val fake = Fake(mapOf(k1 to rec(k1, shaA, 100, "B/DCIM/Camera/1.jpg")), mapOf("B/DCIM/Camera/1.jpg" to (100L to shaA)), mapOf(1L to shaA))
        assertEquals(listOf(1L), check(fake, PreDeleteCheck.Candidate(1, k1)))
    }

    @Test fun noRecordStaysOnPhone() {
        val fake = Fake(emptyMap(), mapOf("B/DCIM/Camera/1.jpg" to (100L to shaA)), mapOf(1L to shaA))
        assertEquals(emptyList<Long>(), check(fake, PreDeleteCheck.Candidate(1, k1)))
    }

    @Test fun missingCopyStaysOnPhone() {
        val fake = Fake(mapOf(k1 to rec(k1, shaA, 100, "B/DCIM/Camera/1.jpg")), emptyMap(), mapOf(1L to shaA))
        assertEquals(emptyList<Long>(), check(fake, PreDeleteCheck.Candidate(1, k1)))
    }

    @Test fun wrongSizeOnDriveStaysOnPhoneWithoutReadingIt() {
        val fake = Fake(mapOf(k1 to rec(k1, shaA, 100, "d/1.jpg")), mapOf("d/1.jpg" to (99L to shaA)), mapOf(1L to shaA))
        assertEquals(emptyList<Long>(), check(fake, PreDeleteCheck.Candidate(1, k1)))
        assertEquals(0, fake.driveReads)
    }

    @Test fun changedCopyOnDriveStaysOnPhone() {
        val fake = Fake(mapOf(k1 to rec(k1, shaA, 100, "d/1.jpg")), mapOf("d/1.jpg" to (100L to shaB)), mapOf(1L to shaA))
        assertEquals(emptyList<Long>(), check(fake, PreDeleteCheck.Candidate(1, k1)))
    }

    @Test fun changedPhotoOnPhoneStaysOnPhone() {
        val fake = Fake(mapOf(k1 to rec(k1, shaA, 100, "d/1.jpg")), mapOf("d/1.jpg" to (100L to shaA)), mapOf(1L to shaB))
        assertEquals(emptyList<Long>(), check(fake, PreDeleteCheck.Candidate(1, k1)))
    }

    @Test fun unreadableFilesStayOnPhone() {
        val fake = Fake(mapOf(k1 to rec(k1, shaA, 100, "d/1.jpg")), mapOf("d/1.jpg" to (100L to null)), mapOf(1L to shaA))
        assertEquals(emptyList<Long>(), check(fake, PreDeleteCheck.Candidate(1, k1)))
    }

    @Test fun readErrorOnOnePhotoDoesNotStopTheOthers() {
        val fake = object : PreDeleteCheck.Source {
            override suspend fun records() = mapOf(k1 to rec(k1, shaA, 100, "d/1.jpg"), k2 to rec(k2, shaB, 200, "d/2.jpg"))
            override suspend fun driveCopy(dest: String) =
                if (dest == "d/1.jpg") PreDeleteCheck.DriveCopy(100) { throw java.io.IOException("EIO") }
                else PreDeleteCheck.DriveCopy(200) { shaB }
            override suspend fun phoneSha256(id: Long) = if (id == 1L) shaA else shaB
        }
        val ok = runBlocking { PreDeleteCheck.verified(listOf(PreDeleteCheck.Candidate(1, k1), PreDeleteCheck.Candidate(2, k2)), fake) }
        assertEquals(listOf(2L), ok)
    }

    @Test fun duplicatesAreCheckedOnceAndProgressCountsUniquePhotos() {
        val fake = Fake(mapOf(k1 to rec(k1, shaA, 100, "d/1.jpg")), mapOf("d/1.jpg" to (100L to shaA)), mapOf(1L to shaA))
        val seen = ArrayList<Pair<Int, Int>>()
        val ok = runBlocking {
            PreDeleteCheck.verified(List(3) { PreDeleteCheck.Candidate(1, k1) }, fake) { i, n -> seen += i to n }
        }
        assertEquals(listOf(1L), ok)
        assertEquals(listOf(1 to 1), seen)
        assertEquals(1, fake.driveReads)
    }

    @Test fun aStalledDriveStopsTheWholeCheck() {
        val fake = object : PreDeleteCheck.Source {
            override suspend fun records() = mapOf(k1 to rec(k1, shaA, 100, "d/1.jpg"), k2 to rec(k2, shaB, 200, "d/2.jpg"))
            override suspend fun driveCopy(dest: String): PreDeleteCheck.DriveCopy = throw StallGuard.DriveStalled("looking for the copy")
            override suspend fun phoneSha256(id: Long) = shaA
        }
        try {
            runBlocking { PreDeleteCheck.verified(listOf(PreDeleteCheck.Candidate(1, k1), PreDeleteCheck.Candidate(2, k2)), fake) }
            org.junit.Assert.fail("expected the check to stop")
        } catch (e: StallGuard.DriveStalled) {
            // nothing may be deleted
        }
    }
}
