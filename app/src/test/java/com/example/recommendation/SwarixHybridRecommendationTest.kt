package com.example.recommendation

import com.example.core.model.Song
import com.example.core.recommendation.AntiRepetitionService
import com.example.core.recommendation.AudioSimilarityService
import com.example.core.recommendation.CollaborativeFilteringService
import com.example.core.recommendation.ExplorationConfig
import com.example.core.recommendation.InteractionEventType
import com.example.core.recommendation.LanguageRecommendationService
import com.example.core.recommendation.MoodRecommendationService
import com.example.core.recommendation.RadioMode
import com.example.core.recommendation.RecommendationContext
import com.example.core.recommendation.RecommendationFeedbackService
import com.example.core.recommendation.RecommendationFilter
import com.example.core.recommendation.SequentialRecommendationService
import com.example.core.recommendation.SmartQueueService
import com.example.core.recommendation.SmartRecommendationEngine
import com.example.core.recommendation.UserTasteProfile
import com.example.core.recommendation.UserTasteProfileService
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.PlaylistSongCrossRef
import com.example.data.local.RecommendationFeedbackEntity
import com.example.data.local.SongTransitionEntity
import com.example.data.local.UserInteractionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive verification suite covering all 12 Mandatory Test Scenarios
 * plus audio similarity, collaborative matrix factorization, sequential Markov
 * transitions, search/history separation, and quality metrics.
 */
class SwarixHybridRecommendationTest {

    private fun buildRichCatalog(): List<Song> {
        val list = mutableListOf<Song>()

        // 25 Hindi Romantic songs across different artists (Arijit, Atif, Shreya, KK, Jubin, Darshan, Mohit)
        val hindiRomanticArtists = listOf(
            "Arijit Singh", "Atif Aslam", "Shreya Ghoshal", "KK",
            "Jubin Nautiyal", "Darshan Raval", "Mohit Chauhan", "Armaan Malik"
        )
        for (i in 1..25) {
            val artist = hindiRomanticArtists[i % hindiRomanticArtists.size]
            list.add(
                Song(
                    id = "hi_rom_$i",
                    title = "Hindi Romantic Song $i",
                    artist = artist,
                    album = "Bollywood Romance Vol ${(i / 3) + 1}",
                    durationMs = 240_000L + (i * 1000L),
                    contentUri = "https://example.com/hi_rom_$i.mp4",
                    genre = "Bollywood Romantic",
                    mood = "Romantic",
                    language = "Hindi",
                    bpm = 82f + (i % 10),
                    energy = 0.42f,
                    danceability = 0.48f,
                    acousticness = 0.65f,
                    valence = 0.55f,
                    playCount = if (i <= 4) 20 else 1
                )
            )
        }

        // 15 Punjabi songs across different artists
        val punjabiArtists = listOf("Diljit Dosanjh", "Karan Aujla", "Sidhu Moose Wala", "AP Dhillon", "Shubh", "Ammy Virk")
        for (i in 1..15) {
            val artist = punjabiArtists[i % punjabiArtists.size]
            list.add(
                Song(
                    id = "pa_hit_$i",
                    title = "Punjabi Beat $i",
                    artist = artist,
                    album = "Punjabi Hits Vol ${(i / 3) + 1}",
                    durationMs = 195_000L + (i * 1000L),
                    contentUri = "https://example.com/pa_hit_$i.mp4",
                    genre = if (i % 3 == 0) "Punjabi Romantic" else "Punjabi Hip-Hop",
                    mood = if (i % 3 == 0) "Romantic" else "Party",
                    language = "Punjabi",
                    bpm = 104f + (i % 12),
                    energy = 0.82f,
                    danceability = 0.80f,
                    acousticness = 0.18f,
                    valence = 0.72f,
                    playCount = 2
                )
            )
        }

        // 10 English Rock / Pop songs
        val englishArtists = listOf("Linkin Park", "Coldplay", "The Weeknd", "Dua Lipa", "Imagine Dragons")
        for (i in 1..10) {
            val artist = englishArtists[i % englishArtists.size]
            list.add(
                Song(
                    id = "en_trk_$i",
                    title = "English Track $i",
                    artist = artist,
                    album = "Global Album ${(i / 2) + 1}",
                    durationMs = 210_000L + (i * 1000L),
                    contentUri = "https://example.com/en_trk_$i.mp4",
                    genre = if (i % 2 == 0) "Rock" else "Synthwave Pop",
                    mood = "Energetic",
                    language = "English",
                    bpm = 122f + (i % 8),
                    energy = 0.85f,
                    danceability = 0.65f,
                    acousticness = 0.10f,
                    valence = 0.60f,
                    playCount = 3
                )
            )
        }

        return list
    }

