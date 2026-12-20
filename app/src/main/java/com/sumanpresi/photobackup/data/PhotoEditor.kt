package com.sumanpresi.photobackup.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.RectF
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Basic editing (rotate + crop) for photos on the drive. The original is never changed:
 * the result is saved next to it as "name_edited.jpg", keeping the date, camera and GPS
 * information of the original.
 */
class PhotoEditor(private val context: Context, private val drive: DriveRepository) {

    /** Decodes [uri] with the camera's orientation applied, no larger than [maxSide] pixels. */
    fun decode(uri: Uri, maxSide: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = max(info.size.width, info.size.height)
            if (longest > maxSide) {
                val s = maxSide.toFloat() / longest
                d.setTargetSize(max(1, (info.size.width * s).roundToInt()), max(1, (info.size.height * s).roundToInt()))
            }
        }

    /**
     * [rotation] is 0/90/180/270 degrees clockwise. [crop] is the kept area, as fractions (0..1)
     * of the ROTATED picture. Returns the new file's name.
     */
    fun saveEditedCopy(tree: Uri, parentId: String, entry: DocEntry, rotation: Int, crop: RectF): String {
        val src = decode(entry.uri, MAX_OUTPUT_SIDE)
        val c = toSourceRect(crop, rotation)
        val x = (c.left * src.width).roundToInt().coerceIn(0, src.width - 1)
        val y = (c.top * src.height).roundToInt().coerceIn(0, src.height - 1)
        val w = (c.width() * src.width).roundToInt().coerceIn(1, src.width - x)
        val h = (c.height() * src.height).roundToInt().coerceIn(1, src.height - y)
        val m = Matrix().apply { postRotate(rotation.toFloat()) }
        val out = Bitmap.createBitmap(src, x, y, w, h, m, true)
        if (out !== src) src.recycle()

        val tmp = File(context.cacheDir, "edit-${System.currentTimeMillis()}.jpg")
        try {
            FileOutputStream(tmp).use { if (!out.compress(Bitmap.CompressFormat.JPEG, 95, it)) throw IOException("Could not encode JPEG") }
            copyExif(entry.uri, tmp, out.width, out.height)
            out.recycle()

            val base = entry.name.substringBeforeLast('.')
            val existing = drive.list(tree, parentId, includeHidden = true).map { it.name.lowercase() }.toSet()
            val name = uniqueName("${base}_edited.jpg", existing)
            val dest = drive.createFile(tree, parentId, "image/jpeg", name)
            context.contentResolver.openFileDescriptor(dest, "w")?.use { pfd ->
                FileOutputStream(pfd.fileDescriptor).use { o ->
                    tmp.inputStream().use { it.copyTo(o, 256 * 1024) }
                    o.flush(); o.fd.sync()
                }
            } ?: throw IOException("Cannot write to drive")
            val written = drive.stat(dest)?.second ?: -1
            if (written >= 0 && written != tmp.length()) {
                drive.delete(dest)
                throw IOException("The edited copy was not written completely")
            }
            return drive.stat(dest)?.first ?: name
        } finally {
            tmp.delete()
        }
    }

    private fun copyExif(from: Uri, to: File, width: Int, height: Int) {
        val src = runCatching { context.contentResolver.openInputStream(from)?.use { ExifInterface(it) } }.getOrNull() ?: return
        val dst = ExifInterface(to)
        for (tag in TAGS) src.getAttribute(tag)?.let { dst.setAttribute(tag, it) }
        dst.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
        dst.setAttribute(ExifInterface.TAG_IMAGE_WIDTH, width.toString())
        dst.setAttribute(ExifInterface.TAG_IMAGE_LENGTH, height.toString())
        dst.setAttribute(ExifInterface.TAG_SOFTWARE, "Files & Images Backup (edited copy)")
        dst.saveAttributes()
    }

    companion object {
        /** Large enough for prints, small enough to edit 200 MP photos without running out of memory. */
        const val MAX_OUTPUT_SIDE = 6144

        /** Converts a crop rectangle given on the rotated picture back to the unrotated picture. */
        fun toSourceRect(r: RectF, rotation: Int): RectF =
            toSourceRect(floatArrayOf(r.left, r.top, r.right, r.bottom), rotation).let { RectF(it[0], it[1], it[2], it[3]) }

        /** Same as above on plain numbers [left, top, right, bottom] (fractions 0..1). */
        fun toSourceRect(r: FloatArray, rotation: Int): FloatArray {
            val (l, t, rt, b) = r.toList()
            return when (((rotation % 360) + 360) % 360) {
                90 -> floatArrayOf(t, 1f - rt, b, 1f - l)
                180 -> floatArrayOf(1f - rt, 1f - b, 1f - l, 1f - t)
                270 -> floatArrayOf(1f - b, l, 1f - t, rt)
                else -> r.copyOf()
            }
        }

        private val TAGS = listOf(
            ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
            ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
            ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_GPS_IMG_DIRECTION,
            ExifInterface.TAG_GPS_IMG_DIRECTION_REF, ExifInterface.TAG_GPS_PROCESSING_METHOD,
            ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_IMAGE_DESCRIPTION, ExifInterface.TAG_USER_COMMENT, ExifInterface.TAG_ARTIST,
            ExifInterface.TAG_COPYRIGHT,
        )
    }
}
