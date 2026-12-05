package com.sumanpresi.photobackup.data

/**
 * Plain-language facts about drive formats ("file systems"), used by the Format screen.
 *
 * Android does not let ordinary apps format a drive: only the phone's own Settings can, and it
 * chooses the file system by itself (AOSP vold "auto": FAT32 for drives up to about 32 GB,
 * exFAT for bigger drives). NTFS can only be made on a computer.
 */
object FormatGuide {

    enum class FileSystem(val title: String) { EXFAT("exFAT"), FAT32("FAT32"), NTFS("NTFS") }

    data class Info(
        val short: String,
        val worksWith: String,
        val maxFile: String,
        val bestFor: String,
        val watchOut: String,
    )

    /** Drives up to this size are formatted as FAT32 by the phone; bigger ones as exFAT. */
    const val PHONE_FAT32_LIMIT_BYTES: Long = 32_896L * 1024 * 1024

    /** What the phone's own Format button will most likely produce for a drive of this size. */
    fun phoneWouldUse(totalBytes: Long?): FileSystem =
        if (totalBytes != null && totalBytes in 1..PHONE_FAT32_LIMIT_BYTES) FileSystem.FAT32 else FileSystem.EXFAT

    /** True when the phone can make this file system on this drive; otherwise a computer is needed. */
    fun phoneCanMake(fs: FileSystem, totalBytes: Long?): Boolean = fs == phoneWouldUse(totalBytes)

    /** The format we suggest for photo backups on a drive of this size. */
    fun recommended(totalBytes: Long?): FileSystem = phoneWouldUse(totalBytes)

    fun info(fs: FileSystem): Info = when (fs) {
        FileSystem.EXFAT -> Info(
            short = "Modern format for USB drives and SSDs. Best choice for photo backups.",
            worksWith = "Samsung and other Android phones, Windows, Mac, most newer TVs and cameras.",
            maxFile = "No practical limit (long 4K/8K videos are fine).",
            bestFor = "Drives bigger than 32 GB, moving photos and videos between phone and computer.",
            watchOut = "Some very old TVs, car stereos and cameras can't read it.",
        )
        FileSystem.FAT32 -> Info(
            short = "The oldest, most compatible format. Fine for small drives.",
            worksWith = "Almost everything: phones, Windows, Mac, Linux, old TVs, car stereos, cameras.",
            maxFile = "4 GB per file. Long videos larger than 4 GB will not fit.",
            bestFor = "Small drives (32 GB or less) and devices that only understand FAT32.",
            watchOut = "Windows only offers FAT32 for drives up to 32 GB.",
        )
        FileSystem.NTFS -> Info(
            short = "Windows' own format, built for internal hard disks.",
            worksWith = "Windows fully. Mac can only read it. Many phones, TVs and cameras can't write to it.",
            maxFile = "No practical limit.",
            bestFor = "Drives that stay plugged into a Windows PC.",
            watchOut = "Not recommended for this app: the phone may not be able to save backups to it. Only a computer can format a drive as NTFS.",
        )
    }
}
