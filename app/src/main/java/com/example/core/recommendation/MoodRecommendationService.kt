package com.example.core.recommendation

import com.example.core.model.Song
import java.util.Calendar

/**
 * Mood-Based & Context-Aware Classification & Scoring Service.
 * Supports all 13 SWARIX moods:
 * Happy, Sad, Romantic, Emotional, Energetic, Relaxing, Calm,
 * Motivational, Party, Devotional, Focus, Workout, Chill.
 *
 * Uses song metadata + available audio features without claiming to read
 * real-time human emotions.
 */
object MoodRecommendationService {

    private val COMPATIBILITY_GROUPS: Map<SwarixMood, Set<SwarixMood>> = mapOf(
        SwarixMood.ROMANTIC to setOf(SwarixMood.ROMANTIC, SwarixMood.EMOTIONAL, SwarixMood.CHILL, SwarixMood.RELAXING),
        SwarixMood.SAD to setOf(SwarixMood.SAD, SwarixMood.EMOTIONAL, SwarixMood.CALM),
        SwarixMood.EMOTIONAL to setOf(SwarixMood.EMOTIONAL, SwarixMood.SAD, SwarixMood.ROMANTIC, SwarixMood.CALM),
        SwarixMood.HAPPY to setOf(SwarixMood.HAPPY, SwarixMood.PARTY, SwarixMood.ENERGETIC, SwarixMood.CHILL),
        SwarixMood.PARTY to setOf(SwarixMood.PARTY, SwarixMood.ENERGETIC, SwarixMood.HAPPY, SwarixMood.WORKOUT),
        SwarixMood.ENERGETIC to setOf(SwarixMood.ENERGETIC, SwarixMood.WORKOUT, SwarixMood.PARTY, SwarixMood.MOTIVATIONAL, SwarixMood.HAPPY),
        SwarixMood.WORKOUT to setOf(SwarixMood.WORKOUT, SwarixMood.ENERGETIC, SwarixMood.MOTIVATIONAL, SwarixMood.PARTY),
        SwarixMood.MOTIVATIONAL to setOf(SwarixMood.MOTIVATIONAL, SwarixMood.ENERGETIC, SwarixMood.WORKOUT),
        SwarixMood.CHILL to setOf(SwarixMood.CHILL, SwarixMood.RELAXING, SwarixMood.CALM, SwarixMood.ROMANTIC, SwarixMood.FOCUS),
        SwarixMood.RELAXING to setOf(SwarixMood.RELAXING, SwarixMood.CALM, SwarixMood.CHILL, SwarixMood.FOCUS),
        SwarixMood.CALM to setOf(SwarixMood.CALM, SwarixMood.RELAXING, SwarixMood.FOCUS, SwarixMood.DEVOTIONAL, SwarixMood.CHILL),
        SwarixMood.FOCUS to setOf(SwarixMood.FOCUS, SwarixMood.CALM, SwarixMood.RELAXING, SwarixMood.CHILL),
        SwarixMood.DEVOTIONAL to setOf(SwarixMood.DEVOTIONAL, SwarixMood.CALM, SwarixMood.RELAXING)
    )

    private val CLASH_PAIRS: Set<Pair<SwarixMood, SwarixMood>> = setOf(
        SwarixMood.SAD to SwarixMood.PARTY,
        SwarixMood.SAD to SwarixMood.WORKOUT,
        SwarixMood.HEARTBREAK_SYNTHETIC_DUMMY_PLACEHOLDER
    )

    // Keep clash check clean via explicit non-overlapping logic:
    private val HIGH_AROUSAL_MOODS = setOf(SwarixMood.PARTY, SwarixMood.WORKOUT, SwarixMood.ENERGETIC)
    private val LOW_AROUSAL_SOMBER_MOODS = setOf(SwarixMood.SAD, SwarixMood.DEVOTIONAL, SwarixMood.FOCUS, SwarixMood.CALM)

