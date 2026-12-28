package com.example.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.util.Log

/**
 * AudioFocusManager.
 * Manages system audio focus requests, ducking, transient losses, and focus recovery
 * following modern Android audio policies to prevent silent playback drops or audio collisions.
 */
class AudioFocusManager(
    private val context: Context,
    private val onPause: () -> Unit,
    private val onResume: () -> Unit,
    private val setVolume: (Float) -> Unit,
    private val isCurrentlyPlaying: () -> Boolean = { true },
    private val canResumeAfterLoss: () -> Boolean = { true }
) {

    companion object {
        private const val TAG = "AudioFocusManager"
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null
    @Volatile private var isFocusGranted = false
    @Volatile private var pausedForTransientLoss = false
    @Volatile private var explicitlyPausedByUser = false

    internal val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (pausedForTransientLoss && !explicitlyPausedByUser && canResumeAfterLoss()) {
                    Log.d(TAG, "AudioFocus GAIN: Resuming playback paused transiently by call/alarm.")
                    pausedForTransientLoss = false
                    setVolume(1.0f)
                    onResume()
                } else {
                    Log.d(TAG, "AudioFocus GAIN ignored (paused=$explicitlyPausedByUser, transient=$pausedForTransientLoss)")
                    pausedForTransientLoss = false
                    if (isCurrentlyPlaying()) {
                        setVolume(1.0f)
                    }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (isCurrentlyPlaying()) {
                    Log.d(TAG, "AudioFocus LOSS_TRANSIENT_CAN_DUCK: Maintaining steady volume (0.95f)")
                    setVolume(0.95f)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (isCurrentlyPlaying()) {
                    Log.d(TAG, "AudioFocus LOSS_TRANSIENT: Pausing active playback temporarily.")
                    pausedForTransientLoss = true
                    onPause()
                } else {
                    // Never mark an already-paused player for auto-resume when a call or alarm finishes.
                    Log.d(TAG, "AudioFocus LOSS_TRANSIENT while already paused: will stay paused.")
                    pausedForTransientLoss = false
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                Log.d(TAG, "AudioFocus LOSS: Permanent focus loss. Pausing playback.")
                isFocusGranted = false
                pausedForTransientLoss = false
                onPause()
            }
        }
    }

    /**
     * Marks that the user explicitly started playback, clearing any stale pause guard.
     */
    fun onUserPlaybackStarted() {
        explicitlyPausedByUser = false
        pausedForTransientLoss = false
    }

    /**
     * Marks that the user explicitly paused/stopped playback so focus regain
     * after a phone call or alarm must never auto-resume music.
     */
    fun onUserPaused() {
        explicitlyPausedByUser = true
        pausedForTransientLoss = false
        abandonAudioFocus()
    }

    internal fun handleFocusChangeForTest(focusChange: Int) {
        focusChangeListener.onAudioFocusChange(focusChange)
    }

    /**
     * Requests audio focus from Android system.
     * Returns true if focus was successfully granted.
     */
    fun requestAudioFocus(): Boolean {
        if (isFocusGranted) return true

        val res = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val playbackAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()

            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(playbackAttributes)
                .setAcceptsDelayedFocusGain(true)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()

            focusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }

        isFocusGranted = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        Log.d(TAG, "Request Audio Focus result: $res (Granted=$isFocusGranted)")
        return isFocusGranted
    }

    /**
     * Abandons audio focus.
     */
    fun abandonAudioFocus() {
        if (!isFocusGranted) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusChangeListener)
        }

        isFocusGranted = false
        pausedForTransientLoss = false
        Log.d(TAG, "Abandoned Audio Focus.")
    }
}
