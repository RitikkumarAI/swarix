package com.example.playback

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.os.Build
import android.util.Log
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch

/**
 * Studio-grade Android DSP Engine running on a dedicated single-thread dispatcher.
 *
 * Uses Android API 28+ native floating-point 10-Band `DynamicsProcessing` (Pre-Gain headroom control +
 * True 10-band octave EQ + Hardware Soft-Knee Limiter) so sub-bass, punch, vocal clarity and 8K air
 * render smoothly across Bluetooth A2DP speakers & phone speakers with zero DRC pumping or call-like thinning.
 * Falls back gracefully to legacy `Equalizer` + `BassBoost` on API 26-27 or restricted OEM HALs.
 */
class EqualizerHelper(private val context: Context) {

    companion object {
        private const val TAG = "EqualizerHelper"
        private val BAND_CUTOFF_FREQS_HZ = floatArrayOf(
            45f, 90f, 180f, 350f, 750f,
            1500f, 3000f, 6000f, 12000f, 20000f
        )
    }

    private var dynamicsProcessing: DynamicsProcessing? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var currentSessionId: Int = 0
    private var usingDynamicsProcessing: Boolean = false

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

        val needsDsp = isEngineEnabled && (cachedLevels.any { it != 0 } || cachedBassBoost > 0)
        if (needsDsp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (ensureDynamicsProcessingSync(audioSessionId)) {
                usingDynamicsProcessing = true
                // Release overlapping legacy EQ/BassBoost when native DynamicsProcessing is active
                try { equalizer?.release() } catch (_: Exception) {}
                equalizer = null
                try { bassBoost?.release() } catch (_: Exception) {}
                bassBoost = null
                applyDynamicsProcessingStateSync()
            } else {
                usingDynamicsProcessing = false
                initLegacyEffectsSync(audioSessionId)
            }
        } else {
            usingDynamicsProcessing = false
            try { dynamicsProcessing?.release() } catch (_: Exception) {}
            dynamicsProcessing = null
            initLegacyEffectsSync(audioSessionId)
        }

