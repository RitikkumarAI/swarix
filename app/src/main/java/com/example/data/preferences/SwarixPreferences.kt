package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "swarix_prefs")

class SwarixPreferences(private val context: Context) {

    companion object {
        const val DEFAULT_CROSSFADE_ENABLED = false
        const val DEFAULT_CROSSFADE_SECONDS = 5
        const val DEFAULT_APPLE_AUTOMIX_ENABLED = true
        const val DEFAULT_APPLE_AUTOMIX_SECONDS = 10

        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val KEY_CROSSFADE = booleanPreferencesKey("crossfade_enabled")
        val KEY_CROSSFADE_SECONDS = intPreferencesKey("crossfade_seconds")
        val KEY_GAPLESS = booleanPreferencesKey("gapless_playback")
        val KEY_PLAYBACK_SPEED = stringPreferencesKey("playback_speed")
        val KEY_PAUSE_ON_HEADPHONE_DISCONNECT = booleanPreferencesKey("pause_headphone_disconnect")
        val KEY_EQUALIZER_ENABLED = booleanPreferencesKey("equalizer_enabled")
        val KEY_SELECTED_PRESET = stringPreferencesKey("selected_preset")
        val KEY_BASS_BOOST = intPreferencesKey("bass_boost")
        val KEY_VIRTUALIZER = intPreferencesKey("virtualizer")
        val KEY_SLEEP_TIMER = longPreferencesKey("sleep_timer_end")
        val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val KEY_USER_MOODS = stringSetPreferencesKey("user_moods")
        val KEY_LANGUAGE = stringPreferencesKey("language")
        val KEY_REGION = stringPreferencesKey("region")
        val KEY_BATTERY_SAVER = booleanPreferencesKey("battery_saver")
        val KEY_OFFLINE_MODE = booleanPreferencesKey("offline_mode")
        val KEY_USER_NAME = stringPreferencesKey("user_name")
        val KEY_USER_AVATAR = stringPreferencesKey("user_avatar")
        val KEY_AUDIO_NORMALIZATION = booleanPreferencesKey("audio_normalization")
        val KEY_CUSTOM_PRESETS = stringPreferencesKey("custom_presets_json")
        val KEY_SMART_AUTOPLAY = booleanPreferencesKey("smart_autoplay")
        val KEY_PERSONALIZATION_ENABLED = booleanPreferencesKey("personalization_enabled")
        val KEY_EXPLORATION_RATE_PCT = intPreferencesKey("exploration_rate_pct")
        val KEY_PREFERRED_LANGUAGES = stringSetPreferencesKey("preferred_languages")
        val KEY_APPLE_AUTOMIX = booleanPreferencesKey("apple_automix_enabled")
        val KEY_APPLE_AUTOMIX_SECONDS = intPreferencesKey("apple_automix_seconds")
        val KEY_AI_DJ_MODE = stringPreferencesKey("ai_dj_mode")
        val KEY_BAND_LEVELS_CSV = stringPreferencesKey("eq_band_levels_csv")
        val KEY_AUTO_GENRE_EQ = booleanPreferencesKey("eq_auto_genre_enabled")
        val KEY_SOUNDSTAGE_MODE = stringPreferencesKey("soundstage_mode")
        val KEY_DSP_HEADROOM_MIGRATED_V37 = booleanPreferencesKey("dsp_headroom_migrated_v37")
        val KEY_GAPLESS_CLEAN_MIGRATED_V311 = booleanPreferencesKey("gapless_clean_migrated_v311")
    }

