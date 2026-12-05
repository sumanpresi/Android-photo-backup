package com.sumanpresi.photobackup

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.sumanpresi.photobackup.ui.Thumb
import com.sumanpresi.photobackup.ui.ThumbFetcher
import com.sumanpresi.photobackup.ui.ThumbKeyer

class PhotoBackupApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_BACKUP, "Photo backup progress", NotificationManager.IMPORTANCE_LOW),
        )
    }

    /** Image loader with a fast thumbnail path, so grids of thousands of photos scroll smoothly. */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components {
                add(ThumbKeyer())
                add(ThumbFetcher.Factory())
            }
            .crossfade(false)
            .respectCacheHeaders(false)
            .build()

    companion object {
        const val CHANNEL_BACKUP = "backup"
    }
}
