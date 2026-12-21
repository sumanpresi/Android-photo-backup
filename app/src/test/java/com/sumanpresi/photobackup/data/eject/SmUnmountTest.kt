package com.sumanpresi.photobackup.data.eject

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmUnmountTest {
    private class FakeShell(private val statesAfterUnmount: List<String>) {
        val commands = mutableListOf<String>()
        private var listsAfterUnmount = 0
        private var unmounted = false
        fun run(line: String): String {
            commands += line
            return when {
                line == "sm list-volumes public" && !unmounted -> "public:8,1 mounted 1A2B-3C4D\npublic:179,65 mounted 9F00-AA11\n"
                line == "sm list-volumes public" -> {
                    val st = statesAfterUnmount.getOrElse(listsAfterUnmount++) { statesAfterUnmount.last() }
                    if (st == "gone") "public:179,65 mounted 9F00-AA11\n" else "public:8,1 $st 1A2B-3C4D\npublic:179,65 mounted 9F00-AA11\n"
                }
                line.startsWith("sm unmount ") -> { unmounted = true; "" }
                else -> error("unexpected command $line")
            }
        }
    }

    @Test fun unmountsOnlyTheChosenDriveAndWaitsForAndroid() {
        val sh = FakeShell(listOf("mounted", "ejecting"))
        assertEquals("ok", SmUnmount.unmount("1A2B-3C4D", sh::run, sleep = {}))
        assertEquals(listOf("sm unmount public:8,1"), sh.commands.filter { it.startsWith("sm unmount") })
    }

    @Test fun aDriveThatDisappearsCountsAsUnmounted() {
        assertEquals("ok", SmUnmount.unmount("1A2B-3C4D", FakeShell(listOf("gone"))::run, sleep = {}))
    }

    @Test fun neverSaysOkWhileStillMounted() {
        val r = SmUnmount.unmount("1A2B-3C4D", FakeShell(listOf("mounted"))::run, sleep = {})
        assertTrue(r, r.startsWith("failed:"))
    }

    @Test fun anUnknownDriveIsNotTouched() {
        val sh = FakeShell(listOf("unmounted"))
        assertEquals("notfound", SmUnmount.unmount("FFFF-0000", sh::run, sleep = {}))
        assertTrue(sh.commands.none { it.startsWith("sm unmount") })
    }

    @Test fun choosesWhatToDoWhenTheAppCannotEjectItself() {
        assertTrue(DriveEject.offersSetup(AdbEject.NOT_SET_UP))
        assertTrue(DriveEject.tipFor(AdbEject.NO_WIFI)!!.contains("Wi-Fi"))
        assertTrue(AdbEject.isSetupProblem(AdbEject.NOT_REACHABLE))
        assertTrue(!AdbEject.isSetupProblem("failed:busy"))
    }
}
