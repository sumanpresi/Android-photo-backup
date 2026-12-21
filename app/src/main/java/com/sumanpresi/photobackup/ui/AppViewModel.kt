package com.sumanpresi.photobackup.ui

import android.app.Application
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.sumanpresi.photobackup.backup.BackupBus
import com.sumanpresi.photobackup.backup.BackupJob
import com.sumanpresi.photobackup.backup.BackupJobStore
import com.sumanpresi.photobackup.backup.BackupState
import com.sumanpresi.photobackup.backup.BackupWorker
import com.sumanpresi.photobackup.backup.ItemStatus
import com.sumanpresi.photobackup.backup.JobItem
import com.sumanpresi.photobackup.data.Album
import com.sumanpresi.photobackup.data.BackupIndex
import com.sumanpresi.photobackup.data.DocEntry
import com.sumanpresi.photobackup.data.DriveRepository
import com.sumanpresi.photobackup.data.DriveVolume
import com.sumanpresi.photobackup.data.GalleryRepository
import com.sumanpresi.photobackup.data.LocalPhoto
import com.sumanpresi.photobackup.data.PhotoEditor
import com.sumanpresi.photobackup.data.PreDeleteCheck
import com.sumanpresi.photobackup.data.StallGuard
import com.sumanpresi.photobackup.data.Verification
import com.sumanpresi.photobackup.data.eject.AdbEject
import com.sumanpresi.photobackup.data.eject.DriveEject
import com.sumanpresi.photobackup.data.eject.PairingNotification
import com.sumanpresi.photobackup.data.eject.ShizukuEject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

sealed interface Screen {
    data object Home : Screen
    data class ChooseDrive(val forBackup: Boolean) : Screen
    data class Browse(val forBackup: Boolean) : Screen
    data object Progress : Screen
    data class Viewer(val startIndex: Int) : Screen
    /** Full-screen viewer for photos on the phone (the gallery list in [AppViewModel.viewerList]). */
    data class PhotoViewer(val startIndex: Int) : Screen
    data class Editor(val entry: DocEntry) : Screen
}

sealed interface Dialog {
    data object SelectionChoice : Dialog
    data object ConfirmBackup : Dialog
    data class PreviousBackupFound(val photos: Int, val lastTime: Long, val lastDevice: String) : Dialog
    data class AlreadyBackedUp(val already: Int, val newCount: Int, val newBytes: Long, val lastTime: Long) : Dialog
    data class NotEnoughSpace(val need: Long, val free: Long) : Dialog
    data class DeleteAfterBackup(val ids: List<Long>, val tree: Uri) : Dialog
    /** Result of the re-check on the drive, shown before Android's delete dialog. */
    data class RecheckDone(val verified: List<Long>, val kept: Int, val driveLabel: String, val permanently: Boolean) : Dialog
    /** Eject [drive]. [ready]: the app can unmount it itself (one-tap Eject or Shizuku). */
    data class Eject(val drive: DriveVolume, val ready: Boolean) : Dialog
    /** The app could not eject [drive] by itself; the user ejects it in Android's settings. */
    data class EjectManually(val drive: DriveVolume, val tip: String?, val offerSetup: Boolean, val offerShizuku: Boolean) : Dialog
    /** One-time setup of one-tap Eject (pairing with Wireless debugging). */
    data object EjectSetup : Dialog
    data class Format(val drive: DriveVolume) : Dialog
    data object NewFolder : Dialog
    data class Message(val title: String, val text: String) : Dialog
}

data class Crumb(val docId: String, val name: String)

