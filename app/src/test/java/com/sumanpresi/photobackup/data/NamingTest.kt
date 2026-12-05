package com.sumanpresi.photobackup.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NamingTest {
    @Test fun keepsNameWhenFree() = assertEquals("a.jpg", uniqueName("a.jpg", setOf("b.jpg")))

    @Test fun neverOverwritesExistingFile() {
        assertEquals("a (1).jpg", uniqueName("a.jpg", setOf("a.jpg")))
        assertEquals("a (2).jpg", uniqueName("a.jpg", setOf("a.jpg", "a (1).jpg")))
    }

    @Test fun clashIsCaseInsensitiveLikeUsbDrives() = assertEquals("IMG (1).JPG", uniqueName("IMG.JPG", setOf("img.jpg")))

    @Test fun keyIgnoresSlashes() = assertEquals(backupKey("/DCIM/Camera/", "x.jpg", 5), backupKey("DCIM/Camera", "x.jpg", 5))

    @Test fun skipsAppPrivateAndGooglePhotosFolders() {
        assertTrue(GalleryRepository.isExcludedPath("Android/data/com.example/cache"))
        assertTrue(GalleryRepository.isExcludedPath("Android/obb/com.example"))
        // Shared media that Samsung Gallery shows must be included:
        assertFalse(GalleryRepository.isExcludedPath("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images"))
        assertFalse(GalleryRepository.isExcludedPath("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents"))
        assertFalse(GalleryRepository.isExcludedPath("Google Drive/2 Areas/Finance/Pending Maintenance C5C"))
        assertFalse(GalleryRepository.isExcludedPath("DCIM/Document scans"))
        assertTrue(GalleryRepository.isExcludedPath("Pictures/com.google.android.apps.photos/cache"))
        assertFalse(GalleryRepository.isExcludedPath("DCIM/Camera"))
        assertFalse(GalleryRepository.isExcludedPath("Pictures/Screenshots"))
    }
}
