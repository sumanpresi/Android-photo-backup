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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
                // What could not be copied, and why, once the backup has stopped running.
                val ended = p.state == BackupState.FINISHED || p.state == BackupState.PAUSED || p.state == BackupState.CANCELLED
                LaunchedEffect(ended, p.failed) { if (ended && p.failed > 0) vm.loadFailures() }
                if (ended && p.failed > 0 && vm.failures.isNotEmpty()) FailureList(vm.failures)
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
                            if (p.failed > 0) {
                                Button(onClick = { vm.retryFailed() }) { Text("Try again (${p.failed})") }
                                OutlinedButton(onClick = { vm.goHome() }) { Text("Done") }
                            } else Button(onClick = { vm.goHome() }) { Text("Done") }
                            FilledTonalButton(onClick = { vm.reofferDelete() }) { Text("Free up phone space…") }
                        }
                    }
                }
            }
        }
    }
}

/** The photos that could not be copied (they stay on the phone), with the reason; the first few, then "Show all". */
@Composable
private fun FailureList(items: List<com.sumanpresi.photobackup.backup.Failure>) {
    var all by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Not copied (still on the phone)", style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            (if (all) items else items.take(5)).forEach { f ->
                Column {
                    Text("${f.album.ifBlank { "Phone" }} › ${f.name}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(f.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            if (items.size > 5) TextButton(onClick = { all = !all }) { Text(if (all) "Show fewer" else "Show all ${items.size}") }
            Text(
                "Try again copies only these photos. If they keep failing, check the drive in a computer, or try another drive.",
                style = MaterialTheme.typography.bodySmall,
            )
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