    @Test
    fun test1_hindiRomanticContinuesWithMusicallyRelevantHindiRomanticFromDiverseArtists() {
        val catalog = buildRichCatalog()
        val seed = catalog.first { it.id == "hi_rom_1" }

        val recs = SmartRecommendationEngine.getRankedRecommendations(
            baseSong = seed,
            pool = catalog,
            limit = 8,
            deterministic = true
        )

        assertTrue("Recommendations should not be empty", recs.isNotEmpty())
        assertTrue(
            "All recommendations for Hindi Romantic seed must be Hindi & Romantic/compatible",
            recs.all { LanguageRecommendationService.inferLanguage(it) == "Hindi" && MoodRecommendationService.isCompatibleMood("Romantic", it.mood) }
        )
        assertFalse(recs.any { it.id.startsWith("pa_hit_") })
        assertFalse(recs.any { it.id.startsWith("en_trk_") })
        // Verify not restricted to same singer only
        assertTrue("Should include multiple Hindi artists", recs.map { it.artist }.distinct().size >= 3)
    }

    @Test
    fun test2_playing20SongsDoesNotRepeatSame4To5Songs() {
        val catalog = buildRichCatalog().filter { it.id.startsWith("hi_rom_") } // 25 songs
        var current = catalog.first()
        val sessionPlayed = mutableListOf(current)
        val playedIds = mutableListOf(current.id)

        for (step in 1..20) {
            val next = SmartRecommendationEngine.predictNextTrack(
                currentSong = current,
                pool = catalog,
                sessionHistory = sessionPlayed,
                recentHistory50Ids = playedIds.reversed()
            )
            assertNotNull("Next track at step $step must not be null", next)
            assertFalse(
                "Track ${next!!.id} at step $step must NOT repeat recently played tracks",
                playedIds.contains(next.id)
            )
            sessionPlayed.add(next)
            playedIds.add(next.id)
            current = next
        }

        assertEquals("Should have played 21 completely unique songs without looping 4-5 songs", 21, playedIds.distinct().size)
    }

    @Test
    fun test3_searchingAndPlayingNewSongImmediatelyUpdatesRecommendationContext() {
        val catalog = buildRichCatalog()
        val hindiSeed = catalog.first { it.id == "hi_rom_1" }

        val initialQueue = SmartRecommendationEngine.getRankedRecommendations(hindiSeed, catalog, limit = 5)
        assertTrue(initialQueue.all { LanguageRecommendationService.inferLanguage(it) == "Hindi" })

        // User searches and plays an English song -> context must immediately switch to English!
        val searchedEnglish = catalog.first { it.id == "en_trk_2" }
        val newContextRecs = SmartRecommendationEngine.getRankedRecommendations(
            baseSong = searchedEnglish,
            pool = catalog,
            sessionHistory = listOf(hindiSeed, searchedEnglish),
            limit = 5
        )
        val updatedQueue = SmartQueueService.buildDynamicSeedQueue(searchedEnglish, newContextRecs)

        assertEquals(searchedEnglish.id, updatedQueue.first().id)
        assertTrue(
            "After selecting English song from search, upcoming recommendations must match English context",
            updatedQueue.drop(1).all { LanguageRecommendationService.inferLanguage(it) == "English" }
        )
    }

    @Test
    fun test4_frequentPunjabiListeningGraduallyBuildsPunjabiPreference() {
        val catalog = buildRichCatalog()
        val now = System.currentTimeMillis()
        val punjabiPlays = (1..8).map { i ->
            PlaybackHistoryEntity(
                songId = "pa_hit_$i",
                playedAt = now - (i * 60_000L),
                durationListenedMs = 190_000L,
                completionPercent = 0.96f,
                isSkipped = false,
                source = "DIRECT"
            )
        }

        val profile = UserTasteProfileService.buildProfileFromData(
            allSongs = catalog,
            historyEntities = punjabiPlays,
            nowMs = now
        )

        assertTrue("Profile should learn Punjabi preference", profile.preferredLanguages.contains("Punjabi"))
        assertTrue(
            "Punjabi language affinity should dominate Hindi",
            (profile.languageAffinities["Punjabi"] ?: 0.0) > (profile.languageAffinities["Hindi"] ?: 0.0)
        )
        assertTrue(profile.topArtists.isNotEmpty())
    }

