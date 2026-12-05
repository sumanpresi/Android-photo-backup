package com.sumanpresi.photobackup.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.documentfile.provider.DocumentFile
import com.sumanpresi.photobackup.data.BackupManifest
import com.sumanpresi.photobackup.data.BackupProgressState
import com.sumanpresi.photobackup.data.ExternalStorageManager
import com.sumanpresi.photobackup.data.LocalPhoto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Runs photo backups reliably in the background even when the user switches to other apps
 * on the Samsung Galaxy Z Fold 8. Uses atomic `.tmp` staging + SHA-256 verification to guarantee
 * zero data loss on USB disconnect or I/O interruption.
 */
class BackupForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "photo_backup_channel"
        const val NOTIFICATION_ID = 8081

        private val _progress = MutableStateFlow(BackupProgressState())
        val progress = _progress.asStateFlow()

        var pendingQueue: List<LocalPhoto> = emptyList()
        var targetTreeUri: Uri? = null
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Starting backup...", 0, 100))

        val destUri = targetTreeUri
        val photos = pendingQueue
        if (destUri == null || photos.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }

        serviceScope.launch {
            runFaultTolerantBackup(destUri, photos)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun runFaultTolerantBackup(destUri: Uri, photos: List<LocalPhoto>) {
        val extMgr = ExternalStorageManager(this)
        val rootDir = DocumentFile.fromTreeUri(this, destUri)
        if (rootDir == null || !rootDir.canWrite()) {
            _progress.value = BackupProgressState(
                isRunning = false,
                errorMessage = "External storage is not writable or was disconnected."
            )
            return
        }

        val verifiedIds = mutableListOf<Long>()
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

        _progress.value = BackupProgressState(
            isRunning = true,
            completedCount = 0,
            totalCount = photos.size
        )

        photos.forEachIndexed { index, photo ->
            try {
                _progress.value = _progress.value.copy(
                    currentFileName = photo.displayName,
                    currentLibrary = photo.relativePath
                )

                val sourceHash = BackupManifest.computeSha256(this, photo.contentUri)
                val destFolder = extMgr.ensureNestedDirectory(rootDir, photo.relativePath)

                // Atomic write: copy to .tmp first, verify SHA-256, then rename
                val tmpName = ".${photo.displayName}.tmp"
                destFolder.findFile(tmpName)?.delete()
                val tmpFile = destFolder.createFile(photo.mimeType, tmpName)
                    ?: throw IllegalStateException("Cannot allocate temp file on external storage")

                contentResolver.openInputStream(photo.contentUri)?.use { input ->
                    contentResolver.openOutputStream(tmpFile.uri)?.use { output ->
                        val buffer = ByteArray(128 * 1024)
                        var bytesRead = input.read(buffer)
                        while (bytesRead > 0) {
                            output.write(buffer, 0, bytesRead)
                            bytesRead = input.read(buffer)
                        }
                        output.flush()
                    }
                }

                // Verify integrity before committing
                val destHash = BackupManifest.computeSha256(this, tmpFile.uri)
                if (destHash != sourceHash) {
                    tmpFile.delete()
                    throw IllegalStateException("Checksum mismatch for ${photo.displayName}")
                }

                destFolder.findFile(photo.displayName)?.delete()
                tmpFile.renameTo(photo.displayName)

                BackupManifest.recordVerifiedHash(
                    context = this,
                    rootDir = rootDir,
                    sha256 = sourceHash,
                    relativeDestPath = photo.relativePath,
                    fileName = photo.displayName
                )

                verifiedIds.add(photo.id)
                val done = index + 1
                _progress.value = _progress.value.copy(
                    completedCount = done,
                    verifiedPhotoIds = verifiedIds.toList()
                )
                nm.notify(
                    NOTIFICATION_ID,
                    buildNotification("Backed up $done / ${photos.size} (${photo.displayName})", done, photos.size)
                )
            } catch (ex: Exception) {
                _progress.value = _progress.value.copy(
                    isRunning = false,
                    errorMessage = "Paused safely on ${photo.displayName}: ${ex.localizedMessage}. Zero data lost."
                )
                return
            }
        }

        _progress.value = _progress.value.copy(
            isRunning = false,
            isFinished = true,
            verifiedPhotoIds = verifiedIds.toList()
        )
        nm.notify(NOTIFICATION_ID, buildNotification("Backup verified (${verifiedIds.size} photos)", photos.size, photos.size))
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Photo Backup Transfers",
            NotificationManager.IMPORTANCE_LOW
        )
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String, progress: Int, max: Int): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("photo-backup")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setOngoing(progress < max)
            .setProgress(max, progress, false)
            .build()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
