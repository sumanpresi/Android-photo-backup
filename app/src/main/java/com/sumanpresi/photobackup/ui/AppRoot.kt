package com.sumanpresi.photobackup.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.GridView
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.sumanpresi.photobackup.MainActivity
import com.sumanpresi.photobackup.backup.BackupState
import com.sumanpresi.photobackup.util.formatBytes
import com.sumanpresi.photobackup.util.formatDate

@Composable
fun AppRoot(vm: AppViewModel, permissions: Array<String>) {
    val context = LocalContext.current
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        (context as? MainActivity)?.checkPermissions()
    }
    val grantLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.onGrantResult(if (it.resultCode == Activity.RESULT_OK) it.data?.data else null)
    }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onDeleteResult(it.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(Unit) { if (!vm.hasPermission) permLauncher.launch(permissions) }
    LaunchedEffect(vm.launchGrant) {
        vm.launchGrant?.let {
            vm.launchGrant = null
            try { grantLauncher.launch(it) } catch (e: ActivityNotFoundException) {
                vm.dialog = Dialog.Message("Not available", "This phone did not offer a way to choose the drive.")
            }
        }
    }
    LaunchedEffect(vm.launchDelete) {
        vm.launchDelete?.let { deleteLauncher.launch(IntentSenderRequest.Builder(it).build()) }
    }

    BackHandler(enabled = vm.stack.size > 1) {
        val s = vm.screen
        if (s is Screen.Browse && vm.browserBack()) return@BackHandler
        vm.back()
    }

    if (!vm.hasPermission) {
        PermissionScreen { permLauncher.launch(permissions) }
    } else {
        when (val s = vm.screen) {
            Screen.Home -> MainScreen(vm, onAllowAll = { permLauncher.launch(permissions) })
            is Screen.ChooseDrive -> ChooseDriveScreen(vm, s.forBackup)
            is Screen.Browse -> BrowseScreen(vm, s.forBackup)
            Screen.Progress -> ProgressScreen(vm)
            is Screen.Viewer -> ViewerScreen(vm, s.startIndex)
            is Screen.PhotoViewer -> PhotoViewerScreen(vm, s.startIndex)
            is Screen.Editor -> EditorScreen(vm, s.entry)
        }
    }

    Dialogs(vm)
    UsbFormatFlow(vm)

    vm.busyText?.let { text ->
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            confirmButton = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(text)
                }
            },
        )
    }
}

@Composable
private fun PermissionScreen(onAllow: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(32.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.padding(8.dp))
            Text("Files & Images Backup", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.padding(8.dp))
            Text(
                "To back up your photos and videos, allow access to the photos and videos on this phone. " +
                    "Please also allow \"location in photos\" so the GPS position of each picture is kept in the backup, " +
                    "and notifications so you can follow the backup while using other apps.\n\n" +
                    "The app only reads the photo and video files stored on your phone. It never opens or changes Google Photos.",
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.padding(16.dp))
            Button(onClick = onAllow) { Text("Allow access") }
        }
    }
}

