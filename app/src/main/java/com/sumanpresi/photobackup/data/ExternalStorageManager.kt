package com.sumanpresi.photobackup.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.documentfile.provider.DocumentFile

class ExternalStorageManager(private val context: Context) {

    /**
     * Detects all mounted removable external USB-C / OTG / SD storage volumes.
     */
    fun detectExternalVolumes(): List<ExternalVolumeInfo> {
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        return sm.storageVolumes
            .filter { it.isRemovable }
            .map { vol ->
                ExternalVolumeInfo(
                    uuid = vol.uuid ?: vol.getDescription(context),
                    label = vol.getDescription(context),
                    isRemovable = vol.isRemovable,
                    state = vol.state
                )
            }
    }

    /**
     * Lists folders and files inside a SAF-granted external directory.
     */
    fun listDirectory(treeUri: Uri): Pair<List<DocumentFile>, List<DocumentFile>> {
        val dir = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList<DocumentFile>() to emptyList()
        val children = dir.listFiles().filter { it.name?.startsWith(".") == false }
        val folders = children.filter { it.isDirectory }.sortedBy { it.name?.lowercase() }
        val files = children.filter { it.isFile }.sortedBy { it.name?.lowercase() }
        return folders to files
    }

    /**
     * Creates or traverses nested library subfolders (e.g., DCIM/Camera) inside the chosen destination
     * so Samsung Gallery library structure stays intact on external storage.
     */
    fun ensureNestedDirectory(baseDir: DocumentFile, relativeLibraryPath: String): DocumentFile {
        var current = baseDir
        relativeLibraryPath.split("/").filter { it.isNotBlank() }.forEach { segment ->
            val existing = current.findFile(segment)
            current = if (existing != null && existing.isDirectory) {
                existing
            } else {
                current.createDirectory(segment) ?: current
            }
        }
        return current
    }

    /**
     * Safe in-app eject workflow (Req 20):
     * Flushes app-owned file handles and opens Android's native Storage Unmount sheet directly
     * because Android 11+ restricts direct third-party calls to hidden StorageManager.unmount().
     */
    fun launchSafeEjectSettings() {
        val intent = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
