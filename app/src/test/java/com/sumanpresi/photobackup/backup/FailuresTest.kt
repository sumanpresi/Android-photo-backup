package com.sumanpresi.photobackup.backup

import org.junit.Assert.assertEquals
import org.junit.Test

class FailuresTest {
    private fun item(id: Long, name: String, album: String = "DCIM/Camera/") = JobItem(id, 100, "image/jpeg", album, name)

    @Test
    fun listsOnlyPhotosWhoseLastAttemptFailed_inJobOrder() {
        val items = listOf(item(1, "a.jpg"), item(2, "b.jpg"), item(3, "c.jpg", "Pictures/WhatsApp Images/"), item(4, "d.jpg"))
        val done = mapOf(
            1L to DoneEntry(1, ItemStatus.COPIED, "x/a.jpg", ""),
            // failed earlier, copied by a later resume: the latest entry counts
            2L to DoneEntry(2, ItemStatus.ALREADY_ON_DRIVE, "x/b.jpg", ""),
            3L to DoneEntry(3, ItemStatus.FAILED, "", "Checksum on drive does not match"),
            4L to DoneEntry(4, ItemStatus.FAILED, "", "write failed: EIO (I/O error)"),
        )
        val f = failuresOf(items, done)
        assertEquals(listOf(3L, 4L), f.map { it.id })
        assertEquals("Pictures/WhatsApp Images", f[0].album)
        assertEquals("c.jpg", f[0].name)
        assertEquals("The copy on the drive did not match the photo (checked 3 times)", f[0].reason)
        assertEquals("Read or write error (the drive or card may be failing)", f[1].reason)
    }

    @Test
    fun photosNotTriedYetOrMissingAreNotFailures() {
        val items = listOf(item(1, "a.jpg"), item(2, "b.jpg"))
        val done = mapOf(2L to DoneEntry(2, ItemStatus.SOURCE_MISSING, "", "gone"))
        assertEquals(emptyList<Failure>(), failuresOf(items, done))
    }

    @Test
    fun reasonsInPlainWords() {
        assertEquals("Unknown error", plainReason(""))
        assertEquals("The copy on the drive was incomplete (checked 3 times)", plainReason("Size on drive does not match (10 vs 20 bytes)"))
        assertEquals("No permission to read the photo or write to the drive", plainReason("open failed: EACCES (Permission denied)"))
        assertEquals("Something else", plainReason("Something else"))
        assertEquals(160, plainReason("x".repeat(500)).length)
    }
}
