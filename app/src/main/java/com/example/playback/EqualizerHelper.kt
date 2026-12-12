package com.example.playback

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.util.Log
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch

/**
 * Offloads all native AudioEffect Binder/JNI calls onto a dedicated single-thread dispatcher
 * so Main Looper / Player.Listener transitions never stall or trigger ANRs, while keeping
 * headroom balanced so OS hardware DRC/limiters never pump volume mid-song.
 */
class EqualizerHelper(private val context: Context) {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var currentSessionId: Int = 0

    private val audioFxDispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Swarix-AudioFx").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val fxScope = CoroutineScope(SupervisorJob() + audioFxDispatcher)

    // Cached audio engine state to persist across track changes and session recreations
    @Volatile private var isEngineEnabled: Boolean = true
    @Volatile private var cachedLevels: List<Int> = listOf(2, 2, 1, 0, 0, 0, 1, 2, 3, 2)
    @Volatile private var cachedBassBoost: Int = 35
    @Volatile private var cachedVirtualizer: Int = 30
    @Volatile private var isNormalizationEnabled: Boolean = false

    fun initSession(audioSessionId: Int) {
        if (audioSessionId == 0) return
        fxScope.launch {
            if (audioSessionId == currentSessionId && equalizer != null) {
                applyEnabledSync(isEngineEnabled)
                apply10BandLevelsSync(cachedLevels)
                applyBassBoostSync(cachedBassBoost)
                applyVirtualizerSync(cachedVirtualizer)
                applyNormalizationSync(isNormalizationEnabled)
                return@launch
            }
            releaseSync()
            currentSessionId = audioSessionId

            try {
                equalizer = Equalizer(0, audioSessionId).apply {
                    enabled = isEngineEnabled
                }
                apply10BandLevelsSync(cachedLevels)
            } catch (e: Exception) {
                Log.e("EqualizerHelper", "Failed to init Equalizer: ${e.message}")
            }

            try {
                bassBoost = BassBoost(0, audioSessionId).apply {
                    enabled = isEngineEnabled
                }
                applyBassBoostSync(cachedBassBoost)
            } catch (e: Exception) {
                Log.e("EqualizerHelper", "Failed to init BassBoost: ${e.message}")
            }

            try {
                virtualizer = Virtualizer(0, audioSessionId).apply {
                    enabled = isEngineEnabled
                }
                applyVirtualizerSync(cachedVirtualizer)
            } catch (e: Exception) {
                Log.e("EqualizerHelper", "Failed to init Virtualizer: ${e.message}")
            }

            try {
                loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                    // Mild +2.5 dB gain prevents OS hardware DRC pumping while still lifting quiet tracks
                    setTargetGain(if (isNormalizationEnabled) 250 else 0)
                    enabled = isNormalizationEnabled
                }
            } catch (e: Exception) {
                Log.e("EqualizerHelper", "Failed to init LoudnessEnhancer: ${e.message}")
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        isEngineEnabled = enabled
        fxScope.launch { applyEnabledSync(enabled) }
    }

    private fun applyEnabledSync(enabled: Boolean) {
        try {
            equalizer?.enabled = enabled
            bassBoost?.enabled = enabled
            virtualizer?.enabled = enabled
        } catch (e: Exception) {
            Log.e("EqualizerHelper", "Error toggling equalizer: ${e.message}")
        }
    }

    fun setAudioNormalizationEnabled(enabled: Boolean) {
        isNormalizationEnabled = enabled
        fxScope.launch { applyNormalizationSync(enabled) }
    }

    private fun applyNormalizationSync(enabled: Boolean) {
        try {
            loudnessEnhancer?.enabled = enabled
            loudnessEnhancer?.setTargetGain(if (enabled) 250 else 0)
        } catch (e: Exception) {
            Log.e("EqualizerHelper", "Error toggling loudness enhancer: ${e.message}")
        }
    }

    fun setBandLevel(bandIndex: Int, levelDb: Int) {
        // levelDb typically from -10 to +10 dB; Android Equalizer uses millibels (-1000 to +1000 mB)
        fxScope.launch {
            try {
                val eq = equalizer ?: return@launch
                val numBands = eq.numberOfBands.toInt()
                if (bandIndex in 0 until numBands) {
                    val minMb = eq.bandLevelRange[0]
                    val maxMb = eq.bandLevelRange[1]
                    val targetMb = (levelDb * 100).coerceIn(minMb.toInt(), maxMb.toInt()).toShort()
                    eq.setBandLevel(bandIndex.toShort(), targetMb)
                }
            } catch (e: Exception) {
                Log.e("EqualizerHelper", "Error setting band level: ${e.message}")
            }
        }
    }

    fun set10BandLevels(levels: List<Int>) {
        cachedLevels = levels
        fxScope.launch { apply10BandLevelsSync(levels) }
    }

    private fun apply10BandLevelsSync(levels: List<Int>) {
        try {
            val eq = equalizer ?: return
            val numBands = eq.numberOfBands.toInt()
            if (numBands <= 0) return
            val minMb = eq.bandLevelRange[0].toInt()
            val maxMb = eq.bandLevelRange[1].toInt()

            for (hwBand in 0 until numBands) {
                val centerFreqHz = eq.getCenterFreq(hwBand.toShort()) / 1000
                val mappedIndex = when {
                    centerFreqHz <= 45 -> 0   // 31Hz
                    centerFreqHz <= 90 -> 1   // 62Hz
                    centerFreqHz <= 180 -> 2  // 125Hz
                    centerFreqHz <= 350 -> 3  // 250Hz
                    centerFreqHz <= 750 -> 4  // 500Hz
                    centerFreqHz <= 1500 -> 5 // 1kHz
                    centerFreqHz <= 3000 -> 6 // 2kHz
                    centerFreqHz <= 6000 -> 7 // 4kHz
                    centerFreqHz <= 12000 -> 8// 8kHz
                    else -> 9                 // 16kHz
                }.coerceIn(0, levels.lastIndex)

                val targetMb = (levels[mappedIndex] * 100).coerceIn(minMb, maxMb).toShort()
                eq.setBandLevel(hwBand.toShort(), targetMb)
            }
        } catch (e: Exception) {
            Log.e("EqualizerHelper", "Error applying 10-band EQ: ${e.message}")
        }
    }

    fun setBassBoost(levelPercent: Int) {
        cachedBassBoost = levelPercent
        fxScope.launch { applyBassBoostSync(levelPercent) }
    }

    private fun applyBassBoostSync(levelPercent: Int) {
        try {
            // levelPercent 0..100, cap effective strength at 750/1000 to avoid severe limiter pumping
            val strength = (levelPercent * 7.5f).toInt().coerceIn(0, 750).toShort()
            bassBoost?.setStrength(strength)
        } catch (e: Exception) {
            Log.e("EqualizerHelper", "Error setting bass boost: ${e.message}")
        }
    }

    fun setVirtualizer(levelPercent: Int) {
        cachedVirtualizer = levelPercent
        fxScope.launch { applyVirtualizerSync(levelPercent) }
    }

    private fun applyVirtualizerSync(levelPercent: Int) {
        try {
            // levelPercent 0..100, strength 0..1000
            val strength = (levelPercent * 10).coerceIn(0, 1000).toShort()
            virtualizer?.setStrength(strength)
        } catch (e: Exception) {
            Log.e("EqualizerHelper", "Error setting virtualizer: ${e.message}")
        }
    }

    fun release() {
        fxScope.launch { releaseSync() }
    }

    private fun releaseSync() {
        try {
            equalizer?.release()
            bassBoost?.release()
            virtualizer?.release()
            loudnessEnhancer?.release()
        } catch (e: Exception) {
            Log.e("EqualizerHelper", "Error releasing audio effects: ${e.message}")
        } finally {
            equalizer = null
            bassBoost = null
            virtualizer = null
            loudnessEnhancer = null
            currentSessionId = 0
        }
    }
}
