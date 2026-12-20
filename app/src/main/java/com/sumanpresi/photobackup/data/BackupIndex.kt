package com.sumanpresi.photobackup.data

import android.content.Context
import android.net.Uri
import android.os.Build
import org.json.JSONObject
import java.io.FileOutputStream
import java.io.IOException

/**
 * The backup record kept ON THE DRIVE, in the hidden folder ".photo-backup/index.jsonl".
 * One line per verified photo. Because it lives on the drive itself, the app recognises
 * earlier backups after the drive is ejected, plugged into another phone, or the app is
 * reinstalled. Lines are only ever appended (never rewritten), so a power cut or a pulled
 * cable can at worst lose the last half-written line, never the earlier records.
 */
class BackupIndex(
    private val context: Context,
    private val drive: DriveRepository,
    private val tree: Uri,
) {
    data class Record(
        val key: String,
        val sha256: String,
        val size: Long,
        /** Where the photo was on the phone, e.g. "DCIM/Camera/20261205_101010.jpg". */
        val source: String,
        /** Where it is on the drive, relative to the drive folder the app was given. */
        val dest: String,
        val time: Long,
        val device: String,
    )

    private var fileUri: Uri? = null

    private var dirId: String? = null

    private fun indexFile(create: Boolean): Uri? {
        fileUri?.let { return it }
        val root = drive.treeRootId(tree)
        val dir = drive.resolvePath(tree, root, DIR, create) ?: return null
        dirId = dir
        val files = drive.list(tree, dir, includeHidden = true)
        val existing = files.firstOrNull { it.name == FILE }
            ?: files.firstOrNull { it.name == NEW_FILE }?.let { recovered ->
                // A rewrite (see appendByRewrite) was cut off after the old index was deleted but
                // before the new one got its name. The new one is complete: it was synced before
                // the old one was deleted. Give it its proper name.
                val u = drive.rename(recovered.uri, FILE)
                recovered.copy(uri = u, name = FILE)
            }
        val uri = existing?.uri ?: if (create) {
            val u = drive.createFile(tree, dir, "application/octet-stream", FILE)
            // Some providers may tweak the name; make sure it is exactly ours.
            if (drive.stat(u)?.first != FILE) drive.rename(u, FILE) else u
        } else null
        fileUri = uri
        return uri
    }

    /** All records, newest record winning for each photo key. Empty if there was never a backup. */
    fun load(): Map<String, Record> {
        val uri = runCatching { indexFile(create = false) }.getOrNull() ?: return emptyMap()
        val out = LinkedHashMap<String, Record>()
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.useLines { lines ->
            lines.forEach { line -> parseLine(line)?.let { out[it.key] = it } }
        }
        return out
    }

    fun append(record: Record) {
        val line = formatLine(record)
        val uri = indexFile(create = true) ?: throw IOException("Cannot create backup index on drive")
        // Leading newline: if an earlier write was cut off mid-line, this record still starts on
        // a fresh line, so only the damaged line is lost (blank lines are ignored when reading).
        val bytes = ("\n" + line).toByteArray(Charsets.UTF_8)
        try {
            context.contentResolver.openFileDescriptor(uri, "wa")?.use { pfd ->
                FileOutputStream(pfd.fileDescriptor).use { out ->
                    out.channel.position(out.channel.size()) // be explicit about appending
                    out.write(bytes)
                    out.flush()
                    out.fd.sync()
                }
            } ?: throw IOException("Cannot open backup index")
        } catch (e: Exception) {
            if (!isAppendUnsupported(e)) throw e
            appendByRewrite(uri, bytes)
        }
    }

    /**
     * For drives whose provider has no append mode. The old index is never truncated in place
     * (a pulled cable at that moment would lose every record). Instead:
     *  1. write old records + the new one to "index.jsonl.new" and sync it,
     *  2. check its size,
     *  3. delete the old index and give the new file the real name.
     * A cut at step 1 or 2 leaves the old index untouched (the half-written ".new" is deleted next
     * time). A cut between deleting and renaming leaves a complete ".new", which [indexFile]
     * renames on the next run.
     */
    private fun appendByRewrite(uri: Uri, bytes: ByteArray) {
        val resolver = context.contentResolver
        val dir = dirId ?: throw IOException("Cannot find backup index folder on drive")
        val old = resolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("Cannot read backup index")
        drive.list(tree, dir, includeHidden = true).filter { it.name == NEW_FILE }.forEach { drive.delete(it.uri) }
        val tmp = drive.createFile(tree, dir, "application/octet-stream", NEW_FILE)
        try {
            resolver.openFileDescriptor(tmp, "w")?.use { pfd ->
                FileOutputStream(pfd.fileDescriptor).use { out ->
                    out.write(old); out.write(bytes); out.flush(); out.fd.sync()
                }
            } ?: throw IOException("Cannot write backup index")
            val written = drive.stat(tmp)?.second ?: -1L
            if (written >= 0 && written != (old.size + bytes.size).toLong()) {
                throw IOException("Backup index copy is incomplete ($written bytes)")
            }
        } catch (e: Exception) {
            drive.delete(tmp)
            throw e
        }
        if (!drive.delete(uri)) {
            drive.delete(tmp)
            throw IOException("Cannot replace backup index on drive")
        }
        fileUri = drive.rename(tmp, FILE)
    }

    companion object {
        /** One record as one line of JSON (ends with a newline). */
        fun formatLine(record: Record): String = JSONObject()
            .put("k", record.key)
            .put("sha", record.sha256)
            .put("size", record.size)
            .put("src", record.source)
            .put("dst", record.dest)
            .put("t", record.time)
            .put("dev", record.device)
            .toString() + "\n"

        /**
         * Reads one line. A damaged line (e.g. cut off when the drive was unplugged while it was
         * being written) gives null and is skipped; all other lines still count.
         */
        fun parseLine(line: String): Record? {
            if (line.isBlank()) return null
            return runCatching {
                val j = JSONObject(line)
                Record(
                    key = j.getString("k"),
                    sha256 = j.getString("sha"),
                    size = j.getLong("size"),
                    source = j.optString("src"),
                    dest = j.getString("dst"),
                    time = j.optLong("t"),
                    device = j.optString("dev"),
                )
            }.getOrNull()
        }

        const val DIR = ".photo-backup"
        const val FILE = "index.jsonl"
        /** The full copy written by a rewrite before it replaces [FILE]. */
        const val NEW_FILE = "index.jsonl.new"

        /**
         * True when opening the index in append mode failed because the drive's provider does not
         * support append ("wa"), as opposed to a real error such as an unplugged drive.
         * Providers report this in different ways.
         */
        fun isAppendUnsupported(e: Throwable): Boolean = when (e) {
            is IllegalArgumentException, is UnsupportedOperationException -> true
            is java.io.FileNotFoundException -> e.message.orEmpty().let { m ->
                m.contains("mode", ignoreCase = true) || m.contains("unsupported", ignoreCase = true)
            }
            else -> false
        }
        val deviceName: String get() = "${Build.MANUFACTURER} ${Build.MODEL}"
    }
}
