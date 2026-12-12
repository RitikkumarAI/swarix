package com.example.core.recommendation

import com.example.core.model.Song
import com.example.data.local.MusicDao
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.UserInteractionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import kotlin.math.exp

/**
 * Intelligent Continuously Learning User Taste Profile Service.
 *
 * Builds a rich, time-decayed, feedback-weighted taste profile from real playback,
 * completions, replays, skips, likes, dislikes, playlist additions/removals,
 * search-to-play conversions, album plays, saves, and shares.
 *
 * Strictly guarantees that searched queries/results are NEVER treated as liked tracks
 * and NEVER create listening history records.
 */
object UserTasteProfileService {

    var feedbackWeights = FeedbackWeightsConfig()

    @Volatile
    private var cachedProfile: UserTasteProfile? = null

    @Volatile
    private var dirty: Boolean = true

    fun invalidateCache() {
        dirty = true
    }

    /**
     * Loads and computes the cached UserTasteProfile asynchronously via MusicDao,
     * avoiding redundant recomputations during continuous playback ticks.
     */
    suspend fun getOrBuildProfile(
        musicDao: MusicDao,
        allSongs: List<Song>,
        preferredMoods: Set<String> = emptySet(),
        preferredLanguages: Set<String> = emptySet(),
        forceRefresh: Boolean = false
    ): UserTasteProfile = withContext(Dispatchers.IO) {
        val current = cachedProfile
        if (!forceRefresh && !dirty && current != null) {
            return@withContext current
        }

        val songMap = allSongs.associateBy { it.id }
        val historyEntities = musicDao.getRecentHistoryEntities(limit = 300)
        val interactions = musicDao.getRecentInteractions(limit = 500)
        val likedSongs = musicDao.getFavoriteSongs()
        val dislikedIds = musicDao.getDislikedSongIds().toSet()

        val favIdsFromDb = allSongs.filter { it.isFavorite }.map { it.id }.toSet()

        val profile = buildProfileFromData(
            allSongs = allSongs,
            songMap = songMap,
            historyEntities = historyEntities,
            interactions = interactions,
            likedSongIds = favIdsFromDb,
            dislikedSongIds = dislikedIds,
            onboardingMoods = preferredMoods,
            explicitPreferredLanguages = preferredLanguages
        )

        cachedProfile = profile
        dirty = false
        profile
    }

