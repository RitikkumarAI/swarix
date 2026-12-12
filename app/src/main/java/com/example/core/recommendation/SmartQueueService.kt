package com.example.core.recommendation

import com.example.core.model.Song

/**
 * Smart Dynamic Queue Service.
 *
 * Manages the active playback queue by cleanly distinguishing:
 * - Manually added / user-curated tracks (playlists, Play Next, Add to Queue)
 * - Auto-recommended Up-Next tracks generated dynamically by the AI engine
 *
 * Guarantees:
 * - Never overwrites manually queued items without explicit user action
 * - Deduplicates song IDs in upcoming queue
 * - Replaces only the auto-recommended tail when a user picks a new seed song from Search/Home
 * - Preserves persistent anti-repetition cooldowns across queue updates
 */
object SmartQueueService {

    /**
     * Builds an initial smart dynamic queue for a single seed song (e.g., clicked from Search/Home),
     * instead of dumping the entire unsorted/statically-sorted DB catalog.
     */
    fun buildDynamicSeedQueue(
        seedSong: Song,
        recommendedUpNext: List<Song>,
        existingUpcomingManualTracks: List<Song> = emptyList(),
        maxAutoTracks: Int = 8
    ): List<Song> {
        val result = mutableListOf(seedSong)
        val seenIds = mutableSetOf(seedSong.id)

        // Preserve any explicit manual queue items after the seed song first
        for (manual in existingUpcomingManualTracks) {
            if (manual.isAvailable && manual.contentUri.isNotBlank() && seenIds.add(manual.id)) {
                result.add(manual)
            }
        }

        // Append diverse, non-duplicate AI recommendations
        var addedAuto = 0
        for (rec in recommendedUpNext) {
            if (addedAuto >= maxAutoTracks) break
            if (rec.isAvailable && rec.contentUri.isNotBlank() && seenIds.add(rec.id)) {
                result.add(rec)
                addedAuto++
            }
        }

        return result
    }

    /**
     * Merges newly auto-generated songs into the existing queue without duplicating IDs
     * or disrupting the currently playing song or manually queued items.
     */
    fun appendRecommendedTracks(
        currentQueue: List<Song>,
        currentIndex: Int,
        newRecommendations: List<Song>,
        maxAppendCount: Int = 6
    ): List<Song> {
        val existingIds = currentQueue.map { it.id }.toMutableSet()
        val toAdd = mutableListOf<Song>()
        for (rec in newRecommendations) {
            if (toAdd.size >= maxAppendCount) break
            if (rec.isAvailable && rec.contentUri.isNotBlank() && existingIds.add(rec.id)) {
                toAdd.add(rec)
            }
        }
        return if (toAdd.isEmpty()) currentQueue else currentQueue + toAdd
    }

    /**
     * Builds an offline/failure-safe fallback queue purely from metadata & anti-repetition
     * when online radio or ML personalization is unavailable.
     */
    fun buildMetadataFallbackQueue(
        baseSong: Song,
        catalog: List<Song>,
        recentHistoryIds: List<String>,
        upcomingQueueIds: Set<String>,
        limit: Int = 8
    ): List<Song> {
        val baseLang = LanguageRecommendationService.inferLanguage(baseSong)
        val baseArtists = AudioSimilarityService.tokenizeArtists(baseSong.artist)
        val baseMood = MoodRecommendationService.resolveMood(baseSong)

        val candidates = catalog.filter { s ->
            s.id != baseSong.id &&
                s.isAvailable &&
                s.contentUri.isNotBlank() &&
                !upcomingQueueIds.contains(s.id)
        }

        val strictPool = candidates.filter { !recentHistoryIds.take(20).contains(it.id) }
            .ifEmpty { candidates.filter { !recentHistoryIds.take(5).contains(it.id) } }
            .ifEmpty { candidates }

        return strictPool.sortedByDescending { cand ->
            var score = 0
            val candLang = LanguageRecommendationService.inferLanguage(cand)
            if (candLang == baseLang) score += 50
            if (cand.genre.equals(baseSong.genre, ignoreCase = true)) score += 30
            if (AudioSimilarityService.tokenizeArtists(cand.artist).intersect(baseArtists).isNotEmpty()) score += 20
            if (MoodRecommendationService.resolveMood(cand) == baseMood) score += 20
            if (recentHistoryIds.take(50).contains(cand.id)) score -= 40
            score
        }.take(limit)
    }
}
