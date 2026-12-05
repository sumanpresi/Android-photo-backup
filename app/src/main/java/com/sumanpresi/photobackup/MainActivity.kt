package com.sumanpresi.photobackup

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import coil.compose.AsyncImage
import com.sumanpresi.photobackup.data.*
import com.sumanpresi.photobackup.service.BackupForegroundService
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val windowSize = calculateWindowSizeClass(this)
            val isUnfoldedInnerDisplay = windowSize.widthSizeClass >= WindowWidthSizeClass.Medium

            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF3B82F6),
                    background = Color(0xFF0A0C10),
                    surface = Color(0xFF141820)
                )
            ) {
                PhotoBackupApp(isUnfoldedInnerDisplay = isUnfoldedInnerDisplay)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoBackupApp(isUnfoldedInnerDisplay: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scanner = remember { GalleryScanner(context) }
    val extStorage = remember { ExternalStorageManager(context) }

    var photos by remember { mutableStateOf<List<LocalPhoto>>(emptyList()) }
    var libraries by remember { mutableStateOf<List<GalleryLibrary>>(emptyList()) }
    var activeLibrary by remember { mutableStateOf<String?>(null) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showSelectionPrompt by remember { mutableStateOf(false) }
    var showBackupConfirm by remember { mutableStateOf(false) }
    var showDuplicateDialog by remember { mutableStateOf(false) }
    var showDeleteAfterBackup by remember { mutableStateOf(false) }
    var duplicateCount by remember { mutableStateOf(0) }
    var chosenTreeUri by remember { mutableStateOf<Uri?>(null) }

    val backupState by BackupForegroundService.progress.collectAsState()

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        scope.launch {
            photos = scanner.scanLocalGallery()
            libraries = scanner.groupByLibrary(photos)
            if (photos.isNotEmpty()) showSelectionPrompt = true
        }
    }

    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) {
        scope.launch {
            photos = scanner.scanLocalGallery()
            libraries = scanner.groupByLibrary(photos)
            selectedIds = emptySet()
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            chosenTreeUri = uri
            scope.launch {
                val rootDoc = DocumentFile.fromTreeUri(context, uri)
                val existingHashes = if (rootDoc != null) {
                    BackupManifest.loadManifestHashes(context, rootDoc)
                } else emptySet()

                val selectedList = photos.filter { it.id in selectedIds }
                val dupes = selectedList.count {
                    BackupManifest.computeSha256(context, it.contentUri) in existingHashes
                }
                if (dupes > 0) {
                    duplicateCount = dupes
                    showDuplicateDialog = true
                } else {
                    startBackupService(context, uri, selectedList)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        val perms = buildList {
            if (Build.VERSION.SDK_INT >= 33) {
                add(Manifest.permission.READ_MEDIA_IMAGES)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }.toTypedArray()
        permLauncher.launch(perms)
    }

    LaunchedEffect(backupState.isFinished) {
        if (backupState.isFinished && backupState.verifiedPhotoIds.isNotEmpty()) {
            showDeleteAfterBackup = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("photo-backup", fontWeight = FontWeight.Bold)
                        Text(
                            "${photos.size} local Samsung Gallery photos • ${selectedIds.size} selected",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF9CA3AF)
                        )
                    }
                },
                actions = {
                    TextButton(onClick = { extStorage.launchSafeEjectSettings() }) {
                        Text("Eject USB")
                    }
                    if (selectedIds.isNotEmpty()) {
                        Button(onClick = { showBackupConfirm = true }) {
                            Text("Back Up")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color(0xFF0A0C10))
        ) {
            if (backupState.isRunning) {
                LinearProgressIndicator(
                    progress = {
                        if (backupState.totalCount == 0) 0f
                        else backupState.completedCount.toFloat() / backupState.totalCount
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Backing up ${backupState.completedCount}/${backupState.totalCount}: ${backupState.currentFileName}",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            // Adaptive Z Fold 8 Layout: Dual-Pane on Inner Unfolded, Single-Pane on Outer Cover
            if (isUnfoldedInnerDisplay) {
                Row(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(modifier = Modifier.width(260.dp).fillMaxHeight().padding(8.dp)) {
                        item {
                            ListItem(
                                headlineContent = { Text("All Photos (${photos.size})") },
                                modifier = Modifier.clickable { activeLibrary = null }
                            )
                        }
                        items(libraries) { lib ->
                            ListItem(
                                headlineContent = { Text(lib.name) },
                                supportingContent = { Text("${lib.photos.size} photos • ${lib.relativePath}") },
                                modifier = Modifier.clickable { activeLibrary = lib.relativePath }
                            )
                        }
                    }
                    PhotoGridPane(
                        photos = photos.filter { activeLibrary == null || it.relativePath == activeLibrary },
                        selectedIds = selectedIds,
                        columns = 4,
                        onToggle = { id ->
                            selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                PhotoGridPane(
                    photos = photos,
                    selectedIds = selectedIds,
                    columns = 3,
                    onToggle = { id ->
                        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    // Req 4: Selection prompt
    if (showSelectionPrompt) {
        AlertDialog(
            onDismissRequest = { showSelectionPrompt = false },
            title = { Text("${photos.size} Photos Found in Gallery") },
            text = { Text("Choose how you want to select photos from Samsung Gallery internal storage (Google Photos untouched).") },
            confirmButton = {
                Button(onClick = {
                    selectedIds = photos.map { it.id }.toSet()
                    showSelectionPrompt = false
                    showBackupConfirm = true
                }) { Text("Select All") }
            },
            dismissButton = {
                TextButton(onClick = { showSelectionPrompt = false }) { Text("Select Manually / Dismiss") }
            }
        )
    }

    // Req 6-8: Confirm Backup -> Launch External Storage Picker
    if (showBackupConfirm) {
        AlertDialog(
            onDismissRequest = { showBackupConfirm = false },
            title = { Text("Back Up ${selectedIds.size} Photos?") },
            text = { Text("Next, choose your external USB-C storage and destination folder.") },
            confirmButton = {
                Button(onClick = {
                    showBackupConfirm = false
                    folderPickerLauncher.launch(null)
                }) { Text("Choose External Storage") }
            },
            dismissButton = {
                TextButton(onClick = { showBackupConfirm = false }) { Text("Cancel") }
            }
        )
    }

    // Req 17: Duplicate Detection on Remount
    if (showDuplicateDialog) {
        AlertDialog(
            onDismissRequest = { showDuplicateDialog = false },
            title = { Text("Photos Already Backed Up") },
            text = { Text("$duplicateCount selected photo(s) are already verified on this external drive.") },
            confirmButton = {
                Button(onClick = {
                    showDuplicateDialog = false
                    chosenTreeUri?.let { uri ->
                        startBackupService(context, uri, photos.filter { it.id in selectedIds })
                    }
                }) { Text("Re-Backup Anyway") }
            },
            dismissButton = {
                TextButton(onClick = { showDuplicateDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Req 15 & 16: Delete from Phone Gallery Yes / No
    if (showDeleteAfterBackup) {
        AlertDialog(
            onDismissRequest = { showDeleteAfterBackup = false },
            title = { Text("Delete Backed-Up Photos from Gallery?") },
            text = { Text("${backupState.verifiedPhotoIds.size} photos are verified on external storage. Delete them from your phone Gallery?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                    onClick = {
                        showDeleteAfterBackup = false
                        val uris = photos.filter { it.id in backupState.verifiedPhotoIds }.map { it.contentUri }
                        if (uris.isNotEmpty()) {
                            val pi = GalleryDeletionHelper.buildDeleteRequest(context, uris)
                            deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                        }
                    }
                ) { Text("Yes, Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAfterBackup = false }) { Text("No, Keep") }
            }
        )
    }
}

@Composable
private fun PhotoGridPane(
    photos: List<LocalPhoto>,
    selectedIds: Set<Long>,
    columns: Int,
    onToggle: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
    ) {
        items(photos, key = { it.id }) { photo ->
            val selected = photo.id in selectedIds
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (selected) Color(0xFF1E3A8A) else Color(0xFF141820),
                modifier = Modifier
                    .aspectRatio(1f)
                    .clickable { onToggle(photo.id) }
            ) {
                Box {
                    AsyncImage(
                        model = photo.contentUri,
                        contentDescription = photo.displayName,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .background(Color(0xFF3B82F6), RoundedCornerShape(50))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("✓", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

private fun startBackupService(context: android.content.Context, uri: Uri, list: List<LocalPhoto>) {
    BackupForegroundService.targetTreeUri = uri
    BackupForegroundService.pendingQueue = list
    val intent = Intent(context, BackupForegroundService::class.java)
    context.startForegroundService(intent)
}