enum class Tab { Gallery, Storage, Integrity }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    val gallery = GalleryRepository(app)
    val drive = DriveRepository(app)
    private val jobs = BackupJobStore(app)
    val usbFormat = com.sumanpresi.photobackup.data.format.UsbFormatController(app, viewModelScope)

    // ---- phone photos ----
    var hasPermission by mutableStateOf(false); private set
    var partialAccess by mutableStateOf(false); private set
    var scanning by mutableStateOf(false); private set
    var photos by mutableStateOf<List<LocalPhoto>>(emptyList()); private set
    var albums by mutableStateOf<List<Album>>(emptyList()); private set
    var selected by mutableStateOf<Set<Long>>(emptySet())
    private var askedSelectionOnce = false

    // ---- navigation ----
    val stack = mutableStateListOf<Screen>(Screen.Home)
    val screen: Screen get() = stack.last()
    var dialog by mutableStateOf<Dialog?>(null)
    var busyText by mutableStateOf<String?>(null); private set
    var tab by mutableStateOf(Tab.Gallery)
    /** Album folder shown in the gallery grid; null = all photos. */
    var albumFilter by mutableStateOf<String?>(null)

    // ---- drives / browser ----
    var drives by mutableStateOf<List<DriveVolume>>(emptyList()); private set
    /** Photos recorded in each drive's backup index, by drive uuid. */
    var backedUpOnDrive by mutableStateOf<Map<String, Int>>(emptyMap()); private set
    /** Backup keys recorded on the connected drives, to mark photos that are already on a drive. */
    var backedUpKeys by mutableStateOf<Set<String>>(emptySet()); private set
    /** Gallery view: dense square thumbnails (true) or cards with file details (false). */
    var denseGrid by mutableStateOf(true)

    // ---- gallery modes, favourites, viewers ----
    /** Normal mode: tapping a photo opens it. Selection mode: tapping ticks it for backup. */
    var selectionMode by mutableStateOf(false)
    /** Show only favourite photos in the grid. */
    var showFavorites by mutableStateOf(false)
    private val prefs = app.getSharedPreferences("gallery", android.content.Context.MODE_PRIVATE)
    /** Favourite photos (by backup key), kept by this app; Samsung Gallery's own favourites are not changed. */
    var favorites by mutableStateOf<Set<String>>(prefs.getStringSet("favorites", emptySet())!!.toSet()); private set
    var viewerList by mutableStateOf<List<LocalPhoto>>(emptyList()); private set
    var popupList by mutableStateOf<List<LocalPhoto>>(emptyList()); private set
    var popupIndex by mutableStateOf(-1)
    private var singleDelete: Long? = null
    /**
     * The verified photos still waiting for Android's delete dialog. A very large selection is
     * split into batches (see [GalleryRepository.DELETE_BATCH_SIZE]) so the request stays under
     * Android's size limit; each batch gets its own confirmation.
     */
    private val deleteBatches = ArrayDeque<List<LocalPhoto>>()
    private var deleteBatchCount = 0
    private var deletePermanently = false
    /** Photos in batches the user already confirmed, and the size of the batch now on screen. */
    private var confirmedCount = 0
    private var shownBatchSize = 0
    /** Drive whose folders are shown inside the External Storage tab (inner screen). */
    var openDriveUuid by mutableStateOf<String?>(null); private set
    var tree by mutableStateOf<Uri?>(null); private set
    var crumbs by mutableStateOf<List<Crumb>>(emptyList()); private set
    var entries by mutableStateOf<List<DocEntry>>(emptyList()); private set
    var loadingFolder by mutableStateOf(false); private set
    val images: List<DocEntry> get() = entries.filter { it.isImage }

    // ---- backup ----
    val progress = BackupBus.progress
    var unfinished by mutableStateOf<Pair<Int, Int>?>(null); private set
    var workRunning by mutableStateOf(false); private set
    private var offeredDeleteForJob = false

    /** One-shot requests the Activity must launch (system dialogs). */
    var launchGrant by mutableStateOf<Intent?>(null)
    var launchDelete by mutableStateOf<IntentSender?>(null)

    private val volumeCallback = object : StorageManager.StorageVolumeCallback() {
        override fun onStateChanged(volume: android.os.storage.StorageVolume) { refreshDrives() }
    }

    init {
        com.sumanpresi.photobackup.data.ActivityLog.init(app)
        ctx.getSystemService(StorageManager::class.java)
            .registerStorageVolumeCallback(Executors.newSingleThreadExecutor(), volumeCallback)
        refreshDrives()
        refreshJobState()
        viewModelScope.launch {
            progress.collectLatest { p ->
                if (p.state == BackupState.RUNNING) workRunning = true
                if (p.state == BackupState.FINISHED && !offeredDeleteForJob) {
                    offeredDeleteForJob = true
                    workRunning = false
                    unfinished = null
                    offerDeleteFromJob()
                }
                if (p.state == BackupState.PAUSED || p.state == BackupState.CANCELLED) {
                    workRunning = false
                    refreshJobState()
                }
            }
        }
    }

    override fun onCleared() {
        ctx.getSystemService(StorageManager::class.java).unregisterStorageVolumeCallback(volumeCallback)
    }

    // ================= navigation =================
    fun push(s: Screen) { stack.add(s) }
    fun back(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }
    fun goHome() { while (stack.size > 1) stack.removeAt(stack.lastIndex) }

    // ================= phone photos =================
    fun onPermissions(full: Boolean, partial: Boolean) {
        val before = hasPermission to partialAccess
        hasPermission = full || partial
        partialAccess = partial && !full
        if (hasPermission && (before != (hasPermission to partialAccess) || photos.isEmpty()) && !scanning) rescan()
    }

    fun rescan() {
        viewModelScope.launch {
            scanning = true
            val list = runCatching { gallery.scan() }.getOrDefault(emptyList())
            photos = list
            albums = gallery.albums(list)
            selected = selected.filter { id -> list.any { it.id == id } }.toSet()
            scanning = false
            log(com.sumanpresi.photobackup.data.ActivityLog.Level.INFO, "Gallery scan: ${list.size} photos in ${albums.size} albums")
            if (!askedSelectionOnce && list.isNotEmpty() && stack.size == 1 && !workRunning && unfinished == null) {
                askedSelectionOnce = true
                dialog = Dialog.SelectionChoice
            }
        }
    }

    fun startBackupFlow() { dialog = Dialog.SelectionChoice }

    fun chooseAll() { selected = photos.map { it.id }.toSet(); dialog = Dialog.ConfirmBackup }
    fun choosePhotos() { dialog = null; goHome(); tab = Tab.Gallery; albumFilter = null }
    fun chooseAlbums() { dialog = null; goHome(); tab = Tab.Gallery; albumsFirst = true }
    /** On the cover screen, show the album list at the top so albums can be ticked. */
    var albumsFirst by mutableStateOf(false)

    fun log(level: com.sumanpresi.photobackup.data.ActivityLog.Level, text: String) =
        com.sumanpresi.photobackup.data.ActivityLog.add(ctx, level, text)

    fun toggle(id: Long) { selected = if (id in selected) selected - id else selected + id }
    fun setAlbumSelected(album: Album, on: Boolean) {
        val ids = album.photos.map { it.id }
        selected = if (on) selected + ids else selected - ids.toSet()
    }
    /** Photos not yet recorded on any connected drive (all photos when no drive has been used). */
    fun notBackedUp(): List<LocalPhoto> = photos.filter { it.key !in backedUpKeys }

    /** The home screen's main button: select everything that still needs a backup and continue. */
    fun backUpNew() {
        val todo = notBackedUp()
        if (todo.isEmpty()) { dialog = Dialog.Message("All backed up", "Every photo on this phone is already on a connected drive."); return }
        selected = todo.map { it.id }.toSet()
        dialog = Dialog.ConfirmBackup
    }

    fun toggleFavorite(p: LocalPhoto) {
        favorites = if (p.key in favorites) favorites - p.key else favorites + p.key
        prefs.edit().putStringSet("favorites", favorites).apply()
    }

    fun openPhoto(list: List<LocalPhoto>, index: Int) {
        viewerList = list
        push(Screen.PhotoViewer(index))
    }

    fun openPopup(list: List<LocalPhoto>, index: Int) { popupList = list; popupIndex = index }
    fun closePopup() { popupIndex = -1 }

    /** Long-press or "Select": switch the grid to ticking photos for backup. */
    fun startSelecting(first: LocalPhoto? = null) {
        selectionMode = true
        if (first != null) selected = selected + first.id
    }
    fun doneSelecting() { selectionMode = false }

    /** Move one photo to the phone's Trash (Android asks to confirm; restorable for 30 days). */
    fun trashOne(p: LocalPhoto) {
        singleDelete = p.id
        launchDelete = gallery.deleteOrTrashRequest(listOf(p), permanently = false).intentSender
    }

    /** Edit in Samsung Gallery's editor if present, otherwise let the user choose an editor. */
    fun editIntents(p: LocalPhoto): List<Intent> {
        val base = Intent(Intent.ACTION_EDIT).setDataAndType(p.uri, p.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        return listOf(Intent(base).setPackage("com.sec.android.gallery3d"), Intent.createChooser(base, "Edit with"))
    }

    fun setSelected(ids: Collection<Long>, on: Boolean) {
        selected = if (on) selected + ids else selected - ids.toSet()
    }

    fun selectedPhotos(): List<LocalPhoto> = photos.filter { it.id in selected }

    fun confirmBackup() { if (selected.isNotEmpty()) dialog = Dialog.ConfirmBackup }
    fun goChooseDrive() { dialog = null; refreshDrives(); push(Screen.ChooseDrive(forBackup = true)) }

    // ================= drives =================
    fun refreshDrives() {
        viewModelScope.launch(Dispatchers.IO) {
            val list = runCatching { drive.removableDrives() }.getOrDefault(emptyList())
            val keys = HashSet<String>()
            val counts = list.mapNotNull { d ->
                val t = d.treeUri ?: return@mapNotNull null
                val idx = runCatching {
                    StallGuard.run("reading the backup record", idleMs = 20_000) { if (drive.isReachable(t)) BackupIndex(ctx, drive, t).load() else null }
                }.getOrNull()
                idx?.let { keys.addAll(it.keys) }
                if (d.uuid != null && idx != null) d.uuid to idx.size else null
            }.toMap()
            withContext(Dispatchers.Main) {
                if (list.map { it.uuid } != drives.map { it.uuid }) {
                    val added = list.filter { n -> drives.none { it.uuid == n.uuid } }
                    val removed = drives.filter { o -> list.none { it.uuid == o.uuid } }
                    added.forEach { log(com.sumanpresi.photobackup.data.ActivityLog.Level.INFO, "Drive connected: ${it.label}") }
                    removed.forEach { log(com.sumanpresi.photobackup.data.ActivityLog.Level.INFO, "Drive removed: ${it.label}") }
                }
                drives = list
                backedUpOnDrive = counts
                backedUpKeys = keys
                if (openDriveUuid != null && list.none { it.uuid == openDriveUuid }) { openDriveUuid = null; entries = emptyList() }
            }
        }
    }

    private var grantForBackup = true
    private var grantInline = false
    fun openDrive(d: DriveVolume, forBackup: Boolean, inline: Boolean = false) {
        val t = d.treeUri
        if (t != null && drive.isReachable(t)) openTree(t, forBackup, inline)
        else { grantForBackup = forBackup; grantInline = inline; launchGrant = drive.grantIntent(d) }
    }

    fun onGrantResult(uri: Uri?) {
        launchGrant = null
        if (uri == null) return
        runCatching { drive.persistGrant(uri) }
        refreshDrives()
        log(com.sumanpresi.photobackup.data.ActivityLog.Level.OK, "Access allowed: ${drive.describeTree(uri)}")
        openTree(uri, grantForBackup, grantInline)
    }

    private fun openTree(t: Uri, forBackup: Boolean, inline: Boolean = false) {
        tree = t
        crumbs = listOf(Crumb(drive.treeRootId(t), drive.describeTree(t)))
        loadFolder()
        openDriveUuid = drive.treeRootId(t).substringBefore(':')
        if (!inline) push(Screen.Browse(forBackup))
        if (forBackup) viewModelScope.launch(Dispatchers.IO) {
            val idx = runCatching { StallGuard.run("reading the backup record") { BackupIndex(ctx, drive, t).load() } }.getOrDefault(emptyMap())
            if (idx.isNotEmpty()) {
                val last = idx.values.maxBy { it.time }
                withContext(Dispatchers.Main) { dialog = Dialog.PreviousBackupFound(idx.size, last.time, last.device) }
            }
        }
    }

    fun loadFolder() {
        val t = tree ?: return
        val id = crumbs.lastOrNull()?.docId ?: return
        viewModelScope.launch {
            loadingFolder = true
            val result = runCatching { StallGuard.run("opening the folder") { drive.list(t, id) } }
            entries = result.getOrDefault(emptyList())
            loadingFolder = false
            if (result.isFailure) dialog = Dialog.Message(
                "Drive not readable",
                "The drive seems to be disconnected. Plug it in again, then go back and choose it.",
            )
        }
    }

    fun enter(entry: DocEntry) {
        if (!entry.isDir) return
        crumbs = crumbs + Crumb(entry.docId, entry.name)
        loadFolder()
    }

    fun upTo(index: Int) {
        if (index < crumbs.lastIndex) { crumbs = crumbs.take(index + 1); loadFolder() }
    }

    /** Returns true if it went up a folder (so the back button stays inside the browser). */
    fun browserBack(): Boolean {
        if (crumbs.size > 1) { upTo(crumbs.lastIndex - 1); return true }
        return false
    }

    fun newFolder(name: String) {
        val t = tree ?: return
        val parent = crumbs.last().docId
        dialog = null
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { drive.createDir(t, parent, name.trim()) } }
            r.onSuccess { id -> crumbs = crumbs + Crumb(id, name.trim()); loadFolder() }
                .onFailure { dialog = Dialog.Message("Could not create folder", it.message ?: "") }
        }
    }

    // ================= backup =================
    /** Called by the OK button in the folder chooser. */
    fun backupHere() {
        val t = tree ?: return
        val chosen = selectedPhotos()
        if (chosen.isEmpty()) { dialog = Dialog.Message("No photos selected", "Go back and choose photos first."); return }
        viewModelScope.launch {
            busyText = "Checking the drive for earlier backups…"
            val check = runCatching { StallGuard.run("checking the drive for earlier backups") { act -> checkAlreadyOnDrive(t, chosen, act) } }
            busyText = null
            val (alreadyIds, lastTime) = check.getOrElse {
                dialog = Dialog.Message("Drive not readable", it.message ?: "Plug the drive in again and retry.")
                return@launch
            }
            val newOnes = chosen.filter { it.id !in alreadyIds }
            val newBytes = newOnes.sumOf { it.size }
            val free = runCatching { StallGuard.run("reading the free space", idleMs = 20_000) { drive.freeBytes(t) } }.getOrNull()
            when {
                alreadyIds.isNotEmpty() ->
                    dialog = Dialog.AlreadyBackedUp(alreadyIds.size, newOnes.size, newBytes, lastTime)
                free != null && free < newBytes + SAFETY_MARGIN ->
                    dialog = Dialog.NotEnoughSpace(newBytes, free)
                else -> startJob(chosen)
            }
        }
    }

    fun continueAfterAlreadyBackedUp() {
        val t = tree ?: return
        val chosen = selectedPhotos()
        val d = dialog as? Dialog.AlreadyBackedUp
        dialog = null
        viewModelScope.launch {
            val free = runCatching { StallGuard.run("reading the free space", idleMs = 20_000) { drive.freeBytes(t) } }.getOrNull()
            if (d != null && free != null && free < d.newBytes + SAFETY_MARGIN) dialog = Dialog.NotEnoughSpace(d.newBytes, free)
            else startJob(chosen)
        }
    }

    /**
     * Quick look (names and sizes only) for the popup. It decides nothing: the backup itself
     * re-checks fingerprints before skipping any photo.
     */
    private fun checkAlreadyOnDrive(t: Uri, chosen: List<LocalPhoto>, act: StallGuard.Activity): Pair<Set<Long>, Long> {
        val index = BackupIndex(ctx, drive, t).load()
        if (index.isEmpty()) return emptySet<Long>() to 0L
        val rootId = drive.treeRootId(t)
        val dirCache = HashMap<String, String>()
        val listings = HashMap<String, Map<String, DocEntry>>()
        val out = HashSet<Long>()
        var last = 0L
        for (p in chosen) {
            act.tick()
            val rec = index[p.key] ?: continue
            val dir = rec.dest.substringBeforeLast('/', "")
            val folder = drive.resolvePath(t, rootId, dir, false, dirCache) ?: continue
            val files = listings.getOrPut(folder) { drive.list(t, folder, includeHidden = true).associateBy { it.name.lowercase() } }
            val f = files[rec.dest.substringAfterLast('/').lowercase()]
            if (f != null && f.size == rec.size) { out += p.id; last = maxOf(last, rec.time) }
        }
        return out to last
    }

    private fun startJob(chosen: List<LocalPhoto>) {
        val t = tree ?: return
        val destPath = crumbs.drop(1).joinToString("/") { it.name }
        val label = crumbs.joinToString(" › ") { it.name }
        val job = BackupJob(
            tree = t,
            destDocId = crumbs.last().docId,
            destPath = destPath,
            destLabel = label,
            createdAt = System.currentTimeMillis(),
            items = chosen.map { JobItem(it.id, it.size, it.mime, it.relativePath, it.name) },
        )
        viewModelScope.launch {
            withContext(Dispatchers.IO) { jobs.save(job) }
            offeredDeleteForJob = false
            workRunning = true
            BackupBus.update(com.sumanpresi.photobackup.backup.BackupProgress(BackupState.RUNNING, total = job.items.size, destLabel = label))
            BackupWorker.start(ctx)
            log(com.sumanpresi.photobackup.data.ActivityLog.Level.INFO, "Backup started: ${job.items.size} photos → $label")
            goHome()
            push(Screen.Progress)
        }
    }

    fun resume() {
        offeredDeleteForJob = false
        workRunning = true
        BackupWorker.start(ctx)
        if (screen != Screen.Progress) push(Screen.Progress)
    }

    fun stopBackup() { BackupWorker.stop(ctx) }

    /** The photos that could not be copied in the current backup, with reasons (for the progress screen). */
    var failures by mutableStateOf<List<com.sumanpresi.photobackup.backup.Failure>>(emptyList())
        private set

    fun loadFailures() {
        viewModelScope.launch { failures = withContext(Dispatchers.IO) { jobs.failures() } }
    }

    /** Tries again only the photos that failed; the ones already copied are not copied again. */
    fun retryFailed() {
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { jobs.reopenForRetry() }
            if (n == 0) { failures = emptyList(); return@launch }
            log(com.sumanpresi.photobackup.data.ActivityLog.Level.INFO, "Trying again: $n photo${if (n == 1) "" else "s"} that could not be copied")
            failures = emptyList()
            resume()
        }
    }

    fun discardUnfinished() { jobs.clear(); unfinished = null; BackupBus.update(com.sumanpresi.photobackup.backup.BackupProgress()) }

    fun refreshJobState() {
        viewModelScope.launch(Dispatchers.IO) {
            val running = runCatching {
                WorkManager.getInstance(ctx).getWorkInfosForUniqueWork(BackupWorker.UNIQUE_NAME).get()
                    .any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
            }.getOrDefault(false)
            val pending = if (jobs.hasUnfinished()) {
                val job = jobs.load()
                val done = jobs.done().values.count { it.status != ItemStatus.FAILED }
                job?.let { done to it.items.size }
            } else null
            withContext(Dispatchers.Main) {
                workRunning = running
                unfinished = if (running) null else pending
            }
        }
    }

    // ================= delete from phone =================
    private fun offerDeleteFromJob() {
        viewModelScope.launch {
            val (ids, jobTree) = withContext(Dispatchers.IO) {
                jobs.done().values.filter { it.status == ItemStatus.COPIED || it.status == ItemStatus.ALREADY_ON_DRIVE }.map { it.id } to
                    jobs.load()?.tree
            }
            if (ids.isNotEmpty() && jobTree != null) dialog = Dialog.DeleteAfterBackup(ids, jobTree)
        }
    }

    fun reofferDelete() = offerDeleteFromJob()


    /**
     * Last safety check before deleting: every photo must still be on the drive with the right
     * size. Only those are offered to Android's delete dialog, where you confirm once more.
     */
    fun deleteFromPhone(ids: List<Long>, driveTree: Uri, permanently: Boolean) {
        dialog = null
        viewModelScope.launch {
            // STEP 1 of 2: re-check every photo on the drive, right now, before anything is deleted.
            val label = runCatching { drive.describeTree(driveTree) }.getOrDefault("the drive")
            busyText = "Re-checking the drive before deleting…"
            val safe = runCatching { recheckOnDrive(ids, driveTree) }
            busyText = null
            val ok = safe.getOrElse {
                log(com.sumanpresi.photobackup.data.ActivityLog.Level.WARN, "Re-check before deleting failed (${it.message}). Nothing was deleted.")
                dialog = Dialog.Message("Not deleted", "The drive could not be re-checked (${it.message}). Nothing was deleted from your phone.")
                return@launch
            }
            log(
                com.sumanpresi.photobackup.data.ActivityLog.Level.INFO,
                "Re-checked ${ids.distinct().size} photos on $label before deleting: ${ok.size} verified, ${ids.distinct().size - ok.size} kept on the phone",
            )
            if (ok.isEmpty()) {
                dialog = Dialog.Message("Not deleted", "No copy could be confirmed on $label just now, so nothing was deleted. Is the drive plugged in?")
                return@launch
            }
            // STEP 2 of 2 happens only after the user has seen the result: see deleteVerified().
            dialog = Dialog.RecheckDone(ok, ids.distinct().size - ok.size, label, permanently)
        }
    }

    /** True while the delete dialogs come from "Delete selected" (photos go to the phone's Trash). */
    private var plainTrash = false

    /**
     * Bulk delete from the selection bar: moves the selected photos to the phone's Trash, where
     * Samsung Gallery keeps them for 30 days. Android shows its own confirmation for each batch.
     */
    fun trashSelected() {
        val batch = selectedPhotos()
        if (batch.isEmpty()) return
        plainTrash = true
        deleteBatches.clear()
        deleteBatches.addAll(GalleryRepository.deleteBatches(batch))
        deleteBatchCount = deleteBatches.size
        deletePermanently = false
        confirmedCount = 0
        shownBatchSize = 0
        log(com.sumanpresi.photobackup.data.ActivityLog.Level.INFO, "Asked to move ${batch.size} selected photos to the phone's Trash")
        launchNextDeleteBatch()
    }

    /** After the re-check: hands only the photos that passed it to Android's delete dialog. */
    fun deleteVerified(verified: List<Long>, permanently: Boolean) {
        dialog = null
        plainTrash = false
        val byId = photos.associateBy { it.id }
        deleteBatches.clear()
        deleteBatches.addAll(GalleryRepository.deleteBatches(verified.mapNotNull { byId[it] }))
        deleteBatchCount = deleteBatches.size
        deletePermanently = permanently
        confirmedCount = 0
        shownBatchSize = 0
        launchNextDeleteBatch()
    }

    /**
     * Shows Android's delete dialog for the next batch. Returns false when none is left, or when
     * Android could not prepare the request (then a message is shown and nothing more is deleted).
     */
    private fun launchNextDeleteBatch(): Boolean {
        val batch = deleteBatches.removeFirstOrNull() ?: return false
        val n = deleteBatchCount - deleteBatches.size
        if (deleteBatchCount > 1) {
            log(com.sumanpresi.photobackup.data.ActivityLog.Level.INFO, "Asking Android to remove batch $n of $deleteBatchCount (${batch.size} photos)")
        }
        launchDelete = runCatching { gallery.deleteOrTrashRequest(batch, deletePermanently).intentSender }.getOrElse {
            deleteBatches.clear()
            dialog = Dialog.Message("Not deleted", "Android could not prepare the delete request (${it.message}). Nothing more was deleted from your phone.")
            if (confirmedCount > 0) rescan()
            return false
        }
        shownBatchSize = batch.size
        return true
    }

    /**
     * THE RE-CHECK BEFORE DELETING. Runs immediately before photos are offered to Android's delete
     * dialog, every time, for every photo. A photo passes only if, right now:
     *  - the drive is connected and its backup record knows the photo,
     *  - the copy is still on the drive with the recorded size, and
     *  - the SHA-256 fingerprint of the copy on the drive AND of the photo on the phone both equal the
     *    fingerprint recorded when it was backed up (both files are read in full).
     * The rules are in [PreDeleteCheck] (tested in PreDeleteCheckTest). Every drive access goes
     * through [StallGuard], so a drive that stops answering ends the check with an error (and
     * nothing is deleted) instead of freezing the app. Returns the ids that passed.
     */
    private suspend fun recheckOnDrive(ids: List<Long>, t: Uri, showProgress: Boolean = true): List<Long> {
        val byId = photos.associateBy { it.id }
        val reachable = runCatching { StallGuard.run("checking the drive", idleMs = 20_000) { drive.isReachable(t) } }.getOrDefault(false)
        if (!reachable) throw IllegalStateException("the drive is not connected")
        val rootId = drive.treeRootId(t)
        val dirCache = HashMap<String, String>()
        val listings = HashMap<String, Map<String, DocEntry>>()
        val resolver = ctx.contentResolver
        val source = object : PreDeleteCheck.Source {
            override suspend fun records() = StallGuard.run("reading the backup record") { BackupIndex(ctx, drive, t).load() }
            override suspend fun driveCopy(dest: String): PreDeleteCheck.DriveCopy? = StallGuard.run("looking for the copy") {
                val folder = drive.resolvePath(t, rootId, dest.substringBeforeLast('/', ""), false, dirCache) ?: return@run null
                val files = listings.getOrPut(folder) { drive.list(t, folder, includeHidden = true).associateBy { it.name.lowercase() } }
                val f = files[dest.substringAfterLast('/').lowercase()] ?: return@run null
                PreDeleteCheck.DriveCopy(f.size) {
                    StallGuard.run("reading the copy") { act -> resolver.openInputStream(f.uri)?.use { Verification.sha256(it) { act.tick() } } }
                }
            }
            override suspend fun phoneSha256(id: Long): String? {
                val p = byId[id] ?: return null
                return StallGuard.run("reading the photo") { act ->
                    resolver.openInputStream(GalleryRepository.originalUri(ctx, id, p.mime))?.use { Verification.sha256(it) { act.tick() } }
                }
            }
        }
        val candidates = ids.mapNotNull { id -> byId[id]?.let { PreDeleteCheck.Candidate(id, it.key) } }
        return PreDeleteCheck.verified(candidates, source) { i, n ->
            if (showProgress) withContext(Dispatchers.Main) {
                busyText = "Re-checking the drive before deleting\nPhoto $i of $n: copy present, size and SHA-256 on drive and phone…"
            }
        }
    }

    /**
     * For deleting a single photo from the viewer: the name of a connected drive that holds a
     * verified copy of [p] right now (same re-check as above), or null if none does.
     */
    suspend fun verifiedCopyOn(p: LocalPhoto): String? {
        for (d in drives) {
            val t = d.treeUri ?: continue
            val passed = runCatching { recheckOnDrive(listOf(p.id), t, showProgress = false).isNotEmpty() }.getOrDefault(false)
            if (passed) return d.label
        }
        return null
    }

    fun onDeleteResult(ok: Boolean) {
        launchDelete = null
        val one = singleDelete
        if (one != null) {
            singleDelete = null
            if (ok) {
                log(com.sumanpresi.photobackup.data.ActivityLog.Level.INFO, "Moved 1 photo to the phone's Trash")
                viewerList = viewerList.filter { it.id != one }
                popupList = popupList.filter { it.id != one }
                selected = selected - one
                rescan()
            }
            return
        }
        if (ok) {
            confirmedCount += shownBatchSize
            shownBatchSize = 0
            if (deleteBatches.isNotEmpty()) {
                // Either the next batch is now waiting for confirmation, or it could not be
                // prepared and a message says so. Either way this round is not finished.
                launchNextDeleteBatch()
                return
            }
        } else {
            shownBatchSize = 0
            deleteBatches.clear()
        }
        val removed = confirmedCount
        if (plainTrash) {
            plainTrash = false
            log(
                com.sumanpresi.photobackup.data.ActivityLog.Level.INFO,
                if (removed > 0) "Moved $removed selected photos to the phone's Trash" else "Delete selected was cancelled",
            )
            if (removed > 0) {
                selected = emptySet()
                selectionMode = false
                rescan()
                dialog = Dialog.Message("Moved to Trash", "$removed photos were moved to the phone's Trash. You can restore them from Samsung Gallery's Trash for 30 days.")
            }
            return
        }
        log(
            if (ok) com.sumanpresi.photobackup.data.ActivityLog.Level.OK else com.sumanpresi.photobackup.data.ActivityLog.Level.INFO,
            when {
                ok -> "Verified photos removed from the phone ($removed)"
                removed > 0 -> "Removing photos was stopped after $removed; the rest stay on the phone"
                else -> "Removing photos from the phone was cancelled"
            },
        )
        if (!ok && removed > 0) {
            rescan()
            dialog = Dialog.Message("Partly done", "$removed backed-up photos were removed from your phone. The others were kept, and they are still safe on the drive.")
        }
        if (ok) {
            jobs.clear()
            selected = emptySet()
            rescan()
            dialog = Dialog.Message("Done", "The backed-up photos were removed from your phone. They stay safe on the drive.")
        }
    }

    // ================= eject =================
    /** Opens the eject dialog for [d], checking first (no prompt) whether the app can eject it itself. */
    fun askEject(d: DriveVolume) {
        dialog = Dialog.Eject(d, ready = DriveEject.isReady(ctx))
    }

    /** True once one-tap Eject (the app's own, without Shizuku) is set up. */
    fun oneTapEjectSetUp(): Boolean = AdbEject.isSetUp(ctx)

    /**
     * Ejects [d] by itself: stop using the drive, flush writes ("sync"), then unmount it ("sm
     * unmount") through the app's own one-tap Eject or Shizuku (see [DriveEject]) and wait until
     * Android reports it unmounted. Only then does it say it is safe to unplug. Otherwise the user
     * ejects it in Android's settings.
     */
    fun ejectNow(d: DriveVolume) {
        if (workRunning || progress.value.state == BackupState.RUNNING) { askEject(d); return }
        dialog = null
        releaseDrive(d.uuid)
        viewModelScope.launch {
            busyText = ejectingText(d.label)
            val reason = withContext(Dispatchers.IO) {
                ShizukuEject.flush()
                runCatching { DriveEject.unmount(ctx, d.uuid) }.getOrElse { "failed:" + it.javaClass.simpleName }
            }
            busyText = null
            if (reason == ShizukuEject.OK) {
                log(com.sumanpresi.photobackup.data.ActivityLog.Level.OK, "Ejected ${d.label}")
                dialog = Dialog.Message("Safe to unplug", "${d.label} is unmounted. You can unplug it now.")
            } else {
                log(com.sumanpresi.photobackup.data.ActivityLog.Level.WARN, "Could not eject ${d.label} by itself ($reason)")
                dialog = Dialog.EjectManually(d, DriveEject.tipFor(reason), DriveEject.offersSetup(reason), ShizukuEject.offersShizuku(reason))
            }
            refreshDrives()
        }
    }

    private fun ejectingText(label: String) =
        if (AdbEject.isSetUp(ctx)) "Ejecting $label…\nWireless debugging is switched on for a moment and off again."
        else "Ejecting $label…"

    /**
     * Ejects the drive that is about to be formatted, through Shizuku, then lets the format go on.
     * The format flow checks again that Android no longer has the drive mounted, and if it still
     * does, keeps asking the user to eject it in Android's settings.
     */
    fun ejectForFormat(request: com.sumanpresi.photobackup.data.format.UsbFormatController.Request) {
        // Android stops every app that still has files open on a drive it unmounts. During a backup
        // that would be this app, in the middle of a copy, so never eject while one runs.
        if (workRunning || progress.value.state == BackupState.RUNNING) {
            dialog = Dialog.Message("A backup is running", "The backup is writing to ${request.driveLabel}. Stop it or let it finish, then format.")
            return
        }
        releaseDrive(request.volumeUuid)
        viewModelScope.launch {
            busyText = ejectingText(request.driveLabel)
            val reason = withContext(Dispatchers.IO) {
                ShizukuEject.flush()
                runCatching { DriveEject.unmount(ctx, request.volumeUuid) }.getOrElse { "failed:" + it.javaClass.simpleName }
            }
            if (reason == ShizukuEject.OK) {
                // Android's own volume list can lag a moment behind "sm"; give it up to 5 s, so the
                // format flow below doesn't wrongly report the drive as still mounted.
                withContext(Dispatchers.IO) {
                    repeat(10) {
                        if (!isStillMounted(request.volumeUuid)) return@withContext
                        Thread.sleep(500)
                    }
                }
            }
            busyText = null
            if (reason == ShizukuEject.OK) log(com.sumanpresi.photobackup.data.ActivityLog.Level.OK, "Ejected ${request.driveLabel} before formatting")
            else log(com.sumanpresi.photobackup.data.ActivityLog.Level.WARN, "Could not eject ${request.driveLabel} by itself ($reason)")
            // Still mounted: the format flow says so and offers Android's storage settings.
            usbFormat.continueAfterEject(request)
            refreshDrives()
        }
    }

    /** True while Android still lists the volume [uuid] as mounted. */
    private fun isStillMounted(uuid: String?): Boolean {
        val sm = ctx.getSystemService(android.os.storage.StorageManager::class.java) ?: return false
        return sm.storageVolumes.any {
            it.isRemovable && it.state == android.os.Environment.MEDIA_MOUNTED && (uuid == null || it.uuid == uuid)
        }
    }

    /** Stops showing files from the drive [uuid] (so this app has nothing open there) before ejecting it. */
    private fun releaseDrive(uuid: String?) {
        if (uuid == null || openDriveUuid != uuid) return
        openDriveUuid = null
        tree = null
        entries = emptyList()
        if (stack.any { it is Screen.Browse || it is Screen.Viewer || it is Screen.Editor }) goHome()
    }

    /**
     * Fallback when Shizuku can't eject: everything is already written (each photo is synced to
     * the drive), so open the system screen where "Unmount/Eject" is one tap.
     */
    fun ejectIntents(): List<Intent> = listOf(
        Intent(Settings.ACTION_MEMORY_CARD_SETTINGS),
        Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    ).map { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    /** Starts the one-tap Eject setup: shows the pairing-code notification. False if notifications are off. */
    fun startEjectSetup(): Boolean {
        PairingNotification.resetStatus()
        return PairingNotification.show(ctx)
    }

    /** Pairs with the code typed into the setup dialog. */
    fun pairEject(code: String) = PairingNotification.pairInBackground(ctx, code)

    /** Removes the pairing notification (setup finished or cancelled). */
    fun endEjectSetup() = PairingNotification.cancel(ctx)

    /** Opens Developer options → Wireless debugging (or as close to it as the phone allows). */
    fun wirelessDebuggingIntents(): List<Intent> = listOf(
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":settings:fragment_args_key", "toggle_adb_wireless"),
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
        Intent(Settings.ACTION_DEVICE_INFO_SETTINGS),
    ).map { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    fun developerOptionsOn(): Boolean = AdbEject.developerOptionsOn(ctx)

    /** Opens Shizuku (to start it), or its download page when it isn't installed. */
    fun shizukuIntent(): Intent = ShizukuEject.shizukuIntent(ctx)

    // ================= editing =================
    fun saveEdit(entry: DocEntry, rotation: Int, crop: android.graphics.RectF, onDone: (Boolean, String) -> Unit) {
        val t = tree ?: return
        val parent = crumbs.last().docId
        viewModelScope.launch {
            busyText = "Saving edited copy…"
            val r = withContext(Dispatchers.IO) { runCatching { PhotoEditor(ctx, drive).saveEditedCopy(t, parent, entry, rotation, crop) } }
            busyText = null
            loadFolder()
            r.onSuccess { onDone(true, "Saved as $it. The original was not changed.") }
                .onFailure { onDone(false, it.message ?: "Could not save") }
        }
    }

    companion object {
        /** Keep a little room on the drive for the index and file-system overhead. */
        private const val SAFETY_MARGIN = 50L * 1024 * 1024
    }
}
