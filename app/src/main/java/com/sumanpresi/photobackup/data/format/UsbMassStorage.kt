package com.sumanpresi.photobackup.data.format

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Talks straight to a USB stick / SSD / card reader through Android's USB host API, using the
 * USB Mass Storage "Bulk-Only Transport" with SCSI commands (the same protocol a computer uses).
 *
 * Claiming the interface makes Android let go of the drive (it disappears from the phone's
 * storage list) until it is unplugged and plugged in again. That is why [open] runs the caller's
 * in-use check immediately before claiming, and claims nothing if the check refuses.
 */
class UsbMassStorage private constructor(
    private val conn: UsbDeviceConnection,
    private val intf: UsbInterface,
    private val inEp: UsbEndpoint,
    private val outEp: UsbEndpoint,
    private val lun: Int,
) : BlockDevice, Closeable {

    override var blockSize: Int = 512; private set
    override var blockCount: Long = 0; private set
    var vendor: String = ""; private set
    var product: String = ""; private set
    var writeProtected: Boolean = false; private set
    val capacityBytes get() = blockCount * blockSize

    private var tag = 1

    companion object {
        private const val TIMEOUT = 15_000
        private const val CHUNK = 16 * 1024
        private const val MAX_BYTES_PER_COMMAND = 64 * 1024
        /** Empty transfers in a row before the drive counts as gone. */
        private const val MAX_STALLS = 3

        /** True when a sector read or write of [expected] bytes moved all of them and left nothing over. */
        internal fun isComplete(expected: Int, moved: Int, residue: Long): Boolean = moved == expected && residue == 0L

        fun isMassStorage(i: UsbInterface) =
            i.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE &&
                i.interfaceSubclass == 6 && i.interfaceProtocol == 0x50

        fun massStorageDevices(usb: UsbManager): List<UsbDevice> =
            usb.deviceList.values.filter { d -> (0 until d.interfaceCount).any { isMassStorage(d.getInterface(it)) } }

        fun displayName(d: UsbDevice): String {
            val parts = listOfNotNull(d.manufacturerName?.trim(), d.productName?.trim()).filter { it.isNotEmpty() }.distinct()
            return parts.joinToString(" ").ifEmpty { "USB drive" }
        }

        /**
         * Opens the drive (permission must already be granted) and reads its size.
         *
         * [checkNotInUse] runs right before the drive is taken from Android and must throw
         * (for example [DriveInUse.InUseException]) if Android or the app may still be using it.
         * See [DriveInUse]. There is deliberately no default: every caller has to decide.
         */
        fun open(usb: UsbManager, device: UsbDevice, checkNotInUse: () -> Unit): UsbMassStorage {
            val intf = (0 until device.interfaceCount).map { device.getInterface(it) }.firstOrNull { isMassStorage(it) }
                ?: throw IOException("This USB device is not a storage drive.")
            var inEp: UsbEndpoint? = null
            var outEp: UsbEndpoint? = null
            for (i in 0 until intf.endpointCount) {
                val e = intf.getEndpoint(i)
                if (e.type != UsbConstants.USB_ENDPOINT_XFER_BULK) continue
                if (e.direction == UsbConstants.USB_DIR_IN) inEp = e else outEp = e
            }
            if (inEp == null || outEp == null) throw IOException("The USB drive does not offer the expected connection.")
            // Last check before Android loses the drive. Throws if it is still mounted or a backup runs.
            checkNotInUse()
            val conn = usb.openDevice(device) ?: throw IOException("Could not open the USB drive. Unplug it, plug it back in and try again.")
            if (!conn.claimInterface(intf, true)) {
                conn.close()
                throw IOException("Android is still using the drive. Unplug it, plug it back in and try again.")
            }
            val maxLun = getMaxLun(conn, intf)
            var lastError: Exception? = null
            for (lun in 0..maxLun) {
                val dev = UsbMassStorage(conn, intf, inEp, outEp, lun)
                try {
                    dev.init()
                    if (dev.blockCount > 0) return dev
                } catch (e: Exception) {
                    lastError = e
                }
            }
            conn.releaseInterface(intf)
            conn.close()
            throw IOException("No card or disk found in this USB device." + (lastError?.message?.let { " ($it)" } ?: ""))
        }

        private fun getMaxLun(conn: UsbDeviceConnection, intf: UsbInterface): Int {
            val b = ByteArray(1)
            val r = conn.controlTransfer(0xA1, 0xFE, 0, intf.id, b, 1, 2000)
            return if (r == 1) (b[0].toInt() and 0x0F) else 0
        }
    }

    private fun init() {
        // The first commands after plugging in often report "unit attention"; retry a few times.
        var ready = false
        for (attempt in 0 until 6) {
            if (command(byteArrayOf(0x00, 0, 0, 0, 0, 0), 0, true, null) == 0) { ready = true; break }
            requestSense()
            Thread.sleep(300)
        }
        if (!ready) throw IOException("The drive is not ready.")

        val inq = ByteArray(36)
        if (command(byteArrayOf(0x12, 0, 0, 0, 36, 0), 36, true, inq) == 0) {
            vendor = String(inq, 8, 8, Charsets.US_ASCII).trim()
            product = String(inq, 16, 16, Charsets.US_ASCII).trim()
        }

        val cap = ByteArray(8)
        check(command(byteArrayOf(0x25, 0, 0, 0, 0, 0, 0, 0, 0, 0), 8, true, cap), "read the drive size")
        val c = ByteBuffer.wrap(cap).order(ByteOrder.BIG_ENDIAN)
        var last = c.getInt(0).toLong() and 0xFFFFFFFFL
        blockSize = c.getInt(4)
        if (last == 0xFFFFFFFFL) {
            val cap16 = ByteArray(32)
            val cdb = ByteArray(16).also { it[0] = 0x9E.toByte(); it[1] = 0x10; it[13] = 32 }
            check(command(cdb, 32, true, cap16), "read the drive size")
            val c16 = ByteBuffer.wrap(cap16).order(ByteOrder.BIG_ENDIAN)
            last = c16.getLong(0)
            blockSize = c16.getInt(8)
        }
        blockCount = last + 1

        // MODE SENSE(6): bit 7 of the device-specific byte is the write-protect switch.
        val mode = ByteArray(192)
        if (command(byteArrayOf(0x1A, 0, 0x3F, 0, 192.toByte(), 0), 192, true, mode) == 0) {
            writeProtected = (mode[2].toInt() and 0x80) != 0
        }
    }

    private fun requestSense(): ByteArray {
        val sense = ByteArray(18)
        command(byteArrayOf(0x03, 0, 0, 0, 18, 0), 18, true, sense)
        return sense
    }

    private fun check(status: Int, what: String) {
        if (status != 0) {
            val s = requestSense()
            val key = s[2].toInt() and 0x0F
            val asc = s[12].toInt() and 0xFF
            val hint = when {
                key == 0x07 -> " The drive is write-protected (check its lock switch)."
                key == 0x02 && asc == 0x3A -> " There is no card in the reader."
                else -> ""
            }
            throw IOException("Could not $what (error ${"%X/%02X".format(key, asc)}).$hint")
        }
    }

    override fun read(lba: Long, blocks: Int): ByteArray {
        val out = ByteArray(blocks * blockSize)
        val per = maxOf(1, MAX_BYTES_PER_COMMAND / blockSize)
        var done = 0
        while (done < blocks) {
            val n = minOf(per, blocks - done)
            val buf = ByteArray(n * blockSize)
            check(command(rw(read = true, lba = lba + done, blocks = n), buf.size, true, buf), "read from the drive")
            checkComplete(buf.size, "read from the drive")
            System.arraycopy(buf, 0, out, done * blockSize, buf.size)
            done += n
        }
        return out
    }

    override fun write(lba: Long, data: ByteArray) {
        require(data.size % blockSize == 0)
        val blocks = data.size / blockSize
        require(lba + blocks <= blockCount) { "write past end of drive" }
        val per = maxOf(1, MAX_BYTES_PER_COMMAND / blockSize)
        var done = 0
        while (done < blocks) {
            val n = minOf(per, blocks - done)
            val off = done * blockSize
            val buf = if (off == 0 && n == blocks) data else data.copyOfRange(off, off + n * blockSize)
            check(command(rw(read = false, lba = lba + done, blocks = n), buf.size, false, buf), "write to the drive")
            checkComplete(buf.size, "write to the drive")
            done += n
        }
    }

    override fun sync() {
        // SYNCHRONIZE CACHE(10). Some sticks don't support it; they write through anyway.
        command(byteArrayOf(0x35, 0, 0, 0, 0, 0, 0, 0, 0, 0), 0, false, null, timeout = 120_000)
    }

    /**
     * READ/WRITE(10) where the address fits in 32 bits, otherwise READ/WRITE(16), which drives
     * bigger than 2 TB need for their upper part.
     */
    private fun rw(read: Boolean, lba: Long, blocks: Int): ByteArray {
        require(blocks in 1..0xFFFF)
        return if (lba + blocks - 1 <= 0xFFFFFFFFL) {
            ByteBuffer.allocate(10).order(ByteOrder.BIG_ENDIAN)
                .put((if (read) 0x28 else 0x2A).toByte()).put(0).putInt(lba.toInt()).put(0).putShort(blocks.toShort()).put(0).array()
        } else {
            ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN)
                .put((if (read) 0x88 else 0x8A).toByte()).put(0).putLong(lba).putInt(blocks).put(0).put(0).array()
        }
    }

    /** Sends one SCSI command. Returns the CSW status (0 = good, 1 = failed). */
    private fun command(cdb: ByteArray, length: Int, dirIn: Boolean, data: ByteArray?, timeout: Int = TIMEOUT): Int {
        val t = tag++
        val cbw = ByteBuffer.allocate(31).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x43425355).putInt(t).putInt(length)
            .put(if (dirIn) 0x80.toByte() else 0).put(lun.toByte()).put(cdb.size.toByte())
            .put(cdb.copyOf(16)).array()
        if (conn.bulkTransfer(outEp, cbw, 31, timeout) != 31) {
            resetRecovery()
            throw IOException("Lost connection to the USB drive.")
        }
        var done = 0
        if (length > 0 && data != null) {
            var stalls = 0
            while (done < length) {
                val n = minOf(CHUNK, length - done)
                val r = conn.bulkTransfer(if (dirIn) inEp else outEp, data, done, n, timeout)
                if (r < 0) { clearHalt(if (dirIn) inEp else outEp); break }
                if (r == 0) {
                    // Nothing moved. A drive that keeps doing this (for example one that was just
                    // unplugged) must not keep the app waiting forever.
                    if (++stalls >= MAX_STALLS) { resetRecovery(); throw IOException("Lost connection to the USB drive.") }
                    continue
                }
                stalls = 0
                done += r
                if (dirIn && r < n) break // short read: the drive sent less
            }
        }
        val csw = ByteArray(13)
        var r = conn.bulkTransfer(inEp, csw, 13, timeout)
        if (r != 13) {
            clearHalt(inEp)
            r = conn.bulkTransfer(inEp, csw, 13, timeout)
        }
        if (r != 13) {
            resetRecovery()
            throw IOException("Lost connection to the USB drive.")
        }
        val c = ByteBuffer.wrap(csw).order(ByteOrder.LITTLE_ENDIAN)
        if (c.getInt(0) != 0x53425355 || c.getInt(4) != t) {
            resetRecovery()
            throw IOException("The USB drive answered out of step.")
        }
        val status = csw[12].toInt()
        if (status == 2) {
            resetRecovery()
            throw IOException("The USB drive reported a protocol error.")
        }
        lastMoved = if (length > 0 && data != null) done else 0
        lastResidue = c.getInt(8).toLong() and 0xFFFFFFFFL
        return status
    }

    /**
     * A drive can answer "good" for a read or write that moved fewer bytes than asked (the data
     * phase broke off, or the drive reported leftover bytes). For sector reads and writes that
     * would silently leave part of the formatted drive unwritten, so it counts as a failure.
     */
    private fun checkComplete(expected: Int, what: String) {
        if (!isComplete(expected, lastMoved, lastResidue)) {
            throw IOException("Could not $what (the drive accepted only part of the data).")
        }
    }

    /** Bytes moved in the data phase of the last [command], and the drive's reported leftover. */
    private var lastMoved = 0
    private var lastResidue = 0L

    private fun clearHalt(ep: UsbEndpoint) {
        conn.controlTransfer(0x02, 0x01, 0, ep.address, null, 0, 2000)
    }

    private fun resetRecovery() {
        conn.controlTransfer(0x21, 0xFF, 0, intf.id, null, 0, 2000)
        clearHalt(inEp)
        clearHalt(outEp)
    }

    override fun close() {
        try { conn.releaseInterface(intf) } catch (_: Exception) { }
        conn.close()
    }
}