        // Virtualizer: keep subtle & bypass below 15% so Bluetooth speakers never suffer phase-cancelled call sound
        if (isEngineEnabled && cachedVirtualizer > 15) {
            try {
                if (virtualizer == null) {
                    virtualizer = Virtualizer(0, audioSessionId)
                }
                virtualizer?.enabled = true
                applyVirtualizerSync(cachedVirtualizer)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to init Virtualizer: ${e.message}")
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
                loudnessEnhancer?.setTargetGain(120)
                loudnessEnhancer?.enabled = true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to init LoudnessEnhancer: ${e.message}")
            }
        } else {
            try { loudnessEnhancer?.release() } catch (_: Exception) {}
            loudnessEnhancer = null
        }
    }

    private fun ensureDynamicsProcessingSync(audioSessionId: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        if (dynamicsProcessing != null) return true
        return try {
            val builder = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                /* preEqInUse = */ true,
                /* preEqBandCount = */ 10,
                /* mbcInUse = */ false,
                /* mbcBandCount = */ 0,
                /* postEqInUse = */ false,
                /* postEqBandCount = */ 0,
                /* limiterInUse = */ true
            )
            val preEq = DynamicsProcessing.Eq(true, true, 10)
            for (i in 0 until 10) {
                preEq.setBand(i, DynamicsProcessing.EqBand(true, BAND_CUTOFF_FREQS_HZ[i], 0f))
            }
            val limiter = DynamicsProcessing.Limiter(
                true, true, 0,
                2.0f,   // fast transparent attack (ms)
                60.0f,  // smooth musical release (ms)
                4.0f,   // ratio
                -0.6f,  // threshold (dBFS) preventing digital clipping on Bluetooth SBC/AAC
                0.4f    // clean makeup gain
            )
            builder.setPreEqAllChannelsTo(preEq)
            builder.setLimiterAllChannelsTo(limiter)
            val dp = DynamicsProcessing(0, audioSessionId, builder.build())
            dp.enabled = true
            dynamicsProcessing = dp
            Log.d(TAG, "Native 10-band float DynamicsProcessing DSP active on session $audioSessionId")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "DynamicsProcessing unavailable on device HAL, using fallback EQ: ${t.message}")
            try { dynamicsProcessing?.release() } catch (_: Exception) {}
            dynamicsProcessing = null
            false
        }
    }

    private fun applyDynamicsProcessingStateSync() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val dp = dynamicsProcessing ?: return
        try {
            val enabled = isEngineEnabled && (cachedLevels.any { it != 0 } || cachedBassBoost > 0)
            dp.enabled = enabled
            if (!enabled) return

            // Compute extra clean sub-bass shelf from rotary BassBoost (0..100 -> 0..+4.0dB)
            val subBassShelfDb = (cachedBassBoost * 0.04f).coerceIn(0f, 4.0f)
            val effectiveGains = FloatArray(10) { idx ->
                val baseDb = cachedLevels.getOrElse(idx) { 0 }.toFloat()
                val bassAdd = when (idx) {
                    0 -> subBassShelfDb
                    1 -> subBassShelfDb * 0.85f
                    2 -> subBassShelfDb * 0.45f
                    else -> 0f
                }
                (baseDb + bassAdd).coerceIn(-12f, 12f)
            }

            // Gentle automatic headroom shift eliminates OS distortion without squashing mid-vocals
            val peakPositive = effectiveGains.maxOrNull()?.coerceAtLeast(0f) ?: 0f
            val preGainDb = -(peakPositive * 0.35f).coerceIn(0f, 4.2f)
            dp.setInputGainAllChannelsTo(preGainDb)

            val eq = DynamicsProcessing.Eq(true, true, 10)
            for (i in 0 until 10) {
                eq.setBand(i, DynamicsProcessing.EqBand(true, BAND_CUTOFF_FREQS_HZ[i], effectiveGains[i]))
            }
            dp.setPreEqAllChannelsTo(eq)
        } catch (t: Throwable) {
            Log.w(TAG, "Error updating DynamicsProcessing parameters: ${t.message}")
        }
    }

    private fun initLegacyEffectsSync(audioSessionId: Int) {
        if (shouldEnableEqSync()) {
            try {
                if (equalizer == null) {
                    equalizer = Equalizer(0, audioSessionId)
                }
                equalizer?.enabled = true
                apply10BandLevelsSync(cachedLevels)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to init Equalizer: ${e.message}")
            }
        } else {
            try { equalizer?.release() } catch (_: Exception) {}
            equalizer = null
        }

        if (isEngineEnabled && cachedBassBoost > 0) {
            try {
                if (bassBoost == null) {
                    bassBoost = BassBoost(0, audioSessionId)
                }
                bassBoost?.enabled = true
                applyBassBoostSync(cachedBassBoost)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to init BassBoost: ${e.message}")
            }
        } else {
            try { bassBoost?.release() } catch (_: Exception) {}
            bassBoost = null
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
     * in one serialized pass on the audio-fx thread so effects attach cleanly in any state order.
     */
    fun applyState(
        enabled: Boolean,
        levels: List<Int>,
        bassBoostPercent: Int,
        virtualizerPercent: Int
    ) {
        isEngineEnabled = enabled
        cachedLevels = List(10) { (levels.getOrElse(it) { 0 }).coerceIn(-10, 10) }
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
            } else {
                apply10BandLevelsSync(cachedLevels)
            }
        }
    }

    fun set10BandLevels(levels: List<Int>) {
        cachedLevels = List(10) { (levels.getOrElse(it) { 0 }).coerceIn(-10, 10) }
        fxScope.launch {
            if (currentSessionId != 0) {
                ensureEffectsForStateSync(currentSessionId)
            } else {
                apply10BandLevelsSync(cachedLevels)
            }
        }
    }

    private fun apply10BandLevelsSync(levels: List<Int>) {
        if (usingDynamicsProcessing && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            applyDynamicsProcessingStateSync()
            return
        }
        try {
            val eq = equalizer ?: return
            eq.enabled = isEngineEnabled && levels.any { it != 0 }
            val numBands = eq.numberOfBands.toInt()
            if (numBands <= 0 || levels.isEmpty()) return
            val minMb = eq.bandLevelRange[0].toInt()
            val maxMb = eq.bandLevelRange[1].toInt()

            val peakDb = levels.maxOrNull()?.coerceAtLeast(0) ?: 0
            val headroomShift = (peakDb - 5).coerceAtLeast(0)

            for (hwBand in 0 until numBands) {
                val centerFreqHz = eq.getCenterFreq(hwBand.toShort()) / 1000
                val mappedIndex = when {
                    centerFreqHz <= 45 -> 0
                    centerFreqHz <= 90 -> 1
                    centerFreqHz <= 180 -> 2
                    centerFreqHz <= 350 -> 3
                    centerFreqHz <= 750 -> 4
                    centerFreqHz <= 1500 -> 5
                    centerFreqHz <= 3000 -> 6
                    centerFreqHz <= 6000 -> 7
                    centerFreqHz <= 12000 -> 8
                    else -> 9
                }.coerceIn(0, levels.lastIndex)

                val normalizedDb = levels[mappedIndex] - headroomShift
                val targetMb = (normalizedDb * 100).coerceIn(minMb, maxMb).toShort()
                eq.setBandLevel(hwBand.toShort(), targetMb)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error applying 10-band EQ: ${e.message}")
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
        if (usingDynamicsProcessing && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            applyDynamicsProcessingStateSync()
            return
        }
        try {
            bassBoost?.enabled = isEngineEnabled && levelPercent > 0
            val strength = (levelPercent * 6.0f).toInt().coerceIn(0, 600).toShort()
            bassBoost?.setStrength(strength)
        } catch (e: Exception) {
            Log.e(TAG, "Error setting bass boost: ${e.message}")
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
            virtualizer?.enabled = isEngineEnabled && levelPercent > 15
            // Cap gentle stereo spread at 450/1000 to avoid speaker phase cancellation & call-like coloration
            val strength = (levelPercent * 4.5f).toInt().coerceIn(0, 450).toShort()
            virtualizer?.setStrength(strength)
        } catch (e: Exception) {
            Log.e(TAG, "Error setting virtualizer: ${e.message}")
        }
    }

    fun release() {
        fxScope.launch { releaseSync() }
    }

    private fun releaseSync() {
        try {
            dynamicsProcessing?.release()
            equalizer?.release()
            bassBoost?.release()
            virtualizer?.release()
            loudnessEnhancer?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing audio effects: ${e.message}")
        } finally {
            dynamicsProcessing = null
            equalizer = null
            bassBoost = null
            virtualizer = null
            loudnessEnhancer = null
            usingDynamicsProcessing = false
            currentSessionId = 0
        }
    }
}