    /**
     * Pure deterministic builder usable both in production and isolated unit tests.
     */
    fun buildProfileFromData(
        allSongs: List<Song>,
        songMap: Map<String, Song> = allSongs.associateBy { it.id },
        historyEntities: List<PlaybackHistoryEntity> = emptyList(),
        interactions: List<UserInteractionEntity> = emptyList(),
        likedSongIds: Set<String> = emptySet(),
        dislikedSongIds: Set<String> = emptySet(),
        onboardingMoods: Set<String> = emptySet(),
        explicitPreferredLanguages: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis()
    ): UserTasteProfile {
        val artistScores = mutableMapOf<String, Double>()
        val genreScores = mutableMapOf<String, Double>()
        val languageScores = mutableMapOf<String, Double>()
        val moodScores = mutableMapOf<String, Double>()
        val albumScores = mutableMapOf<String, Double>()
        val timeSlotMoods = mutableMapOf<String, MutableMap<String, Double>>()

        val skipCounts = mutableMapOf<String, Int>()
        val completeCounts = mutableMapOf<String, Int>()
        val playCounts = mutableMapOf<String, Int>()
        val searchedSongIds = mutableSetOf<String>()
        val searchedArtists = mutableSetOf<String>()
        val playlistSavedSongIds = mutableSetOf<String>()
        val replayedSongIds = mutableSetOf<String>()

        var completionSum = 0.0
        var completionObservations = 0
        var skipTotal = 0

        // 1. Seed subtle cold-start priors from explicit onboarding moods & languages
        for (m in onboardingMoods) {
            val resolved = SwarixMood.fromString(m)?.displayName ?: m
            moodScores[resolved] = (moodScores[resolved] ?: 0.0) + 1.5
        }
        for (l in explicitPreferredLanguages) {
            val norm = LanguageRecommendationService.normalizeLanguageName(l)
            if (norm.isNotBlank() && norm != "Unknown") {
                languageScores[norm] = (languageScores[norm] ?: 0.0) + 2.5
            }
        }

        // 2. Process real Playback History with recency time decay (half-life ~14 days)
        for (h in historyEntities) {
            val song = songMap[h.songId] ?: continue
            playCounts[song.id] = (playCounts[song.id] ?: 0) + 1
            if (playCounts[song.id]!! >= 2) {
                replayedSongIds.add(song.id)
            }

            val daysAgo = ((nowMs - h.playedAt).coerceAtLeast(0L)) / (1000.0 * 60.0 * 60.0 * 24.0)
            val recencyDecay = exp(-daysAgo / 14.0)

            val eventSignal = when {
                h.isSkipped -> {
                    skipCounts[song.id] = (skipCounts[song.id] ?: 0) + 1
                    skipTotal++
                    feedbackWeights.skipWeight
                }
                h.completionPercent >= 0.85f -> {
                    completeCounts[song.id] = (completeCounts[song.id] ?: 0) + 1
                    feedbackWeights.completeWeight
                }
                h.completionPercent >= 0.35f -> feedbackWeights.playWeight
                else -> feedbackWeights.playWeight * 0.4
            }

            if (h.completionPercent > 0f || h.isSkipped) {
                completionSum += h.completionPercent.toDouble()
                completionObservations++
            }

            val weightedSignal = eventSignal * recencyDecay
            accumulateSongTraits(song, weightedSignal, artistScores, genreScores, languageScores, moodScores, albumScores)

            // Time-of-day mood preference tracking
            val cal = Calendar.getInstance().apply { timeInMillis = h.playedAt }
            val slot = MoodRecommendationService.currentTimeSlot(cal.get(Calendar.HOUR_OF_DAY))
            val moodName = MoodRecommendationService.resolveMood(song).displayName
            val slotMap = timeSlotMoods.getOrPut(slot) { mutableMapOf() }
            slotMap[moodName] = (slotMap[moodName] ?: 0.0) + weightedSignal
        }

        // 3. Process explicit & implicit interaction events (all 13 interaction types)
        for (inter in interactions) {
            val eventType = runCatching { InteractionEventType.valueOf(inter.eventType) }.getOrNull() ?: continue
            val song = songMap[inter.songId]
            val daysAgo = ((nowMs - inter.timestamp).coerceAtLeast(0L)) / (1000.0 * 60.0 * 60.0 * 24.0)
            val decay = exp(-daysAgo / 21.0)
            val w = feedbackWeights.weightFor(eventType) * decay

            when (eventType) {
                InteractionEventType.SEARCH_SONG -> {
                    // Search intent ONLY — does NOT increment play count, liked status, or playback history!
                    searchedSongIds.add(inter.songId)
                    if (inter.artist.isNotBlank()) searchedArtists.add(inter.artist.lowercase().trim())
                }
                InteractionEventType.SEARCH_ARTIST -> {
                    if (inter.artist.isNotBlank()) searchedArtists.add(inter.artist.lowercase().trim())
                }
                InteractionEventType.PLAYLIST_ADD, InteractionEventType.SAVE -> {
                    playlistSavedSongIds.add(inter.songId)
                }
                InteractionEventType.PLAYLIST_REMOVE -> {
                    playlistSavedSongIds.remove(inter.songId)
                }
                InteractionEventType.REPLAY -> {
                    replayedSongIds.add(inter.songId)
                }
                InteractionEventType.SKIP -> {
                    skipCounts[inter.songId] = (skipCounts[inter.songId] ?: 0) + 1
                }
                InteractionEventType.COMPLETE -> {
                    completeCounts[inter.songId] = (completeCounts[inter.songId] ?: 0) + 1
                }
                else -> {}
            }

            if (song != null && eventType != InteractionEventType.SEARCH_SONG && eventType != InteractionEventType.SEARCH_ARTIST) {
                accumulateSongTraits(song, w, artistScores, genreScores, languageScores, moodScores, albumScores)
            }
        }

        // 4. Boost traits from explicitly Liked songs
        for (likedId in likedSongIds) {
            val song = songMap[likedId] ?: continue
            accumulateSongTraits(
                song,
                feedbackWeights.likeWeight,
                artistScores,
                genreScores,
                languageScores,
                moodScores,
                albumScores
            )
        }

        // 5. Fallback boost from song.playCount ONLY if the user actually has playback history/likes
        // (prevents unplayed seed catalog popularity counts from falsely overriding a cold-start user profile)
        if (historyEntities.isNotEmpty() || interactions.isNotEmpty() || likedSongIds.isNotEmpty()) {
            for (song in allSongs) {
                if (song.playCount > 0 && (playCounts[song.id] ?: 0) == 0) {
                    val baseBoost = (song.playCount.coerceAtMost(15)) * 0.25
                    accumulateSongTraits(song, baseBoost, artistScores, genreScores, languageScores, moodScores, albumScores)
                }
            }
        }

        val normArtists = normalizeScoresMap(artistScores)
        val normGenres = normalizeScoresMap(genreScores)
        val normLangs = normalizeScoresMap(languageScores)
        val normMoods = normalizeScoresMap(moodScores)
        val normTimeSlots = timeSlotMoods.mapValues { (_, m) -> normalizeScoresMap(m) }

        val topArtists = normArtists.entries.filter { it.value >= 0.25 }.sortedByDescending { it.value }.take(15).map { it.key }.toSet()
        val topGenres = normGenres.entries.filter { it.value >= 0.20 }.sortedByDescending { it.value }.take(10).map { it.key }.toSet()
        val prefLangs = (normLangs.entries.filter { it.value >= 0.30 }.map { it.key } + explicitPreferredLanguages).toSet()
        val favMoods = normMoods.entries.filter { it.value >= 0.25 }.sortedByDescending { it.value }.take(6).map { it.key }.toSet()
        val favAlbums = albumScores.entries.filter { it.value > 1.5 }.sortedByDescending { it.value }.take(10).map { it.key }.toSet()

        val recentDiscovered = historyEntities.take(15)
            .mapNotNull { songMap[it.songId] }
            .flatMap { AudioSimilarityService.tokenizeArtists(it.artist) }
            .filter { (playCounts[it] ?: 0) <= 2 }
            .distinct()
            .take(8)
            .toSet()

        val avgCompletion = if (completionObservations > 0) (completionSum / completionObservations).toFloat().coerceIn(0f, 1f) else 0.7f
        val avgSkip = if (historyEntities.isNotEmpty()) (skipTotal.toFloat() / historyEntities.size.toFloat()).coerceIn(0f, 1f) else 0.1f

        return UserTasteProfile(
            topArtists = topArtists,
            topGenres = topGenres,
            preferredLanguages = prefLangs,
            favoriteMoods = favMoods,
            likedSongIds = likedSongIds,
            skippedSongIds = skipCounts.filter { it.value >= 2 }.keys,
            completedSongIds = completeCounts.filter { it.value >= 1 }.keys,
            dislikedSongIds = dislikedSongIds,
            replayedSongIds = replayedSongIds,
            playlistSavedSongIds = playlistSavedSongIds,
            searchedSongIds = searchedSongIds,
            searchedArtists = searchedArtists,
            favoriteAlbums = favAlbums,
            recentlyDiscoveredArtists = recentDiscovered,
            artistAffinities = normArtists,
            genreAffinities = normGenres,
            languageAffinities = normLangs,
            moodAffinities = normMoods,
            timeSlotMoodAffinities = normTimeSlots,
            averageCompletionRate = avgCompletion,
            averageSkipRate = avgSkip,
            totalPlaysCount = historyEntities.size
        )
    }

