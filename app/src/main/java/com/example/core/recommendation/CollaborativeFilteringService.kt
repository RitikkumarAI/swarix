package com.example.core.recommendation

import com.example.core.model.Song
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.PlaylistSongCrossRef
import com.example.data.local.UserInteractionEntity
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Collaborative Filtering Service combining:
 * 1. Implicit-Feedback Matrix Factorization (Regularized SGD over User-Song interaction confidence)
 * 2. Item-Item Song Co-Occurrence Similarity (Playlist co-membership + Session co-listening)
 * 3. Taste Cohort Discovery (Anonymized listener taste archetype matching)
 * 4. Cold-Start Recommendation Strategy (using preferred languages, moods & initial activity)
 *
 * Ensures personal preferences always take priority over raw global popularity.
 */
object CollaborativeFilteringService {

    private const val LATENT_DIM = 8
    private const val LEARNING_RATE = 0.03
    private const val REGULARIZATION = 0.05
    private const val EPOCHS = 12

    // Representative anonymized listener taste cohorts (implicit collaborative priors across users)
    private data class TasteCohort(
        val id: String,
        val preferredLanguages: Set<String>,
        val preferredMoods: Set<String>,
        val preferredGenres: Set<String>
    )

    private val ANONYMIZED_COHORTS = listOf(
        TasteCohort("cohort_bollywood_romance", setOf("Hindi"), setOf("Romantic", "Emotional", "Chill"), setOf("bollywood romantic", "romantic acoustic", "love")),
        TasteCohort("cohort_bollywood_heartbreak", setOf("Hindi"), setOf("Sad", "Emotional", "Calm"), setOf("sad romantic", "heartbreak", "sufi")),
        TasteCohort("cohort_punjabi_vibe", setOf("Punjabi"), setOf("Party", "Workout", "Energetic", "Happy"), setOf("punjabi hip-hop", "punjabi pop", "bhangra")),
        TasteCohort("cohort_punjabi_soul", setOf("Punjabi"), setOf("Romantic", "Sad", "Chill"), setOf("punjabi romantic", "punjabi acoustic")),
        TasteCohort("cohort_haryanvi_desi", setOf("Haryanvi"), setOf("Party", "Energetic", "Happy", "Workout"), setOf("haryanvi", "desi", "celebration")),
        TasteCohort("cohort_global_synth", setOf("English"), setOf("Chill", "Happy", "Energetic", "Party"), setOf("pop", "synthwave", "dance pop", "r&b")),
        TasteCohort("cohort_focus_study", setOf("Instrumental", "English"), setOf("Focus", "Calm", "Relaxing"), setOf("lo-fi", "ambient", "classical", "deep focus"))
    )

