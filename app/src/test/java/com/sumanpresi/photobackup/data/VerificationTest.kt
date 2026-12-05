package com.sumanpresi.photobackup.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class VerificationTest {
    private val abc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val other = "0".repeat(64)

    @Test fun sha256MatchesKnownValue() = assertEquals(abc, Verification.sha256(ByteArrayInputStream("abc".toByteArray())))

    @Test fun sha256OfLargeStreamReadsEverything() {
        val data = ByteArray(1_000_000) { (it % 251).toByte() }
        var seen = 0
        Verification.sha256(ByteArrayInputStream(data)) { seen += it }
        assertEquals(data.size, seen)
    }

    @Test fun verifiedWhenEverythingMatches() = assertTrue(Verification.isVerifiedCopy(abc, 3, abc, abc, 3))

    @Test fun hashCaseDoesNotMatter() = assertTrue(Verification.isVerifiedCopy(abc.uppercase(), 3, abc, abc, 3))

    @Test fun sameNameAndSizeIsNotEnough() {
        // Copy on the drive was changed or damaged (same size, different content).
        assertFalse(Verification.isVerifiedCopy(abc, 3, abc, other, 3))
    }

    @Test fun phonePhotoChangedSinceBackup() = assertFalse(Verification.isVerifiedCopy(abc, 3, other, abc, 3))

    @Test fun sizeMismatchFails() = assertFalse(Verification.isVerifiedCopy(abc, 3, abc, abc, 4))

    @Test fun missingCopyFails() = assertFalse(Verification.isVerifiedCopy(abc, 3, abc, null, null))

    @Test fun unreadableFilesFail() {
        assertFalse(Verification.isVerifiedCopy(abc, 3, null, abc, 3))
        assertFalse(Verification.isVerifiedCopy(abc, 3, abc, null, 3))
    }

    @Test fun recordWithoutProperHashFails() {
        assertFalse(Verification.isVerifiedCopy("", 3, "", "", 3))
        assertFalse(Verification.isVerifiedCopy(null, 3, null, null, 3))
        assertFalse(Verification.isVerifiedCopy("abc", 3, "abc", "abc", 3))
    }
}
