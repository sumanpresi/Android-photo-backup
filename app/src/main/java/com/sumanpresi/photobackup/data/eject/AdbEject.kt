package com.sumanpresi.photobackup.data.eject

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.LocalServices
import io.github.muntashirakon.adb.android.AdbMdns
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.net.InetAddress
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Ejects drives without Shizuku, through the phone's own ADB service (Developer options →
 * Wireless debugging), which has the shell's right to unmount storage.
 *
 * Set up once ([pair]): the user turns on Wireless debugging, taps "Pair device with pairing
 * code" and enters the code in this app. Android then trusts this app's key for good, and the app
 * uses that first connection to give itself WRITE_SECURE_SETTINGS, the right to switch Wireless
 * debugging on and off. That right and the pairing both survive restarts.
 *
 * Each eject ([unmount]): switch Wireless debugging on (if it was off), connect, run "sync" and
 * "sm unmount" (see [SmUnmount]), then switch it back off. Needs Wi-Fi: Android only runs Wireless
 * debugging on a Wi-Fi network. The connection only ever goes to this phone's own ADB service.
 */
object AdbEject {
    const val OK = "ok"
    /** Not set up yet (never paired, or the pairing was removed in Wireless debugging). */
    const val NOT_SET_UP = "adb-not-set-up"
    /** Wireless debugging needs a Wi-Fi connection. */
    const val NO_WIFI = "adb-no-wifi"
    /** Wireless debugging did not come up (for example Developer options were turned off). */
    const val NOT_REACHABLE = "adb-not-reachable"

    private const val PREFS = "adb_eject"
    private const val KEY_PAIRED = "paired"
    private const val WRITE_SECURE_SETTINGS = "android.permission.WRITE_SECURE_SETTINGS"
    private const val ADB_WIFI_ENABLED = "adb_wifi_enabled"
    private const val FIND_MS = 15_000L

    private val lock = Any()

    /** True once pairing worked and the app may switch Wireless debugging on and off itself. */
    fun isSetUp(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_PAIRED, false) && canToggle(ctx)

    /** True when Developer options are on (Wireless debugging lives there). */
    fun developerOptionsOn(ctx: Context): Boolean =
        Settings.Global.getInt(ctx.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

    fun onWifi(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        return cm.allNetworks.any { n ->
            cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }

    private fun canToggle(ctx: Context): Boolean =
        ctx.checkSelfPermission(WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /**
     * One-time setup. Blocks (call off the main thread). Finds the pairing service that Android
     * shows while "Pair device with pairing code" is open, pairs with [code], connects, and gives the
     * app the right to switch Wireless debugging. Returns null on success, else why it failed.
     */
    fun pair(ctx: Context, code: String): String? = synchronized(lock) {
        val digits = code.filter { it.isDigit() }
        if (digits.length != 6) return "The pairing code has 6 digits."
        val app = ctx.applicationContext
        val (host, port) = find(app, AdbMdns.SERVICE_TYPE_TLS_PAIRING)
            ?: return "The app could not find Android's pairing screen. Keep \"Pair device with pairing code\" open while you enter the code, and make sure Wi-Fi is on."
        val mgr = Manager(app)
        try {
            val paired = runCatching { mgr.pair(host.hostAddress!!, port, digits) }
            if (paired.getOrNull() != true) {
                return "Pairing failed. Check the code (it changes each time the pairing screen opens) and try again."
            }
            // Wireless debugging is on now (the user just paired), so the first connection works.
            val granted = runCatching {
                connect(mgr, app)
                shell(mgr, "pm grant ${app.packageName} $WRITE_SECURE_SETTINGS")
                canToggle(app)
            }.getOrDefault(false)
            if (!granted) return "Paired, but the app could not finish the setup. Try again."
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_PAIRED, true).apply()
            return null
        } finally {
            runCatching { mgr.close() }
        }
    }

    /** Forgets the setup (the app asks to pair again next time). */
    fun reset(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_PAIRED, false).apply()
    }

    /**
     * Unmounts the drive [uuid]. Blocks (call off the main thread) for up to about half a minute.
     * Answers "ok", "notfound", "failed:<why>", [NOT_SET_UP], [NO_WIFI] or [NOT_REACHABLE].
     */
    fun unmount(ctx: Context, uuid: String): String = synchronized(lock) {
        val app = ctx.applicationContext
        if (!isSetUp(app)) return NOT_SET_UP
        if (!onWifi(app)) return NO_WIFI
        val cr = app.contentResolver
        val wasOn = Settings.Global.getInt(cr, ADB_WIFI_ENABLED, 0) == 1
        val mgr = Manager(app)
        try {
            if (!wasOn) {
                if (!developerOptionsOn(app)) return NOT_REACHABLE
                if (!runCatching { Settings.Global.putInt(cr, ADB_WIFI_ENABLED, 1) }.getOrDefault(false)) return NOT_REACHABLE
            }
            val connected = runCatching { connect(mgr, app) }
            connected.exceptionOrNull()?.let { e ->
                return if (e is io.github.muntashirakon.adb.AdbPairingRequiredException ||
                    e is io.github.muntashirakon.adb.AdbAuthenticationFailedException
                ) {
                    reset(app) // Android no longer trusts the app's key (pairing removed)
                    NOT_SET_UP
                } else NOT_REACHABLE
            }
            shell(mgr, "sync")
            return SmUnmount.unmount(uuid, run = { shell(mgr, it) })
        } catch (e: Exception) {
            return "failed:" + (e.message ?: e.javaClass.simpleName).take(120)
        } finally {
            runCatching { mgr.close() }
            if (!wasOn) runCatching { Settings.Global.putInt(cr, ADB_WIFI_ENABLED, 0) }
        }
    }

    /** Connects to this phone's ADB service, waiting for Wireless debugging to come up. */
    private fun connect(mgr: Manager, ctx: Context) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(FIND_MS)
        var last: Exception? = null
        while (System.nanoTime() < deadline) {
            val found = find(ctx, AdbMdns.SERVICE_TYPE_TLS_CONNECT, timeoutMs = 4_000)
            if (found != null) {
                try {
                    if (mgr.connect(found.first.hostAddress!!, found.second)) return
                } catch (e: io.github.muntashirakon.adb.AdbPairingRequiredException) {
                    throw e
                } catch (e: io.github.muntashirakon.adb.AdbAuthenticationFailedException) {
                    throw e
                } catch (e: Exception) {
                    last = e
                }
            }
            Thread.sleep(500)
        }
        throw last ?: java.io.IOException("Wireless debugging did not start")
    }

