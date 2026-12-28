package com.example.core.recommendation

import com.example.core.model.Song
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.RecommendationFeedbackEntity
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Spotify BaRT (Bandits for Recommendations as Treatments) Contextual Explore-Exploit Engine.
 *
 * Implements Spotify's contextual multi-armed bandit feedback loop:
 * - Follows Spotify's 30-second engagement rule: streams >= 30s (or >= 45% completion / likes)
 *   count as positive reward (alpha += weight); early skips (< 30s) or dislikes count as failure (beta += weight).
 * - Balances Exploitation (high empirical reward mean `alpha / (alpha + beta)`) and
 *   Exploration (UCB1 / Beta posterior uncertainty bonus on under-exposed artists, clusters & moods)
 *   so recommendations pivot dynamically without trapping listeners in repetitive loops.
 */
object SpotifyBaRTBanditService {

    data class BanditArmStats(
        val alpha: Double = 1.0, // Uniform Beta(1, 1) prior successes
        val beta: Double = 1.0   // Uniform Beta(1, 1) prior failures
    ) {
        val totalPulls: Double get() = (alpha + beta - 2.0).coerceAtLeast(0.0)
        val empiricalMean: Double get() = (alpha / (alpha + beta)).coerceIn(0.0, 1.0)
    }

    data class BaRTSnapshot(
        val armStats: Map<String, BanditArmStats> = emptyMap(),
        val totalPulls: Double = 0.0
    )

    data class BaRTScore(
        val exploitExpectation: Double, // [0.0 .. 1.0]
        val exploreUcbBonus: Double,    // [0.0 .. 1.0]
        val combinedBanditScore: Double // [0.0 .. 1.0]
    )

    // In-memory live online reward accumulator updated immediately on play/complete/skip/like/dislike
    private val liveArmStats = ConcurrentHashMap<String, BanditArmStats>()

    /**
     * Real-time online bandit update called as playback telemetry arrives.
     * Enforces Spotify's 30s threshold rule: listened >= 30_000ms OR completed >= 45% -> success;
     * early skip (< 30_000ms) -> failure.
     */
    fun recordListenOutcome(
        song: Song,
        durationListenedMs: Long,
        completionPercent: Float,
        isSkipped: Boolean
    ) {
        val isSuccess = !isSkipped && (durationListenedMs >= 30_000L || completionPercent >= 0.45f)
        val rewardMagnitude = when {
            completionPercent >= 0.85f -> 1.5
            isSuccess -> 1.0
            isSkipped && durationListenedMs < 15_000L -> 1.4
            else -> 1.0
        }
        val arms = extractArmsForSong(song)
        for (arm in arms) {
            liveArmStats.compute(arm) { _, prev ->
                val cur = prev ?: BanditArmStats()
                if (isSuccess) {
                    cur.copy(alpha = (cur.alpha + rewardMagnitude).coerceAtMost(500.0))
                } else {
                    cur.copy(beta = (cur.beta + rewardMagnitude).coerceAtMost(500.0))
                }
            }
        }
    }

    fun recordExplicitSignal(song: Song, positive: Boolean, magnitude: Double = 2.0) {
        val arms = extractArmsForSong(song)
        for (arm in arms) {
            liveArmStats.compute(arm) { _, prev ->
                val cur = prev ?: BanditArmStats()
                if (positive) {
                    cur.copy(alpha = (cur.alpha + magnitude).coerceAtMost(500.0))
                } else {
                    cur.copy(beta = (cur.beta + magnitude).coerceAtMost(500.0))
                }
            }
        }
    }