    @Test
    fun test5_repeatedlySkippingSongReducesItsFutureRanking() {
        val catalog = buildRichCatalog()
        val seed = catalog.first { it.id == "hi_rom_1" }
        val target = catalog.first { it.id == "hi_rom_10" }

        val now = System.currentTimeMillis()
        val skipHistory = listOf(
            PlaybackHistoryEntity(songId = target.id, playedAt = now - 10_000L, durationListenedMs = 4_000L, completionPercent = 0.02f, isSkipped = true),
            PlaybackHistoryEntity(songId = target.id, playedAt = now - 20_000L, durationListenedMs = 5_000L, completionPercent = 0.03f, isSkipped = true)
        )
        val profileWithSkip = UserTasteProfileService.buildProfileFromData(
            allSongs = catalog,
            historyEntities = skipHistory,
            nowMs = now
        )

        val scoreBaseline = SmartRecommendationEngine.scoreSongMatch(target, seed, userProfile = UserTasteProfile())
        val scoreAfterSkips = SmartRecommendationEngine.scoreSongMatch(target, seed, userProfile = profileWithSkip)

        assertTrue(profileWithSkip.skippedSongIds.contains(target.id))
        assertTrue(
            "Repeatedly skipped song score ($scoreAfterSkips) must be lower than baseline ($scoreBaseline)",
            scoreAfterSkips < scoreBaseline
        )
    }

    @Test
    fun test6_repeatedlyListeningToArtistLearnsPreferenceWithoutMonopolizingRecommendations() {
        val catalog = buildRichCatalog()
        val seed = catalog.first { it.artist == "Arijit Singh" }
        val now = System.currentTimeMillis()

        val arijitSongs = catalog.filter { it.artist == "Arijit Singh" }
        val history = arijitSongs.mapIndexed { idx, s ->
            PlaybackHistoryEntity(songId = s.id, playedAt = now - idx * 60_000L, completionPercent = 1.0f, isSkipped = false)
        }
        val profile = UserTasteProfileService.buildProfileFromData(allSongs = catalog, historyEntities = history, nowMs = now)
        assertTrue(profile.topArtists.contains("arijit singh"))

        val recs = SmartRecommendationEngine.getRankedRecommendations(
            baseSong = seed,
            pool = catalog,
            limit = 10,
            userProfile = profile,
            deterministic = true
        )

        val arijitRecCount = recs.count { it.artist.equals("Arijit Singh", ignoreCase = true) }
        val maxCap = ExplorationConfig().maxSameArtistPerBatch
        assertTrue(
            "Should respect artist diversity cap ($maxCap), got $arijitRecCount",
            arijitRecCount <= maxCap
        )
        assertTrue("Recommendations should include other Hindi romantic artists", recs.map { it.artist }.distinct().size >= 4)
    }

    @Test
    fun test7_preventDuplicateUpcomingQueueEntriesWhenSongInMultiplePlaylists() {
        val catalog = buildRichCatalog()
        val seed = catalog.first { it.id == "hi_rom_1" }
        val duplicateSong = catalog.first { it.id == "hi_rom_2" }

        // Suppose hi_rom_2 appears in manual upcoming queue AND twice in candidate list
        val queue = SmartQueueService.buildDynamicSeedQueue(
            seedSong = seed,
            recommendedUpNext = listOf(duplicateSong, duplicateSong, catalog[3], catalog[4]),
            existingUpcomingManualTracks = listOf(duplicateSong, duplicateSong),
            maxAutoTracks = 5
        )

        val ids = queue.map { it.id }
        assertEquals("Upcoming queue must contain zero duplicate song IDs", ids.distinct().size, ids.size)
        assertEquals(1, ids.count { it == duplicateSong.id })
    }

    @Test
    fun test8_smallCatalogGracefullyRelaxesAntiRepetitionInsteadOfReturningEmptyQueue() {
        val tinyCatalog = buildRichCatalog().take(4) // Only 4 songs < 50 cooldown window!
        val current = tinyCatalog[0]
        val context = RecommendationContext(
            currentSong = current,
            sessionHistory = tinyCatalog,
            recentHistory50Ids = tinyCatalog.map { it.id } // All 4 songs were recently played
        )

        val filterResult = AntiRepetitionService.filterEligibleCandidates(
            candidates = tinyCatalog,
            currentSongId = current.id,
            context = context,
            minDesiredCount = 3
        )

        assertTrue("Tiny catalog must gracefully relax cooldown instead of returning empty", filterResult.eligibleSongs.isNotEmpty())
        assertEquals(AntiRepetitionService.RelaxationTier.EMERGENCY_STALE, filterResult.appliedTier)
        assertFalse(filterResult.eligibleSongs.any { it.id == current.id })
    }

