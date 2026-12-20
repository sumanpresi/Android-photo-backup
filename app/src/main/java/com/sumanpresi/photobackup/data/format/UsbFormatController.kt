package com.sumanpresi.photobackup.data.format

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.sumanpresi.photobackup.data.ActivityLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** Drives the in-app "Format" flow: USB permission, final confirmation, formatting, result. */
class UsbFormatController(private val context: Context, private val scope: CoroutineScope) {

    sealed interface State {
        data object Idle : State
        /**
         * Android still has the drive mounted. The user is asked to eject it in Android's storage
         * settings first, so no app is still reading or writing it when the format takes it over.
         * [stillMounted] is true after "I've ejected it" was tapped but the drive is still mounted.
         */
        data class EjectFirst(val request: Request, val stillMounted: Boolean) : State
        data class PickDevice(val devices: List<UsbDevice>, val request: Request) : State
        data class Confirm(val device: UsbDevice, val request: Request) : State
        data class Running(val progress: Float, val text: String, val request: Request, val canStop: Boolean) : State
        data class Done(val result: FormatResult, val deviceName: String) : State
        data class Failed(val message: String) : State
    }

    data class Request(
        val fs: FsKind,
        val label: String,
        val quick: Boolean,
        /** Size Android reported for the mounted drive, used to check we have the right device. */
        val expectedBytes: Long?,
        val driveLabel: String,
        /** Android's id for the mounted drive (StorageVolume uuid), to check that it was ejected. */
        val volumeUuid: String? = null,
        /** True once the user chose to format without ejecting first (after a clear warning). */
        val skipEject: Boolean = false,
    )

    var state by mutableStateOf<State>(State.Idle); private set
    @Volatile private var stopRequested = false
    private var job: Job? = null
    private val usb get() = context.getSystemService(Context.USB_SERVICE) as UsbManager

    fun hasUsbDrive(): Boolean = UsbMassStorage.massStorageDevices(usb).isNotEmpty()

    fun start(request: Request) {
        if (!request.skipEject && inUseReason(request, includeBackup = false) != null) {
            state = State.EjectFirst(request, stillMounted = false)
            return
        }
        val devices = UsbMassStorage.massStorageDevices(usb)
        state = when (devices.size) {
            0 -> State.Failed("No USB drive found. Drives in a memory-card slot inside the phone can't be formatted by apps; use the phone's storage settings for those.")
            1 -> { askPermission(devices[0], request); return }
            else -> State.PickDevice(devices, request)
        }
    }

    fun pick(device: UsbDevice, request: Request) = askPermission(device, request)

    /** "I've ejected it": go on only if Android really no longer has the drive mounted. */
    fun continueAfterEject(request: Request) {
        if (inUseReason(request, includeBackup = false) != null) state = State.EjectFirst(request, stillMounted = true)
        else start(request)
    }

    /** The user read the warning and wants to format without ejecting. */
    fun formatWithoutEjecting(request: Request) = start(request.copy(skipEject = true))

    /** Why the drive of [request] must not be taken over now (see [DriveInUse]), or null. */
    private fun inUseReason(request: Request, includeBackup: Boolean = true): String? {
        val sm = context.getSystemService(android.os.storage.StorageManager::class.java)
        val volumes = sm?.storageVolumes.orEmpty().map {
            DriveInUse.Volume(it.uuid, it.isRemovable, it.state == android.os.Environment.MEDIA_MOUNTED)
        }
        val backup = includeBackup &&
            com.sumanpresi.photobackup.backup.BackupBus.progress.value.state == com.sumanpresi.photobackup.backup.BackupState.RUNNING
        // "Format without ejecting" (chosen after a warning) skips only the mount check, never the backup check.
        val visible = if (request.skipEject) volumes.map { it.copy(mounted = false) } else volumes
        return DriveInUse.reason(visible, request.volumeUuid, request.driveLabel, backup)
    }

    private fun askPermission(device: UsbDevice, request: Request) {
        scope.launch {
            val granted = usb.hasPermission(device) || requestPermission(device)
            state = if (granted) State.Confirm(device, request)
            else State.Failed("USB access was not allowed, so nothing was changed. Tap Format again and choose Allow (or OK) when Android asks.")
        }
    }

    private suspend fun requestPermission(device: UsbDevice): Boolean = suspendCancellableCoroutine { cont ->
        val action = context.packageName + ".USB_PERMISSION"
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                try { context.unregisterReceiver(this) } catch (_: Exception) { }
                if (cont.isActive) cont.resume(usb.hasPermission(device))
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        cont.invokeOnCancellation { try { context.unregisterReceiver(receiver) } catch (_: Exception) { } }
        val pi = PendingIntent.getBroadcast(
            context, 0, Intent(action).setPackage(context.packageName),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        usb.requestPermission(device, pi)
    }

    /** The user confirmed the final "Erase" step. */
    fun format(device: UsbDevice, request: Request) {
        stopRequested = false
        state = State.Running(0f, "Connecting to the drive…", request, canStop = false)
        val name = UsbMassStorage.displayName(device)
        job = scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    // The in-use check runs inside open(), immediately before the drive is taken from Android.
                    UsbMassStorage.open(usb, device, checkNotInUse = {
                        inUseReason(request)?.let { throw DriveInUse.InUseException(it) }
                    }).use { dev ->
                        if (dev.writeProtected) throw FormatException("The drive is write-protected. Slide its lock switch off and try again.")
                        val expected = request.expectedBytes
                        if (expected != null && expected > 0 && dev.capacityBytes < expected) {
                            throw FormatException(
                                "This USB device (${formatSize(dev.capacityBytes)}) does not match ${request.driveLabel} (${formatSize(expected)}), " +
                                    "so nothing was erased. Unplug other USB drives and try again.",
                            )
                        }
                        DiskFormatter.format(
                            dev, request.fs, request.label, request.quick,
                            onProgress = { p, text -> state = State.Running(p, text, request, canStop = !request.quick && p < 0.92f) },
                            cancelled = { stopRequested },
                        )
                    }
                }
            }
            r.onSuccess {
                ActivityLog.add(context, ActivityLog.Level.OK, "Formatted $name as ${it.fs.title} \"${it.label}\"" + if (it.stoppedEarly) " (wipe stopped early)" else "")
                state = State.Done(it, name)
            }.onFailure {
                if (it is DriveInUse.InUseException) {
                    // Refused before anything was claimed or written: the drive is untouched.
                    ActivityLog.add(context, ActivityLog.Level.INFO, "Format of $name not started: ${it.message}")
                    state = if (inUseReason(request, includeBackup = false) != null) State.EjectFirst(request, stillMounted = true)
                    else State.Failed(it.message ?: "The drive is in use.")
                    return@launch
                }
                ActivityLog.add(context, ActivityLog.Level.WARN, "Format of $name failed: ${it.message}")
                state = State.Failed((it.message ?: "Formatting failed.") + "\n\nUnplug the drive, plug it back in and try again.")
            }
        }
    }

    fun stop() { stopRequested = true }

    fun dismiss() {
        if (state is State.Running) return
        state = State.Idle
    }

    private fun formatSize(b: Long) = com.sumanpresi.photobackup.util.formatBytes(b)
}
