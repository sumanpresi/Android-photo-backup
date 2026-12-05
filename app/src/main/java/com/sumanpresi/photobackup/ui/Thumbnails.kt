package com.sumanpresi.photobackup.ui

import android.graphics.ImageDecoder
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.Size
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import kotlin.math.max

/**
 * A small preview of a photo, either on the phone or on the drive. Android keeps ready-made
 * thumbnails (or the one embedded in the JPEG), so this avoids reading whole 10–50 MB photos
 * from a USB drive just to show a grid — that is what keeps scrolling smooth.
 */
data class Thumb(val uri: Uri, val px: Int = 320)

class ThumbKeyer : Keyer<Thumb> {
    override fun key(data: Thumb, options: Options): String = "thumb:${data.px}:${data.uri}"
}

class ThumbFetcher(private val data: Thumb, private val options: Options) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val resolver = options.context.contentResolver
        val bitmap = runCatching { resolver.loadThumbnail(data.uri, Size(data.px, data.px), null) }.getOrNull()
            ?: ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, data.uri)) { decoder, info, _ ->
                val longest = max(info.size.width, info.size.height)
                val scale = data.px.toFloat() / longest
                if (scale < 1f) decoder.setTargetSize(
                    max(1, (info.size.width * scale).toInt()),
                    max(1, (info.size.height * scale).toInt()),
                )
            }
        return DrawableResult(BitmapDrawable(options.context.resources, bitmap), isSampled = true, dataSource = DataSource.DISK)
    }

    class Factory : Fetcher.Factory<Thumb> {
        override fun create(data: Thumb, options: Options, imageLoader: ImageLoader): Fetcher = ThumbFetcher(data, options)
    }
}
