package com.sumanpresi.photobackup.data.format

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/** A raw disk: fixed-size blocks that can be read and written. */
interface BlockDevice {
    val blockSize: Int
    val blockCount: Long
    fun read(lba: Long, blocks: Int): ByteArray
    /** [data] must be a whole number of blocks. */
    fun write(lba: Long, data: ByteArray)
    fun sync() {}
}

enum class FsKind(val title: String, val mbrType: Int) { FAT32("FAT32", 0x0C), EXFAT("exFAT", 0x07) }

data class FormatResult(
    val fs: FsKind,
    val label: String,
    val partitionBytes: Long,
    val clusterBytes: Int,
    val clusters: Long,
    val stoppedEarly: Boolean,
)

class FormatException(message: String) : IOException(message)

/**
 * Writes a fresh partition table and an empty FAT32 or exFAT file system, the same layout that
 * Windows "Format" makes: one partition starting at 1 MiB, default cluster sizes. Drives up to
 * 2 TB get an MBR partition table (understood everywhere); bigger drives get a GPT partition
 * table, which they need, and must use exFAT.
 *
 * Pure Kotlin with no Android dependencies, so it is checked on a computer with the standard
 * Linux disk-check tools (fsck.fat, fsck.exfat) against disk images.
 */
object DiskFormatter {
    /** MBR can describe at most 2^32 sectors (2 TiB with 512-byte sectors); bigger drives use GPT. */
    const val MAX_SECTORS: Long = 0xFFFFFFFFL
    private const val MIB = 1024L * 1024
    private const val CHUNK_BYTES = 1 * MIB

    fun fatLabel(raw: String): String {
        val allowed = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 !#$%&'()-@^_`{}~"
        return raw.uppercase().map { if (it in allowed) it else '_' }.joinToString("").take(11).trimEnd()
    }

    fun exfatLabel(raw: String): String = raw.filter { it >= ' ' }.take(11).trimEnd()

    fun cleanLabel(fs: FsKind, raw: String) = if (fs == FsKind.FAT32) fatLabel(raw) else exfatLabel(raw)

    /**
     * Formats the whole [dev]. [onProgress] gets 0..1 and a short stage text. When [quick] is
     * false every sector of the new partition is overwritten with zeros first; [cancelled] can stop
     * that wipe early, after which the drive is still quick-formatted so it is usable.
     */
    fun format(
        dev: BlockDevice,
        fs: FsKind,
        label: String,
        quick: Boolean,
        onProgress: (Float, String) -> Unit = { _, _ -> },
        cancelled: () -> Boolean = { false },
        random: Random = Random.Default,
        /** Partition table: null picks GPT only when the drive is too big for MBR. Tests force it. */
        gpt: Boolean? = null,
    ): FormatResult {
        val bps = dev.blockSize
        if (bps !in listOf(512, 1024, 2048, 4096)) throw FormatException("Unsupported sector size $bps bytes")
        val total = dev.blockCount
        val useGpt = gpt ?: (total > MAX_SECTORS)
        if (useGpt && fs == FsKind.FAT32) {
            throw FormatException("FAT32 can't be used on drives bigger than 2 TB. Choose exFAT instead; it works on phones, Windows and Mac.")
        }
        val start = MIB / bps
        val entrySectors = Gpt.entrySectors(bps)
        // With GPT the last sectors hold the backup copy of the partition table.
        val partSectors = if (useGpt) total - 1 - entrySectors - start else total - start
        if (partSectors * bps < 32 * MIB) throw FormatException("The drive is too small to format (less than 32 MB).")

        val part = PartitionWriter(dev, start, partSectors)
        val serial = random.nextInt()

        // 1. Clear the old partition table area and the last MiB (old GPT backup header).
        onProgress(0f, "Clearing old partition table…")
        writeZeros(dev, 0, start)
        val tail = minOf(start, total - start)
        writeZeros(dev, total - tail, tail)

        // 2. Full format: wipe every sector of the partition.
        var stoppedEarly = false
        if (!quick) {
            var done = 0L
            val step = CHUNK_BYTES / bps
            val zeros = ByteArray((step * bps).toInt())
            while (done < partSectors) {
                if (cancelled()) { stoppedEarly = true; break }
                val n = minOf(step, partSectors - done)
                part.write(done, if (n == step) zeros else ByteArray((n * bps).toInt()))
                done += n
                onProgress(0.02f + 0.9f * done / partSectors, "Wiping sectors…")
            }
        }

        // 3. File system.
        val base = if (quick || stoppedEarly) 0.05f else 0.92f
        onProgress(base, "Writing ${fs.title} file system…")
        val geo = when (fs) {
            FsKind.FAT32 -> Fat32.write(part, bps, partSectors, start, fatLabel(label), serial) { onProgress(base + (0.97f - base) * it, "Writing ${fs.title} file system…") }
            FsKind.EXFAT -> Exfat.write(part, bps, partSectors, start, exfatLabel(label), serial) { onProgress(base + (0.97f - base) * it, "Writing ${fs.title} file system…") }
        }

        // 4. Partition table last, so a half-written drive is never mistaken for a good one.
        val table = if (useGpt) Gpt.write(dev, start, partSectors, label, random) else writeMbr(dev, fs, start, partSectors, random)

        onProgress(0.98f, "Saving to the drive…")
        dev.sync()

        // 5. Read back and check the important sectors.
        onProgress(0.99f, "Checking…")
        if (!dev.read(0, table.size / bps).contentEquals(table)) throw FormatException("Check failed: the partition table did not read back correctly.")
        if (!dev.read(start, 1).contentEquals(geo.bootSector)) throw FormatException("Check failed: the boot sector did not read back correctly.")
        onProgress(1f, "Done")
        return FormatResult(fs, cleanLabel(fs, label), partSectors * bps, geo.clusterBytes, geo.clusters, stoppedEarly)
    }

