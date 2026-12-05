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

    private fun indexFile(create: Boolean): Uri? {
        fileUri?.let { return it }
        val root = drive.treeRootId(tree)
        val dirId = drive.resolvePath(tree, root, DIR, create) ?: return null
        val existing = drive.list(tree, dirId, includeHidden = true).firstOrNull { it.name == FILE }
        val uri = existing?.uri ?: if (create) {
            val u = drive.createFile(tree, dirId, "application/octet-stream", FILE)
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
            lines.forEach { line ->
                if (line.isBlank()) return@forEach
                runCatching {
                    val j = JSONObject(line)
                    val r = Record(
                        key = j.getString("k"),
                        sha256 = j.getString("sha"),
                        size = j.getLong("size"),
                        source = j.optString("src"),
                        dest = j.getString("dst"),
                        time = j.optLong("t"),
                        device = j.optString("dev"),
                    )
                    out[r.key] = r
                } // a damaged line (e.g. cut off by unplugging) is skipped, the rest still counts
            }
        }
        return out
    }

    fun append(record: Record) {
        val line = JSONObject()
            .put("k", record.key)
            .put("sha", record.sha256)
            .put("size", record.size)
            .put("src", record.source)
            .put("dst", record.dest)
            .put("t", record.time)
            .put("dev", record.device)
            .toString() + "\n"
        val uri = indexFile(create = true) ?: throw IOException("Cannot create backup index on drive")
        val bytes = line.toByteArray(Charsets.UTF_8)
        try {
            context.contentResolver.openFileDescriptor(uri, "wa")?.use { pfd ->
                FileOutputStream(pfd.fileDescriptor).use { out ->
                    out.channel.position(out.channel.size()) // be explicit about appending
                    out.write(bytes)
                    out.flush()
                    out.fd.sync()
                }
            } ?: throw IOException("Cannot open backup index")
        } catch (e: IllegalArgumentException) {
            // Provider without append mode: read + rewrite the whole file.
            val old = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            context.contentResolver.openFileDescriptor(uri, "wt")?.use { pfd ->
                FileOutputStream(pfd.fileDescriptor).use { out ->
                    out.write(old); out.write(bytes); out.flush(); out.fd.sync()
                }
            }
        }
    }

    companion object {
        const val DIR = ".photo-backup"
        const val FILE = "index.jsonl"
        val deviceName: String get() = "${Build.MANUFACTURER} ${Build.MODEL}"
    }
}
