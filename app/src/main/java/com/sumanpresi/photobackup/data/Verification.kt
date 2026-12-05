package com.sumanpresi.photobackup.data

import java.io.InputStream
import java.security.MessageDigest

/** SHA-256 "fingerprint" helpers and the rules for when a photo counts as safely backed up. */
object Verification {

    /** Reads the whole stream and returns its SHA-256 as 64 lowercase hex characters. */
    fun sha256(input: InputStream, onChunk: (Int) -> Unit = {}): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(256 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
            onChunk(n)
        }
        return md.digest().toHex()
    }

    fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    /**
     * A photo may be skipped ("already backed up") or deleted from the phone ONLY if all of these hold:
     *  - the drive's record has a fingerprint,
     *  - the copy on the drive still has the recorded size and the recorded fingerprint, and
     *  - the photo on the phone has that same fingerprint (so it is the very same picture).
     * Matching names and sizes alone are never enough.
     */
    fun isVerifiedCopy(
        recordSha: String?,
        recordSize: Long,
        phoneSha: String?,
        driveSha: String?,
        driveSize: Long?,
    ): Boolean {
        if (recordSha.isNullOrBlank() || recordSha.length != 64) return false
        if (driveSize == null || driveSize != recordSize) return false
        return phoneSha.equals(recordSha, ignoreCase = true) && driveSha.equals(recordSha, ignoreCase = true)
    }
}
