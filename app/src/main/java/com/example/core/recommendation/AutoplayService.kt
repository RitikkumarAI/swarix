package com.example.core.recommendation

import android.util.Log
import com.example.core.model.Song
import com.example.data.local.MusicDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Personalized Autoplay & Multi-Mode Radio Service.
 *
 * Powers all 6 continuous listening experiences using the same hybrid AI
 * recommendation pipeline + anti-repetition cooldown engine + resilient metadata fallback:
 * - AUTOPLAY (seamless continuation when queue finishes)
 * - SONG_RADIO (infinite station seeded from a track)
 * - ARTIST_RADIO (selected artist + sonically similar artists in same language)
 * - GENRE_RADIO (genre-anchored dynamic radio)
 * - MOOD_RADIO (mood-anchored station across 13 supported moods)
 * - PLAYLIST_RADIO (holistic station derived from playlist's aggregate sonic centroid)
 */
object AutoplayService {

    private const val TAG = "AutoplayService"

    suspend fun generateNextAutoplayBatch(
        lastSong: Song,
        localCatalog: List<Song>,
        musicDao: MusicDao,
        sessionHistory: List<Song>,
        upcomingQueueIds: Set<String>,
        preferredMoods: Set<String> = emptySet(),
        preferredLanguages: Set<String> = emptySet(),
        personalizationEnabled: Boolean = true,
        explorationRatePct: Int = 30,
        limit: Int = 8,
        onInsertOnlineSongs: (suspend (List<Song>) -> Unit)? = null
    ): List<Song> = withContext(Dispatchers.IO) {
        try {
            val baseLang = LanguageRecommendationService.inferLanguage(lastSong)
                .takeIf { it != "Unknown" } ?: preferredLanguages.firstOrNull()

            // Always fetch fresh paged online candidates when available (not gated on local >= 4!)
            // so users don't loop over the same 4-5 local seed tracks forever.
            val onlineCandidates = try {
                CandidateGenerationService.fetchDiverseOnlineCandidates(
                    baseSong = lastSong,
                    targetLanguage = baseLang,
                    targetMood = lastSong.mood,
                    targetGenre = lastSong.genre,
                    radioMode = RadioMode.AUTOPLAY,
                    limit = 20,
                    forceNextPage = true
                )
            } catch (e: Exception) {
                Log.w(TAG, "Online autoplay candidate fetch failed, using offline fallback: ${e.message}")
                emptyList()
            }

            if (onlineCandidates.isNotEmpty()) {
                onInsertOnlineSongs?.invoke(onlineCandidates)
            }

            val combinedPool = (localCatalog + onlineCandidates).distinctBy { it.id }

            val recent50Ids = musicDao.getDistinctRecentPlayedSongIds(limit = 50)
            val recentArtists = sessionHistory.takeLast(3).reversed().map { it.artist }
            val recentAlbums = sessionHistory.takeLast(4).reversed().map { it.album }

            val userProfile = if (personalizationEnabled) {
                UserTasteProfileService.getOrBuildProfile(
                    musicDao = musicDao,
                    allSongs = combinedPool,
                    preferredMoods = preferredMoods,
                    preferredLanguages = preferredLanguages
                )
            } else null

            val historyEntities = if (personalizationEnabled) musicDao.getRecentHistoryEntities(200) else emptyList()
            val interactions = if (personalizationEnabled) musicDao.getRecentInteractions(limit = 300) else emptyList()
            val feedbackEvents = if (personalizationEnabled) musicDao.getRecentRecommendationFeedback(limit = 300) else emptyList()
            val crossRefs = musicDao.getAllPlaylistCrossRefs()
            val transitions = musicDao.getAllRecentTransitions(limit = 300)
            val songMap = combinedPool.associateBy { it.id }

            val twoTowerScores = SpotifyTwoTowerModel.scoreCandidatesByTwoTower(
                candidates = combinedPool,
                currentSong = lastSong,
                sessionHistory = sessionHistory,
                userProfile = userProfile,
                personalizationEnabled = personalizationEnabled
            )
            val bartSnapshot = SpotifyBaRTBanditService.buildSnapshot(
                songMap = songMap,
                historyEntities = historyEntities,
                feedbackEvents = feedbackEvents
            )

            val collabScores = CollaborativeFilteringService.computeCollaborativeScores(
                pool = combinedPool,
                seedSong = lastSong,
                userProfile = userProfile,
                historyEntities = historyEntities,
                interactions = interactions,
                playlistCrossRefs = crossRefs,
                personalizationEnabled = personalizationEnabled
            )
            val seqScores = SequentialRecommendationService.computeSequentialScores(
                currentSong = lastSong,
                pool = combinedPool,
                transitions = transitions,
                sessionHistory = sessionHistory
            )
            val coOccurScores = CollaborativeFilteringService.computeItemCoOccurrenceScores(
                pool = combinedPool,
                seedSong = lastSong,
                playlistCrossRefs = crossRefs
            )

            val expRelated = (explorationRatePct.coerceIn(0, 70) * 0.66) / 100.0
            val expNew = (explorationRatePct.coerceIn(0, 70) * 0.34) / 100.0
            val relevant = (1.0 - expRelated - expNew).coerceIn(0.30, 1.0)

            val context = RecommendationContext(
                currentSong = lastSong,
                sessionHistory = sessionHistory,
                recentHistory50Ids = recent50Ids,
                upcomingQueueIds = upcomingQueueIds,
                recentArtistNames = recentArtists,
                recentAlbumNames = recentAlbums,
                userProfile = userProfile,
                filter = RecommendationFilter.ALL,
                radioMode = RadioMode.AUTOPLAY,
                explicitPreferredLanguages = preferredLanguages,
                personalizationEnabled = personalizationEnabled,
                timeSlot = MoodRecommendationService.currentTimeSlot(),
                explorationConfig = ExplorationConfig(
                    highlyRelevantRatio = relevant,
                    relatedDiscoveryRatio = expRelated,
                    newExplorationRatio = expNew
                ),
                collaborativeScores = collabScores,
                sequentialScores = seqScores,
                playlistCoOccurrenceScores = coOccurScores,
                twoTowerScores = twoTowerScores,
                bartBanditSnapshot = bartSnapshot
            )

            val ranked = SmartRecommendationEngine.recommendForContext(combinedPool, context, limit)
            if (ranked.isNotEmpty()) {
                return@withContext ranked
            }
        } catch (e: Exception) {
            Log.e(TAG, "Autoplay hybrid engine error, executing deterministic fallback", e)
        }

        // Resilient Metadata Fallback (Requirement 18: player must NEVER stop)
        val recentFallbackIds = try {
            musicDao.getDistinctRecentPlayedSongIds(50)
        } catch (_: Exception) {
            sessionHistory.map { it.id }
        }
        SmartQueueService.buildMetadataFallbackQueue(
            baseSong = lastSong,
            catalog = localCatalog,
            recentHistoryIds = recentFallbackIds,
            upcomingQueueIds = upcomingQueueIds,
            limit = limit
        )
    }

    /**
     * Generates a dynamic radio playlist for any of the 6 Radio Modes:
     * Song Radio, Artist Radio, Genre Radio, Mood Radio, Playlist Radio, or Autoplay.
     */
    suspend fun generateRadioStation(
        mode: RadioMode,
        seedSongs: List<Song>,
        localCatalog: List<Song>,
        musicDao: MusicDao?,
        targetArtist: String? = null,
        targetGenre: String? = null,
        targetMood: String? = null,
        personalizationEnabled: Boolean = true,
        recentPlayedIds: List<String> = emptyList(),
        limit: Int = 15
    ): List<Song> = withContext(Dispatchers.IO) {
        val primarySeed = when (mode) {
            RadioMode.PLAYLIST_RADIO -> selectCentroidSeed(seedSongs)
            else -> seedSongs.firstOrNull()
        }

        val resolvedArtist = targetArtist ?: primarySeed?.artist
        val resolvedGenre = targetGenre ?: primarySeed?.genre
        val resolvedMood = targetMood ?: primarySeed?.mood
        val resolvedLang = primarySeed?.let {
            LanguageRecommendationService.inferLanguage(it).takeIf { l -> l != "Unknown" }
        }

        val online = try {
            CandidateGenerationService.fetchDiverseOnlineCandidates(
                baseSong = primarySeed ?: if (!resolvedArtist.isNullOrBlank()) {
                    Song(id = "seed_artist", title = resolvedArtist, artist = resolvedArtist, contentUri = "seed", genre = resolvedGenre ?: "", mood = resolvedMood ?: "Chill")
                } else null,
                targetLanguage = resolvedLang,
                targetMood = resolvedMood,
                targetGenre = resolvedGenre,
                radioMode = mode,
                limit = limit + 5,
                forceNextPage = true
            )
        } catch (e: Exception) {
            emptyList()
        }

        val pool = (localCatalog + online).distinctBy { it.id }
        val userProfile = if (personalizationEnabled && musicDao != null) {
            UserTasteProfileService.getOrBuildProfile(musicDao, pool)
        } else null

        val effectiveHistory50 = if (recentPlayedIds.isNotEmpty()) {
            recentPlayedIds
        } else {
            try { musicDao?.getDistinctRecentPlayedSongIds(50) ?: emptyList() } catch (_: Exception) { emptyList() }
        }

        val context = RecommendationContext(
            currentSong = primarySeed,
            sessionHistory = seedSongs,
            recentHistory50Ids = effectiveHistory50,
            userProfile = userProfile,
            radioMode = mode,
            explicitMood = resolvedMood,
            personalizationEnabled = personalizationEnabled,
            timeSlot = MoodRecommendationService.currentTimeSlot()
        )

        SmartRecommendationEngine.recommendForContext(pool, context, limit)
    }

    private fun selectCentroidSeed(playlistSongs: List<Song>): Song? {
        if (playlistSongs.isEmpty()) return null
        if (playlistSongs.size == 1) return playlistSongs.first()
        val dominantLang = playlistSongs.map { LanguageRecommendationService.inferLanguage(it) }
            .filter { it != "Unknown" }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val dominantMood = playlistSongs.map { MoodRecommendationService.resolveMood(it) }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        return playlistSongs.firstOrNull {
            (dominantLang == null || LanguageRecommendationService.inferLanguage(it) == dominantLang) &&
                (dominantMood == null || MoodRecommendationService.resolveMood(it) == dominantMood)
        } ?: playlistSongs.first()
    }
}
