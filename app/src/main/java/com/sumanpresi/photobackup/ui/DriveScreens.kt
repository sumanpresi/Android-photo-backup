package com.sumanpresi.photobackup.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumanpresi.photobackup.data.DocEntry
import com.sumanpresi.photobackup.util.formatBytes

/** Lists every connected external drive (USB OTG / SD card). */
@Composable
fun ChooseDriveScreen(vm: AppViewModel, forBackup: Boolean) {
    Scaffold(
        topBar = {
            AppBar(
                if (forBackup) "Where to save?" else "Choose a drive",
                if (forBackup) "${vm.selected.size} photos to back up" else "Browse your backups",
                onBack = { vm.back() },
            ) { IconButton(onClick = { vm.refreshDrives() }) { Icon(Icons.Filled.Refresh, "Refresh") } }
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (vm.drives.isEmpty()) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("No external storage found", style = MaterialTheme.typography.titleMedium)
                        Text("Plug a USB drive into the phone's USB-C port (use an OTG adapter for USB-A sticks) or insert an SD card. The list updates by itself.")
                        OutlinedButton(onClick = { vm.refreshDrives() }) { Text("Check again") }
                    }
                }
            } else {
                Text("Available external storage", style = MaterialTheme.typography.titleSmall)
                vm.drives.forEach { d ->
                    DriveCard(
                        d, backedUp = d.uuid?.let { vm.backedUpOnDrive[it] }, active = false,
                        onBrowse = { vm.openDrive(d, forBackup) }, onEject = null,
                        browseLabel = if (forBackup) "Save here" else "Browse",
                    )
                    if (d.treeUri == null) Text(
                        "First time only: Android will show the drive. Tap \"Use this folder\" and then \"Allow\" so photo-backup may save there.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Folder browser for the drive. In backup mode it shows folders AND files (files greyed) and an
 * OK button; in view mode it shows the backed-up photos as a smooth-scrolling grid.
 */
@Composable
fun BrowseScreen(vm: AppViewModel, forBackup: Boolean) {
    val wide = LocalWide.current
    val folders = vm.entries.filter { it.isDir }
    val images = vm.images
    val others = vm.entries.filter { !it.isDir && !it.isImage }
    Scaffold(
        topBar = {
            Column {
                AppBar(
                    if (forBackup) "Choose folder" else vm.crumbs.lastOrNull()?.name ?: "Drive",
                    "${folders.size} folders · ${images.size} photos" + if (others.isNotEmpty()) " · ${others.size} other files" else "",
                    onBack = { if (!vm.browserBack()) vm.back() },
                ) {
                    IconButton(onClick = { vm.dialog = Dialog.NewFolder }) { Icon(Icons.Filled.CreateNewFolder, "New folder") }
                    IconButton(onClick = { vm.loadFolder() }) { Icon(Icons.Filled.Refresh, "Refresh") }
                }
                Breadcrumbs(vm)
                if (vm.loadingFolder) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        bottomBar = {
            if (forBackup) Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp)) {
                    Text("Photos will go into:", style = MaterialTheme.typography.labelMedium)
                    Text(
                        vm.crumbs.joinToString(" › ") { it.name } + " › (album folders, e.g. DCIM › Camera)",
                        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.size(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.back() }) { Text("Cancel") }
                        Button(onClick = { vm.backupHere() }, modifier = Modifier.weight(1f)) {
                            Text("OK – back up ${vm.selected.size} photos here")
                        }
                    }
                }
            }
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (wide) 130.dp else 100.dp),
            contentPadding = PaddingValues(8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
        ) {
            if (vm.entries.isEmpty() && !vm.loadingFolder) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    if (forBackup) "This folder is empty. Tap OK to save here, or create a new folder with the folder+ button."
                    else "This folder is empty.",
                    Modifier.padding(24.dp),
                )
            }
            items(folders, key = { it.docId }, span = { GridItemSpan(maxLineSpan) }) { f -> FolderRow(f) { vm.enter(f) } }
            items(images, key = { it.docId }) { img ->
                PhotoTile(img.uri, onClick = {
                    if (!forBackup) vm.push(Screen.Viewer(images.indexOf(img)))
                })
            }
            items(others, key = { it.docId }, span = { GridItemSpan(maxLineSpan) }) { f -> FileRow(f) }
        }
    }
}

@Composable
private fun Breadcrumbs(vm: AppViewModel) {
    LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        itemsIndexed(vm.crumbs) { i, c ->
            if (i > 0) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp))
            TextButton(onClick = { vm.upTo(i) }) {
                Text(c.name, fontWeight = if (i == vm.crumbs.lastIndex) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}

@Composable
private fun FolderRow(f: DocEntry, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(12.dp))
        Text(f.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}

@Composable
private fun FileRow(f: DocEntry) {
    Row(Modifier.fillMaxWidth().alpha(0.6f).padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Description, null, Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(f.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        Text(formatBytes(f.size), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun CenteredLoading() {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
    }
}
