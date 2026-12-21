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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Eject
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.sumanpresi.photobackup.data.eject.DriveEject
import com.sumanpresi.photobackup.backup.BackupState
import com.sumanpresi.photobackup.data.ActivityLog
import com.sumanpresi.photobackup.data.DriveVolume
import com.sumanpresi.photobackup.data.FormatGuide
import com.sumanpresi.photobackup.data.FormatGuide.FileSystem
import com.sumanpresi.photobackup.data.format.DiskFormatter
import com.sumanpresi.photobackup.data.format.FsKind
import com.sumanpresi.photobackup.data.format.UsbFormatController
import com.sumanpresi.photobackup.data.format.UsbFormatController.State
import com.sumanpresi.photobackup.data.format.UsbMassStorage
import com.sumanpresi.photobackup.util.formatBytes

private val InfoRed = Color(0xFFD32F2F)
private val DangerBg = Color(0xFF2A1416)

private fun FileSystem.kind(): FsKind? = when (this) {
    FileSystem.EXFAT -> FsKind.EXFAT
    FileSystem.FAT32 -> FsKind.FAT32
    FileSystem.NTFS -> null
}

/**
 * "Format drive" screen, laid out like the Windows Format dialog: capacity, file system (each with
 * an info button), volume label, Quick Format, then a strong warning and a confirmation tick.
 * Start hands over to [UsbFormatController], which formats the USB drive inside the app.
 */