    /** MBR with one partition. Returns the sector as written. */
    private fun writeMbr(dev: BlockDevice, fs: FsKind, start: Long, partSectors: Long, random: Random): ByteArray {
        val bps = dev.blockSize
        val mbr = ByteArray(bps)
        val b = ByteBuffer.wrap(mbr).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(440, random.nextInt())
        val e = 446
        mbr[e] = 0x00
        mbr[e + 1] = 0xFE.toByte(); mbr[e + 2] = 0xFF.toByte(); mbr[e + 3] = 0xFF.toByte()
        mbr[e + 4] = fs.mbrType.toByte()
        mbr[e + 5] = 0xFE.toByte(); mbr[e + 6] = 0xFF.toByte(); mbr[e + 7] = 0xFF.toByte()
        b.putInt(e + 8, start.toInt())
        b.putInt(e + 12, partSectors.toInt())
        mbr[510] = 0x55; mbr[511] = 0xAA.toByte()
        dev.write(0, mbr)
        return mbr
    }

    // ------------------------------------------------------------------ GPT

    /**
     * GUID partition table (UEFI spec, chapter 5) with one "Microsoft basic data" partition, as
     * Windows makes for big drives: a protective MBR, the primary header and entries at the start,
     * and a backup copy of both at the very end of the drive.
     */
    internal object Gpt {
        private const val ENTRIES = 128
        private const val ENTRY_SIZE = 128

        /** Microsoft basic data partition, EBD0A0A2-B9E5-4433-87C0-68B6B72699C7, in on-disk byte order. */
        val BASIC_DATA: ByteArray = byteArrayOf(
            0xA2.toByte(), 0xA0.toByte(), 0xD0.toByte(), 0xEB.toByte(), 0xE5.toByte(), 0xB9.toByte(), 0x33, 0x44,
            0x87.toByte(), 0xC0.toByte(), 0x68, 0xB6.toByte(), 0xB7.toByte(), 0x26, 0x99.toByte(), 0xC7.toByte(),
        )

        fun entrySectors(bps: Int): Long = ((ENTRIES * ENTRY_SIZE + bps - 1) / bps).toLong()

        fun crc32(data: ByteArray, from: Int = 0, len: Int = data.size): Int =
            java.util.zip.CRC32().apply { update(data, from, len) }.value.toInt()

