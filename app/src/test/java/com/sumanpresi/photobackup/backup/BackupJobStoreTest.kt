package com.sumanpresi.photobackup.backup

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The saved job on the phone: what makes Resume and Try again work after a crash or unplug. */
@RunWith(RobolectricTestRunner::class)
class BackupJobStoreTest {
    private lateinit var store: BackupJobStore

    private val job = BackupJob(
        tree = Uri.parse("content://com.android.externalstorage.documents/tree/1234-5678%3A"),
        destDocId = "1234-5678:Backups",
        destPath = "Backups",
        destLabel = "USB drive › Backups",
        createdAt = 42,
        items = listOf(
            JobItem(1, 100, "image/jpeg", "DCIM/Camera", "a.jpg"),
            JobItem(2, 200, "video/mp4", "DCIM/Camera", "b\tc.mp4"), // a tab in a name must not break the file
            JobItem(3, 300, "image/jpeg", "Pictures/Screenshots", "s.png"),
        ),
    )

    @Before fun setUp() {
        store = BackupJobStore(ApplicationProvider.getApplicationContext())
        store.clear()
    }

    @Test fun noJobAtFirst() {
        assertNull(store.load())
        assertFalse(store.hasUnfinished())
    }

    @Test fun jobSurvivesSaveAndLoad() {
        store.save(job)
        val loaded = store.load()!!
        assertEquals(job.tree, loaded.tree)
        assertEquals(job.destDocId, loaded.destDocId)
        assertEquals(3, loaded.items.size)
        assertEquals("b c.mp4", loaded.items[1].name)
        assertTrue(store.hasUnfinished())
    }

    @Test fun resumeSkipsFinishedPhotosAndRetriesFailedOnes() {
        store.save(job)
        store.markDone(DoneEntry(1, ItemStatus.COPIED, "Backups/DCIM/Camera/a.jpg", ""))
        store.markDone(DoneEntry(2, ItemStatus.FAILED, "", "EIO"))
        val done = store.done()
        assertEquals(ItemStatus.COPIED, done[1]?.status)
        assertEquals(ItemStatus.FAILED, done[2]?.status)
        assertNull(done[3])
        assertEquals(listOf(2L), store.failures().map { it.id })
    }

    @Test fun latestEntryWinsSoAFixedPhotoIsNoLongerAFailure() {
        store.save(job)
        store.markDone(DoneEntry(2, ItemStatus.FAILED, "", "EIO"))
        store.markDone(DoneEntry(2, ItemStatus.COPIED, "Backups/DCIM/Camera/b c.mp4", ""))
        assertTrue(store.failures().isEmpty())
    }

    @Test fun tryAgainReopensOnlyWhenSomethingFailed() {
        store.save(job)
        store.markDone(DoneEntry(1, ItemStatus.COPIED, "x", ""))
        store.markComplete()
        assertEquals(0, store.reopenForRetry())
        assertTrue(store.isComplete())

        store.markDone(DoneEntry(3, ItemStatus.FAILED, "", "Checksum on drive does not match"))
        assertEquals(1, store.reopenForRetry())
        assertFalse(store.isComplete())
        assertTrue(store.hasUnfinished())
    }

    @Test fun aNewJobForgetsTheOldProgress() {
        store.save(job)
        store.markDone(DoneEntry(1, ItemStatus.COPIED, "x", ""))
        store.markComplete()
        store.save(job.copy(createdAt = 43))
        assertTrue(store.done().isEmpty())
        assertFalse(store.isComplete())
    }

    @Test fun damagedLinesInTheProgressFileAreSkipped() {
        store.save(job)
        store.markDone(DoneEntry(1, ItemStatus.COPIED, "x", ""))
        java.io.File(ApplicationProvider.getApplicationContext<android.content.Context>().filesDir, "backup/done.tsv")
            .appendText("garbage\nnot-a-number\tCOPIED\tx\n3\tNOT_A_STATUS\tx\n")
        assertEquals(setOf(1L), store.done().keys)
    }
}
