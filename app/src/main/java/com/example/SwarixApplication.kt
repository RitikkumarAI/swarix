package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SwarixApplication : Application(), ImageLoaderFactory {

    companion object {
        const val PLAYBACK_CHANNEL_ID = "swarix_playback_channel"
        const val UPDATE_CHANNEL_ID = "swarix_updates_channel"
        private const val TAG = "SwarixApplication"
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
                    .directory(cacheDir.resolve("swarix_image_cache"))
                    .maxSizeBytes(150L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .allowHardware(true)
            .crossfade(false)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        initNotificationChannels()
        setupGlobalCrashHandler()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            com.example.data.remote.JioSaavnService.initPortraitCache(this@SwarixApplication)
            kotlinx.coroutines.delay(2500L)
            listOf(
                "Arijit Singh", "Sonu Nigam", "Udit Narayan", "Kumar Sanu",
                "KK", "Shreya Ghoshal", "Atif Aslam", "Diljit Dosanjh",
                "Karan Aujla", "Sidhu Moose Wala", "AP Dhillon", "Yo Yo Honey Singh"
            ).filter { artist ->
                com.example.data.remote.JioSaavnService.getCachedArtistPortrait(artist).isBlank()
            }.take(4).forEach { artist ->
                try {
                    com.example.data.remote.JioSaavnService.resolveArtistPortrait(artist)
                } catch (_: Throwable) {}
            }
        }
    }

    private fun initNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(NotificationManager::class.java) ?: return

            // 1. Playback Notification Channel for Lock Screen & Media Shade
            val playbackChannel = NotificationChannel(
                PLAYBACK_CHANNEL_ID,
                "Swarix Music Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live music soundtrack and playback controls on lock screen"
                setShowBadge(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                setSound(null, null)
                enableVibration(false)
            }

            // 2. OTA In-App Update Channel
            val updateChannel = NotificationChannel(
                UPDATE_CHANNEL_ID,
                "Swarix App Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Shows app update and download progress"
                setShowBadge(true)
            }

            notificationManager.createNotificationChannel(playbackChannel)
            notificationManager.createNotificationChannel(updateChannel)
            Log.d(TAG, "Notification channels initialized successfully.")
        }
    }

    private fun setupGlobalCrashHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e(TAG, "Uncaught exception in thread ${thread.name}: ${throwable.message}", throwable)
            // Log telemetry or prevent crash loop if it is a non-fatal service exception
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }
}

