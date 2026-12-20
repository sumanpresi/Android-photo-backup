package com.sumanpresi.photobackup.ui

import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sumanpresi.photobackup.backup.BackupState
import com.sumanpresi.photobackup.data.ActivityLog
import com.sumanpresi.photobackup.util.formatDate

/* The Integrity & Logs tab: backup status, on-drive records, safety notes and the activity log. */

@Composable
internal fun IntegrityTab(vm: AppViewModel, wide: Boolean) {
    val log by ActivityLog.entries.collectAsState()
    if (wide) {
        Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusPanel(vm); DriveIndexPanel(vm); SafetyPanel()
            }
            Column(Modifier.weight(1f)) { LogPanel(log, Modifier.fillMaxSize()) }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { StatusPanel(vm) }
            item { DriveIndexPanel(vm) }
            item { SafetyPanel() }
            item { SectionLabel("Activity log") }
            items(log.asReversed().take(100)) { LogRow(it) }
        }
    }
}

@Composable
internal fun Panel(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(Round).background(Palette.Card).border(1.dp, Palette.Border, Round).padding(16.dp)) {
        Text(title, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
internal fun StatusPanel(vm: AppViewModel) {
    val p by vm.progress.collectAsState()
    val unfinished = vm.unfinished
    Panel("Backup status") {
        when {
            vm.workRunning || p.state == BackupState.RUNNING -> {
                Text("Running: ${p.processed} of ${p.total} photos", color = Palette.Text)
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { if (p.bytesTotal > 0) p.bytesDone.toFloat() / p.bytesTotal else 0f },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)), color = Palette.Primary, trackColor = Palette.CardHi,
                )
                Spacer(Modifier.height(8.dp))
                SoftButton("Show progress", color = Palette.Accent) { vm.push(Screen.Progress) }
            }
            unfinished != null -> {
                Text(
                    "Unfinished backup: ${unfinished.first} of ${unfinished.second} photos copied. Plug in the same drive and resume; nothing is copied twice.",
                    color = Palette.Text, fontSize = 13.sp,
                )
                p.message?.let { Text(it, color = Palette.Amber, fontSize = 13.sp) }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton("Resume", color = Color.White, background = Palette.Primary) { vm.resume() }
                    SoftButton("Discard") { vm.discardUnfinished() }
                }
            }
            p.state == BackupState.FINISHED -> {
                Stat("Copied and verified (SHA-256)", p.copied, Palette.Green)
                Stat("Already on the drive (fingerprint-checked)", p.alreadyOnDrive, Palette.Accent)
                if (p.missing > 0) Stat("No longer on the phone", p.missing, Palette.TextDim)
                Stat("Could not be copied (kept on phone)", p.failed, if (p.failed > 0) Palette.Red else Palette.TextDim)
            }
            else -> Text("No backup running. Select photos in Phone Gallery, then tap Back up.", color = Palette.TextDim, fontSize = 13.sp)
        }
    }
}

@Composable
internal fun Stat(label: String, value: Int, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(1f), color = Palette.TextDim, fontSize = 13.sp)
        Text("$value", color = color, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun DriveIndexPanel(vm: AppViewModel) {
    Panel("Backup records on drives") {
        if (vm.drives.isEmpty()) Text("No drive connected.", color = Palette.TextDim, fontSize = 13.sp)
        vm.drives.forEach { d ->
            val n = d.uuid?.let { vm.backedUpOnDrive[it] }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Storage, null, tint = Palette.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(d.label, Modifier.weight(1f), color = Palette.Text, fontSize = 13.sp)
                Text(
                    when { d.treeUri == null -> "not opened yet"; n == null -> "unknown"; else -> "$n photos recorded" },
                    color = Palette.TextDim, fontSize = 12.sp,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("Kept on each drive in .photo-backup/index.jsonl, so earlier backups are recognised after remounting.", color = Palette.TextDim, fontSize = 11.sp)
    }
}

@Composable
internal fun SafetyPanel() {
    Panel("How your photos are protected") {
        listOf(
            "Copied to a temporary file, synced to the drive, then read back",
            "SHA-256 fingerprint must match before the real name is given",
            "Never overwrites: a name clash is saved as name (1).jpg",
            "GPS location and all original bytes are kept",
            "Pauses safely if the drive is unplugged or full; Resume continues",
            "Skips or deletes only after re-checking fingerprints on drive and phone",
            "Deletes only photos you selected, after Android's own confirmation",
            "Google Photos is never opened or changed",
        ).forEach {
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.Check, null, tint = Palette.Green, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                Spacer(Modifier.width(8.dp))
                Text(it, color = Palette.Text, fontSize = 13.sp)
            }
        }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val ver = androidx.compose.runtime.remember {
            runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull()
                ?.let { "Version ${it.versionName} (build ${it.longVersionCode})" } ?: ""
        }
        Spacer(Modifier.height(6.dp))
        Text(ver, color = Palette.TextDim, fontSize = 12.sp)
    }
}

@Composable
internal fun LogPanel(log: List<ActivityLog.Entry>, modifier: Modifier) {
    Column(modifier.clip(Round).background(Palette.Card).border(1.dp, Palette.Border, Round).padding(16.dp)) {
        Text("Activity log", color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(8.dp))
        if (log.isEmpty()) Text("Nothing yet.", color = Palette.TextDim, fontSize = 13.sp)
        LazyColumn { items(log.asReversed()) { LogRow(it) } }
    }
}

@Composable
internal fun LogRow(e: ActivityLog.Entry) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(
                when (e.level) { ActivityLog.Level.OK -> Palette.Green; ActivityLog.Level.WARN -> Palette.Amber; ActivityLog.Level.INFO -> Palette.Accent },
            ),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(e.text, color = Palette.Text, fontSize = 13.sp)
            Text(formatDate(e.time), color = Palette.TextDim, fontSize = 11.sp)
        }
    }
}
