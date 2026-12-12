package com.example.core.recommendation

import com.example.core.model.Song
import com.example.data.local.MusicDao
import com.example.data.local.RecommendationFeedbackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Recommendation Quality Monitoring & Feedback Service.
 *
 * Logs recommendation impressions, clicks, completions, skips, likes, dislikes,
 * and queue failures, and computes offline evaluation quality metrics:
 * - Click-Through Rate (CTR)
 * - Completion Rate
 * - Skip Rate
 * - Acceptance Rate
 * - Artist & Genre Diversity
 * - Language Accuracy
 * - Discovery Rate
 * - Queue Failure Rate
 */
object RecommendationFeedbackService {

    suspend fun logFeedback(
        musicDao: MusicDao,
        recommendationId: String = "",
        seedSongId: String,
        recommendedSongId: String,
        action: String, // SHOWN, CLICKED, COMPLETED, SKIPPED, LIKED, DISLIKED, QUEUE_FAILED
        score: Double = 0.0,
        filterMode: String = "ALL"
    ) = withContext(Dispatchers.IO) {
        try {
            musicDao.insertRecommendationFeedback(
                RecommendationFeedbackEntity(
                    recommendationId = recommendationId,
                    seedSongId = seedSongId,
                    recommendedSongId = recommendedSongId,
                    action = action,
                    score = score,
                    filterMode = filterMode,
                    timestamp = System.currentTimeMillis()
                )
            )
        } catch (_: Exception) {}
    }

    /**
     * Evaluates recommendation quality metrics from recorded telemetry & candidate batches.
     */
    suspend fun computeQualityMetrics(
        musicDao: MusicDao,
        allSongs: List<Song>
    ): RecommendationQualityMetrics = withContext(Dispatchers.IO) {
        val events = musicDao.getRecentRecommendationFeedback(limit = 500)
        val songMap = allSongs.associateBy { it.id }
        computeMetricsFromEvents(events, songMap)
    }

    fun computeMetricsFromEvents(
        events: List<RecommendationFeedbackEntity>,
        songMap: Map<String, Song>
    ): RecommendationQualityMetrics {
        if (events.isEmpty()) return RecommendationQualityMetrics()

        val shown = events.count { it.action == "SHOWN" }.coerceAtLeast(1)
        val clicked = events.count { it.action == "CLICKED" }
        val completed = events.count { it.action == "COMPLETED" }
        val skipped = events.count { it.action == "SKIPPED" }
        val liked = events.count { it.action == "LIKED" }
        val disliked = events.count { it.action == "DISLIKED" }
        val queueFailed = events.count { it.action == "QUEUE_FAILED" }

        val playedOrActed = (clicked + completed + skipped + liked + disliked).coerceAtLeast(1)
        val recommendedSongs = events.mapNotNull { songMap[it.recommendedSongId] }.distinctBy { it.id }

        val uniqueArtists = recommendedSongs.map { it.artist.lowercase().trim() }.distinct().size
        val uniqueGenres = recommendedSongs.map { it.genre.lowercase().trim() }.distinct().size

        val artistDiv = if (recommendedSongs.isNotEmpty()) uniqueArtists.toDouble() / recommendedSongs.size else 0.0
        val genreDiv = if (recommendedSongs.isNotEmpty()) uniqueGenres.toDouble() / recommendedSongs.size else 0.0

        // Language accuracy: share of recommendations matching their seed track's language
        val langPairs = events.filter { it.seedSongId.isNotBlank() && it.action != "QUEUE_FAILED" }
            .mapNotNull { ev ->
                val seed = songMap[ev.seedSongId]
                val rec = songMap[ev.recommendedSongId]
                if (seed != null && rec != null) {
                    val l1 = LanguageRecommendationService.inferLanguage(seed)
                    val l2 = LanguageRecommendationService.inferLanguage(rec)
                    if (l1 != "Unknown" && l2 != "Unknown") l1.equals(l2, ignoreCase = true) else null
                } else null
            }
        val langAccuracy = if (langPairs.isNotEmpty()) langPairs.count { it }.toDouble() / langPairs.size else 1.0

        val discoveryCount = recommendedSongs.count { it.playCount <= 1 }
        val discoveryRate = if (recommendedSongs.isNotEmpty()) discoveryCount.toDouble() / recommendedSongs.size else 0.0

        return RecommendationQualityMetrics(
            totalImpressions = events.count { it.action == "SHOWN" },
            clickThroughRate = (clicked.toDouble() / shown.toDouble()).coerceIn(0.0, 1.0),
            completionRate = (completed.toDouble() / playedOrActed.toDouble()).coerceIn(0.0, 1.0),
            skipRate = (skipped.toDouble() / playedOrActed.toDouble()).coerceIn(0.0, 1.0),
            repeatRate = 0.0,
            acceptanceRate = ((clicked + completed + liked).toDouble() / playedOrActed.toDouble()).coerceIn(0.0, 1.0),
            artistDiversity = artistDiv.coerceIn(0.0, 1.0),
            genreDiversity = genreDiv.coerceIn(0.0, 1.0),
            languageAccuracy = langAccuracy.coerceIn(0.0, 1.0),
            discoveryRate = discoveryRate.coerceIn(0.0, 1.0),
            queueFailureRate = (queueFailed.toDouble() / events.size.toDouble()).coerceIn(0.0, 1.0)
        )
    }
}
