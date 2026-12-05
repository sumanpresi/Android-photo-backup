package com.sumanpresi.photobackup.data

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads the photos stored in the phone's internal storage through MediaStore, which is the
 * same index Samsung Gallery uses. It never opens Google Photos or its data: Google Photos'
 * cloud-only pictures are not files on the phone, so they are not in this index, and app-private
 * folders (Android/data, Android/obb) are skipped explicitly.
 *
 * Nothing here writes to the phone. Deleting happens only through [deleteOrTrashRequest], which
 * shows Android's own confirmation dialog.
 */
class GalleryRepository(private val context: Context) {

    val collection: Uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    suspend fun scan(): List<LocalPhoto> = withContext(Dispatchers.IO) {
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.MIME_TYPE,
        )
        val out = ArrayList<LocalPhoto>()
        // Trashed and half-written (pending) items are excluded by MediaStore by default.
        context.contentResolver.query(
            collection, projection, null, null,
            "${MediaStore.Images.Media.DATE_TAKEN} DESC",
        )?.use { c ->
            val idC = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameC = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val relC = c.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
            val bucketC = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
            val bucketNameC = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val sizeC = c.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val takenC = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val modC = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
            val mimeC = c.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
            while (c.moveToNext()) {
                val rel = (c.getString(relC) ?: "").trim('/')
                if (isExcludedPath(rel)) continue
                val id = c.getLong(idC)
                val name = c.getString(nameC) ?: continue
                val taken = c.getLong(takenC).takeIf { it > 0 } ?: (c.getLong(modC) * 1000)
                out += LocalPhoto(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    name = name,
                    relativePath = rel.ifEmpty { "Pictures" },
                    bucketId = c.getLong(bucketC),
                    album = c.getString(bucketNameC) ?: rel.substringAfterLast('/'),
                    size = c.getLong(sizeC),
                    dateTaken = taken,
                    mime = c.getString(mimeC) ?: "image/jpeg",
                )
            }
        }
        out
    }

    fun albums(photos: List<LocalPhoto>): List<Album> =
        photos.groupBy { it.relativePath }
            .map { (path, items) -> Album(items.first().bucketId, items.first().album, path, items) }
            .sortedWith(compareBy<Album> { albumRank(it.relativePath) }.thenBy { it.name.lowercase() })

    /** Camera first, then Screenshots, then everything else alphabetically (like Samsung Gallery). */
    private fun albumRank(path: String): Int = when {
        path.equals("DCIM/Camera", true) -> 0
        path.contains("Screenshots", true) -> 1
        else -> 2
    }

    /**
     * Gives an Android dialog that asks the user to move the photos to the trash (recoverable
     * for 30 days in Samsung Gallery / Android's trash) or delete them permanently.
     */
    fun deleteOrTrashRequest(ids: Collection<Long>, permanently: Boolean) =
        ids.map { ContentUris.withAppendedId(collection, it) }.let { uris ->
            if (permanently) MediaStore.createDeleteRequest(context.contentResolver, uris)
            else MediaStore.createTrashRequest(context.contentResolver, uris, true)
        }

    companion object {
        /**
         * The photo exactly as stored. With "location in photos" permission Android gives the
         * original bytes including GPS coordinates; without it Android silently strips them.
         * Backups and all later fingerprint checks read through this same address.
         */
        fun originalUri(context: Context, id: Long): Uri {
            val uri = ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), id)
            val canOriginal = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            return if (canOriginal) MediaStore.setRequireOriginal(uri) else uri
        }

        /**
         * Skips only app-private folders (Android/data, Android/obb) and anything belonging to
         * Google Photos. Android/media is shared media that Samsung Gallery shows (WhatsApp
         * Images, Telegram, …), so it IS included.
         */
        fun isExcludedPath(rel: String): Boolean {
            val r = rel.trim('/')
            return r.startsWith("Android/data", ignoreCase = true) ||
                r.startsWith("Android/obb", ignoreCase = true) ||
                r.contains("com.google.android.apps.photos", ignoreCase = true)
        }
    }
}