    @Test
    fun test9_fallbackMetadataEngineWorksWhenOnlineApiUnavailable() {
        val catalog = buildRichCatalog()
        val seed = catalog.first { it.id == "pa_hit_1" }

        val fallbackQueue = SmartQueueService.buildMetadataFallbackQueue(
            baseSong = seed,
            catalog = catalog,
            recentHistoryIds = listOf("pa_hit_2"),
            upcomingQueueIds = setOf("pa_hit_3"),
            limit = 6
        )

        assertTrue("Offline fallback must return valid playable tracks", fallbackQueue.isNotEmpty())
        assertFalse(fallbackQueue.any { it.id == seed.id })
        assertFalse(fallbackQueue.any { it.id == "pa_hit_2" })
        assertFalse(fallbackQueue.any { it.id == "pa_hit_3" })
        assertTrue(fallbackQueue.all { LanguageRecommendationService.inferLanguage(it) == "Punjabi" })
    }

    @Test
    fun test10_newUserColdStartProvidesRelevantRecommendations() {
        val catalog = buildRichCatalog()
        val coldStartProfile = UserTasteProfileService.buildProfileFromData(
            allSongs = catalog,
            historyEntities = emptyList(),
            onboardingMoods = setOf("Romantic"),
            explicitPreferredLanguages = setOf("Hindi")
        )

        assertTrue("User with 0 history should be marked cold start", coldStartProfile.isColdStart)
        val recs = SmartRecommendationEngine.getPersonalizedRecommendations(
            pool = catalog,
            userProfile = coldStartProfile,
            sessionHistory = emptyList(),
            limit = 8
        )

        assertEquals(8, recs.size)
        assertTrue("Cold-start should surface Hindi songs matching preferred language", recs.any { LanguageRecommendationService.inferLanguage(it) == "Hindi" })
    }

    @Test
    fun test11_manualSearchSelectionUpdatesFutureRecommendationsWhilePreservingManualQueue() {
        val catalog = buildRichCatalog()
        val manualQueuedTrack = catalog.first { it.id == "hi_rom_12" }
        val searchedSeed = catalog.first { it.id == "pa_hit_4" }
        val punjabiRecs = SmartRecommendationEngine.getRankedRecommendations(searchedSeed, catalog, limit = 6)

        val rebuiltQueue = SmartQueueService.buildDynamicSeedQueue(
            seedSong = searchedSeed,
            recommendedUpNext = punjabiRecs,
            existingUpcomingManualTracks = listOf(manualQueuedTrack),
            maxAutoTracks = 6
        )

        assertEquals(searchedSeed.id, rebuiltQueue.first().id)
        assertEquals("Manual queued track must be preserved right after seed", manualQueuedTrack.id, rebuiltQueue[1].id)
        assertTrue(
            "Subsequent auto recommendations must reflect the new search seed",
            rebuiltQueue.drop(2).all { LanguageRecommendationService.inferLanguage(it) == "Punjabi" }
        )
    }

    @Test
    fun test12_disablingPersonalizationRespectsPreference() {
        val catalog = buildRichCatalog()
        val seed = catalog.first { it.id == "hi_rom_1" }
        val favTrack = catalog.first { it.id == "hi_rom_5" }
        val normalTrack = catalog.first { it.id == "hi_rom_6" }

        // User heavily likes hi_rom_5 & dislikes hi_rom_6 in personalized profile
        val profile = UserTasteProfile(
            likedSongIds = setOf(favTrack.id),
            dislikedSongIds = setOf(normalTrack.id),
            topArtists = setOf(favTrack.artist.lowercase()),
            artistAffinities = mapOf(favTrack.artist.lowercase() to 1.0)
        )

        val personalizedFav = SmartRecommendationEngine.scoreSongMatch(favTrack, seed, userProfile = profile, personalizationEnabled = true)
        val nonPersonalizedFav = SmartRecommendationEngine.scoreSongMatch(favTrack, seed, userProfile = profile, personalizationEnabled = false)

        val nonPersonalizedNormal = SmartRecommendationEngine.scoreSongMatch(normalTrack, seed, userProfile = profile, personalizationEnabled = false)

        assertTrue("Personalization boost should apply when enabled", personalizedFav > nonPersonalizedFav)
        assertTrue("Disliked penalty should NOT apply when personalization is disabled", nonPersonalizedNormal > 0.0)
    }

