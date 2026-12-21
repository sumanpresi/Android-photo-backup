package com.sumanpresi.photobackup.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import java.io.File
import kotlin.math.max

/**
 * A small preview of a photo, either on the phone or on the drive. Android keeps ready-made
 * thumbnails (or the one embedded in the JPEG), so this avoids reading whole 10–50 MB photos
 * from a USB drive just to show a grid — that is what keeps scrolling smooth.
 *
 * [full] = true is for the full-screen viewer: decode the real photo first, at up to [px] on the
 * longest side, and only fall back to Android's thumbnail if that fails.
 */
data class Thumb(val uri: Uri, val px: Int = 320, val full: Boolean = false)

class ThumbKeyer : Keyer<Thumb> {
    override fun key(data: Thumb, options: Options): String = "thumb:${data.px}:${data.full}:${data.uri}"
}

/** Why the most recent picture failed to load, shown in the viewer so a blank screen is never silent. */
object ImageLoadErrors {
    @Volatile var last: String? = null
        private set

    fun record(uri: Uri, reason: String) {
        last = reason
        Log.w("PhotoBackupImages", "Could not load $uri: $reason")
    }
}

/**
 * Loads a picture through several routes, because one route failing on some phones (for example
 * Android's thumbnail service, or a content address it refuses) must not leave the gallery blank:
 *  1. Android's ready-made thumbnail (grid only, fastest),
 *  2. ImageDecoder on the content address,
 *  3. BitmapFactory on an opened file descriptor,
 *  4. BitmapFactory on the photo's file path (allowed for media files with photo permission).
 * Every route decodes into normal (software) memory, sized down to [Thumb.px].
 */
class ThumbFetcher(private val data: Thumb, private val options: Options) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val resolver = options.context.contentResolver
        val errors = ArrayList<String>()

        fun attempt(name: String, block: () -> Bitmap?): Bitmap? = try {
            block() ?: run { errors += "$name: no picture"; null }
        } catch (e: Throwable) {
            if (e is OutOfMemoryError) System.gc()
            errors += "$name: ${e.javaClass.simpleName} ${e.message.orEmpty()}".trim()
            null
        }

        val thumb = { attempt("thumbnail") { resolver.loadThumbnail(data.uri, Size(data.px, data.px), null) } }
        val routes = buildList {
            if (!data.full) add(thumb)
            add { attempt("decoder") { decodeWithImageDecoder(resolver) } }
            add { attempt("stream") { decodeFromDescriptor(resolver) } }
            add { attempt("file") { decodeFromPath(resolver) } }
            if (data.full) add(thumb)
        }
        val bitmap = routes.firstNotNullOfOrNull { it() }
            ?: run {
                val reason = errors.joinToString("; ")
                ImageLoadErrors.record(data.uri, reason)
                throw IllegalStateException("Picture could not be loaded ($reason)")
            }
        return DrawableResult(BitmapDrawable(options.context.resources, bitmap), isSampled = true, dataSource = DataSource.DISK)
    }

    private fun decodeWithImageDecoder(resolver: ContentResolver): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, data.uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val longest = max(info.size.width, info.size.height)
            val scale = data.px.toFloat() / longest
            if (scale < 1f) decoder.setTargetSize(
                max(1, (info.size.width * scale).toInt()),
                max(1, (info.size.height * scale).toInt()),
            )
        }

    private fun decodeFromDescriptor(resolver: ContentResolver): Bitmap? =
        resolver.openFileDescriptor(data.uri, "r")?.use { pfd ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, bounds)
            resolver.openFileDescriptor(data.uri, "r")?.use { again ->
                BitmapFactory.decodeFileDescriptor(again.fileDescriptor, null, sampled(bounds))
            }
        }

    private fun decodeFromPath(resolver: ContentResolver): Bitmap? {
        if (data.uri.scheme != ContentResolver.SCHEME_CONTENT || data.uri.authority != MediaStore.AUTHORITY) return null
        @Suppress("DEPRECATION")
        val path = resolver.query(data.uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: return null
        val file = File(path)
        if (!file.canRead()) throw IllegalStateException("file not readable")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        return BitmapFactory.decodeFile(path, sampled(bounds))
    }

    private fun sampled(bounds: BitmapFactory.Options): BitmapFactory.Options {
        var sample = 1
        val longest = max(bounds.outWidth, bounds.outHeight)
        while (longest / (sample * 2) >= data.px) sample *= 2
        return BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
    }

    class Factory : Fetcher.Factory<Thumb> {
        override fun create(data: Thumb, options: Options, imageLoader: ImageLoader): Fetcher = ThumbFetcher(data, options)
    }
}

/** Shown in a tile when its picture can't be loaded, instead of an empty square. */
@Composable
fun brokenImagePainter(): Painter = rememberVectorPainter(Icons.Filled.BrokenImage)
