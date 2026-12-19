package com.sumanpresi.photobackup.data

import android.net.Uri
import android.os.storage.StorageVolume
import android.provider.DocumentsContract

/** One photo or video stored on the phone, as Samsung Gallery sees it (via MediaStore). */
data class LocalPhoto(
    val id: Long,
    val uri: Uri,
    val name: String,
    /** Folder on the phone, e.g. "DCIM/Camera" (no trailing slash). This is the album's folder. */
    val relativePath: String,
    val bucketId: Long,
    val album: String,
    val size: Long,
    val dateTaken: Long,
    val mime: String,
) {
    val isVideo: Boolean get() = isVideoMime(mime)

    /** Identifies "the same photo" across backups: its folder, file name and size. */
    val key: String get() = backupKey(relativePath, name, size)
}

fun isVideoMime(mime: String): Boolean = mime.startsWith("video/", ignoreCase = true)

fun backupKey(relativePath: String, name: String, size: Long): String =
    "${relativePath.trim('/')}/$name|$size"

/** An album = one folder of photos on the phone, like the albums in Samsung Gallery. */
data class Album(
    val bucketId: Long,
    val name: String,
    val relativePath: String,
    val photos: List<LocalPhoto>,
) {
    val cover: LocalPhoto get() = photos.first()
    val totalBytes: Long get() = photos.sumOf { it.size }
}

/** A removable drive (USB OTG stick / SSD / SD card) that Android reports as mounted. */
data class DriveVolume(
    val uuid: String?,
    val label: String,
    val freeBytes: Long?,
    val totalBytes: Long?,
    /** Folder the user has allowed this app to use on that drive, if any. */
    val treeUri: Uri?,
    val volume: StorageVolume,
)

/** A file or folder on the drive. */
data class DocEntry(
    val docId: String,
    val uri: Uri,
    val name: String,
    val mime: String,
    val size: Long,
    val modified: Long,
) {
    val isDir: Boolean get() = mime == DocumentsContract.Document.MIME_TYPE_DIR
    val isImage: Boolean get() = mime.startsWith("image/")
}

/** Name for a copy that does not clash with names already in a folder: "a.jpg" -> "a (1).jpg". */
fun uniqueName(name: String, takenLowercase: Set<String>): String {
    if (name.lowercase() !in takenLowercase) return name
    val dot = name.lastIndexOf('.')
    val base = if (dot > 0) name.substring(0, dot) else name
    val ext = if (dot > 0) name.substring(dot) else ""
    var i = 1
    while (true) {
        val candidate = "$base ($i)$ext"
        if (candidate.lowercase() !in takenLowercase) return candidate
        i++
    }
}
