package com.sumanpresi.photobackup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Eject
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sumanpresi.photobackup.backup.BackupState
import com.sumanpresi.photobackup.data.DriveVolume
import com.sumanpresi.photobackup.util.formatBytes

@Composable
fun HomeScreen(vm: AppViewModel, onAllowAll: () -> Unit) {
    val wide = LocalWide.current
    Scaffold(
        topBar = {
            AppBar("photo-backup", "Back up Gallery photos to a USB drive or SD card") {
                IconButton(onClick = { vm.refreshDrives(); vm.rescan() }) { Icon(Icons.Filled.Refresh, "Refresh") }
            }
        },
    ) { pad ->
        if (wide) {
            // Inner (unfolded) screen: two columns side by side.
            Row(Modifier.fillMaxSize().padding(pad).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    PhoneCard(vm, onAllowAll)
                    BackupStatusCard(vm)
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    DrivesCard(vm)
                    SafetyNote()
                }
            }
        } else {
            // Cover screen: one column.
            Column(
                Modifier.fillMaxSize().padding(pad).padding(12.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PhoneCard(vm, onAllowAll)
                BackupStatusCard(vm)
                DrivesCard(vm)
                SafetyNote()
            }
        }
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }
}

@Composable
private fun PhoneCard(vm: AppViewModel, onAllowAll: () -> Unit) = SectionCard {
    Text("Photos on this phone", style = MaterialTheme.typography.titleMedium)
    if (vm.scanning && vm.photos.isEmpty()) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text("Counting photos…")
    } else {
        Text("${vm.photos.size}", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
        Text("photos in ${vm.albums.size} albums · ${formatBytes(vm.photos.sumOf { it.size })}")
        if (vm.selected.isNotEmpty()) Text("${vm.selected.size} selected", color = MaterialTheme.colorScheme.primary)
    }
    if (vm.partialAccess) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(8.dp))
            Text("You allowed only some photos. Allow all photos to back up everything.", Modifier.weight(1f))
        }
        TextButton(onClick = onAllowAll) { Text("Allow all photos") }
    }
    Button(
        onClick = { vm.startBackupFlow() },
        enabled = vm.photos.isNotEmpty() && !vm.workRunning,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Filled.Backup, null); Spacer(Modifier.width(8.dp)); Text("Back up photos")
    }
}

@Composable
private fun BackupStatusCard(vm: AppViewModel) {
    val p by vm.progress.collectAsState()
    val unfinished = vm.unfinished
    if (vm.workRunning || p.state == BackupState.RUNNING) SectionCard {
        Text("Backup running", style = MaterialTheme.typography.titleMedium)
        LinearProgressIndicator(
            progress = { if (p.bytesTotal > 0) p.bytesDone.toFloat() / p.bytesTotal else 0f },
            modifier = Modifier.fillMaxWidth(),
        )
        Text("${p.processed} of ${p.total} photos")
        FilledTonalButton(onClick = { vm.push(Screen.Progress) }) { Text("Show progress") }
    } else if (unfinished != null) SectionCard {
        Text("Unfinished backup", style = MaterialTheme.typography.titleMedium)
        Text("${unfinished.first} of ${unfinished.second} photos were copied before it stopped. Plug in the same drive and resume — already copied photos are not copied again.")
        p.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.resume() }) { Text("Resume") }
            OutlinedButton(onClick = { vm.discardUnfinished() }) { Text("Discard") }
        }
    }
}

@Composable
private fun DrivesCard(vm: AppViewModel) = SectionCard {
    Text("External drives", style = MaterialTheme.typography.titleMedium)
    if (vm.drives.isEmpty()) {
        Text("No drive connected. Plug in a USB stick / SSD (with a USB-C OTG adapter if needed) or insert an SD card. It appears here automatically.")
    } else {
        vm.drives.forEach { d -> DriveRow(d, onBrowse = { vm.openDrive(d, forBackup = false) }) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { vm.dialog = Dialog.Eject }, enabled = vm.drives.isNotEmpty()) {
            Icon(Icons.Filled.Eject, null); Spacer(Modifier.width(6.dp)); Text("Eject drive")
        }
    }
}

@Composable
fun DriveRow(d: DriveVolume, onBrowse: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Icon(
            if (d.label.contains("SD", ignoreCase = true)) Icons.Filled.SdCard else Icons.Filled.Usb, null,
            Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(d.label, style = MaterialTheme.typography.titleSmall)
            val space = when {
                d.freeBytes != null && d.totalBytes != null -> "${formatBytes(d.freeBytes)} free of ${formatBytes(d.totalBytes)}"
                d.freeBytes != null -> "${formatBytes(d.freeBytes)} free"
                else -> "Connected"
            }
            Text(space, style = MaterialTheme.typography.bodySmall)
            if (d.totalBytes != null && d.freeBytes != null && d.totalBytes > 0) LinearProgressIndicator(
                progress = { 1f - d.freeBytes.toFloat() / d.totalBytes },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
        if (onBrowse != null) {
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = onBrowse) { Icon(Icons.Filled.FolderOpen, null); Spacer(Modifier.width(6.dp)); Text("Browse") }
        }
    }
}

@Composable
private fun SafetyNote() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Text(
            "How your photos are kept safe: each photo is copied to a temporary file, checked byte-for-byte with a " +
                "SHA-256 checksum, and only then given its real name. Existing files on the drive are never overwritten. " +
                "If the cable is pulled, the backup pauses and resumes later without losing anything. " +
                "Photos are only removed from the phone if you ask, after the copies are checked again. Google Photos is never touched.",
            Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