@Composable
fun FormatDriveDialog(vm: AppViewModel, drive: DriveVolume, close: () -> Unit) {
    val context = LocalContext.current
    val total = drive.totalBytes
    val recommended = FormatGuide.recommended(total)
    var chosen by remember { mutableStateOf(recommended) }
    var infoOpen by remember { mutableStateOf<FileSystem?>(null) }
    var label by remember { mutableStateOf("PHOTOBACKUP") }
    var quick by remember { mutableStateOf(true) }
    var understood by remember { mutableStateOf(false) }
    val backedUp = drive.uuid?.let { vm.backedUpOnDrive[it] } ?: 0
    val running = vm.workRunning || vm.progress.value.state == BackupState.RUNNING
    val hasUsb = remember { vm.usbFormat.hasUsbDrive() }
    val kind = chosen.kind()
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
                    Text("Capacity: " + (total?.let { formatBytes(it) } ?: "unknown"), color = Palette.TextDim, fontSize = 13.sp)
                }
                Icon(Icons.Filled.Close, "Close", tint = Palette.TextDim, modifier = Modifier.size(22.dp).clip(CircleShape).clickable(onClick = close))
            }

            // ---- file system
            Text("File system", color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            FileSystem.entries.forEach { fs ->
                FileSystemRow(
                    fs = fs,
                    selected = chosen == fs,
                    badge = when {
                        fs == recommended -> "Recommended"
                        fs == FileSystem.NTFS -> "Needs a computer"
                        else -> null
                    },
                    subtitle = when {
                        fs == FileSystem.NTFS -> "Not for phone backups"
                        fs == FileSystem.FAT32 && (total ?: 0) > FormatGuide.PHONE_FAT32_LIMIT_BYTES -> "Works, but files over 4 GB won't fit"
                        else -> "This app formats it for you"
                    },
                    infoOpen = infoOpen == fs,
                    onSelect = { chosen = fs },
                    onInfo = { infoOpen = if (infoOpen == fs) null else fs },
                )
            }

            if (kind != null) {
                // ---- volume label + options
                OutlinedTextField(
                    value = label, onValueChange = { label = it.take(11) }, singleLine = true,
                    label = { Text("Volume label") }, modifier = Modifier.fillMaxWidth(),
                    supportingText = {
                        val saved = DiskFormatter.cleanLabel(kind, label)
                        Text(
                            if (saved != label.trimEnd()) "Saved as \"$saved\" (${kind.title} allows 11 characters" + (if (kind == FsKind.FAT32) ", capitals only)" else ")")
                            else "Up to 11 characters",
                        )
                    },
                )
                Text("Format options", color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { quick = !quick }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = quick, onCheckedChange = { quick = it })
                    Column {
                        Text("Quick Format", color = Palette.Text, fontSize = 14.sp)
                        Text(
                            if (quick) "Takes a few seconds."
                            else "Full format: every sector is overwritten with zeros" + (total?.let { ", about ${minutes(it)} for this drive" } ?: "") + ". Keep the phone charged.",
                            color = Palette.TextDim, fontSize = 12.sp,
                        )
                    }
                }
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
            if (running) Text("A backup is running right now. Stop it or let it finish before formatting.", color = Palette.Amber, fontSize = 13.sp)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = !running) { understood = !understood },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = understood, onCheckedChange = { understood = it }, enabled = !running, colors = CheckboxDefaults.colors(checkedColor = Palette.Red))
                Text("I understand everything on ${drive.label} will be erased.", color = Palette.Text, fontSize = 14.sp)
            }

            // ---- what happens next / cases the app can't do itself
            when {
                kind == null -> Note(
                    "NTFS needs a computer",
                    "On a Windows PC: plug in the drive, open File Explorer, right-click the drive and choose Format. Pick NTFS under File system, " +
                        "leave Allocation unit size on Default, type a Volume label, tick Quick Format and press Start.",
                )
                !hasUsb -> Note(
                    "No USB drive found for direct formatting",
                    "A memory card in the phone's own slot can only be formatted from the phone's storage settings. Tap the button below, " +
                        "choose the card, then Format.",
                )
                else -> Note(
                    "What happens next",
                    "Android asks once to allow USB access. You confirm one last time, then the app formats the drive. " +
                        "The drive disappears from the phone while it is being formatted. Afterwards, unplug it and plug it back in.",
                )
            }

            // ---- buttons
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = close, Modifier.weight(1f)) { Text("Cancel", color = Palette.Text) }
                when {
                    kind == null -> Button(onClick = close, modifier = Modifier.weight(2f)) { Text("OK") }
                    !hasUsb -> Button(
                        enabled = understood && !running,
                        onClick = {
                            close()
                            vm.log(ActivityLog.Level.INFO, "Opened phone storage settings to format ${drive.label}")
                            for (intent in vm.ejectIntents()) {
                                try { context.startActivity(intent); break } catch (_: Exception) { }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = InfoRed, contentColor = Color.White),
                        modifier = Modifier.weight(2f),
                    ) { Text("Open phone Format", fontWeight = FontWeight.SemiBold) }
                    else -> Button(
                        enabled = understood && !running,
                        onClick = {
                            close()
                            vm.usbFormat.start(UsbFormatController.Request(kind, label, quick, total, drive.label, volumeUuid = drive.uuid))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = InfoRed, contentColor = Color.White),
                        modifier = Modifier.weight(2f),
                    ) { Text("Start", fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

/** Rough time for a full format at ~25 MB/s, a typical USB 3 stick write speed. */
private fun minutes(bytes: Long): String {
    val m = (bytes / (25L * 1024 * 1024) / 60).coerceAtLeast(1)
    return if (m < 90) "$m minutes" else "${(m + 30) / 60} hours"
}

@Composable
private fun Note(title: String, text: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.CardHi).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(text, color = Palette.TextDim, fontSize = 13.sp)
    }
}

@Composable
private fun FileSystemRow(
    fs: FileSystem,
    selected: Boolean,
    badge: String?,
    subtitle: String,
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
                        val warn = fs == FileSystem.NTFS
                        Text(
                            badge, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            color = if (warn) Palette.Amber else Palette.Green,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (warn) Palette.AmberBg else Palette.GreenBg)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(subtitle, color = Palette.TextDim, fontSize = 12.sp)
            }
            // Info button: white "i" in a red circle.
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(InfoRed).border(2.dp, Color.White, CircleShape).clickable(onClick = onInfo),
                contentAlignment = Alignment.Center,
            ) { Text("i", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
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

/** The steps after Start: choose device, final confirmation, progress, result. */
@Composable
fun UsbFormatFlow(vm: AppViewModel) {
    val c = vm.usbFormat
    when (val s = c.state) {
        State.Idle -> Unit

        is State.EjectFirst -> {
            val context = LocalContext.current
            var showForce by remember { mutableStateOf(false) }
            // With one-tap Eject set up (or Shizuku running), the app can eject the drive itself (data/eject/DriveEject).
            val canEject = remember(s) { s.request.volumeUuid != null && DriveEject.isReady(context) }
            AlertDialog(
                onDismissRequest = { c.dismiss() },
                icon = { Icon(Icons.Filled.Eject, null, tint = Palette.Amber) },
                title = { Text(if (s.stillMounted) "The drive is still in use" else "Eject the drive first") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            (if (s.stillMounted) "Android still has ${s.request.driveLabel} mounted, so other apps may be using it.\n\n"
                            else "Android is still using ${s.request.driveLabel}. To format it safely, eject it in Android first, so no app is reading or writing it.\n\n") +
                                (if (canEject) "Tap \"Eject it for me\" and the app ejects it itself, then goes on. Don't unplug it.\n\nOr do it yourself: "
                                else "") +
                                "1. Tap \"Open storage settings\".\n2. Choose the USB drive and tap Unmount (or Eject). Don't unplug it.\n3. Come back here and tap \"I've ejected it\".",
                        )
                        if (showForce) Text(
                            "Formatting without ejecting makes Android let go of the drive at once, like pulling it out. " +
                                "Any app still writing to it will fail, and its work is lost. Everything on the drive is erased anyway.",
                            color = InfoRed,
                        )
                    }
                },
                confirmButton = {
                    Column(horizontalAlignment = Alignment.End) {
                        if (canEject) Button(onClick = { vm.ejectForFormat(s.request) }) { Text("Eject it for me") }
                        val openSettings = {
                            for (intent in vm.ejectIntents()) {
                                try { context.startActivity(intent); break } catch (_: Exception) { }
                            }
                        }
                        if (canEject) TextButton(onClick = openSettings) { Text("Open storage settings") }
                        else Button(onClick = openSettings) { Text("Open storage settings") }
                        TextButton(onClick = { c.continueAfterEject(s.request) }) { Text("I've ejected it") }
                        if (!showForce) TextButton(onClick = { showForce = true }) { Text("Format without ejecting…", color = Palette.TextDim) }
                        else TextButton(onClick = { c.formatWithoutEjecting(s.request) }) { Text("Format without ejecting", color = InfoRed) }
                    }
                },
                dismissButton = { TextButton(onClick = { c.dismiss() }) { Text("Cancel") } },
            )
        }

        is State.PickDevice -> AlertDialog(
            onDismissRequest = { c.dismiss() },
            icon = { Icon(Icons.Filled.Usb, null) },
            title = { Text("Which USB drive?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("More than one USB drive is plugged in. Choose the one to format.")
                    s.devices.forEach { d ->
                        Text(
                            UsbMassStorage.displayName(d), color = Palette.Text, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.CardHi)
                                .clickable { c.pick(d, s.request) }.padding(14.dp),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { c.dismiss() }) { Text("Cancel") } },
        )

        is State.Confirm -> AlertDialog(
            onDismissRequest = { c.dismiss() },
            icon = { Icon(Icons.Filled.Warning, null, tint = Palette.Red) },
            title = { Text("Erase this drive now?") },
            text = {
                val lbl = DiskFormatter.cleanLabel(s.request.fs, s.request.label).ifEmpty { "none" }
                Text(
                    "Last step. Everything on ${UsbMassStorage.displayName(s.device)} (${s.request.driveLabel}) will be erased " +
                        "and it will be formatted as ${s.request.fs.title}, label \"$lbl\", " +
                        (if (s.request.quick) "quick format." else "full format.") + "\n\nThis cannot be undone.",
                )
            },
            confirmButton = {
                Button(
                    onClick = { c.format(s.device, s.request) },
                    colors = ButtonDefaults.buttonColors(containerColor = InfoRed, contentColor = Color.White),
                ) { Text("Erase and format") }
            },
            dismissButton = { TextButton(onClick = { c.dismiss() }) { Text("Cancel") } },
        )

        is State.Running -> {
            val view = LocalView.current
            DisposableEffect(Unit) {
                view.keepScreenOn = true
                onDispose { view.keepScreenOn = false }
            }
            AlertDialog(
                onDismissRequest = {},
                properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
                title = { Text("Formatting as ${s.request.fs.title}…") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                        Text("${(s.progress * 100).toInt()}%  •  ${s.text}")
                        Text("Do not unplug the drive.", color = Palette.Amber)
                    }
                },
                confirmButton = {
                    if (s.canStop) TextButton(onClick = { c.stop() }) { Text("Stop wiping (quick format instead)") }
                },
            )
        }

        is State.Done -> AlertDialog(
            onDismissRequest = { c.dismiss(); vm.refreshDrives() },
            icon = { Icon(Icons.Filled.CheckCircle, null, tint = Palette.Green) },
            title = { Text("Format complete") },
            text = {
                Text(
                    "${s.deviceName} is now ${s.result.fs.title}" + (if (s.result.label.isNotEmpty()) " \"${s.result.label}\"" else "") +
                        ", ${formatBytes(s.result.partitionBytes)}, empty and checked." +
                        (if (s.result.stoppedEarly) " The full wipe was stopped early, so it was quick-formatted." else "") +
                        "\n\nNow unplug the drive and plug it back in. The phone shows it again within a few seconds, ready for backups.",
                )
            },
            confirmButton = { Button(onClick = { c.dismiss(); vm.refreshDrives() }) { Text("OK") } },
        )

        is State.Failed -> AlertDialog(
            onDismissRequest = { c.dismiss() },
            icon = { Icon(Icons.Filled.Warning, null, tint = Palette.Amber) },
            title = { Text("Format not finished") },
            text = { Text(s.message) },
            confirmButton = { Button(onClick = { c.dismiss() }) { Text("OK") } },
        )
    }
}
