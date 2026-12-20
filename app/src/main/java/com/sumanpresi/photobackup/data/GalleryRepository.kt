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
 * Reads the photos and videos stored in the phone's internal storage through MediaStore, which is the
 * same index Samsung Gallery uses. It never opens Google Photos or its data: Google Photos'
 * cloud-only pictures are not files on the phone, so they are not in this index, and app-private
 * folders (Android/data, Android/obb) are skipped explicitly.
 *
 * Nothing here writes to the phone. Deleting happens only through [deleteOrTrashRequest], which
 * shows Android's own confirmation dialog.
 */
class GalleryRepository(private val context: Context) {

    /** Photos and videos live in two MediaStore collections; both are read. */
    private val imageCollection: Uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val videoCollection: Uri = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    suspend fun scan(): List<LocalPhoto> = withContext(Dispatchers.IO) {
        val out = ArrayList<LocalPhoto>()
        query(imageCollection, "image/jpeg", out)
        query(videoCollection, "video/mp4", out)
        // Newest first across both collections, as Samsung Gallery shows them.
        out.sortByDescending { it.dateTaken }
        out
    }

    private fun query(collection: Uri, defaultMime: String, out: MutableList<LocalPhoto>) {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE,
        )
        // Trashed and half-written (pending) items are excluded by MediaStore by default.
        context.contentResolver.query(collection, projection, null, null, null)?.use { c ->
            val idC = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val relC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val bucketC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
            val bucketNameC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val sizeC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val takenC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val modC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val mimeC = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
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
                    relativePath = rel.ifEmpty { if (collection == videoCollection) "Movies" else "Pictures" },
                    bucketId = c.getLong(bucketC),
                    album = c.getString(bucketNameC) ?: rel.substringAfterLast('/'),
                    size = c.getLong(sizeC),
                    dateTaken = taken,
                    // Keep the type consistent with the collection: it decides which address is read later.
                    mime = c.getString(mimeC)?.takeIf { isVideoMime(it) == isVideoMime(defaultMime) } ?: defaultMime,
                )
            }
        }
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
    fun deleteOrTrashRequest(items: Collection<LocalPhoto>, permanently: Boolean) =
        items.map { it.uri }.let { uris ->
            if (permanently) MediaStore.createDeleteRequest(context.contentResolver, uris)
            else MediaStore.createTrashRequest(context.contentResolver, uris, true)
        }

    companion object {
        /**
         * Most photos in one delete or trash request. Android sends the whole list in one system
         * call, which fails (TransactionTooLargeException) above about 1 MB, roughly several
         * thousand photos. Larger selections are split and confirmed batch by batch.
         */
        const val DELETE_BATCH_SIZE = 1000

        fun <T> deleteBatches(items: List<T>, size: Int = DELETE_BATCH_SIZE): List<List<T>> =
            if (items.isEmpty()) emptyList() else items.chunked(size)

        /**
         * The photo exactly as stored. With "location in photos" permission Android gives the
         * original bytes including GPS coordinates; without it Android silently strips them.
         * Backups and all later fingerprint checks read through this same address.
         * [mime] picks the photo or video collection ("video/…" means a video).
         */
        fun originalUri(context: Context, id: Long, mime: String): Uri {
            val collection = if (isVideoMime(mime)) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = ContentUris.withAppendedId(collection, id)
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
