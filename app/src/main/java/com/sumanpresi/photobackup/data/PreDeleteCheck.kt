package com.sumanpresi.photobackup.data

import kotlinx.coroutines.CancellationException

/**
 * The last check before photos are removed from the phone. A photo passes only if:
 *  - the drive's record knows it (by folder, name and size),
 *  - the copy named in that record is still on the drive with the recorded size, and
 *  - the copy AND the phone's photo both still have the recorded SHA-256 fingerprint.
 * Anything that fails, or that cannot be read, stays on the phone.
 *
 * It only decides. Reading the drive and the phone is done by [Source], so the rules can be
 * tested without a phone (see PreDeleteCheckTest).
 */
object PreDeleteCheck {

    /** A photo the user wants to remove from the phone. [key] is [backupKey] of the photo. */
    data class Candidate(val id: Long, val key: String)

    /** A file on the drive: its size, and a way to read its fingerprint (slow, so only when needed). */
    class DriveCopy(val size: Long, val sha256: suspend () -> String?)

    interface Source {
        /** The drive's backup record (BackupIndex), newest record per key. */
        suspend fun records(): Map<String, BackupIndex.Record>

        /** The file at [dest] (relative to the drive folder the app was given), or null if missing. */
        suspend fun driveCopy(dest: String): DriveCopy?

        /** Fingerprint of the photo on the phone, or null if it cannot be read. */
        suspend fun phoneSha256(id: Long): String?
    }

    /** The ids that passed, in the order given. Each photo is checked once even if listed twice. */
    suspend fun verified(
        candidates: List<Candidate>,
        source: Source,
        onProgress: suspend (checked: Int, total: Int) -> Unit = { _, _ -> },
    ): List<Long> {
        val unique = candidates.distinctBy { it.id }
        val records = source.records()
        val ok = ArrayList<Long>()
        unique.forEachIndexed { i, c ->
            onProgress(i + 1, unique.size)
            val passed = try {
                passes(c, records, source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: StallGuard.DriveStalled) {
                // A drive that stops answering ends the whole check: nothing is deleted.
                throw e
            } catch (e: Exception) {
                false
            }
            if (passed) ok += c.id
        }
        return ok
    }

    private suspend fun passes(c: Candidate, records: Map<String, BackupIndex.Record>, source: Source): Boolean {
        val rec = records[c.key] ?: return false
        val copy = source.driveCopy(rec.dest) ?: return false
        if (copy.size != rec.size) return false
        return Verification.isVerifiedCopy(
            recordSha = rec.sha256,
            recordSize = rec.size,
            phoneSha = source.phoneSha256(c.id),
            driveSha = copy.sha256(),
            driveSize = copy.size,
        )
    }
}
