package com.sumanpresi.photobackup.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.sumanpresi.photobackup.backup.BackupState
import com.sumanpresi.photobackup.data.DriveVolume
import com.sumanpresi.photobackup.data.FormatGuide
import com.sumanpresi.photobackup.data.FormatGuide.FileSystem
import com.sumanpresi.photobackup.util.formatBytes

private val InfoRed = Color(0xFFD32F2F)
private val DangerBg = Color(0xFF2A1416)

/**
 * "Format drive" screen, laid out like the Windows Format dialog: capacity, file system choice
 * (each with an info button), then a strong warning and a confirmation tick.
 *
 * Android does not let apps format drives, so the final step opens the phone's own storage
 * settings (for the format the phone can make) or shows computer steps (for the others).
 */
@Composable
fun FormatDriveDialog(vm: AppViewModel, drive: DriveVolume, close: () -> Unit) {
    val context = LocalContext.current
    val total = drive.totalBytes
    val recommended = FormatGuide.recommended(total)
    var chosen by remember { mutableStateOf(recommended) }
    var infoOpen by remember { mutableStateOf<FileSystem?>(null) }
    var understood by remember { mutableStateOf(false) }
    val backedUp = drive.uuid?.let { vm.backedUpOnDrive[it] } ?: 0
    val running = vm.workRunning || vm.progress.value.state == BackupState.RUNNING
    val onPhone = FormatGuide.phoneCanMake(chosen, total)
    val shape = RoundedCornerShape(20.dp)

    androidx.compose.ui.window.Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(16.dp).widthIn(max = 560.dp).fillMaxWidth().clip(shape).background(Palette.Card)
                .border(1.dp, Palette.Border, shape).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ---- header
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(DangerBg), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Storage, null, tint = Palette.Red)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Format ${drive.label}", color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        "Capacity: " + (total?.let { formatBytes(it) } ?: "unknown"),
                        color = Palette.TextDim, fontSize = 13.sp,
                    )
                }
                Icon(Icons.Filled.Close, "Close", tint = Palette.TextDim, modifier = Modifier.size(22.dp).clip(CircleShape).clickable(onClick = close))
            }

            // ---- file system choice
            Text("File system", color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            FileSystem.entries.forEach { fs ->
                FileSystemRow(
                    fs = fs,
                    selected = chosen == fs,
                    badge = when {
                        fs == recommended -> "Recommended"
                        fs == FileSystem.NTFS -> "Not for phone backups"
                        else -> null
                    },
                    phoneCan = FormatGuide.phoneCanMake(fs, total),
                    infoOpen = infoOpen == fs,
                    onSelect = { chosen = fs },
                    onInfo = { infoOpen = if (infoOpen == fs) null else fs },
                )
            }

            // ---- warning
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(DangerBg)
                    .border(1.dp, Palette.Red.copy(alpha = 0.5f), RoundedCornerShape(14.dp)).padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null, tint = Palette.Red, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Formatting erases EVERYTHING on this drive", color = Palette.Red, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    (if (backedUp > 0) "This drive holds $backedUp backed-up photos. They will all be deleted. " else "All photos, backups and other files on it will be deleted. ") +
                        "It cannot be undone. If you already removed those photos from your phone, this drive may be your only copy. " +
                        "Copy anything you want to keep to another drive or computer first.",
                    color = Palette.Text, fontSize = 13.sp,
                )
            }
            if (running) {
                Text(
                    "A backup is running to a drive right now. Stop it or let it finish before formatting.",
                    color = Palette.Amber, fontSize = 13.sp,
                )
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = !running) { understood = !understood },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = understood, onCheckedChange = { understood = it }, enabled = !running,
                    colors = CheckboxDefaults.colors(checkedColor = Palette.Red),
                )
                Text("I understand everything on ${drive.label} will be erased.", color = Palette.Text, fontSize = 14.sp)
            }

            // ---- how it is done
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.CardHi).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (onPhone) {
                    Text("Format on this phone", color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "Android only lets the phone itself format a drive, not other apps. Tap the button below. " +
                            "In the storage screen that opens, tap your USB drive (on Samsung it may be under ⋮ > Advanced), " +
                            "then tap Format and confirm. The phone does a quick format as ${chosen.title}.",
                        color = Palette.TextDim, fontSize = 13.sp,
                    )
                } else {
                    Text("${chosen.title} needs a computer", color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        if (chosen == FileSystem.FAT32)
                            "For drives bigger than 32 GB the phone always makes exFAT. Windows also refuses FAT32 above 32 GB, so use exFAT for this drive."
                        else
                            "The phone can't make ${chosen.title}. On a Windows PC: plug in the drive, open File Explorer, right-click the drive and choose Format. " +
                                "Pick ${chosen.title} under File system, leave Allocation unit size on Default, type a Volume label, tick Quick Format and press Start.",
                        color = Palette.TextDim, fontSize = 13.sp,
                    )
                }
            }

            // ---- buttons
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = close, Modifier.weight(1f)) { Text("Cancel", color = Palette.Text) }
                if (onPhone) {
                    Button(
                        enabled = understood && !running,
                        onClick = {
                            close()
                            vm.log(com.sumanpresi.photobackup.data.ActivityLog.Level.INFO, "Opened phone storage settings to format ${drive.label}")
                            for (intent in vm.ejectIntents()) {
                                try { context.startActivity(intent); break } catch (_: Exception) { }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = InfoRed, contentColor = Color.White),
                        modifier = Modifier.weight(2f),
                    ) { Text("Open phone Format", fontWeight = FontWeight.SemiBold) }
                } else {
                    Button(onClick = close, modifier = Modifier.weight(2f)) { Text("OK") }
                }
            }
        }
    }
}

@Composable
private fun FileSystemRow(
    fs: FileSystem,
    selected: Boolean,
    badge: String?,
    phoneCan: Boolean,
    infoOpen: Boolean,
    onSelect: () -> Unit,
    onInfo: () -> Unit,
) {
    val info = FormatGuide.info(fs)
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(if (selected) Color(0xFF13203A) else Palette.CardHi)
            .border(1.dp, if (selected) Palette.Primary.copy(alpha = 0.6f) else Palette.Border, shape)
            .clickable(onClick = onSelect).padding(start = 4.dp, end = 10.dp, top = 6.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = onSelect, colors = RadioButtonDefaults.colors(selectedColor = Palette.Accent))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(fs.title, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    if (badge != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            badge, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            color = if (fs == FileSystem.NTFS) Palette.Amber else Palette.Green,
                            modifier = Modifier.clip(RoundedCornerShape(50))
                                .background(if (fs == FileSystem.NTFS) Palette.AmberBg else Palette.GreenBg)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    if (phoneCan) "This phone can make it" else "Needs a computer",
                    color = Palette.TextDim, fontSize = 12.sp,
                )
            }
            // Info button: white "i" in a red circle, like a road-sign info icon.
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(InfoRed).border(2.dp, Color.White, CircleShape).clickable(onClick = onInfo),
                contentAlignment = Alignment.Center,
            ) {
                Text("i", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        }
        AnimatedVisibility(infoOpen) {
            Column(Modifier.padding(start = 12.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Info, null, tint = Palette.Accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(info.short, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                InfoLine("Works with", info.worksWith)
                InfoLine("Largest file", info.maxFile)
                InfoLine("Best for", info.bestFor)
                InfoLine("Watch out", info.watchOut)
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, text: String) {
    Row {
        Text("$label: ", color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(text, color = Palette.TextDim, fontSize = 13.sp)
    }
}
