package com.sumanpresi.photobackup.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
            Screen.Home -> HomeScreen(vm, onAllowAll = { permLauncher.launch(permissions) })
            Screen.SelectPhotos -> SelectPhotosScreen(vm)
            Screen.SelectAlbums -> SelectAlbumsScreen(vm)
            is Screen.ChooseDrive -> ChooseDriveScreen(vm, s.forBackup)
            is Screen.Browse -> BrowseScreen(vm, s.forBackup)
            Screen.Progress -> ProgressScreen(vm)
            is Screen.Viewer -> ViewerScreen(vm, s.startIndex)
            is Screen.Editor -> EditorScreen(vm, s.entry)
        }
    }

    Dialogs(vm)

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
            Text("photo-backup", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.padding(8.dp))
            Text(
                "To back up your photos, allow access to the photos on this phone. " +
                    "Please also allow \"location in photos\" so the GPS position of each picture is kept in the backup, " +
                    "and notifications so you can follow the backup while using other apps.\n\n" +
                    "The app only reads the photo files stored on your phone. It never opens or changes Google Photos.",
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

        Dialog.SelectionChoice -> AlertDialog(
            onDismissRequest = close,
            icon = { Icon(Icons.Filled.PhotoLibrary, null) },
            title = { Text("${vm.photos.size} photos found") },
            text = { Text("They are in ${vm.albums.size} albums on this phone (${formatBytes(vm.photos.sumOf { it.size })}). Which photos do you want to back up?") },
            confirmButton = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.chooseAll() }, Modifier.fillMaxWidth()) { Text("Select all photos") }
                    FilledTonalButton(onClick = { vm.choosePhotos() }, Modifier.fillMaxWidth()) { Text("Let me pick photos") }
                    FilledTonalButton(onClick = { vm.chooseAlbums() }, Modifier.fillMaxWidth()) { Text("Select albums") }
                    TextButton(onClick = close, Modifier.fillMaxWidth()) { Text("Dismiss") }
                }
            },
        )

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
                    "This drive already holds ${d.photos} photos backed up by photo-backup" +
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
                    "${d.ids.size} photos are verified on the drive (checksum-checked copies). " +
                        "Do you want to remove them from the phone's Gallery to free up space?\n\n" +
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

        Dialog.Eject -> {
            val running = vm.workRunning || vm.progress.value.state == BackupState.RUNNING
            AlertDialog(
                onDismissRequest = close,
                title = { Text("Eject drive") },
                text = {
                    Text(
                        if (running) "A backup is still running. Stop it (or let it finish) before ejecting, otherwise the photo being copied right now will be copied again next time."
                        else "Every backed-up photo has already been written and synced to the drive, so it is safe.\n\n" +
                            "Android only lets the system itself unmount drives, not other apps. Tap \"Open storage settings\", " +
                            "choose your USB drive or SD card and tap Unmount (or Eject). Then you can unplug it.",
                    )
                },
                confirmButton = {
                    if (!running) Button(onClick = {
                        close()
                        for (intent in vm.ejectIntents()) {
                            try { context.startActivity(intent); break } catch (_: Exception) { }
                        }
                    }) { Text("Open storage settings") }
                    else Button(onClick = { vm.stopBackup(); close() }) { Text("Stop backup") }
                },
                dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
            )
        }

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