@Composable
private fun Dialogs(vm: AppViewModel) {
    val context = LocalContext.current
    val close = { vm.dialog = null }
    when (val d = vm.dialog) {
        null -> Unit

        Dialog.SelectionChoice -> SelectionChoiceDialog(vm, close)

        is Dialog.Format -> FormatDriveDialog(vm, d.drive, close)

        Dialog.ConfirmBackup -> {
            val sel = vm.selectedPhotos()
            AlertDialog(
                onDismissRequest = close,
                title = { Text("Back up ${sel.size} photos?") },
                text = { Text("${formatBytes(sel.sumOf { it.size })} will be copied. Next you choose the external drive and the folder to save into. Album folders are kept exactly as on the phone.") },
                confirmButton = { Button(onClick = { vm.goChooseDrive() }) { Text("Back up") } },
                dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
            )
        }

        is Dialog.PreviousBackupFound -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Earlier backup found on this drive") },
            text = {
                Text(
                    "This drive already holds ${d.photos} photos backed up by this app" +
                        (if (d.lastTime > 0) ", most recently on ${formatDate(d.lastTime)}" else "") +
                        (if (d.lastDevice.isNotBlank()) " from ${d.lastDevice}" else "") +
                        ". Photos that are already there will be skipped automatically, so nothing is copied twice.",
                )
            },
            confirmButton = { Button(onClick = close) { Text("OK") } },
        )

        is Dialog.AlreadyBackedUp -> AlertDialog(
            onDismissRequest = close,
            title = { Text(if (d.newCount == 0) "Already backed up" else "Some photos are already backed up") },
            text = {
                Text(
                    (if (d.newCount == 0) "All ${d.already} selected photos appear to be on this drive already"
                    else "${d.already} of the selected photos appear to be on this drive already") +
                        (if (d.lastTime > 0) " (backed up ${formatDate(d.lastTime)})" else "") + ".\n\n" +
                        "Before skipping any of them, the app checks each one's SHA-256 fingerprint on the drive and on the phone. " +
                        "If one doesn't match, it is copied again." +
                        (if (d.newCount > 0) " The ${d.newCount} new photos (${formatBytes(d.newBytes)}) will be copied." else ""),
                )
            },
            confirmButton = {
                Button(onClick = { vm.continueAfterAlreadyBackedUp() }) {
                    Text(if (d.newCount == 0) "Check them" else "Back up ${d.newCount} new")
                }
            },
            dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        )

        is Dialog.NotEnoughSpace -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Not enough space on the drive") },
            text = { Text("The photos need ${formatBytes(d.need)} but the drive has only ${formatBytes(d.free)} free. Choose fewer photos or another drive.") },
            confirmButton = { Button(onClick = close) { Text("OK") } },
        )

        is Dialog.DeleteAfterBackup -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Delete the backed-up photos from the phone?") },
            text = {
                Text(
                    "${d.ids.size} photos were copied and verified on the drive. " +
                        "Do you want to remove them from the phone's Gallery to free up space?\n\n" +
                        "• First the app re-checks every photo on the drive again, right now: the copy must be there, " +
                        "with the same size and the same SHA-256 fingerprint as the photo on the phone. Anything that fails stays on the phone.\n" +
                        "• \"Move to Trash\" keeps them recoverable for 30 days.\n" +
                        "• Android will ask you to confirm once more.\n" +
                        "• Google Photos is not touched.",
                )
            },
            confirmButton = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.deleteFromPhone(d.ids, d.tree, permanently = false) }, Modifier.fillMaxWidth()) {
                        Text("Yes – move to Trash")
                    }
                    OutlinedButton(
                        onClick = { vm.deleteFromPhone(d.ids, d.tree, permanently = true) },
                        Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Yes – delete permanently") }
                    TextButton(onClick = close, Modifier.fillMaxWidth()) { Text("No – keep them on the phone") }
                }
            },
        )

        is Dialog.RecheckDone -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Re-check finished") },
            text = {
                Text(
                    "Checked just now on ${d.driveLabel}:\n\n" +
                        "✓ ${d.verified.size} photo${if (d.verified.size == 1) "" else "s"}: the copy on the drive is identical " +
                        "(same size, same SHA-256 fingerprint as the photo on the phone).\n" +
                        (if (d.kept > 0) "✗ ${d.kept} photo${if (d.kept == 1) "" else "s"} could not be confirmed and will stay on the phone.\n" else "") +
                        "\nOnly the verified photos are offered to Android, which asks you to confirm once more.",
                )
            },
            confirmButton = {
                Button(onClick = { vm.deleteVerified(d.verified, d.permanently) }) {
                    Text(if (d.permanently) "Delete ${d.verified.size} verified" else "Move ${d.verified.size} verified to Trash")
                }
            },
            dismissButton = { TextButton(onClick = close) { Text("Keep them") } },
        )

        is Dialog.Eject -> {
            val running = vm.workRunning || vm.progress.value.state == BackupState.RUNNING
            val openSettings = {
                close()
                for (intent in vm.ejectIntents()) {
                    try { context.startActivity(intent); break } catch (_: Exception) { }
                }
            }
            AlertDialog(
                onDismissRequest = close,
                title = { Text("Eject ${d.drive.label}") },
                text = {
                    Text(
                        when {
                            running -> "A backup is still running. Stop it (or let it finish) before ejecting, otherwise the photo being copied right now will be copied again next time."
                            d.ready -> "Every backed-up photo has already been written and synced to the drive.\n\n" +
                                "Tap Eject: the app flushes any remaining writes, unmounts the drive and tells you when it is safe to unplug. " +
                                "Close any other app that is using the drive first."
                            else -> "Every backed-up photo has already been written and synced to the drive, so it is safe.\n\n" +
                                "Tap \"Open storage settings\", choose your USB drive or SD card and tap Unmount (or Eject). Then you can unplug it.\n\n" +
                                "Or set up one-tap Eject once (about a minute, no other app needed). After that the app ejects drives itself, even after a restart."
                        },
                    )
                },
                confirmButton = {
                    when {
                        running -> Button(onClick = { vm.stopBackup(); close() }) { Text("Stop backup") }
                        d.ready -> Button(onClick = { vm.ejectNow(d.drive) }) { Text("Eject") }
                        else -> Column(horizontalAlignment = Alignment.End) {
                            Button(onClick = { vm.dialog = Dialog.EjectSetup }) { Text("Set up one-tap Eject") }
                            TextButton(onClick = openSettings) { Text("Open storage settings") }
                        }
                    }
                },
                dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
            )
        }

        is Dialog.EjectManually -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Eject ${d.drive.label} in Android") },
            text = {
                Text(
                    (d.tip?.let { "$it\n\n" } ?: "") +
                        "The drive is still mounted, so don't unplug it yet. Tap \"Open storage settings\", choose the drive and tap Unmount (or Eject). Then you can unplug it.",
                )
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (d.offerSetup) Button(onClick = { vm.dialog = Dialog.EjectSetup }) { Text("Set up one-tap Eject") }
                    val open = {
                        close()
                        for (intent in vm.ejectIntents()) {
                            try { context.startActivity(intent); break } catch (_: Exception) { }
                        }
                    }
                    if (d.offerSetup) TextButton(onClick = open) { Text("Open storage settings") }
                    else Button(onClick = open) { Text("Open storage settings") }
                    if (d.offerShizuku) TextButton(onClick = { close(); runCatching { context.startActivity(vm.shizukuIntent()) } }) { Text("Open Shizuku") }
                }
            },
            dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        )

        Dialog.EjectSetup -> EjectSetupDialog(vm, close)

        Dialog.NewFolder -> {
            var name by remember { mutableStateOf("Photo backup") }
            AlertDialog(
                onDismissRequest = close,
                title = { Text("New folder") },
                text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Folder name") }) },
                confirmButton = {
                    Button(enabled = name.isNotBlank() && !name.contains('/'), onClick = { vm.newFolder(name) }) { Text("Create") }
                },
                dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
            )
        }

        is Dialog.Message -> AlertDialog(
            onDismissRequest = close,
            title = { Text(d.title) },
            text = { Text(d.text) },
            confirmButton = { Button(onClick = close) { Text("OK") } },
        )
    }
}

