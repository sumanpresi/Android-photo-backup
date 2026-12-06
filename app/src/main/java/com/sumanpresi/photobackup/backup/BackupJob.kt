package com.sumanpresi.photobackup.backup

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream

/** One photo queued for backup. */
data class JobItem(
    val id: Long,
    val size: Long,
    val mime: String,
    val relativePath: String,
    val name: String,
)

/** A backup job, saved on the phone so it can be resumed after a crash, reboot or unplugged drive. */
data class BackupJob(
    val tree: Uri,
    /** Folder chosen on the drive (document id) and its readable path from the drive folder. */
    val destDocId: String,
    val destPath: String,
    val destLabel: String,
    val createdAt: Long,
    val items: List<JobItem>,
)

enum class ItemStatus { COPIED, ALREADY_ON_DRIVE, SOURCE_MISSING, FAILED }

data class DoneEntry(val id: Long, val status: ItemStatus, val dest: String, val note: String)

/** A photo that could not be copied, and why (in plain words). */
data class Failure(val id: Long, val album: String, val name: String, val reason: String)

/**
 * The photos of a job whose last attempt failed, in the job's order. A photo that failed and was
 * copied later (a resume or Try again) is not listed: the latest entry for each photo counts.
 */
fun failuresOf(items: List<JobItem>, done: Map<Long, DoneEntry>): List<Failure> =
    items.mapNotNull { item ->
        val d = done[item.id]
        if (d?.status != ItemStatus.FAILED) null
        else Failure(item.id, item.relativePath.trimEnd('/'), item.name, plainReason(d.note))
    }

/** Short, readable reasons for the usual failures; anything else is shown as Android gave it. */
fun plainReason(note: String): String = when {
    note.isBlank() -> "Unknown error"
    note.contains("Checksum", ignoreCase = true) -> "The copy on the drive did not match the photo (checked 3 times)"
    note.contains("Size on drive", ignoreCase = true) -> "The copy on the drive was incomplete (checked 3 times)"
    note.contains("EACCES", ignoreCase = true) || note.contains("Permission", ignoreCase = true) -> "No permission to read the photo or write to the drive"
    note.contains("EIO", ignoreCase = true) -> "Read or write error (the drive or card may be failing)"
    else -> note.take(160)
}

/**
 * Stores the current job in the app's private folder:
 *  - job.tsv   : what to copy and where
 *  - done.tsv  : one line per finished photo (appended + synced after each photo)
 *  - complete  : exists once the whole job has finished
 */
class BackupJobStore(context: Context) {
    private val dir = File(context.filesDir, "backup").apply { mkdirs() }
    private val jobFile = File(dir, "job.tsv")
    private val doneFile = File(dir, "done.tsv")
    private val completeFile = File(dir, "complete")

    fun save(job: BackupJob) {
        val tmp = File(dir, "job.tsv.tmp")
        tmp.bufferedWriter().use { w ->
            w.write("tree\t${job.tree}\n")
            w.write("destDocId\t${clean(job.destDocId)}\n")
            w.write("destPath\t${clean(job.destPath)}\n")
            w.write("destLabel\t${clean(job.destLabel)}\n")
            w.write("created\t${job.createdAt}\n")
            job.items.forEach {
                w.write("item\t${it.id}\t${it.size}\t${clean(it.mime)}\t${clean(it.relativePath)}\t${clean(it.name)}\n")
            }
        }
        doneFile.delete()
        completeFile.delete()
        tmp.renameTo(jobFile)
    }

    fun load(): BackupJob? {
        if (!jobFile.exists()) return null
        val header = HashMap<String, String>()
        val items = ArrayList<JobItem>()
        jobFile.forEachLine { line ->
            val p = line.split('\t')
            if (p[0] == "item" && p.size >= 6) {
                items += JobItem(p[1].toLong(), p[2].toLong(), p[3], p[4], p[5])
            } else if (p.size >= 2) header[p[0]] = p[1]
        }
        val tree = header["tree"] ?: return null
        return BackupJob(
            tree = Uri.parse(tree),
            destDocId = header["destDocId"] ?: return null,
            destPath = header["destPath"] ?: "",
            destLabel = header["destLabel"] ?: "",
            createdAt = header["created"]?.toLongOrNull() ?: 0,
            items = items,
        )
    }

    fun markDone(entry: DoneEntry) {
        FileOutputStream(doneFile, true).use { out ->
            out.write("${entry.id}\t${entry.status}\t${clean(entry.dest)}\t${clean(entry.note)}\n".toByteArray())
            out.fd.sync()
        }
    }

    /** Finished photos by id. FAILED entries are not counted as done, so a resume retries them. */
    fun done(): Map<Long, DoneEntry> {
        if (!doneFile.exists()) return emptyMap()
        val out = LinkedHashMap<Long, DoneEntry>()
        doneFile.forEachLine { line ->
            val p = line.split('\t')
            if (p.size >= 3) runCatching {
                out[p[0].toLong()] = DoneEntry(p[0].toLong(), ItemStatus.valueOf(p[1]), p[2], p.getOrElse(3) { "" })
            }
        }
        return out
    }

    fun markComplete() { completeFile.writeText(System.currentTimeMillis().toString()) }

    /**
     * Opens a finished job again so the photos that failed are tried once more (the others are
     * done and are skipped). Returns how many will be tried.
     */
    fun reopenForRetry(): Int {
        val job = load() ?: return 0
        val n = failuresOf(job.items, done()).size
        if (n > 0) completeFile.delete()
        return n
    }

    /** The photos of the current job that could not be copied, with the reason. */
    fun failures(): List<Failure> = load()?.let { failuresOf(it.items, done()) } ?: emptyList()
    fun isComplete(): Boolean = completeFile.exists()

    /** True if a job was started but did not finish (drive unplugged, phone restarted, cancelled...). */
    fun hasUnfinished(): Boolean = jobFile.exists() && !completeFile.exists()

    fun clear() { jobFile.delete(); doneFile.delete(); completeFile.delete() }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')
}

enum class BackupState { IDLE, RUNNING, FINISHED, PAUSED, CANCELLED }

data class BackupProgress(
    val state: BackupState = BackupState.IDLE,
    val total: Int = 0,
    val processed: Int = 0,
    val copied: Int = 0,
    val alreadyOnDrive: Int = 0,
    val failed: Int = 0,
    val missing: Int = 0,
    val bytesDone: Long = 0,
    val bytesTotal: Long = 0,
    val currentName: String = "",
    val currentAlbum: String = "",
    val destLabel: String = "",
    /** Plain-language reason when paused or something went wrong. */
    val message: String? = null,
)

/** Live progress shared between the background worker and the screen. */
object BackupBus {
    private val _progress = MutableStateFlow(BackupProgress())
    val progress: StateFlow<BackupProgress> = _progress.asStateFlow()
    fun update(p: BackupProgress) { _progress.value = p }
}
