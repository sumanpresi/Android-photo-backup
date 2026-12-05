package com.sumanpresi.photobackup.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Everything that touches the external drive. Android lets apps write to USB drives and SD
 * cards only through the Storage Access Framework (SAF): the user grants the app one folder
 * (here: the whole drive) once, and the app remembers that grant, also after the drive is
 * unplugged and plugged back in.
 */
class DriveRepository(private val context: Context) {

    private val resolver get() = context.contentResolver
    private val storageManager = context.getSystemService(StorageManager::class.java)

    /** All removable drives that are currently mounted (USB OTG sticks/SSDs, SD cards). */
    fun removableDrives(): List<DriveVolume> =
        storageManager.storageVolumes
            .filter { it.isRemovable && it.state == Environment.MEDIA_MOUNTED }
            .map { v ->
                val tree = grantedTreeFor(v.uuid)
                val stat = v.directory?.let { runCatching { StatFs(it.path) }.getOrNull() }
                var free = stat?.availableBytes
                var total = stat?.totalBytes
                if (free == null && tree != null) free = availableBytesViaSaf(tree)
                if (total == 0L) total = null
                DriveVolume(v.uuid, v.getDescription(context), free, total, tree, v)
            }

    /** Intent that opens Android's folder chooser directly at the root of [drive]. */
    fun grantIntent(drive: DriveVolume): Intent = drive.volume.createOpenDocumentTreeIntent()

    fun persistGrant(treeUri: Uri) {
        resolver.takePersistableUriPermission(
            treeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
    }

    private fun grantedTreeFor(uuid: String?): Uri? {
        if (uuid == null) return null
        val candidates = resolver.persistedUriPermissions
            .filter { it.isReadPermission && it.isWritePermission }
            .map { it.uri }
            .filter { it.authority == EXTERNAL_AUTHORITY }
            .filter { runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrNull()?.startsWith("$uuid:") == true }
        // Prefer the grant for the drive's root, otherwise the shortest (highest) folder.
        return candidates.minByOrNull { DocumentsContract.getTreeDocumentId(it).length }
    }

    fun treeRootId(tree: Uri): String = DocumentsContract.getTreeDocumentId(tree)

    fun docUri(tree: Uri, docId: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, docId)

    /** True if the drive behind [tree] is plugged in and readable. */
    fun isReachable(tree: Uri): Boolean = runCatching {
        resolver.query(docUri(tree, treeRootId(tree)), arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)
            ?.use { it.moveToFirst() } ?: false
    }.getOrDefault(false)

    /** Lists a folder quickly (one query, no per-file round trips). Hidden files are skipped unless asked. */
    fun list(tree: Uri, docId: String, includeHidden: Boolean = false): List<DocEntry> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val out = ArrayList<DocEntry>()
        resolver.query(
            children,
            arrayOf(
                Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
                Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
            ),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                if (!includeHidden && name.startsWith(".")) continue
                out += DocEntry(
                    docId = id,
                    uri = docUri(tree, id),
                    name = name,
                    mime = c.getString(2) ?: "application/octet-stream",
                    size = if (c.isNull(3)) 0 else c.getLong(3),
                    modified = if (c.isNull(4)) 0 else c.getLong(4),
                )
            }
        } ?: throw FileNotFoundException("Cannot read folder on drive")
        return out.sortedWith(compareBy<DocEntry>({ !it.isDir }, { it.name.lowercase() }))
    }

    fun createDir(tree: Uri, parentId: String, name: String): String {
        val uri = DocumentsContract.createDocument(resolver, docUri(tree, parentId), Document.MIME_TYPE_DIR, name)
            ?: throw IOException("Could not create folder \"$name\" on the drive")
        return DocumentsContract.getDocumentId(uri)
    }

    fun createFile(tree: Uri, parentId: String, mime: String, name: String): Uri =
        DocumentsContract.createDocument(resolver, docUri(tree, parentId), mime, name)
            ?: throw IOException("Could not create file \"$name\" on the drive")

    fun rename(uri: Uri, newName: String): Uri =
        DocumentsContract.renameDocument(resolver, uri, newName) ?: uri

    fun delete(uri: Uri): Boolean = runCatching { DocumentsContract.deleteDocument(resolver, uri) }.getOrDefault(false)

    /** Name and size of one document, or null if it is gone. */
    fun stat(uri: Uri): Pair<String, Long>? = runCatching {
        resolver.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) (c.getString(0) ?: "") to (if (c.isNull(1)) -1L else c.getLong(1)) else null
        }
    }.getOrNull()

    /**
     * Finds (and optionally creates) a chain of folders such as "DCIM/Camera" below [baseId].
     * Folder names are matched without case because USB drives (FAT/exFAT) ignore case.
     * [cache] maps the joined path to the folder's id so each folder is looked up once.
     */
    fun resolvePath(
        tree: Uri,
        baseId: String,
        relPath: String,
        create: Boolean,
        cache: MutableMap<String, String> = HashMap(),
    ): String? {
        var current = baseId
        var soFar = ""
        for (segment in relPath.split('/').filter { it.isNotBlank() }) {
            soFar = if (soFar.isEmpty()) segment.lowercase() else "$soFar/${segment.lowercase()}"
            val cached = cache[soFar]
            if (cached != null) { current = cached; continue }
            val existing = list(tree, current, includeHidden = true)
                .firstOrNull { it.isDir && it.name.equals(segment, ignoreCase = true) }
            current = existing?.docId ?: if (create) createDir(tree, current, segment) else return null
            cache[soFar] = current
        }
        return current
    }

    private fun availableBytesViaSaf(tree: Uri): Long? = runCatching {
        val rootsUri = DocumentsContract.buildRootsUri(EXTERNAL_AUTHORITY)
        val prefix = treeRootId(tree).substringBefore(':')
        resolver.query(rootsUri, arrayOf(DocumentsContract.Root.COLUMN_ROOT_ID, DocumentsContract.Root.COLUMN_AVAILABLE_BYTES), null, null, null)?.use { c ->
            var result: Long? = null
            while (c.moveToNext()) if (c.getString(0) == prefix && !c.isNull(1)) result = c.getLong(1)
            result
        }
    }.getOrNull()

    fun freeBytes(tree: Uri): Long? =
        removableDrives().firstOrNull { it.treeUri == tree }?.freeBytes ?: availableBytesViaSaf(tree)

    /** Path of [tree]'s folder for showing to people, e.g. "USB drive › Backups". */
    fun describeTree(tree: Uri): String {
        val docId = treeRootId(tree)
        val uuid = docId.substringBefore(':')
        val label = storageManager.storageVolumes.firstOrNull { it.uuid == uuid }?.getDescription(context) ?: "Drive"
        val path = docId.substringAfter(':', "")
        return if (path.isEmpty()) label else "$label › ${path.replace("/", " › ")}"
    }

    companion object {
        const val EXTERNAL_AUTHORITY = "com.android.externalstorage.documents"
    }
}
