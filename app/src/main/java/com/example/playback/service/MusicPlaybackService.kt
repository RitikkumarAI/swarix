package com.example.playback.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.MediaStyleNotificationHelper
import com.example.MainActivity
import com.example.R
import com.example.SwarixApplication
import com.example.playback.MusicPlayerInitializer
import com.example.playback.PlayerManager

class MusicPlaybackService : MediaSessionService() {

    companion object {
        private const val TAG = "MusicPlaybackService"
        const val NOTIFICATION_ID = 1001
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.example.playback.ACTION_TOGGLE_PLAY_PAUSE"
        const val ACTION_PLAY = "com.example.playback.ACTION_PLAY"
        const val ACTION_PAUSE = "com.example.playback.ACTION_PAUSE"
        const val ACTION_NEXT = "com.example.playback.ACTION_NEXT"
        const val ACTION_PREVIOUS = "com.example.playback.ACTION_PREVIOUS"
        const val ACTION_REFRESH_NOTIFICATION = "com.example.playback.ACTION_REFRESH_NOTIFICATION"
        @Volatile var isServiceRunning: Boolean = false
    }

    private var mediaSession: MediaSession? = null
    private var servicePlayerListener: Player.Listener? = null
    private var observedPlayer: Player? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    @Volatile private var isForegroundStarted: Boolean = false
    @Volatile private var lastNotificationUpdateMs: Long = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingNotifyRunnable: Runnable? = null
    private val notificationManager: NotificationManager? by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    }
    private lateinit var contentPendingIntent: PendingIntent
    private lateinit var prevPendingIntent: PendingIntent
    private lateinit var playPausePendingIntent: PendingIntent
    private lateinit var nextPendingIntent: PendingIntent

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        try {
            Log.d(TAG, "Creating MusicPlaybackService and initializing Media3 MediaSession...")
            val playerManager = PlayerManager.getInstance(this)
            initNotificationPendingIntents()

            // Setup WakeLock and WifiLock for background playback resilience
            val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Swarix::AudioWakeLock")?.apply {
                setReferenceCounted(false)
            }

            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifiLock = wifiManager?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Swarix::AudioWifiLock")?.apply {
                setReferenceCounted(false)
            }

            // Verify ExoPlayer configuration complies with USAGE_MEDIA & AudioFocus
            MusicPlayerInitializer.verifyConfiguration(playerManager.exoPlayer)

            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            // MediaSession Callback with Headphone & Bluetooth hardware media button support
            val sessionCallback = object : MediaSession.Callback {
                override fun onMediaButtonEvent(
                    session: MediaSession,
                    controllerInfo: MediaSession.ControllerInfo,
                    intent: Intent
                ): Boolean {
                    val keyEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                    }
                    if (keyEvent != null && keyEvent.action == KeyEvent.ACTION_DOWN) {
                        when (keyEvent.keyCode) {
                            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                                playerManager.resumePlayback()
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                                playerManager.pausePlayback()
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> {
                                playerManager.togglePlayPause()
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                                playerManager.playNext()
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                                playerManager.playPrevious()
                                return true
                            }
                        }
                    }
                    return super.onMediaButtonEvent(session, controllerInfo, intent)
                }
            }

            fun buildSessionPlayer(target: androidx.media3.exoplayer.ExoPlayer): Player {
                return object : androidx.media3.common.ForwardingPlayer(target) {
                    override fun play() {
                        playerManager.resumePlayback()
                    }

                    override fun pause() {
                        playerManager.pausePlayback()
                    }

                    override fun setPlayWhenReady(playWhenReady: Boolean) {
                        if (playWhenReady) {
                            playerManager.resumePlayback()
                        } else {
                            playerManager.pausePlayback()
                        }
                    }
                }
            }

            mediaSession = MediaSession.Builder(this, buildSessionPlayer(playerManager.exoPlayer))
                .setSessionActivity(pendingIntent)
                .setCallback(sessionCallback)
                .setId("SwarixMediaSession")
                .build()

            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isPlaying) {
                        try {
                            if (wakeLock?.isHeld != true) wakeLock?.acquire(180 * 60 * 1000L) // 3 hours max
                            if (wifiLock?.isHeld != true) wifiLock?.acquire()
                        } catch (e: Exception) {
                            Log.w(TAG, "Error acquiring wake locks: ${e.message}")
                        }
                    } else {
                        try {
                            if (wakeLock?.isHeld == true) wakeLock?.release()
                            if (wifiLock?.isHeld == true) wifiLock?.release()
                        } catch (e: Exception) {
                            Log.w(TAG, "Error releasing wake locks: ${e.message}")
                        }
                    }
                    updateNotification()
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    updateNotification()
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    updateNotification()
                }

                override fun onPlaylistMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                    updateNotification()
                }
            }
            servicePlayerListener = listener
            observedPlayer = playerManager.exoPlayer
            playerManager.exoPlayer.addListener(listener)

            playerManager.onActiveDeckSwapped = { oldPlayer, newPlayer ->
                try {
                    servicePlayerListener?.let { l ->
                        oldPlayer.removeListener(l)
                        newPlayer.addListener(l)
                    }
                    observedPlayer = newPlayer
                    mediaSession?.player = buildSessionPlayer(newPlayer)
                    updateNotification()
                } catch (t: Throwable) {
                    Log.w(TAG, "Active deck handoff in service failed: ${t.message}")
                }
            }

            // Immediately satisfy Android's foreground service contract
            promoteToForeground(force = true)

            Log.d(TAG, "MusicPlaybackService MediaSession & System Notification initialized successfully.")
        } catch (t: Throwable) {
            Log.e(TAG, "Error initializing MusicPlaybackService: ${t.message}", t)
            promoteToForeground(force = true)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Satisfy foreground service contract unconditionally whenever started via startForegroundService
        promoteToForeground(force = true)
        val superResult = super.onStartCommand(intent, flags, startId)
        try {
            val playerManager = PlayerManager.getInstance(this)
            when (intent?.action) {
                ACTION_TOGGLE_PLAY_PAUSE -> playerManager.togglePlayPause()
                ACTION_PLAY -> playerManager.resumePlayback()
                ACTION_PAUSE -> playerManager.pausePlayback()
                ACTION_NEXT -> playerManager.playNext()
                ACTION_PREVIOUS -> playerManager.playPrevious()
                ACTION_REFRESH_NOTIFICATION -> updateNotification()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Error handling playback action intent: ${t.message}", t)
        }
        return superResult
    }

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        // Own notification lifecycle cleanly so Media3's internal manager never double-posts
        // on ID 1001 or detaches foreground silently without resetting isForegroundStarted.
        if (startInForegroundRequired) {
            promoteToForeground(force = !isForegroundStarted)
        } else {
            if (isForegroundStarted) {
                try {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                } catch (_: Throwable) {
                }
                isForegroundStarted = false
            }
            postNotificationNow()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        Log.d(TAG, "Application swiped away from recent tasks. Stopping playback and removing service...")
        isServiceRunning = false
        isForegroundStarted = false
        mainHandler.removeCallbacksAndMessages(null)
        try {
            val playerManager = PlayerManager.getInstance(this)
            playerManager.stopAndClear()
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping playback on task removed: ${e.message}")
        }
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing locks on task removed: ${e.message}")
        }
        try {
            notificationManager?.cancel(NOTIFICATION_ID)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            Log.w(TAG, "Error removing foreground notification on task removed: ${e.message}")
        }
        mediaSession?.run {
            release()
            mediaSession = null
        }
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    private fun initNotificationPendingIntents() {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        prevPendingIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MusicPlaybackService::class.java).apply { action = ACTION_PREVIOUS },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        playPausePendingIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, MusicPlaybackService::class.java).apply { action = ACTION_TOGGLE_PLAY_PAUSE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        nextPendingIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, MusicPlaybackService::class.java).apply { action = ACTION_NEXT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun promoteToForeground(force: Boolean = false) {
        if (isForegroundStarted && !force) return
        try {
            val notification = buildMediaNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isForegroundStarted = true
            lastNotificationUpdateMs = System.currentTimeMillis()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to startForeground: ${t.message}", t)
        }
    }

    private fun updateNotification() {
        val now = System.currentTimeMillis()
        val elapsed = now - lastNotificationUpdateMs
        if (elapsed < 220L) {
            // Coalesce rapid state transitions cleanly instead of dropping final play/pause state
            pendingNotifyRunnable?.let { mainHandler.removeCallbacks(it) }
            val delayMs = (220L - elapsed).coerceAtLeast(30L)
            val runnable = Runnable {
                pendingNotifyRunnable = null
                postNotificationNow()
            }
            pendingNotifyRunnable = runnable
            mainHandler.postDelayed(runnable, delayMs)
            return
        }
        pendingNotifyRunnable?.let {
            mainHandler.removeCallbacks(it)
            pendingNotifyRunnable = null
        }
        postNotificationNow()
    }

    private fun postNotificationNow() {
        lastNotificationUpdateMs = System.currentTimeMillis()
        try {
            val notification = buildMediaNotification()
            notificationManager?.notify(NOTIFICATION_ID, notification)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to update notification: ${t.message}")
        }
    }

    private fun buildMediaNotification(): Notification {
        if (!::contentPendingIntent.isInitialized) {
            initNotificationPendingIntents()
        }
        val playerManager = PlayerManager.getInstance(this)
        val song = playerManager.currentSong.value
        val isPlaying = playerManager.isPlaying.value

        val title = song?.title?.ifBlank { "Swarix Music" } ?: "Swarix Music"
        val artist = song?.artist?.ifBlank { "High-Fidelity Audio Player" } ?: "High-Fidelity Audio Player"

        val builder = NotificationCompat.Builder(this, SwarixApplication.PLAYBACK_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(artist)
            .setSubText("Swarix Studio 320kbps")
            .setSmallIcon(R.drawable.ic_swarix_logo)
            .setContentIntent(contentPendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_previous, "Previous", prevPendingIntent)
            .addAction(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (isPlaying) "Pause" else "Play",
                playPausePendingIntent
            )
            .addAction(android.R.drawable.ic_media_next, "Next", nextPendingIntent)

        mediaSession?.let { session ->
            builder.setStyle(
                MediaStyleNotificationHelper.MediaStyle(session)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }

        try {
            playerManager.cachedArtworkBitmap?.let { bitmap ->
                if (!bitmap.isRecycled) {
                    builder.setLargeIcon(bitmap)
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to apply large icon on notification: ${e.message}")
        }

        return builder.build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        Log.d(TAG, "Destroying MusicPlaybackService, releasing MediaSession...")
        isServiceRunning = false
        isForegroundStarted = false
        mainHandler.removeCallbacksAndMessages(null)
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (e: Exception) {
            Log.w(TAG, "Error cleaning locks on destroy: ${e.message}")
        }
        mediaSession?.run {
            release()
            mediaSession = null
        }
        try {
            servicePlayerListener?.let { observedPlayer?.removeListener(it) }
            observedPlayer = null
            servicePlayerListener = null
            PlayerManager.getInstance(this).onActiveDeckSwapped = null
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }
}
