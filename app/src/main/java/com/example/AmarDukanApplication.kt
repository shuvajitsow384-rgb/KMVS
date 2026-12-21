package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.notifications.AppNotificationHelper
import com.example.notifications.KhataSmsRetryWorker
import com.example.util.FirestoreReadTelemetry

class AmarDukanApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        FirestoreReadTelemetry.init(this)
        AppNotificationHelper.createNotificationChannels(this)
        KhataSmsRetryWorker.scheduleIfPendingFailuresExist(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }
}
