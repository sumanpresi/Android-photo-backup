package com.sumanpresi.photobackup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumanpresi.photobackup.backup.BackupState
import com.sumanpresi.photobackup.util.formatBytes

@Composable
fun ProgressScreen(vm: AppViewModel) {
    val p by vm.progress.collectAsState()
    val fraction = if (p.bytesTotal > 0) (p.bytesDone.toFloat() / p.bytesTotal).coerceIn(0f, 1f)
    else if (p.total > 0) p.processed.toFloat() / p.total else 0f
    val title = when (p.state) {
        BackupState.RUNNING, BackupState.IDLE -> "Backing up…"
        BackupState.FINISHED -> "Backup complete"
        BackupState.PAUSED -> "Backup paused"
        BackupState.CANCELLED -> "Backup stopped"
    }
    Scaffold(topBar = { AppBar(title, p.destLabel.ifBlank { null }, onBack = { vm.back() }) }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(20.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { fraction }, modifier = Modifier.size(180.dp), strokeWidth = 12.dp)
                    Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.displaySmall)
                }
                Text("${p.processed} of ${p.total} photos", style = MaterialTheme.typography.titleLarge)
                Text("${formatBytes(p.bytesDone)} of ${formatBytes(p.bytesTotal)}")
                if (p.state == BackupState.RUNNING && p.currentName.isNotBlank()) {
                    Text(
                        "${p.currentAlbum} › ${p.currentName}", style = MaterialTheme.typography.bodySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Stat("Copied and verified", p.copied)
                        Stat("Already on the drive (skipped)", p.alreadyOnDrive)
                        if (p.missing > 0) Stat("No longer on the phone", p.missing)
                        if (p.failed > 0) Stat("Could not be copied (kept on phone)", p.failed)
                    }
                }
                p.message?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
                if (p.state == BackupState.RUNNING || p.state == BackupState.IDLE) Text(
                    "You can switch to other apps or turn the screen off — the backup continues in the background. " +
                        "Progress is also shown in the notification.",
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (p.state) {
                        BackupState.RUNNING, BackupState.IDLE -> OutlinedButton(onClick = { vm.stopBackup() }) { Text("Stop") }
                        BackupState.PAUSED, BackupState.CANCELLED -> {
                            Button(onClick = { vm.resume() }) { Text("Resume") }
                            OutlinedButton(onClick = { vm.goHome() }) { Text("Later") }
                        }
                        BackupState.FINISHED -> {
                            Button(onClick = { vm.goHome() }) { Text("Done") }
                            FilledTonalButton(onClick = { vm.reofferDelete() }) { Text("Free up phone space…") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: Int) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f))
        Text("$value", style = MaterialTheme.typography.titleMedium)
    }
}