    /** Runs one shell command line through ADB and returns what it printed. */
    private fun shell(mgr: Manager, line: String): String {
        val stream = mgr.openStream(LocalServices.SHELL, line)
        stream.use { s ->
            s.openInputStream().use { input ->
                return input.readBytes().toString(Charsets.UTF_8)
            }
        }
    }

    /** Finds an ADB service of [type] on this phone (libadb only reports this phone's own addresses). */
    private fun find(ctx: Context, type: String, timeoutMs: Long = FIND_MS): Pair<InetAddress, Int>? {
        val result = AtomicReference<Pair<InetAddress, Int>?>(null)
        val found = CountDownLatch(1)
        val mdns = AdbMdns(ctx, type) { host, port ->
            if (host != null && port > 0 && result.compareAndSet(null, host to port)) found.countDown()
        }
        mdns.start()
        try {
            found.await(timeoutMs, TimeUnit.MILLISECONDS)
        } finally {
            mdns.stop()
        }
        return result.get()
    }

    /** The app's ADB identity: an RSA key and certificate kept in its private storage. */
    private class Manager(ctx: Context) : AbsAdbConnectionManager() {
        private val key: PrivateKey
        private val cert: Certificate

        init {
            api = android.os.Build.VERSION.SDK_INT
            setTimeout(10, TimeUnit.SECONDS)
            val dir = File(ctx.noBackupFilesDir, "adb").apply { mkdirs() }
            val keyFile = File(dir, "key.pk8")
            val certFile = File(dir, "cert.der")
            val loaded = runCatching {
                KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes())) to
                    certFile.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
            }.getOrNull()
            if (loaded != null) {
                key = loaded.first
                cert = loaded.second
            } else {
                val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
                val name = X500Name("CN=Files and Images Backup")
                val now = System.currentTimeMillis()
                val holder = JcaX509v3CertificateBuilder(
                    name, BigInteger.valueOf(now), Date(now - 86_400_000L), Date(now + 30L * 365 * 86_400_000L), name, kp.public,
                ).build(JcaContentSignerBuilder("SHA256withRSA").build(kp.private))
                key = kp.private
                cert = JcaX509CertificateConverter().getCertificate(holder)
                File(dir, "key.pk8.tmp").apply { writeBytes(key.encoded) }.renameTo(keyFile)
                File(dir, "cert.der.tmp").apply { writeBytes(cert.encoded) }.renameTo(certFile)
            }
        }

        override fun getPrivateKey(): PrivateKey = key
        override fun getCertificate(): Certificate = cert
        override fun getDeviceName(): String = "files-images-backup"
    }

    /** A short line explaining an answer of [unmount] (null: nothing to add). */
    fun tipFor(reason: String): String? = when (reason) {
        NOT_SET_UP -> "One-tap Eject isn't set up yet. Set it up once (about a minute) and the app ejects drives itself, even after a restart."
        NO_WIFI -> "One-tap Eject needs Wi-Fi: Android only runs Wireless debugging on a Wi-Fi network. Connect to Wi-Fi and try again."
        NOT_REACHABLE -> "Wireless debugging didn't start. Check that Developer options are still on, then try again."
        else -> null
    }

    /** Is [reason] one of this class's own answers (as opposed to the result of sm unmount)? */
    fun isSetupProblem(reason: String): Boolean = reason == NOT_SET_UP || reason == NO_WIFI || reason == NOT_REACHABLE
}