    @Test
    fun bonus_audioCosineSimilarityAndNoFakeFeatures() {
        val trackA = Song(
            id = "a", title = "A", artist = "X", contentUri = "u",
            bpm = 120f, energy = 0.8f, danceability = 0.75f, acousticness = 0.1f, instrumentalness = 0.0f, valence = 0.7f, loudnessDb = -6f
        )
        val trackB = Song(
            id = "b", title = "B", artist = "Y", contentUri = "u",
            bpm = 122f, energy = 0.82f, danceability = 0.74f, acousticness = 0.12f, instrumentalness = 0.0f, valence = 0.68f, loudnessDb = -5.5f
        )
        val trackNoDsp = Song(
            id = "c", title = "C", artist = "Z", contentUri = "u"
        )

        val simReal = AudioSimilarityService.computeSimilarity(trackB, trackA)
        val simNoDsp = AudioSimilarityService.computeSimilarity(trackNoDsp, trackA)

        assertTrue(simReal.usedRealAudioFeatures)
        assertFalse("Must not claim real audio features when DSP fields are null", simNoDsp.usedRealAudioFeatures)
        assertTrue(simReal.combinedSimilarity > 0.80)
    }

    @Test
    fun bonus_collaborativeMatrixFactorizationAndSequentialMarkovAndSearchIsolation() {
        val catalog = buildRichCatalog()
        val seed = catalog.first { it.id == "hi_rom_1" }
        val seqNext = catalog.first { it.id == "hi_rom_7" }

        // Sequential Markov transition hi_rom_1 -> hi_rom_7
        val transitions = listOf(
            SongTransitionEntity(fromSongId = seed.id, toSongId = seqNext.id, transitionCount = 5, completionSum = 4.8f, skipCount = 0)
        )
        val seqScores = SequentialRecommendationService.computeSequentialScores(seed, catalog, transitions, listOf(seed))
        assertTrue("Learned Markov transition target must score high", (seqScores[seqNext.id] ?: 0.0) > 0.45)

        // Collaborative matrix factorization + playlist co-occurrence
        val crossRefs = listOf(
            PlaylistSongCrossRef(1L, seed.id),
            PlaylistSongCrossRef(1L, seqNext.id)
        )
        val cfScores = CollaborativeFilteringService.computeCollaborativeScores(
            pool = catalog,
            seedSong = seed,
            userProfile = UserTasteProfile(likedSongIds = setOf(seed.id)),
            playlistCrossRefs = crossRefs,
            personalizationEnabled = true
        )
        assertTrue((cfScores[seqNext.id] ?: 0.0) > 0.25)

        // Search-only event does NOT pollute liked songs or playback count
        val searchOnlyProfile = UserTasteProfileService.buildProfileFromData(
            allSongs = catalog,
            interactions = listOf(
                UserInteractionEntity(songId = "en_trk_3", artist = "The Weeknd", eventType = InteractionEventType.SEARCH_SONG.name, weight = 0.4f)
            )
        )
        assertEquals(0, searchOnlyProfile.totalPlaysCount)
        assertFalse(searchOnlyProfile.likedSongIds.contains("en_trk_3"))
        assertTrue(searchOnlyProfile.searchedSongIds.contains("en_trk_3"))

        // Recommendation quality monitoring calculation
        val events = listOf(
            RecommendationFeedbackEntity(seedSongId = seed.id, recommendedSongId = "hi_rom_2", action = "SHOWN"),
            RecommendationFeedbackEntity(seedSongId = seed.id, recommendedSongId = "hi_rom_2", action = "CLICKED"),
            RecommendationFeedbackEntity(seedSongId = seed.id, recommendedSongId = "hi_rom_2", action = "COMPLETED")
        )
        val metrics = RecommendationFeedbackService.computeMetricsFromEvents(events, catalog.associateBy { it.id })
        assertEquals(1.0, metrics.clickThroughRate, 0.01)
        assertEquals(1.0, metrics.languageAccuracy, 0.01)
    }
}