    private fun accumulateSongTraits(
        song: Song,
        weight: Double,
        artistScores: MutableMap<String, Double>,
        genreScores: MutableMap<String, Double>,
        languageScores: MutableMap<String, Double>,
        moodScores: MutableMap<String, Double>,
        albumScores: MutableMap<String, Double>
    ) {
        for (artist in AudioSimilarityService.tokenizeArtists(song.artist)) {
            artistScores[artist] = (artistScores[artist] ?: 0.0) + weight
        }
        val genreKey = song.genre.trim()
        if (genreKey.isNotBlank()) {
            genreScores[genreKey] = (genreScores[genreKey] ?: 0.0) + weight
        }
        val subGenreKey = song.subgenre.trim()
        if (subGenreKey.isNotBlank() && !subGenreKey.equals(genreKey, ignoreCase = true)) {
            genreScores[subGenreKey] = (genreScores[subGenreKey] ?: 0.0) + (weight * 0.7)
        }
        val lang = LanguageRecommendationService.inferLanguage(song)
        if (lang != "Unknown") {
            languageScores[lang] = (languageScores[lang] ?: 0.0) + weight
        }
        val mood = MoodRecommendationService.resolveMood(song).displayName
        moodScores[mood] = (moodScores[mood] ?: 0.0) + weight

        if (song.album.isNotBlank() && song.album != "Swarix Music" && song.album != "Local Music") {
            albumScores[song.album] = (albumScores[song.album] ?: 0.0) + weight
        }
    }

    private fun normalizeScoresMap(raw: Map<String, Double>): Map<String, Double> {
        val positives = raw.filterValues { it > 0.0 }
        val maxVal = positives.values.maxOrNull() ?: return emptyMap()
        if (maxVal <= 1e-9) return emptyMap()
        return positives.mapValues { (_, v) -> (v / maxVal).coerceIn(0.0, 1.0) }
    }
}
