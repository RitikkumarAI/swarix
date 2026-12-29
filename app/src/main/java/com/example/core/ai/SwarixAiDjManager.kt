package com.example.core.ai

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.core.model.Song
import com.example.core.recommendation.UserTasteProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Manages Spotify-style AI DJ Host spoken/text commentary between songs.
 * Uses Android's built-in offline TextToSpeech engine safely without requiring extra binaries,
 * gently ducking playback volume while speaking and restoring cleanly when done or stopped.
 */
class SwarixAiDjManager(private val context: Context) {

    companion object {
        private const val TAG = "SwarixAiDjManager"
    }

    private var tts: TextToSpeech? = null
    @Volatile private var isTtsReady = false
    private var tracksSinceLastVoice = 0

    private val _mode = MutableStateFlow(AiDjMode.OFF)
    val mode: StateFlow<AiDjMode> = _mode.asStateFlow()

    private val _latestCommentary = MutableStateFlow<String?>(null)
    val latestCommentary: StateFlow<String?> = _latestCommentary.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    var onDuckPlaybackVolume: ((Float) -> Unit)? = null

    fun setMode(newMode: AiDjMode) {
        _mode.value = newMode
        if (newMode == AiDjMode.OFF) {
            stopSpeaking()
            _latestCommentary.value = null
        } else {
            ensureTtsInitialized()
        }
    }

    private fun ensureTtsInitialized() {
        if (tts != null) return
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val indiaLocale = Locale("en", "IN")
                    val res = tts?.setLanguage(indiaLocale)
                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts?.setLanguage(Locale.US)
                    }
                    tts?.setAudioAttributes(
                        android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    tts?.setSpeechRate(1.03f)
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                            onDuckPlaybackVolume?.invoke(0.28f)
                        }

                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                            onDuckPlaybackVolume?.invoke(1.0f)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                            onDuckPlaybackVolume?.invoke(1.0f)
                        }
                    })
                    isTtsReady = true
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "TextToSpeech unavailable in this environment: ${t.message}")
            isTtsReady = false
        }
    }

    fun buildDjIntro(song: Song, previousSong: Song?, userProfile: UserTasteProfile?): String {
        val primaryArtist = song.artist.split(",").firstOrNull()?.trim().orEmpty().ifBlank { song.artist }
        val isFamiliar = song.isFavorite || song.playCount >= 3 ||
            (userProfile?.likedSongIds?.contains(song.id) == true)
        return when {
            isFamiliar ->
                "Swarix AI DJ here. Bringing back one of your familiar favorites: ${song.title} by $primaryArtist."
            previousSong != null && song.mood.isNotBlank() && previousSong.mood.equals(song.mood, ignoreCase = true) ->
                "Keeping that ${song.mood.lowercase()} flow going — up next is ${song.title} by $primaryArtist."
            song.language.equals("Haryanvi", ignoreCase = true) ->
                "Turning up the desi beats with ${song.title} by $primaryArtist."
            else ->
                "Picked fresh for your taste profile: ${song.title} by $primaryArtist."
        }
    }

    fun onTrackStarted(song: Song, previousSong: Song?, userProfile: UserTasteProfile?, isPlayingNow: Boolean) {
        val activeMode = _mode.value
        if (activeMode == AiDjMode.OFF || !isPlayingNow) return

        val script = buildDjIntro(song, previousSong, userProfile)
        _latestCommentary.value = script

        tracksSinceLastVoice++
        val shouldSpeakThisTrack = when (activeMode) {
            AiDjMode.FULL -> true
            AiDjMode.LOW -> tracksSinceLastVoice % 2 == 1
            AiDjMode.OFF -> false
        }
        if (!shouldSpeakThisTrack) return

        ensureTtsInitialized()
        if (!isTtsReady) return
        try {
            val params = Bundle()
            tts?.speak(script, TextToSpeech.QUEUE_FLUSH, params, "swarix_dj_${song.id}")
        } catch (t: Throwable) {
            Log.w(TAG, "AI DJ speak failed: ${t.message}")
            onDuckPlaybackVolume?.invoke(1.0f)
        }
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Throwable) {
        }
        _isSpeaking.value = false
        onDuckPlaybackVolume?.invoke(1.0f)
    }

    fun release() {
        stopSpeaking()
        try {
            tts?.shutdown()
            tts = null
            isTtsReady = false
        } catch (_: Throwable) {
        }
    }
}
