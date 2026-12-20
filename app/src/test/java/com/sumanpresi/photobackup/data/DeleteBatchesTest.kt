package com.sumanpresi.photobackup.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteBatchesTest {
    @Test fun nothingToDeleteGivesNoBatches() =
        assertTrue(GalleryRepository.deleteBatches(emptyList<Int>()).isEmpty())

    @Test fun smallSelectionIsOneBatch() =
        assertEquals(listOf((1..10).toList()), GalleryRepository.deleteBatches((1..10).toList()))

    @Test fun largeSelectionIsSplitWithoutLosingOrRepeatingPhotos() {
        val ids = (1..2_501).toList()
        val batches = GalleryRepository.deleteBatches(ids)
        assertEquals(3, batches.size)
        assertTrue(batches.all { it.size <= GalleryRepository.DELETE_BATCH_SIZE })
        assertEquals(ids, batches.flatten())
    }

    @Test fun exactMultipleHasNoEmptyBatch() {
        val batches = GalleryRepository.deleteBatches((1..2_000).toList())
        assertEquals(listOf(1_000, 1_000), batches.map { it.size })
    }
}
