package com.sumanpresi.photobackup.data.eject

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.sumanpresi.photobackup.R
import com.sumanpresi.photobackup.data.ActivityLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.concurrent.thread

/**
 * Lets the user type the Wireless debugging pairing code without leaving Android's pairing screen
 * (which closes, and with it the pairing, as soon as Settings goes to the background): a
 * notification with a reply field, like Shizuku uses.
 */
object PairingNotification {
    private const val CHANNEL = "adb_pairing"
    private const val ID = 8090
    private const val KEY_CODE = "code"
    private const val ACTION = "com.sumanpresi.photobackup.PAIR_CODE"

    /** Where the setup stands, shown in the app's setup dialog too. */
    sealed interface Status {
        data object Idle : Status
        data object Pairing : Status
        data object Done : Status
        data class Failed(val message: String) : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status

    fun resetStatus() { _status.value = Status.Idle }

    /** Shows the "Enter pairing code" notification. False if notifications aren't allowed. */
    fun show(ctx: Context): Boolean {
        if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "One-tap Eject setup", NotificationManager.IMPORTANCE_HIGH))
        val reply = PendingIntent.getBroadcast(
            ctx, 0, Intent(ACTION).setClass(ctx, Receiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val action = NotificationCompat.Action.Builder(0, "Enter pairing code", reply)
            .addRemoteInput(RemoteInput.Builder(KEY_CODE).setLabel("6-digit pairing code").build())
            .build()
        post(
            ctx,
            NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_backup)
                .setContentTitle("Pair Files & Images Backup")
                .setContentText("In Wireless debugging, tap \"Pair device with pairing code\", then enter the code here.")
                .setStyle(NotificationCompat.BigTextStyle().bigText("In Wireless debugging, tap \"Pair device with pairing code\", then tap \"Enter pairing code\" here and type the 6 digits Android shows."))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setOngoing(true)
                .addAction(action),
        )
        return true
    }

    fun cancel(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(ID)

    /** Pairs with [code] on a background thread, reporting through [status] (and the notification). */
    fun pairInBackground(ctx: Context, code: String, onDone: (() -> Unit)? = null) {
        val app = ctx.applicationContext
        if (_status.value == Status.Pairing) { onDone?.invoke(); return }
        _status.value = Status.Pairing
        thread(name = "adb-pairing") {
            val error = runCatching { AdbEject.pair(app, code) }.getOrElse { "Pairing failed (${it.message ?: it.javaClass.simpleName})." }
            _status.value = if (error == null) Status.Done else Status.Failed(error)
            if (error == null) ActivityLog.add(app, ActivityLog.Level.OK, "One-tap Eject set up (paired with Wireless debugging)")
            else ActivityLog.add(app, ActivityLog.Level.WARN, "One-tap Eject setup failed: $error")
            showResult(app, error)
            onDone?.invoke()
        }
    }

    private fun showResult(ctx: Context, error: String?) {
        if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        if (error == null) {
            post(
                ctx,
                NotificationCompat.Builder(ctx, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_backup)
                    .setContentTitle("One-tap Eject is ready")
                    .setContentText("You can go back to the app. Wireless debugging can be left off.")
                    .setAutoCancel(true),
            )
        } else {
            post(
                ctx,
                NotificationCompat.Builder(ctx, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_backup)
                    .setContentTitle("Pairing didn't work")
                    .setContentText(error)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(error))
                    .setOngoing(true)
                    .addAction( // keep the reply field, so the user can try again
                        NotificationCompat.Action.Builder(
                            0, "Enter pairing code",
                            PendingIntent.getBroadcast(
                                ctx, 0, Intent(ACTION).setClass(ctx, Receiver::class.java),
                                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                            ),
                        ).addRemoteInput(RemoteInput.Builder(KEY_CODE).setLabel("6-digit pairing code").build()).build(),
                    ),
            )
        }
    }

    @Suppress("MissingPermission") // checked by the callers
    private fun post(ctx: Context, b: NotificationCompat.Builder) {
        runCatching { NotificationManagerCompat.from(ctx).notify(ID, b.build()) }
    }

    /** Receives the code typed into the notification. */
    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString() ?: return
            val pending = goAsync()
            post(
                context,
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_backup)
                    .setContentTitle("Pairing…")
                    .setOngoing(true),
            )
            pairInBackground(context, code) { pending.finish() }
        }
    }
}
