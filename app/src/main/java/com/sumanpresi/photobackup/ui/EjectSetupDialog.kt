package com.sumanpresi.photobackup.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sumanpresi.photobackup.data.eject.PairingNotification.Status

/**
 * One-time setup of one-tap Eject: pair the app with Android's Wireless debugging. After that the
 * app ejects drives itself, with no other app and nothing to start after a restart.
 */
@Composable
internal fun EjectSetupDialog(vm: AppViewModel, close: () -> Unit) {
    val context = LocalContext.current
    val status by com.sumanpresi.photobackup.data.eject.PairingNotification.status.collectAsState()
    var notified by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    val devOn = remember { vm.developerOptionsOn() }
    LaunchedEffect(Unit) { notified = vm.startEjectSetup() }
    val finish = { vm.endEjectSetup(); close() }

    AlertDialog(
        onDismissRequest = finish,
        title = { Text(if (status == Status.Done) "One-tap Eject is ready" else "Set up one-tap Eject") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (val st = status) {
                    Status.Done -> Text(
                        "From now on, Eject unmounts drives right from the app. It switches Wireless debugging on for a moment and off again, so Wi-Fi must be connected.\n\n" +
                            "The first time on a new Wi-Fi network, Android may ask \"Allow wireless debugging on this network?\". Tap Always allow.",
                    )
                    else -> {
                        Text(
                            "Android lets only the system unmount drives. Its Wireless debugging lends that right to apps you pair with it, " +
                                "so this app can eject drives itself. You pair once; it keeps working after restarts. Wi-Fi must be on.",
                        )
                        if (!devOn) Text(
                            "1. Turn on Developer options: Settings → About phone → Software information → tap Build number 7 times.",
                        )
                        Text(
                            (if (devOn) "1" else "2") + ". Tap \"Open Wireless debugging\", turn Wireless debugging on, then tap \"Pair device with pairing code\".",
                        )
                        Text(
                            (if (devOn) "2" else "3") + ". Enter the 6-digit code Android shows. Android's pairing window closes when you leave it, so either " +
                                (if (notified) "pull down the notification \"Pair Files & Images Backup\" and tap \"Enter pairing code\", or " else "") +
                                "open this app next to Settings (split screen) and type it below.",
                        )
                        OutlinedTextField(
                            code, { v -> code = v.filter { it.isDigit() }.take(6) },
                            singleLine = true, label = { Text("Pairing code") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        )
                        when (st) {
                            Status.Pairing -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text("Pairing…")
                            }
                            is Status.Failed -> Text(st.message, color = Palette.Amber)
                            else -> Unit
                        }
                        Text(
                            "This uses the internet permission only to talk to the phone itself. Nothing leaves the phone.",
                            color = Palette.TextDim,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (status == Status.Done) Button(onClick = finish) { Text("Done") }
            else Column(horizontalAlignment = Alignment.End) {
                Button(onClick = {
                    for (intent in vm.wirelessDebuggingIntents()) {
                        try { context.startActivity(intent); break } catch (_: Exception) { }
                    }
                }) { Text("Open Wireless debugging") }
                TextButton(enabled = code.length == 6 && status != Status.Pairing, onClick = { vm.pairEject(code) }) { Text("Pair") }
            }
        },
        dismissButton = { if (status != Status.Done) TextButton(onClick = finish) { Text("Cancel") } },
    )
}
