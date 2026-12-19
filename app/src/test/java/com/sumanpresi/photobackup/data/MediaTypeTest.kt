package com.sumanpresi.photobackup.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTypeTest {
    @Test
    fun videosAreRecognisedByMimeType() {
        assertTrue(isVideoMime("video/mp4"))
        assertTrue(isVideoMime("Video/3GPP"))
        assertFalse(isVideoMime("image/jpeg"))
        assertFalse(isVideoMime("image/heic"))
        assertFalse(isVideoMime(""))
    }
}
