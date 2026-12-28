package com.example.core.recommendation

import com.example.core.model.Song
import kotlin.math.exp
import kotlin.random.Random

/**
 * Diversity-Aware & Controlled Exploration Optimization Service.
 *
 * Implements:
 * 1. Configurable Exploration Mix (default: 70% Highly Relevant, 20% Related Discovery, 10% Fresh/Under-explored)
 * 2. Maximal Marginal Relevance (MMR) to ensure variety across artists, albums, and moods
 * 3. Weighted Probabilistic Sampling (Softmax / Gumbel-like temperature) so repeated runs
 *    don't deterministically lock onto the exact same top 4 songs.
 */
object DiversityOptimizationService {

    /**
     * Selects a diverse, non-monotonous batch of [limit] songs from scored candidates
     * while enforcing artist & album diversity caps and controlled exploration.
     */
    fun selectDiverseBatch(
        scoredCandidates: List<ScoredRecommendation>,
        context: RecommendationContext,
        limit: Int = 10,
        randomSeed: Long? = null
    ): List<ScoredRecommendation> {
        if (scoredCandidates.isEmpty()) return emptyList()

        val sorted = scoredCandidates
            .filter { it.score > -200.0 }
            .distinctBy { it.song.id }
            .sortedByDescending { it.score }

        if (sorted.size <= 1) return sorted.take(limit)

        val config = context.explorationConfig
        val rng = if (randomSeed != null) Random(randomSeed) else Random(System.nanoTime())

        val selected = mutableListOf<ScoredRecommendation>()
        val selectedIds = mutableSetOf<String>()
        val selectedBaseTitles = mutableSetOf<String>()
        val artistCounts = mutableMapOf<String, Int>()
        val albumCounts = mutableMapOf<String, Int>()
        var lastPrimaryArtist: String? = null

        val relevantTarget = ((limit * config.highlyRelevantRatio).toInt()).coerceAtLeast(1)
        val relatedTarget = (limit * config.relatedDiscoveryRatio).toInt()
        val maxSameArtist = if (context.radioMode == RadioMode.ARTIST_RADIO) limit else config.maxSameArtistPerBatch

        // Partition into 3 tiers within relevance bounds (always keeping positive relevance)
        val positiveCandidates = sorted.filter { it.score > 5.0 }.ifEmpty { sorted }
        val topRelevantPool = positiveCandidates.take((limit * 2).coerceAtLeast(6)).toMutableList()
        val baseArtists = context.currentSong?.let { AudioSimilarityService.tokenizeArtists(it.artist) } ?: emptySet()

        val relatedDiscoveryPool = positiveCandidates
            .filter { cand ->
                val candArtists = AudioSimilarityService.tokenizeArtists(cand.song.artist)
                candArtists.intersect(baseArtists).isEmpty() &&
                    cand.breakdown.languageScore >= 0.45 &&
                    !AudioSimilarityService.isLowQualityRemixOrEdit(cand.song)
            }
            .toMutableList()

        val freshExplorationPool = positiveCandidates
            .filter { cand ->
                cand.breakdown.discoveryScore >= 0.60 &&
                    cand.breakdown.languageScore >= 0.45 &&
                    !AudioSimilarityService.isLowQualityRemixOrEdit(cand.song)
            }
            .toMutableList()

        val similarVibePool = positiveCandidates
            .filter { cand -> cand.breakdown.moodScore >= 0.60 && cand.breakdown.languageScore >= 0.45 }
            .ifEmpty { topRelevantPool }
            .toMutableList()

        // Helper to pick using MMR + consecutive-artist avoidance + weighted softmax sampling inside a pool
        fun pickNextFromPool(pool: MutableList<ScoredRecommendation>): ScoredRecommendation? {
            val baseEligible = pool.filter { cand ->
                if (selectedIds.contains(cand.song.id)) return@filter false
                val baseTitle = AudioSimilarityService.normalizeBaseTitle(cand.song.title)
                if (baseTitle.length >= 3 && selectedBaseTitles.contains(baseTitle) &&
                    pool.any { alt ->
                        !selectedIds.contains(alt.song.id) &&
                            !selectedBaseTitles.contains(AudioSimilarityService.normalizeBaseTitle(alt.song.title))
                    }
                ) {
                    return@filter false
                }
                val primaryArtist = AudioSimilarityService.tokenizeArtists(cand.song.artist).firstOrNull()
                    ?: cand.song.artist.lowercase().trim()
                val aCount = artistCounts[primaryArtist] ?: 0
                if (aCount >= maxSameArtist && pool.any { alt ->
                        val altArtist = AudioSimilarityService.tokenizeArtists(alt.song.artist).firstOrNull() ?: alt.song.artist.lowercase().trim()
                        !selectedIds.contains(alt.song.id) && (artistCounts[altArtist] ?: 0) < maxSameArtist
                    }) {
                    return@filter false
                }
                true
            }
            if (baseEligible.isEmpty()) return null

            // Avoid back-to-back same primary artist unless in Artist Radio or no alternative exists
            val nonConsecutiveEligible = if (context.radioMode != RadioMode.ARTIST_RADIO && lastPrimaryArtist != null) {
                baseEligible.filter { cand ->
                    val primary = AudioSimilarityService.tokenizeArtists(cand.song.artist).firstOrNull()
                        ?: cand.song.artist.lowercase().trim()
                    primary != lastPrimaryArtist
                }.ifEmpty { baseEligible }
            } else {
                baseEligible
            }

            // Compute MMR adjusted scores against already selected songs
            val mmrCandidates = nonConsecutiveEligible.map { cand ->
                val maxSimToSelected = if (selected.isEmpty()) 0.0 else {
                    selected.maxOf { prev ->
                        AudioSimilarityService.computeMetadataContentSimilarity(cand.song, prev.song)
                    }
                }
                val candAlbum = cand.song.album.lowercase().trim()
                val albumDupPenalty = if (candAlbum.isNotBlank() && (albumCounts[candAlbum] ?: 0) >= 1) 12.0 else 0.0
                val mmrScore = cand.score * 0.78 - (maxSimToSelected * 25.0) - albumDupPenalty
                cand to mmrScore
            }.sortedByDescending { it.second }

            val chosen = weightedSampleTopK(mmrCandidates.take(6), config.samplingTemperature, rng)
            pool.removeAll { it.song.id == chosen.song.id }
            return chosen
        }

        // Interleave selection according to filter mode or 70% Relevant / 20% Related Discovery / 10% Exploration
        var slotIndex = 0
        while (selected.size < limit && selected.size < positiveCandidates.size) {
            val picked: ScoredRecommendation? = when {
                context.filter == RecommendationFilter.DISCOVER -> {
                    pickNextFromPool(freshExplorationPool)
                        ?: pickNextFromPool(relatedDiscoveryPool)
                        ?: pickNextFromPool(topRelevantPool)
                }
                context.filter == RecommendationFilter.FAMILIAR -> {
                    pickNextFromPool(topRelevantPool)
                        ?: pickNextFromPool(relatedDiscoveryPool)
                }
                context.filter == RecommendationFilter.SIMILAR_VIBE -> {
                    pickNextFromPool(similarVibePool)
                        ?: pickNextFromPool(topRelevantPool)
                        ?: pickNextFromPool(relatedDiscoveryPool)
                }
                slotIndex < relevantTarget -> {
                    pickNextFromPool(topRelevantPool)
                        ?: pickNextFromPool(relatedDiscoveryPool)
                        ?: pickNextFromPool(freshExplorationPool)
                }
                slotIndex < relevantTarget + relatedTarget -> {
                    pickNextFromPool(relatedDiscoveryPool)
                        ?: pickNextFromPool(freshExplorationPool)
                        ?: pickNextFromPool(topRelevantPool)
                }
                else -> {
                    pickNextFromPool(freshExplorationPool)
                        ?: pickNextFromPool(relatedDiscoveryPool)
                        ?: pickNextFromPool(topRelevantPool)
                }
            }

            val finalPick = picked ?: positiveCandidates.firstOrNull { !selectedIds.contains(it.song.id) } ?: break
            selected.add(finalPick)
            selectedIds.add(finalPick.song.id)
            AudioSimilarityService.normalizeBaseTitle(finalPick.song.title)
                .takeIf { it.length >= 3 }
                ?.let { selectedBaseTitles.add(it) }
            val primaryArtist = AudioSimilarityService.tokenizeArtists(finalPick.song.artist).firstOrNull()
                ?: finalPick.song.artist.lowercase().trim()
            lastPrimaryArtist = primaryArtist
            artistCounts[primaryArtist] = (artistCounts[primaryArtist] ?: 0) + 1
            val album = finalPick.song.album.lowercase().trim()
            if (album.isNotBlank()) albumCounts[album] = (albumCounts[album] ?: 0) + 1
            slotIndex++
        }

        return selected
    }

    private fun weightedSampleTopK(
        candidates: List<Pair<ScoredRecommendation, Double>>,
        temperature: Double,
        rng: Random
    ): ScoredRecommendation {
        if (candidates.size == 1) return candidates.first().first
        val temp = temperature.coerceIn(0.05, 2.0)
        val maxScore = candidates.maxOf { it.second }

        val weights = candidates.map { (_, score) ->
            // Scale delta so scores ~50-100 map meaningfully under softmax
            val delta = ((score - maxScore) / 18.0) / temp
            exp(delta.coerceIn(-10.0, 0.0))
        }
        val totalWeight = weights.sum()
        if (totalWeight <= 0.0) return candidates.first().first

        var r = rng.nextDouble() * totalWeight
        for (i in candidates.indices) {
            r -= weights[i]
            if (r <= 0.0) return candidates[i].first
        }
        return candidates.first().first
    }
}
