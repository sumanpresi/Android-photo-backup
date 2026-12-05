package com.sumanpresi.photobackup.data

import android.app.PendingIntent
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

/**
 * Safely deletes ONLY verified backed-up photos from Samsung Gallery internal storage
 * using Android 11+ MediaStore.createDeleteRequest().
 */
object GalleryDeletionHelper {
    fun buildDeleteRequest(context: Context, verifiedPhotoUris: List<Uri>): PendingIntent {
        return MediaStore.createDeleteRequest(context.contentResolver, verifiedPhotoUris)
    }
}