        /** A random (version 4) GUID in on-disk byte order. */
        private fun randomGuid(random: Random): ByteArray = random.nextBytes(16).also {
            it[7] = ((it[7].toInt() and 0x0F) or 0x40).toByte()
            it[8] = ((it[8].toInt() and 0x3F) or 0x80).toByte()
        }

        /** Writes the whole table. Returns the first sectors as written (protective MBR + primary header). */
        fun write(dev: BlockDevice, start: Long, partSectors: Long, label: String, random: Random): ByteArray {
            val bps = dev.blockSize
            val total = dev.blockCount
            val es = entrySectors(bps)
            val firstUsable = 2 + es
            val lastUsable = total - 2 - es
            require(start >= firstUsable && start + partSectors - 1 <= lastUsable)

            val entries = ByteArray((es * bps).toInt())
            val e = ByteBuffer.wrap(entries).order(ByteOrder.LITTLE_ENDIAN)
            System.arraycopy(BASIC_DATA, 0, entries, 0, 16)
            System.arraycopy(randomGuid(random), 0, entries, 16, 16)
            e.putLong(32, start)
            e.putLong(40, start + partSectors - 1)
            e.putLong(48, 0)
            val name = label.ifBlank { "Basic data partition" }.take(36)
            name.forEachIndexed { i, ch -> e.putShort(56 + i * 2, ch.code.toShort()) }
            val entriesCrc = crc32(entries, 0, ENTRIES * ENTRY_SIZE)
            val diskGuid = randomGuid(random)

            fun header(myLba: Long, altLba: Long, entriesLba: Long): ByteArray {
                val h = ByteArray(bps)
                val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
                System.arraycopy("EFI PART".toByteArray(Charsets.US_ASCII), 0, h, 0, 8)
                b.putInt(8, 0x00010000)
                b.putInt(12, 92)
                b.putInt(16, 0) // CRC, filled in below
                b.putLong(24, myLba)
                b.putLong(32, altLba)
                b.putLong(40, firstUsable)
                b.putLong(48, lastUsable)
                System.arraycopy(diskGuid, 0, h, 56, 16)
                b.putLong(72, entriesLba)
                b.putInt(80, ENTRIES)
                b.putInt(84, ENTRY_SIZE)
                b.putInt(88, entriesCrc)
                b.putInt(16, crc32(h, 0, 92))
                return h
            }

            // Backup first, then primary: until the primary is written, the drive has no valid table.
            dev.write(total - 1 - es, entries)
            dev.write(total - 1, header(total - 1, 1, total - 1 - es))

            val head = ByteArray((2 * bps))
            val m = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
            // Protective MBR: one partition of type 0xEE covering the drive, so old tools leave it alone.
            head[446 + 1] = 0x00; head[446 + 2] = 0x02; head[446 + 3] = 0x00
            head[446 + 4] = 0xEE.toByte()
            head[446 + 5] = 0xFF.toByte(); head[446 + 6] = 0xFF.toByte(); head[446 + 7] = 0xFF.toByte()
            m.putInt(446 + 8, 1)
            m.putInt(446 + 12, minOf(total - 1, MAX_SECTORS).toInt())
            head[510] = 0x55; head[511] = 0xAA.toByte()
            System.arraycopy(header(1, total - 1, 2), 0, head, bps, bps)
            dev.write(2, entries)
            dev.write(0, head)
            return head
        }
    }

    internal fun writeZeros(dev: BlockDevice, lba: Long, count: Long) {
        val step = CHUNK_BYTES / dev.blockSize
        val full = ByteArray((step * dev.blockSize).toInt())
        var done = 0L
        while (done < count) {
            val n = minOf(step, count - done)
            dev.write(lba + done, if (n == step) full else ByteArray((n * dev.blockSize).toInt()))
            done += n
        }
    }

    internal class PartitionWriter(val dev: BlockDevice, val start: Long, val sectors: Long) {
        fun write(rel: Long, data: ByteArray) {
            require(rel + data.size / dev.blockSize <= sectors) { "write outside partition" }
            dev.write(start + rel, data)
        }
        fun zeros(rel: Long, count: Long) = writeZeros(object : BlockDevice by dev {
            override fun write(lba: Long, data: ByteArray) = this@PartitionWriter.write(lba, data)
        }, rel, count)
    }

