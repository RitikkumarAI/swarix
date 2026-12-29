package com.example.playback

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.core.cache.LocalStorageCacheManager
import com.example.core.model.Song
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class RepeatMode {
    OFF, ALL, ONE
}

/**
 * High-performance Media3 ExoPlayer audio playback manager featuring:
 * - True Gapless Playback Engine: Pre-buffers consecutive tracks via unified playlist timeline
 *   with high-capacity buffer control and audio renderer parameter continuity (0ms audio stutter).
 * - Multi-track queue synchronization with seamless `onMediaItemTransition`.
 * - Crossfade volume envelopes and sleep timer gradual fadeouts.
 * - Hardware & software equalizer session integration.
 */
class PlayerManager private constructor(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var progressJob: Job? = null

    // Primary and standby Media3 ExoPlayer decks enabling genuine dual-deck Seamless Track Sync overlap
    private var activeDeck: ExoPlayer = MusicPlayerInitializer.createExoPlayer(context)
    private var standbyDeck: ExoPlayer? = null

    val exoPlayer: ExoPlayer
        get() = activeDeck

    var onActiveDeckSwapped: ((oldPlayer: ExoPlayer, newPlayer: ExoPlayer) -> Unit)? = null

    val equalizerHelper = EqualizerHelper(context)
    val bassHapticEngine = BassHapticEngine(context)
    val playbackHealthManager = PlaybackHealthManager(context) { exoPlayer }
    val diagnosticLogger = PlaybackDiagnosticLogger()
    val audioFocusManager = AudioFocusManager(
        context = context,
        onPause = { exoPlayer.pause() },
        onResume = {
            if (userRequestedPlayback) {
                exoPlayer.play()
            }
        },
        setVolume = { exoPlayer.volume = it },
        isCurrentlyPlaying = { _isPlaying.value || exoPlayer.isPlaying || exoPlayer.playWhenReady },
        canResumeAfterLoss = { userRequestedPlayback }
    )

    private val _currentSong = MutableStateFlow<Song?>(null)
    val currentSong: StateFlow<Song?> = _currentSong.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _queue = MutableStateFlow<List<Song>>(emptyList())
    val queue: StateFlow<List<Song>> = _queue.asStateFlow()

    private val _queueIndex = MutableStateFlow(-1)
    val queueIndex: StateFlow<Int> = _queueIndex.asStateFlow()

    private val _isShuffle = MutableStateFlow(false)
    val isShuffle: StateFlow<Boolean> = _isShuffle.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _gaplessPlayback = MutableStateFlow(true)
    val gaplessPlayback: StateFlow<Boolean> = _gaplessPlayback.asStateFlow()

    private val _sleepTimerMinutesRemaining = MutableStateFlow(0)
    val sleepTimerMinutesRemaining: StateFlow<Int> = _sleepTimerMinutesRemaining.asStateFlow()

    private val _sleepTimerSecondsRemaining = MutableStateFlow(0)
    val sleepTimerSecondsRemaining: StateFlow<Int> = _sleepTimerSecondsRemaining.asStateFlow()

    private val _isSleepTimerActive = MutableStateFlow(false)
    val isSleepTimerActive: StateFlow<Boolean> = _isSleepTimerActive.asStateFlow()

    private val _isSleepTimerFading = MutableStateFlow(false)
    val isSleepTimerFading: StateFlow<Boolean> = _isSleepTimerFading.asStateFlow()

    private val _sleepTimerFadeSeconds = MutableStateFlow(60)
    val sleepTimerFadeSeconds: StateFlow<Int> = _sleepTimerFadeSeconds.asStateFlow()

    private var sleepTimerJob: Job? = null

    private val _crossfadeEnabled = MutableStateFlow(false)
    val crossfadeEnabled: StateFlow<Boolean> = _crossfadeEnabled.asStateFlow()

    private val _crossfadeSeconds = MutableStateFlow(5)
    val crossfadeSeconds: StateFlow<Int> = _crossfadeSeconds.asStateFlow()

    private var crossfadeJob: Job? = null
    private var isFadingOut = false

    private val _appleAutomixEnabled = MutableStateFlow(true)
    val appleAutomixEnabled: StateFlow<Boolean> = _appleAutomixEnabled.asStateFlow()

    private val _appleAutomixSeconds = MutableStateFlow(10)
    val appleAutomixSeconds: StateFlow<Int> = _appleAutomixSeconds.asStateFlow()

    private val _isAutomixBlending = MutableStateFlow(false)
    val isAutomixBlending: StateFlow<Boolean> = _isAutomixBlending.asStateFlow()

    private val _automixIncomingTitle = MutableStateFlow<String?>(null)
    val automixIncomingTitle: StateFlow<String?> = _automixIncomingTitle.asStateFlow()

    private var automixArmedForSongId: String? = null
    private var automixPreparedSong: Song? = null
    private var automixPreparedIndex: Int = -1
    private var automixBlendJob: Job? = null

    private val _smartAutoplayEnabled = MutableStateFlow(true)
    val smartAutoplayEnabled: StateFlow<Boolean> = _smartAutoplayEnabled.asStateFlow()
    var onAutoplayNeeded: (suspend (Song) -> List<Song>)? = null

    fun setSmartAutoplayEnabled(enabled: Boolean) {
        _smartAutoplayEnabled.value = enabled
    }

    private val _isKaraokeModeActive = MutableStateFlow(false)
    val isKaraokeModeActive: StateFlow<Boolean> = _isKaraokeModeActive.asStateFlow()

    fun setKaraokeMode(enabled: Boolean) {
        _isKaraokeModeActive.value = enabled
        if (enabled) {
            equalizerHelper.set10BandLevels(listOf(2, 1, 0, -3, 6, 9, 9, 7, 3, 1))
        } else {
            equalizerHelper.set10BandLevels(listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0))
        }
    }

    private val _isAudioNormalizationEnabled = MutableStateFlow(false)
    val isAudioNormalizationEnabled: StateFlow<Boolean> = _isAudioNormalizationEnabled.asStateFlow()

    fun setAudioNormalizationEnabled(enabled: Boolean) {
        _isAudioNormalizationEnabled.value = enabled
        equalizerHelper.setAudioNormalizationEnabled(enabled)
    }

    private val _isDspEnabled = MutableStateFlow(true)
    val isDspEnabled: StateFlow<Boolean> = _isDspEnabled.asStateFlow()

    private val _preferredAudioQuality = MutableStateFlow("8K Ultra Studio Master (Lossless Hi-Res)")
    val preferredAudioQuality: StateFlow<String> = _preferredAudioQuality.asStateFlow()

    fun setPreferredAudioQuality(quality: String, reloadActiveStream: Boolean = false) {
        if (quality.isNotBlank()) {
            val changed = _preferredAudioQuality.value != quality
            _preferredAudioQuality.value = quality
            if (changed && reloadActiveStream) {
                reloadCurrentTrackQualityPreservingPosition()
            }
        }
    }

    /**
     * Re-prepares the active online stream at the newly chosen bitrate without losing play state
     * or timeline position (skips local files/offline cached tracks since they are already stored).
     */
    fun reloadCurrentTrackQualityPreservingPosition() {
        val song = _currentSong.value ?: return
        if (song.isLocal) return
        val cacheManager = LocalStorageCacheManager.getInstance(context)
        if (cacheManager.getCachedFileUri(song.id) != null) return
        val uri = song.contentUri
        if (!uri.contains("_96.mp4") && !uri.contains("_160.mp4") && !uri.contains("_320.mp4")) return

        try {
            val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val shouldPlay = exoPlayer.playWhenReady || _isPlaying.value
            val currentItemIndex = _queueIndex.value.coerceIn(0, (_queue.value.size - 1).coerceAtLeast(0))
            if (_gaplessPlayback.value && _queue.value.size > 1) {
                val items = _queue.value.map { toMediaItem(it) }
                exoPlayer.setMediaItems(items, currentItemIndex, resumePos)
            } else {
                exoPlayer.setMediaItem(toMediaItem(song), resumePos)
            }
            exoPlayer.prepare()
            exoPlayer.playWhenReady = shouldPlay
            Log.d("PlayerManager", "Reloaded active stream at quality '${_preferredAudioQuality.value}' preserving ${resumePos}ms")
        } catch (e: Exception) {
            Log.w("PlayerManager", "Could not hot-swap stream bitrate: ${e.message}")
        }
    }

    @Volatile private var playbackRetryCount = 0
    @Volatile private var consecutiveErrorCount = 0
    @Volatile private var userRequestedPlayback: Boolean = false
    @Volatile private var activeFallbackSuffixOverride: String? = null
    @Volatile var cachedArtworkBitmap: Bitmap? = null
    private var errorRetryJob: Job? = null
    private var streamResolveJob: Job? = null
    private val attemptedStreamRefreshIds = mutableSetOf<String>()

    private fun qualityTargetSuffix(): String {
        val qualityLower = _preferredAudioQuality.value.lowercase()
        return when {
            qualityLower.contains("data saver") || qualityLower.contains("64") || qualityLower.contains("96") -> "_96.mp4"
            qualityLower.contains("standard") || qualityLower.contains("128") || qualityLower.contains("160") -> "_160.mp4"
            else -> "_320.mp4"
        }
    }

    /**
     * Evaluates safe recovery action for a playback exception without causing infinite retry loops
     * or auto-playing audio when playback was only passively restored while paused.
     */
    internal fun isAutoResumeAllowedOnError(): Boolean {
        return userRequestedPlayback || _isPlaying.value
    }

    internal fun nextFallbackQualitySuffix(currentSuffix: String): String? {
        return when (currentSuffix) {
            "_320.mp4" -> "_160.mp4"
            "_160.mp4" -> "_96.mp4"
            else -> null
        }
    }

    fun applyEqualizerState(
        enabled: Boolean,
        bandLevels: List<Int>,
        bassBoost: Int,
        virtualizer: Int
    ) {
        _isDspEnabled.value = enabled
        equalizerHelper.applyState(enabled, bandLevels, bassBoost, virtualizer)
    }

    fun toggleDsp(): Boolean {
        val newState = !_isDspEnabled.value
        _isDspEnabled.value = newState
        equalizerHelper.setEnabled(newState)
        return newState
    }

    fun setDspEnabled(enabled: Boolean) {
        _isDspEnabled.value = enabled
        equalizerHelper.setEnabled(enabled)
    }

    // Callbacks for statistics and DB history
    var onSongPlaybackCompleted: ((Song) -> Unit)? = null
    var onPlaybackStartRecorded: ((song: Song, source: String) -> Unit)? = null
    var onPlaybackEventRecorded: ((song: Song, durationListenedMs: Long, completionPercent: Float, isSkipped: Boolean, source: String, previousSongId: String?) -> Unit)? = null
    var currentPlaybackSource: String = "DIRECT"

    private val sessionHistoryList = mutableListOf<Song>()
    private val manualQueueIds = mutableSetOf<String>()
    private var lastTransitionSongId: String? = null
    private var lastOutcomeRecordedSongId: String? = null
    private var lastOutcomeRecordedAtMs: Long = 0L
    private var isAutoplayFetching = false

    fun getSessionHistory(): List<Song> = synchronized(sessionHistoryList) { sessionHistoryList.toList() }

    fun getUpcomingManualSongs(): List<Song> {
        val q = _queue.value
        val idx = _queueIndex.value
        if (q.isEmpty() || idx < 0 || idx >= q.lastIndex) return emptyList()
        return q.subList(idx + 1, q.size).filter { manualQueueIds.contains(it.id) }
    }

    fun markSongsAsManual(songIds: Collection<String>) {
        manualQueueIds.addAll(songIds)
    }

    fun clearManualQueue() {
        manualQueueIds.clear()
    }

    fun recordSessionTrack(song: Song) {
        synchronized(sessionHistoryList) {
            if (sessionHistoryList.lastOrNull()?.id != song.id) {
                sessionHistoryList.add(song)
                if (sessionHistoryList.size > 100) {
                    sessionHistoryList.removeAt(0)
                }
            }
        }
    }

    fun recordTrackEnd(song: Song?, isNaturalEnd: Boolean = false) {
        val s = song ?: _currentSong.value ?: return
        val now = System.currentTimeMillis()
        if (lastOutcomeRecordedSongId == s.id && (now - lastOutcomeRecordedAtMs) < 2_500L) {
            return
        }
        val currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val totalDur = if (s.durationMs > 0) s.durationMs else exoPlayer.duration.coerceAtLeast(1L)
        val completion = if (totalDur > 0) (currentPos.toFloat() / totalDur.toFloat()).coerceIn(0f, 1f) else 0f
        val isSkipped = !isNaturalEnd && completion < 0.35f && currentPos < 35_000L
        val effectiveCompletion = if (isNaturalEnd) 1.0f else completion

        lastOutcomeRecordedSongId = s.id
        lastOutcomeRecordedAtMs = now

        val prevId = lastTransitionSongId
        lastTransitionSongId = s.id

        onPlaybackEventRecorded?.invoke(s, currentPos, effectiveCompletion, isSkipped, currentPlaybackSource, prevId)
        onSongPlaybackCompleted?.invoke(s)
    }

    fun resetPlayer() {
        playbackHealthManager.resetPlayer()
        _isPlaying.value = false
    }

    fun dumpDiagnosticLogs() {
        diagnosticLogger.dumpLogsToLogcat("Manual Request")
    }

    private val primaryPlayerListener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            _isPlaying.value = playing
            bassHapticEngine.onPlaybackStateChanged(playing, _currentSong.value)
            if (playing) {
                startProgressTracking()
            } else {
                stopProgressTracking()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            playbackHealthManager.onPlaybackStateChanged(playbackState)
            if (playbackState == Player.STATE_READY) {
                playbackRetryCount = 0
                consecutiveErrorCount = 0
                playbackHealthManager.onPlaybackReady()
                val actualDur = exoPlayer.duration
                if (actualDur > 0L && actualDur != C.TIME_UNSET) {
                    val cur = _currentSong.value
                    if (cur == null || actualDur >= 60_000L || cur.durationMs <= 0L) {
                        _durationMs.value = actualDur
                        if (cur != null && (cur.durationMs <= 0L || kotlin.math.abs(cur.durationMs - actualDur) > 2000L)) {
                            val updatedSong = cur.copy(durationMs = actualDur)
                            _currentSong.value = updatedSong
                            _queue.value = _queue.value.map { if (it.id == cur.id) updatedSong else it }
                        }
                    }
                }
                if (!isFadingOut && !_isSleepTimerFading.value && !_isAutomixBlending.value) {
                    exoPlayer.volume = 1.0f
                }
                equalizerHelper.initSession(exoPlayer.audioSessionId)
                bassHapticEngine.initSession(exoPlayer.audioSessionId)
            } else if (playbackState == Player.STATE_ENDED) {
                if (_isAutomixBlending.value && automixPreparedSong != null && standbyDeck != null) {
                    completeAutomixHandoff()
                } else {
                    _currentSong.value?.let { recordTrackEnd(it, isNaturalEnd = true) }
                    handleTrackEnded()
                }
            }
        }

        /**
         * True Gapless Transition Handler:
         * Fires seamlessly as ExoPlayer transitions between media items in its pre-buffered timeline
         * without stalling, re-buffering, or tearing down audio sinks.
         */
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            playbackRetryCount = 0
            cancelAutomixBlend(restoreVolume = false)
            val rawIndex = exoPlayer.currentMediaItemIndex
            val q = _queue.value
            val mediaId = mediaItem?.mediaId
            val newIndex = if (!mediaId.isNullOrBlank()) {
                q.indexOfFirst { it.id == mediaId }.takeIf { it >= 0 } ?: rawIndex
            } else {
                rawIndex
            }
            if (newIndex in q.indices) {
                val previousSong = _currentSong.value
                if (previousSong != null && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    recordTrackEnd(previousSong, isNaturalEnd = true)
                }

                val nextSong = q[newIndex]
                _queueIndex.value = newIndex
                _currentSong.value = nextSong
                _currentPositionMs.value = 0L
                _durationMs.value = if (nextSong.durationMs > 0) nextSong.durationMs else exoPlayer.duration.coerceAtLeast(0L)
                recordSessionTrack(nextSong)
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
                    onPlaybackStartRecorded?.invoke(nextSong, currentPlaybackSource)
                }
                equalizerHelper.initSession(exoPlayer.audioSessionId)
                bassHapticEngine.initSession(exoPlayer.audioSessionId)
                bassHapticEngine.onPlaybackStateChanged(_isPlaying.value, nextSong)
                playbackRetryCount = 0
                isFadingOut = false

                // If crossfade is explicitly enabled, apply subtle fade-in without muting the track intro
                if (_crossfadeEnabled.value && _crossfadeSeconds.value > 0) {
                    startFadeIn(_crossfadeSeconds.value.coerceAtMost(2))
                } else {
                    exoPlayer.volume = 1.0f
                }

                // Proactively refill Up-Next recommendations when approaching queue end
                if (_smartAutoplayEnabled.value && _repeatMode.value == RepeatMode.OFF && newIndex >= q.size - 2) {
                    triggerSmartAutoplay(q, advanceImmediately = false)
                }

                // Automatically cache newly started track in background for offline playback
                LocalStorageCacheManager.getInstance(context).cacheRecentlyPlayedSong(nextSong)
                fetchAndAttachArtworkBitmap(nextSong)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e("PlayerManager", "Playback error: ${error.message} (code: ${error.errorCode})", error)
            cancelAutomixBlend(restoreVolume = false)
            val shouldAutoResume = isAutoResumeAllowedOnError() || exoPlayer.playWhenReady
            if (!shouldAutoResume) {
                // Track was only passively restored while paused: do NOT auto-play or trigger error loops.
                playbackRetryCount = 0
                consecutiveErrorCount = 0
                _isPlaying.value = false
                exoPlayer.playWhenReady = false
                exoPlayer.stop()
                return
            }

            val savedPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            var cause: Throwable? = error
            var isHttpStatusFailure = false
            while (cause != null) {
                if (cause is HttpDataSource.InvalidResponseCodeException) {
                    isHttpStatusFailure = true
                    break
                }
                cause = cause.cause
            }

            val cur = _currentSong.value
            if (cur != null) {
                // Reject preview clips immediately instead of stepping/looping them
                val uri = cur.contentUri
                if (!cur.isLocal && !isHttpStatusFailure && playbackRetryCount < 1 &&
                    !uri.contains("audio-ssl.itunes.apple.com") && !uri.contains("preview.saavncdn.com")
                ) {
                    playbackRetryCount++
                    Log.w("PlayerManager", "Transient stream drop at ${savedPos}ms, retrying same URL first...")
                    errorRetryJob?.cancel()
                    errorRetryJob = scope.launch {
                        delay(450L)
                        try {
                            if (_currentSong.value?.id == cur.id && isAutoResumeAllowedOnError()) {
                                exoPlayer.prepare()
                                if (savedPos > 0L) {
                                    val idx = exoPlayer.currentMediaItemIndex.coerceAtLeast(0)
                                    exoPlayer.seekTo(idx, savedPos)
                                }
                                exoPlayer.play()
                            }
                        } catch (e: Exception) {
                            Log.e("PlayerManager", "Same-stream position retry failed: ${e.message}")
                        }
                    }
                    return
                }

                if (uri.contains("_96.mp4") || uri.contains("_160.mp4") || uri.contains("_320.mp4")) {
                    val currentEffectiveSuffix = activeFallbackSuffixOverride ?: qualityTargetSuffix()
                    val nextSuffix = nextFallbackQualitySuffix(currentEffectiveSuffix)
                    if (nextSuffix != null) {
                        activeFallbackSuffixOverride = nextSuffix
                        playbackRetryCount = 0
                        Log.w("PlayerManager", "$currentEffectiveSuffix CDN stream failed at ${savedPos}ms, stepping down to $nextSuffix")
                        replaceCurrentMediaItemPreservingQueue(toMediaItem(cur, nextSuffix))
                        exoPlayer.prepare()
                        if (savedPos > 0L) {
                            val idx = exoPlayer.currentMediaItemIndex.coerceAtLeast(0)
                            exoPlayer.seekTo(idx, savedPos)
                        }
                        exoPlayer.play()
                        return
                    }
                }
                // If CDN stream URL is expired or unbridged preview, try resolving a fresh stream once on IO
                if (!cur.isLocal && attemptedStreamRefreshIds.add(cur.id)) {
                    streamResolveJob?.cancel()
                    streamResolveJob = scope.launch {
                        val resolved = try {
                            withContext(Dispatchers.IO) {
                                com.example.data.remote.JioSaavnService.resolvePlayableSong(cur)
                            }
                        } catch (e: Exception) {
                            Log.w("PlayerManager", "Stream re-resolve failed for ${cur.title}: ${e.message}")
                            cur
                        }
                        if (_currentSong.value?.id == cur.id && isAutoResumeAllowedOnError()) {
                            if (resolved.contentUri.isNotBlank() && resolved.isAvailable && resolved.contentUri != cur.contentUri) {
                                _currentSong.value = resolved
                                _queue.value = _queue.value.map { if (it.id == resolved.id) resolved else it }
                                activeFallbackSuffixOverride = null
                                playbackRetryCount = 0
                                replaceCurrentMediaItemPreservingQueue(toMediaItem(resolved))
                                exoPlayer.prepare()
                                if (savedPos > 0L && (resolved.durationMs <= 0L || resolved.durationMs > savedPos + 3_000L)) {
                                    val idx = exoPlayer.currentMediaItemIndex.coerceAtLeast(0)
                                    exoPlayer.seekTo(idx, savedPos)
                                }
                                exoPlayer.play()
                            } else {
                                handleExhaustedTrackError(error, cur, savedPos)
                            }
                        }
                    }
                    return
                }
            }
            handleExhaustedTrackError(error, cur, savedPos)
        }
    }

    private fun attachPrimaryDeck(deck: ExoPlayer) {
        deck.addAnalyticsListener(diagnosticLogger)
        deck.addListener(primaryPlayerListener)
    }

    private fun detachPrimaryDeck(deck: ExoPlayer) {
        try {
            deck.removeListener(primaryPlayerListener)
            deck.removeAnalyticsListener(diagnosticLogger)
        } catch (_: Throwable) {
        }
    }

    init {
        MusicPlayerInitializer.verifyConfiguration(activeDeck)
        playbackHealthManager.startMonitoring()
        attachPrimaryDeck(activeDeck)
    }

    private fun replaceCurrentMediaItemPreservingQueue(replacement: MediaItem) {
        val idx = exoPlayer.currentMediaItemIndex
        if (_gaplessPlayback.value && idx in 0 until exoPlayer.mediaItemCount) {
            exoPlayer.replaceMediaItem(idx, replacement)
        } else {
            exoPlayer.setMediaItem(replacement)
        }
    }

    private fun handleExhaustedTrackError(error: PlaybackException, cur: Song?, savedPos: Long = 0L) {
        if (playbackRetryCount < 1 && cur != null && cur.contentUri.isNotBlank()) {
            playbackRetryCount++
            Log.w("PlayerManager", "Transient playback error, retrying attempt $playbackRetryCount / 1...")
            errorRetryJob?.cancel()
            errorRetryJob = scope.launch {
                delay(800L)
                try {
                    if (_currentSong.value?.id == cur.id && isAutoResumeAllowedOnError()) {
                        exoPlayer.prepare()
                        if (savedPos > 0L) {
                            val idx = exoPlayer.currentMediaItemIndex.coerceAtLeast(0)
                            exoPlayer.seekTo(idx, savedPos)
                        }
                        exoPlayer.play()
                    }
                } catch (e: Exception) {
                    Log.e("PlayerManager", "Auto-retry failed: ${e.message}")
                }
            }
            return
        }
        playbackRetryCount = 0
        consecutiveErrorCount++
        playbackHealthManager.recordPlaybackError(error)
        if (consecutiveErrorCount < 3 && _queue.value.size > 1) {
            Log.w("PlayerManager", "Max playback retries reached for track, smoothly auto-advancing ($consecutiveErrorCount/3)")
            playNext(fromError = true)
        } else {
            Log.w("PlayerManager", "Consecutive playback failures ($consecutiveErrorCount); halting cleanly to avoid error storm.")
            userRequestedPlayback = false
            _isPlaying.value = false
            exoPlayer.playWhenReady = false
            exoPlayer.stop()
        }
    }

    fun toMediaItem(song: Song, qualitySuffixOverride: String? = activeFallbackSuffixOverride): MediaItem {
        val originalUriStr = song.contentUri
        val targetSuffix = qualitySuffixOverride ?: qualityTargetSuffix()
        val selectedQualityUri = if (originalUriStr.contains("_96.mp4") || originalUriStr.contains("_160.mp4") || originalUriStr.contains("_320.mp4")) {
            originalUriStr
                .replace("_96.mp4", targetSuffix)
                .replace("_160.mp4", targetSuffix)
                .replace("_320.mp4", targetSuffix)
        } else {
            originalUriStr
        }

        val mediaMetadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setAlbumTitle(song.album)
            .setArtworkUri(if (song.artworkUri.isNotEmpty()) Uri.parse(song.artworkUri) else null)
            .build()

        // Prioritize local cached file for offline 0ms latency playback if present
        val cacheManager = LocalStorageCacheManager.getInstance(context)
        val cachedUri = cacheManager.getCachedFileUri(song.id)
        val remoteOrLocalUri = if (selectedQualityUri.contains("audio-ssl.itunes.apple.com") ||
            selectedQualityUri.contains("preview.saavncdn.com") ||
            selectedQualityUri.startsWith("sc_transcode://")
        ) {
            Uri.EMPTY
        } else if (selectedQualityUri.isNotBlank()) {
            Uri.parse(selectedQualityUri)
        } else {
            Uri.EMPTY
        }
        val finalUri = cachedUri ?: remoteOrLocalUri
        val uriStr = finalUri.toString().lowercase()
        val builder = MediaItem.Builder()
            .setMediaId(song.id)
            .setUri(finalUri)
            .setMediaMetadata(mediaMetadata)
        if (finalUri != Uri.EMPTY && (uriStr.contains(".m3u8") || uriStr.contains("soundcloud.cloud"))) {
            builder.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
        }
        return builder.build()
    }

    private fun fetchAndAttachArtworkBitmap(song: Song) {
        if (song.artworkUri.isBlank()) return
        scope.launch(Dispatchers.IO) {
            try {
                val loader = coil.Coil.imageLoader(context)
                val request = ImageRequest.Builder(context)
                    .data(song.artworkUri)
                    .size(512, 512)
                    .allowHardware(false)
                    .build()
                val result = (loader.execute(request) as? SuccessResult)?.drawable
                val bitmap = (result as? BitmapDrawable)?.bitmap
                if (bitmap != null) {
                    val notificationThumb = try {
                        Bitmap.createScaledBitmap(bitmap, 192, 192, true)
                    } catch (e: Throwable) {
                        bitmap
                    }
                    cachedArtworkBitmap = notificationThumb
                    val bytes = try {
                        val thumb = Bitmap.createScaledBitmap(bitmap, 96, 96, true)
                        val stream = ByteArrayOutputStream()
                        thumb.compress(Bitmap.CompressFormat.JPEG, 70, stream)
                        stream.toByteArray()
                    } catch (e: Throwable) {
                        null
                    }
                    withContext(Dispatchers.Main) {
                        if (_currentSong.value?.id == song.id) {
                            val metadataBuilder = MediaMetadata.Builder()
                                .setTitle(song.title)
                                .setArtist(song.artist)
                                .setAlbumTitle(song.album)
                                .setArtworkUri(Uri.parse(song.artworkUri))
                            if (bytes != null) {
                                metadataBuilder.setArtworkData(bytes)
                            }
                            exoPlayer.setPlaylistMetadata(metadataBuilder.build())
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("PlayerManager", "Failed to cache artwork bitmap for system media notification: ${e.message}")
            }
        }
    }

    /**
     * Plays a song with gapless timeline configuration.
     * When newQueue is provided, the full list of media items is committed to ExoPlayer's
     * timeline so background preloading of subsequent audio streams occurs automatically.
     */
    private fun startPlaybackService() {
        try {
            val intent = Intent(context, com.example.playback.service.MusicPlaybackService::class.java).apply {
                action = com.example.playback.service.MusicPlaybackService.ACTION_REFRESH_NOTIFICATION
            }
            if (com.example.playback.service.MusicPlaybackService.isServiceRunning) {
                context.startService(intent)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                androidx.core.content.ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        } catch (t: Throwable) {
            Log.e("PlayerManager", "Primary start MusicPlaybackService failed, retrying foreground start", t)
            try {
                val fallbackIntent = Intent(context, com.example.playback.service.MusicPlaybackService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    androidx.core.content.ContextCompat.startForegroundService(context, fallbackIntent)
                } else {
                    context.startService(fallbackIntent)
                }
            } catch (e: Throwable) {
                Log.e("PlayerManager", "Fallback startService failed", e)
            }
        }
    }

    private fun getSmartNextIndex(queue: List<Song>, currentIndex: Int): Int {
        if (queue.size <= 1) return 0
        val current = _currentSong.value ?: queue.getOrNull(currentIndex)
        val recentIds = getSessionHistory().takeLast(20).map { it.id }.toSet()
        val unplayedIndices = queue.indices.filter { it != currentIndex && !recentIds.contains(queue[it].id) }
        val remainingIndices = unplayedIndices.ifEmpty { queue.indices.filter { it != currentIndex } }
        if (remainingIndices.isEmpty()) return 0
        if (current == null) return remainingIndices.random()

        val scored = remainingIndices.map { idx ->
            idx to calculateAffinityScore(current, queue[idx])
        }.sortedByDescending { it.second }

        // Sample randomly from top half of affinity-compatible tracks so Shuffle never locks onto 1-2 tracks
        val topK = scored.take(maxOf(3, (scored.size + 1) / 2))
        return topK.random().first
    }

    fun restoreLastPlayedSong(song: Song, newQueue: List<Song>? = null) {
        if (_currentSong.value != null) return // Already loaded or playing
        val effectiveQueue = if (newQueue != null && newQueue.isNotEmpty()) {
            newQueue
        } else {
            listOf(song)
        }

        userRequestedPlayback = false
        activeFallbackSuffixOverride = null
        _queue.value = effectiveQueue
        val targetIndex = effectiveQueue.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        _queueIndex.value = targetIndex
        _currentSong.value = song
        _currentPositionMs.value = 0L
        _durationMs.value = song.durationMs
        _isPlaying.value = false

        try {
            exoPlayer.playWhenReady = false
            // Passively load only the current song into ExoPlayer at cold start to keep Main Thread startup instantaneous
            exoPlayer.setMediaItem(toMediaItem(song))
            val isLocalOrCached = song.isLocal || LocalStorageCacheManager.getInstance(context).getCachedFileUri(song.id) != null
            if (isLocalOrCached) {
                exoPlayer.prepare()
            }
            exoPlayer.pause()
            Log.d("PlayerManager", "Restored last played song into player: ${song.title}")
        } catch (e: Exception) {
            Log.e("PlayerManager", "Failed to restore last song into ExoPlayer: ${e.message}")
        }
    }

    fun playSong(song: Song, newQueue: List<Song>? = null) {
        playSongInternal(song, newQueue, resetErrorStreak = true)
    }

    private fun playSongInternal(song: Song, newQueue: List<Song>? = null, resetErrorStreak: Boolean) {
        cancelAutomixBlend(restoreVolume = true)
        userRequestedPlayback = true
        activeFallbackSuffixOverride = null
        errorRetryJob?.cancel()
        streamResolveJob?.cancel()
        if (resetErrorStreak) {
            attemptedStreamRefreshIds.remove(song.id)
        }
        val rawQueue = if (newQueue != null && newQueue.isNotEmpty()) {
            newQueue.distinctBy { it.id }
        } else if (_queue.value.none { it.id == song.id }) {
            (_queue.value + song).distinctBy { it.id }
        } else {
            _queue.value.distinctBy { it.id }
        }

        // Preserve explicit playlist/curated order without destructively re-sorting into static loops
        val effectiveQueue = if (rawQueue.any { it.id == song.id }) {
            rawQueue
        } else {
            listOf(song) + rawQueue
        }

        _queue.value = effectiveQueue
        val targetIndex = effectiveQueue.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        _queueIndex.value = targetIndex
        _currentSong.value = song
        _currentPositionMs.value = 0L
        _durationMs.value = song.durationMs

        recordSessionTrack(song)
        onPlaybackStartRecorded?.invoke(song, currentPlaybackSource)

        playbackRetryCount = 0
        if (resetErrorStreak) {
            consecutiveErrorCount = 0
        }
        isFadingOut = false

        // Automatically cache recently played track in background for offline playback
        LocalStorageCacheManager.getInstance(context).cacheRecentlyPlayedSong(song)

        if (_gaplessPlayback.value) {
            // Gapless Engine: Commit full playlist to ExoPlayer timeline
            val mediaItems = effectiveQueue.map { toMediaItem(it) }
            exoPlayer.setMediaItems(mediaItems, targetIndex, 0L)
        } else {
            // Single-item fallback mode
            exoPlayer.setMediaItem(toMediaItem(song))
        }

        exoPlayer.prepare()
        crossfadeJob?.cancel()
        if (_crossfadeEnabled.value && _crossfadeSeconds.value > 0) {
            startFadeIn(_crossfadeSeconds.value.coerceAtMost(2))
        } else {
            exoPlayer.volume = 1.0f
        }
        audioFocusManager.onUserPlaybackStarted()
        audioFocusManager.requestAudioFocus()
        startPlaybackService()
        fetchAndAttachArtworkBitmap(song)
        Log.d("PlayerManager", "Playing song: ${song.title}, uri: ${song.contentUri}")
        exoPlayer.play()
        Log.d("PlayerManager", "Play requested, exoPlayer is playing: ${exoPlayer.isPlaying}, playbackState: ${exoPlayer.playbackState}")
    }

    fun updateCurrentSongFavorite(isFav: Boolean) {
        val current = _currentSong.value ?: return
        _currentSong.value = current.copy(isFavorite = isFav)
        _queue.value = _queue.value.map {
            if (it.id == current.id) it.copy(isFavorite = isFav) else it
        }
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying || exoPlayer.playWhenReady) {
            pausePlayback()
        } else {
            resumePlayback()
        }
    }

    fun pausePlayback() {
        cancelAutomixBlend(restoreVolume = true)
        userRequestedPlayback = false
        audioFocusManager.onUserPaused()
        exoPlayer.pause()
    }

    fun resumePlayback() {
        userRequestedPlayback = true
        consecutiveErrorCount = 0
        playbackRetryCount = 0
        audioFocusManager.onUserPlaybackStarted()
        audioFocusManager.requestAudioFocus()
        startPlaybackService()
        exoPlayer.volume = 1.0f
        if (exoPlayer.playbackState == Player.STATE_IDLE && _currentSong.value != null) {
            exoPlayer.prepare()
        } else if (exoPlayer.playbackState == Player.STATE_ENDED) {
            exoPlayer.seekTo(0)
        }
        if (_currentSong.value == null && _queue.value.isNotEmpty()) {
            playSong(_queue.value.first())
        } else {
            exoPlayer.play()
        }
    }

    fun playNext(fromError: Boolean = false) {
        cancelAutomixBlend(restoreVolume = true)
        val q = _queue.value
        if (q.isEmpty()) return
        userRequestedPlayback = true
        activeFallbackSuffixOverride = null
        errorRetryJob?.cancel()
        if (!fromError) {
            consecutiveErrorCount = 0
            playbackRetryCount = 0
        }
        recordTrackEnd(_currentSong.value, isNaturalEnd = false)

        if (_isShuffle.value) {
            val nextIndex = getSmartNextIndex(q, _queueIndex.value)
            _queueIndex.value = nextIndex
            _currentSong.value = q[nextIndex]
            if (_gaplessPlayback.value && exoPlayer.mediaItemCount == q.size) {
                exoPlayer.seekToDefaultPosition(nextIndex)
                if (exoPlayer.playbackState == Player.STATE_IDLE) {
                    exoPlayer.prepare()
                }
                exoPlayer.play()
            } else {
                playSongInternal(q[nextIndex], q, resetErrorStreak = !fromError)
            }
        } else if (_gaplessPlayback.value && exoPlayer.mediaItemCount == q.size) {
            if (exoPlayer.hasNextMediaItem()) {
                exoPlayer.seekToNextMediaItem()
                if (exoPlayer.playbackState == Player.STATE_IDLE) {
                    exoPlayer.prepare()
                }
                exoPlayer.play()
            } else if (_repeatMode.value == RepeatMode.ALL) {
                exoPlayer.seekToDefaultPosition(0)
                if (exoPlayer.playbackState == Player.STATE_IDLE) {
                    exoPlayer.prepare()
                }
                exoPlayer.play()
            } else if (_smartAutoplayEnabled.value && !fromError) {
                triggerSmartAutoplay(q, advanceImmediately = true)
            }
        } else {
            var nextIndex = _queueIndex.value + 1
            if (nextIndex >= q.size) {
                if (_repeatMode.value == RepeatMode.ALL) {
                    nextIndex = 0
                } else if (_smartAutoplayEnabled.value && !fromError) {
                    triggerSmartAutoplay(q, advanceImmediately = true)
                    return
                } else {
                    return
                }
            }
            if (nextIndex in q.indices) {
                playSongInternal(q[nextIndex], q, resetErrorStreak = !fromError)
            }
        }
    }

    private fun triggerSmartAutoplay(currentQueue: List<Song>, advanceImmediately: Boolean = true) {
        if (isAutoplayFetching) return
        val lastSong = _currentSong.value ?: currentQueue.lastOrNull() ?: return
        isAutoplayFetching = true
        scope.launch {
            try {
                val recommendations = onAutoplayNeeded?.invoke(lastSong) ?: emptyList()
                val currentIds = _queue.value.map { it.id }.toSet()
                val unplayed = recommendations.filter { rec ->
                    rec.id != lastSong.id && !currentIds.contains(rec.id) && rec.isAvailable && rec.contentUri.isNotBlank()
                }
                if (unplayed.isNotEmpty()) {
                    val toAppend = unplayed.take(6)
                    toAppend.forEach { appendAutoSongToQueue(it) }
                    if (advanceImmediately) {
                        val nextToPlay = toAppend.first()
                        val idx = _queue.value.indexOfFirst { it.id == nextToPlay.id }
                        if (idx >= 0 && _gaplessPlayback.value && exoPlayer.mediaItemCount == _queue.value.size) {
                            exoPlayer.seekToDefaultPosition(idx)
                            exoPlayer.play()
                        } else {
                            playSong(nextToPlay, _queue.value)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("PlayerManager", "Failed to trigger smart autoplay: ${e.message}")
            } finally {
                isAutoplayFetching = false
            }
        }
    }

    private fun appendAutoSongToQueue(song: Song) {
        if (_queue.value.any { it.id == song.id }) return
        _queue.value = _queue.value + song
        if (_gaplessPlayback.value) {
            exoPlayer.addMediaItem(toMediaItem(song))
        }
    }

    /**
     * Replaces only non-manual upcoming auto-recommended tracks without interrupting
     * the currently playing song or overwriting manually queued items.
     */
    fun updateAutoRecommendedTail(currentSeedId: String, newRecommendations: List<Song>) {
        val current = _currentSong.value ?: return
        if (current.id != currentSeedId) return
        val q = _queue.value
        val curIdx = _queueIndex.value.coerceIn(0, q.lastIndex.coerceAtLeast(0))

        val playedAndCurrent = q.take(curIdx + 1)
        val upcomingManual = q.drop(curIdx + 1).filter { manualQueueIds.contains(it.id) }
        val existingIds = (playedAndCurrent + upcomingManual).map { it.id }.toMutableSet()

        val freshAuto = newRecommendations.filter { rec ->
            rec.isAvailable && rec.contentUri.isNotBlank() && existingIds.add(rec.id)
        }.take(8)

        val updatedQueue = playedAndCurrent + upcomingManual + freshAuto
        if (updatedQueue == q) return

        _queue.value = updatedQueue
        if (_gaplessPlayback.value) {
            try {
                // Keep currently playing item uninterrupted; replace trailing items in ExoPlayer
                val currentCount = exoPlayer.mediaItemCount
                val playerIdx = exoPlayer.currentMediaItemIndex.takeIf { it in 0 until currentCount } ?: curIdx
                if (playerIdx + 1 < currentCount) {
                    exoPlayer.removeMediaItems(playerIdx + 1, currentCount)
                }
                val newTailItems = (upcomingManual + freshAuto).map { toMediaItem(it) }
                if (newTailItems.isNotEmpty()) {
                    exoPlayer.addMediaItems(newTailItems)
                }
            } catch (e: Exception) {
                Log.w("PlayerManager", "Non-disruptive tail update error: ${e.message}")
            }
        }
    }

    fun playPrevious() {
        cancelAutomixBlend(restoreVolume = true)
        val q = _queue.value
        if (q.isEmpty()) return
        userRequestedPlayback = true
        activeFallbackSuffixOverride = null
        consecutiveErrorCount = 0
        playbackRetryCount = 0

        // If played more than 3 seconds, restart current track
        if (exoPlayer.currentPosition > 3000) {
            exoPlayer.seekTo(0)
            _currentPositionMs.value = 0
            return
        }

        if (_gaplessPlayback.value && exoPlayer.mediaItemCount == q.size) {
            if (exoPlayer.hasPreviousMediaItem()) {
                exoPlayer.seekToPreviousMediaItem()
                if (exoPlayer.playbackState == Player.STATE_IDLE) {
                    exoPlayer.prepare()
                }
                exoPlayer.play()
            } else if (_repeatMode.value == RepeatMode.ALL) {
                exoPlayer.seekToDefaultPosition(q.size - 1)
                if (exoPlayer.playbackState == Player.STATE_IDLE) {
                    exoPlayer.prepare()
                }
                exoPlayer.play()
            } else {
                exoPlayer.seekTo(0)
            }
        } else {
            var prevIndex = _queueIndex.value - 1
            if (prevIndex < 0) {
                prevIndex = if (_repeatMode.value == RepeatMode.ALL) q.size - 1 else 0
            }
            if (prevIndex in q.indices) {
                playSong(q[prevIndex], q)
            }
        }
    }

    fun seekTo(positionMs: Long) {
        cancelAutomixBlend(restoreVolume = true)
        exoPlayer.seekTo(positionMs)
        _currentPositionMs.value = positionMs
    }

    fun toggleShuffle() {
        val newShuffle = !_isShuffle.value
        _isShuffle.value = newShuffle
        // Always keep ExoPlayer's internal shuffleModeEnabled = false so PlayerManager's
        // smart shuffle index and UI currentSong stay 100% synchronized.
        exoPlayer.shuffleModeEnabled = false
    }

    fun cycleRepeatMode() {
        val nextMode = when (_repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _repeatMode.value = nextMode
        exoPlayer.repeatMode = when (nextMode) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
    }

    fun addToQueue(song: Song) {
        if (!song.isAvailable || song.contentUri.isBlank()) return
        manualQueueIds.add(song.id)
        val curIdx = _queueIndex.value.coerceAtLeast(0)
        // Prevent duplicate upcoming queue entries
        val upcomingDuplicates = _queue.value.drop(curIdx + 1).any { it.id == song.id }
        if (upcomingDuplicates) return

        _queue.value = _queue.value + song
        if (_gaplessPlayback.value) {
            exoPlayer.addMediaItem(toMediaItem(song))
        }
    }

    fun playNextInQueue(song: Song) {
        if (!song.isAvailable || song.contentUri.isBlank()) return
        manualQueueIds.add(song.id)
        val currentList = _queue.value.toMutableList()
        val curIdx = _queueIndex.value.coerceAtLeast(-1)
        // Remove duplicate in upcoming tail before inserting right after current track
        val existingUpcomingIdx = currentList.indexOfFirst { it.id == song.id }
        if (existingUpcomingIdx > curIdx) {
            currentList.removeAt(existingUpcomingIdx)
            if (_gaplessPlayback.value && existingUpcomingIdx in 0 until exoPlayer.mediaItemCount) {
                exoPlayer.removeMediaItem(existingUpcomingIdx)
            }
        }
        val insertIndex = (curIdx + 1).coerceIn(0, currentList.size)
        currentList.add(insertIndex, song)
        _queue.value = currentList
        if (_gaplessPlayback.value) {
            exoPlayer.addMediaItem(insertIndex, toMediaItem(song))
        }
    }

    fun removeSongIdFromUpcomingQueue(songId: String) {
        val currentList = _queue.value
        val curIdx = _queueIndex.value.coerceAtLeast(0)
        val targetIdx = currentList.indexOfFirst { it.id == songId }
        if (targetIdx > curIdx) {
            removeFromQueue(targetIdx)
        }
    }

    fun removeFromQueue(index: Int) {
        val currentList = _queue.value.toMutableList()
        if (index in currentList.indices) {
            currentList.removeAt(index)
            _queue.value = currentList
            if (_gaplessPlayback.value && index in 0 until exoPlayer.mediaItemCount) {
                exoPlayer.removeMediaItem(index)
            }
            if (index < _queueIndex.value) {
                _queueIndex.value -= 1
            } else if (index == _queueIndex.value && currentList.isNotEmpty()) {
                val newIndex = index.coerceAtMost(currentList.size - 1)
                _queueIndex.value = newIndex
                playSong(currentList[newIndex], currentList)
            }
        }
    }

    fun reorderQueue(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        val currentList = _queue.value.toMutableList()
        if (fromIndex in currentList.indices && toIndex in currentList.indices) {
            val moved = currentList.removeAt(fromIndex)
            currentList.add(toIndex, moved)
            _queue.value = currentList
            if (_gaplessPlayback.value && fromIndex in 0 until exoPlayer.mediaItemCount && toIndex in 0 until exoPlayer.mediaItemCount) {
                try {
                    exoPlayer.moveMediaItem(fromIndex, toIndex)
                } catch (e: Exception) {
                    Log.w("PlayerManager", "Failed to move media item in ExoPlayer: ${e.message}")
                }
            }
            if (_queueIndex.value == fromIndex) {
                _queueIndex.value = toIndex
            } else if (fromIndex < _queueIndex.value && toIndex >= _queueIndex.value) {
                _queueIndex.value -= 1
            } else if (fromIndex > _queueIndex.value && toIndex <= _queueIndex.value) {
                _queueIndex.value += 1
            }
        }
    }

    fun clearQueue() {
        _queue.value = emptyList()
        _queueIndex.value = -1
        exoPlayer.clearMediaItems()
        exoPlayer.stop()
        _isPlaying.value = false
        _currentSong.value = null
    }

    fun stopAndClear() {
        try {
            cancelAutomixBlend(restoreVolume = false)
            userRequestedPlayback = false
            activeFallbackSuffixOverride = null
            audioFocusManager.onUserPaused()
            exoPlayer.pause()
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            _isPlaying.value = false
            _currentSong.value = null
            stopProgressTracking()
        } catch (e: Exception) {
            Log.w("PlayerManager", "Error stopping player: ${e.message}")
        }
    }

    /**
     * Atomically swaps the active playback queue with a newly reordered/smart-shuffled playlist,
     * maintaining continuity of the currently playing track.
     */
    fun replaceQueue(newQueue: List<Song>) {
        if (newQueue.isEmpty()) return
        val current = _currentSong.value
        val newIndex = if (current != null) {
            newQueue.indexOfFirst { it.id == current.id }.takeIf { it >= 0 } ?: 0
        } else {
            0
        }
        _queue.value = newQueue
        _queueIndex.value = newIndex
        if (_gaplessPlayback.value) {
            val mediaItems = newQueue.map { toMediaItem(it) }
            val currentPos = exoPlayer.currentPosition
            val isCurrentlyPlaying = exoPlayer.isPlaying
            exoPlayer.setMediaItems(mediaItems, newIndex, currentPos)
            exoPlayer.prepare()
            if (isCurrentlyPlaying) {
                exoPlayer.play()
            }
        }
    }

    fun setGaplessPlayback(enabled: Boolean) {
        _gaplessPlayback.value = enabled
        if (enabled) {
            val q = _queue.value
            val currentIdx = _queueIndex.value
            if (q.isNotEmpty() && exoPlayer.mediaItemCount != q.size) {
                val mediaItems = q.map { toMediaItem(it) }
                val currentPos = exoPlayer.currentPosition
                val isCurrentlyPlaying = exoPlayer.isPlaying
                exoPlayer.setMediaItems(mediaItems, currentIdx.coerceIn(0, mediaItems.lastIndex), currentPos)
                exoPlayer.prepare()
                if (isCurrentlyPlaying) {
                    exoPlayer.play()
                }
            }
        }
    }

    fun setSleepTimer(minutes: Int, fadeSeconds: Int = 60, isEndOfTrack: Boolean = false) {
        cancelSleepTimer()
        if (minutes <= 0 && !isEndOfTrack) {
            return
        }

        _isSleepTimerActive.value = true
        _sleepTimerFadeSeconds.value = fadeSeconds

        sleepTimerJob = scope.launch {
            if (isEndOfTrack) {
                _sleepTimerMinutesRemaining.value = 999
                _sleepTimerSecondsRemaining.value = 999
                while (isActive) {
                    val currentPos = exoPlayer.currentPosition
                    val duration = _durationMs.value
                    if (duration > 0) {
                        val remainingMs = duration - currentPos
                        val fadeWindowMs = fadeSeconds * 1000L
                        if (remainingMs in 1..fadeWindowMs) {
                            _isSleepTimerFading.value = true
                            val fraction = (remainingMs.toFloat() / fadeWindowMs.toFloat()).coerceIn(0f, 1f)
                            exoPlayer.volume = fraction * fraction
                        } else if (remainingMs <= 0 || !exoPlayer.isPlaying) {
                            break
                        }
                    }
                    delay(500)
                }
            } else {
                var totalSeconds = minutes * 60
                _sleepTimerSecondsRemaining.value = totalSeconds
                _sleepTimerMinutesRemaining.value = (totalSeconds + 59) / 60

                val effectiveFadeSec = fadeSeconds.coerceAtMost(totalSeconds)

                while (totalSeconds > 0 && isActive) {
                    delay(1000)
                    totalSeconds -= 1
                    _sleepTimerSecondsRemaining.value = totalSeconds
                    _sleepTimerMinutesRemaining.value = (totalSeconds + 59) / 60

                    if (effectiveFadeSec > 0 && totalSeconds <= effectiveFadeSec) {
                        _isSleepTimerFading.value = true
                        val fraction = (totalSeconds.toFloat() / effectiveFadeSec.toFloat()).coerceIn(0f, 1f)
                        exoPlayer.volume = fraction * fraction
                    }
                }
            }

            if (isActive) {
                exoPlayer.pause()
                exoPlayer.volume = 1.0f
                _isPlaying.value = false
                _isSleepTimerActive.value = false
                _isSleepTimerFading.value = false
                _sleepTimerSecondsRemaining.value = 0
                _sleepTimerMinutesRemaining.value = 0
            }
        }
    }

    fun addSleepTimerMinutes(minutesToAdd: Int) {
        if (!_isSleepTimerActive.value) {
            setSleepTimer(minutesToAdd, _sleepTimerFadeSeconds.value)
            return
        }
        val currentSec = _sleepTimerSecondsRemaining.value
        val newSec = currentSec + (minutesToAdd * 60)
        _sleepTimerSecondsRemaining.value = newSec
        _sleepTimerMinutesRemaining.value = (newSec + 59) / 60
        if (newSec > _sleepTimerFadeSeconds.value) {
            _isSleepTimerFading.value = false
            exoPlayer.volume = 1.0f
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        exoPlayer.volume = 1.0f
        _isSleepTimerActive.value = false
        _isSleepTimerFading.value = false
        _sleepTimerSecondsRemaining.value = 0
        _sleepTimerMinutesRemaining.value = 0
    }

    private fun handleTrackEnded() {
        when (_repeatMode.value) {
            RepeatMode.ONE -> {
                exoPlayer.seekTo(0)
                exoPlayer.play()
            }
            RepeatMode.ALL, RepeatMode.OFF -> {
                playNext()
            }
        }
    }

    private fun startProgressTracking() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                _currentPositionMs.value = currentPos
                val rawDur = exoPlayer.duration
                val actualDuration = if (rawDur > 0L && rawDur != C.TIME_UNSET) rawDur else _durationMs.value
                if (actualDuration > 0L) {
                    _durationMs.value = actualDuration
                }
                val currentSongObj = _currentSong.value
                if (actualDuration >= 90_000L && currentSongObj != null && !_isSleepTimerFading.value) {
                    val remainingMs = actualDuration - currentPos
                    val automixOverlapMs = (_appleAutomixSeconds.value.coerceIn(4, 15)) * 1000L
                    if (_appleAutomixEnabled.value && _repeatMode.value != RepeatMode.ONE) {
                        val armWindowMs = automixOverlapMs + 4_500L
                        if (remainingMs in (automixOverlapMs + 400L)..armWindowMs &&
                            automixArmedForSongId != currentSongObj.id
                        ) {
                            armStandbyDeckForAutomix(currentSongObj)
                        } else if (remainingMs in 900L..automixOverlapMs &&
                            !_isAutomixBlending.value &&
                            automixPreparedSong != null &&
                            standbyDeck != null
                        ) {
                            beginDualDeckAutomixOverlap(remainingMs, automixOverlapMs)
                        }
                    } else if (_crossfadeEnabled.value && _crossfadeSeconds.value > 0) {
                        val crossfadeThreshold = (_crossfadeSeconds.value * 1000L).coerceIn(800L, 2_200L)
                        if (remainingMs in 300L..crossfadeThreshold && !isFadingOut) {
                            isFadingOut = true
                            startFadeOut(remainingMs)
                        }
                    }
                }
                delay(500)
            }
        }
    }

    private fun resolveNextTrackForAutomix(): Pair<Int, Song>? {
        val q = _queue.value
        if (q.size <= 1) return null
        val curIdx = _queueIndex.value.coerceIn(0, q.lastIndex)
        val nextIdx = when {
            _repeatMode.value == RepeatMode.ONE -> return null
            _isShuffle.value -> getSmartNextIndex(q, curIdx)
            curIdx + 1 < q.size -> curIdx + 1
            _repeatMode.value == RepeatMode.ALL -> 0
            else -> return null
        }
        val candidate = q.getOrNull(nextIdx) ?: return null
        if (!candidate.isAvailable || candidate.contentUri.isBlank() || candidate.id == q[curIdx].id) return null
        return nextIdx to candidate
    }

    private fun armStandbyDeckForAutomix(currentSong: Song) {
        val nextTarget = resolveNextTrackForAutomix() ?: return
        val (nextIdx, nextSong) = nextTarget
        try {
            val deck = standbyDeck ?: MusicPlayerInitializer.createExoPlayer(context).apply {
                setHandleAudioBecomingNoisy(false)
            }.also { standbyDeck = it }
            automixArmedForSongId = currentSong.id
            automixPreparedIndex = nextIdx
            automixPreparedSong = nextSong
            deck.playWhenReady = false
            deck.volume = 0f
            deck.setMediaItem(toMediaItem(nextSong))
            deck.prepare()
            Log.d("PlayerManager", "Seamless Track Sync armed standby track '${nextSong.title}' after '${currentSong.title}'")
        } catch (e: Exception) {
            Log.w("PlayerManager", "Failed to arm standby deck for AutoMix: ${e.message}")
            automixArmedForSongId = null
            automixPreparedSong = null
            automixPreparedIndex = -1
        }
    }

    private fun beginDualDeckAutomixOverlap(initialRemainingMs: Long, configuredOverlapMs: Long) {
        val incoming = standbyDeck ?: return
        val nextSong = automixPreparedSong ?: return
        automixBlendJob?.cancel()
        _isAutomixBlending.value = true
        _automixIncomingTitle.value = nextSong.title

        try {
            val currentItemIdx = activeDeck.currentMediaItemIndex
            if (currentItemIdx >= 0 && currentItemIdx + 1 < activeDeck.mediaItemCount) {
                activeDeck.removeMediaItems(currentItemIdx + 1, activeDeck.mediaItemCount)
            }
            incoming.seekTo(0L)
            incoming.volume = 0.05f
            incoming.play()
        } catch (e: Exception) {
            Log.w("PlayerManager", "Dual-deck start failed, cancelling AutoMix blend: ${e.message}")
            cancelAutomixBlend(restoreVolume = true)
            return
        }

        val blendDurationMs = minOf(configuredOverlapMs, (initialRemainingMs - 250L).coerceAtLeast(1500L))
        val blendStartWallMs = System.currentTimeMillis()
        automixBlendJob = scope.launch {
            while (isActive && _isAutomixBlending.value) {
                if (!_appleAutomixEnabled.value || !userRequestedPlayback || !activeDeck.isPlaying) {
                    cancelAutomixBlend(restoreVolume = true)
                    return@launch
                }
                val elapsed = (System.currentTimeMillis() - blendStartWallMs).coerceAtLeast(0L)
                val progress = (elapsed.toFloat() / blendDurationMs.toFloat()).coerceIn(0f, 1f)
                val angle = progress * (Math.PI / 2.0)
                val outgoingVol = kotlin.math.cos(angle).toFloat().coerceIn(0f, 1f)
                val incomingVol = kotlin.math.sin(angle).toFloat().coerceIn(0.05f, 1f)
                activeDeck.volume = outgoingVol
                incoming.volume = incomingVol
                if (progress >= 1.0f) {
                    completeAutomixHandoff()
                    return@launch
                }
                delay(50L)
            }
        }
    }

    private fun completeAutomixHandoff() {
        val promotedDeck = standbyDeck ?: return
        val nextSong = automixPreparedSong ?: return
        val nextIndex = automixPreparedIndex
        automixBlendJob?.cancel()
        automixBlendJob = null
        _isAutomixBlending.value = false
        _automixIncomingTitle.value = null
        automixArmedForSongId = null
        automixPreparedSong = null
        automixPreparedIndex = -1
        isFadingOut = false

        _currentSong.value?.let { recordTrackEnd(it, isNaturalEnd = true) }

        val outgoingDeck = activeDeck
        detachPrimaryDeck(outgoingDeck)
        try {
            outgoingDeck.volume = 1.0f
            outgoingDeck.playWhenReady = false
            outgoingDeck.pause()
            outgoingDeck.stop()
            outgoingDeck.clearMediaItems()
        } catch (_: Throwable) {
        }

        activeDeck = promotedDeck
        standbyDeck = outgoingDeck
        try {
            outgoingDeck.setHandleAudioBecomingNoisy(false)
        } catch (_: Exception) {}
        try {
            activeDeck.setHandleAudioBecomingNoisy(true)
        } catch (_: Exception) {}
        activeDeck.volume = 1.0f
        attachPrimaryDeck(activeDeck)
        onActiveDeckSwapped?.invoke(outgoingDeck, activeDeck)

        val q = _queue.value
        val resolvedIndex = if (nextIndex in q.indices && q[nextIndex].id == nextSong.id) {
            nextIndex
        } else {
            q.indexOfFirst { it.id == nextSong.id }.coerceAtLeast(0)
        }
        _queueIndex.value = resolvedIndex
        _currentSong.value = nextSong
        _currentPositionMs.value = activeDeck.currentPosition.coerceAtLeast(0L)
        val deckDur = activeDeck.duration
        _durationMs.value = if (nextSong.durationMs > 0L) nextSong.durationMs else if (deckDur > 0L && deckDur != C.TIME_UNSET) deckDur else 0L
        recordSessionTrack(nextSong)
        onPlaybackStartRecorded?.invoke(nextSong, currentPlaybackSource)
        equalizerHelper.initSession(activeDeck.audioSessionId)
        bassHapticEngine.initSession(activeDeck.audioSessionId)
        bassHapticEngine.onPlaybackStateChanged(true, nextSong)
        LocalStorageCacheManager.getInstance(context).cacheRecentlyPlayedSong(nextSong)
        fetchAndAttachArtworkBitmap(nextSong)

        if (_gaplessPlayback.value && q.size > 1 && resolvedIndex in q.indices) {
            try {
                val beforeItems = q.take(resolvedIndex).map { toMediaItem(it) }
                val afterItems = q.drop(resolvedIndex + 1).map { toMediaItem(it) }
                if (beforeItems.isNotEmpty()) {
                    activeDeck.addMediaItems(0, beforeItems)
                }
                if (afterItems.isNotEmpty()) {
                    activeDeck.addMediaItems(afterItems)
                }
            } catch (e: Exception) {
                Log.w("PlayerManager", "Post-AutoMix queue sync skipped: ${e.message}")
            }
        }

        if (_smartAutoplayEnabled.value && _repeatMode.value == RepeatMode.OFF && resolvedIndex >= q.size - 2) {
            triggerSmartAutoplay(q, advanceImmediately = false)
        }
    }

    internal fun cancelAutomixBlend(restoreVolume: Boolean = true) {
        automixBlendJob?.cancel()
        automixBlendJob = null
        _isAutomixBlending.value = false
        _automixIncomingTitle.value = null
        automixArmedForSongId = null
        automixPreparedSong = null
        automixPreparedIndex = -1
        standbyDeck?.let { deck ->
            try {
                deck.playWhenReady = false
                deck.pause()
                deck.stop()
                deck.clearMediaItems()
                deck.volume = 1.0f
            } catch (_: Throwable) {
            }
        }
        if (restoreVolume && !_isSleepTimerFading.value && !isFadingOut) {
            activeDeck.volume = 1.0f
        }
    }

    fun setAppleAutomix(enabled: Boolean, seconds: Int = _appleAutomixSeconds.value) {
        _appleAutomixEnabled.value = enabled
        _appleAutomixSeconds.value = seconds.coerceIn(4, 15)
        if (!enabled) {
            cancelAutomixBlend(restoreVolume = true)
        }
    }

    private fun stopProgressTracking() {
        progressJob?.cancel()
        progressJob = null
    }

    fun setCrossfade(enabled: Boolean, seconds: Int) {
        _crossfadeEnabled.value = enabled
        _crossfadeSeconds.value = seconds
        if (!enabled || seconds <= 0) {
            crossfadeJob?.cancel()
            exoPlayer.volume = 1.0f
            playbackRetryCount = 0
        consecutiveErrorCount = 0
        isFadingOut = false
        }
    }

    fun previewCrossfade(durationSeconds: Int) {
        crossfadeJob?.cancel()
        crossfadeJob = scope.launch {
            val totalSteps = 10
            val effectiveSeconds = durationSeconds.coerceIn(1, 12)
            val halfDurationMs = ((effectiveSeconds * 1000L) / 2).coerceIn(300L, 1500L)
            val stepDelay = (halfDurationMs / totalSteps).coerceAtLeast(30L)

            // Fade down
            for (i in totalSteps downTo 1) {
                exoPlayer.volume = (i.toFloat() / totalSteps).coerceIn(0.1f, 1.0f)
                delay(stepDelay)
            }
            delay(80)
            // Fade up
            for (i in 1..totalSteps) {
                exoPlayer.volume = (i.toFloat() / totalSteps).coerceIn(0.1f, 1.0f)
                delay(stepDelay)
            }
            exoPlayer.volume = 1.0f
        }
    }

    private fun startFadeIn(fadeDurationSeconds: Int) {
        crossfadeJob?.cancel()
        crossfadeJob = scope.launch {
            val steps = 6
            val durationMs = (fadeDurationSeconds * 450L).coerceIn(250L, 750L)
            val stepDelay = durationMs / steps
            exoPlayer.volume = 0.55f
            for (i in 1..steps) {
                delay(stepDelay)
                exoPlayer.volume = (0.55f + 0.45f * (i.toFloat() / steps)).coerceIn(0f, 1f)
            }
            exoPlayer.volume = 1.0f
        }
    }

    private fun startFadeOut(remainingMs: Long) {
        crossfadeJob?.cancel()
        crossfadeJob = scope.launch {
            val steps = 6
            val stepDelay = (remainingMs / steps).coerceAtLeast(30L)
            for (i in steps downTo 1) {
                exoPlayer.volume = (0.18f + 0.82f * (i.toFloat() / steps)).coerceIn(0.18f, 1.0f)
                delay(stepDelay)
            }
        }
    }

    fun release() {
        stopProgressTracking()
        cancelAutomixBlend(restoreVolume = false)
        sleepTimerJob?.cancel()
        bassHapticEngine.release()
        equalizerHelper.release()
        detachPrimaryDeck(activeDeck)
        activeDeck.release()
        standbyDeck?.release()
        standbyDeck = null
    }

    companion object {
        @Volatile
        private var INSTANCE: PlayerManager? = null

        fun getInstance(context: Context): PlayerManager {
            return INSTANCE ?: synchronized(this) {
                val instance = PlayerManager(context.applicationContext)
                INSTANCE = instance
                instance
            }
        }

        enum class MusicCategory {
            PUNJABI, HARYANVI, BOLLYWOOD, HIPHOP, INTERNATIONAL, OTHER
        }

        fun detectCategory(song: Song): MusicCategory {
            val text = "${song.title} ${song.artist} ${song.album} ${song.genre}".lowercase()

            val haryanviKeys = listOf("masoom", "sharma", "dhanda", "nyoliwala", "bintu", "pabra", "gulzaar", "chhaniwala", "renuka", "panwar", "raju punjabi", "ajay hooda", "ruchika", "jangid", "kd desi", "amit saini", "sumit goswami", "haryanvi", "ragni")
            if (haryanviKeys.any { text.contains(it) }) return MusicCategory.HARYANVI

            val punjabiKeys = listOf("sidhu", "moose", "moosewala", "karan", "aujla", "dosanjh", "diljit", "shubh", "dhillon", "ap dhillon", "amrit maan", "gurlez", "akhtar", "jordan sandhu", "b praak", "jass manak", "harrdy", "garry sandhu", "punjabi", "bhangra")
            if (punjabiKeys.any { text.contains(it) }) return MusicCategory.PUNJABI

            val hipHopKeys = listOf("mc stan", "divine", "seedhe maut", "kr\$na", "krsna", "raftaar", "badshah", "honey singh", "yo yo", "king", "ikka", "emiway", "hip hop", "rap")
            if (hipHopKeys.any { text.contains(it) }) return MusicCategory.HIPHOP

            val bollywoodKeys = listOf("arijit", "shreya", "ghoshal", "jubin", "nautiyal", "atif", "aslam", "pritam", "neha kakkar", "sonu nigam", "kk", "mohit chauhan", "armaan malik", "vishal mishra", "ami mishra", "darshan raval", "sachin-jigar", "bollywood", "hindi", "filmi", "romance")
            if (bollywoodKeys.any { text.contains(it) }) return MusicCategory.BOLLYWOOD

            val intlKeys = listOf("the weeknd", "taylor", "drake", "bieber", "sheeran", "dua lipa", "billie eilish", "pop", "english")
            if (intlKeys.any { text.contains(it) }) return MusicCategory.INTERNATIONAL

            return MusicCategory.OTHER
        }

        fun calculateAffinityScore(current: Song, candidate: Song): Int {
            var score = 0
            val currentCat = detectCategory(current)
            val candidateCat = detectCategory(candidate)

            // Strict Language/Culture Matching
            if (currentCat != MusicCategory.OTHER && currentCat == candidateCat) {
                score += 50
            } else if (currentCat != candidateCat) {
                score -= 30
            }

            // Artist match is highest affinity
            if (current.artist.isNotBlank() && candidate.artist.equals(current.artist, ignoreCase = true)) {
                score += 40
            } else if (current.artist.isNotBlank() && candidate.artist.contains(current.artist, ignoreCase = true)) {
                score += 25
            }

            // Genre match
            if (current.genre.isNotBlank() && candidate.genre.equals(current.genre, ignoreCase = true)) {
                score += 20
            }

            // Mood match
            if (current.mood.isNotBlank() && candidate.mood.equals(current.mood, ignoreCase = true)) {
                score += 15
            }

            return score
        }
    }
}
