package com.sumanpresi.photobackup.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scans ONLY local internal storage MediaStore images on Samsung Galaxy Z Fold 8
 * (VOLUME_EXTERNAL_PRIMARY). Explicitly ignores Google Photos cloud items and app storage.
 */
class GalleryScanner(private val context: Context) {

    suspend fun scanLocalGallery(): List<LocalPhoto> = withContext(Dispatchers.IO) {
        val photos = mutableListOf<LocalPhoto>()
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.IS_PENDING,
            MediaStore.Images.Media.IS_TRASHED
        )

        val selection = "${MediaStore.Images.Media.IS_PENDING} = 0 AND ${MediaStore.Images.Media.IS_TRASHED} = 0"
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"

        context.contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val relCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
            val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)

            while (cursor.moveToNext()) {
                val relPath = cursor.getString(relCol) ?: "DCIM/"
                // Guard: never touch hidden app caches or Google Photos private paths
                if (relPath.contains("com.google.android.apps.photos", ignoreCase = true)) continue

                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(collection, id)
                photos.add(
                    LocalPhoto(
                        id = id,
                        contentUri = uri,
                        displayName = cursor.getString(nameCol) ?: "IMG_$id.jpg",
                        relativePath = relPath.trimEnd('/'),
                        bucketName = cursor.getString(bucketCol) ?: "Gallery",
                        sizeBytes = cursor.getLong(sizeCol),
                        dateAddedSec = cursor.getLong(dateCol),
                        mimeType = cursor.getString(mimeCol) ?: "image/jpeg"
                    )
                )
            }
        }
        photos
    }

    fun groupByLibrary(photos: List<LocalPhoto>): List<GalleryLibrary> {
        return photos
            .groupBy { it.relativePath }
            .map { (path, items) ->
                GalleryLibrary(
                    name = items.firstOrNull()?.bucketName ?: path,
                    relativePath = path,
                    photos = items
                )
            }
            .sortedByDescending { it.photos.size }
    }
}