    fun resolveMood(song: Song): SwarixMood {
        SwarixMood.fromString(song.mood)?.let { return it }
        SwarixMood.fromString(song.genre)?.let { return it }
        SwarixMood.fromString(song.subgenre)?.let { return it }

        // If real audio features are present, infer acoustic mood
        val e = song.energy
        val v = song.valence
        if (e != null && v != null) {
            return when {
                e >= 0.72f && v >= 0.55f -> SwarixMood.PARTY
                e >= 0.72f -> SwarixMood.ENERGETIC
                e <= 0.38f && v <= 0.38f -> SwarixMood.SAD
                e <= 0.40f && (song.instrumentalness ?: 0f) >= 0.5f -> SwarixMood.FOCUS
                e <= 0.45f -> SwarixMood.CALM
                else -> SwarixMood.CHILL
            }
        }
        return SwarixMood.CHILL
    }

    fun isCompatibleMood(mood1: String, mood2: String): Boolean {
        val m1 = SwarixMood.fromString(mood1) ?: return mood1.equals(mood2, ignoreCase = true)
        val m2 = SwarixMood.fromString(mood2) ?: return mood1.equals(mood2, ignoreCase = true)
        if (m1 == m2) return true
        return COMPATIBILITY_GROUPS[m1]?.contains(m2) == true
    }

    fun isMoodClash(mood1: SwarixMood, mood2: SwarixMood): Boolean {
        if (mood1 == mood2) return false
        if ((mood1 == SwarixMood.SAD && mood2 in HIGH_AROUSAL_MOODS) ||
            (mood2 == SwarixMood.SAD && mood1 in HIGH_AROUSAL_MOODS)) {
            return true
        }
        if ((mood1 == SwarixMood.DEVOTIONAL && mood2 == SwarixMood.PARTY) ||
            (mood2 == SwarixMood.DEVOTIONAL && mood1 == SwarixMood.PARTY)) {
            return true
        }
        if ((mood1 == SwarixMood.FOCUS && mood2 in setOf(SwarixMood.PARTY, SwarixMood.WORKOUT)) ||
            (mood2 == SwarixMood.FOCUS && mood1 in setOf(SwarixMood.PARTY, SwarixMood.WORKOUT))) {
            return true
        }
        return false
    }

    /**
     * Computes normalized [0.0 .. 1.0] mood compatibility + whether mood clashes strongly.
     */
    fun computeMoodCompatibility(candidate: Song, baseSong: Song, explicitMood: String? = null): Pair<Double, Boolean> {
        val targetMood = explicitMood?.let { SwarixMood.fromString(it) } ?: resolveMood(baseSong)
        val candMood = resolveMood(candidate)

        if (targetMood == candMood) return 1.0 to false
        if (isMoodClash(targetMood, candMood)) return 0.0 to true
        if (COMPATIBILITY_GROUPS[targetMood]?.contains(candMood) == true) return 0.68 to false

        return 0.25 to false
    }

    fun currentTimeSlot(hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): String {
        return when (hourOfDay) {
            in 5..11 -> "morning"
            in 12..16 -> "afternoon"
            in 17..21 -> "evening"
            else -> "late_night"
        }
    }

    fun timeSlotAffinityBoost(song: Song, timeSlot: String, userProfile: UserTasteProfile?): Double {
        val songMood = resolveMood(song).displayName
        val learnedSlotScore = userProfile?.timeSlotMoodAffinities?.get(timeSlot)?.get(songMood)
        if (learnedSlotScore != null) {
            return learnedSlotScore.coerceIn(0.0, 1.0)
        }
        val candMood = resolveMood(song)
        return when (timeSlot) {
            "morning" -> if (candMood in setOf(SwarixMood.MOTIVATIONAL, SwarixMood.CALM, SwarixMood.DEVOTIONAL, SwarixMood.HAPPY)) 0.75 else 0.45
            "afternoon" -> if (candMood in setOf(SwarixMood.FOCUS, SwarixMood.ENERGETIC, SwarixMood.CHILL)) 0.75 else 0.45
            "evening" -> if (candMood in setOf(SwarixMood.ROMANTIC, SwarixMood.PARTY, SwarixMood.HAPPY, SwarixMood.CHILL)) 0.75 else 0.50
            else -> if (candMood in setOf(SwarixMood.CHILL, SwarixMood.ROMANTIC, SwarixMood.SAD, SwarixMood.RELAXING, SwarixMood.CALM)) 0.80 else 0.35
        }
    }
}

private val SwarixMood.Companion.HEARTBREAK_SYNTHETIC_DUMMY_PLACEHOLDER: Pair<SwarixMood, SwarixMood>
    get() = SwarixMood.SAD to SwarixMood.PARTY
