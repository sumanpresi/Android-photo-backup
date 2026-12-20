package com.sumanpresi.photobackup.data.eject

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The automatic eject through Shizuku: reading "sm list-volumes" and the fallback wording. */
class ShizukuEjectTest {
    private val list = "public:8,1 mounted 1A2B-3C4D\npublic:179,1 mounted 9F00-ABCD\n"

    @Test
    fun findsTheDriveByUuid() {
        assertEquals("public:8,1", SmVolumes.findId(list, "1a2b-3c4d"))
        assertEquals("public:179,1", SmVolumes.findId(list, "9F00-ABCD"))
        assertNull(SmVolumes.findId(list, "0000-0000"))
        assertNull(SmVolumes.findId("", "1A2B-3C4D"))
        assertNull(SmVolumes.findId(list, ""))
        assertNull(SmVolumes.findId(list, null))
    }

    @Test
    fun ignoresLinesThatAreNotPublicVolumes() {
        assertNull(SmVolumes.findId("private mounted 1A2B-3C4D\nemulated;0 mounted null\n", "1A2B-3C4D"))
    }

    @Test
    fun readsTheState() {
        assertEquals("mounted", SmVolumes.stateOf(list, "public:8,1"))
        assertEquals("unmounted", SmVolumes.stateOf("public:8,1 unmounted null\n", "public:8,1"))
        assertNull(SmVolumes.stateOf(list, "public:8,9"))
        assertFalse(SmVolumes.isOff("mounted"))
        assertFalse(SmVolumes.isOff("mounted_read_only"))
        assertFalse(SmVolumes.isOff("checking"))
        assertTrue(SmVolumes.isOff("unmounted"))
        assertTrue(SmVolumes.isOff("ejecting"))
        assertTrue(SmVolumes.isOff(null))
    }

    @Test
    fun fallbackExplainsWhyAndOffersShizukuOnlyWhenItHelps() {
        assertNotNull(ShizukuEject.tipFor(ShizukuEject.NOT_INSTALLED))
        assertNotNull(ShizukuEject.tipFor(ShizukuEject.NOT_RUNNING))
        assertNotNull(ShizukuEject.tipFor(ShizukuEject.NO_ID))
        assertTrue(ShizukuEject.tipFor("failed:busy")!!.contains("(busy)"))
        assertNull(ShizukuEject.tipFor(ShizukuEject.OK))
        assertTrue(ShizukuEject.offersShizuku(ShizukuEject.NOT_INSTALLED))
        assertTrue(ShizukuEject.offersShizuku(ShizukuEject.NOT_RUNNING))
        assertFalse(ShizukuEject.offersShizuku(ShizukuEject.DENIED))
        assertFalse(ShizukuEject.offersShizuku("failed:busy"))
    }
}