    /**
     * Builds a snapshot combining Room persistence (playback history & recommendation telemetry)
     * with live session bandit updates.
     */
    fun buildSnapshot(
        songMap: Map<String, Song>,
        historyEntities: List<PlaybackHistoryEntity> = emptyList(),
        feedbackEvents: List<RecommendationFeedbackEntity> = emptyList()
    ): BaRTSnapshot {
        val accum = HashMap<String, Pair<Double, Double>>() // arm -> (alphaAdds, betaAdds)

        fun addReward(song: Song, successAdd: Double, failAdd: Double) {
            for (arm in extractArmsForSong(song)) {
                val (s, f) = accum[arm] ?: (0.0 to 0.0)
                accum[arm] = (s + successAdd) to (f + failAdd)
            }
        }

        for (h in historyEntities) {
            val song = songMap[h.songId] ?: continue
            val isSuccess = !h.isSkipped && (h.durationListenedMs >= 30_000L || h.completionPercent >= 0.45f)
            if (isSuccess) {
                val w = if (h.completionPercent >= 0.85f) 1.3 else 0.9
                addReward(song, w, 0.0)
            } else if (h.isSkipped || h.durationListenedMs in 1L..29_999L) {
                addReward(song, 0.0, 1.0)
            }
        }

        for (ev in feedbackEvents) {
            val song = songMap[ev.recommendedSongId] ?: continue
            when (ev.action) {
                "COMPLETED", "LIKED" -> addReward(song, 1.5, 0.0)
                "CLICKED" -> addReward(song, 0.7, 0.0)
                "SKIPPED", "DISLIKED" -> addReward(song, 0.0, 1.5)
            }
        }

        val merged = HashMap<String, BanditArmStats>(accum.size + liveArmStats.size)
        val allKeys = accum.keys + liveArmStats.keys
        var totalPulls = 0.0
        for (key in allKeys) {
            val (s, f) = accum[key] ?: (0.0 to 0.0)
            val live = liveArmStats[key]
            val liveS = (live?.alpha ?: 1.0) - 1.0
            val liveF = (live?.beta ?: 1.0) - 1.0
            // Blend DB history + live session without double-counting overly fast
            val alpha = (1.0 + maxOf(s, liveS)).coerceAtMost(500.0)
            val beta = (1.0 + maxOf(f, liveF)).coerceAtMost(500.0)
            val stats = BanditArmStats(alpha = alpha, beta = beta)
            merged[key] = stats
            totalPulls += stats.totalPulls
        }

        return BaRTSnapshot(armStats = merged, totalPulls = totalPulls.coerceAtLeast(1.0))
    }

    /**
     * Evaluates a track's BaRT contextual bandit score combining empirical Beta mean (Exploit)
     * with UCB1 exploration bonus scaled by [explorationWeight].
     */
    fun scoreTrack(
        song: Song,
        snapshot: BaRTSnapshot?,
        explorationWeight: Double = 0.30,
        deterministic: Boolean = false,
        rng: Random? = null
    ): BaRTScore {
        val arms = extractArmsForSong(song)
        val map = snapshot?.armStats
        val totalPulls = (snapshot?.totalPulls ?: 1.0).coerceAtLeast(1.0)

        var weightedMean = 0.0
        var weightedUcb = 0.0
        val armWeights = doubleArrayOf(0.50, 0.30, 0.20) // primaryArtist, cluster, mood

        for (i in arms.indices) {
            val armKey = arms[i]
            val w = armWeights.getOrElse(i) { 0.20 }
            val stats = map?.get(armKey) ?: liveArmStats[armKey] ?: BanditArmStats()
            val mean = stats.empiricalMean
            val pulls = stats.totalPulls + 1.0
            // Contextual UCB1 uncertainty term bounded into [0..1]
            val ucb = (sqrt((2.0 * ln(totalPulls + 2.0)) / pulls) * 0.45).coerceIn(0.0, 1.0)

            // Small Beta posterior standard deviation jitter when live stochastic exploration is allowed
            val thompsonJitter = if (!deterministic && rng != null) {
                val variance = (stats.alpha * stats.beta) / ((stats.alpha + stats.beta) * (stats.alpha + stats.beta) * (stats.alpha + stats.beta + 1.0))
                (rng.nextDouble() - 0.5) * 2.0 * sqrt(variance) * 0.4
            } else 0.0

            weightedMean += w * (mean + thompsonJitter).coerceIn(0.0, 1.0)
            weightedUcb += w * ucb
        }

        val exploit = weightedMean.coerceIn(0.0, 1.0)
        val explore = weightedUcb.coerceIn(0.0, 1.0)
        val alpha = explorationWeight.coerceIn(0.05, 0.70)
        val combined = ((1.0 - alpha) * exploit + alpha * explore).coerceIn(0.0, 1.0)

        return BaRTScore(
            exploitExpectation = exploit,
            exploreUcbBonus = explore,
            combinedBanditScore = combined
        )
    }

    internal fun extractArmsForSong(song: Song): List<String> {
        val primaryArtist = AudioSimilarityService.tokenizeArtists(song.artist).firstOrNull()
            ?: song.artist.lowercase().trim()
        val clusterName = SmartRecommendationEngine.findMatchingCluster(song)?.name ?: "GENERAL"
        val moodName = MoodRecommendationService.resolveMood(song).displayName.lowercase()
        return listOf(
            "artist:$primaryArtist",
            "cluster:$clusterName",
            "mood:$moodName"
        )
    }

    internal fun resetLiveStatsForTest() {
        liveArmStats.clear()
    }
}