    val userName: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_USER_NAME] ?: "Ritik Kumar"
    }

    suspend fun setUserName(name: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_USER_NAME] = name
        }
    }

    val userAvatar: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_USER_AVATAR] ?: "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=200&auto=format&fit=crop&q=80"
    }

    suspend fun setUserAvatar(avatar: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_USER_AVATAR] = avatar
        }
    }

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        val name = prefs[KEY_THEME_MODE] ?: ThemeMode.DARK.name
        try {
            ThemeMode.valueOf(name)
        } catch (e: Exception) {
            ThemeMode.DARK
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
        }
    }

    val audioQuality: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_AUDIO_QUALITY] ?: "8K Ultra Studio Master (Lossless Hi-Res)"
    }

    suspend fun setAudioQuality(quality: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUDIO_QUALITY] = quality
        }
    }

    val crossfadeEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_CROSSFADE] ?: DEFAULT_CROSSFADE_ENABLED
    }

    suspend fun setCrossfadeEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_CROSSFADE] = enabled
        }
    }

    val crossfadeSeconds: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_CROSSFADE_SECONDS] ?: DEFAULT_CROSSFADE_SECONDS
    }

    suspend fun setCrossfadeSeconds(seconds: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_CROSSFADE_SECONDS] = seconds
        }
    }

    val appleAutomixEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_APPLE_AUTOMIX] ?: DEFAULT_APPLE_AUTOMIX_ENABLED
    }

    suspend fun setAppleAutomixEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_APPLE_AUTOMIX] = enabled
        }
    }

    val appleAutomixSeconds: Flow<Int> = context.dataStore.data.map { prefs ->
        (prefs[KEY_APPLE_AUTOMIX_SECONDS] ?: DEFAULT_APPLE_AUTOMIX_SECONDS).coerceIn(4, 15)
    }

    suspend fun setAppleAutomixSeconds(seconds: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_APPLE_AUTOMIX_SECONDS] = seconds.coerceIn(4, 15)
        }
    }

    val aiDjMode: Flow<com.example.core.ai.AiDjMode> = context.dataStore.data.map { prefs ->
        val raw = prefs[KEY_AI_DJ_MODE] ?: "OFF"
        try {
            com.example.core.ai.AiDjMode.valueOf(raw)
        } catch (_: Exception) {
            com.example.core.ai.AiDjMode.OFF
        }
    }

    suspend fun setAiDjMode(mode: com.example.core.ai.AiDjMode) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AI_DJ_MODE] = mode.name
        }
    }

    val gaplessPlayback: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_GAPLESS] ?: true
    }

    suspend fun setGaplessPlayback(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_GAPLESS] = enabled
        }
    }

    val equalizerEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_EQUALIZER_ENABLED] ?: true
    }

    suspend fun setEqualizerEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_EQUALIZER_ENABLED] = enabled
        }
    }

    val selectedPreset: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_SELECTED_PRESET] ?: "8K Ultra Studio Master"
    }

    suspend fun setSelectedPreset(preset: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SELECTED_PRESET] = preset
        }
    }

    val bassBoost: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_BASS_BOOST] ?: 80
    }

    suspend fun setBassBoost(level: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_BASS_BOOST] = level
        }
    }

    val virtualizer: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_VIRTUALIZER] ?: 60
    }

    suspend fun setVirtualizer(level: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_VIRTUALIZER] = level
        }
    }

    val onboardingDone: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_ONBOARDING_DONE] ?: false
    }

    suspend fun setOnboardingDone(done: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_DONE] = done
        }
    }

    val userMoods: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[KEY_USER_MOODS] ?: setOf("Chill", "Romance", "Focus")
    }

    suspend fun setUserMoods(moods: Set<String>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_USER_MOODS] = moods
        }
    }

    val language: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_LANGUAGE] ?: "en"
    }

    suspend fun setLanguage(language: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LANGUAGE] = language
        }
    }

    val region: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_REGION] ?: "Global"
    }

    suspend fun setRegion(region: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_REGION] = region
        }
    }

    val batterySaverEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_BATTERY_SAVER] ?: false
    }

    suspend fun setBatterySaverEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_BATTERY_SAVER] = enabled
        }
    }

    val offlineModeEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_OFFLINE_MODE] ?: false
    }

    suspend fun setOfflineModeEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_OFFLINE_MODE] = enabled
        }
    }

    val audioNormalizationEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_AUDIO_NORMALIZATION] ?: false
    }

    suspend fun setAudioNormalizationEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUDIO_NORMALIZATION] = enabled
        }
    }

    val customPresetsJson: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_CUSTOM_PRESETS] ?: "{}"
    }

    suspend fun setCustomPresetsJson(json: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_CUSTOM_PRESETS] = json
        }
    }

    val smartAutoplayEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_SMART_AUTOPLAY] ?: true
    }

    suspend fun setSmartAutoplayEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SMART_AUTOPLAY] = enabled
        }
    }

    val personalizationEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_PERSONALIZATION_ENABLED] ?: true
    }

    suspend fun setPersonalizationEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_PERSONALIZATION_ENABLED] = enabled
        }
    }

    val explorationRatePct: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_EXPLORATION_RATE_PCT] ?: 30
    }

    suspend fun setExplorationRatePct(pct: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_EXPLORATION_RATE_PCT] = pct.coerceIn(0, 70)
        }
    }

    val preferredLanguages: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[KEY_PREFERRED_LANGUAGES] ?: emptySet()
    }

    suspend fun setPreferredLanguages(languages: Set<String>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_PREFERRED_LANGUAGES] = languages
        }
    }

    val soundstageMode: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_SOUNDSTAGE_MODE] ?: "24-bit 96kHz Lossless"
    }

    suspend fun setSoundstageMode(mode: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SOUNDSTAGE_MODE] = mode
        }
    }

    val equalizerStateFlow: Flow<com.example.core.model.EqualizerState> = context.dataStore.data.map { prefs ->
        val defaultBands = listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
        val csv = prefs[KEY_BAND_LEVELS_CSV]
        val parsedBands = if (!csv.isNullOrBlank()) {
            val parts = csv.split(",").mapNotNull { it.trim().toIntOrNull() }
            if (parts.size == 10) parts else defaultBands
        } else {
            defaultBands
        }
        val rawPreset = prefs[KEY_SELECTED_PRESET]
        val normalizedPreset = if (rawPreset.isNullOrBlank() || rawPreset.equals("Studio Flat", ignoreCase = true)) {
            "Flat"
        } else {
            rawPreset
        }
        com.example.core.model.EqualizerState(
            isEnabled = prefs[KEY_EQUALIZER_ENABLED] ?: false,
            presetName = normalizedPreset,
            bandLevels = parsedBands,
            bassBoost = prefs[KEY_BASS_BOOST] ?: 0,
            virtualizer = prefs[KEY_VIRTUALIZER] ?: 0,
            isAutoGenreEnabled = prefs[KEY_AUTO_GENRE_EQ] ?: false,
            detectedGenre = "User Locked"
        )
    }

    /**
     * One-time upgrade migration so existing installations carrying clipped +9dB/80% BassBoost
     * or LoudnessEnhancer defaults reset cleanly to flat, non-pumping headroom.
     */
    suspend fun migrateHeadroomForStabilityIfNeeded() {
        context.dataStore.edit { prefs ->
            if (prefs[KEY_DSP_HEADROOM_MIGRATED_V37] != true) {
                prefs[KEY_AUDIO_NORMALIZATION] = false
                prefs[KEY_AUTO_GENRE_EQ] = false
                prefs[KEY_EQUALIZER_ENABLED] = false
                prefs[KEY_SELECTED_PRESET] = "Flat"
                prefs[KEY_BAND_LEVELS_CSV] = "0,0,0,0,0,0,0,0,0,0"
                prefs[KEY_BASS_BOOST] = 0
                prefs[KEY_VIRTUALIZER] = 0
                prefs[KEY_DSP_HEADROOM_MIGRATED_V37] = true
            }
            if (prefs[KEY_GAPLESS_CLEAN_MIGRATED_V311] != true) {
                prefs[KEY_CROSSFADE] = false
                prefs[KEY_GAPLESS_CLEAN_MIGRATED_V311] = true
            }
        }
    }

    suspend fun saveEqualizerState(state: com.example.core.model.EqualizerState) {
        context.dataStore.edit { prefs ->
            prefs[KEY_EQUALIZER_ENABLED] = state.isEnabled
            prefs[KEY_SELECTED_PRESET] = state.presetName
            prefs[KEY_BAND_LEVELS_CSV] = state.bandLevels.joinToString(",")
            prefs[KEY_BASS_BOOST] = state.bassBoost
            prefs[KEY_VIRTUALIZER] = state.virtualizer
            prefs[KEY_AUTO_GENRE_EQ] = state.isAutoGenreEnabled
        }
    }

    suspend fun setAutoGenreEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTO_GENRE_EQ] = enabled
        }
    }
}