    internal class Geometry(val bootSector: ByteArray, val clusterBytes: Int, val clusters: Long)

    // ------------------------------------------------------------------ FAT32

    internal object Fat32 {
        fun clusterBytes(partBytes: Long): Int = when {
            partBytes <= 260 * MIB -> 512
            partBytes <= 8L * 1024 * MIB -> 4096
            partBytes <= 16L * 1024 * MIB -> 8192
            partBytes <= 32L * 1024 * MIB -> 16384
            else -> 32768
        }

        fun write(p: PartitionWriter, bps: Int, sectors: Long, hidden: Long, label: String, serial: Int, progress: (Float) -> Unit): Geometry {
            val spc = maxOf(1, clusterBytes(sectors * bps) / bps)
            if (spc > 128) throw FormatException("Cluster size too large for FAT32")
            var rsvd = 32L
            var fatSz = 1L
            while (true) {
                val clusters = (sectors - rsvd - 2 * fatSz) / spc
                val need = ((clusters + 2) * 4 + bps - 1) / bps
                if (need <= fatSz) break
                fatSz = need
            }
            // Align the data region to a cluster boundary.
            while ((rsvd + 2 * fatSz) % spc != 0L) rsvd++
            val clusters = (sectors - rsvd - 2 * fatSz) / spc
            if (clusters < 65525) throw FormatException("The drive is too small for FAT32.")
            if (clusters > 0x0FFFFFF5L) throw FormatException("The drive is too big for FAT32.")
            val dataStart = rsvd + 2 * fatSz

            val volLabel = (label.ifEmpty { "NO NAME" }).padEnd(11, ' ').toByteArray(Charsets.US_ASCII)
            val boot = ByteArray(bps)
            ByteBuffer.wrap(boot).order(ByteOrder.LITTLE_ENDIAN).also { b ->
                b.put(byteArrayOf(0xEB.toByte(), 0x58, 0x90.toByte()))
                b.put("MSWIN4.1".toByteArray(Charsets.US_ASCII))
                b.putShort(bps.toShort())
                b.put(spc.toByte())
                b.putShort(rsvd.toInt().toShort())
                b.put(2) // number of FATs
                b.putShort(0) // root entries (FAT32: 0)
                b.putShort(0) // total sectors 16
                b.put(0xF8.toByte()) // media
                b.putShort(0) // FAT size 16
                b.putShort(63) // sectors per track
                b.putShort(255) // heads
                b.putInt(hidden.toInt())
                b.putInt(sectors.toInt())
                b.putInt(fatSz.toInt())
                b.putShort(0) // ext flags
                b.putShort(0) // version
                b.putInt(2) // root cluster
                b.putShort(1) // FSInfo sector
                b.putShort(6) // backup boot sector
                b.put(ByteArray(12))
                b.put(0x80.toByte()) // drive number
                b.put(0)
                b.put(0x29) // extended boot signature
                b.putInt(serial)
                b.put(volLabel)
                b.put("FAT32   ".toByteArray(Charsets.US_ASCII))
                b.put(510, 0x55); b.put(511, 0xAA.toByte())
            }
            val info = ByteArray(bps)
            ByteBuffer.wrap(info).order(ByteOrder.LITTLE_ENDIAN).also { b ->
                b.putInt(0, 0x41615252)
                b.putInt(484, 0x61417272)
                b.putInt(488, (clusters - 1).toInt()) // free clusters (root uses one)
                b.putInt(492, 3) // next free hint
                b.putInt(508, 0xAA550000.toInt())
            }

            // Reserved region with the boot sector, FSInfo and their backups.
            p.zeros(0, rsvd)
            p.write(0, boot); p.write(1, info)
            p.write(6, boot); p.write(7, info)
            progress(0.2f)

            // Both FATs: all free except the reserved entries and the root directory.
            val fatFirst = ByteArray(bps)
            ByteBuffer.wrap(fatFirst).order(ByteOrder.LITTLE_ENDIAN).also { b ->
                b.putInt(0, 0x0FFFFFF8)
                b.putInt(4, 0x0FFFFFFF)
                b.putInt(8, 0x0FFFFFFF)
            }
            for (f in 0 until 2) {
                val at = rsvd + f * fatSz
                p.zeros(at, fatSz)
                p.write(at, fatFirst)
                progress(0.2f + 0.35f * (f + 1))
            }

            // Root directory (cluster 2) with the volume label entry.
            val root = ByteArray(spc * bps)
            if (label.isNotEmpty()) {
                System.arraycopy(volLabel, 0, root, 0, 11)
                root[11] = 0x08
            }
            p.write(dataStart, root)
            progress(1f)
            return Geometry(boot, spc * bps, clusters)
        }
    }