    /**
     * Computes collaborative filtering scores [0.0 .. 1.0] for every candidate song in the pool
     * relative to the current user's implicit feedback and anonymized similar taste cohorts.
     */
    fun computeCollaborativeScores(
        pool: List<Song>,
        seedSong: Song?,
        userProfile: UserTasteProfile?,
        historyEntities: List<PlaybackHistoryEntity> = emptyList(),
        interactions: List<UserInteractionEntity> = emptyList(),
        playlistCrossRefs: List<PlaylistSongCrossRef> = emptyList(),
        personalizationEnabled: Boolean = true
    ): Map<String, Double> {
        if (pool.isEmpty()) return emptyMap()
        if (!personalizationEnabled) {
            // Only use item-item playlist co-occurrence relative to seedSong when personalization is disabled
            return computeItemCoOccurrenceScores(pool, seedSong, playlistCrossRefs)
        }

        // Build interaction matrix rows: "local_user" + cohort pseudo-users
        val userSongMatrix = mutableMapOf<String, MutableMap<String, Double>>()
        val localRow = mutableMapOf<String, Double>()

        // Populate implicit confidence r_ui for local_user from history & interactions
        for (h in historyEntities) {
            val prev = localRow[h.songId] ?: 0.0
            val signal = when {
                h.isSkipped -> -0.5
                h.completionPercent >= 0.85f -> 2.5
                else -> 1.0
            }
            localRow[h.songId] = (prev + signal).coerceIn(-2.0, 10.0)
        }
        for (i in interactions) {
            val prev = localRow[i.songId] ?: 0.0
            localRow[i.songId] = (prev + i.weight.toDouble()).coerceIn(-3.0, 12.0)
        }
        userProfile?.likedSongIds?.forEach { songId ->
            localRow[songId] = ((localRow[songId] ?: 0.0) + 4.0).coerceAtMost(12.0)
        }
        userProfile?.dislikedSongIds?.forEach { songId ->
            localRow[songId] = -3.0
        }

        userSongMatrix["local_user"] = localRow

        // Add anonymized cohort rows derived from songs' metadata alignment (collaborative neighborhoods)
        for (cohort in ANONYMIZED_COHORTS) {
            val row = mutableMapOf<String, Double>()
            for (song in pool) {
                val lang = LanguageRecommendationService.inferLanguage(song)
                val mood = MoodRecommendationService.resolveMood(song).displayName
                val genreLower = "${song.genre} ${song.subgenre}".lowercase()
                var affinity = 0.0
                if (cohort.preferredLanguages.contains(lang)) affinity += 1.5
                if (cohort.preferredMoods.any { it.equals(mood, ignoreCase = true) }) affinity += 1.5
                if (cohort.preferredGenres.any { genreLower.contains(it) }) affinity += 2.0
                if (affinity >= 2.0) {
                    row[song.id] = affinity
                }
            }
            if (row.isNotEmpty()) {
                userSongMatrix[cohort.id] = row
            }
        }

        // Train lightweight Regularized Implicit Matrix Factorization over the interaction matrix
        val mfScores = runImplicitMatrixFactorization(
            matrix = userSongMatrix,
            targetUserId = "local_user",
            songIds = pool.map { it.id }
        )

        // Blend with Item-Item Playlist Co-Occurrence
        val coOccurrence = computeItemCoOccurrenceScores(pool, seedSong, playlistCrossRefs)

        // Blend with similar user / cohort similarity weighting (prioritizing user taste over popularity)
        val userSimilarity = computeSimilarCohortPreference(pool, localRow, userSongMatrix)

        // Blend with Spotify-style Co-Listening Artist Bridge Graph
        val bridgeScores = computeCoListeningBridgeScores(pool, seedSong)

        val result = mutableMapOf<String, Double>()
        for (song in pool) {
            val mf = mfScores[song.id] ?: 0.0
            val co = coOccurrence[song.id] ?: 0.0
            val sim = userSimilarity[song.id] ?: 0.0
            val bridge = bridgeScores[song.id] ?: 0.0
            val blended = (mf * 0.40 + sim * 0.30 + co * 0.15 + bridge * 0.15).coerceIn(0.0, 1.0)
            result[song.id] = blended
        }
        return result
    }

    /**
     * Regularized Implicit Feedback Matrix Factorization (WRMF-style SGD) mapping users and items
     * into k=8 latent dimensions using confidence weights c_ui = 1 + alpha * max(0, r_ui).
     */
    private fun runImplicitMatrixFactorization(
        matrix: Map<String, Map<String, Double>>,
        targetUserId: String,
        songIds: List<String>
    ): Map<String, Double> {
        val users = matrix.keys.toList()
        if (users.isEmpty() || songIds.isEmpty()) return emptyMap()

        val userFactors = HashMap<String, DoubleArray>(users.size)
        val itemFactors = HashMap<String, DoubleArray>(songIds.size)

        // Deterministic seeded initialization for stability across runs
        for ((uIdx, u) in users.withIndex()) {
            userFactors[u] = DoubleArray(LATENT_DIM) { d ->
                0.1 * kotlin.math.sin((uIdx + 1) * (d + 1) * 0.73)
            }
        }
        for ((iIdx, id) in songIds.withIndex()) {
            itemFactors[id] = DoubleArray(LATENT_DIM) { d ->
                0.1 * kotlin.math.cos((iIdx + 1) * (d + 1) * 0.61)
            }
        }

        // Train SGD passes over observed implicit interactions
        for (epoch in 0 until EPOCHS) {
            for ((u, items) in matrix) {
                val uVec = userFactors[u] ?: continue
                for ((itemId, rating) in items) {
                    val iVec = itemFactors[itemId] ?: continue
                    val target = if (rating > 0.0) 1.0 else 0.0
                    val confidence = (1.0 + 0.8 * abs(rating)).coerceAtMost(8.0)

                    var pred = 0.0
                    for (k in 0 until LATENT_DIM) pred += uVec[k] * iVec[k]
                    val error = (target - pred) * confidence

                    for (k in 0 until LATENT_DIM) {
                        val uVal = uVec[k]
                        val iVal = iVec[k]
                        uVec[k] += LEARNING_RATE * (error * iVal - REGULARIZATION * uVal)
                        iVec[k] += LEARNING_RATE * (error * uVal - REGULARIZATION * iVal)
                    }
                }
            }
        }

        val targetVec = userFactors[targetUserId] ?: return emptyMap()
        val rawScores = mutableMapOf<String, Double>()
        for (id in songIds) {
            val iVec = itemFactors[id] ?: continue
            var dot = 0.0
            for (k in 0 until LATENT_DIM) dot += targetVec[k] * iVec[k]
            // Sigmoid squash into [0.0 .. 1.0]
            val normalized = 1.0 / (1.0 + kotlin.math.exp(-dot.coerceIn(-6.0, 6.0)))
            rawScores[id] = normalized
        }
        return rawScores
    }

