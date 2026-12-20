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
    @Volatile private var isEngineEnabled: Boolean = false
    @Volatile private var cachedLevels: List<Int> = listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
    @Volatile private var cachedBassBoost: Int = 0
    @Volatile private var cachedVirtualizer: Int = 0
    @Volatile private var isNormalizationEnabled: Boolean = false

    fun initSession(audioSessionId: Int) {
        if (audioSessionId == 0) return
        fxScope.launch {
            if (!isEngineEnabled && !isNormalizationEnabled) {
                releaseSync()
                currentSessionId = audioSessionId
                return@launch
            }
            if (audioSessionId == currentSessionId) {
                ensureEffectsForStateSync(audioSessionId)
                return@launch
            }
            releaseSync()
            currentSessionId = audioSessionId
            ensureEffectsForStateSync(audioSessionId)
        }
    }

    private fun ensureEffectsForStateSync(audioSessionId: Int) {
        if (audioSessionId == 0) return
        // Equalizer: attach only when engine enabled and non-flat bands exist
        if (shouldEnableEqSync()) {
            try {
                if (equalizer == null) {
                    equalizer = Equalizer(0, audioSessionId)
                }
                equalizer?.enabled = true
                apply10BandLevelsSync(cachedLevels)
            } catch (e: Exception) {
                Log.e("EqualizerHelper", "Failed to init Equalizer: ${e.message}")
            }
        } else {
            try { equalizer?.release() } catch (_: Exception) {}
            equalizer = null
        }

        // BassBoost: attach only when enabled > 0
        if (isEngineEnabled && cachedBassBoost > 0) {
            try {
                if (bassBoost == null) {
                    bassBoost = BassBoost(0, audioSessionId)
                }
                bassBoost?.enabled = true
                applyBassBoostSync(cachedBassBoost)
            } catch (e: Exception) {
                Log.e("EqualizerHelper", "Failed to init BassBoost: ${e.message}")
            }
        } else {
            try { bassBoost?.release() } catch (_: Exception) {}
            bassBoost = null
        }

        // Virtualizer: attach only when enabled > 0
        if (isEngineEnabled && cachedVirtualizer > 0) {
            try {
                if (virtualizer == null) {
                    virtualizer = Virtualizer(0, audioSessionId)
                }
                virtualizer?.enabled = true
                applyVirtualizerSync(cachedVirtualizer)
            } catch (e: Exception) {
                Log.e("EqualizerHelper", "Failed to init Virtualizer: ${e.message}")
            }
        } else {
            try { virtualizer?.release() } catch (_: Exception) {}
            virtualizer = null
        }

        // LoudnessEnhancer: attach ONLY when user explicitly enables Loudness Normalizer
        if (isNormalizationEnabled) {
            try {
                if (loudnessEnhancer == null) {
                    loudnessEnhancer = LoudnessEnhancer(audioSessionId)
                }
                loudnessEnhancer?.setTargetGain(150)
                loudnessEnhancer?.enabled = true
            } catch (e: Exception) {
                Log.e("EqualizerHelper", "Failed to init LoudnessEnhancer: ${e.message}")
            }
        } else {
            try { loudnessEnhancer?.release() } catch (_: Exception) {}
            loudnessEnhancer = null
        }
    }

    private fun shouldEnableEqSync(): Boolean {
        return isEngineEnabled && cachedLevels.any { it != 0 }
    }

    fun isDspEngineEnabled(): Boolean = isEngineEnabled
    fun getCachedLevels(): List<Int> = cachedLevels.toList()
    fun getCachedBassBoost(): Int = cachedBassBoost
    fun getCachedVirtualizer(): Int = cachedVirtualizer

    /**
     * Atomically applies all DSP settings (master switch, 10-band levels, bass boost, virtualizer)
     * in one serialized pass on the audio-fx thread so effects attach reliably in any state order.
     */
    fun applyState(
        enabled: Boolean,
        levels: List<Int>,
        bassBoostPercent: Int,
        virtualizerPercent: Int
    ) {
        isEngineEnabled = enabled
        cachedLevels = levels.toList()
        cachedBassBoost = bassBoostPercent.coerceIn(0, 100)
        cachedVirtualizer = virtualizerPercent.coerceIn(0, 100)
        fxScope.launch {
            if (currentSessionId != 0) {
                ensureEffectsForStateSync(currentSessionId)
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        isEngineEnabled = enabled
        fxScope.launch {
            if (currentSessionId != 0) {
                ensureEffectsForStateSync(currentSessionId)
            }
        }
    }

    fun setAudioNormalizationEnabled(enabled: Boolean) {
        isNormalizationEnabled = enabled
        fxScope.launch {
            if (currentSessionId != 0) {
                ensureEffectsForStateSync(currentSessionId)
            }
        }
    }

    fun setBandLevel(bandIndex: Int, levelDb: Int) {
        val clamped = levelDb.coerceIn(-10, 10)
        if (bandIndex in cachedLevels.indices) {
            cachedLevels = cachedLevels.toMutableList().apply { this[bandIndex] = clamped }
        }
        fxScope.launch {
            if (currentSessionId != 0) {
                ensureEffectsForStateSync(currentSessionId)
            }
            try {
                val eq = equalizer ?: return@launch
                val numBands = eq.numberOfBands.toInt()
                if (bandIndex in 0 until numBands) {
                    val minMb = eq.bandLevelRange[0]
                    val maxMb = eq.bandLevelRange[1]
                    val targetMb = (clamped.coerceAtMost(5) * 100).coerceIn(minMb.toInt(), maxMb.toInt()).toShort()
                    eq.setBandLevel(bandIndex.toShort(), targetMb)
                }
            } catch (e: Exception) {
                Log.e("EqualizerHelper", "Error setting band level: ${e.message}")
            }
        }
    }

    fun set10BandLevels(levels: List<Int>) {
        cachedLevels = levels.toList()
        fxScope.launch {
            if (currentSessionId != 0) {
                ensureEffectsForStateSync(currentSessionId)
            } else {
                apply10BandLevelsSync(cachedLevels)
            }
        }
    }

    private fun apply10BandLevelsSync(levels: List<Int>) {
        try {
            val eq = equalizer ?: return
            eq.enabled = isEngineEnabled && levels.any { it != 0 }
            val numBands = eq.numberOfBands.toInt()
            if (numBands <= 0 || levels.isEmpty()) return
            val minMb = eq.bandLevelRange[0].toInt()
            val maxMb = eq.bandLevelRange[1].toInt()

            // Balanced headroom shift: caps peak boost at +5 dB so preset contours stay clearly audible
            // without triggering OS AudioFlinger multiband DRC/limiter volume pumping.
            val peakDb = levels.maxOrNull()?.coerceAtLeast(0) ?: 0
            val headroomShift = (peakDb - 5).coerceAtLeast(0)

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

                val normalizedDb = levels[mappedIndex] - headroomShift
                val targetMb = (normalizedDb * 100).coerceIn(minMb, maxMb).toShort()
                eq.setBandLevel(hwBand.toShort(), targetMb)
            }
        } catch (e: Exception) {
            Log.e("EqualizerHelper", "Error applying 10-band EQ: ${e.message}")
        }
    }

    fun setBassBoost(levelPercent: Int) {
        cachedBassBoost = levelPercent.coerceIn(0, 100)
        fxScope.launch {
            if (currentSessionId != 0) {
                ensureEffectsForStateSync(currentSessionId)
            } else {
                applyBassBoostSync(cachedBassBoost)
            }
        }
    }

    private fun applyBassBoostSync(levelPercent: Int) {
        try {
            bassBoost?.enabled = isEngineEnabled && levelPercent > 0
            // Cap at 700/1000 for rich punchy sub-bass without hardware DRC pumping
            val strength = (levelPercent * 7f).toInt().coerceIn(0, 700).toShort()
            bassBoost?.setStrength(strength)
        } catch (e: Exception) {
            Log.e("EqualizerHelper", "Error setting bass boost: ${e.message}")
        }
    }

    fun setVirtualizer(levelPercent: Int) {
        cachedVirtualizer = levelPercent.coerceIn(0, 100)
        fxScope.launch {
            if (currentSessionId != 0) {
                ensureEffectsForStateSync(currentSessionId)
            } else {
                applyVirtualizerSync(cachedVirtualizer)
            }
        }
    }

    private fun applyVirtualizerSync(levelPercent: Int) {
        try {
            virtualizer?.enabled = isEngineEnabled && levelPercent > 0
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
