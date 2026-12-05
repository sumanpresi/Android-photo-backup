package com.sumanpresi.photobackup.data

import android.net.Uri

data class LocalPhoto(
    val id: Long,
    val contentUri: Uri,
    val displayName: String,
    val relativePath: String, // e.g., "DCIM/Camera/"
    val bucketName: String,   // Samsung Gallery library name
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val mimeType: String
)

data class GalleryLibrary(
    val name: String,
    val relativePath: String,
    val photos: List<LocalPhoto>
)

data class ExternalVolumeInfo(
    val uuid: String,
    val label: String,
    val isRemovable: Boolean,
    val state: String,
    val rootTreeUri: Uri? = null
)

data class BackupProgressState(
    val isRunning: Boolean = false,
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val currentFileName: String = "",
    val currentLibrary: String = "",
    val verifiedPhotoIds: List<Long> = emptyList(),
    val errorMessage: String? = null,
    val isFinished: Boolean = false
)
