package com.sumanpresi.photobackup.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Maintains `.photo-backup-manifest.json` on the external USB-C storage so that even after
 * ejecting and remounting the drive, photo-backup recognizes already-backed-up photos via SHA-256.
 */
object BackupManifest {
    const val MANIFEST_FILENAME = ".photo-backup-manifest.json"

    fun computeSha256(context: Context, uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(64 * 1024)
            var read = input.read(buf)
            while (read > 0) {
                digest.update(buf, 0, read)
                read = input.read(buf)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun loadManifestHashes(context: Context, rootDir: DocumentFile): MutableSet<String> {
        val hashes = mutableSetOf<String>()
        val manifestFile = rootDir.findFile(MANIFEST_FILENAME) ?: return hashes
        runCatching {
            context.contentResolver.openInputStream(manifestFile.uri)?.bufferedReader()?.use { reader ->
                val json = JSONObject(reader.readText())
                val keys = json.keys()
                while (keys.hasNext()) {
                    hashes.add(keys.next())
                }
            }
        }
        return hashes
    }

    fun recordVerifiedHash(
        context: Context,
        rootDir: DocumentFile,
        sha256: String,
        relativeDestPath: String,
        fileName: String
    ) {
        val existingFile = rootDir.findFile(MANIFEST_FILENAME)
        val json = if (existingFile != null) {
            runCatching {
                context.contentResolver.openInputStream(existingFile.uri)?.bufferedReader()?.use {
                    JSONObject(it.readText())
                }
            }.getOrNull() ?: JSONObject()
        } else {
            JSONObject()
        }

        val entry = JSONObject().apply {
            put("fileName", fileName)
            put("destPath", relativeDestPath)
            put("verifiedAt", System.currentTimeMillis())
        }
        json.put(sha256, entry)

        val target = existingFile ?: rootDir.createFile("application/json", MANIFEST_FILENAME) ?: return
        context.contentResolver.openOutputStream(target.uri, "wt")?.use { out ->
            out.write(json.toString(2).toByteArray(Charsets.UTF_8))
            out.flush()
        }
    }
}