/** "Gallery scan complete" chooser, styled like the design mock-up. */
@Composable
private fun SelectionChoiceDialog(vm: AppViewModel, close: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = close) {
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
        Column(
            Modifier.fillMaxWidth().clip(shape).background(Palette.Card)
                .border(1.dp, Palette.Border, shape).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(44.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(Color(0xFF1C2A44)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.ImageSearch, null, tint = Palette.Accent) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Samsung Gallery Scan Complete", color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("${vm.photos.size} photos found in Samsung Gallery internal storage", color = Palette.Accent, fontSize = 13.sp)
                }
                Icon(
                    Icons.Filled.Close, "Close", tint = Palette.TextDim,
                    modifier = Modifier.size(22.dp).clip(CircleShape).clickable(onClick = close),
                )
            }
            Text(
                "Detected local photos in ${deviceName()} Gallery: ${vm.albums.size} albums, ${formatBytes(vm.photos.sumOf { it.size })} (Google Photos untouched). How would you like to select photos for backup?",
                color = Palette.TextDim, fontSize = 14.sp,
            )
            ChoiceCard(Icons.Filled.DoneAll, "Select All Photos", "Queue every photo and keep the album folders", primary = true) { vm.chooseAll() }
            ChoiceCard(Icons.Filled.GridView, "Select Photos Manually", "Pick individual photos from the gallery grid") { vm.choosePhotos() }
            ChoiceCard(Icons.Filled.FolderSpecial, "Select Libraries (Albums)", "Choose whole Gallery folders (Camera, Screenshots, …)", iconTint = Palette.Green) { vm.chooseAlbums() }
            Box(
                Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).background(Palette.CardHi)
                    .clickable(onClick = close).padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Dismiss", color = Palette.Text, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun ChoiceCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    primary: Boolean = false,
    iconTint: Color = Color.White,
    onClick: () -> Unit,
) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (primary) Palette.Primary else Palette.CardHi)
            .border(1.dp, if (primary) Palette.Primary else Palette.Border, shape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (primary) Color.White else iconTint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(subtitle, color = if (primary) Color.White.copy(alpha = 0.85f) else Palette.TextDim, fontSize = 12.sp)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = if (primary) Color.White else Palette.TextDim)
    }
}
