package com.sumanpresi.photobackup.backup

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sumanpresi.photobackup.MainActivity
import com.sumanpresi.photobackup.PhotoBackupApplication
import com.sumanpresi.photobackup.R
import com.sumanpresi.photobackup.data.ActivityLog
import com.sumanpresi.photobackup.data.BackupIndex
import com.sumanpresi.photobackup.data.DocEntry
import com.sumanpresi.photobackup.data.DriveRepository
import com.sumanpresi.photobackup.data.GalleryRepository
import com.sumanpresi.photobackup.data.StallGuard
import com.sumanpresi.photobackup.data.Verification
import com.sumanpresi.photobackup.data.backupKey
import com.sumanpresi.photobackup.data.uniqueName
import com.sumanpresi.photobackup.util.formatBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest

/**
 * Copies the photos and videos of the saved [BackupJob] to the drive, in the background, as a foreground
 * service with a progress notification (so Android does not stop it while you use other apps).
 *
 * How each photo is copied so that nothing can be lost:
 *  1. The original file is read once and its SHA-256 checksum is computed while copying.
 *  2. It is written to a hidden temporary file in the destination folder and flushed to the
 *     drive (fsync), so a pulled cable leaves only a temp file, never a broken photo.
 *  3. The temporary file is read back from the drive and its size and checksum must match.
 *  4. Only then is it renamed to the real name. If a different file with that name already
 *     exists, the new one gets "name (1).jpg" — nothing on the drive is ever overwritten.
 *  5. The result is recorded on the drive (.photo-backup/index.jsonl) and on the phone, so an
 *     interrupted backup resumes exactly where it stopped.
 * The phone's photos are only read, never changed.
 */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val drive = DriveRepository(context)
    private val store = BackupJobStore(context)
    private val resolver = context.contentResolver
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private var lastNotify = 0L

    private class SourceMissing(msg: String) : IOException(msg)
    private class VerifyFailed(msg: String) : IOException(msg)
    private class Pause(msg: String) : Exception(msg)

    private sealed interface Outcome {
        data class Copied(val name: String, val sha: String, val bytes: Long) : Outcome
        data class AlreadyThere(val name: String, val sha: String) : Outcome
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(notification("Preparing backup…", 0, 0, true))

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val job = store.load() ?: return@withContext Result.success()
        if (store.isComplete()) return@withContext Result.success()
        runCatching { setForeground(getForegroundInfo()) } // still works (slower) if Android refuses

        val done = store.done()
        var p = BackupProgress(
            state = BackupState.RUNNING,
            total = job.items.size,
            bytesTotal = job.items.sumOf { it.size },
            destLabel = job.destLabel,
        )
        done.values.forEach { p = p.count(it.status) }
        p = p.copy(
            processed = done.values.count { it.status != ItemStatus.FAILED },
            bytesDone = job.items.filter { done[it.id]?.status.let { s -> s != null && s != ItemStatus.FAILED } }.sumOf { it.size },
            failed = 0,
        )
        BackupBus.update(p)

        try {
            if (!reachable(job.tree)) throw Pause("The drive is not connected. Plug it in and tap Resume.")
            val index = BackupIndex(applicationContext, drive, job.tree)
            val known = try {
                StallGuard.run("reading the backup record") { index.load() }
            } catch (e: StallGuard.DriveStalled) {
                throw Pause(STALLED)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                emptyMap()
            }
            val rootId = drive.treeRootId(job.tree)
            val destDirs = HashMap<String, String>()
            val rootDirs = HashMap<String, String>()
            val listings = HashMap<String, MutableMap<String, DocEntry>>()
            fun listing(folderId: String) = listings.getOrPut(folderId) {
                drive.list(job.tree, folderId, includeHidden = true).associateByTo(HashMap()) { it.name.lowercase() }
            }

            for (item in job.items) {
                currentCoroutineContext().ensureActive()
                val prev = done[item.id]
                if (prev != null && prev.status != ItemStatus.FAILED) continue

                p = p.copy(currentName = item.name, currentAlbum = item.relativePath)
                publish(p)
                val key = backupKey(item.relativePath, item.name, item.size)

                // The drive's own record says this photo was backed up before. Skip it ONLY if the
                // copy is still there with the recorded size AND both the copy and the phone's
                // photo still have the recorded SHA-256 fingerprint. Otherwise copy it again.
                val rec = known[key]
                if (rec != null) {
                    val dir = rec.dest.substringBeforeLast('/', "")
                    val name = rec.dest.substringAfterLast('/')
                    p = p.copy(currentName = "Checking ${item.name}")
                    publish(p)
                    val verified = try {
                        StallGuard.run("checking ${item.name}") { act ->
                            val folderId = runCatching { drive.resolvePath(job.tree, rootId, dir, false, rootDirs) }.getOrNull()
                            act.tick()
                            val onDrive = folderId?.let { listing(it)[name.lowercase()] }
                            act.tick()
                            onDrive != null && onDrive.size == rec.size && runCatching {
                                Verification.isVerifiedCopy(
                                    recordSha = rec.sha256,
                                    recordSize = rec.size,
                                    phoneSha = sha256(sourceUri(item), source = true, act),
                                    driveSha = sha256(onDrive.uri, source = false, act),
                                    driveSize = onDrive.size,
                                )
                            }.getOrElse { if (it is java.io.InterruptedIOException) throw it else false }
                        }
                    } catch (e: StallGuard.DriveStalled) {
                        throw Pause(STALLED)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        false
                    }
                    if (verified) {
                        store.markDone(DoneEntry(item.id, ItemStatus.ALREADY_ON_DRIVE, rec.dest, ""))
                        p = p.count(ItemStatus.ALREADY_ON_DRIVE).advance(item.size)
                        continue
                    }
                }

                var attempt = 0
                while (true) {
                    attempt++
                    var attemptBytes = 0L
                    try {
                        // All drive work for this photo runs under the stall guard: if the drive stops
                        // answering (pulled out, failing card), the backup pauses instead of hanging.
                        val (status, dest) = StallGuard.run("copying ${item.name}") { act ->
                            val folderId = drive.resolvePath(job.tree, job.destDocId, item.relativePath, true, destDirs)!!
                            act.tick()
                            val files = listing(folderId)
                            act.tick()
                            val outcome = copyOne(item, job.tree, folderId, files, act) { n ->
                                attemptBytes += n
                                p = p.copy(bytesDone = p.bytesDone + n); publish(p)
                            }
                            val (name, sha, status) = when (outcome) {
                                is Outcome.Copied -> Triple(outcome.name, outcome.sha, ItemStatus.COPIED)
                                is Outcome.AlreadyThere -> Triple(outcome.name, outcome.sha, ItemStatus.ALREADY_ON_DRIVE)
                            }
                            val dest = listOf(job.destPath, item.relativePath, name).filter { it.isNotBlank() }.joinToString("/")
                            act.tick()
                            index.append(
                                BackupIndex.Record(
                                    key, sha, item.size, "${item.relativePath}/${item.name}", dest,
                                    System.currentTimeMillis(), BackupIndex.deviceName,
                                ),
                            )
                            status to dest
                        }
                        store.markDone(DoneEntry(item.id, status, dest, ""))
                        p = if (status == ItemStatus.COPIED) p.count(status).copy(processed = p.processed + 1)
                        else p.count(status).advance(item.size)
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: SourceMissing) {
                        p = p.copy(bytesDone = p.bytesDone - attemptBytes)
                        store.markDone(DoneEntry(item.id, ItemStatus.SOURCE_MISSING, "", e.message ?: ""))
                        p = p.count(ItemStatus.SOURCE_MISSING).advance(item.size)
                        break
                    } catch (e: StallGuard.DriveStalled) {
                        p = p.copy(bytesDone = p.bytesDone - attemptBytes)
                        throw Pause(STALLED)
                    } catch (e: Exception) {
                        p = p.copy(bytesDone = p.bytesDone - attemptBytes)
                        if (!reachable(job.tree)) {
                            throw Pause("The drive was disconnected while copying ${item.name}. Nothing was lost: plug it back in and tap Resume.")
                        }
                        if (isNoSpace(e)) throw Pause("The drive is full. Free up space on it (or choose another drive) and tap Resume.")
                        listings.clear() // re-read folders in case something changed
                        if (isTooLarge(e)) {
                            // Retrying cannot help: FAT32 drives cannot hold a file of 4 GB or more.
                            store.markDone(DoneEntry(item.id, ItemStatus.FAILED, "", "Too big for this drive (4 GB or more). Use a drive formatted as exFAT."))
                            p = p.copy(failed = p.failed + 1, processed = p.processed + 1)
                            break
                        }
                        if (attempt >= 3) {
                            store.markDone(DoneEntry(item.id, ItemStatus.FAILED, "", e.message ?: e.javaClass.simpleName))
                            p = p.copy(failed = p.failed + 1, processed = p.processed + 1)
                            break
                        }
                    }
                }
                publish(p)
            }

            store.markComplete()
            p = p.copy(state = BackupState.FINISHED, currentName = "", currentAlbum = "")
            BackupBus.update(p)
            ActivityLog.add(
                applicationContext, if (p.failed > 0) ActivityLog.Level.WARN else ActivityLog.Level.OK,
                "Backup finished: ${p.copied} copied + verified, ${p.alreadyOnDrive} already on drive (fingerprint-checked)" +
                    (if (p.failed > 0) ", ${p.failed} failed" else "") + (if (p.missing > 0) ", ${p.missing} no longer on phone" else ""),
            )
            notifyFinal(
                "Backup finished",
                "${p.copied} copied, ${p.alreadyOnDrive} already on drive" + if (p.failed > 0) ", ${p.failed} could not be copied" else "",
            )
            Result.success()
        } catch (e: Pause) {
            BackupBus.update(p.copy(state = BackupState.PAUSED, message = e.message))
            ActivityLog.add(applicationContext, ActivityLog.Level.WARN, "Backup paused: ${e.message}")
            notifyFinal("Backup paused", e.message ?: "")
            Result.failure()
        } catch (e: CancellationException) {
            if (stoppedForTimeLimit()) {
                // Android 15+ allows background data-sync work about 6 hours a day. Opening the app
                // gives it a fresh allowance, so Resume from the app continues the backup.
                val msg = "Android pauses long background copies after about 6 hours. " +
                    "Everything copied so far is safe: open the app and tap Resume to continue."
                ActivityLog.add(applicationContext, ActivityLog.Level.WARN, "Backup paused by Android's time limit after ${p.processed} of ${p.total} items")
                BackupBus.update(p.copy(state = BackupState.PAUSED, message = msg))
                notifyFinal("Backup paused", msg)
            } else {
                ActivityLog.add(applicationContext, ActivityLog.Level.INFO, "Backup stopped after ${p.processed} of ${p.total} photos")
                BackupBus.update(p.copy(state = BackupState.CANCELLED, message = "Backup stopped. Photos copied so far are safe; tap Resume to continue."))
            }
            throw e
        }
    }

    private fun BackupProgress.count(s: ItemStatus) = when (s) {
        ItemStatus.COPIED -> copy(copied = copied + 1)
        ItemStatus.ALREADY_ON_DRIVE -> copy(alreadyOnDrive = alreadyOnDrive + 1)
        ItemStatus.SOURCE_MISSING -> copy(missing = missing + 1)
        ItemStatus.FAILED -> copy(failed = failed + 1)
    }

    private fun BackupProgress.advance(bytes: Long) = copy(processed = processed + 1, bytesDone = bytesDone + bytes)

    /** Copies one photo. Runs on a [StallGuard] thread: it reports progress through [act]. */
    private fun copyOne(
        item: JobItem,
        tree: Uri,
        folderId: String,
        files: MutableMap<String, DocEntry>,
        act: StallGuard.Activity,
        onBytes: (Long) -> Unit,
    ): Outcome {
        val src = sourceUri(item)

        // Same name already there with the same size? Compare contents before deciding.
        val sameName = files[item.name.lowercase()]
        if (sameName != null && !sameName.isDir && sameName.size == item.size) {
            val srcSha = sha256(src, source = true, act)
            if (sha256(sameName.uri, source = false, act) == srcSha) return Outcome.AlreadyThere(sameName.name, srcSha)
        }
        val target = uniqueName(item.name, files.keys)

        val tmpName = ".pbtmp-${item.id}"
        files[tmpName.lowercase()]?.let { drive.delete(it.uri); files.remove(tmpName.lowercase()) }
        val tmp = drive.createFile(tree, folderId, "application/octet-stream", tmpName)
        act.tick()
        var committed = false
        try {
            val md = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            val input = try {
                resolver.openInputStream(src) ?: throw SourceMissing("Photo no longer on phone")
            } catch (e: FileNotFoundException) {
                throw SourceMissing("Photo no longer on phone")
            }
            DigestInputStream(input, md).use { din ->
                val pfd = resolver.openFileDescriptor(tmp, "w") ?: throw IOException("Cannot write to drive")
                pfd.use {
                    FileOutputStream(it.fileDescriptor).use { out ->
                        val buf = ByteArray(BUFFER)
                        while (true) {
                            act.tick()
                            val n = din.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            copied += n
                            onBytes(n.toLong())
                        }
                        out.flush()
                        out.fd.sync() // make sure the bytes are physically on the drive
                        act.tick()
                    }
                }
            }
            val srcSha = md.digest().toHex()

            val written = drive.stat(tmp)?.second ?: -1
            if (written >= 0 && written != copied) throw VerifyFailed("Size on drive does not match ($written vs $copied bytes)")
            val dstSha = sha256(tmp, source = false, act)
            if (dstSha != srcSha) throw VerifyFailed("Checksum on drive does not match")

            act.tick()
            val finalUri = drive.rename(tmp, target)
            committed = true
            act.tick()
            val finalName = drive.stat(finalUri)?.first?.takeIf { it.isNotEmpty() } ?: target
            files[finalName.lowercase()] = DocEntry(
                android.provider.DocumentsContract.getDocumentId(finalUri), finalUri, finalName, item.mime, copied, System.currentTimeMillis(),
            )
            return Outcome.Copied(finalName, srcSha, copied)
        } finally {
            if (!committed) drive.delete(tmp)
        }
    }

    /**
     * The photo exactly as stored. With "media location" permission Android gives the original
     * bytes including GPS coordinates; without it Android would silently strip the location.
     */
    private fun sourceUri(item: JobItem): Uri = GalleryRepository.originalUri(applicationContext, item.id, item.mime)

    private fun sha256(uri: Uri, source: Boolean, act: StallGuard.Activity): String {
        val md = MessageDigest.getInstance("SHA-256")
        val input = try {
            resolver.openInputStream(uri)
        } catch (e: FileNotFoundException) {
            if (source) throw SourceMissing("Photo no longer on phone") else throw e
        } ?: throw IOException("Cannot read $uri")
        input.use {
            val buf = ByteArray(BUFFER)
            while (true) {
                act.tick()
                val n = it.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().toHex()
    }

    /** True if the drive answers within a short time. A drive that doesn't answer counts as gone. */
    private suspend fun reachable(tree: Uri): Boolean = try {
        StallGuard.run("checking that the drive is connected", idleMs = 20_000) { drive.isReachable(tree) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    /** True when Android stopped this work because the daily foreground-service time ran out. */
    private fun stoppedForTimeLimit(): Boolean =
        Build.VERSION.SDK_INT >= 31 && stopReason == WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT

    /** The file system refused a file this big (FAT32 stops just under 4 GB, error EFBIG). */
    private fun isTooLarge(e: Throwable): Boolean {
        var t: Throwable? = e
        while (t != null) {
            val m = t.message ?: ""
            if (m.contains("EFBIG") || m.contains("File too large", ignoreCase = true)) return true
            t = t.cause
        }
        return false
    }

    private fun isNoSpace(e: Throwable): Boolean {
        var t: Throwable? = e
        while (t != null) {
            val m = t.message ?: ""
            if (m.contains("ENOSPC") || m.contains("No space", ignoreCase = true)) return true
            t = t.cause
        }
        return false
    }

    private fun publish(p: BackupProgress) {
        BackupBus.update(p)
        val now = System.currentTimeMillis()
        if (now - lastNotify < 700) return
        lastNotify = now
        val pct = if (p.bytesTotal > 0) ((p.bytesDone * 100) / p.bytesTotal).toInt() else 0
        val text = "${p.processed} of ${p.total} photos · ${formatBytes(p.bytesDone)} of ${formatBytes(p.bytesTotal)}"
        notifications.notify(NOTIFICATION_ID, notification(text, pct, 100, false))
    }

    private fun notification(text: String, progress: Int, max: Int, indeterminate: Boolean): Notification {
        val ctx = applicationContext
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(ctx, PhotoBackupApplication.CHANNEL_BACKUP)
            .setSmallIcon(R.drawable.ic_stat_backup)
            .setContentTitle("Backing up photos")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(max, progress, indeterminate)
            .setContentIntent(open)
            .addAction(0, "Stop", WorkManager.getInstance(ctx).createCancelPendingIntent(id))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun notifyFinal(title: String, text: String) {
        val ctx = applicationContext
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(
            ctx, 1, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        notifications.notify(
            RESULT_NOTIFICATION_ID,
            NotificationCompat.Builder(ctx, PhotoBackupApplication.CHANNEL_BACKUP)
                .setSmallIcon(R.drawable.ic_stat_backup)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun foregroundInfo(n: Notification) =
        ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    companion object {
        const val UNIQUE_NAME = "photo-backup"
        private const val NOTIFICATION_ID = 8081
        private const val RESULT_NOTIFICATION_ID = 8082
        private const val BUFFER = 256 * 1024
        private const val STALLED = "The drive stopped responding, so the backup was paused. Nothing was lost. " +
            "Unplug the drive, plug it back in and tap Resume."

        /** Starts (or resumes) the saved job. */
        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<BackupWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
        }
    }
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
