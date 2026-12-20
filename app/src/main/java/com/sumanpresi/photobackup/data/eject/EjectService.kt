package com.sumanpresi.photobackup.data.eject

import android.os.Binder
import android.os.Parcel
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku (with the same rights as ADB's shell, which may unmount storage), not in this app.
 * It unmounts one USB drive or SD card with Android's own "sm unmount" command. Shizuku starts it on
 * request; the app stops it again right after. Ported from FoldDesk OS (androidintegration/eject).
 *
 * Shizuku creates this class by name, so it keeps a no-argument constructor and is kept by R8.
 */
class EjectService : Binder() {

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == DESTROY) {
            exitProcess(0)
        }
        if (code == UNMOUNT) {
            data.enforceInterface(DESCRIPTOR)
            val uuid = data.readString()
            val result = try {
                unmount(uuid)
            } catch (e: Throwable) {
                "failed:" + e.javaClass.simpleName
            }
            reply?.writeNoException()
            reply?.writeString(result)
            return true
        }
        return super.onTransact(code, data, reply, flags)
    }

    companion object {
        const val DESCRIPTOR = "com.sumanpresi.photobackup.data.eject.EjectService"
        const val UNMOUNT = 1
        /** Shizuku's "destroy" transaction code for user services. */
        const val DESTROY = 16777115

        /** "ok" when the drive is unmounted, else "notfound" or "failed:<why>". */
        fun unmount(uuid: String?): String {
            val id = SmVolumes.findId(run("sm", "list-volumes", "public"), uuid) ?: return "notfound"
            val out = run("sm", "unmount", id)
            repeat(20) { // Android unmounts in the background: check for up to 10 s
                if (SmVolumes.isOff(SmVolumes.stateOf(run("sm", "list-volumes", "public"), id))) return "ok"
                Thread.sleep(500)
            }
            val why = out.trim()
            return "failed:" + when {
                why.isEmpty() -> "still mounted"
                why.length > 120 -> why.substring(0, 120)
                else -> why
            }
        }

        private fun run(vararg cmd: String): String {
            val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
            val text = p.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            if (!p.waitFor(60, TimeUnit.SECONDS)) {
                p.destroy()
                throw IllegalStateException("timed out")
            }
            return text
        }
    }
}
