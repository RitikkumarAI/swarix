package com.example.core.recommendation

import com.example.core.model.Song
import com.example.data.local.SongTransitionEntity

/**
 * Sequential Music Recommendation Service (Markov & Session Trajectory Analysis).
 *
 * Learns Song A -> Song B -> Song C transitions from actual completed listens and
 * skips, combining:
 * 1. Direct Markov Transition Probabilities (smoothed by transition quality / completion)
 * 2. Session Trajectory Consistency (recent 3-track language, mood & artist flow)
 */
object SequentialRecommendationService {

    /**
     * Computes sequential transition affinity scores [0.0 .. 1.0] for candidate songs
     * given the currently playing track and stored Markov transitions.
     */
    fun computeSequentialScores(
        currentSong: Song?,
        pool: List<Song>,
        transitions: List<SongTransitionEntity>,
        sessionHistory: List<Song>
    ): Map<String, Double> {
        if (currentSong == null || pool.isEmpty()) return emptyMap()

        val directTransitions = transitions
            .filter { it.fromSongId == currentSong.id }
            .associateBy { it.toSongId }

        val prevSong = sessionHistory.dropLast(1).lastOrNull()
        val secondOrderTransitions = if (prevSong != null && prevSong.id != currentSong.id) {
            transitions.filter { it.fromSongId == prevSong.id }.associateBy { it.toSongId }
        } else {
            emptyMap()
        }

        val maxDirectCount = (directTransitions.values.maxOfOrNull { it.transitionCount } ?: 1).coerceAtLeast(1)

        // Infer current session trajectory from last 3 tracks
        val recentSlice = sessionHistory.takeLast(3)
        val dominantSessionLang = recentSlice
            .map { LanguageRecommendationService.inferLanguage(it) }
            .filter { it != "Unknown" }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key

        val dominantSessionMood = recentSlice
            .map { MoodRecommendationService.resolveMood(it) }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key

        val result = mutableMapOf<String, Double>()
        for (cand in pool) {
            if (cand.id == currentSong.id) continue

            // 1. Direct Markov transition probability weighted by completion ratio
            var markovScore = 0.0
            directTransitions[cand.id]?.let { t ->
                val countNorm = (t.transitionCount.toDouble() / maxDirectCount.toDouble()).coerceIn(0.0, 1.0)
                val avgCompletion = (t.completionSum / t.transitionCount.coerceAtLeast(1)).toDouble().coerceIn(0.0, 1.0)
                val skipRatio = (t.skipCount.toDouble() / t.transitionCount.coerceAtLeast(1)).coerceIn(0.0, 1.0)
                markovScore = (countNorm * 0.5 + avgCompletion * 0.5) * (1.0 - skipRatio * 0.7)
            }

            // 2. Second-order trajectory continuity
            var secondOrderScore = 0.0
            secondOrderTransitions[cand.id]?.let { t2 ->
                val avgComp2 = (t2.completionSum / t2.transitionCount.coerceAtLeast(1)).toDouble().coerceIn(0.0, 1.0)
                secondOrderScore = avgComp2 * 0.5
            }

            // 3. Session Trajectory Cohesion (language & mood flow across last 3 tracks)
            var trajectoryScore = 0.0
            val candLang = LanguageRecommendationService.inferLanguage(cand)
            if (dominantSessionLang != null && candLang.equals(dominantSessionLang, ignoreCase = true)) {
                trajectoryScore += 0.55
            }
            val candMood = MoodRecommendationService.resolveMood(cand)
            if (dominantSessionMood != null && MoodRecommendationService.isCompatibleMood(dominantSessionMood.displayName, candMood.displayName)) {
                trajectoryScore += 0.45
            }

            val combined = (markovScore * 0.50 + secondOrderScore * 0.15 + trajectoryScore * 0.35).coerceIn(0.0, 1.0)
            result[cand.id] = combined
        }

        return result
    }
}