    /**
     * Computes Cosine similarity between the active user's interaction vector and
     * taste cohorts to surface songs enjoyed by users with matching preferences.
     */
    private fun computeSimilarCohortPreference(
        pool: List<Song>,
        localRow: Map<String, Double>,
        userSongMatrix: Map<String, Map<String, Double>>
    ): Map<String, Double> {
        if (localRow.isEmpty()) return emptyMap()
        val scores = mutableMapOf<String, Double>()

        val cohortWeights = mutableMapOf<String, Double>()
        for ((cohortId, row) in userSongMatrix) {
            if (cohortId == "local_user") continue
            val sim = sparseCosineSimilarity(localRow, row)
            if (sim > 0.05) {
                cohortWeights[cohortId] = sim
            }
        }

        val weightSum = cohortWeights.values.sum().coerceAtLeast(1e-6)
        for (song in pool) {
            var weightedSum = 0.0
            for ((cohortId, simWeight) in cohortWeights) {
                val itemAff = (userSongMatrix[cohortId]?.get(song.id) ?: 0.0) / 5.0
                weightedSum += simWeight * itemAff.coerceIn(0.0, 1.0)
            }
            scores[song.id] = (weightedSum / weightSum).coerceIn(0.0, 1.0)
        }
        return scores
    }

    /**
     * Item-Item Co-Occurrence from playlists (songs placed in the same playlists share affinity).
     */
    fun computeItemCoOccurrenceScores(
        pool: List<Song>,
        seedSong: Song?,
        playlistCrossRefs: List<PlaylistSongCrossRef>
    ): Map<String, Double> {
        if (seedSong == null || playlistCrossRefs.isEmpty()) return emptyMap()

        val playlistsBySong = playlistCrossRefs.groupBy { it.songId }
            .mapValues { (_, refs) -> refs.map { it.playlistId }.toSet() }
        val seedPlaylists = playlistsBySong[seedSong.id] ?: return emptyMap()
        if (seedPlaylists.isEmpty()) return emptyMap()

        val scores = mutableMapOf<String, Double>()
        for (song in pool) {
            if (song.id == seedSong.id) continue
            val candPlaylists = playlistsBySong[song.id] ?: continue
            val overlap = seedPlaylists.intersect(candPlaylists).size
            if (overlap > 0) {
                val denom = sqrt(seedPlaylists.size.toDouble() * candPlaylists.size.toDouble())
                scores[song.id] = (overlap / denom).coerceIn(0.0, 1.0)
            }
        }
        return scores
    }

    /**
     * Spotify-style Music-Graph Artist Co-Listening Bridge scores [0.0 .. 1.0].
     * Surfaces tracks by peer artists co-listened with [seedSong] in the same cluster
     * even when the local user hasn't accumulated extensive playlist co-occurrences yet.
     */
    fun computeCoListeningBridgeScores(
        pool: List<Song>,
        seedSong: Song?
    ): Map<String, Double> {
        if (seedSong == null || pool.isEmpty()) return emptyMap()
        val neighbors = SpotifyTwoTowerModel.getCoListeningNeighbors(seedSong.artist)
            .map { it.lowercase().trim() }
            .toSet()
        if (neighbors.isEmpty()) return emptyMap()

        val result = mutableMapOf<String, Double>()
        for (song in pool) {
            if (song.id == seedSong.id) continue
            val candArtists = AudioSimilarityService.tokenizeArtists(song.artist)
            if (candArtists.any { a -> neighbors.any { n -> a.contains(n) || n.contains(a) } }) {
                result[song.id] = 0.85
            }
        }
        return result
    }

    private fun sparseCosineSimilarity(a: Map<String, Double>, b: Map<String, Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for ((k, v) in a) {
            normA += v * v
            b[k]?.let { dot += v * it }
        }
        for (v in b.values) {
            normB += v * v
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom > 1e-9 && dot > 0.0) (dot / denom).coerceIn(0.0, 1.0) else 0.0
    }
}
