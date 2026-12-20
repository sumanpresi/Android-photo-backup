package com.sumanpresi.photobackup.data.format

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferCompleteTest {
    @Test fun allBytesMovedAndNothingLeftIsComplete() {
        assertTrue(UsbMassStorage.isComplete(65536, 65536, 0))
    }

    @Test fun aDataPhaseThatBrokeOffIsAFailure() {
        assertFalse(UsbMassStorage.isComplete(65536, 16384, 0))
        assertFalse(UsbMassStorage.isComplete(65536, 0, 0))
    }

    @Test fun leftoverReportedByTheDriveIsAFailure() {
        assertFalse(UsbMassStorage.isComplete(65536, 65536, 512))
    }
}