    // ------------------------------------------------------------------ exFAT

    internal object Exfat {
        fun clusterBytes(partBytes: Long): Int = when {
            partBytes <= 256 * MIB -> 4096
            partBytes <= 32L * 1024 * MIB -> 32768
            else -> 131072
        }

        /**
         * Up-case table in the standard compressed form (as Windows writes it): each code unit's
         * upper-case value, with runs of unchanged characters stored as 0xFFFF + run length.
         * Kept well under 64 KiB, which some disk tools require.
         */
        fun upcaseTable(): ByteArray {
            fun map(c: Int): Int { val ch = c.toChar(); return if (ch.isSurrogate()) c else ch.uppercaseChar().code }
            val out = java.io.ByteArrayOutputStream()
            fun put(v: Int) { out.write(v and 0xFF); out.write(v shr 8 and 0xFF) }
            var i = 0
            while (i < 65536) {
                if (map(i) == i) {
                    var j = i
                    while (j < 65536 && map(j) == j && j - i < 0xFFFF) j++
                    put(0xFFFF); put(j - i)
                    i = j
                } else {
                    put(map(i)); i++
                }
            }
            return out.toByteArray()
        }

        fun tableChecksum(data: ByteArray): Int {
            var c = 0
            for (x in data) c = ((c and 1) shl 31 or (c ushr 1)) + (x.toInt() and 0xFF)
            return c
        }

        fun bootChecksum(sectors: ByteArray, bps: Int): Int {
            var c = 0
            for (i in 0 until 11 * bps) {
                if (i == 106 || i == 107 || i == 112) continue
                c = ((c and 1) shl 31 or (c ushr 1)) + (sectors[i].toInt() and 0xFF)
            }
            return c
        }

        private fun shift(v: Int): Int = Integer.numberOfTrailingZeros(v)

