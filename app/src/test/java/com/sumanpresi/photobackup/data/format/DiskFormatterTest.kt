package com.sumanpresi.photobackup.data.format

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/** Sparse in-memory disk: unwritten blocks read as zeros. */
private class MemDisk(override val blockSize: Int, override val blockCount: Long) : BlockDevice {
    val blocks = HashMap<Long, ByteArray>()
    override fun read(lba: Long, blocks: Int): ByteArray {
        val out = ByteArray(blocks * blockSize)
        for (i in 0 until blocks) this.blocks[lba + i]?.copyInto(out, i * blockSize)
        return out
    }
    override fun write(lba: Long, data: ByteArray) {
        require(data.size % blockSize == 0 && lba + data.size / blockSize <= blockCount)
        for (i in 0 until data.size / blockSize) {
            val chunk = data.copyOfRange(i * blockSize, (i + 1) * blockSize)
            if (chunk.all { it.toInt() == 0 }) blocks.remove(lba + i) else blocks[lba + i] = chunk
        }
    }
}

class DiskFormatterTest {
    private val gib = 1024L * 1024 * 1024
    private fun le(b: ByteArray) = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)

    @Test fun exfatLayoutAndChecksums() {
        val d = MemDisk(512, 64 * gib / 512)
        d.write(0, ByteArray(512) { 0x5A }) // old junk
        val r = DiskFormatter.format(d, FsKind.EXFAT, "Photos", quick = true, random = Random(1))
        val mbr = d.read(0, 1)
        assertEquals(0x07, mbr[450].toInt() and 0xFF)
        assertEquals(2048, le(mbr).getInt(454))
        assertEquals(0x55, mbr[510].toInt() and 0xFF)
        val region = d.read(2048, 12)
        assertEquals("EXFAT   ", String(region, 3, 8, Charsets.US_ASCII))
        val sum = DiskFormatter.Exfat.bootChecksum(region, 512)
        assertEquals(sum, le(region).getInt(11 * 512))
        assertArrayEquals(region, d.read(2048 + 12, 12)) // backup boot region
        assertEquals(131072, r.clusterBytes)
        assertEquals("Photos", r.label)
    }

    @Test fun exfatUpcaseTableIsCompressedAndMapsLetters() {
        val t = DiskFormatter.Exfat.upcaseTable()
        assertTrue(t.size < 65536)
        // first entry is an identity run starting at 0 (control characters)
        assertEquals(0xFFFF, le(t).getShort(0).toInt() and 0xFFFF)
    }

    @Test fun fat32Layout() {
        val d = MemDisk(512, 16 * gib / 512)
        val r = DiskFormatter.format(d, FsKind.FAT32, "my drive", quick = true, random = Random(2))
        assertEquals("MY DRIVE", r.label)
        val boot = d.read(2048, 1)
        assertEquals("FAT32   ", String(boot, 82, 8, Charsets.US_ASCII))
        assertEquals(512, le(boot).getShort(11).toInt())
        assertEquals(16, boot[13].toInt()) // 8 KiB clusters
        assertArrayEquals(boot, d.read(2048 + 6, 1)) // backup boot sector
        val fsInfo = d.read(2049, 1)
        assertEquals(0x41615252, le(fsInfo).getInt(0))
        assertEquals(0x0C, d.read(0, 1)[450].toInt())
    }

    @Test fun fullFormatCanStopEarlyAndStillFormats() {
        val d = MemDisk(512, gib / 512)
        var calls = 0
        val r = DiskFormatter.format(d, FsKind.EXFAT, "", quick = false, cancelled = { ++calls > 3 })
        assertTrue(r.stoppedEarly)
        assertEquals("EXFAT   ", String(d.read(2048, 1), 3, 8, Charsets.US_ASCII))
    }

    private val tib = 1024L * gib

    private fun crcOk(sector: ByteArray, entries: ByteArray) {
        val h = le(sector)
        val stored = h.getInt(16)
        val copy = sector.copyOf(92).also { le(it).putInt(16, 0) }
        assertEquals(stored, DiskFormatter.Gpt.crc32(copy))
        assertEquals(h.getInt(88), DiskFormatter.Gpt.crc32(entries, 0, 128 * 128))
    }

    @Test fun bigDrivesGetExfatOnGpt() {
        val total = 3 * tib / 512 // 3 TB, more than MBR can describe
        val d = MemDisk(512, total)
        val r = DiskFormatter.format(d, FsKind.EXFAT, "Big", quick = true, random = Random(3))

        val mbr = d.read(0, 1)
        assertEquals(0xEE, mbr[450].toInt() and 0xFF) // protective MBR
        assertEquals(0xFFFFFFFF.toInt(), le(mbr).getInt(458))

        val primary = d.read(1, 1)
        assertEquals("EFI PART", String(primary, 0, 8, Charsets.US_ASCII))
        val p = le(primary)
        assertEquals(1L, p.getLong(24))
        assertEquals(total - 1, p.getLong(32))
        assertEquals(34L, p.getLong(40))
        assertEquals(total - 34, p.getLong(48))
        val entries = d.read(2, 32)
        crcOk(primary, entries)

        assertArrayEquals(DiskFormatter.Gpt.BASIC_DATA, entries.copyOfRange(0, 16))
        val e = le(entries)
        assertEquals(2048L, e.getLong(32))
        val last = e.getLong(40)
        assertTrue(last <= total - 34)
        assertEquals(r.partitionBytes / 512, last - 2048 + 1)

        val backup = d.read(total - 1, 1)
        assertEquals("EFI PART", String(backup, 0, 8, Charsets.US_ASCII))
        assertEquals(total - 1, le(backup).getLong(24))
        assertEquals(1L, le(backup).getLong(32))
        val backupEntriesLba = le(backup).getLong(72)
        assertEquals(total - 33, backupEntriesLba)
        assertArrayEquals(entries, d.read(backupEntriesLba, 32))
        crcOk(backup, entries)

        // The file system itself sits in the partition and covers it.
        val boot = d.read(2048, 12)
        assertEquals("EXFAT   ", String(boot, 3, 8, Charsets.US_ASCII))
        assertEquals(2048L, le(boot).getLong(64))
        assertEquals(last - 2048 + 1, le(boot).getLong(72))
        assertEquals(131072, r.clusterBytes)
    }

    @Test fun gptWorksWith4kSectors() {
        val total = 3 * tib / 4096
        val d = MemDisk(4096, total)
        DiskFormatter.format(d, FsKind.EXFAT, "", quick = true, random = Random(4), gpt = true)
        val primary = d.read(1, 1)
        assertEquals(6L, le(primary).getLong(40)) // 2 + 4 sectors of entries
        crcOk(primary, d.read(2, 4))
        assertEquals(256L, le(d.read(2, 4)).getLong(32)) // 1 MiB / 4096
    }

    @Test(expected = FormatException::class) fun fat32IsRefusedOnBigDrives() {
        DiskFormatter.format(MemDisk(512, 3 * tib / 512), FsKind.FAT32, "", quick = true)
    }

    @Test fun smallDrivesStillGetMbr() {
        val d = MemDisk(512, 8 * gib / 512)
        DiskFormatter.format(d, FsKind.EXFAT, "", quick = true)
        assertEquals(0x07, d.read(0, 1)[450].toInt() and 0xFF)
        assertEquals(0, d.read(1, 1)[0].toInt())
    }

    @Test(expected = FormatException::class) fun rejectsTinyDrives() {
        DiskFormatter.format(MemDisk(512, 16L * 1024 * 1024 / 512), FsKind.FAT32, "", quick = true)
    }

    @Test fun labelsAreCleaned() {
        assertEquals("PHOTO_BACKU", DiskFormatter.fatLabel("photo.backup!"))
        assertEquals("Fotos ñ", DiskFormatter.exfatLabel("Fotos ñ"))
    }
}