        fun write(p: PartitionWriter, bps: Int, sectors: Long, offset: Long, label: String, serial: Int, progress: (Float) -> Unit): Geometry {
            val clusterBytes = maxOf(bps, clusterBytes(sectors * bps))
            val spc = clusterBytes / bps
            val align = maxOf(spc.toLong(), MIB / bps)
            val fatOffset = align
            fun up(v: Long, a: Long) = (v + a - 1) / a * a
            var clusters = sectors / spc
            var fatLen: Long
            var heap: Long
            while (true) {
                fatLen = up(((clusters + 2) * 4 + bps - 1) / bps, spc.toLong())
                heap = up(fatOffset + fatLen, align)
                val c = (sectors - heap) / spc
                if (c >= clusters) break
                clusters = c
            }
            if (clusters < 16) throw FormatException("The drive is too small for exFAT.")
            if (clusters > 0xFFFFFFF5L) throw FormatException("The drive is too big for exFAT.")

            val bitmapBytes = (clusters + 7) / 8
            val bitmapClusters = (bitmapBytes + clusterBytes - 1) / clusterBytes
            val upcase = upcaseTable()
            val upcaseClusters = (upcase.size.toLong() + clusterBytes - 1) / clusterBytes
            val bitmapFirst = 2L
            val upcaseFirst = bitmapFirst + bitmapClusters
            val rootFirst = upcaseFirst + upcaseClusters
            val used = rootFirst + 1 - 2 // clusters in use
            fun clusterLba(c: Long) = heap + (c - 2) * spc

            // ---- boot region (12 sectors), written twice
            val region = ByteArray(12 * bps)
            val b = ByteBuffer.wrap(region).order(ByteOrder.LITTLE_ENDIAN)
            region[0] = 0xEB.toByte(); region[1] = 0x76; region[2] = 0x90.toByte()
            System.arraycopy("EXFAT   ".toByteArray(Charsets.US_ASCII), 0, region, 3, 8)
            b.putLong(64, offset)
            b.putLong(72, sectors)
            b.putInt(80, fatOffset.toInt())
            b.putInt(84, fatLen.toInt())
            b.putInt(88, heap.toInt())
            b.putInt(92, clusters.toInt())
            b.putInt(96, rootFirst.toInt())
            b.putInt(100, serial)
            b.putShort(104, 0x0100)
            b.putShort(106, 0)
            region[108] = shift(bps).toByte()
            region[109] = shift(spc).toByte()
            region[110] = 1 // number of FATs
            region[111] = 0x80.toByte()
            region[112] = 0 // percent in use
            for (i in 120 until 510) region[i] = 0xF4.toByte()
            region[510] = 0x55; region[511] = 0xAA.toByte()
            for (s in 1..8) b.putInt(s * bps + bps - 4, 0xAA550000.toInt())
            val sum = bootChecksum(region, bps)
            for (i in 0 until bps / 4) b.putInt(11 * bps + i * 4, sum)

            p.zeros(0, fatOffset)
            p.write(0, region)
            p.write(12, region)
            progress(0.1f)

            // ---- FAT: reserved entries plus a chain for each system area
            p.zeros(fatOffset, fatLen)
            val fatHead = ByteArray(up((rootFirst + 1) * 4, bps.toLong()).toInt())
            val fb = ByteBuffer.wrap(fatHead).order(ByteOrder.LITTLE_ENDIAN)
            fb.putInt(0, 0xFFFFFFF8.toInt())
            fb.putInt(4, 0xFFFFFFFF.toInt())
            fun chain(first: Long, count: Long) {
                for (i in 0 until count) {
                    val c = first + i
                    fb.putInt((c * 4).toInt(), if (i == count - 1) 0xFFFFFFFF.toInt() else (c + 1).toInt())
                }
            }
            chain(bitmapFirst, bitmapClusters)
            chain(upcaseFirst, upcaseClusters)
            chain(rootFirst, 1)
            p.write(fatOffset, fatHead)
            progress(0.4f)

            // ---- allocation bitmap
            p.zeros(clusterLba(bitmapFirst), bitmapClusters * spc)
            val bmHead = ByteArray(up((used + 7) / 8, bps.toLong()).toInt())
            for (i in 0 until used) bmHead[(i / 8).toInt()] = (bmHead[(i / 8).toInt()].toInt() or (1 shl (i % 8).toInt())).toByte()
            p.write(clusterLba(bitmapFirst), bmHead)
            progress(0.7f)

            // ---- up-case table
            val upBuf = ByteArray((upcaseClusters * clusterBytes).toInt())
            System.arraycopy(upcase, 0, upBuf, 0, upcase.size)
            p.write(clusterLba(upcaseFirst), upBuf)
            progress(0.85f)

            // ---- root directory
            val root = ByteArray(clusterBytes)
            val rb = ByteBuffer.wrap(root).order(ByteOrder.LITTLE_ENDIAN)
            var at = 0
            if (label.isNotEmpty()) {
                root[0] = 0x83.toByte()
                root[1] = label.length.toByte()
                label.forEachIndexed { i, ch -> rb.putShort(2 + i * 2, ch.code.toShort()) }
            } else {
                root[0] = 0x03
            }
            at += 32
            root[at] = 0x81.toByte()
            rb.putInt(at + 20, bitmapFirst.toInt())
            rb.putLong(at + 24, bitmapBytes)
            at += 32
            root[at] = 0x82.toByte()
            rb.putInt(at + 4, tableChecksum(upcase))
            rb.putInt(at + 20, upcaseFirst.toInt())
            rb.putLong(at + 24, upcase.size.toLong())
            p.write(clusterLba(rootFirst), root)
            progress(1f)

            return Geometry(region.copyOfRange(0, bps), clusterBytes, clusters)
        }
    }
}
